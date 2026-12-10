package deathplateau.android;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import java.io.File;
import java.io.FileOutputStream;
import java.math.BigInteger;
import java.time.Duration;
import java.util.function.BooleanSupplier;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.GraphicsMode;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;

import jagex2.client.Client;

/**
 * THE APP, PLAYED. The real GameActivity on a pretend 2400x1080 phone, with the unchanged client
 * inside it, logged in to a local engine - the same arrangement as tools/clienttests, and the same
 * engine. Nothing in the game is stubbed: every press below goes through GameView's touch and
 * keyboard handling, which is the code a player's fingers reach.
 *
 * Checks, each printed ok/FAIL:
 *   - the title screen draws, and a typed name and password reach the login box
 *   - a tap on the ENTER button logs in
 *   - holding a finger still opens the right-click menu, and a tap elsewhere closes it
 *   - one finger swiped across the game world turns the camera (Old School mobile's control),
 *     and the same swipe over the inventory does not
 *   - two fingers dragged sideways turn the camera; spread apart they zoom in
 *   - typed chat reaches the chat line and backspace takes it away again
 *   - the resizable layout takes the phone's shape (1118x503 here), and fixed comes back to 765x503
 *
 * Screenshots of what the phone shows go to build/reports/phone. Skipped without an engine; see
 * android/build.gradle for how to point it at one.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PhoneRunTest {

	private static final int PHONE_W = 2400;
	private static final int PHONE_H = 1080;

	private Game game;
	private GameView view;
	private File out;
	private int failures;

	@Test
	public void playsOnAPhone() throws Exception {
		String rsan = System.getProperty("dp.rsan");
		assumeTrue("no engine given (-PdpEnginePort); skipped", rsan != null);
		Client.LOGIN_RSAN = new BigInteger(rsan);
		this.out = new File(System.getProperty("dp.out"));
		this.out.mkdirs();

		GameActivity activity = Robolectric.buildActivity(GameActivity.class).setup().get();
		this.game = Game.get(activity);
		this.view = (GameView) find(activity.getWindow().getDecorView(), GameView.class);
		// No real surface in a test: say what size it would be, which places the game on it.
		this.game.screen.surface(null, PHONE_W, PHONE_H);

		this.waitFor("the client", 30000, () -> this.game.client() != null);
		Client c = this.game.client();
		this.waitFor("the title screen", 180000, () -> c.titleScreenState == 0 && c.imageTitle4 != null && c.fps > 0);
		this.pause(1500);
		this.shot("title");
		this.check("the game is the fixed 765x503 on a phone that is wider", this.game.screen.width() == 765 && c.getWidth() == 765);

		String user = "and" + (System.currentTimeMillis() / 1000 % 1000000);
		this.typeText(user);
		this.view.type('\n');
		this.typeText("phone123");
		this.pause(800);
		this.check("typed name and password reached the login box (" + c.username + ")",
			user.equals(c.username) && "phone123".equals(c.password));
		this.shot("login");

		int[][] buttons = { { 765 / 2, 503 / 2 + 95 }, { 765 / 2 - 80, 503 / 2 + 70 } };
		long giveUp = System.currentTimeMillis() + 120000;
		for (int i = 0; !(c.ingame && c.sceneState == 2); i++) {
			assertTrue("never got in: " + c.loginMessage0 + " " + c.loginMessage1, System.currentTimeMillis() < giveUp);
			this.tap(buttons[i % 2][0], buttons[i % 2][1]);
			try {
				this.waitFor("the game", 15000, () -> c.ingame && c.sceneState == 2);
			} catch (AssertionError e) {
				System.out.println("   not in yet: " + c.loginMessage0 + " " + c.loginMessage1);
			}
		}
		this.check("a tap on ENTER logged in", c.ingame);
		this.pause(4000);
		this.shot("ingame_fixed");

		// A new account starts in the character designer, which holds the camera still: Accept it.
		if (c.viewportInterfaceId != -1) {
			// The tutorial's "To talk, start each line... Click to continue" box takes the first
			// left click anywhere, as it does on a desktop (Client: modalMessage), so it goes first.
			if (c.modalMessage != null) {
				this.tap(260, 420);
				this.waitFor("the message box to go", 3000, () -> c.modalMessage == null);
				this.check("a tap dismissed \"Click to continue\"", c.modalMessage == null);
			}
			// Then one tap on Accept, not one of several.
			this.tap(260, 286);
			this.waitFor("the designer to close", 8000, () -> c.viewportInterfaceId == -1);
			this.check("a tap on Accept closed the character designer", c.viewportInterfaceId == -1);
			this.pause(1500);
			this.shot("designed");
		}

		// A finger held still on the scene: the menu of options.
		this.hold(256, 170);
		this.waitFor("the menu", 3000, () -> c.menuVisible);
		this.check("holding a finger still opened the menu", c.menuVisible);
		this.pause(500);
		this.shot("hold_menu");
		this.tap(60, 300);
		this.waitFor("the menu to close", 3000, () -> !c.menuVisible);
		this.check("a tap elsewhere closed it", !c.menuVisible);

		// One finger swiped across the world turns the camera, as on Old School mobile.
		int yaw = c.orbitCameraYaw;
		this.swipe(150, 170, 350, 170, 8);
		this.pause(1000);
		this.check("one finger swiped across the world turned the camera (" + yaw + " -> " + c.orbitCameraYaw + ")", c.orbitCameraYaw != yaw);
		this.check("and opened no menu", !c.menuVisible);
		// The same swipe over the inventory is the left button dragged, as it always was.
		yaw = c.orbitCameraYaw;
		this.swipe(590, 300, 700, 300, 8);
		this.pause(1000);
		this.check("the same swipe over the inventory left the camera alone (" + yaw + " -> " + c.orbitCameraYaw + ")", c.orbitCameraYaw == yaw);

		// Two fingers: sideways turns the camera, apart zooms in.
		yaw = c.orbitCameraYaw;
		this.twoFingers(200, 170, 300, 170, 330, 170, 430, 170, 8);
		this.pause(1000);
		this.check("two fingers dragged sideways turned the camera (" + yaw + " -> " + c.orbitCameraYaw + ")", c.orbitCameraYaw != yaw);
		int zoom = c.cameraZoomOffset;
		int notches = this.view.wheelNotches;
		this.twoFingers(230, 170, 280, 170, 170, 170, 340, 170, 8);
		this.pause(1000);
		System.out.println("     pinch: " + (this.view.wheelNotches - notches) + " wheel notches sent");
		this.check("spreading two fingers zoomed in (" + zoom + " -> " + c.cameraZoomOffset + ")", c.cameraZoomOffset > zoom);
		this.shot("camera");

		// The keyboard: what is typed goes to the chat line, backspace takes it off.
		this.typeText("hi phone");
		this.pause(600);
		this.check("typed chat reached the chat line (" + c.chatTyped + ")", "hi phone".equals(c.chatTyped));
		this.shot("chat_typed");
		for (int i = 0; i < 8; i++) {
			this.view.type('\b');
		}
		this.pause(600);
		this.check("backspace took it away", c.chatTyped.isEmpty());

		// Resizable: the phone's own shape.
		c.setDisplayMode(1);
		this.waitFor("the resizable layout", 10000, () -> c.isResizable() && this.game.screen.width() > 765);
		this.pause(3000);
		int want = Math.round(503f * PHONE_W / PHONE_H);
		this.check("resizable fills the phone (" + this.game.screen.width() + "x" + this.game.screen.height() + ", want " + want + "x503)",
			this.game.screen.width() == want && c.getWidth() == want);
		this.shot("ingame_resizable");
		this.hold(want / 2, 200);
		this.waitFor("the menu", 3000, () -> c.menuVisible);
		this.check("holding still opens the menu in resizable too", c.menuVisible);
		this.shot("resizable_menu");
		this.tap(want / 2 - 200, 120);
		this.waitFor("the menu to close", 3000, () -> !c.menuVisible);
		yaw = c.orbitCameraYaw;
		this.swipe(want / 2 - 150, 200, want / 2 + 50, 200, 8);
		this.pause(1000);
		this.check("a swipe on the world turns the camera in resizable too (" + yaw + " -> " + c.orbitCameraYaw + ")", c.orbitCameraYaw != yaw);

		c.setDisplayMode(0);
		this.waitFor("the fixed layout", 10000, () -> !c.isResizable() && this.game.screen.width() == 765);
		this.check("fixed comes back at 765x503", this.game.screen.width() == 765 && c.getWidth() == 765);

		System.out.println(this.failures == 0 ? "ALL PASS" : this.failures + " FAILED");
		assertEquals("checks failed; see the lines above", 0, this.failures);
	}

	// ------------------------------------------------------------------ fingers

	private float px(int x) {
		return this.game.screen.scale() * x + offset(true);
	}

	private float py(int y) {
		return this.game.screen.scale() * y + offset(false);
	}

	private float offset(boolean x) {
		Screen s = this.game.screen;
		// Inverse of toLogical: where logical 0 lands.
		float scale = s.scale();
		return x ? (PHONE_W - s.width() * scale) / 2f : (PHONE_H - s.height() * scale) / 2f;
	}

	private void tap(int x, int y) {
		long t = SystemClock.uptimeMillis();
		this.touch(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, this.px(x), this.py(y), 0));
		// A quick tap: the finger is up again in less time than the game takes to draw twice here.
		this.touch(MotionEvent.obtain(t, t + 80, MotionEvent.ACTION_UP, this.px(x), this.py(y), 0));
		this.pause(300);
	}

	private void hold(int x, int y) {
		long t = SystemClock.uptimeMillis();
		this.touch(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, this.px(x), this.py(y), 0));
		shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
		this.pause(300);
		this.touch(MotionEvent.obtain(t, t + 800, MotionEvent.ACTION_UP, this.px(x), this.py(y), 0));
		this.pause(300);
	}

	/** One finger from (ax,ay) to (bx,by), in steps. Logical coordinates. */
	private void swipe(int ax, int ay, int bx, int by, int steps) {
		long t = SystemClock.uptimeMillis();
		this.touch(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, this.px(ax), this.py(ay), 0));
		for (int i = 1; i <= steps; i++) {
			this.pause(40);
			this.touch(MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE,
				this.px(ax + (bx - ax) * i / steps), this.py(ay + (by - ay) * i / steps), 0));
		}
		this.touch(MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, this.px(bx), this.py(by), 0));
	}

	/** Two fingers from (ax,ay),(bx,by) to (cx,cy),(dx,dy), in steps. Logical coordinates. */
	private void twoFingers(int ax, int ay, int bx, int by, int cx, int cy, int dx, int dy, int steps) {
		long t = SystemClock.uptimeMillis();
		this.touch(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, this.px(ax), this.py(ay), 0));
		this.touch(two(t, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), ax, ay, bx, by));
		for (int i = 1; i <= steps; i++) {
			this.pause(40);
			this.touch(two(t, MotionEvent.ACTION_MOVE, ax + (cx - ax) * i / steps, ay + (cy - ay) * i / steps,
				bx + (dx - bx) * i / steps, by + (dy - by) * i / steps));
		}
		this.touch(two(t, MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), cx, cy, dx, dy));
		this.touch(MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, this.px(cx), this.py(cy), 0));
	}

	private MotionEvent two(long down, int action, int ax, int ay, int bx, int by) {
		MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[2];
		MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[2];
		for (int i = 0; i < 2; i++) {
			props[i] = new MotionEvent.PointerProperties();
			props[i].id = i;
			props[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
			coords[i] = new MotionEvent.PointerCoords();
			coords[i].x = this.px(i == 0 ? ax : bx);
			coords[i].y = this.py(i == 0 ? ay : by);
			coords[i].pressure = 1f;
			coords[i].size = 1f;
		}
		return MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0);
	}

	private void touch(MotionEvent e) {
		this.view.onTouchEvent(e);
		e.recycle();
		shadowOf(Looper.getMainLooper()).idle();
	}

	private void typeText(String s) {
		for (int i = 0; i < s.length(); i++) {
			this.view.type(s.charAt(i));
			this.pause(30);
		}
	}

	// ------------------------------------------------------------------ plumbing

	private void check(String what, boolean ok) {
		System.out.println((ok ? "ok   " : "FAIL ") + what);
		if (!ok) {
			this.failures++;
		}
	}

	private void pause(long ms) {
		long until = System.currentTimeMillis() + ms;
		while (System.currentTimeMillis() < until) {
			// Robolectric's clock only moves when told to: keep it with the real one, so what the
			// app posts for later (a held finger, a tap waiting on a frame) happens when it would.
			shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20));
			try {
				Thread.sleep(20);
			} catch (InterruptedException e) {
				return;
			}
		}
	}

	private void waitFor(String what, long ms, BooleanSupplier done) {
		long until = System.currentTimeMillis() + ms;
		while (!done.getAsBoolean()) {
			if (System.currentTimeMillis() > until) {
				throw new AssertionError("timed out waiting for " + what);
			}
			this.pause(50);
		}
	}

	/** What the phone shows: the game's frame scaled onto the screen, bars and all (half size). */
	private void shot(String name) throws Exception {
		Screen s = this.game.screen;
		int w;
		int h;
		int[] px;
		synchronized (s.lock()) {
			w = s.width();
			h = s.height();
			px = s.pixels().clone();
		}
		for (int i = 0; i < px.length; i++) {
			px[i] |= 0xFF000000;
		}
		Bitmap frame = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
		save(frame, new File(this.out, name + "_frame.png"));
		Bitmap phone = Bitmap.createBitmap(PHONE_W / 2, PHONE_H / 2, Bitmap.Config.ARGB_8888);
		Canvas g = new Canvas(phone);
		g.drawColor(0xFF000000);
		float sc = s.scale() / 2f;
		int ox = Math.round(this.offset(true) / 2f);
		int oy = Math.round(this.offset(false) / 2f);
		g.drawBitmap(frame, new Rect(0, 0, w, h), new Rect(ox, oy, ox + Math.round(w * sc), oy + Math.round(h * sc)), new Paint(Paint.FILTER_BITMAP_FLAG));
		save(phone, new File(this.out, name + "_phone.png"));
		System.out.println("     shot " + name);
	}

	private static void save(Bitmap b, File f) throws Exception {
		try (FileOutputStream o = new FileOutputStream(f)) {
			b.compress(Bitmap.CompressFormat.PNG, 100, o);
		}
	}

	private static android.view.View find(android.view.View v, Class<?> type) {
		if (type.isInstance(v)) {
			return v;
		}
		if (v instanceof android.view.ViewGroup) {
			android.view.ViewGroup g = (android.view.ViewGroup) v;
			for (int i = 0; i < g.getChildCount(); i++) {
				android.view.View f = find(g.getChildAt(i), type);
				if (f != null) {
					return f;
				}
			}
		}
		return null;
	}
}
