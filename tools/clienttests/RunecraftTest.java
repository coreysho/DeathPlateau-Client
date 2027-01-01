/*
 * Headless test for the Runecraft plugin.
 *
 * WHAT THIS GUARDS. A rift marked with the wrong rune sends a player through it with a full pack of
 * essence for the wrong altar, and a pouch count that is one off has them leave the bank short. So
 * every id and line the plugin relies on is checked against ../DeathPlateau-Content, the pouches'
 * arithmetic against the content's own procs, the count the client keeps for itself against the
 * orders the content prints its lines in, and the marks are drawn by a real Client over a scene
 * built by hand.
 */
package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.SceneLoc;
import jagex2.client.plugin.event.MenuOptionClicked;

public class RunecraftTest {

	static void check(boolean ok, String what) {
		ItemSlotTesting.check(ok, what);
	}

	public static void main(String[] args) throws Exception {
		System.out.println("1. the content's ids and lines");
		content();
		System.out.println();
		System.out.println("2. what a pouch holds as it wears");
		arithmetic();
		System.out.println();
		System.out.println("3. Check's words");
		checkLines();
		System.out.println();
		System.out.println("4. the count kept here, when the server does not send it");
		counting();
		System.out.println();
		System.out.println("5. the settings and the colours");
		settings();
		System.out.println();
		System.out.println("6. in a client");
		inAClient();
		ItemSlotTesting.finish();
	}

	// ------------------------------------------------------------------ 1

	static void content() throws Exception {
		if (!ItemSlotTesting.haveContent()) {
			ItemSlotTesting.skip("no content repo, so the ids cannot be checked against it");
			return;
		}
		Map<String, Integer> locs = ItemSlotTesting.pack("loc.pack");
		String[] rifts = { "fire", "earth", "body", "cosmic", "nature", "chaos", "law", "death", "water", "soul", "air", "mind", "blood" };
		boolean ids = RunecraftData.RIFT_ID.length == rifts.length;
		for (int i = 0; ids && i < rifts.length; i++) {
			ids = Integer.valueOf(RunecraftData.RIFT_ID[i]).equals(locs.get("abyss_exit_to_" + rifts[i]));
		}
		check(ids, "the thirteen rifts are loc.pack's abyss_exit_to_* ids");
		String abyssLoc = ItemSlotTesting.read("scripts/areas/area_abyss/configs/abyss.loc");
		boolean names = true;
		for (int i = 0; i < rifts.length; i++) {
			int at = abyssLoc.indexOf("[abyss_exit_to_" + rifts[i] + "]\nname=" + RunecraftData.RIFT_RUNE[i] + " rift\n");
			names &= at >= 0;
		}
		check(names, "each rift's rune is the cache's name for it, \"Fire rift\" and the rest");
		boolean multis = true;
		for (int i = 0; i < RunecraftData.OBSTACLE_ID.length; i++) {
			multis &= Integer.valueOf(RunecraftData.OBSTACLE_ID[i]).equals(locs.get("rcu_outer_multi" + (i + 1)));
		}
		check(multis, "the twelve obstacles are rcu_outer_multi1..12");
		String[] ways = { "rcu_abyssal_barrier_teeth1", "rcu_abyssal_barrier_tendrils1", "rcu_abyssal_barrier_agility",
			"rcu_abyssal_barrier_boil1", "rcu_abyssal_barrier_eyes1", "rcu_blankmodel" };
		boolean waysOk = true;
		for (int i = 0; i < ways.length; i++) {
			waysOk &= Integer.valueOf(RunecraftData.PASSABLE_ID[i]).equals(locs.get(ways[i]));
			String block = abyssLoc.substring(abyssLoc.indexOf("[" + ways[i] + "]\n"));
			block = block.substring(0, block.indexOf("\n\n") < 0 ? block.length() : block.indexOf("\n\n"));
			waysOk &= block.contains("\nop1=" + RunecraftData.PASSABLE_OP[i] + "\n") || block.endsWith("\nop1=" + RunecraftData.PASSABLE_OP[i]);
		}
		check(waysOk, "the six forms that can be clicked through, and each one's op, are abyss.loc's");
		// Every form any obstacle can take that has an op must be in the table, or a way in goes unmarked.
		boolean allForms = true;
		StringBuilder missed = new StringBuilder();
		for (String row : abyssLoc.split("\n")) {
			if (!row.startsWith("multiloc=")) {
				continue;
			}
			String child = row.substring(row.indexOf(',') + 1).trim();
			String block = abyssLoc.substring(abyssLoc.indexOf("[" + child + "]\n"));
			int end = block.indexOf("\n\n");
			block = end < 0 ? block : block.substring(0, end);
			boolean hasOp = block.contains("\nop1=");
			boolean inTable = RunecraftData.passable(locs.get(child)) >= 0;
			if (hasOp != inTable) {
				allForms = false;
				missed.append(child).append(' ');
			}
		}
		check(allForms, "every obstacle form with an op is marked, and none without one" + (allForms ? "" : " (" + missed + ")"));
		String generator = ItemSlotTesting.read("scripts/_unpack/377/all.varbit");
		check(abyssLoc.contains("multivar=rcu_abyssal_generator") && generator.contains("[rcu_abyssal_generator]\nbasevar=abyssal_warp\n")
			&& ItemSlotTesting.read("scripts/_unpack/377/all.varp").contains("[abyssal_warp]\nscope=perm\ntransmit=yes\n"),
			"the obstacles turn on rcu_abyssal_generator, in abyssal_warp, which IS sent - so their forms can be read");

		Map<String, Integer> npcs = ItemSlotTesting.pack("npc.pack");
		check(Integer.valueOf(RunecraftData.DARK_MAGE).equals(npcs.get("rcu_zammy_mage2"))
			&& ItemSlotTesting.read("scripts/areas/area_abyss/configs/abyss.npc").contains("[rcu_zammy_mage2]\nname=Dark mage\n"),
			"the Dark mage is rcu_zammy_mage2");
		check(ItemSlotTesting.read("scripts/areas/area_abyss/scripts/rcu_zammy_mage2.rs2").contains("inv_changeslot(inv, rcu_pouch_giant_degrade, rcu_pouch_giant, 1);"),
			"and he is the one who mends a worn pouch");

		Map<String, Integer> objs = ItemSlotTesting.pack("obj.pack");
		String[] size = { "small", "medium", "large", "giant" };
		boolean pouches = true;
		for (int i = 0; i < 4; i++) {
			pouches &= Integer.valueOf(RunecraftData.POUCH[i]).equals(objs.get("rcu_pouch_" + size[i]));
			if (i > 0) {
				pouches &= Integer.valueOf(RunecraftData.POUCH_DEGRADED[i]).equals(objs.get("rcu_pouch_" + size[i] + "_degrade"));
			}
		}
		check(pouches && objs.get("rcu_pouch_small_degrade") == null, "the pouches and their worn forms are obj.pack's, and there is no worn small pouch");
		check(Integer.valueOf(RunecraftData.PURE_ESSENCE).equals(objs.get("blankrune_high"))
			&& Integer.valueOf(RunecraftData.RUNE_ESSENCE).equals(objs.get("blankrune")), "pure and rune essence are blankrune_high and blankrune");

		Map<String, Integer> varbits = ItemSlotTesting.pack("varbit.pack");
		Map<String, Integer> varps = ItemSlotTesting.pack("varp.pack");
		boolean bits = Integer.valueOf(RunecraftData.VARP_POUCHES).equals(varps.get("abyssal_pouches1"));
		String[] varpNames = { null, "rcu_pouch_degradation_med", "rcu_pouch_degradation_large", "rcu_pouch_degradation_giant" };
		int[][] range = { { 0, 2 }, { 3, 8 }, { 9, 17 }, { 18, 29 } };
		for (int i = 0; i < 4; i++) {
			bits &= Integer.valueOf(RunecraftData.COUNT_VARBIT[i]).equals(varbits.get(size[i] + "_essence_pouch"));
			bits &= generator.contains("[" + size[i] + "_essence_pouch]\nbasevar=abyssal_pouches1\nstartbit=" + range[i][0] + "\nendbit=" + range[i][1] + "\n");
			if (i > 0) {
				bits &= Integer.valueOf(RunecraftData.DEGRADE_VARP[i]).equals(varps.get(varpNames[i]));
			}
		}
		check(bits && RunecraftData.DEGRADE_VARP[0] == -1, "the four counts are abyssal_pouches1's bits, and the wear is three varps, none for the small pouch");

		String rs2 = ItemSlotTesting.read("scripts/skill_runecraft/scripts/rcu_essence_pouches.rs2");
		String constant = ItemSlotTesting.read("scripts/skill_runecraft/configs/rcu_essence_pouches.constant");
		String[][] lines = { { "rcu_message_pouch_fill_no_essence", RunecraftData.NO_ESSENCE }, { "rcu_message_pouch_full", RunecraftData.ALREADY_FULL },
			{ "rcu_message_pouch_fill_all", RunecraftData.NOW_FULL }, { "rcu_message_pouch_empty", RunecraftData.EMPTY_ALREADY },
			{ "rcu_message_pouch_empty_all", RunecraftData.EMPTIED }, { "rcu_message_pouch_empty_inv_full", RunecraftData.NO_ROOM },
			{ "rcu_message_pouch_decay", RunecraftData.DECAYED }, { "rcu_message_pouch_destroy", RunecraftData.DESTROYED },
			{ "rcu_message_pouch_incompatible_ess_normal", RunecraftData.WRONG_NORMAL }, { "rcu_message_pouch_incompatible_ess_high", RunecraftData.WRONG_PURE } };
		boolean words = true;
		for (String[] l : lines) {
			words &= constant.contains("^" + l[0] + " = " + l[1] + "\n");
		}
		check(words, "the ten pouch lines are rcu_essence_pouches.constant's, word for word");
		check(rs2.contains("mes(\"There is no essence in this pouch.\");") && rs2.contains("case 1 : $text = append($text, \"one \");")
			&& rs2.contains("case 12 : $text = append($text, \"twelve \");"), "Check's line is built from words, and a count of one says \"one\"");
		colossalContent(objs, varbits, varps);
		check(rs2.contains("mes(\"You need level 25 Runecraft to fill a medium pouch.\");") && EssencePouches.isLevelLine("You need level 25 Runecraft to fill a medium pouch."),
			"the level lines are the content's");
		boolean caps = true;
		for (int i = 0; i < 4; i++) {
			caps &= constant.contains("^rcu_pouch_max_capacity_" + size[i] + " = " + RunecraftData.MAX_FILL[i] + "\n");
		}
		check(caps, "the full sizes are ^rcu_pouch_max_capacity_*: 3, 6, 9, 12");
		String[] procs = { null, "rcu_pouch_degradation_med", "rcu_pouch_degradation_large", "rcu_pouch_degradation_giant" };
		boolean wear = true;
		for (int p = 1; p < 4; p++) {
			for (int i = 0; i < RunecraftData.DEGRADE_AT[p].length; i++) {
				wear &= rs2.contains("if (%" + procs[p] + " >= " + RunecraftData.DEGRADE_AT[p][i] + ") return (" + RunecraftData.DEGRADE_TO[p][i] + ");");
			}
		}
		check(wear, "every step of the wear tables is a line of ~rcu_pouch_capacity_*");
		check(rs2.contains("%rcu_pouch_degradation_giant = calc(%rcu_pouch_degradation_giant + randominc(3));"),
			"each essence adds randominc(3) of wear, which the fills are worked out from");
		check(rs2.contains("[opheld1,rcu_pouch_small] @rcu_pouch_fill_small;") && rs2.contains("[opheld2,rcu_pouch_small] @rcu_pouch_empty_small;")
			&& rs2.contains("[opheld3,rcu_pouch_small] @rcu_pouch_check_essence"), "Fill, Empty and Check are ops 1, 2 and 3");

		// The client's own action ids for those three ops, as useMenuOption sends them.
		String client = new String(java.nio.file.Files.readAllBytes(new java.io.File(ItemSlotTesting.root(),
			"src/main/java/jagex2/client/Client.java").toPath()), "UTF-8").replace("\r", "");
		check(client.contains("if (var5 == " + RunecraftData.ACTION_FILL + ") {\n\t\t\t// OPHELD1")
			|| opheld(client, RunecraftData.ACTION_FILL, "OPHELD1"), "action " + RunecraftData.ACTION_FILL + " is the client's OPHELD1");
		check(opheld(client, RunecraftData.ACTION_EMPTY, "OPHELD2"), "action " + RunecraftData.ACTION_EMPTY + " is OPHELD2");
		check(opheld(client, RunecraftData.ACTION_CHECK, "OPHELD3"), "action " + RunecraftData.ACTION_CHECK + " is OPHELD3");
	}

	static void colossalContent(Map<String, Integer> objs, Map<String, Integer> varbits, Map<String, Integer> varps) throws Exception {
		check(Integer.valueOf(RunecraftData.COLOSSAL).equals(objs.get("rcu_pouch_colossal"))
			&& Integer.valueOf(RunecraftData.COLOSSAL_DEGRADED).equals(objs.get("rcu_pouch_colossal_degrade")), "the colossal pouch and its worn form are obj.pack's");
		check(Integer.valueOf(RunecraftData.COLOSSAL_VARP).equals(varps.get("rcu_colossal_pouch"))
			&& Integer.valueOf(RunecraftData.COLOSSAL_COUNT_VARBIT).equals(varbits.get("colossal_essence_pouch"))
			&& Integer.valueOf(RunecraftData.COLOSSAL_WEAR_VARBIT).equals(varbits.get("rcu_pouch_degradation_colossal"))
			&& ItemSlotTesting.read("scripts/skill_runecraft/configs/colossal_pouch.varp").contains("[rcu_colossal_pouch]\nscope=perm\ntransmit=yes"),
			"what is in it and its wear are bits of rcu_colossal_pouch, which is sent");
		String rs2 = ItemSlotTesting.read("scripts/skill_runecraft/scripts/colossal_pouch.rs2");
		String constant = ItemSlotTesting.read("scripts/skill_runecraft/configs/colossal_pouch.constant");
		boolean sizes = rs2.contains("return (" + RunecraftData.COLOSSAL_SIZE[3] + ");") && rs2.contains("def_int $level = stat_base(runecraft);");
		for (int i = 0; i < 3; i++) {
			sizes &= rs2.contains("if ($level >= " + RunecraftData.COLOSSAL_LEVEL[i] + ") return (" + RunecraftData.COLOSSAL_SIZE[i] + ");");
		}
		check(sizes, "it holds 40, 27, 16 or 8 by the unboosted Runecraft level, as ~rcu_pouch_max_colossal");
		int last = RunecraftData.COLOSSAL_AT.length - 1;
		boolean steps = constant.contains("^colossal_pouch_destroyed = " + RunecraftData.COLOSSAL_AT[0] + "\n") && RunecraftData.COLOSSAL_TO[0] == 0
			&& constant.contains("^colossal_pouch_degraded = " + RunecraftData.COLOSSAL_AT[last])
			&& rs2.contains("if ($wear >= ^colossal_pouch_degraded) $of_forty = " + RunecraftData.COLOSSAL_TO[last] + ";")
			&& rs2.contains("calc((~rcu_pouch_max_colossal * $of_forty + 39) / 40)")
			&& rs2.contains("calc(%rcu_pouch_degradation_colossal + $fill)");
		for (int i = 1; i < last; i++) {
			steps &= rs2.contains("if ($wear >= " + RunecraftData.COLOSSAL_AT[i] + ") $of_forty = " + RunecraftData.COLOSSAL_TO[i] + ";");
		}
		check(steps, "every step of its wear is a line of ~rcu_pouch_capacity_colossal, and an essence is one wear");
		check(ItemSlotTesting.read("scripts/areas/area_abyss/scripts/rcu_zammy_mage2.rs2").contains("rcu_pouch_repair_colossal"), "and the Dark mage mends it");
	}

	/** Whether the client's `if (var5 == action) {` is followed, within a few lines, by the packet's comment. */
	static boolean opheld(String client, int action, String packet) {
		int at = client.indexOf("if (var5 == " + action + ") {");
		while (at >= 0) {
			String after = client.substring(at, Math.min(client.length(), at + 400));
			int cut = after.indexOf("if (var5 ==", 5);
			if ((cut < 0 ? after : after.substring(0, cut)).contains("// " + packet + "\n")) {
				return true;
			}
			at = client.indexOf("if (var5 == " + action + ") {", at + 1);
		}
		return false;
	}

	// ------------------------------------------------------------------ 2

	static void arithmetic() {
		check(EssencePouches.capacity(RunecraftData.SMALL, 5000) == 3, "a small pouch always holds 3");
		check(EssencePouches.capacity(RunecraftData.MEDIUM, 0) == 6 && EssencePouches.capacity(RunecraftData.MEDIUM, 399) == 6
			&& EssencePouches.capacity(RunecraftData.MEDIUM, 400) == 3 && EssencePouches.capacity(RunecraftData.MEDIUM, 800) == 0,
			"a medium pouch: 6, then 3 from 400 wear, then nothing from 800");
		check(EssencePouches.capacity(RunecraftData.GIANT, 199) == 12 && EssencePouches.capacity(RunecraftData.GIANT, 200) == 9
			&& EssencePouches.capacity(RunecraftData.GIANT, 650) == 6 && EssencePouches.capacity(RunecraftData.GIANT, 1199) == 3,
			"a giant pouch steps down 12, 9 ... 3 as the content's proc does");
		check(EssencePouches.capacity(RunecraftData.LARGE, 600) == 5 && EssencePouches.capacity(RunecraftData.LARGE, 599) == 7,
			"a large pouch at 600 holds 5, at 599 still 7");
		// Giant at 0: 200 wear to the first step, at 1.5 a piece that is 134 essence, over 12 a fill: 12 fills.
		check(EssencePouches.fillsLeft(RunecraftData.GIANT, 0) == 12, "a new giant pouch: 12 fills before it first wears (" + EssencePouches.fillsLeft(RunecraftData.GIANT, 0) + ")");
		// Medium at 390: 10 wear, 7 essence, a fill of 6: 2 fills.
		check(EssencePouches.fillsLeft(RunecraftData.MEDIUM, 390) == 2, "a medium pouch 10 short of 400: 2 fills (" + EssencePouches.fillsLeft(RunecraftData.MEDIUM, 390) + ")");
		// Medium at 400: holds 3 now; 400 to go is 267 essence: 89 fills of 3.
		check(EssencePouches.fillsLeft(RunecraftData.MEDIUM, 400) == 89, "a medium pouch AT a step counts to the next one, at what it holds now (" + EssencePouches.fillsLeft(RunecraftData.MEDIUM, 400) + ")");
		check(EssencePouches.fillsLeft(RunecraftData.SMALL, 0) == -1, "a small pouch never wears, so it has no fills to show");
		check(EssencePouches.fillsLeft(RunecraftData.MEDIUM, 800) == -1, "nor does a pouch with nothing left to hold");
		check("runecraft".equals(jagex2.client.Stats.field1504[RunecraftData.SKILL]), "the level read is Runecraft's");
		check(EssencePouches.colossalCapacity(99, 0) == 40 && EssencePouches.colossalCapacity(85, 319) == 40 && EssencePouches.colossalCapacity(84, 0) == 27
			&& EssencePouches.colossalCapacity(74, 0) == 16 && EssencePouches.colossalCapacity(49, 0) == 8, "a colossal pouch holds 40, 27, 16 or 8 by level");
		check(EssencePouches.colossalCapacity(85, 320) == 35 && EssencePouches.colossalCapacity(75, 320) == 24 && EssencePouches.colossalCapacity(85, 1019) == 5
			&& EssencePouches.colossalCapacity(85, 1020) == 0, "and less as it wears: 35 from 320, the smaller sizes in proportion and rounded up, nothing at 1020");
		// Old School gives 40, 20, 11 and 8 for a new one; the last part of a fill counts as one here, so 12.
		check(EssencePouches.colossalFills(25, 0) == 40 && EssencePouches.colossalFills(50, 0) == 20 && EssencePouches.colossalFills(75, 0) == 12
			&& EssencePouches.colossalFills(85, 0) == 8 && EssencePouches.colossalFills(85, 1020) == -1, "a new one: 40, 20, 12 and 8 fills before it first wears");
	}

	// ------------------------------------------------------------------ 3

	static void checkLines() {
		check(EssencePouches.checked("There are six pure essences in this pouch.") == 6, "\"six pure essences\" is 6");
		check(EssencePouches.checked("There are twelve normal essences in this pouch.") == 12, "\"twelve normal essences\" is 12");
		check(EssencePouches.checked("There are two essences in this pouch.") == 2, "with no kind said, still 2");
		check(EssencePouches.checked("There is one pure essence in this pouch.") == 1, "\"There is one\" is 1");
		check(EssencePouches.checked("There is many pure essence in this pouch.") == 1, "\"There is many\", an older server's one, is 1 too");
		check(EssencePouches.checked("There is no essence in this pouch.") == -1, "the empty line is not a count (it is its own line)");
		check(EssencePouches.checked("There are six pure essences in this bag.") == -1, "nor is a line about something else");
	}

	// ------------------------------------------------------------------ 4

	/** One server cycle: the clicks, then the bag and the lines, and then quiet until it settles. */
	static void cycle(EssencePouches p, int essence, String... lines) {
		for (String l : lines) {
			p.line(l);
		}
		for (int i = 0; i <= EssencePouches.QUIET_FRAMES + 1; i++) {
			p.frame(essence);
		}
	}

	static void counting() {
		int small = RunecraftData.POUCH[0], medium = RunecraftData.POUCH[1], large = RunecraftData.POUCH[2], giant = RunecraftData.POUCH[3];
		EssencePouches p = new EssencePouches();
		cycle(p, 28);
		check(p.count[1] == -1 && p.pending.isEmpty(), "nothing clicked: nothing known");
		p.clicked(medium, EssencePouches.CHECK);
		cycle(p, 28, "There is no essence in this pouch.");
		check(p.count[1] == 0, "Check on an empty medium pouch: 0");
		p.clicked(giant, EssencePouches.CHECK);
		cycle(p, 28, "There are three pure essences in this pouch.");
		check(p.count[3] == 3, "Check on the giant: 3");
		p.clicked(medium, EssencePouches.FILL);
		cycle(p, 22, RunecraftData.NOW_FULL);
		check(p.count[1] == 6, "a fill of six into the medium: 6, full (" + p.count[1] + ")");
		p.clicked(giant, EssencePouches.FILL);
		cycle(p, 17);
		check(p.count[3] == 8, "five more into the giant, which says nothing when it is not full: 8 (" + p.count[3] + ")");

		// Three fills on one tick: the server runs them in order and the bag drops by their sum.
		p.clicked(small, EssencePouches.CHECK);
		cycle(p, 17, "There is no essence in this pouch.");
		p.clicked(small, EssencePouches.FILL);
		p.clicked(medium, EssencePouches.FILL);
		p.clicked(giant, EssencePouches.FILL);
		cycle(p, 10, RunecraftData.NOW_FULL, RunecraftData.ALREADY_FULL, RunecraftData.NOW_FULL);
		check(p.count[0] == 3 && p.count[1] == 6 && p.count[3] == 12,
			"three fills in one cycle: the small one full (3), the medium already full (6), the giant topped up (12) (" + p.count[0] + "," + p.count[1] + "," + p.count[3] + ")");
		check(p.pending.isEmpty(), "and all three are settled");

		// Emptying.
		p.clicked(giant, EssencePouches.EMPTY);
		cycle(p, 22, RunecraftData.EMPTIED);
		check(p.count[3] == 0, "the giant emptied: 0");
		p.clicked(medium, EssencePouches.EMPTY);
		cycle(p, 26);
		check(p.count[1] == 2, "the medium emptied into four free slots, so 2 left in it, and the content says nothing (" + p.count[1] + ")");
		p.clicked(medium, EssencePouches.EMPTY);
		cycle(p, 26, RunecraftData.NO_ROOM);
		check(p.count[1] == 2, "a full bag: nothing moves");

		// A line can land a frame before the essence it explains, or after it.
		p.clicked(giant, EssencePouches.FILL);
		p.line(RunecraftData.NOW_FULL);
		p.frame(26);
		p.frame(14);
		cycle(p, 14);
		check(p.count[3] == 12, "a line a frame ahead of the bag still settles to 12, not 24 (" + p.count[3] + ")");

		// Two fills in one cycle with the bag running out: the first takes its room, the second the rest.
		EssencePouches q = new EssencePouches();
		cycle(q, 10);
		q.clicked(medium, EssencePouches.CHECK);
		q.clicked(giant, EssencePouches.CHECK);
		cycle(q, 10, RunecraftData.EMPTY_ALREADY, RunecraftData.EMPTY_ALREADY);
		q.clicked(medium, EssencePouches.FILL);
		q.clicked(giant, EssencePouches.FILL);
		cycle(q, 0, RunecraftData.NOW_FULL);
		check(q.count[1] == 6 && q.count[3] == 4, "ten essence into an empty medium and giant: the medium takes its six, the giant the four left (" + q.count[1] + "," + q.count[3] + ")");
		// And the bag empty for the second: it says so, and the line can come a frame ahead of the essence.
		q.clicked(medium, EssencePouches.EMPTY);
		cycle(q, 6, RunecraftData.EMPTIED);
		q.clicked(medium, EssencePouches.FILL);
		q.clicked(giant, EssencePouches.FILL);
		q.line(RunecraftData.NO_ESSENCE);
		q.frame(6);
		q.frame(3);
		cycle(q, 3);
		check(q.count[1] == 3 && q.count[3] == 4,
			"three essence and two fills, the second told there is none a frame before the bag moves: the medium has the three, the giant still 4 (" + q.count[1] + "," + q.count[3] + ")");

		// Essence that moves with no pouch clicked is somebody else's business.
		cycle(p, 0);
		check(p.count[3] == 12 && p.count[1] == 2, "essence banked with no pouch clicked leaves the counts alone");

		// Wear: the content keeps only what that fill put in, and the new size is not said.
		EssencePouches w = new EssencePouches();
		cycle(w, 28);
		w.clicked(giant, EssencePouches.CHECK);
		cycle(w, 28, "There are three pure essences in this pouch.");
		w.clicked(giant, EssencePouches.FILL);
		cycle(w, 19, RunecraftData.DECAYED, RunecraftData.NOW_FULL);
		check(w.count[3] == 9, "it decays on this fill: 9, what this fill put in, as the content sets it (" + w.count[3] + ")");
		check(w.wornCapacity[3] == 9, "and since it then says it is full, a worn giant pouch holds 9");
		w.clicked(RunecraftData.POUCH_DEGRADED[3], EssencePouches.EMPTY);
		cycle(w, 28, RunecraftData.EMPTIED);
		w.clicked(RunecraftData.POUCH_DEGRADED[3], EssencePouches.FILL);
		cycle(w, 19, RunecraftData.NOW_FULL);
		check(w.count[3] == 9 && w.wornCapacity[3] == 9, "the worn pouch filled again: 9, not the 12 a new one holds");
		w.clicked(RunecraftData.POUCH_DEGRADED[2], EssencePouches.FILL);
		cycle(w, 19, RunecraftData.DESTROYED);
		check(w.count[2] == 0, "a pouch that falls apart holds nothing");

		w.clicked(medium, EssencePouches.FILL);
		cycle(w, 19, RunecraftData.NO_ESSENCE);
		check(w.pending.isEmpty(), "a fill with no essence is answered and forgotten");
		w.clicked(medium, EssencePouches.FILL);
		for (int i = 0; i < EssencePouches.GIVE_UP_FRAMES + 2; i++) {
			w.frame(19);
		}
		check(w.pending.isEmpty(), "a click the server never answers is given up on");

		// The file.
		EssencePouches saved = new EssencePouches();
		saved.load(p.save());
		check(java.util.Arrays.equals(saved.count, p.count) && java.util.Arrays.equals(saved.wornCapacity, p.wornCapacity),
			"the counts survive the file (" + p.save().replace("\n", " ") + ")");
		EssencePouches garbled = new EssencePouches();
		garbled.load("count=3,banana,99,4\n");
		check(garbled.count[0] == 3 && garbled.count[1] == -1 && garbled.count[2] == 9 && garbled.count[3] == 4,
			"a garbled count goes back to \"?\" and one past the pouch's size is cut to it");
		String file = RunecraftPlugin.fileFor("Zezima");
		check(file.startsWith("pouches-") && !file.toLowerCase().contains("zezima") && file.equals(RunecraftPlugin.fileFor(" zezima"))
			&& !file.equals(RunecraftPlugin.fileFor("Zezima2")), "one file per account, named by a hash (" + file + ")");
	}

	// ------------------------------------------------------------------ 5

	static void settings() throws Exception {
		RunecraftPlugin p = new RunecraftPlugin();
		check(p.showPouch && p.pouchDegrade && p.showRifts && p.showClickBox && p.hightlightDarkMage && p.degradingNotification && p.showObstacles,
			"RuneLite's defaults: everything on");
		PluginDescriptor d = RunecraftPlugin.class.getAnnotation(PluginDescriptor.class);
		check(d != null && !d.enabledByDefault() && d.apiLevel() == 17, "the plugin starts switched off and needs API 17 (isVarpSent)");

		// Each rift's switch is its own, and only its own.
		boolean every = true;
		StringBuilder wrong = new StringBuilder();
		for (int s = 0; s < RunecraftData.SWITCH_KEYS.length; s++) {
			RunecraftPlugin q = new RunecraftPlugin();
			for (String key : RunecraftData.SWITCH_KEYS) {
				RunecraftPlugin.class.getField(key).setBoolean(q, false);
			}
			RunecraftPlugin.class.getField(RunecraftData.SWITCH_KEYS[s]).setBoolean(q, true);
			for (int r = 0; r < RunecraftData.RIFT_ID.length; r++) {
				boolean mine = RunecraftData.SWITCH_KEYS[s].equals("show" + RunecraftData.RIFT_RUNE[r]);
				if (q.riftWanted(r) != mine) {
					every = false;
					wrong.append(RunecraftData.SWITCH_KEYS[s]).append("/").append(RunecraftData.RIFT_RUNE[r]).append(' ');
				}
			}
		}
		check(every, "each of the thirteen rift switches turns on its own rift and no other" + (every ? "" : " (" + wrong + ")"));

		List<SceneLoc> two = new ArrayList<SceneLoc>();
		two.add(new SceneLoc(RunecraftData.RIFT_ID[10], 10, 10, 0, SceneLoc.LAYER_WALL_DECOR, 0, 2, 1)); // air
		two.add(new SceneLoc(RunecraftData.RIFT_ID[12], 20, 10, 0, SceneLoc.LAYER_WALL_DECOR, 0, 2, 1)); // blood
		p.showObstacles = false;
		List<RunecraftPlugin.Mark> marks = p.marks(two);
		check(marks.size() == 2 && "Air".equals(marks.get(0).label) && "Blood".equals(marks.get(1).label) && marks.get(0).box
			&& marks.get(0).colour == 0xFF00FF, "two rifts: marked in magenta, with a box, named Air and Blood");
		p.showBlood = false;
		check(p.marks(two).size() == 1, "the blood rift's switch off: only the air rift");
		p.showClickBox = false;
		check(!p.marks(two).get(0).box, "the click box off: the name and no box");
		p.showRifts = false;
		check(p.marks(two).isEmpty(), "\"Show rifts in abyss\" off: nothing at all, as RuneLite");

		check(RunecraftPlugin.countColour(3, 6) == RunecraftPlugin.YELLOW, "a pouch part full: yellow");
		check(RunecraftPlugin.countColour(6, 6) == RunecraftPlugin.CYAN && RunecraftPlugin.countColour(0, 6) == RunecraftPlugin.CYAN, "full or empty: cyan");
		check(RunecraftPlugin.countColour(-1, 6) == RunecraftPlugin.YELLOW, "\"?\": yellow");
		check(RunecraftPlugin.fillsColour(5, true) == RunecraftPlugin.RED && RunecraftPlugin.fillsColour(1, false) == RunecraftPlugin.YELLOW
			&& RunecraftPlugin.fillsColour(2, false) == RunecraftPlugin.CYAN, "fills: red on a worn pouch, yellow at one, cyan otherwise");
		check(RunecraftPlugin.kindOf(RunecraftData.ACTION_FILL) == EssencePouches.FILL && RunecraftPlugin.kindOf(RunecraftData.ACTION_EMPTY) == EssencePouches.EMPTY
			&& RunecraftPlugin.kindOf(RunecraftData.ACTION_CHECK) == EssencePouches.CHECK && RunecraftPlugin.kindOf(227) == 0,
			"the three bag ops are Fill, Empty and Check; the fourth is none of them");
	}

	// ------------------------------------------------------------------ 6

	/** The bag's second slot holds the colossal pouch for a moment, and then the medium one again. */
	static void colossalOnScreen(RunecraftPlugin p) throws Exception {
		int was = ItemSlotTesting.client.skillBaseLevel[RunecraftData.SKILL];
		int small = RunecraftData.POUCH[0], medium = RunecraftData.POUCH[1], giant = RunecraftData.POUCH[3], wornLarge = RunecraftData.POUCH_DEGRADED[2];
		int[] bag = { small, medium, giant, wornLarge, RunecraftData.PURE_ESSENCE };
		int[] with = { small, RunecraftData.COLOSSAL, giant, RunecraftData.COLOSSAL_DEGRADED, RunecraftData.PURE_ESSENCE };
		ItemSlotTesting.objTable(new int[] { small, medium, giant, wornLarge, RunecraftData.PURE_ESSENCE, RunecraftData.COLOSSAL, RunecraftData.COLOSSAL_DEGRADED });
		ItemSlotTesting.client.skillBaseLevel[RunecraftData.SKILL] = 85;
		SceneTesting.varbit(RunecraftData.COLOSSAL_COUNT_VARBIT, RunecraftData.COLOSSAL_VARP, 0, 5);
		SceneTesting.varbit(RunecraftData.COLOSSAL_WEAR_VARBIT, RunecraftData.COLOSSAL_VARP, 8, 18);
		ItemSlotTesting.fill(ItemSlotTesting.BAG, with, null);
		check(p.colossalEssence() == -1 && p.colossalFills() == -1, "a colossal pouch the server has said nothing of: \"?\" and no fills");
		ItemSlotTesting.sendVarp(RunecraftData.COLOSSAL_VARP, 27 | 1 << 6 | 300 << 8);
		check(p.colossalEssence() == 27 && p.colossalLimit() == 40 && p.colossalFills() == 1, "sent: 27 in it of 40, and one fill before it wears");
		int[] px = ItemSlotTesting.sidebar(ItemSlotTesting.INV_TAB);
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(1), ItemSlotTesting.bagY(1), 20, 18, RunecraftPlugin.YELLOW) > 2,
			"27 of 40 on the colossal pouch in yellow");
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(3), ItemSlotTesting.bagY(3) + 18, 20, 16, RunecraftPlugin.RED) > 2,
			"and its worn form's fills in red");
		ItemSlotTesting.fill(ItemSlotTesting.BAG, new int[] { RunecraftData.COLOSSAL }, null);
		boolean fresh = p.carryingWornPouch();
		ItemSlotTesting.fill(ItemSlotTesting.BAG, new int[] { RunecraftData.COLOSSAL_DEGRADED }, null);
		check(!fresh && p.carryingWornPouch(), "a worn colossal pouch has the Dark mage marked, and a new one does not");
		ItemSlotTesting.client.skillBaseLevel[RunecraftData.SKILL] = was;
		ItemSlotTesting.fill(ItemSlotTesting.BAG, bag, null);
	}

	static void inAClient() throws Exception {
		if (!ItemSlotTesting.setUp("runecraft")) {
			return;
		}
		check(ItemSlotTesting.entry("runecraft") != null, "the plugin is built in");
		RunecraftPlugin p = (RunecraftPlugin) ItemSlotTesting.plugin("runecraft");
		check("Tester".equals(p.account), "it knows whose pouches these are once a name is known");
		SceneTesting.build();
		int small = RunecraftData.POUCH[0], medium = RunecraftData.POUCH[1], giant = RunecraftData.POUCH[3], wornLarge = RunecraftData.POUCH_DEGRADED[2];
		ItemSlotTesting.objTable(new int[] { small, medium, giant, wornLarge, RunecraftData.PURE_ESSENCE });
		ItemSlotTesting.fill(ItemSlotTesting.BAG, new int[] { small, medium, giant, wornLarge, RunecraftData.PURE_ESSENCE }, null);
		int[] px = ItemSlotTesting.sidebar(ItemSlotTesting.INV_TAB);
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(0), ItemSlotTesting.bagY(0), 20, 18, RunecraftPlugin.YELLOW) > 2,
			"with nothing sent and nothing seen, a pouch says \"?\" in yellow at its top left");

		// The server sends the pouch varps: the counts and the wear are its own.
		for (int i = 0; i < 4; i++) {
			int[] range = { 0, 3, 9, 18 };
			int[] top = { 2, 8, 17, 29 };
			SceneTesting.varbit(RunecraftData.COUNT_VARBIT[i], RunecraftData.VARP_POUCHES, range[i], top[i]);
		}
		ItemSlotTesting.sendVarp(RunecraftData.VARP_POUCHES, 3 | 2 << 3 | 0 << 9 | 12 << 18);
		ItemSlotTesting.sendVarp(RunecraftData.DEGRADE_VARP[1], 390);
		ItemSlotTesting.sendVarp(RunecraftData.DEGRADE_VARP[2], 650);
		check(p.essenceIn(0) == 3 && p.essenceIn(1) == 2 && p.essenceIn(3) == 12, "the varp sent: the counts are its bits (3, 2, 12)");
		check(p.limitOf(1, false) == 6 && p.limitOf(2, true) == 5, "and the sizes come from the wear sent (medium 6, the worn large 5)");
		check(p.fillsOf(1) == 2 && p.fillsOf(0) == -1, "the medium has 2 fills left; the small pouch shows none");
		check(p.fillsOf(3) == -1, "the giant's wear is not sent, so it shows no fills rather than a guess");
		px = ItemSlotTesting.sidebar(ItemSlotTesting.INV_TAB);
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(0), ItemSlotTesting.bagY(0), 20, 18, RunecraftPlugin.CYAN) > 2,
			"the small pouch, full at 3: cyan");
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(1), ItemSlotTesting.bagY(1), 20, 18, RunecraftPlugin.YELLOW) > 2,
			"the medium, 2 of 6: yellow");
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(1), ItemSlotTesting.bagY(1) + 18, 20, 16, RunecraftPlugin.CYAN) > 2,
			"and its 2 fills under the count, in cyan");
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(3), ItemSlotTesting.bagY(3) + 18, 20, 16, RunecraftPlugin.RED) > 2,
			"the worn large pouch's fills in red");
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(4), ItemSlotTesting.bagY(4), 34, 34, RunecraftPlugin.YELLOW) == 0
			&& ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(4), ItemSlotTesting.bagY(4), 34, 34, RunecraftPlugin.CYAN) == 0,
			"nothing on the essence itself");
		colossalOnScreen(p);
		p.showPouch = false;
		px = ItemSlotTesting.sidebar(ItemSlotTesting.INV_TAB);
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(0), ItemSlotTesting.bagY(0), 20, 18, RunecraftPlugin.CYAN) == 0,
			"\"Show pouch count\" off: no count");
		p.showPouch = true;
		p.pouchDegrade = false;
		px = ItemSlotTesting.sidebar(ItemSlotTesting.INV_TAB);
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(3), ItemSlotTesting.bagY(3) + 18, 20, 16, RunecraftPlugin.RED) == 0,
			"\"Show pouch fills\" off: no fills");
		p.pouchDegrade = true;
		java.util.Arrays.fill(ItemSlotTesting.client.varpSent, false);
		check(p.essenceIn(3) == -1, "nothing sent again: back to the count kept here");

		// The clicks reach the count through the manager's menu event.
		ItemSlotTesting.manager.onMenuOptionClicked("Check", RunecraftData.ACTION_CHECK, giant, 2, ItemSlotTesting.BAG,
			new MenuOptionClicked.Target(MenuOptionClicked.Target.NONE, -1, 0, -1, -1));
		ItemSlotTesting.manager.onChatMessage("", "There are eight pure essences in this pouch.", 0);
		for (int i = 0; i < EssencePouches.QUIET_FRAMES + 2; i++) {
			ItemSlotTesting.manager.onClientTick(10 + i);
		}
		check(p.essenceIn(3) == 8, "Check clicked on the giant, its line said, quiet: 8 (" + p.essenceIn(3) + ")");
		ItemSlotTesting.manager.onChatMessage("Somebody", "There are two pure essences in this pouch.", 2);
		ItemSlotTesting.manager.onMenuOptionClicked("Check", RunecraftData.ACTION_CHECK, giant, 2, ItemSlotTesting.BAG, null);
		for (int i = 0; i < EssencePouches.QUIET_FRAMES + 2; i++) {
			ItemSlotTesting.manager.onClientTick(30 + i);
		}
		check(p.essenceIn(3) == 8, "a player typing Check's words in public chat changes nothing");

		// Notified when a pouch wears.
		p.lastNotified = null;
		ItemSlotTesting.manager.onChatMessage("", RunecraftData.DECAYED, 0);
		check(RunecraftData.DEGRADE_NOTICE.equals(p.lastNotified), "the content's decay line: RuneLite's \"Your rune pouch has decayed.\"");
		p.lastNotified = null;
		p.degradingNotification = false;
		ItemSlotTesting.manager.onChatMessage("", RunecraftData.DECAYED, 0);
		check(p.lastNotified == null, "not with the notification off");
		p.degradingNotification = true;

		// The scene: two rifts, an obstacle and the Dark mage.
		int air = RunecraftData.RIFT_ID[10];
		int nature = RunecraftData.RIFT_ID[4];
		int multi = RunecraftData.OBSTACLE_ID[0];
		int generator = 625;
		int warp = 491;
		SceneTesting.locType(air, 2, 1, -1, null);
		SceneTesting.locType(nature, 2, 1, -1, null);
		// rcu_outer_multi1's forms, as abyss.loc lists them: 0 the blockage, 1 the rock, 6 the passage.
		int[] forms = { 7156, 7158, 7161, 7165, 7168, 7164, 7154, 7164, 7168, 7165, 7161, 7158, 7159, 7160, 7162, 7163, 7166, 7167, 7169, 7170 };
		SceneTesting.locType(multi, 3, 2, generator, forms);
		SceneTesting.varbit(generator, warp, 18, 29);
		SceneTesting.putLoc(SceneLoc.LAYER_WALL_DECOR, 52, 47, air, 0);
		SceneTesting.putLoc(SceneLoc.LAYER_WALL_DECOR, 55, 50, nature, 0);
		SceneTesting.putLoc(SceneLoc.LAYER_SCENERY, 49, 46, multi, 0);
		ItemSlotTesting.sendVarp(warp, 1 << 18);
		ItemSlotTesting.manager.onGameTick();
		check(p.found() != null && p.found().size() == 3, "the scan finds both rifts and the obstacle (" + (p.found() == null ? "none" : p.found().size()) + ")");
		SceneTesting.frame();
		check(SceneTesting.countNear(52, 47, 50, RunecraftPlugin.RIFT_COLOUR) > 20 && SceneTesting.countNear(55, 50, 50, RunecraftPlugin.RIFT_COLOUR) > 20,
			"both rifts are boxed in magenta (" + SceneTesting.countNear(52, 47, 50, RunecraftPlugin.RIFT_COLOUR) + ", " + SceneTesting.countNear(55, 50, 50, RunecraftPlugin.RIFT_COLOUR) + " of " + SceneTesting.count(RunecraftPlugin.RIFT_COLOUR) + ")");
		int amber = jagex2.client.plugin.PluginConfig.parseColour(p.obstacleColour);
		check(SceneTesting.countNear(50, 46, 60, amber) > 20, "the obstacle, a rock to Mine right now, is marked");
		java.util.TreeSet<String> labels = new java.util.TreeSet<String>();
		for (RunecraftPlugin.Mark m : p.marks(p.found())) {
			labels.add(m.label);
		}
		check(labels.toString().equals("[Air, Mine, Nature]"), "labelled Air, Mine and Nature (" + labels + ")");
		ItemSlotTesting.sendVarp(warp, 0);
		SceneTesting.frame();
		check(SceneTesting.count(amber) == 0, "the generator turned to 0, where multi1 is a blockage: no mark on a way that is shut");
		ItemSlotTesting.sendVarp(warp, 6 << 18 | 1);
		SceneTesting.frame();
		check(SceneTesting.count(amber) > 20, "turned to 6, a passage: marked again (other bits of abyssal_warp do not get in the way)");
		p.showObstacles = false;
		SceneTesting.frame();
		check(SceneTesting.count(amber) == 0, "\"Show abyss obstacles\" off: no obstacle mark");
		p.showNature = false;
		SceneTesting.frame();
		check(SceneTesting.countNear(55, 50, 50, RunecraftPlugin.RIFT_COLOUR) == 0 && SceneTesting.countNear(52, 47, 50, RunecraftPlugin.RIFT_COLOUR) > 20,
			"the nature rift's switch off: its box goes, the air rift's stays");

		// The Dark mage: marked only while a worn pouch is in the bag, as RuneLite's.
		List<jagex2.client.plugin.Actor> npcs = new ArrayList<jagex2.client.plugin.Actor>();
		npcs.add(new jagex2.client.plugin.Actor("Abyssal leech", 41, 2263, 40 * 128 + 64, 40 * 128 + 64, 1, false));
		npcs.add(new jagex2.client.plugin.Actor("Dark mage", 0, RunecraftData.DARK_MAGE, 51 * 128 + 64, 50 * 128 + 64, 1, false));
		check(RunecraftPlugin.darkMage(npcs) != null && RunecraftPlugin.darkMage(npcs).sceneTileX == 51,
			"the Dark mage is picked out of the npcs in view by his id");
		npcs.remove(1);
		check(RunecraftPlugin.darkMage(npcs) == null, "and nobody else is");
		check(p.carryingWornPouch(), "a worn large pouch in the bag counts as one to mend");
		ItemSlotTesting.fill(ItemSlotTesting.BAG, new int[] { small, medium, giant }, null);
		check(!p.carryingWornPouch(), "new pouches only: nothing for the Dark mage to do");
		ItemSlotTesting.manager.onGameTick();
		check(p.mage() == null, "so he is not marked, even if he is there");

		PluginManager.Entry entry = ItemSlotTesting.entry("runecraft");
		ItemSlotTesting.manager.setEnabled(entry, false);
		SceneTesting.frame();
		check(SceneTesting.count(RunecraftPlugin.RIFT_COLOUR) == 0, "the plugin off: nothing drawn");
	}
}
