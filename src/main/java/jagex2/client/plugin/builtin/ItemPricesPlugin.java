package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;

/**
 * What an item is worth, in a small box beside the cursor when you hover it in the bag, the bank
 * or the worn equipment - and the bank's total on the bank's title. RuneLite's Item Prices, with
 * the bank value from its Bank plugin.
 *
 * THE PRICES ARE THE LOOT TRACKER'S. There is no Grand Exchange in this game, and the Trading
 * Post's prices live on the server, which the client never sees - so the loot tracker values a
 * stack at the cache's store value or at high alchemy, and this reads the same two numbers from
 * the same place: ctx.getObjValue, and LootTracker.highAlch for the 60%. An item is worth the same
 * on the loot page as it is in the bag.
 *
 * WHAT IS RUNELITE'S. The lines ("HA: 1.2M gp (100 ea)"), "price each on stacks", the alchemy
 * profit in green or red, coins and platinum tokens shown as their face value and nothing else,
 * nothing for an item with no store price or a bank placeholder, and the bank title's
 * " (1.2M)" - labelled "Value:" and "HA:" only when both are on, as RuneLite's Bank plugin does.
 *
 * WHAT IS DIFFERENT. "GE" is the store value, labelled "Value". The alchemy profit is the alchemy
 * value less a nature rune, because against a store value an item's own price would make every
 * alch a loss by construction. And "hide on untradeable items" needs a list the client does not
 * have - tradeability is server data - so Untradeables is generated from the content.
 *
 * THE COMPONENT IDS are the content's, from pack/interface.pack; ItemPricesTest checks each one
 * against that file when the content repo is beside this one.
 */
@PluginDescriptor(
	name = "Item prices",
	description = "Shows what an item is worth when you hover it in your inventory, bank or equipment, and the bank's total",
	key = "item-prices",
	apiLevel = 15
)
public final class ItemPricesPlugin extends Plugin {

	// ------------------------------------------------------------------ where the items are

	/** inventory:inv - the bag on the inventory tab (pack/interface.pack:2819). */
	static final int INVENTORY = 3214;
	/** bank_side:inv - the bag beside an open bank (interface.pack:1657). */
	static final int BANK_SIDE = 2006;
	/** tradeside:inv - the bag beside a trade (interface.pack:2927). */
	static final int TRADE_SIDE = 3322;
	/** duel_side:inv - the bag beside a duel (interface.pack:5887). */
	static final int DUEL_SIDE = 6574;
	/** shop_template_side:inv - the bag beside a shop (interface.pack:3412). */
	static final int SHOP_SIDE = 3823;
	/** bank_main:bank - the bank's own grid (interface.pack:4803). */
	static final int BANK = 5382;
	/** bank_main - the bank window, as the main interface (interface.pack:4713). */
	static final int BANK_WINDOW = 5292;
	/** bank_main:com_90 - its title, "The Bank of Gielinor" (interface.pack:4804, bank_main.if). */
	static final int BANK_TITLE = 5383;
	/** wornitems:worn - the worn equipment tab (interface.pack:1373). */
	static final int WORN = 1688;

	/** The bag wherever it is shown. RuneLite's "inventory" covers the bank's and a trade's too. */
	static final int[] BAG = { INVENTORY, BANK_SIDE, TRADE_SIDE, DUEL_SIDE, SHOP_SIDE };

	// ------------------------------------------------------------------ the items with a price of their own

	/** coins (pack/obj.pack:996). Worth their count, and alchemy cannot touch them. */
	static final int COINS = 995;
	/** platinum_token (obj.pack:8473): 1,000 coins each at a banker (platinum_token.obj). */
	static final int PLATINUM_TOKEN = 8477;
	/** naturerune (obj.pack:562), which every high alchemy spends one of. */
	static final int NATURE_RUNE = 561;

	// ------------------------------------------------------------------ settings, after RuneLite's

	@ConfigItem(keyName = "showValue", name = "Show store values",
		description = "The store value, which is what the loot tracker counts.")
	public boolean showValue = true;

	@ConfigItem(keyName = "showHAValue", name = "Show high alchemy values",
		description = "What high alchemy pays for the item.")
	public boolean showHAValue = true;

	@ConfigItem(keyName = "showEA", name = "Show price each on stacks",
		description = "A stack's price also says what one of it is worth.")
	public boolean showEA = true;

	@ConfigItem(keyName = "showAlchProfit", name = "Show high alchemy profit",
		description = "High alchemy value less the nature rune it costs, in green or red.")
	public boolean showAlchProfit = false;

	@ConfigItem(keyName = "showInventory", name = "Show on inventory items",
		description = "Hovering an item in your inventory, including beside the bank or a trade.")
	public boolean showInventory = true;

	@ConfigItem(keyName = "showWhileBanking", name = "Show on bank items",
		description = "Hovering an item in the bank.")
	public boolean showWhileBanking = true;

	@ConfigItem(keyName = "showWhileEquipment", name = "Show on worn equipment",
		description = "Hovering an item in the worn equipment tab.")
	public boolean showWhileEquipment = true;

	@ConfigItem(keyName = "hideUntradeables", name = "Hide on untradeable items",
		description = "No box for items that cannot be traded.")
	public boolean hideUntradeables = false;

	@ConfigItem(keyName = "showBankValue", name = "Show the bank's value",
		description = "The value of the bank tab you are looking at, on the bank's title.")
	public boolean showBankValue = true;

	@ConfigItem(keyName = "bankValueHA", name = "Bank value: high alchemy too",
		description = "Also say what the tab would alch for.")
	public boolean bankValueHA = false;

	@ConfigItem(keyName = "bankValueExact", name = "Exact bank value",
		description = "1,234,567 rather than 1.2M.")
	public boolean bankValueExact = false;

	// ------------------------------------------------------------------ the prices

	/** Where a price comes from. The ctx in game; a table in the test and the preview. */
	interface Lookup {

		long value(int objId);

		boolean untradeable(int objId);
	}

	/**
	 * Store values, remembered. ObjType.get decodes into a ten-entry round robin, so a bank of a
	 * thousand different items asked for every frame would decode every one of them every frame.
	 * A cache's prices do not change while it is loaded, so each is asked for once.
	 */
	private long[] memo;

	Lookup lookup = new Lookup() {
		public long value(int objId) {
			if (ItemPricesPlugin.this.ctx == null || objId < 0) {
				return 0;
			}
			int count = ItemPricesPlugin.this.ctx.getObjCount();
			if (objId >= count) {
				return 0;
			}
			if (ItemPricesPlugin.this.memo == null || ItemPricesPlugin.this.memo.length != count) {
				ItemPricesPlugin.this.memo = new long[count];
				java.util.Arrays.fill(ItemPricesPlugin.this.memo, -1);
			}
			long value = ItemPricesPlugin.this.memo[objId];
			if (value < 0) {
				value = Math.max(0, ItemPricesPlugin.this.ctx.getObjValue(objId));
				ItemPricesPlugin.this.memo[objId] = value;
			}
			return value;
		}

		public boolean untradeable(int objId) {
			return Untradeables.is(objId);
		}
	};

	/** What one is worth in store value, with coins and tokens at their face value. */
	long valueEach(int objId) {
		if (objId == COINS) {
			return 1;
		}
		if (objId == PLATINUM_TOKEN) {
			return 1000;
		}
		return this.lookup.value(objId);
	}

	/** What one alchs for, with coins and tokens at face value as RuneLite's bank counts them. */
	long alchEach(int objId) {
		if (objId == COINS || objId == PLATINUM_TOKEN) {
			return this.valueEach(objId);
		}
		return LootTracker.highAlch(this.lookup.value(objId));
	}

	// ------------------------------------------------------------------ the box

	/**
	 * The lines of the box for a stack of an item, or null for no box - RuneLite's
	 * getItemStackValueText and stackValueText, against this game's prices.
	 */
	String[] lines(int objId, long count) {
		if (count <= 0) {
			// a bank placeholder: an item with none of it
			return null;
		}
		if (objId == COINS || objId == PLATINUM_TOKEN) {
			return new String[] { LootTracker.commas(count * this.valueEach(objId)) + " gp" };
		}
		if (!this.showValue && !this.showHAValue) {
			return null;
		}
		if (this.hideUntradeables && this.lookup.untradeable(objId)) {
			return null;
		}
		long each = this.lookup.value(objId);
		if (each <= 0) {
			// RuneLite: "only check prices for things with store prices"
			return null;
		}
		List<String> out = new ArrayList<String>(3);
		boolean showEach = this.showEA && count > 1;
		if (this.showValue) {
			out.add("Value: " + LootTracker.gp(each * count) + " gp"
				+ (showEach ? " (" + LootTracker.gp(each) + " ea)" : ""));
		}
		long alch = LootTracker.highAlch(each);
		if (this.showHAValue) {
			out.add("HA: " + LootTracker.gp(alch * count) + " gp"
				+ (showEach ? " (" + LootTracker.gp(alch) + " ea)" : ""));
			if (this.showAlchProfit) {
				long profit = alch - this.lookup.value(NATURE_RUNE);
				String colour = profit >= 0 ? "@gre@" : "@red@";
				out.add("HA Profit: " + colour + LootTracker.gp(profit * count) + " gp"
					+ (showEach ? " (" + LootTracker.gp(profit) + " ea)" : "") + "@whi@");
			}
		}
		return out.toArray(new String[out.size()]);
	}

	/** Whether the settings show a box for an item in this component at all. */
	boolean shownIn(int comId) {
		if (comId == BANK) {
			return this.showWhileBanking;
		}
		if (comId == WORN) {
			return this.showWhileEquipment;
		}
		for (int i = 0; i < BAG.length; i++) {
			if (BAG[i] == comId) {
				return this.showInventory;
			}
		}
		// a shop's stock, a trade offer, a reward window: RuneLite shows nothing there either
		return false;
	}

	/** What the box says this frame, and which layer it is drawn on. Set each client tick. */
	String[] shown;
	int shownLayer = -1;

	/** The sidebar had a box on it last frame, so it needs one more repaint to lose it. */
	private boolean sidebarDirty;

	/** The box beside a cursor at (mx, my), kept inside a width x height area. */
	static int[] place(int mx, int my, int w, int h, int width, int height) {
		int x = mx + 12;
		int y = my + 16;
		if (x + w > width) {
			x = mx - w - 4;
		}
		if (x < 0) {
			x = Math.max(0, width - w);
		}
		if (y + h > height) {
			y = my - h - 4;
		}
		if (y < 0) {
			y = 0;
		}
		return new int[] { x, y };
	}

	/** RuneLite's tooltip: a dark translucent box with an outline, white lines. */
	static final int BOX = 0x463D32;
	static final int BOX_ALPHA = 200;
	static final int BOX_EDGE = 0x000000;
	static final int BOX_INNER = 0x5A5245;
	static final int TEXT = 0xFFFFFF;
	static final int PAD = 4;

	/**
	 * Where the box was drawn in the pass being rendered, {x, y, width, height, layer}, or null.
	 * For Item stats, whose box goes under this one rather than over it: its overlay is drawn
	 * after this plugin's in the same pass, so it reads this frame's box, and each pass begins by
	 * clearing its own layer's, so it never reads a box the cursor has left.
	 */
	static int[] drawn;

	static int[] drawBox(OverlayGraphics g, int mx, int my, String[] lines) {
		g.setFont(OverlayGraphics.FONT_NORMAL);
		int w = 0;
		for (int i = 0; i < lines.length; i++) {
			w = Math.max(w, g.textWidth(lines[i]));
		}
		w += PAD * 2;
		int lineHeight = g.lineHeight() + 2;
		int h = PAD * 2 + lineHeight * lines.length - 2;
		int[] at = place(mx, my, w, h, g.width(), g.height());
		g.fillAlpha(at[0], at[1], w, h, BOX, BOX_ALPHA);
		g.box(at[0], at[1], w, h, BOX_EDGE);
		g.box(at[0] + 1, at[1] + 1, w - 2, h - 2, BOX_INNER);
		int baseline = at[1] + PAD + g.lineHeight() - 1;
		for (int i = 0; i < lines.length; i++) {
			g.text(at[0] + PAD, baseline, lines[i], TEXT);
			baseline += lineHeight;
		}
		return new int[] { at[0], at[1], w, h };
	}

	/** One overlay per layer the grids are drawn in: the sidebar's, and the window over the game. */
	final class Box extends Overlay {

		private final int layer;

		Box(int layer) {
			this.layer = layer;
		}

		@Override
		public void render(OverlayGraphics g) {
			if (drawn != null && drawn[4] == this.layer) {
				drawn = null;
			}
			String[] lines = ItemPricesPlugin.this.shown;
			if (lines == null || ItemPricesPlugin.this.shownLayer != this.layer || ItemPricesPlugin.this.ctx == null) {
				return;
			}
			int mx = this.layer == LAYER_SIDEBAR ? ItemPricesPlugin.this.ctx.getSidebarMouseX() : ItemPricesPlugin.this.ctx.getMouseX();
			int my = this.layer == LAYER_SIDEBAR ? ItemPricesPlugin.this.ctx.getSidebarMouseY() : ItemPricesPlugin.this.ctx.getMouseY();
			if (mx < 0 || my < 0) {
				return;
			}
			int[] box = drawBox(g, mx, my, lines);
			drawn = new int[] { box[0], box[1], box[2], box[3], this.layer };
		}

		@Override
		public int layer() {
			return this.layer;
		}

		@Override
		public boolean movable() {
			// it follows the cursor; there is nowhere to drag it to
			return false;
		}

		@Override
		public int priority() {
			// over every other overlay, as a tooltip is
			return 100;
		}
	}

	// ------------------------------------------------------------------ the bank's value

	/** RuneLite's Bank plugin's createValueText: " (1.2M)", or " (Value: 1.2M) (HA: 740K)" with both. */
	static String bankValueText(long value, long alch, boolean showValue, boolean showAlch, boolean exact) {
		StringBuilder out = new StringBuilder();
		if (showValue && value != 0) {
			out.append(" (");
			if (showAlch) {
				out.append("Value: ");
			}
			out.append(exact ? LootTracker.commas(value) : LootTracker.gp(value)).append(')');
		}
		if (showAlch && alch != 0) {
			out.append(" (");
			if (showValue) {
				out.append("HA: ");
			}
			out.append(exact ? LootTracker.commas(alch) : LootTracker.gp(alch)).append(')');
		}
		return out.toString();
	}

	/** {store value, alchemy value} of the slots shown, out of an inventory's ids and counts. */
	long[] total(int[] ids, int[] counts, int[] shownSlots) {
		long value = 0;
		long alch = 0;
		if (ids == null || counts == null || shownSlots == null) {
			return new long[] { 0, 0 };
		}
		for (int i = 0; i < shownSlots.length; i++) {
			int slot = shownSlots[i];
			if (slot < 0 || slot >= ids.length || slot >= counts.length || ids[slot] < 0 || counts[slot] <= 0) {
				continue;
			}
			value += this.valueEach(ids[slot]) * counts[slot];
			alch += this.alchEach(ids[slot]) * counts[slot];
		}
		return new long[] { value, alch };
	}

	private void updateBankTitle() {
		if (!this.showBankValue || this.ctx.getOpenInterfaceId() != BANK_WINDOW) {
			this.setTextSuffix(BANK_TITLE, null);
			return;
		}
		long[] sum = this.total(this.ctx.getInvSlots(BANK), this.ctx.getInvCounts(BANK), this.ctx.getInvShownSlots(BANK));
		// RuneLite's "show GE" is on by default and its "show HA" off; here the first is the store value.
		this.setTextSuffix(BANK_TITLE, bankValueText(sum[0], sum[1], true, this.bankValueHA, this.bankValueExact));
	}

	// ------------------------------------------------------------------ each frame

	@Override
	protected void startUp() {
		this.shown = null;
		this.shownLayer = -1;
		this.sidebarDirty = false;
		this.addOverlay(new Box(Overlay.LAYER_SIDEBAR));
		this.addOverlay(new Box(Overlay.LAYER_SCREEN));
	}

	@Override
	protected void shutDown() {
		this.shown = null;
		drawn = null;
		if (this.sidebarDirty && this.ctx != null) {
			this.ctx.requestSidebarRedraw();
		}
		this.sidebarDirty = false;
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		if (!this.ctx.isLoggedIn()) {
			this.shown = null;
			return;
		}
		this.updateBankTitle();

		String[] lines = null;
		int layer = -1;
		int[] hovered = this.ctx.isMenuOpen() ? null : this.ctx.getHoveredItem();
		if (hovered != null && this.shownIn(hovered[0])) {
			lines = this.lines(hovered[2], hovered[3]);
			layer = hovered[4];
		}
		this.shown = lines;
		this.shownLayer = lines == null ? -1 : layer;

		// The sidebar is repainted only when the game has a reason to, so a box drawn there has to
		// ask for every frame it is up - and for one more after, or it stays behind.
		boolean onSidebar = this.shownLayer == Overlay.LAYER_SIDEBAR;
		if (onSidebar || this.sidebarDirty) {
			this.ctx.requestSidebarRedraw();
		}
		this.sidebarDirty = onSidebar;
	}
}
