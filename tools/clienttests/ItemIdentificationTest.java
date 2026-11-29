/*
 * Headless test for the Item identification plugin, and for the item-slot overlay API under it
 * (ItemOverlay, ItemSlot, PluginManager.renderItemSlot and the client's item loop).
 *
 * WHAT THIS GUARDS. A label on an item is believed at a glance - that is the whole point of it - so
 * a wrong one is worse than none: "R" on a toadflax sends a player to plant the wrong seed. The
 * names are RuneLite's and the ids are the content's, so the table is checked against both: the
 * generator against the content, and a handful of items against the abbreviation RuneLite writes on
 * them. Every category switch is checked to switch its own category and no other.
 *
 * And the drawing is checked where it happens: a real Client drawing a bag, a worn tab and a bank
 * through its own item loop, so a label lands on the item it is about - including in a bank cell
 * that shows a different slot, and not past the edge of a layer that cuts the grid off.
 */
package jagex2.client.plugin.builtin;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.ItemSlot;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;

public class ItemIdentificationTest {

	static void check(boolean ok, String what) {
		ItemSlotTesting.check(ok, what);
	}

	// pack/obj.pack
	static final int GRIMY_RANARR = 207;
	static final int GRIMY_RANARR_NOTE = 208;
	static final int RANARR = 257;
	static final int GRIMY_TOADFLAX = 3049;
	static final int RANARR_SEED = 5295;
	static final int OAK_SAPLING = 5370;
	static final int SUPER_ATTACK_4 = 2436;
	static final int COAL = 453;
	static final int LOBSTER = 379;

	/** RuneLite's Type -> the setting that switches it (ItemIdentification.Type), for the types this game has. */
	static final String[][] SWITCHES = {
		{ "SEED_HERB", "showHerbSeeds" }, { "SEED_BERRY", "showBerrySeeds" }, { "SEED_ALLOTMENT", "showAllotmentSeeds" },
		{ "SEED_SPECIAL", "showSpecialSeeds" }, { "SEED_TREE", "showTreeSeeds" }, { "SEED_FRUIT_TREE", "showFruitTreeSeeds" },
		{ "SEED_FLOWER", "showFlowerSeeds" }, { "HOPS_SEED", "showHopSeeds" }, { "SACK", "showSacks" }, { "HERB", "showHerbs" },
		{ "LOGS", "showLogs" }, { "LOGS_PYRE", "showPyreLogs" }, { "PLANK", "showPlanks" }, { "YARN", "showYarn" },
		{ "CLOTH", "showCloth" }, { "SAPLING", "showSaplings" }, { "COMPOST", "showComposts" }, { "ORE", "showOres" },
		{ "BAR", "showBars" }, { "GEM", "showGems" }, { "POTION", "showPotions" },
		{ "BUTTERFLY_MOTH_JAR", "showButterflyMothJars" }, { "IMPLING_JAR", "showImplingJars" }, { "TABLET", "showTablets" },
		{ "SCROLL", "showTeleportScrolls" }, { "JEWELLERY", "showJewellery" }, { "JEWELLERY_ENCHANTED", "showEnchantedJewellery" },
		{ "WINES", "showWines" },
	};

	public static void main(String[] args) throws Exception {
		System.out.println("1. the labels");
		labels();
		System.out.println();
		System.out.println("2. the settings");
		settings();
		System.out.println();
		System.out.println("3. the table and the content");
		table();
		System.out.println();
		System.out.println("4. in a client");
		inAClient();
		ItemSlotTesting.finish();
	}

	// ------------------------------------------------------------------ 1

	static void labels() {
		ItemIdentificationPlugin p = new ItemIdentificationPlugin();
		check("R".equals(p.label(RANARR_SEED)), "a ranarr seed is RuneLite's \"R\", herb seeds being on by default (" + p.label(RANARR_SEED) + ")");
		check("OAK".equals(p.label(OAK_SAPLING)), "an oak sapling is \"OAK\", saplings on by default (" + p.label(OAK_SAPLING) + ")");
		check(p.label(GRIMY_RANARR) == null, "herbs are off by default, as RuneLite's");
		p.showHerbs = true;
		check("R".equals(p.label(GRIMY_RANARR)) && "R".equals(p.label(RANARR)), "herbs on: a grimy ranarr and a clean one are both \"R\"");
		check("TOA".equals(p.label(GRIMY_TOADFLAX)), "and a grimy toadflax \"TOA\" - the look-alike told apart (" + p.label(GRIMY_TOADFLAX) + ")");
		check("R".equals(p.label(GRIMY_RANARR_NOTE)), "a note carries its item's label, as RuneLite canonicalises it");
		check(p.label(LOBSTER) == null, "nothing on an item RuneLite does not identify");
		check(p.label(-1) == null && p.label(999999) == null, "nothing, and no crash, for an id off either end of the table");
		p.identificationType = ItemIdentificationPlugin.MEDIUM;
		check("Ranarr".equals(p.label(GRIMY_RANARR)) && "Toad".equals(p.label(GRIMY_TOADFLAX)),
			"Identification type Medium: \"Ranarr\" and \"Toad\", RuneLite's medium names");
		p.identificationType = "Something removed in a later release";
		check("R".equals(p.label(GRIMY_RANARR)), "a stored type that is not one of the two falls back to Short");
		p.identificationType = ItemIdentificationPlugin.SHORT;
		check(p.label(SUPER_ATTACK_4) == null, "potions off by default");
		p.showPotions = true;
		check("S.A".equals(p.label(SUPER_ATTACK_4)), "a super attack(4) is \"S.A\" (" + p.label(SUPER_ATTACK_4) + ")");
		p.showOres = true;
		check("COA".equals(p.label(COAL)), "coal is \"COA\" (" + p.label(COAL) + ")");
	}

	// ------------------------------------------------------------------ 2

	static void settings() throws Exception {
		ItemIdentificationPlugin p = new ItemIdentificationPlugin();
		check(ItemIdentificationPlugin.SHORT.equals(p.identificationType), "Identification type starts at Short");
		check("FFFFFF".equals(p.textColor), "the colour starts white");
		jagex2.client.plugin.PluginDescriptor d = ItemIdentificationPlugin.class.getAnnotation(jagex2.client.plugin.PluginDescriptor.class);
		check(d != null && !d.enabledByDefault() && d.apiLevel() == 16, "the plugin starts switched off, and says it needs API 16");
		Set<String> on = new HashSet<String>();
		for (Field f : ItemIdentificationPlugin.class.getFields()) {
			if (f.getType() == boolean.class && f.getBoolean(p)) {
				on.add(f.getName());
			}
		}
		check(on.size() == 2 && on.contains("showHerbSeeds") && on.contains("showSaplings"),
			"only herb seeds and saplings start on, as RuneLite's (" + on + ")");

		// Every category: one switch, its own, and it turns on that category and no other.
		Map<String, String> want = new HashMap<String, String>();
		for (String[] s : SWITCHES) {
			want.put(s[0], s[1]);
		}
		Map<String, Integer> sample = new HashMap<String, Integer>();
		for (int i = 0; i < ItemIdentifications.ID.length; i++) {
			String type = ItemIdentifications.TYPES[ItemIdentifications.TYPE[i]];
			if (!sample.containsKey(type)) {
				sample.put(type, ItemIdentifications.ID[i]);
			}
		}
		boolean every = true;
		StringBuilder wrong = new StringBuilder();
		for (Map.Entry<String, Integer> e : sample.entrySet()) {
			String key = want.get(e.getKey());
			if (key == null) {
				every = false;
				wrong.append(e.getKey()).append(" has items but no switch; ");
				continue;
			}
			for (Field f : ItemIdentificationPlugin.class.getFields()) {
				if (f.getType() != boolean.class) {
					continue;
				}
				ItemIdentificationPlugin q = new ItemIdentificationPlugin();
				for (Field g : ItemIdentificationPlugin.class.getFields()) {
					if (g.getType() == boolean.class) {
						g.setBoolean(q, false);
					}
				}
				f.setBoolean(q, true);
				boolean shown = q.label(e.getValue()) != null;
				if (shown != f.getName().equals(key)) {
					every = false;
					wrong.append(f.getName()).append(shown ? " shows " : " misses ").append(e.getKey()).append("; ");
				}
			}
		}
		check(every, "each category this game has is switched by RuneLite's setting for it, and only by that one" + (every ? "" : " (" + wrong + ")"));
		boolean labelled = true;
		for (Field f : ItemIdentificationPlugin.class.getFields()) {
			ConfigItem item = f.getAnnotation(ConfigItem.class);
			if (item != null && f.getType() == boolean.class) {
				labelled &= item.keyName().equals(f.getName()) && want.containsValue(f.getName());
			}
		}
		check(labelled, "every switch is saved under RuneLite's own key, and there is none for a category this game lacks");
	}

	// ------------------------------------------------------------------ 3

	static void table() throws Exception {
		boolean sorted = true;
		for (int i = 1; i < ItemIdentifications.ID.length; i++) {
			sorted &= ItemIdentifications.ID[i - 1] < ItemIdentifications.ID[i];
		}
		check(sorted && ItemIdentifications.ID.length == ItemIdentifications.TYPE.length
			&& ItemIdentifications.ID.length == ItemIdentifications.SHORT.length
			&& ItemIdentifications.ID.length == ItemIdentifications.MEDIUM.length,
			"the table is in order and its four columns line up (" + ItemIdentifications.ID.length + " objs)");

		if (!ItemSlotTesting.haveContent()) {
			ItemSlotTesting.skip("no content repo at " + ItemSlotTesting.contentRepo() + ", so the ids cannot be checked against it");
		} else {
			Map<String, Integer> objs = ItemSlotTesting.pack("obj.pack");
			String[][] known = {
				{ "unidentified_ranarr", "R", "Ranarr" }, { "ranarr_weed", "R", "Ranarr" }, { "unidentified_toadflax", "TOA", "Toad" },
				{ "snapdragon", "S", "Snap" }, { "cert_unidentified_ranarr", "R", "Ranarr" }, { "ranarr_seed", "R", "Ranarr" },
				{ "4dose2attack", "S.A", "S.Att" }, { "1dose2restore", "S.Re", "S.Rest" }, { "coal", "COA", "Coal" },
				{ "mithril_bar", "MIT", "Mithril" }, { "plantpot_oak_sapling", "OAK", "Oak" }, { "antidote+4", "A+", "Antid+" },
				{ "poh_tab_varrock", "VAR", "Varro" }, { "baby_impling_jar", "B", "Baby" }, { "amulet_of_glory_4", "GLO", "Glory" },
			};
			for (String[] k : known) {
				Integer id = objs.get(k[0]);
				int at = id == null ? -1 : ItemIdentifications.find(id);
				check(at >= 0 && k[1].equals(ItemIdentifications.SHORT[at]) && k[2].equals(ItemIdentifications.MEDIUM[at]),
					k[0] + " (" + id + ") is RuneLite's " + k[1] + " / " + k[2]);
			}
			Integer lobster = objs.get("lobster");
			check(lobster != null && ItemIdentifications.find(lobster) < 0, "a lobster is not in it");
			Object[] gen = ItemSlotTesting.generatorCheck();
			check(((Integer) gen[0]) == 0, "ItemIdentifications is up to date with the content (" + gen[1] + ")");
		}

		jagex2.graphics.PixFont small = ItemSlotTesting.fonts()[0];
		if (!ItemSlotTesting.realFonts()) {
			ItemSlotTesting.skip("no packed cache, so the labels cannot be measured in the game's font");
			return;
		}
		int widest = 0;
		String which = "";
		for (int i = 0; i < ItemIdentifications.SHORT.length; i++) {
			int w = small.stringWidTag(ItemIdentifications.SHORT[i]);
			if (w > widest) {
				widest = w;
				which = ItemIdentifications.SHORT[i];
			}
		}
		check(widest <= 33, "every short name fits on a 32-pixel slot in the game's small font (widest \"" + which + "\", " + widest + "px)");
	}

	// ------------------------------------------------------------------ 4

	static void inAClient() throws Exception {
		if (!ItemSlotTesting.setUp("item-identification")) {
			return;
		}
		PluginManager.Entry entry = ItemSlotTesting.entry("item-identification");
		check(entry != null, "the plugin is built in");
		ItemSlotTesting.client.ingame = true;
		ItemIdentificationPlugin p = (ItemIdentificationPlugin) ItemSlotTesting.plugin("item-identification");
		p.showHerbs = true;
		ItemSlotTesting.objTable(new int[] { GRIMY_RANARR, GRIMY_TOADFLAX, LOBSTER, RANARR_SEED });
		ItemSlotTesting.fill(ItemSlotTesting.BAG, new int[] { GRIMY_RANARR, LOBSTER, -1, -1, -1, GRIMY_TOADFLAX }, null);

		int[] px = ItemSlotTesting.sidebar(ItemSlotTesting.INV_TAB);
		int white0 = ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(0) - 1, ItemSlotTesting.bagY(0) + 20, 34, 13, 0xFFFFFF);
		int white1 = ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(1) - 1, ItemSlotTesting.bagY(1) + 20, 34, 13, 0xFFFFFF);
		int white5 = ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(5) - 1, ItemSlotTesting.bagY(5) + 20, 34, 13, 0xFFFFFF);
		check(white0 > 3, "the client's own item loop draws the label on the item it is about: slot 0's bottom left (" + white0 + " px)");
		check(white1 == 0, "and nothing on the lobster beside it");
		check(white5 > white0, "slot 5's toadflax has its own, longer label, in its own square (" + white5 + " px)");
		int top0 = ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(0), ItemSlotTesting.bagY(0), 32, 18, 0xFFFFFF);
		check(top0 == 0, "at the bottom of the slot, where RuneLite puts it, clear of the stack number's corner");

		p.textColor = "00FF00";
		px = ItemSlotTesting.sidebar(ItemSlotTesting.INV_TAB);
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(0) - 1, ItemSlotTesting.bagY(0) + 20, 34, 13, 0x00FF00) == white0,
			"in the colour the setting says");
		p.textColor = "FFFFFF";

		p.showHerbs = false;
		px = ItemSlotTesting.sidebar(ItemSlotTesting.INV_TAB);
		check(ItemSlotTesting.count(px, 190, 0, 0, 190, 261, 0xFFFFFF) == 0, "herbs switched off: no labels at all");
		p.showHerbs = true;

		// Not on the worn tab: RuneLite's overlay is on the bag and the bank only.
		ItemSlotTesting.fill(ItemSlotTesting.WORN, new int[] { GRIMY_RANARR }, null);
		px = ItemSlotTesting.sidebar(ItemSlotTesting.WORN_TAB);
		check(ItemSlotTesting.count(px, 190, 0, 0, 190, 261, 0xFFFFFF) == 0, "nothing on the worn equipment, as RuneLite");

		// The bank, through a tab's cell map: cell 0 shows slot 3, cell 1 slot 0.
		Component bank = Component.types[ItemSlotTesting.BANK];
		ItemSlotTesting.fill(ItemSlotTesting.BANK, new int[] { GRIMY_RANARR, LOBSTER, LOBSTER, GRIMY_TOADFLAX }, null);
		bank.invCellSlot = new int[48];
		java.util.Arrays.fill(bank.invCellSlot, -1);
		bank.invCellSlot[0] = 3;
		bank.invCellSlot[1] = 0;
		bank.invCellSlot[25] = 0;   // a third row, which runs past the bottom of the layer
		int gx = ItemSlotTesting.BANK_X + 9;
		int gy = ItemSlotTesting.BANK_Y;
		px = ItemSlotTesting.window(ItemSlotTesting.BANK_WINDOW);
		int cell0 = ItemSlotTesting.count(px, 512, gx - 1, gy + 20, 34, 13, 0xFFFFFF);
		int cell1 = ItemSlotTesting.count(px, 512, gx + 38 - 1, gy + 20, 34, 13, 0xFFFFFF);
		check(cell0 > cell1 && cell1 > 0, "the bank: each cell has the label of the slot it SHOWS - the toadflax's in cell 0, the ranarr's in cell 1 ("
			+ cell0 + ", " + cell1 + ")");
		int row2 = ItemSlotTesting.count(px, 512, 0, ItemSlotTesting.BANK_Y + ItemSlotTesting.BANK_H, 512, 334 - ItemSlotTesting.BANK_Y - ItemSlotTesting.BANK_H, 0xFFFFFF);
		check(row2 == 0, "and nothing below the layer that cuts the grid off: the label is clipped with its item");
		bank.invCellSlot = null;

		// A setting changed from the sidebar is a queued task; the cached sidebar is repainted for it.
		ItemSlotTesting.client.redrawSidebar = false;
		ItemSlotTesting.manager.invokeOnClientThread(new Runnable() {

			public void run() {
			}
		});
		ItemSlotTesting.manager.onClientTick(2);
		check(ItemSlotTesting.client.redrawSidebar, "a setting changed from the sidebar repaints the inventory, so the labels follow it at once");

		ItemSlotTesting.client.redrawSidebar = false;
		ItemSlotTesting.manager.setEnabled(entry, false);
		px = ItemSlotTesting.sidebar(ItemSlotTesting.INV_TAB);
		check(ItemSlotTesting.count(px, 190, 0, 0, 190, 261, 0xFFFFFF) == 0, "the plugin off: no labels");
		check(ItemSlotTesting.client.redrawSidebar, "and turning it off repaints the sidebar without them");
		check(!ItemSlotTesting.manager.hasItemOverlays(), "and nothing is left drawing on items");
		check(ItemSlot.whereIs(ItemSlotTesting.BAG) == ItemSlot.IN_INVENTORY && ItemSlot.whereIs(ItemSlotTesting.BANK) == ItemSlot.IN_BANK
			&& ItemSlot.whereIs(ItemSlotTesting.WORN) == ItemSlot.IN_EQUIPMENT && ItemSlot.whereIs(3900) == ItemSlot.IN_OTHER,
			"the grids are told apart by their content ids");

		if (ItemSlotTesting.haveContent()) {
			Map<String, Integer> ifs = ItemSlotTesting.pack("interface.pack");
			check(Integer.valueOf(ItemSlot.INVENTORY).equals(ifs.get("inventory:inv"))
				&& Integer.valueOf(ItemSlot.BANK_SIDE).equals(ifs.get("bank_side:inv"))
				&& Integer.valueOf(ItemSlot.TRADE_SIDE).equals(ifs.get("tradeside:inv"))
				&& Integer.valueOf(ItemSlot.DUEL_SIDE).equals(ifs.get("duel_side:inv"))
				&& Integer.valueOf(ItemSlot.SHOP_SIDE).equals(ifs.get("shop_template_side:inv"))
				&& Integer.valueOf(ItemSlot.BANK).equals(ifs.get("bank_main:bank"))
				&& Integer.valueOf(ItemSlot.WORN).equals(ifs.get("wornitems:worn")),
				"ItemSlot's grid ids are the content's (interface.pack)");
		}
	}
}
