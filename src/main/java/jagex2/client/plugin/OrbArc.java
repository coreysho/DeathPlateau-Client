package jagex2.client.plugin;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.image.BufferedImage;

import jagex2.client.StatusOrbs;

/**
 * RuneLite's Regeneration Meter arc, rasterised the way RuneLite's own is: RegenMeterOverlay strokes
 * an Arc2D 26 across on the ball's box, from 90 degrees for -360 * percent, OPEN, with
 * BasicStroke(2, CAP_BUTT, JOIN_MITER) and STROKE_PURE, and no antialiasing. A hand-written ring
 * of the same radii is close but not the same - Java2D strokes a Bezier circle, and the pixels it
 * picks at the edges differ by up to a dozen round the circle - so the stroke is done by Java2D
 * here, on the plugin side (the browser build has no java.awt.geom and no plugins), and the client
 * is handed which pixels it covers (StatusOrbs.setArc).
 */
public final class OrbArc {

	private OrbArc() {
	}

	/** RegenMeterOverlay.DIAMETER: the circle the stroke is centred on, the ball's own size. */
	public static final int DIAMETER = 26;

	/**
	 * Which pixels of StatusOrbs' ARC_BOX the arc covers, `part` of the way round (0 to 1), row by
	 * row with the ball's box at (ARC_PAD, ARC_PAD); null for 0 or less.
	 */
	public static boolean[] mask(double part) {
		if (!(part > 0)) {
			return null;
		}
		int box = StatusOrbs.ARC_BOX;
		BufferedImage img = new BufferedImage(box, box, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		try {
			g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
			g.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
			g.setColor(Color.WHITE);
			g.draw(new Arc2D.Double(StatusOrbs.ARC_PAD, StatusOrbs.ARC_PAD, DIAMETER, DIAMETER, 90.d,
				-360.d * Math.min(1.0, part), Arc2D.OPEN));
		} finally {
			g.dispose();
		}
		int[] px = img.getRGB(0, 0, box, box, null, 0, box);
		boolean[] mask = new boolean[box * box];
		for (int i = 0; i < px.length; i++) {
			mask[i] = px[i] >>> 24 != 0;
		}
		return mask;
	}
}
