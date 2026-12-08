/*
 * BankTagsTest's way into the client's own package: the tag column's menu, press and release, which
 * the client keeps package-private because only its input loop calls them. Nothing here does
 * anything the loop does not; it only lets a test in the plugin's package drive the same calls.
 */
package jagex2.client;

import jagex2.config.Component;

public final class BankTagsClientProbe {

	private BankTagsClientProbe() {
	}

	/**
	 * Hover a point of a window drawn at 0,0 and build its menu, as handleInput does: the window's
	 * components, then the tag column over it, then the sort.
	 */
	public static void hover(Client c, int root, int x, int y) {
		c.menuOption[0] = "Cancel";
		c.menuAction[0] = 1016;
		c.menuSize = 1;
		c.hoveredSlotInterfaceId = -1;
		c.hoveredSlot = -1;
		c.hoveredSlotPad = false;
		c.bankTabHovered = -1;
		c.bankIncinHovered = false;
		c.bankHoveredCell = -1;
		c.bankTags.resetHover();
		c.handleInterfaceInput(0, Component.get(root), 0, 0, 0, x, y);
		c.bankTags.handleInput(0, 0, x, y);
		c.sortMenu();
	}

	/** A left press with the menu as hover() left it: a tag tab press is recorded, as the loop does. */
	public static void press(Client c, int x, int y) {
		c.bankTags.press(x, y);
	}

	/** The button let go at x, y after press(), with hover() already run there. */
	public static void release(Client c, int x, int y) {
		c.bankTags.release(x, y);
	}

	/** Whether the tag column would be drawn for the open bank right now. */
	public static boolean columnShown(Client c) {
		return c.bankTags.frame() != null;
	}

	/** layout() as the column read it off the open bank: {x, buttonY, upY, firstTabY, count, downY}. */
	public static int[] geometry(Client c) {
		BankTags.Frame f = c.bankTags.frame();
		return f == null ? null : f.g.clone();
	}
}
