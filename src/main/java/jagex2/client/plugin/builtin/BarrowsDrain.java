package jagex2.client.plugin.builtin;

/**
 * When the Barrows prayer drain will next land, counted from what the client can see.
 *
 * THE SERVER'S TIMER, AND WHAT STARTS IT. [timer,barrows_prayer_drain] (barrows_combat.rs2) is set
 * by ~barrows_drain_start in exactly two places - the dig that drops you into a crypt, and the
 * passage from a crypt down into the tunnels - and fires every ^barrows_drain_interval ticks after
 * that for as long as you are underground. Both of those are a teleport the client sees: the player
 * appears in a crypt, or moves from a crypt to the tunnels. So a move like that is when this starts
 * counting, on the tick the move arrives, which is the tick the server set its timer.
 *
 * WHAT CAN MAKE IT DRIFT, and the fix. A normal timer waits while the player is busy (Engine-TS
 * Player.processTimers: canAccess), so a drain can land a tick or two late. Every drain that
 * lands says so in chat (BarrowsData.DRAIN_MESSAGE) and the count starts again from that tick -
 * which is also exactly what the server does, since a fired timer restarts from the tick it fired.
 * With no prayer left the drain says nothing; it still fires, and the count runs on regardless.
 *
 * WHAT IS NOT KNOWN IS SAID. The timer is not saved across a logout and nothing in the content
 * starts it again at login, so a player who logs in already underground has no drain at all
 * until they next dig or take the passage. The first place this sees the player is therefore
 * never taken as an arrival - it waits for a move it watched happen, or a drain it was told about.
 */
final class BarrowsDrain {

	static final int UNSEEN = -1;
	static final int NOWHERE = 0;
	static final int CRYPT = 1;
	static final int TUNNEL = 2;

	private int where = UNSEEN;

	/** The tick the server's timer was last set or fired on, or -1 when that is not known. */
	private int anchor = -1;

	/** Where the player is this tick: NOWHERE, CRYPT or TUNNEL. */
	void tick(int tick, int now) {
		if (now == NOWHERE) {
			// Left - climbed out, teleported, died. The server clears its timer on the next fire.
			this.anchor = -1;
		} else if (this.where != UNSEEN && now != this.where) {
			// Surface to crypt is the dig; crypt to tunnel is the passage. Both set the timer.
			this.anchor = tick;
		}
		this.where = now;
	}

	/** The drain landed this tick: the chat line said so. */
	void drained(int tick) {
		if (this.where == CRYPT || this.where == TUNNEL) {
			this.anchor = tick;
		}
	}

	/** Forget where the player was: a login, after which nothing underground is running. */
	void reset() {
		this.where = UNSEEN;
		this.anchor = -1;
	}

	/** Ticks until the next drain, 1..interval, or -1 when no drain is known to be coming. */
	int ticksLeft(int tick) {
		if (this.anchor < 0) {
			return -1;
		}
		int since = Math.max(0, tick - this.anchor);
		return BarrowsData.DRAIN_INTERVAL - since % BarrowsData.DRAIN_INTERVAL;
	}
}
