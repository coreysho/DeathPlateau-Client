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
 * WHAT IT DOES: hands the finished frame to a presenter instead of drawing it on the window, and -
 * when the presenter is also a SceneHook - hands it the 3D scene as World3D.draw left it, after
 * which the client fills the viewport with HOLE so the GPU's picture shows through everything the
 * client then draws over the scene (names, hitsplats, the interface). On those frames World3D.draw
 * runs pick-only (Pix3D.pickOnly): menus and clicks, no pixels.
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

	/**
	 * Takes the 3D scene each frame (phase 3). Called on the game thread straight after World3D.draw,
	 * before World3D.clearLocChanges takes the frame's players, NPCs and projectiles back out, so
	 * scene.field1021[0 .. field1020) still lists them. Returns whether it will draw the scene this
	 * frame; true and the client fills the viewport buffer with HOLE.
	 */
	public interface SceneHook {

		/**
		 * The viewport is vpW x vpH and sits at (vpX, vpY) in the frame the presenter is handed;
		 * zoom, centreX and centreY are Pix3D's for it. topLevel is World3D.draw's own argument.
		 */
		boolean sceneDrawn(jagex2.dash3d.World3D scene, int camX, int camY, int camZ, int yaw, int pitch, int topLevel,
			int reach, int zoom, int centreX, int centreY, int vpX, int vpY, int vpW, int vpH);

		/**
		 * Asked just before World3D.draw (phase 4): whether sceneDrawn will return true this frame.
		 * True and the software renderer only picks - works out menus and clicks - and paints
		 * nothing. Getting it wrong costs one black viewport, never a wrong click.
		 */
		boolean drawsScene();
	}

	/**
	 * A pixel the client never draws itself: every colour it writes has a zero top byte. Where the
	 * presenter finds this, it shows the GPU's scene instead. The top byte is how much of the scene
	 * shows through, and a translucent draw over a HOLE leaves a share of it (Pix2D.seeThrough), so
	 * a panel over the scene is a panel over the scene and not over black.
	 */
	public static final int HOLE = 0xFF000000;

	static volatile Presenter presenter;
	static volatile Client client;
	/**
	 * Why GpuHost last let go of a presenter, when it was the game thread's half that threw - the
	 * scene's preparation, or the hand-over. The render thread keeps its own (GpuPresenter.failed);
	 * without this one the plugin could only say "drawing stopped", with the reason in dev-client.log
	 * alone (a player's report, 30 Nov 2026: three times, no reason).
	 */
	static volatile Throwable lastFailure;

	private GpuHost() {
	}

	public static void install(Presenter p) {
		lastFailure = null;
		presenter = p;
	}

	/** Why the last presenter was let go by GpuHost itself, or null. */
	public static Throwable lastFailure() {
		return lastFailure;
	}

	/** A presenter that threw is a presenter that is gone: back to software, and why, kept and logged. */
	private static void fail(String what, Throwable error) {
		lastFailure = error;
		presenter = null;
		DevLog.log("GPU", what, error);
	}

	public static void uninstall(Presenter p) {
		if (presenter == p) {
			presenter = null;
		}
	}

	public static boolean installed() {
		return presenter != null;
	}

	/** The world tile the scene's south-west corner is, x (east-west); 0 before the client exists. */
	public static int sceneBaseX() {
		Client c = client;
		return c == null ? 0 : c.sceneBaseTileX;
	}

	/** The world tile the scene's south-west corner is, z (north-south); 0 before the client exists. */
	public static int sceneBaseZ() {
		Client c = client;
		return c == null ? 0 : c.sceneBaseTileZ;
	}

	/** The draw-only scene round the game's (FarScene), or null: game thread. */
	public static jagex2.dash3d.World3D farScene() {
		Client c = client;
		return c == null || c.farScene == null ? null : c.farScene.scene();
	}

	/** Counts far scenes built, so the GPU knows a new one from the old. */
	public static int farVersion() {
		Client c = client;
		return c == null || c.farScene == null ? -1 : c.farScene.version();
	}

	/** Tiles the far scene reaches past the game's on each side; 0 with none. */
	public static int farMargin() {
		Client c = client;
		return c == null || c.farScene == null || c.farScene.scene() == null ? 0 : c.farScene.margin();
	}

	/** Asks for the far scene this many tiles past the game's (0 off). */
	public static void setExtendedView(int tiles) {
		FarScene.want(tiles);
	}

	/** Whether this Java has the memory for the far scene. */
	public static boolean roomForExtendedView() {
		return FarScene.roomFor();
	}

	/** The draw distance in tiles: the one setting F9, the Display page and the GPU plugin all show. */
	public static int drawDistance() {
		return DisplaySettings.drawDistance();
	}

	/** Sets it as F9 does, scene and all; on the game thread. Before the client exists, just the setting. */
	public static void setDrawDistance(int tiles) {
		Client c = client;
		if (c != null) {
			c.setDrawDistance(tiles);
		} else {
			DisplaySettings.setDrawDistance(tiles);
		}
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

	/**
	 * Whether the game is logged in and drawing the world - and handing its frames over. Not while a
	 * full-screen interface is open: the welcome screen after a login is one, and Client.drawGame draws
	 * those straight to the window and returns before any frame is handed over, so a GPU canvas left up
	 * kept the last frame it had over it ("Loading - please wait", the owner, 30 Nov 2026).
	 */
	public static boolean ingame() {
		Client c = client;
		return c != null && c.ingame && c.fullscreenInterfaceId0 == -1;
	}

	/**
	 * Whether this is the browser build, where there is no OpenGL to load: CheerpJ runs this same jar
	 * and is told where to keep its cache and its websocket by these two properties, which a desktop
	 * client never sets.
	 */
	public static boolean isBrowser() {
		return System.getProperty("lostcity.cachedir") != null || System.getProperty("lostcity.ws") != null;
	}

	/** Called before World3D.draw; true when the software renderer need only pick this frame. */
	static boolean drawsScene() {
		Presenter p = presenter;
		if (!(p instanceof SceneHook)) {
			return false;
		}
		try {
			return ((SceneHook) p).drawsScene();
		} catch (Throwable error) {
			fail("the GPU scene failed, back to software drawing", error);
			return false;
		}
	}

	/** Called after World3D.draw; true when the viewport is to be filled with HOLE. */
	static boolean sceneDrawn(jagex2.dash3d.World3D scene, int camX, int camY, int camZ, int yaw, int pitch, int topLevel,
		int reach, int zoom, int centreX, int centreY, int vpX, int vpY, int vpW, int vpH) {
		Presenter p = presenter;
		if (!(p instanceof SceneHook) || scene == null) {
			return false;
		}
		try {
			return ((SceneHook) p).sceneDrawn(scene, camX, camY, camZ, yaw, pitch, topLevel, reach, zoom, centreX, centreY,
				vpX, vpY, vpW, vpH);
		} catch (Throwable error) {
			fail("the GPU scene failed, back to software drawing", error);
			return false;
		}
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
			fail("the frame presenter failed, back to software drawing", error);
			return false;
		}
	}
}
