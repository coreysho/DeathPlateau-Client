package jagex2.client.plugin.builtin;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * RuneLite's Regeneration Meter: a thin arc round the Hitpoints and Special attack orbs that fills
 * up until the next time the server gives you some back.
 *
 * THE TIMING IS THIS SERVER'S, read from the content (origin/377-wip), not RuneLite's:
 *   - hitpoints, [timer,health_regen] in player/scripts/stat.rs2: every 100 ticks, every 50
 *     with Rapid Heal (%prayer7, skill_prayer/scripts/prayers/rapidheal.rs2). It heals 1, or 2
 *     with a Hitpoints cape and no Rapid Heal - and above your base it takes 1 off instead, so
 *     over a brew the arc counts down to the next point lost rather than up to one gained.
 *     A worn regen bracelet doubles the heal on a members world, on top of the cape or Rapid
 *     Heal: 2 a beat, or 4 with the cape (general/scripts/enchanted_jewellry/
 *     osrs_enchanted_jewellery.rs2's regen_bracelet_heal). The interval does not change.
 *   - special attack, [timer,sa_regen] in skill_combat/scripts/player/specwep.rs2: 100 energy
 *     (a tenth of the bar) every ^sa_regen_interval = 50 ticks, and only while the bar is below
 *     full - the timer is started by the special that takes it off full, and cleared at full.
 *   - every other stat, [timer,stat_regen] and [timer,stat_boost_restore] beside health_regen:
 *     a drained stat comes back one and a boosted one wears off one every 100 ticks, the drained
 *     ones every 50 with Rapid Restore. Not on an orb, because there is no orb for them; an info
 *     box when "Show the stat restore timer" is on, as RuneLite's Boosts does.
 *
 * THE PHASE IS LEARNED, NEVER ASSUMED. The timers start at login and restart when the prayer is
 * pressed, on ticks the client cannot see. So each one is a RegenClock fed with the ticks its stat
 * moved the way the timer moves it, and nothing is drawn until two of those agree (see RegenClock
 * for exactly what counts). Logging in and toggling Rapid Heal or Rapid Restore put it back to
 * knowing nothing. The one exception is the special attack bar leaving full: that IS the tick the
 * timer starts (specwep.rs2's set_sa_vars), so the clock starts there.
 *
 * DRAWN AS RUNELITE DRAWS IT (RegenMeterOverlay): a 2-pixel stroke, butt-ended, on a circle 26
 * across laid on the orb's ball, from twelve o'clock clockwise, in HITPOINTS_COLOUR or
 * SPECIAL_COLOUR - Old School's orb colours pushed to full saturation and brightness. Above base
 * the hitpoints arc runs down instead, in the same colour: RuneLite has no colour of its own for
 * it. The client draws the arc with the orbs (ctx.setStatusOrbArc), because three of the four
 * orbs hang off the minimap panel, as they do in Old School, where no overlay layer reaches. With
 * the orbs switched off in F9 there is nothing to draw round, so it falls back to an info box
 * each, unless that is switched off too.
 */
@PluginDescriptor(
	name = "Regeneration Meter",
	description = "How long until your hitpoints and special attack next regenerate",
	key = "regen-meter",
	enabledByDefault = false,
	// The Orbs round's ctx.getStatusOrb and getSpecialAttackEnergy belong to the API level after
	// 20, which the merge of the round assigns; this says 20 until then because a builtin asking
	// for a level the client does not have yet would be refused.
	apiLevel = 21
)
public final class RegenMeterPlugin extends Plugin {

	/** Content skill numbers, as the client keeps them. */
	static final int SKILL_HITPOINTS = 3;
	static final int SKILL_PRAYER = 5;

	/** Rapid Restore and Rapid Heal: content's %prayer6 and %prayer7, varps 89 and 90 in pack/varp.pack. */
	static final int VARP_RAPID_RESTORE = 89;
	static final int VARP_RAPID_HEAL = 90;

	/** The regen bracelet, regen_bracelet in content's pack/obj.pack. */
	static final int REGEN_BRACELET = 12719;

	/** stat.rs2 and specwep.rs2's periods, in ticks. */
	static final int NORMAL = 100;
	static final int RAPID = 50;
	static final int SPEC_PERIOD = 50;

	/** The bar is 0 to 1000 (sa_max_energy) and the timer adds 100 (sa_regen_amount). */
	static final int SPEC_MAX = 1000;
	static final int SPEC_STEP = 100;

	/** A tick, for the arc to move between them rather than in 3.6-degree steps. */
	static final long TICK_NANOS = 600_000_000L;

	@ConfigItem(keyName = "showHitpoints", name = "Show hitpoints regeneration")
	public boolean showHitpoints = true;

	@ConfigItem(keyName = "showSpecial", name = "Show special attack regeneration")
	public boolean showSpecial = true;

	@ConfigItem(keyName = "showWhenFull", name = "Show at full hitpoints",
		description = "Keep the hitpoints arc going when there is nothing to heal")
	public boolean showWhenFull = false;

	@ConfigItem(keyName = "showStats", name = "Show the stat restore timer",
		description = "An info box counting down to a boosted or drained stat's next point")
	public boolean showStats = false;

	@ConfigItem(keyName = "infoBoxes", name = "Use info boxes when the orbs are off",
		description = "With the status orbs switched off (F9) there is nothing to draw round")
	public boolean infoBoxes = true;

	/** RegenMeterOverlay's HITPOINTS_COLOR, brighter(0x9B0703): for healing and for an overheal wearing off. */
	static final int HITPOINTS_COLOUR = brighter(0x9B0703);

	/** RegenMeterOverlay's SPECIAL_COLOR, brighter(0x1E95B0). */
	static final int SPECIAL_COLOUR = brighter(0x1E95B0);

	/** RegenMeterOverlay.brighter: the colour's hue at full saturation and brightness. */
	static int brighter(int colour) {
		float[] hsv = new float[3];
		java.awt.Color.RGBtoHSB(colour >>> 16, (colour >> 8) & 0xFF, colour & 0xFF, hsv);
		return java.awt.Color.HSBtoRGB(hsv[0], 1.f, 1.f) & 0xFFFFFF;
	}

	final RegenClock hp = new RegenClock(false, NORMAL, RAPID);
	final RegenClock spec = new RegenClock(true, SPEC_PERIOD);
	final RegenClock boost = new RegenClock(false, NORMAL);
	final RegenClock restore = new RegenClock(false, NORMAL, RAPID);

	/**
	 * Whether a regen bracelet is worn, read each tick before step. A field rather than one of
	 * step's readings so RegenMeterTest's sessions, which never wear one, need not say so.
	 */
	boolean regenBracelet;

	/** The last tick's readings, which a change is measured against. */
	int tick;
	private boolean seen;
	private int[] level = new int[0];
	private int[] base = new int[0];
	private int specWas;
	private int rapidHealWas;
	private int rapidRestoreWas;

	/** When the last GameTick arrived, for the arc's movement between ticks. */
	long tickAt;

	final InfoBox hpBox = new InfoBox("Hitpoints regeneration").setLabel("HP");
	final InfoBox specBox = new InfoBox("Special attack regeneration").setLabel("Spec");
	final InfoBox statBox = new InfoBox("Stat restore").setLabel("Stats");

	protected void startUp() {
		this.forget();
	}

	protected void shutDown() {
		this.forget();
		this.arcs(-1, -1);
	}

	/** Back to knowing nothing about any of the four timers. */
	void forget() {
		this.hp.reset();
		this.spec.reset();
		this.boost.reset();
		this.restore.reset();
		this.seen = false;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		// Logging in starts every timer again, on a tick that is the server's to know.
		this.forget();
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		this.tickAt = System.nanoTime();
		if (!this.ctx.isLoggedIn()) {
			this.forget();
			return;
		}
		int skills = this.ctx.getSkillCount();
		int[] levelNow = new int[skills];
		int[] baseNow = new int[skills];
		for (int s = 0; s < skills; s++) {
			levelNow[s] = this.ctx.getSkillLevel(s);
			baseNow[s] = this.ctx.getBaseLevel(s);
		}
		this.regenBracelet = this.ctx.countWornObj(REGEN_BRACELET) > 0;
		this.step(event.count, levelNow, baseNow, this.ctx.getSpecialAttackEnergy(),
			this.ctx.getVarp(VARP_RAPID_HEAL), this.ctx.getVarp(VARP_RAPID_RESTORE));
		this.boxes();
		this.arcs();
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		// The boxes' seconds and the arcs' sweep, between the ticks that move the clocks.
		this.boxes();
		this.arcs();
	}

	/**
	 * One game tick's readings. Everything the meter knows comes through here, which is what lets
	 * RegenMeterTest play a session of ticks into it with no client.
	 */
	void step(int now, int[] levelNow, int[] baseNow, int specNow, int rapidHeal, int rapidRestore) {
		this.tick = now;
		if (!this.seen || levelNow.length != this.level.length) {
			this.level = levelNow;
			this.base = baseNow;
			this.specWas = specNow;
			this.rapidHealWas = rapidHeal;
			this.rapidRestoreWas = rapidRestore;
			this.seen = true;
			return;
		}
		// A Rapid Heal or Rapid Restore toggle restarts its timer - or, run out of prayer points,
		// leaves it where it was. Either way the phase is not known any more.
		if (rapidHeal != this.rapidHealWas) {
			this.hp.reset();
		}
		if (rapidRestore != this.rapidRestoreWas) {
			this.restore.reset();
		}
		boolean rapidHealOn = rapidHeal != 0;
		this.hitpoints(now, levelNow, baseNow, rapidHealOn);
		this.special(now, specNow);
		this.stats(now, levelNow, baseNow, rapidRestore != 0 ? RAPID : NORMAL);
		this.level = levelNow;
		this.base = baseNow;
		this.specWas = specNow;
		this.rapidHealWas = rapidHeal;
		this.rapidRestoreWas = rapidRestore;
	}

	private void hitpoints(int now, int[] levelNow, int[] baseNow, boolean rapidHealOn) {
		int was = this.level[SKILL_HITPOINTS];
		int is = levelNow[SKILL_HITPOINTS];
		int baseWas = this.base[SKILL_HITPOINTS];
		int baseIs = baseNow[SKILL_HITPOINTS];
		if (is != was || baseIs != baseWas) {
			if (baseIs == baseWas && naturalHitpoints(was, is, baseWas, rapidHealOn, this.regenBracelet)) {
				this.hp.observe(now, rapidHealOn ? RAPID : NORMAL);
			} else {
				this.hp.noise(now);
			}
		}
		this.hp.check(now, is != baseIs);
	}

	/** {@link #naturalHitpoints(int, int, int, boolean, boolean)} without a regen bracelet. */
	static boolean naturalHitpoints(int was, int is, int base, boolean rapidHealOn) {
		return naturalHitpoints(was, is, base, rapidHealOn, false);
	}

	/**
	 * Whether a change of hitpoints is one health_regen makes: up 1 below base (or 2, the cape's,
	 * when Rapid Heal is off), or down 1 above it. A regen bracelet doubles the heal: 2, or 4 with
	 * the cape. A heal stops at base, so a smaller step that lands exactly on base counts too.
	 * Only on a members world does the bracelet work, but 1 is always allowed, so a free world's
	 * beats still count.
	 */
	static boolean naturalHitpoints(int was, int is, int base, boolean rapidHealOn, boolean regenBracelet) {
		if (was < base) {
			int heal = is - was;
			if (heal < 1 || is > base) {
				return false;
			}
			int most = (rapidHealOn ? 1 : 2) * (regenBracelet ? 2 : 1);
			return heal == 1 || heal == 2 && most >= 2 || heal == most || heal < most && is == base;
		}
		if (was > base) {
			return is == was - 1;
		}
		return false;
	}

	private void special(int now, int specNow) {
		if (specNow >= SPEC_MAX) {
			// Full: specwep.rs2 clears the timer, so there is nothing to know until it leaves full.
			this.spec.reset();
			return;
		}
		if (specNow == this.specWas) {
			this.spec.check(now, true);
			return;
		}
		if (this.specWas >= SPEC_MAX && specNow < this.specWas) {
			// The special that took the bar off full is the tick set_sa_vars starts the timer.
			this.spec.start(now, SPEC_PERIOD);
		} else if (specNow == this.specWas + SPEC_STEP) {
			this.spec.observe(now, SPEC_PERIOD);
		} else {
			this.spec.noise(now);
		}
		this.spec.check(now, true);
	}

	private void stats(int now, int[] levelNow, int[] baseNow, int restorePeriod) {
		boolean boosted = false;
		boolean drained = false;
		boolean boostTick = false;
		boolean restoreTick = false;
		boolean boostNoise = false;
		boolean restoreNoise = false;
		for (int s = 0; s < levelNow.length && s < this.level.length; s++) {
			if (s == SKILL_HITPOINTS || s == SKILL_PRAYER) {
				continue;
			}
			int was = this.level[s];
			int is = levelNow[s];
			boosted |= is > baseNow[s];
			drained |= is < baseNow[s];
			if (was == is && this.base[s] == baseNow[s]) {
				continue;
			}
			if (this.base[s] == baseNow[s] && was > baseNow[s] && is == was - 1) {
				boostTick = true;
			} else if (this.base[s] == baseNow[s] && was < baseNow[s] && is == was + 1) {
				restoreTick = true;
			} else {
				boostNoise = true;
				restoreNoise = true;
			}
		}
		if (boostTick) {
			this.boost.observe(now, NORMAL);
		} else if (boostNoise) {
			this.boost.noise(now);
		}
		if (restoreTick) {
			this.restore.observe(now, restorePeriod);
		} else if (restoreNoise) {
			this.restore.noise(now);
		}
		this.boost.check(now, boosted);
		this.restore.check(now, drained);
	}

	// ------------------------------------------------------------------ what is shown

	/**
	 * How far round the hitpoints arc goes, 0 to 1, or -1 for no arc: not known yet, switched off,
	 * or full with "Show at full hitpoints" off. Above base it runs DOWN to the point lost.
	 */
	double hitpointsProgress(double within) {
		if (!this.showHitpoints || !this.seen) {
			return -1;
		}
		int is = this.level[SKILL_HITPOINTS];
		int base = this.base[SKILL_HITPOINTS];
		if (is == base && !this.showWhenFull) {
			return -1;
		}
		double part = fraction(this.hp, this.tick, within);
		if (part < 0) {
			return -1;
		}
		return is > base ? 1 - part : part;
	}

	/** The special attack arc, 0 to 1, or -1: not known, switched off, or the bar is full. */
	double specialProgress(double within) {
		if (!this.showSpecial || !this.seen || this.specWas >= SPEC_MAX) {
			return -1;
		}
		return fraction(this.spec, this.tick, within);
	}

	/** Ticks until the next point of hitpoints, or -1 when there is no arc to show it. */
	int hitpointsTicksLeft() {
		return this.hitpointsProgress(0) < 0 ? -1 : this.hp.until(this.tick);
	}

	int specialTicksLeft() {
		return this.specialProgress(0) < 0 ? -1 : this.spec.until(this.tick);
	}

	/** Ticks until the next boosted or drained stat moves, whichever is sooner, or -1 when neither is known. */
	int statTicksLeft() {
		if (!this.seen) {
			return -1;
		}
		boolean boosted = false;
		boolean drained = false;
		for (int s = 0; s < this.level.length; s++) {
			if (s != SKILL_HITPOINTS && s != SKILL_PRAYER) {
				boosted |= this.level[s] > this.base[s];
				drained |= this.level[s] < this.base[s];
			}
		}
		int best = -1;
		if (boosted && this.boost.known()) {
			best = this.boost.until(this.tick);
		}
		if (drained && this.restore.known()) {
			int left = this.restore.until(this.tick);
			best = best < 0 ? left : Math.min(best, left);
		}
		return best;
	}

	/** Since the last beat over the period, plus how far into this tick we are; -1 while unknown. */
	static double fraction(RegenClock clock, int tick, double within) {
		int since = clock.since(tick);
		if (since < 0) {
			return -1;
		}
		return Math.min(1.0, (since + Math.max(0, Math.min(1, within))) / clock.period());
	}

	/** How far between this tick and the next we are, 0 to 1, for an arc that moves smoothly. */
	private double within() {
		long gone = System.nanoTime() - this.tickAt;
		return gone <= 0 ? 0 : Math.min(1.0, gone / (double) TICK_NANOS);
	}

	/** This frame's arcs, handed to the client to draw with the orbs. */
	private void arcs() {
		if (this.ctx == null || !this.ctx.isLoggedIn()) {
			this.arcs(-1, -1);
			return;
		}
		double within = this.within();
		this.arcs(this.hitpointsProgress(within), this.specialProgress(within));
	}

	private void arcs(double hitpoints, double special) {
		if (this.ctx == null) {
			return;
		}
		this.ctx.setStatusOrbArc(PluginContext.ORB_HITPOINTS, hitpoints, HITPOINTS_COLOUR);
		this.ctx.setStatusOrbArc(PluginContext.ORB_SPECIAL, special, SPECIAL_COLOUR);
	}

	/** The info boxes, for whatever has no orb to be drawn on. */
	void boxes() {
		boolean orbs = this.ctx != null && this.ctx.getStatusOrb(PluginContext.ORB_HITPOINTS) != null;
		boolean fallback = this.infoBoxes && !orbs;
		this.box(this.hpBox, fallback ? this.hitpointsTicksLeft() : -1);
		this.box(this.specBox, fallback ? this.specialTicksLeft() : -1);
		this.box(this.statBox, this.showStats ? this.statTicksLeft() : -1);
	}

	private void box(InfoBox box, int ticks) {
		if (ticks < 0) {
			if (this.hasInfoBox(box)) {
				this.removeInfoBox(box);
			}
			return;
		}
		box.setText(seconds(ticks));
		if (!this.hasInfoBox(box)) {
			if (box == this.hpBox && this.ctx != null) {
				box.setIcon(this.ctx.getSkillIcon(SKILL_HITPOINTS));
			}
			this.addInfoBox(box);
		}
	}

	/** Ticks as whole seconds, rounded up, a tick being 0.6 of one: "36s". */
	static String seconds(int ticks) {
		return ((ticks * 3 + 4) / 5) + "s";
	}
}
