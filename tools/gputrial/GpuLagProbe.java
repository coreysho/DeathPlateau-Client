// IS THE GPU / HD PLUGIN SMOOTH? Frame times, measured, in a real window.
//
// The client logged in to a local engine in an AWT Frame (an OpenGL canvas needs a real window), the
// camera turning steadily, and at each place three ways: both plugins off, GPU on, GPU and HD on.
// For each it writes one line of numbers:
//
//   game     the game thread's frames: how many a second, how long one takes (mean, 99th percentile,
//            worst), and the worst gap between two - a gap over 40 ms is a stutter a player sees.
//   alloc    what the game thread and the GPU's render thread allocate a frame, and the collector's
//            pauses over the window: garbage made every frame comes back as a pause later.
//   screen   the render thread: frames a second on the screen, worst gap, and how long drawing and
//            swapping one took (mean, worst), and frames dropped because a newer one came first.
//   input    how long a task posted to the AWT event thread waits before it runs: mouse and keys go
//            through that thread, so a busy one is a client that does not answer clicks.
//
// Driven by tools/gputrial/run_gpulag.py.
import java.awt.BorderLayout;
import java.awt.EventQueue;
import java.awt.Frame;
import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.util.Arrays;

import jagex2.client.Client;
import jagex2.client.GpuHost;
import jagex2.client.plugin.PluginManager;
import sign.signlink;

public class GpuLagProbe extends CourseCam {

	static Frame window;
	static volatile Thread gameThread;
	/** Degrees of yaw (of 2048) the camera turns each frame: a full turn in about five seconds. */
	static final int TURN = 8;

	static final int KEEP = 4096;
	static final long[] drawNs = new long[KEEP];
	static final long[] gapNs = new long[KEEP];
	static volatile int drawCount;
	static long lastDrawEnd;
	static volatile boolean recording;

	public void draw() {
		gameThread = Thread.currentThread();
		if (pinCamera) {
			pinYaw = (pinYaw + TURN) & 2047;
		}
		long t0 = System.nanoTime();
		super.draw();
		long t1 = System.nanoTime();
		if (recording) {
			int i = drawCount;
			if (i < KEEP) {
				drawNs[i] = t1 - t0;
				gapNs[i] = lastDrawEnd == 0 ? 0 : t1 - lastDrawEnd;
				drawCount = i + 1;
			}
		}
		lastDrawEnd = t1;
	}

	// ---------------------------------------------------------------------------- the AWT thread
	static final long[] edtNs = new long[KEEP];
	static volatile int edtCount;

	static void startEdtProbe() {
		Thread t = new Thread(new Runnable() {

			public void run() {
				while (true) {
					final long posted = System.nanoTime();
					try {
						EventQueue.invokeAndWait(new Runnable() {

							public void run() {
								if (recording) {
									int i = edtCount;
									if (i < KEEP) {
										edtNs[i] = System.nanoTime() - posted;
										edtCount = i + 1;
									}
								}
							}
						});
						Thread.sleep(5);
					} catch (Exception e) {
						return;
					}
				}
			}
		}, "edt probe");
		t.setDaemon(true);
		t.start();
	}

	// ---------------------------------------------------------------------------- measuring
	static long allocated(Thread t) {
		if (t == null) {
			return 0;
		}
		java.lang.management.ThreadMXBean mx = ManagementFactory.getThreadMXBean();
		if (mx instanceof com.sun.management.ThreadMXBean) {
			return ((com.sun.management.ThreadMXBean) mx).getThreadAllocatedBytes(t.getId());
		}
		return 0;
	}

	static Thread renderThread() {
		for (Thread t : Thread.getAllStackTraces().keySet()) {
			if (t.getName().equals("GPU render") && t.isAlive()) {
				return t;
			}
		}
		return null;
	}

	static long[] gc() {
		long n = 0, ms = 0;
		for (GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans()) {
			n += Math.max(0, b.getCollectionCount());
			ms += Math.max(0, b.getCollectionTime());
		}
		return new long[] { n, ms };
	}

	static double pct(long[] a, int n, double p) {
		if (n == 0) {
			return 0;
		}
		long[] s = Arrays.copyOf(a, n);
		Arrays.sort(s);
		return s[Math.min(n - 1, (int) Math.ceil(p * n) - 1)] / 1e6;
	}

	static double mean(long[] a, int n) {
		long sum = 0;
		for (int i = 0; i < n; i++) {
			sum += a[i];
		}
		return n == 0 ? 0 : sum / 1e6 / n;
	}

	static int over(long[] a, int n, double ms) {
		int c = 0;
		for (int i = 0; i < n; i++) {
			c += a[i] / 1e6 > ms ? 1 : 0;
		}
		return c;
	}

	static PrintWriter table;

	/** One window of `seconds`, measured. */
	static void measure(String place, String mode, int seconds) throws Exception {
		waitFrames(100);                                    // settle: chunks built, textures up, JIT warm
		Thread render = renderThread();
		Object presenter = GpuHost.installed() ? field(gpuPlugin(), "presenter") : null;
		int dropped0 = presenter == null ? 0 : (Integer) field(presenter, "dropped");
		long ga0 = allocated(gameThread), ra0 = allocated(render);
		long[] gc0 = gc();
		synchronized (LOCK) {
			drawCount = 0;
			edtCount = 0;
			lastDrawEnd = 0;
			recording = true;
		}
		// The render thread's own record is two seconds long: sample it every second and keep the worst.
		double scrFps = 0, scrGapWorst = 0, scrOnMean = 0, scrOnWorst = 0;
		int samples = 0;
		long t0 = System.nanoTime();
		for (int s = 0; s < seconds; s++) {
			Thread.sleep(1000);
			if (presenter != null) {
				double[] t = summary(presenter);
				if (t != null) {
					samples++;
					scrFps += t[0];
					scrGapWorst = Math.max(scrGapWorst, t[2]);
					scrOnMean += t[3];
					scrOnWorst = Math.max(scrOnWorst, t[4]);
				}
			}
		}
		recording = false;
		double secs = (System.nanoTime() - t0) / 1e9;
		long ga = allocated(gameThread) - ga0, ra = allocated(render) - ra0;
		long[] gc1 = gc();
		int n = drawCount, e = edtCount;
		int dropped = presenter == null ? 0 : (Integer) field(presenter, "dropped") - dropped0;
		String line = String.format("%-8s %-7s | game %4.1f fps, frame %5.2f ms (p99 %5.2f, worst %6.2f), worst gap %6.2f ms,"
			+ " gaps>40ms %3d | alloc game %7.1f KB/frame, render %7.1f KB/frame, gc %d pauses %d ms"
			+ " | screen %s | input wait %.2f ms (p99 %.2f, worst %.2f)",
			place, mode, n / secs, mean(drawNs, n), pct(drawNs, n, 0.99), pct(drawNs, n, 1.0), pct(gapNs, n, 1.0),
			over(gapNs, n, 40), ga / 1024.0 / Math.max(1, n), ra / 1024.0 / Math.max(1, n), gc1[0] - gc0[0], gc1[1] - gc0[1],
			presenter == null || samples == 0 ? "(software)" : String.format("%4.1f fps, worst gap %6.2f ms, draw %5.2f ms (worst %6.2f), dropped %d",
				scrFps / samples, scrGapWorst, scrOnMean / samples, scrOnWorst, dropped),
			mean(edtNs, e), pct(edtNs, e, 0.99), pct(edtNs, e, 1.0));
		say(line);
		table.println(line);
		table.flush();
		if (presenter != null) {
			GpuSceneTimes st = sceneTimes(presenter);
			say(String.format("         scene: last prepare %d ms (check %d us, moving %d us), last draw %d ms", st.prepareMs, st.checkUs,
				st.movingUs, st.drawMs));
		}
	}

	static final class GpuSceneTimes {
		long prepareMs, checkUs, movingUs, drawMs;
	}

	static GpuSceneTimes sceneTimes(Object presenter) throws Exception {
		Object canvas = field(presenter, "canvas");
		Object scene = field(canvas, "scene");
		GpuSceneTimes t = new GpuSceneTimes();
		t.prepareMs = (Long) field(scene, "lastPrepareMs");
		t.checkUs = (Long) field(scene, "lastCheckUs");
		t.movingUs = (Long) field(scene, "lastMovingUs");
		t.drawMs = (Long) field(scene, "lastDrawMs");
		return t;
	}

	static double[] summary(Object presenter) throws Exception {
		Object timings = field(presenter, "timings");
		java.lang.reflect.Method m = timings.getClass().getDeclaredMethod("summary");
		m.setAccessible(true);
		return (double[]) m.invoke(timings);
	}

	static Object field(Object on, String name) throws Exception {
		Class<?> c = on.getClass();
		while (c != null) {
			try {
				java.lang.reflect.Field f = c.getDeclaredField(name);
				f.setAccessible(true);
				return f.get(on);
			} catch (NoSuchFieldException next) {
				c = c.getSuperclass();
			}
		}
		throw new NoSuchFieldException(name);
	}

	static Object gpuPlugin() throws Exception {
		return plugin("gpu");
	}

	static Object plugin(String key) throws Exception {
		for (PluginManager.Entry e : ((PluginManager) get("plugins")).getPlugins()) {
			if (e.key.equals(key)) {
				java.lang.reflect.Field pf = PluginManager.Entry.class.getDeclaredField("plugin");
				pf.setAccessible(true);
				return pf.get(e);
			}
		}
		return null;
	}

	static PluginManager.Entry entry(String key) throws Exception {
		for (PluginManager.Entry e : ((PluginManager) get("plugins")).getPlugins()) {
			if (e.key.equals(key)) {
				return e;
			}
		}
		throw new IllegalStateException("no plugin " + key);
	}

	static void setOn(final String key, final boolean on) throws Exception {
		final PluginManager pm = (PluginManager) get("plugins");
		final PluginManager.Entry e = entry(key);
		if (e.isEnabled() == on) {
			return;
		}
		pm.invokeOnClientThread(new Runnable() {

			public void run() {
				pm.setEnabled(e, on);
			}
		});
		waitFor(key + " " + (on ? "on" : "off"), 30000, () -> e.isEnabled() == on && (!key.equals("gpu") || GpuHost.installed() == on));
		waitFrames(30);
	}

	/** The plugins' lines go before the client starts, so every run starts from the same settings. */
	static void forgetPluginSettings() throws Exception {
		String dir = signlink.findcachedir();
		File store = dir == null ? null : new File(dir, "plugins.dat");
		if (store == null || !store.isFile()) {
			return;
		}
		java.util.List<String> keep = new java.util.ArrayList<String>();
		for (String line : java.nio.file.Files.readAllLines(store.toPath(), java.nio.charset.StandardCharsets.ISO_8859_1)) {
			if (!line.startsWith("gpu.") && !line.startsWith("hd.")) {
				keep.add(line);
			}
		}
		java.nio.file.Files.write(store.toPath(), keep, java.nio.charset.StandardCharsets.ISO_8859_1);
	}

	public static void main(String[] args) {
		try {
			probe(args);
			System.exit(0);
		} catch (Throwable e) {
			e.printStackTrace();
			System.exit(1);
		}
	}

	static void probe(String[] args) throws Exception {
		out = new File(args[0]);
		out.mkdirs();
		user = args[1];
		log = new PrintWriter(new FileWriter(new File(out, "gpulag.log")));
		table = new PrintWriter(new FileWriter(new File(out, "gpulag-table.txt"), true));
		String label = System.getProperty("lag.label", "run");
		table.println("# " + label + " - " + new java.util.Date());
		String rsan = System.getProperty("shots.rsan");
		if (rsan != null) {
			Client.LOGIN_RSAN = new java.math.BigInteger(rsan.trim());
		}
		Client.nodeId = 10;
		Client.portOffset = 0;
		Client.setHighMem();
		Client.membersWorld = true;
		signlink.storeid = 33;
		forgetPluginSettings();
		signlink.startpriv(InetAddress.getLocalHost());

		int w = Integer.getInteger("lag.w", 765).intValue();
		int h = Integer.getInteger("lag.h", 503).intValue();
		int mode = Integer.getInteger("lag.mode", 0).intValue();
		int seconds = Integer.getInteger("lag.seconds", 10).intValue();
		app = new GpuLagProbe();
		window = new Frame("gpu lag probe");
		window.setLayout(new BorderLayout());
		window.add(app, BorderLayout.CENTER);
		app.setSize(w, h);
		window.pack();
		window.setSize(w + window.getInsets().left + window.getInsets().right, h + window.getInsets().top + window.getInsets().bottom);
		window.setVisible(true);
		app.initApplet(765, 503);
		if (app.graphics == null) {
			synchronized (LOCK) {
				app.graphics = app.acquireGraphics();
			}
		}
		startEdtProbe();
		waitFor("the title screen", 120000, () -> geti("titleScreenState") == 0 && frames > 20 && get("imageTitle4") != null);
		waitFrames(10);
		logIn(w, h);
		if (mode != 0) {
			call("setDisplayMode", Integer.valueOf(mode));
			waitFrames(30);
		}
		command("::setvar tutorial 1000");
		waitFrames(20);
		pinPitch = 300;
		pinZoom = 500;
		pinCamera = true;
		String distance = System.getProperty("lag.distance");
		if (distance != null) {
			((PluginManager) get("plugins")).setDrawDistance(Integer.parseInt(distance));
			waitFrames(40);
		}
		// name, x, z: a quiet place, a busy town, and the TzHaar city (many see-through faces)
		String[] places = System.getProperty("lag.places", "quiet:3305:2985,varrock:3213:3428,tzhaar:2445:5170").split(",");
		String[] modes = System.getProperty("lag.modes", "off,gpu,gpu+hd").split(",");
		for (String p : places) {
			String[] f = p.split(":");
			setOn("hd", false);
			setOn("gpu", false);
			command("::tele " + teleArg(Integer.parseInt(f[1]), Integer.parseInt(f[2]), 0));
			waitFor("the scene", 30000, () -> geti("sceneState") == 2);
			waitFrames(150);
			for (String m : modes) {
				setOn("gpu", m.contains("gpu"));
				setOn("hd", m.contains("hd"));
				measure(f[0], m, seconds);
			}
		}
		setOn("hd", false);
		setOn("gpu", false);
		table.close();
		log.close();
	}
}
