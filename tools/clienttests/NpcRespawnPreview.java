// Renders the Npc indicators respawn timers into a PNG.
//
// WHAT IS REAL IN THIS PICTURE. The timers are drawn by the shipped plugin's own overlay, started by
// a real PluginManager and rendered through the real OverlayGraphics, with the camera pointed down a
// flat, empty scene so tiles project as they would in game. The deaths go in through the manager's
// onNpcDespawned, the way the client's npc update hands them over, against a small spawn table of
// the preview's own so the spawns sit in view. Not real: the fonts are AWT ones standing in for the
// cache's (HunterPreview's), the ground is a flat colour, and there are no models.
//
// Driven by tools/clienttests/run_npcrespawnpreview.py.
package jagex2.client.plugin.builtin;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Arrays;

import jagex2.client.Client;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginManager;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix3D;

public class NpcRespawnPreview {

	static final int W = 512;
	static final int H = 334;
	static final int MID_X = 64;
	static final int MID_Z = 64;
	static final int GROUND = 0x4E5F35;

	static Client client;
	static PluginManager manager;

	public static void main(String[] args) throws Exception {
		File dir = new File(args[0]);
		client = new Client();
		client.levelHeightmap = new int[4][105][105];
		client.levelTileFlags = new byte[4][104][104];
		client.currentLevel = 0;
		client.cameraPitch = 230;
		client.cameraYaw = 0;
		client.cameraX = MID_X * 128 + 128;
		client.cameraZ = MID_Z * 128 + 64 - 1500;
		client.cameraY = -1100;
		client.ingame = true;
		client.sceneBaseTileX = 3136;
		client.sceneBaseTileZ = 3136;
		Field layout = Client.class.getDeclaredField("layout");
		layout.setAccessible(true);
		layout.set(client, jagex2.client.Layout.fixed());
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		Client.localPlayer.field1157 = MID_X * 128;
		Client.localPlayer.field1158 = MID_Z * 128;
		Pix3D.zoom = 512;
		Pix3D.centerX = W / 2;
		Pix3D.centerY = H / 2;
		manager = new PluginManager(client, new HunterPreview.AwtFont(java.awt.Font.PLAIN, 11),
			new HunterPreview.AwtFont(java.awt.Font.PLAIN, 12), new HunterPreview.AwtFont(java.awt.Font.BOLD, 12));
		manager.reload();

		PluginManager.Entry entry = null;
		for (PluginManager.Entry e : manager.getPlugins()) {
			manager.setEnabled(e, e.key.equals("npc-indicators"));
			if (e.key.equals("npc-indicators")) {
				entry = e;
			}
		}
		Field f = PluginManager.Entry.class.getDeclaredField("plugin");
		f.setAccessible(true);
		NpcIndicatorsPlugin p = (NpcIndicatorsPlugin) f.get(entry);
		final long[] now = { 1_800_000_000_000L };
		p.respawnClock = new TimersPlugin.Clock() {

			long now() {
				return now[0];
			}
		};
		// World 3200,3200 is scene tile 64,64. Two goblin spawns side by side, a cow, and a 3x3.
		p.respawns = new NpcRespawnTimers(new String[] {
			"10 50 7 1 3197,3201,0 3199,3201,0",
			"11 30 7 1 3203,3199,0",
			"12 100 20 3 3196,3195,0",
		}, new int[0][]);
		set(entry, "names", "Goblin=FF0000, Giant mole=00FFFF");
		set(entry, "respawnTimer", "true");
		set(entry, "respawnFor", NpcIndicatorsPlugin.RESPAWN_EVERY);

		// Two goblins killed on the same tile, ten seconds apart: two spawns, two times.
		manager.onNpcDespawned(10, "Goblin", true, MID_X - 2, MID_Z + 1);
		now[0] += 10_000;
		manager.onNpcDespawned(10, "Goblin", true, MID_X - 2, MID_Z + 1);
		// An unmarked cow, timed in the plugin's own green because the setting is "every npc".
		manager.onNpcDespawned(11, "Cow", true, MID_X + 4, MID_Z - 1);
		// A marked 3x3 that died a chase away from where it comes back.
		manager.onNpcDespawned(12, "Giant mole", true, MID_X - 1, MID_Z - 3);
		now[0] += 4_000;

		int[] pixels = new int[W * H];
		Arrays.fill(pixels, GROUND);
		Pix2D.bind(W, H, pixels);
		manager.renderOverlays(W, H, Overlay.LAYER_SCENE);
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);
		HunterPreview.write(pixels, new File(dir, "npc-respawn.png"));
		System.exit(0);
	}

	static void set(PluginManager.Entry entry, String key, String value) {
		for (PluginConfig.Item item : entry.getConfig().getItems()) {
			if (item.key.equals(key)) {
				entry.getConfig().set(item, value);
				return;
			}
		}
		throw new IllegalStateException("no setting " + key);
	}
}
