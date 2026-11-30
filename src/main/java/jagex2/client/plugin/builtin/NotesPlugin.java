package jagex2.client.plugin.builtin;

import jagex2.client.plugin.ConfigList;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;

/**
 * A page on the sidebar with one box of free text in it, kept across restarts. RuneLite's Notes.
 *
 * WHAT IS RUNELITE'S. The page itself, named "Notes", and nothing on it under the sidebar's
 * heading but the box: no buttons, no rows. The box wraps at words, Tab indents by two, and
 * Ctrl+Z and Ctrl+Y undo and redo up to 500 steps. The note is ONE note, the same whichever account is logged in and
 * there on the login screen too, because RuneLite keeps it in its config and not per account.
 *
 * WHAT IS DIFFERENT. RuneLite saves when the box loses focus and only then, so a client closed
 * mid-sentence loses the sentence; this saves a moment after the typing stops as well. The note is
 * a file in the plugin's own folder rather than a config entry, since the client's settings file
 * keeps one line per setting and a note has many.
 */
@PluginDescriptor(
	name = "Notes",
	description = "Enable the Notes panel",
	key = "notes",
	apiLevel = 18
)
public final class NotesPlugin extends Plugin {

	/** RuneLite's tooltip for its rail button, and the page's heading. */
	static final String TITLE = "Notes";

	/** The one file the note is kept in. */
	static final String FILE = "notes.txt";

	/** What the box holds, as last saved. */
	String notesData = "";

	/** The note changed: kept, and written out if it is different from what is on disk. */
	void setNotes(String text) {
		String next = text == null ? "" : text;
		if (next.equals(this.notesData)) {
			return;
		}
		this.notesData = next;
		this.writeData(FILE, next);
	}

	final ConfigList page = new ConfigList() {

		@Override
		public int size() {
			return 0;
		}

		@Override
		public String label(int index) {
			return null;
		}

		@Override
		public boolean textArea() {
			return true;
		}

		@Override
		public String textAreaText() {
			return NotesPlugin.this.notesData;
		}

		@Override
		public void onTextArea(String text) {
			NotesPlugin.this.setNotes(text);
		}
	};

	@Override
	protected void startUp() {
		this.notesData = this.readData(FILE);
		this.addPanel(TITLE, "note", this.page);
	}
}
