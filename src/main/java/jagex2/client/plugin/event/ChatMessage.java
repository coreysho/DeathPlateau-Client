package jagex2.client.plugin.event;

/**
 * A line arriving in the chatbox. Posted from Client.addMessage, the one choke point every kind of
 * message funnels through: public chat, private messages in and out, npc dialogue, game messages,
 * trade and duel requests.
 *
 * The message is reported, not offered for editing - by the time this fires the line is already on
 * its way into the chat buffer. A plugin that wants to change what the line SAYS afterwards - the
 * Chat Commands plugin, answering "!lvl wc" - does it with PluginContext.editChatMessage and the
 * {@link #id} below, on this screen only.
 */
public final class ChatMessage {

	/** Who said it, or "" for a game message. May still carry @cr@ icon tags. */
	public final String sender;

	/** The text, with its colour/icon tags still in it. */
	public final String message;

	/** The client's message type: 0 game, 2 public, 3 private in, 6 private out, and so on. */
	public final int type;

	public ChatMessage(String sender, String message, int type) {
		this(sender, message, type, 0);
	}

	/**
	 * The client's number for this message, for PluginContext.editChatMessage (API level 15).
	 * Every message has its own; 0 is none, and a rewrite asked of it does nothing.
	 */
	public final int id;

	/** Chat Commands: the same, with the number the chatbox gave the message. */
	public ChatMessage(String sender, String message, int type, int id) {
		this.sender = sender;
		this.message = message;
		this.type = type;
		this.id = id;
	}
}
