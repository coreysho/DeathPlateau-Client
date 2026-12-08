#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_mtatest.py.

Breaks the Mage Training Arena plugin one plausible way at a time and checks run_mtatest notices -
and notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. The arena sends the client nothing about itself. The alchemy values and the
bonus shape are rotations the plugin learns from the game's own lines, and the maze is solved on the
map's walls - so every number it shows is arithmetic on values copied out of the content. A value
table one place out, a round of 60 ticks, a maze exit a square off or a reading that must land on
the exact tick all still draw tidy outlines, on the wrong cupboard.

    python3 tools/clienttests/mutate_mta.py [filter]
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
PLUGIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin/MageTrainingArenaPlugin.java')
CTX = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/PluginContext.java')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
RUNNER = os.path.join(HERE, 'run_mtatest.py')

MUTS = [
    # ---- THE ALCHEMY RULES.
    (PLUGIN, 'the 15 and the 30 swapped in the value table',
     '\tstatic final int[] ALCH_VALUES = { 1, 5, 8, 15, 30 };',
     '\tstatic final int[] ALCH_VALUES = { 1, 5, 8, 30, 15 };'),
    (PLUGIN, 'a round of sixty ticks, the seconds rather than the ticks',
     '\tstatic final int ALCH_ROUND_TICKS = 100;',
     '\tstatic final int ALCH_ROUND_TICKS = 60;'),
    (PLUGIN, 'the best item one along from the one worth 30',
     '\t\treturn Math.floorMod(ALCH_VALUES.length - 1 - round, ALCH_VALUES.length);',
     '\t\treturn Math.floorMod(ALCH_VALUES.length - round, ALCH_VALUES.length);'),
    (PLUGIN, 'the free item three steps a round instead of two',
     '\t\treturn Math.floorMod(round * 2, ALCH_VALUES.length);',
     '\t\treturn Math.floorMod(round * 3, ALCH_VALUES.length);'),
    (PLUGIN, 'the emerald\'s id one off (the noted one)',
     '\tstatic final int[] ALCH_ITEMS = { 1061, 1199, 1145, 1605, 1303 };',
     '\tstatic final int[] ALCH_ITEMS = { 1061, 1199, 1145, 1606, 1303 };'),
    (PLUGIN, 'the boots\' and the kiteshield\'s cupboards swapped',
     '\tstatic final int[] CUPBOARDS = { 10783, 10785, 10787,',
     '\tstatic final int[] CUPBOARDS = { 10785, 10783, 10787,'),
    (PLUGIN, 'the cupboard\'s line read without its free note',
     'right now(, and costs no runes to alchemise)?\\\\.$");',
     'right now\\\\.$");'),
    (PLUGIN, 'the free label left off the cupboard',
     '\t\treturn alchValue(slot, round) + (slot == freeSlot(round) ? " (free)" : "");',
     '\t\treturn alchValue(slot, round) + "";'),
    (PLUGIN, 'the pack\'s outline on the free item rather than the best',
     '\t\t\treturn round < 0 ? -1 : ALCH_ITEMS[bestSlot(round)];',
     '\t\t\treturn round < 0 ? -1 : ALCH_ITEMS[freeSlot(round)];'),
    (PLUGIN, 'the Playground on level 1',
     '\t\treturn level == 2 && x >> 6 == 52 && z >= 9600 && z < 9664;',
     '\t\treturn level == 1 && x >> 6 == 52 && z >= 9600 && z < 9664;'),
    (PLUGIN, 'the timer shown from the first reading, before a swap is seen',
     '\t\tif (round < 0 || !this.alchClock.pinned()) {',
     '\t\tif (round < 0) {'),
    (PLUGIN, 'an item and its coins only counted on the very same tick... five apart',
     '\t\t\t\t\t&& Math.abs(this.pendingTick - this.pendingCoinsTick) <= 1 && this.tick',
     '\t\t\t\t\t&& Math.abs(this.pendingTick - this.pendingCoinsTick) == 5 && this.tick'),

    # ---- THE CLOCK.
    (PLUGIN, 'a reading taken on its own tick only, so a stale one strikes out the truth',
     '\t\t\t\t\tfor (int d = -1; d <= 1 && !fits; d++) {',
     '\t\t\t\t\tfor (int d = 0; d <= 0 && !fits; d++) {'),
    (PLUGIN, 'a contradicting reading leaving the clock with nothing',
     '\t\t\tfor (int pass = 0; pass < 2 && !any; pass++) {',
     '\t\t\tfor (int pass = 0; pass < 1 && !any; pass++) {'),
    (PLUGIN, 'the vote won by the fewest',
     '\t\t\t\tif (votes[r] > 0 && (best == -1 || votes[r] > votes[best])) {',
     '\t\t\t\tif (votes[r] > 0 && (best == -1 || votes[r] < votes[best])) {'),
    (PLUGIN, 'the uncertainty read as the gap rather than the arc',
     '\t\t\treturn this.period - longest;',
     '\t\t\treturn longest;'),
    (PLUGIN, 'the time to the change the latest rather than the soonest',
     '\t\t\t\t\tsoonest = Math.min(soonest, this.period - Math.floorMod(tick + o, this.period));',
     '\t\t\t\t\tsoonest = Math.max(soonest, this.period - Math.floorMod(tick + o, this.period));'),
    (PLUGIN, 'a relog keeping the old offset',
     '\t\t// A new login is a new offset between the client\'s ticks and map_clock.\n\t\tthis.alchClock.reset();\n\t\tthis.bonusClock.reset();',
     '\t\t// A new login is a new offset between the client\'s ticks and map_clock.'),

    # ---- THE ENCHANTMENT CHAMBER.
    (PLUGIN, 'the bonus shape every 24 ticks, the seconds again',
     '\tstatic final int BONUS_TICKS = 40;',
     '\tstatic final int BONUS_TICKS = 24;'),
    (PLUGIN, 'the cube and the cylinder swapped',
     '\tstatic final int[] SHAPES = { 6899, 6898, 6900, 6901 };',
     '\tstatic final int[] SHAPES = { 6898, 6899, 6900, 6901 };'),
    (PLUGIN, 'the bonus read as one point extra',
     '\t\t\tbonus |= points == base + 2;',
     '\t\t\tbonus |= points == base + 1;'),
    (PLUGIN, 'the spell read in Old School\'s word order',
     'Pattern.compile("Enchant Lvl-([1-6])");',
     'Pattern.compile("Lvl-([1-6]) Enchant");'),
    (PLUGIN, 'public chat read as a game line',
     '\t\tif (event.type != 0 || !this.ctx.isLoggedIn()) {',
     '\t\tif (!this.ctx.isLoggedIn()) {'),

    # ---- THE CREATURE GRAVEYARD.
    (PLUGIN, 'bones worth one fruit less each',
     '\t\t\ttotal += bones[i] * (i + 1);',
     '\t\t\ttotal += bones[i] * i;'),
    (PLUGIN, 'green only past the pack, not at it',
     '\t\treturn fruit >= room ? GREEN : ORANGE;',
     '\t\treturn fruit > room ? GREEN : ORANGE;'),
    (PLUGIN, 'the bones\' own slots not counted as room for the fruit',
     '\t\tint room = (size > 0 ? size : PACK) - used + slots;',
     '\t\tint room = (size > 0 ? size : PACK) - used;'),

    # ---- THE MAZE.
    (PLUGIN, 'maze 1\'s exit a square south',
     '\t\t{ 0, 9, 10, 20, 21, 14, 20, 10, 11 },',
     '\t\t{ 0, 9, 10, 20, 21, 14, 19, 10, 11 },'),
    (PLUGIN, 'maze 7 starting a square west',
     '\t\t{ 1, 12, 43, 23, 54, 13, 44, 22, 45 },',
     '\t\t{ 1, 12, 43, 23, 54, 13, 44, 21, 45 },'),
    (PLUGIN, 'the statue allowed onto the west border',
     '\t\t\treturn x > this.swX && x < this.neX && z > this.swZ && z < this.neZ;',
     '\t\t\treturn x >= this.swX && x < this.neX && z > this.swZ && z < this.neZ;'),
    (PLUGIN, 'the statue sliding through walls',
     '\t\t\twhile (this.inside(x + dx, z + dz) && walls.canStep(x, z, dx, dz)) {',
     '\t\t\twhile (this.inside(x + dx, z + dz)) {'),
    (PLUGIN, 'the search depth-first, so not the fewest casts',
     '\t\t\t\tint at = queue.poll();',
     '\t\t\t\tint at = queue.pollLast();'),
    (PLUGIN, 'a square inside the maze taken for a side',
     '\t\t\tif (x < this.swX || x > this.neX || z < this.swZ || z > this.neZ || onX == onZ) {',
     '\t\t\tif (x < this.swX || x > this.neX || z < this.swZ || z > this.neZ || onX && onZ) {'),
    (PLUGIN, 'the place to stand not pulled toward the cast after',
     '\t\t\treturn this.nearest(moves.get(index), nearAfter[0], nearAfter[1]);',
     '\t\t\treturn nearNext;'),
    (PLUGIN, 'green on the wrong side',
     '\t\t} else if (view.moves != null && !view.moves.isEmpty() && maze.sideOf(meX, meZ) == view.moves.get(0)) {',
     '\t\t} else if (view.moves != null && !view.moves.isEmpty() && maze.sideOf(meX, meZ) != view.moves.get(0)) {'),
    (PLUGIN, 'a sliding statue solved from where it is passing',
     '\t\t\tfromX = rest[0];\n\t\t\tfromZ = rest[1];',
     ''),
    (PLUGIN, 'a statue put back at a new maze\'s start taken for a slide',
     '\t\tif (fromX < 0 || dx + dz == 0 || dx > 0 && dz > 0 || dx + dz > 2) {',
     '\t\tif (fromX < 0 || dx + dz == 0 || dx > 0 && dz > 0) {'),

    # ---- ctx.canStep (API 29).
    (CTX, 'a step north tested against the wall for a step south',
     '\t\tint mask = dx == -1 ? 0x1280108 : dx == 1 ? 0x1280180 : dz == -1 ? 0x1280102 : 0x1280120;',
     '\t\tint mask = dx == -1 ? 0x1280108 : dx == 1 ? 0x1280180 : dz == -1 ? 0x1280102 : 0x1280102;'),
    (CTX, 'the loc bit left out of the mask',
     '\t\tint mask = dx == -1 ? 0x1280108 : dx == 1 ? 0x1280180',
     '\t\tint mask = dx == -1 ? 0x1280008 : dx == 1 ? 0x1280080'),
    (CTX, 'canStep reading level 1 wherever you are',
     '\t\tjagex2.dash3d.CollisionMap[] maps = this.client.levelCollisionMap;\n\t\tint level = this.client.currentLevel;',
     '\t\tjagex2.dash3d.CollisionMap[] maps = this.client.levelCollisionMap;\n\t\tint level = 1;'),
    (CTX, 'a diagonal let through as a step',
     '\t\tif (Math.abs(dx) + Math.abs(dz) != 1 || dx < -1',
     '\t\tif (Math.abs(dx) + Math.abs(dz) == 0 || dx < -1'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in (PLUGIN, CTX):
        orig[path] = read_source(path)
    if not os.path.isdir(CONTENT):
        print('no content repo at %s - the mutations only it can catch will survive, honestly'
              % CONTENT)
    env = dict(os.environ, DP_CONTENT=CONTENT)
    _work, inside = workspace('mta')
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
