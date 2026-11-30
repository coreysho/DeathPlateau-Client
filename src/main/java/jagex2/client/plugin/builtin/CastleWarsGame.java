package jagex2.client.plugin.builtin;

/**
 * Where you are in Castle Wars and what the server has told the client about the game.
 *
 * EVERYTHING HERE IS SENT, which is not true of most minigames. The game's own overlays (inter_215
 * for Saradomin, inter_218 for Zamorak, inter_221 in the waiting rooms) are drawn from three
 * transmitted varps, so this reads the same ones:
 *   castlewars_zamorak   377, transmit=yes (scripts/_unpack/377/all.varp:729-731)
 *   castlewars_saradomin 378, transmit=yes (all.varp:733-735)
 *   castlewars_timer     380, transmit=yes (all.varp:740-742)
 * The score of each side is bits 24-31 of its varp and the state of its flag bits 21-22
 * (all.varbit castlewars_*_score and castlewars_*_flag), both written for every player in a game on
 * each of the judge's ticks (castlewars_controller.rs2:91-101).
 *
 * The team is NOT sent: %castlewars_team (376) is a perm varp with no transmit. It does not have to
 * be. Going into a waiting room puts that team's hooded cloak in your back slot
 * (castlewars.rs2:312-322), and neither cloak can be taken off inside (player/scripts/equip.rs2:164).
 *
 * Your own captures and kills are bits of castlewars_main (379), which the server sends since
 * content #174 (transmit=yes); those two lines appear only on a server that sends it, so an older
 * one, which does not, still gets the rest of the box.
 */
final class CastleWarsGame {

	static final int VARP_ZAMORAK = 377;
	static final int VARP_SARADOMIN = 378;
	static final int VARP_MAIN = 379;
	static final int VARP_TIMER = 380;

	/** castlewars_*_score: bits 24-31. castlewars_*_flag: bits 21-22 (0 safe, 1 taken, 2 dropped). */
	static final int SCORE_SHIFT = 24;
	static final int SCORE_MASK = 0xFF;
	static final int FLAG_SHIFT = 21;
	static final int FLAG_MASK = 0x3;

	/** castlewars_kills: castlewars_main bits 10-20. castlewars_caps: bits 21-31. */
	static final int KILLS_SHIFT = 10;
	static final int CAPS_SHIFT = 21;
	static final int ELEVEN_BITS = 0x7FF;

	/** The waiting rooms' cloaks, pack/obj.pack: castlewars_cloak_saradomin and _zamorak. */
	static final int CLOAK_SARADOMIN = 4041;
	static final int CLOAK_ZAMORAK = 4042;

	/** ^castlewars_team_saradomin and ^castlewars_team_zamorak, castlewars.constant. */
	static final int TEAM_NONE = -1;
	static final int SARADOMIN = 0;
	static final int ZAMORAK = 1;

	static final int OUTSIDE = 0;
	static final int WAITING = 1;
	static final int GAME = 2;

	/**
	 * The squares, from ~in_castlewars_game and ~in_castlewars_waitingroom (castlewars.rs2:284-300).
	 * The arena is 0_37_48 on every level; under it, 0_37_148 is the tunnels with a waiting room in
	 * two of its corners: 0_0..25_25 is Saradomin's and 40_40..63_63 is Zamorak's.
	 */
	static final int ARENA_X = 37 * 64;
	static final int ARENA_Z = 48 * 64;
	static final int UNDER_Z = 148 * 64;

	/** A minute of the timer varp in game ticks: the judge's timer=5 (castlewars.npc) times 20. */
	static final int TICKS_PER_MINUTE = 100;

	int place = OUTSIDE;
	int team = TEAM_NONE;
	/** The timer varp as last read: minutes, in the sense the game's own overlay prints them. */
	int timer;
	/** Ticks to go, once a minute has been seen to turn over; -1 until then. */
	int timerTicks = -1;
	private int lastTimer = -1;
	private int lastPlace = OUTSIDE;

	/** The score and flags of each side, SARADOMIN and ZAMORAK. */
	final int[] score = new int[2];
	final int[] flag = new int[2];

	/** Your own captures and kills, or -1 when the server does not send castlewars_main. */
	int caps = -1;
	int kills = -1;

	/** Which of the three you are standing in. */
	static int place(int x, int z) {
		int dx = x - ARENA_X;
		if (dx < 0 || dx > 63) {
			return OUTSIDE;
		}
		int dz = z - ARENA_Z;
		if (dz >= 0 && dz <= 63) {
			return GAME;
		}
		dz = z - UNDER_Z;
		if (dz < 0 || dz > 63) {
			return OUTSIDE;
		}
		return roomTeam(x, z) != TEAM_NONE ? WAITING : GAME;
	}

	/** Whose waiting room a tile is in, or TEAM_NONE. */
	static int roomTeam(int x, int z) {
		int dx = x - ARENA_X;
		int dz = z - UNDER_Z;
		if (dx >= 0 && dx <= 25 && dz >= 0 && dz <= 25) {
			return SARADOMIN;
		}
		if (dx >= 40 && dx <= 63 && dz >= 40 && dz <= 63) {
			return ZAMORAK;
		}
		return TEAM_NONE;
	}

	/** The team a worn cloak says, or TEAM_NONE. */
	static int cloakTeam(int saradominCloaks, int zamorakCloaks) {
		if (saradominCloaks > 0) {
			return SARADOMIN;
		}
		return zamorakCloaks > 0 ? ZAMORAK : TEAM_NONE;
	}

	/**
	 * One game tick. Answers true on the tick a game you were waiting for starts: the tick you go
	 * from a waiting room into the arena (~castlewars_start_tele, castlewars_controller.rs2:145).
	 *
	 * @param main castlewars_main's value, or -1 when the server has not sent it
	 */
	boolean tick(int x, int z, int cloakTeam, int zamorakVarp, int saradominVarp, int timerVarp, int main) {
		this.place = place(x, z);
		this.team = cloakTeam != TEAM_NONE ? cloakTeam : roomTeam(x, z);
		this.score[SARADOMIN] = (saradominVarp >>> SCORE_SHIFT) & SCORE_MASK;
		this.score[ZAMORAK] = (zamorakVarp >>> SCORE_SHIFT) & SCORE_MASK;
		this.flag[SARADOMIN] = (saradominVarp >>> FLAG_SHIFT) & FLAG_MASK;
		this.flag[ZAMORAK] = (zamorakVarp >>> FLAG_SHIFT) & FLAG_MASK;
		this.caps = main < 0 ? -1 : (main >>> CAPS_SHIFT) & ELEVEN_BITS;
		this.kills = main < 0 ? -1 : (main >>> KILLS_SHIFT) & ELEVEN_BITS;

		boolean started = this.lastPlace == WAITING && this.place == GAME;
		this.clock(timerVarp, this.place != this.lastPlace);
		this.lastPlace = this.place;
		return started;
	}

	/**
	 * The timer varp counts whole minutes, and the moment it goes down by one is the moment a
	 * minute ended: the judge writes it from %npc_int, 20 of its ticks to the minute, as
	 * sub(25, divide(%npc_int, 20)) in a game and sub(5 or 30, ...) in a waiting room
	 * (castlewars_controller.rs2:101, castlewars_timer.rs2:14-17). So it is exact to the tick from
	 * the first minute that turns over in front of you, and "N min" until then.
	 */
	private void clock(int value, boolean moved) {
		if (moved) {
			this.lastTimer = -1;
			this.timerTicks = -1;
		}
		if (this.lastTimer >= 0 && value == this.lastTimer - 1) {
			this.timerTicks = value * TICKS_PER_MINUTE;
		} else if (value != this.lastTimer) {
			this.timerTicks = -1;
		} else if (this.timerTicks > 0) {
			this.timerTicks--;
		}
		// Never further on than the server's own minute: a late varp leaves the clock at its
		// last second rather than counting into a minute the server has not reached.
		if (this.timerTicks >= 0 && value > 0) {
			this.timerTicks = Math.max(this.timerTicks, (value - 1) * TICKS_PER_MINUTE + 1);
		}
		this.timer = value;
		this.lastTimer = value;
	}

	/** "12:34" once synced, "13 min" before. */
	String timeText() {
		if (this.timerTicks < 0) {
			return this.timer + " min";
		}
		int seconds = this.timerTicks * 6 / 10;
		int s = seconds % 60;
		return seconds / 60 + ":" + (s < 10 ? "0" : "") + s;
	}

	static String teamName(int team) {
		return team == SARADOMIN ? "Saradomin" : team == ZAMORAK ? "Zamorak" : "not known";
	}

	/** inter_215/218's three flag words (com_4/5, com_18-21). */
	static String flagText(int state) {
		return state == 1 ? "taken" : state == 2 ? "dropped" : "safe";
	}
}
