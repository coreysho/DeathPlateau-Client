// Renders the chatbox with Chat colour, Chat filter and Chat history on, into PNGs.
//
// WHAT IS REAL. The chatbox is the shipped Client.drawChat, drawing the client's own chat buffer
// in the game's own fonts and its own chatback, scrollbar and crown sprites (Engine-TS's packed
// data/pack/client, read, never written), with the real plugins answering through a real
// PluginManager. The lines go in through Client.addMessage, as the server's would. The menus are
// the client's own showContextMenu and drawMenu over a line and over a button under the chatbox.
//
// Driven by tools/clienttests/run_chatpreview.py.
package jagex2.client;

import java.awt.image.BufferedImage;
import java.io.File;

import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginManager;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix8;
import jagex2.graphics.PixMap;

public class ChatPreview {

	static final int W = 505;
	static final int H = 129;

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		File pack = new File(args.length > 1 ? args[1] : "../Engine-TS", "data/pack/client");
		CombatPreview.load(pack);
		if (CombatPreview.media == null) {
			throw new IllegalStateException("no packed cache at " + pack + ", so there is no chatbox to draw");
		}

		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Lord Fooby";
		client.fontPlain11 = CombatPreview.small;
		client.fontPlain12 = CombatPreview.normal;
		client.fontBold12 = CombatPreview.bold;
		byte[] index = CombatPreview.media.read("index.dat", null);
		client.imageChatback = new Pix8(CombatPreview.media.read("chatback.dat", null), index, 0);
		byte[] scrollbar = CombatPreview.media.read("scrollbar.dat", null);
		client.imageScrollbar0 = new Pix8(scrollbar, index, 0);
		client.imageScrollbar1 = new Pix8(scrollbar, index, 1);
		byte[] icons = CombatPreview.media.read("mod_icons.dat", null);
		for (int i = 0; i < client.imageModIcons.length; i++) {
			try {
				client.imageModIcons[i] = new Pix8(icons, index, i);
			} catch (Exception missing) {
				client.imageModIcons[i] = null;
			}
		}
		client.areaChatback = new PixMap(H, client, W);
		client.areaViewport = new PixMap(4, client, 4);
		client.graphics = new BufferedImage(765, 503, BufferedImage.TYPE_INT_RGB).createGraphics();
		client.friendName[0] = "Alice";
		client.friendCount = 1;

		PluginManager manager = new PluginManager(client, CombatPreview.small, CombatPreview.normal, CombatPreview.bold);
		client.plugins = manager;
		manager.reload();
		Plugin colour = null;
		Plugin filter = null;
		for (PluginManager.Entry entry : manager.getPlugins()) {
			boolean want = entry.key.equals("chat-history");
			if (entry.isEnabled() != want) {
				manager.setEnabled(entry, want);
			}
			if (entry.key.equals("chat-color")) {
				colour = CombatPreview.plugin(entry);
			} else if (entry.key.equals("chat-filter")) {
				filter = CombatPreview.plugin(entry);
			}
		}
		if (colour == null || filter == null) {
			throw new IllegalStateException("Chat colour or Chat filter is not loaded, so nothing was drawn");
		}

		lines(client);
		shot(client, new File(out, "chat-plain.png"));
		client.chatScrollOffset = 4 * 14;                  // the older lines, game messages among them
		shot(client, new File(out, "chat-plain-older.png"));
		client.chatScrollOffset = 0;

		// 2. Chat colour on, a colour picked for every kind and name.
		enable(manager, "chat-color");
		set(colour, "opaquePublicChat", "1E7A1E");
		set(colour, "opaqueUsername", "7A3E00");
		set(colour, "opaquePublicFriendUsernames", "C000C0");
		set(colour, "opaquePlayerUsername", "006060");
		set(colour, "opaquePrivateMessageReceived", "0050C0");
		set(colour, "opaquePrivateMessageSent", "A00000");
		set(colour, "opaquePrivateUsernames", "404040");
		set(colour, "opaqueClanMessage", "6A00A0");
		set(colour, "opaqueClanChatChannelName", "C05000");
		set(colour, "opaqueClanChatUsernames", "007070");
		set(colour, "opaqueTradeRequest", "B00060");
		set(colour, "opaqueGameMessage", "004080");
		set(colour, "opaqueExamine", "806000");
		shot(client, new File(out, "chat-colours.png"));
		client.chatScrollOffset = 4 * 14;
		shot(client, new File(out, "chat-colours-older.png"));
		client.chatScrollOffset = 0;

		// 3. Chat filter on as well: a word censored, a repeated line collapsed.
		enable(manager, "chat-filter");
		set(filter, "filteredWords", "scam");
		set(filter, "collapseGameChat", "true");
		for (int i = 0; i < 100; i++) {
			client.messageText[i] = null;
		}
		client.addMessage("Someone", "dont fall for the scam at the bank", 2);
		client.addMessage("", "You catch a shrimp.", 0);
		client.addMessage("", "You catch a shrimp.", 0);
		client.addMessage("", "You catch a shrimp.", 0);
		client.addMessage("", "You catch a shrimp.", 0);
		client.addMessage("Alice", "scam alert, ignore him", 2);
		shot(client, new File(out, "chat-filter.png"));

		// 4 and 5. The right-click menus: Copy to clipboard on a line, Clear history on Public.
		lines(client);
		client.menuSize = 1;
		client.menuOption[0] = "Cancel";
		client.menuAction[0] = 1016;
		client.handleChatMouseInput(60, 110 - 7 + 4 - 3 - 14);
		sortMenu(client);
		client.mouseClickX = 7 + 60;
		client.mouseClickY = 345 + 110 - 7 + 4 - 3 - 14;
		client.showContextMenu();
		shot(client, new File(out, "chat-copy-menu.png"));
		client.menuVisible = false;
		client.menuSize = 1;
		java.lang.reflect.Method tab = Client.class.getDeclaredMethod("addPluginChatTabOptions", int.class);
		tab.setAccessible(true);
		tab.invoke(client, 2);
		client.mouseClickX = 5 + 2 * 66 + 28;
		client.mouseClickY = 492;
		client.showContextMenu();
		System.out.println("Public's menu: " + client.menuSize + " rows, visible " + client.menuVisible);
		shot(client, new File(out, "chat-clear-menu.png"));
		System.exit(0);
	}

	static void lines(Client client) throws Exception {
		for (int i = 0; i < 100; i++) {
			client.messageText[i] = null;
		}
		client.addMessage("", "Welcome to Death Plateau.", 0);
		client.addMessage("", "@sh1@@or1@Rare drop!@sh0@@bla@ @cr3@@dbl@Alice@bla@ received @dre@Abyssal whip@bla@.", 0);
		java.lang.reflect.Method examine = Client.class.getDeclaredMethod("addExamineMessage", String.class);
		examine.setAccessible(true);
		examine.invoke(client, "A razor sharp sword.");
		client.addMessage("bob_the_great", "wishes to trade with you.", 4);
		java.lang.reflect.Method clan = Client.class.getDeclaredMethod("addClanMessage", String.class, String.class, String.class);
		clan.setAccessible(true);
		clan.invoke(client, "Death Plateau", "@cr2@Clanmate", "gl everyone");
		client.addMessage("Alice", "meet me at the bank", 3);
		client.addMessage("Alice", "on my way", 6);
		client.addMessage("Someone", "anyone selling a whip?", 2);
		client.addMessage("Alice", "i have one", 2);
		client.addMessage("@cr1@Lord Fooby", "how much?", 2);
	}

	/**
	 * Client.handleInput's sort, which runs after the rows are built and which this preview does not
	 * call (it would want a whole scene): rows over 1000 - Cancel, and a plugin's chat row - sink
	 * below the line's own. Copied rather than called, so it is the one stand-in here.
	 */
	static void sortMenu(Client c) {
		boolean done = false;
		while (!done) {
			done = true;
			for (int i = 0; i < c.menuSize - 1; i++) {
				if (c.menuAction[i] < 1000 && c.menuAction[i + 1] > 1000) {
					String o = c.menuOption[i];
					c.menuOption[i] = c.menuOption[i + 1];
					c.menuOption[i + 1] = o;
					int a = c.menuAction[i];
					c.menuAction[i] = c.menuAction[i + 1];
					c.menuAction[i + 1] = a;
					done = false;
				}
			}
		}
	}

	static void enable(PluginManager manager, String key) {
		for (PluginManager.Entry entry : manager.getPlugins()) {
			if (entry.key.equals(key) && !entry.isEnabled()) {
				manager.setEnabled(entry, true);
			}
		}
	}

	static void set(Plugin plugin, String field, String value) throws Exception {
		java.lang.reflect.Field f = plugin.getClass().getDeclaredField(field);
		f.setAccessible(true);
		if (f.getType() == boolean.class) {
			f.setBoolean(plugin, Boolean.parseBoolean(value));
		} else {
			f.set(plugin, value);
		}
	}

	static void shot(Client client, File png) throws Exception {
		client.drawChat();
		CombatPreview.write(client.areaChatback.data.clone(), W, H, png);
		System.out.println("drew " + png.getName());
	}
}
