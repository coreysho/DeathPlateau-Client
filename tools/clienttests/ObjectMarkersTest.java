// Driven by tools/clienttests/run_objectmarkerstest.py.
package jagex2.client.plugin.builtin;

import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.SceneLoc;
import jagex2.client.plugin.event.MenuOptionClicked;
import jagex2.config.LocType;
import jagex2.dash3d.Model;
import jagex2.dash3d.Sprite;
import jagex2.dash3d.Square;

import static jagex2.client.plugin.builtin.MarkersTesting.*;

/**
 * Headless test for Object markers, through a real Client and PluginManager.
 *
 * THE LOC IS A REAL SCENE ENTRY WITH A REAL MODEL: a box of eight vertices, three tiles tall, on a
 * square of the client's own World3D the way the map decode leaves one, with a LocType primed so
 * findLocs can size it. That is what makes "the outline is the object's shape" an assertion about
 * PluginContext.getLocHull projecting a model the way the scene does, rather than about a polygon
 * the test made up - and the outline reaching well above the tile is the difference between a
 * hull and a tile outline.
 *
 * THE MENU IS THE CLIENT'S: rows with the loc's own action ids and parameters, turned into the
 * settings menu by the client's own buildSwapMenu, so getMenuTarget is read the way it is in game.
 */
public class ObjectMarkersTest {

	static final int YELLOW = 0xFFFF00;
	static final int CYAN = 0x00FFFF;

	static final int TREE = 1276;
	static final int TABLE = 595;

	/** The tree's tile, one east of the middle, and its world coordinates. */
	static final int TX = MID_X + 1;
	static final int TZ = MID_Z;

	static ObjectMarkersPlugin plugin;

	public static void main(String[] args) {
		setUp("object-markers");
		plugin = (ObjectMarkersPlugin) plugin();
		locType(0, TREE, 1, 1);
		locType(1, TABLE, 2, 1);
		System.out.println("1. the settings");
		settingTests();
		System.out.println("2. the outline of a shape");
		hullTests();
		System.out.println("3. marking an object with shift-right-click");
		markTests();
		System.out.println("4. on screen");
		drawTests();
		System.out.println("5. the colour, unmarking, and the saved text");
		editTests();
		finish();
	}

	static void locType(int slot, int id, int width, int length) {
		LocType.field1636[slot].field1627 = id;
		LocType.field1636[slot].field1655 = width;
		LocType.field1636[slot].field1629 = length;
	}

	/** A box `tall` units high and `half` either side of its middle, as a model's eight vertices. */
	static Model box(int half, int tall) {
		Model m = new Model(0);
		m.field1195 = 8;
		m.field1196 = new int[8];
		m.field1197 = new int[8];
		m.field1198 = new int[8];
		for (int i = 0; i < 8; i++) {
			m.field1196[i] = (i & 1) == 0 ? -half : half;
			m.field1198[i] = (i & 2) == 0 ? -half : half;
			m.field1197[i] = (i & 4) == 0 ? 0 : -tall;
		}
		return m;
	}

	/** Scenery on a square the way the map decode leaves it, with a model to draw. */
	static Sprite putScenery(int id, int tileX, int tileZ, int width, Model model) {
		Square square = client.scene.field1018[0][tileX][tileZ];
		if (square == null) {
			square = new Square(0, tileX, tileZ);
			client.scene.field1018[0][tileX][tileZ] = square;
		}
		Sprite sprite = new Sprite();
		sprite.field88 = id << 14 | tileZ << 7 | tileX | 2 << 29;
		sprite.field82 = tileX;
		sprite.field84 = tileZ;
		sprite.field83 = tileX + width - 1;
		sprite.field85 = tileZ;
		sprite.field78 = tileX * 128 + width * 64;
		sprite.field79 = tileZ * 128 + 64;
		sprite.field77 = 0;
		sprite.field80 = model;
		square.field1391[square.field1390++] = sprite;
		return sprite;
	}

	static void clearScene() {
		client.scene = new jagex2.dash3d.World3D(client.levelHeightmap, 104, 4, 104);
	}

	// ---------------------------------------------------------------- 1

	static void settingTests() {
		check(text("objects").length() == 0, "nothing is marked out of the box");
		check(text("colour").equals("FFFF00") && bool("rememberColour"), "yellow, and each keeps its own");
		check(bool("hull") && !bool("tile"), "the shape is outlined, the tiles are not");
		check(number("borderWidth") == 2 && number("fillOpacity") == 20, "two pixels, a faint fill");
		check(setting("colour").isColour() && setting("objects").isString(), "a swatch, and the saved text");
		wordsCheck();
		int count = entry.getConfig().getItems().size();
		check(read("plugins/README.md").indexOf("Object markers has seven settings") >= 0 && count == 7,
			"the README says how many settings Object markers has, which is " + count);
	}

	// ---------------------------------------------------------------- 2

	static void hullTests() {
		int[] xs = { 0, 10, 10, 0, 5, 5, 10 };
		int[] ys = { 0, 0, 10, 10, 5, 5, 0 };
		int[] hull = callHull(xs, ys, xs.length);
		check(hull != null && hull.length == 8, "the hull of a square with a point inside and repeats is its four corners ("
			+ (hull == null ? "null" : hull.length / 2) + ")");
		int[] line = callHull(new int[] { 0, 5, 10 }, new int[] { 0, 5, 10 }, 3);
		check(line != null && line.length == 4, "three points on a line make a two-point hull, not a sliver");
		int[] one = callHull(new int[] { 7 }, new int[] { 9 }, 1);
		check(one != null && one.length == 2 && one[0] == 7 && one[1] == 9, "and one point is itself");

		clearScene();
		putScenery(TREE, TX, TZ, 1, box(50, 200));
		PluginContext ctx = context();
		List<SceneLoc> found = ctx.findLocs(new int[] { TREE });
		check(found.size() == 1, "findLocs finds the tree");
		int[] shape = ctx.getLocHull(found.get(0));
		check(shape != null && shape.length >= 8, "getLocHull gives its outline (" + (shape == null ? 0 : shape.length / 2) + " corners)");
		if (shape == null) {
			return;
		}
		int top = Integer.MAX_VALUE;
		int bottom = Integer.MIN_VALUE;
		for (int i = 1; i < shape.length; i += 2) {
			top = Math.min(top, shape[i]);
			bottom = Math.max(bottom, shape[i]);
		}
		ctx.projectTile(TX, TZ, 0);
		int ground = ctx.getProjectedY();
		ctx.project(TX * 128 + 64, TZ * 128 + 64, 200);
		int crown = ctx.getProjectedY();
		// The top face's near corners stand a little above its middle, so the hull's top is at or a
		// little over the crown - and nowhere near the tile, which is what a tile outline would give.
		check(bottom >= ground && top <= crown && top >= crown - 20 && crown < ground - 40,
			"it runs from the ground to the top of the model, a tile and a half up (top " + top + " vs " + crown
				+ ", bottom " + bottom + " vs ground " + ground + ")");

		// Turned with the loc: a long thin box placed at a quarter turn is wide the other way.
		clearScene();
		Sprite s = putScenery(TREE, TX, TZ, 1, box(50, 100));
		Model thin = new Model(0);
		thin.field1195 = 4;
		// ONE-SIDED on purpose: a slab symmetric about its middle looks the same turned either way,
		// so a turn the wrong way round would pass.
		thin.field1196 = new int[] { 0, 200, 200, 0 };
		thin.field1197 = new int[] { 0, 0, 0, 0 };
		thin.field1198 = new int[] { 0, 0, 30, 30 };
		s.field80 = thin;
		int[] flat = ctx.getLocHull(ctx.findLocs(new int[] { TREE }).get(0));
		s.field81 = 512;
		int[] turned = ctx.getLocHull(ctx.findLocs(new int[] { TREE }).get(0));
		// Where the scene would put the slab's corners: east of the middle unturned, and a quarter
		// turned south of it (Model.method381's turn sends (x, z) to (z, -x)), on the ground either way.
		int cx = TX * 128 + 64;
		int cz = TZ * 128 + 64;
		check(corners(flat, new int[] { cx, cz, cx + 200, cz, cx + 200, cz + 30, cx, cz + 30 }),
			"a slab placed square has its corners where the scene puts them");
		check(corners(turned, new int[] { cx, cz, cx, cz - 200, cx + 30, cz - 200, cx + 30, cz }),
			"...and placed a quarter turned, THE LOC'S OWN ANGLE TURNS IT, as the scene turns it");

		// No model: nothing to outline, and null rather than a polygon of nothing.
		s.field80 = null;
		check(ctx.getLocHull(ctx.findLocs(new int[] { TREE }).get(0)) == null, "a loc with no model has no hull");
		// Gone: a SceneLoc held across the loc going is answered with null, not with something else.
		clearScene();
		check(ctx.getLocHull(new SceneLoc(TREE, TX, TZ, 0, SceneLoc.LAYER_SCENERY, 0, 1, 1)) == null,
			"nor does one that is no longer there");
	}

	/** Whether every one of these ground points projects to within two pixels of a corner of the hull. */
	static boolean corners(int[] hull, int[] ground) {
		if (hull == null) {
			return false;
		}
		PluginContext ctx = context();
		for (int i = 0; i < ground.length; i += 2) {
			if (!ctx.project(ground[i], ground[i + 1], 0)) {
				return false;
			}
			boolean near = false;
			for (int j = 0; j < hull.length; j += 2) {
				near |= Math.abs(hull[j] - ctx.getProjectedX()) <= 2 && Math.abs(hull[j + 1] - ctx.getProjectedY()) <= 2;
			}
			if (!near) {
				System.out.println("         corner " + ground[i] + "," + ground[i + 1] + " -> " + ctx.getProjectedX() + ","
					+ ctx.getProjectedY() + " is not on the hull " + java.util.Arrays.toString(hull));
				return false;
			}
		}
		return true;
	}

	static int spanX(int[] points) {
		int lo = Integer.MAX_VALUE;
		int hi = Integer.MIN_VALUE;
		for (int i = 0; i < points.length; i += 2) {
			lo = Math.min(lo, points[i]);
			hi = Math.max(hi, points[i]);
		}
		return hi - lo;
	}

	static int[] callHull(int[] xs, int[] ys, int n) {
		try {
			java.lang.reflect.Method m = PluginContext.class.getDeclaredMethod("convexHull", int[].class, int[].class, int.class);
			m.setAccessible(true);
			return (int[]) m.invoke(null, xs, ys, Integer.valueOf(n));
		} catch (Throwable error) {
			check(false, "convexHull can be called (" + error + ")");
			return null;
		}
	}

	// ---------------------------------------------------------------- 3

	/** The menu the client builds over the tree: its option, Examine, and Walk here. */
	static void treeMenu(int tileX, int tileZ) {
		int packed = TREE << 14 | tileZ << 7 | tileX | 2 << 29;
		menu(new String[] { "Walk here", "Examine @cya@Tree", "Chop down @cya@Tree" },
			new int[] { Client.WALK_HERE_ACTION, 1412, 35 },
			new int[] { 0, packed, packed }, new int[] { 300, tileX, tileX }, new int[] { 200, tileZ, tileZ });
	}

	static void markTests() {
		clearScene();
		putScenery(TREE, TX, TZ, 1, box(50, 200));
		putScenery(TREE, TX + 2, TZ, 1, box(50, 200));
		treeMenu(TX, TZ);
		PluginContext ctx = context();
		MenuOptionClicked.Target t = ctx.getMenuTarget(3);
		check(t.is(MenuOptionClicked.Target.LOC) && t.id == TREE && t.sceneTileX == TX && t.sceneTileZ == TZ && t.op == 1,
			"getMenuTarget reads a loc row's id, tile and op out of its parameters");
		check(ctx.getMenuTarget(1).is(MenuOptionClicked.Target.NONE) && ctx.getMenuTarget(99).is(MenuOptionClicked.Target.NONE),
			"Walk here is about nothing, and a row past the end is NONE rather than a throw");

		shift(true);
		check(buildSwapMenu(), "shift-right-click on the tree opens the settings menu");
		int mark = row(ObjectMarkersPlugin.MARK + " @cya@Tree");
		check(mark > 0 && client.menuSize == 2,
			"...with one Mark object for it, though it offered two rows (" + menuText() + ")");
		choose(mark);
		shift(false);
		check(text("objects").equals(TREE + "," + (3200 + 1) + ",3200,0,FFFF00"),
			"choosing it saves the id, the world tile, the level and the colour (" + text("objects") + ")");

		treeMenu(TX, TZ);
		shift(true);
		buildSwapMenu();
		shift(false);
		check(row(ObjectMarkersPlugin.UNMARK + " @cya@Tree") == client.menuSize - 1
				&& row(ObjectMarkersPlugin.COLOUR + " @cya@Tree") > 0 && row(ObjectMarkersPlugin.MARK + " @cya@Tree") < 0,
			"marked, it offers Unmark at the top and Colour under it (" + menuText() + ")");
	}

	// ---------------------------------------------------------------- 4

	static void drawTests() {
		set("objects", TREE + "," + (3200 + 1) + ",3200,0,FFFF00");
		set("fillOpacity", "0");
		manager.onGameTick();
		frame();
		PluginContext ctx = context();
		int high = pixelsAbove(TX, TZ);
		check(high > 5, "the marked tree's outline reaches up its trunk, where a tile outline never goes (" + high + ")");
		check(countNearTile(TX + 2, TZ, 10, YELLOW) == 0 && pixelsAbove(TX + 2, TZ) == 0,
			"ONE OBJECT, NOT ITS KIND: the same tree two tiles on is not outlined");

		set("hull", "false");
		set("tile", "true");
		frame();
		check(countNearTile(TX, TZ, 30, YELLOW) > 20 && pixelsAbove(TX, TZ) == 0,
			"tiles instead: its tile is outlined, and nothing up the trunk");
		set("tile", "false");
		frame();
		check(count(YELLOW) == 0, "both off, nothing");
		set("hull", "true");

		set("fillOpacity", "120");
		frame();
		ctx.project(TX * 128 + 64, TZ * 128 + 64, 100);
		int middle = pixels[ctx.getProjectedY() * W + ctx.getProjectedX()] & 0xFFFFFF;
		check(middle != 0 && middle != YELLOW && (middle & 0xFF) == 0, "the fill washes over the shape ("
			+ Integer.toHexString(middle) + ")");
		set("fillOpacity", "0");

		// Gone from the scene: the next tick's scan drops it.
		clearScene();
		manager.onGameTick();
		frame();
		check(count(YELLOW) == 0, "when the scene no longer has it, the next tick stops drawing it");

		// No model: the tiles, rather than nothing.
		putScenery(TREE, TX, TZ, 1, null);
		manager.onGameTick();
		frame();
		check(countNearTile(TX, TZ, 30, YELLOW) > 20, "an object with no shape to outline is marked by its tile instead");

		// Two tiles wide: both tiles.
		clearScene();
		putScenery(TABLE, TX, TZ, 2, null);
		set("objects", TABLE + "," + (3200 + 1) + ",3200,0,FFFF00");
		manager.onGameTick();
		frame();
		check(countNearTile(TX, TZ, 20, YELLOW) > 10 && countNearTile(TX + 1, TZ, 20, YELLOW) > 10,
			"a two-tile table is marked on both its tiles");

		// Upstairs.
		set("objects", TABLE + "," + (3200 + 1) + ",3200,1,FFFF00");
		manager.onGameTick();
		frame();
		check(count(YELLOW) == 0, "a marker for another level is not looked for here");
		set("fillOpacity", "20");
	}

	/**
	 * Yellow pixels up the trunk of whatever stands on a tile: in a band 40 pixels either side of it,
	 * from a little over its top (200 up) down to 100 up - well clear of anything a tile outline draws.
	 */
	static int pixelsAbove(int tileX, int tileZ) {
		PluginContext ctx = context();
		if (!ctx.project(tileX * 128 + 64, tileZ * 128 + 64, 200)) {
			return 0;
		}
		int cx = ctx.getProjectedX();
		int top = ctx.getProjectedY() - 25;
		ctx.project(tileX * 128 + 64, tileZ * 128 + 64, 100);
		int bottom = ctx.getProjectedY();
		int n = 0;
		for (int y = Math.max(0, top); y < Math.min(H, bottom); y++) {
			for (int x = Math.max(0, cx - 40); x < Math.min(W, cx + 40); x++) {
				if ((pixels[y * W + x] & 0xFFFFFF) == YELLOW) {
					n++;
				}
			}
		}
		return n;
	}

	// ---------------------------------------------------------------- 5

	static void editTests() {
		clearScene();
		putScenery(TREE, TX, TZ, 1, box(50, 200));
		set("objects", TREE + "," + (3200 + 1) + ",3200,0,FFFF00");
		treeMenu(TX, TZ);
		shift(true);
		buildSwapMenu();
		shift(false);
		choose(row(ObjectMarkersPlugin.COLOUR + " @cya@Tree"));
		check(client.showSocialInput && client.socialInputType == Client.PLUGIN_INPUT, "Colour object asks in the game's input box");
		manager.onTextInput("cyan");
		check(text("objects").endsWith(",00FFFF"), "and the colour typed is saved (" + text("objects") + ")");
		frame();
		check(count(CYAN) > 20, "and drawn");

		treeMenu(TX, TZ);
		shift(true);
		buildSwapMenu();
		shift(false);
		choose(row(ObjectMarkersPlugin.UNMARK + " @cya@Tree"));
		check(text("objects").length() == 0, "Unmark object takes it off the list");
		frame();
		check(count(CYAN) == 0, "...and off the screen at once, without waiting for a tick");

		List<ObjectMarkersPlugin.Marker> parsed = ObjectMarkersPlugin.parse("1276,3201,3200,0,-;bad;1276,3201,3200,0,FF0000;9,1,2,7,FF0000;10,3200,3200,1,ff00ff");
		check(parsed.size() == 2 && parsed.get(0).colour == -1 && parsed.get(1).colour == 0xFF00FF,
			"a pasted list keeps what parses: junk, a repeat and level 7 are skipped (" + parsed.size() + ")");
		check(ObjectMarkersPlugin.format(parsed).equals("1276,3201,3200,0,-;10,3200,3200,1,FF00FF"),
			"and writes back as it reads (" + ObjectMarkersPlugin.format(parsed) + ")");

		plugin.mark(TREE, 3201, 3200, 0);
		String saved = text("objects");
		manager.reload();
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("object-markers")) {
				entry = e;
			}
		}
		check(saved.length() > 0 && text("objects").equals(saved), "a marked object survives a restart (" + text("objects") + ")");
	}
}
