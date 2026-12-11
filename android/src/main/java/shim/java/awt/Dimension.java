package shim.java.awt;

/** java.awt.Dimension. */
public class Dimension {

	public int width;
	public int height;

	public Dimension() {
	}

	public Dimension(int width, int height) {
		this.width = width;
		this.height = height;
	}

	public int getWidth() {
		return this.width;
	}

	public int getHeight() {
		return this.height;
	}
}
