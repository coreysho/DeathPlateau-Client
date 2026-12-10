package shim.java.awt.event;

import shim.java.awt.Component;

/** java.awt.event.MouseWheelEvent: pinch-to-zoom arrives as these, a notch at a time. */
public class MouseWheelEvent extends MouseEvent {

	public static final int WHEEL_UNIT_SCROLL = 0;
	public static final int WHEEL_BLOCK_SCROLL = 1;

	private final int rotation;

	public MouseWheelEvent(Component source, int id, long when, int modifiersEx, int x, int y, int clickCount, boolean popupTrigger,
		int scrollType, int scrollAmount, int wheelRotation) {
		super(source, id, when, modifiersEx, x, y, clickCount, popupTrigger, NOBUTTON);
		this.rotation = wheelRotation;
	}

	public int getWheelRotation() {
		return this.rotation;
	}

	public double getPreciseWheelRotation() {
		return this.rotation;
	}

	public int getScrollType() {
		return WHEEL_UNIT_SCROLL;
	}

	public int getScrollAmount() {
		return 3;
	}
}
