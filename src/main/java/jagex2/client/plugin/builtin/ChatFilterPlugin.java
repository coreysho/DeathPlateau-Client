package jagex2.client.plugin.builtin;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameStateChanged;

/**
 * RuneLite's Chat Filter: chat that matches a list of words, regular expressions or names is
 * censored with asterisks, replaced with a harmless line, or left out of the chatbox; repeated
 * lines can be collapsed into one with a count; and a player repeating themselves can be cut off.
 *
 * WHAT IS RUNELITE'S. Every setting, its name, wording and default, and the rules behind them:
 * words are literal and matched anywhere in a line, any case; regexes and names are regular
 * expressions, any case, and one that does not compile is dropped rather than breaking the rest;
 * Censor words puts an asterisk over each matched character, Censor message replaces the whole
 * line with RuneLite's "Hey, everyone, I just tried to say something very silly!", Remove message
 * leaves it out; a filtered name censors everything that player says. Your own lines are never
 * filtered, nor your friends' or your clan channel's unless you say so. Game messages are
 * filtered only with "Filter game chat" on - and of the server's lines, only the ones RuneLite
 * counts as game chat: game messages and examines, not trade or duel requests or the
 * logged-in / logged-out notices. Collapsing keeps the newest copy of a repeated line with
 * " (2)", " (3)" after it; the repeat filter counts every copy of a player's line and stops
 * showing it past the number you set; both are kept for the last hundred different lines and
 * start again at each login; a line put back by Chat history is censored but not counted. Words
 * over a player's head follow what the chatbox shows.
 *
 * WHAT IS DIFFERENT. A line is filtered as it arrives, so a list changed now applies to what
 * arrives next, not to lines already in the chatbox - RuneLite asks the game to redraw them all,
 * and this client has no record of a line's words before they were filtered. The settings box
 * here is one line, so regexes and names are separated with ;; as well as RuneLite's one per line.
 * RuneLite has friends chat and clan chat; this game has one channel, which it calls clan chat,
 * so there is one switch for it ("Filter clan chat members") and no friends chat one. Colour tags
 * in a game message are not words: they are skipped when matching and left alone when censoring.
 */
@PluginDescriptor(
	name = "Chat filter",
	description = "Censors or hides chat matching your words, regexes or names, and collapses repeated lines",
	key = "chat-filter",
	apiLevel = 18
)
public final class ChatFilterPlugin extends Plugin {

	static final String CENSOR_WORDS = "Censor words";
	static final String CENSOR_MESSAGE = "Censor message";
	static final String REMOVE_MESSAGE = "Remove message";

	@ConfigItem(keyName = "filteredWords", name = "Filtered words",
		description = "List of filtered words, separated by commas.")
	public String filteredWords = "";

	@ConfigItem(keyName = "filteredRegex", name = "Filtered regex",
		description = "List of regular expressions to filter, one per line - or separated by ;; in this box.")
	public String filteredRegex = "";

	@ConfigItem(keyName = "filteredNames", name = "Filtered names",
		description = "List of filtered names, one per line - or separated by ;; in this box. Accepts regular expressions.")
	public String filteredNames = "";

	@ConfigItem(keyName = "filterType", name = "Filter type",
		description = "Configures how the messages are filtered.",
		choices = { CENSOR_WORDS, CENSOR_MESSAGE, REMOVE_MESSAGE })
	public String filterType = CENSOR_WORDS;

	@ConfigItem(keyName = "filterFriends", name = "Filter friends",
		description = "Filter your friends' messages.")
	public boolean filterFriends = false;

	@ConfigItem(keyName = "filterClanChat", name = "Filter clan chat members",
		description = "Filter your clan chat members' messages.")
	public boolean filterClanChat = false;

	@ConfigItem(keyName = "filterGameChat", name = "Filter game chat",
		description = "Filter your game chat messages.")
	public boolean filterGameChat = false;

	@ConfigItem(keyName = "collapseGameChat", name = "Collapse game chat",
		description = "Collapse duplicate game chat messages into a single line.")
	public boolean collapseGameChat = false;

	@ConfigItem(keyName = "collapsePlayerChat", name = "Collapse player chat",
		description = "Collapse duplicate player chat messages into a single line.")
	public boolean collapsePlayerChat = false;

	@ConfigItem(keyName = "maxRepeatedPublicChats", name = "Repeat filter",
		description = "Block player chat message if repeated this many times. 0 is off.")
	public int maxRepeatedPublicChats = 0;

	@ConfigItem(keyName = "stripAccents", name = "Strip accents",
		description = "Remove accents before applying filters.")
	public boolean stripAccents = false;

	/** RuneLite's CENSOR_MESSAGE. */
	static final String CENSORED = "Hey, everyone, I just tried to say something very silly!";

	/** RuneLite's duplicate cache size. */
	static final int MAX_DUPLICATES = 100;

	/** Client.java's message types (Client.addMessage callers). */
	static final int GAME = 0;
	static final int PUBLIC_STAFF = 1;
	static final int PUBLIC = 2;
	static final int PRIVATE_IN = 3;
	static final int PRIVATE_IN_STAFF = 7;
	static final int CLAN = 11;

	/** A player said it, and a name filter applies: public (both), private in (both), clan. */
	static boolean isPlayerChat(int type) {
		return type == PUBLIC || type == PUBLIC_STAFF || type == PRIVATE_IN || type == PRIVATE_IN_STAFF || type == CLAN;
	}

	/**
	 * The server's game chat: a game message, which here includes an examine. Not a trade or duel
	 * request (4, 8) and not a friend logging in or out (5) - RuneLite leaves those alone too.
	 */
	static boolean isGameChat(int type) {
		return type == GAME;
	}

	/** Public chat, the one RuneLite's "Collapse player chat" and "Repeat filter" are about. */
	static boolean isPublic(int type) {
		return type == PUBLIC || type == PUBLIC_STAFF;
	}

	// ------------------------------------------------------------------ who is exempt

	/** Who a name is, to this player. The client, through ctx; the test puts its own here. */
	interface People {
		boolean isSelf(String name);

		boolean isFriend(String name);

		boolean isClanMember(String name);
	}

	People people = new People() {

		public boolean isSelf(String name) {
			return ChatFilterPlugin.this.ctx != null && ChatMatcher.sameName(name, ChatFilterPlugin.this.ctx.getPlayerName());
		}

		public boolean isFriend(String name) {
			return ChatFilterPlugin.this.ctx != null && ChatFilterPlugin.this.ctx.isFriend(name);
		}

		public boolean isClanMember(String name) {
			return ChatFilterPlugin.this.ctx != null && ChatFilterPlugin.this.ctx.isClanMember(name);
		}
	};

	/** RuneLite's canFilterPlayer: never yourself; friends and clan members only when asked. */
	boolean canFilterPlayer(String name) {
		if (this.people.isSelf(name)) {
			return false;
		}
		if (!this.filterFriends && this.people.isFriend(name)) {
			return false;
		}
		return this.filterClanChat || !this.people.isClanMember(name);
	}

	// ------------------------------------------------------------------ the patterns, kept until a list changes

	private String patternsFor;
	private List<Pattern> patterns = new ArrayList<Pattern>();
	private List<Pattern> names = new ArrayList<Pattern>();

	private void updatePatterns() {
		String key = this.filteredWords + "\u0000" + this.filteredRegex + "\u0000" + this.filteredNames + "\u0000" + this.stripAccents;
		if (key.equals(this.patternsFor)) {
			return;
		}
		this.patternsFor = key;
		List<Pattern> next = new ArrayList<Pattern>();
		List<String> words = ChatMatcher.splitList(this.filteredWords);
		for (int i = 0; i < words.size(); i++) {
			next.add(Pattern.compile(Pattern.quote(this.accents(words.get(i))), Pattern.CASE_INSENSITIVE));
		}
		next.addAll(compileAll(this.lines(this.filteredRegex)));
		this.patterns = next;
		this.names = compileAll(this.lines(this.filteredNames));
	}

	List<Pattern> patterns() {
		this.updatePatterns();
		return this.patterns;
	}

	List<Pattern> namePatterns() {
		this.updatePatterns();
		return this.names;
	}

	/** One per line as RuneLite's, or ;; between them, trimmed, the empty ones dropped. */
	private List<String> lines(String text) {
		List<String> out = new ArrayList<String>();
		if (text == null) {
			return out;
		}
		String[] parts = text.split("\r?\n|;;");
		for (int i = 0; i < parts.length; i++) {
			String part = parts[i].trim();
			if (part.length() > 0) {
				out.add(this.accents(part));
			}
		}
		return out;
	}

	/** Each one compiled any case; one that is not a regular expression is dropped, as RuneLite's. */
	private static List<Pattern> compileAll(List<String> sources) {
		List<Pattern> out = new ArrayList<Pattern>();
		for (int i = 0; i < sources.size(); i++) {
			try {
				out.add(Pattern.compile(sources.get(i), Pattern.CASE_INSENSITIVE));
			} catch (PatternSyntaxException error) {
				// RuneLite's: a bad pattern is left out, and the rest still filter
			}
		}
		return out;
	}

	private String accents(String text) {
		return this.stripAccents ? stripAccents(text) : text;
	}

	/**
	 * The text with accents taken off, character for character, so the result is exactly as long
	 * and every match in it lines up with the original - RuneLite asserts the same.
	 */
	static String stripAccents(String text) {
		StringBuilder out = new StringBuilder(text.length());
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c < 0x80) {
				out.append(c);
				continue;
			}
			String bare = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
			out.append(bare.length() == 1 ? bare.charAt(0) : c);
		}
		return out.toString();
	}

	boolean nameFiltered(String sender) {
		String name = ChatMatcher.displayName(this.accents(sender == null ? "" : sender));
		if (name.length() == 0) {
			return false;
		}
		List<Pattern> filters = this.namePatterns();
		for (int i = 0; i < filters.size(); i++) {
			if (filters.get(i).matcher(name).find()) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ censoring

	/**
	 * RuneLite's censorMessage: the line with each match asterisked, the silly line, or null to
	 * remove it - by the filter type - or the line itself when nothing matched. With {@code tags},
	 * a game message's colour tags are kept out of the matching and left as they were.
	 */
	String censor(String sender, String message, boolean tags) {
		if (message == null) {
			return null;
		}
		boolean byName = sender != null && this.nameFiltered(sender);
		// the visible characters, and where each one sits in the message
		StringBuilder shown = new StringBuilder(message.length());
		int[] at = new int[message.length()];
		for (int i = 0; i < message.length(); i++) {
			if (tags && i + 4 < message.length() && message.charAt(i) == '@' && message.charAt(i + 4) == '@'
				&& isTagBody(message, i + 1)) {
				i += 4;
				continue;
			}
			at[shown.length()] = i;
			shown.append(message.charAt(i) == ' ' ? ' ' : message.charAt(i));
		}
		if (byName) {
			if (REMOVE_MESSAGE.equals(this.filterType)) {
				return null;
			}
			if (CENSOR_MESSAGE.equals(this.filterType)) {
				return CENSORED;
			}
			char[] out = message.toCharArray();
			for (int i = 0; i < shown.length(); i++) {
				out[at[i]] = '*';
			}
			return new String(out);
		}
		String matching = this.accents(shown.toString());
		char[] out = null;
		List<Pattern> filters = this.patterns();
		for (int p = 0; p < filters.size(); p++) {
			Matcher m = filters.get(p).matcher(matching);
			while (m.find()) {
				if (m.end() == m.start()) {
					continue;                       // an empty match covers nothing
				}
				if (REMOVE_MESSAGE.equals(this.filterType)) {
					return null;
				}
				if (CENSOR_MESSAGE.equals(this.filterType)) {
					return CENSORED;
				}
				if (out == null) {
					out = message.toCharArray();
				}
				for (int i = m.start(); i < m.end(); i++) {
					out[at[i]] = '*';
				}
			}
		}
		return out == null ? message : new String(out);
	}

	private static boolean isTagBody(String text, int from) {
		for (int i = from; i < from + 3; i++) {
			char c = text.charAt(i);
			if (!(c >= 'a' && c <= 'z' || c >= '0' && c <= '9')) {
				return false;
			}
		}
		return true;
	}

	// ------------------------------------------------------------------ repeats

	/** How often a line has been seen, and the message number of its newest copy. */
	static final class Duplicate {
		int count;
		int id;
	}

	private final Map<String, Duplicate> duplicates = new LinkedHashMap<String, Duplicate>(16, 0.75f, false) {

		protected boolean removeEldestEntry(Map.Entry<String, Duplicate> eldest) {
			return this.size() > MAX_DUPLICATES;
		}
	};

	int duplicateCount() {
		return this.duplicates.size();
	}

	/** Where a collapsed line's older copy is taken from. The chatbox, through ctx; the test's own here. */
	interface Chatbox {
		void remove(int id);
	}

	Chatbox chatbox = new Chatbox() {

		public void remove(int id) {
			if (ChatFilterPlugin.this.ctx != null) {
				ChatFilterPlugin.this.ctx.removeChatMessage(id);
			}
		}
	};

	boolean shouldCollapse(int type) {
		return isPublic(type) ? this.collapsePlayerChat : isGameChat(type) && this.collapseGameChat;
	}

	/**
	 * The whole of it, for one message as it arrives: what the chatbox should show, or null.
	 * Censoring first; then the repeat count, on what arrived, by who said it - RuneLite's
	 * duplicate cache, moved to the newest end on every copy.
	 */
	String filter(int id, String sender, String message, int type, boolean restored) {
		String out = message;
		if (isPlayerChat(type) && this.canFilterPlayer(sender)) {
			out = this.censor(sender, message, false);
		} else if (isGameChat(type) && this.filterGameChat) {
			out = this.censor(null, message, true);
		}
		if (out == null || restored || !(isPublic(type) || isGameChat(type))) {
			return out;
		}
		String key = ChatMatcher.displayName(sender).toLowerCase() + ":" + message;
		Duplicate seen = this.duplicates.remove(key);
		if (seen == null) {
			seen = new Duplicate();
		}
		this.duplicates.put(key, seen);
		seen.count++;
		int previous = seen.id;
		if (isPublic(type) && this.maxRepeatedPublicChats > 0 && seen.count > this.maxRepeatedPublicChats) {
			return null;                            // the copy already showing keeps its place
		}
		seen.id = id;
		if (this.shouldCollapse(type) && seen.count > 1) {
			if (previous > 0) {
				this.chatbox.remove(previous);
			}
			return out + " (" + seen.count + ")";
		}
		return out;
	}

	/** RuneLite clears its caches at every login and hop. */
	void forgetRepeats() {
		this.duplicates.clear();
	}

	// ------------------------------------------------------------------ hooks

	@Override
	protected void shutDown() {
		this.forgetRepeats();
	}

	@Override
	protected String filterChatMessage(int id, String sender, String message, int type, boolean restored) {
		return this.filter(id, sender, message, type, restored);
	}

	@Override
	protected String filterOverheadText(String sender, String message) {
		if (!this.canFilterPlayer(sender)) {
			return message;
		}
		return this.censor(sender, message, false);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		this.forgetRepeats();
	}
}
