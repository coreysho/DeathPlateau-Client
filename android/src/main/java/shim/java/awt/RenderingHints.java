package shim.java.awt;

/**
 * java.awt.RenderingHints: the keys and values the client sets. RasterGraphics reads two of them:
 * interpolation (nearest or bilinear when an image is drawn at another size) and antialiasing (for
 * the shapes it hands to Android's own canvas).
 */
public class RenderingHints {

	public static class Key {

		private final String name;

		protected Key(String name) {
			this.name = name;
		}

		public String toString() {
			return this.name;
		}
	}

	public static final Key KEY_ANTIALIASING = new Key("antialiasing");
	public static final Key KEY_INTERPOLATION = new Key("interpolation");
	public static final Key KEY_STROKE_CONTROL = new Key("stroke control");
	public static final Key KEY_RENDERING = new Key("rendering");
	public static final Key KEY_TEXT_ANTIALIASING = new Key("text antialiasing");

	public static final Object VALUE_ANTIALIAS_ON = "antialias on";
	public static final Object VALUE_ANTIALIAS_OFF = "antialias off";
	public static final Object VALUE_ANTIALIAS_DEFAULT = "antialias default";
	public static final Object VALUE_INTERPOLATION_NEAREST_NEIGHBOR = "nearest neighbor";
	public static final Object VALUE_INTERPOLATION_BILINEAR = "bilinear";
	public static final Object VALUE_INTERPOLATION_BICUBIC = "bicubic";
	public static final Object VALUE_STROKE_PURE = "stroke pure";
	public static final Object VALUE_STROKE_NORMALIZE = "stroke normalize";
	public static final Object VALUE_STROKE_DEFAULT = "stroke default";
	public static final Object VALUE_RENDER_QUALITY = "render quality";
	public static final Object VALUE_RENDER_SPEED = "render speed";
	public static final Object VALUE_TEXT_ANTIALIAS_ON = "text antialias on";
	public static final Object VALUE_TEXT_ANTIALIAS_OFF = "text antialias off";
}
