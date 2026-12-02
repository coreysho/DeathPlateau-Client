/*
 * Headless test for the Npc indicators respawn timers.
 *
 * WHAT THIS GUARDS. A respawn timer is wrong in three quiet ways, and each draws a tidy countdown:
 * it starts when nothing died (an npc you walked away from is still there), it counts the wrong
 * length, or it sits on the wrong tile - the tile the npc died on rather than the spawn the engine
 * puts it back on, or a spawn whose own npc is already dead and waiting. So the rule
 * (NpcRespawnTimers) is fed despawns on a table and a clock of the test's own; the content's table
 * (NpcRespawns) is held against the boss table it generalises, and regenerated with --check when
 * the content is beside this repo; and the plugin is driven through the real PluginManager, so the
 * timer on screen is the one a player would see.
 *
 * Driven by tools/clienttests/run_npcrespawntest.py.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginManager;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix3D;
import jagex2.graphics.PixFont;

public class NpcRespawnTest {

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

	static final long T = NpcRespawnTimers.TICK;
	static final long BASE = 1_800_000_000_000L;

	public static void main(String[] args) {
		System.out.println("1. the content's table");
		table();
		System.out.println();
		System.out.println("2. a death, and which spawn it was");
		rule();
		System.out.println();
		System.out.println("3. on screen");
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed - run with xvfb-run");
		} else {
			plugin();
		}
		System.out.println();
		System.out.println("4. against the content");
		content();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		System.exit(0);
	}

	// ---------------------------------------------------------------- 1

	static void table() {
		NpcRespawnTimers real = new NpcRespawnTimers();
		check(real.npcCount() == NpcRespawns.ROWS.length && real.npcCount() > 2000,
			"every row of the table reads (" + real.npcCount() + " npcs)");
		int spawns = 0;
		boolean sane = true;
		for (int i = 0; i < NpcRespawns.ROWS.length; i++) {
			NpcRespawnTimers.Row row = NpcRespawnTimers.parse(NpcRespawns.ROWS[i]);
			if (row == null || row.ticks < 0 || row.reach < 0 || row.size < 1 || row.x.length == 0) {
				sane = false;
				continue;
			}
			for (int s = 0; s < row.x.length; s++) {
				spawns++;
				if (row.level[s] < 0 || row.level[s] > 3 || row.x[s] < 0 || row.z[s] < 0 || row.x[s] > 16383
						|| row.z[s] > 16383) {
					sane = false;
				}
			}
		}
		check(sane, "every row has a time, a reach, a size and its spawns on the world's four floors");
		check(spawns > 10000, "...twelve thousand spawns between them (" + spawns + ")");

		// THE BOSS TABLE IS THE SAME FACTS FOR A DOZEN NPCS, from the same readers. Every boss it
		// times has to be timed here the same, or the two tables have started to disagree.
		boolean agree = true;
		StringBuilder why = new StringBuilder();
		for (int i = 0; i < BossRespawns.NPC.length; i++) {
			NpcRespawnTimers.Row row = real.row(BossRespawns.SPAWN[i]);
			int ticks = -1;
			if (BossRespawns.NPC[i] == BossRespawns.SPAWN[i]) {
				ticks = row == null ? -1 : row.ticks;
			} else {
				for (int d = 0; d < NpcRespawns.DIES_AS.length; d++) {
					if (NpcRespawns.DIES_AS[d][0] == BossRespawns.NPC[i] && NpcRespawns.DIES_AS[d][1] == BossRespawns.SPAWN[i]) {
						ticks = NpcRespawns.DIES_AS[d][2];
					}
				}
			}
			if (row == null || ticks != BossRespawns.TICKS[i]) {
				agree = false;
				why.append(' ').append(BossRespawns.NAME[i]);
			}
		}
		check(agree, "every boss Boss timers times is here, placed, and timed the same" + why);
		check(NpcRespawns.DIES_AS.length == 2, "the two npcs that die as another - the Kalphite Queen and the Kraken - are linked");
	}

	// ---------------------------------------------------------------- 2

	/** Goblins at three spawns, a boss with one, and a queen who dies as somebody else. */
	static NpcRespawnTimers hand() {
		return new NpcRespawnTimers(new String[] {
			"10 50 7 1 3200,3200,0 3204,3200,0 3230,3200,0",
			"20 100 20 3 3300,3300,1",
			"30 100 7 1 3400,3400,0",
			"40 0 7 1 3500,3500,0",
		}, new int[][] { { 31, 30, 25 } });
	}

	static void rule() {
		NpcRespawnTimers t = hand();
		check(!t.onDespawn(10, "Goblin", false, 3201, 3200, 0, BASE), "a goblin leaving the scene alive starts nothing");
		check(t.waiting(BASE).isEmpty(), "...and nothing is waiting");
		check(t.onDespawn(10, "Goblin", true, 3201, 3201, 0, BASE), "a goblin leaving it dead does");
		List<NpcRespawnTimers.Respawn> w = t.waiting(BASE);
		check(w.size() == 1 && w.get(0).remaining(BASE) == 50 * T, "...for its row's 50 ticks, thirty seconds");
		check(w.size() == 1 && w.get(0).x == 3200 && w.get(0).z == 3200,
			"...on the spawn it comes back to, not the tile it died on");

		t.onDespawn(10, "Goblin", true, 3201, 3201, 0, BASE + 5 * T);
		w = t.waiting(BASE + 5 * T);
		check(w.size() == 2 && w.get(1).x == 3204,
			"a second goblin killed on the same spot gets the next spawn along, not the one already waiting");
		check(!t.onDespawn(10, "Goblin", true, 3215, 3200, 0, BASE), "a goblin dying out of reach of every spawn starts nothing");
		check(!t.onDespawn(10, "Goblin", true, 3200, 3200, 1, BASE), "nor one on another floor");
		check(!t.onDespawn(99, "Imp", true, 3200, 3200, 0, BASE), "nor an npc no map places");
		check(!t.onDespawn(40, "Gnome baller", true, 3500, 3500, 0, BASE), "nor one whose respawnrate is 0, which is back the same tick");

		t.onDespawn(10, "Goblin", true, 3202, 3200, 0, BASE + 8 * T);
		w = t.waiting(BASE + 8 * T);
		int at3200 = -1;
		for (int i = 0; i < w.size(); i++) {
			if (w.get(i).x == 3200) {
				at3200 = i;
			}
		}
		check(w.size() == 2 && at3200 >= 0 && w.get(at3200).start == BASE + 8 * T,
			"with every spawn in reach waiting, a third death takes over the longest-waiting one");

		t = hand();
		check(t.onDespawn(20, "Boss", true, 3318, 3300, 1, BASE), "a 3x3 a full chase away from its spawn is still its spawn");
		check(!t.onDespawn(20, "Boss", true, 3330, 3300, 1, BASE + T), "but not past its reach");

		t = hand();
		t.onDespawn(31, "Queen", true, 3400, 3400, 0, BASE);
		w = t.waiting(BASE);
		check(w.size() == 1 && w.get(0).npcId == 30 && w.get(0).remaining(BASE) == 25 * T,
			"an npc that dies as another comes back as the one placed, on the dying one's time");

		t = hand();
		t.onDespawn(10, "Goblin", true, 3200, 3200, 0, BASE);
		t.onSeen(10, 3200, 3200, 0, BASE + 10 * T);
		check(t.waiting(BASE + 10 * T).size() == 1, "a goblin wandering across the spawn early does not end its timer");
		t.onSeen(10, 3200, 3200, 0, BASE + 46 * T);
		check(t.waiting(BASE + 46 * T).isEmpty(), "one standing on it near the end is it, back a little early");
		t.onDespawn(10, "Goblin", true, 3200, 3200, 0, BASE);
		t.onSeen(30, 3200, 3200, 0, BASE + 49 * T);
		check(t.waiting(BASE + 49 * T).size() == 1, "an npc of another kind on that tile ends nothing");
		check(t.waiting(BASE + 50 * T).isEmpty(), "and the timer goes when its time is up");

		check(NpcIndicatorsPlugin.respawnText(30000).equals("0:30") && NpcIndicatorsPlugin.respawnText(1).equals("0:01"),
			"it reads 0:30, and its last second 0:01 rather than 0:00");
		check(NpcIndicatorsPlugin.timesRespawn("Goblin", "gob", true, NpcIndicatorsPlugin.RESPAWN_MARKED)
				&& !NpcIndicatorsPlugin.timesRespawn("Cow", "gob", true, NpcIndicatorsPlugin.RESPAWN_MARKED)
				&& NpcIndicatorsPlugin.timesRespawn("Cow", "", true, NpcIndicatorsPlugin.RESPAWN_EVERY)
				&& !NpcIndicatorsPlugin.timesRespawn("Goblin", "gob", false, NpcIndicatorsPlugin.RESPAWN_EVERY),
			"marked npcs only, every npc, and nothing at all when the setting is off");
		check(NpcIndicatorsPlugin.respawnColour("Goblin", "Goblin=FF0000", 0x00FF00) == 0xFF0000
				&& NpcIndicatorsPlugin.respawnColour("Cow", "Goblin=FF0000", 0x00FF00) == 0x00FF00,
			"a marked npc counts down in its own colour, an unmarked one in the plugin's");
	}

	// ---------------------------------------------------------------- 3

	static final int W = 512;
	static final int H = 334;
	static final int MID_X = 64;
	static final int MID_Z = 64;

	static Client client;
	static PluginManager manager;
	static PluginManager.Entry entry;
	static Recording font;

	static void plugin() {
		client = new Client();
		client.levelHeightmap = new int[4][105][105];
		client.levelTileFlags = new byte[4][104][104];
		client.currentLevel = 0;
		client.cameraPitch = 0;
		client.cameraYaw = 0;
		client.cameraX = MID_X * 128 + 64;
		client.cameraZ = MID_Z * 128 + 64 - 1024;
		client.cameraY = -24;
		client.ingame = true;
		client.sceneBaseTileX = 3136;
		client.sceneBaseTileZ = 3136;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.field1157 = MID_X * 128;
		Client.localPlayer.field1158 = MID_Z * 128;
		Pix3D.zoom = 512;
		Pix3D.centerX = W / 2;
		Pix3D.centerY = H / 2;
		font = new Recording();
		manager = new PluginManager(client, font, font, font);
		manager.reload();
		List<PluginManager.Entry> entries = manager.getPlugins();
		for (int i = 0; i < entries.size(); i++) {
			PluginManager.Entry e = entries.get(i);
			if ("npc-indicators".equals(e.key)) {
				entry = e;
			} else if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
		check(entry != null, "Npc indicators is there");
		if (entry == null) {
			return;
		}
		manager.setEnabled(entry, true);
		NpcIndicatorsPlugin p = (NpcIndicatorsPlugin) pluginOf(entry);
		check(!p.respawnTimer && NpcIndicatorsPlugin.RESPAWN_MARKED.equals(p.respawnFor),
			"the timers ship off, and for marked npcs only when they are turned on, as RuneLite's do");
		check(hasChoice("respawnFor", NpcIndicatorsPlugin.RESPAWN_MARKED) && hasChoice("respawnFor", NpcIndicatorsPlugin.RESPAWN_EVERY),
			"both choices the code branches on are offered");

		final long[] now = { BASE };
		p.respawnClock = new TimersPlugin.Clock() {

			long now() {
				return now[0];
			}
		};
		// A goblin spawn in the middle of the scene: world 3200,3200 is scene tile 64,64.
		p.respawns = new NpcRespawnTimers(new String[] { "10 50 7 1 3200,3200,0 3240,3240,0" }, new int[0][]);
		set("names", "Goblin=FF0000");

		manager.onNpcDespawned(10, "Goblin", true, MID_X + 1, MID_Z);
		check(p.respawns.waiting(now[0]).isEmpty(), "with the setting off, a death starts nothing");
		set("respawnTimer", "true");
		manager.onNpcDespawned(10, "Cow", true, MID_X + 1, MID_Z);
		check(p.respawns.waiting(now[0]).isEmpty(), "an unmarked npc dying starts nothing while it is for marked npcs");
		manager.onNpcDespawned(10, "Goblin", true, MID_X + 1, MID_Z);
		List<NpcRespawnTimers.Respawn> w = p.respawns.waiting(now[0]);
		check(w.size() == 1 && w.get(0).x == 3200 && w.get(0).z == 3200,
			"a marked goblin dying a tile off its spawn puts the timer on the spawn, in world tiles");

		List<Recording.Drawn> drawn = frame();
		Recording.Drawn text = find(drawn, "0:30");
		check(text != null, "the tile reads 0:30");
		check(text != null && text.colour == 0xFF0000, "...in the goblin's own red");
		check(text != null && Math.abs(text.x + 4 * 2 - W / 2) <= 6, "...centred over the spawn, which is mid-screen");
		check(red() > 0, "and the spawn tile is outlined in it");

		now[0] = BASE + 12_500;
		check(find(frame(), "0:18") != null, "twelve and a half seconds on it reads 0:18");
		now[0] = BASE + 30_000;
		check(find(frame(), "0:") == null && red() == 0, "and is gone when the goblin is back");

		set("respawnFor", NpcIndicatorsPlugin.RESPAWN_EVERY);
		manager.onNpcDespawned(10, "Cow", true, MID_X, MID_Z);
		check(p.respawns.waiting(now[0]).size() == 1, "set to every npc, an unmarked one gets a timer too");
		check(find(frame(), "0:30") != null && find(frame(), "0:30").colour == 0x00FF00, "...in the plugin's own colour");
		set("respawnTimer", "false");
		manager.onGameTick();
		check(p.respawns.waiting(now[0]).isEmpty() && find(frame(), "0:") == null,
			"turning it off drops every timer, so turning it on again shows nothing stale");
		set("respawnTimer", "true");
		manager.onNpcDespawned(10, "Goblin", true, MID_X, MID_Z);
		client.currentLevel = 1;
		check(find(frame(), "0:") == null, "a timer on another floor is not drawn on this one");
		client.currentLevel = 0;
	}

	static Object pluginOf(PluginManager.Entry e) {
		try {
			java.lang.reflect.Field f = PluginManager.Entry.class.getDeclaredField("plugin");
			f.setAccessible(true);
			return f.get(e);
		} catch (Throwable error) {
			throw new IllegalStateException("cannot reach the plugin: " + error);
		}
	}

	static int[] pixels = new int[W * H];

	static List<Recording.Drawn> frame() {
		font.rows.clear();
		java.util.Arrays.fill(pixels, 0);
		Pix2D.bind(W, H, pixels);
		manager.renderOverlays(W, H, Overlay.LAYER_SCENE);
		return new ArrayList<Recording.Drawn>(font.rows);
	}

	static int red() {
		int n = 0;
		for (int i = 0; i < pixels.length; i++) {
			if ((pixels[i] & 0xFFFFFF) == 0xFF0000) {
				n++;
			}
		}
		return n;
	}

	/** The coloured copy of a text, past the four black ones its outline is drawn with. */
	static Recording.Drawn find(List<Recording.Drawn> drawn, String prefix) {
		Recording.Drawn last = null;
		for (int i = 0; i < drawn.size(); i++) {
			if (drawn.get(i).text != null && drawn.get(i).text.startsWith(prefix)) {
				last = drawn.get(i);
			}
		}
		return last;
	}

	static void set(String key, String value) {
		List<PluginConfig.Item> items = entry.getConfig().getItems();
		for (int i = 0; i < items.size(); i++) {
			if (items.get(i).key.equals(key)) {
				check(entry.getConfig().set(items.get(i), value), "setting " + key + " to \"" + value + "\" is accepted");
				return;
			}
		}
		check(false, "there is a setting called " + key);
	}

	static boolean hasChoice(String key, String choice) {
		List<PluginConfig.Item> items = entry.getConfig().getItems();
		for (int i = 0; i < items.size(); i++) {
			if (items.get(i).key.equals(key)) {
				String[] choices = items.get(i).choices();
				for (int c = 0; c < choices.length; c++) {
					if (choices[c].equals(choice)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** A font that records what it is asked to draw, as NpcIndicatorsTest's does. */
	static final class Recording extends PixFont {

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

		final List<Drawn> rows = new ArrayList<Drawn>();

		Recording() {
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

	// ---------------------------------------------------------------- 4

	static void content() {
		String root = System.getProperty("dp.root", ".");
		File content = new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
		if (!content.isDirectory()) {
			skip("no content repo at " + content + ", so the table cannot be checked against it");
			return;
		}
		String[] generators = { "tools/bosstimers/make_respawns.py", "tools/bosstimers/make_bosses.py" };
		for (int g = 0; g < generators.length; g++) {
			try {
				ProcessBuilder pb = new ProcessBuilder(System.getProperty("dp.python", "python3"),
					generators[g], "--check", "--content", content.getAbsolutePath());
				pb.directory(new File(root));
				pb.redirectErrorStream(true);
				Process proc = pb.start();
				java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
				byte[] buf = new byte[4096];
				int n;
				java.io.InputStream in = proc.getInputStream();
				while ((n = in.read(buf)) > 0) {
					out.write(buf, 0, n);
				}
				int code = proc.waitFor();
				check(code == 0, generators[g] + " is up to date with the content ("
					+ new String(out.toByteArray(), "UTF-8").trim() + ")");
			} catch (Throwable error) {
				check(false, "the generator ran (" + error + ")");
			}
		}
		String engine = read(new File(System.getProperty("dp.engine", "../Engine-TS"), "src/cache/config/NpcType.ts"));
		if (engine == null) {
			skip("no Engine-TS beside this one, so the defaults cannot be checked");
		} else {
			check(engine.indexOf("respawnrate = 100;") >= 0 && engine.indexOf("wanderrange = 5;") >= 0
					&& engine.indexOf("default to wanderrange + 2") >= 0,
				"the engine's defaults are still 100 ticks, a wander of 5 and a reach of wanderrange + 2, which the table assumes");
		}
		String world = read(new File(System.getProperty("dp.engine", "../Engine-TS"), "src/engine/World.ts"));
		if (world == null) {
			skip("no Engine-TS beside this one, so where a respawn lands cannot be checked");
		} else {
			check(world.indexOf("npc.x = npc.startX;") >= 0 && world.indexOf("npc.z = npc.startZ;") >= 0,
				"the engine still puts a respawned npc back on its spawn tile, which is where the timer is drawn");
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
