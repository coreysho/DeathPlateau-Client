package shim.java.awt.image;

/** java.awt.image.RenderedImage: what ImageIO.write takes. BufferedImage is the only one. */
public interface RenderedImage {

	int getWidth();

	int getHeight();
}
