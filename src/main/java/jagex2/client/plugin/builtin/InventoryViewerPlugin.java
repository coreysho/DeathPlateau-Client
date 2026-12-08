package jagex2.client.plugin.builtin;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Sprite;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.KeyPressed;

/**
 * Your inventory in a small panel in the corner of the game view, so you can see it while another
 * side tab - prayers, spells, the skills - is open. RuneLite's Inventory Viewer.
 *
 * WHAT IS RUNELITE'S. Its three settings - a key that hides and shows the panel, whether it starts
 * hidden, and whether it hides itself while the inventory tab (or the bank) is showing - and its
 * panel: four items a row, 6 pixels between columns and 4 between rows, an empty slot keeping its
 * place so nothing shifts when an item is used, in RuneLite's brown panel at the bottom right of the
 * game view. Off by default, as RuneLite's is. The panel can be dragged with Alt like any overlay.
 *
 * WHAT IS DIFFERENT. RuneLite's key binding is a key-combination picker; here it is the one-key
 * setting Ground items and Screenshot use - a character, or F1 to F12 - and the key is swallowed so
 * it does not also go into the chat. The items are the game's own inventory icons, stack numbers and
 * all, exactly as the bag draws them.
 */
@PluginDescriptor(
	name = "Inventory viewer",
	description = "Add an overlay showing the contents of your inventory",
	key = "inventory-viewer",
	apiLevel = 26
)
public final class InventoryViewerPlugin extends Plugin {

	/** RuneLite's INVENTORY_SIZE: 28 slots, 4 to a row. */
	static final int INVENTORY_SIZE = 28;
	static final int COLUMNS = 4;

	/** RuneLite's Constants.ITEM_SPRITE_WIDTH / HEIGHT, and the panel's gap. */
	static final int CELL_WIDTH = 36;
	static final int CELL_HEIGHT = 32;
	static final int GAP_X = 6;
	static final int GAP_Y = 4;

	/** RuneLite's panel border, and its distance from the corner. */
	static final int BORDER = 4;
	static final int MARGIN = 4;

	/** The inventory tab's number (tabs.constant ^tab_inventory). */
	static final int INVENTORY_TAB = 3;

	@ConfigItem(keyName = "toggleKeybind", name = "Toggle overlay",
		description = "A key that toggles the overlay: one character, or F1 to F12. Blank for none.")
	public String toggleKeybind = "";

	@ConfigItem(keyName = "hiddenDefault", name = "Hidden by default",
		description = "Whether or not the overlay is hidden by default.")
	public boolean hiddenDefault = false;

	@ConfigItem(keyName = "hideIfInventoryActive", name = "Hidden on inventory tab",
		description = "Whether or not the overlay is hidden when the inventory tab is open.")
	public boolean hideIfInventoryActive = false;

	/** Toggled by the key; starts as "Hidden by default" says. */
	boolean hidden;

	private final Overlay overlay = new Overlay() {

		public void render(OverlayGraphics g) {
			InventoryViewerPlugin.this.render(g);
		}
	};

	@Override
	protected void startUp() {
		this.hidden = this.hiddenDefault;
		this.addOverlay(this.overlay);
	}

	@Subscribe
	public void onKeyPressed(KeyPressed event) {
		if (Hotkey.pressed(this.toggleKeybind, event.key)) {
			this.hidden = !this.hidden;
			event.consume();
		}
	}

	/** Whether the panel is drawn this frame: RuneLite's render's two early returns. */
	boolean shown() {
		if (this.hidden || !this.ctx.isLoggedIn()) {
			return false;
		}
		if (this.hideIfInventoryActive && (this.ctx.getSelectedTab() == INVENTORY_TAB || this.ctx.isBankOpen())) {
			return false;
		}
		return this.ctx.getInventorySize() > 0;
	}

	static int panelWidth() {
		return BORDER * 2 + COLUMNS * CELL_WIDTH + (COLUMNS - 1) * GAP_X;
	}

	static int panelHeight() {
		int rows = (INVENTORY_SIZE + COLUMNS - 1) / COLUMNS;
		return BORDER * 2 + rows * CELL_HEIGHT + (rows - 1) * GAP_Y;
	}

	/** Where slot n's picture goes inside a panel whose top left is (left, top). */
	static int cellX(int left, int slot) {
		return left + BORDER + (slot % COLUMNS) * (CELL_WIDTH + GAP_X);
	}

	static int cellY(int top, int slot) {
		return top + BORDER + (slot / COLUMNS) * (CELL_HEIGHT + GAP_Y);
	}

	void render(OverlayGraphics g) {
		if (!this.shown()) {
			return;
		}
		int width = panelWidth();
		int height = panelHeight();
		// BOTTOM_RIGHT: in the game view's corner, clear of the chatbox and side panels.
		int left = g.width() - width - MARGIN;
		int top = g.height() - height - MARGIN;
		// RuneLite's ComponentConstants.STANDARD_BACKGROUND_COLOR, (70, 61, 50) at 156.
		g.fillAlpha(left, top, width, height, 0x463D32, 156);
		int slots = Math.min(INVENTORY_SIZE, this.ctx.getInventorySize());
		for (int slot = 0; slot < slots; slot++) {
			int obj = this.ctx.getInventoryObjId(slot);
			int count = this.ctx.getInventoryObjCount(slot);
			if (obj < 0 || count <= 0) {
				continue; // RuneLite's placeholder: an empty cell, holding its place
			}
			Sprite icon = this.ctx.getObjIcon(obj, count);
			if (icon != null) {
				// The icon is 32 wide in a cell RuneLite sizes for its 36: centred in it.
				g.sprite(cellX(left, slot) + (CELL_WIDTH - icon.width()) / 2, cellY(top, slot), icon);
			}
		}
	}
}
