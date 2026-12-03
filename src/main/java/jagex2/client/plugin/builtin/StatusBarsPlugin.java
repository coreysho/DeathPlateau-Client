package jagex2.client.plugin.builtin;

import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Sprite;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * Two bars down either side of the inventory, hitpoints on the left and prayer on the right by
 * default - RuneLite's Status Bars. Each side can be hitpoints, prayer, run energy, special attack
 * or nothing, and each says its number at the top.
 *
 * WHERE THEY GO. RuneLite hangs them off the inventory widget's edges. Here they are drawn in the
 * strip between the bag and the side panel's own edge - sixteen pixels either side of a 377 bag -
 * on the sidebar layer, so they are part of the panel's picture. That one placement serves every
 * display mode: fixed draws the panel at 547,205 and the two resizable layouts copy the same
 * 190x261 panel to wherever the window has room for it, so a bar inside the panel is beside the bag
 * in all three, at any HUD scale, without this plugin knowing which mode it is in.
 *
 * WHEN THEY HIDE. RuneLite draws nothing when the inventory's widget is hidden - the panel folded
 * away, or something covering it. The same here: folded away in the modern layout, the panel is not
 * drawn at all and the bars go with it; and they are drawn only while a bag is what the panel shows
 * (the inventory tab, or the bag beside a bank, a shop, a trade or a duel). On the skills tab or the
 * prayer book the panel is full to its edges and a bar there would be on top of the buttons.
 *
 * WHAT A HOVER SHOWS. Point at a shark in the bag and the hitpoints bar gets a lighter section on
 * top of its fill for what the shark would heal - RuneLite's restoration bars. The amount is Item
 * stats' own (ItemStats, from the generated ItemStatTable), so the bar and Item stats' box never
 * disagree about a shark. Like RuneLite it is the UNCAPPED amount, and a heal that would go past
 * full turns pale green over what is left: that is the "you are wasting most of this" signal.
 *
 * POISON IS INFERRED, NOT READ. RuneLite reads the poison varp; here %poison and %venom are never
 * sent to the client (DeathPlateau-Content all.varp). What the client does see is the green or
 * teal splat over your head every 30 ticks and the "You have been poisoned!" line, so the bar goes
 * green on those and back to red when an antipoison's line arrives, when you die, or when 35 ticks
 * pass with no poison splat - which is how long the poison timer leaves between hits. See {@link
 * Poison}. Disease has no colour: 377 has its splats, but nothing in this game sends one.
 */
@PluginDescriptor(
	name = "Status bars",
	description = "Hitpoints, prayer, run energy or special attack as bars beside the inventory",
	key = "status-bars",
	apiLevel = 20
)
public final class StatusBarsPlugin extends Plugin {

	// ------------------------------------------------------------------ settings, after RuneLite's

	/** What a bar can show, as the drop-down says it. */
	static final String HITPOINTS = "Hitpoints";
	static final String PRAYER = "Prayer";
	static final String RUN_ENERGY = "Run energy";
	static final String SPECIAL_ATTACK = "Special attack";
	static final String DISABLED = "Nothing";

	@ConfigItem(keyName = "leftBarMode", name = "Left bar",
		description = "What the bar on the left of the inventory shows.",
		choices = { HITPOINTS, PRAYER, RUN_ENERGY, SPECIAL_ATTACK, DISABLED })
	public String leftBarMode = HITPOINTS;

	@ConfigItem(keyName = "rightBarMode", name = "Right bar",
		description = "What the bar on the right of the inventory shows.",
		choices = { HITPOINTS, PRAYER, RUN_ENERGY, SPECIAL_ATTACK, DISABLED })
	public String rightBarMode = PRAYER;

	@ConfigItem(keyName = "enableCounter", name = "Show the numbers",
		description = "Each bar's level or percentage, at its top.")
	public boolean enableCounter = true;

	@ConfigItem(keyName = "enableSkillIcon", name = "Show icons",
		description = "The skill's icon at the top of each bar.")
	public boolean enableSkillIcon = true;

	@ConfigItem(keyName = "enableRestorationBars", name = "Show what food would restore",
		description = "Pointing at food or a potion in your inventory lights up how much it would heal or restore.")
	public boolean enableRestorationBars = true;

	// ------------------------------------------------------------------ colours, RuneLite's

	/*
	 * RuneLite's StatusBarsOverlay colours, alpha and all. Its fills are translucent over the dark
	 * inventory background, so the numbers here are a colour and an alpha out of 255 each, which is
	 * what OverlayGraphics.fillAlpha takes.
	 */
	static final int BACKGROUND = 0x000000;
	static final int BACKGROUND_ALPHA = 150;
	static final int HEALTH = 0xE12300;
	static final int HEALTH_ALPHA = 125;
	static final int POISONED = 0x009100;
	static final int POISONED_ALPHA = 150;
	static final int VENOMED = 0x004100;
	static final int VENOMED_ALPHA = 150;
	static final int HEAL = 0xFF7006;
	static final int HEAL_ALPHA = 150;
	static final int PRAYER_COLOUR = 0x32C8C8;
	static final int PRAYER_ALPHA = 175;
	static final int ACTIVE_PRAYER = 0x39FFBA;
	static final int ACTIVE_PRAYER_ALPHA = 225;
	static final int PRAYER_HEAL = 0x39FFBA;
	static final int PRAYER_HEAL_ALPHA = 75;
	static final int ENERGY = 0xC7AE00;
	static final int ENERGY_ALPHA = 220;
	static final int ENERGY_HEAL = 0xC77600;
	static final int ENERGY_HEAL_ALPHA = 218;
	static final int SPECIAL = 0x039900;
	static final int SPECIAL_ALPHA = 195;
	static final int OVERHEAL = 0xD8FF8B;
	static final int OVERHEAL_ALPHA = 150;
	static final int COUNTER = 0xFFFFFF;

	// ------------------------------------------------------------------ what the client sends

	/** The client's skill indices (Stats.field1504): hitpoints and prayer. */
	static final int SKILL_HITPOINTS = 3;
	static final int SKILL_PRAYER = 5;

	/**
	 * sa_energy, the special attack bar, 0 to 1000: PACKED varp 300 (Engine-TS
	 * data/pack/server/varp.dat names it, as content pack/varp.pack's "300=sa_energy" does), and
	 * transmit=yes in all.varp. RuneLite's VarPlayer.SPECIAL_ATTACK_PERCENT is the same 300.
	 */
	static final int VARP_SPECIAL = 300;

	/**
	 * The prayers' on/off varps, prayer0 to prayer17 and prayer18 to prayer25 (the same varp.dat),
	 * every one transmit=yes - the prayer book's buttons light up from them. Any of them non-zero is
	 * a prayer switched on, which is RuneLite's brighter prayer bar.
	 */
	static final int[] VARP_PRAYERS = {
		83, 84, 85, 86, 87, 88, 89, 90, 91, 92, 93, 94, 95, 96, 97, 98, 99, 100,
		1209, 1210, 1211, 1212, 1213, 1214, 1215, 1216
	};

	/** options:run_icon, the 474 run icon by the Options tab's energy figure (interface.pack). */
	static final int RUN_ICON_COM = 22216;

	// ------------------------------------------------------------------ geometry

	/** Pixels between a bar and the bag, and between a bar and the panel's edge. */
	static final int GAP = 2;
	static final int EDGE = 1;
	/** A strip narrower than this has no room for a bar worth reading, so none is drawn. */
	static final int MIN_WIDTH = 6;
	/** The space at a bar's top the icon gets, beside the icon's own height. */
	static final int ICON_PAD = 2;

	// ------------------------------------------------------------------ the player, read once a tick

	/** What the client knows, read through ctx. A table in the test. */
	interface Player {

		int[] levels();

		int[] bases();

		/** Whole percent, 0 to 100. */
		int runEnergy();

		/** sa_energy, 0 to 1000, or -1 when the server has not sent it. */
		int specialEnergy();

		boolean prayerActive();
	}

	Player player = new Player() {
		public int[] levels() {
			int n = StatusBarsPlugin.this.ctx.getSkillCount();
			int[] out = new int[n];
			for (int i = 0; i < n; i++) {
				out[i] = StatusBarsPlugin.this.ctx.getSkillLevel(i);
			}
			return out;
		}

		public int[] bases() {
			int n = StatusBarsPlugin.this.ctx.getSkillCount();
			int[] out = new int[n];
			for (int i = 0; i < n; i++) {
				out[i] = StatusBarsPlugin.this.ctx.getBaseLevel(i);
			}
			return out;
		}

		public int runEnergy() {
			return StatusBarsPlugin.this.ctx.getRunEnergy();
		}

		public int specialEnergy() {
			return StatusBarsPlugin.this.ctx.isVarpSent(VARP_SPECIAL) ? StatusBarsPlugin.this.ctx.getVarp(VARP_SPECIAL) : -1;
		}

		public boolean prayerActive() {
			for (int i = 0; i < VARP_PRAYERS.length; i++) {
				if (StatusBarsPlugin.this.ctx.getVarp(VARP_PRAYERS[i]) != 0) {
					return true;
				}
			}
			return false;
		}
	};

	// ------------------------------------------------------------------ poison, from what is on screen

	/**
	 * Whether you are poisoned or envenomed, as far as the client can tell.
	 *
	 * THE SERVER KEEPS IT. %poison and %venom have no transmit line, so the client is never told;
	 * RuneLite reads its VarPlayer.POISON and this cannot. What it can see is what the player sees:
	 *
	 *   - a poison splat (hitmark 2) or a venom splat (5) over your own head, every 30 ticks while it
	 *     lasts (skill_combat/scripts/poison.rs2's [timer,poison], toxic_blowpipe/scripts/venom.rs2);
	 *   - "You have been poisoned!" and "You have been envenomed!", the moment it starts, which is up
	 *     to 30 ticks before the first splat;
	 *   - an antipoison's or an antidote's line, which cures poison and turns venom into poison
	 *     (anti_poison.rs2: every one of them goes through ~venom_to_poison first); an anti-venom's,
	 *     which cures both; Cure Me's lines, which say which it did; and "Oh dear you are dead!",
	 *     since dying cures both (~clear_poison).
	 *
	 * And a poison that simply runs out says nothing at all - its timer clears itself - so the bar
	 * goes back to red {@link #WINDOW} ticks after the last sign of it: the 30 between hits and a
	 * little over. Late by those few ticks, never green while you are clean for longer.
	 */
	static final class Poison {

		static final int NONE = 0;
		static final int POISONED = 1;
		static final int VENOMED = 2;

		/** The poison timer's 30 ticks between hits, and five more for a late packet. */
		static final int WINDOW = 35;

		/** hitmark.constant: ^hitmark_poison and ^hitmark_venom. */
		static final int SPLAT_POISON = 2;
		static final int SPLAT_VENOM = 5;

		static final String POISONED_LINE = "You have been poisoned!";                       // poison.rs2
		static final String ENVENOMED_LINE = "You have been envenomed!";                     // venom.rs2
		static final String DRINK_ANTIPOISON = EffectTimers.DRINK_ANTIPOISON;                // antipoison and superantipoison
		static final String DRINK_ANTIDOTE = EffectTimers.DRINK_ANTIDOTE_PP;                 // antidote+ and antidote++
		static final String DRINK_ANTIVENOM = EffectTimers.DRINK_ANTIVENOM;
		static final String DRINK_ANTIVENOM_PLUS = EffectTimers.DRINK_ANTIVENOM_PLUS;
		static final String CURED_SELF = "You have cured yourself of poison.";               // lunar_cure.rs2
		static final String CURED_BY = " has cured you of poison.";
		static final String WEAKENED_SELF = "The venom in your body weakens into ordinary poison.";
		static final String WEAKENED_BY = " weakens the venom in your body into ordinary poison.";
		static final String DEAD = "Oh dear you are dead!";                                  // death.rs2

		int state = NONE;
		/** The game tick of the last sign of it. */
		int seen;

		int state() {
			return this.state;
		}

		void set(int state, int tick) {
			this.state = state;
			this.seen = tick;
		}

		/** A splat over your head. Damage and blocks say nothing about poison either way. */
		void splat(int type, int tick) {
			if (type == SPLAT_POISON) {
				this.set(POISONED, tick);
			} else if (type == SPLAT_VENOM) {
				this.set(VENOMED, tick);
			}
		}

		/** A game message. */
		void message(String text, int tick) {
			if (text == null) {
				return;
			}
			if (text.equals(POISONED_LINE)) {
				// a poison never replaces venom (poison.rs2: "if (%venom > 0) return"), but the line
				// is only sent when it took, so it is poison now
				this.set(POISONED, tick);
			} else if (text.equals(ENVENOMED_LINE)) {
				this.set(VENOMED, tick);
			} else if (text.equals(DRINK_ANTIPOISON) || text.equals(DRINK_ANTIDOTE)) {
				// ~venom_to_poison: venom becomes a poison hitting for what the venom did, and that
				// is all the dose does; otherwise the poison is cured
				if (this.state == VENOMED) {
					this.set(POISONED, tick);
				} else {
					this.set(NONE, tick);
				}
			} else if (text.endsWith(WEAKENED_BY) || text.equals(WEAKENED_SELF)) {
				this.set(POISONED, tick);
			} else if (text.equals(DRINK_ANTIVENOM) || text.equals(DRINK_ANTIVENOM_PLUS)
				|| text.equals(CURED_SELF) || text.endsWith(CURED_BY) || text.equals(DEAD)) {
				this.set(NONE, tick);
			}
		}

		/** A game tick: the poison has run out if it has not been seen for a whole timer and more. */
		void tick(int tick) {
			if (this.state != NONE && tick - this.seen > WINDOW) {
				this.state = NONE;
			}
		}
	}

	final Poison poison = new Poison();

	/** The last game tick seen, so a splat or a line can be stamped with it. */
	private int gameTick;

	/** The cycle of the newest splat already counted, so each splat is counted once. */
	private int lastSplat = Integer.MIN_VALUE;

	// ------------------------------------------------------------------ a bar

	/** One bar's numbers this tick: where it is, where it would be with the hovered item, how. */
	static final class Bar {

		final String mode;
		final int current;
		final int max;
		final int colour;
		final int alpha;
		/** RuneLite's restore: the uncapped amount the hovered item would add, 0 for none. */
		final int heal;
		final int healColour;
		final int healAlpha;

		Bar(String mode, int current, int max, int colour, int alpha, int heal, int healColour, int healAlpha) {
			this.mode = mode;
			this.current = current;
			this.max = max;
			this.colour = colour;
			this.alpha = alpha;
			this.heal = heal;
			this.healColour = healColour;
			this.healAlpha = healAlpha;
		}

		/** One line, for the test and the redraw check. */
		@Override
		public String toString() {
			return this.mode + " " + this.current + "/" + this.max + " #" + Integer.toHexString(this.colour)
				+ (this.heal > 0 ? " +" + this.heal : "");
		}
	}

	/** The uncapped change one of the hovered item's lines makes to a skill, or 0. */
	static int restore(List<ItemStats.Change> changes, int skill) {
		if (changes == null) {
			return 0;
		}
		for (int i = 0; i < changes.size(); i++) {
			ItemStats.Change c = changes.get(i);
			if (c.skill == skill && c.theoretical != 0) {
				// RuneLite: getTheoretical, and nothing at all for a drain (a Zamorak brew's damage)
				return Math.max(c.theoretical, 0);
			}
		}
		return 0;
	}

	/**
	 * The bar a mode shows, or null for "Nothing" and for a special attack the server has not sent.
	 * {@code hoveredObj} is the obj under the cursor in the bag, or -1.
	 */
	Bar bar(String mode, Player who, int hoveredObj, int poisonState) {
		if (mode == null || DISABLED.equals(mode)) {
			return null;
		}
		int[] levels = who.levels();
		int[] bases = who.bases();
		int energy = who.runEnergy();
		List<ItemStats.Change> changes = null;
		if (this.enableRestorationBars && hoveredObj >= 0) {
			changes = ItemStats.consume(hoveredObj, levels, bases, energy);
		}
		if (HITPOINTS.equals(mode)) {
			int colour = poisonState == Poison.VENOMED ? VENOMED : poisonState == Poison.POISONED ? POISONED : HEALTH;
			int alpha = poisonState == Poison.VENOMED ? VENOMED_ALPHA : poisonState == Poison.POISONED ? POISONED_ALPHA : HEALTH_ALPHA;
			return new Bar(mode, level(levels, SKILL_HITPOINTS), level(bases, SKILL_HITPOINTS), colour, alpha,
				restore(changes, SKILL_HITPOINTS), HEAL, HEAL_ALPHA);
		}
		if (PRAYER.equals(mode)) {
			boolean on = who.prayerActive();
			return new Bar(mode, level(levels, SKILL_PRAYER), level(bases, SKILL_PRAYER),
				on ? ACTIVE_PRAYER : PRAYER_COLOUR, on ? ACTIVE_PRAYER_ALPHA : PRAYER_ALPHA,
				restore(changes, SKILL_PRAYER), PRAYER_HEAL, PRAYER_HEAL_ALPHA);
		}
		if (RUN_ENERGY.equals(mode)) {
			return new Bar(mode, Math.max(0, Math.min(energy, 100)), 100, ENERGY, ENERGY_ALPHA,
				restore(changes, ItemStats.RUN_ENERGY), ENERGY_HEAL, ENERGY_HEAL_ALPHA);
		}
		if (SPECIAL_ATTACK.equals(mode)) {
			int special = who.specialEnergy();
			if (special < 0) {
				return null;
			}
			// RuneLite: the varp over ten, a percentage; nothing restores it from the bag
			return new Bar(mode, Math.max(0, Math.min(special / 10, 100)), 100, SPECIAL, SPECIAL_ALPHA, 0, 0, 0);
		}
		return null;
	}

	private static int level(int[] levels, int skill) {
		return levels != null && skill < levels.length ? levels[skill] : 0;
	}

	/** RuneLite's getBarHeight: the share of the bar the value fills, full at or past the max. */
	static int fillHeight(int max, int current, int size) {
		if (max <= 0) {
			return 0;
		}
		double ratio = (double) current / max;
		if (ratio >= 1) {
			return size;
		}
		return Math.max(0, (int) Math.round(ratio * size));
	}

	// ------------------------------------------------------------------ the bars this frame

	/** What the two bars show, set each client tick; null for a side with nothing on it. */
	Bar left;
	Bar right;

	/** What was last drawn, so the cached sidebar is only repainted when a bar has changed. */
	private String drawn = "";

	/** The obj under the cursor in the bag, or -1. */
	int hoveredObj() {
		if (this.ctx.isMenuOpen()) {
			return -1;
		}
		int[] hovered = this.ctx.getHoveredItem();
		if (hovered == null || hovered[3] <= 0) {
			return -1;
		}
		for (int i = 0; i < ItemPricesPlugin.BAG.length; i++) {
			if (ItemPricesPlugin.BAG[i] == hovered[0]) {
				return hovered[2];
			}
		}
		return -1;
	}

	/** The bag's pixels on the side panel that is showing, or null when no bag is on it. */
	int[] bag() {
		for (int i = 0; i < ItemPricesPlugin.BAG.length; i++) {
			int[] at = this.ctx.getSidebarInvBounds(ItemPricesPlugin.BAG[i]);
			if (at != null) {
				return at;
			}
		}
		return null;
	}

	/**
	 * The two strips beside the bag, {x, y, width, height} each, or null for a side too narrow to
	 * hold a bar. {@code panelWidth} is the side panel's.
	 */
	static int[][] strips(int[] bag, int panelWidth) {
		if (bag == null) {
			return null;
		}
		int leftW = bag[0] - GAP - EDGE;
		int rightX = bag[0] + bag[2] + GAP;
		int rightW = panelWidth - EDGE - rightX;
		return new int[][] {
			leftW >= MIN_WIDTH ? new int[] { EDGE, bag[1], leftW, bag[3] } : null,
			rightW >= MIN_WIDTH ? new int[] { rightX, bag[1], rightW, bag[3] } : null
		};
	}

	// ------------------------------------------------------------------ icons

	/** Each mode's icon, shrunk to a bar's width once and kept: {width, height, pixels...}. */
	private final java.util.Map<String, int[]> icons = new java.util.HashMap<String, int[]>();
	private int iconWidth = -1;

	/** The picture a mode's icon is made from: the stats tab's, or the Options tab's run icon. */
	Sprite iconSprite(String mode) {
		if (HITPOINTS.equals(mode)) {
			return this.ctx.getSkillIcon(SKILL_HITPOINTS);
		}
		if (PRAYER.equals(mode)) {
			return this.ctx.getSkillIcon(SKILL_PRAYER);
		}
		if (RUN_ENERGY.equals(mode)) {
			return this.ctx.getComponentSprite(RUN_ICON_COM, false);
		}
		// 377 has no special attack picture: RuneLite's is the minimap orb's, and there is no orb
		return null;
	}

	/**
	 * A mode's icon, shrunk to fit a bar {@code width} wide, as {w, h, rgb...} with 0 for
	 * transparent; null when there is no picture.
	 *
	 * SHRUNK BECAUSE THE STRIP IS NARROW. The stats tab's hitpoints heart is 23 pixels wide and the
	 * strip beside a 377 bag is 13, where RuneLite's bars are 20 with a smaller set of skill icons.
	 * Each output pixel is the average of the opaque pixels under it, and is left transparent when
	 * fewer than half of them are opaque, so the shape survives rather than turning to a smear.
	 * Worked out once per mode and width, never per frame.
	 */
	int[] icon(String mode, int width) {
		if (width != this.iconWidth) {
			this.icons.clear();
			this.iconWidth = width;
		}
		int[] kept = this.icons.get(mode);
		if (kept != null) {
			return kept;
		}
		Sprite sprite = this.iconSprite(mode);
		java.awt.image.BufferedImage image = sprite == null ? null : sprite.toImage();
		int[] out = image == null ? null : shrink(image, width);
		if (out != null) {
			// not kept when missing: asked before the image cache is up, it is missing for now only
			this.icons.put(mode, out);
		}
		return out;
	}

	static int[] shrink(java.awt.image.BufferedImage image, int width) {
		int sw = image.getWidth();
		int sh = image.getHeight();
		if (sw <= 0 || sh <= 0 || width <= 0) {
			return null;
		}
		int w = Math.min(width, sw);
		int h = Math.max(1, (int) Math.round((double) sh * w / sw));
		int[] out = new int[2 + w * h];
		out[0] = w;
		out[1] = h;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int x0 = x * sw / w;
				int x1 = Math.max(x0 + 1, (x + 1) * sw / w);
				int y0 = y * sh / h;
				int y1 = Math.max(y0 + 1, (y + 1) * sh / h);
				int r = 0;
				int g = 0;
				int b = 0;
				int opaque = 0;
				int total = 0;
				for (int sy = y0; sy < y1 && sy < sh; sy++) {
					for (int sx = x0; sx < x1 && sx < sw; sx++) {
						total++;
						int argb = image.getRGB(sx, sy);
						if ((argb >>> 24) == 0) {
							continue;
						}
						opaque++;
						r += argb >> 16 & 0xFF;
						g += argb >> 8 & 0xFF;
						b += argb & 0xFF;
					}
				}
				if (opaque * 2 >= total && opaque > 0) {
					int rgb = (r / opaque) << 16 | (g / opaque) << 8 | (b / opaque);
					out[2 + y * w + x] = rgb == 0 ? 0x010101 : rgb;   // 0 is transparent here
				}
			}
		}
		return out;
	}

	// ------------------------------------------------------------------ drawing

	/** RuneLite's renderBar, then its restore and its icon and counter, in a strip of the panel. */
	void drawBar(OverlayGraphics g, Bar bar, int[] strip) {
		int x = strip[0];
		int y = strip[1];
		int w = strip[2];
		int h = strip[3];
		g.fillAlpha(x, y, w, h, BACKGROUND, BACKGROUND_ALPHA);
		int filled = fillHeight(bar.max, bar.current, h);
		// the fill sits one pixel inside the background, as RuneLite's PADDING does
		int fillTop = y + 1 + (h - filled);
		int fillH = filled - 2;
		if (fillH > 0) {
			g.fillAlpha(x + 1, fillTop, w - 2, fillH, bar.colour, bar.alpha);
		}
		if (this.enableRestorationBars && bar.heal > 0) {
			int healH = fillHeight(bar.max, bar.heal, h);
			int top = fillTop - healH;
			int colour = bar.healColour;
			int alpha = bar.healAlpha;
			if (top < y + 1) {
				// past full: the part that fits, in RuneLite's pale overheal green
				top = y + 1;
				colour = OVERHEAL;
				alpha = OVERHEAL_ALPHA;
			}
			if (fillTop - top > 0) {
				g.fillAlpha(x + 1, top, w - 2, fillTop - top, colour, alpha);
			}
		}
		int next = y + ICON_PAD;
		if (this.enableSkillIcon) {
			int[] icon = this.icon(bar.mode, w - 2);
			if (icon != null) {
				int iw = icon[0];
				int ih = icon[1];
				int left = x + (w - iw) / 2;
				for (int py = 0; py < ih; py++) {
					for (int px = 0; px < iw; px++) {
						int rgb = icon[2 + py * iw + px];
						if (rgb != 0) {
							g.fill(left + px, next + py, 1, 1, rgb);
						}
					}
				}
				next += ih + 1;
			}
		}
		if (this.enableCounter) {
			g.setFont(OverlayGraphics.FONT_SMALL);
			String text = String.valueOf(bar.current);
			int tw = g.textWidth(text);
			// centred on the bar, but kept on the panel: "100" is wider than the strip
			int tx = Math.max(0, Math.min(x + (w - tw) / 2, g.width() - tw));
			g.text(tx, next + g.lineHeight() - 1, text, COUNTER);
		}
	}

	final class Bars extends Overlay {

		@Override
		public void render(OverlayGraphics g) {
			StatusBarsPlugin plugin = StatusBarsPlugin.this;
			if (plugin.ctx == null || !plugin.ctx.isLoggedIn()) {
				return;
			}
			int[][] strips = strips(plugin.bag(), g.width());
			if (strips == null) {
				return;
			}
			if (plugin.left != null && strips[0] != null) {
				plugin.drawBar(g, plugin.left, strips[0]);
			}
			if (plugin.right != null && strips[1] != null) {
				plugin.drawBar(g, plugin.right, strips[1]);
			}
		}

		@Override
		public int layer() {
			return LAYER_SIDEBAR;
		}

		@Override
		public boolean movable() {
			return false;
		}

		@Override
		public int priority() {
			// under Item prices' and Item stats' hover boxes (100, 101), which can spill over a bar
			return 50;
		}
	}

	// ------------------------------------------------------------------ each tick

	@Override
	protected void startUp() {
		this.left = null;
		this.right = null;
		this.drawn = "";
		this.icons.clear();
		this.iconWidth = -1;
		this.poison.set(Poison.NONE, this.gameTick);
		this.lastSplat = Integer.MIN_VALUE;
		this.addOverlay(new Bars());
		this.ctx.requestSidebarRedraw();
	}

	@Override
	protected void shutDown() {
		this.left = null;
		this.right = null;
		this.icons.clear();
		if (this.ctx != null) {
			// the bars are part of the cached panel's picture: paint it once more without them
			this.ctx.requestSidebarRedraw();
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		this.gameTick = event.count;
		this.poison.tick(event.count);
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (event.type == 0 && (event.sender == null || event.sender.length() == 0)) {
			this.poison.message(event.message, this.gameTick);
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		// a new login starts clean: the next splat or line says otherwise
		this.poison.set(Poison.NONE, this.gameTick);
		this.lastSplat = Integer.MIN_VALUE;
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		if (!this.ctx.isLoggedIn()) {
			this.left = null;
			this.right = null;
			return;
		}
		// every splat on you, once: a new one has a later cycle than any already counted
		int[] splats = this.ctx.getOwnHitsplats();
		int newest = this.lastSplat;
		for (int i = 0; i + 2 < splats.length; i += 3) {
			if (splats[i + 2] > this.lastSplat) {
				this.poison.splat(splats[i], this.gameTick);
				newest = Math.max(newest, splats[i + 2]);
			}
		}
		this.lastSplat = newest;

		int hovered = this.hoveredObj();
		int state = this.poison.state();
		this.left = this.bar(this.leftBarMode, this.player, hovered, state);
		this.right = this.bar(this.rightBarMode, this.player, hovered, state);

		// THE SIDEBAR IS CACHED: a bar is only seen in the frames it is repainted. Asked for when
		// a bar has changed - a hit, a sip, a hover - and not otherwise, so a player standing still
		// costs nothing.
		String now = this.left + "|" + this.right + "|" + this.enableCounter + this.enableSkillIcon
			+ this.enableRestorationBars;
		if (!now.equals(this.drawn)) {
			this.drawn = now;
			this.ctx.requestSidebarRedraw();
		}
	}
}
