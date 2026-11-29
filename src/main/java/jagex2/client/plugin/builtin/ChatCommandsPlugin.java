package jagex2.client.plugin.builtin;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.ClientTick;

/**
 * RuneLite's Chat Commands: somebody types "!lvl wc" in public chat, a private message or the clan
 * channel, and the line becomes their Woodcutting level, read off the hiscores.
 *
 * WHOSE FIGURES. The person who said it - the sender of the line, or for a private message going
 * out, you - looked up on the site's /hiscores/lookup, the answer the Hiscores page reads.
 *
 * THE LINE IS REWRITTEN ON THIS SCREEN. As in RuneLite, every player running the plugin looks the
 * sender up and replaces the command with the answer in their own chatbox; nothing is sent, and a
 * player without it sees "!lvl wc". A line whose player the site does not know is left as typed.
 *
 * THE RULES ARE ChatCommands AND ChatLookups, with no client under them. This class is the settings,
 * the thread the site is asked on, and putting the answer into the line.
 */
@PluginDescriptor(
	name = "Chat commands",
	description = "Answers !lvl, !total, !qp, !kc, !cl and !cmb in chat with the player's hiscores",
	key = "chat-commands",
	enabledByDefault = true,
	apiLevel = 15
)
public final class ChatCommandsPlugin extends Plugin {

	@ConfigItem(keyName = "lvl", name = "Level command",
		description = "!lvl and a skill: its level, experience and rank.")
	public boolean lvl = true;

	@ConfigItem(keyName = "total", name = "Total level command",
		description = "!total: total level, experience and rank.")
	public boolean total = true;

	@ConfigItem(keyName = "qp", name = "QP command",
		description = "!qp: quest points.")
	public boolean qp = true;

	@ConfigItem(keyName = "killcount", name = "KC command",
		description = "!kc and a boss: their kill count.")
	public boolean killcount = true;

	@ConfigItem(keyName = "collectionLog", name = "Collection log command",
		description = "!cl: how full their collection log is.")
	public boolean collectionLog = true;

	@ConfigItem(keyName = "cmb", name = "Combat level command",
		description = "!cmb: combat level and the combat skills.")
	public boolean cmb = true;

	/** A line waiting for its answer: its number in the chatbox and what it asked. */
	static final class Waiter {

		final int messageId;
		final ChatCommands.Command command;

		Waiter(int messageId, ChatCommands.Command command) {
			this.messageId = messageId;
			this.command = command;
		}
	}

	private ExecutorService pool;
	private ChatLookups lookups;

	/** Where the site is, read once at start on the game thread for the fetch threads to use. */
	private volatile String site = "";

	/** How the site is asked. HiscorePlugin's own fetch; the test puts a counting one here. */
	ChatLookups.Fetcher fetcher = new ChatLookups.Fetcher() {

		public HiscorePlugin.Answer fetch(String name) {
			return HiscorePlugin.fetch(ChatCommandsPlugin.this.site, name);
		}
	};

	@Override
	protected void startUp() {
		this.site = this.ctx == null ? "" : this.ctx.getSiteUrl();
		this.pool = Executors.newFixedThreadPool(2, new ThreadFactory() {

			public Thread newThread(Runnable r) {
				Thread t = new Thread(r, "chat-commands");
				t.setDaemon(true);
				return t;
			}
		});
		this.lookups = new ChatLookups(new ChatLookups.Fetcher() {

			public HiscorePlugin.Answer fetch(String name) {
				return ChatCommandsPlugin.this.fetcher.fetch(name);
			}
		}, this.pool);
	}

	@Override
	protected void shutDown() {
		if (this.pool != null) {
			this.pool.shutdownNow();
			this.pool = null;
		}
		this.lookups = null;
	}

	/** Whether the setting for this command is on. */
	boolean allowed(ChatCommands.Command command) {
		switch (command.kind) {
			case ChatCommands.LEVEL:
				return this.lvl;
			case ChatCommands.TOTAL:
				return this.total;
			case ChatCommands.QUEST_POINTS:
				return this.qp;
			case ChatCommands.KILL_COUNT:
				return this.killcount;
			case ChatCommands.COLLECTION_LOG:
				return this.collectionLog;
			case ChatCommands.COMBAT:
				return this.cmb;
			default:
				return false;
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (this.lookups == null || !ChatCommands.isChat(event.type) || event.id <= 0) {
			return;
		}
		ChatCommands.Command command = ChatCommands.parse(event.message);
		if (command == null || !this.allowed(command)) {
			return;
		}
		String self = this.ctx == null ? "" : this.ctx.getPlayerName();
		String who = ChatCommands.asker(event.sender, event.type, self);
		if (who.length() == 0) {
			return;
		}
		this.lookups.ask(who, new Waiter(event.id, command), System.currentTimeMillis());
	}

	@Subscribe
	public void onClientTick(ClientTick tick) {
		if (this.lookups == null) {
			return;
		}
		List<ChatLookups.Ready> done = this.lookups.drain(System.currentTimeMillis());
		for (int i = 0; i < done.size(); i++) {
			ChatLookups.Ready ready = done.get(i);
			Waiter waiter = (Waiter) ready.waiter;
			String text = ChatCommands.answer(waiter.command, ready.answer.player);
			if (text != null && this.ctx != null) {
				this.ctx.editChatMessage(waiter.messageId, text);
			}
		}
	}

	/** For the test: names being fetched right now. */
	int inFlight() {
		return this.lookups == null ? 0 : this.lookups.inFlight();
	}
}
