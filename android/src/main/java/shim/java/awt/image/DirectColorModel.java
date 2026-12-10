package shim.java.awt.image;

/** java.awt.image.DirectColorModel: PixMap's 0xRRGGBB, no alpha. */
public class DirectColorModel extends ColorModel {

	private final int red;
	private final int green;
	private final int blue;
	private final int alpha;

	public DirectColorModel(int bits, int rmask, int gmask, int bmask) {
		this(bits, rmask, gmask, bmask, 0);
	}

	public DirectColorModel(int bits, int rmask, int gmask, int bmask, int amask) {
		super(bits);
		this.red = rmask;
		this.green = gmask;
		this.blue = bmask;
		this.alpha = amask;
	}

	public int getRedMask() {
		return this.red;
	}

	public int getGreenMask() {
		return this.green;
	}

	public int getBlueMask() {
		return this.blue;
	}

	public int getAlphaMask() {
		return this.alpha;
	}

	public boolean hasAlpha() {
		return this.alpha != 0;
	}

	public int getRGB(int pixel) {
		return this.alpha == 0 ? 0xff000000 | pixel : pixel;
	}
}
