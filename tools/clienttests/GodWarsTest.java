/*
 * Headless test for the God Wars plugin.
 *
 * WHAT THIS GUARDS. The altar's timer is wrong in quiet ways: counted from the wrong minute (the
 * content wakes the altar on a minute boundary, not ten minutes after the click), started by an
 * ordinary altar's identical line outside the dungeon, not started by a full-prayer click that the
 * content still charges for, or forgotten when the client restarts though the server remembers.
 * Protection is wrong if an item list goes stale. So the clock is driven on a time of the test's
 * own, the plugin runs through a real PluginManager on a Client with a hand-built worn inventory,
 * and the table and the rules it copies are read back out of the content and the engine.
 */
package jagex2.client.plugin.builtin;

import static jagex2.client.plugin.builtin.AreasTesting.*;

import java.util.List;

import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;

public class GodWarsTest {

	/** A whole minute of real time: 1,800,000,000,000 ms is minute 30,000,000. */
	static final long BASE = 1_800_000_000_000L;
	static final long MIN = 60000L;

	public static void main(String[] args) {
		section("1. the table");
		table();
		section("2. the altar's clock");
		altar();
		section("3. the plugin");
		plugin();
		section("4. against the content and the engine");
		content();
		finish();
	}

	static int god(String name) {
		for (int i = 0; i < GodWarsData.GOD.length; i++) {
			if (GodWarsData.GOD[i].equals(name)) {
				return i;
			}
		}
		return -1;
	}

	static void table() {
		check(GodWarsData.GOD.length == 4 && GodWarsData.KILLCOUNT_LINE.length == 4 && GodWarsData.ALTAR.length == 4
			&& GodWarsData.DEVOTED.length == 4, "four gods, a killcount line, an altar and a list of items each");
		check(GodWarsData.KILLCOUNT_NEEDED == 40 && GodWarsData.ALTAR_MINUTES == 10, "forty kills a door, ten minutes an altar");
		boolean filled = true;
		boolean sorted = true;
		for (int[] items : GodWarsData.DEVOTED) {
			filled &= items.length > 0;
			for (int i = 1; i < items.length; i++) {
				sorted &= items[i] > items[i - 1];
			}
		}
		check(filled && sorted, "every god has devoted items, listed in order");
		check(GodWarsData.DUNGEON_X1 < GodWarsData.DUNGEON_X2 && GodWarsData.DUNGEON_Z1 < GodWarsData.DUNGEON_Z2,
			"the dungeon is a real rectangle");
		check(GodWarsData.DORMANT.endsWith("around "), "the dormant line is cut where its number starts");
	}

	static void altar() {
		GodWarsAltar a = new GodWarsAltar();
		check(a.remaining(BASE) == 0, "nothing prayed at: nothing to wait for");
		a.prayed(BASE + 30000);
		check(a.readyAt == BASE + 10 * MIN, "prayed half a minute in: awake on the tenth minute boundary after");
		check(a.remaining(BASE + 30000) == 9 * MIN + 30000, "...which is nine and a half minutes away, not ten");
		check(a.remaining(BASE + 10 * MIN) == 0, "and awake exactly then");
		a = new GodWarsAltar();
		a.dormant(BASE + 15000, 7);
		check(a.readyAt == BASE + 7 * MIN, "told 'around 7 minutes': awake seven boundaries on");
		check(GodWarsAltar.dormantMinutes(GodWarsData.DORMANT + "7 minutes.") == 7
			&& GodWarsAltar.dormantMinutes(GodWarsData.DORMANT + "1 minute.") == 1
			&& GodWarsAltar.dormantMinutes("You recharge your prayer points.") == -1
			&& GodWarsAltar.dormantMinutes(GodWarsData.DORMANT + "a while.") == -1,
			"the number comes out of the dormant line, singular and plural, and nothing else has one");
		boolean all = true;
		for (String line : GodWarsData.PRAYED) {
			all &= GodWarsAltar.isPrayed(line);
		}
		check(all && GodWarsAltar.isPrayed("You already have full prayer points.") && !GodWarsAltar.isPrayed("Hello"),
			"every line that spends the altar is recognised, full prayer included");
		check(GodWarsAltar.inDungeon(GodWarsData.DUNGEON_X1, GodWarsData.DUNGEON_Z2)
			&& !GodWarsAltar.inDungeon(GodWarsData.DUNGEON_X1 - 1, GodWarsData.DUNGEON_Z1), "the dungeon's edges");
		String file = GodWarsPlugin.withReadyAt("", "zezima", BASE + MIN, BASE);
		file = GodWarsPlugin.withReadyAt(file, "other", BASE + 2 * MIN, BASE);
		check(GodWarsPlugin.readyAt(file, "zezima") == BASE + MIN && GodWarsPlugin.readyAt(file, "other") == BASE + 2 * MIN,
			"the file keeps one line an account");
		file = GodWarsPlugin.withReadyAt(file, "zezima", 0, BASE + 3 * MIN);
		check(GodWarsPlugin.readyAt(file, "zezima") == 0 && GodWarsPlugin.readyAt(file, "other") == 0,
			"and drops a line once its time has passed");
	}

	static final long[] now = { BASE };

	static void plugin() {
		client();
		wornInventory();
		PluginManager.Entry entry = entry("god-wars");
		check(entry != null && entry.name.equals("God Wars"), "God Wars is its own row in the plugin list");
		if (entry == null) {
			return;
		}
		check(!entry.isEnabled(), "and starts switched off");
		manager.setEnabled(entry, true);
		GodWarsPlugin p = (GodWarsPlugin) AreasTesting.plugin(entry);
		p.clock = new TimersPlugin.Clock() {

			long now() {
				return now[0];
			}
		};

		place(GodWarsData.DUNGEON_X1 + 40, GodWarsData.DUNGEON_Z1 + 40, 2);
		tick();
		check(!p.altarShown(), "no altar box before an altar is prayed at");
		manager.onChatMessage("", "You recharge your prayer points.", 0);
		check(p.altarShown() && p.altarBox().getText().equals("10:00"), "praying in the dungeon puts up 10:00");
		now[0] = BASE + 90000;
		tick();
		check(p.altarBox().getText().equals("8:30"), "a minute and a half on, 8:30");
		check(p.altarBox().getTooltip().equals("God Wars altar|Recharges prayer again in 8:30"), "the tooltip says what it is");

		// A restart of the client: the plugin off and on again, which throws its memory away.
		manager.setEnabled(entry, false);
		manager.setEnabled(entry, true);
		p = (GodWarsPlugin) AreasTesting.plugin(entry);
		p.clock = new TimersPlugin.Clock() {

			long now() {
				return now[0];
			}
		};
		tick();
		check(p.altarShown() && p.altarBox().getText().equals("8:30"), "the clock is kept on disk, as the server keeps it");

		now[0] = BASE + 10 * MIN;
		tick();
		check(!p.altarShown(), "and the box goes when the altar wakes");

		place(3200, 3200, 0);
		manager.onChatMessage("", "You recharge your prayer points.", 0);
		tick();
		check(!p.altarShown(), "the same line at an ordinary altar outside the dungeon starts nothing");
		manager.onChatMessage("", GodWarsData.DORMANT + "4 minutes.", 0);
		check(p.altarShown() && p.altarBox().getText().equals("4:00"), "being told it is dormant sets the clock from anywhere");
		manager.onChatMessage("Someone", GodWarsData.DORMANT + "9 minutes.", 2);
		check(p.altarBox().getText().equals("4:00"), "...but not by another player typing it");
		place(GodWarsData.DUNGEON_X1 + 40, GodWarsData.DUNGEON_Z1 + 40, 2);
		manager.onChatMessage("", "You already have full prayer points.", 0);
		check(p.altarBox().getText().equals("10:00"), "a full-prayer click spends the altar, as the content charges it");

		// Off and on again, and the first thing to arrive is a line, ahead of any tick: the saved
		// ten minutes must not be loaded over what the line has just said.
		manager.setEnabled(entry, false);
		manager.setEnabled(entry, true);
		p = (GodWarsPlugin) AreasTesting.plugin(entry);
		p.clock = new TimersPlugin.Clock() {

			long now() {
				return now[0];
			}
		};
		manager.onChatMessage("", GodWarsData.DORMANT + "2 minutes.", 0);
		tick();
		check(p.altarShown() && p.altarBox().getText().equals("2:00"),
			"a line that arrives before the first tick wins over the file's older time");

		check(manager.componentText(GodWarsData.KILLCOUNT_LINE[god("Bandos")], "Bandos: 12").equals("Bandos: 12/40"),
			"the server's killcount line gains /40");
		p.showNeeded = false;
		tick();
		check(manager.componentText(GodWarsData.KILLCOUNT_LINE[god("Bandos")], "Bandos: 12").equals("Bandos: 12"),
			"...and loses it with the setting off");
		p.showNeeded = true;
		tick();
		check(manager.componentText(29999, "Something: 3").equals("Something: 3"), "no other text is touched");

		check(p.worn[god("Zamorak")] == 2 && p.worn[god("Saradomin")] == 1 && p.worn[god("Armadyl")] == 0
			&& p.worn[god("Bandos")] == 0, "two Zamorak pieces and the staff of light's Saradomin are counted off the worn items");
		List<Object[]> rows = GodWarsPlugin.rows(p.worn);
		check("Safe (2)".equals(rows.get(god("Zamorak"))[1]) && "Hunted".equals(rows.get(god("Bandos"))[1]),
			"the panel: Zamorak's followers leave you alone, Bandos' do not");
		check("Safe (1)".equals(rows.get(god("Saradomin"))[1]), "one piece is enough: Saradomin's leave you alone too");
		manager.setEnabled(entry, false);
		check(manager.componentText(GodWarsData.KILLCOUNT_LINE[0], "Armadyl: 3").equals("Armadyl: 3"),
			"turning the plugin off takes the suffix away");
	}

	/** The worn inventory: one Zamorak piece, and a staff of light, which is both Saradomin's and Zamorak's. */
	static void wornInventory() {
		int worn = 1688;
		Component.types = new Component[worn + 1];
		Component.data = new byte[worn + 1][];
		Component c = new Component();
		c.id = worn;
		c.invSlotObjId = new int[14];
		c.invSlotObjCount = new int[14];
		int zgs = GodWarsData.DEVOTED[god("Zamorak")][0];
		int sol = 11370;
		c.invSlotObjId[3] = zgs + 1;
		c.invSlotObjCount[3] = 1;
		c.invSlotObjId[5] = sol + 1;
		c.invSlotObjCount[5] = 1;
		Component.types[worn] = c;
		Component.data[worn] = new byte[0];
	}

	static void content() {
		String list = repoFile("src/main/java/jagex2/client/plugin/PluginManager.java");
		check(list != null && list.indexOf("\"jagex2.client.plugin.builtin.GodWarsPlugin\"") >= 0, "God Wars is in the built-in list");
		if (!AreasTesting.content().isDirectory()) {
			skip("no content repo at " + AreasTesting.content() + ", so the table cannot be checked against it");
			return;
		}
		check(generator("GodWars"), "GodWarsData is up to date with the content");
		check(GodWarsData.DEVOTED[god("Saradomin")].length > 0
			&& java.util.Arrays.binarySearch(GodWarsData.DEVOTED[god("Zamorak")], 11370) >= 0
			&& java.util.Arrays.binarySearch(GodWarsData.DEVOTED[god("Saradomin")], 11370) >= 0,
			"the staff of light counts for both Saradomin and Zamorak, as the content made it");
		String hunt = contentFile("scripts/bosses/godwars/configs/gwd.hunt");
		boolean hunts = hunt != null;
		for (String g : new String[] { "armadyl", "bandos", "saradomin", "zamorak" }) {
			hunts &= hunt != null && hunt.indexOf("check_invparam=worn,gwd_prot_" + g + ",<1") >= 0;
		}
		check(hunts, "each god's followers hunt only a player wearing none of his items, which the panel says");
		String altars = contentFile("scripts/bosses/godwars/scripts/gwd_altars.rs2");
		int stored = altars == null ? -1 : altars.indexOf("%gwd_altar_minute = world_minute;");
		check(stored > 0 && altars.indexOf("@pray_at_altar(", stored) > stored,
			"the altar spends its minute before it looks at your prayer, so a full-prayer click counts");
		check(altars != null && altars.indexOf("sub(^gwd_altar_minutes, sub(world_minute, %gwd_altar_minute))") >= 0,
			"the dormant line's number is ten less the minutes gone, which is what dormant() inverts");
		String overlay = contentFile("scripts/bosses/godwars/scripts/gwd_killcount_overlay.rs2");
		check(overlay != null && overlay.indexOf("if_settext(gwd_killcount:bandos, \"Bandos: <tostring(%gwd_kc_bandos)>\");") >= 0,
			"the server writes the bare count, and the suffix goes after it");
		String engine = engineFile("src/engine/script/handlers/ServerOps.ts");
		if (engine == null) {
			skip("no Engine-TS, so world_minute's clock cannot be checked");
		} else {
			check(engine.indexOf("const epoch = Date.UTC(2025, 0, 1);") >= 0
				&& engine.indexOf("Math.floor((Date.now() - epoch) / 60000)") >= 0,
				"world_minute is whole minutes of the wall clock from a minute boundary, which the altar's clock relies on");
		}
	}
}
