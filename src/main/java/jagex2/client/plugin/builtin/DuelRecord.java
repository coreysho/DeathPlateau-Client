package jagex2.client.plugin.builtin;

/**
 * Duels won and lost, from what the game says when one ends.
 *
 * WHAT THE CONTENT SAYS, AND WHEN (game_duelarena/scripts):
 *   a win    "Well done! You have defeated <name>!"   duel_arena_finish.rs2 [queue,duel_finish]
 *   a forfeit by them   "Well done! <name> resigned!"  duel_arena_finish.rs2 [queue,duel_finish]
 *   a loss   "Oh dear you are dead!"                   death.rs2 [queue,player_death_default], said
 *            once, before an arena death goes on to @player_death_duel
 *   no result "Your opponent timed out, there was no winner!"  duel_arena.rs2:277
 * and nothing at all when YOU forfeit (duel_forfeit.rs2:7-16) or when the hour runs out and it is
 * a draw (a mesbox, duel_arena_start.rs2:253). So a forfeit is read the only way it can be: the
 * trapdoor's "Do you wish to forfeit?" was on screen, and then you were out of the arena with no
 * other result. A draw asks no question, so it counts as nothing.
 *
 * ONLY IN A FIGHT. "Oh dear you are dead!" is every death in the game and "Well done! You have
 * defeated" is also the Black Knight Titan's (quest_grail/scripts/black_knight_titan.rs2:39), so a
 * line counts only while you stand in one of the arenas, or in the few ticks after the game moves
 * you out, and only once a duel.
 */
final class DuelRecord {

	static final String WON_PREFIX = "Well done! You have defeated ";
	static final String RESIGNED_SUFFIX = " resigned!";
	static final String WELL_DONE = "Well done! ";
	static final String DIED = "Oh dear you are dead!";
	static final String TIMED_OUT = "Your opponent timed out, there was no winner!";

	/** Ticks after leaving the arena that a result line still belongs to the duel just fought. */
	static final int GRACE = 3;
	/** How recently the forfeit question must have been seen, in ticks, for a silent exit to be one. */
	static final int FORFEIT_WINDOW = 10;

	int wins;
	int losses;
	/** "Won against Bob", "Lost to Bob" - the last result, or "" for none yet. */
	String last = "";

	/** The opponent's name as the first screen gave it, for a loss, which names nobody. */
	String opponent = "";

	private boolean fighting;
	private boolean settled;
	private int sinceLeft = -1;
	private int sinceForfeitAsked = -1;

	/**
	 * One tick. Answers true when the record changed.
	 *
	 * @param inFight standing in one of the six arenas
	 * @param forfeitAsked the trapdoor's question is on screen
	 */
	boolean tick(boolean inFight, boolean forfeitAsked) {
		boolean changed = false;
		if (inFight) {
			if (!this.fighting) {
				this.fighting = true;
				this.settled = false;
				this.sinceForfeitAsked = -1;
			}
			this.sinceLeft = -1;
			if (forfeitAsked) {
				this.sinceForfeitAsked = 0;
			} else if (this.sinceForfeitAsked >= 0) {
				this.sinceForfeitAsked++;
			}
			return false;
		}
		if (this.fighting) {
			this.fighting = false;
			this.sinceLeft = 0;
		} else if (this.sinceLeft >= 0) {
			this.sinceLeft++;
		}
		if (this.sinceLeft == GRACE) {
			if (!this.settled && this.sinceForfeitAsked >= 0 && this.sinceForfeitAsked <= FORFEIT_WINDOW) {
				this.lose();
				changed = true;
			}
			this.settled = true;
			this.sinceLeft = -1;
		}
		return changed;
	}

	/** Whether a result line now would belong to a duel. */
	private boolean open() {
		return !this.settled && (this.fighting || this.sinceLeft >= 0);
	}

	/** One game message, colour tags off. Answers true when the record changed. */
	boolean chat(String plain) {
		if (!this.open()) {
			return false;
		}
		if (plain.startsWith(WON_PREFIX) && plain.endsWith("!") && plain.length() > WON_PREFIX.length() + 1) {
			this.win(plain.substring(WON_PREFIX.length(), plain.length() - 1));
			return true;
		}
		if (plain.startsWith(WELL_DONE) && plain.endsWith(RESIGNED_SUFFIX)
				&& plain.length() > WELL_DONE.length() + RESIGNED_SUFFIX.length()) {
			this.win(plain.substring(WELL_DONE.length(), plain.length() - RESIGNED_SUFFIX.length()));
			return true;
		}
		if (plain.equals(DIED)) {
			this.lose();
			return true;
		}
		if (plain.equals(TIMED_OUT)) {
			this.settled = true;
		}
		return false;
	}

	private void win(String name) {
		this.wins++;
		this.last = "Won against " + name;
		this.settled = true;
	}

	private void lose() {
		this.losses++;
		this.last = this.opponent.length() > 0 ? "Lost to " + this.opponent : "Lost";
		this.settled = true;
	}

	// ---- saving: "wins=3\nlosses=1\nlast=Won against Bob\n"

	String save() {
		return "wins=" + this.wins + "\nlosses=" + this.losses + "\nlast=" + this.last.replace('\n', ' ') + "\n";
	}

	void load(String text) {
		this.wins = 0;
		this.losses = 0;
		this.last = "";
		if (text == null) {
			return;
		}
		for (String line : text.replace("\r", "").split("\n")) {
			int eq = line.indexOf('=');
			if (eq <= 0) {
				continue;
			}
			String key = line.substring(0, eq).trim();
			String value = line.substring(eq + 1);
			try {
				if (key.equals("wins")) {
					this.wins = Math.max(0, Integer.parseInt(value.trim()));
				} else if (key.equals("losses")) {
					this.losses = Math.max(0, Integer.parseInt(value.trim()));
				} else if (key.equals("last")) {
					this.last = value.trim();
				}
			} catch (NumberFormatException garbled) {
				// a hand-edited line counts as nothing
			}
		}
	}

	void reset() {
		this.wins = 0;
		this.losses = 0;
		this.last = "";
	}
}
