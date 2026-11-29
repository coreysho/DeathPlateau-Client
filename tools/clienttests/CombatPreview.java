// Renders the Attack Styles box, the Ammo box on the info box row, and the real combat tab with and
// without the styles a warning takes off it, into PNGs.
//
// WHAT IS REAL. The box, the row and the tab are the shipped code: a real PluginManager draws the
// two real plugins' overlays through the real OverlayGraphics, and the combat tab is the client's
// own drawInterface over the cache's own interface, sprites and fonts - Engine-TS's packed
// data/pack/client, read, never written. So the "removed" picture is exactly what a player with
// the setting on would see. What is not real is the ammo's picture: a headless run has no model
// cache to build an item icon from, so the box is given a plain stand-in the size of one.
//
// Driven by tools/clienttests/run_combatpreview.py.
package jagex2.client;

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;

import javax.imageio.ImageIO;

import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix8;
import jagex2.graphics.PixFont;
import jagex2.io.Jagfile;

public class CombatPreview {

	static final int W = 512;
	static final int H = 334;

	/** The scimitar's tab and its auto retaliate, from pack/interface.pack. */
	static final int HACKSWORD = 2423;
	static final int STAFF = 328;

	static PixFont small;
	static PixFont normal;
	static PixFont bold;
	static PixFont quill;
	static Jagfile media;
	static Jagfile interfaces;

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		File pack = new File(args.length > 1 ? args[1] : "../Engine-TS", "data/pack/client");
		load(pack);

		Client client = new Client();
		PuzzlePreview.set(client, "layout", Layout.fixed());
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		PluginManager manager = new PluginManager(client, small, normal, bold);
		client.plugins = manager;
		manager.reload();
		Plugin styles = null;
		Plugin ammo = null;
		for (PluginManager.Entry entry : manager.getPlugins()) {
			boolean want = entry.key.equals("attack-styles") || entry.key.equals("ammo");
			if (entry.isEnabled() != want) {
				manager.setEnabled(entry, want);
			}
			if (entry.key.equals("attack-styles")) {
				styles = plugin(entry);
			} else if (entry.key.equals("ammo")) {
				ammo = plugin(entry);
			}
		}
		if (styles == null || ammo == null) {
			throw new IllegalStateException("Attack Styles or Ammo is not loaded, so nothing was drawn");
		}

		// The scimitar's tab with Lunge (mode 2) lit, 12,345 rune arrows in the quiver.
		client.tabInterfaceId[0] = HACKSWORD;
		client.varps[43] = 2;
		Component worn = wornItems();
		worn.invSlotObjId[13] = 892 + 1;
		worn.invSlotObjCount[13] = 12345;
		manager.onGameTick();
		for (InfoBox box : boxes(manager)) {
			box.setIcon(standIn());
		}

		// 1. the box, white, with the info box row along the top
		scene(manager, new File(out, "attackstyles-box.png"), -1, -1);
		// 2. warned: Warn for Attack, and Lunge is Controlled
		set(styles, "warnForAttack", true);
		scene(manager, new File(out, "attackstyles-warned.png"), -1, -1);
		// 3. the ammo box's tooltip
		scene(manager, new File(out, "ammo-tooltip.png"), 130 + 12, 6 + 14);
		// 4. a long one: Defensive casting on a staff
		client.tabInterfaceId[0] = 328;
		client.varps[43] = 4;
		set(styles, "warnForAttack", false);
		scene(manager, new File(out, "attackstyles-long.png"), -1, -1);
		client.tabInterfaceId[0] = HACKSWORD;
		client.varps[43] = 2;

		// 5 and 6. the real combat tab, before and with Remove warned styles + Hide auto retaliate
		if (interfaces != null && media != null) {
			set(styles, "warnForAttack", false);
			set(styles, "removeWarnedStyles", false);
			set(styles, "hideAutoRetaliate", false);
			manager.onClientTick(1);
			tab(client, HACKSWORD, "Rune scimitar", new File(out, "attackstyles-tab.png"));
			set(styles, "warnForAttack", true);
			set(styles, "removeWarnedStyles", true);
			set(styles, "hideAutoRetaliate", true);
			manager.onClientTick(2);
			tab(client, HACKSWORD, "Rune scimitar", new File(out, "attackstyles-tab-removed.png"));
			// 7. a staff with Warn for Magic: both Spell boxes, which are drawn in three layers, go
			set(styles, "warnForAttack", false);
			set(styles, "hideAutoRetaliate", false);
			set(styles, "warnForMagic", true);
			client.tabInterfaceId[0] = STAFF;
			client.varps[43] = 0;
			manager.onClientTick(3);
			tab(client, STAFF, "Mystic fire staff", new File(out, "attackstyles-staff-removed.png"));
		} else {
			System.out.println("NO CACHE at " + pack + ": the combat tab is not drawn");
		}
		System.exit(0);
	}

	static void scene(PluginManager manager, File png, int mouseX, int mouseY) throws Exception {
		Client client = clientOf(manager);
		client.mouseX = mouseX < 0 ? -1 : mouseX + Layout.fixed().vpX;
		client.mouseY = mouseY < 0 ? -1 : mouseY + Layout.fixed().vpY;
		int[] pixels = new int[W * H];
		// a grassy scene with a darker band, so the box is judged over both
		for (int i = 0; i < pixels.length; i++) {
			pixels[i] = (i / W) > 250 ? 0x2A3F1C : 0x3C5A28;
		}
		Pix2D.bind(W, H, pixels);
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);
		write(pixels, W, H, png);
	}

	static Client clientOf(PluginManager manager) throws Exception {
		Field f = PluginManager.class.getDeclaredField("client");
		f.setAccessible(true);
		return (Client) f.get(manager);
	}

	static void tab(Client client, int id, String weapon, File png) throws Exception {
		int w = 190;
		int h = 261;
		int[] pixels = new int[w * h];
		Pix2D.bind(w, h, pixels);
		try {
			new Pix8(media, "invback", 0).plotSprite(0, 0);
		} catch (Exception noBack) {
			java.util.Arrays.fill(pixels, 0x3E3529);
		}
		Component root = Component.get(id);
		for (int i = 0; i < root.children.length; i++) {
			Component child = Component.get(root.children[i]);
			if (child != null && child.text != null && child.text.equals("%1") && child.type == 4) {
				child.text = weapon;
			}
		}
		client.drawInterface(0, 0, root, 0);
		write(pixels, w, h, png);
	}

	/** The worn-items component, built to the shape the server fills (3 by 5, fourteen slots). */
	static Component wornItems() {
		Component com = Component.types != null && Component.types.length > 1688 && Component.types[1688] != null
			? Component.types[1688] : new Component();
		com.id = 1688;
		com.type = 2;
		com.width = 3;
		com.height = 5;
		com.invSlotObjId = new int[14];
		com.invSlotObjCount = new int[14];
		if (com.invSlotOffsetX == null) {
			com.invSlotOffsetX = new int[20];
			com.invSlotOffsetY = new int[20];
		}
		if (Component.types == null) {
			Component.types = new Component[40000];
			Component.data = new byte[40000][];
		}
		Component.types[1688] = com;
		return com;
	}

	static void load(File pack) {
		try {
			Jagfile title = new Jagfile(Files.readAllBytes(new File(pack, "title").toPath()));
			small = new PixFont(false, title, "p11_full");
			normal = new PixFont(false, title, "p12_full");
			bold = new PixFont(false, title, "b12_full");
			quill = new PixFont(true, title, "q8_full");
			media = new Jagfile(Files.readAllBytes(new File(pack, "media").toPath()));
			interfaces = new Jagfile(Files.readAllBytes(new File(pack, "interface").toPath()));
			Component.unpack(new PixFont[] { small, normal, bold, quill }, interfaces, media);
			// The objs' names (and nothing that needs a model), so a tooltip says what the item is.
			jagex2.config.ObjType.unpack(new Jagfile(Files.readAllBytes(new File(pack, "config").toPath())));
			System.out.println("the game's own fonts, sprites and interfaces, from " + pack);
		} catch (Exception unreadable) {
			System.out.println("could not read the cache at " + pack + " (" + unreadable + "): stand-in fonts");
			small = new AwtFonts(11, java.awt.Font.PLAIN);
			normal = new AwtFonts(12, java.awt.Font.PLAIN);
			bold = new AwtFonts(12, java.awt.Font.BOLD);
			interfaces = null;
		}
	}

	static final class AwtFonts extends PixFont {

		AwtFonts(int size, int style) {
			java.awt.Font font = new java.awt.Font(java.awt.Font.SANS_SERIF, style, size);
			BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
			java.awt.FontMetrics metrics = probe.createGraphics().getFontMetrics(font);
			this.height = metrics.getHeight() - 2;
			for (int c = 0; c < 256; c++) {
				int w = Math.max(1, metrics.charWidth((char) c));
				int h = Math.max(1, metrics.getAscent() + metrics.getDescent());
				BufferedImage glyph = new BufferedImage(w + 2, h + 2, BufferedImage.TYPE_INT_ARGB);
				java.awt.Graphics2D g = glyph.createGraphics();
				g.setFont(font);
				g.setColor(java.awt.Color.WHITE);
				g.drawString(String.valueOf((char) c), 1, metrics.getAscent());
				g.dispose();
				byte[] mask = new byte[(w + 2) * (h + 2)];
				for (int y = 0; y < h + 2; y++) {
					for (int x = 0; x < w + 2; x++) {
						mask[y * (w + 2) + x] = (byte) (((glyph.getRGB(x, y) >>> 24) > 128) ? 1 : 0);
					}
				}
				this.charMask[c] = mask;
				this.charMaskWidth[c] = w + 2;
				this.charMaskHeight[c] = h + 2;
				this.charAdvance[c] = w;
			}
		}
	}

	static Plugin plugin(PluginManager.Entry entry) throws Exception {
		Field f = PluginManager.Entry.class.getDeclaredField("plugin");
		f.setAccessible(true);
		return (Plugin) f.get(entry);
	}

	static void set(Plugin plugin, String field, boolean value) throws Exception {
		Field f = plugin.getClass().getDeclaredField(field);
		f.setAccessible(true);
		f.setBoolean(plugin, value);
	}

	@SuppressWarnings("unchecked")
	static java.util.List<InfoBox> boxes(PluginManager manager) throws Exception {
		java.lang.reflect.Method m = PluginManager.class.getDeclaredMethod("visibleInfoBoxes");
		m.setAccessible(true);
		return (java.util.List<InfoBox>) m.invoke(manager);
	}

	/** A 32x32 stand-in the size of an item icon: a bundle of arrows, roughly. */
	static jagex2.client.plugin.Sprite standIn() throws Exception {
		jagex2.graphics.Pix32 image = new jagex2.graphics.Pix32(32, 32);
		for (int i = 0; i < 5; i++) {
			for (int t = 0; t < 22; t++) {
				int x = 6 + t + i;
				int y = 25 - t + i - 2;
				if (x >= 0 && x < 32 && y >= 0 && y < 32) {
					image.pixels[y * 32 + x] = t > 17 ? 0x9AA4AE : 0x8B5A2B;
				}
			}
		}
		java.lang.reflect.Method of = jagex2.client.plugin.Sprite.class.getDeclaredMethod("of", jagex2.graphics.Pix32.class);
		of.setAccessible(true);
		return (jagex2.client.plugin.Sprite) of.invoke(null, image);
	}

	static void write(int[] pixels, int w, int h, File png) throws Exception {
		BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, w, h, pixels, 0, w);
		png.getParentFile().mkdirs();
		ImageIO.write(image, "png", png);
		System.out.println("wrote " + png);
	}
}
