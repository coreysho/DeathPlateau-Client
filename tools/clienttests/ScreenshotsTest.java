/*
 * Test for the Screenshot plugin (RuneLite's), driven by tools/clienttests/run_screenshotstest.py.
 *
 * WHAT THIS GUARDS. Every way this plugin goes wrong is silent. A pattern a word off the content's
 * message never fires, and nobody notices the screenshot that was not taken. A shot taken the moment
 * the message arrives is a picture of the frame before the level-up box. A Barrows window reopened
 * after a fight is a second "chest". A name with a slash in it writes outside the folder. And the
 * client's half - the frame copied while the fixed layout draws its areas one at a time - can hand
 * over a picture with the chatbox missing, which looks like a screenshot until you look for the box.
 *
 * So the rules (ScreenshotRules) are fed the content's own words - read out of ../DeathPlateau-Content
 * where it is beside this checkout - and their timing is stepped a tick at a time; the file is
 * written and read back pixel for pixel; and the capture is driven through a real Client and the
 * real PluginManager, with areas drawn through PixMap the way the fixed layout draws them.
 */
package jagex2.client.plugin.builtin;

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import jagex2.client.Client;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.event.LootReceived;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.PixFont;
import jagex2.graphics.PixMap;

public class ScreenshotsTest {

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	/** The game as the rules see it, set by hand. */
	static final class FakeGame implements ScreenshotRules.Game {

		int viewport = -1;
		int chat = -1;
		int level = 60;
		String questLine = "";
		String barrowsSubtitle = "";

		public int viewportInterface() {
			return this.viewport;
		}

		public int chatInterface() {
			return this.chat;
		}

		public int baseLevel(int stat) {
			return this.level;
		}

		public String interfaceText(int comId) {
			if (comId == ScreenshotRules.QUEST_SCROLL_NAME) {
				return this.questLine;
			}
			if (comId == ScreenshotRules.BARROWS_SUBTITLE) {
				return this.barrowsSubtitle;
			}
			return "";
		}

		public String objName(int objId) {
			return objId == 1149 ? "Dragon med helm" : objId == 892 ? "Rune arrow" : "Bones";
		}

		public long objValue(int objId) {
			return objId == 1149 ? 150000 : objId == 892 ? 40000 : 1;
		}
	}

	/** Every setting on, the threshold at 100k, unless a test turns one off. */
	static final class Switches implements ScreenshotRules.Switches {

		boolean[] off = new boolean[16];
		int threshold = 100000;

		public boolean on(int kind) {
			return !this.off[kind];
		}

		public int valuableThreshold() {
			return this.threshold;
		}
	}

	static File content;

	public static void main(String[] args) throws Exception {
		String root = System.getProperty("dp.root", ".");
		content = new File(new File(root).getAbsoluteFile().getParentFile(), "DeathPlateau-Content");
		if (!new File(content, "scripts").isDirectory()) {
			content = null;
		}

		System.out.println("1. what is a screenshot");
		messages();
		System.out.println();
		System.out.println("2. waiting for the picture");
		timing();
		System.out.println();
		System.out.println("3. quests, caskets and chests");
		windows();
		System.out.println();
		System.out.println("4. drops and settings");
		drops();
		System.out.println();
		System.out.println("5. the content's own words");
		contentWords();
		System.out.println();
		System.out.println("6. the file");
		files();
		System.out.println();
		System.out.println("7. through the client");
		throughTheClient();

		System.out.println();
		System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
		System.exit(fails == 0 ? 0 : 1);
	}

	// ---------------------------------------------------------------- helpers

	/** Ticks until something is due, up to a limit; the shots and the tick they came on. */
	static List<ScreenshotRules.Shot> run(ScreenshotRules rules, FakeGame game, int ticks) {
		List<ScreenshotRules.Shot> out = new ArrayList<ScreenshotRules.Shot>();
		for (int i = 0; i < ticks; i++) {
			out.addAll(rules.tick(game));
		}
		return out;
	}

	/** The one shot a message makes, as "folder/name", or what came instead. */
	static String one(String message) {
		ScreenshotRules rules = new ScreenshotRules(new Switches());
		rules.chat(message, 0);
		List<ScreenshotRules.Shot> shots = run(rules, new FakeGame(), ScreenshotRules.WAIT_TICKS + 5);
		return shots.size() == 1 ? shots.get(0).toString() : shots.size() + " shots";
	}

	static String label(String s) {
		return s.length() > 48 ? s.substring(0, 48) + "..." : s;
	}

	// ---------------------------------------------------------------- 1

	static void messages() {
		check(one("Congratulations, you just advanced a woodcutting level.").equals("Levels/Woodcutting(60)"),
			"a level up is Levels/Woodcutting(60), at the level the game now says");
		check(one("Congratulations, you just advanced an attack level.").equals("Levels/Attack(60)"),
			"...and \"an attack\" reads as attack");
		check(one("Congratulations, you just advanced an fletching level.").equals("Levels/Fletching(60)"),
			"...and the content's own \"an fletching\" still matches");
		check(one("Your Zulrah kill count is: 1300.").equals("Boss Kills/Zulrah(1300)"),
			"a boss kill count is Boss Kills/Zulrah(1300)");
		check(one("Your King black dragon kill count is: 1,024.").equals("Boss Kills/King black dragon(1024)"),
			"...with a name of several words and a count with a comma");
		check(one("New item added to your collection log: @dre@Abyssal whip").equals("Collection Log/Collection log (Abyssal whip)"),
			"a collection log entry, with the colour tag taken off the name");
		check(one("Oh dear you are dead!").equals("Deaths/Death"), "a death");
		check(one("You have a funny feeling like you're being followed.").equals("Pets/Pet"), "a pet");
		check(one("You feel something weird sneaking into your backpack.").equals("Pets/Pet"), "...one into the pack");
		check(one("You have a funny feeling like you would have been followed...").equals("Pets/Pet"),
			"...one you already had");
		check(one("You have a funny feeling like you're being followed, but you have no room for it.").equals("Pets/Pet"),
			"...and one sent to Probita");
		check(one("Your pet is waiting for you at Probita's in East Ardougne.").equals("0 shots"),
			"...but the line after that one is not a second pet");
		check(one("With a crushing blow you finish Zezima.").equals("PvP Kills/Kill"), "a player killed");
		check(one("Zezima has won a free ticket to Lumbridge.").equals("PvP Kills/Kill"), "...in another of the eleven");
		check(one("Well done! You have defeated Zezima!").equals("Duels/Duel won"), "a duel won");
		check(one("You have defeated Zezima.").equals("PvP Kills/Kill"),
			"\"You have defeated X.\" is a kill, not the duel's \"Well done!\" line");
		check(one("Welcome to Death Plateau.").equals("0 shots"), "an ordinary message is nothing");

		// Somebody saying it is not the game saying it.
		ScreenshotRules rules = new ScreenshotRules(new Switches());
		rules.chat("Oh dear you are dead!", 2);
		rules.chat("Congratulations, you just advanced a woodcutting level.", 3);
		rules.chat("Your Zulrah kill count is: 5.", 11);
		check(run(rules, new FakeGame(), ScreenshotRules.WAIT_TICKS + 5).isEmpty(),
			"the same words in public, private or clan chat take no picture");
	}

	// ---------------------------------------------------------------- 2

	static void timing() {
		// The box opens a few ticks after the message: nothing before it, the shot SETTLE after it.
		ScreenshotRules rules = new ScreenshotRules(new Switches());
		FakeGame game = new FakeGame();
		rules.chat("Congratulations, you just advanced a mining level.", 0);
		check(run(rules, game, 4).isEmpty(), "a level up waits for its box rather than shooting the frame before it");
		game.chat = 4416; // levelup_mining, pack/interface.pack:3877
		game.level = 61;
		List<ScreenshotRules.Shot> early = run(rules, game, ScreenshotRules.SETTLE);
		List<ScreenshotRules.Shot> due = run(rules, game, 1);
		check(early.isEmpty() && due.size() == 1,
			"...and is taken " + ScreenshotRules.SETTLE + " ticks after the box is up, so a finished frame has it");
		check(due.size() == 1 && due.get(0).name.equals("Mining(61)"), "...at the level the box is for");

		// The box switched off (options tab, levelup.rs2:75): taken anyway, once the wait runs out.
		rules = new ScreenshotRules(new Switches());
		game = new FakeGame();
		rules.chat("Congratulations, you just advanced a mining level.", 0);
		List<ScreenshotRules.Shot> before = run(rules, game, ScreenshotRules.WAIT_TICKS - 1);
		List<ScreenshotRules.Shot> at = run(rules, game, 1);
		check(before.isEmpty() && at.size() == 1,
			"with the level-up box turned off it is taken after " + ScreenshotRules.WAIT_TICKS + " ticks, not never");

		// Two of the same skill before the picture: one picture.
		rules = new ScreenshotRules(new Switches());
		rules.chat("Congratulations, you just advanced a mining level.", 0);
		rules.chat("Congratulations, you just advanced a mining level.", 0);
		rules.chat("Congratulations, you just advanced a smithing level.", 0);
		check(run(rules, new FakeGame(), ScreenshotRules.WAIT_TICKS + 1).size() == 2,
			"two levels in one skill at once are one picture; another skill is its own");

		// Something with nothing to wait for still waits for a finished frame.
		rules = new ScreenshotRules(new Switches());
		rules.chat("Oh dear you are dead!", 0);
		check(run(rules, new FakeGame(), ScreenshotRules.SETTLE).isEmpty()
			&& run(rules, new FakeGame(), 1).size() == 1, "a death is taken " + ScreenshotRules.SETTLE + " ticks on, not that frame");

		// The hotkey.
		rules = new ScreenshotRules(new Switches());
		rules.manual();
		List<ScreenshotRules.Shot> hot = run(rules, new FakeGame(), ScreenshotRules.SETTLE + 1);
		check(hot.size() == 1 && hot.get(0).folder.equals("") && hot.get(0).name.equals(""),
			"the hotkey's picture goes in the account's own folder with no name before the date");

		rules = new ScreenshotRules(new Switches());
		rules.chat("Oh dear you are dead!", 0);
		rules.reset();
		check(run(rules, new FakeGame(), ScreenshotRules.WAIT_TICKS).isEmpty(), "a logout forgets what was waiting");
	}

	// ---------------------------------------------------------------- 3

	static void windows() {
		ScreenshotRules rules = new ScreenshotRules(new Switches());
		FakeGame game = new FakeGame();
		game.viewport = ScreenshotRules.QUEST_SCROLL;
		game.questLine = "You have completed the\\nRegicide Quest!";
		rules.chat("Congratulations! Quest complete!", 0);
		List<ScreenshotRules.Shot> q = run(rules, game, ScreenshotRules.SETTLE + 1);
		check(q.size() == 1 && q.get(0).toString().equals("Quests/Quest(Regicide)"),
			"a quest is Quests/Quest(Regicide), read off the scroll (" + q + ")");

		rules = new ScreenshotRules(new Switches());
		game = new FakeGame();
		game.viewport = ScreenshotRules.QUEST_SCROLL;
		game.questLine = "You have completed the\\nRegicide Quest!";
		rules.chat("Congratulations! You've helped a lonely troll find love. Quest complete!", 0);
		q = run(rules, game, ScreenshotRules.SETTLE + 1);
		check(q.size() == 1 && q.get(0).name.equals("Quest(Regicide)"), "...Troll Romance's own line counts too");

		rules = new ScreenshotRules(new Switches());
		rules.chat("Congratulations! Quest complete!", 0);
		q = run(rules, new FakeGame(), ScreenshotRules.WAIT_TICKS + 1);
		check(q.size() == 1 && q.get(0).name.equals("Quest"), "with no scroll to read it is plain Quest, not lost");

		check("Regicide".equals(ScreenshotRules.questName("You have completed the\\nRegicide Quest!")), "\"the ... Quest!\"");
		check("Desert Treasure".equals(ScreenshotRules.questName("You have completed\\nDesert Treasure!")), "\"completed\\n...!\"");
		check("Digsite".equals(ScreenshotRules.questName("You have finished the Digsite Quest.")), "\"finished the ... Quest.\"");
		check("Gertrude's Cat".equals(ScreenshotRules.questName("You have completed Gertrude's Cat.")), "\"completed ....\"");
		check("Between a Rock...".equals(ScreenshotRules.questName("You have completed\\nBetween a Rock...!")),
			"a name that ends in dots keeps them");
		check(ScreenshotRules.questName("Select a Combat Spell") == null, "text that is not a quest line is no quest");

		// A casket: the window, then the count a tick later.
		rules = new ScreenshotRules(new Switches());
		game = new FakeGame();
		rules.loot(new LootReceived(LootReceived.EVENT, "Clue scroll (medium)", 0, null), game);
		game.viewport = ScreenshotRules.CLUE_REWARD;
		run(rules, game, 1);
		rules.chat("You have completed 12 medium Treasure Trails.", 0);
		List<ScreenshotRules.Shot> c = run(rules, game, ScreenshotRules.SETTLE + 1);
		check(c.size() == 1 && c.get(0).toString().equals("Clue Scroll Rewards/Medium(12)"),
			"a casket is Clue Scroll Rewards/Medium(12), with the count that came after the window (" + c + ")");
		check(run(rules, game, 200).isEmpty(), "the window staying open is still one casket");

		rules = new ScreenshotRules(new Switches());
		game = new FakeGame();
		rules.loot(new LootReceived(LootReceived.EVENT, "Clue scroll (hard)", 0, null), game);
		game.viewport = ScreenshotRules.CLUE_REWARD;
		c = run(rules, game, ScreenshotRules.SETTLE + 1);
		check(c.size() == 1 && c.get(0).name.equals("Hard"), "with only the loot line it is named for the tier");

		rules = new ScreenshotRules(new Switches());
		game = new FakeGame();
		rules.chat("You have completed 3 easy Treasure Trails.", 0);
		run(rules, game, ScreenshotRules.CLUE_MEMORY + 1);
		game.viewport = ScreenshotRules.CLUE_REWARD;
		c = run(rules, game, ScreenshotRules.SETTLE + 1);
		check(c.size() == 1 && c.get(0).name.equals("Clue scroll"), "an old casket's count is not given to a new one");

		// Barrows: a new chest, and the same window reopened.
		rules = new ScreenshotRules(new Switches());
		game = new FakeGame();
		game.viewport = ScreenshotRules.BARROWS_CHEST;
		game.barrowsSubtitle = "3 rolls at 540 reward potential";
		List<ScreenshotRules.Shot> b = run(rules, game, ScreenshotRules.SETTLE + 1);
		check(b.size() == 1 && b.get(0).toString().equals("Boss Kills/Barrows"), "a Barrows chest is Boss Kills/Barrows");
		game.viewport = -1;
		run(rules, game, 5);
		game.viewport = ScreenshotRules.BARROWS_CHEST;
		game.barrowsSubtitle = "what you have not taken yet";
		check(run(rules, game, ScreenshotRules.WAIT_TICKS).isEmpty(),
			"the chest's window reopened after an interruption is not a second chest");
	}

	// ---------------------------------------------------------------- 4

	static List<LootReceived.Item> items(int... idCount) {
		List<LootReceived.Item> out = new ArrayList<LootReceived.Item>();
		for (int i = 0; i + 1 < idCount.length; i += 2) {
			out.add(new LootReceived.Item(idCount[i], idCount[i + 1]));
		}
		return out;
	}

	static String drop(Switches switches, String type, List<LootReceived.Item> items) {
		ScreenshotRules rules = new ScreenshotRules(switches);
		FakeGame game = new FakeGame();
		rules.loot(new LootReceived(type, "Black dragon", 227, items), game);
		List<ScreenshotRules.Shot> shots = run(rules, game, ScreenshotRules.SETTLE + 1);
		return shots.size() == 1 ? shots.get(0).toString() : shots.size() + " shots";
	}

	static void drops() {
		Switches on = new Switches();
		check(drop(on, LootReceived.NPC, items(526, 1, 1149, 1)).equals("Valuable Drops/Valuable drop Dragon med helm"),
			"an item worth 150,000 over a 100,000 threshold is a valuable drop, named for it");
		check(drop(on, LootReceived.NPC, items(892, 3)).equals("Valuable Drops/Valuable drop 3 x Rune arrow"),
			"a stack is valued whole: 3 x 40,000 is over the line");
		check(drop(on, LootReceived.NPC, items(892, 2)).equals("0 shots"), "...and 2 x 40,000 is not");
		check(drop(on, LootReceived.NPC, items(1149, 1, 892, 3)).equals("Valuable Drops/Valuable drop Dragon med helm"),
			"two valuable items in one kill are one picture, named for the better");
		check(drop(on, LootReceived.EVENT, items(1149, 1)).equals("0 shots"), "a casket's loot is a reward, not a drop");
		check(drop(on, LootReceived.PLAYER, items(1149, 1)).equals("0 shots"),
			"a player's loot is a PvP kill, not a drop, as RuneLite's valuable drops are an npc's");
		Switches low = new Switches();
		low.threshold = 80000;
		check(drop(low, LootReceived.NPC, items(892, 2)).equals("Valuable Drops/Valuable drop 2 x Rune arrow"),
			"the threshold is the setting's");

		// Each setting switches its own kind off, and only its own.
		String[] msgs = {
			"Congratulations, you just advanced a woodcutting level.", null, null,
			"You have a funny feeling like you're being followed.", "Your Zulrah kill count is: 5.", null,
			"Oh dear you are dead!", "With a crushing blow you finish Zezima.", "Well done! You have defeated Zezima!",
			"New item added to your collection log: Abyssal whip"
		};
		boolean each = true;
		for (int kind = 0; kind < msgs.length; kind++) {
			if (msgs[kind] == null) {
				continue;
			}
			Switches s = new Switches();
			s.off[kind] = true;
			ScreenshotRules rules = new ScreenshotRules(s);
			for (int m = 0; m < msgs.length; m++) {
				if (msgs[m] != null) {
					rules.chat(msgs[m], 0);
				}
			}
			List<ScreenshotRules.Shot> shots = run(rules, new FakeGame(), ScreenshotRules.WAIT_TICKS + 1);
			boolean missing = true;
			for (ScreenshotRules.Shot shot : shots) {
				if (shot.kind == kind) {
					missing = false;
				}
			}
			if (!missing || shots.size() != 6) {
				each = false;
				System.out.println("         setting " + kind + " off left " + shots);
			}
		}
		check(each, "each of the seven message settings turns off its own pictures and leaves the rest");
		Switches off = new Switches();
		off.off[ScreenshotRules.VALUABLE] = true;
		check(drop(off, LootReceived.NPC, items(1149, 1)).equals("0 shots"), "valuable drops switched off");
		ScreenshotRules rules = new ScreenshotRules(on);
		Switches noRewards = new Switches();
		noRewards.off[ScreenshotRules.REWARD] = true;
		rules = new ScreenshotRules(noRewards);
		FakeGame game = new FakeGame();
		game.viewport = ScreenshotRules.BARROWS_CHEST;
		game.barrowsSubtitle = "3 rolls at 540 reward potential";
		check(run(rules, game, ScreenshotRules.SETTLE + 1).isEmpty(), "rewards switched off: no chest");
		noRewards = new Switches();
		noRewards.off[ScreenshotRules.QUEST] = true;
		rules = new ScreenshotRules(noRewards);
		game.viewport = ScreenshotRules.QUEST_SCROLL;
		rules.chat("Congratulations! Quest complete!", 0);
		check(run(rules, game, ScreenshotRules.WAIT_TICKS + 1).isEmpty(), "quests switched off: no scroll");
	}

	// ---------------------------------------------------------------- 5

	static String read(String path) throws Exception {
		return new String(Files.readAllBytes(new File(content, path).toPath()), StandardCharsets.UTF_8);
	}

	static void contentWords() throws Exception {
		if (content == null) {
			System.out.println("  skip   ../DeathPlateau-Content is not beside this checkout");
			return;
		}
		// Every skill's level-up message, as levelup.dbrow writes it.
		String dbrow = read("scripts/levelup/configs/levelup.dbrow");
		Matcher m = Pattern.compile("data=message,\"([^\"]+)\"").matcher(dbrow);
		int n = 0;
		List<String> missed = new ArrayList<String>();
		while (m.find()) {
			n++;
			String shot = one(m.group(1));
			if (!shot.startsWith("Levels/") || !shot.endsWith("(60)")) {
				missed.add(m.group(1));
			}
		}
		check(n >= 23 && missed.isEmpty(), "all " + n + " level-up messages in levelup.dbrow are level ups" + (missed.isEmpty() ? "" : " - missed " + missed));

		// The kill count line and the collection log line, as the scripts build them.
		String kills = read("scripts/bosses/scripts/boss_kills.rs2");
		check(kills.indexOf("mes(\"Your <enum(int, string, boss_kill_name, $slot)> kill count is: <tostring(") >= 0,
			"boss_kills.rs2 still says \"Your <boss> kill count is: <n>.\"");
		check(read("scripts/collection_log/scripts/collection_log.rs2").indexOf("mes(\"New item added to your collection log: ") >= 0,
			"collection_log.rs2 still says \"New item added to your collection log: \"");
		check(read("scripts/player/scripts/death.rs2").indexOf("mes(\"" + ScreenshotRules.DEATH_TEXT + "\")") >= 0,
			"death.rs2 still says \"" + ScreenshotRules.DEATH_TEXT + "\"");
		String follower = read("scripts/npc/scripts/follower.rs2");
		boolean pets = true;
		for (String pet : ScreenshotRules.PET_TEXTS) {
			pets &= follower.indexOf("mes(\"" + pet + "\")") >= 0;
		}
		check(pets, "follower.rs2 still says each of the " + ScreenshotRules.PET_TEXTS.length + " pet lines");

		// Every one of the killer's lines, as pvp_combat.rs2 writes it.
		String pvp = read("scripts/skill_combat/scripts/pvp/pvp_combat.rs2");
		Matcher lines = Pattern.compile("\\.mes ?\\(\"([^\"]*<displayname>[^\"]*)\"\\)").matcher(pvp);
		int kills2 = 0;
		List<String> unread = new ArrayList<String>();
		while (lines.find()) {
			kills2++;
			String said = lines.group(1).replace("<displayname>", "Zezima");
			if (!one(said).equals("PvP Kills/Kill")) {
				unread.add(lines.group(1));
			}
		}
		check(kills2 >= 11 && unread.isEmpty(), "all " + kills2 + " of pvp_combat.rs2's kill lines are kills" + (unread.isEmpty() ? "" : " - missed " + unread));

		// Every quest's scroll line, as each quest passes it to ~send_quest_complete.
		List<String> bad = new ArrayList<String>();
		int quests = 0;
		List<File> files = new ArrayList<File>();
		walk(new File(content, "scripts"), files);
		Pattern call = Pattern.compile("~send_quest_complete\\([^\\n]*?\"(You ha[^\"]*)\"");
		for (File f : files) {
			String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
			Matcher q = call.matcher(text);
			while (q.find()) {
				quests++;
				// As the client is sent it: the source's escaped backslash arrives as one, so the
				// line holds the two characters backslash and n where the scroll breaks it.
				String name = ScreenshotRules.questName(q.group(1).replace("\\\\", "\\"));
				if (name == null || name.length() == 0 || name.startsWith("You ") || name.endsWith("Quest") || name.endsWith("!")
					|| name.startsWith("the ") || name.indexOf('\\') >= 0) {
					bad.add(q.group(1) + " -> " + name);
				}
			}
		}
		check(quests >= 100 && bad.isEmpty(), "every one of " + quests + " quests' scroll lines gives a clean name" + (bad.isEmpty() ? "" : " - " + bad));

		// The ids, against interface.pack.
		String pack = read("pack/interface.pack");
		check(pack.indexOf("\n12140=inter_238\n") >= 0 && pack.indexOf("\n12144=inter_238:com_3\n") >= 0,
			"12140 is inter_238 and 12144 its com_3, in interface.pack");
		check(pack.indexOf("\n6960=trail_reward\n") >= 0, "6960 is trail_reward");
		check(pack.indexOf("\n20200=barrows_chest\n") >= 0 && pack.indexOf("\n20276=barrows_chest:subtitle\n") >= 0,
			"20200 is barrows_chest and 20276 its subtitle");
		String quests2 = read("scripts/general/scripts/quests.rs2");
		check(quests2.indexOf("if_settext(inter_238:com_3, $questmessage);") >= 0 && quests2.indexOf("if_openmain(inter_238);") >= 0,
			"quests.rs2 still writes the quest's line into com_3 and opens inter_238");
		String barrows = read("scripts/areas/area_barrows/scripts/barrows_chest.rs2");
		check(barrows.indexOf("reward potential\");") >= 0 && barrows.indexOf("\"what you have not taken yet\"") >= 0,
			"barrows_chest.rs2 still tells a new chest from a reopened one in the subtitle");
	}

	static void walk(File dir, List<File> out) {
		File[] list = dir.listFiles();
		if (list == null) {
			return;
		}
		for (File f : list) {
			if (f.isDirectory()) {
				walk(f, out);
			} else if (f.getName().endsWith(".rs2")) {
				out.add(f);
			}
		}
	}

	// ---------------------------------------------------------------- 6

	static Date when() {
		Calendar c = Calendar.getInstance();
		c.set(2026, Calendar.NOVEMBER, 28, 14, 3, 22);
		return c.getTime();
	}

	static void files() throws Exception {
		check(ScreenshotRules.fileName("Woodcutting(60)", when()).equals("Woodcutting(60) 2026-11-28_14-03-22"),
			"RuneLite's name: \"Woodcutting(60) 2026-11-28_14-03-22\"");
		check(ScreenshotRules.fileName("", when()).equals("2026-11-28_14-03-22"), "the hotkey's is the date alone");
		check(ScreenshotRules.fileName("Quest(What: a/b?)", when()).equals("Quest(What_ a_b_) 2026-11-28_14-03-22"),
			"characters a file name cannot hold become underscores");
		check("Lord Fooby".equals(ScreenshotRules.accountFolder("Lord Fooby")), "the account folder is the display name");
		check("Lord Fooby".equals(ScreenshotRules.accountFolder("Lord Fooby")), "...with the game's no-break space as a space");
		String climb = ScreenshotRules.accountFolder("../../evil");
		check(climb != null && climb.indexOf('.') < 0 && climb.indexOf('/') < 0, "a name cannot climb out of the folder (" + climb + ")");
		check(ScreenshotRules.accountFolder("") == null && ScreenshotRules.accountFolder("...") == null,
			"no name is no folder, and no picture");

		File root = Files.createTempDirectory("shots").toFile();
		BufferedImage image = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < 30; y++) {
			for (int x = 0; x < 40; x++) {
				image.setRGB(x, y, x * 6 << 16 | y * 8 << 8 | 0x33);
			}
		}
		ScreenshotRules.Shot shot = new ScreenshotRules.Shot(ScreenshotRules.LEVEL, "Levels", "Woodcutting(60)");
		String[] done = ScreenshotPlugin.write(image, root, "Lord Fooby", shot, when());
		File file = new File(root, "Lord Fooby/Levels/Woodcutting(60) 2026-11-28_14-03-22.png");
		check(file.isFile() && done[2].equals(file.getName()), "written to screenshots/<name>/Levels/, named as RuneLite does");
		BufferedImage back = file.isFile() ? ImageIO.read(file) : null;
		check(back != null && same(image, back), "...and every pixel reads back as it was");
		String[] again = ScreenshotPlugin.write(image, root, "Lord Fooby", shot, when());
		check(new File(root, "Lord Fooby/Levels/Woodcutting(60) 2026-11-28_14-03-22 (2).png").isFile()
			&& again[2].endsWith("(2).png"), "a second in the same second is a second file, not the first overwritten");
		File blocked = new File(root, "blocked");
		Files.write(blocked.toPath(), new byte[] { 1 });
		boolean threw = false;
		String[] failed = null;
		try {
			failed = ScreenshotPlugin.write(image, blocked, "Lord Fooby", shot, when());
		} catch (Throwable error) {
			threw = true;
		}
		check(!threw && failed != null && failed[2].length() == 0, "a folder that cannot be made is a failure said so, not an exception");
	}

	static boolean same(BufferedImage a, BufferedImage b) {
		if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) {
			return false;
		}
		for (int y = 0; y < a.getHeight(); y++) {
			for (int x = 0; x < a.getWidth(); x++) {
				if ((a.getRGB(x, y) & 0xFFFFFF) != (b.getRGB(x, y) & 0xFFFFFF)) {
					return false;
				}
			}
		}
		return true;
	}

	// ---------------------------------------------------------------- 7

	static Client client;
	static PluginManager manager;

	static void throughTheClient() throws Exception {
		try {
			client = new Client();
		} catch (Throwable error) {
			System.out.println("  skip   no display to build a client on (" + error + ")");
			return;
		}
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Lord Fooby";
		for (int i = 0; i < client.skillBaseLevel.length; i++) {
			client.skillBaseLevel[i] = 1;
		}
		client.skillBaseLevel[8] = 60;
		PixFont font = new PixFont() {
		};
		manager = new PluginManager(client, font, font, font);
		manager.reload();
		PluginManager.Entry entry = null;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
			if ("screenshot".equals(e.key)) {
				entry = e;
			}
		}
		check(entry != null, "Screenshot is one of the built-in plugins");
		if (entry == null) {
			return;
		}
		check(!entry.isEnabled(), "...and it is off until a player turns it on: it writes files");
		manager.setEnabled(entry, true);
		ScreenshotPlugin plugin = (ScreenshotPlugin) field(PluginManager.Entry.class, entry, "plugin");

		File home = new File(System.getProperty("user.home"));
		File shots = new File(home, ".deathplateau/screenshots/Lord Fooby/Levels");

		// The message, and no box yet: nothing asked of the frame.
		manager.onChatMessage("", "Congratulations, you just advanced a woodcutting level.", 0);
		for (int i = 0; i < 4; i++) {
			manager.onClientTick(i);
		}
		check(field(Client.class, client, "frameCaptures") == null, "the level up does not ask for a frame before its box is up");
		client.chatInterfaceId = 4272; // levelup_woodcutting, pack/interface.pack:3733
		for (int i = 0; i < ScreenshotRules.SETTLE + 1; i++) {
			manager.onClientTick(10 + i);
		}
		Object asked = field(Client.class, client, "frameCaptures");
		check(asked instanceof List && ((List<?>) asked).size() == 1, "once it is up, one frame is asked for");

		// The frame, drawn as the fixed layout draws it: area by area, through PixMap.
		client.redrawFrame = false;
		call(client, "beginFrameCapture");
		check(client.redrawFrame, "a capture frame redraws the stone, so the whole frame is in it");
		BufferedImage screen = new BufferedImage(765, 503, BufferedImage.TYPE_INT_RGB);
		java.awt.Graphics g = screen.getGraphics();
		PixMap view = area(512, 334, 0x2050A0);
		PixMap chat = area(519, 129, 0xC0B080);
		PixMap side = area(190, 261, 0x604020);
		view.draw(4, 4, g);
		chat.draw(338, 0, g); // the chatbox's place in the fixed frame (Client: areaChatframe at 338)
		side.draw(205, 553, g);
		call(client, "finishFrameCapture");
		check(PixMap.target == null, "...and PixMap.target is given back afterwards");

		// Written on the plugin's own thread; the chatbox line is said once it is finished.
		boolean said = false;
		// Up to twenty seconds: a mutation run shares the machine with others, and a slow writer is
		// not a missing one.
		for (int i = 0; i < 400 && !said; i++) {
			Thread.sleep(50);
			manager.onClientTick(100 + i);
			for (int j = 0; j < 5; j++) {
				String line = client.messageText[j];
				said |= line != null && line.startsWith("A screenshot was saved to Levels/Woodcutting(60) ");
			}
		}
		check(said, "the chatbox says where it went, once it is written");
		File[] in = shots.listFiles();
		File png = in != null && in.length == 1 ? in[0] : null;
		check(png != null && png.getName().matches("Woodcutting\\(60\\) \\d{4}-\\d\\d-\\d\\d_\\d\\d-\\d\\d-\\d\\d\\.png"),
			"the picture is written to screenshots/Lord Fooby/Levels as \"Woodcutting(60) <date>.png\""
				+ (png == null ? "" : " (" + png.getName() + ")"));
		BufferedImage got = png == null ? null : ImageIO.read(png);
		check(got != null && got.getWidth() == 765 && got.getHeight() == 503, "it is the whole fixed frame, 765x503");
		check(got != null && (got.getRGB(10, 10) & 0xFFFFFF) == 0x2050A0, "the 3D view is in it, where it is drawn");
		check(got != null && (got.getRGB(20, 400) & 0xFFFFFF) == 0xC0B080, "...and the chatbox, where the level-up box is");
		check(got != null && (got.getRGB(600, 300) & 0xFFFFFF) == 0x604020, "...and the sidebar");

		// The hotkey, and a frame with nothing on screen.
		setText(entry, "hotkey", "F12");
		check(manager.onKeyPressed(1019), "the hotkey is taken and kept from the game");
		for (int i = 0; i < ScreenshotRules.SETTLE + 1; i++) {
			manager.onClientTick(400 + i);
		}
		asked = field(Client.class, client, "frameCaptures");
		check(asked instanceof List && ((List<?>) asked).size() == 1, "...and asks for a frame");
		client.ingame = false;
		call(client, "beginFrameCapture");
		call(client, "finishFrameCapture");
		client.ingame = true;
		Thread.sleep(200);
		File[] root = new File(home, ".deathplateau/screenshots/Lord Fooby").listFiles();
		int pngs = 0;
		for (File f : root == null ? new File[0] : root) {
			pngs += f.getName().endsWith(".png") ? 1 : 0;
		}
		check(pngs == 0, "a frame with no game on it writes nothing");

		// The settings page's folder row.
		final File[] opened = new File[1];
		ScreenshotPlugin.opener = new ScreenshotPlugin.FolderOpener() {

			public void open(File dir) {
				opened[0] = dir;
			}
		};
		List<PluginManager.ListSnapshot> lists = manager.snapshotConfigLists(entry);
		PluginManager.ListSnapshot page = lists.isEmpty() ? null : lists.get(0);
		check(page != null && page.rows.size() >= 2 && "Open".equals(page.rows.get(0).action)
			&& page.rows.get(0).detail.equals("screenshots/Lord Fooby"),
			"the settings page has the folder, with an Open button, and lists the picture taken");
		if (page != null) {
			page.act(0);
		}
		check(opened[0] != null && opened[0].getAbsolutePath().equals(new File(home, ".deathplateau/screenshots/Lord Fooby").getAbsolutePath()),
			"Open opens the player's own folder (" + opened[0] + ")");
		manager.setEnabled(entry, false);
	}

	static PixMap area(int w, int h, int rgb) {
		PixMap p = new PixMap(h, client, w);
		Arrays.fill(p.data, rgb);
		return p;
	}

	static void setText(PluginManager.Entry entry, String key, String value) {
		List<PluginConfig.Item> items = entry.getConfig().getItems();
		for (PluginConfig.Item item : items) {
			if (item.key.equals(key)) {
				check(entry.getConfig().set(item, value), "the " + key + " setting takes \"" + value + "\"");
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

	static void call(Object target, String name) throws Exception {
		Method m = Client.class.getDeclaredMethod(name);
		m.setAccessible(true);
		m.invoke(target);
	}
}
