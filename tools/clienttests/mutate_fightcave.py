#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_fightcavetest.py.

Breaks the Fight Cave plugin one plausible way at a time and checks run_fightcavetest notices -
and notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. The plugin is told nothing but chat, and builds every wave itself. A
threshold one out, a tier walk that starts a step low or a heading over the wrong wave all still
draw a neat box of monsters with levels - just not the ones about to spawn - and a line the
plugin stops recognising leaves the box up after you have left the cave.

    python3 tools/clienttests/mutate_fightcave.py [filter]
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
WAVES = os.path.join(BUILTIN, 'FightCaveWaves.java')
PLUGIN = os.path.join(BUILTIN, 'FightCavePlugin.java')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
RUNNER = os.path.join(HERE, 'run_fightcavetest.py')

MUTS = [

    # ---- THE WAVE BUILDER.
    (WAVES, 'a threshold one short, so Ket-Zek heads wave 30',
     '\tstatic final int[] THRESHOLD = { 1, 3, 7, 15, 31 };',
     '\tstatic final int[] THRESHOLD = { 1, 3, 7, 15, 30 };'),
    (WAVES, 'the walk starting a tier low, so Ket-Zek never spawns',
     '\t\t\tint tier = THRESHOLD.length - 1;',
     '\t\t\tint tier = THRESHOLD.length - 2;'),
    (WAVES, 'a tier skipped when it fits exactly',
     '\t\t\twhile (tier >= 0 && THRESHOLD[tier] > left) {',
     '\t\t\twhile (tier >= 0 && THRESHOLD[tier] >= left) {'),
    (WAVES, "Jad's wave built like any other",
     '\t\tif (wave < 1 || wave >= JAD_WAVE) {\n\t\t\treturn out;',
     '\t\tif (wave < 1 || wave > JAD_WAVE) {\n\t\t\treturn out;'),
    (WAVES, "Ket-Zek's level misremembered",
     '\tstatic final int[] LEVEL = { 22, 45, 90, 180, 360 };',
     '\tstatic final int[] LEVEL = { 22, 45, 90, 180, 365 };'),
    (WAVES, 'the weakest listed first',
     '\t\tfor (int tier = counts.length - 1; tier >= 0; tier--) {',
     '\t\tfor (int tier = 0; tier < counts.length; tier++) {'),
    (WAVES, "Jad's healers left off his wave",
     '\t\t\tout.add(line(HEALERS, HEALER_NAME, HEALER_LEVEL) + ", called later");\n',
     ''),
    (WAVES, "Tz-Kek's id taken from its unused 377 twin",
     '\tstatic final int[] NPC_ID = { 2734, 2736, 2739, 2741, 2743 };',
     '\tstatic final int[] NPC_ID = { 2734, 2737, 2739, 2741, 2743 };'),

    # ---- THE CHAT.
    (PLUGIN, "the colour tags left on, so the game's own wave line matches nothing",
     '\t\tString plain = ChatMatcher.strip(message).trim();',
     '\t\tString plain = message.trim();'),
    (PLUGIN, 'public chat able to set the wave',
     '\t\tif (event.type == CHAT_GAME) {',
     '\t\tif (true) {'),
    (PLUGIN, 'the exit not ending the run',
     'plain.equals(FULL) || plain.equals(LEAVE) || ',
     'plain.equals(FULL) || '),
    (PLUGIN, 'a full cave left looking like a run',
     '\t\t} else if (plain.equals(FULL) || ',
     '\t\t} else if ('),
    (PLUGIN, 'killing Jad not ending the run',
     '\n\t\t\t\t|| plain.equals(JAD_DEFEATED)) {',
     ') {'),
    (PLUGIN, 'a wave past 63 believed',
     '\t\treturn n >= 1 && n <= FightCaveWaves.WAVES ? n : 0;',
     '\t\treturn n >= 1 ? n : 0;'),
    (PLUGIN, 'logging out not leaving the cave',
     '\t\t// Logging out in the cave is leaving it (~fightcave_logout, fightcave.rs2:224-228).\n\t\tthis.inCave = false;\n\t\tthis.wave = 0;',
     '\t\t// Logging out in the cave is leaving it (~fightcave_logout, fightcave.rs2:224-228).'),

    # ---- THE BOX.
    (PLUGIN, 'the next wave shown as the one you are on',
     '\t\t\t\tout.add(heading("Next wave", this.wave + 1));\n\t\t\t\tout.addAll(FightCaveWaves.monsters(this.wave + 1));',
     '\t\t\t\tout.add(heading("Next wave", this.wave + 1));\n\t\t\t\tout.addAll(FightCaveWaves.monsters(this.wave));'),
    (PLUGIN, 'the current wave shown whatever was chosen',
     '\t\tboolean current = !SHOW_NEXT.equals(this.waveDisplay);',
     '\t\tboolean current = true;'),
    (PLUGIN, 'a wave 64 offered after Jad',
     '\t\t\tif (this.wave >= FightCaveWaves.WAVES) {',
     '\t\t\tif (this.wave > FightCaveWaves.WAVES) {'),
]

def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in (WAVES, PLUGIN,):
        orig[path] = read_source(path)
    if not os.path.isdir(CONTENT):
        print('no content repo at %s - the mutations only it can catch will survive, honestly'
              % CONTENT)
    env = dict(os.environ, DP_CONTENT=CONTENT)
    _work, inside = workspace('fightcave')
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
