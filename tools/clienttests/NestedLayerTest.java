/*
 * Headless test for a layer inside a scrolling layer: a list whose rows are layers of their own.
 *
 * WHAT THIS GUARDS. 377 clipped every layer to its own box and nothing else, so a row that was a
 * layer was drawn whole wherever the scroll put it: under the end of the list, over its top edge,
 * across the window's border. The Collection Log's page list, the clan's rank list and the emote
 * tab are built that way. And it guards the other side: outside a scrolling layer a layer may still
 * reach past its parent, which two combat tabs do on purpose.
 */
package jagex2.client;

import jagex2.config.Component;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix8;

public class NestedLayerTest {

	static final int W = 200;
	static final int H = 200;
	static final int ROOT = 0;
	static final int LIST = 1;
	static final int ROW = 2;
	static final int ROWS = 10;
	static final int ROW_H = 15;
	static final int LIST_X = 20;
	static final int LIST_Y = 40;
	static final int LIST_W = 100;
	static final int LIST_H = 50;
	static final int COLOUR = 0x102000;

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static Component layer(int id, int w, int h, int scroll, int... children) {
		Component c = new Component();
		c.id = id;
		c.type = 0;
		c.width = w;
		c.height = h;
		c.scroll = scroll;
		c.children = children;
		c.childX = new int[children.length];
		c.childY = new int[children.length];
		Component.types[id] = c;
		return c;
	}

	static void rect(int id, int w, int h, int colour) {
		Component c = new Component();
		c.id = id;
		c.type = 3;
		c.width = w;
		c.height = h;
		c.fill = true;
		c.colour = colour;
		Component.types[id] = c;
	}

	static int box(int row) {
		return ROW + ROWS * 2 + row;
	}

	/** A window with a list of ten rows, each a layer holding a layer holding a filled box. */
	static Component window(int scroll) {
		Component.types = new Component[ROW + ROWS * 3];
		int[] rows = new int[ROWS];
		for (int i = 0; i < ROWS; i++) {
			rect(box(i), LIST_W, ROW_H, COLOUR + i);
			layer(ROW + ROWS + i, LIST_W, ROW_H, 0, box(i));
			layer(ROW + i, LIST_W, ROW_H, 0, ROW + ROWS + i);
			rows[i] = ROW + i;
		}
		Component list = layer(LIST, LIST_W, LIST_H, scroll, rows);
		for (int i = 0; i < ROWS; i++) {
			list.childY[i] = i * ROW_H;
		}
		Component root = layer(ROOT, W, H, 0, LIST);
		root.childX[0] = LIST_X;
		root.childY[0] = LIST_Y;
		return root;
	}

	static int[] draw(Client client, Component root) {
		int[] px = new int[W * H];
		Pix2D.bind(W, H, px);
		client.drawInterface(0, 0, root, 0);
		return px;
	}

	/** {first line, last line} a row's box is seen on, or null. */
	static int[] lines(int[] px, int row) {
		int[] found = null;
		for (int y = 0; y < H; y++) {
			if (px[y * W + LIST_X + 5] == COLOUR + row) {
				if (found == null) {
					found = new int[] { y, y };
				}
				found[1] = y;
			}
		}
		return found;
	}

	static boolean at(int[] px, int row, int from, int to) {
		int[] l = lines(px, row);
		return l != null && l[0] == from && l[1] == to;
	}

	static boolean anyOutside(int[] px) {
		for (int row = 0; row < ROWS; row++) {
			int[] l = lines(px, row);
			if (l != null && (l[0] < LIST_Y || l[1] >= LIST_Y + LIST_H)) {
				return true;
			}
		}
		return false;
	}

	public static void main(String[] args) throws Exception {
		Client client = new Client();
		// A 1x1 clear sprite for the bar's two arrows, which come from the cache.
		byte[] dat = { 0, 0, 0 };
		byte[] index = { 0, 1, 0, 1, 1, 0, 0, 0, 1, 0, 1, 0 };
		client.imageScrollbar0 = new Pix8(dat, index, 0);
		client.imageScrollbar1 = new Pix8(dat, index, 0);

		System.out.println("1. a scrolling list of rows that are layers");
		Component root = window(ROWS * ROW_H);
		int[] px = draw(client, root);
		check(at(px, 0, 40, 54) && at(px, 1, 55, 69) && at(px, 2, 70, 84), "at the top, the rows that fit are drawn whole");
		check(at(px, 3, 85, 89), "the row across the bottom edge is cut at it");
		check(lines(px, 4) == null && !anyOutside(px), "no row is drawn past the end of the list");

		Component.types[LIST].field713 = 20;
		px = draw(client, root);
		check(lines(px, 0) == null && at(px, 1, 40, 49), "scrolled, the row across the top edge is cut at it");
		check(at(px, 4, 80, 89) && !anyOutside(px), "...and so is the one at the bottom");

		Component.types[LIST].field713 = 9999;
		px = draw(client, root);
		check(at(px, 9, 75, 89) && !anyOutside(px), "scrolled to the end, the last row sits on the bottom edge");
		check(Pix2D.left == 0 && Pix2D.top == 0 && Pix2D.right == W && Pix2D.bottom == H, "the clip is put back afterwards");

		System.out.println();
		System.out.println("2. a layer that does not scroll");
		px = draw(client, window(0));
		check(at(px, 4, 100, 114) && at(px, 9, 175, 189), "a layer may still reach past its parent, as the combat tabs' do");

		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed");
		System.exit(0);
	}
}
