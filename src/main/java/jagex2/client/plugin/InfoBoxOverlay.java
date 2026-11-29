package jagex2.client.plugin;

import java.util.List;

/**
 * The info box row: every running plugin's {@link InfoBox}es, drawn as one strip of squares.
 *
 * OWNED BY THE MANAGER, not by a plugin, because it is shared - Timers and Boss timers both put
 * boxes in it, and the row has to be one thing the player moves with Alt-drag rather than two
 * rows stacked on each other. Its saved position is under {@link #POSITION_KEY}.
 *
 * RuneLite's layout: squares of {@link #SIZE}, a gap of {@link #GAP}, a new row after
 * {@link #PER_ROW}, the countdown in the small font along the bottom of each, and a tooltip
 * when the cursor is on one. Its background is RuneLite's standard overlay brown at the same
 * alpha, so a box reads as a box over grass, water or a cave floor.
 *
 * WHERE IT STARTS. Top left is RuneLite's corner, but this client's top left already has the
 * Boosts panel at (6, 6) and the Cannon panel under it, and neither moves out of the way of
 * anything. So the row starts to the right of where Boosts draws, along the top edge, and a
 * player who wants it elsewhere drags it.
 */
final class InfoBoxOverlay extends Overlay {

	static final String POSITION_KEY = "infoboxes#0";

	static final int SIZE = 35;
	static final int GAP = 2;
	static final int PER_ROW = 4;

	static final int X = 130;
	static final int Y = 6;

	/** RuneLite's ComponentConstants.STANDARD_BACKGROUND_COLOR, (70, 61, 50) at alpha 156. */
	static final int BACKGROUND = 0x463D32;
	static final int BACKGROUND_ALPHA = 156;
	static final int BORDER = 0x0E0E0E;
	static final int BORDER_INNER = 0x5A5245;

	private final PluginManager manager;
	private final PluginContext ctx;

	InfoBoxOverlay(PluginManager manager, PluginContext ctx) {
		this.manager = manager;
		this.ctx = ctx;
	}

	public int priority() {
		return 100;
	}

	public void render(OverlayGraphics g) {
		if (this.ctx != null && !this.ctx.isLoggedIn()) {
			return;
		}
		List<InfoBox> boxes = this.manager.visibleInfoBoxes();
		if (boxes.isEmpty()) {
			return;
		}
		int mouseX = this.ctx == null ? -1 : this.ctx.getMouseX();
		int mouseY = this.ctx == null ? -1 : this.ctx.getMouseY();
		boolean menu = this.ctx != null && this.ctx.isMenuOpen();
		// The cursor in the row's own coordinates: everything below is drawn offset by wherever
		// the player dragged the row, and the cursor is not.
		int localX = mouseX - g.offsetX();
		int localY = mouseY - g.offsetY();
		InfoBox hovered = null;
		int hoverX = 0;
		int hoverY = 0;
		for (int i = 0; i < boxes.size(); i++) {
			InfoBox box = boxes.get(i);
			int x = cellX(i);
			int y = cellY(i);
			this.drawBox(g, box, x, y);
			if (mouseX >= 0 && !menu && localX >= x && localX < x + SIZE && localY >= y && localY < y + SIZE) {
				hovered = box;
				hoverX = localX;
				hoverY = localY;
			}
		}
		if (hovered != null) {
			tooltip(g, hovered.getTooltip(), hoverX, hoverY);
		}
	}

	/** Where box i of the row goes, left to right then down, PER_ROW to a row. */
	static int cellX(int index) {
		return X + (index % PER_ROW) * (SIZE + GAP);
	}

	static int cellY(int index) {
		return Y + (index / PER_ROW) * (SIZE + GAP);
	}

	private void drawBox(OverlayGraphics g, InfoBox box, int x, int y) {
		g.fillAlpha(x, y, SIZE, SIZE, BACKGROUND, BACKGROUND_ALPHA);
		g.box(x, y, SIZE, SIZE, BORDER);
		g.box(x + 1, y + 1, SIZE - 2, SIZE - 2, BORDER_INNER);
		Sprite icon = box.resolveIcon(this.ctx);
		g.setFont(OverlayGraphics.FONT_SMALL);
		if (icon != null) {
			g.sprite(x + (SIZE - icon.width()) / 2, y + (SIZE - icon.height()) / 2, icon);
		} else {
			// No picture: the label, cut to what fits, across the middle.
			String label = fit(g, box.getLabel(), SIZE - 4);
			g.textCentred(x + SIZE / 2, y + SIZE / 2 + 2, label, 0xFFFF00);
		}
		String text = box.getText();
		if (text.length() > 0) {
			g.textCentredOutlined(x + SIZE / 2, y + SIZE - 3, text, box.getTextColour());
		}
	}

	/** The words of a label that fit in a width, dropping letters off the end. */
	static String fit(OverlayGraphics g, String text, int width) {
		String out = text;
		while (out.length() > 1 && g.textWidth(out) > width) {
			out = out.substring(0, out.length() - 1);
		}
		return out;
	}

	/**
	 * RuneLite's tooltip: a small panel beside the cursor, kept on screen.
	 *
	 * Lines split on "|", the first in white and the rest in the light grey RuneLite uses for
	 * the detail line.
	 */
	static void tooltip(OverlayGraphics g, String text, int x, int y) {
		String[] lines = text.split("\\|");
		g.setFont(OverlayGraphics.FONT_SMALL);
		int width = 0;
		for (int i = 0; i < lines.length; i++) {
			width = Math.max(width, g.textWidth(lines[i]));
		}
		width += 8;
		int lineHeight = g.lineHeight() + 2;
		int height = lines.length * lineHeight + 6;
		int left = x + 12;
		int top = y + 4;
		int maxRight = g.width() - g.offsetX() - 2;
		int maxBottom = g.height() - g.offsetY() - 2;
		if (left + width > maxRight) {
			left = x - width - 4;
		}
		if (top + height > maxBottom) {
			top = maxBottom - height;
		}
		g.fillAlpha(left, top, width, height, BACKGROUND, 220);
		g.box(left, top, width, height, BORDER);
		int baseline = top + 3 + g.lineHeight();
		for (int i = 0; i < lines.length; i++) {
			g.text(left + 4, baseline, lines[i], i == 0 ? 0xFFFFFF : 0xC8C8C8);
			baseline += lineHeight;
		}
	}
}
