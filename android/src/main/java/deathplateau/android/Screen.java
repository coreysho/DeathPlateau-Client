package deathplateau.android;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.SurfaceHolder;

import shim.impl.Raster;

/**
 * The game's screen. The client draws into {@link #pixels()} at its own size - the logical size,
 * 503 pixels high - and a thread of this class's own copies each finished frame onto the phone's
 * surface, scaled up with filtering and centred. Touches come back through {@link #toLogicalX}
 * and {@link #toLogicalY}, so the game sees the same coordinates a desktop mouse would give it.
 *
 * The logical size follows the display mode the player picked. The fixed screen is 765x503 of
 * art and is shown whole with bars at the sides; the resizable layouts get the phone's own shape,
 * 503 high and as wide as that makes it, so the panels spread to the edges.
 */
final class Screen implements Raster, Runnable {

	static final int FIXED_W = 765;
	static final int FIXED_H = 503;

	interface Mode {
		/** True while the game is in one of its resizable layouts. */
		boolean resizable();
	}

	private final Object lock = new Object();
	private int[] pixels = new int[FIXED_W * FIXED_H];
	private int width = FIXED_W;
	private int height = FIXED_H;
	private boolean dirty;

	private volatile SurfaceHolder holder;
	private volatile int surfaceW;
	private volatile int surfaceH;
	private volatile Mode mode;
	private volatile shim.java.awt.Component game;
	private volatile boolean running;
	private Thread thread;

	// Where the logical screen lands on the surface; read by the touch code on the main thread.
	private volatile float scale = 1f;
	private volatile int offsetX;
	private volatile int offsetY;

	private Bitmap bitmap;
	private int[] copy;
	private final Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG);
	private final Rect src = new Rect();
	private final Rect dst = new Rect();

	// ------------------------------------------------------------------ Raster

	public int[] pixels() {
		return this.pixels;
	}

	public int width() {
		return this.width;
	}

	public int height() {
		return this.height;
	}

	public boolean alpha() {
		return false;
	}

	public Object lock() {
		return this.lock;
	}

	public void changed() {
		// Always called with the lock held.
		this.dirty = true;
		this.lock.notifyAll();
	}

	// ------------------------------------------------------------------ size

	void setMode(Mode m) {
		this.mode = m;
	}

	/** The component whose size the game reads every frame (the client itself). */
	void setGame(shim.java.awt.Component c) {
		this.game = c;
		c.shimSetRaster(this);
		synchronized (this.lock) {
			c.setSize(this.width, this.height);
		}
	}

	/** The size the game should be, for the surface as it is now and the mode the game is in. */
	int wantWidth() {
		Mode m = this.mode;
		int sw = this.surfaceW;
		int sh = this.surfaceH;
		if (m == null || !m.resizable() || sw <= 0 || sh <= 0) {
			return FIXED_W;
		}
		return Math.max(FIXED_W, Math.round((float) FIXED_H * sw / sh));
	}

	/** Resizes the pixels if the wanted size changed. Returns true if it did. */
	boolean fit() {
		int w = this.wantWidth();
		int h = FIXED_H;
		synchronized (this.lock) {
			if (w == this.width && h == this.height) {
				return false;
			}
			this.pixels = new int[w * h];
			this.width = w;
			this.height = h;
			this.dirty = true;
			shim.java.awt.Component c = this.game;
			if (c != null) {
				c.setSize(w, h);
			}
		}
		this.place();
		return true;
	}

	private void place() {
		int sw = this.surfaceW;
		int sh = this.surfaceH;
		int w;
		int h;
		synchronized (this.lock) {
			w = this.width;
			h = this.height;
		}
		if (sw <= 0 || sh <= 0) {
			return;
		}
		float s = Math.min((float) sw / w, (float) sh / h);
		this.scale = s;
		this.offsetX = Math.round((sw - w * s) / 2f);
		this.offsetY = Math.round((sh - h * s) / 2f);
	}

	int toLogicalX(float x) {
		return (int) ((x - this.offsetX) / this.scale);
	}

	int toLogicalY(float y) {
		return (int) ((y - this.offsetY) / this.scale);
	}

	/** How many surface pixels one game pixel is. */
	float scale() {
		return this.scale;
	}

	// ------------------------------------------------------------------ surface

	void surface(SurfaceHolder h, int w, int hgt) {
		this.surfaceW = w;
		this.surfaceH = hgt;
		this.holder = h;
		this.fit();
		this.place();
		synchronized (this.lock) {
			this.dirty = true;
			this.lock.notifyAll();
		}
	}

	void surfaceGone() {
		this.holder = null;
	}

	void start() {
		if (this.running) {
			return;
		}
		this.running = true;
		this.thread = new Thread(this, "present");
		this.thread.setDaemon(true);
		this.thread.start();
	}

	void stop() {
		this.running = false;
		synchronized (this.lock) {
			this.lock.notifyAll();
		}
	}

	public void run() {
		while (this.running) {
			int w;
			int h;
			synchronized (this.lock) {
				long until = System.currentTimeMillis() + 250;
				while (this.running && !this.dirty) {
					long left = until - System.currentTimeMillis();
					if (left <= 0) {
						break;
					}
					try {
						this.lock.wait(left);
					} catch (InterruptedException e) {
						return;
					}
				}
				if (!this.running) {
					return;
				}
				// Not dirty after the wait: the mode may still have changed, and an unchanged
				// frame is cheap to show again after the surface came back.
				this.dirty = false;
				w = this.width;
				h = this.height;
				if (this.copy == null || this.copy.length != w * h) {
					this.copy = new int[w * h];
				}
				int[] from = this.pixels;
				int[] to = this.copy;
				// The game leaves the top byte as it likes; the bitmap wants it opaque.
				for (int i = 0; i < to.length; i++) {
					to[i] = from[i] | 0xFF000000;
				}
			}
			this.fit();
			this.present(w, h);
		}
	}

	private void present(int w, int h) {
		SurfaceHolder sh = this.holder;
		if (sh == null) {
			return;
		}
		if (this.bitmap == null || this.bitmap.getWidth() != w || this.bitmap.getHeight() != h) {
			this.bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
		}
		this.bitmap.setPixels(this.copy, 0, w, 0, 0, w, h);
		Canvas c;
		try {
			c = sh.lockHardwareCanvas();
		} catch (RuntimeException e) {
			c = null;
		}
		if (c == null) {
			return;
		}
		try {
			float s = this.scale;
			c.drawColor(Color.BLACK);
			this.src.set(0, 0, w, h);
			this.dst.set(this.offsetX, this.offsetY, this.offsetX + Math.round(w * s), this.offsetY + Math.round(h * s));
			c.drawBitmap(this.bitmap, this.src, this.dst, this.filter);
		} finally {
			try {
				sh.unlockCanvasAndPost(c);
			} catch (RuntimeException e) {
				// The surface went away mid-frame; the next one will find it gone.
			}
		}
	}
}
