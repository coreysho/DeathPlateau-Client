#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_orbstest.py.

Breaks the status orbs and the Regeneration Meter one plausible way at a time, and checks
run_orbstest notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Everything here fails quietly. An orb moved four pixels sits on the map
and still looks like an orb. A click that falls through walks you somewhere and nobody connects it
with the orb. A meter that takes one heal as proof, or lets a meal move its beat, draws a smooth
arc from the wrong tick - which looks exactly like a right one. Every one of those is below.

The orb-on-the-map mutation is caught by the test's check against the real minimap frame, so this
needs a packed cache (DP_ENGINE, or ../Engine-TS); the id mutations by the check against the
content (DP_CONTENT, or ../DeathPlateau-Content).

    python3 tools/clienttests/mutate_orbs.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
CLIENT_DIR = os.path.join(ROOT, 'src/main/java/jagex2/client')
ORBS = os.path.join(CLIENT_DIR, 'StatusOrbs.java')
CLIENT = os.path.join(CLIENT_DIR, 'Client.java')
QOL = os.path.join(CLIENT_DIR, 'QolSettings.java')
CTX = os.path.join(CLIENT_DIR, 'plugin/PluginContext.java')
MANAGER = os.path.join(CLIENT_DIR, 'plugin/PluginManager.java')
CLOCK = os.path.join(CLIENT_DIR, 'plugin/builtin/RegenClock.java')
PLUGIN = os.path.join(CLIENT_DIR, 'plugin/builtin/RegenMeterPlugin.java')
RUNNER = os.path.join(HERE, 'run_orbstest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

MUTS = [
    # ---- WHERE THE ORBS ARE.
    (ORBS, 'the special attack orb pushed four pixels onto the map',
     '\tpublic static final int[] CENTRE_X = { 16, 12, 13, 29 };',
     '\tpublic static final int[] CENTRE_X = { 16, 12, 13, 33 };'),
    (ORBS, 'the hitpoints orb up into the compass',
     '\tpublic static final int[] CENTRE_Y = { 46, 72, 98, 124 };',
     '\tpublic static final int[] CENTRE_Y = { 38, 72, 98, 124 };'),
    (ORBS, 'the hit test square, so it takes the corners off the walk-here round it',
     '\t\t\tif (dx * dx + dy * dy <= RADIUS * RADIUS) {\n\t\t\t\treturn orb;',
     '\t\t\tif (Math.abs(dx) <= RADIUS + 1 && Math.abs(dy) <= RADIUS + 1) {\n\t\t\t\treturn orb;'),

    # ---- WHAT AN ORB SHOWS.
    (ORBS, 'the number red when full and green when empty',
     '\t\treturn 0xFF0000 | ((part * 2) << 8);',
     '\t\treturn 0x00FF00 | ((part * 2) << 16);'),
    (ORBS, 'a full orb\'s number a hair off green',
     '\t\tif (part >= 255) {\n\t\t\treturn 0x00FF00;',
     '\t\tif (part > 255) {\n\t\t\treturn 0x00FF00;'),
    (ORBS, 'one point left drawn as an empty well',
     '\t\treturn Math.max(1, (value * rows + max - 1) / max);',
     '\t\treturn value * rows / max;'),
    (ORBS, 'the walking and running orbs the same colour',
     '\t\tif (orb == RUN && !lit) {',
     '\t\tif (false) {'),
    (ORBS, 'the special attack read from the varp next door',
     '\tpublic static final int VARP_SA_ENERGY = 300;',
     '\tpublic static final int VARP_SA_ENERGY = 301;'),
    (ORBS, 'the rim the meter draws on moved in over the number',
     '\tpublic static final double RIM_INNER = LINE_EDGE;',
     '\tpublic static final double RIM_INNER = WELL_EDGE - 2;'),

    # ---- THE CLIENT.
    (CLIENT, 'a click on an orb falling through to walk-here',
     '\t\t\t\t&& StatusOrbs.orbAt(super.mouseClickX - MAP_X, super.mouseClickY - 4) != -1) {',
     '\t\t\t\t&& false) {'),
    (CLIENT, 'only a left click taken, a right-click left for the walk code',
     '\t\tif (super.mouseClickButton != 0 && this.statusOrbsShown()',
     '\t\tif (super.mouseClickButton == 1 && this.statusOrbsShown()'),
    (CLIENT, 'the F9 switch ignored',
     '\t\treturn QolSettings.on(QolSettings.STATUS_ORBS);',
     '\t\treturn true;'),
    (CLIENT, 'the special attack orb drawn from run energy',
     '\t\tStatusOrbs.draw(StatusOrbs.SPECIAL, this.varps[StatusOrbs.VARP_SA_ENERGY] / 10, 100, true,',
     '\t\tStatusOrbs.draw(StatusOrbs.SPECIAL, this.runenergy, 100, true,'),
    (CLIENT, 'the orbs drawn after the plugins\' minimap layer, over the meter\'s arcs',
     '\t\tthis.drawStatusOrbs(); // Orbs round: before the plugins\' minimap layer, which draws the meter on them\n',
     ''),
    (QOL, 'the orbs off by default',
     '\t\tfalse, true, true, true\n',
     '\t\tfalse, true, false, true\n'),
    (CTX, 'ctx.getStatusOrb still answering with the orbs switched off',
     '\t\tif (orb < 0 || orb >= jagex2.client.StatusOrbs.COUNT || !this.client.statusOrbsShown()) {',
     '\t\tif (orb < 0 || orb >= jagex2.client.StatusOrbs.COUNT) {'),
    (MANAGER, 'the Regeneration Meter left off the built-in list',
     '\t\t"jagex2.client.plugin.builtin.RegenMeterPlugin"\n',
     '\t\t"jagex2.client.plugin.builtin.NoSuchPlugin"\n'),

    # ---- THE CLOCK.
    (CLOCK, 'one heal taken as proof of the phase',
     '\t\tif (this.agrees(tick, expected, 2)) {',
     '\t\tif (true) {'),
    (CLOCK, 'a meal off the beat moving a known beat',
     '\t\t\tif (this.onPhase(tick)) {\n\t\t\t\tthis.anchor = tick;\n\t\t\t} else if',
     '\t\t\tif (true) {\n\t\t\t\tthis.anchor = tick;\n\t\t\t} else if'),
    (CLOCK, 'no slack for a beat that arrives a tick late',
     '\tstatic final int SLACK = 1;',
     '\tstatic final int SLACK = 0;'),
    (CLOCK, 'a beat that never came never dropping the lock',
     '\t\tif (this.touched >= tick - 2 * SLACK) {\n\t\t\treturn false;\n\t\t}\n\t\tthis.reset();',
     '\t\tif (this.touched >= tick - 2 * SLACK) {\n\t\t\treturn false;\n\t\t}'),
    (CLOCK, 'a beat hidden under a hit read as a beat that never came',
     '\t\tif (this.touched >= tick - 2 * SLACK) {\n\t\t\treturn false;',
     '\t\tif (false) {\n\t\t\treturn false;'),
    (CLOCK, 'Rapid Heal run dry never learned: one half beat is enough to halve it',
     '\t\t\t\treturn ++this.halfBeats >= 2;',
     '\t\t\t\treturn ++this.halfBeats >= 1;'),
    (CLOCK, 'a reset that forgets the period but not the changes it learned from',
     '\t\tthis.period = 0;\n\t\tthis.seenCount = 0;',
     '\t\tthis.period = 0;'),

    # ---- THE METER.
    (PLUGIN, 'a Rapid Heal press leaving the old phase drawn',
     '\t\tif (rapidHeal != this.rapidHealWas) {\n\t\t\tthis.hp.reset();\n\t\t}',
     '\t\tif (rapidHeal != this.rapidHealWas) {\n\t\t}'),
    (PLUGIN, 'Rapid Heal\'s 50 ticks never expected',
     '\t\t\t\tthis.hp.observe(now, rapidHealOn ? RAPID : NORMAL);',
     '\t\t\t\tthis.hp.observe(now, NORMAL);'),
    (PLUGIN, 'a hitpoints level gained counted as a heal',
     '\t\t\tif (baseIs == baseWas && naturalHitpoints(was, is, baseWas, rapidHealOn)) {',
     '\t\t\tif (naturalHitpoints(was, is, baseWas, rapidHealOn)) {'),
    (PLUGIN, 'the Hitpoints cape\'s two a beat not counted',
     '\t\t\treturn is == was + 1 || is == was + 2 && !rapidHealOn && is <= base;',
     '\t\t\treturn is == was + 1;'),
    (PLUGIN, 'an overheal\'s arc filling up instead of running down',
     '\t\treturn is > base ? 1 - part : part;',
     '\t\treturn part;'),
    (PLUGIN, 'an arc at full hitpoints whether asked for or not',
     '\t\tif (is == base && !this.showWhenFull) {',
     '\t\tif (false) {'),
    (PLUGIN, 'a special off a full bar not taken as the timer starting',
     '\t\t\tthis.spec.start(now, SPEC_PERIOD);',
     '\t\t\tthis.spec.noise(now);'),
    (PLUGIN, 'a full bar keeping a phase its timer no longer has',
     '\t\t\tthis.spec.reset();\n\t\t\treturn;',
     '\t\t\treturn;'),
    (PLUGIN, 'the arc starting at three o\'clock',
     '\t\tdouble a = Math.atan2(dx, -dy) / (2 * Math.PI);',
     '\t\tdouble a = Math.atan2(dy, dx) / (2 * Math.PI);'),
    (PLUGIN, 'the arc drawn on the number instead of the rim',
     '\tstatic final double RIM_IN = 1.4;',
     '\tstatic final double RIM_IN = 3.4;'),
    (PLUGIN, 'info boxes as well as the arcs with the orbs on',
     '\t\tboolean fallback = this.infoBoxes && !orbs;',
     '\t\tboolean fallback = this.infoBoxes;'),
    (PLUGIN, 'the info boxes ignoring their switch',
     '\t\tboolean fallback = this.infoBoxes && !orbs;',
     '\t\tboolean fallback = !orbs;'),
    (PLUGIN, 'Rapid Heal read from Rapid Restore\'s varp',
     '\tstatic final int VARP_RAPID_HEAL = 90;',
     '\tstatic final int VARP_RAPID_HEAL = 89;'),
    (PLUGIN, 'seconds rounded down, so a box says 0s with a tick to go',
     '\t\treturn ((ticks * 3 + 4) / 5) + "s";',
     '\t\treturn (ticks * 3 / 5) + "s";'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isfile(os.path.join(ENGINE, 'data/pack/client/media')):
        print('mutate_orbs: no packed cache at %s - the orb placement mutations need it' % ENGINE)
        return 2
    if not os.path.isdir(CONTENT):
        print('mutate_orbs: no content repo at %s - the id mutations need it' % CONTENT)
        return 2
    paths = sorted(set(m[0] for m in MUTS))
    orig = {}
    for path in paths:
        orig[path] = read_source(path)
    _work, inside = workspace('orbs')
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
