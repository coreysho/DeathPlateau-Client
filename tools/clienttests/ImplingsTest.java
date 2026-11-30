/*
 * Headless test for the Implings plugin.
 *
 * WHAT THIS GUARDS. An impling is an npc id, and which ids are which type is the content's: two of
 * each (the Gielinor one and Puro-Puro's), no crystal impling, and an invisible spawner that turns
 * into one. A table one off marks every baby as a young one, in the right colour for the wrong
 * thing, and nothing anywhere throws. So the marks are drawn through the real PluginManager and
 * read back off a recording font, the notice is counted in the chatbox, and the ids, names and
 * Puro-Puro's fixed spawns are read back out of DeathPlateau-Content when it is beside this repo.
 */
package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import jagex2.client.Client;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginApi;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.PluginManager;
import jagex2.config.NpcType;
import jagex2.dash3d.ClientNpc;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix3D;
import jagex2.graphics.PixFont;

public class ImplingsTest {

	static final int W = 512;
	static final int H = 334;
	static final int MID_X = 64;
	static final int MID_Z = 64;

	static int fails;
	static int skips;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String why) {
		System.out.println("  skip " + why);
		skips++;
	}

	static Client client;
	static PluginManager manager;
	static PluginManager.Entry entry;
	static RecordingFont font;
	static int[] pixels = new int[W * H];

	public static void main(String[] args) {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			System.out.println("  SKIP  no display, so a Client cannot be constructed - run with xvfb-run");
			System.exit(2);
		}
		setUp();
		System.out.println("1. the settings");
		settings();
		System.out.println();
		System.out.println("2. which npc is which");
		types();
		System.out.println();
		System.out.println("3. the marks");
		marks();
		System.out.println();
		System.out.println("4. the notification");
		notification();
		System.out.println();
		System.out.println("5. Puro-Puro's spawns");
		spawns();
		System.out.println();
		System.out.println("6. against the content");
		content();
		System.out.println();
		if (fails == 0) {
			System.out.println("ALL PASS" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		} else {
			System.out.println(fails + " FAILED");
		}
		System.exit(fails == 0 ? 0 : 1);
	}

	static void setUp() {
		client = new Client();
		client.levelHeightmap = new int[4][105][105];
		client.levelTileFlags = new byte[4][104][104];
		client.currentLevel = 0;
		client.cameraPitch = 0;
		client.cameraYaw = 0;
		client.cameraX = MID_X * 128 + 64;
		client.cameraZ = MID_Z * 128 + 64 - 1024;
		client.cameraY = -24;
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.field1157 = MID_X * 128;
		Client.localPlayer.field1158 = MID_Z * 128;
		Pix3D.zoom = 512;
		Pix3D.centerX = W / 2;
		Pix3D.centerY = H / 2;
		font = new RecordingFont();
		manager = new PluginManager(client, font, font, font);
		manager.reload();
		for (PluginManager.Entry e : manager.getPlugins()) {
			if ("implings".equals(e.key)) {
				entry = e;
			} else if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
		check(entry != null && entry.name.equals("Implings"), "Implings is its own row in the plugin list");
		if (entry == null) {
			System.out.println("1 FAILED");
			System.exit(1);
		}
		check(!entry.isEnabled(), "and starts switched off");
		manager.setEnabled(entry, true);
	}

	static final String[] KEYS = { "baby", "young", "gourmet", "earth", "essence", "eclectic", "nature", "magpie",
		"ninja", "dragon", "lucky" };

	/** RuneLite's ImplingsConfig colours, in KEYS' order. */
	static final String[] COLOURS = { "B18FB3", "AFA488", "A98362", "3E5640", "20595A", "919B45", "5C8A5F", "8E8E13",
		"47464B", "D2554B", "660765" };

	static void settings() {
		for (int i = 0; i < KEYS.length; i++) {
			String want = i >= 9 ? ImplingsPlugin.HIGHLIGHT : ImplingsPlugin.NONE;
			check(want.equals(text("show" + KEYS[i])), KEYS[i] + " implings start at " + want + ", as RuneLite's");
			check(COLOURS[i].equalsIgnoreCase(text(KEYS[i] + "Color")), KEYS[i] + " is RuneLite's colour " + COLOURS[i]);
		}
		check(text("showCrystal") == null, "no crystal implings: this game has no Prifddinas");
		check("false".equals(text("showspawn")) && "FFFFFF".equalsIgnoreCase(text("spawnColor")),
			"spawn locations off, in white");
		check(text("showname") == null, "no minimap names: plugins cannot draw there");
		PluginConfig.Item mode = item("showbaby");
		check(mode != null && java.util.Arrays.equals(mode.choices(),
			new String[] { ImplingsPlugin.NONE, ImplingsPlugin.HIGHLIGHT, ImplingsPlugin.NOTIFY }),
			"each type is None, Highlight or Notify");
		PluginDescriptor d = ImplingsPlugin.class.getAnnotation(PluginDescriptor.class);
		check(d != null && d.apiLevel() == 17 && PluginApi.supports(17), "it asks for API level 17, which this client has");
	}

	static void types() {
		for (int i = 0; i < ImplingsPlugin.TYPES.length; i++) {
			check(ImplingsPlugin.type(4500 + i) == i && ImplingsPlugin.type(4511 + i) == i,
				ImplingsPlugin.TYPES[i] + ": npc " + (4500 + i) + " and Puro-Puro's " + (4511 + i));
		}
		check(ImplingsPlugin.type(4499) == -1 && ImplingsPlugin.type(4522) == -1 && ImplingsPlugin.type(4528) == -1,
			"the npcs either side, the spawners and the controller are no impling");
		check(ImplingsPlugin.message(9).equals("Dragon impling is in the area"), "the notice is RuneLite's words");
	}

	static void marks() {
		restore();
		spawn("Dragon impling", 4509, MID_X, MID_Z);
		List<Drawn> f = frame();
		Drawn d = find(f, "Dragon impling");
		check(d != null && d.colour == 0xD2554B, "a dragon impling is named over it in its colour, out of the box");
		check(colourPainted(0xD2554B), "and its tile is outlined in it");
		clearNpcs();
		spawn("Baby impling", 4500, MID_X, MID_Z);
		check(find(frame(), "Baby impling") == null && !colourPainted(0xB18FB3), "a baby impling is left alone at None");
		set("showbaby", ImplingsPlugin.HIGHLIGHT);
		d = find(frame(), "Baby impling");
		check(d != null && d.colour == 0xB18FB3, "set to Highlight, it is marked in its colour");
		set("babyColor", "00FFFF");
		d = find(frame(), "Baby impling");
		check(d != null && d.colour == 0x00FFFF, "in the colour the setting says");
		set("showbaby", ImplingsPlugin.NOTIFY);
		check(find(frame(), "Baby impling") != null, "Notify marks it too, as RuneLite's does");
		clearNpcs();
		spawn("Baby impling", 4511, MID_X, MID_Z);
		check(find(frame(), "Baby impling") != null, "Puro-Puro's baby impling is the same setting");
		clearNpcs();
		spawn("Goblin", 2, MID_X, MID_Z);
		check(frame().isEmpty(), "anything else is nothing to do with it");
		clearNpcs();
	}

	static void notification() {
		restore();
		set("showbaby", ImplingsPlugin.NOTIFY);
		spawn("Baby impling", 4500, MID_X, MID_Z);
		sleep(1600);
		int before = chatLines();
		tick();
		check(chatLines() == before, "the first look says nothing, though a baby impling is there");
		clearNpcs();
		tick();
		sleep(1600);
		before = chatLines();
		spawn("Baby impling", 4500, MID_X, MID_Z);
		tick();
		check(chatLines() == before + 1 && lastLine().equals("Baby impling is in the area"),
			"one arriving at Notify says \"Baby impling is in the area\"");
		sleep(1600);
		before = chatLines();
		tick();
		check(chatLines() == before, "and nothing while it is still there");
		sleep(1600);
		spawn("Baby impling", 4511, MID_X + 1, MID_Z);
		before = chatLines();
		tick();
		check(chatLines() == before + 1, "a second one arriving is a second notice");
		clearNpcs();
		tick();
		set("showbaby", ImplingsPlugin.HIGHLIGHT);
		sleep(1600);
		before = chatLines();
		spawn("Baby impling", 4500, MID_X, MID_Z);
		tick();
		check(chatLines() == before, "at Highlight an arrival says nothing");
		clearNpcs();
		tick();
		set("showbaby", ImplingsPlugin.NOTIFY);
		sleep(1600);
		before = chatLines();
		spawn("Young impling", 4501, MID_X, MID_Z);
		tick();
		check(chatLines() == before, "another type, at None, says nothing");
		clearNpcs();
		tick();
	}

	static void spawns() {
		restore();
		check(ImplingsPlugin.inPuroPuro(2560, 4288) && ImplingsPlugin.inPuroPuro(2623, 4351)
			&& !ImplingsPlugin.inPuroPuro(2559, 4300) && !ImplingsPlugin.inPuroPuro(2600, 4352),
			"Puro-Puro is the map square 40_67, edge to edge");
		check(ImplingsPlugin.nearEnough(2563, 4291, 2563 + 31, 4291) && !ImplingsPlugin.nearEnough(2563, 4291, 2563 + 32, 4291),
			"a spawn is drawn under 32 tiles away, RuneLite's range");
		check(ImplingsPlugin.SPAWNS.length == 51, "51 fixed spawns in the maze");

		// Stand on the first baby spawn, which the camera is pointed at.
		int[] spawn = ImplingsPlugin.SPAWNS[0];
		client.sceneBaseTileX = spawn[1] - MID_X;
		client.sceneBaseTileZ = spawn[2] - MID_Z;
		set("showbaby", ImplingsPlugin.HIGHLIGHT);
		check(find(frame(), "Baby") == null, "spawn locations off: nothing");
		set("showspawn", "true");
		Drawn d = find(frame(), "Baby");
		check(d != null && d.colour == 0xFFFFFF, "on, in Puro-Puro: the baby spawn is labelled, in the spawn colour");
		set("spawnColor", "FF00FF");
		d = find(frame(), "Baby");
		check(d != null && d.colour == 0xFF00FF, "the spawn colour is the setting's");
		set("showbaby", ImplingsPlugin.NONE);
		check(find(frame(), "Baby") == null, "a type at None has its spawns hidden too");
		set("showbaby", ImplingsPlugin.HIGHLIGHT);
		// Four tiles west of that spawn: just outside the maze's square, the spawn in plain view.
		client.sceneBaseTileX = spawn[1] - 4 - MID_X;
		check(find(frame(), "Baby") == null, "standing just outside Puro-Puro, its spawns are not drawn");
		client.sceneBaseTileX = spawn[1] - MID_X;
		check(find(frame(), "Baby") != null, "...and one step back in, they are");
		client.sceneBaseTileX = 3200 - MID_X;
		client.sceneBaseTileZ = 3200 - MID_Z;
		check(frame().isEmpty(), "out of Puro-Puro, no spawns");
		client.sceneBaseTileX = 0;
		client.sceneBaseTileZ = 0;
	}

	static void content() {
		String root = System.getProperty("dp.root", ".");
		String named = System.getProperty("dp.content", "");
		java.io.File dir = named.length() > 0 ? new java.io.File(named)
			: new java.io.File(new java.io.File(root).getAbsoluteFile().getParentFile(), "DeathPlateau-Content");
		if (!dir.isDirectory()) {
			skip("no content repo beside this one, so the ids cannot be checked against it");
			return;
		}
		String pack = "\n" + file(dir, "pack/npc.pack");
		for (int i = 0; i < KEYS.length; i++) {
			check(pack.indexOf("\n" + (ImplingsPlugin.WORLD_FIRST + i) + "=impling_" + KEYS[i] + "\n") >= 0
				&& pack.indexOf("\n" + (ImplingsPlugin.PURO_FIRST + i) + "=impling_" + KEYS[i] + "_puro\n") >= 0,
				"npc " + (ImplingsPlugin.WORLD_FIRST + i) + " is impling_" + KEYS[i] + ", "
					+ (ImplingsPlugin.PURO_FIRST + i) + " impling_" + KEYS[i] + "_puro");
		}
		String npcs = file(dir, "scripts/skill_hunter/configs/hunter_implings.npc");
		boolean names = true;
		for (int i = 0; i < KEYS.length; i++) {
			int at = npcs.indexOf("[impling_" + KEYS[i] + "]\nname=" + ImplingsPlugin.TYPES[i] + " impling\n");
			int tier = npcs.indexOf("param=impling_tier," + (i + 1) + "\n", at);
			names &= at >= 0 && tier > at;
		}
		check(names, "each type's name and impling_tier are the content's, in this order");
		check(npcs.indexOf("[impling_crystal") < 0, "and there is no crystal impling");

		String map = file(dir, "maps/m40_67.jm2");
		int at = map.indexOf("==== NPC ====\n");
		int end = at < 0 ? -1 : map.indexOf("\n====", at + 5);
		String section = at < 0 ? "" : end < 0 ? map.substring(at) : map.substring(at, end);
		Set<String> inMap = new HashSet<String>();
		for (String line : section.split("\n")) {
			java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+) (\\d+) (\\d+): (\\d+)").matcher(line);
			if (m.find()) {
				int id = Integer.parseInt(m.group(4));
				if (id >= ImplingsPlugin.PURO_FIRST && id < ImplingsPlugin.PURO_FIRST + KEYS.length) {
					check(m.group(1).equals("0"), "a fixed impling on level 0: " + line.trim());
					inMap.add(id + "," + (40 * 64 + Integer.parseInt(m.group(2))) + "," + (67 * 64 + Integer.parseInt(m.group(3))));
				}
			}
		}
		Set<String> inPlugin = new HashSet<String>();
		for (int i = 0; i < ImplingsPlugin.SPAWNS.length; i++) {
			inPlugin.add(ImplingsPlugin.SPAWNS[i][0] + "," + ImplingsPlugin.SPAWNS[i][1] + "," + ImplingsPlugin.SPAWNS[i][2]);
		}
		check(!inMap.isEmpty() && inMap.equals(inPlugin),
			"the spawn table is exactly maps/m40_67.jm2's fixed implings (" + inMap.size() + " in the map)");
		String script = file(dir, "scripts/skill_hunter/scripts/hunter_implings.rs2");
		check(script.indexOf("npc_changetype(enum(int, npc, impling_puro_by_tier, $kind), 6000);") >= 0,
			"the rest are spawners that turn into an impling, which is what a new one in view is");
	}

	// ---------------------------------------------------------------- the client under it

	static String text(String key) {
		PluginConfig.Item item = item(key);
		return item == null ? null : item.stringValue();
	}

	static PluginConfig.Item item(String key) {
		for (PluginConfig.Item item : entry.getConfig().getItems()) {
			if (item.key.equals(key)) {
				return item;
			}
		}
		return null;
	}

	static void set(String key, String value) {
		PluginConfig.Item item = item(key);
		check(item != null && entry.getConfig().set(item, value), "set " + key + " to " + value);
	}

	static void restore() {
		for (int i = 0; i < KEYS.length; i++) {
			PluginConfig.Item mode = item("show" + KEYS[i]);
			entry.getConfig().set(mode, i >= 9 ? ImplingsPlugin.HIGHLIGHT : ImplingsPlugin.NONE);
			entry.getConfig().set(item(KEYS[i] + "Color"), COLOURS[i]);
		}
		entry.getConfig().set(item("showspawn"), "false");
		entry.getConfig().set(item("spawnColor"), "FFFFFF");
		clearNpcs();
	}

	static void spawn(String name, int id, int tileX, int tileZ) {
		NpcType type = new NpcType();
		type.field1455 = name;
		type.field1442 = 0;
		type.field1431 = id;
		ClientNpc npc = new ClientNpc();
		npc.field1370 = type;
		npc.field1148 = 1;
		npc.field1157 = tileX * 128 + 64;
		npc.field1158 = tileZ * 128 + 64;
		int slot = client.npcCount;
		client.npcs[slot] = npc;
		client.npcIds[slot] = slot;
		client.npcCount = slot + 1;
	}

	static void clearNpcs() {
		for (int i = 0; i < client.npcCount; i++) {
			client.npcs[client.npcIds[i]] = null;
		}
		client.npcCount = 0;
	}

	static int ticks = 1;

	static void tick() {
		manager.onClientTick(ticks++);
		manager.onGameTick();
	}

	static int chatLines() {
		int n = 0;
		for (int i = 0; i < client.messageText.length; i++) {
			if (client.messageText[i] != null) {
				n++;
			}
		}
		return n;
	}

	/** The newest line in the chatbox: the client shifts its buffer down, newest at 0. */
	static String lastLine() {
		String line = client.messageText[0];
		return line == null ? "" : line;
	}

	static void sleep(long ms) {
		try {
			Thread.sleep(ms);
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		}
	}

	static List<Drawn> frame() {
		font.rows.clear();
		java.util.Arrays.fill(pixels, 0);
		Pix2D.bind(W, H, pixels);
		manager.renderOverlays(W, H, Overlay.LAYER_SCENE);
		return new ArrayList<Drawn>(font.rows);
	}

	static boolean colourPainted(int rgb) {
		frame();
		for (int i = 0; i < pixels.length; i++) {
			if ((pixels[i] & 0xFFFFFF) == rgb) {
				return true;
			}
		}
		return false;
	}

	static Drawn find(List<Drawn> rows, String text) {
		for (Drawn d : rows) {
			if (d.text.equals(text)) {
				return d;
			}
		}
		return null;
	}

	static String file(java.io.File dir, String rel) {
		try {
			byte[] bytes = java.nio.file.Files.readAllBytes(new java.io.File(dir, rel).toPath());
			return new String(bytes, "UTF-8").replace("\r\n", "\n");
		} catch (Throwable missing) {
			return "";
		}
	}

	static final class Drawn {

		final int x;
		final int y;
		final int colour;
		final String text;

		Drawn(int x, int y, int colour, String text) {
			this.x = x;
			this.y = y;
			this.colour = colour;
			this.text = text;
		}
	}

	/** Paints nothing and records every call, because recording it IS the measurement. */
	static final class RecordingFont extends PixFont {

		static final int ADVANCE = 4;

		final List<Drawn> rows = new ArrayList<Drawn>();

		RecordingFont() {
			this.height = 12;
			java.util.Arrays.fill(this.charAdvance, ADVANCE);
		}

		public int stringWid(String text) {
			return text == null ? 0 : text.length() * ADVANCE;
		}

		public int stringWidTag(String text) {
			return this.stringWid(text);
		}

		public void drawStringTag(int colour, int x, int y, boolean shadow, String text) {
			this.rows.add(new Drawn(x, y, colour, text));
		}

		public void drawString(int x, int colour, int y, String text) {
			this.rows.add(new Drawn(x, y, colour, text));
		}
	}
}
