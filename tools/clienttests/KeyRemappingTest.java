/*
 * Headless test for the Key Remapping plugin.
 *
 * WHAT THIS GUARDS. Every way this goes wrong is a keyboard that quietly does the wrong thing: a W
 * that types into chat instead of turning the camera, or turns the camera while you are typing a
 * bank search; a camera that keeps turning after the key is let go; Enter that sends a line left
 * over from before; Escape that leaves chat and closes the bank as well; a number key that picks
 * a dialogue option AND opens a tab. So the keys go in where the operating system puts them -
 * GameShell.keyPressed and keyReleased with real KeyEvents - and come out of the client's own key
 * loop (Client.handleInputKey) into its own chat line, camera table and packet buffer.
 */
package jagex2.client.plugin.builtin;

import java.awt.event.KeyEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import jagex2.client.Client;
import jagex2.client.GameShell;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;

public class KeyRemappingTest {

	static int fails;
	static int skips;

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
		System.out.println("1. bindings");
		bindings();
		System.out.println();
		System.out.println("2. what a key is while chat is locked");
		locked();
		System.out.println();
		System.out.println("3. in a client");
		inAClient();
		System.out.println();
		System.out.println("4. against the content and the client");
		content();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		System.exit(0);
	}

	// ------------------------------------------------------------------ 1

	static void bindings() {
		check(KeyRemappingPlugin.keyCode("W") == KeyEvent.VK_W && KeyRemappingPlugin.keyCode("w") == KeyEvent.VK_W,
			"\"W\" and \"w\" are the W key, VK_W");
		check(KeyRemappingPlugin.keyCode(" d ") == KeyEvent.VK_D, "spaces round a binding are ignored");
		check(KeyRemappingPlugin.keyCode("1") == KeyEvent.VK_1 && KeyRemappingPlugin.keyCode("0") == KeyEvent.VK_0,
			"digits are their keys");
		check(KeyRemappingPlugin.keyCode("-") == KeyEvent.VK_MINUS && KeyRemappingPlugin.keyCode("=") == KeyEvent.VK_EQUALS,
			"RuneLite's F11 and F12 keys, minus and equals, are VK_MINUS and VK_EQUALS");
		check(KeyRemappingPlugin.keyCode("`") == KeyEvent.VK_BACK_QUOTE && KeyRemappingPlugin.keyCode("'") == KeyEvent.VK_QUOTE
			&& KeyRemappingPlugin.keyCode("[") == KeyEvent.VK_OPEN_BRACKET && KeyRemappingPlugin.keyCode("/") == KeyEvent.VK_SLASH,
			"punctuation keys are their own codes, not their characters (` is 192, ' is 222)");
		check(KeyRemappingPlugin.keyCode("Space") == KeyEvent.VK_SPACE && KeyRemappingPlugin.keyCode("space") == KeyEvent.VK_SPACE,
			"\"Space\" is the space bar");
		check(KeyRemappingPlugin.keyCode("Esc") == KeyEvent.VK_ESCAPE && KeyRemappingPlugin.keyCode("Escape") == KeyEvent.VK_ESCAPE,
			"\"Esc\" and \"Escape\" are Escape");
		check(KeyRemappingPlugin.keyCode("") == KeyRemappingPlugin.NONE && KeyRemappingPlugin.keyCode(null) == KeyRemappingPlugin.NONE
			&& KeyRemappingPlugin.keyCode("WA") == KeyRemappingPlugin.NONE && KeyRemappingPlugin.keyCode("F1") == KeyRemappingPlugin.NONE
			&& KeyRemappingPlugin.keyCode("?") == KeyRemappingPlugin.NONE,
			"a blank, a word, an F-key and a shifted character bind nothing");
	}

	// ------------------------------------------------------------------ 2

	static void locked() {
		KeyRemappingPlugin p = new KeyRemappingPlugin();
		check(p.mapLocked(KeyEvent.VK_W, false, false) == 3 && p.mapLocked(KeyEvent.VK_S, false, false) == 4
			&& p.mapLocked(KeyEvent.VK_A, false, false) == 1 && p.mapLocked(KeyEvent.VK_D, false, false) == 2,
			"W S A D are the client's up, down, left and right arrows (3, 4, 1, 2)");
		check(p.mapLocked(KeyEvent.VK_W, true, true) == 3, "the camera keys work with a conversation open too");
		check(p.mapLocked(KeyEvent.VK_Q, false, false) == KeyRemappingPlugin.NONE, "Q is left alone");
		check(p.mapLocked(KeyEvent.VK_1, false, false) == KeyRemappingPlugin.NONE && p.pendingTab == -1,
			"F-key remapping starts off, as RuneLite's does: 1 is left alone");
		p.up = "I";
		check(p.mapLocked(KeyEvent.VK_I, false, false) == 3 && p.mapLocked(KeyEvent.VK_W, false, false) == KeyRemappingPlugin.NONE,
			"camera up bound to I: I is up, and W is not");
		p.up = "W";
		p.cameraRemap = false;
		check(p.mapLocked(KeyEvent.VK_W, false, false) == KeyRemappingPlugin.NONE, "Remap camera off: W is left alone");
		p.cameraRemap = true;

		p.fkeyRemap = true;
		int[] codes = { KeyEvent.VK_1, KeyEvent.VK_2, KeyEvent.VK_3, KeyEvent.VK_4, KeyEvent.VK_5, KeyEvent.VK_6,
			KeyEvent.VK_7, KeyEvent.VK_8, KeyEvent.VK_9, KeyEvent.VK_0, KeyEvent.VK_MINUS, KeyEvent.VK_EQUALS };
		int[] tabs = { 0, 1, 2, 4, 5, 6, 7, 8, 9, 11, 12, 13 };
		boolean all = true;
		String bad = "";
		for (int i = 0; i < codes.length; i++) {
			p.pendingTab = -1;
			int got = p.mapLocked(codes[i], false, false);
			if (got != 0 || p.pendingTab != tabs[i]) {
				all = false;
				bad += " F" + (i + 1) + "->" + p.pendingTab;
			}
		}
		check(all, "1 to 0, - and = are swallowed and open F1's to F12's tabs: combat, skills, quests, worn,"
			+ " prayer, magic, clan chat, friends, ignore, settings, emotes, music" + bad);
		p.pendingTab = -1;
		check(p.mapLocked(KeyEvent.VK_1, true, false) == KeyRemappingPlugin.NONE && p.pendingTab == -1,
			"with a conversation open the number keys are left alone - they pick its options");
		p.f4 = "I";
		p.pendingTab = -1;
		check(p.mapLocked(KeyEvent.VK_I, false, false) == 0 && p.pendingTab == 4, "F4 bound to I: I opens worn equipment");
		p.f4 = "4";
		check(p.mapLocked(KeyEvent.VK_ESCAPE, false, false) == GameShell.KEY_ESCAPE,
			"ESC left as Escape answers Escape (no change)");
		p.esc = "`";
		check(p.mapLocked(KeyEvent.VK_BACK_QUOTE, false, false) == GameShell.KEY_ESCAPE, "ESC bound to `: ` is Escape");
		check(p.mapLocked(KeyEvent.VK_BACK_QUOTE, true, false) == KeyRemappingPlugin.NONE,
			"...but not with a conversation open, as RuneLite's F-key section");
		p.esc = "Esc";
		p.fkeyRemap = false;
		check(p.mapLocked(KeyEvent.VK_BACK_QUOTE, false, false) == KeyRemappingPlugin.NONE, "...and not with Remap F-keys off");

		p.space = "E";
		check(p.mapLocked(KeyEvent.VK_E, true, false) == ' ', "Space bound to E: in a conversation, E is space");
		check(p.mapLocked(KeyEvent.VK_E, true, true) == KeyRemappingPlugin.NONE,
			"...not in an options box, which never listens for space");
		check(p.mapLocked(KeyEvent.VK_E, false, false) == KeyRemappingPlugin.NONE, "...and not with no conversation open");
	}

	// ------------------------------------------------------------------ 3

	static java.awt.Component source;

	static void press(Client c, int code, char ch) {
		c.keyPressed(new KeyEvent(source, KeyEvent.KEY_PRESSED, 0L, 0, code, ch));
	}

	static void release(Client c, int code, char ch) {
		c.keyReleased(new KeyEvent(source, KeyEvent.KEY_RELEASED, 0L, 0, code, ch));
	}

	static void tap(Client c, int code, char ch) {
		press(c, code, ch);
		release(c, code, ch);
	}

	/** Types a line as the keyboard would, one press and release per character. */
	static void type(Client c, String text) {
		for (int i = 0; i < text.length(); i++) {
			char ch = text.charAt(i);
			tap(c, KeyEvent.getExtendedKeyCodeForChar(ch), ch);
		}
	}

	/** What is on the key queue, taken off it. */
	static String drain(Client c) {
		StringBuilder out = new StringBuilder();
		for (int key = c.pollKey(); key != -1; key = c.pollKey()) {
			out.append(out.length() == 0 ? "" : ",").append(key);
		}
		return out.toString();
	}

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		source = new java.awt.Canvas();
		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		Component.types = new Component[20000];
		Component.data = new byte[20000][];
		for (int i = 0; i < 14; i++) {
			client.tabInterfaceId[i] = 100 + i;
		}
		jagex2.io.Packet out = new jagex2.io.Packet(new byte[5000]);
		out.field1284 = new jagex2.io.Isaac(new int[4]);
		client.out = out;

		PluginManager manager = new PluginManager(client, null, null, null);
		client.plugins = manager;
		manager.reload();
		PluginManager.Entry entry = null;
		boolean startedOn = false;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("key-remapping")) {
				entry = e;
				startedOn = e.isEnabled();
			}
			if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
		check(entry != null, "the plugin is built in");
		if (entry == null) {
			return;
		}
		check(!startedOn, "and starts switched off");

		// Off: the keyboard is the client's own.
		tap(client, KeyEvent.VK_W, 'w');
		check(drain(client).equals("119") && client.actionKey[3] == 0, "switched off, W is a w on the key queue and turns nothing");
		check(manager.chatInputText("hi").equals("hi*"), "switched off, the chat line is what is typed and the * cursor");

		manager.setEnabled(entry, true);
		KeyRemappingPlugin p = (KeyRemappingPlugin) plugin(entry);
		manager.onClientTick(0); // the frame that notices the login
		check(manager.chatInputText("").equals(KeyRemappingPlugin.PRESS_ENTER_TO_CHAT),
			"on: the chat line says \"Press Enter to Chat...\"");
		check(KeyRemappingPlugin.PRESS_ENTER_TO_CHAT.equals("Press Enter to Chat..."), "...in RuneLite's words");

		// The camera.
		press(client, KeyEvent.VK_W, 'w');
		check(client.actionKey[3] == 1, "W held: the up arrow is held (actionKey[3])");
		check(drain(client).isEmpty(), "...and nothing goes on the key queue, as for the real arrow");
		release(client, KeyEvent.VK_W, 'w');
		check(client.actionKey[3] == 0, "W let go: the up arrow is let go");
		press(client, KeyEvent.VK_A, 'A');
		check(client.actionKey[1] == 1, "shift-A is A too: the left arrow");
		release(client, KeyEvent.VK_A, 'a');
		check(client.actionKey[1] == 0, "...and its release, shift gone, lets go of it");
		press(client, KeyEvent.VK_S, 's');
		press(client, KeyEvent.VK_D, 'd');
		check(client.actionKey[4] == 1 && client.actionKey[2] == 1, "S and D held together: down and right");
		release(client, KeyEvent.VK_S, 's');
		release(client, KeyEvent.VK_D, 'd');
		check(client.actionKey[4] == 0 && client.actionKey[2] == 0, "...both let go");

		// Locked: nothing goes on the line.
		type(client, "hello");
		client.handleInputKey();
		check(client.chatTyped.equals(""), "locked, typing \"hello\" puts nothing on the chat line (" + client.chatTyped + ")");
		client.chatTyped = "left over";
		tap(client, KeyEvent.VK_BACK_SPACE, '\b');
		client.handleInputKey();
		check(client.chatTyped.equals("left over"), "locked, Backspace takes nothing off it");

		// Enter unlocks, and is swallowed: a line left over is not sent by it.
		int sent = out.pos;
		tap(client, KeyEvent.VK_ENTER, '\n');
		client.handleInputKey();
		check(p.typing, "Enter unlocks the chat line");
		check(out.pos == sent && client.chatTyped.equals("left over"), "...and is swallowed: the line left over is not sent");
		check(manager.chatInputText(client.chatTyped).equals("left over*"), "unlocked, the line shows what is typed and the * cursor");
		client.chatTyped = "";

		// Typing, W is a w.
		type(client, "what");
		client.handleInputKey();
		check(client.chatTyped.equals("what") && client.actionKey[3] == 0, "unlocked, \"what\" is typed and W turns nothing (" + client.chatTyped + ")");

		// Enter sends it and locks.
		tap(client, KeyEvent.VK_ENTER, '\n');
		client.handleInputKey();
		check(!p.typing, "Enter sends the line and locks chat again");
		check(out.pos > sent && client.chatTyped.equals(""), "...and the line went, as the client sends one (" + (out.pos - sent) + " bytes)");
		press(client, KeyEvent.VK_W, 'w');
		check(client.actionKey[3] == 1, "locked again, W is the camera");
		release(client, KeyEvent.VK_W, 'w');

		// Escape leaves chat, empties the line, and does NOT also close what is open.
		tap(client, KeyEvent.VK_ENTER, '\n');
		type(client, "never mind");
		client.handleInputKey();
		check(p.typing && client.chatTyped.equals("never mind"), "unlocked and typed again");
		client.viewportInterfaceId = 5292; // the bank, as far as Escape knows
		int before = out.pos;
		tap(client, KeyEvent.VK_ESCAPE, (char) 27);
		client.handleInputKey();
		check(!p.typing && client.chatTyped.equals(""), "Escape locks chat and empties the line");
		check(out.pos == before && client.viewportInterfaceId == 5292,
			"...and is swallowed: the window stays open, no CLOSE_MODAL sent");
		tap(client, KeyEvent.VK_ESCAPE, (char) 27);
		client.handleInputKey();
		check(client.viewportInterfaceId == -1, "locked, Escape is the client's again and closes the window");

		// Backspace that empties the line locks it.
		tap(client, KeyEvent.VK_ENTER, '\n');
		type(client, "ab");
		tap(client, KeyEvent.VK_BACK_SPACE, '\b');
		client.handleInputKey();
		check(p.typing && client.chatTyped.equals("a"), "Backspace with a letter left stays unlocked");
		tap(client, KeyEvent.VK_BACK_SPACE, '\b');
		client.handleInputKey();
		check(!p.typing && client.chatTyped.equals(""), "Backspace that empties the line locks chat");

		// '/' and ':' unlock and are typed: a clan message, a command.
		tap(client, KeyEvent.VK_SLASH, '/');
		type(client, "hey");
		client.handleInputKey();
		check(p.typing && client.chatTyped.equals("/hey"), "'/' unlocks and is typed, for a clan message (" + client.chatTyped + ")");
		client.chatTyped = "";
		p.typing = false;
		tap(client, KeyEvent.VK_SEMICOLON, ':');
		tap(client, KeyEvent.VK_SEMICOLON, ':');
		client.handleInputKey();
		check(p.typing && client.chatTyped.equals("::"), "':' unlocks and is typed, for a command (" + client.chatTyped + ")");
		client.chatTyped = "";
		p.typing = false;

		// A held key whose lock changes while it is down is still let go.
		press(client, KeyEvent.VK_W, 'w');
		tap(client, KeyEvent.VK_ENTER, '\n');
		release(client, KeyEvent.VK_W, 'w');
		check(client.actionKey[3] == 0, "W held, Enter pressed, W let go: the camera stops (the release is answered as its press was)");
		drain(client);
		p.typing = false;

		// Other text boxes are never touched.
		client.chatbackInputOpen = 2;
		client.chatbackInput = "";
		tap(client, KeyEvent.VK_W, 'w');
		tap(client, KeyEvent.VK_D, 'd');
		client.handleInputKey();
		check(client.chatbackInput.equals("wd") && client.actionKey[3] == 0, "a name box open: W and D are typed into it (" + client.chatbackInput + ")");
		tap(client, KeyEvent.VK_ENTER, '\n');
		client.handleInputKey();
		check(!p.typing && client.chatbackInputOpen == 0, "...and its Enter is its own: chat stays locked");
		client.chatbackInputOpen = 4;
		client.chatbackInput = "";
		check(p.remapKey(KeyEvent.VK_W, 'w', true) == 'w', "the bank search open: W is a w");
		client.chatbackInputOpen = 0;
		client.showSocialInput = true;
		client.socialInput = "";
		type(client, "was");
		client.handleInputKey();
		check(client.socialInput.equals("was"), "a private message box open: \"was\" is typed into it (" + client.socialInput + ")");
		client.showSocialInput = false;
		client.viewportInterfaceId = 7424; // bankpin_main
		p.fkeyRemap = true;
		check(p.remapKey(KeyEvent.VK_1, '1', true) == '1' && p.remapKey(KeyEvent.VK_W, 'w', true) == 'w',
			"the bank PIN keypad open: 1 and W are left for it");
		client.viewportInterfaceId = -1;
		client.ingame = false;
		check(p.remapKey(KeyEvent.VK_W, 'w', true) == 'w', "on the login screen: W is a w, for a username");
		client.ingame = true;

		// The number keys and the F-keys.
		client.selectedTab = 3;
		tap(client, KeyEvent.VK_4, '4');
		check(drain(client).isEmpty(), "Remap F-keys on: 4 is swallowed");
		manager.onClientTick(1);
		check(client.selectedTab == 4, "...and opens worn equipment, F4's tab, on the next frame");
		tap(client, KeyEvent.VK_7, '7');
		manager.onClientTick(2);
		check(client.selectedTab == 7, "7 opens clan chat - F7's tab - not the world map F7 is in this client");
		client.chatInterfaceId = 4882; // a conversation
		client.selectedTab = 3;
		tap(client, KeyEvent.VK_1, '1');
		manager.onClientTick(3);
		check(client.selectedTab == 3 && drain(client).equals("49"), "a conversation open: 1 stays a 1 for it, no tab");
		client.chatInterfaceId = -1;
		p.fkeyRemap = false;
		tap(client, KeyEvent.VK_F1, KeyEvent.CHAR_UNDEFINED);
		client.handleInputKey();
		check(client.selectedTab == 0, "F1 opens combat");
		tap(client, KeyEvent.VK_F12, KeyEvent.CHAR_UNDEFINED);
		client.handleInputKey();
		check(client.selectedTab == 13, "F12 opens music");
		tap(client, KeyEvent.VK_F10, KeyEvent.CHAR_UNDEFINED);
		client.handleInputKey();
		check(client.selectedTab == 11, "F10 opens the settings tab");
		tap(client, KeyEvent.VK_F7, KeyEvent.CHAR_UNDEFINED);
		client.handleInputKey();
		check(client.selectedTab == 11, "F7 is left to the client (its world map), even where there is no map window");
		client.tabInterfaceId[5] = -1;
		tap(client, KeyEvent.VK_F5, KeyEvent.CHAR_UNDEFINED);
		client.handleInputKey();
		check(client.selectedTab == 11, "F5 with no prayer tab sent does nothing");
		client.tabInterfaceId[5] = 105;
		p.fkeyTabs = false;
		tap(client, KeyEvent.VK_F2, KeyEvent.CHAR_UNDEFINED);
		client.handleInputKey();
		check(client.selectedTab == 11, "F-keys open tabs off: F2 does nothing");
		p.fkeyTabs = true;

		// Space in a conversation.
		p.space = "E";
		client.chatInterfaceId = 4882;
		tap(client, KeyEvent.VK_E, 'e');
		check(drain(client).equals("32"), "Space bound to E: E in a conversation is a space on the key queue");
		client.chatInterfaceId = -1;
		p.space = "Space";

		// A login starts locked.
		p.typing = true;
		p.onGameStateChanged(new GameStateChanged(GameStateChanged.LOGGED_IN));
		check(!p.typing, "a login starts with chat locked");

		// Off again: everything back.
		p.typing = false;
		manager.setEnabled(entry, false);
		press(client, KeyEvent.VK_W, 'w');
		check(client.actionKey[3] == 0 && drain(client).equals("119"), "switched off again: W is a w");
		release(client, KeyEvent.VK_W, 'w');
		check(manager.chatInputText("").equals("*"), "...and the chat line is the client's own");
		Client.localPlayer = null;
	}

	// ------------------------------------------------------------------ 4

	static void content() throws Exception {
		String root = System.getProperty("dp.root", ".");
		File gameShell = new File(root, "src/main/java/jagex2/client/GameShell.java");
		String shell = new String(Files.readAllBytes(gameShell.toPath()), StandardCharsets.UTF_8);
		check(shell.contains("if (code == 37) {\n\t\t\tch = 1;") || shell.contains("if (code == 37) {\r\n\t\t\tch = 1;"),
			"GameShell.keyPressed: left arrow is 1, so A answering 1 is the left arrow");
		check(shell.contains("ch = code + 1008 - 112;"), "GameShell.keyPressed: F1 is 1008, as KeyRemappingPlugin.F1 says");

		File constants = new File(System.getProperty("dp.content", "../DeathPlateau-Content"),
			"scripts/general/configs/tabs.constant");
		if (!constants.exists()) {
			skip("no DeathPlateau-Content beside this repo: the tab numbers are not checked against it");
			return;
		}
		String tabs = new String(Files.readAllBytes(constants.toPath()), StandardCharsets.UTF_8);
		String[] names = { "tab_combat_options", "tab_skills", "tab_quest_journal", "tab_wornitems", "tab_prayer",
			"tab_magic", "tab_clan_chat", "tab_friends", "tab_ignore", "tab_game_options", "tab_emotes", "tab_musicplayer" };
		boolean all = true;
		String bad = "";
		for (int i = 0; i < names.length; i++) {
			java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\^" + names[i] + " = (\\d+)").matcher(tabs);
			if (!m.find() || Integer.parseInt(m.group(1)) != KeyRemappingPlugin.FKEY_TABS[i]) {
				all = false;
				bad += " F" + (i + 1) + "=" + names[i];
			}
		}
		check(all, "F1 to F12 are the content's combat, skills, quest, worn, prayer, magic, clan chat, friends,"
			+ " ignore, options, emotes and music tabs (tabs.constant)" + bad);
	}

	static Object plugin(PluginManager.Entry entry) throws Exception {
		java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
		field.setAccessible(true);
		return field.get(entry);
	}
}
