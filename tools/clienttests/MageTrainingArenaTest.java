/*
 * Headless test for the Mage Training Arena plugin.
 *
 * WHAT THIS GUARDS. The arena is this game's own (content's area_mage_training_arena) and sends the
 * client nothing about itself: the alchemy values and the bonus shape are rotations on map_clock,
 * and the plugin learns them from the game's own lines. So everything it shows is arithmetic on
 * numbers copied out of the scripts - a value table one place out, a round of 60 ticks instead of
 * 100, a maze's exit a square off - and every one of those still draws a tidy outline on the wrong
 * cupboard. The rules and the clock are driven by hand against a pretend server; the maze solver is
 * run on all ten mazes against the walls in the content's own map; the plugin is driven through the
 * real PluginManager in a Client; and the ids, coords, values and lines are read back out of
 * DeathPlateau-Content when it is beside this repo.
 */
package jagex2.client.plugin.builtin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;

import jagex2.client.Client;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginApi;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;
import jagex2.dash3d.CollisionMap;

public class MageTrainingArenaTest {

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

	interface Section {
		void run() throws Exception;
	}

	/**
	 * One numbered section, and an exception in it is a FAIL that names the section rather than a
	 * crash: a clock left with nothing to say (likely() -1) used to index an array with it and end
	 * the run with a stack trace and no check named.
	 */
	static void section(String title, Section body) {
		System.out.println(title);
		try {
			body.run();
		} catch (Throwable e) {
			check(false, title + " threw " + e);
		}
		System.out.println();
	}

	public static void main(String[] args) throws Exception {
		section("1. the alchemy rules", MageTrainingArenaTest::alchemyRules);
		section("2. the rotation clock", MageTrainingArenaTest::clock);
		section("3. the enchantment and graveyard rules", MageTrainingArenaTest::enchantAndGrave);
		section("4. the maze", MageTrainingArenaTest::maze);
		section("5. the ten mazes against the content's map", MageTrainingArenaTest::mazesOnTheMap);
		section("6. through the plugin", MageTrainingArenaTest::plugin);
		section("7. against the content", MageTrainingArenaTest::content);
		if (fails == 0) {
			System.out.println("ALL PASS" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		} else {
			System.out.println(fails + " FAILED");
		}
		System.exit(fails == 0 ? 0 : 1);
	}

	// ------------------------------------------------------------------ 1

	static void alchemyRules() {
		int[] round0 = new int[5];
		for (int s = 0; s < 5; s++) {
			round0[s] = MageTrainingArenaPlugin.alchValue(s, 0);
		}
		check(java.util.Arrays.equals(round0, new int[] { 1, 5, 8, 15, 30 }),
			"round 0: boots 1, kiteshield 5, helm 8, emerald 15, longsword 30 (~mta_alch_value_for)");
		check(MageTrainingArenaPlugin.alchValue(4, 1) == 1 && MageTrainingArenaPlugin.alchValue(3, 1) == 30,
			"a round on, every value moves one item back: the longsword drops to 1, the emerald is worth 30");
		boolean best = true;
		for (int r = 0; r < 10; r++) {
			best &= MageTrainingArenaPlugin.alchValue(MageTrainingArenaPlugin.bestSlot(r), r) == 30;
		}
		check(best, "the best item is the one worth 30, round after round");
		check(MageTrainingArenaPlugin.freeSlot(0) == 0 && MageTrainingArenaPlugin.freeSlot(1) == 2
			&& MageTrainingArenaPlugin.freeSlot(3) == 1 && MageTrainingArenaPlugin.freeSlot(4) == 3,
			"the free item is (2 x round) % 5 (~mta_alch_free_slot)");
		boolean back = true;
		for (int r = 0; r < 5; r++) {
			for (int s = 0; s < 5; s++) {
				back &= MageTrainingArenaPlugin.roundFor(s, MageTrainingArenaPlugin.alchValue(s, r)) == r;
			}
		}
		check(back, "any item's value names the round it was read in");
		check(MageTrainingArenaPlugin.roundFor(2, 7) == -1 && MageTrainingArenaPlugin.roundFor(0, 0) == -1,
			"a value that is none of the five names nothing");
		check(MageTrainingArenaPlugin.cupboardLabel(0, 0).equals("1 (free)") && MageTrainingArenaPlugin.cupboardLabel(4, 0).equals("30")
			&& MageTrainingArenaPlugin.cupboardLabel(2, 1).equals("15 (free)"),
			"a cupboard's label is its item's value, and (free) on the item that costs no runes");
		check(MageTrainingArenaPlugin.alchSlotByName("Emerald") == 3 && MageTrainingArenaPlugin.alchSlotByName("Rune longsword") == 4
			&& MageTrainingArenaPlugin.alchSlotByName("Leather boots") == 0 && MageTrainingArenaPlugin.alchSlotByName("Coins") == -1,
			"the room's items by the names the cupboard's line uses");
		Matcher m = MageTrainingArenaPlugin.FOUND.matcher("You find Emerald. It is worth 15 coins to the arena right now, and costs no runes to alchemise.");
		check(m.matches() && m.group(1).equals("Emerald") && m.group(2).equals("15") && m.group(3) != null,
			"the cupboard's line read: the item, its value and the free note");
		m = MageTrainingArenaPlugin.FOUND.matcher("You find Rune longsword. It is worth 30 coins to the arena right now.");
		check(m.matches() && m.group(1).equals("Rune longsword") && m.group(3) == null, "and without the note");
		check(!MageTrainingArenaPlugin.FOUND.matcher("The cupboard is empty.").matches(), "an empty cupboard says nothing about the round");
	}

	// ------------------------------------------------------------------ 2

	/** A pretend server: map_clock is the client's tick plus a constant nobody tells the client. */
	static int truth(int period, int positions, int offset, int tick) {
		return Math.floorMod(Math.floorDiv(tick + offset, period), positions);
	}

	static void clock() {
		MageTrainingArenaPlugin.RotationClock c = new MageTrainingArenaPlugin.RotationClock(100, 5);
		check(c.likely(1000) == -1 && !c.pinned(), "before any reading it knows nothing");
		int offset = 4321;
		int t0 = 1000;
		c.observe(t0, truth(100, 5, offset, t0), true);
		check(c.likely(t0) == truth(100, 5, offset, t0), "one reading: the round is known there and then");
		check(!c.pinned() && c.uncertainty() > 90, "but not when it turns over - a round wide (" + c.uncertainty() + ")");

		// Readings every seven ticks, as cupboards are searched and items alchemised.
		boolean pinnedBeforeChange = false;
		int firstChange = -1;
		for (int t = t0 + 7; t < t0 + 400; t += 7) {
			if (firstChange < 0 && truth(100, 5, offset, t) != truth(100, 5, offset, t0)) {
				firstChange = t;
			}
			if (firstChange < 0 && c.pinned()) {
				pinnedBeforeChange = true;
			}
			c.observe(t, truth(100, 5, offset, t), true);
		}
		check(!pinnedBeforeChange, "it does not claim to know the change before it has seen one");
		check(c.pinned() && c.uncertainty() <= MageTrainingArenaPlugin.PINNED,
			"after readings either side of a change, it is known to " + c.uncertainty() + " ticks");
		int wrong = 0;
		int wrongAwayFromChange = 0;
		for (int t = t0 + 400; t < t0 + 2400; t++) {
			int want = truth(100, 5, offset, t);
			if (c.likely(t) != want) {
				wrong++;
				boolean nearChange = truth(100, 5, offset, t - 4) != want || truth(100, 5, offset, t + 4) != want;
				if (!nearChange) {
					wrongAwayFromChange++;
				}
			}
		}
		check(wrongAwayFromChange == 0, "for twenty rounds after, it is right everywhere but within a few ticks of a change ("
			+ wrong + " ticks wrong, all at a change)");
		int t = t0 + 2400;
		int left = 100 - Math.floorMod(t + offset, 100);
		check(Math.abs(c.ticksToChange(t) - left) <= MageTrainingArenaPlugin.PINNED,
			"the time to the next change is right to a few ticks: " + c.ticksToChange(t) + " for " + left);

		// A reading one tick late, either side of a change, must not strike out the truth.
		MageTrainingArenaPlugin.RotationClock d = new MageTrainingArenaPlugin.RotationClock(100, 5);
		int change = 100 - offset % 100 + 2000; // a tick where the round has just turned
		d.observe(change, truth(100, 5, offset, change - 1), true);
		d.observe(change + 50, truth(100, 5, offset, change + 50), true);
		check(d.alive[Math.floorMod(offset, 500)] && d.likely(change + 50) == truth(100, 5, offset, change + 50),
			"a reading a tick stale at a change is forgiven: the true offset is still standing");

		// A reading nothing agrees with starts the clock again from it.
		c.observe(t, Math.floorMod(c.likely(t) + 2, 5), true);
		check(c.likely(t) == Math.floorMod(truth(100, 5, offset, t) + 2, 5) && !c.pinned(),
			"a reading that contradicts everything (a relog it missed) restarts it from that reading");
		c.reset();
		check(c.likely(t) == -1, "reset forgets");

		// The enchantment's readings are mostly "not this shape".
		MageTrainingArenaPlugin.RotationClock b = new MageTrainingArenaPlugin.RotationClock(40, 4);
		int boff = 77;
		for (int u = 500; u < 900; u += 5) {
			int shape = Math.floorMod(u / 5, 4);
			b.observe(u, shape, truth(40, 4, boff, u) == shape);
		}
		int bwrong = 0;
		for (int u = 900; u < 1300; u++) {
			int want = truth(40, 4, boff, u);
			if (b.likely(u) != want && truth(40, 4, boff, u - 4) == want && truth(40, 4, boff, u + 4) == want) {
				bwrong++;
			}
		}
		check(b.pinned() && bwrong == 0, "the bonus shape learnt from \"was\" and \"was not\" readings, four shapes, forty ticks");
	}

	// ------------------------------------------------------------------ 3

	static void enchantAndGrave() {
		check(MageTrainingArenaPlugin.bonusFrom(3, 3) == 0 && MageTrainingArenaPlugin.bonusFrom(3, 5) == 1
			&& MageTrainingArenaPlugin.bonusFrom(3, 6) == 0 && MageTrainingArenaPlugin.bonusFrom(3, 8) == 1,
			"Lvl-3: 3 plain, 5 bonus, 6 a tenth, 8 a tenth and the bonus");
		check(MageTrainingArenaPlugin.bonusFrom(1, 1) == 0 && MageTrainingArenaPlugin.bonusFrom(1, 3) == 1
			&& MageTrainingArenaPlugin.bonusFrom(1, 2) == 0 && MageTrainingArenaPlugin.bonusFrom(1, 4) == 1,
			"Lvl-1: 1, 3, 2, 4");
		check(MageTrainingArenaPlugin.bonusFrom(2, 4) == -1 && MageTrainingArenaPlugin.bonusFrom(2, 2) == 0
			&& MageTrainingArenaPlugin.bonusFrom(2, 6) == 1,
			"Lvl-2's 4 is a tenth or a bonus, so it says nothing");
		check(MageTrainingArenaPlugin.bonusFrom(6, 0) == -1 && MageTrainingArenaPlugin.bonusFrom(0, 3) == -1
			&& MageTrainingArenaPlugin.bonusFrom(5, 9) == -1,
			"0 points (at the cap), no spell known, or a number no rule makes: nothing");
		Matcher m = MageTrainingArenaPlugin.SPELL.matcher(SkillingSession.plain("Cast Enchant Lvl-3 Jewelry @whi@-> @lre@Cube"));
		check(m.find() && m.group(1).equals("3"), "the spell's level out of its menu row");
		m = MageTrainingArenaPlugin.ENCHANTED.matcher("You enchant the icosahedron and earn 7 Enchantment pizazz points.");
		check(m.matches() && MageTrainingArenaPlugin.shapeByName(m.group(1)) == 2 && m.group(2).equals("7"), "the enchant line read");
		m = MageTrainingArenaPlugin.ENCHANTED.matcher("You enchant the dragonstone and earn 10 Enchantment pizazz points.");
		check(m.matches() && MageTrainingArenaPlugin.shapeByName(m.group(1)) == -1, "a dragonstone is no shape and pays no bonus");

		check(MageTrainingArenaPlugin.fruit(new int[] { 1, 0, 2, 1 }) == 11, "bones worth 1, 2, 3 and 4 fruit: one, two threes and a four make 11");
		check(MageTrainingArenaPlugin.fruitColour(0, 20) == MageTrainingArenaPlugin.RED, "no bones: red");
		check(MageTrainingArenaPlugin.fruitColour(19, 20) == MageTrainingArenaPlugin.ORANGE, "short of filling the pack: orange");
		check(MageTrainingArenaPlugin.fruitColour(20, 20) == MageTrainingArenaPlugin.GREEN
			&& MageTrainingArenaPlugin.fruitColour(26, 20) == MageTrainingArenaPlugin.GREEN,
			"enough to fill it (more would be lost): green");
	}

	// ------------------------------------------------------------------ 4

	/** Walls as a set of closed edges, "x,z,side" from either tile. */
	static final class EdgeWalls implements MageTrainingArenaPlugin.Walls {
		final Set<String> shut = new HashSet<String>();

		void close(int x, int z, int side) {
			this.shut.add(x + "," + z + "," + side);
			int ox = x + MageTrainingArenaPlugin.DX[side];
			int oz = z + MageTrainingArenaPlugin.DZ[side];
			this.shut.add(ox + "," + oz + "," + opposite(side));
		}

		public boolean canStep(int x, int z, int dx, int dz) {
			int side = dz == 1 ? 0 : dz == -1 ? 1 : dx == 1 ? 2 : 3;
			return !this.shut.contains(x + "," + z + "," + side);
		}
	}

	static int opposite(int side) {
		return side == 0 ? 1 : side == 1 ? 0 : side == 2 ? 3 : 2;
	}

	static void maze() {
		MageTrainingArenaPlugin.Maze m = new MageTrainingArenaPlugin.Maze(MageTrainingArenaPlugin.MAZES[0]);
		int bx = MageTrainingArenaPlugin.THEATRE_X;
		int bz = MageTrainingArenaPlugin.THEATRE_Z;
		check(m.swX == bx + 9 && m.swZ == bz + 10 && m.neX == bx + 20 && m.neZ == bz + 21 && m.exitX == bx + 14 && m.exitZ == bz + 20,
			"maze 1 is 0_52_151_9_10 to 20_21 with its exit at 14_20");
		EdgeWalls open = new EdgeWalls();
		int[] to = m.slide(open, bx + 12, bz + 13, MageTrainingArenaPlugin.NORTH);
		check(to[0] == bx + 12 && to[1] == m.neZ - 1, "with nothing in the way the statue slides to the last square inside, not onto the border");
		to = m.slide(open, bx + 12, bz + 13, MageTrainingArenaPlugin.WEST);
		check(to[0] == m.swX + 1 && to[1] == bz + 13, "the same going west");
		check(m.solve(open, bx + 10, bz + 11) == null, "an open maze cannot stop it on an exit in the middle of a side: no answer");

		EdgeWalls walls = new EdgeWalls();
		walls.close(bx + 14, bz + 20, MageTrainingArenaPlugin.EAST);
		to = m.slide(walls, bx + 10, bz + 20, MageTrainingArenaPlugin.EAST);
		check(to[0] == bx + 14 && to[1] == bz + 20, "a wall on the exit's east side stops a statue sliding east on it");
		List<Integer> moves = m.solve(walls, bx + 10, bz + 11);
		check(moves != null && moves.size() == 2 && moves.get(0) == MageTrainingArenaPlugin.NORTH && moves.get(1) == MageTrainingArenaPlugin.EAST,
			"from the start: north, then east - " + moves);
		check(m.solve(walls, m.exitX, m.exitZ).isEmpty(), "on the exit already: nothing to do");
		EdgeWalls longer = new EdgeWalls();
		longer.close(bx + 14, bz + 20, MageTrainingArenaPlugin.EAST);
		longer.close(bx + 10, bz + 11, MageTrainingArenaPlugin.NORTH);
		longer.close(bx + 12, bz + 11, MageTrainingArenaPlugin.EAST);
		moves = m.solve(longer, bx + 10, bz + 11);
		check(moves != null && moves.size() == 3 && moves.get(0) == MageTrainingArenaPlugin.EAST && moves.get(1) == MageTrainingArenaPlugin.NORTH
			&& moves.get(2) == MageTrainingArenaPlugin.EAST,
			"with the way north shut and a stop at 12_11: east, north, east - " + moves);
		// Walled in on the exit's row: west of it and east of it, so nothing can slide along to it,
		// and a wall under it, so nothing can come up the column to it either.
		EdgeWalls sealed = new EdgeWalls();
		sealed.close(bx + 14, bz + 20, MageTrainingArenaPlugin.EAST);
		sealed.close(bx + 14, bz + 20, MageTrainingArenaPlugin.WEST);
		sealed.close(bx + 14, bz + 20, MageTrainingArenaPlugin.SOUTH);
		check(m.solve(sealed, bx + 10, bz + 11) == null, "an exit nothing can reach: no answer, rather than a wrong one");

		check(m.sideOf(bx + 15, m.neZ) == MageTrainingArenaPlugin.NORTH && m.sideOf(bx + 15, m.swZ) == MageTrainingArenaPlugin.SOUTH
			&& m.sideOf(m.neX, bz + 15) == MageTrainingArenaPlugin.EAST && m.sideOf(m.swX, bz + 15) == MageTrainingArenaPlugin.WEST,
			"standing on a side casts from that side");
		check(m.sideOf(m.neX, m.neZ) == -1 && m.sideOf(m.swX, m.swZ) == -1, "a corner casts from no side (~mta_grab_statue: the statue does not move)");
		check(m.sideOf(bx + 15, bz + 15) == -1 && m.sideOf(m.neX + 1, bz + 15) == -1, "inside the maze or beyond it: no side");
		check(m.line(MageTrainingArenaPlugin.NORTH).size() == 10 && m.line(MageTrainingArenaPlugin.EAST).size() == 10
			&& m.line(MageTrainingArenaPlugin.NORTH).get(0)[0] == m.swX + 1,
			"a side's squares leave the two corners off");

		// RuneLite's optimal: the place for this cast, pulled toward the one after.
		List<Integer> ne = new ArrayList<Integer>();
		ne.add(MageTrainingArenaPlugin.NORTH);
		ne.add(MageTrainingArenaPlugin.EAST);
		int[] stand = m.optimal(ne, 0, bx + 12, m.swZ);
		check(stand != null && stand[0] == m.neX - 1 && stand[1] == m.neZ,
			"north then east: stand at the north side's east end, a step from the east side");
		int[] after = m.optimal(ne, 1, bx + 12, m.swZ);
		check(after != null && after[0] == m.neX && after[1] == m.neZ - 1 || after != null && after[0] == m.neX,
			"and the cast after on the east side");
		check(m.optimal(ne, 2, bx + 12, m.swZ) == null, "nothing past the last cast");

		MageTrainingArenaPlugin.MazeView v = new MageTrainingArenaPlugin.MazeView();
		MageTrainingArenaPlugin.plan(v, m, walls, bx + 10, bz + 11, -1, bx + 12, m.neZ);
		check(v.colour == MageTrainingArenaPlugin.GREEN && v.destination == null && v.stand != null,
			"still, and you on the side of the first cast: green, with a place to stand");
		MageTrainingArenaPlugin.plan(v, m, walls, bx + 10, bz + 11, -1, bx + 12, m.swZ);
		check(v.colour == MageTrainingArenaPlugin.RED, "on the wrong side: red");
		MageTrainingArenaPlugin.plan(v, m, walls, bx + 10, bz + 12, MageTrainingArenaPlugin.NORTH, bx + 12, m.swZ);
		check(v.colour == MageTrainingArenaPlugin.YELLOW && v.destination != null && v.destination[0] == bx + 10 && v.destination[1] == bz + 20,
			"moving north: yellow, with where it will stop (orange), the top of the inside");
		check(v.moves != null && v.moves.size() == 1 && v.moves.get(0) == MageTrainingArenaPlugin.EAST,
			"and the casts from THERE (east), not from where it is passing (north, east)");
		MageTrainingArenaPlugin.plan(v, m, walls, m.exitX, m.exitZ, -1, bx + 12, m.swZ);
		check(v.moves != null && v.moves.isEmpty() && v.stand == null, "on the exit: nothing more to cast");

		check(MageTrainingArenaPlugin.movedSide(5, 5, 5, 6) == MageTrainingArenaPlugin.NORTH
			&& MageTrainingArenaPlugin.movedSide(5, 5, 7, 5) == MageTrainingArenaPlugin.EAST
			&& MageTrainingArenaPlugin.movedSide(5, 5, 5, 4) == MageTrainingArenaPlugin.SOUTH,
			"a statue a square or two along is sliding that way");
		check(MageTrainingArenaPlugin.movedSide(5, 5, 5, 5) == -1 && MageTrainingArenaPlugin.movedSide(5, 5, 9, 9) == -1
			&& MageTrainingArenaPlugin.movedSide(-1, -1, 5, 5) == -1 && MageTrainingArenaPlugin.movedSide(5, 5, 5, 9) == -1,
			"one that stayed, jumped (a new maze's start) or was not seen before is still");

		boolean found = true;
		for (int i = 0; i < 10; i++) {
			int[] r = MageTrainingArenaPlugin.MAZES[i];
			found &= MageTrainingArenaPlugin.mazeAt(r[0], bx + r[7], bz + r[8]) == i
				&& MageTrainingArenaPlugin.mazeAt(r[0], bx + r[1], bz + r[2]) == i
				&& MageTrainingArenaPlugin.mazeAt(r[0], bx + r[3] + 1, bz + r[4]) == -1
				&& MageTrainingArenaPlugin.mazeAt((r[0] + 1) % 3, bx + r[7], bz + r[8]) != i;
		}
		check(found, "~mta_maze_at: each maze by its start and its corner, on its own level, and not a square beyond");
		check(MageTrainingArenaPlugin.inAlchemist(2, 3360, 9640) && !MageTrainingArenaPlugin.inAlchemist(1, 3360, 9640)
			&& !MageTrainingArenaPlugin.inAlchemist(2, 3360, 9664) && !MageTrainingArenaPlugin.inAlchemist(2, 3200, 9640),
			"the Playground is level 2 of the arena's square, z 9600-9663");
		check(MageTrainingArenaPlugin.inEnchantment(0, 3364, 9661) && !MageTrainingArenaPlugin.inEnchantment(1, 3364, 9661)
			&& MageTrainingArenaPlugin.inGraveyard(1, 3364, 9659) && !MageTrainingArenaPlugin.inGraveyard(1, 3335, 9659),
			"the Chamber is level 0 and the Graveyard level 1, x 3336-3391, z 9616-9663");
	}

	// ------------------------------------------------------------------ 5

	static java.io.File contentDir() {
		String root = System.getProperty("dp.root", ".");
		String named = System.getProperty("dp.content", "");
		java.io.File dir = named.length() > 0 ? new java.io.File(named)
			: new java.io.File(new java.io.File(root).getAbsoluteFile().getParentFile(), "DeathPlateau-Content");
		return dir.isDirectory() ? dir : null;
	}

	/**
	 * THE WALLS AS THE ENGINE BUILDS THEM, from the content's own map, for the one loc that stands
	 * inside a maze: magictraining_miniwall. A straight wall (shape 0) shuts the side its angle names,
	 * west, north, east, south; an L (shape 2) shuts that side and the next one round; a diagonal
	 * corner (shape 1) shuts no straight step at all. Anything else inside a maze fails the check
	 * below rather than being guessed at.
	 */
	static void mazesOnTheMap() {
		java.io.File dir = contentDir();
		if (dir == null) {
			skip("no content repo beside this one, so the mazes cannot be solved on its map");
			return;
		}
		String map = file(dir, "maps/m52_151.jm2");
		if (map.length() == 0) {
			skip("no maps/m52_151.jm2 in the content");
			return;
		}
		String section = "";
		List<int[]> locs = new ArrayList<int[]>();
		Set<String> blockedFloor = new HashSet<String>();
		for (String line : map.split("\n")) {
			if (line.startsWith("====")) {
				section = line;
				continue;
			}
			java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+) (\\d+) (\\d+): (.*)$").matcher(line);
			if (!m.matches()) {
				continue;
			}
			int level = Integer.parseInt(m.group(1));
			int x = Integer.parseInt(m.group(2));
			int z = Integer.parseInt(m.group(3));
			String[] rest = m.group(4).trim().split(" ");
			if (section.indexOf("LOC") >= 0) {
				locs.add(new int[] { level, x, z, Integer.parseInt(rest[0]), Integer.parseInt(rest[1]), rest.length > 2 ? Integer.parseInt(rest[2]) : 0 });
			} else if (section.indexOf("MAP") >= 0) {
				for (String part : rest) {
					// f is the tile's settings: 1 blocks it; 2 on the level above drops that level's
					// locs onto this one (a bridge). Either inside a maze would change its walls.
					if (part.startsWith("f")) {
						int settings = Integer.parseInt(part.substring(1));
						if ((settings & 1) != 0) {
							blockedFloor.add(level + ",1," + x + "," + z);
						}
						if ((settings & 2) != 0) {
							blockedFloor.add(level + ",2," + x + "," + z);
						}
					}
				}
			}
		}
		String loc = "\n" + file(dir, "pack/loc.pack");
		int miniwall = -1;
		java.util.regex.Matcher id = java.util.regex.Pattern.compile("\n(\\d+)=magictraining_miniwall\n").matcher(loc);
		if (id.find()) {
			miniwall = Integer.parseInt(id.group(1));
		}
		check(miniwall == 10755, "magictraining_miniwall is loc 10755");
		boolean onlyKnown = true;
		String strangers = "";
		for (int i = 0; i < 10; i++) {
			int[] r = MageTrainingArenaPlugin.MAZES[i];
			EdgeWalls walls = new EdgeWalls();
			for (int[] l : locs) {
				if (l[0] != r[0] || l[1] < r[1] || l[1] > r[3] || l[2] < r[2] || l[2] > r[4]) {
					continue;
				}
				int x = MageTrainingArenaPlugin.THEATRE_X + l[1];
				int z = MageTrainingArenaPlugin.THEATRE_Z + l[2];
				int shape = l[4];
				int angle = l[5];
				// angle 0 west, 1 north, 2 east, 3 south; the plugin numbers N, S, E, W.
				int[] side = { MageTrainingArenaPlugin.WEST, MageTrainingArenaPlugin.NORTH, MageTrainingArenaPlugin.EAST, MageTrainingArenaPlugin.SOUTH };
				if (l[3] == miniwall && shape == 0) {
					walls.close(x, z, side[angle]);
				} else if (l[3] == miniwall && shape == 2) {
					walls.close(x, z, side[angle]);
					walls.close(x, z, side[(angle + 1) % 4]);
				} else if (l[3] == miniwall && shape == 1 || shape == 22) {
					// a diagonal corner, or ground decoration with no ops (never walk-blocking)
				} else {
					onlyKnown = false;
					strangers += " " + l[3] + "/" + shape + "@" + l[1] + "_" + l[2];
				}
			}
			for (int x = r[1] + 1; x < r[3]; x++) {
				for (int z = r[2] + 1; z < r[4]; z++) {
					if (blockedFloor.contains(r[0] + ",1," + x + "," + z) || blockedFloor.contains((r[0] + 1) + ",2," + x + "," + z)) {
						onlyKnown = false;
						strangers += " floor@" + x + "_" + z;
					}
				}
			}
			MageTrainingArenaPlugin.Maze m = new MageTrainingArenaPlugin.Maze(r);
			List<Integer> moves = m.solve(walls, MageTrainingArenaPlugin.THEATRE_X + r[7], MageTrainingArenaPlugin.THEATRE_Z + r[8]);
			check(moves != null && moves.size() == FEWEST[i], "maze " + (i + 1) + " is solved from its start in " + (moves == null ? "no" : "" + moves.size())
				+ " casts, the fewest there are (" + FEWEST[i] + "): " + names(moves));
		}
		check(onlyKnown, "nothing stands inside a maze but miniwalls and decoration, and no floor is blocked" + strangers);
		String all = file(dir, "scripts/_unpack/377/all.loc");
		check(record(all, "dugupsoil1_grey").indexOf("op1=") < 0 && record(all, "dugupsoil2_grey").indexOf("op1=") < 0
			&& record(all, "loc_10777").indexOf("active=no") >= 0,
			"the decoration in the mazes is inactive, so it blocks nothing (GameMap.changeLocCollision)");
	}

	/**
	 * The fewest casts from each maze's start, as the solver found them on the map when this was
	 * written. A breadth-first search cannot do better, so a number here going up means the solver
	 * stopped finding the shortest way; one changing with the content means the map or a start moved.
	 */
	static final int[] FEWEST = { 8, 10, 10, 8, 8, 7, 8, 7, 9, 9 };

	static String names(List<Integer> moves) {
		if (moves == null) {
			return "-";
		}
		String[] n = { "N", "S", "E", "W" };
		StringBuilder s = new StringBuilder();
		for (int side : moves) {
			s.append(n[side]);
		}
		return s.toString();
	}

	// ------------------------------------------------------------------ 6

	static Client client;
	static PluginManager manager;
	static Component inv;

	@SuppressWarnings("unchecked")
	static List<InfoBox> boxes(Plugin p) throws Exception {
		Method m = Plugin.class.getDeclaredMethod("getInfoBoxes");
		m.setAccessible(true);
		return (List<InfoBox>) m.invoke(p);
	}

	static InfoBox box(Plugin p, String name) throws Exception {
		for (InfoBox b : boxes(p)) {
			if (b.getName().equals(name)) {
				return b;
			}
		}
		return null;
	}

	static void stand(int level, int x, int z) {
		client.currentLevel = level;
		client.sceneBaseTileX = x - 52;
		client.sceneBaseTileZ = z - 52;
		Client.localPlayer.field1157 = 52 * 128 + 64;
		Client.localPlayer.field1158 = 52 * 128 + 64;
		Client.localPlayer.routeTileX[0] = 52;
		Client.localPlayer.routeTileZ[0] = 52;
	}

	static void pack(int[] objs) {
		for (int i = 0; i < 28; i++) {
			inv.invSlotObjId[i] = 0;
			inv.invSlotObjCount[i] = 0;
		}
		for (int i = 0; i < objs.length; i += 2) {
			inv.invSlotObjId[i / 2] = objs[i] + 1;
			inv.invSlotObjCount[i / 2] = objs[i + 1];
		}
	}

	static void set(PluginManager.Entry e, String key, String value) {
		for (PluginConfig.Item item : e.getConfig().getItems()) {
			if (item.key.equals(key)) {
				e.getConfig().set(item, value);
			}
		}
	}

	static void plugin() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed - run with xvfb-run");
			return;
		}
		client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Component.types = new Component[4000];
		Component.data = new byte[4000][];
		inv = new Component();
		inv.id = 3214;
		inv.type = 2;
		inv.width = 4;
		inv.height = 7;
		inv.invSlotObjId = new int[28];
		inv.invSlotObjCount = new int[28];
		inv.invSlotOffsetX = new int[20];
		inv.invSlotOffsetY = new int[20];
		Component.types[3214] = inv;

		manager = new PluginManager(client, null, null, null);
		manager.reload();
		PluginManager.Entry e = null;
		for (PluginManager.Entry each : manager.getPlugins()) {
			if (each.key.equals("mta")) {
				e = each;
			}
		}
		check(e != null && e.name.equals("Mage Training Arena") && !e.isEnabled(), "Mage Training Arena is its own row, and starts off as RuneLite's does");
		if (e == null) {
			return;
		}
		Field f = PluginManager.Entry.class.getDeclaredField("plugin");
		f.setAccessible(true);
		MageTrainingArenaPlugin p = (MageTrainingArenaPlugin) f.get(e);
		PluginDescriptor d = p.getClass().getAnnotation(PluginDescriptor.class);
		check(d != null && d.apiLevel() == 29 && PluginApi.supports(29), "it asks for API level 29 (ctx.canStep), which this client has");
		String[] keys = { "alchemy", "graveyard", "telekinetic", "enchantment" };
		String[] names = { "Enable alchemy room", "Enable graveyard room", "Enable telekinetic room", "Enable enchantment room" };
		boolean settings = e.getConfig().getItems().size() == 4;
		for (int i = 0; i < keys.length; i++) {
			boolean seen = false;
			for (PluginConfig.Item item : e.getConfig().getItems()) {
				if (item.key.equals(keys[i])) {
					seen = item.name.equals(names[i]) && item.stringValue().equals("true");
				}
			}
			settings &= seen;
		}
		check(settings, "RuneLite's four settings, by its keys and names, all on");
		for (PluginManager.Entry each : manager.getPlugins()) {
			manager.setEnabled(each, each.key.equals("mta"));
		}
		manager.onClientTick(1);

		// ---- the Playground
		stand(2, 3360, 9640);
		pack(new int[] {});
		manager.onGameTick();
		check(p.highlighted(2, 3360, 9640) == -1 && box(p, "Alchemy") == null, "in the Playground before any reading: nothing marked, no timer");
		manager.onChatMessage("Somebody", "You find Emerald. It is worth 15 coins to the arena right now.", 2);
		check(!p.alchClock.seen, "the line in public chat is nobody's reading");
		manager.onChatMessage("", "You find Emerald. It is worth 15 coins to the arena right now.", 0);
		check(p.alchClock.seen && p.highlighted(2, 3360, 9640) == MageTrainingArenaPlugin.ALCH_ITEMS[4],
			"the cupboard's line: an emerald at 15 is round 0, so the rune longsword is the one to alchemise");
		manager.onGameTick();
		check(box(p, "Alchemy") == null, "...but no timer until a swap has been seen, as RuneLite's");

		// A pretend server, alchemising an item every five ticks: what it pays is the only reading.
		p.alchClock.reset();
		int offset = 37;
		int boots = 0;
		pack(new int[] { 1061, 1, 1199, 1, 1145, 1, 1605, 1, 1303, 1 });
		manager.onGameTick();
		int coins = 0;
		int[] held = { 1, 1, 1, 1, 1 };
		boolean learnt = false;
		for (int i = 0; i < 400; i++) {
			int tick = p.tick + 1;
			if (i % 5 == 0) {
				int slot = (i / 5) % 5;
				int round = truth(100, 5, offset, tick);
				held[slot] = 0;
				coins += MageTrainingArenaPlugin.alchValue(slot, round);
				int[] objs = new int[12];
				int n = 0;
				for (int s = 0; s < 5; s++) {
					held[s] = s == slot ? 0 : 1;
					if (held[s] > 0) {
						objs[n++] = MageTrainingArenaPlugin.ALCH_ITEMS[s];
						objs[n++] = 1;
					}
				}
				objs[n++] = MageTrainingArenaPlugin.COINS;
				objs[n++] = coins;
				pack(java.util.Arrays.copyOf(objs, n));
			} else if (i % 5 == 2) {
				// The next cupboard search puts every item back.
				int[] objs = { 1061, 1, 1199, 1, 1145, 1, 1605, 1, 1303, 1, MageTrainingArenaPlugin.COINS, coins };
				pack(objs);
			}
			manager.onGameTick();
			learnt |= box(p, "Alchemy") != null;
		}
		check(learnt && p.alchClock.pinned(), "alchemising alone, the coins each item pays set the clock to a swap");
		int now = p.tick;
		InfoBox timer = box(p, "Alchemy");
		int left = 100 - Math.floorMod(now + offset, 100);
		check(timer != null && timer.getTooltip().equals("Time until items swap")
			&& Math.abs(p.alchClock.ticksToChange(now) - left) <= MageTrainingArenaPlugin.PINNED,
			"the timer box: RuneLite's tooltip, counting to the next swap (" + (timer == null ? "-" : timer.getText()) + ")");
		int round = truth(100, 5, offset, now);
		boolean nearSwap = left < MageTrainingArenaPlugin.PINNED || left > 100 - MageTrainingArenaPlugin.PINNED;
		check(timer != null && (nearSwap || timer.getObjIcon() == MageTrainingArenaPlugin.ALCH_ITEMS[MageTrainingArenaPlugin.bestSlot(round)]),
			"with the best item's picture on it");
		pack(new int[] { MageTrainingArenaPlugin.COINS, 50 });
		manager.onGameTick();
		pack(new int[] {});
		manager.onGameTick();
		check(p.alchClock.pinned(), "the collector taking the coins is no reading");

		set(e, "alchemy", "false");
		manager.onGameTick();
		check(box(p, "Alchemy") == null && p.highlighted(2, 3360, 9640) == -1, "Enable alchemy room off: no timer, nothing outlined");
		set(e, "alchemy", "true");
		stand(2, 3360, 9700);
		manager.onGameTick();
		check(box(p, "Alchemy") == null, "out of the Playground, the timer goes");

		// ---- the Chamber
		stand(0, 3364, 9650);
		manager.onGameTick();
		check(box(p, "Bonus shape") == null && p.highlighted(0, 3364, 9650) == -1, "in the Chamber, nothing until a reading");
		manager.onChatMessage("", "You enchant the cube and earn 5 Enchantment pizazz points.", 0);
		check(!p.bonusClock.seen, "a shape's points with no spell known say nothing");
		manager.onMenuOptionClicked("Cast Enchant Lvl-3 Jewelry @whi@-> @lre@Cube", 543, 0, 0, 3214);
		check(p.enchantLevel == 3, "casting Lvl-3 Enchant is noted");
		manager.onChatMessage("", "You enchant the cube and earn 5 Enchantment pizazz points.", 0);
		manager.onGameTick();
		InfoBox bonus = box(p, "Bonus shape");
		check(bonus != null && bonus.getObjIcon() == MageTrainingArenaPlugin.SHAPES[0]
			&& bonus.getTooltip().equals("Bonus shape: cube (2 extra pizazz points). Enchant a shape to set the clock"),
			"5 for a Lvl-3 cube is the bonus: a box with the cube, and the clock not yet set");
		check(p.highlighted(0, 3364, 9650) == MageTrainingArenaPlugin.SHAPES[0], "and the cube outlined in the pack");
		set(e, "enchantment", "false");
		manager.onGameTick();
		check(box(p, "Bonus shape") == null, "Enable enchantment room off: no box");
		set(e, "enchantment", "true");

		// ---- the Graveyard
		stand(1, 3364, 9659);
		int[] stuff = new int[2 * 20];
		for (int i = 0; i < 10; i++) {
			stuff[i * 2] = 6904 + (i % 4);
			stuff[i * 2 + 1] = 1;
		}
		for (int i = 10; i < 20; i++) {
			stuff[i * 2] = 554; // runes and the like
			stuff[i * 2 + 1] = 1;
		}
		pack(stuff);
		manager.onGameTick();
		InfoBox grave = box(p, "Graveyard");
		// bones 1,2,3,4,1,2,3,4,1,2: 23 fruit; 8 slots free and the 10 the bones leave: room for 18.
		check(grave != null && grave.getText().equals("23") && grave.getObjIcon() == MageTrainingArenaPlugin.BONES[0],
			"the counter: 23 fruit from ten bones, with the bones' picture");
		check(grave != null && grave.getTextColour() == MageTrainingArenaPlugin.GREEN && grave.getTooltip().endsWith("room for 18"),
			"green: more than the 18 the pack can take - " + (grave == null ? "" : grave.getTooltip()));
		pack(new int[] { 6904, 1, 554, 1 });
		manager.onGameTick();
		grave = box(p, "Graveyard");
		check(grave != null && grave.getText().equals("1") && grave.getTextColour() == MageTrainingArenaPlugin.ORANGE, "one bone: orange");
		pack(new int[] {});
		manager.onGameTick();
		grave = box(p, "Graveyard");
		check(grave != null && grave.getText().equals("0") && grave.getTextColour() == MageTrainingArenaPlugin.RED, "none: red");
		stand(1, 3364, 9700);
		manager.onGameTick();
		check(box(p, "Graveyard") == null, "out of the Graveyard, the counter goes");

		// ---- a relog
		client.ingame = false;
		manager.onClientTick(2);
		client.ingame = true;
		manager.onClientTick(3);
		check(!p.alchClock.seen && !p.bonusClock.seen, "logging out forgets both clocks: a new login is a new offset");

		canStep();
	}

	/** ctx.canStep (API 29) on a collision map laid out by hand, with the client's own flag bits. */
	static void canStep() throws Exception {
		Field cf = Plugin.class.getDeclaredField("ctx");
		cf.setAccessible(true);
		PluginContext ctx = null;
		for (PluginManager.Entry each : manager.getPlugins()) {
			if (each.key.equals("mta")) {
				Field f = PluginManager.Entry.class.getDeclaredField("plugin");
				f.setAccessible(true);
				ctx = (PluginContext) cf.get(f.get(each));
			}
		}
		check(ctx != null, "the plugin has a context");
		if (ctx == null) {
			return;
		}
		client.currentLevel = 1;
		client.levelCollisionMap = new CollisionMap[4];
		for (int l = 0; l < 4; l++) {
			client.levelCollisionMap[l] = new CollisionMap(104, 104);
		}
		int[][] flags = client.levelCollisionMap[1].field1585;
		check(!ctx.canStep(20, 20, 1, 0), "a tile not loaded yet (0x1000000) cannot be stepped onto");
		for (int x = 1; x < 103; x++) {
			for (int z = 1; z < 103; z++) {
				flags[x][z] = 0;
			}
		}
		check(ctx.canStep(20, 20, 1, 0) && ctx.canStep(20, 20, -1, 0) && ctx.canStep(20, 20, 0, 1) && ctx.canStep(20, 20, 0, -1),
			"open floor: every way");
		// A straight wall on 20,20's north side, as CollisionMap.method533 lays one: 2 here, 32 above.
		flags[20][20] |= 2;
		flags[20][21] |= 32;
		check(!ctx.canStep(20, 20, 0, 1) && !ctx.canStep(20, 21, 0, -1), "a wall between two tiles stops both ways");
		check(ctx.canStep(20, 20, 1, 0) && ctx.canStep(20, 21, 0, 1), "and nothing else");
		flags[25][20] |= 0x100;
		check(!ctx.canStep(24, 20, 1, 0) && !ctx.canStep(26, 20, -1, 0), "a solid loc's tile cannot be stepped onto");
		flags[30][20] |= 0x200000;
		check(!ctx.canStep(30, 21, 0, -1), "nor a blocked floor");
		check(!ctx.canStep(20, 20, 1, 1) && !ctx.canStep(20, 20, 0, 0) && !ctx.canStep(20, 20, 2, 0), "diagonals, standing still and leaps are no step");
		check(!ctx.canStep(103, 20, 1, 0) && !ctx.canStep(-1, 20, 1, 0), "off the scene is no step");
		client.currentLevel = 0;
		check(!ctx.canStep(24, 20, 1, 0) && !ctx.canStep(20, 20, 1, 0), "it reads the level you are on: level 0 here is still unloaded");
		client.levelCollisionMap = null;
		check(!ctx.canStep(20, 20, 1, 0), "with no map at all, no");
	}

	// ------------------------------------------------------------------ 7

	static void content() {
		java.io.File dir = contentDir();
		if (dir == null) {
			skip("no content repo beside this one, so the ids cannot be checked against it");
			return;
		}
		String area = "scripts/areas/area_mage_training_arena/";
		String alch = file(dir, area + "scripts/mta_alchemist.rs2");
		String[] items = { "leather_boots", "adamant_kiteshield", "adamant_med_helm", "emerald", "rune_longsword" };
		boolean slots = true;
		for (int i = 0; i < 5; i++) {
			slots &= alch.indexOf("    case " + items[i] + " : return(" + i + ");\n") >= 0;
		}
		check(slots, "~mta_alch_slot: boots 0, kiteshield 1, helm 2, emerald 3, longsword 4");
		check(alch.indexOf("switch_int (modulo(add($slot, ~mta_alch_round), 5)) {\n    case 0 : return(1);\n    case 1 : return(5);\n    case 2 : return(8);\n    case 3 : return(15);\n}\nreturn(30);") >= 0,
			"~mta_alch_value_for: VALUES[(slot + round) % 5], 1 5 8 15 30");
		check(alch.indexOf("return(divide(map_clock, ^mta_alch_round_ticks));") >= 0
			&& alch.indexOf("return(modulo(multiply(~mta_alch_round, 2), 5));") >= 0,
			"the round is map_clock / ^mta_alch_round_ticks, and the free item (2 x round) % 5");
		String[] cupboard = { "leather_boots", "adamant_kiteshield", "adamant_med_helm", "emerald", "rune_longsword", "null", "null", "null" };
		boolean cups = true;
		for (int i = 0; i < 8; i++) {
			cups &= alch.indexOf("[oploc1,loc_" + MageTrainingArenaPlugin.CUPBOARDS[i] + "] ~mta_cupboard(" + cupboard[i] + ");") >= 0;
		}
		check(cups, "the eight cupboards, each always holding the same thing");
		check(alch.indexOf("mes(\"You find <oc_name($item)>. It is worth <tostring(~mta_alch_value($item))> coins to the arena right now<~mta_alch_free_note($item)>.\");") >= 0
			&& alch.indexOf("return(\", and costs no runes to alchemise\");") >= 0,
			"the cupboard's line, as FOUND reads it");
		check(alch.indexOf("if (coordy(coord) = 2 & coordz(coord) >= 9600 & coordz(coord) < 9664) {") >= 0, "~mta_in_alchemist: level 2, z 9600-9663");
		String spell = file(dir, "scripts/skill_magic/scripts/spells/alchemy.rs2");
		check(spell.indexOf("def_int $profit = ~mta_alch_profit($item, max(scale(6, 10, oc_cost($item)), 1));") >= 0
			&& spell.indexOf("inv_del(inv, $item, 1);\ninv_add(inv, coins, $profit);") >= 0,
			"High Alchemy pays the room's value in coins for the one item: the pay-out reading");

		String constant = file(dir, area + "configs/mta.constant");
		check(constant.indexOf("^mta_alch_round_ticks = " + MageTrainingArenaPlugin.ALCH_ROUND_TICKS + "\n") >= 0
			&& constant.indexOf("^mta_bonus_ticks = " + MageTrainingArenaPlugin.BONUS_TICKS + "\n") >= 0,
			"a round of 100 ticks, a bonus shape of 40");

		String ench = file(dir, area + "scripts/mta_enchantment.rs2");
		String[] shapes = { "magictraining_enchan_cube", "magictraining_enchan_cylinder", "magictraining_enchan_icosahendron", "magictraining_enchan_pentamid" };
		boolean shapeSlots = true;
		for (int i = 0; i < 4; i++) {
			shapeSlots &= ench.indexOf("    case " + shapes[i] + " : return(" + i + ");") >= 0
				&& ench.indexOf("[oploc1,loc_" + MageTrainingArenaPlugin.PILES[i] + "] ~mta_take_shape(" + shapes[i] + ");") >= 0;
		}
		check(shapeSlots, "~mta_shape_slot and the four piles, cube, cylinder, icosahedron, pentamid");
		check(ench.indexOf("return(modulo(divide(map_clock, ^mta_bonus_ticks), 4));") >= 0, "the bonus shape is (map_clock / 40) % 4");
		check(ench.indexOf("def_int $points = $level;\nif ($shape = 4) {\n    $points = multiply($level, 2);\n} else {\n    %mta_enchant_count = add(%mta_enchant_count, 1);\n    if (modulo(%mta_enchant_count, 10) = 0) {\n        $points = multiply($points, 2);\n    }\n    if ($shape = ~mta_bonus_shape) {\n        $points = add($points, 2);\n    }\n}") >= 0,
			"a shape pays the spell's level, doubled every tenth, then two for the bonus; a dragonstone double and no bonus");
		check(ench.indexOf("mes(\"You enchant the <lowercase(oc_name($item))> and earn <tostring($paid)> Enchantment pizazz points.\");") >= 0,
			"the enchant line, as ENCHANTED reads it");
		check(ench.indexOf("inv_add(inv, magictraining_dragonstone, 1);") >= 0 && ench.indexOf("obj_add") < 0,
			"dragonstones come out of the piles, never onto the floor - so RuneLite's floor arrow is left out");
		check(ench.indexOf("if (coordy(coord) = 0 & coordx(coord) >= 3336 & coordx(coord) < 3392 & coordz(coord) >= 9616 & coordz(coord) < 9664) {") >= 0,
			"~mta_in_enchantment's bounds");
		String magic = file(dir, "scripts/skill_magic/interfaces/magic.if");
		boolean spells = true;
		for (int l = 1; l <= 6; l++) {
			spells &= magic.indexOf("action=Enchant Lvl-" + l + " ") >= 0;
		}
		check(spells, "the six Enchant spells are named Enchant Lvl-1 to Lvl-6, which SPELL reads off the menu");

		String grave = file(dir, area + "scripts/mta_graveyard.rs2");
		boolean bones = true;
		for (int i = 1; i <= 4; i++) {
			bones &= grave.indexOf("    case magictraining_bones" + i + " : return(" + i + ");") >= 0
				&& grave.indexOf("[oploc1,magictraining_bones_pile" + i + "] ~mta_grab_bones(magictraining_bones" + i + ");") >= 0;
		}
		check(bones, "pile n always gives bones worth n fruit");
		check(grave.indexOf("def_int $room = inv_freespace(inv);\nif ($fruit > $room) {\n    $fruit = $room;\n}") >= 0
			&& grave.indexOf("inv_del(inv, $bones, $count);") < grave.indexOf("def_int $room = inv_freespace(inv);"),
			"the cast takes the bones first, then makes only as much fruit as fits: the counter's green");
		check(grave.indexOf("if (coordy(coord) = 1 & coordx(coord) >= 3336 & coordx(coord) < 3392 & coordz(coord) >= 9616 & coordz(coord) < 9664) {") >= 0,
			"~mta_in_graveyard's bounds");

		String tele = file(dir, area + "scripts/mta_telekinetic.rs2");
		String[] procs = { "mta_maze_sw", "mta_maze_ne", "mta_maze_goal", "mta_maze_start" };
		int[][] cols = { { 1, 2 }, { 3, 4 }, { 5, 6 }, { 7, 8 } };
		boolean coords = true;
		String off = "";
		for (int k = 0; k < procs.length; k++) {
			int at = tele.indexOf("[proc," + procs[k] + "](int $maze)(coord)");
			String body = at < 0 ? "" : tele.substring(at, tele.indexOf("return(null);", at));
			for (int i = 0; i < 10; i++) {
				int[] r = MageTrainingArenaPlugin.MAZES[i];
				String want = "    case " + (i + 1) + " : return(" + r[0] + "_52_151_" + r[cols[k][0]] + "_" + r[cols[k][1]] + ");";
				if (body.indexOf(want) < 0) {
					coords = false;
					off += " " + procs[k] + "#" + (i + 1);
				}
			}
		}
		check(coords, "every maze's corners, exit and start are the script's" + off);
		check(tele.indexOf("if ($on_z = 1) {\n    if ($pz = coordz($ne)) {\n        $dz = 1;") >= 0
			&& tele.indexOf("} else if ($px = coordx($ne)) {\n    $dx = 1;\n} else {\n    $dx = -1;\n}") >= 0,
			"a cast from a side moves the statue toward that side");
		check(tele.indexOf("if ($on_x = 1 & $on_z = 1) {") >= 0, "and from a corner not at all");
		check(tele.indexOf("while (coordx($next) > coordx($sw) & coordx($next) < coordx($ne) & coordz($next) > coordz($sw) & coordz($next) < coordz($ne) & lineofwalk($at, $next) = true) {") >= 0,
			"it slides while the next square is strictly inside and walkable to");
		check(tele.indexOf("if ($at = ~mta_maze_goal(%mta_maze)) {") >= 0, "and must stop ON the exit");

		String obj = "\n" + file(dir, "pack/obj.pack");
		boolean objs = obj.indexOf("\n995=coins\n") >= 0;
		for (int i = 0; i < 5; i++) {
			objs &= obj.indexOf("\n" + MageTrainingArenaPlugin.ALCH_ITEMS[i] + "=" + items[i] + "\n") >= 0;
		}
		for (int i = 0; i < 4; i++) {
			objs &= obj.indexOf("\n" + MageTrainingArenaPlugin.SHAPES[i] + "=" + shapes[i] + "\n") >= 0
				&& obj.indexOf("\n" + MageTrainingArenaPlugin.BONES[i] + "=magictraining_bones" + (i + 1) + "\n") >= 0;
		}
		check(objs, "the obj ids: coins, the five room items, the four shapes and the four bones");
		String loc = "\n" + file(dir, "pack/loc.pack");
		boolean locs = true;
		for (int i = 0; i < 8; i++) {
			locs &= loc.indexOf("\n" + MageTrainingArenaPlugin.CUPBOARDS[i] + "=loc_" + MageTrainingArenaPlugin.CUPBOARDS[i] + "\n") >= 0;
		}
		for (int i = 0; i < 4; i++) {
			locs &= loc.indexOf("\n" + MageTrainingArenaPlugin.PILES[i] + "=loc_" + MageTrainingArenaPlugin.PILES[i] + "\n") >= 0;
		}
		check(locs, "the cupboards and piles are packed under their own numbers");
		check(("\n" + file(dir, "pack/npc.pack")).indexOf("\n" + MageTrainingArenaPlugin.STATUE + "=magictraining_maze_statue\n") >= 0,
			"the statue is npc 5161");
		String all = file(dir, "scripts/_unpack/377/all.obj");
		boolean named = true;
		for (int i = 0; i < 5; i++) {
			named &= record(all, items[i]).indexOf("\nname=" + MageTrainingArenaPlugin.ALCH_NAMES[i] + "\n") >= 0;
		}
		String[] shapeNames = { "Cube", "Cylinder", "Icosahedron", "Pentamid" };
		for (int i = 0; i < 4; i++) {
			named &= record(all, shapes[i]).indexOf("\nname=" + shapeNames[i] + "\n") >= 0
				&& MageTrainingArenaPlugin.SHAPE_NAMES[i].equals(shapeNames[i].toLowerCase());
		}
		check(named, "the names the lines use are the objs' own");
		String map150 = file(dir, "maps/m52_150.jm2");
		boolean placed = true;
		for (int i = 0; i < 8; i++) {
			placed &= map150.indexOf(": " + MageTrainingArenaPlugin.CUPBOARDS[i] + " 10") >= 0;
		}
		check(placed, "all eight cupboards stand on the Playground's map");
	}

	/** One [name] block of a config file, "" when it is not there. "" for name gives the whole file. */
	static String record(String all, String name) {
		if (name.length() == 0) {
			return all;
		}
		int at = all.indexOf("[" + name + "]\n");
		if (at < 0) {
			return "";
		}
		int end = all.indexOf("\n[", at + 1);
		return all.substring(at, end < 0 ? all.length() : end + 1);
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
