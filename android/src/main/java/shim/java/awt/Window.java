package shim.java.awt;

/** java.awt.Window. There are no windows on a phone: nothing ever creates one, and none is showing. */
public class Window extends Container {

	public boolean isShowing() {
		return false;
	}

	public void toFront() {
	}

	public void dispose() {
	}
}
