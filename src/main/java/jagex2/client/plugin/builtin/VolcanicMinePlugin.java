package jagex2.client.plugin.builtin;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import jagex2.client.plugin.Actor;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.SceneLoc;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameTick;

/**
 * The Plugin Hub's Volcanic Mine: a notification before the vents shift, before the volcano erupts,
 * when the platform you are on is about to go and, if you ask for it, when a boulder breaks.
 *
 * AFTER volcanic-mine, Copyright (c) 2020, Hippipi; BSD 2-Clause, see
 * resources/deathplateau/plugins/NOTICE.txt.
 *
 * THE CLOCK IS THE GAME'S OWN. The plugin starts a ten minute stopwatch at the line that says the
 * volcano has woken and trusts it from there. Here the time left is on the screen, to the second
 * (vmine_overlay, volcanic_mine.rs2), so that is what is read: it is right for a player who came in
 * late, and it cannot drift.
 */
@PluginDescriptor(
	name = "Volcanic Mine",
	description = "Useful timers for when to start moving in Volcanic Mine",
	key = "volcanicmine",
	apiLevel = 15
)
public final class VolcanicMinePlugin extends Plugin {

	/** pack/interface.pack: vmine_overlay, its time_label and its time. */
	static final int OVERLAY = 31200;
	static final int TIME_LABEL = 31202;
	static final int TIME = 31203;

	/** What the label says while a game is on; "Wakes in:" before one. */
	static final String PLAYING = "Time left:";

	/** Halfway: ^vmine_shift_ticks is 500 of ^vmine_ticks' 1000, and ten minutes is the whole. */
	static final int SHIFT_AT = 5 * 60;

	/** pack/loc.pack: vmine_platform_3, a stepping platform in its last stage. */
	static final int PLATFORM_LAST = 29617;

	/** pack/npc.pack: vmine_break_1 to _5, a boulder breaking up. */
	static final int[] BREAKING = { 6122, 6124, 6126, 6128, 6130 };

	static final String PLATFORM_MESSAGE = "The platform beneath you will disappear soon!";
	static final String BOULDER_MESSAGE = "The current boulder stage is complete.";

	@ConfigItem(keyName = "ventWarning", name = "Vent Shift Notification",
		description = "Show warning in advance of vents resetting 5 minutes into game")
	public boolean ventWarning = true;

	@ConfigItem(keyName = "ventWarningTime", name = "Vent Shift Warning Time",
		description = "Number of seconds before the vents reset, 1 to 60")
	public int ventWarningTime = 25;

	@ConfigItem(keyName = "eruptionWarning", name = "Eruption Notification",
		description = "Show warning in advance of the volcano erupting")
	public boolean eruptionWarning = true;

	@ConfigItem(keyName = "eruptionWarningTime", name = "Eruption Warning Time",
		description = "Number of seconds before the volcano erupts, 30 to 60")
	public int eruptionWarningTime = 40;

	@ConfigItem(keyName = "platformWarning", name = "Platform Despawn Notification",
		description = "Show warning for when platform below you is about to disappear")
	public boolean platformWarning = true;

	@ConfigItem(keyName = "boulderMovement", name = "Boulder Movement Notification",
		description = "Notify when current boulder stage is complete")
	public boolean boulderMovement = false;

	private final NoticeQueue notices = new NoticeQueue();

	private boolean warnedVent;
	private boolean warnedEruption;

	/** The last-stage platforms, as world x << 16 | z, and the breaking boulders, of the tick before. */
	private Set<Integer> platforms = new HashSet<Integer>();
	private Set<Integer> boulders = new HashSet<Integer>();

	protected void startUp() {
		this.reset();
		this.notices.clear();
	}

	private void reset() {
		this.warnedVent = false;
		this.warnedEruption = false;
		this.platforms.clear();
		this.boulders.clear();
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (!this.ctx.isLoggedIn() || this.ctx.getOverlayInterfaceId() != OVERLAY) {
			this.reset();
			this.notices.clear();
			return;
		}
		this.time(PLAYING.equals(this.ctx.getInterfaceText(TIME_LABEL)) ? seconds(this.ctx.getInterfaceText(TIME)) : -1);
		if (this.platformWarning) {
			this.platforms();
		}
		if (this.boulderMovement) {
			this.boulders();
		}
		this.notices.tick(this.ctx);
	}

	/** The two warnings that hang off the clock; -1 is no game on, which arms them both again. */
	void time(int left) {
		if (left < 0) {
			this.warnedVent = false;
			this.warnedEruption = false;
			return;
		}
		int vent = clamp(this.ventWarningTime, 1, 60);
		if (this.ventWarning && !this.warnedVent && left <= SHIFT_AT + vent && left > SHIFT_AT) {
			this.warnedVent = true;
			this.notices.add("The vents will shift in " + vent + " seconds!");
		}
		int eruption = clamp(this.eruptionWarningTime, 30, 60);
		if (this.eruptionWarning && !this.warnedEruption && left <= eruption && left > 0) {
			this.warnedEruption = true;
			this.notices.add("The volcano will erupt in " + eruption + " seconds!");
		}
	}

	/** Whether a platform has just reached its last stage under your feet. */
	private void platforms() {
		Set<Integer> now = new HashSet<Integer>();
		List<SceneLoc> locs = this.ctx.findLocs(new int[] { PLATFORM_LAST });
		for (int i = 0; i < locs.size(); i++) {
			now.add(Integer.valueOf(this.ctx.sceneToWorldX(locs.get(i).sceneTileX) << 16
				| this.ctx.sceneToWorldZ(locs.get(i).sceneTileZ)));
		}
		Integer here = Integer.valueOf(this.ctx.getTrueTileX() << 16 | this.ctx.getTrueTileZ());
		if (now.contains(here) && !this.platforms.contains(here)) {
			this.notices.add(PLATFORM_MESSAGE);
		}
		this.platforms = now;
	}

	private void boulders() {
		Set<Integer> now = new HashSet<Integer>();
		List<Actor> npcs = this.ctx.getNpcs();
		for (int i = 0; i < npcs.size(); i++) {
			for (int j = 0; j < BREAKING.length; j++) {
				if (npcs.get(i).npcId == BREAKING[j]) {
					now.add(Integer.valueOf(BREAKING[j]));
				}
			}
		}
		for (Integer id : now) {
			if (!this.boulders.contains(id)) {
				this.notices.add(BOULDER_MESSAGE);
				break;
			}
		}
		this.boulders = now;
	}

	static int clamp(int value, int least, int most) {
		return value < least ? least : value > most ? most : value;
	}

	/** "4:07" as 247; -1 for anything else. */
	static int seconds(String text) {
		if (text == null) {
			return -1;
		}
		String t = text.trim();
		int colon = t.indexOf(':');
		if (colon < 1 || colon != t.length() - 3) {
			return -1;
		}
		int out = 0;
		for (int i = 0; i < t.length(); i++) {
			char c = t.charAt(i);
			if (i == colon) {
				continue;
			}
			if (c < '0' || c > '9') {
				return -1;
			}
			out = i < colon ? out * 10 + (c - '0') : out;
		}
		return out * 60 + (t.charAt(colon + 1) - '0') * 10 + (t.charAt(colon + 2) - '0');
	}
}
