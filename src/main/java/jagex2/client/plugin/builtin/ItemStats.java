package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

/**
 * What eating, drinking or wearing an item would do, worked out against the player's own levels.
 * The rule half of Item stats; ItemStatsPlugin draws it. Pure, so the test can drive it with no
 * client.
 *
 * THE NUMBERS ARE THE SERVER'S. ItemStatTable is generated from the content's consume table and
 * the obj configs' bonus params (tools/itemstats/make_itemstats.py), and the arithmetic here is the
 * engine's, step for step - Engine-TS src/engine/script/handlers/PlayerOps.ts:
 *
 *   stat_boost  boost = constant + base * percent / 100, truncated;
 *               level = max(min(current + boost, base + boost), current), at most 255
 *   stat_drain  level = max(current - (constant + current * percent / 100), 0)
 *   stat_heal   level = max(min(current + (constant + base * percent / 100), base), current)
 *
 * and ~consume_effect_stats's hitpoints rule (a negative hitpoints stat_change is not a drain, it
 * is ~damage_self of scale(percent, 100, current hitpoints) + constant), and healenergy's cap at
 * full. A food is not "+20 Hitpoints" off a wiki: it is what this server's shark row does to these
 * levels, so 95 of 99 hitpoints reads +4.
 *
 * THE STEPS RUN IN THE ENGINE'S ORDER - every stat_change, then every stat_heal, then the energy -
 * and each one reads the level the last one left. That is not pedantry: a Zamorak brew's damage is
 * 12% of the hitpoints you have at that moment, and a row that touched one stat twice would boost
 * a drained level, not the one you started with.
 */
final class ItemStats {

	private ItemStats() {
	}

	// ------------------------------------------------------------------ the table, parsed once

	/** A step's kind, as the generated table spells it. */
	static final int BOOST = 0;
	static final int DRAIN = 1;
	static final int DAMAGE = 2;
	static final int HEAL = 3;
	static final int ENERGY = 4;

	/** The skill a run-energy change is reported against: none of the client's. */
	static final int RUN_ENERGY = -1;

	/** How many bonuses a wearable has, in ~equip_get_bonuses's order. */
	static final int BONUSES = 13;
	static final int STAB_ATTACK = 0;
	static final int SLASH_ATTACK = 1;
	static final int CRUSH_ATTACK = 2;
	static final int MAGIC_ATTACK = 3;
	static final int RANGED_ATTACK = 4;
	static final int STAB_DEFENCE = 5;
	static final int SLASH_DEFENCE = 6;
	static final int CRUSH_DEFENCE = 7;
	static final int MAGIC_DEFENCE = 8;
	static final int RANGED_DEFENCE = 9;
	static final int STRENGTH = 10;
	static final int PRAYER = 11;
	static final int RANGED_STRENGTH = 12;

	/** Where a wearable's row has its stackable flag, and where its bonuses start. */
	static final int STACKABLE = 3;
	static final int FIRST_BONUS = 4;

	private static int[] consumableIds;
	/** Per consumable, its steps flattened four to a step: kind, skill, constant, percent. */
	private static int[][] consumableSteps;
	private static int[] wornIds;
	/** Per wearable: wearpos, wearpos2, wearpos3, stackable (1 or 0), then the thirteen bonuses. */
	private static int[][] wornRows;

	private static synchronized void load() {
		if (consumableIds != null) {
			return;
		}
		int[] ids = new int[ItemStatTable.CONSUMABLE.length];
		int[][] steps = new int[ids.length][];
		for (int i = 0; i < ids.length; i++) {
			String row = ItemStatTable.CONSUMABLE[i];
			int bar = row.indexOf('|');
			ids[i] = Integer.parseInt(row.substring(0, bar));
			steps[i] = parseSteps(row.substring(bar + 1));
		}
		int[] worn = new int[ItemStatTable.WORN.length];
		int[][] rows = new int[worn.length][];
		for (int i = 0; i < worn.length; i++) {
			String[] parts = ItemStatTable.WORN[i].split("\\|");
			worn[i] = Integer.parseInt(parts[0]);
			String[] pos = parts[1].split(" ");
			String[] bonus = parts[2].split(" ");
			int[] row = new int[FIRST_BONUS + BONUSES];
			for (int j = 0; j < FIRST_BONUS; j++) {
				row[j] = Integer.parseInt(pos[j]);
			}
			for (int j = 0; j < BONUSES; j++) {
				row[FIRST_BONUS + j] = Integer.parseInt(bonus[j]);
			}
			rows[i] = row;
		}
		consumableSteps = steps;
		wornIds = worn;
		wornRows = rows;
		consumableIds = ids;
	}

	/** "B0,3,10;H3,2,0;E1000" -> {0,0,3,10, 3,3,2,0, 4,-1,1000,0}. */
	static int[] parseSteps(String code) {
		String[] parts = code.length() == 0 ? new String[0] : code.split(";");
		int[] out = new int[parts.length * 4];
		for (int i = 0; i < parts.length; i++) {
			char kind = parts[i].charAt(0);
			String[] n = parts[i].substring(1).split(",");
			int at = i * 4;
			if (kind == 'E') {
				out[at] = ENERGY;
				out[at + 1] = RUN_ENERGY;
				out[at + 2] = Integer.parseInt(n[0]);
				continue;
			}
			out[at] = kind == 'B' ? BOOST : kind == 'D' ? DRAIN : kind == 'X' ? DAMAGE : HEAL;
			out[at + 1] = Integer.parseInt(n[0]);
			out[at + 2] = Integer.parseInt(n[1]);
			out[at + 3] = Integer.parseInt(n[2]);
		}
		return out;
	}

	private static int find(int[] ids, int objId) {
		int lo = 0;
		int hi = ids.length - 1;
		while (lo <= hi) {
			int mid = (lo + hi) >>> 1;
			if (ids[mid] < objId) {
				lo = mid + 1;
			} else if (ids[mid] > objId) {
				hi = mid - 1;
			} else {
				return mid;
			}
		}
		return -1;
	}

	/** The steps eating or drinking the obj runs, or null for one that is not in the table. */
	static int[] steps(int objId) {
		load();
		int i = find(consumableIds, objId);
		return i < 0 ? null : consumableSteps[i];
	}

	/** {wearpos, wearpos2, wearpos3, stackable, bonus...} for an obj with a wearpos, or null. A copy. */
	static int[] worn(int objId) {
		load();
		int i = find(wornIds, objId);
		return i < 0 ? null : wornRows[i].clone();
	}

	/** The thirteen bonuses of a wearable, or null for an obj that cannot be worn. */
	static int[] bonuses(int objId) {
		int[] row = worn(objId);
		if (row == null) {
			return null;
		}
		int[] out = new int[BONUSES];
		System.arraycopy(row, FIRST_BONUS, out, 0, BONUSES);
		return out;
	}

	static int consumableCount() {
		load();
		return consumableIds.length;
	}

	static int wearableCount() {
		load();
		return wornIds.length;
	}

	// ------------------------------------------------------------------ a food or a potion

	/** One stat a consumable touches: where it is, where it would be, and the uncapped change. */
	static final class Change {

		/** The client's skill index, or RUN_ENERGY. */
		final int skill;
		final int before;
		int after;
		/** What the steps would have done with no cap: RuneLite's "theoretical". */
		int theoretical;

		Change(int skill, int before) {
			this.skill = skill;
			this.before = before;
			this.after = before;
		}

		int relative() {
			return this.after - this.before;
		}
	}

	/** RuneLite's Positivity: how good the change is, for its colour. */
	static final int WORSE = 0;
	static final int NO_CHANGE = 1;
	static final int BETTER_CAPPED = 2;
	static final int BETTER_SOMECAPPED = 3;
	static final int BETTER_UNCAPPED = 4;

	static int positivity(Change c) {
		int relative = c.relative();
		if (relative < 0) {
			return WORSE;
		}
		if (relative == 0) {
			return c.theoretical > 0 ? BETTER_CAPPED : NO_CHANGE;
		}
		return relative >= c.theoretical ? BETTER_UNCAPPED : BETTER_SOMECAPPED;
	}

	/**
	 * What the obj would change, one Change per stat in the order the steps first touch it, or
	 * null for an obj that is not food or drink here. {@code levels} and {@code bases} are the
	 * client's current and experience levels by skill index; {@code energy} is run energy in whole
	 * percent, as the client is sent it.
	 */
	static List<Change> consume(int objId, int[] levels, int[] bases, int energy) {
		int[] steps = steps(objId);
		return steps == null ? null : run(steps, levels, bases, energy);
	}

	/** The same for a list of steps as parseSteps makes them. */
	static List<Change> run(int[] steps, int[] levels, int[] bases, int energy) {
		int[] level = levels.clone();
		// healenergy works in hundredths of a percent (Engine-TS PlayerOps.ts HEALENERGY: 10000 is
		// full); the client is sent the whole percent, so the sum is done in the engine's units.
		int run = energy * 100;
		List<Change> out = new ArrayList<Change>();
		for (int at = 0; at < steps.length; at += 4) {
			int kind = steps[at];
			int skill = steps[at + 1];
			int constant = steps[at + 2];
			int percent = steps[at + 3];
			Change change = null;
			for (int i = 0; i < out.size(); i++) {
				if (out.get(i).skill == skill) {
					change = out.get(i);
				}
			}
			if (kind == ENERGY) {
				if (change == null) {
					change = new Change(RUN_ENERGY, energy);
					out.add(change);
				}
				run = Math.min(Math.max(run + constant, 0), 10000);
				change.after = run / 100;
				change.theoretical += constant / 100;
				continue;
			}
			if (skill < 0 || skill >= level.length || skill >= bases.length) {
				continue;
			}
			if (change == null) {
				change = new Change(skill, level[skill]);
				out.add(change);
			}
			int base = bases[skill];
			int current = level[skill];
			if (kind == BOOST) {
				int boost = constant + base * percent / 100;
				int boosted = Math.max(Math.min(current + boost, base + boost), current);
				level[skill] = Math.min(boosted, 255);
				change.theoretical += boost;
			} else if (kind == DRAIN) {
				int amount = constant + current * percent / 100;
				level[skill] = Math.max(current - amount, 0);
				change.theoretical -= amount;
			} else if (kind == DAMAGE) {
				// ~consume_effect_stats: scale(abs($percent), 100, stat(hitpoints)) + abs($constant)
				int damage = percent * current / 100 + constant;
				level[skill] = Math.max(current - damage, 0);
				change.theoretical -= damage;
			} else {
				int heal = constant + base * percent / 100;
				level[skill] = Math.max(Math.min(current + heal, base), current);
				change.theoretical += heal;
			}
			change.after = level[skill];
		}
		return out;
	}

	// ------------------------------------------------------------------ equipment

	/**
	 * ~wearpos_conflicts (player/scripts/equip.rs2): two objs cannot both be worn when any of one's
	 * three wearpos is any of the other's. It is what takes a shield off for a two-handed sword,
	 * and the sword off for a shield - so a comparison has to take both away, not just the slot.
	 */
	static boolean conflicts(int[] a, int[] b) {
		for (int i = 0; i < 3; i++) {
			if (a[i] < 0) {
				continue;
			}
			for (int j = 0; j < 3; j++) {
				if (a[i] == b[j]) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * What wearing the obj would change: its bonuses less those of everything it would take off,
	 * out of the worn inventory's obj ids (-1 empty). Null for an obj that cannot be worn.
	 *
	 * MORE OF A STACK YOU ALREADY HAVE ON takes nothing off - ~try_equip's stackable early return,
	 * arrows onto arrows - so that compares against nothing and answers the obj's own bonuses,
	 * which is what a player hovering their spare arrows wants to read. A second scimitar is not a
	 * stack: it swaps for the first, and the comparison comes out even.
	 */
	static int[] compared(int objId, int[] wornIds) {
		int[] row = worn(objId);
		if (row == null) {
			return null;
		}
		int[] out = new int[BONUSES];
		System.arraycopy(row, FIRST_BONUS, out, 0, BONUSES);
		if (wornIds == null) {
			return out;
		}
		for (int slot = 0; slot < wornIds.length && row[STACKABLE] == 1; slot++) {
			if (wornIds[slot] == objId) {
				return out;
			}
		}
		for (int slot = 0; slot < wornIds.length; slot++) {
			int[] other = wornIds[slot] < 0 ? null : worn(wornIds[slot]);
			if (other == null || !conflicts(row, other)) {
				continue;
			}
			for (int i = 0; i < BONUSES; i++) {
				out[i] -= other[FIRST_BONUS + i];
			}
		}
		return out;
	}
}
