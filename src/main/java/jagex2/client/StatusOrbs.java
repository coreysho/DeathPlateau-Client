/*
 * The four status orbs round the minimap: Hitpoints, Prayer, Run energy and Special attack.
 *
 * WHAT THEY ARE FOR, AND WHAT THEY ARE NOT. Old School hangs these on its minimap so a player can
 * see four numbers without opening a tab. Old School's are also buttons - quick-prayers, the run
 * toggle, the special attack bar - and these are NOT (owner's requirement: display only). There is
 * no menu on them and a click does nothing but stay where it landed: Client.handleMinimapInput
 * swallows it before the walk-here under it can turn it into a walk. A 2004 client has no
 * quick-prayers to toggle, and the run and special attack buttons already have a home in the
 * sidebar, which is where the game expects them to be pressed.
 *
 * WHERE THEY GO, AND WHY THERE. Measured against 377's own mapback rather than against a circle:
 * the hole the map is drawn through is not round. It is widest a little above the middle, comes
 * in to a point at the bottom between the two dragons' heads, and has the compass's own hole cut
 * out of its top-left corner. So there is one strip of frame down the left between the compass
 * and the dragons' tails - 25 pixels wide at its narrowest, at the height of the map's middle -
 * and then the bottom-left corner opens out under the tails. Old School's fixed layout stacks
 * Hitpoints, Prayer and Run down the left of its map and puts Special attack below them, and that
 * is what fits here too: three down the strip, following its curve, and Special attack out in the
 * corner the tails leave. Each one was placed by testing every pixel of its disc, plus a pixel of
 * air, against the mapback's hole (tools/clienttests/StatusOrbsTest checks it against the packed
 * cache): none of them covers a pixel of the map or of the compass, and the world map button keeps
 * the bottom-right corner to itself.
 *
 * INSIDE THE MINIMAP PANEL, for the reason MapOrb gives: the panel is drawn by every layout, so
 * fixed, classic and modern all have them, and a click is in the same panel coordinates in all
 * three.
 *
 * THE NUMBER IS INSIDE THE ORB, where Old School puts an icon and has the number beside it. Its
 * number box hangs off the left of each orb, and here there is nothing to the left of the strip -
 * it is the edge of the panel. Twenty-three pixels across holds three digits of the game's small
 * font and nothing else, and of an icon and a number, the number is the point. The orbs are told
 * apart by their order, which is Old School's, and by their colour.
 *
 * DRAWN, NOT IMPORTED, like the world map button: 2004's media has no orb art, and Old School's is
 * not ours. A dark well in a dark rim, filled from the bottom with the stat's colour as far as the
 * value goes, a glint of glass, and the number over it.
 */
package jagex2.client;

import jagex2.graphics.Pix2D;
import jagex2.graphics.PixFont;

public final class StatusOrbs {

	/** Which orb, in the order they run down the frame. */
	public static final int HITPOINTS = 0;

	public static final int PRAYER = 1;

	public static final int RUN = 2;

	public static final int SPECIAL = 3;

	public static final int COUNT = 4;

	/** Their names, for the F9 rows and for the tests' messages. */
	public static final String[] NAMES = { "Hitpoints", "Prayer", "Run energy", "Special attack" };

	/**
	 * Special attack energy, 0 to 1000: content's sa_energy (transmit=yes), packed as varp 300 in
	 * pack/varp.pack ("300=sa_energy"). Read from the pack, not guessed - a varp id is only ever
	 * what the pack file says it is.
	 */
	public static final int VARP_SA_ENERGY = 300;

	/** Whether run is on: content's option_run (transmit=yes, clientcode 7), varp 173. */
	public static final int VARP_OPTION_RUN = 173;

	/** The skills the first two read, as the client numbers them. */
	public static final int SKILL_HITPOINTS = 3;

	public static final int SKILL_PRAYER = 5;

	/**
	 * Their middles, in the minimap panel's own pixels, and how far out they go. See the top of
	 * the file for how these were chosen; StatusOrbsTest holds them to it.
	 */
	public static final int[] CENTRE_X = { 16, 12, 13, 29 };

	public static final int[] CENTRE_Y = { 46, 72, 98, 124 };

	public static final int RADIUS = 11;

	/** The rows of the well: WELL above the middle and WELL below it. */
	public static final int WELL = 8;

	/**
	 * THE RINGS, from the middle out, as distances from the centre. Measured per pixel rather than
	 * drawn as stacked discs, so each ring is exactly one pixel all the way round instead of
	 * doubling up where a disc's rows step.
	 *
	 *   up to WELL_EDGE   the well, which fills with the stat's colour as far as its value goes
	 *   to LINE_EDGE      a dark line round the well
	 *   to RING_EDGE      the rim, in the frame's stone, lit along the top-left
	 *   to RADIUS + 0.4   a dark outline
	 *
	 * The rim and the outline are the two pixels the Regeneration Meter paints its arc over
	 * (RIM_INNER outwards), which is why they are a ring of their own and not part of the well.
	 */
	static final double WELL_EDGE = RADIUS - 2.4;

	static final double LINE_EDGE = RADIUS - 1.4;

	static final double RING_EDGE = RADIUS - 0.5;

	static final double OUTER_EDGE = RADIUS + 0.4;

	/** Where the rim starts, for anything that draws on it: the meter's arc covers RIM_INNER to OUTER_EDGE. */
	public static final double RIM_INNER = LINE_EDGE;

	private static final int RIM_DARK = 0x1C1711;
	private static final int RIM = 0x4A3F31;
	private static final int RIM_LIGHT = 0x7A6D5B;
	private static final int EMPTY = 0x15120E;

	/**
	 * What each one fills with. Old School's colours where it has them - red for Hitpoints, a pale
	 * blue for Prayer, amber for Run - and a green-blue for Special attack, further from Prayer's
	 * blue than Old School's own, because here the colour is what tells the two apart.
	 */
	private static final int[] FILL = { 0xC0281E, 0x3AA6D8, 0xD9A030, 0x2FB58C };

	/** Run's fill while walking: the same amber, dimmed, so the orb also says which you are doing. */
	private static final int RUN_WALKING = 0x8A6B2E;

	private StatusOrbs() {
	}

	/**
	 * Which orb a point in the minimap panel is on, or -1.
	 *
	 * ROUND, like MapOrb's, because the walk-here click under them is a rectangle and every pixel
	 * these take is one the player can no longer walk to. They sit on frame rather than map, so
	 * in practice a click they take was never a walk - but a circle takes no more than it draws.
	 */
	public static int orbAt(int localX, int localY) {
		for (int orb = 0; orb < COUNT; orb++) {
			int dx = localX - CENTRE_X[orb];
			int dy = localY - CENTRE_Y[orb];
			if (dx * dx + dy * dy <= RADIUS * RADIUS) {
				return orb;
			}
		}
		return -1;
	}

	/**
	 * The number's colour, by how full the orb is: green full, yellow at half, red empty, and the
	 * colours between them in between - Old School's orb text. Above full (a boosted stat) stays
	 * green.
	 */
	public static int textColour(int value, int max) {
		if (max <= 0) {
			return 0x00FF00;
		}
		int part = value * 255 / max;
		if (part >= 255) {
			return 0x00FF00;
		}
		if (part < 0) {
			part = 0;
		}
		if (part >= 128) {
			// yellow to green: red falls from 255 to 0 over the top half
			return ((255 - (part - 128) * 2) << 16) | 0x00FF00;
		}
		// red to yellow: green rises from 0 to 255 over the bottom half
		return 0xFF0000 | ((part * 2) << 8);
	}

	/** How many of the well's rows a value fills, from the bottom: 0 to WELL * 2 + 1. */
	public static int filledRows(int value, int max) {
		int rows = WELL * 2 + 1;
		if (max <= 0 || value <= 0) {
			return 0;
		}
		if (value >= max) {
			return rows;
		}
		// rounded up, so anything above nothing shows at least a line of colour
		return Math.max(1, (value * rows + max - 1) / max);
	}

	/** The colour an orb fills with. {@code lit} is Run's "running": walking dims it. */
	public static int fillColour(int orb, boolean lit) {
		if (orb == RUN && !lit) {
			return RUN_WALKING;
		}
		return FILL[orb];
	}

	/**
	 * Draws one orb into whatever Pix2D is bound, which is the minimap panel.
	 *
	 * @param value what the number says.
	 * @param max what counts as full - the base level, or 100.
	 * @param lit Run only: whether run is on. Ignored by the other three.
	 */
	public static void draw(int orb, int value, int max, boolean lit, PixFont font) {
		int cx = CENTRE_X[orb];
		int cy = CENTRE_Y[orb];
		int fill = fillColour(orb, lit);
		int rows = filledRows(value, max);
		int wellRows = WELL * 2 + 1;
		for (int dy = -RADIUS; dy <= RADIUS; dy++) {
			for (int dx = -RADIUS; dx <= RADIUS; dx++) {
				double d = Math.sqrt(dx * dx + dy * dy);
				int colour;
				if (d > OUTER_EDGE) {
					continue;
				} else if (d > RING_EDGE || d > WELL_EDGE && d <= LINE_EDGE) {
					colour = RIM_DARK;
				} else if (d > LINE_EDGE) {
					// lit where the light comes from, the top-left, as MapOrb's bevel is
					colour = dx + dy < -RADIUS / 2 ? RIM_LIGHT : RIM;
				} else if (WELL - dy < rows) {
					colour = liquid(fill, dx, dy, WELL - dy == rows - 1 && rows < wellRows);
				} else {
					colour = EMPTY;
				}
				Pix2D.hline(cx + dx, colour, cy + dy, 1);
			}
		}
		// A glint of glass at the top-left of the well.
		Pix2D.hlineTrans(cy - WELL + 2, cx - 4, 3, 120, 0xFFFFFF);
		Pix2D.hlineTrans(cy - WELL + 3, cx - 5, 2, 90, 0xFFFFFF);

		if (font != null) {
			String text = String.valueOf(value);
			int x = cx - inkWidth(font, text) / 2 - font.charOffsetX[text.charAt(0)];
			int y = baseline(font, cy);
			font.drawString(x + 1, 0x000000, y + 1, text);
			font.drawString(x, textColour(value, max), y, text);
		}
	}

	/**
	 * One pixel of the liquid: lit on the left and shaded on the right so it reads as round, and
	 * a bright line along its surface where it meets the empty part of the well.
	 */
	private static int liquid(int fill, int dx, int dy, boolean surface) {
		if (surface) {
			return shade(fill, 330);
		}
		return shade(fill, 300 - (dx + WELL) * 150 / (WELL * 2));
	}

	/** How wide a string's ink is, without the space the font leaves before and after it. */
	static int inkWidth(PixFont font, String text) {
		char first = text.charAt(0);
		char last = text.charAt(text.length() - 1);
		int trailing = font.charAdvance[last] - font.charOffsetX[last] - font.charMaskWidth[last];
		return font.stringWid(text) - font.charOffsetX[first] - trailing;
	}

	/** The y to hand drawString so a digit's ink is centred on cy. */
	static int baseline(PixFont font, int cy) {
		int top = font.charOffsetY['0'];
		int tall = font.charMaskHeight['0'];
		return cy + font.height - top - tall / 2;
	}

	/** A colour scaled by part/256: below 256 darker, above lighter (clamped). */
	static int shade(int rgb, int part) {
		int r = Math.min(255, (rgb >> 16 & 0xFF) * part >> 8);
		int g = Math.min(255, (rgb >> 8 & 0xFF) * part >> 8);
		int b = Math.min(255, (rgb & 0xFF) * part >> 8);
		return r << 16 | g << 8 | b;
	}
}
