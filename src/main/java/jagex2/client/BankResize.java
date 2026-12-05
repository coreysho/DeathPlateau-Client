package jagex2.client;

import jagex2.config.Component;

/**
 * The OSRS bank, taller in resizable mode, as Old School's grows: the same width, as tall as the
 * open area allows, more rows of items, the bottom bar kept at the bottom.
 *
 * OLD SCHOOL'S RULE is client script 840 (bankmain_size_check) in the OSRS cache, which runs on a
 * timer while interface 12 is open: when the area it sits in changes size, it sets the bank's root
 * to 488 x min(800, H - 3), H being that area's height, and centres it. Nothing else in the
 * interface has a size of its own: the contents, the item container and its scrollbar are all
 * "parent minus so much", so they follow the root, and the bottom bar and the incinerator are
 * placed from the bottom, so they ride down with it. There is no minimum written anywhere; the
 * 330 the interface is drawn at is simply what it is given in fixed mode.
 *
 * HERE the bank is interface 12 drawn inside a 377 main interface, a 512 x 334 root with the
 * 488 x 330 window at (12, 2) (content: tools/bankgeom.py), and the 377 format has no size modes.
 * So the client does what the modes would have done, while the bank is drawn and while its menu
 * is built, and puts every number back as soon as it has:
 *
 * <pre>
 *     window height   min(MAX_WINDOW_H, openH - MARGIN), and never under the 330 it already is
 *     extra           that minus 330
 *     root            334 + extra tall, centred in the open area (top clamped to 0)
 *     below the line  moved down by extra       (the bottom bar, the incinerator, the bottom of the frame)
 *     across the line layers and boxes grow by extra (the item layer, the settings menu);
 *                     a frame or backing tile is drawn again every tile height down the gap
 * </pre>
 *
 * THE LINE is the top of the bank's bottom group: the root's child layer that holds the incinerator
 * (clientcode 222) a layer down - bank_main:bankbottom. The bank is only recognised by that shape,
 * and by the item layer (the grid's parent, clientcode 206) straddling the line, so the 377-look
 * bank of phase 2 and 3, which has the incinerator straight under the root and its item layer above
 * it, never matches and is never stretched.
 *
 * NOTHING IS LEFT CHANGED. apply() and restore() bracket one draw or one menu build on the client
 * thread, in a try/finally, so the Component definitions are what the cache and the server made
 * them at every other moment - when a packet arrives, when a plugin looks, when any other
 * interface is open. That is also why a window resized with the bank open re-lays it out on the
 * next frame: nothing is remembered from the last one.
 */
public final class BankResize {

	/** Interface 12's root in fixed mode, and the 377 root it is drawn in. */
	public static final int WINDOW_H = 330;
	public static final int ROOT_H = 334;
	/** Script 840: min(800, H - 3). */
	public static final int MAX_WINDOW_H = 800;
	public static final int MARGIN = 3;

	/** How a child of the bank's root is treated. */
	public static final int KEEP = 0;
	public static final int MOVE = 1;
	public static final int STRETCH = 2;
	public static final int REPEAT = 3;

	/** How much taller than 330 the bank is in an open area this tall: 0 when it cannot grow. */
	public static int extra(int openH) {
		return Math.max(0, Math.min(MAX_WINDOW_H, openH - MARGIN) - WINDOW_H);
	}

	/** The root's top in the open area, for a bank this much taller: centred, never above it. */
	public static int rootY(int openH, int extra) {
		return Math.max(0, (openH - (ROOT_H + extra)) / 2);
	}

	public final Component root;
	public final int extra;
	/** The root's child that holds the item grid, and the bottom group's; indexes into root.children. */
	public final int items;
	public final int bottom;
	/** The root's y where growing starts: the bottom group's top. */
	public final int line;
	/** The grid's gap under each row, which its re-fit counts under the last row too. */
	private final int gridMarginY;
	/** KEEP, MOVE, STRETCH or REPEAT, per root child. */
	private final int[] kind;
	/** What apply() changed, to be put back. */
	private final int[] savedChildY;
	private final int[] savedHeight;
	private final int[] savedScroll;
	private int savedRootHeight;
	private boolean applied;

	private BankResize(Component root, int extra, int items, int bottom) {
		this.root = root;
		this.extra = extra;
		this.items = items;
		this.bottom = bottom;
		this.line = root.childY[bottom];
		this.gridMarginY = gridMarginY(child(root, items));
		int n = root.children.length;
		this.kind = new int[n];
		this.savedChildY = new int[n];
		this.savedHeight = new int[n];
		this.savedScroll = new int[n];
		for (int i = 0; i < n; i++) {
			Component c = child(root, i);
			if (c == null) {
				continue;
			}
			int y = root.childY[i];
			if (y >= this.line) {
				this.kind[i] = MOVE;
			} else if (y + c.height > this.line) {
				if (c.type == 0 || c.type == 3) {
					this.kind[i] = STRETCH;
				} else if (c.type == 5) {
					this.kind[i] = REPEAT;
				}
			}
		}
	}

	/**
	 * The plan for stretching this root by extra, or null when it is not the Old School bank (or
	 * there is nothing to stretch). Built fresh for every use: it is a handful of loops over one
	 * interface, and remembering it would mean noticing when the interface is reloaded.
	 */
	public static BankResize plan(Component root, int extra) {
		if (extra <= 0 || root == null || root.type != 0 || root.children == null || root.childY == null) {
			return null;
		}
		int items = -1;
		int bottom = -1;
		for (int i = 0; i < root.children.length; i++) {
			Component c = child(root, i);
			if (c == null || c.type != 0 || c.children == null) {
				continue;
			}
			if (items == -1 && holds(c, BankOsrs.GRID_CODE, 1)) {
				items = i;
			}
			if (bottom == -1 && holds(c, BankOsrs.INCINERATOR_CODE, 2)) {
				bottom = i;
			}
		}
		if (items == -1 || bottom == -1 || items == bottom) {
			return null;
		}
		int top = root.childY[items];
		int line = root.childY[bottom];
		if (!(top < line && line < top + child(root, items).height)) {
			return null; // the item layer does not reach down past the bottom group: not this layout
		}
		return new BankResize(root, extra, items, bottom);
	}

	private static int gridMarginY(Component layer) {
		for (int i = 0; layer != null && i < layer.children.length; i++) {
			Component c = child(layer, i);
			if (c != null && c.clientCode == BankOsrs.GRID_CODE) {
				return Math.max(0, c.marginY);
			}
		}
		return 0;
	}

	/** Whether a component with this clientcode is exactly depth layers below the layer. */
	private static boolean holds(Component layer, int clientCode, int depth) {
		for (int i = 0; i < layer.children.length; i++) {
			Component c = child(layer, i);
			if (c == null) {
				continue;
			}
			if (depth == 1) {
				if (c.clientCode == clientCode) {
					return true;
				}
			} else if (c.type == 0 && c.children != null && holds(c, clientCode, depth - 1)) {
				return true;
			}
		}
		return false;
	}

	private static Component child(Component layer, int i) {
		try {
			return Component.get(layer.children[i]);
		} catch (RuntimeException e) {
			return null;
		}
	}

	public int kind(int i) {
		return this.kind[i];
	}

	/** Grow the bank. Every change is undone by restore(); call them in a try/finally. */
	public void apply() {
		if (this.applied) {
			throw new IllegalStateException("the bank is already stretched");
		}
		this.applied = true;
		this.savedRootHeight = this.root.height;
		this.root.height += this.extra;
		for (int i = 0; i < this.kind.length; i++) {
			this.savedChildY[i] = this.root.childY[i];
			if (this.kind[i] == MOVE) {
				this.root.childY[i] += this.extra;
			} else if (this.kind[i] == STRETCH) {
				Component c = child(this.root, i);
				this.savedHeight[i] = c.height;
				this.savedScroll[i] = c.scroll;
				c.height += this.extra;
				// The scroll height is the client's (IF_SETINVWINDOW's re-fit: the rows, or the
				// layer's own height when they are fewer), worked out against the short layer. A
				// layer at least as tall as its rows does not scroll, so it is the new height. The
				// re-fit counts the gap under the last row too, which scrolled a bank that fits by
				// those few pixels; the item layer leaves that gap out here, so a bank whose rows
				// all show does not scroll at all. (The fixed bank keeps the 377 re-fit as it was.)
				int slack = i == this.items ? this.gridMarginY : 0;
				if (c.scroll != 0 && c.scroll - slack <= c.height) {
					c.scroll = c.height;
				}
				// The scroll POSITION is the player's, not the layout's, so it is not put back: it
				// is clamped to what the taller view can scroll, as the draw would clamp it, so a
				// menu built before the next draw hits the rows that draw will show.
				if (c.scroll != 0 && c.field713 > c.scroll - c.height) {
					c.field713 = Math.max(0, c.scroll - c.height);
				}
			}
		}
	}

	/** Put back exactly what apply() changed. */
	public void restore() {
		if (!this.applied) {
			return;
		}
		this.applied = false;
		this.root.height = this.savedRootHeight;
		for (int i = 0; i < this.kind.length; i++) {
			this.root.childY[i] = this.savedChildY[i];
			if (this.kind[i] == STRETCH) {
				Component c = child(this.root, i);
				c.height = this.savedHeight[i];
				c.scroll = this.savedScroll[i];
			}
		}
	}

	/**
	 * For a REPEAT tile (root child i), the next offset below its own place to draw it again at,
	 * after the one at prev (start with 0), or 0 when the gap is filled. A tile every tile height,
	 * then one more exactly extra down - where the tile would have been moved to - so the gap is
	 * covered edge to edge and nothing is drawn past where the window ends.
	 */
	public int nextRepeat(int i, int prev) {
		if (i < 0 || i >= this.kind.length || this.kind[i] != REPEAT || prev >= this.extra) {
			return 0;
		}
		Component c = child(this.root, i);
		int h = c == null ? 0 : c.height;
		if (h <= 0) {
			return prev == 0 ? this.extra : 0;
		}
		int next = prev + h;
		return next < this.extra ? next : this.extra;
	}
}
