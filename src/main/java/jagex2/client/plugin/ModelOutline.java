package jagex2.client.plugin;

import jagex2.dash3d.Model;

/**
 * A model's outline on screen - its silhouette, ringed - for Interact highlight (API 27). RuneLite's
 * ModelOutlineRenderer: a line round the shape the player sees, not round a box or a hull.
 *
 * HOW. Every face of the model is projected the way the scene projects it and filled into a mask
 * the size of the viewport; the outline is then every pixel outside the mask within {@code width}
 * of it, found by growing the mask one ring at a time. That is the silhouette's own shape - the gap
 * between a goblin's arm and its body is a gap in the outline too - where a convex hull
 * (PluginContext.getLocHull) would wrap the arm and the body in one bag.
 *
 * THE RINGS ALTERNATE between the four sides and all eight neighbours, so a thick outline grows as
 * an octagon rather than a diamond or a square - near enough to round at four pixels.
 *
 * FEATHER is RuneLite's: the outermost {@code feather} rings fade out, 0 for a hard edge.
 *
 * One per context and reused: the mask is the viewport's size and is cleared only where the last
 * model was, so an outline costs what its model covers, not what the window does.
 */
final class ModelOutline {

	/** 1 where a face was filled; the rest of the mask is the distance to the nearest such pixel. */
	private byte[] mask = new byte[0];
	private int width;
	private int height;

	/** The filled pixels' bounds, inclusive; empty while left > right. */
	private int left = Integer.MAX_VALUE;
	private int top = Integer.MAX_VALUE;
	private int right = Integer.MIN_VALUE;
	private int bottom = Integer.MIN_VALUE;

	/** One model's projected vertices, grown as needed. */
	private int[] xs = new int[256];
	private int[] ys = new int[256];
	private boolean[] near = new boolean[256];

	/** Nothing farther than this from the mask is ever looked at. RuneLite's border width tops out lower. */
	static final int MAX_WIDTH = 16;

	private static final byte FAR = (byte) 0x7F;

	/** Starts a new outline over a viewport this size. */
	void begin(int width, int height) {
		// A fill that was never drawn - the outline given up half way - is cleared here, in the
		// width it was filled at, so it cannot turn up in the next one.
		for (int y = this.top; y <= this.bottom && !this.isEmpty(); y++) {
			java.util.Arrays.fill(this.mask, y * this.width + this.left, y * this.width + this.right + 1, (byte) 0);
		}
		if (this.mask.length < width * height) {
			this.mask = new byte[width * height];
		}
		this.width = width;
		this.height = height;
		this.left = Integer.MAX_VALUE;
		this.top = Integer.MAX_VALUE;
		this.right = Integer.MIN_VALUE;
		this.bottom = Integer.MIN_VALUE;
	}

	/** Whether any face has been filled since begin(). */
	boolean isEmpty() {
		return this.left > this.right;
	}

	/**
	 * Fills one model's faces into the mask. (x, y, z) is where the scene put it, already taken
	 * from the camera; yaw is its own turn; the camera's are given as sines and cosines. The
	 * arithmetic is Model.method381's, as PluginContext.projectModel's is.
	 */
	void addModel(Model model, int yaw, int x, int y, int z, int pitchSin, int pitchCos, int yawSin, int yawCos,
		int zoom, int centerX, int centerY) {
		if (model == null || model.field1196 == null || model.field1197 == null || model.field1198 == null
			|| model.field1200 == null || model.field1201 == null || model.field1202 == null) {
			return;
		}
		int n = Math.min(model.field1195, Math.min(model.field1196.length, Math.min(model.field1197.length, model.field1198.length)));
		if (this.xs.length < n) {
			this.xs = new int[n];
			this.ys = new int[n];
			this.near = new boolean[n];
		}
		int locSin = yaw == 0 ? 0 : Model.sinTable[yaw & 0x7FF];
		int locCos = yaw == 0 ? 0 : Model.cosTable[yaw & 0x7FF];
		for (int i = 0; i < n; i++) {
			int vx = model.field1196[i];
			int vy = model.field1197[i];
			int vz = model.field1198[i];
			if (yaw != 0) {
				int turned = locSin * vz + locCos * vx >> 16;
				vz = locCos * vz - locSin * vx >> 16;
				vx = turned;
			}
			int px = x + vx;
			int py = y + vy;
			int pz = z + vz;
			int across = pz * yawSin + px * yawCos >> 16;
			int ahead = pz * yawCos - px * yawSin >> 16;
			int up = py * pitchCos - pitchSin * ahead >> 16;
			int depth = py * pitchSin + pitchCos * ahead >> 16;
			// Behind the near plane the scene clips the face; a face with a corner there is left out
			// here, which loses a sliver at the very edge of the screen and nothing else.
			this.near[i] = depth < 50;
			if (!this.near[i]) {
				this.xs[i] = across * zoom / depth + centerX;
				this.ys[i] = up * zoom / depth + centerY;
			}
		}
		int faces = Math.min(model.field1199, Math.min(model.field1200.length, Math.min(model.field1201.length, model.field1202.length)));
		for (int f = 0; f < faces; f++) {
			// The faces the scene leaves out (Model.method382), so a hidden face draws no outline.
			if (model.field1206 != null && f < model.field1206.length && model.field1206[f] == -1) {
				continue;
			}
			int a = model.field1200[f];
			int b = model.field1201[f];
			int c = model.field1202[f];
			if (a < 0 || b < 0 || c < 0 || a >= n || b >= n || c >= n || this.near[a] || this.near[b] || this.near[c]) {
				continue;
			}
			this.fillTriangle(this.xs[a], this.ys[a], this.xs[b], this.ys[b], this.xs[c], this.ys[c]);
		}
	}

	/** Fills a triangle into the mask, either winding, clipped to the viewport. */
	void fillTriangle(int x0, int y0, int x1, int y1, int x2, int y2) {
		int minX = Math.max(0, Math.min(x0, Math.min(x1, x2)));
		int maxX = Math.min(this.width - 1, Math.max(x0, Math.max(x1, x2)));
		int minY = Math.max(0, Math.min(y0, Math.min(y1, y2)));
		int maxY = Math.min(this.height - 1, Math.max(y0, Math.max(y1, y2)));
		if (minX > maxX || minY > maxY) {
			return;
		}
		long area = (long) (x1 - x0) * (y2 - y0) - (long) (y1 - y0) * (x2 - x0);
		if (area == 0) {
			return;
		}
		int sign = area > 0 ? 1 : -1;
		boolean any = false;
		for (int py = minY; py <= maxY; py++) {
			int row = py * this.width;
			for (int px = minX; px <= maxX; px++) {
				long e0 = ((long) (x1 - x0) * (py - y0) - (long) (y1 - y0) * (px - x0)) * sign;
				long e1 = ((long) (x2 - x1) * (py - y1) - (long) (y2 - y1) * (px - x1)) * sign;
				long e2 = ((long) (x0 - x2) * (py - y2) - (long) (y0 - y2) * (px - x2)) * sign;
				if (e0 >= 0 && e1 >= 0 && e2 >= 0) {
					this.mask[row + px] = 1;
					any = true;
				}
			}
		}
		if (any) {
			this.left = Math.min(this.left, minX);
			this.right = Math.max(this.right, maxX);
			this.top = Math.min(this.top, minY);
			this.bottom = Math.max(this.bottom, maxY);
		}
	}

	/**
	 * The ring round what was filled, `width` pixels thick, in colour at alpha (0 to 255), the
	 * outermost `feather` rings fading; then the mask is cleared for the next. Returns whether
	 * anything was drawn.
	 */
	boolean draw(OverlayGraphics g, int colour, int alpha, int width, int feather) {
		if (this.isEmpty()) {
			return false;
		}
		int w = Math.max(1, Math.min(MAX_WIDTH, width));
		int fade = Math.max(0, Math.min(w, feather));
		int x0 = Math.max(0, this.left - w);
		int y0 = Math.max(0, this.top - w);
		int x1 = Math.min(this.width - 1, this.right + w);
		int y1 = Math.min(this.height - 1, this.bottom + w);
		// Everything in the box not filled starts far; filled is distance 0 (stored as 1).
		for (int y = y0; y <= y1; y++) {
			int row = y * this.width;
			for (int x = x0; x <= x1; x++) {
				if (this.mask[row + x] != 1) {
					this.mask[row + x] = FAR;
				}
			}
		}
		for (int ring = 1; ring <= w; ring++) {
			byte was = (byte) ring;          // distance ring-1, stored plus one
			byte now = (byte) (ring + 1);
			boolean diagonals = ring % 2 == 0;
			for (int y = y0; y <= y1; y++) {
				int row = y * this.width;
				for (int x = x0; x <= x1; x++) {
					if (this.mask[row + x] != FAR) {
						continue;
					}
					if (x > x0 && this.mask[row + x - 1] == was || x < x1 && this.mask[row + x + 1] == was
						|| y > y0 && this.mask[row - this.width + x] == was || y < y1 && this.mask[row + this.width + x] == was
						|| diagonals && (x > x0 && y > y0 && this.mask[row - this.width + x - 1] == was
							|| x < x1 && y > y0 && this.mask[row - this.width + x + 1] == was
							|| x > x0 && y < y1 && this.mask[row + this.width + x - 1] == was
							|| x < x1 && y < y1 && this.mask[row + this.width + x + 1] == was)) {
						this.mask[row + x] = now;
					}
				}
			}
		}
		int a = alpha >= 255 ? 256 : Math.max(0, alpha);
		boolean drew = false;
		for (int y = y0; y <= y1; y++) {
			int row = y * this.width;
			for (int x = x0; x <= x1; x++) {
				int d = this.mask[row + x] - 1;
				this.mask[row + x] = 0;
				if (d < 1 || d > w || a == 0) {
					continue;
				}
				int at = a;
				if (fade > 0 && d > w - fade) {
					at = a * (w - d + 1) / (fade + 1);
				}
				g.blend(x, y, colour, at);
				drew = true;
			}
		}
		if (drew) {
			g.markDrawn(x0, y0, x1 - x0 + 1, y1 - y0 + 1);
		}
		this.left = Integer.MAX_VALUE;
		this.right = Integer.MIN_VALUE;
		return drew;
	}

	/** What the mask holds at a pixel, for a test: 1 filled, 0 not. Only between a fill and draw(). */
	boolean filled(int x, int y) {
		return x >= 0 && y >= 0 && x < this.width && y < this.height && this.mask[y * this.width + x] == 1;
	}
}
