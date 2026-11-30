// Renders the Fight Cave, Castle Wars and Duel Arena boxes into PNGs.
//
// WHAT IS REAL AND WHAT IS NOT. The plugins, their overlays, MinigameBox and OverlayGraphics are
// the shipped code, driven through a real PluginManager, and each plugin is fed the way the game
// feeds it: the Fight Cave a wave line through the chat, Castle Wars its varps through the
// client's own varp code and a cloak in the worn component, the Duel Arena its rules varp and the
// confirm window's tree (enough of duel_confirm.if for getComponentBounds to find the rules'
// heading). What is not real is what they are drawn ON: there is no cache and no scene, so the
// game view is a flat ground colour and the confirm window a flat panel.
//
// Driven by tools/clienttests/run_arenapreview.py.
package jagex2.client;

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import javax.imageio.ImageIO;

import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.graphics.Pix2D;
import jagex2.graphics.PixFont;

public class ArenaPreview {

	static final int W = 512;
	static final int H = 334;

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		String which = args[1];

		Client client = new Client();
		Field layout = Client.class.getDeclaredField("layout");
		layout.setAccessible(true);
		layout.set(client, Layout.fixed());
		client.ingame = true;
		Client.localPlayer = new jagex2.dash3d.ClientPlayer();
		Client.localPlayer.name = "Preview";
		PixFont small = new PuzzlePreview.AwtFont(java.awt.Font.PLAIN, 11);
		PixFont normal = new PuzzlePreview.AwtFont(java.awt.Font.PLAIN, 12);
		PixFont bold = new PuzzlePreview.AwtFont(java.awt.Font.BOLD, 12);

		Component.types = new Component[8000];
		Component.data = new byte[8000][];

		int[] pixels = new int[W * H];
		java.util.Arrays.fill(pixels, 0x3A3226);
		Pix2D.bind(W, H, pixels);
		PluginManager manager = new PluginManager(client, small, normal, bold);
		manager.reload();

		if (which.equals("fightcave")) {
			java.util.Arrays.fill(pixels, 0x4A2414);
			enable(manager, "fight-cave");
			manager.onChatMessage("", "@red@Wave " + (args.length > 2 ? args[2] : "30") + "@bla@", 0);
		} else if (which.startsWith("castlewars")) {
			java.util.Arrays.fill(pixels, 0x5A5A48);
			Component worn = inv(1688, 14);
			worn.invSlotObjId[1] = (which.endsWith("waiting") ? 4042 : 4041) + 1;
			worn.invSlotObjCount[1] = 1;
			enable(manager, "castle-wars");
			if (which.endsWith("waiting")) {
				stand(client, 37 * 64 + 54, 148 * 64 + 52);
				varp(client, 380, 4);
				manager.onGameTick();
				varp(client, 380, 3);
				manager.onGameTick();
			} else {
				stand(client, 37 * 64 + 59, 48 * 64 + 4);
				varp(client, 377, 1 << 24 | 1 << 21);
				varp(client, 378, 2 << 24);
				varp(client, 380, 15);
				manager.onGameTick();
				varp(client, 380, 14);
				for (int i = 0; i < 23; i++) {
					manager.onGameTick();
				}
			}
		} else if (which.equals("duel-rules")) {
			confirmWindow(pixels);
			client.viewportInterfaceId = 6412;
			enable(manager, "duel-arena");
			varp(client, 286, 1 << 0 | 1 << 1 | 1 << 4 | 1 << 7 | 1 << 9 | 1 << 13);
		} else if (which.equals("duel-warning")) {
			confirmWindow(pixels);
			client.viewportInterfaceId = 6575;
			Plugin p = enable(manager, "duel-arena");
			Object watch = get(p, "watch");
			@SuppressWarnings("unchecked")
			List<String> changes = (List<String>) get(watch, "changes");
			changes.add("Coins: 5,000,000 now 500,000");
			changes.add("Removed: Abyssal whip");
			changes.add("No Forfeit turned on");
		} else if (which.equals("duel-record")) {
			java.util.Arrays.fill(pixels, 0xB89A5E);
			stand(client, 3360, 3290);
			Plugin p = enable(manager, "duel-arena");
			manager.onGameTick();
			Object record = get(p, "record");
			set(record, "wins", 12);
			set(record, "losses", 5);
			set(record, "last", "Won against Lord Fooby");
		} else {
			throw new IllegalArgumentException("no preview called " + which);
		}
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);

		BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, W, H, pixels, 0, W);
		ImageIO.write(image, "png", out);
		System.out.println("wrote " + out);
		System.exit(0);
	}

	/**
	 * duel_confirm painted flat, with the one component the rules box anchors to: com_114, the
	 * "Before the duel starts:" heading at 265,55 (duel_confirm.if), inside the window's root.
	 */
	static void confirmWindow(int[] pixels) {
		java.util.Arrays.fill(pixels, 0x2E2820);
		Pix2D.fillRect(128, 52, 0x3E3529, 218, 20);
		Pix2D.fillRect(128, 186, 0x3E3529, 218, 20);
		Component root = com(6412, 0);
		root.width = W;
		root.height = H;
		root.children = new int[] { 6527 };
		root.childX = new int[] { 265 };
		root.childY = new int[] { 55 };
		Component heading = com(6527, 4);
		heading.width = 115;
		heading.height = 11;
	}

	static Component com(int id, int type) {
		Component c = new Component();
		c.id = id;
		c.type = type;
		Component.types[id] = c;
		Component.data[id] = new byte[0];
		return c;
	}

	static Component inv(int id, int size) {
		Component c = com(id, 2);
		c.width = 3;
		c.height = 5;
		c.invSlotObjId = new int[size];
		c.invSlotObjCount = new int[size];
		c.invSlotOffsetX = new int[20];
		c.invSlotOffsetY = new int[20];
		return c;
	}

	static void stand(Client client, int x, int z) {
		client.sceneBaseTileX = x - 52;
		client.sceneBaseTileZ = z - 52;
		Client.localPlayer.field1157 = 52 * 128 + 64;
		Client.localPlayer.field1158 = 52 * 128 + 64;
	}

	static void varp(Client client, int varp, int value) throws Exception {
		if (jagex2.config.VarpType.field1507 == null) {
			jagex2.config.VarpType.field1507 = new jagex2.config.VarpType[Client.VARP_COUNT];
			for (int i = 0; i < Client.VARP_COUNT; i++) {
				jagex2.config.VarpType.field1507[i] = new jagex2.config.VarpType();
			}
		}
		Method m = Client.class.getDeclaredMethod("applyVarp", int.class, int.class);
		m.setAccessible(true);
		m.invoke(client, varp, value);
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

	static Object get(Object target, String name) throws Exception {
		Field f = target.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(target);
	}

	static void set(Object target, String name, Object value) throws Exception {
		Field f = target.getClass().getDeclaredField(name);
		f.setAccessible(true);
		f.set(target, value);
	}
}
