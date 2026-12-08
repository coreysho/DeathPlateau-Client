package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jagex2.client.plugin.Actor;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.ItemOverlay;
import jagex2.client.plugin.ItemSlot;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.SceneLoc;
import jagex2.client.plugin.Sprite;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;
import jagex2.client.plugin.event.MenuOptionClicked;

/**
 * RuneLite's Mage Training Arena: in the Alchemists' Playground, what each cupboard holds and which
 * item is worth the most to alchemise right now; in the Telekinetic Theatre, where to stand for each
 * cast that gets the statue to the exit; in the Enchantment Chamber, which shape pays the bonus; in
 * the Creature Graveyard, how much fruit the bones you hold will make.
 *
 * THE ARENA HERE IS THIS GAME'S OWN, written for Death Plateau in
 * scripts/areas/area_mage_training_arena (DeathPlateau-Bugs#174, #175), and it is not Old School's
 * in the ways that matter to a helper. Every rule below is read out of those scripts, and where they
 * differ from RuneLite's assumptions they win:
 *
 * NO ROOM HAS AN INTERFACE. Old School draws the alchemy values, the bonus shape and the points in
 * an overlay interface, and RuneLite reads them off it. Here the rooms send nothing: the pizazz
 * varps (mta.varp) are not transmitted and the values are worked out on the server from map_clock.
 * So the two rotations are LEARNT, from the game's own lines and from what alchemising pays, by
 * {@link RotationClock}: a cupboard's "It is worth 15 coins to the arena right now", fifteen coins
 * landing in the pack for an emerald, "...and earn 5 Enchantment pizazz points" from a Lvl-3 cast.
 *
 * THE ALCHEMISTS' PLAYGROUND (mta_alchemist.rs2). The cupboards never shuffle: loc_10783 always
 * holds leather boots, 10785 an adamant kiteshield, 10787 an adamant med helm, 10789 an emerald,
 * 10791 a rune longsword and 10793-10797 nothing. What rotates is the value: 1, 5, 8, 15 and 30
 * coins dealt round the five items in that order and moved one place every 100 ticks
 * (^mta_alch_round_ticks), so item s is worth VALUES[(s + round) % 5] with round = map_clock / 100,
 * and the item that costs no runes is (2 x round) % 5. One reading pins the round; the clock
 * learns when it turns over from the readings either side of it.
 *
 * THE TELEKINETIC THEATRE (mta_telekinetic.rs2). Ten mazes at fixed coords, each a rectangle whose
 * border ring is where you stand and whose inside is where the statue moves. A cast from the north
 * side slides it north until the next square is walled or out of the inside; from a corner it does
 * nothing. It must STOP on the exit square, which nothing on the map marks - so the exit is drawn
 * here too. The walls are the map's, read through {@code ctx.canStep} (API 29).
 *
 * THE ENCHANTMENT CHAMBER (mta_enchantment.rs2). The bonus shape is (map_clock / 40) % 4 - cube,
 * cylinder, icosahedron, pentamid - and is worth two extra points. Dragonstones come out of the
 * shape piles (one search in 32), never off the floor, so RuneLite's floor-dragonstone arrow has
 * nothing to point at and is left out.
 *
 * THE CREATURE GRAVEYARD (mta_graveyard.rs2). The four piles always give the same bones, worth 1, 2,
 * 3 and 4 fruit (magictraining_bones1-4), and fruit that does not fit in the pack is lost. So the
 * counter is green once the bones will fill the pack, rather than RuneLite's 16.
 *
 * WHAT IS DIFFERENT FROM RUNELITE, besides the above: no hint arrows (plugins here cannot set the
 * client's), so the best cupboard and the next place to stand are outlined instead; the cupboards'
 * pictures carry the item's value under them, there being no table on screen to read it from; and
 * the alchemy timer shows once the clock has seen a swap, as RuneLite's does, counting to the next.
 */
@PluginDescriptor(
	name = "Mage Training Arena",
	description = "Show helpful information for the Mage Training Arena minigame",
	key = "mta",
	apiLevel = 29
)
public final class MageTrainingArenaPlugin extends Plugin {

	// ------------------------------------------------------------------ settings, RuneLite's four

	@ConfigItem(keyName = "alchemy", name = "Enable alchemy room",
		description = "Configures whether or not the alchemy room overlay is enabled.")
	public boolean alchemy = true;

	@ConfigItem(keyName = "graveyard", name = "Enable graveyard room",
		description = "Configures whether or not the graveyard room overlay is enabled.")
	public boolean graveyard = true;

	@ConfigItem(keyName = "telekinetic", name = "Enable telekinetic room",
		description = "Configures whether or not the telekinetic room overlay is enabled.")
	public boolean telekinetic = true;

	@ConfigItem(keyName = "enchantment", name = "Enable enchantment room",
		description = "Configures whether or not the enchantment room overlay is enabled.")
	public boolean enchantment = true;

	// ------------------------------------------------------------------ the Alchemists' Playground

	/** pack/obj.pack, in ~mta_alch_slot's order: leather_boots, adamant_kiteshield, adamant_med_helm, emerald, rune_longsword. */
	static final int[] ALCH_ITEMS = { 1061, 1199, 1145, 1605, 1303 };

	/** Their names as oc_name gives them (all.obj), which is how the cupboard's line names them. */
	static final String[] ALCH_NAMES = { "Leather boots", "Adamant kiteshield", "Adamant med helm", "Emerald", "Rune longsword" };

	/** ~mta_alch_value_for: the five values, dealt round the items in this order. */
	static final int[] ALCH_VALUES = { 1, 5, 8, 15, 30 };

	/** ^mta_alch_round_ticks: a round is 100 ticks, sixty seconds. */
	static final int ALCH_ROUND_TICKS = 100;

	/** pack/loc.pack: the eight cupboards, loc_10783 to loc_10797 in steps of two; the first five hold ALCH_ITEMS in order. */
	static final int[] CUPBOARDS = { 10783, 10785, 10787, 10789, 10791, 10793, 10795, 10797 };

	/** pack/obj.pack: coins. */
	static final int COINS = 995;

	/** mta_alchemist.rs2, ~mta_cupboard's line for a room item. */
	static final Pattern FOUND = Pattern.compile(
		"^You find (.+)\\. It is worth (\\d+) coins to the arena right now(, and costs no runes to alchemise)?\\.$");

	/** RuneLite's IMAGE_Z_OFFSET: how high above a cupboard its item is drawn. */
	static final int IMAGE_HEIGHT = 150;

	// ------------------------------------------------------------------ the Enchantment Chamber

	/** pack/obj.pack, in ~mta_shape_slot's order: cube, cylinder, icosahedron, pentamid. */
	static final int[] SHAPES = { 6899, 6898, 6900, 6901 };

	/** ~mta_shape_name, and the shapes as the enchant line names them (lowercase(oc_name)). */
	static final String[] SHAPE_NAMES = { "cube", "cylinder", "icosahedron", "pentamid" };

	/** pack/loc.pack: the shape piles, loc_10799 to loc_10802, in the same order. */
	static final int[] PILES = { 10799, 10800, 10801, 10802 };

	/** ^mta_bonus_ticks: the bonus shape moves on every 40 ticks, twenty-four seconds. */
	static final int BONUS_TICKS = 40;

	/** ~mta_enchant_shape's line. A dragonstone's says "dragonstone" and never pays the bonus. */
	static final Pattern ENCHANTED = Pattern.compile("^You enchant the ([a-z]+) and earn (\\d+) Enchantment pizazz points\\.$");

	/** The spell, out of the menu row it was cast from: magic.if's "Enchant Lvl-3 Jewelry". */
	static final Pattern SPELL = Pattern.compile("Enchant Lvl-([1-6])");

	// ------------------------------------------------------------------ the Creature Graveyard

	/** pack/obj.pack: magictraining_bones1 to 4, worth 1 to 4 fruit (~mta_bone_value). */
	static final int[] BONES = { 6904, 6905, 6906, 6907 };

	/** A pack holds twenty-eight. */
	static final int PACK = 28;

	// ------------------------------------------------------------------ the Telekinetic Theatre

	/** pack/npc.pack: magictraining_maze_statue, the guardian you slide. */
	static final int STATUE = 5161;

	/** Every maze is in map square 52_151 (the coord literals in mta_telekinetic.rs2). */
	static final int THEATRE_X = 52 * 64;
	static final int THEATRE_Z = 151 * 64;

	/**
	 * The ten mazes as ~mta_maze_sw, ~mta_maze_ne, ~mta_maze_goal and ~mta_maze_start give them:
	 * { level, sw x, sw z, ne x, ne z, exit x, exit z, start x, start z }, square-local.
	 */
	static final int[][] MAZES = {
		{ 0, 9, 10, 20, 21, 14, 20, 10, 11 },
		{ 0, 40, 8, 51, 19, 47, 18, 44, 14 },
		{ 0, 9, 40, 20, 51, 19, 50, 15, 41 },
		{ 0, 37, 46, 48, 57, 39, 56, 38, 47 },
		{ 1, 17, 15, 28, 26, 25, 16, 23, 20 },
		{ 1, 47, 12, 58, 23, 57, 22, 48, 19 },
		{ 1, 12, 43, 23, 54, 13, 44, 22, 45 },
		{ 1, 45, 48, 56, 59, 55, 49, 46, 49 },
		{ 2, 10, 9, 21, 20, 11, 19, 18, 10 },
		{ 2, 14, 44, 25, 55, 17, 54, 18, 50 },
	};

	/** Directions, as the statue moves: the side you cast from. */
	static final int NORTH = 0;
	static final int SOUTH = 1;
	static final int EAST = 2;
	static final int WEST = 3;
	static final int[] DX = { 0, 0, 1, -1 };
	static final int[] DZ = { 1, -1, 0, 0 };

	// ------------------------------------------------------------------ colours, RuneLite's

	static final int GREEN = 0x00FF00;
	static final int RED = 0xFF0000;
	static final int YELLOW = 0xFFFF00;
	static final int ORANGE = 0xFFC800;
	static final int CYAN = 0x00FFFF;
	static final int WHITE = 0xFFFFFF;

	// ------------------------------------------------------------------ state

	/** The two rotations, learnt. */
	final RotationClock alchClock = new RotationClock(ALCH_ROUND_TICKS, ALCH_VALUES.length);
	final RotationClock bonusClock = new RotationClock(BONUS_TICKS, SHAPES.length);

	int tick;

	/** The spell level of the last Enchant cast from a menu, 0 before one. */
	int enchantLevel;

	/** What the pack held last tick, for an alchemy's coins: the five room items and the coins. */
	private int[] lastAlchCounts;
	private int lastCoins = -1;

	/** A room item that went down by one with no coins yet: its slot and the tick, for a pay-out a tick behind it. */
	private int pendingSlot = -1;
	private int pendingTick;

	/** Coins that arrived with no room item gone yet, and the tick: the other half, a tick ahead of it. */
	private int pendingCoins;
	private int pendingCoinsTick;

	/** The cupboards and piles in view, refreshed each tick: { world x, z, width, length, slot }. */
	private List<int[]> cupboards = new ArrayList<int[]>();
	private List<int[]> piles = new ArrayList<int[]>();

	/** The statue as last seen, and whether it moved since the tick before. */
	private int statueX = -1;
	private int statueZ = -1;
	private int statueDir = -1;
	private int mazeIndex = -1;

	/** What the maze overlay draws, worked out on the tick. */
	final MazeView maze = new MazeView();

	private InfoBox alchBox;
	private InfoBox bonusBox;
	private InfoBox graveBox;

	// ------------------------------------------------------------------ the rotation clock

	/**
	 * A rotation the server keeps on map_clock and never sends: {@code (map_clock / period) % positions}.
	 *
	 * The client's tick count and map_clock move together, one player-info packet a server tick, so
	 * they differ by a constant the client cannot see. Every offset that constant could have, modulo
	 * one full turn of the rotation, is a candidate - 500 for the alchemy values, 160 for the bonus
	 * shape - and each reading the game gives ("the round is 3 at this tick") strikes out the ones that
	 * disagree. One reading leaves a window a round wide; the first reading after a change puts the
	 * change between it and the last one before, and from then on the clock is exact to within that
	 * gap for as long as you stay logged in.
	 *
	 * A READING IS TAKEN AS TICK +/- 1. A message and the tick's player-info packet can arrive either
	 * side of each other, so a reading just after a change could otherwise strike out the right
	 * answer. And if a reading leaves nothing (a relog the client missed, a capped award that paid
	 * less), the clock starts again from that reading rather than trusting none.
	 */
	static final class RotationClock {

		final int period;
		final int positions;
		final boolean[] alive;
		boolean seen;

		RotationClock(int period, int positions) {
			this.period = period;
			this.positions = positions;
			this.alive = new boolean[period * positions];
			this.reset();
		}

		void reset() {
			this.seen = false;
			java.util.Arrays.fill(this.alive, true);
		}

		/** The round at a tick under one offset. */
		int round(int tick, int offset) {
			return Math.floorMod(Math.floorDiv(tick + offset, this.period), this.positions);
		}

		/** A reading: the round at this tick is (equal) or is not (!equal) {@code want}. */
		void observe(int tick, int want, boolean equal) {
			want = Math.floorMod(want, this.positions);
			boolean any = false;
			for (int pass = 0; pass < 2 && !any; pass++) {
				if (pass == 1) {
					java.util.Arrays.fill(this.alive, true);
				}
				for (int o = 0; o < this.alive.length; o++) {
					if (!this.alive[o]) {
						continue;
					}
					boolean fits = false;
					for (int d = -1; d <= 1 && !fits; d++) {
						fits = (this.round(tick + d, o) == want) == equal;
					}
					this.alive[o] = fits;
					any |= fits;
				}
			}
			this.seen = true;
		}

		/** The round most offsets still standing say it is, or -1 before the first reading. */
		int likely(int tick) {
			if (!this.seen) {
				return -1;
			}
			int[] votes = new int[this.positions];
			for (int o = 0; o < this.alive.length; o++) {
				if (this.alive[o]) {
					votes[this.round(tick, o)]++;
				}
			}
			int best = -1;
			for (int r = 0; r < this.positions; r++) {
				if (votes[r] > 0 && (best == -1 || votes[r] > votes[best])) {
					best = r;
				}
			}
			return best;
		}

		/**
		 * How many ticks the change could fall in: the shortest arc of the period that holds every
		 * offset still standing. A period after one reading, a few ticks once a change was seen.
		 */
		int uncertainty() {
			boolean[] phase = new boolean[this.period];
			int count = 0;
			for (int o = 0; o < this.alive.length; o++) {
				if (this.alive[o] && !phase[o % this.period]) {
					phase[o % this.period] = true;
					count++;
				}
			}
			if (!this.seen || count == 0) {
				return this.period;
			}
			// The longest run of phases nobody holds, round the circle; the rest is the arc.
			int longest = 0;
			for (int start = 0; start < this.period; start++) {
				if (phase[start]) {
					continue;
				}
				int run = 0;
				while (run < this.period && !phase[(start + run) % this.period]) {
					run++;
				}
				longest = Math.max(longest, run);
			}
			return this.period - longest;
		}

		/** Whether the change is known to a few ticks - RuneLite's timer only starts at a swap seen. */
		boolean pinned() {
			return this.seen && this.uncertainty() <= PINNED;
		}

		/** Ticks until the next change, the soonest any offset still standing allows. */
		int ticksToChange(int tick) {
			int soonest = this.period;
			for (int o = 0; o < this.alive.length; o++) {
				if (this.alive[o]) {
					soonest = Math.min(soonest, this.period - Math.floorMod(tick + o, this.period));
				}
			}
			return soonest;
		}
	}

	/**
	 * A change known to within this many ticks counts as known: six seconds. An alchemy every five
	 * ticks, give or take the tick either side a reading is allowed, pins it to about seven.
	 */
	static final int PINNED = 10;

	// ------------------------------------------------------------------ the rules, as the scripts have them

	/** ~mta_alch_value_for: what item {@code slot} is worth in {@code round}. */
	static int alchValue(int slot, int round) {
		return ALCH_VALUES[Math.floorMod(slot + round, ALCH_VALUES.length)];
	}

	/** The item worth 30 this round. */
	static int bestSlot(int round) {
		return Math.floorMod(ALCH_VALUES.length - 1 - round, ALCH_VALUES.length);
	}

	/** ~mta_alch_free_slot: the item that costs no runes this round. */
	static int freeSlot(int round) {
		return Math.floorMod(round * 2, ALCH_VALUES.length);
	}

	/** The round an item being worth {@code value} says it is, or -1 when the value is none of the five. */
	static int roundFor(int slot, int value) {
		for (int i = 0; i < ALCH_VALUES.length; i++) {
			if (ALCH_VALUES[i] == value) {
				return Math.floorMod(i - slot, ALCH_VALUES.length);
			}
		}
		return -1;
	}

	static int alchSlotByName(String name) {
		for (int i = 0; i < ALCH_NAMES.length; i++) {
			if (ALCH_NAMES[i].equalsIgnoreCase(name)) {
				return i;
			}
		}
		return -1;
	}

	static int shapeByName(String name) {
		for (int i = 0; i < SHAPE_NAMES.length; i++) {
			if (SHAPE_NAMES[i].equals(name)) {
				return i;
			}
		}
		return -1;
	}

	/**
	 * Whether {@code points} for a shape enchanted with a Lvl-{@code level} spell says it was the
	 * bonus shape: 1 yes, 0 no, -1 cannot tell. ~mta_enchant_shape pays the level, doubled for every
	 * tenth shape, then two more for the bonus shape - so the four answers are L, L+2, 2L and 2L+2,
	 * which only a Lvl-2 spell's 4 cannot tell apart.
	 */
	static int bonusFrom(int level, int points) {
		if (level < 1) {
			return -1;
		}
		boolean bonus = false;
		boolean plain = false;
		for (int tenth = 0; tenth <= 1; tenth++) {
			int base = tenth == 1 ? level * 2 : level;
			plain |= points == base;
			bonus |= points == base + 2;
		}
		return bonus == plain ? -1 : bonus ? 1 : 0;
	}

	/** The graveyard's count: the fruit the bones in the pack make, by ~mta_bone_value. */
	static int fruit(int[] bones) {
		int total = 0;
		for (int i = 0; i < BONES.length && i < bones.length; i++) {
			total += bones[i] * (i + 1);
		}
		return total;
	}

	/**
	 * RuneLite's counter colours, against the pack rather than 16: red with no bones, green once the
	 * fruit will fill every slot the cast leaves free (more would be lost - ~mta_grave_cast), orange
	 * in between.
	 */
	static int fruitColour(int fruit, int room) {
		if (fruit <= 0) {
			return RED;
		}
		return fruit >= room ? GREEN : ORANGE;
	}

	// ------------------------------------------------------------------ where you are

	static boolean inAlchemist(int level, int x, int z) {
		// ~mta_in_alchemist is level 2 and z 9600-9663; the x is the arena's square, 52_150, so a
		// level-2 dungeon elsewhere on that row of the map is not taken for it.
		return level == 2 && x >> 6 == 52 && z >= 9600 && z < 9664;
	}

	static boolean inEnchantment(int level, int x, int z) {
		return level == 0 && x >= 3336 && x < 3392 && z >= 9616 && z < 9664;
	}

	static boolean inGraveyard(int level, int x, int z) {
		return level == 1 && x >= 3336 && x < 3392 && z >= 9616 && z < 9664;
	}

	/** ~mta_maze_at: the maze (0-9) whose rectangle, border included, holds the tile, or -1. */
	static int mazeAt(int level, int x, int z) {
		for (int i = 0; i < MAZES.length; i++) {
			int[] m = MAZES[i];
			if (level == m[0] && x >= THEATRE_X + m[1] && x <= THEATRE_X + m[3] && z >= THEATRE_Z + m[2] && z <= THEATRE_Z + m[4]) {
				return i;
			}
		}
		return -1;
	}

	// ------------------------------------------------------------------ the maze

	/** Whether one step is open, in world tiles. The plugin asks the client's map; the test, its own. */
	interface Walls {
		boolean canStep(int x, int z, int dx, int dz);
	}

	/** A maze in world tiles. */
	static final class Maze {
		final int swX, swZ, neX, neZ, exitX, exitZ;

		Maze(int[] m) {
			this.swX = THEATRE_X + m[1];
			this.swZ = THEATRE_Z + m[2];
			this.neX = THEATRE_X + m[3];
			this.neZ = THEATRE_Z + m[4];
			this.exitX = THEATRE_X + m[5];
			this.exitZ = THEATRE_Z + m[6];
		}

		boolean inside(int x, int z) {
			return x > this.swX && x < this.neX && z > this.swZ && z < this.neZ;
		}

		/**
		 * Where a cast from {@code side} leaves the statue: ~mta_grab_statue's loop, a square at a
		 * time while the next is inside the maze and walkable to. { x, z }.
		 */
		int[] slide(Walls walls, int x, int z, int side) {
			int dx = DX[side];
			int dz = DZ[side];
			while (this.inside(x + dx, z + dz) && walls.canStep(x, z, dx, dz)) {
				x += dx;
				z += dz;
			}
			return new int[] { x, z };
		}

		/**
		 * The fewest casts from the statue's square to the exit, as a list of sides to cast from in
		 * order: empty when it is already there, null when no casts can get it there. A breadth-first
		 * search over the squares the statue can stop on - RuneLite's build.
		 */
		List<Integer> solve(Walls walls, int fromX, int fromZ) {
			if (fromX == this.exitX && fromZ == this.exitZ) {
				return new ArrayList<Integer>();
			}
			int w = this.neX - this.swX + 1;
			int h = this.neZ - this.swZ + 1;
			int[] cameFrom = new int[w * h];
			int[] sideTo = new int[w * h];
			java.util.Arrays.fill(cameFrom, -2);
			int start = (fromX - this.swX) + (fromZ - this.swZ) * w;
			if (fromX < this.swX || fromX > this.neX || fromZ < this.swZ || fromZ > this.neZ) {
				return null;
			}
			cameFrom[start] = -1;
			java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<Integer>();
			queue.add(start);
			while (!queue.isEmpty()) {
				int at = queue.poll();
				int x = this.swX + at % w;
				int z = this.swZ + at / w;
				for (int side = 0; side < 4; side++) {
					int[] to = this.slide(walls, x, z, side);
					int next = (to[0] - this.swX) + (to[1] - this.swZ) * w;
					if (cameFrom[next] != -2) {
						continue;
					}
					cameFrom[next] = at;
					sideTo[next] = side;
					if (to[0] == this.exitX && to[1] == this.exitZ) {
						List<Integer> moves = new ArrayList<Integer>();
						for (int back = next; cameFrom[back] != -1; back = cameFrom[back]) {
							moves.add(0, sideTo[back]);
						}
						return moves;
					}
					queue.add(next);
				}
			}
			return null;
		}

		/** The side a player standing here casts from, or -1 for a corner or anywhere else (~mta_grab_statue). */
		int sideOf(int x, int z) {
			boolean onX = x == this.swX || x == this.neX;
			boolean onZ = z == this.swZ || z == this.neZ;
			if (x < this.swX || x > this.neX || z < this.swZ || z > this.neZ || onX == onZ) {
				return -1;
			}
			if (onZ) {
				return z == this.neZ ? NORTH : SOUTH;
			}
			return x == this.neX ? EAST : WEST;
		}

		/** RuneLite's getIndicatorLine: the squares of a side you can cast from, corners left off. { x, z } each. */
		List<int[]> line(int side) {
			List<int[]> out = new ArrayList<int[]>();
			if (side == NORTH || side == SOUTH) {
				int z = side == NORTH ? this.neZ : this.swZ;
				for (int x = this.swX + 1; x < this.neX; x++) {
					out.add(new int[] { x, z });
				}
			} else {
				int x = side == EAST ? this.neX : this.swX;
				for (int z = this.swZ + 1; z < this.neZ; z++) {
					out.add(new int[] { x, z });
				}
			}
			return out;
		}

		/** RuneLite's nearest: the square of a side closest to a point, by Manhattan distance, the first of a tie. */
		int[] nearest(int side, int x, int z) {
			int[] best = null;
			int dist = Integer.MAX_VALUE;
			for (int[] p : this.line(side)) {
				int d = Math.abs(p[0] - x) + Math.abs(p[1] - z);
				if (best == null || d < dist) {
					best = p;
					dist = d;
				}
			}
			return best;
		}

		/**
		 * RuneLite's optimal: where to stand for move {@code index}. The nearest square of that side
		 * to you - pulled toward the side after it when there is one, so the walk to the cast after
		 * is short too.
		 */
		int[] optimal(List<Integer> moves, int index, int meX, int meZ) {
			if (moves == null || moves.size() <= index) {
				return null;
			}
			int[] nearNext = this.nearest(moves.get(index), meX, meZ);
			if (moves.size() <= index + 1) {
				return nearNext;
			}
			int[] nearAfter = this.nearest(moves.get(index + 1), nearNext[0], nearNext[1]);
			return this.nearest(moves.get(index), nearAfter[0], nearAfter[1]);
		}
	}

	/** What the theatre's overlay draws this tick, in world tiles. */
	static final class MazeView {
		Maze maze;
		int statueX = -1;
		int statueZ = -1;
		/** The colour of the statue's square and the place to stand: green, red or yellow. */
		int colour;
		/** Where the statue is sliding to, or null when it is still. */
		int[] destination;
		int[] stand;
		int[] standAfter;
		List<Integer> moves;

		void clear() {
			this.maze = null;
			this.statueX = -1;
			this.statueZ = -1;
			this.destination = null;
			this.stand = null;
			this.standAfter = null;
			this.moves = null;
		}
	}

	/**
	 * RuneLite's onGameTick for the theatre, given the statue's square and the way it moved since the
	 * last tick (-1 for still): the casts from where it will come to rest, the colour, and the two
	 * places to stand.
	 */
	static void plan(MazeView view, Maze maze, Walls walls, int statueX, int statueZ, int movingSide, int meX, int meZ) {
		view.clear();
		view.maze = maze;
		view.statueX = statueX;
		view.statueZ = statueZ;
		int fromX = statueX;
		int fromZ = statueZ;
		if (movingSide >= 0) {
			int[] rest = maze.slide(walls, statueX, statueZ, movingSide);
			view.destination = rest;
			fromX = rest[0];
			fromZ = rest[1];
		}
		if (fromX == maze.exitX && fromZ == maze.exitZ) {
			view.moves = new ArrayList<Integer>();
			view.colour = YELLOW;
			return;
		}
		view.moves = maze.solve(walls, fromX, fromZ);
		if (movingSide >= 0) {
			view.colour = YELLOW;
		} else if (view.moves != null && !view.moves.isEmpty() && maze.sideOf(meX, meZ) == view.moves.get(0)) {
			view.colour = GREEN;
		} else {
			view.colour = RED;
		}
		view.stand = maze.optimal(view.moves, 0, meX, meZ);
		view.standAfter = maze.optimal(view.moves, 1, meX, meZ);
	}

	// ------------------------------------------------------------------ lifecycle

	protected void startUp() {
		this.alchClock.reset();
		this.bonusClock.reset();
		this.enchantLevel = 0;
		this.lastAlchCounts = null;
		this.lastCoins = -1;
		this.pendingSlot = -1;
		this.pendingCoins = 0;
		this.cupboards = new ArrayList<int[]>();
		this.piles = new ArrayList<int[]>();
		this.statueX = -1;
		this.statueDir = -1;
		this.maze.clear();
		this.alchBox = null;
		this.bonusBox = null;
		this.graveBox = null;
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public boolean movable() {
				return false;
			}

			public void render(OverlayGraphics g) {
				if (MageTrainingArenaPlugin.this.ctx.isLoggedIn()) {
					MageTrainingArenaPlugin.this.draw(g);
				}
			}
		});
		this.addItemOverlay(new Items());
	}

	protected void shutDown() {
		this.hideBoxes(true, true, true);
		this.maze.clear();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		// A new login is a new offset between the client's ticks and map_clock.
		this.alchClock.reset();
		this.bonusClock.reset();
		this.lastAlchCounts = null;
		this.lastCoins = -1;
		this.pendingSlot = -1;
		this.pendingCoins = 0;
		this.statueX = -1;
		this.statueDir = -1;
		this.maze.clear();
		this.hideBoxes(true, true, true);
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event) {
		Matcher m = SPELL.matcher(SkillingSession.plain(event.option));
		if (m.find()) {
			this.enchantLevel = Integer.parseInt(m.group(1));
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (event.type != 0 || !this.ctx.isLoggedIn()) {
			return;
		}
		this.read(SkillingSession.plain(event.message), this.ctx.getPlane(), this.ctx.getTrueTileX(), this.ctx.getTrueTileZ());
	}

	/** A game line, in the room it was said in. */
	void read(String line, int level, int x, int z) {
		if (inAlchemist(level, x, z)) {
			Matcher m = FOUND.matcher(line);
			if (m.matches()) {
				int slot = alchSlotByName(m.group(1));
				int round = slot < 0 ? -1 : roundFor(slot, Integer.parseInt(m.group(2)));
				if (round >= 0) {
					this.alchClock.observe(this.tick, round, true);
				}
			}
		}
		if (inEnchantment(level, x, z)) {
			Matcher m = ENCHANTED.matcher(line);
			if (m.matches()) {
				int shape = shapeByName(m.group(1));
				int bonus = shape < 0 ? -1 : bonusFrom(this.enchantLevel, Integer.parseInt(m.group(2)));
				if (bonus >= 0) {
					this.bonusClock.observe(this.tick, shape, bonus == 1);
				}
			}
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		this.tick = event.count;
		if (!this.ctx.isLoggedIn()) {
			return;
		}
		int level = this.ctx.getPlane();
		int x = this.ctx.getTrueTileX();
		int z = this.ctx.getTrueTileZ();
		boolean alch = this.alchemy && inAlchemist(level, x, z);
		boolean ench = this.enchantment && inEnchantment(level, x, z);
		boolean grave = this.graveyard && inGraveyard(level, x, z);
		this.hideBoxes(!alch, !ench, !grave);

		if (inAlchemist(level, x, z)) {
			this.watchAlchemy();
		} else {
			this.lastAlchCounts = null;
		}
		this.cupboards = alch ? this.scan(CUPBOARDS) : new ArrayList<int[]>();
		this.piles = ench ? this.scan(PILES) : new ArrayList<int[]>();
		if (alch) {
			this.showAlchBox();
		}
		if (ench) {
			this.showBonusBox();
		}
		if (grave) {
			this.showGraveBox();
		}

		int maze = this.telekinetic ? mazeAt(level, x, z) : -1;
		if (maze != this.mazeIndex) {
			// A new maze (solving one sends you on to the next): its statue is not the last one moving.
			this.statueX = -1;
			this.statueDir = -1;
			this.mazeIndex = maze;
		}
		if (maze < 0) {
			this.maze.clear();
		} else {
			this.watchMaze(new Maze(MAZES[maze]), x, z);
		}
		if (alch || ench) {
			// The pack's outline follows the rotation, which changes with nothing in the pack changing.
			this.ctx.requestSidebarRedraw();
		}
	}

	/**
	 * An alchemy's pay-out as a reading: a room item one fewer and its value in coins more, in the
	 * same tick or the next (the two inventory updates can land either side of a tick).
	 */
	private void watchAlchemy() {
		int[] counts = new int[ALCH_ITEMS.length];
		for (int i = 0; i < counts.length; i++) {
			counts[i] = this.ctx.countObj(ALCH_ITEMS[i]);
		}
		int coins = this.ctx.countObj(COINS);
		if (this.lastAlchCounts != null) {
			int dropped = -1;
			int drops = 0;
			for (int i = 0; i < counts.length; i++) {
				if (counts[i] < this.lastAlchCounts[i]) {
					drops++;
					dropped = this.lastAlchCounts[i] - counts[i] == 1 ? i : -1;
				}
			}
			if (drops == 1 && dropped >= 0) {
				this.pendingSlot = dropped;
				this.pendingTick = this.tick;
			} else if (drops > 0) {
				this.pendingSlot = -1;
		this.pendingCoins = 0;
			}
			int gained = coins - this.lastCoins;
			if (gained > 0) {
				this.pendingCoins = gained;
				this.pendingCoinsTick = this.tick;
			} else if (gained < 0) {
				this.pendingCoins = 0; // the collector took them
			}
			if (this.pendingSlot >= 0 && this.pendingCoins > 0
					&& Math.abs(this.pendingTick - this.pendingCoinsTick) <= 1 && this.tick - Math.min(this.pendingTick, this.pendingCoinsTick) <= 1) {
				int round = roundFor(this.pendingSlot, this.pendingCoins);
				if (round >= 0) {
					this.alchClock.observe(Math.max(this.pendingTick, this.pendingCoinsTick), round, true);
				}
				this.pendingSlot = -1;
		this.pendingCoins = 0;
				this.pendingCoins = 0;
			}
		}
		this.lastAlchCounts = counts;
		this.lastCoins = coins;
	}

	private void watchMaze(Maze maze, int meX, int meZ) {
		Actor statue = null;
		List<Actor> npcs = this.ctx.getNpcs();
		for (int i = 0; i < npcs.size(); i++) {
			Actor a = npcs.get(i);
			if (a.npcId != STATUE) {
				continue;
			}
			int sx = this.ctx.sceneToWorldX(a.sceneTileX);
			int sz = this.ctx.sceneToWorldZ(a.sceneTileZ);
			if (maze.inside(sx, sz)) {
				statue = a;
				break;
			}
		}
		if (statue == null) {
			this.maze.clear();
			this.statueX = -1;
			this.statueDir = -1;
			return;
		}
		int sx = this.ctx.sceneToWorldX(statue.sceneTileX);
		int sz = this.ctx.sceneToWorldZ(statue.sceneTileZ);
		this.statueDir = movedSide(this.statueX, this.statueZ, sx, sz);
		this.statueX = sx;
		this.statueZ = sz;
		plan(this.maze, maze, this.walls, sx, sz, this.statueDir, meX, meZ);
	}

	/** The client's own map, through ctx.canStep (API 29). */
	private final Walls walls = new Walls() {
		public boolean canStep(int x, int z, int dx, int dz) {
			return MageTrainingArenaPlugin.this.ctx.canStep(
				MageTrainingArenaPlugin.this.ctx.worldToSceneX(x), MageTrainingArenaPlugin.this.ctx.worldToSceneZ(z), dx, dz);
		}
	};

	/** The side a statue that went from one square to the next was cast from, or -1 if it stayed put. */
	static int movedSide(int fromX, int fromZ, int toX, int toZ) {
		// A step or two along one line is a slide (the drawn square can catch up two at once); any
		// other jump is a statue put back at a maze's start, which is not moving at all.
		int dx = Math.abs(toX - fromX);
		int dz = Math.abs(toZ - fromZ);
		if (fromX < 0 || dx + dz == 0 || dx > 0 && dz > 0 || dx + dz > 2) {
			return -1;
		}
		if (toX != fromX) {
			return toX > fromX ? EAST : WEST;
		}
		return toZ > fromZ ? NORTH : SOUTH;
	}

	/** The given locs in view: { world x, z, width, length, index into ids }. */
	private List<int[]> scan(int[] ids) {
		List<int[]> out = new ArrayList<int[]>();
		List<SceneLoc> found = this.ctx.findLocs(ids);
		for (int i = 0; i < found.size(); i++) {
			SceneLoc loc = found.get(i);
			int index = -1;
			for (int k = 0; k < ids.length; k++) {
				if (ids[k] == loc.id) {
					index = k;
				}
			}
			out.add(new int[] { this.ctx.sceneToWorldX(loc.sceneTileX), this.ctx.sceneToWorldZ(loc.sceneTileZ),
				loc.width, loc.length, index });
		}
		return out;
	}

	// ------------------------------------------------------------------ the boxes

	private void hideBoxes(boolean alch, boolean ench, boolean grave) {
		if (alch && this.alchBox != null) {
			this.removeInfoBox(this.alchBox);
			this.alchBox = null;
		}
		if (ench && this.bonusBox != null) {
			this.removeInfoBox(this.bonusBox);
			this.bonusBox = null;
		}
		if (grave && this.graveBox != null) {
			this.removeInfoBox(this.graveBox);
			this.graveBox = null;
		}
	}

	/** RuneLite's AlchemyRoomTimer: from the first swap seen, the time until the next. */
	private void showAlchBox() {
		int round = this.alchClock.likely(this.tick);
		if (round < 0 || !this.alchClock.pinned()) {
			if (this.alchBox != null) {
				this.removeInfoBox(this.alchBox);
				this.alchBox = null;
			}
			return;
		}
		if (this.alchBox == null) {
			this.alchBox = new InfoBox("Alchemy");
			this.addInfoBox(this.alchBox);
		}
		this.alchBox.setObjIcon(ALCH_ITEMS[bestSlot(round)]);
		this.alchBox.setText(SkillingBox.clock(this.alchClock.ticksToChange(this.tick) * 600L));
		this.alchBox.setTooltip("Time until items swap");
	}

	/** The bonus shape, which Old School puts on the room's interface and this game does not. */
	private void showBonusBox() {
		int shape = this.bonusClock.likely(this.tick);
		if (shape < 0) {
			if (this.bonusBox != null) {
				this.removeInfoBox(this.bonusBox);
				this.bonusBox = null;
			}
			return;
		}
		if (this.bonusBox == null) {
			this.bonusBox = new InfoBox("Bonus shape");
			this.addInfoBox(this.bonusBox);
		}
		this.bonusBox.setObjIcon(SHAPES[shape]);
		this.bonusBox.setText(this.bonusClock.pinned() ? SkillingBox.clock(this.bonusClock.ticksToChange(this.tick) * 600L) : "");
		this.bonusBox.setTooltip(bonusTooltip(shape, this.bonusClock.pinned()));
	}

	static String bonusTooltip(int shape, boolean pinned) {
		return "Bonus shape: " + SHAPE_NAMES[shape] + " (2 extra pizazz points)"
			+ (pinned ? "" : ". Enchant a shape to set the clock");
	}

	/** RuneLite's GraveyardCounter. */
	private void showGraveBox() {
		int[] bones = new int[BONES.length];
		int slots = 0;
		for (int i = 0; i < BONES.length; i++) {
			bones[i] = this.ctx.countObj(BONES[i]);
		}
		int used = 0;
		int size = this.ctx.getInventorySize();
		for (int slot = 0; slot < size; slot++) {
			if (this.ctx.getInventoryObjId(slot) >= 0) {
				used++;
			}
		}
		for (int i = 0; i < BONES.length; i++) {
			slots += bones[i];
		}
		// The cast takes the bones away first, so their slots are free for the fruit.
		int room = (size > 0 ? size : PACK) - used + slots;
		int fruit = fruit(bones);
		if (this.graveBox == null) {
			this.graveBox = new InfoBox("Graveyard").setObjIcon(BONES[0]);
			this.addInfoBox(this.graveBox);
		}
		this.graveBox.setText(Integer.toString(fruit));
		this.graveBox.setTextColour(fruitColour(fruit, room));
		this.graveBox.setTooltip(fruit + " fruit from the bones you hold; room for " + room);
	}

	// ------------------------------------------------------------------ drawing

	void draw(OverlayGraphics g) {
		int level = this.ctx.getPlane();
		int x = this.ctx.getTrueTileX();
		int z = this.ctx.getTrueTileZ();
		if (this.alchemy && inAlchemist(level, x, z)) {
			this.drawAlchemy(g);
		}
		if (this.enchantment && inEnchantment(level, x, z)) {
			this.drawEnchantment(g);
		}
		if (this.telekinetic && this.maze.maze != null) {
			this.drawMaze(g);
		}
	}

	/** RuneLite's AlchemyRoom.under: each cupboard's item over it, and the best one marked. */
	private void drawAlchemy(OverlayGraphics g) {
		int round = this.alchClock.likely(this.tick);
		g.setFont(OverlayGraphics.FONT_SMALL);
		for (int i = 0; i < this.cupboards.size(); i++) {
			int[] c = this.cupboards.get(i);
			int slot = c[4];
			if (slot < 0 || slot >= ALCH_ITEMS.length) {
				continue; // RuneLite skips an empty cupboard
			}
			int sx = this.ctx.worldToSceneX(c[0]);
			int sz = this.ctx.worldToSceneZ(c[1]);
			if (round >= 0 && slot == bestSlot(round)) {
				for (int dx = 0; dx < c[2]; dx++) {
					for (int dz = 0; dz < c[3]; dz++) {
						TileIndicatorsPlugin.outlineTile(this.ctx, g, sx + dx, sz + dz, GREEN, 2);
					}
				}
			}
			if (!this.ctx.project(sx * 128 + c[2] * 64, sz * 128 + c[3] * 64, IMAGE_HEIGHT)) {
				continue;
			}
			int px = this.ctx.getProjectedX();
			int py = this.ctx.getProjectedY();
			Sprite icon = this.ctx.getObjIcon(ALCH_ITEMS[slot], 1);
			if (icon != null) {
				g.sprite(px - icon.width() / 2, py - icon.height() / 2, icon);
			}
			if (round >= 0) {
				g.textCentredOutlined(px, py + 22, cupboardLabel(slot, round), slot == bestSlot(round) ? GREEN : WHITE);
			}
		}
	}

	/** Under a cupboard's picture: what its item is worth now, and whether it costs runes. */
	static String cupboardLabel(int slot, int round) {
		return alchValue(slot, round) + (slot == freeSlot(round) ? " (free)" : "");
	}

	/** The bonus shape's piles. */
	private void drawEnchantment(OverlayGraphics g) {
		int shape = this.bonusClock.likely(this.tick);
		if (shape < 0) {
			return;
		}
		for (int i = 0; i < this.piles.size(); i++) {
			int[] p = this.piles.get(i);
			if (p[4] != shape) {
				continue;
			}
			for (int dx = 0; dx < p[2]; dx++) {
				for (int dz = 0; dz < p[3]; dz++) {
					TileIndicatorsPlugin.outlineTile(this.ctx, g, this.ctx.worldToSceneX(p[0] + dx), this.ctx.worldToSceneZ(p[1] + dz), GREEN);
				}
			}
		}
	}

	/** RuneLite's TelekineticRoom.under, and the exit square, which this map does not mark. */
	private void drawMaze(OverlayGraphics g) {
		MazeView v = this.maze;
		this.tile(g, v.maze.exitX, v.maze.exitZ, WHITE);
		if (v.destination != null) {
			this.tile(g, v.destination[0], v.destination[1], ORANGE);
		}
		if (v.moves != null && !v.moves.isEmpty()) {
			this.tile(g, v.statueX, v.statueZ, v.colour);
			if (v.stand != null) {
				this.tile(g, v.stand[0], v.stand[1], v.colour);
			}
			if (v.standAfter != null) {
				this.tile(g, v.standAfter[0], v.standAfter[1], CYAN);
			}
		}
	}

	private void tile(OverlayGraphics g, int x, int z, int colour) {
		TileIndicatorsPlugin.outlineTile(this.ctx, g, this.ctx.worldToSceneX(x), this.ctx.worldToSceneZ(z), colour);
	}

	/** RuneLite's MTAItemOverlay: the best item to alchemise, and here the bonus shape too, outlined green in the pack. */
	final class Items extends ItemOverlay {

		public void render(OverlayGraphics g, ItemSlot item) {
			MageTrainingArenaPlugin p = MageTrainingArenaPlugin.this;
			if (!p.ctx.isLoggedIn()) {
				return;
			}
			int want = p.highlighted(p.ctx.getPlane(), p.ctx.getTrueTileX(), p.ctx.getTrueTileZ());
			if (want >= 0 && item.itemId() == want) {
				g.box(item.x(), item.y(), item.width(), item.height(), GREEN);
			}
		}
	}

	/** The obj to outline in the pack where you stand, or -1. */
	int highlighted(int level, int x, int z) {
		if (this.alchemy && inAlchemist(level, x, z)) {
			int round = this.alchClock.likely(this.tick);
			return round < 0 ? -1 : ALCH_ITEMS[bestSlot(round)];
		}
		if (this.enchantment && inEnchantment(level, x, z)) {
			int shape = this.bonusClock.likely(this.tick);
			return shape < 0 ? -1 : SHAPES[shape];
		}
		return -1;
	}
}
