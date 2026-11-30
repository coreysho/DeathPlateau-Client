/*
 * What ItemIdentificationTest, ItemChargesTest and InventoryTagsTest share: a real Client drawing a
 * real inventory grid through its own item loop, so the ItemOverlay API is exercised the way the
 * game exercises it, and the content checks the three run against ../DeathPlateau-Content.
 *
 * THE ITEMS HAVE PICTURES OF THEIR OWN. There are no models without a cache, and the client draws
 * nothing - and so calls no overlay - for an item with no picture. So each test item gets a 32x32
 * icon put straight into ObjType's icon cache: a 16x16 square in the middle with the one-pixel dark
 * border the client's own icons have, which is enough to tell an outline round the item from one
 * round the slot.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

import jagex2.client.Client;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.config.ObjType;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix32;
import jagex2.graphics.PixFont;
import jagex2.io.Jagfile;
import jagex2.io.Packet;

final class ItemSlotTesting {

	private ItemSlotTesting() {
	}

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String why) {
		System.out.println("  SKIP  " + why);
	}

	static void finish() {
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed");
		System.exit(0);
	}

	// ------------------------------------------------------------------ the repos beside this one

	static File root() {
		return new File(System.getProperty("dp.root", ".")).getAbsoluteFile();
	}

	static File contentRepo() {
		String named = System.getProperty("dp.content", "");
		return named.length() > 0 ? new File(named) : new File(root().getParentFile(), "DeathPlateau-Content");
	}

	static File enginePack() {
		String named = System.getProperty("dp.engine", "");
		File engine = named.length() > 0 ? new File(named) : new File(root().getParentFile(), "Engine-TS");
		return new File(engine, "data/pack/client");
	}

	/** name -> id out of a content .pack file. */
	static Map<String, Integer> pack(String name) throws Exception {
		Map<String, Integer> out = new HashMap<String, Integer>();
		File file = new File(contentRepo(), "pack/" + name);
		for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
			int eq = line.indexOf('=');
			if (eq > 0) {
				try {
					out.put(line.substring(eq + 1).trim(), Integer.parseInt(line.substring(0, eq).trim()));
				} catch (NumberFormatException notAnId) {
					// a comment
				}
			}
		}
		return out;
	}

	static boolean haveContent() {
		return new File(contentRepo(), "pack/obj.pack").isFile();
	}

	static String read(String contentPath) throws Exception {
		return new String(Files.readAllBytes(new File(contentRepo(), contentPath).toPath()), StandardCharsets.UTF_8).replace("\r", "");
	}

	/** tools/items/make_item_tables.py --check against the content: {exit code, what it said}. */
	static Object[] generatorCheck() {
		String python = System.getProperty("dp.python", "python3");
		try {
			ProcessBuilder pb = new ProcessBuilder(python, "tools/items/make_item_tables.py", "--check",
				"--content", contentRepo().getAbsolutePath());
			pb.directory(root());
			pb.redirectErrorStream(true);
			Process proc = pb.start();
			java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
			byte[] buf = new byte[4096];
			int n;
			while ((n = proc.getInputStream().read(buf)) > 0) {
				out.write(buf, 0, n);
			}
			return new Object[] { proc.waitFor(), out.toString("UTF-8").trim() };
		} catch (Throwable error) {
			return new Object[] { -1, String.valueOf(error) };
		}
	}

	// ------------------------------------------------------------------ fonts

	/** The game's own fonts from the packed cache when it is there, else blocks the same size. */
	static PixFont[] fonts() {
		File title = new File(enginePack(), "title");
		if (title.isFile()) {
			try {
				Jagfile jag = new Jagfile(Files.readAllBytes(title.toPath()));
				return new PixFont[] { new PixFont(false, jag, "p11_full"), new PixFont(false, jag, "p12_full"),
					new PixFont(false, jag, "b12_full") };
			} catch (Exception unreadable) {
				// the blocks, then
			}
		}
		return new PixFont[] { new BlockFont(), new BlockFont(), new BlockFont() };
	}

	static boolean realFonts() {
		return !(fonts()[0] instanceof BlockFont);
	}

	/** Every printable glyph a solid 4x7 block on a 5-pixel advance, sitting on the baseline. */
	static final class BlockFont extends PixFont {

		BlockFont() {
			this.height = 10;
			for (int c = 32; c < 127; c++) {
				byte[] mask = new byte[4 * 7];
				java.util.Arrays.fill(mask, (byte) 1);
				this.charMask[c] = mask;
				this.charMaskWidth[c] = 4;
				this.charMaskHeight[c] = 7;
				this.charOffsetY[c] = 3;
				this.charAdvance[c] = 5;
			}
		}
	}

	// ------------------------------------------------------------------ the client

	static Client client;
	static PluginManager manager;

	/** Inventory tab root, bag grid, worn tab root and grid, bank window, its scroll layer and grid. */
	static final int INV_TAB = 3213;
	static final int BAG = 3214;
	static final int WORN_TAB = 1644;
	static final int WORN = 1688;
	static final int BANK_WINDOW = 5292;
	static final int BANK_LAYER = 5385;
	static final int BANK = 5382;

	/** The bag's geometry, as inventory.if has it: 4 by 7, margin 10,4, at 16,8 in the tab. */
	static final int BAG_X = 16;
	static final int BAG_Y = 8;
	static final int BAG_MX = 10;
	static final int BAG_MY = 4;

	static int bagX(int slot) {
		return BAG_X + (32 + BAG_MX) * (slot % 4);
	}

	static int bagY(int slot) {
		return BAG_Y + (32 + BAG_MY) * (slot / 4);
	}

	/** The bank's layer is 100 tall at 12,71 in the window; its grid 12 wide, margin 6, at 9,0 in it. */
	static final int BANK_X = 12;
	static final int BANK_Y = 71;
	static final int BANK_H = 100;

	/** A real Client and a manager with exactly these plugins on, or false where there is no display. */
	static boolean setUp(String... keys) throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return false;
		}
		client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		PixFont[] fonts = fonts();
		client.fontPlain11 = fonts[0];
		interfaces();
		manager = new PluginManager(client, fonts[0], fonts[1], fonts[2]);
		client.plugins = manager;
		manager.reload();
		for (PluginManager.Entry entry : manager.getPlugins()) {
			boolean want = false;
			for (String key : keys) {
				want |= entry.key.equals(key);
			}
			if (entry.isEnabled() != want) {
				manager.setEnabled(entry, want);
			}
		}
		manager.onClientTick(1);
		return true;
	}

	/** A varp as the server sends one: through Client.applyVarp, the body every varp packet shares. */
	static void sendVarp(int varp, int value) throws Exception {
		if (jagex2.config.VarpType.field1507 == null) {
			jagex2.config.VarpType.field1507 = new jagex2.config.VarpType[Client.VARP_COUNT];
			for (int i = 0; i < Client.VARP_COUNT; i++) {
				jagex2.config.VarpType.field1507[i] = new jagex2.config.VarpType();
			}
		}
		java.lang.reflect.Method m = Client.class.getDeclaredMethod("applyVarp", int.class, int.class);
		m.setAccessible(true);
		m.invoke(client, varp, value);
	}

	static PluginManager.Entry entry(String key) {
		for (PluginManager.Entry entry : manager.getPlugins()) {
			if (entry.key.equals(key)) {
				return entry;
			}
		}
		return null;
	}

	static Object plugin(String key) throws Exception {
		java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
		field.setAccessible(true);
		return field.get(entry(key));
	}

	/** Objs with a name and the bag's options, in the format ObjType.method227 reads. */
	static void objTable(int[] ids) {
		int count = 30000;
		java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
		data.write(0);
		int[] offsets = new int[count];
		for (int id : ids) {
			offsets[id] = data.size();
			data.write(2);
			byte[] name = ("Obj " + id).getBytes(StandardCharsets.US_ASCII);
			data.write(name, 0, name.length);
			data.write(10);
			data.write(0);
		}
		ObjType.field824 = offsets;
		ObjType.field855 = new Packet(data.toByteArray());
		ObjType.field818 = new ObjType[10];
		for (int i = 0; i < 10; i++) {
			ObjType.field818[i] = new ObjType();
			ObjType.field818[i].field845 = -1;
		}
		ObjType.field828 = new jagex2.datastruct.LruCache(100);
		for (int id : ids) {
			icon(id);
		}
	}

	/** The item's colour in its test picture. */
	static final int ITEM = 0xAA7744;

	/** A 16x16 square in the middle of a 32x32 icon, with the client's dark one-pixel border round it. */
	static void icon(int objId) {
		Pix32 icon = new Pix32(32, 32);
		for (int y = 7; y <= 24; y++) {
			for (int x = 7; x <= 24; x++) {
				boolean edge = x == 7 || x == 24 || y == 7 || y == 24;
				icon.pixels[y * 32 + x] = edge ? 1 : ITEM;
			}
		}
		icon.ohi = -1;  // the icon cache's "any count" (ObjType.method230)
		ObjType.field828.put(icon, objId);
	}

	static Component grid(int id, int width, int height, int marginX, int marginY, int slots) {
		Component com = new Component();
		com.id = id;
		com.type = 2;
		com.width = width;
		com.height = height;
		com.marginX = marginX;
		com.marginY = marginY;
		com.invSlotOffsetX = new int[20];
		com.invSlotOffsetY = new int[20];
		com.invSlotObjId = new int[slots];
		com.invSlotObjCount = new int[slots];
		com.interactable = true;
		com.usable = true;
		Component.types[id] = com;
		return com;
	}

	static Component layer(int id, int width, int height, int[] children, int[] xs, int[] ys) {
		Component com = new Component();
		com.id = id;
		com.type = 0;
		com.width = width;
		com.height = height;
		com.children = children;
		com.childX = xs;
		com.childY = ys;
		Component.types[id] = com;
		for (int child : children) {
			Component.types[child].layer = id;
		}
		return com;
	}

	static void interfaces() {
		int size = 6000;
		Component.types = new Component[size];
		Component.data = new byte[size][];
		grid(BAG, 4, 7, BAG_MX, BAG_MY, 28);
		layer(INV_TAB, 190, 261, new int[] { BAG }, new int[] { BAG_X }, new int[] { BAG_Y });
		grid(WORN, 3, 5, 10, 4, 14);
		layer(WORN_TAB, 190, 261, new int[] { WORN }, new int[] { 20 }, new int[] { 20 });
		Component bank = grid(BANK, 12, 10, 6, 6, 48);
		// the layer clips its grid: a row that runs past its bottom is cut where the layer ends
		layer(BANK_LAYER, 468, BANK_H, new int[] { BANK }, new int[] { 9 }, new int[] { 0 });
		layer(BANK_WINDOW, 512, 334, new int[] { BANK_LAYER }, new int[] { BANK_X }, new int[] { BANK_Y });
		bank.invCellSlot = null;
	}

	/** Puts objs in a grid's slots, -1 for empty. */
	static void fill(int comId, int[] objs, int[] counts) {
		Component com = Component.types[comId];
		java.util.Arrays.fill(com.invSlotObjId, 0);
		java.util.Arrays.fill(com.invSlotObjCount, 0);
		for (int i = 0; i < objs.length && i < com.invSlotObjId.length; i++) {
			com.invSlotObjId[i] = objs[i] < 0 ? 0 : objs[i] + 1;
			com.invSlotObjCount[i] = objs[i] < 0 ? 0 : counts == null ? 1 : counts[i];
		}
	}

	// ------------------------------------------------------------------ drawing

	static final int BACKGROUND = 0x3E3529;

	/** The sidebar as the client draws it: a 190x261 raster with a tab root drawn at 0,0. */
	static int[] sidebar(int root) {
		int[] pixels = new int[190 * 261];
		java.util.Arrays.fill(pixels, BACKGROUND);
		Pix2D.bind(190, 261, pixels);
		client.drawInterface(0, 0, Component.types[root], 0);
		return pixels;
	}

	/** The game view with a window open in it, 512x334, the window at 0,0. */
	static int[] window(int root) {
		int[] pixels = new int[512 * 334];
		java.util.Arrays.fill(pixels, BACKGROUND);
		Pix2D.bind(512, 334, pixels);
		client.drawInterface(0, 0, Component.types[root], 0);
		return pixels;
	}

	/** How many pixels in a rectangle of a raster are this colour. */
	static int count(int[] pixels, int width, int x, int y, int w, int h, int rgb) {
		int n = 0;
		for (int yy = Math.max(0, y); yy < y + h && yy * width < pixels.length; yy++) {
			for (int xx = Math.max(0, x); xx < x + w && xx < width; xx++) {
				if ((pixels[yy * width + xx] & 0xFFFFFF) == (rgb & 0xFFFFFF)) {
					n++;
				}
			}
		}
		return n;
	}
}
