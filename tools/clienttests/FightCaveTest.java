/*
 * Headless test for the Fight Cave plugin.
 *
 * WHAT THIS GUARDS. The plugin is told nothing but chat: the wave varp is not sent, and the cave is
 * an instance, so where you stand says nothing. So it lives or dies on two things - the content's
 * own chat lines, word for word, and the wave builder, which has to be the content's subtraction
 * and not a table remembered from Old School. A builder one threshold out still draws a tidy box,
 * just with the wrong monsters in it, which is the failure nobody in the cave is checking for.
 *
 * Driven by tools/clienttests/run_fightcavetest.py.
 */
package jagex2.client.plugin.builtin;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jagex2.client.Client;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.dash3d.ClientPlayer;

public class FightCaveTest {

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
		System.out.println("1. the waves");
		waves();
		System.out.println();
		System.out.println("2. the chat");
		chat();
		System.out.println();
		System.out.println("3. what the box says");
		box();
		System.out.println();
		System.out.println("4. no prayer");
		noPrayer();
		System.out.println();
		System.out.println("5. against the content");
		content();
		System.out.println();
		System.out.println("6. in a client");
		inAClient();
		System.out.println();
		if (fails == 0) {
			System.out.println("ALL PASS" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		} else {
			System.out.println(fails + " FAILED");
		}
		System.exit(fails == 0 ? 0 : 1);
	}

	static String counts(int wave) {
		return Arrays.toString(FightCaveWaves.counts(wave));
	}

	static void waves() {
		check(counts(1).equals("[1, 0, 0, 0, 0]"), "wave 1 is one Tz-Kih (" + counts(1) + ")");
		check(counts(2).equals("[2, 0, 0, 0, 0]"), "wave 2 is two");
		check(counts(3).equals("[0, 1, 0, 0, 0]"), "wave 3 is one Tz-Kek, not three Tz-Kih");
		check(counts(6).equals("[0, 2, 0, 0, 0]"), "wave 6 is two Tz-Kek");
		check(counts(7).equals("[0, 0, 1, 0, 0]"), "Tok-Xil first heads a wave at 7");
		check(counts(14).equals("[0, 0, 2, 0, 0]"), "14 is two Tok-Xil");
		check(counts(15).equals("[0, 0, 0, 1, 0]"), "Yt-MejKot first at 15");
		check(counts(30).equals("[0, 0, 0, 2, 0]"), "30 is two Yt-MejKot");
		check(counts(31).equals("[0, 0, 0, 0, 1]"), "Ket-Zek first at 31");
		check(counts(46).equals("[0, 0, 0, 1, 1]"), "46 is Ket-Zek and Yt-MejKot");
		check(counts(62).equals("[0, 0, 0, 0, 2]"), "62, the last before Jad, is two Ket-Zek");
		check(counts(61).equals("[0, 0, 0, 2, 1]"), "61 is Ket-Zek and two Yt-MejKot: 31 + 15 + 15 (" + counts(61) + ")");
		check(counts(29).equals("[0, 0, 2, 1, 0]"), "29 is 15 + 7 + 7 (" + counts(29) + ")");
		boolean sums = true;
		for (int wave = 1; wave < FightCaveWaves.JAD_WAVE; wave++) {
			int[] c = FightCaveWaves.counts(wave);
			int total = 0;
			for (int t = 0; t < c.length; t++) {
				total += c[t] * FightCaveWaves.THRESHOLD[t];
			}
			sums &= total == wave;
		}
		check(sums, "every wave 1-62 adds back up to its own number");
		check(counts(63).equals("[0, 0, 0, 0, 0]"), "Jad's wave spawns none of the five");
		check(FightCaveWaves.monsters(63).equals(Arrays.asList("1x TzTok-Jad - Level 702",
			"4x Yt-HurKot - Level 108, called later")), "wave 63 is TzTok-Jad, and the four healers he calls");
		check(FightCaveWaves.monsters(0).isEmpty() && FightCaveWaves.monsters(64).isEmpty(),
			"0 and 64 are not waves");
		check(FightCaveWaves.monsters(46).equals(Arrays.asList("1x Ket-Zek - Level 360",
			"1x Yt-MejKot - Level 180")), "strongest first, in RuneLite's wording (" + FightCaveWaves.monsters(46) + ")");
		check(FightCaveWaves.monsters(2).equals(Arrays.asList("2x Tz-Kih - Level 22")), "a pair is one line, 2x");
	}

	static void chat() {
		FightCavePlugin p = new FightCavePlugin();
		check(!p.inCave && p.lines().isEmpty(), "outside the cave, nothing");
		p.onChatMessage(new ChatMessage("", "You enter the TzHaar Fight Cave...", 0));
		check(p.inCave && p.wave == 0 && p.lines().isEmpty(), "going in: in the cave, no wave named yet, nothing drawn");
		p.onChatMessage(new ChatMessage("", "@red@Wave 1@bla@", 0));
		check(p.inCave && p.wave == 1, "the game's own wave line, colours and all, is wave 1");
		p.onChatMessage(new ChatMessage("", "@red@Wave 2@bla@", 0));
		check(p.wave == 2, "the next is wave 2");
		p.onChatMessage(new ChatMessage("Somebody", "Wave 40", 2));
		check(p.wave == 2, "a player typing \"Wave 40\" in public chat changes nothing");
		p.chat("Wave 64");
		check(p.wave == 2, "64 is not a wave of this cave");
		p.chat("Wave 5 complete");
		check(p.wave == 2, "a line that only starts with Wave is not a wave line");
		p.chat("You leave the cave.");
		check(!p.inCave && p.lines().isEmpty(), "leaving through the exit: out, and nothing drawn");

		p.chat("@red@Wave 30@bla@");
		check(p.inCave && p.wave == 30, "a wave line on its own puts you in (switched on halfway through a run)");
		p.chat("The TzHaar drag you out of the cave.");
		check(!p.inCave, "dying: dragged out");
		p.chat("Wave 63");
		p.chat("@red@You have defeated TzTok-Jad!@bla@");
		check(!p.inCave, "killing Jad ends it");
		p.chat("You enter the TzHaar Fight Cave...");
		p.chat("The cave is full. Try again shortly.");
		check(!p.inCave, "a full cave never let you in");
		p.chat("Wave 12");
		p.onGameStateChanged(new GameStateChanged(GameStateChanged.LOGIN_SCREEN));
		check(!p.inCave && p.wave == 0, "logging out is leaving");
	}

	static void box() {
		FightCavePlugin p = new FightCavePlugin();
		p.chat("Wave 6");
		List<String> lines = p.lines();
		check(lines.equals(Arrays.asList("Current wave (6)", "2x Tz-Kek - Level 45", "Next wave (7)",
			"1x Tok-Xil - Level 90")), "both: wave 6 and the next (" + lines + ")");
		p.waveDisplay = FightCavePlugin.SHOW_CURRENT;
		check(p.lines().equals(Arrays.asList("Current wave (6)", "2x Tz-Kek - Level 45")), "the current wave alone");
		p.waveDisplay = FightCavePlugin.SHOW_NEXT;
		check(p.lines().equals(Arrays.asList("Next wave (7)", "1x Tok-Xil - Level 90")), "the next alone");
		p.chat("Wave 62");
		check(p.lines().equals(Arrays.asList("Next wave (63)", "1x TzTok-Jad - Level 702",
			"4x Yt-HurKot - Level 108, called later")), "on 62 the next is Jad");
		p.chat("Wave 63");
		check(p.lines().equals(Arrays.asList("Next wave: none, this is the last")), "on 63 there is no next");
		p.waveDisplay = FightCavePlugin.SHOW_BOTH;
		check(p.lines().size() == 4 && p.lines().get(0).equals("Current wave (63)"), "both, on Jad's wave");
		check(FightCavePlugin.isHeading("Current wave (63)") && FightCavePlugin.isHeading("Next wave (2)")
			&& !FightCavePlugin.isHeading("1x Tz-Kih - Level 22"), "headings are told from monsters");
	}

	static void noPrayer() {
		FightCavePlugin p = new FightCavePlugin();
		boolean clean = true;
		for (int wave = 1; wave <= 63; wave++) {
			p.chat("Wave " + wave);
			for (String line : p.lines()) {
				String l = line.toLowerCase();
				clean &= l.indexOf("pray") < 0 && l.indexOf("protect") < 0 && l.indexOf("hitpoint") < 0;
			}
		}
		check(clean, "no line on any wave mentions prayer, protection or hitpoints");
		String src = read("src/main/java/jagex2/client/plugin/builtin/FightCavePlugin.java");
		int fields = src.indexOf("@ConfigItem");
		boolean configClean = true;
		for (int at = fields; at >= 0; at = src.indexOf("@ConfigItem", at + 1)) {
			String item = src.substring(at, src.indexOf(";", at)).toLowerCase();
			configClean &= item.indexOf("pray") < 0 && item.indexOf("jad") < 0;
		}
		check(fields >= 0 && configClean, "and no setting is about prayer or Jad's attacks");
	}

	static void content() {
		java.io.File dir = contentDir();
		if (dir == null) {
			skip("no content repo beside this one, so the numbers cannot be checked against it");
			return;
		}
		String game = "scripts/minigames/game_fightcave/";
		String constant = file(dir, game + "configs/fightcave.constant");
		String[] tiers = { "tzkih", "tzkek", "tokxil", "mejkot", "ketzek" };
		for (int t = 0; t < 5; t++) {
			check(constant.indexOf("^fightcave_tier_" + tiers[t] + " = " + FightCaveWaves.THRESHOLD[t] + "\n") >= 0,
				"tier " + (t + 1) + "'s threshold is ^fightcave_tier_" + tiers[t]);
		}
		check(constant.indexOf("^fightcave_waves = " + FightCaveWaves.WAVES + "\n") >= 0
			&& constant.indexOf("^fightcave_jad_wave = " + FightCaveWaves.JAD_WAVE + "\n") >= 0, "63 waves, Jad on the last");
		check(constant.indexOf("^fightcave_jad_healers = " + FightCaveWaves.HEALERS + "\n") >= 0, "four healers");

		String enums = file(dir, game + "configs/fightcave.enum");
		for (int t = 0; t < 5; t++) {
			check(enums.indexOf("val=" + (t + 1) + ",tzhaar_fightcave_swarm_" + (t + 1) + "a\n") >= 0
				&& enums.indexOf("val=" + (t + 1) + ",^fightcave_tier_" + tiers[t] + "\n") >= 0,
				"fightcave.enum pairs tier " + (t + 1) + " with swarm_" + (t + 1) + "a and its threshold");
		}

		String script = file(dir, game + "scripts/fightcave.rs2");
		int spawn = script.indexOf("[proc,fightcave_spawn_wave]");
		int place = script.indexOf("[proc,fightcave_place]");
		String body = spawn < 0 || place < 0 ? "" : script.substring(spawn, place);
		check(body.indexOf("while ($tier > 0 & enum(int, int, fightcave_tier_threshold, $tier) > $left)") >= 0
			&& body.indexOf("$left = sub($left, enum(int, int, fightcave_tier_threshold, $tier));") >= 0,
			"the content still builds a wave by greedy subtraction from the top tier");
		check(body.indexOf("if ($wave >= ^fightcave_jad_wave) {\n    ~fightcave_place(tzhaar_fightcave_swarm_boss);") >= 0,
			"and puts Jad alone on his wave");
		check(script.indexOf("mes(\"" + FightCavePlugin.ENTER + "\");") >= 0, "the way in says what the plugin waits for");
		check(script.indexOf("mes(\"" + FightCavePlugin.FULL + "\");") >= 0, "so does a full cave");
		check(script.indexOf("mes(\"" + FightCavePlugin.LEAVE + "\");") >= 0, "and the exit");
		check(script.indexOf("mes(\"" + FightCavePlugin.DRAGGED_OUT + "\");") >= 0, "and dying");
		check(script.indexOf("mes(\"@red@" + FightCavePlugin.JAD_DEFEATED + "@bla@\");") >= 0, "and Jad's death");
		// One line now: ~fightcave_begin_wave prints it for a fresh wave and for a resumed run alike
		// (content #225 folded the resume path into it), so there is no second copy to check.
		check(script.indexOf("mes(\"@red@" + FightCavePlugin.WAVE_PREFIX + "<tostring($wave)>@bla@\");") >= 0,
			"the wave line is \"@red@Wave n@bla@\"");

		String npcPack = file(dir, "pack/npc.pack");
		String all = file(dir, "scripts/_unpack/377/all.npc");
		for (int t = 0; t < 5; t++) {
			String name = "tzhaar_fightcave_swarm_" + (t + 1) + "a";
			check(npcPack.indexOf("\n" + FightCaveWaves.NPC_ID[t] + "=" + name + "\n") >= 0, name + " is npc " + FightCaveWaves.NPC_ID[t]);
			check(npcRecord(all, name, FightCaveWaves.NAME[t], FightCaveWaves.LEVEL[t]),
				name + " is " + FightCaveWaves.NAME[t] + ", level " + FightCaveWaves.LEVEL[t]);
		}
		check(npcPack.indexOf("\n" + FightCaveWaves.JAD_ID + "=tzhaar_fightcave_swarm_boss\n") >= 0
			&& npcRecord(all, "tzhaar_fightcave_swarm_boss", FightCaveWaves.JAD_NAME, FightCaveWaves.JAD_LEVEL),
			"TzTok-Jad is npc 2745, level 702");
		check(npcPack.indexOf("\n" + FightCaveWaves.HEALER_ID + "=tzhaar_fightcave_swarm_boss_cleric\n") >= 0
			&& npcRecord(all, "tzhaar_fightcave_swarm_boss_cleric", FightCaveWaves.HEALER_NAME, FightCaveWaves.HEALER_LEVEL),
			"Yt-HurKot is npc 2746, level 108");

		String varp = file(dir, game + "configs/fightcave.varp");
		check(varp.indexOf("[fightcave_wave]") >= 0 && varp.indexOf("transmit") < 0,
			"the wave is not sent to the client - if that changes, read it instead of the chat");

		String spec = file(dir, "tools/fightcavespec.json");
		int anchors = spec.indexOf("\"wave_anchors\"");
		if (anchors < 0) {
			skip("no tools/fightcavespec.json in the content, so the wiki's cells cannot be checked");
			return;
		}
		String block = spec.substring(anchors, spec.indexOf("}", anchors));
		Matcher m = Pattern.compile("\"(\\d+)\"\\s*:\\s*\\[([\\d,\\s]*)\\]").matcher(block);
		int cells = 0;
		boolean agree = true;
		StringBuilder wrong = new StringBuilder();
		while (m.find()) {
			int wave = Integer.parseInt(m.group(1));
			int[] want = new int[5];
			for (String tier : m.group(2).split(",")) {
				if (tier.trim().length() > 0) {
					want[Integer.parseInt(tier.trim()) - 1]++;
				}
			}
			cells++;
			if (!Arrays.equals(want, FightCaveWaves.counts(wave))) {
				agree = false;
				wrong.append(" ").append(wave);
			}
		}
		check(cells >= 13 && agree, "all " + cells + " of the wiki cells the content checks against agree" + wrong);
	}

	/** Whether all.npc's record for this config has the name and the combat level. */
	static boolean npcRecord(String all, String config, String name, int level) {
		int at = all.indexOf("\n[" + config + "]\n");
		if (at < 0) {
			return false;
		}
		int end = all.indexOf("\n[", at + 2);
		String record = end < 0 ? all.substring(at) : all.substring(at, end);
		return record.indexOf("\nname=" + name + "\n") >= 0 && record.indexOf("\nvislevel=" + level + "\n") >= 0;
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
		PluginManager manager = new PluginManager(client, null, null, null);
		manager.reload();
		PluginManager.Entry entry = null;
		boolean startedOn = false;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("fight-cave")) {
				entry = e;
				startedOn = e.isEnabled();
			}
		}
		check(entry != null, "the plugin is built in");
		if (entry == null) {
			return;
		}
		check(!startedOn, "and starts switched off");
		check("Fight Cave".equals(entry.name), "named Fight Cave");
		manager.setEnabled(entry, true);
		FightCavePlugin p = (FightCavePlugin) plugin(entry);
		manager.onChatMessage("", "@red@Wave 15@bla@", 0);
		check(p.inCave && p.wave == 15, "the wave line through the client's chat reaches it");
		manager.setEnabled(entry, false);
		check(!p.inCave && p.wave == 0, "switched off, it forgets the run");
	}

	static Object plugin(PluginManager.Entry entry) throws Exception {
		java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
		field.setAccessible(true);
		return field.get(entry);
	}

	static java.io.File contentDir() {
		String root = System.getProperty("dp.root", ".");
		String named = System.getProperty("dp.content", "");
		java.io.File dir = named.length() > 0 ? new java.io.File(named)
			: new java.io.File(new java.io.File(root).getAbsoluteFile().getParentFile(), "DeathPlateau-Content");
		return dir.isDirectory() ? dir : null;
	}

	static String file(java.io.File dir, String rel) {
		try {
			byte[] bytes = java.nio.file.Files.readAllBytes(new java.io.File(dir, rel).toPath());
			return new String(bytes, "UTF-8").replace("\r\n", "\n");
		} catch (Throwable missing) {
			return "";
		}
	}

	static String read(String path) {
		return file(new java.io.File(System.getProperty("dp.root", ".")), path);
	}
}
