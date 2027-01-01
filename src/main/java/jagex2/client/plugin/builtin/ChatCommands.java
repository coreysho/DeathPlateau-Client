package jagex2.client.plugin.builtin;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jagex2.client.plugin.hub.Json;

/**
 * RuneLite's chat commands, read and answered, with no client and no network under them: what a
 * line asks for, and the sentence that replaces it once the hiscores have said.
 *
 * <pre>
 *   !lvl wc      Level Woodcutting: 60 Experience: 273,742 Rank: 1,234
 *   !total       Level Overall: 1601 Experience: 3,014,887,400 Rank: 2
 *   !qp          Quest points: 214
 *   !kc kbd      King black dragon kill count: 5
 *   !cl          Collection log: 120/803
 *   !cmb         Combat Level: 107 A: 87 S: 99 D: 99 H: 83 R: 99 P: 77 M: 99
 * </pre>
 *
 * RuneLite's wording, without its colours: a player's chat line in this client is drawn as typed,
 * so a colour tag would be printed as five characters rather than change anything (Client.wrapChat).
 *
 * THE FIGURES ARE THE SITE'S, from the same /hiscores/lookup answer the Hiscores page reads
 * (HiscorePlugin.Player), so a "!lvl" in chat and the page cannot disagree.
 */
final class ChatCommands {

	static final int LEVEL = 0;
	static final int TOTAL = 1;
	static final int QUEST_POINTS = 2;
	static final int KILL_COUNT = 3;
	static final int COLLECTION_LOG = 4;
	static final int COMBAT = 5;

	/** !lvl's word for the total, which the site keeps apart from the skills as "overall". */
	static final int OVERALL = -2;

	/** What one line asked for. */
	static final class Command {

		final int kind;

		/** The skill for !lvl, or {@link #OVERALL}. */
		final int stat;

		/** The boss for !kc, as the content names it, or as typed when it is not one of the content's. */
		final String boss;

		Command(int kind, int stat, String boss) {
			this.kind = kind;
			this.stat = stat;
			this.boss = boss;
		}
	}

	/**
	 * The chat a command can come from: public (1 and 2), private in (3 and 7), private out (6) and
	 * clan (11). Client.addMessage's types; a game message (0) is never somebody asking.
	 */
	static boolean isChat(int type) {
		return type == 1 || type == 2 || type == 3 || type == 6 || type == 7 || type == 11;
	}

	/**
	 * Whose figures the line is asking about: whoever said it, with the crown tags off the front of
	 * the name. A private message going OUT is filed under the person it is going to, but it is the
	 * player who typed it, as RuneLite answers it.
	 */
	static String asker(String sender, int type, String self) {
		if (type == 6) {
			return self == null ? "" : self;
		}
		String name = sender == null ? "" : sender;
		while (name.length() >= 5 && name.charAt(0) == '@' && name.charAt(4) == '@') {
			name = name.substring(5);
		}
		return name.trim();
	}

	/** The command on a line, or null for a line that is not one - or names a skill there is not. */
	static Command parse(String text) {
		if (text == null) {
			return null;
		}
		String line = text.trim().toLowerCase(Locale.ROOT);
		if (line.length() < 2 || line.charAt(0) != '!') {
			return null;
		}
		int space = line.indexOf(' ');
		String word = space < 0 ? line : line.substring(0, space);
		String rest = space < 0 ? "" : line.substring(space + 1).trim();
		if (word.equals("!lvl") || word.equals("!level")) {
			int stat = skill(rest);
			return stat == -1 ? null : stat == OVERALL ? new Command(TOTAL, OVERALL, null) : new Command(LEVEL, stat, null);
		}
		if (word.equals("!total") && rest.length() == 0) {
			return new Command(TOTAL, OVERALL, null);
		}
		if (word.equals("!qp") && rest.length() == 0) {
			return new Command(QUEST_POINTS, -1, null);
		}
		if ((word.equals("!kc") || word.equals("!killcount")) && rest.length() > 0) {
			String boss = boss(rest);
			return new Command(KILL_COUNT, -1, boss == null ? rest : boss);
		}
		if ((word.equals("!cl") || word.equals("!log")) && rest.length() == 0) {
			return new Command(COLLECTION_LOG, -1, null);
		}
		if (word.equals("!cmb") && rest.length() == 0) {
			return new Command(COMBAT, -1, null);
		}
		return null;
	}

	// ------------------------------------------------------------------ names

	/**
	 * RuneLite's short names for the skills, and the full ones. The full names are the site's slugs
	 * (HiscorePlugin.Player.STATS), so this table only has to hold what a player shortens them to.
	 */
	private static final Map<String, Integer> SKILLS = new HashMap<String, Integer>();

	private static void skill(int stat, String... words) {
		for (String word : words) {
			SKILLS.put(word, stat);
		}
	}

	static {
		String[] stats = HiscorePlugin.Player.STATS;
		for (int i = 0; i < stats.length; i++) {
			SKILLS.put(stats[i], i);
		}
		skill(0, "att", "atk", "attk");
		skill(1, "def", "defense", "defen");
		skill(2, "str", "stre");
		skill(3, "hp", "hit", "hits", "hitpoint", "health");
		skill(4, "range", "ranging", "rng", "ranger");
		skill(5, "pray", "prayers");
		skill(6, "mage", "mag", "magician");
		skill(7, "cook");
		skill(8, "wc", "wood", "woodcut", "woodcutter");
		skill(9, "fletch", "fletcher");
		skill(10, "fish", "fisher");
		skill(11, "fm", "fire");
		skill(12, "craft");
		skill(13, "smith", "smither");
		skill(14, "mine", "miner");
		skill(15, "herb", "herbalist", "herbo");
		skill(16, "agi", "agil");
		skill(17, "thief", "thiev", "thieve");
		skill(18, "slay");
		skill(19, "farm", "farmer");
		skill(20, "rc", "rune", "runecrafting", "runecrafter");
		skill(21, "con", "cons", "construct");
		skill(22, "hunt", "hunting");
		SKILLS.put("total", OVERALL);
		SKILLS.put("overall", OVERALL);
		SKILLS.put("all", OVERALL);
	}

	/** A skill's stat index by any of its names, {@link #OVERALL} for the total, or -1. */
	static int skill(String word) {
		Integer stat = SKILLS.get(word == null ? "" : word.trim().toLowerCase(Locale.ROOT).replace(" ", ""));
		return stat == null ? -1 : stat;
	}

	/**
	 * The bosses this game counts, as boss_kills.enum's [boss_kill_name] names them
	 * (DeathPlateau-Content/scripts/bosses/configs/boss_kills.enum:40-53) - the names the kill count
	 * message uses, boss_kills.rs2:65.
	 */
	static final String[] BOSSES = {
		"TzTok-Jad", "K'ril Tsutsaroth", "General Graardor", "Commander Zilyana", "Kree'arra",
		"Kalphite Queen", "Chaos Elemental", "Dagannoth Rex", "Dagannoth Supreme", "Dagannoth Prime",
		"King black dragon", "Giant Mole", "Kraken", "Zulrah",
		"Deranged archaeologist"
	};

	/** RuneLite's short names for those bosses, each pointing at one of BOSSES. */
	private static final String[][] BOSS_ALIASES = {
		{ "TzTok-Jad", "jad", "tztokjad", "fightcave", "fightcaves" },
		{ "K'ril Tsutsaroth", "kril", "zammy", "zamorak", "kriltsutsaroth" },
		{ "General Graardor", "graardor", "bandos", "bando" },
		{ "Commander Zilyana", "zilyana", "zily", "sara", "saradomin", "zil" },
		{ "Kree'arra", "kree", "kreearra", "arma", "armadyl" },
		{ "Kalphite Queen", "kq", "kalphite", "kalphitequeen" },
		{ "Chaos Elemental", "chaosele", "chaosel", "chaoselemental", "ele" },
		{ "Dagannoth Rex", "rex", "dagrex", "dagannothrex" },
		{ "Dagannoth Supreme", "supreme", "dagsupreme", "dagannothsupreme" },
		{ "Dagannoth Prime", "prime", "dagprime", "dagannothprime" },
		{ "King black dragon", "kbd", "kingblackdragon", "kingblack" },
		{ "Giant Mole", "mole", "giantmole" },
		{ "Kraken", "kraken", "cavekraken" },
		{ "Zulrah", "zulrah", "zul", "snek", "snake" },
		{ "Deranged archaeologist", "derangedarch", "derangedarchaeologist" }
	};

	/** A boss by a short name or its own, as BOSSES names it, or null for none of them. */
	static String boss(String typed) {
		String key = squash(typed);
		if (key.length() == 0) {
			return null;
		}
		for (int i = 0; i < BOSS_ALIASES.length; i++) {
			for (int j = 0; j < BOSS_ALIASES[i].length; j++) {
				if (squash(BOSS_ALIASES[i][j]).equals(key)) {
					return BOSS_ALIASES[i][0];
				}
			}
		}
		return null;
	}

	/** Letters and digits, lower case: how two spellings of one name are compared. */
	static String squash(String text) {
		StringBuilder out = new StringBuilder();
		String s = text == null ? "" : text.toLowerCase(Locale.ROOT);
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') {
				out.append(c);
			}
		}
		return out.toString();
	}

	// ------------------------------------------------------------------ answers

	/**
	 * The sentence that replaces the command, or null to leave the line as it is - a player the
	 * site does not have, or a figure it did not send.
	 */
	static String answer(Command command, HiscorePlugin.Player player) {
		if (command == null || player == null || player.json == null) {
			return null;
		}
		Map<?, ?> json = player.json;
		switch (command.kind) {
			case LEVEL: {
				HiscorePlugin.Skill skill = skillOf(player, command.stat);
				if (skill == null) {
					return null;
				}
				return "Level " + skill.name + ": " + skill.level + " Experience: " + LootTracker.commas(skill.xp)
					+ rank(skill.rank);
			}
			case TOTAL: {
				Object overall = json.get("overall");
				if (!(overall instanceof Map)) {
					return null;
				}
				Map<?, ?> o = (Map<?, ?>) overall;
				return "Level Overall: " + HiscorePlugin.Player.number(o, "level") + " Experience: "
					+ LootTracker.commas(HiscorePlugin.Player.number(o, "xp")) + rank(HiscorePlugin.Player.number(o, "rank"));
			}
			case QUEST_POINTS: {
				List<?> tracked = Json.array(json, "tracked");
				for (int i = 0; i < tracked.size(); i++) {
					if (!(tracked.get(i) instanceof Map)) {
						continue;
					}
					Map<?, ?> t = (Map<?, ?>) tracked.get(i);
					if ("quest".equals(Json.string(t, "key", "")) || squash(Json.string(t, "label", "")).equals("questpoints")) {
						return "Quest points: " + LootTracker.commas(HiscorePlugin.Player.number(t, "value"));
					}
				}
				return null;
			}
			case KILL_COUNT: {
				String want = squash(command.boss);
				List<?> bosses = Json.array(json, "bosses");
				for (int i = 0; i < bosses.size(); i++) {
					if (!(bosses.get(i) instanceof Map)) {
						continue;
					}
					Map<?, ?> b = (Map<?, ?>) bosses.get(i);
					String name = Json.string(b, "name", "");
					if (squash(name).equals(want)) {
						return name + " kill count: " + LootTracker.commas(HiscorePlugin.Player.number(b, "kills"));
					}
				}
				// A boss the game counts and the site has no row for has not been killed; a name
				// that is not one of the game's bosses is a typo, and the line is left alone.
				for (int i = 0; i < BOSSES.length; i++) {
					if (BOSSES[i].equals(command.boss)) {
						return BOSSES[i] + " kill count: 0";
					}
				}
				return null;
			}
			case COLLECTION_LOG: {
				Object log = json.get("collectionLog");
				if (!(log instanceof Map)) {
					return null;
				}
				Map<?, ?> c = (Map<?, ?>) log;
				long total = HiscorePlugin.Player.number(c, "total");
				return "Collection log: " + LootTracker.commas(HiscorePlugin.Player.number(c, "obtained"))
					+ (total > 0 ? "/" + LootTracker.commas(total) : "");
			}
			case COMBAT: {
				Object combat = json.get("combat");
				if (!(combat instanceof Double)) {
					return null;
				}
				// RuneLite's order: attack, strength, defence, hitpoints, ranged, prayer, magic.
				return "Combat Level: " + Math.round((Double) combat)
					+ " A: " + level(player, 0) + " S: " + level(player, 2) + " D: " + level(player, 1)
					+ " H: " + level(player, 3) + " R: " + level(player, 4) + " P: " + level(player, 5)
					+ " M: " + level(player, 6);
			}
			default:
				return null;
		}
	}

	private static HiscorePlugin.Skill skillOf(HiscorePlugin.Player player, int stat) {
		for (int i = 0; i < player.skills.size(); i++) {
			if (player.skills.get(i).stat == stat) {
				return player.skills.get(i);
			}
		}
		return null;
	}

	/** A skill the site did not send is level 1, as it is on a new account. */
	private static int level(HiscorePlugin.Player player, int stat) {
		HiscorePlugin.Skill skill = skillOf(player, stat);
		return skill == null ? 1 : skill.level;
	}

	/** " Rank: 1,234", or nothing for somebody the hiscores do not rank. */
	private static String rank(long rank) {
		return rank > 0 ? " Rank: " + LootTracker.commas(rank) : "";
	}
}
