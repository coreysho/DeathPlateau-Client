package jagex2.config;

import deob.ObfuscatedName;
import jagex2.client.Client;
import jagex2.dash3d.AnimFrame;
import jagex2.dash3d.Model;
import jagex2.datastruct.LruCache;
import jagex2.graphics.Pix32;
import jagex2.graphics.PixFont;
import jagex2.io.Jagfile;
import jagex2.io.Packet;
import jagex2.jstring.JString;

public class Component {

	@ObfuscatedName("EWIXBTLV.K")
	public static int field728 = -1;

	@ObfuscatedName("EWIXBTLV.T")
	public static int field737 = -1;

	@ObfuscatedName("EWIXBTLV.cb")
	public static LruCache modelCache = new LruCache(30);

	@ObfuscatedName("EWIXBTLV.pb")
	public static int field759 = -1;

	@ObfuscatedName("EWIXBTLV.k")
	public byte trans;

	@ObfuscatedName("EWIXBTLV.f")
	public int id;

	@ObfuscatedName("EWIXBTLV.i")
	public int field700;

	@ObfuscatedName("EWIXBTLV.m")
	public int targetMask;

	@ObfuscatedName("EWIXBTLV.p")
	public int field707;

	@ObfuscatedName("EWIXBTLV.q")
	public int activeOverColour;

	@ObfuscatedName("EWIXBTLV.r")
	public int field709;

	@ObfuscatedName("EWIXBTLV.s")
	public int field710;

	@ObfuscatedName("EWIXBTLV.v")
	public int field713;

	@ObfuscatedName("EWIXBTLV.z")
	public int field717;

	@ObfuscatedName("EWIXBTLV.A")
	public int type;

	@ObfuscatedName("EWIXBTLV.C")
	public int height;

	@ObfuscatedName("EWIXBTLV.E")
	public int colour;

	@ObfuscatedName("EWIXBTLV.F")
	public int width;

	@ObfuscatedName("EWIXBTLV.G")
	public int clientCode;

	// Bank tabs: an inv component can be told to show only part of its inventory.
	// invWindowCount < 0 means "the whole thing", which is the state every component
	// starts in and every component except the bank grid stays in, so nothing else
	// changes behaviour. Set by the IF_SETINVWINDOW packet; see Client.java.
	public int invWindowFirst;
	public int invWindowCount = -1;

	// Slot numbers at which the grid should start a fresh row. Bank tabs use this so the
	// "all items" view breaks between tabs the way OSRS does instead of running them together.
	// Zeros mean no break, and a break at slot 0 is a no-op.
	public int[] invBreaks;

	// cell -> inventory slot, or -1 for a cell that draws nothing. Rebuilt whenever the window
	// or the breaks change, and read by BOTH the draw loop and the hit test, so the two can never
	// disagree about which item is where. null means the identity mapping, which is every
	// component except the bank grid.
	public int[] invCellSlot;

	// true for the first cell of each tab past the first, so the grid can rule a line above it.
	// Derived here rather than in the draw loop because the draw loop sees cells, not breaks.
	public boolean[] invCellBreak;

	// cell -> the slot a DROP on that cell should target, or -1. Differs from invCellSlot only on
	// the blank cells that pad a tab out to the end of its row: those draw nothing, but dropping
	// on them plainly means "put it in this tab", so they aim at that tab's last item. Without
	// this, a drop on the empty space after a tab hit no slot, the client sent no packet at all,
	// and the drag looked like it had simply been ignored.
	public int[] invCellDrop;

	// Bank search: when set (already lower-cased), the cell map shows only the slots whose obj name
	// contains it, in slot order, across every tab - the window and the breaks are ignored while a
	// search is active. Cells still map to REAL slots, so withdrawing from a search result works
	// through the same packets as everything else.
	public String invSearch;

	// Bank search, widened by a plugin (API 23, the Bank plugin's ">1m"): a slot the name test above
	// leaves out is shown anyway when this says so. Asked once per occupied slot with the obj id and
	// how many of that obj the whole inv holds - a placeholder's 0 - so a plugin can compare a
	// stack's total as RuneLite's value search does. Null: the name test alone, as always.
	public InvSearchMatch invSearchMatch;

	public interface InvSearchMatch {

		boolean matches(String search, int objId, long total);
	}

	// The OSRS bank (phase 3): the nine tab counts, tab 1 first, while the server speaks the phase 2
	// bank (varp 2567), and null otherwise - so a component the client has not set this on, which is
	// every component against a server without it, builds its cell map exactly as it always did.
	// While it is set the All view is drawn in Old School's order, the main tab FIRST, and the
	// server's IF_SETINVBREAKS are ignored there: storage is [tab 1]..[tab 9][main], and eight breaks
	// have no room for nine tabs and the main block. Cells still map to REAL slots.
	public int[] invTabCounts;

	// Bank tags (plugin API level 24): a plugin's view of the bank grid, put here by
	// Client.applyBankSearch and only while the OSRS bank's switch is on, so every other component and
	// every bank without the switch builds its map exactly as before. A FILTER shows the items whose obj
	// it accepts, in the All view's order (main tab first) and, with invViewRules, a rule between the
	// items of different real tabs. A LAYOUT puts one obj in each cell, -1 for a gap, and a cell whose
	// obj is not in the bank draws that obj faded (invCellGhost) instead of nothing. Either way a cell
	// still maps to a REAL slot, so withdrawing from one sends the same packets the plain bank does.
	// A text search wins over both; the client closes a view when the search box opens.
	public java.util.function.IntPredicate invViewFilter;
	public boolean invViewRules;
	public int[] invViewLayout;

	// cell -> an obj drawn faded where a layout names an item the bank does not hold, or -1. Null
	// whenever no layout is shown, which is every component at every other moment.
	public int[] invCellGhost;

	// Bank tags: who else gets a say in a search. Asked once per occupied slot while a search is up;
	// SEARCH_SHOW and SEARCH_HIDE decide, anything else leaves it to the name test below. Null asks
	// nobody. Set by the client, from the running plugins, on every search it applies.
	public SearchMatcher invSearchMatcher;

	public interface SearchMatcher {

		int match(int objId, String search);
	}

	public static final int SEARCH_HIDE = 0;
	public static final int SEARCH_SHOW = 1;

	// The last cell that shows anything - an item or a layout's faded one - or -1 for none. The scroll
	// layer's re-fit is to this row; a layout also keeps a spare row under it to drag into.
	public int lastShownCell() {
		int last = -1;
		if (this.invCellSlot != null) {
			for (int i = 0; i < this.invCellSlot.length; i++) {
				if (this.invCellSlot[i] >= 0) {
					last = i;
				}
			}
		}
		if (this.invCellGhost != null) {
			for (int i = last + 1; i < this.invCellGhost.length; i++) {
				if (this.invCellGhost[i] >= 0) {
					last = i;
				}
			}
		}
		return last;
	}

	// A filter's map: the slots whose obj it accepts, a block per real tab in the All view's order
	// (main tab, then tabs 1..9) when the tab counts are known, and every slot in order when they are
	// not. With invViewRules each block after the first starts a fresh row with a rule over it, and
	// the blank cells padding the row before it aim drops at that block's last item shown.
	private void rebuildFilterViewMap(int cells) {
		int[] map = new int[cells];
		boolean[] lines = new boolean[cells];
		int[] target = new int[cells];
		for (int i = 0; i < cells; i++) {
			map[i] = -1;
			target[i] = -1;
		}
		int slots = this.invSlotObjId.length;
		int[][] blocks;
		if (this.invTabCounts != null) {
			int[] c = this.invTabCounts;
			int[] begin = new int[c.length + 1];
			for (int k = 0; k < c.length; k++) {
				begin[k + 1] = Math.min(slots, begin[k] + Math.max(0, c[k]));
			}
			blocks = new int[c.length + 1][];
			blocks[0] = new int[] { begin[c.length], slots };
			for (int k = 0; k < c.length; k++) {
				blocks[k + 1] = new int[] { begin[k], begin[k + 1] };
			}
		} else {
			blocks = new int[][] { { 0, slots } };
		}
		int at = 0;
		int lastShown = -1;
		for (int b = 0; b < blocks.length && at < cells; b++) {
			boolean opened = false;
			for (int slot = blocks[b][0]; slot < blocks[b][1] && at < cells; slot++) {
				int id = this.invSlotObjId[slot];
				if (id <= 0 || !this.invViewFilter.test(id - 1)) {
					continue;
				}
				if (!opened && lastShown >= 0 && this.invViewRules) {
					while (at % this.width != 0 && at < cells) {
						target[at++] = lastShown;
					}
					if (at < cells) {
						lines[at] = true;
					}
				}
				opened = true;
				if (at < cells) {
					map[at] = slot;
					target[at] = slot;
					at++;
				}
				lastShown = slot;
			}
		}
		this.invCellSlot = map;
		this.invCellBreak = lines;
		this.invCellDrop = target;
	}

	// A layout's map: cell n shows the first slot holding the layout's nth obj, the same slot in every
	// cell that names it (a duplicated item), and the obj faded where the bank holds none of it. A gap
	// maps to nothing and is still a place to drop: the client tells the plugin, and sends nothing.
	private void rebuildLayoutViewMap(int cells) {
		int[] map = new int[cells];
		int[] target = new int[cells];
		int[] ghost = new int[cells];
		java.util.HashMap<Integer, Integer> slotOf = new java.util.HashMap<Integer, Integer>();
		for (int slot = this.invSlotObjId.length - 1; slot >= 0; slot--) {
			if (this.invSlotObjId[slot] > 0) {
				slotOf.put(this.invSlotObjId[slot] - 1, slot); // walked backwards, so the first slot wins
			}
		}
		for (int i = 0; i < cells; i++) {
			map[i] = -1;
			target[i] = -1;
			ghost[i] = -1;
			int obj = i < this.invViewLayout.length ? this.invViewLayout[i] : -1;
			if (obj < 0) {
				continue;
			}
			Integer slot = slotOf.get(obj);
			if (slot != null) {
				map[i] = slot;
				target[i] = slot;
			} else {
				ghost[i] = obj;
			}
		}
		this.invCellSlot = map;
		this.invCellBreak = new boolean[cells];
		this.invCellDrop = target;
		this.invCellGhost = ghost;
	}

	// Whether the bank grid is showing a plugin's view rather than what the server sent.
	public boolean showsView() {
		return this.invViewLayout != null || this.invViewFilter != null;
	}

	// Whether the window on show is the All view, judged from the window rather than from %banktab:
	// a tab button writes %banktab on the client the moment it is clicked, a tick before the server
	// sends that tab's window, and judging by the varp redrew the old window in the old order for
	// that tick. The All view's window is [0, every occupied slot), so it starts at 0 and covers at
	// least every numbered tab. A tab's window passes this only when every other tab is empty, and
	// then the main-first map is that tab's items in order, which is what the window shows anyway.
	public boolean invAllView() {
		if (this.invTabCounts == null || this.invWindowCount < 0 || this.invWindowFirst != 0) {
			return false;
		}
		int tabbed = 0;
		for (int i = 0; i < this.invTabCounts.length; i++) {
			tabbed += Math.max(0, this.invTabCounts[i]);
		}
		return this.invWindowCount >= tabbed;
	}

	// The All view, main tab first: the main tab's slots [c1 + .. + c9, end of window), then tab 1,
	// tab 2 .. tab 9, each block on a fresh row with a rule above it, empty blocks skipped. The blank
	// cells padding a block out to its row aim drops at that block's last item, as the 377 map does.
	private void rebuildAllViewMap(int cells) {
		int[] map = new int[cells];
		boolean[] rule = new boolean[cells];
		int[] drop = new int[cells];
		for (int i = 0; i < cells; i++) {
			map[i] = -1;
			drop[i] = -1;
		}
		int[] c = this.invTabCounts;
		int[] start = new int[c.length + 1];
		for (int k = 0; k < c.length; k++) {
			start[k + 1] = start[k] + Math.max(0, c[k]);
		}
		int end = this.invWindowFirst + this.invWindowCount;
		int cell = 0;
		int prevLast = -1;
		for (int block = 0; block <= c.length && cell < cells; block++) {
			// invAllView() holds the window to at least every numbered tab, so no block runs past it
			int from = block == 0 ? start[c.length] : start[block - 1];
			int to = block == 0 ? end : start[block];
			if (from >= to) {
				continue;
			}
			if (prevLast >= 0) {
				if (cell % this.width != 0) {
					int pad = cell + this.width - cell % this.width;
					while (cell < pad && cell < cells) {
						drop[cell] = prevLast;
						cell++;
					}
				}
				if (cell < cells) {
					rule[cell] = true;
				}
			}
			for (int slot = from; slot < to && cell < cells; slot++) {
				map[cell] = slot;
				drop[cell] = slot;
				cell++;
			}
			prevLast = to - 1;
		}
		this.invCellSlot = map;
		this.invCellBreak = rule;
		this.invCellDrop = drop;
	}

	// How many of each obj the whole inv holds, every slot of every tab: what a value search compares.
	private java.util.Map<Integer, Long> invTotals() {
		java.util.Map<Integer, Long> totals = new java.util.HashMap<Integer, Long>();
		for (int slot = 0; slot < this.invSlotObjId.length; slot++) {
			int id = this.invSlotObjId[slot];
			if (id <= 0) {
				continue;
			}
			long count = this.invSlotObjCount == null || slot >= this.invSlotObjCount.length ? 0 : Math.max(0, this.invSlotObjCount[slot]);
			Long had = totals.get(id - 1);
			totals.put(id - 1, had == null ? count : had + count);
		}
		return totals;
	}

	public void rebuildCellMap() {
		if (this.type != 2 && this.type != 7) {
			return;
		}
		int cells = this.width * this.height;
		this.invCellGhost = null; // only a layout has faded cells, and it sets them below
		if (this.invSearch != null && this.invSearch.length() > 0 && this.invSlotObjId != null) {
			int[] map = new int[cells];
			boolean[] rule = new boolean[cells];
			int[] drop = new int[cells];
			for (int i = 0; i < cells; i++) {
				map[i] = -1;
				drop[i] = -1;
			}
			int cell = 0;
			java.util.Map<Integer, Long> totals = this.invSearchMatch == null ? null : this.invTotals();
			for (int slot = 0; slot < this.invSlotObjId.length && cell < cells; slot++) {
				int id = this.invSlotObjId[slot];
				if (id <= 0) {
					continue;
				}
				// Bank tags: a plugin may decide first - "tag:food" shows only what is tagged food, and a
				// plain search also finds an item by a tag - and the name decides whatever it leaves.
				int says = this.invSearchMatcher == null ? -1 : this.invSearchMatcher.match(id - 1, this.invSearch);
				if (says == SEARCH_HIDE) {
					continue;
				}
				ObjType obj = ObjType.get(id - 1);
				boolean named = obj != null && obj.field811 != null && obj.field811.toLowerCase().indexOf(this.invSearch) != -1;
				if (says != SEARCH_SHOW && !named && (totals == null || !this.invSearchMatch.matches(this.invSearch, id - 1, totals.get(id - 1)))) {
					continue;
				}
				map[cell] = slot;
				drop[cell] = slot;
				cell++;
			}
			this.invCellSlot = map;
			this.invCellBreak = rule;
			this.invCellDrop = drop;
			return;
		}
		if (this.invViewLayout != null && this.invSlotObjId != null) {
			this.rebuildLayoutViewMap(cells);
			return;
		}
		if (this.invViewFilter != null && this.invSlotObjId != null) {
			this.rebuildFilterViewMap(cells);
			return;
		}
		if (this.invAllView()) {
			this.rebuildAllViewMap(cells);
			return;
		}
		boolean windowed = this.invWindowCount >= 0;
		boolean broken = false;
		if (this.invBreaks != null) {
			for (int i = 0; i < this.invBreaks.length; i++) {
				if (this.invBreaks[i] > 0) {
					broken = true;
				}
			}
		}
		if (!windowed && !broken) {
			this.invCellSlot = null;
			this.invCellBreak = null;
			this.invCellDrop = null;
			return;
		}
		int[] map = new int[cells];
		boolean[] rule = new boolean[cells];
		int[] drop = new int[cells];
		for (int i = 0; i < cells; i++) {
			drop[i] = -1;
		}
		for (int i = 0; i < cells; i++) {
			map[i] = -1;
		}
		int first = windowed ? this.invWindowFirst : 0;
		int count = windowed ? this.invWindowCount : cells;
		int cell = 0;
		for (int slot = first; slot < first + count && cell < cells; slot++) {
			if (broken) {
				for (int i = 0; i < this.invBreaks.length; i++) {
					// several empty tabs can share a boundary; the column test makes the extra
					// ones no-ops rather than inserting a blank row each
					if (this.invBreaks[i] == slot && slot > first) {
						if (cell % this.width != 0) {
							// the cells we are stepping over are this block's padding: aim them at its last item
							int pad = cell + this.width - cell % this.width;
							while (cell < pad && cell < cells) {
								drop[cell] = slot - 1;
								cell++;
							}
						}
						if (cell < cells) {
							rule[cell] = true;
						}
					}
				}
			}
			if (cell >= cells) {
				break;
			}
			drop[cell] = slot;
			map[cell++] = slot;
		}
		this.invCellSlot = map;
		this.invCellBreak = rule;
		this.invCellDrop = drop;
	}

	@ObfuscatedName("EWIXBTLV.H")
	public static int contrast;

	@ObfuscatedName("EWIXBTLV.I")
	public int marginY;

	@ObfuscatedName("EWIXBTLV.M")
	public int layer;

	@ObfuscatedName("EWIXBTLV.P")
	public int zoom;

	@ObfuscatedName("EWIXBTLV.Q")
	public int xan;

	@ObfuscatedName("EWIXBTLV.R")
	public int yan;

	@ObfuscatedName("EWIXBTLV.S")
	public int overlayer;

	@ObfuscatedName("EWIXBTLV.X")
	public int field741;

	@ObfuscatedName("EWIXBTLV.Y")
	public int activeColour;

	@ObfuscatedName("EWIXBTLV.Z")
	public int overColour;

	@ObfuscatedName("EWIXBTLV.bb")
	public int marginX;

	@ObfuscatedName("EWIXBTLV.eb")
	public int activeModelType;

	@ObfuscatedName("EWIXBTLV.fb")
	public int activeModel;

	@ObfuscatedName("EWIXBTLV.sb")
	public static int ambient;

	@ObfuscatedName("EWIXBTLV.vb")
	public int modelType;

	@ObfuscatedName("EWIXBTLV.wb")
	public int model;

	@ObfuscatedName("EWIXBTLV.xb")
	public int scroll;

	@ObfuscatedName("EWIXBTLV.yb")
	public int anim;

	@ObfuscatedName("EWIXBTLV.zb")
	public int activeAnim;

	@ObfuscatedName("EWIXBTLV.Bb")
	public int buttonType;

	@ObfuscatedName("EWIXBTLV.e")
	public static Jagfile media;

	@ObfuscatedName("EWIXBTLV.c")
	public Pix32 graphic;

	@ObfuscatedName("EWIXBTLV.J")
	public Pix32 activeGraphic;

	@ObfuscatedName("EWIXBTLV.B")
	public PixFont font;

	@ObfuscatedName("EWIXBTLV.O")
	public static LruCache imageCache;

	@ObfuscatedName("EWIXBTLV.b")
	public String targetText;

	@ObfuscatedName("EWIXBTLV.u")
	public String text;

	@ObfuscatedName("EWIXBTLV.N")
	public String activeText;

	@ObfuscatedName("EWIXBTLV.gb")
	public String option;

	@ObfuscatedName("EWIXBTLV.tb")
	public String targetVerb;

	@ObfuscatedName("EWIXBTLV.h")
	public boolean swappable;

	@ObfuscatedName("EWIXBTLV.j")
	public boolean hide;

	@ObfuscatedName("EWIXBTLV.t")
	public boolean interactable;

	@ObfuscatedName("EWIXBTLV.x")
	public boolean field715;

	@ObfuscatedName("EWIXBTLV.D")
	public boolean fill;

	@ObfuscatedName("EWIXBTLV.L")
	public boolean shadowed;

	@ObfuscatedName("EWIXBTLV.kb")
	public boolean center;

	@ObfuscatedName("EWIXBTLV.mb")
	public boolean draggable;

	@ObfuscatedName("EWIXBTLV.Ab")
	public boolean usable;

	@ObfuscatedName("EWIXBTLV.d")
	public int[] invSlotOffsetY;

	@ObfuscatedName("EWIXBTLV.l")
	public int[] invSlotOffsetX;

	@ObfuscatedName("EWIXBTLV.o")
	public int[] invSlotObjCount;

	@ObfuscatedName("EWIXBTLV.w")
	public int[] childX;

	@ObfuscatedName("EWIXBTLV.U")
	public int[] scriptOperand;

	@ObfuscatedName("EWIXBTLV.W")
	public int[] children;

	@ObfuscatedName("EWIXBTLV.hb")
	public int[] invSlotObjId;

	@ObfuscatedName("EWIXBTLV.lb")
	public int[] scriptComparator;

	@ObfuscatedName("EWIXBTLV.ob")
	public int[] childY;

	@ObfuscatedName("EWIXBTLV.db")
	public Pix32[] invSlotGraphic;

	@ObfuscatedName("EWIXBTLV.g")
	public static Component[] types;

	@ObfuscatedName("EWIXBTLV.n")
	public static PixFont[] fonts;

	@ObfuscatedName("EWIXBTLV.ab")
	public String[] iop;

	@ObfuscatedName("EWIXBTLV.ub")
	public static byte[][] data;

	@ObfuscatedName("EWIXBTLV.y")
	public int[][] scripts;

	@ObfuscatedName("EWIXBTLV.a(ILjava/lang/String;I)LEPQDEJTO;")
	public static Pix32 getImage(int index, String name) {
		long cacheKey = (JString.hashCode(name) << 8) + (long) index;
		Pix32 cachedImage = (Pix32) imageCache.get(cacheKey);
		if (cachedImage != null) {
			return cachedImage;
		}

		if (media == null) {
			return null;
		}

		try {
			Pix32 image = new Pix32(media, name, index);
			imageCache.put(image, cacheKey);
			return image;
		} catch (Exception var7) {
			return null;
		}
	}

	@ObfuscatedName("EWIXBTLV.a(I)LEWIXBTLV;")
	public static Component get(int id) {
		if (types[id] != null) {
			return types[id];
		}

		Packet buf = new Packet(data[id]);
		int layer = buf.g2();
		types[id] = decode(layer, buf, id);
		return types[id];
	}

	@ObfuscatedName("EWIXBTLV.a(III)V")
	public void swapObj(int arg0, int arg2) {
		int var4 = this.invSlotObjId[arg2];
		this.invSlotObjId[arg2] = this.invSlotObjId[arg0];
		this.invSlotObjId[arg0] = var4;

		int var5 = this.invSlotObjCount[arg2];
		this.invSlotObjCount[arg2] = this.invSlotObjCount[arg0];
		this.invSlotObjCount[arg0] = var5;
	}

	@ObfuscatedName("EWIXBTLV.a(II)LLZYQDKJV;")
	public Model loadModel(int type, int id) {
		ObjType obj = null;
		if (type == 4) {
			obj = ObjType.get(id);
			ambient += obj.ambient;
			contrast += obj.contrast;
		}

		if (type == 6) {
			// The local player's whole body, dressed, for 474's Equipment Stats doll. Deliberately
			// NOT kept in modelCache: that cache is keyed on (type << 16) + id, and the id the doll
			// passes (Client.updateInterfaceContent, client code 328) is ClientPlayer.field1676
			// XOR-folded down to 15 bits. Every worn item sits in the top half of that hash and is
			// masked straight back out again, so a bare player, a player holding a staff and a
			// player holding a whip all come out as the same id - and the first body built in a
			// session was handed back for every change of clothes after it, weapon and all. The
			// body is cached in ClientPlayer instead, on the whole appearance.
			return Client.localPlayer.getBodyModel();
		}

		Model model = (Model) modelCache.get((long) ((type << 16) + id));
		if (model != null) {
			return model;
		}

		if (type == 1) {
			model = Model.tryGet(id);
		} else if (type == 2) {
			model = NpcType.get(id).getHeadModel();
		} else if (type == 3) {
			model = Client.localPlayer.getHeadModel();
		} else if (type == 4) {
			model = obj.getInvModel(50);
		} else if (type == 5) {
			model = null;
		}

		if (model != null) {
			modelCache.put(model, (long) ((type << 16) + id));
		}

		return model;
	}

	@ObfuscatedName("EWIXBTLV.a(ILMFMVIYHT;II)LEWIXBTLV;")
	public static Component decode(int layer, Packet buf, int id) {
		Component com = new Component();
		com.id = id;
		com.layer = layer;

		com.type = buf.g1();
		com.buttonType = buf.g1();
		com.clientCode = buf.g2();
		com.width = buf.g2();
		com.height = buf.g2();
		com.trans = (byte) buf.g1();

		com.overlayer = buf.g1();
		if (com.overlayer == 0) {
			com.overlayer = -1;
		} else {
			com.overlayer = (com.overlayer - 1 << 8) + buf.g1();
		}

		if (com.clientCode == 600) {
			field728 = layer;
		} else if (com.clientCode == 650) {
			field737 = layer;
		} else if (com.clientCode == 655) {
			field759 = layer;
		}

		int comparatorCount = buf.g1();
		if (comparatorCount > 0) {
			com.scriptComparator = new int[comparatorCount];
			com.scriptOperand = new int[comparatorCount];

			for (int i = 0; i < comparatorCount; i++) {
				com.scriptComparator[i] = buf.g1();
				com.scriptOperand[i] = buf.g2();
			}
		}

		int scriptCount = buf.g1();
		if (scriptCount > 0) {
			com.scripts = new int[scriptCount][];

			for (int i = 0; i < scriptCount; i++) {
				int opcodeCount = buf.g2();

				com.scripts[i] = new int[opcodeCount];
				for (int j = 0; j < opcodeCount; j++) {
					com.scripts[i][j] = buf.g2();
				}
			}
		}

		if (com.type == 0) {
			com.scroll = buf.g2();
			com.hide = buf.g1() == 1;

			int childCount = buf.g2();
			com.children = new int[childCount];
			com.childX = new int[childCount];
			com.childY = new int[childCount];

			for (int i = 0; i < childCount; i++) {
				com.children[i] = buf.g2();
				com.childX[i] = buf.g2b();
				com.childY[i] = buf.g2b();
			}
		}

		if (com.type == 1) {
			com.field707 = buf.g2();
			com.field715 = buf.g1() == 1;
		}

		if (com.type == 2) {
			com.invSlotObjId = new int[com.width * com.height];
			com.invSlotObjCount = new int[com.width * com.height];

			com.draggable = buf.g1() == 1;
			com.interactable = buf.g1() == 1;
			com.usable = buf.g1() == 1;
			com.swappable = buf.g1() == 1;
			com.marginX = buf.g1();
			com.marginY = buf.g1();

			com.invSlotOffsetX = new int[20];
			com.invSlotOffsetY = new int[20];
			com.invSlotGraphic = new Pix32[20];

			for (int i = 0; i < 20; i++) {
				int hasGraphic = buf.g1();
				if (hasGraphic == 1) {
					com.invSlotOffsetX[i] = buf.g2b();
					com.invSlotOffsetY[i] = buf.g2b();

					String graphic = buf.gjstr();
					if (graphic.length() > 0) {
						int spriteIndex = graphic.lastIndexOf(",");
						com.invSlotGraphic[i] = getImage(Integer.parseInt(graphic.substring(spriteIndex + 1)), graphic.substring(0, spriteIndex));
					}
				}
			}

			com.iop = new String[5];
			for (int i = 0; i < 5; i++) {
				com.iop[i] = buf.gjstr();

				if (com.iop[i].length() == 0) {
					com.iop[i] = null;
				}
			}
		}

		if (com.type == 3) {
			com.fill = buf.g1() == 1;
		}

		if (com.type == 4 || com.type == 1) {
			com.center = buf.g1() == 1;
			int font = buf.g1();
			if (fonts != null) {
				com.font = fonts[font];
			}
			com.shadowed = buf.g1() == 1;
		}

		if (com.type == 4) {
			com.text = buf.gjstr();
			com.activeText = buf.gjstr();
		}

		if (com.type == 1 || com.type == 3 || com.type == 4) {
			com.colour = buf.g4();
		}

		if (com.type == 3 || com.type == 4) {
			com.activeColour = buf.g4();
			com.overColour = buf.g4();
			com.activeOverColour = buf.g4();
		}

		if (com.type == 5) {
			String graphic = buf.gjstr();
			if (graphic.length() > 0) {
				int spriteIndex = graphic.lastIndexOf(",");
				com.graphic = getImage(Integer.parseInt(graphic.substring(spriteIndex + 1)), graphic.substring(0, spriteIndex));
			}

			String activeGraphic = buf.gjstr();
			if (activeGraphic.length() > 0) {
				int spriteIndex = activeGraphic.lastIndexOf(",");
				com.activeGraphic = getImage(Integer.parseInt(activeGraphic.substring(spriteIndex + 1)), activeGraphic.substring(0, spriteIndex));
			}
		}

		if (com.type == 6) {
			int model = buf.g1();
			if (model != 0) {
				com.modelType = 1;
				com.model = (model - 1 << 8) + buf.g1();
			}

			int activeModel = buf.g1();
			if (activeModel != 0) {
				com.activeModelType = 1;
				com.activeModel = (activeModel - 1 << 8) + buf.g1();
			}

			int anim = buf.g1();
			if (anim == 0) {
				com.anim = -1;
			} else {
				com.anim = (anim - 1 << 8) + buf.g1();
			}

			int activeAnim = buf.g1();
			if (activeAnim == 0) {
				com.activeAnim = -1;
			} else {
				com.activeAnim = (activeAnim - 1 << 8) + buf.g1();
			}

			com.zoom = buf.g2();
			com.xan = buf.g2();
			com.yan = buf.g2();
		}

		if (com.type == 7) {
			com.invSlotObjId = new int[com.width * com.height];
			com.invSlotObjCount = new int[com.width * com.height];

			com.center = buf.g1() == 1;
			int font = buf.g1();
			if (fonts != null) {
				com.font = fonts[font];
			}
			com.shadowed = buf.g1() == 1;
			com.colour = buf.g4();
			com.marginX = buf.g2b();
			com.marginY = buf.g2b();
			com.interactable = buf.g1() == 1;

			com.iop = new String[5];
			for (int i = 0; i < 5; i++) {
				com.iop[i] = buf.gjstr();

				if (com.iop[i].length() == 0) {
					com.iop[i] = null;
				}
			}
		}

		if (com.type == 8) {
			com.text = buf.gjstr();
		}

		if (com.buttonType == 2 || com.type == 2) {
			com.targetVerb = buf.gjstr();
			com.targetText = buf.gjstr();
			com.targetMask = buf.g2();
		}

		if (com.buttonType == 1 || com.buttonType == 4 || com.buttonType == 5 || com.buttonType == 6) {
			com.option = buf.gjstr();

			if (com.option.length() == 0) {
				if (com.buttonType == 1) {
					com.option = "Ok";
				}
				if (com.buttonType == 4) {
					com.option = "Select";
				}
				if (com.buttonType == 5) {
					com.option = "Select";
				}
				if (com.buttonType == 6) {
					com.option = "Continue";
				}
			}
		}

		return com;
	}

	@ObfuscatedName("EWIXBTLV.a(I[LJDPYRDAS;LATJMVOZR;LATJMVOZR;)V")
	public static void unpack(PixFont[] fonts, Jagfile interfaces, Jagfile media) {
		imageCache = new LruCache(50000);

		Component.media = media;
		Component.fonts = fonts;

		int layer = -1;
		Packet buf = new Packet(interfaces.read("data", null));
		int total = buf.g2();
		types = new Component[total];
		data = new byte[total][];

		while (buf.pos < buf.data.length) {
			int id = buf.g2();
			if (id == 65535) {
				layer = buf.g2();
				id = buf.g2();
			}

			int start = buf.pos;
			Component com = decode(layer, buf, id);
			byte[] copy = data[com.id] = new byte[buf.pos - start + 2];
			for (int i = start; i < buf.pos; i++) {
				copy[i - start + 2] = buf.data[i];
			}
			copy[0] = (byte) (layer >> 8);
			copy[1] = (byte) layer;
		}

		Component.media = null;
	}

	@ObfuscatedName("EWIXBTLV.a(ZI)V")
	/**
	 * Whether the server can transmit an inventory to this component.
	 *
	 * ONLY THE TWO INVENTORY TYPES HAVE THE ARRAY. {@link #decode} allocates invSlotObjId under
	 * `type == 2` and `type == 7` and nowhere else, so on a layer, a model or a label it is
	 * null - and the three UPDATE_INV packets wrote straight into it without asking. A content
	 * script that named the wrong component therefore did not show an empty window: the write
	 * threw inside readPacket, the catch at the bottom of readPacket calls logout(), and the
	 * player was thrown out of the game.
	 *
	 * That is exactly what opening a treasure trail puzzle box did, for as long as the puzzle
	 * box existed: trail_puzzle.rs2 transmitted the pieces to com_3, the Hint button, instead of
	 * com_2, the 5x5 grid. The content is fixed and has a check of its own now
	 * (tools/invtransmit.py there), but the client should not be one typo away from logging
	 * everybody out, so the packets ask this first and ignore a transmit they cannot land.
	 */
	public static boolean holdsInv(Component com) {
		return com != null && com.invSlotObjId != null && com.invSlotObjCount != null;
	}

	public static void unloadCom(int arg1) {
		if (arg1 == -1) {
			return;
		}

		for (int var2 = 0; var2 < types.length; var2++) {
			if (types[var2] != null && types[var2].layer == arg1 && types[var2].type != 2) {
				types[var2] = null;
			}
		}
	}

	@ObfuscatedName("EWIXBTLV.a(ILLZYQDKJV;II)V")
	public static void cacheModel(int type, Model model, int id) {
		modelCache.clear();

		if (model != null && type != 4) {
			modelCache.put(model, (long) ((type << 16) + id));
		}
	}

	@ObfuscatedName("EWIXBTLV.a(Z)V")
	public static void unload() {
		types = null;
		media = null;
		imageCache = null;
		fonts = null;
		data = null;
	}

	@ObfuscatedName("EWIXBTLV.a(IIIZ)LLZYQDKJV;")
	public Model getModel(int primaryTransformId, int secondaryTransformId, boolean arg3) {
		return this.getModel(primaryTransformId, secondaryTransformId, arg3, -1, -1, 0, 0);
	}

	/**
	 * getModel posed part way to the next frame (Animation Smoothing): both transforms move towards
	 * the frame after them, cycle of the delay cycles in. Next frames of -1 are getModel as before.
	 */
	public Model getModel(int primaryTransformId, int secondaryTransformId, boolean arg3, int primaryNext, int secondaryNext, int cycle, int delay) {
		ambient = 64;
		contrast = 768;

		Model model;
		if (arg3) {
			model = this.loadModel(this.activeModelType, this.activeModel);
		} else {
			model = this.loadModel(this.modelType, this.model);
		}

		if (model == null) {
			return null;
		} else if (primaryTransformId == -1 && secondaryTransformId == -1 && model.faceColour == null) {
			return model;
		}

		model = new Model(false, false, true, model, AnimFrame.isNull(primaryTransformId) & AnimFrame.isNull(secondaryTransformId));

		if (primaryTransformId != -1 || secondaryTransformId != -1) {
			model.createLabelReferences();
		}

		if (primaryTransformId != -1) {
			if (primaryNext == -1) {
				model.applyTransform(primaryTransformId);
			} else {
				model.applyTransform(primaryTransformId, primaryNext, cycle, delay);
			}
		}

		if (secondaryTransformId != -1) {
			if (secondaryNext == -1) {
				model.applyTransform(secondaryTransformId);
			} else {
				model.applyTransform(secondaryTransformId, secondaryNext, cycle, delay);
			}
		}

		model.calculateNormals(ambient, contrast, -50, -10, -50, true);
		return model;
	}
}
