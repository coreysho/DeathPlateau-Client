/*
 * Headless test for the Kingdom of Miscellania plugin.
 *
 * WHAT THIS GUARDS. The box is a number a regent plans a week around: is it time to top up the
 * coffer, go and weed some herbs. It is wrong in quiet ways - 64/127 shown as 64%, a told 50% that
 * turns back into 49%, a week offline that does not decay or decays below the 25% floor, a reminder
 * at a threshold the player did not ask for, another npc's "rating" believed, one account's kingdom
 * shown to the next, a coffer sent by the server overwritten by the journal's older number. Each draws
 * a tidy box. So the sums are the content's own, the sentences fed are the content's own (checked in
 * section 7), and the plugin is run in a real Client against the real varp code.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;

public class KingdomTest {

	static int fails;
	static int skips;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String why) {
		System.out.println("  skip " + why);
		skips++;
	}

	static final long DAY = 86400000L;

	/** A calendar the test turns. */
	static final class FixedClock extends KingdomPlugin.Clock {

		long ms = 20000L * DAY + 3600000L;

		long now() {
			return this.ms;
		}
	}

	static KingdomPlugin plugin(FixedClock clock) {
		KingdomPlugin p = new KingdomPlugin();
		p.clock = clock;
		return p;
	}

	public static void main(String[] args) throws Exception {
		System.out.println("1. the sums");
		sums();
		System.out.println();
		System.out.println("2. what Ghrim and the journal say");
		words();
		System.out.println();
		System.out.println("3. a week away");
		aging();
		System.out.println();
		System.out.println("4. the login reminder");
		reminder();
		System.out.println();
		System.out.println("5. the file");
		file();
		System.out.println();
		System.out.println("6. in a client");
		inAClient();
		System.out.println();
		System.out.println("7. against the content");
		content();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		System.exit(0);
	}

	// ------------------------------------------------------------------ 1

	static void sums() {
		check(KingdomPlugin.approvalPercent(127) == 100 && KingdomPlugin.approvalPercent(64) == 50
			&& KingdomPlugin.approvalPercent(32) == 25 && KingdomPlugin.approvalPercent(0) == 0,
			"approval out of 127 as the game's percentage, rounded down: 127 100%, 64 50%, 32 25%");
		check(KingdomPlugin.approvalPercent(96) == 75, "the regency's 96 reads 75%, as the quest asks");
		boolean round = true;
		int bad = -1;
		for (int p = 0; p <= 100; p++) {
			if (KingdomPlugin.approvalPercent(KingdomPlugin.approvalFromPercent(p)) != p) {
				round = false;
				bad = p;
			}
		}
		check(round, "every told percentage 0-100 turns back into an approval that reads the same" + (bad >= 0 ? " (not " + bad + ")" : ""));
		check(KingdomPlugin.approvalFromPercent(50) == 64 && KingdomPlugin.approvalFromPercent(25) == 32,
			"...the least such: 50% is 64, 25% is 32");
		check(KingdomPlugin.decayApproval(127, 1) == 124, "a day takes ceil((160 - 127) / 15) = 3 off 127 (" + KingdomPlugin.decayApproval(127, 1) + ")");
		check(KingdomPlugin.decayApproval(100, 1) == 96, "...and 4 off 100 (" + KingdomPlugin.decayApproval(100, 1) + ")");
		check(KingdomPlugin.decayApproval(40, 1) == 32, "40 falls by ceil(120/15) = 8, onto the floor");
		check(KingdomPlugin.decayApproval(35, 1) == 32, "never below the 25% floor: 35 stops at 32, not 35 - ceil(125/15) = 26 ("
			+ KingdomPlugin.decayApproval(35, 1) + ")");
		check(KingdomPlugin.decayApproval(32, 30) == 32 && KingdomPlugin.decayApproval(20, 5) == 20,
			"at or under the floor it does not fall at all");
		check(KingdomPlugin.decayApproval(127, 0) == 127, "no days, no change");
		check(KingdomPlugin.decayApproval(127, 365) == 32, "a year: the floor");
		check(KingdomPlugin.decayCoffer(100000, 1) == 89995, "a day's wage from 100,000 is 5 + a tenth: 89,995 left (" + KingdomPlugin.decayCoffer(100000, 1) + ")");
		check(KingdomPlugin.decayCoffer(5000000, 1) == 4950000, "the wage stops at 50,000 a day");
		check(KingdomPlugin.decayCoffer(3, 1) == 0 && KingdomPlugin.decayCoffer(0, 9) == 0, "and never takes more than is there");
		String[][] stacks = { { "0", "0" }, { "1234", "1,234" }, { "99999", "99,999" }, { "100000", "100K" },
			{ "5000000", "5000K" }, { "9999999", "9999K" }, { "10000000", "10M" } };
		for (String[] s : stacks) {
			String got = KingdomPlugin.stack(Integer.parseInt(s[0]));
			check(got.equals(s[1]), s[0] + " coins reads " + s[1] + ", the game's stack count (" + got + ")");
		}
		check(KingdomPlugin.inKingdom(2530, 3860) && KingdomPlugin.inKingdom(2600, 3880) && KingdomPlugin.inKingdom(2581, 3846),
			"the castle, Etceteria and the gangplank's landing are in the kingdom");
		check(!KingdomPlugin.inKingdom(2628, 3693) && !KingdomPlugin.inKingdom(3222, 3218) && !KingdomPlugin.inKingdom(2495, 3860),
			"Rellekka's gangplank, Lumbridge and the sea west of the island are not");
	}

	// ------------------------------------------------------------------ 2

	static void words() {
		FixedClock clock = new FixedClock();
		KingdomPlugin p = plugin(clock);
		check(p.onGhrim("Your current approval rating is 50%. I'm afraid your subjects have not yet collected anything."),
			"Ghrim's after-the-quest rating is read");
		check(p.approval == 64 && !p.approvalExact && p.regent, "...as 64 of 127, not exact, and you are the regent");
		p = plugin(clock);
		check(p.onGhrim("Your current approval rating is 32%. Would you like to collect the resources gathered by your subjects?"),
			"...in its collect-the-resources wording too");
		check(p.approval == 41, "...32% as 41 of 127, the least approval that reads 32% (" + p.approval + ")");
		p = plugin(clock);
		check(p.onGhrim("Currently, 75% of the population supports you."), "the quest's \"Currently, N% of the population supports you.\" is read");
		check(p.approval == 96 && !p.regent, "...as 96, and the quest is not finished, so no regency");
		check(!p.onGhrim("Greetings, Thane Tester."), "a greeting carries no number");
		check(!p.onGhrim("Your current approval rating is lots%."), "...nor does a rating that is not a number");
		check(!p.onGhrim("Your current approval rating is 150%."), "...and a percentage over 100 is not believed");
		p = plugin(clock);
		String[] complete = {
			"@str@King Vargas, cursed into a yeti in the icelands, needed a regent.",
			"@str@I am now the Regent of Miscellania.", "", "@red@QUEST COMPLETE!", "",
			"@dbl@Approval: @dre@40%@dbl@   Coffers: @dre@1,234,567@dbl@ coins",
		};
		check(p.onJournal(complete), "the finished quest's journal is read");
		check(p.regent && p.approval == KingdomPlugin.approvalFromPercent(40) && p.coffer == 1234567 && !p.cofferExact,
			"...the regency, 40% and 1,234,567 coins, colour tags and commas off (" + p.approval + ", " + p.coffer + ")");
		String[] partway = {
			"@str@Etceteria and Miscellania are at peace.",
			"@dbl@I need @dre@75%@dbl@ of the people behind me. Helping them with their",
			"@dbl@work will win them over. @dbl@Approval: @dre@60%",
		};
		p.regent = true;
		p.onJournal(partway);
		check(!p.regent && p.approval == KingdomPlugin.approvalFromPercent(60), "a journal part way through the quest: 60%, and not the regent");
		p = plugin(clock);
		p.coffer = 4000000;
		p.cofferExact = true;
		p.onJournal(complete);
		check(p.coffer == 4000000, "the server's coffer is not overwritten by the journal's");
		p.approval = 100;
		p.approvalExact = true;
		p.onGhrim("Your current approval rating is 20%.");
		check(p.approval == 100, "nor the server's approval by Ghrim's percentage");
	}

	// ------------------------------------------------------------------ 3

	static void aging() {
		FixedClock clock = new FixedClock();
		KingdomPlugin p = plugin(clock);
		p.onGhrim("Your current approval rating is 100%.");
		check(p.approvalNow() == 127, "told 100% today: 127");
		clock.ms += DAY;
		check(p.approvalNow() == 124, "a day later: 124, the kingdom's own decay");
		clock.ms += 6 * DAY;
		int week = KingdomPlugin.decayApproval(127, 7);
		check(p.approvalNow() == week, "a week later: " + week);
		check(p.tooltip().startsWith("Approval: about " + KingdomPlugin.approvalPercent(week) + "% (told 7 days ago)|"),
			"the tooltip says it is about that, and when you were told (" + p.tooltip() + ")");
		p.approval = 64;
		p.approvalExact = true;
		check(p.approvalNow() == 64 && p.tooltip().startsWith("Approval: 64/127|"), "the server's number is not aged, and reads RuneLite's 64/127");
		p.coffer = 1234567;
		p.cofferExact = true;
		check(p.tooltip().endsWith("|Coffer: 1234K"), "the coffer line is RuneLite's \"Coffer: 1234K\" (" + p.tooltip() + ")");
		p.cofferExact = false;
		p.cofferDay = p.today() - 1;
		check(p.cofferNow() == KingdomPlugin.decayCoffer(1234567, 1) && p.tooltip().indexOf("from your journal") > 0,
			"a journal coffer from yesterday has paid a day's wages, and says where it came from");
	}

	// ------------------------------------------------------------------ 4

	static void reminder() {
		FixedClock clock = new FixedClock();
		KingdomPlugin p = plugin(clock);
		check(!p.sendNotifications && p.cofferThreshold == 5000000 && p.approvalThreshold == 100,
			"RuneLite's defaults: off, the coffer's top (5,000,000 here) and 100%");
		p.regent = true;
		p.coffer = 1234567;
		p.cofferExact = true;
		p.approval = 64;
		p.approvalExact = true;
		check(p.reminder() == null, "notifications off: nothing");
		p.sendNotifications = true;
		check("Your Kingdom of Miscellania approval is 50%, and your coffer has 1234K coins.".equals(p.reminder()),
			"on: RuneLite's sentence (" + p.reminder() + ")");
		p.approvalThreshold = 50;
		p.cofferThreshold = 1000000;
		check(p.reminder() == null, "50% is not below 50%, and 1,234,567 is not below 1,000,000: nothing");
		p.approvalThreshold = 51;
		check(p.reminder() != null, "approval 50% below 51%: the reminder");
		p.approvalThreshold = 0;
		p.cofferThreshold = 1234568;
		check(p.reminder() != null, "a coffer one coin short: the reminder");
		p.cofferThreshold = 99000000;
		p.coffer = 4999999;
		check(p.reminder() != null, "a threshold over the coffer's 5,000,000 counts as 5,000,000");
		p.cofferThreshold = 5000000;
		p.coffer = 1234567;
		p.regent = false;
		check(p.reminder() == null, "not the regent: nothing");
		p.regent = true;
		p.approval = -1;
		check("Your Kingdom of Miscellania coffer has 1234K coins.".equals(p.reminder()), "approval never told: the coffer alone (" + p.reminder() + ")");
	}

	// ------------------------------------------------------------------ 5

	static void file() {
		FixedClock clock = new FixedClock();
		KingdomPlugin p = plugin(clock);
		p.regent = true;
		p.approval = 70;
		p.approvalDay = 20000;
		p.coffer = 12345;
		p.cofferDay = 20000;
		p.approvalExact = true;
		String text = p.saveText();
		KingdomPlugin q = plugin(clock);
		q.load(text);
		check(q.regent && q.approval == 70 && q.approvalDay == 20000 && q.coffer == 12345 && q.cofferDay == 20000,
			"saved and read back: the regency, approval, coffer and their days");
		check(!q.approvalExact && !q.cofferExact, "...read back as old numbers, not the server's");
		q = plugin(clock);
		q.load("regent=1\napproval=lots\ngarbage\ncoffer=99999999\ncofferDay=3\n");
		check(q.regent && q.approval == -1 && q.coffer == 5000000, "a garbled file: what parses, the coffer held to its top");
		check(!KingdomPlugin.fileFor("Tester").equals(KingdomPlugin.fileFor("Other")) && KingdomPlugin.fileFor("Tester").startsWith("kingdom-"),
			"one file per account, by a hash of the name");
	}

	// ------------------------------------------------------------------ 6

	static final int CHAT2 = 4887;

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		Component.types = new Component[20000];
		Component.data = new byte[20000][];
		// standing in the castle courtyard
		client.sceneBaseTileX = 2480;
		client.sceneBaseTileZ = 3820;
		Client.localPlayer.routeTileX[0] = 2530 - 2480;
		Client.localPlayer.routeTileZ[0] = 3860 - 3820;

		PluginManager manager = new PluginManager(client, null, null, null);
		manager.reload();
		PluginManager.Entry entry = null;
		boolean startedOn = false;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("kingdom")) {
				entry = e;
				startedOn = e.isEnabled();
			}
			if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
		check(entry != null, "the plugin is built in");
		if (entry == null) {
			return;
		}
		check(!startedOn, "and starts switched off");
		manager.setEnabled(entry, true);
		KingdomPlugin p = (KingdomPlugin) plugin(entry);
		FixedClock clock = new FixedClock();
		p.clock = clock;
		p.sendNotifications = true;
		manager.onGameTick();
		check(p.box() == null, "in the kingdom, but nothing says you rule it: no box");

		// The server's login varps: the coffer (transmit=yes), with a bit above it set (misc_acceptedtomarry).
		sendVarp(client, KingdomPlugin.VARP_COFFER, (1 << 28) | 250000);
		int before = client.lastMessageId;
		manager.onGameTick();
		InfoBox box = p.box();
		check(p.coffer == 250000 && p.cofferExact, "the coffer varp read without the marriage bit above it (" + p.coffer + ")");
		check(box != null && box.getText().equals("?") && rowHas(manager, box),
			"coins in the coffer make you the regent: a box on the row, approval not yet known (" + (box == null ? "none" : box.getText()) + ")");
		check(box != null && box.getTooltip().equals("Approval: ask Advisor Ghrim|Coffer: 250K"), "...its tooltip (" + (box == null ? "" : box.getTooltip()) + ")");
		manager.onGameTick();
		check(client.lastMessageId > before && lastMessage(client).equals("Your Kingdom of Miscellania coffer has 250K coins."),
			"three ticks after login, the reminder (" + lastMessage(client) + ")");
		int after = client.lastMessageId;
		for (int i = 0; i < 5; i++) {
			manager.onGameTick();
		}
		check(client.lastMessageId == after, "...once, not every tick");

		// Advisor Ghrim says it, over two lines.
		Component name = text(CHAT2 + 2, "Advisor Ghrim");
		text(CHAT2 + 3, "Your current approval rating is");
		text(CHAT2 + 4, "75%. I'm afraid your subjects have not yet collected anything.");
		client.chatInterfaceId = CHAT2;
		manager.onGameTick();
		box = p.box();
		check(p.approval == 96 && box != null && box.getText().equals("75%"), "Ghrim's rating split over two lines: the box reads 75% (" + (box == null ? "none" : box.getText()) + ")");
		name.text = "Lumberjack Leif";
		text(CHAT2 + 3, "Your current approval rating is");
		text(CHAT2 + 4, "10%. Not really.");
		manager.onGameTick();
		check(p.approval == 96, "the same words from somebody else are not believed");
		client.chatInterfaceId = -1;

		// The quest journal, as quest_journal.rs2 fills it: line 0 at com_4, line 1 on from com_6.
		Component title = text(KingdomPlugin.JOURNAL_TITLE, "@dre@Throne of Miscellania");
		text(8145, "@str@I am now the Regent of Miscellania.");
		text(8146, "Approval: 99%");
		text(8147, "@red@QUEST COMPLETE!");
		text(8148, "@dbl@Approval: @dre@40%@dbl@   Coffers: @dre@250,000@dbl@ coins");
		client.viewportInterfaceId = KingdomPlugin.JOURNAL;
		manager.onGameTick();
		box = p.box();
		check(p.approval == 51 && box != null && box.getText().equals("40%"),
			"the journal open: 40%, from its lines and not the component between them (" + (box == null ? "none" : box.getText()) + ")");
		title.text = "@dre@Cook's Assistant";
		text(8148, "@dbl@Approval: @dre@10%@dbl@   Coffers: @dre@1@dbl@ coins");
		manager.onGameTick();
		check(p.approval == 51 && p.regent, "another quest's journal is not read");
		client.viewportInterfaceId = -1;

		// The server starts sending the approval.
		sendVarp(client, KingdomPlugin.VARP_APPROVAL, (127 << 25) | (64 << 18) | 5000);
		manager.onGameTick();
		box = p.box();
		check(p.approval == 64 && p.approvalExact && box != null && box.getText().equals("50%") && box.getTooltip().startsWith("Approval: 64/127|"),
			"the approval varp sent: bits 18-24, read past the affection above and the resources below (" + (box == null ? "" : box.getText() + " " + box.getTooltip()) + ")");

		Client.localPlayer.routeTileX[0] = 2628 - 2480;
		client.sceneBaseTileZ = 3500;
		Client.localPlayer.routeTileZ[0] = 3693 - 3500;
		manager.onGameTick();
		check(p.box() == null && visible(manager).isEmpty(), "off the island at Rellekka: the box goes");
		client.sceneBaseTileZ = 3820;
		Client.localPlayer.routeTileX[0] = 2530 - 2480;
		Client.localPlayer.routeTileZ[0] = 3860 - 3820;
		manager.onGameTick();
		check(p.box() != null, "back on the island: it is back");

		// Another account on this client.
		java.util.Arrays.fill(client.varpSent, false);
		client.varps[KingdomPlugin.VARP_COFFER] = 0;
		client.varps[KingdomPlugin.VARP_APPROVAL] = 0;
		Client.localPlayer.name = "Other";
		manager.onGameTick();
		check(p.box() == null && !p.regent && p.approval == -1 && p.coffer == -1, "another account logs in: the first one's kingdom is not shown or kept for it");
		Client.localPlayer.name = "Tester";
		manager.onGameTick();
		check(p.regent && p.approval == 64 && !p.approvalExact && p.box() != null,
			"the first account back, varps not yet sent: its kingdom from the file, the approval an old number now");
		sendVarp(client, KingdomPlugin.VARP_QUEST, 70);
		manager.onGameTick();
		check(!p.regent && p.box() == null, "the quest varp sent and not finished: no regency, whatever the file said");
		manager.setEnabled(entry, false);
		check(visible(manager).isEmpty(), "the plugin off: its box goes with it");
	}

	static Component text(int id, String words) {
		Component c = Component.types[id];
		if (c == null) {
			c = new Component();
			c.id = id;
			Component.types[id] = c;
		}
		c.text = words;
		return c;
	}

	static String lastMessage(Client client) throws Exception {
		java.lang.reflect.Field f = Client.class.getDeclaredField("messageText");
		f.setAccessible(true);
		Object texts = f.get(client);
		return texts instanceof String[] ? String.valueOf(((String[]) texts)[0]) : "";
	}

	@SuppressWarnings("unchecked")
	static List<InfoBox> visible(PluginManager manager) throws Exception {
		java.lang.reflect.Method m = PluginManager.class.getDeclaredMethod("visibleInfoBoxes");
		m.setAccessible(true);
		return (List<InfoBox>) m.invoke(manager);
	}

	static boolean rowHas(PluginManager manager, InfoBox box) throws Exception {
		return box != null && visible(manager).contains(box);
	}

	static Object plugin(PluginManager.Entry entry) throws Exception {
		java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
		field.setAccessible(true);
		return field.get(entry);
	}

	/** A varp as the server sends one: through Client.applyVarp, the body every varp packet shares. */
	static void sendVarp(Client client, int varp, int value) throws Exception {
		if (jagex2.config.VarpType.field1507 == null) {
			jagex2.config.VarpType.field1507 = new jagex2.config.VarpType[Client.VARP_COUNT];
			for (int i = 0; i < Client.VARP_COUNT; i++) {
				jagex2.config.VarpType.field1507[i] = new jagex2.config.VarpType();
			}
		}
		java.lang.reflect.Method m = Client.class.getDeclaredMethod("applyVarp", int.class, int.class);
		m.setAccessible(true);
		m.invoke(client, varp, value);
	}

	static String read(File file) {
		try {
			return new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8").replace("\r\n", "\n");
		} catch (Exception missing) {
			return null;
		}
	}

	// ------------------------------------------------------------------ 7

	static void content() throws Exception {
		String root = System.getProperty("dp.root", ".");
		String manager = read(new File(root, "src/main/java/jagex2/client/plugin/PluginManager.java"));
		check(manager != null && manager.indexOf("\"jagex2.client.plugin.builtin.KingdomPlugin\"") >= 0, "the plugin is in the built-in list");
		File content = new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
		if (!content.isDirectory()) {
			skip("no content repo at " + content + ", so the numbers cannot be checked against it");
			return;
		}
		String varps = read(new File(content, "pack/varp.pack"));
		check(varps != null && varps.indexOf("\n359=misc_quest\n") >= 0 && varps.indexOf("\n361=misc_varbit_1\n") >= 0
			&& varps.indexOf("\n362=misc_varbit_2\n") >= 0, "varps 359, 361 and 362 are misc_quest, misc_varbit_1 and misc_varbit_2");
		String bits = read(new File(content, "scripts/_unpack/377/all.varbit"));
		check(bits != null && bits.indexOf("[misc_approval]\nbasevar=misc_varbit_1\nstartbit=18\nendbit=24\n") >= 0
			&& bits.indexOf("[misc_coffers]\nbasevar=misc_varbit_2\nstartbit=0\nendbit=26\n") >= 0,
			"approval is bits 18-24 of misc_varbit_1 and the coffer bits 0-26 of misc_varbit_2");
		String constants = read(new File(content, "scripts/quests/quest_misc/configs/quest_misc.constant"));
		check(constants != null && constants.indexOf("^misc_approval_max = 127\n") >= 0 && constants.indexOf("^misc_approval_floor = 32\n") >= 0
			&& constants.indexOf("^misc_coffers_max = 5000000\n") >= 0 && constants.indexOf("^misc_wage_max = 50000\n") >= 0
			&& constants.indexOf("^misc_decay_base = 160 ") >= 0 && constants.indexOf("^misc_complete = 100\n") >= 0,
			"the kingdom's constants are the content's: 127, the 32 floor, 5,000,000, 50,000, 160 and stage 100");
		String kingdom = read(new File(content, "scripts/quests/quest_misc/scripts/misc_kingdom.rs2"));
		check(kingdom != null && kingdom.indexOf("$wage = min(min(add(5, divide($coffers, 10)), ^misc_wage_max), $coffers);") >= 0
			&& kingdom.indexOf("$favour = max(^misc_approval_floor, sub($favour, divide(add(sub(^misc_decay_base, $favour), 14), 15)));") >= 0,
			"the day's wage and decay are the sums this plugin ages a told number with");
		check(kingdom != null && kingdom.indexOf("\"<p,neutral>Your current approval rating is <tostring(~misc_approval_percent)>%. I'm afraid") >= 0
			&& kingdom.indexOf("\"<p,quiz>Your current approval rating is <tostring(~misc_approval_percent)>%. Would you like") >= 0,
			"Ghrim's two after-the-quest sentences are the ones this test feeds");
		String quest = read(new File(content, "scripts/quests/quest_misc/scripts/quest_misc.rs2"));
		check(quest != null && quest.indexOf("\"<p,neutral>Currently, <tostring(~misc_approval_percent)>% of the population supports you.\"") >= 0
			&& quest.indexOf("return(divide(multiply(%misc_approval, 100), ^misc_approval_max));") >= 0,
			"the quest's support sentence, and its percentage rounded down");
		check(quest != null && quest.indexOf("%misc_quest = ^misc_complete;\n// 10,000 coins in the coffers") >= 0,
			"coins arrive in the coffer only as the quest finishes");
		String journal = read(new File(content, "scripts/quests/quest_misc/scripts/misc_journal.rs2"));
		check(journal != null && journal.indexOf("\"@dbl@Approval: @dre@<tostring(~misc_approval_percent)>%@dbl@   Coffers: @dre@<~misc_commas(%misc_coffers)>@dbl@ coins\"") >= 0
			&& journal.indexOf("\"@red@QUEST COMPLETE!||\"") >= 0, "the journal's approval and coffers line and QUEST COMPLETE");
		String ifs = read(new File(content, "pack/interface.pack"));
		check(ifs != null && ifs.indexOf("\n4882=npcchat1\n") >= 0 && ifs.indexOf("\n4889=npcchat2:com_1\n") >= 0 && ifs.indexOf("\n4890=npcchat2:com_2\n") >= 0
			&& ifs.indexOf("\n4893=npcchat3\n") >= 0 && ifs.indexOf("\n4900=npcchat4\n") >= 0 && ifs.indexOf("\n4906=npcchat4:com_5\n") >= 0,
			"the four npc chat boxes, their name at com_1 and lines from com_2");
		check(ifs != null && ifs.indexOf("\n8134=questjournal\n") >= 0 && ifs.indexOf("\n8144=questjournal:com_3\n") >= 0
			&& ifs.indexOf("\n8145=questjournal:com_4\n") >= 0 && ifs.indexOf("\n8195=questjournal:com_54\n") >= 0,
			"the journal, its title and its lines");
		String chat = read(new File(content, "scripts/interface_chat/scripts/chat.rs2"));
		check(chat != null && chat.indexOf("if_settext(npcchat2:com_1, $npc_name);\n    if_settext(npcchat2:com_2, split_get($page, 0));\n    if_settext(npcchat2:com_3, split_get($page, 1));") >= 0,
			"an npc's name and lines go where the plugin reads them");
		String objs = read(new File(content, "pack/obj.pack"));
		check(objs != null && objs.indexOf("\n995=coins\n") >= 0, "the box's picture is coins");
	}
}
