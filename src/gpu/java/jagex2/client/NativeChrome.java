package jagex2.client;

import java.awt.GraphicsConfiguration;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;

import javax.swing.JFrame;

import org.lwjgl.system.Platform;
import org.lwjgl.system.jawt.JAWT;
import org.lwjgl.system.jawt.JAWTDrawingSurface;
import org.lwjgl.system.jawt.JAWTDrawingSurfaceInfo;
import org.lwjgl.system.jawt.JAWTFunctions;
import org.lwjgl.system.jawt.JAWTWin32DrawingSurfaceInfo;
import org.lwjgl.system.windows.RECT;
import org.lwjgl.system.windows.User32;
import org.lwjgl.system.windows.WindowProc;

/**
 * NativeFrame on Windows: an ordinary decorated window whose title bar strip is ours.
 *
 * HOW. The window's procedure is wrapped (GWLP_WNDPROC) and two messages are answered here before
 * AWT sees them; everything else goes to AWT untouched.
 *
 * - WM_NCCALCSIZE says how much of the window is the desktop's frame. Windows' own answer is
 *   kept for the left, right and bottom - on Windows 10 and 11 those borders are invisible, and
 *   are where the desktop's own sizing handles are - and the top is moved back up to the top of
 *   the window, so the caption is gone and the client area starts at the window's top edge.
 *   Maximised, Windows hangs the frame off the screen's edges, so then the top keeps a frame's
 *   thickness too, or the bar would be cut off.
 *
 * - WM_NCHITTEST asks what is under the mouse. Windows' answer is kept for the invisible borders
 *   (so sizing is the desktop's), the top few pixels say "top edge" (there is no frame above the
 *   bar to grab any more), and the drawn bar, buttons excepted, says "caption". That one word is
 *   what makes dragging the bar a real window move: Aero Snap, shake, double-click to maximise and
 *   the right-click window menu all come with it.
 *
 * AWT works out its insets from the window's real client area, so the game and the bar are laid
 * out inside exactly what is left, maximised or not.
 *
 * The procedure runs on AWT's toolkit thread, inside Windows' message dispatch. It must not take
 * an AWT lock or wait on the event thread - the event thread may be sending this very message -
 * so it reads only the volatile numbers below, which the event thread keeps current.
 */
public final class NativeChrome implements NativeFrame {

	private static final int GWLP_WNDPROC = -4;
	private static final int WM_NCCALCSIZE = 0x0083;
	private static final int WM_NCHITTEST = 0x0084;
	private static final int WM_NCDESTROY = 0x0082;

	private static final int HTCLIENT = 1;
	private static final int HTCAPTION = 2;
	private static final int HTTOP = 12;
	private static final int HTTOPLEFT = 13;
	private static final int HTTOPRIGHT = 14;

	private static final int SWP_FRAMECHANGED = 0x0020;
	private static final int SWP_NOSIZE = 0x0001;
	private static final int SWP_NOMOVE = 0x0002;
	private static final int SWP_NOZORDER = 0x0004;
	private static final int SWP_NOACTIVATE = 0x0010;
	private static final int SWP_NOOWNERZORDER = 0x0200;

	/** The strip along the top that sizes the window, in unscaled pixels, as Windows' own top border feels. */
	private static final int TOP_GRIP = 5;

	/** Kept for the life of the process: Windows holds the pointer, and a collected callback is a crash. */
	private static final java.util.List<WindowProc> KEEP = new java.util.ArrayList<WindowProc>();

	private final JFrame frame;
	private final NativeFrame.Caption caption;
	private final long hwnd;
	private final long previous;

	/** Toolkit thread only. */
	private final RECT window = RECT.calloc();

	/** Device pixels per Java pixel on the window's screen: 1 on Java 8, the display scale on 9+. */
	private volatile double scale = 1;
	private volatile boolean resizable;

	private NativeChrome(JFrame frame, NativeFrame.Caption caption, long hwnd) {
		this.frame = frame;
		this.caption = caption;
		this.hwnd = hwnd;
		this.resizable = frame.isResizable();
		this.measure();
		WindowProc proc = WindowProc.create(this::message);
		KEEP.add(proc);
		this.previous = User32.SetWindowLongPtr(null, hwnd, GWLP_WNDPROC, proc.address());
		if (this.previous == 0) {
			throw new IllegalStateException("SetWindowLongPtr failed");
		}
		frame.addComponentListener(new ComponentAdapter() {

			public void componentMoved(ComponentEvent event) {
				NativeChrome.this.measure();
			}

			public void componentResized(ComponentEvent event) {
				NativeChrome.this.measure();
			}
		});
		this.frameChanged();
	}

	/** Loads LWJGL's native library and the two system ones, so a failure is known before the window exists. */
	public static boolean preflight() {
		try {
			if (Platform.get() != Platform.WINDOWS) {
				return false;
			}
			User32.GetSystemMetrics(0);
			JAWTFunctions.getLibrary();
			return true;
		} catch (Throwable error) {
			DevLog.log("WINDOW", "native frame preflight failed: " + error);
			return false;
		}
	}

	public static NativeFrame install(JFrame frame, NativeFrame.Caption caption) {
		try {
			long hwnd = hwndOf(frame);
			if (hwnd == 0) {
				DevLog.log("WINDOW", "native frame: no window handle");
				return null;
			}
			return new NativeChrome(frame, caption, hwnd);
		} catch (Throwable error) {
			DevLog.log("WINDOW", "native frame install failed: " + error);
			return null;
		}
	}

	/** The frame's HWND, through JAWT, which works on any heavyweight component with a peer. */
	private static long hwndOf(JFrame frame) {
		JAWT awt = JAWT.calloc();
		try {
			awt.version(JAWTFunctions.JAWT_VERSION_1_4);
			if (!JAWTFunctions.JAWT_GetAWT(awt)) {
				return 0;
			}
			JAWTDrawingSurface surface = JAWTFunctions.JAWT_GetDrawingSurface(frame, awt.GetDrawingSurface());
			if (surface == null) {
				return 0;
			}
			try {
				int lock = JAWTFunctions.JAWT_DrawingSurface_Lock(surface, surface.Lock());
				if ((lock & JAWTFunctions.JAWT_LOCK_ERROR) != 0) {
					return 0;
				}
				try {
					JAWTDrawingSurfaceInfo info = JAWTFunctions.JAWT_DrawingSurface_GetDrawingSurfaceInfo(surface, surface.GetDrawingSurfaceInfo());
					if (info == null) {
						return 0;
					}
					try {
						return JAWTWin32DrawingSurfaceInfo.create(info.platformInfo()).hwnd();
					} finally {
						JAWTFunctions.JAWT_DrawingSurface_FreeDrawingSurfaceInfo(info, surface.FreeDrawingSurfaceInfo());
					}
				} finally {
					JAWTFunctions.JAWT_DrawingSurface_Unlock(surface, surface.Unlock());
				}
			} finally {
				JAWTFunctions.JAWT_FreeDrawingSurface(surface, awt.FreeDrawingSurface());
			}
		} finally {
			awt.free();
		}
	}

	public void frameChanged() {
		this.resizable = this.frame.isResizable();
		this.measure();
		// Asks Windows for WM_NCCALCSIZE again, so a new style or a first install takes effect now.
		User32.SetWindowPos(null, this.hwnd, 0, 0, 0, 0, 0,
			SWP_FRAMECHANGED | SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE | SWP_NOOWNERZORDER);
	}

	/** On the event thread: the numbers the window procedure needs, which it must not ask AWT for itself. */
	private void measure() {
		try {
			GraphicsConfiguration gc = this.frame.getGraphicsConfiguration();
			double s = gc == null ? 1 : gc.getDefaultTransform().getScaleX();
			this.scale = s > 0 ? s : 1;
		} catch (Throwable ignored) {
			this.scale = 1;
		}
	}

	// ------------------------------------------------------------------ the window procedure

	private long message(long hwnd, int msg, long wParam, long lParam) {
		try {
			if (msg == WM_NCCALCSIZE && wParam != 0) {
				return this.calcSize(hwnd, msg, wParam, lParam);
			}
			if (msg == WM_NCHITTEST) {
				return this.hitTest(hwnd, msg, wParam, lParam);
			}
			if (msg == WM_NCDESTROY) {
				User32.SetWindowLongPtr(null, hwnd, GWLP_WNDPROC, this.previous);
			}
		} catch (Throwable error) {
			// Whatever went wrong, the window must still get its message.
		}
		return User32.nCallWindowProc(this.previous, hwnd, msg, wParam, lParam);
	}

	/** The first RECT of NCCALCSIZE_PARAMS is the window going in and the client area coming out. */
	private long calcSize(long hwnd, int msg, long wParam, long lParam) {
		RECT r = RECT.create(lParam);
		int top = r.top();
		int left = r.left();
		long result = User32.nCallWindowProc(this.previous, hwnd, msg, wParam, lParam);
		if (result != 0) {
			return result;
		}
		// Windows has taken its frame off all four sides and the caption off the top. Give the top
		// back: none of it when the window is normal, a frame's thickness when it is maximised
		// (Windows puts that much of a maximised window past the screen's edge, on every side).
		int frameThickness = Math.max(0, r.left() - left);
		r.top(top + (User32.IsZoomed(hwnd) ? frameThickness : 0));
		return 0;
	}

	private long hitTest(long hwnd, int msg, long wParam, long lParam) {
		long result = User32.nCallWindowProc(this.previous, hwnd, msg, wParam, lParam);
		if (result != HTCLIENT) {
			return result; // the desktop's own borders, which size the window
		}
		int sx = (short) (lParam & 0xFFFF);
		int sy = (short) ((lParam >> 16) & 0xFFFF);
		if (!User32.GetWindowRect(null, hwnd, this.window)) {
			return result;
		}
		int dx = sx - this.window.left();
		int dy = sy - this.window.top();
		double s = this.scale;
		boolean zoomed = User32.IsZoomed(hwnd);
		if (this.resizable && !zoomed) {
			int grip = (int) Math.round(TOP_GRIP * s);
			if (dy < grip) {
				int corner = (int) Math.round(16 * s);
				int width = this.window.right() - this.window.left();
				return dx < corner ? HTTOPLEFT : dx >= width - corner ? HTTOPRIGHT : HTTOP;
			}
		}
		if (this.caption.isCaption((int) Math.floor(dx / s), (int) Math.floor(dy / s))) {
			return HTCAPTION;
		}
		return result;
	}
}
