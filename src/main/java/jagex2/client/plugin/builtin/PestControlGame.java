package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

/**
 * What a Pest Control game looks like from the client: which portals are standing, how hurt each
 * one is, how long is left, and how the Void Knight is doing.
 *
 * NO CLIENT UNDER IT. The plugin hands it the npcs it can see and the chat lines it hears, once
 * a tick, and PestControlTest hands it the same things by hand.
 *
 * THIS SERVER'S GAME IS SOLO, AND IT IS NOT RUNELITE'S. Everything below is read out of
 * DeathPlateau-Content's minigames/game_pest, and it differs from Old School's team game in the
 * ways that decide what a plugin can show:
 *
 *   - NO SHIELDS. The four portals are pest_portal_1_active .. _4_active and nothing else
 *     (configs/pest_solo.enum:32-35); there is no shielded form and no "portal shield has
 *     dropped" message anywhere in the content. Every standing portal can be attacked from the
 *     first tick, so the only two states are standing and destroyed.
 *   - NO LANDER QUEUE. The squire sends one player down at once (pest_outpost.rs2:57/80 ->
 *     ~pest_solo_start), so there is no position in a queue to show.
 *   - NO GAME INTERFACE. The clock and the knight's hitpoints are %pest_solo_ticks and
 *     %pest_solo_knight_hp, scope=temp and NOT transmit=yes (configs/pest_solo.varp:12-18), so
 *     the client is never sent either. The time left is therefore COUNTED here from the moment
 *     the lander puts you down, and the knight is described only by the two lines the game says
 *     about him.
 *
 * HOW A GAME IS FOUND. The island is an instance, so its world coordinates change from game to
 * game - but every portal and the knight stand at a fixed place inside it (configs/
 * pest_solo.constant:194-208), so the first one seen says where the island's corner is, and the
 * game lasts while the player stands on that 64x64 square. Finishing, losing, dying and logging
 * out all teleport the player off it (pest_solo.rs2:330), which is the end.
 */
final class PestControlGame {

	/** pest_portal_1_active .. _4_active (pack/npc.pack:3778-3781), in pest_solo.enum's index order. */
	static final int[] PORTAL_ID = { 3777, 3778, 3779, 3780 };

	/** Where each stands, by the comments on pest_solo.enum:20-23 and the frames they sit in. */
	static final String[] PORTAL_NAME = { "West", "East", "South-east", "South-west" };

	/**
	 * Each portal's south-west tile inside the island (pest_solo.constant:194-200: _w 4,31, _e
	 * 56,28, _se 45,10, _sw 21,9), in the same order. npc_add places a 3x3 portal by that tile.
	 */
	static final int[][] PORTAL_AT = { { 4, 31 }, { 56, 28 }, { 45, 10 }, { 21, 9 } };

	/** pest_voidknight_control1 (pack/npc.pack:3783), the one the game spawns. */
	static final int KNIGHT_ID = 3782;

	/** ^pest_solo_knight_coord, 0_41_40_32_32 (pest_solo.constant:208). */
	static final int[] KNIGHT_AT = { 32, 32 };

	/** The island is the whole of m41_40 copied into the instance (pest_solo.constant:149-150). */
	static final int ISLAND = 64;

	/** ^pest_solo_ticks (pest_solo.constant:244): eight minutes. */
	static final int GAME_TICKS = 800;

	/**
	 * How many ticks after a teleport the game may first be seen and still have its clock read.
	 * The lander's teleport and the npcs arrive in the same tick (~pest_solo_start), so this is
	 * slack for a late packet, not a window anybody waits through.
	 */
	static final int START_SLACK = 3;

	/** A move this far in one tick is a teleport, not a step. Running is two tiles. */
	static final int TELEPORT_TILES = 8;

	/** pest_solo.rs2:153 and :157, without their colour tags. */
	static final String WOUNDED = "The Void Knight is wounded.";
	static final String BADLY_WOUNDED = "The Void Knight is badly wounded!";

	static final int KNIGHT_ABOVE_HALF = 0;
	static final int KNIGHT_WOUNDED = 1;
	static final int KNIGHT_BADLY_WOUNDED = 2;

	/** One npc the client can see this tick. Coordinates are world tiles, south-west corner. */
	static final class Seen {

		final int npcId;
		final int x;
		final int z;
		final int health;
		final int maxHealth;

		Seen(int npcId, int x, int z, int health, int maxHealth) {
			this.npcId = npcId;
			this.x = x;
			this.z = z;
			this.health = health;
			this.maxHealth = maxHealth;
		}
	}

	boolean inGame;

	/** The island's south-west corner, in world tiles, while inGame. */
	int baseX;
	int baseZ;

	/** Ticks since the game was found. */
	int ticks;

	/** Whether the game was seen from its first tick, so the clock and the unseen portals are known. */
	boolean fromStart;

	/** Per portal: last health and the most it can have, -1 until a hitsplat says. */
	final int[] health = new int[4];
	final int[] maxHealth = new int[4];
	final boolean[] destroyed = new boolean[4];
	final boolean[] everSeen = new boolean[4];
	final boolean[] inView = new boolean[4];

	/** Where each portal was seen, world tiles, for the overlay. */
	final int[] seenX = new int[4];
	final int[] seenZ = new int[4];

	int knight = KNIGHT_ABOVE_HALF;

	/** The player's tile last tick, and ticks since they last moved like a teleport. */
	private boolean hadLast;
	private int lastX;
	private int lastZ;
	private int sinceTeleport = Integer.MAX_VALUE;

	/** Which portal an npc id is, or -1. */
	static int portalIndex(int npcId) {
		for (int i = 0; i < PORTAL_ID.length; i++) {
			if (PORTAL_ID[i] == npcId) {
				return i;
			}
		}
		return -1;
	}

	/** One game tick: the npcs in view and where the player stands, in world tiles. */
	void tick(List<Seen> npcs, int playerX, int playerZ) {
		if (this.hadLast && (Math.abs(playerX - this.lastX) >= TELEPORT_TILES
			|| Math.abs(playerZ - this.lastZ) >= TELEPORT_TILES)) {
			this.sinceTeleport = 0;
		} else if (this.sinceTeleport != Integer.MAX_VALUE) {
			this.sinceTeleport++;
		}
		this.hadLast = true;
		this.lastX = playerX;
		this.lastZ = playerZ;

		if (this.inGame) {
			if (this.onIsland(playerX, playerZ)) {
				this.ticks++;
			} else {
				this.end();
			}
		}
		if (!this.inGame) {
			this.find(npcs, playerX, playerZ);
			if (!this.inGame) {
				return;
			}
		}
		for (int i = 0; i < 4; i++) {
			this.inView[i] = false;
		}
		for (Seen seen : npcs) {
			int i = portalIndex(seen.npcId);
			if (i < 0 || !this.onIsland(seen.x, seen.z)) {
				continue;
			}
			this.inView[i] = true;
			this.everSeen[i] = true;
			this.seenX[i] = seen.x;
			this.seenZ[i] = seen.z;
			if (seen.maxHealth > 0 && seen.health >= 0) {
				this.health[i] = seen.health;
				this.maxHealth[i] = seen.maxHealth;
				// A portal's last hitsplat reads 0 and it plays its death; nothing else in the
				// game takes one down, and the player is always close enough to see it happen.
				if (seen.health == 0) {
					this.destroyed[i] = true;
				}
			}
		}
	}

	/** A chat line from the game. */
	void chat(String message) {
		if (!this.inGame || message == null) {
			return;
		}
		String plain = stripTags(message).trim();
		if (plain.equals(BADLY_WOUNDED)) {
			this.knight = KNIGHT_BADLY_WOUNDED;
		} else if (plain.equals(WOUNDED) && this.knight < KNIGHT_WOUNDED) {
			this.knight = KNIGHT_WOUNDED;
		}
	}

	/** Look for the island around the player: a portal or the knight, and the player on it. */
	private void find(List<Seen> npcs, int playerX, int playerZ) {
		for (Seen seen : npcs) {
			int[] at = null;
			int i = portalIndex(seen.npcId);
			if (i >= 0) {
				at = PORTAL_AT[i];
			} else if (seen.npcId == KNIGHT_ID) {
				at = KNIGHT_AT;
			}
			if (at == null) {
				continue;
			}
			int bx = seen.x - at[0];
			int bz = seen.z - at[1];
			if (playerX < bx || playerZ < bz || playerX >= bx + ISLAND || playerZ >= bz + ISLAND) {
				continue;
			}
			this.start(bx, bz);
			return;
		}
	}

	private void start(int bx, int bz) {
		this.inGame = true;
		this.baseX = bx;
		this.baseZ = bz;
		// Seen from the lander's teleport: the clock is the content's, less the ticks since.
		this.fromStart = this.sinceTeleport <= START_SLACK;
		this.ticks = this.fromStart ? this.sinceTeleport : 0;
		this.knight = KNIGHT_ABOVE_HALF;
		for (int i = 0; i < 4; i++) {
			this.health[i] = -1;
			this.maxHealth[i] = -1;
			this.destroyed[i] = false;
			this.everSeen[i] = false;
			this.inView[i] = false;
		}
	}

	void end() {
		this.inGame = false;
		for (int i = 0; i < 4; i++) {
			this.inView[i] = false;
		}
	}

	boolean onIsland(int x, int z) {
		return x >= this.baseX && z >= this.baseZ && x < this.baseX + ISLAND && z < this.baseZ + ISLAND;
	}

	/** Ticks left on the game's clock, or -1 when the game was not seen from its start. */
	int ticksLeft() {
		return this.fromStart ? Math.max(0, GAME_TICKS - this.ticks) : -1;
	}

	/** Whether a portal is known to be standing: seen standing, or never seen in a game watched whole. */
	boolean standing(int i) {
		return !this.destroyed[i] && (this.everSeen[i] || this.fromStart);
	}

	/** Portals known to be standing, or -1 when one of them has never been seen mid-game. */
	int portalsLeft() {
		int n = 0;
		for (int i = 0; i < 4; i++) {
			if (!this.destroyed[i] && !this.everSeen[i] && !this.fromStart) {
				return -1;
			}
			if (this.standing(i)) {
				n++;
			}
		}
		return n;
	}

	/** One portal's state, as the panel says it. */
	String portalState(int i, boolean withHealth) {
		if (this.destroyed[i]) {
			return "destroyed";
		}
		if (!this.standing(i)) {
			return "not seen yet";
		}
		// Plain ATK until a hitsplat has said its health: one never hit in view is most likely
		// whole, but the client has not been told so and the panel does not say it.
		return withHealth && this.maxHealth[i] > 0 ? "ATK " + this.healthText(i) : "ATK";
	}

	/** "37/50", from the portal's last hitsplat. Only asked once there has been one. */
	String healthText(int i) {
		return this.health[i] + "/" + this.maxHealth[i];
	}

	/** The panel's lines, or none outside a game. */
	List<String> lines(boolean showTime, boolean showHealth) {
		List<String> lines = new ArrayList<String>();
		if (!this.inGame) {
			return lines;
		}
		if (showTime) {
			int left = this.ticksLeft();
			lines.add("Time left: " + (left < 0 ? "not known" : CannonPlugin.time(left)));
		}
		int left = this.portalsLeft();
		lines.add("Portals left: " + (left < 0 ? "?" : Integer.toString(left)) + " of 4");
		lines.add("Void Knight: " + knightText(this.knight));
		for (int i = 0; i < 4; i++) {
			lines.add(PORTAL_NAME[i] + ": " + this.portalState(i, showHealth));
		}
		return lines;
	}

	static String knightText(int knight) {
		return knight == KNIGHT_BADLY_WOUNDED ? "badly wounded"
			: knight == KNIGHT_WOUNDED ? "wounded" : "above half";
	}

	/** A message without its @col@ tags, which the content wraps both knight lines in. */
	static String stripTags(String message) {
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
		return out.toString();
	}
}
