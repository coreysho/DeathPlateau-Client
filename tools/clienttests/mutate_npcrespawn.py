#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_npcrespawntest.py.

Breaks the Npc indicators respawn timers, their generated table and the generators one plausible
way at a time, and checks run_npcrespawntest notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. A wrong respawn timer is a tidy countdown on the wrong tile or for the
wrong time: on the tile the npc died on instead of the spawn the engine puts it back on, on a spawn
whose own npc is already waiting, for an npc that only walked away, for a summon that never comes
back. And the table is generated, so a generator that misreads a default writes a wrong table that
compiles. Every one of those is below.

The generator mutations are caught by the test's --check against the content, so this needs the
content repo: beside this one, or named by DP_CONTENT.

    python3 tools/clienttests/mutate_npcrespawn.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
MODEL = os.path.join(BUILTIN, 'NpcRespawnTimers.java')
TABLE = os.path.join(BUILTIN, 'NpcRespawns.java')
PLUGIN = os.path.join(BUILTIN, 'NpcIndicatorsPlugin.java')
GENERATOR = os.path.join(ROOT, 'tools/bosstimers/make_respawns.py')
BOSSGEN = os.path.join(ROOT, 'tools/bosstimers/make_bosses.py')
RUNNER = os.path.join(HERE, 'run_npcrespawntest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

MUTS = [
    # ---- A DEATH.
    (MODEL, 'any npc leaving the scene taken as a death',
     '\t\tif (!dead) {\n\t\t\treturn false;\n\t\t}\n\t\tint[] as',
     '\t\tif (false) {\n\t\t\treturn false;\n\t\t}\n\t\tint[] as'),
    (MODEL, 'Old School\'s respawn for everything, a flat minute',
     '\t\t\tnow, now + ticks * TICK, name));',
     '\t\t\tnow, now + 100 * TICK, name));'),
    (MODEL, 'the timer put on the tile it died on, not its spawn',
     '\t\tthis.waiting.add(new Respawn(spawnId, row.x[best], row.z[best], row.level[best], row.size,',
     '\t\tthis.waiting.add(new Respawn(spawnId, x, z, level, row.size,'),
    (MODEL, 'a spawn already waiting chosen again for a second death beside it',
     '\t\t\t\tif (already != null) {\n\t\t\t\t\tcontinue;\n\t\t\t\t}',
     '\t\t\t\tif (false) {\n\t\t\t\t\tcontinue;\n\t\t\t\t}'),
    (MODEL, 'no reach: any spawn of the npc anywhere in the world',
     '\t\t\tif (paces > reach) {\n\t\t\t\tcontinue;\n\t\t\t}',
     ''),
    (MODEL, 'the floor ignored when picking a spawn',
     '\t\t\tif (row.level[i] != level) {\n\t\t\t\tcontinue;\n\t\t\t}',
     ''),
    (MODEL, 'with every spawn in reach waiting, nothing started at all',
     '\t\t\tbest = this.spawnFor(row, x, z, level, true);',
     '\t\t\tbest = -1;'),
    (MODEL, 'the newest waiting spawn taken over instead of the oldest',
     '\t\t\t\tscore = already.start;',
     '\t\t\t\tscore = -already.start;'),
    (MODEL, 'an npc that dies as another timed on the spawned one\'s respawnrate',
     '\t\tint ticks = as == null ? row.ticks : as[1];',
     '\t\tint ticks = row.ticks;'),
    (MODEL, 'an npc that dies as another not followed to the one placed',
     '\t\tint spawnId = as == null ? npcId : as[0];',
     '\t\tint spawnId = npcId;'),
    (MODEL, 'a 0-tick respawn given a timer that is over before it is drawn',
     '\t\tif (ticks <= 0) {',
     '\t\tif (ticks < 0) {'),
    (MODEL, 'a neighbour crossing the spawn early taken as the npc back',
     '\t\t\tif (whole <= 0 || now - r.start >= (long) (whole * BACK_AFTER)) {',
     '\t\t\tif (true) {'),
    (MODEL, 'an npc of another kind on the spawn taken as it back',
     '\t\t\treturn this.npcId == npcId && this.x == x && this.z == z && this.level == level;',
     '\t\t\treturn this.x == x && this.z == z && this.level == level;'),
    (MODEL, 'a timer left up after its time',
     '\t\t\tif (this.waiting.get(i).end <= now) {',
     '\t\t\tif (false) {'),

    # ---- THE TABLE.
    (TABLE, 'Hans moved by hand and not regenerated',
     '\t\t"0 100 50 1 3207,3233,0", // hans, default respawn',
     '\t\t"0 100 50 1 3208,3233,0", // hans, default respawn'),

    # ---- THE GENERATORS.
    (GENERATOR, 'the default reach misread as the wander range alone',
     'MAXRANGE_OVER_WANDER = 2',
     'MAXRANGE_OVER_WANDER = 0'),
    # Not "the spawned type's respawnrate for the dying one's": both pairs the content has today
    # happen to share a rate (the Queen's forms both default, the Kraken and its whirlpool both
    # 14), so that mutant is equivalent and no check could tell. Dropping the links is not.
    (GENERATOR, 'the npcs that die as another left unlinked',
     '            dies_as.append((npc_ids[died], npc_ids[spawned], rate, died, spawned))',
     '            pass'),
    (BOSSGEN, 'the spawn tile read without its square\'s offset',
     '        base_x, base_z = int(square.group(1)) * 64, int(square.group(2)) * 64',
     '        base_x, base_z = 0, 0'),
    (BOSSGEN, 'the default respawn misread as 90 ticks',
     'DEFAULT_RESPAWN = 100',
     'DEFAULT_RESPAWN = 90'),

    # ---- THE PLUGIN.
    (PLUGIN, 'the setting ignored, so every death is timed with it off',
     '\t\tif (!on) {\n\t\t\treturn false;\n\t\t}\n\t\treturn RESPAWN_EVERY',
     '\t\treturn RESPAWN_EVERY'),
    (PLUGIN, 'every npc timed with the setting on marked only',
     '\t\treturn RESPAWN_EVERY.equals(which) || matches(name, terms);',
     '\t\treturn true;'),
    (PLUGIN, 'the scene tile handed over as if it were a world tile',
     '\t\t\tthis.ctx.sceneToWorldX(event.sceneTileX), this.ctx.sceneToWorldZ(event.sceneTileZ),',
     '\t\t\tevent.sceneTileX, event.sceneTileZ,'),
    (PLUGIN, 'timers kept when the setting is turned off',
     '\t\t\t// Turned off: nothing is kept, so turning it back on does not show stale timers.\n\t\t\tthis.respawns.clear();',
     '\t\t\t// Turned off: nothing is kept, so turning it back on does not show stale timers.'),
    (PLUGIN, 'a timer on another floor drawn on this one',
     '\t\t\tif (r.level != plane) {\n\t\t\t\tcontinue;\n\t\t\t}',
     ''),
    (PLUGIN, 'a marked npc counting down in the plugin\'s colour, not its own',
     '\t\t\tint colour = respawnColour(r.name, this.names, fallback);',
     '\t\t\tint colour = fallback;'),
    (PLUGIN, 'the countdown rounded down, so the last second reads 0:00',
     '\t\treturn EffectTimers.text(remaining);',
     '\t\treturn EffectTimers.text(remaining - 999);'),
    (PLUGIN, 'the tile drawn without the timer written on it',
     '\t\t\t\tg.textCentredOutlined(this.ctx.getProjectedX(), this.ctx.getProjectedY(),\n\t\t\t\t\trespawnText(r.remaining(now)), colour);',
     ''),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isdir(CONTENT):
        print('mutate_npcrespawn: no content repo at %s - the generator mutations need it' % CONTENT)
        return 2
    orig = {}
    for path in (MODEL, TABLE, PLUGIN, GENERATOR, BOSSGEN):
        orig[path] = read_source(path)
    _work, inside = workspace('npcrespawn')
    env = dict(os.environ, DP_CONTENT=CONTENT, DP_ENGINE=ENGINE)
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
