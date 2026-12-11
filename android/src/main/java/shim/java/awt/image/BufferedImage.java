package shim.java.awt.image;

import shim.impl.Pixels;
import shim.impl.Raster;
import shim.impl.RasterGraphics;
import shim.java.awt.Graphics;
import shim.java.awt.Graphics2D;
import shim.java.awt.Image;

/**
 * java.awt.image.BufferedImage: an int array of 0xAARRGGBB, which is all the client ever makes
 * (TYPE_INT_RGB and TYPE_INT_ARGB). Graphics on it draw straight into that array.
 */
public class BufferedImage extends Image implements RenderedImage, Raster {

	public static final int TYPE_CUSTOM = 0;
	public static final int TYPE_INT_RGB = 1;
	public static final int TYPE_INT_ARGB = 2;
	public static final int TYPE_INT_ARGB_PRE = 3;
	public static final int TYPE_INT_BGR = 4;
	public static final int TYPE_3BYTE_BGR = 5;
	public static final int TYPE_4BYTE_ABGR = 6;

	private final int width;
	private final int height;
	private final int type;
	private final int[] data;
	private final Pixels pixels = new Pixels();

	public BufferedImage(int width, int height, int type) {
		if (width <= 0 || height <= 0) {
			throw new IllegalArgumentException("Width (" + width + ") and height (" + height + ") cannot be <= 0");
		}
		this.width = width;
		this.height = height;
		this.type = type;
		this.data = new int[width * height];
		if (!this.alpha()) {
			java.util.Arrays.fill(this.data, 0xff000000);
		}
	}

	public int getType() {
		return this.type;
	}

	public int getWidth() {
		return this.width;
	}

	public int getHeight() {
		return this.height;
	}

	public int getWidth(ImageObserver observer) {
		return this.width;
	}

	public int getHeight(ImageObserver observer) {
		return this.height;
	}

	public synchronized int getRGB(int x, int y) {
		int c = this.data[y * this.width + x];
		return this.alpha() ? c : 0xff000000 | c;
	}

	public synchronized void setRGB(int x, int y, int rgb) {
		this.data[y * this.width + x] = this.alpha() ? rgb : 0xff000000 | rgb;
	}

	public synchronized int[] getRGB(int x, int y, int w, int h, int[] out, int offset, int scansize) {
		if (out == null) {
			out = new int[offset + h * scansize];
		}
		boolean a = this.alpha();
		for (int row = 0; row < h; row++) {
			int s = (y + row) * this.width + x;
			int d = offset + row * scansize;
			for (int col = 0; col < w; col++) {
				int c = this.data[s + col];
				out[d + col] = a ? c : 0xff000000 | c;
			}
		}
		return out;
	}

	public synchronized void setRGB(int x, int y, int w, int h, int[] in, int offset, int scansize) {
		boolean a = this.alpha();
		for (int row = 0; row < h; row++) {
			int d = (y + row) * this.width + x;
			int s = offset + row * scansize;
			for (int col = 0; col < w; col++) {
				int c = in[s + col];
				this.data[d + col] = a ? c : 0xff000000 | c;
			}
		}
	}

	public Graphics getGraphics() {
		return this.createGraphics();
	}

	public Graphics2D createGraphics() {
		return new RasterGraphics(this);
	}

	public Pixels shimPixels() {
		return this.pixels.set(this.data, 0, this.width, this.width, this.height, this.alpha());
	}

	// Raster

	public int[] pixels() {
		return this.data;
	}

	public int width() {
		return this.width;
	}

	public int height() {
		return this.height;
	}

	public boolean alpha() {
		return this.type == TYPE_INT_ARGB || this.type == TYPE_INT_ARGB_PRE || this.type == TYPE_4BYTE_ABGR;
	}

	public Object lock() {
		return this;
	}

	public void changed() {
	}
}
