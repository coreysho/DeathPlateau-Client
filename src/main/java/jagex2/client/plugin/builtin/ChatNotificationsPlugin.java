package jagex2.client.plugin.builtin;

import java.util.regex.Pattern;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;

/**
 * Picks lines out of the chat: your name, words you choose, a trade or duel request, a broadcast.
 * A picked line is drawn in a colour of its own, and can send a desktop notification while you
 * are looking at another window. RuneLite's Chat Notifications.
 *
 * WHAT IS RUNELITE'S. The settings and their defaults (highlight your own name, highlight a list
 * of words, and a notification each for your name, a highlighted word, a trade, a duel, a
 * broadcast and a private message); the word list's rules (ChatMatcher); and what it leaves
 * alone - your own lines, and messages you send. Your name notifies only from somebody's chat,
 * as RuneLite's does, while a word notifies wherever it turns up.
 *
 * WHAT IS DIFFERENT. RuneLite recolours the matched words; this client draws a chat line in one
 * colour, so a matched line's text is drawn in the highlight and its sender's name is left as it
 * is. A game message's own colour tags still win over it, so a broadcast keeps its colours. There
 * is no regex setting: the word list with its * covers what players used it for here. And the
 * notification is desktop only - the line it is about is already in the chatbox.
 */
@PluginDescriptor(
	name = "Chat notifications",
	description = "Highlights your name and chosen words in chat, and notifies you of trades, duels and broadcasts",
	key = "chat-notifications",
	apiLevel = 15
)
public final class ChatNotificationsPlugin extends Plugin {

	@ConfigItem(keyName = "highlightOwnName", name = "Highlight own name",
		description = "Highlights a chat line with your name in it.")
	public boolean highlightOwnName = true;

	@ConfigItem(keyName = "highlightWordsString", name = "Highlight words",
		description = "Comma separated, any case, whole words; * matches anything: \"whip, party*\".")
	public String highlightWordsString = "";

	@ConfigItem(keyName = "highlightColour", name = "Highlight colour", colour = true,
		description = "The colour a highlighted line is drawn in.")
	public String highlightColour = "C00000";

	@ConfigItem(keyName = "notifyOnOwnName", name = "Notify on own name",
		description = "Notifies you whenever someone says your name in chat.")
	public boolean notifyOnOwnName = false;

	@ConfigItem(keyName = "notifyOnHighlight", name = "Notify on highlight",
		description = "Notifies you whenever a highlighted word turns up.")
	public boolean notifyOnHighlight = false;

	@ConfigItem(keyName = "notifyOnTrade", name = "Notify on trade",
		description = "Notifies you whenever someone wants to trade with you.")
	public boolean notifyOnTrade = false;

	@ConfigItem(keyName = "notifyOnDuel", name = "Notify on duel",
		description = "Notifies you whenever someone challenges you to a duel.")
	public boolean notifyOnDuel = false;

	@ConfigItem(keyName = "notifyOnBroadcast", name = "Notify on broadcast",
		description = "Notifies you of every server-wide announcement: rare drops, pets, milestones.")
	public boolean notifyOnBroadcast = false;

	@ConfigItem(keyName = "notifyOnPM", name = "Notify on private message",
		description = "Notifies you whenever you receive a private message.")
	public boolean notifyOnPM = false;

	/** The desktop notification's title, as the idle notifier's. */
	static final String TITLE = "Death Plateau";

	// ------------------------------------------------------------------ the patterns, kept until the setting or the name changes

	private String wordsFor;
	private Pattern words;
	private String nameFor;
	private Pattern name;

	Pattern words() {
		String now = this.highlightWordsString == null ? "" : this.highlightWordsString;
		if (!now.equals(this.wordsFor)) {
			this.wordsFor = now;
			this.words = ChatMatcher.wordsPattern(now);
		}
		return this.words;
	}

	Pattern name(String ownName) {
		String now = ownName == null ? "" : ownName;
		if (!now.equals(this.nameFor)) {
			this.nameFor = now;
			this.name = ChatMatcher.namePattern(now);
		}
		return this.name;
	}

	/** Your own line, or one you sent: never highlighted, never a notification. */
	static boolean ownLine(String ownName, String sender, int type) {
		if (type == ChatMatcher.PRIVATE_OUT) {
			return true;
		}
		return (type == ChatMatcher.PUBLIC || type == ChatMatcher.CLAN) && ChatMatcher.sameName(sender, ownName);
	}

	/** Whether the line is highlighted: your name in it, or one of the words. */
	boolean highlights(String ownName, String sender, String message, int type) {
		if (ownLine(ownName, sender, type)) {
			return false;
		}
		if (this.highlightOwnName && ChatMatcher.finds(this.name(ownName), message)) {
			return true;
		}
		return ChatMatcher.finds(this.words(), message);
	}

	/**
	 * The desktop notification a line should raise, or null for none - RuneLite's onChatMessage
	 * and sendNotification. "Name wishes to trade with you.", a broadcast with its tags taken out,
	 * "Name: what they said".
	 */
	String notification(String ownName, String sender, String message, int type) {
		String who = ChatMatcher.displayName(sender);
		if (ChatMatcher.isTradeRequest(message, type)) {
			return this.notifyOnTrade ? who + " " + ChatMatcher.TRADE_TEXT : null;
		}
		if (ChatMatcher.isDuelRequest(message, type)) {
			return this.notifyOnDuel ? who + " " + ChatMatcher.DUEL_TEXT : null;
		}
		if (ChatMatcher.isBroadcast(message, type)) {
			if (this.notifyOnBroadcast) {
				return ChatMatcher.strip(message).trim();
			}
			// a broadcast that names you or a word is still worth hearing about, below
		}
		if (ownLine(ownName, sender, type)) {
			return null;
		}
		String said = who.length() > 0 ? who + ": " + ChatMatcher.strip(message) : ChatMatcher.strip(message);
		if ((type == ChatMatcher.PRIVATE_IN || type == ChatMatcher.PRIVATE_IN_STAFF) && this.notifyOnPM) {
			return said;
		}
		if (this.notifyOnOwnName && this.highlightOwnName && ChatMatcher.isPlayerChat(type)
			&& ChatMatcher.finds(this.name(ownName), message)) {
			return said;
		}
		if (this.notifyOnHighlight && ChatMatcher.finds(this.words(), message)) {
			return said;
		}
		return null;
	}

	private String ownName() {
		return this.ctx == null ? "" : this.ctx.getPlayerName();
	}

	@Override
	protected int chatLineColour(String sender, String message, int type) {
		return this.highlights(this.ownName(), sender, message, type) ? PluginConfig.parseColour(this.highlightColour) : -1;
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		String text = this.notification(this.ownName(), event.sender, event.message, event.type);
		if (text != null && text.length() > 0) {
			this.ctx.notifyDesktop(TITLE, text);
		}
	}
}
