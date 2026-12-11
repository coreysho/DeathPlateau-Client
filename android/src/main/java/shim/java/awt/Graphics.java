package shim.java.awt;

import shim.java.awt.image.ImageObserver;

/**
 * java.awt.Graphics: the calls the client makes. The one implementation is shim.impl.RasterGraphics,
 * which draws into an int array (the screen's, or a BufferedImage's).
 */
public abstract class Graphics {

	public abstract Graphics create();

	public Graphics create(int x, int y, int width, int height) {
		Graphics g = this.create();
		g.translate(x, y);
		g.clipRect(0, 0, width, height);
		return g;
	}

	public abstract void dispose();

	public abstract void translate(int x, int y);

	public abstract void clipRect(int x, int y, int width, int height);

	public abstract void setClip(int x, int y, int width, int height);

	public abstract Color getColor();

	public abstract void setColor(Color c);

	public abstract Font getFont();

	public abstract void setFont(Font font);

	public FontMetrics getFontMetrics() {
		return new FontMetrics(this.getFont());
	}

	public FontMetrics getFontMetrics(Font f) {
		return new FontMetrics(f);
	}

	public abstract void fillRect(int x, int y, int width, int height);

	public abstract void drawRect(int x, int y, int width, int height);

	public abstract void clearRect(int x, int y, int width, int height);

	public abstract void drawLine(int x1, int y1, int x2, int y2);

	public abstract void drawString(String str, int x, int y);

	public abstract boolean drawImage(Image img, int x, int y, ImageObserver observer);

	public abstract boolean drawImage(Image img, int x, int y, int width, int height, ImageObserver observer);

	public abstract boolean drawImage(Image img, int dx1, int dy1, int dx2, int dy2, int sx1, int sy1, int sx2, int sy2, ImageObserver observer);
}
