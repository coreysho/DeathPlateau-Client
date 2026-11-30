#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_warriorsguildtest.py.

Breaks the Warriors' Guild plugin one plausible way at a time, and checks run_warriorsguildtest
notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every one of these draws a believable countdown: a minute of 60 ticks, a
timer stuck at 0:00 after a missed line, one left running in the lobby, one for an Attack cape that
pays nothing, the stair lobby counted as the room, a player's typed words restarting it.

    python3 tools/clienttests/mutate_warriorsguild.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
PLUGIN = os.path.join(BUILTIN, 'WarriorsGuildPlugin.java')
RUNNER = os.path.join(HERE, 'run_warriorsguildtest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    # ---- THE CLOCK.
    (PLUGIN, 'a minute of 60 ticks rather than the softtimer\'s 100',
     '\tstatic final int INTERVAL = 100;',
     '\tstatic final int INTERVAL = 60;'),
    (PLUGIN, 'the countdown stopping at nothing rather than going round',
     '\t\treturn INTERVAL - since % INTERVAL;',
     '\t\treturn Math.max(0, INTERVAL - since);'),
    (PLUGIN, 'the seconds rounded down, so a running timer reads 0:00',
     '\t\tint seconds = (ticks * 600 + 999) / 1000;',
     '\t\tint seconds = ticks * 600 / 1000;'),
    (PLUGIN, 'walking in again not restarting the minute',
     '\t\tthis.beat = this.tick;\n\t\tthis.drops = defender;',
     '\t\tthis.drops = defender;'),

    # ---- THE ROOMS.
    (PLUGIN, 'the top floor\'s stair lobby counted as the room',
     '\t\treturn !(x <= 2846 && z <= 3541);',
     '\t\treturn true;'),
    (PLUGIN, 'the basement\'s ladder room counted as the room',
     '\t\treturn !(x <= 2910 && z >= 9967);',
     '\t\treturn true;'),
    (PLUGIN, 'the top room on every plane',
     '\t\tif (level != 2 || x < 2838',
     '\t\tif (x < 2838'),
    (PLUGIN, 'the minute kept after walking out of the room',
     '\t\t\t// out of the room: the softtimer stops at its next beat (wguild.rs2:107-110)\n\t\t\tthis.reset();',
     '\t\t\t// out of the room: the softtimer stops at its next beat (wguild.rs2:107-110)'),

    # ---- THE WORDS.
    (PLUGIN, 'any chat line read, so a player typing the words restarts the timer',
     '\t\tif (event.type == CHAT_GAME && this.onMessage(event.message)) {',
     '\t\tif (this.onMessage(event.message)) {'),
    (PLUGIN, 'the defender read with the sentence in front of it',
     '\t\t\tthis.walkedIn(text.substring(prefix.length(), text.length() - DROP_END.length()));',
     '\t\t\tthis.walkedIn(text.substring(0, text.length() - DROP_END.length()));'),
    (PLUGIN, 'running out of tokens not noticed',
     '\t\t\tthis.outOfTokens = true;',
     '\t\t\tthis.outOfTokens = false;'),
    (PLUGIN, 'being shown out leaving the minute running',
     '\t\tif (text.equals(SHOWN_OUT)) {\n\t\t\tthis.reset();',
     '\t\tif (text.equals(SHOWN_OUT)) {'),

    # ---- THE CAPE AND THE BOXES.
    (PLUGIN, 'an Attack cape ignored, so it gets a countdown it never pays',
     '\t\tboolean cape = this.capeWorn();',
     '\t\tboolean cape = false;'),
    (PLUGIN, 'a trimmed Attack cape not counted',
     ' || this.ctx.countWornObj(ATTACK_CAPE_T) > 0;',
     ';'),
    (PLUGIN, 'the timer shown for a cape wearer even when the cape is noticed',
     '\t\tboolean wantTimer = this.showTimer && !cape && left > 0;',
     '\t\tboolean wantTimer = this.showTimer && left > 0;'),
    (PLUGIN, 'the count red only at none, not under ten',
     '\t\t\tthis.tokens.setTextColour(!cape && count < CHARGE ? 0xFF3030 : 0xFFFFFF);',
     '\t\t\tthis.tokens.setTextColour(!cape && count <= 0 ? 0xFF3030 : 0xFFFFFF);'),
    (PLUGIN, 'the Token count switch ignored',
     '\t\tif (this.showTokens) {',
     '\t\tif (true) {'),

    # ---- THE OUTLINES.
    (PLUGIN, 'the cyclopes outlined from outside the room',
     '\t\t\treturn this.highlightCyclopes && inRoom;',
     '\t\t\treturn this.highlightCyclopes;'),
    (PLUGIN, 'the rune armour left out of the armour range',
     '\t\treturn npcId >= ARMOUR_FIRST && npcId <= ARMOUR_LAST;',
     '\t\treturn npcId >= ARMOUR_FIRST && npcId < ARMOUR_LAST;'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    _work, inside = workspace('warriorsguild')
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
