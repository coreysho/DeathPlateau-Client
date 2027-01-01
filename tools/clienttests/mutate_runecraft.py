#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_runecrafttest.py.

Breaks the Runecraft plugin, its pouch arithmetic and its tables one plausible way at a time, and
checks run_runecrafttest notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every one of these still draws something believable: the nature rift's
switch hiding the air rift, a pouch's count read off its neighbour's bits, a full pouch drawn as
part full, the essence a worn pouch lost on the fill that wore it kept in the count, a blockage
marked as a way through. The table mutations are caught by the test's checks against the
content, so this needs the content repo: beside this one, or named by DP_CONTENT.

    python3 tools/clienttests/mutate_runecraft.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
PLUGIN = os.path.join(BUILTIN, 'RunecraftPlugin.java')
POUCHES = os.path.join(BUILTIN, 'EssencePouches.java')
DATA = os.path.join(BUILTIN, 'RunecraftData.java')
RUNNER = os.path.join(HERE, 'run_runecrafttest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    # ---- THE TABLES.
    (DATA, 'the nature rift wired to the air rift\'s switch',
     '\t\t10, // nature\n',
     '\t\t0, // nature\n'),
    (DATA, 'the cosmic rift labelled chaos',
     '"Fire", "Earth", "Body", "Cosmic", "Nature"',
     '"Fire", "Earth", "Body", "Chaos", "Nature"'),
    (DATA, 'the gap left out of the ways through, so Squeeze-through is never marked',
     '\t\t7164, // rcu_abyssal_barrier_agility',
     '\t\t7163, // rcu_abyssal_barrier_agility'),
    (DATA, 'a medium pouch worn to 400 holding 4, not the content\'s 3',
     '\t\t{ 0, 3 },\n',
     '\t\t{ 0, 4 },\n'),
    (DATA, 'each pouch reading the next pouch\'s count bits',
     '{ 603, 604, 605, 606 }',
     '{ 604, 605, 606, 607 }'),
    (DATA, 'Empty taken for the client\'s OPHELD4 action',
     'ACTION_EMPTY = 399;',
     'ACTION_EMPTY = 227;'),
    (DATA, 'OSRS\'s wear per essence (one) instead of this game\'s 1.5',
     'WEAR_PER_ESSENCE_TENTHS = 15;',
     'WEAR_PER_ESSENCE_TENTHS = 10;'),

    # ---- THE SCENE.
    (PLUGIN, '"Show rifts in abyss" off still drawing the rifts',
     '\t\t\t\tif (!this.showRifts || !this.riftWanted(rift)) {',
     '\t\t\t\tif (!this.riftWanted(rift)) {'),
    (PLUGIN, 'the obstacle\'s current form not read, so a blockage is marked as a rock to mine',
     'int way = RunecraftData.passable(this.ctx.resolveLoc(loc.id));',
     'int way = RunecraftData.passable(loc.id) >= 0 ? 0 : 0;'),
    (PLUGIN, '"Show abyss obstacles" ignored',
     '\t\t\tif (!this.showObstacles) {\n\t\t\t\tcontinue;\n\t\t\t}\n',
     ''),
    (PLUGIN, 'a new pouch counted as a worn one, so the Dark mage is always marked',
     '\t\t\tif (obj >= 0 && this.ctx.hasObj(obj)) {',
     '\t\t\tif (obj >= 0) {'),

    # ---- THE POUCHES ON SCREEN.
    (PLUGIN, 'the pouch varps the server sends ignored',
     'return this.ctx != null && this.ctx.isVarpSent(RunecraftData.VARP_POUCHES);',
     'return false;'),
    (PLUGIN, 'a full pouch drawn yellow, as if part full',
     'return amount < 0 || (amount != 0 && amount != limit) ? YELLOW : CYAN;',
     'return amount < 0 || amount != 0 ? YELLOW : CYAN;'),
    (PLUGIN, 'a worn pouch\'s fills not in red',
     '\t\tif (worn) {\n\t\t\treturn RED;',
     '\t\tif (false) {\n\t\t\treturn RED;'),
    (PLUGIN, 'any chat line read, so a player typing Check\'s words sets the count',
     '\t\tif (event.type != 0 || event.message == null) {',
     '\t\tif (event.message == null) {'),
    (PLUGIN, 'the degrade notification sent with its switch off',
     '\t\tif (!this.degradingNotification) {\n\t\t\treturn;\n\t\t}\n',
     ''),

    # ---- THE COLOSSAL POUCH.
    (DATA, 'the colossal pouch\'s kind of essence read as its count',
     'COLOSSAL_COUNT_VARBIT = 3950;',
     'COLOSSAL_COUNT_VARBIT = 3951;'),
    (POUCHES, 'the colossal pouch\'s smaller sizes rounded down as it wears',
     'RunecraftData.COLOSSAL_TO[i] + 39) / 40;',
     'RunecraftData.COLOSSAL_TO[i]) / 40;'),
    (PLUGIN, 'a worn colossal pouch leaving the Dark mage unmarked',
     'if (this.ctx.hasObj(RunecraftData.COLOSSAL_DEGRADED)) {',
     'if (false) {'),
    (PLUGIN, 'a colossal pouch in the bag with nothing written on it',
     'if (pouch < 0 && !colossal) {',
     'if (pouch < 0) {'),

    # ---- THE COUNT KEPT HERE.
    (POUCHES, '"There is one" not read as one',
     'return "one".equals(word) || "many".equals(word) ? 1 : -1;',
     'return "many".equals(word) ? 1 : -1;'),
    (POUCHES, '"There is many" (what an older server says for one) not read as one',
     'return "one".equals(word) || "many".equals(word) ? 1 : -1;',
     'return "one".equals(word) ? 1 : -1;'),
    (POUCHES, 'the essence a pouch loses when it wears kept in the count',
     '\t\t\tthis.count[op.pouch] = op.moved;\n\t\t\treturn true;',
     '\t\t\treturn true;'),
    (POUCHES, 'a worn pouch\'s size not learned when it says it is full',
     '\t\t\t\t\tthis.wornCapacity[op.pouch] = this.count[op.pouch];\n',
     ''),
    (POUCHES, 'a batch settled the frame anything arrives, so a line ahead of its essence counts twice',
     'static final int QUIET_FRAMES = 8;',
     'static final int QUIET_FRAMES = 0;'),
    (POUCHES, 'a count from the file not cut to the pouch\'s size',
     'into[i] = v < -1 ? -1 : Math.min(v, RunecraftData.MAX_FILL[i]);',
     'into[i] = v;'),
    (POUCHES, 'a fill taking all the essence that moved, not just its room',
     'int n = Math.min(out, this.room(op));',
     'int n = out;'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isdir(CONTENT):
        print('mutate_runecraft: no content repo at %s - the table mutations need it' % CONTENT)
        return 2
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    _work, inside = workspace('runecraft')
    env = dict(os.environ, DP_CONTENT=CONTENT)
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
