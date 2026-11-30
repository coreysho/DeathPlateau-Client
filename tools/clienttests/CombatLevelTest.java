/*
 * Headless test for the Combat Level plugin.
 *
 * WHAT THIS GUARDS. A combat level is a number players plan around - "two more Strength and I am
 * 70" - and every way it goes wrong reads as a tidy number: a decimal from Old School's 0.25 and
 * 0.325 rounded into "3.3" instead of 3.4, a level from boosted stats, a Defence row that quietly
 * counts Hitpoints too, a decimal glued onto a level the server has not sent yet, a range under the
 * Wilderness level that is one level off from the one the box shows. And the owner's rule: no row,
 * line or number here may be about hitpoints or prayer. So the sums are checked against the
 * engine's and the content's own formula (section 5), the words are checked for the two skills, and
 * the plugin is run in a real Client against its own text and interface code.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;

public class CombatLevelTest {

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

	public static void main(String[] args) throws Exception {
		System.out.println("1. the sums");
		sums();
		System.out.println();
		System.out.println("2. the levels needed, and the owner's rule");
		needed();
		System.out.println();
		System.out.println("3. the Wilderness");
		wilderness();
		System.out.println();
		System.out.println("4. in a client");
		inAClient();
		System.out.println();
		System.out.println("5. against the content and the engine");
		content();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		System.exit(0);
	}

	/** attack, defence, strength, hitpoints, ranged, prayer, magic - the client's skill order. */
	static int[] levels(int att, int str, int def, int hp, int rng, int pray, int mag) {
		return new int[] { att, def, str, hp, rng, pray, mag };
	}

	/** The engine's sum, as Player.ts:1625-1631 writes it, in doubles. */
	static int engine(int[] l) {
		double base = 0.25 * (l[1] + l[3] + Math.floor(l[5] / 2));
		double melee = 0.325 * (l[0] + l[2]);
		double range = 0.325 * (Math.floor(l[4] / 2) + l[4]);
		double magic = 0.325 * (Math.floor(l[6] / 2) + l[6]);
		return (int) Math.floor(base + Math.max(melee, Math.max(range, magic)));
	}

	// ------------------------------------------------------------------ 1

	static void sums() {
		int[] fresh = levels(1, 1, 1, 10, 1, 1, 1);
		check(CombatLevelPlugin.level(fresh) == 3 && CombatLevelPlugin.precise(fresh).equals("3.4"),
			"a new account is 3.4 (" + CombatLevelPlugin.precise(fresh) + ")");
		int[] maxed = levels(99, 99, 99, 99, 99, 99, 99);
		check(CombatLevelPlugin.level(maxed) == 126 && CombatLevelPlugin.precise(maxed).equals("126.1"),
			"every combat skill 99 is 126.1 (" + CombatLevelPlugin.precise(maxed) + ")");
		int[] mid = levels(60, 70, 50, 65, 40, 43, 55);
		check(CombatLevelPlugin.precise(mid).equals("76.25"), "60/70/50/65 with 43 prayer is 76.25 (" + CombatLevelPlugin.precise(mid) + ")");
		int[] eighth = levels(1, 1, 2, 10, 1, 1, 1);
		check(CombatLevelPlugin.precise(eighth).equals("3.65"), "one Defence on a new account: 3.65 (" + CombatLevelPlugin.precise(eighth) + ")");
		int[] thirds = levels(40, 40, 40, 40, 1, 1, 1);
		check(CombatLevelPlugin.precise(thirds).equals("46"), "a whole level has no decimal: 46 (" + CombatLevelPlugin.precise(thirds) + ")");
		check(CombatLevelPlugin.fraction(3 * 40 + 5).equals(".125") && CombatLevelPlugin.fraction(3 * 40 + 1).equals(".025")
			&& CombatLevelPlugin.fraction(3 * 40 + 2).equals(".05") && CombatLevelPlugin.fraction(3 * 40).equals(""),
			"fortieths as RuneLite's #.###: .125, .025, .05, and nothing for a whole level");
		int[] ranger = levels(1, 1, 1, 10, 99, 1, 1);
		check(CombatLevelPlugin.level(ranger) == engine(ranger), "a pure ranger: odd ranged rounds 148.5 down (" + CombatLevelPlugin.precise(ranger) + ")");
		int[] prayer = levels(1, 1, 1, 10, 1, 3, 1);
		check(CombatLevelPlugin.precise(prayer).equals("3.65"), "3 Prayer counts as 1: half, rounded down (" + CombatLevelPlugin.precise(prayer) + ")");

		java.util.Random random = new java.util.Random(377);
		int agree = 0;
		String bad = "";
		for (int i = 0; i < 20000; i++) {
			int[] l = new int[7];
			for (int s = 0; s < 7; s++) {
				l[s] = 1 + random.nextInt(99);
			}
			if (l[3] < 10) {
				l[3] = 10;
			}
			int f = CombatLevelPlugin.fortieths(l);
			double exact = 0.25 * (l[1] + l[3] + Math.floor(l[5] / 2))
				+ Math.max(0.325 * (l[0] + l[2]), Math.max(0.325 * (Math.floor(l[4] / 2) + l[4]), 0.325 * (Math.floor(l[6] / 2) + l[6])));
			if (CombatLevelPlugin.level(l) == engine(l) && Math.abs(f / 40.0 - exact) < 1e-9) {
				agree++;
			} else if (bad.isEmpty()) {
				bad = " (not " + java.util.Arrays.toString(l) + ")";
			}
		}
		check(agree == 20000, "20,000 random builds: the level is the engine's and the decimal is exact" + bad);
	}

	// ------------------------------------------------------------------ 2

	static void needed() {
		int[] fresh = levels(1, 1, 1, 10, 1, 1, 1);
		List<String> lines = CombatLevelPlugin.nextLevelLines(fresh);
		check(lines.toString().equals("[2 Attack/Strength, 3 Defence, 2 Ranged, 2 Magic]"),
			"a new account: 2 Attack/Strength, 3 Defence, 2 Ranged, 2 Magic (" + lines + ")");
		int[] l = levels(60, 70, 50, 65, 40, 43, 55);
		check(CombatLevelPlugin.needed(l, new int[] { 0, 2 }) == 3, "76.25 is three Attack or Strength from 77 (0.325 a level, 0.75 short)");
		check(CombatLevelPlugin.needed(l, new int[] { 1 }) == 3, "...or three Defence (0.25 a level, 0.75 short)");
		check(CombatLevelPlugin.needed(l, new int[] { 4 }) == 49, "...or 49 Ranged: ranged has to pass melee first (40 to 89)");
		check(CombatLevelPlugin.needed(l, new int[] { 6 }) == 34, "...or 34 Magic (55 to 89), past melee too");
		int[] stuck = levels(99, 99, 99, 50, 1, 1, 1);
		check(CombatLevelPlugin.needed(stuck, new int[] { 0, 2 }) == -1 && CombatLevelPlugin.needed(stuck, new int[] { 1 }) == -1,
			"Attack, Strength and Defence at 99: those rows cannot raise it");
		List<String> stuckLines = CombatLevelPlugin.nextLevelLines(stuck);
		check(!stuckLines.toString().contains("Attack") && !stuckLines.toString().contains("Defence"),
			"...so they are not shown (" + stuckLines + ")");
		int[] split = levels(99, 50, 1, 10, 1, 1, 1);
		check(CombatLevelPlugin.needed(split, new int[] { 0, 2 }) == CombatLevelPlugin.needed(levels(50, 99, 1, 10, 1, 1, 1), new int[] { 0, 2 }),
			"Attack at 99: the Attack/Strength levels go to Strength");
		check(CombatLevelPlugin.nextLevelLines(levels(99, 99, 99, 99, 99, 99, 99)).isEmpty(), "at 126 there is no next level");

		// THE OWNER'S RULE, over a sweep of builds.
		java.util.Random random = new java.util.Random(126);
		boolean clean = true;
		String bad = "";
		for (int i = 0; i < 5000 && clean; i++) {
			int[] b = new int[7];
			for (int s = 0; s < 7; s++) {
				b[s] = 1 + random.nextInt(99);
			}
			for (String line : CombatLevelPlugin.nextLevelLines(b)) {
				String lower = line.toLowerCase();
				if (lower.contains("hitpoint") || lower.contains("prayer") || lower.contains("hp") || lower.contains("pray")) {
					clean = false;
					bad = " (" + line + ")";
				}
			}
		}
		check(clean, "no line ever names hitpoints or prayer, over 5,000 builds" + bad);
		check(CombatLevelPlugin.NEXT_LEVEL.equals("Next combat level:"), "the header is RuneLite's: \"Next combat level:\"");
		// Defence alone: raising hitpoints must not be what makes a Defence row's count come true.
		int[] d = levels(1, 1, 1, 10, 1, 1, 1);
		int n = CombatLevelPlugin.needed(d, new int[] { 1 });
		d[1] += n;
		check(CombatLevelPlugin.level(d) == 4 && d[3] == 10, "the Defence row is Defence alone: 3 Defence, hitpoints untouched, is 4");
	}

	// ------------------------------------------------------------------ 3

	static void wilderness() {
		check(CombatLevelPlugin.wildernessLevel(3520, 3520) == 1 && CombatLevelPlugin.wildernessLevel(3527, 3520) == 1
			&& CombatLevelPlugin.wildernessLevel(3528, 3520) == 2, "the ditch's row is level 1, and every 8 tiles north one more");
		check(CombatLevelPlugin.wildernessLevel(3967, 3520) == 56, "3967 is level 56 ((3967 - 3520) / 8 + 1)");
		check(CombatLevelPlugin.wildernessLevel(3513, 3520) == 1 && CombatLevelPlugin.wildernessLevel(3512, 3520) == 0,
			"south of 3520 the client's division rounds toward zero: 3513 still reads 1, 3512 reads nothing");
		check(CombatLevelPlugin.wildernessLevel(3520 + 8 * 99, 3520) == 0, "level 100 and up are not shown (the box's lt,100)");
		check(CombatLevelPlugin.wildernessLevel(9930, 9920) == 2, "underground counts from 9920: 9930 is level 2");
		check(CombatLevelPlugin.attackRange(52, 12).equals("40-64"), "level 52 at Wilderness level 12: 40-64");
		check(CombatLevelPlugin.attackRange(3, 5).equals("3-8"), "never below 3");
		check(CombatLevelPlugin.attackRange(120, 10).equals("110-126"), "never above 126");
	}

	// ------------------------------------------------------------------ 4

	static Component com(int id, int type, int width, int height) {
		Component c = Component.types[id] == null ? new Component() : Component.types[id];
		c.id = id;
		c.type = type;
		c.width = width;
		c.height = height;
		Component.types[id] = c;
		Component.data[id] = new byte[0];
		return c;
	}

	static void layer(Component parent, int[] children, int[] x, int[] y) {
		parent.children = children;
		parent.childX = x;
		parent.childY = y;
	}

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		Component.types = new Component[40000];
		Component.data = new byte[40000][];

		// combat_unarmed (5855): its combat_level text at 4,25, 180 by 12.
		Component tab = com(5855, 0, 190, 261);
		com(22552, 4, 180, 12).text = "Combat Lvl: %1";
		layer(tab, new int[] { 22552 }, new int[] { 4 }, new int[] { 25 });
		// questtab_summary (27290): its combat number at 4,86 inside a box at 0,0.
		Component summary = com(27290, 0, 190, 261);
		Component box = com(27291, 0, 190, 200);
		com(SUMMARY, 4, 90, 15).text = "3";
		layer(summary, new int[] { 27291 }, new int[] { 0 }, new int[] { 0 });
		layer(box, new int[] { SUMMARY }, new int[] { 4 }, new int[] { 86 });
		client.tabInterfaceId[0] = 5855;
		client.tabInterfaceId[2] = 27290;
		client.selectedTab = 0;
		int[] fresh = levels(1, 1, 1, 10, 1, 1, 1);
		System.arraycopy(fresh, 0, client.skillBaseLevel, 0, 7);
		Client.localPlayer.field1675 = 3;

		PluginManager manager = new PluginManager(client, null, null, null);
		client.plugins = manager;
		manager.reload();
		PluginManager.Entry entry = null;
		boolean startedOn = false;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("combat-level")) {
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
		check(manager.componentText(22552, "Combat Lvl: %1").equals("Combat Lvl: %1"), "switched off, the combat tab is the server's");
		manager.setEnabled(entry, true);
		CombatLevelPlugin p = (CombatLevelPlugin) plugin(entry);
		PluginContext ctx = context(manager);
		manager.onClientTick(1);

		check(manager.componentText(22552, "Combat Lvl: %1").equals("Combat Lvl: %1.4"),
			"the combat tab: \"Combat Lvl: %1\" becomes 3.4 when the client fills in 3 (" + manager.componentText(22552, "Combat Lvl: %1") + ")");
		check(manager.componentText(SUMMARY, "3").equals("3.4"), "the Character Summary's 3 is 3.4");
		boolean every = true;
		for (int id : CombatLevelPlugin.COMBAT_TAB_LEVEL) {
			every &= manager.componentText(id, "Combat Lvl: %1").equals("Combat Lvl: %1.4");
		}
		check(every, "...and so is every other combat tab's, whichever weapon is held");

		// The server has not caught up: a level-up's stats arrived before the appearance.
		client.skillBaseLevel[2] = 2; // strength 2: 3.725 -> level 3 still
		manager.onClientTick(2);
		check(manager.componentText(22552, "Combat Lvl: %1").equals("Combat Lvl: %1.725"), "Strength 2: 3.725");
		client.skillBaseLevel[0] = 2; // and attack 2: 4.05, but the server still says 3
		manager.onClientTick(3);
		check(manager.componentText(22552, "Combat Lvl: %1").equals("Combat Lvl: %1"),
			"the sum says 4 and the server still says 3: no decimal, rather than 3.05");
		check(manager.componentText(SUMMARY, "3").equals("3"), "...on the summary too, still reading 3");
		Client.localPlayer.field1675 = 4;
		Component.types[SUMMARY].text = "4";
		manager.onClientTick(4);
		check(manager.componentText(22552, "Combat Lvl: %1").equals("Combat Lvl: %1.05")
			&& manager.componentText(SUMMARY, "4").equals("4.05"), "the server says 4: 4.05 on both");
		client.skillBaseLevel[3] = 0;
		manager.onClientTick(5);
		check(manager.componentText(22552, "Combat Lvl: %1").equals("Combat Lvl: %1"), "before the stats arrive (a level 0): nothing added");
		client.skillBaseLevel[3] = 10;
		p.showPreciseCombatLevel = false;
		manager.onClientTick(6);
		check(manager.componentText(22552, "Combat Lvl: %1").equals("Combat Lvl: %1"), "Show precise combat level off: the server's number alone");
		p.showPreciseCombatLevel = true;
		manager.onClientTick(7);

		// Hovering the level.
		int[] b = ctx.getSidebarComponentBounds(22552);
		check(b != null && b[0] == 4 && b[1] == 25 && b[2] == 180 && b[3] == 12, "the combat tab's level is where the tab puts it, 4,25 180x12");
		check(ctx.getSidebarComponentBounds(SUMMARY) == null, "the summary's number is not on the tab that is open");
		client.mouseX = 547 + 90;
		client.mouseY = 205 + 30;
		manager.onClientTick(8);
		check(p.hovered != null && p.hovered[1] == 25, "the cursor over \"Combat Lvl\" in the combat tab: hovered");
		int[] pixels = new int[190 * 261];
		java.util.Arrays.fill(pixels, 0x123456);
		Pix2D.bind(190, 261, pixels);
		manager.renderOverlays(190, 261, Overlay.LAYER_SIDEBAR);
		int changed = 0;
		int above = 0;
		for (int i = 0; i < pixels.length; i++) {
			if (pixels[i] != 0x123456) {
				changed++;
				if (i / 190 < 37) {
					above++;
				}
			}
		}
		check(changed > 500, "...the next-level box is drawn in the side panel (" + changed + " pixels)");
		check(above == 0, "...under the level, not over it");
		client.mouseY = 205 + 100;
		manager.onClientTick(9);
		check(p.hovered == null, "the cursor elsewhere: nothing hovered");
		client.selectedTab = 2;
		client.mouseX = 547 + 30;
		client.mouseY = 205 + 90;
		manager.onClientTick(10);
		check(p.hovered != null && p.hovered[1] == 86, "the summary's number hovered on the quest tab");
		p.showLevelsUntil = false;
		manager.onClientTick(11);
		check(p.hovered == null, "Calculate next level off: no box");
		p.showLevelsUntil = true;
		client.mouseX = -1;
		client.mouseY = -1;

		// The Wilderness level.
		Component overlay = com(CombatLevelPlugin.WILDERNESS_OVERLAY, 0, 512, 334);
		Component holder = com(196, 0, 53, 41);
		com(CombatLevelPlugin.WILDERNESS_LEVEL, 4, 20, 4);
		layer(overlay, new int[] { 196 }, new int[] { 457 }, new int[] { 256 });
		layer(holder, new int[] { CombatLevelPlugin.WILDERNESS_LEVEL }, new int[] { 17 }, new int[] { 24 });
		Component under = com(CombatLevelPlugin.UNDERGROUND_OVERLAY, 0, 512, 334);
		Component underHolder = com(200, 0, 53, 41);
		com(CombatLevelPlugin.UNDERGROUND_LEVEL, 4, 20, 4);
		layer(under, new int[] { 200 }, new int[] { 457 }, new int[] { 256 });
		layer(underHolder, new int[] { CombatLevelPlugin.UNDERGROUND_LEVEL }, new int[] { 17 }, new int[] { 24 });
		Client.localPlayer.field1675 = 52;
		client.sceneBaseTileX = 3000;
		client.sceneBaseTileZ = 3900;
		Client.localPlayer.field1157 = (3100 - 3000) << 7;
		Client.localPlayer.field1158 = (3967 - 3900) << 7;
		check(p.wildernessRange() == null, "no overlay open: no range");
		client.viewportOverlayInterfaceId = CombatLevelPlugin.WILDERNESS_OVERLAY;
		check("3-108".equals(p.wildernessRange()), "level 52 at Wilderness level 56: 3-108 (" + p.wildernessRange() + ")");
		int[] at = ctx.getOverlayComponentBounds(CombatLevelPlugin.WILDERNESS_LEVEL);
		check(at != null && at[0] == 474 && at[1] == 280, "the level's text is at 474,280 on the fixed screen");
		client.sceneBaseTileZ = 3500;
		Client.localPlayer.field1158 = (3611 - 3500) << 7;
		check("40-64".equals(p.wildernessRange()), "at 3611 (level 12): 40-64 (" + p.wildernessRange() + ")");
		set(client, "layout", jagex2.client.Layout.resizable(1000, 700));
		int[] shift = client.viewportOverlayShift();
		at = ctx.getOverlayComponentBounds(CombatLevelPlugin.WILDERNESS_LEVEL);
		check(shift[0] > 0 && at != null && at[0] == 474 + shift[0] && at[1] == 280 + shift[1],
			"a bigger window: it moves with the bottom-right corner, as the client moves the box");
		set(client, "layout", jagex2.client.Layout.fixed());
		client.viewportOverlayInterfaceId = CombatLevelPlugin.UNDERGROUND_OVERLAY;
		check(p.wildernessRange() == null, "underground overlay at z 3611: the box shows no level, so no range");
		client.sceneBaseTileZ = 9900;
		Client.localPlayer.field1158 = (9935 - 9900) << 7;
		check("50-54".equals(p.wildernessRange()), "underground at 9935 (level 2): 50-54 (" + p.wildernessRange() + ")");
		p.wildernessAttackLevelRange = false;
		check(p.wildernessRange() == null, "Show level range in wilderness off: none");
		p.wildernessAttackLevelRange = true;
		client.viewportOverlayInterfaceId = -1;

		Client.localPlayer.field1675 = 4;
		manager.setEnabled(entry, false);
		check(manager.componentText(22552, "Combat Lvl: %1").equals("Combat Lvl: %1")
			&& manager.componentText(SUMMARY, "4").equals("4"), "switched off: the decimals go");
		manager.setEnabled(entry, true);
		manager.onClientTick(20);
		check(manager.componentText(22552, "Combat Lvl: %1").equals("Combat Lvl: %1.05"), "switched on again: they come back");
		Client.localPlayer = null;
	}

	static final int SUMMARY = CombatLevelPlugin.SUMMARY_COMBAT;

	// ------------------------------------------------------------------ 5

	static String read(File f) throws Exception {
		return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n");
	}

	static void content() throws Exception {
		File content = new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
		File engine = new File(System.getProperty("dp.engine", "../Engine-TS"));
		File proc = new File(content, "scripts/player/scripts/combat_level.rs2");
		if (!proc.exists()) {
			skip("no DeathPlateau-Content beside this repo: nothing checked against it");
		} else {
			String text = read(proc);
			check(text.contains("def_int $base = calc(10 * (stat_base(defence) + stat_base(hitpoints) + stat_base(prayer) / 2));")
				&& text.contains("def_int $melee = calc(13 * (stat_base(attack) + stat_base(strength)));")
				&& text.contains("def_int $ranged = calc(13 * scale(3, 2, stat_base(ranged)));")
				&& text.contains("def_int $magic = calc(13 * scale(3, 2, stat_base(magic)));")
				&& text.contains("def_int $final = calc(($base + max(max($melee, $ranged), $magic))/40);"),
				"~player_combat_level is the formula in fortieths this plugin uses (combat_level.rs2:1-10)");
			String pack = read(new File(content, "pack/interface.pack"));
			java.util.TreeSet<Integer> found = new java.util.TreeSet<Integer>();
			java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?m)^(\\d+)=combat_[a-z_0-9]+:combat_level$").matcher(pack);
			while (m.find()) {
				found.add(Integer.parseInt(m.group(1)));
			}
			java.util.TreeSet<Integer> ours = new java.util.TreeSet<Integer>();
			for (int id : CombatLevelPlugin.COMBAT_TAB_LEVEL) {
				ours.add(id);
			}
			check(found.equals(ours), "COMBAT_TAB_LEVEL is every combat tab's combat_level in interface.pack, and only those ("
				+ found.size() + " there, " + ours.size() + " here)");
			check(pack.contains("\n" + SUMMARY + "=questtab_summary:combat\n"), "27324 is questtab_summary:combat");
			check(pack.contains("\n193=wilderness_overlay\n") && pack.contains("\n195=wilderness_overlay:com_1\n")
				&& pack.contains("\n197=wilderness_underground_overlay\n") && pack.contains("\n199=wilderness_underground_overlay:com_1\n"),
				"193/195 and 197/199 are the Wilderness level boxes and their level text");
			String summaryScript = read(new File(content, "scripts/questtab/scripts/questtab.rs2"));
			check(summaryScript.contains("if_settext(questtab_summary:combat, tostring(~player_combat_level));"),
				"the summary's number is ~player_combat_level, a whole number, so the decimal goes after it");
			String over = read(new File(content, "scripts/areas/area_wilderness/interfaces/wilderness_overlay.if"));
			String underIf = read(new File(content, "scripts/areas/area_wilderness/interfaces/wilderness_underground_overlay.if"));
			check(over.contains("script1op1=coordz\nscript1op2=subtract\nscript1op3=push_constant,3520\nscript1op4=divide\nscript1op5=push_constant,8\nscript1op6=push_constant,1")
				&& over.contains("script1=gt,0") && over.contains("script2=lt,100") && over.contains("activetext=Level: %1"),
				"the Wilderness box is (z - 3520) / 8 + 1, shown above 0 and below 100");
			check(underIf.contains("script1op3=push_constant,9920"), "...and underground counts from 9920");
			check(over.contains("x=457\ny=256\nwidth=53\nheight=41") && over.contains("x=17\ny=24\nwidth=20\nheight=4"),
				"...its box is 53x41 at 457,256 with the text at 17,24 - one line, which is why the range goes under it");
			java.io.File[] dirs = { new File(content, "scripts/skill_combat/interfaces"), new File(content, "scripts/interfaces") };
			int tabs = 0;
			boolean op8 = true;
			for (File dir : dirs) {
				java.util.List<File> files = new java.util.ArrayList<File>();
				collect(dir, files);
				for (File f : files) {
					String t = read(f);
					int at = t.indexOf("\n[combat_level]\n");
					if (!f.getName().startsWith("combat_") || at < 0) {
						continue;
					}
					tabs++;
					String block = t.substring(at, Math.min(t.length(), at + 300));
					op8 &= block.contains("script1op1=op8") && block.contains("text=Combat Lvl: %1");
				}
			}
			check(tabs == CombatLevelPlugin.COMBAT_TAB_LEVEL.length && op8,
				"every combat tab's level is \"Combat Lvl: %1\" filled by op 8, your own level (" + tabs + " tabs)");
		}
		File player = new File(engine, "src/engine/entity/Player.ts");
		if (!player.exists()) {
			skip("no Engine-TS beside this repo: the server's formula is not checked");
			return;
		}
		String ts = read(player);
		check(ts.contains("const base = 0.25 * (this.baseLevels[PlayerStat.DEFENCE] + this.baseLevels[PlayerStat.HITPOINTS] + Math.floor(this.baseLevels[PlayerStat.PRAYER] / 2));")
			&& ts.contains("const melee = 0.325 * (this.baseLevels[PlayerStat.ATTACK] + this.baseLevels[PlayerStat.STRENGTH]);")
			&& ts.contains("const range = 0.325 * (Math.floor(this.baseLevels[PlayerStat.RANGED] / 2) + this.baseLevels[PlayerStat.RANGED]);")
			&& ts.contains("const magic = 0.325 * (Math.floor(this.baseLevels[PlayerStat.MAGIC] / 2) + this.baseLevels[PlayerStat.MAGIC]);")
			&& ts.contains("return Math.floor(base + Math.max(melee, range, magic));"),
			"the engine's getCombatLevel (the level the server sends) is the formula section 1 compares with");
	}

	static void collect(File dir, java.util.List<File> out) {
		File[] files = dir.listFiles();
		if (files == null) {
			return;
		}
		for (File f : files) {
			if (f.isDirectory()) {
				collect(f, out);
			} else if (f.getName().endsWith(".if")) {
				out.add(f);
			}
		}
	}

	static Object plugin(PluginManager.Entry entry) throws Exception {
		java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
		field.setAccessible(true);
		return field.get(entry);
	}

	static PluginContext context(PluginManager manager) throws Exception {
		java.lang.reflect.Field field = PluginManager.class.getDeclaredField("ctx");
		field.setAccessible(true);
		return (PluginContext) field.get(manager);
	}

	static void set(Client client, String name, Object value) throws Exception {
		java.lang.reflect.Field f = Client.class.getDeclaredField(name);
		f.setAccessible(true);
		f.set(client, value);
	}
}
