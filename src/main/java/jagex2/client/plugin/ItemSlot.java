package jagex2.client.plugin;

import jagex2.graphics.Pix32;

/**
 * One item in an inventory grid, as the client draws it: which grid, which slot, what is in it,
 * and where its 32x32 square is. What an {@link ItemOverlay} is handed for each item it draws on.
 * RuneLite's WidgetItem, at the size this client needs.
 *
 * IN THE COORDINATES THE GRID IS BEING DRAWN IN, because it is drawn in the middle of that draw:
 * the sidebar's own for the bag and the worn tab, the game view's for a bank. A plugin does not
 * have to know which - it draws at {@link #x()}, {@link #y()} and the slot is under it, scrolled
 * and clipped as the grid is, which is the whole reason the client calls overlays from inside its
 * own item loop rather than handing out cell positions for a plugin to draw at afterwards.
 *
 * ONE OBJECT, REUSED. A bank of four hundred items asks every frame, and a slot is only good for
 * the call it was handed to. Read it in {@link ItemOverlay#render}; do not keep it.
 */
public final class ItemSlot {

	// ------------------------------------------------------------------ where the grids are

	/** inventory:inv - the bag on the inventory tab (pack/interface.pack:2819). */
	public static final int INVENTORY = 3214;
	/** bank_side:inv - the bag beside an open bank (interface.pack:1657). */
	public static final int BANK_SIDE = 2006;
	/** tradeside:inv - the bag beside a trade (interface.pack:2927). */
	public static final int TRADE_SIDE = 3322;
	/** duel_side:inv - the bag beside a duel (interface.pack:5887). */
	public static final int DUEL_SIDE = 6574;
	/** shop_template_side:inv - the bag beside a shop (interface.pack:3412). */
	public static final int SHOP_SIDE = 3823;
	/** bank_main:bank - the bank's own grid (interface.pack:4803). */
	public static final int BANK = 5382;
	/** wornitems:worn - the worn equipment tab (interface.pack:1373). */
	public static final int WORN = 1688;

	/**
	 * Every view of the bag. RuneLite's showOnInventory covers the bag beside the bank and a trade
	 * as well as the tab itself, and so does this. The same five Item prices reads.
	 */
	static final int[] BAG = { INVENTORY, BANK_SIDE, TRADE_SIDE, DUEL_SIDE, SHOP_SIDE };

	/** {@link #where()}: the bag, wherever it is shown. */
	public static final int IN_INVENTORY = 1;
	/** {@link #where()}: the bank's grid. */
	public static final int IN_BANK = 2;
	/** {@link #where()}: the worn equipment tab. */
	public static final int IN_EQUIPMENT = 4;
	/** {@link #where()}: anything else - a shop's stock, a trade offer, a reward window. */
	public static final int IN_OTHER = 8;

	/** Which of the four a grid is. */
	public static int whereIs(int componentId) {
		if (componentId == BANK) {
			return IN_BANK;
		}
		if (componentId == WORN) {
			return IN_EQUIPMENT;
		}
		for (int i = 0; i < BAG.length; i++) {
			if (BAG[i] == componentId) {
				return IN_INVENTORY;
			}
		}
		return IN_OTHER;
	}

	// ------------------------------------------------------------------ this slot

	int componentId;
	int slot;
	int itemId;
	int quantity;
	int x;
	int y;
	int where;
	/** The picture the client just drew, for the outline and fill (OverlayGraphics). */
	Pix32 icon;

	ItemSlot() {
	}

	/**
	 * A slot made by hand, with no picture behind it - for a test or a preview that calls an
	 * overlay directly. The client hands out its own; a plugin never needs to make one.
	 */
	public ItemSlot(int componentId, int slot, int itemId, int quantity, int x, int y) {
		this.set(componentId, slot, itemId, quantity, x, y, null);
	}

	/** Sets every field, for the manager and for a test that builds one by hand. */
	void set(int componentId, int slot, int itemId, int quantity, int x, int y, Pix32 icon) {
		this.componentId = componentId;
		this.slot = slot;
		this.itemId = itemId;
		this.quantity = quantity;
		this.x = x;
		this.y = y;
		this.icon = icon;
		this.where = whereIs(componentId);
	}

	/** The grid's component id - one of the constants above for the grids that have one. */
	public int componentId() {
		return this.componentId;
	}

	/** The slot in the inventory - the real one, through a bank tab's cell map. */
	public int slot() {
		return this.slot;
	}

	/** The obj in it. Never -1: empty slots are not drawn, so they are never handed over. */
	public int itemId() {
		return this.itemId;
	}

	/** How many. 0 for a bank placeholder, which holds an item and none of it. */
	public int quantity() {
		return this.quantity;
	}

	/** The slot's left and top, where the item's picture is drawn. */
	public int x() {
		return this.x;
	}

	public int y() {
		return this.y;
	}

	/** Every slot is 32 by 32. */
	public int width() {
		return 32;
	}

	public int height() {
		return 32;
	}

	/** {@link #IN_INVENTORY}, {@link #IN_BANK}, {@link #IN_EQUIPMENT} or {@link #IN_OTHER}. */
	public int where() {
		return this.where;
	}

	/** A bank placeholder: the item's picture faded, and none of it there. */
	public boolean isPlaceholder() {
		return this.quantity == 0;
	}
}
