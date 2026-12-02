/*
 * Test for the World map plugin's layers.
 *
 * WHAT THIS GUARDS. A map layer is wrong in quiet ways that still draw tidy dots: a point on the
 * wrong tile or the wrong floor, a tooltip that says the wrong level, a shortcut coloured as though
 * you could use it, a layer that stays on the map after its switch is off, a tooltip that finds the
 * point next door. So the table (WorldMapPoints) is read row by row and held to places the content
 * names, and regenerated with --check when the content is beside this repo; the plugin's parse and
 * colouring are checked as arithmetic; MapLayers' replace, remove and hit test are checked with no
 * window; and the plugin is driven through the real PluginManager, so a switch turned off is a
 * layer gone from the map.
 *
 * Driven by tools/clienttests/run_worldmaplayerstest.py.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.WorldMapPoint;
import jagex2.client.worldmap.MapLayers;
import jagex2.client.worldmap.MapWindow;

public class WorldMapLayersTest {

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

	public static void main(String[] args) {
		System.out.println("1. the table");
		table();
		System.out.println();
		System.out.println("2. the plugin's points");
		points();
		System.out.println();
		System.out.println("3. the map's layers");
		layers();
		System.out.println();
		System.out.println("4. through the real manager");
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed - run with xvfb-run");
		} else {
			plugin();
		}
		System.out.println();
		System.out.println("5. the window and the source");
		source();
		System.out.println();
		System.out.println("6. against the content");
		content();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		System.exit(0);
	}

	// ---------------------------------------------------------------- 1

	/** The row whose first tooltip line is this, or null. */
	static WorldMapPoint find(String[] rows, String first) {
		for (int i = 0; i < rows.length; i++) {
			WorldMapPoint p = WorldMapPlugin.parse(rows[i], 0, 0);
			if (p != null && p.lines.length > 0 && p.lines[0].equals(first)) {
				return p;
			}
		}
		return null;
	}

	static boolean says(WorldMapPoint p, String line) {
		if (p == null) {
			return false;
		}
		for (int i = 0; i < p.lines.length; i++) {
			if (p.lines[i].equals(line)) {
				return true;
			}
		}
		return false;
	}

	static void table() {
		boolean all = true;
		int total = 0;
		for (int l = 0; l < WorldMapPlugin.LAYERS.length; l++) {
			WorldMapPlugin.Layer layer = WorldMapPlugin.LAYERS[l];
			check(layer.rows.length > 0, layer.title + " has points (" + layer.rows.length + ")");
			for (int i = 0; i < layer.rows.length; i++) {
				WorldMapPoint p = WorldMapPlugin.parse(layer.rows[i], 0, 0);
				total++;
				if (p == null || p.lines.length == 0 || p.lines[0].length() == 0 || p.level < 0 || p.level > 3
						|| p.x < 1000 || p.x > 4200 || p.z < 2400 || p.z > 13000) {
					all = false;
					System.out.println("         unreadable: " + layer.rows[i]);
				}
			}
			// One tile, one point: two rows on the same tile would draw one disc over the other,
			// and the tooltip could only ever find one of them.
			boolean distinct = true;
			for (int i = 0; i < layer.rows.length; i++) {
				for (int j = i + 1; j < layer.rows.length; j++) {
					if (layer.rows[i].split("\\|")[0].equals(layer.rows[j].split("\\|")[0])) {
						distinct = false;
					}
				}
			}
			check(distinct, "...no two of them on one tile");
		}
		check(all, "every row reads, with a name, in the world, on one of its four floors (" + total + ")");

		WorldMapPoint varrock = find(WorldMapPoints.TELEPORTS, "Varrock Teleport");
		check(varrock != null && varrock.x == 3213 && varrock.z == 3424 && says(varrock, "Magic 25"),
			"Varrock Teleport lands where its tele_coord says, 0_50_53_13_32, and needs Magic 25");
		WorldMapPoint watch = find(WorldMapPoints.TELEPORTS, "Watchtower Teleport");
		check(watch != null && watch.level == 2, "the Watchtower Teleport lands on the watchtower's top floor");
		boolean teleother = false;
		for (int i = 0; i < WorldMapPoints.TELEPORTS.length; i++) {
			teleother |= WorldMapPoints.TELEPORTS[i].indexOf("Teleother") >= 0 || WorldMapPoints.TELEPORTS[i].indexOf("Tele Group") >= 0;
		}
		check(!teleother, "Tele Other and the group spells are not points of their own");
		WorldMapPoint lumbridge = find(WorldMapPoints.TELEPORTS, "Lumbridge Teleport");
		check(says(lumbridge, "Ring of life"), "the Ring of life lands on the Lumbridge Teleport's spot, and is on the same point");
		boolean glory = false;
		for (int i = 0; i < WorldMapPoints.TELEPORTS.length; i++) {
			WorldMapPoint p = WorldMapPlugin.parse(WorldMapPoints.TELEPORTS[i], 0, 0);
			glory |= p != null && p.lines[0].equals("Amulet of glory") && says(p, "Edgeville") && p.x == 3087;
		}
		check(glory, "the amulet of glory's first destination is named from its own menu: Edgeville");

		WorldMapPoint cks = find(WorldMapPoints.FAIRY_RINGS, "Fairy ring CKS");
		check(cks != null && says(cks, "Canifis") && cks.x == 3447 && cks.z == 3470,
			"fairy ring CKS is at Canifis, where ^fairy_to_canifis puts you");
		check(WorldMapPoints.FAIRY_RINGS.length == FairyRingCodes.CODE.length,
			"every code Fairy rings can dial is a ring on the map, and no other");

		WorldMapPoint tunnel = null;
		for (int i = 0; i < WorldMapPoints.SHORTCUTS.length; i++) {
			WorldMapPoint p = WorldMapPlugin.parse(WorldMapPoints.SHORTCUTS[i], 0, 0);
			if (p != null && p.lines[0].equals("Underwall tunnel") && says(p, "Agility 26")) {
				tunnel = p;
			}
		}
		check(tunnel != null && tunnel.x == 2948 && Math.abs(tunnel.z - 3311) <= 2,
			"Falador's underwall tunnel needs Agility 26, both its ends one point");
		WorldMapPoint coal = find(WorldMapPoints.SHORTCUTS, "Log balance");
		check(coal != null && coal.level == 0 && says(coal, "Agility 20"),
			"the Coal truck log balance is on the ground, its bridge tile's level 1 lowered as the engine lowers it");
		boolean courses = false;
		for (int i = 0; i < WorldMapPoints.SHORTCUTS.length; i++) {
			courses |= WorldMapPoints.SHORTCUTS[i].indexOf("|Obstacle pipe|Agility 35") >= 0;
		}
		check(!courses, "the Barbarian course's pipe is a course, not a shortcut, and is not here");

		WorldMapPoint cook = find(WorldMapPoints.QUESTS, "Cook's Assistant");
		check(cook != null && Math.abs(cook.x - 3207) <= 3 && Math.abs(cook.z - 3214) <= 3 && cook.level == 0,
			"Cook's Assistant starts with the cook in Lumbridge castle's kitchen");
		check(find(WorldMapPoints.QUESTS, "Recipe For Disaster (Mountain Dwarf)") != null,
			"a quest that starts at a loc, a Recipe for Disaster guest, is there too");

		boolean allotment = false;
		for (int i = 0; i < WorldMapPoints.FARMING.length; i++) {
			allotment |= WorldMapPoints.FARMING[i].indexOf("Allotment x2, Flower patch, Herb patch") >= 0;
		}
		check(allotment, "an allotment site reads two allotments, a flower patch and a herb patch, named by the content");
		boolean willow = false;
		for (int i = 0; i < WorldMapPoints.RARE_TREES.length; i++) {
			willow |= WorldMapPoints.RARE_TREES[i].indexOf("Willow") >= 0 || WorldMapPoints.RARE_TREES[i].indexOf("|1|") >= 0;
		}
		check(!willow, "willows and plain trees are not rare");
		boolean essence = false;
		for (int i = 0; i < WorldMapPoints.MINING.length; i++) {
			essence |= WorldMapPoints.MINING[i].indexOf("Coal 30") >= 0;
		}
		check(essence, "mining sites say each ore and its level");
	}

	// ---------------------------------------------------------------- 2

	static void points() {
		WorldMapPoint p = WorldMapPlugin.parse("2948,3310,0|26|Underwall tunnel|Agility 26", -1, 40);
		check(p != null && p.colour == WorldMapPlugin.CAN_GREEN, "a 26 shortcut is green for a level-40 player");
		p = WorldMapPlugin.parse("2948,3310,0|26|Underwall tunnel|Agility 26", -1, 25);
		check(p != null && p.colour == WorldMapPlugin.CANNOT_RED, "and red for a level 25");
		p = WorldMapPlugin.parse("2948,3310,0|26|Underwall tunnel|Agility 26", -1, 26);
		check(p != null && p.colour == WorldMapPlugin.CAN_GREEN, "exactly the level is enough");
		p = WorldMapPlugin.parse("2948,3310,0|26|Underwall tunnel|Agility 26", 0, -1);
		check(p != null && p.colour == 0, "with no level to judge by, it is the layer's colour");
		check(p != null && p.x == 2948 && p.z == 3310 && p.level == 0 && p.lines.length == 2
			&& p.lines[0].equals("Underwall tunnel") && p.lines[1].equals("Agility 26"),
			"the row's tile, floor and tooltip lines come through as written");
		check(WorldMapPlugin.parse("not a row", 0, 0) == null && WorldMapPlugin.parse("1,2|x|y", 0, 0) == null,
			"a row that does not read is dropped, not a point at 0,0");

		List<WorldMapPoint> logged = WorldMapPlugin.points(WorldMapPlugin.SHORTCUTS, 1);
		int red = 0;
		for (int i = 0; i < logged.size(); i++) {
			if (logged.get(i).colour == WorldMapPlugin.CANNOT_RED) {
				red++;
			}
		}
		check(logged.size() == WorldMapPoints.SHORTCUTS.length && red == logged.size(),
			"a level-1 player sees every shortcut red");
		List<WorldMapPoint> out = WorldMapPlugin.points(WorldMapPlugin.SHORTCUTS, -1);
		boolean plain = true;
		for (int i = 0; i < out.size(); i++) {
			plain &= out.get(i).colour == 0;
		}
		check(plain, "logged out, every shortcut is the layer's green, not red");
		List<WorldMapPoint> quests = WorldMapPlugin.points(WorldMapPlugin.QUESTS, 1);
		boolean questsPlain = true;
		for (int i = 0; i < quests.size(); i++) {
			questsPlain &= quests.get(i).colour == 0;
		}
		check(questsPlain, "only shortcuts are judged by Agility");
	}

	// ---------------------------------------------------------------- 3

	static void layers() {
		List<MapLayers.Point> two = new ArrayList<MapLayers.Point>();
		two.add(new MapLayers.Point(3200, 3200, 0, 0, new String[] { "A <b>", "line" }));
		two.add(new MapLayers.Point(3210, 3200, 0, 0xFF0000, new String[] { "B" }));
		MapLayers.set("test:a", "Layer A", 0x00FF00, two);
		List<MapLayers.Layer> snapshot = MapLayers.all();
		check(snapshot.size() == 1 && snapshot.get(0).points.size() == 2 && snapshot.get(0).title.equals("Layer A"),
			"a layer is on the map with its points");
		MapLayers.set("test:b", "Layer B", 0x0000FF, two.subList(0, 1));
		MapLayers.set("test:a", "Layer A", 0x00FF00, two.subList(1, 2));
		List<MapLayers.Layer> now = MapLayers.all();
		check(now.size() == 2 && now.get(0).key.equals("test:a") && now.get(0).points.size() == 1,
			"setting it again replaces it whole, where it was in the key");
		check(snapshot.get(0).points.size() == 2, "a snapshot taken before is not changed under whoever holds it");
		MapLayers.set("test:b", "Layer B", 0x0000FF, new ArrayList<MapLayers.Point>());
		check(MapLayers.all().size() == 1, "an empty list takes a layer off");
		MapLayers.remove("test:a");
		check(MapLayers.all().isEmpty(), "and remove takes off the other");

		MapLayers.set("test:a", "Layer A", 0x00FF00, two);
		int zoom = 4;
		int originX = MapWindow.originAcross(800, 3205, zoom);
		int originZ = MapWindow.originDown(600, 3200, zoom);
		int ax = MapWindow.acrossOf(originX, 3200, zoom) + zoom / 2;
		int az = MapWindow.downOf(originZ, 3200, zoom) + zoom / 2;
		MapLayers.Point hit = MapLayers.near(MapLayers.all(), ax + 3, az - 2, originX, originZ, zoom, 0, 7);
		check(hit != null && hit.lines[0].equals("A <b>"), "the mouse a few pixels off a point finds it");
		check(MapLayers.near(MapLayers.all(), ax + 3, az - 2, originX, originZ, zoom, 1, 7) == null,
			"but not from another floor");
		check(MapLayers.near(MapLayers.all(), ax + 20, az, originX, originZ, zoom, 0, 7) == null,
			"and nothing between two points finds either");
		int bx = MapWindow.acrossOf(originX, 3210, zoom) + zoom / 2;
		hit = MapLayers.near(MapLayers.all(), bx - 4, az, originX, originZ, zoom, 0, 7);
		check(hit != null && hit.lines[0].equals("B"), "nearer to the second, it finds the second");
		String tip = MapLayers.tooltip(MapLayers.near(MapLayers.all(), ax, az, originX, originZ, zoom, 0, 7));
		check("<html><b>A &lt;b&gt;</b><br>line</html>".equals(tip),
			"the tooltip is its first line in bold and the rest under it, a plugin's markup escaped (" + tip + ")");
		MapLayers.remove("test:a");
	}

	// ---------------------------------------------------------------- 4

	static PluginManager.Entry entry;

	static void plugin() {
		Client client = new Client();
		client.ingame = false;
		PluginManager manager = new PluginManager(client, new Blank(), new Blank(), new Blank());
		manager.reload();
		for (PluginManager.Entry e : manager.getPlugins()) {
			if ("world-map".equals(e.key)) {
				entry = e;
			} else if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
		check(entry != null, "the World map plugin is there");
		if (entry == null) {
			return;
		}
		check(!entry.isEnabled(), "...and ships off, the way every addition does");
		check(MapLayers.all().isEmpty(), "off, it puts nothing on the map");
		manager.setEnabled(entry, true);
		List<MapLayers.Layer> on = MapLayers.all();
		check(on.size() == WorldMapPlugin.LAYERS.length, "turned on, every layer is on the map (" + on.size() + ")");
		int quests = -1;
		for (int i = 0; i < on.size(); i++) {
			if (on.get(i).key.equals(WorldMapPlugin.PREFIX + "quests")) {
				quests = on.get(i).points.size();
			}
		}
		check(quests == WorldMapPoints.QUESTS.length, "...the quest starts with all " + WorldMapPoints.QUESTS.length + " of theirs");
		set("mining", "false");
		manager.onClientTick(1);
		check(MapLayers.all().size() == WorldMapPlugin.LAYERS.length - 1 && !has(WorldMapPlugin.PREFIX + "mining"),
			"a layer's switch turned off takes that layer off the map");
		set("mining", "true");
		manager.onClientTick(2);
		check(has(WorldMapPlugin.PREFIX + "mining") && MapLayers.all().get(WorldMapPlugin.LAYERS.length - 1).key
				.equals(WorldMapPlugin.PREFIX + "mining"),
			"and on again puts it back, last in the key where it belongs");
		manager.setEnabled(entry, false);
		check(MapLayers.all().isEmpty(), "turning the plugin off takes every layer off the map");
		painted();
	}

	/**
	 * THE WINDOW REALLY PAINTS THEM. A source check can say the call is there; only pixels say it
	 * runs. A map with no squares at all - nothing to fetch - and one magenta point in the middle.
	 */
	static void painted() {
		jagex2.client.worldmap.WorldMap empty = new jagex2.client.worldmap.WorldMap(new jagex2.client.worldmap.WorldMap.Supply() {

			public int fileFor(int x, int z, int type) {
				return -1;
			}

			public void request(int file) {
			}

			public void prefetchAll() {
			}

			public int[] squares() {
				return new int[0];
			}
		});
		MapWindow window = new MapWindow(empty);
		window.centreOn(3200, 3200);
		List<MapLayers.Point> one = new ArrayList<MapLayers.Point>();
		one.add(new MapLayers.Point(3200, 3200, 0, 0, new String[] { "Here" }));
		MapLayers.set("test:paint", "Painted", 0xFF00FF, one);
		int with = magenta(window);
		MapLayers.remove("test:paint");
		int without = magenta(window);
		check(with > 20 && without == 0, "the window paints a layer's point, and stops when it is taken off ("
			+ with + " pixels, then " + without + ")");
		window.dispose();
	}

	static int magenta(MapWindow window) {
		java.awt.Container pane = window.getContentPane();
		pane.setSize(pane.getPreferredSize());
		layOut(pane);
		java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(pane.getWidth(), pane.getHeight(),
			java.awt.image.BufferedImage.TYPE_INT_RGB);
		java.awt.Graphics2D g = img.createGraphics();
		pane.paint(g);
		g.dispose();
		// AROUND THE POINT ONLY: the key in the corner draws the layer's colour too, and a check
		// that counted it would pass with the point never drawn.
		java.awt.Component view = pane.getComponent(0);
		int cx = view.getX() + view.getWidth() / 2;
		int cy = view.getY() + view.getHeight() / 2;
		int n = 0;
		for (int y = cy - 10; y <= cy + 10; y++) {
			for (int x = cx - 10; x <= cx + 10; x++) {
				if ((img.getRGB(x, y) & 0xFFFFFF) == 0xFF00FF) {
					n++;
				}
			}
		}
		return n;
	}

	static void layOut(java.awt.Container of) {
		of.doLayout();
		for (int i = 0; i < of.getComponentCount(); i++) {
			if (of.getComponent(i) instanceof java.awt.Container) {
				layOut((java.awt.Container) of.getComponent(i));
			}
		}
	}

	/** A font with nothing in it: nothing here draws, and the manager only wants three. */
	static final class Blank extends jagex2.graphics.PixFont {
	}

	static boolean has(String key) {
		List<MapLayers.Layer> all = MapLayers.all();
		for (int i = 0; i < all.size(); i++) {
			if (all.get(i).key.equals(key)) {
				return true;
			}
		}
		return false;
	}

	static void set(String key, String value) {
		List<PluginConfig.Item> items = entry.getConfig().getItems();
		for (int i = 0; i < items.size(); i++) {
			if (items.get(i).key.equals(key)) {
				check(entry.getConfig().set(items.get(i), value), "setting " + key + " to \"" + value + "\" is accepted");
				return;
			}
		}
		check(false, "there is a setting called " + key);
	}

	// ---------------------------------------------------------------- 5

	static void source() {
		String window = read(new File(System.getProperty("dp.root", "."), "src/main/java/jagex2/client/worldmap/MapWindow.java"));
		if (window == null) {
			skip("MapWindow.java not found from dp.root");
			return;
		}
		int icons = window.indexOf("MapWindow.this.drawIcons(g, originX, originZ, at,");
		int layers = window.indexOf("MapWindow.this.drawLayers(g, originX, originZ, at,");
		int labels = window.indexOf("MapWindow.this.drawLabels(g, originX, originZ, at,");
		check(icons >= 0 && layers > icons && labels > layers,
			"the window paints the layers over the cache's icons and under the place names");
		check(window.indexOf("View.this.setToolTipText(MapWindow.this.layerTip(") >= 0,
			"...and moving the mouse over the map asks for a layer's tooltip");
		check(window.indexOf("MapWindow.this.drawLayerKey(g, wide, high);") >= 0, "...and draws their key");
		String manager = read(new File(System.getProperty("dp.root", "."), "src/main/java/jagex2/client/plugin/PluginManager.java"));
		check(manager != null && manager.indexOf("\"jagex2.client.plugin.builtin.WorldMapPlugin\"") >= 0,
			"the plugin is in the built-in list");
	}

	// ---------------------------------------------------------------- 6

	static void content() {
		String root = System.getProperty("dp.root", ".");
		File content = new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
		if (!content.isDirectory()) {
			skip("no content repo at " + content + ", so the table cannot be checked against it");
			return;
		}
		try {
			ProcessBuilder pb = new ProcessBuilder(System.getProperty("dp.python", "python3"),
				"tools/worldmap/make_layers.py", "--check", "--content", content.getAbsolutePath());
			pb.directory(new File(root));
			pb.redirectErrorStream(true);
			Process proc = pb.start();
			java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
			byte[] buf = new byte[4096];
			int n;
			java.io.InputStream in = proc.getInputStream();
			while ((n = in.read(buf)) > 0) {
				out.write(buf, 0, n);
			}
			int code = proc.waitFor();
			check(code == 0, "WorldMapPoints is up to date with the content ("
				+ new String(out.toByteArray(), "UTF-8").trim() + ")");
		} catch (Throwable error) {
			check(false, "the generator ran (" + error + ")");
		}
		String engine = read(new File(System.getProperty("dp.engine", "../Engine-TS"), "src/engine/GameMap.ts"));
		if (engine == null) {
			skip("no Engine-TS beside this one, so the bridge rule cannot be checked");
		} else {
			check(engine.indexOf("const actualLevel: number = bridged ? level - 1 : level;") >= 0,
				"the engine still lowers a loc on a bridge tile a floor, which the table does too");
		}
	}

	static String read(File file) {
		try {
			return new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8").replace("\r\n", "\n");
		} catch (Exception missing) {
			return null;
		}
	}
}
