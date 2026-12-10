package jagex2.client.worldmap;

/**
 * Where things land on a world map, with no window in it: the arithmetic the desktop's MapWindow
 * and the phone's map screen both draw by, so the two cannot drift apart. Every method is pure.
 */
public final class MapGeometry {

	/**
	 * Where underground stops being underground.
	 *
	 * THE WORLD IS TWO BANDS, not one map. Of this build's 702 squares, 523 are surface in rows
	 * 40 to 85 and 179 are underground in rows 142 to 161, with fifty-six empty rows between
	 * them - so a quarter of the map could be drawn perfectly and still never be seen, because
	 * reaching it meant dragging through nothing.
	 *
	 * AND THE TWO BANDS LINE UP. 175 of those 179 underground squares sit exactly a hundred
	 * rows north of the surface square they are under, which is what makes a toggle possible
	 * rather than a menu: the place under here is at the same x, this z plus six thousand four
	 * hundred. The other four have no twin, and those fall back to the nearest square there is.
	 */
	public static final int UNDER_FROM = 140 * MapSquare.SQUARE;

	public static final int UNDER_STEP = 100 * MapSquare.SQUARE;

	/**
	 * The window pixel the world's tile 0 would sit at, across and down.
	 *
	 * EVERYTHING ELSE IS MEASURED FROM THESE TWO and they do not agree with each other: x grows
	 * east and so does a picture, but z grows north and a picture grows down. So one of them
	 * subtracts the centre and the other adds it, which is the kind of asymmetry that looks
	 * like a typo and reads, when it is wrong, as a perfectly ordinary map of somewhere else.
	 */
	public static int originAcross(int wide, int centreX, int zoom) {
		return wide / 2 - centreX * zoom;
	}

	public static int originDown(int high, int centreZ, int zoom) {
		return high / 2 + centreZ * zoom;
	}

	/** Where a thing at tile or square x starts, across. */
	public static int acrossOf(int originX, int x, int step) {
		return originX + x * step;
	}

	/**
	 * Where a thing at tile or square z starts, down.
	 *
	 * The +1 is because a picture is placed by its top edge and z counts up from the bottom: a
	 * square at z sits between z and z+1, so its top is the far one.
	 */
	public static int downOf(int originZ, int z, int step) {
		return originZ - (z + 1) * step;
	}

	/** Where a drag of this many pixels leaves the centre. Dragging east shows what is west. */
	public static int pannedX(int fromX, int byPixels, int zoom) {
		return fromX - byPixels / zoom;
	}

	/** And down the window is north, so dragging down shows what is south. */
	public static int pannedZ(int fromZ, int byPixels, int zoom) {
		return fromZ + byPixels / zoom;
	}

	/** Whether a world z is in the underground band rather than on the surface. */
	public static boolean isUnderground(int tileZ) {
		return tileZ >= UNDER_FROM;
	}

	/**
	 * The same place in the other band: under here if we are above, above here if we are under.
	 *
	 * One step either way rather than two functions, because the map has exactly two bands and
	 * this is the content's own relation between them - six thousand four hundred tiles.
	 */
	public static int twinOf(int tileZ) {
		return isUnderground(tileZ) ? tileZ - UNDER_STEP : tileZ + UNDER_STEP;
	}

	/**
	 * Where the jump out of this band lands, or -1 if one step would not leave it.
	 *
	 * A STEP IS NOT ALWAYS A BAND CHANGE, which is the hole a round-trip check over every z
	 * found: the underground band starts at row 140 and the step is a hundred rows, so from
	 * row 240 and up - far north of the last square the world has, but reachable by dragging -
	 * taking a hundred rows off still leaves you underground. A button that reads "Surface"
	 * and then does not surface is worse than one that admits it has to go somewhere else, so
	 * this says -1 and the caller falls back to the nearest square in the band it wants.
	 */
	public static int jumpTo(int fromZ) {
		int to = twinOf(fromZ);
		return isUnderground(to) == isUnderground(fromZ) ? -1 : to;
	}

	/**
	 * Whether a label of this rank is worth drawing at this zoom.
	 *
	 * ALL HUNDRED AND NINETEEN AT ONCE IS NOT A MAP, it is a list with ground behind it. Zoomed
	 * right out a window shows four hundred squares, so only the kingdoms and the towns get a
	 * name there - thirty of them - and the guilds, mines and camps appear as soon as there is
	 * room to read them.
	 */
	public static boolean labelShown(int rank, int zoom) {
		return rank > MapLabels.RANK_PLACE || zoom > 1;
	}

	/** The world tile under a window pixel, which is what the readout at the bottom says. */
	public static int tileAcross(int px, int originX, int zoom) {
		return Math.floorDiv(px - originX, zoom);
	}

	public static int tileDown(int py, int originZ, int zoom) {
		return Math.floorDiv(originZ - py, zoom);
	}

	private MapGeometry() {
	}
}
