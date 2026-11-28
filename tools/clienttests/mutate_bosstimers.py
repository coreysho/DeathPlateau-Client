#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_bosstimerstest.py.

Breaks the Boss timers plugin, its generated table and the generator one plausible way at a time,
and checks run_bosstimerstest notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. A wrong respawn timer is a box with a believable countdown: one started
by a boss that only walked out of view, one counting Old School's 90 seconds for a general this
server brings back in 60, one for Jad, who never comes back at all. And the table is generated,
so a generator that quietly reads the wrong default or forgets an exclusion writes a wrong table
that compiles. Every one of those is below.

The generator mutations are caught by the test's --check against the content, so this needs the
content repo: beside this one, or named by DP_CONTENT.

    python3 tools/clienttests/mutate_bosstimers.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
MODEL = os.path.join(BUILTIN, 'BossRespawnTimers.java')
TABLE = os.path.join(BUILTIN, 'BossRespawns.java')
PLUGIN = os.path.join(BUILTIN, 'BossTimersPlugin.java')
GENERATOR = os.path.join(ROOT, 'tools/bosstimers/make_bosses.py')
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client/Client.java')
RUNNER = os.path.join(HERE, 'run_bosstimerstest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

MUTS = [
    # ---- A DEATH.
    (MODEL, 'any boss leaving the scene taken as a death',
     '\t\tif (!dead) {\n\t\t\t// Walked out of view, or you did',
     '\t\tif (false) {\n\t\t\t// Walked out of view, or you did'),
    (MODEL, 'Old School\'s 90 seconds for every boss',
     '\t\tthis.waiting.add(new Respawn(index, now, now + BossRespawns.TICKS[index] * TICK));',
     '\t\tthis.waiting.add(new Respawn(index, now, now + 90000));'),
    (MODEL, 'a second death of the same boss adding a second box',
     '\t\tthis.forget(index);\n\t\tthis.waiting.add(',
     '\t\tthis.waiting.add('),
    (MODEL, 'the latest back listed first',
     '\t\t\t\treturn a.end < b.end ? -1 : a.end > b.end ? 1 : 0;',
     '\t\t\t\treturn a.end < b.end ? 1 : a.end > b.end ? -1 : 0;'),
    (MODEL, 'a box left up after its boss is back',
     '\t\t\tif (this.waiting.get(i).end <= now) {',
     '\t\t\tif (false) {'),
    (MODEL, 'seeing the flying Queen read as her being back',
     '\t\t\tif (BossRespawns.SPAWN[this.waiting.get(i).index] == npcId) {',
     '\t\t\tif (BossRespawns.NPC[this.waiting.get(i).index] == npcId) {'),

    # ---- THE TABLE.
    (TABLE, 'the Kraken retimed by hand and not regenerated',
     '\t\t14, // scripts/areas/area_kraken_cove/configs/kraken.npc:82',
     '\t\t15, // scripts/areas/area_kraken_cove/configs/kraken.npc:82'),

    # ---- THE GENERATOR.
    (GENERATOR, 'the default respawn misread as 90 ticks',
     'DEFAULT_RESPAWN = 100',
     'DEFAULT_RESPAWN = 90'),
    (GENERATOR, 'bosses spawned by script kept in, so Jad gets a respawn timer',
     "        if npc_ids.get(spawned) not in spawns:",
     "        if False:"),
    (GENERATOR, 'the Kraken\'s whirlpool forgotten, so the Kraken drops out of the table',
     "    'kraken': 'kraken_whirlpool',\n",
     ''),
    (GENERATOR, 'the pet looked for without following the death script\'s jump to its label',
     '    for label in re.findall(r\'@(\\w+)\', text):',
     '    for label in []:'),

    # ---- THE PLUGIN.
    (PLUGIN, 'the pet never put on the box',
     '\t\t\t\t\tbox.setObjIcon(BossRespawns.PET[respawn.index]);\n',
     ''),
    (PLUGIN, 'an expired box taken off the row but kept in the plugin\'s map',
     '\t\t\t\tthis.removeInfoBox(entry.getValue());\n\t\t\t\tit.remove();',
     '\t\t\t\tthis.removeInfoBox(entry.getValue());'),

    # ---- THE CLIENT.
    (CLIENT, 'an npc nobody ever hit counted as dead, its health bar never sent',
     'gone.field1144 > 0 && gone.field1143 <= 0',
     'gone.field1143 <= 0'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isdir(CONTENT):
        print('mutate_bosstimers: no content repo at %s - the generator mutations need it' % CONTENT)
        return 2
    orig = {}
    for path in (MODEL, TABLE, PLUGIN, GENERATOR, CLIENT):
        orig[path] = read_source(path)
    _work, inside = workspace('bosstimers')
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
