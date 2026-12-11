package shim.javax.swing;

import shim.impl.Platform;
import shim.java.awt.Component;
import shim.java.awt.Point;
import shim.java.awt.Window;

/**
 * javax.swing.SwingUtilities: invokeLater runs on Android's main thread. There are no windows, so
 * a component has no window ancestor, which the client takes as "nothing to frame".
 */
public class SwingUtilities {

	public static void invokeLater(Runnable r) {
		Platform.post(r);
	}

	public static boolean isEventDispatchThread() {
		return Platform.onMainThread();
	}

	public static Window getWindowAncestor(Component c) {
		return null;
	}

	public static Point convertPoint(Component source, int x, int y, Component destination) {
		return new Point(x, y);
	}
}
