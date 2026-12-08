package jagex2.client.plugin;

import jagex2.graphics.Pix32;

/**
 * An image from the client's cache, for an overlay to draw.
 *
 * WHY A WRAPPER. The client's own image class is Pix32, a decompiled class whose fields are
 * called wi, hi, owi and ohi, and whose plotSprite takes (y, x) in that order. A plugin drawing a
 * skill icon should not have to know any of that, and nothing outside this class does - if Pix32
 * is ever cleaned up, this absorbs it.
 *
 * WHERE THEY COME FROM. A plugin does not load sprites; it asks for one by what it is, such as
 * {@link PluginContext#getSkillIcon(int)}. There is no "give me the sprite cache" method, because
 * the names and indices inside that cache are the client's business and change with it.
 */
public final class Sprite {

	final Pix32 image;

	Sprite(Pix32 image) {
		this.image = image;
	}

	/** Wraps an image, or returns null for a missing one, so callers test one thing. */
	static Sprite of(Pix32 image) {
		return image == null ? null : new Sprite(image);
	}

	public int width() {
		return this.image.wi;
	}

	public int height() {
		return this.image.hi;
	}

	/**
	 * Rune pouch (API 26): the same picture cut down to its drawn pixels, or this sprite when it has
	 * none to cut. An item's icon is a 32x32 canvas with the item somewhere in it, and shrinking the
	 * whole canvas to RuneLite's 11-pixel rune leaves a rune of 7; cut first, the rune fills the 11.
	 */
	public Sprite trimmed() {
		int w = this.image.wi;
		int h = this.image.hi;
		int[] px = this.image.pixels;
		if (w <= 0 || h <= 0 || px == null) {
			return this;
		}
		int left = w;
		int top = h;
		int right = -1;
		int bottom = -1;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int at = y * w + x;
				if (at < px.length && px[at] != 0) {
					left = Math.min(left, x);
					right = Math.max(right, x);
					top = Math.min(top, y);
					bottom = Math.max(bottom, y);
				}
			}
		}
		if (right < 0 || left == 0 && top == 0 && right == w - 1 && bottom == h - 1) {
			return this;
		}
		Pix32 cut = new Pix32(right - left + 1, bottom - top + 1);
		for (int y = top; y <= bottom; y++) {
			System.arraycopy(px, y * w + left, cut.pixels, (y - top) * cut.wi, cut.wi);
		}
		return new Sprite(cut);
	}

	/**
	 * The same image as something Swing can draw, for a sidebar page.
	 *
	 * WHY THIS IS HERE AND NOT IN THE UI. Pix32 holds its pixels with no alpha channel at all -
	 * there is one transparent colour and it is 0, pure black - so turning one into a
	 * BufferedImage means knowing that rule. It is the client's rule, it has bitten this
	 * codebase before in the loot beams, and it belongs behind the same wrapper that already
	 * hides wi and hi rather than being rediscovered by every page that wants an item icon.
	 *
	 * A BLACK PIXEL IN THE ARTWORK IS LOST, which is the cost of a one-colour key and is why
	 * item icons are drawn over a dark panel here rather than cut out onto a light one.
	 */
	public java.awt.image.BufferedImage toImage() {
		int w = this.image.wi;
		int h = this.image.hi;
		if (w <= 0 || h <= 0 || this.image.pixels == null) {
			return null;
		}
		java.awt.image.BufferedImage out =
			new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
		int[] argb = new int[w * h];
		int[] pixels = this.image.pixels;
		for (int i = 0; i < argb.length && i < pixels.length; i++) {
			argb[i] = pixels[i] == 0 ? 0 : 0xFF000000 | pixels[i];
		}
		out.setRGB(0, 0, w, h, argb, 0, w);
		return out;
	}

	/**
	 * Skill calculator (level 30): this image as one of the plugin's own, that the cache can never
	 * draw over.
	 *
	 * WHY A PLUGIN WOULD KEEP ONE. An item's icon is rendered from its model and kept in the cache's
	 * round-robin of a hundred, so asking for the same icon every tick is free only while fewer
	 * than a hundred are asked for. A page of three hundred items - Construction's furniture -
	 * would push every one of them out and render it again each time the page is read. A copy
	 * taken once is read for nothing after that.
	 */
	public Sprite copy() {
		Pix32 out = new Pix32(this.image.wi, this.image.hi);
		int[] from = this.image.pixels;
		if (from != null) {
			System.arraycopy(from, 0, out.pixels, 0, Math.min(from.length, out.pixels.length));
		}
		out.owi = this.image.owi;
		out.ohi = this.image.ohi;
		out.xof = this.image.xof;
		out.yof = this.image.yof;
		return new Sprite(out);
	}
}
