package jagex2.client.plugin.builtin;

/**
 * One skilling session, the way RuneLite's Woodcutting, Fishing, Mining and Cooking plugins keep
 * one: it starts with the first log, fish, ore or cooked item, counts every one after it, and is
 * thrown away once nothing has been gathered for the "Reset stats" number of minutes.
 *
 * NO CLIENT UNDER IT. The four plugins feed it chat lines they have already recognised and the
 * animations they have seen, with a time from {@link #clock}; SkillingTest feeds it the same with
 * a clock it moves by hand. So the counting, the per-hour rate, the reset and the "is skilling"
 * judgement are all arithmetic that can be checked without a game, which is the only way anybody
 * will ever know they are right - a box saying 412 logs an hour looks the same whether or not it
 * is true.
 *
 * WHAT "IS SKILLING" MEANS. RuneLite judges it from the player's animation, and so does this, with
 * one allowance: the swing, the cast and the stir are each one animation the server plays again
 * on its next roll, and between the two the client has nothing playing at all. A judgement taken
 * at exactly that moment would flash "NOT woodcutting" on every log. So the skill counts as going
 * on for {@link #GRACE_MS} after its animation was last seen - three seconds, the allowance
 * RuneLite's own Cooking plugin gives between one cooked item and the next.
 */
final class SkillingSession {

	/** Where "now" comes from. Milliseconds; only differences are ever used. */
	interface Clock {
		long now();
	}

	static final Clock SYSTEM = new Clock() {
		public long now() {
			return System.currentTimeMillis();
		}
	};

	/**
	 * The clock every skilling plugin reads. Swapped by SkillingTest for one it moves by hand, so
	 * an hour of woodcutting takes no time at all to test; nothing else writes it.
	 */
	static Clock clock = SYSTEM;

	/** How long a skill counts as going on after its animation was last seen. See the class comment. */
	static final long GRACE_MS = 3000L;

	static final long MINUTE_MS = 60000L;

	static final long HOUR_MS = 3600000L;

	/** When the first item of this session came, or -1 when there is no session. */
	private long start = -1L;

	/** When the last one came. What the reset is measured from. */
	private long last;

	/** Logs, fish, ores - or for Cooking, what came out cooked. */
	private int count;

	/** Cooking's burnt count. Unused by the other three. */
	private int burnt;

	/** When the skill's animation was last seen, or the far past. */
	private long animated = Long.MIN_VALUE / 2;

	/** Whether there is a session at all - whether the box should be drawn. */
	boolean active() {
		return this.start >= 0L;
	}

	/** One item gathered (or cooked). Starts the session if there was none. */
	void record(long now) {
		this.touch(now);
		this.count++;
	}

	/** One item burnt. Starts the session too: a burnt shrimp is still cooking. */
	void recordBurnt(long now) {
		this.touch(now);
		this.burnt++;
	}

	private void touch(long now) {
		if (this.start < 0L) {
			this.start = now;
		}
		this.last = now;
	}

	int count() {
		return this.count;
	}

	int burnt() {
		return this.burnt;
	}

	/** The skill's animation is playing right now. */
	void sawAnimation(long now) {
		this.animated = now;
	}

	/**
	 * Whether the player is at it: the animation is playing now, or was within the grace.
	 *
	 * Asked with what is playing NOW as well as what was seen on the last tick, so the box turns
	 * green on the frame the swing starts rather than up to a tick later.
	 */
	boolean isSkilling(long now, boolean animatingNow) {
		return animatingNow || now - this.animated <= GRACE_MS;
	}

	/**
	 * Throws the session away if nothing has been gathered for this many minutes. True when it did.
	 *
	 * ZERO OR LESS NEVER RESETS, rather than resetting at once: "0 minutes" read as "clear it the
	 * moment I stop" would empty the box between every log, which nobody could want.
	 */
	boolean expire(long now, int timeoutMinutes) {
		if (!this.active() || timeoutMinutes <= 0) {
			return false;
		}
		if (now - this.last < timeoutMinutes * MINUTE_MS) {
			return false;
		}
		this.reset();
		return true;
	}

	void reset() {
		this.start = -1L;
		this.last = 0L;
		this.count = 0;
		this.burnt = 0;
		this.animated = Long.MIN_VALUE / 2;
	}

	/**
	 * Items an hour, over the session so far: the count divided by the time since the first one,
	 * measured to NOW rather than to the last item, so the rate falls while you stand idle - the
	 * way RuneLite's xp tracker reports it until the session resets.
	 *
	 * Under a second in, the rate is not a rate yet and reads 0 rather than dividing by nothing.
	 */
	int perHour(long now) {
		return perHour(this.count, now - this.start);
	}

	static int perHour(int count, long elapsedMs) {
		if (count <= 0 || elapsedMs < 1000L) {
			return 0;
		}
		return (int) (count * HOUR_MS / elapsedMs);
	}

	/**
	 * The burnt share of everything cooked or burnt, as a percent with one decimal: "12.5".
	 * RuneLite's Cooking box shows it beside the burnt count.
	 */
	static String burntPercent(int cooked, int burnt) {
		int total = cooked + burnt;
		if (total <= 0 || burnt <= 0) {
			return "0";
		}
		long tenths = (burnt * 1000L + total / 2) / total;
		long whole = tenths / 10;
		long tenth = tenths % 10;
		return tenth == 0 ? Long.toString(whole) : whole + "." + tenth;
	}

	/**
	 * A chat line as words: colour and icon tags taken out, ends trimmed.
	 *
	 * A game message reaches a plugin with its tags still in it, and the server is free to colour
	 * one of these lines one day. A recogniser comparing the raw text would stop counting the day
	 * it did, with nothing to say why.
	 */
	static String plain(String message) {
		if (message == null) {
			return "";
		}
		StringBuilder out = new StringBuilder(message.length());
		int i = 0;
		while (i < message.length()) {
			char c = message.charAt(i);
			if (c == '@' && i + 4 < message.length() && message.charAt(i + 4) == '@') {
				i += 5;
				continue;
			}
			out.append(c);
			i++;
		}
		return out.toString().trim();
	}

	/** Whether a sorted-or-not int table holds the value. The tables are a few dozen long. */
	static boolean contains(int[] table, int value) {
		for (int i = 0; i < table.length; i++) {
			if (table[i] == value) {
				return true;
			}
		}
		return false;
	}

	/** Whether a string table holds the line exactly. */
	static boolean contains(String[] table, String line) {
		for (int i = 0; i < table.length; i++) {
			if (table[i].equals(line)) {
				return true;
			}
		}
		return false;
	}
}
