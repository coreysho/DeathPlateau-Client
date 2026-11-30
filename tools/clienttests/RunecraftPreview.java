// Renders the Runecraft and Blast furnace plugins into PNGs, to be looked at.
//
// WHAT IS REAL AND WHAT IS NOT. The plugins, their overlays, the item loop the pouch counts are
// drawn from and the projection the scene marks go through are the shipped code, driven through a
// real PluginManager. What is built by hand is what they draw ON: there is no cache, so the ground
// is a flat colour, the locs are entries put on squares (SceneTesting), and an item's picture is a
// plain square (ItemSlotTesting). The furnace panel shows its text fallback, because there are no
// ore pictures without the cache; in game each entry is the item's picture with its count on it.
//
// Driven by tools/clienttests/run_runecraftpreview.py.
package jagex2.client.plugin.builtin;

import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

import jagex2.client.Client;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.SceneLoc;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.PixFont;

public class RunecraftPreview {

	static final int GROUND = 0x2A1C2E;

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		String which = args[1];
		PixFont small = awt(java.awt.Font.PLAIN, 11);
		PixFont normal = awt(java.awt.Font.PLAIN, 12);
		PixFont bold = awt(java.awt.Font.BOLD, 12);

		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		client.fontPlain11 = small;
		ItemSlotTesting.client = client;
		ItemSlotTesting.interfaces();
		PluginManager manager = new PluginManager(client, small, normal, bold);
		ItemSlotTesting.manager = manager;
		client.plugins = manager;
		manager.reload();
		String key = which.startsWith("furnace") ? "blast-furnace" : "runecraft";
		for (PluginManager.Entry entry : manager.getPlugins()) {
			if (entry.isEnabled() != entry.key.equals(key)) {
				manager.setEnabled(entry, entry.key.equals(key));
			}
		}
		manager.onClientTick(1);
		SceneTesting.build();

		int[] pixels;
		int width;
		int height;
		if (which.equals("pouches")) {
			int[] bag = { RunecraftData.POUCH[0], RunecraftData.POUCH[1], RunecraftData.POUCH_DEGRADED[2], RunecraftData.POUCH[3],
				RunecraftData.PURE_ESSENCE, RunecraftData.PURE_ESSENCE, RunecraftData.PURE_ESSENCE, RunecraftData.PURE_ESSENCE };
			ItemSlotTesting.objTable(bag);
			ItemSlotTesting.fill(ItemSlotTesting.BAG, bag, null);
			int[] lsb = { 0, 3, 9, 18 };
			int[] msb = { 2, 8, 17, 29 };
			for (int i = 0; i < 4; i++) {
				SceneTesting.varbit(RunecraftData.COUNT_VARBIT[i], RunecraftData.VARP_POUCHES, lsb[i], msb[i]);
			}
			ItemSlotTesting.sendVarp(RunecraftData.VARP_POUCHES, 3 | 2 << 3 | 5 << 9 | 12 << 18);
			ItemSlotTesting.sendVarp(RunecraftData.DEGRADE_VARP[1], 390);
			ItemSlotTesting.sendVarp(RunecraftData.DEGRADE_VARP[2], 650);
			ItemSlotTesting.sendVarp(RunecraftData.DEGRADE_VARP[3], 20);
			pixels = ItemSlotTesting.sidebar(ItemSlotTesting.INV_TAB);
			width = 190;
			height = 261;
		} else if (which.equals("abyss")) {
			int warp = 491;
			int generator = 625;
			for (int i = 0; i < RunecraftData.RIFT_ID.length && i < 4; i++) {
				SceneTesting.locType(RunecraftData.RIFT_ID[i], 2, 1, -1, null);
			}
			int[] forms = { 7156, 7158, 7161, 7165, 7168, 7164, 7154, 7164, 7168, 7165, 7161, 7158, 7159, 7160, 7162, 7163, 7166, 7167, 7169, 7170 };
			SceneTesting.locType(RunecraftData.OBSTACLE_ID[0], 3, 2, generator, forms);
			SceneTesting.locType(RunecraftData.OBSTACLE_ID[5], 3, 2, generator, new int[] { 7164, 7168, 7165, 7161, 7158, 7156 });
			SceneTesting.varbit(generator, warp, 18, 29);
			ItemSlotTesting.sendVarp(warp, 1 << 18);
			SceneTesting.putLoc(SceneLoc.LAYER_WALL_DECOR, 52, 47, RunecraftData.RIFT_ID[0], 0);
			SceneTesting.putLoc(SceneLoc.LAYER_WALL_DECOR, 54, 49, RunecraftData.RIFT_ID[1], 0);
			SceneTesting.putLoc(SceneLoc.LAYER_WALL_DECOR, 50, 47, RunecraftData.RIFT_ID[2], 0);
			SceneTesting.putLoc(SceneLoc.LAYER_WALL_DECOR, 55, 47, RunecraftData.RIFT_ID[3], 0);
			SceneTesting.putLoc(SceneLoc.LAYER_SCENERY, 48, 44, RunecraftData.OBSTACLE_ID[0], 0);
			SceneTesting.putLoc(SceneLoc.LAYER_SCENERY, 52, 50, RunecraftData.OBSTACLE_ID[5], 0);
			manager.onGameTick();
			pixels = ground(SceneTesting.W, SceneTesting.H);
			manager.renderOverlays(SceneTesting.W, SceneTesting.H, jagex2.client.plugin.Overlay.LAYER_SCENE);
			manager.renderOverlays(SceneTesting.W, SceneTesting.H, jagex2.client.plugin.Overlay.LAYER_SCREEN);
			width = SceneTesting.W;
			height = SceneTesting.H;
		} else {
			BlastFurnacePlugin p = (BlastFurnacePlugin) ItemSlotTesting.plugin("blast-furnace");
			p.showConveyorBelt = true;
			p.showBarDispenser = true;
			ItemSlotTesting.objTable(new int[] { BlastFurnacePlugin.COINS });
			int readings = 543;
			SceneTesting.varbit(BlastFurnacePlugin.VARBIT_DISPENSER, readings, 8, 9);
			SceneTesting.varbit(942, 545, 8, 15);
			SceneTesting.varbit(949, 547, 0, 7);
			SceneTesting.varbit(951, 547, 16, 23);
			SceneTesting.varbit(959, 549, 16, 23);
			ItemSlotTesting.sendVarp(readings, (which.equals("furnace-ready") ? 3 : 1) << 8);
			ItemSlotTesting.sendVarp(547, 26 | 13 << 16);
			ItemSlotTesting.sendVarp(549, 4 << 16);
			ItemSlotTesting.sendVarp(545, 28 << 8);
			SceneTesting.locType(BlastFurnacePlugin.CONVEYOR_BELT, 1, 1, -1, null);
			SceneTesting.locType(BlastFurnacePlugin.BAR_DISPENSER, 2, 1, -1, null);
			SceneTesting.putLoc(SceneLoc.LAYER_SCENERY, 52, 47, BlastFurnacePlugin.CONVEYOR_BELT, 0);
			SceneTesting.putLoc(SceneLoc.LAYER_SCENERY, 54, 50, BlastFurnacePlugin.BAR_DISPENSER, 0);
			// The Foreman has just been paid.
			int open = BlastFurnacePlugin.NPCCHAT[0];
			for (int id = open; id <= open + 4; id++) {
				Component com = new Component();
				com.id = id;
				Component.types[id] = com;
			}
			Component.types[open + 2].text = BlastFurnacePlugin.FOREMAN;
			Component.types[open + 3].text = BlastFurnacePlugin.PAID_LINE;
			client.chatInterfaceId = open;
			manager.onGameTick();
			client.chatInterfaceId = -1;
			for (int i = 0; i < 120; i++) {
				manager.onGameTick();
			}
			pixels = ground(SceneTesting.W, SceneTesting.H);
			manager.renderOverlays(SceneTesting.W, SceneTesting.H, jagex2.client.plugin.Overlay.LAYER_SCENE);
			manager.renderOverlays(SceneTesting.W, SceneTesting.H, jagex2.client.plugin.Overlay.LAYER_SCREEN);
			width = SceneTesting.W;
			height = SceneTesting.H;
		}
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, width, height, pixels, 0, width);
		ImageIO.write(image, "png", out);
		System.out.println("wrote " + out);
		System.exit(0);
	}

	static int[] ground(int w, int h) {
		int[] pixels = SceneTesting.pixels;
		java.util.Arrays.fill(pixels, GROUND);
		Pix2D.bind(w, h, pixels);
		return pixels;
	}

	/** PuzzlePreview's AWT-drawn font, which is package-private in jagex2.client. */
	static PixFont awt(int style, int size) throws Exception {
		Class<?> type = Class.forName("jagex2.client.PuzzlePreview$AwtFont");
		java.lang.reflect.Constructor<?> make = type.getDeclaredConstructor(int.class, int.class);
		make.setAccessible(true);
		return (PixFont) make.newInstance(style, size);
	}
}
