package shim.java.awt;

/** java.awt.TrayIcon. Never shown: SystemTray.isSupported() is false on a phone. */
public class TrayIcon {

	public enum MessageType {
		ERROR, WARNING, INFO, NONE
	}

	public TrayIcon(Image image) {
	}

	public TrayIcon(Image image, String tooltip) {
	}

	public void setImageAutoSize(boolean autosize) {
	}

	public void setToolTip(String tooltip) {
	}

	public void displayMessage(String caption, String text, MessageType type) {
	}
}
