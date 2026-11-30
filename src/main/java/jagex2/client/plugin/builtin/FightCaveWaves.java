package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

/**
 * The TzHaar Fight Cave's waves, as this server builds them.
 *
 * NOT A TABLE, BECAUSE THE CONTENT DOES NOT HAVE ONE. DeathPlateau-Content composes waves 1-62 by
 * subtraction (minigames/game_fightcave/scripts/fightcave.rs2:133-150, ~fightcave_spawn_wave):
 * take the highest tier whose threshold is at most what is left of the wave number, spawn that
 * monster, subtract, repeat. The thresholds are 2^k - 1 (fightcave.constant:31-35), which is what
 * puts Tok-Xil at the head of wave 7, Yt-MejKot at 15 and Ket-Zek at 31, and makes 62 two Ket-Zek.
 * Wave 63 is TzTok-Jad alone (fightcave.rs2:134-136), who calls four Yt-HurKot later in the fight
 * (fightcave.constant:72, fightcave_monsters.rs2:139-141).
 *
 * RuneLite's Fight Cave wave list is Old School's own table of 63 rows. The algorithm is used here
 * instead of copying that table because it is what this server actually spawns; the two agree on
 * the thirteen cells the content spot-checked (fightcave.constant:23-26), and an Old School table
 * would be wrong the day either of them changes.
 */
final class FightCaveWaves {

	private FightCaveWaves() {
	}

	/** ^fightcave_waves, fightcave.constant:27. Wave 63 is Jad's. */
	static final int WAVES = 63;

	/** ^fightcave_jad_wave, fightcave.constant:28. */
	static final int JAD_WAVE = 63;

	/**
	 * The five tiers, lowest first: fightcave.enum:4-12 (fightcave_tier_npc) and :16-24
	 * (fightcave_tier_threshold), which reads fightcave.constant:31-35.
	 */
	static final int[] THRESHOLD = { 1, 3, 7, 15, 31 };

	/** The npc each tier spawns, from pack/npc.pack (tzhaar_fightcave_swarm_1a .. _5a). */
	static final int[] NPC_ID = { 2734, 2736, 2739, 2741, 2743 };

	/** Their names and combat levels: the name= and vislevel= of each in scripts/_unpack/377/all.npc. */
	static final String[] NAME = { "Tz-Kih", "Tz-Kek", "Tok-Xil", "Yt-MejKot", "Ket-Zek" };
	static final int[] LEVEL = { 22, 45, 90, 180, 360 };

	/** TzTok-Jad (tzhaar_fightcave_swarm_boss) and his healers (tzhaar_fightcave_swarm_boss_cleric). */
	static final int JAD_ID = 2745;
	static final String JAD_NAME = "TzTok-Jad";
	static final int JAD_LEVEL = 702;
	static final int HEALER_ID = 2746;
	static final String HEALER_NAME = "Yt-HurKot";
	static final int HEALER_LEVEL = 108;

	/** ^fightcave_jad_healers, fightcave.constant:72. */
	static final int HEALERS = 4;

	/**
	 * How many of each tier a wave spawns, lowest tier first. All zeros for Jad's wave and for a
	 * number that is not a wave. The same walk as ~fightcave_spawn_wave, step for step.
	 */
	static int[] counts(int wave) {
		int[] out = new int[THRESHOLD.length];
		if (wave < 1 || wave >= JAD_WAVE) {
			return out;
		}
		int left = wave;
		while (left > 0) {
			int tier = THRESHOLD.length - 1;
			while (tier >= 0 && THRESHOLD[tier] > left) {
				tier--;
			}
			if (tier < 0) {
				break;
			}
			left -= THRESHOLD[tier];
			out[tier]++;
		}
		return out;
	}

	/**
	 * One wave's monsters as lines, the strongest first, in RuneLite's wording: "2x Ket-Zek - Level
	 * 360". Empty for a number that is not a wave.
	 */
	static List<String> monsters(int wave) {
		List<String> out = new ArrayList<String>();
		if (wave < 1 || wave > WAVES) {
			return out;
		}
		if (wave >= JAD_WAVE) {
			out.add(line(1, JAD_NAME, JAD_LEVEL));
			out.add(line(HEALERS, HEALER_NAME, HEALER_LEVEL) + ", called later");
			return out;
		}
		int[] counts = counts(wave);
		for (int tier = counts.length - 1; tier >= 0; tier--) {
			if (counts[tier] > 0) {
				out.add(line(counts[tier], NAME[tier], LEVEL[tier]));
			}
		}
		return out;
	}

	static String line(int count, String name, int level) {
		return count + "x " + name + " - Level " + level;
	}
}
