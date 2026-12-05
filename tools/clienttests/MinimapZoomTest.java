/*
 * Minimap zoom: the wheel over the round map zooms it, as RuneLite's Minimap plugin "Zoom" does.
 *
 * WHAT IT HOLDS THE CLIENT TO.
 *
 *   1. RuneLite's numbers: 2 to 8 pixels a tile, a quarter a notch, 4 by default, the wheel up
 *      zooming in; and at 4 the scale is exactly 377's own "macroMinimapZoom + 256".
 *   2. The F9 switch and the saved level: listed, on by default, the level kept in the settings
 *      file across a restart, and the game's own 4 drawn while the switch is off.
 *   3. The wheel's routing, through the client's own updateOrbitCamera: over the round map it
 *      zooms the map and never the camera; over the viewport the camera and never the map; not
 *      over the compass, a status orb, an open menu or a fullscreen interface. In every layout.
 *   4. The picture, through the client's own drawMinimap with a map whose every texel is its own
 *      colour: at each zoom and turn of the camera, every pixel of the round map is a texel the
 *      scale says it should be; zoomed out past the edge of the scene it is black, never the far
 *      side of the map read round the end of a row, and the whole hole is drawn.
 *   5. Click-to-walk: EVERY pixel of the round map, clicked through handleMinimapInput, walks to
 *      the tile drawn under it - at every zoom and turn.
 *   6. Everything drawn on the map lands on its own tile at every zoom: the item, npc, player and
 *      friend dots, the flag, a map function icon, the hint arrow's marker - and the arrow takes
 *      over at the same 65 screen pixels at every zoom. PluginContext.projectMinimap (Ground
 *      markers, Player indicators) puts a point exactly where the client puts its dot, with the
 *      same reach.
 *   7. A right-click on the round map puts the zoom back to 4, as RuneLite's does.
 *
 * Needs the packed cache (DP_ENGINE) for the real mapback, and a display to construct a Client;
 * sections 3 to 7 skip without them. Driven by run_minimapzoomtest.py.
 */
package jagex2.client;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import jagex2.client.plugin.PluginContext;
import jagex2.config.NpcType;
import jagex2.dash3d.ClientNpc;
import jagex2.dash3d.ClientPlayer;
import jagex2.datastruct.LinkList;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix32;
import jagex2.graphics.Pix8;
import jagex2.graphics.PixMap;
import jagex2.io.Jagfile;
import jagex2.jstring.JString;

public class MinimapZoomTest {

	static int fails;
	static int skips;
	static int passes;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (ok) {
			passes++;
		} else {
			fails++;
		}
	}

	static void skip(String why) {
		System.out.println("  skip " + why);
		skips++;
	}

	static final int MAP_X = 545;
	static final int MAP_Y = 4;
	static final int PANEL_W = 172;
	static final int PANEL_H = 156;

	/** The tile the player stands on, in the scene. */
	static final int ME_X = 52;
	static final int ME_Z = 52;

	static final double[] ZOOMS = { 2.0, 2.75, 4.0, 5.5, 8.0 };
	static final int[] YAWS = { 0, 437, 1024, 1650 };

	// The things drawn on the map, each a single pixel of its own colour, far above any texel's.
	static final int ITEM = 0xF00001;
	static final int NPC = 0xF00002;
	static final int PLAYER = 0xF00003;
	static final int FRIEND = 0xF00004;
	static final int FLAG = 0xF00005;
	static final int FUNCTION = 0xF00006;
	static final int HINT = 0xF00007;
	static final int[] MARKS = { ITEM, NPC, PLAYER, FRIEND, FLAG, FUNCTION, HINT };
	static final String[] MARK_NAMES = { "the item dot", "the npc dot", "the player dot", "the friend dot", "the flag",
		"the map function icon", "the hint arrow's marker" };
	/** Where each is, in tiles from the player (dx, dz: east, north). */
	static final int[][] OFFSETS = { { -2, 4 }, { 3, 2 }, { -3, -2 }, { 1, 5 }, { 2, -3 }, { -4, -1 }, { 4, -4 } };

	static Client client;
	static int lastWalkX = -1;
	static int lastWalkZ = -1;
	static Pix8 mapback;
	static Jagfile media;
	static byte[] mediaIndex;

	public static void main(String[] args) throws Exception {
		System.out.println("1. RuneLite's numbers");
		numbers();
		System.out.println();
		System.out.println("2. the switch and the saved level");
		settings();
		System.out.println();
		File pack = new File(System.getProperty("dp.engine", ""), "data/pack/client/media");
		if (!pack.isFile()) {
			skip("no packed cache at " + pack + " (DP_ENGINE): the client sections need the real mapback");
		} else if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
		} else {
			media = new Jagfile(Files.readAllBytes(pack.toPath()));
			mediaIndex = media.read("index.dat", null);
			mapback = new Pix8(media.read("mapback.dat", null), mediaIndex, 0);
			setUp();
			System.out.println("3. the wheel's routing");
			routing();
			System.out.println();
			System.out.println("4. the picture, and 5. the click, at every zoom");
			pictureAndClicks();
			System.out.println();
			System.out.println("4b. zoomed out at the edge of the scene");
			edge();
			System.out.println();
			System.out.println("6. what is drawn on the map");
			marks();
			System.out.println();
			System.out.println("7. right-click resets");
			rightClick();
		}
		System.out.println();
		if (fails == 0) {
			System.out.println(passes + " CHECKS, ALL PASS" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		} else {
			System.out.println(fails + " FAILED of " + (passes + fails));
		}
		System.exit(fails == 0 ? 0 : 1);
	}

	// ------------------------------------------------------------------ 1

	static void numbers() {
		check(MinimapZoom.MIN == 2.0 && MinimapZoom.MAX == 8.0, "the range is RuneLite's, 2 to 8 pixels a tile");
		check(MinimapZoom.DEFAULT == 4.0, "the default is 4 pixels a tile, the game's own (RuneLite: \"The default is 4\")");
		check(MinimapZoom.wheel(4.0, -1) == 4.25, "a notch up zooms in a quarter: 4 -> " + MinimapZoom.wheel(4.0, -1));
		check(MinimapZoom.wheel(4.0, 1) == 3.75, "a notch down zooms out a quarter: 4 -> " + MinimapZoom.wheel(4.0, 1));
		check(MinimapZoom.wheel(4.0, -3) == 4.75, "three notches at once are three quarters");
		double z = MinimapZoom.MIN;
		int notches = 0;
		while (z < MinimapZoom.MAX && notches < 100) {
			z = MinimapZoom.wheel(z, -1);
			notches++;
		}
		check(notches == 24, "2 to 8 is 24 notches, the 25 levels RuneLite has (" + notches + ")");
		check(MinimapZoom.wheel(8.0, -1) == 8.0 && MinimapZoom.wheel(2.0, 1) == 2.0, "held at both ends");
		check(MinimapZoom.clamp(Double.NaN) == 4.0 && MinimapZoom.clamp(100) == 8.0 && MinimapZoom.clamp(-1) == 2.0,
			"a level that is not a number is the default, one out of range is held to it");
		boolean same = true;
		for (int m = -20; m <= 10; m++) {
			same &= MinimapZoom.scale(4.0, m) == 256 + m;
		}
		check(same, "at 4 pixels a tile the scale is 377's own macroMinimapZoom + 256, wobble and all");
		check(MinimapZoom.scale(8.0, 0) == 128 && MinimapZoom.scale(2.0, 0) == 512,
			"8 pixels a tile is half a texel a pixel (128), 2 is two (512)");
		boolean dist = true;
		for (int dx = -90; dx <= 90; dx += 7) {
			for (int dz = -90; dz <= 90; dz += 11) {
				dist &= MinimapZoom.screenDistanceSquared(dx, dz, 256) == dx * dx + dz * dz;
			}
		}
		check(dist, "at scale 256 a screen distance is the texel distance, so the old reach tests are unchanged");
		check(MinimapZoom.screenDistanceSquared(80, 0, 512) == 1600 && MinimapZoom.screenDistanceSquared(40, 0, 128) == 6400,
			"zoomed out 80 texels are 40 pixels; zoomed in 40 texels are 80");
	}

	// ------------------------------------------------------------------ 2

	static void settings() throws Exception {
		check(QolSettings.MINIMAP_ZOOM < QolSettings.PANEL_COUNT, "the switch is listed in the F9 panel");
		check(QolSettings.label(QolSettings.MINIMAP_ZOOM).equals("Scroll wheel zooms minimap"),
			"its row reads \"" + QolSettings.label(QolSettings.MINIMAP_ZOOM) + "\"");
		check(QolSettings.on(QolSettings.MINIMAP_ZOOM), "and it is on by default, as RuneLite's Zoom option is");
		check(QolSettings.minimapZoom() == 4.0, "a new player's map is at 4 pixels a tile");
		check(QolSettings.LOGIN_MUSIC == QolSettings.COUNT - 1 && QolSettings.PANEL_COUNT == QolSettings.LOGIN_MUSIC,
			"the login music is still the one switch the panel leaves to the title screen");

		File file = SettingsProfiles.file("qol_settings.dat");
		QolSettings.setMinimapZoom(6.5);
		QolSettings.save();
		String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
		check(text.contains("minimap_zoom_level=6.5"), "the level is a line of the settings file");
		QolSettings.setMinimapZoom(3.0);
		QolSettings.load();
		check(QolSettings.minimapZoom() == 6.5, "and comes back from it, as after a restart (" + QolSettings.minimapZoom() + ")");
		check(QolSettings.on(QolSettings.MINIMAP_ZOOM) && QolSettings.on(QolSettings.STATUS_ORBS),
			"the switches beside it read back unharmed");
		Files.write(file.toPath(), (text.replace("minimap_zoom_level=6.5", "minimap_zoom_level=40")).getBytes(StandardCharsets.UTF_8));
		QolSettings.load();
		check(QolSettings.minimapZoom() == 8.0, "a level out of range in the file is held to it");
		Files.write(file.toPath(), (text.replace("minimap_zoom_level=6.5", "minimap_zoom_level=lots")).getBytes(StandardCharsets.UTF_8));
		QolSettings.load();
		check(QolSettings.minimapZoom() == 4.0, "a hand-broken one is the default, and loading carries on");
		QolSettings.setMinimapZoom(1.0);
		check(QolSettings.minimapZoom() == 2.0, "setting one past the end holds it to the end");
		QolSettings.setMinimapZoom(4.0);
		QolSettings.save();
	}

	// ------------------------------------------------------------------ set-up

	static void setUp() throws Exception {
		client = new Client() {
			@Override
			public boolean tryMove(boolean arg0, boolean arg1, int arg2, int arg3, int arg4, int arg5, int arg6, int arg7, int arg8, int arg9, int arg10, int arg11) {
				// The walk the click asked for, recorded rather than sent: arg8 is the tile x, arg2 the z.
				lastWalkX = arg8;
				lastWalkZ = arg2;
				return false;
			}
		};
		client.ingame = true;
		client.imageMapback = mapback;
		client.measureMinimapMask();
		client.levelHeightmap = new int[4][105][105];
		client.levelTileFlags = new byte[4][104][104];
		client.currentLevel = 0;
		client.sceneBaseTileX = 3200 - ME_X;
		client.sceneBaseTileZ = 3200 - ME_Z;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		Client.localPlayer.field1680 = true;
		Client.localPlayer.field1148 = 1;
		place(ME_X, ME_Z);
		client.areaMapback = new PixMap(PANEL_H, client, PANEL_W);
		client.areaViewport = new PixMap(334, client, 512);
		client.imageCompass = new Pix32(51, 51);
		// Every texel its own colour: (column << 9 | row) + 1, so 0 is the black past the picture.
		client.imageMinimap = new Pix32(512, 512);
		for (int r = 0; r < 512; r++) {
			for (int c = 0; c < 512; c++) {
				client.imageMinimap.pixels[r * 512 + c] = (c << 9 | r) + 1;
			}
		}
		client.imageMapdot0 = dot(ITEM);
		client.imageMapdot1 = dot(NPC);
		client.imageMapdot2 = dot(PLAYER);
		client.imageMapdot3 = dot(FRIEND);
		client.imageMapdot4 = dot(0xF000FF);
		client.imageMapmarker0 = dot(FLAG);
		client.imageMapmarker1 = dot(HINT);
		client.imageMapedge = new Pix32(media.read("mapedge.dat", null), mediaIndex, 0);
		File title = new File(System.getProperty("dp.engine", ""), "data/pack/client/title");
		if (title.isFile()) {
			client.fontPlain11 = new jagex2.graphics.PixFont(false, new Jagfile(Files.readAllBytes(title.toPath())), "p11_full");
		}
		orbs(false);
	}

	static Pix32 dot(int colour) {
		Pix32 p = new Pix32(1, 1);
		p.pixels[0] = colour;
		return p;
	}

	static void place(int tileX, int tileZ) {
		Client.localPlayer.field1157 = tileX * 128 + 64;
		Client.localPlayer.field1158 = tileZ * 128 + 64;
	}

	static void orbs(boolean on) {
		if (QolSettings.on(QolSettings.STATUS_ORBS) != on) {
			QolSettings.toggle(QolSettings.STATUS_ORBS);
		}
	}

	static void zoomSwitch(boolean on) {
		if (QolSettings.on(QolSettings.MINIMAP_ZOOM) != on) {
			QolSettings.toggle(QolSettings.MINIMAP_ZOOM);
		}
	}

	static Object call(String name) throws Exception {
		java.lang.reflect.Method m = Client.class.getDeclaredMethod(name);
		m.setAccessible(true);
		try {
			return m.invoke(client);
		} catch (java.lang.reflect.InvocationTargetException e) {
			throw new IllegalStateException(name + " threw " + e.getCause(), e.getCause());
		}
	}

	static void setField(String name, Object value) throws Exception {
		java.lang.reflect.Field f = Client.class.getDeclaredField(name);
		f.setAccessible(true);
		f.set(client, value);
	}

	static Object getField(String name) throws Exception {
		java.lang.reflect.Field f = Client.class.getDeclaredField(name);
		f.setAccessible(true);
		return f.get(client);
	}

	/** Whether panel point (x, y) is the round map's hole in mapback, as measured by the client. */
	static boolean hole(int x, int y) {
		return client.overMinimap(MAP_X + x, MAP_Y + y);
	}

	// ------------------------------------------------------------------ 3

	/** A turn of the wheel at fixed-frame point (x, y), through the client's own camera update. */
	static void wheel(int x, int y, int rotation) throws Exception {
		client.mouseX = x;
		client.mouseY = y;
		client.mouseScrollDelta = rotation;
		client.updateOrbitCamera();
	}

	static void routing() throws Exception {
		zoomSwitch(true);
		QolSettings.setMinimapZoom(4.0);
		int cx = MAP_X + 98;
		int cy = MAP_Y + 80;
		check(client.overMinimap(cx, cy), "the middle of the round map is the map");
		client.cameraZoomOffset = 0;
		wheel(cx, cy, -1);
		check(QolSettings.minimapZoom() == 4.25 && client.cameraZoomOffset == 0 && client.mouseScrollDelta == 0,
			"a notch up over the map zooms the map in a quarter, and the camera not at all ("
				+ QolSettings.minimapZoom() + ", camera " + client.cameraZoomOffset + ")");
		wheel(cx, cy, 2);
		check(QolSettings.minimapZoom() == 3.75 && client.cameraZoomOffset == 0, "two down zoom it out half a tile's pixel");
		check(client.minimapZoom() == 3.75 && client.minimapScale() == MinimapZoom.scale(3.75, client.macroMinimapZoom),
			"and that is the zoom the client draws at");
		// Near the edge of the hole, still the map.
		int edgeY = 5 + 75;
		int edgeX = 25 + client.minimapMaskLineOffsets[75] + 1;
		check(client.overMinimap(MAP_X + edgeX, MAP_Y + edgeY), "a pixel inside the hole's left edge is the map");
		check(!client.overMinimap(MAP_X + edgeX - 3, MAP_Y + edgeY), "...three left of it is the frame");
		wheel(MAP_X + edgeX - 3, MAP_Y + edgeY, -1);
		check(QolSettings.minimapZoom() == 3.75, "and a turn on the frame zooms nothing");
		client.mouseScrollDelta = 0;

		client.cameraZoomOffset = 0;
		wheel(200, 200, -1);
		check(client.cameraZoomOffset == 40 && QolSettings.minimapZoom() == 3.75,
			"over the viewport the wheel still zooms the camera, and not the map (camera " + client.cameraZoomOffset + ")");
		client.cameraZoomOffset = 0;

		wheel(MAP_X + 12, MAP_Y + 12, -1);
		check(QolSettings.minimapZoom() == 3.75 && !client.overMinimap(MAP_X + 12, MAP_Y + 12),
			"over the compass the map does not zoom");
		client.mouseScrollDelta = 0;

		orbs(true);
		call("renderStatusOrbs");
		check((Boolean) getField("statusOrbsDrawn"), "(the status orbs are up)");
		int[] ball = StatusOrbs.ballCentre(StatusOrbs.SPECIAL);
		int mapPixelsUnderOrb = 0;
		for (int y = 0; y < PANEL_H; y++) {
			for (int x = 0; x < PANEL_W; x++) {
				int lx = x - 25;
				int ly = y - 5;
				boolean inMask = ly >= 0 && ly < 151 && lx >= client.minimapMaskLineOffsets[ly]
					&& lx < client.minimapMaskLineOffsets[ly] + client.minimapMaskLineLengths[ly];
				if (inMask && StatusOrbs.orbAt(MAP_X + x, MAP_Y + y) != -1) {
					mapPixelsUnderOrb++;
				}
			}
		}
		check(mapPixelsUnderOrb > 0, "the special attack orb does sit over the round map (" + mapPixelsUnderOrb + " pixels)");
		check(!client.overMinimap(ball[0], ball[1]) || StatusOrbs.orbAt(ball[0], ball[1]) == -1,
			"and the orb's ball is not the map");
		boolean anyOrbMap = false;
		for (int y = 0; y < PANEL_H; y++) {
			for (int x = 0; x < PANEL_W; x++) {
				if (StatusOrbs.orbAt(MAP_X + x, MAP_Y + y) != -1 && client.overMinimap(MAP_X + x, MAP_Y + y)) {
					anyOrbMap = true;
				}
			}
		}
		check(!anyOrbMap, "no pixel of an orb is taken for the map");
		int ox = -1;
		int oy = -1;
		for (int y = 0; y < PANEL_H && ox < 0; y++) {
			for (int x = 0; x < PANEL_W; x++) {
				int lx = x - 25;
				int ly = y - 5;
				if (ly >= 0 && ly < 151 && lx >= client.minimapMaskLineOffsets[ly]
						&& lx < client.minimapMaskLineOffsets[ly] + client.minimapMaskLineLengths[ly]
						&& StatusOrbs.orbAt(MAP_X + x, MAP_Y + y) != -1) {
					ox = MAP_X + x;
					oy = MAP_Y + y;
					break;
				}
			}
		}
		if (ox >= 0) {
			wheel(ox, oy, -1);
			check(QolSettings.minimapZoom() == 3.75, "a turn on the part of the orb over the map does not zoom it");
			client.mouseScrollDelta = 0;
		}
		orbs(false);
		call("renderStatusOrbs");

		client.menuVisible = true;
		wheel(cx, cy, -1);
		check(QolSettings.minimapZoom() == 3.75 && client.mouseScrollDelta == 0, "with a menu open the menu has the wheel");
		client.menuVisible = false;

		client.fullscreenInterfaceId0 = 100;
		wheel(cx, cy, -1);
		check(QolSettings.minimapZoom() == 3.75, "under a fullscreen interface there is no minimap to zoom");
		client.fullscreenInterfaceId0 = -1;
		client.mouseScrollDelta = 0;

		client.minimapType = 2;
		wheel(cx, cy, -1);
		check(QolSettings.minimapZoom() == 3.75 && client.mouseScrollDelta == 0 && client.cameraZoomOffset == 0,
			"a blacked-out map does not zoom, and the turn is still not the camera's");
		client.minimapType = 0;

		QolSettings.setMinimapZoom(6.0);
		zoomSwitch(false);
		wheel(cx, cy, -1);
		check(QolSettings.minimapZoom() == 6.0 && client.mouseScrollDelta == 0 && client.cameraZoomOffset == 0,
			"switched off, the wheel over the map does nothing - and is not saved up for the camera either");
		check(client.minimapZoom() == 4.0 && client.minimapScale() == 256 + client.macroMinimapZoom,
			"switched off, the map is drawn at the game's own 4 whatever level is saved");
		zoomSwitch(true);
		check(client.minimapZoom() == 6.0, "and back on, the saved level is back");

		for (int i = 0; i < 40; i++) {
			wheel(cx, cy, -1);
		}
		check(QolSettings.minimapZoom() == 8.0, "forty notches in stop at 8");
		for (int i = 0; i < 40; i++) {
			wheel(cx, cy, 1);
		}
		check(QolSettings.minimapZoom() == 2.0, "forty out stop at 2");

		// Saved once the wheel stops, not on every notch.
		File file = SettingsProfiles.file("qol_settings.dat");
		QolSettings.setMinimapZoom(4.0);
		QolSettings.save();
		wheel(cx, cy, -2);
		String before = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
		check(before.contains("minimap_zoom_level=4.0"), "a notch does not write the file at once");
		setField("minimapZoomSaveAt", Long.valueOf(System.currentTimeMillis() - 1500));
		wheel(200, 200, 0);
		String after = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
		check(after.contains("minimap_zoom_level=4.5"), "a second after the last one it is saved");
		QolSettings.setMinimapZoom(2.0);
		QolSettings.load();
		check(QolSettings.minimapZoom() == 4.5, "so the next session starts at 4.5");
		check((Long) getField("minimapZoomSaveAt") == 0L, "and it is saved once");

		// Resizable: a point over the minimap panel is turned back into the fixed-frame point it
		// was drawn from before the wheel code sees it, so the same test holds.
		boolean every = true;
		String where = "";
		for (int mode = Layout.CLASSIC; mode <= Layout.MODERN; mode++) {
			for (int scale : Layout.SCALES) {
				Layout l = Layout.resizable(mode, 1600, 1000, scale);
				int k = l.scale / 100;
				int[][] probes = { { 98, 80, 1 }, { 60, 40, 1 }, { 140, 120, 1 }, { 12, 12, 0 }, { 2, 150, 0 } };
				for (int[] p : probes) {
					int wx = l.panelScreenX(Layout.MINIMAP) + (MAP_X + p[0] - l.panelFixedX(Layout.MINIMAP)) * k + k / 2;
					int wy = l.panelScreenY(Layout.MINIMAP) + (MAP_Y + p[1] - l.panelFixedY(Layout.MINIMAP)) * k + k / 2;
					int fx = l.mapX(wx, wy, Layout.ANY);
					int fy = l.mapY(wx, wy, Layout.ANY);
					boolean over = l.areaAt(wx, wy) == Layout.MINIMAP && client.overMinimap(fx, fy);
					if (over != (p[2] == 1)) {
						every = false;
						where = (mode == Layout.CLASSIC ? "classic" : "modern") + " at " + scale + "% panel " + p[0] + "," + p[1];
					}
				}
			}
		}
		check(every, "in both resizable layouts at every HUD scale, the round map is the map and its corners are not" + where);
		setField("layout", Layout.resizable(Layout.MODERN, 1600, 1000, 100));
		Layout modern = (Layout) getField("layout");
		int wx = modern.panelScreenX(Layout.MINIMAP) + (MAP_X + 98 - modern.panelFixedX(Layout.MINIMAP));
		int wy = modern.panelScreenY(Layout.MINIMAP) + (MAP_Y + 80 - modern.panelFixedY(Layout.MINIMAP));
		QolSettings.setMinimapZoom(4.0);
		client.cameraZoomOffset = 0;
		wheel(modern.mapX(wx, wy, Layout.ANY), modern.mapY(wx, wy, Layout.ANY), -1);
		check(QolSettings.minimapZoom() == 4.25 && client.cameraZoomOffset == 0,
			"in the modern layout a turn over the map zooms the map, not the camera");
		int vx = modern.mapX(400, 400, Layout.ANY);
		int vy = modern.mapY(400, 400, Layout.ANY);
		wheel(vx, vy, -1);
		check(QolSettings.minimapZoom() == 4.25 && client.cameraZoomOffset == 40,
			"and over its scene the camera, not the map");
		setField("layout", Layout.fixed());
		client.cameraZoomOffset = 0;
		QolSettings.setMinimapZoom(4.0);
	}

	// ------------------------------------------------------------------ 4, 5

	/** The minimap panel after the client's own drawMinimap, over a sentinel so an undrawn pixel shows. */
	static int[] draw() throws Exception {
		java.util.Arrays.fill(client.areaMapback.data, 0x123456);
		client.drawMinimap();
		return client.areaMapback.data.clone();
	}

	static int texelColumn(int colour) {
		return (colour - 1) >> 9;
	}

	static int texelRow(int colour) {
		return (colour - 1) & 0x1FF;
	}

	static boolean isTexel(int colour) {
		return colour > 0 && colour <= (511 << 9 | 511) + 1;
	}

	/** The tile a texel is: createMinimap draws tile x at columns 48 + 4x, tile z at rows 460 - 4z. */
	static int tileX(int colour) {
		return (texelColumn(colour) - 48) >> 2;
	}

	static int tileZ(int colour) {
		return (463 - texelRow(colour)) >> 2;
	}

	static void clearMarks() {
		client.npcCount = 0;
		client.playerCount = 0;
		client.friendCount = 0;
		client.flagSceneTileX = 0;
		client.flagSceneTileZ = 0;
		client.hintType = 0;
		client.activeMapFunctionCount = 0;
		for (int x = 0; x < 104; x++) {
			for (int z = 0; z < 104; z++) {
				client.objStacks[0][x][z] = null;
			}
		}
	}

	static void pictureAndClicks() throws Exception {
		clearMarks();
		place(ME_X, ME_Z);
		zoomSwitch(true);
		for (double zoom : ZOOMS) {
			QolSettings.setMinimapZoom(zoom);
			int scale = client.minimapScale();
			for (int yaw : YAWS) {
				client.orbitCameraYaw = yaw;
				int[] px = draw();
				int holePixels = 0;
				int undrawn = 0;
				int wrongScale = 0;
				int clicks = 0;
				int interior = 0;
				int interiorWrong = 0;
				int anyWrong = 0;
				int maxOff = 0;
				int meCol = Client.localPlayer.field1157 / 32 + 48;
				int meRow = 464 - Client.localPlayer.field1158 / 32;
				for (int y = 0; y < PANEL_H; y++) {
					for (int x = 0; x < PANEL_W; x++) {
						if (!hole(x, y)) {
							continue;
						}
						int c = px[y * PANEL_W + x];
						// The player's own dot is drawn over the middle.
						if (x >= 97 && x <= 99 && y >= 78 && y <= 80) {
							continue;
						}
						holePixels++;
						if (!isTexel(c)) {
							undrawn++;
							continue;
						}
						// How far from the player's texel this pixel is, against how far the scale says.
						double dx = texelColumn(c) - meCol;
						double dz = texelRow(c) - meRow;
						double texels = Math.sqrt(dx * dx + dz * dz);
						double pixels = Math.sqrt((x - 98) * (x - 98) + (y - 80) * (y - 80));
						double want = pixels * scale / 256.0;
						if (Math.abs(texels - want) > 1.5 + want * 0.02) {
							wrongScale++;
						}
						// 5. Click it.
						lastWalkX = -1;
						lastWalkZ = -1;
						client.mouseClickButton = 1;
						client.mouseClickX = MAP_X + x;
						client.mouseClickY = MAP_Y + y;
						client.handleMinimapInput();
						clicks++;
						int tx = tileX(c);
						int tz = tileZ(c);
						boolean right = lastWalkX == tx && lastWalkZ == tz;
						int subX = (texelColumn(c) - 48) & 3;
						int subZ = (463 - texelRow(c)) & 3;
						if (subX >= 1 && subX <= 2 && subZ >= 1 && subZ <= 2) {
							interior++;
							if (!right) {
								interiorWrong++;
							}
						}
						if (!right) {
							anyWrong++;
							maxOff = Math.max(maxOff, Math.max(Math.abs(lastWalkX - tx), Math.abs(lastWalkZ - tz)));
						}
					}
				}
				String at = "at " + zoom + " px/tile, yaw " + yaw;
				check(undrawn == 0 && holePixels > 15000, at + ": every pixel of the round map is drawn (" + holePixels + " pixels, " + undrawn + " not)");
				check(wrongScale == 0, at + ": each is the texel the zoom puts there (" + wrongScale + " off)");
				check(clicks == holePixels && interiorWrong == 0 && interior > 1000,
					at + ": a click inside a tile walks to it (" + interior + " clicks, " + interiorWrong + " wrong)");
				check(anyWrong == 0, at + ": and so does a click on a tile's edge - every one of the " + clicks
					+ " pixels walks to the tile drawn under it (" + anyWrong + " went next door, at most " + maxOff + " tiles)");
			}
		}
		client.orbitCameraYaw = 0;
		QolSettings.setMinimapZoom(4.0);
	}

	static void edge() throws Exception {
		clearMarks();
		zoomSwitch(true);
		QolSettings.setMinimapZoom(2.0);
		for (int yaw : new int[] { 0, 300 }) {
			client.orbitCameraYaw = yaw;
			// Near the scene's south-west corner: zoomed all the way out, the round map reaches
			// past the picture's left edge and past its bottom.
			place(14, 12);
			int[] px = draw();
			int black = 0;
			int undrawn = 0;
			int farAway = 0;
			for (int y = 0; y < PANEL_H; y++) {
				for (int x = 0; x < PANEL_W; x++) {
					if (!hole(x, y) || (x >= 97 && x <= 99 && y >= 78 && y <= 80)) {
						continue;
					}
					int c = px[y * PANEL_W + x];
					if (c == 0) {
						black++;
					} else if (!isTexel(c)) {
						undrawn++;
					} else if (Math.abs(tileX(c) - 14) > 40 || Math.abs(tileZ(c) - 12) > 40) {
						farAway++;
					}
				}
			}
			check(undrawn == 0, "yaw " + yaw + ": past the edge of the picture the whole round map is still drawn (" + undrawn + " pixels left undrawn)");
			check(black > 500, "...past the edge it is black, as the picture's own margin is (" + black + " pixels)");
			check(farAway == 0, "...and never the far side of the map read round the end of a row (" + farAway + " pixels)");
		}
		place(ME_X, ME_Z);
		client.orbitCameraYaw = 0;
		QolSettings.setMinimapZoom(4.0);
	}

	// ------------------------------------------------------------------ 6

	static void putMarks() {
		clearMarks();
		int[] o;
		o = OFFSETS[0];
		client.objStacks[0][ME_X + o[0]][ME_Z + o[1]] = new LinkList();
		o = OFFSETS[1];
		ClientNpc npc = new ClientNpc();
		npc.field1370 = new NpcType();
		npc.field1157 = (ME_X + o[0]) * 128 + 64;
		npc.field1158 = (ME_Z + o[1]) * 128 + 64;
		client.npcs[5] = npc;
		client.npcIds[0] = 5;
		client.npcCount = 1;
		o = OFFSETS[2];
		ClientPlayer bob = new ClientPlayer();
		bob.name = "Bob";
		bob.field1680 = true;
		bob.field1157 = (ME_X + o[0]) * 128 + 64;
		bob.field1158 = (ME_Z + o[1]) * 128 + 64;
		client.players[3] = bob;
		o = OFFSETS[3];
		ClientPlayer fred = new ClientPlayer();
		fred.name = "Fred";
		fred.field1680 = true;
		fred.field1157 = (ME_X + o[0]) * 128 + 64;
		fred.field1158 = (ME_Z + o[1]) * 128 + 64;
		client.players[4] = fred;
		client.playerIds[0] = 3;
		client.playerIds[1] = 4;
		client.playerCount = 2;
		client.friendName37[0] = JString.toBase37("Fred");
		client.friendWorld[0] = 1;
		client.friendCount = 1;
		o = OFFSETS[4];
		client.flagSceneTileX = ME_X + o[0];
		client.flagSceneTileZ = ME_Z + o[1];
		o = OFFSETS[5];
		client.activeMapFunctionX[0] = ME_X + o[0];
		client.activeMapFunctionZ[0] = ME_Z + o[1];
		client.activeMapFunctions[0] = dot(FUNCTION);
		client.activeMapFunctionCount = 1;
		o = OFFSETS[6];
		client.hintType = 2;
		client.hintTileX = client.sceneBaseTileX + ME_X + o[0];
		client.hintTileZ = client.sceneBaseTileZ + ME_Z + o[1];
		Client.loopCycle = 0;
	}

	static int[] find(int[] px, int colour) {
		for (int y = 0; y < PANEL_H; y++) {
			for (int x = 0; x < PANEL_W; x++) {
				if (px[y * PANEL_W + x] == colour) {
					return new int[] { x, y };
				}
			}
		}
		return null;
	}

	/** The middle of where tile (tx, tz) is drawn, from the bare map: the mean of its pixels. */
	static double[] tileMiddle(int[] bare, int tx, int tz) {
		double sx = 0;
		double sy = 0;
		int n = 0;
		for (int y = 0; y < PANEL_H; y++) {
			for (int x = 0; x < PANEL_W; x++) {
				int c = bare[y * PANEL_W + x];
				if (hole(x, y) && isTexel(c) && tileX(c) == tx && tileZ(c) == tz) {
					sx += x;
					sy += y;
					n++;
				}
			}
		}
		return n == 0 ? null : new double[] { sx / n, sy / n };
	}

	static void marks() throws Exception {
		zoomSwitch(true);
		place(ME_X, ME_Z);
		PluginContext ctx;
		java.lang.reflect.Constructor<PluginContext> make = PluginContext.class.getDeclaredConstructor(Client.class);
		make.setAccessible(true);
		ctx = make.newInstance(client);
		for (double zoom : ZOOMS) {
			QolSettings.setMinimapZoom(zoom);
			for (int yaw : YAWS) {
				client.orbitCameraYaw = yaw;
				clearMarks();
				int[] bare = draw();
				putMarks();
				int[] px = draw();
				String at = " at " + zoom + " px/tile, yaw " + yaw;
				boolean hintOnMap = MinimapZoom.screenDistanceSquared(OFFSETS[6][0] * 4, OFFSETS[6][1] * 4, client.minimapScale()) <= 4225;
				for (int m = 0; m < MARKS.length; m++) {
					int tx = ME_X + OFFSETS[m][0];
					int tz = ME_Z + OFFSETS[m][1];
					int[] got = find(px, MARKS[m]);
					double[] want = tileMiddle(bare, tx, tz);
					double out = want == null ? 999 : Math.hypot(want[0] - 98, want[1] - 80);
					if (m == 6 && !hintOnMap) {
						check(got == null, MARK_NAMES[m] + at + ": " + OFFSETS[m][0] + "," + OFFSETS[m][1]
							+ " tiles away is past 65 pixels, so an arrow at the edge and no marker");
						continue;
					}
					if (out > 84) {
						check(got == null, MARK_NAMES[m] + at + ": off the round map, not drawn");
						continue;
					}
					if (out > 68) {
						continue; // drawn masked by the frame's edge, partly: nothing exact to hold it to
					}
					boolean close = got != null && Math.abs(got[0] - want[0]) <= 1.5 && Math.abs(got[1] - want[1]) <= 1.5;
					check(close, MARK_NAMES[m] + at + ": on its own tile ("
						+ (got == null ? "not drawn" : got[0] + "," + got[1]) + ", the tile's middle "
						+ (want == null ? "?" : String.format("%.1f,%.1f", want[0], want[1])) + ")");
					if (m == 1 && got != null) {
						int[] p = ctx.projectMinimap((ME_X + OFFSETS[1][0]) * 128 + 64, (ME_Z + OFFSETS[1][1]) * 128 + 64);
						check(p != null && p[0] == got[0] && p[1] == got[1],
							"PluginContext.projectMinimap" + at + " puts it exactly on the client's npc dot ("
								+ (p == null ? "null" : p[0] + "," + p[1]) + ")");
					}
				}
			}
		}

		// The hint arrow: a target 16 east and 7 south is 35 pixels out at 2 (the marker, on its
		// tile), and 70 and 140 at 4 and 8 - past the 65 at which the arrow at the edge takes over.
		int ax = 16;
		int az = -7;
		for (double zoom : new double[] { 2.0, 4.0, 8.0 }) {
			QolSettings.setMinimapZoom(zoom);
			for (int yaw : YAWS) {
				client.orbitCameraYaw = yaw;
				clearMarks();
				int[] bare = draw();
				client.hintType = 2;
				client.hintTileX = client.sceneBaseTileX + ME_X + ax;
				client.hintTileZ = client.sceneBaseTileZ + ME_Z + az;
				Client.loopCycle = 0;
				int[] px = draw();
				String at = " at " + zoom + " px/tile, yaw " + yaw;
				int[] marker = find(px, HINT);
				// Where the target is on the screen, past the hole or not: drawOnMinimap's arithmetic.
				int scale = client.minimapScale();
				int sin = jagex2.dash3d.Model.sinTable[yaw] * 256 / scale;
				int cos = jagex2.dash3d.Model.cosTable[yaw] * 256 / scale;
				int dx = ax * 4;
				int dz = az * 4;
				double tx = dz * sin + dx * cos >> 16;
				double ty = -(dz * cos - dx * sin >> 16);
				double sx = 0;
				double sy = 0;
				int n = 0;
				for (int y = 0; y < PANEL_H; y++) {
					for (int x = 0; x < PANEL_W; x++) {
						int c = px[y * PANEL_W + x];
						if (c != bare[y * PANEL_W + x] && !isOwn(c)) {
							sx += x;
							sy += y;
							n++;
						}
					}
				}
				if (zoom == 2.0) {
					double[] want = tileMiddle(bare, ME_X + ax, ME_Z + az);
					check(marker != null && n == 0 && want != null && Math.abs(marker[0] - want[0]) <= 1.5
						&& Math.abs(marker[1] - want[1]) <= 1.5, "the hint" + at + ": 35 pixels out, the marker on its tile and no arrow");
					continue;
				}
				double ex = sx / Math.max(1, n) - 98;
				double ey = sy / Math.max(1, n) - 80;
				double off = Math.abs(Math.toDegrees(Math.atan2(ey, ex) - Math.atan2(ty, tx)));
				off = Math.min(off, 360 - off);
				double radius = Math.hypot(ex, ey);
				// The whole arrow: mapedge has 128 pixels, and turned they come out 125 to 132.
				check(marker == null && n >= 110 && off < 20 && radius > 45 && radius < 80,
					"the hint" + at + ": " + (int) Math.hypot(tx, ty) + " pixels out, an arrow at the edge pointing its way, and no marker ("
						+ n + " pixels, " + (int) off + " degrees off, " + (int) radius + " out)");
			}
		}
		clearMarks();

		// The reach: 80 pixels of the screen, at every zoom.
		client.orbitCameraYaw = 0;
		for (double zoom : new double[] { 2.0, 4.0, 8.0 }) {
			QolSettings.setMinimapZoom(zoom);
			for (int tiles : new int[] { 9, 12, 19, 25, 30 }) {
				clearMarks();
				ClientNpc npc = new ClientNpc();
				npc.field1370 = new NpcType();
				npc.field1157 = (ME_X + tiles) * 128 + 64;
				npc.field1158 = ME_Z * 128 + 64;
				client.npcs[5] = npc;
				client.npcIds[0] = 5;
				client.npcCount = 1;
				int[] px = draw();
				double pixels = tiles * zoom;
				boolean drawn = find(px, NPC) != null;
				int[] p = ctx.projectMinimap(npc.field1157, npc.field1158);
				if (pixels < 66) {
					check(drawn && p != null, "an npc " + tiles + " tiles east at " + zoom + " px/tile, " + (int) pixels
						+ " pixels out, is drawn, and projectMinimap gives it");
				} else if (pixels > 82) {
					check(!drawn && p == null, "an npc " + tiles + " tiles east at " + zoom + " px/tile, " + (int) pixels
						+ " pixels out, is past the reach: not drawn, and projectMinimap says null");
				}
			}
		}
		// Far: 40 tiles at 8 pixels a tile is 320 pixels, past 300 - but the arrow's "too far to
		// bother" is 300 TEXELS (75 tiles), which nothing in the scene is, so it still points.
		QolSettings.setMinimapZoom(8.0);
		client.orbitCameraYaw = 0;
		clearMarks();
		int[] bare = draw();
		client.hintType = 2;
		client.hintTileX = client.sceneBaseTileX + ME_X + 40;
		client.hintTileZ = client.sceneBaseTileZ + ME_Z;
		Client.loopCycle = 0;
		int[] px = draw();
		int n = 0;
		for (int i = 0; i < px.length; i++) {
			if (px[i] != bare[i] && !isOwn(px[i])) {
				n++;
			}
		}
		check(n >= 110, "a hint 40 tiles east at 8 px/tile, 320 pixels out, still gets its arrow (" + n + " pixels)");
		clearMarks();
		QolSettings.setMinimapZoom(4.0);
	}

	static boolean isOwn(int colour) {
		for (int m : MARKS) {
			if (m == colour) {
				return true;
			}
		}
		return colour == 0xFFFFFF;
	}

	// ------------------------------------------------------------------ 7

	static void rightClick() throws Exception {
		zoomSwitch(true);
		clearMarks();
		int cx = MAP_X + 98;
		int cy = MAP_Y + 60;
		QolSettings.setMinimapZoom(6.5);
		client.mouseClickButton = 2;
		client.mouseClickX = cx;
		client.mouseClickY = cy;
		lastWalkX = -1;
		client.handleMinimapInput();
		check(QolSettings.minimapZoom() == 4.0, "a right-click on the map puts the zoom back to 4");
		check(lastWalkX == -1, "...and walks nowhere");
		QolSettings.setMinimapZoom(6.5);
		client.mouseClickButton = 2;
		client.mouseClickX = MAP_X + 12;
		client.mouseClickY = MAP_Y + 12;
		client.handleMinimapInput();
		check(QolSettings.minimapZoom() == 6.5, "a right-click on the compass leaves it");
		client.mouseClickButton = 1;
		client.mouseClickX = cx;
		client.mouseClickY = cy;
		client.handleMinimapInput();
		check(QolSettings.minimapZoom() == 6.5 && lastWalkX != -1, "a left-click walks and leaves it");
		zoomSwitch(false);
		client.mouseClickButton = 2;
		client.mouseClickX = cx;
		client.mouseClickY = cy;
		client.handleMinimapInput();
		check(QolSettings.minimapZoom() == 6.5, "switched off, a right-click leaves the saved level alone");
		zoomSwitch(true);
		QolSettings.setMinimapZoom(4.0);
		QolSettings.save();
	}
}
