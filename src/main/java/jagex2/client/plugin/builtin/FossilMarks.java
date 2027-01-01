package jagex2.client.plugin.builtin;

import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.SceneLoc;

/**
 * What the Fossil Island plugins share: where the island's places are, and RuneLite's two ways of
 * marking an object - the tiles it stands on (OverlayUtil.renderTileOverlay: a coloured line two
 * pixels wide round a dark wash, and a dot on the minimap) and its shape.
 *
 * NO STATE. Every method reads what it is handed and draws, so each plugin keeps its own list of
 * what to mark and nothing here outlives the frame.
 */
final class FossilMarks {

	private FossilMarks() {
	}

	/** Scene units to a tile. */
	static final int TILE = 128;

	/** RuneLite's OverlayUtil.renderPolygon: new Color(0, 0, 0, 50) inside a two pixel line. */
	static final int TILE_FILL_ALPHA = 50;
	static final int TILE_BORDER = 2;

	// Map squares, as world tiles {west, south, east, north}, all inclusive.

	/** The sea bed off the island: map squares 58_160 and 59_160, RuneLite's regions 15008 and 15264. */
	static final int[] SEA = { 3712, 10240, 3839, 10303 };

	/** pack/interface.pack: fossil_oxygen and fossil_oxygen_red, and each one's "amount". */
	static final int OXYGEN = 1676;
	static final int OXYGEN_PANEL = 1677;
	static final int OXYGEN_AMOUNT = 1679;
	static final int OXYGEN_RED = 31100;
	static final int OXYGEN_RED_PANEL = 31102;
	static final int OXYGEN_RED_AMOUNT = 31104;

	/** Whether any of the loaded scene is inside the area: RuneLite's getMapRegions test. */
	static boolean sceneTouches(PluginContext ctx, int[] area) {
		int west = ctx.sceneToWorldX(0);
		int south = ctx.sceneToWorldZ(0);
		return west <= area[2] && west + 103 >= area[0] && south <= area[3] && south + 103 >= area[1];
	}

	/** Whether the player stands inside the area. */
	static boolean standsIn(PluginContext ctx, int[] area) {
		int x = ctx.getWorldX();
		int z = ctx.getWorldZ();
		return x >= area[0] && x <= area[2] && z >= area[1] && z <= area[3];
	}

	/**
	 * The oxygen left, 0 to 100, or -1 when there is no oxygen on the screen to read.
	 *
	 * OFF THE SCREEN'S OWN PANEL, because the server sends the number nowhere else: fossil_oxygen is
	 * not a transmitted varp, and both panels are set to "<n>%" together (fossil_underwater.rs2).
	 */
	static int oxygen(PluginContext ctx) {
		int open = ctx.getOverlayInterfaceId();
		if (open == OXYGEN) {
			return percent(ctx.getInterfaceText(OXYGEN_AMOUNT));
		}
		return open == OXYGEN_RED ? percent(ctx.getInterfaceText(OXYGEN_RED_AMOUNT)) : -1;
	}

	/** "87%" as 87; -1 for anything else. */
	static int percent(String text) {
		if (text == null) {
			return -1;
		}
		String t = text.trim();
		if (t.length() < 2 || t.length() > 4 || t.charAt(t.length() - 1) != '%') {
			return -1;
		}
		int value = 0;
		for (int i = 0; i < t.length() - 1; i++) {
			char c = t.charAt(i);
			if (c < '0' || c > '9') {
				return -1;
			}
			value = value * 10 + (c - '0');
		}
		return value > 100 ? 100 : value;
	}

	/** The ground a loc stands on, as {x0, y0, ...} on the screen, or null when a corner is behind you. */
	static int[] footprint(PluginContext ctx, SceneLoc loc) {
		return footprint(ctx, loc.sceneTileX, loc.sceneTileZ, loc.width, loc.length);
	}

	static int[] footprint(PluginContext ctx, int tileX, int tileZ, int width, int length) {
		int[] out = new int[8];
		for (int i = 0; i < 4; i++) {
			int x = tileX + (i == 1 || i == 2 ? width : 0);
			int z = tileZ + (i >= 2 ? length : 0);
			if (!ctx.project(x * TILE, z * TILE, 0)) {
				return null;
			}
			out[i * 2] = ctx.getProjectedX();
			out[i * 2 + 1] = ctx.getProjectedY();
		}
		return out;
	}

	/** A shape with a line round it and a wash inside. Nothing for a shape there is none of. */
	static void area(OverlayGraphics g, int[] points, int border, int width, int fill, int alpha) {
		if (points == null) {
			return;
		}
		MarkerShapes.fill(g, points, fill, alpha);
		if (width > 0) {
			MarkerShapes.outline(g, points, border, width);
		}
	}

	/** RuneLite's renderTileOverlay, on the ground. */
	static void tile(PluginContext ctx, OverlayGraphics g, SceneLoc loc, int colour) {
		area(g, footprint(ctx, loc), colour, TILE_BORDER, 0x000000, TILE_FILL_ALPHA);
	}

	/** A loc's shape as it is drawn, or the tiles under it where it has none to give. */
	static int[] shape(PluginContext ctx, SceneLoc loc) {
		int[] hull = ctx.getLocHull(loc);
		return hull == null ? footprint(ctx, loc) : hull;
	}

	/** The dot renderTileOverlay puts on the minimap, over the loc's middle. */
	static void dot(PluginContext ctx, OverlayGraphics g, SceneLoc loc, int colour) {
		dot(ctx, g, loc.sceneTileX * TILE + loc.width * TILE / 2, loc.sceneTileZ * TILE + loc.length * TILE / 2, colour);
	}

	static void dot(PluginContext ctx, OverlayGraphics g, int sceneX, int sceneZ, int colour) {
		int[] at = ctx.projectMinimap(sceneX, sceneZ);
		if (at != null) {
			MarkerShapes.minimapDot(g, at[0], at[1], colour);
		}
	}
}
