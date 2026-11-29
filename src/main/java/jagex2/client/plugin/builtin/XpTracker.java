package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

/**
 * The arithmetic behind the XP tracker, with no client under it: what has been gained, how fast,
 * how many actions that was and how many are left, and when a skill's clock is stopped.
 *
 * PORTED FROM RUNELITE'S XpStateSingle, XpState and XpPauseState, keeping their sums exactly:
 *
 *   - THE RATE IS OVER THE SKILL'S OWN CLOCK, and that clock only runs while the skill has gained
 *     experience since its last rate reset and is not paused. Under a minute it is treated as a
 *     minute, so the first drop of a session does not read as two billion an hour.
 *   - AN ACTION IS ONE EXPERIENCE CHANGE - one stat packet, so two gains in one tick are one
 *     action, as they are in RuneLite. Actions left are the experience left over the average of
 *     the last ten, rounded up so the final action is counted.
 *   - TIME TO LEVEL is the experience left times the clock, over what the clock has earned.
 *   - A SKILL IS PAUSED for any of three reasons - by hand, by logging out, or by going quiet for
 *     the "Auto pause after" minutes - and ANY gain in it clears all three. That is RuneLite's
 *     rule: a pause stops the clock while you are away, it does not stop the tracker.
 *
 * WHAT IS ADDED. A second clock, the whole session, which runs from the skill's first gain since
 * its last rate reset and does not stop for pauses; "Rate over" picks which one the rates use.
 * And a goal level, which stands in for the experience goal RuneLite reads from the game's own
 * xp-drop settings - this game has no such setting (2006 had no xp drops at all).
 *
 * EVERY TIME IS PASSED IN rather than read from a clock, so the test can feed a session of gains
 * an hour long in a millisecond and know exactly what each rate should say.
 */
final class XpTracker {

	/** Where the plugin gets the time from. The test supplies its own. */
	interface Clock {

		long now();
	}

	static final Clock SYSTEM = new Clock() {

		public long now() {
			return System.currentTimeMillis();
		}
	};

	/**
	 * The most experience a skill can hold, as the client is told it.
	 *
	 * The server keeps experience in tenths and clamps it at 2,000,000,000
	 * (Engine-TS/src/engine/entity/Player.ts:2323), and UPDATE_STAT sends it divided by ten
	 * (Engine-TS/src/network/game/server/codec/UpdateStatEncoder.ts:12) - so 200M here, as in
	 * RuneLite, whose bar reads "200M" once the levels run out.
	 */
	static final int MAX_XP = 200_000_000;

	static final int MAX_REAL_LEVEL = 99;

	/** RuneLite's Experience.MAX_VIRT_LEVEL: past it the next goal is 200M. */
	static final int MAX_VIRTUAL_LEVEL = 126;

	/** How many recent actions the "actions left" average is taken over. RuneLite's figure. */
	static final int HISTORY = 10;

	/** The shortest clock a rate is divided by, in seconds. RuneLite's figure. */
	static final long MIN_SECONDS = 60;

	static final long MINUTE = 60_000L;

	// ------------------------------------------------------------------ settings, set by the plugin

	/** Move a skill to the top when it gains experience; otherwise boxes keep their first order. */
	boolean prioritizeRecent = true;

	/** Rates over the whole session rather than the time the skill's clock has been running. */
	boolean wholeSession;

	/** A level to count towards instead of the next one, or 0 for the next level. */
	int goalLevel;

	/** Minutes without experience before a skill pauses itself, 0 for never. */
	int pauseAfterMinutes;

	/** Minutes without experience before a skill's rates reset themselves, 0 for never. */
	int resetAfterMinutes;

	boolean pauseOnLogout = true;

	/** Stop tracking a skill once it is level 99. */
	boolean hideMaxed;

	/** One skill's session, or the overall one. RuneLite's XpStateSingle and its pause state. */
	static final class State {

		/** Experience when tracking began, or -1 before the skill's experience is known. */
		long startXp = -1;

		/** Gained before the last rate reset, and since it. Their sum is the session's gain. */
		int gainedBefore;
		int gainedSince;

		/** How long the skill's clock has run since the last rate reset, in ms. */
		long activeMs;

		/**
		 * The moment the clock has been counted up to. Moved on by every tick, paused or not, and
		 * to the moment itself when the clock starts again - so a pause is never counted, however
		 * far apart the ticks are.
		 */
		long countedTo;

		/** When the first gain since the last rate reset came, for the whole-session clock. 0 for none. */
		long firstGainAt;

		/** When experience last changed or the rates were last reset - the auto reset's timer. */
		long lastChange;

		int actions;
		int actionsSince;
		final int[] history = new int[HISTORY];
		boolean historyReady;
		int historyAt;

		/** The three reasons to be paused, and the auto pause's timer. */
		boolean pausedByHand;
		boolean pausedByLogout;
		boolean pausedByTimeout;
		long pauseClock;

		/** Folded to its bar on the page. */
		boolean compact;

		long current() {
			return this.startXp + this.gainedBefore + this.gainedSince;
		}

		int gained() {
			return this.gainedBefore + this.gainedSince;
		}

		boolean paused() {
			return this.pausedByHand || this.pausedByLogout || this.pausedByTimeout;
		}

		/** Any gain clears every reason to be paused, as RuneLite's xpChanged does. */
		void unpause(long now) {
			if (this.paused()) {
				this.countedTo = now;
			}
			this.pauseClock = now;
			this.pausedByHand = false;
			this.pausedByLogout = false;
			this.pausedByTimeout = false;
		}

		/** RuneLite's XpStateSingle.update. False when the experience did not move. */
		boolean update(long xp, long now) {
			int actionXp = (int) (xp - this.current());
			if (actionXp == 0) {
				return false;
			}
			if (this.gainedSince <= 0) {
				// The clock starts at this gain, not at whenever it was last ticked.
				this.countedTo = now;
			}
			if (this.historyReady) {
				this.history[this.historyAt] = actionXp;
			} else {
				// The first action fills the whole history, so the average starts as that action
				// rather than as a tenth of it.
				java.util.Arrays.fill(this.history, actionXp);
				this.historyReady = true;
			}
			this.historyAt = (this.historyAt + 1) % HISTORY;
			this.actions++;
			this.actionsSince++;
			this.gainedSince = (int) (xp - (this.startXp + this.gainedBefore));
			this.lastChange = now;
			if (this.firstGainAt == 0L) {
				this.firstGainAt = now;
			}
			return true;
		}

		/** RuneLite's resetPerHour: the rates start again, the session's gain is kept. */
		void resetPerHour(long now) {
			this.actionsSince = 0;
			this.gainedBefore += this.gainedSince;
			this.gainedSince = 0;
			this.lastChange = now;
			this.activeMs = 0L;
			this.firstGainAt = 0L;
		}

		/** The clock the rates are over, in whole seconds, never under a minute. */
		long seconds(boolean wholeSession, long now) {
			long ms = wholeSession ? (this.firstGainAt == 0L ? 0L : now - this.firstGainAt) : this.activeMs;
			return Math.max(MIN_SECONDS, ms / 1000L);
		}
	}

	/** What a box shows, worked out at one moment. RuneLite's XpSnapshotSingle. */
	static final class Snapshot {

		int startLevel;
		int endLevel;
		int startGoalXp;
		int endGoalXp;
		int xpGained;
		int xpLeft;
		int xpPerHour;
		double progress;
		int actions;
		/** Integer.MAX_VALUE before any action is known, which the page shows as N/A. */
		int actionsLeft;
		int actionsPerHour;
		/** -1 when there is no rate to go by, which the page shows as infinity. */
		long secondsLeft;
		boolean paused;
		boolean compact;
	}

	/** levelXp[n] is the experience it takes to BE level n, for 1 to MAX_VIRTUAL_LEVEL. */
	private final int[] levelXp;

	private final State[] skills;

	private State overall = new State();

	/** The skills with a box, top first. */
	private final List<Integer> order = new ArrayList<Integer>();

	private boolean wasLoggedIn;

	XpTracker(int skillCount, int[] levelXp) {
		this.levelXp = levelXp.clone();
		this.skills = new State[skillCount];
		for (int i = 0; i < skillCount; i++) {
			this.skills[i] = new State();
		}
		this.overall.startXp = 0;
	}

	int skillCount() {
		return this.skills.length;
	}

	State state(int skill) {
		return skill >= 0 && skill < this.skills.length ? this.skills[skill] : null;
	}

	State overall() {
		return this.overall;
	}

	// ------------------------------------------------------------------ levels

	/** The level an amount of experience is, continuing to 126 past 99 as RuneLite does. */
	int levelFor(long xp) {
		int level = 1;
		for (int next = 2; next <= MAX_VIRTUAL_LEVEL && next < this.levelXp.length; next++) {
			if (xp < this.levelXp[next]) {
				break;
			}
			level = next;
		}
		return level;
	}

	int xpFor(int level) {
		if (level <= 1) {
			return 0;
		}
		return this.levelXp[Math.min(level, this.levelXp.length - 1)];
	}

	// ------------------------------------------------------------------ experience coming in

	/**
	 * The first time this login that a skill's experience is known: the stat packets the server
	 * sends every skill on login, or what the client already holds when the plugin starts.
	 *
	 * NOT A GAIN. A skill tracked from before keeps its session, and anything it gained while
	 * the tracker was not watching moves its start up rather than counting - RuneLite's "Skill xp
	 * changed when offline". Less than before (a server that reset a stat) starts the skill again.
	 */
	void sync(int skill, int xp) {
		State s = this.state(skill);
		if (s == null) {
			return;
		}
		if (s.startXp < 0L) {
			s.startXp = xp;
			return;
		}
		long current = s.current();
		if (xp > current) {
			s.startXp += xp - current;
		} else if (xp < current) {
			this.restart(skill, xp);
		}
	}

	/**
	 * An experience change in a skill whose experience was already known. True when it was a
	 * gain the page shows.
	 */
	boolean gain(int skill, int xp, long now) {
		State s = this.state(skill);
		if (s == null) {
			return false;
		}
		if (s.startXp < 0L) {
			s.startXp = xp;
			return false;
		}
		long before = s.current();
		if (xp < before) {
			// RuneLite reinitialises a skill whose experience went backwards.
			this.restart(skill, xp);
			return false;
		}
		if (xp == before) {
			return false;
		}
		this.addToOverall((int) (xp - before), now);
		if (this.hideMaxed && this.levelFor(xp) >= MAX_REAL_LEVEL) {
			// "XP tracker will no longer track level 99 skills": the box goes and the skill starts
			// again from here, so it stays gone however much more it gains.
			this.restart(skill, xp);
			return false;
		}
		s.update(xp, now);
		s.unpause(now);
		this.moveToTop(skill);
		return true;
	}

	private void addToOverall(int amount, long now) {
		this.overall.update(this.overall.current() + amount, now);
		this.overall.unpause(now);
	}

	/** RuneLite's updateOrder. */
	private void moveToTop(int skill) {
		Integer key = Integer.valueOf(skill);
		if (this.prioritizeRecent) {
			this.order.remove(key);
			this.order.add(0, key);
		} else if (!this.order.contains(key)) {
			this.order.add(key);
		}
	}

	/** A skill's session thrown away and begun again from this much experience. */
	private void restart(int skill, long xp) {
		State old = this.skills[skill];
		State fresh = new State();
		fresh.startXp = xp;
		// Pauses belong to the skill, not to the session that was thrown away.
		fresh.pausedByHand = old.pausedByHand;
		fresh.pausedByLogout = old.pausedByLogout;
		fresh.pausedByTimeout = old.pausedByTimeout;
		fresh.pauseClock = old.pauseClock;
		this.skills[skill] = fresh;
		this.order.remove(Integer.valueOf(skill));
	}

	// ------------------------------------------------------------------ the clock

	/**
	 * Moves every running clock on to now, and applies the logout pause and the two timers.
	 * RuneLite's tickSkillTimes, which it runs once a second; the plugin runs this every frame,
	 * which is the same sum in smaller steps.
	 */
	void tick(long now, boolean loggedIn) {
		if (loggedIn && !this.wasLoggedIn) {
			this.wasLoggedIn = true;
			for (int i = 0; i <= this.skills.length; i++) {
				State s = this.at(i);
				boolean was = s.paused();
				s.pausedByLogout = false;
				if (was && !s.paused()) {
					// From the login on: the time logged out is not the skill's.
					s.countedTo = now;
				}
			}
		} else if (!loggedIn && this.wasLoggedIn) {
			this.wasLoggedIn = false;
			if (this.pauseOnLogout) {
				for (int i = 0; i <= this.skills.length; i++) {
					this.at(i).pausedByLogout = true;
				}
			}
		}
		long pauseAfter = Math.max(0, this.pauseAfterMinutes) * MINUTE;
		long resetAfter = Math.max(0, this.resetAfterMinutes) * MINUTE;
		for (int i = 0; i <= this.skills.length; i++) {
			State s = this.at(i);
			if (pauseAfter > 0L && s.pauseClock != 0L && now - s.pauseClock >= pauseAfter) {
				s.pausedByTimeout = true;
			}
			long delta = s.countedTo == 0L ? 0L : Math.max(0L, now - s.countedTo);
			s.countedTo = now;
			if (s.paused()) {
				continue;
			}
			if (s.gainedSince > 0) {
				s.activeMs += delta;
			}
			if (resetAfter > 0L && s.lastChange != 0L && now - s.lastChange >= resetAfter) {
				s.resetPerHour(now);
			}
		}
	}

	/** The skills, then the overall at index skillCount, so one loop covers all of them. */
	private State at(int i) {
		return i < this.skills.length ? this.skills[i] : this.overall;
	}

	// ------------------------------------------------------------------ what the menus do

	/** "Reset": the box goes and the skill starts again from its experience now. */
	void reset(int skill) {
		State s = this.state(skill);
		if (s != null) {
			this.restart(skill, s.startXp < 0L ? -1L : s.current());
		}
	}

	/** "Reset others". */
	void resetOthers(int skill) {
		for (int i = 0; i < this.skills.length; i++) {
			if (i != skill) {
				this.reset(i);
			}
		}
	}

	/** "Reset/hr": the rates start again and the box keeps what it has gained. */
	void resetPerHour(int skill, long now) {
		State s = this.state(skill);
		if (s != null) {
			s.resetPerHour(now);
		}
	}

	/** "Reset All": every box goes, the overall too. */
	void resetAll() {
		for (int i = 0; i < this.skills.length; i++) {
			this.reset(i);
		}
		this.overall = new State();
		this.overall.startXp = 0;
	}

	/** "Reset All/hr". */
	void resetAllPerHour(long now) {
		for (int i = 0; i < this.skills.length; i++) {
			this.skills[i].resetPerHour(now);
		}
		this.overall.resetPerHour(now);
	}

	/** Everything forgotten, experience included: another account has logged in. */
	void forget() {
		for (int i = 0; i < this.skills.length; i++) {
			this.skills[i] = new State();
		}
		this.overall = new State();
		this.overall.startXp = 0;
		this.order.clear();
	}

	/** "Pause" and "Unpause". Unpausing restarts the auto pause's timer, as RuneLite's does. */
	void pause(int skill, boolean pause, long now) {
		State s = this.state(skill);
		if (s == null) {
			return;
		}
		if (pause) {
			s.pausedByHand = true;
		} else {
			s.unpause(now);
		}
	}

	/** "Pause All" and "Unpause All", the overall included. */
	void pauseAll(boolean pause, long now) {
		for (int i = 0; i < this.skills.length; i++) {
			this.pause(i, pause, now);
		}
		if (pause) {
			this.overall.pausedByHand = true;
		} else {
			this.overall.unpause(now);
		}
	}

	boolean isPaused(int skill) {
		State s = this.state(skill);
		return s != null && s.paused();
	}

	void setCompact(int skill, boolean compact) {
		State s = this.state(skill);
		if (s != null) {
			s.compact = compact;
		}
	}

	// ------------------------------------------------------------------ what the page reads

	/** The skills with a box, top first: everything that has gained this session. */
	List<Integer> order() {
		List<Integer> out = new ArrayList<Integer>();
		for (int i = 0; i < this.order.size(); i++) {
			int skill = this.order.get(i).intValue();
			State s = this.skills[skill];
			if (s.gained() <= 0) {
				continue;
			}
			if (this.hideMaxed && this.levelFor(s.current()) >= MAX_REAL_LEVEL) {
				continue;
			}
			out.add(Integer.valueOf(skill));
		}
		return out;
	}

	Snapshot snapshot(int skill, long now) {
		State s = this.state(skill);
		return s == null ? new Snapshot() : this.snapshot(s, now, true);
	}

	Snapshot overallSnapshot(long now) {
		return this.snapshot(this.overall, now, false);
	}

	private Snapshot snapshot(State s, long now, boolean levels) {
		Snapshot out = new Snapshot();
		long current = s.startXp < 0L ? 0L : s.current();
		long seconds = s.seconds(this.wholeSession, now);
		out.xpGained = s.gained();
		out.actions = s.actions;
		out.xpPerHour = toHourly(s.gainedSince, seconds);
		out.actionsPerHour = toHourly(s.actionsSince, seconds);
		out.paused = s.paused();
		out.compact = s.compact;
		if (!levels) {
			out.actionsLeft = Integer.MAX_VALUE;
			out.secondsLeft = -1L;
			return out;
		}

		// THE GOAL, as RuneLite's updateGoals: the next level, unless a goal level is set and the
		// skill is still short of it - then from the level the skill started the session at.
		int level = this.levelFor(current);
		int goal = this.goalLevel;
		if (goal > level && goal <= MAX_VIRTUAL_LEVEL) {
			out.startGoalXp = this.xpFor(this.levelFor(s.startXp < 0L ? current : s.startXp));
			out.endGoalXp = this.xpFor(goal);
		} else {
			out.startGoalXp = this.xpFor(level);
			out.endGoalXp = level + 1 <= MAX_VIRTUAL_LEVEL ? this.xpFor(level + 1) : MAX_XP;
		}
		out.startLevel = this.levelFor(out.startGoalXp);
		out.endLevel = this.levelFor(out.endGoalXp);

		long left = out.endGoalXp - current;
		if (left < 0L) {
			left = 0L;
		}
		out.xpLeft = (int) left;
		long span = (long) out.endGoalXp - out.startGoalXp;
		out.progress = span <= 0L ? 100.0 : (double) (current - out.startGoalXp) / (double) span * 100.0;

		out.actionsLeft = Integer.MAX_VALUE;
		if (s.historyReady) {
			long total = 0L;
			for (int i = 0; i < HISTORY; i++) {
				total += s.history[i];
			}
			if (total > 0L) {
				long scaled = left * HISTORY;
				// Rounded UP: the very last action, the one that crosses the line, is an action.
				out.actionsLeft = (int) (scaled / total + (scaled % total > 0L ? 1L : 0L));
			}
		}
		out.secondsLeft = s.gainedSince <= 0 ? -1L : left * seconds / s.gainedSince;
		return out;
	}

	/** RuneLite's toHourly, to the same rounding: an int, truncated. */
	static int toHourly(int value, long seconds) {
		return (int) ((1.0 / (seconds / 3600.0)) * value);
	}

	// ------------------------------------------------------------------ the words

	/**
	 * RuneLite's QuantityFormatter.quantityToRSDecimalStack with precise on: four digits as they
	 * are, then K and M and B, one decimal under a million and up to three over it, rounded down.
	 * 12,345 is "12.3K", 1,234,567 is "1.234M", 100,000 is "100K".
	 */
	static String quantity(int value) {
		String digits = String.valueOf(value);
		if (digits.length() <= 4 || value < 0) {
			return digits;
		}
		int power = digits.length() - 1;
		int group = power / 3;
		int decimals = power >= 6 ? 3 : 1;
		long unit = 1L;
		for (int i = 0; i < group; i++) {
			unit *= 1000L;
		}
		long whole = value / unit;
		long scale = 1L;
		for (int i = 0; i < decimals; i++) {
			scale *= 10L;
		}
		long fraction = (value % unit) * scale / unit;
		String out = String.valueOf(whole);
		if (fraction > 0L) {
			String f = String.valueOf(fraction);
			while (f.length() < decimals) {
				f = "0" + f;
			}
			while (f.endsWith("0")) {
				f = f.substring(0, f.length() - 1);
			}
			out += "." + f;
		}
		return out + "KMB".charAt(group - 1);
	}

	/** quantity(), except "N/A" for the actions left before any action is known. */
	static String quantityOrNa(int value) {
		return value == Integer.MAX_VALUE ? "N/A" : quantity(value);
	}

	/** RuneLite's TWO_DECIMAL_FORMAT, which rounds down: 99.999% is "99.99%", never "100.00%". */
	static String percent(double progress) {
		long hundredths = (long) Math.floor(progress * 100.0 + 1e-9);
		if (hundredths < 0L) {
			hundredths = 0L;
		}
		long fraction = hundredths % 100L;
		return hundredths / 100L + "." + (fraction < 10L ? "0" : "") + fraction + "%";
	}

	static final int TIME_DAYS = 0;
	static final int TIME_HOURS = 1;
	static final int TIME_SHORT = 2;

	/**
	 * RuneLite's getTimeTillLevel, in its three shapes: "2 days 03:04:05", "51 hours 04:05",
	 * and "1:02:03" or "02:03". The longer shapes fall through to the shorter ones when there is
	 * not a day or an hour to say. Infinity for no rate at all.
	 */
	static String time(long seconds, int shape) {
		if (seconds < 0L) {
			return "\u221e";
		}
		long days = seconds / 86400L;
		long hours = seconds % 86400L / 3600L;
		long totalHours = seconds / 3600L;
		long minutes = seconds % 3600L / 60L;
		long secs = seconds % 60L;
		if (shape == TIME_DAYS) {
			if (days > 1L) {
				return days + " days " + two(hours) + ":" + two(minutes) + ":" + two(secs);
			}
			if (days == 1L) {
				return "1 day " + two(hours) + ":" + two(minutes) + ":" + two(secs);
			}
		}
		if (shape == TIME_DAYS || shape == TIME_HOURS) {
			if (totalHours > 1L) {
				return totalHours + " hours " + two(minutes) + ":" + two(secs);
			}
			if (totalHours == 1L) {
				return "1 hour " + two(minutes) + ":" + two(secs);
			}
		}
		if (totalHours > 0L) {
			return totalHours + ":" + two(minutes) + ":" + two(secs);
		}
		return two(minutes) + ":" + two(secs);
	}

	private static String two(long value) {
		return value < 10L ? "0" + value : String.valueOf(value);
	}

	// ------------------------------------------------------------------ kept between sessions

	/**
	 * The trackers as text, for the account's file. RuneLite saves the same things - each
	 * skill's start, its gains either side of the last rate reset and its clock - and this adds
	 * the action history, so "actions left" is not N/A after a restart.
	 *
	 * The whole-session clock is written as how long it has run, not when it began, so the time
	 * the client was closed is not counted against the next session's rate.
	 */
	String save(long now) {
		StringBuilder out = new StringBuilder("xptracker 1\n");
		out.append("o ").append(fields(this.overall, now)).append('\n');
		for (int i = 0; i < this.order.size(); i++) {
			int skill = this.order.get(i).intValue();
			State s = this.skills[skill];
			if (s.gained() > 0 && s.startXp >= 0L) {
				out.append("s ").append(skill).append(' ').append(fields(s, now)).append('\n');
			}
		}
		return out.toString();
	}

	private static String fields(State s, long now) {
		StringBuilder out = new StringBuilder();
		out.append(s.startXp).append(' ').append(s.gainedBefore).append(' ').append(s.gainedSince)
			.append(' ').append(s.activeMs).append(' ')
			.append(s.firstGainAt == 0L ? -1L : Math.max(0L, now - s.firstGainAt))
			.append(' ').append(s.actions).append(' ').append(s.actionsSince)
			.append(' ').append(s.historyReady ? 1 : 0).append(' ').append(s.historyAt).append(' ');
		for (int i = 0; i < HISTORY; i++) {
			out.append(i == 0 ? "" : ",").append(s.history[i]);
		}
		return out.append(' ').append(s.compact ? 1 : 0).toString();
	}

	/**
	 * Puts back what save() wrote, replacing everything. A line that does not read is left out
	 * rather than taking the rest with it; text that is not a save at all leaves the tracker empty.
	 */
	void load(String text, long now) {
		this.forget();
		if (text == null || !text.startsWith("xptracker 1")) {
			return;
		}
		String[] lines = text.split("\n");
		for (int i = 1; i < lines.length; i++) {
			String[] f = lines[i].trim().split(" ");
			try {
				if (f.length == 12 && f[0].equals("o")) {
					State s = read(f, 1, now);
					if (s != null) {
						this.overall = s;
					}
				} else if (f.length == 13 && f[0].equals("s")) {
					int skill = Integer.parseInt(f[1]);
					State s = read(f, 2, now);
					if (s != null && skill >= 0 && skill < this.skills.length
						&& !this.order.contains(Integer.valueOf(skill))) {
						this.skills[skill] = s;
						this.order.add(Integer.valueOf(skill));
					}
				}
			} catch (RuntimeException unreadable) {
				// One bad line, not a lost session.
			}
		}
	}

	private static State read(String[] f, int at, long now) {
		State s = new State();
		s.startXp = Long.parseLong(f[at]);
		s.gainedBefore = Integer.parseInt(f[at + 1]);
		s.gainedSince = Integer.parseInt(f[at + 2]);
		s.activeMs = Long.parseLong(f[at + 3]);
		long session = Long.parseLong(f[at + 4]);
		s.firstGainAt = session < 0L ? 0L : now - session;
		s.actions = Integer.parseInt(f[at + 5]);
		s.actionsSince = Integer.parseInt(f[at + 6]);
		s.historyReady = f[at + 7].equals("1");
		s.historyAt = Integer.parseInt(f[at + 8]);
		String[] h = f[at + 9].split(",");
		if (h.length != HISTORY || s.historyAt < 0 || s.historyAt >= HISTORY || s.startXp < 0L
			|| s.gainedBefore < 0 || s.gainedSince < 0) {
			return null;
		}
		for (int i = 0; i < HISTORY; i++) {
			s.history[i] = Integer.parseInt(h[i]);
		}
		s.compact = f[at + 10].equals("1");
		return s;
	}
}
