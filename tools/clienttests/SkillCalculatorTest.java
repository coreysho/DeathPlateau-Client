/*
 * Headless test for the Skill calculator plugin, the tables under it and the page API it added at
 * level 30: ConfigList.fields, fieldText, fieldTip and onField, the boxes PanelPage draws for them,
 * and Sprite.copy.
 *
 * WHAT THIS GUARDS. The numbers. A calculator that says 22 willow logs when the game wants 23 looks
 * exactly like one that is right, so the tables are regenerated against the content with --check,
 * spot-checked against the content's own files, and every count on the page is worked out here by
 * hand from the game's experience curve: a level typed comes back as its experience, the count is
 * rounded up, a bonus rounds down the way the content's script does, exclusive bonuses untick each
 * other, the rate multiplies last, and the search, the selection and the boxes do what they say.
 */
package jagex2.client.plugin.ui;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;

import jagex2.client.Client;
import jagex2.client.Stats;
import jagex2.client.plugin.ConfigList;
import jagex2.client.plugin.PluginApi;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.PluginManager;

public class SkillCalculatorTest {

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static Client client;
	static PluginManager manager;
	static Class<?> data;
	static Class<?> plugin;

	public static void main(String[] args) throws Exception {
		data = Class.forName("jagex2.client.plugin.builtin.SkillCalculatorData");
		plugin = Class.forName("jagex2.client.plugin.builtin.SkillCalculatorPlugin");

		System.out.println("1. the plugin");
		PluginDescriptor d = plugin.getAnnotation(PluginDescriptor.class);
		check(d != null && "Skill Calculator".equals(d.name()) && "Enable the Skill Calculator panel".equals(d.description()),
			"RuneLite's name and description");
		check(d != null && d.enabledByDefault() && "skillcalculator".equals(d.key()),
			"on by default, as RuneLite's is - a page on the rail, nothing in the game");
		check(d != null && d.apiLevel() == 30 && PluginApi.supports(30), "it says it needs API 30, which this client provides");
		check(Icons.isKnown("calc"), "its rail icon is one of the sidebar's own");

		System.out.println();
		System.out.println("2. the tables");
		tables();

		System.out.println();
		System.out.println("3. the experience curve");
		curve();

		if (java.awt.GraphicsEnvironment.isHeadless()) {
			System.out.println("  SKIP  no display, so a Client cannot be constructed");
			finish();
		}
		client = new Client();
		manager = new PluginManager(client, null, null, null);
		client.plugins = manager;
		manager.reload();
		for (PluginManager.Entry entry : manager.getPlugins()) {
			if (entry.isEnabled() != entry.key.equals("skillcalculator")) {
				manager.setEnabled(entry, entry.key.equals("skillcalculator"));
			}
		}
		manager.onClientTick(1);

		System.out.println();
		System.out.println("4. the page");
		pageChecks();

		System.out.println();
		System.out.println("5. the boxes on the page");
		boxes();

		System.out.println();
		System.out.println("6. Sprite.copy");
		spriteCopy();
		finish();
	}

	static void finish() {
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed");
		System.exit(0);
	}

	static Object get(Class<?> type, String name) throws Exception {
		Field f = type.getDeclaredField(name);
		f.setAccessible(true);
		return f.get(null);
	}

	static int[] SKILLS;
	static String[][] NAMES;
	static int[][] LEVELS;
	static int[][] XP;
	static int[][] ICONS;
	static int[][] EXCLUDED;
	static String[][] BONUS_NAMES;
	static int[] RATES;
	static String[] RATE_NAMES;

	/** Which calculator a stat is, or -1. */
	static int calc(String skill) {
		for (int i = 0; i < SKILLS.length; i++) {
			if (Stats.field1504[SKILLS[i]].equals(skill)) {
				return i;
			}
		}
		return -1;
	}

	static int action(int c, String name) {
		for (int i = 0; i < NAMES[c].length; i++) {
			if (NAMES[c][i].equals(name)) {
				return i;
			}
		}
		return -1;
	}

	// ------------------------------------------------------------------ 2

	static void tables() throws Exception {
		SKILLS = (int[]) get(data, "SKILLS");
		NAMES = (String[][]) get(data, "NAMES");
		LEVELS = (int[][]) get(data, "LEVELS");
		XP = (int[][]) get(data, "XP");
		ICONS = (int[][]) get(data, "ICONS");
		EXCLUDED = (int[][]) get(data, "EXCLUDED");
		BONUS_NAMES = (String[][]) get(data, "BONUS_NAMES");
		RATES = (int[]) get(data, "RATES");
		RATE_NAMES = (String[]) get(data, "RATE_NAMES");
		int[][] num = (int[][]) get(data, "BONUS_NUM");
		int[][] den = (int[][]) get(data, "BONUS_DEN");
		int[][] group = (int[][]) get(data, "BONUS_GROUP");

		String[] order = { "mining", "agility", "smithing", "herblore", "fishing", "thieving", "cooking", "prayer",
			"crafting", "firemaking", "magic", "fletching", "woodcutting", "runecraft", "farming", "construction", "hunter" };
		boolean named = SKILLS.length == order.length;
		for (int i = 0; named && i < order.length; i++) {
			named = order[i].equals(Stats.field1504[SKILLS[i]]);
		}
		check(named, "seventeen calculators in RuneLite's order, each the client's own stat (" + SKILLS.length + ")");

		boolean shaped = NAMES.length == SKILLS.length && LEVELS.length == SKILLS.length && XP.length == SKILLS.length
			&& ICONS.length == SKILLS.length && EXCLUDED.length == SKILLS.length && BONUS_NAMES.length == SKILLS.length
			&& num.length == SKILLS.length && den.length == SKILLS.length && group.length == SKILLS.length;
		boolean sane = true;
		boolean ordered = true;
		int total = 0;
		for (int c = 0; shaped && c < SKILLS.length; c++) {
			int n = NAMES[c].length;
			shaped = n > 0 && LEVELS[c].length == n && XP[c].length == n && ICONS[c].length == n && EXCLUDED[c].length == n
				&& num[c].length == BONUS_NAMES[c].length && den[c].length == BONUS_NAMES[c].length
				&& group[c].length == BONUS_NAMES[c].length;
			for (int i = 0; shaped && i < n; i++) {
				total++;
				sane &= LEVELS[c][i] >= 1 && LEVELS[c][i] <= 99 && XP[c][i] > 0 && NAMES[c][i].length() > 0;
				sane &= (EXCLUDED[c][i] >> BONUS_NAMES[c].length) == 0;
				if (i > 0) {
					ordered &= LEVELS[c][i - 1] <= LEVELS[c][i];
				}
			}
			for (int b = 0; shaped && b < den[c].length; b++) {
				sane &= num[c][b] > 0 && den[c][b] > 0;
			}
		}
		check(shaped, "every table has a row for every action of every calculator (" + total + " actions)");
		check(sane, "every action needs a level from 1 to 99 and pays experience; every option is a real ratio");
		check(ordered, "each calculator's actions are in level order, as RuneLite lists them");
		check(RATES.length == 3 && RATES[0] == 1 && RATES[1] == 5 && RATES[2] == 10 && RATE_NAMES.length == 3,
			"the three experience rates an account can play at: 1x, 5x and 10x");

		int wc = calc("woodcutting");
		int willow = wc < 0 ? -1 : action(wc, "Willow logs");
		check(willow >= 0 && LEVELS[wc][willow] == 30 && XP[wc][willow] == 675,
			"willow logs: level 30, 67.5 xp, as trees.dbrow has them");
		check(wc >= 0 && BONUS_NAMES[wc].length == 1 && "Lumberjack outfit".equals(BONUS_NAMES[wc][0])
			&& num[wc][0] == 1025 && den[wc][0] == 1000, "woodcutting's option is the Lumberjack outfit's 2.5%");
		int pr = calc("prayer");
		boolean altars = pr >= 0 && BONUS_NAMES[pr].length >= 2;
		for (int b = 0; altars && b < BONUS_NAMES[pr].length; b++) {
			altars = group[pr][b] == group[pr][0] && group[pr][b] >= 0;
		}
		check(altars, "the Prayer altars are one exclusive group, as RuneLite's cannot be stacked");
		int fm = calc("farming");
		check(fm >= 0 && BONUS_NAMES[fm].length == 1 && "Farmer's outfit".equals(BONUS_NAMES[fm][0]),
			"farming's outfit is found in farming_actions.rs2, where its ~farming_xp is");
		int ag = calc("agility");
		check(ag >= 0 && BONUS_NAMES[ag].length == 1 && "Graceful outfit".equals(BONUS_NAMES[ag][0])
			&& num[ag][0] == 1025 && den[ag][0] == 1000,
			"agility's option is the Graceful outfit's 2.5%, though its ~agility_xp rolls the fraction");

		File content = new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
		if (!new File(content, "scripts").isDirectory()) {
			System.out.println("  SKIP  no content at " + content + ", so the tables cannot be checked against it");
			return;
		}
		String trees = new String(Files.readAllBytes(new File(content,
			"scripts/skill_woodcutting/configs/trees.dbrow").toPath()), StandardCharsets.UTF_8).replace("\r", "");
		int at = trees.indexOf("[yew_tree_table]");
		int lvl = trees.indexOf("data=levelrequired,", at);
		int exp = trees.indexOf("data=productexp,", at);
		int yew = wc < 0 ? -1 : action(wc, "Yew logs");
		check(at >= 0 && yew >= 0
			&& trees.substring(lvl + 19, trees.indexOf('\n', lvl)).equals(Integer.toString(LEVELS[wc][yew]))
			&& trees.substring(exp + 16, trees.indexOf('\n', exp)).equals(Integer.toString(XP[wc][yew])),
			"yew logs read straight out of the content's trees.dbrow agree with the table");
		String objPack = new String(Files.readAllBytes(new File(content, "pack/obj.pack").toPath()), StandardCharsets.UTF_8);
		check(yew >= 0 && objPack.contains("\n" + ICONS[wc][yew] + "=yew_logs"), "and its picture is yew_logs, by its id in pack/obj.pack");

		String python = System.getProperty("dp.python", "python3");
		try {
			ProcessBuilder pb = new ProcessBuilder(python, "tools/skillcalc/make_skillcalc.py", "--check",
				"--content", content.getAbsolutePath());
			pb.directory(new File(System.getProperty("dp.root", ".")));
			pb.redirectErrorStream(true);
			Process proc = pb.start();
			java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
			byte[] buf = new byte[4096];
			int n;
			while ((n = proc.getInputStream().read(buf)) > 0) {
				out.write(buf, 0, n);
			}
			int code = proc.waitFor();
			check(code == 0, "SkillCalculatorData is up to date with the content (" + out.toString("UTF-8").trim() + ")");
		} catch (Throwable error) {
			check(false, "the generator ran (" + error + ")");
		}
	}

	// ------------------------------------------------------------------ 3

	/** The plugin's package-private static helper; this test lives in another package. */
	static java.lang.reflect.Method staticMethod(String name) throws Exception {
		java.lang.reflect.Method m = plugin.getDeclaredMethod(name, int.class);
		m.setAccessible(true);
		return m;
	}

	static int xpFor(int level) throws Exception {
		return ((Integer) staticMethod("xpForLevel").invoke(null, level)).intValue();
	}

	static int levelFor(int xp) throws Exception {
		return ((Integer) staticMethod("levelForXp").invoke(null, xp)).intValue();
	}

	static void curve() throws Exception {
		check(xpFor(1) == 0 && xpFor(2) == 83 && xpFor(30) == 13363 && xpFor(99) == 13034431 && xpFor(126) == 188884740,
			"the game's curve: 83 at 2, 13,363 at 30, 13,034,431 at 99 and 188,884,740 at 126");
		boolean round = true;
		for (int level = 1; level <= 126; level++) {
			round &= levelFor(xpFor(level)) == level && (level == 1 || levelFor(xpFor(level) - 1) == level - 1);
		}
		check(round, "every level's experience is that level, and one point less is the level below");
		check(levelFor(200000000) == 126 && xpFor(127) == xpFor(126) && xpFor(0) == 0,
			"bounded at 126, RuneLite's last virtual level, and at 1");
		boolean client = true;
		new Client(); // fills the client's own table
		for (int level = 2; level <= 99; level++) {
			client &= Client.levelExperience[level - 2] == xpFor(level);
		}
		check(client, "and it is the client's own table, level for level");
	}

	// ------------------------------------------------------------------ 4

	static PluginManager.PanelSnapshot page() {
		for (PluginManager.PanelSnapshot s : manager.snapshotPanels()) {
			if (s.entry.key.equals("skillcalculator")) {
				return s;
			}
		}
		return null;
	}

	/** The row whose label is {@code label}, or null. */
	static ConfigList.Row row(PluginManager.PanelSnapshot s, String label) {
		for (ConfigList.Row r : s.rows) {
			if (r.label.equals(label)) {
				return r;
			}
		}
		return null;
	}

	static long ceilDiv(long a, long b) {
		return (a + b - 1) / b;
	}

	static void pageChecks() throws Exception {
		PluginManager.PanelSnapshot s = page();
		check(s != null && "Skill Calculator".equals(s.title) && "calc".equals(s.icon), "a page on the rail named Skill Calculator, with the calculator icon");
		check(s != null && s.tabs.length == SKILLS.length && s.selectedTab == -1 && s.rows.isEmpty()
			&& s.fields.length == 0 && s.searchHint == null, "a strip of seventeen skills and nothing else until one is picked");
		check(s != null && "Woodcutting".equals(s.tabTips[calc("woodcutting")]), "each skill named on its tab");

		int wc = calc("woodcutting");
		client.skillExperience[8] = 13363 + 100; // level 30 and a bit
		s.selectTab(wc);
		s = page();
		check(s.selectedTab == wc, "clicking Woodcutting opens it");
		check(s.fields.length == 4 && "Current Level".equals(s.fields[0]) && "Current Experience".equals(s.fields[1])
			&& "Target Level".equals(s.fields[2]) && "Target Experience".equals(s.fields[3]), "RuneLite's four boxes, in its order");
		check("30".equals(s.fieldTexts[0]) && "13,463".equals(s.fieldTexts[1]) && "31".equals(s.fieldTexts[2])
			&& "14,833".equals(s.fieldTexts[3]), "filled from your own experience, the target one level up ("
			+ java.util.Arrays.toString(s.fieldTexts) + ")");
		check("1,370 XP required to reach target XP".equals(s.fieldTips[3]), "and the target's tooltip says how much is left, as RuneLite's");
		check("Search".equals(s.searchHint) && s.searchAsYouType, "a search box that filters as you type");

		ConfigList.Row rate = s.rows.get(0);
		check("Experience rate".equals(rate.label) && RATE_NAMES[0].equals(rate.action), "the rate first, at realism");
		ConfigList.Row outfit = s.rows.get(1);
		check("Lumberjack outfit (2.5%)".equals(outfit.label) && "Off".equals(outfit.action), "then the outfit, off, with RuneLite's percentage");
		ConfigList.Row sum = s.rows.get(2);
		check("No action selected".equals(sum.label) && sum.action == null, "then the sum of the selection, empty");

		ConfigList.Row willow = row(s, "Willow logs");
		long need = 14833 - 13463;
		check(willow != null && "Lvl. 30 (67.5 exp)".equals(willow.detail) && String.valueOf(ceilDiv(need * 10, 675)).equals(willow.value),
			"willow logs: level 30, 67.5 exp, and " + ceilDiv(need * 10, 675) + " of them to go (" + (willow == null ? "-" : willow.value) + ")");
		ConfigList.Row yew = row(s, "Yew logs");
		check(yew != null && yew.detail.endsWith(", not before the target"), "an action past the target says so (RuneLite's red)");
		check(willow != null && willow.clickable && !willow.removable, "an action is clicked to add it up, and cannot be removed");

		// A target typed as a level comes back with its experience, and the counts follow.
		s.field(2, "35");
		s = page();
		need = 22406 - 13463;
		willow = row(s, "Willow logs");
		check("35".equals(s.fieldTexts[2]) && "22,406".equals(s.fieldTexts[3]), "a target level typed comes back with its experience");
		check(willow != null && String.valueOf(ceilDiv(need * 10, 675)).equals(willow.value), "and every count follows, rounded up");
		ConfigList.Row teak = row(s, "Teak logs");
		check(teak != null && teak.detail.endsWith(", not before the target"), "an action AT the target level is not before it, as RuneLite colours it");
		s.field(2, "46");
		s = page();
		ConfigList.Row maple = row(s, "Maple logs");
		check(maple != null && maple.detail.endsWith(", unlocks on the way"), "an action between now and the target says so (RuneLite's orange)");
		s.field(2, "35");
		s = page();

		s.field(3, "1,000,000 xp");
		s = page();
		check("1,000,000".equals(s.fieldTexts[3]) && Integer.toString(levelFor(1000000)).equals(s.fieldTexts[2]),
			"a target typed as experience, commas and words and all, comes back with its level");
		s.field(1, "abc");
		s = page();
		check("1".equals(s.fieldTexts[0]) && "0".equals(s.fieldTexts[1]), "nonsense in a box reads as nothing, as RuneLite's");
		s.field(0, "500");
		s = page();
		check("126".equals(s.fieldTexts[0]) && "188,884,740".equals(s.fieldTexts[1]), "a level past 126 is 126");
		s.field(3, "5");
		s = page();
		check("126".equals(s.fieldTexts[0]) && "126".equals(s.fieldTexts[2]) && "188,884,740".equals(s.fieldTexts[3]),
			"a target under the current experience moves to the next level, bounded");
		s.field(0, "30");
		s.field(2, "31");
		s = page();
		check("13,363".equals(s.fieldTexts[1]) && "14,833".equals(s.fieldTexts[3]), "a current level typed comes back with its experience");

		// The outfit, rounding down as the content does.
		need = 14833 - 13363;
		s.act(1);
		s = page();
		willow = row(s, "Willow logs");
		long boosted = 675 + 675 * 25 / 1000;
		check("On".equals(s.rows.get(1).action) && willow != null && ("Lvl. 30 (" + tenths(boosted) + " exp)").equals(willow.detail)
			&& String.valueOf(ceilDiv(need * 10, boosted)).equals(willow.value),
			"the outfit on: " + tenths(boosted) + " exp a willow log, rounded down as outfit_xp.rs2 rounds it (" + (willow == null ? "-" : willow.detail) + ")");
		s.act(1);

		// The rate: last, and kept.
		s = page();
		s.act(0);
		s = page();
		willow = row(s, "Willow logs");
		check("5x".equals(s.rows.get(0).action) && willow != null && "Lvl. 30 (337.5 exp)".equals(willow.detail)
			&& String.valueOf(ceilDiv(need * 10, 675 * 5)).equals(willow.value), "5x: five times the experience, a fifth of the logs");
		check("5x".equals(onDisk("rate.txt")), "the rate is kept in the plugin's file");
		manager.setEnabled(entry("skillcalculator"), false);
		manager.setEnabled(entry("skillcalculator"), true);
		manager.onClientTick(2);
		s = page();
		check(s.selectedTab == -1, "switched off and on: back to the strip");
		s.selectTab(wc);
		s = page();
		check("5x".equals(s.rows.get(0).action), "and the rate read back");
		s.act(0);
		s.act(0);
		s = page();
		check(RATE_NAMES[0].equals(s.rows.get(0).action), "the button cycles 1x, 5x, 10x and round again");

		// The search.
		s.search("oak");
		s = page();
		int shown = 0;
		boolean onlyOak = true;
		for (ConfigList.Row r : s.rows) {
			if (r.clickable) {
				shown++;
				onlyOak &= r.label.toLowerCase().contains("oak");
			}
		}
		check(shown >= 1 && onlyOak && "oak".equals(s.searchText), "searching \"oak\" leaves only the oak actions (" + shown + ")");
		s.search("");
		s = page();

		// The selection's sum: RuneLite's combined slot.
		willow = row(s, "Willow logs");
		ConfigList.Row oak = row(s, "Oak logs");
		s.click(willow.index);
		s.click(oak.index);
		s = page();
		sum = s.rows.get(2);
		long both = 675 + 375;
		check("2 actions selected".equals(sum.label) && (tenths(both) + " exp - " + ceilDiv(need * 10, both) + " actions").equals(sum.detail),
			"two actions clicked: their experience together and how many of the pair (" + sum.detail + ")");
		check(row(s, "Willow logs (selected)") != null, "and each says it is selected");
		s.click(row(s, "Willow logs (selected)").index);
		s = page();
		check("1 action selected".equals(s.rows.get(2).label), "a second click takes one out");
		check("Clear".equals(s.rows.get(2).action), "with a Clear button");
		s.act(2);
		s = page();
		check("No action selected".equals(s.rows.get(2).label), "which empties it");

		// Another skill: RuneLite clears the options and the selection.
		s.act(1);
		s.click(row(page(), "Willow logs").index);
		int pr = calc("prayer");
		client.skillExperience[5] = 0;
		page().selectTab(pr);
		s = page();
		check(s.selectedTab == pr && "1".equals(s.fieldTexts[0]) && "2".equals(s.fieldTexts[2]), "Prayer opens at your own level 1, target 2");
		check("No action selected".equals(row(s, "No action selected") == null ? "" : "No action selected"), "with the selection cleared");
		// Exclusive altars.
		int ecto = -1;
		int chaos = -1;
		for (int b = 0; b < BONUS_NAMES[pr].length; b++) {
			if (BONUS_NAMES[pr][b].equals("Ectofuntus")) {
				ecto = b;
			}
			if (BONUS_NAMES[pr][b].equals("Chaos altar")) {
				chaos = b;
			}
		}
		check(ecto >= 0 && chaos >= 0, "the Ectofuntus and the chaos altar are both options");
		boolean allOff = true;
		for (int b = 0; b < BONUS_NAMES[pr].length; b++) {
			allOff &= "Off".equals(s.rows.get(1 + b).action);
		}
		check(allOff, "another skill's options start off");
		check(chaos >= 0 && "Chaos altar (250%)".equals(s.rows.get(1 + chaos).label),
			"the chaos altar's 3.5 times says 250%, what it adds, as RuneLite's labels do");
		s.act(1 + ecto);
		s.act(1 + chaos);
		s = page();
		check("Off".equals(s.rows.get(1 + ecto).action) && "On".equals(s.rows.get(1 + chaos).action),
			"ticking the chaos altar unticks the Ectofuntus, as RuneLite's exclusive bonuses do");
		ConfigList.Row dragon = row(s, "Dragon bones");
		int dr = action(pr, "Dragon bones");
		long chaosXp = (long) XP[pr][dr] * 7 / 2;
		check(dragon != null && ("Lvl. 1 (" + tenths(chaosXp) + " exp)").equals(dragon.detail), "dragon bones at the chaos altar: 3.5 times");
		s.act(1 + chaos);
		s.act(1 + ecto);
		s = page();
		int lava = action(pr, "Lava dragon bones");
		ConfigList.Row lavaRow = row(s, "Lava dragon bones");
		check(lava >= 0 && (EXCLUDED[pr][lava] & (1 << ecto)) != 0 && lavaRow != null
			&& ("Lvl. 1 (" + tenths(XP[pr][lava]) + " exp)").equals(lavaRow.detail),
			"a bone the Ectofuntus will not take is not multiplied by it");
	}

	static String tenths(long t) {
		return t % 10 == 0 ? Long.toString(t / 10) : (t / 10) + "." + (t % 10);
	}

	static PluginManager.Entry entry(String key) {
		for (PluginManager.Entry entry : manager.getPlugins()) {
			if (entry.key.equals(key)) {
				return entry;
			}
		}
		return null;
	}

	static String onDisk(String name) throws Exception {
		List<File> found = new ArrayList<File>();
		find(new File(System.getProperty("user.home")), name, found);
		if (found.size() != 1) {
			return "(" + found.size() + " " + name + " files)";
		}
		return new String(Files.readAllBytes(found.get(0).toPath()), StandardCharsets.UTF_8).trim();
	}

	static void find(File dir, String name, List<File> out) {
		File[] files = dir.listFiles();
		if (files == null) {
			return;
		}
		for (File f : files) {
			if (f.isDirectory()) {
				find(f, name, out);
			} else if (f.getName().equals(name) && f.getParentFile().getName().equals("skillcalculator")) {
				out.add(f);
			}
		}
	}

	// ------------------------------------------------------------------ 5

	static PanelPage panel;

	static void edt(final Runnable r) throws Exception {
		SwingUtilities.invokeAndWait(r);
	}

	static void show(final PluginManager.PanelSnapshot s) throws Exception {
		edt(new Runnable() {

			public void run() {
				panel.show(s);
			}
		});
	}

	static javax.swing.JTextField[] boxesNow() throws Exception {
		final javax.swing.JTextField[][] out = new javax.swing.JTextField[1][];
		edt(new Runnable() {

			public void run() {
				out[0] = panel.fieldBoxes();
			}
		});
		return out[0];
	}

	static String text(final javax.swing.JTextField box) throws Exception {
		final String[] out = new String[1];
		edt(new Runnable() {

			public void run() {
				out[0] = box.getText();
			}
		});
		return out[0];
	}

	static void type(final javax.swing.JTextField box, final String text) throws Exception {
		edt(new Runnable() {

			public void run() {
				box.setText(text);
			}
		});
	}

	/** Enter in a box, as the player presses it. */
	static void enter(final javax.swing.JTextField box) throws Exception {
		edt(new Runnable() {

			public void run() {
				box.postActionEvent();
			}
		});
	}

	/** The box losing focus, as clicking somewhere else does. */
	static void leave(final javax.swing.JTextField box) throws Exception {
		edt(new Runnable() {

			public void run() {
				java.awt.event.FocusEvent lost = new java.awt.event.FocusEvent(box, java.awt.event.FocusEvent.FOCUS_LOST);
				for (java.awt.event.FocusListener listener : box.getFocusListeners()) {
					listener.focusLost(lost);
				}
			}
		});
	}

	/** Runs what the page handed the game thread, and what it handed back to Swing. */
	static void settle() throws Exception {
		manager.onClientTick(50);
		edt(new Runnable() {

			public void run() {
			}
		});
	}

	static Object field(String name) throws Exception {
		Field f = PanelPage.class.getDeclaredField(name);
		f.setAccessible(true);
		return f.get(panel);
	}

	static void boxes() throws Exception {
		edt(new Runnable() {

			public void run() {
				panel = new PanelPage(manager);
			}
		});
		int wc = calc("woodcutting");
		page().selectTab(wc);
		page().field(0, "30");
		page().field(2, "31");
		show(page());
		javax.swing.JTextField[] boxes = boxesNow();
		check(boxes.length == 4, "four boxes on the page");
		check(boxes.length == 4 && "30".equals(text(boxes[0])) && "13,363".equals(text(boxes[1])) && "31".equals(text(boxes[2]))
			&& "14,833".equals(text(boxes[3])), "each with the plugin's text in it");
		javax.swing.JPanel rows = (javax.swing.JPanel) field("rows");
		javax.swing.JPanel block = (javax.swing.JPanel) field("fieldsBox");
		check(block.getParent() == rows && rows.getComponentZOrder(block) == 2, "the block sits under the heading and the skill strip, as RuneLite's");
		check("1,470 XP required to reach target XP".equals(boxes[3].getToolTipText()), "Target Experience has the tooltip");

		// Enter hands a box over, and the answer comes back into it.
		type(boxes[2], "40");
		enter(boxes[2]);
		settle();
		check("40".equals(page().fieldTexts[2]) && "37,224".equals(page().fieldTexts[3]), "Enter in a box: the plugin has the level");
		check("37,224".equals(text(boxes[3])), "and the answer is in the other box straight away, without a tick of the sidebar");

		// Leaving a box hands it over too.
		type(boxes[3], "50000");
		leave(boxes[3]);
		settle();
		check("50,000".equals(text(boxes[3])) && Integer.toString(levelFor(50000)).equals(text(boxes[2])),
			"leaving a box: handed over, and the box tidied to \"50,000\"");

		// A box being typed in is not overwritten by the plugin.
		type(boxes[0], "4");
		page().field(0, "35");
		show(page());
		check("4".equals(text(boxes[0])), "a box part way through being typed in keeps what is typed");
		enter(boxes[0]);
		settle();
		check("4".equals(text(boxes[0])) && "4".equals(page().fieldTexts[0]), "and Enter hands that over");

		// What was typed comes back as the plugin reads it, even when its answer is the same.
		type(boxes[0], "abc");
		enter(boxes[0]);
		settle();
		check("1".equals(text(boxes[0])), "nonsense typed comes back as what the plugin made of it");
		type(boxes[0], "xyz");
		enter(boxes[0]);
		settle();
		check("1".equals(text(boxes[0])), "even when that is what the box said before");

		// The rows were rebuilt around the boxes, not the boxes with the rows.
		check(boxesNow() == boxes || java.util.Arrays.equals(boxesNow(), boxes), "the same four boxes all along: never rebuilt under the typing");

		// Another plugin's page: no boxes.
		manager.setEnabled(entry("notes"), true);
		manager.onClientTick(60);
		PluginManager.PanelSnapshot other = null;
		for (PluginManager.PanelSnapshot s : manager.snapshotPanels()) {
			if (s.entry.key.equals("notes")) {
				other = s;
			}
		}
		show(other);
		check(other != null && block.getParent() != rows && boxesNow().length == 0, "another plugin's page has no boxes");
		show(page());
		check(boxesNow().length == 4 && block.getParent() == rows, "back on the calculator: the boxes again");
	}

	// ------------------------------------------------------------------ 6

	static void spriteCopy() throws Exception {
		jagex2.graphics.Pix32 image = new jagex2.graphics.Pix32(2, 2);
		image.pixels[0] = 0x123456;
		java.lang.reflect.Constructor<jagex2.client.plugin.Sprite> make =
			jagex2.client.plugin.Sprite.class.getDeclaredConstructor(jagex2.graphics.Pix32.class);
		make.setAccessible(true);
		jagex2.client.plugin.Sprite original = make.newInstance(image);
		jagex2.client.plugin.Sprite copy = original.copy();
		image.pixels[0] = 0x654321;
		check(copy.width() == 2 && copy.height() == 2 && (copy.toImage().getRGB(0, 0) & 0xFFFFFF) == 0x123456,
			"a copy keeps its pixels when the cache draws over the original");
	}
}
