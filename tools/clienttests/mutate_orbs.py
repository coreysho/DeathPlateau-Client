#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_orbstest.py.

Breaks the status orbs and the Regeneration Meter one plausible way at a time, and checks
run_orbstest notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Everything here fails quietly. An orb moved four pixels, a number a pixel
off centre, a fill drawn solid, an arc stroked with round ends: each still looks like an orb, and
only the comparison with Old School's cache and RuneLite's stroke says it is not theirs. A click that falls through walks you somewhere and nobody connects it
with the orb. A meter that takes one heal as proof, or lets a meal move its beat, draws a smooth
arc from the wrong tick - which looks exactly like a right one. Every one of those is below.

The placement and drawing mutations are caught against an Old School cache (DP_OSRS_CACHE, or
../caches/osrs-2746) and the client's font in the packed cache (DP_ENGINE, or ../Engine-TS); the id
mutations against the content (DP_CONTENT, or ../DeathPlateau-Content).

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
ARC = os.path.join(CLIENT_DIR, 'plugin/OrbArc.java')
LAYOUT = os.path.join(CLIENT_DIR, 'Layout.java')
MANAGER = os.path.join(CLIENT_DIR, 'plugin/PluginManager.java')
CLOCK = os.path.join(CLIENT_DIR, 'plugin/builtin/RegenClock.java')
PLUGIN = os.path.join(CLIENT_DIR, 'plugin/builtin/RegenMeterPlugin.java')
RUNNER = os.path.join(HERE, 'run_orbstest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')
OSRS_CACHE = os.environ.get('DP_OSRS_CACHE') or os.path.join(os.path.dirname(ROOT), 'caches', 'osrs-2746')

MUTS = [
    # ---- WHERE THE ORBS ARE (held against interface 160 and 548 in the Old School cache).
    (ORBS, 'the special attack orb pushed four pixels onto the map',
     '\tpublic static final int[] ORB_X = { 0, 0, 10, 32 };',
     '\tpublic static final int[] ORB_X = { 0, 0, 10, 36 };'),
    (ORBS, 'the hitpoints orb up into the compass',
     '\tpublic static final int[] ORB_Y = { 37, 71, 103, 128 };',
     '\tpublic static final int[] ORB_Y = { 33, 71, 103, 128 };'),
    (ORBS, 'the orbs hung off the minimap panel instead of the corner of the screen',
     '\tpublic static final int ROOT_X = 516;',
     '\tpublic static final int ROOT_X = 545;'),
    (ORBS, 'the ball a pixel left in its frame',
     '\tpublic static final int BALL_X = 27;',
     '\tpublic static final int BALL_X = 26;'),
    (ORBS, 'the number a pixel up in its plaque',
     '\tpublic static final int TEXT_Y = 16;',
     '\tpublic static final int TEXT_Y = 15;'),
    (ORBS, 'the hit test the frame\'s box, so its clear corners take the walk-here round it',
     ' && sprite[FRAME][y * ORB_W + x] != 0) {',
     ') {'),

    # ---- WHAT AN ORB SHOWS (held against client script 449, run, and the cache's sprites).
    (ORBS, 'the colour above half dividing by the max, not the half',
     '\t\t\treturn rgb(255 - 255 * (value - half) / half, 255, 0);',
     '\t\t\treturn rgb(255 - 255 * (value - half) / max, 255, 0);'),
    # (Dropping script 449's own hold of the value to the max is no mutation: proc 246 holds the
    # red to 0 anyway, so a boosted stat is green either way. Its hold is the one that matters.)
    (ORBS, 'proc 246\'s hold of the red dropped, so an odd max wraps the colour',
     '\t\tr = Math.max(0, Math.min(255, r));\n',
     ''),
    (ORBS, 'the empty rows rounded up, so one point down shows as a row gone',
     '\t\treturn BALL * (max - value) / max;',
     '\t\treturn (BALL * (max - value) + max - 1) / max;'),
    (ORBS, 'the fill drawn solid',
     '\tpublic static final int FILL_TRANS = 25;',
     '\tpublic static final int FILL_TRANS = 0;'),
    (ORBS, 'the 7 laid out with 377\'s advance, a pixel narrow',
     '\tpublic static final int[] DIGIT_ADVANCE = { 7, 4, 7, 6, 5, 6, 7, 6, 7, 7 };',
     '\tpublic static final int[] DIGIT_ADVANCE = { 7, 4, 7, 6, 5, 6, 7, 5, 7, 7 };'),
    (ORBS, 'the number with no shadow',
     '\t\t\tglyph(layer, font, c, gx + 1, gy + 1, 0);\n',
     ''),
    (ORBS, 'the number left-aligned in its plaque',
     '\t\tint x = ox + TEXT_X + (TEXT_W - width) / 2;',
     '\t\tint x = ox + TEXT_X;'),
    (ORBS, 'the walking and running balls swapped',
     '{ { 2, 3, 4 }, { 6, 7 }, { 10, 11 }, { 14, 15 } }',
     '{ { 2, 3, 4 }, { 6, 7 }, { 11, 10 }, { 14, 15 } }'),
    (ORBS, 'the empty ball not clipped, so a full orb looks empty',
     'plot(layer, EMPTY, ox + BALL_X, oy + BALL_Y, poisoned, emptyRows(value[orb], max[orb]));',
     'plot(layer, EMPTY, ox + BALL_X, oy + BALL_Y, poisoned, BALL);'),
    (ORBS, 'the special attack read from the varp next door',
     '\tpublic static final int VARP_SA_ENERGY = 300;',
     '\tpublic static final int VARP_SA_ENERGY = 301;'),
    (ORBS, 'the meter\'s arc laid a pixel off RuneLite\'s',
     '\t\tint x0 = ORB_X[orb] - LAYER_X + BALL_X - ARC_PAD;',
     '\t\tint x0 = ORB_X[orb] - LAYER_X + BALL_X - ARC_PAD + 1;'),
    (ARC, 'the arc stroked with round ends',
     'BasicStroke.CAP_BUTT',
     'BasicStroke.CAP_ROUND'),
    (ARC, 'the arc starting at three o\'clock',
     'DIAMETER, DIAMETER, 90.d,',
     'DIAMETER, DIAMETER, 0.d,'),

    # ---- THE CLIENT.
    (CLIENT, 'a click on an orb falling through to walk-here',
     '\t\t\t\t&& StatusOrbs.orbAt(super.mouseClickX, super.mouseClickY) != -1) {',
     '\t\t\t\t&& false) {'),
    (CLIENT, 'only a left click taken, a right-click left for the walk code',
     '\t\tif (super.mouseClickButton != 0 && this.statusOrbsDrawn',
     '\t\tif (super.mouseClickButton == 1 && this.statusOrbsDrawn'),
    (CLIENT, 'the F9 switch ignored',
     '\t\treturn QolSettings.on(QolSettings.STATUS_ORBS);',
     '\t\treturn true;'),
    (CLIENT, 'the special attack orb drawn from run energy',
     '\t\t\tthis.varps[StatusOrbs.VARP_SA_ENERGY] / 10 }',
     '\t\t\tthis.runenergy }'),
    (CLIENT, 'the run orb never lit',
     '\t\t\tthis.varps[StatusOrbs.VARP_OPTION_RUN] == 1 ? 1 : 0,',
     '\t\t\t0,'),
    (CLIENT, 'the orbs drawn after the plugins\' minimap layer',
     '\t\tthis.drawStatusOrbs(); // Orbs round: over the dots, under the plugins\' minimap layer\n',
     ''),
    (CLIENT, 'the plaques on the stone never drawn',
     '\t\t\tthis.areaMapback.draw(4, MAP_X, super.graphics);\n\t\t\tthis.drawStatusOrbsOnFrame();\n',
     '\t\t\tthis.areaMapback.draw(4, MAP_X, super.graphics);\n'),
    (CLIENT, 'the special attack orb\'s bottom rows never put on the strip above the tabs',
     '\t\t\tthis.drawStatusOrbsOnStrip();\n',
     ''),
    (LAYOUT, 'a click on an orb over the scene in resizable walking',
     '\t\t\tif (hit.at(fx, fy)) {\n\t\t\t\treturn MINIMAP;',
     '\t\t\tif (false) {\n\t\t\t\treturn MINIMAP;'),
    (ORBS, 'the orbs\' hit test never handed to Layout',
     '\t\tLayout.offPanel = new Layout.FixedHit() {',
     '\t\tLayout.FixedHit unused = new Layout.FixedHit() {'),
    (LAYOUT, 'fit() forgetting the special attack orb hangs below the minimap',
     'PANEL_RECT[MINIMAP][3] + ORBS_BELOW_MINIMAP + PANEL_RECT[SIDEBAR][3]',
     'PANEL_RECT[MINIMAP][3] + PANEL_RECT[SIDEBAR][3]'),
    (QOL, 'the orbs off by default',
     '\t\tfalse, true, true, true, true\n',
     '\t\tfalse, true, false, true, true\n'),
    (CTX, 'ctx.getStatusOrb still answering with the orbs switched off',
     '\t\tif (orb < 0 || orb >= jagex2.client.StatusOrbs.COUNT || !this.client.statusOrbsShown()) {',
     '\t\tif (orb < 0 || orb >= jagex2.client.StatusOrbs.COUNT) {'),
    (CTX, 'ctx.setStatusOrbArc doing nothing',
     '\t\tjagex2.client.StatusOrbs.setArc(orb, part, OrbArc.mask(part), colour);\n',
     ''),
    (MANAGER, 'the Regeneration Meter left off the built-in list',
     '\t\t"jagex2.client.plugin.builtin.RegenMeterPlugin",\n',
     '\t\t"jagex2.client.plugin.builtin.NoSuchPlugin",\n'),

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
     '\t\t\tif (baseIs == baseWas && naturalHitpoints(was, is, baseWas, rapidHealOn, this.regenBracelet)) {',
     '\t\t\tif (naturalHitpoints(was, is, baseWas, rapidHealOn, this.regenBracelet)) {'),
    (PLUGIN, 'the Hitpoints cape\'s two a beat not counted',
     '\t\t\tint most = (rapidHealOn ? 1 : 2) * (regenBracelet ? 2 : 1);',
     '\t\t\tint most = 1 * (regenBracelet ? 2 : 1);'),
    (PLUGIN, 'a regen bracelet ignored',
     '\t\t\tint most = (rapidHealOn ? 1 : 2) * (regenBracelet ? 2 : 1);',
     '\t\t\tint most = (rapidHealOn ? 1 : 2);'),
    (PLUGIN, 'a heal stopped short by base not counted',
     '\t\t\treturn heal == 1 || heal == 2 && most >= 2 || heal == most || heal < most && is == base;',
     '\t\t\treturn heal == 1 || heal == 2 && most >= 2 || heal == most;'),
    (PLUGIN, 'a heal past base counted',
     '\t\t\tif (heal < 1 || is > base) {',
     '\t\t\tif (heal < 1) {'),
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
    (PLUGIN, 'the hitpoints arc in the orb\'s own red, not RuneLite\'s brighter one',
     '\tstatic final int HITPOINTS_COLOUR = brighter(0x9B0703);',
     '\tstatic final int HITPOINTS_COLOUR = 0x9B0703;'),
    (PLUGIN, 'the special attack arc drawn round the prayer orb',
     '\t\tthis.ctx.setStatusOrbArc(PluginContext.ORB_SPECIAL, special, SPECIAL_COLOUR);',
     '\t\tthis.ctx.setStatusOrbArc(PluginContext.ORB_PRAYER, special, SPECIAL_COLOUR);'),
    (PLUGIN, 'the arcs left on the orbs after the meter is switched off',
     '\t\tthis.forget();\n\t\tthis.arcs(-1, -1);\n',
     '\t\tthis.forget();\n'),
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
    if not os.path.isfile(os.path.join(OSRS_CACHE, '8.flatcache')):
        print('mutate_orbs: no Old School cache at %s (DP_OSRS_CACHE) - the placement mutations need it' % OSRS_CACHE)
        return 2
    paths = sorted(set(m[0] for m in MUTS))
    orig = {}
    for path in paths:
        orig[path] = read_source(path)
    _work, inside = workspace('orbs')
    env = dict(os.environ, DP_CONTENT=CONTENT, DP_ENGINE=ENGINE, DP_OSRS_CACHE=OSRS_CACHE)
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
