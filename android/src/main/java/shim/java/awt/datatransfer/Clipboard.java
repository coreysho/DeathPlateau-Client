package shim.java.awt.datatransfer;

import java.io.IOException;

import shim.impl.Platform;

/** java.awt.datatransfer.Clipboard: the phone's clipboard, as text. */
public class Clipboard {

	private final String name;

	public Clipboard(String name) {
		this.name = name;
	}

	public String getName() {
		return this.name;
	}

	public void setContents(Transferable contents, ClipboardOwner owner) {
		try {
			Object text = contents == null ? null : contents.getTransferData(DataFlavor.stringFlavor);
			Platform.setClipboardText(text == null ? "" : text.toString());
		} catch (UnsupportedFlavorException | IOException ignore) {
		}
	}

	public Object getData(DataFlavor flavor) throws UnsupportedFlavorException, IOException {
		if (flavor != DataFlavor.stringFlavor) {
			throw new UnsupportedFlavorException(flavor);
		}
		String text = Platform.clipboardText();
		if (text == null) {
			throw new UnsupportedFlavorException(flavor);
		}
		return text;
	}

	public boolean isDataFlavorAvailable(DataFlavor flavor) {
		return flavor == DataFlavor.stringFlavor && Platform.clipboardText() != null;
	}
}
