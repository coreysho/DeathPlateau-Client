#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_xptrackertest.py.

Breaks the XP Tracker one plausible way at a time and checks run_xptrackertest notices - and
notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below leaves a tracker that runs, fills a page and shows a
rate. A clock that runs while paused reads as a slow session; an average over the wrong window
reads as a pessimistic estimate; a login packet counted as a gain reads as a good first minute; a
menu acting on whichever box is at that place now resets a skill the player did not pick. Nobody
can check an xp/hr against anything - that is what it is for - so it is checked here.

    python3 tools/clienttests/mutate_xptracker.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN. Mutations go into a throwaway copy of the repository - see
# mutate_guard.workspace - and its check() is the standalone pass that every pattern below still
# matches its source exactly once.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
TRACKER = os.path.join(BUILTIN, 'XpTracker.java')
PLUGIN = os.path.join(BUILTIN, 'XpTrackerPlugin.java')
LIST = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/ConfigList.java')
RUNNER = os.path.join(HERE, 'run_xptrackertest.py')

MUTS = [
    # ---- THE CLOCK.
    (TRACKER, 'a paused skill\'s clock keeps running',
     '\t\t\ts.countedTo = now;\n\t\t\tif (s.paused()) {\n\t\t\t\tcontinue;\n\t\t\t}\n',
     '\t\t\ts.countedTo = now;\n'),
    (TRACKER, 'a rate over a few seconds divided by those seconds, not by a minute',
     '\t\t\treturn Math.max(MIN_SECONDS, ms / 1000L);',
     '\t\t\treturn Math.max(1L, ms / 1000L);'),
    (TRACKER, 'the time logged out counted once the player is back',
     '\t\t\t\t\t// From the login on: the time logged out is not the skill\'s.\n\t\t\t\t\ts.countedTo = now;\n',
     ''),
    (TRACKER, 'Reset/hr leaving the clock where it was',
     '\t\t\tthis.activeMs = 0L;\n\t\t\tthis.firstGainAt = 0L;\n\t\t}',
     '\t\t\tthis.firstGainAt = 0L;\n\t\t}'),
    (TRACKER, 'the rate over the whole session\'s gain rather than the gain since the last Reset/hr',
     '\t\tout.xpPerHour = toHourly(s.gainedSince, seconds);',
     '\t\tout.xpPerHour = toHourly(s.gained(), seconds);'),

    # ---- ACTIONS.
    (TRACKER, 'actions left rounded down, so the action that crosses the line is not counted',
     '(scaled % total > 0L ? 1L : 0L)',
     '0L'),
    (TRACKER, 'the average never moving past its first slot, so old actions never leave it',
     '\t\t\tthis.historyAt = (this.historyAt + 1) % HISTORY;',
     '\t\t\tthis.historyAt = 0;'),
    (TRACKER, 'the first action not filling the average, so it starts as a tenth of itself',
     '\t\t\t\tjava.util.Arrays.fill(this.history, actionXp);',
     '\t\t\t\tthis.history[0] = actionXp;'),

    # ---- PAUSING.
    (TRACKER, 'logging out not pausing anything',
     '\t\t\tif (this.pauseOnLogout) {',
     '\t\t\tif (false) {'),
    (TRACKER, 'a gain leaving its skill paused',
     '\t\ts.update(xp, now);\n\t\ts.unpause(now);\n',
     '\t\ts.update(xp, now);\n'),
    (TRACKER, 'Auto pause after waiting a moment longer than it says',
     'now - s.pauseClock >= pauseAfter',
     'now - s.pauseClock > pauseAfter'),
    (TRACKER, 'Auto reset after 0 resetting every rate every tick',
     '\t\t\tif (resetAfter > 0L && s.lastChange != 0L && now - s.lastChange >= resetAfter) {',
     '\t\t\tif (s.lastChange != 0L && now - s.lastChange >= resetAfter) {'),

    # ---- WHAT IS A GAIN.
    (TRACKER, 'experience gained while away counted as this session\'s',
     '\t\t\ts.startXp += xp - current;\n',
     ''),
    (PLUGIN, 'the login packet read as a gain',
     '\t\tif (!this.synced[skill]) {',
     '\t\tif (false) {'),
    (PLUGIN, 'a logout not forgetting which skills were synced, so the next login packet is a gain',
     '\t\t\tthis.synced[i] = false;\n',
     ''),
    (PLUGIN, 'another account logging in onto the last one\'s trackers',
     '\t\t\tthis.tracker.forget();\n',
     ''),
    (PLUGIN, 'an account\'s saved trackers never read back',
     '\t\t\t\tthis.tracker.load(this.readData(fileFor(who)), now);\n',
     ''),

    # ---- THE BOXES.
    (TRACKER, 'a box trained again left where it was rather than moved to the top',
     '\t\t\tthis.order.add(0, key);',
     '\t\t\tthis.order.add(key);'),
    (TRACKER, 'the goal level ignored',
     '\t\tif (goal > level && goal <= MAX_VIRTUAL_LEVEL) {',
     '\t\tif (false) {'),
    (TRACKER, 'a skill counted as maxed only past 99',
     '\t\tif (this.hideMaxed && this.levelFor(xp) >= MAX_REAL_LEVEL) {',
     '\t\tif (this.hideMaxed && this.levelFor(xp) > MAX_REAL_LEVEL) {'),
    (PLUGIN, 'Hide maxed skills not reaching the tracker',
     '\t\tt.hideMaxed = this.hideMaxed;',
     '\t\tt.hideMaxed = false;'),
    (PLUGIN, 'a combat skill\'s box showing actions',
     '\t\t\tif (isCombat(skill) && isActions(chosen[i])) {',
     '\t\t\tif (false) {'),
    (PLUGIN, 'a paused box still showing its percentage',
     '\t\t\t\treturn s.paused ? "Paused" : barLabel(XpTrackerPlugin.this.progressBarLabel, s);',
     '\t\t\t\treturn barLabel(XpTrackerPlugin.this.progressBarLabel, s);'),
    (PLUGIN, 'a reading allowed to break across lines between its words',
     "\t\treturn text.replace(' ', '\\u00a0');",
     '\t\treturn text;'),
    (PLUGIN, 'Reset leaving the skill on the canvas',
     '\t\tthis.tracker.reset(skill);\n\t\tthis.canvas.remove(Integer.valueOf(skill));\n',
     '\t\tthis.tracker.reset(skill);\n'),

    # ---- THE MENU.
    (PLUGIN, 'a menu choice acting on whatever box is at that place now',
     '\t\t\t\t\tXpTrackerPlugin.this.choose(row.label, row.menu[option]);',
     '\t\t\t\t\tXpTrackerPlugin.this.choose(this.label(row.index), row.menu[option]);'),
    (LIST, 'a row\'s menu words not carried to the page',
     '\t\t\t\trow.menu = menu == null || menu.length == 0 ? null : menu.clone();',
     '\t\t\t\trow.menu = null;'),

    # ---- THE WORDS AND THE FILE.
    (TRACKER, 'millions said to one place, so 1,234,567 is 1.2M',
     '\t\tint decimals = power >= 6 ? 3 : 1;',
     '\t\tint decimals = 1;'),
    (TRACKER, 'a percentage rounded up, so 99.999% reads 100.00%',
     '\t\tlong hundredths = (long) Math.floor(progress * 100.0 + 1e-9);',
     '\t\tlong hundredths = Math.round(progress * 100.0);'),
    (TRACKER, 'the action history not read back, so actions left is N/A after a restart',
     '\t\ts.historyReady = f[at + 7].equals("1");',
     '\t\ts.historyReady = false;'),
    (TRACKER, 'the whole-session clock saved as a time of day, so a closed client counts',
     '\t\t\t.append(s.firstGainAt == 0L ? -1L : Math.max(0L, now - s.firstGainAt))',
     '\t\t\t.append(s.firstGainAt)'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in (TRACKER, PLUGIN, LIST):
        orig[path] = read_source(path)
    _work, inside = workspace('xptracker')
    muts = [m for m in MUTS if not only or only in m[1]]
    print('running %d of %d mutations' % (len(muts), len(MUTS)))
    bad = loose = 0
    for path, why, find, repl in muts:
        n = orig[path].count(find)
        if n != 1:
            print('  SKIP (pattern %s) %s'
                  % ('not found' if n == 0 else 'matches %d times' % n, why))
            bad += 1
            continue
        try:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path].replace(find, repl))
            r = subprocess.run([sys.executable, inside(RUNNER)], capture_output=True, text=True,
                               timeout=900)
        except subprocess.TimeoutExpired:
            print('  %-5s %-76s %s' % ('HUNG', why, 'the suite never finished - not a catch'))
            loose += 1
            continue
        finally:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path])
        fired = [l.strip()[5:].strip() for l in r.stdout.split('\n') if l.startswith('FAIL')]
        if r.returncode == 0:
            print('  %-5s %-76s %s' % ('GREEN', why, 'NOT CAUGHT'))
            bad += 1
        elif fired:
            print('  %-5s %-76s %s' % ('red', why, 'caught by: ' + fired[0][:44]))
        else:
            print('  %-5s %-76s %s' % ('red', why,
                  'caught, but by a non-zero exit with no check named - a crash is not a catch'))
            loose += 1
    print()
    if bad:
        print('%d MUTATIONS SURVIVED OR SKIPPED' % bad)
    elif loose:
        print('every mutation was caught, but %d only by a crash' % loose)
    else:
        print('every mutation was caught, each by a named check')
    return 1 if bad or loose else 0


if __name__ == '__main__':
    sys.exit(main())
