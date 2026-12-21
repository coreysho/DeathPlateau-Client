/*
 * Headless test for Bank tags: the plugin (BankTagsPlugin, BankTagsData), the client's tag tab column
 * (jagex2.client.BankTags) and the bank grid's views (Component's filter and layout maps).
 *
 * WHAT THIS GUARDS. A tag tab is a VIEW of the bank and never a move: every cell of one still stands
 * for a real slot, and Withdraw on it must send THAT slot, or the player withdraws something else. A
 * layout's drags, a drop on a tag tab and a tab dragged onto a tab must send nothing at all. RuneLite's
 * export format must stay RuneLite's, so tabs move between the two clients. And a merged client is a
 * release to every player against a server that may not have the Old School bank: with its switch
 * off, or with the plugin off, the bank must be exactly what it was.
 *
 *   1. the model: tags, tabs, layouts, the export and the file
 *   2. the grid's maps: a filter in the All view's order, a layout with gaps and faded items, the search
 *   3. in a client: the column, Edit-tags, tag:, a tab's view and its withdraws, drops, drags, layouts,
 *      closing, remembering, the settings, and the bank unchanged with the switch or the plugin off
 *
 *   python3 tools/clienttests/run_banktagstest.py
 */
package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import jagex2.client.BankTags;
import jagex2.client.BankTagsClientProbe;
import jagex2.client.Client;
import jagex2.client.plugin.BankView;
import jagex2.client.plugin.ItemSlot;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.event.BankTagEvent;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.PixFont;
import jagex2.io.Isaac;
import jagex2.io.Packet;

public class BankTagsTest {

	static void check(boolean ok, String what) {
		ItemSlotTesting.check(ok, what);
	}

	public static void main(String[] args) throws Exception {
		System.out.println("1. the model");
		model();
		System.out.println();
		System.out.println("2. the grid's maps");
		maps();
		System.out.println();
		System.out.println("3. in a client");
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			ItemSlotTesting.skip("no display, so a Client cannot be constructed");
		} else {
			inAClient();
		}
		ItemSlotTesting.finish();
	}

	// ------------------------------------------------------------------ 1

	static List<String> list(String... s) {
		return new ArrayList<String>(Arrays.asList(s));
	}

	static void model() {
		check(BankTagsData.standardize("  <col=ff0000>Food</col> ").equals("food"), "a tag is standardised: tags out, trimmed, lower case");
		check(BankTagsData.standardize("a:b/c<d>e,f").equals("abcef") || BankTagsData.standardize("a:b/c<d>e,f").equals("abcf"),
			"...and RuneLite's filtered characters (and the comma) can never be in one ("
				+ BankTagsData.standardize("a:b/c<d>e,f") + ")");
		check(BankTagsData.standardize("tag:food").equals("tagfood"), "...so no tag can read as the search's own tag:");
		check(BankTagsData.splitTags("Food, food ,, Melee").equals(list("food", "melee")),
			"Edit-tags' comma list: split, trimmed, lower case, no empties or repeats");
		check(BankTagsData.joinTags(list("food", "melee")).equals("food, melee"), "...and written back as RuneLite shows it");

		BankTagsData d = new BankTagsData();
		check(d.addTag(1001, "Food") && !d.addTag(1001, "food"), "a tag goes on once");
		d.addTag(1001, "melee");
		check(d.tagsOf(1001).equals(list("food", "melee")), "several tags to an item, in the order put on");
		check(d.findTag(1001, "fo") && d.findTag(1001, "mel") && !d.findTag(1001, "ood"), "a search finds a tag by its start, RuneLite's findTag");
		check(d.removeTag(1001, "food") && d.tagsOf(1001).equals(list("melee")) && !d.removeTag(1001, "food"), "a tag comes off");
		d.removeTag(1001, "melee");
		check(!d.tags.containsKey(1001), "an item with no tags left is forgotten");

		// tabs
		d = new BankTagsData();
		d.addTab("a", 1);
		d.addTab("b", 2);
		d.addTab("c", 3);
		check(!d.addTab("b", 9) && d.tabs.get("b") == 2, "a tab name is used once");
		d.moveTab("a", "c", false);
		check(d.tabNames().equals(list("c", "b", "a")), "a tab dropped on another swaps with it (" + d.tabNames() + ")");
		d.moveTab("a", "c", true);
		check(d.tabNames().equals(list("a", "c", "b")), "...and with the bank's insert mode moves there, the rest along (" + d.tabNames() + ")");
		d.addTag(1001, "a");
		d.addTag(1002, "a");
		d.addTag(1002, "b");
		d.active = "a";
		d.rename("a", "x");
		check(d.tabNames().equals(list("x", "c", "b")) && d.hasTag(1001, "x") && !d.hasTag(1001, "a") && "x".equals(d.active),
			"a rename moves the tab, its tag on every item and the open tab with it");
		d.rename("x", "b");
		check(d.tabNames().equals(list("c", "b")) && d.tagsOf(1002).equals(list("b")) && d.hasTag(1001, "b"),
			"a rename into a tag that exists merges the two, no item tagged twice (" + d.tabNames() + " " + d.tagsOf(1002) + ")");
		d.removeTab("b");
		check(!d.hasTab("b") && d.hasTag(1001, "b"), "Delete tag tab takes the tab and leaves the tags");
		d.addTab("b", 2);
		d.removeTab("b");
		d.removeTagFromAll("b");
		check(!d.hasTag(1001, "b") && !d.hasTag(1002, "b"), "...Delete tab and tags takes both");

		// layouts
		d = new BankTagsData();
		d.addTab("f", 1001);
		for (int id : new int[] { 1001, 1002, 1003 }) {
			d.addTag(id, "f");
		}
		int[] bank = { 1005, 1003, 1001, -1, 1004 };
		d.enableLayout("f", bank);
		check(Arrays.equals(d.layouts.get("f"), new int[] { 1003, 1001 }), "Enable layout: the tagged items the bank holds, in its order");
		d.moveInLayout("f", 0, 4, false);
		check(Arrays.equals(d.layouts.get("f"), new int[] { -1, 1001, -1, -1, 1003 }), "a drag into a gap leaves a gap behind ("
			+ Arrays.toString(d.layouts.get("f")) + ")");
		d.moveInLayout("f", 4, 1, false);
		check(Arrays.equals(d.layouts.get("f"), new int[] { -1, 1003, -1, -1, 1001 }), "a drag onto an item swaps the two");
		d.moveInLayout("f", 4, 1, true);
		check(Arrays.equals(d.layouts.get("f"), new int[] { -1, 1001, 1003 }),
			"with insert the item goes there and the rest move along to the next gap; trailing gaps go ("
				+ Arrays.toString(d.layouts.get("f")) + ")");
		check(!d.syncLayout("f", bank), "nothing to catch up when every tagged item the bank holds has a cell");
		check(d.syncLayout("f", new int[] { 1002, 1001 }) && Arrays.equals(d.layouts.get("f"), new int[] { 1002, 1001, 1003 }),
			"a tagged item new to the bank takes the first gap");
		d.duplicate("f", 0);
		check(Arrays.equals(d.layouts.get("f"), new int[] { 1002, 1001, 1003, 1002 }) && d.countIn("f", 1002) == 2,
			"Duplicate-item puts the item in a second cell");
		d.clearCell("f", 3);
		check(Arrays.equals(d.layouts.get("f"), new int[] { 1002, 1001, 1003 }), "Remove-layout empties the cell");
		d.removeTag(1003, "f");
		check(Arrays.equals(d.layouts.get("f"), new int[] { 1002, 1001 }), "an item untagged leaves the layout");

		// export, RuneLite's format
		d = new BankTagsData();
		d.addTab("food", 379);
		d.addTag(379, "food");
		d.addTag(385, "food");
		d.addTag(7946, "food");
		check(d.export("food").equals("banktags,1,food,379,379,385,7946"), "the export is RuneLite's: banktags,1,name,icon,items (" + d.export("food") + ")");
		d.layouts.put("food", new int[] { 385, -1, 379 });
		check(d.export("food").equals("banktags,1,food,379,7946,layout,0,385,2,379"),
			"...with a layout: the items not in it, then layout and its cells as pairs (" + d.export("food") + ")");
		BankTagsData e = new BankTagsData();
		check("food".equals(e.importTab(d.export("food"))) && e.tabs.get("food") == 379 && Arrays.equals(e.layouts.get("food"), new int[] { 385, -1, 379 })
			&& e.itemsWith("food").equals(Arrays.asList(379, 385, 7946)), "an export imports back to the same tab, items and layout");
		check("melee".equals(e.importTab("Melee,4151,4151,1215")) && e.hasTag(1215, "melee") && e.tabs.get("melee") == 4151,
			"RuneLite's older export, without the header, imports too");
		check(e.importTab("banktags,2,x,1") == null && e.importTab("hello") == null && e.importTab("banktags,1,x,y") == null
			&& e.importTab(null) == null, "anything else is not an export, and changes nothing");

		// the file
		e.active = "food";
		e.position = 3;
		String saved = e.save();
		BankTagsData back = BankTagsData.load(saved);
		check(back.save().equals(saved), "the file reads back to the same tags, tabs, layouts, open tab and scroll");
		check(back.tabNames().equals(e.tabNames()) && "food".equals(back.active) && back.position == 3, "...in the same order");
		check(BankTagsData.load("item=abc,food\ntab=1\nactive=nothere\nlayout=x,1,q\n").tags.isEmpty()
			&& BankTagsData.load("active=nothere\n").active == null, "a hand-edited line is dropped, and an open tab with no tab is none");
	}

	// ------------------------------------------------------------------ 2

	static Component plainGrid(int slots) {
		Component g = new Component();
		g.id = 50;
		g.type = 2;
		g.width = 8;
		g.height = 20;
		g.invSlotObjId = new int[slots];
		g.invSlotObjCount = new int[slots];
		return g;
	}

	static void maps() {
		ItemSlotTesting.objTable(new int[] { 1001, 1002, 1003, 1004, 1005, 1006, 1007, 1008 });
		// tabs 1 and 2 hold 2 and 1; the main tab 3. All-view order: main block, then tab 1, tab 2
		Component g = plainGrid(40);
		int[] objs = { 1001, 1002, 1003, 1004, 1005, 1006 };
		for (int i = 0; i < objs.length; i++) {
			g.invSlotObjId[i] = objs[i] + 1;
			g.invSlotObjCount[i] = 1;
		}
		g.invTabCounts = new int[] { 2, 1, 0, 0, 0, 0, 0, 0, 0 };
		g.invWindowCount = 40; // the All view's window: the whole bank
		g.rebuildCellMap();
		int[] plain = g.invCellSlot.clone();
		g.invViewFilter = obj -> obj == 1001 || obj == 1003 || obj == 1005;
		g.invViewRules = true;
		g.rebuildCellMap();
		check(g.invCellSlot[0] == 4 && g.invCellSlot[8] == 0 && g.invCellSlot[16] == 2,
			"a filter shows its items in the All view's order, a row per real tab ("
				+ Arrays.toString(Arrays.copyOf(g.invCellSlot, 17)) + ")");
		check(g.invCellBreak[8] && g.invCellBreak[16] && !g.invCellBreak[0], "...with a rule over each tab's row");
		check(g.invCellDrop[3] == 4, "...and the blank padding aims a drop at the row's last item");
		g.invViewRules = false;
		g.rebuildCellMap();
		check(g.invCellSlot[0] == 4 && g.invCellSlot[1] == 0 && g.invCellSlot[2] == 2 && g.invCellSlot[3] == -1,
			"Remove tab separators: the items run on");
		g.invViewFilter = null;
		g.invViewLayout = new int[] { 1003, -1, 1008, 1003, 1001, -1, 1009 };
		g.rebuildCellMap();
		check(g.invCellSlot[0] == 2 && g.invCellSlot[1] == -1 && g.invCellSlot[2] == -1 && g.invCellSlot[3] == 2 && g.invCellSlot[4] == 0,
			"a layout: each cell the slot holding its item, a gap nothing, one item in two cells the same slot");
		check(g.invCellGhost[2] == 1008 && g.invCellGhost[0] == -1 && g.invCellGhost[1] == -1,
			"...and an item the bank does not hold is a faded cell, not a slot");
		check(g.lastShownCell() == 6, "the scroll is fitted to the last cell that shows anything, a faded one too");
		g.invViewLayout = null;
		g.rebuildCellMap();
		check(Arrays.equals(g.invCellSlot, plain) && g.invCellGhost == null, "with no view the map is the one it always was");

		// the search
		g.invSearch = "tag:x";
		g.invSearchMatcher = (obj, s) -> obj == 1004 ? Component.SEARCH_SHOW : s.startsWith("tag:") ? Component.SEARCH_HIDE : -1;
		g.rebuildCellMap();
		check(g.invCellSlot[0] == 3 && g.invCellSlot[1] == -1, "a plugin's say decides a search: tag:x shows only what it shows");
		g.invSearch = "obj 100";
		g.rebuildCellMap();
		int shown = 0;
		for (int c : g.invCellSlot) {
			shown += c >= 0 ? 1 : 0;
		}
		check(shown == 6, "...and leaves a plain search to the names (" + shown + ")");
		g.invSearchMatcher = (obj, s) -> obj == 1002 ? Component.SEARCH_HIDE : -1;
		g.rebuildCellMap();
		shown = 0;
		boolean hid = true;
		for (int c : g.invCellSlot) {
			shown += c >= 0 ? 1 : 0;
			hid &= c != 1; // slot 1 holds obj 1002
		}
		check(shown == 5 && hid, "...but its HIDE hides an item even when the name matches (" + shown + ")");
		g.invSearchMatcher = (obj, s) -> obj == 1004 ? Component.SEARCH_SHOW : s.startsWith("tag:") ? Component.SEARCH_HIDE : -1;
		g.invSearch = "zzz";
		g.rebuildCellMap();
		check(g.invCellSlot[0] == 3 && g.invCellSlot[1] == -1, "...where its SHOW finds an item the name does not");
		// with level 23's widening as well (the Bank plugin's value search): it is asked only about
		// what a say left, so tag:x stays exactly tag:x, and a plain search shows the union
		g.invSearchMatch = (search, obj, total) -> obj == 1002;
		g.invSearch = "tag:x";
		g.rebuildCellMap();
		check(g.invCellSlot[0] == 3 && g.invCellSlot[1] == -1, "level 23's widening cannot add to tag:x - a HIDE is final");
		g.invSearch = "zzz";
		g.rebuildCellMap();
		check(g.invCellSlot[0] == 1 && g.invCellSlot[1] == 3 && g.invCellSlot[2] == -1,
			"...and a plain search shows what either finds (" + g.invCellSlot[0] + ", " + g.invCellSlot[1] + ")");
		g.invSearchMatch = null;
		g.invSearchMatcher = null;
		g.rebuildCellMap();
		check(g.invCellSlot[0] == -1, "with nobody asked, a search is by name alone");
	}

	// ------------------------------------------------------------------ 3

	static Client client;
	static PluginManager manager;
	static BankTagsPlugin plugin;
	static Isaac twin;

	// The bank to the content's shape: the 512 x 334 root, the items' scroll layer at 58,78 (420 x 212)
	// with the grid 7 in, ten tab buttons at y 37, and the incinerator's layer at 19,246.
	static final int ROOT = 5292;
	static final int LAYER = 5385;
	static final int GRID = ItemSlot.BANK;
	static final int TAB0 = 33100;
	static final int INCIN_LAYER = 33023;
	static final int INCIN_BG = 33024;
	static final int LAYER_X = 58;
	static final int LAYER_Y = 78;
	static final int GRID_X = LAYER_X + 7;
	static final int MX = 16;
	static final int MY = 4;
	static final int SWITCH = 2567;

	static int cellX(int cell) {
		return GRID_X + (32 + MX) * (cell % 8) + 10;
	}

	static int cellY(int cell) {
		return LAYER_Y + (32 + MY) * (cell / 8) + 10;
	}

	static int tabX(int k) {
		return 62 + 44 * k;
	}

	static void world() {
		Component.types = new Component[40000];
		Component.data = new byte[40000][];
		Component grid = ItemSlotTesting.grid(GRID, 8, 100, MX, MY, 800);
		grid.clientCode = 206;
		grid.draggable = true;
		grid.usable = false;
		grid.interactable = false; // the bank's items have its Withdraw options, not the bag's
		grid.iop = new String[] { "Withdraw 1", "Withdraw 5", "Withdraw 10", "Withdraw All", "Withdraw X" };
		Component layer = ItemSlotTesting.layer(LAYER, 420, 212, new int[] { GRID }, new int[] { 7 }, new int[] { 0 });
		layer.scroll = 4000;
		int[] kids = new int[12];
		int[] xs = new int[12];
		int[] ys = new int[12];
		kids[0] = LAYER;
		xs[0] = LAYER_X;
		ys[0] = LAYER_Y;
		for (int k = 0; k <= 9; k++) {
			Component tab = new Component();
			tab.id = TAB0 + k;
			tab.type = 5;
			tab.width = 40;
			tab.height = 40;
			tab.buttonType = 5;
			tab.clientCode = 207 + k;
			tab.option = k == 0 ? "View all items" : "View tab " + k;
			Component.types[tab.id] = tab;
			kids[1 + k] = tab.id;
			xs[1 + k] = tabX(k);
			ys[1 + k] = 37;
		}
		Component bg = new Component();
		bg.id = INCIN_BG;
		bg.type = 5;
		bg.width = 36;
		bg.height = 36;
		bg.clientCode = 222;
		Component.types[INCIN_BG] = bg;
		Component incin = ItemSlotTesting.layer(INCIN_LAYER, 36, 36, new int[] { INCIN_BG }, new int[] { 0 }, new int[] { 0 });
		incin.hide = true;
		kids[11] = INCIN_LAYER;
		xs[11] = 19;
		ys[11] = 246;
		ItemSlotTesting.layer(ROOT, 512, 334, kids, xs, ys);
		// the cache's layer is the interface a component was packed in: the root, for all of these
		for (int id : new int[] { GRID, LAYER, INCIN_LAYER, INCIN_BG }) {
			Component.types[id].layer = ROOT;
		}
		for (int k = 0; k <= 9; k++) {
			Component.types[TAB0 + k].layer = ROOT;
		}
	}

	static final int[] BANK = { 1001, 1002, 1003, 1004, 1005, 1006, 1007, 1008 };

	static void stock(int[] objs) {
		ItemSlotTesting.fill(GRID, objs, null);
		client.bankGridCom = GRID;
		client.applyBankSearch();
	}

	static void setUp() throws Exception {
		client = new Client();
		ItemSlotTesting.client = client;
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		PixFont[] fonts = ItemSlotTesting.fonts();
		client.fontPlain11 = fonts[0];
		world();
		ItemSlotTesting.objTable(new int[] { 952, 1001, 1002, 1003, 1004, 1005, 1006, 1007, 1008, 1009 });
		manager = new PluginManager(client, fonts[0], fonts[1], fonts[2]);
		ItemSlotTesting.manager = manager;
		client.plugins = manager;
		manager.reload();
		for (PluginManager.Entry entry : manager.getPlugins()) {
			boolean want = entry.key.equals("bank-tags");
			if (entry.isEnabled() != want) {
				manager.setEnabled(entry, want);
			}
		}
		plugin = (BankTagsPlugin) ItemSlotTesting.plugin("bank-tags");
		Packet out = new Packet(new byte[20000]);
		out.field1284 = new Isaac(new int[4]);
		twin = new Isaac(new int[4]);
		client.out = out;
		client.viewportInterfaceId = ROOT;
		client.bankGridCom = GRID;
		ItemSlotTesting.fill(GRID, BANK, null);
		tick();
	}

	static void setSwitch(boolean on) {
		client.varps[SWITCH] = on ? 1 : 0;
		client.varpSent[SWITCH] = on;
	}

	static int cycle = 1;

	static void tick() {
		manager.onClientTick(cycle++);
	}

	static Component grid() {
		return Component.types[GRID];
	}

	static void hover(int x, int y) {
		BankTagsClientProbe.hover(client, ROOT, x, y);
	}

	static String texts() {
		StringBuilder s = new StringBuilder();
		for (int i = client.menuSize - 1; i >= 0; i--) {
			s.append(s.length() == 0 ? "" : " / ").append(client.menuOption[i]);
		}
		return s.toString();
	}

	static int rowIndex(String text) {
		for (int i = client.menuSize - 1; i >= 0; i--) {
			if (client.menuOption[i].equals(text)) {
				return i;
			}
		}
		return -1;
	}

	/** Chooses a row by its words; false when there is none. */
	static boolean choose(String text) {
		int i = rowIndex(text);
		if (i < 0) {
			return false;
		}
		client.useMenuOption(i);
		return true;
	}

	static String top() {
		return client.menuSize == 0 ? "" : client.menuOption[client.menuSize - 1];
	}

	static int mark;

	static void mark() {
		mark = client.out.pos;
	}

	static int sentBytes() {
		return client.out.pos - mark;
	}

	/** The first opcode sent since mark(), through the client's ISAAC's twin; -1 for none. */
	static int sentOp() {
		if (client.out.pos <= mark) {
			return -1;
		}
		return (client.out.data[mark] - twin.nextInt()) & 0xff;
	}

	static int[] shownSlots() {
		List<Integer> out = new ArrayList<Integer>();
		Component g = grid();
		for (int c = 0; c < g.invCellSlot.length; c++) {
			if (g.invCellSlot[c] >= 0) {
				out.add(g.invCellSlot[c]);
			}
		}
		int[] a = new int[out.size()];
		for (int i = 0; i < a.length; i++) {
			a[i] = out.get(i);
		}
		return a;
	}

	static int[] window() {
		client.mouseX = -100;
		client.mouseY = -100;
		// no scrollbar: this test has no sprites for one, and it is not what is being looked at
		Component layer = Component.types[LAYER];
		int scroll = layer.scroll;
		layer.scroll = layer.height;
		try {
			return ItemSlotTesting.window(ROOT);
		} finally {
			layer.scroll = scroll;
		}
	}

	/** The column's 41-pixel strip, every pixel left of the items' layer. */
	static int columnPixels(int[] px) {
		int n = 0;
		for (int y = 30; y < 300; y++) {
			for (int x = 10; x < LAYER_X; x++) {
				n += (px[y * 512 + x] & 0xFFFFFF) != ItemSlotTesting.BACKGROUND ? 1 : 0;
			}
		}
		return n;
	}

	/** A drag of the item in a cell let go at x, y: hover there, then the release, as the loop does. */
	static void dragCell(int cell, int x, int y) {
		Component g = grid();
		client.objDragInterfaceId = GRID;
		client.objDragSlot = g.invCellSlot[cell];
		client.objDragCell = cell;
		hover(x, y);
		client.releaseObjDrag();
	}

	/** Plugin.setBankView, which is protected: what any plugin may call, called from outside it. */
	static void declareView(jagex2.client.plugin.BankView view) throws Exception {
		java.lang.reflect.Method m = jagex2.client.plugin.Plugin.class.getDeclaredMethod("setBankView", jagex2.client.plugin.BankView.class);
		m.setAccessible(true);
		m.invoke(plugin, view);
	}

	static void inAClient() throws Exception {
		setUp();

		// ---- OFF: the switch off, so the bank is the 377 bank and nothing of this is there
		setSwitch(false);
		stock(BANK);
		tick();
		int[] plainMap = grid().invCellSlot == null ? null : grid().invCellSlot.clone();
		check(!client.bankTagsOpen() && !BankTagsClientProbe.columnShown(client), "switch off: no Old School bank, so no tag column");
		hover(cellX(0), cellY(0));
		check(texts().indexOf("Edit-tags") < 0, "...no Edit-tags row (" + texts() + ")");
		int offPixels = columnPixels(window());
		check(offPixels == 0, "...and nothing drawn in the margin (" + offPixels + ")");
		plugin.data.addTag(1003, "food");
		plugin.data.addTab("food", 1003);
		plugin.data.active = "food";
		tick();
		// the plugin declares nothing with the bank closed to it; a plugin that declared a view anyway
		// (the client is the gate, not each plugin) must not get it on the grid either
		declareView(plugin.viewOf("food"));
		check(client.plugins.bankView() != null, "...(a view declared with the switch off, to test the client's gate)");
		client.applyBankSearch();
		check(!grid().showsView() && Arrays.equals(grid().invCellSlot, plainMap) && grid().invSearchMatcher == null,
			"...nor a view, nor a say in the search, even with a tag tab open");
		declareView(null);
		plugin.data = new BankTagsData();

		// ---- ON
		setSwitch(true);
		client.bankOsrsVarpChanged();
		tick();
		check(client.bankTagsOpen() && BankTagsClientProbe.columnShown(client), "switch on, bank open: the tag column is up");
		int[] g = BankTagsClientProbe.geometry(client);
		check(g != null && Arrays.equals(g, new int[] { 17, 37, 78, 99, 4, 263 }),
			"the column fits the fixed bank's margin: new tab at the tab row, up arrow at the items, four tabs, down arrow ("
				+ Arrays.toString(g) + ")");
		Component.types[INCIN_LAYER].hide = false;
		g = BankTagsClientProbe.geometry(client);
		check(g != null && g[4] == 3 && g[5] + BankTags.ARROW_H <= 246, "...and stops above the incinerator when it is shown ("
			+ Arrays.toString(g) + ")");
		Component.types[INCIN_LAYER].hide = true;
		check(Arrays.equals(BankTags.layout(58, 78, 78 + 900, 37, -1), new int[] { 17, 37, 78, 99, 20, 919 }),
			"a taller (resizable) bank fits more tabs: the count is the room, not a constant");
		check(columnPixels(window()) > 0, "something is drawn in the margin now");
		// the settings menu and the worn items view hide the items' layer and draw over the margin
		Component.types[LAYER].hide = true;
		check(!BankTagsClientProbe.columnShown(client) && BankTagsClientProbe.geometry(client) == null,
			"the items hidden under the settings menu or the worn items view: no column over them");
		Component.types[LAYER].hide = false;
		check(BankTagsClientProbe.columnShown(client), "...and it is back with the items");
		client.viewportInterfaceId = 4000;
		check(!client.bankTagsOpen() && !BankTagsClientProbe.columnShown(client), "another window open: not the bank, no column");
		client.viewportInterfaceId = ROOT;

		// ---- Edit-tags
		hover(cellX(2), cellY(2));
		check(top().equals("Withdraw 1 @lre@Obj 1003") && rowIndex("Edit-tags @lre@Obj 1003") >= 0,
			"Edit-tags on a bank item, below its own options: the left click is still Withdraw (" + texts() + ")");
		mark();
		check(choose("Edit-tags @lre@Obj 1003") && client.showSocialInput && client.socialMessage.equals("Obj 1003 tags:"),
			"...it asks for the tags, RuneLite's prompt (" + client.socialMessage + ")");
		check(sentBytes() == 0, "...and sends nothing");
		manager.onTextInput("Food, Melee");
		check(plugin.data.tagsOf(1003).equals(list("food", "melee")), "the typed list becomes the item's tags");
		hover(cellX(2), cellY(2));
		check(rowIndex("Edit-tags (2) @lre@Obj 1003") >= 0, "...and the row says how many it has (" + texts() + ")");

		// ---- tag:
		client.chatbackInputOpen = 4;
		client.bankSearchText = "tag:food";
		client.applyBankSearch();
		check(Arrays.equals(shownSlots(), new int[] { 2 }), "tag:food shows only what is tagged food (" + Arrays.toString(shownSlots()) + ")");
		client.bankSearchText = "tag:me";
		client.applyBankSearch();
		check(Arrays.equals(shownSlots(), new int[] { 2 }), "...a tag found by its start");
		client.bankSearchText = "mel";
		client.applyBankSearch();
		check(Arrays.equals(shownSlots(), new int[] { 2 }), "a plain search finds an item by its tag as well as its name");
		client.bankSearchText = "obj 1001";
		client.applyBankSearch();
		check(Arrays.equals(shownSlots(), new int[] { 0 }), "...and still by its name");
		client.chatbackInputOpen = 0;
		client.bankSearchText = "";
		client.applyBankSearch();

		// ---- a new tab
		hover(17 + 20, 37 + 20);
		check(top().equals(BankTagsPlugin.NEW_TAB) && rowIndex(BankTagsPlugin.IMPORT) >= 0,
			"the button above the tabs: New tag tab, Import tag tab (" + texts() + ")");
		mark();
		choose(BankTagsPlugin.NEW_TAB);
		manager.onTextInput("Food");
		check(plugin.data.hasTab("food") && plugin.data.tabs.get("food") == 1003 && "food".equals(plugin.data.active),
			"a new tab is named, takes its first item's icon, and opens");
		check(sentBytes() == 0, "...and nothing is sent for any of it");
		check(grid().showsView() && Arrays.equals(shownSlots(), new int[] { 2 }), "the bank shows the tab's items and nothing else");

		// ---- withdrawing from a view: the REAL slot
		plugin.data.addTag(1006, "food");
		plugin.changed();
		check(Arrays.equals(shownSlots(), new int[] { 2, 5 }), "an item tagged while the tab is open shows at once (" + Arrays.toString(shownSlots()) + ")");
		hover(cellX(1), cellY(1));
		check(top().equals("Withdraw 1 @lre@Obj 1006") && client.menuParamB[client.menuSize - 1] == 5,
			"the tab's second cell withdraws slot 5, the real one (" + top() + " slot " + client.menuParamB[client.menuSize - 1] + ")");
		mark();
		client.useMenuOption(client.menuSize - 1);
		check(sentOp() == 3 && sentBytes() == 7, "...through the bank's own INV_BUTTON1");

		// ---- the tab's own menu
		hover(17 + 20, 99 + 20);
		check(top().equals("View tag tab @lre@food"), "a tag tab's left click is View tag tab (" + texts() + ")");
		for (String row : new String[] { BankTagsPlugin.CHANGE_ICON, BankTagsPlugin.ENABLE_LAYOUT, BankTagsPlugin.EXPORT, BankTagsPlugin.RENAME,
			BankTagsPlugin.DELETE, BankTagsPlugin.DELETE_ALL }) {
			check(rowIndex(row + " @lre@food") >= 0, "...and offers " + row);
		}
		client.useMenuOption(client.menuSize - 1);
		check(plugin.data.active == null && !grid().showsView() && Arrays.equals(grid().invCellSlot, plainMap),
			"the open tab clicked again closes, and the bank is the server's again");
		hover(17 + 20, 99 + 20);
		client.useMenuOption(client.menuSize - 1);
		check("food".equals(plugin.data.active) && grid().showsView(), "...and clicked once more opens");

		// ---- an item dropped on a tag tab
		plugin.data.addTab("melee", 1001);
		plugin.data.removeTag(1003, "melee"); // Edit-tags above gave it melee; the drop has to
		plugin.changed();
		check(!plugin.data.hasTag(1003, "melee"), "(before the drop, the item is not tagged melee)");
		mark();
		client.bankArrangeMode = 0;
		dragCell(0, 17 + 20, 99 + 41 + 20); // the open food tab's first cell, onto melee
		check(plugin.data.hasTag(1003, "melee") && sentBytes() == 0, "an item dropped on a tag tab is tagged with it, and nothing is sent");
		client.mouseX = 17 + 20;
		client.mouseY = 99 + 20;
		hover(17 + 20, 99 + 20);
		BankTagsClientProbe.press(client, 17 + 20, 99 + 20);
		hover(17 + 20, 99 + 41 + 20);
		BankTagsClientProbe.release(client, 17 + 20, 99 + 41 + 20);
		check(plugin.data.tabNames().equals(list("melee", "food")) && sentBytes() == 0,
			"a tab dragged onto another swaps with it (" + plugin.data.tabNames() + ")");
		plugin.data.moveTab("food", "melee", false);
		plugin.changed();

		// ---- prevent drags, and a filter's drags
		plugin.preventTagTabDrags = true;
		tick();
		mark();
		dragCell(0, cellX(1), cellY(1));
		check(sentBytes() == 0, "Prevent tag tab item dragging: a drag inside the tab sends nothing");
		plugin.preventTagTabDrags = false;
		tick();
		mark();
		dragCell(0, cellX(1), cellY(1));
		check(sentOp() == 123, "...and without it the bank's own rearrange goes, real slot to real slot");
		ItemSlotTesting.fill(GRID, BANK, null);
		client.applyBankSearch();

		// ---- a layout
		hover(17 + 20, 99 + 20);
		check(choose("Enable layout @lre@food"), "Enable layout");
		check(Arrays.equals(plugin.data.layouts.get("food"), new int[] { 1003, 1006 }) && grid().invViewLayout != null,
			"...lays the tab's items out in the bank's order");
		mark();
		dragCell(0, cellX(10), cellY(10));
		check(sentBytes() == 0 && Arrays.equals(plugin.data.layouts.get("food"), new int[] { -1, 1006, -1, -1, -1, -1, -1, -1, -1, -1, 1003 }),
			"a drag in a layout moves the item to the cell, gaps and all, and sends nothing ("
				+ Arrays.toString(plugin.data.layouts.get("food")) + ")");
		check(grid().invCellSlot[10] == 2 && grid().invCellSlot[0] == -1, "...and the grid shows it there, still slot 2");
		hover(cellX(10), cellY(10));
		check(top().equals("Withdraw 1 @lre@Obj 1003") && client.menuParamB[client.menuSize - 1] == 2, "a layout's cell withdraws its real slot");
		check(rowIndex(BankTagsPlugin.REMOVE_LAYOUT + " @lre@Obj 1003") < 0, "...and an item the layout shows once has no Remove-layout");
		choose(BankTagsPlugin.DUPLICATE + " @lre@Obj 1003");
		check(plugin.data.countIn("food", 1003) == 2 && grid().invCellSlot[11] == 2, "Duplicate-item shows the item in a second cell, the same slot");
		hover(cellX(11), cellY(11));
		check(choose(BankTagsPlugin.REMOVE_LAYOUT + " @lre@Obj 1003") && plugin.data.countIn("food", 1003) == 1, "...and Remove-layout takes the copy away");

		// a layout's item the bank no longer holds
		int[] without = BANK.clone();
		without[5] = -1; // 1006 withdrawn
		stock(without);
		check(grid().invCellGhost != null && grid().invCellGhost[1] == 1006 && grid().invCellSlot[1] == -1,
			"an item the bank no longer holds stays in the layout, faded");
		hover(cellX(1), cellY(1));
		check(top().equals(BankTagsPlugin.DUPLICATE + " @lre@Obj 1006") && rowIndex(BankTagsPlugin.REMOVE_LAYOUT + " @lre@Obj 1006") >= 0
			&& texts().indexOf("Withdraw") < 0 && texts().indexOf("Edit-tags") < 0,
			"...offering only Duplicate-item and Remove-layout, nothing to withdraw (" + texts() + ")");
		check(client.menuAction[client.menuSize - 1] == Client.PLUGIN_ITEM_ACTION, "...rows the client never makes the left click");
		int[] px = window();
		int faded = 0;
		int full = 0;
		for (int y = cellY(1) - 10; y < cellY(1) + 22; y++) {
			for (int x = cellX(1) - 10; x < cellX(1) + 22; x++) {
				int c = px[y * 512 + x] & 0xFFFFFF;
				faded += c != ItemSlotTesting.BACKGROUND && c != ItemSlotTesting.ITEM && c != 1 ? 1 : 0;
				full += c == ItemSlotTesting.ITEM ? 1 : 0;
			}
		}
		check(faded > 100 && full == 0, "...drawn faded, as a placeholder is (" + faded + " blended, " + full + " solid)");
		mark();
		client.objDragInterfaceId = GRID;
		client.objDragSlot = -1;
		client.objDragCell = 1;
		hover(cellX(3), cellY(3));
		client.releaseObjDrag();
		check(sentBytes() == 0 && plugin.data.layouts.get("food")[3] == 1006 && plugin.data.layouts.get("food")[1] == -1,
			"a faded item drags to another cell like any other, and nothing is sent");
		stock(BANK);
		check(grid().invCellGhost[3] == -1 && grid().invCellSlot[3] == 5, "deposited again, it fills its cell");

		// a tagged item new to the bank takes the layout's first gap
		plugin.data.addTag(1008, "food");
		tick();
		check(plugin.data.layouts.get("food")[0] == 1008 && grid().invCellSlot[0] == 7, "a tagged item new to the layout takes its first gap ("
			+ Arrays.toString(plugin.data.layouts.get("food")) + ")");

		// ---- export and import through the clipboard
		final String[] clip = { null };
		plugin.clipboard = new BankTagsPlugin.Clipboard() {

			public boolean copy(String text) {
				clip[0] = text;
				return true;
			}

			public String paste() {
				return clip[0];
			}
		};
		hover(17 + 20, 99 + 20);
		choose("Export tag tab @lre@food");
		check(clip[0] != null && clip[0].startsWith("banktags,1,food,1003,") && clip[0].indexOf(",layout,") > 0,
			"Export tag tab copies RuneLite's string (" + clip[0] + ")");
		clip[0] = "banktags,1,potions,1009,1004,1005";
		hover(17 + 20, 37 + 20);
		choose(BankTagsPlugin.IMPORT);
		check(plugin.data.hasTab("potions") && plugin.data.hasTag(1004, "potions") && plugin.data.tabs.get("potions") == 1009,
			"Import tag tab reads one back");

		// ---- the file, per account
		String saved = plugin.data.save();
		PluginManager.Entry entry = ItemSlotTesting.entry("bank-tags");
		manager.setEnabled(entry, false);
		check(!grid().showsView() && !BankTagsClientProbe.columnShown(client) && Arrays.equals(grid().invCellSlot, plainMap),
			"the plugin switched off: no column, no view, the bank's own map");
		manager.setEnabled(entry, true);
		plugin = (BankTagsPlugin) ItemSlotTesting.plugin("bank-tags");
		tick();
		check(plugin.data.save().equals(saved), "switched back on, the tags, tabs, layouts and open tab are read back from the file");
		check(grid().showsView() && "food".equals(plugin.data.active), "...and the tab it was on is open again");

		// ---- what closes a view
		hover(tabX(1) + 5, 37 + 5);
		check(top().equals("View tab 1"), "a real tab's button (" + top() + ")");
		mark();
		client.useMenuOption(client.menuSize - 1);
		check(!grid().showsView() && plugin.data.active == null && sentOp() == 79,
			"a real tab clicked closes the tag tab, and the tab's own packet goes");
		hover(17 + 20, 99 + 20);
		client.useMenuOption(client.menuSize - 1);
		check(grid().showsView(), "(a tag tab open again)");
		client.toggleBankSearch();
		check(!grid().showsView() && plugin.data.active == null && client.chatbackInputOpen == 4, "opening the search closes it too: a search is of the whole bank");
		client.toggleBankSearch();

		// ---- remembered, or not
		hover(17 + 20, 99 + 20);
		client.useMenuOption(client.menuSize - 1);
		String open = plugin.data.active;
		client.viewportInterfaceId = -1;
		tick();
		check(!grid().showsView() && open != null, "the bank closed: the view goes with it");
		client.viewportInterfaceId = ROOT;
		tick();
		check(grid().showsView() && open.equals(plugin.data.active), "Remember last Tag Tab: reopened on it");
		plugin.rememberTab = false;
		client.viewportInterfaceId = -1;
		tick();
		client.viewportInterfaceId = ROOT;
		tick();
		check(!grid().showsView() && plugin.data.active == null, "...and without it the bank opens on its own tabs");
		plugin.rememberTab = true;

		// ---- Use Tag Tabs off
		plugin.useTabs = false;
		tick();
		check(!BankTagsClientProbe.columnShown(client), "Use Tag Tabs off: no column");
		client.chatbackInputOpen = 4;
		client.bankSearchText = "tag:potions";
		client.applyBankSearch();
		check(Arrays.equals(shownSlots(), new int[] { 3, 4 }), "...but tags and tag: still work (" + Arrays.toString(shownSlots()) + ")");
		client.chatbackInputOpen = 0;
		client.bankSearchText = "";
		plugin.useTabs = true;
		tick();

		// ---- scrolling
		for (int i = 0; i < 6; i++) {
			plugin.data.addTab("t" + i, 1001);
		}
		plugin.changed();
		client.mouseScrollDelta = 1;
		hover(17 + 20, 99 + 20);
		check(plugin.data.position == 1 && client.mouseScrollDelta == 0, "the wheel over the column scrolls the tabs a notch, and is spent");
		hover(17 + 20, 263 + 10);
		check(top().equals("Scroll down"), "the arrows (" + top() + ")");
		client.useMenuOption(client.menuSize - 1);
		client.useMenuOption(client.menuSize - 1);
		check(plugin.data.position == 3, "...scroll a tab a click");
		for (int i = 0; i < 10; i++) {
			client.useMenuOption(client.menuSize - 1);
		}
		int tabs = plugin.data.tabs.size();
		check(plugin.data.position == tabs - 4, "...never past the last tab (" + plugin.data.position + " of " + tabs + ")");
		hover(17 + 20, 99 + 20);
		check(top().equals("View tag tab @lre@" + plugin.data.tabNames().get(tabs - 4)), "the top tab is the scrolled one (" + top() + ")");
	}
}
