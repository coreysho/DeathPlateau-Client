// Drives the REAL client, logged in to a real (local) server, with no window: the frame is drawn onto
// a BufferedImage and the mouse and keys are handed to the client's own listeners, so everything from
// the AWT event to the pixels on screen is the client's code. See run_resizableshots.py and, for the
// "doll" mode (474's Equipment Stats window, weapon by weapon), run_dollshots.py, and the
// "swaps" mode (the F10 left-click swaps panel with a list too long to fit), run_swapshots.py, and the
// "npctag" mode (Npc indicators' Tag and Tag-All on a real npc), run_npctagshots.py, and the "mta"
// mode (the Mage Training Arena plugin in the Alchemists' Playground and a Telekinetic maze),
// run_mtashots.py.
//
// The same class runs against an older client jar too (everything version-specific is reflection),
// which is how the fixed screen is compared with the client from before resizable mode existed.
//
//   java -Dlostcity.host=127.0.0.1 -Dlostcity.port=43694 -Dlostcity.webport=8694 -Duser.home=<tmp>
//        -cp <client jar><sep><dir of this class> ResizableShots <out dir> <fixed|resizable> <w> <h> <user>
import jagex2.client.Client;
import jagex2.client.MenuSwaps;
import jagex2.dash3d.ClientNpc;
import sign.signlink;

import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import javax.imageio.ImageIO;

public class ResizableShots extends Client {

	static final Object LOCK = new Object();
	static volatile BufferedImage canvas;
	static volatile int frames;
	static volatile long drawNanos;
	static volatile int drawCount;
	/** Pinned camera, applied under the lock before every frame so two runs frame the same view. */
	static volatile boolean pinCamera;
	/**
	 * Compare mode: every frame is drawn without the things that move on their own - npcs, other
	 * players, a flashing tab, a hint arrow - so a frame depends only on the code that drew it and
	 * two runs (two client builds) can be compared pixel for pixel.
	 */
	static volatile boolean still;
	static int pinYaw = Integer.getInteger("shots.yaw", 0).intValue();
	static int pinPitch = 300;
	/**
	 * Click-rate mode: milliseconds of padding added to every frame, to hold a chosen frame rate on
	 * any machine. A slow frame is what makes GameShell's catch-up loop run several update()s per
	 * frame, which is what a dropped click needs.
	 */
	static volatile int slowDrawMs;
	/** update() and useMenuOption() calls: how many updates a frame costs, and what a click did. */
	static volatile int updates;
	static volatile int menuOptions;

	public void update() {
		updates++;
		// ON THE GAME THREAD, which is the whole point: the real logout is called from the client's
		// own update (the logout tab, or the server closing the socket), so calling it from the
		// test thread would time a different thing and race the frame being drawn.
		if (wantLogout) {
			wantLogout = false;
			long t = System.nanoTime();
			this.logout();
			logoutNanos = System.nanoTime() - t;
		}
		super.update();
	}

	/** Set by the logout mode; acted on by the game thread at the top of its next update. */
	static volatile boolean wantLogout;
	/** How long logout() itself took, which is where System.gc() would show up. */
	static volatile long logoutNanos;
	/** While set, every frame is timed and the slow ones are printed. */
	static volatile boolean trace;
	static volatile long traceFrom;
	static volatile int traceFrames;
	static volatile long traceSlowest;

	public void useMenuOption(int option) {
		menuOptions++;
		super.useMenuOption(option);
	}

	/** A real ViewBox window rather than a BufferedImage: every `super.frame != null` branch taken. */
	static final boolean realWindow = Boolean.getBoolean("shots.window");

	public Graphics acquireGraphics() {
		if (realWindow) {
			return super.acquireGraphics();
		}
		int w = this.getWidth();
		int h = this.getHeight();
		if (w <= 0 || h <= 0) {
			w = 765;
			h = 503;
		}
		if (canvas == null || canvas.getWidth() != w || canvas.getHeight() != h) {
			canvas = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		}
		return canvas.createGraphics();
	}

	public URL getCodeBase() {
		try {
			return new URL("http://" + Client.WEB_HOST + ":" + Client.WEB_PORT);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	/** Compare mode: no title-screen flames, whose thread would draw random numbers at its own pace. */
	public void startThread(Runnable thread, int priority) {
		if (thread == this && priority == 2 && Boolean.getBoolean("shots.noflames")) {
			return;
		}
		// shots.normprio: the game thread at normal priority rather than the client's lowest. On a
		// machine whose cores are all busy a lowest-priority thread is starved, and the title screen
		// took over ten minutes to come up.
		if (thread == this && Boolean.getBoolean("shots.normprio")) {
			priority = Thread.NORM_PRIORITY;
		}
		super.startThread(thread, priority);
	}

	public String getHost(int arg0) {
		return "runescape.com";
	}

	public void draw() {
		synchronized (LOCK) {
			if (pinCamera) {
				set("orbitCameraYaw", pinYaw);
				set("orbitCameraPitch", pinPitch);
				set("macroCameraAngle", 0);
				set("macroCameraX", 0);
				set("macroCameraZ", 0);
				set("macroMinimapAngle", 0);
				set("macroMinimapZoom", 0);
				// shots.zoom moves the camera in: -600 is as close as the client allows, 900 as far.
				// A player is sixty pixels tall at 0 and a seam between two garments is not readable
				// there, which is why every early wear shot had to be scaled up afterwards.
				set("cameraZoomOffset", Integer.getInteger("shots.zoom", 0));
			}
			int npcs = 0;
			int players = 0;
			if (still) {
				npcs = geti("npcCount");
				players = geti("playerCount");
				set("npcCount", 0);
				set("playerCount", 0);
				set("flashingTab", -1);
				set("hintType", 0);
				showSelf(false);   // the local player's idle animation runs on the clock
			}
			long t = System.nanoTime();
			try {
				super.draw();
			} finally {
				if (still) {
					set("npcCount", npcs);
					set("playerCount", players);
					showSelf(true);
				}
			}
			long took = System.nanoTime() - t;
			if (this.ingame) {
				drawNanos += took;
				drawCount++;
			}
			frames++;
			if (trace) {
				traceFrames++;
				if (took > traceSlowest) {
					traceSlowest = took;
				}
				// A frame that took longer than three of them is worth a line of its own; at 50fps
				// the loop is meant to come round every 20ms.
				if (took > 60000000L) {
					say(String.format("    frame %d at +%.2fs took %.2fs  (ingame=%s titleState=%d titleArt=%s)",
						Integer.valueOf(traceFrames), Double.valueOf((System.nanoTime() - traceFrom) / 1e9),
						Double.valueOf(took / 1e9), get("ingame"), Integer.valueOf(geti("titleScreenState")),
						Boolean.valueOf(get("imageTitle4") != null)));
				}
			}
		}
		// Outside the lock: the padding is meant to slow the game thread's frame, not to keep the
		// test thread out of the canvas for that long.
		int pad = slowDrawMs;
		if (pad > 0) {
			try {
				Thread.sleep(pad);
			} catch (InterruptedException ignored) {
			}
		}
	}

	// ------------------------------------------------------------------------------ reflection
	static ResizableShots app;
	static int bankId = -1;

	static Field field(String name) {
		for (Class<?> c = app.getClass(); c != null; c = c.getSuperclass()) {
			try {
				Field f = c.getDeclaredField(name);
				f.setAccessible(true);
				return f;
			} catch (NoSuchFieldException ignored) {
			}
		}
		throw new RuntimeException("no field " + name);
	}

	static Object get(String name) {
		try {
			return field(name).get(app);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	static Object staticField(String name) {
		return get(name);
	}

	static int geti(String name) {
		return ((Number) get(name)).intValue();
	}

	static void set(String name, Object v) {
		try {
			field(name).set(app, v);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	static Object call(String name, Object... args) {
		try {
			for (Class<?> c = app.getClass(); c != null; c = c.getSuperclass()) {
				for (Method m : c.getDeclaredMethods()) {
					if (m.getName().equals(name) && m.getParameterTypes().length == args.length) {
						m.setAccessible(true);
						return m.invoke(app, args);
					}
				}
			}
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
		throw new RuntimeException("no method " + name);
	}

	static void seedRandom(long seed) throws Exception {
		Field f = Class.forName("java.lang.Math$RandomNumberGeneratorHolder").getDeclaredField("randomNumberGenerator");
		f.setAccessible(true);
		((Random) f.get(null)).setSeed(seed);
	}

	// ------------------------------------------------------------------------------ input
	static void hover(int x, int y) {
		app.mouseMoved(new MouseEvent(app, MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), 0, x, y, 0, false));
	}

	static void click(int x, int y, boolean right) throws Exception {
		hover(x, y);
		waitFrames(2);
		int button = right ? MouseEvent.BUTTON3 : MouseEvent.BUTTON1;
		app.mousePressed(new MouseEvent(app, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), 0, x, y, 1, false, button));
		waitFrames(2);
		app.mouseReleased(new MouseEvent(app, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(), 0, x, y, 1, false, button));
		waitFrames(3);
	}

	/**
	 * A click on a row of the F9 panel. One click, once: the panel reads the mouse in the DRAW phase
	 * (handleInput is called from drawGame), and this used to need up to eight tries because
	 * GameShell's catch-up loop runs several update()s per frame at 1920x1080 and cleared the press
	 * before the frame that would have read it - see GameShell.heldClickButton and the clicks mode.
	 */
	static boolean clickSettingsRow(int row, String field) throws Exception {
		Object was = call(field);
		openSettings();
		int[] at = settingsRowAt(row);
		click(at[0], at[1], false);
		waitFrames(20);
		return !was.equals(call(field));
	}

	/** Where a row of the open F9 panel is, in window coordinates. */
	static int[] settingsRowAt(int row) throws Exception {
		int hdr = ((Number) staticField("QOL_PANEL_HEADER_H")).intValue();
		int rh = ((Number) staticField("QOL_PANEL_ROW_H")).intValue();
		return new int[] {
			((Number) call("qolPanelX")).intValue() + ((Number) layoutField("vpScreenX")).intValue() + 60,
			((Number) call("qolPanelY")).intValue() + ((Number) layoutField("vpScreenY")).intValue() + hdr + row * rh + rh / 2
		};
	}

	/**
	 * F9 until the settings panel is actually open. It closes itself whenever an interface it would
	 * be buried under appears, so a panel opened twenty frames ago may not be there any more.
	 */
	static void openSettings() throws Exception {
		for (int i = 0; i < 4; i++) {
			if (((Boolean) get("qolPanelOpen")).booleanValue()) {
				return;
			}
			key(KeyEvent.VK_F9, (char) 0);
			waitFrames(4);
		}
		say("FAIL the F9 settings panel would not stay open");
	}

	static void key(int code, char ch) {
		app.keyPressed(new KeyEvent(app, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, code, ch));
		app.keyReleased(new KeyEvent(app, KeyEvent.KEY_RELEASED, System.currentTimeMillis(), 0, code, ch));
	}

	static void type(String s) throws Exception {
		for (char c : s.toCharArray()) {
			key(KeyEvent.getExtendedKeyCodeForChar(c), c);
			waitFrames(1);
		}
	}

	/**
	 * Type a command and SEND WHAT WAS MEANT. The client meters the keys it takes per frame, so a
	 * typed string loses characters - "::setstat atack 99" is a real line out of an earlier run of
	 * this file, and the cape mode's four-pass stat loop exists because of it. A mangled ::setstat
	 * merely does nothing; a mangled ::anim names a sequence that does not exist, nothing plays,
	 * and the run then reports that the client "never played anything", which reads as a fault in
	 * the animation rather than in the typing.
	 *
	 * So the box is cleared, typed into and read back before Enter: what the client HAS is what
	 * gets sent, or it is typed again.
	 */
	static void command(String cmd) throws Exception {
		for (int attempt = 0; attempt < 5; attempt++) {
			set("chatTyped", "");
			waitFrames(1);
			type(cmd);
			waitFrames(3);
			String got = String.valueOf(get("chatTyped"));
			if (cmd.equals(got)) {
				key(KeyEvent.VK_ENTER, '\n');
				waitFrames(5);
				return;
			}
			say("retyping (got '" + got + "' for '" + cmd + "')");
		}
		say("FAIL could not type '" + cmd + "'");
		set("chatTyped", "");
	}

	// ------------------------------------------------------------------------------ waiting
	static void waitFrames(int n) throws InterruptedException {
		int until = frames + n;
		long give = System.currentTimeMillis() + 20000L;
		while (frames < until && System.currentTimeMillis() < give) {
			Thread.sleep(5);
		}
	}

	interface Cond {
		boolean ok();
	}

	static void waitFor(String what, long ms, Cond c) throws Exception {
		long give = System.currentTimeMillis() + ms;
		while (!c.ok()) {
			if (System.currentTimeMillis() > give) {
				String why = "";
				try {
					why = " (login screen says: " + get("loginMessage0") + " / " + get("loginMessage1") + ")";
				} catch (RuntimeException ignored) {
				}
				throw new RuntimeException("timed out waiting for " + what + why);
			}
			Thread.sleep(20);
		}
	}

	// ------------------------------------------------------------------------------ output
	static File out;
	static PrintWriter log;

	static void say(String s) {
		System.out.println(s);
		log.println(s);
		log.flush();
	}

	/** ESC the right-click menu and any chat dialogue, so a frame is a frame of the SCENE. */
	static void clearOverlays() throws Exception {
		try {
			Object vis = get("menuVisible");
			if (vis instanceof Boolean && ((Boolean) vis).booleanValue()) {
				key(KeyEvent.VK_ESCAPE, (char) 27);
				waitFrames(2);
			}
		} catch (RuntimeException ignored) {
		}
	}

	static void shot(String name) throws Exception {
		if (realWindow && canvas == null) {
			say("  (no shot: " + name + " - the frame went to a real window)");
			return;
		}
		waitFrames(3);
		BufferedImage copy;
		synchronized (LOCK) {
			BufferedImage c = canvas;
			copy = new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB);
			Graphics2D g = copy.createGraphics();
			g.drawImage(c, 0, 0, null);
			g.dispose();
		}
		ImageIO.write(copy, "png", new File(out, name + ".png"));
		say("shot " + name + ".png " + copy.getWidth() + "x" + copy.getHeight());
	}

	static List<String> menu() {
		List<String> rows = new ArrayList<String>();
		synchronized (LOCK) {
			String[] opts = (String[]) get("menuOption");
			int size = geti("menuSize");
			for (int i = size - 1; i >= 0; i--) {
				rows.add(opts[i].replaceAll("@...@", ""));
			}
		}
		return rows;
	}

	static boolean hasMethod(String name) {
		for (Class<?> c = app.getClass(); c != null; c = c.getSuperclass()) {
			for (Method m : c.getDeclaredMethods()) {
				if (m.getName().equals(name)) {
					return true;
				}
			}
		}
		return false;
	}

	// ------------------------------------------------------------------------------ the run
	public static void main(String[] args) {
		try {
			run(args);
		} catch (Throwable e) {
			e.printStackTrace();
			if (log != null) {
				e.printStackTrace(log);
				log.close();
			}
			System.exit(1);
		}
	}

	static void run(String[] args) throws Exception {
		out = new File(args[0]);
		out.mkdirs();
		String mode = args[1];
		int w = Integer.parseInt(args[2]);
		int h = Integer.parseInt(args[3]);
		String user = args[4];
		String prefix = args.length > 5 ? args[5] : mode + "_" + w + "x" + h;
		log = new PrintWriter(new FileWriter(new File(out, prefix + ".log")));
		// "modern" is the same run as "resizable", in Old School's modern layout instead of its classic one
		boolean modern = mode.equals("modern") || mode.equals("swapsmodern")
			|| mode.equals("walkaway") && Boolean.getBoolean("shots.modern");
		// "swapsclassic" and "swapsmodern" are the swaps mode in the two resizable layouts, so the
		// F10 panel is seen in the fixed frame that cannot grow and in the windows that can.
		boolean resizable = modern || mode.equals("resizable") || mode.equals("drawdist") || mode.equals("title")
			// the logout mode in a window, because that is where it was reported and the fixed
			// screen has no surround to be left looking at
			|| mode.equals("logout")
			// wear mode too: a player is sixty pixels tall in the fixed 512x334 viewport and the
			// thing being judged is a seam between two garments. A bigger window is a bigger him.
			|| mode.equals("cape")
			|| mode.equals("swapsclassic")
			// Zulrah is a five-tile snake in a horseshoe arena: the fixed 765x503 box shows its head
			// and nothing of the platform its clouds are on.
			|| mode.equals("zulrah")
			// and weaponanim for the cape mode's reason: the thing being judged is a pose, and in
			// the fixed viewport the whole player is sixty pixels tall.
			|| mode.equals("weaponanim")
			// and walkaway, because a bank only has scene around it in a window bigger than 512x334
			|| mode.equals("walkaway")
			// and Bank tags' taller bank, whose tag column grows with it
			|| mode.equals("banktagsresizable")
			// and the worn items view in the same taller bank
			|| mode.equals("bankwornresizable")
			// and the arena: a cupboard row and a whole maze are more than 512x334 shows
			|| mode.equals("mta");
		// 383 is straight down and 128 is nearly level. The interface modes want the steep default,
		// which keeps the scene out of the way; a boss wants to be looked AT, so the zulrah mode sits
		// low enough to see the snake stand up out of the water and the clouds lie on the floor.
		pinPitch = Integer.getInteger("shots.pitch",
			mode.equals("compare") ? 383 : mode.equals("zulrah") ? 160 : 300);

		seedRandom(377);
		// The local server's own (throwaway) login key, not the live world's.
		String rsan = System.getProperty("shots.rsan");
		if (rsan != null) {
			Client.LOGIN_RSAN = new java.math.BigInteger(rsan.trim());
		}
		Client.nodeId = 10;
		Client.portOffset = 0;
		Client.setHighMem();
		Client.membersWorld = true;
		signlink.storeid = 33;              // its own cache folder, never the player's
		signlink.startpriv(InetAddress.getLocalHost());
		// WAIT FOR THE FILE STORE, or this races it. signlink opens main_file_cache.dat on its own
		// thread; the client copies that handle into fileStreams the first time it talks to the
		// server, and whichever gets there first decides whether this run has a cache at all. A run
		// that loses the race behaves like a player's first ever launch - nothing cached, so the
		// world map's background fetch refuses to mark anything - and reports it as the client's
		// behaviour rather than as a hundred milliseconds of its own.
		for (int waited = 0; waited < 200 && sign.signlink.cache_dat == null; waited++) {
			Thread.sleep(25L);
		}

		app = new ResizableShots();
		app.setSize(w, h);
		if (realWindow) {
			// The player's own path: a frame, its rail, and a Graphics that belongs to the screen.
			app.initApplication(h, w);
		} else {
			app.initApplet(765, 503);
		}
		if (app.graphics == null) {
			synchronized (LOCK) {
				app.graphics = app.acquireGraphics();
			}
		}
		if (resizable) {
			// Layout.CLASSIC is 1, Layout.MODERN 2
			call("setDisplayMode", Integer.valueOf(modern ? 2 : 1));
		}
		// shots.titlewait (seconds): a first run against a new server fills an empty file store before
		// the title screen, and on a busy machine that is longer than the two minutes allowed here
		waitFor("the title screen", 1000L * Integer.getInteger("shots.titlewait", 120).intValue(),
			() -> geti("titleScreenState") == 0 && frames > 20 && get("imageTitle4") != null);
		waitFrames(10);
		shot(prefix + "_title");
		if (mode.equals("title")) {
			// the login box too, so the fill is judged with what sits on top of it
			int tx = resizable ? (Math.max(w, 765) - 765) / 2 : 0;
			int ty = resizable ? (Math.max(h, 503) - 503) / 2 : 0;
			click(tx + 765 / 2 + 80, ty + 503 / 2 + 40, false);
			waitFor("the login box", 5000, () -> geti("titleScreenState") == 2);
			waitFrames(10);
			shot(prefix + "_loginbox");
			say("done");
			log.close();
			System.exit(0);
		}

		dollUser = user;
		winW = w;
		winH = h;
		winResizable = resizable;
		logIn(user, resizable, w, h);

		// A quiet spot (nobody walks through it) so a frame can be compared with another run's.
		command("::tele " + System.getProperty("shots.tele", "0,50,50,22,22"));
		waitFrames(100);
		waitFor("the scene", 30000, () -> geti("sceneState") == 2);
		pinCamera = true;
		// The random bits of a session: the colour table's jitter and the minimap's wall colours.
		// Reseeded here, after the title screen's flame thread has stopped, and re-rolled in the same
		// order in every run, so the pixels depend on the code and not on the thread timing.
		synchronized (LOCK) {
			seedRandom(4242);
			jagex2.graphics.Pix3D.initColourTable(0.8D);
			call("createMinimap", geti("currentLevel"));
			set("redrawFrame", true);
		}
		hover(-1, -1);
		app.mouseExited(new MouseEvent(app, MouseEvent.MOUSE_EXITED, System.currentTimeMillis(), 0, -1, -1, 0, false));
		waitFrames(60);
		if (mode.equals("compare")) {
			compare(prefix);
			return;
		}
		if (mode.equals("toggle")) {
			toggle(prefix);
			return;
		}
		if (mode.equals("logout")) {
			logoutTiming(prefix);
			return;
		}
		if (mode.equals("drawdist")) {
			drawDistances(prefix, w, h);
			return;
		}
		if (mode.equals("clicks")) {
			clickRates(prefix);
			return;
		}
		if (mode.equals("doll")) {
			doll(prefix);
			return;
		}
		if (mode.equals("kits")) {
			kits(prefix);
			return;
		}
		if (mode.equals("milestones")) {
			milestones(prefix);
			return;
		}
		if (mode.equals("walkaway")) {
			walkAway(prefix);
			return;
		}
		if (mode.equals("broadcastlook")) {
			broadcastlook(prefix);
			return;
		}
		/*
		 * WEAR MODE: dress a player in what shots.wear names and photograph him from four sides with
		 * the CLIENT'S OWN RENDERER.
		 *
		 * WHY IT EXISTS. tools/wearrender.py in the content repo answers "does this garment show
		 * through that one" by reimplementing Model.method382 in python. It is a good tool and it
		 * was wrong about the same question five times running in October 2026 - eight passes of
		 * worn-model priorities shipped on its numbers and every one was reported still clipping
		 * from the game, until the lot was reverted. Two of its errors are known and fixed; the
		 * third is that it is not the client. This is the client.
		 *
		 * A fresh account starts in the tutorial, where there is no inventory tab, so the first run
		 * on a new name marks the tutorial complete and says to run again; the tabs arrive at the
		 * next login. After that it sets all 23 stats (a Max cape asks for 99 in every one), gives
		 * and wears each item, and takes a full frame and a scaled crop at each yaw.
		 *
		 *   -Dshots.wear=max_cape,armadyl_chestplate   what to put on, in order
		 *   -Dshots.yaws=0,512,1024,1536               0 is his face, 1024 his back
		 *   -Dshots.pitch=300                          128 is nearly level, 383 straight down
		 */
		// What the character design screen is made of, so wear mode can drive it. A player at
		// %tutorial 0 is handed that screen at login with allowdesign on (tutorial.rs2), which is the
		// only door to it short of a house with a wardrobe in it.
		if (mode.equals("design")) {
			if (geti("viewportInterfaceId") == -1) {
				command("::setvar tutorial 0");
				waitFrames(30);
				say("put back to the start of the tutorial - run again to see the design screen");
			} else {
				shot(prefix + "_design");
				dumpMain();
			}
			say("done");
			log.close();
			System.exit(0);
		}
		if (mode.equals("cape")) {
			set("selectedTab", Integer.valueOf(3));
			set("redrawSidebar", Boolean.TRUE);
			set("redrawSideicons", Boolean.TRUE);
			waitFrames(20);
			// A fresh account starts in the tutorial and login.rs2 only hands out the tabs once
			// %tutorial has reached ^tutorial_complete, so this run sets it and the next one works.
			command("::setvar tutorial 1000");
			waitFrames(30);
			if (((int[]) get("tabInterfaceId"))[3] == -1) {
				say("account set up (tutorial marked complete) - run again to wear and photograph");
				log.close();
				System.exit(0);
			}
			String[] all = { "attack", "defence", "strength", "hitpoints", "ranged", "prayer", "magic",
				"cooking", "woodcutting", "fletching", "fishing", "firemaking", "crafting", "smithing",
				"mining", "herblore", "agility", "thieving", "slayer", "farming", "runecraft",
				"construction", "hunter" };
			// CHECKED RATHER THAN SENT AND HOPED FOR. Twenty-three commands in a row do not all
			// arrive - the client meters what it sends per tick - and a Max cape asks for 99 in
			// every one of them, so a single dropped command is the difference between wearing it
			// and "You need level 99 in all 23 skills". Each is confirmed against the client's own
			// skillBaseLevel and sent again if it did not take.
			for (int pass = 0; pass < 4; pass++) {
				int missing = 0;
				for (int i = 0; i < all.length; i++) {
					if (((int[]) get("skillBaseLevel"))[i] >= 99) {
						continue;
					}
					missing++;
					command("::setstat " + all[i] + " 99");
					waitFrames(6);
				}
				if (missing == 0) {
					break;
				}
				waitFrames(20);
			}
			int low = 0;
			for (int i = 0; i < all.length; i++) {
				if (((int[]) get("skillBaseLevel"))[i] < 99) {
					low++;
				}
			}
			if (low > 0) {
				say("FAIL " + low + " of 23 stats would not go to 99");
			}
			waitFrames(20);
			for (String item : System.getProperty("shots.wear", "max_cape").split(",")) {
				item = item.trim();
				if (item.isEmpty()) {
					continue;
				}
				command("::give " + item);
				waitFrames(25);
				int[] at = invSlotAt(-1);
				click(at[0], at[1], false);
				waitFrames(30);
				say("wore " + item);
			}
			waitFrames(60);
			// A STILL IS NOT ENOUGH, and finding that out cost two reverts. The arm's vertices are
			// driven by a transform group, so a sleeve that clears a glove in the rest pose does not
			// clear it once the forearm swings, and two shoulder plates that sort correctly standing
			// can swap over through the walk cycle. shots.frames samples the player WHILE HE MOVES:
			// he is sent walking and photographed every shots.every client frames, so the answer
			// comes from the poses the game actually draws rather than from the one he happens to be
			// standing in.
			int frames = Integer.getInteger("shots.frames", 0).intValue();
			int every = Integer.getInteger("shots.every", 4).intValue();
			for (String yaw : System.getProperty("shots.yaws", "0,512,1024,1536").split(",")) {
				pinYaw = Integer.parseInt(yaw.trim()) & 0x7FF;
				waitFrames(12);
				String tag = prefix + "_y" + yaw.trim();
				if (frames <= 0) {
					shot(tag);
					zoomShot(tag + "_zoom", 512 / 2, 334 / 2 - 22, 76, 96, 5);
					continue;
				}
				for (int f = 0; f < frames; f++) {
					// Re-issued every few shots: one click walks a few tiles and he stops, and a
					// standing player is the thing this mode exists to avoid.
					if (f % 6 == 0) {
						walkABit(f);
					}
					waitFrames(every);
					shot(tag + "_f" + (f < 10 ? "0" : "") + f);
				}
			}
			say("done");
			log.close();
			System.exit(0);
		}
		if (mode.startsWith("swaps")) {
			swaps(prefix);
			return;
		}
		if (mode.equals("npctag")) {
			npcTag(prefix);
			return;
		}
		if (mode.equals("mta")) {
			mta(prefix);
			return;
		}
		if (mode.startsWith("banktags")) {
			bankTags(prefix);
			return;
		}
		if (mode.startsWith("bankworn")) {
			bankWorn(prefix);
			return;
		}
		if (mode.equals("worldmap")) {
			worldmap(prefix);
			return;
		}
		if (mode.equals("puzzle")) {
			puzzle(prefix);
			return;
		}
		if (mode.equals("mapcost")) {
			mapcost(prefix);
			return;
		}
		if (mode.equals("mapwindow")) {
			mapwindow(prefix);
			return;
		}
		if (mode.equals("zulrah")) {
			zulrah(prefix);
			return;
		}
		if (mode.equals("weaponanim")) {
			weaponanim(prefix);
			return;
		}
		shot(prefix + "_game");
		waitFrames(25);
		shot(prefix + "_game2");

		// performance: average drawGame time over 200 frames
		drawNanos = 0;
		drawCount = 0;
		waitFrames(200);
		say(String.format("draw: %.2f ms/frame over %d frames at %dx%d (%s)", drawNanos / 1e6 / Math.max(1, drawCount), drawCount, w, h, mode));

		// a menu on the scene: right-click the middle of the viewport
		int vx = resizable ? w / 2 - 100 : 4 + 256;
		int vy = resizable ? (h - 165) / 2 : 4 + 167;
		click(vx, vy, true);
		say("menu open: " + get("menuVisible") + " area " + get("menuArea") + " rows " + menu());
		shot(prefix + "_menu");
		key(KeyEvent.VK_ESCAPE, (char) 27);
		click(vx + 400 > w ? 5 : vx + 400, 5, false);  // click away from the menu to close it
		set("menuVisible", false);
		waitFrames(5);

		// an interface: the bank
		openBank();
		bankId = geti("viewportInterfaceId");
		waitFrames(20);
		shot(prefix + "_bank");
		if (resizable) {
			// a right-click inside the bank's item grid, in window coordinates: the bank is centred in
			// the open area. Well inside the grid under either bank layout - the 8x5 one in a 488x305
			// window at (12,20), and the 12x6 one in a 506x328 window at (3,3) that replaced it.
			int mainX = ((Number) layoutField("mainX")).intValue();
			int mainY = ((Number) layoutField("mainY")).intValue();
			click(mainX + 120, mainY + 130, true);
			say("bank slot menu: area " + get("menuArea") + " " + menu());
			shot(prefix + "_bankmenu");
			set("menuVisible", false);
		}
		key(KeyEvent.VK_ESCAPE, (char) 27);
		waitFrames(10);
		if (geti("viewportInterfaceId") != -1) {
			call("closeInterfaces");
			waitFrames(10);
		}

		if (resizable) {
			resizableChecks(w, h, prefix);
		}
		say("done");
		log.close();
		System.exit(0);
	}

	/**
	 * A treasure trail puzzle box, opened in a real game.
	 *
	 * THE ONE THING NEITHER A TEST NOR A PREVIEW CAN SAY. ClueTest proves the solver solves, and
	 * run_puzzlepreview proves the overlay draws on a grid - but both build the window
	 * themselves. Whether the SERVER fills the grid the client is looking at only a real login
	 * can answer, and for as long as the puzzle box has existed the answer was no: the content
	 * transmitted the pieces to trail_puzzle:com_3, the Hint button, which is a model and has no
	 * inventory array. The client wrote into it anyway, readPacket threw, and its catch calls
	 * logout(). So the check that matters here is "still logged in", and it is a check that
	 * fails by the client being gone.
	 *
	 * Run it against an engine packed from the FIXED content and the window fills; run it
	 * against one packed from the old line and this run ends on the login screen.
	 */
	static void puzzle(String prefix) throws Exception {
		String box = System.getProperty("shots.box", "trail_clue_hard_riddle014_puzzlebox");
		// SIGNLINK'S ERROR REPORT BLOCKS FOREVER IN THIS DRIVER, and that matters here because
		// the thing being watched for is what the client does AFTER a packet throws. The catch
		// at the bottom of readPacket calls signlink.reporterror and then logout(); reporterror
		// hands the URL to signlink's own thread and spins until that thread takes it - and in
		// this driver that thread died at startup on a MidiPlayer it has no audio device for.
		// So the game thread stops inside the report and logout() is never reached, which is
		// the harness, not the client. Turned off, the report returns at once the way it does
		// in a real client that cannot reach the error page, and what follows is the client's.
		sign.signlink.reporterror = false;
		set("selectedTab", Integer.valueOf(3));
		set("redrawSidebar", Boolean.TRUE);
		set("redrawSideicons", Boolean.TRUE);
		waitFrames(20);
		// A fresh account starts in the tutorial and login.rs2 only hands out the tabs once
		// %tutorial has reached ^tutorial_complete, so this run sets it and the next one works.
		command("::setvar tutorial 1000");
		waitFrames(30);
		if (tabInterface(3) == -1) {
			say("account set up (tutorial marked complete) - run again to open a puzzle box");
			log.close();
			System.exit(0);
		}

		// THE CLUE PLUGIN IS OFF BY DEFAULT, like eleven of the sixteen: a built-in only starts
		// itself if its descriptor says enabledByDefault, and this one does not. Without this
		// the window opens with no numbers on it and the picture proves half of nothing.
		say(enablePlugin("clue-scroll") ? "clue plugin on" : "FAIL no clue plugin to turn on");
		waitFrames(10);

		command("::give " + box);
		waitFrames(30);
		int[] at = invSlotAt(-1);
		if (at == null) {
			say("FAIL ::give " + box + " put nothing in the inventory");
			say("done");
			log.close();
			System.exit(1);
		}
		shot(prefix + "_bag");

		click(at[0], at[1], false);
		waitFrames(40);

		// LOGGED IN IS THE FIRST QUESTION, because the bug's symptom is not a bad window - it is
		// no client. Everything below only means anything if this passed.
		boolean here = ((Boolean) get("ingame")).booleanValue();
		say((here ? "ok  " : "FAIL") + " still logged in after opening the box");
		if (!here) {
			say("        the packet that filled the window threw and readPacket logged out:"
				+ " this engine is packed from content that transmits to the wrong component");
			shot(prefix + "_loggedout");
			say("done");
			log.close();
			System.exit(1);
		}

		// A CLIENT FROM BEFORE THE SOLVER HAS NO SUCH TABLE, and this mode is run against one on
		// purpose - to see what the old line did to the client players actually have. Without
		// it the two checks below cannot be asked, and saying so is the honest answer.
		int window;
		try {
			window = puzzleInt("WINDOW");
		} catch (ClassNotFoundException older) {
			say("this client build has no puzzle table, so the window and grid are not checked");
			shot(prefix + "_open");
			say("done");
			log.close();
			System.exit(0);
			return;
		}
		int open = geti("viewportInterfaceId");
		say((open == window ? "ok  " : "FAIL") + " the puzzle window is open (" + open
			+ ", wanted " + window + ")");

		// AND THE GRID HAS THE PIECES IN IT, which is the half the transmit decides. A window
		// that opens with twenty-five empty cells is exactly what the old line produced on any
		// client that survived the packet.
		int[] slots = gridSlots();
		int filled = 0;
		for (int i = 0; slots != null && i < slots.length; i++) {
			if (slots[i] > 0) {
				filled++;
			}
		}
		say((filled == 24 ? "ok  " : "FAIL") + " the server filled the grid (" + filled
			+ " of 24 cells hold a piece)");

		waitFrames(25);
		shot(prefix + "_open");
		say("done");
		log.close();
		System.exit(0);
	}

	// ------------------------------------------------------------------------------ mta

	/**
	 * THE MAGE TRAINING ARENA PLUGIN IN THE REAL ARENA. The arena sends the client nothing about its
	 * rotations, so the plugin learns them from what the player sees: here the player searches a
	 * cupboard in the Alchemists' Playground through the client's own right-click menu, again and
	 * again, until the plugin has seen the values move round and pinned the clock - which is up to a
	 * minute of searching, as it is for a player. Then he logs in again standing in a Telekinetic
	 * maze, where the server puts the maze's statue back (mta_theatre_login), and the solver draws.
	 */
	static void mta(String prefix) throws Exception {
		command("::setvar tutorial 1000");
		command("::setstat magic 99");
		command("::tele " + System.getProperty("shots.alch", "2,52,150,32,33"));
		waitFrames(40);
		relog();
		if (!enablePlugin("mta")) {
			say("FAIL there is no Mage Training Arena plugin to turn on");
			finish(1);
		}
		waitFrames(10);
		Object plugin = pluginOf("mta");
		int fails = 0;
		command("::clearinv inv");
		waitFrames(20);

		// ---- THE ALCHEMISTS' PLAYGROUND: one cupboard, searched until the clock is pinned. He stands
		// on the square a search is made from (the boots' cupboard, forceapproach north), so a search
		// costs no walk; each one is a reading.
		Object clock = privateField(plugin, "alchClock");
		int searches = 0;
		long give = System.currentTimeMillis() + 420000L;
		while (!mtaPinned(clock) && System.currentTimeMillis() < give && searches < 60) {
			// each search puts its item in the pack; a full one is "You have no room" and no reading
			if (searches > 0 && searches % 20 == 0) {
				command("::clearinv inv");
				waitFrames(10);
			}
			// the newest chat line, by identity: two searches in one round say the same words
			final Object before = ((String[]) get("messageText"))[0];
			if (!mtaSearch(plugin, 10783)) {
				say("     (no Search on that cupboard from here)");
				waitFrames(20);
				searches++;
				continue;
			}
			searches++;
			try {
				waitFor("the cupboard's line", 30000, () -> {
					String line = ((String[]) get("messageText"))[0];
					return line != before && line != null && line.startsWith("You find");
				});
			} catch (RuntimeException e) {
				say("     (search " + searches + " said nothing)");
			}
			waitFrames(5);
		}
		boolean pinned = mtaPinned(clock);
		say((pinned ? "ok   " : "FAIL ") + "the alchemy clock is pinned after " + searches + " searches");
		fails += pinned ? 0 : 1;
		// the last search's menu shut and the mouse off the scene, so the frame is the plugin's
		clearOverlays();
		hover(canvas.getWidth() - 20, canvas.getHeight() - 20);
		waitFrames(20);
		shot(prefix + "_alchemy");

		// ---- A TELEKINETIC MAZE: logged in again on maze 1's south side, so the server puts the
		// statue at the maze's start and the camera, centred on him, has the maze north of him.
		command("::clearinv inv");
		command("::tele " + System.getProperty("shots.maze", "0,52,151,15,10"));
		waitFrames(40);
		relog();
		long until = System.currentTimeMillis() + 30000L;
		while (System.currentTimeMillis() < until && ((Number) privateField(plugin, "statueX")).intValue() < 0) {
			waitFrames(5);
		}
		int sx = ((Number) privateField(plugin, "statueX")).intValue();
		int maze = ((Number) privateField(plugin, "mazeIndex")).intValue();
		say((sx >= 0 && maze >= 0 ? "ok   " : "FAIL ") + "the plugin sees maze " + (maze + 1) + "'s statue (x " + sx + ")");
		fails += sx >= 0 && maze >= 0 ? 0 : 1;
		pinPitch = Integer.getInteger("shots.mazepitch", 383).intValue();
		// out far enough for the whole maze: it lies south-west of the casting square, twelve tiles a side
		System.setProperty("shots.zoom", String.valueOf(Integer.getInteger("shots.mazezoom", -600)));
		hover(canvas.getWidth() - 20, canvas.getHeight() - 20);
		waitFrames(30);
		shot(prefix + "_telekinetic");

		say(fails == 0 ? "ALL PASS" : fails + " FAILED");
		finish(fails == 0 ? 0 : 1);
	}

	static Object privateField(Object o, String name) throws Exception {
		for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
			try {
				Field f = c.getDeclaredField(name);
				f.setAccessible(true);
				return f.get(o);
			} catch (NoSuchFieldException ignored) {
			}
		}
		throw new RuntimeException("no field " + name);
	}

	static boolean mtaPinned(Object clock) throws Exception {
		Method m = clock.getClass().getDeclaredMethod("pinned");
		m.setAccessible(true);
		return ((Boolean) m.invoke(clock)).booleanValue();
	}

	/**
	 * A right-click on this cupboard where the camera draws it, and its Search row chosen. Aimed with
	 * the plugin's own context: the loc's tile from findLocs, projected a little above the floor.
	 */
	static int[] mtaHit;

	static boolean mtaSearch(Object plugin, int locId) throws Exception {
		Object ctx = privateField(plugin, "ctx");
		List<?> locs = (List<?>) ctx.getClass().getMethod("findLocs", int[].class).invoke(ctx, new int[] { locId });
		if (locs.isEmpty()) {
			return false;
		}
		Object loc = locs.get(0);
		int tx = loc.getClass().getField("sceneTileX").getInt(loc);
		int tz = loc.getClass().getField("sceneTileZ").getInt(loc);
		int px;
		int py;
		synchronized (LOCK) {
			ctx.getClass().getMethod("projectTile", int.class, int.class, int.class)
				.invoke(ctx, Integer.valueOf(tx), Integer.valueOf(tz), Integer.valueOf(80));
			px = ((Number) ctx.getClass().getMethod("getProjectedX").invoke(ctx)).intValue();
			py = ((Number) ctx.getClass().getMethod("getProjectedY").invoke(ctx)).intValue();
		}
		if (px < 0) {
			return false;
		}
		int vx = ((Number) layoutField("vpScreenX")).intValue();
		int vy = ((Number) layoutField("vpScreenY")).intValue();
		// The loc's tile is its south-west corner and the cupboard stands on more than one, so the
		// projected point can be the floor beside it: rings outward from it until a menu says Search.
		List<int[]> nudges = new ArrayList<int[]>();
		for (int r = 0; r <= 60; r += 12) {
			for (int dy = -r; dy <= r; dy += 12) {
				for (int dx = -r; dx <= r; dx += 12) {
					if (Math.max(Math.abs(dx), Math.abs(dy)) == r) {
						nudges.add(new int[] { dx, dy });
					}
				}
			}
		}
		// where the last Search was found first: he does not move between searches
		if (mtaHit != null) {
			nudges.add(0, new int[] { mtaHit[0] - px, mtaHit[1] - py });
		}
		for (int[] d : nudges) {
			clearOverlays();
			click(vx + px + d[0], vy + py + d[1], true);
			waitFrames(3);
			Integer row = menuRowOf("Search");
			if (row != null) {
				mtaHit = new int[] { px + d[0], py + d[1] };
				synchronized (LOCK) {
					call("useMenuOption", row);
				}
				waitFrames(5);
				return true;
			}
			key(KeyEvent.VK_ESCAPE, (char) 27);
			waitFrames(2);
		}
		return false;
	}

	// ------------------------------------------------------------------------------ npctag

	/**
	 * NPC INDICATORS' TAG AND TAG-ALL, on real npcs the server sent. Run where two npcs share a name
	 * (-Dshots.tele, a cow field): the scene is swept with the mouse for two of them, each is
	 * shift-right-clicked through the client's own showContextMenu, and the rows are chosen by a
	 * click on where the menu drew them. What is checked is what the plugin holds afterwards - which
	 * npc index is tagged, what the names setting says - and a frame after each step is the picture.
	 *
	 * Then the npc leaves: a teleport away empties the client's npc list, and a teleport back brings
	 * the same cows in again - with the same indices, the server's own npc numbers - and none of them
	 * may come back marked.
	 */
	/**
	 * Bank tags on the real bank: a stocked bank, tag tabs down its left side, one opened, a withdraw
	 * from it, an item dragged onto a tab, a tab's menu and a layout with a faded item - fixed, or in a
	 * resizable window with "banktagsresizable". Every gesture goes through the client's own mouse
	 * listeners, and the withdraw and the drop are judged by what the server and the plugin did.
	 */
	static void bankTags(String prefix) throws Exception {
		// Out of the tutorial for good, off its island and logged in again: the tutorial's own
		// chatbox is up until then, and the bank takes no deposits under it.
		command("::setvar tutorial 1000");
		command("::tele 0,50,50,22,22");
		waitFrames(40);
		relog();
		if (!enablePlugin("bank-tags")) {
			say("FAIL there is no Bank tags plugin to turn on");
			finish(1);
		}
		waitFrames(10);
		Object plugin = pluginOf("bank-tags");
		int fails = 0;

		// A BANK WITH THINGS IN IT: the last run's emptied, then a pack of kit, food and tools put in.
		// Given with the bank open: a throwaway account is still in the tutorial and has no inventory
		// tab, so the bank's own inventory side is where the pack can be read and deposited from.
		command("::wipebank confirm");
		waitFrames(20);
		openBank();
		waitFrames(30);
		depositPack(); // whatever leaving the tutorial handed out
		command("::wipebank confirm"); // which closes the bank
		waitFrames(20);
		openBank();
		waitFrames(30);
		String[] stock = { "rune_scimitar", "rune_dagger", "rune_full_helm", "rune_platebody", "rune_platelegs",
			"rune_kiteshield", "lobster", "swordfish", "shark", "cake", "bronze_pickaxe", "bronze_axe", "tinderbox",
			"hammer", "knife", "chisel", "needle", "shears" };
		for (String name : stock) {
			// each waited for, and sent again if the world dropped it on a slow tick
			final int before = packUsed();
			for (int attempt = 0; attempt < 3 && packUsed() == before; attempt++) {
				command("::give " + name);
				try {
					waitFor("the " + name, 4000, () -> packUsed() > before);
				} catch (RuntimeException e) {
					say("  no " + name + " yet (" + packUsed() + " in the pack)");
				}
			}
		}
		try {
			waitFor("the pack", 10000, () -> packUsed() == stock.length);
		} catch (RuntimeException e) {
			say("  the pack holds " + packUsed() + ", not " + stock.length);
			shot("banktags_nopack");
			throw e;
		}
		depositPack();
		Object grid = bankGrid();
		int[] ids = (int[]) grid.getClass().getField("invSlotObjId").get(grid);
		List<Integer> held = new ArrayList<Integer>();
		for (int id : ids) {
			if (id > 0 && !held.contains(Integer.valueOf(id - 1))) {
				held.add(Integer.valueOf(id - 1));
			}
		}
		int on = ((int[]) get("varps"))[2567];
		say((on != 0 ? "ok   " : "FAIL ") + "the Old School bank is on (varp 2567 = " + on + "), and holds " + held.size() + " items");
		if (on == 0 || held.size() < 16) {
			finish(1);
		}

		// THE TABS, put in the plugin's model as a player's would be after a while of tagging.
		Object data = pluginData(plugin);
		String[] tabs = { "melee", "food", "skilling", "quest", "misc", "pvm" };
		int[][] spans = { { 0, 6 }, { 6, 10 }, { 10, 14 }, { 14, 16 }, { 1, 3 }, { 3, 5 } };
		for (int t = 0; t < tabs.length; t++) {
			invoke(data, "addTab", tabs[t], held.get(spans[t][0]));
			for (int i = spans[t][0]; i < spans[t][1]; i++) {
				invoke(data, "addTag", held.get(i), tabs[t]);
			}
		}
		invoke(plugin, "changed");
		waitFrames(10);
		shot(prefix + "_column");

		// ---- OPEN ONE: a left click on the first tag tab.
		int[] tab0 = rootPoint(17 + 20, 99 + 20);
		click(tab0[0], tab0[1], false);
		waitFrames(15);
		boolean viewing = grid.getClass().getField("invViewFilter").get(grid) != null;
		say((viewing && "melee".equals(dataField(data, "active")) ? "ok   " : "FAIL ") + "a click on the melee tab shows its items");
		fails += viewing ? 0 : 1;
		shot(prefix + "_open");

		// ---- WITHDRAW FROM IT: the second cell is the melee tab's second item, wherever it really is.
		int[] map = (int[]) grid.getClass().getField("invCellSlot").get(grid);
		int realSlot = map[1];
		int want = ids[realSlot] - 1;
		int[] cell1 = cellPoint(grid, 1);
		int invBefore = invUsed();
		click(cell1[0], cell1[1], false);
		waitFrames(40);
		int[] pack = sideInv();
		boolean got = invUsed() == invBefore + 1 && contains(pack, want);
		say((got ? "ok   " : "FAIL ") + "Withdraw from the tag tab's second cell took obj " + want
			+ " from real slot " + realSlot + " (" + invBefore + " -> " + invUsed() + " in the pack)");
		fails += got ? 0 : 1;
		depositPack();

		// ---- DRAG AN ITEM ONTO A TAB: the melee tab's first item, onto "food".
		map = (int[]) grid.getClass().getField("invCellSlot").get(grid);
		ids = (int[]) grid.getClass().getField("invSlotObjId").get(grid);
		int dragged = ids[map[0]] - 1;
		int[] from = cellPoint(grid, 0);
		int[] onto = rootPoint(17 + 20, 99 + 41 + 20);
		drag(from, onto);
		waitFrames(20);
		boolean tagged = (Boolean) invoke(data, "hasTag", Integer.valueOf(dragged), "food");
		say((tagged ? "ok   " : "FAIL ") + "an item dragged onto the food tab is tagged food");
		fails += tagged ? 0 : 1;

		// ---- A TAB'S MENU
		click(tab0[0], tab0[1], true);
		waitFrames(10);
		String rows = String.valueOf(menu());
		boolean menuOk = rows.indexOf("View tag tab") >= 0 && rows.indexOf("Enable layout") >= 0 && rows.indexOf("Export tag tab") >= 0;
		say((menuOk ? "ok   " : "FAIL ") + "a tag tab's right-click: " + rows);
		fails += menuOk ? 0 : 1;
		shot(prefix + "_menu");
		set("menuVisible", false); // not Escape, which closes the bank
		waitFrames(5);

		// ---- A LAYOUT, with a gap and an item the bank does not hold
		int missing = 4151;
		while (held.contains(Integer.valueOf(missing))) {
			missing++;
		}
		invoke(data, "addTag", Integer.valueOf(missing), "food");
		java.util.Map<String, int[]> layouts = (java.util.Map<String, int[]>) dataField(data, "layouts");
		layouts.put("food", new int[] { held.get(6), -1, held.get(7), missing, -1, -1, -1, -1, held.get(8), -1, held.get(9) });
		setDataField(data, "active", "food");
		invoke(plugin, "changed");
		waitFrames(15);
		int[] ghost = (int[]) grid.getClass().getField("invCellGhost").get(grid);
		boolean faded = ghost != null && ghost.length > 3 && ghost[3] == missing;
		say((faded ? "ok   " : "FAIL ") + "the food tab's layout shows obj " + missing + ", which the bank does not hold, faded in its cell");
		fails += faded ? 0 : 1;
		shot(prefix + "_layout");

		say(fails == 0 ? "ALL PASS" : fails + " FAILED");
		finish(fails == 0 ? 0 : 1);
	}

	/**
	 * A point of the open main interface's root, in window coordinates: the root is drawn at
	 * mainInterfaceOrigin in the viewport, and the viewport is on screen at vpScreenX/Y (4,4 fixed,
	 * 0,0 resizable - where vpY is a far-off sentinel, not a screen position).
	 */
	static int[] rootPoint(int x, int y) throws Exception {
		int[] origin = (int[]) call("mainInterfaceOrigin");
		return new int[] { origin[0] + ((Number) layoutField("vpScreenX")).intValue() + x,
			origin[1] + ((Number) layoutField("vpScreenY")).intValue() + y };
	}

	/**
	 * Everything in the pack into the bank, one left click (Deposit-1) on the bank's inventory side
	 * at a time, each waited for - the way doubleActions banks an item.
	 */
	/**
	 * The bank's worn items view (content bank_worn.rs2; Old School's "Eating in the Bank", 2020).
	 * Kit is worn from the pack beside the open bank through its own Wear / Wield rows, the view is
	 * opened by its button in the side column, a worn item is taken off through its Remove row, and
	 * the button lit inside the view puts the items back - the bank open throughout.
	 * Shots: _items (the bank, the button), _view, _menu (Remove on the helm), _removed, _back.
	 */
	static void bankWorn(String prefix) throws Exception {
		command("::setvar tutorial 1000");
		command("::tele 0,50,50,22,22");
		waitFrames(40);
		relog();
		int fails = 0;
		command("::wipebank confirm");
		waitFrames(20);
		openBank();
		waitFrames(30);
		depositPack();
		String[] kit = { "bronze_med_helm", "bronze_sword", "wooden_shield", "amulet_of_strength", "red_cape",
			"leather_boots" };
		for (String name : kit) {
			final int before = packUsed();
			for (int attempt = 0; attempt < 3 && packUsed() == before; attempt++) {
				command("::give " + name);
				try {
					waitFor("the " + name, 4000, () -> packUsed() > before);
				} catch (RuntimeException e) {
					say("  no " + name + " yet");
				}
			}
		}
		// WEAR IT ALL from beside the bank: the first full slot each time, through its own row
		for (int i = 0; i < kit.length && packUsed() > 0; i++) {
			int[] at = invSlotAt();
			click(at[0], at[1], true);
			waitFrames(6);
			String row = null;
			for (String r : menu()) {
				if (r.startsWith("Wear ") || r.startsWith("Wield ")) {
					row = r;
				}
			}
			if (row == null) {
				say("FAIL no Wear or Wield row beside the bank: " + menu());
				fails++;
				key(KeyEvent.VK_ESCAPE, (char) 27);
				break;
			}
			final int was = packUsed();
			chooseRow(row);
			try {
				waitFor("the " + row, 6000, () -> packUsed() < was);
			} catch (RuntimeException e) {
				say("FAIL " + row + " left the pack as it was");
				fails++;
			}
		}
		say((packUsed() == 0 ? "ok   " : "FAIL ") + "all of the kit is worn from beside the bank (" + packUsed() + " left)");
		fails += packUsed() == 0 ? 0 : 1;
		waitFrames(10);
		shot(prefix + "_items");

		// THE VIEW
		if (!clickOffering("Show worn items", "Hide worn items")) {
			say("FAIL no Show worn items button in the bank");
			finish(1);
		}
		waitFrames(20);
		Class<?> comp = Class.forName("jagex2.config.Component");
		Method get = comp.getMethod("get", int.class);
		int main = geti("viewportInterfaceId");
		// the view's worn inventory: the one inv in the bank whose first option is Remove
		Object[] hit = new Object[1];
		int[] inv = findOffering(comp, get, get.invoke(null, Integer.valueOf(main)), "Remove", 0, 0, 0, hit);
		Object invCom = hit[0];
		if (invCom == null) {
			say("FAIL no worn inventory in the view");
			finish(1);
		}
		final int[] worn = (int[]) comp.getField("invSlotObjId").get(invCom);
		try {
			waitFor("the worn items", 6000, () -> {
				int n = 0;
				for (int id : worn) {
					n += id > 0 ? 1 : 0;
				}
				return n == kit.length;
			});
		} catch (RuntimeException e) {
			// counted below
		}
		int on = 0;
		for (int id : worn) {
			on += id > 0 ? 1 : 0;
		}
		say((on == kit.length ? "ok   " : "FAIL ") + "the view holds the " + on + " worn items");
		fails += on == kit.length ? 0 : 1;
		shot(prefix + "_view");

		// REMOVE the helm: slot 0 is the hat, drawn at the grid's first cell moved by (56, -38).
		// In the fixed frame only: chooseRow cannot place a row of a menu on a resizable viewport
		// (its vpY is a sentinel there), and the sim (Engine-TS tools/sim/bankwear.ts) covers it too.
		if (prefix.contains("resizable")) {
			clickOffering("Hide worn items", "Show worn items");
			waitFrames(20);
			shot(prefix + "_back");
			finish(fails == 0 ? 0 : 1);
			return;
		}
		int[] helm = rootPoint(inv[0] + 56 + 16, inv[1] - 38 + 16);
		click(helm[0], helm[1], true);
		waitFrames(6);
		String remove = null;
		for (String r : menu()) {
			if (r.startsWith("Remove ")) {
				remove = r;
			}
		}
		shot(prefix + "_menu");
		if (remove == null) {
			say("FAIL no Remove row on the worn helm: " + menu());
			fails++;
			key(KeyEvent.VK_ESCAPE, (char) 27);
		} else {
			say("ok   the worn helm offers " + menu());
			chooseRow(remove);
			try {
				waitFor("the helm in the pack", 6000, () -> packUsed() == 1);
				say("ok   Remove took it off, the bank still open (" + (geti("viewportInterfaceId") == main) + ")");
			} catch (RuntimeException e) {
				say("FAIL Remove left the pack empty");
				fails++;
			}
		}
		waitFrames(10);
		shot(prefix + "_removed");

		if (!clickOffering("Hide worn items", "Show worn items")) {
			say("FAIL no Hide worn items button in the view");
			fails++;
		}
		waitFrames(20);
		shot(prefix + "_back");
		finish(fails == 0 ? 0 : 1);
	}

	/**
	 * Click the component of the open main interface that offers this option (a button's option, or
	 * an inventory's first iop). The client keeps no component names, so a button is found by what it
	 * says under the mouse.
	 */
	static boolean clickOffering(String option) throws Exception {
		return clickOffering(option, null);
	}

	/**
	 * clickOffering, AGAIN UNTIL `then` IS OFFERED: a press can be lost between frames on a loaded
	 * machine (chooseRow's reason), and a button whose answer is another one showing - Show worn
	 * items, then Hide worn items - says plainly whether it landed.
	 */
	static boolean clickOffering(String option, String then) throws Exception {
		int main = geti("viewportInterfaceId");
		if (main == -1) {
			return false;
		}
		Class<?> comp = Class.forName("jagex2.config.Component");
		Method get = comp.getMethod("get", int.class);
		int[] at = findOffering(comp, get, get.invoke(null, Integer.valueOf(main)), option, 0, 0, 0, new Object[1]);
		if (at == null) {
			return false;
		}
		int[] w = rootPoint(at[0] + at[2] / 2, at[1] + at[3] / 2);
		for (int attempt = 0; attempt < 4; attempt++) {
			click(w[0], w[1], false);
			if (then == null) {
				return true;
			}
			try {
				waitFor(then, 3000, () -> {
					try {
						return findOffering(comp, get, get.invoke(null, Integer.valueOf(main)), then, 0, 0, 0,
							new Object[1]) != null;
					} catch (Exception x) {
						throw new RuntimeException(x);
					}
				});
				return true;
			} catch (RuntimeException e) {
				say("     (the click on '" + option + "' did not land; again)");
			}
		}
		return false;
	}

	/** {x, y, width, height} of the first shown component offering this option; hit[0] is the component. */
	static int[] findOffering(Class<?> comp, Method get, Object c, String option, int x, int y, int depth, Object[] hit)
		throws Exception {
		if (c == null || depth > 6 || comp.getField("hide").getBoolean(c)) {
			return null;
		}
		String op = (String) comp.getField("option").get(c);
		String[] iop = (String[]) comp.getField("iop").get(c);
		if (option.equals(op) || iop != null && option.equals(iop[0])) {
			hit[0] = c;
			return new int[] { x, y, comp.getField("width").getInt(c), comp.getField("height").getInt(c) };
		}
		int[] kids = (int[]) comp.getField("children").get(c);
		int[] kx = (int[]) comp.getField("childX").get(c);
		int[] ky = (int[]) comp.getField("childY").get(c);
		for (int i = 0; kids != null && i < kids.length; i++) {
			int[] found = findOffering(comp, get, get.invoke(null, Integer.valueOf(kids[i])), option, x + kx[i],
				y + ky[i], depth + 1, hit);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	static void depositPack() throws Exception {
		for (int left = packUsed(); left > 0; left = packUsed()) {
			int[] at = invSlotAt();
			hover(at[0], at[1]);
			waitFrames(3);
			List<String> rows = menu();
			click(at[0], at[1], false);
			final int was = left;
			try {
				waitFor("a deposit", 6000, () -> packUsed() < was);
			} catch (RuntimeException e) {
				say("  no deposit: a left click at " + at[0] + "," + at[1] + " under " + rows);
				shot("banktags_nodeposit");
				throw e;
			}
		}
	}

	/** The middle of a bank grid cell, in window coordinates, with the grid scrolled to its top. */
	static int[] cellPoint(Object grid, int cell) throws Exception {
		int mx = grid.getClass().getField("marginX").getInt(grid);
		int my = grid.getClass().getField("marginY").getInt(grid);
		int w = grid.getClass().getField("width").getInt(grid);
		// com_92 at 58,78 and the grid 7 into it, in the bank root
		return rootPoint(58 + 7 + (32 + mx) * (cell % w) + 16, 78 + (32 + my) * (cell / w) + 16);
	}

	static Object bankGrid() throws Exception {
		Class<?> comp = Class.forName("jagex2.config.Component");
		return comp.getMethod("get", int.class).invoke(null, Integer.valueOf(geti("bankGridCom")));
	}

	/** The pack beside the bank, obj ids (-1 empty). */
	static int[] sideInv() throws Exception {
		invSlotAt(0);
		int[] ids = (int[]) invComponent.getClass().getField("invSlotObjId").get(invComponent);
		int[] out = new int[ids.length];
		for (int i = 0; i < ids.length; i++) {
			out[i] = ids[i] - 1;
		}
		return out;
	}

	static boolean contains(int[] a, int v) {
		for (int x : a) {
			if (x == v) {
				return true;
			}
		}
		return false;
	}

	/** A press, a drag in steps the client sees frame by frame, and a release. */
	static void drag(int[] from, int[] to) throws Exception {
		hover(from[0], from[1]);
		waitFrames(3);
		app.mousePressed(new MouseEvent(app, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), 0, from[0], from[1], 1, false, MouseEvent.BUTTON1));
		waitFrames(3);
		for (int step = 1; step <= 12; step++) {
			int x = from[0] + (to[0] - from[0]) * step / 12;
			int y = from[1] + (to[1] - from[1]) * step / 12;
			app.mouseDragged(new MouseEvent(app, MouseEvent.MOUSE_DRAGGED, System.currentTimeMillis(), MouseEvent.BUTTON1_DOWN_MASK, x, y, 0, false, MouseEvent.BUTTON1));
			waitFrames(2);
		}
		waitFrames(5);
		app.mouseReleased(new MouseEvent(app, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(), 0, to[0], to[1], 1, false, MouseEvent.BUTTON1));
		waitFrames(5);
	}

	static Object pluginData(Object plugin) throws Exception {
		Field f = plugin.getClass().getDeclaredField("data");
		f.setAccessible(true);
		return f.get(plugin);
	}

	static Object dataField(Object data, String name) throws Exception {
		Field f = data.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(data);
	}

	static void setDataField(Object data, String name, Object v) throws Exception {
		Field f = data.getClass().getDeclaredField(name);
		f.setAccessible(true);
		f.set(data, v);
	}

	/** A package-private method of a plugin's, by name and number of arguments. */
	static Object invoke(Object on, String name, Object... args) throws Exception {
		for (Method m : on.getClass().getDeclaredMethods()) {
			if (m.getName().equals(name) && m.getParameterTypes().length == args.length) {
				m.setAccessible(true);
				return m.invoke(on, args);
			}
		}
		throw new RuntimeException("no method " + name + " on " + on.getClass().getSimpleName());
	}

	static void npcTag(String prefix) throws Exception {
		command("::setvar tutorial 1000");
		waitFrames(20);
		if (!enablePlugin("npc-indicators")) {
			say("FAIL there is no Npc indicators plugin to turn on");
			finish(1);
		}
		waitFrames(10);
		Object plugin = pluginOf("npc-indicators");
		int fails = 0;
		// AN EMPTY LIST TO START FROM. The plugin's settings live in the home this runner keeps
		// between runs, so the last run's Tag-All would otherwise still be listed.
		Method save = plugin.getClass().getDeclaredMethod("saveNames", String.class);
		save.setAccessible(true);
		save.invoke(plugin, "");

		// THE SWEEP. Every point of the viewport on a 12-pixel grid, hovered, and the npc rows of the
		// menu the client builds under it read off with the index each acts on.
		java.util.Map<Integer, int[]> alone = new java.util.HashMap<Integer, int[]>();
		java.util.Map<Integer, String> names = new java.util.HashMap<Integer, String>();
		int vx = ((Number) layoutField("vpScreenX")).intValue();
		int vy = ((Number) layoutField("vpScreenY")).intValue();
		int vw = ((Number) layoutField("vpW")).intValue();
		int vh = ((Number) layoutField("vpH")).intValue();
		int[] pair = null;
		for (int y = vy + 12; y < vy + vh - 12 && pair == null; y += 12) {
			for (int x = vx + 12; x < vx + vw - 12 && pair == null; x += 12) {
				hover(x, y);
				waitFrames(2);
				java.util.Set<Integer> here = new java.util.HashSet<Integer>();
				String name = null;
				synchronized (LOCK) {
					int size = geti("menuSize");
					String[] opts = (String[]) get("menuOption");
					for (int r = 1; r < size; r++) {
						int index = ((Number) call("menuRowNpcIndex", Integer.valueOf(r))).intValue();
						if (index >= 0) {
							here.add(Integer.valueOf(index));
							name = MenuSwaps.parseTarget(opts[r], MenuSwaps.tagAt(opts[r]));
						}
					}
				}
				if (here.size() != 1) {
					continue;
				}
				Integer index = here.iterator().next();
				if (!alone.containsKey(index)) {
					alone.put(index, new int[] { x, y });
					names.put(index, name);
				}
				for (Integer other : alone.keySet()) {
					if (!other.equals(index) && name.equals(names.get(other))) {
						pair = new int[] { other.intValue(), index.intValue() };
					}
				}
			}
		}
		hover(-1, -1);
		if (pair == null) {
			say("FAIL no two npcs of one name were found alone under the cursor (" + names + ")");
			finish(1);
		}
		final int a = pair[0];
		final int b = pair[1];
		String name = names.get(Integer.valueOf(a));
		say("ok   two npcs called " + name + ", indices " + a + " and " + b);

		// ---- TAG: shift-right-click the first, and choose Tag.
		List<String> rows = shiftRightClick(alone, a);
		say("     the settings menu reads " + rows);
		int tagAt = rows.indexOf("Tag " + name);
		int allAt = rows.indexOf("Tag-All " + name);
		if (tagAt >= 0 && allAt > tagAt) {
			say("ok   Tag and Tag-All are offered, Tag above Tag-All");
		} else {
			say("FAIL the menu does not offer Tag above Tag-All for " + name);
			fails++;
		}
		shot(prefix + "_menu");
		chooseRow("Tag " + name);
		waitFrames(10);
		if (tagged(plugin, a) && !tagged(plugin, b) && "".equals(namesSetting(plugin))) {
			say("ok   Tag marked " + name + " " + a + " and not " + name + " " + b + ", and listed no name");
		} else {
			say("FAIL Tag: " + a + " tagged=" + tagged(plugin, a) + ", " + b + " tagged=" + tagged(plugin, b)
				+ ", names='" + namesSetting(plugin) + "'");
			fails++;
		}
		shot(prefix + "_tagged_one");

		// ---- TAG-ALL on the other: every npc of the name, written to the setting.
		rows = shiftRightClick(alone, b);
		say("     over the other one the menu reads " + rows);
		if (rows.indexOf("Tag " + name) >= 0 && rows.indexOf("Un-tag " + name) < 0) {
			say("ok   the untagged one still offers Tag");
		} else {
			say("FAIL the untagged one does not offer Tag");
			fails++;
		}
		chooseRow("Tag-All " + name);
		waitFrames(10);
		if (name.equalsIgnoreCase(namesSetting(plugin)) && tagged(plugin, a)) {
			say("ok   Tag-All listed '" + namesSetting(plugin) + "', and the single tag is still there");
		} else {
			say("FAIL Tag-All left names='" + namesSetting(plugin) + "'");
			fails++;
		}
		shot(prefix + "_tagged_all");

		// ---- UN-TAG-ALL leaves the single tag.
		rows = shiftRightClick(alone, a);
		say("     over the tagged one the menu reads " + rows);
		if (rows.indexOf("Un-tag " + name) >= 0 && rows.indexOf("Un-tag-All " + name) >= 0) {
			say("ok   the tagged one offers Un-tag and Un-tag-All");
		} else {
			say("FAIL the tagged one does not offer Un-tag and Un-tag-All");
			fails++;
		}
		chooseRow("Un-tag-All " + name);
		waitFrames(10);
		if ("".equals(namesSetting(plugin)) && tagged(plugin, a) && !tagged(plugin, b)) {
			say("ok   Un-tag-All took the name off and left the one tag");
		} else {
			say("FAIL Un-tag-All: names='" + namesSetting(plugin) + "', " + a + " tagged=" + tagged(plugin, a));
			fails++;
		}
		shot(prefix + "_after_untag_all");

		// ---- IT LEAVES, AND COMES BACK UNMARKED.
		String here = System.getProperty("shots.tele", "0,50,50,22,22");
		command("::tele " + System.getProperty("shots.away", "0,50,50,22,22"));
		waitFrames(100);
		waitFor("the scene", 30000, () -> geti("sceneState") == 2);
		waitFrames(30);
		if (!tagged(plugin, a)) {
			say("ok   walking away from it took the tag off");
		} else {
			say("FAIL the tag survived its npc leaving the client's list");
			fails++;
		}
		command("::tele " + here);
		waitFrames(100);
		waitFor("the scene", 30000, () -> geti("sceneState") == 2);
		waitFrames(30);
		boolean back = false;
		synchronized (LOCK) {
			int count = geti("npcCount");
			int[] ids = (int[]) get("npcIds");
			for (int i = 0; i < count; i++) {
				back |= ids[i] == a;
			}
		}
		if (!tagged(plugin, a)) {
			say("ok   back again" + (back ? ", with index " + a + " in the scene once more," : "")
				+ " and nothing is marked");
		} else {
			say("FAIL coming back, index " + a + " is marked again");
			fails++;
		}
		shot(prefix + "_back");
		say(fails == 0 ? "ALL PASS" : fails + " FAILED");
		finish(fails == 0 ? 0 : 1);
	}

	static void finish(int code) {
		say("done");
		log.close();
		System.exit(code);
	}

	/**
	 * Where this npc is ALONE under the cursor now, searched outwards from where it was last seen.
	 * Npcs wander, and a cow found by the sweep a minute ago has usually moved on: aiming at the
	 * old point right-clicks the grass.
	 */
	static int[] locate(java.util.Map<Integer, int[]> seen, int index) throws Exception {
		int[] last = seen.get(Integer.valueOf(index));
		int vx = ((Number) layoutField("vpScreenX")).intValue();
		int vy = ((Number) layoutField("vpScreenY")).intValue();
		int vw = ((Number) layoutField("vpW")).intValue();
		int vh = ((Number) layoutField("vpH")).intValue();
		for (int r = 0; r <= 240; r += 6) {
			for (int dy = -r; dy <= r; dy += 6) {
				for (int dx = -r; dx <= r; dx += 6) {
					if (Math.max(Math.abs(dx), Math.abs(dy)) != r) {
						continue;                       // the ring at this radius only
					}
					int x = last[0] + dx;
					int y = last[1] + dy;
					if (x < vx + 4 || y < vy + 4 || x > vx + vw - 4 || y > vy + vh - 4) {
						continue;
					}
					hover(x, y);
					waitFrames(2);
					if (onlyNpcUnderCursor() == index) {
						int[] at = new int[] { x, y };
						seen.put(Integer.valueOf(index), at);
						return at;
					}
				}
			}
		}
		say("     (npc " + index + " was not found again near where it was; aiming at the old point)");
		return last;
	}

	/** The one npc index the menu under the cursor is about, or -1 for none or several. */
	static int onlyNpcUnderCursor() {
		int found = -1;
		synchronized (LOCK) {
			int size = geti("menuSize");
			for (int r = 1; r < size; r++) {
				int index = ((Number) call("menuRowNpcIndex", Integer.valueOf(r))).intValue();
				if (index >= 0) {
					if (found >= 0 && found != index) {
						return -1;
					}
					found = index;
				}
			}
		}
		return found;
	}

	/** Shift held, a right-click on this npc, and the rows of the menu that opened, top first. */
	static List<String> shiftRightClick(java.util.Map<Integer, int[]> seen, int index) throws Exception {
		clearOverlays();
		int[] at = locate(seen, index);
		int[] keys = (int[]) get("actionKey");
		keys[6] = 1;                                     // GameShell.KEY_SHIFT
		try {
			click(at[0], at[1], true);
			waitFrames(5);
		} finally {
			keys[6] = 0;
		}
		return menu();
	}

	/** A left click on the row of the open menu that reads exactly this (tags stripped). */
	static void chooseRow(String text) throws Exception {
		int row = -1;
		int x;
		int y;
		synchronized (LOCK) {
			String[] opts = (String[]) get("menuOption");
			int size = geti("menuSize");
			for (int i = 0; i < size; i++) {
				if (opts[i].replaceAll("@...@", "").equals(text)) {
					row = i;
				}
			}
			if (row < 0) {
				say("FAIL no row '" + text + "' in " + menu());
				return;
			}
			// Client.menuRowIndex's inverse: visual position p of row index r.
			int p = size - 1 - row - geti("menuScroll");
			int baseline = ((Number) call("menuRowY", Integer.valueOf(p))).intValue();
			// the menu's own area: the viewport, the side panel or the chat (Client.menuAreaX/Y)
			int area = geti("menuArea");
			int ax = area == 1 ? ((Number) staticField("SIDE_X")).intValue()
				: area == 2 ? ((Number) staticField("CHAT_X")).intValue() : ((Number) layoutField("vpX")).intValue();
			int ay = area == 1 ? 205
				: area == 2 ? ((Number) staticField("CHAT_Y")).intValue() : ((Number) layoutField("vpY")).intValue();
			x = geti("menuX") + ax + 20;
			y = baseline - 5 + ay;
			if (area != 0) {
				// the side panel and the chat are in the FIXED frame; a resizable window moves them
				int[] w = windowOf(x, y);
				x = w[0];
				y = w[1];
			}
		}
		// AGAIN UNTIL THE MENU SHUTS. On a loaded machine a press can be lost between frames (the
		// first run of this mode photographed the menu still open with the Tag row lit under the
		// pointer); a choice that landed closes the menu, so its staying open is the sign to retry.
		for (int attempt = 0; attempt < 5; attempt++) {
			click(x, y, false);
			waitFrames(5);
			if (!((Boolean) get("menuVisible")).booleanValue()) {
				return;
			}
			say("     (the click on '" + text + "' did not land; again)");
		}
		say("FAIL the menu would not take a click on '" + text + "'");
	}

	/** A built-in plugin's instance, out of the manager the client is running. */
	static Object pluginOf(String key) throws Exception {
		Object manager = clientField("plugins");
		java.util.List<?> entries =
			(java.util.List<?>) manager.getClass().getMethod("getPlugins").invoke(manager);
		for (Object entry : entries) {
			if (key.equals(entry.getClass().getField("key").get(entry))) {
				Field f = entry.getClass().getDeclaredField("plugin");
				f.setAccessible(true);
				return f.get(entry);
			}
		}
		return null;
	}

	static boolean tagged(Object plugin, int index) {
		try {
			Method m = plugin.getClass().getDeclaredMethod("isTagged", int.class);
			m.setAccessible(true);
			return ((Boolean) m.invoke(plugin, Integer.valueOf(index))).booleanValue();
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	static String namesSetting(Object plugin) {
		try {
			return String.valueOf(plugin.getClass().getField("names").get(plugin)).trim();
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	/** Turns a plugin on through the manager the client is already running. */
	static boolean enablePlugin(String key) throws Exception {
		Object manager = clientField("plugins");
		if (manager == null) {
			return false;
		}
		java.util.List<?> entries =
			(java.util.List<?>) manager.getClass().getMethod("getPlugins").invoke(manager);
		for (Object entry : entries) {
			if (key.equals(entry.getClass().getField("key").get(entry))) {
				manager.getClass()
					.getMethod("setEnabled", entry.getClass(), boolean.class)
					.invoke(manager, entry, Boolean.TRUE);
				return true;
			}
		}
		return false;
	}

	/**
	 * What the world map costs the game, and how much of the world it actually has.
	 *
	 * THE TWO FAULTS THIS IS FOR ARE BOTH INVISIBLE TO EVERY OTHER TEST HERE. MapWindowTest
	 * checks the arithmetic, run_mapwindowpreview checks the drawing, and the worldmap mode
	 * below checks that map files reach the map at all - and a client reporting all three green
	 * was still missing most of the world and costing frames after the window was shut. The
	 * difference is a CACHE ON DISK: without one the client's prefetch refuses to mark anything,
	 * so the background fetch that fills the world in - and whatever it costs - never starts.
	 * This mode is meant to be run twice on the same home directory, so the second run has one.
	 *
	 * It measures rather than asserts, because what the right numbers are is the thing in
	 * question: frame time with the map shut, with it open, and after it is shut again, against
	 * how many squares and icons the map has at each point.
	 */
	static void mapcost(String prefix) throws Exception {
		Object map = clientField("worldMap");
		if (map == null) {
			say("FAIL the client has no world map at all");
			log.close();
			System.exit(1);
		}
		Object od = clientField("onDemand");
		boolean cached = clientField("fileStreams") != null
			&& java.lang.reflect.Array.get(clientField("fileStreams"), 0) != null;
		say("cache on disk: " + cached + (cached ? "" : "  (run this twice on one home directory)"));

		say(String.format("shut     %s  %s", frameCost(200), mapState(map, od)));
		dumpFiles(map);

		map.getClass().getMethod("opened").invoke(map);
		waitFrames(50);
		sweepSquares(map);
		thrash(map);
		say(String.format("opened   %s  %s", frameCost(200), mapState(map, od)));

		// LONG ENOUGH FOR THE BACKGROUND FETCH TO BE DOING ITS WORK, which is the state a player
		// is in for minutes after opening the map once.
		for (int round = 0; round < 4; round++) {
			say(String.format("  +%ds   %s  %s", (round + 1) * 10, frameCost(500), mapState(map, od)));
		}

		map.getClass().getMethod("closed").invoke(map);
		waitFrames(50);
		say(String.format("closed   %s  %s", frameCost(200), mapState(map, od)));
		for (int round = 0; round < 4; round++) {
			say(String.format("  +%ds   %s  %s", (round + 1) * 10, frameCost(500), mapState(map, od)));
		}

		say("done");
		log.close();
		System.exit(0);
	}

	/**
	 * Which files the map has, and whether it recognises each one as somebody's scenery.
	 *
	 * THE ICON COUNT IS A COUNT OF LOC FILES IT UNDERSTOOD, so a map with files and no icons is
	 * either getting land only or failing to match what it gets against its own table. Those are
	 * different bugs and the count cannot tell them apart.
	 */
	static void dumpFiles(Object map) throws Exception {
		java.lang.reflect.Field ff = map.getClass().getDeclaredField("files");
		ff.setAccessible(true);
		java.util.Map<?, ?> files = (java.util.Map<?, ?>) ff.get(map);
		java.lang.reflect.Method of = map.getClass().getDeclaredMethod("squareOfLocFile");
		of.setAccessible(true);
		int[] table = (int[]) of.invoke(map);
		java.util.List<Integer> keys = new java.util.ArrayList<Integer>();
		for (Object k : files.keySet()) {
			keys.add((Integer) k);
		}
		java.util.Collections.sort(keys);
		int loc = 0;
		int empty = 0;
		StringBuilder sb = new StringBuilder();
		for (Integer k : keys) {
			boolean known = k >= 0 && k < table.length && table[k] >= 0;
			if (known) {
				loc++;
			}
			byte[] data = (byte[]) files.get(k);
			if (data == null || data.length == 0) {
				empty++;
			}
			if (sb.length() < 240) {
				sb.append(k).append(known ? "L" : "-").append(data == null ? "?"
					: data.length == 0 ? "0" : "").append(' ');
			}
		}
		say("  files the map holds: " + keys.size() + ", of which " + loc
			+ " are scenery it can place and " + empty + " came back empty");
		say("  " + sb.toString().trim());
		say("  loc files the table knows: " + count(table));
		// THE FUNCTION TABLE IS MEMOISED ON FIRST USE, so when it was first used matters: a loc
		// whose field1660 is -1 has no map icon, and a table built before the loc configs were
		// loaded is -1 the whole way across and stays that way for the session.
		Object icons = map.getClass().getMethod("icons").invoke(map);
		java.lang.reflect.Field fo = icons.getClass().getDeclaredField("functionOf");
		fo.setAccessible(true);
		int[] fn = (int[]) fo.get(icons);
		say("  loc function table: " + (fn == null ? "not built yet"
			: fn.length + " locs, " + count(fn) + " of them with a map icon")
			+ "   (LocType.field1662 is now " + jagex2.config.LocType.field1662 + ")");
		// THE FIRST BYTES SAY WHETHER IT IS INFLATED. Everything in this cache is gzipped and the
		// on-demand thread inflates it on the way past; a file that reaches the map still starting
		// 1f 8b never went through that, and every reader downstream is parsing a compressed
		// stream as if it were scenery.
		for (Integer k : keys) {
			byte[] data = (byte[]) files.get(k);
			if (data != null && data.length > 4) {
				say(String.format("  file %d: %d bytes, starts %02x %02x %02x %02x%s", k, data.length,
					data[0] & 0xFF, data[1] & 0xFF, data[2] & 0xFF, data[3] & 0xFF,
					(data[0] & 0xFF) == 0x1f && (data[1] & 0xFF) == 0x8b ? "   <-- STILL GZIPPED" : ""));
				break;
			}
		}
	}

	static int count(int[] table) {
		int n = 0;
		for (int i = 0; i < table.length; i++) {
			if (table[i] >= 0) {
				n++;
			}
		}
		return n;
	}

	/**
	 * Ask the map for squares all over the world, the way panning does, and see how many arrive.
	 *
	 * THIS IS THE "MOST OF THE MAP IS MISSING" FAULT, asked directly. The window draws a square
	 * by calling square(), which hands back pixels or queues the square and returns null; what a
	 * player sees as a hole is a square that stays null. Squares every player knows are asked
	 * for here - Lumbridge, Varrock, Falador, Ardougne, Camelot, Draynor, Al Kharid, Karamja,
	 * Wilderness - and then the game is left to run for a while, because the answer is allowed
	 * to take time; what is not allowed is never.
	 */
	static void sweepSquares(Object map) throws Exception {
		int[][] places = {
			{50, 50}, {48, 54}, {47, 51}, {40, 51}, {41, 53}, {50, 54}, {51, 50}, {46, 46}, {48, 58},
		};
		String[] names = {
			"Lumbridge", "Varrock", "Falador", "Ardougne", "Camelot", "Draynor", "Al Kharid",
			"Karamja", "Wilderness",
		};
		java.lang.reflect.Method square = map.getClass().getMethod("square", int.class, int.class, int.class);
		java.lang.reflect.Method exists = map.getClass().getMethod("exists", int.class, int.class);
		int known = 0;
		for (int i = 0; i < places.length; i++) {
			if ((Boolean) exists.invoke(map, places[i][0], places[i][1])) {
				known++;
			}
			square.invoke(map, places[i][0], places[i][1], 0);
		}
		say("  asked for " + places.length + " squares all over the world, " + known
			+ " of which the index says exist");
		for (int round = 0; round < 6; round++) {
			waitFrames(100);
			StringBuilder got = new StringBuilder();
			int drew = 0;
            for (int i = 0; i < places.length; i++) {
				boolean here = square.invoke(map, places[i][0], places[i][1], 0) != null;
				if (here) {
					drew++;
				} else {
					got.append(names[i]).append(' ');
				}
			}
			say("    after " + ((round + 1) * 100) + " frames: " + drew + " of " + places.length
				+ " drawn" + (drew == places.length ? "" : ", still missing " + got.toString().trim()));
			if (drew == places.length) {
				return;
			}
		}
	}

	/**
	 * Ask for a zoomed-out window's worth of squares, over and over, as the window does.
	 *
	 * THE WINDOW REPAINTS EVERY 120ms AND ASKS FOR EVERY SQUARE IT CAN SEE, so a square that has
	 * been drawn and then thrown away is asked for again, drawn again, and thrown away again -
	 * for as long as the map is up. That is both faults at once: the holes, because a square
	 * thrown away before the window scaled it is a hole, and the cost, because the game thread
	 * is building a 104-tile scene every frame forever.
	 *
	 * The view is 900x680, and zoomed right out a square is 64 pixels, so it shows 15 by 11 of
	 * them. This asks for exactly that, in the same order, and counts how many are ready each
	 * time round. A cache big enough settles at all of them; one that is not never does.
	 */
	static void thrash(Object map) throws Exception {
		java.lang.reflect.Method square = map.getClass().getMethod("square", int.class, int.class, int.class);
		int acrossSquares = 15;
		int downSquares = 11;
		int baseX = 42;
		int baseZ = 48;
		say("  a zoomed-out window shows " + acrossSquares + "x" + downSquares + " = "
			+ (acrossSquares * downSquares) + " squares at once");
		for (int round = 0; round < 8; round++) {
			int ready = 0;
			int real = 0;
			for (int x = 0; x < acrossSquares; x++) {
				for (int z = 0; z < downSquares; z++) {
					if (!(Boolean) map.getClass().getMethod("exists", int.class, int.class)
							.invoke(map, baseX + x, baseZ + z)) {
						continue;
					}
					real++;
					if (square.invoke(map, baseX + x, baseZ + z, 0) != null) {
						ready++;
					}
				}
			}
			say("    pass " + (round + 1) + ": " + ready + " of " + real
				+ " squares ready, " + mapSize(map, "drawn") + " held");
			waitFrames(300);
		}
	}

	/**
	 * The REAL world map window, over a real game, which is the only way to see what it costs.
	 *
	 * EVERYTHING ELSE THAT CHECKS THIS MAP IS BLIND TO HALF OF IT. MapWindowTest has the
	 * arithmetic, run_mapwindowpreview has the drawing, and mapcost above has the game thread -
	 * but the window is a JFrame with a repaint timer of its own, and what it costs the game,
	 * what it manages to draw, and whether shutting it actually stops anything are all
	 * properties of the two running together. This opens the real one against a real server.
	 *
	 * The window needs a display, not the client's frame: it is its own top-level window. Under
	 * Xvfb that is enough.
	 */
	static void mapwindow(String prefix) throws Exception {
		Object map = clientField("worldMap");
		if (map == null) {
			say("FAIL the client has no world map at all");
			log.close();
			System.exit(1);
		}
		// A CLUE IN THE BAG BEFORE THE WINDOW IS UP, because the window is a top-level frame of
		// its own: once it is showing it has the keyboard, and a ::give typed at it goes into
		// its search box. Five mangled retries and a FAIL, the first time round.
		say(enablePlugin("clue-scroll") ? "clue plugin on" : "FAIL no clue plugin to turn on");
		command("::setvar tutorial 1000");
		waitFrames(20);
		command("::give " + System.getProperty("shots.clue", "trail_clue_hard_sextant001"));
		waitFrames(40);

		Class<?> windowClass = Class.forName("jagex2.client.worldmap.MapWindow");
		Class<?> mapClass = Class.forName("jagex2.client.worldmap.WorldMap");
		final java.awt.Window window =
			(java.awt.Window) windowClass.getConstructor(mapClass).newInstance(map);
		// HANDED TO THE CLIENT, not just made: the client is what feeds the window the player's
		// tile and whatever a plugin has asked it to mark, once a frame. A window the client
		// does not know about draws a map with nobody on it.
		set("worldMapWindow", window);

		say(String.format("shut       %s  %s", frameCost(200), mapState(map, clientField("onDemand"))));
		// EVERY SQUARE THE CLIENT BELIEVES IN, written out so it can be held against the ones
		// the content has. A square the content packed and the client's index does not list
		// would be counted below as "the world has none for" - which is exactly how a packing
		// fault would hide inside a clean-looking result.
		java.lang.reflect.Field supplyField = map.getClass().getDeclaredField("supply");
		supplyField.setAccessible(true);
		Object supply = supplyField.get(map);
		// THROUGH THE INTERFACE, not the implementing class: the supply is an anonymous class
		// and reflection cannot call a public method on one from outside its package.
		java.lang.reflect.Method asked =
			Class.forName("jagex2.client.worldmap.WorldMap$Supply").getMethod("squares");
		int[] known = (int[]) asked.invoke(supply);
		StringBuilder list = new StringBuilder();
		for (int i = 0; i < known.length; i++) {
			list.append(known[i] >> 8).append('_').append(known[i] & 0xFF).append(' ');
		}
		java.io.PrintWriter dump = new java.io.PrintWriter(new File(out, prefix + "-squares.txt"));
		dump.println(list.toString().trim());
		dump.close();
		say("the client's index lists " + known.length + " squares (written to "
			+ prefix + "-squares.txt)");

		// VARROCK AT THE WIDEST ZOOM, which is the view the whole of the fault lives in: a
		// square is 64 pixels there, so the window shows fifteen by eleven of them at once.
		// MAXIMISED, which is how the fault shows: the view's own preferred size is 900x680
		// and a player drags the window out to their screen. Everything that asks the map for
		// squares scales with the view's area, and nothing else here had ever made it bigger.
		String[] size = System.getProperty("shots.mapsize", "900,680").split(",");
		java.awt.Component theView = (java.awt.Component) getPrivate(window, "view");
		theView.setPreferredSize(new java.awt.Dimension(
			Integer.parseInt(size[0].trim()), Integer.parseInt(size[1].trim())));
		windowClass.getMethod("pack").invoke(window);
		say("view is " + size[0].trim() + "x" + size[1].trim());

		String[] at = System.getProperty("shots.mapat", "3220,3420").split(",");
		int atX = Integer.parseInt(at[0].trim());
		int atZ = Integer.parseInt(at[1].trim());
		windowClass.getMethod("centreOn", int.class, int.class).invoke(window, atX, atZ);
		// THE ZOOM MATTERS MORE THAN THE WINDOW SIZE for how much there is to draw: a square
		// is 64 pixels at zoom 1 and 256 at zoom 4, so the widest zoom on a big window wants
		// four hundred squares and the default view wants twenty. Both are worth measuring
		// and only one of them is what a player opens.
		int atZoom = Integer.parseInt(System.getProperty("shots.mapzoom", "1"));
		setPrivate(window, "zoom", Integer.valueOf(atZoom));
		say("centred on " + atX + "," + atZ + " (square " + (atX / 64) + "," + (atZ / 64)
			+ ") at zoom " + atZoom);
		map.getClass().getMethod("opened").invoke(map);
		javax.swing.SwingUtilities.invokeAndWait(new Runnable() {

			public void run() {
				window.setVisible(true);
			}
		});

		// HOW OFTEN TO LOOK. Five seconds apart is right for the question "does it keep
		// growing", and useless for "how long until it is finished" - the default view is
		// fifteen squares and is done before the first sample.
		int every = Integer.parseInt(System.getProperty("shots.mapsample", "250"));
		for (int round = 0; round < 5; round++) {
			waitFrames(every);
			say(String.format("open +%4.1fs  %s  %s   %s", (round + 1) * every / 50.0,
				frameCost(Math.min(100, every)),
				mapState(map, clientField("onDemand")), filled(window)));
		}
		say("the map is marked at: " + geti("mapMarkX") + ", " + geti("mapMarkZ")
			+ " level " + geti("mapMarkLevel") + " \"" + get("mapMarkLabel") + "\"");
		windowClass.getMethod("centreOn", int.class, int.class)
			.invoke(window, geti("mapMarkX"), geti("mapMarkZ"));
		setPrivate(window, "zoom", Integer.valueOf(4));
		waitFrames(150);
		shoot(window, prefix + "_mark");
		setPrivate(window, "zoom", Integer.valueOf(1));
		windowClass.getMethod("centreOn", int.class, int.class).invoke(window, atX, atZ);
		waitFrames(150);
		shoot(window, prefix + "_open");
		holes(window, map);

		panWest(window, map, prefix);
		places(window, map, prefix, atX, atZ);

		// ESCAPE, which is how a player shuts a window, and is NOT the orb's toggle - the only
		// path that tells the map nobody is looking any more.
		press(window, KeyEvent.VK_ESCAPE);
		waitFrames(50);
		say("escape pressed, window visible: " + window.isVisible());
		for (int round = 0; round < 3; round++) {
			waitFrames(250);
			say(String.format("shut +%2ds  %s  %s", (round + 1) * 5, frameCost(100),
				mapState(map, clientField("onDemand"))));
		}

		say("done");
		log.close();
		System.exit(0);
	}

	/**
	 * The place names, the jump underground, and the way back to the player.
	 *
	 * ALL THREE ARE THINGS ONLY A REAL WINDOW CAN ANSWER. MapWindowTest has the arithmetic of
	 * the jump and the splitting of a name, but whether pressing the button moves the map,
	 * whether the band it lands in has any ground in it, and whether the names come out over
	 * the right country are properties of the window, the supply and the content together.
	 */
	static void places(java.awt.Window window, Object map, String prefix, int atX, int atZ)
			throws Exception {
		Class<?> windowClass = window.getClass();
		Class<?> labels = Class.forName("jagex2.client.worldmap.MapLabels");
		String[] names = (String[]) labels.getField("NAME").get(null);
		say("  the client knows " + names.length + " place names");

		// THE NAMES AT BOTH ZOOMS, which is the whole of what rank is for: zoomed right out
		// only the kingdoms and towns are named, a step in and the guilds and mines are too.
		windowClass.getMethod("centreOn", int.class, int.class).invoke(window, atX, atZ);
		setPrivate(window, "zoom", Integer.valueOf(1));
		waitFrames(150);
		shoot(window, prefix + "_names_far");
		setPrivate(window, "zoom", Integer.valueOf(4));
		waitFrames(150);
		shoot(window, prefix + "_names_near");
		setPrivate(window, "zoom", Integer.valueOf(1));
		windowClass.getMethod("centreOn", int.class, int.class).invoke(window, atX, atZ);
		waitFrames(100);

		java.lang.reflect.Method under =
			windowClass.getMethod("isUnderground", int.class);
		int wasZ = ((Integer) getPrivate(window, "centreZ")).intValue();
		say("  on the surface at z " + wasZ + ": underground = "
			+ under.invoke(null, Integer.valueOf(wasZ)));

		// DOWN. The button's word says where it goes, so the one to press is the one that
		// says Underground - and after it, the one that says Surface.
		click(window, "Underground");
		waitFrames(200);
		int downZ = ((Integer) getPrivate(window, "centreZ")).intValue();
		int downX = ((Integer) getPrivate(window, "centreX")).intValue();
		boolean isUnder = ((Boolean) under.invoke(null, Integer.valueOf(downZ))).booleanValue();
		say((isUnder ? "  ok   " : "  FAIL ") + "pressing it put the map underground, at "
			+ downX + "," + downZ);
		boolean ground = ((Boolean) map.getClass().getMethod("exists", int.class, int.class)
			.invoke(map, Integer.valueOf(downX / 64), Integer.valueOf(downZ / 64))).booleanValue();
		say((ground ? "  ok   " : "  FAIL ") + "...on a square the world actually has ("
			+ (downX / 64) + "," + (downZ / 64) + ")");
		waitFrames(250);
		shoot(window, prefix + "_under");
		holes(window, map);

		// AND BACK UP, to where it started: the step is the same both ways.
		click(window, "Surface");
		waitFrames(200);
		int upZ = ((Integer) getPrivate(window, "centreZ")).intValue();
		say((upZ == wasZ ? "  ok   " : "  FAIL ") + "and back up is where it started: " + upZ
			+ (upZ == wasZ ? "" : " (wanted " + wasZ + ")"));

		// THE WAY HOME. Drag the map a long way off and press Me; the centre has to be the
		// player's own tile, which nothing else in this window puts it at.
		java.awt.Component theView = (java.awt.Component) getPrivate(window, "view");
		drag(theView, 700, 500, 200, 150);
		waitFrames(150);
		int strayX = ((Integer) getPrivate(window, "centreX")).intValue();
		say("  dragged away to " + strayX + ","
			+ ((Integer) getPrivate(window, "centreZ")).intValue());
		// THE PLAYER'S TILE AS THE WINDOW HAS IT, which is what the client feeds in once a
		// frame - read off the window rather than recomputed, so this compares the button
		// against the same number the cross is drawn at.
		int playerX = ((Integer) getPrivate(window, "playerX")).intValue();
		int playerZ = ((Integer) getPrivate(window, "playerZ")).intValue();
		click(window, "Me");
		waitFrames(150);
		int homeX = ((Integer) getPrivate(window, "centreX")).intValue();
		int homeZ = ((Integer) getPrivate(window, "centreZ")).intValue();
		if (playerX < 0) {
			say("  FAIL the client is not feeding the window a player tile at all");
		} else {
			say((homeX == playerX && homeZ == playerZ ? "  ok   " : "  FAIL ")
				+ "Me put the map back over the player: " + homeX + "," + homeZ
				+ " (player at " + playerX + "," + playerZ + ")");
		}
		say("  the map moved by " + Math.abs(homeX - strayX) + " tiles when Me was pressed");
		shoot(window, prefix + "_home");
	}

	/** Presses a button in the window by the word on it, on the thread Swing wants. */
	static void click(java.awt.Window window, final String word) throws Exception {
		final javax.swing.JButton button = (javax.swing.JButton) byText(window, word);
		if (button == null) {
			say("  FAIL there is no button saying \"" + word + "\"");
			return;
		}
		javax.swing.SwingUtilities.invokeAndWait(new Runnable() {

			public void run() {
				button.doClick();
			}
		});
	}

	/** The first button in the tree with this word on it, or null. */
	static java.awt.Component byText(java.awt.Container in, String word) {
		java.awt.Component[] kids = in.getComponents();
		for (int i = 0; i < kids.length; i++) {
			if (kids[i] instanceof javax.swing.JButton
					&& word.equals(((javax.swing.JButton) kids[i]).getText())) {
				return kids[i];
			}
			if (kids[i] instanceof java.awt.Container) {
				java.awt.Component found = byText((java.awt.Container) kids[i], word);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	/**
	 * Which of the squares on screen are black, and why each one is.
	 *
	 * A BLACK SQUARE IS NOT ONE THING. It is a hole in the world - the index has no map file
	 * for it, and black is the right answer - or a square whose ground at THIS level is solid
	 * rock while the place itself is built a storey or two up, which is also right - or a
	 * square the index has, with ground on this level, that the renderer could not draw, which
	 * is a fault. All three look identical on screen and have nothing in common underneath, so
	 * a count of black squares says nothing on its own.
	 *
	 * THE MIDDLE CASE WAS MISSING and it cost an investigation: square 50,148 reported as a
	 * render failure underground, and it is the Tears of Guthix cave, whose every coordinate
	 * in the content is at level 1 or 2. Level 0 there is rock. The map was right and this
	 * was wrong.
	 */
	static void holes(java.awt.Window window, Object map) throws Exception {
		int centreX = ((Integer) getPrivate(window, "centreX")).intValue();
		int centreZ = ((Integer) getPrivate(window, "centreZ")).intValue();
		int zoom = ((Integer) getPrivate(window, "zoom")).intValue();
		java.awt.Component view = (java.awt.Component) getPrivate(window, "view");
		int wide = view.getWidth();
		int high = view.getHeight();
		int cell = 64 * zoom;
		int originX = wide / 2 - centreX * zoom;
		int originZ = high / 2 + centreZ * zoom;
		java.lang.reflect.Method exists = map.getClass().getMethod("exists", int.class, int.class);
		java.lang.reflect.Method square =
			map.getClass().getMethod("square", int.class, int.class, int.class);

		int onScreen = 0;
		int missing = 0;
		int blank = 0;
		int upstairs = 0;
		StringBuilder blanks = new StringBuilder();
		java.util.List<int[]> suspect = new java.util.ArrayList<int[]>();
		for (int x = Math.floorDiv(-originX, cell); x <= Math.floorDiv(wide - originX, cell); x++) {
			for (int z = Math.floorDiv(originZ - high, cell); z <= Math.floorDiv(originZ, cell); z++) {
				if (x < 0 || z < 0 || x > 0xFF || z > 0xFF) {
					continue;
				}
				onScreen++;
				if (!(Boolean) exists.invoke(map, x, z)) {
					missing++;
					continue;
				}
				int[] pixels = (int[]) square.invoke(map, x, z, 0);
				if (pixels == null) {
					continue;
				}
				if (!dark(pixels)) {
					continue;
				}
				// BLACK HERE, BUT IS IT BLACK ANYWHERE? Asked in a second pass below, because
				// asking is not the same as being told: square() hands back null for a level
				// nobody has drawn yet and quietly queues it, so a question asked and read in
				// the same breath always answers "nothing" - which is how this first reported
				// the Tears of Guthix cave as a render failure.
				suspect.add(new int[] { x, z });
			}
		}
		// THE SECOND PASS. Ask every suspect for its other three storeys, give the game thread
		// time to draw them - one square a frame - and only then decide which of them are
		// rock under a cave and which are the renderer failing.
		if (!suspect.isEmpty()) {
			for (int i = 0; i < suspect.size(); i++) {
				for (int level = 1; level < 4; level++) {
					square.invoke(map, suspect.get(i)[0], suspect.get(i)[1], level);
				}
			}
			waitFrames(40 + suspect.size() * 12);
			for (int i = 0; i < suspect.size(); i++) {
				int x = suspect.get(i)[0];
				int z = suspect.get(i)[1];
				boolean anywhere = false;
				for (int level = 1; level < 4 && !anywhere; level++) {
					int[] up = (int[]) square.invoke(map, x, z, level);
					anywhere = up != null && !dark(up);
				}
				if (anywhere) {
					upstairs++;
					continue;
				}
				blank++;
				if (blanks.length() < 200) {
					blanks.append(x).append(',').append(z).append(' ');
				}
			}
		}
		say("  " + onScreen + " squares on screen: " + missing + " the world has none for, "
			+ upstairs + " rock at this level but built higher up, "
			+ blank + " the world HAS and the map drew as nothing");
		if (blank > 0) {
			say("  drew as nothing: " + blanks.toString().trim());
			for (int i = 0; i < suspect.size(); i++) {
				blame(map, suspect.get(i)[0], suspect.get(i)[1]);
			}
		}
	}

	/**
	 * The nine files a black square was drawn from, and how many bytes each of them had.
	 *
	 * A SQUARE IS DRAWN FROM ITS NEIGHBOURS TOO, for the light along its edges, and WorldMap
	 * only waits on a neighbour whose bytes are NULL. A file the server answered "I have not
	 * got that" for is remembered as a zero-length array so nothing waits on it for ever -
	 * which also makes it look, to the gather, exactly like a file that arrived. So a square
	 * can be drawn from an empty neighbour, and if that throws in all five margins the square
	 * is remembered blank and never retried. This prints the lengths so the difference between
	 * "all nine arrived" and "one of them is zero bytes" is on the page.
	 */
	static void blame(Object map, int x, int z) throws Exception {
		java.lang.reflect.Method fileOf =
			map.getClass().getDeclaredMethod("fileOf", int.class, int.class, int.class);
		fileOf.setAccessible(true);
		java.lang.reflect.Field ff = map.getClass().getDeclaredField("files");
		ff.setAccessible(true);
		java.util.Map<?, ?> files = (java.util.Map<?, ?>) ff.get(map);
		for (int type = 0; type < 2; type++) {
			StringBuilder row = new StringBuilder();
			int empty = 0;
			int absent = 0;
			for (int dz = 1; dz >= -1; dz--) {
				for (int dx = -1; dx <= 1; dx++) {
					int file = ((Integer) fileOf.invoke(map, x + dx, z + dz, type)).intValue();
					if (file < 0) {
						row.append("  .  ");
						continue;
					}
					byte[] data = (byte[]) files.get(Integer.valueOf(file));
					if (data == null) {
						absent++;
						row.append(" none");
					} else if (data.length == 0) {
						empty++;
						row.append(" ZERO");
					} else {
						row.append(' ').append(data.length);
					}
				}
				row.append("  |");
			}
			say("    " + x + "," + z + (type == 0 ? " land" : " locs") + ": " + row
				+ "   (" + empty + " came back empty, " + absent + " never arrived)");
		}
		// AND WHAT DRAWING IT ACTUALLY THROWS. WorldMap.tick catches this and keeps a blank in
		// its place, on purpose - one square must not take the frame down - but that means the
		// reason never reaches anybody. Called here with the same nine the map gathered.
		java.lang.reflect.Method gather =
			map.getClass().getDeclaredMethod("gather", int.class, int.class, int.class);
		gather.setAccessible(true);
		Object land = gather.invoke(map, x, z, 0);
		Object locs = gather.invoke(map, x, z, 1);
		if (land == null || locs == null) {
			say("      (the map has not got all nine yet, so this is not the fault)");
			return;
		}
		for (int i = 0; i < 5; i++) {
			int margin = jagex2.client.worldmap.MapSquare.MARGINS[i];
			try {
				int[] px = jagex2.client.worldmap.MapSquare.draw((byte[][][]) land,
					(byte[][][]) locs, x, z, 0, margin);
				int lit = 0;
				for (int q = 0; px != null && q < px.length; q++) {
					if (px[q] != 0) {
						lit++;
					}
				}
				say("      margin " + margin + ": drew " + (px == null ? "null" : lit + " lit pixels"));
			} catch (Throwable broken) {
				String at = broken.getStackTrace().length > 0
					? broken.getStackTrace()[0].toString() : "?";
				say("      margin " + margin + ": " + broken + "  at " + at);
			}
		}
	}

	/** Whether a drawn square is entirely black, which is the only thing a count can see. */
	static boolean dark(int[] pixels) {
		for (int i = 0; i < pixels.length; i++) {
			if (pixels[i] != 0) {
				return false;
			}
		}
		return true;
	}

	static Object getPrivate(Object target, String name) throws Exception {
		java.lang.reflect.Field f = target.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(target);
	}

	/**
	 * Drag the map west, the way a player does, and look at what arrives at each stop.
	 *
	 * THE WHOLE WORLD DOES NOT FIT ON ONE SCREEN. The widest zoom is one pixel a tile, so a
	 * 900x680 view shows fifteen squares by eleven out of a world thirty-one wide - about two
	 * screens across and three down. Anything past the edge has to be dragged to, and dragging
	 * is the one thing none of the checks here had ever done: every picture so far has been of
	 * a window that was told where to look before it was shown.
	 */
	static void panWest(java.awt.Window window, Object map, String prefix) throws Exception {
		java.awt.Component view = (java.awt.Component) getPrivate(window, "view");
		for (int step = 1; step <= 4; step++) {
			// LEFT TO RIGHT drags the map rightwards, which brings what is to the WEST into
			// view: pannedX subtracts the pixels moved, so a positive move lowers the centre.
			drag(view, 100, 300, 700, 300);
			waitFrames(300);
			say("  dragged west " + step + ": centre now "
				+ getPrivate(window, "centreX") + "," + getPrivate(window, "centreZ"));
			holes(window, map);
		}
		shoot(window, prefix + "_panned");
	}

	/** A press, a move and a release on a component, as a mouse would send them. */
	static void drag(final java.awt.Component on, final int fromX, final int fromY,
		final int toX, final int toY) throws Exception {
		javax.swing.SwingUtilities.invokeAndWait(new Runnable() {

			public void run() {
				long when = System.currentTimeMillis();
				on.dispatchEvent(new java.awt.event.MouseEvent(on,
					java.awt.event.MouseEvent.MOUSE_PRESSED, when, 0, fromX, fromY, 1, false));
				// IN STEPS, because a drag is a stream of moves and the window works out where
				// it has got to from where it started: one jump is a different gesture.
				for (int i = 1; i <= 10; i++) {
					int x = fromX + (toX - fromX) * i / 10;
					int y = fromY + (toY - fromY) * i / 10;
					on.dispatchEvent(new java.awt.event.MouseEvent(on,
						java.awt.event.MouseEvent.MOUSE_DRAGGED, when + i, 0, x, y, 0, false));
				}
				on.dispatchEvent(new java.awt.event.MouseEvent(on,
					java.awt.event.MouseEvent.MOUSE_RELEASED, when + 20, 0, toX, toY, 1, false));
			}
		});
	}

	/** How many of the squares the window can show it has actually scaled and can draw. */
	static String filled(java.awt.Window window) throws Exception {
		java.lang.reflect.Field f = window.getClass().getDeclaredField("scaled");
		f.setAccessible(true);
		java.util.Map<?, ?> scaled = (java.util.Map<?, ?>) f.get(window);
		java.lang.reflect.Field mf = window.getClass().getDeclaredField("map");
		mf.setAccessible(true);
		Object map = mf.get(window);
		java.lang.reflect.Field wf = map.getClass().getDeclaredField("wanted");
		wf.setAccessible(true);
		java.util.Collection<?> wanted = (java.util.Collection<?>) wf.get(map);
		return "window holds " + scaled.size() + " scaled, " + wanted.size() + " squares queued";
	}

	/** A key press delivered to the window, the way a player's would be. */
	static void press(final java.awt.Window window, final int code) throws Exception {
		javax.swing.SwingUtilities.invokeAndWait(new Runnable() {

			public void run() {
				java.awt.Component to = window.getFocusOwner();
				if (to == null) {
					to = window;
				}
				to.dispatchEvent(new KeyEvent(to, KeyEvent.KEY_PRESSED,
					System.currentTimeMillis(), 0, code, (char) 0));
			}
		});
	}

	/** A picture of the window itself, which is the half only an eye can judge. */
	static void shoot(final java.awt.Window window, final String name) throws Exception {
		final java.awt.image.BufferedImage shot = new java.awt.image.BufferedImage(
			Math.max(1, window.getWidth()), Math.max(1, window.getHeight()),
			java.awt.image.BufferedImage.TYPE_INT_RGB);
		javax.swing.SwingUtilities.invokeAndWait(new Runnable() {

			public void run() {
				window.printAll(shot.getGraphics());
			}
		});
		javax.imageio.ImageIO.write(shot, "png", new File(out, name + ".png"));
		say("shot " + name + ".png " + shot.getWidth() + "x" + shot.getHeight());
	}

	static void setPrivate(Object target, String name, Object value) throws Exception {
		java.lang.reflect.Field f = target.getClass().getDeclaredField(name);
		f.setAccessible(true);
		f.set(target, value);
	}

	/** Milliseconds a frame, averaged over the next so many frames. */
	static String frameCost(int frames) throws Exception {
		drawNanos = 0;
		drawCount = 0;
		waitFrames(frames);
		return String.format("%5.2f ms/frame", drawNanos / 1e6 / Math.max(1, drawCount));
	}

	/** What the map is holding, and what the on-demand thread still has to do. */
	static String mapState(Object map, Object od) throws Exception {
		// PREFETCHED, NOT JUST "LEFT". total - loaded is 0 both when the prefetch has finished
		// and when it was never started, and those are the two states this is here to tell
		// apart: the whole point of warming the map on entering the world is that the first
		// number is large before anybody opens anything.
		return String.format("icons %4d  drawn %3d  files %4d  prefetched %4d/%4d  in flight %2d",
			iconCount(map), mapSize(map, "drawn"), mapSize(map, "files"),
			odInt(od, "loadedPrefetchFiles"), odInt(od, "totalPrefetchFiles"),
			odInt(od, "requestCount"));
	}

	/** The size of one of the world map's own collections, by name. */
	static int mapSize(Object map, String field) {
		try {
			java.lang.reflect.Field f = map.getClass().getDeclaredField(field);
			f.setAccessible(true);
			Object value = f.get(map);
			return (Integer) value.getClass().getMethod("size").invoke(value);
		} catch (Exception broken) {
			return -1;
		}
	}

	/** A constant off the generated puzzle table, which knows the content's interface ids. */
	static int puzzleInt(String name) throws Exception {
		return Class.forName("jagex2.client.plugin.builtin.PuzzlePieces")
			.getField(name).getInt(null);
	}

	/** The puzzle grid's slots as the client has them, obj id plus one, 0 for empty. */
	static int[] gridSlots() throws Exception {
		Class<?> comp = Class.forName("jagex2.config.Component");
		Object com = comp.getMethod("get", int.class)
			.invoke(null, Integer.valueOf(puzzleInt("GRID")));
		return com == null ? null : (int[]) comp.getField("invSlotObjId").get(com);
	}

	/**
	 * The world map: the orb beside the minimap, and the two ways of opening the window.
	 *
	 * THE WINDOW ITSELF IS NOT IN THESE PICTURES. It is a JFrame of its own, so the client's
	 * frame does not contain it; what is in the pictures is the orb, in situ on the 2004 frame,
	 * which is the half of this that only an eye can judge. That the click and the key open the
	 * window is read off the client instead.
	 */
	static void worldmap(String prefix) throws Exception {
		waitFrames(20);
		shot(prefix + "_orb");

		// THE APPLET HAS NO WINDOW AND SO HAS NO MAP. This driver builds the client directly,
		// the way the applet does, so there is no ViewBox - and the orb hides itself for the
		// same reason the plugin sidebar does not appear: there is nowhere to open a window.
		// That is the behaviour, so that is what is checked here; the orb's own look is in
		// run_mapwindowpreview and its geometry in MapWindowTest.
		boolean windowed = get("frame") != null;
		say("client has a window: " + windowed);

		int at = orbPixel();
		click(545 + 158, 4 + 142, false);
		waitFrames(25);
		shot(prefix + "_clicked");

		// THE MAP FILES ACTUALLY REACHING THE MAP. This is the one thing only a real client
		// and a real server can say, and the one that was wrong: OnDemand relabels a map file
		// it downloaded that nobody was waiting on from archive 3 to 93, so a map reading only
		// archive 3 saw none of the prefetched world - most of it missing, and a key with
		// almost no icons in it. Nothing short of logging in and watching files land catches
		// that.
		Object map = clientField("worldMap");
		if (map == null) {
			say("FAIL the client has no world map at all");
		} else {
			int before = iconCount(map);
			say((before > 0 ? "ok  " : "FAIL") + " map files reach the world map as the client"
				+ " loads the scene (" + before + " icons)");

			// THE BACKGROUND FETCH OF THE REST OF THE WORLD cannot be checked from here, and
			// saying so is better than a check that passes for the wrong reason. The client's
			// prefetch refuses to mark anything when it has no file store to put it in, and
			// this driver gives the client a fresh home directory with no cache in it. What
			// is checked instead is that the refusal is the reason.
			map.getClass().getMethod("prefetchAll").invoke(map);
			Object od = clientField("onDemand");
			boolean cached = clientField("fileStreams") != null
				&& java.lang.reflect.Array.get(clientField("fileStreams"), 0) != null;
			int marked = odInt(od, "totalPrefetchFiles");
			say("cache on disk: " + cached + ", files marked for prefetch: " + marked);
			if (cached) {
				for (int waited = 0; waited < 40 && iconCount(map) - before < 50; waited++) {
					waitFrames(25);
				}
				say((iconCount(map) > before ? "ok  " : "FAIL")
					+ " the background fetch fills the rest of the world in ("
					+ before + " icons before, " + iconCount(map) + " after)");
			} else {
				say((marked == 0 ? "ok  " : "FAIL")
					+ " no cache, so nothing is marked - the background fetch cannot be"
					+ " checked here");
			}
		}

		if (!windowed) {
			say((mapOpen() ? "FAIL" : "ok  ") + " no window, so no world map window");
			say((at == orbPixel() ? "ok  " : "FAIL")
				+ " and no orb drawn over the minimap's frame");
			say("done");
			log.close();
			System.exit(0);
		}

		say((mapOpen() ? "ok  " : "FAIL") + " clicking the orb opens the world map");
		click(545 + 158, 4 + 142, false);
		waitFrames(25);
		say((mapOpen() ? "FAIL" : "ok  ") + " clicking it again closes it");

		key(KeyEvent.VK_F7, (char) 0);
		waitFrames(25);
		say((mapOpen() ? "ok  " : "FAIL") + " F7 opens it too");
		key(KeyEvent.VK_F7, (char) 0);
		waitFrames(25);
		say((mapOpen() ? "FAIL" : "ok  ") + " and closes it");

		say("done");
		log.close();
		System.exit(0);
	}

	/** The pixel in the middle of where the orb goes, straight off the drawn frame. */
	static int orbPixel() throws Exception {
		waitFrames(3);
		synchronized (LOCK) {
			return canvas.getRGB(545 + 158, 4 + 142) & 0xFFFFFF;
		}
	}

	static int odInt(Object od, String name) {
		try {
			java.lang.reflect.Field f = od.getClass().getDeclaredField(name);
			f.setAccessible(true);
			return f.getInt(od);
		} catch (Exception broken) {
			return -1;
		}
	}

	/** How many icons the world map has indexed so far. */
	static int iconCount(Object map) {
		try {
			Object icons = map.getClass().getMethod("icons").invoke(map);
			Object all = icons.getClass().getMethod("all").invoke(icons);
			return ((Integer) all.getClass().getMethod("size").invoke(all)).intValue();
		} catch (Exception broken) {
			return -1;
		}
	}

	/** A field declared anywhere up this client's class chain - this driver IS a Client. */
	static Object clientField(String name) {
		for (Class<?> at = app.getClass(); at != null; at = at.getSuperclass()) {
			try {
				java.lang.reflect.Field f = at.getDeclaredField(name);
				f.setAccessible(true);
				return f.get(app);
			} catch (NoSuchFieldException keepLooking) {
				continue;
			} catch (Exception broken) {
				return null;
			}
		}
		return null;
	}

	/** Whether the world map window exists and is showing, read off the client. */
	static boolean mapOpen() {
		try {
			// The field is on Client, and this driver IS a Client, so the lookup has to walk
			// up to the class that declares it rather than asking this one.
			Object window = clientField("worldMapWindow");
			return window != null && ((Boolean) window.getClass()
				.getMethod("isVisible").invoke(window)).booleanValue();
		} catch (Exception broken) {
			say("FAIL could not read worldMapWindow: " + broken);
			return false;
		}
	}

	/** Existing user -> login box -> Login. Window coordinates: the title screen is 765x503, centred. */
	/**
	 * Send the player a few tiles on, by clicking the scene the way a player does. The direction
	 * alternates so he walks back and forth about one spot instead of leaving the camera behind.
	 */
	static void walkABit(int n) throws Exception {
		// The SCENE's middle, not the main interface's: in resizable mode the viewport is the whole
		// window and mainX/mainY are where a centred interface would go, which is somewhere else
		// entirely. Clicking there walked him nowhere and the first animated run was eighteen
		// photographs of a man standing still.
		int cx = ((Number) layoutField("vpX")).intValue() + ((Number) layoutField("vpW")).intValue() / 2;
		int cy = ((Number) layoutField("vpY")).intValue() + ((Number) layoutField("vpH")).intValue() / 2;
		int dx = (n / 6) % 2 == 0 ? 90 : -90;
		click(cx + dx, cy + 40, false);
	}

	/**
	 * A rectangle of the last frame, scaled up with no smoothing, written beside the full shot. A
	 * player is about sixty pixels tall in a 512x334 viewport and the thing being judged is a seam
	 * between two garments, so the full frame is unreadable for it and a scaled crop is not.
	 */
	static void zoomShot(String name, int cx, int cy, int w, int h, int scale) throws Exception {
		BufferedImage src;
		synchronized (LOCK) {
			src = canvas;
		}
		// CLAMPED TO THE IMAGE, origin included. Clamping only the width and height leaves an
		// origin that can sit past the bottom of the frame, which makes the height negative and
		// getSubimage throw "(y + height) is outside raster" - and the canvas is whatever the
		// render thread last published, not always the size the layout believes.
		int iw = src.getWidth();
		int ih = src.getHeight();
		int x = Math.min(Math.max(0, cx - w / 2), Math.max(0, iw - 1));
		int y = Math.min(Math.max(0, cy - h / 2), Math.max(0, ih - 1));
		w = Math.max(1, Math.min(w, iw - x));
		h = Math.max(1, Math.min(h, ih - y));
		BufferedImage crop = src.getSubimage(x, y, w, h);
		BufferedImage big = new BufferedImage(w * scale, h * scale, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = big.createGraphics();
		g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
			java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
		g.drawImage(crop, 0, 0, w * scale, h * scale, null);
		g.dispose();
		ImageIO.write(big, "png", new File(out, name + ".png"));
		say("zoom " + name + ".png " + (w * scale) + "x" + (h * scale));
	}

	/** What run() chose, so a relogin comes back to the same layout rather than guessing one. */
	static int winW = 765;
	static int winH = 503;
	static boolean winResizable = false;

	/**
	 * Out and straight back in. A fresh account starts in the tutorial, where login.rs2 hands out
	 * no tabs at all; once %tutorial is past the post, the next login takes the ordinary
	 * ~initalltabs branch and they are there. There is no way to get them without this.
	 */
	static void relogin() throws Exception {
		call("logout");
		waitFor("the title screen", 60000, () -> !app.ingame && geti("titleScreenState") == 0);
		waitFrames(20);
		logIn(dollUser, winResizable, winW, winH);
		waitFor("the scene", 60000, () -> geti("sceneState") == 2);
		waitFrames(60);
	}

	/**
	 * WHERE THE TIME AFTER A LOGOUT GOES.
	 *
	 * Printed as three separate numbers because they have three different fixes: logout() itself
	 * (System.gc and the scene being thrown away), the frames after it (the title screen being
	 * rebuilt), and any stretch of wall clock that belongs to neither - which would mean the loop
	 * is not running, and is what a window that will not close looks like.
	 */
	static void logoutTiming(String prefix) throws Exception {
		// THE HUD BEFORE IT GOES, which is most of the media archive on one screen: the tab
		// stones and their icons, the chat buttons, the minimap with its dots and compass, the
		// map scenes. A sprite group loaded wrongly shows up here and nowhere else in this mode.
		shot(prefix + "_ingame");
		say("settled in game; logging out");
		long t0 = System.nanoTime();
		traceFrom = t0;
		traceFrames = 0;
		traceSlowest = 0L;
		logoutNanos = 0L;
		trace = true;
		wantLogout = true;
		// Up to a minute: the report is twenty seconds, so a run that reaches this limit is a
		// different bug and should say so rather than pass.
		long deadline = t0 + 60000000000L;
		boolean back = false;
		long leftGame = 0L;
		while (System.nanoTime() < deadline) {
			if (leftGame == 0L && Boolean.FALSE.equals(get("ingame"))) {
				leftGame = System.nanoTime();
			}
			if (leftGame != 0L && get("imageTitle4") != null) {
				back = true;
				break;
			}
			Thread.sleep(10L);
		}
		long t1 = System.nanoTime();
		trace = false;
		say("");
		say(String.format("  logout() itself          %.2fs", Double.valueOf(logoutNanos / 1e9)));
		say(String.format("  until ingame went false  %.2fs", Double.valueOf((leftGame - t0) / 1e9)));
		say(String.format("  until the title art back %.2fs", Double.valueOf((t1 - t0) / 1e9)));
		say(String.format("  frames drawn meanwhile   %d, slowest %.2fs", Integer.valueOf(traceFrames),
			Double.valueOf(traceSlowest / 1e9)));
		// THE NUMBER THAT MATTERS. A frame rate anywhere near normal with seconds on the clock means
		// the frames are not where the time is going; a handful of frames means the loop is stalled.
		double seconds = (t1 - t0) / 1e9;
		say(String.format("  which is %.1f frames a second", Double.valueOf(traceFrames / Math.max(0.001D, seconds))));
		waitFrames(20);
		shot(prefix + "_aftertitle");
		say((back ? "  ok   " : "  FAIL ") + "the title screen comes back after a logout");
		say((seconds < 3.0D ? "  ok   " : "  FAIL ")
			+ String.format("and does so promptly (%.2fs)", Double.valueOf(seconds)));
		// THE CLIENT'S OWN THREADS ARE NOT DAEMONS, so returning from here leaves the JVM up and
		// the runner waiting on a process that will never exit. Every other mode that ends the run
		// itself says so the same way.
		log.close();
		System.exit(0);
	}

	static void logIn(String user, boolean resizable, int w, int h) throws Exception {
		int lx = resizable ? (Math.max(w, 765) - 765) / 2 : 0;
		int ly = resizable ? (Math.max(h, 503) - 503) / 2 : 0;
		// TWO TITLE SCREENS, and this has to drive either. The stock 377 one is a splash with an
		// "Existing User" button that opens a login box - that is the click below, and the state it
		// waits for. Death Plateau's own draws the username, password and an ENTER button straight
		// away, so there is no second state to reach and the wait used to time out with "timed out
		// waiting for the login box", which reads like the server never answered.
		click(lx + 765 / 2 + 80, ly + 503 / 2 + 40, false);
		try {
			waitFor("the login box", 5000, () -> geti("titleScreenState") == 2);
		} catch (RuntimeException e) {
			say("no login box to open - a title screen that is already one (state "
				+ get("titleScreenState") + ")");
		}
		set("username", user);
		set("password", "shots123");
		say("logging in as '" + get("username") + "'");
		// ...and their buttons are in different places: the stock one 80 left of centre and 70 down,
		// Death Plateau's centred and 95 down. Alternated rather than chosen, so neither screen has
		// to be identified.
		int[][] buttons = {
			{ lx + 765 / 2 - 80, ly + 503 / 2 + 70 },
			{ lx + 765 / 2, ly + 503 / 2 + 95 }
		};
		int button = 0;
		// The same account twice in a row (two client builds compared) is still logged in for a
		// minute after the last run's socket closed: try again until the server lets it back in.
		long giveUp = System.currentTimeMillis() + 150000L;
		while (true) {
			click(buttons[button % buttons.length][0], buttons[button % buttons.length][1], false);
			button++;
			try {
				waitFor("the game", 15000, () -> app.ingame && geti("sceneState") == 2);
				break;
			} catch (RuntimeException e) {
				if (app.ingame || System.currentTimeMillis() > giveUp) {
					waitFor("the game", 45000, () -> app.ingame && geti("sceneState") == 2);
					break;
				}
				say("not in yet (" + get("loginMessage0") + " " + get("loginMessage1") + "), trying again");
				Thread.sleep(5000);
			}
		}
		say("logged in");
		waitFrames(50);
	}

	// ------------------------------------------------------------------------ the equipment doll
	/**
	 * 474's Equipment Stats window (equipment_stats.if) with one weapon in hand and then another.
	 * The figure in it is the component with client code 328, and its pose is meant to be the stand
	 * seq the server gave the player for whatever they hold - a staff carried like a staff, a whip
	 * like a whip. Every weapon named in -Dshots.weapons gets a frame of the window and a line of
	 * what the client actually has for the doll, so a pose that never changes can be told apart from
	 * one that changes to something that happens to look the same.
	 *
	 * Weapons are wielded from Equipment Stats' own side panel (equipment_side.if), which is where
	 * the bug was reported: that leaves the window open, so the doll is asked to change pose in place.
	 */
	/**
	 * MILESTONE ANNOUNCEMENTS, photographed in the chatbox that draws them.
	 *
	 * The engine-side sim (engine tools/sim/milestones.ts) proves which lines are sent and to whom.
	 * It cannot show what they look like: the colours are tags the CLIENT turns into pixels, the
	 * rank and XP-mode icons are sprites it substitutes for "@cr3@", and the chatbox is parchment,
	 * which is the whole reason the labels are shadowed. So this triggers the real thing on a real
	 * world and photographs the result.
	 *
	 * ::advancestat is the trigger on purpose: it zeroes the skill and calls addXp, which is the
	 * only path that fires [advancestat] and so [label,levelup]. ::setstat writes the number
	 * straight into the save and announces nothing.
	 *
	 * Run it twice on the same skill and the second time is the ordinary line - the server first has
	 * been claimed by the first - which is how both forms get into one run.
	 *
	 * THIS MODE NO LONGER WORKS, and is kept for the shots it already took and for whatever
	 * replaces it. Since 2026-11-16 a stat written by a staff command marks the account
	 * (%milestone_cheated) and nothing it does is announced afterwards - which is the point of the
	 * change, and it takes ::advancestat with it, because the mark is set before the experience is.
	 * ::setvar milestone_cheated 0 straight afterwards does not get it back either: the suppression
	 * is read by [label,levelup] off the ENGINE queue a tick or more later, so clearing it races
	 * the thing it is clearing it for.
	 *
	 * Anything that photographs these lines again has to trigger them the way a player does -
	 * earned experience - or be handed a command that grants it without marking the account. The
	 * engine-side sim (engine tools/sim/milestones.ts) covers which lines are sent, to whom, and
	 * that none of them is wide enough to wrap; what it cannot cover is how they look.
	 */
	/**
	 * WHAT A BROADCAST LOOKS LIKE, drawn by the client, from text the SERVER wrote.
	 *
	 * -Dshots.lines=<file> is the output of the engine's tools/sim/milestonelines.ts: "## " starts
	 * a group and every other line is one broadcast, exactly as World.broadcastMilestone would
	 * send it. Each group is photographed on its own.
	 *
	 * WHY NOT END TO END, like milestones() above tried to be. Every way to reach these lines from
	 * inside the game is a staff command, and since 2026-11-16 a staff command marks the account
	 * and mutes its milestones - on purpose. Nothing that can be typed into a client can make an
	 * account earn 200m experience or fill a collection log page legitimately, so a sim produces
	 * the text and this draws it.
	 *
	 * The division is the honest one. What a line SAYS is the server's, and comes from the real
	 * procs through the real broadcast path - retyping it here would photograph something nobody
	 * will ever see. What it LOOKS like is the client's: the colours are tags it turns into
	 * pixels, "@cr3@" is a sprite it substitutes, and the 456-pixel wrap is its own. addMessage is
	 * the single choke point every server game message arrives at (Client.java:10659 passes
	 * exactly these three arguments), so this enters the client where a real broadcast does.
	 */
	static void broadcastlook(String prefix) throws Exception {
		String file = System.getProperty("shots.lines", "");
		if (file.isEmpty()) {
			say("FAIL -Dshots.lines=<file> is required");
			log.close();
			System.exit(1);
		}
		// OUT OF THE TUTORIAL, AND THEN A RELOG. The varp is the server's side of it; the client
		// has its own - stickyChatInterfaceId, the lesson's chatbox - and while that is set it
		// turns every game message into a "Click to continue" modal drawn over the top. The first
		// run of this came back with exactly that: one line of the two, under a modal. Only a
		// fresh login clears it, because that is when login.rs2 takes the non-tutorial branch.
		command("::setvar tutorial 1000");
		waitFrames(20);
		relogin();
		waitFrames(30);

		List<String> titles = new ArrayList<String>();
		List<List<String>> groups = new ArrayList<List<String>>();
		for (String raw : java.nio.file.Files.readAllLines(java.nio.file.Paths.get(file))) {
			String line = raw.trim();
			if (line.isEmpty()) {
				continue;
			}
			if (line.startsWith("## ")) {
				titles.add(line.substring(3));
				groups.add(new ArrayList<String>());
			} else if (!groups.isEmpty()) {
				groups.get(groups.size() - 1).add(line);
			}
		}
		say("read " + groups.size() + " group(s) from " + file);

		for (int i = 0; i < groups.size(); i++) {
			clearChatbox();
			for (String line : groups.get(i)) {
				// "" sender and type 0: a server game message, the same three arguments the
				// MESSAGE_GAME packet hands addMessage.
				call("addMessage", "", line, Integer.valueOf(0));
			}
			set("redrawChatback", Boolean.TRUE);
			waitFrames(10);
			say("group " + (i + 1) + ": " + titles.get(i));
			for (String line : groups.get(i)) {
				say("   " + line);
			}
			shot(prefix + "_broadcast" + (i + 1));
		}
		say("done");
		log.close();
		System.exit(0);
	}

	/** Empty the chatbox so one group of lines is photographed on its own. */
	static void clearChatbox() throws Exception {
		synchronized (LOCK) {
			String[] text = (String[]) get("messageText");
			String[] sender = (String[]) get("messageSender");
			int[] type = (int[]) get("messageType");
			for (int i = 0; i < text.length; i++) {
				text[i] = null;
				sender[i] = null;
				type[i] = 0;
			}
		}
		set("redrawChatback", Boolean.TRUE);
		waitFrames(4);
	}

	static void milestones(String prefix) throws Exception {
		say("NOTE: ::advancestat no longer announces anything - a stat set by a command marks the");
		say("account and mutes its milestones. This mode will photograph an empty chatbox. See the");
		say("comment above milestones() in ResizableShots.java.");
		// Out of the tutorial, or every broadcast is swallowed: World.broadcastMilestone skips a
		// player with a lesson open, because the client turns a game message into a modal there.
		command("::setvar tutorial 1000");
		waitFrames(20);
		// AND THE LEVEL-UP POPUP OFF, or there is nothing to photograph: the popup is a modal drawn
		// OVER the chatbox, so the first run of this came back with pictures of "Click here to
		// continue" and the broadcast hidden behind it. It is also what every player who levels more
		// than occasionally turns off.
		command("::setvar option_levelup 1");
		waitFrames(20);

		// THE NEW-PLAYER LINE IS SENT BY [login,_] AND NOWHERE ELSE, so it takes a relog to see.
		command("::setvar milestone_welcomed 0");
		waitFrames(10);
		relogin();
		waitFrames(30);
		shot(prefix + "_newplayer");

		command("::advancestat fishing 99");
		waitFrames(50);
		shot(prefix + "_99_first");

		command("::advancestat fishing 99");
		waitFrames(50);
		shot(prefix + "_99_again");

		String[] combat = { "attack", "strength", "defence", "hitpoints", "ranged", "magic", "prayer" };
		for (String stat : combat) {
			command("::advancestat " + stat + " 99");
			waitFrames(30);
		}
		shot(prefix + "_combat126");

		String[] rest = { "cooking", "woodcutting", "fletching", "firemaking", "crafting", "smithing",
			"mining", "herblore", "agility", "thieving", "slayer", "farming", "runecraft", "construction", "hunter" };
		for (String stat : rest) {
			command("::advancestat " + stat + " 99");
			waitFrames(30);
		}
		shot(prefix + "_maxcape");

		say("done");
		log.close();
		System.exit(0);
	}

	static void doll(String prefix) throws Exception {
		String[] weapons = System.getProperty("shots.weapons", "staff_of_air,bronze_sword").split(",");
		// A throwaway account's first login lands it on Tutorial Island, where login.rs2 jumps to
		// @start_tutorial and clears every tab - including Worn Equipment, which this window hangs
		// off. The ::tele in run() has already moved it away, so logging out and straight back in
		// takes the ordinary branch (~initalltabs) and the tabs are there.
		if (tabInterface(4) == -1) {
			say("no Worn Equipment tab (still the tutorial's): logging out and back in");
			call("logout");
			waitFor("the title screen", 60000, () -> !app.ingame && geti("titleScreenState") == 0);
			waitFrames(20);
			logIn(dollUser, false, 765, 503);
			waitFor("the scene", 60000, () -> geti("sceneState") == 2);
			waitFrames(60);
		}
		say("Worn Equipment tab is interface " + tabInterface(4));
		// a whip wants 70 Attack and a trident 75 Magic, and a throwaway account has neither
		String[] stats = { "attack", "strength", "defence", "ranged", "magic", "hitpoints" };
		for (int i = 0; i < stats.length; i++) {
			command("::setstat " + stats[i] + " 99");
		}
		waitFrames(10);
		// the Worn Equipment tab, then its "Show Equipment Stats" button (wornitems:stats_button is
		// x=45 y=210 34x34 inside a sidebar the fixed layout draws at SIDE_X,205)
		set("selectedTab", Integer.valueOf(4));
		set("redrawSidebar", Boolean.TRUE);
		set("redrawSideicons", Boolean.TRUE);
		waitFrames(10);
		int[] button = windowOf(((Number) staticField("SIDE_X")).intValue() + 45 + 17, 205 + 210 + 17);
		click(button[0], button[1], false);
		waitFor("the Equipment Stats window", 15000, () -> geti("viewportInterfaceId") != -1);
		waitFrames(40);
		dollSay("bare");
		dollShot(prefix + "_bare");
		for (int i = 0; i < weapons.length; i++) {
			String weapon = weapons[i].trim();
			// The slot ::give fills, found by watching the side panel change rather than by taking
			// whichever slot holds something: wielding puts the weapon that came off back into the
			// inventory, so from the second weapon on there is always something else in there.
			int[] was = sideSlots();
			int held = wornPart(RIGHT_HAND);
			command("::give " + weapon);
			int slot = filledSlot(was);
			if (slot < 0) {
				say("FAIL ::give " + weapon + " put nothing in the side panel");
				continue;
			}
			int[] at = invSlotAt(slot);
			click(at[0], at[1], false);
			// A wield is a round trip - the op goes to the server, ~update_all answers with a new
			// appearance - so the frame is taken once the hand has actually changed, not a fixed
			// number of frames later.
			for (int waited = 0; waited < 40 && wornPart(RIGHT_HAND) == held; waited++) {
				waitFrames(5);
			}
			if (wornPart(RIGHT_HAND) == held) {
				say("FAIL " + weapon + " would not go on from the side panel (slot " + slot + ")");
			}
			waitFrames(30);
			dollSay(weapon);
			dollShot(prefix + "_" + weapon);
		}
		say("done");
		log.close();
		System.exit(0);
	}

	// ------------------------------------------------------------------------------ kits
	/**
	 * KITS MODE: the Old School hairstyles, beards and clothes, seen where a player meets them.
	 *
	 * 1. The character design screen, driven with its own arrows: a man's hair and beard stepped
	 *    BACKWARDS from the default, which wraps to the end of the list - the newest kits - then a
	 *    woman's, beard included (a 377 woman has none, so hers starts at "no beard"), then back to
	 *    the man, legs stepped onto an Old School kit past 254, and Accept - which then has to send
	 *    the design as opcode 5, two bytes a kit.
	 * 2. That man in the world, face on and side on (shots.yaws), cropped and enlarged.
	 * 3. The Falador hairdresser's "newer styles": his dialogue (the player's own face in the
	 *    chatbox), the style browser, and two steps through it.
	 *
	 * Run with -Dshots.tele inside the hairdresser's (0,46,52,3,51). login.rs2 only hands out the design
	 * screen to a %tutorial 0 player standing ON Tutorial Island, and run() has teleported away, so
	 * the player is put back there, at the start, and logged in again.
	 */
	static void kits(String prefix) throws Exception {
		// -Dshots.kitsfrom=hairdresser or thessalia: start there, on an account that has done the rest
		// (run() has already put it at the hairdresser's)
		String from = System.getProperty("shots.kitsfrom", "");
		if (from.equals("hairdresser")) {
			kitsHairdresser(prefix);
		}
		if (from.equals("hairdresser") || from.equals("thessalia")) {
			kitsThessalia(prefix);
			finish();
		}
		if (geti("viewportInterfaceId") == -1) {
			say("no design screen: back to the start of Tutorial Island and logging in again");
			command("::setvar tutorial 0");
			command("::tele 0,48,48,22,34");
			waitFrames(60);
			relog();
		}
		for (int i = 0; i < 300 && designCom(326) == null; i++) {
			waitFrames(5);
		}
		if (designCom(326) == null) {
			say("FAIL no design screen: main interface " + geti("viewportInterfaceId") + ", last error " + comError);
			finish();
		}
		waitFrames(20);
		kitsSay("male default");
		shot(prefix + "_design_male");
		designClick(300, 3);
		kitsSay("male hair -3");
		shot(prefix + "_design_male_hair");
		designClick(302, 2);
		kitsSay("male hair -3, beard -2");
		shot(prefix + "_design_male_beard");

		designClick(325, 1);
		kitsSay("female default");
		shot(prefix + "_design_female");
		designClick(300, 4);
		kitsSay("female hair -4");
		shot(prefix + "_design_female_hair");
		designClick(300, 1);
		designClick(302, 1);
		kitsSay("female hair -5, beard -1 (the last woman's jaw)");
		shot(prefix + "_design_female_beard");
		designClick(303, 1);
		kitsSay("female beard +1 (back to none)");

		designClick(324, 1);
		designClick(300, 5);
		designClick(302, 1);
		// and legs past kit 254, so the design has to go as opcode 5, two bytes a kit
		designClick(310, 1);
		kitsSay("male hair -5, beard -1, legs -1, accepting");
		shot(prefix + "_design_accept");
		designClick(326, 1);
		waitFor("the design screen to close", 15000, () -> geti("viewportInterfaceId") == -1);
		waitFrames(40);
		kitsSay("in the world");

		// Out of the tutorial for good and logged in again, so the tutorial's own chatbox is gone and
		// the hairdresser talks to him as he would to anyone.
		command("::setvar tutorial 1000");
		command("::give coins 20000");
		command("::tele " + System.getProperty("shots.tele", "0,46,52,3,51"));
		waitFrames(60);
		relog();
		for (String yaw : System.getProperty("shots.yaws", "0,512").split(",")) {
			pinYaw = Integer.parseInt(yaw.trim()) & 0x7FF;
			waitFrames(15);
			String tag = prefix + "_world_y" + yaw.trim();
			shot(tag);
			zoomShot(tag + "_zoom", 4 + 512 / 2, 4 + 334 / 2 - 22, 76, 96, 5);
		}
		pinYaw = 0;
		waitFrames(10);
		kitsSay("logged in again");
		kitsHairdresser(prefix);
		kitsThessalia(prefix);
		finish();
	}

	/** The hairdresser's "newer styles": his dialogue, the style browser, two steps, and buying. */
	static void kitsHairdresser(String prefix) throws Exception {
		// he wanders his shop, and the coarse sweep can pass either side of him
		if (menuSweep("Talk-to Hairdresser") == null && fineSweep("Talk-to Hairdresser") == null) {
			say("FAIL no Talk-to Hairdresser in view");
			shot(prefix + "_hairdresser_missing");
			finish();
		}
		dialogue(prefix + "_talk_npc");          // Good afternoon sir...
		pick(3, prefix + "_talk_ask");           // Do you have any newer styles? (his own face)
		cont(prefix + "_talk_mirror");           // I certainly do! ...
		pick(1, prefix + "_talk_hair");          // A new hairstyle, please.
		key(KeyEvent.VK_SPACE, ' ');
		waitFor("the style browser", 15000, () -> geti("viewportInterfaceId") != -1);
		waitFrames(40);
		kitsSay("browser open");
		shot(prefix + "_browse_open");
		browseClick("Next style");
		kitsSay("browser next");
		shot(prefix + "_browse_next");
		browseClick("Next style");
		browseClick("Next colour");
		kitsSay("browser next, colour next");
		shot(prefix + "_browse_next2");
		browseClick("Confirm");
		waitFor("the browser to close", 15000, () -> geti("viewportInterfaceId") == -1);
		waitFrames(10);
		dialogue(prefix + "_browse_bought");
		kitsSay("bought");
		key(KeyEvent.VK_SPACE, ' ');
		waitFrames(20);
	}

	/**
	 * Thessalia's tops: the sleeves row, and the window closed without buying, which has to put the
	 * old top and sleeves back.
	 */
	static void kitsThessalia(String prefix) throws Exception {
		command("::tele " + System.getProperty("shots.thessalia", "0,50,53,4,25"));
		waitFrames(100);
		waitFor("the scene", 30000, () -> geti("sceneState") == 2);
		waitFrames(60);
		if (menuSweep("Talk-to Thessalia") == null && fineSweep("Talk-to Thessalia") == null) {
			say("FAIL no Talk-to Thessalia in view");
			shot(prefix + "_thessalia_missing");
			finish();
		}
		choose(1);                                // What have you got?
		choose(1);                                // Tell me more about this makeover.
		choose(3);                                // Do you have any newer styles?
		choose(1);                                // I'd like a new top please.
		int[] before = appearance();
		waitFor("a dialogue", 15000, () -> geti("chatInterfaceId") != -1 && !((Boolean) get("pressedContinueOption")).booleanValue());
		waitFrames(10);
		key(KeyEvent.VK_SPACE, ' ');
		waitFor("the style browser", 15000, () -> geti("viewportInterfaceId") != -1);
		waitFrames(40);
		kitsSay("top browser open");
		shot(prefix + "_top_open");
		browseClick("Next style");
		browseClick("Next sleeves");
		kitsSay("top next, sleeves next");
		shot(prefix + "_top_next");
		// the window's X: the one component with buttontype=close (3)
		int[] at = findCom(c -> c.getClass().getField("buttonType").getInt(c) == 3);
		click(at[0], at[1], false);
		waitFor("the browser to close", 15000, () -> geti("viewportInterfaceId") == -1);
		waitFrames(60);
		kitsSay("top browser closed");
		int[] after = appearance();
		say((java.util.Arrays.equals(before, after) ? "  ok   " : "  FAIL ")
			+ "closing without buying puts the old top back");
		shot(prefix + "_top_closed");
	}

	/**
	 * menuSweep on a finer grid, outward from the player in the fixed viewport: its 44x34 steps can
	 * pass either side of a slim npc standing a few tiles off.
	 */
	static int[] fineSweep(String verb) throws Exception {
		int cx = 4 + 256, cy = 4 + 167;
		for (int ring = 1; ring <= 10; ring++) {
			for (int dy = -ring; dy <= ring; dy++) {
				for (int dx = -ring; dx <= ring; dx++) {
					if (Math.abs(dx) != ring && Math.abs(dy) != ring) {
						continue;
					}
					int x = cx + dx * 22, y = cy + dy * 15;
					if (x < 8 || y < 8 || x > 512 || y > 334) {
						continue;
					}
					click(x, y, true);
					waitFrames(2);
					Integer row = menuRowOf(verb);
					if (row != null) {
						synchronized (LOCK) {
							call("useMenuOption", row);
						}
						waitFrames(10);
						say("found '" + verb + "' at " + x + "," + y + " on the fine sweep");
						return new int[] { x, y };
					}
					key(KeyEvent.VK_ESCAPE, (char) 27);
					waitFrames(1);
				}
			}
		}
		say("no '" + verb + "' on the fine sweep either");
		return null;
	}

	static int[] appearance() {
		try {
			Object me = Client.class.getField("localPlayer").get(null);
			return ((int[]) me.getClass().getField("field1674").get(me)).clone();
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	/**
	 * Space through whatever is being said until a choice is up, then take option n of it, and
	 * photograph nothing: the hairdresser's run has the pictures, this only gets to the window.
	 */
	static void choose(int n) throws Exception {
		for (int i = 0; i < 12; i++) {
			waitFor("a dialogue", 15000, () -> geti("chatInterfaceId") != -1 && !((Boolean) get("pressedContinueOption")).booleanValue());
			waitFrames(10);
			int options = ((Integer) call("dialogueOptionCount", Integer.valueOf(geti("chatInterfaceId")))).intValue();
			if (options != -1) {
				key(KeyEvent.VK_1 + n - 1, (char) ('0' + n));
				waitFrames(15);
				return;
			}
			key(KeyEvent.VK_SPACE, ' ');
			waitFrames(15);
		}
		say("FAIL no choice came up");
	}

	static void finish() {
		say("done");
		log.close();
		System.exit(0);
	}

	static void relog() throws Exception {
		call("logout");
		waitFor("the title screen", 60000, () -> !app.ingame && geti("titleScreenState") == 0);
		waitFrames(20);
		logIn(dollUser, winResizable, winW, winH);
		waitFor("the scene", 60000, () -> geti("sceneState") == 2);
		waitFrames(60);
	}

	/** The design kits and colours, and the local player's appearance as the server last sent it. */
	static void kitsSay(String what) {
		StringBuilder s = new StringBuilder("  ").append(what).append(": designKits");
		for (int k : (int[]) get("designKits")) {
			s.append(' ').append(k);
		}
		s.append(" gender ").append(Boolean.TRUE.equals(get("designGender")) ? "male" : "female");
		try {
			Object me = Client.class.getField("localPlayer").get(null);
			if (me != null) {
				s.append(" | appearance");
				for (int a : (int[]) me.getClass().getField("field1674").get(me)) {
					s.append(' ').append(a >= 0xC000 ? "k" + (a - 0xC000) : a >= 512 ? "o" + (a - 512) : a >= 256 ? "k" + (a - 256) : String.valueOf(a));
				}
			}
		} catch (Exception e) {
			s.append(" (" + e + ")");
		}
		say(s.toString());
	}

	/** Window centre of the open main interface's component with this client code, or null. */
	static int[] designCom(int code) {
		try {
			return findCom(c -> c.getClass().getField("clientCode").getInt(c) == code);
		} catch (Exception e) {
			comError = String.valueOf(e);
			return null;
		}
	}

	static String comError = "none";

	interface ComTest {
		boolean ok(Object c) throws Exception;
	}

	static int[] findCom(ComTest test) throws Exception {
		int main = geti("viewportInterfaceId");
		if (main == -1) {
			return null;
		}
		Class<?> comp = Class.forName("jagex2.config.Component");
		Method get = comp.getMethod("get", int.class);
		int[] at = findCom(comp, get, get.invoke(null, Integer.valueOf(main)), 0, 0, 0, test);
		if (at == null) {
			return null;
		}
		// the fixed layout's window IS the 765x503 frame, viewport at 4,4; the classic layout has no
		// panel for the viewport, so windowOf is asked only when the window is bigger than that
		return winResizable ? windowOf(4 + at[0], 4 + at[1]) : new int[] { 4 + at[0], 4 + at[1] };
	}

	static int[] findCom(Class<?> comp, Method get, Object c, int x, int y, int depth, ComTest test) throws Exception {
		if (c == null || depth > 5) {
			return null;
		}
		if (depth > 0 && test.ok(c)) {
			return new int[] { x + comp.getField("width").getInt(c) / 2, y + comp.getField("height").getInt(c) / 2 };
		}
		int[] kids = (int[]) comp.getField("children").get(c);
		int[] kx = (int[]) comp.getField("childX").get(c);
		int[] ky = (int[]) comp.getField("childY").get(c);
		for (int i = 0; kids != null && i < kids.length; i++) {
			int[] at = findCom(comp, get, get.invoke(null, Integer.valueOf(kids[i])), x + kx[i], y + ky[i], depth + 1, test);
			if (at != null) {
				return at;
			}
		}
		return null;
	}

	static void designClick(int code, int times) throws Exception {
		int[] at = designCom(code);
		if (at == null) {
			say("FAIL no design button " + code);
			return;
		}
		for (int i = 0; i < times; i++) {
			click(at[0], at[1], false);
			waitFrames(8);
		}
		waitFrames(15);
	}

	/**
	 * A button of the style browser, by its option text in kit_browse.if ("Next style", "Confirm"):
	 * a component carries no name in the client. Waits for the server to answer.
	 */
	static void browseClick(String option) throws Exception {
		int[] at = findCom(c -> option.equals(c.getClass().getField("option").get(c)));
		if (at == null) {
			say("FAIL no style browser button '" + option + "'");
			return;
		}
		click(at[0], at[1], false);
		// the server puts it on, sends the appearance, and a tick later the face again
		waitFrames(80);
	}

	/** A chat dialogue is up: photograph it. */
	static void dialogue(String name) throws Exception {
		waitFor("a dialogue", 15000, () -> geti("chatInterfaceId") != -1 && !((Boolean) get("pressedContinueOption")).booleanValue());
		waitFrames(30);
		shot(name);
	}

	/** Space past the dialogue that is up, and photograph the next. */
	static void cont(String name) throws Exception {
		key(KeyEvent.VK_SPACE, ' ');
		waitFrames(10);
		dialogue(name);
	}

	/** Number key n on the options that are up (after spacing past what is in front of them). */
	static void pick(int n, String name) throws Exception {
		key(KeyEvent.VK_SPACE, ' ');
		waitFrames(10);
		waitFor("the options", 15000, () -> geti("chatInterfaceId") != -1 && !((Boolean) get("pressedContinueOption")).booleanValue());
		waitFrames(10);
		key(KeyEvent.VK_1 + n - 1, (char) ('0' + n));
		waitFrames(10);
		dialogue(name);
	}

	// ------------------------------------------------------------------------------ swaps (F10)
	/**
	 * The left-click swaps panel with a list far longer than it can show - the thing that used to be
	 * impossible, because MenuSwaps.MAX was 16 and 16 was however many rows fitted the 334px
	 * viewport. Forty swaps are put in through MenuSwaps itself (its own throwaway cache dir: the
	 * harness sets signlink.storeid and user.home), the panel is opened with a real F10, and it is
	 * scrolled with real wheel events through the client's own listener. Nothing here reaches past
	 * the client's front door, so a frame is what a player would see.
	 */
	static void swaps(String prefix) throws Exception {
		int want = Integer.getInteger("shots.swaps", 40).intValue();
		MenuSwaps.clear();
		String[] kinds = { "yel", "cya", "lre", "whi" };
		String[] verbs = { "Attack", "Talk-to", "Bury", "Take", "Use", "Pickpocket", "Trade with", "Bank" };
		String[] names = { "Guard", "Goblin", "Banker", "Bones", "Coins", "Yew tree", "Furnace", "Altar",
			"Al Kharid warrior", "Hill giant", "Man", "Cow", "Chicken", "Rat", "Iron ore", "Lobster" };
		for (int i = 0; i < want; i++) {
			MenuSwaps.add(kinds[i % kinds.length], names[i % names.length] + " " + (i + 1), verbs[i % verbs.length]);
		}
		say(MenuSwaps.count() == want ? ("ok " + want + " swaps stored, where the old cap was 16")
			: ("FAIL only " + MenuSwaps.count() + " of " + want + " swaps stored (MenuSwaps.MAX is " + MenuSwaps.MAX + ")"));

		openSwaps();
		int rows = ((Number) call("swapPanelRows", Integer.valueOf(want))).intValue();
		int shown = rows - ((Number) staticField("SWAP_PANEL_ACTIONS")).intValue();
		int max = ((Number) call("swapScrollMax", Integer.valueOf(want))).intValue();
		say("ok the panel shows " + shown + " of " + want + " swaps, " + max + "px of list behind the bar");
		shot(prefix + "_swaps_top");

		// Enough notches to reach the bottom of any list, then a few more: the clamp is the thing
		// being tested as much as the scrolling is.
		int[] mid = swapPanelPoint(want, 60, rows / 2);
		wheel(mid[0], mid[1], want);
		int at = geti("swapScrollPx");
		say(at == max ? ("ok the wheel reaches the bottom of the list and stops there (" + at + "px)")
			: ("FAIL the wheel left the list at " + at + "px of " + max));
		int first = ((Number) call("swapFirstRow", Integer.valueOf(want))).intValue();
		say(first + shown == want ? ("ok the last swap stored is the last row drawn (" + (first + 1) + "-" + want + ")")
			: ("FAIL showing " + (first + 1) + "-" + (first + shown) + " of " + want));
		shot(prefix + "_swaps_bottom");

		// The row a click lands on is read through the scroll position, not straight out of the
		// list - the one thing scrolling could quietly get wrong. Cycling the bottom row turns THAT
		// swap into a wildcard, so the check is which one changed.
		String was = MenuSwaps.target(want - 1);
		int[] last = swapPanelPoint(want, 60, rows - 1);
		click(last[0], last[1], false);
		waitFrames(10);
		say(MenuSwaps.isAny(want - 1) ? ("ok a click on the bottom row cycles the bottom swap (" + was + ")")
			: ("FAIL clicking the bottom row changed " + firstWildcard() + ", not " + was));
		shot(prefix + "_swaps_clicked");

		wheel(mid[0], mid[1], -want);
		say(geti("swapScrollPx") == 0 ? "ok the wheel comes back to the top and stops there"
			: ("FAIL the wheel left the list at " + geti("swapScrollPx") + "px going up"));
		shot(prefix + "_swaps_backtotop");

		// The bar's own input, which the wheel never touches: its two arrows, then a press near the
		// foot of the track so the grip jumps there.
		int listH = shown * ((Number) staticField("SWAP_PANEL_ROW_H")).intValue();
		int[] down = swapBarPoint(want, listH - 8);
		hold(down[0], down[1], 15);
		int held = geti("swapScrollPx");
		say(held > 0 ? ("ok holding the bar's down arrow scrolls the list (" + held + "px)")
			: "FAIL holding the bar's down arrow did nothing");
		int[] up = swapBarPoint(want, 8);
		hold(up[0], up[1], 15);
		say(geti("swapScrollPx") < held ? ("ok ...and its up arrow brings it back (" + geti("swapScrollPx") + "px)")
			: ("FAIL the up arrow left the list at " + geti("swapScrollPx") + "px, from " + held));
		int[] track = swapBarPoint(want, listH - 20);
		hold(track[0], track[1], 4);
		say(geti("swapScrollPx") == max ? "ok a press at the foot of the bar takes the grip to the bottom"
			: ("FAIL a press at the foot of the bar left the list at " + geti("swapScrollPx") + "px of " + max));
		shot(prefix + "_swaps_bardragged");
		say("done");
		log.close();
		System.exit(0);
	}

	/** F10 until the swaps panel is actually open, the way openSettings() does it for F9. */
	static void openSwaps() throws Exception {
		for (int i = 0; i < 4; i++) {
			if (((Boolean) get("swapPanelOpen")).booleanValue()) {
				return;
			}
			key(KeyEvent.VK_F10, (char) 0);
			waitFrames(4);
		}
		say("FAIL the F10 swaps panel would not stay open");
	}

	/** A point inside the open swaps panel, in window coordinates: dx across, row down. */
	static int[] swapPanelPoint(int swaps, int dx, int row) throws Exception {
		int hdr = ((Number) staticField("SWAP_PANEL_HEADER_H")).intValue();
		int rh = ((Number) staticField("SWAP_PANEL_ROW_H")).intValue();
		return new int[] {
			((Number) call("swapPanelX")).intValue() + ((Number) layoutField("vpScreenX")).intValue() + dx,
			((Number) call("swapPanelY", Integer.valueOf(swaps))).intValue()
				+ ((Number) layoutField("vpScreenY")).intValue() + hdr + row * rh + rh / 2
		};
	}

	/** A point on the swaps panel's scrollbar, dy pixels down its track, in window coordinates. */
	static int[] swapBarPoint(int swaps, int dy) throws Exception {
		int w = ((Number) staticField("SWAP_PANEL_W")).intValue();
		int bar = ((Number) staticField("SWAP_PANEL_SCROLL_W")).intValue();
		int actions = ((Number) staticField("SWAP_PANEL_ACTIONS")).intValue();
		int rh = ((Number) staticField("SWAP_PANEL_ROW_H")).intValue();
		int[] at = swapPanelPoint(swaps, w - 1 - bar + bar / 2, actions);
		return new int[] { at[0], at[1] - rh / 2 + dy };
	}

	/** A press held down for a few frames and then released: what an arrow or a grip answers. */
	static void hold(int x, int y, int frames) throws Exception {
		hover(x, y);
		waitFrames(2);
		app.mousePressed(new MouseEvent(app, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), 0, x, y, 1, false, MouseEvent.BUTTON1));
		waitFrames(frames);
		app.mouseReleased(new MouseEvent(app, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(), 0, x, y, 1, false, MouseEvent.BUTTON1));
		waitFrames(3);
	}

	/** Which swap ended up a wildcard, for a FAIL message that says what went wrong instead of that it did. */
	static String firstWildcard() {
		for (int i = 0; i < MenuSwaps.count(); i++) {
			if (MenuSwaps.isAny(i)) {
				return "#" + (i + 1) + " (" + MenuSwaps.verb(i) + ")";
			}
		}
		return "nothing";
	}

	/**
	 * Wheel notches through the client's own listener, one per pass: GameShell accumulates them into
	 * a single delta that one update() consumes, so ten notches sent in one breath are one turn of
	 * the wheel as far as the client is concerned.
	 */
	static void wheel(int x, int y, int notches) throws Exception {
		hover(x, y);
		waitFrames(2);
		int step = notches < 0 ? -1 : 1;
		for (int i = 0; i < Math.abs(notches); i++) {
			app.mouseWheelMoved(new MouseWheelEvent(app, MouseWheelEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0,
				x, y, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, step));
			waitFrames(2);
		}
		waitFrames(3);
	}

	/**
	 * A frame of the doll with the window facing straight ahead. The doll sways - client code 328
	 * turns it by the sine of loopCycle - so two frames taken at whatever moment they happen to land
	 * on show the figure at two different angles, and a pixel compare then measures the sway rather
	 * than the pose. loopCycle is put back to 0 so every frame is taken at the same point of it, and
	 * then straight back to where it was: the client counts everything else in loopCycle too, and a
	 * session left sitting at 4 stopped taking typed chat.
	 */
	static void dollShot(String name) throws Exception {
		int was = geti("loopCycle");
		set("loopCycle", Integer.valueOf(0));
		shot(name);
		set("loopCycle", Integer.valueOf(was + 4));
	}

	/** The interface the server put behind one of the sidebar tabs, or -1 if it left that tab empty. */
	static int tabInterface(int tab) {
		return ((int[]) get("tabInterfaceId"))[tab];
	}

	/** The account this run logs in as, so the doll mode can log back in after a tutorial logout. */
	static String dollUser;

	/** Where the weapon sits in the appearance the client has for a player (ClientPlayer.field1674). */
	static final int RIGHT_HAND = 3;

	/** The obj in one slot of that appearance, or 0 for an empty slot. */
	static int wornPart(int part) throws Exception {
		Object self = Client.class.getField("localPlayer").get(null);
		return self == null ? 0 : ((int[]) self.getClass().getField("field1674").get(self))[part];
	}

	/** What the side panel's inventory holds, slot by slot, as the client has it. */
	static int[] sideSlots() throws Exception {
		Class<?> comp = Class.forName("jagex2.config.Component");
		Method get = comp.getMethod("get", int.class);
		// Whatever inventory is on screen: the interface the SERVER pushed into the sidebar, then
		// the open main interface, then the selected TAB - which is where the ordinary inventory
		// lives and which this used to miss entirely, because sidebarInterfaceId is only ever a
		// pushed interface and is -1 while the plain inventory tab is up.
		//
		// The grid is found rather than a filled slot, because this is called BEFORE ::give to take
		// the baseline that filledSlot() compares against, and at that point it is empty.
		int[] roots = { geti("sidebarInterfaceId"), geti("viewportInterfaceId"),
			tabInterface(((Number) get("selectedTab")).intValue()) };
		for (int i = 0; i < roots.length; i++) {
			if (roots[i] == -1) {
				continue;
			}
			Object inv = findInv(comp, get, get.invoke(null, Integer.valueOf(roots[i])), 0);
			if (inv != null) {
				int[] ids = (int[]) comp.getField("invSlotObjId").get(inv);
				if (ids != null) {
					return ids.clone();
				}
			}
		}
		return new int[0];
	}

	/** The slot that has gained something since these were read, waiting up to ten seconds for it. */
	static int filledSlot(int[] was) throws Exception {
		for (int waited = 0; waited < 40; waited++) {
			waitFrames(5);
			int[] now = sideSlots();
			for (int slot = 0; slot < now.length && slot < was.length; slot++) {
				if (now[slot] > 0 && now[slot] != was[slot]) {
					return slot;
				}
			}
		}
		return -1;
	}

	/** What the client has for the doll right now: the stand seq it was given, and the pose it draws. */
	static void dollSay(String what) throws Exception {
		Class<?> comp = Class.forName("jagex2.config.Component");
		Method get = comp.getMethod("get", int.class);
		Object doll = findCode328(comp, get, get.invoke(null, Integer.valueOf(geti("viewportInterfaceId"))), 0);
		Object self = Client.class.getField("localPlayer").get(null);
		int ready = self == null ? -2 : self.getClass().getField("field1181").getInt(self);
		int[] worn = self == null ? null : (int[]) self.getClass().getField("field1674").get(self);
		if (doll == null) {
			say("doll " + what + ": no client-code-328 component in interface " + geti("viewportInterfaceId"));
			return;
		}
		int anim = comp.getField("anim").getInt(doll);
		int frame = comp.getField("field717").getInt(doll);
		int cycle = comp.getField("field709").getInt(doll);
		int frames = -1;
		int transform = -1;
		if (anim >= 0) {
			Class<?> seqc = Class.forName("jagex2.config.SeqType");
			Object[] seqs = (Object[]) seqc.getField("field775").get(null);
			Object seq = seqs[anim];
			frames = seqc.getField("field776").getInt(seq);
			int[] primary = (int[]) seqc.getField("field777").get(seq);
			transform = frame < primary.length ? primary[frame] : -1;
		}
		say("doll " + what + ": readyanim(field1181)=" + ready + " com.anim=" + anim + " com.id="
			+ comp.getField("id").getInt(doll) + " frame=" + frame + "/" + frames + " cycle=" + cycle
			+ " transform=" + transform + " modelType=" + comp.getField("modelType").getInt(doll)
			+ " model=" + comp.getField("model").getInt(doll)
			+ " worn=" + java.util.Arrays.toString(worn)
			+ " hash=" + (self == null ? "?" : Long.toHexString(self.getClass().getField("field1676").getLong(self))));
	}

	/** The doll: the one component of an open interface that carries client code 328. */
	static Object findCode328(Class<?> comp, Method get, Object c, int depth) throws Exception {
		if (c == null || depth > 4) {
			return null;
		}
		if (comp.getField("clientCode").getInt(c) == 328) {
			return c;
		}
		int[] kids = (int[]) comp.getField("children").get(c);
		for (int i = 0; kids != null && i < kids.length && kids[i] != -1; i++) {
			Object found = findCode328(comp, get, get.invoke(null, Integer.valueOf(kids[i])), depth + 1);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * Every draw distance the F9 row offers, in one session: a frame of each and what it costs. The
	 * scene is the only thing that changes, so the frame times compare directly.
	 */
	static void drawDistances(String prefix, int w, int h) throws Exception {
		// NOT still: hiding the npcs means zeroing npcCount, which the npc-info packet reads the
		// next tick ("Too many npcs", and the client throws itself off the server). The other modes
		// get away with it because they sit somewhere with no npcs in view; this one wants a place
		// with something to look at.
		int[] steps = (int[]) Class.forName("jagex2.client.DisplaySettings").getField("DRAW_DISTANCES").get(null);
		double[][] ms = new double[2][steps.length];
		for (int pass = 0; pass < 2; pass++) {
			// the second pass runs the steps backwards: a scene with anything living in it drifts, so
			// two passes in opposite orders show how much of the difference is the draw distance and
			// how much is the minute that went by
			for (int j = 0; j < steps.length; j++) {
				int i = pass == 0 ? j : steps.length - 1 - j;
				long built = System.currentTimeMillis();
				// under the draw lock: the client only ever changes this on its own game thread, and
				// rebuilding the tables under a frame half way through reading them would not end well
				synchronized (LOCK) {
					call("setDrawDistance", Integer.valueOf(steps[i]));
				}
				built = System.currentTimeMillis() - built;
				waitFrames(30);
				if (pass == 0) {
					shot(prefix + "_" + steps[i]);
				}
				drawNanos = 0;
				drawCount = 0;
				waitFrames(200);
				ms[pass][i] = drawNanos / 1e6 / Math.max(1, drawCount);
				say(String.format("draw: %.2f ms/frame over %d frames at %dx%d (%d tiles, pass %d, tables rebuilt in %d ms)",
					ms[pass][i], drawCount, w, h, steps[i], pass + 1, built));
			}
		}
		for (int i = 0; i < steps.length; i++) {
			say(String.format("draw: %d tiles -> %.1f ms/frame (%.2f up, %.2f down)", steps[i],
				(ms[0][i] + ms[1][i]) / 2, ms[0][i], ms[1][i]));
		}
		synchronized (LOCK) {
			call("setDrawDistance", Integer.valueOf(steps[0]));
		}
		waitFrames(10);
		say("done");
		log.close();
		System.exit(0);
	}

	/**
	 * Switching at runtime, in one session: fixed, then resizable at 1280x800, then fixed again. The
	 * fixed frames before and after must be the same pixels - switching back leaves nothing behind.
	 */
	static void toggle(String prefix) throws Exception {
		still = true;
		waitFrames(40);
		shot(prefix + "_1fixed");
		synchronized (LOCK) {
			app.setSize(1280, 800);
		}
		call("setResizable", true);
		waitFrames(40);
		say("resizable now: " + call("isResizable") + ", canvas " + canvas.getWidth() + "x" + canvas.getHeight());
		shot(prefix + "_2resizable");
		synchronized (LOCK) {
			app.setSize(1600, 900);
		}
		waitFrames(40);
		shot(prefix + "_3resized");
		call("setResizable", false);
		synchronized (LOCK) {
			app.setSize(765, 503);
		}
		waitFrames(60);
		say("resizable now: " + call("isResizable"));
		shot(prefix + "_4fixed");
		say("done");
		log.close();
		System.exit(0);
	}

	/** Fixed-screen frames for comparing two client builds: the scene, the bank, a menu. */
	static void compare(String prefix) throws Exception {
		still = true;
		waitFrames(40);
		shot(prefix + "_scene");
		waitFrames(100);
		shot(prefix + "_scene_again");
		click(4 + 300, 4 + 200, true);
		say("menu: " + menu());
		hover(4 + 300 + 5, 4 + 200 + 34);    // over the second row
		waitFrames(5);
		shot(prefix + "_menu");
		set("menuVisible", false);
		hover(-1, -1);
		app.mouseExited(new MouseEvent(app, MouseEvent.MOUSE_EXITED, System.currentTimeMillis(), 0, -1, -1, 0, false));
		openBank();
		waitFrames(30);
		shot(prefix + "_bank");
		say("done");
		log.close();
		System.exit(0);
	}

	/**
	 * How many of N clicks actually happen, at a held frame rate - and, at the slowest of them, that
	 * a click that does happen happens once.
	 *
	 * Run on the fixed 765x503 screen, where drawing costs a couple of milliseconds, and the frame
	 * rate is set by padding every frame (slowDrawMs) instead. GameShell's catch-up loop only reads
	 * the clock, so a padded frame is the same thing to it as a 1920x1080 one, and the rate is the
	 * same on any machine.
	 *
	 *   ~20 ms/frame  one update per frame  - the rate 377 was written for
	 *   ~26 ms/frame  two updates per frame - a big window
	 *   ~60 ms/frame  three or four         - 1920x1080 with something else on the machine
	 */
	static void clickRates(String prefix) throws Exception {
		int row = Integer.getInteger("shots.clickrow", 0).intValue();      // a plain on/off setting
		int n = Integer.getInteger("shots.clicks", 16).intValue();
		String[] pads = System.getProperty("shots.pads", "0,22,40,58").split(",");
		int worst = 0;
		for (String p : pads) {
			slowDrawMs = Integer.parseInt(p.trim());
			waitFrames(25);
			long t0 = System.currentTimeMillis();
			int f0 = frames;
			int u0 = updates;
			waitFrames(60);
			double ms = (System.currentTimeMillis() - t0) / (double) Math.max(1, frames - f0);
			double upf = (updates - u0) / (double) Math.max(1, frames - f0);
			int took = 0;
			for (int i = 0; i < n; i++) {
				openSettings();
				boolean was = qolOn(row);
				int[] at = settingsRowAt(row);
				click(at[0], at[1], false);
				waitFrames(10);
				if (qolOn(row) != was) {
					took++;                 // a click acted on twice would toggle back, and not count
				}
			}
			worst = took == n ? worst : worst + 1;
			say(String.format("%s clicks: %5.1f ms/frame, %.2f updates/frame - %2d of %2d clicks on the F9 '%s' row took effect",
				took == n ? "ok  " : "FAIL", ms, upf, took, n, qolLabel(row)));
		}
		doubleActions();
		slowDrawMs = 0;
		waitFrames(20);
		say("click rates: " + (pads.length - worst) + " of " + pads.length + " rates landed every click");
		say("done");
		log.close();
		System.exit(0);
	}

	/**
	 * At the slowest frame rate: one click, one action. A press that survived an extra update and
	 * was acted on again would walk the player twice or eat two pieces of food off one click.
	 */
	static void doubleActions() throws Exception {
		if (((Boolean) get("qolPanelOpen")).booleanValue()) {
			key(KeyEvent.VK_F9, (char) 0);
			waitFrames(6);
		}
		slowDrawMs = 58;
		waitFrames(30);
		// 1. an item: every click on it acts on it once. The bank's own inventory side is what is
		//    clicked, because a throwaway account is still in the tutorial and has no inventory tab
		//    yet; a left click there banks one item, so six clicks must move six and not twelve.
		//    Done before the walk clicks below - a bank closes the moment the player takes a step.
		command("::give cooked_meat 20");
		waitFrames(20);
		int clicks = 6;
		int banked = 0;
		for (int i = 0; i < clicks; i++) {
			if (geti("sidebarInterfaceId") == -1 && geti("viewportInterfaceId") == -1) {
				openBank();
				waitFrames(40);
			}
			int[] at = invSlotAt();
			int used = invUsed();
			click(at[0], at[1], false);
			waitFrames(25);
			banked += used - invUsed();
			say("   item click " + (i + 1) + " at " + at[0] + "," + at[1] + ": " + used + " -> " + invUsed() + " slots used");
		}
		say((banked == clicks ? "ok   " : "FAIL ") + clicks + " clicks on an inventory item banked "
			+ banked + " of them, one each");
		call("closeInterfaces");
		waitFrames(20);
		// 2. the scene: every left click runs exactly one menu option (Walk here, or whatever is there)
		int n = 8;
		int once = 0;
		int more = 0;
		int never = 0;
		for (int i = 0; i < n; i++) {
			int before = menuOptions;
			click(100 + i % 4 * 40, 80 + i % 3 * 40, false);
			waitFrames(12);
			int ran = menuOptions - before;
			if (ran == 1) {
				once++;
			} else if (ran > 1) {
				more++;
			} else {
				never++;
			}
		}
		say((once == n ? "ok   " : "FAIL ") + n + " walk clicks on the scene at " + slowDrawMs
			+ "ms a frame ran one menu option each (" + once + " once, " + more + " more than once, " + never + " never)");
	}

	/** The 28-slot inventory the bank's side panel shows. */
	/** invUsed, for a waitFor: -1 while there is no pack to read. */
	static int packUsed() {
		try {
			return invUsed();
		} catch (Exception e) {
			return -1;
		}
	}

	static int invUsed() throws Exception {
		Class<?> comp = Class.forName("jagex2.config.Component");
		Method get = comp.getMethod("get", int.class);
		Object inv = null;
		int[] roots = { geti("sidebarInterfaceId"), geti("viewportInterfaceId") };
		for (int i = 0; inv == null && i < roots.length; i++) {
			if (roots[i] != -1) {
				inv = findInv(comp, get, get.invoke(null, Integer.valueOf(roots[i])), 0);
			}
		}
		if (inv == null) {
			throw new RuntimeException("no 28-slot inventory in the open interfaces (sidebar " + roots[0]
				+ ", main " + roots[1] + ")");
		}
		int[] ids = (int[]) comp.getField("invSlotObjId").get(inv);
		int used = 0;
		for (int i = 0; i < ids.length; i++) {
			if (ids[i] > 0) {
				used++;
			}
		}
		return used;
	}

	/** The component the inventory on screen belongs to, set by the last invSlotAt(). */
	static Object invComponent;

	/**
	 * The middle of the first slot of the inventory on screen that still holds something, in window
	 * coordinates. Banking a slot leaves it empty rather than closing the gap, so the second click
	 * of a run has to go one slot further along.
	 */
	static int[] invSlotAt() throws Exception {
		return invSlotAt(-1);
	}

	/** The middle of one slot of the inventory on screen, or of the first that holds something (-1). */
	static int[] invSlotAt(int want) throws Exception {
		Class<?> comp = Class.forName("jagex2.config.Component");
		Method get = comp.getMethod("get", int.class);
		int side = geti("sidebarInterfaceId");
		int main = geti("viewportInterfaceId");
		int[] p = null;
		int ox = 0;
		int oy = 0;
		if (side != -1) {
			p = invPath(comp, get, get.invoke(null, Integer.valueOf(side)), 0, 0, 0);
			if (p != null) {
				ox = ((Number) staticField("SIDE_X")).intValue();
				oy = 205;
			}
		}
		if (p == null && main != -1) {
			p = invPath(comp, get, get.invoke(null, Integer.valueOf(main)), 0, 0, 0);
			if (p != null) {
				ox = ((Number) layoutField("vpX")).intValue() + ((Number) layoutField("mainX")).intValue();
				oy = ((Number) layoutField("vpY")).intValue() + ((Number) layoutField("mainY")).intValue();
			}
		}
		if (p == null) {
			// The ordinary inventory TAB, which neither of the two above covers: sidebarInterfaceId
			// is only set when the server pushes a side panel, and viewportInterfaceId when it
			// pushes a main one. With neither open the inventory is still right there in the tab.
			int[] tabs = (int[]) get("tabInterfaceId");
			int tab = tabs[geti("selectedTab")];
			if (tab != -1) {
				p = invPath(comp, get, get.invoke(null, Integer.valueOf(tab)), 0, 0, 0);
				if (p != null) {
					ox = ((Number) staticField("SIDE_X")).intValue();
					oy = 205;
				}
			}
		}
		if (p == null) {
			throw new RuntimeException("no inventory on screen (sidebar " + side + ", main " + main + ")");
		}
		int[] ids = (int[]) comp.getField("invSlotObjId").get(invComponent);
		int cols = comp.getField("width").getInt(invComponent);
		int pitchX = comp.getField("marginX").getInt(invComponent) + 32;
		int pitchY = comp.getField("marginY").getInt(invComponent) + 32;
		for (int slot = 0; slot < ids.length; slot++) {
			if (want == slot || (want == -1 && ids[slot] > 0)) {
				int x = ox + p[0] + slot % cols * pitchX + 16;
				int y = oy + p[1] + slot / cols * pitchY + 16;
				// oy == 205 means these are in the FIXED sidebar's frame and have to be converted
				// to window coordinates. The `side != -1` that used to guard this was written when
				// only a pushed sidebar could land there; the inventory TAB lands there too, with
				// side == -1, so its clicks were sent at fixed coordinates into a resizable window
				// and hit empty screen - "would not go on from the side panel", with the right slot.
				return oy == 205 ? windowOf(x, y) : new int[] { x, y };
			}
		}
		throw new RuntimeException("the inventory on screen is empty");
	}

	/** The top-left of the 28-slot inventory under this component, relative to it. */
	static int[] invPath(Class<?> comp, Method get, Object c, int x, int y, int depth) throws Exception {
		if (c == null || depth > 4) {
			return null;
		}
		int[] ids = (int[]) comp.getField("invSlotObjId").get(c);
		if (ids != null && ids.length == 28) {
			invComponent = c;
			return new int[] { x, y };
		}
		int[] kids = (int[]) comp.getField("children").get(c);
		int[] kx = (int[]) comp.getField("childX").get(c);
		int[] ky = (int[]) comp.getField("childY").get(c);
		for (int i = 0; kids != null && i < kids.length; i++) {
			int[] found = invPath(comp, get, get.invoke(null, Integer.valueOf(kids[i])), x + kx[i], y + ky[i], depth + 1);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * Click a component of the open MAIN interface by the name it carries in the cache.
	 *
	 * The design screen, the bank, a quest scroll - none of them are an inventory, so invSlotAt()
	 * cannot reach them, and their buttons are only ever at one place. This walks the open
	 * interface's tree the way invPath does, adds up the child offsets, and clicks the middle of the
	 * first component whose comName contains the needle. Returns false if there is no such thing,
	 * which a caller should treat as a failure rather than carry on.
	 */
	static boolean clickCom(String needle) throws Exception {
		int main = geti("viewportInterfaceId");
		if (main == -1) {
			return false;
		}
		Class<?> comp = Class.forName("jagex2.config.Component");
		Method get = comp.getMethod("get", int.class);
		int[] at = findCom(comp, get, get.invoke(null, Integer.valueOf(main)), needle, 0, 0, 0);
		if (at == null) {
			return false;
		}
		int ox = ((Number) layoutField("vpX")).intValue() + ((Number) layoutField("mainX")).intValue();
		int oy = ((Number) layoutField("vpY")).intValue() + ((Number) layoutField("mainY")).intValue();
		click(ox + at[0] + at[2] / 2, oy + at[1] + at[3] / 2, false);
		return true;
	}

	/** {x, y, width, height} of the first component under this one whose name contains the needle. */
	static int[] findCom(Class<?> comp, Method get, Object c, String needle, int x, int y, int depth) throws Exception {
		if (c == null || depth > 5) {
			return null;
		}
		Object name = comp.getField("comName").get(c);
		if (name != null && name.toString().contains(needle)) {
			return new int[] { x, y, comp.getField("width").getInt(c), comp.getField("height").getInt(c) };
		}
		int[] kids = (int[]) comp.getField("children").get(c);
		int[] kx = (int[]) comp.getField("childX").get(c);
		int[] ky = (int[]) comp.getField("childY").get(c);
		for (int i = 0; kids != null && i < kids.length; i++) {
			int[] found = findCom(comp, get, get.invoke(null, Integer.valueOf(kids[i])), needle,
				x + kx[i], y + ky[i], depth + 1);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/** Every named component of the open main interface, for finding out what a screen is made of. */
	static void dumpMain() throws Exception {
		int main = geti("viewportInterfaceId");
		if (main == -1) {
			say("no main interface open");
			return;
		}
		Class<?> comp = Class.forName("jagex2.config.Component");
		Method get = comp.getMethod("get", int.class);
		dumpCom(comp, get, get.invoke(null, Integer.valueOf(main)), 0, 0, 0);
	}

	static void dumpCom(Class<?> comp, Method get, Object c, int x, int y, int depth) throws Exception {
		if (c == null || depth > 5) {
			return;
		}
		Object name = comp.getField("comName").get(c);
		if (name != null) {
			say("  com " + name + " at " + x + "," + y + " "
				+ comp.getField("width").getInt(c) + "x" + comp.getField("height").getInt(c));
		}
		int[] kids = (int[]) comp.getField("children").get(c);
		int[] kx = (int[]) comp.getField("childX").get(c);
		int[] ky = (int[]) comp.getField("childY").get(c);
		for (int i = 0; kids != null && i < kids.length; i++) {
			dumpCom(comp, get, get.invoke(null, Integer.valueOf(kids[i])), x + kx[i], y + ky[i], depth + 1);
		}
	}

	/** The 28-slot inventory somewhere under this component. */
	static Object findInv(Class<?> comp, Method get, Object c, int depth) throws Exception {
		if (c == null || depth > 4) {
			return null;
		}
		int[] ids = (int[]) comp.getField("invSlotObjId").get(c);
		if (ids != null && ids.length == 28) {
			return c;
		}
		int[] kids = (int[]) comp.getField("children").get(c);
		for (int i = 0; kids != null && i < kids.length; i++) {
			Object found = findInv(comp, get, get.invoke(null, Integer.valueOf(kids[i])), depth + 1);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	static boolean qolOn(int setting) throws Exception {
		return ((Boolean) Class.forName("jagex2.client.QolSettings").getMethod("on", int.class)
			.invoke(null, Integer.valueOf(setting))).booleanValue();
	}

	static String qolLabel(int setting) throws Exception {
		return (String) Class.forName("jagex2.client.QolSettings").getMethod("label", int.class)
			.invoke(null, Integer.valueOf(setting));
	}

	static void showSelf(boolean on) {
		try {
			Object self = Client.class.getField("localPlayer").get(null);
			if (self != null) {
				Field f = self.getClass().getField("field1680");
				f.setBoolean(self, on);
			}
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	static void openBank() throws Exception {
		for (int attempt = 0; ; attempt++) {
			command("::bank");
			try {
				waitFor("the bank", 6000, () -> geti("viewportInterfaceId") != -1);
				return;
			} catch (RuntimeException e) {
				if (attempt == 2) {
					throw e;
				}
			}
		}
	}

	/**
	 * Clicking the scene beside an open bank, shop or trade screen (Old School behaviour): the
	 * hover beside it offers "Walk here", one left click there walks and the SERVER closes the
	 * window (the client sends only the walk; MOVE_GAMECLICK's clearPendingAction is what closes
	 * it), and the same checks inside the window still reach the window.
	 *
	 * The shop and both trade screens are opened with ::openmain, which is a real server modal of
	 * the real interface - its [if_close] script runs on the walk - with no stock or partner in it.
	 * Where the scene starts is decided by what the window DRAWS, which is the same either way.
	 */
	static void walkAway(String prefix) throws Exception {
		command("::setvar tutorial 1000");
		waitFrames(20);
		String[][] windows = {
			{ "bank", "::bank" },
			{ "shop", "::openmain shop_template" },
			{ "trade", "::openmain trademain" },
			{ "tradeconfirm", "::openmain tradeconfirm" },
		};
		int mainX = ((Number) layoutField("mainX")).intValue() + ((Number) layoutField("vpScreenX")).intValue();
		int mainY = ((Number) layoutField("mainY")).intValue() + ((Number) layoutField("vpScreenY")).intValue();
		boolean ok = true;
		for (int i = 0; i < windows.length; i++) {
			String name = windows[i][0];
			for (int attempt = 0; attempt < 3 && geti("viewportInterfaceId") == -1; attempt++) {
				command(windows[i][1]);
				try {
					waitFor("the " + name, 6000, () -> geti("viewportInterfaceId") != -1);
				} catch (RuntimeException e) {
					if (attempt == 2) {
						throw e;
					}
				}
			}
			int id = geti("viewportInterfaceId");
			waitFrames(20);

			// INSIDE: a spot well within every one of these windows. The hover offers the window's
			// own rows (or only Cancel), never "Walk here", and a left click there leaves the window
			// open and the player where he was.
			int ix = mainX + 120;
			int iy = mainY + 130;
			hover(ix, iy);
			waitFrames(6);
			List<String> inside = menu();
			int[] before = tile();
			click(ix, iy, false);
			waitFrames(25);
			boolean stillOpen = geti("viewportInterfaceId") == id;
			boolean insideOk = !inside.get(0).equals("Walk here") && stillOpen && Arrays.equals(before, tile());
			say((insideOk ? "ok   " : "FAIL ") + name + " (" + id + "): inside it the menu is " + inside
				+ "; a click there leaves it open: " + stillOpen + ", player " + Arrays.toString(before)
				+ " -> " + Arrays.toString(tile()));
			ok &= insideOk;

			// BESIDE: thirty pixels below the 512x334 box, half way across it - open road at the
			// spot this runs at, where the control walk below proved a click walks.
			int bx = mainX + 256;
			int by = mainY + 334 + 30;
			hover(bx, by);
			waitFrames(6);
			List<String> beside = menu();
			shot(prefix + "_" + name + "_hover");
			before = tile();
			click(bx, by, false);
			int sent = frames;
			try {
				waitFor(name + " to close", 8000, () -> geti("viewportInterfaceId") == -1);
			} catch (RuntimeException e) {
				// reported below
			}
			int closedAfter = frames - sent;
			waitFrames(60);
			int[] after = tile();
			boolean closed = geti("viewportInterfaceId") == -1;
			boolean besideOk = beside.get(0).equals("Walk here") && closed && !Arrays.equals(before, after);
			say((besideOk ? "ok   " : "FAIL ") + name + ": beside it the menu is " + beside
				+ "; one click closed it: " + closed + " (" + closedAfter + " frames) and walked "
				+ Arrays.toString(before) + " -> " + Arrays.toString(after));
			shot(prefix + "_" + name + "_after");
			ok &= besideOk;
			if (geti("viewportInterfaceId") != -1) {
				call("closeInterfaces");
				waitFrames(10);
			}
			// back where it started, so every window is judged from the same spot
			command("::tele " + System.getProperty("shots.tele", "0,50,50,22,22"));
			waitFrames(40);
		}
		// THE CONTROL, last, from the same spot: the same click with nothing open walks. Without
		// it a spot that cannot be walked to would read as the window keeping the click.
		int[] start = tile();
		click(mainX + 256, mainY + 334 + 30, false);
		waitFrames(80);
		boolean control = !Arrays.equals(start, tile());
		say((control ? "ok   " : "FAIL ") + "control: with nothing open the same click walks " + Arrays.toString(start)
			+ " -> " + Arrays.toString(tile()));
		ok &= control;
		say(ok ? "walkaway: every check passed" : "walkaway: FAILURES above");
		log.close();
		System.exit(ok ? 0 : 1);
	}

	/** The local player's tile as the client has it: {x, z}. */
	static int[] tile() throws Exception {
		Object self = Client.class.getField("localPlayer").get(null);
		Class<?> c = Class.forName("jagex2.dash3d.ClientEntity");
		return new int[] { c.getField("field1157").getInt(self) >> 7, c.getField("field1158").getInt(self) >> 7 };
	}

	static Object layoutField(String name) throws Exception {
		Object layout = get("layout");
		Field f = layout.getClass().getField(name);
		return f.get(layout);
	}

	// The panels' geometry, asked of Layout itself rather than written down again here, so the
	// harness follows the client when a panel's rectangle changes. CHAT 0, MINIMAP 1, SIDEBAR 2,
	// and in the modern layout TABS_TOP 3 and TABS_BOTTOM 4 as well.
	static final int SIDEBAR = 2;

	static int layoutOn(String method, int panel) throws Exception {
		Object layout = get("layout");
		return ((Number) layout.getClass().getMethod(method, int.class).invoke(layout, Integer.valueOf(panel))).intValue();
	}

	/**
	 * A point of the fixed 765x503 frame, in window coordinates: whichever panel holds it, wherever
	 * this layout put that panel. Asked of Layout rather than written down here, so the harness
	 * follows the client between the classic layout and the modern one, where the tab rows are
	 * panels of their own.
	 */
	static int[] windowOf(int fixedX, int fixedY) throws Exception {
		Object layout = get("layout");
		int panels = layout.getClass().getField("panels").getInt(layout);
		for (int p = 0; p < panels; p++) {
			int px = layoutOn("panelFixedX", p);
			int py = layoutOn("panelFixedY", p);
			if (fixedX >= px && fixedX < px + layoutOn("panelWidth", p) && fixedY >= py && fixedY < py + layoutOn("panelHeight", p)) {
				return new int[] { layoutOn("panelScreenX", p) + fixedX - px, layoutOn("panelScreenY", p) + fixedY - py };
			}
		}
		throw new RuntimeException("no panel holds the fixed point " + fixedX + "," + fixedY);
	}

	/** The panels take the clicks meant for them, and the scene the rest, however big the window. */
	static void resizableChecks(int w, int h, String prefix) throws Exception {
		int ok = 0;
		int bad = 0;
		// 1. a tab button in the bottom-right panel: the Stats tab (second in the top row, fixed x 560..593, y 168..204)
		int tabBefore = geti("selectedTab");
		int[] tabs = (int[]) get("tabInterfaceId");
		int want = -1;
		for (int i = 0; i < 14 && want == -1; i++) {
			if (tabs[i] != -1 && i != tabBefore) {
				want = i;
			}
		}
		// the tab's button in the fixed frame (interface 548's edges), then where the panel put it
		int col = want % 7;
		int fx0 = col == 0 ? 522 : 560 + (col - 1) * 33;
		int fy0 = want < 7 ? 168 : 466;
		int[] tabAt = windowOf(fx0 + 10, fy0 + 15);
		click(tabAt[0], tabAt[1], false);
		int tabAfter = geti("selectedTab");
		boolean t = tabAfter == want;
		say((t ? "ok   " : "FAIL ") + "a click on tab " + want + "'s button in the bottom-right panel selects it (" + tabBefore + " -> " + tabAfter + ")");
		if (t) ok++; else bad++;
		shot(prefix + "_tab");
		// 2. hover the inventory: the menu is the sidebar's
		int[] invAt = windowOf(560, 230);
		hover(invAt[0], invAt[1]);
		waitFrames(5);
		say("hover over the inventory's first slot: " + menu());
		// 3. the minimap: a click walks, setting the flag
		set("flagSceneTileX", 0);
		int[] mapAt = windowOf(545 + 25 + 73 + 30, 4 + 5 + 75 + 10);
		click(mapAt[0], mapAt[1], false);
		waitFrames(3);
		boolean m = geti("flagSceneTileX") != 0;
		say((m ? "ok   " : "FAIL ") + "a click on the minimap in the top-right walks there (flag at " + geti("flagSceneTileX") + ")");
		if (m) ok++; else bad++;
		waitFrames(150);
		// 4. the scene far outside the old 512x334: a left click walks, and the cross lands under the mouse
		int fx = Math.min(w - 300, 900);
		int fy = Math.min(h - 200, 560);
		set("crossMode", 0);
		click(fx, fy, false);
		int crossMode = geti("crossMode");
		boolean c = crossMode == 1 || crossMode == 2;   // yellow: walked there; red: used what was there
		int cx = geti("crossX");
		int cy = geti("crossY");
		Object layout = get("layout");
		int vpX = ((Number) layoutField("vpX")).intValue();
		int vpY = ((Number) layoutField("vpY")).intValue();
		boolean where = cx - vpX == fx && cy - vpY == fy;
		say((c && where ? "ok   " : "FAIL ") + "a left click on the scene at " + fx + "," + fy + " (outside the fixed 512x334) is taken by the scene there (cross " + crossMode + " at viewport " + (cx - vpX) + "," + (cy - vpY) + ")");
		if (c && where) ok++; else bad++;
		shot(prefix + "_walk");
		waitFrames(100);
		// 5. mouse picking across the whole window: sweep a grid, count points where the scene
		//    under the mouse offered something other than Walk here
		int found = 0;
		int far = 0;
		String sample = null;
		int sideW = layoutOn("panelWidth", SIDEBAR) + 11;
		for (int y = 20; y < h - 180; y += 40) {
			for (int x = 20; x < w - sideW; x += 40) {
				hover(x, y);
				waitFrames(2);
				List<String> rows = menu();
				if (rows.size() > 2 || rows.size() == 2 && !rows.get(0).startsWith("Walk here")) {
					found++;
					if (x > 512 || y > 334) {
						far++;
						if (sample == null) {
							sample = x + "," + y + " " + rows;
						}
					}
				}
			}
		}
		boolean p = far > 0;
		say((p ? "ok   " : "FAIL ") + "mouse picking over the whole window: " + found + " grid points found something to click, " + far + " of them outside the fixed viewport, e.g. " + sample);
		if (p) ok++; else bad++;
		if (sample != null) {
			String[] xy = sample.substring(0, sample.indexOf(' ')).split(",");
			click(Integer.parseInt(xy[0]), Integer.parseInt(xy[1]), true);
			say("menu on it: area " + get("menuArea") + " " + menu());
			shot(prefix + "_pickmenu");
			set("menuVisible", false);
		}
		// 5b. walkable overlays: the wilderness level keeps to the bottom-right corner of the open
		//     area, a cave's darkness covers the whole window (ids are content's interface.pack)
		int[] overlays = { Integer.getInteger("shots.wildoverlay", 193), Integer.getInteger("shots.darkoverlay", 12418) };
		String[] names = { "wildoverlay", "darkoverlay" };
		for (int i = 0; i < 2; i++) {
			synchronized (LOCK) {
				set("viewportOverlayInterfaceId", overlays[i]);
			}
			waitFrames(10);
			shot(prefix + "_" + names[i]);
		}
		synchronized (LOCK) {
			set("viewportOverlayInterfaceId", -1);
		}
		// 6. a fullscreen interface is 765x503 and is drawn in the middle of the window; closing it
		//    brings the window-sized viewport back
		synchronized (LOCK) {
			set("fullscreenInterfaceId0", bankId);
		}
		waitFrames(20);
		shot(prefix + "_fullscreen");
		synchronized (LOCK) {
			set("fullscreenInterfaceId0", -1);
			set("redrawFrame", true);
		}
		waitFrames(20);
		Object vp = get("areaViewport");
		int vpw = vp == null ? -1 : vp.getClass().getField("width").getInt(vp);
		boolean fs = vpw == w;
		say((fs ? "ok   " : "FAIL ") + "after a fullscreen interface the viewport is the window's width again (" + vpw + ")");
		if (fs) ok++; else bad++;
		// 7. the F9 panel, drawn and clickable in the middle of the open area: its window row steps
		//    fixed -> classic -> modern -> fixed, and every mode draws
		openSettings();
		waitFrames(5);
		shot(prefix + "_settings");
		int windowRow = ((Number) staticField("ROW_WINDOW")).intValue();
		int started = ((Number) call("displayMode")).intValue();
		clickSettingsRow(windowRow, "displayMode");
		int next = ((Number) call("displayMode")).intValue();
		boolean stepsOn = next == (started + 1) % 3;
		say((stepsOn ? "ok   " : "FAIL ") + "a click on the F9 window row steps the display mode on ("
			+ started + " -> " + next + ", of fixed 0, classic 1, modern 2)");
		if (stepsOn) ok++; else bad++;
		// and each of the three draws: switched here rather than clicked, because a click that lands
		// in the wrong frame is lost (see clickSettingsRow) and this is about the drawing, not the row
		for (int dm = 0; dm < 3; dm++) {
			synchronized (LOCK) {
				call("setDisplayMode", Integer.valueOf(dm));
			}
			waitFrames(30);
			int now = ((Number) call("displayMode")).intValue();
			say((now == dm ? "ok   " : "FAIL ") + "display mode " + dm + " (" + (now == dm ? "drawn" : "did not take, at " + now) + ")");
			if (now == dm) ok++; else bad++;
			shot(prefix + (dm == 0 ? "_switchedfixed" : "_switched" + dm));
		}
		synchronized (LOCK) {
			call("setDisplayMode", Integer.valueOf(started));
		}
		waitFrames(30);
		// 8. the draw distance row, under it: a click steps it on to the next value and saves it
		int[] steps = (int[]) Class.forName("jagex2.client.DisplaySettings").getField("DRAW_DISTANCES").get(null);
		int distRow = ((Number) staticField("ROW_DRAW_DISTANCE")).intValue();
		int before = ((Number) call("drawDistance")).intValue();
		clickSettingsRow(distRow, "drawDistance");
		int after = ((Number) call("drawDistance")).intValue();
		boolean stepped = before == steps[0] && after == steps[1];
		say((stepped ? "ok   " : "FAIL ") + "clicking the draw distance row steps it on (" + before + " -> " + after + " tiles)");
		if (stepped) ok++; else bad++;
		shot(prefix + "_drawdistance");
		synchronized (LOCK) {
			call("setDrawDistance", Integer.valueOf(steps[0]));
		}
		waitFrames(10);
		key(KeyEvent.VK_F9, (char) 0);
		waitFrames(10);
		say("resizable checks: " + ok + " ok, " + bad + " failed");
	}

	// ------------------------------------------------------------------------ Zulrah
	/**
	 * ZULRAH, PHOTOGRAPHED. Four rounds of this boss were sourced from the cache, asserted in a sim
	 * and handed over, and four times the owner came back with something that LOOKED wrong - a dive
	 * with no dive in it, a venom cloud with the wrong model, attack animations a beat out. A sim
	 * cannot see any of that. It can say npc_anim was called and with which id, and every one of
	 * those reports was of an npc_anim that HAD been called, correctly, with the wrong animation.
	 *
	 * So this mode does the thing no sim can. It logs the real client in to a local engine, takes
	 * the priestess's boat out to the shrine, and then for a few hundred frames writes down what the
	 * CLIENT has: which sequence each Zulrah is playing, which frame of it, and how many venom
	 * clouds are on the floor - and photographs every moment that sequence changes. What comes out
	 * is a strip of frames covering a dive, the empty water, a surfacing, a cloud lying on a tile
	 * and each colour's attack, with the seq id printed beside each one.
	 *
	 * -Dshots.zulseqs=id:name,id:name,... labels the ids, so the log reads "zulrah_dive_serpentine"
	 * rather than "5239"; run_zulrahshots.py builds that list out of content/pack/seq.pack.
	 */
	static void zulrah(String prefix) throws Exception {
		// A fight you can watch is a fight you survive: 41 a hit, two of those a beat in the Jad
		// phase, and venom on top. The stats go up here and the hitpoints are topped up in the loop
		// below, because the point of this run is the animation and not the difficulty.
		String[] zstats = { "attack", "strength", "defence", "ranged", "magic", "hitpoints", "prayer" };
		for (int i = 0; i < zstats.length; i++) {
			command("::setstat " + zstats[i] + " 99");
		}
		// Priestess Zul-Gwenwynig will not row anyone who has not volunteered, and volunteering is a
		// conversation. This is the varp that conversation sets.
		command("::setvar zulrah_volunteered 1");
		// ^zulandra_dock - the last plank of Zul-Andra's pier, which is the tile the boat is boarded
		// from.
		command("::tele " + System.getProperty("shots.zultele", "0,34,47,37,48"));
		waitFrames(80);
		waitFor("the Zul-Andra scene", 60000, () -> geti("sceneState") == 2);
		waitFrames(60);
		shot(prefix + "_pier");
		board();
		waitFor("the shrine", 90000, () -> zulNpc() != null);
		waitFrames(20);
		say("in the shrine");
		shot(prefix + "_shrine");
		// Attack it, so the fight is a fight: the beat runs off the player's own timer
		// ([timer,zulrah_fight]) whatever the player does, but a player who never swings never sees
		// the block animation and never has the snake's attention.
		// NO ATTACK AND NO WEAPON. The fight runs off [timer,zulrah_fight] on the player whose
		// instance this is, not off the snake's ap trigger, so Zulrah fights whether it is being hit
		// or not - which is the whole reason that timer exists (zulrah_fight.rs2 says why). Swinging
		// at it bought one thing, the block animation, and cost two: an unarmed swing throws
		// player_combat.rs2's sound_synth on a null weapon sound and puts a script-error dialogue up,
		// and finding something to swing WITH meant right-clicking a 1280x800 viewport looking for a
		// Wield that is in a tab nobody opened. That sweep took long enough for a 99-hitpoint player
		// standing in a venom cloud to die, which is what the second run of this mode did: eight
		// hundred frames of an empty shrine. Watching is what this mode is for.

		int want = Integer.getInteger("shots.zulframes", 900).intValue();
		int maxShots = Integer.getInteger("shots.zulmax", 40).intValue();
		int lastSeq = -999;
		String lastColour = "";
		int shots = 0, gone = 0, seenClouds = 0;
		StringBuilder strip = new StringBuilder();
		for (int f = 0; f < want; f++) {
			waitFrames(1);
			if (f % 60 == 0) {
				command("::setstat hitpoints 99");
			}
			clearOverlays();
			ClientNpc z = zulNpc();
			int clouds = cloudCount();
			if (clouds > seenClouds) {
				seenClouds = clouds;
			}
			if (z == null) {
				// The snake is parked on level 3 between phases, where the client is never told it
				// exists at all. Counting those frames IS the check on the submerged window.
				gone++;
				if (lastSeq != -999) {
					say(String.format("frame %4d  ZULRAH NOT IN THE SCENE (clouds on the floor: %d)", f, clouds));
					if (shots < maxShots) {
						shot(prefix + "_" + two(shots) + "_under");
						shots++;
					}
					strip.append("[under] ");
					lastSeq = -999;
					lastColour = "";
				}
				continue;
			}
			int seq = z.field1171;
			String colour = z.field1370 == null ? "?" : String.valueOf(z.field1370.field1455);
			if (seq != lastSeq || !colour.equals(lastColour)) {
				say(String.format("frame %4d  seq %-30s frame %2d  npc '%s'  clouds %d",
					f, seqLabel(seq), z.field1172, colour, clouds));
				if (shots < maxShots) {
					shot(prefix + "_" + two(shots) + "_" + seqFile(seq));
					shots++;
					// A DIVE AND A RISE GET A BURST, because one frame of them proves nothing. The
					// first frame of a rise is the snake not there yet - that is what a rise starts
					// from - so a single shot on the change looks exactly like the empty water it
					// follows. Five frames spread across the animation is the difference between
					// "the seq was set" and "the snake came up out of the water".
					String label = seqLabel(seq);
					if (label.startsWith("zulrah_dive") || label.startsWith("zulrah_rise")) {
						for (int b = 1; b <= 5 && shots < maxShots; b++) {
							waitFrames(3);
							clearOverlays();
							ClientNpc zb = zulNpc();
							shot(prefix + "_" + two(shots) + "_" + seqFile(seq) + "_b" + b
								+ (zb == null ? "_gone" : "_f" + zb.field1172));
							shots++;
						}
					}
				}
				strip.append(seqLabel(seq)).append(' ');
				lastSeq = seq;
				lastColour = colour;
			}
			// A cloud on the floor deserves a frame of its own, once.
			if (clouds > 0 && !cloudShot) {
				cloudShot = true;
				shot(prefix + "_cloud");
				say("clouds on the floor: " + clouds + ", spotanim ids " + cloudNames());
			}
		}
		say("frames with no Zulrah in the scene: " + gone);
		say("most map spotanims drawn at once: " + seenClouds);
		say("what the client played, in order: " + strip);
	}

	static boolean cloudShot = false;

	static String two(int n) {
		return (n < 10 ? "0" : "") + n;
	}

	/** The Zulrah in the scene, of whatever colour, or null while it is under the water. */
	static ClientNpc zulNpc() {
		try {
			synchronized (LOCK) {
				int count = geti("npcCount");
				int[] ids = (int[]) get("npcIds");
				ClientNpc[] all = (ClientNpc[]) get("npcs");
				for (int i = 0; i < count; i++) {
					ClientNpc n = all[ids[i]];
					if (n != null && n.field1370 != null && "Zulrah".equals(n.field1370.field1455)) {
						return n;
					}
				}
			}
		} catch (RuntimeException ignored) {
		}
		return null;
	}

	/** Board the priestess's boat: right-click the pier until a Board turns up, then take it. */
	static void board() throws Exception {
		if (menuSweep("Board") == null) {
			throw new RuntimeException("no Board option anywhere on the pier - the boat is not in view");
		}
		say("boarding");
		waitFrames(150);
	}

	/**
	 * Right-click a grid over the viewport until a menu carries the wanted verb, then take that row
	 * with the client's own useMenuOption. Sweeping beats computing a screen position: the boat's
	 * tile is known but its pixels depend on the camera, and a menu either has the option or it does
	 * not.
	 */
	static int[] menuSweep(String verb) throws Exception {
		int w = canvas.getWidth(), h = canvas.getHeight();
		int cx = w / 2, cy = (h - 180) / 2;
		// OUTWARD FROM THE MIDDLE, AND IT GIVES UP. A raster scan of a 1280x800 window is a couple of
		// thousand right-clicks at two frames each, which is minutes - long enough for the thing
		// being looked for to move, and long enough for the player to die standing in a cloud. What
		// is being looked for is under the camera, so the rings start there and stop after a few
		// hundred probes with an honest null.
		int probes = 0, cap = Integer.getInteger("shots.sweepcap", 400).intValue();
		for (int ring = 0; ring * 40 < Math.max(w, h) && probes < cap; ring++) {
			for (int dy = -ring; dy <= ring && probes < cap; dy++) {
				for (int dx = -ring; dx <= ring && probes < cap; dx++) {
					if (ring > 0 && Math.abs(dx) != ring && Math.abs(dy) != ring) {
						continue;               // only the new edge of this ring
					}
					int x = cx + dx * 44, y = cy + dy * 34;
					if (x < 20 || y < 40 || x > w - 40 || y > h - 190) {
						continue;
					}
					probes++;
					click(x, y, true);
					waitFrames(2);
					Integer row = menuRowOf(verb);
					if (row != null) {
						synchronized (LOCK) {
							call("useMenuOption", row);
						}
						waitFrames(10);
						say("found '" + verb + "' at " + x + "," + y + " after " + probes + " probes");
						return new int[] { x, y };
					}
					key(KeyEvent.VK_ESCAPE, (char) 27);
					waitFrames(1);
				}
			}
		}
		say("no '" + verb + "' after " + probes + " probes");
		return null;
	}

	/** The raw menuOption index whose text starts with this verb, or null. */
	static Integer menuRowOf(String verb) {
		synchronized (LOCK) {
			Object vis = get("menuVisible");
			if (!(vis instanceof Boolean) || !((Boolean) vis).booleanValue()) {
				return null;
			}
			String[] opts = (String[]) get("menuOption");
			int size = geti("menuSize");
			for (int i = 0; i < size; i++) {
				String o = opts[i] == null ? "" : opts[i].replaceAll("@...@", "");
				if (o.startsWith(verb)) {
					return Integer.valueOf(i);
				}
			}
		}
		return null;
	}

	/** How many map spotanims the client is drawing right now - the venom clouds are these. */
	static int cloudCount() {
		int n = 0;
		synchronized (LOCK) {
			try {
				jagex2.datastruct.LinkList list = (jagex2.datastruct.LinkList) get("spotanims");
				for (Object o = list.head(); o != null; o = list.next()) {
					n++;
				}
			} catch (RuntimeException ignored) {
			} catch (LinkageError ignored) {
			}
		}
		return n;
	}

	/** Their spotanim ids, so the cloud on the floor can be told from the orbs that flew to it. */
	static String cloudNames() {
		StringBuilder b = new StringBuilder();
		synchronized (LOCK) {
			try {
				jagex2.datastruct.LinkList list = (jagex2.datastruct.LinkList) get("spotanims");
				for (Object o = list.head(); o != null; o = list.next()) {
					jagex2.dash3d.MapSpotAnim m = (jagex2.dash3d.MapSpotAnim) o;
					b.append(spotanimId(m.field1530)).append(' ');
				}
			} catch (RuntimeException ignored) {
			} catch (LinkageError ignored) {
			}
		}
		return b.toString();
	}

	static int spotanimId(jagex2.config.SpotAnimType t) {
		jagex2.config.SpotAnimType[] all = jagex2.config.SpotAnimType.field1297;
		for (int i = 0; all != null && i < all.length; i++) {
			if (all[i] == t) {
				return i;
			}
		}
		return -1;
	}

	static java.util.Map<Integer, String> zulSeqs;

	/**
	 * WHAT THE CLIENT DRAWS when a weapon swings, frame by frame.
	 *
	 * The gap this closes: tools/sim/specanims.ts can prove which seq id a weapon plays and which
	 * entity its graphic lands on, and it passed on every animation the owner has reported wrong -
	 * because the id it asserts is the one the obj names, and the obj was naming the granite maul's.
	 * A sim cannot tell a bludgeon's swing from a maul's. This can: it is the client's own renderer,
	 * logged in to a local engine, drawing a real player in real poses.
	 *
	 * ::anim and ::spot play any animation or graphic on the player (debug_anim.rs2, debug_spot.rs2),
	 * so no target and no combat are needed - which is what makes it cheap enough to walk a list.
	 * Every value printed is read out of the client's own ClientEntity rather than assumed: field1171
	 * is the sequence it is playing, field1172 the frame of it, field1161 the spotanim and field1165
	 * that graphic's height.
	 *
	 *     -Dshots.anims="abyssal_bludgeon:abyssal_bludgeon_crush;staff_of_the_dead:human_scythe_sweep"
	 *     -Dshots.anims="dragon_warhammer:osrs_dwh_spec:dwh_spec"      (a special and its graphic)
	 */
	static void weaponanim(String prefix) throws Exception {
		set("selectedTab", Integer.valueOf(3));
		set("redrawSidebar", Boolean.TRUE);
		set("redrawSideicons", Boolean.TRUE);
		waitFrames(20);
		// A fresh account starts in the tutorial and login.rs2 only hands out the tabs once
		// %tutorial has reached ^tutorial_complete, so this run sets it and the next one works -
		// the same two-pass setup the cape mode has.
		command("::setvar tutorial 1000");
		waitFrames(30);
		if (((int[]) get("tabInterfaceId"))[3] == -1) {
			say("account set up (tutorial marked complete) - run again to wield and photograph");
			log.close();
			System.exit(0);
		}
		// CONFIRMED, not sent and hoped for. The client meters what it sends per tick, so a
		// ::setstat in a run of them can be dropped on the way out - and the abyssal bludgeon wants
		// 70 Attack and 70 Strength, so one lost command is the difference between a photograph and
		// "You are not a high enough level to use this item", which arrives as a wield that did
		// nothing and reads as a click that missed. Each is checked against the client's own
		// skillBaseLevel and sent again.
		//
		// The order of SKILLS here is the client's, not a guess: attack 0, defence 1, strength 2,
		// hitpoints 3, ranged 4, prayer 5, magic 6.
		String[] stats = { "attack", "defence", "strength", "hitpoints", "ranged", "prayer", "magic" };
		for (int pass = 0; pass < 5; pass++) {
			int missing = 0;
			for (int i = 0; i < stats.length; i++) {
				if (((int[]) get("skillBaseLevel"))[i] >= 99) {
					continue;
				}
				missing++;
				command("::setstat " + stats[i] + " 99");
				waitFrames(6);
			}
			if (missing == 0) {
				break;
			}
			waitFrames(20);
		}
		StringBuilder levels = new StringBuilder();
		int low = 0;
		for (int i = 0; i < stats.length; i++) {
			int lvl = ((int[]) get("skillBaseLevel"))[i];
			levels.append(stats[i]).append(' ').append(lvl).append("  ");
			if (lvl < 99) {
				low++;
			}
		}
		say("stats: " + levels.toString().trim());
		if (low > 0) {
			say("FAIL " + low + " stat(s) would not go to 99 - a weapon with a requirement will not go on");
		}
		waitFrames(20);
		// THE SIDEBAR HAS TO BE DRAWN before a slot in it can be read: selectedTab says which tab
		// is chosen, sidebarInterfaceId says which interface the client currently has there, and
		// that stays -1 until it redraws. Reading slots first threw an ArrayIndexOutOfBounds out of
		// Component.get(-1), which says nothing about what is wrong.
		// THE GRID, not the pushed sidebar: sidebarInterfaceId stays -1 while the plain inventory
		// tab is up, so waiting on it waits for ever. What matters is that the tab has an interface
		// and that a 28-slot grid can be found in it.
		int side = -1;
		for (int attempt = 0; attempt < 2 && side == -1; attempt++) {
			for (int w = 0; w < 40 && side == -1; w++) {
				set("selectedTab", Integer.valueOf(3));
				set("redrawSidebar", Boolean.TRUE);
				set("redrawSideicons", Boolean.TRUE);
				waitFrames(5);
				if (tabInterface(3) != -1 && sideSlots().length == 28) {
					side = tabInterface(3);
				}
			}
			if (side == -1 && attempt == 0) {
				// The tutorial's tabless login: %tutorial is set now, so the NEXT one has them.
				say("no inventory tab yet (still the tutorial's): logging out and back in");
				relogin();
			}
		}
		if (side == -1) {
			// Say what the client actually has rather than only that it is not what was wanted.
			int[] tabs = (int[]) get("tabInterfaceId");
			StringBuilder sb = new StringBuilder();
			for (int t = 0; t < tabs.length; t++) {
				sb.append(t).append('=').append(tabs[t]).append(' ');
			}
			say("FAIL no sidebar interface. selectedTab=" + get("selectedTab")
				+ " sidebarInterfaceId=" + geti("sidebarInterfaceId")
				+ " viewportInterfaceId=" + geti("viewportInterfaceId"));
			say("     tabInterfaceId: " + sb.toString().trim());
			log.close();
			System.exit(1);
		}
		say("inventory tab is interface " + side);
		// One camera angle for the whole run, so two weapons' frames can be compared at all.
		pinYaw = Integer.getInteger("shots.yaw", 1536).intValue() & 0x7FF;
		waitFrames(12);

		String[] rows = System.getProperty("shots.anims", "").split(";");
		int shots = 0;
		for (int r = 0; r < rows.length; r++) {
			String row = rows[r].trim();
			if (row.length() == 0) {
				continue;
			}
			String[] f = row.split(":");
			String weapon = f[0].trim();
			String seq = f.length > 1 ? f[1].trim() : "";
			String gfx = f.length > 2 ? f[2].trim() : "";
			say("");
			if (!wieldFromPanel(weapon)) {
				continue;
			}
			waitFrames(25);
			if (seq.length() > 0) {
				shots = playAnim(prefix, weapon, seq, shots);
			}
			if (gfx.length() > 0) {
				shots = playSpot(prefix, weapon, gfx, shots);
			}
		}
		say("");
		say("done - " + shots + " frame(s)");
		log.close();
		System.exit(0);
	}

	/** ::give it and put it on from the side panel, waiting for the HAND to change rather than a tick count. */
	static boolean wieldFromPanel(String weapon) throws Exception {
		int[] was = sideSlots();
		int held = wornPart(RIGHT_HAND);
		command("::give " + weapon);
		int slot = filledSlot(was);
		if (slot < 0) {
			say("FAIL ::give " + weapon + " put nothing in the side panel");
			return false;
		}
		// ALREADY IN HAND. Two rows for one weapon - its own animation and the one it used to
		// borrow - is the ordinary case here, and on the second the hand cannot change, so the
		// test below would call a correctly equipped weapon a failure. The slot ::give just filled
		// holds the obj and wornPart holds what is worn: same number, same weapon, nothing to do.
		// THE APPEARANCE STORES 512 + objId, not the obj id: ClientPlayer.getHeadModel reads a
		// slot as an obj when it is >= 512 and looks it up at value - 512. Comparing the raw
		// numbers never matched, so the second row for a weapon still clicked and still reported
		// that the hand had not changed.
		// TWO ENCODINGS, NEITHER OF THEM THE RAW ID. invSlotObjId holds objId + 1 so that 0 can
		// mean an empty slot, and the appearance holds 512 + objId (ClientPlayer.getHeadModel
		// reads a slot as an obj when it is >= 512 and looks it up at value - 512). Measured:
		// the slot said 11386 while the hand said 11897, for obj 11385.
		int[] now = sideSlots();
		if (held >= 512 && slot < now.length && now[slot] - 1 == held - 512) {
			say("already wielding " + weapon);
			return true;
		}
		int[] at = invSlotAt(slot);
		click(at[0], at[1], false);
		// A wield is a round trip: the op goes up, ~update_all answers with a new appearance.
		for (int waited = 0; waited < 40 && wornPart(RIGHT_HAND) == held; waited++) {
			waitFrames(5);
		}
		if (wornPart(RIGHT_HAND) == held) {
			say("FAIL " + weapon + " would not go on from the side panel (slot " + slot + ")");
			shot("wieldfail_" + weapon);
			return false;
		}
		say("wielded " + weapon);
		return true;
	}

	/**
	 * The player, scaled up, taken from the LIVE viewport rather than the fixed layout's numbers.
	 *
	 * The cape mode hardcodes 512/2, 334/2-22, which is the middle of the fixed 512x334 viewport. In
	 * a resizable window the viewport is the whole window and that lands in the top-left quarter, so
	 * the first run of this mode produced forty crops of empty grass.
	 */
	static void playerZoom(String name, int tall) throws Exception {
		// THE CANVAS, not the layout. vpX/vpY/vpW/vpH are not the scene's box in this mode, and the
		// rectangle they gave landed near the bottom of the frame, was clamped to a sliver, and
		// the first contact sheets were bands of grass. The player is drawn at the middle of what
		// is actually rendered, so that is what to measure.
		BufferedImage src;
		synchronized (LOCK) {
			src = canvas;
		}
		// MEASURED off a full frame rather than reasoned about: at the default pitch the player
		// stands at the middle of the width and just under half the height - 640,380 in a 1280x800
		// window. Half the height put the crop below his feet.
		int cx = src.getWidth() / 2;
		int cy = src.getHeight() * 47 / 100;
		zoomShot(name, cx, cy, 150, tall, 4);
	}

	/** One int off the client's own entity, by name, so nothing here is a guess about its state. */
	static int entInt(String field) throws Exception {
		Object self = Client.class.getField("localPlayer").get(null);
		if (self == null) {
			return -1;
		}
		return ((Number) self.getClass().getField(field).get(self)).intValue();
	}

	/**
	 * Play one animation and photograph every frame of it the client draws.
	 *
	 * A frame is saved per DISTINCT frame number rather than per client frame: a 13-frame animation
	 * at three ticks a frame is forty client frames of which thirteen are new poses, and the point
	 * is the poses.
	 */
	static int playAnim(String prefix, String weapon, String seq, int shots) throws Exception {
		// A DEBUGPROC, not a cheat: [debugproc,anim] is run as ::~anim (NODE_DEBUGPROC_CHAR), and
		// needs developer rank - start the engine with NODE_MIN_STAFF_LEVEL=5. Sent as ::anim it is
		// not a command at all, which is silent, and the run then says the animation never played.
		command("::~anim " + seq);
		int seqId = -1;
		StringBuilder saw = new StringBuilder();
		for (int w = 0; w < 120 && seqId < 0; w++) {
			waitFrames(1);
			seqId = entInt("field1171");
			if (w < 12) {
				saw.append(seqId).append(' ');
			}
		}
		if (seqId < 0) {
			// Say what it DID have. "Never played anything" on its own blames the animation, and
			// the cause has twice been something else entirely - a mangled command, a wrong field.
			say("FAIL " + weapon + " / " + seq + ": nothing played. field1171 over the first "
				+ "frames: " + saw.toString().trim());
			say("     (stand seq " + entInt("field1176") + ", spotanim " + entInt("field1161") + ")");
			return shots;
		}
		say(weapon + " / " + seq + ": the client is playing " + seqLabel(seqId));
		int lastFrame = -1;
		StringBuilder drawn = new StringBuilder();
		int max = Integer.getInteger("shots.animmax", 24).intValue();
		// HOW LONG IT RUNS, in render frames. The .seq cannot be totted up to get this: a frame
		// with no delayN of its own takes the delay stored on the animation frame, which is not in
		// the .seq at all. The client knows, so let it count.
		int ran = 0;
		for (int i = 0; i < 400; i++) {
			int cur = entInt("field1171");
			if (cur < 0) {
				break;
			}
			ran++;
			int fr = entInt("field1172");
			if (fr != lastFrame) {
				lastFrame = fr;
				drawn.append(fr).append(' ');
				if (shots < max * 40) {
					String name = prefix + "_" + weapon + "_" + seqFile(seqId) + "_f" + two(fr);
					shot(name);
					playerZoom(name + "_zoom", 96);
					shots++;
				}
			}
			waitFrames(1);
		}
		say("  frames drawn: " + drawn.toString().trim());
		say("  DURATION " + seqLabel(seqId) + ": ran " + ran + " render frames");
		return shots;
	}

	/** Throw one graphic on the player and photograph it, with the height the client was given. */
	static int playSpot(String prefix, String weapon, String gfx, int shots) throws Exception {
		command("::~spot " + gfx);
		int id = -1;
		for (int w = 0; w < 120 && id < 0; w++) {
			waitFrames(1);
			id = entInt("field1161");
		}
		if (id < 0) {
			say("FAIL " + weapon + " / " + gfx + ": no graphic reached the player");
			return shots;
		}
		say(weapon + " / " + gfx + ": spotanim " + id + " at height " + entInt("field1165"));
		for (int i = 0; i < 12; i++) {
			if (entInt("field1161") < 0) {
				break;
			}
			String name = prefix + "_" + weapon + "_gfx" + id + "_" + two(i);
			shot(name);
			playerZoom(name + "_zoom", 130);
			shots++;
			waitFrames(2);
		}
		return shots;
	}

	static String seqLabel(int id) {
		if (zulSeqs == null) {
			zulSeqs = new java.util.HashMap<Integer, String>();
			String spec = System.getProperty("shots.zulseqs", "");
			String[] parts = spec.split(",");
			for (int i = 0; i < parts.length; i++) {
				int c = parts[i].indexOf(':');
				if (c > 0) {
					zulSeqs.put(Integer.valueOf(parts[i].substring(0, c).trim()), parts[i].substring(c + 1).trim());
				}
			}
		}
		if (id < 0) {
			return "(none-standing)";
		}
		String n = zulSeqs.get(Integer.valueOf(id));
		return n == null ? String.valueOf(id) : (n + "-" + id);
	}

	static String seqFile(int id) {
		return seqLabel(id).replaceAll("[^A-Za-z0-9_-]", "");
	}
}
