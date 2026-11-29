#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_timerstest.py.

Breaks the Timers plugin one plausible way at a time and checks run_timerstest notices - and
notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below still draws a box with a countdown in it. A
superantipoison read as an antipoison is 90 seconds where it is 6 minutes; a weaker sip that
shortens a stronger one, a freeze restarted by a splash in its immune ticks, an antifire that
keeps counting through a logout, a stun timed for a pocket the table does not have - each is a
number a player trusts and nobody can check from the game. So it is checked here.

    python3 tools/clienttests/mutate_timers.py [filter]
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
MODEL = os.path.join(BUILTIN, 'EffectTimers.java')
PLUGIN = os.path.join(BUILTIN, 'TimersPlugin.java')
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client/Client.java')
RUNNER = os.path.join(HERE, 'run_timerstest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

MUTS = [
    # ---- WHICH POTION.
    (MODEL, 'any superantipoison ever clicked taken as the one just drunk',
     'boolean superPotion = now - this.potionAt <= POTION_WINDOW && contains(SUPERANTIPOISON_OBJS, this.potionObj);',
     'boolean superPotion = contains(SUPERANTIPOISON_OBJS, this.potionObj);'),
    (MODEL, 'an antipoison timed as 90 seconds of 20-tick poison steps',
     '\t\t5 * 30 * TICK, PAUSE, FLOOR, OBJ_ANTIPOISON, -1);',
     '\t\t5 * 20 * TICK, PAUSE, FLOOR, OBJ_ANTIPOISON, -1);'),
    (MODEL, 'antifire at 500 ticks',
     '\t\t600 * TICK, PAUSE, REPLACE, OBJ_ANTIFIRE, -1);',
     '\t\t500 * TICK, PAUSE, REPLACE, OBJ_ANTIFIRE, -1);'),

    # ---- A SECOND START.
    (MODEL, 'a weaker antipoison cutting a stronger one short',
     '\t\tif (was != null && kind.refresh == FLOOR && was.end >= end) {',
     '\t\tif (false) {'),

    # ---- HOLDS.
    (MODEL, 'Protect from Magic halving a jade bolt too',
     '\t\tif (protectMagic && hold != JADE_BOLT) {',
     '\t\tif (protectMagic) {'),
    (MODEL, 'no immune ticks after a hold, so a splash restarts it',
     '\t\tthis.freezeImmuneUntil = end + FREEZE_IMMUNE;',
     '\t\tthis.freezeImmuneUntil = end;'),
    (MODEL, 'a hold that ignores the player walking off',
     '\t\t\t// squares away (pvp_magic.rs2:351) and that leaves no other trace on this side.\n\t\t\tthis.running.remove("freeze");',
     '\t\t\t// squares away (pvp_magic.rs2:351) and that leaves no other trace on this side.\n'),
    (MODEL, 'Ice Burst read as the graphic NAMED ice_burst, which Ice Blitz lands',
     '\t\t\tcase GFX_ICE_BURST:\n\t\t\t\treturn ICE_BURST;',
     '\t\t\tcase GFX_ICE_BURST:\n\t\t\t\treturn ICE_BLITZ;'),
    (MODEL, 'death leaving the poison immunity up',
     '\t\t\tthis.stopSlot("poison");\n',
     ''),

    # ---- THE MINUTE TIMERS.
    (MODEL, 'a minute timer counted from now rather than from the minute it is in',
     '\t\treturn (Math.floorDiv(now, MINUTE) + minutes) * MINUTE;',
     '\t\treturn now + minutes * MINUTE;'),
    (MODEL, 'the home teleport starting on its last graphic, cancelled or not',
     '\t\tif (graphic == GFX_HOME_TELEPORT) {\n\t\t\tthis.homeAt = now;',
     '\t\tif (graphic == GFX_HOME_TELEPORT) {\n\t\t\tthis.startAt(HOME_TELEPORT, now, minuteEnd(now, 15));'),
    (MODEL, 'any altar starting the God Wars altar timer',
     '\t\t\tif (this.altarAt >= 0 && now - this.altarAt <= ALTAR_WINDOW) {',
     '\t\t\tif (true) {'),

    # ---- OTHER STARTS.
    (MODEL, 'anybody\'s "Taste vengeance!" ending yours',
     '\t\tif (VENGEANCE_SAY.equals(text) && sameName(sender, self)) {',
     '\t\tif (VENGEANCE_SAY.equals(text)) {'),
    (MODEL, 'every pickpocket stun 8 ticks',
     '\t\tif (indexOf(STUN_POCKETS_10, pocket) >= 0) {\n\t\t\treturn 10;',
     '\t\tif (indexOf(STUN_POCKETS_10, pocket) >= 0) {\n\t\t\treturn 8;'),
    (MODEL, 'a stun from anywhere timed as a pickpocket\'s',
     '\t\treturn indexOf(STUN_POCKETS_8, pocket) >= 0 ? 8 : 0;',
     '\t\treturn 8;'),

    # ---- THE WARNING AND THE TEXT.
    (MODEL, 'every timer warning for its last minute, so a freeze is red from the start',
     '\t\tlong warnAt = total >= 5 * MINUTE ? MINUTE : total / 5;',
     '\t\tlong warnAt = MINUTE;'),
    (MODEL, 'the countdown rounded down, so a live timer reads 0:00',
     '\t\tlong seconds = (remaining + 999) / 1000;',
     '\t\tlong seconds = remaining / 1000;'),

    # ---- LOGGING OUT.
    (MODEL, 'a paused antifire counting on through the logout',
     '\t\t\t\t\ttimer.end = now + timer.paused;',
     '\t\t\t\t\ttimer.end = timer.end + 0 * timer.paused;'),
    (MODEL, 'Charge kept through a logout the server never restarts it after',
     '\t\t700 * TICK, CLEAR, REPLACE, -1, COM_CHARGE);',
     '\t\t700 * TICK, PAUSE, REPLACE, -1, COM_CHARGE);'),
    (MODEL, 'whoever logs in next getting the last account\'s timers',
     '\t\tList<Timer> back = this.away.remove(this.account);',
     '\t\tList<Timer> back = this.away.isEmpty() ? null : this.away.remove(this.away.keySet().iterator().next());'),
    (MODEL, 'a minute timer not written to the file',
     '\t\t\t\t\tline(out, this.account, timer, timer.end, -1);\n',
     ''),

    # ---- THE PLUGIN.
    (PLUGIN, 'public chat read as game messages, so anyone can start your timers',
     '\t\tif (event.type == CHAT_GAME) {',
     '\t\tif (event.type == CHAT_GAME || event.type == CHAT_PUBLIC) {'),
    (PLUGIN, 'a switched-off timer still given a box',
     '\t\t\tif (!this.shown(timer.kind.group)) {\n\t\t\t\tcontinue;\n\t\t\t}\n',
     ''),
    (PLUGIN, 'the warning never coloured',
     '\t\t\tbox.setTextColour(EffectTimers.warning(timer, now) ? 0xFF3030 : 0xFFFFFF);',
     '\t\t\tbox.setTextColour(0xFFFFFF);'),
    (PLUGIN, 'the freeze switch answering for Charge',
     '\t\t} else if (EffectTimers.GROUP_FREEZE.equals(group)) {\n\t\t\treturn this.showFreezes;',
     '\t\t} else if (EffectTimers.GROUP_FREEZE.equals(group)) {\n\t\t\treturn this.showCharge;'),

    # ---- THE CLIENT.
    (CLIENT, 'every player\'s graphics posted as if they were yours',
     '\t\t\tif (arg2 == localPlayer && this.plugins != null) {\n\t\t\t\tthis.plugins.onLocalGraphic(',
     '\t\t\tif (this.plugins != null) {\n\t\t\t\tthis.plugins.onLocalGraphic('),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in (MODEL, PLUGIN, CLIENT):
        orig[path] = read_source(path)
    _work, inside = workspace('timers')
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
