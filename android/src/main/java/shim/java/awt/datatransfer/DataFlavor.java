package shim.java.awt.datatransfer;

/** java.awt.datatransfer.DataFlavor: only text is ever asked for. */
public class DataFlavor {

	public static final DataFlavor stringFlavor = new DataFlavor("text/plain; class=java.lang.String", "Unicode String");

	private final String mime;
	private final String name;

	public DataFlavor(String mimeType, String humanPresentableName) {
		this.mime = mimeType;
		this.name = humanPresentableName;
	}

	public String getMimeType() {
		return this.mime;
	}

	public String getHumanPresentableName() {
		return this.name;
	}
}
