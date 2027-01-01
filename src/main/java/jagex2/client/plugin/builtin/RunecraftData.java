package jagex2.client.plugin.builtin;

/**
 * What the Runecraft plugin knows about this game's Abyss and essence pouches, every number of it
 * read off DeathPlateau-Content rather than OSRS. RunecraftTest checks each one against the content
 * files it cites, so a renumbered pack or a reworded line fails a named check instead of quietly
 * marking nothing.
 *
 * THE ABYSS is m47_75 (maps/m47_75.jm2). Its thirteen rifts are wall decorations (shape 4) and its
 * twelve outer-ring obstacles are multilocs that the abyssal_warp varp's rcu_abyssal_generator bits
 * turn into a rock, tendrils, a boil, eyes, a gap, a passage or a blockage
 * (areas/area_abyss/configs/abyss.loc:148-506, scripts/abyss_outer.rs2).
 */
final class RunecraftData {

	private RunecraftData() {
	}

	// ------------------------------------------------------------------ the rifts

	/**
	 * The rift locs, pack/loc.pack:7130-7142 (abyss_exit_to_fire .. abyss_exit_to_blood). In the
	 * order the pack numbers them, which is not RuneLite's alphabetical one; {@link #RIFT_SWITCH}
	 * maps each to its setting.
	 */
	static final int[] RIFT_ID = {
		7129, 7130, 7131, 7132, 7133, 7134, 7135, 7136, 7137, 7138, 7139, 7140, 7141
	};

	/** Each rift's rune, its cache name= without " rift" (area_abyss/configs/abyss.loc:2-136). */
	static final String[] RIFT_RUNE = {
		"Fire", "Earth", "Body", "Cosmic", "Nature", "Chaos", "Law", "Death", "Water", "Soul", "Air",
		"Mind", "Blood"
	};

	/**
	 * RuneLite's thirteen rift settings, in RunecraftConfig's order (showAir .. showWater), and the
	 * place in that list each rift above has.
	 */
	static final String[] SWITCH_KEYS = {
		"showAir", "showBlood", "showBody", "showChaos", "showCosmic", "showDeath", "showEarth",
		"showFire", "showLaw", "showMind", "showNature", "showSoul", "showWater"
	};

	static final int[] RIFT_SWITCH = {
		7, // fire
		6, // earth
		2, // body
		4, // cosmic
		10, // nature
		3, // chaos
		8, // law
		5, // death
		12, // water
		11, // soul
		0, // air
		9, // mind
		1, // blood
	};

	/** Where a rift is in the table, or -1 for a loc that is not one. */
	static int rift(int locId) {
		for (int i = 0; i < RIFT_ID.length; i++) {
			if (RIFT_ID[i] == locId) {
				return i;
			}
		}
		return -1;
	}

	// ------------------------------------------------------------------ the outer ring

	/** rcu_outer_multi1 .. rcu_outer_multi12, pack/loc.pack:7143-7154. */
	static final int[] OBSTACLE_ID = {
		7142, 7143, 7144, 7145, 7146, 7147, 7148, 7149, 7150, 7151, 7152, 7153
	};

	/**
	 * The forms of those multilocs that can be clicked through, and the op each offers
	 * (abyss.loc). The others - the blockage, the broken rock, the chopped tendrils, a burnt or
	 * distracted barrier - have no op, and a mark on one would point at a way that is shut.
	 */
	static final int[] PASSABLE_ID = {
		7158, // rcu_abyssal_barrier_teeth1, loc.pack:7159, op1=Mine (abyss.loc:543)
		7161, // rcu_abyssal_barrier_tendrils1, loc.pack:7162, op1=Chop (abyss.loc:577)
		7164, // rcu_abyssal_barrier_agility, loc.pack:7165, op1=Squeeze-through (abyss.loc:609)
		7165, // rcu_abyssal_barrier_boil1, loc.pack:7166, op1=Burn-down (abyss.loc:618)
		7168, // rcu_abyssal_barrier_eyes1, loc.pack:7169, op1=Distract (abyss.loc:643)
		7154, // rcu_blankmodel "Passage", loc.pack:7155, op1=Go-through (abyss.loc:514)
	};

	static final String[] PASSABLE_OP = {
		"Mine", "Chop", "Squeeze-through", "Burn-down", "Distract", "Go-through"
	};

	/** Where a resolved form is in PASSABLE_ID, or -1 for one that cannot be clicked through. */
	static int passable(int childId) {
		for (int i = 0; i < PASSABLE_ID.length; i++) {
			if (PASSABLE_ID[i] == childId) {
				return i;
			}
		}
		return -1;
	}

	// ------------------------------------------------------------------ the dark mage

	/**
	 * rcu_zammy_mage2, "Dark mage" (pack/npc.pack:2263, area_abyss/configs/abyss.npc:72), who
	 * repairs pouches (area_abyss/scripts/rcu_zammy_mage2.rs2:54-67). RuneLite's NpcID.RCU_ZAMMY_MAGE2.
	 */
	static final int DARK_MAGE = 2262;

	// ------------------------------------------------------------------ the pouches

	static final int SMALL = 0;
	static final int MEDIUM = 1;
	static final int LARGE = 2;
	static final int GIANT = 3;

	/** rcu_pouch_small, _medium, _large, _giant (pack/obj.pack:5510, 5511, 5513, 5515). */
	static final int[] POUCH = { 5509, 5510, 5512, 5514 };

	/** Their worn-out forms (obj.pack:5512, 5514, 5516); the small pouch has none. */
	static final int[] POUCH_DEGRADED = { -1, 5511, 5513, 5515 };

	/** ^rcu_pouch_max_capacity_* (skill_runecraft/configs/rcu_essence_pouches.constant:16-19). */
	static final int[] MAX_FILL = { 3, 6, 9, 12 };

	/**
	 * The degradation at which a pouch holds less, and what it holds from there
	 * (skill_runecraft/scripts/rcu_essence_pouches.rs2:95-117, ~rcu_pouch_capacity_*). Highest
	 * first, as the procs test them. A capacity of 0 is the pouch falling apart.
	 */
	static final int[][] DEGRADE_AT = {
		{},
		{ 800, 400 },
		{ 1000, 800, 600, 400 },
		{ 1200, 1000, 800, 600, 400, 300, 200 },
	};

	static final int[][] DEGRADE_TO = {
		{},
		{ 0, 3 },
		{ 0, 3, 5, 7 },
		{ 0, 3, 5, 6, 7, 8, 9 },
	};

	/**
	 * What one essence put in a pouch adds to its degradation: randominc(3), so 0 to 3 and 1.5 on
	 * average (rcu_essence_pouches.rs2:265, 359, 453). In tenths, to keep the arithmetic whole.
	 */
	static final int WEAR_PER_ESSENCE_TENTHS = 15;

	/**
	 * The essence counts: small/medium/large/giant_essence_pouch (pack/varbit.pack:604-607), bits
	 * of abyssal_pouches1 (_unpack/377/all.varbit:2931-2949).
	 */
	static final int[] COUNT_VARBIT = { 603, 604, 605, 606 };

	/** abyssal_pouches1 (pack/varp.pack:487), the varp those bits are in. */
	static final int VARP_POUCHES = 486;

	/** rcu_pouch_degradation_med, _large, _giant (pack/varp.pack:489-491); the small pouch has none. */
	static final int[] DEGRADE_VARP = { -1, 488, 489, 490 };

	// The colossal pouch: what is in it and how worn it is are in one varp of its own that is always
	// sent, so nothing about it is counted here (skill_runecraft/scripts/colossal_pouch.rs2).

	/** rcu_pouch_colossal and its worn form (pack/obj.pack). */
	static final int COLOSSAL = 15032;
	static final int COLOSSAL_DEGRADED = 15033;

	/** rcu_colossal_pouch (pack/varp.pack), and its colossal_essence_pouch and rcu_pouch_degradation_colossal bits. */
	static final int COLOSSAL_VARP = 3701;
	static final int COLOSSAL_COUNT_VARBIT = 3950;
	static final int COLOSSAL_WEAR_VARBIT = 3952;

	/** Runecraft in the client's list of skills (Stats). */
	static final int SKILL = 20;

	/** The Runecraft level for each size, highest first, and the size (~rcu_pouch_max_colossal). */
	static final int[] COLOSSAL_LEVEL = { 85, 75, 50, 0 };
	static final int[] COLOSSAL_SIZE = { 40, 27, 16, 8 };

	/** The wear it holds less from, highest first, and what the 40 comes down to (~rcu_pouch_capacity_colossal). */
	static final int[] COLOSSAL_AT = { 1020, 1015, 995, 950, 870, 745, 565, 320 };
	static final int[] COLOSSAL_TO = { 0, 5, 10, 15, 20, 25, 30, 35 };

	static boolean colossal(int objId) {
		return objId == COLOSSAL || objId == COLOSSAL_DEGRADED;
	}

	/** pure (blankrune_high, obj.pack:7932) and normal (blankrune, obj.pack:1437) essence. */
	static final int PURE_ESSENCE = 7936;
	static final int RUNE_ESSENCE = 1436;

	/** Which pouch an obj is, or -1. */
	static int pouch(int objId) {
		for (int i = 0; i < POUCH.length; i++) {
			if (POUCH[i] == objId || (POUCH_DEGRADED[i] >= 0 && POUCH_DEGRADED[i] == objId)) {
				return i;
			}
		}
		return -1;
	}

	static boolean degraded(int objId) {
		for (int i = 0; i < POUCH_DEGRADED.length; i++) {
			if (POUCH_DEGRADED[i] >= 0 && POUCH_DEGRADED[i] == objId) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ the menu rows

	/**
	 * The client's actions for a bag item's first three ops (Client.useMenuOption: 961 sends
	 * OPHELD1, 399 OPHELD2, 324 OPHELD3), which on a pouch are Fill, Empty and Check
	 * (_unpack/377/all.obj [rcu_pouch_small] iop1-3). paramA is the obj.
	 */
	static final int ACTION_FILL = 961;
	static final int ACTION_EMPTY = 399;
	static final int ACTION_CHECK = 324;

	// ------------------------------------------------------------------ the lines

	// skill_runecraft/configs/rcu_essence_pouches.constant:1-8, as mes() says them.
	static final String NO_ESSENCE = "You do not have any essence to fill your pouch with.";
	static final String ALREADY_FULL = "You cannot add any more essence to the pouch.";
	static final String NOW_FULL = "Your pouch is full.";
	static final String EMPTY_ALREADY = "There is no essence in this pouch.";
	static final String EMPTIED = "Your pouch has no essence left in it.";
	static final String NO_ROOM = "You do not have any free space in your inventory.";
	static final String DECAYED = "Your pouch has decayed through use.";
	static final String DESTROYED = "Your pouch has decayed beyond any further use.";

	/** The two lines that mean the wrong kind of essence (rcu_essence_pouches.constant:10-11). */
	static final String WRONG_NORMAL = "The pouch contains normal essence, so you can fill it only with more normal essence.";
	static final String WRONG_PURE = "The pouch contains pure essence, so you can fill it only with more pure essence.";

	/** "You need level 25 Runecraft to fill a medium pouch." (rcu_essence_pouches.rs2:241, 335, 429). */
	static final String LEVEL_PREFIX = "You need level ";

	/**
	 * Check's words for a count (rcu_essence_pouches.rs2:119-152): "two" to "twelve", and "many"
	 * for anything else - which in this content is a count of ONE, because the switch has no case 1
	 * ("There is many pure essence in this pouch."). Index is the count.
	 */
	static final String[] COUNT_WORDS = {
		"", "", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven",
		"twelve"
	};

	/** RuneLite's notification when a pouch degrades (RunecraftPlugin.onChatMessage). */
	static final String DEGRADE_NOTICE = "Your rune pouch has decayed.";
}
