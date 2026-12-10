package shim.java.awt.event;

import shim.java.awt.Component;

/** java.awt.event.WindowEvent. There is no window on a phone, so none is ever sent. */
public class WindowEvent extends ComponentEvent {

	public static final int WINDOW_OPENED = 200;
	public static final int WINDOW_CLOSING = 201;
	public static final int WINDOW_CLOSED = 202;
	public static final int WINDOW_ICONIFIED = 203;
	public static final int WINDOW_DEICONIFIED = 204;
	public static final int WINDOW_ACTIVATED = 205;
	public static final int WINDOW_DEACTIVATED = 206;

	public WindowEvent(Component source, int id) {
		super(source, id);
	}
}
