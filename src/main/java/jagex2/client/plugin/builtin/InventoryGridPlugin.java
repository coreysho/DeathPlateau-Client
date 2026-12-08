package jagex2.client.plugin.builtin;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.ItemSlot;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Sprite;

/**
 * RuneLite's Inventory Grid: while an item is being dragged round the bag, a faint square on every
 * slot, the slot it would land in picked out in green, and a see-through preview of the swap - the
 * item in its new slot, and whatever is there now back in the slot the drag started from.
 *
 * THE BAG, AND THE BAG BESIDE THE BANK. RuneLite draws on Inventory.ITEMS and Bankside.ITEMS (and
 * the bank's worn-items side panel, which this game's 2006 bank has no counterpart of), and so does
 * this: the inventory tab's grid and ItemSlot.BANK_SIDE, the bag the bank puts on the side panel -
 * which is the one the Old School bank uses too (BankOsrs changes the bank window, not the bag).
 * Not the bank's own grid, which RuneLite leaves alone as well: its drags are tabs, tags and
 * layouts, and a square on each of four hundred items is not a preview of anything.
 *
 * ONLY ONCE IT IS A DRAG, which is the client's own test (ctx.getDraggedItem): more than five pixels
 * from the press, held for as long as letting go needs to move the item - so the grid answers
 * Anti-drag's longer hold as the game does, and a click never flashes it. RuneLite's two tests are
 * the same two, its drag dead time and its five-pixel distance.
 *
 * THE SLOT UNDER THE CURSOR is the cell the cursor is in, 32 pixels square: the gaps between cells
 * belong to none of them, as they do when the client works out where a drag was let go.
 *
 * ON THE SIDE PANEL'S OWN LAYER. The side panel is redrawn every frame while an item is carried over
 * it, so the grid follows the cursor without asking, and is gone the frame the item is put down.
 *
 * COLOURS WITHOUT ALPHA. RuneLite's two colours carry their own see-through (45 of 255); a colour
 * setting here is six hex digits, so each has an opacity of its own beside it, defaulting to
 * RuneLite's 45.
 */
@PluginDescriptor(
	name = "Inventory grid",
	description = "Shows a grid over the inventory and a preview of where items will be dragged",
	key = "inventory-grid",
	apiLevel = 27
)
public final class InventoryGridPlugin extends Plugin {

	/** RuneLite's alpha for both colours, out of 255. */
	static final int DEFAULT_OPACITY = 45;

	/** RuneLite's preview: the item at 30% (AlphaComposite 0.3f). */
	static final int PREVIEW_ALPHA = 77;

	@ConfigItem(keyName = "showHighlight", name = "Highlight background",
		description = "Show a background highlight on the new slot.")
	public boolean showHighlight = true;

	@ConfigItem(keyName = "showGrid", name = "Show grid",
		description = "Show a grid on the inventory while dragging.")
	public boolean showGrid = true;

	@ConfigItem(keyName = "gridColor", name = "Grid color",
		description = "The color of the grid.", colour = true)
	public String gridColor = "FFFFFF";

	@ConfigItem(keyName = "gridOpacity", name = "Grid opacity",
		description = "How solid the grid is, 0 to 255.")
	public int gridOpacity = DEFAULT_OPACITY;

	@ConfigItem(keyName = "highlightColor", name = "Highlight color",
		description = "The color of the new inventory slot highlight.", colour = true)
	public String highlightColor = "00FF00";

	@ConfigItem(keyName = "highlightOpacity", name = "Highlight opacity",
		description = "How solid the highlight is, 0 to 255.")
	public int highlightOpacity = DEFAULT_OPACITY;

	@ConfigItem(keyName = "showItem", name = "Show item",
		description = "Show a preview of the item in the new slot.")
	public boolean showItem = true;

	/** The grids it draws on: RuneLite's inventory and bank-side inventory. */
	static final int[] GRIDS = { ItemSlot.INVENTORY, ItemSlot.BANK_SIDE };

	protected void startUp() {
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				InventoryGridPlugin.this.draw(g);
			}

			public int layer() {
				return LAYER_SIDEBAR;
			}

			public boolean movable() {
				return false;
			}
		});
	}

	/** Whether this is one of the grids the plugin draws on. */
	static boolean isGrid(int comId) {
		for (int i = 0; i < GRIDS.length; i++) {
			if (GRIDS[i] == comId) {
				return true;
			}
		}
		return false;
	}

	void draw(OverlayGraphics g) {
		int[] dragged = this.ctx.getDraggedItem();
		if (dragged == null || dragged[4] != Overlay.LAYER_SIDEBAR || !isGrid(dragged[0]) || dragged[1] < 0 || dragged[2] < 0) {
			return;
		}
		int com = dragged[0];
		int from = dragged[1];
		int[] objs = this.ctx.getInvSlots(com);
		int[] counts = this.ctx.getInvCounts(com);
		if (objs == null) {
			return;
		}
		int mouseX = this.ctx.getSidebarMouseX();
		int mouseY = this.ctx.getSidebarMouseY();
		int[] fromBounds = this.ctx.getSidebarInvCellBounds(com, from);
		int gridColour = PluginConfig.parseColour(this.gridColor);
		int highlightColour = PluginConfig.parseColour(this.highlightColor);
		for (int cell = 0; cell < objs.length; cell++) {
			int[] b = this.ctx.getSidebarInvCellBounds(com, cell);
			if (b == null) {
				return;
			}
			boolean in = mouseX >= b[0] && mouseX < b[0] + b[2] && mouseY >= b[1] && mouseY < b[1] + b[3];
			if (this.showItem && in) {
				// The swap as it would land: the carried item here, and what is here back where the
				// carried one came from. An empty slot sends nothing back.
				g.sprite(b[0], b[1], this.ctx.getObjIcon(dragged[2], Math.max(1, dragged[3])), PREVIEW_ALPHA);
				if (fromBounds != null && cell != from && objs[cell] >= 0) {
					Sprite back = this.ctx.getObjIcon(objs[cell], counts == null ? 1 : Math.max(1, counts[cell]));
					g.sprite(fromBounds[0], fromBounds[1], back, PREVIEW_ALPHA);
				}
			}
			if (this.showHighlight && in) {
				fill(g, b, highlightColour, clamp(this.highlightOpacity));
			} else if (this.showGrid) {
				fill(g, b, gridColour, clamp(this.gridOpacity));
			}
		}
	}

	/**
	 * A cell at an opacity. 255 is the colour itself: the client's blend takes 255 as 255/256 and
	 * would leave a "solid" green a shade off green.
	 */
	static void fill(OverlayGraphics g, int[] b, int colour, int alpha) {
		if (alpha >= 255) {
			g.fill(b[0], b[1], b[2], b[3], colour);
		} else if (alpha > 0) {
			g.fillAlpha(b[0], b[1], b[2], b[3], colour, alpha);
		}
	}

	static int clamp(int alpha) {
		return alpha < 0 ? 0 : alpha > 255 ? 255 : alpha;
	}
}
