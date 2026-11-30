/*
 * Headless test for Chat history.
 *
 * WHAT THIS GUARDS. A history that keeps the wrong kinds fills the chatbox with stale game lines at
 * every login; one that keeps too few, or puts its lines back as new messages, either loses the
 * conversation or has every other plugin answer it a second time - Chat commands looking somebody
 * up again, Chat notifications notifying again. Tab that skips a contact or never wraps is a
 * private message to the wrong person. A Clear history that misses a kind, or takes another
 * button's lines with it, is a button that lies about what it did. And a row that can be the left
 * click is a chat button that wipes the chatbox when you only meant to switch tab.
 *
 * So the rules are fed straight to the plugin, the content's welcome line is read from the
 * content, and where there is a display a real Client takes the lines through addMessage, logs
 * out, takes the welcome line, and is clicked.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.event.ChatMenuOpening;
import jagex2.client.plugin.event.ChatMenuOptionClicked;
import jagex2.dash3d.ClientPlayer;
import jagex2.jstring.JString;

public class ChatHistoryTest {

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String why) {
		System.out.println("  SKIP  " + why);
	}

	static final String ME = "Lord Fooby";

	public static void main(String[] args) throws Exception {
		System.out.println("1. what is kept");
		kept();
		System.out.println();
		System.out.println("2. Tab");
		tab();
		System.out.println();
		System.out.println("3. Clear history and Copy to clipboard");
		clearing();
		System.out.println();
		System.out.println("4. where the rules come from");
		sources();
		System.out.println();
		System.out.println("5. in a client");
		inAClient();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed");
		System.exit(0);
	}

	// ------------------------------------------------------------------ 1

	static void kept() {
		check(ChatHistoryPlugin.kept(2) && ChatHistoryPlugin.kept(1), "public chat is kept, staff and ordinary");
		check(ChatHistoryPlugin.kept(3) && ChatHistoryPlugin.kept(7) && ChatHistoryPlugin.kept(6),
			"private messages in (both) and out are kept");
		check(ChatHistoryPlugin.kept(11), "the clan channel is kept");
		check(!ChatHistoryPlugin.kept(0), "a game message is not - RuneLite keeps none");
		check(!ChatHistoryPlugin.kept(4) && !ChatHistoryPlugin.kept(8), "nor a trade or duel request");
		check(!ChatHistoryPlugin.kept(5), "nor a friend logging in or out");

		ChatHistoryPlugin p = new ChatHistoryPlugin();
		for (int i = 0; i < 105; i++) {
			p.remember("Someone", "line " + i, 2, "");
		}
		List<ChatHistoryPlugin.Line> lines = p.kept();
		check(lines.size() == ChatHistoryPlugin.CAPACITY && ChatHistoryPlugin.CAPACITY == 100,
			"a hundred are kept, RuneLite's queue (" + lines.size() + ")");
		check("line 5".equals(lines.get(0).text) && "line 104".equals(lines.get(99).text),
			"the oldest go first, and the order is kept");
		p.remember("", "You catch a shrimp.", 0, "");
		check(p.kept().size() == 100 && "line 104".equals(p.kept().get(99).text), "a game message is not remembered");
		p.remember("@cr2@Clanmate", "hi all", 11, "Death Plateau");
		ChatHistoryPlugin.Line clan = p.kept().get(99);
		check(clan.type == 11 && "Death Plateau".equals(clan.channel) && "@cr2@Clanmate".equals(clan.sender),
			"a clan line keeps its channel and its sender's icons");

		check(ChatHistoryPlugin.isWelcome(0, "Welcome to Death Plateau."), "the welcome line is recognised");
		check(!ChatHistoryPlugin.isWelcome(2, "Welcome to Death Plateau."), "...only as a game message, not somebody typing it");
		check(!ChatHistoryPlugin.isWelcome(0, "Welcome to the Heroes' Guild!"), "...and not any welcome");
	}

	// ------------------------------------------------------------------ 2

	static void tab() {
		ChatHistoryPlugin p = new ChatHistoryPlugin();
		check(p.previousFriend("anyone") == null, "no contacts, nowhere to go");
		p.remember("Alice", "hi", 3, "");
		p.remember("Bob", "hey", 6, "");
		p.remember("@cr1@Carol_Ann", "yo", 7, "");
		check(p.contacts().equals(java.util.Arrays.asList("Alice", "Bob", "Carol Ann")),
			"contacts are the people you swapped private messages with, as the chatbox names them (" + p.contacts() + ")");
		check("Bob".equals(p.previousFriend("Carol Ann")), "Tab goes back from the newest to the one before");
		check("Alice".equals(p.previousFriend("bob")), "...in any case");
		check("Carol Ann".equals(p.previousFriend("Alice")), "...and wraps from the oldest to the newest");
		check("Carol Ann".equals(p.previousFriend("Stranger")), "someone not in the list goes to the newest");
		p.remember("Alice", "again", 3, "");
		check(p.contacts().equals(java.util.Arrays.asList("Bob", "Carol Ann", "Alice")), "a contact again moves to the newest end");
		p.remember("Someone", "public", 2, "");
		check(!p.contacts().contains("Someone"), "public chat does not make a contact");
		for (int i = 0; i < 6; i++) {
			p.remember("Friend" + i, "x", 3, "");
		}
		check(p.contacts().size() == ChatHistoryPlugin.FRIENDS_MAX && ChatHistoryPlugin.FRIENDS_MAX == 5
			&& p.contacts().get(4).equals("Friend5") && !p.contacts().contains("Alice"),
			"five contacts at most, the oldest dropped (" + p.contacts() + ")");
	}

	// ------------------------------------------------------------------ 3

	static void clearing() {
		check(ChatHistoryPlugin.TAB_TYPES.length == ChatMenuOpening.TAB_NAMES.length, "a list of kinds for every button");
		ChatHistoryPlugin p = new ChatHistoryPlugin();
		p.remember("Someone", "public", 2, "");
		p.remember("Alice", "private", 3, "");
		p.remember("Clanmate", "clan", 11, "Chan");
		p.clear(2);
		check(p.kept().size() == 2 && p.kept().get(0).type == 3, "Public's Clear history forgets public chat and nothing else");
		check(p.contacts().size() == 1, "...and leaves the private contacts alone");
		p.clear(3);
		check(p.kept().size() == 1 && p.kept().get(0).type == 11, "Private's forgets private messages");
		check(p.contacts().isEmpty(), "...and the contacts, as RuneLite's");
		p.remember("Bob", "private", 6, "");
		p.clear(4);
		check(p.kept().size() == 1 && p.kept().get(0).type == 6 && p.contacts().size() == 1, "Clan's forgets the clan channel only");
		p.clear(0);
		check(p.kept().isEmpty() && p.contacts().isEmpty(), "All's forgets everything");

		check(contains(ChatHistoryPlugin.TAB_TYPES[1], 0) && ChatHistoryPlugin.TAB_TYPES[1].length == 1, "Game clears game messages");
		check(contains(ChatHistoryPlugin.TAB_TYPES[3], 5), "Private clears the logged-in / logged-out notices, which it shows");
		check(contains(ChatHistoryPlugin.TAB_TYPES[5], 4) && contains(ChatHistoryPlugin.TAB_TYPES[5], 8), "Trade clears trade and duel requests");
		boolean all = true;
		for (int tab = 1; tab < ChatHistoryPlugin.TAB_TYPES.length; tab++) {
			for (int t : ChatHistoryPlugin.TAB_TYPES[tab]) {
				all &= contains(ChatHistoryPlugin.TAB_TYPES[0], t);
			}
		}
		check(all, "and All clears every kind any button does");

		check("Lord Fooby received Abyssal whip.".equals(ChatHistoryPlugin.copyText("@dbl@Lord Fooby@bla@ received @dre@Abyssal whip@bla@.")),
			"a copied line has no colour tags");
		check("hi there".equals(ChatHistoryPlugin.copyText("@cr1@hi there")), "...nor icons");

		ChatHistoryPlugin q = new ChatHistoryPlugin();
		ChatMenuOpening line = new ChatMenuOpening(-1, 5, 2, "Someone", "hello");
		q.onChatMenuOpening(line);
		check(line.options().equals(java.util.Arrays.asList(ChatHistoryPlugin.COPY)), "a chat line offers Copy to clipboard");
		ChatMenuOpening button = new ChatMenuOpening(2, 0, -1, "", "");
		q.onChatMenuOpening(button);
		check(button.options().equals(java.util.Arrays.asList(ChatHistoryPlugin.CLEAR)), "a button offers Clear history");
		q.copyToClipboard = false;
		q.clearHistory = false;
		line = new ChatMenuOpening(-1, 5, 2, "Someone", "hello");
		button = new ChatMenuOpening(2, 0, -1, "", "");
		q.onChatMenuOpening(line);
		q.onChatMenuOpening(button);
		check(line.options().isEmpty() && button.options().isEmpty(), "each switched off, neither is offered");
	}

	static boolean contains(int[] types, int type) {
		for (int t : types) {
			if (t == type) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ 4

	static void sources() throws Exception {
		String named = System.getProperty("dp.content", "");
		String root = System.getProperty("dp.root", ".");
		File content = named.length() > 0 ? new File(named) : new File(new File(root).getAbsoluteFile().getParentFile(), "DeathPlateau-Content");
		File login = new File(content, "scripts/login_logout/scripts/login.rs2");
		if (!login.isFile()) {
			skip("no content repo at " + content + ", so the welcome line cannot be checked");
		} else {
			String text = new String(Files.readAllBytes(login.toPath()), StandardCharsets.UTF_8);
			check(text.indexOf("mes(\"" + ChatHistoryPlugin.WELCOME) >= 0,
				"login.rs2 says \"" + ChatHistoryPlugin.WELCOME + "...\" at every login");
		}
		File client = new File(root, "src/main/java/jagex2/client/Client.java");
		if (!client.isFile()) {
			skip("no source tree at " + root);
			return;
		}
		String text = new String(Files.readAllBytes(client.toPath()), StandardCharsets.UTF_8);
		check(text.indexOf("BAR_LABELS = { \"All\", \"Game\", \"Public\", \"Private\", \"Clan\", \"Trade\" }") >= 0,
			"the buttons under the chatbox are All, Game, Public, Private, Clan, Trade, as ChatMenuOpening names them");
		check(text.indexOf("key == 9 && this.hasLastPmFrom") >= 0, "Tab is key 9 to the client, as its own Tab reply reads it");
	}

	// ------------------------------------------------------------------ 5

	static final class Clip implements ChatHistoryPlugin.Clipboard {
		final List<String> copied = new ArrayList<String>();

		public boolean copy(String text) {
			this.copied.add(text);
			return true;
		}
	}

	static Object call(Client client, String name, Class<?>[] types, Object... args) throws Exception {
		java.lang.reflect.Method m = Client.class.getDeclaredMethod(name, types);
		m.setAccessible(true);
		return m.invoke(client, args);
	}

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = ME;
		PluginManager manager = new PluginManager(client, null, null, null);
		client.plugins = manager;
		manager.reload();
		PluginManager.Entry entry = null;
		boolean startedOn = false;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("chat-history")) {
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
		manager.setEnabled(entry, true);
		java.lang.reflect.Field pf = PluginManager.Entry.class.getDeclaredField("plugin");
		pf.setAccessible(true);
		ChatHistoryPlugin p = (ChatHistoryPlugin) pf.get(entry);
		Clip clip = new Clip();
		// A font with widths, so a long line wraps onto several as it does in game (with no font at
		// all the client keeps every message on one line).
		jagex2.graphics.PixFont font = new jagex2.graphics.PixFont() {
		};
		java.util.Arrays.fill(font.charAdvance, 6);
		client.fontPlain12 = font;
		p.clipboard = clip;

		// ---- across a login
		client.addMessage("Someone", "hello there", 2);
		client.addMessage("Alice", "psst", 3);
		client.addMessage("", "You catch a shrimp.", 0);
		client.addMessage(ME, "to alice", 6);
		java.lang.reflect.Method clan = Client.class.getDeclaredMethod("addClanMessage", String.class, String.class, String.class);
		clan.setAccessible(true);
		clan.invoke(client, "Death Plateau", "@cr2@Clanmate", "clan words");
		check(p.kept().size() == 4, "four of the five are kept: the game message is not (" + p.kept().size() + ")");
		for (int i = 0; i < 100; i++) {
			client.messageText[i] = null;                // what a login does (Client.login)
		}
		client.addMessage("", "Welcome to Death Plateau.", 0);
		check("Welcome to Death Plateau.".equals(client.messageText[4]), "the welcome line comes first");
		check("hello there".equals(client.messageText[3]) && "psst".equals(client.messageText[2])
			&& "to alice".equals(client.messageText[1]) && "clan words".equals(client.messageText[0]),
			"then the four kept lines, after it and in order");
		check(client.messageType[2] == 3 && client.messageType[1] == 6, "each with its own type");
		check("Death Plateau".equals(client.messageChannelOf(lastId(client))),
			"the clan line keeps its channel");
		check(client.messageText[5] == null, "and the game message is not back");
		check(p.kept().size() == 4, "putting them back is not news: they are not kept a second time (" + p.kept().size() + ")");

		p.retainChatHistory = false;
		for (int i = 0; i < 100; i++) {
			client.messageText[i] = null;
		}
		client.addMessage("", "Welcome to Death Plateau.", 0);
		check(client.messageText[1] == null, "Retain chat history off: nothing comes back");
		p.retainChatHistory = true;

		// ---- Copy to clipboard, on a chat line
		for (int i = 0; i < 100; i++) {
			client.messageText[i] = null;
		}
		client.addMessage("", "@dre@Rune@bla@ scimitar is shown here.", 0);
		client.chatPublicMode = 2;                         // public chat Off: the next line is not drawn
		client.addMessage("Hidden", "you cannot see me", 2);
		client.menuSize = 1;
		client.menuAction[0] = 1016;
		client.menuOption[0] = "Cancel";
		int y = 110 - 7 + 4 - 3;                           // inside the bottom row (Client.handleChatMouseInput)
		client.handleChatMouseInput(20, y);
		check(client.menuSize == 2 && "Copy to clipboard".equals(client.menuOption[1]) && client.menuAction[1] == Client.PLUGIN_CHAT_ACTION,
			"the bottom row has Copy to clipboard (" + client.menuSize + ")");
		client.useMenuOption(1);
		check(clip.copied.size() == 1 && "Rune scimitar is shown here.".equals(clip.copied.get(0)),
			"and it copies the line under the cursor, not the hidden one in front of it, without tags (" + clip.copied + ")");
		// a hidden line older than all that is shown, under an empty row: nothing to copy there
		for (int i = 0; i < 100; i++) {
			client.messageText[i] = null;
		}
		client.addMessage("Hidden", "you cannot see me", 2);
		client.addMessage("", "the only line shown", 0);
		client.menuSize = 1;
		client.handleChatMouseInput(20, y - 14);
		check(client.menuSize == 1, "the empty row above the chat offers nothing - not the hidden line behind it");
		client.chatPublicMode = 0;

		// a left click is never the row
		client.menuSize = 1;
		client.handleChatMouseInput(20, y);
		client.mouseClickButton = 1;
		client.mouseClickX = 30;
		client.mouseClickY = 400;
		client.handleMouseInput();
		check(clip.copied.size() == 1, "a left click on a chat line does not copy it");
		boolean threw = false;
		try {
			client.drawTooltip();
		} catch (Throwable error) {
			threw = true;
		}
		check(!threw, "and the hover text does not offer the row as the left click");
		client.mouseClickButton = 0;

		// a long line comes back whole
		String longLine = "this is a long message that will need more than one line of the chatbox to show all of it, so it wraps";
		client.addMessage("Someone", longLine, 2);
		check(client.messageText[1] != null && longLine.startsWith(client.messageText[1]) && client.messageText[1].length() < longLine.length()
			&& client.messageText[0] != null && longLine.endsWith(client.messageText[0]), "a long line wraps onto two");
		client.menuSize = 1;
		client.handleChatMouseInput(20, y);
		int row = -1;
		for (int i = 0; i < client.menuSize; i++) {
			if (client.menuAction[i] == Client.PLUGIN_CHAT_ACTION) {
				row = i;
			}
		}
		check(row > 0 && client.menuSize > 2, "on somebody's line it goes with the line's own rows (" + row + " of " + client.menuSize + ")");
		client.useMenuOption(row);
		check(longLine.equals(clip.copied.get(clip.copied.size() - 1)), "a wrapped line is copied whole (" + clip.copied.get(clip.copied.size() - 1) + ")");

		// ---- Clear history, on a button
		for (int i = 0; i < 100; i++) {
			client.messageText[i] = null;
		}
		client.addMessage("Someone", "public one", 2);
		client.addMessage("", "a game line", 0);
		client.addMessage("Alice", "a private one", 3);
		client.menuSize = 1;
		call(client, "addPluginChatTabOptions", new Class<?>[] { int.class }, 2);
		check(client.menuSize == 2 && "@yel@Public:@whi@ Clear history".equals(client.menuOption[1]),
			"the Public button has \"Public: Clear history\", as RuneLite writes it (" + client.menuOption[1] + ")");
		client.mouseClickButton = 1;
		client.handleMouseInput();
		client.mouseClickButton = 0;
		check("public one".equals(client.messageText[2]), "a left click on the button clears nothing");
		// A right click: the menu opens in the chatbox, just above the button, and stays open while
		// the pointer goes up to it - the button is below the chatbox, where no menu can be drawn.
		client.fontBold12 = new jagex2.graphics.PixFont() {
		};
		client.mouseClickX = client.mouseX = 5 + 2 * 66 + 28;
		client.mouseClickY = client.mouseY = 498;
		client.showContextMenu();
		java.lang.reflect.Field area = Client.class.getDeclaredField("menuArea");
		area.setAccessible(true);
		java.lang.reflect.Field menuY = Client.class.getDeclaredField("menuY");
		menuY.setAccessible(true);
		java.lang.reflect.Field menuH = Client.class.getDeclaredField("menuHeight");
		menuH.setAccessible(true);
		check(client.menuVisible && area.getInt(client) == 2 && menuY.getInt(client) + 2 * 15 + 22 <= 129,
			"a right click on the button opens its menu inside the chatbox");
		client.handleMouseInput();
		check(client.menuVisible, "which does not close under the pointer still on the button");
		client.mouseY = 498 - 60;
		client.handleMouseInput();
		check(client.menuVisible, "nor on the way up to it");
		client.mouseX = 700;
		client.handleMouseInput();
		check(!client.menuVisible, "and closes when the pointer goes away, as any menu does");
		client.useMenuOption(1);
		check("a private one".equals(client.messageText[0]) && "a game line".equals(client.messageText[1]) && client.messageText[2] == null,
			"choosing it takes the public line out and leaves the others");
		boolean publicLeft = false;
		boolean privateLeft = false;
		for (ChatHistoryPlugin.Line l : p.kept()) {
			publicLeft |= l.type == 2 || l.type == 1;
			privateLeft |= l.type == 3;
		}
		check(!publicLeft && privateLeft, "and forgets public chat from the history, and only that");
		client.menuSize = 1;
		call(client, "addPluginChatTabOptions", new Class<?>[] { int.class }, 0);
		check(client.menuSize == 2 && "Clear history".equals(client.menuOption[1]), "All's row has no button name in front");
		client.useMenuOption(1);
		check(client.messageText[0] == null && p.kept().isEmpty(), "and clears the lot");

		// ---- Tab
		p.remember("Alice", "a", 3, "");
		p.remember("Bob", "b", 3, "");
		client.showSocialInput = true;
		client.socialInputType = 3;
		client.socialName37 = JString.toBase37("bob");
		client.socialInput = "half typed";
		check(manager.onKeyPressed(9), "Tab while typing a private message is taken by the plugin");
		check(JString.toBase37("alice") == client.socialName37, "and the message now goes to the contact before");
		check("half typed".equals(client.socialInput), "with what was typed kept");
		check("Enter message to send to Alice".equals(client.socialMessage), "and the prompt says who (" + client.socialMessage + ")");
		manager.onKeyPressed(9);
		check(JString.toBase37("bob") == client.socialName37, "and again wraps to the newest");
		client.showSocialInput = false;
		check(!manager.onKeyPressed(9), "with no private message open, Tab is left to the client");
		client.showSocialInput = true;
		p.pmTargetCycling = false;
		check(!manager.onKeyPressed(9), "PM target cycling off, Tab is left alone");
		client.showSocialInput = false;

		manager.setEnabled(entry, false);
		for (int i = 0; i < 100; i++) {
			client.messageText[i] = null;
		}
		client.addMessage("", "a game line", 0);
		client.menuSize = 1;
		client.handleChatMouseInput(20, y);
		check(client.menuSize == 1, "the plugin off, a chat line has no row of its own");
		check(p.kept().isEmpty(), "and turning it off forgets the history");
	}

	static int lastId(Client client) throws Exception {
		java.lang.reflect.Field f = Client.class.getDeclaredField("messageId");
		f.setAccessible(true);
		return ((int[]) f.get(client))[0];
	}
}
