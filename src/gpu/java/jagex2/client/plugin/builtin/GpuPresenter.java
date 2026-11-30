package jagex2.client.plugin.builtin;

import static org.lwjgl.opengl.GL33C.*;

import java.awt.Component;
import java.awt.Container;
import java.awt.EventQueue;
import java.awt.Graphics;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusListener;
import java.awt.event.KeyListener;
import java.awt.event.MouseListener;
import java.awt.event.MouseMotionListener;
import java.awt.event.MouseWheelListener;
import java.nio.IntBuffer;
import java.util.concurrent.atomic.AtomicReference;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.awt.AWTGLCanvas;
import org.lwjgl.opengl.awt.GLData;

import jagex2.client.GpuHost;

/**
 * The OpenGL canvas in the game window, and the frame drawn on it (DeathPlateau-Bugs#131, phase 2).
 *
 * WHERE IT SITS. On top of the game's own component, the same size, as its child: a heavyweight AWT
 * canvas covers its parent's drawing, so the game's Java2D blits no longer reach the screen and this
 * is what the player sees. The mouse and the keyboard land on the canvas now, so every listener the
 * game registered on its component is registered on the canvas too, and the events arrive at the same
 * coordinates because the canvas is at the component's origin.
 *
 * ONLY WHILE LOGGED IN. The title screen in the resizable layouts draws straight to the window, past
 * the one assembled frame this takes, so the canvas hides on the title screen and the game draws it
 * as it always has.
 *
 * ONE THREAD DRAWS, AND IT IS NOT THE GAME'S (phase 5, frame pacing). The game thread hands each
 * frame over - a copy of its pixels, where they go, and the scene GpuScene.prepare read off World3D -
 * and goes straight back to the game. A render thread of this presenter's own owns the OpenGL work:
 * it draws the newest frame it has been handed and swaps it onto the screen, so a slow graphics card,
 * or V-sync waiting for the screen, slows only the pictures and never the game loop. A frame handed
 * over while the last is still waiting replaces it (the waiting one is dropped, and counted): the
 * screen always gets the newest. AWT also asks a canvas to repaint itself, on its own thread, when
 * the window is exposed; two threads in one OpenGL context is a crash, so those requests are ignored
 * - the next frame, a few milliseconds away, repaints it.
 */
final class GpuPresenter implements GpuHost.Presenter, GpuHost.SceneHook {

	private final Container parent;
	private final Canvas canvas;
	private final ComponentAdapter follow;
	private java.awt.LayoutManager layoutBefore;
	private volatile String renderer = "OpenGL";

	/** What the context was asked for (phase 5's settings): samples per pixel, and whether to wait for the screen. */
	final int samples;
	final boolean vsync;

	private GpuPresenter(Container parent, int samples, boolean vsync) {
		this.parent = parent;
		this.samples = samples;
		this.vsync = vsync;
		GLData data = new GLData();
		data.majorVersion = 3;
		data.minorVersion = 3;
		data.profile = GLData.Profile.CORE;
		// macOS gives a core context only to a forward-compatible request (it has 3.2 to 4.1 core and
		// nothing else). Everywhere else it only drops what a core context has dropped already.
		data.forwardCompatible = true;
		data.doubleBuffer = true;
		data.depthSize = 24;                                // the scene's depth test
		if (samples > 1) {
			data.sampleBuffers = 1;
			data.samples = samples;
		}
		// A SWAP INTERVAL ONLY WHEN ASKED FOR. Asking makes the context fail outright on a display
		// without the swap-control extension (Xvfb, some drivers) - so it is the player's choice
		// (GpuPlugin's V-sync), and the plugin starts again without it when the driver says no.
		if (vsync) {
			data.swapInterval = Integer.valueOf(1);
		}
		this.canvas = new Canvas(data);
		this.follow = new ComponentAdapter() {

			public void componentResized(ComponentEvent e) {
				GpuPresenter.this.canvas.setBounds(0, 0, GpuPresenter.this.parent.getWidth(), GpuPresenter.this.parent.getHeight());
			}
		};
	}

	/** Puts the canvas in the game window and makes sure it has a working context. AWT thread work is done on it. */
	static GpuPresenter attach(final Container parent, int samples, boolean vsync) throws Exception {
		final GpuPresenter p = new GpuPresenter(parent, samples, vsync);
		p.wantVisible = GpuHost.ingame();
		p.paused = !p.wantVisible;
		final AtomicReference<Throwable> failed = new AtomicReference<Throwable>();
		EventQueue.invokeAndWait(new Runnable() {

			public void run() {
				try {
					// NO LAYOUT MANAGER while the canvas is in. The game's component is an Applet, whose
					// FlowLayout puts children 5 pixels in, so the whole picture sat 5 pixels low and
					// every click landed 5 pixels above what it was drawn on. Put back on detach.
					p.layoutBefore = parent.getLayout();
					parent.setLayout(null);
					p.canvas.setBounds(0, 0, parent.getWidth(), parent.getHeight());
					p.canvas.setFocusTraversalKeysEnabled(false);
					forwardInput(parent, p.canvas);
					parent.add(p.canvas, 0);
					parent.addComponentListener(p.follow);
					parent.validate();
					p.canvas.setVisible(GpuHost.ingame());
				} catch (Throwable error) {
					failed.set(error);
				}
			}
		});
		if (failed.get() != null) {
			p.detach();
			throw new IllegalStateException(failed.get());
		}
		// A context now, not at the first frame: a machine with no OpenGL 3.3 says so here, while
		// the plugin can still refuse to start, rather than mid-game.
		try {
			p.renderer = p.canvas.executeInContext(new java.util.concurrent.Callable<String>() {

				public String call() {
					// LWJGL's function table is per thread, and a GL call on a thread without one
					// does not throw - LWJGL aborts the JVM. This runs on the game thread, which is
					// the thread every frame is drawn on after it, so the table made here is the one
					// they use (Canvas.initGL makes it again, harmlessly, on the first frame).
					GL.createCapabilities();
					return glGetString(GL_RENDERER) + ", OpenGL " + glGetString(GL_VERSION);
				}
			});
		} catch (Throwable error) {
			p.detach();
			throw new IllegalStateException("no OpenGL 3.3 context: " + error, error);
		}
		// From here on every frame is drawn on the render thread, whose own function table
		// Canvas.initGL makes on its first frame.
		jagex2.client.DevLog.log("GPU", "attached on " + Thread.currentThread().getName() + ": " + p.renderer + ", canvas "
			+ p.canvas.getWidth() + "x" + p.canvas.getHeight() + (p.wantVisible ? ", in game" : ", on the title screen")
			+ (samples > 1 ? ", " + samples + "x AA asked" : "") + (vsync ? ", V-sync asked" : ""));
		p.start();
		return p;
	}

	String renderer() {
		return this.renderer;
	}

	/** Samples per pixel the driver actually gave, which can be fewer than asked for. */
	int samplesGiven() {
		return this.canvas.samplesGiven();
	}

	/** Tiles of fog at the far edge of the draw distance, 0 for none (phase 5). Any thread. */
	void setFog(int tiles) {
		this.canvas.scene.fogTiles = tiles;
	}

	/**
	 * Stops drawing, takes the canvas back out on the AWT thread, and frees its context. A render
	 * thread that will not stop (stuck in the driver: see the watchdog in present) is left where it
	 * is - its canvas is still taken out, so the game shows again, but its context is not freed and
	 * the window thread is not waited on, because either could be what it is stuck behind.
	 */
	void detach() {
		this.stop();
		Thread t = this.renderThread;
		boolean stuck = t != null && t.isAlive() && t != Thread.currentThread();
		jagex2.client.DevLog.log("GPU", "detaching" + (stuck ? ", render thread still stuck, leaving its context" : ""));
		Runnable remove = new Runnable() {

			public void run() {
				GpuPresenter.this.parent.removeComponentListener(GpuPresenter.this.follow);
				GpuPresenter.this.parent.remove(GpuPresenter.this.canvas);
				GpuPresenter.this.parent.setLayout(GpuPresenter.this.layoutBefore);
				GpuPresenter.this.parent.validate();
				GpuPresenter.this.parent.repaint();
				GpuPresenter.this.parent.requestFocus();
			}
		};
		try {
			if (EventQueue.isDispatchThread()) {
				remove.run();
			} else if (stuck) {
				EventQueue.invokeLater(remove);
			} else {
				EventQueue.invokeAndWait(remove);
			}
		} catch (Throwable ignored) {
			// A window already closing: nothing left to take the canvas out of.
		}
		if (stuck) {
			return;
		}
		try {
			this.canvas.disposeCanvas();
		} catch (Throwable ignored) {
			// Never had a context, or the window is already gone with it.
		}
	}

	public boolean present(int[] pixels, int width, int height, int dx, int dy, int dw, int dh, int windowW, int windowH,
		boolean smooth) {
		this.lastPresent = System.nanoTime();
		boolean ingame = this.syncVisibility();
		if (!ingame || !this.canvas.isVisible() || !this.canvas.isDisplayable() || this.canvas.getWidth() <= 0) {
			return false;                                   // goes the old way: the canvas is not on the screen
		}
		this.watchdog();
		Throwable failed = this.failed;
		if (failed != null) {
			// GpuHost takes a throw as the presenter gone, says why in the log, and draws in software.
			throw new IllegalStateException("the GPU's render thread stopped", failed);
		}
		// THE FRAME, COPIED: the client draws the next one into the same array while this one is
		// still on its way to the screen.
		Shot shot = this.takeShot();
		int n = width * height;
		if (shot.pixels == null || shot.pixels.length < n) {
			shot.pixels = new int[n];
		}
		System.arraycopy(pixels, 0, shot.pixels, 0, n);
		shot.width = width;
		shot.height = height;
		shot.dx = dx;
		shot.dy = dy;
		shot.dw = dw;
		shot.dh = dh;
		shot.smooth = smooth;
		shot.scene = this.prepared;
		this.prepared = null;
		synchronized (this.lock) {
			if (this.pending != null) {
				this.dropped++;                             // never drawn: this one is newer
				this.recycleLocked(this.pending);
			}
			this.pending = shot;
			this.lock.notifyAll();
		}
		return true;
	}

	/**
	 * THE CANVAS WHILE LOGGED IN, AND ONLY THEN. Called every frame - from present(), and from the
	 * plugin's ClientTick - because on the title screen of the resizable layouts the client draws
	 * straight to the window and never calls present() at all: a canvas waiting for a present() to be
	 * told to step aside stayed up over the title screen with the last game frame on it, which looked
	 * like the client freezing on logout (the owner, 30 Nov 2026). Before it hides, the render thread
	 * is stopped from starting another frame and given a moment to finish the one it is on, so the
	 * canvas never goes while it is being drawn on. Game thread. Returns whether the game is on.
	 */
	boolean syncVisibility() {
		// AND STILL HANDING FRAMES OVER. A path that draws straight to the window and is not
		// known here - as the welcome screen was - stops calling present(); half a second of
		// nothing while logged in is that, never a slow frame, and the canvas steps aside until
		// frames come again (the next present() brings it back).
		boolean ingame = GpuHost.ingame() && System.nanoTime() - this.lastPresent < 500000000L;
		if (ingame == this.wantVisible) {
			return ingame;
		}
		this.wantVisible = ingame;
		if (!ingame) {
			synchronized (this.lock) {
				this.paused = true;
				if (this.pending != null) {
					this.recycleLocked(this.pending);
					this.pending = null;
				}
				long until = System.currentTimeMillis() + 500;
				while (this.rendering && System.currentTimeMillis() < until) {
					try {
						this.lock.wait(Math.max(1, until - System.currentTimeMillis()));
					} catch (InterruptedException interrupted) {
						Thread.currentThread().interrupt();
						break;
					}
				}
			}
		} else {
			synchronized (this.lock) {
				this.paused = false;
				this.lock.notifyAll();
			}
		}
		final boolean show = ingame;
		jagex2.client.DevLog.log("GPU", show ? "showing the canvas (in game)" : "hiding the canvas (out of game)");
		EventQueue.invokeLater(new Runnable() {

			public void run() {
				GpuPresenter.this.canvas.setVisible(show);
				if (show) {
					GpuPresenter.this.canvas.requestFocus();
				}
			}
		});
		return ingame;
	}

	/**
	 * THE WATCHDOG. A render thread that never comes back from a frame - stuck in a driver call -
	 * throws nothing, so nothing falls back: the canvas keeps the last frame it finished (the owner
	 * saw "Loading - please wait" stay up, 30 Nov 2026) while the game carries on unseen beneath it.
	 * Three seconds on one frame is never a slow frame: it is written to the log with where the thread
	 * is stuck, and the presenter gives up, so GpuHost goes back to software and the plugin says why.
	 */
	private void watchdog() {
		long began = this.renderBegan;
		if (began == 0L || this.failed != null || System.currentTimeMillis() - began < 3000L) {
			return;
		}
		Thread t = this.renderThread;
		StringBuilder where = new StringBuilder();
		if (t != null) {
			for (StackTraceElement e : t.getStackTrace()) {
				where.append("\n    at ").append(e);
			}
		}
		jagex2.client.DevLog.log("GPU", "the render thread has been on one frame for " + (System.currentTimeMillis() - began)
			+ " ms - giving up on the GPU; it is stuck at:" + where);
		this.failed = new IllegalStateException("the graphics driver stopped answering");
	}

	/** When the render under way began, or 0 when none is. Written by the render thread. */
	private volatile long renderBegan;

	/** When present() was last called, on any frame. Game thread. */
	private long lastPresent = System.nanoTime();

	/** Whether the canvas has been asked to show. Game thread. */
	private boolean wantVisible;
	/** No new frame is started while the canvas is hiding or hidden. Under lock. */
	private boolean paused;
	/** The render thread is inside render(). Under lock. */
	private boolean rendering;

	/** One frame on its way to the screen: the client's pixels and where they go, and its scene (or null). */
	static final class Shot {

		int[] pixels;
		int width;
		int height;
		int dx;
		int dy;
		int dw;
		int dh;
		boolean smooth;
		GpuScene.Frame scene;
	}

	private final Object lock = new Object();
	/** Handed over, not yet drawn. Under lock. */
	private Shot pending;
	private final java.util.ArrayDeque<Shot> freeShots = new java.util.ArrayDeque<Shot>();
	private final java.util.ArrayDeque<GpuScene.Frame> freeFrames = new java.util.ArrayDeque<GpuScene.Frame>();
	/** This frame's scene, from sceneDrawn, for present to hand over with the pixels. Game thread. */
	private GpuScene.Frame prepared;
	private Thread renderThread;
	private volatile boolean running;
	/** Why the render thread stopped, if it did; the next present() throws it. */
	volatile Throwable failed;
	/** The scene last drawn, for a frame that comes without one. Render thread, under lock when swapped. */
	private GpuScene.Frame lastScene;
	private int framesDrawn;
	/** Frames handed over and replaced by a newer one before they were drawn. */
	volatile int dropped;

	private Shot takeShot() {
		synchronized (this.lock) {
			Shot s = this.freeShots.poll();
			return s != null ? s : new Shot();
		}
	}

	private GpuScene.Frame takeFrame() {
		synchronized (this.lock) {
			GpuScene.Frame f = this.freeFrames.poll();
			return f != null ? f : new GpuScene.Frame();
		}
	}

	private void recycleLocked(Shot s) {
		if (s.scene != null) {
			this.freeFrames.push(s.scene);
			s.scene = null;
		}
		this.freeShots.push(s);
	}

	/** The render thread: the newest frame handed over, drawn and swapped, until stop(). */
	private void start() {
		this.running = true;
		this.renderThread = new Thread(new Runnable() {

			public void run() {
				GpuPresenter.this.renderLoop();
			}
		}, "GPU render");
		this.renderThread.setDaemon(true);
		this.renderThread.start();
	}

	private void renderLoop() {
		try {
			while (true) {
				Shot shot;
				synchronized (this.lock) {
					while (this.running && (this.pending == null || this.paused)) {
						this.lock.wait();
					}
					if (!this.running) {
						return;
					}
					shot = this.pending;
					this.pending = null;
					this.rendering = true;
				}
				// A FRAME WITH NO SCENE OF ITS OWN keeps the last one. The client does not draw the scene
				// while a region loads - software leaves the last picture in the viewport - but still hands
				// the frame over, and drawn without a scene its viewport was black: the world flashed black
				// for a frame each time a run crossed into a new region.
				GpuScene.Frame scene = shot.scene != null ? shot.scene : this.lastScene;
				try {
					this.canvas.current = shot;
					this.canvas.currentScene = scene;
					long start = System.nanoTime();
					this.renderBegan = System.currentTimeMillis();
					this.canvas.render();
					this.renderBegan = 0L;
					this.timings.add(start, System.nanoTime());
					if (this.framesDrawn++ == 0) {
						jagex2.client.DevLog.log("GPU", "first frame drawn on the render thread, " + this.canvas.getWidth() + "x"
							+ this.canvas.getHeight() + (scene == null ? ", no scene yet" : ""));
					}
				} finally {
					this.renderBegan = 0L;
					this.canvas.current = null;
					this.canvas.currentScene = null;
					synchronized (this.lock) {
						this.rendering = false;
						if (shot.scene != null) {
							if (this.lastScene != null) {
								this.freeFrames.push(this.lastScene);
							}
							this.lastScene = shot.scene;       // kept, not recycled with the shot
							shot.scene = null;
						}
						this.recycleLocked(shot);
						this.lock.notifyAll();
					}
				}
			}
		} catch (InterruptedException stopping) {
			// stop() gave up waiting
		} catch (Throwable error) {
			this.failed = error;
			jagex2.client.DevLog.log("GPU", "the render thread stopped", error);
		}
	}

	/** Stops the render thread and waits a moment for it, so nothing draws while the canvas goes. */
	private void stop() {
		Thread t = this.renderThread;
		synchronized (this.lock) {
			this.running = false;
			this.lock.notifyAll();
		}
		if (t != null && t != Thread.currentThread()) {
			try {
				t.join(2000);
			} catch (InterruptedException ignored) {
				Thread.currentThread().interrupt();
			}
		}
	}

	/** The last couple of seconds of presented frames, for the plugin's "Show frame timings". */
	final Timings timings = new Timings();

	/**
	 * FRAME PACING, MEASURED. When each frame went to the screen and how long putting it there took
	 * (the GPU's scene, the interface on top, and the buffer swap - which is where V-sync waits). Kept
	 * for the last 100 frames, two seconds at the game's 50 a second. Added on the render thread, read
	 * on the game thread.
	 */
	static final class Timings {

		static final int KEEP = 100;
		private final long[] at = new long[KEEP];
		private final long[] took = new long[KEEP];
		private int next;
		private int count;

		synchronized void add(long start, long end) {
			this.at[this.next] = start;
			this.took[this.next] = end - start;
			this.next = (this.next + 1) % KEEP;
			this.count = Math.min(KEEP, this.count + 1);
		}

		/**
		 * { frames a second, mean gap ms, worst gap ms, mean present ms, worst present ms }, over the
		 * frames kept; null until there are two.
		 */
		synchronized double[] summary() {
			if (this.count < 2) {
				return null;
			}
			int first = (this.next - this.count + KEEP) % KEEP;
			long worstGap = 0, worstTook = 0, sumTook = 0;
			for (int i = 0; i < this.count; i++) {
				int k = (first + i) % KEEP;
				sumTook += this.took[k];
				worstTook = Math.max(worstTook, this.took[k]);
				if (i > 0) {
					worstGap = Math.max(worstGap, this.at[k] - this.at[(k - 1 + KEEP) % KEEP]);
				}
			}
			int last = (this.next - 1 + KEEP) % KEEP;
			double span = (this.at[last] - this.at[first]) / 1e6;
			double meanGap = span / (this.count - 1);
			return new double[] { meanGap <= 0 ? 0 : 1000.0 / meanGap, meanGap, worstGap / 1e6, sumTook / 1e6 / this.count,
				worstTook / 1e6 };
		}
	}

	/** The scene's own last numbers: { prepare ms, draw ms }. */
	long[] sceneTimes() {
		return new long[] { this.canvas.scene.lastPrepareMs, this.canvas.scene.lastDrawMs };
	}

	/**
	 * The 3D scene, straight after World3D.draw (phase 3). Built here, on the game thread; drawn in
	 * render(). Refused - the client keeps its own picture of the scene - while the canvas is not
	 * what is on the screen.
	 */
	public boolean drawsScene() {
		return GpuHost.ingame() && this.canvas.isVisible() && this.canvas.isDisplayable();
	}

	public boolean sceneDrawn(jagex2.dash3d.World3D scene, int camX, int camY, int camZ, int yaw, int pitch, int topLevel,
		int reach, int zoom, int centreX, int centreY, int vpX, int vpY, int vpW, int vpH) {
		if (!this.drawsScene() || this.failed != null) {
			return false;
		}
		GpuScene.Frame frame = this.takeFrame();
		this.canvas.scene.prepare(frame, scene, camX, camY, camZ, yaw, pitch, topLevel, reach, zoom, centreX, centreY, vpX, vpY,
			vpW, vpH);
		if (this.prepared != null) {
			synchronized (this.lock) {
				this.freeFrames.push(this.prepared);        // prepared, but its frame never went out
			}
		}
		this.prepared = frame;
		return true;
	}

	/** Every listener the game put on its component, put on the canvas as well. */
	private static void forwardInput(Component from, Component to) {
		for (MouseListener l : from.getMouseListeners()) {
			to.addMouseListener(l);
		}
		for (MouseMotionListener l : from.getMouseMotionListeners()) {
			to.addMouseMotionListener(l);
		}
		for (MouseWheelListener l : from.getMouseWheelListeners()) {
			to.addMouseWheelListener(l);
		}
		for (KeyListener l : from.getKeyListeners()) {
			to.addKeyListener(l);
		}
		for (FocusListener l : from.getFocusListeners()) {
			to.addFocusListener(l);
		}
	}

	/** The canvas: one texture the frame goes into, and one quad it is drawn on. */
	static final class Canvas extends AWTGLCanvas {

		private static final String VERTEX = "#version 330 core\n"
			+ "uniform vec4 rect;\n"                       // x, y, w, h in window pixels, y down
			+ "uniform vec2 window;\n"
			+ "out vec2 uv;\n"
			+ "void main() {\n"
			+ "  vec2 corner = vec2(gl_VertexID & 1, gl_VertexID >> 1);\n"
			+ "  vec2 at = rect.xy + corner * rect.zw;\n"
			+ "  gl_Position = vec4(at.x / window.x * 2.0 - 1.0, 1.0 - at.y / window.y * 2.0, 0.0, 1.0);\n"
			+ "  uv = corner;\n"
			+ "}\n";

		private static final String FRAGMENT = "#version 330 core\n"
			+ "uniform sampler2D frame;\n"
			+ "in vec2 uv;\n"
			+ "out vec4 colour;\n"
			+ "void main() {\n"
			+ "  vec4 t = texture(frame, uv);\n"             // the client's 0xRRGGBB ints, read as BGRA bytes
			// The top byte is how much of the GPU's scene shows through (Pix2D.seeThrough): 0 for
			// everything the client drew, 255 for GpuHost.HOLE, between for a translucent panel or
			// line drawn over the scene - whose colour is then its own share alone, so the blend
			// (ONE, SRC_ALPHA) adds the scene's share to it.
			+ "  if (t.a > 0.998) discard;\n"
			+ "  colour = t.bgra;\n"
			+ "}\n";

		final GpuScene scene = new GpuScene();

		private int program;
		private int texture;
		private int vao;
		private int texW;
		private int texH;
		private IntBuffer upload;
		/** What the render() under way draws. Render thread. */
		volatile Shot current;
		volatile GpuScene.Frame currentScene;

		int samplesGiven() {
			return this.effective == null ? 0 : this.effective.samples;
		}

		Canvas(GLData data) {
			super(data);
		}

		public void initGL() {
			GL.createCapabilities();
			this.program = program(VERTEX, FRAGMENT);
			this.texture = glGenTextures();
			this.vao = glGenVertexArrays();                // core profile draws nothing without one bound
			this.scene.init();
		}

		static int program(String vertex, String fragment) {
			int p = glCreateProgram();
			glAttachShader(p, shader(GL_VERTEX_SHADER, vertex));
			glAttachShader(p, shader(GL_FRAGMENT_SHADER, fragment));
			glLinkProgram(p);
			if (glGetProgrami(p, GL_LINK_STATUS) == 0) {
				throw new IllegalStateException(glGetProgramInfoLog(p));
			}
			return p;
		}

		/**
		 * For the live harness only, set by reflection: the next frame waits this long first, as a
		 * driver that stopped answering would. Nothing in the client sets it.
		 */
		static volatile long stallForTest;

		public void paintGL() {
			long stall = stallForTest;
			if (stall > 0) {
				stallForTest = 0;
				try {
					Thread.sleep(stall);
				} catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
				}
			}
			int fw = this.getFramebufferWidth();
			int fh = this.getFramebufferHeight();
			glViewport(0, 0, fw, fh);
			glClearColor(0f, 0f, 0f, 1f);
			glClear(GL_COLOR_BUFFER_BIT);
			Shot shot = this.current;
			if (shot == null) {
				return;
			}
			int[] px = shot.pixels;
			int width = shot.width, height = shot.height, dx = shot.dx, dy = shot.dy, dw = shot.dw, dh = shot.dh;
			// The window may be drawn at a different size than AWT reports it (HiDPI), so the
			// rectangle is scaled from AWT's size to the framebuffer's.
			float sx = fw / (float) Math.max(1, this.getWidth());
			float sy = fh / (float) Math.max(1, this.getHeight());
			// THE SCENE FIRST, where the viewport lands on the screen: the frame is drawn at (dx, dy)
			// scaled by dw / width, and the viewport sits at (vpX, vpY) inside the frame.
			GpuScene.Frame sf = this.currentScene;
			if (sf != null && px != null && width > 0 && height > 0) {
				float kx = dw / (float) width;
				float ky = dh / (float) height;
				int x = Math.round((dx + sf.vpX * kx) * sx);
				int y = Math.round((dy + sf.vpY * ky) * sy);
				int w = Math.round(sf.vpW * kx * sx);
				int h = Math.round(sf.vpH * ky * sy);
				this.scene.draw(sf, x, y, w, h, fh);
				glViewport(0, 0, fw, fh);
			}
			if (px != null && width > 0 && height > 0) {
				glActiveTexture(GL_TEXTURE0);
				glBindTexture(GL_TEXTURE_2D, this.texture);
				int n = width * height;
				if (this.upload == null || this.upload.capacity() < n) {
					this.upload = BufferUtils.createIntBuffer(n);
				}
				this.upload.clear();
				this.upload.put(px, 0, n).flip();
				if (this.texW != width || this.texH != height) {
					this.texW = width;
					this.texH = height;
					glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, this.upload);
				} else {
					glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, this.upload);
				}
				int filter = shot.smooth && (dw != width || dh != height) ? GL_LINEAR : GL_NEAREST;
				glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter);
				glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter);
				glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
				glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
				glUseProgram(this.program);
				glUniform4f(glGetUniformLocation(this.program, "rect"), dx * sx, dy * sy, dw * sx, dh * sy);
				glUniform2f(glGetUniformLocation(this.program, "window"), fw, fh);
				glUniform1i(glGetUniformLocation(this.program, "frame"), 0);
				glBindVertexArray(this.vao);
				glEnable(GL_BLEND);
				glBlendFunc(GL_ONE, GL_SRC_ALPHA);
				glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
				glDisable(GL_BLEND);
			}
			this.swapBuffers();
		}

		/** AWT's repaints are the render thread's job; see the class note. */
		public void paint(Graphics g) {
		}

		public void update(Graphics g) {
		}

		static int shader(int type, String source) {
			int s = glCreateShader(type);
			glShaderSource(s, source);
			glCompileShader(s);
			if (glGetShaderi(s, GL_COMPILE_STATUS) == 0) {
				throw new IllegalStateException(glGetShaderInfoLog(s));
			}
			return s;
		}
	}
}
