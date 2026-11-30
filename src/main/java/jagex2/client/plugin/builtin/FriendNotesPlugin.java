package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.SocialListRow;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.FriendMenuOpening;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.PlayerMenuOptionClicked;

/**
 * Notes about the people on your friends and ignore lists. RuneLite's Friend Notes.
 *
 * WHAT IS RUNELITE'S. The menu row on a name in either list, "Add Note" on a name without one and
 * "Edit Note" on a name with one; the note typed into the game's own input box with what is
 * already written filled in, "Zezima's Notes" above it and the limit beside it; an empty line
 * taking the note away; the note shown in RuneLite's tooltip while the name is hovered, but not
 * while a menu is open; a small icon after the name of everyone who has a note, which the one
 * setting, "Show icons", turns off; and a friend's note deleted when the friend is removed.
 *
 * WHAT IS DIFFERENT. The limit is 80 characters, not RuneLite's 128: that is what the game's own
 * input box takes (Client.PLUGIN_INPUT_MAX, the same 80 its "Enter name" and private message boxes
 * allow), and a line much longer would run off the chatbox. The box takes the keys the game's box
 * takes, so no curly braces, bar or tilde. The prompt is one line where RuneLite's is two, as the
 * game's box has one line for it. Notes are kept per account in a file of the plugin's own, where
 * RuneLite keeps them in its config shared by every account. The icon is drawn rather than loaded
 * from a picture, as the client ships none, and there is nothing here for a name change to carry a
 * note across - 2006 had no name changes.
 *
 * THE LISTS. friends.if and ignore.if (DeathPlateau-Content scripts/interfaces) are scroll layers
 * of text components the client fills in by client code: 1-100 and 701-800 the friends' names
 * (friends.if com_26, x=7 width=100, with the world beside it at x=110), 401-500 the ignored
 * (ignore.if com_26, width=153). A note follows the NAME, not the row, so it stays with its friend
 * when the list reorders itself by who is online.
 */
@PluginDescriptor(
	name = "Friend Notes",
	description = "Store notes about your friends",
	key = "friend-notes",
	apiLevel = 18
)
public final class FriendNotesPlugin extends Plugin {

	static final String ADD_NOTE = "Add Note";
	static final String EDIT_NOTE = "Edit Note";

	/** The game's input box's own limit (Client.PLUGIN_INPUT_MAX). RuneLite's is 128. */
	static final int CHARACTER_LIMIT = 80;

	/** RuneLite's "%s's Notes<br>(Limit %s Characters)", on the one line the game's box has. */
	static final String NOTE_PROMPT_FORMAT = "%s's Notes (Limit %s Characters)";

	/**
	 * RuneLite's key, name and default. Its description, "Show icons on friend or ignore list.",
	 * is one word too long for a switch's row in the settings page, which shows a switch's
	 * description on one line and drops "list." off the end; this says the same in a line that fits.
	 */
	@ConfigItem(keyName = "showIcons", name = "Show icons", description = "Mark names that have a note.")
	public boolean showIcons = true;

	// ------------------------------------------------------------------ the notes

	/** Name key (see {@link #key}) -> note. A TreeMap so the file is written in the same order every time. */
	final Map<String, String> notes = new TreeMap<String, String>();

	/** The account the notes belong to, "" before one is known. */
	String account = "";

	/**
	 * A name as the game compares names: case and the space/underscore difference do not count,
	 * as a name's base-37 form ignores them (JString.toBase37). "Iron Zezima" and "iron_zezima"
	 * are one person.
	 */
	static String key(String name) {
		if (name == null) {
			return "";
		}
		StringBuilder out = new StringBuilder(name.length());
		String trimmed = name.replace('\u00A0', ' ').trim().toLowerCase(java.util.Locale.ROOT);
		for (int i = 0; i < trimmed.length(); i++) {
			char c = trimmed.charAt(i);
			out.append(c == ' ' || c == '-' ? '_' : c);
		}
		return out.toString();
	}

	/** The note on this name, or null for none. */
	String noteFor(String name) {
		return this.notes.get(key(name));
	}

	/**
	 * Sets a name's note, or takes it away for an empty one, as RuneLite's setFriendNote does.
	 * The note is cleaned as RuneLite cleans it (tags out, trimmed) and kept to the limit.
	 */
	void setNote(String name, String note) {
		String k = key(name);
		if (k.length() == 0) {
			return;
		}
		String clean = clean(note);
		if (clean.length() == 0) {
			this.notes.remove(k);
		} else {
			this.notes.put(k, clean);
		}
		this.save();
		if (this.ctx != null) {
			// the icons are drawn into the cached sidebar, so it is painted again with this one
			this.ctx.requestSidebarRedraw();
		}
	}

	/**
	 * A note as it may be kept: colour tags out (RuneLite's Text.removeTags), only characters the
	 * game's font can draw, trimmed, and no longer than the limit.
	 */
	static String clean(String note) {
		if (note == null) {
			return "";
		}
		String text = note.replaceAll("@[a-zA-Z0-9]{3}@", "");
		StringBuilder out = new StringBuilder(text.length());
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			out.append(c >= ' ' && c <= '~' ? c : ' ');
		}
		String trimmed = out.toString().trim();
		return trimmed.length() > CHARACTER_LIMIT ? trimmed.substring(0, CHARACTER_LIMIT).trim() : trimmed;
	}

	// ------------------------------------------------------------------ the menu

	/** "Add Note" on a name without one, "Edit Note" on a name with one, on either list. */
	@Subscribe
	public void onFriendMenuOpening(FriendMenuOpening event) {
		if (this.account.length() == 0) {
			return;
		}
		event.add(this.noteFor(event.name) == null ? ADD_NOTE : EDIT_NOTE);
	}

	/** The row chosen: the game's input box, with the note so far already typed in. */
	@Subscribe
	public void onPlayerMenuOptionClicked(PlayerMenuOptionClicked event) {
		if (!ADD_NOTE.equals(event.option) && !EDIT_NOTE.equals(event.option) || this.account.length() == 0) {
			return;                                      // another plugin's row
		}
		final String name = event.playerName;
		String note = this.noteFor(name);
		this.openTextInput(prompt(name), note == null ? "" : note, new java.util.function.Consumer<String>() {

			public void accept(String typed) {
				FriendNotesPlugin.this.setNote(name, typed);
			}
		});
	}

	static String prompt(String name) {
		return String.format(NOTE_PROMPT_FORMAT, name, CHARACTER_LIMIT);
	}

	// ------------------------------------------------------------------ a friend removed

	/** The friends list as it was last tick, or null while it was not loaded. */
	private List<String> lastFriends;

	/**
	 * A name on the list last tick and gone from it now has been removed, and its note goes with
	 * it, as RuneLite's onRemovedFriend. Compared only between two LOADED lists: the list is empty
	 * while it loads, and taking that for "everybody was removed" would wipe every note at login.
	 */
	void watchFriends(List<String> now) {
		if (now == null) {
			this.lastFriends = null;
			return;
		}
		List<String> before = this.lastFriends;
		this.lastFriends = new ArrayList<String>(now);
		if (before == null) {
			return;
		}
		List<String> still = new ArrayList<String>(now.size());
		for (int i = 0; i < now.size(); i++) {
			still.add(key(now.get(i)));
		}
		for (int i = 0; i < before.size(); i++) {
			String gone = before.get(i);
			if (!still.contains(key(gone)) && this.noteFor(gone) != null) {
				this.setNote(gone, null);
			}
		}
	}

	// ------------------------------------------------------------------ per account

	/** The file an account's notes are kept in: a hash of the name, as the loot tracker's. */
	static String fileFor(String account) {
		return "friendnotes-" + LootTrackerPlugin.fileFor(account).substring("loot-".length());
	}

	/** "zezima\tOwes me 10k\n" per note. */
	static String save(Map<String, String> notes) {
		StringBuilder out = new StringBuilder();
		for (Map.Entry<String, String> e : notes.entrySet()) {
			out.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
		}
		return out.toString();
	}

	static Map<String, String> load(String text) {
		Map<String, String> out = new TreeMap<String, String>();
		if (text == null) {
			return out;
		}
		for (String line : text.replace("\r", "").split("\n")) {
			int tab = line.indexOf('\t');
			if (tab <= 0) {
				continue;
			}
			String k = key(line.substring(0, tab));
			String note = clean(line.substring(tab + 1));
			if (k.length() > 0 && note.length() > 0) {
				out.put(k, note);
			}
		}
		return out;
	}

	private void save() {
		if (this.account.length() > 0) {
			this.writeData(fileFor(this.account), save(this.notes));
		}
	}

	void claimAccount() {
		if (this.ctx == null || !this.ctx.isLoggedIn() || this.account.length() > 0) {
			return;
		}
		String who = this.ctx.getPlayerName();
		if (who == null || who.length() == 0) {
			return;
		}
		this.account = who;
		this.notes.clear();
		this.notes.putAll(load(this.readData(fileFor(who))));
		this.lastFriends = null;
		this.ctx.requestSidebarRedraw();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (event.state == GameStateChanged.LOGIN_SCREEN) {
			this.notes.clear();
			this.account = "";
			this.lastFriends = null;
			this.shown = null;
		}
	}

	// ------------------------------------------------------------------ each frame

	/** The note in the tooltip this frame, or null for none. Set each client tick. */
	String shown;

	/** The sidebar had a tooltip on it last frame, so it needs one more repaint to lose it. */
	private boolean sidebarDirty;

	/** The setting as it was drawn, so switching it repaints the icons away or back. */
	private boolean drawnIcons;

	@Subscribe
	public void onClientTick(ClientTick event) {
		this.claimAccount();
		if (this.account.length() == 0) {
			return;
		}
		this.watchFriends(this.ctx.getFriendNames());

		this.shown = this.ctx.isMenuOpen() ? null : this.hoveredNote();
		// The sidebar is repainted only when the game has a reason to, so a tooltip drawn there has
		// to ask for every frame it is up - and for one more after, or it stays behind.
		boolean up = this.shown != null;
		if (up || this.sidebarDirty || this.drawnIcons != this.showIcons) {
			this.ctx.requestSidebarRedraw();
		}
		this.sidebarDirty = up;
		this.drawnIcons = this.showIcons;
	}

	/** The note of the name under the cursor on either list, as RuneLite's HoveredFriend, or null. */
	String hoveredNote() {
		int mx = this.ctx.getSidebarMouseX();
		int my = this.ctx.getSidebarMouseY();
		if (mx < 0 || my < 0) {
			return null;
		}
		List<SocialListRow> rows = this.ctx.getSocialListRows();
		for (int i = 0; i < rows.size(); i++) {
			SocialListRow row = rows.get(i);
			if (row.contains(mx, my)) {
				return this.noteFor(row.name);
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ drawing

	/** The icon: a sheet of paper with writing on it, ICON_W by ICON_H. */
	static final int ICON_W = 9;
	static final int ICON_H = 11;
	static final int ICON_EDGE = 0x000000;
	static final int ICON_PAPER = 0xF0E6C8;
	static final int ICON_INK = 0x6E5C40;

	/** Down from the top of the name's component to the icon's top, so it stands with the letters. */
	static final int ICON_DROP = 2;

	static void drawIcon(OverlayGraphics g, int x, int y) {
		g.fill(x, y, ICON_W, ICON_H, ICON_EDGE);
		g.fill(x + 1, y + 1, ICON_W - 2, ICON_H - 2, ICON_PAPER);
		for (int line = 0; line < 3; line++) {
			g.hline(x + 2, y + 3 + line * 2, line == 2 ? ICON_W - 5 : ICON_W - 4, ICON_INK);
		}
	}

	/**
	 * Where a name's icon goes: a space after the name, as RuneLite's " <img>" puts it, and never
	 * past the name's own column - the friends list's world sits right beside it.
	 */
	static int iconX(SocialListRow row, int nameWidth) {
		return Math.min(row.x + nameWidth, row.x + row.width - ICON_W);
	}

	/** The tooltip's lines: the note wrapped at words to fit across the sidebar. */
	static List<String> wrap(OverlayGraphics g, String note, int width) {
		List<String> lines = new ArrayList<String>();
		String[] words = note.split(" ");
		StringBuilder line = new StringBuilder();
		for (int i = 0; i < words.length; i++) {
			String word = words[i];
			if (word.length() == 0) {
				continue;
			}
			String tried = line.length() == 0 ? word : line + " " + word;
			if (g.textWidth(tried) <= width || line.length() == 0) {
				line.setLength(0);
				line.append(tried);
			} else {
				lines.add(line.toString());
				line.setLength(0);
				line.append(word);
			}
			// a single word longer than the box is cut where it runs out, not left to overflow
			while (g.textWidth(line.toString()) > width && line.length() > 1) {
				int cut = line.length() - 1;
				while (cut > 1 && g.textWidth(line.substring(0, cut)) > width) {
					cut--;
				}
				lines.add(line.substring(0, cut));
				line.delete(0, cut);
			}
		}
		if (line.length() > 0) {
			lines.add(line.toString());
		}
		return lines;
	}

	final class Marks extends Overlay {

		@Override
		public int layer() {
			return LAYER_SIDEBAR;
		}

		@Override
		public boolean movable() {
			// it marks names the client owns, so it has nowhere else to be
			return false;
		}

		@Override
		public int priority() {
			// over every other overlay, as a tooltip is
			return 100;
		}

		@Override
		public void render(OverlayGraphics g) {
			FriendNotesPlugin plugin = FriendNotesPlugin.this;
			if (plugin.ctx == null || !plugin.ctx.isLoggedIn() || plugin.account.length() == 0) {
				return;
			}
			g.setFont(OverlayGraphics.FONT_NORMAL);
			if (plugin.showIcons && !plugin.notes.isEmpty()) {
				List<SocialListRow> rows = plugin.ctx.getSocialListRows();
				for (int i = 0; i < rows.size(); i++) {
					SocialListRow row = rows.get(i);
					// a row cut by the list's edge gets none: the icon would hang outside the list
					if (row.isWhole() && plugin.noteFor(row.name) != null) {
						drawIcon(g, iconX(row, g.textWidth(row.name + " ")), row.y + ICON_DROP);
					}
				}
			}
			String note = plugin.shown;
			int mx = plugin.ctx.getSidebarMouseX();
			int my = plugin.ctx.getSidebarMouseY();
			if (note != null && mx >= 0 && my >= 0) {
				List<String> lines = wrap(g, note, g.width() - ItemPricesPlugin.PAD * 2 - 4);
				ItemPricesPlugin.drawBox(g, mx, my, lines.toArray(new String[0]));
			}
		}
	}

	@Override
	protected void startUp() {
		this.shown = null;
		this.sidebarDirty = false;
		this.drawnIcons = this.showIcons;
		this.addOverlay(new Marks());
		if (this.ctx != null) {
			this.ctx.requestSidebarRedraw();
		}
	}

	@Override
	protected void shutDown() {
		this.notes.clear();
		this.account = "";
		this.lastFriends = null;
		this.shown = null;
		if (this.ctx != null) {
			// the icons are part of the cached sidebar's picture, so it is painted once more without them
			this.ctx.requestSidebarRedraw();
		}
	}
}
