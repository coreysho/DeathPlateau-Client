// Renders the info box row - Timers' and Boss timers' boxes together - into a PNG.
//
// WHAT IS REAL IN THIS PICTURE AND WHAT IS NOT. The row, its layout, the countdown text, the
// warning colour, the label fallback and the tooltip are all the shipped code: a real
// PluginManager draws the real InfoBoxOverlay through the real OverlayGraphics, from boxes the
// two real plugins made out of the server's own messages. What is not real is the pictures - a
// headless run has no cache, so no item or spell icon can be built - so half the boxes are
// given a plain stand-in square the size of an item icon to judge the text over, and the others
// show the label a box falls back to when the cache has no picture for it.
//
// Driven by tools/clienttests/run_infoboxpreview.py.
package jagex2.client;

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import javax.imageio.ImageIO;

import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.GraphicChanged;
import jagex2.client.plugin.event.NpcDespawned;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix32;

public class InfoBoxPreview {

	static final int W = 512;
	static final int H = 334;

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		int background = Integer.parseInt(args.length > 1 ? args[1] : "3C5A28", 16);
		boolean hover = args.length > 2 && args[2].equals("hover");

		Client client = new Client();
		PuzzlePreview.set(client, "layout", Layout.fixed());
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		PluginManager manager = new PluginManager(client, new PuzzlePreview.AwtFont(java.awt.Font.PLAIN, 11),
			new PuzzlePreview.AwtFont(java.awt.Font.PLAIN, 12), new PuzzlePreview.AwtFont(java.awt.Font.BOLD, 12));
		manager.reload();
		Plugin timers = null;
		Plugin bosses = null;
		for (PluginManager.Entry entry : manager.getPlugins()) {
			if (entry.key.equals("timers") || entry.key.equals("bosstimers")) {
				manager.setEnabled(entry, true);
				Field f = PluginManager.Entry.class.getDeclaredField("plugin");
				f.setAccessible(true);
				if (entry.key.equals("timers")) {
					timers = (Plugin) f.get(entry);
				} else {
					bosses = (Plugin) f.get(entry);
				}
			}
		}
		if (timers == null || bosses == null) {
			throw new IllegalStateException("Timers or Boss timers is not loaded, so nothing was drawn");
		}

		// The server's own words, as they arrive. Times are the plugin's real clock, so the
		// countdowns read what they would a moment after each line.
		say(timers, "You drink some of your dragon potion.");
		Method clicked = timers.getClass().getDeclaredMethod("model");
		clicked.setAccessible(true);
		Object model = clicked.invoke(timers);
		call(model, "onLogin", new Class[] { String.class, long.class }, "Tester", System.currentTimeMillis());
		call(model, "onItemClicked", new Class[] { int.class, long.class }, 2448, System.currentTimeMillis());
		say(timers, "You drink some of your antipoison potion.");
		say(timers, "You feel charged with magic power.");
		post(timers, "onGraphicChanged", GraphicChanged.class, new GraphicChanged(728, 0));
		post(timers, "onGraphicChanged", GraphicChanged.class, new GraphicChanged(369, 0));
		say(timers, "You need to wait another 12 minutes to cast this spell.");
		say(timers, "Your imbued heart invigorates you, boosting your Magic.");
		// A Magic Imbue nearly out, for the warning colour: started 10.5 seconds ago.
		call(model, "onMessage", new Class[] { String.class, long.class },
			"You are charged to combine runes!", System.currentTimeMillis() - 10500);
		post(bosses, "onNpcDespawned", NpcDespawned.class, new NpcDespawned(3859, "General Graardor", true, 1, 1));
		post(bosses, "onNpcDespawned", NpcDespawned.class, new NpcDespawned(50, "King black dragon", true, 1, 1));
		sync(timers);
		sync(bosses);

		// Stand-in pictures on every other box: the row is judged with icons and without.
		Method of = jagex2.client.plugin.Sprite.class.getDeclaredMethod("of", Pix32.class);
		of.setAccessible(true);
		java.util.List<InfoBox> row = boxes(manager);
		for (int i = 0; i < row.size(); i += 2) {
			row.get(i).setIcon((jagex2.client.plugin.Sprite) of.invoke(null, standIn(i)));
		}
		if (hover) {
			// Over the second box, so its tooltip draws.
			client.mouseX = 130 + 37 + 12 + Layout.fixed().vpX;
			client.mouseY = 6 + 14 + Layout.fixed().vpY;
		}

		int[] pixels = new int[W * H];
		java.util.Arrays.fill(pixels, background);
		Pix2D.bind(W, H, pixels);
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);

		BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, W, H, pixels, 0, W);
		ImageIO.write(image, "png", out);
		StringBuilder said = new StringBuilder();
		for (InfoBox box : row) {
			said.append(box.getName()).append('=').append(box.getText()).append(' ');
		}
		System.out.println("wrote " + out + ": " + row.size() + " boxes: " + said.toString().trim());
		System.exit(0);
	}

	static void say(Plugin plugin, String text) throws Exception {
		post(plugin, "onChatMessage", ChatMessage.class, new ChatMessage("", text, 0));
	}

	static void post(Plugin plugin, String method, Class<?> type, Object event) throws Exception {
		Method m = plugin.getClass().getDeclaredMethod(method, type);
		m.setAccessible(true);
		m.invoke(plugin, event);
	}

	static void sync(Plugin plugin) throws Exception {
		Method m = plugin.getClass().getDeclaredMethod("sync");
		m.setAccessible(true);
		m.invoke(plugin);
	}

	static void call(Object target, String name, Class<?>[] types, Object... args) throws Exception {
		Method m = target.getClass().getDeclaredMethod(name, types);
		m.setAccessible(true);
		m.invoke(target, args);
	}

	@SuppressWarnings("unchecked")
	static java.util.List<InfoBox> boxes(PluginManager manager) throws Exception {
		Method m = PluginManager.class.getDeclaredMethod("visibleInfoBoxes");
		m.setAccessible(true);
		return (java.util.List<InfoBox>) m.invoke(manager);
	}

	/** A 32x30 rounded stand-in the size of an item icon, so the text is judged over a picture. */
	static Pix32 standIn(int seed) {
		Pix32 image = new Pix32(32, 30);
		int[] tones = { 0x9C2A1E, 0x3A6FB0, 0x7E5BA6, 0xC89632, 0x5E9C3A };
		int tone = tones[seed % tones.length];
		for (int y = 0; y < 30; y++) {
			for (int x = 0; x < 32; x++) {
				int dx = x - 16;
				int dy = y - 15;
				if (dx * dx + dy * dy <= 13 * 13) {
					image.pixels[y * 32 + x] = dy < -4 ? (tone | 0x303030) : tone;
				}
			}
		}
		return image;
	}
}
