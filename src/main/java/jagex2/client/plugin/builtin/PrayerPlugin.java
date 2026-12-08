package jagex2.client.plugin.builtin;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.ItemSlot;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameTick;

/**
 * Prayer at a glance: how long your prayer points will last, a ring round the prayer orb when a
 * potion in your bag would not waste a dose, a prayer bar under your health bar, a flick helper
 * that sweeps once a game tick, and an info box for each prayer that is on. RuneLite's Prayer.
 *
 * WHAT IS RUNELITE'S. Every setting but the reordering, under RuneLite's names and with its defaults:
 * the flick helper (on the orb, the bar, both or neither; cyan; "Never hide"), the boost and overhead
 * info boxes, the dose indicator and its colour, the orb tooltip, the prayer bar with its two hides,
 * and "Show time left" in the orb. The sums are RuneLite's: seconds per point is 0.6 x (60 + 2 x
 * prayer bonus) / the active prayers' drain, the dose ring pulses over two ticks from the colour to
 * 36% of it, a potion counts when the points missing are at least what one dose restores, the flick
 * line crosses the orb on (1 - cos t) / 2 and stands sin t tall.
 *
 * WHAT IS THIS GAME'S, read from the content rather than RuneLite's tables:
 * <ul>
 * <li>THE PRAYERS are the 26 on this game's prayer tab (skill_prayer/interfaces/prayer.if), each
 *     with the varp that says it is on - prayer0 to prayer17 are varps 83 to 100 and prayer18 to
 *     prayer25 are 1209 to 1216 (pack/varp.pack) - and its icon component (pack/interface.pack).
 *     Ancient Curses, Rigour, Augury and the rest are not in this game, so not in the list.</li>
 * <li>THE DRAIN of each is the content's prayer_drain_effects enum (prayers.enum), which is 2006's
 *     - Thick Skin 3, Piety 24 - not Old School's. The engine adds a prayer's effect to a counter
 *     every tick and takes a point each time it reaches 60 + 2 x prayer bonus (prayer.rs2's
 *     prayer_drain timer and equip.rs2's prayer_drain_resistance), which is RuneLite's formula.</li>
 * <li>THE PRAYER BONUS is the worn items' prayer bonuses from the item stats table (generated from
 *     the obj configs), as ~equip_get_bonuses adds them. The server's own figure is not sent.</li>
 * <li>A DOSE restores what the consume table says the potion does to Prayer - 7 + 25% of the base
 *     level for a prayer potion, 8 + 25% for a super restore - so a potion this game adds counts
 *     without a list here. There is no holy wrench bonus: nothing in this game's potions reads one.</li>
 * </ul>
 *
 * WHERE IT DRAWS. The orb ring, the flick line and the orb's words are drawn by the client into its
 * status orbs (ctx.setStatusOrbArc, setStatusOrbMarker, setStatusOrbText), because the orbs hang off
 * the minimap panel where no overlay reaches; the tooltip goes on the minimap layer beside the orb.
 * With the orbs off (F9) those have nothing to draw on, and the bar and info boxes still work.
 *
 * WHAT IS LEFT OUT. RuneLite's prayer reordering, which rearranges Old School's prayer book by
 * dragging: this tab is 474's, laid out by the server, and moving its buttons is not something a
 * plugin can do here. Off by default, unlike RuneLite's: the dose ring would appear round everyone's
 * orb the moment they carried a potion.
 */
@PluginDescriptor(
	name = "Prayer",
	description = "Show various information related to prayer",
	key = "prayer",
	apiLevel = 26
)
public final class PrayerPlugin extends Plugin {

	/** The client's skill number for Prayer. */
	static final int SKILL_PRAYER = 5;

	/** A game tick, in ms: RuneLite's Constants.GAME_TICK_LENGTH. */
	static final long TICK_MS = 600L;

	/** RuneLite's PrayerDoseOverlay.PULSE_TIME (two ticks) and DARKEN_FACTOR. */
	static final long PULSE_MS = 2 * TICK_MS;
	static final double DARKEN_FACTOR = 0.36078;

	/** RuneLite's prayer bar: 30 by 5, black under (0, 149, 151). */
	static final int BAR_WIDTH = 30;
	static final int BAR_HEIGHT = 5;
	static final int BAR_FILL = 0x009597;
	static final int BAR_BACKGROUND = 0x000000;

	/** RuneLite's PrayerFlickLocation, as the drop-down reads. */
	static final String FLICK_NONE = "None";
	static final String FLICK_ORB = "Prayer orb";
	static final String FLICK_BAR = "Prayer bar";
	static final String FLICK_BOTH = "Both";

	// ------------------------------------------------------------------ the prayers

	/** One prayer on this game's tab. RuneLite's PrayerType. */
	static final class Prayer {

		final String name;
		final int varp;
		final int drain;
		final int icon;
		final boolean overhead;
		final String description;

		Prayer(String name, int varp, int drain, int icon, boolean overhead, String description) {
			this.name = name;
			this.varp = varp;
			this.drain = drain;
			this.icon = icon;
			this.overhead = overhead;
			this.description = description;
		}
	}

	/**
	 * The tab's 26, in its order: name and description from prayer.if's tips, the varp its button
	 * reads (pushvar prayerN, numbered by pack/varp.pack), the drain from prayers.enum, the icon
	 * component from pack/interface.pack, and whether it is one of the six with a head icon
	 * (prayers.enum's prayer_headicons) - RuneLite's "overhead".
	 */
	static final Prayer[] PRAYERS = {
		new Prayer("Thick Skin", 83, 3, 22909, false, "Increases your Defence by 5%"),
		new Prayer("Burst of Strength", 84, 3, 22910, false, "Increases your Strength by 5%"),
		new Prayer("Clarity of Thought", 85, 3, 22911, false, "Increases your Attack by 5%"),
		new Prayer("Sharp Eye", 1209, 3, 22913, false, "Increases your Ranged by 5%"),
		new Prayer("Mystic Will", 1210, 3, 22915, false, "Increases your Magic by 5%"),
		new Prayer("Rock Skin", 86, 6, 22916, false, "Increases your Defence by 10%"),
		new Prayer("Superhuman Strength", 87, 6, 22917, false, "Increases your Strength by 10%"),
		new Prayer("Improved Reflexes", 88, 6, 22918, false, "Increases your Attack by 10%"),
		new Prayer("Rapid Restore", 89, 1, 22919, false, "2x restore rate for all stats except Hitpoints and Prayer"),
		new Prayer("Rapid Heal", 90, 2, 22920, false, "2x restore rate for Hitpoints"),
		new Prayer("Protect Item", 91, 2, 22921, false, "Keep 1 extra item if you die"),
		new Prayer("Hawk Eye", 1211, 6, 22923, false, "Increases your Ranged by 10%"),
		new Prayer("Mystic Lore", 1212, 6, 22925, false, "Increases your Magic by 10%"),
		new Prayer("Steel Skin", 92, 12, 22926, false, "Increases your Defence by 15%"),
		new Prayer("Ultimate Strength", 93, 12, 22927, false, "Increases your Strength by 15%"),
		new Prayer("Incredible Reflexes", 94, 12, 22928, false, "Increases your Attack by 15%"),
		new Prayer("Protect from Magic", 95, 12, 22929, true, "Protection from magical attacks"),
		new Prayer("Protect from Missiles", 96, 12, 22930, true, "Protection from ranged attacks"),
		new Prayer("Protect from Melee", 97, 12, 22931, true, "Protection from close attacks"),
		new Prayer("Eagle Eye", 1213, 12, 22933, false, "Increases your Ranged by 15%"),
		new Prayer("Mystic Might", 1214, 12, 22935, false, "Increases your Magic by 15%"),
		new Prayer("Retribution", 98, 3, 22936, true, "Inflicts damage to nearby targets if you die"),
		new Prayer("Redemption", 99, 6, 22937, true, "Heals you when damage would leave you under 10% Hitpoints"),
		new Prayer("Smite", 100, 18, 22938, true, "1/4 of damage dealt is also removed from opponent's Prayer"),
		new Prayer("Chivalry", 1215, 24, 22940, false, "Increases your Defence by 20%, Strength by 18% and Attack by 15%"),
		new Prayer("Piety", 1216, 24, 22942, false, "Increases your Defence by 25%, Strength by 23% and Attack by 20%"),
	};

	// ------------------------------------------------------------------ settings, after RuneLite's

	@ConfigItem(keyName = "prayerFlickLocation", name = "Pray flick location",
		description = "Choose where to display the prayer flick helper.",
		choices = { FLICK_NONE, FLICK_ORB, FLICK_BAR, FLICK_BOTH })
	public String prayerFlickLocation = FLICK_NONE;

	@ConfigItem(keyName = "prayerFlickColor", name = "Pray flick color",
		description = "Color of the flick helper on the prayer orb and prayer bar.", colour = true)
	public String prayerFlickColor = "00FFFF";

	@ConfigItem(keyName = "prayerFlickAlwaysOn", name = "Never hide prayer flick helper",
		description = "Show prayer flick helper regardless of if you're praying or not.")
	public boolean prayerFlickAlwaysOn = false;

	@ConfigItem(keyName = "prayerIndicator", name = "Boost indicator",
		description = "Enable infoboxes for prayers.")
	public boolean prayerIndicator = false;

	@ConfigItem(keyName = "prayerIndicatorOverheads", name = "Overhead indicator",
		description = "Also enable infoboxes for overheads.")
	public boolean prayerIndicatorOverheads = false;

	@ConfigItem(keyName = "showPrayerDoseIndicator", name = "Show prayer dose indicator",
		description = "Enables the prayer dose indicator.")
	public boolean showPrayerDoseIndicator = true;

	@ConfigItem(keyName = "prayerDoseOrbStartColor", name = "Dose indicator color",
		description = "Color of the flashing ring around the prayer orb when a potion should be drank.", colour = true)
	public String prayerDoseOrbStartColor = "00FFFF";

	@ConfigItem(keyName = "showPrayerTooltip", name = "Show prayer orb tooltip",
		description = "Displays time remaining and prayer bonus as a tooltip on the prayer orb.")
	public boolean showPrayerStatistics = true;

	@ConfigItem(keyName = "showPrayerBar", name = "Show prayer bar",
		description = "Displays prayer bar under HP bar when praying.")
	public boolean showPrayerBar = false;

	@ConfigItem(keyName = "prayerBarHideIfNotPraying", name = "Hide bar while prayer is inactive",
		description = "Prayer bar will be hidden while prayers are inactive.")
	public boolean hideIfNotPraying = true;

	@ConfigItem(keyName = "prayerBarHideIfNonCombat", name = "Hide bar while out-of-combat",
		description = "Prayer bar will be hidden while out-of-combat.")
	public boolean hideIfOutOfCombat = false;

	@ConfigItem(keyName = "replaceOrbText", name = "Show time left",
		description = "Show time remaining of current prayers in the prayer orb.")
	public boolean replaceOrbText = false;

	// ------------------------------------------------------------------ state

	XpTracker.Clock clock = XpTracker.SYSTEM;

	/** RuneLite's startOfLastTick: every tick, for the flick helper. */
	long startOfLastTick;

	/** The dose overlay's own, moved every other tick: its pulse is two ticks long. */
	long startOfDosePulse;
	private boolean trackTick = true;

	boolean prayersActive;

	/** What one dose of the best prayer restore in the bag gives back, 0 for none. */
	int restoreAmount;

	int prayerBonus;

	/** Whether the bar is drawn, decided each tick as RuneLite's PrayerBarOverlay.onTick does. */
	boolean showingPrayerBar;

	/** The info box per prayer, null where the prayer has none up. */
	final InfoBox[] counters = new InfoBox[PRAYERS.length];

	/** What was last put on the orb, so the client is told only when it changes. */
	private int orbRingColour = -1;
	private String orbText;
	private boolean orbMarker;

	private final Overlay barOverlay = new Overlay() {

		public void render(OverlayGraphics g) {
			PrayerPlugin.this.renderBar(g);
		}

		public int layer() {
			return LAYER_SCENE;
		}

		public boolean movable() {
			return false;
		}
	};

	private final Overlay orbTooltipOverlay = new Overlay() {

		public void render(OverlayGraphics g) {
			PrayerPlugin.this.renderOrbTooltip(g);
		}

		public int layer() {
			return LAYER_MINIMAP;
		}

		public boolean movable() {
			return false;
		}
	};

	@Override
	protected void startUp() {
		long now = this.clock.now();
		this.startOfLastTick = now;
		this.startOfDosePulse = now;
		this.orbRingColour = -1;
		this.orbText = null;
		this.orbMarker = false;
		this.addOverlay(this.barOverlay);
		this.addOverlay(this.orbTooltipOverlay);
	}

	@Override
	protected void shutDown() {
		this.removeIndicators(false);
		this.ctx.setStatusOrbArc(PluginContext.ORB_PRAYER, 0, 0);
		this.ctx.setStatusOrbText(PluginContext.ORB_PRAYER, null);
		this.ctx.setStatusOrbMarker(PluginContext.ORB_PRAYER, -1, 0, 0);
	}

	// ------------------------------------------------------------------ what is on

	boolean isActive(Prayer prayer) {
		return this.ctx.getVarp(prayer.varp) == 1;
	}

	boolean anyPrayerActive() {
		for (Prayer prayer : PRAYERS) {
			if (this.isActive(prayer)) {
				return true;
			}
		}
		return false;
	}

	/** The active prayers' drain added up: prayer.rs2's %prayer_drain_effect. */
	int drainEffect() {
		int drain = 0;
		for (Prayer prayer : PRAYERS) {
			if (this.isActive(prayer)) {
				drain += prayer.drain;
			}
		}
		return drain;
	}

	/** The worn items' prayer bonus, as ~equip_get_bonuses adds it. */
	int wornPrayerBonus() {
		int[] worn = this.ctx.getInvSlots(ItemSlot.WORN);
		int total = 0;
		if (worn == null) {
			return 0;
		}
		for (int obj : worn) {
			int[] bonuses = obj < 0 ? null : ItemStats.bonuses(obj);
			if (bonuses != null) {
				total += bonuses[ItemStats.PRAYER];
			}
		}
		return total;
	}

	/**
	 * What one dose of an item gives back in Prayer at this base level, or 0: the consume table's
	 * stat_heal of Prayer - constant + base x percent / 100, as the engine's stat_heal works it out.
	 */
	static int restoreOf(int objId, int prayerLevel) {
		int[] steps = ItemStats.steps(objId);
		if (steps == null) {
			return 0;
		}
		int best = 0;
		for (int at = 0; at + 3 < steps.length; at += 4) {
			if (steps[at] == ItemStats.HEAL && steps[at + 1] == SKILL_PRAYER) {
				best = Math.max(best, steps[at + 2] + prayerLevel * steps[at + 3] / 100);
			}
		}
		return best;
	}

	/** RuneLite's updatePotionBonus: the best restore in the bag. */
	int bestRestoreInBag() {
		int level = this.ctx.getBaseLevel(SKILL_PRAYER);
		int best = 0;
		for (int slot = 0; slot < this.ctx.getInventorySize(); slot++) {
			int obj = this.ctx.getInventoryObjId(slot);
			if (obj >= 0) {
				best = Math.max(best, restoreOf(obj, level));
			}
		}
		return best;
	}

	/**
	 * RuneLite's getEstimatedTimeRemaining, in seconds: points x 0.6 x (60 + 2 x bonus) / drain, or
	 * -1 with nothing draining.
	 */
	static double secondsLeft(int points, int bonus, int drain) {
		if (drain <= 0) {
			return -1;
		}
		int resistance = Math.max(1, 2 * bonus + 60);
		return points * (0.6 * ((double) resistance / drain));
	}

	/** "N/A", "1:05:09", "4:07", or for the orb "15m" from ten minutes. RuneLite's formats. */
	static String formatTime(double seconds, boolean forOrb) {
		if (seconds < 0) {
			return "N/A";
		}
		long secs = (long) seconds;
		long hours = secs / 3600L;
		long minutes = secs % 3600L / 60L;
		long rest = secs % 60L;
		if (forOrb && (hours > 0 || minutes > 9)) {
			return secs / 60L + "m";
		}
		if (hours > 0) {
			return hours + ":" + two(minutes) + ":" + two(rest);
		}
		return minutes + ":" + two(rest);
	}

	private static String two(long value) {
		return value < 10L ? "0" + value : String.valueOf(value);
	}

	String estimatedTimeRemaining(boolean forOrb) {
		return formatTime(secondsLeft(this.ctx.getSkillLevel(SKILL_PRAYER), this.prayerBonus, this.drainEffect()), forOrb);
	}

	// ------------------------------------------------------------------ each tick

	@Subscribe
	public void onGameTick(GameTick event) {
		long now = this.clock.now();
		this.prayersActive = this.anyPrayerActive();
		this.prayerBonus = this.wornPrayerBonus();
		this.restoreAmount = this.bestRestoreInBag();
		this.startOfLastTick = now;
		// The dose pulse is two ticks long, so its clock moves every other tick.
		if (this.trackTick) {
			this.startOfDosePulse = now;
		}
		this.trackTick = !this.trackTick;
		this.showingPrayerBar = this.barShown();
		this.updateIndicators();
	}

	/** RuneLite's PrayerBarOverlay.onTick. */
	boolean barShown() {
		if (!this.ctx.isLoggedIn() || this.ctx.getLocalEntity() < 0) {
			return false;
		}
		if (this.hideIfNotPraying && !this.prayersActive) {
			return false;
		}
		return !(this.hideIfOutOfCombat && !this.ctx.isInCombat(this.ctx.getLocalEntity()));
	}

	/** RuneLite's prayer counters: a box per active prayer, overheads only when asked for. */
	void updateIndicators() {
		if (!this.prayerIndicator) {
			this.removeIndicators(false);
			return;
		}
		for (int i = 0; i < PRAYERS.length; i++) {
			Prayer prayer = PRAYERS[i];
			boolean wanted = this.isActive(prayer) && (!prayer.overhead || this.prayerIndicatorOverheads);
			if (wanted && this.counters[i] == null) {
				InfoBox box = new InfoBox(prayer.name);
				box.setComponentIcon(prayer.icon);
				box.setLabel(prayer.name);
				box.setTooltip(prayer.name + "|" + prayer.description);
				this.counters[i] = box;
				this.addInfoBox(box);
			} else if (!wanted && this.counters[i] != null) {
				this.removeInfoBox(this.counters[i]);
				this.counters[i] = null;
			}
		}
	}

	void removeIndicators(boolean overheadsOnly) {
		for (int i = 0; i < PRAYERS.length; i++) {
			if (this.counters[i] != null && (!overheadsOnly || PRAYERS[i].overhead)) {
				this.removeInfoBox(this.counters[i]);
				this.counters[i] = null;
			}
		}
	}

	// ------------------------------------------------------------------ each frame: the orb

	/** RuneLite's getTickProgress: 0 to pi across a game tick. */
	double tickProgress(long now) {
		long since = Math.max(0L, now - this.startOfLastTick);
		return (since % TICK_MS) / (double) TICK_MS * Math.PI;
	}

	boolean flickOn(String where) {
		return (this.prayersActive || this.prayerFlickAlwaysOn)
			&& (where.equals(this.prayerFlickLocation) || FLICK_BOTH.equals(this.prayerFlickLocation));
	}

	/** The dose ring's colour now, or -1 for no ring. RuneLite's PrayerDoseOverlay.render. */
	int doseRingColour(long now) {
		if (!this.showPrayerDoseIndicator || this.restoreAmount == 0) {
			return -1;
		}
		int missing = this.ctx.getBaseLevel(SKILL_PRAYER) - this.ctx.getSkillLevel(SKILL_PRAYER);
		if (missing <= 0 || missing < this.restoreAmount) {
			return -1;
		}
		double progress = Math.min((now - this.startOfDosePulse) / (double) PULSE_MS, 1.0);
		double t = progress * Math.PI;
		int start = PluginConfig.parseColour(this.prayerDoseOrbStartColor);
		// Sixteen steps of the pulse rather than every shade: the ring is laid into the orbs as a
		// rasterised stroke, and a new colour is all it changes.
		double amount = Math.round(Math.sin(t) * 16) / 16.0;
		return lerp(start, darken(start), amount);
	}

	static int darken(int rgb) {
		int r = (int) (((rgb >> 16) & 0xFF) * DARKEN_FACTOR);
		int g = (int) (((rgb >> 8) & 0xFF) * DARKEN_FACTOR);
		int b = (int) ((rgb & 0xFF) * DARKEN_FACTOR);
		return r << 16 | g << 8 | b;
	}

	/** RuneLite's ColorUtil.colorLerp. */
	static int lerp(int a, int b, double t) {
		int r = (int) Math.round(((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t);
		int g = (int) Math.round(((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t);
		int bl = (int) Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
		return r << 16 | g << 8 | bl;
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		if (this.ctx == null) {
			return;
		}
		long now = this.clock.now();
		boolean in = this.ctx.isLoggedIn();

		int ring = in ? this.doseRingColour(now) : -1;
		if (ring != this.orbRingColour) {
			this.orbRingColour = ring;
			this.ctx.setStatusOrbArc(PluginContext.ORB_PRAYER, ring < 0 ? 0 : 1.0, ring < 0 ? 0 : ring);
		}

		String text = in && this.replaceOrbText && this.prayersActive ? this.estimatedTimeRemaining(true) : null;
		if (text == null ? this.orbText != null : !text.equals(this.orbText)) {
			this.orbText = text;
			this.ctx.setStatusOrbText(PluginContext.ORB_PRAYER, text);
		}

		if (in && this.flickOn(FLICK_ORB)) {
			double t = this.tickProgress(now);
			this.ctx.setStatusOrbMarker(PluginContext.ORB_PRAYER, (1 - Math.cos(t)) / 2, Math.sin(t),
				PluginConfig.parseColour(this.prayerFlickColor));
			this.orbMarker = true;
		} else if (this.orbMarker) {
			this.ctx.setStatusOrbMarker(PluginContext.ORB_PRAYER, -1, 0, 0);
			this.orbMarker = false;
		}
	}

	/** RuneLite's orb tooltip, beside the cursor on the minimap. */
	String[] orbTooltip() {
		String first = this.replaceOrbText
			? "Prayer points remaining: " + this.ctx.getSkillLevel(SKILL_PRAYER)
			: "Time Remaining: " + this.estimatedTimeRemaining(false);
		return new String[] { first, "Prayer Bonus: " + this.prayerBonus };
	}

	void renderOrbTooltip(OverlayGraphics g) {
		if (!this.showPrayerStatistics || !this.ctx.isLoggedIn() || this.ctx.isMenuOpen()
				|| this.ctx.getHoveredStatusOrb() != PluginContext.ORB_PRAYER) {
			return;
		}
		int x = this.ctx.getMinimapMouseX();
		int y = this.ctx.getMinimapMouseY();
		if (x == -1 && y == -1) {
			return;
		}
		String[] lines = this.orbTooltip();
		g.setFont(OverlayGraphics.FONT_SMALL);
		int width = 0;
		for (String line : lines) {
			width = Math.max(width, g.textWidth(line));
		}
		width += 8;
		int lineHeight = g.lineHeight() + 2;
		int height = lines.length * lineHeight + 6;
		// Right of the cursor, onto the map: the orb itself hangs off the panel's left edge.
		int left = Math.max(0, x + 12);
		int top = Math.max(0, Math.min(y + 4, g.height() - 2 - height));
		if (left + width > g.width() - 2) {
			left = Math.max(0, g.width() - 2 - width);
		}
		g.fillAlpha(left, top, width, height, 0x463D32, 220);
		g.box(left, top, width, height, 0x0E0E0E);
		int baseline = top + 3 + g.lineHeight();
		for (String line : lines) {
			g.text(left + 4, baseline, line, 0xFFFFFF);
			baseline += lineHeight;
		}
	}

	// ------------------------------------------------------------------ each frame: the bar

	/** RuneLite's PrayerBarOverlay, under the client's own health bar. */
	void renderBar(OverlayGraphics g) {
		if (!this.showPrayerBar || !this.showingPrayerBar || !this.ctx.isLoggedIn()) {
			return;
		}
		int[] at = this.ctx.getHealthBarPoint(this.ctx.getLocalEntity());
		if (at == null) {
			return;
		}
		int barX = at[0] - BAR_WIDTH / 2;
		int barY = at[1] + BAR_HEIGHT;
		int base = this.ctx.getBaseLevel(SKILL_PRAYER);
		int fill = barFill(this.ctx.getSkillLevel(SKILL_PRAYER), base);
		g.fill(barX, barY, BAR_WIDTH, BAR_HEIGHT, BAR_BACKGROUND);
		if (fill > 0) {
			g.fill(barX, barY, fill, BAR_HEIGHT, BAR_FILL);
		}
		if (this.flickOn(FLICK_BAR)) {
			double t = this.tickProgress(this.clock.now());
			int x = (int) (-Math.cos(t) * BAR_WIDTH / 2) + BAR_WIDTH / 2;
			g.fill(barX + x, barY, 1, BAR_HEIGHT, PluginConfig.parseColour(this.prayerFlickColor));
		}
	}

	/** How much of the bar is full: never past its width, while boosted above your level. */
	static int barFill(int points, int base) {
		if (base <= 0) {
			return 0;
		}
		return (int) Math.ceil(Math.min(BAR_WIDTH * (float) points / base, BAR_WIDTH));
	}
}
