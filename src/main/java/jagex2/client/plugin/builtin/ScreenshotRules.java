package jagex2.client.plugin.builtin;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jagex2.client.plugin.event.LootReceived;

/**
 * What the Screenshot plugin takes a picture of, when, and what the file is called - with no client
 * under it, so the test can feed it the game's own messages and watch what comes out.
 *
 * EVERY WORD MATCHED HERE IS THE CONTENT'S, cited where it is written. RuneLite matches Old School's
 * messages; this server's scripts say some of them differently ("Oh dear you are dead!" has no
 * comma) and some not at all (there is no "Valuable drop:" line, so a drop's worth is added up from
 * what the server's loot line says it was), and a pattern copied from RuneLite would quietly never
 * fire.
 *
 * ONLY GAME MESSAGES. A player typing "Oh dear you are dead!" in public chat is not a death.
 *
 * WAITING FOR THE PICTURE. A trigger is not taken the moment it is seen. A level up's box opens in
 * the same server tick as its message, but the client may draw a frame between the two; so a shot
 * that has something to wait for - the level-up box in the chatbox, a reward window - waits until
 * that is open, then for {@link #SETTLE} more client ticks, so at least one finished frame has it
 * on screen before the copy is asked for (RuneLite waits a frame for the same reason). If it never
 * opens - the level-up box can be switched off in the options tab, levelup.rs2:75 - the shot is
 * taken anyway once {@link #WAIT_TICKS} have passed, because the fireworks are still worth it.
 */
final class ScreenshotRules {

	// ------------------------------------------------------------------ what a shot is

	/** What switched a shot on: one setting each, as RuneLite has. */
	static final int LEVEL = 0;
	static final int QUEST = 1;
	static final int REWARD = 2;
	static final int PET = 3;
	static final int BOSS = 4;
	static final int VALUABLE = 5;
	static final int DEATH = 6;
	static final int PVP = 7;
	static final int DUEL = 8;
	static final int COLLECTION = 9;
	static final int MANUAL = 10;

	/** RuneLite's folder names, one per kind. A manual shot goes in the account's own folder. */
	static final String[] FOLDERS = {
		"Levels", "Quests", "Clue Scroll Rewards", "Pets", "Boss Kills", "Valuable Drops", "Deaths",
		"PvP Kills", "Duels", "Collection Log", ""
	};

	/** A shot to take now: which setting it is under, the folder and the name before the date. */
	static final class Shot {

		final int kind;
		final String folder;
		final String name;

		Shot(int kind, String folder, String name) {
			this.kind = kind;
			this.folder = folder;
			this.name = name;
		}

		public String toString() {
			return this.folder + "/" + this.name;
		}
	}

	/** Which settings are on. The plugin is one; the test makes its own. */
	interface Switches {

		boolean on(int kind);

		/** The least a drop must be worth, in coins, to be a valuable one. */
		int valuableThreshold();
	}

	/** What the rules need to ask the game. The plugin answers from its context. */
	interface Game {

		int viewportInterface();

		int chatInterface();

		int baseLevel(int stat);

		String interfaceText(int comId);

		String objName(int objId);

		long objValue(int objId);
	}

	// ------------------------------------------------------------------ the content's words and ids

	/*
	 * INTERFACES, by the ids DeathPlateau-Content/pack/interface.pack gives them.
	 */

	/** inter_238, the quest scroll every quest opens (pack/interface.pack:11243, quests.rs2:103). */
	static final int QUEST_SCROLL = 12140;

	/** inter_238:com_3, "You have completed the\nRegicide Quest!" (interface.pack:11247, quests.rs2:93). */
	static final int QUEST_SCROLL_NAME = 12144;

	/** trail_reward, the casket's window (interface.pack:6273, trail_clue_helper.rs2:343). */
	static final int CLUE_REWARD = 6960;

	/** barrows_chest, the chest's window (interface.pack:18411, barrows_chest.rs2:140). */
	static final int BARROWS_CHEST = 20200;

	/** barrows_chest:subtitle (interface.pack:18413), which says whether this is a new chest. */
	static final int BARROWS_SUBTITLE = 20276;

	/**
	 * levelup.rs2:40 prints the message from levelup.dbrow, e.g. :7 "Congratulations, you just
	 * advanced an attack level." Every skill's word is the site's slug for it - "an fletching" (:251)
	 * is the content's typo and is matched as written.
	 */
	static final Pattern LEVEL_UP = Pattern.compile("Congratulations, you just advanced an? ([a-z]+) level\\.");

	/** quests.rs2:115 "Congratulations! Quest complete!", and Troll Romance's own at :113. */
	static final String QUEST_DONE = "Quest complete!";

	/** boss_kills.rs2:65 "Your <boss> kill count is: <n>." */
	static final Pattern BOSS_KILL = Pattern.compile("Your (.+) kill count is: ([0-9,]+)\\.");

	/** collection_log.rs2:69 "New item added to your collection log: @dre@<name>". */
	static final Pattern COLLECTION_LOG = Pattern.compile("New item added to your collection log: (.+)");

	/** collection_log.rs2:102 "You have completed <n> <tier> Treasure Trails." */
	static final Pattern CLUE_COUNT = Pattern.compile("You have completed ([0-9,]+) ([a-z]+) Treasure Trails\\.");

	/** death.rs2:64 - and castle wars, the duel arena, the fight cave and Zulrah say it too. */
	static final String DEATH_TEXT = "Oh dear you are dead!";

	/**
	 * follower.rs2:191, :196, :199 and :202: a new pet, one you already had, one in the pack, and
	 * one sent to Probita because the pack was full. RuneLite screenshots all of them.
	 */
	static final String[] PET_TEXTS = {
		"You have a funny feeling like you would have been followed...",
		"You have a funny feeling like you're being followed.",
		"You feel something weird sneaking into your backpack.",
		"You have a funny feeling like you're being followed, but you have no room for it."
	};

	/** pvp_combat.rs2:324-334, the killer's line, one of eleven at random. */
	static final String[] PVP_TEXTS = {
		"You have defeated <displayname>.",
		"<displayname> was no match for you.",
		"With a crushing blow you finish <displayname>.",
		"Can anyone defeat you? Certainly not <displayname>.",
		"<displayname> regrets the day they met you in combat.",
		"It's all over for <displayname>.",
		"<displayname> didn't stand a chance against you.",
		"A humiliating defeat for <displayname>.",
		"<displayname> falls before your might.",
		"<displayname> has won a free ticket to Lumbridge.",
		"You were clearly a better fighter than <displayname>."
	};

	private static final Pattern[] PVP_KILLS = new Pattern[PVP_TEXTS.length];

	static {
		for (int i = 0; i < PVP_TEXTS.length; i++) {
			String[] parts = PVP_TEXTS[i].split("<displayname>", -1);
			PVP_KILLS[i] = Pattern.compile(Pattern.quote(parts[0]) + "(.+)" + Pattern.quote(parts[1]));
		}
	}

	/** duel_arena_finish.rs2:30 "Well done! You have defeated <name>!" */
	static final Pattern DUEL_WON = Pattern.compile("Well done! You have defeated (.+)!");

	/** barrows_chest.rs2:138-139: a chest that has just been opened says what it rolled. */
	static final String BARROWS_NEW = "reward potential";

	/** The site's slugs in stat order (HiscorePlugin.Player.STATS), which are also levelup's words. */
	static int statOf(String slug) {
		return HiscorePlugin.Player.statOf(slug);
	}

	// ------------------------------------------------------------------ timing

	/** Client ticks to wait once what a shot waits for is on screen. */
	static final int SETTLE = 3;

	/** Client ticks to wait for it before taking the shot anyway: about a server tick. */
	static final int WAIT_TICKS = 30;

	/** How long a clue's count or tier is remembered for, so a later casket is not given it. */
	static final int CLUE_MEMORY = 250;

	private static final int NAME_FIXED = 0;
	private static final int NAME_LEVEL = 1;
	private static final int NAME_QUEST = 2;
	private static final int NAME_CLUE = 3;
	private static final int NAME_BARROWS = 4;

	/** A shot seen and not yet taken. */
	private static final class Pending {

		final int kind;
		final int namer;
		final String name;
		final int stat;
		final int viewport;
		final boolean chat;
		int age;
		int metAt = -1;

		Pending(int kind, int namer, String name, int stat, int viewport, boolean chat) {
			this.kind = kind;
			this.namer = namer;
			this.name = name;
			this.stat = stat;
			this.viewport = viewport;
			this.chat = chat;
		}
	}

	private final Switches switches;
	private final List<Pending> pending = new ArrayList<Pending>();

	/** The viewport interface last tick, for noticing a window as it OPENS rather than while open. */
	private int lastViewport = -1;

	private String clueTier;
	private int clueCount = -1;
	private int clueAge = CLUE_MEMORY;

	ScreenshotRules(Switches switches) {
		this.switches = switches;
	}

	/** Shots waiting, for the test. */
	int pendingCount() {
		return this.pending.size();
	}

	/** Forgets everything waiting: a logout. */
	void reset() {
		this.pending.clear();
		this.lastViewport = -1;
		this.clueTier = null;
		this.clueCount = -1;
		this.clueAge = CLUE_MEMORY;
	}

	// ------------------------------------------------------------------ what comes in

	/** A chatbox line. Only game messages - type 0 - are the game's. */
	void chat(String raw, int type) {
		if (type != 0 || raw == null) {
			return;
		}
		String text = untag(raw).trim();
		Matcher m = LEVEL_UP.matcher(text);
		if (m.matches()) {
			int stat = statOf(m.group(1));
			if (stat >= 0 && this.on(LEVEL) && !this.levelPending(stat)) {
				this.pending.add(new Pending(LEVEL, NAME_LEVEL, null, stat, -1, true));
			}
			return;
		}
		if (text.endsWith(QUEST_DONE)) {
			if (this.on(QUEST)) {
				this.pending.add(new Pending(QUEST, NAME_QUEST, null, -1, QUEST_SCROLL, false));
			}
			return;
		}
		m = BOSS_KILL.matcher(text);
		if (m.matches()) {
			this.now(BOSS, m.group(1).trim() + "(" + m.group(2).replace(",", "") + ")");
			return;
		}
		m = COLLECTION_LOG.matcher(text);
		if (m.matches()) {
			this.now(COLLECTION, "Collection log (" + m.group(1).trim() + ")");
			return;
		}
		m = CLUE_COUNT.matcher(text);
		if (m.matches()) {
			this.clueTier = m.group(2);
			this.clueCount = parseCount(m.group(1));
			this.clueAge = 0;
			return;
		}
		if (text.equals(DEATH_TEXT)) {
			this.now(DEATH, "Death");
			return;
		}
		for (int i = 0; i < PET_TEXTS.length; i++) {
			if (text.equals(PET_TEXTS[i])) {
				this.now(PET, "Pet");
				return;
			}
		}
		m = DUEL_WON.matcher(text);
		if (m.matches()) {
			this.now(DUEL, "Duel won");
			return;
		}
		for (int i = 0; i < PVP_KILLS.length; i++) {
			if (PVP_KILLS[i].matcher(text).matches()) {
				this.now(PVP, "Kill");
				return;
			}
		}
	}

	/**
	 * What the server says a kill, casket or chest paid. A casket's tier is kept for naming its
	 * window; an npc's drop is a valuable one when its best item - the stack, at the cache's value
	 * - reaches the setting. One shot per kill, named for that item, rather than one per item: they
	 * would all be the same picture.
	 */
	void loot(LootReceived event, Game game) {
		if (event == null) {
			return;
		}
		if (LootReceived.EVENT.equals(event.type)) {
			String name = event.name.toLowerCase(Locale.ROOT);
			// trail_clue_helper.rs2:341 loot_event("Clue scroll (<tier>)", ...)
			if (name.startsWith("clue scroll (") && name.endsWith(")")) {
				this.clueTier = name.substring("clue scroll (".length(), name.length() - 1);
				this.clueCount = -1;
				this.clueAge = 0;
			}
			return;
		}
		if (!LootReceived.NPC.equals(event.type) || !this.on(VALUABLE) || game == null) {
			return;
		}
		long best = -1;
		LootReceived.Item top = null;
		for (int i = 0; i < event.items.size(); i++) {
			LootReceived.Item item = event.items.get(i);
			long worth = game.objValue(item.id) * (long) item.count;
			if (worth > best) {
				best = worth;
				top = item;
			}
		}
		int threshold = Math.max(0, this.switches.valuableThreshold());
		if (top == null || best < threshold || best <= 0) {
			return;
		}
		String name = game.objName(top.id);
		if (name == null || name.length() == 0) {
			name = "item " + top.id;
		}
		this.now(VALUABLE, "Valuable drop " + (top.count > 1 ? LootTracker.commas(top.count) + " x " : "") + name);
	}

	/** The hotkey. */
	void manual() {
		this.pending.add(new Pending(MANUAL, NAME_FIXED, "", -1, -1, false));
	}

	/**
	 * Once a client tick: notices windows opening, and hands back the shots due now, named. The
	 * names are worked out here rather than when the trigger came in, because the level, the quest
	 * and the casket's count are only all in by the time the picture is.
	 */
	List<Shot> tick(Game game) {
		List<Shot> due = null;
		int viewport = game.viewportInterface();
		if (viewport != this.lastViewport) {
			if (viewport == CLUE_REWARD && this.on(REWARD)) {
				this.pending.add(new Pending(REWARD, NAME_CLUE, null, -1, CLUE_REWARD, false));
			} else if (viewport == BARROWS_CHEST && this.on(REWARD)) {
				this.pending.add(new Pending(REWARD, NAME_BARROWS, null, -1, BARROWS_CHEST, false));
			}
			this.lastViewport = viewport;
		}
		if (this.clueAge < CLUE_MEMORY) {
			this.clueAge++;
		}
		for (int i = 0; i < this.pending.size(); i++) {
			Pending p = this.pending.get(i);
			p.age++;
			boolean waits = p.viewport >= 0 || p.chat;
			boolean met = !waits || p.viewport >= 0 && viewport == p.viewport
				|| p.chat && game.chatInterface() != -1;
			if (met && p.metAt < 0) {
				p.metAt = p.age;
			}
			boolean settled = p.metAt >= 0 && p.age - p.metAt >= SETTLE;
			if (!settled && p.age < WAIT_TICKS) {
				continue;
			}
			this.pending.remove(i--);
			String name = this.name(p, game);
			if (name == null) {
				continue;
			}
			if (due == null) {
				due = new ArrayList<Shot>(2);
			}
			// A Barrows chest is a reward by its setting and a boss kill by its folder, as RuneLite
			// files it.
			due.add(new Shot(p.kind, p.namer == NAME_BARROWS ? FOLDERS[BOSS] : FOLDERS[p.kind], name));
		}
		return due == null ? java.util.Collections.<Shot>emptyList() : due;
	}

	/** A shot's name, or null when it turned out not to be one (a Barrows chest reopened). */
	private String name(Pending p, Game game) {
		switch (p.namer) {
			case NAME_LEVEL:
				return capitalise(HiscorePlugin.Player.STATS[p.stat]) + "(" + game.baseLevel(p.stat) + ")";
			case NAME_QUEST:
				String quest = game.viewportInterface() == QUEST_SCROLL
					? questName(game.interfaceText(QUEST_SCROLL_NAME)) : null;
				return quest == null || quest.length() == 0 ? "Quest" : "Quest(" + quest + ")";
			case NAME_CLUE:
				if (this.clueTier == null || this.clueAge >= CLUE_MEMORY) {
					return "Clue scroll";
				}
				return capitalise(this.clueTier) + (this.clueCount >= 0 ? "(" + this.clueCount + ")" : "");
			case NAME_BARROWS:
				// barrows_chest.rs2:185 - a reopened window says "what you have not taken yet".
				return game.interfaceText(BARROWS_SUBTITLE).indexOf(BARROWS_NEW) >= 0 ? "Barrows" : null;
			default:
				return p.name;
		}
	}

	private void now(int kind, String name) {
		if (this.on(kind)) {
			this.pending.add(new Pending(kind, NAME_FIXED, name, -1, -1, false));
		}
	}

	private boolean on(int kind) {
		return this.switches == null || this.switches.on(kind);
	}

	private boolean levelPending(int stat) {
		for (int i = 0; i < this.pending.size(); i++) {
			if (this.pending.get(i).kind == LEVEL && this.pending.get(i).stat == stat) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ words

	/**
	 * The quest's name out of the scroll's line. The content writes it four ways (quests.rs2's
	 * callers): "You have completed the\nRegicide Quest!", "You have completed\nDesert Treasure!",
	 * "You have finished the Digsite Quest." and "You have completed Gertrude's Cat." - and the
	 * name is what is left once the frame around it is taken off, as RuneLite's "Quest(Regicide)".
	 */
	static String questName(String line) {
		if (line == null) {
			return null;
		}
		String text = untag(line).replace("\\n", " ").replace('\n', ' ').trim();
		while (text.indexOf("  ") >= 0) {
			text = text.replace("  ", " ");
		}
		String[] leads = { "You have completed the ", "You have completed ", "You have finished the ",
			"You have finished " };
		boolean framed = false;
		for (int i = 0; i < leads.length; i++) {
			if (text.startsWith(leads[i])) {
				text = text.substring(leads[i].length());
				framed = true;
				break;
			}
		}
		if (!framed) {
			return null;
		}
		if (text.endsWith("!") || text.endsWith(".")) {
			text = text.substring(0, text.length() - 1);
		}
		if (text.endsWith(" Quest")) {
			text = text.substring(0, text.length() - " Quest".length());
		}
		return text.trim();
	}

	/** Takes the game's @col@ tags out of a line. */
	static String untag(String text) {
		StringBuilder out = new StringBuilder(text.length());
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '@' && i + 4 < text.length() && text.charAt(i + 4) == '@') {
				i += 4;
				continue;
			}
			out.append(c);
		}
		return out.toString();
	}

	static String capitalise(String word) {
		return word == null || word.length() == 0 ? "" : Character.toUpperCase(word.charAt(0)) + word.substring(1);
	}

	private static int parseCount(String text) {
		try {
			return Integer.parseInt(text.replace(",", ""));
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	// ------------------------------------------------------------------ files

	/** RuneLite's stamp: "2026-11-28_14-03-22". */
	static String stamp(Date when) {
		return new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(when);
	}

	/**
	 * "Woodcutting(60) 2026-11-28_14-03-22", or the stamp alone for the hotkey. A name is made
	 * safe for every desktop's file system: the characters Windows refuses become underscores.
	 */
	static String fileName(String name, Date when) {
		String safe = safeFile(name == null ? "" : name);
		return safe.length() == 0 ? stamp(when) : safe + " " + stamp(when);
	}

	/**
	 * The player's folder: their display name and nothing else, made safe as a folder name - so a
	 * name can never climb out of the screenshots folder, and nothing about the machine, the login
	 * or the world goes into a path a player may share. Null when there is no name to use.
	 */
	static String accountFolder(String displayName) {
		if (displayName == null) {
			return null;
		}
		StringBuilder out = new StringBuilder();
		String name = displayName.replace(' ', ' ').trim();
		for (int i = 0; i < name.length() && out.length() < 20; i++) {
			char c = name.charAt(i);
			boolean ok = c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9'
				|| c == ' ' || c == '-' || c == '_';
			out.append(ok ? c : '_');
		}
		String folder = out.toString().trim();
		return folder.length() == 0 || folder.replace("_", "").length() == 0 ? null : folder;
	}

	static String safeFile(String name) {
		StringBuilder out = new StringBuilder(name.length());
		for (int i = 0; i < name.length() && out.length() < 120; i++) {
			char c = name.charAt(i);
			boolean bad = c < 32 || c == '<' || c == '>' || c == ':' || c == '"' || c == '/' || c == '\\'
				|| c == '|' || c == '?' || c == '*';
			out.append(bad ? '_' : c);
		}
		String safe = out.toString().trim();
		// Windows drops trailing dots from a name; "Between a Rock..." is fine with the date after it,
		// but a name that is only dots would climb a directory.
		return safe.replace(".", "").trim().length() == 0 ? "" : safe;
	}
}
