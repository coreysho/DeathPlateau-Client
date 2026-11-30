package jagex2.client.plugin.event;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The right-click menu is being built over a name on the friends list or the ignore list, and a
 * plugin may add rows of its own to it - Friend Notes' "Add Note". Level 18.
 *
 * ONLY THOSE TWO LISTS. A row added with {@link jagex2.client.plugin.Plugin#addPlayerMenuOption}
 * is offered on every player everywhere, in the world and in the chatbox as well; this is for a row
 * that belongs to the lists alone, and whose words can change with the name ("Add Note" on a friend
 * with none, "Edit Note" on one with one).
 *
 * A CHOSEN ROW ARRIVES AS {@link PlayerMenuOptionClicked}, with the word and the name, as a
 * player-menu row does. It does nothing in the client: nothing is sent to the server and nobody
 * moves. The client sorts every plugin row below its own, so a row added here is never the left
 * click - Message stays the left click on a friend and Remove on an ignored name.
 */
public final class FriendMenuOpening {

	/** The name as the list shows it: "Iron Zezima". Never null. */
	public final String name;

	/** True for the ignore list, false for the friends list. */
	public final boolean ignoreList;

	private List<String> rows;

	public FriendMenuOpening(String name, boolean ignoreList) {
		this.name = name == null ? "" : name;
		this.ignoreList = ignoreList;
	}

	/**
	 * A row, shown as "word name". The word cannot carry a colour tag, so it cannot be dressed up
	 * as one of the game's own rows; a word already added is not added twice.
	 */
	public void add(String option) {
		if (option == null) {
			return;
		}
		String word = option.trim().replace("@", "");
		if (word.length() == 0) {
			return;
		}
		if (this.rows == null) {
			this.rows = new ArrayList<String>(2);
		}
		if (!this.rows.contains(word)) {
			this.rows.add(word);
		}
	}

	/** The words added, top first. */
	public List<String> rows() {
		return this.rows == null ? Collections.<String>emptyList() : this.rows;
	}
}
