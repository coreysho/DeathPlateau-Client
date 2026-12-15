/*
 * Headless test for Chat colour.
 *
 * WHAT THIS GUARDS. A colour on the wrong kind of line - sent private messages in the received
 * colour, an examine in the game colour - looks like a setting that does nothing. A default that is
 * not what the game already draws means turning the plugin on repaints everybody's chatbox before
 * they have picked anything. A name coloured as somebody else's - a friend's colour on your own
 * name, the clan colour on a public line - is the separate-colours feature quietly not working.
 * And a colour that beats Chat notifications' highlight hides the one line the player asked to see.
 *
 * So the rules are fed straight to the plugin with stand-ins for who is a friend, every default is
 * checked against the colour Client.java's draw loop uses for that part, and where there is a
 * display a real Client is asked the colour of the lines in its chatbox.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import jagex2.client.Client;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginManager;
import jagex2.dash3d.ClientPlayer;

public class ChatColorTest {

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
		System.out.println("1. each kind of line");
		kinds();
		System.out.println();
		System.out.println("2. the names");
		names();
		System.out.println();
		System.out.println("3. the defaults are the game's");
		defaults();
		System.out.println();
		System.out.println("4. in a client");
		inAClient();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed");
		System.exit(0);
	}

	/** Friends: Alice. You: Lord Fooby. */
	static final class People implements ChatColorPlugin.People {
		public boolean isSelf(String name) {
			return ChatMatcher.sameName(name, ME);
		}

		public boolean isFriend(String name) {
			return ChatMatcher.sameName(name, "Alice");
		}
	}

	/** A plugin with a different colour in every setting, so a crossed wire shows. */
	static ChatColorPlugin painted() {
		ChatColorPlugin p = new ChatColorPlugin();
		p.people = new People();
		p.opaquePublicChat = "000001";
		p.opaquePrivateMessageSent = "000002";
		p.opaquePrivateMessageReceived = "000003";
		p.opaqueClanMessage = "000004";
		p.opaqueTradeRequest = "000005";
		p.opaqueDuelRequest = "000006";
		p.opaqueGameMessage = "000007";
		p.opaqueExamine = "000008";
		p.opaqueUsername = "000009";
		p.opaquePrivateUsernames = "00000A";
		p.opaqueClanChatChannelName = "00000B";
		p.opaqueClanChatUsernames = "00000C";
		p.opaquePublicFriendUsernames = "00000D";
		p.opaquePlayerUsername = "00000E";
		return p;
	}

	static int text(ChatColorPlugin p, int type) {
		return p.colour(type, false, Plugin.CHAT_TEXT, "Someone");
	}

	// ------------------------------------------------------------------ 1

	static void kinds() {
		ChatColorPlugin p = painted();
		check(text(p, 2) == 1 && text(p, 1) == 1, "public chat, ordinary and staff");
		check(text(p, 6) == 2, "a private message you sent");
		check(text(p, 3) == 3 && text(p, 7) == 3, "one you received, ordinary and staff");
		check(text(p, 5) == 3, "a friend logging in or out, in the received colour, as the game draws it");
		check(text(p, 11) == 4, "the clan channel");
		check(text(p, 4) == 5, "a trade request");
		check(text(p, 8) == 6, "a duel request");
		check(text(p, 0) == 7, "a game message");
		check(p.colour(0, true, Plugin.CHAT_TEXT, "") == 8, "an examine");
		check(p.colour(2, true, Plugin.CHAT_TEXT, "Someone") == 1, "the examine mark means nothing on a chat line");
		check(text(p, 9) == -1, "a kind the game does not have is left alone");
		p.opaqueGameMessage = "#00ff00";
		check(text(p, 0) == 0x00FF00, "a colour pasted with its # still reads");
		p.opaqueGameMessage = "nonsense";
		check(text(p, 0) == 0xFFFF00, "and a broken one is the client's yellow for 'set wrong', never a crash");
	}

	// ------------------------------------------------------------------ 2

	static int name(ChatColorPlugin p, int type, String who) {
		return p.colour(type, false, Plugin.CHAT_NAME, who);
	}

	static void names() {
		ChatColorPlugin p = painted();
		check(name(p, 2, "Someone") == 9, "a name in public chat: Usernames");
		check(name(p, 2, "Alice") == 13, "a friend's: Public friend usernames");
		check(name(p, 2, "@cr2@Lord_Fooby") == 14, "your own: Your username, icons and underscore and all");
		check(name(p, 1, "Someone") == 9, "staff public chat as public");
		check(name(p, 3, "Alice") == 10 && name(p, 7, "Someone") == 10 && name(p, 6, "Someone") == 10,
			"private chat, in and out, friend or not: Private chat usernames");
		check(name(p, 11, "Someone") == 12, "the clan channel: Clan chat usernames");
		check(name(p, 11, "Alice") == 12, "...a friend there too - Public friend usernames is for public chat");
		check(name(p, 11, ME) == 14, "your own name in the clan channel is still yours");
		check(p.colour(11, false, Plugin.CHAT_CHANNEL, "Someone") == 11, "a clan line's [channel]: Clan chat channel name");
		check(p.colour(2, false, Plugin.CHAT_CHANNEL, "Someone") == -1, "no other line has a channel");
		check(name(p, 4, "Someone") == -1 && name(p, 0, "") == -1, "a trade request and a game message have no name of their own to colour");
	}

	// ------------------------------------------------------------------ 3

	static void defaults() throws Exception {
		ChatColorPlugin p = new ChatColorPlugin();
		String root = System.getProperty("dp.root", ".");
		File file = new File(root, "src/main/java/jagex2/client/Client.java");
		if (!file.isFile()) {
			skip("no source tree at " + root);
			return;
		}
		String src = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
		int at = src.indexOf("public void drawChat()");
		int end = src.indexOf("public void drawMinimap()", at);
		String draw = at < 0 || end < 0 ? "" : src.substring(at, end);
		check(draw.length() > 0, "Client.drawChat is found");
		// The colour each kind of line is drawn in, as the draw loop passes it to chatColour.
		check(draw.indexOf("this.chatColour(var7, 255)") >= 0 && PluginConfig.parseColour(p.opaquePublicChat) == 255,
			"Public chat is 0000FF, the 255 the game draws it in");
		check(draw.indexOf("this.chatColour(var7, 8388608)") >= 0
			&& PluginConfig.parseColour(p.opaquePrivateMessageSent) == 8388608
			&& PluginConfig.parseColour(p.opaquePrivateMessageReceived) == 8388608,
			"private messages are 800000 both ways, the game's 8388608");
		check(draw.indexOf("this.chatColour(var7, 0x7F0000)") >= 0 && PluginConfig.parseColour(p.opaqueClanMessage) == 0x7F0000,
			"clan chat is 7F0000");
		check(draw.indexOf("this.chatColour(var7, 8388736)") >= 0 && PluginConfig.parseColour(p.opaqueTradeRequest) == 8388736,
			"trade requests are 800080, the game's 8388736");
		check(draw.indexOf("this.chatColour(var7, 8270336)") >= 0 && PluginConfig.parseColour(p.opaqueDuelRequest) == 8270336,
			"duel requests are 7E3200, the game's 8270336");
		check(draw.indexOf("this.drawGameMessage(var5, 4 + ts, var10, this.messageText[var7], this.chatColour(var7, 0))") >= 0
			&& PluginConfig.parseColour(p.opaqueGameMessage) == 0 && PluginConfig.parseColour(p.opaqueExamine) == 0,
			"game messages and examines are black");
		check(src.indexOf("return this.chatPartColour(line, jagex2.client.plugin.Plugin.CHAT_NAME, 0);") >= 0
			&& PluginConfig.parseColour(p.opaqueUsername) == 0 && PluginConfig.parseColour(p.opaquePrivateUsernames) == 0
			&& PluginConfig.parseColour(p.opaqueClanChatUsernames) == 0 && PluginConfig.parseColour(p.opaquePublicFriendUsernames) == 0
			&& PluginConfig.parseColour(p.opaquePlayerUsername) == 0,
			"names are black");
		check(src.indexOf("return this.chatPartColour(line, jagex2.client.plugin.Plugin.CHAT_CHANNEL, 255);") >= 0
			&& PluginConfig.parseColour(p.opaqueClanChatChannelName) == 255,
			"a clan line's channel is blue");
		int names = count(draw, "this.chatNameColour(var7)");
		check(names == 5, "every name the draw loop writes asks for its colour: public, From and its name, To, clan (" + names + ")");
		check(count(draw, "this.chatChannelColour(var7)") == 1, "and the clan channel asks for its own");
	}

	static int count(String text, String what) {
		int n = 0;
		for (int i = text.indexOf(what); i >= 0; i = text.indexOf(what, i + 1)) {
			n++;
		}
		return n;
	}

	// ------------------------------------------------------------------ 4

	static int call(Client client, String method, int line, int normal) throws Exception {
		if (normal == Integer.MIN_VALUE) {
			java.lang.reflect.Method m = Client.class.getDeclaredMethod(method, int.class);
			m.setAccessible(true);
			return (Integer) m.invoke(client, line);
		}
		java.lang.reflect.Method m = Client.class.getDeclaredMethod(method, int.class, int.class);
		m.setAccessible(true);
		return (Integer) m.invoke(client, line, normal);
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
		PluginManager.Entry notifications = null;
		boolean startedOn = false;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("chat-color")) {
				entry = e;
				startedOn = e.isEnabled();
			}
			if (e.key.equals("chat-notifications")) {
				notifications = e;
			}
			if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
		check(entry != null, "the plugin is built in");
		if (entry == null || notifications == null) {
			return;
		}
		check(!startedOn, "and starts switched off");
		java.lang.reflect.Field pf = PluginManager.Entry.class.getDeclaredField("plugin");
		pf.setAccessible(true);
		ChatColorPlugin p = (ChatColorPlugin) pf.get(entry);
		// A font with widths, so a long line wraps onto several as it does in game (with no font at
		// all the client keeps every message on one line, and nothing below it ever moves).
		jagex2.graphics.PixFont font = new jagex2.graphics.PixFont() {
		};
		java.util.Arrays.fill(font.charAdvance, 6);
		client.fontPlain12 = font;

		client.addMessage("Someone", "public words", 2);
		java.lang.reflect.Method examine = Client.class.getDeclaredMethod("addExamineMessage", String.class);
		examine.setAccessible(true);
		examine.invoke(client, "A razor sharp sword.");
		client.addMessage("", "You catch a shrimp.", 0);
		java.lang.reflect.Method clan = Client.class.getDeclaredMethod("addClanMessage", String.class, String.class, String.class);
		clan.setAccessible(true);
		clan.invoke(client, "Death Plateau", "Clanmate", "clan words");
		// lines now: 0 clan, 1 game, 2 examine, 3 public
		check(call(client, "chatColour", 3, 255) == 255 && call(client, "chatNameColour", 3, Integer.MIN_VALUE) == 0,
			"the plugin off, the client's own colours");

		manager.setEnabled(entry, true);
		// TWO FRAMES FIRST, WITH NO COLOUR CHANGED. The manager's first frame rewraps the chat for
		// the timestamps (watchChatTimestamps), and a rewrap redraws the chatbox too - so a colour
		// changed on that frame was "redrawn" whether the plugin asked or not, and a plugin that
		// never redrew passed the check below every night from 9 to 15 December.
		manager.onClientTick(1);
		client.redrawChatback = false;
		manager.onClientTick(2);
		check(!client.redrawChatback, "on, with no colour changed: the chatbox is left alone");
		p.opaquePublicChat = "00AA00";
		p.opaqueUsername = "AA00AA";
		p.opaqueExamine = "0000AA";
		p.opaqueGameMessage = "AA0000";
		p.opaqueClanChatChannelName = "00AAAA";
		client.redrawChatback = false;
		manager.onClientTick(3);
		check(client.redrawChatback, "a colour changed redraws the chatbox, which the client keeps between frames");
		client.redrawChatback = false;
		manager.onClientTick(4);
		check(!client.redrawChatback, "...once, not every frame");
		check(call(client, "chatColour", 3, 255) == 0x00AA00, "a public line's words in Public chat, lines already there included");
		check(call(client, "chatNameColour", 3, Integer.MIN_VALUE) == 0xAA00AA, "its name in Usernames");
		check(call(client, "chatColour", 2, 0) == 0x0000AA, "an examine the client wrote, in Examine");
		check(call(client, "chatColour", 1, 0) == 0xAA0000, "a game message in Game message");
		check(call(client, "chatChannelColour", 0, Integer.MIN_VALUE) == 0x00AAAA, "the clan line's [channel]");

		// An examine stays one as the lines move.
		client.addMessage("Someone", "this is a long message that will need more than one line of the chatbox to show all of it", 2);
		int moved = -1;
		for (int i = 0; i < 100; i++) {
			if ("A razor sharp sword.".equals(client.messageText[i])) {
				moved = i;
			}
		}
		check(moved > 2 && call(client, "chatColour", moved, 0) == 0x0000AA && call(client, "chatColour", moved - 1, 0) != 0x0000AA,
			"an examine is still one, and only it, after a long line pushes it up (now line " + moved + ")");
		// and through a Chat commands rewrite of a line above it, which moves the lines below
		java.lang.reflect.Field ids = Client.class.getDeclaredField("messageId");
		ids.setAccessible(true);
		int publicId = ((int[]) ids.get(client))[0];
		int before = moved;
		client.replaceMessage(publicId, "short now");
		moved = -1;
		for (int i = 0; i < 100; i++) {
			if ("A razor sharp sword.".equals(client.messageText[i])) {
				moved = i;
			}
		}
		check(moved >= 0 && moved < before && call(client, "chatColour", moved, 0) == 0x0000AA
			&& call(client, "chatColour", moved - 1, 0) != 0x0000AA,
			"and after a line above it is rewritten shorter, which moves it down the buffer (line " + before + " to " + moved + ")");

		manager.setEnabled(notifications, true);
		ChatNotificationsPlugin n = (ChatNotificationsPlugin) pf.get(notifications);
		client.addMessage("Someone", "hi lord fooby", 2);
		check(call(client, "chatColour", 0, 255) == PluginConfig.parseColour(n.highlightColour),
			"Chat notifications' highlight wins over the public colour");
		manager.setEnabled(notifications, false);

		client.redrawChatback = false;
		manager.setEnabled(entry, false);
		check(client.redrawChatback, "turning it off redraws the chatbox");
		check(call(client, "chatColour", 3, 255) == 255, "and the colours are the client's again");
	}
}
