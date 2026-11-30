package jagex2.client.plugin.event;

import java.util.ArrayList;
import java.util.List;

/**
 * The right-click menu is being built over a line in the chatbox, or over one of the buttons under
 * it (All, Game, Public, Private, Clan, Trade), and a plugin may add rows of its own: Chat history's
 * "Copy to clipboard" on a line and "Clear history" on a button. Posted every frame the cursor is
 * over one, as the menu is built, so a handler does as little as it can. API level 18.
 *
 * A ROW ADDED HERE DOES NOTHING IN THE CLIENT. It sends nothing to the server: choosing it posts a
 * {@link ChatMenuOptionClicked} to the plugins, and that is the whole of what it does. It is never
 * the left click either - a left click on a chat line or a chat button does what it always did,
 * and the row is only reached through the right-click menu.
 */
public final class ChatMenuOpening {

	/** {@link #tab} for a chat line rather than a button. */
	public static final int LINE = -1;

	/** The buttons under the chatbox, left to right, as {@link #tab} numbers them. */
	public static final String[] TAB_NAMES = { "All", "Game", "Public", "Private", "Clan", "Trade" };

	/** -1 ({@link #LINE}) for a chat line; otherwise the button, 0-5 as {@link #TAB_NAMES}. */
	public final int tab;

	/** The line's message, as {@link ChatMessage#id} numbered it; 0 for a button. */
	public final int messageId;

	/** The line's message type, as {@link ChatMessage#type}; -1 for a button. */
	public final int type;

	/** Who said it, with any icon tags; "" for a game message or a button. */
	public final String sender;

	/** The whole message as the chatbox shows it, every wrapped line joined; "" for a button. */
	public final String text;

	private List<String> options;

	public ChatMenuOpening(int tab, int messageId, int type, String sender, String text) {
		this.tab = tab;
		this.messageId = messageId;
		this.type = type;
		this.sender = sender == null ? "" : sender;
		this.text = text == null ? "" : text;
	}

	/** Whether the menu is over a chat line rather than a button. */
	public boolean isLine() {
		return this.tab == LINE;
	}

	/**
	 * Adds a row. On a button other than All the client puts the button's name in front of it, as
	 * RuneLite writes "Public: Clear history". Colour tags are taken out of the option, so a row
	 * cannot be dressed up as one of the game's. Rows are shown in the order added, top first.
	 */
	public void add(String option) {
		if (option == null || option.trim().length() == 0) {
			return;
		}
		if (this.options == null) {
			this.options = new ArrayList<String>(2);
		}
		String clean = option.trim().replace("@", "");
		if (!this.options.contains(clean)) {
			this.options.add(clean);
		}
	}

	/** What was added, top first. For the client, which puts them on the menu. */
	public List<String> options() {
		return this.options == null ? java.util.Collections.<String>emptyList() : this.options;
	}
}
