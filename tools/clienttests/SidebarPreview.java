// Renders the plugin sidebar to a png without starting the game, so what it looks like can be
// checked in review and in CI rather than only by launching the client and squinting at it.
// Driven by tools/clienttests/run_sidebarpreview.py.
package jagex2.client.plugin.ui;

import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;
import javax.swing.JFrame;

import jagex2.client.Client;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.ConfigList;
import lostcity.Theme;

public class SidebarPreview {

	/** A sample index on localhost: one installable plugin, one served over plain http. */
	/**
	 * A bag with four clue scrolls in it, and a player standing in Lumbridge to read them.
	 *
	 * ONE OF EACH SHAPE, because the four rows are the point of the picture: a sextant
	 * coordinate with a guardian behind it, a crate to search, an anagram with somebody's name
	 * hidden in it, and a challenge scroll with a sum. Picked by their own words rather than by
	 * obj id, so the content renumbering moves the picture rather than breaking it.
	 */
	private static void primeClues(Client client) {
		// The inventory is read off the interface component the server transmits it to, so the
		// preview builds that component by hand: 28 slots, each holding an obj id PLUS ONE.
		jagex2.config.Component.types = new jagex2.config.Component[3215];
		jagex2.config.Component.data = new byte[3215][];
		jagex2.config.Component inv = new jagex2.config.Component();
		inv.invSlotObjId = new int[28];
		inv.invSlotObjCount = new int[28];
		jagex2.config.Component.types[3214] = inv;

		int[] steps = {
			stepSaying("degrees"),                      // a sextant coordinate, and a guardian
			stepSaying("Duke of Lumbridge's bedroom"),  // a crate to search, at a known tile
			stepSaying("This anagram reveals"),         // somebody's name, scrambled
			stepSaying("What is 19 to the power of 3"), // a challenge scroll, with a sum
		};
		for (int i = 0; i < steps.length; i++) {
			if (steps[i] >= 0) {
				inv.invSlotObjId[i] = jagex2.client.plugin.builtin.ClueSteps.ID[steps[i]] + 1;
				inv.invSlotObjCount[i] = 1;
			}
		}

		// In Lumbridge, so the distances on the rows are a walk somebody could picture.
		client.currentLevel = 0;
		client.sceneBaseTileX = 3200 - 64;
		client.sceneBaseTileZ = 3200 - 64;
		Client.localPlayer = new jagex2.dash3d.ClientPlayer();
		Client.localPlayer.field1157 = 64 * 128;
		Client.localPlayer.field1158 = 64 * 128;
	}

	/** The first step in the table whose words contain this, or -1. */
	private static int stepSaying(String words) {
		for (int i = 0; i < jagex2.client.plugin.builtin.ClueSteps.count(); i++) {
			if (jagex2.client.plugin.builtin.ClueSteps.TEXT[i].indexOf(words) >= 0) {
				return i;
			}
		}
		return -1;
	}

	/** A player, some loot around them, and names and prices for it. */
	private static void primeLoot(Client client) {
		int base = 900;
		String[] names = { "Dragon bones", "Rune scimitar", "Coins", "Bones", "Shark" };
		int[] prices = { 2800, 15000, 1, 120, 900 };
		jagex2.config.ObjType.field818 = new jagex2.config.ObjType[10];
		for (int i = 0; i < 10; i++) {
			jagex2.config.ObjType type = new jagex2.config.ObjType();
			type.field845 = base + i;
			type.field811 = i < names.length ? names[i] : "Thing " + i;
			type.field827 = i < prices.length ? prices[i] : 1;
			type.field853 = i == 2;             // only the coins stack
			jagex2.config.ObjType.field818[i] = type;
		}
		client.currentLevel = 0;
		client.ingame = true;
		Client.localPlayer = new jagex2.dash3d.ClientPlayer();
		Client.localPlayer.field1157 = 64 * 128;
		Client.localPlayer.field1158 = 64 * 128;
		client.objStacks = new jagex2.datastruct.LinkList[4][104][104];
		// A few tiles at different distances, with different amounts on them.
		drop(client, 64, 64, base + 3, 1);          // bones, underfoot
		drop(client, 65, 66, base + 0, 2);          // dragon bones, two tiles off
		drop(client, 61, 64, base + 2, 15000);      // a coin pile, three tiles off
		drop(client, 68, 70, base + 1, 1);          // rune scimitar, six tiles off
		drop(client, 63, 65, base + 4, 3);          // sharks
	}

	private static void drop(Client client, int tileX, int tileZ, int id, int count) {
		jagex2.datastruct.LinkList stack = client.objStacks[0][tileX][tileZ];
		if (stack == null) {
			stack = new jagex2.datastruct.LinkList();
			client.objStacks[0][tileX][tileZ] = stack;
		}
		jagex2.dash3d.ClientObj obj = new jagex2.dash3d.ClientObj();
		obj.field873 = id;
		obj.field875 = count;
		stack.push(obj);
	}

	private static String startIndexServer() throws Exception {
		com.sun.net.httpserver.HttpServer server =
			com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
		final byte[] body = ("{\"plugins\":["
			+ "{\"id\":\"coordinates\",\"name\":\"Coordinates\",\"author\":\"Corey\","
			+ "\"version\":\"1.0\",\"description\":\"Shows your world position\","
			+ "\"url\":\"https://example.invalid/coordinates.jar\"},"
			+ "{\"id\":\"xptracker\",\"name\":\"XP tracker\",\"author\":\"Corey\","
			+ "\"version\":\"2.1\",\"description\":\"Session experience and xp per hour\","
			+ "\"url\":\"https://example.invalid/xptracker.jar\"},"
			+ "{\"id\":\"tilemarkers\",\"name\":\"Tile markers\",\"author\":\"Someone\","
			+ "\"version\":\"0.3\",\"description\":\"Mark tiles on the ground\","
			+ "\"url\":\"http://example.invalid/tiles.jar\"}"
			+ "]}").getBytes("UTF-8");
		server.createContext("/index.json", new com.sun.net.httpserver.HttpHandler() {

			public void handle(com.sun.net.httpserver.HttpExchange exchange) throws java.io.IOException {
				exchange.sendResponseHeaders(200, body.length);
				java.io.OutputStream out = exchange.getResponseBody();
				out.write(body);
				out.close();
			}
		});
		server.setExecutor(null);
		server.start();
		return "http://127.0.0.1:" + server.getAddress().getPort() + "/index.json";
	}

	/**
	 * Presses the Track button on the quest helper's row for a named quest.
	 *
	 * Through the panel snapshot, which is the same path the sidebar's own button takes, so the
	 * preview renders a state a player can actually reach rather than one a reflective poke made
	 * up. A name that is not in the list is a thrown error and not a blank page, because a page
	 * that quietly stayed on the picker would still render and still pass the colour check.
	 */
	private static void track(PluginManager manager, String questName) {
		for (PluginManager.PanelSnapshot panel : manager.snapshotPanels()) {
			if (!panel.entry.key.equals("questhelper")) {
				continue;
			}
			for (ConfigList.Row row : panel.rows) {
				if (questName.equals(row.label)) {
					panel.act(row.index);
					return;
				}
			}
		}
		throw new IllegalStateException("no row for " + questName + " on the quest helper's page");
	}

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		boolean config = args.length > 1 && args[1].equals("config");

		// A Client that is never started: the manager only reads fields off it, and nothing here
		// goes near the game loop, the cache or the network.
		Client client = new Client();
		PluginManager manager = new PluginManager(client, null, null, null);
		manager.reload();

		// The hub page is only worth a picture with plugins in it, so the preview serves a real
		// index over localhost and lets the hub fetch it for real - which also means this picture
		// is proof the fetch and the row layout work, not just that the panel draws.
		boolean hub = args.length > 1 && args[1].equals("hub");
		if (hub && System.getProperty("lostcity.pluginindex") == null) {
			// No index given, so serve a sample one locally. Passing -Dlostcity.pluginindex
			// points the preview at a real index instead, which is how the live one is checked.
			System.setProperty("lostcity.pluginindex", startIndexServer());
		}

		Sidebar sidebar = new Sidebar(manager);
		if (hub) {
			sidebar.openHub();
			Thread.sleep(1500);            // the fetch runs on the hub's own thread
			javax.swing.SwingUtilities.invokeAndWait(new Runnable() {

				public void run() {
					sidebar.openHub();     // redraw now the fetch has landed
				}
			});
		}
		// The Ground items plugin's rail page, which needs a scene to have anything in it: a
		// player standing somewhere, loot on the floor around them, and an ObjType cache primed
		// by hand so the ids have names and prices. Same fixture run_groundtest uses.
        if (args.length > 1 && args[1].equals("loot")) {
			primeLoot(client);
			for (PluginManager.Entry entry : manager.getPlugins()) {
				if (!entry.key.equals("ground-items")) {
					continue;
				}
				manager.setEnabled(entry, true);
				manager.onClientTick(0);
				Thread.sleep(250);
				if (!sidebar.openPanel(entry.key)) {
					throw new IllegalStateException("no rail tab for ground-items");
				}
				manager.onClientTick(0);
				Thread.sleep(250);
			}
		}
		// The Loot tracker's page, fed as the server feeds it: hidden loot lines through the
		// manager's own game-message path, so what is drawn is what a real kill would draw - two
		// black dragons grouped into one box, a casket, and a kill whose drop was split in two.
		if (args.length > 1 && args[1].equals("loottracker")) {
			primeLoot(client);
			// PluginContext looks an obj up only below the cache's count; with no cache that is
			// none, so the primed names and prices would never be reached. Every lookup here hits
			// the ten primed types, so nothing is ever read through these offsets.
			jagex2.config.ObjType.field824 = new int[1000];
			for (PluginManager.Entry entry : manager.getPlugins()) {
				if (!entry.key.equals("loot-tracker")) {
					continue;
				}
				manager.setEnabled(entry, true);
				manager.onClientTick(0);
				manager.onGameMessage("n|1|0|227|Black dragon|900,1;902,196;901,1:loot:");
				manager.onGameMessage("n|2|0|227|Black dragon|900,1;902,88:loot:");
				manager.onGameMessage("e|3|1|0|Clue scroll (hard)|901,1:loot:");
				manager.onGameMessage("e|3|0|0|Clue scroll (hard)|902,5000;904,4:loot:");
				manager.onGameMessage("n|4|0|2|Goblin|903,1;902,5:loot:");
				manager.onClientTick(0);
				Thread.sleep(250);
				if (!sidebar.openPanel(entry.key)) {
					throw new IllegalStateException("no rail tab for loot-tracker");
				}
				// The rail was read when the plugin started, before any loot had arrived. The
				// sidebar asks again every 600ms - on the game thread, so the ask only lands on
				// the next client tick, which a preview has to supply itself.
				for (int i = 0; i < 3; i++) {
					Thread.sleep(700);
					manager.onClientTick(0);
				}
				Thread.sleep(400);
			}
		}
		// The Hiscores page after a Lookup on somebody, which is a real request to the site in
		// LOSTCITY_SITE (a local dev server); without one the page shows the failure it would.
		if (args.length > 1 && args[1].equals("hiscores")) {
			client.ingame = true;
			Client.localPlayer = new jagex2.dash3d.ClientPlayer();
			for (PluginManager.Entry entry : manager.getPlugins()) {
				if (!entry.key.equals("hiscores")) {
					continue;
				}
				manager.setEnabled(entry, true);
				manager.onClientTick(0);
				manager.onPlayerMenuOption("Lookup", args.length > 2 ? args[2] : "Elite Sudam");
				Thread.sleep(3000);
				manager.onClientTick(0);
				Thread.sleep(250);
				if (!sidebar.openPanel(entry.key)) {
					throw new IllegalStateException("no rail tab for hiscores");
				}
				manager.onClientTick(0);
				Thread.sleep(700);
			}
		}
		// The Clue scroll page: four scrolls in one bag, which is the whole shape of it. Each
		// row is a scroll, with its words, where it wants the player and what is waiting there.
		if (args.length > 1 && args[1].equals("clue")) {
			primeClues(client);
			for (PluginManager.Entry entry : manager.getPlugins()) {
				if (!entry.key.equals("clue-scroll")) {
					continue;
				}
				manager.setEnabled(entry, true);
				manager.onClientTick(0);
				Thread.sleep(250);
				if (!sidebar.openPanel(entry.key)) {
					throw new IllegalStateException("no rail tab for clue-scroll");
				}
				manager.onClientTick(0);
				Thread.sleep(250);
			}
		}
		// The XP tracker's own page, off the rail: a total with a Reset button, then a row per
		// skill with its rate, its earnings and a bar for how far through the level it is. The
		// only consumer of the panel API, which is the point of showing it.
		if (args.length > 1 && args[1].equals("xppanel")) {
			for (PluginManager.Entry entry : manager.getPlugins()) {
				if (!entry.key.equals("xptracker")) {
					continue;
				}
				manager.setEnabled(entry, true);
				// Real levels and experience behind them, so the bars have something to be
				// partway along: without these every skill reads level 0 and draws no bar.
				client.skillBaseLevel[8] = 61;
				client.skillExperience[8] = 350_000;
				client.skillBaseLevel[14] = 55;
				client.skillExperience[14] = 180_300;
				client.skillBaseLevel[2] = 70;
				client.skillExperience[2] = 760_120;
				manager.onStatChanged(8, 61, 350_000, 1_250);     // woodcutting
				manager.onStatChanged(14, 55, 180_300, 420);      // mining
				manager.onStatChanged(2, 70, 760_120, 8_900);     // strength
				// The rail reads its panels on the game thread, so the queue has to be drained
				// before there is a tab to open - twice, because opening it reads them again.
				manager.onClientTick(0);
				Thread.sleep(250);
				// LOUD, because this is the whole claim: a plugin loaded out of a jar in the
				// plugins folder gets an icon on the rail. openPanel returns false when there
				// is no tab for it, and a preview that quietly rendered the plugin list instead
				// would have looked exactly like a pass.
				if (!sidebar.openPanel(entry.key)) {
					throw new IllegalStateException(
						"no rail tab for " + entry.key + ": a jar plugin's panel did not reach the rail");
				}
				manager.onClientTick(0);
				Thread.sleep(250);
			}
		}
		// The quest PICKER, which is the same page with nothing in progress: tracked() answers
		// null, so the list offers every quest with a Track button instead of one quest's steps.
		// Rendered separately because the two states share no rows, and the picker is the half a
		// player meets first.
		if (args.length > 1 && args[1].equals("questlist")) {
			for (PluginManager.Entry entry : manager.getPlugins()) {
				if (!entry.key.equals("questhelper")) {
					continue;
				}
				manager.setEnabled(entry, true);
				manager.onClientTick(0);
				Thread.sleep(250);
				if (!sidebar.openPanel(entry.key)) {
					throw new IllegalStateException("no rail tab for " + entry.key);
				}
				manager.onClientTick(0);
				Thread.sleep(250);
			}
		}

		// The Quest helper page: a plugin whose whole content comes from a data file in its own
		// jar, and whose rows depend on a VARP rather than on a skill or an inventory. So the
		// preview has to put the player part-way through a quest or the page correctly says
		// "no quest in progress" and the render proves nothing.
		//
		// varp 107 is prieststart, The Restless Ghost's own progress varp, and 2 is the leg after
		// Father Urhney hands the amulet over: six steps, and one item the player is NOT carrying,
		// which is what makes the need column worth looking at.
		//
		// AND THE QUEST IS PICKED, by pressing the row's own Track button through the panel
		// snapshot, because nothing is tracked until a player picks. Setting the field from here
		// would render a state the plugin cannot reach on its own; pressing the button is the
		// path a player takes, so a picker that stopped working would show up as a blank page.
		if (args.length > 1 && args[1].equals("questhelper")) {
			for (PluginManager.Entry entry : manager.getPlugins()) {
				if (!entry.key.equals("questhelper")) {
					continue;
				}
				if (client.varps != null && client.varps.length > 107) {
					client.varps[107] = 2;
				}
				manager.setEnabled(entry, true);
				manager.onClientTick(0);
				Thread.sleep(250);
				track(manager, "THE RESTLESS GHOST");
				if (!sidebar.openPanel(entry.key)) {
					throw new IllegalStateException(
						"no rail tab for " + entry.key + ": the quest helper's panel did not reach the rail");
				}
				manager.onClientTick(0);
				Thread.sleep(250);
			}
		}
		// The Anti-drag page: one @ConfigItem int and nothing else, which is the third shape a
		// config page comes in - a number the player types rather than a switch or a list.
		if (args.length > 1 && args[1].equals("antidrag")) {
			for (PluginManager.Entry entry : manager.getPlugins()) {
				if (entry.key.equals("anti-drag")) {
					manager.setEnabled(entry, true);
					sidebar.showConfig(entry);
					manager.onClientTick(0);
					Thread.sleep(300);
				}
			}
		}
		// The Ground items page: two config lists and no @ConfigItem at all, which is the other
		// shape a config page comes in - settings that cycle rather than switch, and a list of
		// the player's own rules with a remove button on each.
		if (args.length > 1 && args[1].equals("ground")) {
			for (PluginManager.Entry entry : manager.getPlugins()) {
				if (!entry.key.equals("ground-items")) {
					continue;
				}
				manager.setEnabled(entry, true);
				jagex2.client.GroundItemPrefs.clear();
				jagex2.client.GroundItemPrefs.set("Dragon bones", jagex2.client.GroundItemPrefs.HIGHLIGHT);
				jagex2.client.GroundItemPrefs.set("Rune scimitar", jagex2.client.GroundItemPrefs.HIGHLIGHT);
				jagex2.client.GroundItemPrefs.set("Bones", jagex2.client.GroundItemPrefs.HIDE);
				jagex2.client.GroundItemPrefs.set("Ashes", jagex2.client.GroundItemPrefs.HIDE);
				sidebar.showConfig(entry);
				manager.onClientTick(0);
				Thread.sleep(300);
			}
		}
		// XP Tracker round: the built-in XP Tracker's page after a session of four skills.
		if (args.length > 1 && args[1].equals("xptracker")) {
			xpTrackerSession(client, manager, sidebar);
		}
		// The Fairy rings page, with a ring's dial open on AIP and "ar" typed in the search: the
		// rows the search leaves, each with its Dial button. The dial and the search are set
		// through the plugin's own update and search, the two things a tick and the box call.
		if (args.length > 1 && args[1].equals("fairyrings")) {
			client.ingame = true;
			Client.localPlayer = new jagex2.dash3d.ClientPlayer();
			for (PluginManager.Entry entry : manager.getPlugins()) {
				if (!entry.key.equals("fairy-rings")) {
					continue;
				}
				manager.setEnabled(entry, true);
				java.lang.reflect.Field f = PluginManager.Entry.class.getDeclaredField("plugin");
				f.setAccessible(true);
				Object plugin = f.get(entry);
				java.lang.reflect.Method update = plugin.getClass().getDeclaredMethod("update",
					boolean.class, String.class, String.class, String.class);
				update.setAccessible(true);
				update.invoke(plugin, true, "A", "I", "P");
				java.lang.reflect.Method search = plugin.getClass().getDeclaredMethod("search", String.class);
				search.setAccessible(true);
				search.invoke(plugin, "ar");
				manager.onClientTick(0);
				Thread.sleep(250);
				if (!sidebar.openPanel(entry.key)) {
					throw new IllegalStateException("no rail tab for fairy-rings");
				}
				manager.onClientTick(0);
				Thread.sleep(700);
			}
		}
		// Shooting Stars: a size 7 star 42% through its layer at the Karamja jungle mine, seen by a
		// player with Mining 65, so the page says what they lack - the feed packed as the content
		// packs it (shooting_stars.varp).
		if (args.length > 1 && args[1].equals("shootingstars")) {
			client.ingame = true;
			Client.localPlayer = new jagex2.dash3d.ClientPlayer();
			client.varps[3000] = 8 + 7 * 32 + 42 * 512;
			client.varpSent[3000] = true;
			for (int skill = 0; skill < jagex2.client.Stats.field1504.length; skill++) {
				if ("mining".equalsIgnoreCase(jagex2.client.Stats.field1504[skill])) {
					client.skillLevel[skill] = 65;
				}
			}
			for (PluginManager.Entry entry : manager.getPlugins()) {
				if (!entry.key.equals("shooting-stars")) {
					continue;
				}
				manager.setEnabled(entry, true);
				manager.onClientTick(0);
				Thread.sleep(250);
				if (!sidebar.openPanel(entry.key)) {
					throw new IllegalStateException("no rail tab for shooting-stars");
				}
				manager.onClientTick(0);
				Thread.sleep(700);
			}
		}
		// Screenshot and Chat commands: settings pages, one a long list of switches with the
		// folder's row under them, the other a short one.
		if (args.length > 1 && (args[1].equals("screenshot") || args[1].equals("chatcommands"))) {
			String key = args[1].equals("screenshot") ? "screenshot" : "chat-commands";
			for (PluginManager.Entry entry : manager.getPlugins()) {
				if (entry.key.equals(key)) {
					manager.setEnabled(entry, true);
					sidebar.showConfig(entry);
					manager.onClientTick(0);
					Thread.sleep(300);
				}
			}
		}
		// Key Remapping: the longest settings page of the keys round, four key boxes, twelve
		// F-key boxes and their descriptions.
		if (args.length > 1 && args[1].equals("keyremapping")) {
			for (PluginManager.Entry entry : manager.getPlugins()) {
				if (entry.key.equals("key-remapping")) {
					manager.setEnabled(entry, true);
					sidebar.showConfig(entry);
					manager.onClientTick(0);
					Thread.sleep(300);
				}
			}
		}
		// Notes round: the Notes page with a note in its box, put there the way typing puts it (the
		// page hands the plugin its text), and Friend Notes' settings page.
		if (args.length > 1 && args[1].equals("notes")) {
			for (PluginManager.Entry entry : manager.getPlugins()) {
				if (!entry.key.equals("notes")) {
					continue;
				}
				manager.setEnabled(entry, true);
				manager.onClientTick(0);
				for (PluginManager.PanelSnapshot page : manager.snapshotPanels()) {
					if (page.entry.key.equals("notes")) {
						page.typeText("Today\n\t- 99 Woodcutting: magic logs at the Gnome Stronghold\n"
							+ "\t- Buy 100 sharks, sell the whip\n\nBarrows\n\tDharok's helm still missing."
							+ " Spade, rune pouch and prayer potions before going down. A long line wraps at the"
							+ " edge of the box rather than running off it.");
					}
				}
				manager.onClientTick(0);
				Thread.sleep(250);
				if (!sidebar.openPanel(entry.key)) {
					throw new IllegalStateException("no rail tab for notes");
				}
				manager.onClientTick(0);
				Thread.sleep(700);
			}
		}
		if (args.length > 1 && args[1].equals("friendnotes")) {
			for (PluginManager.Entry entry : manager.getPlugins()) {
				if (entry.key.equals("friend-notes")) {
					manager.setEnabled(entry, true);
					sidebar.showConfig(entry);
					manager.onClientTick(0);
					Thread.sleep(300);
				}
			}
		}
		if (config) {
			if (manager.getPlugins().isEmpty()) {
				throw new IllegalStateException("no plugins to show a config page for");
			}
			// The config page is only reachable for a plugin with settings, which is the point of
			// the preview: show the page a cog actually opens.
			// The XP tracker: settings AND a config list, which is the page worth a picture.
			PluginManager.Entry chosen = null;
			for (PluginManager.Entry entry : manager.getPlugins()) {
				if (entry.key.equals("xptracker")) {
					chosen = entry;
				} else if (chosen == null && !entry.getConfig().getItems().isEmpty()) {
					chosen = entry;
				}
			}
			if (chosen != null) {
				// Running, so its list exists: a stopped plugin has registered nothing.
				manager.setEnabled(chosen, true);
				// Some experience, through the real event path, so the list has rows to draw.
				manager.onStatChanged(8, 61, 350_000, 1_250);     // woodcutting
				manager.onStatChanged(14, 55, 180_300, 420);      // mining
				manager.onStatChanged(2, 70, 760_120, 8_900);     // strength
				sidebar.showConfig(chosen);
				// The lists are read on the game thread, so the queue has to be drained before
				// the page has anything to draw.
				manager.onClientTick(0);
				Thread.sleep(300);
				javax.swing.SwingUtilities.invokeAndWait(new Runnable() {

					public void run() {
					}
				});
			}
		}

		// Laid out inside a real frame so the scroll panes and BoxLayouts size themselves exactly
		// as they will in the client, then painted into an image instead of onto the screen.
		//
		// The frame is sized ONCE and then validated, and nothing is resized afterwards: calling
		// setSize on the sidebar after validating leaves the nested scroll panes laid out for the
		// old size, which puts every label in the wrong place and makes the preview a picture of
		// a bug that is not in the client.
		JFrame frame = new JFrame("preview");
		frame.setUndecorated(true);
		frame.getContentPane().setLayout(new java.awt.BorderLayout());
		frame.getContentPane().add(sidebar, java.awt.BorderLayout.CENTER);
		frame.setSize(Theme.WIDTH, 503);
		// Shown on the (virtual) display rather than just validated: an undisplayed frame has no
		// peer, so its children never get laid out and printAll paints a blank rectangle.
		frame.setVisible(true);
		frame.validate();

		BufferedImage image = new BufferedImage(Theme.WIDTH, 503, BufferedImage.TYPE_INT_RGB);
		sidebar.printAll(image.getGraphics());
		ImageIO.write(image, "png", out);

		frame.dispose();
		System.out.println("wrote " + out + " (" + manager.getPlugins().size() + " plugins)");
		System.exit(0);
	}

	// ------------------------------------------------------------------ XP Tracker round

	/**
	 * The XP Tracker after a session: a login, then four skills trained over ten minutes on a
	 * clock the preview owns, so the rates are what that session would really show rather than
	 * the first-minute figure every box would read if the gains all landed in one millisecond.
	 * Fishing is paused by its own menu, and Strength folded by a click, so both of those looks
	 * are in the picture.
	 */
	static void xpTrackerSession(Client client, PluginManager manager, Sidebar sidebar) throws Exception {
		PluginManager.Entry entry = null;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("xp-tracker")) {
				entry = e;
			}
		}
		if (entry == null) {
			throw new IllegalStateException("no xp-tracker plugin");
		}
		final long[] now = { 1_700_000_000_000L };
		java.lang.reflect.Field pluginField = PluginManager.Entry.class.getDeclaredField("plugin");
		pluginField.setAccessible(true);
		Object plugin = pluginField.get(entry);
		Class<?> clockType = Class.forName("jagex2.client.plugin.builtin.XpTracker$Clock");
		Object clock = java.lang.reflect.Proxy.newProxyInstance(clockType.getClassLoader(),
			new Class<?>[] { clockType }, new java.lang.reflect.InvocationHandler() {

				public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] a) {
					return method.getName().equals("now") ? Long.valueOf(now[0]) : null;
				}
			});
		java.lang.reflect.Field clockField = plugin.getClass().getDeclaredField("clock");
		clockField.setAccessible(true);
		clockField.set(plugin, clock);

		client.ingame = true;
		Client.localPlayer = new jagex2.dash3d.ClientPlayer();
		Client.localPlayer.name = "Preview";
		int[] xp = new int[23];
		for (int i = 0; i < xp.length; i++) {
			xp[i] = 20_000;
		}
		xp[8] = 350_000;     // woodcutting
		xp[14] = 180_300;    // mining
		xp[2] = 760_120;     // strength
		xp[10] = 101_333;    // fishing
		// The experience is in the client before the plugin starts, as it is when a player turns
		// it on in game: it reads every skill then, and the login packets below are its sync.
		for (int i = 0; i < xp.length; i++) {
			client.skillExperience[i] = xp[i];
		}
		manager.setEnabled(entry, true);
		for (int i = 0; i < xp.length; i++) {
			manager.onStatChanged(i, 50, xp[i], 0);
		}
		manager.onClientTick(0);
		// Ten minutes: a willow log every 6s, iron every 9s, a hit every 5s, a trout once.
		int[] skill = { 10, 8, 14, 2 };
		int[] every = { 600, 6, 9, 5 };
		int[] amount = { 50, 68, 35, 40 };
		for (int second = 1; second <= 600; second++) {
			now[0] += 1000L;
			for (int s = 0; s < skill.length; s++) {
				if (second % every[s] == 0 || s == 0 && second == 5) {
					xp[skill[s]] += amount[s];
					client.skillExperience[skill[s]] = xp[skill[s]];
					manager.onStatChanged(skill[s], 50, xp[skill[s]], amount[s]);
				}
			}
			manager.onClientTick(0);
		}
		// Woodcutting last, so it is on top as the most recent.
		xp[8] += 68;
		client.skillExperience[8] = xp[8];
		manager.onStatChanged(8, 50, xp[8], 68);
		manager.onClientTick(0);

		for (PluginManager.PanelSnapshot p : manager.snapshotPanels()) {
			if (!p.entry.key.equals("xp-tracker")) {
				continue;
			}
			for (ConfigList.Row row : p.rows) {
				if (row.label.equals("Fishing")) {
					p.menu(row, java.util.Arrays.asList(row.menu).indexOf("Pause"));
				}
				if (row.label.equals("Strength")) {
					p.click(row.index);
				}
			}
		}
		manager.onClientTick(0);
		Thread.sleep(250);
		if (!sidebar.openPanel(entry.key)) {
			throw new IllegalStateException("no rail tab for xp-tracker");
		}
		for (int i = 0; i < 3; i++) {
			Thread.sleep(700);
			manager.onClientTick(0);
		}
		Thread.sleep(400);
	}
}
