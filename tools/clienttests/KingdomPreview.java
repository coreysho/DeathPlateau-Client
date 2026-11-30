// Renders the Kingdom of Miscellania box and the Warriors' Guild boxes on the info box row, with
// their tooltips, into PNGs.
//
// WHAT IS REAL. The row and the boxes are the shipped code: a real PluginManager draws the two real
// plugins' boxes through the real OverlayGraphics in the game's own fonts (Engine-TS's packed
// data/pack/client, read, never written), fed through the client's own varp code and inventory
// component. What is not real is the items' pictures: a headless run has no model cache to build an
// item icon from, so each box is given a plain stand-in the size of one.
//
// Driven by tools/clienttests/run_kingdompreview.py.
package jagex2.client;

import java.io.File;

import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;

public class KingdomPreview {

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		File pack = new File(args.length > 1 ? args[1] : "../Engine-TS", "data/pack/client");
		CombatPreview.load(pack);

		Client client = new Client();
		PuzzlePreview.set(client, "layout", Layout.fixed());
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		PluginManager manager = new PluginManager(client, CombatPreview.small, CombatPreview.normal, CombatPreview.bold);
		client.plugins = manager;
		manager.reload();
		Plugin kingdom = null;
		Plugin guild = null;
		for (PluginManager.Entry entry : manager.getPlugins()) {
			boolean want = entry.key.equals("kingdom") || entry.key.equals("warriors-guild");
			if (entry.isEnabled() != want) {
				manager.setEnabled(entry, want);
			}
			if (entry.key.equals("kingdom")) {
				kingdom = CombatPreview.plugin(entry);
			} else if (entry.key.equals("warriors-guild")) {
				guild = CombatPreview.plugin(entry);
			}
		}
		if (kingdom == null || guild == null) {
			throw new IllegalStateException("Kingdom of Miscellania or Warriors' Guild is not loaded, so nothing was drawn");
		}

		// 1 and 2. In the castle courtyard: 1,234,567 in the coffer and 64/127 approval, both sent.
		client.sceneBaseTileX = 2480;
		client.sceneBaseTileZ = 3820;
		Client.localPlayer.routeTileX[0] = 2530 - 2480;
		Client.localPlayer.routeTileZ[0] = 3860 - 3820;
		varp(client, 362, 1234567);
		varp(client, 361, 64 << 18);
		manager.onGameTick();
		standIns(manager);
		CombatPreview.scene(manager, new File(out, "kingdom-box.png"), -1, -1);
		CombatPreview.scene(manager, new File(out, "kingdom-tooltip.png"), 130 + 17, 6 + 14);

		// 3. Approval not sent: what Ghrim said a week ago, aged.
		java.util.Arrays.fill(client.varpSent, false);
		client.varpSent[362] = true;
		java.lang.reflect.Field f = kingdom.getClass().getDeclaredField("approvalExact");
		f.setAccessible(true);
		f.setBoolean(kingdom, false);
		java.lang.reflect.Field day = kingdom.getClass().getDeclaredField("approvalDay");
		day.setAccessible(true);
		day.setInt(kingdom, day.getInt(kingdom) - 7);
		java.lang.reflect.Field a = kingdom.getClass().getDeclaredField("approval");
		a.setAccessible(true);
		a.setInt(kingdom, 127);
		manager.onGameTick();
		CombatPreview.scene(manager, new File(out, "kingdom-estimate-tooltip.png"), 130 + 17, 6 + 14);

		// 4 and 5. The Warriors' Guild's top floor, 45 seconds into the minute, 340 tokens.
		client.currentLevel = 2;
		client.sceneBaseTileX = 2800;
		client.sceneBaseTileZ = 3500;
		Client.localPlayer.routeTileX[0] = 2855 - 2800;
		Client.localPlayer.routeTileZ[0] = 3546 - 3500;
		Component inv = Component.get(3214);
		if (inv == null || inv.invSlotObjId == null) {
			inv = new Component();
			inv.id = 3214;
			inv.type = 2;
			inv.width = 4;
			inv.height = 7;
			inv.invSlotObjId = new int[28];
			inv.invSlotObjCount = new int[28];
			inv.invSlotOffsetX = new int[20];
			inv.invSlotOffsetY = new int[20];
			Component.types[3214] = inv;
		}
		inv.invSlotObjId[0] = 8164 + 1;
		inv.invSlotObjCount[0] = 340;
		manager.onChatMessage("", "10 of your tokens crumble away.", 0);
		manager.onChatMessage("", "The cyclopes will drop a Rune defender for you.", 0);
		for (int i = 0; i < 75; i++) {
			manager.onGameTick();
		}
		standIns(manager);
		CombatPreview.scene(manager, new File(out, "warriorsguild-boxes.png"), -1, -1);
		CombatPreview.scene(manager, new File(out, "warriorsguild-tokens-tooltip.png"), 130 + 17, 6 + 14);
		// 6. Out of tokens: the timer red, the time until you are moved.
		inv.invSlotObjId[0] = 0;
		inv.invSlotObjCount[0] = 0;
		manager.onChatMessage("", "You have run out of tokens. You have one minute before you are removed from the room.", 0);
		manager.onGameTick();
		CombatPreview.scene(manager, new File(out, "warriorsguild-timer-tooltip.png"), 130 + 37 + 17, 6 + 14);
		System.exit(0);
	}

	static void varp(Client client, int id, int value) throws Exception {
		if (jagex2.config.VarpType.field1507 == null || jagex2.config.VarpType.field1507.length < Client.VARP_COUNT) {
			jagex2.config.VarpType.field1507 = new jagex2.config.VarpType[Client.VARP_COUNT];
			for (int i = 0; i < Client.VARP_COUNT; i++) {
				jagex2.config.VarpType.field1507[i] = new jagex2.config.VarpType();
			}
		}
		java.lang.reflect.Method m = Client.class.getDeclaredMethod("applyVarp", int.class, int.class);
		m.setAccessible(true);
		m.invoke(client, id, value);
	}

	static void standIns(PluginManager manager) throws Exception {
		for (InfoBox box : CombatPreview.boxes(manager)) {
			box.setIcon(CombatPreview.standIn());
		}
	}
}
