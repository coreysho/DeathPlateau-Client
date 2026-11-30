// Renders the Hunter, Implings and Pyramid Plunder overlays into PNGs.
//
// WHAT IS REAL IN THESE PICTURES. Each is drawn by the shipped plugin's own overlay, started by a
// real PluginManager and rendered through the real OverlayGraphics, with the camera pointed down a
// flat, empty scene so that tiles project as they would in game. The traps are fed to the plugin's
// own HunterTraps as a game would feed them; the implings are npcs in the client's npc list; the
// plunder box comes from the run's varbits and its outlines from the plugin's own mark list. Not
// real: the fonts are AWT ones standing in for the cache's, the ground is a flat colour, and there
// are no models - a headless run has no cache - so the box shows its label and the outlines stand
// on bare floor.
//
// Driven by tools/clienttests/run_hunterpreview.py.
package jagex2.client.plugin.builtin;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.imageio.ImageIO;

import jagex2.client.Client;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginManager;
import jagex2.config.NpcType;
import jagex2.config.VarbitType;
import jagex2.dash3d.ClientNpc;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix3D;
import jagex2.graphics.PixFont;

public class HunterPreview {

	static final int W = 512;
	static final int H = 334;
	static final int MID_X = 64;
	static final int MID_Z = 64;

	/** Grass, roughly. */
	static final int GROUND = 0x4E5F35;

	/** Sandstone, for the pyramid. */
	static final int SAND = 0x8C7A55;

	static Client client;
	static PluginManager manager;

	public static void main(String[] args) throws Exception {
		File dir = new File(args[0]);
		client = new Client();
		client.levelHeightmap = new int[4][105][105];
		client.levelTileFlags = new byte[4][104][104];
		client.currentLevel = 0;
		client.cameraPitch = 230;
		client.cameraYaw = 0;
		client.cameraX = MID_X * 128 + 128;
		client.cameraZ = MID_Z * 128 + 64 - 1500;
		client.cameraY = -1100;
		client.ingame = true;
		set(client, "layout", jagex2.client.Layout.fixed());
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		Client.localPlayer.field1157 = MID_X * 128;
		Client.localPlayer.field1158 = MID_Z * 128;
		Pix3D.zoom = 512;
		Pix3D.centerX = W / 2;
		Pix3D.centerY = H / 2;
		manager = new PluginManager(client, new AwtFont(Font.PLAIN, 11), new AwtFont(Font.PLAIN, 12),
			new AwtFont(Font.BOLD, 12));
		manager.reload();

		traps(new File(dir, "hunter-traps.png"));
		implings(new File(dir, "hunter-implings.png"));
		plunder(new File(dir, "hunter-plunder.png"));
		System.exit(0);
	}

	/** Five traps of yours in a row, one in each look the plugin has. */
	static void traps(File out) throws Exception {
		only("hunter");
		HunterPlugin p = (HunterPlugin) plugin("hunter");
		client.sceneBaseTileX = 0;
		client.sceneBaseTileZ = 0;
		HunterTraps t = p.traps;
		List<HunterTraps.Seen> seen = new ArrayList<HunterTraps.Seen>();
		// Laid long ago and nearly out: under a quarter left, so red inside a yellow ring.
		lay(t, seen, 15460, MID_X - 4, MID_Z, 1, 1, 28);
		// Sprang empty a while back.
		lay(t, seen, 15468, MID_X - 2, MID_Z, 1, 1, 60);
		change(t, seen, MID_X - 2, MID_Z, 15470, 120);
		// Just laid: a whole yellow pie.
		lay(t, seen, 15460, MID_X, MID_Z, 1, 1, 196);
		// A deadfall with a kebbit under it, two tiles wide.
		lay(t, seen, 15475, MID_X + 2, MID_Z, 2, 1, 40);
		change(t, seen, MID_X + 2, MID_Z, 15477, 150);
		// Shutting on a chinchompa this very tick.
		lay(t, seen, 15460, MID_X + 5, MID_Z, 1, 1, 100);
		change(t, seen, MID_X + 5, MID_Z, 15465, 200);
		p.tick = 200;
		shot(out, GROUND);
	}

	static void lay(HunterTraps t, List<HunterTraps.Seen> seen, int id, int x, int z, int w, int l, int at)
			throws Exception {
		t.laid(x, z, 0, at - 2);
		seen.add(new HunterTraps.Seen(id, x, z, 0, w, l));
		t.tick(at, seen, x, z, null, everywhere());
	}

	static void change(HunterTraps t, List<HunterTraps.Seen> seen, int x, int z, int id, int at) {
		for (int i = 0; i < seen.size(); i++) {
			HunterTraps.Seen s = seen.get(i);
			if (s.x == x && s.z == z) {
				seen.set(i, new HunterTraps.Seen(id, x, z, 0, s.width, s.length));
			}
		}
		t.tick(at, seen, -1, -1, null, everywhere());
	}

	static HunterTraps.Scene everywhere() {
		return new HunterTraps.Scene() {
			public boolean contains(int x, int z, int level) {
				return true;
			}
		};
	}

	/** Implings in Puro-Puro, with the maze's spawn points labelled under them. */
	static void implings(File out) throws Exception {
		only("implings");
		PluginManager.Entry e = entry("implings");
		setting(e, "showbaby", ImplingsPlugin.HIGHLIGHT);
		setting(e, "showyoung", ImplingsPlugin.NOTIFY);
		setting(e, "showgourmet", ImplingsPlugin.HIGHLIGHT);
		setting(e, "showspawn", "true");
		// Stand on a young impling spawn in the maze (one of ImplingsPlugin.SPAWNS).
		int[] at = null;
		for (int i = 0; i < ImplingsPlugin.SPAWNS.length; i++) {
			if (ImplingsPlugin.SPAWNS[i][0] == 4512) {
				at = ImplingsPlugin.SPAWNS[i];
				break;
			}
		}
		client.sceneBaseTileX = at[1] - MID_X;
		client.sceneBaseTileZ = at[2] - MID_Z;
		npc("Dragon impling", 4520, MID_X - 3, MID_Z + 1);
		npc("Lucky impling", 4521, MID_X + 5, MID_Z - 2);
		npc("Baby impling", 4511, MID_X - 1, MID_Z + 3);
		npc("Gourmet impling", 4513, MID_X + 1, MID_Z - 1);
		shot(out, GROUND);
		client.npcCount = 0;
	}

	/** Room 3 of a run: the box, with its tooltip open, and the outlines of what is left. */
	static void plunder(File out) throws Exception {
		VarbitType.field1760 = new VarbitType[4000];
		varbit(PyramidPlunderPlugin.ROOM_VARBIT, 0, 3);
		varbit(PyramidPlunderPlugin.DOORS_TRIED_VARBIT, 11, 14);
		varbit(PyramidPlunderPlugin.TIME_LEFT_VARBIT, 18, 22);
		only("pyramidplunder");
		PyramidPlunderPlugin p = (PyramidPlunderPlugin) plugin("pyramidplunder");
		client.sceneBaseTileX = 1960 - MID_X;
		client.sceneBaseTileZ = 4440 - MID_Z;
		client.varpSent[PyramidPlunderPlugin.PLUNDER_VARP] = true;
		client.varps[PyramidPlunderPlugin.PLUNDER_VARP] = 3 | 3 << 18;
		manager.onGameTick();
		for (int i = 0; i < 21; i++) {
			manager.onGameTick();
		}
		// The marks the scan would have made of what stands here: two urns and the chest worth a
		// look, a locked door, and the spear trap into the room (two tiles).
		List<int[]> marks = new ArrayList<int[]>();
		marks.add(new int[] { 1960 - 3, 4440 + 2, 1, 1, PyramidPlunderPlugin.MARK_CONTAINER });
		marks.add(new int[] { 1960 - 1, 4440 + 3, 1, 1, PyramidPlunderPlugin.MARK_CONTAINER });
		marks.add(new int[] { 1960 + 1, 4440 + 2, 3, 1, PyramidPlunderPlugin.MARK_CONTAINER });
		marks.add(new int[] { 1960 + 4, 4440 + 1, 1, 1, PyramidPlunderPlugin.MARK_DOOR });
		marks.add(new int[] { 1960 - 1, 4440, 2, 1, PyramidPlunderPlugin.MARK_TRAP });
		Field f = PyramidPlunderPlugin.class.getDeclaredField("marks");
		f.setAccessible(true);
		f.set(p, marks);
		// Over the box, so its tooltip draws.
		client.mouseX = 130 + 12 + jagex2.client.Layout.fixed().vpX;
		client.mouseY = 6 + 14 + jagex2.client.Layout.fixed().vpY;
		int[] pixels = new int[W * H];
		Arrays.fill(pixels, SAND);
		Pix2D.bind(W, H, pixels);
		manager.renderOverlays(W, H, Overlay.LAYER_SCENE);
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);
		write(pixels, out);
		client.mouseX = -1;
		client.mouseY = -1;
	}

	static void varbit(int id, int lsb, int msb) {
		VarbitType v = new VarbitType();
		v.field1762 = PyramidPlunderPlugin.PLUNDER_VARP;
		v.field1763 = lsb;
		v.field1764 = msb;
		VarbitType.field1760[id] = v;
	}

	// ---------------------------------------------------------------- plumbing

	static void npc(String name, int id, int x, int z) {
		NpcType type = new NpcType();
		type.field1455 = name;
		type.field1431 = id;
		ClientNpc npc = new ClientNpc();
		npc.field1370 = type;
		npc.field1148 = 1;
		npc.field1157 = x * 128 + 64;
		npc.field1158 = z * 128 + 64;
		int slot = client.npcCount;
		client.npcs[slot] = npc;
		client.npcIds[slot] = slot;
		client.npcCount = slot + 1;
	}

	static void only(String key) {
		for (PluginManager.Entry e : manager.getPlugins()) {
			manager.setEnabled(e, e.key.equals(key));
		}
	}

	static PluginManager.Entry entry(String key) {
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals(key)) {
				return e;
			}
		}
		throw new IllegalStateException("no plugin " + key);
	}

	static Object plugin(String key) throws Exception {
		Field f = PluginManager.Entry.class.getDeclaredField("plugin");
		f.setAccessible(true);
		return f.get(entry(key));
	}

	static void setting(PluginManager.Entry e, String key, String value) {
		for (PluginConfig.Item item : e.getConfig().getItems()) {
			if (item.key.equals(key)) {
				e.getConfig().set(item, value);
				return;
			}
		}
		throw new IllegalStateException("no setting " + key);
	}

	static void set(Object target, String name, Object value) throws Exception {
		Field f = Client.class.getDeclaredField(name);
		f.setAccessible(true);
		f.set(target, value);
	}

	static void shot(File out, int ground) throws Exception {
		int[] pixels = new int[W * H];
		Arrays.fill(pixels, ground);
		Pix2D.bind(W, H, pixels);
		manager.renderOverlays(W, H, Overlay.LAYER_SCENE);
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);
		write(pixels, out);
	}

	static void write(int[] pixels, File out) throws Exception {
		BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, W, H, pixels, 0, W);
		ImageIO.write(image, "png", out);
		System.out.println("wrote " + out);
	}

	/** A PixFont whose glyphs are drawn by AWT rather than read from the cache (as SkillingPreview's). */
	static final class AwtFont extends PixFont {

		AwtFont(int style, int size) {
			Font font = new Font(Font.SANS_SERIF, style, size);
			BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
			FontMetrics metrics = probe.createGraphics().getFontMetrics(font);
			this.height = metrics.getHeight() - 2;
			for (int c = 0; c < 256; c++) {
				String ch = String.valueOf((char) c);
				int w = Math.max(1, metrics.charWidth((char) c));
				int h = Math.max(1, metrics.getAscent() + metrics.getDescent());
				BufferedImage glyph = new BufferedImage(w + 2, h + 2, BufferedImage.TYPE_INT_ARGB);
				Graphics2D g = glyph.createGraphics();
				g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
				g.setFont(font);
				g.setColor(Color.WHITE);
				g.drawString(ch, 1, metrics.getAscent());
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
				this.charOffsetX[c] = 0;
				this.charOffsetY[c] = 0;
				this.charAdvance[c] = w;
			}
		}
	}
}
