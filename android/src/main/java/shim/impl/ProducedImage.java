package shim.impl;

import java.util.Hashtable;

import shim.java.awt.Image;
import shim.java.awt.image.ColorModel;
import shim.java.awt.image.ImageConsumer;
import shim.java.awt.image.ImageObserver;
import shim.java.awt.image.ImageProducer;

/**
 * Component.createImage(producer): what every PixMap draws through. PixMap pushes its whole int
 * array into the consumer each frame; the image keeps a reference to that array (the same one for
 * the PixMap's life) rather than copying it, so drawing it copies once, into the screen.
 */
public final class ProducedImage extends Image implements ImageConsumer {

	private final Pixels pixels = new Pixels();
	private int width;
	private int height;
	private boolean ready;

	public ProducedImage(ImageProducer producer) {
		producer.startProduction(this);
	}

	public synchronized int getWidth(ImageObserver observer) {
		return this.width;
	}

	public synchronized int getHeight(ImageObserver observer) {
		return this.height;
	}

	public synchronized Pixels shimPixels() {
		return this.ready ? this.pixels : null;
	}

	public synchronized void setDimensions(int width, int height) {
		this.width = width;
		this.height = height;
	}

	public void setProperties(Hashtable<?, ?> props) {
	}

	public void setColorModel(ColorModel model) {
	}

	public void setHints(int hintflags) {
	}

	public void setPixels(int x, int y, int w, int h, ColorModel model, byte[] pix, int off, int scansize) {
		// PixMap only ever sends ints.
	}

	public synchronized void setPixels(int x, int y, int w, int h, ColorModel model, int[] pix, int off, int scansize) {
		// Always the whole image from PixMap; a part would be a different producer, and there is none.
		this.pixels.set(pix, off - y * scansize - x, scansize, this.width, this.height, model != null && model.hasAlpha());
		this.ready = true;
	}

	public void imageComplete(int status) {
	}
}
