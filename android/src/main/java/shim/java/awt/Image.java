package shim.java.awt;

import shim.impl.Pixels;
import shim.java.awt.image.ImageObserver;

/** java.awt.Image, as far as the client uses it: something with a size that a Graphics can draw. */
public abstract class Image {

	public static final int SCALE_DEFAULT = 1;
	public static final int SCALE_SMOOTH = 4;

	public abstract int getWidth(ImageObserver observer);

	public abstract int getHeight(ImageObserver observer);

	/** The shim's own access: the pixels to draw, or null while the image has none. */
	public abstract Pixels shimPixels();

	public void flush() {
	}
}
