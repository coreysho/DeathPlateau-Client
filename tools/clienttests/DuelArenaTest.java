/*
 * Headless test for the Duel Arena plugin.
 *
 * WHAT THIS GUARDS. The three things a duel plugin is trusted for, and each fails in a way that
 * looks fine: a rule read off the wrong bit lists "No Magic" on a duel that has none, a change
 * check comparing the wrong inventory never warns about the swap it exists for, and a win/loss
 * count that believes "Oh dear you are dead!" anywhere counts every death in the game as a duel
 * lost. So the rules are checked bit by bit, the warning is driven through accept-then-change,
 * and the record is fed the content's own lines in and out of the arena.
 *
 * Driven by tools/clienttests/run_duelarenatest.py.
 */
package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;

public class DuelArenaTest {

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

	static int bits(int... rules) {
		int out = 0;
		for (int bit : rules) {
			out |= 1 << bit;
		}
		return out;
	}

	public static void main(String[] args) throws Exception {
		System.out.println("1. the rules");
		rules();
		System.out.println();
		System.out.println("2. the arenas");
		zones();
		System.out.println();
		System.out.println("3. a change after accepting");
		watch();
		System.out.println();
		System.out.println("4. wins and losses");
		record();
		System.out.println();
		System.out.println("5. against the content");
		content();
		System.out.println();
		System.out.println("6. in a client");
		inAClient();
		System.out.println();
		if (fails == 0) {
			System.out.println("ALL PASS" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		} else {
			System.out.println(fails + " FAILED");
		}
		System.exit(fails == 0 ? 0 : 1);
	}

	static void rules() {
		List<Integer> colours = new ArrayList<Integer>();
		List<String> none = DuelArenaPlugin.ruleLines(0, colours);
		check(none.equals(Arrays.asList("No rules: normal combat")), "no boxes ticked: normal combat (" + none + ")");

		int every = bits(DuelArenaRules.NO_FORFEIT, DuelArenaRules.NO_MOVEMENT, DuelArenaRules.NO_RANGED,
			DuelArenaRules.NO_MAGIC, DuelArenaRules.NO_POTIONS, DuelArenaRules.NO_FOOD, DuelArenaRules.NO_PRAYER,
			DuelArenaRules.OBSTACLES, DuelArenaRules.NO_SPECS);
		colours = new ArrayList<Integer>();
		List<String> lines = DuelArenaPlugin.ruleLines(every, colours);
		check(lines.equals(Arrays.asList("No Forfeit", "No Movement", "No Ranged", "No Magic", "No Sp. Atk",
			"No Drinks", "No Food", "No Prayer", "Obstacles", "Fight with: Melee")),
			"each rule in the confirm screen's order, special attacks after magic, then what is left (" + lines + ")");
		check(colours.get(0) == DuelArenaPlugin.TRAP && colours.get(1) == DuelArenaPlugin.TRAP
			&& colours.get(2) == DuelArenaPlugin.RULE && colours.get(9) == DuelArenaPlugin.ALLOWED,
			"No Forfeit and No Movement in red, the rest in amber, what you may use in green");

		check(DuelArenaPlugin.ruleLines(bits(DuelArenaRules.NO_MELEE), null).equals(
			Arrays.asList("No Melee", "Fight with: Ranged, Magic")), "No Melee alone");
		check(DuelArenaRules.fightWith(bits(DuelArenaRules.FLOWER_POWER)).equals("Fight with: flowers only"),
			"Fun Weapons is flowers only (duel_arena.rs2:432)");
		check(DuelArenaRules.fightWith(bits(DuelArenaRules.NO_MELEE, DuelArenaRules.NO_RANGED, DuelArenaRules.NO_MAGIC))
			.equals("Fight with: nothing"), "all three off says so rather than an empty line");
		check(DuelArenaRules.label(DuelArenaRules.NO_POTIONS).equals("No Drinks"), "the 2006 screen calls potions drinks");
		// THE WORN-SLOT RULES (DeathPlateau-Content#331): a cross on any slot, bits 14 (hat) to 27 (quiver),
		// takes gear off, and the confirm screen says so in one line - not "No rules: normal combat"
		boolean eachSlot = true;
		for (int wearpos = 0; wearpos <= 13; wearpos++) {
			eachSlot &= DuelArenaPlugin.ruleLines(1 << (14 + wearpos), null).equals(
				Arrays.asList("Some worn items will be taken off.", "Fight with: Melee, Ranged, Magic"));
		}
		check(eachSlot, "a cross on any one slot, hat (bit 14) to quiver (bit 27), says the content's worn-items line");
		check(DuelArenaRules.active(1 << 14 | 1 << 17 | 1 << 27).isEmpty(), "and a slot is not one of the eleven boxes");
		check(DuelArenaPlugin.ruleLines(1 << 2 | 1 << 3 | 1 << 11, null).equals(Arrays.asList("No rules: normal combat")),
			"the old window's bits 2, 3 and 11, which the content dropped, take nothing off");
		check(!DuelArenaRules.takesOffWorn(1 << 28) && !DuelArenaRules.takesOffWorn(1 << 13),
			"nor do the bits either side of the slots");
		check(DuelArenaPlugin.ruleLines(bits(DuelArenaRules.NO_MELEE) | 1 << 17, null).equals(
			Arrays.asList("No Melee", "Some worn items will be taken off.", "Fight with: Ranged, Magic")),
			"a box and a slot together: the rule, then the worn items, then what is left");
		boolean labelled = true;
		for (int bit : DuelArenaRules.BOXES) {
			labelled &= DuelArenaRules.label(bit).length() > 0;
		}
		check(labelled && DuelArenaRules.BOXES.length == 11, "eleven boxes, each with its label");
	}

	static void zones() {
		check(DuelArenaRules.inFight(3333, 3244, 0) && DuelArenaRules.inFight(3357, 3258, 0),
			"the first arena's two corners are in it");
		check(!DuelArenaRules.inFight(3332, 3244, 0) && !DuelArenaRules.inFight(3333, 3243, 0)
			&& !DuelArenaRules.inFight(3358, 3258, 0) && !DuelArenaRules.inFight(3357, 3259, 0), "and one tile out is not");
		int[][] middles = { { 3345, 3251 }, { 3376, 3232 }, { 3345, 3213 }, { 3376, 3251 }, { 3345, 3232 }, { 3376, 3213 } };
		boolean all = true;
		for (int[] m : middles) {
			all &= DuelArenaRules.inFight(m[0], m[1], 0);
		}
		check(all, "the middle of each of the six arenas, three plain and three with obstacles");
		check(!DuelArenaRules.inFight(3345, 3251, 1), "upstairs is not an arena");
		check(!DuelArenaRules.inFight(3360, 3251, 0), "the wall between two arenas is not");
		check(DuelArenaRules.inArena(3360, 3290, 0) && !DuelArenaRules.inFight(3360, 3290, 0),
			"the challenge area is the arena's but no fight");
		check(!DuelArenaRules.inArena(3327, 3290, 0) && !DuelArenaRules.inArena(3360, 3326, 0),
			"Al Kharid outside it is neither");
	}

	static final DuelStakeWatch.Names NAMES = new DuelStakeWatch.Names() {

		public String name(int objId) {
			return objId == 995 ? "Coins" : objId == 1079 ? "Rune platelegs" : "Item " + objId;
		}
	};

	static DuelStakeWatch.Offer offer(int rules, int... idCount) {
		int[] ids = new int[28];
		int[] counts = new int[28];
		Arrays.fill(ids, -1);
		for (int i = 0; i + 1 < idCount.length; i += 2) {
			ids[i / 2] = idCount[i];
			counts[i / 2] = idCount[i + 1];
		}
		return DuelStakeWatch.Offer.of(ids, counts, rules);
	}

	static void watch() {
		DuelStakeWatch w = new DuelStakeWatch();
		check(!w.tick(true, false, "", offer(0, 995, 1000), NAMES) && !w.warning(), "the screen open: nothing");
		check(!w.tick(true, false, "", offer(0, 995, 500), NAMES) && !w.warning(),
			"their stake changing before you accepted is just the screen being set up");
		check(!w.tick(true, false, "Waiting for other player...", offer(0, 995, 500), NAMES) && !w.warning(),
			"you accept: still nothing to warn about");
		check(!w.tick(true, false, "Waiting for other player...", offer(0, 995, 500), NAMES), "and nothing while it stands");
		check(w.tick(true, false, "", offer(0, 995, 100), NAMES) && w.warning(), "they take most of it back: a warning, once");
		check(w.changes.equals(Arrays.asList("Coins: 500 now 100")),
			"saying what moved, from what you accepted (" + w.changes + ")");
		check(!w.tick(true, false, "", offer(0, 995, 100), NAMES) && w.changes.size() == 1, "and only once");
		check(!w.tick(true, false, "", offer(0, 995, 50), NAMES) && w.changes.size() == 1,
			"a change after the acceptance was already lost is the screen being set up again");
		w.tick(true, false, "Waiting for other player...", offer(0, 995, 50), NAMES);
		check(w.tick(true, false, "", offer(bits(DuelArenaRules.NO_FORFEIT), 995, 50, 1079, 1), NAMES),
			"accepted again, then a rule ticked and an item added: a second warning");
		check(w.changes.equals(Arrays.asList("Coins: 500 now 100", "Added: Rune platelegs", "No Forfeit turned on")),
			"listed after the first (" + w.changes + ")");
		w.tick(true, false, "Waiting for other player...", offer(bits(DuelArenaRules.NO_FORFEIT), 1079, 1), NAMES);
		w.tick(true, false, "", offer(0, 1079, 1), NAMES);
		check(w.changes.get(w.changes.size() - 1).equals("No Forfeit turned off"), "a rule untucked says so");
		w.tick(true, false, "Waiting for other player...", offer(0, 1079, 1), NAMES);
		w.tick(true, false, "", offer(0), NAMES);
		check(w.changes.get(w.changes.size() - 1).equals("Removed: Rune platelegs"), "an item taken off says so");
		w.tick(true, false, "Waiting for other player...", offer(0, 995, 2000000), NAMES);
		w.tick(true, false, "", offer(0), NAMES);
		check(w.changes.get(w.changes.size() - 1).equals("Removed: Coins x 2,000,000"), "with how many, in commas");
		int before = w.changes.size();
		check(!w.tick(false, true, "", offer(0), NAMES) && w.warning() && w.changes.size() == before,
			"on to the second screen: the warning is still up");
		check(!w.tick(false, false, "", offer(0), NAMES) && !w.warning(), "both screens closed: it goes");

		DuelStakeWatch other = new DuelStakeWatch();
		other.tick(true, false, "Other player has accepted.", offer(0, 995, 10), NAMES);
		check(!other.tick(true, false, "", offer(0, 995, 5), NAMES), "THEIR acceptance is not yours: no warning");

		DuelStakeWatch.Offer a = offer(0, 995, 10, 995, 5);
		check(a.theirs.get(995) == 15L, "a stack split over two slots is one count");
		check(offer(0, 995, 0).theirs.isEmpty(), "an empty slot is nothing");
	}

	static void record() {
		DuelRecord r = new DuelRecord();
		r.chat("Well done! You have defeated Bob!");
		check(r.wins == 0, "a win line out of the arena is not a duel");
		r.tick(true, false);
		check(r.chat("Well done! You have defeated Bob!") && r.wins == 1 && r.last.equals("Won against Bob"),
			"in the arena it is: a win against Bob");
		check(!r.chat("Well done! You have defeated Bob!") && r.wins == 1, "once a duel");
		leave(r);

		r.opponent = "Alice";
		r.tick(true, false);
		r.chat("Oh dear you are dead!");
		r.chat("Oh dear you are dead!");
		check(r.losses == 1 && r.last.equals("Lost to Alice"), "dying in the arena is a loss, once though the game says it twice");
		leave(r);

		r.chat("Oh dear you are dead!");
		check(r.losses == 1, "dying anywhere else is not");
		r.tick(true, false);
		r.tick(false, false);
		r.tick(false, false);
		check(r.chat("Well done! Carol resigned!") && r.wins == 2 && r.last.equals("Won against Carol"),
			"they forfeit: a win, read in the ticks after the game moved you out");
		leave(r);

		r.tick(true, false);
		// Six ticks, written out: a test that read the grace constant would agree with any value
		// it was changed to.
		for (int i = 0; i < 6; i++) {
			r.tick(false, false);
		}
		check(!r.chat("Well done! You have defeated Dave!") && r.wins == 2, "but not six ticks after");

		r.opponent = "Erin";
		r.tick(true, false);
		r.tick(true, true);
		r.tick(true, false);
		boolean changed = false;
		for (int i = 0; i < DuelRecord.GRACE + 1; i++) {
			changed |= r.tick(false, false);
		}
		check(changed && r.losses == 2 && r.last.equals("Lost to Erin"),
			"asked whether to forfeit, then out with no other word: a forfeit, a loss");

		r.tick(true, true);
		for (int i = 0; i < 20; i++) {
			r.tick(true, false);
		}
		leave(r);
		check(r.losses == 2, "asked, said no, fought on and left without a result much later: nothing");

		r.tick(true, false);
		leave(r);
		check(r.wins == 2 && r.losses == 2, "a draw says nothing and counts nothing");

		r.tick(true, true);
		r.chat("Your opponent timed out, there was no winner!");
		leave(r);
		check(r.losses == 2, "their logging out is no result, even with the question just asked");

		r.tick(true, false);
		check(!r.chat("Well done! You have defeated !") && r.wins == 2, "a win line naming nobody is not a win");
		leave(r);

		DuelRecord back = new DuelRecord();
		back.load(r.save());
		check(back.wins == 2 && back.losses == 2 && back.last.equals(r.last), "saved and read back (" + r.save().replace("\n", "|") + ")");
		back.load("wins=x\nlosses=-4\nlast=Won against Zed\n");
		check(back.wins == 0 && back.losses == 0 && back.last.equals("Won against Zed"), "a garbled file reads as nothing, not as a negative");
		back.reset();
		check(back.wins == 0 && back.losses == 0 && back.last.length() == 0, "reset empties it");
		check(DuelArenaPlugin.recordLine(r).equals("Wins: 2   Losses: 2"), "the line it shows");
		check(DuelArenaPlugin.fileFor("Some Body").startsWith("duels-"), "saved as duels-<name>");
		check(DuelArenaPlugin.nameOr("", 4151).equals("Item 4151") && DuelArenaPlugin.nameOr("Coins", 995).equals("Coins"),
			"an item whose name is not known yet is \"Item <id>\", never a blank");
	}

	static void leave(DuelRecord r) {
		for (int i = 0; i < DuelRecord.GRACE + 2; i++) {
			r.tick(false, false);
		}
	}

	static void content() {
		java.io.File dir = contentDir();
		if (dir == null) {
			skip("no content repo beside this one, so the numbers cannot be checked against it");
			return;
		}
		String ifs = file(dir, "pack/interface.pack");
		String[][] ids = {
			{ "" + DuelArenaRules.SELECT, "duel_select_type" },
			{ "" + DuelArenaRules.SELECT_INV, "duel_select_type:inv" },
			{ "" + DuelArenaRules.SELECT_OTHERINV, "duel_select_type:otherinv" },
			{ "" + DuelArenaRules.SELECT_OTHERPLAYER, "duel_select_type:otherplayer" },
			{ "" + DuelArenaRules.SELECT_STATUS, "duel_select_type:status" },
			{ "" + DuelArenaRules.CONFIRM, "duel_confirm" },
			{ "" + DuelArenaRules.CONFIRM_BEFORE_HEADING, "duel_confirm:com_114" },
			{ "" + DuelArenaRules.MULTI2, "multi2" },
			{ "" + DuelArenaRules.MULTI2_HEADER, "multi2:com_0" },
		};
		for (String[] id : ids) {
			check(ifs.indexOf("\n" + id[0] + "=" + id[1] + "\n") >= 0, id[1] + " is interface " + id[0]);
		}
		check(file(dir, "pack/varp.pack").indexOf("\n" + DuelArenaRules.VARP_OPTIONS + "=dueloptions\n") >= 0, "dueloptions is varp 286");
		String game = "scripts/minigames/game_duelarena/";
		String varp = file(dir, game + "configs/duelarena.varp");
		check(varp.indexOf("[dueloptions]\ntransmit=yes\n") >= 0, "and it is sent, so the rules are read straight from it");
		String constant = file(dir, game + "configs/duelarena.constant");
		// the eleven boxes' bits; 2, 3 and 11 were the older window's and are gone (DeathPlateau-Content#331)
		String[] names = { "no_forfeit", "no_movement", null, null, "no_ranged", "no_melee", "no_magic",
			"no_potions", "no_food", "no_prayer", "obstacles", null, "flower_power", "no_specs" };
		boolean constants = true;
		for (int bit = 0; bit < names.length; bit++) {
			constants &= names[bit] == null || constant.indexOf("^" + names[bit] + " = " + bit + "\n") >= 0;
		}
		check(constants, "the eleven boxes' bits are duelarena.constant's");
		check(constant.indexOf("^no_weapons") < 0 && constant.indexOf("^no_armour") < 0 && constant.indexOf("^no_jewelry") < 0,
			"and the old No Weapons, No Armour and No Jewellery bits are gone");
		check(constant.indexOf("^duel_worn_options = " + DuelArenaRules.WORN_OPTIONS + "\n") >= 0,
			"the worn-slot crosses start at bit " + DuelArenaRules.WORN_OPTIONS);
		String equip = file(dir, "scripts/player/configs/equip.constant");
		check(equip.indexOf("^wearpos_hat = 0\n") >= 0 && equip.indexOf("^wearpos_quiver = " + DuelArenaRules.LAST_WEARPOS + "\n") >= 0,
			"one a slot, hat (0) to quiver (" + DuelArenaRules.LAST_WEARPOS + ")");
		String select = file(dir, "scripts/interfaces/duel_select_type.if");
		String[][] labels = { { "no_forfeit_text", "" + DuelArenaRules.NO_FORFEIT }, { "no_movement_text", "" + DuelArenaRules.NO_MOVEMENT },
			{ "no_ranged_text", "" + DuelArenaRules.NO_RANGED }, { "no_melee_text", "" + DuelArenaRules.NO_MELEE },
			{ "no_magic_text", "" + DuelArenaRules.NO_MAGIC }, { "no_potions_text", "" + DuelArenaRules.NO_POTIONS },
			{ "no_food_text", "" + DuelArenaRules.NO_FOOD }, { "no_prayer_text", "" + DuelArenaRules.NO_PRAYER },
			{ "obstacle_text", "" + DuelArenaRules.OBSTACLES }, { "no_specs_text", "" + DuelArenaRules.NO_SPECS },
			{ "com_157", "" + DuelArenaRules.FLOWER_POWER } };
		for (String[] l : labels) {
			String rec = record(select, l[0]);
			String label = DuelArenaRules.label(Integer.parseInt(l[1]));
			check(rec.indexOf("\ntext=" + label + "\n") >= 0, "\"" + label + "\" is the first screen's own label (" + l[0] + ")");
		}
		String settings = file(dir, game + "scripts/duel_arena_settings.rs2");
		boolean boxes = true;
		for (int bit : DuelArenaRules.BOXES) {
			boxes &= settings.indexOf("~toggle_duel_setting(^" + names[bit] + ");") >= 0;
		}
		check(boxes, "each of the eleven has a button that toggles it");
		check(settings.indexOf("~toggle_duel_setting(add(^duel_worn_options, ^wearpos_hat));") >= 0
			&& settings.indexOf("~toggle_duel_setting(add(^duel_worn_options, ^wearpos_quiver));") >= 0,
			"each slot's cross toggles its bit");
		check(settings.indexOf("if (testbit($options, add(^duel_worn_options, $wearpos)) = ^true) {") >= 0
			&& settings.indexOf("while ($wearpos <= ^wearpos_quiver) {") >= 0,
			"and a slot is banned by that bit alone, hat to quiver, as takesOffWorn reads it");

		String arena = file(dir, game + "scripts/duel_arena.rs2");
		check(arena.indexOf("if_settext(duel_select_type:status, \"" + DuelArenaRules.WAITING + "\");") >= 0,
			"your own accepted line is \"Waiting for other player...\"");
		check(arena.indexOf("%duelstatus = ^duelstatus_reset;\nif_settext(duel_select_type:status, \"\");") >= 0,
			"a stake change wipes it in the same script");
		check(arena.indexOf("$i = 7 & testbit(%dueloptions, ^no_specs)") >= 0, "the confirm screen lists special attacks after magic");
		check(arena.indexOf("if (~duel_any_worn_banned(%dueloptions) = true) {\n    $text = \"" + DuelArenaPlugin.WORN_OFF + "\";") >= 0,
			"the worn-items line is the content's, said when any slot is banned");
		check(arena.indexOf("mes(\"" + DuelRecord.TIMED_OUT + "\");") >= 0, "the timeout line is the content's");
		String finish = file(dir, game + "scripts/duel_arena_finish.rs2");
		check(finish.indexOf("mes(\"" + DuelRecord.WON_PREFIX + "<$opponent>!\");") >= 0, "the win line is the content's");
		check(finish.indexOf("mes(\"" + DuelRecord.WELL_DONE + "<$opponent>" + DuelRecord.RESIGNED_SUFFIX + "\");") >= 0,
			"so is the resigned one");
		// the death line is the ordinary death's now, said once before an arena death turns to the duel's
		String death = file(dir, "scripts/player/scripts/death.rs2");
		int said = death.indexOf("mes(\"" + DuelRecord.DIED + "\");", death.indexOf("[queue,player_death_default]"));
		int duel = death.indexOf("@player_death_duel;", death.indexOf("[queue,player_death_default]"));
		check(said > 0 && duel > said && finish.indexOf("mes(\"" + DuelRecord.DIED + "\");") < 0,
			"and the death: the ordinary death says it once, then sends an arena death to the duel's, which does not repeat it");
		String forfeit = file(dir, game + "scripts/duel_forfeit.rs2");
		check(forfeit.indexOf("\"" + DuelArenaRules.FORFEIT_QUESTION + "\");") >= 0 && forfeit.indexOf("mes(") < 0,
			"the forfeit asks the question and then says nothing - which is why the question is watched");
		check(file(dir, "scripts/interface_chat/scripts/chat.rs2").indexOf("if_settext(multi2:com_0, $headertext);") >= 0,
			"a two-option question's header is multi2's first line");
		check(file(dir, "scripts/player/scripts/playerchallenge.rs2").indexOf(
			"if_settext(duel_select_type:otherplayer, \"" + DuelArenaRules.DUELING_WITH + "<.displayname>\");") >= 0,
			"the opponent's name is on the first screen");
		String rows = file(dir, game + "configs/duelarena.dbrow");
		String[] zoneRows = {
			"data=coord_pair,0_52_50_5_44,0_52_50_29_58", "data=coord_pair,0_52_50_36_25,0_52_50_60_39",
			"data=coord_pair,0_52_50_5_6,0_52_50_29_20", "data=coord_pair,0_52_50_36_44,0_52_50_60_58",
			"data=coord_pair,0_52_50_5_25,0_52_50_29_39", "data=coord_pair,0_52_50_36_6,0_52_50_60_20" };
		boolean zonesOk = true;
		for (int i = 0; i < zoneRows.length; i++) {
			int[] z = DuelArenaRules.FIGHT_ZONES[i];
			String want = "data=coord_pair,0_52_50_" + (z[0] - 3328) + "_" + (z[1] - 3200) + ",0_52_50_" + (z[2] - 3328) + "_" + (z[3] - 3200);
			zonesOk &= rows.indexOf(zoneRows[i]) >= 0 && want.equals(zoneRows[i]);
		}
		check(zonesOk, "the six arenas are duelarena.dbrow's, in its order");
		check(rows.indexOf("data=coord_pair,0_52_50_0_3,0_53_51_1_61") >= 0
			&& DuelArenaRules.ARENA[0] == 3328 && DuelArenaRules.ARENA[1] == 3203
			&& DuelArenaRules.ARENA[2] == 53 * 64 + 1 && DuelArenaRules.ARENA[3] == 51 * 64 + 61, "and the whole arena is duel_arena_zones");
	}

	static String record(String file, String name) {
		int at = file.indexOf("[" + name + "]\n");
		if (at < 0) {
			return "";
		}
		int end = file.indexOf("\n[", at + 2);
		return "\n" + (end < 0 ? file.substring(at) : file.substring(at, end)) + "\n";
	}

	static Component com(int id, int type) {
		Component c = new Component();
		c.id = id;
		c.type = type;
		Component.types[id] = c;
		return c;
	}

	static Component inv(int id) {
		Component c = com(id, 2);
		c.width = 4;
		c.height = 7;
		c.invSlotObjId = new int[28];
		c.invSlotObjCount = new int[28];
		c.invSlotOffsetX = new int[20];
		c.invSlotOffsetY = new int[20];
		return c;
	}

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		objTable(new int[] { 995 }, new String[] { "Coins" });
		Component.types = new Component[8000];
		Component.data = new byte[8000][];
		Component mine = inv(DuelArenaRules.SELECT_INV);
		Component theirs = inv(DuelArenaRules.SELECT_OTHERINV);
		Component status = com(DuelArenaRules.SELECT_STATUS, 4);
		Component with = com(DuelArenaRules.SELECT_OTHERPLAYER, 4);
		Component header = com(DuelArenaRules.MULTI2_HEADER, 4);
		status.text = "";
		with.text = "Dueling with: Bob";
		theirs.invSlotObjId[0] = 995 + 1;
		theirs.invSlotObjCount[0] = 1000;
		mine.invSlotObjId[0] = 995 + 1;
		mine.invSlotObjCount[0] = 50;
		stand(client, 3360, 3290);

		PluginManager manager = new PluginManager(client, null, null, null);
		manager.reload();
		PluginManager.Entry entry = null;
		boolean startedOn = false;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("duel-arena")) {
				entry = e;
				startedOn = e.isEnabled();
			}
		}
		check(entry != null, "the plugin is built in");
		if (entry == null) {
			return;
		}
		check(!startedOn, "and starts switched off");
		manager.setEnabled(entry, true);
		DuelArenaPlugin p = (DuelArenaPlugin) plugin(entry);
		p.record.reset();
		p.save();

		client.viewportInterfaceId = DuelArenaRules.SELECT;
		manager.onGameTick();
		check(p.record.opponent.equals("Bob"), "the first screen up: dueling Bob");
		status.text = "Waiting for other player...";
		manager.onGameTick();
		mine.invSlotObjCount[0] = 10;
		status.text = "";
		manager.onGameTick();
		check(!p.watch.warning() && p.notices == 0, "you change your own stake after accepting: not a warning");
		status.text = "Waiting for other player...";
		manager.onGameTick();
		theirs.invSlotObjCount[0] = 1;
		status.text = "";
		manager.onGameTick();
		check(p.watch.warning() && p.notices == 1, "they change theirs: a warning and a notice");
		check(p.watch.changes.equals(Arrays.asList("Coins: 1,000 now 1")),
			"naming the item from the client's obj configs (" + p.watch.changes + ")");
		status.text = "Waiting for other player...";
		manager.onGameTick();
		sendVarp(client, DuelArenaRules.VARP_OPTIONS, bits(DuelArenaRules.NO_MOVEMENT));
		status.text = "";
		manager.onGameTick();
		check(p.notices == 2 && p.watch.changes.get(p.watch.changes.size() - 1).equals("No Movement turned on"),
			"a rule from the client's own dueloptions varp: a second warning (" + p.watch.changes + ")");
		p.notifyChanges = false;
		status.text = "Waiting for other player...";
		manager.onGameTick();
		theirs.invSlotObjCount[0] = 2;
		status.text = "";
		manager.onGameTick();
		check(p.notices == 2 && p.watch.changes.size() == 3, "with the notice switched off: listed, but no notice");
		p.notifyChanges = true;
		client.viewportInterfaceId = DuelArenaRules.CONFIRM;
		manager.onGameTick();
		check(p.watch.warning(), "still up on the confirm screen");
		client.viewportInterfaceId = -1;
		manager.onGameTick();
		check(!p.watch.warning(), "gone when the duel screens close");

		stand(client, 3345, 3251);
		manager.onGameTick();
		client.chatInterfaceId = DuelArenaRules.MULTI2;
		header.text = "Do you wish to forfeit?";
		manager.onGameTick();
		client.chatInterfaceId = -1;
		stand(client, 3360, 3290);
		for (int i = 0; i < DuelRecord.GRACE + 1; i++) {
			manager.onGameTick();
		}
		check(p.record.losses == 1 && p.record.last.equals("Lost to Bob"), "the forfeit question, then out: a loss to Bob");
		stand(client, 3345, 3213);
		manager.onGameTick();
		manager.onChatMessage("Bob", "Oh dear you are dead!", 2);
		check(p.record.losses == 1, "a player saying it in public chat mid-duel is not a loss");
		manager.onChatMessage("", "Well done! You have defeated Bob!", 0);
		check(p.record.wins == 1, "a win line from the client's chat");
		stand(client, 3360, 3290);
		for (int i = 0; i < DuelRecord.GRACE + 1; i++) {
			manager.onGameTick();
		}

		manager.setEnabled(entry, false);
		manager.setEnabled(entry, true);
		DuelArenaPlugin again = (DuelArenaPlugin) plugin(entry);
		check(again.record.wins == 0, "switched off and on: nothing until the name is known");
		manager.onGameTick();
		check(again.record.wins == 1 && again.record.losses == 1 && again.record.last.equals("Won against Bob"),
			"then this account's record comes back from its file");
		manager.onClientTick(1);
		client.ingame = false;
		manager.onClientTick(2);
		Client.localPlayer.name = "Someone Else";
		client.ingame = true;
		manager.onClientTick(3);
		manager.onGameTick();
		check(again.record.wins == 0 && again.record.losses == 0, "another account on the same client has its own");
		stand(client, 3345, 3213);
		manager.onGameTick();
		manager.onChatMessage("", "Well done! You have defeated Tester!", 0);
		stand(client, 3360, 3290);
		for (int i = 0; i < 5; i++) {
			manager.onGameTick();
		}
		check(again.record.wins == 1, "and wins one of its own");
		client.ingame = false;
		manager.onClientTick(4);
		Client.localPlayer.name = "Tester";
		client.ingame = true;
		manager.onClientTick(5);
		manager.onGameTick();
		check(again.record.wins == 1 && again.record.losses == 1 && again.record.last.equals("Won against Bob"),
			"back on the first account: its own record, untouched by the other's win");
		again.record.reset();
		again.save();
		manager.setEnabled(entry, false);
	}

	/** An obj table with just these names in it, as AmmoTest builds one. */
	static void objTable(int[] ids, String[] names) {
		int count = 30000;
		java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
		data.write(0);
		int[] offsets = new int[count];
		for (int i = 0; i < ids.length; i++) {
			offsets[ids[i]] = data.size();
			data.write(2);
			byte[] name = names[i].getBytes(java.nio.charset.StandardCharsets.US_ASCII);
			data.write(name, 0, name.length);
			data.write(10);
			data.write(0);
		}
		jagex2.config.ObjType.field824 = offsets;
		jagex2.config.ObjType.field855 = new jagex2.io.Packet(data.toByteArray());
		jagex2.config.ObjType.field818 = new jagex2.config.ObjType[10];
		for (int i = 0; i < 10; i++) {
			jagex2.config.ObjType.field818[i] = new jagex2.config.ObjType();
			jagex2.config.ObjType.field818[i].field845 = -1;
		}
	}

	/** A varp as the server sends one: through Client.applyVarp, the body every varp packet shares. */
	static void sendVarp(Client client, int varp, int value) throws Exception {
		if (jagex2.config.VarpType.field1507 == null) {
			jagex2.config.VarpType.field1507 = new jagex2.config.VarpType[Client.VARP_COUNT];
			for (int i = 0; i < Client.VARP_COUNT; i++) {
				jagex2.config.VarpType.field1507[i] = new jagex2.config.VarpType();
			}
		}
		java.lang.reflect.Method m = Client.class.getDeclaredMethod("applyVarp", int.class, int.class);
		m.setAccessible(true);
		m.invoke(client, varp, value);
	}

	/** Puts the local player on a world tile, the way a region load and a position update would. */
	static void stand(Client client, int x, int z) {
		client.sceneBaseTileX = x - 52;
		client.sceneBaseTileZ = z - 52;
		Client.localPlayer.field1157 = 52 * 128 + 64;
		Client.localPlayer.field1158 = 52 * 128 + 64;
	}

	static Object plugin(PluginManager.Entry entry) throws Exception {
		java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
		field.setAccessible(true);
		return field.get(entry);
	}

	static java.io.File contentDir() {
		String root = System.getProperty("dp.root", ".");
		String named = System.getProperty("dp.content", "");
		java.io.File dir = named.length() > 0 ? new java.io.File(named)
			: new java.io.File(new java.io.File(root).getAbsoluteFile().getParentFile(), "DeathPlateau-Content");
		return dir.isDirectory() ? dir : null;
	}

	static String file(java.io.File dir, String rel) {
		try {
			byte[] bytes = java.nio.file.Files.readAllBytes(new java.io.File(dir, rel).toPath());
			return new String(bytes, "UTF-8").replace("\r\n", "\n");
		} catch (Throwable missing) {
			return "";
		}
	}
}
