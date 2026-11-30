#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_huntertest.py.

Breaks the Hunter plugin one plausible way at a time and checks run_huntertest notices - and
notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Nothing about a trap is told to the client but the loc: whose it is comes
from the lay line and where you knelt, and its time from the content's 200 ticks since its last
change. Every mutation below still draws a tidy pie - a deadfall looked for under your feet is
never yours, a clock not restarted on a catch runs out with the trap still full, a neighbour's
snare gets your timer - and nobody at the traps is checking the pie against anything.

    python3 tools/clienttests/mutate_hunter.py [filter]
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
TRAPS = os.path.join(BUILTIN, 'HunterTraps.java')
PLUGIN = os.path.join(BUILTIN, 'HunterPlugin.java')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
RUNNER = os.path.join(HERE, 'run_huntertest.py')

MUTS = [
    # ---- THE STATES.
    (TRAPS, 'Old School\'s minute instead of this game\'s 200 ticks',
     '\tstatic final int TRAP_TICKS = 200;',
     '\tstatic final int TRAP_TICKS = 100;'),
    (TRAPS, 'a collapsed box trap left out of empty',
     '\t\t15461, // hunter_boxtrap_collapsed',
     '\t\t15499, // hunter_boxtrap_collapsed'),
    (TRAPS, 'a shaking box with a ferret in it not counted as full',
     '\t\t15462, 15463, 15464, // hunter_boxtrap_shaking_chinchompa, _chinchompa_red, _ferret',
     '\t\t15462, 15463, // hunter_boxtrap_shaking_chinchompa, _chinchompa_red, _ferret'),
    (TRAPS, 'a box trap looked for beside you rather than under you',
     '\t\t{ 15460, ON_TILE }, // hunter_boxtrap_laid',
     '\t\t{ 15460, BESIDE }, // hunter_boxtrap_laid'),

    # ---- WHOSE.
    (TRAPS, 'a lay line that never runs out',
     '\t\tif (now - this.layTick > LAY_WINDOW) {',
     '\t\tif (false) {'),
    (TRAPS, 'one lay line claiming every trap after it',
     'new Trap(s.x, s.z, s.level, now, true));\n\t\t\t\tthis.layTick = -1;',
     'new Trap(s.x, s.z, s.level, now, true));'),
    (TRAPS, 'a deadfall three tiles off taken for yours',
     '\tstatic final int NEAR = 2;',
     '\tstatic final int NEAR = 3;'),
    (TRAPS, 'no second chance at the tile you stood on last tick',
     '\t\t\t\tmine = s.x == this.layX && s.z == this.layZ || s.x == lastX && s.z == lastZ;',
     '\t\t\t\tmine = s.x == this.layX && s.z == this.layZ;'),
    (TRAPS, 'a lay on one floor claiming a trap on another',
     '\t\t\tif (kind == 0 || s.level != this.layLevel || this.traps.containsKey(',
     '\t\t\tif (kind == 0 || this.traps.containsKey('),
    (TRAPS, 'a trap the varps already held called just laid',
     '\t\t\t\tboolean seenLaid = this.lastOwned != null && !this.lastOwned.contains(k);',
     '\t\t\t\tboolean seenLaid = true;'),
    (TRAPS, 'a coord varp unpacked a bit out',
     '\t\treturn packed >> 14 & 0x3FFF;',
     '\t\treturn packed >> 13 & 0x3FFF;'),
    (PLUGIN, 'the varps never read, though the server sends them',
     '\t\tif (!ctx.isVarpSent(TRAP_VARPS[0])) {',
     '\t\tif (true) {'),
    (PLUGIN, 'public chat able to lay a trap',
     '\t\tif (event.type != 0 || !this.ctx.isLoggedIn()) {',
     '\t\tif (!this.ctx.isLoggedIn()) {'),
    (PLUGIN, 'the lay line a word out',
     '\tstatic final String LAY_MESSAGE = "You begin setting up the trap.";',
     '\tstatic final String LAY_MESSAGE = "You begin setting up a trap.";'),

    # ---- A TRAP'S LIFE.
    (TRAPS, 'the clock not restarted by a change of state',
     '\t\t\tt.start = now;\n\t\t\tt.timed = true;',
     '\t\t\tt.timed = true;'),
    (TRAPS, 'every change a notice, the moment between included',
     '\t\t\tif (t.state != was && (t.state == FULL || t.state == EMPTY)) {',
     '\t\t\tif (t.state != was) {'),
    (TRAPS, 'the first sight of a trap taken for a change',
     '\t\t\tif (first) {\n\t\t\t\tcontinue;\n\t\t\t}\n',
     ''),
    (TRAPS, 'a sprung net anchored on the net\'s tile not found',
     '\t\t\tif (over == null && s.covers(x, z, level)) {',
     '\t\t\tif (false) {'),
    (TRAPS, 'the boulder a deadfall gives back taken for the trap',
     '\t\t\tif (state(s.id) < 0) {\n\t\t\t\tcontinue;\n\t\t\t}\n\t\t\tif (s.x == x',
     '\t\t\tif (s.x == x'),
    (TRAPS, 'a trap out of sight forgotten at once',
     '\t\t\t\t\tif (scene.contains(t.x, t.z, t.level) || now - t.start > TRAP_TICKS * 2) {',
     '\t\t\t\t\tif (true) {'),
    (TRAPS, 'a varp-owned trap dropped the moment its loc falls over',
     '\t\t\t\tif (owned == null) {',
     '\t\t\t\tif (true) {'),
    (PLUGIN, 'logging out keeping the traps',
     '\t\t\tthis.traps.clear();\n\t\t\tthis.lastX = -1;',
     '\t\t\tthis.lastX = -1;'),

    # ---- WHAT IS DRAWN.
    (PLUGIN, 'RuneLite\'s low mark at a fifth rather than a quarter',
     '\tstatic final double TIMER_LOW = 0.25;',
     '\tstatic final double TIMER_LOW = 0.2;'),
    (PLUGIN, 'a low open trap\'s ring turned red with its fill',
     '\t\t\t\treturn new Look(left > TIMER_LOW ? open : empty, open, left);',
     '\t\t\t\treturn new Look(left > TIMER_LOW ? open : empty, left > TIMER_LOW ? open : empty, left);'),
    (PLUGIN, 'a trap with no start drawn as if just laid',
     '\t\t\t\tif (!trap.timed) {\n\t\t\t\t\treturn new Look(open, open, 1.0);\n\t\t\t\t}\n',
     ''),
    (PLUGIN, 'the fill at the respawn pie\'s alpha',
     '\tstatic final int FILL_ALPHA = 102;',
     '\tstatic final int FILL_ALPHA = 160;'),
    (PLUGIN, 'the transitioning colour the respawn ring\'s orange',
     '\tpublic String transColour = "FFC800";',
     '\tpublic String transColour = "FFA500";'),
    (PLUGIN, 'a full trap drawn in the open colour',
     '\t\t\t\treturn trap.timed ? new Look(full, full, trap.timeLeft(now)) : new Look(full, full, 1.0);',
     '\t\t\t\treturn trap.timed ? new Look(open, open, trap.timeLeft(now)) : new Look(full, full, 1.0);'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in (TRAPS, PLUGIN):
        orig[path] = read_source(path)
    if not os.path.isdir(CONTENT):
        print('no content repo at %s - the mutations only it can catch will survive, honestly'
              % CONTENT)
    env = dict(os.environ, DP_CONTENT=CONTENT)
    _work, inside = workspace('hunter')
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
                               timeout=900, env=env)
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
