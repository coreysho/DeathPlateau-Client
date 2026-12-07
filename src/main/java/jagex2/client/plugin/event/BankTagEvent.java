package jagex2.client.plugin.event;

/**
 * Something the player did to the bank's tag tabs ({@code Plugin.setBankTagTabs}) or to a plugin's
 * view of the bank ({@code Plugin.setBankView}). RuneLite's Bank Tags gestures, said by the client,
 * which owns the mouse. API level 24.
 *
 * NOTHING HAS HAPPENED YET WHEN THIS ARRIVES, except for {@link #VIEW_CLOSED}: the client has sent
 * nothing and moved nothing, and the event is the whole of what the gesture does. A plugin that does
 * not answer it leaves everything as it was.
 */
public final class BankTagEvent {

	/** A row of a tab's menu was chosen - a left click is its first row. {@link #tab}, {@link #option}. */
	public static final int OPTION = 0;
	/** An item was carried out of the bank grid and let go on a tab. {@link #tab}, {@link #itemId}, {@link #shift}. */
	public static final int ITEM_DROPPED = 1;
	/** A tab was dragged onto another. {@link #tab} onto {@link #target}, {@link #insert} as the bank's own setting says. */
	public static final int TAB_DROPPED = 2;
	/** The tabs were scrolled, by the arrows or the wheel. {@link #scroll} is where they are now. */
	public static final int SCROLLED = 3;
	/** In a layout, the item in cell {@link #fromCell} was dragged to {@link #toCell}; {@link #insert} as the bank's setting. */
	public static final int LAYOUT_MOVED = 4;
	/**
	 * The client took the plugin's view away - a real bank tab was clicked or the search box opened -
	 * and already shows the bank the server sent. The plugin's view is cleared; set one to show it again.
	 */
	public static final int VIEW_CLOSED = 5;

	public final int kind;
	/** The tab's name; "" for the new-tab button, and for the events not about a tab. */
	public final String tab;
	public final String option;
	public final String target;
	public final int itemId;
	public final int fromCell;
	public final int toCell;
	public final boolean insert;
	public final boolean shift;
	public final int scroll;

	public BankTagEvent(int kind, String tab, String option, String target, int itemId, int fromCell, int toCell,
		boolean insert, boolean shift, int scroll) {
		this.kind = kind;
		this.tab = tab == null ? "" : tab;
		this.option = option == null ? "" : option;
		this.target = target == null ? "" : target;
		this.itemId = itemId;
		this.fromCell = fromCell;
		this.toCell = toCell;
		this.insert = insert;
		this.shift = shift;
		this.scroll = scroll;
	}

	public static BankTagEvent option(String tab, String option) {
		return new BankTagEvent(OPTION, tab, option, null, -1, -1, -1, false, false, 0);
	}

	public static BankTagEvent itemDropped(String tab, int itemId, boolean shift) {
		return new BankTagEvent(ITEM_DROPPED, tab, null, null, itemId, -1, -1, false, shift, 0);
	}

	public static BankTagEvent tabDropped(String tab, String target, boolean insert) {
		return new BankTagEvent(TAB_DROPPED, tab, null, target, -1, -1, -1, insert, false, 0);
	}

	public static BankTagEvent scrolled(int scroll) {
		return new BankTagEvent(SCROLLED, null, null, null, -1, -1, -1, false, false, scroll);
	}

	public static BankTagEvent layoutMoved(int itemId, int fromCell, int toCell, boolean insert) {
		return new BankTagEvent(LAYOUT_MOVED, null, null, null, itemId, fromCell, toCell, insert, false, 0);
	}

	public static BankTagEvent viewClosed() {
		return new BankTagEvent(VIEW_CLOSED, null, null, null, -1, -1, -1, false, false, 0);
	}

	@Override
	public String toString() {
		return "BankTagEvent(" + this.kind + " tab=" + this.tab + " option=" + this.option + " target=" + this.target
			+ " item=" + this.itemId + " " + this.fromCell + "->" + this.toCell + (this.insert ? " insert" : "")
			+ (this.shift ? " shift" : "") + " scroll=" + this.scroll + ")";
	}
}
