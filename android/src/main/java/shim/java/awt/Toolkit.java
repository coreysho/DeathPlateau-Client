package shim.java.awt;

import shim.impl.DecodedImage;
import shim.java.awt.datatransfer.Clipboard;

/** java.awt.Toolkit: image decoding (title screen JPEG) and the clipboard. */
public class Toolkit {

	private static final Toolkit INSTANCE = new Toolkit();
	private final Clipboard clipboard = new Clipboard("system");

	public static Toolkit getDefaultToolkit() {
		return INSTANCE;
	}

	public Image createImage(byte[] data) {
		return new DecodedImage(data, 0, data == null ? 0 : data.length);
	}

	public Image createImage(byte[] data, int offset, int length) {
		return new DecodedImage(data, offset, length);
	}

	public Clipboard getSystemClipboard() {
		return this.clipboard;
	}

	public Dimension getScreenSize() {
		return new Dimension(765, 503);
	}

	public void beep() {
	}

	public void sync() {
	}
}
