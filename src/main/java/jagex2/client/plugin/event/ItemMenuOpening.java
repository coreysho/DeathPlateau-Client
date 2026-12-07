package jagex2.client.plugin.event;

import java.util.ArrayList;
import java.util.List;

/**
 * The right-click menu is being built over an item in an inventory grid, and a plugin may add rows
 * of its own to it: Inventory Tags' "Mark" and "Remove". Posted every frame the cursor is over an
 * item, as the menu is built, so a handler does as little as it can.
 *
 * A ROW ADDED HERE DOES NOTHING IN THE CLIENT. It sends nothing to the server, moves nobody and
 * uses nothing: choosing it posts an {@link ItemMenuOptionClicked} to the plugins, and that is the
 * whole of what it does - the item-menu twin of {@code Plugin.addPlayerMenuOption}. The rows go
 * below the item's own options, beside Examine, so the left click is never one of them.
 *
 * WHICH ITEM is said the way {@link jagex2.client.plugin.ItemSlot} says it: the grid, the REAL
 * slot (through a bank tab's cell map), the obj and how many, and which kind of grid it is.
 */
public final class ItemMenuOpening {

	/** The grid's component id, as ItemSlot's constants name them. */
	public final int componentId;

	/** The real slot in the inventory. */
	public final int slot;

	/** The obj in it. */
	public final int itemId;

	/** How many; 0 for a bank placeholder. */
	public final int quantity;

	/** ItemSlot.IN_INVENTORY, IN_BANK, IN_EQUIPMENT or IN_OTHER. */
	public final int where;

	/**
	 * The bank grid's CELL the menu is over, or -1 anywhere else. API level 24, for Bank tags: in a
	 * layout two cells can show the same slot, and a cell can show an item the bank does not hold - then
	 * {@link #slot} is -1, {@link #quantity} 0, and the item is the layout's faded one.
	 */
	public final int cell;

	private List<String[]> rows;

	public ItemMenuOpening(int componentId, int slot, int itemId, int quantity, int where) {
		this(componentId, slot, itemId, quantity, where, -1);
	}

	public ItemMenuOpening(int componentId, int slot, int itemId, int quantity, int where, int cell) {
		this.componentId = componentId;
		this.slot = slot;
		this.itemId = itemId;
		this.quantity = quantity;
		this.where = where;
		this.cell = cell;
	}

	/**
	 * Adds a row: the option, then the target after it, as the game writes "Drop @lre@Bones".
	 * The target may carry the client's colour tags ({@link #colourTag}); the option may not, so a
	 * row cannot be dressed up as one of the game's. Rows are shown in the order added, top first.
	 */
	public void add(String option, String target) {
		if (option == null || option.trim().length() == 0) {
			return;
		}
		if (this.rows == null) {
			this.rows = new ArrayList<String[]>(4);
		}
		this.rows.add(new String[] { option.trim().replace("@", ""), target == null ? "" : target });
	}

	/** What was added, as {option, target} pairs. For the client, which puts them on the menu. */
	public List<String[]> rows() {
		return this.rows == null ? java.util.Collections.<String[]>emptyList() : this.rows;
	}

	/** The client's colour tags and what they draw (PixFont.evaluateTag). */
	private static final String[] TAGS = { "red", "gre", "blu", "yel", "cya", "mag", "whi", "lre", "dre",
		"or1", "or2", "or3", "gr1", "gr2", "gr3" };
	private static final int[] TAG_RGB = { 0xFF0000, 0x00FF00, 0x0000FF, 0xFFFF00, 0x00FFFF, 0xFF00FF, 0xFFFFFF,
		0xFF9040, 0x800000, 0xFFB000, 0xFF7000, 0xFF3000, 0xC0FF00, 0x80FF00, 0x40FF00 };

	/**
	 * The menu's nearest colour tag to an RGB colour, "@red@" for 0xFF0000.
	 *
	 * NEAREST, because the 2006 menu font draws a fixed set of colours and no others - there is no
	 * "@col=hex@" in this client. RuneLite's six default tag colours are all exactly in the set;
	 * a colour the player picks is drawn as the closest one the menu has.
	 */
	public static String colourTag(int rgb) {
		int best = 0;
		long bestDistance = Long.MAX_VALUE;
		for (int i = 0; i < TAGS.length; i++) {
			long dr = ((rgb >> 16) & 0xFF) - ((TAG_RGB[i] >> 16) & 0xFF);
			long dg = ((rgb >> 8) & 0xFF) - ((TAG_RGB[i] >> 8) & 0xFF);
			long db = (rgb & 0xFF) - (TAG_RGB[i] & 0xFF);
			long distance = dr * dr + dg * dg + db * db;
			if (distance < bestDistance) {
				bestDistance = distance;
				best = i;
			}
		}
		return "@" + TAGS[best] + "@";
	}
}
