// Renders the Pest Control panel and the Fairy rings destination line into PNGs.
//
// WHAT IS REAL AND WHAT IS NOT. The plugins, their overlays, OverlayGraphics and (for the fairy
// ring) PluginContext.getComponentBounds walking the window tree are the shipped code, driven
// through a real PluginManager. What is built by hand is what they draw ON: there is no cache
// and no scene, so the game view is a flat ground colour, the fairy ring window is its own
// fairy_rings.if rectangles and letters painted from the numbers in that file, and the Pest
// Control game is fed to the plugin's model as a hitsplat-by-hitsplat sequence would feed it.
// The portal outlines need a scene to project onto and are not in these pictures.
//
// Driven by tools/clienttests/run_pestfairypreview.py.
package jagex2.client;

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.builtin.FairyRingCodes;
import jagex2.config.Component;
import jagex2.graphics.Pix2D;
import jagex2.graphics.PixFont;

public class PestFairyPreview {

	static final int W = 512;
	static final int H = 334;

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		String which = args[1];

		Client client = new Client();
		set(Client.class, client, "layout", Layout.fixed());
		client.ingame = true;
		Client.localPlayer = new jagex2.dash3d.ClientPlayer();
		PixFont small = new PuzzlePreview.AwtFont(java.awt.Font.PLAIN, 11);
		PixFont normal = new PuzzlePreview.AwtFont(java.awt.Font.PLAIN, 12);
		PixFont bold = new PuzzlePreview.AwtFont(java.awt.Font.BOLD, 12);

		int[] pixels = new int[W * H];
		Pix2D.bind(W, H, pixels);
		PluginManager manager = new PluginManager(client, small, normal, bold);
		manager.reload();

		if (which.equals("pestcontrol")) {
			Plugin p = enable(manager, "pest-control");
			Object game = get(p, "game");
			feed(game);
			java.util.Arrays.fill(pixels, 0x4A5A33);
		} else {
			window(bold);
			client.viewportInterfaceId = FairyRingCodes.WINDOW;
			Plugin p = enable(manager, "fairy-rings");
			Method update = p.getClass().getDeclaredMethod("update", boolean.class, String.class,
				String.class, String.class);
			update.setAccessible(true);
			String code = args.length > 2 ? args[2] : "DLS";
			update.invoke(p, true, code.substring(0, 1), code.substring(1, 2), code.substring(2, 3));
			paintWindow(code, bold);
		}
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);

		BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, W, H, pixels, 0, W);
		ImageIO.write(image, "png", out);
		System.out.println("wrote " + out);
		System.exit(0);
	}

	/** A game seen from the lander: two portals hit, one of them down, the knight wounded. */
	static void feed(Object game) throws Exception {
		Class<?> seenClass = Class.forName("jagex2.client.plugin.builtin.PestControlGame$Seen");
		java.lang.reflect.Constructor<?> make = seenClass.getDeclaredConstructor(int.class, int.class,
			int.class, int.class, int.class);
		make.setAccessible(true);
		Method tick = game.getClass().getDeclaredMethod("tick", List.class, int.class, int.class);
		tick.setAccessible(true);
		Method chat = game.getClass().getDeclaredMethod("chat", String.class);
		chat.setAccessible(true);
		int bx = 6784;
		int bz = 7040;
		tick.invoke(game, new ArrayList<Object>(), 2657, 2648);
		List<Object> seen = new ArrayList<Object>();
		seen.add(make.newInstance(3782, bx + 32, bz + 32, -1, -1));
		seen.add(make.newInstance(3779, bx + 45, bz + 10, -1, -1));
		tick.invoke(game, seen, bx + 35, bz + 19);
		for (int i = 0; i < 140; i++) {
			List<Object> now = new ArrayList<Object>();
			now.add(make.newInstance(3779, bx + 45, bz + 10, i < 100 ? 50 - i / 2 : 0, 50));
			if (i > 120) {
				now.add(make.newInstance(3780, bx + 21, bz + 9, 41, 50));
			}
			tick.invoke(game, now, bx + 40, bz + 14);
		}
		chat.invoke(game, "@dbl@The Void Knight is wounded.@bla@");
	}

	static Plugin enable(PluginManager manager, String key) throws Exception {
		for (PluginManager.Entry entry : manager.getPlugins()) {
			if (entry.key.equals(key)) {
				manager.setEnabled(entry, true);
				Field f = PluginManager.Entry.class.getDeclaredField("plugin");
				f.setAccessible(true);
				return (Plugin) f.get(entry);
			}
		}
		throw new IllegalStateException(key + " is not loaded, so it drew nothing");
	}

	/** The window's tree as fairy_rings.if lays it out, enough for getComponentBounds to walk. */
	static void window(PixFont font) {
		int size = FairyRingCodes.ENTER + 2;
		Component.types = new Component[size];
		Component.data = new byte[size][];
		Component root = com(FairyRingCodes.WINDOW, 0);
		root.children = new int[] { FairyRingCodes.ENTER };
		root.childX = new int[] { 193 };
		root.childY = new int[] { 262 };
		Component lever = com(FairyRingCodes.ENTER, 3);
		lever.width = 128;
		lever.height = 32;
		lever.buttonType = 1;
	}

	static Component com(int id, int type) {
		Component c = new Component();
		c.id = id;
		c.type = type;
		Component.types[id] = c;
		Component.data[id] = new byte[0];
		return c;
	}

	/** The window itself, painted from fairy_rings.if's numbers, so the line is judged in place. */
	static void paintWindow(String code, PixFont font) {
		Pix2D.fillRect(H, 0, 0x2E2820, W, 0);
		Pix2D.fillRect(172, 68, 0x202020, 508, 2);
		Pix2D.fillRect(164, 72, 0x404040, 499, 6);
		centre(font, 256, 0xFFFF00, "Fairy ring", 42);
		int[] letterX = { 132, 256, 380 };
		for (int d = 0; d < 3; d++) {
			Pix2D.fillRect(32, 116, 0x6B5B3E, 32, letterX[d] - 11);
			centre(font, letterX[d] + 4, 0xFFFF00, code.substring(d, d + 1), 112);
			Pix2D.fillRect(36, 196, 0x8A7A55, 45, letterX[d] - 43);
			Pix2D.fillRect(36, 196, 0x8A7A55, 45, letterX[d] + 5);
		}
		Pix2D.fillRect(32, 262, 0x404040, 128, 193);
		centre(font, 258, 0xFFFF00, "ENTER", 282);
	}

	static void centre(PixFont font, int x, int colour, String text, int y) {
		font.drawString(x - font.stringWid(text) / 2, colour, y, text);
	}

	static void set(Class<?> type, Object target, String name, Object value) throws Exception {
		Field f = type.getDeclaredField(name);
		f.setAccessible(true);
		f.set(target, value);
	}

	static Object get(Object target, String name) throws Exception {
		Field f = target.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(target);
	}
}
