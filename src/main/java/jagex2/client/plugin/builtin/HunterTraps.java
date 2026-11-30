package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Hunter plugin's traps: which are yours, what state each is in, and how long it has left.
 *
 * WHAT THE CLIENT SEES. A trap is an ordinary world loc (skill_hunter/scripts/hunter_traps.rs2:
 * loc_add for a box trap, a bird snare or a magic box; loc_change of the map's own boulder, pit or
 * young tree for a deadfall, a pitfall or a net trap), and every step of its life is a loc_change
 * to the next state with a fresh ^hunter_trap_duration (configs/hunter.constant:126, 200 ticks).
 * If nothing changes it for that long it falls over (hunter_traps.rs2:552, "One of your traps has
 * fallen over."). So the client can see every state, and the time left is 200 ticks from the last
 * change it saw - RuneLite's "maximum time", here the content's own number rather than its minute.
 *
 * WHICH ARE YOURS. The server keeps it in five coord varps, %hunter_trap1-5
 * (configs/hunter_trap.varp), which are not transmit=yes today. When the server sends them
 * (ctx.isVarpSent), a trap is yours exactly when its tile is in one of them. When it does not, it
 * is done RuneLite's way, from the player's own position: the lay line "You begin setting up the
 * trap." (hunter_traps.rs2:68, 116, 156 and hunter_nettrap.rs2:58), which only the player laying
 * hears, marks the tile they knelt on, and the trap loc that appears in the next few ticks ON that
 * tile (a box trap, a snare, a magic box - laid where you stand) or BESIDE it (a deadfall's
 * boulder, a pit, a young tree - set from the next tile) is theirs.
 *
 * KEYED BY THE TILE THE SERVER KEYS IT BY: the coord in the varp, which is where a box is laid and
 * the origin of the boulder, pit or tree the others are set on (loc_coord). A sprung net trap is a
 * 1x2 loc that may be anchored on the net's tile rather than the tree's (hunter_nettrap.rs2:16), so
 * a trap's state is whichever trap loc COVERS its tile, not only one that starts there.
 *
 * NO CLIENT UNDER IT, like RespawnTimers: the plugin hands it what findLocs saw, in world
 * coordinates, and HunterTest hands it the same by hand.
 */
final class HunterTraps {

	/** RuneLite's four states (HunterTrap.State). */
	static final int OPEN = 0;
	static final int EMPTY = 1;
	static final int FULL = 2;
	static final int TRANSITION = 3;

	/** ^hunter_trap_duration, configs/hunter.constant:126: a trap untouched this long falls over. */
	static final int TRAP_TICKS = 200;

	/**
	 * How many ticks after the lay line the trap may appear. The script waits p_delay(2) between
	 * the line and the loc (hunter_traps.rs2:69); the rest is slack for a loc that lands a tick
	 * after the player-info packet.
	 */
	static final int LAY_WINDOW = 5;

	/** How far from the tile you knelt on a boulder, pit or tree you set can be (RuneLite's 2). */
	static final int NEAR = 2;

	/** How a lay finds its trap: on the tile you knelt on, or beside it. */
	static final int ON_TILE = 1;
	static final int BESIDE = 2;

	// Every trap state in the content, by packed id (pack/loc.pack). The names are the content's.

	/** States that are an open trap, and how the lay that made them finds them. */
	static final int[][] OPEN_IDS = {
		{ 15460, ON_TILE }, // hunter_boxtrap_laid
		{ 15468, ON_TILE }, // hunter_snare_laid
		{ 16800, ON_TILE }, // hunter_magicbox_laid
		{ 15475, BESIDE }, // hunter_deadfall_set (on the map's boulder, loc474_19205)
		{ 15479, BESIDE }, // hunter_pit_spiked (on the map's pit, loc474_19227)
		{ 15746, BESIDE }, // hunter_nettrap_swamp_set (the young tree, bent over)
		{ 15747, BESIDE }, // hunter_nettrap_orange_set
		{ 15748, BESIDE }, // hunter_nettrap_red_set
		{ 15749, BESIDE }, // hunter_nettrap_black_set
	};

	/** Sprung and empty: the prey got away (or, for a pit, the logs gave way). */
	static final int[] EMPTY_IDS = {
		15461, // hunter_boxtrap_collapsed
		15470, // hunter_snare_collapsed
		16801, // hunter_magicbox_failed
		15476, // hunter_deadfall_collapsed
		15480, // hunter_pit_collapsed
		15763, 15764, 15765, 15766, // hunter_nettrap_<colour>_escaped
	};

	/** Something is in it. */
	static final int[] FULL_IDS = {
		15462, 15463, 15464, // hunter_boxtrap_shaking_chinchompa, _chinchompa_red, _ferret
		15472, 15474, 16254, 16601, 16013, // hunter_snare_caught_swift, _wagtail, _twitch, _warbler, _longtail
		16803, // hunter_magicbox_caught
		15477, 15478, 16255, 16014, // hunter_deadfall_wild, _barbtailed, _sabretooth, _prickly
		15481, 16404, 16256, // hunter_pit_larupia, _graahk, _kyatt
		15755, 15756, 15757, 15758, // hunter_nettrap_<colour>_caught
	};

	/** The moment between: shutting on something, or springing empty. A tick or two each. */
	static final int[] TRANSITION_IDS = {
		15465, 15466, 15467, // hunter_boxtrap_catching_chinchompa, _chinchompa_red, _ferret
		15469, // hunter_snare_springing
		15471, 15473, 16253, 16600, 16012, // hunter_snare_catching_swift, _wagtail, _twitch, _warbler, _longtail
		16802, // hunter_magicbox_catching
		15751, 15752, 15753, 15754, // hunter_nettrap_<colour>_catching
		15759, 15760, 15761, 15762, // hunter_nettrap_<colour>_escaping
	};

	/** Every id above, sorted: what findLocs is asked for. */
	static final int[] IDS;

	static {
		int n = OPEN_IDS.length + EMPTY_IDS.length + FULL_IDS.length + TRANSITION_IDS.length;
		int[] all = new int[n];
		int at = 0;
		for (int i = 0; i < OPEN_IDS.length; i++) {
			all[at++] = OPEN_IDS[i][0];
		}
		for (int i = 0; i < EMPTY_IDS.length; i++) {
			all[at++] = EMPTY_IDS[i];
		}
		for (int i = 0; i < FULL_IDS.length; i++) {
			all[at++] = FULL_IDS[i];
		}
		for (int i = 0; i < TRANSITION_IDS.length; i++) {
			all[at++] = TRANSITION_IDS[i];
		}
		Arrays.sort(all);
		IDS = all;
	}

	/** The state a loc is, or -1 for a loc that is not a trap. */
	static int state(int id) {
		for (int i = 0; i < OPEN_IDS.length; i++) {
			if (OPEN_IDS[i][0] == id) {
				return OPEN;
			}
		}
		if (SkillingSession.contains(EMPTY_IDS, id)) {
			return EMPTY;
		}
		if (SkillingSession.contains(FULL_IDS, id)) {
			return FULL;
		}
		if (SkillingSession.contains(TRANSITION_IDS, id)) {
			return TRANSITION;
		}
		return -1;
	}

	/** How a lay finds a newly set trap of this id: ON_TILE, BESIDE, or 0 for a state no lay makes. */
	static int layKind(int id) {
		for (int i = 0; i < OPEN_IDS.length; i++) {
			if (OPEN_IDS[i][0] == id) {
				return OPEN_IDS[i][1];
			}
		}
		return 0;
	}

	/** What a scan saw: one trap loc, in world coordinates, with the tiles it covers. */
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
			this.width = Math.max(1, width);
			this.length = Math.max(1, length);
		}

		boolean covers(int tx, int tz, int tlevel) {
			return tlevel == this.level && tx >= this.x && tx < this.x + this.width
				&& tz >= this.z && tz < this.z + this.length;
		}

		/** Chebyshev distance from a tile to the nearest tile this covers. */
		int distance(int tx, int tz) {
			int dx = tx < this.x ? this.x - tx : tx >= this.x + this.width ? tx - (this.x + this.width - 1) : 0;
			int dz = tz < this.z ? this.z - tz : tz >= this.z + this.length ? tz - (this.z + this.length - 1) : 0;
			return Math.max(dx, dz);
		}
	}

	/** One of your traps. */
	static final class Trap {

		/** The tile the server keys it by. */
		final int x;
		final int z;
		final int level;

		/** The trap loc on it at the last scan, or -1 before one has been seen. */
		int id = -1;

		int state = OPEN;

		/** The tick its 200 started: when it was laid, or its last change of state. */
		int start;

		/**
		 * Whether that start was SEEN. A trap the varps say is yours, already standing when the
		 * plugin started, has no start to count from; it is drawn as a full circle, as RuneLite
		 * draws a trap whose timer it ignores, until its next change gives it one.
		 */
		boolean timed;

		/** Whether a trap loc covers its tile right now. */
		boolean present;

		/** Where the covering loc is, for drawing over the middle of it. */
		int locX;
		int locZ;
		int locWidth = 1;
		int locLength = 1;

		Trap(int x, int z, int level, int start, boolean timed) {
			this.x = x;
			this.z = z;
			this.level = level;
			this.start = start;
			this.timed = timed;
			this.locX = x;
			this.locZ = z;
		}

		/** RuneLite's timeLeft: 1 just laid or changed, 0 when it is about to fall over. */
		double timeLeft(int now) {
			int ticks = now - this.start;
			if (ticks <= 0) {
				return 1.0;
			}
			if (ticks >= TRAP_TICKS) {
				return 0.0;
			}
			return 1.0 - (double) ticks / TRAP_TICKS;
		}
	}

	/** A change worth a notification: a trap of yours that caught something or came up empty. */
	static final class Change {

		final Trap trap;
		final int from;
		final int to;

		Change(Trap trap, int from, int to) {
			this.trap = trap;
			this.from = from;
			this.to = to;
		}
	}

	/** Whether a world tile is on this floor of the loaded scene. See RespawnTimers.Scene. */
	interface Scene {
		boolean contains(int x, int z, int level);
	}

	/** A coord varp's null, and how the engine packs one (CoordGrid.packCoord). */
	static final int NULL_COORD = -1;

	static int coordX(int packed) {
		return packed >> 14 & 0x3FFF;
	}

	static int coordZ(int packed) {
		return packed & 0x3FFF;
	}

	static int coordLevel(int packed) {
		return packed >> 28 & 0x3;
	}

	static long key(int x, int z, int level) {
		return RespawnTimers.key(x, z, level);
	}

	private final Map<Long, Trap> traps = new HashMap<Long, Trap>();

	/** The last lay line: the tile and the tick, or layTick -1 for none waiting. */
	private int layX;
	private int layZ;
	private int layLevel;
	private int layTick = -1;

	/** The varps' tiles at the last scan that had them, or null when they have not been sent. */
	private Set<Long> lastOwned;

	/** "You begin setting up the trap." heard, with the player on this tile. */
	void laid(int x, int z, int level, int tick) {
		this.layX = x;
		this.layZ = z;
		this.layLevel = level;
		this.layTick = tick;
	}

	/**
	 * One tick's worth. seen is every trap loc in the scene. lastX,lastZ is the tile the player
	 * stood on LAST tick, which RuneLite compares a newly laid trap against
	 * (lastTickLocalPlayerLocation) - a second chance beside the lay line's own tile. owned is the
	 * five varps when the server sends them, null when it does not. Returns the changes into FULL
	 * or EMPTY.
	 */
	List<Change> tick(int now, List<Seen> seen, int lastX, int lastZ, int[] owned, Scene scene) {
		List<Change> changes = new ArrayList<Change>();
		if (owned != null) {
			this.fromVarps(now, owned);
		} else {
			this.lastOwned = null;
			this.fromLay(now, seen, lastX, lastZ);
		}

		for (Iterator<Map.Entry<Long, Trap>> it = this.traps.entrySet().iterator(); it.hasNext();) {
			Trap t = it.next().getValue();
			Seen on = covering(seen, t.x, t.z, t.level);
			if (on == null) {
				t.present = false;
				if (owned == null) {
					// Gone from a tile we can see: dismantled, checked, fallen over or collapsed.
					// Out of sight it is kept, but not for ever - RuneLite's cull at twice the time.
					if (scene.contains(t.x, t.z, t.level) || now - t.start > TRAP_TICKS * 2) {
						it.remove();
					}
				}
				continue;
			}
			t.present = true;
			t.locX = on.x;
			t.locZ = on.z;
			t.locWidth = on.width;
			t.locLength = on.length;
			if (on.id == t.id) {
				continue;
			}
			int was = t.state;
			boolean first = t.id == -1;
			t.id = on.id;
			t.state = state(on.id);
			if (first) {
				continue;
			}
			// Every change is a loc_change with a fresh 200, so every change restarts the clock.
			t.start = now;
			t.timed = true;
			if (t.state != was && (t.state == FULL || t.state == EMPTY)) {
				changes.add(new Change(t, was, t.state));
			}
		}
		return changes;
	}

	/** The server says which tiles are yours. */
	private void fromVarps(int now, int[] owned) {
		Set<Long> keys = new HashSet<Long>();
		for (int i = 0; i < owned.length; i++) {
			if (owned[i] == NULL_COORD) {
				continue;
			}
			int x = coordX(owned[i]);
			int z = coordZ(owned[i]);
			int level = coordLevel(owned[i]);
			long k = key(x, z, level);
			keys.add(k);
			if (!this.traps.containsKey(k)) {
				// Timed only if we saw the varp take this tile: then it was set this tick.
				boolean seenLaid = this.lastOwned != null && !this.lastOwned.contains(k);
				this.traps.put(k, new Trap(x, z, level, now, seenLaid));
			}
		}
		for (Iterator<Map.Entry<Long, Trap>> it = this.traps.entrySet().iterator(); it.hasNext();) {
			if (!keys.contains(it.next().getKey())) {
				it.remove();
			}
		}
		this.lastOwned = keys;
		this.layTick = -1;
	}

	/** No varps: the trap that appears where you just knelt is yours. */
	private void fromLay(int now, List<Seen> seen, int lastX, int lastZ) {
		if (this.layTick < 0) {
			return;
		}
		if (now - this.layTick > LAY_WINDOW) {
			this.layTick = -1;
			return;
		}
		for (int i = 0; i < seen.size(); i++) {
			Seen s = seen.get(i);
			int kind = layKind(s.id);
			if (kind == 0 || s.level != this.layLevel || this.traps.containsKey(key(s.x, s.z, s.level))) {
				continue;
			}
			boolean mine;
			if (kind == ON_TILE) {
				mine = s.x == this.layX && s.z == this.layZ || s.x == lastX && s.z == lastZ;
			} else {
				mine = s.distance(this.layX, this.layZ) <= NEAR;
			}
			if (mine) {
				this.traps.put(key(s.x, s.z, s.level), new Trap(s.x, s.z, s.level, now, true));
				this.layTick = -1;
				return;
			}
		}
	}

	/** The trap loc on a tile: one that starts there first, else one that covers it. */
	static Seen covering(List<Seen> seen, int x, int z, int level) {
		Seen over = null;
		for (int i = 0; i < seen.size(); i++) {
			Seen s = seen.get(i);
			// Only a trap state counts: the stood-up tree a south-facing net leaves on the tree's
			// tile, or the boulder a deadfall gives back, is something there that is not the trap.
			if (state(s.id) < 0) {
				continue;
			}
			if (s.x == x && s.z == z && s.level == level) {
				return s;
			}
			if (over == null && s.covers(x, z, level)) {
				over = s;
			}
		}
		return over;
	}

	List<Trap> traps() {
		return new ArrayList<Trap>(this.traps.values());
	}

	int size() {
		return this.traps.size();
	}

	void clear() {
		this.traps.clear();
		this.layTick = -1;
		this.lastOwned = null;
	}
}
