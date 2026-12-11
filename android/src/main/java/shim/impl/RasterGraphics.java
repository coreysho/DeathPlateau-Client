package shim.impl;

import java.util.HashMap;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import shim.java.awt.BasicStroke;
import shim.java.awt.Color;
import shim.java.awt.Font;
import shim.java.awt.Graphics;
import shim.java.awt.Graphics2D;
import shim.java.awt.Image;
import shim.java.awt.RenderingHints;
import shim.java.awt.Shape;
import shim.java.awt.Stroke;
import shim.java.awt.geom.Arc2D;
import shim.java.awt.image.ImageObserver;

/**
 * THE ONE GRAPHICS: AWT drawing calls, done on an int array.
 *
 * Nearly everything the client draws through AWT is a finished picture - the game's own software
 * renderer has already made every pixel of it in a PixMap - so the work here is mostly copying
 * rows: {@link #drawImage(Image, int, int, ImageObserver)} at the same size is an arraycopy per row.
 * Pictures drawn at another size (the stretched game scales) are resampled here, nearest or
 * bilinear as the client's interpolation hint asks. Text and the orb arcs, the only vector drawing
 * the client does, go through Android's own Canvas on a copy of the area they touch.
 *
 * The transform is AWT's, restricted to what the client uses: translate and scale, no rotation.
 * A device pixel is (m00 * x + m02, m11 * y + m12).
 */
public final class RasterGraphics extends Graphics2D {

	private final Raster target;

	private double m00 = 1;
	private double m11 = 1;
	private double m02;
	private double m12;

	/** The clip, in device pixels; none when clipped is false. */
	private boolean clipped;
	private int clipX0;
	private int clipY0;
	private int clipX1;
	private int clipY1;

	private Color color = Color.black;
	private Font font = new Font(Font.DIALOG, Font.PLAIN, 12);
	private Stroke stroke = new BasicStroke();
	private final HashMap<RenderingHints.Key, Object> hints;

	public RasterGraphics(Raster target) {
		this.target = target;
		this.hints = new HashMap<>();
	}

	private RasterGraphics(RasterGraphics from) {
		this.target = from.target;
		this.m00 = from.m00;
		this.m11 = from.m11;
		this.m02 = from.m02;
		this.m12 = from.m12;
		this.clipped = from.clipped;
		this.clipX0 = from.clipX0;
		this.clipY0 = from.clipY0;
		this.clipX1 = from.clipX1;
		this.clipY1 = from.clipY1;
		this.color = from.color;
		this.font = from.font;
		this.stroke = from.stroke;
		this.hints = new HashMap<>(from.hints);
	}

	// ------------------------------------------------------------------ state

	public Graphics create() {
		return new RasterGraphics(this);
	}

	public void dispose() {
	}

	public void translate(int x, int y) {
		this.m02 += this.m00 * x;
		this.m12 += this.m11 * y;
	}

	public void scale(double sx, double sy) {
		this.m00 *= sx;
		this.m11 *= sy;
	}

	public void clipRect(int x, int y, int width, int height) {
		int x0 = dx(x);
		int y0 = dy(y);
		int x1 = dx(x + width);
		int y1 = dy(y + height);
		if (!this.clipped) {
			this.clipped = true;
			this.clipX0 = x0;
			this.clipY0 = y0;
			this.clipX1 = x1;
			this.clipY1 = y1;
		} else {
			this.clipX0 = Math.max(this.clipX0, x0);
			this.clipY0 = Math.max(this.clipY0, y0);
			this.clipX1 = Math.min(this.clipX1, x1);
			this.clipY1 = Math.min(this.clipY1, y1);
		}
	}

	public void setClip(int x, int y, int width, int height) {
		this.clipped = false;
		this.clipRect(x, y, width, height);
	}

	public Color getColor() {
		return this.color;
	}

	public void setColor(Color c) {
		if (c != null) {
			this.color = c;
		}
	}

	public Font getFont() {
		return this.font;
	}

	public void setFont(Font f) {
		if (f != null) {
			this.font = f;
		}
	}

	public void setRenderingHint(RenderingHints.Key key, Object value) {
		this.hints.put(key, value);
	}

	public Object getRenderingHint(RenderingHints.Key key) {
		return this.hints.get(key);
	}

	public void setStroke(Stroke s) {
		if (s != null) {
			this.stroke = s;
		}
	}

	public Stroke getStroke() {
		return this.stroke;
	}

	private int dx(double x) {
		return (int) Math.floor(this.m00 * x + this.m02 + 1e-9);
	}

	private int dy(double y) {
		return (int) Math.floor(this.m11 * y + this.m12 + 1e-9);
	}

	// ------------------------------------------------------------------ rectangles and lines

	public void fillRect(int x, int y, int width, int height) {
		if (width <= 0 || height <= 0) {
			return;
		}
		this.fillDevice(dx(x), dy(y), dx(x + width), dy(y + height), this.color.getRGB());
	}

	public void clearRect(int x, int y, int width, int height) {
		if (width <= 0 || height <= 0) {
			return;
		}
		this.fillDevice(dx(x), dy(y), dx(x + width), dy(y + height), 0xff000000);
	}

	public void drawRect(int x, int y, int width, int height) {
		if (width < 0 || height < 0) {
			return;
		}
		// AWT's outline covers width + 1 by height + 1 pixels.
		this.fillRect(x, y, width, 1);
		this.fillRect(x, y + height, width + 1, 1);
		this.fillRect(x, y + 1, 1, height - 1);
		this.fillRect(x + width, y + 1, 1, height - 1);
	}

	public void drawLine(int x1, int y1, int x2, int y2) {
		int ax = dx(x1);
		int ay = dy(y1);
		int bx = dx(x2);
		int by = dy(y2);
		int argb = this.color.getRGB();
		synchronized (this.target.lock()) {
			int ddx = Math.abs(bx - ax);
			int ddy = -Math.abs(by - ay);
			int sx = ax < bx ? 1 : -1;
			int sy = ay < by ? 1 : -1;
			int err = ddx + ddy;
			int[] px = this.target.pixels();
			int w = this.target.width();
			while (true) {
				if (this.inside(ax, ay)) {
					px[ay * w + ax] = blend(px[ay * w + ax], argb, this.target.alpha());
				}
				if (ax == bx && ay == by) {
					break;
				}
				int e2 = 2 * err;
				if (e2 >= ddy) {
					err += ddy;
					ax += sx;
				}
				if (e2 <= ddx) {
					err += ddx;
					ay += sy;
				}
			}
			this.target.changed();
		}
	}

	private boolean inside(int x, int y) {
		if (x < 0 || y < 0 || x >= this.target.width() || y >= this.target.height()) {
			return false;
		}
		return !this.clipped || x >= this.clipX0 && y >= this.clipY0 && x < this.clipX1 && y < this.clipY1;
	}

	private void fillDevice(int x0, int y0, int x1, int y1, int argb) {
		synchronized (this.target.lock()) {
			int w = this.target.width();
			int h = this.target.height();
			x0 = Math.max(x0, 0);
			y0 = Math.max(y0, 0);
			x1 = Math.min(x1, w);
			y1 = Math.min(y1, h);
			if (this.clipped) {
				x0 = Math.max(x0, this.clipX0);
				y0 = Math.max(y0, this.clipY0);
				x1 = Math.min(x1, this.clipX1);
				y1 = Math.min(y1, this.clipY1);
			}
			if (x0 >= x1 || y0 >= y1) {
				return;
			}
			int[] px = this.target.pixels();
			int a = argb >>> 24;
			boolean alphaTarget = this.target.alpha();
			for (int y = y0; y < y1; y++) {
				int row = y * w;
				if (a == 255) {
					java.util.Arrays.fill(px, row + x0, row + x1, argb);
				} else if (a != 0) {
					for (int x = x0; x < x1; x++) {
						px[row + x] = blend(px[row + x], argb, alphaTarget);
					}
				}
			}
			this.target.changed();
		}
	}

	/** src over dst, both 0xAARRGGBB, not premultiplied. An opaque target keeps alpha 255. */
	static int blend(int dst, int src, boolean alphaTarget) {
		int a = src >>> 24;
		if (a == 255) {
			return src;
		}
		if (a == 0) {
			return dst;
		}
		int na = 255 - a;
		if (!alphaTarget) {
			int r = ((src >> 16 & 0xff) * a + (dst >> 16 & 0xff) * na) / 255;
			int g = ((src >> 8 & 0xff) * a + (dst >> 8 & 0xff) * na) / 255;
			int b = ((src & 0xff) * a + (dst & 0xff) * na) / 255;
			return 0xff000000 | r << 16 | g << 8 | b;
		}
		int da = dst >>> 24;
		int dw = da * na / 255;
		int oa = a + dw;
		if (oa == 0) {
			return 0;
		}
		int r = ((src >> 16 & 0xff) * a + (dst >> 16 & 0xff) * dw) / oa;
		int g = ((src >> 8 & 0xff) * a + (dst >> 8 & 0xff) * dw) / oa;
		int b = ((src & 0xff) * a + (dst & 0xff) * dw) / oa;
		return oa << 24 | r << 16 | g << 8 | b;
	}

	// ------------------------------------------------------------------ images

	public boolean drawImage(Image img, int x, int y, ImageObserver observer) {
		Pixels p = img == null ? null : img.shimPixels();
		if (p == null) {
			return false;
		}
		return this.drawImage(img, x, y, p.width, p.height, observer);
	}

	public boolean drawImage(Image img, int x, int y, int width, int height, ImageObserver observer) {
		Pixels p = img == null ? null : img.shimPixels();
		if (p == null) {
			return false;
		}
		if (width <= 0 || height <= 0) {
			return true;
		}
		this.blit(p, 0, 0, p.width, p.height, dx(x), dy(y), dx(x + width), dy(y + height));
		return true;
	}

	public boolean drawImage(Image img, int dx1, int dy1, int dx2, int dy2, int sx1, int sy1, int sx2, int sy2, ImageObserver observer) {
		Pixels p = img == null ? null : img.shimPixels();
		if (p == null) {
			return false;
		}
		int sx = Math.min(sx1, sx2);
		int sy = Math.min(sy1, sy2);
		int sw = Math.abs(sx2 - sx1);
		int sh = Math.abs(sy2 - sy1);
		if (sw <= 0 || sh <= 0 || sx < 0 || sy < 0 || sx + sw > p.width || sy + sh > p.height) {
			return true;
		}
		this.blit(p, sx, sy, sw, sh, dx(Math.min(dx1, dx2)), dy(Math.min(dy1, dy2)), dx(Math.max(dx1, dx2)), dy(Math.max(dy1, dy2)));
		return true;
	}

	/** Source rectangle (sx, sy, sw, sh) of p onto the device rectangle [x0, x1) x [y0, y1). */
	private void blit(Pixels p, int sx, int sy, int sw, int sh, int x0, int y0, int x1, int y1) {
		int dw = x1 - x0;
		int dh = y1 - y0;
		if (dw <= 0 || dh <= 0) {
			return;
		}
		boolean bilinear = RenderingHints.VALUE_INTERPOLATION_BILINEAR.equals(this.hints.get(RenderingHints.KEY_INTERPOLATION))
			|| RenderingHints.VALUE_INTERPOLATION_BICUBIC.equals(this.hints.get(RenderingHints.KEY_INTERPOLATION));
		synchronized (this.target.lock()) {
			int w = this.target.width();
			int h = this.target.height();
			int cx0 = Math.max(x0, 0);
			int cy0 = Math.max(y0, 0);
			int cx1 = Math.min(x1, w);
			int cy1 = Math.min(y1, h);
			if (this.clipped) {
				cx0 = Math.max(cx0, this.clipX0);
				cy0 = Math.max(cy0, this.clipY0);
				cx1 = Math.min(cx1, this.clipX1);
				cy1 = Math.min(cy1, this.clipY1);
			}
			if (cx0 >= cx1 || cy0 >= cy1) {
				return;
			}
			int[] dst = this.target.pixels();
			boolean alphaTarget = this.target.alpha();
			int[] src = p.data;
			if (dw == sw && dh == sh) {
				// The common case: a picture at its own size. A row at a time.
				for (int y = cy0; y < cy1; y++) {
					int s = p.offset + (sy + y - y0) * p.scan + sx + (cx0 - x0);
					int d = y * w + cx0;
					int n = cx1 - cx0;
					if (!p.alpha && !alphaTarget) {
						System.arraycopy(src, s, dst, d, n);
					} else if (!p.alpha) {
						for (int i = 0; i < n; i++) {
							dst[d + i] = 0xff000000 | src[s + i];
						}
					} else {
						for (int i = 0; i < n; i++) {
							dst[d + i] = blend(dst[d + i], src[s + i], alphaTarget);
						}
					}
				}
			} else if (!bilinear) {
				for (int y = cy0; y < cy1; y++) {
					int srow = p.offset + (sy + (int) ((long) (y - y0) * sh / dh)) * p.scan + sx;
					int d = y * w;
					for (int x = cx0; x < cx1; x++) {
						int c = src[srow + (int) ((long) (x - x0) * sw / dw)];
						if (!p.alpha) {
							dst[d + x] = 0xff000000 | c;
						} else {
							dst[d + x] = blend(dst[d + x], c, alphaTarget);
						}
					}
				}
			} else {
				this.bilinear(p, sx, sy, sw, sh, x0, y0, dw, dh, cx0, cy0, cx1, cy1, dst, w, alphaTarget);
			}
			this.target.changed();
		}
	}

	private void bilinear(Pixels p, int sx, int sy, int sw, int sh, int x0, int y0, int dw, int dh,
		int cx0, int cy0, int cx1, int cy1, int[] dst, int w, boolean alphaTarget) {
		int[] src = p.data;
		// Source position of a destination pixel's centre, in 16.16 fixed point.
		long stepX = ((long) sw << 16) / dw;
		long stepY = ((long) sh << 16) / dh;
		for (int y = cy0; y < cy1; y++) {
			long fy = (y - y0) * stepY + (stepY >> 1) - 0x8000;
			int iy = (int) (fy >> 16);
			int wy = (int) (fy & 0xffff) >> 8;
			if (fy < 0) {
				iy = 0;
				wy = 0;
			}
			int iy1 = Math.min(iy + 1, sh - 1);
			iy = Math.min(iy, sh - 1);
			int r0 = p.offset + (sy + iy) * p.scan + sx;
			int r1 = p.offset + (sy + iy1) * p.scan + sx;
			int d = y * w;
			for (int x = cx0; x < cx1; x++) {
				long fx = (x - x0) * stepX + (stepX >> 1) - 0x8000;
				int ix = (int) (fx >> 16);
				int wx = (int) (fx & 0xffff) >> 8;
				if (fx < 0) {
					ix = 0;
					wx = 0;
				}
				int ix1 = Math.min(ix + 1, sw - 1);
				ix = Math.min(ix, sw - 1);
				int c = mix(mix(src[r0 + ix], src[r0 + ix1], wx), mix(src[r1 + ix], src[r1 + ix1], wx), wy);
				if (!p.alpha) {
					dst[d + x] = 0xff000000 | c;
				} else {
					dst[d + x] = blend(dst[d + x], c, alphaTarget);
				}
			}
		}
	}

	/** a and b mixed, t/256 of the way to b, every channel. */
	private static int mix(int a, int b, int t) {
		int u = 256 - t;
		int rb = ((a & 0xff00ff) * u + (b & 0xff00ff) * t) >>> 8 & 0xff00ff;
		int ag = ((a >>> 8 & 0xff00ff) * u + (b >>> 8 & 0xff00ff) * t) & 0xff00ff00;
		return ag | rb;
	}

	// ------------------------------------------------------------------ text and shapes, through Android's canvas

	public void drawString(String str, int x, int y) {
		if (str == null || str.isEmpty()) {
			return;
		}
		final Paint paint = this.font.shimPaint();
		paint.setColor(this.color.getRGB());
		Paint.FontMetrics fm = paint.getFontMetrics();
		float width = paint.measureText(str);
		final String s = str;
		final float bx = x;
		final float by = y;
		this.onCanvas(x - 2, y + fm.ascent - 2, width + 4, fm.descent - fm.ascent + 4, new Job() {

			public void draw(Canvas c) {
				c.drawText(s, bx, by, paint);
			}
		});
	}

	public void draw(Shape s) {
		this.shape(s, false);
	}

	public void fill(Shape s) {
		this.shape(s, true);
	}

	private void shape(Shape s, final boolean fill) {
		if (!(s instanceof Arc2D)) {
			return;
		}
		final Arc2D arc = (Arc2D) s;
		final Paint paint = new Paint();
		paint.setAntiAlias(RenderingHints.VALUE_ANTIALIAS_ON.equals(this.hints.get(RenderingHints.KEY_ANTIALIASING)));
		paint.setColor(this.color.getRGB());
		float sw = 1f;
		if (this.stroke instanceof BasicStroke) {
			BasicStroke b = (BasicStroke) this.stroke;
			sw = b.getLineWidth();
			paint.setStrokeCap(b.getEndCap() == BasicStroke.CAP_ROUND ? Paint.Cap.ROUND
				: b.getEndCap() == BasicStroke.CAP_SQUARE ? Paint.Cap.SQUARE : Paint.Cap.BUTT);
		}
		paint.setStyle(fill ? Paint.Style.FILL : Paint.Style.STROKE);
		paint.setStrokeWidth(sw);
		float pad = sw + 2;
		final RectF oval = new RectF((float) arc.getX(), (float) arc.getY(), (float) (arc.getX() + arc.getWidth()), (float) (arc.getY() + arc.getHeight()));
		this.onCanvas(oval.left - pad, oval.top - pad, oval.width() + pad * 2, oval.height() + pad * 2, new Job() {

			public void draw(Canvas c) {
				// AWT measures angles counter-clockwise, Android's canvas clockwise.
				float start = (float) -arc.getAngleStart();
				float sweep = (float) -arc.getAngleExtent();
				if (arc.getArcType() == Arc2D.CHORD) {
					Path path = new Path();
					path.arcTo(oval, start, sweep, true);
					path.close();
					c.drawPath(path, paint);
				} else {
					c.drawArc(oval, start, sweep, arc.getArcType() == Arc2D.PIE, paint);
				}
			}
		});
	}

	private interface Job {

		void draw(Canvas c);
	}

	/**
	 * Lets Android's canvas draw on the area (x, y, w, h), in user space: that area of the target
	 * is copied into a bitmap, drawn on under this Graphics' transform, and copied back.
	 */
	private void onCanvas(float x, float y, float w, float h, Job job) {
		int bx0 = (int) Math.floor(this.m00 * x + this.m02);
		int by0 = (int) Math.floor(this.m11 * y + this.m12);
		int bx1 = (int) Math.ceil(this.m00 * (x + w) + this.m02);
		int by1 = (int) Math.ceil(this.m11 * (y + h) + this.m12);
		synchronized (this.target.lock()) {
			int tw = this.target.width();
			int th = this.target.height();
			bx0 = Math.max(bx0, 0);
			by0 = Math.max(by0, 0);
			bx1 = Math.min(bx1, tw);
			by1 = Math.min(by1, th);
			if (this.clipped) {
				bx0 = Math.max(bx0, this.clipX0);
				by0 = Math.max(by0, this.clipY0);
				bx1 = Math.min(bx1, this.clipX1);
				by1 = Math.min(by1, this.clipY1);
			}
			int bw = bx1 - bx0;
			int bh = by1 - by0;
			if (bw <= 0 || bh <= 0) {
				return;
			}
			int[] px = this.target.pixels();
			int[] buf = new int[bw * bh];
			boolean alphaTarget = this.target.alpha();
			for (int row = 0; row < bh; row++) {
				System.arraycopy(px, (by0 + row) * tw + bx0, buf, row * bw, bw);
			}
			if (!alphaTarget) {
				for (int i = 0; i < buf.length; i++) {
					buf[i] |= 0xff000000;
				}
			}
			Bitmap bitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
			bitmap.setPixels(buf, 0, bw, 0, 0, bw, bh);
			Canvas canvas = new Canvas(bitmap);
			Matrix m = new Matrix();
			m.setValues(new float[] { (float) this.m00, 0, (float) this.m02 - bx0, 0, (float) this.m11, (float) this.m12 - by0, 0, 0, 1 });
			canvas.setMatrix(m);
			job.draw(canvas);
			bitmap.getPixels(buf, 0, bw, 0, 0, bw, bh);
			bitmap.recycle();
			for (int row = 0; row < bh; row++) {
				System.arraycopy(buf, row * bw, px, (by0 + row) * tw + bx0, bw);
			}
			this.target.changed();
		}
	}
}
