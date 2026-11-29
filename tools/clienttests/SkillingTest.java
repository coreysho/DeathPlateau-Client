/*
 * Headless test for the four skilling plugins: Woodcutting, Fishing, Mining and Cooking.
 *
 * WHAT THIS GUARDS. Each plugin is a box of numbers a player cannot check against anything - 412
 * logs an hour looks the same whether or not it is true - so every way of getting one wrong still
 * draws a believable box:
 *
 *   THE LINES. A recogniser that misses one product counts nothing for a whole skill; one that is
 *   too loose counts "You get some wool." as a log or a scorpion as a fish. They are held to the
 *   content: when it is checked out beside this repo, every catch line, every cooking line and the
 *   scripts' own templates are read out of it.
 *
 *   THE SESSION. A rate measured from the wrong moment, a reset off by a minute, a grace that
 *   flashes "NOT woodcutting" on every log, a burnt share rounded wrong.
 *
 *   THE TIMERS. A pie started on a rock that was already empty, on the wrong empty form, or never
 *   ended when the rock came back.
 *
 *   THE PLUGINS. Each is its own row in the plugin list, driven here by the real PluginManager the
 *   way Client.java drives it - chat lines, game ticks, the player's animation - and its box read
 *   back off a recording font: which words, which colour.
 *
 * The clock is SkillingSession.clock, replaced with one this test moves by hand, so an hour of
 * fishing takes no time.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jagex2.client.Client;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginApi;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.event.MenuOptionClicked;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.PixFont;

public class SkillingTest {

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String what) {
		System.out.println("  SKIP  " + what);
	}

	/** The test's clock. Milliseconds, moved by hand. */
	static long now = 10000000L;

	static final long MIN = 60000L;

	public static void main(String[] args) throws Exception {
		SkillingSession.clock = new SkillingSession.Clock() {
			public long now() {
				return now;
			}
		};
		System.out.println("1. the session");
		session();
		System.out.println();
		System.out.println("2. what counts");
		lines();
		System.out.println();
		System.out.println("3. the lines in the content");
		content();
		System.out.println();
		System.out.println("4. respawn timers");
		timers();
		System.out.println();
		System.out.println("5. the box and the pie");
		drawing();
		System.out.println();
		System.out.println("6. the plugins, in the client");
		setUp();
		pluginList();
		woodcutting();
		fishing();
		mining();
		cooking();
		together();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed");
		System.exit(0);
	}

	// ------------------------------------------------------------------ 1. the session

	static void session() {
		SkillingSession s = new SkillingSession();
		check(!s.active(), "session: a new session is not running, so no box");
		s.record(0L);
		check(s.active() && s.count() == 1, "session: the first log starts it and counts one");
		s.record(10 * MIN);
		s.record(20 * MIN);
		check(s.perHour(30 * MIN) == 6, "session: three in half an hour is 6/hr, measured to now: " + s.perHour(30 * MIN));
		check(s.perHour(20 * MIN) == 9, "session: and 9/hr at the moment of the third: " + s.perHour(20 * MIN));
		check(SkillingSession.perHour(5, 999L) == 0, "session: under a second in there is no rate yet");
		check(SkillingSession.perHour(0, 10 * MIN) == 0, "session: nothing gathered is 0/hr");

		check(!s.expire(20 * MIN + 5 * MIN - 1, 5), "session: a second short of the reset it is kept");
		check(s.active(), "session: ...and still running");
		check(s.expire(25 * MIN, 5), "session: five minutes after the last log it resets");
		check(!s.active() && s.count() == 0, "session: ...and a reset leaves nothing counted");

		s.record(0L);
		check(!s.expire(1000 * MIN, 0), "session: a reset of 0 never clears it");
		check(!s.expire(1000 * MIN, -3), "session: nor does a negative one");

		SkillingSession g = new SkillingSession();
		g.sawAnimation(1000L);
		check(g.isSkilling(1000L + SkillingSession.GRACE_MS, false), "grace: three seconds after the swing it still counts");
		check(!g.isSkilling(1001L + SkillingSession.GRACE_MS, false), "grace: and not a millisecond more");
		check(g.isSkilling(999999L, true), "grace: playing now always counts");
		check(!new SkillingSession().isSkilling(5000L, false), "grace: never having swung is not skilling");
		g.reset();
		check(!g.isSkilling(1000L, false), "grace: a reset forgets the swing");

		SkillingSession c = new SkillingSession();
		c.recordBurnt(0L);
		check(c.active() && c.burnt() == 1 && c.count() == 0, "session: a burn starts a cooking session and counts as burnt only");

		check(SkillingSession.burntPercent(2, 1).equals("33.3"), "burnt share: 1 of 3 is 33.3: " + SkillingSession.burntPercent(2, 1));
		check(SkillingSession.burntPercent(3, 1).equals("25"), "burnt share: 1 of 4 is 25, no .0: " + SkillingSession.burntPercent(3, 1));
		check(SkillingSession.burntPercent(1, 2).equals("66.7"), "burnt share: 2 of 3 rounds to 66.7: " + SkillingSession.burntPercent(1, 2));
		check(SkillingSession.burntPercent(0, 0).equals("0"), "burnt share: nothing cooked is 0");

		check(SkillingSession.plain("@gre@You get some logs.@whi@ ").equals("You get some logs."),
			"plain: colour tags and the trailing space come off");
		check(SkillingSession.plain("A bird's nest").equals("A bird's nest"), "plain: an ordinary line is left alone");
	}

	// ------------------------------------------------------------------ 2. what counts

	static void lines() {
		boolean all = true;
		for (String m : SkillingData.LOGS_MESSAGES) {
			all &= WoodcuttingPlugin.isLog(m);
		}
		check(all && SkillingData.LOGS_MESSAGES.length > 5, "woodcutting: every product's line is a log");
		check(WoodcuttingPlugin.isLog("You get some oak logs."), "woodcutting: oak logs are a log");
		check(!WoodcuttingPlugin.isLog("You get some wool."), "woodcutting: shearing a sheep is not a log");
		check(!WoodcuttingPlugin.isLog("You get some logs"), "woodcutting: matched exactly, full stop and all");
		check(!WoodcuttingPlugin.isLog("You swing your axe at the tree."), "woodcutting: the swing line is not a log");

		all = true;
		for (String m : SkillingData.ORE_MESSAGES) {
			all &= MiningPlugin.isOre(m);
		}
		check(all && SkillingData.ORE_MESSAGES.length > 5, "mining: every ore's line is a rock mined");
		check(MiningPlugin.isOre("You just mined an Opal!"), "mining: a gem rock is a rock mined");
		check(!MiningPlugin.isOre("You just found a Sapphire!"), "mining: a gem found while mining is not");
		check(!MiningPlugin.isOre("You swing your pick at the rock."), "mining: the swing line is not");
		check(!MiningPlugin.isOre("You manage to mine some cheese."), "mining: an ore the content has not got is not");

		check(FishingPlugin.isCatch("You catch some shrimps."), "fishing: some shrimps is a catch");
		check(FishingPlugin.isCatch("You catch a shark!"), "fishing: a shark is a catch");
		check(FishingPlugin.isCatch("You catch an oyster shell."), "fishing: an oyster shell is a catch");
		check(!FishingPlugin.isCatch("You catch a scorpion!"), "fishing: the scorpion catcher's scorpion is not");
		check(!FishingPlugin.isCatch("You catch a foot on the hurdle and go down hard."), "fishing: tripping on a hurdle is not");
		check(!FishingPlugin.isCatch("You catch the Viceroy and seal it in a jar."), "fishing: a butterfly is not");
		check(!FishingPlugin.isCatch("You attempt to catch a fish."), "fishing: trying is not catching");

		check(CookingPlugin.classify("You successfully cook a lobster.") == CookingPlugin.COOKED,
			"cooking: the default success line is cooked");
		check(CookingPlugin.classify("You successfully bake a pie.") == CookingPlugin.COOKED,
			"cooking: Bake Pie's line is cooked");
		check(CookingPlugin.classify("You accidentally burn the lobster.") == CookingPlugin.BURNT,
			"cooking: the default burn line is burnt");
		check(CookingPlugin.classify("You deliberately burn the nicely cooked meat.") == CookingPlugin.COOKED,
			"cooking: burning meat on purpose is that row's success, so cooked");
		check(CookingPlugin.classify("You leave the snake on too long and it goes black all over.") == CookingPlugin.BURNT,
			"cooking: a row's own burn line is burnt");
		check(CookingPlugin.classify("You roast a lobster.") == CookingPlugin.COOKED, "cooking: a row's own success line is cooked");
		check(CookingPlugin.classify(CookingPlugin.WINE_MESSAGE) == CookingPlugin.NEITHER,
			"cooking: squeezing grapes is not a cooked item");
		check(CookingPlugin.classify("You cook the lobster badly.") == CookingPlugin.NEITHER,
			"cooking: a line the content never sends is neither");

		check(MiningPlugin.essenceMined(-1, 28, true) == 0, "essence: the first look counts nothing, whatever is carried");
		check(MiningPlugin.essenceMined(3, 4, true) == 1, "essence: one more while mining is one mined");
		check(MiningPlugin.essenceMined(3, 9, false) == 0, "essence: a withdrawal, not mining, is none");
		check(MiningPlugin.essenceMined(9, 0, true) == 0, "essence: a deposit is none, not negative");

		int npc = SkillingData.SPOT_NPCS[0];
		check(FishingPlugin.kindOf(npc) == SkillingData.SPOT_KIND[0], "spots: a fishing spot npc has its kind");
		check(FishingPlugin.kindOf(SkillingData.SPOT_NPCS[SkillingData.SPOT_NPCS.length - 1])
			== SkillingData.SPOT_KIND[SkillingData.SPOT_KIND.length - 1], "spots: so does the last one in the table");
		check(FishingPlugin.kindOf(1) == -1, "spots: a man is not a fishing spot");
		check(SkillingData.SPOT_NPCS.length == SkillingData.SPOT_KIND.length, "spots: every spot has a kind");
		check(SkillingData.SPOT_KIND_NAMES.length == SkillingData.SPOT_KIND_ICONS.length, "spots: every kind has an icon");
		check(FishingPlugin.shows(2, false, 1, true), "only current: off, every spot shows");
		check(!FishingPlugin.shows(2, true, 1, true), "only current: on and fishing, another kind is hidden");
		check(FishingPlugin.shows(1, true, 1, true), "only current: ...and the one being fished shows");
		check(FishingPlugin.shows(2, true, 1, false), "only current: not fishing, every spot shows again");
		check(FishingPlugin.shows(2, true, -1, true), "only current: no spot clicked yet, every spot shows");
		check(!FishingPlugin.shows(-1, false, -1, false), "only current: a non-spot never shows");
	}

	// ------------------------------------------------------------------ 3. the content

	static File contentDir() {
		String dir = System.getProperty("dp.content");
		if (dir == null) {
			dir = new File(new File(System.getProperty("dp.root", ".")).getParentFile(), "DeathPlateau-Content").getPath();
		}
		return new File(dir);
	}

	static String read(File f) {
		try {
			return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n");
		} catch (Exception missing) {
			return null;
		}
	}

	static void content() {
		File scripts = new File(contentDir(), "scripts");
		if (!scripts.isDirectory()) {
			skip("no DeathPlateau-Content beside this repo - the lines are not checked against it");
			return;
		}
		// Every "You catch" line the fishing scripts and configs send, whatever the quoting.
		List<String> catches = new ArrayList<String>();
		collect(new File(scripts, "skill_fishing"), Pattern.compile("(You catch (?:a|an|some) [^\"\\n<]*)"), catches);
		boolean all = true;
		String miss = "";
		for (String c : catches) {
			if (!FishingPlugin.isCatch(c.trim())) {
				all = false;
				miss = c;
			}
		}
		check(catches.size() >= 20 && all, "content: every catch line under skill_fishing counts (" + catches.size()
			+ (miss.isEmpty() ? "" : ", missed \"" + miss + "\"") + ")");
		String scorp = read(new File(scripts, "quests/quest_scorpcatcher/scripts/quest_scorpcatcher.rs2"));
		String lunar = read(new File(scripts, "quests/quest_lunar/scripts/lunar_dream.rs2"));
		check(scorp != null && scorp.contains("mes(\"" + FishingPlugin.NOT_FISH[0] + "\")")
			&& lunar != null && lunar.contains("mes(\"" + FishingPlugin.NOT_FISH[1] + "\")"),
			"content: the two not-fish lines are still sent where the plugin says");

		String dbrow = read(new File(scripts, "skill_cooking/configs/cooking_source/cooking_generic.dbrow"));
		int good = 0;
		int bad = 0;
		String wrong = "";
		for (String line : dbrow == null ? new String[0] : dbrow.split("\n")) {
			line = line.trim();
			if (line.startsWith("data=successmessage,") && !line.endsWith(",0")) {
				String m = line.substring("data=successmessage,".length());
				good++;
				if (CookingPlugin.classify(m) != CookingPlugin.COOKED) {
					bad++;
					wrong = m;
				}
			} else if (line.startsWith("data=burnmessage,") && !line.endsWith(",0")) {
				String m = line.substring("data=burnmessage,".length());
				good++;
				if (CookingPlugin.classify(m) != CookingPlugin.BURNT) {
					bad++;
					wrong = m;
				}
			}
		}
		check(good > 40 && bad == 0, "content: every cooking table line is cooked or burnt as it says (" + good
			+ (bad == 0 ? "" : ", wrong: \"" + wrong + "\"") + ")");

		String cooking = read(new File(scripts, "skill_cooking/scripts/cooking.rs2"));
		check(cooking != null && cooking.contains("\"You successfully cook <~add_article(")
			&& cooking.contains("\"You accidentally burn the <"),
			"content: cooking.rs2 still builds the two default lines the prefixes match");
		String woodcut = read(new File(scripts, "skill_woodcutting/scripts/woodcut.rs2"));
		check(woodcut != null && woodcut.contains("mes(\"You get some <lowercase(oc_name($product))>.\");"),
			"content: woodcut.rs2 still words a log the way the table does");
		String mining = read(new File(scripts, "skill_mining/scripts/mining.rs2"));
		check(mining != null && mining.contains("mes(\"You manage to mine some <db_getfield($data, mining_table:ore_name, 0)>.\");")
			&& mining.contains("mes(\"" + MiningPlugin.GEM_ROCK_PREFIX + "<"),
			"content: mining.rs2 still words ore and gem rocks the way the plugin does");
		int ess = mining == null ? -1 : mining.indexOf("[label,get_ore_essence]");
		int essEnd = ess < 0 ? -1 : mining.indexOf("\n[", ess + 1);
		String essence = ess < 0 ? "" : mining.substring(ess, essEnd < 0 ? mining.length() : essEnd);
		check(ess >= 0 && essence.replace("// mes(", "").indexOf("mes(") < 0,
			"content: essence mining still sends no line, which is why it is counted from the pack");
		String nest = read(new File(scripts, "skill_woodcutting/scripts/bird_nest.rs2"));
		check(nest != null && nest.contains("mes(\"" + WoodcuttingPlugin.NEST_MESSAGE + "\")"),
			"content: bird_nest.rs2 still announces the nest the way the plugin listens for");
		String wine = read(new File(scripts, "skill_cooking/scripts/cooking_inv/scripts/wine/wine.rs2"));
		check(wine != null && wine.contains("mes(\"" + CookingPlugin.WINE_MESSAGE + "\")")
			&& wine.contains("settimer(fermenting_wine, " + (CookingPlugin.FERMENT_MS / 600L) + ")"),
			"content: wine.rs2 still says the same line and ferments for the same 20 ticks");
		String count = read(new File(scripts, "general/scripts/player_count.rs2"));
		check(count != null && count.contains("scale(sub(4000, $playercount), 4000, $base)"),
			"content: respawns still scale DOWN by population, so the content's time is the upper bound");
	}

	static void collect(File dir, Pattern p, List<String> out) {
		File[] files = dir.listFiles();
		if (files == null) {
			return;
		}
		for (File f : files) {
			if (f.isDirectory()) {
				collect(f, p, out);
			} else if (f.getName().endsWith(".rs2") || f.getName().endsWith(".struct")) {
				String text = read(f);
				if (text == null) {
					continue;
				}
				for (String line : text.split("\n")) {
					if (line.trim().startsWith("//")) {
						continue;
					}
					Matcher m = p.matcher(line);
					while (m.find()) {
						out.add(m.group(1));
					}
				}
			}
		}
	}

	// ------------------------------------------------------------------ 4. timers

	static List<RespawnTimers.Seen> seen(int... idXZ) {
		List<RespawnTimers.Seen> out = new ArrayList<RespawnTimers.Seen>();
		for (int i = 0; i + 2 < idXZ.length; i += 3) {
			out.add(new RespawnTimers.Seen(idXZ[i], idXZ[i + 1], idXZ[i + 2], 0, 1, 1));
		}
		return out;
	}

	static final RespawnTimers.Scene ALL = new RespawnTimers.Scene() {
		public boolean contains(int x, int z, int level) {
			return true;
		}
	};

	static final RespawnTimers.Scene NONE = new RespawnTimers.Scene() {
		public boolean contains(int x, int z, int level) {
			return false;
		}
	};

	static void timers() {
		// Two rocks: 10 runs out into 20 in 5 ticks, 11 into 21 in 100.
		RespawnTimers t = new RespawnTimers(new int[] { 11, 10 }, new int[] { 21, 20 }, new int[] { 100, 5 });
		check(t.ids.length == 4 && t.ids[0] == 10 && t.ids[3] == 21, "timers: the ids findLocs is given are both kinds, sorted");

		t.scan(0L, seen(10, 100, 100, 20, 200, 200), ALL);
		check(t.timers().isEmpty(), "timers: a rock already empty when first seen gets no timer");
		t.scan(600L, seen(20, 100, 100, 20, 200, 200), ALL);
		List<RespawnTimers.Timer> now1 = t.timers();
		check(now1.size() == 1 && now1.get(0).x == 100 && now1.get(0).z == 100,
			"timers: a rock seen running out gets one, on its own tile");
		check(now1.size() == 1 && now1.get(0).duration == 5 * 600L,
			"timers: measured against that rock's respawn ticks: " + (now1.isEmpty() ? -1 : now1.get(0).duration));
		check(now1.size() == 1 && Math.abs(now1.get(0).progress(600L + 1500L) - 0.5) < 1e-9,
			"timers: halfway through the time is half a pie");
		check(now1.size() == 1 && now1.get(0).progress(600L + 99999L) == 1.0, "timers: past the time it stays full");
		check(now1.size() == 1 && now1.get(0).progress(0L) == 0.0, "timers: before it started it is empty, not negative");

		t.scan(1200L, seen(20, 100, 100), ALL);
		check(t.timers().size() == 1, "timers: still empty on the next scan, the same timer is kept");
		check(t.timers().get(0).start == 600L, "timers: ...not restarted");
		t.scan(1800L, seen(10, 100, 100), ALL);
		check(t.timers().isEmpty(), "timers: the rock back is the timer gone");

		RespawnTimers w = new RespawnTimers(new int[] { 10, 11 }, new int[] { 20, 21 }, new int[] { 5, 100 });
		w.scan(0L, seen(10, 5, 5), ALL);
		w.scan(600L, seen(21, 5, 5), ALL);
		check(w.timers().isEmpty(), "timers: turning into another rock's empty form is not this rock running out");
		w.scan(1200L, seen(11, 7, 7), ALL);
		w.scan(1800L, seen(21, 7, 7), ALL);
		check(w.timers().size() == 1 && w.timers().get(0).duration == 100 * 600L,
			"timers: the second kind runs out against its own time");

		w.scan(2400L, seen(), NONE);
		check(w.timers().size() == 1, "timers: out of the scene it is kept, since nothing can be seen to end it");
		w.scan(1800L + 100 * 600L + RespawnTimers.STALE_MS, seen(), NONE);
		check(w.timers().size() == 1, "timers: ...right up to its time and a minute more");
		w.scan(1801L + 100 * 600L + RespawnTimers.STALE_MS, seen(), NONE);
		check(w.timers().isEmpty(), "timers: ...and then dropped");

		w.scan(5000L, seen(11, 8, 8), ALL);
		w.scan(5600L, seen(21, 8, 8), ALL);
		w.scan(6200L, seen(), ALL);
		check(w.timers().isEmpty(), "timers: in the scene and no longer empty, it is gone");

		w.scan(7000L, seen(11, 9, 9), ALL);
		w.scan(7600L, seen(21, 9, 9), ALL);
		w.clear();
		check(w.timers().isEmpty(), "timers: clear forgets them");
		w.scan(8200L, seen(21, 9, 9), ALL);
		check(w.timers().isEmpty(), "timers: ...and what was live, so nothing starts after it");

		check(SkillingData.ROCK_LIVE.length == SkillingData.ROCK_DEPLETED.length
			&& SkillingData.ROCK_LIVE.length == SkillingData.ROCK_RESPAWN_TICKS.length && SkillingData.ROCK_LIVE.length > 20,
			"tables: every rock has an empty form and a time");
		check(SkillingData.TREE_LIVE.length == SkillingData.TREE_DEPLETED.length
			&& SkillingData.TREE_LIVE.length == SkillingData.TREE_RESPAWN_TICKS.length && SkillingData.TREE_LIVE.length > 5,
			"tables: every tree has a stump and a time");
	}

	// ------------------------------------------------------------------ 5. drawing

	static void drawing() throws Exception {
		check(SkillingBox.title("Woodcutting", true).equals("Woodcutting"), "box: the title while chopping is the skill");
		check(SkillingBox.title("Woodcutting", false).equals("NOT woodcutting"), "box: and NOT woodcutting when not");
		check(SkillingBox.clock(12000L).equals("0:12"), "box: 12000ms is 0:12");
		check(SkillingBox.clock(1L).equals("0:01"), "box: a part second rounds up, so it never says 0:00 while waiting");
		check(SkillingBox.clock(61000L).equals("1:01"), "box: 61 seconds is 1:01");

		check(SkillingBox.inside(0, -5, 0.01), "pie: it starts at twelve o'clock");
		check(SkillingBox.inside(5, 0, Math.PI / 2), "pie: a quarter reaches three o'clock");
		check(!SkillingBox.inside(-5, 0, Math.PI / 2), "pie: ...and not nine, so it runs clockwise");
		check(!SkillingBox.inside(0, 5, Math.PI / 2), "pie: ...nor six");
		check(SkillingBox.inside(-5, 1, Math.PI * 2), "pie: a full pie is all of it");
		check(!SkillingBox.inside(1, -5, 0.0), "pie: an empty pie is none of it");

		// The pie drawn, through a real OverlayGraphics, on black.
		int w = 40;
		int[] px = new int[w * w];
		Pix2D.bind(w, w, px);
		OverlayGraphics g = graphics();
		SkillingBox.pie(g, 20, 20, 8, 0.25, SkillingBox.PIE_FILL, SkillingBox.PIE_BORDER);
		int ne = px[16 * w + 24];
		int nw = px[16 * w + 16];
		int sw = px[24 * w + 16];
		check(ne != 0 && (ne & 0xFF) == 0 && (ne >> 16 & 0xFF) == (ne >> 8 & 0xFF),
			"pie: a quarter pie is yellow in the top right: " + Integer.toHexString(ne));
		check(nw == 0 && sw == 0, "pie: ...and clear in the other quarters");
		check(px[12 * w + 20] == SkillingBox.PIE_BORDER || px[12 * w + 20] != 0,
			"pie: there is a ring at its edge: " + Integer.toHexString(px[12 * w + 20]));
		int ring = px[20 * w + 12];
		check(ring == SkillingBox.PIE_BORDER, "pie: the ring goes all the way round, unfilled side too: " + Integer.toHexString(ring));
	}

	static OverlayGraphics graphics() throws Exception {
		Constructor<OverlayGraphics> make = OverlayGraphics.class.getDeclaredConstructor(PixFont.class, PixFont.class,
			PixFont.class);
		make.setAccessible(true);
		RecordingFont f = new RecordingFont(new ArrayList<Drawn>());
		return make.newInstance(f, f, f);
	}

	// ------------------------------------------------------------------ 6. the plugins

	static Client client;
	static PluginManager manager;
	static RecordingFont font;
	static final int W = 512;
	static final int H = 334;
	static int[] pixels = new int[W * H];
	static int tick = 1;

	static final String[] KEYS = { "woodcutting", "fishing", "mining", "cooking" };
	static final String[] NAMES = { "Woodcutting", "Fishing", "Mining", "Cooking" };

	static void setUp() {
		client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		font = new RecordingFont(new ArrayList<Drawn>());
		manager = new PluginManager(client, font, font, font);
		manager.reload();
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
		manager.onClientTick(tick++);
	}

	static PluginManager.Entry entry(String key) {
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals(key)) {
				return e;
			}
		}
		return null;
	}

	static Plugin plugin(String key) {
		try {
			Field f = PluginManager.Entry.class.getDeclaredField("plugin");
			f.setAccessible(true);
			return (Plugin) f.get(entry(key));
		} catch (Exception e) {
			return null;
		}
	}

	static void only(String key) {
		for (PluginManager.Entry e : manager.getPlugins()) {
			manager.setEnabled(e, e.key.equals(key));
		}
	}

	static void set(String key, String setting, String value) {
		PluginManager.Entry e = entry(key);
		for (PluginConfig.Item item : e.getConfig().getItems()) {
			if (item.key.equals(setting)) {
				e.getConfig().set(item, value);
				return;
			}
		}
		check(false, key + " has a setting called " + setting);
	}

	static void chat(String line) {
		manager.onChatMessage("", line, 0);
	}

	static void anim(int seq) {
		Client.localPlayer.field1171 = seq;
	}

	/** Time passes by this much, and a game tick lands at the end of it. */
	static void pass(long ms) {
		now += ms;
		manager.onGameTick();
	}

	static void logout() {
		client.ingame = false;
		manager.onClientTick(tick++);
	}

	static void login() {
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		manager.onClientTick(tick++);
	}

	static List<Drawn> frame() {
		font.rows.clear();
		java.util.Arrays.fill(pixels, 0);
		Pix2D.bind(W, H, pixels);
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);
		return new ArrayList<Drawn>(font.rows);
	}

	static Drawn find(List<Drawn> rows, String text) {
		for (Drawn d : rows) {
			if (d.text.equals(text)) {
				return d;
			}
		}
		return null;
	}

	static boolean has(String text) {
		return find(frame(), text) != null;
	}

	static int colourOf(String text) {
		Drawn d = find(frame(), text);
		return d == null ? -1 : d.colour;
	}

	/** The right-hand value on the row whose label is this, by baseline. */
	static String value(String label) {
		List<Drawn> rows = frame();
		Drawn l = find(rows, label);
		if (l == null) {
			return null;
		}
		for (Drawn d : rows) {
			if (d != l && d.y == l.y && d.x > l.x) {
				return d.text;
			}
		}
		return null;
	}

	static void pluginList() {
		for (int i = 0; i < KEYS.length; i++) {
			PluginManager.Entry e = entry(KEYS[i]);
			check(e != null && e.name.equals(NAMES[i]), "list: " + NAMES[i] + " is its own row in the plugin list");
			check(e != null && !e.isEnabled(), "list: " + NAMES[i] + " starts switched off");
			Plugin p = plugin(KEYS[i]);
			jagex2.client.plugin.PluginDescriptor d = p == null ? null
				: p.getClass().getAnnotation(jagex2.client.plugin.PluginDescriptor.class);
			check(d != null && d.apiLevel() == 15 && PluginApi.supports(d.apiLevel()),
				"list: " + NAMES[i] + " asks for API level 15, which this client has");
		}
		check(PluginApi.LEVEL >= 15, "list: the client is at least API level 15");
		anim(-1);
		Client.localPlayer.field1171 = 867;
		check(newContextAnimation() == 867, "api: getPlayerAnimation reads the local player's seq");
		Client.localPlayer = null;
		check(newContextAnimation() == -1, "api: ...and -1 with no player");
		Client.localPlayer = new ClientPlayer();
		check(newContextAnimation() == -1, "api: ...and -1 for a player playing nothing");
	}

	static int newContextAnimation() {
		try {
			Field f = Plugin.class.getDeclaredField("ctx");
			f.setAccessible(true);
			only("woodcutting");
			jagex2.client.plugin.PluginContext ctx = (jagex2.client.plugin.PluginContext) f.get(plugin("woodcutting"));
			return ctx.getPlayerAnimation();
		} catch (Exception e) {
			return -999;
		}
	}

	static final int RUNE_AXE = 867;   // pack/seq.pack human_woodcutting_rune_axe
	static final int SMALLNET = 621;   // human_smallnet
	static final int BRONZE_PICK = 625; // human_mining_bronze_pickaxe
	static final int FIRE = 897;       // human_firecooking

	static void woodcutting() {
		only("woodcutting");
		login();
		anim(-1);
		check(!has("Woodcutting") && !has("NOT woodcutting"), "woodcutting: no box before the first log");
		manager.onChatMessage("Bob", "You get some logs.", 2);
		check(!has("NOT woodcutting"), "woodcutting: somebody saying it in public chat is not a log");
		chat("You get some logs.");
		long first = now;
		check(colourOf("NOT woodcutting") == SkillingBox.RED, "woodcutting: a log with no swing is NOT woodcutting, in red");
		check("1".equals(value("Logs cut:")), "woodcutting: Logs cut: 1 (" + value("Logs cut:") + ")");
		check(!has("Logs/hr:"), "woodcutting: no rate from one log");
		anim(RUNE_AXE);
		check(colourOf("Woodcutting") == SkillingBox.GREEN, "woodcutting: swinging an axe is Woodcutting, in green");
		pass(600L);
		anim(-1);
		pass(SkillingSession.GRACE_MS - 600L);
		check(has("Woodcutting"), "woodcutting: between swings it still says Woodcutting");
		pass(601L);
		check(has("NOT woodcutting"), "woodcutting: three seconds on with no swing, NOT woodcutting");
		anim(Integer.MAX_VALUE);
		check(has("NOT woodcutting"), "woodcutting: some other animation is not chopping");
		anim(SkillingData.WOODCUTTING_ANIMS[SkillingData.WOODCUTTING_ANIMS.length - 1]);
		check(has("Woodcutting"), "woodcutting: the 3rd Age axe's own chop counts too");
		anim(-1);

		now += 10 * MIN;
		chat("You get some oak logs.");
		now += 10 * MIN;
		chat("You get some willow logs.");
		check("3".equals(value("Logs cut:")), "woodcutting: three different logs are 3 cut");
		String rate = Long.toString(3 * 3600000L / (now - first));
		check(rate.equals(value("Logs/hr:")) && rate.equals("8"),
			"woodcutting: three in just over twenty minutes is 8/hr, from the first log to now (" + value("Logs/hr:") + ")");

		set("woodcutting", "showWoodcuttingState", "false");
		check(!has("Woodcutting") && !has("NOT woodcutting") && has("Logs cut:"),
			"woodcutting: the state can be hidden and the stats stay");
		set("woodcutting", "showWoodcuttingState", "true");
		set("woodcutting", "showWoodcuttingStats", "false");
		check(has("NOT woodcutting") && !has("Logs cut:"), "woodcutting: the stats can be hidden and the state stays");
		set("woodcutting", "showWoodcuttingStats", "true");

		pass(5 * MIN - 1000L);
		check(has("Logs cut:"), "woodcutting: just under five minutes idle the session is kept");
		pass(1000L);
		check(!has("Logs cut:") && !has("NOT woodcutting"), "woodcutting: five minutes idle and it resets");
		set("woodcutting", "statTimeout", "1");
		chat("You get some logs.");
		pass(MIN);
		check(!has("Logs cut:"), "woodcutting: the reset follows the setting, 1 minute");
		set("woodcutting", "statTimeout", "5");

		// OFF FIRST. ctx.notify says nothing twice within a second and a half of real time, so a
		// silence straight after a notification would prove nothing about the setting.
		set("woodcutting", "showNestNotification", "false");
		int before = chatCount();
		chat(WoodcuttingPlugin.NEST_MESSAGE);
		check(chatCount() == before, "woodcutting: no nest notification with the setting off");
		set("woodcutting", "showNestNotification", "true");
		before = chatCount();
		chat(WoodcuttingPlugin.NEST_MESSAGE);
		check(chatCount() > before && lastChat().indexOf("nest") >= 0, "woodcutting: ...and a falling nest is notified with it on");

		chat("You get some logs.");
		logout();
		login();
		check(!has("Logs cut:"), "woodcutting: logging out ends the session");
	}

	static void fishing() {
		only("fishing");
		login();
		anim(-1);
		chat("You catch a scorpion!");
		check(!has("NOT fishing"), "fishing: a scorpion starts no session");
		chat("You catch some shrimps.");
		check(colourOf("NOT fishing") == SkillingBox.RED, "fishing: a catch with no cast is NOT fishing, in red");
		check("1".equals(value("Caught fish:")), "fishing: Caught fish: 1");
		anim(SMALLNET);
		check(colourOf("Fishing") == SkillingBox.GREEN, "fishing: casting a net is Fishing, in green");
		now += 3 * MIN;
		chat("You catch some anchovies.");
		chat("You catch a herring.");
		check("3".equals(value("Caught fish:")), "fishing: three caught");
		check("60".equals(value("Fish/hr:")), "fishing: three in three minutes is 60/hr (" + value("Fish/hr:") + ")");
		set("fishing", "showFishingStats", "false");
		check(!has("Fishing") && !has("Caught fish:"), "fishing: session stats off is no box at all, as in RuneLite");
		set("fishing", "showFishingStats", "true");

		FishingPlugin p = (FishingPlugin) plugin("fishing");
		int spot = SkillingData.SPOT_NPCS[3];
		manager.onMenuOptionClicked("Net", 0, 0, 0, 0,
			new MenuOptionClicked.Target(MenuOptionClicked.Target.NPC, spot, 1, 10, 10));
		check(p != null && p.currentKind == FishingPlugin.kindOf(spot), "fishing: clicking a spot makes it the current kind");
		manager.onMenuOptionClicked("Talk-to", 0, 0, 0, 0,
			new MenuOptionClicked.Target(MenuOptionClicked.Target.NPC, 1, 1, 10, 10));
		check(p != null && p.currentKind == FishingPlugin.kindOf(spot), "fishing: talking to a man leaves it alone");
		logout();
		login();
		check(p != null && p.currentKind == -1 && !has("Caught fish:"), "fishing: logging out forgets the spot and the session");
	}

	static void mining() {
		only("mining");
		login();
		anim(-1);
		chat("You manage to mine some copper.");
		check(colourOf("NOT mining") == SkillingBox.RED, "mining: ore with no swing is NOT mining, in red");
		check("1".equals(value("Total mined:")), "mining: Total mined: 1");
		anim(BRONZE_PICK);
		check(colourOf("Mining") == SkillingBox.GREEN, "mining: swinging a pickaxe is Mining, in green");
		chat("You just mined an Opal!");
		chat("You just found a Sapphire!");
		check("2".equals(value("Total mined:")), "mining: a gem rock counts, a found gem does not");
		check(!has("Mined/hr:"), "mining: no rate from two");
		chat("@gre@You manage to mine some tin.@whi@");
		check("3".equals(value("Total mined:")), "mining: a line with colour tags in it still counts");
		check(has("Mined/hr:"), "mining: three mined and there is a rate");
		set("mining", "showMiningState", "false");
		check(!has("Mining") && has("Total mined:"), "mining: the state can be hidden");
		set("mining", "showMiningState", "true");
		set("mining", "showMiningStats", "false");
		check(has("Mining") && !has("Total mined:"), "mining: the stats can be hidden");
		set("mining", "showMiningStats", "true");

		// Essence: no line, so the pack. A one-component cache, as GameStateTest builds one.
		Component inv = inventory();
		int ess = SkillingData.ESSENCE[0];
		logout();
		login();
		anim(BRONZE_PICK);
		inv.invSlotObjId[0] = ess + 1;
		inv.invSlotObjCount[0] = 1;
		pass(600L);
		check(!has("Total mined:"), "mining: essence already carried at the first look is not mined");
		inv.invSlotObjId[1] = ess + 1;
		inv.invSlotObjCount[1] = 1;
		pass(600L);
		check("1".equals(value("Total mined:")), "mining: an essence more while swinging is one mined");
		inv.invSlotObjId[2] = SkillingData.ESSENCE[1] + 1;
		inv.invSlotObjCount[2] = 1;
		pass(600L);
		check("2".equals(value("Total mined:")), "mining: pure essence counts too");
		anim(-1);
		pass(SkillingSession.GRACE_MS + 600L);
		inv.invSlotObjId[3] = ess + 1;
		inv.invSlotObjCount[3] = 1;
		pass(600L);
		check("2".equals(value("Total mined:")), "mining: essence arriving when not mining is not counted");
		logout();
		login();
		anim(BRONZE_PICK);
		inv.invSlotObjId[4] = ess + 1;
		inv.invSlotObjCount[4] = 1;
		pass(600L);
		check(!has("Total mined:"), "mining: after a logout the pack is looked at afresh, not compared with before");
		Component.types = null;
		Component.data = null;
		logout();
		login();
	}

	static Component inventory() {
		int com = 3214;
		Component.types = new Component[com + 1];
		Component.data = new byte[com + 1][];
		Component inv = new Component();
		inv.type = 2;
		inv.width = 4;
		inv.height = 7;
		inv.invSlotObjId = new int[28];
		inv.invSlotObjCount = new int[28];
		Component.types[com] = inv;
		return inv;
	}

	static void cooking() {
		only("cooking");
		login();
		anim(-1);
		check(!has("NOT cooking"), "cooking: no box before cooking anything");
		chat("You successfully cook some shrimps.");
		check(colourOf("NOT cooking") == SkillingBox.RED, "cooking: cooked with no stir is NOT cooking, in red");
		anim(FIRE);
		check(colourOf("Cooking") == SkillingBox.GREEN, "cooking: cooking on a fire is Cooking, in green");
		check("0".equals(value("Burnt:")), "cooking: Burnt: 0 shows before anything burns (" + value("Burnt:") + ")");
		now += 6 * MIN;
		chat("You roast a lobster.");
		chat("You accidentally burn the lobster.");
		check("2 (20/hr)".equals(value("Cooked:")), "cooking: Cooked: 2 (20/hr) (" + value("Cooked:") + ")");
		check("1 (33.3%)".equals(value("Burnt:")), "cooking: Burnt: 1 (33.3%) (" + value("Burnt:") + ")");

		chat(CookingPlugin.WINE_MESSAGE);
		check("0:12".equals(value("Wine:")), "cooking: a jug of wine starts twelve seconds (" + value("Wine:") + ")");
		check(has("Fermenting"), "cooking: in a box of its own");
		pass(6000L);
		check("0:06".equals(value("Wine:")), "cooking: six seconds on, 0:06 (" + value("Wine:") + ")");
		chat(CookingPlugin.WINE_MESSAGE);
		check("0:12".equals(value("Wine:")), "cooking: another jug starts it again, as the server's timer does");
		pass(12000L);
		check(!has("Wine:"), "cooking: fermented, the timer is gone");
		set("cooking", "fermentTimer", "false");
		chat(CookingPlugin.WINE_MESSAGE);
		check(!has("Wine:"), "cooking: with the timer off there is none");
		set("cooking", "fermentTimer", "true");

		pass(5 * MIN);
		check(!has("Cooked:"), "cooking: five minutes idle and it resets");
		chat(CookingPlugin.WINE_MESSAGE);
		check(has("Wine:") && !has("Cooked:"), "cooking: the wine timer shows without a cooking session");
		logout();
		login();
		check(!has("Wine:"), "cooking: logging out ends the timer");
	}

	static void together() {
		for (PluginManager.Entry e : manager.getPlugins()) {
			boolean mine = false;
			for (String k : KEYS) {
				mine |= e.key.equals(k);
			}
			manager.setEnabled(e, mine);
		}
		login();
		anim(-1);
		chat("You get some logs.");
		List<Drawn> f = frame();
		check(find(f, "Logs cut:") != null && find(f, "Caught fish:") == null && find(f, "Total mined:") == null
			&& find(f, "Cooked:") == null, "together: a log is the woodcutting box's alone, with all four on");
		manager.setEnabled(entry("woodcutting"), false);
		check(!has("Logs cut:"), "together: switching Woodcutting off takes its box with it");
		manager.setEnabled(entry("woodcutting"), true);
		check(!has("Logs cut:"), "together: and back on it starts a fresh session");
	}

	static int chatCount() {
		int n = 0;
		for (int i = 0; i < client.messageText.length; i++) {
			if (client.messageText[i] != null) {
				n++;
			}
		}
		return n;
	}

	static String lastChat() {
		return client.messageText[0] == null ? "" : client.messageText[0];
	}

	// ------------------------------------------------------------------ a font that remembers

	static final class Drawn {

		final int x;
		final int y;
		final int colour;
		final String text;

		Drawn(int x, int y, int colour, String text) {
			this.x = x;
			this.y = y;
			this.colour = colour;
			this.text = text;
		}
	}

	static final class RecordingFont extends PixFont {

		final List<Drawn> rows;

		RecordingFont(List<Drawn> rows) {
			this.rows = rows;
			this.height = 12;
			java.util.Arrays.fill(this.charAdvance, 4);
		}

		public int stringWid(String text) {
			return text == null ? 0 : text.length() * 4;
		}

		public int stringWidTag(String text) {
			return this.stringWid(text);
		}

		public void drawStringTag(int colour, int x, int y, boolean shadow, String text) {
			this.rows.add(new Drawn(x, y, colour, text));
		}

		public void drawString(int x, int colour, int y, String text) {
			this.rows.add(new Drawn(x, y, colour, text));
		}
	}
}
