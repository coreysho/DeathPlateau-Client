package shim.java.awt.event;

import shim.java.awt.Component;

/** java.awt.event.FocusEvent: the app coming to the front, or going behind another. */
public class FocusEvent extends ComponentEvent {

	public static final int FOCUS_GAINED = 1004;
	public static final int FOCUS_LOST = 1005;

	public FocusEvent(Component source, int id) {
		super(source, id);
	}
}
