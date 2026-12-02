package jagex2.client.plugin.builtin;

/**
 * When a God Wars altar will let you pray again. No client under it: the plugin hands it the chat
 * lines and the time, GodWarsTest does the same with a clock of its own.
 *
 * THE CONTENT'S CLOCK IS THE WALL CLOCK, which is what makes this exact rather than a guess.
 * [label,gwd_pray_at] (gwd_altars.rs2) stores world_minute when you pray and refuses until
 * world_minute has moved on ^gwd_altar_minutes, and world_minute is whole minutes of real time
 * since 1 Jan 2025 UTC (Engine-TS ServerOps WORLD_MINUTE) - an epoch that sits on a minute
 * boundary. So the altar wakes on the first UTC minute boundary at least ten minutes after the
 * minute you prayed in: between nine and ten minutes later, and the client's own clock can say
 * which, to within however far it is from the server's.
 *
 * TWO THINGS SET IT, both said in chat:
 *   - praying. Every line the altar can say once it has spent the minute (GodWarsData.PRAYED) -
 *     including "You already have full prayer points.", because the content stores the minute
 *     BEFORE it looks at your prayer, so a full-prayer click still puts the altar to sleep.
 *   - being refused. "The altar is dormant. It will be ready again in around N minutes." is
 *     ten minus the minutes gone, so the altar wakes N minute boundaries from now. That puts the
 *     clock right after a restart of the client, or a click this plugin did not see.
 *
 * ONE CLOCK FOR ALL FOUR, as the content keeps one (%gwd_altar_minute): the ten minutes are the
 * player's, not the altar's.
 */
final class GodWarsAltar {

	static final long MINUTE = 60000L;

	/** When the altar wakes, in epoch milliseconds, or 0 when nothing is known to be waiting. */
	long readyAt;

	/** A God Wars altar has just been prayed at, at this time. */
	void prayed(long now) {
		this.readyAt = (now / MINUTE + GodWarsData.ALTAR_MINUTES) * MINUTE;
	}

	/** An altar refused, saying it wakes in around this many minutes. */
	void dormant(long now, int minutes) {
		if (minutes > 0) {
			this.readyAt = (now / MINUTE + minutes) * MINUTE;
		}
	}

	/** Milliseconds until it wakes, or 0 once it has. */
	long remaining(long now) {
		return this.readyAt <= now ? 0 : this.readyAt - now;
	}

	/** Whether a game message is the altar having been prayed at. */
	static boolean isPrayed(String message) {
		for (int i = 0; i < GodWarsData.PRAYED.length; i++) {
			if (GodWarsData.PRAYED[i].equals(message)) {
				return true;
			}
		}
		return false;
	}

	/** The N out of "The altar is dormant. It will be ready again in around N minutes.", or -1. */
	static int dormantMinutes(String message) {
		if (message == null || !message.startsWith(GodWarsData.DORMANT)) {
			return -1;
		}
		int at = GodWarsData.DORMANT.length();
		int end = at;
		while (end < message.length() && Character.isDigit(message.charAt(end))) {
			end++;
		}
		return end == at ? -1 : Integer.parseInt(message.substring(at, end));
	}

	/** Whether a world tile is in the dungeon, on any plane: the only place these altars stand. */
	static boolean inDungeon(int worldX, int worldZ) {
		return worldX >= GodWarsData.DUNGEON_X1 && worldX <= GodWarsData.DUNGEON_X2
			&& worldZ >= GodWarsData.DUNGEON_Z1 && worldZ <= GodWarsData.DUNGEON_Z2;
	}
}
