package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * What Chat notifications looks for in a chat line, with no client under it, so the test can feed
 * it lines: your own name, a list of words, and which lines are a trade request, a duel request or
 * a broadcast.
 *
 * THE WORD LIST IS RUNELITE'S. Comma separated, any case, whole words, and * for anything - the
 * same pattern RuneLite's ChatNotificationsPlugin builds, word by word: each one quoted, its *
 * turned into a lazy wildcard, and the lot wrapped in a word boundary that also accepts the start
 * or end of the line or a space beside it.
 *
 * YOUR NAME HAS TWO SPELLINGS. The client shows a name with spaces ("Lord Fooby"), the wire and
 * a typed message can carry underscores ("lord_fooby"), and a non-breaking space turns up where
 * a name has been pasted. Any of the three matches between the words of a name, as RuneLite's
 * own-name pattern matches a space or a non-breaking one.
 *
 * TAGS ARE NOT WORDS. A game message is full of @dbl@ and @cr1@ - colours and crowns, three
 * letters between two @s - and a broadcast's "@dbl@Lord Fooby@bla@" has the name in it only once
 * they are taken out. Everything is matched against the text the player sees.
 */
final class ChatMatcher {

	private ChatMatcher() {
	}

	/** A colour or icon tag: @red@, @dbl@, @sh1@, @cr2@, @cra@. */
	private static final Pattern TAG = Pattern.compile("@[a-z0-9]{3}@");

	/** The text as drawn: every @xxx@ tag taken out. */
	static String strip(String text) {
		return text == null ? "" : TAG.matcher(text).replaceAll("");
	}

	/** A name as the chatbox shows it: no icon tags, underscores as spaces. */
	static String displayName(String name) {
		return strip(name).replace('_', ' ').trim();
	}

	/** Two spellings of one name: any case, and a space, an underscore or a non-breaking space alike. */
	static boolean sameName(String a, String b) {
		return normalise(a).equals(normalise(b)) && normalise(a).length() > 0;
	}

	private static String normalise(String name) {
		return displayName(name).replace('\u00A0', ' ').replaceAll(" +", " ").toLowerCase();
	}

	/** The setting split on commas, trimmed, the empty ones dropped - RuneLite's Text.fromCSV. */
	static List<String> splitList(String csv) {
		List<String> out = new ArrayList<String>();
		if (csv == null) {
			return out;
		}
		String[] parts = csv.split(",");
		for (int i = 0; i < parts.length; i++) {
			String word = parts[i].trim();
			if (word.length() > 0) {
				out.add(word);
			}
		}
		return out;
	}

	/**
	 * The highlight words as one pattern, or null when there are none.
	 *
	 * RuneLite's, word for word: Pattern.quote each, * becomes a lazy .*? between quoted halves,
	 * joined with |, and bounded by (?:\b|(?<=\s)|\A) and (?:\b|(?=\s)|\z) - a plain \b alone
	 * would refuse a word that starts or ends with punctuation, like "<3" or "gz!".
	 */
	static Pattern wordsPattern(String csv) {
		List<String> words = splitList(csv);
		if (words.isEmpty()) {
			return null;
		}
		StringBuilder joined = new StringBuilder();
		for (int i = 0; i < words.size(); i++) {
			if (i > 0) {
				joined.append('|');
			}
			joined.append(Pattern.quote(words.get(i)).replace("*", "\\E.*?\\Q"));
		}
		return Pattern.compile("(?:\\b|(?<=\\s)|\\A)(?:" + joined + ")(?:\\b|(?=\\s)|\\z)", Pattern.CASE_INSENSITIVE);
	}

	/**
	 * A player's name as a pattern, or null for no name. The words of the name in order, with a
	 * space, an underscore or a non-breaking space between them, as a whole word.
	 */
	static Pattern namePattern(String name) {
		String[] parts = normalise(name == null ? "" : name).split(" ");
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < parts.length; i++) {
			if (parts[i].length() == 0) {
				continue;
			}
			if (out.length() > 0) {
				out.append("[ _\\u00A0]+");
			}
			out.append(Pattern.quote(parts[i]));
		}
		if (out.length() == 0) {
			return null;
		}
		return Pattern.compile("(?<![A-Za-z0-9])" + out + "(?![A-Za-z0-9])", Pattern.CASE_INSENSITIVE);
	}

	/** Whether the pattern finds anything in the line as it is drawn. A null pattern finds nothing. */
	static boolean finds(Pattern pattern, String text) {
		return pattern != null && pattern.matcher(strip(text)).find();
	}

	// ------------------------------------------------------------------ the kinds of line

	/** Client.java's message types (Client.addMessage callers). */
	static final int GAME = 0;
	static final int PUBLIC = 2;
	static final int PRIVATE_IN = 3;
	static final int TRADE_REQUEST = 4;
	static final int PRIVATE_OUT = 6;
	static final int PRIVATE_IN_STAFF = 7;
	static final int DUEL_REQUEST = 8;
	static final int CLAN = 11;

	/** Client.java's text for ":tradereq:" (type 4) and ":duelreq:" (type 8). */
	static final String TRADE_TEXT = "wishes to trade with you.";
	static final String DUEL_TEXT = "wishes to duel with you.";

	static boolean isTradeRequest(String message, int type) {
		return type == TRADE_REQUEST && message != null && message.indexOf(TRADE_TEXT) >= 0;
	}

	static boolean isDuelRequest(String message, int type) {
		return type == DUEL_REQUEST && message != null && message.indexOf(DUEL_TEXT) >= 0;
	}

	/**
	 * A server-wide announcement: a rare drop, a pet, a milestone, a staff announcement.
	 *
	 * Every one is built in one content file, general/scripts/broadcast.rs2, and every one opens
	 * the same way - a shadowed, coloured label, then who, then what:
	 *
	 *     @sh1@@or1@Rare drop!@sh0@@bla@ ...          broadcast_news (line 88, label from line 104)
	 *     @sh1@@gre@[Milestone]@sh0@@bla@ ...         broadcast_milestone_news (line 100, label 115)
	 *     @sh1@@red@[Announcement]@sh0@@bla@ ...      broadcast_staff (line 126)
	 *
	 * No other line in the content starts with the shadow tag. ::yell has the same shape (line
	 * 120) and is NOT one: it is a player talking to the world, which is chat, so it is highlighted
	 * like chat and never notified as a broadcast.
	 */
	static boolean isBroadcast(String message, int type) {
		if (type != GAME || message == null || message.length() < 12 || !message.startsWith("@sh1@")) {
			return false;
		}
		if (message.charAt(5) != '@' || message.charAt(9) != '@') {
			return false;
		}
		return !message.startsWith("[Yell]", 10);
	}

	/** Player chat - the lines "notify on own name" listens to, as RuneLite's list of chat types. */
	static boolean isPlayerChat(int type) {
		return type == PUBLIC || type == PRIVATE_IN || type == PRIVATE_IN_STAFF || type == CLAN;
	}
}
