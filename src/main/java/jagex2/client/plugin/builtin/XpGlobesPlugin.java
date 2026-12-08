package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Sprite;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.StatChanged;

/**
 * A globe for each skill you gain experience in, its ring filling toward the next level, along the
 * top of the game view - hover one for the percentage and a tooltip of what is left. RuneLite's
 * XP Globes.
 *
 * WHAT IS RUNELITE'S. Every setting, under RuneLite's names and with its defaults: the tooltip and
 * its four lines (XP left, actions left, XP per hour, time left), hiding maxed skills, the virtual
 * level in the tooltip, a custom arc colour, the arc's outline and the globe's background, the arc
 * width (2), the globe size (40) and how long a globe stays (10 seconds). Up to five globes, kept in
 * skill order, the oldest dropped for a sixth; hovering one keeps it. The globe is RuneLite's
 * drawing - a translucent grey disc, the skill's icon at two thirds of it, a black ring 5 wide and
 * the progress over it from twelve o'clock clockwise in the skill's own colour - and the first
 * stat packet of a skill only primes it, as in RuneLite, so logging in shows nothing.
 *
 * WHERE THE NUMBERS COME FROM. RuneLite's globes ask the XP Tracker plugin's service for the goal,
 * the rate and the actions left. Here the globes keep an XpTracker of their own - the same class
 * the XP Tracker plugin counts with, so the sums are the same ones - started when the globes are,
 * and the goal is always the next level.
 *
 * WHAT IS DIFFERENT. RuneLite's "Vertical orbs" is flipped from the overlay's right-click menu;
 * overlays here have no menu, so it is a setting. A colour here has no alpha, so the background's
 * is its own setting at RuneLite's 127. The globe answers the cursor over its square rather than
 * exactly its circle, so a globe dragged elsewhere still answers where it is drawn.
 */
@PluginDescriptor(
	name = "XP globes",
	description = "Show XP globes for the respective skill when gaining XP",
	key = "xp-globes",
	apiLevel = 26
)
public final class XpGlobesPlugin extends Plugin {

	/** RuneLite's MAXIMUM_SHOWN_GLOBES. */
	static final int MAXIMUM_SHOWN_GLOBES = 5;

	/** RuneLite's overlay constants. */
	static final int MINIMUM_STEP = 10;
	static final int PROGRESS_BACKGROUND_SIZE = 5;
	static final double GLOBE_ICON_RATIO = 0.65;
	static final int DARK_OVERLAY_ALPHA = 180;
	static final int TOOLTIP_WIDTH = 150;

	/** Where the row starts: RuneLite's TOP_CENTER, a few pixels down from the top edge. */
	static final int TOP = 4;

	@ConfigItem(keyName = "enableTooltips", name = "Enable tooltips",
		description = "Configures whether or not to show tooltips.")
	public boolean enableTooltips = true;

	@ConfigItem(keyName = "showXpLeft", name = "Show XP left",
		description = "Shows XP left inside the globe tooltip box.")
	public boolean showXpLeft = true;

	@ConfigItem(keyName = "showActionsLeft", name = "Show actions left",
		description = "Shows the number of actions left inside the globe tooltip box.")
	public boolean showActionsLeft = true;

	@ConfigItem(keyName = "showXpHour", name = "Show XP/hr",
		description = "Shows XP per hour inside the globe tooltip box.")
	public boolean showXpHour = true;

	@ConfigItem(keyName = "showTimeTilGoal", name = "Show time til goal",
		description = "Shows the amount of time until goal level in the globe tooltip box.")
	public boolean showTimeTilGoal = true;

	@ConfigItem(keyName = "hideMaxed", name = "Hide maxed skills",
		description = "Stop globes from showing up for level 99 skills.")
	public boolean hideMaxed = false;

	@ConfigItem(keyName = "showVirtualLevel", name = "Show virtual level",
		description = "Shows virtual level if over 99 in a skill and 'Hide maxed skills' is not checked.")
	public boolean showVirtualLevel = false;

	@ConfigItem(keyName = "enableCustomArcColor", name = "Enable custom arc color",
		description = "Enables the custom coloring of the globe's arc instead of using the skill's default color.")
	public boolean enableCustomArcColor = false;

	@ConfigItem(keyName = "Progress arc color", name = "Progress arc color",
		description = "Change the color of the progress arc in the XP orb.", colour = true)
	public String progressArcColor = "FFC800";

	@ConfigItem(keyName = "Progress orb outline color", name = "Progress orb outline color",
		description = "Change the color of the progress orb outline.", colour = true)
	public String progressOrbOutLineColor = "000000";

	@ConfigItem(keyName = "Progress orb background color", name = "Progress orb background color",
		description = "Change the color of the progress orb background.", colour = true)
	public String progressOrbBackgroundColor = "808080";

	@ConfigItem(keyName = "Progress orb background opacity", name = "Progress orb background opacity",
		description = "How solid the background is, 0 to 255.")
	public int progressOrbBackgroundOpacity = 127;

	@ConfigItem(keyName = "Progress arc width", name = "Progress arc width",
		description = "Change the stroke width of the progress arc.")
	public int progressArcStrokeWidth = 2;

	@ConfigItem(keyName = "Orb size", name = "Size of orbs",
		description = "Change the size of the XP orbs.")
	public int xpOrbSize = 40;

	@ConfigItem(keyName = "Orb duration", name = "Duration of orbs",
		description = "Change the duration the XP orbs are visible, in seconds.")
	public int xpOrbDuration = 10;

	@ConfigItem(keyName = "alignOrbsVertically", name = "Vertical orbs",
		description = "Aligns the orbs vertically instead of horizontally.")
	public boolean alignOrbsVertically = false;

	/** One skill's globe. RuneLite's XpGlobe. */
	static final class Globe {

		final int skill;
		int currentXp;
		int currentLevel;
		long time;

		Globe(int skill, int currentXp, int currentLevel, long time) {
			this.skill = skill;
			this.currentXp = currentXp;
			this.currentLevel = currentLevel;
			this.time = time;
		}
	}

	XpTracker.Clock clock = XpTracker.SYSTEM;

	/** Every skill's last globe, shown or not: what a stat change is compared against. */
	Globe[] cache;

	/** The globes on screen, in skill order. */
	final List<Globe> globes = new ArrayList<Globe>();

	/** The rates, goals and actions left, counted as the XP tracker counts them. */
	XpTracker tracker;

	/** Skills whose login packet has arrived, so whose next change is a gain. */
	private boolean[] synced;

	/** The globe under the cursor this frame, for the tooltip overlay; null for none. */
	Globe hovered;

	private int[] levelXp;

	private final Overlay globesOverlay = new Overlay() {

		public void render(OverlayGraphics g) {
			XpGlobesPlugin.this.renderGlobes(g);
		}
	};

	/**
	 * The tooltip, in an overlay of its own that cannot be dragged: it goes beside the cursor, and
	 * the globes' overlay draws wherever the player dragged it, which the cursor is not.
	 */
	private final Overlay tooltipOverlay = new Overlay() {

		public void render(OverlayGraphics g) {
			XpGlobesPlugin.this.renderTooltip(g);
		}

		public boolean movable() {
			return false;
		}

		public int priority() {
			return 200;
		}
	};

	@Override
	protected void startUp() {
		int skills = this.ctx.getSkillCount();
		this.levelXp = XpTrackerPlugin.levelTable(this.ctx);
		this.tracker = new XpTracker(skills, this.levelXp);
		this.synced = new boolean[skills];
		this.cache = new Globe[skills];
		this.globes.clear();
		this.hovered = null;
		if (this.ctx.isLoggedIn()) {
			// Turned on in game: every skill is known now, so the next gain draws a globe rather
			// than only priming one.
			long now = this.clock.now();
			for (int skill = 0; skill < skills; skill++) {
				int xp = this.ctx.getExperience(skill);
				this.synced[skill] = true;
				this.tracker.sync(skill, xp);
				this.cache[skill] = new Globe(skill, xp, this.ctx.getBaseLevel(skill), now);
			}
		}
		this.addOverlay(this.globesOverlay);
		this.addOverlay(this.tooltipOverlay);
	}

	@Override
	protected void shutDown() {
		this.globes.clear();
		this.hovered = null;
	}

	// ------------------------------------------------------------------ experience coming in

	@Subscribe
	public void onStatChanged(StatChanged event) {
		int skill = event.skill;
		if (this.cache == null || skill < 0 || skill >= this.cache.length) {
			return;
		}
		long now = this.clock.now();
		if (!this.synced[skill]) {
			this.synced[skill] = true;
			this.tracker.sync(skill, event.experience);
		} else {
			this.tracker.gain(skill, event.experience, now);
		}
		this.statChanged(skill, event.experience, this.ctx.getBaseLevel(skill), now);
	}

	/** RuneLite's onStatChanged, given the skill's experience and its real level. */
	void statChanged(int skill, int currentXp, int currentLevel, long now) {
		Globe cached = this.cache[skill];
		// A boost or a drain is a stat change too; only experience that went up draws a globe.
		if (cached != null && cached.currentXp >= currentXp) {
			return;
		}
		if (currentLevel >= VirtualLevelsPlugin.MAX_REAL_LEVEL) {
			if (this.hideMaxed) {
				return;
			}
			if (this.showVirtualLevel) {
				currentLevel = VirtualLevelsPlugin.levelFor(this.levelXp, currentXp);
			}
		}
		if (cached != null) {
			cached.currentXp = currentXp;
			cached.currentLevel = currentLevel;
			cached.time = now;
			this.addGlobe(cached);
		} else {
			// Not drawn: this is the login's packet, which sets up where each skill starts.
			this.cache[skill] = new Globe(skill, currentXp, currentLevel, now);
		}
	}

	/** In skill order, if it is not there already; the oldest goes when there are too many. */
	void addGlobe(Globe globe) {
		if (this.globes.contains(globe)) {
			return;
		}
		int at = 0;
		while (at < this.globes.size() && this.globes.get(at).skill < globe.skill) {
			at++;
		}
		this.globes.add(at, globe);
		if (this.globes.size() > MAXIMUM_SHOWN_GLOBES) {
			Globe oldest = this.globes.get(0);
			for (int i = 1; i < this.globes.size(); i++) {
				if (this.globes.get(i).time < oldest.time) {
					oldest = this.globes.get(i);
				}
			}
			this.globes.remove(oldest);
		}
	}

	/** RuneLite's removeExpiredXpGlobes, run every frame rather than every second. */
	void removeExpired(long now) {
		long expire = now - Math.max(0, this.xpOrbDuration) * 1000L;
		for (int i = this.globes.size() - 1; i >= 0; i--) {
			if (this.globes.get(i).time < expire) {
				this.globes.remove(i);
			}
		}
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		if (this.tracker == null) {
			return;
		}
		long now = this.clock.now();
		this.tracker.tick(now, this.ctx.isLoggedIn());
		this.removeExpired(now);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (event.state == GameStateChanged.LOGIN_SCREEN && this.cache != null) {
			// RuneLite's resetGlobeState, at the logout rather than the next login: the next stat
			// packets are an account's experience, not gains.
			this.globes.clear();
			this.cache = new Globe[this.cache.length];
			java.util.Arrays.fill(this.synced, false);
			this.hovered = null;
		}
	}

	// ------------------------------------------------------------------ drawing

	/** RuneLite's progressArcOffset: the ring is drawn on the disc's edge, half outside it. */
	int arcOffset() {
		return (int) Math.ceil(Math.max(PROGRESS_BACKGROUND_SIZE, this.progressArcStrokeWidth) / 2.0);
	}

	int orbSize() {
		return Math.max(10, Math.min(200, this.xpOrbSize));
	}

	/** How far round the ring is, 0 to 100 - RuneLite's getSkillProgress. */
	static double progress(int startXp, int currentXp, int goalXp) {
		double gained = currentXp - startXp;
		double goal = goalXp - startXp;
		return goal <= 0 ? 100.0 : gained / goal * 100.0;
	}

	void renderGlobes(OverlayGraphics g) {
		this.hovered = null;
		if (this.globes.isEmpty() || this.tracker == null || !this.ctx.isLoggedIn()) {
			return;
		}
		int size = this.orbSize();
		int offset = this.arcOffset();
		int count = this.globes.size();
		int length = count * (size + offset) + MINIMUM_STEP * (count - 1);
		// TOP_CENTER: the row, or the column, centred across the top of the game view.
		int across = this.alignOrbsVertically ? size + offset * 2 : length;
		int left = (g.width() - across) / 2;
		int draw = offset;
		long now = this.clock.now();
		boolean menu = this.ctx.isMenuOpen();
		int mouseX = this.ctx.getMouseX();
		int mouseY = this.ctx.getMouseY();
		for (int i = 0; i < count; i++) {
			Globe globe = this.globes.get(i);
			int x = left + (this.alignOrbsVertically ? offset : draw);
			int y = TOP + (this.alignOrbsVertically ? draw : offset);
			boolean over = !menu && mouseX >= 0 && g.covers(x, y, size, size, mouseX, mouseY);
			this.renderGlobe(g, globe, x, y, size, over, now);
			if (over) {
				this.hovered = globe;
			}
			draw += MINIMUM_STEP + size;
		}
	}

	private void renderGlobe(OverlayGraphics g, Globe globe, int x, int y, int size, boolean over, long now) {
		XpTracker.Snapshot s = this.tracker.snapshot(globe.skill, now);
		int startXp = s.startGoalXp;
		int goalXp = s.endGoalXp;
		g.fillCircle(x, y, size, PluginConfig.parseColour(this.progressOrbBackgroundColor),
			Math.max(0, Math.min(255, this.progressOrbBackgroundOpacity)));
		Sprite icon = this.ctx.getSkillIcon(globe.skill);
		if (icon != null && icon.width() > 0 && icon.height() > 0) {
			int box = (int) ((size - this.progressArcStrokeWidth) * GLOBE_ICON_RATIO);
			if (box > 0) {
				// RuneLite's resizeImage(icon, box, box, true): kept in proportion inside the box.
				int w = icon.width() >= icon.height() ? box : box * icon.width() / icon.height();
				int h = icon.height() >= icon.width() ? box : box * icon.height() / icon.width();
				g.spriteScaled(x + size / 2 - w / 2, y + size / 2 - h / 2, icon, w, h);
			}
		}
		if (over) {
			g.fillCircle(x, y, size, 0x000000, DARK_OVERLAY_ALPHA);
			if (goalXp > globe.currentXp) {
				String label = (int) progress(startXp, globe.currentXp, goalXp) + "%";
				g.setFont(OverlayGraphics.FONT_NORMAL);
				g.textCentred(x + size / 2, y + size / 2 + g.lineHeight() / 2 - 1, label, 0xFFFFFF);
			}
			// RuneLite's drawTooltip resets the timer, so a hovered globe stays.
			globe.time = now;
		}
		g.arc(x, y, size, 0, 360, PROGRESS_BACKGROUND_SIZE, PluginConfig.parseColour(this.progressOrbOutLineColor), 255);
		int colour = this.enableCustomArcColor ? PluginConfig.parseColour(this.progressArcColor)
			: XpTrackerPlugin.colour(this.ctx.getSkillName(globe.skill));
		double sweep = -(3.6 * progress(startXp, globe.currentXp, goalXp));
		g.arc(x, y, size, 90, sweep, Math.max(1, this.progressArcStrokeWidth), colour, 255);
	}

	/** RuneLite's drawTooltip lines: the skill and its level, then what is left. */
	List<String[]> tooltipLines(Globe globe, long now) {
		List<String[]> lines = new ArrayList<String[]>();
		XpTracker.Snapshot s = this.tracker.snapshot(globe.skill, now);
		lines.add(new String[] { BoostsPlugin.name(this.ctx.getSkillName(globe.skill)), String.valueOf(globe.currentLevel) });
		lines.add(new String[] { "Current XP:", SkillsPlugin.commas(globe.currentXp) });
		if (s.endGoalXp > globe.currentXp) {
			if (this.showActionsLeft && s.actionsLeft != Integer.MAX_VALUE) {
				lines.add(new String[] { "Actions left:", SkillsPlugin.commas(s.actionsLeft) });
			}
			if (this.showXpLeft) {
				lines.add(new String[] { "XP left:", SkillsPlugin.commas(s.endGoalXp - globe.currentXp) });
			}
			if (this.showXpHour && s.xpPerHour != 0) {
				lines.add(new String[] { "XP per hour:", SkillsPlugin.commas(s.xpPerHour) });
			}
			if (this.showTimeTilGoal) {
				lines.add(new String[] { "Time left:", XpTracker.time(s.secondsLeft, XpTracker.TIME_SHORT) });
			}
		}
		return lines;
	}

	void renderTooltip(OverlayGraphics g) {
		Globe globe = this.hovered;
		if (globe == null || !this.enableTooltips || this.tracker == null) {
			return;
		}
		int mouseX = this.ctx.getMouseX();
		int mouseY = this.ctx.getMouseY();
		if (mouseX < 0) {
			return;
		}
		List<String[]> lines = this.tooltipLines(globe, this.clock.now());
		g.setFont(OverlayGraphics.FONT_SMALL);
		int width = TOOLTIP_WIDTH;
		int lineHeight = g.lineHeight() + 2;
		int height = lines.size() * lineHeight + 8;
		// RuneLite's tooltip: under and right of the cursor, kept inside the game view.
		int left = mouseX + 12;
		int top = mouseY + 12;
		if (left + width > g.width() - 2) {
			left = mouseX - width - 4;
		}
		if (top + height > g.height() - 2) {
			top = g.height() - 2 - height;
		}
		g.fillAlpha(left, top, width, height, 0x463D32, 220);
		g.box(left, top, width, height, 0x0E0E0E);
		int baseline = top + 4 + g.lineHeight();
		for (int i = 0; i < lines.size(); i++) {
			String[] line = lines.get(i);
			// The first line's skill name in white; the rest's labels in RuneLite's orange.
			g.text(left + 4, baseline, line[0], i == 0 ? 0xFFFFFF : 0xFFC800);
			g.textRight(left + width - 4, baseline, line[1], 0xFFFFFF);
			baseline += lineHeight;
		}
	}
}
