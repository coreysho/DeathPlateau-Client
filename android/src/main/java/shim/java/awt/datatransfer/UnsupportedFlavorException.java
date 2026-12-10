package shim.java.awt.datatransfer;

/** java.awt.datatransfer.UnsupportedFlavorException. */
public class UnsupportedFlavorException extends Exception {

	public UnsupportedFlavorException(DataFlavor flavor) {
		super(flavor != null ? flavor.getHumanPresentableName() : null);
	}
}
