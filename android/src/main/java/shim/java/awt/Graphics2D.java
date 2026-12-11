package shim.java.awt;

/** java.awt.Graphics2D: the scaling, hints, strokes and shapes the client uses. */
public abstract class Graphics2D extends Graphics {

	public abstract void scale(double sx, double sy);

	public abstract void setRenderingHint(RenderingHints.Key key, Object value);

	public abstract Object getRenderingHint(RenderingHints.Key key);

	public abstract void setStroke(Stroke s);

	public abstract Stroke getStroke();

	public abstract void draw(Shape s);

	public abstract void fill(Shape s);
}
