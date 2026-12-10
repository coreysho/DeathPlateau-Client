package shim.java.awt.image;

/** java.awt.image.ColorModel. Only the 0xRRGGBB one (DirectColorModel) is ever used. */
public abstract class ColorModel {

	protected final int bits;

	protected ColorModel(int bits) {
		this.bits = bits;
	}

	public int getPixelSize() {
		return this.bits;
	}

	public abstract int getRGB(int pixel);

	public boolean hasAlpha() {
		return false;
	}
}
