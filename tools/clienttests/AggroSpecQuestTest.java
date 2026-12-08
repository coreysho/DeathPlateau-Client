/*
 * Headless test for the batch D plugins: NPC Aggression Timer, Special Attack Counter, Smelting and
 * Quest List, and the API level 28 they stand on.
 *
 * WHAT THIS GUARDS. All four draw something believable whether or not it is true:
 *
 *   THE AGGRESSION TIMER is a model of a rule the server never sends - Engine-TS
 *   Player.updateAfkZones - stepped from the client's own tile each tick. A box one tile too small,
 *   a counter reset on the wrong kind of move, a jump treated as a walk: each still counts down from
 *   ten minutes, just wrongly. The rule is checked here move by move, and against the engine's own
 *   text when Engine-TS is beside this repo.
 *
 *   THE SPECIAL ATTACK COUNTER attributes a hitsplat to a special attack by timing. A splat taken a
 *   tick early or late, an old splat counted again, the drain applied on a miss: all of them still
 *   show a number.
 *
 *   SMELTING counts the game's own lines, held here to the content's own scripts.
 *
 *   THE QUEST LIST moves the server's own rows about. Hidden rows that still answer clicks, a row
 *   moved without the click moving with it, a list not put back when the plugin stops: all of them
 *   look fine in a screenshot. Here the client's own hit test is asked what is under the mouse.
 *
 * The plugins are driven through the real PluginManager the way Client.java drives them.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jagex2.client.Client;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginApi;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.config.NpcType;
import jagex2.dash3d.ClientNpc;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.PixFont;

public class AggroSpecQuestTest {

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	interface Section {
		void run() throws Exception;
	}

	/** A section that throws fails by name, rather than ending the suite with nothing said. */
	static void section(String name, Section section) {
		try {
			section.run();
		} catch (Throwable error) {
			check(false, name + " ran to the end (" + error + ")");
		}
	}

	static void skip(String what) {
		System.out.println("  SKIP  " + what);
	}

	static long now = 10000000L;

	static final File CONTENT = new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
	static final File ENGINE = new File(System.getProperty("dp.engine", "../Engine-TS"));

	public static void main(String[] args) throws Exception {
		SkillingSession.clock = new SkillingSession.Clock() {
			public long now() {
				return now;
			}
		};
		System.out.println("1. the aggression rule");
		section("aggressionRule", () -> aggressionRule());
		System.out.println();
		System.out.println("2. the engine's rule, read");
		section("engineRule", () -> engineRule());
		System.out.println();
		System.out.println("3. special attacks");
		section("specRules", () -> specRules());
		System.out.println();
		System.out.println("4. smelting");
		section("smeltingRules", () -> smeltingRules());
		System.out.println();
		System.out.println("5. the quest list");
		section("questRules", () -> questRules());
		System.out.println();
		System.out.println("6. the content");
		section("content", () -> content());
		System.out.println();
		System.out.println("7. the plugins, in the client");
		setUp();
		section("pluginList", () -> pluginList());
		section("api", () -> api());
		section("aggroPlugin", () -> aggroPlugin());
		section("specPlugin", () -> specPlugin());
		section("smeltingPlugin", () -> smeltingPlugin());
		section("questPlugin", () -> questPlugin());
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed");
		System.exit(0);
	}

	// ------------------------------------------------------------------ 1. the aggression rule

	static AggressionArea calibrated(int x, int z) {
		AggressionArea a = new AggressionArea();
		a.tick(x + 500, z, AggressionArea.WALK);
		a.tick(x, z, AggressionArea.JUMP);
		return a;
	}

	static void aggressionRule() {
		check(AggressionArea.within(100, 100, 110, 90), "box: ten tiles off on both axes is inside (a 21x21 box)");
		check(!AggressionArea.within(100, 100, 111, 100), "box: eleven east is outside");
		check(!AggressionArea.within(100, 100, 100, 89), "box: eleven south is outside");

		check(AggressionArea.kind(false, true, true, 500) == AggressionArea.WALK, "kind: not placed is a walk, whatever else");
		check(AggressionArea.kind(true, false, false, 500) == AggressionArea.WALK, "kind: placed without the jump bit is a walk");
		check(AggressionArea.kind(true, true, true, 500) == AggressionArea.JUMP, "kind: another level with the bit is a jump");
		check(AggressionArea.kind(true, true, false, 2) == AggressionArea.JUMP, "kind: the bit on a move of two tiles is a jump");
		check(AggressionArea.kind(true, true, false, 3) == AggressionArea.AMBIGUOUS,
			"kind: the bit on a longer same-level move could be either");

		AggressionArea blind = new AggressionArea();
		blind.tick(3200, 3200, AggressionArea.WALK);
		blind.tick(3300, 3200, AggressionArea.WALK);
		check(!blind.calibrated(), "calibrate: walking (even a hundred tiles) never calibrates");
		blind.tick(3300 + AggressionArea.CALIBRATE_DISTANCE, 3200, AggressionArea.JUMP);
		check(!blind.calibrated(), "calibrate: a jump of exactly the calibration distance does not");
		check(AggressionArea.CALIBRATE_DISTANCE >= 54,
			"calibrate: the distance is past the furthest a remembered box can reach (54): " + AggressionArea.CALIBRATE_DISTANCE);
		AggressionArea a = calibrated(3200, 3200);
		check(a.calibrated() && a.states.size() == 1, "calibrate: one far jump and it knows");
		AggressionArea.State s = first(a.states);
		check(s.x0 == 3200 && s.z0 == 3200 && s.known1 && s.x1 == 3200 && s.z1 == 3200 && s.ticks == 0,
			"calibrate: both boxes on the landing tile, counter 0: " + s);

		for (int i = 0; i < 999; i++) {
			a.tick(3200 + i % 3, 3200, AggressionArea.WALK);
		}
		check(a.fewestTicks() == 999 && !a.expired(), "count: 999 ticks in the box is not yet expired");
		a.tick(3210, 3210, AggressionArea.WALK);
		check(a.fewestTicks() == 1000 && a.expired(), "count: the thousandth tick (ten tiles out still in) expires it");
		a.tick(3200, 3200, AggressionArea.WALK);
		check(a.fewestTicks() == 1000, "count: and it stays at 1000");

		a = calibrated(3200, 3200);
		a.tick(3205, 3200, AggressionArea.WALK);
		a.tick(3211, 3200, AggressionArea.WALK);
		s = first(a.states);
		check(a.states.size() == 1 && s.ticks == 0 && s.x0 == 3211 && s.x1 == 3200,
			"walk out: the counter resets, the new box is here and the old one is kept second: " + s);
		a.tick(3195, 3200, AggressionArea.WALK);
		s = first(a.states);
		check(s.ticks == 1 && s.x0 == 3211, "walk back: inside the old box is still inside - no reset: " + s);
		a.tick(3180, 3200, AggressionArea.WALK);
		s = first(a.states);
		check(s.ticks == 0 && s.x0 == 3180 && s.x1 == 3211, "walk out of both: the second box becomes the first: " + s);

		a = calibrated(3200, 3200);
		a.tick(3211, 3200, AggressionArea.WALK);
		a.tick(3500, 3500, AggressionArea.JUMP);
		s = first(a.states);
		check(s.x0 == 3500 && s.x1 == 3500 && s.ticks == 0, "jump out: both boxes move to the landing: " + s);
		a.tick(3500, 3500, AggressionArea.WALK);
		a.tick(3200, 3200, AggressionArea.JUMP);
		s = first(a.states);
		check(s.ticks == 0 && s.x0 == 3200, "jump back: the old place is forgotten, so it resets: " + s);
		a.tick(3201, 3200, AggressionArea.JUMP);
		check(first(a.states).ticks == 1, "a jump inside the box is no reset (ladders up and down)");

		a = calibrated(3200, 3200);
		a.tick(3201, 3200, AggressionArea.WALK);
		a.tick(3400, 3400, AggressionArea.AMBIGUOUS);
		check(a.states.size() == 2, "ambiguous: both answers are kept: " + a.states);
		boolean walked = false;
		boolean jumped = false;
		for (AggressionArea.State st : a.states) {
			walked |= st.x0 == 3400 && st.x1 == 3200;
			jumped |= st.x0 == 3400 && st.x1 == 3400;
		}
		check(walked && jumped, "ambiguous: one keeps the place left as the second box, one does not");
		for (int i = 0; i < 5; i++) {
			a.tick(3400, 3400, AggressionArea.WALK);
		}
		a.tick(3200, 3200, AggressionArea.JUMP);
		check(a.states.size() == 2 && a.fewestTicks() == 0 && a.mostTicks() == 6,
			"ambiguous: a jump back to where it left is inside one answer's second box, not the other's: " + a.states);
		a.tick(3600, 3600, AggressionArea.JUMP);
		check(a.states.size() == 1 && first(a.states).ticks == 0, "ambiguous: a jump out of both settles it: " + a.states);
		a.tick(3800, 3800, AggressionArea.AMBIGUOUS);
		for (int i = 0; i < 3; i++) {
			a.tick(3800, 3800, AggressionArea.WALK);
		}
		a.tick(3605, 3600, AggressionArea.AMBIGUOUS);
		check(a.fewestTicks() == 0 && a.mostTicks() == 4,
			"ambiguous: going back, one answer is still counting and one reset: " + a.fewestTicks() + "/" + a.mostTicks());

		AggressionArea u = new AggressionArea();
		u.tick(3200, 3200, AggressionArea.WALK);
		u.tick(3400, 3200, AggressionArea.AMBIGUOUS);
		check(u.states.size() == 2, "unknown: an ambiguous first jump keeps a state with an unknown second box");
		boolean hinted = false;
		for (AggressionArea.State st : u.states) {
			hinted |= !st.known1 && st.x1 == 3200 && st.z1 == 3200;
		}
		check(hinted, "unknown: ...hinted at the place it left");
		u.tick(3200 + AggressionArea.UNKNOWN_RADIUS, 3200, AggressionArea.JUMP);
		check(!u.calibrated(), "unknown: back near the hint, outside the known box, it cannot say - and waits again");

		u = new AggressionArea();
		u.tick(3200, 3200, AggressionArea.WALK);
		u.tick(3400, 3200, AggressionArea.AMBIGUOUS);
		u.tick(3800, 3200, AggressionArea.JUMP);
		check(u.calibrated() && u.states.size() == 1 && first(u.states).known1,
			"unknown: far from the hint, a reset makes the second box known");

		List<int[]> c = new ArrayList<int[]>();
		c.add(new int[] { 100, 100 });
		List<int[]> e = AggressionArea.edges(c, 100, 100, 30);
		check(e.size() == 84, "lines: one box is 4 x 21 tile edges: " + e.size());
		int west = Integer.MAX_VALUE;
		int east = Integer.MIN_VALUE;
		for (int[] edge : e) {
			if (edge[0] == edge[2]) {
				west = Math.min(west, edge[0]);
				east = Math.max(east, edge[0]);
			}
		}
		check(west == 90 && east == 111, "lines: on the corners round tiles 90..110: " + west + ".." + east);
		c.add(new int[] { 121, 100 });
		check(AggressionArea.edges(c, 100, 100, 40).size() == 84 + 84 - 42,
			"lines: two boxes side by side share no line: " + AggressionArea.edges(c, 100, 100, 40).size());
		check(AggressionArea.edges(c, 100, 100, 3).isEmpty(), "lines: none drawn past the reach");

		a = calibrated(3200, 3200);
		a.tick(3211, 3200, AggressionArea.WALK);
		a.tick(3212, 3200, AggressionArea.WALK);
		String saved = a.save();
		AggressionArea b = new AggressionArea();
		check(b.load(saved, 3212, 3200) && b.states.size() == 1 && first(b.states).same(first(a.states)),
			"save: read back on the same tile, it is the same state: " + saved);
		check(!new AggressionArea().load(saved, 3213, 3200), "save: a save for another tile is not believed");
		check(!new AggressionArea().load("1;3212;3200;3211,3200,1,3200,3200,1001", 3212, 3200),
			"save: a counter past 1000 is damaged");
		check(!new AggressionArea().load("1;3212;3200;x,3200,1,3200,3200,5", 3212, 3200), "save: a damaged number is not believed");
		check(!new AggressionArea().load("1;3212;3200", 3212, 3200), "save: a save with no state is not believed");
		StringBuilder many = new StringBuilder("1;5;5");
		for (int i = 0; i <= AggressionArea.MAX_STATES; i++) {
			many.append(";5,5,1,5,5,").append(i);
		}
		check(!new AggressionArea().load(many.toString(), 5, 5), "save: more states than are kept is damaged");

		check(NpcAggroAreaPlugin.inWilderness(2944, 3520) && NpcAggroAreaPlugin.inWilderness(3391, 6399),
			"wilderness: its corners are in it");
		check(!NpcAggroAreaPlugin.inWilderness(2943, 3600) && !NpcAggroAreaPlugin.inWilderness(3392, 3600)
			&& !NpcAggroAreaPlugin.inWilderness(3000, 3519), "wilderness: one tile past each edge is not");
		check(NpcAggroAreaPlugin.inWilderness(3000, 9920) && !NpcAggroAreaPlugin.inWilderness(3000, 9919),
			"wilderness: the dungeons under it from 9920");
		check(NpcAggroAreaPlugin.remainingMs(0) == 600000L && NpcAggroAreaPlugin.remainingMs(1000) == 0L
			&& NpcAggroAreaPlugin.remainingMs(900) == 60000L, "timer: 1000 ticks is ten minutes, 0.6s a tick");
		List<String> pats = NpcAggroAreaPlugin.patterns(" Rock crab , *goblin*,");
		check(pats.size() == 2, "names: a comma list, blanks dropped");
		check(NpcAggroAreaPlugin.matchesAny(pats, "Rock Crab") && NpcAggroAreaPlugin.matchesAny(pats, "Hobgoblin")
			&& !NpcAggroAreaPlugin.matchesAny(pats, "Rock lobster"), "names: case does not matter, * is a wildcard");
		check(NpcAggroAreaPlugin.isTaskNpc("Rock crabs", "Rock crab") && NpcAggroAreaPlugin.isTaskNpc("Wolves", "Big wolf")
			&& !NpcAggroAreaPlugin.isTaskNpc("", "Rock crab"), "task: the task's monster, in the singular");
	}

	// ------------------------------------------------------------------ 2. the engine itself

	static void engineRule() throws Exception {
		File player = new File(ENGINE, "src/engine/entity/Player.ts");
		if (!player.isFile()) {
			skip("engine: no Engine-TS beside this repo to read Player.updateAfkZones from");
			return;
		}
		String src = new String(Files.readAllBytes(player.toPath()), StandardCharsets.UTF_8);
		int at = src.indexOf("updateAfkZones(): void");
		String body = at < 0 ? "" : src.substring(at, Math.min(src.length(), at + 1600));
		check(body.contains("Math.min(" + AggressionArea.TOLERANCE_TICKS + ", this.lastAfkZone + 1)"),
			"engine: the counter goes up to " + AggressionArea.TOLERANCE_TICKS + " a tick at a time");
		check(body.contains("this.x - " + AggressionArea.RADIUS + ", this.z - " + AggressionArea.RADIUS)
			&& body.contains("const size: number = " + (AggressionArea.RADIUS * 2 + 1) + ";"),
			"engine: the box is " + (AggressionArea.RADIUS * 2 + 1) + " square from the tile minus " + AggressionArea.RADIUS);
		check(body.contains("MoveSpeed.INSTANT && this.jump") && body.contains("this.afkZones[1] = this.afkZones[0];"),
			"engine: a jump puts both boxes here, anything else keeps the old first box second");
		check(body.contains("this.lastAfkZone === " + AggressionArea.TOLERANCE_TICKS), "engine: tolerance is the counter at its cap");
		check(src.contains("this.x >= 2944 && this.x < 3392 && this.z >= 3520 && this.z < 6400")
			&& src.contains("this.x >= 2944 && this.x < 3392 && this.z >= 9920 && this.z < 12800"),
			"engine: the Wilderness is the client's own two boxes");
	}

	// ------------------------------------------------------------------ 3. special attacks

	static void specRules() {
		SpecialCounterPlugin.Weapon dwh = SpecialCounterPlugin.Weapon.DRAGON_WARHAMMER;
		SpecialCounterPlugin.Weapon bgs = SpecialCounterPlugin.Weapon.BANDOS_GODSWORD;
		check(SpecialCounterPlugin.Weapon.of(11380) == dwh && SpecialCounterPlugin.Weapon.of(8134) == bgs
			&& SpecialCounterPlugin.Weapon.of(11185) == bgs, "weapons: the warhammer, the godsword and its ornament kit");
		check(SpecialCounterPlugin.Weapon.of(11382) == SpecialCounterPlugin.Weapon.BONE_DAGGER
			&& SpecialCounterPlugin.Weapon.of(11383) == SpecialCounterPlugin.Weapon.DORGESHUUN_CROSSBOW,
			"weapons: the bone dagger and the Dorgeshuun crossbow");
		check(SpecialCounterPlugin.Weapon.of(1305) == null, "weapons: a dragon longsword is not one of them");
		check(dwh.counted(25) == 1 && dwh.counted(0) == 0, "count: the warhammer counts hits, not damage");
		check(bgs.counted(25) == 25 && bgs.counted(0) == 0, "count: the godsword counts damage");
		check(Math.abs(dwh.drainMultiplier(1) - 0.7f) < 1e-6 && dwh.drainMultiplier(0) == 0f,
			"drain: a warhammer hit takes 30%, a miss nothing");
		check(bgs.drainMultiplier(30) == 0f, "drain: the godsword's drain is not tracked as a percentage");
		check(SpecialCounterPlugin.drainPercent(0.7f).equals("30%") && SpecialCounterPlugin.drainPercent(0.49f).equals("51%"),
			"drain: two hits leave 49% - 51% taken");
		check(SpecialCounterPlugin.tooltip(dwh, 1).equals("Dragon warhammer special has hit 1 time.")
			&& SpecialCounterPlugin.tooltip(dwh, 3).equals("Dragon warhammer special has hit 3 times."),
			"tooltip: RuneLite's words for hits");
		check(SpecialCounterPlugin.tooltip(bgs, 40).equals("Bandos godsword special has hit 40 total."),
			"tooltip: and for damage");
		check(SpecialCounterPlugin.colour(0, 5) == 0xFFFFFF && SpecialCounterPlugin.colour(3, 2) == 0xFF0000
			&& SpecialCounterPlugin.colour(3, 3) == 0x00FF00, "threshold: white with none, red under, green at it");

		int[] before = { 1, 5, 100, 0, 0, 120 };
		int[] after = { 1, 5, 100, 0, 0, 120, 1, 14, 160 };
		int[] fresh = SpecialCounterPlugin.newSplats(before, after);
		check(fresh.length == 3 && fresh[1] == 14, "splats: only the one that was not there before is new");
		int[] twice = SpecialCounterPlugin.newSplats(new int[] { 1, 5, 100 }, new int[] { 1, 5, 100, 1, 5, 100 });
		check(twice.length == 3, "splats: an identical second splat is still new (a multiset, not a set)");
		check(SpecialCounterPlugin.specHit(new int[0]) == -1, "hit: no splat is no hit");
		check(SpecialCounterPlugin.specHit(new int[] { 0, 0, 1 }) == 0, "hit: a block is a hit of 0");
		check(SpecialCounterPlugin.specHit(new int[] { 2, 6, 1 }) == -1, "hit: poison is not the special");
		check(SpecialCounterPlugin.specHit(new int[] { 1, 9, 1, 2, 4, 1 }) == 9, "hit: ...even landing beside it");
		check(SpecialCounterPlugin.dropHeight(0) == SpecialCounterPlugin.DROP_START
			&& SpecialCounterPlugin.dropHeight(SpecialCounterPlugin.DROP_CYCLES) == SpecialCounterPlugin.DROP_START + SpecialCounterPlugin.DROP_RISE
			&& SpecialCounterPlugin.dropHeight(5000) == SpecialCounterPlugin.DROP_START + SpecialCounterPlugin.DROP_RISE,
			"drops: they rise, and stop rising");
	}

	// ------------------------------------------------------------------ 4. smelting

	static void smeltingRules() {
		check(SmeltingPlugin.formed("The molten metal cools slowly to form 4 cannonballs.") == 4,
			"cannonballs: the mould's 4");
		check(SmeltingPlugin.formed("The molten metal cools slowly to form 8 cannonballs.") == 8,
			"cannonballs: the double mould's 8");
		check(SmeltingPlugin.formed("The molten metal cools slowly to form some cannonballs.") == -1
			&& SmeltingPlugin.formed("You remove the cannonballs from the mould.") == -1, "cannonballs: anything else is not a count");
		StringBuilder same = new StringBuilder();
		while (same.length() < SmeltingPlugin.FORM_PREFIX.length()) {
			same.append('x');
		}
		check(SmeltingPlugin.formed(same + "4" + SmeltingPlugin.FORM_SUFFIX) == -1,
			"cannonballs: another line ending the same way is not the mould's");
		check(SmeltingPlugin.isSmelting(899, now, 0L) && SmeltingPlugin.isSmelting(827, now, 0L),
			"smelting: the furnace and the pour");
		check(SmeltingPlugin.isSmelting(-1, now, now - 6999) && !SmeltingPlugin.isSmelting(-1, now, now - 7000),
			"smelting: seven seconds after the last item, and no more");
		SkillingSession s = new SkillingSession();
		check(SmeltingPlugin.rows(0, 0, s, now).isEmpty(), "rows: nothing yet is no rows");
		s.record(now);
		List<String[]> rows = SmeltingPlugin.rows(1, 0, s, now);
		check(rows.size() == 1 && rows.get(0)[0].equals("Bars:"), "rows: a bar is a Bars row and no rate yet");
		s.record(now + 1000);
		s.record(now + 2000);
		rows = SmeltingPlugin.rows(2, 4, s, now + 3600000L);
		check(rows.size() == 3 && rows.get(1)[0].equals("Cannonballs:") && rows.get(1)[1].equals("4")
			&& rows.get(2)[0].equals("Actions/hr:") && rows.get(2)[1].equals("3"),
			"rows: bars, cannonballs, and actions an hour once there are three");
	}

	// ------------------------------------------------------------------ 5. the quest list

	static void questRules() {
		check(QuestListPlugin.stateOf(0xFF0000) == QuestListPlugin.NOT_STARTED
			&& QuestListPlugin.stateOf(0xF80000) == QuestListPlugin.NOT_STARTED, "state: red, as the cache or as 15-bit");
		check(QuestListPlugin.stateOf(0xFFFF00) == QuestListPlugin.IN_PROGRESS
			&& QuestListPlugin.stateOf(0xF8F800) == QuestListPlugin.IN_PROGRESS, "state: yellow is in progress");
		check(QuestListPlugin.stateOf(0x00FF00) == QuestListPlugin.COMPLETE
			&& QuestListPlugin.stateOf(0x00F800) == QuestListPlugin.COMPLETE, "state: green is done");
		check(QuestListPlugin.stateOf(0xFF9933) == -1 && QuestListPlugin.stateOf(-1) == -1
			&& QuestListPlugin.stateOf(0xEB981F) == -1, "state: the header orange and the qp gold are none");

		check(!QuestListPlugin.hidden("Cook's Assistant", 2, QuestListPlugin.ALL, ""), "filter: All shows everything");
		check(QuestListPlugin.hidden("Cook's Assistant", 2, QuestListPlugin.NOT_STARTED, "")
			&& !QuestListPlugin.hidden("Cook's Assistant", 2, QuestListPlugin.COMPLETE, ""), "filter: a state shows only itself");
		check(QuestListPlugin.hidden("Cook's Assistant", 2, QuestListPlugin.NOT_COMPLETED, "")
			&& !QuestListPlugin.hidden("Demon Slayer", 1, QuestListPlugin.NOT_COMPLETED, "")
			&& !QuestListPlugin.hidden("Druidic Ritual", 0, QuestListPlugin.NOT_COMPLETED, ""),
			"filter: Not Completed hides only the done");
		check(!QuestListPlugin.hidden("Dragon Slayer", 2, QuestListPlugin.NOT_STARTED, "DRAGON")
			&& QuestListPlugin.hidden("Demon Slayer", 0, QuestListPlugin.NOT_STARTED, "dragon"),
			"search: a match shows whatever the filter says, in any case");

		List<QuestListPlugin.Row> rows = sampleRows(15);
		List<int[]> place = new ArrayList<int[]>();
		List<Integer> hide = new ArrayList<Integer>();
		int bottom = QuestListPlugin.layout(rows, QuestListPlugin.ALL, "", false, place, hide);
		check(hide.isEmpty() && yOf(place, 704) == 72 && yOf(place, 710) == 92 && bottom == 155,
			"layout: All leaves every row where the interface put it: bottom " + bottom);
		place.clear();
		hide.clear();
		bottom = QuestListPlugin.layout(rows, QuestListPlugin.COMPLETE, "", false, place, hide);
		check(hide.size() == 5 && yOf(place, 702) == 27 && yOf(place, 710) == 47 && yOf(place, 711) == 65 && bottom == 80,
			"layout: done only - Cook's moves up under its header, the members' header follows: "
				+ yOf(place, 702) + "/" + yOf(place, 710) + "/" + yOf(place, 711) + " bottom " + bottom);
		place.clear();
		hide.clear();
		bottom = QuestListPlugin.layout(rows, QuestListPlugin.ALL, "zzz", false, place, hide);
		check(hide.size() == 7 && yOf(place, 700) == 9 && yOf(place, 710) == 29 && bottom == 44,
			"layout: an empty section keeps its header: " + yOf(place, 710) + " bottom " + bottom);
		place.clear();
		hide.clear();
		QuestListPlugin.layout(rows, QuestListPlugin.ALL, "", true, place, hide);
		check(yOf(place, 703) == 27 && yOf(place, 701) == 42 && yOf(place, 704) == 57 && yOf(place, 702) == 72,
			"order: by progress - in progress, then not started (alphabetical kept), then done");
		check(yOf(place, 712) == 110 && yOf(place, 713) == 125 && yOf(place, 711) == 140,
			"order: ...and each section on its own");

		List<QuestListPlugin.Row> wide = sampleRows(20);
		place.clear();
		hide.clear();
		QuestListPlugin.layout(wide, QuestListPlugin.COMPLETE, "", false, place, hide);
		int wideBottom = QuestListPlugin.layout(wide, QuestListPlugin.ALL, "", false, new ArrayList<int[]>(), new ArrayList<Integer>());
		check(wideBottom == 190 && yOf(place, 702) == 27 && yOf(place, 711) == 27 + 20 + 5 + 18,
			"layout: the spacing is measured from the rows, not written in: " + yOf(place, 711));
	}

	/** Free: header 700, quests 701-704; members: header 710, quests 711-713. Steps of `step`. */
	static List<QuestListPlugin.Row> sampleRows(int step) {
		List<QuestListPlugin.Row> rows = new ArrayList<QuestListPlugin.Row>();
		rows.add(new QuestListPlugin.Row(700, 9, "Free Quests", -1, true));
		String[] free = { "Black Knights' Fortress", "Cook's Assistant", "Demon Slayer", "Dragon Slayer" };
		int[] freeState = { 0, 2, 1, 0 };
		int y = 27;
		for (int i = 0; i < free.length; i++) {
			rows.add(new QuestListPlugin.Row(701 + i, y, free[i], freeState[i], false));
			y += step;
		}
		int header = y + 5;
		rows.add(new QuestListPlugin.Row(710, header, "Members' Quests", -1, true));
		String[] mem = { "Animal Magnetism", "Big Chompy Bird Hunting", "Druidic Ritual" };
		int[] memState = { 2, 1, 0 };
		y = header + 18;
		for (int i = 0; i < mem.length; i++) {
			rows.add(new QuestListPlugin.Row(711 + i, y, mem[i], memState[i], false));
			y += step;
		}
		// shuffled, as children come in whatever order the interface lists them
		java.util.Collections.reverse(rows);
		return rows;
	}

	static int yOf(List<int[]> place, int id) {
		for (int[] p : place) {
			if (p[0] == id) {
				return p[1];
			}
		}
		return -1;
	}

	// ------------------------------------------------------------------ 6. the content

	static String read(String path) throws Exception {
		File f = new File(CONTENT, path);
		return f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : null;
	}

	static void content() throws Exception {
		String struct = read("scripts/skill_smithing/configs/smelting/smelting.struct");
		if (struct == null) {
			skip("content: no content beside this repo to read the lines from");
			return;
		}
		Matcher m = Pattern.compile("param=productmessage,(.*)").matcher(struct);
		int bars = 0;
		boolean all = true;
		while (m.find()) {
			bars++;
			all &= m.group(1).trim().startsWith(SmeltingPlugin.BAR_PREFIX);
		}
		check(bars >= 9 && all, "smelting: every one of the furnace's " + bars + " bar lines starts \"" + SmeltingPlugin.BAR_PREFIX + "\"");
		String balls = read("scripts/skill_smithing/scripts/smelting/cannonballs.rs2");
		check(balls != null && balls.contains("mes(\"" + SmeltingPlugin.FORM_PREFIX + "<")
			&& balls.contains(">" + SmeltingPlugin.FORM_SUFFIX + "\");"), "smelting: the mould's count line, word for word");
		check(balls != null && balls.contains("mes(\"" + SmeltingPlugin.REMOVE_MESSAGE + "\");"), "smelting: and the line that hands them over");
		String ew = read("scripts/quests/quest_elemental_workshop/scripts/quest_elemental_workshop.rs2");
		check(ew == null || ew.contains("mes(\"" + SmeltingPlugin.BAR_PREFIX), "smelting: the Elemental Workshop's bar says it too");

		String objs = read("pack/obj.pack");
		String specs = read("scripts/skill_combat/scripts/player/player_special_attack.rs2");
		if (objs == null || specs == null) {
			skip("content: no obj.pack or player_special_attack.rs2");
		} else {
			for (SpecialCounterPlugin.Weapon w : SpecialCounterPlugin.Weapon.values()) {
				for (int id : w.objIds) {
					Matcher name = Pattern.compile("(?m)^" + id + "=(\\w+)\\s*$").matcher(objs);
					String n = name.find() ? name.group(1) : null;
					check(n != null && Pattern.compile("case [^:]*\\b" + n + "\\b[^:]*:").matcher(specs).find(),
						"specs: " + w.name + " (" + id + "=" + n + ") has a special attack in the content");
				}
			}
			Matcher skull = Pattern.compile("(?m)^" + NpcAggroAreaPlugin.ICON + "=(\\w+)").matcher(objs);
			check(skull.find() && skull.group(1).equals("skull"), "aggression: the box's icon is the skull");
		}
		String drain = read("scripts/skill_combat/configs/dragon_warhammer.constant");
		check(drain == null || drain.contains("^dwh_defence_drain_pct = " + SpecialCounterPlugin.DWH_DRAIN_PCT),
			"specs: the warhammer drains " + SpecialCounterPlugin.DWH_DRAIN_PCT + "% here too");

		String ql = read("scripts/interfaces/questlist.if");
		ql = ql == null ? null : ql.replace("\r", "");
		if (ql == null) {
			skip("content: no questlist.if");
			return;
		}
		check(ql.contains("text=" + QuestListPlugin.FREE_HEADER + "\n") && ql.contains("text=" + QuestListPlugin.MEMBERS_HEADER + "\n"),
			"quests: the two headers, word for word");
		Matcher rowsAt = Pattern.compile("\\[(\\w+)\\]\\nlayer=com_0\\ntype=text\\nx=\\d+\\ny=(\\d+)").matcher(ql.replace("\r", ""));
		List<Integer> ys = new ArrayList<Integer>();
		while (rowsAt.find()) {
			ys.add(Integer.parseInt(rowsAt.group(2)));
		}
		int last = ys.isEmpty() ? -1 : ys.get(ys.size() - 1);
		check(ys.size() > 100 && ql.contains("scroll=" + (last + 15 + QuestListPlugin.BOTTOM_MARGIN) + "\n"),
			"quests: the list's scroll is its last row plus the margin kept (" + ys.size() + " rows, last at " + last + ")");
		String colours = read("scripts/general/configs/colour.constant");
		if (colours != null) {
			check(QuestListPlugin.stateOf(constant(colours, "red_rgb")) == QuestListPlugin.NOT_STARTED
				&& QuestListPlugin.stateOf(fifteen(constant(colours, "red_rgb"))) == QuestListPlugin.NOT_STARTED,
				"quests: the server's red reads as not started");
			check(QuestListPlugin.stateOf(fifteen(constant(colours, "yellow_rgb"))) == QuestListPlugin.IN_PROGRESS,
				"quests: its yellow as in progress");
			check(QuestListPlugin.stateOf(fifteen(constant(colours, "green_rgb"))) == QuestListPlugin.COMPLETE,
				"quests: its green as done");
		}
		String quests = read("scripts/general/scripts/quests.rs2");
		check(quests == null || quests.contains("if_setcolour($component, ^red_rgb);")
			&& quests.contains("if_setcolour($component, ^yellow_rgb);") && quests.contains("if_setcolour($component, ^green_rgb);"),
			"quests: and those three are what the rows are coloured");
	}

	static int constant(String file, String name) {
		Matcher m = Pattern.compile("\\^" + name + " = 0x([0-9A-Fa-f]+)").matcher(file);
		return m.find() ? Integer.parseInt(m.group(1), 16) : -1;
	}

	/** What the client reads back after IF_SETCOLOUR's five bits a channel. */
	static int fifteen(int rgb) {
		return (rgb >> 19 & 0x1F) << 19 | (rgb >> 11 & 0x1F) << 11 | (rgb >> 3 & 0x1F) << 3;
	}

	// ------------------------------------------------------------------ 7. in the client

	static Client client;
	static PluginManager manager;
	static RecordingFont font;
	static int tick = 1;
	static final int PID = 5;

	static final String[] KEYS = { "npcunaggroarea", "specialcounter", "smelting", "questlist" };
	static final String[] NAMES = { "NPC Aggression Timer", "Special Attack Counter", "Smelting", "Quest List" };
	static final int[] LEVELS = { 28, 28, 15, 28 };

	static void setUp() {
		client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		client.localPid = PID;
		Component.types = new Component[40000];
		Component.data = new byte[40000][];
		font = new RecordingFont(new ArrayList<Drawn>());
		manager = new PluginManager(client, font, font, font);
		client.plugins = manager;
		manager.reload();
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
		manager.onClientTick(tick++);
	}

	static PluginManager.Entry entry(String key) {
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals(key)) {
				return e;
			}
		}
		return null;
	}

	static Plugin plugin(String key) {
		try {
			Field f = PluginManager.Entry.class.getDeclaredField("plugin");
			f.setAccessible(true);
			return (Plugin) f.get(entry(key));
		} catch (Exception e) {
			return null;
		}
	}

	static PluginContext ctx() throws Exception {
		Field f = Plugin.class.getDeclaredField("ctx");
		f.setAccessible(true);
		return (PluginContext) f.get(plugin(KEYS[0]));
	}

	static void only(String key) {
		for (PluginManager.Entry e : manager.getPlugins()) {
			manager.setEnabled(e, e.key.equals(key));
		}
		manager.onClientTick(tick++);
	}

	static void set(String key, String setting, String value) {
		PluginManager.Entry e = entry(key);
		for (PluginConfig.Item item : e.getConfig().getItems()) {
			if (item.key.equals(setting)) {
				e.getConfig().set(item, value);
				return;
			}
		}
		check(false, key + " has a setting called " + setting);
	}

	@SuppressWarnings("unchecked")
	static List<InfoBox> boxes(String key) {
		try {
			Method m = Plugin.class.getDeclaredMethod("getInfoBoxes");
			m.setAccessible(true);
			return new ArrayList<InfoBox>((List<InfoBox>) m.invoke(plugin(key)));
		} catch (Exception e) {
			return new ArrayList<InfoBox>();
		}
	}

	static InfoBox box(String key, String label) {
		for (InfoBox b : boxes(key)) {
			if (label.equals(b.getLabel())) {
				return b;
			}
		}
		return null;
	}

	static AggressionArea.State first(List<AggressionArea.State> states) {
		return states.isEmpty() ? new AggressionArea.State(-1, -1, false, -1, -1, -1) : states.get(0);
	}

	static String txt(String label) {
		InfoBox b = box("specialcounter", label);
		return b == null ? "(no box)" : b.getText();
	}

	static String tip(String label) {
		InfoBox b = box("specialcounter", label);
		return b == null ? "(no box)" : b.getTooltip();
	}

	static void quietNotify() throws Exception {
		Field f = PluginContext.class.getDeclaredField("lastNotify");
		f.setAccessible(true);
		f.setLong(ctx(), 0L);
	}

	static boolean chatSaid(String text) {
		for (String line : client.messageText) {
			if (text.equals(line)) {
				return true;
			}
		}
		return false;
	}

	static void clearChat() {
		java.util.Arrays.fill(client.messageText, null);
	}

	static void pluginList() {
		check(PluginApi.LEVEL == 28 && PluginApi.supports(28) && !PluginApi.supports(29), "api: the client is at level 28");
		for (int i = 0; i < KEYS.length; i++) {
			PluginManager.Entry e = entry(KEYS[i]);
			check(e != null && e.name.equals(NAMES[i]), "list: " + NAMES[i] + " is its own row in the plugin list");
			check(e != null && !e.isEnabled(), "list: " + NAMES[i] + " starts switched off");
			Plugin p = plugin(KEYS[i]);
			jagex2.client.plugin.PluginDescriptor d = p == null ? null
				: p.getClass().getAnnotation(jagex2.client.plugin.PluginDescriptor.class);
			check(d != null && d.apiLevel() == LEVELS[i], "list: " + NAMES[i] + " asks for API level " + LEVELS[i]);
		}
	}

	// ---- the API

	static void api() throws Exception {
		only("npcunaggroarea");
		PluginContext ctx = ctx();
		// Player info as the server writes it: update, op 3 (placed), jump bit, level, z, x, no mask.
		int before = ctx.getTeleportCount();
		client.getPlayerLocal(3, new jagex2.io.Packet(bits(1, 1, 3, 2, 1, 1, 0, 2, 52, 7, 52, 7, 0, 1)));
		check(ctx.getTeleportCount() == before + 1 && ctx.isLastTeleportJump(), "api: a placement is counted, with its jump bit");
		client.getPlayerLocal(3, new jagex2.io.Packet(bits(1, 1, 3, 2, 0, 1, 1, 2, 52, 7, 52, 7, 0, 1)));
		check(ctx.getTeleportCount() == before + 2 && !ctx.isLastTeleportJump() && client.currentLevel == 1,
			"api: ...and one without");
		client.getPlayerLocal(3, new jagex2.io.Packet(bits(1, 1, 1, 2, 2, 3, 0, 1)));
		check(ctx.getTeleportCount() == before + 2, "api: a step is not a placement");
		client.currentLevel = 0;

		ClientNpc npc = npc(7);
		Client.loopCycle = 1000;
		npc.field1178[0] = 1;
		npc.field1177[0] = 12;
		npc.field1179[0] = 1070;
		npc.field1178[1] = 0;
		npc.field1177[1] = 0;
		npc.field1179[1] = 990;
		int[] splats = ctx.getHitsplats(7);
		check(splats.length == 3 && splats[0] == 1 && splats[1] == 12 && splats[2] == 1000,
			"api: an npc's splats still showing, with the cycle each appeared: " + java.util.Arrays.toString(splats));
		check(ctx.getHitsplats(8).length == 0 && ctx.getHitsplats(-1).length == 0, "api: nobody there has none");
		java.util.Arrays.fill(npc.field1179, 0);
		check(ctx.getClientCycle() == 1000, "api: the client's cycle");

		questInterface();
		client.selectedTab = 2;
		client.tabInterfaceId[2] = QuestListPlugin.QUESTLIST;
		client.sidebarInterfaceId = -1;
		int[] kids = ctx.getSidebarChildren(QuestListPlugin.LIST);
		check(kids != null && kids.length == 9, "api: the quest list's rows, as children of its scroll layer");
		int[] at = ctx.getSidebarComponentPlace(711);
		check(at != null && at[0] == 7 && at[1] == 110, "api: a row's place in its layer, before any move");
		check(ctx.getSidebarComponentColour(703) == 0xF8F800, "api: a row's colour, as the server set it");
		client.tabInterfaceId[2] = 3213;
		check(ctx.getSidebarChildren(QuestListPlugin.LIST) == null && ctx.getSidebarComponentColour(703) == -1,
			"api: off the panel, nothing of it is read");
		client.tabInterfaceId[2] = QuestListPlugin.QUESTLIST;
		client.sidebarInterfaceId = 3213;
		check(ctx.getSidebarChildren(QuestListPlugin.LIST) == null, "api: nor under an interface opened over the tab");
		client.sidebarInterfaceId = -1;
	}

	/** Pairs of (value, width), packed most significant bit first, as Packet.gBit reads them. */
	static byte[] bits(int... pairs) {
		byte[] out = new byte[16];
		int pos = 0;
		for (int i = 0; i < pairs.length; i += 2) {
			for (int b = pairs[i + 1] - 1; b >= 0; b--, pos++) {
				if ((pairs[i] >> b & 1) != 0) {
					out[pos >> 3] |= (byte) (0x80 >> (pos & 7));
				}
			}
		}
		return out;
	}

	static ClientNpc npc(int slot) {
		NpcType type = new NpcType();
		type.field1455 = "Kalphite Queen";
		type.field1442 = 5;
		type.field1431 = 1158;
		ClientNpc npc = new ClientNpc();
		npc.field1370 = type;
		npc.field1157 = 53 * 128 + 64;
		npc.field1158 = 52 * 128 + 64;
		client.npcs[slot] = npc;
		boolean listed = false;
		for (int i = 0; i < client.npcCount; i++) {
			listed |= client.npcIds[i] == slot;
		}
		if (!listed) {
			client.npcIds[client.npcCount++] = slot;
		}
		return npc;
	}

	// ---- the aggression timer

	static void place(int x, int z) {
		client.sceneBaseTileX = x - 52;
		client.sceneBaseTileZ = z - 52;
		Client.localPlayer.routeTileX[0] = 52;
		Client.localPlayer.routeTileZ[0] = 52;
	}

	static void teleport(int x, int z, boolean jump) {
		client.localTeleports++;
		client.localTelejump = jump;
		place(x, z);
	}

	static void aggroPlugin() throws Exception {
		only("npcunaggroarea");
		set("npcunaggroarea", "npcUnaggroAlwaysActive", "true");
		NpcAggroAreaPlugin p = (NpcAggroAreaPlugin) plugin("npcunaggroarea");
		client.currentLevel = 0;
		place(3200, 3200);
		manager.onGameTick();
		InfoBox b = box("npcunaggroarea", "Aggro");
		check(b != null && b.getText().equals("?") && b.getTooltip().equals(NpcAggroAreaPlugin.UNCALIBRATED_TOOLTIP),
			"aggression: before anything is known it says so");
		place(3201, 3200);
		manager.onGameTick();
		teleport(3300, 3200, true);
		manager.onGameTick();
		check(p.area.calibrated() && p.area.states.size() == 2, "aggression: a far same-level jump keeps both answers");
		b = box("npcunaggroarea", "Aggro");
		check(b != null && b.getText().equals("10:00"), "aggression: ...and counts down from ten minutes: " + (b == null ? null : b.getText()));
		place(3330, 3200);
		manager.onGameTick();
		check(p.area.states.size() == 1, "aggression: walking out of everywhere settles it");
		client.currentLevel = 1;
		teleport(2800, 3200, true);
		manager.onGameTick();
		client.currentLevel = 0;
		teleport(2800, 3200, true);
		manager.onGameTick();
		AggressionArea.State s = first(p.area.states);
		check(p.area.states.size() == 1 && s.ticks == 1 && s.x0 == 2800, "aggression: a ladder (another level, same tile) is no reset: " + s);
		client.currentLevel = 1;
		teleport(2800, 9600, true);
		manager.onGameTick();
		s = first(p.area.states);
		check(p.area.states.size() == 1 && s.ticks == 0 && s.x1 == 2800 && s.z1 == 9600,
			"aggression: a level change far off is a jump - one answer, both boxes here: " + s);
		for (int i = 0; i < 900; i++) {
			manager.onGameTick();
		}
		b = box("npcunaggroarea", "Aggro");
		check(b != null && b.getText().equals("1:00") && b.getTextColour() == SkillingBox.WHITE,
			"aggression: a minute left, after 900 ticks: " + (b == null ? null : b.getText()));
		manager.onGameTick();
		b = box("npcunaggroarea", "Aggro");
		check(b != null && b.getTextColour() == NpcAggroAreaPlugin.RED, "aggression: under a minute it goes red");
		set("npcunaggroarea", "notifyExpire", "true");
		quietNotify();
		clearChat();
		for (int i = 0; i < 99; i++) {
			manager.onGameTick();
		}
		check(box("npcunaggroarea", "Aggro") == null && p.area.expired(), "aggression: at ten minutes the box goes");
		check(chatSaid(NpcAggroAreaPlugin.EXPIRED), "aggression: ...with RuneLite's notification, if asked for");
		quietNotify();
		clearChat();
		manager.onGameTick();
		check(!chatSaid(NpcAggroAreaPlugin.EXPIRED), "aggression: ...once");

		place(2810, 9600);
		manager.onGameTick();
		place(2811, 9600);
		manager.onGameTick();
		b = box("npcunaggroarea", "Aggro");
		check(b != null && b.getText().equals("10:00"), "aggression: walking out restarts it: " + (b == null ? null : b.getText()));
		place(3000, 3600);
		teleport(3000, 3600, true);
		manager.onGameTick();
		check(box("npcunaggroarea", "Aggro") == null, "aggression: no box in the Wilderness, where npcs never tire");
		teleport(2811, 9600, true);
		manager.onGameTick();
		manager.onGameTick();

		String saved = p.area.save();
		client.ingame = false;
		manager.onClientTick(tick++);
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		place(2811, 9600);
		manager.onClientTick(tick++);
		manager.onGameTick();
		check(p.area.calibrated() && first(p.area.states).ticks == Integer.parseInt(saved.split(";")[3].split(",")[5]) + 1,
			"aggression: logging out and in on the same tile picks up where it was");
		client.ingame = false;
		manager.onClientTick(tick++);
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		place(2900, 9600);
		manager.onClientTick(tick++);
		manager.onGameTick();
		check(!p.area.calibrated(), "aggression: logging in somewhere else starts blind - the save was not for here");
		set("npcunaggroarea", "npcUnaggroAlwaysActive", "false");
		set("npcunaggroarea", "npcUnaggroNames", "kalphite*");
		npc(7);
		manager.onGameTick();
		check(box("npcunaggroarea", "Aggro") != null, "aggression: shown with a named npc in view");
		client.npcCount = 0;
		manager.onGameTick();
		check(box("npcunaggroarea", "Aggro") == null, "aggression: and not without");
		manager.setEnabled(entry("npcunaggroarea"), false);
	}

	// ---- special attacks

	static int energy = 1000;

	static void worn(int objId) {
		Component worn = Component.types[AmmoItems.WORN];
		if (worn == null) {
			worn = new Component();
			worn.id = AmmoItems.WORN;
			worn.type = 2;
			worn.width = 3;
			worn.height = 5;
			worn.invSlotObjId = new int[14];
			worn.invSlotObjCount = new int[14];
			worn.invSlotOffsetX = new int[20];
			worn.invSlotOffsetY = new int[20];
			Component.types[AmmoItems.WORN] = worn;
		}
		worn.invSlotObjId[AmmoItems.SLOT_WEAPON] = objId + 1;
		worn.invSlotObjCount[AmmoItems.SLOT_WEAPON] = 1;
	}

	static void splat(ClientNpc npc, int type, int amount) {
		npc.method353(Client.loopCycle, amount, type);
	}

	/** A spec on the tick it is used: energy down. Then the npc's splat lands `delay` ticks on. */
	static void spec(ClientNpc npc, int type, int amount, int delay) {
		energy -= 250;
		client.varps[jagex2.client.StatusOrbs.VARP_SA_ENERGY] = energy;
		gameTick();
		for (int i = 1; i <= 3; i++) {
			if (i == delay) {
				splat(npc, type, amount);
			}
			gameTick();
		}
		energy = 1000;
		client.varps[jagex2.client.StatusOrbs.VARP_SA_ENERGY] = energy;
		gameTick();
	}

	static void gameTick() {
		Client.loopCycle += 30;
		manager.onGameTick();
	}

	static void specPlugin() throws Exception {
		only("specialcounter");
		SpecialCounterPlugin p = (SpecialCounterPlugin) plugin("specialcounter");
		client.npcCount = 0;
		ClientNpc kq = npc(7);
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		Client.localPlayer.field1156 = 7;
		client.varps[jagex2.client.StatusOrbs.VARP_SA_ENERGY] = energy;
		worn(11380);
		gameTick();

		spec(kq, 1, 12, 2);
		InfoBox b = box("specialcounter", "Spec");
		check(b != null && b.getText().equals("1") && b.getTooltip().equals("Dragon warhammer special has hit 1 time."),
			"specs: a warhammer hit is counted once, whatever it hit for");
		InfoBox d = box("specialcounter", "Def");
		check(d != null && d.getText().equals("30%") && d.getTooltip().equals("Opponent defence has been reduced by 30%."),
			"specs: ...and its drain shown");
		check(p.drops.size() == 1 && p.drops.get(0)[1] == 1 && p.drops.get(0)[2] == 11380, "specs: a number rises off you");
		spec(kq, 0, 0, 2);
		b = box("specialcounter", "Spec");
		check(b != null && b.getText().equals("1") && txt("Def").equals("30%"),
			"specs: a missed special counts nothing and drains nothing");
		check(p.drops.size() == 1, "specs: ...and no number rises for a miss, unless asked");
		spec(kq, 1, 3, 1);
		check(txt("Spec").equals("1"), "specs: a splat a tick early is not the special's");
		spec(kq, 1, 3, 3);
		check(txt("Spec").equals("1"), "specs: nor one a tick late");
		splat(kq, 1, 7);
		gameTick();
		spec(kq, 1, 0, 0);
		check(txt("Spec").equals("1"), "specs: a splat from before the special is not counted again");
		spec(kq, 2, 6, 2);
		check(txt("Spec").equals("1"), "specs: a poison splat is not the special");
		spec(kq, 1, 15, 2);
		check(txt("Spec").equals("2") && tip("Spec").endsWith("2 times.")
			&& txt("Def").equals("51%"), "specs: two hits, 51% drained");

		set("specialcounter", "dragonWarhammerThreshold", "3");
		quietNotify();
		clearChat();
		spec(kq, 1, 15, 2);
		b = box("specialcounter", "Spec");
		check(b != null && b.getTextColour() == 0x00FF00, "specs: reaching the threshold turns it green");
		check(!chatSaid("Dragon warhammer special attack threshold reached!"), "specs: ...and says nothing unless asked");
		set("specialcounter", "thresholdNotification", "true");
		set("specialcounter", "dragonWarhammerThreshold", "4");
		quietNotify();
		clearChat();
		spec(kq, 1, 15, 2);
		check(chatSaid("Dragon warhammer special attack threshold reached!"), "specs: asked, it says so");

		worn(8134);
		spec(kq, 1, 20, 2);
		spec(kq, 1, 15, 2);
		InfoBox bgs = null;
		for (InfoBox x : boxes("specialcounter")) {
			if (x.getName().equals("Bandos godsword")) {
				bgs = x;
			}
		}
		check(bgs != null && bgs.getText().equals("35") && bgs.getTooltip().equals("Bandos godsword special has hit 35 total."),
			"specs: the godsword's box adds up its damage");
		worn(1305);
		int count = boxes("specialcounter").size();
		int dropped = p.drops.size();
		spec(kq, 1, 20, 2);
		check(boxes("specialcounter").size() == count && p.drops.size() == dropped, "specs: another weapon's special is none of these");
		worn(11380);
		Client.localPlayer.field1156 = PID + 32768 + 1;
		spec(kq, 1, 20, 2);
		check(txt("Spec").equals("4"), "specs: a special on a player is not counted: " + txt("Spec"));

		ClientNpc other = npc(8);
		Client.localPlayer.field1156 = 8;
		spec(other, 1, 9, 2);
		b = box("specialcounter", "Spec");
		check(b != null && b.getText().equals("1") && txt("Def").equals("30%"),
			"specs: a new npc starts the count again");
		manager.onNpcDespawned(1158, "Kalphite Queen", false, 0, 0, 8);
		check(box("specialcounter", "Spec") != null, "specs: an npc walking off keeps the count");
		manager.onNpcDespawned(1158, "Kalphite Queen", true, 0, 0, 8);
		check(boxes("specialcounter").isEmpty(), "specs: its death clears it");
		client.npcCount = 0;
		manager.setEnabled(entry("specialcounter"), false);
	}

	// ---- smelting

	static List<Drawn> frame() {
		font.rows.clear();
		int[] pixels = new int[512 * 334];
		Pix2D.bind(512, 334, pixels);
		manager.renderOverlays(512, 334, Overlay.LAYER_SCREEN);
		return new ArrayList<Drawn>(font.rows);
	}

	static Drawn find(List<Drawn> rows, String text) {
		for (Drawn d : rows) {
			if (d.text.equals(text)) {
				return d;
			}
		}
		return null;
	}

	static String value(String label) {
		List<Drawn> rows = frame();
		Drawn l = find(rows, label);
		if (l == null) {
			return null;
		}
		for (Drawn d : rows) {
			if (d != l && d.y == l.y && d.x > l.x) {
				return d.text;
			}
		}
		return null;
	}

	static void chat(String line) {
		manager.onChatMessage("", line, 0);
	}

	static void smeltingPlugin() {
		only("smelting");
		Client.localPlayer.field1171 = -1;
		check(find(frame(), "Smelting") == null && find(frame(), "NOT smelting") == null, "smelting: no box before the first bar");
		chat("You retrieve a bar of bronze.");
		Drawn t = find(frame(), "Smelting");
		check(t != null && t.colour == SkillingBox.GREEN && "1".equals(value("Bars:")), "smelting: a bar - Smelting, Bars: 1");
		chat("You retrieve a bar of gold from the furnace.");
		chat("The ore is too impure and you fail to refine it.");
		manager.onChatMessage("Bob", "You retrieve a bar of iron.", 2);
		check("2".equals(value("Bars:")), "smelting: gold counts, a failed iron and a player's chat do not");
		check(value("Cannonballs:") == null, "smelting: no cannonball row before a cannonball");
		chat("The molten metal cools slowly to form 4 cannonballs.");
		check(value("Cannonballs:") == null, "smelting: the balls are not yours until the mould is emptied");
		chat("You remove the cannonballs from the mould.");
		chat("The molten metal cools slowly to form 8 cannonballs.");
		chat("You remove the cannonballs from the mould.");
		check("12".equals(value("Cannonballs:")), "smelting: four from the mould, eight from the double: 12");
		chat("You remove the cannonballs from the mould.");
		check("12".equals(value("Cannonballs:")), "smelting: a second remove line is not more balls");
		now += 7000;
		check(find(frame(), "NOT smelting") != null, "smelting: seven seconds with nothing - NOT smelting");
		Client.localPlayer.field1171 = 899;
		check(find(frame(), "Smelting") != null, "smelting: at the furnace again, smelting");
		Client.localPlayer.field1171 = -1;
		now += 5 * 60000L;
		manager.onGameTick();
		check(find(frame(), "NOT smelting") == null, "smelting: five minutes later the session is gone");
		chat("You retrieve a bar of runite.");
		client.ingame = false;
		manager.onClientTick(tick++);
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		manager.onClientTick(tick++);
		check(find(frame(), "Smelting") == null, "smelting: and logging out clears it");
		manager.setEnabled(entry("smelting"), false);
	}

	// ---- the quest list

	static final String[] FREE = { "Black Knights' Fortress", "Cook's Assistant", "Demon Slayer", "Dragon Slayer" };
	static final int[] FREE_COLOUR = { 0xF80000, 0x00F800, 0xF8F800, 0xFF0000 };
	static final String[] MEMBERS = { "Animal Magnetism", "Big Chompy Bird Hunting", "Druidic Ritual" };
	static final int[] MEMBERS_COLOUR = { 0x00F800, 0xF8F800, 0xF80000 };

	/** questlist.if's shape: 638 holds 639 at 4,46; 639 holds the headers and the rows. */
	static void questInterface() {
		Component list = new Component();
		list.id = QuestListPlugin.LIST;
		list.layer = QuestListPlugin.QUESTLIST;
		list.type = 0;
		list.width = 167;
		list.height = 100;
		list.scroll = 161;
		List<int[]> kids = new ArrayList<int[]>();
		text(700, "Free Quests", 0xFF9933, false);
		kids.add(new int[] { 700, 10, 9 });
		for (int i = 0; i < FREE.length; i++) {
			text(701 + i, FREE[i], FREE_COLOUR[i], true);
			kids.add(new int[] { 701 + i, 7, 27 + 15 * i });
		}
		text(710, "Members' Quests", 0xFF9933, false);
		kids.add(new int[] { 710, 10, 92 });
		for (int i = 0; i < MEMBERS.length; i++) {
			text(711 + i, MEMBERS[i], MEMBERS_COLOUR[i], true);
			kids.add(new int[] { 711 + i, 7, 110 + 15 * i });
		}
		list.children = new int[kids.size()];
		list.childX = new int[kids.size()];
		list.childY = new int[kids.size()];
		for (int i = 0; i < kids.size(); i++) {
			list.children[i] = kids.get(i)[0];
			list.childX[i] = kids.get(i)[1];
			list.childY[i] = kids.get(i)[2];
		}
		Component.types[QuestListPlugin.LIST] = list;
		Component root = new Component();
		root.id = QuestListPlugin.QUESTLIST;
		root.layer = QuestListPlugin.QUESTLIST;
		root.type = 0;
		root.width = 190;
		root.height = 261;
		root.children = new int[] { QuestListPlugin.LIST };
		root.childX = new int[] { 4 };
		root.childY = new int[] { 46 };
		Component.types[QuestListPlugin.QUESTLIST] = root;
		Component other = new Component();
		other.id = 3213;
		other.layer = 3213;
		other.type = 0;
		other.width = 190;
		other.height = 261;
		other.children = new int[0];
		other.childX = new int[0];
		other.childY = new int[0];
		Component.types[3213] = other;
	}

	static Component text(int id, String text, int colour, boolean row) {
		Component com = new Component();
		com.id = id;
		com.layer = QuestListPlugin.QUESTLIST;
		com.type = 4;
		com.text = text;
		com.colour = colour;
		com.width = 152;
		com.height = 15;
		if (row) {
			com.buttonType = 1;
			com.option = "Read Journal @lre@" + text;
		}
		Component.types[id] = com;
		return com;
	}

	/** What the client's own menu offers at a point of the side panel, top row first. */
	static List<String> menuAt(int x, int y) throws Exception {
		client.menuSize = 0;
		Method m = Client.class.getDeclaredMethod("addPluginSidebarOptions", int.class, int.class);
		m.setAccessible(true);
		m.invoke(client, x, y);
		client.handleInterfaceInput(0, Component.types[QuestListPlugin.QUESTLIST], 1, 0, 0, x, y);
		List<String> out = new ArrayList<String>();
		for (int i = client.menuSize - 1; i >= 0; i--) {
			out.add(client.menuOption[i]);
		}
		return out;
	}

	/** Pick a row of the menu just built, as a click on it would. */
	static boolean pick(String option) {
		for (int i = 0; i < client.menuSize; i++) {
			if (option.equals(client.menuOption[i])) {
				client.useMenuOption(i);
				return true;
			}
		}
		return false;
	}

	static void frameTick() {
		manager.onClientTick(tick++);
	}

	static boolean near(int a, int b) {
		for (int shift = 0; shift <= 16; shift += 8) {
			if (Math.abs((a >> shift & 0xFF) - (b >> shift & 0xFF)) > 2) {
				return false;
			}
		}
		return true;
	}

	static int moved(int id) {
		return Component.types[id].field741;
	}

	static void questPlugin() throws Exception {
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		questInterface();
		client.selectedTab = 2;
		client.tabInterfaceId[2] = QuestListPlugin.QUESTLIST;
		client.sidebarInterfaceId = -1;
		only("questlist");
		QuestListPlugin p = (QuestListPlugin) plugin("questlist");
		frameTick();
		check(!manager.isComponentHidden(701) && moved(704) == 0 && Component.types[QuestListPlugin.LIST].scroll == 161,
			"quests: showing All, the list is the server's own");
		int fx = QuestListPlugin.FILTER_X + 4;
		int fy = QuestListPlugin.BUTTON_Y + 4;
		List<String> menu = menuAt(fx, fy);
		check(!menu.isEmpty() && menu.get(0).equals("Show Not Completed") && menu.size() == 5,
			"quests: the filter's left click is the next filter, and the rest are on the menu: " + menu);
		check(client.menuAction[client.menuSize - 1] == Client.PLUGIN_SIDEBAR_ACTION, "quests: ...as the plugin's own rows");
		check(pick("Show Completed") && p.filter == QuestListPlugin.COMPLETE, "quests: choosing Completed");
		frameTick();
		check(manager.isComponentHidden(701) && manager.isComponentHidden(703) && !manager.isComponentHidden(702)
			&& manager.isComponentHidden(713), "quests: only the done are left");
		check(moved(702) == -15 && moved(710) == -45 && moved(711) == -45,
			"quests: closed up - Cook's under its header, the members' header after it: " + moved(702) + "/" + moved(710));
		check(Component.types[QuestListPlugin.LIST].scroll == 100, "quests: the scroll no longer runs past the list");
		List<String> at = menuAt(4 + 7 + 10, 46 + 27 + 7);
		check(at.contains("Read Journal @lre@Cook's Assistant") && !at.contains("Read Journal @lre@Black Knights' Fortress"),
			"quests: the click where the first row was is Cook's Assistant's now: " + at);
		at = menuAt(4 + 7 + 10, 46 + 65 + 7);
		check(at.contains("Read Journal @lre@Animal Magnetism"), "quests: a moved row answers where it is drawn: " + at);
		at = menuAt(4 + 7 + 10, 46 + 72 + 7);
		check(!at.contains("Read Journal @lre@Dragon Slayer"), "quests: a hidden row does not answer at all: " + at);

		int[] px = new int[190 * 261];
		Pix2D.bind(190, 261, px);
		manager.renderOverlays(190, 261, Overlay.LAYER_SIDEBAR);
		int r = QuestListPlugin.BUTTON_SIZE / 2;
		int centre = px[(QuestListPlugin.BUTTON_Y + r) * 190 + QuestListPlugin.FILTER_X + r];
		check(near(centre, QuestListPlugin.STATE_COLOURS[QuestListPlugin.COMPLETE]),
			"quests: the filter button is drawn in the filter's colour: " + Integer.toHexString(centre));

		set("questlist", "order", QuestListPlugin.ORDER_PROGRESS);
		menuAt(fx, fy);
		pick("Show All");
		frameTick();
		check(moved(703) == -30 && moved(701) == 15 && moved(702) == 30,
			"quests: by progress - Demon Slayer first, Cook's last: " + moved(703) + "/" + moved(701) + "/" + moved(702));
		set("questlist", "order", QuestListPlugin.ORDER_GAME);
		menuAt(fx, fy);
		pick("Show Completed");
		frameTick();

		int sx = QuestListPlugin.SEARCH_X + 4;
		menu = menuAt(sx, fy);
		check(menu.size() == 1 && menu.get(0).equals(QuestListPlugin.MENU_SEARCH), "quests: the lens offers a search: " + menu);
		pick(QuestListPlugin.MENU_SEARCH);
		check(client.showSocialInput && client.socialInputType == Client.PLUGIN_INPUT, "quests: ...in the game's own input box");
		client.socialInput = "drag";
		frameTick();
		check(!manager.isComponentHidden(704) && manager.isComponentHidden(702) && moved(704) == -45,
			"quests: the list narrows as it is typed, whatever the filter: " + moved(704));
		client.showSocialInput = false;
		manager.onTextInput("drag");
		frameTick();
		check(p.search.equals("drag") && !manager.isComponentHidden(704), "quests: Enter keeps the search");
		menu = menuAt(sx, fy);
		check(menu.size() == 2 && menu.get(0).equals(QuestListPlugin.MENU_CLEAR), "quests: and the lens can clear it: " + menu);
		pick(QuestListPlugin.MENU_CLEAR);
		frameTick();
		check(p.search.isEmpty() && manager.isComponentHidden(704), "quests: cleared, the filter is back");
		menuAt(sx, fy);
		pick(QuestListPlugin.MENU_SEARCH);
		client.socialInput = "cook";
		frameTick();
		check(manager.isComponentHidden(711), "quests: typing again narrows it again");
		client.showSocialInput = false;
		frameTick();
		check(p.search.isEmpty() && !manager.isComponentHidden(711), "quests: closed without Enter, the search goes");
		check(menuAt(60, 30).isEmpty(), "quests: the plugin's rows are only over its buttons");

		client.tabInterfaceId[2] = 3213;
		frameTick();
		check(menuAt(fx, fy).isEmpty(), "quests: with another tab up, no buttons");
		client.tabInterfaceId[2] = QuestListPlugin.QUESTLIST;
		frameTick();

		// IF_SETTAB unloads the tab, so the next show is a fresh object: it is laid out again, and
		// the plugin putting things back never touches what the server has set on the new one.
		Component old702 = Component.types[702];
		Component fresh = text(702, "Cook's Assistant", 0x00F800, true);
		frameTick();
		check(fresh.field741 == -15, "quests: a reloaded row is laid out again");
		Component fresh2 = text(702, "Cook's Assistant", 0x00F800, true);
		fresh2.field741 = 7;
		manager.setEnabled(entry("questlist"), false);
		check(fresh2.field741 == 7, "quests: stopping never touches a row reloaded since (the server's own offset kept)");
		check(fresh.field741 == -15 && old702 != fresh, "quests: (the objects it did move are not the panel's any more)");
		check(moved(711) == 0 && moved(710) == 0 && Component.types[QuestListPlugin.LIST].scroll == 161
			&& !manager.isComponentHidden(701), "quests: stopping puts back every row, the header and the scroll");
		client.selectedTab = 3;
		client.tabInterfaceId[2] = -1;
	}

	// ------------------------------------------------------------------ the recording font

	static final class Drawn {

		final int x;
		final int y;
		final int colour;
		final String text;

		Drawn(int x, int y, int colour, String text) {
			this.x = x;
			this.y = y;
			this.colour = colour;
			this.text = text;
		}
	}

	static final class RecordingFont extends PixFont {

		final List<Drawn> rows;

		RecordingFont(List<Drawn> rows) {
			this.rows = rows;
			this.height = 12;
			java.util.Arrays.fill(this.charAdvance, 4);
		}

		public int stringWid(String text) {
			return text == null ? 0 : text.length() * 4;
		}

		public int stringWidTag(String text) {
			return this.stringWid(text);
		}

		public void drawStringTag(int colour, int x, int y, boolean shadow, String text) {
			this.rows.add(new Drawn(x, y, colour, text));
		}

		public void drawString(int x, int colour, int y, String text) {
			this.rows.add(new Drawn(x, y, colour, text));
		}
	}
}
