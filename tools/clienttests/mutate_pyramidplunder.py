#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_pyramidplundertest.py.

Breaks the Pyramid Plunder plugin one plausible way at a time and checks run_pyramidplundertest
notices - and notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. The whole run is two varps and some loc ids. A varbit a bit out shows the
wrong room, a child id one along outlines the emptied urns instead of the full ones, and the clock
is right only if the half-minute count is caught the tick it goes down. Every mutation below still
draws a tidy box and tidy outlines, five minutes against a clock nobody is checking.

    python3 tools/clienttests/mutate_pyramidplunder.py [filter]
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
PLUGIN = os.path.join(BUILTIN, 'PyramidPlunderPlugin.java')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
RUNNER = os.path.join(HERE, 'run_pyramidplundertest.py')

MUTS = [
    # ---- THE CLOCK.
    (PLUGIN, 'a half-minute of sixty ticks',
     '\tstatic final int HALF_MINUTE_TICKS = 50;',
     '\tstatic final int HALF_MINUTE_TICKS = 60;'),
    (PLUGIN, 'the count going down never putting the clock right',
     '\t\t\t} else if (left != this.last) {',
     '\t\t\t} else if (false) {'),
    (PLUGIN, 'a run seen mid-way trusted to the tick',
     '\t\t\t\tthis.end = now + left * HALF_MINUTE_TICKS;\n\t\t\t\tthis.exact = false;',
     '\t\t\t\tthis.end = now + left * HALF_MINUTE_TICKS;\n\t\t\t\tthis.exact = true;'),
    (PLUGIN, 'a count of 0 not ending the run',
     '\t\t\tif (room <= 0 || left <= 0) {',
     '\t\t\tif (room <= 0) {'),

    # ---- THE BOX.
    (PLUGIN, 'red at the warning itself rather than under it',
     '\t\treturn ticksLeft * 600L < warningSeconds * 1000L ? 0xFF0000 : 0xFFFFFF;',
     '\t\treturn ticksLeft * 600L <= warningSeconds * 1000L ? 0xFF0000 : 0xFFFFFF;'),
    (PLUGIN, 'room 8\'s Thieving level one off',
     '\tstatic final int[] ROOM_LEVEL = { 21, 31, 41, 51, 61, 71, 81, 91 };',
     '\tstatic final int[] ROOM_LEVEL = { 21, 31, 41, 51, 61, 71, 81, 90 };'),
    (PLUGIN, 'the room read from the chest\'s varbit',
     '\tstatic final int ROOM_VARBIT = 3125;',
     '\tstatic final int ROOM_VARBIT = 3126;'),
    (PLUGIN, 'the box shown with Show exact timer off',
     '\t\tif (!this.showExactTimer) {',
     '\t\tif (false) {'),
    (PLUGIN, 'the tooltip not RuneLite\'s words',
     '\t\treturn "Time remaining. Room: " + room',
     '\t\treturn "Time left. Room: " + room'),
    (PLUGIN, 'the box\'s picture a used-up sceptre',
     '\tstatic final int SCEPTRE = 11398;',
     '\tstatic final int SCEPTRE = 11400;'),
    (PLUGIN, 'the pyramid any square in its row',
     '\t\treturn x >> 6 == SQUARE_X && z >> 6 == SQUARE_Z;',
     '\t\treturn z >> 6 == SQUARE_Z;'),

    # ---- WHAT IS WORTH SEARCHING.
    (PLUGIN, 'an urn with a snake in it outlined',
     '\tstatic final int URN_SEARCHABLE_LAST = 19160;',
     '\tstatic final int URN_SEARCHABLE_LAST = 19164;'),
    (PLUGIN, 'an opened sarcophagus left out, though it still wants its Search',
     '(child == SARCOPHAGUS_CLOSED || child == SARCOPHAGUS_OPENED)',
     'child == SARCOPHAGUS_CLOSED'),
    (PLUGIN, 'the urns from the room after the one set',
     '\t\t\treturn room >= urnsFrom && child >=',
     '\t\t\treturn room > urnsFrom && child >='),
    (PLUGIN, 'an open chest outlined',
     '\t\t\treturn room >= chestFrom && child == CHEST_CLOSED;',
     '\t\t\treturn room >= chestFrom;'),

    # ---- THE DOORS AND THE TRAPS.
    (PLUGIN, 'a door already found to lead nowhere outlined again',
     '\t\treturn child == DOOR_LOCKED && (tried & 1 << index) == 0;',
     '\t\treturn child == DOOR_LOCKED;'),
    (PLUGIN, 'the last room\'s doors outlined, which go nowhere',
     '\t\tif (index < 0 || index > 3 || room >= ROOMS) {',
     '\t\tif (index < 0 || index > 3) {'),
    (PLUGIN, 'the spear trap outlined after you are through it',
     '\t\tif (room < 1 || room > ROOMS || passedRoom == room) {',
     '\t\tif (room < 1 || room > ROOMS) {'),
    (PLUGIN, 'room 1\'s first spear trap a tile out',
     '\t\t{ 1925, 4427, 1925, 4428, 1927, 4427, 1927, 4428 },',
     '\t\t{ 1926, 4427, 1925, 4428, 1927, 4427, 1927, 4428 },'),
    (PLUGIN, 'public chat able to get you past a trap',
     '\t\tif (event.type == 0 && SkillingSession.plain(event.message).equals(PASSED)',
     '\t\tif (SkillingSession.plain(event.message).equals(PASSED)'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in (PLUGIN,):
        orig[path] = read_source(path)
    if not os.path.isdir(CONTENT):
        print('no content repo at %s - the mutations only it can catch will survive, honestly'
              % CONTENT)
    env = dict(os.environ, DP_CONTENT=CONTENT)
    _work, inside = workspace('pyramidplunder')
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
