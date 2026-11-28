package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * How long a depleted rock or a felled tree has been gone, for the pie RuneLite draws on it.
 *
 * WHAT THE CLIENT CAN SEE, AND SO WHAT THIS DOES. When a rock runs out the server swaps its loc for
 * the empty one (mining.rs2's loc_change(loc_param(next_loc_stage_mining), $respawn)) and swaps it
 * back when the time is up; a tree does the same with its stump (woodcut.rs2). The client sees
 * both swaps and nothing else. So a timer starts when a tile that held a live rock is seen holding
 * THAT rock's empty form, and ends when it holds a live one again - the real respawn, whenever it
 * comes. A rock that was already empty when it came into view has no start to measure from and
 * gets no timer, exactly as in RuneLite.
 *
 * THE PIE IS MEASURED AGAINST THE CONTENT'S RESPAWN TIME, which is an upper bound and not the exact
 * figure. The server scales it by how many people are online (general/scripts/player_count.rs2,
 * scale_by_playercount: base * (4000 - players) / 4000), and the client is never told the player
 * count. With a few dozen online that is within a couple of percent of the base time; with more it
 * comes back sooner, and the pie is simply removed early when it does. Nothing here guesses.
 *
 * NO CLIENT UNDER IT. The plugin hands it what findLocs saw, already in world coordinates, and a
 * way to ask whether a tile is in the loaded scene; SkillingTest hands it the same by hand.
 */
final class RespawnTimers {

	/** What a scan saw on one tile. World coordinates, so a timer survives a region change. */
	static final class Seen {

		final int id;
		final int x;
		final int z;
		final int level;
		final int width;
		final int length;

		Seen(int id, int x, int z, int level, int width, int length) {
			this.id = id;
			this.x = x;
			this.z = z;
			this.level = level;
			this.width = width;
			this.length = length;
		}
	}

	/** One depleted rock or stump, and when it went. */
	static final class Timer {

		final int x;
		final int z;
		final int level;
		final int width;
		final int length;
		final long start;
		final long duration;

		Timer(Seen seen, long start, long duration) {
			this.x = seen.x;
			this.z = seen.z;
			this.level = seen.level;
			this.width = seen.width;
			this.length = seen.length;
			this.start = start;
			this.duration = duration;
		}

		/** How far through the respawn time, 0 to 1. Past the time it stays full. */
		double progress(long now) {
			if (this.duration <= 0L) {
				return 1.0;
			}
			double p = (double) (now - this.start) / this.duration;
			return p < 0.0 ? 0.0 : p > 1.0 ? 1.0 : p;
		}
	}

	/** Whether a tile is in the loaded scene, so its absence from a scan means something. */
	interface Scene {
		boolean contains(int x, int z, int level);
	}

	/** A game tick, the unit the content's respawn times are in. */
	static final long TICK_MS = 600L;

	/**
	 * How long past its respawn time a timer is kept when nothing has been seen to end it - off in
	 * another part of the world, or on another floor, where no scan can look. Long enough that a
	 * crowded world's slower respawn is not cut short; short enough that a list of every rock you
	 * ever passed does not build up.
	 */
	static final long STALE_MS = 60000L;

	private final int[] live;
	private final int[] depleted;
	private final int[] respawnTicks;

	/** Every id a scan should look for, live and depleted, sorted - what findLocs takes. */
	final int[] ids;

	/** Which live loc each tile held at the last scan. */
	private Map<Long, Integer> lastLive = new HashMap<Long, Integer>();

	private final Map<Long, Timer> timers = new HashMap<Long, Timer>();

	RespawnTimers(int[] live, int[] depleted, int[] respawnTicks) {
		this.live = live;
		this.depleted = depleted;
		this.respawnTicks = respawnTicks;
		int[] all = new int[live.length + depleted.length];
		System.arraycopy(live, 0, all, 0, live.length);
		System.arraycopy(depleted, 0, all, live.length, depleted.length);
		java.util.Arrays.sort(all);
		this.ids = all;
	}

	static long key(int x, int z, int level) {
		return ((long) level << 40) | ((long) (x & 0xFFFFF) << 20) | (z & 0xFFFFF);
	}

	/** Where a live loc is in the table, or -1. */
	private int liveIndex(int id) {
		for (int i = 0; i < this.live.length; i++) {
			if (this.live[i] == id) {
				return i;
			}
		}
		return -1;
	}

	private boolean isDepleted(int id) {
		return SkillingSession.contains(this.depleted, id);
	}

	/**
	 * One scan's worth of what is where. Starts a timer on every tile that went from a live rock to
	 * that rock's empty form since the last scan, and ends every timer whose tile is live again or,
	 * being in the scene, no longer holds the empty form.
	 */
	void scan(long now, List<Seen> seen, Scene scene) {
		Map<Long, Integer> liveNow = new HashMap<Long, Integer>();
		Map<Long, Seen> emptyNow = new HashMap<Long, Seen>();
		for (int i = 0; i < seen.size(); i++) {
			Seen s = seen.get(i);
			long k = key(s.x, s.z, s.level);
			if (this.liveIndex(s.id) >= 0) {
				liveNow.put(k, s.id);
			} else if (this.isDepleted(s.id)) {
				emptyNow.put(k, s);
			}
		}

		for (Map.Entry<Long, Seen> e : emptyNow.entrySet()) {
			if (this.timers.containsKey(e.getKey())) {
				continue;
			}
			Integer was = this.lastLive.get(e.getKey());
			if (was == null) {
				continue;
			}
			int index = this.liveIndex(was);
			// THAT rock's empty form, not any empty rock: a loc that changed into something else
			// on this tile is not this rock running out.
			if (index >= 0 && this.depleted[index] == e.getValue().id) {
				this.timers.put(e.getKey(), new Timer(e.getValue(), now, this.respawnTicks[index] * TICK_MS));
			}
		}

		for (Iterator<Map.Entry<Long, Timer>> it = this.timers.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Long, Timer> e = it.next();
			Timer t = e.getValue();
			if (liveNow.containsKey(e.getKey())) {
				it.remove();
			} else if (!emptyNow.containsKey(e.getKey()) && scene.contains(t.x, t.z, t.level)) {
				it.remove();
			} else if (now - t.start > t.duration + STALE_MS) {
				it.remove();
			}
		}
		this.lastLive = liveNow;
	}

	List<Timer> timers() {
		return new ArrayList<Timer>(this.timers.values());
	}

	void clear() {
		this.timers.clear();
		this.lastLive = new HashMap<Long, Integer>();
	}
}
