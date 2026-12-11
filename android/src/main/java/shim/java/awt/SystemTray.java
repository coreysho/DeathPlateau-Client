package shim.java.awt;

/** java.awt.SystemTray. A phone has none: isSupported is false, which the client already handles. */
public class SystemTray {

	public static boolean isSupported() {
		return false;
	}

	public static SystemTray getSystemTray() {
		throw new UnsupportedOperationException("no system tray on Android");
	}

	public void add(TrayIcon icon) throws AWTException {
		throw new AWTException("no system tray on Android");
	}

	public void remove(TrayIcon icon) {
	}

	public Dimension getTrayIconSize() {
		return new Dimension(16, 16);
	}
}
