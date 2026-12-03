/*
 * Headless test for the status orbs and the Regeneration Meter (Orbs round).
 *
 * WHAT THIS GUARDS. Both are things that look right while being wrong:
 *
 *   AN ORB ON THE MAP. The minimap's hole is not a circle (see StatusOrbs), so an orb placed by
 *   arithmetic on a circle covers a sliver of map, or of the compass, and nobody notices until
 *   they cannot click the tile under it. Every orb pixel and a pixel of air round it is tested
 *   against the real mapback from the packed cache (DP_ENGINE).
 *
 *   A CLICK THAT WALKS. The orbs are display only. A click on one that falls through to the
 *   minimap's walk-here sends you to the ground behind it - so Client.handleMinimapInput is called
 *   on each orb's middle and must take the click.
 *
 *   A METER THAT GUESSES. An arc that fills at the right speed from the wrong tick is a tidy lie.
 *   So the clock is fed sessions of ticks - natural heals, a meal, a hit, a Rapid Heal press, a
 *   cape's two, an overheal, a special off a full bar - and must say "not known" until the
 *   changes prove the phase, and the right phase after. The periods and amounts it assumes are
 *   read back out of the content (DP_CONTENT) when it is there.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import jagex2.client.Client;
import jagex2.client.QolSettings;
import jagex2.client.StatusOrbs;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.PluginApi;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.PluginManager;
import jagex2.client.worldmap.MapOrb;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix8;
import jagex2.io.Jagfile;

public class OrbsTest {

	static int fails;
	static int skips;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String why) {
		System.out.println("  skip " + why);
		skips++;
	}

	public static void main(String[] args) throws Exception {
		System.out.println("1. where the orbs are");
		geometry();
		System.out.println();
		System.out.println("2. against the real minimap frame");
		mapback();
		System.out.println();
		System.out.println("3. what an orb shows");
		shows();
		System.out.println();
		System.out.println("4. the switch");
		settings();
		System.out.println();
		System.out.println("5. the clock");
		clock();
		System.out.println();
		System.out.println("6. hitpoints");
		hitpoints();
		System.out.println();
		System.out.println("7. special attack");
		special();
		System.out.println();
		System.out.println("8. the other stats");
		stats();
		System.out.println();
		System.out.println("9. the arc");
		arc();
		System.out.println();
		System.out.println("10. in a client: clicks, the switch, the info boxes");
		inAClient();
		System.out.println();
		System.out.println("11. against the content");
		content();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
	}

	// ------------------------------------------------------------------ 1

	static void geometry() {
		int r = StatusOrbs.RADIUS;
		for (int o = 0; o < StatusOrbs.COUNT; o++) {
			int x = StatusOrbs.CENTRE_X[o];
			int y = StatusOrbs.CENTRE_Y[o];
			check(x - r - 1 >= 0 && y - r - 1 >= 0 && x + r + 1 < MapOrb.PANEL_WIDE && y + r + 1 < MapOrb.PANEL_HIGH,
				StatusOrbs.NAMES[o] + " is inside the minimap panel, outline and all");
			int dx = x - MapOrb.CENTRE_X;
			int dy = y - MapOrb.CENTRE_Y;
			check(dx * dx + dy * dy > (r + MapOrb.RADIUS + 2) * (r + MapOrb.RADIUS + 2),
				StatusOrbs.NAMES[o] + " is clear of the world map button");
			check(StatusOrbs.orbAt(x, y) == o, StatusOrbs.NAMES[o] + "'s middle is " + StatusOrbs.NAMES[o]);
			for (int p = o + 1; p < StatusOrbs.COUNT; p++) {
				int ex = x - StatusOrbs.CENTRE_X[p];
				int ey = y - StatusOrbs.CENTRE_Y[p];
				check(ex * ex + ey * ey > (2 * r + 2) * (2 * r + 2),
					StatusOrbs.NAMES[o] + " and " + StatusOrbs.NAMES[p] + " do not touch");
			}
		}
		check(StatusOrbs.CENTRE_Y[0] < StatusOrbs.CENTRE_Y[1] && StatusOrbs.CENTRE_Y[1] < StatusOrbs.CENTRE_Y[2]
			&& StatusOrbs.CENTRE_Y[2] < StatusOrbs.CENTRE_Y[3], "Old School's order down the frame: Hitpoints, Prayer, Run, Special");
		check(StatusOrbs.orbAt(98, 80) == -1, "the middle of the map is no orb");
		check(StatusOrbs.orbAt(MapOrb.CENTRE_X, MapOrb.CENTRE_Y) == -1, "the world map button is no orb");
		check(StatusOrbs.orbAt(16, 16) == -1, "the compass is no orb");
		check(StatusOrbs.orbAt(StatusOrbs.CENTRE_X[0] + StatusOrbs.RADIUS + 1, StatusOrbs.CENTRE_Y[0]) == -1,
			"a pixel past an orb's edge is not the orb");
	}

	// ------------------------------------------------------------------ 2

	static void mapback() throws Exception {
		File media = new File(System.getProperty("dp.engine", ""), "data/pack/client/media");
		if (!media.isFile()) {
			skip("no packed cache at " + media + " (DP_ENGINE), so the real frame is not checked");
			return;
		}
		Jagfile jag = new Jagfile(Files.readAllBytes(media.toPath()));
		Pix8 back = new Pix8(jag.read("mapback.dat", null), jag.read("index.dat", null), 0);
		check(back.wi == MapOrb.PANEL_WIDE && back.hi == MapOrb.PANEL_HIGH, "the mapback is the panel, 172x156");
		int r = StatusOrbs.RADIUS;
		for (int o = 0; o < StatusOrbs.COUNT; o++) {
			int map = 0;
			int compass = 0;
			for (int dy = -r - 1; dy <= r + 1; dy++) {
				for (int dx = -r - 1; dx <= r + 1; dx++) {
					if (dx * dx + dy * dy > (r + 1) * (r + 1)) {
						continue;
					}
					int x = StatusOrbs.CENTRE_X[o] + dx;
					int y = StatusOrbs.CENTRE_Y[o] + dy;
					if (back.pixels[y * back.wi + x] == 0) {
						// The hole: the compass's below 34 by 34 at the top-left, the map's elsewhere.
						if (x <= 34 && y <= 34) {
							compass++;
						} else {
							map++;
						}
					}
				}
			}
			check(map == 0, StatusOrbs.NAMES[o] + " covers none of the round map, with a pixel to spare (" + map + ")");
			check(compass == 0, StatusOrbs.NAMES[o] + " covers none of the compass (" + compass + ")");
		}
	}

	// ------------------------------------------------------------------ 3

	static void shows() {
		check(StatusOrbs.textColour(99, 99) == 0x00FF00, "full is green");
		check(StatusOrbs.textColour(110, 99) == 0x00FF00, "boosted past full stays green");
		check(StatusOrbs.textColour(0, 99) == 0xFF0000, "empty is red");
		int half = StatusOrbs.textColour(50, 100);
		check((half >> 16 & 0xFF) > 0xE0 && (half >> 8 & 0xFF) > 0xE0 && (half & 0xFF) == 0, "half is yellow: " + Integer.toHexString(half));
		int quarter = StatusOrbs.textColour(25, 100);
		int threeQ = StatusOrbs.textColour(75, 100);
		check((quarter >> 16 & 0xFF) == 0xFF && (quarter >> 8 & 0xFF) < 0xA0, "a quarter is towards red: " + Integer.toHexString(quarter));
		check((threeQ >> 8 & 0xFF) == 0xFF && (threeQ >> 16 & 0xFF) < 0xA0, "three quarters is towards green: " + Integer.toHexString(threeQ));
		int rows = StatusOrbs.WELL * 2 + 1;
		check(StatusOrbs.filledRows(0, 99) == 0 && StatusOrbs.filledRows(99, 99) == rows
			&& StatusOrbs.filledRows(150, 99) == rows, "the well is empty at 0 and full at full and above");
		check(StatusOrbs.filledRows(1, 99) == 1, "one point still shows a line of colour");
		check(StatusOrbs.filledRows(50, 100) > rows / 2 - 1 && StatusOrbs.filledRows(50, 100) <= rows / 2 + 1,
			"half fills half the well: " + StatusOrbs.filledRows(50, 100));
		check(StatusOrbs.fillColour(StatusOrbs.RUN, false) != StatusOrbs.fillColour(StatusOrbs.RUN, true),
			"run's orb is dimmer walking than running");
		check(StatusOrbs.fillColour(StatusOrbs.PRAYER, true) != StatusOrbs.fillColour(StatusOrbs.SPECIAL, true),
			"prayer and special attack fill with different colours");
		check(StatusOrbs.VARP_SA_ENERGY == 300, "special attack is varp 300 (content's sa_energy)");
		check(StatusOrbs.SKILL_HITPOINTS == 3 && StatusOrbs.SKILL_PRAYER == 5, "hitpoints is skill 3, prayer 5");
	}

	// ------------------------------------------------------------------ 4

	static void settings() {
		check(QolSettings.STATUS_ORBS < QolSettings.PANEL_COUNT, "the switch is listed in the F9 panel");
		check(QolSettings.label(QolSettings.STATUS_ORBS).equals("Status orbs on the minimap"),
			"its row reads \"" + QolSettings.label(QolSettings.STATUS_ORBS) + "\"");
		check(QolSettings.on(QolSettings.STATUS_ORBS), "and the orbs are on by default");
		check(QolSettings.LOGIN_MUSIC == QolSettings.COUNT - 1 && QolSettings.PANEL_COUNT == QolSettings.LOGIN_MUSIC,
			"the login music is still the one switch the panel leaves to the title screen");
		check(QolSettings.PANEL_COUNT + 2 <= 20, "the F9 panel still fits its twenty rows");
	}

	// ------------------------------------------------------------------ 5

	static void clock() {
		RegenClock c = new RegenClock(false, 100, 50);
		check(!c.known() && c.since(5) == -1 && c.until(5) == -1, "a new clock knows nothing");
		c.observe(1000, 100);
		check(!c.known(), "one change is not proof");
		c.observe(1100, 100);
		check(c.known() && c.period() == 100 && c.anchor() == 1100, "two a period apart are");
		check(c.since(1160) == 60 && c.until(1160) == 40, "and it counts from the second: 60 since, 40 to go");
		c.observe(1201, 100);
		check(c.anchor() == 1201, "a beat a tick late (packets batch) is the beat");
		c.observe(1240, 100);
		check(c.known() && c.anchor() == 1201, "a change off the beat does not move a known clock");
		c.reset();
		check(!c.known(), "reset forgets");
		// A lock already forgets the changes it was learned from, so what a reset must forget is a
		// half-learned one: a heal seen, then Rapid Heal pressed, then a heal a period later.
		RegenClock half = new RegenClock(false, 100, 50);
		half.observe(1300, 100);
		half.reset();
		half.observe(1400, 100);
		check(!half.known(), "and the changes before a reset do not count after it");

		c.observe(2000, 100);
		c.observe(2300, 100);
		check(c.known() && c.period() == 100, "three whole periods apart is still the period");
		c.reset();
		c.observe(2000, 100);
		c.observe(2037, 100);
		check(!c.known(), "two changes 37 ticks apart are not a timer");
		c.observe(2137, 100);
		check(c.known() && c.anchor() == 2137, "the change after the odd one is matched with the one it fits");

		c.reset();
		c.observe(3000, 100);
		c.observe(3050, 100);
		check(!c.known(), "the unexpected period on two changes is not enough");
		c.observe(3100, 100);
		check(c.known() && c.period() == 100 && c.anchor() == 3100, "3000 and 3100 fit the expected 100 first");
		// Rapid Heal run dry: the varp says 100, the timer still says 50.
		c.observe(3150, 100);
		check(c.period() == 100, "one change on the half beat is not enough to halve it");
		c.observe(3200, 100);
		c.observe(3250, 100);
		check(c.known() && c.period() == 50 && c.anchor() == 3250,
			"a second is: heals every 50 with the varp saying 100 (prayer run dry leaves the timer at 50)");
		c.check(3301, true);
		check(!c.known(), "and if the 50s stop, the next quiet half beat drops it to be learned again");

		c.reset();
		c.observe(4000, 100);
		c.observe(4100, 100);
		for (int t = 4101; t < 4200; t++) {
			c.check(t, true);
		}
		check(c.known(), "quiet between beats is fine");
		c.check(4201, true);
		check(!c.known(), "a beat that passes with the stat off its base and untouched drops the lock");
		c.observe(4000, 100);
		c.observe(4100, 100);
		c.noise(4200);
		c.check(4201, true);
		check(c.known(), "a beat hidden under a hit says nothing");
		c.check(4301, false);
		check(c.known(), "and at its base the stat has nothing to show, so nothing is proved");

		RegenClock spec = new RegenClock(true, 50);
		spec.observe(500, 50);
		check(spec.known() && spec.anchor() == 500, "a clock that needs no pair takes the first change");
		spec.reset();
		spec.start(600, 50);
		check(spec.known() && spec.until(610) == 40, "a start is the timer starting, not a guess");
		check(RegenClock.whole(199, 100) && RegenClock.whole(201, 100) && !RegenClock.whole(202, 100),
			"a beat may be a tick off, not two");
	}

	// ------------------------------------------------------------------ 6

	static final int SKILLS = 25;

	static int[] levels(int hp, int hpBase) {
		int[] l = new int[SKILLS];
		java.util.Arrays.fill(l, 50);
		l[RegenMeterPlugin.SKILL_HITPOINTS] = hp;
		return l;
	}

	static int[] bases(int hpBase) {
		int[] b = new int[SKILLS];
		java.util.Arrays.fill(b, 50);
		b[RegenMeterPlugin.SKILL_HITPOINTS] = hpBase;
		return b;
	}

	/** A meter with nothing behind it - the step() half needs no client. */
	static RegenMeterPlugin meter() {
		RegenMeterPlugin m = new RegenMeterPlugin();
		m.forget();
		return m;
	}

	/** `ticks` ticks of nothing happening, from `from`; returns the tick after. */
	static int idle(RegenMeterPlugin m, int from, int ticks, int hp, int base, int spec, int heal) {
		for (int i = 0; i < ticks; i++) {
			m.step(from + i, levels(hp, base), bases(base), spec, heal, 0);
		}
		return from + ticks;
	}

	static void hitpoints() {
		RegenMeterPlugin m = meter();
		int t = idle(m, 1000, 30, 40, 99, 1000, 0);
		check(m.hitpointsProgress(0) == -1, "after login, before any heal: no arc");
		t = idle(m, t, 70, 40, 99, 1000, 0);
		m.step(t, levels(41, 99), bases(99), 1000, 0, 0);
		check(m.hitpointsProgress(0) == -1, "one heal: still no arc - a cabbage heals one too");
		t = idle(m, t + 1, 99, 41, 99, 1000, 0);
		m.step(t, levels(42, 99), bases(99), 1000, 0, 0);
		int beat = t;
		check(m.hitpointsProgress(0) == 0, "the second, 100 ticks on: the arc starts from empty");
		t = idle(m, t + 1, 25, 42, 99, 1000, 0);
		double p = m.hitpointsProgress(0);
		check(Math.abs(p - 25 / 100.0) < 1e-9, "25 ticks later it is a quarter round: " + p);
		check(m.hitpointsTicksLeft() == 75, "75 ticks to go: " + m.hitpointsTicksLeft());
		check(RegenMeterPlugin.seconds(75).equals("45s"), "75 ticks is 45s: " + RegenMeterPlugin.seconds(75));

		// A hit: noise, not a beat, and the arc goes on.
		m.step(t, levels(30, 99), bases(99), 1000, 0, 0);
		t = idle(m, t + 1, beat + 100 - t - 1, 30, 99, 1000, 0);
		m.step(t, levels(31, 99), bases(99), 1000, 0, 0);
		check(m.hitpointsProgress(0) == 0 && m.hp.anchor() == t, "a hit between beats leaves the beat where it was");

		// Rapid Heal pressed: the timer restarts on a tick the client cannot see.
		t = idle(m, t + 1, 10, 31, 99, 1000, 0);
		m.step(t, levels(31, 99), bases(99), 1000, 1, 0);
		check(m.hitpointsProgress(0) == -1, "Rapid Heal on: the phase is gone");
		t = idle(m, t + 1, 20, 31, 99, 1000, 1);
		m.step(t, levels(32, 99), bases(99), 1000, 1, 0);
		t = idle(m, t + 1, 49, 32, 99, 1000, 1);
		m.step(t, levels(33, 99), bases(99), 1000, 1, 0);
		check(m.hp.known() && m.hp.period() == 50, "two heals 50 apart with Rapid Heal on: learned, at 50");
		t = idle(m, t + 1, 10, 33, 99, 1000, 1);
		check(Math.abs(m.hitpointsProgress(0) - 10 / 50.0) < 1e-9, "and the arc runs twice as fast");

		// Full: no arc unless asked for.
		m.step(t, levels(99, 99), bases(99), 1000, 1, 0);
		check(m.hitpointsProgress(0) == -1, "at full hitpoints there is no arc");
		m.showWhenFull = true;
		check(m.hitpointsProgress(0) >= 0, "unless \"Show at full hitpoints\" is on");
		m.showWhenFull = false;
		m.showHitpoints = false;
		m.step(t + 1, levels(80, 99), bases(99), 1000, 1, 0);
		check(m.hitpointsProgress(0) == -1, "switched off, no arc");
		m.showHitpoints = true;

		// The cape: two at a time without Rapid Heal.
		RegenMeterPlugin cape = meter();
		t = idle(cape, 1000, 5, 40, 99, 1000, 0);
		cape.step(t, levels(42, 99), bases(99), 1000, 0, 0);
		t = idle(cape, t + 1, 99, 42, 99, 1000, 0);
		cape.step(t, levels(44, 99), bases(99), 1000, 0, 0);
		check(cape.hp.known(), "a Hitpoints cape's two a beat are beats");
		check(!RegenMeterPlugin.naturalHitpoints(40, 42, 99, true), "but two with Rapid Heal on is not health_regen");
		check(RegenMeterPlugin.naturalHitpoints(98, 99, 99, false) && !RegenMeterPlugin.naturalHitpoints(98, 100, 99, false),
			"a heal stops at base");

		// Above base: the drain.
		RegenMeterPlugin brew = meter();
		t = idle(brew, 1000, 5, 110, 99, 1000, 0);
		brew.step(t, levels(109, 99), bases(99), 1000, 0, 0);
		t = idle(brew, t + 1, 99, 109, 99, 1000, 0);
		brew.step(t, levels(108, 99), bases(99), 1000, 0, 0);
		t = idle(brew, t + 1, 30, 108, 99, 1000, 0);
		double down = brew.hitpointsProgress(0);
		check(brew.hp.known() && Math.abs(down - 0.7) < 1e-9, "over base the arc runs DOWN to the point lost: " + down);

		// A level: base and level both up one is not a heal.
		RegenMeterPlugin lvl = meter();
		t = idle(lvl, 1000, 5, 40, 98, 1000, 0);
		int[] up = levels(41, 99);
		lvl.step(t, up, bases(99), 1000, 0, 0);
		t = idle(lvl, t + 1, 99, 41, 99, 1000, 0);
		lvl.step(t, levels(42, 99), bases(99), 1000, 0, 0);
		check(!lvl.hp.known(), "a hitpoints level gained is not counted as a heal");

		// Lunar Dream's own heal every 50 cannot move a known beat.
		RegenMeterPlugin dream = meter();
		t = idle(dream, 1000, 5, 40, 99, 1000, 0);
		dream.step(t, levels(41, 99), bases(99), 1000, 0, 0);
		int first = t;
		t = idle(dream, t + 1, 99, 41, 99, 1000, 0);
		dream.step(t, levels(42, 99), bases(99), 1000, 0, 0);
		int hp = 42;
		for (int i = 1; i <= 6; i++) {
			// a dream heal 25 ticks after each beat and 75 after (50 apart), plus the beat itself
			t = idle(dream, t + 1, 24, hp, 99, 1000, 0);
			dream.step(t, levels(++hp, 99), bases(99), 1000, 0, 0);
			t = idle(dream, t + 1, 49, hp, 99, 1000, 0);
			dream.step(t, levels(++hp, 99), bases(99), 1000, 0, 0);
			t = idle(dream, t + 1, 24, hp, 99, 1000, 0);
			dream.step(t, levels(++hp, 99), bases(99), 1000, 0, 0);
		}
		check(dream.hp.known() && (dream.hp.anchor() - first) % 100 == 0,
			"Lunar Dream's heals between the beats leave the beat where it is");
	}

	// ------------------------------------------------------------------ 7

	static void special() {
		RegenMeterPlugin m = meter();
		int t = idle(m, 1000, 10, 99, 99, 1000, 0);
		check(m.specialProgress(0) == -1, "a full bar: no arc, the timer is not running");
		m.step(t, levels(99, 99), bases(99), 750, 0, 0);
		check(m.spec.known() && m.specialProgress(0) == 0, "a special off a full bar starts the timer that tick");
		int start = t;
		t = idle(m, t + 1, 20, 99, 99, 750, 0);
		check(Math.abs(m.specialProgress(0) - 20 / 50.0) < 1e-9 && m.specialTicksLeft() == 30,
			"20 ticks on: 40% round, 30 to go");
		m.step(t, levels(99, 99), bases(99), 500, 0, 0);
		check(m.spec.known() && m.spec.anchor() == start, "a second special below full does not restart it");
		t = idle(m, t + 1, start + 50 - t - 1, 99, 99, 500, 0);
		m.step(t, levels(99, 99), bases(99), 600, 0, 0);
		check(m.spec.anchor() == t && t == start + 50, "the tenth back on the beat");
		t = idle(m, t + 1, 49, 99, 99, 600, 0);
		m.step(t, levels(99, 99), bases(99), 700, 0, 0);
		t = idle(m, t + 1, 49, 99, 99, 700, 0);
		m.step(t, levels(99, 99), bases(99), 1000, 0, 0);
		check(!m.spec.known() && m.specialProgress(0) == -1, "full again (a reset): no timer, no arc");

		RegenMeterPlugin login = meter();
		t = idle(login, 1000, 10, 99, 99, 300, 0);
		check(login.specialProgress(0) == -1, "logged in below full: the server's start was its own tick, so unknown");
		login.step(t, levels(99, 99), bases(99), 400, 0, 0);
		check(login.spec.known() && login.specialProgress(0) == 0, "the first tenth back is the beat");
		t = idle(login, t + 1, 52, 99, 99, 400, 0);
		check(!login.spec.known(), "a beat that never came (nothing else touched the bar) drops it");
		login.showSpecial = false;
		check(login.specialProgress(0) == -1, "switched off, no arc");
	}

	// ------------------------------------------------------------------ 8

	static void stats() {
		RegenMeterPlugin m = meter();
		int[] base = bases(99);
		int[] lv = levels(99, 99);
		lv[0] = 60; // attack boosted over 50
		m.step(1000, lv.clone(), base, 1000, 0, 0);
		lv[0] = 59;
		m.step(1001, lv.clone(), base, 1000, 0, 0);
		int t = 1002;
		for (; t < 1101; t++) {
			m.step(t, lv.clone(), base, 1000, 0, 0);
		}
		lv[0] = 58;
		m.step(t, lv.clone(), base, 1000, 0, 0);
		check(m.boost.known() && m.statTicksLeft() == 100, "a boost wearing off a point a minute is learned: " + m.statTicksLeft());
		m.step(t + 1, lv.clone(), base, 1000, 0, 1);
		check(m.boost.known(), "Rapid Restore restarts stat_regen, not the boost timer");
		lv[0] = 50;
		m.step(t + 2, lv.clone(), base, 1000, 0, 1);
		check(m.statTicksLeft() == -1, "nothing boosted or drained: nothing to count");
	}

	// ------------------------------------------------------------------ 9

	static void arc() {
		check(Math.abs(RegenMeterPlugin.around(0, -10)) < 1e-9, "twelve o'clock is the start");
		check(Math.abs(RegenMeterPlugin.around(10, 0) - 0.25) < 1e-9, "three o'clock a quarter round (clockwise)");
		check(Math.abs(RegenMeterPlugin.around(0, 10) - 0.5) < 1e-9, "six o'clock half");
		check(Math.abs(RegenMeterPlugin.around(-10, 0) - 0.75) < 1e-9, "nine o'clock three quarters");
		check(Math.abs(StatusOrbs.RADIUS - RegenMeterPlugin.RIM_IN - StatusOrbs.RIM_INNER) < 1e-9,
			"the arc starts where the orb's rim does, never on the number");
	}

	// ------------------------------------------------------------------ 10

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		java.lang.reflect.Method input = Client.class.getMethod("handleMinimapInput");
		int mapX = 545;
		for (int o = 0; o < StatusOrbs.COUNT; o++) {
			for (int button = 1; button <= 2; button++) {
				client.mouseClickButton = button;
				client.mouseClickX = mapX + StatusOrbs.CENTRE_X[o];
				client.mouseClickY = 4 + StatusOrbs.CENTRE_Y[o];
				String threw = null;
				try {
					input.invoke(client);
				} catch (java.lang.reflect.InvocationTargetException e) {
					threw = String.valueOf(e.getCause());
				}
				check(threw == null && client.mouseClickButton == 0,
					(button == 1 ? "a click" : "a right-click") + " on " + StatusOrbs.NAMES[o]
						+ " is taken, not walked" + (threw == null ? "" : " (it reached the walk code: " + threw + ")"));
			}
		}
		client.mouseClickButton = 1;
		client.mouseClickX = mapX + 4;
		client.mouseClickY = 4 + 150;
		input.invoke(client);
		check(client.mouseClickButton == 1, "a click on the frame beside them is left alone");

		// Drawn: each orb's middle is painted, and nothing is with the switch off.
		java.lang.reflect.Method draw = Client.class.getDeclaredMethod("drawStatusOrbs");
		draw.setAccessible(true);
		int[] px = new int[MapOrb.PANEL_WIDE * MapOrb.PANEL_HIGH];
		jagex2.graphics.Pix2D.bind(MapOrb.PANEL_WIDE, MapOrb.PANEL_HIGH, px);
		client.skillLevel[3] = 40;
		client.skillBaseLevel[3] = 99;
		client.skillLevel[5] = 70;
		client.skillBaseLevel[5] = 70;
		client.runenergy = 100;
		client.varps[StatusOrbs.VARP_SA_ENERGY] = 0;
		draw.invoke(client);
		int painted = 0;
		for (int o = 0; o < StatusOrbs.COUNT; o++) {
			if (px[StatusOrbs.CENTRE_Y[o] * MapOrb.PANEL_WIDE + StatusOrbs.CENTRE_X[o]] != 0) {
				painted++;
			}
		}
		check(painted == StatusOrbs.COUNT, "drawStatusOrbs paints all four (" + painted + ")");
		check(px[(StatusOrbs.CENTRE_Y[0] - 6) * MapOrb.PANEL_WIDE + StatusOrbs.CENTRE_X[0]] == 0x15120E,
			"hitpoints at 40 of 99 leave the top of its well empty");
		check(px[(StatusOrbs.CENTRE_Y[1] - 6) * MapOrb.PANEL_WIDE + StatusOrbs.CENTRE_X[1]] != 0x15120E,
			"prayer at 70 of 70 fills its well to the top");
		check(px[(StatusOrbs.CENTRE_Y[2] - 6) * MapOrb.PANEL_WIDE + StatusOrbs.CENTRE_X[2]] != 0x15120E,
			"run energy at 100 fills its well to the top");
		check(px[(StatusOrbs.CENTRE_Y[3] - 6) * MapOrb.PANEL_WIDE + StatusOrbs.CENTRE_X[3]] == 0x15120E
			&& px[(StatusOrbs.CENTRE_Y[3] + 6) * MapOrb.PANEL_WIDE + StatusOrbs.CENTRE_X[3]] == 0x15120E,
			"special attack at 0 (varp 300) leaves its well empty");
		java.util.Arrays.fill(px, 0);
		QolSettings.toggle(QolSettings.STATUS_ORBS);
		try {
			draw.invoke(client);
		} finally {
			QolSettings.toggle(QolSettings.STATUS_ORBS);
		}
		int left = 0;
		for (int i = 0; i < px.length; i++) {
			if (px[i] != 0) {
				left++;
			}
		}
		check(left == 0, "and nothing at all with the switch off (" + left + " pixels)");
		String source = read(new File(System.getProperty("dp.root", "."), "src/main/java/jagex2/client/Client.java"));
		int minimap = source.indexOf("public void drawMinimap() {");
		int hidden = source.indexOf("this.drawStatusOrbs();", minimap);
		int hiddenEnd = source.indexOf("return;", minimap);
		int shown = source.indexOf("this.drawStatusOrbs();", hiddenEnd);
		int layer = source.indexOf("jagex2.client.plugin.Overlay.LAYER_MINIMAP", minimap);
		check(minimap > 0 && hidden > minimap && hidden < hiddenEnd,
			"drawMinimap draws the orbs with the map blacked out too");
		check(shown > hiddenEnd && shown < layer,
			"and with the map shown, before the plugins' minimap layer, so the meter's arcs go over them");

		PluginManager manager = new PluginManager(client, null, null, null);
		client.plugins = manager;
		manager.reload();
		java.lang.reflect.Field f = PluginManager.class.getDeclaredField("ctx");
		f.setAccessible(true);
		PluginContext ctx = (PluginContext) f.get(manager);
		int[] orb = ctx.getStatusOrb(PluginContext.ORB_SPECIAL);
		check(orb != null && orb[0] == StatusOrbs.CENTRE_X[3] && orb[1] == StatusOrbs.CENTRE_Y[3] && orb[2] == StatusOrbs.RADIUS,
			"ctx.getStatusOrb says where the special attack orb is");
		check(ctx.getStatusOrb(-1) == null && ctx.getStatusOrb(4) == null, "and nothing for an orb that is not one");
		client.varps[StatusOrbs.VARP_SA_ENERGY] = 730;
		check(ctx.getSpecialAttackEnergy() == 730, "ctx.getSpecialAttackEnergy reads varp 300");

		RegenMeterPlugin meter = null;
		PluginManager.Entry entry = null;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("regen-meter")) {
				entry = e;
				java.lang.reflect.Field pf = PluginManager.Entry.class.getDeclaredField("plugin");
				pf.setAccessible(true);
				meter = (RegenMeterPlugin) pf.get(e);
			}
		}
		check(meter != null, "the Regeneration Meter is a built-in plugin");
		if (meter == null) {
			return;
		}
		PluginDescriptor d = RegenMeterPlugin.class.getAnnotation(PluginDescriptor.class);
		check(d.enabledByDefault() && meter.isRunning(), "on by default, as the owner asked for it");
		check(PluginApi.supports(d.apiLevel()) && d.apiLevel() >= 20, "at an API level this client has: " + d.apiLevel());
		String words = (d.name() + " " + d.description()).toLowerCase();
		for (java.lang.reflect.Field cf : RegenMeterPlugin.class.getFields()) {
			jagex2.client.plugin.ConfigItem item = cf.getAnnotation(jagex2.client.plugin.ConfigItem.class);
			if (item != null) {
				words += " " + item.name().toLowerCase() + " " + item.description().toLowerCase();
			}
		}
		check(!words.matches(".*\\b(bot|bots|sim|sims|ai|automat\\w*)\\b.*"), "its words say nothing about bots or automation");

		// The fallback: orbs off, the boxes come; orbs on, they go.
		meter.forget();
		int t = 1000;
		meter.step(t, levels(40, 99), bases(99), 1000, 0, 0);
		meter.step(t + 1, levels(41, 99), bases(99), 1000, 0, 0);
		for (t = t + 2; t < 1101; t++) {
			meter.step(t, levels(41, 99), bases(99), 1000, 0, 0);
		}
		meter.step(t, levels(42, 99), bases(99), 1000, 0, 0);
		meter.step(t + 1, levels(42, 99), bases(99), 600, 0, 0);
		meter.boxes();
		check(!hasBox(meter, meter.hpBox) && !hasBox(meter, meter.specBox), "with the orbs on, the arcs are on them and there are no boxes");
		QolSettings.toggle(QolSettings.STATUS_ORBS);
		try {
			check(ctx.getStatusOrb(PluginContext.ORB_HITPOINTS) == null, "with the orbs off, ctx.getStatusOrb says so");
			meter.boxes();
			check(hasBox(meter, meter.hpBox) && meter.hpBox.getText().equals("60s"),
				"and the hitpoints box takes over: " + meter.hpBox.getText());
			check(hasBox(meter, meter.specBox) && meter.specBox.getText().equals("30s"),
				"and the special attack box: " + meter.specBox.getText());
			meter.infoBoxes = false;
			meter.boxes();
			check(!hasBox(meter, meter.hpBox) && !hasBox(meter, meter.specBox), "unless the boxes are switched off too");
			meter.infoBoxes = true;
			client.mouseClickButton = 1;
			client.mouseClickX = mapX + StatusOrbs.CENTRE_X[0];
			client.mouseClickY = 4 + StatusOrbs.CENTRE_Y[0];
			input.invoke(client);
			check(client.mouseClickButton == 1, "and a switched-off orb takes no clicks");
		} finally {
			QolSettings.toggle(QolSettings.STATUS_ORBS);
		}
		check(!hasBox(meter, meter.statBox), "the stat box is off unless asked for");
	}

	static boolean hasBox(RegenMeterPlugin meter, InfoBox box) {
		try {
			java.lang.reflect.Method m = jagex2.client.plugin.Plugin.class.getDeclaredMethod("hasInfoBox", InfoBox.class);
			m.setAccessible(true);
			return ((Boolean) m.invoke(meter, box)).booleanValue();
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	// ------------------------------------------------------------------ 11

	static void content() throws Exception {
		File content = new File(System.getProperty("dp.content", ""));
		File varps = new File(content, "pack/varp.pack");
		if (!varps.isFile()) {
			skip("no content at " + content + " (DP_CONTENT), so the ids and timings are not checked against it");
			return;
		}
		String pack = read(varps);
		check(pack.contains("\n" + StatusOrbs.VARP_SA_ENERGY + "=sa_energy\n"),
			"varp " + StatusOrbs.VARP_SA_ENERGY + " is sa_energy in pack/varp.pack");
		check(pack.contains("\n" + StatusOrbs.VARP_OPTION_RUN + "=option_run\n"),
			"varp " + StatusOrbs.VARP_OPTION_RUN + " is option_run");
		check(pack.contains("\n" + RegenMeterPlugin.VARP_RAPID_RESTORE + "=prayer6\n")
			&& pack.contains("\n" + RegenMeterPlugin.VARP_RAPID_HEAL + "=prayer7\n"),
			"varps " + RegenMeterPlugin.VARP_RAPID_RESTORE + " and " + RegenMeterPlugin.VARP_RAPID_HEAL
				+ " are prayer6 (Rapid Restore) and prayer7 (Rapid Heal)");
		String all = read(new File(content, "scripts/_unpack/377/all.varp"));
		for (String name : new String[] { "sa_energy", "option_run", "prayer6", "prayer7" }) {
			int at = all.indexOf("[" + name + "]");
			int end = at < 0 ? -1 : all.indexOf("\n[", at + 1);
			check(at >= 0 && all.substring(at, end < 0 ? all.length() : end).contains("transmit=yes"),
				name + " is transmit=yes, so the client is sent it");
		}
		int poison = all.indexOf("[poison]");
		int poisonEnd = all.indexOf("\n[", poison + 1);
		check(poison >= 0 && !all.substring(poison, poisonEnd).contains("transmit=yes"),
			"poison is NOT sent to the client, which is why the hitpoints orb never turns green");
		String stat = read(new File(content, "scripts/player/scripts/stat.rs2"));
		check(stat.contains("[timer,health_regen]") && stat.contains("stat_heal(hitpoints, 1, 0);")
			&& stat.contains("stat_heal(hitpoints, 2, 0);") && stat.contains("stat_sub(hitpoints, 1, 0);"),
			"health_regen heals 1, 2 with the cape, and drains 1 over base");
		String login = read(new File(content, "scripts/login_logout/scripts/login.rs2"));
		check(login.contains("settimer(health_regen, 100);") && login.contains("settimer(stat_regen, 100);")
			&& login.contains("settimer(stat_boost_restore, 100);"), "the three stat timers start at login, 100 ticks");
		String heal = read(new File(content, "scripts/skill_prayer/scripts/prayers/rapidheal.rs2"));
		check(heal.contains("settimer(health_regen, 50);") && heal.contains("settimer(health_regen, 100);"),
			"Rapid Heal restarts health_regen at 50, and off again at 100");
		String restore = read(new File(content, "scripts/skill_prayer/scripts/prayers/rapidrestore.rs2"));
		check(restore.contains("settimer(stat_regen, 50);") && restore.contains("%prayer6"),
			"Rapid Restore (prayer6) restarts stat_regen at 50");
		String constants = read(new File(content, "scripts/skill_combat/configs/combat.constant"));
		check(constants.contains("^sa_regen_interval = " + RegenMeterPlugin.SPEC_PERIOD)
			&& constants.contains("^sa_regen_amount = " + RegenMeterPlugin.SPEC_STEP)
			&& constants.contains("^sa_max_energy = " + RegenMeterPlugin.SPEC_MAX),
			"the special attack bar: 100 every 50 ticks, up to 1000");
		String spec = read(new File(content, "scripts/skill_combat/scripts/player/specwep.rs2"));
		int set = spec.indexOf("[proc,set_sa_vars]");
		check(set >= 0 && spec.indexOf("if (%sa_energy = ^sa_max_energy) {", set) > set
			&& spec.indexOf("settimer(sa_regen", set) > set,
			"a special off a full bar is where the timer starts (set_sa_vars)");
	}

	static String read(File f) throws Exception {
		return f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n") : "";
	}
}
