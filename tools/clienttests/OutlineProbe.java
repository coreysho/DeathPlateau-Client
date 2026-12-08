/*
 * The package-private half of PluginsCTest: ModelOutline and OverlayGraphics' constructor live in
 * jagex2.client.plugin, and the plugins' own sums in jagex2.client.plugin.builtin, so this class
 * sits in the first and hands PluginsCTest what it measured.
 */
package jagex2.client.plugin;

import jagex2.dash3d.Model;
import jagex2.graphics.Pix2D;

public final class OutlineProbe {

	private OutlineProbe() {
	}

	/** A graphics bound to a fresh w x h raster of `background`, offset 0. */
	public static OverlayGraphics graphics(int[] pixels, int w, int h) {
		Pix2D.bind(w, h, pixels);
		OverlayGraphics g = new OverlayGraphics(null, null, null);
		g.reset(w, h, null, null, 0, 0);
		return g;
	}

	/**
	 * Triangles filled and outlined: {x0, y0, x1, y1, x2, y2} each. Returns the raster; [w*h] is
	 * 1 when draw() said it drew.
	 */
	public static int[] triangles(int w, int h, int[][] tris, int colour, int alpha, int width, int feather) {
		int[] pixels = new int[w * h + 1];
		int[] raster = new int[w * h];
		OverlayGraphics g = graphics(raster, w, h);
		ModelOutline o = new ModelOutline();
		o.begin(w, h);
		for (int[] t : tris) {
			o.fillTriangle(t[0], t[1], t[2], t[3], t[4], t[5]);
		}
		boolean drew = o.draw(g, colour, alpha, width, feather);
		System.arraycopy(raster, 0, pixels, 0, raster.length);
		pixels[w * h] = drew ? 1 : 0;
		return pixels;
	}

	/** Whether the mask is empty again after an outline was drawn: nothing carries to the next. */
	public static boolean clearedAfterDraw(int w, int h) {
		ModelOutline o = new ModelOutline();
		o.begin(w, h);
		o.fillTriangle(10, 10, 40, 10, 10, 40);
		o.draw(graphics(new int[w * h], w, h), 0xFF0000, 255, 3, 0);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				if (o.filled(x, y)) {
					return false;
				}
			}
		}
		// And a fill given up before draw() is cleared by the next begin().
		o.fillTriangle(10, 10, 40, 10, 10, 40);
		o.begin(w, h);
		return !o.filled(15, 15) && o.isEmpty();
	}

	/**
	 * A flat square model, `half` either side of the centre, `depth` in front of the camera, with
	 * the camera looking straight ahead; its two faces, the second hidden (field1206 -1) when asked.
	 * Returns the mask's filled pixels as a w x h array of 0/1.
	 */
	public static int[] squareModel(int w, int h, int half, int depth, boolean hideSecond, int zoom) {
		Model m = new Model(0);
		m.field1195 = 4;
		m.field1196 = new int[] { -half, half, half, -half };
		m.field1197 = new int[] { -half, -half, half, half };
		m.field1198 = new int[] { 0, 0, 0, 0 };
		m.field1199 = 2;
		m.field1200 = new int[] { 0, 0 };
		m.field1201 = new int[] { 1, 2 };
		m.field1202 = new int[] { 2, 3 };
		m.field1206 = hideSecond ? new int[] { 0, -1 } : null;
		ModelOutline o = new ModelOutline();
		o.begin(w, h);
		o.addModel(m, 0, 0, 0, depth, 0, 65536, 0, 65536, zoom, w / 2, h / 2);
		int[] out = new int[w * h];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				out[y * w + x] = o.filled(x, y) ? 1 : 0;
			}
		}
		return out;
	}

	/** OverlayGraphics.sprite with an alpha, of a w x h sprite of one colour, onto a raster. */
	public static int[] spriteAlpha(int colour, int under, int alpha) {
		int[] raster = new int[32 * 32];
		java.util.Arrays.fill(raster, under);
		OverlayGraphics g = graphics(raster, 32, 32);
		jagex2.graphics.Pix32 pix = new jagex2.graphics.Pix32(8, 8);
		java.util.Arrays.fill(pix.pixels, colour);
		g.sprite(4, 4, new Sprite(pix), alpha);
		return raster;
	}
}
