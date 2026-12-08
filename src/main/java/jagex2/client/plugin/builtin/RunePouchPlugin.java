package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.ItemOverlay;
import jagex2.client.plugin.ItemSlot;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Sprite;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;

/**
 * What is in your rune pouch, drawn on the pouch: each rune's picture and how many, and the same as
 * a tooltip when the cursor is on it. RuneLite's Rune Pouch.
 *
 * WHAT IS RUNELITE'S. Its two settings - the font colour (yellow) and where it shows (on the item,
 * in a tooltip, or both; both by default) - and its two drawings: up to three kinds as a list, an
 * 11-pixel rune with its count beside it in the small font ("12K" from a thousand), and four or more
 * as a grid of runes each with a bar, red in hundreds under a thousand and green in thousands up to
 * ten. On the bag and in the bank, as RuneLite's showOnInventory and showOnBank. On by default, as
 * RuneLite's is.
 *
 * WHERE THE RUNES COME FROM. Old School sends the pouch as six varbit pairs. This game sends it as an
 * inventory: content's rune_pouch_mirror:runes (component 19964 in its pack/interface.pack), which
 * storage_items/scripts/rune_pouch_ui.rs2 transmits while - and only while - a pouch is carried, so
 * the spell book can count the runes in it. Four slots (the store's size), the divine pouch's fourth
 * reachable and the plain pouch's not - and the client is told about all four, as the spell book is.
 * The pouches are rune_pouch (8370) and divine_rune_pouch (8371) in pack/obj.pack. No mirror, no
 * runes: a pouch in the bank, which is not carried, shows nothing - which is what the server knows.
 *
 * THE RUNE PICTURES are the runes' own inventory icons, cut to their drawn pixels and shrunk to 11,
 * rather than RuneLite's bundled 11-pixel PNGs - so a rune this game adds draws without a new file.
 */
@PluginDescriptor(
	name = "Rune pouch",
	description = "Show the contents of your rune pouch",
	key = "rune-pouch",
	enabledByDefault = true,
	apiLevel = 26
)
public final class RunePouchPlugin extends Plugin {

	/** rune_pouch_mirror:runes (pack/interface.pack:18140). */
	static final int POUCH_MIRROR = 19964;

	/** rune_pouch and divine_rune_pouch (pack/obj.pack:8366-8367). */
	static final int RUNE_POUCH = 8370;
	static final int DIVINE_RUNE_POUCH = 8371;

	/** RuneLite's IMAGE_SIZE. */
	static final int IMAGE_SIZE = 11;

	static final String MODE_INVENTORY = "Inventory";
	static final String MODE_MOUSE_HOVER = "Mouse hover";
	static final String MODE_BOTH = "Both";

	@ConfigItem(keyName = "fontcolor", name = "Font color",
		description = "Color of the font for the number of runes in pouch.", colour = true)
	public String fontColor = "FFFF00";

	@ConfigItem(keyName = "runePouchOverlayMode", name = "Display mode",
		description = "Configures where rune pouch overlay is displayed.",
		choices = { MODE_INVENTORY, MODE_MOUSE_HOVER, MODE_BOTH })
	public String runePouchOverlayMode = MODE_BOTH;

	/** What the pouch holds: a rune and how many, in the pouch's slot order. */
	static final class Rune {

		final int objId;
		final int amount;

		Rune(int objId, int amount) {
			this.objId = objId;
			this.amount = amount;
		}
	}

	/** The runes shrunk to IMAGE_SIZE, by obj; asked every frame, so kept. */
	private final java.util.Map<Integer, Sprite> icons = new java.util.HashMap<Integer, Sprite>();

	/** The sidebar had a tooltip on it last frame, so it is painted once more without. */
	private boolean sidebarTooltip;

	private final ItemOverlay itemOverlay = new ItemOverlay() {

		public int shownOn() {
			return ItemSlot.IN_INVENTORY | ItemSlot.IN_BANK;
		}

		public void render(OverlayGraphics g, ItemSlot item) {
			RunePouchPlugin.this.renderItem(g, item);
		}
	};

	private final Overlay sidebarTooltipOverlay = new TooltipOverlay(Overlay.LAYER_SIDEBAR);

	private final Overlay screenTooltipOverlay = new TooltipOverlay(Overlay.LAYER_SCREEN);

	/** The hover tooltip, on whichever raster the hovered pouch is drawn in. */
	private final class TooltipOverlay extends Overlay {

		private final int layer;

		TooltipOverlay(int layer) {
			this.layer = layer;
		}

		public void render(OverlayGraphics g) {
			RunePouchPlugin.this.renderTooltip(g, this.layer);
		}

		public int layer() {
			return this.layer;
		}

		public boolean movable() {
			return false;
		}

		public int priority() {
			return 200;
		}
	}

	@Override
	protected void startUp() {
		this.icons.clear();
		this.addItemOverlay(this.itemOverlay);
		this.addOverlay(this.sidebarTooltipOverlay);
		this.addOverlay(this.screenTooltipOverlay);
		this.ctx.requestSidebarRedraw();
	}

	@Override
	protected void shutDown() {
		this.icons.clear();
		this.ctx.requestSidebarRedraw();
	}

	static boolean isPouch(int objId) {
		return objId == RUNE_POUCH || objId == DIVINE_RUNE_POUCH;
	}

	/** The runes the client has been sent, empty slots left out; empty with no pouch carried. */
	List<Rune> runes() {
		List<Rune> out = new ArrayList<Rune>();
		int[] ids = this.ctx.getInvSlots(POUCH_MIRROR);
		int[] counts = this.ctx.getInvCounts(POUCH_MIRROR);
		if (ids == null || counts == null) {
			return out;
		}
		for (int i = 0; i < ids.length && i < counts.length; i++) {
			if (ids[i] >= 0 && counts[i] > 0) {
				out.add(new Rune(ids[i], counts[i]));
			}
		}
		return out;
	}

	boolean showsOnItem() {
		return !MODE_MOUSE_HOVER.equals(this.runePouchOverlayMode);
	}

	boolean showsTooltip() {
		return MODE_MOUSE_HOVER.equals(this.runePouchOverlayMode) || MODE_BOTH.equals(this.runePouchOverlayMode);
	}

	// ------------------------------------------------------------------ on the item

	void renderItem(OverlayGraphics g, ItemSlot item) {
		if (!isPouch(item.itemId()) || !this.showsOnItem()) {
			return;
		}
		List<Rune> runes = this.runes();
		if (runes.isEmpty()) {
			return;
		}
		if (runes.size() < 4) {
			this.renderList(g, item.x(), item.y(), runes);
		} else {
			this.renderGrid(g, item.x(), item.y(), runes);
		}
	}

	/** RuneLite's renderList: a rune and its count per row, down the item. */
	private void renderList(OverlayGraphics g, int x, int y, List<Rune> runes) {
		g.setFont(OverlayGraphics.FONT_SMALL);
		int fontHeight = g.lineHeight();
		int colour = PluginConfig.parseColour(this.fontColor);
		for (int row = 0; row < runes.size(); row++) {
			Rune rune = runes.get(row);
			g.text(x + 11, y + 12 + (fontHeight - 1) * row, formatNumber(rune.amount), colour);
			Sprite icon = this.icon(rune.objId);
			if (icon != null) {
				g.spriteScaled(x - 1, y + fontHeight * row - 1, icon, IMAGE_SIZE, IMAGE_SIZE);
			}
		}
	}

	/** RuneLite's renderGrid: two runes a row, each with its bar. */
	private void renderGrid(OverlayGraphics g, int x, int y, List<Rune> runes) {
		for (int c = 0; c < runes.size(); c++) {
			Rune rune = runes.get(c);
			int iconX = x + 2 + (c % 2 == 1 ? IMAGE_SIZE + 2 + 2 : 0);
			int iconY = runes.size() > 4 ? y - 1 + (c / 2) * IMAGE_SIZE : y + 5 + (c >= 2 ? IMAGE_SIZE + 2 : 0);
			Sprite icon = this.icon(rune.objId);
			if (icon != null) {
				g.spriteScaled(iconX, iconY, icon, IMAGE_SIZE, IMAGE_SIZE);
			}
			int height = barHeight(rune.amount);
			if (height > 0) {
				g.fill(iconX + IMAGE_SIZE, iconY + 1 + (10 - height), 2, height, barColour(rune.amount));
			}
		}
	}

	/** Under a thousand the bar is in hundreds; from a thousand, in thousands up to ten. */
	static int barHeight(int amount) {
		return amount < 1000 ? amount / 100 : Math.min(10, amount / 1000);
	}

	static int barColour(int amount) {
		return amount < 1000 ? 0xFF0000 : 0x00FF00;
	}

	/** RuneLite's formatNumber: "999", then "1K", "12K". */
	static String formatNumber(int amount) {
		return amount < 1000 ? String.valueOf(amount) : amount / 1000 + "K";
	}

	private Sprite icon(int objId) {
		Integer key = Integer.valueOf(objId);
		if (this.icons.containsKey(key)) {
			return this.icons.get(key);
		}
		Sprite icon = this.ctx.getObjIcon(objId, 1);
		icon = icon == null ? null : icon.trimmed();
		this.icons.put(key, icon);
		return icon;
	}

	// ------------------------------------------------------------------ the tooltip

	/** "123 Air rune" a line, the name in yellow - RuneLite's tooltip. */
	List<String> tooltipLines() {
		List<String> lines = new ArrayList<String>();
		for (Rune rune : this.runes()) {
			lines.add(rune.amount + " @yel@" + this.ctx.getObjName(rune.objId));
		}
		return lines;
	}

	/** The pouch under the cursor and the layer it is drawn in, or null. */
	private int[] hoveredPouch() {
		int[] hovered = this.ctx.getHoveredItem();
		if (hovered == null || !isPouch(hovered[2])) {
			return null;
		}
		int where = ItemSlot.whereIs(hovered[0]);
		return where == ItemSlot.IN_INVENTORY || where == ItemSlot.IN_BANK ? hovered : null;
	}

	void renderTooltip(OverlayGraphics g, int layer) {
		if (!this.showsTooltip() || this.ctx.isMenuOpen()) {
			return;
		}
		int[] hovered = this.hoveredPouch();
		if (hovered == null || hovered[4] != layer) {
			return;
		}
		List<String> lines = this.tooltipLines();
		if (lines.isEmpty()) {
			return;
		}
		int mouseX = layer == Overlay.LAYER_SIDEBAR ? this.ctx.getSidebarMouseX() : this.ctx.getMouseX();
		int mouseY = layer == Overlay.LAYER_SIDEBAR ? this.ctx.getSidebarMouseY() : this.ctx.getMouseY();
		if (mouseX < 0 || mouseY < 0) {
			return;
		}
		tooltip(g, lines, mouseX, mouseY);
	}

	/** A small panel beside the cursor, kept inside the raster it is drawn on. */
	static void tooltip(OverlayGraphics g, List<String> lines, int x, int y) {
		g.setFont(OverlayGraphics.FONT_SMALL);
		int width = 0;
		for (String line : lines) {
			width = Math.max(width, g.textWidth(line));
		}
		width += 8;
		int lineHeight = g.lineHeight() + 2;
		int height = lines.size() * lineHeight + 6;
		int left = x + 12;
		int top = y + 4;
		if (left + width > g.width() - 2) {
			left = Math.max(0, x - width - 4);
		}
		if (top + height > g.height() - 2) {
			top = Math.max(0, g.height() - 2 - height);
		}
		g.fillAlpha(left, top, width, height, 0x463D32, 220);
		g.box(left, top, width, height, 0x0E0E0E);
		int baseline = top + 3 + g.lineHeight();
		for (String line : lines) {
			g.text(left + 4, baseline, line, 0xFFFFFF);
			baseline += lineHeight;
		}
	}

	/** The sidebar is cached: repainted while the tooltip is on it, and once more when it goes. */
	@Subscribe
	public void onClientTick(ClientTick event) {
		int[] hovered = this.showsTooltip() ? this.hoveredPouch() : null;
		boolean onSidebar = hovered != null && hovered[4] == Overlay.LAYER_SIDEBAR;
		if (onSidebar || this.sidebarTooltip) {
			this.ctx.requestSidebarRedraw();
		}
		this.sidebarTooltip = onSidebar;
	}
}
