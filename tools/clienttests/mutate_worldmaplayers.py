#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_worldmaplayerstest.py.

Breaks the World map plugin, the map's layer store, the window's use of it, the generated table
and its generator one plausible way at a time, and checks run_worldmaplayerstest notices - by
NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. A wrong map layer is a tidy dot in the wrong place: a shortcut on the
floor above the one it is on, a teleport point for a spell that lands where another already does,
a shortcut green for a player who cannot use it, a layer still on the map after its switch is off,
a tooltip that finds the point next door. And the table is generated, so a generator that drops a
rule writes a wrong table that compiles. Every one of those is below.

The generator mutations are caught by the test's --check against the content, so this needs the
content repo: beside this one, or named by DP_CONTENT.

    python3 tools/clienttests/mutate_worldmaplayers.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
PLUGIN = os.path.join(BUILTIN, 'WorldMapPlugin.java')
TABLE = os.path.join(BUILTIN, 'WorldMapPoints.java')
LAYERS = os.path.join(ROOT, 'src/main/java/jagex2/client/worldmap/MapLayers.java')
WINDOW = os.path.join(ROOT, 'src/main/java/jagex2/client/worldmap/MapWindow.java')
GENERATOR = os.path.join(ROOT, 'tools/worldmap/make_layers.py')
RUNNER = os.path.join(HERE, 'run_worldmaplayerstest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

MUTS = [
    # ---- THE LAYER STORE.
    (LAYERS, 'a layer set again added beside the old one rather than replacing it',
     '\t\t} else if (at >= 0) {\n\t\t\tnext.set(at, new Layer(key, title, colour, points));\n\t\t} else {',
     '\t\t} else {'),
    (LAYERS, 'an empty list leaving the layer on the map',
     '\t\t\tif (at >= 0) {\n\t\t\t\tnext.remove(at);\n\t\t\t}',
     ''),
    (LAYERS, 'the tooltip found from another floor',
     '\t\t\t\tif (p.level != level) {\n\t\t\t\t\tcontinue;\n\t\t\t\t}',
     ''),
    (LAYERS, 'no reach: the nearest point anywhere answers the mouse',
     '\t\t\t\tif (away <= bestAway) {',
     '\t\t\t\tif (best == null || away <= bestAway) {'),
    (LAYERS, 'a plugin\'s markup let into the tooltip',
     '\t\tStringBuilder out = new StringBuilder("<html><b>").append(escape(p.lines[0])).append("</b>");',
     '\t\tStringBuilder out = new StringBuilder("<html><b>").append(p.lines[0]).append("</b>");'),

    # ---- THE WINDOW.
    (WINDOW, 'the layers never painted',
     '\t\t\tMapWindow.this.drawLayers(g, originX, originZ, at,',
     '\t\t\tif (false) MapWindow.this.drawLayers(g, originX, originZ, at,'),
    (WINDOW, 'no tooltip on the map',
     '\t\t\t\t\tView.this.setToolTipText(MapWindow.this.layerTip(event.getX(), event.getY(),',
     '\t\t\t\t\tView.this.setToolTipText(null == null ? null : MapWindow.this.layerTip(event.getX(), event.getY(),'),

    # ---- THE PLUGIN.
    (PLUGIN, 'a switch turned off leaving its layer on the map',
     '\t\t\tif (!on[i]) {',
     '\t\t\tif (false) {'),
    (PLUGIN, 'a switch nobody notices changing, the map given its layers once',
     "\t\t\tnow.append(on[i] ? '1' : '0');",
     ''),
    (PLUGIN, 'the layers left on the map when the plugin is turned off',
     '\t\t\tthis.ctx.clearWorldMapLayer(PREFIX + LAYERS[i].name);',
     ''),
    (PLUGIN, 'exactly the level needed shown as not enough',
     '\t\t\tint drawn = colour >= 0 ? colour : level >= need ? CAN_GREEN : CANNOT_RED;',
     '\t\t\tint drawn = colour >= 0 ? colour : level > need ? CAN_GREEN : CANNOT_RED;'),
    (PLUGIN, 'every layer judged by Agility, quests and all',
     '\t\tint judge = layer == SHORTCUTS ? agility : -1;',
     '\t\tint judge = agility;'),
    (PLUGIN, 'the level needed shown as the first line of the tooltip',
     '\t\t\tSystem.arraycopy(parts, 2, lines, 0, lines.length);',
     '\t\t\tSystem.arraycopy(parts, 1, lines, 0, lines.length);'),

    # ---- THE TABLE.
    (TABLE, 'Varrock Teleport moved by hand and not regenerated',
     '\t\t"3213,3424,0|25|Varrock Teleport|Magic 25',
     '\t\t"3213,3425,0|25|Varrock Teleport|Magic 25'),

    # ---- THE GENERATOR.
    (GENERATOR, 'the agility courses counted as shortcuts',
     "COURSE_FILES = re.compile(r'(skill_agility/scripts/(\\w+_course|agility_guide)\\.rs2'",
     "COURSE_FILES = re.compile(r'(nothing/(\\w+_course|agility_guide)\\.rs2'"),
    (GENERATOR, 'a loc on a bridge tile left on the floor above',
     '            if level >= 1 and (base_x + x, base_z + z) in bridged:',
     '            if False:'),
    (GENERATOR, 'Tele Other and the group spells as points of their own',
     "        if spell.startswith('teleother_') or spell.startswith('tele_group_'):",
     '        if False:'),
    (GENERATOR, 'the two ends of one shortcut two points',
     "                           SITE_TILES['SHORTCUTS'], same_name=True),",
     "                           0, same_name=True),"),
    (GENERATOR, 'a jewellery destination left unnamed when its menu names it',
     "                    called.setdefault(int(number), text.rstrip('.'))",
     '                    pass'),
    (GENERATOR, "a jewellery destination named by a later menu that asks about something else",
     "                    called.setdefault(int(number), text.rstrip('.'))",
     "                    called[int(number)] = text.rstrip('.')"),
    (GENERATOR, 'willows called rare',
     'RARE_TREE_LEVEL = 35',
     'RARE_TREE_LEVEL = 30'),
    (GENERATOR, 'the fairy ring behind a quest label dropped',
     "        if not target.startswith('fairy_to_'):",
     "        if not target.startswith('fairy_to_') and False:"),
    (GENERATOR, 'two quests with one start person two points on one tile',
     '        names, actions = at.setdefault(tile, ([], []))',
     '        names, actions = at.setdefault(tile + (name,), ([], []))'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isdir(CONTENT):
        print('mutate_worldmaplayers: no content repo at %s - the generator mutations need it' % CONTENT)
        return 2
    orig = {}
    for path in (PLUGIN, TABLE, LAYERS, WINDOW, GENERATOR):
        orig[path] = read_source(path)
    _work, inside = workspace('worldmaplayers')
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
