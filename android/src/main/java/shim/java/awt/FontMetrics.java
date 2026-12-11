package shim.java.awt;

import android.graphics.Paint;

/** java.awt.FontMetrics, measured with Android's paint for the same font. */
public class FontMetrics {

	protected final Font font;
	private final Paint paint;

	public FontMetrics(Font font) {
		this.font = font == null ? new Font(Font.DIALOG, Font.PLAIN, 12) : font;
		this.paint = this.font.shimPaint();
	}

	public Font getFont() {
		return this.font;
	}

	public int stringWidth(String s) {
		return s == null ? 0 : Math.round(this.paint.measureText(s));
	}

	public int charWidth(char c) {
		return Math.round(this.paint.measureText(String.valueOf(c)));
	}

	public int getAscent() {
		return Math.round(-this.paint.getFontMetrics().ascent);
	}

	public int getDescent() {
		return Math.round(this.paint.getFontMetrics().descent);
	}

	public int getLeading() {
		return Math.round(this.paint.getFontMetrics().leading);
	}

	public int getHeight() {
		Paint.FontMetrics m = this.paint.getFontMetrics();
		return Math.round(m.descent - m.ascent + m.leading);
	}
}
