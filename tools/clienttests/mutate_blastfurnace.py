#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_blastfurnacetest.py.

Breaks the Blast furnace plugin one plausible way at a time and checks run_blastfurnacetest
notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Each of these still draws a believable picture: a belt that goes red at the
wrong moment, a dispenser that says "take them" to a player about to burn their hands, a fee timer
running for someone with 60 Smithing or restarting every tick the Foreman's line stays open, a
notice for the bucket of water you threw yourself. The id mutations are caught by the checks
against the content, so this needs the content repo: beside this one, or named by DP_CONTENT.

    python3 tools/clienttests/mutate_blastfurnace.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
PLUGIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin/BlastFurnacePlugin.java')
RUNNER = os.path.join(HERE, 'run_blastfurnacetest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    # ---- THE COLOURS.
    (PLUGIN, 'the belt red while the bars glow instead of while they pour',
     'return state == DISPENSER_POURING ? RED : GREEN;',
     'return state == DISPENSER_HOT ? RED : GREEN;'),
    (PLUGIN, 'ice gloves forgotten, so glowing bars are never green',
     'return state == DISPENSER_COOLED || (state == DISPENSER_HOT && iceGloves);',
     'return state == DISPENSER_COOLED;'),
    (PLUGIN, 'glowing bars green without ice gloves',
     'return state == DISPENSER_COOLED || (state == DISPENSER_HOT && iceGloves);',
     'return state >= DISPENSER_HOT;'),
    (PLUGIN, 'the belt\'s clickbox drawn with its setting off',
     'if (loc.id == CONVEYOR_BELT && this.showConveyorBelt) {',
     'if (loc.id == CONVEYOR_BELT) {'),

    # ---- THE FOREMAN.
    (PLUGIN, 'the fee timed at 60 Smithing, where there is no fee',
     ' && this.smithingLevel() < FREE_LEVEL',
     ''),
    (PLUGIN, 'the timer started again every tick his line stays open',
     'if (showing && !this.paidShowing && ',
     'if (showing && '),
    (PLUGIN, 'anybody\'s chat box taken for the Foreman\'s',
     'if (!FOREMAN.equals(',
     'if (FOREMAN == null && !FOREMAN.equals('),
    (PLUGIN, 'six minutes instead of the queue\'s ten',
     'FEE_TICKS = 1000;',
     'FEE_TICKS = 600;'),
    (PLUGIN, 'the time-up line ignored, so the box outlives the fee',
     'ChatMatcher.strip(event.message).trim().equals(EXPIRED_LINE)',
     'false'),
    (PLUGIN, 'a player typing the time-up line ends the timer',
     'if (event.type == 0 && event.message != null &&',
     'if (event.message != null &&'),
    (PLUGIN, 'the timer kept over a logout, which the fee is not',
     '\t\t\tthis.stopTimer();\n\t\t\tthis.lastDispenser = -1;',
     '\t\t\tthis.lastDispenser = -1;'),

    # ---- THE MACHINE.
    (PLUGIN, 'iron ore read off the iron bars\' counter',
     '\t\t951, // blast_furnace_iron_ore',
     '\t\t942, // blast_furnace_iron_ore'),
    (PLUGIN, 'empty counters put on the panel',
     '\t\t\tif (amount > 0) {',
     '\t\t\tif (amount >= 0) {'),
    (PLUGIN, 'the panel shown away from the furnace',
     'if (!this.ctx.isLoggedIn() || !this.beltInView()) {',
     'if (!this.ctx.isLoggedIn()) {'),

    # ---- THE NOTICE.
    (PLUGIN, 'a notice for bars you cooled yourself',
     'if (before < 0 || before >= DISPENSER_HOT || now < DISPENSER_HOT) {',
     'if (before < 0 || now < DISPENSER_HOT) {'),
    (PLUGIN, 'the notice sent with its switch off',
     'if (notice != null && this.barsNotification) {',
     'if (notice != null) {'),
    (PLUGIN, 'the hot and ready notices the wrong way round',
     'return takeable(now, iceGloves) ? READY_NOTICE : HOT_NOTICE;',
     'return takeable(now, iceGloves) ? HOT_NOTICE : READY_NOTICE;'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isdir(CONTENT):
        print('mutate_blastfurnace: no content repo at %s - the id mutations need it' % CONTENT)
        return 2
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    _work, inside = workspace('blastfurnace')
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
