/*
 * The OSRS bank, taller in resizable mode (jagex2.client.BankResize and the Client calls around it).
 *
 * WHAT THIS GUARDS. In resizable mode the bank grows down the open area as Old School's does
 * (script 840: 488 x min(800, H - 3)), and everything that answers the mouse has to grow with what
 * is drawn: a slot in a row that only exists at this height, a bar button that has moved down by
 * it, the incinerator and tab 9 as drop targets, the All view's cell map. Get one of them wrong and
 * a click lands on a different item or button from the one under the cursor, which in a bank is a
 * withdrawal nobody asked for. And it must never touch fixed mode, a server without the switch, or
 * the definitions any other moment sees.
 *
 *   1. the rule: the window's height for an open area, against script 840's numbers
 *   2. the layout: the content's bank_main.if (or the fixture beside this file), what grows, what
 *      moves, what is repeated, and that the 377-look bank is never recognised
 *   3. in a client, at every window size: the geometry, every slot, tab, bar button, drop target
 *      and settings button hit where it is drawn, the scroll, the scene around the bank, and the
 *      definitions put back after every draw and every menu
 *   4. drawn: the backing and the frame cover the taller window exactly; fixed mode and the switch
 *      off draw byte for byte what they drew; a dragged item is drawn over the tab row
 *
 *   python3 tools/clienttests/run_bankresizetest.py
 */
package jagex2.client;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import jagex2.config.Component;
import jagex2.config.ObjType;
import jagex2.config.VarpType;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix32;
import jagex2.io.Isaac;
import jagex2.io.Packet;

public class BankResizeTest {

	static int fails;
	static int skips;
	static int quiet; // checks passed inside loops, counted rather than printed

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	/** A check inside a loop: printed only when it fails, so a thousand slots are one line. */
	static boolean each(boolean ok, String what) {
		if (!ok) {
			System.out.println("FAIL   " + what);
			fails++;
		} else {
			quiet++;
		}
		return ok;
	}

	static void skip(String why) {
		System.out.println("  skip " + why);
		skips++;
	}

	public static void main(String[] args) throws Exception {
		System.out.println("1. the rule");
		rule();
		System.out.println();
		System.out.println("2. the layout");
		boolean have = loadLayout();
		System.out.println();
		System.out.println("3. in a client, at every window size");
		if (have) {
			inAClient();
		} else {
			skip("no layout to test");
		}
		System.out.println();
		System.out.println("4. drawn");
		if (have) {
			drawn();
		} else {
			skip("no layout to test");
		}
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed (" + quiet + " checks in loops)" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		System.exit(0);
	}

	// ------------------------------------------------------------------ 1

	/** Script 840, written out again from the cache's own instructions rather than from BankResize. */
	static int osrsWindow(int h) {
		int want = Math.min(800, h - 3);
		return Math.max(330, want);
	}

	static void rule() {
		check(BankResize.MAX_WINDOW_H == 800 && BankResize.MARGIN == 3, "script 840's cap and margin: min(800, H - 3)");
		check(BankResize.WINDOW_H == 330 && BankResize.ROOT_H == Layout.VIEWPORT_H, "interface 12 is 330 tall in a 334 root");
		boolean all = true;
		for (int h = 0; h <= 3000; h++) {
			int extra = BankResize.extra(h);
			if (extra != osrsWindow(h) - 330 || extra < 0) {
				all = false;
				System.out.println("       open area " + h + ": extra " + extra + ", Old School's window " + osrsWindow(h));
				break;
			}
		}
		check(all, "for every open area 0..3000 the bank is Old School's height, and never shorter than 330");
		check(BankResize.extra(334) == 1 && BankResize.extra(333) == 0 && BankResize.extra(100) == 0,
			"an open area of 333 or less grows nothing");
		check(BankResize.extra(803) == 470 && BankResize.extra(5000) == 470, "the cap: 800 tall, 470 more, whatever the window");
		int open = Layout.resizable(Layout.CLASSIC, Layout.MIN_W, Layout.MIN_H).openH;
		check(open == 338 && BankResize.extra(open) == 5, "the smallest resizable window (765 x 503, open area 338) grows by 5");
		check(BankResize.rootY(338, 5) == 0 && BankResize.rootY(1995, 470) == (1995 - 804) / 2,
			"the root is centred, its top never above the open area");
		boolean inside = true;
		for (int h = 334; h <= 3000; h++) {
			int e = BankResize.extra(h);
			int top = BankResize.rootY(h, e) + 2;
			if (top < 0 || top + 330 + e > h) {
				inside = false;
				System.out.println("       open area " + h + ": window " + top + ".." + (top + 330 + e));
				break;
			}
		}
		check(inside, "the window always fits the open area it was sized for");
	}

	// ------------------------------------------------------------------ 2

	static final class Def {
		String name;
		String parent;
		Map<String, String> kv = new LinkedHashMap<String, String>();
	}

	static List<Def> defs;
	static Map<String, Def> byName;
	static Map<String, Component> com;
	static Map<Component, String> nameOf;
	static Map<String, String> graphicOf;
	static final int ROOT = 1000;

	static String read(File f) {
		try {
			return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
		} catch (Exception e) {
			return null;
		}
	}

	static List<Def> parse(String text) {
		List<Def> out = new ArrayList<Def>();
		Def cur = null;
		for (String raw : text.replace("\r\n", "\n").split("\n")) {
			String line = raw.trim();
			if (line.isEmpty() || line.startsWith("//")) {
				continue;
			}
			if (line.startsWith("[") && line.endsWith("]")) {
				cur = new Def();
				cur.name = line.substring(1, line.length() - 1);
				out.add(cur);
				continue;
			}
			int eq = line.indexOf('=');
			if (cur == null || eq < 0) {
				continue;
			}
			String k = line.substring(0, eq);
			String v = line.substring(eq + 1);
			if (k.equals("layer")) {
				cur.parent = v;
			} else {
				cur.kv.put(k, v);
			}
		}
		return out;
	}

	static final String[] GEOMETRY = { "type", "x", "y", "width", "height", "clientcode", "scroll", "margin", "buttontype", "hide" };

	/** One line per component of what the client's layout reads, to hold the fixture to the content. */
	static List<String> geometry(List<Def> list) {
		List<String> g = new ArrayList<String>();
		for (Def d : list) {
			StringBuilder s = new StringBuilder(d.name + " in " + d.parent);
			for (String k : GEOMETRY) {
				s.append(' ').append(k).append('=').append(d.kv.get(k));
			}
			g.add(s.toString());
		}
		return g;
	}

	static boolean loadLayout() throws Exception {
		String root = System.getProperty("dp.root", ".");
		File fixture = new File(root, "tools/clienttests/bankresize_bank_main.if");
		String fixed = read(fixture);
		File content = new File(System.getProperty("dp.content", "../DeathPlateau-Content"), "scripts/interface_bank/interfaces/bank_main.if");
		String real = read(content);
		if (real != null && real.contains("[bankbottom]")) {
			List<String> a = geometry(parse(real));
			List<String> b = fixed == null ? new ArrayList<String>() : geometry(parse(fixed));
			boolean same = a.equals(b);
			if (!same) {
				for (int i = 0; i < Math.max(a.size(), b.size()); i++) {
					String x = i < a.size() ? a.get(i) : "(none)";
					String y = i < b.size() ? b.get(i) : "(none)";
					if (!x.equals(y)) {
						System.out.println("       content: " + x);
						System.out.println("       fixture: " + y);
						break;
					}
				}
			}
			check(same, "the fixture is the content's bank_main.if, component for component (regenerate it if not)");
			defs = parse(real);
			System.out.println("       testing the content's own bank_main.if");
		} else {
			skip("the content beside this repo has no phase 4 bank (" + content + "), so the fixture is tested alone");
			if (fixed == null) {
				check(false, "the fixture " + fixture + " is there");
				return false;
			}
			defs = parse(fixed);
		}
		build();

		BankResize plan = BankResize.plan(com.get("root"), 100);
		check(plan != null, "the phase 4 bank is recognised");
		if (plan == null) {
			return false;
		}
		Component r = com.get("root");
		check(r.children[plan.items] == com.get("com_92").id, "its item layer is com_92, the grid's parent");
		check(r.children[plan.bottom] == com.get("bankbottom").id, "its bottom group is bankbottom, the incinerator's grandparent");
		check(plan.line == 246, "it grows from bankbottom's top, y 246 (bankgeom: BOTTOM_Y0 244 + OY 2)");

		// What each root child does, by name. Stated outright, so a change to the rule that moves a
		// different set of pieces is a failure here and not a picture somebody has to look at.
		Pattern move = Pattern.compile("bankbottom|bankbg(3[0-5])|bankframe_bottom\\d+|bankframe_(left|right)[67]|bankframe_corner[23]");
		// bankworn is the worn items view: a layer the size of the settings menu over the same window, so it grows with it
		Pattern stretch = Pattern.compile("com_92|banksettings|bankworn");
		Pattern repeat = Pattern.compile("bankbg(2[4-9])|bankframe_(left|right)5");
		int n = 0;
		boolean right = true;
		for (int i = 0; i < r.children.length; i++) {
			String name = nameOf.get(Component.types[r.children[i]]);
			int want = move.matcher(name).matches() ? BankResize.MOVE
				: stretch.matcher(name).matches() ? BankResize.STRETCH
				: repeat.matcher(name).matches() ? BankResize.REPEAT : BankResize.KEEP;
			if (plan.kind(i) != want) {
				System.out.println("       " + name + " is " + plan.kind(i) + ", wanted " + want);
				right = false;
			}
			n++;
		}
		check(right, "of the root's " + n + " children: the bottom group, the bottom of the frame and of the backing MOVE; "
			+ "the item layer and the settings menu STRETCH; the backing row and edge tiles across the line REPEAT; the rest stay");

		check(BankResize.plan(r, 0) == null, "with nothing to add there is no plan");
		check(oldLayout() == null, "the 377-look bank of phases 2 and 3 (incinerator straight under the root) is never stretched");
		return true;
	}

	/** The bank the client knew before phase 4: OsrsBankTest's world, the content's old shape. */
	static BankResize oldLayout() {
		Component[] keep = Component.types;
		Component.types = new Component[2000];
		try {
			Component grid = plain(1, 2, 12, 126);
			grid.clientCode = 206;
			Component layer = plain(2, 0, 468, 222);
			layer.children = new int[] { 1 };
			layer.childX = new int[] { 9 };
			layer.childY = new int[] { 0 };
			Component bg = plain(3, 5, 36, 36);
			bg.clientCode = 222;
			Component incin = plain(4, 0, 36, 36);
			incin.children = new int[] { 3 };
			incin.childX = new int[] { 0 };
			incin.childY = new int[] { 0 };
			Component root = plain(5, 0, 512, 334);
			root.children = new int[] { 2, 4 };
			root.childX = new int[] { 12, 464 };
			root.childY = new int[] { 71, 295 };
			return BankResize.plan(root, 100);
		} finally {
			Component.types = keep;
		}
	}

	static Component plain(int id, int type, int w, int h) {
		Component c = new Component();
		c.id = id;
		c.type = type;
		c.width = w;
		c.height = h;
		Component.types[id] = c;
		return c;
	}

	static int num(Def d, String k, int dflt) {
		String v = d.kv.get(k);
		return v == null ? dflt : Integer.parseInt(v.trim());
	}

	static final Map<String, Integer> TYPES = new HashMap<String, Integer>();
	static final Map<String, Integer> BUTTONS = new HashMap<String, Integer>();

	static {
		TYPES.put("layer", 0);
		TYPES.put("inv", 2);
		TYPES.put("rect", 3);
		TYPES.put("graphic", 5);
		// text and models need fonts and a model cache this test has not got; type 1 is drawn as
		// nothing and has no menu, which is what neither of them has in the bank
		BUTTONS.put("normal", 1);
		BUTTONS.put("target", 2);
		BUTTONS.put("close", 3);
		BUTTONS.put("toggle", 4);
		BUTTONS.put("select", 5);
		BUTTONS.put("pause", 6);
	}

	/** The interface as Component definitions, in the shape the client decodes from the cache. */
	static void build() {
		Component.types = new Component[70000];
		Component.data = new byte[70000][];
		com = new LinkedHashMap<String, Component>();
		nameOf = new HashMap<Component, String>();
		graphicOf = new HashMap<String, String>();
		byName = new HashMap<String, Def>();
		Component root = plain(ROOT, 0, 512, 334);
		com.put("root", root);
		nameOf.put(root, "root");
		int id = ROOT + 1;
		for (Def d : defs) {
			byName.put(d.name, d);
			String t = d.kv.get("type");
			Integer type = TYPES.get(t);
			Component c = plain(id++, type == null ? 1 : type, num(d, "width", 0), num(d, "height", 0));
			c.clientCode = num(d, "clientcode", 0);
			c.scroll = num(d, "scroll", 0);
			c.hide = "yes".equals(d.kv.get("hide"));
			Integer bt = BUTTONS.get(d.kv.get("buttontype"));
			c.buttonType = bt == null ? 0 : bt;
			c.option = d.kv.get("option");
			if (d.kv.containsKey("margin")) {
				String[] m = d.kv.get("margin").split(",");
				c.marginX = Integer.parseInt(m[0].trim());
				c.marginY = Integer.parseInt(m[1].trim());
			}
			if (c.type == 2) {
				c.draggable = "yes".equals(d.kv.get("draggable"));
				c.invSlotObjId = new int[c.width * c.height];
				c.invSlotObjCount = new int[c.width * c.height];
				c.invSlotOffsetX = new int[20];
				c.invSlotOffsetY = new int[20];
				c.iop = new String[5];
				for (int k = 1; k <= 5; k++) {
					c.iop[k - 1] = d.kv.get("option" + k);
				}
			}
			if (d.kv.containsKey("graphic")) {
				graphicOf.put(d.name, d.kv.get("graphic"));
			}
			com.put(d.name, c);
			nameOf.put(c, d.name);
		}
		// children in declaration order, which is the order the content's packer writes them
		Map<String, List<Def>> kids = new LinkedHashMap<String, List<Def>>();
		for (Def d : defs) {
			String p = d.parent == null ? "root" : d.parent;
			if (!kids.containsKey(p)) {
				kids.put(p, new ArrayList<Def>());
			}
			kids.get(p).add(d);
		}
		for (Map.Entry<String, List<Def>> e : kids.entrySet()) {
			Component p = com.get(e.getKey());
			List<Def> list = e.getValue();
			p.children = new int[list.size()];
			p.childX = new int[list.size()];
			p.childY = new int[list.size()];
			for (int i = 0; i < list.size(); i++) {
				Component c = com.get(list.get(i).name);
				// as the 377 decoder fills it: the interface the component was packed in, not its
				// parent - so the grid's layer is the root, never com_92
				c.layer = com.get("root").id;
				p.children[i] = c.id;
				p.childX[i] = num(list.get(i), "x", 0);
				p.childY[i] = num(list.get(i), "y", 0);
			}
		}
	}

	/** A component's top-left in the root, as the fixed bank has it. */
	static int[] at(String name) {
		int x = 0;
		int y = 0;
		for (Def d = byName.get(name); d != null; d = d.parent == null ? null : byName.get(d.parent)) {
			x += num(d, "x", 0);
			y += num(d, "y", 0);
		}
		return new int[] { x, y };
	}

	/** Whether a layer above the component is hidden, so nothing in it can be clicked. */
	static boolean hiddenAbove(String name) {
		for (Def d = byName.get(name); d != null; d = d.parent == null ? null : byName.get(d.parent)) {
			if (com.get(d.name).type == 0 && com.get(d.name).hide) {
				return true;
			}
		}
		return false;
	}

	static boolean under(String name, String group) {
		for (Def d = byName.get(name); d != null; d = d.parent == null ? null : byName.get(d.parent)) {
			if (d.name.equals(group)) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ 3

	static Client client;
	static Isaac twin;
	static Field layoutField;
	static Method sceneAround;
	static Component grid;
	static Component items;

	static void newClient() throws Exception {
		client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Packet out = new Packet(new byte[400000]);
		out.field1284 = new Isaac(new int[4]);
		twin = new Isaac(new int[4]);
		client.out = out;
		VarpType.field1507 = new VarpType[Client.VARP_COUNT];
		for (int i = 0; i < Client.VARP_COUNT; i++) {
			VarpType.field1507[i] = new VarpType();
		}
		layoutField = Client.class.getDeclaredField("layout");
		layoutField.setAccessible(true);
		sceneAround = Client.class.getDeclaredMethod("sceneShowsAroundMainInterface", int.class, int.class);
		sceneAround.setAccessible(true);
	}

	static void setLayout(Layout l) throws Exception {
		layoutField.set(client, l);
	}

	static Layout layout() throws Exception {
		return (Layout) layoutField.get(client);
	}

	static void setSwitch(boolean on) {
		client.varps[BankOsrs.VARP_SWITCH] = on ? 1 : 0;
		client.varpSent[BankOsrs.VARP_SWITCH] = on;
	}

	/** A cache of objs with a name each, in the format ObjType reads (OsrsBankTest's). */
	static void objTable() {
		int count = 30000;
		java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
		data.write(0);
		int[] offsets = new int[count];
		for (int id = 1; id < 2100; id++) {
			int at = data.size();
			data.write(2);
			byte[] b = ("Obj " + id).getBytes(StandardCharsets.US_ASCII);
			data.write(b, 0, b.length);
			data.write(10);
			data.write(0);
			offsets[id] = at;
		}
		ObjType.field824 = offsets;
		ObjType.field855 = new Packet(data.toByteArray());
		ObjType.field818 = new ObjType[10];
		for (int i = 0; i < 10; i++) {
			ObjType.field818[i] = new ObjType();
			ObjType.field818[i].field845 = -1;
		}
	}

	/** com_92's scroll height in the cache (bank_main.if), which only the re-fit changes. */
	static final int CACHE_SCROLL = 6660;

	/** The definitions as they were after the last stock(): what every draw and menu must leave. */
	static String base;

	/** Whether the definitions are what they were after the last stock(). */
	static boolean putBack() {
		return snapshot().equals(base);
	}

	/**
	 * Fill the first n slots, one of each, and re-fit through the client's own refitBankGrid, as a
	 * window of n cells, from the cache's scroll height. With the switch off it re-fits what the
	 * 377 client always did (the root), so com_92 keeps the cache's height.
	 */
	static void stock(int n) {
		for (int i = 0; i < grid.invSlotObjId.length; i++) {
			grid.invSlotObjId[i] = i < n ? 101 + i % 1500 : 0;
			grid.invSlotObjCount[i] = i < n ? 1 : 0;
		}
		items.scroll = CACHE_SCROLL;
		items.field713 = 0;
		Component root = com.get("root");
		root.scroll = 0;
		int[] window = new int[grid.width * grid.height];
		for (int i = 0; i < window.length; i++) {
			window[i] = i < n ? i : -1;
		}
		grid.invCellSlot = window;
		client.refitBankGrid(grid);
		grid.invCellSlot = null;
		grid.invCellDrop = null;
		grid.invCellBreak = null;
		grid.invTabCounts = null;
		grid.invWindowCount = -1;
		base = snapshot();
	}

	/** Every field BankResize may touch, of every component, and every childY: what restore() must put back. */
	static String snapshot() {
		StringBuilder s = new StringBuilder();
		for (Map.Entry<String, Component> e : com.entrySet()) {
			Component c = e.getValue();
			s.append(e.getKey()).append(' ').append(c.type).append(' ').append(c.width).append('x').append(c.height)
				.append(" s").append(c.scroll).append(c.hide ? " h" : "");
			if (c.childY != null) {
				s.append(' ').append(Arrays.toString(c.childY)).append(Arrays.toString(c.childX));
			}
			s.append('\n');
		}
		return s.toString();
	}

	/** Hover a VIEWPORT pixel and build its menu, as handleInput does. */
	static void hover(int vx, int vy) throws Exception {
		Layout l = layout();
		client.menuSize = 0;
		client.hoveredSlotInterfaceId = -1;
		client.hoveredSlot = -1;
		client.hoveredSlotPad = false;
		client.bankTabHovered = -1;
		client.bankIncinHovered = false;
		client.handleMainInterfaceInput(l.vpX + vx, l.vpY + vy);
		client.sortMenu();
	}

	static boolean menuHas(String option) {
		for (int i = 0; i < client.menuSize; i++) {
			if (option.equals(client.menuOption[i])) {
				return true;
			}
		}
		return false;
	}

	static int mark;

	/** INV_BUTTOND packets since the last call, as the engine decodes them: {com, slot, targetSlot, mode}. */
	static List<int[]> sent() {
		List<int[]> list = new ArrayList<int[]>();
		Packet out = client.out;
		int p = mark;
		while (p < out.pos) {
			int op = (out.data[p] - twin.nextInt()) & 0xff;
			if (op != 123) {
				check(false, "an opcode this test does not know: " + op);
				break;
			}
			Packet b = new Packet(Arrays.copyOfRange(out.data, p + 1, p + 8));
			int target = b.g2_alt3();
			int mode = b.g1_alt1();
			int c = b.g2_alt2();
			int slot = b.g2_alt1();
			list.add(new int[] { c, slot, target, mode });
			p += 8;
		}
		mark = out.pos;
		return list;
	}

	/** Drag a grid slot and let go at a viewport pixel: the hover rebuilt there, then the release. */
	static int[] drop(int slot, int vx, int vy) throws Exception {
		mark = client.out.pos;
		client.objDragInterfaceId = grid.id;
		client.objDragSlot = slot;
		hover(vx, vy);
		client.releaseObjDrag();
		List<int[]> s = sent();
		return s.size() == 1 ? s.get(0) : null;
	}

	static final class Size {
		String what;
		Layout layout;

		Size(String what, Layout layout) {
			this.what = what;
			this.layout = layout;
		}
	}

	static List<Size> sizes() {
		List<Size> s = new ArrayList<Size>();
		s.add(new Size("fixed", Layout.fixed()));
		s.add(new Size("classic 765x503 (the smallest)", Layout.resizable(Layout.CLASSIC, 765, 503)));
		s.add(new Size("classic 1280x720", Layout.resizable(Layout.CLASSIC, 1280, 720)));
		s.add(new Size("classic 1920x1080", Layout.resizable(Layout.CLASSIC, 1920, 1080)));
		s.add(new Size("modern 1366x768, chat folded", Layout.resizable(Layout.MODERN, 1366, 768, 100, false, true)));
		s.add(new Size("classic 1920x1080, HUD 200%", Layout.resizable(Layout.CLASSIC, 1920, 1080, 200)));
		s.add(new Size("classic 3840x2160 (4K)", Layout.resizable(Layout.CLASSIC, 3840, 2160)));
		return s;
	}

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		newClient();
		objTable();
		build();
		grid = com.get("bank");
		items = com.get("com_92");
		client.bankGridCom = grid.id;
		client.viewportInterfaceId = ROOT;
		com.get("bankincin").hide = false; // switched on in the settings

		check(grid.clientCode == 206 && grid.width == 8 && items.height == 212 && grid.marginX == 16 && grid.marginY == 4,
			"the grid is 8 columns at 48 x 36 in a 212-tall layer");

		// The switch off, and fixed mode: no plan, the layout's own origin, nothing changed
		setLayout(Layout.resizable(Layout.CLASSIC, 1920, 1080));
		setSwitch(false);
		check(client.bankTallPlan() == null && client.mainInterfaceY(client.bankTallPlan()) == layout().mainY,
			"with the switch off a resizable window does not stretch the bank");
		setLayout(Layout.fixed());
		setSwitch(true);
		check(client.bankTallPlan() == null && client.mainInterfaceY(null) == 0, "nor does fixed mode, with the switch on");
		setLayout(Layout.resizable(Layout.CLASSIC, 1920, 1080));
		client.viewportInterfaceId = -1;
		check(client.bankTallPlan() == null, "nor does anything when no main interface is open");
		client.viewportInterfaceId = ROOT;
		client.varpSent[BankOsrs.VARP_SWITCH] = false;
		check(client.bankTallPlan() == null, "nor does a switch left over from another login");
		client.varpSent[BankOsrs.VARP_SWITCH] = true;
		check(client.mainInterfaceOrigin()[1] == client.mainInterfaceY(client.bankTallPlan()) && client.mainInterfaceOrigin()[1] != layout().mainY,
			"a plugin is told where the taller bank is drawn, not where a 334 root would be");
		Component root = com.get("root");
		int[] ysBefore = root.childY.clone();
		int tallH = client.inMainInterfaceLayout(() -> Integer.valueOf(com.get("root").height)).intValue();
		check(tallH == 334 + 470 && root.height == 334 && client.bankTall == null,
			"a plugin reading the bank's layout reads it stretched (" + tallH + "), and it is put back after");
		check(java.util.Arrays.equals(root.childY, ysBefore), "...every piece moved down is moved back up after it");
		BankResize inDraw = client.bankTallPlan();
		if (inDraw == null) {
			check(false, "...and the bank is still recognised afterwards");
			return;
		}
		inDraw.apply();
		client.bankTall = inDraw;
		try {
			tallH = client.inMainInterfaceLayout(() -> Integer.valueOf(com.get("root").height)).intValue();
		} finally {
			client.bankTall = null;
			inDraw.restore();
		}
		check(tallH == 334 + 470 && root.height == 334, "...and from inside the bank's own draw it is not stretched twice (" + tallH + ")");

		for (Size size : sizes()) {
			setLayout(size.layout);
			setSwitch(true);
			one(size);
		}

		// Varp 0 in resizable mode: the 377 bank's geometry exactly, every slot where it always was
		setLayout(Layout.resizable(Layout.CLASSIC, 1920, 1080));
		setSwitch(false);
		stock(300);
		Layout l = layout();
		boolean same = true;
		for (int cell = 0; cell < 48 && same; cell++) {
			int[] p = cellAt(cell, 0, l.mainY);
			hover(l.mainX + p[0], l.mainY + p[1]);
			same = client.hoveredSlot == cell;
		}
		hover(l.mainX + 12 + 7 + 16, l.mainY + 290 + 20);
		check(same && client.hoveredSlotInterfaceId != grid.id, "switch off, resizable: the six rows of slots are where the 377 bank has them, and no seventh");
		check(putBack(), "...and nothing was changed");
		check(items.scroll == CACHE_SCROLL, "switch off: the re-fit leaves com_92 at the cache's height, as the 377 client did (" + items.scroll + ")");
		setSwitch(true);

		// Closing the bank: another interface in its place sees none of it
		Component other = plain(ROOT + 30000, 0, 512, 334);
		other.children = new int[] { items.id };
		other.childX = new int[] { 0 };
		other.childY = new int[] { 0 };
		client.viewportInterfaceId = other.id;
		setLayout(Layout.resizable(Layout.CLASSIC, 3840, 2160));
		check(client.bankTallPlan() == null, "another main interface holding the same item layer is not the bank, and is not stretched");
		client.viewportInterfaceId = ROOT;
	}

	/** Where cell n of the grid is, in the root, with the layer scrolled to its top. */
	static int[] cellAt(int cell, int extra, int unused) {
		int[] layer = at("com_92");
		int[] g = at("bank");
		return new int[] { g[0] + (cell % 8) * 48 + 16, g[1] + (cell / 8) * 36 + 16 };
	}

	static void one(Size size) throws Exception {
		Layout l = layout();
		int extra = l.resizable ? Math.max(0, Math.min(800, l.openH - 3) - 330) : 0;
		int top = l.resizable ? Math.max(0, (l.openH - 334 - extra) / 2) : 0;
		BankResize plan = client.bankTallPlan();
		String tag = size.what + " (open " + l.openW + "x" + l.openH + ", +" + extra + ")";
		check((plan == null ? 0 : plan.extra) == extra && client.mainInterfaceY(plan) == top,
			tag + ": " + (330 + extra) + " tall, root at y " + top);
		if (!l.resizable) {
			check(plan == null, tag + ": fixed mode has no plan at all");
		}
		check(top + 2 + 330 + extra <= l.openH, tag + ": the window ends inside the open area, at " + (top + 2 + 330 + extra));
		int ox = l.mainX;
		int oy = top;

		// every slot of every row the taller layer shows in full, a bank too long to fit
		int rows = (212 + extra + 4) / 36;
		stock(rows * 8 + 40);
		boolean slots = true;
		for (int cell = 0; cell < rows * 8; cell++) {
			int[] p = cellAt(cell, extra, 0);
			hover(ox + p[0], oy + p[1]);
			slots &= each(client.hoveredSlot == cell && client.hoveredSlotInterfaceId == grid.id,
				tag + ": cell " + cell + " hit slot " + client.hoveredSlot);
			if (!slots) {
				break;
			}
		}
		check(slots, tag + ": all " + rows + " rows (" + rows * 8 + " slots) hit their own slot");
		int[] below = at("com_92");
		hover(ox + below[0] + 30, oy + below[1] + 212 + extra + 2);
		check(client.hoveredSlotInterfaceId != grid.id, tag + ": two pixels under the taller layer is not a slot");

		// scrolling: the max is the rows less the taller view
		Component layer = items;
		client.mouseScrollDelta = 10000;
		hover(ox + below[0] + 30, oy + below[1] + 30);
		int maxScroll = rows * 8 + 40 > 0 ? ((rows * 8 + 40 + 7) / 8) * 36 - (212 + extra) : 0;
		check(layer.field713 == maxScroll, tag + ": the wheel scrolls to the last row and no further (" + layer.field713 + ", want " + maxScroll + ")");
		client.mouseScrollDelta = 0;
		int ry = layer.field713 + 66;
		hover(ox + below[0] + 30, oy + below[1] + 66);
		int wantSlot = ry % 36 < 32 ? ry / 36 * 8 : -1;
		check(client.hoveredSlot == wantSlot, tag + ": scrolled to the end, the slot under the cursor is the one drawn there (" + client.hoveredSlot + ", want " + wantSlot + ")");
		check(putBack(), tag + ": every definition is put back after the scrolled menus");
		layer.field713 = 0;
		// Exactly as many full rows as the view shows. The 377 re-fit counts the gap under the last
		// row, so the fixed bank scrolls by that gap (4px) and still does: unchanged. The taller
		// view does not scroll for it, and with fewer rows not at all.
		stock(rows * 8);
		check(items.scroll == Math.max(rows * 36, 212) && com.get("root").scroll == 0,
			tag + ": the re-fit sizes com_92 to the rows, not the root (" + items.scroll + ", root " + com.get("root").scroll + ")");
		client.mouseScrollDelta = 10000;
		hover(ox + below[0] + 30, oy + below[1] + 30);
		client.mouseScrollDelta = 0;
		int fits = extra > 0 ? 0 : rows * 36 - 212;
		check(layer.field713 == fits, tag + (extra > 0 ? ": a bank whose rows all fit the taller view does not scroll at all"
			: ": a bank of six full rows scrolls by the gap under the last one, as the 377 bank did") + " (" + layer.field713 + ")");
		layer.field713 = 0;
		stock(rows * 8 - 9);
		client.mouseScrollDelta = 10000;
		hover(ox + below[0] + 30, oy + below[1] + 30);
		client.mouseScrollDelta = 0;
		check(layer.field713 == 0, tag + ": one row fewer does not scroll at all");
		check(putBack(), tag + ": ...and its scroll height is put back to the short layer's");
		stock(rows * 8 + 40);

		// the tab row stays where it was; every tab, 0..9
		boolean tabs = true;
		for (int k = 0; k <= 9; k++) {
			int[] p = at("banktab" + k);
			hover(ox + p[0] + 20, oy + p[1] + 20);
			tabs &= each(client.bankTabHovered == k, tag + ": tab " + k + " hovered as " + client.bankTabHovered);
		}
		check(tabs, tag + ": all ten tab buttons are where they are drawn");

		// every button of the bottom group, moved down by extra
		int buttons = 0;
		boolean bar = true;
		for (Def d : defs) {
			if (d.kv.get("option") == null || !under(d.name, "bankbottom") || hiddenAbove(d.name)) {
				continue;
			}
			int[] p = at(d.name);
			int w = num(d, "width", 0);
			int h = num(d, "height", 0);
			hover(ox + p[0] + w / 2, oy + p[1] + h / 2 + extra);
			bar &= each(menuHas(d.kv.get("option")), tag + ": " + d.name + " (" + d.kv.get("option") + ") is under the cursor");
			if (extra >= h) {
				hover(ox + p[0] + w / 2, oy + p[1] + h / 2);
				bar &= each(!menuHas(d.kv.get("option")), tag + ": " + d.name + " is no longer where the fixed bank has it");
			}
			buttons++;
		}
		check(bar && buttons >= 12, tag + ": all " + buttons + " bar buttons answer where they are drawn" + (extra >= 36 ? ", and not where they were" : ""));

		// the drop targets
		int[] t9 = at("banktab9");
		int[] r = drop(3, ox + t9[0] + 20, oy + t9[1] + 20);
		check(r != null && r[3] == BankOsrs.MODE_DROP_TAB + 9 && r[1] == 3, tag + ": an item dropped on tab 9 is mode 109");
		int[] inc = at("bankincinbg");
		r = drop(3, ox + inc[0] + 18, oy + inc[1] + 18 + extra);
		check(r != null && r[3] == BankOsrs.MODE_INCINERATE && r[1] == 3, tag + ": an item dropped on the incinerator is mode 222");
		int last = rows * 8 - 1;
		int[] p = cellAt(last, extra, 0);
		r = drop(0, ox + p[0], oy + p[1]);
		check(r != null && r[3] == 0 && r[0] == grid.id && (r[2] == last && r[1] == 0 || r[1] == last && r[2] == 0),
			tag + ": an item dropped on the last slot of the last row (" + last + ") swaps with it");

		// the All view, main tab first: the cell map follows the taller view
		stock(rows * 8 + 40);
		int[] counts = { 5, 0, 11, 3, 0, 0, 7, 2, 4 };
		for (int k = 1; k <= 9; k++) {
			client.varps[BankOsrs.countVarp(k)] = counts[k - 1];
		}
		client.varps[BankOsrs.VARP_TAB] = 0;
		grid.invWindowFirst = 0;
		grid.invWindowCount = rows * 8 + 40;
		client.syncBankTabCounts(grid);
		grid.rebuildCellMap();
		boolean all = grid.invAllView() && grid.invCellDrop != null;
		for (int cell = 0; cell < rows * 8 && all; cell++) {
			int want = grid.invCellDrop[cell];
			int[] q = cellAt(cell, extra, 0);
			hover(ox + q[0], oy + q[1]);
			all &= each(want < 0 ? client.hoveredSlotInterfaceId != grid.id || client.hoveredSlot < 0 : client.hoveredSlot == want,
				tag + ": All view cell " + cell + " hit " + client.hoveredSlot + ", wanted " + want);
		}
		check(all, tag + ": the All view's main-first map is hit where it is drawn, every cell");
		for (int k = 1; k <= 9; k++) {
			client.varps[BankOsrs.countVarp(k)] = 0;
		}
		stock(rows * 8 + 40);

		// settings
		int[] btn = at("banksettingsbtn");
		hover(ox + btn[0] + 10, oy + btn[1] + 10);
		check(menuHas("Bank settings"), tag + ": the settings button");
		Component settings = com.get("banksettings");
		settings.hide = false;
		int[] done = at("banksetdone");
		hover(ox + done[0] + 100, oy + done[1] + 18);
		check(menuHas("Close settings"), tag + ": the settings menu's Done");
		settings.hide = true;
		check(putBack(), tag + ": every definition is as it was before all of that, after every menu and every drop");

		// the scene around it: the bank's own pixels are the bank's, below it is the world
		if (l.resizable) {
			boolean bankThere = !(Boolean) sceneAround.invoke(client, l.vpX + ox + 250, l.vpY + oy + 2 + 330 + extra - 3);
			check(bankThere, tag + ": a click on the bottom bar is the bank's, not the scene behind it");
			int under = oy + 2 + 330 + extra + 3;
			if (under < l.openH) {
				check((Boolean) sceneAround.invoke(client, l.vpX + ox + 250, l.vpY + under), tag + ": below the window is the world");
			}
		}
	}

	// ------------------------------------------------------------------ 4

	static final int BACK = 0x112233;
	static final int EDGE_L = 0x445566;
	static final int EDGE_R = 0x778899;
	static final int EDGE_B = 0x99AA11;
	static final int CORNER = 0x22CC44;
	static final int OBJ = 0xEE1177;
	static final int TAB = 0x335577;

	static Pix32 solid(int w, int h, int rgb) {
		Pix32 p = new Pix32(w, h);
		Arrays.fill(p.pixels, rgb);
		return p;
	}

	/** An edge tile: transparent but for its 6px bar at 15..20, down (a side) or across (top/bottom). */
	static Pix32 edge(boolean down, int rgb) {
		Pix32 p = new Pix32(36, 36);
		for (int y = 0; y < 36; y++) {
			for (int x = 0; x < 36; x++) {
				int at = down ? x : y;
				if (at >= 15 && at <= 20) {
					p.pixels[y * 36 + x] = rgb;
				}
			}
		}
		return p;
	}

	static void sprites(boolean backing, boolean edges, boolean frame) {
		for (Map.Entry<String, Component> e : com.entrySet()) {
			String g = graphicOf.get(e.getKey());
			Component c = e.getValue();
			c.graphic = null;
			if (g == null) {
				continue;
			}
			String n = e.getKey();
			if (backing && g.startsWith("bankbacking")) {
				c.graphic = solid(c.width, c.height, BACK);
			} else if (edges && n.startsWith("bankframe_left")) {
				c.graphic = edge(true, EDGE_L);
			} else if (edges && n.startsWith("bankframe_right")) {
				c.graphic = edge(true, EDGE_R);
			} else if (frame && n.startsWith("bankframe_bottom")) {
				c.graphic = edge(false, EDGE_B);
			} else if (frame && n.startsWith("bankframe_corner")) {
				c.graphic = solid(c.width, c.height, CORNER);
			}
		}
	}

	static int[] render() throws Exception {
		Layout l = layout();
		int w = l.resizable ? l.vpW : 512;
		int h = l.resizable ? l.vpH : 334;
		int[] px = new int[w * h];
		Pix2D.bind(w, h, px);
		client.drawMainInterface();
		return px;
	}

	static int[] renderDirect() throws Exception {
		Layout l = layout();
		int w = l.resizable ? l.vpW : 512;
		int h = l.resizable ? l.vpH : 334;
		int[] px = new int[w * h];
		Pix2D.bind(w, h, px);
		client.drawInterface(l.mainY, l.mainX, Component.get(client.viewportInterfaceId), 0);
		return px;
	}

	/** {left, top, right, bottom} (exclusive) of every pixel of a colour, and how many there are. */
	static int[] box(int[] px, int w, int rgb) {
		int l = Integer.MAX_VALUE;
		int t = Integer.MAX_VALUE;
		int r = -1;
		int b = -1;
		int n = 0;
		for (int i = 0; i < px.length; i++) {
			if ((px[i] & 0xFFFFFF) == rgb) {
				int x = i % w;
				int y = i / w;
				l = Math.min(l, x);
				t = Math.min(t, y);
				r = Math.max(r, x + 1);
				b = Math.max(b, y + 1);
				n++;
			}
		}
		return new int[] { l, t, r, b, n };
	}

	static void drawn() throws Exception {
		if (client == null) {
			skip("no client");
			return;
		}
		stock(0);
		// the rects (the tab rule, the count's rule) would paint over the backing being counted
		for (Component c : com.values()) {
			if (c.type == 3) {
				c.type = 1;
			}
		}
		stock(0);
		String pristine = snapshot();
		for (Size size : sizes()) {
			setLayout(size.layout);
			setSwitch(true);
			Layout l = layout();
			int w = l.resizable ? l.vpW : 512;
			BankResize plan = client.bankTallPlan();
			int extra = plan == null ? 0 : plan.extra;
			int ox = l.mainX;
			int oy = client.mainInterfaceY(plan);
			String tag = size.what + " (+" + extra + ")";

			sprites(true, false, false);
			int[] b = box(render(), w, BACK);
			int area = (499 - 13) * (331 + extra - 3);
			check(b[0] == ox + 13 && b[1] == oy + 3 && b[2] == ox + 499 && b[3] == oy + 331 + extra && b[4] == area,
				tag + ": the backing fills the window, " + (499 - 13) + " x " + (331 + extra - 3) + ", no gap and nothing past it (box "
				+ b[0] + "," + b[1] + " " + b[2] + "," + b[3] + " n " + b[4] + " want " + area + ")");

			sprites(false, true, false);
			int[] px = render();
			int[] le = box(px, w, EDGE_L);
			int[] re = box(px, w, EDGE_R);
			int edgeH = 302 + extra - 32;
			check(le[1] == oy + 32 && le[3] == oy + 302 + extra && le[4] == 6 * edgeH
				&& re[1] == oy + 32 && re[3] == oy + 302 + extra && re[4] == 6 * edgeH,
				tag + ": both side edges run unbroken from the top corners to the bottom ones (" + edgeH + " tall)");

			sprites(false, false, true);
			px = render();
			int[] fb = box(px, w, EDGE_B);
			int[] co = box(px, w, CORNER);
			check(fb[1] == oy + 311 + 15 + extra && fb[3] == oy + 311 + 21 + extra && co[3] == oy + 302 + 30 + extra && co[1] == oy + 2,
				tag + ": the bottom edge and the bottom corners are moved down with the window");
			check(snapshot().equals(pristine), tag + ": drawing changed no definition");

			if (!l.resizable) {
				sprites(true, true, true);
				check(Arrays.equals(render(), renderDirect()), tag + ": fixed mode draws exactly what the 377 path drew");
			}
		}
		// Varp 0 in resizable mode: byte for byte the 377 path
		setLayout(Layout.resizable(Layout.CLASSIC, 1920, 1080));
		setSwitch(false);
		sprites(true, true, true);
		check(Arrays.equals(render(), renderDirect()), "switch off, 1920x1080: the bank draws exactly what the 377 path drew");
		setSwitch(true);
		check(!Arrays.equals(render(), renderDirect()), "...and with it on, it does not (so the check above can fail)");

		lifted();
	}

	/** A dragged item over the tab row is drawn on top, with the switch on; clipped to the grid with it off. */
	static void lifted() throws Exception {
		setLayout(Layout.resizable(Layout.CLASSIC, 1280, 720));
		stock(20);
		sprites(false, false, false);
		for (int k = 0; k <= 9; k++) {
			Component t = com.get("banktab" + k);
			t.graphic = solid(t.width, t.height, TAB);
		}
		for (int i = 0; i < 20; i++) {
			Pix32 icon = solid(32, 32, OBJ); // one each: a cache node is in one place at a time
			icon.ohi = -1; // any count
			ObjType.field828.put(icon, (long) (101 + i - 1));
		}
		Layout l = layout();
		for (int on = 1; on >= 0; on--) {
			setSwitch(on == 1);
			BankResize plan = client.bankTallPlan();
			int ox = l.mainX;
			int oy = client.mainInterfaceY(plan);
			int[] cell = cellAt(9, 0, 0);
			int[] tab = at("banktab3");
			client.objDragArea = 1;
			client.objDragInterfaceId = grid.id;
			client.objDragSlot = 9;
			client.objDragCycles = 20;
			client.objGrabX = l.vpX + ox + cell[0];
			client.objGrabY = l.vpY + oy + cell[1];
			client.mouseX = l.vpX + ox + tab[0] + 20;
			client.mouseY = l.vpY + oy + tab[1] + 20;
			int[] px = render();
			int w = l.vpW;
			// A dragged item is drawn half see-through (transPlotSprite at 128), so its pixels are
			// a blend of it and the tab art. Above the item layer nothing else is drawn but the
			// tabs and the empty buffer, so anything else there is the item.
			int layerTop = oy + at("com_92")[1];
			int over = 0;
			int topmost = -1;
			for (int y = 0; y < layerTop; y++) {
				for (int x = 0; x < w; x++) {
					int c = px[y * w + x] & 0xFFFFFF;
					if (c != 0 && c != TAB) {
						over++;
						if (topmost < 0) {
							topmost = y;
						}
					}
				}
			}
			boolean above = over > 0;
			if (on == 1) {
				check(over == 32 * 32 && topmost == oy + tab[1] + 4,
					"a dragged item is drawn whole over the tab row (" + over + " pixels above the item layer, top " + topmost + ")");
				int[] r = drop(9, ox + tab[0] + 20, oy + tab[1] + 20);
				check(r != null && r[3] == BankOsrs.MODE_DROP_TAB + 3 && r[1] == 9, "...and let go there it still files the item into tab 3");
				check(client.liftedSprite == null, "...and nothing is left waiting to be drawn");
			} else {
				check(!above, "with the switch off it is clipped to the grid, as the 377 client drew it");
			}
			client.objDragArea = 0;
		}
	}
}
