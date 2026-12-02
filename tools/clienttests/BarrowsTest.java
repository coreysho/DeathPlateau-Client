/*
 * Headless test for the Barrows plugin.
 *
 * WHAT THIS GUARDS. Everything the plugin says is a number read out of a bit range of a varp, and
 * a bit range one off is a believable wrong answer: a potential of 47% that is really 23%, Dharok
 * marked slain when it was Guthan, the tunnel pinned on the wrong brother, the drain counted from
 * a tick nothing happened on. So the model (BarrowsRun, BarrowsDrain) is fed varp values and ticks
 * built by hand, the plugin is driven through a real PluginManager on a Client with nothing behind
 * it, and the generated table and the rules the model copies are read back out of the content.
 */
package jagex2.client.plugin.builtin;

import static jagex2.client.plugin.builtin.AreasTesting.*;

import java.util.List;

import jagex2.client.plugin.PluginManager;

public class BarrowsTest {

	public static void main(String[] args) {
		section("1. the table");
		table();
		section("2. a run, from its two varps");
		run();
		section("3. the prayer drain");
		drain();
		section("4. the plugin");
		plugin();
		section("5. against the content and the engine");
		content();
		finish();
	}

	static int brother(String shortName) {
		for (int i = 0; i < BarrowsData.NAME.length; i++) {
			if (BarrowsRun.shortName(i).equals(shortName)) {
				return i;
			}
		}
		return -1;
	}

	/** %barrows_kills with these brothers dead, this much in the pool and this many monsters. */
	static int kills(int pool, int monsters, String... dead) {
		int v = pool << BarrowsData.MONSTER_LOW | monsters << BarrowsData.COUNT_LOW;
		for (String d : dead) {
			v |= 1 << BarrowsData.BIT[brother(d)];
		}
		return v;
	}

	/** %barrows with this brother's crypt as the way in, the chest paid or not, and a puzzle. */
	static int runVarp(String tunnel, boolean paid, int puzzle) {
		int entry = tunnel == null ? 0 : BarrowsData.BIT[brother(tunnel)] + 1;
		return entry << BarrowsData.ENTRY_LOW | (paid ? 1 : 0) << BarrowsData.PAID_LOW | puzzle << BarrowsData.PUZZLE_LOW;
	}

	static void table() {
		int n = BarrowsData.NAME.length;
		check(n == 6 && BarrowsData.NPC.length == n && BarrowsData.BIT.length == n && BarrowsData.SARCOPHAGUS.length == n
			&& BarrowsData.MOUND_X.length == n && BarrowsData.MOUND_Z.length == n, "six brothers, every column a row each");
		check(BarrowsData.NAME[brother("Dharok")].equals("Dharok the Wretched"), "the names are the npc configs' own");
		boolean distinct = true;
		for (int i = 0; i < n; i++) {
			for (int j = i + 1; j < n; j++) {
				distinct &= BarrowsData.BIT[i] != BarrowsData.BIT[j] && BarrowsData.NPC[i] != BarrowsData.NPC[j];
			}
		}
		check(distinct, "no two brothers share a bit or an npc");
		check(BarrowsData.MONSTER_HIGH - BarrowsData.MONSTER_LOW == 9 && BarrowsData.COUNT_HIGH == 31,
			"the pool is ten bits (0..1023, enough for the 1000 cap) and the count runs to bit 31");
		boolean rising = true;
		for (int i = 1; i < BarrowsData.BAND_START.length; i++) {
			rising &= BarrowsData.BAND_START[i] > BarrowsData.BAND_START[i - 1];
		}
		check(rising && BarrowsData.BAND_START[BarrowsData.BAND_START.length - 1] == BarrowsData.POTENTIAL_MAX,
			"the bands rise, and the last starts at the maximum potential");
		check(BarrowsData.POTENTIAL_MAX == BarrowsData.POTENTIAL_CAP + n * BarrowsData.POTENTIAL_BROTHER,
			"1012 is the pool's 1000 and two for each of six brothers");
		check(BarrowsData.PUZZLE_ANSWER.length == 1 << (BarrowsData.PUZZLE_HIGH - BarrowsData.PUZZLE_LOW + 1),
			"one answer for every puzzle the bits can name");
	}

	static void run() {
		BarrowsRun none = new BarrowsRun(0, 0, true);
		check(!none.inProgress() && none.tunnelBrother() == -1 && none.potential() == 0 && none.puzzleAnswer() == -1,
			"no run: nobody in the tunnel, no potential, no puzzle");

		BarrowsRun r = new BarrowsRun(runVarp("Guthan", false, 3), kills(500, 7, "Dharok", "Karil"), true);
		check(r.slain(brother("Dharok")) && r.slain(brother("Karil")) && !r.slain(brother("Guthan")) && r.brothersSlain() == 2,
			"Dharok and Karil slain, Guthan not");
		check(r.tunnelBrother() == brother("Guthan"), "the entry crypt's bit plus one names Guthan as the tunnel brother");
		check(r.monsterPool() == 500 && r.monstersKilled() == 7, "the pool and the monster count come out of their own bits");
		check(r.potential() == 504, "potential is the pool plus two a brother: 500 + 4 = 504");
		check(r.percentText().equals("49.8%"), "...which is 49.8% of 1012, RuneLite's one decimal place");
		check(BarrowsData.BAND_NAME[r.bestBand()].equals("Mind runes") && r.potentialColour() == 0xFFFFFF,
			"504 reaches the mind rune band and no further, in white");
		check(r.puzzleAnswer() == BarrowsData.PUZZLE_ANSWER[3], "puzzle 3's right pick is the table's");
		check(r.drainAmount() == BarrowsData.DRAIN_BASE + 2, "the drain takes its base and one a slain brother");

		BarrowsRun blood = new BarrowsRun(runVarp("Ahrim", false, 0), kills(800, 30), true);
		check(blood.potentialColour() == 0x00FF00 && BarrowsData.BAND_NAME[blood.bestBand()].equals("Blood runes"),
			"800 is in the blood rune band, and green");
		BarrowsRun top = new BarrowsRun(runVarp("Ahrim", false, 0),
			kills(1023, 99, "Ahrim", "Dharok", "Guthan", "Karil", "Torag", "Verac"), true);
		check(top.potential() == BarrowsData.POTENTIAL_MAX && top.percentText().equals("100.0%"),
			"a pool over its cap still tops out at 1012, 100.0%");
		check(top.potentialColour() == 0xFFFF00, "and past the blood band it is yellow");
		BarrowsRun capped = new BarrowsRun(runVarp("Ahrim", false, 0), kills(1023, 99), true);
		check(capped.potential() == BarrowsData.POTENTIAL_CAP, "the monster pool alone is capped at 1000, brothers or no brothers");
		BarrowsRun big = new BarrowsRun(runVarp("Ahrim", false, 0), (1 << 31) | kills(0, 0), true);
		check(big.monstersKilled() == 1 << 14, "bit 31 is the count's top bit, read unsigned, not a negative number");
		BarrowsRun paid = new BarrowsRun(runVarp("Torag", true, 0), kills(400, 3, "Torag"), true);
		check(paid.chestPaid() && paid.inProgress(), "the paid bit is read");

		List<Object[]> rows = BarrowsPlugin.rows(r, true);
		check(rows.size() == 7 && "Slain".equals(rows.get(brother("Dharok"))[1])
			&& "Tunnel".equals(rows.get(brother("Guthan"))[1]) && "Alive".equals(rows.get(brother("Ahrim"))[1]),
			"the panel: Dharok slain, Guthan in the tunnel, Ahrim alive");
		check("Potential".equals(rows.get(6)[0]) && "49.8%".equals(rows.get(6)[1]), "...then the potential");
		check("Alive".equals(BarrowsPlugin.rows(r, false).get(brother("Guthan"))[1]),
			"with the tunnel turned off, Guthan is only alive");
		check("Looted".equals(BarrowsPlugin.rows(paid, true).get(6)[1]), "a paid chest says so in place of the potential");
		check(BarrowsPlugin.rows(new BarrowsRun(0, 0, false), true).size() == 1,
			"varps the server never sent are said to be missing, not read as an empty run");
		check(BarrowsPlugin.graveLabel(r, brother("Guthan"), true).equals("Guthan (tunnel)")
			&& BarrowsPlugin.graveLabel(r, brother("Guthan"), false).equals("Guthan")
			&& BarrowsPlugin.graveLabel(r, brother("Dharok"), true).equals("Dharok"), "the graves' words");
	}

	static void drain() {
		BarrowsDrain d = new BarrowsDrain();
		d.tick(10, BarrowsDrain.CRYPT);
		check(d.ticksLeft(10) == -1, "logged in already underground: nothing is running, so nothing is shown");
		d.drained(40);
		check(d.ticksLeft(40) == BarrowsData.DRAIN_INTERVAL, "...until a drain says otherwise");
		d = new BarrowsDrain();
		d.tick(99, BarrowsDrain.NOWHERE);
		d.tick(100, BarrowsDrain.CRYPT);
		check(d.ticksLeft(100) == 30 && d.ticksLeft(129) == 1, "a dig starts the count: 30 ticks, down to 1");
		check(d.ticksLeft(130) == 30, "...and it lands on the 30th and starts again");
		d.tick(105, BarrowsDrain.CRYPT);
		check(d.ticksLeft(105) == 25, "standing in the crypt changes nothing");
		d.drained(133);
		check(d.ticksLeft(140) == 23, "a drain that landed late puts the count back on its tick");
		d.tick(150, BarrowsDrain.TUNNEL);
		check(d.ticksLeft(150) == 30, "the passage into the tunnels sets the timer again");
		d.tick(160, BarrowsDrain.NOWHERE);
		check(d.ticksLeft(160) == -1, "climbing out ends it");
		d.drained(161);
		check(d.ticksLeft(161) == -1, "a drain line heard on the surface starts nothing");
	}

	static void plugin() {
		client();
		PluginManager.Entry entry = entry("barrows-doors");
		check(entry != null && entry.name.equals("Barrows"), "Barrows has the old Barrows doors row's key");
		if (entry == null) {
			return;
		}
		check(entry.isEnabled(), "and is on by default, as Barrows doors was");
		boolean doorsRow = false;
		for (PluginManager.Entry e : manager.getPlugins()) {
			doorsRow |= e.name.equals("Barrows doors");
		}
		check(!doorsRow, "there is no second Barrows row");
		check(doorsHighlighted(), "the open door's green is on, as it was");
		BarrowsPlugin p = (BarrowsPlugin) AreasTesting.plugin(entry);

		// On the surface, then into Dharok's crypt.
		place(3566, 3289, 0);
		client.varps[BarrowsData.VARP_RUN] = runVarp("Guthan", false, 3);
		client.varps[BarrowsData.VARP_KILLS] = kills(500, 7, "Dharok", "Karil");
		tick();
		check(!p.run().known, "before the server has sent the varps, the run is not known");
		client.varpSent[BarrowsData.VARP_RUN] = true;
		client.varpSent[BarrowsData.VARP_KILLS] = true;
		tick();
		check(p.run().known && p.run().potential() == 504, "once sent, the plugin reads the run off them");
		check(p.atBarrows(), "the mounds are the Barrows");
		check(!p.drainShown(), "no drain on the surface");
		place(3520 + 36, 9664 + 54, 3);
		tick();
		check(p.drainShown() && p.drainBox().getText().equals("0:18"),
			"dropping into a crypt puts up the drain at 30 ticks, 0:18");
		check(p.drainBox().getTooltip().equals("Prayer drain|-10 prayer in 0:18"),
			"...saying what it will take: 8, and one for each of the two slain");
		for (int i = 0; i < 10; i++) {
			tick();
		}
		check(p.drainBox().getText().equals("0:12"), "ten ticks on it reads 0:12");
		manager.onChatMessage("", BarrowsData.DRAIN_MESSAGE, 0);
		check(p.drainBox().getText().equals("0:18"), "the drain's own line starts it again");
		for (int i = 0; i < 5; i++) {
			tick();
		}
		manager.onChatMessage("Someone", BarrowsData.DRAIN_MESSAGE, 2);
		check(p.drainBox().getText().equals("0:15"), "...and a player typing it does not");
		p.showDrain = false;
		tick();
		check(!p.drainShown(), "the setting takes the box away");
		p.showDrain = true;

		client.viewportInterfaceId = BarrowsData.PUZZLE_INTERFACE;
		check(p.puzzlePick(p.run()) == BarrowsData.PUZZLE_PICK[BarrowsData.PUZZLE_ANSWER[3]],
			"the door puzzle open: the pick to outline is the right one for puzzle 3");
		p.showPuzzleAnswer = false;
		check(p.puzzlePick(p.run()) == -1, "...and none with the setting off");
		p.showPuzzleAnswer = true;
		client.viewportInterfaceId = -1;
		check(p.puzzlePick(p.run()) == -1, "and none with the window shut");

		check(BarrowsPlugin.chestMessage(12345).equals("Your chest is worth around 12,345 coins."),
			"RuneLite's words for the chest's worth");
		p.chest();
		check(lastLine().indexOf("worth") < 0, "an empty or missing reward window says nothing");

		p.highlightDoors = false;
		tick();
		check(!doorsHighlighted(), "turning the door setting off gives the door back its 377 look");
		p.highlightDoors = true;
		tick();
		check(doorsHighlighted(), "...and on again");
		manager.setEnabled(entry, false);
		check(!doorsHighlighted(), "turning the plugin off does too");
		manager.setEnabled(entry, true);
	}

	static boolean doorsHighlighted() {
		try {
			java.lang.reflect.Field f = jagex2.config.LocType.class.getDeclaredField("barrowsDoorsHighlighted");
			f.setAccessible(true);
			return f.getBoolean(null);
		} catch (Exception error) {
			throw new RuntimeException(error);
		}
	}

	static void content() {
		String list = repoFile("src/main/java/jagex2/client/plugin/PluginManager.java");
		check(list != null && list.indexOf("\"jagex2.client.plugin.builtin.BarrowsPlugin\"") >= 0
			&& list.indexOf("BarrowsDoorsPlugin\"") < 0, "Barrows is in the built-in list, and Barrows doors is not");
		if (!AreasTesting.content().isDirectory()) {
			skip("no content repo at " + AreasTesting.content() + ", so the table cannot be checked against it");
			return;
		}
		check(generator("Barrows"), "BarrowsData is up to date with the content");
		String varp = contentFile("scripts/_unpack/377/all.varp");
		check(varp != null && varp.indexOf("[barrows]\ntransmit=yes") >= 0
			&& varp.matches("(?s).*\\[barrows_kills\\]\n(protect=no\n)?transmit=yes.*"),
			"%barrows and %barrows_kills are both transmit=yes, which is what the panel stands on");
		String chest = contentFile("scripts/areas/area_barrows/scripts/barrows_chest.rs2");
		check(chest != null && chest.indexOf("def_int $potential = min(add(%barrows_killed_monster,\n"
			+ "                             multiply($brothers, ^barrows_potential_brother)),\n"
			+ "                         ^barrows_potential_max);") >= 0,
			"the chest still rolls against the pool plus two a brother, capped at the maximum");
		String tunnels = contentFile("scripts/areas/area_barrows/scripts/barrows_tunnels.rs2");
		check(tunnels != null && tunnels.indexOf("min(add(%barrows_killed_monster, nc_vislevel(npc_type)), ^barrows_potential_cap)") >= 0,
			"the pool is capped at ^barrows_potential_cap as it is paid into");
		int starts = 0;
		for (String rel : new String[] { "barrows.rs2", "barrows_tunnels.rs2", "barrows_combat.rs2", "barrows_chest.rs2",
				"barrows_puzzle.rs2", "barrows_sets.rs2", "barrows_teleport.rs2" }) {
			String text = contentFile("scripts/areas/area_barrows/scripts/" + rel);
			starts += count(text, "~barrows_drain_start;");
		}
		check(starts == 2, "the drain is started in exactly two places, the dig and the passage (" + starts + ")");
		String engine = engineFile("src/engine/entity/Player.ts");
		if (engine == null) {
			skip("no Engine-TS, so the timer's restart cannot be checked");
		} else {
			check(engine.indexOf("clock: World.currentTick") >= 0 && engine.indexOf("timer.clock = World.currentTick;") >= 0,
				"a timer counts from the tick it was set and again from each tick it fires, as BarrowsDrain does");
		}
	}
}
