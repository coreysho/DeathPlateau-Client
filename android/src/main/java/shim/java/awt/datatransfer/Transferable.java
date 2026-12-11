package shim.java.awt.datatransfer;

import java.io.IOException;

/** java.awt.datatransfer.Transferable. */
public interface Transferable {

	DataFlavor[] getTransferDataFlavors();

	boolean isDataFlavorSupported(DataFlavor flavor);

	Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException, IOException;
}
