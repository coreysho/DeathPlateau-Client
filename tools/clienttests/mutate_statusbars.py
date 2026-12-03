#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_statusbarstest.py.

Breaks the Status bars plugin and the two PluginContext methods it added one plausible way at a
time, and checks run_statusbarstest notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every one of these draws a believable bar. A fill against the boosted
level, a heal shown capped, a special attack off the neighbouring varp, a bar left green for ever
after a poison ran out, a repaint asked for fifty times a second, bars drawn over the prayer book:
each is a red or a green rectangle where a red or a green rectangle should be.

The id checks read ../Engine-TS's packed varp.dat and the content, so this wants both: beside this
repo, or named by DP_ENGINE and DP_CONTENT.

    python3 tools/clienttests/mutate_statusbars.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
PLUGIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin/StatusBarsPlugin.java')
CONTEXT = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/PluginContext.java')
RUNNER = os.path.join(HERE, 'run_statusbarstest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

MUTS = [
    # ---- WHAT A BAR SHOWS.
    (PLUGIN, 'hitpoints filled against the current level, so a hurt player reads full',
     '\t\t\treturn new Bar(mode, level(levels, SKILL_HITPOINTS), level(bases, SKILL_HITPOINTS), colour, alpha,',
     '\t\t\treturn new Bar(mode, level(levels, SKILL_HITPOINTS), level(levels, SKILL_HITPOINTS), colour, alpha,'),
    (PLUGIN, 'special attack read as the raw varp, so 555 says 100',
     '\t\t\treturn new Bar(mode, Math.max(0, Math.min(special / 10, 100)), 100, SPECIAL, SPECIAL_ALPHA, 0, 0, 0);',
     '\t\t\treturn new Bar(mode, Math.max(0, Math.min(special, 100)), 100, SPECIAL, SPECIAL_ALPHA, 0, 0, 0);'),
    (PLUGIN, 'special attack off the neighbouring varp, sa_attack',
     '\tstatic final int VARP_SPECIAL = 300;',
     '\tstatic final int VARP_SPECIAL = 301;'),
    (PLUGIN, 'a special attack never sent drawn as an empty bar',
     '\t\t\tif (special < 0) {\n\t\t\t\treturn null;',
     '\t\t\tif (special < -1) {\n\t\t\t\treturn null;'),
    (PLUGIN, 'poison never colours the hitpoints bar',
     '\t\t\tint colour = poisonState == Poison.VENOMED ? VENOMED : poisonState == Poison.POISONED ? POISONED : HEALTH;',
     '\t\t\tint colour = HEALTH;'),
    (PLUGIN, 'venom drawn in poison\'s green',
     'poisonState == Poison.VENOMED ? VENOMED : ',
     'poisonState == Poison.VENOMED ? POISONED : '),
    (PLUGIN, 'an active prayer not shown',
     '\t\t\tboolean on = who.prayerActive();',
     '\t\t\tboolean on = false;'),
    (PLUGIN, 'the newer prayers\' last varp forgotten',
     '\t\t1209, 1210, 1211, 1212, 1213, 1214, 1215, 1216\n',
     '\t\t1209, 1210, 1211, 1212, 1213, 1214, 1215\n'),
    (PLUGIN, 'the fill truncated rather than rounded, a pixel short of RuneLite\'s',
     '\t\treturn Math.max(0, (int) Math.round(ratio * size));',
     '\t\treturn Math.max(0, (int) (ratio * size));'),
    (PLUGIN, '"Nothing" spelled as a real mode, so that bar never draws',
     '\tstatic final String DISABLED = "Nothing";',
     '\tstatic final String DISABLED = "Special attack";'),

    # ---- THE RESTORE SECTION.
    (PLUGIN, 'the heal shown capped, so the overheal never appears',
     '\t\t\t\treturn Math.max(c.theoretical, 0);',
     '\t\t\t\treturn Math.max(c.relative(), 0);'),
    (PLUGIN, 'a Zamorak brew\'s damage drawn as a heal',
     '\t\t\t\treturn Math.max(c.theoretical, 0);',
     '\t\t\t\treturn Math.abs(c.theoretical);'),
    (PLUGIN, 'the overheal drawn in the ordinary heal colour',
     '\t\t\t\tcolour = OVERHEAL;\n\t\t\t\talpha = OVERHEAL_ALPHA;\n',
     ''),
    (PLUGIN, 'the heal drawn over the fill, not on top of it',
     '\t\t\tint top = fillTop - healH;',
     '\t\t\tint top = fillTop - healH + healH / 2;'),
    (PLUGIN, 'the hover counted with a menu open',
     '\t\tif (this.ctx.isMenuOpen()) {\n\t\t\treturn -1;',
     '\t\tif (false) {\n\t\t\treturn -1;'),
    (PLUGIN, 'restoration ignores its switch',
     '\t\tif (this.enableRestorationBars && hoveredObj >= 0) {',
     '\t\tif (hoveredObj >= 0) {'),

    # ---- POISON.
    (PLUGIN, 'a poison never runs out',
     '\t\t\tif (this.state != NONE && tick - this.seen > WINDOW) {',
     '\t\t\tif (false) {'),
    (PLUGIN, 'an antipoison cures venom outright, not to poison',
     '\t\t\t\tif (this.state == VENOMED) {\n\t\t\t\t\tthis.set(POISONED, tick);',
     '\t\t\t\tif (false) {\n\t\t\t\t\tthis.set(POISONED, tick);'),
    (PLUGIN, 'dying leaves the bar green',
     '\t\t\t\t|| text.equals(CURED_SELF) || text.endsWith(CURED_BY) || text.equals(DEAD)) {',
     '\t\t\t\t|| text.equals(CURED_SELF) || text.endsWith(CURED_BY)) {'),
    (PLUGIN, 'anyone typing "You have been poisoned!" poisons you',
     '\t\tif (event.type == 0 && (event.sender == null || event.sender.length() == 0)) {',
     '\t\tif (true) {'),
    (PLUGIN, 'a splat still showing counted again every frame',
     '\t\tthis.lastSplat = newest;\n',
     ''),

    # ---- WHERE AND WHEN.
    (PLUGIN, 'the bars drawn whatever the panel shows, over the prayer book',
     '\t\t\tint[][] strips = strips(plugin.bag(), g.width());',
     '\t\t\tint[][] strips = strips(new int[] { 16, 8, 158, 248 }, g.width());'),
    (PLUGIN, 'the left bar runs up to the bag with no gap',
     '\t\tint leftW = bag[0] - GAP - EDGE;',
     '\t\tint leftW = bag[0] - EDGE;'),
    (PLUGIN, '"100" centred off the panel\'s edge',
     '\t\t\tint tx = Math.max(0, Math.min(x + (w - tw) / 2, g.width() - tw));',
     '\t\t\tint tx = x + (w - tw) / 2;'),
    (PLUGIN, 'a repaint asked for every tick, changed or not',
     '\t\tif (!now.equals(this.drawn)) {',
     '\t\tif (true) {'),
    (PLUGIN, 'a change never repainted, so the cached panel keeps the old bar',
     '\t\t\tthis.drawn = now;\n\t\t\tthis.ctx.requestSidebarRedraw();',
     '\t\t\tthis.drawn = now;'),
    (PLUGIN, 'turning it off leaves the bars on the cached panel',
     '\t\t\t// the bars are part of the cached panel\'s picture: paint it once more without them\n\t\t\tthis.ctx.requestSidebarRedraw();',
     '\t\t\t// the bars are part of the cached panel\'s picture: paint it once more without them'),
    (PLUGIN, 'the plugin turns itself on for everyone',
     '\tkey = "status-bars",\n\tapiLevel = 21\n)',
     '\tkey = "status-bars",\n\tapiLevel = 21,\n\tenabledByDefault = true\n)'),
    (CONTEXT, 'the bag\'s width without its margins, so the right bar lands on the bag',
     '\t\treturn new int[] { at[0], at[1], com.width * (CELL + com.marginX) - com.marginX,',
     '\t\treturn new int[] { at[0], at[1], com.width * CELL,'),
    (CONTEXT, 'any grid on any panel, not the one showing',
     '\t\tif (!locate(0, 0, open, 0, comId, at)) {\n\t\t\treturn null;\n\t\t}\n\t\treturn new int[] { at[0], at[1], com.width * (CELL',
     '\t\tif (!locate(0, 0, open, 0, comId, at)) {\n\t\t\tat[0] = 16;\n\t\t\tat[1] = 8;\n\t\t}\n\t\treturn new int[] { at[0], at[1], com.width * (CELL'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isdir(CONTENT) or not os.path.isdir(ENGINE):
        print('mutate_statusbars: no content at %s or no engine at %s - the id checks need both'
              % (CONTENT, ENGINE))
        return 2
    orig = {}
    for path in (PLUGIN, CONTEXT):
        orig[path] = read_source(path)
    _work, inside = workspace('statusbars')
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
