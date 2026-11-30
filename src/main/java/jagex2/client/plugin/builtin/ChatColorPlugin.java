package jagex2.client.plugin.builtin;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;

/**
 * RuneLite's Chat Color (its ChatColorConfig): a colour of the player's own for each kind of chat
 * line, and for the names on them.
 *
 * WHAT IS RUNELITE'S. The idea and the split - a colour for a line's words and separate ones for
 * the names: usernames, private chat usernames, clan chat usernames, a friend's name in public
 * chat and your own - and RuneLite's names and wording for every kind this game has. Like
 * RuneLite's, it changes how a line looks and nothing else, and a line Chat notifications has
 * highlighted keeps its highlight.
 *
 * WHAT THIS GAME HAS, read off Client.drawChatback, which draws every kind in its own colour:
 * public chat (types 1 and 2, blue words), private messages received (3 and 7) and sent (6), with
 * the friend logged-in / logged-out notices (5) in the received colour as the game draws them,
 * the clan channel (11, "[channel] name: words"), trade requests (4) and duel requests (8), each
 * drawn as one line, and game messages (0). Examine is a game message too; the client marks the
 * ones it writes itself - an object's or a piece of scenery's - so they can have a colour of their
 * own. Each default below is the colour the game draws that part in, so turning the plugin on
 * changes nothing until a colour is picked.
 *
 * WHAT IS LEFT OUT, because this game does not have it. Friends chat and guest clan chat (this
 * game has one channel, which it calls clan chat); autochat; RuneLite's trade chat, a channel
 * that does not exist here (trade REQUESTS do, and have a colour); a separate server message
 * colour (the welcome line is an ordinary game message here, so it takes Game message's); and
 * Filtered. The "highlight" colours are left out too: RuneLite recolours the &lt;col&gt; spans in a
 * line, but this client's game messages carry the server's own fixed colour tags, which there is
 * no way to draw in a colour of the player's - and Chat notifications has its own highlight
 * colour for chat. RuneLite's opaque and transparent sets are one set here: this client has one
 * chatbox, drawn the same in every layout. The split private chat over the game view keeps the
 * client's own colours, as it has its own shadowed style.
 */
@PluginDescriptor(
	name = "Chat colour",
	description = "Your own colours for public, private, clan, trade, duel, game and examine lines, and for the names on them",
	key = "chat-color",
	apiLevel = 18
)
public final class ChatColorPlugin extends Plugin {

	// ---- each default is what Client.drawChatback draws, so on with defaults is no change

	@ConfigItem(keyName = "opaquePublicChat", name = "Public chat", colour = true,
		description = "Color of public chat.")
	public String opaquePublicChat = "0000FF";

	@ConfigItem(keyName = "opaquePrivateMessageSent", name = "Sent private messages", colour = true,
		description = "Color of private messages you've sent.")
	public String opaquePrivateMessageSent = "800000";

	@ConfigItem(keyName = "opaquePrivateMessageReceived", name = "Received private messages", colour = true,
		description = "Color of private messages you've received, and of friends logging in and out.")
	public String opaquePrivateMessageReceived = "800000";

	@ConfigItem(keyName = "opaqueClanMessage", name = "Clan chat message", colour = true,
		description = "Color of clan chat messages.")
	public String opaqueClanMessage = "7F0000";

	@ConfigItem(keyName = "opaqueTradeRequest", name = "Trade requests", colour = true,
		description = "Color of a player's request to trade with you.")
	public String opaqueTradeRequest = "800080";

	@ConfigItem(keyName = "opaqueDuelRequest", name = "Duel requests", colour = true,
		description = "Color of a player's challenge to a duel.")
	public String opaqueDuelRequest = "7E3200";

	@ConfigItem(keyName = "opaqueGameMessage", name = "Game message", colour = true,
		description = "Color of game messages.")
	public String opaqueGameMessage = "000000";

	@ConfigItem(keyName = "opaqueExamine", name = "Examine", colour = true,
		description = "Color of examine text.")
	public String opaqueExamine = "000000";

	@ConfigItem(keyName = "opaqueUsername", name = "Usernames", colour = true,
		description = "Color of usernames.")
	public String opaqueUsername = "000000";

	@ConfigItem(keyName = "opaquePrivateUsernames", name = "Private chat usernames", colour = true,
		description = "Color of usernames in private chat.")
	public String opaquePrivateUsernames = "000000";

	@ConfigItem(keyName = "opaqueClanChatChannelName", name = "Clan chat channel name", colour = true,
		description = "Color of clan chat channel name.")
	public String opaqueClanChatChannelName = "0000FF";

	@ConfigItem(keyName = "opaqueClanChatUsernames", name = "Clan chat usernames", colour = true,
		description = "Color of usernames in clan chat.")
	public String opaqueClanChatUsernames = "000000";

	@ConfigItem(keyName = "opaquePublicFriendUsernames", name = "Public friend usernames", colour = true,
		description = "Color of friend usernames in public chat.")
	public String opaquePublicFriendUsernames = "000000";

	@ConfigItem(keyName = "opaquePlayerUsername", name = "Your username", colour = true,
		description = "Color of your username.")
	public String opaquePlayerUsername = "000000";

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

	/** Who a name is. The client, through ctx; the test puts its own here. */
	interface People {
		boolean isSelf(String name);

		boolean isFriend(String name);
	}

	People people = new People() {

		public boolean isSelf(String name) {
			return ChatColorPlugin.this.ctx != null && ChatMatcher.sameName(name, ChatColorPlugin.this.ctx.getPlayerName());
		}

		public boolean isFriend(String name) {
			return ChatColorPlugin.this.ctx != null && ChatColorPlugin.this.ctx.isFriend(name);
		}
	};

	/** The setting a line's words are drawn in, by its kind; null for a kind this does not colour. */
	String textSetting(int type, boolean examine) {
		switch (type) {
			case GAME:
				return examine ? this.opaqueExamine : this.opaqueGameMessage;
			case PUBLIC:
			case PUBLIC_STAFF:
				return this.opaquePublicChat;
			case PRIVATE_IN:
			case PRIVATE_IN_STAFF:
			case PRIVATE_NOTICE:
				return this.opaquePrivateMessageReceived;
			case PRIVATE_OUT:
				return this.opaquePrivateMessageSent;
			case CLAN:
				return this.opaqueClanMessage;
			case TRADE_REQUEST:
				return this.opaqueTradeRequest;
			case DUEL_REQUEST:
				return this.opaqueDuelRequest;
			default:
				return null;
		}
	}

	/**
	 * The setting a line's name is drawn in. Your own name first, wherever it is said in public or
	 * the clan channel; then a friend's in public chat; then the kind's own usernames colour.
	 */
	String nameSetting(int type, String sender) {
		switch (type) {
			case PUBLIC:
			case PUBLIC_STAFF:
				if (this.people.isSelf(sender)) {
					return this.opaquePlayerUsername;
				}
				return this.people.isFriend(sender) ? this.opaquePublicFriendUsernames : this.opaqueUsername;
			case CLAN:
				return this.people.isSelf(sender) ? this.opaquePlayerUsername : this.opaqueClanChatUsernames;
			case PRIVATE_IN:
			case PRIVATE_IN_STAFF:
			case PRIVATE_OUT:
				return this.opaquePrivateUsernames;
			default:
				return null;
		}
	}

	/** The colour for one part of a line, or -1 to leave it. */
	int colour(int type, boolean examine, int part, String sender) {
		String setting;
		if (part == CHAT_TEXT) {
			setting = this.textSetting(type, examine);
		} else if (part == CHAT_NAME) {
			setting = this.nameSetting(type, sender);
		} else if (part == CHAT_CHANNEL) {
			setting = type == CLAN ? this.opaqueClanChatChannelName : null;
		} else {
			setting = null;
		}
		return setting == null ? -1 : PluginConfig.parseColour(setting);
	}

	@Override
	protected int chatPartColour(int type, boolean examine, int part, String sender) {
		return this.colour(type, examine, part, sender);
	}

	// ---- the chatbox is a picture kept between frames: redraw it when a colour changes

	private String drawnWith;

	String signature() {
		return this.opaquePublicChat + this.opaquePrivateMessageSent + this.opaquePrivateMessageReceived
			+ this.opaqueClanMessage + this.opaqueTradeRequest + this.opaqueDuelRequest + this.opaqueGameMessage
			+ this.opaqueExamine + this.opaqueUsername + this.opaquePrivateUsernames + this.opaqueClanChatChannelName
			+ this.opaqueClanChatUsernames + this.opaquePublicFriendUsernames + this.opaquePlayerUsername;
	}

	@Override
	protected void startUp() {
		this.drawnWith = this.signature();
		this.ctx.requestChatRedraw();
	}

	@Override
	protected void shutDown() {
		this.ctx.requestChatRedraw();
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		String now = this.signature();
		if (!now.equals(this.drawnWith)) {
			this.drawnWith = now;
			this.ctx.requestChatRedraw();
		}
	}
}
