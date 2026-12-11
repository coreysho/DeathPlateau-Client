package shim.java.awt.image;

import shim.impl.Pixels;
import shim.java.awt.Image;

/** java.awt.image.PixelGrabber: an image's pixels copied out as 0xAARRGGBB. */
public class PixelGrabber {

	private final Image image;
	private final int x;
	private final int y;
	private final int w;
	private final int h;
	private final int[] pix;
	private final int off;
	private final int scan;

	public PixelGrabber(Image img, int x, int y, int w, int h, int[] pix, int off, int scansize) {
		this.image = img;
		this.x = x;
		this.y = y;
		this.w = w;
		this.h = h;
		this.pix = pix;
		this.off = off;
		this.scan = scansize;
	}

	public boolean grabPixels() throws InterruptedException {
		Pixels p = this.image == null ? null : this.image.shimPixels();
		if (p == null) {
			return false;
		}
		for (int row = 0; row < this.h; row++) {
			int sy = this.y + row;
			if (sy < 0 || sy >= p.height) {
				continue;
			}
			for (int col = 0; col < this.w; col++) {
				int sx = this.x + col;
				if (sx < 0 || sx >= p.width) {
					continue;
				}
				int c = p.data[p.offset + sy * p.scan + sx];
				this.pix[this.off + row * this.scan + col] = p.alpha ? c : 0xff000000 | c;
			}
		}
		return true;
	}

	public boolean grabPixels(long ms) throws InterruptedException {
		return this.grabPixels();
	}
}
