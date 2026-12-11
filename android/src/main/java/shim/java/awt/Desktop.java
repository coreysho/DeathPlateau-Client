package shim.java.awt;

import java.io.File;
import java.io.IOException;
import java.net.URI;

import shim.impl.Platform;

/**
 * java.awt.Desktop: opening a web page (::vote and the like) is the phone's browser. Opening a
 * folder (the screenshot plugin's "open folder") has no meaning on a phone and says so.
 */
public class Desktop {

	public enum Action {
		OPEN, EDIT, PRINT, MAIL, BROWSE
	}

	private static final Desktop INSTANCE = new Desktop();

	public static boolean isDesktopSupported() {
		return true;
	}

	public static Desktop getDesktop() {
		return INSTANCE;
	}

	public boolean isSupported(Action action) {
		return action == Action.BROWSE;
	}

	public void browse(URI uri) throws IOException {
		if (!Platform.browse(uri)) {
			throw new IOException("no browser to open " + uri);
		}
	}

	public void open(File file) throws IOException {
		throw new IOException("opening files is not supported on Android");
	}
}
