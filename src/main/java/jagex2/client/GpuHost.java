package jagex2.client;

/**
 * Where the GPU plugin (DeathPlateau-Bugs#131) plugs into the client - and the only place it does.
 *
 * NOT PART OF THE PLUGIN API. That API is a published contract third-party jars compile against;
 * this is a seam for one built-in plugin whose code lives in src/gpu/java, the only part of the
 * client that touches LWJGL. Nothing in src/main/java imports LWJGL, so the client core, every test
 * runner that compiles it with plain javac, and a client whose GPU plugin failed to load all work
 * exactly as before.
 *
 * WHAT IT DOES TODAY: hands the finished frame to a presenter instead of drawing it on the window.
 * With no presenter installed - the default, and every frame of every session unless a player turns
 * the GPU plugin on - every method here is a no-op and the client draws as it always has.
 */
public final class GpuHost {

	/** Puts a finished frame on the screen. Called on the game thread, once a frame. */
	public interface Presenter {

		/**
		 * The frame is `width` x `height` pixels of `pixels` (0xRRGGBB, row by row) and belongs at
		 * (dx, dy) on a window `windowW` x `windowH`, drawn `dw` x `dh` - bigger than the frame when
		 * the player has the game scaled or stretched. `smooth` is DisplaySettings.smoothScale.
		 * Returns whether it was presented; false and the client draws it itself, as it would have.
		 */
		boolean present(int[] pixels, int width, int height, int dx, int dy, int dw, int dh, int windowW, int windowH,
			boolean smooth);
	}

	static volatile Presenter presenter;
	static volatile Client client;

	private GpuHost() {
	}

	public static void install(Presenter p) {
		presenter = p;
	}

	public static void uninstall(Presenter p) {
		if (presenter == p) {
			presenter = null;
		}
	}

	public static boolean installed() {
		return presenter != null;
	}

	/** The AWT component the game draws on and takes its mouse and keys from, or null before startup. */
	public static java.awt.Container gameComponent() {
		Client c = client;
		if (c == null) {
			return null;
		}
		java.awt.Component base = c.getBaseComponent();
		return base instanceof java.awt.Container ? (java.awt.Container) base : null;
	}

	/** Whether the game is logged in and drawing the world. */
	public static boolean ingame() {
		Client c = client;
		return c != null && c.ingame;
	}

	/**
	 * Whether this is the browser build, where there is no OpenGL to load: CheerpJ runs this same jar
	 * and is told where to keep its cache and its websocket by these two properties, which a desktop
	 * client never sets.
	 */
	public static boolean isBrowser() {
		return System.getProperty("lostcity.cachedir") != null || System.getProperty("lostcity.ws") != null;
	}

	/** Called from the presenting paths; false when there is nobody to hand the frame to. */
	static boolean present(int[] pixels, int width, int height, int dx, int dy, int dw, int dh, int windowW, int windowH) {
		Presenter p = presenter;
		if (p == null || pixels == null) {
			return false;
		}
		try {
			return p.present(pixels, width, height, dx, dy, dw, dh, windowW, windowH, DisplaySettings.smoothScale());
		} catch (Throwable error) {
			// A presenter that throws is a presenter that is gone: draw in software from now on
			// rather than throwing out of the game loop every frame.
			presenter = null;
			DevLog.log("GPU", "the frame presenter failed, back to software drawing", error);
			return false;
		}
	}
}
