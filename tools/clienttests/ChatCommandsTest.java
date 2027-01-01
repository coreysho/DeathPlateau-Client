/*
 * Test for the Chat Commands plugin (RuneLite's), driven by tools/clienttests/run_chatcommandstest.py.
 *
 * WHAT THIS GUARDS. Every mistake here still prints a plausible line. "!lvl hp" answered with
 * Hitpoints read from the site's second skill rather than stat 3; a rank of nothing printed as
 * "Rank: 0"; a private message going out looked up under the person it was sent to; three commands
 * from one player as three requests, or one command while the first is out as a second; an answer
 * written into the wrong line because the chat moved while the site was thinking. So the reading
 * and the answering are functions fed the site's body, the cache is driven with a counting fetcher
 * and an executor that runs when told, and the rewrite is done on a real Client's chat buffer and
 * read back line by line.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jagex2.client.Client;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginManager;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.PixFont;

public class ChatCommandsTest {

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	public static void main(String[] args) throws Exception {
		System.out.println("1. what a line asks");
		parsing();
		System.out.println();
		System.out.println("2. the answer");
		answers();
		System.out.println();
		System.out.println("3. who is asking");
		askers();
		System.out.println();
		System.out.println("4. asking the site");
		lookups();
		System.out.println();
		System.out.println("5. the line rewritten");
		throughTheClient();
		System.out.println();
		System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
		System.exit(fails == 0 ? 0 : 1);
	}

	// ---------------------------------------------------------------- 1

	static String parsed(String line) {
		ChatCommands.Command c = ChatCommands.parse(line);
		if (c == null) {
			return "none";
		}
		return c.kind + ":" + c.stat + ":" + c.boss;
	}

	static void parsing() throws Exception {
		check(parsed("!lvl wc").equals("0:8:null"), "!lvl wc is Woodcutting, stat 8");
		check(parsed("!LVL Woodcutting").equals("0:8:null"), "...in any case, by its full name");
		check(parsed("!lvl hp").equals("0:3:null"), "!lvl hp is Hitpoints, stat 3");
		check(parsed("!level att").equals("0:0:null"), "!level is the same command");
		check(parsed("!lvl total").equals("1:-2:null") && parsed("!total").equals("1:-2:null"),
			"!lvl total and !total are the total level");
		check(parsed("!lvl sailing").equals("none"), "a skill this game does not have is no command");
		check(parsed("!lvl").equals("none"), "!lvl with no skill is no command");
		check(parsed("!qp").equals("2:-1:null"), "!qp");
		check(parsed("!qp please").equals("none"), "...but not with words after it");
		check(parsed("!kc kbd").equals("3:-1:King black dragon"), "!kc kbd is the King black dragon, as the game names it");
		check(parsed("!kc zulrah").equals("3:-1:Zulrah"), "!kc zulrah");
		check(parsed("!kc nobody here").equals("3:-1:nobody here"), "a boss it does not know is kept as typed");
		check(parsed("!cl").equals("4:-1:null") && parsed("!log").equals("4:-1:null"), "!cl and RuneLite's !log");
		check(parsed("!cmb").equals("5:-1:null"), "!cmb");
		check(parsed("hello !lvl wc").equals("none"), "a command must start the line");
		check(parsed("lvl wc").equals("none"), "...with its !");

		// RuneLite's short names, each to its skill.
		String[][] aliases = {
			{ "att", "attack" }, { "def", "defence" }, { "str", "strength" }, { "hp", "hitpoints" },
			{ "range", "ranged" }, { "pray", "prayer" }, { "mage", "magic" }, { "cook", "cooking" },
			{ "wc", "woodcutting" }, { "fletch", "fletching" }, { "fish", "fishing" }, { "fm", "firemaking" },
			{ "craft", "crafting" }, { "smith", "smithing" }, { "mine", "mining" }, { "herb", "herblore" },
			{ "agi", "agility" }, { "thief", "thieving" }, { "slay", "slayer" }, { "farm", "farming" },
			{ "rc", "runecraft" }, { "con", "construction" }, { "hunt", "hunter" }
		};
		List<String> wrong = new ArrayList<String>();
		for (String[] a : aliases) {
			int want = HiscorePlugin.Player.statOf(a[1]);
			if (want < 0 || ChatCommands.skill(a[0]) != want || ChatCommands.skill(a[1]) != want) {
				wrong.add(a[0]);
			}
		}
		check(wrong.isEmpty(), "all 23 skills answer to RuneLite's short name and their own" + (wrong.isEmpty() ? "" : " - " + wrong));

		String[][] bosses = {
			{ "jad", "TzTok-Jad" }, { "zammy", "K'ril Tsutsaroth" }, { "bandos", "General Graardor" },
			{ "sara", "Commander Zilyana" }, { "arma", "Kree'arra" }, { "kq", "Kalphite Queen" },
			{ "chaos ele", "Chaos Elemental" }, { "rex", "Dagannoth Rex" }, { "supreme", "Dagannoth Supreme" },
			{ "prime", "Dagannoth Prime" }, { "kbd", "King black dragon" }, { "mole", "Giant Mole" },
			{ "kraken", "Kraken" }, { "snek", "Zulrah" }, { "deranged arch", "Deranged archaeologist" }
		};
		wrong.clear();
		for (String[] b : bosses) {
			if (!b[1].equals(ChatCommands.boss(b[0])) || !b[1].equals(ChatCommands.boss(b[1]))) {
				wrong.add(b[0]);
			}
		}
		check(wrong.isEmpty(), "every boss answers to a short name and its own" + (wrong.isEmpty() ? "" : " - " + wrong));

		File content = new File(new File(System.getProperty("dp.root", ".")).getAbsoluteFile().getParentFile(),
			"DeathPlateau-Content/scripts/bosses/configs/boss_kills.enum");
		if (content.isFile()) {
			String text = new String(Files.readAllBytes(content.toPath()), StandardCharsets.UTF_8);
			String names = text.substring(text.indexOf("[boss_kill_name]"));
			Matcher m = Pattern.compile("\nval=(\\d+),([^\\r\\n]+)").matcher(names);
			List<String> enumNames = new ArrayList<String>();
			while (m.find()) {
				enumNames.add(m.group(2).trim());
			}
			check(enumNames.equals(java.util.Arrays.asList(ChatCommands.BOSSES)),
				"the bosses are boss_kills.enum's, in its order (" + enumNames.size() + ")");
		} else {
			System.out.println("  skip   ../DeathPlateau-Content is not beside this checkout");
		}
	}

	// ---------------------------------------------------------------- 2

	static HiscorePlugin.Player player() {
		return HiscorePlugin.answer("lord fooby", 200, HiscoreTest.BODY).player;
	}

	static String answer(String line) {
		return ChatCommands.answer(ChatCommands.parse(line), player());
	}

	static void answers() {
		check("Level Attack: 87 Experience: 3,972,294 Rank: 2".equals(answer("!lvl att")),
			"!lvl att, in RuneLite's words (" + answer("!lvl att") + ")");
		check("Level Hitpoints: 83 Experience: 2,673,114 Rank: 12".equals(answer("!lvl hp")),
			"!lvl hp is Hitpoints, not whatever the site sent second");
		check("Level Mining: 65 Experience: 449,428".equals(answer("!lvl mining")),
			"a skill with no rank says no rank, rather than Rank: 0");
		check(answer("!lvl smithing") == null, "a skill the site did not send leaves the line alone");
		check("Level Overall: 1601 Experience: 3,014,887,400 Rank: 2".equals(answer("!total")),
			"!total, its experience past two billion unwrapped (" + answer("!total") + ")");
		check("Quest points: 214".equals(answer("!qp")), "!qp");
		HiscorePlugin.Player later = HiscorePlugin.answer("x", 200, "{\"name\":\"X\",\"combat\":3,\"skills\":[],"
			+ "\"tracked\":[{\"key\":\"deaths\",\"label\":\"Deaths\",\"value\":40},"
			+ "{\"key\":\"quest\",\"label\":\"Quest points\",\"value\":7}]}").player;
		check("Quest points: 7".equals(ChatCommands.answer(ChatCommands.parse("!qp"), later)),
			"...found by its key wherever the site lists it, not by being first");
		check("Zulrah kill count: 1,300".equals(answer("!kc snek")), "!kc, as the site names the boss");
		check("King black dragon kill count: 0".equals(answer("!kc kbd")), "a boss the site has no kills for is 0");
		check(answer("!kc nobody here") == null, "a boss that is not one is left alone");
		check("Collection log: 120/803".equals(answer("!cl")), "!cl, out of everything");
		check("Combat Level: 107 A: 87 S: 1 D: 1 H: 83 R: 1 P: 1 M: 1".equals(answer("!cmb")),
			"!cmb in RuneLite's order, with a skill the site left out at 1 (" + answer("!cmb") + ")");
		HiscorePlugin.Answer nobody = HiscorePlugin.answer("Zezima", 404, "{\"error\":\"Nobody is called Zezima.\"}");
		check(ChatCommands.answer(ChatCommands.parse("!lvl att"), nobody.player) == null,
			"somebody the site does not know leaves the line as typed");
		HiscorePlugin.Answer fresh = HiscorePlugin.answer("new", 200,
			"{\"name\":\"New\",\"combat\":3,\"overall\":null,\"skills\":[],\"tracked\":[],\"bosses\":[]}");
		check(ChatCommands.answer(ChatCommands.parse("!total"), fresh.player) == null
			&& ChatCommands.answer(ChatCommands.parse("!qp"), fresh.player) == null
			&& ChatCommands.answer(ChatCommands.parse("!cl"), fresh.player) == null,
			"an account not on the hiscores yet leaves !total, !qp and !cl alone");
	}

	// ---------------------------------------------------------------- 3

	static void askers() {
		check("Lord Fooby".equals(ChatCommands.asker("@cr1@Lord Fooby", 2, "Me")), "a public line is the sender's, crown off");
		check("Lord Fooby".equals(ChatCommands.asker("@cr2@@cr7@Lord Fooby", 3, "Me")), "...and any number of icons");
		check("Me".equals(ChatCommands.asker("Lord Fooby", 6, "Me")), "a private message going OUT is yours, not its recipient's");
		boolean types = ChatCommands.isChat(2) && ChatCommands.isChat(1) && ChatCommands.isChat(3) && ChatCommands.isChat(7)
			&& ChatCommands.isChat(6) && ChatCommands.isChat(11);
		check(types, "public, private in and out, and clan chat are where commands come from");
		check(!ChatCommands.isChat(0) && !ChatCommands.isChat(4) && !ChatCommands.isChat(8),
			"a game message, a trade or a duel request never is");
	}

	// ---------------------------------------------------------------- 4

	/** Holds what it is given until told to run it. */
	static final class Later implements Executor {

		final List<Runnable> queued = new ArrayList<Runnable>();
		boolean refuse;

		public void execute(Runnable r) {
			if (this.refuse) {
				throw new java.util.concurrent.RejectedExecutionException("stopped");
			}
			this.queued.add(r);
		}

		void runAll() {
			List<Runnable> now = new ArrayList<Runnable>(this.queued);
			this.queued.clear();
			for (Runnable r : now) {
				r.run();
			}
		}
	}

	static final List<String> asked = new ArrayList<String>();

	static final ChatLookups.Fetcher COUNTING = new ChatLookups.Fetcher() {

		public HiscorePlugin.Answer fetch(String name) {
			synchronized (asked) {
				asked.add(name);
			}
			return HiscorePlugin.answer(name, 200, HiscoreTest.BODY);
		}
	};

	static void lookups() {
		asked.clear();
		Later later = new Later();
		ChatLookups lookups = new ChatLookups(COUNTING, later);
		long t = 1000000L;
		lookups.ask("Lord Fooby", "first", t);
		lookups.ask("lord_fooby", "second", t + 10);
		lookups.ask("LORD  FOOBY", "third", t + 20);
		check(later.queued.size() == 1 && lookups.inFlight() == 1,
			"three commands from one player before the site answers are one request (" + later.queued.size() + ")");
		check(lookups.drain(t + 30).isEmpty(), "...and nothing is answered before the site is");
		later.runAll();
		List<ChatLookups.Ready> got = lookups.drain(t + 40);
		check(got.size() == 3 && "first".equals(got.get(0).waiter) && "third".equals(got.get(2).waiter),
			"...then all three lines get the one answer, in order");
		check(got.size() == 3 && got.get(0).answer.player != null, "...and it is the player");
		check(lookups.inFlight() == 0, "nothing is left in flight");

		lookups.ask("Lord Fooby", "fourth", t + 50000);
		check(later.queued.isEmpty(), "inside a minute the kept answer is used, and nobody is asked");
		got = lookups.drain(t + 50001);
		check(got.size() == 1 && "fourth".equals(got.get(0).waiter), "...and it is handed over on the next tick");

		lookups.ask("Lord Fooby", "fifth", t + 40 + ChatLookups.FRESH_MS);
		check(later.queued.size() == 1, "a minute on, the site is asked again");
		lookups.ask("Zezima", "other", t + 40 + ChatLookups.FRESH_MS);
		check(later.queued.size() == 2, "another player is a request of their own");
		later.runAll();
		got = lookups.drain(t + 41 + ChatLookups.FRESH_MS);
		check(got.size() == 2, "both answered");
		check(asked.size() == 3 && asked.get(0).equals("Lord Fooby") && asked.get(2).equals("Zezima"),
			"three requests in all, for the name as the game writes it: " + asked);

		Later stopped = new Later();
		stopped.refuse = true;
		ChatLookups dead = new ChatLookups(COUNTING, stopped);
		dead.ask("Lord Fooby", "lost", t);
		check(dead.inFlight() == 0 && dead.drain(t + 1).isEmpty(), "a stopped plugin's request is dropped, not left waiting forever");
		dead.ask("Lord Fooby", "lost again", t + 2);
		check(dead.inFlight() == 0, "...and the next one is not refused for being in flight");
	}

	// ---------------------------------------------------------------- 5

	static Client client;

	/** Six pixels a character: enough for the chat to wrap at a width the test can predict. */
	static final class Measuring extends PixFont {

		public int stringWidTag(String str) {
			return str == null ? 0 : str.length() * 6;
		}

		public int stringWid(String str) {
			return str == null ? 0 : str.length() * 6;
		}
	}

	static void throughTheClient() throws Exception {
		try {
			client = new Client();
		} catch (Throwable error) {
			System.out.println("  skip   no display to build a client on (" + error + ")");
			return;
		}
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Me";

		// The buffer alone first, with no plugin: a line found by its number and rewritten.
		client.addMessage("@cr1@Lord Fooby", "!lvl att", 2);
		int id = client.lastMessageId;
		client.addMessage("", "Welcome to Death Plateau.", 0);
		client.addMessage("Zezima", "hi", 2);
		check(client.replaceMessage(id, "Level Attack: 87"), "a line is found by its number after two more have come in");
		check("Level Attack: 87".equals(client.messageText[2]) && "@cr1@Lord Fooby".equals(client.messageSender[2])
			&& client.messageType[2] == 2, "...rewritten where it is, still Lord Fooby's and still public chat");
		check("hi".equals(client.messageText[0]) && "Welcome to Death Plateau.".equals(client.messageText[1]),
			"...and the lines after it are where they were");

		// Wrapped lines: a long message in, a short answer out, and the other way round.
		client.fontPlain12 = new Measuring();
		client.addMessage("Old", "the line before", 2);
		StringBuilder longText = new StringBuilder("!kc");
		while (longText.length() < 160) {
			longText.append(" word");
		}
		client.addMessage("Lord Fooby", longText.toString(), 2);
		int longId = client.lastMessageId;
		client.addMessage("New", "the line after", 2);
		int lines = 0;
		for (int i = 0; i < 100; i++) {
			lines += client.messageText[i] != null && "Lord Fooby".equals(client.messageSender[i]) && i < 5 ? 1 : 0;
		}
		check(lines >= 2, "a long line goes in as " + lines + " lines");
		check(client.replaceMessage(longId, "Zulrah kill count: 5"), "...and is rewritten");
		check("the line after".equals(client.messageText[0]) && "Zulrah kill count: 5".equals(client.messageText[1])
			&& !client.messageCont[1] && "the line before".equals(client.messageText[2]),
			"...as one line, between the lines that were either side of it");
		String answer = "Combat Level: 107 A: 87 S: 99 D: 99 H: 83 R: 99 P: 77 M: 99 and a good deal more besides that";
		check(client.replaceMessage(longId, answer), "a longer answer is wrapped again");
		check("the line after".equals(client.messageText[0]) && client.messageCont[1] && !client.messageCont[2]
			&& "the line before".equals(client.messageText[3])
			&& (client.messageText[2] + " " + client.messageText[1]).equals(answer),
			"...into two lines in order, the second marked as carrying on");
		for (int i = 0; i < 100; i++) {
			client.addMessage("", "spam " + i, 0);
		}
		check(!client.replaceMessage(longId, "too late"), "a line that has scrolled out of the hundred cannot be rewritten");
		client.fontPlain12 = null;

		// The plugin, through the real manager.
		PixFont font = new PixFont() {
		};
		PluginManager manager = new PluginManager(client, font, font, font);
		manager.reload();
		PluginManager.Entry entry = null;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.isEnabled() && !"chat-commands".equals(e.key)) {
				manager.setEnabled(e, false);
			}
			if ("chat-commands".equals(e.key)) {
				entry = e;
			}
		}
		check(entry != null && entry.isEnabled(), "Chat commands is built in and on, as RuneLite's is");
		if (entry == null) {
			return;
		}
		ChatCommandsPlugin plugin = (ChatCommandsPlugin) field(PluginManager.Entry.class, entry, "plugin");
		asked.clear();
		plugin.fetcher = COUNTING;
		client.plugins = manager;
		manager.onClientTick(1);

		client.addMessage("@cr1@Lord Fooby", "!lvl att", 2);
		client.addMessage("Recipient", "!kc snek", 6);
		client.addMessage("", "!lvl att", 0);
		client.addMessage("Zezima", "!qp", 11);
		for (int i = 0; i < 100 && !(asked.size() >= 3 && plugin.inFlight() == 0); i++) {
			Thread.sleep(20);
			manager.onClientTick(2 + i);
		}
		manager.onClientTick(200);
		check("Level Attack: 87 Experience: 3,972,294 Rank: 2".equals(client.messageText[3])
			&& "@cr1@Lord Fooby".equals(client.messageSender[3]), "\"!lvl att\" in public chat becomes Lord Fooby's level (" + client.messageText[3] + ")");
		check("Zulrah kill count: 1,300".equals(client.messageText[2]), "a private message going out is answered with your own count");
		check("!lvl att".equals(client.messageText[1]), "a game message saying the same is left alone");
		check("Quest points: 214".equals(client.messageText[0]), "a clan line is answered");
		check(asked.contains("Lord Fooby") && asked.contains("Me") && asked.contains("Zezima") && asked.size() == 3
			&& !asked.contains("Recipient"),
			"the site was asked about the sender each time, once each: " + asked);

		setBool(entry, "lvl", false);
		client.addMessage("Zezima", "!lvl att", 2);
		for (int i = 0; i < 10; i++) {
			Thread.sleep(10);
			manager.onClientTick(300 + i);
		}
		check("!lvl att".equals(client.messageText[0]), "with the level command switched off the line is left as typed");
		manager.setEnabled(entry, false);
		client.plugins = null;
	}

	static void setBool(PluginManager.Entry entry, String key, boolean value) {
		for (PluginConfig.Item item : entry.getConfig().getItems()) {
			if (item.key.equals(key)) {
				check(entry.getConfig().set(item, Boolean.toString(value)), "the " + key + " setting takes " + value);
				return;
			}
		}
		check(false, "there is a " + key + " setting");
	}

	static Object field(Class<?> type, Object target, String name) throws Exception {
		Field f = type.getDeclaredField(name);
		f.setAccessible(true);
		return f.get(target);
	}
}
