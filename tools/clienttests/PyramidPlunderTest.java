/*
 * Headless test for the Pyramid Plunder plugin.
 *
 * WHAT THIS GUARDS. The run is two transmitted varps, and every number in the plugin is a slice of
 * them or a loc id from the content: a varbit read one bit off shows room 3 as room 6, a child id
 * one off outlines the emptied urns rather than the full ones, and the clock is the half-minute count
 * times fifty ticks only if the count is caught the tick it goes down. Every one of those still
 * draws a tidy box. So the clock and the rules are driven by hand, the box through the real
 * PluginManager with the varbits laid out as the cache has them, and the ids, bits, messages and
 * coords are read back out of DeathPlateau-Content when it is beside this repo.
 */
package jagex2.client.plugin.builtin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginApi;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.PluginManager;
import jagex2.config.VarbitType;
import jagex2.dash3d.ClientPlayer;

public class PyramidPlunderTest {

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
		System.out.println("1. the clock");
		clock();
		System.out.println();
		System.out.println("2. the box");
		box();
		System.out.println();
		System.out.println("3. what is worth searching");
		containers();
		System.out.println();
		System.out.println("4. the doors and the spear traps");
		doorsAndTraps();
		System.out.println();
		System.out.println("5. through the plugin");
		plugin();
		System.out.println();
		System.out.println("6. against the content");
		content();
		System.out.println();
		if (fails == 0) {
			System.out.println("ALL PASS" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		} else {
			System.out.println(fails + " FAILED");
		}
		System.exit(fails == 0 ? 0 : 1);
	}

	static void clock() {
		PyramidPlunderPlugin.Clock c = new PyramidPlunderPlugin.Clock();
		c.update(90, 0, 0);
		check(c.end == -1 && c.ticksLeft(90) == 0, "outside the pyramid there is no clock");
		c.update(100, 1, 10);
		check(c.exact && c.ticksLeft(100) == 500, "the run starting (0 to 10) is five minutes, 500 ticks, to the tick");
		check(SkillingBox.clock(c.ticksLeft(100) * 600L).equals("5:00"), "which reads 5:00");
		c.update(101, 1, 10);
		check(c.ticksLeft(101) == 499, "a tick later, 499: it counts down by itself between half-minutes");
		check(SkillingBox.clock(c.ticksLeft(101) * 600L).equals("5:00"), "4:59.4 rounds up to 5:00");
		check(SkillingBox.clock(c.ticksLeft(102) * 600L).equals("4:59"), "and 4:58.8 to 4:59");
		c.update(150, 2, 9);
		check(c.ticksLeft(150) == 450, "the count going down to 9 puts it at 450 exactly, room or no room");
		c.update(152, 3, 9);
		check(c.ticksLeft(152) == 448, "a room change on its own moves nothing");
		c.update(600, 3, 0);
		check(c.end == -1 && c.ticksLeft(600) == 0, "at 0 the run is over");

		c = new PyramidPlunderPlugin.Clock();
		c.update(1000, 4, 6);
		check(!c.exact && c.ticksLeft(1000) == 300, "seen first mid-run, the count's upper bound: 6 is at most 300 ticks");
		c.update(1020, 4, 5);
		check(c.exact && c.ticksLeft(1020) == 250, "put right by the next half-minute");
		c.reset();
		check(c.last == -1 && c.end == -1, "reset forgets the count, so the next look is a first look");
	}

	static void box() {
		check(PyramidPlunderPlugin.textColour(50, 30) == 0xFFFFFF, "thirty seconds left is not under a 30-second warning");
		check(PyramidPlunderPlugin.textColour(49, 30) == 0xFF0000, "29.4 seconds is: red");
		check(PyramidPlunderPlugin.textColour(100, 60) == 0xFFFFFF && PyramidPlunderPlugin.textColour(99, 60) == 0xFF0000,
			"the warning is the setting's, in seconds");
		check(PyramidPlunderPlugin.tooltip(1).equals("Time remaining. Room: 1. Thieving level: 21"),
			"RuneLite's tooltip, room 1 at Thieving 21");
		check(PyramidPlunderPlugin.tooltip(8).equals("Time remaining. Room: 8. Thieving level: 91"), "room 8 at 91");
		check(PyramidPlunderPlugin.tooltip(5).endsWith("level: 61"), "room 5 at 61");
	}

	static void containers() {
		int urn = PyramidPlunderPlugin.URN_FIRST;
		check(PyramidPlunderPlugin.worthSearching(urn, 19153, 1, 1, 9, 9), "an untouched urn is worth searching");
		check(PyramidPlunderPlugin.worthSearching(urn + 14, 19160, 1, 1, 9, 9), "so is one checked and safe, of every look");
		check(!PyramidPlunderPlugin.worthSearching(urn, 19161, 1, 1, 9, 9), "one with a snake in it is not");
		check(!PyramidPlunderPlugin.worthSearching(urn, 19165, 1, 1, 9, 9), "nor an emptied one");
		check(!PyramidPlunderPlugin.worthSearching(urn, 19153, 4, 5, 9, 9), "and only from the room the setting says");
		check(PyramidPlunderPlugin.worthSearching(urn, 19153, 5, 5, 9, 9), "...that room included");
		check(!PyramidPlunderPlugin.worthSearching(urn, 19153, 8, 9, 9, 9), "RuneLite's 9 is never, there being eight rooms");
		check(PyramidPlunderPlugin.worthSearching(PyramidPlunderPlugin.CHEST, 19138, 3, 9, 3, 9)
			&& !PyramidPlunderPlugin.worthSearching(PyramidPlunderPlugin.CHEST, 19139, 3, 9, 3, 9),
			"the chest while it is shut, not once it is open");
		check(PyramidPlunderPlugin.worthSearching(PyramidPlunderPlugin.SARCOPHAGUS, 19147, 2, 9, 9, 2)
			&& PyramidPlunderPlugin.worthSearching(PyramidPlunderPlugin.SARCOPHAGUS, 19148, 2, 9, 9, 2)
			&& !PyramidPlunderPlugin.worthSearching(PyramidPlunderPlugin.SARCOPHAGUS, 19149, 2, 9, 9, 2),
			"the sarcophagus shut or opened (it still wants its Search), not emptied");
		check(!PyramidPlunderPlugin.worthSearching(PyramidPlunderPlugin.CHEST, 19138, 3, 9, 4, 1),
			"each has its own room setting");
		check(!PyramidPlunderPlugin.worthSearching(PyramidPlunderPlugin.DOOR_FIRST, 19140, 3, 1, 1, 1),
			"a door is no container");
	}

	static void doorsAndTraps() {
		int door = PyramidPlunderPlugin.DOOR_FIRST;
		check(PyramidPlunderPlugin.doorShown(door, 19140, 0, 1), "a locked tomb door is outlined");
		check(!PyramidPlunderPlugin.doorShown(door, 19141, 0, 1), "an open one is not");
		check(!PyramidPlunderPlugin.doorShown(door + 2, 19140, 4, 1) && PyramidPlunderPlugin.doorShown(door + 1, 19140, 4, 1),
			"a door already tried and found to lead nowhere is not, by its own bit");
		check(!PyramidPlunderPlugin.doorShown(door + 3, 19140, 0, 8), "no door in the last room, where nothing is beyond");
		check(PyramidPlunderPlugin.doorShown(door + 3, 19140, 0, 7), "...but room 7's are");
		check(PyramidPlunderPlugin.trapShown(1925, 4427, 1, 0) && PyramidPlunderPlugin.trapShown(1927, 4428, 1, 0),
			"room 1's spear trap locs are outlined while you are up to room 1");
		check(!PyramidPlunderPlugin.trapShown(1943, 4424, 1, 0) && PyramidPlunderPlugin.trapShown(1943, 4424, 2, 0),
			"room 2's only once you are up to room 2");
		check(!PyramidPlunderPlugin.trapShown(1925, 4427, 1, 1), "and not once you are through it");
		check(PyramidPlunderPlugin.trapShown(1943, 4424, 2, 1), "being through room 1's says nothing of room 2's");
		check(!PyramidPlunderPlugin.trapShown(1925, 4427, 0, 0), "outside a run, none");
		check(PyramidPlunderPlugin.inPyramid(1920, 4416) && PyramidPlunderPlugin.inPyramid(1983, 4479)
			&& !PyramidPlunderPlugin.inPyramid(3290, 2787) && !PyramidPlunderPlugin.inPyramid(1919, 4420),
			"the pyramid is the map square 30_69, and Sophanem outside is not in it");
		int[] ids = PyramidPlunderPlugin.ids();
		check(ids.length == 22, "a scan asks for fifteen urns, the chest, the sarcophagus, four doors and the trap");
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

	/** One varbit as the cache lays it out: plunder.varbit's bits of varp 1954. */
	static void varbit(int id, int lsb, int msb) {
		VarbitType v = new VarbitType();
		v.field1762 = PyramidPlunderPlugin.PLUNDER_VARP;
		v.field1763 = lsb;
		v.field1764 = msb;
		VarbitType.field1760[id] = v;
	}

	static void setPlunder(int room, int left) {
		client.varps[PyramidPlunderPlugin.PLUNDER_VARP] = room | left << 18;
	}

	@SuppressWarnings("unchecked")
	static List<InfoBox> boxes(Plugin p) throws Exception {
		Method m = Plugin.class.getDeclaredMethod("getInfoBoxes");
		m.setAccessible(true);
		return (List<InfoBox>) m.invoke(p);
	}

	static void plugin() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed - run with xvfb-run");
			return;
		}
		VarbitType.field1760 = new VarbitType[4000];
		varbit(PyramidPlunderPlugin.ROOM_VARBIT, 0, 3);
		varbit(PyramidPlunderPlugin.DOORS_TRIED_VARBIT, 11, 14);
		varbit(PyramidPlunderPlugin.TIME_LEFT_VARBIT, 18, 22);
		client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		manager = new PluginManager(client, null, null, null);
		manager.reload();
		PluginManager.Entry e = entry("pyramidplunder");
		check(e != null && e.name.equals("Pyramid Plunder") && !e.isEnabled(), "Pyramid Plunder is its own row, and starts off");
		Field f = PluginManager.Entry.class.getDeclaredField("plugin");
		f.setAccessible(true);
		PyramidPlunderPlugin p = (PyramidPlunderPlugin) f.get(e);
		PluginDescriptor d = p.getClass().getAnnotation(PluginDescriptor.class);
		check(d != null && d.apiLevel() == 17 && PluginApi.supports(17), "it asks for API level 17, which this client has");
		String[][] want = { { "showExactTimer", "true" }, { "timerLowWarning", "30" }, { "highlightDoors", "true" },
			{ "highlightDoorsColor", "00FF00" }, { "highlightSpeartraps", "true" }, { "highlightSpeartrapColor", "FFC800" },
			{ "highlightContainersColor", "FFFF00" }, { "highlightUrnsFloor", "9" }, { "highlightedChestFloor", "9" },
			{ "highlightedSarcophagusFloor", "9" } };
		for (int i = 0; i < want.length; i++) {
			String got = null;
			for (PluginConfig.Item item : e.getConfig().getItems()) {
				if (item.key.equals(want[i][0])) {
					got = item.stringValue();
				}
			}
			check(want[i][1].equalsIgnoreCase(String.valueOf(got)), want[i][0] + " is RuneLite's " + want[i][1]);
		}
		for (PluginManager.Entry each : manager.getPlugins()) {
			manager.setEnabled(each, each.key.equals("pyramidplunder"));
		}
		int t = 1;
		manager.onClientTick(t++);

		// In the pyramid, room 1, the run just started.
		client.sceneBaseTileX = 1926 - 52;
		client.sceneBaseTileZ = 4429 - 52;
		Client.localPlayer.field1157 = 52 * 128;
		Client.localPlayer.field1158 = 52 * 128;
		client.varpSent[PyramidPlunderPlugin.PLUNDER_VARP] = true;
		setPlunder(0, 0);
		manager.onGameTick();
		check(boxes(p).isEmpty(), "no run, no box");
		setPlunder(1, 10);
		manager.onGameTick();
		List<InfoBox> shown = boxes(p);
		check(shown.size() == 1 && shown.get(0).getText().equals("5:00"), "the run starts: a box reading 5:00");
		check(shown.size() == 1 && shown.get(0).getObjIcon() == PyramidPlunderPlugin.SCEPTRE, "with the sceptre on it");
		check(shown.size() == 1 && shown.get(0).getTooltip().equals("Time remaining. Room: 1. Thieving level: 21"),
			"its tooltip says the room and its level, read from the room varbit");
		check(shown.size() == 1 && shown.get(0).getTextColour() == 0xFFFFFF, "in white");
		for (int i = 0; i < 450; i++) {
			if (i == 49) {
				setPlunder(1, 9);
			}
			manager.onGameTick();
		}
		// 450 ticks after the start: the count has been 9 since tick 50, but the box counts on.
		check(boxes(p).get(0).getText().equals("0:30") && boxes(p).get(0).getTextColour() == 0xFFFFFF,
			"450 ticks in, 0:30 left and still white, though the count still says 9");
		manager.onGameTick();
		check(boxes(p).get(0).getTextColour() == 0xFF0000, "under thirty seconds: red");
		setPlunder(3, 1);
		manager.onGameTick();
		check(boxes(p).get(0).getTooltip().indexOf("Room: 3. Thieving level: 41") >= 0, "the room as it changes");

		Client.localPlayer.field1157 = (52 + 64) * 128;
		manager.onGameTick();
		check(boxes(p).isEmpty(), "out of the pyramid, the box goes");
		Client.localPlayer.field1157 = 52 * 128;
		manager.onGameTick();
		check(boxes(p).size() == 1, "back in, it is back");
		PluginConfig.Item exact = null;
		for (PluginConfig.Item item : e.getConfig().getItems()) {
			if (item.key.equals("showExactTimer")) {
				exact = item;
			}
		}
		e.getConfig().set(exact, "false");
		manager.onGameTick();
		check(boxes(p).isEmpty(), "Show exact timer off: no box");
		e.getConfig().set(exact, "true");
		client.varpSent[PyramidPlunderPlugin.PLUNDER_VARP] = false;
		manager.onGameTick();
		check(boxes(p).isEmpty(), "a server that does not send the varp shows nothing rather than guessing");
		client.varpSent[PyramidPlunderPlugin.PLUNDER_VARP] = true;
		setPlunder(0, 0);
		manager.onGameTick();
		check(boxes(p).isEmpty(), "the run over, the box goes");

		manager.onChatMessage("", PyramidPlunderPlugin.PASSED, 0);
		setPlunder(2, 8);
		manager.onChatMessage("Somebody", PyramidPlunderPlugin.PASSED, 2);
		check(p.passedRoom == 0, "the words in public chat get you past nothing");
		manager.onChatMessage("", PyramidPlunderPlugin.PASSED, 0);
		check(p.passedRoom == 2, "the game's line marks the room you got into");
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
		String game = "scripts/minigames/game_plunder/";
		String varp = file(dir, game + "configs/plunder.varp");
		check(varp.indexOf("[plunder_urns]\n") >= 0 && varp.indexOf("[plunder]\n") >= 0
			&& count(varp, "transmit=yes") == 2, "both varps are transmit=yes, so the client is told");
		String varpPack = "\n" + file(dir, "pack/varp.pack");
		check(varpPack.indexOf("\n" + PyramidPlunderPlugin.PLUNDER_VARP + "=plunder\n") >= 0, "plunder is varp 1954");

		String varbit = file(dir, game + "configs/plunder.varbit");
		check(varbit.indexOf("[plunder_room]\n// 0 = outside the pyramid, 1-8 = the room you are allowed to be in\nbasevar=plunder\nstartbit=0\nendbit=3\n") >= 0,
			"the room is bits 0-3 of plunder, 0 outside");
		check(varbit.indexOf("[plunder_doors_tried]\n// a four-bit mask of the wrong doors tried in this room\nbasevar=plunder\nstartbit=11\nendbit=14\n") >= 0,
			"the wrong doors tried are a mask in bits 11-14");
		check(varbit.indexOf("[plunder_time_left]\n// half-minutes remaining, 10 at the start of a run\nbasevar=plunder\nstartbit=18\nendbit=22\n") >= 0,
			"the half-minutes left are bits 18-22");
		String vbPack = "\n" + file(dir, "pack/varbit.pack");
		check(vbPack.indexOf("\n" + PyramidPlunderPlugin.ROOM_VARBIT + "=plunder_room\n") >= 0
			&& vbPack.indexOf("\n" + PyramidPlunderPlugin.DOORS_TRIED_VARBIT + "=plunder_doors_tried\n") >= 0
			&& vbPack.indexOf("\n" + PyramidPlunderPlugin.TIME_LEFT_VARBIT + "=plunder_time_left\n") >= 0,
			"and their varbit ids are the ones read");

		String script = file(dir, game + "scripts/plunder.rs2");
		check(script.indexOf("%plunder_room = 1;\n%plunder_time_left = 10;\n~plunder_reset_room;\n~plunder_roll_correct_door;\nsettimer(plunder_timer, "
			+ PyramidPlunderPlugin.HALF_MINUTE_TICKS + ");") >= 0, "a run starts at 10, with a timer every fifty ticks");
		check(script.indexOf("[timer,plunder_timer]") >= 0 && script.indexOf("%plunder_time_left = max(sub(%plunder_time_left, 1), 0);") >= 0,
			"which takes one off each time it fires");
		check(script.indexOf("mes(\"" + PyramidPlunderPlugin.PASSED + "\");\n~thieving_xp(^plunder_xp_trap);\np_telejump(~plunder_inside($room));") >= 0,
			"the spear trap's success line, right before you are put inside");
		check(script.indexOf("if (%plunder_room >= ^plunder_rooms) {\n    mes(\"This is the last chamber. There is nothing but rock beyond it.\");") >= 0,
			"the last room's doors go nowhere");

		String constant = file(dir, game + "configs/plunder.constant");
		check(constant.indexOf("^plunder_rooms = " + PyramidPlunderPlugin.ROOMS + "\n") >= 0, "eight rooms");
		boolean levels = true;
		for (int i = 0; i < 8; i++) {
			levels &= constant.indexOf("^plunder_level_" + (i + 1) + " = " + PyramidPlunderPlugin.ROOM_LEVEL[i] + "\n") >= 0;
		}
		check(levels, "each room's Thieving level is the content's");
		String[] letters = { "a", "b", "c", "d" };
		boolean traps = true;
		for (int r = 0; r < 8; r++) {
			for (int k = 0; k < 4; k++) {
				int x = PyramidPlunderPlugin.TRAPS[r][k * 2];
				int z = PyramidPlunderPlugin.TRAPS[r][k * 2 + 1];
				traps &= constant.indexOf("^plunder_trap_" + (r + 1) + letters[k] + " = 0_" + (x >> 6) + "_" + (z >> 6) + "_"
					+ (x & 63) + "_" + (z & 63) + "\n") >= 0;
			}
		}
		check(traps, "each room's four spear trap coords are ^plunder_trap_<room><a-d>");

		String loc = "\n" + file(dir, "pack/loc.pack");
		boolean urns = true;
		for (int i = 0; i < 15; i++) {
			urns &= loc.indexOf("\n" + (PyramidPlunderPlugin.URN_FIRST + i) + "=plunder_urn_" + (i + 1) + "\n") >= 0;
		}
		check(urns, "plunder_urn_1-15 are locs 19171-19185");
		check(loc.indexOf("\n19186=plunder_chest\n") >= 0 && loc.indexOf("\n19187=plunder_sarcophagus\n") >= 0
			&& loc.indexOf("\n19188=plunder_door_1\n") >= 0 && loc.indexOf("\n19191=plunder_door_4\n") >= 0
			&& loc.indexOf("\n19169=plunder_speartrap\n") >= 0, "the chest, the sarcophagus, the doors and the trap");
		String[] looks = { "a", "b", "c", "d" };
		boolean kids = true;
		for (int i = 0; i < 4; i++) {
			kids &= loc.indexOf("\n" + (19153 + i) + "=plunder_urn_" + looks[i] + "_fresh\n") >= 0
				&& loc.indexOf("\n" + (19157 + i) + "=plunder_urn_" + looks[i] + "_checked\n") >= 0
				&& loc.indexOf("\n" + (19161 + i) + "=plunder_urn_" + looks[i] + "_snake\n") >= 0;
		}
		check(kids, "19153-19160 are the urns fresh and checked, and 19161-19164 hold a snake");
		check(loc.indexOf("\n19138=plunder_chest_closed\n") >= 0 && loc.indexOf("\n19147=plunder_sarcophagus_closed\n") >= 0
			&& loc.indexOf("\n19148=plunder_sarcophagus_opened\n") >= 0 && loc.indexOf("\n19140=plunder_door_locked\n") >= 0,
			"the shut chest, the shut and opened sarcophagus, the locked door");
		String multi = file(dir, game + "configs/plunder_multi.loc");
		check(multi.indexOf("multivar=plunder_urn_1_state\nmultiloc=0,plunder_urn_a_fresh\nmultiloc=1,plunder_urn_a_checked\nmultiloc=2,plunder_urn_a_snake\nmultiloc=3,plunder_urn_a_empty\n") >= 0
			&& multi.indexOf("multivar=plunder_sarcophagus_state\nmultiloc=0,plunder_sarcophagus_closed\nmultiloc=1,plunder_sarcophagus_opened\nmultiloc=2,plunder_sarcophagus_empty\n") >= 0
			&& multi.indexOf("multivar=plunder_door_4_state\nmultiloc=0,plunder_door_locked\nmultiloc=1,plunder_door_open\n") >= 0,
			"the multilocs pick those children by the varbits, in that order");
		String obj = "\n" + file(dir, "pack/obj.pack");
		check(obj.indexOf("\n" + PyramidPlunderPlugin.SCEPTRE + "=pharaohs_sceptre\n") >= 0, "the box's picture is the pharaoh's sceptre");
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
