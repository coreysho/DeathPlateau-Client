/*
 * Headless test for the Item charges plugin.
 *
 * WHAT THIS GUARDS. A charge count is the number a player teleports on: a glory that says 4 when it
 * has 1 strands somebody. The counts in the ids come from a generated table, so the table is
 * checked against the content's own "(N)" in every name. The counts kept from chat are checked
 * against the content's lines word for word, because a line that drifts by one character stops
 * counting without a sound - and the two orderings the content has (the ring melts before the bar
 * is announced, the necklace disintegrates before the runes are bound) are checked to spend one
 * charge, not two.
 *
 * And the count is drawn where RuneLite draws it, by a real Client's item loop, on the bag and the
 * worn tab and not the bank, with a worn item's box on the info box row when that is switched on.
 */
package jagex2.client.plugin.builtin;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.PluginManager;

public class ItemChargesTest {

	static void check(boolean ok, String what) {
		ItemSlotTesting.check(ok, what);
	}

	// pack/obj.pack
	static final int GLORY_4 = 1712;
	static final int GAMES_8 = 3853;
	static final int DUELING_3 = 2562;
	static final int SKILLS_1 = 11233;
	static final int WATERING_CAN_0 = 5331;
	static final int SUPER_STRENGTH_3 = 157;
	static final int STRENGTH_4 = 113;
	static final int LOBSTER = 379;

	/** RuneLite's ItemChargeType -> its setting (ItemChargeConfig), for the types this game has. */
	static final String[][] SWITCHES = {
		{ "TELEPORT", "showTeleportCharges" }, { "BELLOWS", "showBellowCharges" }, { "FRUIT_BASKET", "showBasketCharges" },
		{ "FUNGICIDE_SPRAY", "showFungicideCharges" }, { "GUTHIX_REST", "showGuthixRestDoses" }, { "IMPBOX", "showImpCharges" },
		{ "POTION", "showPotionDoseCount" }, { "SACK", "showSackCharges" }, { "WATERCAN", "showWateringCanCharges" },
		{ "WATERSKIN", "showWaterskinCharges" }, { "ABYSSAL_BRACELET", "showAbyssalBraceletCharges" },
	};

	public static void main(String[] args) throws Exception {
		System.out.println("1. charges in the id");
		ids();
		System.out.println();
		System.out.println("2. the colours and the settings");
		colours();
		System.out.println();
		System.out.println("3. charges kept from chat");
		chat();
		System.out.println();
		System.out.println("3b. charges the server sends");
		varps();
		System.out.println();
		System.out.println("4. the lines are the content's");
		lines();
		System.out.println();
		System.out.println("5. kept per account");
		account();
		System.out.println();
		System.out.println("6. the table and the content");
		table();
		System.out.println();
		System.out.println("7. in a client");
		inAClient();
		ItemSlotTesting.finish();
	}

	// ------------------------------------------------------------------ 1

	static void ids() throws Exception {
		ItemChargesPlugin p = new ItemChargesPlugin();
		check(p.charges(GLORY_4) == 4, "an amulet of glory(4) has 4 (" + p.charges(GLORY_4) + ")");
		check(p.charges(GAMES_8) == 8 && p.charges(DUELING_3) == 3 && p.charges(SKILLS_1) == 1,
			"a games necklace(8) 8, a ring of dueling(3) 3, a skills necklace(1) 1");
		check(p.charges(WATERING_CAN_0) == 0, "an empty watering can 0, which RuneLite shows");
		check(p.charges(LOBSTER) == Integer.MIN_VALUE, "nothing at all on an item with no charges");
		check(p.charges(SUPER_STRENGTH_3) == Integer.MIN_VALUE, "potion doses off by default, as RuneLite's");
		p.showPotionDoseCount = true;
		check(p.charges(SUPER_STRENGTH_3) == 3 && p.charges(STRENGTH_4) == 4, "on: a super strength(3) 3, and the oddly named strength(4) 4");
		p.showTeleportCharges = false;
		check(p.charges(GLORY_4) == Integer.MIN_VALUE, "teleport charges off: nothing on the glory");

		Map<String, String> want = new HashMap<String, String>();
		for (String[] s : SWITCHES) {
			want.put(s[0], s[1]);
		}
		Map<String, Integer> sample = new HashMap<String, Integer>();
		for (int i = 0; i < ItemChargeTable.ID.length; i++) {
			String type = ItemChargeTable.TYPES[ItemChargeTable.TYPE[i]];
			if (!sample.containsKey(type)) {
				sample.put(type, ItemChargeTable.ID[i]);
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
			for (Field f : ItemChargesPlugin.class.getFields()) {
				if (f.getType() != boolean.class || !f.getName().startsWith("show") || f.getName().equals("showInfoboxes")) {
					continue;
				}
				ItemChargesPlugin q = new ItemChargesPlugin();
				for (Field g : ItemChargesPlugin.class.getFields()) {
					if (g.getType() == boolean.class) {
						g.setBoolean(q, false);
					}
				}
				f.setBoolean(q, true);
				boolean shown = q.charges(e.getValue()) != Integer.MIN_VALUE;
				if (shown != f.getName().equals(key)) {
					every = false;
					wrong.append(f.getName()).append(shown ? " shows " : " misses ").append(e.getKey()).append("; ");
				}
			}
		}
		check(every, "each kind of charge is switched by RuneLite's setting for it, and only by that one" + (every ? "" : " (" + wrong + ")"));
	}

	// ------------------------------------------------------------------ 2

	static void colours() {
		ItemChargesPlugin p = new ItemChargesPlugin();
		check(p.colour(1) == 0xFF0000 && p.colour(0) == 0xFF0000, "at or under the very low warning (1): red, RuneLite's default");
		check(p.colour(2) == 0xFFFF00, "at the low warning (2): yellow");
		check(p.colour(3) == 0xFFFFFF && p.colour(8) == 0xFFFFFF, "above it: white");
		check(p.colour(-1) == 0xFF0000 && "?".equals(ItemChargesPlugin.text(-1)), "a count not known yet is a \"?\", in the very low colour, as RuneLite draws it");
		p.lowWarning = 4;
		p.lowWarningColor = "00FFFF";
		check(p.colour(4) == 0x00FFFF && p.colour(5) == 0xFFFFFF, "the low warning's count and colour are the player's");
		p.veryLowWarning = 2;
		check(p.colour(2) == 0xFF0000, "and the very low one's");

		check(p.showTeleportCharges && !p.showPotionDoseCount && !p.recoilNotification && p.bindingNotification
			&& p.ringOfForgingNotification && p.amuletOfChemistryNotification && !p.showInfoboxes && p.showGuthixRestDoses,
			"RuneLite's defaults: teleports on, potion doses off, recoil notification off, the rest on, infoboxes off");
		PluginDescriptor d = ItemChargesPlugin.class.getAnnotation(PluginDescriptor.class);
		check(d != null && !d.enabledByDefault() && d.apiLevel() == 17, "the plugin starts switched off, and says it needs API 17 (isVarpSent)");
	}

	// ------------------------------------------------------------------ 3

	static void chat() {
		ItemChargesPlugin p = new ItemChargesPlugin();
		check(p.charges(ItemChargesPlugin.AMULET_OF_CHEMISTRY) == -1, "an amulet of chemistry is \"?\" until a line says");
		p.read("Your amulet of chemistry helps you create a 4-dose potion.");
		check(p.charges(ItemChargesPlugin.AMULET_OF_CHEMISTRY) == -1, "a use with no count to spend from stays \"?\"");
		check(p.read("Your amulet of chemistry has 2 charges left."), "Check says 2 ...");
		check(p.charges(ItemChargesPlugin.AMULET_OF_CHEMISTRY) == 2, "... and it is 2");
		p.read("Your amulet of chemistry has 1 charge left.");
		check(p.charges(ItemChargesPlugin.AMULET_OF_CHEMISTRY) == 1, "\"1 charge\", the singular ~pluralise writes, is read too");
		p.read("@red@Your amulet of chemistry has 3 charges left.");
		check(p.charges(ItemChargesPlugin.AMULET_OF_CHEMISTRY) == 3, "a colour tag in front of the line does not hide it");
		p.read("Your amulet of chemistry helps you create a 4-dose potion.");
		check(p.charges(ItemChargesPlugin.AMULET_OF_CHEMISTRY) == 2, "a 4-dose potion spends one: 2");
		p.lastNotified = null;
		p.read("Your amulet of chemistry helps you create a 4-dose potion. It then crumbles to dust.");
		check(p.charges(ItemChargesPlugin.AMULET_OF_CHEMISTRY) == 5, "it crumbles: the next one starts at five (~chemistry_on_equip)");
		check(ItemChargesPlugin.CHEMISTRY_BREAK.equals(p.lastNotified), "and the player is told");
		p.amuletOfChemistryNotification = false;
		p.lastNotified = null;
		p.read(ItemChargesPlugin.CHEMISTRY_BREAK);
		check(p.lastNotified == null, "not with that notification switched off");

		p.read(ItemChargesPlugin.FORGING_BREAK);
		check(p.charges(ItemChargesPlugin.RING_OF_FORGING) == 140, "a ring of forging melts: the next one has 140");
		check(ItemChargesPlugin.FORGING_BREAK.equals(p.lastNotified), "and the player is told, by default");
		p.read(ItemChargesPlugin.FORGING_USED);
		check(p.charges(ItemChargesPlugin.RING_OF_FORGING) == 140,
			"the bar announced after the melt was the OLD ring's last, so the new one still has 140");

		p.read(ItemChargesPlugin.BINDING_BREAK);
		check(p.charges(ItemChargesPlugin.BINDING_NECKLACE) == 16 && ItemChargesPlugin.BINDING_BREAK.equals(p.lastNotified),
			"a binding necklace disintegrates: the next has 16, and the player is told");
		p.read("You bind the temple's power into Mist rune.");
		check(p.charges(ItemChargesPlugin.BINDING_NECKLACE) == 16, "and the runes bound on that same click were the old necklace's last");

		p.lastNotified = null;
		p.read(ItemChargesPlugin.RECOIL_BREAK);
		check(p.lastNotified == null, "a ring of recoil shattering is not notified by default, as RuneLite's");
		p.recoilNotification = true;
		p.read(ItemChargesPlugin.RECOIL_BREAK);
		check(ItemChargesPlugin.RECOIL_BREAK.equals(p.lastNotified), "and is with the setting on");
		check(p.charges(ItemChargesPlugin.RING_OF_RECOIL) == Integer.MIN_VALUE, "a ring of recoil has no count drawn: the content never says when it spends one");

		p.showAmuletOfChemistryCharges = false;
		check(p.charges(ItemChargesPlugin.AMULET_OF_CHEMISTRY) == Integer.MIN_VALUE, "the amulet's setting off: nothing on it");
		p.showRingOfForgingCount = false;
		p.showBindingNecklaceCharges = false;
		check(p.charges(ItemChargesPlugin.RING_OF_FORGING) == Integer.MIN_VALUE && p.charges(ItemChargesPlugin.BINDING_NECKLACE) == Integer.MIN_VALUE,
			"nor on the ring or the necklace with theirs off");
	}

	// ------------------------------------------------------------------ 4

	static void lines() throws Exception {
		if (!ItemSlotTesting.haveContent()) {
			ItemSlotTesting.skip("no content repo, so the lines cannot be checked against it");
			return;
		}
		String chemistry = ItemSlotTesting.read("scripts/skill_herblore/scripts/amulet_of_chemistry.rs2");
		check(chemistry.contains("mes(\"" + ItemChargesPlugin.CHEMISTRY_USED + "\");"), "the amulet's use line is amulet_of_chemistry.rs2's");
		check(chemistry.contains("mes(\"" + ItemChargesPlugin.CHEMISTRY_BREAK + "\");"), "and its last one");
		check(chemistry.contains("mes(\"Your amulet of chemistry has <~pluralise(%herblore_chemistry_charges, \"charge\")> left.\");")
			&& ItemChargesPlugin.CHEMISTRY_CHECK.matcher("Your amulet of chemistry has 4 charges left.").matches(),
			"and Check's, through ~pluralise");
		String constant = ItemSlotTesting.read("scripts/skill_herblore/configs/amulet_of_chemistry.constant");
		check(constant.contains("^chemistry_charges = " + ItemChargesPlugin.CHEMISTRY_MAX), "a fresh amulet has ^chemistry_charges");
		String forging = ItemSlotTesting.read("scripts/general/scripts/enchanted_jewellry/ring_of_forging.rs2");
		check(forging.contains("mes(\"" + ItemChargesPlugin.FORGING_BREAK + "\");") && forging.contains(">= " + ItemChargesPlugin.FORGING_MAX + ")"),
			"the ring melts with ring_of_forging.rs2's line, after " + ItemChargesPlugin.FORGING_MAX);
		String struct = ItemSlotTesting.read("scripts/skill_smithing/configs/smelting/smelting.struct");
		check(struct.contains("param=productmessage," + ItemChargesPlugin.FORGING_USED), "an iron bar is smelting.struct's line");
		String combo = ItemSlotTesting.read("scripts/skill_runecraft/scripts/runecraft_combo_runes.rs2");
		check(combo.contains("mes(\"" + ItemChargesPlugin.BINDING_BREAK + "\");"), "the necklace's last line is runecraft_combo_runes.rs2's");
		check(combo.contains("mes(\"You bind the temple's power into <oc_name($combined_rune)>.\");"), "and the bind line it counts");
		String runes = ItemSlotTesting.read("scripts/skill_runecraft/scripts/runecraft_altars.rs2");
		boolean all = true;
		for (String rune : new String[] { "mistrune", "dustrune", "mudrune", "smokerune", "steamrune", "lavarune" }) {
			all &= runes.contains(rune);
		}
		check(all, "the six combination runes are the six runecraft_altars.rs2 binds");
		String plain = ItemSlotTesting.read("scripts/skill_runecraft/scripts/runecraft.rs2");
		check(plain.contains("You bind the temple's power into <db_getfield($data, runecraft_table:name, 0)> Runes.")
			&& !ItemChargesPlugin.BINDING_USED.matcher("You bind the temple's power into Air Runes.").matches(),
			"plain runes say \"... Runes.\" (runecraft.rs2), which is not counted");
		check(ItemSlotTesting.read("scripts/skill_runecraft/configs/runecraft.constant").contains("^binding_necklace_max_charges = " + ItemChargesPlugin.BINDING_MAX),
			"a fresh necklace has ^binding_necklace_max_charges");
		Map<String, Integer> varps = ItemSlotTesting.pack("varp.pack");
		check(Integer.valueOf(ItemChargesPlugin.VARP_CHEMISTRY).equals(varps.get("herblore_chemistry_charges"))
			&& Integer.valueOf(ItemChargesPlugin.VARP_FORGING).equals(varps.get("ring_of_forging"))
			&& Integer.valueOf(ItemChargesPlugin.VARP_BINDING).equals(varps.get("necklace_of_binding")),
			"the three count varps' ids are varp.pack's");
		check(forging.contains("%ring_of_forging = calc(%ring_of_forging + 1);")
			&& combo.contains("%necklace_of_binding = calc(%necklace_of_binding - 1);")
			&& chemistry.contains("%herblore_chemistry_charges = sub(%herblore_chemistry_charges, 1);"),
			"the ring's varp counts up (charges used), the necklace's and the amulet's down (charges left)");
		check(ItemSlotTesting.read("scripts/general/scripts/enchanted_jewellry/ring_of_recoil.rs2").contains("mes(\"" + ItemChargesPlugin.RECOIL_BREAK + "\");"),
			"the recoil line is ring_of_recoil.rs2's");
		Map<String, Integer> objs = ItemSlotTesting.pack("obj.pack");
		check(Integer.valueOf(ItemChargesPlugin.AMULET_OF_CHEMISTRY).equals(objs.get("amulet_of_chemistry"))
			&& Integer.valueOf(ItemChargesPlugin.RING_OF_FORGING).equals(objs.get("ring_of_forging"))
			&& Integer.valueOf(ItemChargesPlugin.BINDING_NECKLACE).equals(objs.get("magic_emerald_necklace"))
			&& Integer.valueOf(ItemChargesPlugin.RING_OF_RECOIL).equals(objs.get("ring_of_recoil")),
			"the four items' ids are obj.pack's");
	}

	// ------------------------------------------------------------------ 5

	static void account() {
		ItemChargesPlugin p = new ItemChargesPlugin();
		Map<String, Integer> counts = new HashMap<String, Integer>();
		counts.put(ItemChargesPlugin.KEY_CHEMISTRY, 3);
		counts.put(ItemChargesPlugin.KEY_FORGING, 88);
		Map<String, Integer> back = ItemChargesPlugin.load(p.save(counts));
		check(back.equals(counts), "the counts survive the file (" + back + ")");
		check(ItemChargesPlugin.load("chemistry=banana\nforging=12\n").size() == 1, "a garbled line is dropped, the rest kept");
		String file = ItemChargesPlugin.fileFor("Zezima");
		check(file.startsWith("charges-") && !file.toLowerCase().contains("zezima") && file.equals(ItemChargesPlugin.fileFor(" zezima")),
			"one file per account, named by a hash, the same however the name is typed (" + file + ")");
		check(!file.equals(ItemChargesPlugin.fileFor("Zezima2")), "and a different one for a different account");
	}

	// ------------------------------------------------------------------ 6

	static void table() throws Exception {
		boolean sorted = true;
		for (int i = 1; i < ItemChargeTable.ID.length; i++) {
			sorted &= ItemChargeTable.ID[i - 1] < ItemChargeTable.ID[i];
		}
		check(sorted && ItemChargeTable.ID.length == ItemChargeTable.TYPE.length && ItemChargeTable.ID.length == ItemChargeTable.CHARGES.length,
			"the table is in order and its columns line up (" + ItemChargeTable.ID.length + " objs)");
		if (!ItemSlotTesting.haveContent()) {
			ItemSlotTesting.skip("no content repo, so the table cannot be checked against it");
			return;
		}
		Map<String, Integer> objs = ItemSlotTesting.pack("obj.pack");
		String[][] known = { { "amulet_of_glory_1", "1" }, { "necklace_of_minigames_8", "8" }, { "ring_of_dueling_8", "8" },
			{ "skills_necklace_4", "4" }, { "digsite_pendant_5", "5" }, { "slayer_ring_8", "8" }, { "imp_box_2", "2" },
			{ "watering_can_8", "8" }, { "water_skin0", "0" }, { "cup_guthix_rest_4", "4" }, { "4dose2attack", "4" },
			{ "antidote++1", "1" }, { "sack_cabbage_10", "10" }, { "basket_apple_5", "5" }, { "magic_strung_lyre", "1" } };
		for (String[] k : known) {
			Integer id = objs.get(k[0]);
			int at = id == null ? -1 : ItemChargeTable.find(id);
			check(at >= 0 && ItemChargeTable.CHARGES[at] == Integer.parseInt(k[1]), k[0] + " has " + k[1]);
		}
		check(ItemChargeTable.find(objs.get("amulet_of_glory")) < 0, "an uncharged glory has no count, as RuneLite");
		check(ItemChargeTable.find(objs.get("cert_amulet_of_glory_4")) < 0, "nor does a note of a charged one");
		Object[] gen = ItemSlotTesting.generatorCheck();
		check(((Integer) gen[0]) == 0, "ItemChargeTable is up to date with the content, every count matching the (N) in its name (" + gen[1] + ")");
	}

	// ------------------------------------------------------------------ 7

	static void varps() {
		String c = ItemChargesPlugin.KEY_CHEMISTRY, f = ItemChargesPlugin.KEY_FORGING, b = ItemChargesPlugin.KEY_BINDING;
		check(ItemChargesPlugin.fromVarp(c, 0) == 5 && ItemChargesPlugin.fromVarp(c, 3) == 3,
			"chemistry: the varp is the charges left, and 0 is an amulet never worn, which wearing gives 5");
		check(ItemChargesPlugin.fromVarp(f, 0) == 140 && ItemChargesPlugin.fromVarp(f, 1) == 139 && ItemChargesPlugin.fromVarp(f, 139) == 1,
			"forging: the varp is the charges used, so 0 is 140 left and 139 is 1");
		check(ItemChargesPlugin.fromVarp(b, 0) == 16 && ItemChargesPlugin.fromVarp(b, 1) == 1 && ItemChargesPlugin.fromVarp(b, 16) == 16,
			"binding: the varp is the charges left, and 0 is a necklace never used: 16");
		check(ItemChargesPlugin.varpOf(c) == ItemChargesPlugin.VARP_CHEMISTRY && ItemChargesPlugin.varpOf(f) == ItemChargesPlugin.VARP_FORGING
			&& ItemChargesPlugin.varpOf(b) == ItemChargesPlugin.VARP_BINDING && ItemChargesPlugin.varpOf("glory") == -1,
			"each count reads its own varp, and nothing else reads one");
	}

	static void inAClient() throws Exception {
		if (!ItemSlotTesting.setUp("item-charges")) {
			return;
		}
		check(ItemSlotTesting.entry("item-charges") != null, "the plugin is built in");
		ItemChargesPlugin p = (ItemChargesPlugin) ItemSlotTesting.plugin("item-charges");
		check("Tester".equals(p.account), "it knows whose counts these are once a name is known");
		int forging = ItemChargesPlugin.RING_OF_FORGING;
		int binding = ItemChargesPlugin.BINDING_NECKLACE;
		ItemSlotTesting.objTable(new int[] { GLORY_4, SKILLS_1, LOBSTER, forging, binding, ItemChargesPlugin.AMULET_OF_CHEMISTRY });
		ItemSlotTesting.fill(ItemSlotTesting.BAG, new int[] { GLORY_4, SKILLS_1, LOBSTER, ItemChargesPlugin.AMULET_OF_CHEMISTRY }, null);
		int[] px = ItemSlotTesting.sidebar(ItemSlotTesting.INV_TAB);
		int glory = ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(0) - 1, ItemSlotTesting.bagY(0), 20, 18, 0xFFFFFF);
		check(glory > 3, "a glory(4) has its 4 drawn at the slot's top left, in white (" + glory + " px)");
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(0) - 1, ItemSlotTesting.bagY(0) + 18, 34, 14, 0xFFFFFF) == 0,
			"in the top half, where RuneLite draws it, clear of an identification label below");
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(1) - 1, ItemSlotTesting.bagY(1), 20, 18, 0xFF0000) > 2,
			"a skills necklace(1) is drawn in the very low colour");
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(2) - 1, ItemSlotTesting.bagY(2), 34, 34, 0xFFFFFF) == 0, "nothing on a lobster");
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(3) - 1, ItemSlotTesting.bagY(3), 20, 18, 0xFF0000) > 2,
			"an amulet of chemistry nobody has checked has a red \"?\"");

		// The worn tab, and what wearing decides.
		ItemSlotTesting.fill(ItemSlotTesting.WORN, new int[] { -1, -1, GLORY_4, -1, -1, -1, -1, -1, -1, -1, -1, -1, forging }, null);
		px = ItemSlotTesting.sidebar(ItemSlotTesting.WORN_TAB);
		check(ItemSlotTesting.count(px, 190, 0, 0, 190, 261, 0xFFFFFF) > 3, "the worn glory has its count too, as RuneLite's showOnEquipment");
		p.read(ItemChargesPlugin.FORGING_BREAK);
		p.read(ItemChargesPlugin.FORGING_USED);
		p.read(ItemChargesPlugin.FORGING_USED);
		check(p.charges(forging) == 139, "with a ring of forging worn: it melts (140), the old ring's bar is skipped, the next bar spends one: 139");
		ItemSlotTesting.fill(ItemSlotTesting.WORN, new int[] { -1, -1, GLORY_4 }, null);
		p.read(ItemChargesPlugin.FORGING_USED);
		check(p.charges(forging) == 139, "an iron bar smelted with no ring on spends nothing");
		ItemSlotTesting.fill(ItemSlotTesting.WORN, new int[] { -1, -1, binding }, null);
		p.read(ItemChargesPlugin.BINDING_BREAK);
		p.read("You bind the temple's power into Mist rune.");
		check(p.charges(binding) == 16,
			"a binding necklace worn disintegrates (16), and the Mist runes bound on that click were the old one's last, not the new one's");
		p.read("You bind the temple's power into Lava rune.");
		check(p.charges(binding) == 15, "a binding necklace worn: Lava runes bound spend one: 15");
		p.read("You bind the temple's power into Air Runes.");
		check(p.charges(binding) == 15, "plain air runes spend nothing");
		ItemSlotTesting.fill(ItemSlotTesting.WORN, new int[] { -1, -1, GLORY_4 }, null);
		p.read("You bind the temple's power into Mist rune.");
		check(p.charges(binding) == 15, "nor does a combination rune bound without the necklace on");

		// A server that sends the varps: the count is the server's, whatever chat said.
		ItemSlotTesting.sendVarp(ItemChargesPlugin.VARP_FORGING, 40);
		check(p.charges(forging) == 100, "the ring of forging's varp sent (40 used): 100, not chat's 139");
		ItemSlotTesting.sendVarp(ItemChargesPlugin.VARP_BINDING, 0);
		check(p.charges(binding) == 16, "the necklace's varp sent as 0: a fresh necklace's 16, not chat's 15");
		check(p.charges(ItemChargesPlugin.AMULET_OF_CHEMISTRY) == -1, "the amulet's varp not sent: still chat's \"?\"");
		ItemSlotTesting.sendVarp(ItemChargesPlugin.VARP_CHEMISTRY, 2);
		check(p.charges(ItemChargesPlugin.AMULET_OF_CHEMISTRY) == 2, "...and once it is: the server's 2");
		java.util.Arrays.fill(ItemSlotTesting.client.varpSent, false);
		check(p.charges(forging) == 139 && p.charges(binding) == 15 && p.charges(ItemChargesPlugin.AMULET_OF_CHEMISTRY) == -1,
			"nothing sent (a fresh login on an older server): the counts kept from chat again");

		// Not on the bank.
		ItemSlotTesting.fill(ItemSlotTesting.BANK, new int[] { GLORY_4, SKILLS_1 }, null);
		px = ItemSlotTesting.window(ItemSlotTesting.BANK_WINDOW);
		check(ItemSlotTesting.count(px, 512, 0, 0, 512, 334, 0xFFFFFF) == 0 && ItemSlotTesting.count(px, 512, 0, 0, 512, 334, 0xFF0000) == 0,
			"no counts in the bank, which RuneLite's overlay leaves alone");

		// The chat, through the manager: a count changing repaints the cached sidebar.
		ItemSlotTesting.client.redrawSidebar = false;
		ItemSlotTesting.manager.onChatMessage("", "Your amulet of chemistry has 4 charges left.", 0);
		check(p.charges(ItemChargesPlugin.AMULET_OF_CHEMISTRY) == 4 && ItemSlotTesting.client.redrawSidebar,
			"a game message counts, and the inventory is repainted to show it");
		ItemSlotTesting.manager.onChatMessage("Somebody", "Your amulet of chemistry has 1 charge left.", 2);
		check(p.charges(ItemChargesPlugin.AMULET_OF_CHEMISTRY) == 4, "a player saying the same words does not");

		// Infoboxes.
		Field boxesField = ItemChargesPlugin.class.getDeclaredField("boxes");
		boxesField.setAccessible(true);
		@SuppressWarnings("unchecked")
		Map<Integer, InfoBox> boxes = (Map<Integer, InfoBox>) boxesField.get(p);
		ItemSlotTesting.manager.onClientTick(3);
		check(boxes.isEmpty(), "no infoboxes by default");
		p.showInfoboxes = true;
		ItemSlotTesting.manager.onClientTick(4);
		InfoBox box = boxes.get(2);
		check(boxes.size() == 1 && box != null && "4".equals(box.getText()) && box.getObjIcon() == GLORY_4,
			"infoboxes on: one for the worn glory, with its picture and its 4");
		ItemSlotTesting.fill(ItemSlotTesting.WORN, new int[] { -1, -1, -1 }, null);
		ItemSlotTesting.manager.onClientTick(5);
		check(boxes.isEmpty(), "and it goes when the glory comes off");

		// Kept per account: out and back in.
		ItemSlotTesting.client.ingame = false;
		ItemSlotTesting.manager.onClientTick(6);
		check(p.charges(ItemChargesPlugin.AMULET_OF_CHEMISTRY) == -1 && "".equals(p.account), "logged out: the counts go with the account");
		ItemSlotTesting.client.ingame = true;
		ItemSlotTesting.manager.onClientTick(7);
		check(p.charges(ItemChargesPlugin.AMULET_OF_CHEMISTRY) == 4 && p.charges(forging) == 139 && p.charges(binding) == 15,
			"back in: the same account's counts come back from its file");
		PluginManager.Entry entry = ItemSlotTesting.entry("item-charges");
		ItemSlotTesting.manager.setEnabled(entry, false);
		px = ItemSlotTesting.sidebar(ItemSlotTesting.INV_TAB);
		check(ItemSlotTesting.count(px, 190, 0, 0, 190, 261, 0xFFFFFF) == 0, "the plugin off: no counts");
	}
}
