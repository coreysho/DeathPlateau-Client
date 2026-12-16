package jagex2.client;

import javax.swing.JFrame;

/**
 * A window the desktop runs as a real window, with our own title bar drawn in place of its one.
 *
 * WHY THIS EXISTS. The client's window draws its own dark title bar (lostcity.TitleBar). The old
 * way to do that was an undecorated window - which, to Windows, is a window with no title bar,
 * no sizing border and no minimise or maximise box. Everything Windows hangs on those was gone:
 * dragging to the top of the screen to maximise, to a side to fill half of it, Win+Arrow,
 * clicking the taskbar button to minimise, the right-click menu on the bar, double-click to
 * maximise on the desktop's terms, and the move and size the desktop itself animates. The drawn
 * bar faked the move and the double-click and nothing else.
 *
 * So on Windows the window stays an ordinary decorated window - minimise box, maximise box,
 * sizing border, all of it - and only the strip the desktop would paint its bar into is handed
 * to us (WM_NCCALCSIZE). Windows still asks the window what is under the mouse (WM_NCHITTEST),
 * and over our bar the answer is "the caption", so the desktop moves and snaps the window
 * exactly as it would its own. See jagex2.client.NativeChrome, which lives beside the GPU
 * plugin because it is the other user of LWJGL, and the plain-javac test runners must never
 * need it.
 *
 * Anywhere else - not Windows, LWJGL's library would not load, the window handle could not be
 * had - there is no NativeFrame and the window is the undecorated one it always was.
 */
public interface NativeFrame {

	/** What Windows is told is under the mouse, in the frame's own coordinates. */
	interface Caption {

		/** Whether (x, y) is on the bar but not on one of its buttons: where a drag moves the window. */
		boolean isCaption(int x, int y);
	}

	/** Call after anything that changes the window's styles, such as setResizable. */
	void frameChanged();

	/**
	 * Installs the native frame on a window that is displayable (has been packed) but not yet
	 * shown, or returns null if it cannot be done here. Never throws.
	 */
	static NativeFrame install(JFrame frame, Caption caption) {
		if (!isWindows() || "false".equals(System.getProperty("lostcity.nativeframe"))) {
			return null;
		}
		try {
			Class<?> type = Class.forName("jagex2.client.NativeChrome");
			return (NativeFrame) type.getMethod("install", JFrame.class, Caption.class).invoke(null, frame, caption);
		} catch (Throwable error) {
			DevLog.log("WINDOW", "native frame unavailable: " + error);
			return null;
		}
	}

	/**
	 * Whether install can be expected to work: Windows, and LWJGL's native library loads. Asked
	 * BEFORE the window is built, because a window is decorated or undecorated for life once it
	 * is displayable, and a decorated window whose bar could not be taken over would show two.
	 */
	static boolean available() {
		if (!isWindows() || "false".equals(System.getProperty("lostcity.nativeframe"))) {
			return false;
		}
		try {
			Class<?> type = Class.forName("jagex2.client.NativeChrome");
			return Boolean.TRUE.equals(type.getMethod("preflight").invoke(null));
		} catch (Throwable error) {
			DevLog.log("WINDOW", "native frame unavailable: " + error);
			return false;
		}
	}

	static boolean isWindows() {
		return System.getProperty("os.name", "").startsWith("Windows");
	}
}
