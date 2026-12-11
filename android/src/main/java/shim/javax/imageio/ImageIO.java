package shim.javax.imageio;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import shim.java.awt.image.BufferedImage;
import shim.java.awt.image.RenderedImage;

/** javax.imageio.ImageIO: images read and written by Android's own codecs. */
public final class ImageIO {

	private ImageIO() {
	}

	public static BufferedImage read(InputStream in) throws IOException {
		if (in == null) {
			throw new IllegalArgumentException("input == null!");
		}
		Bitmap b = BitmapFactory.decodeStream(in);
		if (b == null) {
			return null;
		}
		int w = b.getWidth();
		int h = b.getHeight();
		int[] px = new int[w * h];
		b.getPixels(px, 0, w, 0, 0, w, h);
		b.recycle();
		BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		image.setRGB(0, 0, w, h, px, 0, w);
		return image;
	}

	public static BufferedImage read(File f) throws IOException {
		try (InputStream in = new java.io.FileInputStream(f)) {
			return read(in);
		}
	}

	public static boolean write(RenderedImage im, String formatName, File output) throws IOException {
		try (OutputStream out = new FileOutputStream(output)) {
			return write(im, formatName, out);
		}
	}

	public static boolean write(RenderedImage im, String formatName, OutputStream output) throws IOException {
		if (!(im instanceof BufferedImage)) {
			return false;
		}
		Bitmap.CompressFormat format;
		String f = formatName.toLowerCase();
		if (f.equals("png")) {
			format = Bitmap.CompressFormat.PNG;
		} else if (f.equals("jpg") || f.equals("jpeg")) {
			format = Bitmap.CompressFormat.JPEG;
		} else {
			return false;
		}
		BufferedImage image = (BufferedImage) im;
		int w = image.getWidth();
		int h = image.getHeight();
		int[] px = image.getRGB(0, 0, w, h, null, 0, w);
		Bitmap b = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
		try {
			return b.compress(format, 95, output);
		} finally {
			b.recycle();
		}
	}
}
