/*
 * What the Markers round's four tests share - GroundMarkersTest, ObjectMarkersTest,
 * PlayerIndicatorsTest and EntityHiderTest: a real Client with a real PluginManager and exactly one
 * plugin on, a flat scene with a camera above and behind so tiles project as shapes, players and
 * npcs put in the client's own arrays, the friends list and the clan channel filled as the server
 * fills them, and the settings menu built by the client's own buildSwapMenu.
 *
 * The font records rather than paints, as NpcIndicatorsTest's does: a name tag is a recorded call
 * with its text and colour, and everything with a shape - an outline, a fill, a minimap dot - is
 * pixels in the buffer.
 *
 * Constructing a Client needs a display (it extends Applet). Without one the suites say they
 * skipped instead of passing.
 */
package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.GameShell;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.event.SettingsMenuOpening;
import jagex2.config.LocType;
import jagex2.config.NpcType;
import jagex2.dash3d.ClientNpc;
import jagex2.dash3d.ClientPlayer;
import jagex2.dash3d.World3D;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix3D;
import jagex2.graphics.Pix8;
import jagex2.graphics.PixFont;

final class MarkersTesting {

	private MarkersTesting() {
	}

	static final int W = 512;
	static final int H = 334;
	static final int MID_X = 50;
	static final int MID_Z = 50;

	/** The minimap panel's size, as mapback.dat has it. */
	static final int MAP_W = 172;
	static final int MAP_H = 156;

	static int fails;
	static int passes;

	static void check(boolean ok, String what) {
		if (ok) {
			passes++;
			System.out.println("  ok   " + what);
		} else {
			fails++;
			System.out.println("FAIL   " + what);
		}
	}

	static void finish() {
		System.out.println();
		System.out.println(fails == 0 ? (passes + " CHECKS, ALL PASS") : (fails + " FAILED of " + (passes + fails)));
		System.exit(fails == 0 ? 0 : 1);
	}

	static Client client;
	static PluginManager manager;
	static PluginManager.Entry entry;
	static RecordingFont font;
	static int[] pixels = new int[W * H];
	static int[] mapPixels = new int[MAP_W * MAP_H];

	/**
	 * A client with only `key` on, in a flat scene. Exits 0 with a skip line where there is no
	 * display, which is what every Client-driven suite here does.
	 */
	static void setUp(String key) {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			System.out.println("  SKIP  no display, so a Client cannot be constructed - run with xvfb-run");
			System.out.println("ALL PASS (skipped)");
			System.exit(0);
		}
		client = new Client();
		client.ingame = true;
		client.levelHeightmap = new int[4][105][105];
		client.levelTileFlags = new byte[4][104][104];
		client.currentLevel = 0;
		client.sceneBaseTileX = 3200 - MID_X;
		client.sceneBaseTileZ = 3200 - MID_Z;
		client.scene = new World3D(client.levelHeightmap, 104, 4, 104);
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		Client.localPlayer.field1680 = true;
		Client.localPlayer.field1148 = 1;
		Client.localPlayer.field1157 = MID_X * 128 + 64;
		Client.localPlayer.field1158 = MID_Z * 128 + 64;
		camera(300, 900, 256, -900);
		Pix3D.zoom = 420;
		Pix3D.centerX = W / 2;
		Pix3D.centerY = H / 2;
		font = new RecordingFont();
		manager = new PluginManager(client, font, font, font);
		client.plugins = manager;
		manager.reload();
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals(key)) {
				entry = e;
			} else if (e.isEnabled()) {
				// Everything else off, so a mark, a pixel or a row can only have come from this plugin.
				manager.setEnabled(e, false);
			}
		}
		check(entry != null, "the " + key + " plugin is one of the built-ins");
		if (entry == null) {
			finish();
		}
		check(!entry.isEnabled(), "...and ships off, the way every addition does");
		manager.setEnabled(entry, true);
		check(entry.isEnabled(), "...and can be turned on");
		LocType.field1612 = new int[20000];
		LocType.field1636 = new LocType[20];
		for (int i = 0; i < 20; i++) {
			LocType.field1636[i] = new LocType();
			LocType.field1636[i].field1627 = -1;
		}
		minimap();
		manager.onClientTick(1);
	}

	/**
	 * A camera `away` units from the middle tile on bearing `yaw`, `up` above it, tilted `pitch`. Pitch
	 * 256 with `up` equal to `away` is 45 degrees down, which puts the middle tile dead centre.
	 */
	static void camera(int yaw, int away, int pitch, int up) {
		double bearing = yaw * 2.0 * Math.PI / 2048.0;
		client.cameraPitch = pitch;
		client.cameraYaw = yaw;
		client.cameraX = MID_X * 128 + 64 + (int) (away * Math.sin(bearing));
		client.cameraZ = MID_Z * 128 + 64 - (int) (away * Math.cos(bearing));
		client.cameraY = up;
	}

	/**
	 * The minimap as the client has it: a round hole in mapback (pixel 0 is the map, anything else
	 * the frame) and the map turned with the camera. Built rather than read, since there is no cache.
	 */
	static void minimap() {
		Pix8 back = allocate(Pix8.class);
		back.wi = MAP_W;
		back.hi = MAP_H;
		back.pixels = new byte[MAP_W * MAP_H];
		for (int y = 0; y < MAP_H; y++) {
			for (int x = 0; x < MAP_W; x++) {
				int dx = x - 98;
				int dy = y - 79;
				back.pixels[y * MAP_W + x] = (byte) (dx * dx + dy * dy <= 72 * 72 ? 0 : 1);
			}
		}
		client.imageMapback = back;
		client.minimapType = 0;
		client.orbitCameraYaw = 0;
		client.macroMinimapAngle = 0;
		client.macroMinimapZoom = 0;
	}

	@SuppressWarnings("unchecked")
	static <T> T allocate(Class<T> type) {
		try {
			java.lang.reflect.Field f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
			f.setAccessible(true);
			Object unsafe = f.get(null);
			return (T) unsafe.getClass().getMethod("allocateInstance", Class.class).invoke(unsafe, type);
		} catch (Throwable error) {
			throw new IllegalStateException("cannot allocate " + type + ": " + error);
		}
	}

	static PluginContext context() {
		try {
			java.lang.reflect.Field f = PluginManager.class.getDeclaredField("ctx");
			f.setAccessible(true);
			return (PluginContext) f.get(manager);
		} catch (Throwable error) {
			throw new IllegalStateException("cannot reach the context: " + error);
		}
	}

	static Object plugin() {
		try {
			java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
			field.setAccessible(true);
			return field.get(entry);
		} catch (Throwable error) {
			throw new IllegalStateException("cannot reach the plugin: " + error);
		}
	}

	// ------------------------------------------------------------------ frames

	/** One frame of one layer into a cleared viewport, with a cleared font. Returns what was written. */
	static List<Drawn> frame() {
		font.rows.clear();
		java.util.Arrays.fill(pixels, 0);
		Pix2D.bind(W, H, pixels);
		manager.renderOverlays(W, H, Overlay.LAYER_SCENE);
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);
		return new ArrayList<Drawn>(font.rows);
	}

	/** One frame of the minimap layer, into a cleared minimap-sized buffer. */
	static int[] minimapFrame() {
		java.util.Arrays.fill(mapPixels, 0);
		Pix2D.bind(MAP_W, MAP_H, mapPixels);
		manager.renderOverlays(MAP_W, MAP_H, Overlay.LAYER_MINIMAP);
		Pix2D.bind(W, H, pixels);
		return mapPixels;
	}

	static int count(int colour) {
		return count(pixels, colour);
	}

	static int count(int[] buffer, int colour) {
		int n = 0;
		for (int i = 0; i < buffer.length; i++) {
			if ((buffer[i] & 0xFFFFFF) == colour) {
				n++;
			}
		}
		return n;
	}

	/** Pixels of a colour within `half` of a point. */
	static int countNear(int[] buffer, int width, int height, int cx, int cy, int half, int colour) {
		int n = 0;
		for (int y = Math.max(0, cy - half); y < Math.min(height, cy + half + 1); y++) {
			for (int x = Math.max(0, cx - half); x < Math.min(width, cx + half + 1); x++) {
				if ((buffer[y * width + x] & 0xFFFFFF) == colour) {
					n++;
				}
			}
		}
		return n;
	}

	/** Pixels of a colour near a tile's projected centre. */
	static int countNearTile(int tileX, int tileZ, int half, int colour) {
		PluginContext ctx = context();
		if (!ctx.projectTile(tileX, tileZ, 0)) {
			return 0;
		}
		return countNear(pixels, W, H, ctx.getProjectedX(), ctx.getProjectedY(), half, colour);
	}

	// ------------------------------------------------------------------ people

	static int nextNpcId = 100;

	/** A player in players[]/playerIds[] the way the client's player update leaves one. */
	static ClientPlayer player(String name, int tileX, int tileZ) {
		ClientPlayer p = new ClientPlayer();
		p.name = name;
		p.field1680 = true;
		p.field1148 = 1;
		p.field1675 = 3;
		p.field1157 = tileX * 128 + 64;
		p.field1158 = tileZ * 128 + 64;
		int slot = client.playerCount + 1;
		client.players[slot] = p;
		client.playerIds[client.playerCount] = slot;
		client.playerCount++;
		return p;
	}

	static void clearPlayers() {
		for (int i = 0; i < client.playerCount; i++) {
			client.players[client.playerIds[i]] = null;
		}
		client.playerCount = 0;
	}

	/** An npc in npcs[]/npcIds[]; returns its index, which is what the follower slot names. */
	static int npc(String name, int tileX, int tileZ, boolean follower) {
		NpcType type = new NpcType();
		type.field1455 = name;
		type.field1431 = nextNpcId++;
		type.follower = follower;
		ClientNpc npc = new ClientNpc();
		npc.field1370 = type;
		npc.field1148 = 1;
		npc.field1157 = tileX * 128 + 64;
		npc.field1158 = tileZ * 128 + 64;
		int slot = client.npcCount + 10;
		client.npcs[slot] = npc;
		client.npcIds[client.npcCount] = slot;
		client.npcCount++;
		return slot;
	}

	static void clearNpcs() {
		for (int i = 0; i < client.npcCount; i++) {
			client.npcs[client.npcIds[i]] = null;
		}
		client.npcCount = 0;
		client.followerNpcIndex = -1;
	}

	/** The friends list as the server sends it, loaded (friendlistStatus 2). */
	static void friends(String... names) {
		client.friendlistStatus = 2;
		for (int i = 0; i < names.length; i++) {
			client.friendName[i] = names[i];
		}
		client.friendCount = names.length;
	}

	/** The clan channel's member list, base37 as the client keeps it. */
	static void clan(String... names) {
		try {
			java.lang.reflect.Field list = Client.class.getDeclaredField("clanMemberName37");
			list.setAccessible(true);
			long[] name37 = (long[]) list.get(client);
			for (int i = 0; i < names.length; i++) {
				name37[i] = jagex2.jstring.JString.toBase37(names[i]);
			}
			java.lang.reflect.Field count = Client.class.getDeclaredField("clanCount");
			count.setAccessible(true);
			count.setInt(client, names.length);
		} catch (Throwable error) {
			throw new IllegalStateException("cannot fill the clan channel: " + error);
		}
	}

	static void shift(boolean held) {
		client.actionKey[GameShell.KEY_SHIFT] = held ? 1 : 0;
	}

	// ------------------------------------------------------------------ the menu

	/** A menu the way the client builds one: Cancel at 0, the rest appended above it. */
	static void menu(String[] options, int[] actions, int[] a, int[] b, int[] c) {
		for (int i = 0; i < client.menuColour.length; i++) {
			client.menuColour[i] = 0;
		}
		client.menuOption[0] = "Cancel";
		client.menuAction[0] = 1016;
		client.menuSize = 1;
		for (int i = 0; i < options.length; i++) {
			client.menuOption[client.menuSize] = options[i];
			client.menuAction[client.menuSize] = actions[i];
			client.menuParamA[client.menuSize] = a == null ? 0 : a[i];
			client.menuParamB[client.menuSize] = b == null ? 0 : b[i];
			client.menuParamC[client.menuSize] = c == null ? 0 : c[i];
			client.menuSize++;
		}
	}

	/** The client's own shift-right-click: whether it turned the menu into the settings menu. */
	static boolean buildSwapMenu() {
		return ((Boolean) call(client, "buildSwapMenu", new Class<?>[0])).booleanValue();
	}

	/** Chooses a row of the settings menu, as the client does on a click. */
	static void choose(int row) {
		call(client, "applySwapChoice", new Class<?>[] { int.class }, Integer.valueOf(row));
	}

	/** The row of the menu as it stands whose text is exactly this, or -1. */
	static int row(String text) {
		for (int i = 0; i < client.menuSize; i++) {
			if (text.equals(client.menuOption[i])) {
				return i;
			}
		}
		return -1;
	}

	static String menuText() {
		StringBuilder out = new StringBuilder();
		for (int i = client.menuSize - 1; i >= 0; i--) {
			out.append(out.length() > 0 ? " | " : "").append(jagex2.client.DevLog.stripTags(client.menuOption[i]));
		}
		return out.toString();
	}

	static List<SettingsMenuOpening.Row> settingsMenu(boolean world, SettingsMenuOpening.Target... targets) {
		List<SettingsMenuOpening.Target> list = new ArrayList<SettingsMenuOpening.Target>();
		for (int i = 0; i < targets.length; i++) {
			list.add(targets[i]);
		}
		return manager.onSettingsMenuOpening(list, world, 32);
	}

	static Object call(Object target, String name, Class<?>[] types, Object... args) {
		try {
			java.lang.reflect.Method m = target.getClass().getDeclaredMethod(name, types);
			m.setAccessible(true);
			return m.invoke(target, args);
		} catch (java.lang.reflect.InvocationTargetException thrown) {
			throw new IllegalStateException(name + " threw " + thrown.getCause(), thrown.getCause());
		} catch (Throwable error) {
			throw new IllegalStateException("cannot call " + name + ": " + error);
		}
	}

	// ------------------------------------------------------------------ settings

	static void set(String key, String value) {
		PluginConfig.Item item = setting(key);
		check(item != null && entry.getConfig().set(item, value), "setting " + key + " to \"" + value + "\" is accepted");
	}

	static PluginConfig.Item setting(String key) {
		List<PluginConfig.Item> items = entry.getConfig().getItems();
		for (int i = 0; i < items.size(); i++) {
			if (items.get(i).key.equals(key)) {
				return items.get(i);
			}
		}
		return null;
	}

	static boolean bool(String key) {
		PluginConfig.Item item = setting(key);
		return item != null && item.booleanValue();
	}

	static int number(String key) {
		PluginConfig.Item item = setting(key);
		return item == null ? -1 : item.intValue();
	}

	static String text(String key) {
		PluginConfig.Item item = setting(key);
		return item == null ? "" : item.stringValue();
	}

	static boolean hasChoice(String key, String choice) {
		PluginConfig.Item item = setting(key);
		if (item == null) {
			return false;
		}
		String[] choices = item.choices();
		for (int i = 0; i < choices.length; i++) {
			if (choices[i].equals(choice)) {
				return true;
			}
		}
		return false;
	}

	/** Every setting's name and description: what a player reads, for the words checks. */
	static String playerFacingText() {
		StringBuilder out = new StringBuilder();
		for (PluginConfig.Item item : entry.getConfig().getItems()) {
			out.append(item.name).append(' ').append(item.description).append(' ');
		}
		out.append(entry.name).append(' ').append(entry.description);
		return out.toString();
	}

	/** Words that must never be in front of a player. */
	static final String[] BANNED = { "bot", "sim", "automat", " ai ", "robot", "macro" };

	static void wordsCheck() {
		String said = " " + playerFacingText().toLowerCase() + " ";
		String found = "";
		for (int i = 0; i < BANNED.length; i++) {
			int at = said.indexOf(BANNED[i]);
			// "bot" inside "both" or "bottom" is not the word.
			while (at >= 0 && BANNED[i].equals("bot") && at + 3 < said.length() && Character.isLetter(said.charAt(at + 3))) {
				at = said.indexOf(BANNED[i], at + 1);
			}
			while (at >= 0 && BANNED[i].equals("sim") && at + 3 < said.length() && Character.isLetter(said.charAt(at + 3))) {
				at = said.indexOf(BANNED[i], at + 1);
			}
			if (at >= 0) {
				found += BANNED[i] + " ";
			}
		}
		check(found.length() == 0, "no setting, name or description talks about automation ("
			+ (found.length() == 0 ? "none" : found.trim()) + ")");
	}

	static String read(String path) {
		try {
			return new String(java.nio.file.Files.readAllBytes(
				new java.io.File(System.getProperty("dp.root", "."), path).toPath()), "UTF-8").replace("\r\n", "\n");
		} catch (Throwable missing) {
			check(false, "cannot read " + path + " (" + missing + ")");
			return "";
		}
	}

	// ------------------------------------------------------------------ the font

	/** One drawn string, as the font saw it. */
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

		public String toString() {
			return text + "@" + x + "," + y;
		}
	}

	/** Paints nothing and records every call, because recording it IS the measurement. */
	static final class RecordingFont extends PixFont {

		final List<Drawn> rows = new ArrayList<Drawn>();

		RecordingFont() {
			this.height = 12;
			java.util.Arrays.fill(this.charAdvance, 4);
		}

		public int stringWid(String text) {
			return text == null ? 0 : text.length() * 4;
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

	/** The recorded strings in one colour, ignoring the black of a drop shadow. */
	static List<Drawn> inColour(List<Drawn> drawn, int colour) {
		List<Drawn> out = new ArrayList<Drawn>();
		for (int i = 0; i < drawn.size(); i++) {
			if ((drawn.get(i).colour & 0xFFFFFF) == colour) {
				out.add(drawn.get(i));
			}
		}
		return out;
	}
}
