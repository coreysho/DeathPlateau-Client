/*
 * Headless test for the Friend Notes plugin, and for the API under it: FriendMenuOpening, the
 * client's rows on a name in the friends and ignore lists, ctx.getSocialListRows and
 * ctx.getFriendNames, and Plugin.openTextInput through the game's own input box.
 *
 * WHAT THIS GUARDS. A note goes on through a menu row and the game's input box, so the row is
 * checked to appear only on the two lists, to say Add or Edit as RuneLite's does, never to be the
 * left click, and to send nothing; and the box is driven by the client's own key handler, keys and
 * Enter, so what is checked is what typing does. The icon and the tooltip are drawn by the real
 * client into a real friends tab built from friends.if and ignore.if, and read back as pixels:
 * after the right name, in the name's column, not on a name with no note, gone when scrolled out
 * of the list, and following the name when the list reorders.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import jagex2.client.Client;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.SocialListRow;
import jagex2.client.plugin.event.FriendMenuOpening;
import jagex2.config.Component;
import jagex2.graphics.Pix2D;
import jagex2.graphics.PixFont;
import jagex2.jstring.JString;

public class FriendNotesTest {

	static void check(boolean ok, String what) {
		ItemSlotTesting.check(ok, what);
	}

	public static void main(String[] args) throws Exception {
		System.out.println("1. the settings, the note and the file");
		basics();
		System.out.println();
		System.out.println("2. the lists, as friends.if and ignore.if draw them");
		content();
		System.out.println();
		System.out.println("3. in a client: the menu and the input box");
		ItemSlotTesting.setUp("friend-notes");
		if (ItemSlotTesting.client != null && haveLists) {
			lists();
			menu();
			System.out.println();
			System.out.println("4. in a client: the icon and the tooltip");
			drawing();
			System.out.println();
			System.out.println("5. in a client: removed friends, accounts, switching off");
			lifecycle();
		} else if (!haveLists) {
			ItemSlotTesting.skip("no content repo, so no friends tab to draw");
		}
		ItemSlotTesting.finish();
	}

	// ------------------------------------------------------------------ 1

	static void basics() {
		FriendNotesPlugin p = new FriendNotesPlugin();
		PluginDescriptor d = FriendNotesPlugin.class.getAnnotation(PluginDescriptor.class);
		check(d != null && "Friend Notes".equals(d.name()) && "Store notes about your friends".equals(d.description()),
			"RuneLite's name and description");
		check(d != null && !d.enabledByDefault() && d.apiLevel() == 18, "the plugin starts switched off, and says it needs API 18");
		check(p.showIcons, "Show icons is on by default, as RuneLite's");
		check("Add Note".equals(FriendNotesPlugin.ADD_NOTE) && "Edit Note".equals(FriendNotesPlugin.EDIT_NOTE),
			"RuneLite's two menu words");
		check("Zezima's Notes (Limit 80 Characters)".equals(FriendNotesPlugin.prompt("Zezima")),
			"RuneLite's prompt, on one line, with the game box's limit (" + FriendNotesPlugin.prompt("Zezima") + ")");
		check(FriendNotesPlugin.CHARACTER_LIMIT == Client.PLUGIN_INPUT_MAX, "the limit is the input box's own");

		check(FriendNotesPlugin.key("Iron Zezima").equals(FriendNotesPlugin.key("iron_zezima"))
			&& FriendNotesPlugin.key(" IRON ZEZIMA ").equals(FriendNotesPlugin.key("Iron\u00A0Zezima")),
			"a name is one person whatever its case and spaces, as the game's base-37 names are");
		check(!FriendNotesPlugin.key("Zezima").equals(FriendNotesPlugin.key("Zezima2")), "and two names are two people");
		check("Owes me 10k".equals(FriendNotesPlugin.clean("  @red@Owes me 10k  ")), "a note is trimmed and loses its colour tags, as RuneLite's");
		String longNote = "";
		for (int i = 0; i < 20; i++) {
			longNote += "abcdefghij";
		}
		check(FriendNotesPlugin.clean(longNote).length() == 80, "and is cut to the limit");
		check(FriendNotesPlugin.clean("tab\there").equals("tab here"), "a character the font cannot draw is a space");

		Map<String, String> notes = new TreeMap<String, String>();
		notes.put(FriendNotesPlugin.key("Zezima"), "Owes me 10k");
		notes.put(FriendNotesPlugin.key("Iron Man"), "Met at the Duel Arena: good stakes");
		check(FriendNotesPlugin.load(FriendNotesPlugin.save(notes)).equals(notes), "the notes survive the file");
		check(FriendNotesPlugin.load("zezima\t\nno tab here\n\tno name\nbob\tok\n").size() == 1,
			"a line with no name or no note is dropped, the rest kept");
		String file = FriendNotesPlugin.fileFor("Zezima");
		check(file.startsWith("friendnotes-") && !file.toLowerCase().contains("zezima"), "one file per account, named by a hash (" + file + ")");

		FriendMenuOpening event = new FriendMenuOpening("Zezima", false);
		event.add("Add Note");
		event.add("Add Note");
		event.add("  ");
		event.add("Do @red@this");
		check(event.rows().size() == 2 && "Add Note".equals(event.rows().get(0)) && event.rows().get(1).indexOf('@') < 0,
			"a row's word cannot carry a colour tag, and the same word is not offered twice");
		check(new FriendMenuOpening(null, true).name.length() == 0 && new FriendMenuOpening("x", false).rows().isEmpty(),
			"an event nobody added to has no rows");
	}

	// ------------------------------------------------------------------ 2

	static boolean haveLists;

	/** One component of a content .if file: its key=value lines. */
	static Map<String, Map<String, String>> parseIf(String text) {
		Map<String, Map<String, String>> out = new java.util.LinkedHashMap<String, Map<String, String>>();
		Map<String, String> com = null;
		for (String line : text.split("\n")) {
			line = line.trim();
			if (line.startsWith("[") && line.endsWith("]")) {
				com = new HashMap<String, String>();
				out.put(line.substring(1, line.length() - 1), com);
			} else if (com != null && line.indexOf('=') > 0) {
				com.put(line.substring(0, line.indexOf('=')), line.substring(line.indexOf('=') + 1));
			}
		}
		return out;
	}

	static Map<String, Map<String, String>> friendsIf;
	static Map<String, Map<String, String>> ignoreIf;
	static Map<String, Integer> ids;

	static void content() throws Exception {
		if (!ItemSlotTesting.haveContent()) {
			ItemSlotTesting.skip("no content repo at " + ItemSlotTesting.contentRepo());
			return;
		}
		friendsIf = parseIf(ItemSlotTesting.read("scripts/interfaces/friends.if"));
		ignoreIf = parseIf(ItemSlotTesting.read("scripts/interfaces/ignore.if"));
		ids = ItemSlotTesting.pack("interface.pack");
		Map<String, String> first = friendsIf.get("com_26");
		Map<String, String> world = friendsIf.get("com_126");
		check(first != null && "1".equals(first.get("clientcode")) && "7".equals(first.get("x")) && "100".equals(first.get("width"))
			&& "p12_full".equals(first.get("font")) && "com_0".equals(first.get("layer")),
			"friends.if com_26: the first name, client code 1, at x=7 and 100 wide in the list layer, in p12");
		check(world != null && "101".equals(world.get("clientcode")) && "110".equals(world.get("x")),
			"friends.if com_126: the world beside it at x=110, so an icon must stay in the name's column");
		int names = 0;
		for (Map<String, String> com : friendsIf.values()) {
			String code = com.get("clientcode");
			int n = code == null ? -1 : Integer.parseInt(code);
			if ("text".equals(com.get("type")) && (n >= 1 && n <= 100 || n >= 701 && n <= 800)) {
				names++;
			}
		}
		check(names == 200, "friends.if has a name row for each of the 200 slots, codes 1-100 and 701-800 (" + names + ")");
		Map<String, String> ignored = ignoreIf.get("com_26");
		check(ignored != null && "401".equals(ignored.get("clientcode")) && "153".equals(ignored.get("width")),
			"ignore.if com_26: the first ignored name, client code 401");
		check(Integer.valueOf(5065).equals(ids.get("friends")) && Integer.valueOf(5715).equals(ids.get("ignore")),
			"the friends and ignore tabs are interfaces 5065 and 5715 in pack/interface.pack");
		haveLists = true;
	}

	// ------------------------------------------------------------------ 3

	static final int FRIENDS = 5065;
	static final int IGNORE = 5715;
	static int friendsLayer;
	static int ignoreLayer;
	static FriendNotesPlugin p;

	/** A tab root with its list layer and the layer's text rows, as the .if file has them. */
	static int build(String name, Map<String, Map<String, String>> file, int rootId, PixFont font) {
		Map<String, String> layerDef = file.get("com_0");
		int layerId = ids.get(name + ":com_0");
		List<Integer> children = new ArrayList<Integer>();
		List<Integer> xs = new ArrayList<Integer>();
		List<Integer> ys = new ArrayList<Integer>();
		for (Map.Entry<String, Map<String, String>> e : file.entrySet()) {
			Map<String, String> def = e.getValue();
			if (!"com_0".equals(def.get("layer")) || !"text".equals(def.get("type"))) {
				continue;
			}
			Component com = new Component();
			com.id = ids.get(name + ":" + e.getKey());
			com.type = 4;
			com.width = Integer.parseInt(def.get("width"));
			com.height = Integer.parseInt(def.get("height"));
			com.clientCode = def.containsKey("clientcode") ? Integer.parseInt(def.get("clientcode")) : 0;
			com.font = font;
			com.text = "";
			com.activeText = "";
			com.shadowed = "yes".equals(def.get("shadowed"));
			com.colour = Integer.decode(def.get("colour"));
			com.option = def.get("option");
			com.buttonType = "normal".equals(def.get("buttontype")) ? 1 : 0;
			Component.types[com.id] = com;
			children.add(com.id);
			xs.add(Integer.parseInt(def.get("x")));
			ys.add(Integer.parseInt(def.get("y")));
		}
		Component layer = ItemSlotTesting.layer(layerId, Integer.parseInt(layerDef.get("width")), Integer.parseInt(layerDef.get("height")),
			ints(children), ints(xs), ints(ys));
		layer.scroll = Integer.parseInt(layerDef.get("scroll"));
		layer.clientCode = Integer.parseInt(layerDef.get("clientcode"));
		ItemSlotTesting.layer(rootId, 190, 261, new int[] { layerId },
			new int[] { Integer.parseInt(layerDef.get("x")) }, new int[] { Integer.parseInt(layerDef.get("y")) });
		return layerId;
	}

	static int[] ints(List<Integer> list) {
		int[] out = new int[list.size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = list.get(i);
		}
		return out;
	}

	static PixFont p12;

	static void friends(String... names) {
		Client c = ItemSlotTesting.client;
		c.friendlistStatus = 2;
		c.friendCount = names.length;
		for (int i = 0; i < names.length; i++) {
			c.friendName[i] = names[i];
			c.friendName37[i] = JString.toBase37(names[i]);
			c.friendWorld[i] = i == 1 ? 0 : 10;
		}
	}

	static void lists() throws Exception {
		Client c = ItemSlotTesting.client;
		p12 = ItemSlotTesting.fonts()[1];
		// the list rows run past ItemSlotTesting's 6000 ids (the friends list's last is 8015)
		int size = Component.types.length;
		for (int id : ids.values()) {
			size = Math.max(size, id + 1);
		}
		Component.types = java.util.Arrays.copyOf(Component.types, size);
		Component.data = java.util.Arrays.copyOf(Component.data, size);
		scrollbar(c);
		friendsLayer = build("friends", friendsIf, FRIENDS, p12);
		ignoreLayer = build("ignore", ignoreIf, IGNORE, p12);
		friends("Zezima", "Iron Man", "Bob");
		c.ignoreCount = 1;
		c.ignoreName37[0] = JString.toBase37("spammer");
		c.sidebarInterfaceId = -1;
		show(FRIENDS);
		p = (FriendNotesPlugin) ItemSlotTesting.plugin("friend-notes");
		check(p != null && "Tester".equals(p.account), "the plugin is built in, and knows the account once a name is known");

		List<SocialListRow> rows = ItemSlotTesting.manager == null ? null : ctx().getSocialListRows();
		check(rows != null && rows.size() == 3 && "Zezima".equals(rows.get(0).name) && "Bob".equals(rows.get(2).name)
			&& !rows.get(0).ignoreList, "getSocialListRows: the three friends, in the list's order (" + (rows == null ? 0 : rows.size()) + ")");
		check(rows != null && rows.get(0).x == 8 + 7 && rows.get(0).y == 25 + 8 && rows.get(1).y == 25 + 23 && rows.get(0).width == 100,
			"each where the tab draws it: list at 8,25, first name at 7,8, a row every 15");
		check(rows != null && rows.get(0).clipTop == 25 && rows.get(0).clipBottom == 25 + 194 && rows.get(0).isWhole(),
			"and the list's box is what clips them");
		List<String> all = ctx().getFriendNames();
		check(all != null && all.size() == 3 && "Iron Man".equals(all.get(1)), "getFriendNames: the whole list");
		c.friendlistStatus = 1;
		check(ctx().getFriendNames() == null && ctx().getSocialListRows().isEmpty(), "and null, and no rows, while the list is loading");
		c.friendlistStatus = 2;
		show(IGNORE);
		rows = ctx().getSocialListRows();
		check(rows.size() == 1 && "Spammer".equals(rows.get(0).name) && rows.get(0).ignoreList,
			"on the ignore tab: the ignored name, as the tab writes it");
		show(ItemSlotTesting.INV_TAB);
		check(ctx().getSocialListRows().isEmpty(), "and on any other tab, nothing");
		show(FRIENDS);
	}

	/**
	 * The list layer always draws a scrollbar (client code 203 makes its scroll height at least one
	 * over its height), so the client needs its two arrow sprites: the cache's own when it is here,
	 * blank 16x16 stand-ins when it is not.
	 */
	static void scrollbar(Client c) throws Exception {
		File media = new File(ItemSlotTesting.enginePack(), "media");
		if (media.isFile()) {
			jagex2.io.Jagfile jag = new jagex2.io.Jagfile(Files.readAllBytes(media.toPath()));
			c.imageScrollbar0 = new jagex2.graphics.Pix8(jag, "scrollbar", 0);
			c.imageScrollbar1 = new jagex2.graphics.Pix8(jag, "scrollbar", 1);
			return;
		}
		byte[] dat = new byte[2 + 16 * 16];
		byte[] idx = { 0, 16, 0, 16, 1, 0, 0, 0, 16, 0, 16, 0 };
		c.imageScrollbar0 = new jagex2.graphics.Pix8(dat, idx, 0);
		c.imageScrollbar1 = new jagex2.graphics.Pix8(dat, idx, 0);
	}

	static jagex2.client.plugin.PluginContext ctx() throws Exception {
		java.lang.reflect.Field f = jagex2.client.plugin.Plugin.class.getDeclaredField("ctx");
		f.setAccessible(true);
		return (jagex2.client.plugin.PluginContext) f.get(p == null ? ItemSlotTesting.plugin("friend-notes") : p);
	}

	static void show(int tab) {
		Client c = ItemSlotTesting.client;
		c.tabInterfaceId[c.selectedTab] = tab;
		// drawn once, as the game draws the tab every frame: that is what fills the names in
		ItemSlotTesting.sidebar(tab);
		ItemSlotTesting.manager.onClientTick(5);
	}

	/** The menu the client builds this frame with the cursor on a list row. */
	static void hoverRow(int slot) {
		Client c = ItemSlotTesting.client;
		c.mouseX = 547 + 8 + 7 + 4;
		c.mouseY = 205 + 25 + 8 + slot * 15 + 6;
	}

	static void buildMenu(int slot) {
		Client c = ItemSlotTesting.client;
		ItemSlotTesting.sidebar(c.tabInterfaceId[c.selectedTab]);
		hoverRow(slot);
		c.menuSize = 1;
		c.handleInput();
	}

	static int rowIndex(String text) {
		Client c = ItemSlotTesting.client;
		for (int i = 0; i < c.menuSize; i++) {
			if (text.equals(c.menuOption[i])) {
				return i;
			}
		}
		return -1;
	}

	static void type(String keys) {
		Client c = ItemSlotTesting.client;
		for (int i = 0; i < keys.length(); i++) {
			c.keyQueue[c.keyQueueWritePos] = keys.charAt(i);
			c.keyQueueWritePos = c.keyQueueWritePos + 1 & 0x7F;
		}
		c.handleInputKey();
	}

	static String backspaces(int n) {
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < n; i++) {
			out.append('\b');
		}
		return out.toString();
	}

	static void menu() throws Exception {
		Client c = ItemSlotTesting.client;
		buildMenu(0);
		int message = rowIndex("Message @whi@Zezima");
		int remove = rowIndex("Remove @whi@Zezima");
		int add = rowIndex("Add Note @whi@Zezima");
		check(add >= 0 && rowIndex("Edit Note @whi@Zezima") < 0, "right-click a friend with no note: Add Note on them");
		check(message == c.menuSize - 1 && remove > add, "Message is still the left click, Remove under it, Add Note below the game's own rows");
		check(add >= 0 && c.menuAction[add] == Client.PLUGIN_NAME_ACTION, "a plugin's row, action " + Client.PLUGIN_NAME_ACTION);

		int sent = c.out.pos;
		c.useMenuOption(add);
		check(c.showSocialInput && c.socialInputType == Client.PLUGIN_INPUT, "Add Note opens the game's own input box");
		check("Zezima's Notes (Limit 80 Characters)".equals(c.socialMessage) && "".equals(c.socialInput),
			"asking for Zezima's note, with nothing typed yet (" + c.socialMessage + ")");
		type("Owes me 10k\n");
		check(!c.showSocialInput, "Enter closes the box");
		check("Owes me 10k".equals(p.noteFor("Zezima")), "and the note typed is Zezima's (" + p.noteFor("Zezima") + ")");
		check(c.out.pos == sent, "and nothing is sent to the server: the row and the box are the plugin's own");
		File saved = dataFile();
		check(saved.isFile() && FriendNotesPlugin.load(new String(Files.readAllBytes(saved.toPath()), StandardCharsets.UTF_8)).size() == 1,
			"the note is saved to the account's file at once");

		buildMenu(0);
		int edit = rowIndex("Edit Note @whi@Zezima");
		check(edit >= 0 && rowIndex("Add Note @whi@Zezima") < 0, "right-click again: Edit Note, as RuneLite says for a friend with one");
		c.useMenuOption(edit);
		check("Owes me 10k".equals(c.socialInput), "Edit Note starts from the note there, as RuneLite's box does");
		type(backspaces(3) + "20k\n");
		check("Owes me 20k".equals(p.noteFor("Zezima")), "and what is typed over it is the new note");

		buildMenu(1);
		check(rowIndex("Add Note @whi@Iron Man") >= 0, "Iron Man, with no note, still has Add Note");
		c.useMenuOption(rowIndex("Add Note @whi@Iron Man"));
		type("x\n");
		buildMenu(1);
		c.useMenuOption(rowIndex("Edit Note @whi@Iron Man"));
		type(backspaces(1) + "\n");
		check(p.noteFor("Iron Man") == null, "an empty line takes the note away, as RuneLite's");

		show(IGNORE);
		buildMenu(0);
		int ignoreAdd = rowIndex("Add Note @whi@Spammer");
		int ignoreRemove = rowIndex("Remove @whi@Spammer");
		check(ignoreAdd >= 0 && ignoreRemove == c.menuSize - 1, "on the ignore list too, under Remove, which stays the left click");
		c.useMenuOption(ignoreAdd);
		type("Spams the Grand Exchange\n");
		check("Spams the Grand Exchange".equals(p.noteFor("spammer")), "and an ignored name keeps a note as a friend does");
		show(FRIENDS);

		// The box is the game's, so it takes what its keys take, up to its length.
		buildMenu(2);
		c.useMenuOption(rowIndex("Add Note @whi@Bob"));
		StringBuilder many = new StringBuilder();
		for (int i = 0; i < 100; i++) {
			many.append('a');
		}
		type(many + "\n");
		check(p.noteFor("Bob") != null && p.noteFor("Bob").length() == 80, "the box stops at 80 characters");

		// A question only the plugin that asked hears; switched off, it takes the box away with it.
		buildMenu(2);
		c.useMenuOption(rowIndex("Edit Note @whi@Bob"));
		ItemSlotTesting.manager.setEnabled(ItemSlotTesting.entry("friend-notes"), false);
		check(!c.showSocialInput, "switching the plugin off closes the box it opened");
		buildMenu(0);
		check(rowIndex("Edit Note @whi@Zezima") < 0 && rowIndex("Add Note @whi@Zezima") < 0, "and no rows while it is off");
		ItemSlotTesting.manager.setEnabled(ItemSlotTesting.entry("friend-notes"), true);
		ItemSlotTesting.manager.onClientTick(6);
		p = (FriendNotesPlugin) ItemSlotTesting.plugin("friend-notes");
		check("Owes me 20k".equals(p.noteFor("Zezima")) && p.noteFor("Bob").length() == 80, "back on: the account's notes are read back from the file");

		// Other rows are not ours.
		p.onPlayerMenuOptionClicked(new jagex2.client.plugin.event.PlayerMenuOptionClicked("Lookup", "Zezima"));
		check(!c.showSocialInput, "another plugin's row on a name opens nothing");
	}

	static File dataFile() {
		File home = new File(System.getProperty("user.home"));
		List<File> found = new ArrayList<File>();
		find(home, FriendNotesPlugin.fileFor("Tester"), found);
		return found.isEmpty() ? new File(home, "missing") : found.get(0);
	}

	static void find(File dir, String name, List<File> out) {
		File[] files = dir.listFiles();
		if (files == null) {
			return;
		}
		for (File f : files) {
			if (f.isDirectory()) {
				find(f, name, out);
			} else if (f.getName().equals(name)) {
				out.add(f);
			}
		}
	}

	// ------------------------------------------------------------------ 4

	/** The tab drawn as the client draws the sidebar: the interface, then the plugins' sidebar overlays. */
	static int[] sidebar(int tab) {
		Client c = ItemSlotTesting.client;
		c.tabInterfaceId[c.selectedTab] = tab;
		int[] px = ItemSlotTesting.sidebar(tab);
		ItemSlotTesting.manager.renderOverlays(190, 261, Overlay.LAYER_SIDEBAR);
		return px;
	}

	static int iconPaper(int[] px, int slot, String name) {
		int x = 8 + 7 + p12.stringWidTag(name + " ");
		int y = 25 + 8 + slot * 15 + FriendNotesPlugin.ICON_DROP;
		return ItemSlotTesting.count(px, 190, x, y, FriendNotesPlugin.ICON_W, FriendNotesPlugin.ICON_H, FriendNotesPlugin.ICON_PAPER);
	}

	/** Paper pixels in a whole icon: its inside, less the three lines of writing. */
	static final int PAPER = (FriendNotesPlugin.ICON_W - 2) * (FriendNotesPlugin.ICON_H - 2)
		- (FriendNotesPlugin.ICON_W - 4) * 2 - (FriendNotesPlugin.ICON_W - 5);

	static void drawing() throws Exception {
		Client c = ItemSlotTesting.client;
		c.mouseX = 0;
		c.mouseY = 0;
		ItemSlotTesting.manager.onClientTick(7);
		p.setNote("Iron Man", null);
		int[] px = sidebar(FRIENDS);
		int total = ItemSlotTesting.count(px, 190, 0, 0, 190, 261, FriendNotesPlugin.ICON_PAPER);
		check(iconPaper(px, 0, "Zezima") == PAPER, "an icon a space after Zezima's name, who has a note (" + iconPaper(px, 0, "Zezima") + " px)");
		check(iconPaper(px, 2, "Bob") == PAPER, "and after Bob's");
		check(total == PAPER * 2, "and none on Iron Man, who has none (" + total + " px in all)");
		write(px, "friendnotes-icons.png");

		// Bob's world is beside his name: the icon stays in the name's column.
		friends("Zezima", "Iron Man", "WWWWWWWWWWWW");
		p.setNote("WWWWWWWWWWWW", "long name");
		px = sidebar(FRIENDS);
		int column = 8 + 7 + 100;
		check(ItemSlotTesting.count(px, 190, column, 25, 190 - column, 194, FriendNotesPlugin.ICON_PAPER) == 0
			&& ItemSlotTesting.count(px, 190, 0, 25 + 8 + 30, column, 14, FriendNotesPlugin.ICON_PAPER) == PAPER,
			"a long name's icon stays inside the name's column, off the world beside it");
		p.setNote("WWWWWWWWWWWW", null);
		friends("Zezima", "Iron Man", "Bob");

		// The note follows the name when the list reorders itself.
		friends("Bob", "Zezima", "Iron Man");
		px = sidebar(FRIENDS);
		check(iconPaper(px, 1, "Zezima") == PAPER && iconPaper(px, 0, "Bob") == PAPER && iconPaper(px, 0, "Zezima") == 0,
			"the list reordered: Zezima's icon moved down with Zezima");
		friends("Zezima", "Iron Man", "Bob");

		// Scrolled: a name cut by the list's edge gets no icon hanging over it. Fifteen friends, so the
		// list is long enough to scroll at all (client code 203: 15 a name, plus 20).
		friends("Zezima", "Iron Man", "Bob", "A1", "A2", "A3", "A4", "A5", "A6", "A7", "A8", "A9", "A10", "A11", "A12");
		Component layer = Component.types[friendsLayer];
		layer.field713 = 10;
		px = sidebar(FRIENDS);
		// Zezima's row now runs 23 to 37, over the list's top at 25; Iron Man (no note) is next, and
		// Bob's icon is the first that may be drawn, at 55
		check(ItemSlotTesting.count(px, 190, 0, 0, 190, 50, FriendNotesPlugin.ICON_PAPER) == 0
			&& ItemSlotTesting.count(px, 190, 0, 50, 190, 20, FriendNotesPlugin.ICON_PAPER) == PAPER,
			"scrolled so Zezima is cut by the list's top: no icon over the edge, while Bob's moved up with the list");
		layer.field713 = 0;
		friends("Zezima", "Iron Man", "Bob");

		// The setting.
		p.showIcons = false;
		px = sidebar(FRIENDS);
		check(ItemSlotTesting.count(px, 190, 0, 0, 190, 261, FriendNotesPlugin.ICON_PAPER) == 0, "Show icons off: no icons");
		c.redrawSidebar = false;
		ItemSlotTesting.manager.onClientTick(8);
		check(c.redrawSidebar, "and switching it repaints the cached sidebar");
		p.showIcons = true;
		ItemSlotTesting.manager.onClientTick(9);

		// On the ignore list too.
		px = sidebar(IGNORE);
		check(iconPaper(px, 0, "Spammer") == PAPER, "an ignored name with a note has the icon too");

		// The tooltip: the note, while the name is hovered.
		hoverRow(0);
		ItemSlotTesting.manager.onClientTick(10);
		check("Spams the Grand Exchange".equals(p.shown),
			"hovering Spammer on the ignore list shows Spammer's note (" + p.shown + ")");
		show(FRIENDS);
		hoverRow(0);
		c.redrawSidebar = false;
		ItemSlotTesting.manager.onClientTick(11);
		check("Owes me 20k".equals(p.shown), "hovering Zezima shows Zezima's note");
		check(c.redrawSidebar, "and asks for the sidebar to be painted while it is up");
		px = sidebar(FRIENDS);
		int inner = ItemSlotTesting.count(px, 190, 0, 0, 190, 261, ItemPricesPlugin.BOX_INNER);
		check(inner > 40, "RuneLite's tooltip box is drawn on the sidebar (" + inner + " px of its inner edge)");
		int boxTop = 25 + 8 + 6 + 16;
		check(ItemSlotTesting.count(px, 190, 0, boxTop + 1, 190, 1, ItemPricesPlugin.BOX_INNER) > 20
			&& ItemSlotTesting.count(px, 190, 0, 0, 190, boxTop, ItemPricesPlugin.BOX_INNER) == 0,
			"beside the cursor and below it, as the item prices box is");
		write(px, "friendnotes-tooltip.png");
		hoverRow(1);
		c.redrawSidebar = false;
		ItemSlotTesting.manager.onClientTick(12);
		check(p.shown == null, "Iron Man, with no note: no tooltip");
		check(c.redrawSidebar, "and the sidebar is painted once more after one, so it does not stay behind");
		c.redrawSidebar = false;
		ItemSlotTesting.manager.onClientTick(13);
		check(!c.redrawSidebar, "then left alone");
		hoverRow(0);
		c.menuVisible = true;
		ItemSlotTesting.manager.onClientTick(15);
		check(p.shown == null, "a menu open: no tooltip, as RuneLite's");
		c.menuVisible = false;

		// A long note wraps to fit across the sidebar.
		p.setNote("Zezima", "Met him at the Duel Arena, staked a whip, lost it to a dds spec on the very first hit");
		hoverRow(0);
		ItemSlotTesting.manager.onClientTick(16);
		px = sidebar(FRIENDS);
		int tall = 0;
		for (int y = 0; y < 261; y++) {
			if (ItemSlotTesting.count(px, 190, 0, y, 190, 1, ItemPricesPlugin.BOX_INNER) > 0) {
				tall++;
			}
		}
		List<String> wrapped = FriendNotesPlugin.wrap(graphics(), p.noteFor("Zezima"), 190 - ItemPricesPlugin.PAD * 2 - 4);
		int widest = 0;
		for (int i = 0; i < wrapped.size(); i++) {
			widest = Math.max(widest, p12.stringWidTag(wrapped.get(i)));
		}
		check(wrapped.size() >= 2 && widest <= 190 - ItemPricesPlugin.PAD * 2 - 4,
			"an 80-character note wraps onto " + wrapped.size() + " lines, none wider than the sidebar's box (" + widest + " px)");
		check(tall >= wrapped.size() * 12, "and the box drawn is that many lines tall (" + tall + " px)");
		write(px, "friendnotes-long.png");
		p.setNote("Zezima", "Owes me 20k");
		c.mouseX = 0;
		c.mouseY = 0;
		ItemSlotTesting.manager.onClientTick(17);
	}

	static jagex2.client.plugin.OverlayGraphics graphics() throws Exception {
		java.lang.reflect.Constructor<jagex2.client.plugin.OverlayGraphics> k = jagex2.client.plugin.OverlayGraphics.class
			.getDeclaredConstructor(PixFont.class, PixFont.class, PixFont.class);
		k.setAccessible(true);
		jagex2.client.plugin.OverlayGraphics g = k.newInstance(p12, p12, p12);
		g.setFont(jagex2.client.plugin.OverlayGraphics.FONT_NORMAL);
		return g;
	}

	/** The tab, three times over, to build/preview for a person to look at. */
	static void write(int[] px, String name) {
		try {
			File dir = new File(ItemSlotTesting.root(), "build/preview");
			dir.mkdirs();
			int scale = 3;
			java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(190 * scale, 261 * scale,
				java.awt.image.BufferedImage.TYPE_INT_RGB);
			for (int y = 0; y < 261 * scale; y++) {
				for (int x = 0; x < 190 * scale; x++) {
					image.setRGB(x, y, px[(y / scale) * 190 + x / scale] & 0xFFFFFF);
				}
			}
			File out = new File(dir, name);
			javax.imageio.ImageIO.write(image, "png", out);
			System.out.println("         -> " + out.getPath());
		} catch (Exception error) {
			System.out.println("         (no picture: " + error + ")");
		}
	}

	// ------------------------------------------------------------------ 5

	static void lifecycle() throws Exception {
		Client c = ItemSlotTesting.client;
		// A friend removed: their note goes, as RuneLite's onRemovedFriend.
		ItemSlotTesting.manager.onClientTick(20);
		friends("Iron Man", "Bob");
		ItemSlotTesting.manager.onClientTick(21);
		check(p.noteFor("Zezima") == null, "Zezima removed from the list: Zezima's note goes with them");
		check(p.noteFor("Bob") != null && p.noteFor("Spammer") != null, "and nobody else's");

		// The list reloading is not everybody being removed.
		c.friendlistStatus = 1;
		c.friendCount = 0;
		ItemSlotTesting.manager.onClientTick(22);
		c.friendlistStatus = 2;
		ItemSlotTesting.manager.onClientTick(23);
		check(p.noteFor("Bob") != null, "the list empty while it reloads, then loaded empty: Bob's note is kept");
		friends("Iron Man", "Bob");
		ItemSlotTesting.manager.onClientTick(24);

		// Per account.
		c.ingame = false;
		ItemSlotTesting.manager.onClientTick(25);
		check(p.noteFor("Bob") == null && p.account.length() == 0, "logged out: no notes");
		Client.localPlayer.name = "Someone Else";
		c.ingame = true;
		ItemSlotTesting.manager.onClientTick(26);
		check("Someone Else".equals(p.account) && p.noteFor("Bob") == null, "another account: its own notes, none of the first's");
		c.ingame = false;
		ItemSlotTesting.manager.onClientTick(27);
		Client.localPlayer.name = "Tester";
		c.ingame = true;
		ItemSlotTesting.manager.onClientTick(28);
		check(p.noteFor("Bob") != null && p.noteFor("Spammer") != null, "back on the first: its notes are back");

		// Switching off leaves nothing drawn.
		ItemSlotTesting.manager.setEnabled(ItemSlotTesting.entry("friend-notes"), false);
		int[] px = sidebar(FRIENDS);
		check(ItemSlotTesting.count(px, 190, 0, 0, 190, 261, FriendNotesPlugin.ICON_PAPER) == 0, "the plugin off: no icons");
	}
}
