/*
 * Headless test for the Hunter plugin.
 *
 * WHAT THIS GUARDS. Nothing about a trap is told to the client but the trap loc itself: the server
 * keeps whose it is in five coord varps it does not send today, and the time it has left is the
 * content's 200 ticks since its last change. So which traps are yours is worked out from the lay
 * line and where you knelt, and each failure is quiet - a deadfall looked for on the tile you stood
 * on is never yours, a timer not restarted on a catch runs out with the trap still full, a
 * neighbour's snare laid beside yours gets your pie - and every one still draws a tidy circle.
 *
 * So the model (HunterTraps) is fed scans and lines by hand, the plugin's colours are asked of it
 * directly, and the content's own ids and numbers are read back out of DeathPlateau-Content when
 * it is checked out beside this repo.
 */
package jagex2.client.plugin.builtin;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginApi;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.PluginContext;
import jagex2.dash3d.ClientPlayer;

public class HunterTest {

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

	// The ids, by the content's names (pack/loc.pack).
	static final int BOX_LAID = 15460;
	static final int BOX_COLLAPSED = 15461;
	static final int BOX_SHAKING = 15462;
	static final int BOX_CATCHING = 15465;
	static final int SNARE_LAID = 15468;
	static final int SNARE_SPRINGING = 15469;
	static final int SNARE_COLLAPSED = 15470;
	static final int DEADFALL_SET = 15475;
	static final int DEADFALL_WILD = 15477;
	static final int PIT_SPIKED = 15479;
	static final int NET_SWAMP_SET = 15746;
	static final int NET_NET = 15750;
	static final int NET_SWAMP_CAUGHT = 15755;
	static final int BOULDER = 15425;

	/** Where this run's player kneels: somewhere in the Feldip hunting grounds, level 0. */
	static final int X = 2550;
	static final int Z = 2900;

	static HunterTraps.Seen at(int id, int x, int z) {
		return new HunterTraps.Seen(id, x, z, 0, 1, 1);
	}

	static HunterTraps.Seen at(int id, int x, int z, int w, int l) {
		return new HunterTraps.Seen(id, x, z, 0, w, l);
	}

	static List<HunterTraps.Seen> of(HunterTraps.Seen... seen) {
		return new ArrayList<HunterTraps.Seen>(Arrays.asList(seen));
	}

	static final HunterTraps.Scene ALL = new HunterTraps.Scene() {
		public boolean contains(int x, int z, int level) {
			return true;
		}
	};

	static final HunterTraps.Scene NONE = new HunterTraps.Scene() {
		public boolean contains(int x, int z, int level) {
			return false;
		}
	};

	/** The engine's packCoord (CoordGrid.ts). */
	static int pack(int level, int x, int z) {
		return (z & 0x3FFF) | (x & 0x3FFF) << 14 | (level & 0x3) << 28;
	}

	static HunterTraps.Trap only(HunterTraps t) {
		List<HunterTraps.Trap> all = t.traps();
		return all.size() == 1 ? all.get(0) : null;
	}

	public static void main(String[] args) throws Exception {
		System.out.println("1. the trap states");
		table();
		System.out.println();
		System.out.println("2. which traps are yours, from the lay line");
		laying();
		System.out.println();
		System.out.println("3. a trap's life and its time");
		life();
		System.out.println();
		System.out.println("4. which traps are yours, from the varps");
		varps();
		System.out.println();
		System.out.println("5. what is drawn");
		drawn();
		System.out.println();
		System.out.println("6. the plugin");
		plugin();
		System.out.println();
		System.out.println("7. against the content");
		content();
		System.out.println();
		if (fails == 0) {
			System.out.println("ALL PASS" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		} else {
			System.out.println(fails + " FAILED");
		}
		System.exit(fails == 0 ? 0 : 1);
	}

	static void table() {
		check(HunterTraps.state(BOX_LAID) == HunterTraps.OPEN && HunterTraps.state(SNARE_LAID) == HunterTraps.OPEN
			&& HunterTraps.state(DEADFALL_SET) == HunterTraps.OPEN && HunterTraps.state(PIT_SPIKED) == HunterTraps.OPEN
			&& HunterTraps.state(NET_SWAMP_SET) == HunterTraps.OPEN && HunterTraps.state(16800) == HunterTraps.OPEN,
			"a laid box, snare, magic box and a set deadfall, pit and net trap are open");
		check(HunterTraps.state(BOX_COLLAPSED) == HunterTraps.EMPTY && HunterTraps.state(SNARE_COLLAPSED) == HunterTraps.EMPTY
			&& HunterTraps.state(15480) == HunterTraps.EMPTY && HunterTraps.state(16801) == HunterTraps.EMPTY
			&& HunterTraps.state(15763) == HunterTraps.EMPTY, "a collapsed trap, a failed magic box and an escaped net are empty");
		check(HunterTraps.state(BOX_SHAKING) == HunterTraps.FULL && HunterTraps.state(DEADFALL_WILD) == HunterTraps.FULL
			&& HunterTraps.state(15481) == HunterTraps.FULL && HunterTraps.state(NET_SWAMP_CAUGHT) == HunterTraps.FULL
			&& HunterTraps.state(16803) == HunterTraps.FULL && HunterTraps.state(15472) == HunterTraps.FULL,
			"a shaking box, a caught snare, a sprung deadfall or pit with an animal, a caught net and imp are full");
		check(HunterTraps.state(BOX_CATCHING) == HunterTraps.TRANSITION && HunterTraps.state(SNARE_SPRINGING) == HunterTraps.TRANSITION
			&& HunterTraps.state(16802) == HunterTraps.TRANSITION && HunterTraps.state(15759) == HunterTraps.TRANSITION,
			"catching, springing and escaping are the moment between");
		check(HunterTraps.state(BOULDER) == -1 && HunterTraps.state(15426) == -1 && HunterTraps.state(NET_NET) == -1
			&& HunterTraps.state(15767) == -1 && HunterTraps.state(15737) == -1,
			"the map's boulder, pit and young tree, the net loc and the stood-up tree are not trap states");
		boolean sorted = true;
		for (int i = 1; i < HunterTraps.IDS.length; i++) {
			sorted &= HunterTraps.IDS[i] > HunterTraps.IDS[i - 1];
		}
		check(sorted, "the scan's ids are sorted and each is there once");
		check(HunterTraps.IDS.length == 56, "56 trap states in all (found " + HunterTraps.IDS.length + ")");
		check(HunterTraps.layKind(BOX_LAID) == HunterTraps.ON_TILE && HunterTraps.layKind(SNARE_LAID) == HunterTraps.ON_TILE
			&& HunterTraps.layKind(16800) == HunterTraps.ON_TILE, "a box, snare or magic box is laid on the tile you knelt on");
		check(HunterTraps.layKind(DEADFALL_SET) == HunterTraps.BESIDE && HunterTraps.layKind(PIT_SPIKED) == HunterTraps.BESIDE
			&& HunterTraps.layKind(NET_SWAMP_SET) == HunterTraps.BESIDE, "a deadfall, pit or net trap is set beside it");
		check(HunterTraps.layKind(BOX_COLLAPSED) == 0 && HunterTraps.layKind(BOX_SHAKING) == 0,
			"nothing but an open state comes of a lay");
	}

	static void laying() {
		HunterTraps t = new HunterTraps();
		t.laid(X, Z, 0, 10);
		t.tick(11, of(), -1, -1, null, ALL);
		check(t.size() == 0, "nothing yours before the trap is there");
		t.tick(12, of(at(BOX_LAID, X, Z)), X, Z, null, ALL);
		HunterTraps.Trap box = only(t);
		check(box != null && box.x == X && box.z == Z && box.timed && box.start == 12,
			"a box trap on the tile you knelt on two ticks after the line is yours, timed from then");

		t = new HunterTraps();
		t.laid(X, Z, 0, 10);
		t.tick(12, of(at(BOX_LAID, X + 1, Z)), X + 1, Z - 1, null, ALL);
		check(t.size() == 0, "a box trap on the next tile is somebody else's");

		t = new HunterTraps();
		t.laid(X, Z, 0, 10);
		t.tick(12, of(at(SNARE_LAID, X + 1, Z)), X + 1, Z, null, ALL);
		check(t.size() == 1, "one where you stood last tick is yours too (RuneLite's lastTickLocalPlayerLocation)");

		t = new HunterTraps();
		t.tick(12, of(at(BOX_LAID, X, Z)), X, Z, null, ALL);
		check(t.size() == 0, "a box trap appearing under you with no lay line is not yours");

		t = new HunterTraps();
		t.laid(X, Z, 0, 10);
		t.tick(10 + HunterTraps.LAY_WINDOW + 1, of(at(BOX_LAID, X, Z)), X, Z, null, ALL);
		check(t.size() == 0, "a lay line long gone claims nothing");

		t = new HunterTraps();
		t.laid(X, Z, 0, 10);
		t.tick(12, of(at(BOX_LAID, X, Z)), X, Z, null, ALL);
		t.tick(13, of(at(BOX_LAID, X, Z), at(SNARE_LAID, X, Z + 1)), X, Z + 1, null, ALL);
		check(t.size() == 1, "one line claims one trap: a neighbour's snare a tick later is not yours");

		t = new HunterTraps();
		t.laid(X, Z, 0, 10);
		t.tick(12, of(at(BOX_LAID, X, Z)), X, Z, null, ALL);
		t.laid(X + 3, Z, 0, 20);
		t.tick(22, of(at(BOX_LAID, X, Z), at(BOX_LAID, X + 3, Z)), X + 3, Z, null, ALL);
		check(t.size() == 2, "a second lay line claims a second trap");

		t = new HunterTraps();
		t.laid(X, Z, 0, 10);
		t.tick(12, of(at(BOX_LAID, X, Z), at(BOULDER, X + 1, Z, 2, 1)), X, Z, null, ALL);
		check(t.size() == 1, "the map's boulder beside you is not a trap");
		t = new HunterTraps();
		t.laid(X, Z, 0, 10);
		t.tick(12, of(at(DEADFALL_SET, X + 1, Z, 2, 1)), X, Z, null, ALL);
		HunterTraps.Trap dead = only(t);
		check(dead != null && dead.x == X + 1 && dead.z == Z, "a deadfall set on the boulder beside you is yours, keyed on the boulder");
		t = new HunterTraps();
		t.laid(X, Z, 0, 10);
		t.tick(12, of(at(DEADFALL_SET, X - 2, Z, 2, 1)), X, Z, null, ALL);
		check(t.size() == 1, "its far tile can be the near one: a 2-wide boulder to the west, from its east end");
		t = new HunterTraps();
		t.laid(X, Z, 0, 10);
		t.tick(12, of(at(DEADFALL_SET, X + 3, Z, 2, 1)), X, Z, null, ALL);
		check(t.size() == 0, "a deadfall three tiles off is somebody else's");
		t = new HunterTraps();
		t.laid(X, Z, 0, 10);
		t.tick(12, of(at(NET_SWAMP_SET, X, Z + 1), at(NET_NET, X, Z)), X, Z, null, ALL);
		HunterTraps.Trap net = only(t);
		check(net != null && net.x == X && net.z == Z + 1, "a net trap is the young tree beside you, and the net loc under you is no second trap");
		t = new HunterTraps();
		t.laid(X, Z, 1, 10);
		t.tick(12, of(at(BOX_LAID, X, Z)), X, Z, null, ALL);
		check(t.size() == 0, "a lay on another floor claims nothing on this one");
	}

	static HunterTraps laidBox() {
		HunterTraps t = new HunterTraps();
		t.laid(X, Z, 0, 10);
		t.tick(12, of(at(BOX_LAID, X, Z)), X, Z, null, ALL);
		return t;
	}

	static void life() {
		HunterTraps t = laidBox();
		HunterTraps.Trap box = only(t);
		check(box.state == HunterTraps.OPEN && box.present, "a laid box trap is open");
		check(Math.abs(box.timeLeft(12) - 1.0) < 1e-9 && Math.abs(box.timeLeft(112) - 0.5) < 1e-9
			&& box.timeLeft(212) == 0.0, "it runs down over the content's 200 ticks: full, half at 100, none at 200");
		List<HunterTraps.Change> c = t.tick(150, of(at(BOX_CATCHING, X, Z)), X, Z, null, ALL);
		check(box.state == HunterTraps.TRANSITION && c.isEmpty(), "shutting on something is the moment between, and no notice");
		c = t.tick(152, of(at(BOX_SHAKING, X, Z)), X, Z, null, ALL);
		check(box.state == HunterTraps.FULL && box.start == 152, "shaking is full, and the 200 starts again (a fresh loc_change)");
		check(c.size() == 1 && c.get(0).to == HunterTraps.FULL, "and that change is one notice");
		c = t.tick(153, of(at(BOX_SHAKING, X, Z)), X, Z, null, ALL);
		check(c.isEmpty() && box.start == 152, "staying full is no change and no restart");
		c = t.tick(160, of(at(BOX_LAID, X, Z)), X, Z, null, ALL);
		check(box.state == HunterTraps.OPEN && box.start == 160 && c.isEmpty(), "Reset lays it again: open, from now");
		c = t.tick(170, of(at(BOX_COLLAPSED, X, Z)), X, Z, null, ALL);
		check(box.state == HunterTraps.EMPTY && c.size() == 1 && c.get(0).to == HunterTraps.EMPTY,
			"a box that sprang empty is empty, and says so");
		t.tick(171, of(), X, Z, null, ALL);
		check(t.size() == 0, "taken up, with its tile in view, it is gone");

		t = laidBox();
		t.tick(20, of(), X + 80, Z, null, NONE);
		check(t.size() == 1 && !only(t).present, "walked out of the scene it is kept, not drawn");
		t.tick(12 + HunterTraps.TRAP_TICKS * 2 + 1, of(), X + 80, Z, null, NONE);
		check(t.size() == 0, "and forgotten after twice its time (RuneLite's cull)");

		t = new HunterTraps();
		t.laid(X, Z, 0, 10);
		t.tick(12, of(at(SNARE_LAID, X, Z)), X, Z, null, ALL);
		c = t.tick(20, of(at(SNARE_SPRINGING, X, Z)), X, Z, null, ALL);
		c.addAll(t.tick(22, of(at(SNARE_COLLAPSED, X, Z)), X, Z, null, ALL));
		check(only(t).state == HunterTraps.EMPTY && c.size() == 1, "a snare springing empty then collapsed is one notice, empty");

		t = new HunterTraps();
		t.laid(X, Z, 0, 10);
		t.tick(12, of(at(NET_SWAMP_SET, X, Z + 1), at(NET_NET, X, Z)), X, Z, null, ALL);
		// Facing south: the sprung 1x2 is anchored on the NET's tile and covers the tree's
		// (hunter_nettrap.rs2:16); the tree becomes hunter_nettrap_tree_gone.
		c = t.tick(30, of(at(15767, X, Z + 1), at(NET_SWAMP_CAUGHT, X, Z, 1, 2)), X + 1, Z, null, ALL);
		HunterTraps.Trap net = only(t);
		check(net != null && net.state == HunterTraps.FULL && net.present, "a net trap sprung from the net's tile is still the tree's, and full");
		check(net != null && net.locX == X && net.locZ == Z && net.locLength == 2, "drawn over the middle of the 1x2 that holds it");

		t = new HunterTraps();
		t.laid(X, Z, 0, 10);
		t.tick(12, of(at(DEADFALL_SET, X + 1, Z, 2, 1)), X, Z, null, ALL);
		t.tick(40, of(at(BOULDER, X + 1, Z, 2, 1)), X, Z, null, ALL);
		check(t.size() == 0, "a deadfall whose boulder is back is gone, though a loc still stands there");
	}

	static void varps() {
		HunterTraps t = new HunterTraps();
		int[] none = { -1, -1, -1, -1, -1 };
		int[] one = { pack(0, X, Z), -1, -1, -1, -1 };
		t.tick(5, of(at(BOX_LAID, X, Z)), X, Z, one, ALL);
		HunterTraps.Trap box = only(t);
		check(box != null && !box.timed, "a trap the varps name at the first look has no start to count from");
		t.tick(9, of(at(BOX_SHAKING, X, Z)), X, Z, one, ALL);
		check(box.timed && box.start == 9, "...until it changes, which gives it one");

		t = new HunterTraps();
		t.tick(5, of(), X, Z, none, ALL);
		t.tick(6, of(at(BOX_LAID, X, Z)), X + 5, Z, one, ALL);
		box = only(t);
		check(box != null && box.timed && box.start == 6, "a tile the varps take while we watch is a trap laid now");
		t.tick(7, of(at(BOX_LAID, X, Z), at(BOX_LAID, X + 2, Z)), X, Z, one, ALL);
		check(t.size() == 1, "a trap no varp names is not yours, wherever you stood");
		t.laid(X + 2, Z, 0, 7);
		t.tick(9, of(at(BOX_LAID, X, Z), at(BOX_LAID, X + 2, Z)), X + 2, Z, one, ALL);
		check(t.size() == 1, "with the varps sent the lay line decides nothing");
		t.tick(10, of(), X, Z, one, ALL);
		check(t.size() == 1 && !only(t).present, "a trap whose loc has fallen over is kept until the server lets go of the varp");
		t.tick(11, of(), X, Z, none, ALL);
		check(t.size() == 0, "and gone when it does");

		int[] other = { pack(1, X, Z), -1, -1, -1, -1 };
		t = new HunterTraps();
		t.tick(5, of(at(BOX_LAID, X, Z)), X, Z, other, ALL);
		check(t.size() == 1 && !only(t).present, "a varp on another floor is not the trap on this one");

		check(HunterTraps.coordX(pack(2, 3000, 4000)) == 3000 && HunterTraps.coordZ(pack(2, 3000, 4000)) == 4000
			&& HunterTraps.coordLevel(pack(2, 3000, 4000)) == 2, "a coord varp unpacks the way the engine packs it");
	}

	static HunterPlugin colours() {
		HunterPlugin p = new HunterPlugin();
		return p;
	}

	static void drawn() {
		HunterPlugin p = colours();
		HunterTraps.Trap t = new HunterTraps.Trap(X, Z, 0, 100, true);
		HunterPlugin.Look l = p.look(t, 100);
		check(l.fill == 0xFFFF00 && l.border == 0xFFFF00 && l.progress == 1.0, "a just-laid trap is a full yellow pie");
		l = p.look(t, 200);
		check(l.fill == 0xFFFF00 && Math.abs(l.progress - 0.5) < 1e-9, "half way, half a pie");
		l = p.look(t, 100 + 151);
		check(l.fill == 0xFF0000 && l.border == 0xFFFF00, "under a quarter left an open trap fills red and keeps its yellow ring");
		l = p.look(t, 100 + 149);
		check(l.fill == 0xFFFF00, "just over a quarter it is still yellow");
		t.state = HunterTraps.FULL;
		l = p.look(t, 150);
		check(l.fill == 0x00FF00 && l.border == 0x00FF00 && Math.abs(l.progress - 0.75) < 1e-9, "a full trap is green, timed");
		t.state = HunterTraps.EMPTY;
		l = p.look(t, 150);
		check(l.fill == 0xFF0000 && l.border == 0xFF0000 && Math.abs(l.progress - 0.75) < 1e-9, "an empty trap is red, timed");
		t.state = HunterTraps.TRANSITION;
		l = p.look(t, 290);
		check(l.fill == 0xFFC800 && l.progress == 1.0, "a trap shutting is a whole orange circle");
		t.state = HunterTraps.OPEN;
		t.timed = false;
		l = p.look(t, 290);
		check(l.progress == 1.0 && l.fill == 0xFFFF00, "a trap with no start to count from is a whole circle in its colour");
		p.openColour = "00FFFF";
		t.timed = true;
		check(p.look(t, 100).fill == 0x00FFFF, "the open colour is the setting's");
		check(HunterPlugin.FILL_ALPHA == 102 && HunterPlugin.PIE_RADIUS == 12 && HunterPlugin.TIMER_LOW == 0.25,
			"RuneLite's pie: 25 across, filled at alpha / 2.5, low under a quarter");
		check(HunterPlugin.message(HunterTraps.FULL).equals("One of your traps has caught something.")
			&& HunterPlugin.message(HunterTraps.EMPTY).equals("Something got away from one of your traps."),
			"the notices say which");
	}

	static Client client;
	static PluginManager manager;

	static PluginManager.Entry entry(String key) {
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals(key)) {
				return e;
			}
		}
		return null;
	}

	static Plugin pluginOf(String key) throws Exception {
		Field f = PluginManager.Entry.class.getDeclaredField("plugin");
		f.setAccessible(true);
		return (Plugin) f.get(entry(key));
	}

	static void plugin() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed - run with xvfb-run");
			return;
		}
		client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		manager = new PluginManager(client, null, null, null);
		manager.reload();
		PluginManager.Entry e = entry("hunter");
		check(e != null && e.name.equals("Hunter"), "Hunter is its own row in the plugin list");
		check(e != null && !e.isEnabled(), "and starts switched off");
		Plugin p = pluginOf("hunter");
		PluginDescriptor d = p.getClass().getAnnotation(PluginDescriptor.class);
		check(d != null && d.apiLevel() == 17 && PluginApi.supports(17), "it asks for API level 17, which this client has");
		String[][] want = { { "hexColorOpenTrap", "FFFF00" }, { "hexColorFullTrap", "00FF00" },
			{ "hexColorEmptyTrap", "FF0000" }, { "hexColorTransTrap", "FFC800" }, { "trapNotify", "false" } };
		for (int i = 0; i < want.length; i++) {
			String got = null;
			for (PluginConfig.Item item : e.getConfig().getItems()) {
				if (item.key.equals(want[i][0])) {
					got = item.stringValue();
				}
			}
			check(want[i][1].equalsIgnoreCase(String.valueOf(got)), "setting " + want[i][0] + " defaults to RuneLite's " + want[i][1]);
		}

		for (PluginManager.Entry each : manager.getPlugins()) {
			manager.setEnabled(each, each.key.equals("hunter"));
		}
		manager.onClientTick(1);
		HunterPlugin hunter = (HunterPlugin) p;
		Field ctxField = Plugin.class.getDeclaredField("ctx");
		ctxField.setAccessible(true);
		PluginContext ctx = (PluginContext) ctxField.get(hunter);
		client.sceneBaseTileX = X - 52;
		client.sceneBaseTileZ = Z - 52;
		Client.localPlayer.routeTileX[0] = 52;
		Client.localPlayer.routeTileZ[0] = 52;

		manager.onChatMessage("Somebody", HunterPlugin.LAY_MESSAGE, 2);
		check(layTick(hunter.traps) == -1, "the words said in public chat lay nothing");
		manager.onChatMessage("", "@bla@" + HunterPlugin.LAY_MESSAGE, 0);
		check(layTick(hunter.traps) != -1 && layAt(hunter.traps)[0] == X && layAt(hunter.traps)[1] == Z,
			"the game's line marks the tile the server has you on");

		check(HunterPlugin.owned(ctx) == null, "with the varps not sent, ownership falls to the lay line");
		client.varpSent[HunterPlugin.TRAP_VARPS[0]] = true;
		client.varps[HunterPlugin.TRAP_VARPS[0]] = pack(0, X, Z);
		for (int i = 1; i < 5; i++) {
			client.varpSent[HunterPlugin.TRAP_VARPS[i]] = true;
			client.varps[HunterPlugin.TRAP_VARPS[i]] = -1;
		}
		int[] owned = HunterPlugin.owned(ctx);
		check(owned != null && owned.length == 5 && owned[0] == pack(0, X, Z) && owned[4] == -1,
			"sent, the five varps are read");
		check(HunterPlugin.TRAP_VARPS[0] == 1218 && HunterPlugin.TRAP_VARPS[4] == 1222, "hunter_trap1-5 are varps 1218-1222");
		client.ingame = false;
		manager.onClientTick(2);
		check(hunter.traps.size() == 0 && layTick(hunter.traps) == -1, "logging out forgets every trap");
	}

	static int layTick(HunterTraps t) throws Exception {
		Field f = HunterTraps.class.getDeclaredField("layTick");
		f.setAccessible(true);
		return f.getInt(t);
	}

	static int[] layAt(HunterTraps t) throws Exception {
		Field x = HunterTraps.class.getDeclaredField("layX");
		Field z = HunterTraps.class.getDeclaredField("layZ");
		x.setAccessible(true);
		z.setAccessible(true);
		return new int[] { x.getInt(t), z.getInt(t) };
	}

	static void content() {
		String root = System.getProperty("dp.root", ".");
		String named = System.getProperty("dp.content", "");
		java.io.File dir = named.length() > 0 ? new java.io.File(named)
			: new java.io.File(new java.io.File(root).getAbsoluteFile().getParentFile(), "DeathPlateau-Content");
		if (!dir.isDirectory()) {
			skip("no content repo beside this one, so the ids cannot be checked against it");
			return;
		}
		String pack = "\n" + file(dir, "pack/loc.pack");
		String traps = file(dir, "scripts/skill_hunter/scripts/hunter_traps.rs2");
		String nets = file(dir, "scripts/skill_hunter/scripts/hunter_nettrap.rs2");

		// Every state ~hunter_trap_type knows is a state here, and the same one by name.
		int at = traps.indexOf("[proc,hunter_trap_type]");
		int end = at < 0 ? -1 : traps.indexOf("return(null);", at);
		String body = at < 0 || end < 0 ? "" : traps.substring(at, end);
		int named_ = 0;
		boolean allKnown = true;
		StringBuilder missing = new StringBuilder();
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("return\\((hunter_[a-z_]+)\\)").matcher(body);
		while (m.find()) {
			named_++;
			int id = idOf(pack, m.group(1));
			if (id < 0 || HunterTraps.state(id) < 0) {
				allKnown = false;
				missing.append(' ').append(m.group(1));
			}
		}
		check(named_ >= 36 && allKnown, "every state ~hunter_trap_type names (" + named_ + ") is a trap state here" + missing);
		String[] colours = { "swamp", "orange", "red", "black" };
		boolean netsKnown = true;
		for (int i = 0; i < colours.length; i++) {
			netsKnown &= HunterTraps.state(idOf(pack, "hunter_nettrap_" + colours[i] + "_set")) == HunterTraps.OPEN
				&& HunterTraps.state(idOf(pack, "hunter_nettrap_" + colours[i] + "_catching")) == HunterTraps.TRANSITION
				&& HunterTraps.state(idOf(pack, "hunter_nettrap_" + colours[i] + "_caught")) == HunterTraps.FULL
				&& HunterTraps.state(idOf(pack, "hunter_nettrap_" + colours[i] + "_escaping")) == HunterTraps.TRANSITION
				&& HunterTraps.state(idOf(pack, "hunter_nettrap_" + colours[i] + "_escaped")) == HunterTraps.EMPTY;
		}
		check(netsKnown, "every net trap colour's five states, by name");
		check(HunterTraps.IDS.length == named_ + 20,
			"and nothing else: the ids are ~hunter_trap_type's plus the net traps' twenty");

		String[][] byName = { { "hunter_boxtrap_laid", "0" }, { "hunter_boxtrap_collapsed", "1" },
			{ "hunter_boxtrap_shaking_chinchompa", "2" }, { "hunter_boxtrap_catching_chinchompa", "3" },
			{ "hunter_snare_laid", "0" }, { "hunter_snare_springing", "3" }, { "hunter_snare_collapsed", "1" },
			{ "hunter_snare_caught_swift", "2" }, { "hunter_deadfall_set", "0" }, { "hunter_deadfall_collapsed", "1" },
			{ "hunter_deadfall_prickly", "2" }, { "hunter_pit_spiked", "0" }, { "hunter_pit_collapsed", "1" },
			{ "hunter_pit_kyatt", "2" }, { "hunter_magicbox_laid", "0" }, { "hunter_magicbox_failed", "1" },
			{ "hunter_magicbox_catching", "3" }, { "hunter_magicbox_caught", "2" } };
		boolean right = true;
		StringBuilder wrong = new StringBuilder();
		for (int i = 0; i < byName.length; i++) {
			if (HunterTraps.state(idOf(pack, byName[i][0])) != Integer.parseInt(byName[i][1])) {
				right = false;
				wrong.append(' ').append(byName[i][0]);
			}
		}
		check(right, "each kind's states by name are the right one of the four" + wrong);
		check(idOf(pack, "loc474_19205") == BOULDER && HunterTraps.state(BOULDER) == -1,
			"the deadfall's boulder is loc474_19205 and no trap");
		check(idOf(pack, "hunter_nettrap_net") == NET_NET && idOf(pack, "hunter_nettrap_tree_gone") == 15767,
			"the net loc and the stood-up tree are the two left out");

		String constant = file(dir, "scripts/skill_hunter/configs/hunter.constant");
		check(constant.indexOf("^hunter_trap_duration = " + HunterTraps.TRAP_TICKS + "\n") >= 0,
			"a trap lasts ^hunter_trap_duration, " + HunterTraps.TRAP_TICKS + " ticks");
		int lays = count(traps, "mes(\"" + HunterPlugin.LAY_MESSAGE + "\");\np_delay(2);");
		check(lays == 3 && count(nets, "mes(\"" + HunterPlugin.LAY_MESSAGE + "\");\np_delay(2);") == 1,
			"the lay line is the game's, before the two-tick wait, for boxes, snares, deadfalls, pits and nets");
		check(traps.indexOf("loc_add($at, $laid, 0, centrepiece_straight, ^hunter_trap_duration);") >= 0
			&& traps.indexOf("def_coord $at = coord;\ninv_del(inv, $trap, 1);") >= 0,
			"a box, snare or magic box is added on the tile the player stood on at the line");
		check(traps.indexOf("~hunter_trap_set($slot, $at);\n~hunter_trap_set_kind($slot, ^hunter_kind_deadfall);") >= 0
			&& traps.indexOf("def_coord $at = loc_coord;") >= 0, "a deadfall's varp holds the boulder's own coord");
		check(nets.indexOf("~hunter_trap_set($slot, $tree);") >= 0, "a net trap's varp holds the tree's coord");

		String varpPack = "\n" + file(dir, "pack/varp.pack");
		boolean ids = true;
		for (int i = 0; i < 5; i++) {
			ids &= varpPack.indexOf("\n" + HunterPlugin.TRAP_VARPS[i] + "=hunter_trap" + (i + 1) + "\n") >= 0;
		}
		check(ids, "hunter_trap1-5 are the varp ids the plugin reads");
		String varp = file(dir, "scripts/skill_hunter/configs/hunter_trap.varp");
		int v1 = varp.indexOf("[hunter_trap1]");
		check(v1 >= 0 && varp.indexOf("type=coord", v1) > v1, "they are coords");
		if (varp.indexOf("transmit=yes") < 0) {
			System.out.println("  note hunter_trap1-5 are not transmit=yes yet: the lay line decides whose a trap is");
		}
	}

	static int idOf(String pack, String name) {
		int at = pack.indexOf("=" + name + "\n");
		if (at < 0) {
			return -1;
		}
		int start = pack.lastIndexOf('\n', at) + 1;
		return Integer.parseInt(pack.substring(start, at));
	}

	static int count(String text, String what) {
		int n = 0;
		for (int at = text.indexOf(what); at >= 0; at = text.indexOf(what, at + 1)) {
			n++;
		}
		return n;
	}

	static String file(java.io.File dir, String rel) {
		try {
			byte[] bytes = java.nio.file.Files.readAllBytes(new java.io.File(dir, rel).toPath());
			return new String(bytes, "UTF-8").replace("\r\n", "\n");
		} catch (Throwable missing) {
			return "";
		}
	}
}
