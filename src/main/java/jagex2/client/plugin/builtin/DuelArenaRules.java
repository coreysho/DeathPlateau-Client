package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

/**
 * The Duel Arena's interfaces and rules, as DeathPlateau-Content has them.
 *
 * THE RULES ARE ONE VARP, AND IT IS SENT. %dueloptions (varp 286, pack/varp.pack) is
 * transmit=yes (game_duelarena/configs/duelarena.varp:9-11): the first screen's tick boxes are
 * drawn from its bits (duel_select_type.if, script1op1=testbit,dueloptions,n), and the server
 * writes the second screen's rule lines from the same bits (duel_arena.rs2:304-357). So this reads
 * the bits rather than parsing those lines.
 *
 * THE BITS are duelarena.constant's. Eleven have a tick box on the first screen
 * (duel_arena_settings.rs2 [if_button,duel_select_type:*]); the labels are those boxes' own words
 * (duel_select_type.if *_text).
 *
 * THE WORN-SLOT RULES are one bit a slot from bit 14 (^duel_worn_options), by wearpos: 14 the hat,
 * 17 the weapon, 27 the quiver - the window's row of red crosses ("Neither player will be allowed to
 * wear items on their head."). Any of them set means gear comes off at the start, and the confirm
 * screen says only "Some worn items will be taken off." (~duel_any_worn_banned), so that is the one
 * line they make here too. Bits 2, 3 and 11 were the older window's No Weapons, No Armour and No
 * Jewellery switches; the content dropped them with the slot rules (DeathPlateau-Content#331).
 */
final class DuelArenaRules {

	private DuelArenaRules() {
	}

	// ---- pack/interface.pack
	static final int SELECT = 6575;          // duel_select_type, the first screen
	static final int SELECT_INV = 6669;      // duel_select_type:inv, your stake
	static final int SELECT_OTHERINV = 6670; // duel_select_type:otherinv, theirs
	static final int SELECT_OTHERPLAYER = 6671; // "Dueling with: <name>" (playerchallenge.rs2:61)
	static final int SELECT_STATUS = 6684;   // duel_select_type:status
	static final int CONFIRM = 6412;         // duel_confirm, the second screen
	static final int CONFIRM_BEFORE_HEADING = 6527; // duel_confirm:com_114, "Before the duel starts:"
	static final int MULTI2 = 2459;          // the two-option box ~p_choice2_header opens
	static final int MULTI2_HEADER = 2460;   // its header line (interface_chat/scripts/chat.rs2:20)

	/** pack/varp.pack: 286=dueloptions. */
	static final int VARP_OPTIONS = 286;

	/** What your own status line says once you have accepted and they have not (duel_arena.rs2:90). */
	static final String WAITING = "Waiting for other player...";
	/** The prefix of SELECT_OTHERPLAYER's text. */
	static final String DUELING_WITH = "Dueling with: ";
	/** duel_forfeit.rs2:11, the question a trapdoor asks. */
	static final String FORFEIT_QUESTION = "Do you wish to forfeit?";

	static final int NO_FORFEIT = 0;
	static final int NO_MOVEMENT = 1;
	static final int NO_RANGED = 4;
	static final int NO_MELEE = 5;
	static final int NO_MAGIC = 6;
	static final int NO_POTIONS = 7;
	static final int NO_FOOD = 8;
	static final int NO_PRAYER = 9;
	static final int OBSTACLES = 10;
	static final int FLOWER_POWER = 12;
	static final int NO_SPECS = 13;

	/** ^duel_worn_options: the first worn-slot bit, the hat's (^wearpos_hat = 0). */
	static final int WORN_OPTIONS = 14;
	/** ^wearpos_quiver, the last slot the window has a cross for (equip.constant). */
	static final int LAST_WEARPOS = 13;

	/** The tick boxes, in the order the confirm screen lists their rules (duel_arena.rs2:336-357). */
	static final int[] BOXES = { NO_FORFEIT, NO_MOVEMENT, NO_RANGED, NO_MELEE, NO_MAGIC, NO_SPECS,
		NO_POTIONS, NO_FOOD, NO_PRAYER, OBSTACLES, FLOWER_POWER };

	/** Each box's label, duel_select_type.if: no_forfeit_text .. no_specs_text and com_157. */
	static String label(int bit) {
		switch (bit) {
		case NO_FORFEIT: return "No Forfeit";
		case NO_MOVEMENT: return "No Movement";
		case NO_RANGED: return "No Ranged";
		case NO_MELEE: return "No Melee";
		case NO_MAGIC: return "No Magic";
		case NO_POTIONS: return "No Drinks";
		case NO_FOOD: return "No Food";
		case NO_PRAYER: return "No Prayer";
		case OBSTACLES: return "Obstacles";
		case FLOWER_POWER: return "Fun Weapons";
		case NO_SPECS: return "No Sp. Atk";
		default: return "";
		}
	}

	/** The two that cannot be undone once the fight starts: you cannot walk out of either. */
	static boolean isTrap(int bit) {
		return bit == NO_FORFEIT || bit == NO_MOVEMENT;
	}

	static boolean on(int options, int bit) {
		return (options >>> bit & 1) != 0;
	}

	/** One rule a line, in order, for the confirm screen's box. Empty for no rules. */
	static List<Integer> active(int options) {
		List<Integer> out = new ArrayList<Integer>();
		for (int bit : BOXES) {
			if (on(options, bit)) {
				out.add(bit);
			}
		}
		return out;
	}

	/**
	 * What you may fight with, as a line: "Fight with: Melee, Magic", or "flowers only" under Fun
	 * Weapons (duel_arena.rs2:432) - the summary the eleven boxes add up to.
	 */
	static String fightWith(int options) {
		if (on(options, FLOWER_POWER)) {
			return "Fight with: flowers only";
		}
		StringBuilder out = new StringBuilder();
		String[] styles = { "Melee", "Ranged", "Magic" };
		int[] bits = { NO_MELEE, NO_RANGED, NO_MAGIC };
		for (int i = 0; i < 3; i++) {
			if (!on(options, bits[i])) {
				out.append(out.length() == 0 ? "" : ", ").append(styles[i]);
			}
		}
		return "Fight with: " + (out.length() == 0 ? "nothing" : out.toString());
	}

	/** ~duel_any_worn_banned: whether any slot's cross is set, so some gear comes off at the start. */
	static boolean takesOffWorn(int options) {
		for (int wearpos = 0; wearpos <= LAST_WEARPOS; wearpos++) {
			if (on(options, WORN_OPTIONS + wearpos)) {
				return true;
			}
		}
		return false;
	}

	// ---- Where the duels are fought (duelarena.dbrow), world tiles {x1, z1, x2, z2}. Square
	// 52_50 starts at x 3328, z 3200.

	static final int[][] FIGHT_ZONES = {
		// duel_arena_fight_zones
		{ 3333, 3244, 3357, 3258 },
		{ 3364, 3225, 3388, 3239 },
		{ 3333, 3206, 3357, 3220 },
		// duel_arena_obstacle_fight_zones
		{ 3364, 3244, 3388, 3258 },
		{ 3333, 3225, 3357, 3239 },
		{ 3364, 3206, 3388, 3220 },
	};

	/** duel_arena_zones, 0_52_50_0_3 to 0_53_51_1_61: the whole arena, fights and challenge area. */
	static final int[] ARENA = { 3328, 3203, 3393, 3325 };

	static boolean inFight(int x, int z, int plane) {
		if (plane != 0) {
			return false;
		}
		for (int[] zone : FIGHT_ZONES) {
			if (inside(zone, x, z)) {
				return true;
			}
		}
		return false;
	}

	static boolean inArena(int x, int z, int plane) {
		return plane == 0 && inside(ARENA, x, z);
	}

	static boolean inside(int[] zone, int x, int z) {
		return x >= zone[0] && x <= zone[2] && z >= zone[1] && z <= zone[3];
	}
}
