/*
 * The four status orbs by the minimap - Hitpoints, Prayer, Run energy and Special attack - drawn
 * the way Old School draws them, from Old School's own sprites, where Old School puts them.
 *
 * WHAT THEY ARE FOR, AND WHAT THEY ARE NOT. Old School's orbs are also buttons - quick-prayers,
 * the run toggle, the special attack bar. These are NOT (owner's requirement: display only). There
 * is no menu on them, no hover frame (Old School swaps in sprite 1072 under the mouse because the
 * orb can be clicked; these cannot), and a click on one is swallowed so it never walks you to the
 * ground behind it (Client.handleMinimapInput, and Layout.areaAt where they hang over the scene).
 *
 * EVERY NUMBER HERE IS READ FROM AN OLD SCHOOL CACHE (caches/osrs-2746), not judged by eye:
 *
 *   WHERE. Interface 160 is the orbs. Its root fills component 548.25, which sits at (0,0) in
 *   548.9 - the minimap's corner of the fixed screen, at (516,4). The minimap's frame (sprite
 *   1182, 172x156) is at (29,0) in it, so at (545,4): the very place 377's mapback is, and the
 *   same size, with the round map at (25,5) inside both. Old School's fixed screen is 377's, so
 *   the orbs go at the same pixels, unmoved: their containers are 160.7, .18, .26 and .34, at
 *   (0,37), (0,71), (10,103) and (32,128) from (516,4). That hangs them 29 pixels off the left of
 *   the minimap panel onto the frame's stone (backvmid1, Old School's sprite 1037 in the same
 *   place), and the special attack orb 6 pixels below it onto the strip above the tabs - both
 *   exactly as Old School has it.
 *
 *   WHAT EACH IS MADE OF (the children of each container, drawn in their order): the frame (1071)
 *   at (0,0), 57x34, with the number's plaque on its left; the number, a text component at
 *   (4,16) 23x13 in the small font (494, p11_full), centred both ways, with a shadow; the fill at
 *   (27,4), 26x26, drawn with transparency 25; the empty ball (1059) in a 26-wide container at
 *   (27,4) whose HEIGHT is the empty part, so it shows only that many rows from the top; and the
 *   icon over it all.
 *
 *   THE NUMBERS, from client script 449, which every orb calls: the text is the value (never
 *   below 0), the empty part is 26 * (max - value) / max rows, and the colour is green over half
 *   way to red at nothing through yellow at half - see textColour. Scripts 446, 456, 447/454 and
 *   2069/2792 pick the sprites: hitpoints by poison (varp 102), prayer by quick-prayers, run by
 *   option_run (varp 173), special attack by sa_attack (varp 301).
 *
 * WHAT IS DIFFERENT HERE, and why:
 *   - Poison is not sent to this client (content's poison varp is not transmit=yes), so the
 *     hitpoints orb is always red. The poison and venom sprites are bundled and drawable.
 *   - There are no quick-prayers, so the prayer orb never shows its "on" sprites - which is
 *     also what Old School shows while prayers are switched on by hand.
 *   - The number uses 377's small font, which is Old School's p11_full glyph for glyph; only the
 *     7's advance differs (5 here, 6 there), so the digits are laid out with Old School's.
 *   - Resizable: the client draws the fixed frame into a buffer and copies the panels out, and the
 *     stone the orbs hang over is not part of any panel. So there they are drawn after the panels,
 *     straight over the scene at the same offset from the minimap (scaled with the HUD), which is
 *     what Old School's resizable layouts do - the orbs float beside the map.
 *
 * DRAWN ONCE A FRAME INTO A LAYER (render), an ARGB buffer covering the four, and laid from there
 * onto whatever is under them (composite). The Regeneration Meter's arcs are part of that layer:
 * they are RuneLite's RegenMeterOverlay arcs, drawn by the client where the plugin says (setArc),
 * because outside the minimap panel there is nothing a plugin overlay could draw into.
 */
package jagex2.client;

import java.awt.image.BufferedImage;
import java.io.InputStream;

import javax.imageio.ImageIO;

import jagex2.graphics.Pix2D;
import jagex2.graphics.PixFont;

public final class StatusOrbs {

	/** Which orb, in the order Old School's interface 160 lists them. */
	public static final int HITPOINTS = 0;

	public static final int PRAYER = 1;

	public static final int RUN = 2;

	public static final int SPECIAL = 3;

	public static final int COUNT = 4;

	/** Their names, for the F9 rows and for the tests' messages. */
	public static final String[] NAMES = { "Hitpoints", "Prayer", "Run energy", "Special attack" };

	/** Special attack energy, 0 to 1000: content's sa_energy (transmit=yes), varp 300 in pack/varp.pack. */
	public static final int VARP_SA_ENERGY = 300;

	/** The special attack bar switched on: content's sa_attack (transmit=yes), varp 301 - Old School's too. */
	public static final int VARP_SA_ATTACK = 301;

	/** Whether run is on: content's option_run (transmit=yes), varp 173 - Old School's too. */
	public static final int VARP_OPTION_RUN = 173;

	/** The skills the first two read, as the client numbers them. */
	public static final int SKILL_HITPOINTS = 3;

	public static final int SKILL_PRAYER = 5;

	/** Interface 160's root on the fixed screen: component 548.25, at (0,0) in 548.9, which is at (516,4). */
	public static final int ROOT_X = 516;

	public static final int ROOT_Y = 4;

	/** Each orb's container from the root: 160.7, 160.18, 160.26 and 160.34. */
	public static final int[] ORB_X = { 0, 0, 10, 32 };

	public static final int[] ORB_Y = { 37, 71, 103, 128 };

	/** The containers' size, which is the frame's (sprite 1071). */
	public static final int ORB_W = 57;

	public static final int ORB_H = 34;

	/** The ball - fill, empty and icon - in its container: 160.11, .14 and .17 at (27,4), 26x26. */
	public static final int BALL_X = 27;

	public static final int BALL_Y = 4;

	public static final int BALL = 26;

	/** The number: 160.10, at (4,16), 23x13, centred both ways. */
	public static final int TEXT_X = 4;

	public static final int TEXT_Y = 16;

	public static final int TEXT_W = 23;

	public static final int TEXT_H = 13;

	/** The fill's transparency (160.11's), out of 256. */
	public static final int FILL_TRANS = 25;

	/** The empty ball's while poisoned (script 446 sets it); 0 otherwise. */
	public static final int EMPTY_TRANS_POISONED = 100;

	/** Old School's p11_full advances for 0-9 (font 494's metrics). 377's 7 is a pixel narrower. */
	public static final int[] DIGIT_ADVANCE = { 7, 4, 7, 6, 5, 6, 7, 6, 7, 7 };

	/** The layer: the root's box round the four orbs, (0,37) to (89,162). */
	public static final int LAYER_X = 0;

	public static final int LAYER_Y = 37;

	public static final int LAYER_W = 89;

	public static final int LAYER_H = 125;

	/**
	 * The box an arc's mask covers: the ball's own 26 (RuneLite's RegenMeterOverlay draws its
	 * circle on exactly that box, bounds.x + 27 and the middle of the container's height less 13)
	 * and 2 more all round, as the 2-pixel stroke is centred on the circle and reaches 1 outside it.
	 */
	public static final int ARC_PAD = 2;

	public static final int ARC_BOX = BALL + 2 * ARC_PAD;

	/** The sprites, by file name; their order is the index into SPRITE. */
	public static final String[] FILES = { "frame", "empty", "hitpoints", "hitpoints_poison", "hitpoints_venom",
		"hitpoints_icon", "prayer", "prayer_active", "prayer_icon", "prayer_icon_active", "run", "run_active",
		"walk_icon", "run_icon", "special", "special_active", "special_icon" };

	public static final int FRAME = 0;

	public static final int EMPTY = 1;

	/** Fill and icon per orb, unlit and lit: [orb][lit]. Hitpoints' lit fills are poison and venom. */
	public static final int[][] FILL = { { 2, 3, 4 }, { 6, 7 }, { 10, 11 }, { 14, 15 } };

	public static final int[][] ICON = { { 5, 5, 5 }, { 8, 9 }, { 12, 13 }, { 16, 16 } };

	/** ARGB, 0 where clear, on each sprite's full canvas. Null until load(). */
	private static int[][] sprite;

	private static int[] spriteW;

	private static boolean tried;

	/** Whether the orbs are on the screen this frame: set by the client, asked by Layout.areaAt. */
	public static volatile boolean onScreen;

	/** The meter's arcs, set through PluginContext.setStatusOrbArc: 0 to 1 of the way round, or none. */
	private static final double[] arcPart = new double[COUNT];

	private static final int[] arcColour = new int[COUNT];

	/** Which pixels of each arc's ARC_BOX are drawn, row by row; RuneLite's stroke, rasterised by Java2D. */
	private static final boolean[][] arcMask = new boolean[COUNT][];

	static {
		for (int i = 0; i < COUNT; i++) {
			arcPart[i] = -1;
		}
		// Resizable: a point over an orb, off the minimap panel, is still the minimap's (Layout.areaAt).
		Layout.offPanel = new Layout.FixedHit() {
			@Override
			public boolean at(int fixedX, int fixedY) {
				return onScreen && orbAt(fixedX, fixedY) != -1;
			}
		};
	}

	private StatusOrbs() {
	}

	/** Reads the bundled sprites once. False if they are not there, and then nothing is drawn. */
	public static synchronized boolean load() {
		if (tried) {
			return sprite != null;
		}
		tried = true;
		int[][] px = new int[FILES.length][];
		int[] wide = new int[FILES.length];
		for (int i = 0; i < FILES.length; i++) {
			InputStream in = null;
			try {
				in = StatusOrbs.class.getResourceAsStream("/deathplateau/orbs/" + FILES[i] + ".png");
				if (in == null) {
					return false;
				}
				BufferedImage img = ImageIO.read(in);
				if (img == null) {
					return false;
				}
				int w = img.getWidth();
				int h = img.getHeight();
				px[i] = new int[w * h];
				img.getRGB(0, 0, w, h, px[i], 0, w);
				for (int p = 0; p < px[i].length; p++) {
					if ((px[i][p] >>> 24) == 0) {
						px[i][p] = 0;
					}
				}
				wide[i] = w;
			} catch (Throwable error) {
				return false;
			} finally {
				try {
					if (in != null) {
						in.close();
					}
				} catch (Throwable ignored) {
				}
			}
		}
		sprite = px;
		spriteW = wide;
		return true;
	}

	// ------------------------------------------------------------------ what an orb shows

	/**
	 * The number's colour: script 449's, which calls proc 246 to clamp and pack it.
	 *
	 *   half = max / 2
	 *   half 0:          green if value >= max, else red
	 *   above half:      (255 - 255 * (value - half) / half, 255, 0)  - yellow down to green
	 *   half or below:   (255, 255 * value / half, 0)                 - red up to yellow
	 *
	 * with the value held to 0..max first (so a boosted stat stays green) and a max of 0 taken as 1.
	 */
	public static int textColour(int value, int max) {
		if (max <= 0) {
			max = 1;
		}
		if (value <= 0) {
			value = 0;
		}
		if (value > max) {
			value = max;
		}
		int half = max / 2;
		if (half <= 0) {
			return value >= max ? 0x00FF00 : 0xFF0000;
		}
		if (value > half) {
			return rgb(255 - 255 * (value - half) / half, 255, 0);
		}
		return rgb(255, value * 255 / half, 0);
	}

	/** Proc 246: each part held to 0..255. */
	private static int rgb(int r, int g, int b) {
		r = Math.max(0, Math.min(255, r));
		g = Math.max(0, Math.min(255, g));
		b = Math.max(0, Math.min(255, b));
		return r << 16 | g << 8 | b;
	}

	/** How many rows of the ball, from the top, are the empty sprite: script 449's if_setsize. */
	public static int emptyRows(int value, int max) {
		if (max <= 0) {
			max = 1;
		}
		if (value <= 0) {
			value = 0;
		}
		if (value > max) {
			value = max;
		}
		return BALL * (max - value) / max;
	}

	/** What the number says: the value, never below 0 (script 449). Above the max it says so. */
	public static String text(int value) {
		return String.valueOf(Math.max(0, value));
	}

	/**
	 * Which orb a point of the fixed frame is on - its frame's drawn pixels, not its box - or -1.
	 * The last one drawn is the one on top, so they are asked in reverse.
	 */
	public static int orbAt(int fixedX, int fixedY) {
		if (!load()) {
			return -1;
		}
		for (int orb = COUNT - 1; orb >= 0; orb--) {
			int x = fixedX - ROOT_X - ORB_X[orb];
			int y = fixedY - ROOT_Y - ORB_Y[orb];
			if (x >= 0 && y >= 0 && x < ORB_W && y < ORB_H && sprite[FRAME][y * ORB_W + x] != 0) {
				return orb;
			}
		}
		return -1;
	}

	/** The middle of an orb's ball on the fixed frame, where the arc goes round: {x, y}, in whole pixels. */
	public static int[] ballCentre(int orb) {
		return new int[] { ROOT_X + ORB_X[orb] + BALL_X + BALL / 2, ROOT_Y + ORB_Y[orb] + BALL_Y + BALL / 2 };
	}

	// ------------------------------------------------------------------ the meter's arcs

	/**
	 * An arc round an orb's ball, `part` of the way round (0 to 1) clockwise from twelve o'clock,
	 * in the colour given; a part of 0 or less, or no mask, takes it away. `mask` is ARC_BOX x
	 * ARC_BOX, row by row, with the ball's box at (ARC_PAD, ARC_PAD): which pixels the stroke
	 * covers. The pixels are worked out by Java2D on the plugin side (PluginContext.setStatusOrbArc
	 * strokes RuneLite's own Arc2D), so they are RuneLite's to the pixel, and this only lays them
	 * into the layer - which also keeps java.awt.geom out of the client the browser build compiles.
	 */
	public static void setArc(int orb, double part, boolean[] mask, int colour) {
		if (orb < 0 || orb >= COUNT) {
			return;
		}
		boolean none = part <= 0 || mask == null || mask.length != ARC_BOX * ARC_BOX;
		arcPart[orb] = none ? -1 : part;
		arcMask[orb] = none ? null : mask;
		arcColour[orb] = colour & 0xFFFFFF;
	}

	public static double arcPart(int orb) {
		return arcPart[orb];
	}

	public static void clearArcs() {
		for (int i = 0; i < COUNT; i++) {
			arcPart[i] = -1;
			arcMask[i] = null;
		}
	}

	// ------------------------------------------------------------------ Prayer (API 26)

	/** Words in place of an orb's number (RuneLite's "Show time left"), or null for the number. */
	private static final String[] textOverride = new String[COUNT];

	/** The flick helper's line: where across the ball (0 to 1), how tall (0 to 1), and its colour; across < 0 for none. */
	private static final double[] markerAcross = { -1, -1, -1, -1 };

	private static final double[] markerTall = new double[COUNT];

	private static final int[] markerColour = new int[COUNT];

	/** What an orb says instead of its number, or null to put the number back. */
	public static void setText(int orb, String text) {
		if (orb >= 0 && orb < COUNT) {
			textOverride[orb] = text;
		}
	}

	public static String textOverride(int orb) {
		return orb >= 0 && orb < COUNT ? textOverride[orb] : null;
	}

	/**
	 * RuneLite's prayer flick helper on an orb's ball: a line one pixel wide, `across` of the way
	 * from its left edge (0 to 1) and `tall` of its height (0 to 1), centred on the ball's middle
	 * row, in the colour given. An `across` below 0 takes it away.
	 */
	public static void setMarker(int orb, double across, double tall, int colour) {
		if (orb < 0 || orb >= COUNT) {
			return;
		}
		markerAcross[orb] = across < 0 ? -1 : Math.min(1, across);
		markerTall[orb] = Math.max(0, Math.min(1, tall));
		markerColour[orb] = colour & 0xFFFFFF;
	}

	public static double markerAcross(int orb) {
		return orb >= 0 && orb < COUNT ? markerAcross[orb] : -1;
	}

	/** The flick line into the layer: RuneLite's fillRect(innerX + xOffset, innerY + yOffset, 1, height). */
	private static void marker(int[] layer, int orb) {
		int h = (int) (markerTall[orb] * BALL);
		if (h <= 0) {
			return;
		}
		int x = ORB_X[orb] - LAYER_X + BALL_X + (int) (markerAcross[orb] * BALL);
		if (x >= ORB_X[orb] - LAYER_X + BALL_X + BALL) {
			x = ORB_X[orb] - LAYER_X + BALL_X + BALL - 1;
		}
		int y = ORB_Y[orb] - LAYER_Y + BALL_Y + BALL / 2 - h / 2;
		for (int j = 0; j < h; j++) {
			int ly = y + j;
			if (x >= 0 && x < LAYER_W && ly >= 0 && ly < LAYER_H) {
				layer[ly * LAYER_W + x] = 0xFF000000 | markerColour[orb];
			}
		}
	}

	// ------------------------------------------------------------------ drawing

	/**
	 * The four orbs into `layer` (LAYER_W x LAYER_H, ARGB, cleared first), in interface 160's order.
	 *
	 * @param value what each number says: hitpoints, prayer, run energy (0-100), special attack (0-100).
	 * @param max what counts as full: the two base levels, then 100 and 100.
	 * @param state each orb's sprite: hitpoints 0 normal, 1 poisoned, 2 envenomed; the others 0, or
	 *        1 lit - quick-prayers on, running, the special attack bar switched on.
	 * @return false if the sprites could not be read, and then the layer is empty.
	 */
	public static boolean render(int[] layer, int[] value, int[] max, int[] state, PixFont font) {
		java.util.Arrays.fill(layer, 0);
		if (!load()) {
			return false;
		}
		for (int orb = 0; orb < COUNT; orb++) {
			int ox = ORB_X[orb] - LAYER_X;
			int oy = ORB_Y[orb] - LAYER_Y;
			int s = Math.max(0, Math.min(FILL[orb].length - 1, state[orb]));
			plot(layer, FRAME, ox, oy, 0, ORB_H);
			if (font != null) {
				String words = textOverride[orb];
				number(layer, font, ox, oy, words != null ? words : text(value[orb]), textColour(value[orb], max[orb]));
			}
			plot(layer, FILL[orb][s], ox + BALL_X, oy + BALL_Y, FILL_TRANS, BALL);
			int poisoned = orb == HITPOINTS && s > 0 ? EMPTY_TRANS_POISONED : 0;
			plot(layer, EMPTY, ox + BALL_X, oy + BALL_Y, poisoned, emptyRows(value[orb], max[orb]));
			plot(layer, ICON[orb][s], ox + BALL_X, oy + BALL_Y, 0, BALL);
		}
		for (int orb = 0; orb < COUNT; orb++) {
			if (arcPart[orb] > 0 && arcMask[orb] != null) {
				arc(layer, orb, arcMask[orb], arcColour[orb]);
			}
			if (markerAcross[orb] >= 0) {
				marker(layer, orb);
			}
		}
		return true;
	}

	/** A sprite at (x, y) in the layer, its first `rows` rows only (the empty ball's container). */
	private static void plot(int[] layer, int id, int x, int y, int trans, int rows) {
		int[] px = sprite[id];
		int w = spriteW[id];
		int h = Math.min(px.length / w, rows);
		for (int j = 0; j < h; j++) {
			int ly = y + j;
			if (ly < 0 || ly >= LAYER_H) {
				continue;
			}
			for (int i = 0; i < w; i++) {
				int lx = x + i;
				int c = px[j * w + i];
				if (c == 0 || lx < 0 || lx >= LAYER_W) {
					continue;
				}
				int a = c >>> 24;
				a = (a + (a >> 7)) * (256 - trans) >> 8;
				over(layer, ly * LAYER_W + lx, c & 0xFFFFFF, a);
			}
		}
	}

	/**
	 * The number the way Old School's text component lays out one line centred both ways
	 * (AbstractFont.drawLines): x = left + (width - stringWidth) / 2, baseline = top + (height -
	 * maxAscent - maxDescent) / 2 + maxAscent, each glyph at its bearings, its shadow first,
	 * a pixel down and right, in black.
	 */
	static void number(int[] layer, PixFont font, int ox, int oy, String text, int colour) {
		int width = 0;
		for (int i = 0; i < text.length(); i++) {
			width += advance(font, text.charAt(i));
		}
		int ascent = font.height;
		int top = Integer.MAX_VALUE;
		int bottom = Integer.MIN_VALUE;
		for (int c = 0; c < 256; c++) {
			if (font.charMaskHeight[c] != 0) {
				top = Math.min(top, font.charOffsetY[c]);
			}
			bottom = Math.max(bottom, font.charOffsetY[c] + font.charMaskHeight[c]);
		}
		int maxAscent = ascent - top;
		int maxDescent = bottom - ascent;
		int x = ox + TEXT_X + (TEXT_W - width) / 2;
		int baseline = oy + TEXT_Y + (TEXT_H - maxAscent - maxDescent) / 2 + maxAscent;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			int gx = x + font.charOffsetX[c];
			int gy = baseline - ascent + font.charOffsetY[c];
			glyph(layer, font, c, gx + 1, gy + 1, 0);
			glyph(layer, font, c, gx, gy, colour);
			x += advance(font, c);
		}
	}

	static int advance(PixFont font, char c) {
		return c >= '0' && c <= '9' ? DIGIT_ADVANCE[c - '0'] : font.charAdvance[c];
	}

	private static void glyph(int[] layer, PixFont font, char c, int x, int y, int colour) {
		byte[] mask = font.charMask[c];
		int w = font.charMaskWidth[c];
		int h = font.charMaskHeight[c];
		for (int j = 0; j < h; j++) {
			for (int i = 0; i < w; i++) {
				int lx = x + i;
				int ly = y + j;
				if (mask[j * w + i] != 0 && lx >= 0 && ly >= 0 && lx < LAYER_W && ly < LAYER_H) {
					layer[ly * LAYER_W + lx] = 0xFF000000 | colour;
				}
			}
		}
	}

	private static void arc(int[] layer, int orb, boolean[] mask, int colour) {
		int x0 = ORB_X[orb] - LAYER_X + BALL_X - ARC_PAD;
		int y0 = ORB_Y[orb] - LAYER_Y + BALL_Y - ARC_PAD;
		for (int j = 0; j < ARC_BOX; j++) {
			for (int i = 0; i < ARC_BOX; i++) {
				int lx = x0 + i;
				int ly = y0 + j;
				if (mask[j * ARC_BOX + i] && lx >= 0 && ly >= 0 && lx < LAYER_W && ly < LAYER_H) {
					layer[ly * LAYER_W + lx] = 0xFF000000 | colour;
				}
			}
		}
	}

	/**
	 * A colour laid over one pixel of the layer at `a` out of 256. Over an opaque pixel it is Old
	 * School's own blend (Rasterizer2D's (src * a + dst * (256 - a)) >> 8); over a clear one the
	 * pixel takes the colour and that much opacity, to be blended onto whatever the layer is laid on.
	 */
	private static void over(int[] layer, int i, int rgb, int a) {
		if (a <= 0) {
			return;
		}
		int d = layer[i];
		int da = d >>> 24;
		if (a >= 256 || da == 0) {
			layer[i] = (a >= 256 ? 255 : a * 255 >> 8) << 24 | rgb;
			return;
		}
		if (da == 255) {
			layer[i] = 0xFF000000 | mix(rgb, d, a);
			return;
		}
		// Clear-ish under clear-ish: straight alpha, the general case.
		int db = (da + (da >> 7)) * (256 - a) >> 8;
		int oa = a + db;
		int r = ((rgb >> 16 & 0xFF) * a + (d >> 16 & 0xFF) * db) / oa;
		int g = ((rgb >> 8 & 0xFF) * a + (d >> 8 & 0xFF) * db) / oa;
		int b = ((rgb & 0xFF) * a + (d & 0xFF) * db) / oa;
		layer[i] = Math.min(255, oa * 255 >> 8) << 24 | r << 16 | g << 8 | b;
	}

	/** src over dst at a out of 256, Old School's way. */
	public static int mix(int src, int dst, int a) {
		int na = 256 - a;
		return ((src & 0xFF00FF) * a + (dst & 0xFF00FF) * na & 0xFF00FF00) + ((src & 0xFF00) * a + (dst & 0xFF00) * na & 0xFF0000) >>> 8;
	}

	/**
	 * The layer onto an opaque picture - the Pix2D area that is bound - with (dx, dy) the area
	 * pixel the layer's top-left lands on. Kept inside the area's clip.
	 */
	public static void composite(int[] layer, int dx, int dy) {
		composite(layer, Pix2D.data, Pix2D.width2d, Pix2D.left, Pix2D.top, Pix2D.right, Pix2D.bottom, dx, dy, 1);
	}

	/**
	 * The layer onto any opaque buffer, every layer pixel `k` times wide and high (the HUD scale),
	 * inside the rectangle [left, right) x [top, bottom).
	 */
	public static void composite(int[] layer, int[] dst, int dw, int left, int top, int right, int bottom, int dx, int dy, int k) {
		if (k < 1) {
			k = 1;
		}
		for (int ly = 0; ly < LAYER_H; ly++) {
			for (int lx = 0; lx < LAYER_W; lx++) {
				int c = layer[ly * LAYER_W + lx];
				int a = c >>> 24;
				if (a == 0) {
					continue;
				}
				for (int sy = 0; sy < k; sy++) {
					int y = dy + ly * k + sy;
					if (y < top || y >= bottom) {
						continue;
					}
					for (int sx = 0; sx < k; sx++) {
						int x = dx + lx * k + sx;
						if (x < left || x >= right) {
							continue;
						}
						int at = y * dw + x;
						dst[at] = a == 255 ? c & 0xFFFFFF : mix(c & 0xFFFFFF, dst[at], a + (a >> 7));
					}
				}
			}
		}
	}

	/** A cheap fingerprint of the layer's rows from `fromRow` down: what the strip under the minimap shows. */
	public static int signature(int[] layer, int fromRow) {
		int h = 1;
		for (int i = Math.max(0, fromRow) * LAYER_W; i < layer.length; i++) {
			h = h * 31 + layer[i];
		}
		return h;
	}
}
