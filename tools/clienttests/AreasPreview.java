// Renders the Areas round's overlays into PNGs: the Barrows panel, graves and drain box; the door
// puzzle's outline; the God Wars panel, altar box and the killcount's suffix; and the house labels.
//
// WHAT IS REAL AND WHAT IS NOT. The plugins, their overlays, the info box row, OverlayGraphics and
// PluginContext's projection and component lookup are the shipped code, driven through a real
// PluginManager. What is built by hand is what they draw ON and what the server would have sent:
// a flat patch of ground for a scene, the two Barrows varps, a puzzle window laid out from
// barrows_puzzle.if's own numbers, a stand-in for the server's killcount panel with the plugin's
// suffix asked for through PluginManager.componentText exactly as the client asks, and the house's
// furniture handed to the plugin as the scene search would have found it. A headless run has no
// cache, so there are no models and no item pictures: the info boxes show their labels.
//
// Driven by tools/clienttests/run_areaspreview.py.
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
import jagex2.client.plugin.SceneLoc;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix3D;
import jagex2.graphics.PixFont;

public class AreasPreview {

	static final int W = 512;
	static final int H = 334;

	static Client client;
	static PluginManager manager;
	static int[] pixels = new int[W * H];

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		String which = args[1];

		client = new Client();
		PuzzlePreview.set(client, "layout", Layout.fixed());
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		client.levelHeightmap = new int[4][105][105];
		client.levelTileFlags = new byte[4][104][104];
		client.cameraPitch = 128;
		client.cameraYaw = 0;
		client.cameraX = 52 * 128 + 64;
		client.cameraZ = 52 * 128 + 64 - 1400;
		client.cameraY = -900;
		Pix3D.zoom = 512;
		Pix3D.centerX = W / 2;
		Pix3D.centerY = H / 2;
		PixFont small = new PuzzlePreview.AwtFont(java.awt.Font.PLAIN, 11);
		PixFont normal = new PuzzlePreview.AwtFont(java.awt.Font.PLAIN, 12);
		PixFont bold = new PuzzlePreview.AwtFont(java.awt.Font.BOLD, 12);
		Pix2D.bind(W, H, pixels);
		manager = new PluginManager(client, small, normal, bold);
		manager.reload();
		for (PluginManager.Entry entry : manager.getPlugins()) {
			if (entry.isEnabled()) {
				manager.setEnabled(entry, false);
			}
		}

		String said;
		if (which.equals("barrows")) {
			said = barrows();
		} else if (which.equals("puzzle")) {
			said = puzzle(bold);
		} else if (which.equals("godwars")) {
			said = godwars(bold);
		} else {
			said = poh();
		}
		BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, W, H, pixels, 0, W);
		ImageIO.write(image, "png", out);
		System.out.println("wrote " + out + ": " + said);
		System.exit(0);
	}

	/** Dharok and Karil dead, Guthan's crypt the way in, 500 in the pool, standing in Guthan's crypt. */
	static String barrows() throws Exception {
		Plugin p = enable("barrows-doors");
		place(3520 + 14, 9664 + 40, 3);
		int run = 3 << get("BarrowsData", "ENTRY_LOW") | 3 << get("BarrowsData", "PUZZLE_LOW");
		int kills = 500 << get("BarrowsData", "MONSTER_LOW") | 7 << get("BarrowsData", "COUNT_LOW") | 1 << 1 | 1 << 3;
		client.varps[get("BarrowsData", "VARP_RUN")] = run;
		client.varps[get("BarrowsData", "VARP_KILLS")] = kills;
		client.varpSent[get("BarrowsData", "VARP_RUN")] = true;
		client.varpSent[get("BarrowsData", "VARP_KILLS")] = true;
		manager.onClientTick(1);
		place(3200, 3200, 0);
		manager.onGameTick();
		place(3520 + 14, 9664 + 40, 3);
		manager.onGameTick();
		for (int i = 0; i < 9; i++) {
			manager.onGameTick();
		}
		// The six sarcophagi, two of them in view - as findLocs would hand them over in a crypt.
		int[] sarc = (int[]) getStatic("BarrowsData", "SARCOPHAGUS");
		List<SceneLoc> found = new ArrayList<SceneLoc>();
		found.add(new SceneLoc(sarc[2], 49, 56, 3, SceneLoc.LAYER_SCENERY, 0, 2, 3));
		found.add(new SceneLoc(sarc[1], 55, 57, 3, SceneLoc.LAYER_SCENERY, 0, 2, 3));
		set(p, "sarcophagi", found);
		ground(0x3A3328);
		manager.renderOverlays(W, H, Overlay.LAYER_SCENE);
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);
		return "Guthan's and Dharok's sarcophagi, the panel and the drain";
	}

	/** The door puzzle, puzzle 3, laid out as barrows_puzzle.if lays out its three picks. */
	static String puzzle(PixFont font) throws Exception {
		enable("barrows-doors");
		place(3520 + 30, 9664 + 30, 0);
		client.varps[get("BarrowsData", "VARP_RUN")] = 3 << get("BarrowsData", "ENTRY_LOW") | 3 << get("BarrowsData", "PUZZLE_LOW");
		client.varpSent[get("BarrowsData", "VARP_RUN")] = true;
		client.varpSent[get("BarrowsData", "VARP_KILLS")] = true;
		int root = get("BarrowsData", "PUZZLE_INTERFACE");
		int[] picks = (int[]) getStatic("BarrowsData", "PUZZLE_PICK");
		Component.types = new Component[picks[2] + 1];
		Component.data = new byte[picks[2] + 1][];
		Component window = com(root, 0);
		window.width = 512;
		window.height = 334;
		window.children = picks.clone();
		window.childX = new int[] { 180, 236, 292 };
		window.childY = new int[] { 168, 168, 168 };
		for (int pick : picks) {
			Component c = com(pick, 3);
			c.width = 40;
			c.height = 40;
			c.buttonType = 1;
		}
		client.viewportInterfaceId = root;
		ground(0x2E2820);
		Pix2D.fillRect(80, 168, 0x1E1A14, 176, 160);
		for (int i = 0; i < 3; i++) {
			Pix2D.fillRect(40, 168, 0x6F6250, 40, 180 + 56 * i);
			centre(font, 200 + 56 * i, 0xFFFF00, "" + (char) ('A' + i), 192);
		}
		centre(font, 256, 0xFFFF00, "Which completes the sequence?", 150);
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);
		int answer = ((int[]) getStatic("BarrowsData", "PUZZLE_ANSWER"))[3];
		return "puzzle 3, whose right pick is " + (char) ('A' + answer);
	}

	/** In the dungeon with a Zamorak cape and a staff of light on, the altar prayed at a minute ago. */
	static String godwars(PixFont font) throws Exception {
		Plugin p = enable("god-wars");
		place(2850, 5300, 2);
		int[] zamorak = ((int[][]) getStatic("GodWarsData", "DEVOTED"))[3];
		Component.types = new Component[1689];
		Component.data = new byte[1689][];
		Component worn = com(1688, 2);
		worn.invSlotObjId = new int[14];
		worn.invSlotObjCount = new int[14];
		worn.invSlotObjId[1] = zamorak[0] + 1;
		worn.invSlotObjCount[1] = 1;
		worn.invSlotObjId[3] = 11370 + 1;
		worn.invSlotObjCount[3] = 1;
		Method say = p.getClass().getDeclaredMethod("onChatMessage", ChatMessage.class);
		say.setAccessible(true);
		say.invoke(p, new ChatMessage("", "You recharge your prayer points.", 0));
		manager.onClientTick(1);
		manager.onGameTick();
		ground(0x4A4440);
		// The server's own killcount panel, where gwd_killcount.if puts it, each line through the
		// plugin system's componentText as Client.drawInterfaceLayer draws it.
		int[] lines = (int[]) getStatic("GodWarsData", "KILLCOUNT_LINE");
		String[] text = { "Armadyl: 12", "Bandos: 43", "Saradomin: 0", "Zamorak: 27" };
		centre(font, 6 + 62, 0xFFFFFF, "Killcount", 6 + 12);
		for (int i = 0; i < 4; i++) {
			centre(font, 6 + 62, 0xFFFF00, manager.componentText(lines[i], text[i]), 6 + 15 + 14 * i + 12);
		}
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);
		return "the followers panel, the altar box and the server panel's suffixes";
	}

	/** A chapel and a portal chamber's worth of a house, as the scene search would find it. */
	static String poh() throws Exception {
		Plugin p = enable("poh");
		place(6400 + 52, 6400 + 50, 0);
		int[] loc = (int[]) getStatic("PohData", "LOC");
		int[] kind = (int[]) getStatic("PohData", "KIND");
		String[] label = (String[]) getStatic("PohData", "LABEL");
		List<SceneLoc> found = new ArrayList<SceneLoc>();
		found.add(new SceneLoc(loc[row(label, kind, "Exit", -1)], 52, 53, 0, SceneLoc.LAYER_SCENERY, 0, 2, 2));
		found.add(new SceneLoc(loc[row(label, kind, "Varrock", -1)], 46, 58, 0, SceneLoc.LAYER_SCENERY, 0, 1, 1));
		found.add(new SceneLoc(loc[row(label, kind, "Camelot", -1)], 50, 61, 0, SceneLoc.LAYER_SCENERY, 0, 1, 1));
		found.add(new SceneLoc(loc[row(label, kind, "Not directed", -1)], 54, 58, 0, SceneLoc.LAYER_SCENERY, 0, 1, 1));
		int altar = row(label, kind, null, get("PohData", "ALTAR"));
		found.add(new SceneLoc(loc[altar + 4], 58, 58, 0, SceneLoc.LAYER_SCENERY, 0, 2, 1));
		found.add(new SceneLoc(loc[row(label, kind, "Lit", -1)], 57, 61, 0, SceneLoc.LAYER_SCENERY, 0, 1, 1));
		found.add(new SceneLoc(loc[row(label, kind, "Unlit", -1)], 61, 61, 0, SceneLoc.LAYER_SCENERY, 0, 1, 1));
		found.add(new SceneLoc(loc[row(label, kind, "Glory", -1)], 60, 55, 0, SceneLoc.LAYER_SCENERY, 0, 1, 1));
		set(p, "found", found);
		ground(0x5A4A36);
		manager.renderOverlays(W, H, Overlay.LAYER_SCENE);
		return found.size() + " pieces labelled";
	}

	static int row(String[] label, int[] kind, String text, int k) {
		for (int i = 0; i < label.length; i++) {
			if (text != null ? label[i].equals(text) : kind[i] == k) {
				return i;
			}
		}
		throw new IllegalStateException("no " + text);
	}

	static void place(int x, int z, int level) {
		client.sceneBaseTileX = x - 52;
		client.sceneBaseTileZ = z - 52;
		client.currentLevel = level;
		Client.localPlayer.field1157 = 52 * 128 + 64;
		Client.localPlayer.field1158 = 52 * 128 + 64;
	}

	/** A plain floor to judge the text on. */
	static void ground(int colour) {
		java.util.Arrays.fill(pixels, colour);
		Pix2D.bind(W, H, pixels);
	}

	static Component com(int id, int type) {
		Component c = new Component();
		c.id = id;
		c.type = type;
		Component.types[id] = c;
		Component.data[id] = new byte[0];
		return c;
	}

	static void centre(PixFont font, int x, int colour, String text, int y) {
		font.drawString(x - font.stringWid(text) / 2, colour, y, text);
	}

	static Plugin enable(String key) throws Exception {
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

	static int get(String table, String name) throws Exception {
		return ((Integer) getStatic(table, name)).intValue();
	}

	static Object getStatic(String table, String name) throws Exception {
		Field f = Class.forName("jagex2.client.plugin.builtin." + table).getDeclaredField(name);
		f.setAccessible(true);
		return f.get(null);
	}

	static void set(Object target, String name, Object value) throws Exception {
		Field f = target.getClass().getDeclaredField(name);
		f.setAccessible(true);
		f.set(target, value);
	}
}
