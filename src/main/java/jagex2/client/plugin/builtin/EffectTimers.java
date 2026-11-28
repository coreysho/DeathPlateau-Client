package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Every timed effect the Timers plugin knows, and the rules for when each starts, is refreshed,
 * warns, runs out and survives a logout. No client under it: the plugin feeds it what the client
 * saw - a chat line, a graphic, an animation, a click, the tile you stand on - with the time, and
 * TimersTest does the same with a clock of its own.
 *
 * EVERY NUMBER HERE IS THE SERVER'S. Each kind cites the content line that starts the effect and
 * the one that sets its length (paths under DeathPlateau-Content/scripts), because a timer that is
 * a guess is worse than none: it says "safe" for the last minute of an antifire you no longer have.
 *
 * TIME IS WALL-CLOCK MILLISECONDS, one clock for everything. A game tick is {@link #TICK} of it.
 * Three effects are counted by the server in whole real minutes (home teleport in date_minutes,
 * the imbued heart and the God Wars altars in world_minute), and both of those count from the
 * same minute boundaries the client's own clock has - Engine-TS NumberOps DATE_MINUTES is
 * floor(now / 60000), ServerOps WORLD_MINUTE the same from 1 Jan 2025 - so the end of one is the
 * start of a minute, worked out exactly rather than as "about N minutes".
 */
final class EffectTimers {

	static final long TICK = 600;
	static final long MINUTE = 60000;

	/** What happens to a timer at logout. */
	static final int CLEAR = 0;   // the server forgets it (a temp varp, a queue)
	static final int PAUSE = 1;   // the server stores what is left and carries on after login
	static final int KEEP = 2;    // counted in real minutes, so it runs on while you are away

	/** How a second start of something already running is taken. */
	static final int REPLACE = 0; // the server assigns: a new sip starts the clock again
	static final int FLOOR = 1;   // the server keeps the longer of the two (min(%poison, -n))

	/**
	 * One kind of timer.
	 *
	 * {@code slot} is what two kinds share when the server keeps one effect for both: the five
	 * antipoisons are one counter (%poison), so drinking one replaces the box of another rather
	 * than adding a second; the freezes are one %frozen.
	 */
	static final class Kind {

		final String key;
		final String name;
		final String slot;
		/** The config switch this kind answers to, one of the GROUP_ names. */
		final String group;
		final long duration;
		final int logout;
		final int refresh;
		final int objIcon;
		final int componentIcon;

		Kind(String key, String name, String slot, String group, long duration, int logout,
				int refresh, int objIcon, int componentIcon) {
			this.key = key;
			this.name = name;
			this.slot = slot;
			this.group = group;
			this.duration = duration;
			this.logout = logout;
			this.refresh = refresh;
			this.objIcon = objIcon;
			this.componentIcon = componentIcon;
		}

		/** True for a box that is on until something ends it, with no countdown. */
		boolean indefinite() {
			return this.duration <= 0;
		}
	}

	// The config groups, one per RuneLite Timers switch that has something in this game.
	static final String GROUP_ANTIFIRE = "antifire";
	static final String GROUP_ANTIPOISON = "antipoison";
	static final String GROUP_CHARGE = "charge";
	static final String GROUP_VENGEANCE = "vengeance";
	static final String GROUP_VENGEANCE_ACTIVE = "vengeanceActive";
	static final String GROUP_FREEZE = "freeze";
	static final String GROUP_IMBUED_HEART = "imbuedHeart";
	static final String GROUP_HOME_TELEPORT = "homeTeleport";
	static final String GROUP_MAGIC_IMBUE = "magicImbue";
	static final String GROUP_SPELLBOOK_SWAP = "spellbookSwap";
	static final String GROUP_GOD_WARS_ALTAR = "godWarsAltar";
	static final String GROUP_PICKPOCKET = "pickpocket";
	static final String GROUP_DFS = "dfs";
	static final String GROUP_CANNON = "cannon";

	// ---- obj ids (DeathPlateau-Content/pack/obj.pack) and component ids (pack/interface.pack)
	static final int OBJ_ANTIFIRE = 2452;          // 4dose1antidragon
	static final int OBJ_ANTIPOISON = 2446;        // 4doseantipoison
	static final int OBJ_SUPERANTIPOISON = 2448;   // 4dose2antipoison
	static final int OBJ_ANTIDOTE_PP = 5952;       // antidote++4
	static final int OBJ_ANTIVENOM = 10660;        // antivenom4
	static final int OBJ_ANTIVENOM_PLUS = 10668;   // antivenom+4
	static final int OBJ_IMBUED_HEART = 8110;      // imbued_heart
	static final int OBJ_DFS = 11216;              // dragonfire_shield
	static final int OBJ_JADE_BOLTS_E = 8509;      // jade_bolts_e
	static final int OBJ_CANNON_BASE = 6;          // twpart1

	static final int COM_CHARGE = 1193;            // magic:charge
	static final int COM_BIND = 1572;              // magic:bind
	static final int COM_SNARE = 1582;             // magic:snare
	static final int COM_ENTANGLE = 1592;          // magic:entangle
	static final int COM_ICE_RUSH = 18958;         // ancient_magic:ice_rush
	static final int COM_ICE_BURST = 18968;        // ancient_magic:ice_burst
	static final int COM_ICE_BLITZ = 18978;        // ancient_magic:ice_blitz
	static final int COM_ICE_BARRAGE = 18988;      // ancient_magic:ice_barrage
	static final int COM_HOME_TELEPORT = 23217;    // magic:home_teleport
	static final int COM_MAGIC_IMBUE = 25674;      // lunar_magic:magic_imbue
	static final int COM_VENGEANCE = 25687;        // lunar_magic:vengeance
	static final int COM_SPELLBOOK_SWAP = 25689;   // lunar_magic:spellbook_swap

	/** The two antipoisons that say the same words when you drink them (see onMessage). */
	static final int[] ANTIPOISON_OBJS = { 2446, 175, 177, 179 };        // (4) (3) (2) (1)
	static final int[] SUPERANTIPOISON_OBJS = { 2448, 181, 183, 185 };   // (4) (3) (2) (1)

	/** The four God Wars altars' loc ids (pack/loc.pack). */
	static final int[] GWD_ALTARS = { 18695, 18696, 18697, 18807 };

	// ---- the kinds

	// player/scripts/consumption/effects/scripts/anti_fire.rs2:5 - %dragonresist = map_clock + 600,
	// an assignment. Stored as what is left at logout and added back at login (anti_fire.rs2:10-21,
	// login_logout/scripts/login.rs2:68), so it pauses.
	static final Kind ANTIFIRE = new Kind("antifire", "Antifire", "antifire", GROUP_ANTIFIRE,
		600 * TICK, PAUSE, REPLACE, OBJ_ANTIFIRE, -1);

	// The antipoisons set %poison to min(%poison, -n) (anti_poison.rs2:6,18,40,55,67) and the poison
	// timer, every 30 ticks (skill_combat/scripts/poison.rs2:85), counts it back up one at a time
	// (poison.rs2:33-35) - so the immunity is n * 30 ticks, and a weaker sip never shortens a
	// stronger one. %poison is perm and the timer restarts at login (poison.rs2:79, login.rs2:94):
	// paused. Death clears it (player/scripts/death.rs2:108).
	static final Kind ANTIPOISON = new Kind("antipoison", "Antipoison", "poison", GROUP_ANTIPOISON,
		5 * 30 * TICK, PAUSE, FLOOR, OBJ_ANTIPOISON, -1);
	static final Kind SUPERANTIPOISON = new Kind("superantipoison", "Superantipoison", "poison",
		GROUP_ANTIPOISON, 20 * 30 * TICK, PAUSE, FLOOR, OBJ_SUPERANTIPOISON, -1);
	// antivenom/configs/antivenom.constant: ^antidote_pp_poison_immunity = 40,
	// ^antivenom_poison_immunity = 40, ^antivenom_plus_poison_immunity = 50.
	static final Kind ANTIDOTE_PP = new Kind("antidotepp", "Antidote++", "poison", GROUP_ANTIPOISON,
		40 * 30 * TICK, PAUSE, FLOOR, OBJ_ANTIDOTE_PP, -1);
	static final Kind ANTIVENOM = new Kind("antivenom", "Anti-venom", "poison", GROUP_ANTIPOISON,
		40 * 30 * TICK, PAUSE, FLOOR, OBJ_ANTIVENOM, -1);
	static final Kind ANTIVENOM_PLUS = new Kind("antivenomplus", "Anti-venom+", "poison",
		GROUP_ANTIPOISON, 50 * 30 * TICK, PAUSE, FLOOR, OBJ_ANTIVENOM_PLUS, -1);

	// skill_magic/scripts/spells/charge.rs2:21-23,33 - 350, one off every 2 ticks: 700 ticks. Ends
	// with "Your magical charge fades away." (charge.rs2:35). Nothing restarts the timer at login,
	// so a charge does not tick down after a logout at all; the box goes, rather than claim a time.
	static final Kind CHARGE = new Kind("charge", "Charge", "charge", GROUP_CHARGE,
		700 * TICK, CLEAR, REPLACE, -1, COM_CHARGE);

	// skill_magic/scripts/lunar/vengeance.rs2:48-50 and configs/lunar.constant:3 - 50 ticks, on the
	// temp varp %vengeance_cooldown (configs/lunar.varp:22).
	static final Kind VENGEANCE = new Kind("vengeance", "Vengeance", "vengeance", GROUP_VENGEANCE,
		50 * TICK, CLEAR, REPLACE, -1, COM_VENGEANCE);

	// %vengeance is on until a hit rebounds it (vengeance.rs2:109-110,127-128) and is temp
	// (lunar.varp:15): no length at all, just on or off.
	static final Kind VENGEANCE_ACTIVE = new Kind("vengeanceactive", "Vengeance active",
		"vengeanceactive", GROUP_VENGEANCE_ACTIVE, 0, CLEAR, REPLACE, -1, COM_VENGEANCE);

	// The holds. skill_combat/configs/magic/magic_combat_spells.dbrow: freeze_time 8/16/24 for
	// Bind/Snare/Entangle (480, 498, 517) and 8/16/24/32 for the four ice spells (729-781). Ice Burst
	// lands ice_blitz_impact and Ice Blitz ice_burst_impact - the names are crossed in the dbrow and
	// it is the graphic that matters. The Zamorak godsword lands ice_barrage_impact for 32
	// (pvp/specs/scripts/pvp_godswords.rs2:103-104), a jade bolt (e) bolt_jade_effect for 8
	// (player/bolt_effects.rs2:167-169).
	static final Kind BIND = freeze("bind", "Bind", 8, COM_BIND, -1);
	static final Kind SNARE = freeze("snare", "Snare", 16, COM_SNARE, -1);
	static final Kind ENTANGLE = freeze("entangle", "Entangle", 24, COM_ENTANGLE, -1);
	static final Kind ICE_RUSH = freeze("icerush", "Ice rush", 8, COM_ICE_RUSH, -1);
	static final Kind ICE_BURST = freeze("iceburst", "Ice burst", 16, COM_ICE_BURST, -1);
	static final Kind ICE_BLITZ = freeze("iceblitz", "Ice blitz", 24, COM_ICE_BLITZ, -1);
	static final Kind ICE_BARRAGE = freeze("icebarrage", "Ice barrage", 32, COM_ICE_BARRAGE, -1);
	static final Kind JADE_BOLT = freeze("jadebolt", "Jade bolt", 8, -1, OBJ_JADE_BOLTS_E);

	private static Kind freeze(String key, String name, int ticks, int component, int obj) {
		return new Kind(key, name, "freeze", GROUP_FREEZE, ticks * TICK, CLEAR, REPLACE, obj, component);
	}

	// skill_slayer/scripts/superiors.rs2:157,166 - seven world_minutes after the last use.
	static final Kind IMBUED_HEART = new Kind("imbuedheart", "Imbued heart", "imbuedheart",
		GROUP_IMBUED_HEART, 7 * MINUTE, KEEP, REPLACE, OBJ_IMBUED_HEART, -1);

	// skill_magic/scripts/spells/home_teleport.rs2:76,126 and configs/home_teleport.constant -
	// fifteen date_minutes from the moment you arrive.
	static final Kind HOME_TELEPORT = new Kind("hometeleport", "Home teleport", "hometeleport",
		GROUP_HOME_TELEPORT, 15 * MINUTE, KEEP, REPLACE, -1, COM_HOME_TELEPORT);

	// skill_magic/scripts/lunar/lunar_imbue.rs2:35-37 and configs/lunar_skilling.constant:7 - 21
	// ticks; "Your Magic Imbue charge has ended." (lunar_imbue.rs2:43). Temp.
	static final Kind MAGIC_IMBUE = new Kind("magicimbue", "Magic imbue", "magicimbue",
		GROUP_MAGIC_IMBUE, 21 * TICK, CLEAR, REPLACE, -1, COM_MAGIC_IMBUE);

	// skill_magic/scripts/lunar/lunar_contact.rs2:116-117 and configs/lunar.constant:6 - 200 ticks or
	// the next spell, whichever is first: "Your spellbook returns to the Lunar spellbook." (:135).
	// Login hands the Lunar book back (the varp is perm so that it can), so a logout ends it.
	static final Kind SPELLBOOK_SWAP = new Kind("spellbookswap", "Spellbook swap", "spellbookswap",
		GROUP_SPELLBOOK_SWAP, 200 * TICK, CLEAR, REPLACE, -1, COM_SPELLBOOK_SWAP);

	// bosses/godwars/scripts/gwd_altars.rs2:26,35 and configs/gwd.constant:114 - ten world_minutes.
	static final Kind GOD_WARS_ALTAR = new Kind("godwarsaltar", "God Wars altar", "godwarsaltar",
		GROUP_GOD_WARS_ALTAR, 10 * MINUTE, KEEP, REPLACE, -1, -1);

	// skill_thieving/scripts/thieving.rs2:54-56 - stun_ticks from the npc's pickpocket row.
	static final Kind PICKPOCKET_STUN = new Kind("pickpocket", "Stunned", "pickpocket",
		GROUP_PICKPOCKET, 8 * TICK, CLEAR, REPLACE, -1, -1);

	// dragonfire_shield/scripts/dragonfire_shield.rs2:210,223 and configs/dragonfire_shield.constant:13
	// - 193 ticks, on a temp varp (configs/dragonfire_shield.varp:12-13).
	static final Kind DFS = new Kind("dfs", "Dragonfire shield", "dfs", GROUP_DFS,
		193 * TICK, CLEAR, REPLACE, OBJ_DFS, -1);

	// quests/quest_mcannon/scripts/cannon_setup.rs2:20,81-83 - the state and its ticks left come
	// in two varps; see onCannon. Its length is whatever the varp says.
	static final Kind CANNON = new Kind("cannon", "Cannon", "cannon", GROUP_CANNON,
		0, CLEAR, REPLACE, OBJ_CANNON_BASE, -1);

	static final Kind[] ALL = {
		ANTIFIRE, ANTIPOISON, SUPERANTIPOISON, ANTIDOTE_PP, ANTIVENOM, ANTIVENOM_PLUS, CHARGE,
		VENGEANCE, VENGEANCE_ACTIVE, BIND, SNARE, ENTANGLE, ICE_RUSH, ICE_BURST, ICE_BLITZ,
		ICE_BARRAGE, JADE_BOLT, IMBUED_HEART, HOME_TELEPORT, MAGIC_IMBUE, SPELLBOOK_SWAP,
		GOD_WARS_ALTAR, PICKPOCKET_STUN, DFS, CANNON
	};

	static Kind kind(String key) {
		for (int i = 0; i < ALL.length; i++) {
			if (ALL[i].key.equals(key)) {
				return ALL[i];
			}
		}
		return null;
	}

	// ---- the words (game messages, chat type 0)

	// player/configs/consumption/consume_messages.dbrow
	static final String DRINK_ANTIFIRE = "You drink some of your dragon potion.";            // :669
	static final String DRINK_ANTIPOISON = "You drink some of your antipoison potion.";      // :650
	static final String DRINK_ANTIDOTE_PP = "You drink some of your antidote potion.";       // :785
	static final String DRINK_ANTIVENOM = "You drink some of your antivenom potion.";        // :794
	static final String DRINK_ANTIVENOM_PLUS = "You drink some of your super antivenom potion."; // :803
	static final String CHARGE_START = "You feel charged with magic power.";        // charge.rs2:24
	static final String CHARGE_END = "Your magical charge fades away.";             // charge.rs2:35
	static final String VENGEANCE_GIVEN = "You have the power of vengeance!";       // vengeance.rs2:89
	static final String VENGEANCE_SAY = "Taste vengeance!";                         // vengeance.rs2:110,128
	static final String HEART_START = "Your imbued heart invigorates you, boosting your Magic."; // superiors.rs2:184
	static final String HEART_WAIT = "The heart is still drained of its power. Judging by how it feels, it will be ready in around "; // superiors.rs2:160,162
	static final String HOME_WAIT_ONE = "You need to wait another minute to cast this spell.";  // home_teleport.rs2:79
	static final String HOME_WAIT = "You need to wait another ";                                // home_teleport.rs2:81
	static final String IMBUE_START = "You are charged to combine runes!";          // lunar_imbue.rs2:36
	static final String IMBUE_END = "Your Magic Imbue charge has ended.";           // lunar_imbue.rs2:43
	static final String SWAP_START = "You swap to ";                                // lunar_contact.rs2:117
	static final String SWAP_START_TAIL = " for your next spell.";
	static final String SWAP_END = "Your spellbook returns to the Lunar spellbook."; // lunar_contact.rs2:135
	// skill_prayer/scripts/altar.rs2:7,12,15 - every outcome of praying, all after the altar's
	// minute has been taken (gwd_altars.rs2:35)
	static final String[] ALTAR_PRAYED = {
		"You recharge your prayer points.", "You boost your prayer points.",
		"You already have full prayer points.", "Your devotion is noticed."
	};
	static final String ALTAR_WAIT = "The altar is dormant. It will be ready again in around "; // gwd_altars.rs2:29,31
	static final String PICK_FAIL = "You fail to pick the ";                        // thieving.rs2:39
	static final String STUNNED = "You've been stunned!";                           // thieving.rs2:54
	static final String DIED = "Oh dear you are dead!";                             // death.rs2:64

	/**
	 * The pockets whose stun is 10 ticks rather than 8, as skill_thieving/configs/pickpocking/
	 * pickpocket.dbrow names them (:194, :297). Every other row there is 8; a pocket the table
	 * does not have - the Digsite workman, say - is a stun from somewhere else, and not timed.
	 */
	static final String[] STUN_POCKETS_10 = { "hero's pocket", "elf's pocket" };
	static final String[] STUN_POCKETS_8 = {
		"man's pocket", "woman's pocket", "farmer's pocket", "warrior's pocket", "rogue's pocket",
		"guard's pocket", "knight's pocket", "watchman's pocket", "paladin's pocket",
		"gnome's pocket", "H.A.M. member's pocket", "master farmer's pocket"
	};

	// ---- graphics (pack/spotanim.pack) and animations (pack/seq.pack)

	static final int GFX_ENTANGLE = 179;       // entangle_impact
	static final int GFX_SNARE = 180;          // snare_impact
	static final int GFX_BIND = 181;           // bind_impact
	static final int GFX_ICE_RUSH = 361;       // ice_rush_impact
	static final int GFX_ICE_BURST = 363;      // ice_blitz_impact, which Ice BURST lands
	static final int GFX_ICE_BLITZ = 367;      // ice_burst_impact, which Ice BLITZ lands
	static final int GFX_ICE_BARRAGE = 369;    // ice_barrage_impact (and the Zamorak godsword)
	static final int GFX_JADE = 721;           // bolt_jade_effect
	static final int GFX_HOME_TELEPORT = 714;  // hometele_5, the vortex that carries you off
	static final int GFX_VENGEANCE = 728;      // vengeance, on the caster
	static final int ANIM_DFS = 5604;          // seq_474_6696, the shield's blast

	/** After a hold ends, five ticks in which another cannot land (pvp_magic.rs2:249). */
	static final long FREEZE_IMMUNE = 5 * TICK;

	/** How long a click, a fail line or a teleport graphic waits for what confirms it. */
	static final long POTION_WINDOW = 10000;
	static final long ALTAR_WINDOW = 30000;
	static final long STUN_WINDOW = 5 * TICK;
	static final long HOME_WINDOW = 10 * TICK;

	/** A move this far in one tick, or to another plane, is a teleport rather than a step. */
	static final int TELEPORT_DISTANCE = 16;

	/** One running timer. */
	static final class Timer {

		final Kind kind;
		/** When it started, for the tooltip and the warning share. */
		long start;
		/** When it runs out; Long.MAX_VALUE for one with no end. */
		long end;
		/** How long this one runs - the kind's, or what the server said for this start. */
		long duration;
		/** Set while logged out on a PAUSE timer: what was left. */
		long paused = -1;
		/** Words for the tooltip's second line, such as the cannon's state. */
		String detail = "";

		Timer(Kind kind, long start, long end) {
			this.kind = kind;
			this.start = start;
			this.end = end;
			this.duration = end == Long.MAX_VALUE ? 0 : end - start;
		}

		long remaining(long now) {
			if (this.end == Long.MAX_VALUE) {
				return Long.MAX_VALUE;
			}
			return this.paused >= 0 ? this.paused : Math.max(0, this.end - now);
		}
	}

	/** By slot, in the order they started. */
	private final Map<String, Timer> running = new java.util.LinkedHashMap<String, Timer>();

	/** Each account's timers between a logout and its next login. */
	private final Map<String, List<Timer>> away = new HashMap<String, List<Timer>>();

	private String account = "";
	private boolean loggedIn;

	// What is waiting for confirmation.
	private int potionObj = -1;
	private long potionAt;
	private long altarAt = -1;
	private String pocket;
	private long pocketAt = -1;
	private long homeAt = -1;

	// Freeze: the tile it held you on, and when another may land.
	private int freezeX = -1;
	private int freezeZ = -1;
	private int freezeLevel = -1;
	private long freezeImmuneUntil;

	// Where you were last tick, for telling a teleport from a step.
	private int lastX = -1;
	private int lastZ = -1;
	private int lastLevel = -1;

	// The cannon's last varp reading, so only a change re-anchors the countdown.
	private int cannonState;
	private int cannonTicks = -1;

	// ------------------------------------------------------------------ inputs

	/** A game message - chat type 0, from the server. */
	void onMessage(String text, long now) {
		if (text == null) {
			return;
		}
		if (text.equals(DRINK_ANTIFIRE)) {
			this.start(ANTIFIRE, now);
		} else if (text.equals(DRINK_ANTIPOISON)) {
			// ANTIPOISON AND SUPERANTIPOISON SAY THE SAME THING (consume_messages.dbrow:640-650: one
			// row for both), and they are 90 seconds and 6 minutes. So which one it was comes from
			// the potion you clicked, which the plugin passes in via onPotionClicked.
			boolean superPotion = now - this.potionAt <= POTION_WINDOW && contains(SUPERANTIPOISON_OBJS, this.potionObj);
			this.start(superPotion ? SUPERANTIPOISON : ANTIPOISON, now);
			this.potionObj = -1;
		} else if (text.equals(DRINK_ANTIDOTE_PP)) {
			this.start(ANTIDOTE_PP, now);
		} else if (text.equals(DRINK_ANTIVENOM)) {
			this.start(ANTIVENOM, now);
		} else if (text.equals(DRINK_ANTIVENOM_PLUS)) {
			this.start(ANTIVENOM_PLUS, now);
		} else if (text.equals(CHARGE_START)) {
			this.start(CHARGE, now);
		} else if (text.equals(CHARGE_END)) {
			this.stop(CHARGE);
		} else if (text.equals(VENGEANCE_GIVEN)) {
			this.start(VENGEANCE_ACTIVE, now);
		} else if (text.equals(HEART_START)) {
			this.startAt(IMBUED_HEART, now, minuteEnd(now, 7));
		} else if (text.startsWith(HEART_WAIT)) {
			this.waitMessage(IMBUED_HEART, now, minutesIn(text.substring(HEART_WAIT.length())));
		} else if (text.equals(HOME_WAIT_ONE)) {
			this.waitMessage(HOME_TELEPORT, now, 1);
		} else if (text.startsWith(HOME_WAIT) && text.endsWith(" minutes to cast this spell.")) {
			this.waitMessage(HOME_TELEPORT, now, minutesIn(text.substring(HOME_WAIT.length())));
		} else if (text.equals(IMBUE_START)) {
			this.start(MAGIC_IMBUE, now);
		} else if (text.equals(IMBUE_END)) {
			this.stop(MAGIC_IMBUE);
		} else if (text.startsWith(SWAP_START) && text.endsWith(SWAP_START_TAIL)) {
			this.start(SPELLBOOK_SWAP, now);
		} else if (text.equals(SWAP_END)) {
			this.stop(SPELLBOOK_SWAP);
		} else if (indexOf(ALTAR_PRAYED, text) >= 0) {
			// The ordinary altars say the same words. Only a God Wars altar just clicked counts.
			if (this.altarAt >= 0 && now - this.altarAt <= ALTAR_WINDOW) {
				this.startAt(GOD_WARS_ALTAR, now, minuteEnd(now, 10));
				this.altarAt = -1;
			}
		} else if (text.startsWith(ALTAR_WAIT)) {
			this.waitMessage(GOD_WARS_ALTAR, now, minutesIn(text.substring(ALTAR_WAIT.length())));
		} else if (text.startsWith(PICK_FAIL) && text.endsWith(".")) {
			this.pocket = text.substring(PICK_FAIL.length(), text.length() - 1);
			this.pocketAt = now;
		} else if (text.equals(STUNNED)) {
			long ticks = stunTicks(this.pocket);
			if (ticks > 0 && this.pocketAt >= 0 && now - this.pocketAt <= STUN_WINDOW) {
				this.startAt(PICKPOCKET_STUN, now, now + ticks * TICK);
			}
			this.pocket = null;
			this.pocketAt = -1;
		} else if (text.equals(DIED)) {
			// death.rs2:108 clears %poison, and you are moved to the respawn point, off any hold.
			this.stopSlot("poison");
			this.stopSlot("freeze");
		}
	}

	/** Somebody's public chat. Only your own "Taste vengeance!" means anything here. */
	void onPublicChat(String sender, String text, String self) {
		if (VENGEANCE_SAY.equals(text) && sameName(sender, self)) {
			this.stop(VENGEANCE_ACTIVE);
		}
	}

	/**
	 * A graphic on your player.
	 *
	 * @param protectMagic whether Protect from Magic is on (varp 95), which halves a held spell
	 *        cast by another player (pvp_magic.rs2:250-252). A monster's spell cannot land on you
	 *        under it at all - its hit roll is 0 (npc_combat_magic.rs2:2-4) - so a hold that does
	 *        land under the prayer is a player's.
	 */
	void onGraphic(int graphic, long now, boolean protectMagic, int tileX, int tileZ, int level) {
		if (graphic == GFX_VENGEANCE) {
			this.start(VENGEANCE, now);
			this.start(VENGEANCE_ACTIVE, now);
			return;
		}
		if (graphic == GFX_HOME_TELEPORT) {
			this.homeAt = now;
			return;
		}
		Kind hold = holdFor(graphic);
		if (hold == null) {
			return;
		}
		// NOT ON A PLAYER ALREADY HELD, NOR IN THE FIVE TICKS AFTER (pvp_magic.rs2:249): the spell
		// still lands, and still shows its graphic, but holds nothing. A tick's slack either side,
		// for the update arriving a little early or late.
		if (now + TICK / 2 < this.freezeImmuneUntil) {
			return;
		}
		long ticks = hold.duration / TICK;
		// Halved only for the spells. The Zamorak godsword is not (pvp_godswords.rs2:97-98) and
		// draws Ice Barrage's graphic - with the prayer on, the far likelier Barrage is assumed.
		if (protectMagic && hold != JADE_BOLT) {
			ticks = ticks / 2;
		}
		long end = now + ticks * TICK;
		this.startAt(hold, now, end);
		this.freezeImmuneUntil = end + FREEZE_IMMUNE;
		this.freezeX = tileX;
		this.freezeZ = tileZ;
		this.freezeLevel = level;
	}

	static Kind holdFor(int graphic) {
		switch (graphic) {
			case GFX_BIND:
				return BIND;
			case GFX_SNARE:
				return SNARE;
			case GFX_ENTANGLE:
				return ENTANGLE;
			case GFX_ICE_RUSH:
				return ICE_RUSH;
			case GFX_ICE_BURST:
				return ICE_BURST;
			case GFX_ICE_BLITZ:
				return ICE_BLITZ;
			case GFX_ICE_BARRAGE:
				return ICE_BARRAGE;
			case GFX_JADE:
				return JADE_BOLT;
			default:
				return null;
		}
	}

	/** An animation on your player. */
	void onAnimation(int animation, long now) {
		if (animation == ANIM_DFS) {
			this.start(DFS, now);
		}
	}

	/** You clicked the first option of an item in your pack: what a drink is. */
	void onItemClicked(int objId, long now) {
		this.potionObj = objId;
		this.potionAt = now;
	}

	/** You clicked the first option of a loc: "Pray-at" on an altar. */
	void onLocClicked(int locId, long now) {
		this.altarAt = contains(GWD_ALTARS, locId) ? now : -1;
	}

	/**
	 * A game tick, with where you are. Ends a hold you have walked out of and starts the home
	 * teleport's wait once it has actually carried you off.
	 */
	void onTick(long now, int tileX, int tileZ, int level) {
		Timer hold = this.running.get("freeze");
		if (hold != null && this.freezeX >= 0 && (tileX != this.freezeX || tileZ != this.freezeZ || level != this.freezeLevel)) {
			// MOVING MEANS IT IS OVER. A player can walk out of a hold once the caster is ten
			// squares away (pvp_magic.rs2:351) and that leaves no other trace on this side.
			this.running.remove("freeze");
		}
		if (this.homeAt >= 0) {
			boolean jumped = this.lastX >= 0 && (level != this.lastLevel
				|| Math.max(Math.abs(tileX - this.lastX), Math.abs(tileZ - this.lastZ)) >= TELEPORT_DISTANCE);
			if (jumped) {
				// home_teleport.rs2:126 takes date_minutes as it sends you, and the wait is counted
				// from that minute.
				this.startAt(HOME_TELEPORT, now, minuteEnd(now, 15));
				this.homeAt = -1;
			} else if (now - this.homeAt > HOME_WINDOW) {
				// The last stage is a weak queue: a click in those three ticks cancels the teleport
				// and the wait with it (home_teleport.rs2:111,122-125).
				this.homeAt = -1;
			}
		}
		this.lastX = tileX;
		this.lastZ = tileZ;
		this.lastLevel = level;
	}

	/**
	 * The cannon's two varps: its state (0 none, 1 part-built, 2 working, 3 broken) and the ticks
	 * that state has left, which the server refreshes every five ticks (cannon_setup.rs2:78-83).
	 * A change of either is a new anchor; between them, the clock counts on its own.
	 */
	void onCannon(int state, int ticks, long now) {
		if (state <= 0) {
			this.running.remove("cannon");
			this.cannonState = 0;
			this.cannonTicks = -1;
			return;
		}
		if (state != this.cannonState || ticks != this.cannonTicks || !this.running.containsKey("cannon")) {
			Timer timer = new Timer(CANNON, now, now + Math.max(0, ticks) * TICK);
			Timer was = this.running.get("cannon");
			if (was != null && state == this.cannonState) {
				timer.start = was.start;
				timer.duration = timer.end - was.start;
			}
			timer.detail = state == 3 ? "Broken - decays unless repaired"
				: state == 1 ? "Part-built - goes unless finished" : "Breaks";
			this.running.put("cannon", timer);
		}
		this.cannonState = state;
		this.cannonTicks = ticks;
	}

	/** Back at the login screen. What the server keeps is put aside for this account. */
	void onLogout(long now) {
		if (!this.loggedIn) {
			return;
		}
		this.loggedIn = false;
		List<Timer> keep = new ArrayList<Timer>();
		for (Timer timer : this.running.values()) {
			if (timer.kind.logout == PAUSE && timer.end != Long.MAX_VALUE) {
				timer.paused = Math.max(0, timer.end - now);
				if (timer.paused > 0) {
					keep.add(timer);
				}
			} else if (timer.kind.logout == KEEP && timer.end > now) {
				keep.add(timer);
			}
		}
		this.running.clear();
		this.away.put(this.account, keep);
		this.forgetPending();
	}

	/** In game as an account. Its own timers come back; nobody else's. */
	void onLogin(String account, long now) {
		if (this.loggedIn && sameName(account, this.account)) {
			return;
		}
		if (this.loggedIn) {
			this.onLogout(now);
		}
		this.loggedIn = true;
		this.account = account == null ? "" : account.toLowerCase();
		this.running.clear();
		List<Timer> back = this.away.remove(this.account);
		if (back != null) {
			for (Timer timer : back) {
				if (timer.paused >= 0) {
					timer.end = now + timer.paused;
					timer.paused = -1;
				}
				if (timer.end > now) {
					this.running.put(timer.kind.slot, timer);
				}
			}
		}
		this.lastX = -1;
		this.freezeImmuneUntil = 0;
		this.cannonState = 0;
		this.cannonTicks = -1;
	}

	private void forgetPending() {
		this.potionObj = -1;
		this.altarAt = -1;
		this.pocket = null;
		this.pocketAt = -1;
		this.homeAt = -1;
		this.lastX = -1;
		this.freezeX = -1;
	}

	// ------------------------------------------------------------------ the rules

	private void start(Kind kind, long now) {
		this.startAt(kind, now, kind.indefinite() ? Long.MAX_VALUE : now + kind.duration);
	}

	/**
	 * Starts one, or refreshes the one in its slot.
	 *
	 * REPLACE takes the new end whatever it is; FLOOR keeps the later of the two, which is what
	 * min(%poison, -n) does - a 90-second antipoison sipped under a 6-minute superantipoison
	 * changes nothing.
	 */
	void startAt(Kind kind, long now, long end) {
		Timer was = this.running.get(kind.slot);
		if (was != null && kind.refresh == FLOOR && was.end >= end) {
			return;
		}
		this.running.remove(kind.slot);
		this.running.put(kind.slot, new Timer(kind, now, end));
	}

	/** A "wait another N minutes" line: the server's own word on when it is ready. */
	private void waitMessage(Kind kind, long now, int minutes) {
		if (minutes <= 0) {
			return;
		}
		long end = minuteEnd(now, minutes);
		Timer was = this.running.get(kind.slot);
		if (was != null && was.end == end) {
			return;
		}
		Timer timer = new Timer(kind, was == null ? end - kind.duration : was.start, end);
		timer.duration = Math.max(end - timer.start, 1);
		this.running.remove(kind.slot);
		this.running.put(kind.slot, timer);
	}

	private void stop(Kind kind) {
		Timer was = this.running.get(kind.slot);
		if (was != null && was.kind == kind) {
			this.running.remove(kind.slot);
		}
	}

	private void stopSlot(String slot) {
		this.running.remove(slot);
		if ("freeze".equals(slot)) {
			this.freezeImmuneUntil = 0;
		}
	}

	/**
	 * The start of the minute N whole minutes after the one now is in: the moment a
	 * "date_minutes - last >= N" test first passes, for a last taken at now.
	 */
	static long minuteEnd(long now, int minutes) {
		return (Math.floorDiv(now, MINUTE) + minutes) * MINUTE;
	}

	/** "4 minutes...", "1 minute." - the number at the front, or 0. */
	static int minutesIn(String text) {
		int n = 0;
		int i = 0;
		while (i < text.length() && Character.isDigit(text.charAt(i))) {
			n = n * 10 + (text.charAt(i) - '0');
			i++;
		}
		return i == 0 || n > 1000 ? 0 : n;
	}

	/** 8 or 10 for a pocket the pickpocket table has, 0 for one it does not. */
	static long stunTicks(String pocket) {
		if (pocket == null) {
			return 0;
		}
		if (indexOf(STUN_POCKETS_10, pocket) >= 0) {
			return 10;
		}
		return indexOf(STUN_POCKETS_8, pocket) >= 0 ? 8 : 0;
	}

	// ------------------------------------------------------------------ outputs

	/** What is running now, in the order it started, dropping whatever has run out. */
	List<Timer> timers(long now) {
		List<Timer> out = new ArrayList<Timer>();
		java.util.Iterator<Timer> it = this.running.values().iterator();
		while (it.hasNext()) {
			Timer timer = it.next();
			if (timer.end != Long.MAX_VALUE && timer.end <= now) {
				it.remove();
				continue;
			}
			out.add(timer);
		}
		return out;
	}

	Timer get(Kind kind, long now) {
		this.timers(now);
		Timer timer = this.running.get(kind.slot);
		return timer != null && timer.kind == kind ? timer : null;
	}

	/**
	 * Whether a timer is nearly out: its text goes red. The last minute of one that runs five
	 * minutes or more, and the last fifth of anything shorter - so a freeze is not red from the
	 * moment it lands and a six-minute antifire is not red for a sixth of it.
	 */
	static boolean warning(Timer timer, long now) {
		if (timer.end == Long.MAX_VALUE) {
			return false;
		}
		long left = timer.remaining(now);
		long total = timer.duration > 0 ? timer.duration : timer.kind.duration;
		long warnAt = total >= 5 * MINUTE ? MINUTE : total / 5;
		return left <= warnAt;
	}

	/** "6:00", "0:05" - minutes and seconds, rounded up so a live timer never reads 0:00. */
	static String text(long remaining) {
		if (remaining == Long.MAX_VALUE) {
			return "";
		}
		long seconds = (remaining + 999) / 1000;
		return (seconds / 60) + ":" + (seconds % 60 < 10 ? "0" : "") + (seconds % 60);
	}

	// ------------------------------------------------------------------ the file

	/**
	 * The timers worth keeping past a restart of the client - anything the server keeps through a
	 * logout - one per line: account|kind|end|paused. Written at logout and when the plugin stops.
	 */
	String save(long now) {
		StringBuilder out = new StringBuilder();
		if (this.loggedIn) {
			for (Timer timer : this.running.values()) {
				if (timer.kind.logout == KEEP && timer.end > now) {
					line(out, this.account, timer, timer.end, -1);
				} else if (timer.kind.logout == PAUSE && timer.end > now && timer.end != Long.MAX_VALUE) {
					line(out, this.account, timer, timer.end, timer.end - now);
				}
			}
		}
		for (Map.Entry<String, List<Timer>> entry : this.away.entrySet()) {
			if (this.loggedIn && entry.getKey().equals(this.account)) {
				continue;
			}
			for (Timer timer : entry.getValue()) {
				if (timer.paused >= 0 || timer.end > now) {
					line(out, entry.getKey(), timer, timer.end, timer.paused);
				}
			}
		}
		return out.toString();
	}

	private static void line(StringBuilder out, String account, Timer timer, long end, long paused) {
		out.append(account).append('|').append(timer.kind.key).append('|').append(end)
			.append('|').append(paused).append('|').append(timer.start).append('\n');
	}

	/** Reads what save wrote, into the logged-out store. Anything unreadable is skipped. */
	void load(String text, long now) {
		if (text == null) {
			return;
		}
		String[] lines = text.split("\n");
		for (int i = 0; i < lines.length; i++) {
			String[] f = lines[i].trim().split("\\|");
			if (f.length < 5) {
				continue;
			}
			Kind kind = kind(f[1]);
			if (kind == null || kind.logout == CLEAR) {
				continue;
			}
			try {
				long end = Long.parseLong(f[2]);
				long paused = Long.parseLong(f[3]);
				long start = Long.parseLong(f[4]);
				Timer timer = new Timer(kind, start, end);
				if (kind.logout == PAUSE) {
					if (paused <= 0) {
						continue;
					}
					timer.paused = paused;
				} else if (end <= now) {
					continue;
				}
				List<Timer> list = this.away.get(f[0]);
				if (list == null) {
					list = new ArrayList<Timer>();
					this.away.put(f[0], list);
				}
				list.add(timer);
			} catch (NumberFormatException skipped) {
				// a hand-edited or half-written line
			}
		}
	}

	// ------------------------------------------------------------------ small things

	static boolean sameName(String a, String b) {
		if (a == null || b == null) {
			return false;
		}
		return clean(a).equalsIgnoreCase(clean(b));
	}

	/** A chat name without its crown tags, with spaces and underscores alike. */
	private static String clean(String name) {
		String out = name;
		while (out.startsWith("@") && out.indexOf('@', 1) > 0) {
			out = out.substring(out.indexOf('@', 1) + 1);
		}
		return out.replace('_', ' ').trim();
	}

	private static boolean contains(int[] values, int value) {
		for (int i = 0; i < values.length; i++) {
			if (values[i] == value) {
				return true;
			}
		}
		return false;
	}

	private static int indexOf(String[] values, String value) {
		for (int i = 0; i < values.length; i++) {
			if (values[i].equals(value)) {
				return i;
			}
		}
		return -1;
	}
}
