/*
 * Headless test for the Boss timers plugin.
 *
 * WHAT THIS GUARDS. A respawn timer is wrong in two quiet ways: it starts when nothing died (a
 * boss you walked away from is still there, and a box saying it is not sends you off to wait for
 * nothing), or it counts the wrong length (Old School's 90 seconds for a general this server
 * brings back in 60). Both draw a tidy countdown. So the rule (BossRespawnTimers) is fed despawns
 * on a clock of the test's own, and the table (BossRespawns) is regenerated against the content
 * with --check when the content is beside this repo.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.util.List;

import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.event.NpcDespawned;

public class BossTimersTest {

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

	static final long T = BossRespawnTimers.TICK;
	static final long BASE = 1_800_000_000_000L;

	static int row(String name) {
		for (int i = 0; i < BossRespawns.NAME.length; i++) {
			if (BossRespawns.NAME[i].equals(name)) {
				return i;
			}
		}
		return -1;
	}

	static int id(String name) {
		return col(BossRespawns.NPC, name);
	}

	/** A boss's value in one column, or -9 when the boss is not in the table - never a throw. */
	static int col(int[] column, String name) {
		int i = row(name);
		return i < 0 || i >= column.length ? -9 : column[i];
	}

	public static void main(String[] args) {
		System.out.println("1. the table");
		table();
		System.out.println();
		System.out.println("2. a death");
		deaths();
		System.out.println();
		System.out.println("3. the boxes");
		plugin();
		System.out.println();
		System.out.println("4. the client hook");
		hook();
		System.out.println();
		System.out.println("5. against the content");
		content();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
	}

	static void table() {
		int n = BossRespawns.NPC.length;
		check(n > 0 && BossRespawns.NAME.length == n && BossRespawns.TICKS.length == n
			&& BossRespawns.PET.length == n && BossRespawns.SPAWN.length == n, "every column has a row for every boss");
		check(col(BossRespawns.TICKS, "General Graardor") == 100, "General Graardor is back in 100 ticks, a minute");
		check(col(BossRespawns.TICKS, "King black dragon") == 150, "the King Black Dragon in 150");
		check(col(BossRespawns.TICKS, "Kraken") == 14, "the Kraken in 14");
		check(col(BossRespawns.TICKS, "Chaos Elemental") == 42, "the Chaos Elemental in 42");
		check(col(BossRespawns.TICKS, "Dagannoth Rex") == 100, "Dagannoth Rex in the engine's default 100, his config saying nothing");
		check(row("TzTok-Jad") < 0 && row("Zulrah") < 0, "Jad and Zulrah, which are spawned for one fight and never return, are not here");
		check(col(BossRespawns.SPAWN, "Kalphite Queen") != col(BossRespawns.NPC, "Kalphite Queen"),
			"the Kalphite Queen comes back as her first form, not the one that died");
		boolean distinct = true;
		for (int i = 0; i < n; i++) {
			for (int j = i + 1; j < n; j++) {
				if (BossRespawns.NPC[i] == BossRespawns.NPC[j]) {
					distinct = false;
				}
			}
		}
		check(distinct, "no npc is two bosses");
		check(BossRespawns.indexOf(id("Kree'arra")) == row("Kree'arra") && BossRespawns.indexOf(1) == -1,
			"an id finds its own row, and a non-boss finds none");
	}

	static void deaths() {
		BossRespawnTimers t = new BossRespawnTimers();
		int graardor = id("General Graardor");
		check(!t.onDespawn(graardor, false, BASE), "a boss leaving the scene alive starts nothing");
		check(t.waiting(BASE).isEmpty(), "...and nothing is waiting");
		check(t.onDespawn(graardor, true, BASE), "a boss leaving it dead does");
		List<BossRespawnTimers.Respawn> waiting = t.waiting(BASE);
		check(waiting.size() == 1 && waiting.get(0).remaining(BASE) == 100 * T, "...for its table's 100 ticks");
		check(!t.onDespawn(4321, true, BASE), "a dead goblin is not a boss");

		t.onDespawn(id("Kraken"), true, BASE + 10 * T);
		waiting = t.waiting(BASE + 10 * T);
		check(waiting.size() == 2 && waiting.get(0).name().equals("Kraken"), "the soonest back is first");

		t.onDespawn(graardor, true, BASE + 50 * T);
		waiting = t.waiting(BASE + 50 * T);
		int count = 0;
		for (BossRespawnTimers.Respawn r : waiting) {
			if (r.npcId() == graardor) {
				count++;
				check(r.remaining(BASE + 50 * T) == 100 * T, "a second death starts its timer again");
			}
		}
		check(count == 1, "...rather than adding a second box for him");

		check(t.waiting(BASE + 24 * T + 10 * T).size() == 1, "the Kraken's goes when its time is up");
		check(t.waiting(BASE + 150 * T).isEmpty(), "and Graardor's at his");

		t = new BossRespawnTimers();
		t.onDespawn(id("Kalphite Queen"), true, BASE);
		t.onSeen(id("Kalphite Queen"));
		check(t.waiting(BASE).size() == 1, "seeing the flying form does not end the Queen's wait");
		t.onSeen(col(BossRespawns.SPAWN, "Kalphite Queen"));
		check(t.waiting(BASE).isEmpty(), "seeing her first form back does");
		t.onDespawn(graardor, true, BASE);
		t.onSeen(graardor);
		check(t.waiting(BASE).isEmpty(), "a boss seen back early is not still waiting");
	}

	static void plugin() {
		BossTimersPlugin plugin = new BossTimersPlugin();
		final long[] now = { BASE };
		plugin.clock = new TimersPlugin.Clock() {

			long now() {
				return now[0];
			}
		};
		plugin.startUp();
		int kril = id("K'ril Tsutsaroth");
		plugin.onNpcDespawned(new NpcDespawned(kril, "K'ril Tsutsaroth", true, 10, 10));
		InfoBox box = plugin.boxes().get(row("K'ril Tsutsaroth"));
		check(box != null && box.getText().equals("1:00"), "K'ril dying puts a box up reading 1:00");
		check(box != null && box.getObjIcon() == col(BossRespawns.PET, "K'ril Tsutsaroth") && box.getObjIcon() > 0,
			"...with his pet as the picture");
		check(box != null && box.getTooltip().startsWith("K'ril Tsutsaroth|"), "...and his name on the tooltip");
		plugin.onNpcDespawned(new NpcDespawned(kril, "K'ril Tsutsaroth", false, 10, 10));
		check(plugin.boxes().size() == 1, "him walking out of view later adds nothing");
		now[0] = BASE + 45000;
		plugin.sync();
		check(box != null && box.getText().equals("0:15"), "45 seconds on it reads 0:15");
		now[0] = BASE + 60000;
		plugin.sync();
		check(plugin.boxes().isEmpty(), "and is gone when he is back");
		InfoBox chaos = null;
		plugin.onNpcDespawned(new NpcDespawned(id("Chaos Elemental"), "Chaos Elemental", true, 10, 10));
		chaos = plugin.boxes().get(row("Chaos Elemental"));
		check(chaos != null && chaos.getObjIcon() < 0 && chaos.getLabel().equals("Chaos"),
			"a boss with no pet has no picture, and its name as the label");
		plugin.shutDown();
		check(plugin.boxes().isEmpty() && plugin.model() == null, "turning it off leaves nothing");
	}

	static void hook() {
		String client = read(new File(System.getProperty("dp.root", "."), "src/main/java/jagex2/client/Client.java"));
		if (client == null) {
			skip("Client.java not found from dp.root");
			return;
		}
		int at = client.indexOf("this.plugins.onNpcDespawned(");
		check(at >= 0, "the npc update tells the plugins an npc has gone");
		check(at >= 0 && client.indexOf("gone.field1144 > 0 && gone.field1143 <= 0", at) > at
			&& client.indexOf("gone.field1144 > 0 && gone.field1143 <= 0", at) < at + 300,
			"...and calls it dead only when it had a health bar and the bar read zero");
		int loop = client.indexOf("public void getNpcPos(");
		check(loop >= 0 && at > loop && at < client.indexOf("public void getNpcPosOldVis("),
			"...from the removal loop, before the npc is thrown away");
		String manager = read(new File(System.getProperty("dp.root", "."), "src/main/java/jagex2/client/plugin/PluginManager.java"));
		check(manager != null && manager.indexOf("\"jagex2.client.plugin.builtin.BossTimersPlugin\"") >= 0,
			"the plugin is in the built-in list");
	}

	static void content() {
		String root = System.getProperty("dp.root", ".");
		File content = new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
		if (!content.isDirectory()) {
			skip("no content repo at " + content + ", so the table cannot be checked against it");
			return;
		}
		try {
			ProcessBuilder pb = new ProcessBuilder(System.getProperty("dp.python", "python3"),
				"tools/bosstimers/make_bosses.py", "--check", "--content", content.getAbsolutePath());
			pb.directory(new File(root));
			pb.redirectErrorStream(true);
			Process p = pb.start();
			java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
			byte[] buf = new byte[4096];
			int n;
			java.io.InputStream in = p.getInputStream();
			while ((n = in.read(buf)) > 0) {
				out.write(buf, 0, n);
			}
			int code = p.waitFor();
			check(code == 0, "BossRespawns is up to date with the content (" + new String(out.toByteArray(), "UTF-8").trim() + ")");
		} catch (Throwable error) {
			check(false, "the generator ran (" + error + ")");
		}
		String engine = read(new File(System.getProperty("dp.engine", "../Engine-TS"), "src/cache/config/NpcType.ts"));
		if (engine == null) {
			skip("no Engine-TS beside this one, so the default respawn cannot be checked");
		} else {
			check(engine.indexOf("respawnrate = 100;") >= 0, "the engine's default respawn is still 100 ticks, which the table assumes");
		}
	}

	static String read(File file) {
		try {
			return new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8").replace("\r\n", "\n");
		} catch (Exception missing) {
			return null;
		}
	}
}
