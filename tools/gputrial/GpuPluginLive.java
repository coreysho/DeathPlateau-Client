// THE GPU PLUGIN IN A REAL WINDOW (DeathPlateau-Bugs#131): the client in an AWT frame, logged in to a
// local engine, with the built-in GPU plugin switched on - then what is actually on the screen,
// captured with java.awt.Robot, compared with the frame the client assembled and handed over.
//
// Built on CourseCam, which logs a client in and drives it; the one difference is that this client
// is put in a visible Frame first, because an OpenGL canvas needs a real window to live in. CourseCam
// still captures the client's software blits into a BufferedImage, but with the GPU plugin on there
// are none for the game - the assembled frame goes to the plugin - so the frame compared against is
// the client's own: frameBuffer in the fixed layout, the viewport buffer in the resizable ones.
//
// Driven by tools/gputrial/run_gpuplugin_live.py.
import java.awt.BorderLayout;
import java.awt.Frame;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.net.InetAddress;

import javax.imageio.ImageIO;

import jagex2.client.Client;
import jagex2.client.GpuHost;
import jagex2.client.plugin.PluginManager;
import jagex2.dash3d.Model;
import jagex2.dash3d.World3D;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix3D;
import sign.signlink;

public class GpuPluginLive extends CourseCam {

	static Frame window;

	// HOW LONG THE SCENE TAKES ON THE GAME THREAD: from getTopLevel, called just before World3D.draw,
	// to draw2DEntityElements, called just after the GPU hook - so World3D.draw plus, with the
	// plugin on, the GPU scene's prepare. Summed over a window of frames, then reset.
	static long sceneNs;
	static int sceneFrames;
	static long sceneStart;

	public int getTopLevel() {
		int top = super.getTopLevel();
		if (twinFrames > 0) {
			twinFrames--;
			twin(top);
		}
		sceneStart = System.nanoTime();
		return top;
	}

	// THE SAME FRAME, PAINTED AND PICK-ONLY. Called just before the client's own World3D.draw, with
	// this frame's players and NPCs already in the scene: the scene is drawn twice here at the same
	// camera and mouse, once painting and once with Pix3D.pickOnly, and what each picked - the menu's
	// models (Model.field1256) and the tile (World3D.clickTileX/Z) - is compared. Nothing walks or
	// animates between the two, so they must agree exactly; the client's own draw then runs as ever.
	static volatile boolean seeThroughBox;
	static volatile int twinFrames;
	static int twins;
	static int twinsSame;
	static int twinsWithModels;
	static String twinFirstDiff;

	void twin(int top) {
		World3D sc = this.scene;
		if (sc == null) {
			return;
		}
		boolean armed = World3D.field1044;
		int armX = World3D.field1045, armY = World3D.field1046, tileX = World3D.clickTileX, tileZ = World3D.clickTileZ;
		int zoom = Pix3D.zoom;
		Pix3D.zoom = layoutInt("zoom");
		String[] picked = new String[2];
		for (int pass = 0; pass < 2; pass++) {
			Model.checkHover = true;
			Model.pickedCount = 0;
			Model.mouseX = this.mouseX - layoutInt("vpX");
			Model.mouseY = this.mouseY - layoutInt("vpY");
			sc.method312(Model.mouseX, Model.mouseY);
			Pix3D.pickOnly = pass == 1;
			try {
				sc.draw(this.cameraX, top, this.cameraY, this.cameraZ, this.cameraYaw, this.cameraPitch);
			} finally {
				Pix3D.pickOnly = false;
			}
			StringBuilder b = new StringBuilder("tile " + World3D.clickTileX + "," + World3D.clickTileZ + " models");
			for (int i = 0; i < Model.pickedCount; i++) {
				b.append(' ').append(Model.field1256[i]);
			}
			picked[pass] = b.toString();
			if (pass == 0 && Model.pickedCount > 0) {
				twinsWithModels++;
			}
		}
		twins++;
		if (picked[0].equals(picked[1])) {
			twinsSame++;
		} else if (twinFirstDiff == null) {
			twinFirstDiff = "painted: " + picked[0] + "; pick-only: " + picked[1];
		}
		Pix3D.zoom = zoom;
		Model.pickedCount = 0;
		World3D.clickTileX = tileX;
		World3D.clickTileZ = tileZ;
		World3D.field1044 = armed;
		World3D.field1045 = armX;
		World3D.field1046 = armY;
	}

	public void draw2DEntityElements() {
		if (seeThroughBox) {
			// What a plugin's info panel or a translucent interface does: a box blended over the
			// viewport, after the client has left the viewport to the GPU (HOLE).
			Pix2D.fillRectTrans(0x203048, 40, 220, 120, 100, 40);
		}
		if (sceneStart != 0) {
			sceneNs += System.nanoTime() - sceneStart;
			sceneFrames++;
			sceneStart = 0;
		}
		super.draw2DEntityElements();
	}

	/** The scene's average time over the next n frames, in milliseconds. */
	static double sceneMs(int n) throws Exception {
		synchronized (LOCK) {
			sceneNs = 0;
			sceneFrames = 0;
		}
		waitFrames(n);
		synchronized (LOCK) {
			return sceneFrames == 0 ? -1 : sceneNs / 1e6 / sceneFrames;
		}
	}

	/**
	 * PHASE 5'S SETTINGS, set the way the config panel sets them - by writing the plugin's fields -
	 * at 52 tiles with the camera on the horizon. Fog darkens the far edge; anti-aliasing makes a new
	 * context and the scene is still drawn; V-sync, which this virtual display cannot do, is refused
	 * and the plugin carries on without it.
	 */
	static void settings() throws Exception {
		Object plugin = gpuPlugin();
		double clear = farBrightness();
		set(plugin, "fogDepth", Integer.valueOf(15));
		waitFrames(10);
		double fogged = farBrightness();
		ImageIO.write(screen(), "png", new File(out, "far-fog-screen.png"));
		check(String.format("fog darkens the far edge of the world (%.1f -> %.1f)", clear, fogged), fogged < clear * 0.8, "");
		set(plugin, "fogDepth", Integer.valueOf(0));

		set(plugin, "antiAliasing", "4x");
		waitFrames(30);
		Object p = field(plugin, "presenter");
		boolean drawn = p != null && GpuHost.installed();
		int samples = p == null ? -1 : (Integer) field(p, "samples");
		Object refused = field(plugin, "refusedSamples");
		check("anti-aliasing makes a new context and the GPU carries on (asked 4x, " + (samples == 4 ? "got it"
			: "refused, " + refused + " noted") + ")", drawn && (samples == 4 || Integer.valueOf(4).equals(refused)), "");
		compare("anti-aliased");
		set(plugin, "antiAliasing", "Off");
		waitFrames(30);

		set(plugin, "vsync", Boolean.TRUE);
		waitFrames(30);
		p = field(plugin, "presenter");
		boolean vsyncOn = p != null && (Boolean) field(p, "vsync");
		check("V-sync on a display without it is refused and the GPU carries on (" + (vsyncOn ? "allowed here" : "refused") + ")",
			p != null && GpuHost.installed(), "");
		int frames0 = frames;
		waitFrames(20);
		check("and the game keeps drawing", frames > frames0, "");
		set(plugin, "vsync", Boolean.FALSE);
		waitFrames(30);

		// FRAME TIMINGS: the panel is drawn over the scene, and its numbers are this run's.
		set(plugin, "frameTimings", Boolean.TRUE);
		waitFrames(60);
		int[] frame;
		synchronized (LOCK) {
			frame = ((int[]) get("frameBuffer")).clone();
		}
		int covered = 0;
		for (int y = 14; y < 40; y++) {
			for (int x = 14; x < 120; x++) {
				covered += frame[y * 765 + x] != GpuHost.HOLE ? 1 : 0;
			}
		}
		Object timings = field(field(plugin, "presenter"), "timings");
		java.lang.reflect.Method summary = timings.getClass().getDeclaredMethod("summary");
		summary.setAccessible(true);
		double[] t = (double[]) summary.invoke(timings);
		ImageIO.write(screen(), "png", new File(out, "frame-timings-screen.png"));
		check("Show frame timings draws its panel over the scene (" + covered + " of 2756 pixels)", covered > 2000, "");
		check(t == null ? "and has numbers" : String.format("and its numbers are this run's: %.0f frames a second, gap %.1f ms"
			+ " (worst %.1f), on screen %.1f ms (worst %.1f)", t[0], t[1], t[2], t[3], t[4]), t != null && t[0] > 1 && t[0] < 200, "");
		set(plugin, "frameTimings", Boolean.FALSE);

		// FRAME PACING: the game loop keeps its 50 a second however long the GPU takes over a frame,
		// because the frame is drawn on the render thread. Here - software OpenGL, 52 tiles - the GPU
		// is slower than that, which is the case this is for: before the render thread, the game's
		// own loop ran at the GPU's pace.
		int loops0 = frames;
		Object presenter = field(plugin, "presenter");
		Object tim = field(presenter, "timings");
		long t0 = System.nanoTime();
		Thread.sleep(3000);
		double secs = (System.nanoTime() - t0) / 1e9;
		int loops = frames - loops0;
		double[] after = (double[]) summary.invoke(tim);
		double shown = after == null ? 0 : after[0];
		check(String.format("the game loop keeps its pace while the GPU lags behind it (%.0f loops a second, %.0f frames"
			+ " a second on the screen, %s dropped)", loops / secs, shown, field(presenter, "dropped")), loops / secs > 40, "");
	}

	/** The mean brightness of the top fifth of the viewport: with the camera on the horizon, the far tiles. */
	static double farBrightness() throws Exception {
		BufferedImage shot = screen();
		long sum = 0;
		int n = 0;
		for (int y = 8; y < 8 + 330 / 5; y++) {
			for (int x = 8; x < 508; x += 2) {
				int c = shot.getRGB(x, y);
				sum += (c >> 16 & 255) + (c >> 8 & 255) + (c & 255);
				n++;
			}
		}
		return n == 0 ? 0 : sum / (double) n;
	}

	static Object gpuPlugin() throws Exception {
		for (PluginManager.Entry e : ((PluginManager) get("plugins")).getPlugins()) {
			if (e.key.equals("gpu")) {
				java.lang.reflect.Field pf = PluginManager.Entry.class.getDeclaredField("plugin");
				pf.setAccessible(true);
				return pf.get(e);
			}
		}
		return null;
	}

	static void set(Object on, String name, Object value) throws Exception {
		java.lang.reflect.Field f = on.getClass().getDeclaredField(name);
		f.setAccessible(true);
		f.set(on, value);
	}

	/**
	 * THE RENDER THREAD UNDER LOAD (phase 5). Everything that changes what it is handed, while it is
	 * drawing: whole new regions (every chunk built again), layouts, settings that make a new context,
	 * the draw distance, and the plugin switched off and on - and at the end it is still drawing, it
	 * never stopped, and no render thread is left behind from the presenters that went.
	 */
	static int soakSamples;
	static int soakBlack;

	static void soak(final PluginManager pm, final PluginManager.Entry entry) throws Exception {
		int[][] places = { { 3222, 3218 }, { 3093, 3493 }, { 2964, 3380 }, { 3213, 3428 } };
		int hops = 0;
		for (int round = 0; round < 2; round++) {
			for (int[] at : places) {
				command("::tele " + teleArg(at[0], at[1], 0));
				// Watched frame by frame across the region load: the world never goes black.
				for (int k = 0; k < 20; k++) {
					waitFrames(1);
					BufferedImage sh = screen();
					int dark = 0, seen = 0;
					for (int y = 60; y < 300; y += 6) {
						for (int x = 60; x < 460; x += 6) {
							seen++;
							dark += (sh.getRGB(x, y) & 0xFFFFFF) < 0x080808 ? 1 : 0;
						}
					}
					soakSamples++;
					if (dark > seen * 0.9) {
						soakBlack++;
						if (soakBlack == 1) {
							ImageIO.write(sh, "png", new File(out, "soak-black-frame.png"));
						}
					}
				}
				waitFrames(20);
				hops++;
				Object plugin = gpuPlugin();
				set(plugin, "fogDepth", Integer.valueOf(hops % 3 == 0 ? 10 : 0));
				set(plugin, "antiAliasing", hops % 2 == 0 ? "2x" : "Off");
				distance(hops % 2 == 0 ? 52 : 25);
				call("setDisplayMode", Integer.valueOf(hops % 3));
				waitFrames(30);
			}
			// OFF AND ON: a presenter goes, a new one comes.
			pm.invokeOnClientThread(new Runnable() {

				public void run() {
					pm.setEnabled(entry, false);
				}
			});
			waitFrames(20);
			pm.invokeOnClientThread(new Runnable() {

				public void run() {
					pm.setEnabled(entry, true);
				}
			});
			waitFrames(40);
		}
		call("setDisplayMode", Integer.valueOf(0));
		distance(25);
		waitFrames(40);
		Object plugin = gpuPlugin();
		set(plugin, "antiAliasing", "Off");
		set(plugin, "fogDepth", Integer.valueOf(0));
		waitFrames(30);
		Object presenter = field(plugin, "presenter");
		Object failed = presenter == null ? null : field(presenter, "failed");
		int renderThreads = 0;
		for (Thread t : Thread.getAllStackTraces().keySet()) {
			if (t.getName().equals("GPU render") && t.isAlive()) {
				renderThreads++;
			}
		}
		check("after " + hops + " region changes, layout and setting changes and two restarts the GPU is still drawing ("
			+ (presenter != null && GpuHost.installed() ? "it is" : "it is not") + (failed == null ? "" : ", stopped: " + failed) + ")",
			presenter != null && GpuHost.installed() && failed == null, "");
		check("and exactly one render thread is running (" + renderThreads + ")", renderThreads == 1, "");
		check("and the world never flashed black across a region load (" + soakBlack + " of " + soakSamples + " frames)",
			soakBlack == 0, "");
		compare("after-soak");
		waitFrames(5);
		int[] frame;
		synchronized (LOCK) {
			frame = ((int[]) get("frameBuffer")).clone();
		}
		BufferedImage shown = screen();
		ImageIO.write(shown, "png", new File(out, "after-soak-screen.png"));
		int holes = 0, lit = 0;
		for (int i = 0; i < frame.length; i++) {
			if (frame[i] == GpuHost.HOLE) {
				holes++;
				lit += (shown.getRGB(i % 765, i / 765) & 0xFFFFFF) != 0 ? 1 : 0;
			}
		}
		check("and the scene is drawn, not left black (" + lit + " of " + holes + " pixels lit)", holes > 100000 && lit > holes / 2, "");
	}

	/**
	 * THE PLUGIN AS A NEW PLAYER HAS IT. Plugins keep their on/off and their settings in the client's
	 * cache folder, which every run shares - a run that ended (or crashed) with the GPU plugin on
	 * started the next with it on, and that run's "software" reference picture was the GPU's. The GPU
	 * plugin's lines go before the client starts; every other plugin's stay as they are.
	 */
	static void forgetGpuSettings() throws Exception {
		String dir = signlink.findcachedir();
		File store = dir == null ? null : new File(dir, "plugins.dat");
		if (store == null) {
			return;
		}
		if (!store.isFile()) {
			store.getParentFile().mkdirs();
			store.createNewFile();
		}
		java.util.List<String> keep = new java.util.ArrayList<String>();
		for (String line : java.nio.file.Files.readAllLines(store.toPath(), java.nio.charset.StandardCharsets.ISO_8859_1)) {
			if (!line.startsWith("gpu.")) {
				keep.add(line);
			}
		}
		if (Boolean.getBoolean("gpu.startOn")) {
			keep.add("gpu.enabled=1");                      // saved on: it starts with the client
		}
		java.nio.file.Files.write(store.toPath(), keep, java.nio.charset.StandardCharsets.ISO_8859_1);
	}

	/**
	 * LOGGING OUT WITH THE PLUGIN ON (the owner, 30 Nov 2026: "the client freezes when trying to
	 * logout"). The canvas hides for the title screen while the render thread may be mid-frame; the
	 * title screen must keep drawing, and logging back in must bring the GPU's picture back.
	 */
	static void logoutAndBack(PluginManager pm) throws Exception {
		Object plugin = gpuPlugin();
		set(plugin, "vsync", Boolean.TRUE);                 // the owner had it on; refused here, but asked
		// IN A RESIZABLE LAYOUT, as the owner was: there the title screen is drawn straight to the window
		// and never handed to the presenter, so nothing that waits for a present() hides the canvas.
		call("setDisplayMode", Integer.valueOf(1));
		waitFrames(60);
		pm.invokeOnClientThread(new Runnable() {

			public void run() {
				app.logout();
			}
		});
		int before = frames;
		long t0 = System.currentTimeMillis();
		while (frames - before < 50 && System.currentTimeMillis() - t0 < 20000) {
			Thread.sleep(50);
		}
		check("logging out with the plugin on, the client keeps drawing (" + (frames - before) + " frames in "
			+ (System.currentTimeMillis() - t0) + " ms)", frames - before >= 50, "");
		Object presenter = field(plugin, "presenter");
		Object canvas = presenter == null ? null : field(presenter, "canvas");
		boolean hidden = canvas != null && !((java.awt.Component) canvas).isVisible();
		check("and the GPU's canvas steps aside for the title screen", hidden, "");
		ImageIO.write(screen(), "png", new File(out, "logged-out-screen.png"));

		call("setDisplayMode", Integer.valueOf(0));
		waitFrames(30);
		logIn(765, 503);
		waitFrames(80);
		BufferedImage shown = screen();
		ImageIO.write(shown, "png", new File(out, "logged-back-in-screen.png"));
		int[] frame;
		synchronized (LOCK) {
			frame = ((int[]) get("frameBuffer")).clone();
		}
		int holes = 0, lit = 0;
		for (int i = 0; i < frame.length; i++) {
			if (frame[i] == GpuHost.HOLE) {
				holes++;
				lit += (shown.getRGB(i % 765, i / 765) & 0xFFFFFF) != 0 ? 1 : 0;
			}
		}
		check("logging back in, the GPU draws the scene again (" + lit + " of " + holes + " pixels lit)", holes > 100000
			&& lit > holes / 2, "");
		set(plugin, "vsync", Boolean.FALSE);
		waitFrames(30);
	}

	/**
	 * STARTED WITH THE PLUGIN ALREADY ON (the owner, 30 Nov 2026: "starting client with gpu leaves it
	 * loading please wait"). The plugin started with the client, before any login; after logging in
	 * the region must finish loading and the GPU must draw it, in each layout.
	 */
	static void startedOn() throws Exception {
		check("the GPU plugin started with the client", GpuHost.installed(), "");
		for (int mode = 0; mode < 3; mode++) {
			call("setDisplayMode", Integer.valueOf(mode));
			int before = frames;
			long t0 = System.currentTimeMillis();
			while (geti("sceneState") != 2 && System.currentTimeMillis() - t0 < 30000) {
				Thread.sleep(100);
			}
			waitFrames(60);
			BufferedImage shown = screen();
			ImageIO.write(shown, "png", new File(out, "started-on-" + mode + ".png"));
			int[] vp;
			int vw, ox, oy;
			synchronized (LOCK) {
				Object area = Boolean.TRUE.equals(layoutField("resizable")) ? get("areaViewport") : null;
				if (area != null) {
					vp = ((int[]) field(area, "data")).clone();
					vw = (Integer) field(area, "width");
					ox = layoutInt("vpScreenX");
					oy = layoutInt("vpScreenY");
				} else {
					vp = ((int[]) get("frameBuffer")).clone();
					vw = 765;
					ox = (Integer) get("scalePadX");
					oy = (Integer) get("scalePadY");
				}
			}
			int holes = 0, lit = 0;
			for (int i = 0; i < vp.length; i++) {
				if (vp[i] == GpuHost.HOLE) {
					holes++;
					int x = i % vw + ox, y = i / vw + oy;
					if (x < shown.getWidth() && y < shown.getHeight()) {
						lit += (shown.getRGB(x, y) & 0xFFFFFF) != 0 ? 1 : 0;
					}
				}
			}
			check("layout " + mode + ": the region finishes loading (sceneState " + geti("sceneState") + ") and the game runs ("
				+ (frames - before) + " frames)", geti("sceneState") == 2 && frames - before > 50, "");
			check("layout " + mode + ": and the GPU draws it (" + lit + " of " + holes + " pixels lit)", holes > 50000 && lit > holes / 2, "");
		}
		say(ok + " ok, " + bad + " FAIL");
		log.close();
	}

	/**
	 * A DRIVER THAT STOPS ANSWERING: the render thread stuck in one frame for 20 seconds. The game
	 * must keep running throughout, go back to drawing in software within a few seconds, and say so -
	 * not sit for ever behind the last frame the GPU finished.
	 */
	static void stuckDriver(final PluginManager pm, final PluginManager.Entry entry) throws Exception {
		Class<?> canvasClass = Class.forName("jagex2.client.plugin.builtin.GpuPresenter$Canvas");
		java.lang.reflect.Field stall = canvasClass.getDeclaredField("stallForTest");
		stall.setAccessible(true);
		stall.setLong(null, 20000L);
		int before = frames;
		long t0 = System.currentTimeMillis();
		while (GpuHost.installed() && System.currentTimeMillis() - t0 < 15000) {
			Thread.sleep(100);
		}
		long gaveUp = System.currentTimeMillis() - t0;
		waitFrames(40);
		Object plugin = gpuPlugin();
		Object presenter = field(plugin, "presenter");
		check("a render thread stuck in the driver is given up on (" + gaveUp + " ms), and the game kept running throughout ("
			+ (frames - before) + " frames)", !GpuHost.installed() && gaveUp < 10000 && frames - before > 100, "");
		check("and the plugin lets the canvas go, so the game is seen again", presenter == null, "");
		// What the client draws itself, without the plugin, goes to this harness's own image (see
		// CourseCam.acquireGraphics), not to the window: the viewport there must be the world again.
		waitFrames(20);
		BufferedImage drawn;
		synchronized (LOCK) {
			drawn = new BufferedImage(canvas.getWidth(), canvas.getHeight(), BufferedImage.TYPE_INT_RGB);
			drawn.getGraphics().drawImage(canvas, 0, 0, null);
		}
		ImageIO.write(drawn, "png", new File(out, "after-stuck-software.png"));
		int lit = 0, seen = 0;
		for (int y = 10; y < 330; y += 4) {
			for (int x = 10; x < 510; x += 4) {
				seen++;
				lit += (drawn.getRGB(x, y) & 0xFFFFFF) > 0x101010 ? 1 : 0;
			}
		}
		check("and the scene is drawn in software again (" + lit + " of " + seen + " viewport samples lit)", lit > seen * 0.8, "");
		Thread.sleep(21000);                                 // the stuck frame finishes; the thread ends
		pm.invokeOnClientThread(new Runnable() {

			public void run() {
				pm.setEnabled(entry, false);
			}
		});
		waitFrames(20);
		pm.invokeOnClientThread(new Runnable() {

			public void run() {
				pm.setEnabled(entry, true);
			}
		});
		waitFrames(60);
		check("and switching the plugin off and on brings the GPU back", GpuHost.installed(), "");
	}

	/**
	 * A LOOK AT ONE PLACE, both ways (-Dgpu.probe=x,z,level;x,z,level...): at each spot and four camera
	 * headings, the software picture, the GPU's, and where they differ - to find what flickers there.
	 * Writes probe-<n>-<yaw>-software.png, -gpu.png and -diff.png, and the share of the viewport that
	 * differs by more than 24/255.
	 */
	/**
	 * WHICH WAY THE GAME'S MODELS FACE (DeathPlateau-Bugs#146). The HD shader lights a face by its
	 * normal, (b - a) x (c - a) as Model.calculateNormals makes it; whether that points out of a real
	 * model or into it depends on how the game's models are wound, which a hand-built cube cannot say.
	 * Every Model standing in the scene: the share of its faces whose normal points away from its
	 * middle. Mostly out - the normal is right; mostly in - it must be turned round.
	 */
	static void facing() throws Exception {
		Class<?> gs = Class.forName("jagex2.client.plugin.builtin.GpuScene");
		java.lang.reflect.Method normals = gs.getDeclaredMethod("normals", Model.class, int[][].class);
		java.lang.reflect.Method faceNormal = gs.getDeclaredMethod("faceNormal", int.class);
		normals.setAccessible(true);
		faceNormal.setAccessible(true);
		long out = 0, in = 0;
		int models = 0;
		java.util.Set<Object> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Object, Boolean>());
		synchronized (LOCK) {
			World3D scene = (World3D) get("scene");
			for (int level = 0; level < 4; level++) {
				for (int x = 0; x < 104; x++) {
					for (int z = 0; z < 104; z++) {
						jagex2.dash3d.Square sq = scene.field1018[level][x][z];
						if (sq == null) {
							continue;
						}
						java.util.List<Object> sources = new java.util.ArrayList<Object>();
						if (sq.field1386 != null) {
							sources.add(sq.field1386.field1537);
						}
						for (int i = 0; i < sq.field1390; i++) {
							if (sq.field1391[i] != null) {
								sources.add(sq.field1391[i].field80);
							}
						}
						for (Object o : sources) {
							if (!(o instanceof Model) || !seen.add(o)) {
								continue;
							}
							Model m = (Model) o;
							if (m.field1195 < 4 || m.field1199 < 4) {
								continue;
							}
							int[][] v = new int[m.field1195][3];
							float cx = 0, cy = 0, cz = 0;
							for (int i = 0; i < m.field1195; i++) {
								v[i][0] = m.field1196[i];
								v[i][1] = m.field1197[i];
								v[i][2] = m.field1198[i];
								cx += v[i][0];
								cy += v[i][1];
								cz += v[i][2];
							}
							cx /= m.field1195;
							cy /= m.field1195;
							cz /= m.field1195;
							normals.invoke(null, m, v);
							for (int f = 0; f < m.field1199; f++) {
								float[] n = (float[]) faceNormal.invoke(null, f);
								int[] a = v[m.field1200[f]], b = v[m.field1201[f]], c = v[m.field1202[f]];
								float dx = (a[0] + b[0] + c[0]) / 3f - cx, dy = (a[1] + b[1] + c[1]) / 3f - cy, dz = (a[2] + b[2] + c[2]) / 3f - cz;
								float d = n[0] * dx + n[1] * dy + n[2] * dz;
								if (d > 0) {
									out++;
								} else if (d < 0) {
									in++;
								}
							}
							models++;
						}
					}
				}
			}
		}
		check(String.format("the game's models face out the way the HD light takes them: %d models, %.0f%% of their faces point out",
			models, 100.0 * out / Math.max(1, out + in)), models > 100 && out > (out + in) * 6 / 10, in + " point in");
	}

	/**
	 * HD (DeathPlateau-Bugs#146): the HD plugin on the GPU plugin's picture. The same view with GPU
	 * and with HD, and with HD's shadows off: HD really draws, the interface around the scene is the
	 * client's own to the pixel, nothing in the scene goes missing, it is about as bright as the game,
	 * shadows darken it, and HD off is plain GPU again.
	 */
	static void hd(final PluginManager pm) throws Exception {
		say("hd: the HD plugin");
		PluginManager.Entry hdEntry = null;
		for (PluginManager.Entry e : pm.getPlugins()) {
			if (e.key.equals("hd")) {
				hdEntry = e;
			}
		}
		check("the HD plugin is in the client, off by default", hdEntry != null && !hdEntry.isEnabled(), "");
		if (hdEntry == null) {
			return;
		}
		java.lang.reflect.Field pf = PluginManager.Entry.class.getDeclaredField("plugin");
		pf.setAccessible(true);
		Object hdPlugin = pf.get(hdEntry);
		call("setDisplayMode", Integer.valueOf(0));        // fixed, which the masks below are for
		waitFrames(60);
		command("::tele " + teleArg(3222, 3218, 0));
		waitFrames(120);
		pinCamera = true;
		waitFrames(30);
		BufferedImage gpu = screen();
		double gpuMs = sceneMs(60);
		int[] frame;
		synchronized (LOCK) {
			frame = ((int[]) get("frameBuffer")).clone();
		}

		setOn(pm, hdEntry, true);
		waitFrames(40);
		Object scene = field(field(field(gpuPlugin(), "presenter"), "canvas"), "scene");
		check("with HD on, the scene is drawn with the HD shader", Boolean.TRUE.equals(field(scene, "drewHd")), "");
		compare("hd");                                     // the interface, against the client's own frame
		BufferedImage lit = screen();
		double hdMs = sceneMs(60);
		ImageIO.write(gpu, "png", new File(out, "hd-gpu.png"));
		ImageIO.write(lit, "png", new File(out, "hd-on.png"));

		int w = Math.min(765, Math.min(gpu.getWidth(), lit.getWidth())), h = Math.min(503, Math.min(gpu.getHeight(), lit.getHeight()));
		long around = 0, same = 0, inside = 0, lost = 0;
		double gpuSum = 0, hdSum = 0;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int a = gpu.getRGB(x, y) & 0xFFFFFF, b = lit.getRGB(x, y) & 0xFFFFFF;
				if (frame[y * 765 + x] != GpuHost.HOLE) {
					around++;
					same += a == b ? 1 : 0;
					continue;
				}
				inside++;
				gpuSum += luma(a);
				hdSum += luma(b);
				if (luma(a) > 12 && luma(b) < 3) {
					lost++;                                 // drawn by GPU, black under HD
				}
			}
		}
		check(String.format("nothing in the scene goes missing under HD (%d of %d pixels drawn by GPU and black with HD)", lost, inside),
			lost < inside / 200, "");
		double ratio = hdSum / Math.max(1, gpuSum);
		check(String.format("HD is about as bright as the game (%.2fx)", ratio), ratio > 0.8 && ratio < 1.4, "");
		say(String.format("  the scene: %.1f ms a frame with GPU, %.1f ms with HD and its shadows (Medium)", gpuMs, hdMs));

		set(hdPlugin, "shadows", "Off");
		waitFrames(40);
		BufferedImage flat = screen();
		ImageIO.write(flat, "png", new File(out, "hd-noshadows.png"));
		long changed = 0;
		double flatSum = 0;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				if (frame[y * 765 + x] != GpuHost.HOLE) {
					continue;
				}
				int a = flat.getRGB(x, y) & 0xFFFFFF, b = lit.getRGB(x, y) & 0xFFFFFF;
				changed += Math.abs(luma(a) - luma(b)) > 6 ? 1 : 0;
				flatSum += luma(a);
			}
		}
		check(String.format("the sun's shadows change the picture (%.1f%% of the scene) and darken it (%.0f -> %.0f)",
			100.0 * changed / Math.max(1, inside), flatSum / Math.max(1, inside), hdSum / Math.max(1, inside)),
			changed > inside / 100 && hdSum < flatSum, "");
		set(hdPlugin, "shadows", "Medium");

		// THE SKY (phase 3): towards the horizon at the longest draw distance, past the world's edge
		// there is sky under HD - the colour the fog fades into - where GPU shows the black void.
		int pitchWas = pinPitch, zoomWas = pinZoom;
		pinPitch = 160;
		pinZoom = -1800;
		distance(52);
		waitFrames(40);
		BufferedImage far = screen();
		ImageIO.write(far, "png", new File(out, "hd-far.png"));
		int skyRgb = jagex2.client.plugin.PluginConfig.parseColour((String) field(hdPlugin, "skyColour"));
		long skyPixels = 0, black = 0, top = 0;
		for (int y = 4; y < 40; y++) {
			for (int x = 4; x < 512; x++) {
				int c = far.getRGB(x, y) & 0xFFFFFF;
				top++;
				int d = Math.max(Math.abs((c >> 16 & 255) - (skyRgb >> 16 & 255)),
					Math.max(Math.abs((c >> 8 & 255) - (skyRgb >> 8 & 255)), Math.abs((c & 255) - (skyRgb & 255))));
				skyPixels += d < 12 ? 1 : 0;
				black += luma(c) < 4 ? 1 : 0;
			}
		}
		check(String.format("past the world's edge is the sky, not the black void (top of the view: %.0f%% sky, %.1f%% black)",
			100.0 * skyPixels / top, 100.0 * black / top), skyPixels > top / 20 && black < top / 100, "");
		distance(25);
		pinPitch = pitchWas;
		pinZoom = zoomWas;
		waitFrames(20);
		facing();

		setOn(pm, hdEntry, false);
		waitFrames(40);
		check("HD off: the plain GPU shader again", Boolean.FALSE.equals(field(scene, "drewHd")), "");
		pinCamera = false;
	}

	/** The point lights the GPU scene found near the camera, by kind: what HD is lighting with. */
	static String lightsNear() throws Exception {
		Object scene = field(field(field(gpuPlugin(), "presenter"), "canvas"), "scene");
		Object[] chunks = (Object[]) field(scene, "chunks");
		java.util.Map<String, Integer> kinds = new java.util.TreeMap<String, Integer>();
		int total = 0;
		for (Object c : chunks) {
			if (!Boolean.TRUE.equals(field(c, "near"))) {
				continue;
			}
			for (Object o : (java.util.List<?>) field(c, "lights")) {
				float[] l = (float[]) o;
				String kind = String.format("reach %.0f, rgb %.2f/%.2f/%.2f", l[3] / 128f, l[4], l[5], l[6]);
				kinds.put(kind, kinds.containsKey(kind) ? kinds.get(kind) + 1 : 1);
				total++;
			}
		}
		return "lights near: " + total + " " + kinds;
	}

	/** The textures on the ground within 4 tiles of the camera's tile, and how many tiles have each. */
	static String texturesNear() throws Exception {
		java.util.Map<Integer, Integer> seen = new java.util.TreeMap<Integer, Integer>();
		synchronized (LOCK) {
			World3D scene = (World3D) get("scene");
			int cx = ((Integer) get("cameraX")) >> 7, cz = ((Integer) get("cameraZ")) >> 7;
			for (int x = Math.max(0, cx - 4); x <= Math.min(103, cx + 4); x++) {
				for (int z = Math.max(0, cz - 4); z <= Math.min(103, cz + 4); z++) {
					jagex2.dash3d.Square sq = scene.field1018[0][x][z];
					if (sq == null) {
						continue;
					}
					if (sq.field1384 != null && sq.field1384.field62 >= 0) {
						seen.put(sq.field1384.field62, seen.containsKey(sq.field1384.field62) ? seen.get(sq.field1384.field62) + 1 : 1);
					}
					if (sq.field1385 != null && sq.field1385.field911 != null) {
						for (int t : sq.field1385.field911) {
							if (t >= 0) {
								seen.put(t, seen.containsKey(t) ? seen.get(t) + 1 : 1);
							}
						}
					}
				}
			}
		}
		return "ground textures near: " + seen;
	}

	static double luma(int rgb) {
		return 0.2126 * (rgb >> 16 & 255) + 0.7152 * (rgb >> 8 & 255) + 0.0722 * (rgb & 255);
	}

	/** Gives the player an item and wears it: OPHELD2 (menu action 399) on the slot it landed in. */
	static void wear(String name, int obj) throws Exception {
		command("::give " + name);
		jagex2.config.Component inv = null;
		int slot = -1;
		// the item arrives a game tick or two later
		for (int tries = 0; tries < 50 && inv == null; tries++) {
			waitFrames(10);
			synchronized (LOCK) {
				for (jagex2.config.Component c : jagex2.config.Component.types) {
					if (c == null || c.invSlotObjId == null || inv != null) {
						continue;
					}
					for (int s = 0; s < c.invSlotObjId.length && inv == null; s++) {
						if (c.invSlotObjId[s] == obj + 1) {
							inv = c;
							slot = s;
						}
					}
				}
			}
		}
		synchronized (LOCK) {
			if (inv == null) {
				for (jagex2.config.Component c : jagex2.config.Component.types) {
					if (c != null && c.invSlotObjId != null && c.invSlotObjId.length > 0 && c.invSlotObjId[0] != 0) {
						say("  inventory " + c.id + " holds " + java.util.Arrays.toString(java.util.Arrays.copyOf(c.invSlotObjId, 8)));
					}
				}
				say("  could not find " + name + " (" + obj + ") in any inventory to wear it");
				return;
			}
			((int[]) get("menuAction"))[0] = 399;
			((int[]) get("menuParamA"))[0] = obj;
			((int[]) get("menuParamB"))[0] = slot;
			((int[]) get("menuParamC"))[0] = inv.id;
			app.useMenuOption(0);
		}
		waitFrames(30);
		say("  wearing " + name);
	}

	static void probe(String spots) throws Exception {
		command("::setvar tutorial 1000");
		waitFrames(20);
		if (Boolean.getBoolean("gpu.hd") && !Boolean.getBoolean("gpu.nofacing")) {
			facing();
		}
		final PluginManager pm = (PluginManager) get("plugins");
		PluginManager.Entry gpu = null;
		for (PluginManager.Entry e : pm.getPlugins()) {
			if (e.key.equals("gpu")) {
				gpu = e;
			}
		}
		final PluginManager.Entry entry = gpu;
		PluginManager.Entry hd = null;
		if (Boolean.getBoolean("gpu.hd")) {
			for (PluginManager.Entry e : pm.getPlugins()) {
				if (e.key.equals("hd")) {
					hd = e;
				}
			}
			say("  HD pictures too: " + (hd == null ? "NO HD PLUGIN IN THIS CLIENT" : "on"));
		}
		// -Dgpu.set="gpu:smoothBanding=true;hd:colourFilter=Sepia": plugin settings for these pictures
		for (String set : System.getProperty("gpu.set", "").split(";")) {
			if (set.indexOf(':') < 0 || set.indexOf('=') < 0) {
				continue;
			}
			String key = set.substring(0, set.indexOf(':'));
			String name = set.substring(set.indexOf(':') + 1, set.indexOf('='));
			String value = set.substring(set.indexOf('=') + 1);
			for (PluginManager.Entry e : pm.getPlugins()) {
				if (e.key.equals(key)) {
					java.lang.reflect.Field pf = PluginManager.Entry.class.getDeclaredField("plugin");
					pf.setAccessible(true);
					Object plugin = pf.get(e);
					java.lang.reflect.Field f = plugin.getClass().getDeclaredField(name);
					f.set(plugin, f.getType() == boolean.class ? (Object) Boolean.valueOf(value)
						: f.getType() == int.class ? (Object) Integer.valueOf(value) : value);
					say("  set " + key + "." + name + " = " + value);
				}
			}
		}
		// -Dgpu.wear=tzhaar_cape_fire:6570: put an item on first (its name and obj id), for pictures of
		// worn models - given with ::give and worn with the inventory's second option, as a click sends it
		for (String item : System.getProperty("gpu.wear", "").split(",")) {
			if (item.indexOf(':') > 0) {
				wear(item.substring(0, item.indexOf(':')).trim(), Integer.parseInt(item.substring(item.indexOf(':') + 1).trim()));
			}
		}
		pinCamera = true;
		// -Dgpu.pitch=160 -Dgpu.zoom=-1800: a low, far camera, for long views (extended map loading)
		if (System.getProperty("gpu.pitch") != null) {
			pinPitch = Integer.getInteger("gpu.pitch").intValue();
		}
		if (System.getProperty("gpu.zoom") != null) {
			pinZoom = Integer.getInteger("gpu.zoom").intValue();
		}
		int n = 0;
		for (String spot : spots.split(";")) {
			String[] p = spot.split(",");
			command("::tele " + teleArg(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])));
			waitFrames(120);
			for (int yaw : new int[] { 0, 512, 1024, 1536 }) {
				pinYaw = yaw;
				enable(pm, entry, false);
				waitFrames(30);
				BufferedImage soft;
				synchronized (LOCK) {
					soft = new BufferedImage(canvas.getWidth(), canvas.getHeight(), BufferedImage.TYPE_INT_RGB);
					soft.getGraphics().drawImage(canvas, 0, 0, null);
				}
				enable(pm, entry, true);
				waitFrames(40);
				BufferedImage shown = screen();
				int[] frame;
				synchronized (LOCK) {
					frame = ((int[]) get("frameBuffer")).clone();
				}
				BufferedImage diff = new BufferedImage(765, 503, BufferedImage.TYPE_INT_RGB);
				int holes = 0, off = 0;
				int mw = Math.min(765, Math.min(shown.getWidth(), soft.getWidth()));
				int mh = Math.min(503, Math.min(shown.getHeight(), soft.getHeight()));
				if (mw < 765 || mh < 503) {
					say("  (sizes: screen " + shown.getWidth() + "x" + shown.getHeight() + ", software " + soft.getWidth() + "x"
						+ soft.getHeight() + ", window " + app.getWidth() + "x" + app.getHeight() + ")");
				}
				for (int y = 0; y < mh; y++) {
					for (int x = 0; x < mw; x++) {
						if (frame[y * 765 + x] != GpuHost.HOLE) {
							continue;
						}
						holes++;
						int a = shown.getRGB(x, y), b = soft.getRGB(x, y);
						int d = Math.max(Math.abs((a >> 16 & 255) - (b >> 16 & 255)),
							Math.max(Math.abs((a >> 8 & 255) - (b >> 8 & 255)), Math.abs((a & 255) - (b & 255))));
						if (d > 24) {
							off++;
							diff.setRGB(x, y, 0xFFFF00);
						}
					}
				}
				String name = "probe-" + n + "-" + yaw;
				ImageIO.write(soft, "png", new File(out, name + "-software.png"));
				ImageIO.write(shown, "png", new File(out, name + "-gpu.png"));
				// -Dgpu.hd=true: the HD plugin's picture of the same view too (DeathPlateau-Bugs#146).
				if (hd != null) {
					setOn(pm, hd, true);
					waitFrames(40);
					if (yaw == 0) {
						say("  " + lightsNear());
						say("  " + texturesNear());
					}
					ImageIO.write(screen(), "png", new File(out, name + "-hd.png"));
					// -Dgpu.hdtextures=true: and again with the HD textures setting on
					if (Boolean.getBoolean("gpu.hdtextures")) {
						java.lang.reflect.Field pf = PluginManager.Entry.class.getDeclaredField("plugin");
						pf.setAccessible(true);
						Object hdPlugin = pf.get(hd);
						java.lang.reflect.Field on = hdPlugin.getClass().getDeclaredField("hdTextures");
						on.setBoolean(hdPlugin, true);
						waitFrames(30);
						ImageIO.write(screen(), "png", new File(out, name + "-hdtex.png"));
						on.setBoolean(hdPlugin, false);
						waitFrames(10);
					}
					setOn(pm, hd, false);
					waitFrames(10);
				}
				ImageIO.write(diff, "png", new File(out, name + "-diff.png"));
				say(String.format("  %s at %s: %.1f%% of %d viewport pixels differ by more than 24/255", name, spot,
					100.0 * off / Math.max(1, holes), holes));
			}
			n++;
		}
		say(ok + " ok, " + bad + " FAIL");
		log.close();
	}

	/**
	 * THE BARROWS CRYPT (the owner, 30 Nov 2026: "still seeing flickering in barrows"). Flicker in a
	 * still picture is pixels that disagree with all four of their neighbours - a tie between two
	 * surfaces decided afresh at each pixel, or a colour index jittering between two shades. Here,
	 * at four headings, the GPU's picture must have hardly more of those than the software one.
	 */
	static void crypt(PluginManager pm, PluginManager.Entry entry) throws Exception {
		command("::tele " + teleArg(3556, 9718, 3));
		waitFrames(120);
		int yawWas = pinYaw;
		double worstGpu = 0, worstSoft = 0;
		for (int yaw : new int[] { 0, 512, 1024, 1536 }) {
			pinYaw = yaw;
			enable(pm, entry, false);
			waitFrames(30);
			BufferedImage soft;
			synchronized (LOCK) {
				soft = new BufferedImage(canvas.getWidth(), canvas.getHeight(), BufferedImage.TYPE_INT_RGB);
				soft.getGraphics().drawImage(canvas, 0, 0, null);
			}
			enable(pm, entry, true);
			waitFrames(40);
			BufferedImage gpu = screen();
			ImageIO.write(gpu, "png", new File(out, "crypt-" + yaw + "-gpu.png"));
			worstGpu = Math.max(worstGpu, speckle(gpu));
			worstSoft = Math.max(worstSoft, speckle(soft));
		}
		pinYaw = yawWas;
		check(String.format("in the Barrows crypt the GPU's picture is as steady as software's (at worst %.2f%% of pixels"
			+ " against their neighbours, software %.2f%%)", worstGpu, worstSoft), worstGpu < worstSoft * 3 + 0.2, "");
		command("::tele " + teleArg(3213, 3428, 0));
		waitFrames(80);
	}

	/**
	 * THE WELCOME SCREEN (the owner, 30 Nov 2026: "gpu off shows the login screen, gpu on does not").
	 * The live server opens it after every login as a full-screen interface (login.rs2: if_openfull
	 * inter_353 over inter_313, ids 17511 and 15244), which Client.drawGame draws straight to the
	 * window. Opened here the same way, in the classic resizable layout: the GPU's canvas must step
	 * aside for it, and come back with the scene when it closes.
	 */
	static void welcome(PluginManager pm) throws Exception {
		call("setDisplayMode", Integer.valueOf(1));
		waitFrames(60);
		pm.invokeOnClientThread(new Runnable() {

			public void run() {
				set("fullscreenInterfaceId1", Integer.valueOf(15244));
				set("fullscreenInterfaceId0", Integer.valueOf(17511));
			}
		});
		waitFrames(60);
		Object plugin = gpuPlugin();
		Object presenter = field(plugin, "presenter");
		java.awt.Component c = (java.awt.Component) field(presenter, "canvas");
		BufferedImage drawn;
		synchronized (LOCK) {
			drawn = new BufferedImage(canvas.getWidth(), canvas.getHeight(), BufferedImage.TYPE_INT_RGB);
			drawn.getGraphics().drawImage(canvas, 0, 0, null);
		}
		ImageIO.write(drawn, "png", new File(out, "welcome-software.png"));
		check("the welcome screen after a login: the GPU's canvas steps aside for it", !c.isVisible() && GpuHost.installed(), "");
		pm.invokeOnClientThread(new Runnable() {

			public void run() {
				set("fullscreenInterfaceId0", Integer.valueOf(-1));
				set("fullscreenInterfaceId1", Integer.valueOf(-1));
				set("redrawFrame", Boolean.TRUE);
			}
		});
		waitFrames(80);
		check("and comes back with the scene once it closes", c.isVisible(), "");
		call("setDisplayMode", Integer.valueOf(0));
		waitFrames(40);
	}

	/** The share of the viewport's pixels that differ from all four neighbours while those agree. */
	static double speckle(BufferedImage img) {
		int w = Math.min(516, img.getWidth() - 1), h = Math.min(336, img.getHeight() - 1);
		int odd = 0, n = 0;
		for (int y = 5; y < h; y++) {
			for (int x = 5; x < w; x++) {
				int c = img.getRGB(x, y), l = img.getRGB(x - 1, y), r = img.getRGB(x + 1, y);
				n++;
				if (c != l && c != r && l == r && c != img.getRGB(x, y - 1) && c != img.getRGB(x, y + 1)) {
					odd++;
				}
			}
		}
		return 100.0 * odd / Math.max(1, n);
	}

	static void enable(final PluginManager pm, final PluginManager.Entry entry, final boolean on) throws Exception {
		pm.invokeOnClientThread(new Runnable() {

			public void run() {
				pm.setEnabled(entry, on);
			}
		});
		waitFor("the GPU plugin " + (on ? "on" : "off"), 30000, () -> GpuHost.installed() == on);
	}

	/** Any plugin on or off, on the client thread, as its panel switch does it. */
	static void setOn(final PluginManager pm, final PluginManager.Entry entry, final boolean on) throws Exception {
		pm.invokeOnClientThread(new Runnable() {

			public void run() {
				pm.setEnabled(entry, on);
			}
		});
		waitFrames(5);
	}

	/**
	 * The draw distance, set the way the Display panel sets it: handed to the game thread. Called
	 * from this thread it raced the game thread's own layout update - both rebuilt World3D's shared
	 * visibility table at once, and one ran off the end of the other's (a soak, 30 Nov 2026).
	 */
	static void distance(int tiles) throws Exception {
		((PluginManager) get("plugins")).setDrawDistance(tiles);
		waitFrames(40);
	}

	/** Points over the viewport the menu and the tile pick are read at, both ways. */
	static final int[][] POINTS = new int[30][];
	static {
		int i = 0;
		for (int y = 0; y < 5; y++) {
			for (int x = 0; x < 6; x++) {
				POINTS[i++] = new int[] { 4 + 40 + x * 82, 4 + 30 + y * 68 };
			}
		}
	}

	/** At each point: the menu under the cursor, then the tile the pick lands on. */
	static String[] menusAndPicks(Robot robot) throws Exception {
		Point at = app.getLocationOnScreen();
		String[] seen = new String[POINTS.length * 2];
		for (int i = 0; i < POINTS.length; i++) {
			robot.mouseMove(at.x + POINTS[i][0], at.y + POINTS[i][1]);
			waitFrames(4);
			// EVERY ROW SEEN OVER SIX FRAMES. An animated loc - the fountain's water - is hit-tested
			// face by face as it moves, so its row comes and goes between frames with the software
			// renderer drawing too; one frame's menu is a sample, six frames' rows are the answer.
			java.util.TreeSet<String> rows = new java.util.TreeSet<String>();
			for (int k = 0; k < 6; k++) {
				rows.addAll(menu());
				waitFrames(2);
			}
			seen[i * 2] = String.join(" | ", rows);
			int[] tile = pickAt(POINTS[i][0], POINTS[i][1]);
			seen[i * 2 + 1] = tile == null ? "none" : tile[0] + "," + tile[1];
		}
		return seen;
	}

	public static void main(String[] args) {
		try {
			live(args);
			System.exit(bad == 0 ? 0 : 1);
		} catch (Throwable e) {
			e.printStackTrace();
			System.exit(1);
		}
	}

	static void live(String[] args) throws Exception {
		out = new File(args[0]);
		out.mkdirs();
		user = args[1];
		log = new PrintWriter(new FileWriter(new File(out, "gpuplugin.log")));
		String rsan = System.getProperty("shots.rsan");
		if (rsan != null) {
			Client.LOGIN_RSAN = new java.math.BigInteger(rsan.trim());
		}
		Client.nodeId = 10;
		Client.portOffset = 0;
		Client.setHighMem();
		Client.membersWorld = true;
		signlink.storeid = 33;
		forgetGpuSettings();
		signlink.startpriv(InetAddress.getLocalHost());

		app = new GpuPluginLive();
		window = new Frame("gpu plugin");
		window.setLayout(new BorderLayout());
		window.add(app, BorderLayout.CENTER);
		app.setSize(765, 503);
		window.pack();
		window.setSize(765 + window.getInsets().left + window.getInsets().right,
			503 + window.getInsets().top + window.getInsets().bottom);
		window.setVisible(true);
		app.initApplet(765, 503);
		if (app.graphics == null) {
			synchronized (LOCK) {
				app.graphics = app.acquireGraphics();
			}
		}
		waitFor("the title screen", 120000, () -> geti("titleScreenState") == 0 && frames > 20 && get("imageTitle4") != null);
		waitFrames(10);
		logIn(765, 503);
		if (Boolean.getBoolean("gpu.startOn")) {
			startedOn();
			return;
		}
		if (System.getProperty("gpu.probe") != null) {
			probe(System.getProperty("gpu.probe"));
			return;
		}
		command("::setvar tutorial 1000");
		waitFrames(20);
		command("::tele " + teleArg(3213, 3428, 0));
		waitFrames(80);

		// THE SOFTWARE PICTURE FIRST, for the GPU's scene to be compared with: the camera is pinned,
		// so the same view comes back once the plugin is on (less whatever walked in the meantime).
		pinCamera = true;
		waitFrames(30);
		BufferedImage reference;
		synchronized (LOCK) {
			reference = new BufferedImage(canvas.getWidth(), canvas.getHeight(), BufferedImage.TYPE_INT_RGB);
			reference.getGraphics().drawImage(canvas, 0, 0, null);
		}
		ImageIO.write(reference, "png", new File(out, "fixed-software.png"));
		double softMs = sceneMs(60);

		// AND FAR (phase 5): the same spot at the longest draw distance, 52 tiles, with the camera
		// tilted down to the horizon so the far tiles are on the screen at all.
		int pitchWas = pinPitch, zoomWas = pinZoom;
		pinPitch = 160;
		pinZoom = -1800;                                    // pulled back, so the far tiles are on the screen
		distance(52);
		BufferedImage farReference;
		synchronized (LOCK) {
			farReference = new BufferedImage(canvas.getWidth(), canvas.getHeight(), BufferedImage.TYPE_INT_RGB);
			farReference.getGraphics().drawImage(canvas, 0, 0, null);
		}
		ImageIO.write(farReference, "png", new File(out, "far-software.png"));
		double softFarMs = sceneMs(60);
		distance(25);
		pinPitch = pitchWas;
		pinZoom = zoomWas;
		waitFrames(20);
		Robot robot = new Robot();
		String[] softSeen = menusAndPicks(robot);

		// ON. The way the sidebar's switch does it: on the game thread.
		final PluginManager pm = (PluginManager) get("plugins");
		PluginManager.Entry gpu = null;
		for (PluginManager.Entry e : pm.getPlugins()) {
			if (e.key.equals("gpu")) {
				gpu = e;
			}
		}
		check("the GPU plugin is built in", gpu != null, "");
		if (gpu == null) {
			return;
		}
		check("and starts switched off", !gpu.isEnabled(), "");
		final PluginManager.Entry entry = gpu;
		pm.invokeOnClientThread(new Runnable() {

			public void run() {
				pm.setEnabled(entry, true);
			}
		});
		waitFor("the plugin to start", 60000, () -> entry.isEnabled() || frames > 2000);
		waitFrames(30);
		check("switching it on takes", entry.isEnabled() && GpuHost.installed(), "enabled " + entry.isEnabled()
			+ ", presenter " + GpuHost.installed());

		compare("fixed");
		scene("fixed", reference);

		// A TRANSLUCENT BOX OVER THE SCENE lets the scene through, not black: where it is blended
		// over the viewport the frame keeps a share of the scene in its top byte (Pix2D.seeThrough),
		// and the screen there is the box's own share plus the scene's - brighter than the box's
		// colour alone, which is all that showed when it was blended over black.
		seeThroughBox = true;
		waitFrames(10);
		seeThrough("fixed");
		seeThroughBox = false;

		// PHASE 4: THE SOFTWARE RENDERER ONLY PICKS. Menus and the clicked tile come from projected
		// points, not painted pixels. Exactly, frame by frame: at each point the same frame is drawn
		// painted and pick-only, and the two must pick the same things (twin, above).
		Point at0 = app.getLocationOnScreen();
		for (int i = 0; i < POINTS.length; i++) {
			robot.mouseMove(at0.x + POINTS[i][0], at0.y + POINTS[i][1]);
			waitFrames(3);
			twinFrames = 4;
			for (int k = 0; k < 40 && twinFrames > 0; k++) {
				waitFrames(1);
			}
		}
		check("pick-only picks what painting picks, frame for frame (" + twinsSame + " of " + twins + " frames the same, "
			+ twinsWithModels + " with a model under the cursor)", twins >= POINTS.length * 3 && twinsSame == twins
			&& twinsWithModels > 0, twinFirstDiff == null ? "" : twinFirstDiff);
		// AND IN PLAY: the menus and tiles the client actually builds with the GPU on, against the ones
		// it built with software. Romeo walks and the fountain's water animates between the two passes,
		// so the menus are logged, not judged; the tiles under them do not move and must match.
		String[] gpuSeen = menusAndPicks(robot);
		int menusSame = 0, picksSame = 0, things = 0;
		for (int i = 0; i < POINTS.length; i++) {
			boolean m = softSeen[i * 2].equals(gpuSeen[i * 2]);
			boolean t = softSeen[i * 2 + 1].equals(gpuSeen[i * 2 + 1]);
			menusSame += m ? 1 : 0;
			picksSame += t ? 1 : 0;
			if (gpuSeen[i * 2].split(" \\| ").length > 2) {
				things++;
			}
			log.println("  point " + POINTS[i][0] + "," + POINTS[i][1] + (m ? " menu same" : " menu DIFFERS")
				+ (t ? ", tile same" : ", tile DIFFERS") + "\n    software: " + softSeen[i * 2] + " @ " + softSeen[i * 2 + 1]
				+ "\n    gpu:      " + gpuSeen[i * 2] + " @ " + gpuSeen[i * 2 + 1]);
		}
		check("the client builds menus with the scene on the GPU (" + things + " of " + POINTS.length + " points with something on"
			+ " them; " + menusSame + " the same as in software, the rest walked or animated)", things > 0, "");
		check("and the tile under the cursor is picked as before (" + picksSame + " of " + POINTS.length + ")",
			picksSame >= POINTS.length - 3, "");
		double gpuMs = sceneMs(60);
		say(String.format("  the scene on the game thread: %.1f ms a frame in software, %.1f ms with the GPU plugin"
			+ " (picking plus the GPU's prepare)", softMs, gpuMs));

		pinPitch = 160;
		pinZoom = -1800;
		distance(52);
		scene("far", farReference);
		blocks("far", farReference);
		double gpuFarMs = sceneMs(60);
		say(String.format("  at 52 tiles: %.1f ms a frame in software, %.1f ms with the GPU plugin", softFarMs, gpuFarMs));
		settings();
		distance(25);
		pinPitch = pitchWas;
		pinZoom = zoomWas;
		waitFrames(20);

		// THE MOUSE STILL REACHES THE GAME, now that the canvas is what the pointer is over.
		Point at = app.getLocationOnScreen();
		robot.mouseMove(at.x + 301, at.y + 203);
		waitFrames(10);
		check("the mouse reaches the game through the canvas (at " + app.mouseX + "," + app.mouseY + ")",
			app.mouseX == 301 && app.mouseY == 203, "");

		call("setDisplayMode", Integer.valueOf(1));        // classic resizable
		waitFrames(60);
		compare("resizable");

		call("setDisplayMode", Integer.valueOf(2));        // modern
		waitFrames(60);
		compare("modern");

		soak(pm, entry);
		logoutAndBack(pm);
		welcome(pm);
		crypt(pm, entry);
		stuckDriver(pm, entry);
		hd(pm);

		pm.invokeOnClientThread(new Runnable() {

			public void run() {
				pm.setEnabled(entry, false);
			}
		});
		waitFrames(40);
		check("switching it off takes the presenter away", !GpuHost.installed(), "");
		// OFF, THE CLIENT DRAWS AGAIN. Not on the real screen in this harness - CourseCam hands the
		// client a BufferedImage to draw on (acquireGraphics), so that is where its blits go - but
		// they go there again, which they did not while the plugin had the frame.
		int before = frames;
		waitFrames(20);
		BufferedImage drawn;
		synchronized (LOCK) {
			drawn = new BufferedImage(canvas.getWidth(), canvas.getHeight(), BufferedImage.TYPE_INT_RGB);
			drawn.getGraphics().drawImage(canvas, 0, 0, null);
		}
		ImageIO.write(drawn, "png", new File(out, "off-client.png"));
		check("and the client draws its own frames again", frames > before && !blank(drawn), "");
		say(ok + " ok, " + bad + " FAIL");
		log.close();
	}

	/**
	 * Phase 3: the client left the viewport to the GPU (HOLE), and the GPU's scene on the screen there
	 * is close to the software renderer's picture of the same view.
	 */
	static void scene(String name, BufferedImage reference) throws Exception {
		waitFrames(5);
		int[] frame;
		synchronized (LOCK) {
			frame = ((int[]) get("frameBuffer")).clone();
		}
		BufferedImage shown = screen();
		ImageIO.write(shown, "png", new File(out, name + "-gpu-screen.png"));
		if (!fits(name, shown, reference)) {
			return;
		}
		int holes = 0, near = 0, same = 0;
		int[] diff = new int[765 * 503];
		for (int y = 0; y < 503; y++) {
			for (int x = 0; x < 765; x++) {
				if (frame[y * 765 + x] != jagex2.client.GpuHost.HOLE) {
					continue;
				}
				holes++;
				int a = shown.getRGB(x, y) & 0xFFFFFF, b = reference.getRGB(x, y) & 0xFFFFFF;
				int d = Math.max(Math.abs((a >> 16 & 255) - (b >> 16 & 255)),
					Math.max(Math.abs((a >> 8 & 255) - (b >> 8 & 255)), Math.abs((a & 255) - (b & 255))));
				if (d == 0) {
					same++;
				}
				if (d <= 8) {
					near++;
				} else {
					diff[y * 765 + x] = 0xFFFF00;
				}
			}
		}
		BufferedImage d = new BufferedImage(765, 503, BufferedImage.TYPE_INT_RGB);
		d.setRGB(0, 0, 765, 503, diff, 0, 765);
		ImageIO.write(d, "png", new File(out, name + "-gpu-diff.png"));
		check(name + ": the client hands the viewport to the GPU (" + holes + " pixels)", holes > 100000, "");
		double pct = holes == 0 ? 0 : 100.0 * near / holes;
		String matched = String.format("%.1f%% within 8/255, %.1f%% exact", pct, 100.0 * same / Math.max(1, holes));
		if (name.equals("far")) {
			say("  " + name + ": pixel for pixel, " + matched + " (judged 4x4 at a time below)");
		} else {
			check(name + ": the GPU's scene matches the software one (" + matched + ")", pct > 80.0, "");
		}
		try {
			Object plugin = null;
			for (PluginManager.Entry e : ((PluginManager) get("plugins")).getPlugins()) {
				if (e.key.equals("gpu")) {
					java.lang.reflect.Field pf = PluginManager.Entry.class.getDeclaredField("plugin");
					pf.setAccessible(true);
					plugin = pf.get(e);
				}
			}
			Object presenter = field(plugin, "presenter");
			Object canvas = field(presenter, "canvas");
			Object scene = field(canvas, "scene");
			say("  scene: " + field(scene, "rebuilt") + " chunks built again on the last frame, prepare " + field(scene, "lastPrepareMs")
				+ " ms (checking chunks " + field(scene, "lastCheckUs") + " us, posing moving things " + field(scene, "lastMovingUs")
				+ " us), draw " + field(scene, "lastDrawMs") + " ms");
		} catch (Throwable ignored) {
			say("  (no scene timings: " + ignored + ")");
		}
	}

	static void seeThrough(String name) throws Exception {
		waitFrames(5);
		BufferedImage shown;
		int[] frame;
		int fw, ox, oy;
		synchronized (LOCK) {
			shown = screen();
			frame = ((int[]) get("frameBuffer")).clone();
			fw = 765;
			ox = (Integer) get("scalePadX");
			oy = (Integer) get("scalePadY");
		}
		ImageIO.write(shown, "png", new File(out, name + "-seethrough-screen.png"));
		int partial = 0, brighter = 0;
		for (int i = 0; i < frame.length; i++) {
			int t = frame[i] >>> 24;
			if (t == 0 || t == 255) {
				continue;
			}
			int x = i % fw + ox, y = i / fw + oy;
			if (x >= shown.getWidth() || y >= shown.getHeight()) {
				continue;
			}
			partial++;
			int a = shown.getRGB(x, y), b = frame[i];
			int sum = (a >> 16 & 255) + (a >> 8 & 255) + (a & 255), own = (b >> 16 & 255) + (b >> 8 & 255) + (b & 255);
			if (sum > own + 6) {
				brighter++;
			}
		}
		check(name + ": a translucent box over the scene leaves it showing through (" + partial + " pixels of 26400)", partial > 25000, "");
		check(name + ": and the screen there is panel plus scene, not panel over black (" + brighter + " of " + partial
			+ " brighter than the panel alone)", partial > 0 && brighter > partial * 0.6, "");
	}

	/**
	 * THE FAR VIEW, 4x4 PIXELS AT A TIME. Fifty tiles out a wall or a tree is a few pixels across, and
	 * the GPU's floating point and Pix3D's integer projection put its edges a pixel apart - so pixel for
	 * pixel a far view agrees less than a near one even when it holds the same things in the same places.
	 * Averaged over 4x4 blocks, an edge a pixel out costs little and a missing wall still costs a lot.
	 */
	static void blocks(String name, BufferedImage reference) throws Exception {
		int[] frame;
		synchronized (LOCK) {
			frame = ((int[]) get("frameBuffer")).clone();
		}
		BufferedImage shown = screen();
		if (!fits(name + " (4x4)", shown, reference)) {
			return;
		}
		int blocks = 0, near = 0;
		for (int by = 0; by + 4 <= 503; by += 4) {
			for (int bx = 0; bx + 4 <= 765; bx += 4) {
				boolean all = true;
				long[] a = new long[3], b = new long[3];
				for (int y = by; y < by + 4 && all; y++) {
					for (int x = bx; x < bx + 4; x++) {
						if (frame[y * 765 + x] != GpuHost.HOLE) {
							all = false;
							break;
						}
						int p = shown.getRGB(x, y), q = reference.getRGB(x, y);
						a[0] += p >> 16 & 255; a[1] += p >> 8 & 255; a[2] += p & 255;
						b[0] += q >> 16 & 255; b[1] += q >> 8 & 255; b[2] += q & 255;
					}
				}
				if (!all) {
					continue;
				}
				blocks++;
				long d = Math.max(Math.abs(a[0] - b[0]), Math.max(Math.abs(a[1] - b[1]), Math.abs(a[2] - b[2]))) / 16;
				if (d <= 16) {
					near++;
				}
			}
		}
		double pct = blocks == 0 ? 0 : 100.0 * near / blocks;
		check(name + ": 4x4 pixels at a time, the GPU's scene holds what the software one does (" + String.format("%.1f%%", pct)
			+ " of " + blocks + " blocks within 16/255)", pct > 85.0, "");
	}

	/** Both pictures at least the fixed frame's size, or a FAIL saying what they were instead of a crash. */
	static boolean fits(String name, BufferedImage shown, BufferedImage reference) {
		boolean ok = shown.getWidth() >= 765 && shown.getHeight() >= 503 && reference.getWidth() >= 765 && reference.getHeight() >= 503;
		if (!ok) {
			check(name + ": the screen and the reference are the frame's size", false, "screen " + shown.getWidth() + "x"
				+ shown.getHeight() + ", reference " + reference.getWidth() + "x" + reference.getHeight() + ", window "
				+ app.getWidth() + "x" + app.getHeight());
		}
		return ok;
	}

	/** The screen against the frame the client handed over, pixel for pixel. */
	static void compare(String name) throws Exception {
		waitFrames(5);
		BufferedImage shown;
		int[] frame;
		int fw;
		int fh;
		int ox;
		int oy;
		synchronized (LOCK) {
			shown = screen();
			Object resizable = layoutField("resizable");
			if (Boolean.TRUE.equals(resizable)) {
				Object vp = get("areaViewport");
				frame = ((int[]) field(vp, "data")).clone();
				fw = (Integer) field(vp, "width");
				fh = (Integer) field(vp, "height");
				ox = layoutInt("vpScreenX");
				oy = layoutInt("vpScreenY");
			} else {
				frame = ((int[]) get("frameBuffer")).clone();
				fw = 765;
				fh = 503;
				ox = (Integer) get("scalePadX");
				oy = (Integer) get("scalePadY");
			}
		}
		ImageIO.write(shown, "png", new File(out, name + "-screen.png"));
		BufferedImage want = new BufferedImage(fw, fh, BufferedImage.TYPE_INT_RGB);
		want.setRGB(0, 0, fw, fh, frame, 0, fw);
		ImageIO.write(want, "png", new File(out, name + "-frame.png"));
		int same = 0, total = 0;
		for (int y = 0; y < fh && y + oy < shown.getHeight(); y++) {
			for (int x = 0; x < fw && x + ox < shown.getWidth(); x++) {
				if (frame[y * fw + x] >>> 24 != 0) {
					continue;                               // the GPU's scene shows here, checked apart
				}
				total++;
				if ((shown.getRGB(x + ox, y + oy) & 0xFFFFFF) == (frame[y * fw + x] & 0xFFFFFF)) {
					same++;
				}
			}
		}
		// THE SAME FRAME, A FRAME LATE AT MOST. The screen is captured a moment after the frame was
		// copied; anything animating moves in between, so this asks for nearly all, not all.
		double pct = total == 0 ? 0 : 100.0 * same / total;
		check(name + ": the screen shows the client's own frame around the scene (" + String.format("%.1f", pct) + "% of pixels exact)",
			pct > 90.0, "");
	}

	static BufferedImage screen() throws Exception {
		Point at = app.getLocationOnScreen();
		return new Robot().createScreenCapture(new Rectangle(at.x, at.y, app.getWidth(), app.getHeight()));
	}

	static boolean blank(BufferedImage img) {
		int first = img.getRGB(0, 0);
		for (int y = 0; y < img.getHeight(); y += 7) {
			for (int x = 0; x < img.getWidth(); x += 7) {
				if (img.getRGB(x, y) != first) {
					return false;
				}
			}
		}
		return true;
	}

	static Object layoutField(String name) throws Exception {
		Object layout = get("layout");
		return field(layout, name);
	}

	static Object field(Object on, String name) throws Exception {
		java.lang.reflect.Field f = on.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(on);
	}
}
