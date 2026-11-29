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
import sign.signlink;

public class GpuPluginLive extends CourseCam {

	static Frame window;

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

		// THE MOUSE STILL REACHES THE GAME, now that the canvas is what the pointer is over.
		Point at = app.getLocationOnScreen();
		Robot robot = new Robot();
		robot.mouseMove(at.x + 301, at.y + 203);
		waitFrames(10);
		check("the mouse reaches the game through the canvas (at " + app.mouseX + "," + app.mouseY + ")",
			app.mouseX == 301 && app.mouseY == 203, "");

		call("setDisplayMode", Integer.valueOf(1));        // classic resizable
		waitFrames(60);
		compare("resizable");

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
		check(name + ": the GPU's scene matches the software one (" + String.format("%.1f%% within 8/255, %.1f%% exact", pct,
			100.0 * same / Math.max(1, holes)) + ")", pct > 80.0, "");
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
				+ " ms, draw " + field(scene, "lastDrawMs") + " ms");
		} catch (Throwable ignored) {
			say("  (no scene timings: " + ignored + ")");
		}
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
				if (frame[y * fw + x] == jagex2.client.GpuHost.HOLE) {
					continue;                               // the GPU's scene, checked by scene()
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
