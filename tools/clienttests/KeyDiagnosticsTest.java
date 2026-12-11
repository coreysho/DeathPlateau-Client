/*
 * The key diagnostics (jagex2.client.KeyDiagnostics): what dev-client.log says when a key does not
 * type, for a player whose keyboard stops typing some keys in the game only (owner, 1 Dec 2026).
 *
 *   python3 tools/clienttests/run_keydiagnosticstest.py
 */
package jagex2.client;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.event.KeyPressed;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;

public class KeyDiagnosticsTest {

	static int fails;
	static int skips;
	static final List<String> written = new ArrayList<String>();

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String why) {
		System.out.println("  skip " + why);
		skips++;
	}

	public static void main(String[] args) throws Exception {
		KeyDiagnostics.sink = new KeyDiagnostics.Sink() {
			public void line(String text) {
				written.add(text);
			}
		};
		System.out.println("1. what is written, and what is not");
		lines();
		System.out.println();
		System.out.println("2. in a client, through its own key listener");
		inAClient();
		System.out.println();
		System.out.println("3. keys typed while a tick runs");
		keysDuringATick();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
	}

	/** One key into the shell's queue, as keyPressed puts it there (from another thread, in the game). */
	static void put(GameShell shell, int ch) {
		shell.keyQueue[shell.keyQueueWritePos] = ch;
		shell.keyQueueWritePos = shell.keyQueueWritePos + 1 & 0x7F;
	}

	/**
	 * GameShell.dropUnreadKeys, called by the game loop after every update(). A letter typed while
	 * update() ran was dropped with the unread ones, so a phone's keyboard lost letters now and then
	 * (the Android phone test typed "and929284" and the login box got "ad929284").
	 */
	static void keysDuringATick() {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		Client shell = new Client();

		shell.keyQueueReadPos = shell.keyQueueWritePos = 0;
		put(shell, 'a');
		int from = shell.keyQueueReadPos;
		int to = shell.keyQueueWritePos;
		shell.dropUnreadKeys(from, to);
		check(shell.pollKey() == -1, "a key that was waiting and nothing read is dropped after the tick, as in 2006");

		from = shell.keyQueueReadPos;
		to = shell.keyQueueWritePos;
		put(shell, 'n');
		shell.dropUnreadKeys(from, to);
		int next = shell.pollKey();
		check(next == 'n', "a key typed while the tick ran is kept for the next tick (" + next + ")");

		put(shell, 'a');
		put(shell, 'b');
		from = shell.keyQueueReadPos;
		to = shell.keyQueueWritePos;
		shell.pollKey();
		put(shell, 'c');
		shell.dropUnreadKeys(from, to);
		next = shell.pollKey();
		check(next == 'c' && shell.pollKey() == -1, "the tick read a, b was left and c came in: b is dropped and c kept (" + next + ")");

		from = shell.keyQueueReadPos;
		to = shell.keyQueueWritePos;
		put(shell, 'x');
		put(shell, 'y');
		shell.pollKey();
		shell.pollKey();
		shell.dropUnreadKeys(from, to);
		check(shell.pollKey() == -1, "keys the tick read, newcomers included, are not given back");

		shell.keyQueueReadPos = shell.keyQueueWritePos = 126;
		put(shell, '1');
		put(shell, '2');
		from = shell.keyQueueReadPos;
		to = shell.keyQueueWritePos;
		put(shell, '3');
		shell.dropUnreadKeys(from, to);
		next = shell.pollKey();
		check(next == '3' && shell.pollKey() == -1, "the same across the end of the queue, where it wraps to 0 (" + next + ")");
	}

	/** A key as the shell sees it: its AWT code and character, and the client's code (before and after Key Remapping). */
	static void press(int code, char c, int mods, boolean action, int ch, int remapped, String locale) {
		KeyDiagnostics.pressed(code, c, mods, action, ch, remapped, locale);
	}

	static int since;

	static List<String> fresh() {
		List<String> out = new ArrayList<String>(written.subList(since, written.size()));
		since = written.size();
		return out;
	}

	static boolean has(List<String> lines, String... words) {
		for (String l : lines) {
			boolean all = true;
			for (String w : words) {
				all &= l.contains(w);
			}
			if (all) {
				return true;
			}
		}
		return false;
	}

	static void lines() {
		KeyDiagnostics.reset();
		written.clear();
		since = 0;

		// Plain typing: one line about the keyboard, then nothing.
		press(KeyEvent.VK_W, 'w', 0, false, 'w', 'w', "en_US");
		List<String> l = fresh();
		check(l.size() == 1 && has(l, "keyboard language for the game window: en_US"), "the first key says the keyboard language, once: " + l);
		for (char c = 'a'; c <= 'z'; c++) {
			press(KeyEvent.getExtendedKeyCodeForChar(c), c, 0, false, c, c, "en_US");
		}
		press(KeyEvent.VK_1, '1', 0, false, '1', '1', "en_US");
		press(KeyEvent.VK_SPACE, ' ', 0, false, ' ', ' ', "en_US");
		check(fresh().isEmpty(), "ordinary typing writes nothing more");

		// Not typing, so never a line: Shift, an arrow, an F-key, Ctrl+W (no character), Alt+F4, Enter.
		press(KeyEvent.VK_SHIFT, KeyEvent.CHAR_UNDEFINED, InputEvent.SHIFT_DOWN_MASK, false, 6, 6, "en_US");
		press(KeyEvent.VK_LEFT, KeyEvent.CHAR_UNDEFINED, 0, true, 1, 1, "en_US");
		press(KeyEvent.VK_F7, KeyEvent.CHAR_UNDEFINED, 0, true, 1014, 1014, "en_US");
		press(KeyEvent.VK_W, (char) 23, InputEvent.CTRL_DOWN_MASK, false, 0, 0, "en_US");
		press(KeyEvent.VK_F4, KeyEvent.CHAR_UNDEFINED, InputEvent.ALT_DOWN_MASK, true, 1011, 1011, "en_US");
		press(KeyEvent.VK_ENTER, '\n', 0, false, 10, 10, "en_US");
		press(KeyEvent.VK_ESCAPE, (char) 27, 0, false, 7, 7, "en_US");
		check(fresh().isEmpty(), "Shift, arrows, F-keys, Ctrl and Alt shortcuts, Enter and Escape write nothing");

		// Windows switches the window's keyboard: said, with the keys held, the moment it shows.
		press(KeyEvent.VK_W, 'w', InputEvent.SHIFT_DOWN_MASK | InputEvent.ALT_DOWN_MASK, false, 'w', 'w', "en_GB");
		l = fresh();
		check(has(l, "changed: en_US -> en_GB", "Alt", "Shift", "Left Alt + Shift"), "a change of keyboard language is written, with the keys held: " + l);
		press(KeyEvent.VK_W, 'w', 0, false, 'w', 'w', "en_GB");
		check(fresh().isEmpty(), "and not again while it stays");

		// A letter from another alphabet: Russian on the W key.
		press(KeyEvent.VK_W, 'ц', 0, false, 0x446, 0x446, "ru_RU");
		l = fresh();
		check(has(l, "changed: en_GB -> ru_RU"), "the switch to Russian is written");
		check(has(l, "key not typed", "W", "U+0446", "plain English"), "a Russian letter on W is written as not typed, with its character: " + l);
		press(KeyEvent.VK_W, 'ц', 0, false, 0x446, 0x446, "ru_RU");
		check(fresh().isEmpty(), "the same key again is not written twice");

		// US-International's accent keys and an IME.
		press(KeyEvent.VK_DEAD_ACUTE, KeyEvent.CHAR_UNDEFINED, 0, false, 0xFFFF, 0xFFFF, "en_US");
		l = fresh();
		check(has(l, "key not typed", "no character", "dead key"), "a dead key is named as one: " + l);
		press(229, KeyEvent.CHAR_UNDEFINED, 0, false, 0xFFFF, 0xFFFF, "ja_JP");
		l = fresh();
		check(has(l, "input method editor"), "an input method editor's key is named as one: " + l);
		press(KeyEvent.VK_UNDEFINED, KeyEvent.CHAR_UNDEFINED, 0, false, 0xFFFF, 0xFFFF, "ja_JP");
		check(has(fresh(), "key not typed", "code 0"), "a key Java has no code for is written");

		// Key Remapping turning W into the up arrow, and plugins taking keys.
		press(KeyEvent.VK_D, 'd', 0, false, 'd', 2, "en_US");
		l = fresh();
		check(has(l, "D turns the camera", "press Enter"), "a key Key Remapping turned into a camera key is written: " + l);
		press(KeyEvent.VK_D, 'd', 0, false, 'd', 2, "en_US");
		check(fresh().isEmpty(), "once");
		KeyDiagnostics.taken('q', "KeyRemappingPlugin");
		l = fresh();
		check(has(l, "taken by KeyRemappingPlugin", "'q'", "press Enter"), "keys held back by Key Remapping are written: " + l);
		KeyDiagnostics.taken('e', "KeyRemappingPlugin");
		check(fresh().isEmpty(), "once, not for every key");
		KeyDiagnostics.taken('g', "GroundItemsPlugin");
		check(has(fresh(), "taken by GroundItemsPlugin", "hotkey"), "a plugin's hotkey is written, by name");

		// Never more than the cap, however much is wrong.
		int before = written.size();
		for (int i = 0; i < 500; i++) {
			press(KeyEvent.VK_A, (char) (0x400 + i), 0, false, 0x400 + i, 0x400 + i, "ru_RU");
		}
		check(written.size() == KeyDiagnostics.MAX_LINES, "a flood stops at " + KeyDiagnostics.MAX_LINES + " lines in all (" + before + " before it, " + written.size() + " after)");
		check(written.get(written.size() - 1).contains("nothing more this session"), "and the last line says it has stopped");

		// KeyPressed says who consumed it.
		KeyPressed event = new KeyPressed('x');
		check(event.consumedBy() == null, "an unconsumed key has nobody");
		event.consume();
		check("KeyDiagnosticsTest".equals(event.consumedBy()), "a consumed key names the class that consumed it: " + event.consumedBy());
	}

	static java.awt.Component source;

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		KeyDiagnostics.reset();
		written.clear();
		since = 0;
		source = new java.awt.Canvas();
		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		Component.types = new Component[20000];
		Component.data = new byte[20000][];
		jagex2.io.Packet out = new jagex2.io.Packet(new byte[5000]);
		out.field1284 = new jagex2.io.Isaac(new int[4]);
		client.out = out;

		// A Russian letter through the client's own key listener.
		client.keyPressed(new KeyEvent(source, KeyEvent.KEY_PRESSED, 0L, 0, KeyEvent.VK_W, 'ц'));
		check(has(fresh(), "key not typed", "U+0446"), "GameShell.keyPressed writes a key that did not type");
		client.keyPressed(new KeyEvent(source, KeyEvent.KEY_PRESSED, 0L, 0, KeyEvent.VK_Q, 'q'));
		check(!has(fresh(), "key not typed"), "and not one that did");
		while (client.pollKey() != -1) {
		}

		// Key Remapping on, chat locked: W turns the camera, and Q is held back by the plugin.
		PluginManager manager = new PluginManager(client, null, null, null);
		client.plugins = manager;
		manager.reload();
		PluginManager.Entry remap = null;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("key-remapping")) {
				remap = e;
			}
			if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
		check(remap != null, "Key Remapping is built in");
		if (remap == null) {
			return;
		}
		manager.setEnabled(remap, true);
		client.keyPressed(new KeyEvent(source, KeyEvent.KEY_PRESSED, 0L, 0, KeyEvent.VK_W, 'w'));
		client.keyReleased(new KeyEvent(source, KeyEvent.KEY_RELEASED, 0L, 0, KeyEvent.VK_W, 'w'));
		check(has(fresh(), "W turns the camera", "press Enter"), "with chat locked, W turning the camera is written");
		client.keyPressed(new KeyEvent(source, KeyEvent.KEY_PRESSED, 0L, 0, KeyEvent.VK_Q, 'q'));
		client.keyReleased(new KeyEvent(source, KeyEvent.KEY_RELEASED, 0L, 0, KeyEvent.VK_Q, 'q'));
		client.handleInputKey();
		check(has(fresh(), "taken by KeyRemappingPlugin", "'q'"), "and Q held back by Key Remapping is written, by plugin name");
		manager.setEnabled(remap, false);
	}
}
