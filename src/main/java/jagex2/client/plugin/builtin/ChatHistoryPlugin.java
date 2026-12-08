package jagex2.client.plugin.builtin;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMenuOpening;
import jagex2.client.plugin.event.ChatMenuOptionClicked;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.KeyPressed;

/**
 * RuneLite's Chat History: the chatbox keeps its conversation across a logout or a world hop, Tab
 * cycles who a private message goes to, and two right-click rows - "Copy to clipboard" on a chat
 * line, "Clear history" on the buttons under the chatbox.
 *
 * WHAT IS RUNELITE'S. The four settings, their names, wording and defaults; the hundred messages
 * kept (an evicting queue of 100); which kinds are kept - public chat, private messages in and
 * out, and the clan channel, never game messages; that they come back when the game's welcome
 * line arrives, after it; that the list is kept for the client's session, not on disk; that
 * Clear history on All or Private also forgets the private message contacts; Tab going back
 * through the last five people you swapped private messages with, newest first, wrapping round;
 * and Copy to clipboard copying the message's words without its sender or its colour tags.
 *
 * WHAT IS DIFFERENT. The welcome line is this server's, "Welcome to Death Plateau." (content
 * login.rs2). RuneLite adds Clear history only to the tabs the game gives none; this game's
 * buttons have none at all, so every one gets it, and each clears the kinds its button shows.
 * Copy to clipboard is on every chat line, game messages included, where RuneLite has it only on
 * the lines that carry the game's Report option - here a line's rows are never its left click, so
 * a game message can have one. Tab only cycles once a private message is open; the client's own
 * Tab, which opens one to whoever last messaged you, is left as it was.
 */
@PluginDescriptor(
	name = "Chat history",
	description = "Keeps your chat across logouts and world hops, cycles private message targets with Tab, and adds Copy to clipboard and Clear history",
	key = "chat-history",
	apiLevel = 25
)
public final class ChatHistoryPlugin extends Plugin {

	@ConfigItem(keyName = "retainChatHistory", name = "Retain chat history",
		description = "Retains chat history when logging in/out or world hopping.")
	public boolean retainChatHistory = true;

	@ConfigItem(keyName = "pmTargetCycling", name = "PM target cycling",
		description = "Pressing tab while sending a PM will cycle the target username based on PM history.")
	public boolean pmTargetCycling = true;

	@ConfigItem(keyName = "copyToClipboard", name = "Copy to clipboard",
		description = "Add option on chat messages to copy them to clipboard.")
	public boolean copyToClipboard = true;

	@ConfigItem(keyName = "clearHistory", name = "Clear history option for all tabs",
		description = "Add 'Clear history' option chatbox tab buttons.")
	public boolean clearHistory = true;

	/** RuneLite's EvictingQueue size: the client keeps a hundred chat lines, so this keeps a hundred messages. */
	static final int CAPACITY = 100;

	/** RuneLite's FRIENDS_MAX_SIZE: how many private message contacts Tab cycles through. */
	static final int FRIENDS_MAX = 5;

	/**
	 * The game's welcome line, sent by [login,_] on every login and on no other occasion:
	 * DeathPlateau-Content scripts/login_logout/scripts/login.rs2:2, mes("Welcome to Death Plateau.").
	 * RuneLite restores on its game's "Welcome to Old School RuneScape".
	 */
	static final String WELCOME = "Welcome to Death Plateau";

	/** The client's code for Tab (Client.handleInput's "key == 9", its Tab reply). */
	static final int TAB = 9;

	static final String COPY = "Copy to clipboard";
	static final String CLEAR = "Clear history";

	/** Client.java's message types (Client.addMessage callers). */
	static final int GAME = 0;
	static final int PUBLIC_STAFF = 1;
	static final int PUBLIC = 2;
	static final int PRIVATE_IN = 3;
	static final int TRADE_REQUEST = 4;
	static final int PRIVATE_NOTICE = 5;
	static final int PRIVATE_OUT = 6;
	static final int PRIVATE_IN_STAFF = 7;
	static final int DUEL_REQUEST = 8;
	static final int CLAN = 11;

	/**
	 * What each button under the chatbox shows, and so what its Clear history clears - All, Game,
	 * Public, Private, Clan, Trade, as ChatMenuOpening.TAB_NAMES. The draw loop in
	 * Client.drawChatback is the authority: Game lists type 0 only (chatFilter 1), Private draws
	 * 3, 5, 6 and 7, Trade draws 4 and 8.
	 */
	static final int[][] TAB_TYPES = {
		{ GAME, PUBLIC_STAFF, PUBLIC, PRIVATE_IN, TRADE_REQUEST, PRIVATE_NOTICE, PRIVATE_OUT, PRIVATE_IN_STAFF, DUEL_REQUEST, CLAN },
		{ GAME },
		{ PUBLIC_STAFF, PUBLIC },
		{ PRIVATE_IN, PRIVATE_NOTICE, PRIVATE_OUT, PRIVATE_IN_STAFF },
		{ CLAN },
		{ TRADE_REQUEST, DUEL_REQUEST },
	};

	static final int TAB_ALL = 0;
	static final int TAB_PRIVATE = 3;

	/**
	 * One message kept: who, what, its type, a clan line's channel, and when it arrived - so a line put
	 * back after a login keeps its chat timestamp (API 25) rather than taking the time of the login.
	 */
	static final class Line {
		final String sender;
		final String text;
		final int type;
		final String channel;
		final long time;

		Line(String sender, String text, int type, String channel) {
			this(sender, text, type, channel, 0L);
		}

		Line(String sender, String text, int type, String channel, long time) {
			this.sender = sender;
			this.text = text;
			this.type = type;
			this.channel = channel;
			this.time = time;
		}
	}

	private final ArrayDeque<Line> queue = new ArrayDeque<Line>();

	/** Private message contacts, oldest first, newest last - RuneLite's deque. */
	private final ArrayDeque<String> friends = new ArrayDeque<String>();

	/** Where a copy goes. The system clipboard; the test puts its own here. */
	interface Clipboard {
		boolean copy(String text);
	}

	Clipboard clipboard = new Clipboard() {

		public boolean copy(String text) {
			try {
				java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
					.setContents(new java.awt.datatransfer.StringSelection(text), null);
				return true;
			} catch (Throwable error) {
				// a headless client has no clipboard; the row simply does nothing there
				return false;
			}
		}
	};

	@Override
	protected void shutDown() {
		this.queue.clear();
		this.friends.clear();
	}

	// ------------------------------------------------------------------ what is kept

	/** RuneLite's list: public, staff public, private in (both) and out, and the clan channel. */
	static boolean kept(int type) {
		return type == PUBLIC || type == PUBLIC_STAFF || type == PRIVATE_IN || type == PRIVATE_IN_STAFF
			|| type == PRIVATE_OUT || type == CLAN;
	}

	static boolean isWelcome(int type, String message) {
		return type == GAME && message != null && message.regionMatches(true, 0, WELCOME, 0, WELCOME.length());
	}

	/** Keeps one message, dropping the oldest past a hundred. */
	void remember(String sender, String text, int type, String channel) {
		this.remember(sender, text, type, channel, System.currentTimeMillis());
	}

	void remember(String sender, String text, int type, String channel, long time) {
		if (!kept(type) || text == null) {
			return;
		}
		if (this.queue.size() >= CAPACITY) {
			this.queue.removeFirst();
		}
		this.queue.addLast(new Line(sender == null ? "" : sender, text, type, channel == null ? "" : channel, time));
		if (type == PRIVATE_IN || type == PRIVATE_IN_STAFF || type == PRIVATE_OUT) {
			this.rememberFriend(sender);
		}
	}

	/** A private message contact moves to the newest end; the oldest goes past five. */
	void rememberFriend(String sender) {
		String name = ChatMatcher.displayName(sender);
		if (name.length() == 0) {
			return;
		}
		for (Iterator<String> it = this.friends.iterator(); it.hasNext();) {
			if (it.next().equalsIgnoreCase(name)) {
				it.remove();
			}
		}
		if (this.friends.size() >= FRIENDS_MAX) {
			this.friends.removeFirst();
		}
		this.friends.addLast(name);
	}

	List<Line> kept() {
		return new ArrayList<Line>(this.queue);
	}

	List<String> contacts() {
		return new ArrayList<String>(this.friends);
	}

	// ------------------------------------------------------------------ Tab

	/**
	 * Who Tab moves to from {@code current}: RuneLite's findPreviousFriend. The contacts newest
	 * first; the one after the current target, wrapping from the oldest back to the newest; the
	 * newest when the current target is not in the list. Null when there are no contacts.
	 */
	String previousFriend(String current) {
		if (this.friends.isEmpty()) {
			return null;
		}
		String name = ChatMatcher.displayName(current);
		Iterator<String> it = this.friends.descendingIterator();
		while (it.hasNext()) {
			if (it.next().equalsIgnoreCase(name)) {
				return it.hasNext() ? it.next() : this.friends.getLast();
			}
		}
		return this.friends.getLast();
	}

	// ------------------------------------------------------------------ Clear history

	/** RuneLite's clearChatboxHistory: forget the tab's kinds here and take them out of the chatbox. */
	void clear(int tab) {
		if (tab < 0 || tab >= TAB_TYPES.length) {
			return;
		}
		int[] types = TAB_TYPES[tab];
		if (tab == TAB_ALL || tab == TAB_PRIVATE) {
			this.friends.clear();
		}
		for (Iterator<Line> it = this.queue.iterator(); it.hasNext();) {
			int type = it.next().type;
			for (int i = 0; i < types.length; i++) {
				if (types[i] == type) {
					it.remove();
					break;
				}
			}
		}
		if (this.ctx != null) {
			this.ctx.clearChatMessages(types);
		}
	}

	/** What Copy to clipboard copies: the words, without colour tags or icons - RuneLite's Text.removeTags. */
	static String copyText(String text) {
		return ChatMatcher.strip(text).replaceAll(" +", " ").trim();
	}

	// ------------------------------------------------------------------ events

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (isWelcome(event.type, event.message)) {
			if (this.retainChatHistory) {
				// After the welcome line, as RuneLite's: the chatbox was emptied by the login.
				List<Line> lines = this.kept();
				for (int i = 0; i < lines.size(); i++) {
					Line line = lines.get(i);
					this.ctx.restoreChatMessage(line.sender, line.text, line.type, line.channel, line.time);
				}
			}
			return;
		}
		if (!kept(event.type)) {
			return;
		}
		String channel = event.type == CLAN && this.ctx != null ? this.ctx.getChatChannel(event.id) : "";
		// when it arrived, as the chatbox has it, for a timestamp on the line put back
		long time = this.ctx != null ? this.ctx.getChatMessageTime(event.id) : 0L;
		this.remember(event.sender, event.message, event.type, channel, time > 0L ? time : System.currentTimeMillis());
	}

	@Subscribe
	public void onKeyPressed(KeyPressed event) {
		if (event.key != TAB || !this.pmTargetCycling) {
			return;
		}
		String current = this.ctx.getPrivateMessageTarget();
		if (current.length() == 0) {
			return;                                   // no private message open: the client's own Tab
		}
		String next = this.previousFriend(current);
		if (next != null && this.ctx.setPrivateMessageTarget(next)) {
			event.consume();
		}
	}

	@Subscribe
	public void onChatMenuOpening(ChatMenuOpening event) {
		if (event.isLine()) {
			if (this.copyToClipboard && copyText(event.text).length() > 0) {
				event.add(COPY);
			}
		} else if (this.clearHistory) {
			event.add(CLEAR);
		}
	}

	@Subscribe
	public void onChatMenuOptionClicked(ChatMenuOptionClicked event) {
		if (event.isLine() && COPY.equals(event.option)) {
			this.clipboard.copy(copyText(event.text));
		} else if (!event.isLine() && CLEAR.equals(event.option)) {
			this.clear(event.tab);
		}
	}
}
