package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.SceneLoc;

/**
 * The drawing the four skilling plugins share: RuneLite's session box and its progress pie.
 *
 * THE BOX IS RUNELITE'S PANEL. A title centred across the top - "Woodcutting" in green, "NOT
 * woodcutting" in red - and rows with a label on the left and a number on the right, so the eye
 * can run down the column. The width, the brown translucent fill and the two-tone border are
 * RuneLite's own (ComponentConstants: 129 wide, rgba 70,61,50,156), so a player who knows the
 * box from there reads this one at a glance.
 *
 * THE PIE is what RuneLite puts on a depleted rock: a disc that fills clockwise from twelve
 * o'clock as the respawn comes due. OverlayGraphics draws rectangles and lines, not arcs, so it
 * is filled a pixel row at a time - a radius-8 pie is seventeen rows, which costs nothing.
 */
final class SkillingBox {

	static final int WIDTH = 129;

	static final int BACKGROUND = 0x463D32;
	static final int BACKGROUND_ALPHA = 156;
	static final int BORDER_OUTER = 0x383023;
	static final int BORDER_INNER = 0x5A5245;

	static final int GREEN = 0x00FF00;
	static final int RED = 0xFF0000;
	static final int WHITE = 0xFFFFFF;

	static final int PIE_FILL = 0xFFFF00;
	static final int PIE_BORDER = 0xFFA500;

	/** Where every skilling box starts before the player drags it (hold Alt): under the clue box. */
	static final int X = 6;
	static final int Y = 200;

	private static final int PADDING = 4;
	private static final int GAP = 8;

	private SkillingBox() {
	}

	/**
	 * Draws the box with its top-left at x,y, moved up if it would run off the bottom. Returns the
	 * height it used, or 0 when there was nothing to draw (no title and no rows).
	 */
	static int draw(OverlayGraphics g, int x, int y, String title, int titleColour, List<String[]> rows) {
		int count = rows == null ? 0 : rows.size();
		if (title == null && count == 0) {
			return 0;
		}
		int line = g.lineHeight() + 2;
		int width = WIDTH;
		if (title != null) {
			width = Math.max(width, g.textWidth(title) + PADDING * 2);
		}
		for (int i = 0; i < count; i++) {
			String[] row = rows.get(i);
			width = Math.max(width, g.textWidth(row[0]) + g.textWidth(row[1]) + GAP + PADDING * 2);
		}
		int height = PADDING * 2 + line * (count + (title == null ? 0 : 1));
		if (g.height() > 0 && y + height > g.height() - 2) {
			y = Math.max(2, g.height() - 2 - height);
		}

		g.fillAlpha(x, y, width, height, BACKGROUND, BACKGROUND_ALPHA);
		g.box(x, y, width, height, BORDER_OUTER);
		g.box(x + 1, y + 1, width - 2, height - 2, BORDER_INNER);

		int baseline = y + PADDING + g.lineHeight();
		if (title != null) {
			g.textCentred(x + width / 2, baseline, title, titleColour);
			baseline += line;
		}
		for (int i = 0; i < count; i++) {
			String[] row = rows.get(i);
			g.text(x + PADDING, baseline, row[0], WHITE);
			g.textRight(x + width - PADDING, baseline, row[1], WHITE);
			baseline += line;
		}
		return height;
	}

	/** The title: the skill's name while you are at it, "NOT ..." in red when you are not. */
	static String title(String skill, boolean skilling) {
		return skilling ? skill : "NOT " + skill.toLowerCase();
	}

	/**
	 * A pie centred on cx,cy, filled clockwise from twelve o'clock by progress (0 to 1), with a
	 * ring round it. The unfilled part is left clear, so the rock shows through it.
	 */
	static void pie(OverlayGraphics g, int cx, int cy, int radius, double progress, int fill, int border) {
		pie(g, cx, cy, radius, progress, fill, 160, border);
	}

	/**
	 * The same pie with the fill as see-through as asked: Hunter's trap timers fill at RuneLite's
	 * alpha (TrapOverlay: the colour's alpha / 2.5), not the respawn pie's.
	 */
	static void pie(OverlayGraphics g, int cx, int cy, int radius, double progress, int fill, int fillAlpha,
			int border) {
		if (radius < 2) {
			return;
		}
		double sweep = Math.max(0.0, Math.min(1.0, progress)) * Math.PI * 2.0;
		// r*r + r rather than r*r: the bare square leaves a lone pixel sticking out at twelve,
		// three, six and nine o'clock, which at this size reads as four nubs on the ring.
		int r2 = radius * radius + radius;
		int inner2 = (radius - 1) * (radius - 1) + (radius - 1);
		for (int dy = -radius; dy <= radius; dy++) {
			int runStart = Integer.MIN_VALUE;
			for (int dx = -radius; dx <= radius + 1; dx++) {
				int d2 = dx * dx + dy * dy;
				boolean in = dx <= radius && d2 <= inner2 && inside(dx, dy, sweep);
				if (in && runStart == Integer.MIN_VALUE) {
					runStart = dx;
				} else if (!in && runStart != Integer.MIN_VALUE) {
					g.fillAlpha(cx + runStart, cy + dy, dx - runStart, 1, fill, fillAlpha);
					runStart = Integer.MIN_VALUE;
				}
				if (dx <= radius && d2 <= r2 && d2 > inner2) {
					g.fill(cx + dx, cy + dy, 1, 1, border);
				}
			}
		}
	}

	/**
	 * Whether a point is inside the swept part. Angle measured clockwise from straight up; screen y
	 * grows downward, so "up" is -dy.
	 */
	static boolean inside(int dx, int dy, double sweep) {
		if (sweep >= Math.PI * 2.0) {
			return true;
		}
		if (sweep <= 0.0) {
			return false;
		}
		double angle = Math.atan2(dx, -dy);
		if (angle < 0.0) {
			angle += Math.PI * 2.0;
		}
		return angle <= sweep;
	}

	// ------------------------------------------------------------------ the scene, for the pies

	/** The pie's size on a one-tile rock. */
	static final int PIE_RADIUS = 8;

	/**
	 * What findLocs sees of a timer table's ids, in world coordinates. Called once a game tick:
	 * findLocs walks the whole scene, and the answer does not change between server cycles.
	 */
	static List<RespawnTimers.Seen> scan(PluginContext ctx, int[] ids) {
		List<SceneLoc> found = ctx.findLocs(ids);
		List<RespawnTimers.Seen> seen = new ArrayList<RespawnTimers.Seen>(found.size());
		for (int i = 0; i < found.size(); i++) {
			SceneLoc loc = found.get(i);
			seen.add(new RespawnTimers.Seen(loc.id, ctx.sceneToWorldX(loc.sceneTileX),
				ctx.sceneToWorldZ(loc.sceneTileZ), loc.level, loc.width, loc.length));
		}
		return seen;
	}

	/** Whether a world tile is on this floor of the loaded scene - see RespawnTimers.Scene. */
	static RespawnTimers.Scene scene(final PluginContext ctx) {
		return new RespawnTimers.Scene() {
			public boolean contains(int x, int z, int level) {
				return level == ctx.getPlane() && ctx.isInScene(ctx.worldToSceneX(x), ctx.worldToSceneZ(z));
			}
		};
	}

	/** A pie on every timer on this floor, centred on the loc however many tiles it covers. */
	static void drawTimers(PluginContext ctx, OverlayGraphics g, List<RespawnTimers.Timer> timers, long now) {
		int plane = ctx.getPlane();
		for (int i = 0; i < timers.size(); i++) {
			RespawnTimers.Timer t = timers.get(i);
			if (t.level != plane) {
				continue;
			}
			int sx = ctx.worldToSceneX(t.x);
			int sz = ctx.worldToSceneZ(t.z);
			if (!ctx.isInScene(sx, sz)) {
				continue;
			}
			// The middle of the footprint, in scene units: a 2x2 rock's pie sits between its four
			// tiles rather than on the south-west one.
			if (!ctx.project(sx * 128 + Math.max(1, t.width) * 64, sz * 128 + Math.max(1, t.length) * 64, 0)) {
				continue;
			}
			pie(g, ctx.getProjectedX(), ctx.getProjectedY(), PIE_RADIUS, t.progress(now), PIE_FILL, PIE_BORDER);
		}
	}

	/** Ticks or milliseconds as m:ss. */
	static String clock(long ms) {
		long seconds = Math.max(0L, (ms + 999L) / 1000L);
		long s = seconds % 60L;
		return (seconds / 60L) + ":" + (s < 10L ? "0" : "") + s;
	}
}
