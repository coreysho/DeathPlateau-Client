/*
 * Headless test for the Item prices plugin.
 *
 * WHAT THIS GUARDS. A price box is a number nobody checks against anything: the player hovers a
 * stack and believes it. A stack priced as one of it, an alch at the wrong fraction, a profit that
 * forgot the rune, a bank tab totalled over the whole bank, a box on the item one cell over in a
 * bank tab - each of those draws a perfectly ordinary looking box with the wrong number in it.
 * And the loot tracker prices the same items, so the two disagreeing about one is a bug a player
 * WILL see.
 *
 * So the lines, the settings, the bank's title and the placement are tested as arithmetic with no
 * client under them; the component and obj ids are checked against the content when it is beside
 * this repo; and, where there is a display to build a Client on, the whole path is run for real:
 * the client's own hit test over a bank tab, the API reading it back, the plugin's box and the
 * bank title it writes, and the loot tracker asked the same question through the same context.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import jagex2.client.Client;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.config.ObjType;
import jagex2.dash3d.ClientPlayer;
import jagex2.io.Packet;

public class ItemPricesTest {

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String why) {
		System.out.println("  SKIP  " + why);
	}

	/** A sword worth 100, a stack of feathers worth 2, an untradeable cape worth 1,000, a nature rune at 180, a thing worth nothing. */
	static final int SWORD = 1001;
	static final int FEATHER = 1003;
	static final int CAPE = 2000;
	static final int WORTHLESS = 1002;

	static final Map<Integer, Long> VALUES = new HashMap<Integer, Long>();
	static final Set<Integer> UNTRADEABLE = new HashSet<Integer>();

	static {
		VALUES.put(SWORD, 100L);
		VALUES.put(FEATHER, 2L);
		VALUES.put(CAPE, 1000L);
		VALUES.put(ItemPricesPlugin.NATURE_RUNE, 180L);
		VALUES.put(WORTHLESS, 0L);
		VALUES.put(25000, 25000L);
		UNTRADEABLE.add(CAPE);
	}

	static ItemPricesPlugin table() {
		ItemPricesPlugin p = new ItemPricesPlugin();
		p.lookup = new ItemPricesPlugin.Lookup() {
			public long value(int objId) {
				Long v = VALUES.get(objId);
				return v == null ? 0 : v;
			}

			public boolean untradeable(int objId) {
				return UNTRADEABLE.contains(objId);
			}
		};
		return p;
	}

	static String join(String[] lines) {
		return lines == null ? "null" : Arrays.asList(lines).toString();
	}

	public static void main(String[] args) throws Exception {
		System.out.println("1. the box");
		box();
		System.out.println();
		System.out.println("2. where it shows");
		where();
		System.out.println();
		System.out.println("3. the bank's title");
		bank();
		System.out.println();
		System.out.println("4. the box stays on screen");
		placement();
		System.out.println();
		System.out.println("5. the same prices as the loot tracker");
		samePrices();
		System.out.println();
		System.out.println("6. the content's ids");
		content();
		System.out.println();
		System.out.println("7. in a client");
		inAClient();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed");
		System.exit(0);
	}

	// ------------------------------------------------------------------ 1

	static void box() {
		ItemPricesPlugin p = table();
		check(join(p.lines(SWORD, 1)).equals("[Value: 100 gp, HA: 60 gp]"),
			"one sword: its value and its alch, RuneLite's two lines (" + join(p.lines(SWORD, 1)) + ")");
		check(join(p.lines(SWORD, 5)).equals("[Value: 500 gp (100 ea), HA: 300 gp (60 ea)]"),
			"five swords are worth five swords, and say what one is (" + join(p.lines(SWORD, 5)) + ")");
		check(join(p.lines(25000, 100)).equals("[Value: 2.5M gp (25K ea), HA: 1.5M gp (15K ea)]"),
			"big numbers shortened the loot tracker's way (" + join(p.lines(25000, 100)) + ")");
		p.showEA = false;
		check(join(p.lines(SWORD, 5)).equals("[Value: 500 gp, HA: 300 gp]"), "price each off: no (ea)");
		p.showEA = true;
		check(join(p.lines(FEATHER, 1000)).equals("[Value: 2,000 gp (2 ea), HA: 1,000 gp (1 ea)]"),
			"an alch is never less than a coin, as the content pays it (" + join(p.lines(FEATHER, 1000)) + ")");

		p.showValue = false;
		check(join(p.lines(SWORD, 1)).equals("[HA: 60 gp]"), "store value off: the alch alone");
		p.showValue = true;
		p.showHAValue = false;
		check(join(p.lines(SWORD, 1)).equals("[Value: 100 gp]"), "alch off: the value alone");
		p.showValue = false;
		check(p.lines(SWORD, 1) == null, "both off: no box at all");
		p.showValue = true;
		p.showHAValue = true;

		p.showAlchProfit = true;
		String[] sword = p.lines(SWORD, 2);
		check(sword != null && sword.length == 3 && sword[2].equals("HA Profit: @red@-240 gp (-120 ea)@whi@"),
			"profit is the alch less a nature rune, in red when it loses (" + join(sword) + ")");
		String[] cape = p.lines(CAPE, 1);
		check(cape != null && cape.length == 3 && cape[2].equals("HA Profit: @gre@420 gp@whi@"),
			"and in green when it pays: 600 - 180 (" + join(cape) + ")");
		p.showHAValue = false;
		check(p.lines(SWORD, 1).length == 1, "no profit line without the alch it is about");
		p.showHAValue = true;
		p.showAlchProfit = false;

		check(p.lines(SWORD, 0) == null, "a bank placeholder has none of the item and no box");
		check(p.lines(WORTHLESS, 3) == null, "nothing for an item with no store price, as RuneLite");
		check(join(p.lines(ItemPricesPlugin.COINS, 1234567)).equals("[1,234,567 gp]"),
			"coins are their count, and nothing about alching them");
		check(join(p.lines(ItemPricesPlugin.PLATINUM_TOKEN, 3)).equals("[3,000 gp]"),
			"a platinum token is a thousand coins");
		check(p.lines(CAPE, 1) != null, "an untradeable item still has a box by default");
		p.hideUntradeables = true;
		check(p.lines(CAPE, 1) == null, "and none once untradeables are hidden");
		check(p.lines(SWORD, 1) != null, "which hides only the untradeable ones");
		p.hideUntradeables = false;
	}

	// ------------------------------------------------------------------ 2

	static void where() {
		ItemPricesPlugin p = table();
		boolean bags = true;
		for (int i = 0; i < ItemPricesPlugin.BAG.length; i++) {
			bags &= p.shownIn(ItemPricesPlugin.BAG[i]);
		}
		check(bags, "every view of the bag shows a box: the tab, beside the bank, a trade, a duel, a shop");
		check(p.shownIn(ItemPricesPlugin.BANK), "the bank");
		check(p.shownIn(ItemPricesPlugin.WORN), "the worn equipment");
		check(!p.shownIn(3900), "not a shop's stock, which RuneLite leaves alone too");
		p.showInventory = false;
		check(!p.shownIn(ItemPricesPlugin.INVENTORY) && !p.shownIn(ItemPricesPlugin.BANK_SIDE),
			"inventory off: no box on the bag, wherever it is");
		check(p.shownIn(ItemPricesPlugin.BANK), "...but still on the bank");
		p.showInventory = true;
		p.showWhileBanking = false;
		check(!p.shownIn(ItemPricesPlugin.BANK) && p.shownIn(ItemPricesPlugin.BANK_SIDE),
			"bank off: none on the bank, still on the bag beside it");
		p.showWhileBanking = true;
		p.showWhileEquipment = false;
		check(!p.shownIn(ItemPricesPlugin.WORN), "equipment off: none on the worn tab");
	}

	// ------------------------------------------------------------------ 3

	static void bank() {
		check(ItemPricesPlugin.bankValueText(1234567, 740000, true, false, false).equals(" (1.2M)"),
			"the title's value alone is unlabelled, as RuneLite's");
		check(ItemPricesPlugin.bankValueText(1234567, 740000, true, true, false).equals(" (Value: 1.2M) (HA: 740K)"),
			"both, and each says which it is");
		check(ItemPricesPlugin.bankValueText(1234567, 740000, true, false, true).equals(" (1,234,567)"),
			"exact, with commas");
		check(ItemPricesPlugin.bankValueText(0, 0, true, true, false).equals(""), "an empty tab adds nothing");

		ItemPricesPlugin p = table();
		int[] ids = { SWORD, CAPE, ItemPricesPlugin.COINS, SWORD, ItemPricesPlugin.PLATINUM_TOKEN, -1 };
		int[] counts = { 5, 1, 10000, 0, 2, 0 };
		long[] all = p.total(ids, counts, new int[] { 0, 1, 2, 3, 4, 5 });
		check(all[0] == 500 + 1000 + 10000 + 2000, "the bank's value: every stack, coins and tokens at face (" + all[0] + ")");
		check(all[1] == 300 + 600 + 10000 + 2000, "and its alch, coins and tokens still at face, as RuneLite's bank (" + all[1] + ")");
		long[] tab = p.total(ids, counts, new int[] { 2, 0 });
		check(tab[0] == 10500, "a tab is the slots it shows, not the whole bank (" + tab[0] + ")");
		check(p.total(ids, counts, new int[] { 3 })[0] == 0, "a placeholder is worth nothing");
		check(p.total(null, counts, new int[] { 0 })[0] == 0, "no bank, no value, no crash");
	}

	// ------------------------------------------------------------------ 4

	static void placement() {
		int[] at = ItemPricesPlugin.place(50, 50, 100, 30, 190, 261);
		check(at[0] == 62 && at[1] == 66, "below and right of the cursor, clear of it");
		at = ItemPricesPlugin.place(150, 50, 100, 30, 190, 261);
		check(at[0] + 100 <= 190 && at[0] < 150, "flipped left at the sidebar's right edge (" + at[0] + ")");
		at = ItemPricesPlugin.place(50, 250, 100, 30, 190, 261);
		check(at[1] + 30 <= 261 && at[1] < 250, "flipped above at the bottom (" + at[1] + ")");
		at = ItemPricesPlugin.place(10, 10, 250, 30, 190, 261);
		check(at[0] >= 0 && at[1] >= 0, "never off the top or the left, even when it is wider than the room");
	}

	// ------------------------------------------------------------------ 5

	static void samePrices() {
		check(LootTracker.highAlch(100) == 60, "high alchemy is six tenths");
		check(LootTracker.highAlch(999) == 599, "rounded down, as scale(6, 10, ...) does");
		check(LootTracker.highAlch(1) == 1, "and never less than a coin (alchemy.rs2:32)");
		check(LootTracker.highAlch(0) == 0, "nothing for nothing");
		ItemPricesPlugin p = table();
		check(p.alchEach(SWORD) == LootTracker.highAlch(100), "the box's alch is the loot tracker's sum");

		String root = System.getProperty("dp.root", ".");
		File source = new File(root, "src/main/java/jagex2/client/plugin/builtin/LootTrackerPlugin.java");
		if (!source.isFile()) {
			skip("no source tree at " + root);
			return;
		}
		try {
			String text = new String(Files.readAllBytes(source.toPath()), StandardCharsets.UTF_8);
			check(text.indexOf("* 6 / 10") < 0 && count(text, "LootTracker.highAlch(") == 2,
				"the loot tracker has no 60% of its own: its total and its tooltip both ask highAlch");
		} catch (Exception error) {
			check(false, "read LootTrackerPlugin.java (" + error + ")");
		}
	}

	static int count(String text, String what) {
		int n = 0;
		for (int at = text.indexOf(what); at >= 0; at = text.indexOf(what, at + 1)) {
			n++;
		}
		return n;
	}

	// ------------------------------------------------------------------ 6

	static File contentRepo() {
		String root = System.getProperty("dp.root", ".");
		String named = System.getProperty("dp.content", "");
		return named.length() > 0 ? new File(named) : new File(new File(root).getAbsoluteFile().getParentFile(), "DeathPlateau-Content");
	}

	static Map<String, Integer> pack(File file) throws Exception {
		Map<String, Integer> out = new HashMap<String, Integer>();
		for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
			int eq = line.indexOf('=');
			if (eq > 0) {
				try {
					out.put(line.substring(eq + 1).trim(), Integer.parseInt(line.substring(0, eq).trim()));
				} catch (NumberFormatException notAnId) {
					// a comment or a header
				}
			}
		}
		return out;
	}

	static void content() throws Exception {
		File content = contentRepo();
		if (!new File(content, "pack/interface.pack").isFile()) {
			skip("no content repo at " + content + ", so the ids cannot be checked against it");
			return;
		}
		Map<String, Integer> ifs = pack(new File(content, "pack/interface.pack"));
		check(Integer.valueOf(ItemPricesPlugin.INVENTORY).equals(ifs.get("inventory:inv")), "inventory:inv is " + ifs.get("inventory:inv"));
		check(Integer.valueOf(ItemPricesPlugin.BANK_SIDE).equals(ifs.get("bank_side:inv")), "bank_side:inv is " + ifs.get("bank_side:inv"));
		check(Integer.valueOf(ItemPricesPlugin.TRADE_SIDE).equals(ifs.get("tradeside:inv")), "tradeside:inv is " + ifs.get("tradeside:inv"));
		check(Integer.valueOf(ItemPricesPlugin.DUEL_SIDE).equals(ifs.get("duel_side:inv")), "duel_side:inv is " + ifs.get("duel_side:inv"));
		check(Integer.valueOf(ItemPricesPlugin.SHOP_SIDE).equals(ifs.get("shop_template_side:inv")), "shop_template_side:inv is " + ifs.get("shop_template_side:inv"));
		check(Integer.valueOf(ItemPricesPlugin.BANK).equals(ifs.get("bank_main:bank")), "bank_main:bank is " + ifs.get("bank_main:bank"));
		check(Integer.valueOf(ItemPricesPlugin.BANK_WINDOW).equals(ifs.get("bank_main")), "bank_main is " + ifs.get("bank_main"));
		check(Integer.valueOf(ItemPricesPlugin.BANK_TITLE).equals(ifs.get("bank_main:com_90")), "the bank's title is " + ifs.get("bank_main:com_90"));
		check(Integer.valueOf(ItemPricesPlugin.WORN).equals(ifs.get("wornitems:worn")), "wornitems:worn is " + ifs.get("wornitems:worn"));

		File bankIf = new File(content, "scripts/interface_bank/interfaces/bank_main.if");
		if (bankIf.isFile()) {
			String text = new String(Files.readAllBytes(bankIf.toPath()), StandardCharsets.UTF_8).replace("\r", "");
			int at = text.indexOf("[com_90]");
			int end = at < 0 ? -1 : text.indexOf("\n[", at + 1);
			String section = at < 0 ? "" : text.substring(at, end < 0 ? text.length() : end);
			check(section.indexOf("type=text") >= 0 && section.indexOf("text=The Bank of") >= 0,
				"bank_main:com_90 is the title text, the one RuneLite's bank value goes after");
		}

		Map<String, Integer> objs = pack(new File(content, "pack/obj.pack"));
		check(Integer.valueOf(ItemPricesPlugin.COINS).equals(objs.get("coins")), "coins are " + objs.get("coins"));
		check(Integer.valueOf(ItemPricesPlugin.PLATINUM_TOKEN).equals(objs.get("platinum_token")), "a platinum token is " + objs.get("platinum_token"));
		check(Integer.valueOf(ItemPricesPlugin.NATURE_RUNE).equals(objs.get("naturerune")), "a nature rune is " + objs.get("naturerune"));
		check(!Untradeables.is(ItemPricesPlugin.COINS), "coins are tradeable");

		String python = System.getProperty("dp.python", "python3");
		try {
			ProcessBuilder pb = new ProcessBuilder(python, "tools/prices/make_untradeables.py",
				"--check", "--content", content.getAbsolutePath());
			pb.directory(new File(System.getProperty("dp.root", ".")));
			pb.redirectErrorStream(true);
			Process proc = pb.start();
			java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
			byte[] buf = new byte[4096];
			int n;
			while ((n = proc.getInputStream().read(buf)) > 0) {
				out.write(buf, 0, n);
			}
			int code = proc.waitFor();
			check(code == 0, "Untradeables is up to date with the content (" + out.toString("UTF-8").trim() + ")");
		} catch (Throwable error) {
			check(false, "the generator ran (" + error + ")");
		}
	}

	// ------------------------------------------------------------------ 7

	static Client client;
	static PluginManager manager;

	static final int BANK_LAYER = 5385;   // a layer between the window and the grid, as bank_main:com_92
	static final int INV_TAB = 3213;      // the inventory tab's root

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		objTable();
		interfaces();

		manager = new PluginManager(client, null, null, null);
		manager.reload();
		PluginManager.Entry prices = null;
		PluginManager.Entry loot = null;
		boolean startedOn = false;
		for (PluginManager.Entry entry : manager.getPlugins()) {
			if (entry.key.equals("item-prices")) {
				prices = entry;
				startedOn = entry.isEnabled();
			}
			if (entry.isEnabled()) {
				manager.setEnabled(entry, false);
			}
			if (entry.key.equals("loot-tracker")) {
				loot = entry;
			}
		}
		check(prices != null, "the plugin is built in");
		if (prices == null) {
			return;
		}
		check(!startedOn, "and starts switched off, as RuneLite's");
		manager.setEnabled(prices, true);
		ItemPricesPlugin p = (ItemPricesPlugin) plugin(prices);
		PluginContext ctx = context();

		// THE CLIENT'S OWN HIT TEST, over a bank tab. Cell 1 of the tab shows slot 0.
		client.viewportInterfaceId = ItemPricesPlugin.BANK_WINDOW;
		hover(0, Component.types[ItemPricesPlugin.BANK_WINDOW], 0, 0, cellX(1), cellY(1));
		check(client.hoveredItemCom == ItemPricesPlugin.BANK && client.hoveredItemSlot == 0,
			"the cell under the cursor is recorded as the REAL slot through the tab's cell map ("
				+ client.hoveredItemCom + ", slot " + client.hoveredItemSlot + ")");
		int[] hovered = ctx.getHoveredItem();
		check(hovered != null && hovered[0] == ItemPricesPlugin.BANK && hovered[1] == 0 && hovered[2] == SWORD
			&& hovered[3] == 5 && hovered[4] == Overlay.LAYER_SCREEN,
			"getHoveredItem: the bank, slot 0, five swords, on the game view (" + Arrays.toString(hovered) + ")");
		client.hoveredItemCom = -1;
		hover(0, Component.types[ItemPricesPlugin.BANK_WINDOW], 0, 0, cellX(2), cellY(2));
		check(client.hoveredItemCom == -1, "a blank cell padding out the tab is no item");
		check(Arrays.equals(ctx.getInvShownSlots(ItemPricesPlugin.BANK), new int[] { 2, 0 }),
			"getInvShownSlots: the slots the tab shows, in its order (" + Arrays.toString(ctx.getInvShownSlots(ItemPricesPlugin.BANK)) + ")");
		check(Arrays.equals(ctx.getInvCounts(ItemPricesPlugin.BANK), new int[] { 5, 1, 10000, 0 }),
			"getInvCounts: what is in each slot, a placeholder as 0 (" + Arrays.toString(ctx.getInvCounts(ItemPricesPlugin.BANK)) + ")");

		// The plugin, from that.
		hover(0, Component.types[ItemPricesPlugin.BANK_WINDOW], 0, 0, cellX(1), cellY(1));
		manager.onClientTick(1);
		check(join(p.shown).equals("[Value: 500 gp (100 ea), HA: 300 gp (60 ea)]") && p.shownLayer == Overlay.LAYER_SCREEN,
			"the box for the stack under the cursor, from the cache's prices (" + join(p.shown) + ")");
		String title = manager.componentText(ItemPricesPlugin.BANK_TITLE, "The Bank of Gielinor");
		check(title.equals("The Bank of Gielinor (10.5K)"),
			"the title says what the tab on screen is worth: 10,000 coins and five swords (" + title + ")");
		check(manager.componentText(ItemPricesPlugin.BANK_TITLE + 1, "Close Window").equals("Close Window"),
			"and nothing else on the window changes");
		client.menuVisible = true;
		manager.onClientTick(2);
		check(p.shown == null, "no box while a right-click menu is open over it");
		client.menuVisible = false;

		// The bag, on the sidebar.
		client.hoveredItemCom = -1;
		client.mouseX = 547 + 20;
		client.mouseY = 205 + 20;
		check(ctx.getSidebarMouseX() == 20 && ctx.getSidebarMouseY() == 20, "the cursor in the sidebar's own coordinates");
		client.mouseX = 10;
		check(ctx.getSidebarMouseX() == -1, "and -1 off it");
		hover(205, Component.types[INV_TAB], 1, 547, 547 + 10, 205 + 10);
		client.redrawSidebar = false;
		manager.onClientTick(3);
		check(p.shown != null && p.shownLayer == Overlay.LAYER_SIDEBAR, "a bag item's box goes on the sidebar");
		check(client.redrawSidebar, "and asks the sidebar to repaint, which it would not otherwise");
		client.hoveredItemCom = -1;
		client.redrawSidebar = false;
		manager.onClientTick(4);
		check(p.shown == null && client.redrawSidebar, "moving off asks once more, so the box does not stay behind");
		client.redrawSidebar = false;
		manager.onClientTick(5);
		check(!client.redrawSidebar, "and then stops asking");

		// The loot tracker, through the same context.
		if (loot != null) {
			manager.setEnabled(loot, true);
			LootTrackerPlugin lt = (LootTrackerPlugin) plugin(loot);
			lt.priceType = LootTrackerPlugin.PRICE_ALCH;
			long ltAlch = lt.prices().value(SWORD);
			lt.priceType = LootTrackerPlugin.PRICE_VALUE;
			long ltValue = lt.prices().value(SWORD);
			check(ltAlch == p.alchEach(SWORD) && ltValue == p.valueEach(SWORD) && ltValue == 100,
				"the loot tracker and the box agree on a sword: " + ltValue + " and " + ltAlch);
			manager.setEnabled(loot, false);
		}

		// Off.
		client.viewportInterfaceId = -1;
		manager.onClientTick(6);
		check(manager.componentText(ItemPricesPlugin.BANK_TITLE, "The Bank of Gielinor").equals("The Bank of Gielinor"),
			"the bank closed, the title is its own again");
		client.viewportInterfaceId = ItemPricesPlugin.BANK_WINDOW;
		manager.onClientTick(7);
		p.showBankValue = false;
		manager.onClientTick(8);
		check(manager.componentText(ItemPricesPlugin.BANK_TITLE, "T").equals("T"), "bank value off: the title is its own");
		p.showBankValue = true;
		manager.onClientTick(9);
		manager.setEnabled(prices, false);
		check(manager.componentText(ItemPricesPlugin.BANK_TITLE, "T").equals("T"),
			"the plugin off: its words come off the title with it");
		manager.setEnabled(prices, true);
		check(manager.componentText(ItemPricesPlugin.BANK_TITLE, "T").equals("T"),
			"and back on, nothing is left over from before until it has looked again");
		manager.setEnabled(prices, false);
	}

	// The bank grid's geometry, as bank_main.if has it: 12 wide, margin 6, inside com_92 at 12,71.
	static final int GRID_X = 12 + 9;
	static final int GRID_Y = 71;

	static int cellX(int cell) {
		return GRID_X + (6 + 32) * (cell % 12) + 10;
	}

	static int cellY(int cell) {
		return GRID_Y + (6 + 32) * (cell / 12) + 10;
	}

	static void hover(int y, Component root, int area, int x, int mouseX, int mouseY) {
		try {
			client.handleInterfaceInput(y, root, area, 0, x, mouseX, mouseY);
		} catch (Throwable error) {
			check(false, "the client's hit test ran (" + error + ")");
		}
	}

	/** A cache of objs with just a name and a cost, in the format ObjType.method227 reads. */
	static void objTable() {
		int count = 30000;
		java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
		data.write(0); // offset 0: an obj with nothing said about it
		int[] offsets = new int[count];
		for (Map.Entry<Integer, Long> e : VALUES.entrySet()) {
			offsets[e.getKey()] = data.size();
			data.write(2);
			byte[] name = ("Obj " + e.getKey()).getBytes(StandardCharsets.US_ASCII);
			data.write(name, 0, name.length);
			data.write(10);
			long v = e.getValue();
			data.write(12);
			data.write((int) (v >> 24) & 0xFF);
			data.write((int) (v >> 16) & 0xFF);
			data.write((int) (v >> 8) & 0xFF);
			data.write((int) v & 0xFF);
			data.write(0);
		}
		ObjType.field824 = offsets;
		ObjType.field855 = new Packet(data.toByteArray());
		ObjType.field818 = new ObjType[10];
		for (int i = 0; i < 10; i++) {
			ObjType.field818[i] = new ObjType();
			ObjType.field818[i].field845 = -1;
		}
	}

	static Component grid(int id, int width, int height, int margin) {
		Component com = new Component();
		com.id = id;
		com.type = 2;
		com.width = width;
		com.height = height;
		com.marginX = margin;
		com.marginY = margin;
		com.invSlotOffsetX = new int[20];
		com.invSlotOffsetY = new int[20];
		Component.types[id] = com;
		return com;
	}

	static Component layer(int id, int width, int height, int[] children, int[] xs, int[] ys) {
		Component com = new Component();
		com.id = id;
		com.type = 0;
		com.width = width;
		com.height = height;
		com.children = children;
		com.childX = xs;
		com.childY = ys;
		Component.types[id] = com;
		return com;
	}

	/** The bank window with a tab open, and the inventory tab, built to the content's shape. */
	static void interfaces() {
		int size = 6000;
		Component.types = new Component[size];
		Component.data = new byte[size][];

		Component bank = grid(ItemPricesPlugin.BANK, 12, 4, 6);
		bank.layer = BANK_LAYER;
		bank.invSlotObjId = new int[] { SWORD + 1, CAPE + 1, ItemPricesPlugin.COINS + 1, SWORD + 1 };
		bank.invSlotObjCount = new int[] { 5, 1, 10000, 0 };
		bank.invCellSlot = new int[48];
		Arrays.fill(bank.invCellSlot, -1);
		// a tab showing the coins, then the swords, then padding
		bank.invCellSlot[0] = 2;
		bank.invCellSlot[1] = 0;
		layer(BANK_LAYER, 468, 222, new int[] { ItemPricesPlugin.BANK }, new int[] { 9 }, new int[] { 0 });
		Component title = new Component();
		title.id = ItemPricesPlugin.BANK_TITLE;
		title.type = 4;
		title.text = "The Bank of Gielinor";
		Component.types[ItemPricesPlugin.BANK_TITLE] = title;
		layer(ItemPricesPlugin.BANK_WINDOW, 512, 334, new int[] { ItemPricesPlugin.BANK_TITLE, BANK_LAYER },
			new int[] { 9, 12 }, new int[] { 12, 71 });

		Component inv = grid(ItemPricesPlugin.INVENTORY, 4, 7, 10);
		inv.invSlotObjId = new int[28];
		inv.invSlotObjCount = new int[28];
		inv.invSlotObjId[0] = FEATHER + 1;
		inv.invSlotObjCount[0] = 250;
		layer(INV_TAB, 190, 261, new int[] { ItemPricesPlugin.INVENTORY }, new int[] { 0 }, new int[] { 0 });
	}

	static PluginContext context() throws Exception {
		java.lang.reflect.Field field = PluginManager.class.getDeclaredField("ctx");
		field.setAccessible(true);
		return (PluginContext) field.get(manager);
	}

	static Object plugin(PluginManager.Entry entry) throws Exception {
		java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
		field.setAccessible(true);
		return field.get(entry);
	}
}
