// Does the client's window behave like a Windows program's?
//
// On Windows the window is a real decorated one whose caption strip our title bar has taken over
// (NativeFrame / NativeChrome). Everything the desktop gives a normal window hangs on two things -
// the window's styles, and the answer to WM_NCHITTEST - so those are what is asked here, of the
// real window, through the same Win32 calls the desktop makes: the styles that let Windows snap,
// maximise and minimise it, which part of the window it is told is the caption, and where a
// maximised window ends up. Then the things our own code does with that window: the sidebar's
// chevron while maximised and while not, and a title-bar button pressed and let go a pixel apart.
//
// Windows only, against the built jar (it needs LWJGL). Driven by run_nativeframetest.py.
package jagex2.client;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.lang.reflect.Field;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import lostcity.TitleBar;

import org.lwjgl.system.windows.MONITORINFOEX;
import org.lwjgl.system.windows.RECT;
import org.lwjgl.system.windows.User32;

public class NativeFrameTest {

	static final int GWL_STYLE = -16;
	static final int WS_CAPTION = 0x00C00000;
	static final int WS_THICKFRAME = 0x00040000;
	static final int WS_MINIMIZEBOX = 0x00020000;
	static final int WS_MAXIMIZEBOX = 0x00010000;
	static final int WS_SYSMENU = 0x00080000;
	static final int WS_POPUP = 0x80000000;

	static int fails;
	static ViewBox frame;
	static long hwnd;
	static double scale = 1;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	public static void main(String[] args) throws Exception {
		GameShell shell = new GameShell();
		shell.setPreferredSize(new Dimension(Layout.FIXED_W, Layout.FIXED_H));
		frame = new ViewBox(Layout.FIXED_H, shell, Layout.FIXED_W);
		frame.validate();
		scale = frame.getGraphicsConfiguration().getDefaultTransform().getScaleX();

		Object nativeFrame = get(frame, "nativeFrame");
		check(nativeFrame != null, "the window is a real one with our bar in its caption's place");
		if (nativeFrame == null) {
			System.out.println("\n1 FAILED");
			System.exit(1);
		}
		hwnd = (Long) get(nativeFrame, "hwnd");
		TitleBar bar = (TitleBar) get(frame, "titleBar");
		check(!frame.isUndecorated(), "decorated, as far as Windows is concerned");
		check(frame.getInsets().top == 0, "and the desktop's caption is gone: the top inset is " + frame.getInsets().top);
		Point barAt = bar.getLocationOnScreen();
		Point frameAt = frame.getLocationOnScreen();
		check(barAt.y == frameAt.y, "our bar is the window's top edge");
		// AS TALL AS THE DESKTOP'S OWN, in screen pixels. On Java 8 at 150% the bar was drawn at
		// 100%, about two thirds the height of every other title bar, with its buttons a speck.
		int caption = User32.GetSystemMetrics(4);   // SM_CYCAPTION, at this screen's scaling
		int drawn = (int) Math.round(bar.getHeight() * scale);
		check(bar.getHeight() == TitleBar.px(TitleBar.BAR_H) && drawn >= caption,
			"the bar is scaled to the screen: " + drawn + "px on screen against the desktop's " + caption + "px caption");

		// ---- fixed: a caption, minimise and the window menu, but nothing to size or maximise by
		int style = style();
		check(has(style, WS_CAPTION) && has(style, WS_SYSMENU) && has(style, WS_MINIMIZEBOX),
			"fixed: caption, window menu and minimise box (taskbar click minimises; Alt+Space)");
		check(!has(style, WS_THICKFRAME) && !has(style, WS_MAXIMIZEBOX),
			"fixed: no sizing border or maximise box, so Windows will not snap or stretch it");
		check(!has(style, WS_POPUP), "not a popup any more (it was: that is what cost the snapping)");
		hits(bar, false);

		// ---- resizable
		frame.setMode(true, 1000, 650, false);
		settle();
		style = style();
		check(has(style, WS_THICKFRAME) && has(style, WS_MAXIMIZEBOX),
			"resizable: sizing border and maximise box, which Aero Snap and Win+Arrow need");
		check(frame.getInsets().top == 0, "resizable: still no caption of the desktop's");
		hits(bar, true);

		// The chevron, not maximised: the window grows by the sidebar and the game keeps the
		// size it has NOW, not the size the window opened at.
		JPanel side = new JPanel();
		side.setPreferredSize(new Dimension(240, 100));
		SwingUtilities.invokeAndWait(() -> frame.setSidebar(side));
		settle();
		SwingUtilities.invokeAndWait(() -> {
			frame.setSize(frame.getWidth() + 120, frame.getHeight() + 40);
			frame.validate();
		});
		settle();
		Dimension game = shell.getSize();
		SwingUtilities.invokeAndWait(() -> frame.setSidebarVisible(false));
		settle();
		check(shell.getSize().equals(game), "chevron closes the sidebar: the game keeps its dragged size "
			+ game.width + "x" + game.height + " (now " + shell.getWidth() + "x" + shell.getHeight() + ")");
		SwingUtilities.invokeAndWait(() -> frame.setSidebarVisible(true));
		settle();
		check(shell.getSize().equals(game), "and opens it again, the game still " + shell.getWidth() + "x" + shell.getHeight());

		// ---- maximised: Windows decides where, and the bar lands on the work area's top edge
		SwingUtilities.invokeAndWait(() -> frame.setExtendedState(Frame.MAXIMIZED_BOTH));
		settle();
		check(User32.IsZoomed(hwnd), "maximised, as Windows sees it");
		MONITORINFOEX info = MONITORINFOEX.calloc();
		info.cbSize(MONITORINFOEX.SIZEOF);
		User32.GetMonitorInfo(User32.MonitorFromWindow(hwnd, 2), info);
		RECT work = info.rcWork();
		Point barNow = bar.getLocationOnScreen();
		int barTop = (int) Math.round(barNow.y * scale);
		int barLeft = (int) Math.round(barNow.x * scale);
		check(barTop == work.top() && barLeft == work.left(),
			"the bar sits on the work area's top-left corner (" + barLeft + "," + barTop + " vs " + work.left() + "," + work.top() + ")");
		int bottom = (int) Math.round((frame.getLocationOnScreen().y + frame.getHeight() - frame.getInsets().bottom) * scale);
		check(Math.abs(bottom - work.bottom()) <= 1, "and the window stops at the taskbar (" + bottom + " vs " + work.bottom() + ")");
		info.free();

		// The chevron, maximised: the window stays put and the game gives way.
		Rectangle before = frame.getBounds();
		int gameW = shell.getWidth();
		SwingUtilities.invokeAndWait(() -> frame.setSidebarVisible(false));
		settle();
		check(User32.IsZoomed(hwnd) && frame.getBounds().equals(before),
			"chevron while maximised: the window stays maximised where it was");
		check(shell.getWidth() > gameW, "and the game takes the sidebar's room (" + gameW + " -> " + shell.getWidth() + ")");
		SwingUtilities.invokeAndWait(() -> frame.setSidebarVisible(true));
		settle();
		check(User32.IsZoomed(hwnd) && shell.getWidth() == gameW, "opened again: still maximised, game back to " + gameW);

		SwingUtilities.invokeAndWait(() -> frame.setExtendedState(Frame.NORMAL));
		settle();
		check(!User32.IsZoomed(hwnd), "restored");

		// ---- a title-bar button pressed and let go a pixel apart still acts
		Component minimise = button(bar, 2);
		SwingUtilities.invokeAndWait(() -> {
			long t = System.currentTimeMillis();
			minimise.dispatchEvent(new MouseEvent(minimise, MouseEvent.MOUSE_PRESSED, t, MouseEvent.BUTTON1_DOWN_MASK, 20, 12, 1, false, MouseEvent.BUTTON1));
			minimise.dispatchEvent(new MouseEvent(minimise, MouseEvent.MOUSE_DRAGGED, t + 40, MouseEvent.BUTTON1_DOWN_MASK, 22, 13, 1, false, MouseEvent.BUTTON1));
			minimise.dispatchEvent(new MouseEvent(minimise, MouseEvent.MOUSE_RELEASED, t + 80, 0, 22, 13, 1, false, MouseEvent.BUTTON1));
		});
		settle();
		check(User32.IsIconic(hwnd), "minimise pressed and released a pixel apart: minimised");
		SwingUtilities.invokeAndWait(() -> frame.setExtendedState(Frame.NORMAL));
		settle();
		SwingUtilities.invokeAndWait(() -> {
			long t = System.currentTimeMillis();
			minimise.dispatchEvent(new MouseEvent(minimise, MouseEvent.MOUSE_PRESSED, t, MouseEvent.BUTTON1_DOWN_MASK, 20, 12, 1, false, MouseEvent.BUTTON1));
			minimise.dispatchEvent(new MouseEvent(minimise, MouseEvent.MOUSE_RELEASED, t + 80, 0, -30, 12, 1, false, MouseEvent.BUTTON1));
		});
		settle();
		check(!User32.IsIconic(hwnd), "pressed, then let go somewhere else: nothing, as a desktop button does");

		// ---- fixed again
		frame.setMode(false, 0, 0, false);
		settle();
		style = style();
		check(!has(style, WS_THICKFRAME) && !has(style, WS_MAXIMIZEBOX) && frame.getInsets().top == 0,
			"back to fixed: no sizing border, and still no caption of the desktop's");

		frame.dispose();
		System.out.println();
		System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
		System.exit(fails == 0 ? 0 : 1);
	}

	/** What Windows is told is under points of the bar, its buttons, the game and the top edge. */
	static void hits(TitleBar bar, boolean resizable) throws Exception {
		Point at = bar.getLocationOnScreen();
		String mode = resizable ? "resizable: " : "fixed: ";
		check(hit(at.x + 40, at.y + bar.getHeight() / 2) == 2, mode + "the bar's title is the caption (HTCAPTION): Windows moves the window");
		check(hit(at.x + bar.getWidth() / 3, at.y + bar.getHeight() / 2) == 2, mode + "so is the empty middle of the bar");
		Container row = (Container) get(bar, "buttons");
		for (Component b : row.getComponents()) {
			if (!b.isVisible()) {
				continue;
			}
			Point p = b.getLocationOnScreen();
			check(hit(p.x + b.getWidth() / 2, p.y + b.getHeight() / 2) == 1, mode + "a button is ours (HTCLIENT), at x " + (p.x - at.x));
		}
		Point game = frame.shell.getLocationOnScreen();
		check(hit(game.x + 100, game.y + 100) == 1, mode + "the game is ours");
		int top = hit(at.x + bar.getWidth() / 3, at.y + 1);
		check(resizable ? top == 12 : top == 2, mode + "the top pixel " + (resizable ? "sizes the window (HTTOP)" : "is caption, nothing to size") + ": " + top);
	}

	static int hit(int x, int y) {
		int sx = (int) Math.round(x * scale);
		int sy = (int) Math.round(y * scale);
		long l = ((long) (sy & 0xFFFF) << 16) | (sx & 0xFFFF);
		return User32.nSendMessage(0L, hwnd, 0x0084, 0L, l);
	}

	static int style() {
		return (int) User32.GetWindowLongPtr(null, hwnd, GWL_STYLE);
	}

	static boolean has(int style, int bit) {
		return (style & bit) == bit;
	}

	/** The title bar's buttons in order: screenshot, sidebar, minimise, maximise, close. */
	static Component button(TitleBar bar, int index) throws Exception {
		return ((Container) get(bar, "buttons")).getComponent(index);
	}

	static void settle() throws Exception {
		for (int i = 0; i < 3; i++) {
			SwingUtilities.invokeAndWait(() -> { });
			Thread.sleep(250);
		}
	}

	static Object get(Object on, String name) throws Exception {
		for (Class<?> c = on.getClass(); c != null; c = c.getSuperclass()) {
			try {
				Field f = c.getDeclaredField(name);
				f.setAccessible(true);
				return f.get(on);
			} catch (NoSuchFieldException next) {
				// keep looking up
			}
		}
		throw new NoSuchFieldException(name);
	}
}
