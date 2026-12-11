/*
 * Headless test for Chat notifications.
 *
 * WHAT THIS GUARDS. A highlighter that matches too much is a chatbox in red; one that matches too
 * little is a feature that silently does nothing, and nobody files a bug about a mention they
 * never noticed. The word list has RuneLite's rules - whole words, any case, * for anything - and
 * a name has three spellings (spaces, underscores, a pasted non-breaking space), and every one of
 * those is a regex detail that goes wrong without failing.
 *
 * So the matching lives in ChatMatcher with no client under it and is fed lines here. The line
 * formats it relies on - the trade and duel request text, the broadcast labels - are checked
 * against the client and the content they come from, so a reworded broadcast shows up as a red
 * check rather than as notifications that stopped. Where there is a display, a real Client takes
 * the lines through addMessage, and the colour is checked on the chat buffer itself.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.regex.Pattern;

import jagex2.client.Client;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginManager;
import jagex2.dash3d.ClientPlayer;

public class ChatNotificationsTest {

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
		System.out.println("1. words");
		words();
		System.out.println();
		System.out.println("2. your name");
		names();
		System.out.println();
		System.out.println("3. which line is which");
		kinds();
		System.out.println();
		System.out.println("4. what is highlighted");
		highlights();
		System.out.println();
		System.out.println("5. what notifies");
		notifications();
		System.out.println();
		System.out.println("6. the formats, where they come from");
		sources();
		System.out.println();
		System.out.println("7. in a client");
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

	static boolean finds(String words, String line) {
		return ChatMatcher.finds(ChatMatcher.wordsPattern(words), line);
	}

	static void words() {
		check(ChatMatcher.splitList(" whip, ,Party HAT ,").equals(Arrays.asList("whip", "Party HAT")),
			"the setting is split on commas and trimmed, the empty ones dropped");
		check(ChatMatcher.wordsPattern("") == null && ChatMatcher.wordsPattern(" , ") == null,
			"no words, no pattern - and nothing highlighted");
		check(finds("whip", "selling a whip cheap"), "a word");
		check(finds("whip", "WHIP for sale"), "in any case");
		check(!finds("whip", "whipped cream"), "a whole word, not part of one");
		check(!finds("whip", "a bullwhip"), "from its start, too");
		check(finds("whip, dds", "buying dds"), "any word of the list");
		check(finds("party*", "partyhat for sale"), "* at the end matches the rest of a word");
		check(finds("*hat", "blue partyhat"), "* at the front");
		check(finds("d*s", "buying dds now"), "* in the middle");
		check(finds("party*", "a third party"), "* can match nothing, so party* still finds party");
		check(!finds("party*", "thirdparty hats"), "but the start still has to be the start of a word");
		check(finds("gz!", "gz! on 99"), "a word ending in punctuation, which \\b alone would refuse");
		check(finds("<3", "<3 thanks"), "and one starting with it");
		check(finds("a.b", "the a.b plan") && !finds("a.b", "the axb plan"),
			"the rest of a word is literal: a dot is a dot");
		check(finds("rune", "@dre@Rune@bla@ scimitar"), "colour tags are not part of the words");
		check(!finds("red", "@red@Abyssal whip"), "and a colour word is not found inside a colour tag");
	}

	// ------------------------------------------------------------------ 2

	static boolean named(String name, String line) {
		return ChatMatcher.finds(ChatMatcher.namePattern(name), line);
	}

	static void names() {
		check(named(ME, "hi Lord Fooby"), "your name");
		check(named(ME, "lord fooby u there"), "in any case");
		check(named(ME, "add lord_fooby"), "with an underscore for the space");
		check(named(ME, "hello Lord\u00A0Fooby"), "or a non-breaking space");
		check(named("lord_fooby", "hi Lord Fooby"), "and the other way round, when the name itself has the underscore");
		check(!named(ME, "Lord Foobyx"), "not the front of a longer name");
		check(!named(ME, "xLord Fooby"), "nor the end of one");
		check(!named(ME, "Lord said Fooby"), "the words together, in order");
		check(named(ME, "@dbl@Lord Fooby@bla@ received a whip"), "through a broadcast's colour tags");
		check(ChatMatcher.namePattern("") == null && ChatMatcher.namePattern("   ") == null,
			"no name yet, no pattern");
		check(ChatMatcher.sameName("@cr2@Lord_Fooby", "lord fooby"), "the same name with a crown and an underscore");
		check(!ChatMatcher.sameName("Lord Foo", ME), "a different name is not");
		check(!ChatMatcher.sameName("", ""), "nobody is not you");
		check(ChatMatcher.displayName("@cr1@lord_fooby").equals("lord fooby"), "a name as the chatbox shows it");
	}

	// ------------------------------------------------------------------ 3

	static final String NEWS = "@sh1@@or1@Rare drop!@sh0@@bla@ @cr3@@dbl@Lord Fooby@bla@ received @dre@Abyssal whip@bla@.";
	static final String MILESTONE = "@sh1@@gre@[Milestone]@sh0@@bla@ @cr3@@dbl@Someone@bla@ has reached level @dre@99 Fishing@bla@.";
	static final String ANNOUNCE = "@sh1@@red@[Announcement]@sh0@@bla@ @cr7@@dbl@Owner@bla@: Server restart in 5 minutes.";
	static final String YELL = "@sh1@@cya@[Yell]@sh0@@bla@ @cr3@@dbl@Someone@bla@: anyone selling a whip?";

	static void kinds() {
		check(ChatMatcher.isTradeRequest("wishes to trade with you.", 4), "a trade request");
		check(!ChatMatcher.isTradeRequest("wishes to trade with you.", 2), "...only as a trade request line, not somebody typing it");
		check(ChatMatcher.isDuelRequest("wishes to duel with you.", 8), "a duel request");
		check(!ChatMatcher.isDuelRequest("wishes to trade with you.", 8), "...not a trade one on the same type");
		check(ChatMatcher.isBroadcast(NEWS, 0), "a rare drop is a broadcast");
		check(ChatMatcher.isBroadcast(MILESTONE, 0), "a milestone");
		check(ChatMatcher.isBroadcast(ANNOUNCE, 0), "a staff announcement");
		check(!ChatMatcher.isBroadcast(YELL, 0), "a yell is a player talking, not a broadcast");
		check(!ChatMatcher.isBroadcast("You catch a shrimp.", 0), "an ordinary game message is not");
		check(!ChatMatcher.isBroadcast("@dre@@bla@Your loot is worth 1,234 coins.", 0),
			"nor one that opens with colour tags but no shadow");
		check(!ChatMatcher.isBroadcast(NEWS, 2), "and a player typing one is not");
		check(ChatMatcher.strip(NEWS).equals("Rare drop! Lord Fooby received Abyssal whip."), "a broadcast read without its tags");
	}

	// ------------------------------------------------------------------ 4

	static ChatNotificationsPlugin plugin() {
		return new ChatNotificationsPlugin();
	}

	static void highlights() {
		ChatNotificationsPlugin p = plugin();
		check(p.highlights(ME, "Someone", "hi lord fooby", 2), "your name in somebody's public chat");
		check(p.highlights(ME, "", NEWS, 0), "your name in a game message");
		check(!p.highlights(ME, "Someone", "hi there", 2), "a line without it");
		check(!p.highlights(ME, "@cr1@Lord_Fooby", "this is Lord Fooby speaking", 2), "your own public line, never");
		check(!p.highlights(ME, ME, "lord fooby", 6), "nor a private message you sent");
		check(!p.highlights(ME, "@cr2@lord fooby", "hi lord fooby", 11), "nor your own line in a clan");
		check(p.highlights(ME, "Someone", "lord fooby?", 3), "but a private message to you, yes");
		p.highlightOwnName = false;
		check(!p.highlights(ME, "Someone", "hi lord fooby", 2), "own name off: your name is not highlighted");
		p.highlightWordsString = "whip";
		check(p.highlights(ME, "Someone", "selling whip", 2), "a word is, from anyone");
		check(p.highlights(ME, "", YELL, 0), "including a yell");
		check(!p.highlights(ME, ME, "selling whip", 2), "except yourself");
		p.highlightWordsString = "dds";
		check(!p.highlights(ME, "Someone", "selling whip", 2), "the word list is read again when it changes");
	}

	// ------------------------------------------------------------------ 5

	static void notifications() {
		ChatNotificationsPlugin p = plugin();
		check(p.notification(ME, "bob_the_great", "wishes to trade with you.", 4) == null, "nothing by default, as RuneLite");
		p.notifyOnTrade = true;
		String trade = p.notification(ME, "bob_the_great", "wishes to trade with you.", 4);
		check("bob the great wishes to trade with you.".equals(trade), "a trade request: who, and what (" + trade + ")");
		check(p.notification(ME, "bob", "wishes to duel with you.", 8) == null, "trade on does not mean duel on");
		p.notifyOnDuel = true;
		check("bob wishes to duel with you.".equals(p.notification(ME, "bob", "wishes to duel with you.", 8)), "a duel request");
		p.notifyOnBroadcast = true;
		String news = p.notification(ME, "", NEWS, 0);
		check("Rare drop! Lord Fooby received Abyssal whip.".equals(news), "a broadcast, read without its tags (" + news + ")");
		check(p.notification(ME, "", YELL, 0) == null, "a yell is not a broadcast");
		check(p.notification(ME, "Someone", "hello", 3) == null, "a private message is off by default");
		p.notifyOnPM = true;
		check("Someone: hello".equals(p.notification(ME, "@cr1@Someone", "hello", 3)), "and on, says who and what");
		check(p.notification(ME, ME, "hello", 6) == null, "never for one you sent");

		ChatNotificationsPlugin q = plugin();
		q.notifyOnOwnName = true;
		check("Someone: hi lord fooby".equals(q.notification(ME, "Someone", "hi lord fooby", 2)), "your name in public chat");
		check(q.notification(ME, "", "Lord Fooby has logged in.", 5) == null
			&& q.notification(ME, "", NEWS, 0) == null,
			"but not in a game line - RuneLite's own-name notification is for chat only");
		check(q.notification(ME, ME, "lord fooby here", 2) == null, "nor your own line");
		q.highlightWordsString = "whip";
		check(q.notification(ME, "Someone", "selling whip", 2) == null, "a word does not notify by default");
		q.notifyOnHighlight = true;
		check("Someone: selling whip".equals(q.notification(ME, "Someone", "selling whip", 2)), "and does once asked");
		check(NEWS.indexOf("whip") >= 0 && q.notification(ME, "", NEWS.replace("Abyssal whip", "whip"), 0) != null,
			"from a game line as well");
	}

	// ------------------------------------------------------------------ 6

	static void sources() throws Exception {
		String root = System.getProperty("dp.root", ".");
		File client = new File(root, "src/main/java/jagex2/client/Client.java");
		if (client.isFile()) {
			String text = new String(Files.readAllBytes(client.toPath()), StandardCharsets.UTF_8);
			check(text.indexOf("this.addMessage(var46, \"" + ChatMatcher.TRADE_TEXT + "\", " + ChatMatcher.TRADE_REQUEST + ");") >= 0,
				"Client.java's :tradereq: line is \"" + ChatMatcher.TRADE_TEXT + "\", type " + ChatMatcher.TRADE_REQUEST);
			check(text.indexOf("this.addMessage(var51, \"" + ChatMatcher.DUEL_TEXT + "\", " + ChatMatcher.DUEL_REQUEST + ");") >= 0,
				"Client.java's :duelreq: line is \"" + ChatMatcher.DUEL_TEXT + "\", type " + ChatMatcher.DUEL_REQUEST);
		} else {
			skip("no source tree at " + root);
		}

		String named = System.getProperty("dp.content", "");
		File content = named.length() > 0 ? new File(named) : new File(new File(root).getAbsoluteFile().getParentFile(), "DeathPlateau-Content");
		File broadcast = new File(content, "scripts/general/scripts/broadcast.rs2");
		if (!broadcast.isFile()) {
			skip("no content repo at " + content + ", so the broadcast formats cannot be checked");
			return;
		}
		int news = 0;
		int yells = 0;
		int other = 0;
		Pattern sent = Pattern.compile("^\\s*broadcast_(?:mes|news|milestone)\\(\"(@sh1@@[a-z0-9]{3}@)(\\[Yell\\])?");
		for (String line : Files.readAllLines(broadcast.toPath(), StandardCharsets.UTF_8)) {
			if (!line.trim().startsWith("broadcast_")) {
				continue;
			}
			java.util.regex.Matcher m = sent.matcher(line);
			if (!m.find()) {
				other++;
				System.out.println("         a broadcast that does not open with the shadowed label: " + line.trim());
			} else if (m.group(2) != null) {
				yells++;
			} else {
				news++;
			}
		}
		// news, milestone, the announcement and ~broadcast_event (a shooting star landing)
		check(news == 4 && other == 0,
			"broadcast.rs2's news, milestone and announcement lines all open with @sh1@ and a colour (" + news + ", " + other + " other)");
		check(yells == 1, "and ::yell is the one with [Yell] after it");
	}

	// ------------------------------------------------------------------ 7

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
		// The client asks ITS manager, the one the game loop would have made.
		client.plugins = manager;
		manager.reload();
		PluginManager.Entry entry = null;
		boolean startedOn = false;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("chat-notifications")) {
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
		check(!startedOn, "and starts switched off, as RuneLite's");
		manager.setEnabled(entry, true);
		java.lang.reflect.Field pf = PluginManager.Entry.class.getDeclaredField("plugin");
		pf.setAccessible(true);
		ChatNotificationsPlugin p = (ChatNotificationsPlugin) pf.get(entry);
		int red = PluginConfig.parseColour(p.highlightColour);

		java.lang.reflect.Field cf = Client.class.getDeclaredField("messageColour");
		cf.setAccessible(true);
		int[] colour = (int[]) cf.get(client);

		client.addMessage("Someone", "hi lord_fooby", 2);
		check(colour[0] == red, "a line with your name goes into the chat buffer in the highlight (" + Integer.toHexString(colour[0]) + ")");
		client.addMessage("Someone", "hi everybody", 2);
		check(colour[0] == -1 && colour[1] == red, "and keeps it as the next line pushes it up, which keeps its own");
		client.addMessage("@cr1@" + ME, "it is me, lord fooby", 2);
		check(colour[0] == -1, "your own line is never highlighted");

		p.notifyOnTrade = true;
		client.addMessage("bob", ChatMatcher.TRADE_TEXT, ChatMatcher.TRADE_REQUEST);
		check(ChatMatcher.TRADE_TEXT.equals(client.messageText[0]) && "it is me, lord fooby".equals(client.messageText[1]),
			"a notified trade request is in the chat once - the notification adds no line of its own");

		manager.setEnabled(entry, false);
		client.addMessage("Someone", "hi lord fooby", 2);
		check(colour[0] == -1, "the plugin off, nothing is highlighted");
	}
}
