package jagex2.client;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.HashSet;
import java.util.Set;

/**
 * Why a key did not type: written to dev-client.log under [KEYS], for a player whose keyboard
 * stops typing some keys in the game and nowhere else (owner, 1 Dec 2026). The client could not
 * tell anyone what the keyboard was sending, so the report could only be guessed at.
 *
 * It writes four things, and only when something is unusual - a player who types normally gets one
 * line a session:
 * <ul>
 * <li><b>The keyboard language Windows gives the game window</b>, at the first key, and again
 *     every time it changes, with the keys held at the time. Windows keeps a language per window
 *     and switches it on Left Alt + Shift - two keys this game uses (ground items, shift-drop) - so
 *     one window can change layout while the rest of the computer does not.</li>
 * <li><b>A typing key that came with no character the game can use</b>: no character at all, a
 *     dead key (US-International's accents, which wait for the next key), an input method editor's
 *     key, or a letter from another alphabet. The game's text only takes plain ASCII.</li>
 * <li><b>A typing key the Key Remapping plugin turned into a camera key</b> (W A S D while chat is
 *     locked until Enter).</li>
 * <li><b>A plugin taking keys before the game sees them</b>: a hotkey, or Key Remapping holding
 *     typing back while chat is locked.</li>
 * </ul>
 * Each distinct thing is written once a session, and never more than {@link #MAX_LINES} lines in
 * all, so a stuck key cannot fill the log. Ctrl and Alt combinations are left out: they are
 * shortcuts, not typing, and never have a character.
 *
 * Called from the AWT input thread (pressed) and the game thread (taken), so every entry point is
 * synchronized.
 */
public final class KeyDiagnostics {

	/** Most lines written in one session, including the one that says it has stopped. */
	static final int MAX_LINES = 60;

	/** Where the lines go: dev-client.log, or a test's list. */
	interface Sink {
		void line(String text);
	}

	static Sink sink = new Sink() {
		public void line(String text) {
			DevLog.log("KEYS", text);
		}
	};

	private static final Set<String> seen = new HashSet<String>();
	private static int lines;
	private static String language;

	private KeyDiagnostics() {
	}

	/** Forgets everything written: for tests. */
	static synchronized void reset() {
		seen.clear();
		lines = 0;
		language = null;
	}

	/**
	 * A key went down (GameShell.keyPressed).
	 *
	 * @param code     AWT's key code
	 * @param keyChar  AWT's character for it, or {@link KeyEvent#CHAR_UNDEFINED}
	 * @param modifiers AWT's extended modifiers ({@link KeyEvent#getModifiersEx})
	 * @param actionKey AWT's {@link KeyEvent#isActionKey}: arrows, F-keys, Home and the like
	 * @param ch       the client's own code for the key, before Key Remapping
	 * @param remapped the client's code after Key Remapping
	 * @param locale   the keyboard language of the game window, or null if Java cannot say
	 */
	public static synchronized void pressed(int code, char keyChar, int modifiers, boolean actionKey, int ch, int remapped, String locale) {
		if (locale != null && !locale.equals(language)) {
			if (language == null) {
				write("keyboard language for the game window: " + locale + " (Java " + System.getProperty("java.version")
					+ ", " + System.getProperty("os.name") + ")");
			} else {
				write("keyboard language for the game window changed: " + language + " -> " + locale + held(modifiers)
					+ " - Windows switches it on Left Alt + Shift or Windows + Space, for this window only");
			}
			language = locale;
		}

		if (!typingKey(code, actionKey) || (modifiers & (InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK)) != 0) {
			return;
		}

		if (remapped != ch && ch >= 32 && ch <= 126 && remapped >= 1 && remapped <= 4) {
			if (seen.add("remap/" + code)) {
				write(KeyEvent.getKeyText(code) + " turns the camera instead of typing: Key Remapping has chat locked - press Enter to type");
			}
			return;
		}

		if (ch == 0 || ch > 126) {
			if (seen.add("char/" + code + "/" + (int) keyChar + "/" + language)) {
				write("key not typed: " + KeyEvent.getKeyText(code) + " (code " + code + ") came with " + character(keyChar)
					+ held(modifiers) + why(code, keyChar));
			}
		}
	}

	/** A plugin consumed a key before the game saw it (Client.handleInputKey). */
	public static synchronized void taken(int key, String by) {
		String who = by == null ? "a plugin" : by;
		if (seen.add("taken/" + who)) {
			String what = key >= 32 && key <= 126 ? "'" + (char) key + "'" : "key " + key;
			write("keys are being taken by " + who + " before the game sees them (first: " + what + ")"
				+ (who.startsWith("KeyRemapping") ? " - chat is locked, press Enter to type" : " - a hotkey set in its settings"));
		}
	}

	// ------------------------------------------------------------------

	/** A key that types something, as opposed to a modifier, a lock or an action key. */
	static boolean typingKey(int code, boolean actionKey) {
		if (actionKey) {
			return false;
		}
		switch (code) {
			case KeyEvent.VK_SHIFT:
			case KeyEvent.VK_CONTROL:
			case KeyEvent.VK_ALT:
			case KeyEvent.VK_ALT_GRAPH:
			case KeyEvent.VK_META:
			case KeyEvent.VK_WINDOWS:
			case KeyEvent.VK_CONTEXT_MENU:
			case KeyEvent.VK_CAPS_LOCK:
			case KeyEvent.VK_NUM_LOCK:
			case KeyEvent.VK_SCROLL_LOCK:
			case KeyEvent.VK_ESCAPE:
			case KeyEvent.VK_ENTER:
			case KeyEvent.VK_BACK_SPACE:
			case KeyEvent.VK_DELETE:
			case KeyEvent.VK_TAB:
			case KeyEvent.VK_PAUSE:
			case KeyEvent.VK_PRINTSCREEN:
				return false;
			default:
				return true;
		}
	}

	private static String character(char c) {
		if (c == KeyEvent.CHAR_UNDEFINED) {
			return "no character";
		}
		String hex = Integer.toHexString(c).toUpperCase();
		while (hex.length() < 4) {
			hex = "0" + hex;
		}
		return c >= 32 && c != 127 ? "'" + c + "' (U+" + hex + ")" : "U+" + hex;
	}

	private static String why(int code, char c) {
		if (code >= KeyEvent.VK_DEAD_GRAVE && code <= KeyEvent.VK_DEAD_SEMIVOICED_SOUND) {
			return " - a dead key: the keyboard layout waits for the next key to add an accent (US-International and similar)";
		}
		if (code == 229) { // VK_PROCESSKEY
			return " - an input method editor (Chinese, Japanese, Korean...) took it";
		}
		if (c != KeyEvent.CHAR_UNDEFINED && c > 126) {
			return " - the game only types plain English letters, so the keyboard layout is likely not the usual one";
		}
		return "";
	}

	private static String held(int modifiers) {
		String text = InputEvent.getModifiersExText(modifiers);
		return text.length() == 0 ? "" : " (held: " + text + ")";
	}

	private static void write(String text) {
		if (lines >= MAX_LINES) {
			return;
		}
		lines++;
		sink.line(lines == MAX_LINES ? "key diagnostics: " + MAX_LINES + " lines written, nothing more this session" : text);
	}
}
