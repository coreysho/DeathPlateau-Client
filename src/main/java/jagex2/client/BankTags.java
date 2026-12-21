package jagex2.client;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.BankTagTab;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.event.BankTagEvent;
import jagex2.config.Component;
import jagex2.config.ObjType;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix32;

/**
 * Bank tags (plugin API level 24): the column of tag tabs down the Old School bank's left side, drawn
 * and clicked by the client for whichever plugin set them (Plugin.setBankTagTabs). RuneLite's
 * TabInterface, without the widgets it builds them out of.
 *
 * WHERE IT GOES. In the margin between the bank's left edge and its item layer, as RuneLite puts it:
 * the new-tab button level with the real tab row, then an up arrow at the top of the item layer, as
 * many 40-pixel tabs as fit, and a down arrow - stopping short of the incinerator when that is shown,
 * which sits in the same margin at the bottom. Every number is read off the open interface on each
 * use, inside the same stretch the bank is drawn in (BankResize), so the column is as tall as the bank
 * in resizable mode and moves with it, and nothing is remembered between frames to go stale.
 *
 * WHAT IT LOOKS LIKE. The bank's own tab sprites (the All tab's, selected and not), so a tag tab is the
 * same button as the nine real ones; the arrows and the plus are drawn in the colours of RuneLite's
 * tag-tab sprites, which are Old School's. With no sprite (a test, or a cache without the bank) the
 * tabs are drawn in those colours too.
 *
 * WHAT IT DOES NOT DO. It never sends anything. A row, a drop or a drag is a BankTagEvent for the
 * plugin, and the bank's own tabs, their packets and the server's view of the bank are untouched.
 */
public final class BankTags {

	public static final int TAB_W = 40;
	public static final int TAB_H = 40;
	public static final int ARROW_H = 20;
	public static final int GAP = 1;
	/** Each tab takes its height and the gap under it. */
	public static final int STEP = TAB_H + GAP;

	/** RuneLite's: a drag held over an arrow scrolls once every 500ms - 25 client cycles. */
	public static final int DRAG_SCROLL_CYCLES = 25;

	/** hovered(): nothing, the new-tab button, the arrows. A tab is its index, 0 and up. */
	public static final int NONE = -1;
	public static final int BUTTON = -2;
	public static final int UP = -3;
	public static final int DOWN = -4;

	/** RuneLite's tag-tab sprite colours, which are Old School's. */
	static final int EDGE = 0x2e2b23;
	static final int LIGHT = 0x716451;
	static final int FILL = 0x453d32;
	static final int FILL_ACTIVE = 0x5c502b;
	static final int MARK = 0x28241e;

	private final Client client;

	BankTags(Client client) {
		this.client = client;
	}

	// ------------------------------------------------------------------ geometry

	/**
	 * Where everything goes, in the bank root's own coordinates, from four numbers read off it: the
	 * item layer's left, top and bottom, the real tab row's top (-1 when there is none) and the
	 * incinerator's top (-1 when it is hidden).
	 *
	 * {x, buttonY, upY, firstTabY, count, downY}: RuneLite's repositionButtons - the up arrow at the top
	 * of the items, tabs a pixel under it and 41 apart, the down arrow under the last, and as many tabs
	 * as leave room for it above whichever comes first, the item layer's bottom or the incinerator.
	 */
	public static int[] layout(int layerX, int layerTop, int layerBottom, int tabRowY, int incinTop) {
		int x = Math.max(0, layerX - TAB_W - 1);
		int bottom = layerBottom;
		if (incinTop >= 0 && incinTop < bottom) {
			bottom = incinTop;
		}
		int upY = layerTop;
		int firstTabY = upY + ARROW_H + GAP;
		int count = Math.max(0, (bottom - upY - 2 * ARROW_H) / STEP);
		int downY = firstTabY + count * STEP;
		int buttonY = tabRowY >= 0 ? tabRowY : Math.max(0, upY - STEP);
		return new int[] { x, buttonY, upY, firstTabY, count, downY };
	}

	/** The highest scroll that still fills the column: never below 0. */
	public static int maxScroll(int tabs, int count) {
		return Math.max(0, tabs - count);
	}

	public static int clampScroll(int scroll, int tabs, int count) {
		return Math.max(0, Math.min(scroll, maxScroll(tabs, count)));
	}

	/**
	 * What a point is over, given layout(): a tab's index (scroll counted in), BUTTON, UP, DOWN or NONE.
	 * Root coordinates.
	 */
	public static int hit(int[] g, int tabs, int scroll, boolean button, int px, int py) {
		int x = g[0];
		if (px < x || px >= x + TAB_W) {
			return NONE;
		}
		if (button && py >= g[1] && py < g[1] + TAB_H) {
			return BUTTON;
		}
		if (py >= g[2] && py < g[2] + ARROW_H) {
			return UP;
		}
		if (py >= g[5] && py < g[5] + ARROW_H) {
			return DOWN;
		}
		if (py >= g[3] && py < g[5] - GAP + 1) {
			int row = (py - g[3]) / STEP;
			int inRow = (py - g[3]) % STEP;
			if (row < g[4] && inRow < TAB_H) {
				int index = scroll + row;
				return index < tabs ? index : NONE;
			}
		}
		return NONE;
	}

	/** The open bank's root, with what layout() needs read off it, or null when the column is not shown. */
	static final class Frame {

		Component root;
		int[] g;
		Pix32 tabSprite;
		Pix32 tabSpriteActive;
		List<BankTagTab> tabs;
		BankTagTab button;
		int scroll;
	}

	/** Reads the frame for the open bank, or null: no bank, no tabs, or a root the column does not fit. */
	Frame frame() {
		Client c = this.client;
		PluginManager plugins = c.plugins;
		if (plugins == null || !c.bankTagsOpen()) {
			return null;
		}
		List<BankTagTab> tabs = plugins.bankTagTabs();
		if (tabs == null) {
			return null;
		}
		Component root = Component.get(c.viewportInterfaceId);
		Component grid = Component.get(c.bankGridCom);
		if (root == null || grid == null) {
			return null;
		}
		Component layer = c.bankScrollLayer(grid);
		if (layer != null && layer.hide) {
			// the items are not on show: the settings menu or the worn items view is up over them,
			// and a tag column drawn there would sit on top of it
			return null;
		}
		int[] layerAt = layer == null ? null : locate(root, layer.id);
		if (layerAt == null) {
			return null;
		}
		int tabRowY = -1;
		Pix32 sprite = null;
		Pix32 active = null;
		int incinTop = -1;
		int[] found = new int[3];
		Component allTab = findCode(root, BankOsrs.TAB_CODE_ALL, 0, 0, found, false);
		if (allTab != null) {
			tabRowY = found[1];
			sprite = allTab.graphic;
			active = allTab.activeGraphic;
		}
		if (findCode(root, BankOsrs.INCINERATOR_CODE, 0, 0, found, true) != null) {
			incinTop = found[1];
		}
		Frame f = new Frame();
		f.root = root;
		f.g = layout(layerAt[0], layerAt[1], layerAt[1] + layer.height, tabRowY, incinTop);
		if (f.g[0] + TAB_W > layerAt[0]) {
			return null; // no margin to put it in: not the bank this was made for
		}
		f.tabSprite = sprite;
		f.tabSpriteActive = active;
		f.tabs = tabs;
		f.button = plugins.bankTagButton();
		f.scroll = clampScroll(plugins.bankTagScroll(), tabs.size(), f.g[4]);
		return f;
	}

	/** A component's top-left in its root's coordinates, as drawInterface places it, or null. */
	static int[] locate(Component layer, int id) {
		int[] out = new int[2];
		return locate(layer, id, 0, 0, out, 0) ? out : null;
	}

	private static boolean locate(Component layer, int id, int x, int y, int[] out, int depth) {
		if (layer == null || layer.type != 0 || layer.children == null || depth > 10) {
			return false;
		}
		for (int i = 0; i < layer.children.length; i++) {
			Component child = Component.get(layer.children[i]);
			if (child == null) {
				continue;
			}
			int cx = x + layer.childX[i] + child.field710;
			int cy = y + layer.childY[i] + child.field741;
			if (child.id == id) {
				out[0] = cx;
				out[1] = cy;
				return true;
			}
			if (child.type == 0 && locate(child, id, cx, cy - child.field713, out, depth + 1)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The first component with this client code under a layer, its top-left in out[0..1]. With
	 * {@code shownOnly} a component under a hidden layer, or hidden itself, does not count - the
	 * incinerator is in the bank whether or not the player has switched it on.
	 */
	private static Component findCode(Component layer, int code, int x, int y, int[] out, boolean shownOnly) {
		return findCode(layer, code, x, y, out, shownOnly, 0);
	}

	private static Component findCode(Component layer, int code, int x, int y, int[] out, boolean shownOnly, int depth) {
		if (layer == null || layer.type != 0 || layer.children == null || depth > 10 || shownOnly && layer.hide) {
			return null;
		}
		for (int i = 0; i < layer.children.length; i++) {
			Component child = Component.get(layer.children[i]);
			if (child == null || shownOnly && child.hide) {
				continue;
			}
			int cx = x + layer.childX[i] + child.field710;
			int cy = y + layer.childY[i] + child.field741;
			if (child.clientCode == code) {
				out[0] = cx;
				out[1] = cy;
				return child;
			}
			if (child.type == 0) {
				Component found = findCode(child, code, cx, cy - child.field713, out, shownOnly, depth + 1);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ state

	/** What the cursor is over, as hit() says; rebuilt with the menu, and read on a drop. */
	public int hovered = NONE;

	/** A tag tab pressed and possibly being dragged: its index, or -1, and where the press was. */
	public int dragFrom = -1;
	int dragGrabX;
	int dragGrabY;

	/** The client cycle a held drag last scrolled on. */
	private int lastDragScroll;

	/** The menu's rows over the column, {tab name, option}; a row's paramB indexes it. */
	final ArrayList<String[]> rows = new ArrayList<String[]>();

	void resetHover() {
		this.hovered = NONE;
		this.rows.clear();
	}

	// ------------------------------------------------------------------ the menu

	/**
	 * The column's part of the menu for a point in the WINDOW, with the bank root at rootX, rootY in
	 * it. Called from handleMainInterfaceInput, inside the same stretch the bank is drawn in.
	 */
	void handleInput(int rootX, int rootY, int mouseX, int mouseY) {
		Frame f = this.frame();
		if (f == null) {
			return;
		}
		int px = mouseX - rootX;
		int py = mouseY - rootY;
		int h = hit(f.g, f.tabs.size(), f.scroll, f.button != null, px, py);
		this.hovered = h;
		Client c = this.client;
		if (h == NONE) {
			return;
		}
		// THE WHEEL over the column scrolls the tabs, a tab a notch, and is spent here - the bank's
		// own wheel handler only answers over its item layer, which the column is beside.
		if (c.mouseScrollDelta != 0) {
			this.scrollBy(f, c.mouseScrollDelta > 0 ? 1 : -1);
			c.mouseScrollDelta = 0;
		}
		if (h == UP || h == DOWN) {
			this.addRow(Client.BANK_TAGSCROLL_ACTION, h == UP ? "Scroll up" : "Scroll down", h == UP ? -1 : 1, null, null);
			return;
		}
		BankTagTab tab = h == BUTTON ? f.button : f.tabs.get(h);
		// the menu is stored bottom to top, so the last option goes in first and the first is the left click
		for (int i = tab.optionCount() - 1; i >= 0; i--) {
			String option = tab.option(i);
			String words = h == BUTTON ? option : option + " @lre@" + tab.name;
			this.addRow(Client.BANK_TAGTAB_ACTION, words, this.rows.size(), h == BUTTON ? "" : tab.name, option);
		}
	}

	private void addRow(int action, String words, int paramA, String tab, String option) {
		Client c = this.client;
		if (c.menuSize >= c.menuOption.length) {
			return;
		}
		c.menuOption[c.menuSize] = words;
		c.menuAction[c.menuSize] = action;
		c.menuParamA[c.menuSize] = paramA;
		c.menuParamB[c.menuSize] = 0;
		c.menuParamC[c.menuSize] = 0;
		c.menuSize++;
		if (tab != null) {
			this.rows.add(new String[] { tab, option });
		}
	}

	/** A row of ours was chosen. */
	void useRow(int action, int paramA) {
		Client c = this.client;
		if (action == Client.BANK_TAGSCROLL_ACTION) {
			Frame f = this.frame();
			if (f != null) {
				this.scrollBy(f, paramA);
			}
			return;
		}
		String[] row = paramA >= 0 && paramA < this.rows.size() ? this.rows.get(paramA) : null;
		if (row != null && c.plugins != null) {
			c.plugins.onBankTagEvent(BankTagEvent.option(row[0], row[1]));
		}
	}

	private void scrollBy(Frame f, int d) {
		int next = clampScroll(f.scroll + d, f.tabs.size(), f.g[4]);
		if (next != f.scroll) {
			f.scroll = next;
			this.client.plugins.setBankTagScroll(next);
		}
	}

	// ------------------------------------------------------------------ presses, drags and drops

	/** A left press with the cursor on a tag tab may be the start of dragging it onto another. */
	void press(int mouseX, int mouseY) {
		if (this.hovered >= 0) {
			this.dragFrom = this.hovered;
			this.dragGrabX = mouseX;
			this.dragGrabY = mouseY;
		}
	}

	/** The button came up after press(): a tab let go on another tab is TAB_DROPPED. */
	void release(int mouseX, int mouseY) {
		int from = this.dragFrom;
		this.dragFrom = -1;
		boolean moved = mouseX > this.dragGrabX + 5 || mouseX < this.dragGrabX - 5 || mouseY > this.dragGrabY + 5 || mouseY < this.dragGrabY - 5;
		int to = this.hovered;
		Frame f = this.frame();
		if (!moved || f == null || from < 0 || to < 0 || from == to || from >= f.tabs.size() || to >= f.tabs.size()) {
			return;
		}
		this.client.plugins.onBankTagEvent(BankTagEvent.tabDropped(f.tabs.get(from).name, f.tabs.get(to).name, this.client.bankArrangeMode == 1));
	}

	/**
	 * An item carried out of the bank grid was let go: on a tag tab it is ITEM_DROPPED, and true says
	 * the drop is spent - nothing goes to the server for it.
	 */
	boolean dropItem(int objId, boolean shift) {
		Frame f = this.frame();
		int to = this.hovered;
		if (f == null || to < 0 || to >= f.tabs.size() || objId < 0) {
			return false;
		}
		this.client.plugins.onBankTagEvent(BankTagEvent.itemDropped(f.tabs.get(to).name, objId, shift));
		return true;
	}

	// ------------------------------------------------------------------ drawing

	/**
	 * Draws the column, with the bank root drawn at x, y. Called by the outermost drawInterface after
	 * the root and before the lifted item, so an item carried over the tabs is drawn on top of them.
	 */
	void draw(Component root, int x, int y, int mx, int my) {
		Frame f = this.frame();
		if (f == null || f.root != root) {
			return;
		}
		Client c = this.client;
		int[] g = f.g;
		int gx = x + g[0];
		// what the cursor (mx, my: root coordinates) is over NOW, even mid-drag, when handleInput is not running to say so
		int live = NONE;
		boolean carrying = c.objDragArea != 0 && c.objDragInterfaceId == c.bankGridCom || this.dragFrom >= 0;
		if (carrying) {
			live = hit(g, f.tabs.size(), f.scroll, f.button != null, mx, my);
			// held over an arrow, the column creeps the way RuneLite's does: a tab every half second
			if ((live == UP || live == DOWN) && c.loopCycle - this.lastDragScroll >= DRAG_SCROLL_CYCLES) {
				this.lastDragScroll = c.loopCycle;
				this.scrollBy(f, live == UP ? -1 : 1);
			}
		}
		if (f.button != null) {
			this.drawTab(f, gx, y + g[1], false);
			drawPlus(gx, y + g[1]);
		}
		drawArrow(gx, y + g[2], true);
		for (int row = 0; row < g[4]; row++) {
			int index = f.scroll + row;
			if (index >= f.tabs.size()) {
				break;
			}
			BankTagTab tab = f.tabs.get(index);
			int ty = y + g[3] + row * STEP;
			this.drawTab(f, gx, ty, tab.selected);
			this.drawIcon(tab.iconObj, gx + 4, ty + 4, 128);
			if (carrying && live == index && (this.dragFrom < 0 || this.dragFrom != index)) {
				Pix2D.fillRectTrans(0xFFFFFF, ty, TAB_W, TAB_H, 40, gx); // where a carried item or tab would land
			}
		}
		drawArrow(gx, y + g[5], false);
		// a tab being dragged follows the cursor, faded, once it has moved past the dead zone
		if (this.dragFrom >= 0 && this.dragFrom < f.tabs.size() && c.mouseButton != 0) {
			int dx = c.mouseX - this.dragGrabX;
			int dy = c.mouseY - this.dragGrabY;
			if (dx > 5 || dx < -5 || dy > 5 || dy < -5) {
				int row = this.dragFrom - f.scroll;
				int ty = y + g[3] + row * STEP + dy;
				this.drawIcon(f.tabs.get(this.dragFrom).iconObj, gx + 4 + dx, ty + 4, 128);
			}
		}
	}

	private void drawTab(Frame f, int x, int y, boolean selected) {
		Pix32 sprite = selected && f.tabSpriteActive != null ? f.tabSpriteActive : f.tabSprite;
		if (sprite != null) {
			sprite.plotSprite(y, x);
			return;
		}
		box(x, y, TAB_W, TAB_H, selected ? FILL_ACTIVE : FILL);
	}

	/** RuneLite's tag-tab box: a dark edge with the corners cut, a light line inside it, the fill. */
	static void box(int x, int y, int w, int h, int fill) {
		Pix2D.fillRect(h - 2, y + 1, fill, w - 2, x + 1);
		Pix2D.hline(x + 1, EDGE, y, w - 2);
		Pix2D.hline(x + 1, EDGE, y + h - 1, w - 2);
		Pix2D.vline(x, EDGE, h - 2, y + 1);
		Pix2D.vline(x + w - 1, EDGE, h - 2, y + 1);
		Pix2D.hline(x + 1, LIGHT, y + 1, w - 2);
		Pix2D.vline(x + 1, LIGHT, h - 3, y + 2);
	}

	/** The new-tab button's plus, as RuneLite's new-tab sprite draws it. */
	static void drawPlus(int x, int y) {
		Pix2D.vline(x + 19, EDGE, 21, y + 10);
		Pix2D.hline(x + 10, EDGE, y + 19, 19);
		Pix2D.hline(x + 10, EDGE, y + 20, 19);
	}

	/** An arrow button, 40 by 20, with a chevron pointing up or down. */
	static void drawArrow(int x, int y, boolean up) {
		box(x, y, TAB_W, ARROW_H, FILL);
		int cx = x + TAB_W / 2;
		for (int i = 0; i < 4; i++) {
			int row = up ? y + 7 + i : y + 12 - i;
			Pix2D.hline(cx - 1 - i, MARK, row, 2);
			Pix2D.hline(cx - 1 + i, MARK, row, 2);
		}
	}

	private void drawIcon(int obj, int x, int y, int alpha) {
		if (obj < 0 || ObjType.field824 == null || obj >= ObjType.field824.length) {
			return;
		}
		Pix32 icon;
		try {
			// RuneLite shows a tab's item as a stack of 10000, so coins are a pile
			icon = ObjType.method230(0, 10000, obj);
		} catch (RuntimeException noArt) {
			return;
		}
		if (icon == null) {
			return;
		}
		if (alpha >= 128 && this.dragFrom < 0) {
			icon.plotSprite(y, x);
		} else {
			icon.transPlotSprite(x, y, alpha);
		}
	}
}
