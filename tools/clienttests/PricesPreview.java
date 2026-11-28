// Renders the Item prices box and the bank title, and a chatbox with a highlighted line, to PNGs.
//
// WHAT IS REAL. The box is the shipped ItemPricesPlugin overlay, drawn by a real PluginManager
// through the real OverlayGraphics, from a hover the real PluginContext reads back. The prices
// come through ctx.getObjValue from an obj table built in the cache's own format. The fonts and
// the inventory and chat backgrounds are the game's, read from ../Engine-TS/data/pack/client when
// it is there - a box measured in a stand-in font is a box whose overflow nobody would see.
//
// WHAT IS BUILT. The windows: there is no interface cache here, so the bag and the bank are made
// to their content shapes, and the items are plain squares rather than their icons. The chat
// strip draws its lines the way Client's chat loop does (name black, text in its colour), with
// the colour the plugin answers, to judge whether a highlight reads on the parchment.
//
// Driven by tools/clienttests/run_pricespreview.py.
package jagex2.client;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import javax.imageio.ImageIO;

import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.config.ObjType;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix8;
import jagex2.graphics.PixFont;
import jagex2.io.Jagfile;
import jagex2.io.Packet;

public class PricesPreview {

	static PixFont small;
	static PixFont normal;
	static PixFont bold;
	static Jagfile media;

	static final int SCIMITAR = 1333;
	static final int LOBSTER = 379;
	static final int NATURE = 561;
	static final int COINS = 995;

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		File engine = new File(args.length > 1 ? args[1] : "../Engine-TS");
		fonts(new File(engine, "data/pack/client"));

		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Lord Fooby";
		objTable();
		interfaces();

		PluginManager manager = new PluginManager(client, small, normal, bold);
		client.plugins = manager;
		manager.reload();
		for (PluginManager.Entry entry : manager.getPlugins()) {
			boolean want = entry.key.equals("item-prices") || entry.key.equals("chat-notifications");
			if (entry.isEnabled() != want) {
				manager.setEnabled(entry, want);
			}
			if (entry.key.equals("item-prices")) {
				setPlugin(entry, "showAlchProfit", true);
			}
			if (entry.key.equals("chat-notifications")) {
				setPlugin(entry, "highlightWordsString", "whip, party*");
			}
		}

		// 1. the bag, a stack of lobsters, alch profit on
		sidebar(client, manager, 5, 547 + 70, 205 + 80, new File(out, "prices-inventory.png"));
		// 2. the same at the sidebar's right edge, where the box has to flip
		sidebar(client, manager, 7, 547 + 170, 205 + 120, new File(out, "prices-inventory-edge.png"));
		// 3. the bank, the title with its value, the box near the window's right edge
		bank(client, manager, new File(out, "prices-bank.png"));
		// 4. the chatbox with a highlighted line
		chat(manager, new File(out, "chat-highlight.png"));
		System.exit(0);
	}

	// ------------------------------------------------------------------ the pictures

	static void sidebar(Client client, PluginManager manager, int slot, int mouseX, int mouseY, File png) throws Exception {
		int w = 190;
		int h = 261;
		int[] pixels = new int[w * h];
		Pix2D.bind(w, h, pixels);
		java.util.Arrays.fill(pixels, 0x3E3529);
		if (media != null) {
			try {
				new Pix8(media, "invback", 0).plotSprite(0, 0);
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
		client.mouseX = mouseX;
		client.mouseY = mouseY;
		client.viewportInterfaceId = -1;
		manager.onClientTick(1);
		manager.renderOverlays(w, h, Overlay.LAYER_SIDEBAR);
		// the cursor, so the picture says where it was
		Pix2D.fillRect(3, mouseY - 205 - 1, 0xFFFF00, 3, mouseX - 547 - 1);
		write(pixels, w, h, png);
	}

	static void bank(Client client, PluginManager manager, File png) throws Exception {
		int w = 512;
		int h = 334;
		int[] pixels = new int[w * h];
		Pix2D.bind(w, h, pixels);
		java.util.Arrays.fill(pixels, 0x2E2820);
		Pix2D.fillRect(308, 12, 0x3E3529, 494, 9);
		Component bank = Component.types[5382];
		for (int cell = 0; cell < 24; cell++) {
			int x = 21 + (6 + 32) * (cell % 12);
			int y = 71 + (6 + 32) * (cell / 12);
			Pix2D.fillRect(32, y, 0x6B5B3E, 32, x);
		}
		client.viewportInterfaceId = 5292;
		client.hoveredItemCom = 5382;
		client.hoveredItemSlot = 11;
		client.hoveredItemArea = 0;
		Field layout = Client.class.getDeclaredField("layout");
		layout.setAccessible(true);
		Layout l = (Layout) layout.get(client);
		client.mouseX = l.vpX + 21 + 38 * 11 + 20;
		client.mouseY = l.vpY + 71 + 20;
		manager.onClientTick(2);
		// the title as the client draws a centred b12 text component: its words, then the plugin's
		String title = manager.componentText(5383, "The Bank of Gielinor");
		bold.drawStringTag(0, 9 + 494 / 2 - bold.stringWidTag(title) / 2 + 1, 12 + 14 + 1 - 2, false, title);
		bold.drawStringTag(0xFF981F, 9 + 494 / 2 - bold.stringWidTag(title) / 2, 12 + 14 - 2, false, title);
		manager.renderOverlays(w, h, Overlay.LAYER_SCREEN);
		System.out.println("bank title: " + title);
		write(pixels, w, h, png);
	}

	static void chat(PluginManager manager, File png) throws Exception {
		int w = 505;
		int h = 110;
		int[] pixels = new int[w * h];
		Pix2D.bind(w, h, pixels);
		java.util.Arrays.fill(pixels, 0xC9B98F);
		if (media != null) {
			try {
				Pix8 back = new Pix8(media, "chatback", 0);
				back.plotSprite(0, 0);
			} catch (Exception none) {
				// the plain colour then
			}
		}
		String[][] lines = {
			{ "Someone", "anyone selling a whip?", "2", "255" },
			{ "Someone", "hello there", "2", "255" },
			{ "Bob", "hi lord_fooby, trade?", "2", "255" },
			{ "", "You catch a lobster.", "0", "0" },
			{ "Friend", "party at the castle tonight", "3", "8388608" },
		};
		int y = 110 - 7 - 14 * (lines.length - 1);
		for (int i = 0; i < lines.length; i++) {
			String sender = lines[i][0];
			String text = lines[i][1];
			int type = Integer.parseInt(lines[i][2]);
			int normalColour = Integer.parseInt(lines[i][3]);
			int highlight = manager.chatLineColour(sender, text, type);
			int colour = highlight >= 0 ? highlight : normalColour;
			int x = 4;
			if (type == 3) {
				normal.drawString(x, 0, y, "From");
				x += normal.stringWidTag("From ");
			}
			if (sender.length() > 0) {
				normal.drawString(x, 0, y, sender + ":");
				x += normal.stringWidTag(sender) + 8;
			}
			normal.drawString(x, colour, y, text);
			System.out.println("chat: " + sender + ": " + text + (highlight >= 0 ? "  [highlight " + Integer.toHexString(highlight) + "]" : ""));
			y += 14;
		}
		write(pixels, w, h, png);
	}

	// ------------------------------------------------------------------ the world under them

	static void objTable() {
		int count = 2000;
		java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
		data.write(0);
		int[] offsets = new int[count];
		Object[][] objs = {
			{ SCIMITAR, "Rune scimitar", 25600 },
			{ LOBSTER, "Lobster", 268 },
			{ NATURE, "Nature rune", 180 },
			{ COINS, "Coins", 1 },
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

	static Component grid(int id, int width, int height, int margin, int slots) {
		Component com = new Component();
		com.id = id;
		com.type = 2;
		com.width = width;
		com.height = height;
		com.marginX = margin;
		com.marginY = margin;
		com.invSlotOffsetX = new int[20];
		com.invSlotOffsetY = new int[20];
		com.invSlotObjId = new int[slots];
		com.invSlotObjCount = new int[slots];
		Component.types[id] = com;
		return com;
	}

	static void interfaces() {
		Component.types = new Component[6000];
		Component.data = new byte[6000][];
		Component inv = grid(3214, 4, 7, 10, 28);
		int[] bag = { SCIMITAR, LOBSTER, NATURE, COINS, 0, LOBSTER, 0, SCIMITAR };
		int[] bagCount = { 1, 1, 1520, 1234567, 0, 27, 0, 1 };
		for (int i = 0; i < bag.length; i++) {
			inv.invSlotObjId[i] = bag[i] == 0 ? 0 : bag[i] + 1;
			inv.invSlotObjCount[i] = bagCount[i];
		}
		Component bank = grid(5382, 12, 125, 6, 24);
		for (int i = 0; i < 24; i++) {
			bank.invSlotObjId[i] = (i % 3 == 0 ? SCIMITAR : i % 3 == 1 ? LOBSTER : COINS) + 1;
			bank.invSlotObjCount[i] = i % 3 == 2 ? 100000 : 40 + i;
		}
		bank.invSlotObjId[11] = SCIMITAR + 1;
		bank.invSlotObjCount[11] = 12;
		Component title = new Component();
		title.id = 5383;
		title.type = 4;
		Component.types[5383] = title;
		Component window = new Component();
		window.id = 5292;
		window.type = 0;
		window.children = new int[] { 5383, 5382 };
		window.childX = new int[] { 9, 21 };
		window.childY = new int[] { 12, 71 };
		window.width = 512;
		window.height = 334;
		Component.types[5292] = window;
	}

	static void setPlugin(PluginManager.Entry entry, String field, Object value) throws Exception {
		Field pf = PluginManager.Entry.class.getDeclaredField("plugin");
		pf.setAccessible(true);
		Object plugin = pf.get(entry);
		Field f = plugin.getClass().getField(field);
		f.set(plugin, value);
	}

	static void write(int[] pixels, int w, int h, File png) throws Exception {
		BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, w, h, pixels, 0, w);
		png.getParentFile().mkdirs();
		ImageIO.write(image, "png", png);
		System.out.println("wrote " + png);
	}

	// ------------------------------------------------------------------ fonts

	static void fonts(File pack) {
		File title = new File(pack, "title");
		File mediaFile = new File(pack, "media");
		try {
			if (title.isFile()) {
				Jagfile jag = new Jagfile(Files.readAllBytes(title.toPath()));
				small = new PixFont(false, jag, "p11_full");
				normal = new PixFont(false, jag, "p12_full");
				bold = new PixFont(false, jag, "b12_full");
				System.out.println("the game's own fonts, from " + title);
			}
			if (mediaFile.isFile()) {
				media = new Jagfile(Files.readAllBytes(mediaFile.toPath()));
			}
		} catch (Exception unreadable) {
			System.out.println("could not read the cache at " + pack + " (" + unreadable + ")");
		}
		if (normal == null) {
			System.out.println("NO CACHE: stand-in fonts, which measure differently from the game's");
			small = new AwtFont(Font.PLAIN, 11);
			normal = new AwtFont(Font.PLAIN, 12);
			bold = new AwtFont(Font.BOLD, 12);
		}
	}

	static final class AwtFont extends PixFont {

		AwtFont(int style, int size) {
			Font font = new Font(Font.SANS_SERIF, style, size);
			BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
			FontMetrics metrics = probe.createGraphics().getFontMetrics(font);
			this.height = metrics.getHeight() - 2;
			for (int c = 0; c < 256; c++) {
				int w = Math.max(1, metrics.charWidth((char) c));
				int h = Math.max(1, metrics.getAscent() + metrics.getDescent());
				BufferedImage glyph = new BufferedImage(w + 2, h + 2, BufferedImage.TYPE_INT_ARGB);
				Graphics2D g = glyph.createGraphics();
				g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
				g.setFont(font);
				g.setColor(Color.WHITE);
				g.drawString(String.valueOf((char) c), 1, metrics.getAscent());
				g.dispose();
				byte[] mask = new byte[(w + 2) * (h + 2)];
				for (int y = 0; y < h + 2; y++) {
					for (int x = 0; x < w + 2; x++) {
						mask[y * (w + 2) + x] = (byte) (((glyph.getRGB(x, y) >>> 24) > 128) ? 1 : 0);
					}
				}
				this.charMask[c] = mask;
				this.charMaskWidth[c] = w + 2;
				this.charMaskHeight[c] = h + 2;
				this.charAdvance[c] = w;
			}
		}
	}
}
