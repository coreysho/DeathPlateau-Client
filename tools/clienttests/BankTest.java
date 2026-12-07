/*
 * Headless test for the Bank plugin (RuneLite's) and Left-click swaps' bank shift-clicks.
 *
 * WHAT THIS GUARDS. Every way these go wrong is a bank that quietly does the wrong thing with
 * somebody's items: a value search that compares one feather where RuneLite compares the stack and
 * so finds nothing, "1.5m" read as 1 or 15, a range that leaves out its own ends; a Deposit
 * inventory button that still empties the pack on a left click with its guard on - or a guard that
 * swallows clicks on everything; Ctrl+F stealing an amount or a name being typed; a shift-click
 * that withdraws All when the player chose 1.
 *
 *   1. the value search: RuneLite's syntax, its edge cases, and the stack it compares
 *   2. the search shortcut's binding
 *   3. in a client: the search box, the shortcut, the left-click guards and Shift at the bank
 *   4. against the content: the buttons' ids and the words on the bank's menus
 */
package jagex2.client.plugin.builtin;

import java.awt.event.KeyEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import jagex2.client.BankOsrs;
import jagex2.client.Client;
import jagex2.client.GameShell;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.PluginApi;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.config.ObjType;
import jagex2.dash3d.ClientPlayer;
import jagex2.io.Packet;

public class BankTest {

	static int fails;
	static int skips;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String why) {
		System.out.println("  skip " + why);
		skips++;
	}

	public static void main(String[] args) throws Exception {
		System.out.println("1. the value search");
		valueSearch();
		System.out.println();
		System.out.println("2. the search shortcut's binding");
		bindings();
		System.out.println();
		System.out.println("3. in a client");
		inAClient();
		System.out.println();
		System.out.println("4. against the content");
		content();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		System.exit(0);
	}

	// ------------------------------------------------------------------ 1

	static BankPlugin.ValueQuery q(String text) {
		return BankPlugin.ValueQuery.parse(text);
	}

	/** Whether {@code text} finds an item worth value and alch each, of which the bank holds total. */
	static boolean finds(String text, long value, long alch, long total) {
		BankPlugin.ValueQuery query = q(text);
		return query != null && query.matches(value, alch, total);
	}

	static void valueSearch() {
		// What is a value search and what is a name.
		String[] searches = { ">1m", "<100k", "=5", "100k-1m", ">=5", "<=5", "qty>5", "ge>1m", "ha<10", "alch=0",
			"QTY>5", ">1M", ">1.5m", "> 5", " >5", "100k - 1m", "qty >5", "i>5", "ha i>5", "per<10", "iv=1", "individual>0",
			">2b", "0-0" };
		String bad = "";
		for (String s : searches) {
			if (q(s) == null) {
				bad += " [" + s + "]";
			}
		}
		check(bad.isEmpty(), "RuneLite's syntax is a value search: >1m, <100k, =5, 100k-1m, >=, <=, qty/ge/ha/alch, i/per,"
			+ " any case, spaces round the operator" + bad);
		String[] names = { "dragon", "", "1m", ">", "<", ">1x", "5-", "-5", "->5", ">1.m", ">.5", "qty", "iv", ">1m ",
			"=>5", ">>5", "1m-", ">1kk", "ge", "rune >1m", ">-5", "1,000", ">1,000", "gp>5" };
		bad = "";
		for (String s : names) {
			if (q(s) != null) {
				bad += " [" + s + "]";
			}
		}
		check(bad.isEmpty(), "and anything else is a name search: words, a bare number, an operator alone, a broken number,"
			+ " a trailing space, a doubled operator" + bad);

		// The numbers.
		check(BankPlugin.ValueQuery.quantity("5") == 5 && BankPlugin.ValueQuery.quantity("5k") == 5000
			&& BankPlugin.ValueQuery.quantity("5m") == 5000000 && BankPlugin.ValueQuery.quantity("5b") == 5000000000L,
			"k, m and b are thousands, millions and billions");
		check(BankPlugin.ValueQuery.quantity("1.5m") == 1500000 && BankPlugin.ValueQuery.quantity("2.25K") == 2250,
			"a decimal point is exact: 1.5m is 1,500,000 and 2.25K is 2,250");
		check(BankPlugin.ValueQuery.quantity("1.1m") == 1100000 && BankPlugin.ValueQuery.quantity("0.3k") == 300,
			"...with no float rounding: 1.1m is 1,100,000 and 0.3k is 300");
		check(BankPlugin.ValueQuery.quantity("0.0001k") == 0, "less than a coin is none");
		check(BankPlugin.ValueQuery.quantity("99999999999999999999b") == Long.MAX_VALUE,
			"a number past a long is as big as a long, not wrapped round to a negative");
		check(q(">1m") != null && q(">1m").low == 1000000 && ">".equals(q(">1m").op) && q("100k-1m") != null
			&& q("100k-1m").op == null && q("100k-1m").low == 100000 && q("100k-1m").high == 1000000,
			">1m and 100k-1m parse to their numbers");
		check(q(">=5") != null && ">=".equals(q(">=5").op) && q("<=5") != null && "<=".equals(q("<=5").op)
			&& q("=5") != null && "=".equals(q("=5").op), ">= and <= are their own operators, not > and a broken =5");

		// The comparisons, at their edges.
		check(finds(">5", 6, 0, 1) && !finds(">5", 5, 0, 1), "> is strictly more");
		check(finds("<5", 4, 0, 1) && !finds("<5", 5, 0, 1), "< is strictly less");
		check(finds(">=5", 5, 0, 1) && !finds(">=5", 4, 0, 1), ">= takes the number itself");
		check(finds("<=5", 5, 0, 1) && !finds("<=5", 6, 0, 1), "<= takes the number itself");
		check(finds("=5", 5, 0, 1) && !finds("=5", 6, 0, 1) && !finds("=5", 4, 0, 1), "= is exactly");
		check(finds("5-10", 5, 0, 1) && finds("5-10", 10, 0, 1) && finds("5-10", 7, 0, 1)
			&& !finds("5-10", 4, 0, 1) && !finds("5-10", 11, 0, 1), "a range takes both its ends and nothing outside");
		check(!finds("10-5", 7, 0, 1), "a range written backwards finds nothing, as RuneLite's");

		// THE STACK, as RuneLite compares it.
		check(finds(">1m", 2, 1, 1000000), "a million feathers at 2 each are worth more than 1m: the stack is compared");
		check(!finds("i>1m", 2, 1, 1000000) && finds("i=2", 2, 1, 1000000),
			"i compares one of them instead (RuneLite's individual)");
		check(finds("qty>5", 1000, 600, 6) && !finds("qty>5", 1000, 600, 5) && finds("qty=1", 1000, 600, 1),
			"qty is how many");
		check(finds("qty=1", 0, 0, 1) && finds("qty i=1", 9, 9, 50),
			"qty with i is 1, the one of it");
		// ge, ha and no prefix.
		check(finds("ge=100", 100, 60, 1) && !finds("ge=60", 100, 60, 1), "ge is the store value");
		check(finds("ha=60", 100, 60, 1) && finds("alch=60", 100, 60, 1) && !finds("ha=100", 100, 60, 1),
			"ha and alch are high alchemy");
		check(finds("=100", 100, 60, 1) && !finds("=60", 100, 60, 1), "no prefix is the larger of the two, as RuneLite");
		check(finds("=7", 5, 7, 1), "...whichever that is");
		// A placeholder.
		check(finds("<1", 500, 300, 0) && finds("=0", 500, 300, 0) && finds("qty=0", 500, 300, 0)
			&& !finds(">0", 500, 300, 0) && !finds("i>0", 500, 300, 0),
			"a placeholder (none held) is worth nothing and holds nothing, even one of it");
		check(finds(">2b", 1000000, 600000, 2147483647L) && finds("qty=2147483647", 1, 1, 2147483647L),
			"a full stack of a dear item does not overflow");

		// The prices are Item prices'.
		ItemPricesPlugin prices = new ItemPricesPlugin();
		prices.lookup = new ItemPricesPlugin.Lookup() {
			public long value(int objId) {
				return objId == 1333 ? 25000 : objId == ItemPricesPlugin.COINS ? 3 : objId == ItemPricesPlugin.PLATINUM_TOKEN ? 7 : 0;
			}

			public boolean untradeable(int objId) {
				return false;
			}
		};
		int[][] cases = { { 1333, 25000 }, { ItemPricesPlugin.COINS, 3 }, { ItemPricesPlugin.PLATINUM_TOKEN, 7 }, { 4151, 0 } };
		String off = "";
		for (int[] c : cases) {
			if (BankPlugin.valueEach(c[0], c[1]) != prices.valueEach(c[0]) || BankPlugin.alchEach(c[0], c[1]) != prices.alchEach(c[0])) {
				off += " " + c[0] + ": " + BankPlugin.valueEach(c[0], c[1]) + "/" + BankPlugin.alchEach(c[0], c[1])
					+ " against " + prices.valueEach(c[0]) + "/" + prices.alchEach(c[0]);
			}
		}
		check(off.isEmpty(), "value and high alchemy are Item prices' Value and HA - coins 1, a platinum token 1000" + off);
		check(BankPlugin.valueEach(1333, -5) == 0, "a negative cache value is none");
	}

	// ------------------------------------------------------------------ 2

	static boolean bind(String setting, int code, int mods) {
		int[] b = BankPlugin.keybind(setting);
		return b != null && b[0] == code && b[1] == mods;
	}

	static void bindings() {
		BankPlugin p = new BankPlugin();
		check("Ctrl+F".equals(p.searchKeybind), "the shortcut is Ctrl+F, as RuneLite's");
		check(bind("Ctrl+F", KeyEvent.VK_F, BankPlugin.CTRL), "\"Ctrl+F\" is F with Ctrl");
		check(bind(" ctrl + f ", KeyEvent.VK_F, BankPlugin.CTRL) && bind("Control+F", KeyEvent.VK_F, BankPlugin.CTRL),
			"any case, spaces, and Control for Ctrl");
		check(bind("Alt+S", KeyEvent.VK_S, BankPlugin.ALT) && bind("Shift+F", KeyEvent.VK_F, BankPlugin.SHIFT)
			&& bind("Ctrl+Shift+F", KeyEvent.VK_F, BankPlugin.CTRL | BankPlugin.SHIFT),
			"Alt, Shift, and two at once");
		check(bind("F3", KeyEvent.VK_F3, 0) && bind("Ctrl+F12", KeyEvent.VK_F12, BankPlugin.CTRL) && bind("f1", KeyEvent.VK_F1, 0),
			"F1 to F12, alone or with a modifier");
		check(bind("F", KeyEvent.VK_F, 0) && bind("`", KeyEvent.VK_BACK_QUOTE, 0), "a key alone");
		String[] none = { "", "Ctrl+", "+F", "Hyper+F", "F13", "F0", "Ctrl+FF", "Ctrl F" };
		String bad = "";
		for (String s : none) {
			if (BankPlugin.keybind(s) != null) {
				bad += " [" + s + "]";
			}
		}
		check(bad.isEmpty() && BankPlugin.keybind(null) == null, "a blank, a modifier alone, an unknown one or F13 is no shortcut" + bad);
		check(BankPlugin.types(BankPlugin.keybind("F")) && BankPlugin.types(BankPlugin.keybind("Shift+F"))
			&& !BankPlugin.types(BankPlugin.keybind("Ctrl+F")) && !BankPlugin.types(BankPlugin.keybind("Alt+F"))
			&& !BankPlugin.types(BankPlugin.keybind("F3")) && !BankPlugin.types(BankPlugin.keybind("Esc")),
			"a letter alone or with Shift types one; with Ctrl or Alt, an F-key or Escape does not");
	}

	// ------------------------------------------------------------------ 3

	static final int ROOT = 5292;      // bank_main
	static final int GRID = ItemPricesPlugin.BANK;      // bank_main:bank, 5382
	static final int SIDE = ItemPricesPlugin.BANK_SIDE; // bank_side:inv, 2006
	static final int SIDE_ROOT = 2005;

	static final int FEATHER = 314;
	static final int SCIMITAR = 1333;
	static final int BONES = 536;
	static final int HELD_BACK = 1079; // a placeholder
	static final int COINS = ItemPricesPlugin.COINS;
	static final int FILLER = BankOsrs.FILLER_OBJ;

	static Client client;
	static java.awt.Component source;
	static PluginManager manager;

	static void press(int code, char ch) {
		client.keyPressed(new KeyEvent(source, KeyEvent.KEY_PRESSED, 0L, 0, code, ch));
	}

	static void release(int code, char ch) {
		client.keyReleased(new KeyEvent(source, KeyEvent.KEY_RELEASED, 0L, 0, code, ch));
	}

	static void tap(int code, char ch) {
		press(code, ch);
		release(code, ch);
	}

	static String drain() {
		StringBuilder out = new StringBuilder();
		for (int key = client.pollKey(); key != -1; key = client.pollKey()) {
			out.append(out.length() == 0 ? "" : ",").append(key);
		}
		return out.toString();
	}

	/** Ctrl held, the key pressed and let go, Ctrl let go; then a frame. */
	static void ctrl(int code, char ch) {
		press(KeyEvent.VK_CONTROL, KeyEvent.CHAR_UNDEFINED);
		tap(code, ch);
		release(KeyEvent.VK_CONTROL, KeyEvent.CHAR_UNDEFINED);
		client.handleInputKey();
		manager.onClientTick(tick++);
	}

	static int tick = 1;

	/** Names and store values, in the format ObjType decodes: 2 a name, 12 a cost, 0 the end. */
	static void objTable() {
		int count = 30000;
		java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
		data.write(0);
		int[] offsets = new int[count];
		offsets[FEATHER] = obj(data, "Feather", 2);
		offsets[SCIMITAR] = obj(data, "Rune scimitar", 25000);
		offsets[BONES] = obj(data, "Dragon bones", 1);
		offsets[HELD_BACK] = obj(data, "Rune platelegs", 64000);
		offsets[COINS] = obj(data, "Coins", 1);
		offsets[FILLER] = obj(data, "Bank filler", 0);
		ObjType.field824 = offsets;
		ObjType.field855 = new Packet(data.toByteArray());
		ObjType.field818 = new ObjType[10];
		for (int i = 0; i < 10; i++) {
			ObjType.field818[i] = new ObjType();
			ObjType.field818[i].field845 = -1;
		}
	}

	static int obj(java.io.ByteArrayOutputStream data, String name, int cost) {
		int at = data.size();
		data.write(2);
		byte[] b = name.getBytes(StandardCharsets.US_ASCII);
		data.write(b, 0, b.length);
		data.write(10);
		data.write(12);
		data.write(cost >>> 24);
		data.write(cost >>> 16);
		data.write(cost >>> 8);
		data.write(cost);
		data.write(0);
		return at;
	}

	static Component com(int id, int type, int layer) {
		Component c = new Component();
		c.id = id;
		c.type = type;
		c.layer = layer;
		c.width = 36;
		c.height = 36;
		Component.types[id] = c;
		return c;
	}

	static void world() {
		Component.types = new Component[40000];
		Component.data = new byte[40000][];
		Component grid = com(GRID, 2, ROOT);
		grid.width = 8;
		grid.height = 50;
		grid.clientCode = 206;
		grid.invSlotObjId = new int[400];
		grid.invSlotObjCount = new int[400];
		grid.invSlotOffsetX = new int[20];
		grid.invSlotOffsetY = new int[20];
		int[] ids = { FEATHER, SCIMITAR, BONES, HELD_BACK, COINS, FILLER, FEATHER };
		int[] counts = { 600000, 1, 3, 0, 5000000, 0, 400000 };
		for (int i = 0; i < ids.length; i++) {
			grid.invSlotObjId[i] = ids[i] + 1;
			grid.invSlotObjCount[i] = counts[i];
		}
		Component root = com(ROOT, 0, ROOT);
		root.width = 512;
		root.height = 334;
		root.children = new int[] { GRID };
		root.childX = new int[] { 0 };
		root.childY = new int[] { 0 };
		Component side = com(SIDE, 2, SIDE_ROOT);
		side.invSlotObjId = new int[28];
		side.invSlotObjCount = new int[28];
		Component depinv = com(BankPlugin.DEPOSIT_INVENTORY, 5, ROOT);
		depinv.buttonType = 1;
		depinv.option = "Deposit inventory";
		Component depworn = com(BankPlugin.DEPOSIT_WORN, 5, ROOT);
		depworn.buttonType = 1;
		depworn.option = "Deposit worn items";
		Component lock = com(BankPlugin.PLACEHOLDERS, 5, ROOT);
		lock.buttonType = 4;
		lock.option = "Always set placeholders";
		Component release = com(BankPlugin.RELEASE_PLACEHOLDERS, 5, ROOT);
		release.buttonType = 1;
		release.option = "Release all placeholders";
		client.bankGridCom = GRID;
	}

	/** The slots the bank grid shows, in cell order, as obj names. */
	static String shown() {
		Component grid = Component.types[GRID];
		StringBuilder out = new StringBuilder();
		if (grid.invCellSlot == null) {
			return "(no map)";
		}
		for (int i = 0; i < grid.invCellSlot.length; i++) {
			int slot = grid.invCellSlot[i];
			if (slot >= 0) {
				out.append(out.length() == 0 ? "" : ", ").append(slot);
			}
		}
		return out.toString();
	}

	static String search(String text) {
		client.bankSearchText = text;
		client.applyBankSearch();
		return shown();
	}

	static void setSwitch(boolean on) {
		client.varps[BankOsrs.VARP_SWITCH] = on ? 1 : 0;
		client.varpSent[BankOsrs.VARP_SWITCH] = on;
	}

	/** A menu as the client stores it, given TOP row first: {text, action, paramC}. */
	static void menu(Object[]... rowsTopFirst) {
		client.menuSize = 1;
		client.menuOption[0] = "Cancel";
		client.menuAction[0] = 1016;
		client.menuParamA[0] = 0;
		client.menuParamB[0] = 0;
		client.menuParamC[0] = 0;
		for (int i = rowsTopFirst.length - 1; i >= 0; i--) {
			client.menuOption[client.menuSize] = (String) rowsTopFirst[i][0];
			client.menuAction[client.menuSize] = (Integer) rowsTopFirst[i][1];
			client.menuParamA[client.menuSize] = 0;
			client.menuParamB[client.menuSize] = 0;
			client.menuParamC[client.menuSize] = (Integer) rowsTopFirst[i][2];
			client.menuSize++;
		}
		for (int row = 0; row < client.menuColour.length; row++) {
			client.menuColour[row] = 0;
		}
		client.menuForceRightClick = false; // as handleInput clears it
		manager.onMenuBuilt(client.menuSize);
	}

	static String top() {
		return client.menuOption[client.menuSize - 1];
	}

	static PluginManager.Entry entry(String key) {
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals(key)) {
				return e;
			}
		}
		return null;
	}

	static Object plugin(PluginManager.Entry entry) throws Exception {
		java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
		field.setAccessible(true);
		return field.get(entry);
	}

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		source = new java.awt.Canvas();
		client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		Packet out = new Packet(new byte[5000]);
		out.field1284 = new jagex2.io.Isaac(new int[4]);
		client.out = out;
		objTable();
		world();
		client.viewportInterfaceId = ROOT;

		manager = new PluginManager(client, null, null, null);
		client.plugins = manager;
		manager.reload();
		PluginManager.Entry bankEntry = entry("bank");
		boolean startedOn = bankEntry != null && bankEntry.isEnabled();
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
		check(bankEntry != null, "Bank is built in");
		if (bankEntry == null) {
			return;
		}
		check(!startedOn, "and starts switched off, as every addition does");
		check(bankEntry.name.equals("Bank"), "named Bank, as RuneLite's");

		// ---- the value search, through the bank's own search
		// slots: 0 feathers 600k, 1 scimitar, 2 dragon bones x3, 3 a placeholder, 4 5m coins, 5 a filler, 6 feathers 400k
		check(search(">1m").isEmpty(), "switched off, >1m is a name search and finds nothing");
		check(search("feather").equals("0, 6"), "and a name finds by name (" + shown() + ")");
		manager.setEnabled(bankEntry, true);
		BankPlugin bank = (BankPlugin) plugin(bankEntry);
		check(search("feather").equals("0, 6"), "on: a name still finds by name (" + shown() + ")");
		check(search(">1m").equals("0, 4, 6"),
			"on: >1m finds the feathers - 1,000,000 of them at 2gp across two stacks - and 5m coins (" + shown() + ")");
		check(search("ge>1m").equals("0, 4, 6"), "ge>1m is the same: ge is the store value (" + shown() + ")");
		check(search("ha>1m").equals("4"), "ha>1m: high alchemy pays 1gp a feather, so only the coins (" + shown() + ")");
		check(search("i>20k").equals("1"), "i>20k: one of it - the scimitar (" + shown() + ")");
		check(search("25k-25k").equals("1") && search("=25k").equals("1"), "a range and = on its exact worth find the scimitar");
		check(search("qty=3").equals("2"), "qty=3: the dragon bones (" + shown() + ")");
		check(search("<100").equals("2, 3"), "<100: the bones, and the placeholder, worth nothing - but no bank filler (" + shown() + ")");
		check(search("qty>=1m").equals("0, 4, 6") && search("qty=1m").equals("0, 6"),
			"qty>=1m: the feathers' stacks add up - 600k and 400k are one item of 1m, as RuneLite counts - and the coins (" + shown() + ")");
		check(search("rune").equals("1, 3"), "rune is a name search (" + shown() + ")");

		// Typed into the box, one key at a time, as a player does.
		client.bankSearchText = "";
		client.applyBankSearch();
		client.chatbackInputOpen = 4;
		client.chatbackInput = "";
		tap(KeyEvent.VK_PERIOD, '>');
		tap(KeyEvent.VK_1, '1');
		tap(KeyEvent.VK_M, 'M');
		client.handleInputKey();
		check(client.bankSearchText.equals(">1M") && shown().equals("0, 4, 6"),
			"typed into the search box, \">1M\" shows the same three (" + client.bankSearchText + ": " + shown() + ")");
		// Another plugin running, so the client still asks the plugins and it is Bank's being off that counts.
		PluginManager.Entry other = entry("menu-swapper");
		manager.setEnabled(other, true);
		manager.setEnabled(bankEntry, false);
		tap(KeyEvent.VK_BACK_SPACE, '\b');
		client.handleInputKey();
		check(shown().isEmpty(), "switched off mid-search, the next key is a name search again (" + shown() + ")");
		client.bankSearchText = ">1m";
		client.applyBankSearch();
		check(shown().isEmpty(), "...and so is >1m, whatever else is running (" + shown() + ")");
		manager.setEnabled(other, false);
		manager.setEnabled(bankEntry, true);
		bank = (BankPlugin) plugin(bankEntry);
		client.chatbackInputOpen = 0;
		client.bankSearchText = "";
		client.applyBankSearch();
		drain();

		// ---- the shortcut
		check(PluginApi.LEVEL >= 23 && bankEntry.isEnabled(), "Ctrl+F: API level 23 (isCtrlHeld, openBankSearch)");
		ctrl(KeyEvent.VK_F, (char) 6);
		check(client.chatbackInputOpen == 4, "bank open, nothing being typed: Ctrl+F opens the search box (" + client.chatbackInputOpen + ")");
		check(drain().isEmpty() && client.chatbackInput.isEmpty(), "...and types nothing into it");
		client.chatbackInput = "rune";
		client.bankSearchText = "rune";
		client.applyBankSearch();
		ctrl(KeyEvent.VK_F, (char) 6);
		check(client.chatbackInputOpen == 4 && client.bankSearchText.equals("rune"),
			"Ctrl+F with the search already open leaves it open and the search as it was, rather than closing it");
		client.chatbackInputOpen = 0;
		client.bankSearchText = "";
		client.applyBankSearch();

		// Not over another text box.
		client.chatbackInputOpen = 1; // "Enter amount"
		client.chatbackInput = "25";
		ctrl(KeyEvent.VK_F, (char) 6);
		check(client.chatbackInputOpen == 1 && client.chatbackInput.equals("25"),
			"an amount being typed: Ctrl+F leaves the amount box and what is in it alone");
		client.chatbackInputOpen = 2; // a name
		ctrl(KeyEvent.VK_F, (char) 6);
		check(client.chatbackInputOpen == 2, "a name being typed: the same");
		client.chatbackInputOpen = 0;
		client.showSocialInput = true;
		client.socialInput = "Zezima";
		ctrl(KeyEvent.VK_F, (char) 6);
		check(client.showSocialInput && client.chatbackInputOpen == 0 && client.socialInput.equals("Zezima"),
			"a private message being typed: the same");
		client.showSocialInput = false;
		check(!bank.searchPending, "and nothing is left pending to fire later");

		// ctx.openBankSearch itself, which any plugin may call: the same rule, not only Bank's key check.
		client.chatbackInputOpen = 1;
		client.chatbackInput = "25";
		boolean opened = client.openBankSearch();
		check(!opened && client.chatbackInputOpen == 1 && client.chatbackInput.equals("25"),
			"openBankSearch over an amount box: refused, and the amount is kept");
		client.chatbackInputOpen = 4;
		client.chatbackInput = "rune";
		client.bankSearchText = "rune";
		opened = client.openBankSearch();
		check(!opened && client.chatbackInputOpen == 4 && client.bankSearchText.equals("rune"),
			"openBankSearch with the search already open: left open with its text, not toggled shut");
		client.chatbackInputOpen = 0;
		client.chatbackInput = "";
		client.bankSearchText = "";
		client.applyBankSearch();
		opened = client.openBankSearch();
		check(opened && client.chatbackInputOpen == 4, "openBankSearch with nothing being typed: the search box opens");
		client.chatbackInputOpen = 0;
		client.bankSearchText = "";
		client.applyBankSearch();
		drain();

		// Only with the bank open, and only the binding.
		client.viewportInterfaceId = -1;
		ctrl(KeyEvent.VK_F, (char) 6);
		check(client.chatbackInputOpen == 0, "the bank closed: Ctrl+F does nothing");
		client.viewportInterfaceId = 4465; // some other window
		ctrl(KeyEvent.VK_F, (char) 6);
		check(client.chatbackInputOpen == 0, "another window open: nothing");
		client.viewportInterfaceId = ROOT;
		tap(KeyEvent.VK_F, 'f');
		client.handleInputKey();
		manager.onClientTick(tick++);
		check(client.chatbackInputOpen == 0 && client.chatTyped.equals("f"), "F without Ctrl is an f on the chat line");
		client.chatTyped = "";
		press(KeyEvent.VK_SHIFT, KeyEvent.CHAR_UNDEFINED);
		ctrl(KeyEvent.VK_F, (char) 6);
		release(KeyEvent.VK_SHIFT, KeyEvent.CHAR_UNDEFINED);
		check(client.chatbackInputOpen == 0, "Ctrl+Shift+F is not Ctrl+F");
		ctrl(KeyEvent.VK_G, (char) 7);
		check(client.chatbackInputOpen == 0, "Ctrl+G is not Ctrl+F");

		// A plain letter bound.
		bank.searchKeybind = "F";
		client.chatTyped = "hel";
		tap(KeyEvent.VK_F, 'f');
		client.handleInputKey();
		manager.onClientTick(tick++);
		check(client.chatbackInputOpen == 0 && client.chatTyped.equals("helf"),
			"bound to F: half a chat line typed, F is the next letter of it (" + client.chatTyped + ")");
		client.chatTyped = "";
		tap(KeyEvent.VK_F, 'f');
		client.handleInputKey();
		manager.onClientTick(tick++);
		check(client.chatbackInputOpen == 4 && client.chatTyped.isEmpty() && client.chatbackInput.isEmpty(),
			"bound to F: nothing typed, F opens the search and types nothing");
		client.chatbackInputOpen = 2; // a name
		client.chatbackInput = "Zez";
		tap(KeyEvent.VK_F, 'f');
		client.handleInputKey();
		manager.onClientTick(tick++);
		check(client.chatbackInputOpen == 2 && client.chatbackInput.equals("Zezf"),
			"bound to F: a name being typed takes the f (" + client.chatbackInput + ")");
		client.chatbackInputOpen = 0;
		client.viewportInterfaceId = -1;
		tap(KeyEvent.VK_F, 'f');
		client.handleInputKey();
		manager.onClientTick(tick++);
		check(client.chatbackInputOpen == 0 && client.chatTyped.equals("f"), "bound to F: the bank closed, F is an f on the chat line");
		client.chatTyped = "";
		client.viewportInterfaceId = ROOT;
		bank.searchKeybind = "";
		ctrl(KeyEvent.VK_F, (char) 6);
		check(client.chatbackInputOpen == 0, "no binding: nothing");
		bank.searchKeybind = "Ctrl+F";
		manager.setEnabled(bankEntry, false);
		ctrl(KeyEvent.VK_F, (char) 6);
		check(client.chatbackInputOpen == 0, "switched off: Ctrl+F does nothing");
		manager.setEnabled(bankEntry, true);
		bank = (BankPlugin) plugin(bankEntry);
		drain();

		// ---- disable left-click
		setSwitch(true);
		Object[] depInv = { "Deposit inventory", 352, BankPlugin.DEPOSIT_INVENTORY };
		Object[] depWorn = { "Deposit worn items", 352, BankPlugin.DEPOSIT_WORN };
		Object[] lock = { "Always set placeholders", 890, BankPlugin.PLACEHOLDERS };
		Object[] release = { "Release all placeholders", 352, BankPlugin.RELEASE_PLACEHOLDERS };
		menu(depInv);
		check(!client.menuForceRightClick, "all three off by default: Deposit inventory is a left click");
		bank.rightClickBankInventory = true;
		menu(depInv);
		check(client.menuForceRightClick, "Disable left-click bank inventory: Deposit inventory opens its menu");
		menu(depWorn);
		check(!client.menuForceRightClick, "...and Deposit worn items, its own setting, is still a left click");
		bank.rightClickBankEquip = true;
		menu(depWorn);
		check(client.menuForceRightClick, "Disable left-click bank equipment: Deposit worn items opens its menu");
		menu(lock, release);
		check(!client.menuForceRightClick, "the padlock is still a left click with its setting off");
		bank.rightClickPlaceholders = true;
		menu(lock, release);
		check(client.menuForceRightClick, "Disable left-click placeholders button: the padlock opens its menu");
		menu(release);
		check(client.menuForceRightClick, "...whichever of its two rows is on top");
		// The client's own rebuild, with the cursor off the bank: the guard is about the menu it was asked on.
		client.mouseX = 760;
		client.mouseY = 490;
		boolean rebuilt = true;
		try {
			client.handleInput();
		} catch (Throwable t) {
			rebuilt = false;
			System.out.println("       handleInput threw " + t);
		}
		check(rebuilt && !client.menuForceRightClick, "the next menu the client builds is not guarded: it goes with the menu");
		menu(new Object[] { "Withdraw 1 @lre@Feather", Client.BANK_FULLOP_ACTION, GRID }, new Object[] { "Examine @lre@Feather", 1094, GRID });
		check(!client.menuForceRightClick, "a bank item is still a left click with all three on");
		menu(new Object[] { "Search", 352, 19696 });
		check(!client.menuForceRightClick, "and so is the Search button");
		setSwitch(false);
		menu(depInv);
		check(!client.menuForceRightClick, "the switch (varp 2567) off: the Old School bank's buttons are not guarded");
		setSwitch(true);
		client.viewportInterfaceId = -1;
		menu(depInv);
		check(!client.menuForceRightClick, "the bank not open: nothing guarded");
		client.viewportInterfaceId = ROOT;

		// Through the client's own click.
		client.fontBold12 = new jagex2.graphics.PixFont() {
		};
		client.mouseClickButton = 1;
		client.mouseClickX = 200;
		client.mouseClickY = 200;
		client.menuVisible = false;
		menu(depInv);
		int before = out.pos;
		client.handleMouseInput();
		check(client.menuVisible && out.pos == before,
			"a left click on a guarded Deposit inventory opens the menu and sends nothing (" + (out.pos - before) + " bytes)");
		client.menuVisible = false;
		bank.rightClickBankInventory = false;
		menu(depInv);
		before = out.pos;
		client.handleMouseInput();
		check(!client.menuVisible && out.pos > before, "unguarded, the same click presses the button (" + (out.pos - before) + " bytes)");
		client.menuVisible = false;
		client.mouseClickButton = 0;
		bank.rightClickBankInventory = true;
		manager.setEnabled(bankEntry, false);
		menu(depInv);
		check(!client.menuForceRightClick, "the plugin switched off: nothing guarded");

		// ---- Shift at the bank (Left-click swaps)
		PluginManager.Entry swapEntry = entry("menu-swapper");
		check(swapEntry != null, "Left-click swaps is built in");
		if (swapEntry == null) {
			return;
		}
		manager.setEnabled(swapEntry, true);
		MenuSwapperPlugin swapper = (MenuSwapperPlugin) plugin(swapEntry);
		check(swapper.bankWithdrawShiftClick.equals("Off") && swapper.bankDepositShiftClick.equals("Off"),
			"both shift-clicks are Off until chosen, as RuneLite's");
		check(String.join(",", choices("bankWithdrawShiftClick")).equals(
			"Off,Withdraw-1,Withdraw-5,Withdraw-10,Withdraw-X,Withdraw-All,Withdraw-All-but-1,Placeholder"),
			"withdraw offers RuneLite's: Off, 1, 5, 10, X, All, All-but-1 and Placeholder");
		check(String.join(",", choices("bankDepositShiftClick")).equals("Off,Deposit-1,Deposit-5,Deposit-10,Deposit-X,Deposit-All"),
			"deposit offers Off, 1, 5, 10, X and All - the amounts this bank's deposit menu has");
		check(MenuSwapperPlugin.bankRow("Withdraw-All-but-1").equals("Withdraw All-but-1")
			&& MenuSwapperPlugin.bankRow("Deposit-X").equals("Deposit X") && MenuSwapperPlugin.bankRow("Placeholder").equals("Placeholder")
			&& MenuSwapperPlugin.bankRow("Off") == null,
			"a setting names the content's row: Withdraw-All-but-1 is \"Withdraw All-but-1\"");

		// The full Withdraw menu with the quantity buttons on 10 (OsrsBankTest's FULL_OPS).
		String[] full = { "Withdraw 10", "Withdraw 1", "Withdraw 5", "Withdraw 250", "Withdraw X", "Withdraw All",
			"Withdraw All-but-1", "Placeholder" };
		String[] deposit = { "Deposit 1", "Deposit 5", "Deposit 10", "Deposit X", "Deposit All" };
		String[] want = { "Withdraw-1", "Withdraw-5", "Withdraw-10", "Withdraw-X", "Withdraw-All", "Withdraw-All-but-1", "Placeholder" };
		String[] got = { "Withdraw 1", "Withdraw 5", "Withdraw 10", "Withdraw X", "Withdraw All", "Withdraw All-but-1", "Placeholder" };
		press(KeyEvent.VK_SHIFT, KeyEvent.CHAR_UNDEFINED);
		String wrong = "";
		for (int i = 0; i < want.length; i++) {
			swapper.bankWithdrawShiftClick = want[i];
			itemMenu(GRID, full);
			if (!top().equals(got[i] + " @lre@Feather")) {
				wrong += " " + want[i] + "->" + top();
			}
		}
		check(wrong.isEmpty(), "Shift held on a bank item: each setting is the left click, All-but-1 not taken for All" + wrong);
		swapper.bankWithdrawShiftClick = "Withdraw-All";
		itemMenu(GRID, full);
		int moved = client.menuSize - 1;
		check(client.menuAction[moved] == Client.BANK_FULLOP_ACTION + 5 && client.menuParamC[moved] == GRID,
			"the row keeps its own action when it moves, so the click withdraws All (action " + client.menuAction[moved] + ")");
		swapper.bankDepositShiftClick = "Deposit-All";
		itemMenu(SIDE, deposit);
		check(top().equals("Deposit All @lre@Feather"), "Shift held on an inventory item at the bank: Deposit-All is the left click");
		itemMenu(GRID, full);
		check(top().equals("Withdraw All @lre@Feather"), "...and the two settings are kept apart");
		swapper.bankDepositShiftClick = "Deposit-X";
		itemMenu(SIDE, deposit);
		check(top().equals("Deposit X @lre@Feather"), "Deposit-X: the X row, which asks for an amount");
		swapper.bankDepositShiftClick = "Off";
		itemMenu(SIDE, deposit);
		check(top().equals("Deposit 1 @lre@Feather"), "Off: the usual left click");
		swapper.bankWithdrawShiftClick = "Placeholder";
		itemMenu(GRID, "Withdraw 10", "Withdraw 1", "Withdraw All");
		check(top().equals("Withdraw 10 @lre@Feather"), "Placeholder with the padlock on, so no such row: the usual left click");
		swapper.bankWithdrawShiftClick = "Withdraw-All";
		swapper.colourSwapped = true;
		itemMenu(GRID, full);
		check(client.menuColour[client.menuSize - 1] == 0x00FFFF, "coloured as any swap is, with that setting on");
		swapper.colourSwapped = false;
		release(KeyEvent.VK_SHIFT, KeyEvent.CHAR_UNDEFINED);
		itemMenu(GRID, full);
		check(top().equals("Withdraw 10 @lre@Feather"), "Shift let go: the quantity buttons' left click again");
		press(KeyEvent.VK_SHIFT, KeyEvent.CHAR_UNDEFINED);
		setSwitch(false);
		itemMenu(GRID, full);
		check(top().equals("Withdraw 10 @lre@Feather"), "the switch (varp 2567) off: no shift-click swap");
		setSwitch(true);
		client.viewportInterfaceId = -1;
		itemMenu(GRID, full);
		check(top().equals("Withdraw 10 @lre@Feather"), "the bank not open: none");
		client.viewportInterfaceId = ROOT;
		swapper.bankDepositShiftClick = "Deposit-All";
		itemMenu(9999, full);
		check(top().equals("Withdraw 10 @lre@Feather"), "an item anywhere else: none");
		itemMenu(9999, deposit);
		check(top().equals("Deposit 1 @lre@Feather"), "...a Deposit row elsewhere included, with Deposit-All chosen");
		swapper.bankDepositShiftClick = "Off";
		release(KeyEvent.VK_SHIFT, KeyEvent.CHAR_UNDEFINED);
		Client.localPlayer = null;
	}

	/** An item's menu, top row first, then Examine and Cancel, on component com. */
	static void itemMenu(int com, String... ops) {
		Object[][] rows = new Object[ops.length + 1][];
		for (int i = 0; i < ops.length; i++) {
			rows[i] = new Object[] { ops[i] + " @lre@Feather", Client.BANK_FULLOP_ACTION + i, com };
		}
		rows[ops.length] = new Object[] { "Examine @lre@Feather", 1094, com };
		menu(rows);
	}

	static String[] choices(String field) throws Exception {
		return MenuSwapperPlugin.class.getField(field).getAnnotation(ConfigItem.class).choices();
	}

	// ------------------------------------------------------------------ 4

	static void content() throws Exception {
		File content = new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
		File pack = new File(content, "pack/interface.pack");
		if (!pack.isFile()) {
			skip("no content checkout beside this one (" + content + ")");
			return;
		}
		String ids = new String(Files.readAllBytes(pack.toPath()), StandardCharsets.UTF_8);
		check(has(ids, BankPlugin.DEPOSIT_INVENTORY + "=bank_main:bankdepinv"), "bank_main:bankdepinv is " + BankPlugin.DEPOSIT_INVENTORY);
		check(has(ids, BankPlugin.DEPOSIT_WORN + "=bank_main:bankdepworn"), "bank_main:bankdepworn is " + BankPlugin.DEPOSIT_WORN);
		check(has(ids, BankPlugin.PLACEHOLDERS + "=bank_main:banklock"), "bank_main:banklock is " + BankPlugin.PLACEHOLDERS);
		check(has(ids, BankPlugin.RELEASE_PLACEHOLDERS + "=bank_main:banklockrelease"),
			"bank_main:banklockrelease is " + BankPlugin.RELEASE_PLACEHOLDERS);
		check(has(ids, ROOT + "=bank_main") && has(ids, GRID + "=bank_main:bank") && has(ids, SIDE + "=bank_side:inv"),
			"bank_main is " + ROOT + ", its grid " + GRID + " and the inventory beside it " + SIDE);

		File iface = new File(content, "scripts/interface_bank/interfaces/bank_main.if");
		String main = new String(Files.readAllBytes(iface.toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n");
		check(section(main, "bankdepinv").contains("option=Deposit inventory") && section(main, "bankdepinv").contains("buttontype=normal"),
			"Deposit inventory is a button, so its row carries its id");
		check(section(main, "bankdepworn").contains("option=Deposit worn items") && section(main, "bankdepworn").contains("buttontype=normal"),
			"Deposit worn items too");
		check(section(main, "banklock").contains("option=Always set placeholders") && section(main, "banklock").contains("buttontype=toggle"),
			"the padlock is a toggle: Always set placeholders");
		check(section(main, "banklockrelease").contains("option=Release all placeholders"), "with Release all placeholders under it");
		check(section(main, "banksearch").contains("clientcode=221"), "the Search button is the client's own (clientcode 221)");

		File bar = new File(content, "scripts/interface_bank/scripts/bank_bar.rs2");
		String rs2 = new String(Files.readAllBytes(bar.toPath()), StandardCharsets.UTF_8);
		List<String> missing = new ArrayList<String>();
		String[] words = { "return(\"<$verb> 1\")", "return(\"<$verb> 5\")", "return(\"<$verb> 10\")", "return(\"<$verb> X\")",
			"return(\"<$verb> All\")", "return(\"<$verb> All-but-1\")", "return(\"Placeholder\")",
			"def_string $verb = \"Deposit\";", "$verb = \"Withdraw\";" };
		for (String w : words) {
			if (!rs2.contains(w)) {
				missing.add(w);
			}
		}
		check(missing.isEmpty(), "the full menus say what the shift-click settings look for: Withdraw/Deposit 1, 5, 10, X, All,"
			+ " All-but-1, Placeholder (bank_bar.rs2)" + (missing.isEmpty() ? "" : " - missing " + missing));
		check(rs2.contains("if ($withdraw = false & ($kind = ^bank_opk_allbut1 | $kind = ^bank_opk_placeholder)) {"),
			"and depositing has no All-but-1 or Placeholder, which is why the deposit setting has neither");
	}

	static boolean has(String text, String line) {
		return ("\n" + text.replace("\r\n", "\n") + "\n").contains("\n" + line + "\n");
	}

	static String section(String text, String name) {
		int at = text.indexOf("\n[" + name + "]\n");
		if (at < 0) {
			return "";
		}
		int end = text.indexOf("\n[", at + 2);
		return end < 0 ? text.substring(at) : text.substring(at, end);
	}
}
