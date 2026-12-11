package shim.impl;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import shim.java.awt.Image;
import shim.java.awt.image.ImageObserver;

/** Toolkit.createImage(bytes): a JPEG, PNG or GIF decoded by Android into 0xAARRGGBB. */
public final class DecodedImage extends Image {

	private final Pixels pixels;

	public DecodedImage(byte[] data, int offset, int length) {
		Bitmap b = data == null ? null : BitmapFactory.decodeByteArray(data, offset, length);
		if (b == null) {
			this.pixels = null;
			return;
		}
		int w = b.getWidth();
		int h = b.getHeight();
		int[] px = new int[w * h];
		b.getPixels(px, 0, w, 0, 0, w, h);
		b.recycle();
		this.pixels = new Pixels().set(px, 0, w, w, h, true);
	}

	public int getWidth(ImageObserver observer) {
		return this.pixels == null ? -1 : this.pixels.width;
	}

	public int getHeight(ImageObserver observer) {
		return this.pixels == null ? -1 : this.pixels.height;
	}

	public Pixels shimPixels() {
		return this.pixels;
	}
}
