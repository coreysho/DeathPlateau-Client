package shim.java.awt.event;

import shim.java.awt.Component;

/** java.awt.event.KeyEvent: the phone's keyboard arrives as these, with AWT's key codes. */
public class KeyEvent extends InputEvent {

	public static final int KEY_FIRST = 400;
	public static final int KEY_TYPED = 400;
	public static final int KEY_PRESSED = 401;
	public static final int KEY_RELEASED = 402;

	public static final char CHAR_UNDEFINED = 0xFFFF;
	public static final int VK_UNDEFINED = 0;

	public static final int VK_ENTER = 10;
	public static final int VK_BACK_SPACE = 8;
	public static final int VK_TAB = 9;
	public static final int VK_SHIFT = 16;
	public static final int VK_CONTROL = 17;
	public static final int VK_ALT = 18;
	public static final int VK_ESCAPE = 27;
	public static final int VK_SPACE = 32;
	public static final int VK_PAGE_UP = 33;
	public static final int VK_PAGE_DOWN = 34;
	public static final int VK_END = 35;
	public static final int VK_HOME = 36;
	public static final int VK_LEFT = 37;
	public static final int VK_UP = 38;
	public static final int VK_RIGHT = 39;
	public static final int VK_DOWN = 40;
	public static final int VK_DELETE = 127;
	public static final int VK_F1 = 112;
	public static final int VK_F12 = 123;

	private final int keyCode;
	private final char keyChar;

	public KeyEvent(Component source, int id, long when, int modifiersEx, int keyCode, char keyChar) {
		super(source, id, when, modifiersEx);
		this.keyCode = keyCode;
		this.keyChar = keyChar;
	}

	public int getKeyCode() {
		return this.keyCode;
	}

	public char getKeyChar() {
		return this.keyChar;
	}

	public int getKeyLocation() {
		return 1;
	}

	public boolean isActionKey() {
		int k = this.keyCode;
		return k >= VK_PAGE_UP && k <= VK_DOWN || k >= VK_F1 && k <= VK_F12;
	}

	public static String getKeyText(int keyCode) {
		switch (keyCode) {
		case VK_ENTER:
			return "Enter";
		case VK_BACK_SPACE:
			return "Backspace";
		case VK_TAB:
			return "Tab";
		case VK_SHIFT:
			return "Shift";
		case VK_CONTROL:
			return "Ctrl";
		case VK_ALT:
			return "Alt";
		case VK_ESCAPE:
			return "Escape";
		case VK_SPACE:
			return "Space";
		case VK_PAGE_UP:
			return "Page Up";
		case VK_PAGE_DOWN:
			return "Page Down";
		case VK_END:
			return "End";
		case VK_HOME:
			return "Home";
		case VK_LEFT:
			return "Left";
		case VK_UP:
			return "Up";
		case VK_RIGHT:
			return "Right";
		case VK_DOWN:
			return "Down";
		case VK_DELETE:
			return "Delete";
		default:
			break;
		}
		if (keyCode >= VK_F1 && keyCode <= VK_F12) {
			return "F" + (keyCode - VK_F1 + 1);
		}
		if (keyCode >= '0' && keyCode <= '9' || keyCode >= 'A' && keyCode <= 'Z') {
			return String.valueOf((char) keyCode);
		}
		return "Unknown keyCode: 0x" + Integer.toHexString(keyCode);
	}
}
