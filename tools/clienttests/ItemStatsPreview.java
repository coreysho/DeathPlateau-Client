// Renders the Item stats box to PNGs: a shark at 95 hitpoints, a Saradomin brew, a scimitar
// against the whip being worn, each under Item prices' box as they stack in game, and a two-handed
// sword with Item prices off.
//
// WHAT IS REAL. The boxes are the shipped ItemStatsPlugin and ItemPricesPlugin overlays, drawn by a
// real PluginManager through the real OverlayGraphics, from a hover, levels, run energy and worn
// items the real PluginContext reads back off a Client. The numbers are the generated table's. The
// fonts and the inventory background are the game's, read from ../Engine-TS/data/pack/client when
// it is there (PricesPreview.fonts), so a box that overflows the sidebar overflows here too.
//
// WHAT IS BUILT. The bag, made to the content's shape by PricesPreview's helpers, with plain squares
// for the items, and an obj table holding just the names and store values the price box needs.
//
// Driven by tools/clienttests/run_itemstatspreview.py.
package jagex2.client;

import java.io.File;
import java.nio.charset.StandardCharsets;

import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.config.ObjType;
import jagex2.dash3d.ClientPlayer;
import jagex2.io.Packet;

public class ItemStatsPreview {

	static final int SHARK = 385;
	static final int SARADOMIN_BREW = 6685;
	static final int RUNE_SCIMITAR = 1333;
	static final int WHIP = 4151;
	static final int DRAGON_2H = 7158;
	static final int RUNE_KITESHIELD = 1201;
	static final int ENERGY_POTION = 3008;

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		File engine = new File(args.length > 1 ? args[1] : "../Engine-TS");
		PricesPreview.fonts(new File(engine, "data/pack/client"));

		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Lord Fooby";
		for (int i = 0; i < client.skillLevel.length; i++) {
			client.skillLevel[i] = 99;
			client.skillBaseLevel[i] = 99;
		}
		client.skillLevel[3] = 95;           // hitpoints: hurt, so the shark is capped part way
		client.runenergy = 95;
		objTable();
		interfaces();

		PluginManager manager = new PluginManager(client, PricesPreview.small, PricesPreview.normal, PricesPreview.bold);
		client.plugins = manager;
		manager.reload();
		PluginManager.Entry prices = null;
		for (PluginManager.Entry entry : manager.getPlugins()) {
			boolean want = entry.key.equals("item-prices") || entry.key.equals("item-stats");
			if (entry.isEnabled() != want) {
				manager.setEnabled(entry, want);
			}
			if (entry.key.equals("item-prices")) {
				prices = entry;
			}
		}

		// 1. a shark at 95 of 99 hitpoints, under the price box
		PricesPreview.sidebar(client, manager, 0, 547 + 30, 205 + 22, new File(out, "itemstats-shark.png"));
		// 2. a Saradomin brew: six lines, boosts in green and drains in red
		PricesPreview.sidebar(client, manager, 1, 547 + 70, 205 + 22, new File(out, "itemstats-brew.png"));
		// 3. a scimitar against the whip being worn, at the right edge where both boxes flip
		PricesPreview.sidebar(client, manager, 3, 547 + 160, 205 + 22, new File(out, "itemstats-scimitar.png"));
		// 4. low down, where there is no room under the price box: above it instead
		PricesPreview.sidebar(client, manager, 24, 547 + 30, 205 + 230, new File(out, "itemstats-low.png"));
		// 5. Item prices off: the box alone, a two-handed sword against the whip AND the shield
		manager.setEnabled(prices, false);
		PricesPreview.sidebar(client, manager, 5, 547 + 70, 205 + 64, new File(out, "itemstats-alone.png"));
		System.exit(0);
	}

	static void objTable() {
		int count = 8000;
		java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
		data.write(0);
		int[] offsets = new int[count];
		Object[][] objs = {
			{ SHARK, "Shark", 300 },
			{ SARADOMIN_BREW, "Saradomin brew(4)", 200 },
			{ RUNE_SCIMITAR, "Rune scimitar", 25600 },
			{ WHIP, "Abyssal whip", 120001 },
			{ DRAGON_2H, "Dragon 2h sword", 220000 },
			{ RUNE_KITESHIELD, "Rune kiteshield", 54400 },
			{ ENERGY_POTION, "Energy potion(4)", 110 },
		};
		for (Object[] o : objs) {
			offsets[(Integer) o[0]] = data.size();
			data.write(2);
			byte[] name = ((String) o[1]).getBytes(StandardCharsets.US_ASCII);
			data.write(name, 0, name.length);
			data.write(10);
			int v = (Integer) o[2];
			data.write(12);
			data.write(v >> 24 & 0xFF);
			data.write(v >> 16 & 0xFF);
			data.write(v >> 8 & 0xFF);
			data.write(v & 0xFF);
			data.write(0);
		}
		ObjType.field824 = offsets;
		ObjType.field855 = new Packet(data.toByteArray());
		ObjType.field818 = new ObjType[10];
		for (int i = 0; i < 10; i++) {
			ObjType.field818[i] = new ObjType();
		}
	}

	static void interfaces() {
		Component.types = new Component[6000];
		Component.data = new byte[6000][];
		Component inv = PricesPreview.grid(3214, 4, 7, 10, 28);
		int[] bag = new int[28];
		bag[0] = SHARK;
		bag[1] = SARADOMIN_BREW;
		bag[3] = RUNE_SCIMITAR;
		bag[5] = DRAGON_2H;
		bag[24] = ENERGY_POTION;
		for (int i = 0; i < bag.length; i++) {
			inv.invSlotObjId[i] = bag[i] == 0 ? 0 : bag[i] + 1;
			inv.invSlotObjCount[i] = bag[i] == 0 ? 0 : 1;
		}
		Component worn = PricesPreview.grid(1688, 3, 5, 0, 14);
		worn.invSlotObjId[3] = WHIP + 1;
		worn.invSlotObjCount[3] = 1;
		worn.invSlotObjId[5] = RUNE_KITESHIELD + 1;
		worn.invSlotObjCount[5] = 1;
	}
}
