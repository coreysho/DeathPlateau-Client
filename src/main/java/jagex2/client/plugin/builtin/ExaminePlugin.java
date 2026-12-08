package jagex2.client.plugin.builtin;

import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.MenuOptionClicked;

/**
 * What an item is worth, said after its examine text: "Price of 3 x Lobster: Value 450 (150ea)
 * HA value 270 (90ea)". RuneLite's Examine.
 *
 * WHAT IS RUNELITE'S. The line, its wording and its two colours (the numbers and the name in the
 * examine highlight's blue); the quantity - a stack in the bag, the bank or the worn tab is priced
 * whole, with the price of one beside it, while a shop's stock and an item on the ground are priced
 * as one, as RuneLite prices them; nothing for coins; nothing at all for an item worth nothing either
 * way; and a noted item priced as the item it is a note of.
 *
 * WHAT IS DIFFERENT. There is no Grand Exchange, so "GE average" is "Value", the store value - the
 * cache's own price, the one Item prices and the loot tracker show, so an item is worth the same
 * wherever the player looks (ctx.getObjValue, high alchemy by LootTracker.highAlch). Platinum tokens
 * are worth 1,000 coins each and cannot be alched, as Item prices counts them.
 *
 * WHICH CLICK. Obj examines are the client's own (Client.useMenuOption, actions 1094 for an item in
 * an inventory grid and 1564 for one on the ground): the examine line is written right after the
 * click, in the same call, so the click is noted, the next game message is its examine, and the
 * price goes in after it. A click that writes no line - another plugin stopped it - is forgotten at
 * the next frame rather than pricing whatever game message comes next. An npc's examine is the
 * server's and a loc's has no price, so neither is touched.
 */
@PluginDescriptor(
	name = "Examine",
	description = "Shows additional examine information (store value, high alchemy value)",
	key = "examine",
	apiLevel = 25
)
public final class ExaminePlugin extends Plugin {

	/** Client.useMenuOption: Examine on an item in an inventory grid (paramA obj, paramB slot, paramC component). */
	static final int EXAMINE_HELD = 1094;
	/** ...and on an item on the ground (paramA obj). */
	static final int EXAMINE_GROUND = 1564;

	/** shop_template:inv - a shop's stock (pack/interface.pack:3489). Priced as one, as RuneLite's SHOPMAIN. */
	static final int SHOP_STOCK = 3900;

	/** coins (pack/obj.pack:996): RuneLite says nothing for them. */
	static final int COINS = ItemPricesPlugin.COINS;
	/** platinum_token (obj.pack:8473): 1,000 coins, and alchemy cannot take it. */
	static final int PLATINUM_TOKEN = ItemPricesPlugin.PLATINUM_TOKEN;

	static final String NORMAL = "@bla@";
	static final String HIGHLIGHT = "@blu@";

	/** The examine waiting for its line: {obj, quantity}, or null. RuneLite's PendingExamine. */
	int[] pending;

	@Override
	protected void startUp() {
		this.pending = null;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		this.pending = null;
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event) {
		if (event.isConsumed()) {
			return;
		}
		if (event.action == EXAMINE_HELD) {
			this.pending = new int[] { event.paramA, this.quantity(event.paramC, event.paramB) };
		} else if (event.action == EXAMINE_GROUND) {
			this.pending = new int[] { event.paramA, -1 };
		}
	}

	/** How many the examined slot holds: RuneLite's findItemFromWidget, a shop's stock as one. */
	int quantity(int comId, int slot) {
		if (comId == SHOP_STOCK || this.ctx == null) {
			return 1;
		}
		int[] counts = this.ctx.getInvCounts(comId);
		return counts == null || slot < 0 || slot >= counts.length ? 1 : counts[slot];
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		int[] examined = this.pending;
		if (examined == null || event.type != 0) {
			return;
		}
		this.pending = null;
		String line = this.priceLine(examined[0], examined[1]);
		if (line != null) {
			this.ctx.addChatMessage(line);
		}
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		// the examine line comes in the same call as the click, or not at all
		this.pending = null;
	}

	/** Where a price comes from. The ctx in game; a table in the test. */
	interface Prices {
		String name(int objId);

		long value(int objId);

		int unnoted(int objId);
	}

	Prices prices = new Prices() {
		public String name(int objId) {
			return ExaminePlugin.this.ctx.getObjName(objId);
		}

		public long value(int objId) {
			return Math.max(0, ExaminePlugin.this.ctx.getObjValue(objId));
		}

		public int unnoted(int objId) {
			return ExaminePlugin.this.ctx.getUnnotedObj(objId);
		}
	};

	/** RuneLite's getItemPrice: the line, or null when there is nothing worth saying. */
	String priceLine(int objId, int quantity) {
		if (objId < 0) {
			return null;
		}
		int item = this.prices.unnoted(objId);
		if (item == COINS) {
			return null;
		}
		quantity = Math.max(1, quantity);
		long value = item == PLATINUM_TOKEN ? 1000L : this.prices.value(item);
		long alch = item == PLATINUM_TOKEN ? 0L : LootTracker.highAlch(value);
		if (value <= 0 && alch <= 0) {
			return null;
		}
		StringBuilder out = new StringBuilder();
		out.append(NORMAL).append("Price of ").append(HIGHLIGHT);
		if (quantity > 1) {
			out.append(LootTracker.commas(quantity)).append(" x ");
		}
		String name = this.prices.name(objId);
		out.append(name == null ? "" : name.replace("@", "")).append(NORMAL).append(':');
		if (value > 0) {
			each(out, " Value ", value, quantity);
		}
		if (alch > 0) {
			each(out, " HA value ", alch, quantity);
		}
		return out.toString();
	}

	/** " Value 450 (150ea)": the stack's worth in the highlight, and one's beside it for a stack. */
	private static void each(StringBuilder out, String label, long price, int quantity) {
		out.append(NORMAL).append(label).append(HIGHLIGHT).append(LootTracker.commas(price * quantity));
		if (quantity > 1) {
			out.append(NORMAL).append(" (").append(HIGHLIGHT).append(LootTracker.commas(price)).append(NORMAL).append("ea)");
		}
	}
}
