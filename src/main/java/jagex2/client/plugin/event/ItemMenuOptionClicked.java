package jagex2.client.plugin.event;

/**
 * A player chose a row a plugin added to an item's menu with {@link ItemMenuOpening#add}. Nothing
 * else happens: the row sends nothing and does nothing in the client, so this event is the whole
 * of what clicking it does.
 *
 * The item is the one the menu was opened on, read when the menu was built - the menu is not
 * rebuilt while it is open, so it is the one the player saw the row on.
 */
public final class ItemMenuOptionClicked {

	/** The option, as the plugin added it: "Mark". */
	public final String option;

	/** The target, as the plugin added it, colour tags and all: "@red@Group 1". */
	public final String target;

	/** The grid, the real slot, the obj and how many, as {@link ItemMenuOpening} had them. */
	public final int componentId;
	public final int slot;
	public final int itemId;
	public final int quantity;
	public final int where;

	/** The bank grid's cell, as {@link ItemMenuOpening#cell} had it; -1 anywhere else. API level 24. */
	public final int cell;

	public ItemMenuOptionClicked(String option, String target, int componentId, int slot, int itemId, int quantity, int where) {
		this(option, target, componentId, slot, itemId, quantity, where, -1);
	}

	public ItemMenuOptionClicked(String option, String target, int componentId, int slot, int itemId, int quantity, int where, int cell) {
		this.option = option == null ? "" : option;
		this.target = target == null ? "" : target;
		this.componentId = componentId;
		this.slot = slot;
		this.itemId = itemId;
		this.quantity = quantity;
		this.where = where;
		this.cell = cell;
	}

	/** The target with its colour tags taken out: "Group 1". */
	public String targetText() {
		return this.target.replaceAll("@[a-z0-9]{3}@", "");
	}
}
