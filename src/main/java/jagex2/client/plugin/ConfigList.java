package jagex2.client.plugin;

import java.util.ArrayList;
import java.util.List;

/**
 * A list of things a plugin keeps, shown on its config page: the swaps you have set, the ground
 * items you have hidden, whatever a plugin accumulates.
 *
 * WHY THIS IS NOT A @ConfigItem. A config item is one value the player chooses. These are rows
 * the PLUGIN produces, usually made in game rather than typed - you set a left-click swap by
 * right-clicking the thing, not by spelling its name into a box. So the page does not offer an
 * "add" field: it lists what is there, lets a row be cycled through its settings or removed, and
 * leaves creating one to the game.
 *
 * IT IS READ ON THE GAME THREAD, ALWAYS. The sidebar runs on Swing's thread and the rows usually
 * come from state the game loop is writing; asking size() and then label(i) from the UI thread
 * is a race whose prize is an index out of bounds. {@link #snapshot()} is taken on the game
 * thread and the panel draws from that, so an implementation can read its own state plainly
 * without locking anything.
 *
 * <pre>
 * protected void startUp() {
 *     this.addConfigList("Hidden items", new ConfigList() {
 *         public int size()               { return Hidden.count(); }
 *         public String label(int i)      { return Hidden.name(i); }
 *         public String action(int i)     { return Hidden.isHidden(i) ? "Hidden" : "Shown"; }
 *         public void onAction(int i)     { Hidden.cycle(i); }
 *         public void onRemove(int i)     { Hidden.remove(i); }
 *     });
 * }
 * </pre>
 */
public abstract class ConfigList {

	/** One row, as the panel draws it. Taken on the game thread, drawn on the UI thread. */
	public static final class Row {

		public final int index;
		public final String label;
		public final String detail;
		public final String action;
		public final boolean removable;

		/** A reading on the right of the row, or null. */
		public final String value;

		/** 0 to 100 for a bar under the row, or -1 for none. */
		public final int progress;

		/**
		 * A picture at the left of the row - a crop, an item - or null.
		 *
		 * COPIED HERE, NOT HELD AS A SPRITE, and that is the whole point of this field. The
		 * cache hands out item icons from a round-robin of Pix32s that the GAME thread
		 * overwrites as other items are drawn, while a row is painted later on the Swing
		 * thread. Keeping the Sprite would mean painting whatever that slot had become - the
		 * same trap Actor documents for npc configs, one thread further apart. The pixels are
		 * taken here, on the game thread, at the moment the snapshot is.
		 */
		public final java.awt.image.BufferedImage icon;

		/**
		 * A grid of pictures UNDER the row, or empty.
		 *
		 * Separate from {@link #icon} because it is a different shape of thing: one icon labels
		 * the row, and a grid is the row's contents - a kill's drops, a tab's items - laid out
		 * as a block the eye reads at once rather than as a sentence.
		 */
		public final java.awt.image.BufferedImage[] icons;

		/**
		 * Words beside each picture in the grid, or null for pictures alone. With them the grid
		 * goes three across rather than five, the way the game's stat tab lays out a skill and
		 * its level - the words need the room.
		 */
		public final String[] captions;

		/** What hovering each picture says, or null. A name, a price, a rank. */
		public final String[] tips;

		/** Which pictures are drawn faded - a loot tracker's ignored items. Null for none. */
		public final boolean[] faded;

		/** What right-clicking a picture offers, or null for nothing. One word for all of them. */
		public final String iconAction;

		/** Whether clicking the row itself does something: folding a loot box away. */
		public final boolean clickable;

		/** Whether the grid under this row is folded away. */
		public final boolean collapsed;

		/**
		 * What right-clicking the row offers, in order, or null for nothing. XP tracker, level 15.
		 *
		 * Not final, and set by {@link ConfigList#snapshot()} after the row is built, so the
		 * constructors every other row kind goes through stay exactly as they were.
		 */
		public String[] menu;

		Row(int index, String label, String detail, String action, boolean removable,
			String value, int progress) {
			this(index, label, detail, action, removable, value, progress, null, null);
		}

		Row(int index, String label, String detail, String action, boolean removable,
			String value, int progress, Sprite icon, Sprite[] icons) {
			this(index, label, detail, action, removable, value, progress, icon, icons,
				null, null, null, null, false, false);
		}

		Row(int index, String label, String detail, String action, boolean removable,
			String value, int progress, Sprite icon, Sprite[] icons, String[] captions,
			String[] tips, boolean[] faded, String iconAction, boolean clickable, boolean collapsed) {
			this.captions = captions == null ? null : captions.clone();
			this.tips = tips == null ? null : tips.clone();
			this.faded = faded == null ? null : faded.clone();
			this.iconAction = iconAction;
			this.clickable = clickable;
			this.collapsed = collapsed;
			this.icon = icon == null ? null : icon.toImage();
			this.icons = copy(icons);
			this.index = index;
			this.label = label;
			this.detail = detail;
			this.action = action;
			this.removable = removable;
			this.value = value;
			this.progress = progress < 0 ? -1 : progress > 100 ? 100 : progress;
		}
	}

	static final java.awt.image.BufferedImage[] NO_ICONS = new java.awt.image.BufferedImage[0];

	/** Every sprite turned into its own image, here and now, for the reason Row.icon gives. */
	static java.awt.image.BufferedImage[] toImages(Sprite[] icons) {
		return copy(icons);
	}

	private static java.awt.image.BufferedImage[] copy(Sprite[] icons) {
		if (icons == null || icons.length == 0) {
			return NO_ICONS;
		}
		java.awt.image.BufferedImage[] out = new java.awt.image.BufferedImage[icons.length];
		for (int i = 0; i < icons.length; i++) {
			out[i] = icons[i] == null ? null : icons[i].toImage();
		}
		return out;
	}

	/**
	 * A picture for the left of a row, or null for none.
	 *
	 * Asked for as a Sprite rather than a name, unlike the rail's icons, because these are the
	 * game's own art - an item, a crop - and there is no fixed set of them to name.
	 */
	public Sprite icon(int index) {
		return null;
	}

	/** A grid of pictures to draw under a row, or null for none. */
	public Sprite[] icons(int index) {
		return null;
	}

	/*
	 * WHAT A GRID CAN SAY BESIDES ITS PICTURES, added for the hiscore panel and the loot tracker,
	 * which are RuneLite's two pages built most of a grid: a skill beside its level, an item with
	 * its price on hover, an ignored item drawn faded and un-ignored from a right-click.
	 *
	 * Every one of them is indexed like icons(): entry i belongs to picture i, and a shorter
	 * array simply leaves the later pictures without one.
	 */

	/** Words beside each picture of a row's grid - a level beside a skill - or null. */
	public String[] iconCaptions(int index) {
		return null;
	}

	/** What hovering each picture says, or null. */
	public String[] iconTips(int index) {
		return null;
	}

	/** Which pictures to draw faded, or null for none. */
	public boolean[] iconFaded(int index) {
		return null;
	}

	/** The word right-clicking a picture of this row offers - "Toggle ignore" - or null. */
	public String iconAction(int index) {
		return null;
	}

	/** That word was clicked on picture {@code icon} of row {@code index}. On the game thread. */
	public void onIconAction(int index, int icon) {
	}

	/** Whether clicking the row's heading does something. */
	public boolean clickable(int index) {
		return false;
	}

	/** The row's heading was clicked. On the game thread. */
	public void onClick(int index) {
	}

	/** Whether the row's grid is folded away, so only its heading shows. */
	public boolean collapsed(int index) {
		return false;
	}

	/*
	 * A SEARCH BOX across the top of the page, for a page that is about one thing at a time and
	 * has to be told which: the hiscores, which show one player.
	 *
	 * THE BOX BELONGS TO THE PAGE, NOT TO A ROW. Rows are rebuilt whenever the plugin's numbers
	 * move, and a text field rebuilt under somebody's fingers loses what they were typing and
	 * where the caret was. So the page keeps one box for as long as it is showing this plugin,
	 * and only writes into it when the PLUGIN changed the text - a Lookup from a right-click -
	 * and never while the player is typing in it.
	 */

	/** The grey words in an empty search box, or null for a page with no box. */
	public String searchHint() {
		return null;
	}

	/** What the box should hold, as the plugin last set it. "" for empty. */
	public String searchText() {
		return "";
	}

	/** The player pressed Enter in the box. On the game thread. */
	public void onSearch(String text) {
	}

	/**
	 * Fairy rings (level 15): true to have {@link #onSearch} called on every keystroke rather
	 * than on Enter. For a filter over rows the plugin already holds; a page whose search goes to
	 * the network (the hiscores) leaves this false, or every letter would be a request.
	 */
	public boolean searchAsYouType() {
		return false;
	}

	/*
	 * TABS, for a page with more rows than one screen and a natural way to divide them.
	 *
	 * A STRIP OF PICTURES AND NOTHING ELSE. Words across the top of a 240-pixel column cost a
	 * line each and run out after three; the game's own art says "herbs" in twenty pixels, and
	 * a player picking a patch type recognises a ranarr faster than they read the word. The
	 * name is still there as a tooltip for anything that is not obvious.
	 *
	 * A page with no tabs - which is every page but farming today - returns null and gets the
	 * strip it had before, which is none.
	 */

	/** Pictures for a strip above the rows, or null for a page that does not divide. */
	public Sprite[] tabs() {
		return null;
	}

	/** What a tab is called, for its tooltip. */
	public String tabTip(int index) {
		return "";
	}

	/** Which tab is showing, or -1 when none is. */
	public int selectedTab() {
		return -1;
	}

	/** A tab was clicked. Called on the game thread, like onAction. */
	public void onTab(int index) {
	}

	/** How many rows there are. */
	public abstract int size();

	/**
	 * A reading to put on the right of the row - an amount, a rate, a level - or null for none.
	 *
	 * SEPARATE FROM detail() because it is a different kind of thing: detail explains the row in
	 * a dimmer second line under the label, and this is the number the row exists to show, which
	 * belongs in a column where the eye can run down it.
	 */
	public String value(int index) {
		return null;
	}

	/**
	 * Progress through something, 0 to 100, drawn as a bar under the row. -1 for no bar.
	 *
	 * The only shape of chart this offers, and deliberately: a plugin that wants to draw needs
	 * an overlay, and a panel that could draw anything would be a plugin handing the client a
	 * Swing component, which is the thing a declarative list is here to avoid.
	 */
	public int progress(int index) {
		return -1;
	}

	/** The row's text. */
	public abstract String label(int index);

	/** A second, dimmer line under the label, or null for none. */
	public String detail(int index) {
		return null;
	}

	/**
	 * The label for this row's button, or null for no button. It is the row's current setting
	 * rather than a verb - "Hidden", "Attack" - because pressing it cycles to the next one, and
	 * what a player needs to see is where it is now.
	 */
	public String action(int index) {
		return null;
	}

	/** Pressing the row's button. Called on the game thread. */
	public void onAction(int index) {
	}

	/** Whether this row can be removed. */
	public boolean removable(int index) {
		return true;
	}

	/** Removing the row. Called on the game thread. */
	public void onRemove(int index) {
	}

	/** Shown in place of the rows when there are none. Say where they come from. */
	public String emptyMessage() {
		return "Nothing here yet.";
	}

	/**
	 * Reads the whole list in one go, on the game thread. A row that throws is left out rather
	 * than taking the page with it - a half-written list is still worth showing.
	 */
	final List<Row> snapshot() {
		List<Row> rows = new ArrayList<Row>();
		int size;
		try {
			size = this.size();
		} catch (Throwable error) {
			return rows;
		}
		for (int i = 0; i < size; i++) {
			try {
				String label = this.label(i);
				if (label == null) {
					continue;
				}
				Row row = new Row(i, label, this.detail(i), this.action(i), this.removable(i),
					this.value(i), this.progress(i), this.icon(i), this.icons(i),
					this.iconCaptions(i), this.iconTips(i), this.iconFaded(i), this.iconAction(i),
					this.clickable(i), this.collapsed(i));
				String[] menu = this.menu(i);
				row.menu = menu == null || menu.length == 0 ? null : menu.clone();
				rows.add(row);
			} catch (Throwable ignored) {
				// One bad row, not a blank page.
			}
		}
		return rows;
	}

	/*
	 * A RIGHT-CLICK MENU ON THE ROW ITSELF, added for the XP tracker (level 15), whose boxes are
	 * RuneLite's: right-click one for Reset, Reset others, Reset/hr, Pause and Add to canvas.
	 *
	 * The same popup the pictures' iconAction opens, with more than one word in it. The words are
	 * read with the rest of the row, on the game thread, so one that says where something is now -
	 * "Pause" or "Unpause" - is right when the menu opens.
	 *
	 * THE CHOICE COMES BACK WITH THE ROW IT WAS MADE ON, not just an index. A page whose rows
	 * reorder themselves - the most recently trained skill moves to the top - can have moved
	 * between the right-click and the choice, and "Reset" acting on whatever row is at that
	 * index now would reset the wrong skill. The row says which one the player was looking at,
	 * and row.menu[option] is the word they read.
	 */

	/** The words right-clicking the row offers, in order, or null for none. */
	public String[] menu(int index) {
		return null;
	}

	/** Word {@code option} of the row's menu was chosen, on the row as it was drawn. On the game thread. */
	public void onMenu(Row row, int option) {
	}

	/*
	 * Notes (level 18): a box of free text filling the page under its heading - RuneLite's Notes
	 * panel. The player types; the page hands the text over on the game thread a moment after they
	 * stop, and when the box loses focus, and the plugin keeps it.
	 */

	/** Whether this page is a box of text. False, the default, for every page of rows. */
	public boolean textArea() {
		return false;
	}

	/**
	 * What the box should hold. Read on the game thread like the rows; written into the box when it
	 * changes and the player is not typing in it, so a plugin that loads a different note (another
	 * account) is shown it and one that is only echoing back what was typed is left alone.
	 */
	public String textAreaText() {
		return "";
	}

	/** The box's text after the player changed it. ON THE GAME THREAD. */
	public void onTextArea(String text) {
	}

	/*
	 * Skill calculator (level 30): a block of labelled boxes under the tabs - RuneLite's Current
	 * Level, Current Experience, Target Level and Target Experience - for a page whose rows are
	 * worked out from numbers the player types.
	 *
	 * BUILT ONCE AND KEPT, like the search box: the rows are rebuilt whenever the plugin's numbers
	 * move, and a box rebuilt with them would lose what was being typed. A box hands its text over
	 * when Enter is pressed in it or it loses focus - RuneLite's own two moments - and the plugin's
	 * text is written back into a box only while nobody is typing in it, so the plugin can tidy
	 * "1234" into "1,234" or answer a level with its experience.
	 */

	/** The boxes' labels, two to a line, or null for a page with none. */
	public String[] fields() {
		return null;
	}

	/** What box {@code index} should hold. Read on the game thread with the rows. */
	public String fieldText(int index) {
		return "";
	}

	/** A box's tooltip, or null - RuneLite puts the experience still needed on Target Experience. */
	public String fieldTip(int index) {
		return null;
	}

	/** Enter pressed in box {@code index}, or it lost focus with {@code text} in it. ON THE GAME THREAD. */
	public void onField(int index, String text) {
	}
}
