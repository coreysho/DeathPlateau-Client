// Renders Item identification, Item charges and Inventory tags on real inventory frames, to PNGs.
//
// WHAT IS REAL, which is nearly everything. The packed cache (../Engine-TS/data/pack): the game's
// fonts, its interfaces - the inventory tab, the worn tab and the bank window as the content builds
// them - its obj configs and textures; and the content's own models (../DeathPlateau-Content, by
// pack/model.pack), so every item is its own icon built by the client's ObjType.method230. The frame is drawn by the client's own Client.drawInterface, whose item loop
// calls the plugins through PluginManager.renderItemSlot exactly as it does in game: the shipped
// plugins drawing through the real OverlayGraphics onto the real raster, inside the real clip.
//
// WHAT IS NOT. No server: the items are put in the grids by hand, and the tags and charges are set
// on the plugins directly. Each picture is written at 1x and at 3x, the 3x for looking at.
//
// Driven by tools/clienttests/run_itemslotspreview.py.
package jagex2.client;

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;

import javax.imageio.ImageIO;

import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.config.ObjType;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix3D;
import jagex2.graphics.Pix8;
import jagex2.graphics.PixFont;
import jagex2.io.Jagfile;

public class ItemSlotsPreview {

	// pack/obj.pack ids
	static final int GUAM = 249;
	static final int GRIMY_GUAM = 199;
	static final int RANARR = 257;
	static final int GRIMY_RANARR = 207;
	static final int TOADFLAX = 2998;
	static final int GRIMY_TOADFLAX = 3049;
	static final int SNAPDRAGON = 3000;
	static final int RANARR_SEED = 5295;
	static final int TOADFLAX_SEED = 5296;
	static final int SUPER_ATTACK_4 = 2436;
	static final int SUPER_STRENGTH_3 = 157;
	static final int PRAYER_2 = 141;
	static final int SUPER_RESTORE_1 = 3030;
	static final int IRON_ORE = 440;
	static final int COAL = 453;
	static final int MITHRIL_BAR = 2359;
	static final int ADAMANT_BAR = 2361;
	static final int GLORY_4 = 1712;
	static final int GAMES_8 = 3853;
	static final int DUELING_3 = 2562;
	static final int SKILLS_1 = 11233;
	static final int CHEMISTRY = 11259;
	static final int FORGING = 2568;
	static final int WHIP = 4151;
	static final int LOBSTER = 379;

	static PixFont small;
	static PixFont normal;
	static PixFont bold;
	static PixFont quill;
	static Jagfile media;

	static Client client;
	static PluginManager manager;

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		File pack = new File(args[1]);
		out.mkdirs();

		Pix3D.unpackTextures(WorldMapRender.jagfile(pack, "textures"));
		Pix3D.initColourTable(0.8D);
		Pix3D.initPool(20);
		Jagfile config = WorldMapRender.jagfile(pack, "config");
		ObjType.unpack(config);
		loadModels(new File(args[2]), 70000);
		Jagfile title = WorldMapRender.jagfile(pack, "title");
		small = new PixFont(false, title, "p11_full");
		normal = new PixFont(false, title, "p12_full");
		bold = new PixFont(false, title, "b12_full");
		quill = new PixFont(true, title, "q8_full");
		media = WorldMapRender.jagfile(pack, "media");
		Component.unpack(new PixFont[] { small, normal, bold, quill }, WorldMapRender.jagfile(pack, "interface"), media);

		client = new Client();
		client.fontPlain11 = small;
		client.imageScrollbar0 = new Pix8(media, "scrollbar", 0);
		client.imageScrollbar1 = new Pix8(media, "scrollbar", 1);
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Preview";
		manager = new PluginManager(client, small, normal, bold);
		client.plugins = manager;
		manager.reload();
		for (PluginManager.Entry entry : manager.getPlugins()) {
			boolean want = entry.key.equals("item-identification") || entry.key.equals("item-charges")
				|| entry.key.equals("inventory-tags");
			if (entry.isEnabled() != want) {
				manager.setEnabled(entry, want);
			}
		}
		manager.onClientTick(1); // each plugin claims the account

		Object ident = plugin("item-identification");
		Object charges = plugin("item-charges");
		Object tags = plugin("inventory-tags");
		set(ident, "showHerbs", true);
		set(ident, "showPotions", true);
		set(ident, "showOres", true);
		set(ident, "showBars", true);
		set(charges, "showPotionDoseCount", false);
		call(charges, "read", "Your amulet of chemistry has 2 charges left.");
		tag(tags, WHIP, "Group 1");
		tag(tags, LOBSTER, "Group 2");
		tag(tags, SUPER_ATTACK_4, "Group 3");
		tag(tags, GLORY_4, "Group 5");

		int[] bag = { GRIMY_RANARR, RANARR, GRIMY_TOADFLAX, TOADFLAX,
			GRIMY_GUAM, GUAM, SNAPDRAGON, RANARR_SEED,
			TOADFLAX_SEED, SUPER_ATTACK_4, SUPER_STRENGTH_3, PRAYER_2,
			SUPER_RESTORE_1, IRON_ORE, COAL, MITHRIL_BAR,
			ADAMANT_BAR, GLORY_4, GAMES_8, DUELING_3,
			SKILLS_1, CHEMISTRY, FORGING, WHIP,
			LOBSTER, LOBSTER, LOBSTER, LOBSTER };
		int[] counts = new int[28];
		java.util.Arrays.fill(counts, 1);
		counts[8] = 12;     // a stack of seeds, so the stack number and the label share the slot
		fill(3214, bag, counts);
		// 1. RuneLite's defaults plus herbs, potions, ores and bars, short names; tags outlined
		sidebar(3213, new File(out, "items-inventory.png"));

		// 2. medium names, the tags underlined and filled, potion doses on
		set(ident, "identificationType", "Medium");
		set(charges, "showPotionDoseCount", true);
		set(tags, "showTagOutline", false);
		set(tags, "tagUnderline", true);
		set(tags, "tagFill", true);
		sidebar(3213, new File(out, "items-inventory-medium.png"));
		set(ident, "identificationType", "Short");
		set(tags, "showTagOutline", true);
		set(tags, "tagUnderline", false);
		set(tags, "tagFill", false);

		// 3. the worn tab: charges on a worn glory and ring, and the glory's tag
		Component worn = Component.get(1688);
		java.util.Arrays.fill(worn.invSlotObjId, 0);
		java.util.Arrays.fill(worn.invSlotObjCount, 0);
		worn.invSlotObjId[2] = GLORY_4 + 1;    // neck
		worn.invSlotObjCount[2] = 1;
		worn.invSlotObjId[3] = WHIP + 1;       // weapon
		worn.invSlotObjCount[3] = 1;
		worn.invSlotObjId[12] = FORGING + 1;   // ring
		worn.invSlotObjCount[12] = 1;
		call(charges, "read", "Your Ring of Forging has melted.");
		sidebar(1644, new File(out, "items-worn.png"));

		// 4. the bank: identification only (RuneLite's charges and tags stay off the bank)
		int[] bank = new int[48];
		int[] bankCounts = new int[48];
		int[] stock = { GRIMY_RANARR, GRIMY_TOADFLAX, GRIMY_GUAM, RANARR_SEED, TOADFLAX_SEED, SUPER_ATTACK_4,
			SUPER_STRENGTH_3, PRAYER_2, SUPER_RESTORE_1, IRON_ORE, COAL, MITHRIL_BAR, GLORY_4, WHIP, LOBSTER };
		for (int i = 0; i < stock.length; i++) {
			bank[i] = stock[i];
			bankCounts[i] = 1 + i * 37;
		}
		fill(5382, bank, bankCounts);
		window(5292, new File(out, "items-bank.png"));
		System.exit(0);
	}

	// ------------------------------------------------------------------ the cache

	/**
	 * The models the items need, read from the content's .ob2 files by the ids pack/model.pack gives
	 * them. The packed client cache holds only part of the model set - the rest reach a live client
	 * from the server on demand - so the content is where every item's model is.
	 */
	static void loadModels(File content, int count) throws Exception {
		jagex2.dash3d.Model.init(count, new jagex2.io.OnDemandProvider());
		java.util.Map<String, File> files = new java.util.HashMap<String, File>();
		java.util.ArrayDeque<File> walk = new java.util.ArrayDeque<File>();
		walk.add(new File(content, "models"));
		while (!walk.isEmpty()) {
			File[] list = walk.poll().listFiles();
			for (int i = 0; list != null && i < list.length; i++) {
				if (list[i].isDirectory()) {
					walk.add(list[i]);
				} else if (list[i].getName().endsWith(".ob2")) {
					files.put(list[i].getName().substring(0, list[i].getName().length() - 4), list[i]);
				}
			}
		}
		int loaded = 0;
		for (String line : java.nio.file.Files.readAllLines(new File(content, "pack/model.pack").toPath())) {
			int eq = line.indexOf('=');
			if (eq <= 0) {
				continue;
			}
			int id;
			try {
				id = Integer.parseInt(line.substring(0, eq).trim());
			} catch (NumberFormatException header) {
				continue;
			}
			File file = files.get(line.substring(eq + 1).trim());
			if (file == null || id >= count) {
				continue;
			}
			jagex2.dash3d.Model.method357(java.nio.file.Files.readAllBytes(file.toPath()), id, (byte) 7);
			loaded++;
		}
		System.out.println("models: " + loaded);
	}

	// ------------------------------------------------------------------ the pictures

	static void sidebar(int root, File png) throws Exception {
		int w = 190;
		int h = 261;
		int[] pixels = new int[w * h];
		Pix2D.bind(w, h, pixels);
		new Pix8(media, "invback", 0).plotSprite(0, 0);
		client.drawInterface(0, 0, Component.get(root), 0);
		write(pixels, w, h, png);
	}

	static void window(int root, File png) throws Exception {
		int w = 512;
		int h = 334;
		int[] pixels = new int[w * h];
		Pix2D.bind(w, h, pixels);
		java.util.Arrays.fill(pixels, 0x2E2820);
		client.viewportInterfaceId = root;
		client.drawInterface(0, 0, Component.get(root), 0);
		write(pixels, w, h, png);
	}

	static void fill(int comId, int[] objs, int[] counts) {
		Component com = Component.get(comId);
		java.util.Arrays.fill(com.invSlotObjId, 0);
		java.util.Arrays.fill(com.invSlotObjCount, 0);
		for (int i = 0; i < objs.length && i < com.invSlotObjId.length; i++) {
			com.invSlotObjId[i] = objs[i] <= 0 ? 0 : objs[i] + 1;
			com.invSlotObjCount[i] = objs[i] <= 0 ? 0 : counts[i];
		}
	}

	static Object plugin(String key) throws Exception {
		for (PluginManager.Entry entry : manager.getPlugins()) {
			if (entry.key.equals(key)) {
				Field pf = PluginManager.Entry.class.getDeclaredField("plugin");
				pf.setAccessible(true);
				return pf.get(entry);
			}
		}
		throw new IllegalStateException("no plugin " + key);
	}

	static void set(Object plugin, String field, Object value) throws Exception {
		plugin.getClass().getField(field).set(plugin, value);
	}

	static void call(Object plugin, String method, String arg) throws Exception {
		java.lang.reflect.Method m = plugin.getClass().getDeclaredMethod(method, String.class);
		m.setAccessible(true);
		m.invoke(plugin, arg);
	}

	static void tag(Object plugin, int obj, String group) throws Exception {
		java.lang.reflect.Method m = plugin.getClass().getDeclaredMethod("setTag", int.class, String.class);
		m.setAccessible(true);
		m.invoke(plugin, obj, group);
	}

	static void write(int[] pixels, int w, int h, File png) throws Exception {
		BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, w, h, pixels, 0, w);
		ImageIO.write(image, "png", png);
		int s = 3;
		BufferedImage big = new BufferedImage(w * s, h * s, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < h * s; y++) {
			for (int x = 0; x < w * s; x++) {
				big.setRGB(x, y, pixels[(y / s) * w + x / s]);
			}
		}
		File zoomed = new File(png.getParentFile(), png.getName().replace(".png", "-3x.png"));
		ImageIO.write(big, "png", zoomed);
		System.out.println("wrote " + png + " and " + zoomed.getName());
	}
}
