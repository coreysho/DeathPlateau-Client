package jagex2.client.plugin.builtin;

import java.util.List;

import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.PluginConfig;

/**
 * What the Markers round's plugins share: an outline and a fill for any convex shape on screen,
 * a dot on the minimap, a colour a player can type by name, and writing a setting back.
 *
 * Tile indicators already draws a TILE - four corners - and Ground markers and Npc indicators use
 * that. What is new here is a shape with any number of corners, because a loc's outline is the
 * hull of its model and has as many as the model needs. Built on the same one-pixel line and the
 * same scanline idea, so the two cannot drift apart in how thick a border is or where a fill stops.
 */
final class MarkerShapes {

	private MarkerShapes() {
	}

	/**
	 * A closed polygon's outline, {x0, y0, x1, y1, ...}, drawn `width` rings thick.
	 *
	 * RINGS PULLED TOWARD THE MIDDLE, as Tile indicators draws a thick tile and for its reason: an
	 * outward ring would leave the thing it marks, and a three-pixel border on a loc a few pixels
	 * across would otherwise cross itself.
	 */
	static void outline(OverlayGraphics g, int[] points, int colour, int width) {
		int n = points == null ? 0 : points.length / 2;
		if (n == 0) {
			return;
		}
		long sumX = 0;
		long sumY = 0;
		for (int i = 0; i < n; i++) {
			sumX += points[i * 2];
			sumY += points[i * 2 + 1];
		}
		int midX = (int) (sumX / n);
		int midY = (int) (sumY / n);
		for (int ring = 0; ring < (width < 1 ? 1 : width); ring++) {
			for (int i = 0; i < n; i++) {
				int next = (i + 1) % n;
				TileIndicatorsPlugin.line(g,
					TileIndicatorsPlugin.toward(points[i * 2], midX, ring),
					TileIndicatorsPlugin.toward(points[i * 2 + 1], midY, ring),
					TileIndicatorsPlugin.toward(points[next * 2], midX, ring),
					TileIndicatorsPlugin.toward(points[next * 2 + 1], midY, ring), colour);
			}
		}
	}

	/**
	 * A convex polygon, filled see-through. One span per screen row between its leftmost and
	 * rightmost edge crossing - which is exact for a convex shape, and a hull is convex by
	 * construction. Nothing for an alpha of 0, and nothing for a shape taller than any viewport,
	 * which only an absurd projection produces.
	 */
	static void fill(OverlayGraphics g, int[] points, int colour, int alpha) {
		int n = points == null ? 0 : points.length / 2;
		if (n < 3 || alpha <= 0) {
			return;
		}
		int top = Integer.MAX_VALUE;
		int bottom = Integer.MIN_VALUE;
		for (int i = 0; i < n; i++) {
			top = Math.min(top, points[i * 2 + 1]);
			bottom = Math.max(bottom, points[i * 2 + 1]);
		}
		if (bottom - top + 1 > TileIndicatorsPlugin.MAX_STEPS) {
			return;
		}
		for (int y = top; y <= bottom; y++) {
			int left = Integer.MAX_VALUE;
			int right = Integer.MIN_VALUE;
			for (int i = 0; i < n; i++) {
				int next = (i + 1) % n;
				int x0 = points[i * 2];
				int y0 = points[i * 2 + 1];
				int x1 = points[next * 2];
				int y1 = points[next * 2 + 1];
				if (y0 == y1) {
					if (y0 == y) {
						left = Math.min(left, Math.min(x0, x1));
						right = Math.max(right, Math.max(x0, x1));
					}
					continue;
				}
				if (y < Math.min(y0, y1) || y > Math.max(y0, y1)) {
					continue;
				}
				int at = x0 + (y - y0) * (x1 - x0) / (y1 - y0);
				left = Math.min(left, at);
				right = Math.max(right, at);
			}
			if (left <= right) {
				g.fillAlpha(left, y, right - left + 1, 1, colour, alpha);
			}
		}
	}

	/**
	 * A dot on the minimap at (x, y), the size of the game's own: a three-pixel square of colour
	 * with a black rim on its four sides, so it reads as round at that size and stands out on grass
	 * and water alike.
	 */
	static void minimapDot(OverlayGraphics g, int x, int y, int colour) {
		g.fill(x - 2, y - 1, 5, 3, 0x000000);
		g.fill(x - 1, y - 2, 3, 5, 0x000000);
		g.fill(x - 1, y - 1, 3, 3, colour);
	}

	/** The colours a player can type by name in a colour box, as well as six hex digits. */
	private static final String[] NAMES = { "red", "green", "blue", "yellow", "cyan", "magenta", "pink",
		"orange", "white", "black", "purple", "grey", "gray" };

	private static final int[] VALUES = { 0xFF0000, 0x00FF00, 0x0000FF, 0xFFFF00, 0x00FFFF, 0xFF00FF,
		0xFF69B4, 0xFF8000, 0xFFFFFF, 0x000000, 0x9900FF, 0x808080, 0x808080 };

	/**
	 * A colour typed into the game's input box, or -1 when it is not one: a name from the list
	 * above, or six hex digits with or without a #.
	 *
	 * NOT PluginConfig.parseColour, which falls back to yellow for anything it cannot read - right
	 * for a setting that must always have a colour, wrong for a box where "rde" should be refused
	 * rather than quietly turn the tile yellow.
	 */
	static int typedColour(String text) {
		if (text == null) {
			return -1;
		}
		String t = text.trim().toLowerCase();
		for (int i = 0; i < NAMES.length; i++) {
			if (NAMES[i].equals(t)) {
				return VALUES[i];
			}
		}
		if (t.startsWith("#")) {
			t = t.substring(1);
		}
		if (t.length() != 6) {
			return -1;
		}
		for (int i = 0; i < 6; i++) {
			if (Character.digit(t.charAt(i), 16) < 0) {
				return -1;
			}
		}
		return Integer.parseInt(t, 16);
	}

	/**
	 * Writes one of a plugin's own settings and saves it, so what a menu row changed survives a
	 * restart. Through PluginConfig, the way Npc indicators' Tag row does, because the setting IS
	 * the store - and that also makes the saved text a thing a player can copy out of the settings
	 * page and paste into someone else's, which is RuneLite's import and export.
	 */
	static void save(PluginConfig config, String key, String value) {
		if (config == null) {
			return;
		}
		List<PluginConfig.Item> items = config.getItems();
		for (int i = 0; i < items.size(); i++) {
			if (key.equals(items.get(i).key)) {
				config.set(items.get(i), value);
				return;
			}
		}
	}

	/**
	 * A label or name as it may be saved: the separators the saved text uses taken out, and kept to
	 * what the game's input box could have typed anyway.
	 */
	static String clean(String text) {
		if (text == null) {
			return "";
		}
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < text.length() && out.length() < 40; i++) {
			char c = text.charAt(i);
			out.append(c == ';' || c < 32 || c > 126 ? ' ' : c);
		}
		return out.toString().trim();
	}

	/** Fill opacity a player typed, kept between see-through and solid. */
	static int alphaFor(int alpha) {
		return alpha < 0 ? 0 : alpha > 255 ? 255 : alpha;
	}

	/** A border width a player typed, kept between one pixel and five. */
	static int borderFor(int width) {
		return TileIndicatorsPlugin.borderFor(width);
	}

	/** PluginConfig.parseColour, for a colour setting that always has one. */
	static int colour(String hex) {
		return PluginConfig.parseColour(hex);
	}
}
