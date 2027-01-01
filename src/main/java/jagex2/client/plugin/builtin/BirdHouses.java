package jagex2.client.plugin.builtin;

/**
 * Fossil Island's four bird house spaces: what is on each, and when it will be full.
 *
 * AFTER the bird house half of RuneLite's timetracking plugin, Copyright (c) 2018, Daniel Teo; BSD
 * 2-Clause, see resources/deathplateau/plugins/NOTICE.txt. Its names for the spaces, its words and its
 * fifty minutes, which are this game's too (^birdhouse_minutes).
 *
 * A space is one varbit (birdhouse_meadow_north to birdhouse_valley_south): 0 is the bare stones, and
 * then three states a wood - built, seeded, full. So DONE IS THE SERVER'S WORD, looked at once a
 * minute and at login, and never this clock's. What the server does not send is when the seed went
 * in, so the minutes left are counted from seeing it happen; a house that was already seeded when the
 * client first saw it is counted from then, which is the longest it can be.
 *
 * NO CLIENT IN HERE, as in FarmPatches, so the sums can be tested.
 */
final class BirdHouses {

	static final int SPACES = 4;

	/** pack/varbit.pack: birdhouse_meadow_north, _meadow_south, _valley_north, _valley_south. */
	static final int[] VARBIT = { 3509, 3510, 3511, 3512 };

	/** pack/varp.pack: birdhouse_state, which all four are part of. */
	static final int VARP = 3360;

	static final String[] SPACE_NAME = {
		"Mushroom Meadow (North)", "Mushroom Meadow (South)", "Verdant Valley (Northeast)", "Verdant Valley (Southwest)"
	};

	/** The woods in the order the varbit counts them, and pack/obj.pack's bird_house to magic_bird_house. */
	static final String[] HOUSE_NAME = {
		"Bird House", "Oak Bird House", "Willow Bird House", "Teak Bird House", "Maple Bird House",
		"Mahogany Bird House", "Yew Bird House", "Magic Bird House"
	};
	static final int[] HOUSE_OBJ = { 14362, 14363, 14364, 14365, 14366, 14367, 14368, 14369 };

	/** ^birdhouse_minutes. */
	static final int MINUTES = 50;

	static final String READY = "Your bird houses are ready to be dismantled.";

	private static final int STATES = 3;
	private static final int SEEDED = 1;
	private static final int FULL = 2;

	private final int[] value = new int[SPACES];

	/** The world clock's minute each house was seen to be seeded, 0 for not. */
	private final long[] seededAt = new long[SPACES];

	/** What a space's varbit is now. True when there is something new to save. */
	boolean observe(int space, int value, long minute) {
		if (this.value[space] == value) {
			return false;
		}
		this.value[space] = value;
		this.seededAt[space] = stateOf(value) == SEEDED ? minute : 0;
		return true;
	}

	int valueOf(int space) {
		return this.value[space];
	}

	/** 0 built, 1 seeded, 2 full; -1 for a space with nothing on it. */
	static int stateOf(int value) {
		return value <= 0 || (value - 1) / STATES >= HOUSE_OBJ.length ? -1 : (value - 1) % STATES;
	}

	boolean isSeeded(int space) {
		return stateOf(this.value[space]) >= SEEDED;
	}

	boolean isDone(int space) {
		return stateOf(this.value[space]) == FULL;
	}

	/** Minutes until a seeded house is full, one at the least; 0 for anything that is not filling. */
	long minutesLeft(int space, long minute) {
		if (stateOf(this.value[space]) != SEEDED) {
			return 0;
		}
		long left = this.seededAt[space] + MINUTES - minute;
		// A clock put back must not make a fifty minute wait longer than fifty minutes.
		return left < 1 ? 1 : left > MINUTES ? MINUTES : left;
	}

	/** Whether any house is still filling. */
	boolean isWaiting() {
		for (int i = 0; i < SPACES; i++) {
			if (this.isSeeded(i) && !this.isDone(i)) {
				return true;
			}
		}
		return false;
	}

	/** The moment to say so: they were filling, and now every seeded one is done and one is seeded. */
	boolean becameReady(boolean wasWaiting) {
		if (!wasWaiting || this.isWaiting()) {
			return false;
		}
		for (int i = 0; i < SPACES; i++) {
			if (this.isSeeded(i)) {
				return true;
			}
		}
		return false;
	}

	/** RuneLite's words for a space. */
	String status(int space, long minute) {
		int state = stateOf(this.value[space]);
		if (state < 0) {
			return "Empty";
		}
		if (state < SEEDED) {
			return "Built";
		}
		return this.isDone(space) ? "Done" : "Done in " + FarmPatches.span(this.minutesLeft(space, minute));
	}

	String houseName(int space) {
		return stateOf(this.value[space]) < 0 ? "No bird house" : HOUSE_NAME[(this.value[space] - 1) / STATES];
	}

	/** The item that pictures what is on a space, or -1. */
	int houseObj(int space) {
		return stateOf(this.value[space]) < 0 ? -1 : HOUSE_OBJ[(this.value[space] - 1) / STATES];
	}

	/** How far a house has filled, 0 to 100, or -1 with no seed in it. */
	int progress(int space, long minute) {
		if (!this.isSeeded(space)) {
			return -1;
		}
		return this.isDone(space) ? 100 : (int) ((MINUTES - this.minutesLeft(space, minute)) * 100 / MINUTES);
	}

	/** "value:minute" a line, in the spaces' order. */
	String save() {
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < SPACES; i++) {
			out.append(this.value[i]).append(':').append(this.seededAt[i]).append('\n');
		}
		return out.toString();
	}

	/** What save() wrote; anything else is four empty spaces. */
	void load(String text) {
		for (int i = 0; i < SPACES; i++) {
			this.value[i] = 0;
			this.seededAt[i] = 0;
		}
		String[] lines = text == null ? new String[0] : text.replace("\r", "").split("\n");
		for (int i = 0; i < SPACES && i < lines.length; i++) {
			int colon = lines[i].indexOf(':');
			try {
				if (colon > 0) {
					int value = Integer.parseInt(lines[i].substring(0, colon));
					this.seededAt[i] = Long.parseLong(lines[i].substring(colon + 1));
					this.value[i] = value;
				}
			} catch (NumberFormatException damaged) {
				this.seededAt[i] = 0;
			}
		}
	}
}
