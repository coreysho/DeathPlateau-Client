package shim.java.awt.geom;

import shim.java.awt.Shape;

/**
 * java.awt.geom.Arc2D: the arc the orb plugins draw. Angles are in degrees, counter-clockwise from
 * three o'clock, as in AWT; RasterGraphics turns them round for Android's canvas, which measures
 * clockwise.
 */
public abstract class Arc2D implements Shape {

	public static final int OPEN = 0;
	public static final int CHORD = 1;
	public static final int PIE = 2;

	public abstract double getX();

	public abstract double getY();

	public abstract double getWidth();

	public abstract double getHeight();

	public abstract double getAngleStart();

	public abstract double getAngleExtent();

	public abstract int getArcType();

	public static class Double extends Arc2D {

		public double x;
		public double y;
		public double width;
		public double height;
		public double start;
		public double extent;
		private final int type;

		public Double(double x, double y, double w, double h, double start, double extent, int type) {
			this.x = x;
			this.y = y;
			this.width = w;
			this.height = h;
			this.start = start;
			this.extent = extent;
			this.type = type;
		}

		public double getX() {
			return this.x;
		}

		public double getY() {
			return this.y;
		}

		public double getWidth() {
			return this.width;
		}

		public double getHeight() {
			return this.height;
		}

		public double getAngleStart() {
			return this.start;
		}

		public double getAngleExtent() {
			return this.extent;
		}

		public int getArcType() {
			return this.type;
		}
	}
}
