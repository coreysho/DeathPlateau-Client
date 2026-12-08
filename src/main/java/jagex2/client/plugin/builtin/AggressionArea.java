package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

/**
 * The engine's npc aggression tolerance, kept on the client side: the two remembered tiles and the
 * ten minutes. The Npc aggression timer draws it; nothing here touches the client.
 *
 * THE ENGINE'S RULE (Engine-TS Player.updateAfkZones, run once a tick at the end of the tick, and
 * only while the client is connected - World.processClientsOut):
 * <ol>
 * <li>The counter goes up by one, to at most 1000.</li>
 * <li>If the player stands inside either remembered box - 21 by 21 tiles centred on the tile,
 *     so within ten tiles on both axes, the plane ignored (the coord is packed at level 0) -
 *     nothing else happens.</li>
 * <li>Otherwise the counter goes back to 0 and the box under the player becomes the first; the
 *     old first becomes the second after a WALK, and after a JUMP (moveSpeed INSTANT with the jump
 *     flag: p_telejump, any move to another level, a reconnect) the second is the new tile too.</li>
 * </ol>
 * An npc whose hunt has check_afk on (every hunt in the content but seven) stops hunting a player
 * whose counter is 1000 - outside the Wilderness only, where this server has no tolerance at all
 * (Npc.huntPlayers). 1000 ticks is ten minutes, the same as Old School; the box is RuneLite's too.
 *
 * WHAT THE CLIENT CANNOT SEE. The server never sends the tiles or the counter. The client sees its
 * own true tile each tick and, since API 28, when it was PLACED and whether player info called that
 * a jump. The jump bit is set for everything the engine calls a jump, but also for a same-level
 * p_teleport of more than two tiles (PathingEntity.validateDistanceWalked), which the engine treats
 * as a walk. So a long same-level placement with the bit is AMBIGUOUS - a spell's telejump and a
 * dungeon entrance's p_teleport look the same - and this keeps BOTH answers, as two states, and
 * steps each by the rule above until they agree again. They agree the moment the player walks out
 * of the place they left, which is almost always within a minute.
 *
 * STARTING BLIND. A plugin switched on, or a player with nothing saved, knows no tile. Like RuneLite
 * it waits for a placement far enough (sixty tiles) that it cannot still be inside either unknown
 * box, and starts from there. A walk-version state after that keeps its second tile as unknown, with
 * the place the player left as a hint; going back within sixty tiles of it - like RuneLite's
 * UNKNOWN_AREA_RADIUS - before that state has reset once more is a question the client cannot
 * answer, and it goes back to waiting, as RuneLite's does.
 */
final class AggressionArea {

	/** Player.withinAfkZone: a 21x21 box from the tile minus ten. */
	static final int RADIUS = 10;

	/** Player.updateAfkZones: the counter's cap, and zonesAfk's test. Ten minutes of ticks. */
	static final int TOLERANCE_TICKS = 1000;

	/**
	 * How far from where the player stood a tile must be to be outside BOTH remembered boxes, which
	 * is what lets a jump calibrate. RuneLite uses SAFE_AREA_RADIUS * 4, which is not enough here.
	 *
	 * THE BOUND, worked from updateAfkZones. The player always stands within RADIUS of one centre.
	 * The two centres can be at most about 34 tiles apart. A walk or run leaves the last box 12
	 * tiles from its centre at most. Standing in the second box alone means the boxes overlap or
	 * touch, so they are at most 22 apart. Leaving that second box away from the first therefore
	 * puts the new pair at most 12 + 22 = 34 apart. So a centre is at most 10 + 34 tiles from the
	 * player, and its box reaches 10 further: 54. Sixty leaves a margin, and teleports go much
	 * further than that.
	 */
	static final int CALIBRATE_DISTANCE = RADIUS * 6;

	/**
	 * RuneLite's UNKNOWN_AREA_RADIUS, the same idea: how near the spot a jump left from (an unknown
	 * box's hint) a tile must be to be MAYBE inside the box that was remembered there. It uses the
	 * same bound as above, because the unknown box's centre is wherever the old first box was.
	 */
	static final int UNKNOWN_RADIUS = RADIUS * 6;

	/** More answers than this at once and the client has lost track. Two is the usual most. */
	static final int MAX_STATES = 16;

	static final int WALK = 0;
	static final int JUMP = 1;
	static final int AMBIGUOUS = 2;

	/** One thing the server's state could be. */
	static final class State {

		final int x0;
		final int z0;
		/** False when the second tile is not known; hintX/Z are then where it was left from. */
		final boolean known1;
		final int x1;
		final int z1;
		final int ticks;

		State(int x0, int z0, boolean known1, int x1, int z1, int ticks) {
			this.x0 = x0;
			this.z0 = z0;
			this.known1 = known1;
			this.x1 = x1;
			this.z1 = z1;
			this.ticks = ticks;
		}

		boolean same(State o) {
			return this.x0 == o.x0 && this.z0 == o.z0 && this.known1 == o.known1 && this.x1 == o.x1
				&& this.z1 == o.z1 && this.ticks == o.ticks;
		}

		public String toString() {
			return this.x0 + "," + this.z0 + "," + (this.known1 ? 1 : 0) + "," + this.x1 + "," + this.z1 + "," + this.ticks;
		}
	}

	/** Every answer still possible. Empty is "not calibrated". */
	final List<State> states = new ArrayList<State>();

	/** Where the player was on the last tick, or hasLast false before the first. */
	boolean hasLast;
	int lastX;
	int lastZ;

	void clear() {
		this.states.clear();
		this.hasLast = false;
	}

	boolean calibrated() {
		return !this.states.isEmpty();
	}

	/** Within the box round a tile: |dx| and |dz| both at most ten. CoordGrid.intersects, 1x1. */
	static boolean within(int cx, int cz, int x, int z) {
		return Math.abs(x - cx) <= RADIUS && Math.abs(z - cz) <= RADIUS;
	}

	/** Chebyshev distance, as CoordGrid measures a 1x1 move. */
	static int distance(int x0, int z0, int x1, int z1) {
		return Math.max(Math.abs(x1 - x0), Math.abs(z1 - z0));
	}

	/**
	 * What kind of move a tick's position came by. {@code placed} is whether the teleport count
	 * went up this tick, {@code jumpBit} the last placement's telejump bit, and the distance is from
	 * last tick's tile.
	 */
	static int kind(boolean placed, boolean jumpBit, boolean planeChanged, int distance) {
		if (!placed || !jumpBit) {
			return WALK;           // walked, ran, or a p_teleport of two tiles or less, or a login
		}
		if (planeChanged || distance <= 2) {
			return JUMP;           // another level is always INSTANT+jump; a short bit is a telejump
		}
		return AMBIGUOUS;          // p_telejump, or a p_teleport the distance check flagged
	}

	/** One game tick: the player is on x, z, having got there by a move of this kind. */
	void tick(int x, int z, int kind) {
		int fromX = this.lastX;
		int fromZ = this.lastZ;
		boolean had = this.hasLast;
		this.hasLast = true;
		this.lastX = x;
		this.lastZ = z;
		if (this.states.isEmpty()) {
			if (had && kind != WALK && distance(fromX, fromZ, x, z) > CALIBRATE_DISTANCE) {
				// Far from both boxes, whatever they were: the engine reset here this tick.
				this.states.add(new State(x, z, true, x, z, 0));
				if (kind == AMBIGUOUS) {
					this.states.add(new State(x, z, false, fromX, fromZ, 0));
				}
			}
			return;
		}
		List<State> next = new ArrayList<State>(this.states.size() + 2);
		for (int i = 0; i < this.states.size(); i++) {
			State s = this.states.get(i);
			int ticks = Math.min(TOLERANCE_TICKS, s.ticks + 1);
			boolean in0 = within(s.x0, s.z0, x, z);
			boolean in1 = s.known1 && within(s.x1, s.z1, x, z);
			if (in0 || in1) {
				add(next, new State(s.x0, s.z0, s.known1, s.x1, s.z1, ticks));
				continue;
			}
			if (!s.known1 && distance(s.x1, s.z1, x, z) <= UNKNOWN_RADIUS) {
				// Maybe inside the box nobody saw. The client cannot say whether this reset.
				this.states.clear();
				return;
			}
			if (kind == WALK || kind == AMBIGUOUS) {
				add(next, new State(x, z, true, s.x0, s.z0, 0));
			}
			if (kind == JUMP || kind == AMBIGUOUS) {
				add(next, new State(x, z, true, x, z, 0));
			}
		}
		this.states.clear();
		if (next.size() <= MAX_STATES) {
			this.states.addAll(next);
		}
	}

	private static void add(List<State> list, State s) {
		for (int i = 0; i < list.size(); i++) {
			if (list.get(i).same(s)) {
				return;
			}
		}
		list.add(s);
	}

	/** The fewest ticks any answer has counted: the latest the npcs could stop. -1 uncalibrated. */
	int fewestTicks() {
		int least = -1;
		for (int i = 0; i < this.states.size(); i++) {
			int t = this.states.get(i).ticks;
			least = least < 0 ? t : Math.min(least, t);
		}
		return least;
	}

	/** The most ticks any answer has counted: the soonest they could. -1 uncalibrated. */
	int mostTicks() {
		int most = -1;
		for (int i = 0; i < this.states.size(); i++) {
			most = Math.max(most, this.states.get(i).ticks);
		}
		return most;
	}

	/** Whether every answer agrees the npcs have stopped: ten minutes counted in each. */
	boolean expired() {
		return this.calibrated() && this.fewestTicks() >= TOLERANCE_TICKS;
	}

	/** Every known tile across every answer, as x, z pairs - what the lines are drawn round. */
	List<int[]> centres() {
		List<int[]> out = new ArrayList<int[]>();
		for (int i = 0; i < this.states.size(); i++) {
			State s = this.states.get(i);
			addCentre(out, s.x0, s.z0);
			if (s.known1) {
				addCentre(out, s.x1, s.z1);
			}
		}
		return out;
	}

	private static void addCentre(List<int[]> out, int x, int z) {
		for (int i = 0; i < out.size(); i++) {
			if (out.get(i)[0] == x && out.get(i)[1] == z) {
				return;
			}
		}
		out.add(new int[] { x, z });
	}

	/** Whether a tile is inside the box round any of these centres. */
	static boolean inside(List<int[]> centres, int x, int z) {
		for (int i = 0; i < centres.size(); i++) {
			if (within(centres.get(i)[0], centres.get(i)[1], x, z)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The edges of the area, as unit segments on tile corners: x0, z0, x1, z1, in world tile-corner
	 * coordinates (the corner at x, z is the south-west corner of tile x, z). A segment is drawn
	 * where a tile inside the area meets one outside it - RuneLite's outline of the union of the
	 * boxes - within {@code reach} tiles of cx, cz, so a far edge is not walked for nothing.
	 */
	static List<int[]> edges(List<int[]> centres, int cx, int cz, int reach) {
		List<int[]> out = new ArrayList<int[]>();
		if (centres.isEmpty()) {
			return out;
		}
		for (int x = cx - reach; x <= cx + reach; x++) {
			for (int z = cz - reach; z <= cz + reach; z++) {
				if (!inside(centres, x, z)) {
					continue;
				}
				if (!inside(centres, x - 1, z)) {
					out.add(new int[] { x, z, x, z + 1 });
				}
				if (!inside(centres, x + 1, z)) {
					out.add(new int[] { x + 1, z, x + 1, z + 1 });
				}
				if (!inside(centres, x, z - 1)) {
					out.add(new int[] { x, z, x + 1, z });
				}
				if (!inside(centres, x, z + 1)) {
					out.add(new int[] { x, z + 1, x + 1, z + 1 });
				}
			}
		}
		return out;
	}

	/** Every answer and the last tile, as one line for the plugin's data file. */
	String save() {
		StringBuilder out = new StringBuilder();
		out.append(this.hasLast ? 1 : 0).append(';').append(this.lastX).append(';').append(this.lastZ);
		for (int i = 0; i < this.states.size(); i++) {
			out.append(';').append(this.states.get(i));
		}
		return out.toString();
	}

	/**
	 * Puts back what {@link #save} wrote, if the player is standing where it was saved - RuneLite's
	 * rule, and the engine's: the save keeps the tiles and the counter, and logging in where you
	 * left is not a move. Anywhere else (another computer played since) it starts blind. Returns
	 * whether it restored anything.
	 */
	boolean load(String line, int x, int z) {
		this.clear();
		if (line == null) {
			return false;
		}
		String[] parts = line.trim().split(";");
		try {
			if (parts.length < 3 || !"1".equals(parts[0]) || Integer.parseInt(parts[1]) != x
				|| Integer.parseInt(parts[2]) != z) {
				return false;
			}
			List<State> read = new ArrayList<State>();
			for (int i = 3; i < parts.length; i++) {
				String[] f = parts[i].split(",");
				if (f.length != 6) {
					return false;
				}
				int ticks = Integer.parseInt(f[5]);
				if (ticks < 0 || ticks > TOLERANCE_TICKS) {
					return false;
				}
				read.add(new State(Integer.parseInt(f[0]), Integer.parseInt(f[1]), "1".equals(f[2]),
					Integer.parseInt(f[3]), Integer.parseInt(f[4]), ticks));
			}
			if (read.isEmpty() || read.size() > MAX_STATES) {
				return false;
			}
			this.states.addAll(read);
			this.hasLast = true;
			this.lastX = x;
			this.lastZ = z;
			return true;
		} catch (NumberFormatException damaged) {
			this.clear();
			return false;
		}
	}
}
