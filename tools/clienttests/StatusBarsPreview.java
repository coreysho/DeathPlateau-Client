// Renders the Status bars beside the inventory to PNGs: hitpoints and prayer with a shark hovered,
// the same poisoned at 95 hitpoints where the shark would overheal and with a prayer on, and run
// energy and special attack with an energy potion hovered - then the three side by side at twice
// the size, for looking at.
//
// WHAT IS REAL. The bars are the shipped StatusBarsPlugin overlay, drawn by a real PluginManager
// through the real OverlayGraphics onto a 190x261 sidebar raster, from levels, varps, a hover and a
// poison splat the real PluginContext reads back off a Client. The heals are the generated Item
// stats table's. The fonts, the inventory background and the skill icons are the game's, read from
// ../Engine-TS/data/pack/client when it is there (PricesPreview.fonts), so a number too wide for a
// bar is too wide here too.
//
// WHAT IS BUILT. The bag, made to inventory.if's shape (x 16, y 8, 4 by 7, margins 10 and 4), with
// plain squares for the items; and the Options tab's run icon component, given the cache's own
// picture (i474_677), since there is no interface cache here.
//
// Driven by tools/clienttests/run_statusbarspreview.py.
package jagex2.client;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;

import javax.imageio.ImageIO;

import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix8;
import jagex2.io.Jagfile;

public class StatusBarsPreview {

	static final int SHARK = 385;
	static final int PRAYER_POTION = 2434;
	static final int ENERGY_POTION = 3008;
	static final int RUNE_SCIMITAR = 1333;
	static final int W = 190;
	static final int H = 261;

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		File engine = new File(args.length > 1 ? args[1] : "../Engine-TS");
		File pack = new File(engine, "data/pack/client");
		PricesPreview.fonts(pack);
		File media = new File(pack, "media");
		if (media.isFile()) {
			Component.imageCache = new jagex2.datastruct.LruCache(50000);
			Component.media = new Jagfile(Files.readAllBytes(media.toPath()));
		}

		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Lord Fooby";
		for (int i = 0; i < client.skillLevel.length; i++) {
			client.skillLevel[i] = 99;
			client.skillBaseLevel[i] = 99;
		}
		interfaces();
		client.tabInterfaceId[3] = 3213;
		client.selectedTab = 3;

		PluginManager manager = new PluginManager(client, PricesPreview.small, PricesPreview.normal, PricesPreview.bold);
		client.plugins = manager;
		manager.reload();
		for (PluginManager.Entry entry : manager.getPlugins()) {
			boolean want = entry.key.equals("status-bars");
			if (entry.isEnabled() != want) {
				manager.setEnabled(entry, want);
			}
		}
		PluginManager.Entry bars = null;
		for (PluginManager.Entry entry : manager.getPlugins()) {
			if (entry.key.equals("status-bars")) {
				bars = entry;
			}
		}

		// 1. hitpoints 60 of 99, prayer 52 of 70, pointing at a shark
		client.skillLevel[3] = 60;
		client.skillBaseLevel[5] = 70;
		client.skillLevel[5] = 52;
		int[] one = frame(client, manager, 0, new File(out, "statusbars-shark.png"));

		// 2. poisoned at 95 of 99, so the shark would overheal; a prayer on
		client.skillLevel[3] = 95;
		client.varps[83] = 1;
		Client.loopCycle += 10;
		Client.localPlayer.field1178[0] = 2;
		Client.localPlayer.field1177[0] = 6;
		Client.localPlayer.field1179[0] = Client.loopCycle + 1 + 70;
		int[] two = frame(client, manager, 0, new File(out, "statusbars-poison.png"));
		client.varps[83] = 0;

		// 3. run energy and special attack, pointing at an energy potion
		PricesPreview.setPlugin(bars, "leftBarMode", "Run energy");
		PricesPreview.setPlugin(bars, "rightBarMode", "Special attack");
		client.runenergy = 61;
		client.varps[300] = 1000;
		client.varpSent[300] = true;
		int[] three = frame(client, manager, 6, new File(out, "statusbars-run-spec.png"));

		// the three side by side, doubled, to look at
		int gap = 8;
		int zoom = 2;
		int cw = (W * 3 + gap * 2) * zoom;
		int ch = H * zoom;
		BufferedImage sheet = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_RGB);
		int[][] shots = { one, two, three };
		for (int s = 0; s < 3; s++) {
			for (int y = 0; y < ch; y++) {
				for (int x = 0; x < W * zoom; x++) {
					sheet.setRGB(s * (W + gap) * zoom + x, y, shots[s][(y / zoom) * W + x / zoom]);
				}
			}
		}
		File all = new File(out, "statusbars-preview.png");
		ImageIO.write(sheet, "png", all);
		System.out.println("wrote " + all);
		System.out.println("icons " + (Component.media != null ? "from the cache" : "missing"));
		System.exit(0);
	}

	static int[] frame(Client client, PluginManager manager, int slot, File png) throws Exception {
		int[] pixels = new int[W * H];
		Pix2D.bind(W, H, pixels);
		java.util.Arrays.fill(pixels, 0x3E3529);
		if (PricesPreview.media != null) {
			try {
				new Pix8(PricesPreview.media, "invback", 0).plotSprite(0, 0);
			} catch (Exception none) {
				// the plain colour then
			}
		}
		Component inv = Component.types[3214];
		for (int cell = 0; cell < 28; cell++) {
			if (inv.invSlotObjId[cell] > 0) {
				int x = 16 + (inv.marginX + 32) * (cell % 4);
				int y = 8 + (inv.marginY + 32) * (cell / 4);
				Pix2D.fillRect(32, y, 0x6B5B3E, 32, x);
				Pix2D.drawRect(y, 32, 0x0E0C09, x, 32);
			}
		}
		client.hoveredItemCom = 3214;
		client.hoveredItemSlot = slot;
		client.hoveredItemArea = 1;
		int mouseX = 547 + 16 + (inv.marginX + 32) * (slot % 4) + 16;
		int mouseY = 205 + 8 + (inv.marginY + 32) * (slot / 4) + 16;
		client.mouseX = mouseX;
		client.mouseY = mouseY;
		Client.loopCycle++;
		manager.onClientTick(Client.loopCycle);
		manager.renderOverlays(W, H, Overlay.LAYER_SIDEBAR);
		Pix2D.fillRect(3, mouseY - 205 - 1, 0xFFFF00, 3, mouseX - 547 - 1);
		PricesPreview.write(pixels, W, H, png);
		return pixels.clone();
	}

	static void interfaces() {
		Component.types = new Component[25000];
		Component.data = new byte[25000][];
		Component inv = PricesPreview.grid(3214, 4, 7, 10, 28);
		inv.marginY = 4;
		Component root = new Component();
		root.id = 3213;
		root.type = 0;
		root.width = W;
		root.height = H;
		root.children = new int[] { 3214 };
		root.childX = new int[] { 16 };
		root.childY = new int[] { 8 };
		Component.types[3213] = root;
		int[] bag = { SHARK, SHARK, PRAYER_POTION, RUNE_SCIMITAR, SHARK, SHARK, ENERGY_POTION, 0, SHARK, SHARK, 0, 0, 0, 0, 0, 0,
			0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0 };
		for (int i = 0; i < bag.length; i++) {
			inv.invSlotObjId[i] = bag[i] == 0 ? 0 : bag[i] + 1;
			inv.invSlotObjCount[i] = bag[i] == 0 ? 0 : 1;
		}
		// options:run_icon, with the picture options.if gives it
		Component run = new Component();
		run.id = 22216;
		run.type = 5;
		run.graphic = Component.imageCache == null ? null : Component.getImage(0, "i474_677");
		Component.types[22216] = run;
	}
}
