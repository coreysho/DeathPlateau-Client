package jagex2.client.plugin;

/**
 * Something drawn on top of each item in an inventory grid: a herb's name, a necklace's charges, a
 * tag's outline. RuneLite's WidgetItemOverlay, which Item Identification, Item Charges and
 * Inventory Tags all draw with.
 *
 * DRAWN BY THE CLIENT, FROM INSIDE ITS OWN ITEM LOOP, straight after each item's picture and stack
 * number - not afterwards from a list of cell positions. That is what makes it right everywhere
 * at once:
 * <ul>
 * <li>a bank tab, a search and the all-items view put an item in a different cell than its slot,
 *     and the client is the one drawing it in the cell it is in;</li>
 * <li>a scrolled bank clips its grid, and the overlay is drawn inside the same clip, so a label on
 *     an item scrolled half out of sight is cut where the item is;</li>
 * <li>an item being dragged is drawn where the cursor has it, and so is what is on it;</li>
 * <li>the sidebar is cached between frames, and the marks are part of the picture the client keeps
 *     rather than something drawn over it that has to ask for a repaint every frame.</li>
 * </ul>
 * Because the sidebar is cached, a plugin whose marks change while nothing in the game does - a tag
 * added, a charge counted from a chat line - calls {@code ctx.requestSidebarRedraw()}. A setting
 * changed on the plugin's page repaints it without being asked.
 *
 * Add one from {@link Plugin#startUp()} with {@link Plugin#addItemOverlay}; it goes when the
 * plugin stops. An overlay that throws five times turns its plugin off, as an {@link Overlay} does.
 */
public abstract class ItemOverlay {

	/** The plugin that added it. Set by Plugin.addItemOverlay. */
	Plugin owner;

	/**
	 * Which grids this draws on, as {@link ItemSlot#IN_INVENTORY} and the rest OR'd together.
	 * Asked for every item, so a setting can turn a grid on and off. RuneLite's
	 * showOnInventory / showOnBank / showOnEquipment.
	 */
	public int shownOn() {
		return ItemSlot.IN_INVENTORY;
	}

	/**
	 * Draws on one item. The graphics draw in the grid's own coordinates; the item is at
	 * {@code item.x(), item.y()}, 32 pixels square.
	 */
	public abstract void render(OverlayGraphics g, ItemSlot item);
}
