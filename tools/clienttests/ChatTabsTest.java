// OSRS's chat tabs under the chatbox: a left click shows only that tab's lines, a right click offers
// "Switch tab" and the tab's privacy modes ("Show public: On / Friends / Off / Hide").
//
// WHAT IS REAL. The Client is the shipped one: its chatTabShows, switchChatTab, setChatMode and
// addChatTabOptions, its useMenuOption for the rows, and - where Engine-TS's packed client data is
// beside this checkout - its own drawChat and drawChatBar in the game's fonts and sprites, with the
// lines put in through addMessage as the server's would be. The pictures are written to the folder
// given and looked at by a person; the line counts are what is checked.
//
// Driven by tools/clienttests/run_chattabstest.py.
package jagex2.client;

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix8;
import jagex2.graphics.PixMap;
import jagex2.io.Isaac;
import jagex2.io.Packet;

public class ChatTabsTest {

	static int fails;
	static Client client;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	public static void main(String[] args) throws Exception {
		File out = args.length > 0 ? new File(args[0]) : null;
		File pack = args.length > 1 ? new File(args[1], "data/pack/client") : null;

		client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Lord Fooby";
		Packet packet = new Packet(new byte[5000]);
		packet.field1284 = new Isaac(new int[4]);
		client.out = packet;
		client.friendName[0] = "Alice";
		client.friendCount = 1;

		showsByTab();
		switching();
		menus();
		modes();
		sourceChecks(args.length > 2 ? new File(args[2]) : null);
		if (pack != null && pack.isDirectory()) {
			drawn(pack, out);
		} else {
			System.out.println("  --   no packed client data, so nothing drawn");
		}

		System.out.println();
		System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
		System.exit(fails == 0 ? 0 : 1);
	}

	// ------------------------------------------------------------------ which lines each tab lists

	static void showsByTab() throws Exception {
		int[] types = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 11 };
		// what each tab lists, by the types above
		String[] want = {
			"0 1 2 3 4 5 6 7 8 11", // All
			"0",                    // Game
			"1 2",                  // Public
			"3 5 6 7",              // Private
			"11",                   // Clan
			"4 8",                  // Trade
		};
		for (int tab = 0; tab < 6; tab++) {
			setInt("chatFilter", tab);
			StringBuilder got = new StringBuilder();
			for (int type : types) {
				if (client.chatTabShows(type)) {
					got.append(got.length() == 0 ? "" : " ").append(type);
				}
			}
			check(got.toString().equals(want[tab]), "tab " + tab + " lists types [" + got + "], wants [" + want[tab] + "]");
		}
		setInt("chatFilter", 0);
		client.splitPrivateChat = 1;
		check(!client.privateInChatbox(), "split private chat on: All leaves private lines to the game view");
		setInt("chatFilter", 3);
		check(client.privateInChatbox(), "split private chat on: the Private tab still lists them");
		client.splitPrivateChat = 0;
		setInt("chatFilter", 0);
	}

	// ------------------------------------------------------------------ left click: switch tab

	static void switching() throws Exception {
		client.chatScrollOffset = 70;
		client.switchChatTab(2);
		check(getInt("chatFilter") == 2, "switchChatTab(2) shows Public");
		check(client.chatScrollOffset == 0, "and goes back to the newest lines");
		client.chatScrollOffset = 28;
		client.switchChatTab(2);
		check(getInt("chatFilter") == 2 && client.chatScrollOffset == 28, "the tab already showing stays, scroll kept");
		check(!DisplaySettings.hideChat(), "fixed mode: clicking the lit tab does not fold the chatbox");
		int before = client.chatPublicMode;
		client.switchChatTab(2);
		check(client.chatPublicMode == before, "a left click no longer cycles the tab's privacy mode");
		client.switchChatTab(9);
		check(getInt("chatFilter") == 2, "a button that is not a tab changes nothing");
		client.switchChatTab(0);
	}

	// ------------------------------------------------------------------ right click: the menu

	static void menus() throws Exception {
		Method add = Client.class.getDeclaredMethod("addChatTabOptions", int.class);
		add.setAccessible(true);
		String[][] want = {
			{ "Switch tab" },
			{ "Switch tab" },
			{ "Switch tab", "Show public: @gre@On", "Show public: @yel@Friends", "Show public: @red@Off", "Show public: @cya@Hide" },
			{ "Switch tab", "Show private: @gre@On", "Show private: @yel@Friends", "Show private: @red@Off" },
			{ "Switch tab", "Show clan: @gre@On", "Show clan: @yel@Friends", "Show clan: @red@Off" },
			{ "Switch tab", "Show trade: @gre@On", "Show trade: @yel@Friends", "Show trade: @red@Off" },
		};
		for (int tab = 0; tab < 6; tab++) {
			resetMenu();
			add.invoke(client, tab);
			// the menu is stored bottom-to-top: the top row is the last one, Cancel is row 0
			StringBuilder got = new StringBuilder();
			boolean params = true;
			for (int i = client.menuSize - 1, n = 0; i >= 1; i--, n++) {
				got.append(n == 0 ? "" : " | ").append(client.menuOption[i]);
				params &= client.menuAction[i] == Client.CHAT_TAB_ACTION && client.menuParamA[i] == tab
					&& client.menuParamB[i] == (n == 0 ? -1 : n - 1);
			}
			check(got.toString().equals(String.join(" | ", want[tab])), "tab " + tab + " menu: " + got);
			check(params, "tab " + tab + ": every row carries its tab and mode (-1 for Switch tab)");
			check(client.menuOption[0].equals("Cancel"), "tab " + tab + ": Cancel stays at the bottom");
		}
		// Not over a tab, or with an item selected (Use X with...): no rows.
		resetMenu();
		add.invoke(client, 6);
		check(client.menuSize == 1, "Report gets no tab rows");
		resetMenu();
		client.objSelected = 1;
		add.invoke(client, 2);
		check(client.menuSize == 1, "no tab rows while an item is selected");
		client.objSelected = 0;
	}

	// ------------------------------------------------------------------ a row chosen

	static void modes() throws Exception {
		Method add = Client.class.getDeclaredMethod("addChatTabOptions", int.class);
		add.setAccessible(true);

		client.chatPublicMode = 0;
		resetMenu();
		add.invoke(client, 2);
		int pos = client.out.pos;
		client.useMenuOption(row("Show public: @yel@Friends"));
		check(client.chatPublicMode == 1, "Show public: Friends sets public to Friends");
		check(client.out.pos == pos + 4, "and tells the server (CHAT_SETMODE, 4 bytes), as cycling did");
		check(getInt("chatFilter") == 0, "choosing a mode does not switch tab");

		resetMenu();
		add.invoke(client, 2);
		client.useMenuOption(row("Show public: @cya@Hide"));
		check(client.chatPublicMode == 3, "Show public: Hide sets public to Hide");

		resetMenu();
		add.invoke(client, 3);
		client.useMenuOption(row("Show private: @red@Off"));
		check(client.chatPrivateMode == 2, "Show private: Off");

		resetMenu();
		add.invoke(client, 5);
		client.useMenuOption(row("Show trade: @yel@Friends"));
		check(client.chatTradeMode == 1, "Show trade: Friends");

		resetMenu();
		add.invoke(client, 4);
		pos = client.out.pos;
		client.useMenuOption(row("Show clan: @red@Off"));
		check(getInt("chatClanMode") == 2, "Show clan: Off");
		check(client.out.pos == pos, "clan is only a view: nothing sent");

		resetMenu();
		add.invoke(client, 5);
		client.useMenuOption(row("Switch tab"));
		check(getInt("chatFilter") == 5, "the menu's Switch tab shows Trade");

		client.setChatMode(2, 7);
		check(client.chatPublicMode == 3, "a mode out of range is ignored");

		client.chatPublicMode = 0;
		client.chatPrivateMode = 0;
		client.chatTradeMode = 0;
		setInt("chatClanMode", 0);
		setInt("chatFilter", 0);
	}

	/** What cannot be lifted out of handleMouseInput and handleChatModeInput, checked in the source. */
	static void sourceChecks(File source) throws Exception {
		if (source == null || !source.isFile()) {
			System.out.println("  --   no Client.java given, source checks skipped");
			return;
		}
		String src = new String(Files.readAllBytes(source.toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n");
		int at = src.indexOf("public void handleChatModeInput()");
		String body = src.substring(at, src.indexOf("\n\t}\n", at));
		check(!body.contains("chatPublicMode = (this.chatPublicMode + 1)") && !body.contains("chatClanMode = (this.chatClanMode + 1)"),
			"a left click on a tab no longer cycles a mode");
		check(body.contains("this.switchChatTab(button)"), "a left click on a tab switches to it");
		check(src.contains("this.menuAction[this.menuSize - 1] == CHAT_TAB_ACTION)) {\n\t\t\t\tvar2 = 0;"),
			"the menu's top row is not also run by the left click (it would switch twice)");
	}

	// ------------------------------------------------------------------ drawn

	static void drawn(File pack, File out) throws Exception {
		CombatPreview.load(pack);
		if (CombatPreview.media == null) {
			System.out.println("  --   packed client data would not load, so nothing drawn");
			return;
		}
		client.fontPlain11 = CombatPreview.small;
		client.fontPlain12 = CombatPreview.normal;
		client.fontBold12 = CombatPreview.bold;
		byte[] index = CombatPreview.media.read("index.dat", null);
		client.imageChatback = new Pix8(CombatPreview.media.read("chatback.dat", null), index, 0);
		byte[] scrollbar = CombatPreview.media.read("scrollbar.dat", null);
		client.imageScrollbar0 = new Pix8(scrollbar, index, 0);
		client.imageScrollbar1 = new Pix8(scrollbar, index, 1);
		client.imageBackbase1 = new Pix8(CombatPreview.media.read("backbase1.dat", null), index, 0);
		byte[] buttons = CombatPreview.media.read("chatbuttons.dat", null);
		for (int i = 0; i < client.imageChatbuttons.length; i++) {
			client.imageChatbuttons[i] = new Pix8(buttons, index, i);
		}
		byte[] report = CombatPreview.media.read("reportbutton.dat", null);
		for (int i = 0; i < client.imageReportbutton.length; i++) {
			client.imageReportbutton[i] = new Pix8(report, index, i);
		}
		byte[] icons = CombatPreview.media.read("mod_icons.dat", null);
		for (int i = 0; i < client.imageModIcons.length; i++) {
			try {
				client.imageModIcons[i] = new Pix8(icons, index, i);
			} catch (Exception missing) {
				client.imageModIcons[i] = null;
			}
		}
		client.areaChatback = new PixMap(129, client, 505);
		client.areaBackbase1 = new PixMap(23, client, 519);
		client.areaViewport = new PixMap(4, client, 4);
		client.graphics = new BufferedImage(765, 503, BufferedImage.TYPE_INT_RGB).createGraphics();
		Field hover = Client.class.getDeclaredField("chatBarHover");
		hover.setAccessible(true);
		hover.setInt(client, -1);

		lines();
		int[] want = { 43, 8, 10, 9, 8, 8 };
		String[] names = { "all", "game", "public", "private", "clan", "trade" };
		for (int tab = 0; tab < 6; tab++) {
			client.switchChatTab(tab);
			check(lineCount() == want[tab], names[tab] + " tab lists " + lineCount() + " lines, wants " + want[tab]);
			if (out != null && (tab == 0 || tab == 2 || tab == 3 || tab == 5)) {
				shot(new File(out, "chattab-" + names[tab] + ".png"));
			}
		}

		client.switchChatTab(2);
		client.setChatMode(2, 1);
		check(lineCount() == 8, "Public on Friends: only Alice's 8 lines are listed (" + lineCount() + ")");
		client.setChatMode(2, 0);

		client.splitPrivateChat = 1;
		client.switchChatTab(0);
		check(lineCount() == 34, "split private chat: All leaves the 9 private lines out (" + lineCount() + ")");
		client.switchChatTab(3);
		check(lineCount() == 9, "split private chat: the Private tab still lists all 9 (" + lineCount() + ")");
		client.splitPrivateChat = 0;

		// The right-click menu over Public, opened where a click on the tab opens it.
		client.switchChatTab(0);
		resetMenu();
		Method add = Client.class.getDeclaredMethod("addChatTabOptions", int.class);
		add.setAccessible(true);
		add.invoke(client, 2);
		client.mouseClickX = 5 + 2 * 66 + 28;
		client.mouseClickY = 492;
		client.showContextMenu();
		check(client.menuVisible, "right-clicking Public opens its menu (" + client.menuSize + " rows)");
		if (out != null) {
			shot(new File(out, "chattab-public-menu.png"));
		}
		client.menuVisible = false;
	}

	/**
	 * At least eight lines for every tab, so the count drawChat leaves in chatScrollHeight (rows * 14
	 * + 7, never less than a box's worth) is the real number for each. Mixed, so the newest seven -
	 * what All shows - are a bit of everything. 8 game, 10 public (8 of them Alice's, a friend),
	 * 9 private, 8 clan, 8 trade and duel: 43.
	 */
	static void lines() throws Exception {
		for (int i = 0; i < 100; i++) {
			client.messageText[i] = null;
		}
		Method clan = Client.class.getDeclaredMethod("addClanMessage", String.class, String.class, String.class);
		clan.setAccessible(true);
		String[] alice = { "meet me at the bank", "i have one", "brb", "selling lobbies", "gz!", "lol", "nice drop", "ty" };
		for (int i = 0; i < 8; i++) {
			client.addMessage("", i % 2 == 0 ? "You catch a shrimp." : "You catch a trout.", 0);
			client.addMessage("Alice", alice[i], 2);
			clan.invoke(client, "Death Plateau", "Clanmate", "clan line " + (i + 1));
			client.addMessage("bob_the_great", i % 2 == 0 ? "wishes to trade with you." : "wishes to duel with you.", i % 2 == 0 ? 4 : 8);
			if (i < 3) {
				client.addMessage("Alice", "pm " + (i + 1), 3);
				client.addMessage("Alice", "reply " + (i + 1), 6);
				client.addMessage("Alice", "has logged in.", 5);
			}
		}
		client.addMessage("Someone", "anyone selling a whip?", 2);
		client.addMessage("Stranger", "buying gf", 2);
	}

	/** How many rows the chatbox lists: drawChat leaves rows * 14 + 7 in chatScrollHeight. */
	static int lineCount() {
		client.chatScrollOffset = 0;
		client.drawChat();
		return (client.chatScrollHeight - 7) / 14;
	}

	static void shot(File png) throws Exception {
		client.drawChat();
		client.drawChatBar();
		// The chatbox at (7, 0) and the tabs 135 px under its top, as on the game's own screen.
		int w = 519;
		int h = 135 + 23;
		int[] px = new int[w * h];
		java.util.Arrays.fill(px, 0x3E3529);
		int[] chat = client.areaChatback.data;
		for (int y = 0; y < 129; y++) {
			System.arraycopy(chat, y * 505, px, y * w + 7, 505);
		}
		int[] bar = client.areaBackbase1.data;
		for (int y = 0; y < 23; y++) {
			System.arraycopy(bar, y * 519, px, (135 + y) * w, 519);
		}
		CombatPreview.write(px, w, h, png);
		System.out.println("  drew " + png.getName());
	}

	static void resetMenu() {
		client.menuVisible = false;
		client.menuSize = 1;
		client.menuOption[0] = "Cancel";
		client.menuAction[0] = 1016;
	}

	static int row(String option) {
		for (int i = 0; i < client.menuSize; i++) {
			if (option.equals(client.menuOption[i])) {
				return i;
			}
		}
		throw new IllegalStateException("no menu row " + option);
	}

	static void setInt(String name, int value) throws Exception {
		Field f = Client.class.getDeclaredField(name);
		f.setAccessible(true);
		f.setInt(client, value);
	}

	static int getInt(String name) throws Exception {
		Field f = Client.class.getDeclaredField(name);
		f.setAccessible(true);
		return f.getInt(client);
	}
}
