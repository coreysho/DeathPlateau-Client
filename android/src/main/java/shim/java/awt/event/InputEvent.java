package shim.java.awt.event;

import shim.java.awt.Component;

/** java.awt.event.InputEvent: when, and which modifier keys and buttons were down. */
public abstract class InputEvent extends ComponentEvent {

	public static final int SHIFT_MASK = 1;
	public static final int CTRL_MASK = 2;
	public static final int META_MASK = 4;
	public static final int ALT_MASK = 8;
	public static final int ALT_GRAPH_MASK = 32;
	public static final int BUTTON1_MASK = 16;
	public static final int BUTTON2_MASK = 8;
	public static final int BUTTON3_MASK = 4;

	public static final int SHIFT_DOWN_MASK = 1 << 6;
	public static final int CTRL_DOWN_MASK = 1 << 7;
	public static final int META_DOWN_MASK = 1 << 8;
	public static final int ALT_DOWN_MASK = 1 << 9;
	public static final int BUTTON1_DOWN_MASK = 1 << 10;
	public static final int BUTTON2_DOWN_MASK = 1 << 11;
	public static final int BUTTON3_DOWN_MASK = 1 << 12;
	public static final int ALT_GRAPH_DOWN_MASK = 1 << 13;

	private final long when;
	private final int modifiers;

	InputEvent(Component source, int id, long when, int modifiersEx) {
		super(source, id);
		this.when = when;
		this.modifiers = modifiersEx;
	}

	public long getWhen() {
		return this.when;
	}

	public int getModifiersEx() {
		return this.modifiers;
	}

	public int getModifiers() {
		int m = 0;
		if ((this.modifiers & SHIFT_DOWN_MASK) != 0) {
			m |= SHIFT_MASK;
		}
		if ((this.modifiers & CTRL_DOWN_MASK) != 0) {
			m |= CTRL_MASK;
		}
		if ((this.modifiers & META_DOWN_MASK) != 0) {
			m |= META_MASK;
		}
		if ((this.modifiers & ALT_DOWN_MASK) != 0) {
			m |= ALT_MASK;
		}
		return m;
	}

	public boolean isShiftDown() {
		return (this.modifiers & SHIFT_DOWN_MASK) != 0;
	}

	public boolean isControlDown() {
		return (this.modifiers & CTRL_DOWN_MASK) != 0;
	}

	public boolean isMetaDown() {
		return (this.modifiers & META_DOWN_MASK) != 0;
	}

	public boolean isAltDown() {
		return (this.modifiers & ALT_DOWN_MASK) != 0;
	}

	public boolean isAltGraphDown() {
		return (this.modifiers & ALT_GRAPH_DOWN_MASK) != 0;
	}

	public static String getModifiersExText(int modifiers) {
		StringBuilder b = new StringBuilder();
		if ((modifiers & META_DOWN_MASK) != 0) {
			b.append("Meta+");
		}
		if ((modifiers & CTRL_DOWN_MASK) != 0) {
			b.append("Ctrl+");
		}
		if ((modifiers & ALT_DOWN_MASK) != 0) {
			b.append("Alt+");
		}
		if ((modifiers & SHIFT_DOWN_MASK) != 0) {
			b.append("Shift+");
		}
		if ((modifiers & ALT_GRAPH_DOWN_MASK) != 0) {
			b.append("Alt Graph+");
		}
		if ((modifiers & BUTTON1_DOWN_MASK) != 0) {
			b.append("Button1+");
		}
		if ((modifiers & BUTTON2_DOWN_MASK) != 0) {
			b.append("Button2+");
		}
		if ((modifiers & BUTTON3_DOWN_MASK) != 0) {
			b.append("Button3+");
		}
		return b.length() == 0 ? "" : b.substring(0, b.length() - 1);
	}
}
