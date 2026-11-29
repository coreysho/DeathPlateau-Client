/*
 * Headless test for the XP tracker, RuneLite's XP Tracker ported.
 *
 * WHAT THIS GUARDS. Every number the page shows is a rate, an estimate or a countdown, and none of
 * them can be checked against anything by the person reading it - that is what they are for. A
 * clock that keeps running while paused reads as a slow session; an action counted per drop of a
 * grouped gain reads as a busy one; an average over the wrong window turns "2 actions left" into
 * 20; a login sync read as a gain puts a whole account's experience in the first box. Each of
 * those is a page of plausible numbers.
 *
 * So the sums are in XpTracker, which has no client under it, and the first half of this drives
 * it with experience changes and a clock the test owns - an hour of training in a millisecond,
 * with every figure worked out by hand beside it. The second half starts the plugin through the
 * real PluginManager on a real Client and feeds it stat packets the way the client does, to check
 * the parts a sum cannot: which packets are gains, whose trackers these are, what the page and its
 * right-click menus and the canvas actually say.
 *
 * Constructing a Client needs a display (it extends Applet). Without one the second half says it
 * skipped; the runner provides a virtual display where it can.
 */
package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.ConfigList;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginManager;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.PixFont;

public class XpTrackerTest {

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static final long MIN = 60_000L;

	static final int WOODCUTTING = 8;
	static final int MINING = 14;
	static final int ATTACK = 0;
	static final int DEFENCE = 1;

	/** The level table the plugin builds, from the formula alone: the same curve the client tables. */
	static int[] table() {
		int[] table = new int[XpTracker.MAX_VIRTUAL_LEVEL + 1];
		for (int level = 1; level <= XpTracker.MAX_VIRTUAL_LEVEL; level++) {
			table[level] = SkillsPlugin.continuedExperience(level);
		}
		return table;
	}

	static XpTracker tracker() {
		XpTracker t = new XpTracker(25, table());
		t.tick(1L, true);
		return t;
	}

	public static void main(String[] args) {
		System.out.println("1. the experience curve the tracker counts towards");
		curve();
		System.out.println();
		System.out.println("2. a session: rates, actions and time to level");
		rates();
		System.out.println();
		System.out.println("3. what is not a gain");
		notGains();
		System.out.println();
		System.out.println("4. pausing, by hand, on logout and after going quiet");
		pausing();
		System.out.println();
		System.out.println("5. the resets");
		resets();
		System.out.println();
		System.out.println("6. the order of the boxes");
		ordering();
		System.out.println();
		System.out.println("7. goals, maxed skills and the end of the levels");
		goals();
		System.out.println();
		System.out.println("8. the rate over the whole session");
		session();
		System.out.println();
		System.out.println("9. the words");
		words();
		System.out.println();
		System.out.println("10. kept between sessions");
		saving();
		System.out.println();
		System.out.println("11. the plugin, started by the real manager");
		plugin();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed");
		System.exit(0);
	}

	// ---------------------------------------------------------------- 1

	static void curve() {
		int[] t = table();
		check(t[1] == 0 && t[2] == 83 && t[3] == 174 && t[4] == 276 && t[10] == 1154,
			"levels 1, 2, 3, 4 and 10 take 0, 83, 174, 276 and 1,154 experience");
		check(t[99] == 13_034_431, "99 takes 13,034,431");
		XpTracker x = tracker();
		check(x.levelFor(82) == 1 && x.levelFor(83) == 2 && x.levelFor(13_034_430) == 98
			&& x.levelFor(13_034_431) == 99, "a level is reached on its own number, not one after it");
		check(x.levelFor(XpTracker.MAX_XP) == 126 && x.levelFor(t[126] - 1) == 125,
			"past 99 the levels continue to 126, as RuneLite's do");
	}

	// ---------------------------------------------------------------- 2

	/**
	 * Ten woodcutting logs of 25 a minute apart, from nothing. Worked out by hand:
	 *
	 *   the clock runs from the first log: nine minutes between the first and the tenth, 540 s
	 *   250 xp over 540 s is 1,666 an hour (RuneLite truncates), ten actions is 66 an hour
	 *   250 xp is level 3 (174), 26 short of level 4 (276): 76 / 102 of the way, 74.50%
	 *   26 left at 25 an action is 2 actions, the second of which crosses the line
	 *   26 left at 250 per 540 s is 56 seconds
	 */
	static void rates() {
		XpTracker t = tracker();
		t.sync(WOODCUTTING, 0);
		long now = 1000L;
		for (int i = 0; i < 10; i++) {
			now = 1000L + i * MIN;
			t.tick(now, true);
			boolean shown = t.gain(WOODCUTTING, 25 * (i + 1), now);
			if (i == 0) {
				check(shown, "the first log is a gain the page shows");
			}
		}
		XpTracker.Snapshot s = t.snapshot(WOODCUTTING, now);
		check(s.xpGained == 250, "ten logs of 25 is 250 gained (" + s.xpGained + ")");
		check(s.actions == 10, "ten logs is ten actions (" + s.actions + ")");
		check(t.state(WOODCUTTING).activeMs == 9 * MIN,
			"the clock ran from the first log to the tenth, nine minutes (" + t.state(WOODCUTTING).activeMs + "ms)");
		check(s.xpPerHour == 1666, "250 xp in nine minutes is 1,666 an hour (" + s.xpPerHour + ")");
		check(s.actionsPerHour == 66, "ten actions in nine minutes is 66 an hour (" + s.actionsPerHour + ")");
		check(s.startLevel == 3 && s.endLevel == 4 && s.startGoalXp == 174 && s.endGoalXp == 276,
			"the goal is level 3 to 4, 174 to 276 (" + s.startLevel + "-" + s.endLevel + ")");
		check(s.xpLeft == 26, "26 xp left to level 4 (" + s.xpLeft + ")");
		check(XpTracker.percent(s.progress).equals("74.50%"), "74.50% of the way (" + XpTracker.percent(s.progress) + ")");
		check(s.actionsLeft == 2, "26 left at 25 a log is 2 logs, rounded up (" + s.actionsLeft + ")");
		check(s.secondsLeft == 56, "26 left at 250 per 540 seconds is 56 seconds (" + s.secondsLeft + ")");

		// The average is over the LAST TEN actions. Ten more of 100 push every 25 out of it.
		for (int i = 0; i < 9; i++) {
			now += MIN;
			t.tick(now, true);
			t.gain(WOODCUTTING, 250 + 100 * (i + 1), now);
		}
		s = t.snapshot(WOODCUTTING, now);
		// 1,150 xp is level 9 (969), 1,154 is 10: 4 left. Nine 100s and one 25 average 92.5,
		// so 4 * 10 / 925 is 0.04 actions - one, rounded up.
		check(s.actionsLeft == 1, "nine actions of 100 and one of 25: 4 xp left is one action (" + s.actionsLeft + ")");
		now += MIN;
		t.tick(now, true);
		t.gain(WOODCUTTING, 1250, now);
		s = t.snapshot(WOODCUTTING, now);
		// 1,250 is level 10, and 11 is 1,358: 108 left, at an average of exactly 100 now that
		// the last 25 has left the window - 2 actions, where an average over every action ever
		// (1,250 / 20 = 62.5) would say 2 as well but a window of 25s would say 5.
		check(s.actionsLeft == 2, "the 25s have left the average: 108 left at 100 an action is 2 (" + s.actionsLeft + ")");
		check(s.actions == 20, "twenty logs is twenty actions");

		// UNDER A MINUTE IS A MINUTE.
		XpTracker u = tracker();
		u.sync(MINING, 1000);
		u.tick(5000L, true);
		u.gain(MINING, 1100, 5000L);
		u.tick(7000L, true);
		XpTracker.Snapshot m = u.snapshot(MINING, 7000L);
		check(m.xpPerHour == 6000, "100 xp in two seconds is counted as a minute: 6,000 an hour, not 180,000 ("
			+ m.xpPerHour + ")");
		check(m.secondsLeft >= 0, "and has a time to level");
		// 1,100 is level 9 and 10 is 1,154: 54 left. One action of 100 fills the whole average,
		// so that is one more - not six, which is what an average with nine empty slots says.
		check(m.actionsLeft == 1, "after one action of 100, 54 left is one action (" + m.actionsLeft + ")");

		// THE OVERALL BOX counts every skill's gains, each change one action.
		XpTracker o = tracker();
		o.sync(WOODCUTTING, 0);
		o.sync(MINING, 0);
		o.gain(WOODCUTTING, 40, 10L);
		o.gain(MINING, 35, 20L);
		o.gain(WOODCUTTING, 80, 30L);
		XpTracker.Snapshot all = o.overallSnapshot(40L);
		check(all.xpGained == 115, "the overall box adds up every skill: 40 + 35 + 40 is 115 (" + all.xpGained + ")");
		check(all.actions == 3, "and counts three gains as three actions (" + all.actions + ")");

		// A gain with nothing in it is not an action.
		check(!o.gain(MINING, 35, 50L), "the same experience again is not a gain");
		check(o.snapshot(MINING, 50L).actions == 1, "nor an action");
	}

	// ---------------------------------------------------------------- 3

	static void notGains() {
		XpTracker t = tracker();
		t.sync(WOODCUTTING, 50_000);
		check(t.order().isEmpty(), "the login packet of a skill is not a gain: no box");
		check(t.overallSnapshot(10L).xpGained == 0, "and nothing on the overall box");

		t.gain(WOODCUTTING, 50_100, 100L);
		t.sync(WOODCUTTING, 60_100);
		check(t.snapshot(WOODCUTTING, 200L).xpGained == 100,
			"experience gained while away moves the start, it is not this session's (" + t.snapshot(WOODCUTTING, 200L).xpGained + ")");
		check(t.state(WOODCUTTING).current() == 60_100, "and the box carries on from the experience the skill has");
		t.gain(WOODCUTTING, 60_200, 300L);
		check(t.snapshot(WOODCUTTING, 300L).xpGained == 200, "the next gain adds to the 100 from before");

		check(!t.gain(MINING, 500, 400L), "a skill never synced is learned, not counted");
		check(t.snapshot(MINING, 400L).xpGained == 0 && t.state(MINING).startXp == 500,
			"its experience is taken as the start");

		t.gain(WOODCUTTING, 1000, 500L);
		check(!t.order().contains(Integer.valueOf(WOODCUTTING)) && t.snapshot(WOODCUTTING, 500L).xpGained == 0,
			"experience going down starts the skill again, as RuneLite does");
		t.gain(WOODCUTTING, 1010, 600L);
		check(t.snapshot(WOODCUTTING, 600L).xpGained == 10, "and counts from there");
	}

	// ---------------------------------------------------------------- 4

	static void pausing() {
		XpTracker t = tracker();
		t.sync(WOODCUTTING, 0);
		t.tick(1000L, true);
		t.gain(WOODCUTTING, 100, 1000L);
		t.tick(1000L + MIN, true);
		t.pause(WOODCUTTING, true, 1000L + MIN);
		check(t.isPaused(WOODCUTTING), "Pause pauses");
		t.tick(1000L + 31 * MIN, true);
		check(t.state(WOODCUTTING).activeMs == MIN, "a paused skill's clock stops (" + t.state(WOODCUTTING).activeMs + "ms)");
		check(t.snapshot(WOODCUTTING, 1000L + 31 * MIN).paused, "and its box says so");
		t.gain(WOODCUTTING, 200, 1000L + 31 * MIN);
		check(!t.isPaused(WOODCUTTING), "a gain unpauses it, as RuneLite's does");
		t.tick(1000L + 32 * MIN, true);
		check(t.state(WOODCUTTING).activeMs == 2 * MIN, "and the clock runs again ("
			+ t.state(WOODCUTTING).activeMs + "ms)");
		t.pause(WOODCUTTING, true, 1000L + 32 * MIN);
		t.pause(WOODCUTTING, false, 1000L + 33 * MIN);
		check(!t.isPaused(WOODCUTTING), "Unpause unpauses");

		// LOGOUT.
		t.tick(1000L + 34 * MIN, false);
		check(t.isPaused(WOODCUTTING), "logging out pauses a skill");
		check(t.overallSnapshot(1000L + 34 * MIN).paused, "and the overall box");
		long frozen = t.state(WOODCUTTING).activeMs;
		t.tick(1000L + 90 * MIN, false);
		check(t.state(WOODCUTTING).activeMs == frozen, "the clock does not run while logged out");
		t.tick(1000L + 91 * MIN, true);
		check(!t.isPaused(WOODCUTTING), "logging in again unpauses it");
		t.tick(1000L + 92 * MIN, true);
		check(t.state(WOODCUTTING).activeMs == frozen + MIN, "and its clock runs again from the login, not from the logout ("
			+ (t.state(WOODCUTTING).activeMs - frozen) + "ms)");

		XpTracker free = tracker();
		free.pauseOnLogout = false;
		free.sync(WOODCUTTING, 0);
		free.gain(WOODCUTTING, 100, 10L);
		free.tick(20L, false);
		check(!free.isPaused(WOODCUTTING), "with Pause on logout off, logging out does not pause");

		// GOING QUIET.
		XpTracker q = tracker();
		q.pauseAfterMinutes = 5;
		q.sync(MINING, 0);
		q.tick(1000L, true);
		q.gain(MINING, 35, 1000L);
		q.tick(1000L + 4 * MIN, true);
		check(!q.isPaused(MINING), "four minutes without experience is not five");
		q.tick(1000L + 5 * MIN, true);
		check(q.isPaused(MINING), "five is: Auto pause after 5 pauses the skill");
		q.tick(1000L + 25 * MIN, true);
		// Four minutes, not five: the tick that notices the quiet pauses first and counts after,
		// as RuneLite's does - which, ticking every frame, loses one frame rather than a minute.
		check(q.state(MINING).activeMs == 4 * MIN, "and its clock stops at the pause ("
			+ q.state(MINING).activeMs + "ms)");
		XpTracker never = tracker();
		never.sync(MINING, 0);
		never.gain(MINING, 35, 1000L);
		never.tick(1000L + 600 * MIN, true);
		check(!never.isPaused(MINING), "Auto pause after 0 never pauses");

		// PAUSE ALL.
		XpTracker a = tracker();
		a.sync(MINING, 0);
		a.sync(WOODCUTTING, 0);
		a.pauseAll(true, 10L);
		check(a.isPaused(MINING) && a.isPaused(WOODCUTTING) && a.overallSnapshot(10L).paused,
			"Pause All pauses every skill and the overall box");
		a.pauseAll(false, 20L);
		check(!a.isPaused(MINING) && !a.isPaused(WOODCUTTING) && !a.overallSnapshot(20L).paused,
			"Unpause All unpauses them");
	}

	// ---------------------------------------------------------------- 5

	static void resets() {
		XpTracker t = tracker();
		t.sync(WOODCUTTING, 0);
		t.sync(MINING, 0);
		t.tick(1000L, true);
		t.gain(WOODCUTTING, 100, 1000L);
		t.gain(MINING, 70, 1000L);
		t.tick(1000L + 10 * MIN, true);
		t.gain(WOODCUTTING, 200, 1000L + 10 * MIN);

		t.resetPerHour(WOODCUTTING, 1000L + 10 * MIN);
		XpTracker.Snapshot s = t.snapshot(WOODCUTTING, 1000L + 10 * MIN);
		check(s.xpGained == 200, "Reset/hr keeps what the box has gained (" + s.xpGained + ")");
		check(s.xpPerHour == 0 && s.actionsPerHour == 0, "and starts its rates again");
		check(t.state(WOODCUTTING).activeMs == 0, "and its clock");
		check(s.actions == 2, "but not the actions done");
		t.tick(1000L + 20 * MIN, true);
		check(t.state(WOODCUTTING).activeMs == 0, "the clock waits for the next gain before it runs");
		t.gain(WOODCUTTING, 260, 1000L + 20 * MIN);
		t.tick(1000L + 21 * MIN, true);
		s = t.snapshot(WOODCUTTING, 1000L + 21 * MIN);
		check(s.xpGained == 260 && s.xpPerHour == 60 * 60,
			"after it the rate is the new 60 over its own minute, 3,600 an hour (" + s.xpPerHour + ")");

		t.reset(WOODCUTTING);
		check(!t.order().contains(Integer.valueOf(WOODCUTTING)), "Reset takes the box away");
		check(t.order().contains(Integer.valueOf(MINING)), "and only that box");
		check(t.state(WOODCUTTING).startXp == 260, "the skill starts again from the experience it has");
		t.gain(WOODCUTTING, 300, 1000L + 22 * MIN);
		check(t.snapshot(WOODCUTTING, 1000L + 22 * MIN).xpGained == 40, "and the next gain counts from there");

		t.resetOthers(WOODCUTTING);
		check(t.order().size() == 1 && t.order().get(0).intValue() == WOODCUTTING,
			"Reset others leaves that box alone and takes the rest");

		t.gain(MINING, 100, 1000L + 23 * MIN);
		t.resetAllPerHour(1000L + 23 * MIN);
		check(t.snapshot(MINING, 1000L + 23 * MIN).xpPerHour == 0
			&& t.snapshot(WOODCUTTING, 1000L + 23 * MIN).xpPerHour == 0
			&& t.overallSnapshot(1000L + 23 * MIN).xpPerHour == 0, "Reset All/hr starts every rate again, the overall's too");
		check(t.snapshot(MINING, 1000L + 23 * MIN).xpGained == 30, "and keeps every gain");

		t.resetAll();
		check(t.order().isEmpty() && t.overallSnapshot(0L).xpGained == 0, "Reset All takes every box away, the overall too");

		XpTracker r = tracker();
		r.resetAfterMinutes = 10;
		r.sync(MINING, 0);
		r.tick(1000L, true);
		r.gain(MINING, 35, 1000L);
		r.tick(1000L + 9 * MIN, true);
		check(r.snapshot(MINING, 1000L + 9 * MIN).xpPerHour > 0, "nine quiet minutes keep the rate");
		r.tick(1000L + 10 * MIN, true);
		XpTracker.Snapshot q = r.snapshot(MINING, 1000L + 10 * MIN);
		check(q.xpPerHour == 0, "ten: Auto reset after 10 resets the rate");
		check(q.xpGained == 35, "and keeps the gain");
	}

	// ---------------------------------------------------------------- 6

	static void ordering() {
		XpTracker t = tracker();
		t.sync(WOODCUTTING, 0);
		t.sync(MINING, 0);
		t.sync(ATTACK, 0);
		t.gain(MINING, 10, 1L);
		t.gain(WOODCUTTING, 10, 2L);
		t.gain(ATTACK, 10, 3L);
		check(t.order().get(0).intValue() == ATTACK && t.order().get(2).intValue() == MINING,
			"the most recently trained box is at the top");
		t.gain(MINING, 20, 4L);
		check(t.order().get(0).intValue() == MINING && t.order().size() == 3,
			"and a box trained again moves back there, once");

		XpTracker f = tracker();
		f.prioritizeRecent = false;
		f.sync(WOODCUTTING, 0);
		f.sync(MINING, 0);
		f.gain(MINING, 10, 1L);
		f.gain(WOODCUTTING, 10, 2L);
		f.gain(MINING, 20, 3L);
		check(f.order().get(0).intValue() == MINING && f.order().get(1).intValue() == WOODCUTTING,
			"with Move recently trained skills to top off, boxes keep the order they first gained in");
	}

	// ---------------------------------------------------------------- 7

	static void goals() {
		XpTracker t = tracker();
		t.goalLevel = 10;
		t.sync(WOODCUTTING, 0);
		t.gain(WOODCUTTING, 250, 1L);
		XpTracker.Snapshot s = t.snapshot(WOODCUTTING, 1L);
		check(s.endLevel == 10 && s.endGoalXp == 1154, "a goal of 10 counts towards 1,154 (" + s.endGoalXp + ")");
		check(s.startLevel == 1 && s.startGoalXp == 0, "from the level the session started at");
		check(s.xpLeft == 904, "904 left to it (" + s.xpLeft + ")");
		check(XpTracker.percent(s.progress).equals("21.66%"), "21.66% of the way (" + XpTracker.percent(s.progress) + ")");
		t.goalLevel = 3;
		s = t.snapshot(WOODCUTTING, 1L);
		check(s.endLevel == 4 && s.startLevel == 3, "a goal already reached gives way to the next level");

		XpTracker m = tracker();
		m.hideMaxed = true;
		m.sync(ATTACK, 13_034_431);
		m.sync(DEFENCE, 13_034_400);
		check(!m.gain(ATTACK, 13_034_531, 1L), "with Hide maxed skills on, a 99 gains no box");
		check(m.order().isEmpty(), "none at all");
		check(m.overallSnapshot(1L).xpGained == 100, "but its experience is still on the overall box");
		m.gain(DEFENCE, 13_034_420, 2L);
		check(m.order().size() == 1, "a 98 still has one");
		m.gain(DEFENCE, 13_034_500, 3L);
		check(m.order().isEmpty(), "until it reaches 99");
		XpTracker shown = tracker();
		shown.sync(ATTACK, 13_034_431);
		shown.gain(ATTACK, 13_034_531, 1L);
		check(shown.order().size() == 1, "with it off, a 99 has a box");
		s = shown.snapshot(ATTACK, 1L);
		check(s.startLevel == 99 && s.endLevel == 100, "towards level 100, as RuneLite counts past 99");

		XpTracker top = tracker();
		top.sync(DEFENCE, 199_999_990);
		top.gain(DEFENCE, XpTracker.MAX_XP, 1L);
		s = top.snapshot(DEFENCE, 1L);
		check(s.startLevel == 126 && s.endGoalXp == XpTracker.MAX_XP, "level 126 counts towards 200M");
		check(s.xpLeft == 0 && XpTracker.percent(s.progress).equals("100.00%"), "and at 200M there is nothing left");
		check(XpTrackerPlugin.levels(s).equals("Lvl. 126 to 200M"), "and the box says so (" + XpTrackerPlugin.levels(s) + ")");
	}

	// ---------------------------------------------------------------- 8

	static void session() {
		XpTracker active = tracker();
		XpTracker whole = tracker();
		whole.wholeSession = true;
		XpTracker[] both = { active, whole };
		for (XpTracker t : both) {
			t.sync(MINING, 0);
			t.tick(1000L, true);
			t.gain(MINING, 600, 1000L);
			t.tick(1000L + 30 * MIN, true);
			t.pause(MINING, true, 1000L + 30 * MIN);
			t.tick(1000L + 90 * MIN, true);
			t.gain(MINING, 1200, 1000L + 120 * MIN);
			t.tick(1000L + 120 * MIN, true);
		}
		XpTracker.Snapshot a = active.snapshot(MINING, 1000L + 120 * MIN);
		XpTracker.Snapshot w = whole.snapshot(MINING, 1000L + 120 * MIN);
		check(a.xpPerHour == 2400, "over the active time: 1,200 in the half hour the clock ran is 2,400 an hour ("
			+ a.xpPerHour + ")");
		check(w.xpPerHour == 600, "over the whole session: 1,200 in two hours is 600 an hour (" + w.xpPerHour + ")");
	}

	// ---------------------------------------------------------------- 9

	static void words() {
		check(XpTracker.quantity(9999).equals("9999"), "four digits as they are");
		check(XpTracker.quantity(12_345).equals("12.3K"), "12,345 is 12.3K (" + XpTracker.quantity(12_345) + ")");
		check(XpTracker.quantity(99_999).equals("99.9K"), "99,999 is 99.9K, rounded down (" + XpTracker.quantity(99_999) + ")");
		check(XpTracker.quantity(100_000).equals("100K"), "100,000 is 100K, no .0 (" + XpTracker.quantity(100_000) + ")");
		check(XpTracker.quantity(1_234_567).equals("1.234M"), "1,234,567 is 1.234M (" + XpTracker.quantity(1_234_567) + ")");
		check(XpTracker.quantity(1_050_000).equals("1.05M"), "1,050,000 is 1.05M (" + XpTracker.quantity(1_050_000) + ")");
		check(XpTracker.quantity(13_034_431).equals("13.034M"), "13,034,431 is 13.034M");
		check(XpTracker.quantity(Integer.MAX_VALUE).equals("2.147B"), "the most there is reads 2.147B");
		check(XpTracker.quantityOrNa(Integer.MAX_VALUE).equals("N/A"), "actions left before any action is N/A");
		check(XpTracker.percent(45.239).equals("45.23%") && XpTracker.percent(99.999).equals("99.99%"),
			"a percentage to two places, rounded down: never 100% before it is");
		check(XpTracker.percent(5.0).equals("5.00%"), "and padded: 5.00%");
		check(XpTracker.time(-1, XpTracker.TIME_SHORT).equals("\u221e"), "no rate is infinity");
		check(XpTracker.time(125, XpTracker.TIME_SHORT).equals("02:05"), "125 seconds is 02:05");
		check(XpTracker.time(3723, XpTracker.TIME_SHORT).equals("1:02:03"), "3,723 seconds is 1:02:03");
		check(XpTracker.time(90_061, XpTracker.TIME_DAYS).equals("1 day 01:01:01"), "a day and a bit is 1 day 01:01:01");
		check(XpTracker.time(2 * 86_400 + 3723, XpTracker.TIME_DAYS).equals("2 days 01:02:03"), "two days");
		check(XpTracker.time(2 * 86_400 + 3723, XpTracker.TIME_HOURS).equals("49 hours 02:03"), "or 49 hours");
		check(XpTracker.time(3723, XpTracker.TIME_HOURS).equals("1 hour 02:03"), "one hour");
		check(XpTracker.time(125, XpTracker.TIME_DAYS).equals("02:05"), "and under an hour the long shapes fall through to 02:05");
	}

	// ---------------------------------------------------------------- 10

	static void saving() {
		XpTracker t = tracker();
		t.sync(WOODCUTTING, 1000);
		t.sync(MINING, 2000);
		t.tick(1000L, true);
		t.gain(WOODCUTTING, 1025, 1000L);
		t.gain(MINING, 2100, 1000L);
		t.tick(1000L + 5 * MIN, true);
		t.gain(WOODCUTTING, 1100, 1000L + 5 * MIN);
		t.setCompact(MINING, true);
		long now = 1000L + 6 * MIN;
		t.tick(now, true);
		String text = t.save(now);

		XpTracker back = tracker();
		back.load(text, now);
		XpTracker.Snapshot a = t.snapshot(WOODCUTTING, now);
		XpTracker.Snapshot b = back.snapshot(WOODCUTTING, now);
		check(b.xpGained == a.xpGained && b.xpPerHour == a.xpPerHour && b.actions == a.actions,
			"a skill comes back with its gain, rate and actions (" + b.xpGained + ", " + b.xpPerHour + "/hr)");
		check(b.actionsLeft == a.actionsLeft && b.actionsLeft != Integer.MAX_VALUE,
			"and its action history, so actions left is not N/A after a restart");
		check(back.state(WOODCUTTING).current() == 1100, "and its experience");
		check(back.order().size() == 2 && back.order().get(0).intValue() == WOODCUTTING,
			"the boxes come back in their order");
		check(back.snapshot(MINING, now).compact, "a folded box comes back folded");
		check(back.overallSnapshot(now).xpGained == 200, "the overall box comes back (" + back.overallSnapshot(now).xpGained + ")");

		// The whole-session clock is how long it ran, so time with the client shut does not count.
		XpTracker w = tracker();
		w.wholeSession = true;
		w.load(t.save(now), now + 600 * MIN);
		t.wholeSession = true;
		// 100 gained since the first log six minutes before the save: 1,000 an hour, then and after.
		check(w.snapshot(WOODCUTTING, now + 600 * MIN).xpPerHour == t.snapshot(WOODCUTTING, now).xpPerHour
			&& t.snapshot(WOODCUTTING, now).xpPerHour == 1000,
			"ten hours with the client shut are not counted against the whole-session rate ("
			+ w.snapshot(WOODCUTTING, now + 600 * MIN).xpPerHour + ")");
		t.wholeSession = false;

		XpTracker broken = tracker();
		broken.load(text.replace("s " + MINING + " ", "s " + MINING + " x"), now);
		check(broken.order().size() == 1 && broken.snapshot(WOODCUTTING, now).xpGained == 100,
			"a line that does not read is left out and the rest still loads");
		XpTracker none = tracker();
		none.load("something else entirely", now);
		check(none.order().isEmpty(), "text that is not a save loads nothing");
		check(XpTrackerPlugin.fileFor("Tester One").startsWith("xp-")
			&& !XpTrackerPlugin.fileFor("Tester One").contains("ester"),
			"the account's file is named by a hash, not by the name");
		check(XpTrackerPlugin.fileFor("tester one").equals(XpTrackerPlugin.fileFor("Tester One")),
			"one account is one file however its name is typed");
	}

	// ---------------------------------------------------------------- 11

	static Client client;
	static PluginManager manager;
	static PluginManager.Entry entry;
	static XpTrackerPlugin plugin;
	static final FakeClock CLOCK = new FakeClock();
	static RecordingFont font;

	static final class FakeClock implements XpTracker.Clock {

		long now = 1_000_000L;

		public long now() {
			return this.now;
		}
	}

	static void plugin() {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			System.out.println("  SKIP  no display, so a Client cannot be constructed");
			return;
		}
		try {
			client = new Client();
		} catch (Throwable error) {
			check(false, "a client can be built (" + error + ")");
			return;
		}
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester One";
		client.ingame = false;
		font = new RecordingFont();
		jagex2.graphics.Pix2D.bind(512, 334, new int[512 * 334]);
		manager = new PluginManager(client, font, font, font);
		manager.reload();
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
			if (e.key.equals("xp-tracker")) {
				entry = e;
			}
		}
		check(entry != null, "XP Tracker is one of the built-in plugins");
		if (entry == null) {
			return;
		}
		check(!entry.isEnabled(), "and starts off, as an addition does");
		plugin = (XpTrackerPlugin) pluginOf(entry);
		plugin.clock = CLOCK;
		manager.setEnabled(entry, true);
		tick();

		// LOGIN: the server sends every skill. Before the frame that notices the login, as it can.
		login("Tester One", 0);
		check(rows().isEmpty(), "the login packets are not gains: the page is empty");
		check(empty().contains("not gained experience"), "and says why (" + empty() + ")");

		gain(WOODCUTTING, 25);
		List<ConfigList.Row> r = rows();
		check(r.size() == 2 && r.get(0).label.equals("Overall") && r.get(1).label.equals("Woodcutting"),
			"a gain puts the overall box and a Woodcutting box on the page");
		check(r.size() == 2 && r.get(1).detail != null && r.get(1).detail.contains("XP\u00a0Gained:\u00a025"),
			"the box says XP Gained: 25, as one unbreakable reading (" + (r.size() > 1 ? r.get(1).detail : "") + ")");
		check(r.size() == 2 && r.get(1).detail.contains("Actions:\u00a0"), "and the actions left");
		check(r.size() == 2 && r.get(0).detail.contains("Gained:\u00a025") && r.get(0).detail.contains("Per\u00a0hour:"),
			"the overall box says Gained and Per hour, as RuneLite's");
		check(r.size() == 2 && r.get(1).progress >= 0 && r.get(1).value != null && r.get(1).value.endsWith("%"),
			"a skill's box has its bar and a percentage beside it (" + (r.size() > 1 ? r.get(1).value : "") + ")");
		check(r.size() == 2 && r.get(1).menu != null && java.util.Arrays.asList(r.get(1).menu).equals(java.util.Arrays.asList(
			"Reset", "Reset others", "Reset/hr", "Pause", "Add to canvas")),
			"right-clicking a box offers RuneLite's words (" + (r.size() > 1 ? java.util.Arrays.toString(r.get(1).menu) : "") + ")");
		check(r.size() == 2 && r.get(0).menu != null && java.util.Arrays.asList(r.get(0).menu).equals(java.util.Arrays.asList(
			"Reset All", "Reset All/hr", "Pause All", "Unpause All")),
			"and the overall box offers them for everything");

		gain(MINING, 35);
		gain(ATTACK, 40);
		r = rows();
		check(r.size() == 4 && r.get(1).label.equals("Attack") && r.get(3).label.equals("Woodcutting"),
			"the most recently trained box is at the top of the skills");
		check(r.size() == 4 && !r.get(1).detail.contains("Actions"), "a combat skill's box leaves the actions off, as RuneLite's");

		// A CHOICE ACTS ON THE BOX IT WAS MADE ON, even after the boxes have moved.
		PluginManager.PanelSnapshot before = panel();
		ConfigList.Row mining = rowLabelled(before, "Mining");
		gain(WOODCUTTING, 25);
		check(rowLabelled(panel(), "Woodcutting") != null && rows().get(1).label.equals("Woodcutting"),
			"(woodcutting has moved to the top since the menu opened)");
		before.menu(mining, indexOf(mining.menu, "Reset"));
		check(rowLabelled(panel(), "Mining") == null, "Reset on the Mining box takes Mining away");
		check(rowLabelled(panel(), "Woodcutting") != null && rowLabelled(panel(), "Attack") != null,
			"and not whichever box had moved into its place");

		// PAUSE.
		choose("Woodcutting", "Pause");
		ConfigList.Row wc = rowLabelled(panel(), "Woodcutting");
		check(wc != null && "Paused".equals(wc.value), "Pause writes Paused where the percentage was");
		check(wc != null && java.util.Arrays.asList(wc.menu).contains("Unpause"), "and the menu now offers Unpause");
		choose("Woodcutting", "Unpause");
		check(!"Paused".equals(rowLabelled(panel(), "Woodcutting").value), "Unpause takes it off");

		// FOLDING.
		PluginManager.PanelSnapshot p = panel();
		p.click(rowLabelled(p, "Woodcutting").index);
		check(rowLabelled(panel(), "Woodcutting").detail == null, "clicking a box folds it to its bar");
		p = panel();
		p.click(rowLabelled(p, "Woodcutting").index);
		check(rowLabelled(panel(), "Woodcutting").detail != null, "and clicking again opens it");

		// THE CANVAS.
		font.rows.clear();
		manager.renderOverlays(512, 334, Overlay.LAYER_SCREEN);
		check(!font.drew("XP Gained:"), "nothing is on the game screen until a skill is added");
		choose("Woodcutting", "Add to canvas");
		check(java.util.Arrays.asList(rowLabelled(panel(), "Woodcutting").menu).contains("Remove from canvas"),
			"Add to canvas becomes Remove from canvas");
		font.rows.clear();
		manager.renderOverlays(512, 334, Overlay.LAYER_SCREEN);
		check(font.drew("XP Gained:") && font.drew("XP/hr:"), "the canvas box draws its two lines, XP Gained and XP/hr");
		check(font.drew("50"), "with the woodcutting gained in it (" + font.texts() + ")");
		choose("Woodcutting", "Remove from canvas");
		font.rows.clear();
		manager.renderOverlays(512, 334, Overlay.LAYER_SCREEN);
		check(!font.drew("XP Gained:"), "Remove from canvas takes it off again");
		choose("Woodcutting", "Add to canvas");
		choose("Woodcutting", "Reset");
		font.rows.clear();
		manager.renderOverlays(512, 334, Overlay.LAYER_SCREEN);
		check(!font.drew("XP Gained:"), "Reset takes a skill off the canvas too, as RuneLite's does");

		// RELOGGING INTO THE SAME ACCOUNT keeps the boxes, as RuneLite keeps them in memory.
		gain(WOODCUTTING, 25);
		logout();
		check(rowLabelled(panel(), "Attack") != null, "the boxes stay on the page while logged out");
		check("Paused".equals(rowLabelled(panel(), "Attack").value), "paused, with Pause on logout on");
		login("Tester One", 0);
		check(rowLabelled(panel(), "Attack") != null && rowLabelled(panel(), "Woodcutting") != null,
			"logging back into the same account picks up where it left off");
		check(!"Paused".equals(rowLabelled(panel(), "Attack").value), "and unpaused");
		check(rows().size() == 3, "the login packets of the second login are not gains either");

		// ANOTHER ACCOUNT in the same client. The client's own guard says these packets gained
		// the difference between the two accounts - they did not.
		logout();
		login("Tester Two", 5000);
		check(rows().isEmpty(), "another account's login is not a gain, though the packets say it gained");
		gain(MINING, 50);
		check(rows().size() == 2 && rows().get(1).label.equals("Mining"), "that account has boxes of its own");
		logout();
		// Woodcutting trained somewhere else meanwhile: not this tracker's to count.
		xpOf.get("Tester One")[WOODCUTTING] += 500;
		login("Tester One", 0);
		check(rowLabelled(panel(), "Attack") != null && rowLabelled(panel(), "Mining") == null,
			"and the first account's come back from its file when it logs in again");
		check(rowLabelled(panel(), "Woodcutting") != null
			&& rowLabelled(panel(), "Woodcutting").detail.contains("Gained:\u00a025"),
			"with what they had gained, and nothing for experience earned elsewhere in between");

		// A RESTART of the plugin, which is a restart of the client as far as the trackers know.
		manager.setEnabled(entry, false);
		manager.setEnabled(entry, true);
		tick();
		check(rowLabelled(panel(), "Attack") != null, "Save between sessions brings the boxes back after a restart");
		setting("saveState", "0");
		manager.setEnabled(entry, false);
		manager.setEnabled(entry, true);
		tick();
		check(rows().isEmpty(), "with it off they start empty");
		// With nothing to load, a different account must still not inherit these.
		gain(MINING, 20);
		logout();
		login("Tester Three", 7000);
		check(rows().isEmpty(), "and another account logging in, with nothing saved to load, starts empty too");
		logout();
		login("Tester One", 0);
		setting("saveState", "1");

		// RESET ALL clears the saved copy too.
		gain(DEFENCE, 30);
		choose("Overall", "Reset All");
		check(rows().isEmpty(), "Reset All empties the page");
		manager.setEnabled(entry, false);
		manager.setEnabled(entry, true);
		tick();
		check(rows().isEmpty(), "and the saved copy, so a restart does not bring them back");

		// HIDE MAXED, through the setting.
		setting("hideMaxed", "1");
		gain(DEFENCE, 13_034_431 - client.skillExperience[DEFENCE]);
		gain(DEFENCE, 100);
		check(rowLabelled(panel(), "Defence") == null, "Hide maxed skills keeps a 99 off the page");
		setting("hideMaxed", "0");
		gain(DEFENCE, 100);
		check(rowLabelled(panel(), "Defence") != null, "and with it off a 99 has its box");

		// THE GOAL, through the setting. Attack is at 40 experience, level 1, after the Reset All.
		setting("goalLevel", "10");
		gain(ATTACK, 210);
		ConfigList.Row goal = rowLabelled(panel(), "Attack");
		check(goal != null && goal.detail.contains("Lvl.\u00a01\u00a0to\u00a0Lvl.\u00a010"),
			"a goal level of 10 puts the box's levels at 1 to 10 (" + (goal == null ? "" : goal.detail) + ")");
		setting("goalLevel", "0");
		setting("progressBarLabel", XpTrackerPlugin.BAR_TIME);
		goal = rowLabelled(panel(), "Attack");
		check(goal != null && goal.value.indexOf('%') < 0, "Beside the bar can be the time to level instead ("
			+ (goal == null ? "" : goal.value) + ")");
		setting("progressBarLabel", XpTrackerPlugin.BAR_PERCENT);
	}

	// ---------------------------------------------------------------- the fixture

	static Object pluginOf(PluginManager.Entry e) {
		try {
			java.lang.reflect.Field f = PluginManager.Entry.class.getDeclaredField("plugin");
			f.setAccessible(true);
			return f.get(e);
		} catch (Exception error) {
			throw new IllegalStateException(error);
		}
	}

	static void tick() {
		CLOCK.now += 1000L;
		manager.onClientTick(0);
	}

	/**
	 * A login: the name, then every skill's packet as the server sends it, then the frame that
	 * notices. The packets carry the gained figure the client works out, which is the difference
	 * from the last account's experience - what this plugin must not believe.
	 */
	static final java.util.Map<String, int[]> xpOf = new java.util.HashMap<String, int[]>();

	static void login(String name, int base) {
		Client.localPlayer.name = name;
		client.ingame = true;
		int[] account = xpOf.get(name);
		if (account == null) {
			account = new int[23];
			for (int i = 0; i < 23; i++) {
				account[i] = 1000 * i + base;
			}
			xpOf.put(name, account);
		}
		for (int i = 0; i < 23; i++) {
			int before = client.skillExperience[i];
			int xp = account[i];
			client.skillExperience[i] = xp;
			manager.onStatChanged(i, 10, xp, Math.max(0, xp - before));
		}
		tick();
		manager.onGameTick();
		tick();
	}

	static void logout() {
		xpOf.put(Client.localPlayer.name, client.skillExperience.clone());
		client.ingame = false;
		tick();
		tick();
	}

	static void gain(int skill, int amount) {
		int xp = client.skillExperience[skill] + amount;
		client.skillExperience[skill] = xp;
		manager.onStatChanged(skill, 10, xp, amount);
		manager.onGameTick();
		tick();
	}

	static PluginManager.PanelSnapshot panel() {
		for (PluginManager.PanelSnapshot p : manager.snapshotPanels()) {
			if (p.entry.key.equals("xp-tracker")) {
				return p;
			}
		}
		throw new IllegalStateException("the XP tracker has no page on the rail");
	}

	static List<ConfigList.Row> rows() {
		return panel().rows;
	}

	static String empty() {
		return panel().emptyMessage;
	}

	static ConfigList.Row rowLabelled(PluginManager.PanelSnapshot p, String label) {
		for (ConfigList.Row row : p.rows) {
			if (row.label.equals(label)) {
				return row;
			}
		}
		return null;
	}

	static int indexOf(String[] words, String word) {
		for (int i = 0; words != null && i < words.length; i++) {
			if (words[i].equals(word)) {
				return i;
			}
		}
		return -1;
	}

	/** A word chosen on a box's menu, through the page as the sidebar does it. */
	static void choose(String label, String word) {
		PluginManager.PanelSnapshot p = panel();
		ConfigList.Row row = rowLabelled(p, label);
		if (row == null || indexOf(row.menu, word) < 0) {
			check(false, "the " + label + " box offers " + word);
			return;
		}
		p.menu(row, indexOf(row.menu, word));
		tick();
	}

	static void setting(String key, String value) {
		List<PluginConfig.Item> items = entry.getConfig().getItems();
		for (int i = 0; i < items.size(); i++) {
			if (items.get(i).key.equals(key)) {
				check(entry.getConfig().set(items.get(i), value), "(setting " + key + " to " + value + ")");
				tick();
				return;
			}
		}
		check(false, "XP Tracker has a setting called " + key);
	}

	/** Records what is drawn, because what is drawn IS the measurement for a box of numbers. */
	static final class RecordingFont extends PixFont {

		final List<String> rows = new ArrayList<String>();

		RecordingFont() {
			this.height = 12;
			java.util.Arrays.fill(this.charAdvance, 4);
		}

		public int stringWid(String text) {
			return text == null ? 0 : text.length() * 4;
		}

		public int stringWidTag(String text) {
			return this.stringWid(text);
		}

		public void drawStringTag(int colour, int x, int y, boolean shadow, String text) {
			this.rows.add(text);
		}

		public void drawString(int x, int colour, int y, String text) {
			this.rows.add(text);
		}

		boolean drew(String text) {
			return this.rows.contains(text);
		}

		String texts() {
			return this.rows.toString();
		}
	}
}
