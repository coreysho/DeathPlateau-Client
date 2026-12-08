package jagex2.client.plugin;

import jagex2.graphics.Pix2D;
import jagex2.graphics.PixFont;

/**
 * Everything an overlay is allowed to draw with.
 *
 * Colours are 0xRRGGBB; a top byte is dropped - java.awt.Color.getRGB() sets it to 0xFF, and in the
 * frame a top byte means "show the GPU plugin's scene here" (Pix2D.seeThrough), so an overlay
 * drawn with one would punch holes in the picture.
 *
 * WHY A FACADE AND NOT Pix2D ITSELF. Pix2D is decompiled code: fillRect takes (height, y, colour,
 * width, x), drawRect takes (y, height, colour, x, width), and fillRectTrans takes a sixth
 * argument that is the x. Nobody writing a plugin should have to know that, and nothing outside
 * this file should depend on it - if those signatures are ever cleaned up, this class absorbs the
 * change and every plugin keeps working.
 *
 * COORDINATES ARE VIEWPORT-LOCAL. Overlays render with the viewport bound, so 0,0 is its top-left
 * corner and the drawable area is {@link #width()} x {@link #height()}. Drawing outside that is
 * clipped, not an error.
 *
 * THE AREA IS NOT A CONSTANT. It was 512x334 in the fixed window and still is, but the resizable
 * display modes give the game the whole window - so an overlay anchored to a corner has to ask
 * each frame rather than assume. These are the same numbers the client's own xp drops anchor to
 * (Layout.openW/openH), which keeps a plugin clear of the chatbox and the side panels the way
 * they are.
 *
 * TEXT IS DRAWN FROM ITS BASELINE, which is how the client's own fonts work: y is the bottom of
 * the line, not the top. {@link #lineHeight()} is there to step between rows.
 */
public final class OverlayGraphics {

	/** The fixed window's viewport, and the smallest the drawable area is ever reported as. */
	public static final int FIXED_WIDTH = 512;
	public static final int FIXED_HEIGHT = 334;

	public static final int FONT_SMALL = 0;   // plain 11
	public static final int FONT_NORMAL = 1;  // plain 12
	public static final int FONT_BOLD = 2;    // bold 12

	/**
	 * The three sizes as a player picks them, for {@code @ConfigItem(choices = FONT_CHOICES)}.
	 *
	 * HERE RATHER THAN IN EACH PLUGIN, because a drop-down whose entries no branch matches is a
	 * control that silently does nothing and the compiler cannot see it - both sides are strings.
	 * Two plugins had their own copy of these three words and their own parse of them; one list
	 * and one parse cannot disagree.
	 */
	public static final String FONT_CHOICE_NORMAL = "Normal";
	public static final String FONT_CHOICE_BOLD = "Bold";
	public static final String FONT_CHOICE_SMALL = "Small";

	public static final String[] FONT_CHOICES = {
		FONT_CHOICE_NORMAL, FONT_CHOICE_BOLD, FONT_CHOICE_SMALL
	};

	/**
	 * One of {@link #FONT_CHOICES} as a font constant, falling back to plain 12.
	 *
	 * Anything unreadable is the fallback rather than an exception: this is called from render,
	 * per frame, and a setting left behind by a release that offered a fourth size must not throw
	 * out of a draw.
	 */
	public static int fontFor(String choice) {
		if (FONT_CHOICE_BOLD.equals(choice)) {
			return FONT_BOLD;
		}
		return FONT_CHOICE_SMALL.equals(choice) ? FONT_SMALL : FONT_NORMAL;
	}

	private final PixFont small;
	private final PixFont normal;
	private final PixFont bold;

	private PixFont font;

	private int width = FIXED_WIDTH;
	private int height = FIXED_HEIGHT;

	/** Where clickable()/scrollable() put their regions. Set by the manager each frame. */
	private InteractiveRegions regions;

	/** Whose regions these are, so a plugin that is turned off takes its clicks with it. */
	private Plugin owner;

	/**
	 * Where the player has dragged this overlay to, as an offset added to everything it draws.
	 *
	 * THIS IS WHY NO PLUGIN HAD TO CHANGE TO BECOME DRAGGABLE. An overlay works out where it
	 * wants to be - a corner, a margin, a column under a tile - and this class quietly adds the
	 * player's offset on the way to the screen. The overlay never knows it moved, which is also
	 * what keeps the two plugins already published draggable without being rebuilt.
	 *
	 * Set by the manager before each overlay renders, and zero for an overlay nobody has moved.
	 */
	private int offsetX;
	private int offsetY;

	/**
	 * The bounding box of everything drawn since the last reset, in screen coordinates.
	 *
	 * Recorded rather than declared, because an overlay has never had to say how big it is and
	 * asking every one of them to start would be a change to the API and a chance to get wrong.
	 * What it draws is what it occupies, which is also exactly what a player would try to grab.
	 *
	 * Empty - left greater than right - when nothing was drawn.
	 */
	private int left;
	private int top;
	private int right;
	private int bottom;

	OverlayGraphics(PixFont small, PixFont normal, PixFont bold) {
		this.small = small;
		this.normal = normal;
		this.bold = bold;
		this.font = normal;
	}

	/** Something an overlay drew that the player can turn the wheel on. */
	public interface Scrolled {

		/** delta is the wheel's turn: negative is up, positive is down. */
		void onScroll(int delta);
	}

	/**
	 * Records a string's box, given the position the overlay asked for.
	 *
	 * Text is drawn from its BASELINE - y is the bottom of the line, not the top - so the box
	 * runs from one line height above y to a couple of pixels below it, which is where a
	 * descender and the client's own text shadow land. Getting this backwards would put an
	 * overlay's grab area a whole line below the words a player is looking at.
	 */
	private void markText(int x, int y, String text) {
		if (this.font == null || text == null) {
			return;
		}
		int wide = this.font.stringWidTag(text);
		int tall = this.lineHeight();
		this.mark(this.tx(x), this.ty(y) - tall, wide, tall + 2);
	}

	/**
	 * Marks a rectangle the overlay just drew as clickable. A click inside it runs the action and
	 * is CONSUMED - it will not also walk the player or open a menu.
	 *
	 * Declared while drawing, on purpose: the overlay has just worked out where the thing is, and
	 * saying so costs it nothing. Regions last one frame, so an overlay that stops drawing a
	 * thing stops it being clickable in the same breath.
	 *
	 * Later regions win where two overlap, matching what a player sees: the thing drawn last is
	 * the thing on top.
	 */
	public void clickable(int x, int y, int width, int height, Runnable onClick) {
		if (onClick != null && this.regions != null) {
			// Offset like everything else: a region left where the overlay USED to be is a
			// button the player can press by clicking empty space.
			this.regions.add(this.tx(x), this.ty(y), width, height, onClick, null, this.owner);
		}
	}

	/** The same for the wheel: a turn inside the rectangle goes to the overlay, not the camera. */
	public void scrollable(int x, int y, int width, int height, Scrolled onScroll) {
		if (onScroll != null && this.regions != null) {
			this.regions.add(this.tx(x), this.ty(y), width, height, null, onScroll, this.owner);
		}
	}

	/**
	 * Called before each overlay renders, so one overlay's font choice cannot leak into the next,
	 * and so every overlay in a frame is told the same drawable area.
	 */
	void reset(int width, int height, InteractiveRegions regions, Plugin owner,
		int offsetX, int offsetY) {
		this.font = this.normal;
		this.width = width;
		this.height = height;
		this.regions = regions;
		this.owner = owner;
		this.offsetX = offsetX;
		this.offsetY = offsetY;
		this.left = Integer.MAX_VALUE;
		this.top = Integer.MAX_VALUE;
		this.right = Integer.MIN_VALUE;
		this.bottom = Integer.MIN_VALUE;
	}

	/** x in screen coordinates: where the overlay asked for, plus where it has been dragged. */
	private int tx(int x) {
		return x + this.offsetX;
	}

	private int ty(int y) {
		return y + this.offsetY;
	}

	/**
	 * Records a rectangle as part of what this overlay occupies. Takes SCREEN coordinates - call
	 * it with tx/ty already applied, so the box is where the thing ended up rather than where it
	 * was asked for.
	 */
	private void mark(int x, int y, int width, int height) {
		if (width <= 0 || height <= 0) {
			return;
		}
		if (x < this.left) {
			this.left = x;
		}
		if (y < this.top) {
			this.top = y;
		}
		if (x + width > this.right) {
			this.right = x + width;
		}
		if (y + height > this.bottom) {
			this.bottom = y + height;
		}
	}

	/**
	 * What the last overlay to render occupies, or null if it drew nothing.
	 *
	 * Four ints rather than a Rectangle: this is read once per overlay per frame by the manager
	 * and allocating for it would be a garbage-per-frame answer to a question with four numbers
	 * in it.
	 */
	boolean hasBounds() {
		return this.left <= this.right && this.top <= this.bottom;
	}

	int boundsLeft() {
		return this.left;
	}

	int boundsTop() {
		return this.top;
	}

	int boundsRight() {
		return this.right;
	}

	int boundsBottom() {
		return this.bottom;
	}

	/** Width of the area an overlay may draw in, this frame. */
	public int width() {
		return this.width;
	}

	/** Height of the area an overlay may draw in, this frame. */
	public int height() {
		return this.height;
	}

	public OverlayGraphics setFont(int which) {
		if (which == FONT_SMALL) {
			this.font = this.small;
		} else if (which == FONT_BOLD) {
			this.font = this.bold;
		} else {
			this.font = this.normal;
		}
		return this;
	}

	/**
	 * Draws text with a black drop shadow, the way the client labels things in the world. Honours
	 * the client's own colour tags, so "@gre@done" comes out green.
	 */
	public void text(int x, int y, String text, int colour) {
		text = drawable(text);
		if (text != null && this.font != null) {
			this.markText(x, y, text);
			this.font.drawStringTag(colour & 0xFFFFFF, this.tx(x), this.ty(y), true, text);
		}
	}

	/** Text with no shadow. Cheaper, and easier to read on a solid background. */
	public void textFlat(int x, int y, String text, int colour) {
		text = drawable(text);
		if (text != null && this.font != null) {
			this.markText(x, y, text);
			this.font.drawString(this.tx(x), colour & 0xFFFFFF, this.ty(y), text);
		}
	}

	/** Shadowed text centred on x. */
	public void textCentred(int x, int y, String text, int colour) {
		text = drawable(text);
		if (text != null && this.font != null) {
			int centred = x - this.font.stringWidTag(text) / 2;
			this.markText(centred, y, text);
			this.font.drawStringTag(colour & 0xFFFFFF, this.tx(centred), this.ty(y), true, text);
		}
	}

	/**
	 * Centred, with a black outline instead of the drop shadow.
	 *
	 * A shadow is one offset copy, so text over a light wall or a sandy floor loses its left and
	 * top edges into the background - which is most of Al Kharid. An outline is the same trick in
	 * four directions and stays legible over anything.
	 *
	 * FOUR OFFSETS, NOT EIGHT. Five draws per label rather than nine, and the diagonals add almost
	 * nothing at this font size; a ground pile can be a dozen rows and this runs per row per
	 * frame. The outline passes are flat, not shadowed, or each of them would cast its own.
	 */
	public void textCentredOutlined(int x, int y, String text, int colour) {
		text = drawable(text);
		if (text == null || this.font == null) {
			return;
		}
		int centred = x - this.font.stringWidTag(text) / 2;
		this.markText(centred, y, text);
		int left = this.tx(centred);
		int top = this.ty(y);
		this.font.drawString(left - 1, 0, top, text);
		this.font.drawString(left + 1, 0, top, text);
		this.font.drawString(left, 0, top - 1, text);
		this.font.drawString(left, 0, top + 1, text);
		this.font.drawStringTag(colour & 0xFFFFFF, left, top, false, text);
	}

	/** Shadowed text ending at x, for right-aligned columns. */
	public void textRight(int x, int y, String text, int colour) {
		text = drawable(text);
		if (text != null && this.font != null) {
			int aligned = x - this.font.stringWidTag(text);
			this.markText(aligned, y, text);
			this.font.drawStringTag(colour & 0xFFFFFF, this.tx(aligned), this.ty(y), true, text);
		}
	}

	/** Width the current font would need for the text, colour tags excluded. */
	public int textWidth(String text) {
		return this.font == null ? 0 : this.font.stringWidTag(drawable(text));
	}

	/**
	 * THE TEXT AS THIS FONT CAN ACTUALLY DRAW IT, which is printable ASCII and nothing else.
	 *
	 * WHAT THIS IS FOR, because it reads like belt and braces and is not. PixFont keeps its
	 * glyphs in arrays of 256 indexed by the character itself - charMask[c], charAdvance[c] -
	 * so a character above 255 is an ArrayIndexOutOfBoundsException the moment anything measures
	 * or draws it, and one between 127 and 255 the 2004 font never defined is a null mask and an
	 * NPE inside plotLetter. Neither is catchable by the plugin that asked: it is five frames to
	 * MAX_RENDER_ERRORS and the plugin is turned off, and back on it goes straight back to
	 * drawing the same string.
	 *
	 * WHICH IS NOT HYPOTHETICAL. The quest helper's own step table carried a typographic
	 * apostrophe in 32 rows across 16 quests - "Go to Doric's hut", written with a curly quote -
	 * and The Knight's Sword had one in its FIRST leg, so the plugin died on the first step of an
	 * early quest and died again every time a player switched it back on.
	 *
	 * A PLUGIN CANNOT BE EXPECTED TO KNOW THIS. Half the strings it draws come out of the cache
	 * or off the wire - an npc's name, a step from a table, a line somebody typed - so the one
	 * place that can be sure is the one that hands them to the font. The common typographic
	 * characters come out as what they are imitations of, so "Doric's" still reads as "Doric's",
	 * and anything else is a question mark rather than a dead plugin.
	 *
	 * Allocates NOTHING for text that is already drawable, which is nearly all of it.
	 */
	static String drawable(String text) {
		if (text == null) {
			return null;
		}
		int bad = -1;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c < ' ' || c > '~') {
				bad = i;
				break;
			}
		}
		if (bad < 0) {
			return text;
		}
		StringBuilder out = new StringBuilder(text.length() + 8);
		out.append(text, 0, bad);
		for (int i = bad; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c >= ' ' && c <= '~') {
				out.append(c);
			} else if (c == '\u2018' || c == '\u2019' || c == '\u201A' || c == '\u201B' || c == '\u00B4') {
				out.append('\'');
			} else if (c == '\u201C' || c == '\u201D' || c == '\u201E' || c == '\u201F' || c == '\u00AB' || c == '\u00BB') {
				out.append('"');
			} else if (c >= '\u2010' && c <= '\u2015') {
				out.append('-');
			} else if (c == '\u2026') {
				out.append("...");
			} else if (c == '\u2022' || c == '\u00B7') {
				out.append('*');
			} else if (c == '\u00A0' || c == '\t' || (c >= '\u2000' && c <= '\u200A') || c == '\u202F') {
				out.append(' ');
			} else if (c == '\u00D7') {
				out.append('x');
			} else if (c == '\n' || c == '\r') {
				out.append(' ');
			} else {
				out.append('?');
			}
		}
		return out.toString();
	}

	/** Distance from one baseline to the next in the current font. */
	public int lineHeight() {
		return this.font == null ? 12 : this.font.height;
	}

	/**
	 * Draws a sprite with its top-left at x,y. A null sprite draws nothing, so a plugin can pass
	 * the result of a lookup straight in without testing it first.
	 */
	public void sprite(int x, int y, Sprite sprite) {
		if (sprite != null) {
			this.mark(this.tx(x), this.ty(y), sprite.width(), sprite.height());
			sprite.image.plotSprite(this.ty(y), this.tx(x));
		}
	}

	/**
	 * A sprite drawn see-through, alpha 0 (invisible) to 255 (solid) - Inventory grid's preview of
	 * an item in the slot it is about to land in (API 27). The client's own translucent draw, the
	 * one it carries a dragged item with.
	 */
	public void sprite(int x, int y, Sprite sprite, int alpha) {
		if (sprite == null || alpha <= 0) {
			return;
		}
		this.mark(this.tx(x), this.ty(y), sprite.width(), sprite.height());
		sprite.image.transPlotSprite(this.tx(x), this.ty(y), alpha >= 255 ? 256 : alpha);
	}

	/** Solid filled rectangle. */
	public void fill(int x, int y, int width, int height, int colour) {
		this.mark(this.tx(x), this.ty(y), width, height);
		Pix2D.fillRect(height, this.ty(y), colour & 0xFFFFFF, width, this.tx(x));
	}

	/** Filled rectangle, alpha 0 (invisible) to 255 (solid). */
	public void fillAlpha(int x, int y, int width, int height, int colour, int alpha) {
		this.mark(this.tx(x), this.ty(y), width, height);
		Pix2D.fillRectTrans(colour, this.ty(y), width, height, alpha, this.tx(x));
	}

	/** One pixel outline. */
	public void box(int x, int y, int width, int height, int colour) {
		this.mark(this.tx(x), this.ty(y), width, height);
		Pix2D.drawRect(this.ty(y), height, colour & 0xFFFFFF, this.tx(x), width);
	}

	/** Horizontal line of the given width, starting at x,y. */
	public void hline(int x, int y, int width, int colour) {
		this.mark(this.tx(x), this.ty(y), width, 1);
		Pix2D.hline(this.tx(x), colour & 0xFFFFFF, this.ty(y), width);
	}

	/** Vertical line of the given height, starting at x,y. */
	public void vline(int x, int y, int height, int colour) {
		this.mark(this.tx(x), this.ty(y), 1, height);
		Pix2D.vline(this.tx(x), colour & 0xFFFFFF, height, this.ty(y));
	}

	/**
	 * A labelled panel: a translucent black box with a border, the title across the top and each
	 * line under it. Returns the height it used, so a second panel can be stacked below the first.
	 *
	 * This exists because every overlay that shows a few numbers ends up drawing the same thing,
	 * and six plugins each rolling their own means six slightly different looking boxes.
	 */
	public int panel(int x, int y, String title, String[] lines, int titleColour, int textColour) {
		int padding = 4;
		int lineHeight = this.lineHeight() + 2;
		int rows = lines == null ? 0 : lines.length;
		int width = this.textWidth(title);
		for (int i = 0; i < rows; i++) {
			int w = this.textWidth(lines[i]);
			if (w > width) {
				width = w;
			}
		}
		width += padding * 2;
		int height = padding * 2 + lineHeight * (rows + (title == null ? 0 : 1));

		this.fillAlpha(x, y, width, height, 0x000000, 160);
		this.box(x, y, width, height, 0x5A5A5A);

		int baseline = y + padding + this.lineHeight();
		if (title != null) {
			this.textFlat(x + padding, baseline, title, titleColour);
			baseline += lineHeight;
		}
		for (int i = 0; i < rows; i++) {
			this.text(x + padding, baseline, lines[i], textColour);
			baseline += lineHeight;
		}
		return height;
	}

	// ---- Info boxes (Timers / Boss timers): where the row was dragged to, so the shared info box
	// row can test the cursor - which is not offset - against boxes that are.

	int offsetX() {
		return this.offsetX;
	}

	int offsetY() {
		return this.offsetY;
	}

	// ---- Item identification, Item charges and Inventory tags (API 16): the item's own shape, for
	// an ItemOverlay. RuneLite draws a tag as an outline round the item's picture or a tint over it
	// (ItemManager.getItemOutline, ImageUtil.fillImage); these are those two, on the picture the
	// client has just drawn in the slot.

	/**
	 * A one-pixel line in this colour round the item's picture - round the sword, not round the
	 * square. Every empty pixel that touches the picture on a side is painted, which is RuneLite's
	 * outline. Draws nothing for a slot with no picture.
	 */
	public void itemOutline(ItemSlot item, int colour) {
		jagex2.graphics.Pix32 icon = item == null ? null : item.icon;
		if (icon == null || icon.pixels == null) {
			return;
		}
		int w = icon.wi;
		int h = icon.hi;
		int left = this.tx(item.x + icon.xof);
		int top = this.ty(item.y + icon.yof);
		for (int py = -1; py <= h; py++) {
			for (int px = -1; px <= w; px++) {
				if (opaque(icon, px, py)) {
					continue;
				}
				if (opaque(icon, px - 1, py) || opaque(icon, px + 1, py) || opaque(icon, px, py - 1) || opaque(icon, px, py + 1)) {
					plot(left + px, top + py, colour, 256);
				}
			}
		}
		this.mark(left - 1, top - 1, w + 2, h + 2);
	}

	/**
	 * The item's picture tinted with this colour, alpha 0 (none) to 255 (solid) - RuneLite's fill.
	 * Only the picture's own pixels, so the slot round it is untouched.
	 */
	public void itemFill(ItemSlot item, int colour, int alpha) {
		jagex2.graphics.Pix32 icon = item == null ? null : item.icon;
		if (icon == null || icon.pixels == null || alpha <= 0) {
			return;
		}
		int a = alpha >= 255 ? 256 : alpha;  // 255 is solid, as an image's alpha is
		int left = this.tx(item.x + icon.xof);
		int top = this.ty(item.y + icon.yof);
		for (int py = 0; py < icon.hi; py++) {
			for (int px = 0; px < icon.wi; px++) {
				if (opaque(icon, px, py)) {
					plot(left + px, top + py, colour, a);
				}
			}
		}
		this.mark(left, top, icon.wi, icon.hi);
	}

	// ---- Interact highlight (API 27): a model's outline, pixel by pixel (PluginContext.drawOutline).

	/** One pixel at x, y in this overlay's coordinates, blended at alpha out of 256. Not marked. */
	void blend(int x, int y, int colour, int alpha) {
		plot(this.tx(x), this.ty(y), colour, alpha);
	}

	/** Records a rectangle in this overlay's coordinates as drawn on, for what blend() painted. */
	void markDrawn(int x, int y, int width, int height) {
		this.mark(this.tx(x), this.ty(y), width, height);
	}

	/** Whether a pixel of the picture is drawn: 0 is the client's one transparent colour (Sprite). */
	private static boolean opaque(jagex2.graphics.Pix32 icon, int px, int py) {
		if (px < 0 || py < 0 || px >= icon.wi || py >= icon.hi) {
			return false;
		}
		int at = py * icon.wi + px;
		return at < icon.pixels.length && icon.pixels[at] != 0;
	}

	/** One pixel, inside the clip the grid is drawn in, blended at alpha out of 256. */
	private static void plot(int x, int y, int colour, int alpha) {
		if (x < Pix2D.left || x >= Pix2D.right || y < Pix2D.top || y >= Pix2D.bottom || Pix2D.data == null) {
			return;
		}
		int at = y * Pix2D.width2d + x;
		if (at < 0 || at >= Pix2D.data.length) {
			return;
		}
		if (alpha >= 256) {
			Pix2D.data[at] = colour & 0xFFFFFF;
			return;
		}
		int under = Pix2D.data[at];
		int inv = 256 - alpha;
		int r = (((colour >> 16) & 0xFF) * alpha + ((under >> 16) & 0xFF) * inv) >> 8;
		int g = (((colour >> 8) & 0xFF) * alpha + ((under >> 8) & 0xFF) * inv) >> 8;
		int b = ((colour & 0xFF) * alpha + (under & 0xFF) * inv) >> 8;
		Pix2D.data[at] = r << 16 | g << 8 | b;
	}

	// ---- XP globes and Rune pouch (API 26): circles, arcs and a picture at another size.

	/**
	 * A filled circle {@code diameter} across with its bounding box's top left at x, y - Java2D's
	 * {@code fill(new Ellipse2D.Double(x, y, d, d))} - at alpha 0 (none) to 255 (solid). A pixel is
	 * in when its middle is: the client has no anti-aliasing, so neither has this.
	 */
	public void fillCircle(int x, int y, int diameter, int colour, int alpha) {
		if (diameter <= 0 || alpha <= 0) {
			return;
		}
		double r = diameter / 2.0;
		int left = this.tx(x);
		int top = this.ty(y);
		int a = alpha >= 255 ? 256 : alpha;
		for (int py = 0; py < diameter; py++) {
			double dy = py + 0.5 - r;
			for (int px = 0; px < diameter; px++) {
				double dx = px + 0.5 - r;
				if (dx * dx + dy * dy <= r * r) {
					plot(left + px, top + py, colour, a);
				}
			}
		}
		this.mark(left, top, diameter, diameter);
	}

	/**
	 * An arc of the circle {@code diameter} across whose box's top left is x, y, stroked
	 * {@code stroke} pixels wide across the circle's line - Java2D's {@code draw(new Arc2D.Double(x,
	 * y, d, d, start, extent, OPEN))} with a butt-capped BasicStroke, which is what RuneLite's XP
	 * globes and orb rings draw with. Angles are Java2D's: degrees, 0 at three o'clock, positive
	 * counter-clockwise, so a progress arc from twelve o'clock going clockwise is start 90 and a
	 * negative extent. An extent of 360 or more is the whole ring.
	 */
	public void arc(int x, int y, int diameter, double start, double extent, int stroke, int colour, int alpha) {
		if (diameter <= 0 || stroke <= 0 || alpha <= 0 || extent == 0) {
			return;
		}
		double r = diameter / 2.0;
		double half = stroke / 2.0;
		boolean whole = Math.abs(extent) >= 360;
		// The sweep as [from, from + span) counter-clockwise, whichever way it was given.
		double from = extent > 0 ? start : start + extent;
		double span = Math.abs(extent);
		from = ((from % 360) + 360) % 360;
		int pad = (int) Math.ceil(half) + 1;
		int left = this.tx(x);
		int top = this.ty(y);
		int a = alpha >= 255 ? 256 : alpha;
		for (int py = -pad; py < diameter + pad; py++) {
			double dy = py + 0.5 - r;
			for (int px = -pad; px < diameter + pad; px++) {
				double dx = px + 0.5 - r;
				double d = Math.sqrt(dx * dx + dy * dy);
				if (d < r - half || d > r + half) {
					continue;
				}
				if (!whole) {
					// Screen y runs down, Java2D's angles run up.
					double angle = Math.toDegrees(Math.atan2(-dy, dx));
					double into = ((angle - from) % 360 + 360) % 360;
					if (into > span) {
						continue;
					}
				}
				plot(left + px, top + py, colour, a);
			}
		}
		this.mark(left - pad, top - pad, diameter + 2 * pad, diameter + 2 * pad);
	}

	/**
	 * A sprite drawn at another size, {@code width} by {@code height}, nearest pixel - RuneLite's
	 * rune icons on the pouch are 11 across, and a skill's icon in an XP globe is two thirds of the
	 * globe. A null sprite or a size of 0 draws nothing.
	 */
	public void spriteScaled(int x, int y, Sprite sprite, int width, int height) {
		if (sprite == null || width <= 0 || height <= 0) {
			return;
		}
		jagex2.graphics.Pix32 image = sprite.image;
		int sw = image.wi;
		int sh = image.hi;
		if (sw <= 0 || sh <= 0 || image.pixels == null) {
			return;
		}
		int left = this.tx(x);
		int top = this.ty(y);
		for (int py = 0; py < height; py++) {
			int sy = py * sh / height;
			for (int px = 0; px < width; px++) {
				int sx = px * sw / width;
				int at = sy * sw + sx;
				int c = at < image.pixels.length ? image.pixels[at] : 0;
				if (c != 0) {
					plot(left + px, top + py, c, 256);
				}
			}
		}
		this.mark(left, top, width, height);
	}

	// ---- Opponent information: whether the cursor is on something this overlay draws.

	/**
	 * Whether a point from the context - ctx.getMouseX / getMouseY - is inside a rectangle this
	 * overlay draws at x, y.
	 *
	 * The one sum a plugin cannot do for itself. What it draws is moved by wherever the player
	 * dragged it and the cursor is not, and the drag is never told to the plugin - which is the
	 * point of it, see offsetX. So a hover test written in the plugin is right until the first
	 * time the box is moved, and then it is a box that answers to empty space.
	 */
	public boolean covers(int x, int y, int width, int height, int pointX, int pointY) {
		int left = this.tx(x);
		int top = this.ty(y);
		return pointX >= left && pointX < left + width && pointY >= top && pointY < top + height;
	}
}
