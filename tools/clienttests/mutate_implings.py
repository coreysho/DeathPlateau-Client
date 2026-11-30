#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_implingstest.py.

Breaks the Implings plugin one plausible way at a time and checks run_implingstest notices - and
notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. An impling is an npc id and a type is a table: two ids each, the
Gielinor one and Puro-Puro's. A table one off marks every baby as a young one in the right colour
for the wrong thing, a notice on presence rather than arrival repeats every tick, and a spawn a
tile out is a white square on an empty floor - and none of it throws.

    python3 tools/clienttests/mutate_implings.py [filter]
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
PLUGIN = os.path.join(BUILTIN, 'ImplingsPlugin.java')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
RUNNER = os.path.join(HERE, 'run_implingstest.py')

MUTS = [
    # ---- WHICH NPC IS WHICH.
    (PLUGIN, 'the Gielinor implings one id along',
     '\tstatic final int WORLD_FIRST = 4500;',
     '\tstatic final int WORLD_FIRST = 4501;'),
    (PLUGIN, 'Puro-Puro\'s implings one id along',
     '\tstatic final int PURO_FIRST = 4511;',
     '\tstatic final int PURO_FIRST = 4512;'),
    (PLUGIN, 'Puro-Puro\'s implings not implings at all',
     '\t\tif (npcId >= PURO_FIRST && npcId < PURO_FIRST + TYPES.length) {',
     '\t\tif (false) {'),
    (PLUGIN, 'the baby setting answering for the young',
     '\t\t\tcase 0:\n\t\t\t\treturn this.showBaby;',
     '\t\t\tcase 0:\n\t\t\t\treturn this.showYoung;'),
    (PLUGIN, 'the baby colour answering for the young',
     '\t\t\t\treturn PluginConfig.parseColour(this.babyColour);',
     '\t\t\t\treturn PluginConfig.parseColour(this.youngColour);'),

    # ---- THE SETTINGS.
    (PLUGIN, 'dragon implings off out of the box',
     '\tpublic String showDragon = HIGHLIGHT;',
     '\tpublic String showDragon = NONE;'),
    (PLUGIN, 'the baby colour not RuneLite\'s',
     '\tpublic String babyColour = "B18FB3";',
     '\tpublic String babyColour = "B18FB4";'),

    # ---- THE MARKS.
    (PLUGIN, 'Notify not marking the impling it notifies about',
     '\t\treturn HIGHLIGHT.equals(mode) || NOTIFY.equals(mode);',
     '\t\treturn HIGHLIGHT.equals(mode);'),
    (PLUGIN, 'no tile outline under a marked impling',
     '\t\t\tTileIndicatorsPlugin.outlineTile(this.ctx, g, npc.sceneTileX, npc.sceneTileZ, colour);\n',
     ''),

    # ---- THE NOTICE.
    (PLUGIN, 'the first look announcing the whole field',
     '\t\t\tif (this.lastCounts != null && counts[t] > this.lastCounts[t] && NOTIFY.equals(this.mode(t))) {',
     '\t\t\tif ((this.lastCounts == null || counts[t] > this.lastCounts[t]) && NOTIFY.equals(this.mode(t))) {'),
    (PLUGIN, 'Highlight notifying as well',
     '\t\t\tif (this.lastCounts != null && counts[t] > this.lastCounts[t] && NOTIFY.equals(this.mode(t))) {',
     '\t\t\tif (this.lastCounts != null && counts[t] > this.lastCounts[t] && this.shown(t)) {'),
    (PLUGIN, 'a notice every tick one is there, not when one arrives',
     '\t\t\tif (this.lastCounts != null && counts[t] > this.lastCounts[t] && NOTIFY.equals(this.mode(t))) {',
     '\t\t\tif (this.lastCounts != null && counts[t] > 0 && NOTIFY.equals(this.mode(t))) {'),
    (PLUGIN, 'the notice not in RuneLite\'s words',
     '\t\treturn TYPES[type] + " impling is in the area";',
     '\t\treturn TYPES[type] + " impling is nearby";'),

    # ---- THE SPAWNS.
    (PLUGIN, 'spawns drawn wherever you are',
     '\t\tif (!inPuroPuro(px, pz) || this.ctx.getPlane() != 0) {',
     '\t\tif (this.ctx.getPlane() != 0) {'),
    (PLUGIN, 'Puro-Puro a square too far south',
     '\tstatic final int PURO_SQUARE_Z = 67;',
     '\tstatic final int PURO_SQUARE_Z = 66;'),
    (PLUGIN, 'a spawn 32 tiles off drawn',
     '\t\treturn Math.max(Math.abs(x - px), Math.abs(z - pz)) < SPAWN_RANGE;',
     '\t\treturn Math.max(Math.abs(x - px), Math.abs(z - pz)) <= SPAWN_RANGE;'),
    (PLUGIN, 'a type at None still showing its spawns',
     '\t\t\tif (t < 0 || NONE.equals(this.mode(t)) || !nearEnough(',
     '\t\t\tif (t < 0 || !nearEnough('),
    (PLUGIN, 'the spawn colour not the setting\'s',
     '\t\tint colour = PluginConfig.parseColour(this.spawnColour);',
     '\t\tint colour = 0xFFFFFF;'),
    (PLUGIN, 'one spawn a tile out',
     '\t\t{ 4511, 2563, 4291 },',
     '\t\t{ 4511, 2563, 4292 },'),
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
    _work, inside = workspace('implings')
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
