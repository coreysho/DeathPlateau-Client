/*
 * Headless test for the Fossil Island plugins: Herbiboar, Drift Net, Sulliuscep run, Volcanic Mine,
 * Seaweed Spore Notifier and Underwater Agility - and the Farm patches page's rows for the island.
 *
 * WHAT THIS GUARDS. Every one of them is a list of this content's own numbers - loc, npc, varbit and
 * interface ids, and world tiles - with a small rule on top, and a wrong number draws nothing at all
 * and says nothing about it. So the rules are asked directly, each plugin is run on a real Client over
 * a scene built by hand, and every number is read back out of DeathPlateau-Content.
 *
 * THE CONTENT HALF WAITS FOR THE ISLAND. Content without it - no seaweed_spore or no drift_net in
 * pack/obj.pack - has nothing to check these against, and is skipped by name. The rest still runs.
 */
package jagex2.client.plugin.builtin;

import static jagex2.client.plugin.builtin.ItemSlotTesting.check;

import java.util.Map;

import jagex2.client.Client;
import jagex2.client.plugin.PluginApi;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.SceneLoc;
import jagex2.config.Component;
import jagex2.config.LocType;
import jagex2.dash3d.ClientObj;
import jagex2.datastruct.LinkList;

public class FossilIslandTest {

	public static void main(String[] args) throws Exception {
		System.out.println("1. Herbiboar's rules");
		herbiboar();
		System.out.println("2. Drift Net's rules");
		driftNet();
		System.out.println("3. Sulliuscep run's rules");
		sulliuscep();
		System.out.println("4. Volcanic Mine's clock");
		volcanicMine();
		System.out.println("5. Seaweed Spore Notifier's words, and notices in a queue");
		seaweed();
		System.out.println("6. Underwater Agility's sums");
		underwater();
		System.out.println("7. the plugins");
		descriptors();
		System.out.println("8. on a real client");
		inAClient();
		System.out.println("9. against the content");
		content();
		ItemSlotTesting.finish();
	}

	// ------------------------------------------------------------------ 1

	static void herbiboar() {
		int[] trail = new int[HerbiboarPlugin.TRAILS];
		int start = HerbiboarPlugin.START + 2;
		check(HerbiboarPlugin.kindOf(start, 0, 0, 0, 0, trail) == HerbiboarPlugin.KIND_START, "no hunt on: a starting rock is marked");
		check(HerbiboarPlugin.kindOf(start, 0, 0, 3, 30535, trail) == HerbiboarPlugin.NONE, "...and not once you are on a trail");
		int print = HerbiboarPlugin.TRACKS + 7 * HerbiboarPlugin.TRACKS_EACH + 1;
		check(HerbiboarPlugin.kindOf(print, 0, 0, 3, 30535, trail) == HerbiboarPlugin.NONE, "a trail you have not found is not marked");
		trail[7] = 2;
		check(HerbiboarPlugin.kindOf(print, 0, 0, 3, 30535, trail) == HerbiboarPlugin.NONE, "...nor one the server has laid and the game does not show");
		trail[7] = 3;
		check(HerbiboarPlugin.kindOf(print, 0, 0, 3, 30535, trail) == HerbiboarPlugin.KIND_TRAIL, "trail 8's prints, once they show");
		check(HerbiboarPlugin.kindOf(print + 2, 0, 0, 3, 30535, trail) == HerbiboarPlugin.NONE, "...and not trail 9's beside them");
		check(HerbiboarPlugin.kindOf(23922, 0, 0, 3, 30535, trail) == HerbiboarPlugin.KIND_OBJECT, "the thing to search is the one with the target's number");
		check(HerbiboarPlugin.kindOf(23923, 0, 0, 3, 30535, trail) == HerbiboarPlugin.NONE, "...and no other");
		check(HerbiboarPlugin.kindOf(HerbiboarPlugin.TUNNEL, 3702, 3808, 3, 30535, trail) == HerbiboarPlugin.NONE, "no tunnel while there is something to search");
		check(HerbiboarPlugin.kindOf(HerbiboarPlugin.TUNNEL, 3702, 3808, 3, 0, trail) == HerbiboarPlugin.KIND_TUNNEL, "at the trail's end, the tunnel at place 3");
		check(HerbiboarPlugin.kindOf(HerbiboarPlugin.TUNNEL, 3703, 3826, 3, 0, trail) == HerbiboarPlugin.NONE, "...and not the one at place 4");
		check(HerbiboarPlugin.kindOf(HerbiboarPlugin.TUNNEL, 3702, 3808, 0, 0, trail) == HerbiboarPlugin.NONE, "and none with no hunt on");
		HerbiboarPlugin p = new HerbiboarPlugin();
		check("00FFFF".equals(p.colourFor(HerbiboarPlugin.KIND_START)) && "FFFFFF".equals(p.colourFor(HerbiboarPlugin.KIND_TRAIL))
			&& "00FFFF".equals(p.colourFor(HerbiboarPlugin.KIND_OBJECT)) && "00FF00".equals(p.colourFor(HerbiboarPlugin.KIND_TUNNEL))
			&& !p.showClickboxes, "RuneLite's defaults: cyan rocks and objects, white prints, a green tunnel, tiles and not clickboxes");
		p.showStart = p.showTrail = p.showObject = p.showTunnel = false;
		check(p.colourFor(1) == null && p.colourFor(2) == null && p.colourFor(3) == null && p.colourFor(4) == null, "and a switch for each");
	}

	// ------------------------------------------------------------------ 2

	static void driftNet() {
		check(DriftNetPlugin.colourOf(0) == 0xFFFF00, "a net not set: yellow");
		check(DriftNetPlugin.colourOf(1) == 0x00FF00 && DriftNetPlugin.colourOf(2) == 0x00FF00, "set or catching: green");
		check(DriftNetPlugin.colourOf(3) == 0xFF0000, "full: red");
		check("7/10".equals(DriftNetPlugin.countText(2, 7)) && "0/10".equals(DriftNetPlugin.countText(1, 0)), "the count is out of ten");
		check("".equals(DriftNetPlugin.countText(0, 0)), "and there is none over a net that is not set");
		DriftNetPlugin p = new DriftNetPlugin();
		check(p.showNetStatus && p.highlightUntagged && p.tagAnnette && "FFFFFF".equals(p.countColour)
			&& "00FFFF".equals(p.untaggedColour) && "FF0000".equals(p.annetteColour), "RuneLite's defaults: all three on; white, cyan, red");
	}

	// ------------------------------------------------------------------ 3

	static void sulliuscep() {
		SulliuscepPlugin p = new SulliuscepPlugin();
		int s = SulliuscepPlugin.SULLIUSCEP_1;
		check("00FF00".equals(p.colourFor(s, 3683, 3758, 0, true)), "the first mushroom, while it is the one that is up");
		check(p.colourFor(s + 1, 3678, 3733, 0, true) == null, "...and not the second");
		check("00FF00".equals(p.colourFor(s + 5, 3678, 3806, 5, true)), "the last, when it is its turn");
		check("FF0000".equals(p.colourFor(SulliuscepPlugin.MUD_PIT, 3686, 3755, 0, false)), "the mud pit while it is empty");
		check(p.colourFor(SulliuscepPlugin.MUD_PIT, 3686, 3755, 0, true) == null, "...and not once it is filled");
		check("FF9600".equals(p.colourFor(SulliuscepPlugin.THICK_VINES, 3669, 3746, 0, true)), "All: a vine on the way to any of them");
		check(p.colourFor(SulliuscepPlugin.THICK_VINES, 3640, 3746, 0, true) == null, "a vine that is in nobody's way is left alone");
		check(p.colourFor(SulliuscepPlugin.VINES, 3669, 3746, 0, true) == null, "...and so is the wrong kind of vine on the right tile");
		p.obstacles = SulliuscepPlugin.NEXT;
		check(p.colourFor(SulliuscepPlugin.THICK_VINES, 3669, 3746, 0, true) == null
			&& "FF9600".equals(p.colourFor(SulliuscepPlugin.THICK_VINES, 3669, 3746, 2, true)), "Next: only the vines on the way to the one that is up");
		p.obstacles = SulliuscepPlugin.OFF;
		check(p.colourFor(SulliuscepPlugin.THICK_VINES, 3669, 3746, 2, true) == null, "None: none");
		SulliuscepPlugin fresh = new SulliuscepPlugin();
		check(SulliuscepPlugin.ALL.equals(fresh.obstacles) && fresh.showWarning, "the plugin's defaults: all the vines, and the warning on");
	}

	// ------------------------------------------------------------------ 4

	static NoticeQueue notices(Object plugin) throws Exception {
		java.lang.reflect.Field f = plugin.getClass().getDeclaredField("notices");
		f.setAccessible(true);
		return (NoticeQueue) f.get(plugin);
	}

	/** Everything the queue has to say, a line each. */
	static String drain(NoticeQueue queue) {
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < 40; i++) {
			String said = queue.next();
			if (said != null) {
				out.append(out.length() == 0 ? "" : "|").append(said);
			}
		}
		return out.toString();
	}

	static void volcanicMine() throws Exception {
		check(VolcanicMinePlugin.seconds("4:07") == 247 && VolcanicMinePlugin.seconds("10:00") == 600 && VolcanicMinePlugin.seconds("0:00") == 0,
			"the time on the screen in seconds: 4:07 is 247");
		check(VolcanicMinePlugin.seconds("") == -1 && VolcanicMinePlugin.seconds("0") == -1 && VolcanicMinePlugin.seconds("x:07") == -1
			&& VolcanicMinePlugin.seconds(null) == -1, "and anything else is no time");
		VolcanicMinePlugin p = new VolcanicMinePlugin();
		NoticeQueue said = notices(p);
		p.time(326);
		check(drain(said).length() == 0, "26 seconds before the vents shift: nothing");
		p.time(325);
		p.time(324);
		check("The vents will shift in 25 seconds!".equals(drain(said)), "25 seconds before: said, and once");
		p.time(41);
		check(drain(said).length() == 0, "41 seconds before the end: nothing");
		p.time(40);
		p.time(39);
		check("The volcano will erupt in 40 seconds!".equals(drain(said)), "40 seconds before: said, and once");
		p.time(-1);
		p.time(325);
		check("The vents will shift in 25 seconds!".equals(drain(said)), "the next game says it again");
		p.time(-1);
		p.time(300);
		check(drain(said).length() == 0, "the vents have shifted by 5:00, so a player who comes in then is not warned");
		p.ventWarningTime = 500;
		p.eruptionWarningTime = 1;
		p.time(-1);
		p.time(360);
		p.time(30);
		check("The vents will shift in 60 seconds!|The volcano will erupt in 30 seconds!".equals(drain(said)), "the times are held to the plugin's own 1 to 60 and 30 to 60");
		p.ventWarning = p.eruptionWarning = false;
		p.time(-1);
		p.time(330);
		p.time(20);
		check(drain(said).length() == 0, "and each can be switched off");
		VolcanicMinePlugin fresh = new VolcanicMinePlugin();
		check(fresh.ventWarning && fresh.ventWarningTime == 25 && fresh.eruptionWarning && fresh.eruptionWarningTime == 40
			&& fresh.platformWarning && !fresh.boulderMovement, "the plugin's defaults: 25 and 40 seconds, platforms on, boulders off");
	}

	// ------------------------------------------------------------------ 5

	static void seaweed() {
		check("1 seaweed spore has spawned!".equals(SeaweedSporePlugin.message(1)) && "3 seaweed spores have spawned!".equals(SeaweedSporePlugin.message(3)),
			"one spore has, three spores have");
		SeaweedSporePlugin p = new SeaweedSporePlugin();
		check(p.minQuantity == 1 && p.onlyUnderwater, "the plugin's defaults: one is enough, underwater only");
		NoticeQueue q = new NoticeQueue();
		q.add("a");
		q.add("b");
		check("a".equals(q.next()), "two notices on one tick: the first at once");
		check(q.next() == null && q.next() == null && "b".equals(q.next()), "the second three ticks on, past the second and a half the client holds back");
		check(NoticeQueue.GAP_TICKS * 600 > 1500, "three ticks is longer than that");
	}

	// ------------------------------------------------------------------ 6

	static void underwater() {
		UnderwaterAgilityPlugin p = new UnderwaterAgilityPlugin();
		p.breathe(80);
		check(p.oxygenTicks == 240, "80% is 240 ticks of oxygen");
		p.breathe(80);
		p.breathe(80);
		check(p.oxygenTicks == 238, "...running down between two readings");
		p.breathe(79);
		check(p.oxygenTicks == 237, "...and put right by the next");
		p.breathe(100);
		p.breathe(100);
		check(p.oxygenTicks == 300, "a full breath does not run down");
		p.aim(new int[] { 3751, 10267 });
		check(p.ticksRemaining == 100 && p.bubbleNearby, "a chest opens: a hundred ticks, and a bubble by this one");
		p.aim(new int[] { 3751, 10267 });
		check(p.ticksRemaining == 99, "...counting down while the arrow stays");
		p.aim(new int[] { 3700, 10267 });
		check(p.ticksRemaining == 100 && !p.bubbleNearby, "the arrow moves: a hundred again, and no bubble by that one");
		p.aim(null);
		check(p.ticksRemaining == 99, "no arrow does not stop the clock");
		check("1:00".equals(UnderwaterAgilityPlugin.clock(100)) && "0:30".equals(UnderwaterAgilityPlugin.clock(50)) && "0:01".equals(UnderwaterAgilityPlugin.clock(1)),
			"a hundred ticks is a minute on the box");
		check("80%".equals(UnderwaterAgilityPlugin.oxygenText("Percent", 80, 240)) && "240".equals(UnderwaterAgilityPlugin.oxygenText("Ticks", 80, 240))
			&& UnderwaterAgilityPlugin.oxygenText("Off", 80, 240) == null && UnderwaterAgilityPlugin.oxygenText("Percent", -1, 0) == null,
			"the oxygen over you: percent, ticks, off, and nothing out of the water");
		check(UnderwaterAgilityPlugin.oxygenColour(0) == 0xFF0000 && UnderwaterAgilityPlugin.oxygenColour(100) == 0x00FF00, "from red to green");
		check(FossilMarks.percent("87%") == 87 && FossilMarks.percent("100%") == 100 && FossilMarks.percent("") == -1 && FossilMarks.percent("87") == -1
			&& FossilMarks.percent("x%") == -1, "the panel's \"87%\" is 87, and anything else is no reading");
		p.distance = 12;
		p.tears = 10;
		p.firstTear = 1000;
		StringBuilder panel = new StringBuilder();
		for (String[] row : p.panelLines(1000 + 30 * 60000)) {
			panel.append(row[0]).append(row[1]).append(' ');
		}
		check("Ticks:99 Distance:12 Oxygen:300 Tears:20 / hr Elapsed:30:00 Bubble:No ".equals(panel.toString()), "the panel: ten tears in half an hour is 20 an hour (" + panel + ")");
		UnderwaterAgilityPlugin f = new UnderwaterAgilityPlugin();
		check("?".equals(f.panelLines(5).get(0)[1]) && "?".equals(f.panelLines(5).get(3)[1]), "with no chest seen yet the panel says ?");
		check("Off".equals(f.oxygenBar) && "Off".equals(f.obstaclesOverlay) && !f.currentOverlay && "Off".equals(f.bubbleOverlay)
			&& "Off".equals(f.chestClamOverlay) && "Off".equals(f.holeOverlay) && "Off".equals(f.pufferFishOverlay) && !f.chestClamTimer
			&& !f.chestClamLine && !f.holeLines && !f.linesPressKey && "Shift".equals(f.linesKey) && !f.hideOxygenWidget
			&& !f.informationPanelOverlay, "the plugin's defaults: everything off until asked for");
	}

	// ------------------------------------------------------------------ 7

	static void descriptors() {
		Class<?>[] types = { HerbiboarPlugin.class, DriftNetPlugin.class, SulliuscepPlugin.class, VolcanicMinePlugin.class,
			SeaweedSporePlugin.class, UnderwaterAgilityPlugin.class };
		String[] names = { "Herbiboar", "Drift Net", "Sulliuscep run", "Volcanic Mine", "Seaweed Spore Notifier", "Underwater Agility" };
		for (int i = 0; i < types.length; i++) {
			PluginDescriptor d = types[i].getAnnotation(PluginDescriptor.class);
			check(d != null && names[i].equals(d.name()) && !d.enabledByDefault() && PluginApi.supports(d.apiLevel()), names[i] + " has the real plugin's name, and starts switched off");
		}
		check(UnderwaterAgilityPlugin.class.getAnnotation(PluginDescriptor.class).apiLevel() == 31, "Underwater Agility asks for 31, where the arrow's tile is");
	}

	// ------------------------------------------------------------------ 8

	static Client client;

	/** A scene with this world tile at MID_X, MID_Z, in the middle of the view. */
	static void sceneAt(int worldX, int worldZ) {
		SceneTesting.build();
		LocType.field1612 = new int[40000];
		client.sceneBaseTileX = worldX - SceneTesting.MID_X;
		client.sceneBaseTileZ = worldZ - SceneTesting.MID_Z;
		client.objStacks = new LinkList[4][104][104];
		// Forty-five degrees down on the middle tile, far enough up for a dozen tiles round it.
		MarkersTesting.camera(300, 1500, 256, -1500);
		MarkersTesting.minimap();
		MarkersTesting.clearNpcs();
		client.hintType = 0;
		client.viewportOverlayInterfaceId = -1;
	}

	static final int AT = SceneTesting.MID_X;

	static void loc(int id, int width, int length, int x, int z) {
		SceneTesting.locType(id, width, length, -1, null);
		SceneTesting.putLoc(SceneLoc.LAYER_SCENERY, x, z, id, 0);
	}

	static int npc(int id, int x, int z) {
		MarkersTesting.nextNpcId = id;
		return MarkersTesting.npc("Npc " + id, x, z, false);
	}

	static void text(int id, String words) {
		Component com = new Component();
		com.id = id;
		com.text = words;
		Component.types[id] = com;
	}

	static void tick() {
		ItemSlotTesting.manager.onGameTick();
	}

	static int seen(int colour) {
		SceneTesting.frame();
		return SceneTesting.count(colour);
	}

	static int seenOnMap(int colour) {
		return MarkersTesting.count(MarkersTesting.minimapFrame(), colour);
	}

	/** Runs ticks until the plugin has nothing left to say, with the client's own limiter let go each time. */
	static String heard(int ticks) throws Exception {
		java.lang.reflect.Field limiter = PluginContext.class.getDeclaredField("lastNotify");
		limiter.setAccessible(true);
		java.util.Arrays.fill(client.messageText, null);
		for (int i = 0; i < ticks; i++) {
			limiter.setLong(SceneTesting.context(), 0L);
			tick();
		}
		StringBuilder out = new StringBuilder();
		for (int i = client.messageText.length - 1; i >= 0; i--) {
			if (client.messageText[i] != null) {
				out.append(out.length() == 0 ? "" : "|").append(client.messageText[i]);
			}
		}
		return out.toString();
	}

	static void inAClient() throws Exception {
		if (!ItemSlotTesting.setUp("herbiboar", "drift-net", "sulliuscep", "volcanicmine", "seaweedsporenotifier", "underwateragility")) {
			return;
		}
		client = ItemSlotTesting.client;
		MarkersTesting.client = client;
		MarkersTesting.manager = ItemSlotTesting.manager;
		Component.types = java.util.Arrays.copyOf(Component.types, 32000);
		Component.data = java.util.Arrays.copyOf(Component.data, 32000);
		ItemSlotTesting.objTable(new int[] { DriftNetPlugin.DRIFT_NET, SeaweedSporePlugin.SPORE, UnderwaterAgilityPlugin.TEAR });
		for (String key : new String[] { "herbiboar", "drift-net", "sulliuscep", "volcanicmine", "seaweedsporenotifier", "underwateragility" }) {
			check(ItemSlotTesting.entry(key) != null && ItemSlotTesting.entry(key).isEnabled(), key + " is built in and can be switched on");
		}
		herbiboarDrawn();
		driftNetDrawn();
		sulliuscepDrawn();
		volcanicMineRun();
		seaweedRun();
		underwaterDrawn();
		farmPage();
	}

	static void herbiboarDrawn() throws Exception {
		sceneAt(3700, 3877);
		for (int i = 0; i < HerbiboarPlugin.TRAILS; i++) {
			SceneTesting.varbit(HerbiboarPlugin.TRAIL_VARBIT + i, 3366 + i / 10, i % 10 * 3, i % 10 * 3 + 2);
		}
		loc(HerbiboarPlugin.START, 1, 1, AT - 3, AT - 3);
		loc(HerbiboarPlugin.TRACKS, 1, 1, AT - 3, AT + 2);
		loc(HerbiboarPlugin.SPOT_LOC[0], 1, 1, AT + 3, AT - 3);
		loc(HerbiboarPlugin.TUNNEL, 1, 1, AT, AT);
		ItemSlotTesting.sendVarp(HerbiboarPlugin.PLACE_VARP, 0);
		ItemSlotTesting.sendVarp(HerbiboarPlugin.TARGET_VARP, 0);
		ItemSlotTesting.sendVarp(3366, 0);
		tick();
		check(seen(0x00FFFF) > 20 && SceneTesting.countNear(AT - 3, AT - 3, 40, 0x00FFFF) > 20, "herbiboar: the starting rock is outlined in cyan");
		check(SceneTesting.count(0x00FF00) == 0 && SceneTesting.count(0xFFFFFF) == 0, "...and nothing else is");
		check(seenOnMap(0x00FFFF) > 0, "...with a dot on the minimap");
		ItemSlotTesting.sendVarp(HerbiboarPlugin.PLACE_VARP, 8);
		ItemSlotTesting.sendVarp(HerbiboarPlugin.TARGET_VARP, 30533);
		ItemSlotTesting.sendVarp(3366, 4);
		tick();
		check(seen(0xFFFFFF) > 20 && SceneTesting.countNear(AT - 3, AT - 3, 20, 0x00FFFF) == 0 && SceneTesting.countNear(AT + 3, AT - 3, 40, 0x00FFFF) > 20
			&& SceneTesting.count(0x00FF00) == 0, "on a trail: its prints in white, and the thing to search in cyan");
		ItemSlotTesting.sendVarp(HerbiboarPlugin.TARGET_VARP, 0);
		tick();
		check(seen(0x00FF00) > 20 && SceneTesting.count(0x00FFFF) == 0, "at its end: the tunnel in green, and nothing left to search");
		check(seenOnMap(0x00FF00) > 0, "...on the minimap too");
		client.sceneBaseTileX = 3200;
		tick();
		check(seen(0x00FF00) == 0 && SceneTesting.count(0xFFFFFF) == 0, "away from the forest nothing is drawn, the prints that were showing included");
	}

	static void driftNetDrawn() throws Exception {
		sceneAt(6400, 6400);
		for (int i = 0; i < 2; i++) {
			SceneTesting.varbit(DriftNetPlugin.STATE_VARBIT + i, 3591, i * 2, i * 2 + 1);
			SceneTesting.varbit(DriftNetPlugin.CAUGHT_VARBIT + i, 3591, 10 + i * 4, 13 + i * 4);
		}
		loc(DriftNetPlugin.NET_1, 5, 2, AT, AT);
		loc(DriftNetPlugin.NET_2, 5, 2, AT - 8, AT);
		loc(DriftNetPlugin.ANNETTE, 1, 1, AT + 2, AT - 5);
		npc(DriftNetPlugin.SHOAL, AT - 5, AT - 5);
		ItemSlotTesting.sendVarp(3591, 0);
		ItemSlotTesting.fill(ItemSlotTesting.BAG, new int[] { -1 }, new int[] { 0 });
		tick();
		check(seen(0xFFFF00) > 100, "drift net: two nets not set, in yellow");
		check(SceneTesting.countNear(AT - 5, AT - 5, 40, 0x00FFFF) > 20, "...the shoal nobody has chased, in cyan");
		check(SceneTesting.countNear(AT + 2, AT - 5, 40, 0xFF0000) > 20, "...and Annette in red, with no net in the pack");
		ItemSlotTesting.sendVarp(3591, 2 | 7 << 10 | 3 << 2 | 10 << 14);
		ItemSlotTesting.fill(ItemSlotTesting.BAG, new int[] { DriftNetPlugin.DRIFT_NET }, new int[] { 1 });
		MarkersTesting.clearNpcs();
		tick();
		check(seen(0x00FF00) > 50 && SceneTesting.count(0xFF0000) > 50 && SceneTesting.count(0xFFFF00) == 0 && SceneTesting.count(0xFFFFFF) > 10,
			"the first catching in green, the second full in red, with their counts");
		check(SceneTesting.countNear(AT + 2, AT - 5, 20, 0xFF0000) == 0 && SceneTesting.count(0x00FFFF) == 0, "no shoal to chase, and Annette left alone with a net in the pack");
		client.sceneBaseTileX = 3712;
		client.sceneBaseTileZ = 10240;
		tick();
		check(seen(0x00FF00) == 0, "not on the shared sea bed the chamber is made from");
	}

	static void sulliuscepDrawn() throws Exception {
		sceneAt(3683, 3758);
		SceneTesting.varbit(SulliuscepPlugin.ACTIVE_VARBIT, 3510, 0, 2);
		SceneTesting.varbit(SulliuscepPlugin.PIT_VARBIT, 3510, 3, 3);
		loc(SulliuscepPlugin.SULLIUSCEP_1, 2, 2, AT, AT);
		loc(SulliuscepPlugin.MUD_PIT, 3, 3, AT + 3, AT - 3);
		loc(SulliuscepPlugin.THICK_VINES, 2, 2, AT - 12, AT + 2);
		ItemSlotTesting.sendVarp(3510, 0);
		tick();
		check(seen(0x00FF00) > 20 && SceneTesting.count(0xFF9600) > 20, "sulliuscep run: the mushroom that is up in green, a vine in orange");
		check(SceneTesting.count(0xFF0000) > 20 && SceneTesting.count(0xFFFFFF) > 20, "the mud pit in red, and the warning in the corner");
		ItemSlotTesting.sendVarp(3510, 1 | 1 << 3);
		tick();
		check(seen(0x00FF00) == 0 && SceneTesting.count(0xFF0000) == 0 && SceneTesting.count(0xFFFFFF) == 0, "the next one up and the pit filled: none of the three");
	}

	static void volcanicMineRun() throws Exception {
		sceneAt(3800, 10180);
		VolcanicMinePlugin p = (VolcanicMinePlugin) ItemSlotTesting.plugin("volcanicmine");
		p.boulderMovement = true;
		client.viewportOverlayInterfaceId = VolcanicMinePlugin.OVERLAY;
		text(VolcanicMinePlugin.TIME_LABEL, "Wakes in:");
		text(VolcanicMinePlugin.TIME, "0:20");
		check("".equals(heard(3)), "volcanic mine: 20 seconds before a game starts is not 20 seconds before it erupts");
		text(VolcanicMinePlugin.TIME_LABEL, VolcanicMinePlugin.PLAYING);
		text(VolcanicMinePlugin.TIME, "0:39");
		npc(VolcanicMinePlugin.BREAKING[2], AT, AT);
		loc(VolcanicMinePlugin.PLATFORM_LAST, 1, 1, SceneTesting.context().worldToSceneX(SceneTesting.context().getTrueTileX()),
			SceneTesting.context().worldToSceneZ(SceneTesting.context().getTrueTileZ()));
		loc(VolcanicMinePlugin.PLATFORM_LAST, 1, 1, AT + 2, AT);
		check(("The volcano will erupt in 40 seconds!|" + VolcanicMinePlugin.PLATFORM_MESSAGE + "|" + VolcanicMinePlugin.BOULDER_MESSAGE).equals(heard(12)),
			"the eruption, the platform under you and the boulder, all on one tick: all three said, once each");
		sceneAt(3800, 10180);
		client.viewportOverlayInterfaceId = VolcanicMinePlugin.OVERLAY;
		loc(VolcanicMinePlugin.PLATFORM_LAST, 1, 1, AT + 2, AT);
		check("".equals(heard(6)), "a platform somewhere else says nothing");
	}

	static void spore(int count, int x, int z) {
		LinkList stack = new LinkList();
		ClientObj obj = new ClientObj();
		obj.field873 = SeaweedSporePlugin.SPORE;
		obj.field875 = count;
		stack.push(obj);
		client.objStacks[0][x][z] = stack;
	}

	static void seaweedRun() throws Exception {
		sceneAt(3732, 10275);
		SeaweedSporePlugin p = (SeaweedSporePlugin) ItemSlotTesting.plugin("seaweedsporenotifier");
		check("".equals(heard(2)), "seaweed: nothing on the sea bed, nothing said");
		spore(2, AT, AT);
		check("2 seaweed spores have spawned!".equals(heard(5)), "two spores: said, and once");
		spore(3, AT, AT);
		check("1 seaweed spore has spawned!".equals(heard(5)), "one more on the same tile: the one");
		p.minQuantity = 3;
		spore(2, AT + 1, AT);
		check("".equals(heard(5)), "fewer than the minimum: nothing");
		p.minQuantity = 1;
		sceneAt(3200, 3200);
		spore(1, AT, AT);
		check("".equals(heard(5)), "a spore dropped on dry land: nothing");
		p.onlyUnderwater = false;
		spore(1, AT + 1, AT);
		check("1 seaweed spore has spawned!".equals(heard(5)), "...unless it is told to listen everywhere");
		p.onlyUnderwater = true;
	}

	static void underwaterDrawn() throws Exception {
		sceneAt(3772, 10267);
		UnderwaterAgilityPlugin p = (UnderwaterAgilityPlugin) ItemSlotTesting.plugin("underwateragility");
		loc(UnderwaterAgilityPlugin.HOLES[0], 1, 1, AT, AT);
		loc(UnderwaterAgilityPlugin.OBSTACLES[1], 1, 1, AT - 4, AT);
		loc(UnderwaterAgilityPlugin.BUBBLES[0], 2, 2, AT - 4, AT - 5);
		loc(UnderwaterAgilityPlugin.CHESTS[1], 1, 1, AT + 3, AT - 4);
		loc(UnderwaterAgilityPlugin.CURRENTS[0], 2, 2, AT, AT - 4);
		client.viewportOverlayInterfaceId = FossilMarks.OXYGEN;
		text(FossilMarks.OXYGEN_AMOUNT, "50%");
		tick();
		int lit = 0;
		SceneTesting.frame();
		for (int i = 0; i < SceneTesting.pixels.length; i++) {
			lit += SceneTesting.pixels[i] != 0 ? 1 : 0;
		}
		check(lit == 0, "underwater agility: nothing at all until something is switched on (" + lit + " pixels)");
		p.holeOverlay = p.bubbleOverlay = p.chestClamOverlay = "Both";
		p.obstaclesOverlay = "Tile";
		check(seen(0xFFFF00) > 20 && SceneTesting.count(0x00FF00) > 20 && SceneTesting.count(0x00FFFF) > 20, "the hole in yellow, the obstacle in green, the bubble in cyan");
		check(seenOnMap(0xFFFF00) > 0 && seenOnMap(0x00FFFF) > 0 && seenOnMap(0xFF00FF) > 0 && seenOnMap(0x00FF00) == 0, "and the hole, the bubble and the chest on the minimap");
		SceneTesting.frame();
		int before = SceneTesting.count(0);
		p.currentOverlay = true;
		SceneTesting.frame();
		check(SceneTesting.count(0) < before - 50 && SceneTesting.count(0xFF0000) == 0, "a current is a wash with no line round it");
		p.holeOverlay = p.bubbleOverlay = p.chestClamOverlay = "Minimap";
		p.obstaclesOverlay = "Off";
		p.currentOverlay = false;
		check(seen(0xFFFF00) == 0 && SceneTesting.count(0x00FFFF) == 0, "Minimap draws nothing in the scene");
		p.holeOverlay = p.bubbleOverlay = p.chestClamOverlay = "Off";
		p.holeLines = true;
		check(seen(0x00FFFF) > 10, "a line along the sea bed from the hole to the one it leads to");
		p.linesPressKey = true;
		check(seen(0x00FFFF) == 0, "...only with the key held, when that is asked for");
		p.linesPressKey = p.holeLines = false;
		p.chestClamLine = p.chestClamTimer = p.informationPanelOverlay = true;
		client.hintType = 2;
		client.hintTileX = 3775;
		client.hintTileZ = 10263;
		int[] arrow = SceneTesting.context().getHintArrowTile();
		check(arrow != null && arrow[0] == 3775 && arrow[1] == 10263, "the arrow's tile, through the plugin API");
		tick();
		check(seen(0xFF00FF) > 10, "a line from you to the chest the arrow is over");
		check(p.ticksRemaining == 100 && p.distance == Math.max(Math.abs(3775 - SceneTesting.context().getWorldX()), Math.abs(10263 - SceneTesting.context().getWorldZ())),
			"with its hundred ticks and how far off it is");
		check(SceneTesting.count(0xFFFFFF) > 50, "and the panel in the corner");
		client.hintType = 1;
		check(SceneTesting.context().getHintArrowTile() == null, "an arrow over an npc is no tile");
		ItemSlotTesting.manager.onChatMessage("", UnderwaterAgilityPlugin.TEAR_LINE, 0);
		ItemSlotTesting.manager.onChatMessage("", "You find nothing.", 0);
		ItemSlotTesting.manager.onChatMessage("Somebody", UnderwaterAgilityPlugin.TEAR_LINE, 2);
		check(p.tears == 1, "one tear found, and nobody saying so in chat counts (" + p.tears + ")");
		int index = npc(UnderwaterAgilityPlugin.PUFFER, AT, AT);
		npc(1, AT + 1, AT);
		int[] fish = SceneTesting.context().findNpcs(new int[] { UnderwaterAgilityPlugin.PUFFER });
		check(fish.length == 1 && fish[0] == index, "a puffer fish by its type, through the plugin API: the one, by its own number");
		p.pufferFishOverlay = "Minimap";
		check(seenOnMap(0x0000FF) > 0, "and its dot on the minimap");
		p.hideOxygenWidget = true;
		tick();
		check(ItemSlotTesting.manager.isComponentHidden(FossilMarks.OXYGEN_PANEL) && ItemSlotTesting.manager.isComponentHidden(FossilMarks.OXYGEN_RED_PANEL),
			"the oxygen panel can be hidden");
		client.sceneBaseTileX = 3200;
		client.sceneBaseTileZ = 3200;
		tick();
		check(!ItemSlotTesting.manager.isComponentHidden(FossilMarks.OXYGEN_PANEL) && p.tears == 0 && p.ticksRemaining == -1, "out of the water it all goes, and the next swim starts again");
	}

	/** The Farm patches page: nothing new on a world without the island, and its rows and notice on one with it. */
	static void farmPage() throws Exception {
		sceneAt(3200, 3200);
		// No locs for the page to index: what it reads off those is FarmPatchesTest's.
		LocType.field1612 = new int[0];
		ItemSlotTesting.manager.setEnabled(ItemSlotTesting.entry("farm-patches"), true);
		FarmPatchesPlugin p = (FarmPatchesPlugin) ItemSlotTesting.plugin("farm-patches");
		tick();
		check(!p.hasFossilIsland() && p.rows().length == 0 && p.tabIcons().length == 8, "farm patches: a world without the island has the eight tabs it had");
		for (int i = 0; i < BirdHouses.SPACES; i++) {
			SceneTesting.varbit(BirdHouses.VARBIT[i], BirdHouses.VARP, i * 5, i * 5 + 4);
		}
		for (int i = 32; i < 37; i++) {
			SceneTesting.varbit(FarmPatchesPlugin.PATCH_VARBIT[i], 3400 + i, 0, 7);
		}
		check(p.hasFossilIsland() && p.tabIcons().length == 11, "with it, three more");
		p.onlyPlanted = true;
		p.birdHouseNotification = true;
		ItemSlotTesting.sendVarp(BirdHouses.VARP, 2 | 1 << 5);
		check("".equals(heard(1)) && p.rows().length == 2, "a seeded house and a built one: two rows, and the two bare spaces left out");
		check("Mushroom Meadow (North)".equals(p.label(0)) && "Done in 50m".equals(p.value(0)) && "Bird House".equals(p.detail(0)) && p.progress(0) == 0,
			"the seeded one first, with its fifty minutes (" + p.label(0) + ", " + p.value(0) + ")");
		ItemSlotTesting.sendVarp(BirdHouses.VARP, 3 | 1 << 5);
		check(BirdHouses.READY.equals(heard(3)), "full: said once, in RuneLite's words");
		check("Done".equals(p.value(0)) && p.progress(0) == 100, "and Done on the page");
		p.birdHouseNotification = false;
		ItemSlotTesting.sendVarp(BirdHouses.VARP, 2);
		heard(1);
		ItemSlotTesting.sendVarp(BirdHouses.VARP, 3);
		check("".equals(heard(2)), "with the notice off nothing is said");
	}

	// ------------------------------------------------------------------ 9

	static Map<String, Integer> locs;

	static void named(Map<String, Integer> pack, String name, int id) {
		check(Integer.valueOf(id).equals(pack.get(name)), name + " is " + pack.get(name) + " (the plugin says " + id + ")");
	}

	static final java.util.Set<String> placed = new java.util.HashSet<String>();
	static final java.util.Set<String> squares = new java.util.HashSet<String>();

	/** Whether the map has this loc on this world tile, on any level. */
	static boolean onMap(int id, int x, int z) throws Exception {
		String square = (x >> 6) + "_" + (z >> 6);
		if (squares.add(square)) {
			boolean inLocs = false;
			for (String line : ItemSlotTesting.read("maps/m" + square + ".jm2").split("\n")) {
				if (line.startsWith("====")) {
					inLocs = line.contains("LOC");
				} else if (inLocs && line.indexOf(':') > 0) {
					String[] at = line.substring(0, line.indexOf(':')).split(" ");
					String what = line.substring(line.indexOf(':') + 1).trim().split(" ")[0];
					placed.add(what + "@" + ((x & ~63) + Integer.parseInt(at[1])) + "," + ((z & ~63) + Integer.parseInt(at[2])));
				}
			}
		}
		return placed.contains(id + "@" + x + "," + z);
	}

	static final String DIR = "scripts/areas/area_fossil_island/";

	static void content() throws Exception {
		if (!ItemSlotTesting.haveContent()) {
			ItemSlotTesting.skip("no DeathPlateau-Content beside this repo, so the ids were not checked");
			return;
		}
		Map<String, Integer> objs = ItemSlotTesting.pack("obj.pack");
		if (!objs.containsKey("seaweed_spore") || !objs.containsKey("drift_net")) {
			ItemSlotTesting.skip("this content has no sea bed off Fossil Island yet, so the ids were not checked");
			return;
		}
		locs = ItemSlotTesting.pack("loc.pack");
		Map<String, Integer> npcs = ItemSlotTesting.pack("npc.pack");
		Map<String, Integer> varps = ItemSlotTesting.pack("varp.pack");
		Map<String, Integer> varbits = ItemSlotTesting.pack("varbit.pack");
		Map<String, Integer> ifs = ItemSlotTesting.pack("interface.pack");

		// Herbiboar.
		boolean ok = true;
		for (int i = 0; i < HerbiboarPlugin.TRAILS; i++) {
			ok &= Integer.valueOf(HerbiboarPlugin.TRAIL_VARBIT + i).equals(varbits.get("herbiboar_trail_" + (i + 1)));
		}
		check(ok, "herbiboar_trail_1 to _24 are the twenty-four varbits from " + HerbiboarPlugin.TRAIL_VARBIT);
		named(varps, "herbiboar_place", HerbiboarPlugin.PLACE_VARP);
		named(varps, "herbiboar_target", HerbiboarPlugin.TARGET_VARP);
		String island = ItemSlotTesting.read(DIR + "configs/fossil_island.varp");
		check(transmits(island, "herbiboar_place") && transmits(island, "herbiboar_target"), "both are sent to the client");
		String multi = ItemSlotTesting.read(DIR + "configs/fossil_island_multi.loc");
		ok = true;
		for (int i = 0; i < HerbiboarPlugin.TRAILS * 3; i++) {
			String block = null;
			for (Map.Entry<String, Integer> e : locs.entrySet()) {
				if (e.getValue().intValue() == HerbiboarPlugin.TRACKS + i) {
					block = block(multi, e.getKey());
				}
			}
			ok &= block != null && block.contains("multivar=herbiboar_trail_" + (i / 3 + 1) + "\n") && !block.contains("multiloc=2,")
				&& block.contains("multiloc=3,");
		}
		check(ok, "the prints are three to a trail, each on its own trail's varbit, and first show at 3");
		ok = true;
		for (int i = 0; i < HerbiboarPlugin.SPOT_LOC.length; i++) {
			ok &= Integer.valueOf(HerbiboarPlugin.SPOT_LOC[i]).equals(locs.get("herbiboar_spot_" + HerbiboarPlugin.SPOT_NUMBER[i]));
		}
		String herbi = ItemSlotTesting.read(DIR + "scripts/herbiboar.rs2");
		check(ok && SceneTesting.grep(herbi, "case herbiboar_spot_").size() == HerbiboarPlugin.SPOT_LOC.length, "every herbiboar_spot the script knows, by its number");
		for (int i = 1; i <= HerbiboarPlugin.STARTS; i++) {
			ok &= Integer.valueOf(HerbiboarPlugin.START + i - 1).equals(locs.get("herbiboar_start_" + i));
		}
		check(ok && !locs.containsKey("herbiboar_start_6"), "and every starting rock");
		named(locs, "herbiboar_tunnel", HerbiboarPlugin.TUNNEL);
		for (int[] t : HerbiboarPlugin.TUNNEL_AT) {
			String coord = "0_" + (t[1] >> 6) + "_" + (t[2] >> 6) + "_" + (t[1] & 63) + "_" + (t[2] & 63);
			ok &= herbi.contains("case " + t[0] + " : return(" + coord + ");") && onMap(HerbiboarPlugin.TUNNEL, t[1], t[2]);
		}
		check(ok, "the nine tunnels are where the script and the map have them");

		// Drift nets.
		named(locs, "drift_net_1", DriftNetPlugin.NET_1);
		named(locs, "drift_net_2", DriftNetPlugin.NET_2);
		named(locs, "annette_loc", DriftNetPlugin.ANNETTE);
		named(varbits, "drift_net_state_1", DriftNetPlugin.STATE_VARBIT);
		named(varbits, "drift_net_state_2", DriftNetPlugin.STATE_VARBIT + 1);
		named(varbits, "drift_net_caught_1", DriftNetPlugin.CAUGHT_VARBIT);
		named(varbits, "drift_net_caught_2", DriftNetPlugin.CAUGHT_VARBIT + 1);
		named(objs, "drift_net", DriftNetPlugin.DRIFT_NET);
		named(npcs, "fish_shoal", DriftNetPlugin.SHOAL);
		check(npcs.containsKey("fish_shoal_scared"), "a shoal you chase becomes another npc, so an unchased one is the type alone");
		String sea = ItemSlotTesting.read(DIR + "configs/fossil_sea.varp");
		String seaBits = ItemSlotTesting.read(DIR + "configs/fossil_sea.varbit");
		ok = true;
		for (String v : new String[] { "drift_net_state_1", "drift_net_state_2", "drift_net_caught_1", "drift_net_caught_2" }) {
			String block = block(seaBits, v);
			int at = block.indexOf("basevar=");
			ok &= at >= 0 && transmits(sea, block.substring(at + 8, block.indexOf('\n', at)));
		}
		check(ok, "the nets' states and counts are in varps the client is sent");
		String seaConstant = ItemSlotTesting.read(DIR + "configs/fossil_sea.constant");
		check(seaConstant.contains("^drift_net_holds = " + DriftNetPlugin.NET_HOLDS + "\n"), "a net holds ten");

		// Sulliusceps.
		named(varbits, "fossil_sulliuscep", SulliuscepPlugin.ACTIVE_VARBIT);
		named(varbits, "fossil_pit_filled", SulliuscepPlugin.PIT_VARBIT);
		named(locs, "fossil_vines", SulliuscepPlugin.VINES);
		named(locs, "fossil_thick_vine", SulliuscepPlugin.THICK_VINE);
		named(locs, "fossil_thick_vines", SulliuscepPlugin.THICK_VINES);
		named(locs, "fossil_mud_pit", SulliuscepPlugin.MUD_PIT);
		ok = true;
		for (int i = 0; i < 6; i++) {
			ok &= Integer.valueOf(SulliuscepPlugin.SULLIUSCEP_1 + i).equals(locs.get("fossil_sulliuscep_" + (i + 1)))
				&& onMap(SulliuscepPlugin.SULLIUSCEP_1 + i, SulliuscepPlugin.SULLIUSCEPS[i][0], SulliuscepPlugin.SULLIUSCEPS[i][1]);
		}
		check(ok, "the six sulliusceps stand where the plugin has them, in its order");
		for (int[] o : SulliuscepPlugin.OBSTACLES) {
			ok &= onMap(o[0], o[1], o[2]);
		}
		check(ok, "and so do its eight vines");

		// The Farm patches page.
		String[] patch = { "hardwood_patch_3", "hardwood_patch_1", "hardwood_patch_2", "seaweed_patch_1", "seaweed_patch_2" };
		String farmVarps = ItemSlotTesting.read("scripts/skill_farming/configs/farming_hardwood.varp")
			+ ItemSlotTesting.read("scripts/skill_farming/configs/farming_seaweed.varp");
		String farmState = ItemSlotTesting.read("scripts/skill_farming/scripts/farming_state.rs2");
		for (int i = 0; i < patch.length; i++) {
			named(varbits, "farming_" + patch[i], FarmPatchesPlugin.PATCH_VARBIT[32 + i]);
			String due = farmState.substring(farmState.indexOf("case ^farming_patch_" + patch[i] + " : return(%farming_due_") + 1);
			due = due.substring(due.indexOf('%') + 1, due.indexOf(')'));
			named(varps, due, FarmPatchesPlugin.dueVarp(32 + i));
			check(transmits(farmVarps, due), "...which is when " + patch[i] + " next grows, and is sent to the client");
		}
		String[] space = { "birdhouse_meadow_north", "birdhouse_meadow_south", "birdhouse_valley_north", "birdhouse_valley_south" };
		for (int i = 0; i < space.length; i++) {
			named(varbits, space[i], BirdHouses.VARBIT[i]);
		}
		named(varps, "birdhouse_state", BirdHouses.VARP);
		check(transmits(island, "birdhouse_state"), "the bird houses are sent to the client");
		String[] wood = { "", "oak_", "willow_", "teak_", "maple_", "mahogany_", "yew_", "magic_" };
		for (int i = 0; i < wood.length; i++) {
			named(objs, wood[i] + "bird_house", BirdHouses.HOUSE_OBJ[i]);
		}
		check(ItemSlotTesting.read(DIR + "configs/fossil_island.constant").contains("^birdhouse_minutes = " + BirdHouses.MINUTES + "\n"), "and take fifty minutes");

		// The mine.
		named(ifs, "vmine_overlay", VolcanicMinePlugin.OVERLAY);
		named(ifs, "vmine_overlay:time_label", VolcanicMinePlugin.TIME_LABEL);
		named(ifs, "vmine_overlay:time", VolcanicMinePlugin.TIME);
		named(locs, "vmine_platform_3", VolcanicMinePlugin.PLATFORM_LAST);
		check(!locs.containsKey("vmine_platform_4"), "which is a platform's last stage");
		for (int i = 0; i < 5; i++) {
			named(npcs, "vmine_break_" + (i + 1), VolcanicMinePlugin.BREAKING[i]);
		}
		String mine = ItemSlotTesting.read(DIR + "scripts/volcanic_mine.rs2");
		String mineConstant = ItemSlotTesting.read(DIR + "configs/volcanic_mine.constant");
		check(mine.contains("if_settext(vmine_overlay:time_label, \"" + VolcanicMinePlugin.PLAYING + "\");"), "the label while a game is on");
		check(mineConstant.contains("^vmine_ticks = 1000\n") && mineConstant.contains("^vmine_shift_ticks = 500\n")
			&& VolcanicMinePlugin.SHIFT_AT == 500 * 6 / 10, "the vents shift half way through ten minutes");

		// The sea bed.
		named(objs, "seaweed_spore", SeaweedSporePlugin.SPORE);
		named(objs, "mermaids_tear", UnderwaterAgilityPlugin.TEAR);
		named(npcs, "puffer_fish", UnderwaterAgilityPlugin.PUFFER);
		String[][] kinds = { { "fossil_sea_tunnel", "fossil_sea_crack", "fossil_sea_gap" },
			{ "osrsloc_30779", "osrsloc_30780", "osrsloc_30781", "osrsloc_30782", "fossil_current" },
			{ "fossil_air_bubble" }, { "fossil_sea_hole" }, { "fossil_clam_open", "fossil_sea_chest_open" } };
		int[][] ids = { UnderwaterAgilityPlugin.OBSTACLES, UnderwaterAgilityPlugin.CURRENTS, UnderwaterAgilityPlugin.BUBBLES,
			UnderwaterAgilityPlugin.HOLES, UnderwaterAgilityPlugin.CHESTS };
		for (int i = 0; i < kinds.length; i++) {
			for (int j = 0; j < kinds[i].length; j++) {
				named(locs, kinds[i][j], ids[i][j]);
			}
		}
		ok = true;
		for (int[] h : UnderwaterAgilityPlugin.HOLE_PAIRS) {
			ok &= onMap(UnderwaterAgilityPlugin.HOLES[0], h[0], h[1]) && onMap(UnderwaterAgilityPlugin.HOLES[0], h[2], h[3]);
		}
		check(ok, "the plugin's ten holes are all on this map");
		String chests = enums(DIR + "configs/", "fossil_sea_chests");
		for (int[] c : UnderwaterAgilityPlugin.BUBBLE_CHESTS) {
			String coord = "1_" + (c[0] >> 6) + "_" + (c[1] >> 6) + "_" + (c[0] & 63) + "_" + (c[1] & 63);
			if (!chests.contains("," + coord + "\n")) {
				ok = false;
				System.out.println("       no chest at " + coord);
			}
		}
		check(ok, "and its chests with a bubble beside them are all among this game's chests and clams");
		check(seaConstant.contains("^fossil_chest_ticks = " + UnderwaterAgilityPlugin.CHEST_TICKS + "\n"), "a chest stays open a hundred ticks");
		check(ItemSlotTesting.read(DIR + "configs/fossil_island.constant").contains("^fossil_oxygen_ticks = " + UnderwaterAgilityPlugin.OXYGEN_TICKS + "\n"),
			"a hundredth of your oxygen lasts three");
		check(ItemSlotTesting.read(DIR + "scripts/mermaids_domain.rs2").contains("mes(\"" + UnderwaterAgilityPlugin.TEAR_LINE + "\");"), "the line for finding a tear");
		named(ifs, "fossil_oxygen", FossilMarks.OXYGEN);
		named(ifs, "fossil_oxygen:amount", FossilMarks.OXYGEN_AMOUNT);
		named(ifs, "fossil_oxygen:panel", FossilMarks.OXYGEN_PANEL);
		named(ifs, "fossil_oxygen_red", FossilMarks.OXYGEN_RED);
		named(ifs, "fossil_oxygen_red:amount", FossilMarks.OXYGEN_RED_AMOUNT);
		named(ifs, "fossil_oxygen_red:panel", FossilMarks.OXYGEN_RED_PANEL);
		String air = ItemSlotTesting.read(DIR + "scripts/fossil_underwater.rs2");
		check(air.contains("if_settext(fossil_oxygen:amount, \"<tostring(%fossil_oxygen)>%\");")
			&& air.contains("if_settext(fossil_oxygen_red:amount, \"<tostring(%fossil_oxygen)>%\");"), "both say the same percentage");
	}

	/** A config's own lines, from its [name] to the next. */
	static String block(String text, String name) {
		int at = text.indexOf("[" + name + "]\n");
		if (at < 0) {
			return "";
		}
		int end = text.indexOf("\n[", at);
		return end < 0 ? text.substring(at) : text.substring(at, end + 1);
	}

	static boolean transmits(String varps, String name) {
		return block(varps, name).contains("transmit=yes\n");
	}

	/** An enum's own lines, from whichever file in the folder has it. */
	static String enums(String dir, String name) throws Exception {
		java.io.File[] files = new java.io.File(ItemSlotTesting.contentRepo(), dir).listFiles();
		for (int i = 0; files != null && i < files.length; i++) {
			if (files[i].getName().endsWith(".enum")) {
				String block = block(ItemSlotTesting.read(dir + files[i].getName()), name);
				if (block.length() > 0) {
					return block;
				}
			}
		}
		return "";
	}
}
