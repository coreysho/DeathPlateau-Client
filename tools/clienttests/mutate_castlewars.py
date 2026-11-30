#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_castlewarstest.py.

Breaks the Castle Wars plugin one plausible way at a time and checks run_castlewarstest notices -
and notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every line the box shows is a number decoded from a varp or a tile: a
shift one bit out reads a score of 128 or a standard that is always taken, a waiting room one tile
short fires the start notice as you walk in, and a clock synced on any change is a minute wrong for
the whole game. Each still draws a tidy box.

    python3 tools/clienttests/mutate_castlewars.py [filter]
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
GAME = os.path.join(BUILTIN, 'CastleWarsGame.java')
PLUGIN = os.path.join(BUILTIN, 'CastleWarsPlugin.java')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
RUNNER = os.path.join(HERE, 'run_castlewarstest.py')

MUTS = [

    # ---- THE VARPS.
    (GAME, 'the score read a bit low',
     '\tstatic final int SCORE_SHIFT = 24;',
     '\tstatic final int SCORE_SHIFT = 23;'),
    (GAME, 'the standard read a bit high',
     '\tstatic final int FLAG_SHIFT = 21;',
     '\tstatic final int FLAG_SHIFT = 22;'),
    (GAME, "your captures read from the kills' top bit",
     '\tstatic final int CAPS_SHIFT = 21;',
     '\tstatic final int CAPS_SHIFT = 20;'),
    (GAME, 'the cloaks swapped',
     '\tstatic final int CLOAK_SARADOMIN = 4041;',
     '\tstatic final int CLOAK_SARADOMIN = 4042;'),
    (PLUGIN, "the two sides' varps read the wrong way round",
     'this.ctx.getVarp(CastleWarsGame.VARP_ZAMORAK), this.ctx.getVarp(CastleWarsGame.VARP_SARADOMIN),',
     'this.ctx.getVarp(CastleWarsGame.VARP_SARADOMIN), this.ctx.getVarp(CastleWarsGame.VARP_ZAMORAK),'),
    (PLUGIN, 'castlewars_main read when the server never sent it',
     '\t\tint main = this.ctx.isVarpSent(CastleWarsGame.VARP_MAIN) ? this.ctx.getVarp(CastleWarsGame.VARP_MAIN) : -1;',
     '\t\tint main = this.ctx.getVarp(CastleWarsGame.VARP_MAIN);'),

    # ---- WHERE YOU ARE.
    (GAME, "Saradomin's waiting room a row short",
     '\t\tif (dx >= 0 && dx <= 25 && dz >= 0 && dz <= 25) {',
     '\t\tif (dx >= 0 && dx <= 25 && dz >= 0 && dz <= 24) {'),
    (GAME, "Zamorak's waiting room a column short",
     '\t\tif (dx >= 40 && dx <= 63 && dz >= 40 && dz <= 63) {',
     '\t\tif (dx >= 41 && dx <= 63 && dz >= 40 && dz <= 63) {'),
    (GAME, 'the tunnels taken for outside the game',
     '\t\treturn roomTeam(x, z) != TEAM_NONE ? WAITING : GAME;',
     '\t\treturn roomTeam(x, z) != TEAM_NONE ? WAITING : OUTSIDE;'),
    (GAME, 'the arena a square north of where it is',
     '\tstatic final int ARENA_Z = 48 * 64;',
     '\tstatic final int ARENA_Z = 49 * 64;'),
    (GAME, 'the room beating the cloak for the team',
     '\t\tthis.team = cloakTeam != TEAM_NONE ? cloakTeam : roomTeam(x, z);',
     '\t\tthis.team = roomTeam(x, z) != TEAM_NONE ? roomTeam(x, z) : cloakTeam;'),

    # ---- THE START.
    (GAME, 'any way into the game called a start',
     '\t\tboolean started = this.lastPlace == WAITING && this.place == GAME;',
     '\t\tboolean started = this.lastPlace != GAME && this.place == GAME;'),
    (PLUGIN, 'the start notice given with the setting off',
     '\t\tif (started && this.notifyStart) {',
     '\t\tif (started) {'),

    # ---- THE CLOCK.
    (GAME, 'any change taken for a minute turning over',
     '\t\tif (this.lastTimer >= 0 && value == this.lastTimer - 1) {',
     '\t\tif (this.lastTimer >= 0 && value != this.lastTimer) {'),
    (GAME, 'the clock never counting down',
     '\t\t} else if (this.timerTicks > 0) {\n\t\t\tthis.timerTicks--;',
     '\t\t} else if (this.timerTicks > 0) {\n\t\t\tthis.timerTicks -= 0;'),
    (GAME, "a late varp letting the clock run past the server's minute",
     '\t\t\tthis.timerTicks = Math.max(this.timerTicks, (value - 1) * TICKS_PER_MINUTE + 1);',
     '\t\t\tthis.timerTicks = this.timerTicks;'),
    (GAME, 'a minute of sixty ticks',
     '\tstatic final int TICKS_PER_MINUTE = 100;',
     '\tstatic final int TICKS_PER_MINUTE = 60;'),
    (GAME, "one place's clock carried into another",
     '\t\tif (moved) {\n\t\t\tthis.lastTimer = -1;',
     '\t\tif (false) {\n\t\t\tthis.lastTimer = -1;'),
    (GAME, 'ticks shown as half-seconds',
     '\t\tint seconds = this.timerTicks * 6 / 10;',
     '\t\tint seconds = this.timerTicks / 2;'),

    # ---- THE BOX.
    (PLUGIN, 'a 0 timer shown as "0 min" instead of the game\'s waiting line',
     'game.timer <= 0 ? WAITING_FOR_PLAYERS',
     'game.timer < 0 ? WAITING_FOR_PLAYERS'),
    (PLUGIN, 'the standards shown with the setting off',
     '\t\treturn this.showFlags ? line + ", standard "',
     '\t\treturn true ? line + ", standard "'),
]

def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in (GAME, PLUGIN,):
        orig[path] = read_source(path)
    if not os.path.isdir(CONTENT):
        print('no content repo at %s - the mutations only it can catch will survive, honestly'
              % CONTENT)
    env = dict(os.environ, DP_CONTENT=CONTENT)
    _work, inside = workspace('castlewars')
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
