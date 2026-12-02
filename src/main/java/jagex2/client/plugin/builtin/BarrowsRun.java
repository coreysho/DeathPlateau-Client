package jagex2.client.plugin.builtin;

/**
 * One Barrows run as the two varps the server sends describe it: who is dead, how much reward
 * potential the tunnels have paid, which brother is waiting in the tunnel, and whether the chest
 * has paid. No client under it - the plugin hands it the two numbers, BarrowsTest does the same.
 *
 * EVERY RULE HERE IS THE CONTENT'S, read out of barrows_tunnels.rs2 and barrows_chest.rs2, and
 * this server's rules are not quite Old School's:
 *
 *   - THE POTENTIAL is the monster pool (every tunnel monster's combat level, capped at
 *     ^barrows_potential_cap) plus ^barrows_potential_brother for each dead brother, capped again
 *     at ^barrows_potential_max - exactly the expression [proc,barrows_chest_search] rolls against.
 *     The brothers do not pay their combat level into the pool; the chest adds their two each.
 *   - THE PERCENTAGE is that over the maximum, which is what RuneLite shows.
 *   - THE TUNNEL BROTHER is %barrows_entry_crypt: his bit plus one, so 0 means no run is on. In
 *     Old School nothing on the wire says who he is. Here the content keeps him in a transmitted
 *     varp, so the client has always been told - this only says it in words.
 *
 * Both varps are transmit=yes in the content (scripts/_unpack/377/all.varp), but a plugin says
 * "not known" rather than reading a 0 it was never sent: see {@link #known}.
 */
final class BarrowsRun {

	/** %barrows and %barrows_kills as they stood when this was taken. */
	final int run;
	final int kills;

	/** Whether the server has sent both varps since login; a run that is not known draws nothing. */
	final boolean known;

	BarrowsRun(int run, int kills, boolean known) {
		this.run = run;
		this.kills = kills;
		this.known = known;
	}

	/** Bits low..high of a value, inclusive, shifted down - unsigned, because bit 31 is a count's. */
	static int bits(int value, int low, int high) {
		int width = high - low + 1;
		return width >= 32 ? value >>> low : (value >>> low) & ((1 << width) - 1);
	}

	/** Whether brother i (BarrowsData order) is dead this run. */
	boolean slain(int brother) {
		return bits(this.kills, BarrowsData.BIT[brother], BarrowsData.BIT[brother]) == 1;
	}

	int brothersSlain() {
		int n = 0;
		for (int i = 0; i < BarrowsData.NAME.length; i++) {
			if (this.slain(i)) {
				n++;
			}
		}
		return n;
	}

	/** The tunnel monsters' combat levels, as paid into the pool. */
	int monsterPool() {
		return bits(this.kills, BarrowsData.MONSTER_LOW, BarrowsData.MONSTER_HIGH);
	}

	/** How many tunnel monsters have died this run. */
	int monstersKilled() {
		return bits(this.kills, BarrowsData.COUNT_LOW, BarrowsData.COUNT_HIGH);
	}

	/** Whether a run is on at all: %barrows_entry_crypt is 0 between runs. */
	boolean inProgress() {
		return bits(this.run, BarrowsData.ENTRY_LOW, BarrowsData.ENTRY_HIGH) != 0;
	}

	/** Whether this run's chest has paid, which ends it: the next dig starts a new one. */
	boolean chestPaid() {
		return bits(this.run, BarrowsData.PAID_LOW, BarrowsData.PAID_HIGH) == 1;
	}

	/**
	 * Which pick on the door puzzle is right (0 to 2, left to right), or -1 when no run is on.
	 * %barrows_puzzle names the puzzle and barrows_puzzle_answer its right pick - the one table
	 * [proc,barrows_puzzle_right] checks an answer against, so this cannot disagree with the door.
	 */
	int puzzleAnswer() {
		int puzzle = bits(this.run, BarrowsData.PUZZLE_LOW, BarrowsData.PUZZLE_HIGH);
		return this.inProgress() && puzzle < BarrowsData.PUZZLE_ANSWER.length ? BarrowsData.PUZZLE_ANSWER[puzzle] : -1;
	}

	/** The brother whose crypt hides the passage this run (BarrowsData order), or -1 for none. */
	int tunnelBrother() {
		int entry = bits(this.run, BarrowsData.ENTRY_LOW, BarrowsData.ENTRY_HIGH);
		for (int i = 0; i < BarrowsData.BIT.length; i++) {
			if (BarrowsData.BIT[i] == entry - 1) {
				return i;
			}
		}
		return -1;
	}

	/** [proc,barrows_chest_search]'s $potential: the pool plus two a brother, to the maximum. */
	int potential() {
		int pool = Math.min(this.monsterPool(), BarrowsData.POTENTIAL_CAP);
		return Math.min(pool + this.brothersSlain() * BarrowsData.POTENTIAL_BROTHER, BarrowsData.POTENTIAL_MAX);
	}

	/** RuneLite's "Potential", one decimal place: 47.3%. */
	String percentText() {
		int tenths = (int) Math.round(this.potential() * 1000.0 / BarrowsData.POTENTIAL_MAX);
		return tenths / 10 + "." + tenths % 10 + "%";
	}

	/**
	 * The best band a roll can reach at this potential (BarrowsData order), or -1 below the first.
	 * A roll is 1..potential and pays the last band it reached, so this is the top of what is on
	 * offer - and every band under it is still possible.
	 */
	int bestBand() {
		int potential = this.potential();
		int best = -1;
		for (int i = 0; i < BarrowsData.BAND_START.length; i++) {
			if (potential >= BarrowsData.BAND_START[i]) {
				best = i;
			}
		}
		return best;
	}

	/**
	 * RuneLite's colour for the potential, on this content's bands: green across the blood rune
	 * band, which is the one RuneLite marks, white below the death rune band, yellow everywhere
	 * else. RuneLite's own numbers are those same bands' edges in Old School.
	 */
	int potentialColour() {
		int potential = this.potential();
		int blood = band("Blood runes");
		int death = band("Death runes");
		if (blood >= 0 && potential >= BarrowsData.BAND_START[blood]
			&& (blood + 1 >= BarrowsData.BAND_START.length || potential < BarrowsData.BAND_START[blood + 1])) {
			return 0x00FF00;
		}
		if (death >= 0 && potential < BarrowsData.BAND_START[death]) {
			return 0xFFFFFF;
		}
		return 0xFFFF00;
	}

	private static int band(String name) {
		for (int i = 0; i < BarrowsData.BAND_NAME.length; i++) {
			if (BarrowsData.BAND_NAME[i].equals(name)) {
				return i;
			}
		}
		return -1;
	}

	/** How much the next drain will take: the base plus one for every brother already dead. */
	int drainAmount() {
		return BarrowsData.DRAIN_BASE + this.brothersSlain();
	}

	/** "Ahrim the Blighted" as "Ahrim", for a label. */
	static String shortName(int brother) {
		String name = BarrowsData.NAME[brother];
		int space = name.indexOf(' ');
		return space < 0 ? name : name.substring(0, space);
	}

	// ------------------------------------------------------------------ where the player is

	/** The surface: the six mounds' map square, plane 0. */
	static boolean onSurface(int worldX, int worldZ, int plane) {
		return plane == 0 && worldX >> 6 == BarrowsData.SURFACE_SQUARE_X && worldZ >> 6 == BarrowsData.SURFACE_SQUARE_Z;
	}

	/** In a crypt: the under square, on the crypts' level. */
	static boolean inCrypt(int worldX, int worldZ, int plane) {
		return plane == BarrowsData.CRYPT_LEVEL && underSquare(worldX, worldZ);
	}

	/** In the tunnels: the same square, on the tunnels' level. */
	static boolean inTunnels(int worldX, int worldZ, int plane) {
		return plane == BarrowsData.TUNNEL_LEVEL && underSquare(worldX, worldZ);
	}

	private static boolean underSquare(int worldX, int worldZ) {
		return worldX >> 6 == BarrowsData.UNDER_SQUARE_X && worldZ >> 6 == BarrowsData.UNDER_SQUARE_Z;
	}
}
