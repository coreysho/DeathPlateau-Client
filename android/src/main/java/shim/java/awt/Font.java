package shim.java.awt;

import android.graphics.Paint;
import android.graphics.Typeface;

/**
 * java.awt.Font. The game's own text is the cache's bitmap fonts and never comes here; this is
 * only for the few plain screens (loading, errors) the client draws with AWT text, which Android's
 * own fonts stand in for. "Monospaced" is a monospace face, anything else the sans-serif one.
 */
public class Font {

	public static final int PLAIN = 0;
	public static final int BOLD = 1;
	public static final int ITALIC = 2;

	public static final String DIALOG = "Dialog";
	public static final String SANS_SERIF = "SansSerif";
	public static final String SERIF = "Serif";
	public static final String MONOSPACED = "Monospaced";

	private final String name;
	private final int style;
	private final int size;

	public Font(String name, int style, int size) {
		this.name = name == null ? DIALOG : name;
		this.style = style;
		this.size = size;
	}

	public String getName() {
		return this.name;
	}

	public String getFamily() {
		return this.name;
	}

	public int getStyle() {
		return this.style;
	}

	public int getSize() {
		return this.size;
	}

	public boolean isBold() {
		return (this.style & BOLD) != 0;
	}

	public boolean isItalic() {
		return (this.style & ITALIC) != 0;
	}

	public Font deriveFont(int style) {
		return new Font(this.name, style, this.size);
	}

	public Font deriveFont(float size) {
		return new Font(this.name, this.style, Math.round(size));
	}

	public Font deriveFont(int style, float size) {
		return new Font(this.name, style, Math.round(size));
	}

	/** The shim's own: an Android paint set up to draw this font. */
	public Paint shimPaint() {
		Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
		Typeface base = this.name.equalsIgnoreCase(MONOSPACED) || this.name.equalsIgnoreCase("Courier") ? Typeface.MONOSPACE
			: this.name.equalsIgnoreCase(SERIF) || this.name.toLowerCase().contains("times") ? Typeface.SERIF : Typeface.SANS_SERIF;
		int s = (this.isBold() ? Typeface.BOLD : 0) | (this.isItalic() ? Typeface.ITALIC : 0);
		p.setTypeface(Typeface.create(base, s));
		p.setTextSize(this.size);
		return p;
	}
}
