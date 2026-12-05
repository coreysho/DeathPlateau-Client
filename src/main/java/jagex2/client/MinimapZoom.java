package jagex2.client;

/**
 * Zooming the minimap, as Old School does it with RuneLite's Minimap plugin "Zoom" option on.
 *
 * WHAT RUNELITE DOES, and so what this does. The zoom is a number of screen pixels a tile:
 * Client.getMinimapZoom() in RuneLite's API, "The default is 4". The wheel over the minimap moves
 * it a quarter at a time between 2 and 8 - the 25 levels from 2.00 to 8.00 that the plugin hub's
 * Default Minimap Zoom offers to start at - with the wheel turned up (away from the player, a
 * negative rotation) zooming in, as it does for the camera. A right-click
 * on the minimap puts it back to 4 ("The zoom can be reset to the default level by right
 * clicking the minimap", RuneLite 1.9.0's release notes). RuneLite saves the level to its config
 * every eleven seconds and sets it again when the plugin starts, so it lasts across logins and
 * restarts; here it is a line of qol_settings.dat (QolSettings.minimapZoom), saved once the wheel
 * has stopped. The option ships ON in RuneLite, and ships ON here.
 *
 * WHAT 377 ALREADY HAD. The map is a 512x512 picture of the scene, four texels a tile
 * (createMinimap), drawn rotated through the round hole in the frame by Pix32.drawRotatedMasked
 * with a scale: 256 is a texel a pixel, the game's four pixels a tile. 377 already nudged that
 * scale - macroMinimapZoom, the anti-macro wobble that is switched off in this client
 * (MACRO_ANTIBOT_CAMERA_JITTER) - and every dot, flag, icon and the click went through the same
 * "macroMinimapZoom + 256". The zoom is one more factor on that number, scale(), so every one of
 * those places zooms with the map by changing what they already read, and at 4 pixels a tile the
 * number is exactly what it always was.
 *
 * Pure arithmetic, no client, so it can be tested on its own (tools/clienttests/MinimapZoomTest).
 */
public final class MinimapZoom {

	/** Pixels a tile, RuneLite's range and step. */
	public static final double MIN = 2.0;
	public static final double MAX = 8.0;
	public static final double DEFAULT = 4.0;
	public static final double STEP = 0.25;

	/** The map picture's own resolution: createMinimap draws each tile as 4x4 texels. */
	public static final int TEXELS_PER_TILE = 4;

	private MinimapZoom() {
	}

	/** A level held to the range; anything that is not a number is the default. */
	public static double clamp(double level) {
		if (Double.isNaN(level)) {
			return DEFAULT;
		}
		return Math.max(MIN, Math.min(MAX, level));
	}

	/**
	 * The level after a turn of the wheel. Java's rotation is negative turned up, away from the
	 * player, and up zooms in - more pixels a tile - as it does for the camera and in RuneLite.
	 */
	public static double wheel(double level, int rotation) {
		return clamp(level - rotation * STEP);
	}

	/**
	 * drawRotatedMasked's scale at `pixelsPerTile`: how many 256ths of a texel one screen pixel
	 * covers. 4 pixels a tile is a texel a pixel, so 256 plus the anti-macro wobble - exactly the
	 * number 377 always drew with. Twice the pixels a tile is half the texels a pixel.
	 */
	public static int scale(double pixelsPerTile, int macroZoom) {
		return (int) Math.round((256 + macroZoom) * TEXELS_PER_TILE / clamp(pixelsPerTile));
	}

	/**
	 * The texel of the map picture drawn at (dx, dy) pixels from the middle of the round map (98, 80
	 * on the minimap panel), as {column, row}: Pix32.drawRotatedMaskedClipped's arithmetic for that
	 * one pixel, with the same sine (Math.sin, not a table) and the same rounding, so a click and
	 * the picture agree on every pixel. `centreColumn`/`centreRow` are the texel under the middle,
	 * `angle` the map's turn (0-2047) and `scale` drawRotatedMasked's (scale()).
	 *
	 * The drawing walks the pixels adding a step per column and per row; the sum it reaches at
	 * column i, row j is (centre << 16) + (i - 73) * cos + (j - 75) * sin exactly, because nothing
	 * in it overflows, so this is the same number reached in one go.
	 */
	public static int[] texelAt(int dx, int dy, int centreColumn, int centreRow, int angle, int scale) {
		int sin = (int) (Math.sin((double) angle / 326.11D) * 65536.0D);
		int cos = (int) (Math.cos((double) angle / 326.11D) * 65536.0D);
		int s = scale * sin >> 8;
		int c = scale * cos >> 8;
		int column = (centreColumn << 16) + dx * c + dy * s >> 16;
		int row = (centreRow << 16) + (dy * c - dx * s) >> 16;
		return new int[] { column, row };
	}

	/**
	 * How far an offset of (dx, dz) map texels lands from the centre of the minimap on screen, in
	 * pixels, squared. The reach tests the game makes on its dots (80 pixels to be drawn, 50 to be
	 * drawn over the frame's edge, 65 for the hint arrow to point) are distances on the SCREEN -
	 * the round hole is a fixed size whatever the zoom - while the offsets are texels; at scale 256
	 * the two are the same number, which is why 377 could test the texels directly.
	 */
	public static int screenDistanceSquared(int dx, int dz, int scale) {
		long texels = (long) dx * dx + (long) dz * dz;
		long pixels = (texels << 16) / ((long) scale * scale);
		return pixels > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) pixels;
	}
}
