/*
 * Headless test for the Blast furnace plugin.
 *
 * WHAT THIS GUARDS. The plugin's whole job is to say "load ore now" or "take your bars now", and a
 * colour the wrong way round says the opposite. So the dispenser's states are checked against the
 * content's own constants and multiloc, the varbits against the cache's names for them, the
 * Foreman's lines word for word, and the timer, the panel and the marks are run in a real Client:
 * his chat box read the way the server fills it, the box on the info box row, the marks over a scene
 * built by hand.
 */
package jagex2.client.plugin.builtin;

import java.util.List;
import java.util.Map;

import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.SceneLoc;
import jagex2.config.Component;

public class BlastFurnaceTest {

	static void check(boolean ok, String what) {
		ItemSlotTesting.check(ok, what);
	}

	static final String DIR = "scripts/minigames/game_blast_furnace/";

	public static void main(String[] args) throws Exception {
		System.out.println("1. the content's ids and lines");
		content();
		System.out.println();
		System.out.println("2. the colours and the notice");
		colours();
		System.out.println();
		System.out.println("3. in a client");
		inAClient();
		ItemSlotTesting.finish();
	}

	// ------------------------------------------------------------------ 1

	static void content() throws Exception {
		if (!ItemSlotTesting.haveContent()) {
			ItemSlotTesting.skip("no content repo, so the ids cannot be checked against it");
			return;
		}
		Map<String, Integer> locs = ItemSlotTesting.pack("loc.pack");
		check(Integer.valueOf(BlastFurnacePlugin.CONVEYOR_BELT).equals(locs.get("blast_furnace_conveyer_belt_clickable"))
			&& Integer.valueOf(BlastFurnacePlugin.BAR_DISPENSER).equals(locs.get("blast_furnace_dispenser")),
			"the belt and the dispenser are loc.pack's");
		String map = ItemSlotTesting.read("maps/m30_77.jm2");
		check(map.contains(": " + BlastFurnacePlugin.CONVEYOR_BELT + " 10") && map.contains(": " + BlastFurnacePlugin.BAR_DISPENSER + " 10"),
			"and both are placed in Keldagrim's m30_77, so there is something to mark");
		String rs2 = ItemSlotTesting.read(DIR + "scripts/blast_furnace.rs2");
		String constant = ItemSlotTesting.read(DIR + "configs/blast_furnace.constant");
		check(rs2.contains("[oploc1,blast_furnace_conveyer_belt_clickable] @bf_put_ore;") && rs2.contains("[oploc1,blast_furnace_dispenser] @bf_dispenser;"),
			"they are the belt you load and the dispenser you take from");
		String allLoc = ItemSlotTesting.read("scripts/_unpack/377/all.loc");
		check(allLoc.contains("[blast_furnace_dispenser]\nactive=yes\nwidth=2\nmultivar=blast_furnace_bars_hot\n"
			+ "multiloc=0,blast_furnace_ore_dispenser_empty\nmultiloc=1,blast_furnace_ore_dispenser_foranim\n"
			+ "multiloc=2,blast_furnace_ore_dispenser_full\nmultiloc=3,blast_furnace_ore_dispenser_cooled\n"),
			"the dispenser's four states are 0 empty, 1 pouring, 2 full, 3 cooled");
		check(constant.contains("^bf_bars_dispensing = " + BlastFurnacePlugin.DISPENSER_POURING + "\n")
			&& constant.contains("^bf_bars_hot = " + BlastFurnacePlugin.DISPENSER_HOT + "\n")
			&& constant.contains("^bf_bars_cooled = " + BlastFurnacePlugin.DISPENSER_COOLED + "\n"), "and the script's constants say the same");
		check(rs2.contains("if (inv_total(worn, ice_gloves) > 0) {\n        @bf_take_bars;"), "glowing bars can be taken in ice gloves");
		check(allLoc.contains("[blast_furnace_ore_dispenser_full]") && allLoc.contains("desc=" + BlastFurnacePlugin.HOT_NOTICE + "\n")
			&& allLoc.contains("desc=" + BlastFurnacePlugin.READY_NOTICE + "\n"), "the notices are the dispenser's own examine lines");

		Map<String, Integer> varbits = ItemSlotTesting.pack("varbit.pack");
		String[] names = { "copper_ore", "tin_ore", "iron_ore", "coal", "mithril_ore", "adamantite_ore", "runite_ore", "silver_ore",
			"gold_ore", "perfect_gold_ore", "bronze_bars", "iron_bars", "steel_bars", "mithril_bars", "adamantite_bars", "runite_bars",
			"silver_bars", "gold_bars", "perfect_gold_bars" };
		Map<String, Integer> objs = ItemSlotTesting.pack("obj.pack");
		boolean bits = BlastFurnacePlugin.ITEM_VARBIT.length == names.length && BlastFurnacePlugin.ITEM_OBJ.length == names.length
			&& BlastFurnacePlugin.ITEM_LABEL.length == names.length;
		StringBuilder wrong = new StringBuilder();
		for (int i = 0; bits && i < names.length; i++) {
			boolean ok = Integer.valueOf(BlastFurnacePlugin.ITEM_VARBIT[i]).equals(varbits.get("blast_furnace_" + names[i]));
			String obj = names[i].endsWith("_bars") ? names[i].substring(0, names[i].length() - 1) : names[i];
			ok &= Integer.valueOf(BlastFurnacePlugin.ITEM_OBJ[i]).equals(objs.get(obj));
			if (!ok) {
				bits = false;
				wrong.append(names[i]);
			}
		}
		check(bits, "each ore and bar's counter is its blast_furnace_* varbit and its picture its own obj" + (bits ? "" : " (" + wrong + ")"));
		check(Integer.valueOf(BlastFurnacePlugin.VARBIT_DISPENSER).equals(varbits.get("blast_furnace_bars_hot")), "the dispenser is blast_furnace_bars_hot");
		String allVarp = ItemSlotTesting.read("scripts/_unpack/377/all.varp");
		boolean sent = true;
		for (String v : new String[] { "blast_furnace_readings", "blast_furnace_1", "blast_furnace_2", "blast_furnace_3", "blast_furnace_4", "blast_furnace_5" }) {
			sent &= allVarp.contains("[" + v + "]\ntransmit=yes\n");
		}
		check(sent, "all six varps the machine lives in are transmit=yes, so the client is told");
		check(Integer.valueOf(BlastFurnacePlugin.ICE_GLOVES).equals(objs.get("ice_gloves")) && Integer.valueOf(BlastFurnacePlugin.COINS).equals(objs.get("coins")),
			"ice gloves and coins are obj.pack's");

		check(rs2.contains("~chatnpc(\"<p,happy>" + BlastFurnacePlugin.PAID_LINE + "\");"), "the Foreman's paid line is blast_furnace.rs2's");
		check(rs2.contains("mes(\"" + BlastFurnacePlugin.EXPIRED_LINE + "\");"), "and the time-up line");
		check(rs2.contains("queue(bf_paid, calc(^bf_fee_minutes * 100), 0);") && constant.contains("^bf_fee_minutes = 10\n")
			&& BlastFurnacePlugin.FEE_TICKS == 10 * 100, "the fee is a queue of ten minutes of ticks: 1000");
		check(constant.contains("^bf_free_level = " + BlastFurnacePlugin.FREE_LEVEL + "\n") && rs2.contains("if (stat(smithing) >= ^bf_free_level) {"),
			"no fee from 60 Smithing");
		check(ItemSlotTesting.read("scripts/_unpack/377/all.npc").contains("[blast_furnace_instructor]\nname=" + BlastFurnacePlugin.FOREMAN + "\n")
			&& rs2.contains("[opnpc1,blast_furnace_instructor] @bf_foreman_talk;"), "the Foreman is blast_furnace_instructor, \"" + BlastFurnacePlugin.FOREMAN + "\"");
		Map<String, Integer> ifs = ItemSlotTesting.pack("interface.pack");
		boolean chat = true;
		for (int i = 0; i < 4; i++) {
			int n = i + 1;
			chat &= Integer.valueOf(BlastFurnacePlugin.NPCCHAT[i]).equals(ifs.get("npcchat" + n))
				&& Integer.valueOf(BlastFurnacePlugin.NPCCHAT[i] + 2).equals(ifs.get("npcchat" + n + ":com_1"))
				&& Integer.valueOf(BlastFurnacePlugin.NPCCHAT[i] + 3).equals(ifs.get("npcchat" + n + ":com_2"))
				&& Integer.valueOf(BlastFurnacePlugin.NPCCHAT[i] + 2 + n).equals(ifs.get("npcchat" + n + ":com_" + (n + 1)));
		}
		String chatRs2 = ItemSlotTesting.read("scripts/interface_chat/scripts/chat.rs2");
		check(chat && chatRs2.contains("if_settext(npcchat1:com_1, $npc_name);") && chatRs2.contains("if_settext(npcchat4:com_5, split_get($page, 3));"),
			"npc chat is npcchat1..4: the name in com_1, the lines from com_2");
		java.io.File dir = new java.io.File(ItemSlotTesting.contentRepo(), DIR);
		boolean coffer = false;
		for (String sub : new String[] { "scripts", "configs" }) {
			java.io.File[] files = new java.io.File(dir, sub).listFiles();
			for (int i = 0; files != null && i < files.length; i++) {
				coffer |= ItemSlotTesting.read(DIR + sub + "/" + files[i].getName()).toLowerCase().contains("coffer");
			}
		}
		check(!coffer && !allVarp.contains("blast_furnace_coffer"), "there is no coffer in this Blast Furnace, so none is shown");
	}

	// ------------------------------------------------------------------ 2

	static void colours() {
		int red = BlastFurnacePlugin.RED, green = BlastFurnacePlugin.GREEN;
		check(BlastFurnacePlugin.beltColour(1) == red && BlastFurnacePlugin.beltColour(0) == green && BlastFurnacePlugin.beltColour(2) == green
			&& BlastFurnacePlugin.beltColour(3) == green, "the belt: red while bars pour, green otherwise");
		check(BlastFurnacePlugin.dispenserColour(0, true) == red && BlastFurnacePlugin.dispenserColour(1, true) == red,
			"the dispenser empty or pouring: red");
		check(BlastFurnacePlugin.dispenserColour(2, false) == red && BlastFurnacePlugin.dispenserColour(2, true) == green,
			"glowing: red, unless you wear ice gloves");
		check(BlastFurnacePlugin.dispenserColour(3, false) == green, "cooled: green");
		check(BlastFurnacePlugin.barsNotice(1, 2, false).equals(BlastFurnacePlugin.HOT_NOTICE), "bars out of the pot: \"" + BlastFurnacePlugin.HOT_NOTICE + "\"");
		check(BlastFurnacePlugin.barsNotice(0, 2, true).equals(BlastFurnacePlugin.READY_NOTICE), "with ice gloves on: \"" + BlastFurnacePlugin.READY_NOTICE + "\"");
		check(BlastFurnacePlugin.barsNotice(2, 3, false) == null, "cooling them yourself says nothing");
		check(BlastFurnacePlugin.barsNotice(-1, 3, false) == null, "nor does the first look after logging in");
		check(BlastFurnacePlugin.barsNotice(3, 0, false) == null && BlastFurnacePlugin.barsNotice(0, 1, false) == null,
			"nor taking them, nor the pour starting");
		BlastFurnacePlugin p = new BlastFurnacePlugin();
		check(!p.showConveyorBelt && !p.showBarDispenser && p.barsNotification, "RuneLite's defaults: both clickboxes off; the notice on");
		PluginDescriptor d = BlastFurnacePlugin.class.getAnnotation(PluginDescriptor.class);
		check(d != null && !d.enabledByDefault() && d.apiLevel() == 17, "the plugin starts switched off, at API 17");
	}

	// ------------------------------------------------------------------ 3

	/** The Foreman's chat box as ~chatnpc_page leaves it: npcchat1 with his name and one line. */
	static void foremanSays(String line) {
		int open = BlastFurnacePlugin.NPCCHAT[0];
		for (int id = open; id <= open + 4; id++) {
			Component com = new Component();
			com.id = id;
			Component.types[id] = com;
		}
		Component.types[open + 2].text = BlastFurnacePlugin.FOREMAN;
		Component.types[open + 3].text = line;
		ItemSlotTesting.client.chatInterfaceId = open;
	}

	static void inAClient() throws Exception {
		if (!ItemSlotTesting.setUp("blast-furnace")) {
			return;
		}
		check(ItemSlotTesting.entry("blast-furnace") != null, "the plugin is built in");
		BlastFurnacePlugin p = (BlastFurnacePlugin) ItemSlotTesting.plugin("blast-furnace");
		SceneTesting.build();
		ItemSlotTesting.objTable(new int[] { BlastFurnacePlugin.ICE_GLOVES, BlastFurnacePlugin.COINS });
		int smithing = 13;
		check("smithing".equals(jagex2.client.Stats.field1504[smithing]), "skill 13 is smithing in this client");
		ItemSlotTesting.client.skillBaseLevel[smithing] = 40;

		// The Foreman's ten minutes.
		ItemSlotTesting.manager.onGameTick();
		check(p.timer() == null, "no timer before paying");
		foremanSays("The furnace is not free.");
		ItemSlotTesting.manager.onGameTick();
		check(p.timer() == null, "nor while he asks for the money");
		foremanSays(BlastFurnacePlugin.PAID_LINE);
		ItemSlotTesting.manager.onGameTick();
		InfoBox box = p.timer();
		check(box != null && "Foreman Fee".equals(box.getName()) && box.getObjIcon() == BlastFurnacePlugin.COINS,
			"his paid line: a \"Foreman Fee\" box, with coins on it");
		check(box != null && "10:00".equals(box.getText()) && p.feeTicks == 999, "ten minutes on it, the tick it starts on already counted (" + (box == null ? "none" : box.getText()) + ")");
		for (int i = 0; i < 99; i++) {
			ItemSlotTesting.manager.onGameTick();
		}
		check(p.feeTicks == 900 && "9:00".equals(p.timer().getText()), "a hundred ticks with his line still open: 9:00, not started again (" + p.feeTicks + ")");
		ItemSlotTesting.client.chatInterfaceId = -1;
		ItemSlotTesting.manager.onGameTick();
		foremanSays(BlastFurnacePlugin.PAID_LINE);
		ItemSlotTesting.manager.onGameTick();
		check(p.feeTicks == BlastFurnacePlugin.FEE_TICKS - 1, "paying again starts it again, as the content's queue does");
		ItemSlotTesting.client.chatInterfaceId = -1;
		ItemSlotTesting.manager.onChatMessage("", BlastFurnacePlugin.EXPIRED_LINE, 0);
		check(p.timer() == null && p.feeTicks == 0, "\"Your time on the blast furnace has run out.\": the box goes");
		foremanSays(BlastFurnacePlugin.PAID_LINE);
		ItemSlotTesting.manager.onGameTick();
		for (int i = 0; i < BlastFurnacePlugin.FEE_TICKS; i++) {
			ItemSlotTesting.manager.onGameTick();
		}
		check(p.timer() == null, "and it goes by itself when the thousand ticks are up");
		ItemSlotTesting.client.chatInterfaceId = -1;
		ItemSlotTesting.manager.onGameTick();
		foremanSays(BlastFurnacePlugin.PAID_LINE);
		ItemSlotTesting.manager.onGameTick();
		ItemSlotTesting.manager.onChatMessage("Somebody", BlastFurnacePlugin.EXPIRED_LINE, 2);
		check(p.timer() != null, "a player typing the time-up line does not end it");
		ItemSlotTesting.client.ingame = false;
		ItemSlotTesting.manager.onClientTick(5);
		ItemSlotTesting.client.ingame = true;
		ItemSlotTesting.manager.onClientTick(6);
		check(p.timer() == null, "logging out ends it: the fee's queue is not saved with the player");
		ItemSlotTesting.client.chatInterfaceId = -1;
		ItemSlotTesting.manager.onGameTick();
		ItemSlotTesting.client.skillBaseLevel[smithing] = 60;
		foremanSays(BlastFurnacePlugin.PAID_LINE);
		ItemSlotTesting.manager.onGameTick();
		check(p.timer() == null, "at 60 Smithing there is no fee to time");
		ItemSlotTesting.client.skillBaseLevel[smithing] = 40;
		ItemSlotTesting.client.chatInterfaceId = -1;
		ItemSlotTesting.manager.onGameTick();
		Component.types[BlastFurnacePlugin.NPCCHAT[0] + 2].text = "Hans";
		ItemSlotTesting.client.chatInterfaceId = BlastFurnacePlugin.NPCCHAT[0];
		ItemSlotTesting.manager.onGameTick();
		check(p.timer() == null, "the same words from somebody else are not the Foreman's");
		ItemSlotTesting.client.chatInterfaceId = -1;

		// The machine: its varbits, the belt and the dispenser in the scene.
		int readings = 543;
		int bars1 = 545;
		int ores3 = 547;
		int ores5 = 549;
		SceneTesting.varbit(BlastFurnacePlugin.VARBIT_DISPENSER, readings, 8, 9);
		SceneTesting.varbit(942, bars1, 8, 15);   // iron bars
		SceneTesting.varbit(949, ores3, 0, 7);    // coal
		SceneTesting.varbit(951, ores3, 16, 23);  // iron ore
		SceneTesting.varbit(959, ores5, 16, 23);  // copper ore
		ItemSlotTesting.sendVarp(readings, 0);
		ItemSlotTesting.sendVarp(ores3, 26 | 13 << 16);
		ItemSlotTesting.sendVarp(ores5, 4 << 16);
		ItemSlotTesting.sendVarp(bars1, 0);
		List<int[]> in = p.contents();
		check(in.size() == 3 && in.get(0)[0] == 0 && in.get(0)[1] == 4 && in.get(1)[0] == 2 && in.get(1)[1] == 13 && in.get(2)[0] == 3 && in.get(2)[1] == 26,
			"what is in the machine, in RuneLite's order: 4 copper ore, 13 iron ore, 26 coal");
		SceneTesting.locType(BlastFurnacePlugin.CONVEYOR_BELT, 1, 1, -1, null);
		SceneTesting.locType(BlastFurnacePlugin.BAR_DISPENSER, 2, 1, -1, null);
		ItemSlotTesting.manager.onGameTick();
		check(!p.beltInView(), "no belt in the scene ...");
		int[] px = SceneTesting.frame();
		check(countRect(px, BlastFurnacePlugin.X, BlastFurnacePlugin.Y, 200, 44, 0xFFFF00) == 0, "... and so no panel, as RuneLite's");
		SceneTesting.putLoc(SceneLoc.LAYER_SCENERY, 52, 47, BlastFurnacePlugin.CONVEYOR_BELT, 0);
		SceneTesting.putLoc(SceneLoc.LAYER_SCENERY, 54, 50, BlastFurnacePlugin.BAR_DISPENSER, 0);
		ItemSlotTesting.manager.onGameTick();
		check(p.beltInView() && p.found().size() == 2, "the belt and the dispenser in view");
		px = SceneTesting.frame();
		check(countRect(px, BlastFurnacePlugin.X, BlastFurnacePlugin.Y, 260, 44, 0xFFFF00) > 10, "the panel shows the counts in the top left");
		check(SceneTesting.count(BlastFurnacePlugin.GREEN) == 0 && SceneTesting.count(BlastFurnacePlugin.RED) == 0, "the clickboxes are off by default");
		p.showConveyorBelt = true;
		p.showBarDispenser = true;
		SceneTesting.frame();
		check(SceneTesting.countNear(52, 47, 40, BlastFurnacePlugin.GREEN) > 10, "the belt on: green, nothing pouring");
		check(SceneTesting.countNear(55, 50, 50, BlastFurnacePlugin.RED) > 10, "the dispenser on: red, nothing to take");

		// Bars out of the pot.
		p.lastNotified = null;
		ItemSlotTesting.manager.onGameTick();
		ItemSlotTesting.sendVarp(readings, BlastFurnacePlugin.DISPENSER_POURING << 8);
		ItemSlotTesting.manager.onGameTick();
		SceneTesting.frame();
		check(SceneTesting.countNear(52, 47, 40, BlastFurnacePlugin.RED) > 10, "pouring: the belt goes red");
		ItemSlotTesting.sendVarp(readings, BlastFurnacePlugin.DISPENSER_HOT << 8 | 120);
		ItemSlotTesting.sendVarp(bars1, 13 << 8);
		ItemSlotTesting.manager.onGameTick();
		check(BlastFurnacePlugin.HOT_NOTICE.equals(p.lastNotified), "the bars out and glowing: the notice, in the dispenser's words");
		SceneTesting.frame();
		check(SceneTesting.countNear(55, 50, 50, BlastFurnacePlugin.RED) > 10, "glowing, no ice gloves: the dispenser stays red");
		ItemSlotTesting.fill(ItemSlotTesting.WORN, new int[] { -1, -1, -1, -1, -1, -1, -1, -1, -1, BlastFurnacePlugin.ICE_GLOVES }, null);
		SceneTesting.frame();
		check(SceneTesting.countNear(55, 50, 50, BlastFurnacePlugin.GREEN) > 10, "ice gloves on: green, take them");
		ItemSlotTesting.fill(ItemSlotTesting.WORN, new int[] { -1 }, null);
		p.lastNotified = null;
		ItemSlotTesting.sendVarp(readings, BlastFurnacePlugin.DISPENSER_COOLED << 8 | 120);
		ItemSlotTesting.manager.onGameTick();
		SceneTesting.frame();
		check(SceneTesting.countNear(55, 50, 50, BlastFurnacePlugin.GREEN) > 10 && p.lastNotified == null,
			"cooled with a bucket: green, and no second notice for what you did yourself");
		p.barsNotification = false;
		ItemSlotTesting.sendVarp(readings, 0);
		ItemSlotTesting.manager.onGameTick();
		ItemSlotTesting.sendVarp(readings, BlastFurnacePlugin.DISPENSER_HOT << 8);
		ItemSlotTesting.manager.onGameTick();
		check(p.lastNotified == null, "with the notice switched off: nothing");

		PluginManager.Entry entry = ItemSlotTesting.entry("blast-furnace");
		ItemSlotTesting.manager.setEnabled(entry, false);
		px = SceneTesting.frame();
		check(SceneTesting.count(BlastFurnacePlugin.GREEN) == 0 && SceneTesting.count(BlastFurnacePlugin.RED) == 0
			&& countRect(px, BlastFurnacePlugin.X, BlastFurnacePlugin.Y, 260, 44, 0xFFFF00) == 0, "the plugin off: nothing drawn");
	}

	static int countRect(int[] px, int x, int y, int w, int h, int rgb) {
		int n = 0;
		for (int yy = y; yy < y + h && yy < SceneTesting.H; yy++) {
			for (int xx = x; xx < x + w && xx < SceneTesting.W; xx++) {
				if ((px[yy * SceneTesting.W + xx] & 0xFFFFFF) == rgb) {
					n++;
				}
			}
		}
		return n;
	}
}
