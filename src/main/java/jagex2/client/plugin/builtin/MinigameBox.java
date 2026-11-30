package jagex2.client.plugin.builtin;

import jagex2.client.plugin.OverlayGraphics;

/**
 * The box the Fight Cave, Castle Wars and Duel Arena plugins draw: OverlayGraphics.panel's look -
 * the same padding, the same see-through black and the same grey edge - with a colour per line,
 * because each of the three has one line that must stand out (a team, a changed stake, the
 * heading of the next wave) and panel() has one colour for all of them.
 */
final class MinigameBox {

	private MinigameBox() {
	}

	static final int PADDING = 4;

	/**
	 * Draws the box with its top-left corner at x, y and answers its size, {width, height}. A
	 * null colour array draws every line white. Nothing is drawn for no lines and no title.
	 */
	static int[] draw(OverlayGraphics g, int x, int y, String title, int titleColour, String[] lines,
			int[] colours) {
		int rows = lines == null ? 0 : lines.length;
		int[] size = size(g, title, lines);
		if (size[0] == 0) {
			return size;
		}
		int lineHeight = g.lineHeight() + 2;
		int width = size[0];
		int height = size[1];

		g.fillAlpha(x, y, width, height, 0x000000, 160);
		g.box(x, y, width, height, 0x5A5A5A);

		int baseline = y + PADDING + g.lineHeight();
		if (title != null) {
			g.textFlat(x + PADDING, baseline, title, titleColour);
			baseline += lineHeight;
		}
		for (int i = 0; i < rows; i++) {
			int colour = colours != null && i < colours.length ? colours[i] : 0xFFFFFF;
			g.text(x + PADDING, baseline, lines[i], colour);
			baseline += lineHeight;
		}
		return new int[] { width, height };
	}

	/** How big draw() would make the box, {width, height}, in the font set on g; 0, 0 for nothing. */
	static int[] size(OverlayGraphics g, String title, String[] lines) {
		int rows = lines == null ? 0 : lines.length;
		if (rows == 0 && title == null) {
			return new int[] { 0, 0 };
		}
		int width = title == null ? 0 : g.textWidth(title);
		for (int i = 0; i < rows; i++) {
			width = Math.max(width, g.textWidth(lines[i]));
		}
		int height = PADDING * 2 + (g.lineHeight() + 2) * (rows + (title == null ? 0 : 1));
		return new int[] { width + PADDING * 2, height };
	}
}
