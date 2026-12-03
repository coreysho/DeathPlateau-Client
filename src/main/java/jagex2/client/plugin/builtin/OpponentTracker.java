package jagex2.client.plugin.builtin;

import jagex2.client.plugin.Actor;

/**
 * Who you are fighting, and how hurt it is: the rules behind Opponent information, with no client
 * under them. The plugin hands this the world once a tick through {@link World}; OpponentTest
 * hands it a world of its own and a clock of its own.
 *
 * WHO COUNTS AS YOUR OPPONENT. RuneLite's rule, said in this client's terms:
 *
 *   1. Whatever your own player is facing. The server keeps FACE_ENTITY on the thing you are
 *      interacting with (Engine-TS PathingEntity.setFaceEntity follows the interaction's
 *      target), so attacking an npc or a player points it there. But so does talking to a
 *      banker, or following a friend, so it only counts once that thing's health bar is up -
 *      once something has hit it in the last six seconds - which is also RuneLite's test: its
 *      overlay waits for a health bar before it draws a name. One that is already your opponent
 *      stays it while you face it, so a slow weapon's gap between hits does not drop it.
 *   2. Failing that, the thing that is hitting you. With auto retaliate off you face nothing,
 *      but the npc or player attacking you faces you, and your own health bar is up because it
 *      just hit you. The nearest one facing you that has a combat level is the one taken; a
 *      shopkeeper looking your way while a goblin hits you is not.
 *
 * WHEN IT GOES. Five seconds after it stopped being your opponent - you walked off, or it died -
 * as RuneLite's WAIT. A dead one stops counting as fought the tick its health bar reads zero, so
 * the box shows the killing blow and then leaves. An npc that despawns is remembered as it last
 * looked for those five seconds; nothing new is read from the slot it left, which the client
 * may already have given to a different npc.
 */
final class OpponentTracker {

	/** RuneLite's OpponentInfoPlugin.WAIT: how long the box stays after the fight. */
	static final long WAIT = 5000;

	/** A FACE_ENTITY value: an npc's index below this, a player's slot plus this above it. */
	static final int PLAYER_BASE = 32768;

	/** The most a hit mask byte can say. At or under it the two health bytes are the real numbers. */
	static final int BYTE_MAX = 255;

	/** What the tracker asks of the world, once a tick. PluginContext in the game. */
	interface World {

		/** The number that names you (your slot plus 32768), or -1 when not logged in. */
		int localEntity();

		/** Whom an entity faces, as a FACE_ENTITY value, or -1. */
		int interacting(int entity);

		/** The actor an entity is, or null for nobody in view. */
		Actor actor(int entity);

		/** Every npc and player facing you, nearest first. */
		int[] facingYou();

		/** Whether an entity's health bar is up: something hit it in the last six seconds. */
		boolean inCombat(int entity);
	}

	/** Your opponent as a FACE_ENTITY value, or -1 for none. */
	int entity = -1;

	/** How your opponent looked the last tick it was in view. Null for none. */
	Actor actor;

	/** Whom your opponent is facing, as a FACE_ENTITY value, or -1. */
	int target = -1;

	/** That one's name, or null when it faces nobody in view. */
	String targetName;

	/** Whether the one it faces is you. */
	boolean targetIsYou;

	/** When it was last your opponent and alive, in the clock's milliseconds. */
	long lastActive;

	void reset() {
		this.entity = -1;
		this.actor = null;
		this.target = -1;
		this.targetName = null;
		this.targetIsYou = false;
		this.lastActive = 0;
	}

	/** Your opponent as it last looked, or null when there is none or the five seconds are up. */
	Actor opponent(long now) {
		return this.actor != null && now - this.lastActive <= WAIT ? this.actor : null;
	}

	/** One tick: who you are fighting now, and how it looks. */
	void tick(World world, long now) {
		int me = world.localEntity();
		if (me < 0) {
			this.reset();
			return;
		}
		int chosen = this.choose(world, me);
		Actor seen = chosen >= 0 ? world.actor(chosen) : null;
		if (seen != null) {
			boolean fresh = chosen != this.entity || !same(seen, this.actor);
			this.entity = chosen;
			this.actor = seen;
			// A dead one is not fought, so its clock is left to run out: the box shows the blow
			// that killed it and goes five seconds later. A new opponent that is already dead -
			// you face what someone else just killed - starts the clock so it is shown at all.
			if (!dead(seen) || fresh) {
				this.lastActive = now;
			}
		} else if (this.entity >= 0) {
			// Nobody new. Keep the one there was, and keep its picture current while it is still
			// in view and still the same npc; the clock is not touched, so it goes in five seconds.
			Actor still = world.actor(this.entity);
			if (still != null && same(still, this.actor)) {
				this.actor = still;
			} else {
				// Gone from view, or the slot now holds somebody else: stop reading the slot.
				this.entity = -1;
			}
		}
		if (this.actor != null && now - this.lastActive > WAIT) {
			this.reset();
			return;
		}
		this.readTarget(world, me);
	}

	/** Who you are fighting this tick, as a FACE_ENTITY value, or -1. See the class comment. */
	int choose(World world, int me) {
		int faced = world.interacting(me);
		if (faced >= 0 && faced != me) {
			Actor actor = world.actor(faced);
			if (actor != null && (world.inCombat(faced) || (faced == this.entity && same(actor, this.actor)))) {
				return faced;
			}
		}
		if (world.inCombat(me)) {
			int[] facing = world.facingYou();
			for (int i = 0; facing != null && i < facing.length; i++) {
				Actor actor = world.actor(facing[i]);
				if (actor != null && !actor.self && (!actor.isNpc() || actor.combatLevel > 0) && !dead(actor)) {
					return facing[i];
				}
			}
		}
		return -1;
	}

	/** Whom your opponent is fighting, for RuneLite's "opponent's opponent". */
	private void readTarget(World world, int me) {
		this.target = -1;
		this.targetName = null;
		this.targetIsYou = false;
		if (this.entity < 0) {
			return;
		}
		int target = world.interacting(this.entity);
		Actor who = target >= 0 ? world.actor(target) : null;
		if (who == null) {
			return;
		}
		this.target = target;
		this.targetName = who.name;
		this.targetIsYou = target == me;
	}

	/** Whether two snapshots are the same npc (by id) or the same player (by name). */
	static boolean same(Actor a, Actor b) {
		if (a == null || b == null || a.isNpc() != b.isNpc()) {
			return false;
		}
		return a.isNpc() ? a.npcId == b.npcId : a.name.equals(b.name);
	}

	/** Whether its last health bar read zero. Something never hit is never dead here. */
	static boolean dead(Actor a) {
		return a != null && a.maxHealth > 0 && a.health <= 0;
	}

	// ---------------------------------------------------------------- health

	/**
	 * Current and most hitpoints, as {current, max}, or null when only the fraction is known.
	 *
	 * THE HIT MASK'S TWO BYTES ARE EXACT UP TO 255. Above that the engine scales the pair into a
	 * byte (Engine-TS World.ts: barMax = 255, barHp = ceil(hp * 255 / max)), so a bar that says
	 * 255 is either an npc with exactly 255 or a scaled one, and only the content's own number
	 * (NpcHitpoints) can say which. A scaled reading is turned back into hitpoints by taking the
	 * middle of the hitpoints that would have been sent as it, which for 500 is never more than
	 * one out; a full bar is read as the full figure, which is exact for a boss nothing has hurt
	 * and at most a byte's step high for one that has been scratched.
	 *
	 * @param health   the bar's current byte, -1 for never hit
	 * @param maxHealth the bar's most byte, -1 for never hit
	 * @param tableMax the content's hitpoints for the npc, -1 for none
	 */
	static int[] hitpoints(int health, int maxHealth, int tableMax) {
		if (maxHealth <= 0 || health < 0) {
			return null;
		}
		if (maxHealth < BYTE_MAX) {
			return new int[] { Math.min(health, maxHealth), maxHealth };
		}
		// A bar of 255. The content says which kind it is.
		if (tableMax == BYTE_MAX) {
			return new int[] { Math.min(health, maxHealth), maxHealth };
		}
		if (tableMax <= BYTE_MAX) {
			// No number, or one that cannot be scaled into 255: only the fraction is known.
			return null;
		}
		if (health <= 0) {
			return new int[] { 0, tableMax };
		}
		int ratio = Math.min(health, BYTE_MAX);
		if (ratio == BYTE_MAX) {
			// A full bar is read as full. It is also what a boss nothing has hurt yet sends, and
			// "500/500" is the truth for that boss where the middle of the byte would say 499.
			return new int[] { tableMax, tableMax };
		}
		// ceil(hp * 255 / max) == ratio for every hp in (lo - 1, hi].
		long lo = (long) (ratio - 1) * tableMax / BYTE_MAX + 1;
		long hi = (long) ratio * tableMax / BYTE_MAX;
		if (hi > tableMax) {
			hi = tableMax;
		}
		if (lo > hi) {
			lo = hi;
		}
		return new int[] { (int) ((lo + hi + 1) / 2), tableMax };
	}

	/** How full the bar is, 0 to 1, or -1 when the npc has never been hit in view. */
	static double fraction(int health, int maxHealth, int tableMax) {
		int[] exact = hitpoints(health, maxHealth, tableMax);
		if (exact != null) {
			return exact[1] <= 0 ? 0 : Math.max(0, Math.min(1, exact[0] / (double) exact[1]));
		}
		if (maxHealth <= 0 || health < 0) {
			return -1;
		}
		return Math.max(0, Math.min(1, health / (double) maxHealth));
	}

	/**
	 * What is written on the bar, in one of OpponentInfoPlugin's three styles, or null for an npc
	 * never hit in view. A reading that is only a fraction is a percentage whatever the style says,
	 * because a number made up out of it would be a guess.
	 */
	static String healthText(int health, int maxHealth, int tableMax, String style) {
		int[] exact = hitpoints(health, maxHealth, tableMax);
		if (exact == null) {
			if (maxHealth <= 0 || health < 0) {
				return null;
			}
			return percent(Math.min(health, maxHealth), maxHealth);
		}
		String numbers = exact[0] + "/" + exact[1];
		if (OpponentInfoPlugin.STYLE_PERCENTAGE.equals(style)) {
			return percent(exact[0], exact[1]);
		}
		if (OpponentInfoPlugin.STYLE_BOTH.equals(style)) {
			return numbers + " (" + percent(exact[0], exact[1]) + ")";
		}
		return numbers;
	}

	/**
	 * RuneLite's percentage, to one decimal place: "38.7%". Worked in tenths with integers rather
	 * than through a format, whose decimal point would be a comma on a German player's machine.
	 */
	static String percent(int current, int max) {
		if (max <= 0) {
			return "0.0%";
		}
		long tenths = ((long) Math.max(0, current) * 1000 + max / 2) / max;
		return (tenths / 10) + "." + (tenths % 10) + "%";
	}
}
