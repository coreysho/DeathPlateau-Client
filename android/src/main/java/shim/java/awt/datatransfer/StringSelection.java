package shim.java.awt.datatransfer;

/** java.awt.datatransfer.StringSelection: text to put on the clipboard. */
public class StringSelection implements Transferable, ClipboardOwner {

	private final String data;

	public StringSelection(String data) {
		this.data = data;
	}

	public DataFlavor[] getTransferDataFlavors() {
		return new DataFlavor[] { DataFlavor.stringFlavor };
	}

	public boolean isDataFlavorSupported(DataFlavor flavor) {
		return flavor == DataFlavor.stringFlavor;
	}

	public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
		if (flavor != DataFlavor.stringFlavor) {
			throw new UnsupportedFlavorException(flavor);
		}
		return this.data;
	}

	public void lostOwnership(Clipboard clipboard, Transferable contents) {
	}
}
