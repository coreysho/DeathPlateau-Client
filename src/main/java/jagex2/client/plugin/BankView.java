package jagex2.client.plugin;

import java.util.function.IntPredicate;

/**
 * What the bank grid shows instead of the tab the server sent, for as long as a plugin asks: the items
 * of one tag, or a layout of them with gaps. Handed to the client with {@link Plugin#setBankView}.
 * RuneLite's tag tab and its layout. API level 24.
 *
 * A VIEW, NOT A MOVE. Nothing in the bank changes and nothing is sent to show one. Each cell still
 * stands for a real slot, so Withdraw on a cell of a view withdraws that slot's item through exactly
 * the packets the plain bank sends - which is the whole of why this lives in the client rather than in
 * a plugin drawing its own grid.
 *
 * Only while the Old School bank is on (varp 2567): with it off the client ignores a view and the bank
 * is the one the server sends.
 */
public final class BankView {

	final IntPredicate filter;
	final boolean rules;
	final int[] layout;
	final boolean lockDrags;
	final String key;

	private BankView(IntPredicate filter, boolean rules, int[] layout, boolean lockDrags, String key) {
		this.filter = filter;
		this.rules = rules;
		this.layout = layout;
		this.lockDrags = lockDrags;
		this.key = key;
	}

	/**
	 * The items whose obj {@code shown} accepts, in the All view's order: the main tab first, then
	 * tabs 1 to 9. With {@code rules} each real tab's items start a fresh row with a line over it, as
	 * the All view draws them; without, they run on. Asked on the game thread, once per occupied slot,
	 * whenever the bank changes.
	 */
	public static BankView filter(IntPredicate shown, boolean rules) {
		if (shown == null) {
			throw new IllegalArgumentException("a filter needs a test");
		}
		return new BankView(shown, rules, null, false, null);
	}

	/**
	 * One obj per cell, left to right and row by row, -1 for an empty cell. A cell whose obj the bank
	 * does not hold is drawn faded, as RuneLite draws a layout's missing item; an obj named twice is
	 * the same item shown twice. Dragging in a layout moves nothing in the bank: the client tells the
	 * plugin ({@link jagex2.client.plugin.event.BankTagEvent#LAYOUT_MOVED}) and sends nothing.
	 */
	public static BankView layout(int[] objs) {
		return new BankView(null, false, objs == null ? new int[0] : objs.clone(), false, null);
	}

	/**
	 * The same view with dragging an item from one cell to another switched off - RuneLite's "Prevent
	 * tag tab item dragging". A drag onto a tag tab still tags the item.
	 */
	public BankView lockDrags() {
		return new BankView(this.filter, this.rules, this.layout, true, this.key);
	}

	/**
	 * The same view under a name - a tag tab's. The bank scrolls back to its top when a view with a
	 * different name (or none) replaces it, and stays where it is when the same one is set again with
	 * an item moved, as it is after every drag in a layout.
	 */
	public BankView named(String name) {
		return new BankView(this.filter, this.rules, this.layout, this.lockDrags, name);
	}

	/** The name {@link #named} gave it, or null. */
	public String name() {
		return this.key;
	}

	public boolean isLayout() {
		return this.layout != null;
	}

	public boolean locksDrags() {
		return this.lockDrags;
	}

	/** The layout, a copy, or null for a filter. */
	public int[] layout() {
		return this.layout == null ? null : this.layout.clone();
	}

	/** Whether a filter shows this obj; false for a layout. */
	public boolean shows(int objId) {
		return this.filter != null && this.filter.test(objId);
	}

	public boolean rules() {
		return this.rules;
	}

	/** For the client: the test itself. */
	public IntPredicate filterTest() {
		return this.filter;
	}

	/** For the client: the layout without a copy. Not to be written to. */
	public int[] layoutCells() {
		return this.layout;
	}
}
