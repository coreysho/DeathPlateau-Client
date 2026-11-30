package jagex2.client.plugin.event;

/**
 * A player chose a row a plugin added with {@link ChatMenuOpening#add}, on a chat line or one of
 * the buttons under the chatbox. Nothing else happens: the row sends nothing and does nothing in
 * the client, so this event is the whole of what clicking it does. API level 18.
 *
 * The line is the one the menu was opened on, read when the menu was built - the menu is not
 * rebuilt while it is open, so it is the line the player saw the row on, even if newer messages
 * have pushed it up since.
 */
public final class ChatMenuOptionClicked {

	/** The option, as the plugin added it: "Copy to clipboard". */
	public final String option;

	/** As {@link ChatMenuOpening}: the button (-1 for a line), the message, its type, sender and text. */
	public final int tab;
	public final int messageId;
	public final int type;
	public final String sender;
	public final String text;

	public ChatMenuOptionClicked(String option, int tab, int messageId, int type, String sender, String text) {
		this.option = option == null ? "" : option;
		this.tab = tab;
		this.messageId = messageId;
		this.type = type;
		this.sender = sender == null ? "" : sender;
		this.text = text == null ? "" : text;
	}

	/** Whether it was chosen on a chat line rather than a button. */
	public boolean isLine() {
		return this.tab == ChatMenuOpening.LINE;
	}
}
