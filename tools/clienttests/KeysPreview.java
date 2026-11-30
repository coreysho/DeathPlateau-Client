// Renders the keys round into PNGs: Combat Level's decimal and next-level box on the real combat tab
// and Character Summary, its attack range under the real Wilderness level box, and Key Remapping's
// locked and unlocked chat line.
//
// WHAT IS REAL. The tabs and the Wilderness box are the client's own drawInterface over the cache's
// own interfaces, sprites and fonts (Engine-TS's packed data/pack/client, read, never written), with
// the decimal put there by the real plugin through Plugin.setTextSuffix and the box and range drawn
// by a real PluginManager through the real OverlayGraphics. The chat line is drawn as
// Client.drawChatback draws it - the same font, colours and offsets, with the words from
// PluginManager.chatInputText - on the cache's own chatback; the rest of the chatbox is not drawn.
//
// Driven by tools/clienttests/run_keyspreview.py.
package jagex2.client;

import java.io.File;

import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix8;

public class KeysPreview {

	static final int SIDE_W = 190;
	static final int SIDE_H = 261;

	/** combat_unarmed and questtab_summary, from pack/interface.pack. */
	static final int UNARMED = 5855;
	static final int SUMMARY = 27290;

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		File pack = new File(args.length > 1 ? args[1] : "../Engine-TS", "data/pack/client");
		CombatPreview.load(pack);
		if (CombatPreview.interfaces == null || CombatPreview.media == null) {
			throw new IllegalStateException("no cache at " + pack + ", so there is no combat tab to draw");
		}

		Client client = new Client();
		PuzzlePreview.set(client, "layout", Layout.fixed());
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		PluginManager manager = new PluginManager(client, CombatPreview.small, CombatPreview.normal, CombatPreview.bold);
		client.plugins = manager;
		manager.reload();
		Plugin combat = null;
		Plugin keys = null;
		for (PluginManager.Entry entry : manager.getPlugins()) {
			boolean want = entry.key.equals("combat-level") || entry.key.equals("key-remapping");
			if (entry.isEnabled() != want) {
				manager.setEnabled(entry, want);
			}
			if (entry.key.equals("combat-level")) {
				combat = CombatPreview.plugin(entry);
			} else if (entry.key.equals("key-remapping")) {
				keys = CombatPreview.plugin(entry);
			}
		}
		if (combat == null || keys == null) {
			throw new IllegalStateException("Combat Level or Key Remapping is not loaded, so nothing was drawn");
		}

		// Attack 60, Strength 70, Defence 50, Hitpoints 65, Ranged 40, Prayer 43, Magic 55: 76.25.
		int[] levels = { 60, 50, 70, 65, 40, 43, 55 };
		System.arraycopy(levels, 0, client.skillBaseLevel, 0, levels.length);
		Client.localPlayer.field1675 = 76;
		client.tabInterfaceId[0] = UNARMED;
		client.tabInterfaceId[2] = SUMMARY;

		// The weapon's name, which the server puts in the tab's "%1" title (as CombatPreview.tab does).
		Component unarmed = Component.get(UNARMED);
		for (int i = 0; i < unarmed.children.length; i++) {
			Component child = Component.get(unarmed.children[i]);
			if (child != null && child.type == 4 && "%1".equals(child.text)) {
				child.text = "Unarmed";
			}
		}

		// 1 and 2. The combat tab: the decimal, then the cursor on it.
		client.selectedTab = 0;
		hover(client, manager, -1, -1);
		side(client, manager, UNARMED, new File(out, "combatlevel-tab.png"));
		hover(client, manager, 95, 30);
		side(client, manager, UNARMED, new File(out, "combatlevel-tab-hover.png"));

		// 3. The Character Summary, the server's whole number with the decimal after it, hovered.
		Component number = Component.get(27324);
		number.text = "76";
		Component name = Component.get(27318); // questtab_summary:name, which the server fills
		if (name != null) {
			name.text = "Tester";
		}
		client.selectedTab = 2;
		hover(client, manager, 45, 92);
		side(client, manager, SUMMARY, new File(out, "combatlevel-summary-hover.png"));
		hover(client, manager, -1, -1);

		// 4 and 5. The Wilderness level 12 at 3611, and a long range at level 56.
		client.sceneBaseTileX = 3000;
		client.sceneBaseTileZ = 3500;
		Client.localPlayer.field1157 = (3100 - 3000) << 7;
		Client.localPlayer.field1158 = (3611 - 3500) << 7;
		Client.localPlayer.field1675 = 52;
		client.viewportOverlayInterfaceId = 193;
		view(client, manager, new File(out, "combatlevel-wilderness.png"));
		client.sceneBaseTileZ = 3900;
		Client.localPlayer.field1158 = (3967 - 3900) << 7;
		Client.localPlayer.field1675 = 126;
		view(client, manager, new File(out, "combatlevel-wilderness-56.png"));
		client.viewportOverlayInterfaceId = -1;

		// 6 and 7. The chat line, locked and then typing.
		chat(client, manager, new File(out, "keyremapping-chat-locked.png"));
		java.lang.reflect.Field typing = keys.getClass().getDeclaredField("typing");
		typing.setAccessible(true);
		typing.setBoolean(keys, true);
		client.chatTyped = "Anyone for Castle Wars";
		chat(client, manager, new File(out, "keyremapping-chat-typing.png"));
		System.exit(0);
	}

	static void hover(Client client, PluginManager manager, int x, int y) {
		client.mouseX = x < 0 ? -1 : 547 + x;
		client.mouseY = y < 0 ? -1 : 205 + y;
		manager.onClientTick(1);
	}

	/** A side tab as the client draws it, with the plugins' sidebar layer over it. */
	static void side(Client client, PluginManager manager, int id, File png) throws Exception {
		int[] pixels = new int[SIDE_W * SIDE_H];
		Pix2D.bind(SIDE_W, SIDE_H, pixels);
		try {
			new Pix8(CombatPreview.media, "invback", 0).plotSprite(0, 0);
		} catch (Exception noBack) {
			java.util.Arrays.fill(pixels, 0x3E3529);
		}
		Component root = Component.get(id);
		client.drawInterface(0, 0, root, 0);
		manager.renderOverlays(SIDE_W, SIDE_H, Overlay.LAYER_SIDEBAR);
		CombatPreview.write(pixels, SIDE_W, SIDE_H, png);
	}

	/** The game view with the overlay interface, as Client draws the Wilderness box, and the screen layer. */
	static void view(Client client, PluginManager manager, File png) throws Exception {
		int w = 512;
		int h = 334;
		int[] pixels = new int[w * h];
		for (int i = 0; i < pixels.length; i++) {
			pixels[i] = (i / w) > 250 ? 0x2A3F1C : 0x3C5A28;
		}
		Pix2D.bind(w, h, pixels);
		client.drawInterface(0, 0, Component.get(client.viewportOverlayInterfaceId), 0);
		manager.renderOverlays(w, h, Overlay.LAYER_SCREEN);
		// the bottom-right corner, where the box is, at twice the size so the text can be read
		int cw = 160;
		int ch = 110;
		int[] crop = new int[cw * 2 * ch * 2];
		for (int y = 0; y < ch * 2; y++) {
			for (int x = 0; x < cw * 2; x++) {
				crop[y * cw * 2 + x] = pixels[(h - ch + y / 2) * w + (w - cw + x / 2)];
			}
		}
		CombatPreview.write(crop, cw * 2, ch * 2, png);
	}

	/** The chatbox's input line, at Client.drawChatback's offsets (CHAT_W x CHAT_H, the line at CHAT_H - 6). */
	static void chat(Client client, PluginManager manager, File png) throws Exception {
		int w = 505; // Client.CHAT_W
		int h = 129; // Client.CHAT_H
		int[] pixels = new int[w * h];
		Pix2D.bind(w, h, pixels);
		try {
			new Pix8(CombatPreview.media, "chatback", 0).plotSprite(0, 0);
		} catch (Exception noBack) {
			java.util.Arrays.fill(pixels, 0xD3C3A3);
		}
		String who = Client.localPlayer.name;
		int inputX = 4;
		CombatPreview.normal.drawString(inputX, 0, h - 6, who + ":");
		CombatPreview.normal.drawString(inputX + CombatPreview.normal.stringWidTag(who + ": ") + 2, 255, h - 6,
			manager.chatInputText(client.chatTyped));
		Pix2D.hline(0, 0, h - 19, w); // Client.CHAT_LOG_H
		CombatPreview.write(pixels, w, h, png);
	}
}
