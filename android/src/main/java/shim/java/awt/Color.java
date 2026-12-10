package shim.java.awt;

/** java.awt.Color: an ARGB value, with AWT's constants and HSB conversions. */
public class Color {

	public static final Color white = new Color(255, 255, 255);
	public static final Color WHITE = white;
	public static final Color lightGray = new Color(192, 192, 192);
	public static final Color LIGHT_GRAY = lightGray;
	public static final Color gray = new Color(128, 128, 128);
	public static final Color GRAY = gray;
	public static final Color darkGray = new Color(64, 64, 64);
	public static final Color DARK_GRAY = darkGray;
	public static final Color black = new Color(0, 0, 0);
	public static final Color BLACK = black;
	public static final Color red = new Color(255, 0, 0);
	public static final Color RED = red;
	public static final Color pink = new Color(255, 175, 175);
	public static final Color PINK = pink;
	public static final Color orange = new Color(255, 200, 0);
	public static final Color ORANGE = orange;
	public static final Color yellow = new Color(255, 255, 0);
	public static final Color YELLOW = yellow;
	public static final Color green = new Color(0, 255, 0);
	public static final Color GREEN = green;
	public static final Color magenta = new Color(255, 0, 255);
	public static final Color MAGENTA = magenta;
	public static final Color cyan = new Color(0, 255, 255);
	public static final Color CYAN = cyan;
	public static final Color blue = new Color(0, 0, 255);
	public static final Color BLUE = blue;

	private final int value;

	public Color(int rgb) {
		this.value = 0xff000000 | rgb;
	}

	public Color(int rgba, boolean hasAlpha) {
		this.value = hasAlpha ? rgba : 0xff000000 | rgba;
	}

	public Color(int r, int g, int b) {
		this(r, g, b, 255);
	}

	public Color(int r, int g, int b, int a) {
		this.value = (a & 0xff) << 24 | (r & 0xff) << 16 | (g & 0xff) << 8 | b & 0xff;
	}

	public Color(float r, float g, float b) {
		this((int) (r * 255 + 0.5), (int) (g * 255 + 0.5), (int) (b * 255 + 0.5));
	}

	public int getRGB() {
		return this.value;
	}

	public int getRed() {
		return this.value >> 16 & 0xff;
	}

	public int getGreen() {
		return this.value >> 8 & 0xff;
	}

	public int getBlue() {
		return this.value & 0xff;
	}

	public int getAlpha() {
		return this.value >>> 24;
	}

	public boolean equals(Object o) {
		return o instanceof Color && ((Color) o).value == this.value;
	}

	public int hashCode() {
		return this.value;
	}

	public static Color decode(String nm) {
		return new Color(Integer.decode(nm));
	}

	// The two conversions below are AWT's own algorithm, so a hue computed here matches the desktop's.

	public static int HSBtoRGB(float hue, float saturation, float brightness) {
		int r = 0;
		int g = 0;
		int b = 0;
		if (saturation == 0) {
			r = g = b = (int) (brightness * 255.0f + 0.5f);
		} else {
			float h = (hue - (float) Math.floor(hue)) * 6.0f;
			float f = h - (float) Math.floor(h);
			float p = brightness * (1.0f - saturation);
			float q = brightness * (1.0f - saturation * f);
			float t = brightness * (1.0f - (saturation * (1.0f - f)));
			switch ((int) h) {
			case 0:
				r = (int) (brightness * 255.0f + 0.5f);
				g = (int) (t * 255.0f + 0.5f);
				b = (int) (p * 255.0f + 0.5f);
				break;
			case 1:
				r = (int) (q * 255.0f + 0.5f);
				g = (int) (brightness * 255.0f + 0.5f);
				b = (int) (p * 255.0f + 0.5f);
				break;
			case 2:
				r = (int) (p * 255.0f + 0.5f);
				g = (int) (brightness * 255.0f + 0.5f);
				b = (int) (t * 255.0f + 0.5f);
				break;
			case 3:
				r = (int) (p * 255.0f + 0.5f);
				g = (int) (q * 255.0f + 0.5f);
				b = (int) (brightness * 255.0f + 0.5f);
				break;
			case 4:
				r = (int) (t * 255.0f + 0.5f);
				g = (int) (p * 255.0f + 0.5f);
				b = (int) (brightness * 255.0f + 0.5f);
				break;
			case 5:
				r = (int) (brightness * 255.0f + 0.5f);
				g = (int) (p * 255.0f + 0.5f);
				b = (int) (q * 255.0f + 0.5f);
				break;
			default:
				break;
			}
		}
		return 0xff000000 | (r << 16) | (g << 8) | b;
	}

	public static float[] RGBtoHSB(int r, int g, int b, float[] hsbvals) {
		float hue;
		float saturation;
		float brightness;
		if (hsbvals == null) {
			hsbvals = new float[3];
		}
		int cmax = Math.max(Math.max(r, g), b);
		int cmin = Math.min(Math.min(r, g), b);
		brightness = cmax / 255.0f;
		saturation = cmax != 0 ? (float) (cmax - cmin) / cmax : 0;
		if (saturation == 0) {
			hue = 0;
		} else {
			float redc = (float) (cmax - r) / (cmax - cmin);
			float greenc = (float) (cmax - g) / (cmax - cmin);
			float bluec = (float) (cmax - b) / (cmax - cmin);
			if (r == cmax) {
				hue = bluec - greenc;
			} else if (g == cmax) {
				hue = 2.0f + redc - bluec;
			} else {
				hue = 4.0f + greenc - redc;
			}
			hue = hue / 6.0f;
			if (hue < 0) {
				hue = hue + 1.0f;
			}
		}
		hsbvals[0] = hue;
		hsbvals[1] = saturation;
		hsbvals[2] = brightness;
		return hsbvals;
	}
}
