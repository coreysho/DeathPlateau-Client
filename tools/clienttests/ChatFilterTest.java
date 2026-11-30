/*
 * Headless test for Chat filter.
 *
 * WHAT THIS GUARDS. A filter that matches too little lets through exactly the line somebody set it
 * up to stop; one that matches too much eats chat, and nobody can report a line they never saw.
 * An asterisk too few or too many shows how long the word was or swallows the one beside it; a tag
 * asterisked in a game message prints "@***@" at the player. A friend filtered against the
 * setting, your own line filtered at all, a trade request censored by a game chat filter that is
 * meant to leave it alone - each is a filter that looks fine on the line somebody tested. And
 * collapsing that forgets to take the older copy away is a chatbox with "hi" and "hi (2)" in it.
 *
 * So the rules are fed straight to the plugin with stand-ins for who is a friend, and where there
 * is a display a real Client takes the lines through addMessage and its chatbox is read.
 */
package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.PluginManager;
import jagex2.dash3d.ClientPlayer;

public class ChatFilterTest {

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
		System.out.println("1. the lists");
		lists();
		System.out.println();
		System.out.println("2. the filter types");
		types();
		System.out.println();
		System.out.println("3. who and what is filtered");
		who();
		System.out.println();
		System.out.println("4. repeats");
		repeats();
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

	/** Friends: Alice. Clan: Clanmate. You: Lord Fooby. */
	static final class People implements ChatFilterPlugin.People {
		public boolean isSelf(String name) {
			return ChatMatcher.sameName(name, ME);
		}

		public boolean isFriend(String name) {
			return ChatMatcher.sameName(name, "Alice");
		}

		public boolean isClanMember(String name) {
			return ChatMatcher.sameName(name, "Clanmate");
		}
	}

	static final class Box implements ChatFilterPlugin.Chatbox {
		final List<Integer> removed = new ArrayList<Integer>();

		public void remove(int id) {
			this.removed.add(id);
		}
	}

	static ChatFilterPlugin plugin() {
		ChatFilterPlugin p = new ChatFilterPlugin();
		p.people = new People();
		p.chatbox = new Box();
		return p;
	}

	static String say(ChatFilterPlugin p, String sender, String message) {
		return p.filter(0, sender, message, 2, false);
	}

	// ------------------------------------------------------------------ 1

	static void lists() {
		ChatFilterPlugin p = plugin();
		check("selling whip".equals(say(p, "Someone", "selling whip")), "nothing listed, nothing filtered");
		p.filteredWords = "whip, dds";
		check("selling ****".equals(say(p, "Someone", "selling whip")), "a word is asterisked, one for each letter");
		check("selling ****".equals(say(p, "Someone", "selling WHIP")), "in any case");
		check("buying ***".equals(say(p, "Someone", "buying dds")), "any word of the list");
		check("****ped cream".equals(say(p, "Someone", "whipped cream")),
			"inside a longer word too - RuneLite's words have no word boundaries");
		p.filteredWords = "a.b";
		check("the axb plan".equals(say(p, "Someone", "the axb plan")) && "the *** plan".equals(say(p, "Someone", "the a.b plan")),
			"a word is literal: a dot is a dot");
		p.filteredWords = "";
		p.filteredRegex = "go+ld;;b[o0]nd";
		check("buy ****** now".equals(say(p, "Someone", "buy gooold now")), "a regex");
		check("a ****".equals(say(p, "Someone", "a b0nd")), "two of them, separated by ;;");
		p.filteredRegex = "gold\nbond";
		check("a ****".equals(say(p, "Someone", "a bond")), "or one per line, as RuneLite's");
		p.filteredRegex = "([";
		check("selling whip".equals(say(p, "Someone", "selling whip")), "a regex that does not compile is dropped...");
		p.filteredRegex = "(unclosed;;whip";
		check("selling ****".equals(say(p, "Someone", "selling whip")), "...and the rest still filter");
		p.filteredRegex = "";
		p.filteredWords = "cafe";
		check("café time".equals(say(p, "Someone", "café time")), "an accent is a different letter, by default");
		p.stripAccents = true;
		check("**** time".equals(say(p, "Someone", "café time")), "Strip accents: é is e, and the asterisks cover it");
		check(ChatFilterPlugin.stripAccents("naïve café").equals("naive cafe")
			&& ChatFilterPlugin.stripAccents("æ").length() == 1, "stripping never changes the length");
	}

	// ------------------------------------------------------------------ 2

	static void types() {
		ChatFilterPlugin p = plugin();
		p.filteredWords = "whip";
		check(ChatFilterPlugin.CENSOR_WORDS.equals(p.filterType), "Censor words by default, as RuneLite");
		p.filterType = ChatFilterPlugin.CENSOR_MESSAGE;
		check(ChatFilterPlugin.CENSORED.equals(say(p, "Someone", "selling whip")), "Censor message: RuneLite's silly line instead");
		check("hello".equals(say(p, "Someone", "hello")), "...only for a line that matched");
		p.filterType = ChatFilterPlugin.REMOVE_MESSAGE;
		check(say(p, "Someone", "selling whip") == null, "Remove message: not shown at all");
		check("hello".equals(say(p, "Someone", "hello")), "...only a line that matched");

		ChatFilterPlugin q = plugin();
		q.filteredNames = "spam+er;;^bot";
		check("*****".equals(say(q, "Spammmer", "hello")), "a filtered name: everything they say is asterisked");
		check("*****".equals(say(q, "@cr1@Spammmer", "hello")), "...whatever icon the name carries");
		q.filteredNames = "big spammer";
		check("*****".equals(say(q, "big_spammer", "hello")), "...and an underscore in it is the space the chatbox shows");
		q.filteredNames = "spam+er;;^bot";
		check("hello".equals(say(q, "Robot", "hello")) && "*****".equals(say(q, "Bot man", "hello")),
			"names are regular expressions, matched anywhere in the name");
		q.filterType = ChatFilterPlugin.CENSOR_MESSAGE;
		check(ChatFilterPlugin.CENSORED.equals(say(q, "Spammmer", "hello")), "and by the filter type");
		q.filterType = ChatFilterPlugin.REMOVE_MESSAGE;
		check(say(q, "Spammmer", "hello") == null, "...all three");
	}

	// ------------------------------------------------------------------ 3

	static void who() {
		ChatFilterPlugin p = plugin();
		p.filteredWords = "whip";
		check("selling whip".equals(say(p, "@cr2@Lord_Fooby", "selling whip")), "your own line is never filtered");
		check("selling whip".equals(say(p, "Alice", "selling whip")), "a friend's is not, by default");
		check("selling whip".equals(p.filter(0, "Clanmate", "selling whip", 11, false)), "nor a clan member's");
		p.filterFriends = true;
		check("selling ****".equals(say(p, "Alice", "selling whip")), "Filter friends: it is");
		p.filterClanChat = true;
		check("selling ****".equals(p.filter(0, "Clanmate", "selling whip", 11, false)), "Filter clan chat members: it is");
		check("selling ****".equals(p.filter(0, "Someone", "selling whip", 3, false)), "a private message is player chat");
		check("selling ****".equals(p.filter(0, "Someone", "selling whip", 7, false)), "and a staff one");
		check("selling whip".equals(p.filter(0, ME, "selling whip", 6, false)), "one you sent is not");

		String game = "You find a whip.";
		check(game.equals(p.filter(0, "", game, 0, false)), "a game message is not filtered by default");
		p.filterGameChat = true;
		check("You find a ****.".equals(p.filter(0, "", game, 0, false)), "Filter game chat: it is");
		check("wishes to trade with you.".equals(p.filter(0, "whip", "wishes to trade with you.", 4, false))
			&& "Whip has logged in.".equals(p.filter(0, "", "Whip has logged in.", 5, false)),
			"but never a trade request or a friend logging in - RuneLite leaves those alone");
		String tagged = p.filter(0, "", "@dre@whips@bla@ received.", 0, false);
		check("@dre@****s@bla@ received.".equals(tagged), "a game message's colour tags are left as they were (" + tagged + ")");
		p.filteredWords = "dre";
		check("@dre@Rune@bla@".equals(p.filter(0, "", "@dre@Rune@bla@", 0, false)), "and a word is never found inside a tag");
		p.filteredWords = "bwh";
		check("@dre@a@bla@*** b".equals(p.filter(0, "", "@dre@a@bla@bwh b", 0, false)), "a word right after a tag is still found");
		p.filteredWords = "ab";
		check("@dre@*@bla@* c".equals(p.filter(0, "", "@dre@a@bla@b c", 0, false)),
			"and one split by a tag is found as the player reads it, the tag left standing between the asterisks");
		String typed = plugin2("red").filter(0, "Someone", "@red@ hat", 2, false);
		check("@***@ hat".equals(typed), "in player chat an @...@ is only what they typed, and is matched like any text (" + typed + ")");

		ChatFilterPlugin o = plugin();
		o.filteredWords = "whip";
		check("selling ****".equals(o.filterOverheadText("Someone", "selling whip")), "the words over a head are censored too");
		check("selling whip".equals(o.filterOverheadText("Alice", "selling whip")), "except a friend's, by default");
		o.filterType = ChatFilterPlugin.REMOVE_MESSAGE;
		check(o.filterOverheadText("Someone", "selling whip") == null, "and removed, there is nothing over their head");
	}

	static ChatFilterPlugin plugin2(String words) {
		ChatFilterPlugin p = plugin();
		p.filteredWords = words;
		return p;
	}

	// ------------------------------------------------------------------ 4

	static void repeats() {
		ChatFilterPlugin p = plugin();
		Box box = (Box) p.chatbox;
		check("hi".equals(p.filter(1, "Someone", "hi", 2, false)) && "hi".equals(p.filter(2, "Someone", "hi", 2, false)),
			"repeats are left alone by default");
		check(box.removed.isEmpty(), "...and nothing is taken out");
		p.collapsePlayerChat = true;
		String third = p.filter(3, "Someone", "hi", 2, false);
		check("hi (3)".equals(third), "Collapse player chat: the newest copy says how many (" + third + ")");
		check(box.removed.equals(java.util.Arrays.asList(2)), "and the copy before it is taken out of the chatbox (" + box.removed + ")");
		check("hi (4)".equals(p.filter(4, "someone", "hi", 2, false)) && box.removed.get(1) == 3, "the same name in any case is the same player");
		check("hi".equals(p.filter(5, "Other", "hi", 2, false)), "somebody else saying it is a line of their own");
		check("You catch a shrimp.".equals(p.filter(6, "", "You catch a shrimp.", 0, false))
			&& "You catch a shrimp.".equals(p.filter(7, "", "You catch a shrimp.", 0, false)),
			"game messages are not collapsed by Collapse player chat");
		p.collapseGameChat = true;
		check("You catch a shrimp. (3)".equals(p.filter(8, "", "You catch a shrimp.", 0, false)) && box.removed.contains(7),
			"Collapse game chat: they are");
		check("psst".equals(p.filter(9, "Alice", "psst", 3, false)) && "psst".equals(p.filter(10, "Alice", "psst", 3, false)),
			"private messages are never collapsed");

		ChatFilterPlugin r = plugin();
		r.maxRepeatedPublicChats = 2;
		check("buy gf".equals(r.filter(1, "Spam", "buy gf", 2, false)) && "buy gf".equals(r.filter(2, "Spam", "buy gf", 2, false)),
			"Repeat filter 2: twice is shown");
		check(r.filter(3, "Spam", "buy gf", 2, false) == null, "the third time is not");
		check(r.filter(4, "Spam", "buy gf", 2, false) == null, "nor any time after");
		check("You catch a shrimp.".equals(r.filter(5, "", "You catch a shrimp.", 0, false))
			&& "You catch a shrimp.".equals(r.filter(6, "", "You catch a shrimp.", 0, false))
			&& "You catch a shrimp.".equals(r.filter(7, "", "You catch a shrimp.", 0, false)),
			"game messages are never cut off by it - it is for player chat");
		r.forgetRepeats();
		check("buy gf".equals(r.filter(8, "Spam", "buy gf", 2, false)), "a login starts the count again");
		check("buy gf".equals(r.filter(9, "Spam", "buy gf", 2, true)) && "buy gf".equals(r.filter(10, "Spam", "buy gf", 2, true))
			&& "buy gf".equals(r.filter(11, "Spam", "buy gf", 2, false)),
			"a line Chat history put back is not counted");

		ChatFilterPlugin c = plugin();
		for (int i = 0; i < 150; i++) {
			c.filter(i + 1, "Someone", "line " + i, 2, false);
		}
		check(c.duplicateCount() == ChatFilterPlugin.MAX_DUPLICATES && ChatFilterPlugin.MAX_DUPLICATES == 100,
			"the last hundred different lines are remembered, no more (" + c.duplicateCount() + ")");
		c.collapsePlayerChat = true;
		check("line 0".equals(c.filter(200, "Someone", "line 0", 2, false)), "an old line forgotten is new again");
		check("line 149 (2)".equals(c.filter(201, "Someone", "line 149", 2, false)), "a recent one is not");
		check("line 60 (2)".equals(c.filter(202, "Someone", "line 60", 2, false)), "the hundred are the last hundred seen, oldest dropped first");
	}

	// ------------------------------------------------------------------ 5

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
		PluginManager.Entry history = null;
		boolean startedOn = false;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("chat-filter")) {
				entry = e;
				startedOn = e.isEnabled();
			}
			if (e.key.equals("chat-history")) {
				history = e;
			}
			if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
		check(entry != null, "the plugin is built in");
		if (entry == null || history == null) {
			return;
		}
		check(!startedOn, "and starts switched off");
		manager.setEnabled(entry, true);
		manager.setEnabled(history, true);
		java.lang.reflect.Field pf = PluginManager.Entry.class.getDeclaredField("plugin");
		pf.setAccessible(true);
		ChatFilterPlugin p = (ChatFilterPlugin) pf.get(entry);
		ChatHistoryPlugin h = (ChatHistoryPlugin) pf.get(history);
		p.filteredWords = "whip";

		client.addMessage("Someone", "selling whip cheap", 2);
		check("selling **** cheap".equals(client.messageText[0]), "the chatbox shows the censored line (" + client.messageText[0] + ")");
		check(!h.kept().isEmpty() && "selling whip cheap".equals(h.kept().get(h.kept().size() - 1).text),
			"while the history keeps what arrived");
		p.filterType = ChatFilterPlugin.REMOVE_MESSAGE;
		client.addMessage("Someone", "another whip", 2);
		check("selling **** cheap".equals(client.messageText[0]) && client.messageText[1] == null,
			"Remove message: the line never reaches the chatbox");
		check("another whip".equals(h.kept().get(h.kept().size() - 1).text), "but the other plugins still hear of it");
		client.addMessage("@cr1@" + ME, "my whip", 2);
		check("my whip".equals(client.messageText[0]), "your own line is shown as you said it");

		p.filterType = ChatFilterPlugin.CENSOR_WORDS;
		p.collapseGameChat = true;
		client.addMessage("", "You catch a shrimp.", 0);
		client.addMessage("", "You catch a shrimp.", 0);
		client.addMessage("", "You catch a shrimp.", 0);
		check("You catch a shrimp. (3)".equals(client.messageText[0]) && "my whip".equals(client.messageText[1]),
			"three of a game message are one line in the chatbox (" + client.messageText[0] + ", " + client.messageText[1] + ")");

		check("selling ****".equals(manager.filterOverheadText("Someone", "selling whip")), "the overhead text goes through it");

		manager.setEnabled(entry, false);
		client.addMessage("Someone", "selling whip cheap", 2);
		check("selling whip cheap".equals(client.messageText[0]), "the plugin off, nothing is filtered");
	}
}
