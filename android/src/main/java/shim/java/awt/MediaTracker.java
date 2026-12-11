package shim.java.awt;

/** java.awt.MediaTracker. Images are decoded when they are made, so there is never anything to wait for. */
public class MediaTracker {

	public MediaTracker(Component comp) {
	}

	public void addImage(Image image, int id) {
	}

	public void waitForAll() throws InterruptedException {
	}

	public boolean waitForAll(long ms) throws InterruptedException {
		return true;
	}

	public void waitForID(int id) throws InterruptedException {
	}

	public boolean isErrorAny() {
		return false;
	}
}
