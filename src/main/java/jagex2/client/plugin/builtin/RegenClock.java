package jagex2.client.plugin.builtin;

/**
 * One of the server's regeneration timers, as far as the client can know it: how often it fires,
 * and on which tick it last did.
 *
 * WHY IT HAS TO BE LEARNED. The timers are the server's (content: [timer,health_regen] in
 * player/scripts/stat.rs2, [timer,sa_regen] in skill_combat's specwep.rs2), started at login and
 * restarted whenever Rapid Heal or Rapid Restore is pressed. Nothing on the wire says when one
 * fires; the client only sees what it did - a stat going up by one, the special attack bar going
 * up by a tenth. The login tick is the server's and not the client's, and a prayer's restart
 * happens when the server gets round to the press, which can be ticks after the varp the client
 * flipped. So the phase is not something to compute. It is something to watch for.
 *
 * WHAT COUNTS AS SEEING IT. The caller says which ticks looked like the timer firing (see
 * observe()); this decides when that is enough to believe. A single change can be something else
 * - a cabbage heals one, a hit of one is a drain of one - so by default it takes TWO changes a
 * whole number of periods apart, which a coincidence almost never is. Until then progress() is -1
 * and the meter draws nothing: a guess drawn as a meter would be a lie told precisely.
 *
 * THE PERIOD IS LEARNED TOO, within the two the content uses. Rapid Heal halves health_regen to
 * 50 ticks, but only when its button is pressed: a prayer turned off by running out of points
 * (prayer_deactivate_all) clears the varp and leaves the timer at 50. So the caller says which
 * period it expects, two changes that agree with it are enough, and the other period needs three
 * in a row - more proof for the answer the varps did not predict.
 *
 * ONCE KNOWN, IT IS NOT MOVED BY EVIDENCE, ONLY TAKEN AWAY BY IT. The content restarts these
 * timers at login and at a Rapid Heal or Rapid Restore press and nowhere else, and the caller
 * resets on all of those - so a change off the beat is never the timer moving, it is something
 * else (Lunar Dream heals one every 50 ticks of its own). What CAN be wrong is the first lock, and
 * a timer that fires always does something while the stat is off its base: health_regen heals
 * whenever hitpoints are below it. So a beat that passes with the stat off base and nothing at
 * all happening to it (check()) means the lock was wrong, and it is dropped to be learned again.
 *
 * Pure arithmetic over tick numbers, no client, so RegenMeterTest drives it directly.
 */
final class RegenClock {

	/** How far off a whole number of periods a change may land and still count: packets arrive in batches. */
	static final int SLACK = 1;

	/** The changes remembered while learning. Enough for three in a row and some noise between. */
	private static final int HISTORY = 8;

	/** The longest gap two changes may have and still be read as the same timer: six minutes. */
	static final int REACH = 600;

	/** The periods this timer can have, the expected one first; see the class comment. */
	private final int[] periods;

	/** Whether one change is proof enough - the special attack bar, where nothing else adds 100. */
	private final boolean single;

	private final int[] seen = new int[HISTORY];
	private int seenCount;

	private int period;
	private int anchor;

	/** Changes seen on the half beat since the lock - see halfBeat(). */
	private int halfBeats;
	private int shorter;

	/** The last tick anything at all happened to the stat - the timer or anything else. */
	private int touched = Integer.MIN_VALUE / 2;

	RegenClock(boolean single, int... periods) {
		this.single = single;
		this.periods = periods.clone();
	}

	/** Back to knowing nothing: logged in, or a prayer that restarts the timer was toggled. */
	void reset() {
		this.period = 0;
		this.seenCount = 0;
		this.halfBeats = 0;
	}

	/**
	 * Whether an off-beat change is the second to land on a shorter period this timer can have,
	 * which it then has. Only a period that divides the known one counts - 50 inside 100 - since
	 * then every beat already seen is also a beat of the shorter one.
	 */
	private boolean halfBeat(int tick) {
		for (int i = 0; i < this.periods.length; i++) {
			int p = this.periods[i];
			if (p < this.period && this.period % p == 0 && whole(tick - this.anchor, p)) {
				this.shorter = p;
				return ++this.halfBeats >= 2;
			}
		}
		return false;
	}

	/** Whether the phase is known. */
	boolean known() {
		return this.period > 0;
	}

	/** The period, in ticks, or 0 while it is not known. */
	int period() {
		return this.period;
	}

	/** The tick the timer was last seen to fire, when known(). */
	int anchor() {
		return this.anchor;
	}

	/**
	 * Takes a tick as the timer firing, without needing proof - for the one case the content makes
	 * certain: the special attack bar dropping from full is the tick specwep.rs2 calls settimer.
	 */
	void start(int tick, int period) {
		this.period = period;
		this.anchor = tick;
		this.touched = tick;
		this.seenCount = 0;
		this.halfBeats = 0;
	}

	/**
	 * A tick on which the stat changed the way this timer changes it.
	 *
	 * @param expected the period the caller believes in now (e.g. 50 with Rapid Heal on).
	 */
	void observe(int tick, int expected) {
		this.touched = tick;
		if (this.known()) {
			// On the beat, it is the timer, and the beat is taken from it so batching cannot let it
			// drift. Off the beat it is something else; see the class comment.
			if (this.onPhase(tick)) {
				this.anchor = tick;
			} else if (this.halfBeat(tick)) {
				// Twice on the half beat: the timer is firing at the shorter period (a Rapid
				// Heal that ran out of prayer leaves health_regen at 50 with the varp off).
				// Its beats are a subset of the ones already known, so the phase still holds.
				this.period = this.shorter;
				this.anchor = tick;
				this.halfBeats = 0;
			}
			return;
		}
		this.remember(tick);
		if (this.single) {
			this.start(tick, expected);
			return;
		}
		// The expected period on two changes, then any other on three.
		if (this.agrees(tick, expected, 2)) {
			this.start(tick, expected);
			return;
		}
		for (int i = 0; i < this.periods.length; i++) {
			if (this.periods[i] != expected && this.agrees(tick, this.periods[i], 3)) {
				this.start(tick, this.periods[i]);
				return;
			}
		}
	}

	/** Something happened to the stat that was not the timer - a hit, a meal, a potion, a level. */
	void noise(int tick) {
		this.touched = tick;
	}

	/**
	 * Once a tick, after observe() and noise(): drops a lock the stat has just contradicted.
	 *
	 * @param mustMove whether the timer, had it fired, could not have left the stat alone - for
	 *        hitpoints, whether they are off their base.
	 * @return true when the lock was dropped.
	 */
	boolean check(int tick, boolean mustMove) {
		if (!this.known() || !mustMove || this.since(tick) != SLACK) {
			return false;
		}
		// The beat was SLACK ticks ago; the window round it is quiet if nothing touched the stat
		// in it. A hit in the same tick as a heal hides the heal, so a touched window says nothing.
		if (this.touched >= tick - 2 * SLACK) {
			return false;
		}
		this.reset();
		return true;
	}

	/** Whether `tick` and the changes before it make `count` in a row `period` apart (in whole periods). */
	private boolean agrees(int tick, int period, int count) {
		int have = 1;
		int last = tick;
		for (int i = this.seenCount - 2; i >= 0 && have < count; i--) {
			int gap = last - this.seen[i];
			if (gap > REACH) {
				break;
			}
			if (gap > SLACK && whole(gap, period)) {
				have++;
				last = this.seen[i];
			}
		}
		return have >= count;
	}

	/** Whether a gap is a whole number of periods, give or take SLACK. */
	static boolean whole(int gap, int period) {
		int off = gap % period;
		return off <= SLACK || off >= period - SLACK;
	}

	private boolean onPhase(int tick) {
		return tick >= this.anchor && whole(tick - this.anchor, this.period);
	}

	private void remember(int tick) {
		if (this.seenCount == HISTORY) {
			System.arraycopy(this.seen, 1, this.seen, 0, HISTORY - 1);
			this.seenCount--;
		}
		this.seen[this.seenCount++] = tick;
	}

	/** Ticks since the timer last fired, 0 to period - 1, or -1 while not known. */
	int since(int tick) {
		if (!this.known() || tick < this.anchor) {
			return -1;
		}
		return (tick - this.anchor) % this.period;
	}

	/** Ticks until it next fires, 1 to period, or -1 while not known. */
	int until(int tick) {
		int since = this.since(tick);
		return since < 0 ? -1 : this.period - since;
	}
}
