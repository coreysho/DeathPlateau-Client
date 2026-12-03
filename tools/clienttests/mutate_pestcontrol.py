#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_pestcontroltest.py.

Breaks the Pest Control plugin one plausible way at a time and checks run_pestcontroltest
notices - and notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Nothing the plugin shows is told to it: the island is found from where a
portal stands, the clock is counted from the lander's teleport, a portal is destroyed when its
last hitsplat read 0. Every mutation below still draws a tidy panel - a corner one tile out just
never finds a game, a clock a tick late is a tick wrong for eight minutes, a portal walked out of
view reads destroyed - and nobody in a game is checking the panel against anything.

    python3 tools/clienttests/mutate_pestcontrol.py [filter]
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
API = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin')
BUILTIN = os.path.join(API, 'builtin')
GAME = os.path.join(BUILTIN, 'PestControlGame.java')
PLUGIN = os.path.join(BUILTIN, 'PestControlPlugin.java')
ACTOR = os.path.join(API, 'Actor.java')
CONTEXT = os.path.join(API, 'PluginContext.java')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
RUNNER = os.path.join(HERE, 'run_pestcontroltest.py')

MUTS = [
    # ---- WHERE THE ISLAND IS.
    (GAME, 'the west portal one tile out, so seeing it finds the wrong corner',
     '\tstatic final int[][] PORTAL_AT = { { 4, 31 }, { 56, 28 }',
     '\tstatic final int[][] PORTAL_AT = { { 4, 32 }, { 56, 28 }'),
    (GAME, 'the knight measured from the wrong tile',
     '\tstatic final int[] KNIGHT_AT = { 32, 32 };',
     '\tstatic final int[] KNIGHT_AT = { 32, 31 };'),
    (GAME, 'a portal in the instance next door counted as this game\'s',
     '\t\t\tif (i < 0 || !this.onIsland(seen.x, seen.z)) {',
     '\t\t\tif (i < 0) {'),
    (PLUGIN, 'a big npc\'s middle tile taken for the corner it was placed by',
     '\t\treturn (fine - size * 64) >> 7;',
     '\t\treturn fine >> 7;'),

    # ---- THE CLOCK.
    (GAME, 'Old School\'s five minutes instead of this game\'s eight',
     '\tstatic final int GAME_TICKS = 800;',
     '\tstatic final int GAME_TICKS = 500;'),
    (GAME, 'the clock started a tick late',
     '\t\t\tthis.sinceTeleport = 0;',
     '\t\t\tthis.sinceTeleport = 1;'),
    (GAME, 'the clock never moving',
     '\t\t\t\tthis.ticks++;\n',
     ''),
    (GAME, 'a game found long after the teleport trusted with a clock',
     '\tstatic final int START_SLACK = 3;',
     '\tstatic final int START_SLACK = 30;'),

    # ---- THE PORTALS.
    (GAME, 'any hit taken for the killing blow',
     '\t\t\t\tif (seen.health == 0) {',
     '\t\t\t\tif (seen.health < seen.maxHealth) {'),
    (GAME, 'a portal that walked out of view still drawn where it was',
     '\t\tfor (int i = 0; i < 4; i++) {\n\t\t\tthis.inView[i] = false;\n\t\t}\n\t\tfor (Seen seen : npcs) {',
     '\t\tfor (Seen seen : npcs) {'),
    (GAME, 'a portal never seen mid-game called ATK anyway',
     '\t\treturn !this.destroyed[i] && (this.everSeen[i] || this.fromStart);',
     '\t\treturn !this.destroyed[i];'),
    (GAME, 'the last game\'s destroyed portals carried into the next',
     '\t\t\tthis.destroyed[i] = false;\n',
     ''),
    (GAME, 'the teleport home not ending the game',
     '\t\t\t} else {\n\t\t\t\tthis.end();\n\t\t\t}',
     '\t\t\t}'),

    # ---- THE VOID KNIGHT.
    (GAME, 'a late half-way line healing a badly wounded knight',
     '\t\t} else if (plain.equals(WOUNDED) && this.knight < KNIGHT_WOUNDED) {',
     '\t\t} else if (plain.equals(WOUNDED)) {'),
    (GAME, 'the colour tags left on, so the game\'s own line matches nothing',
     '\t\tString plain = stripTags(message).trim();',
     '\t\tString plain = message.trim();'),
    (PLUGIN, 'public chat able to wound the knight',
     '\t\tif (event.type == 0) {',
     '\t\tif (true) {'),

    # ---- WHAT IS DRAWN.
    (PLUGIN, 'the outline\'s west side drawn a tile in',
     '\t\t\tout[n++] = new int[] { x, z + size - i };',
     '\t\t\tout[n++] = new int[] { x + 1, z + size - i };'),
    (PLUGIN, 'a dying portal still marked ATK',
     '\t\tif (game.destroyed[i]) {\n\t\t\treturn "DEAD";',
     '\t\tif (false) {\n\t\t\treturn "DEAD";'),

    # ---- WHAT THE CLIENT HANDS OVER.
    (ACTOR, 'a player\'s health bar dropped on the floor',
     '\t\tboolean known = maxHealth > 0 && health >= 0;',
     '\t\tboolean known = npcId >= 0 && maxHealth > 0 && health >= 0;'),
    (ACTOR, 'a health past the most passed through',
     '\t\tthis.health = known ? Math.min(health, maxHealth) : -1;',
     '\t\tthis.health = known ? health : -1;'),
    (CONTEXT, 'getNpcs handing over the most for the current',
     'npc.field1144 > 0 ? npc.field1143 : -1,',
     'npc.field1144 > 0 ? npc.field1144 : -1,'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in (GAME, PLUGIN, ACTOR, CONTEXT):
        orig[path] = read_source(path)
    if not os.path.isdir(CONTENT):
        print('no content repo at %s - the mutations only it can catch will survive, honestly'
              % CONTENT)
    env = dict(os.environ, DP_CONTENT=CONTENT)
    _work, inside = workspace('pestcontrol')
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
