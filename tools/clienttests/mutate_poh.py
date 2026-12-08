#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_pohtest.py.

Breaks the Player-owned house plugin, its generated table and the generator one plausible way at a
time, and checks run_pohtest notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. A label is only useful if it is on the right piece and says the right
thing: an altar's percentage counted from the scene's 8x8 rather than the house's, a torch that
can never be lit marked Lit, a setting that does not take its labels away.

    python3 tools/clienttests/mutate_poh.py [filter]
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from areas_mutate import GENERATOR, builtin, main  # noqa: E402  (after the sys.path line, necessarily)

PLUGIN = builtin('PohPlugin.java')
TABLE = builtin('PohData.java')

MUTS = [
    # ---- THE PLUGIN.
    (PLUGIN, 'the altar\'s tier counted from 0, not 1',
     '\t\treturn PohData.ALTAR_PERCENT[tier] + lit * PohData.ALTAR_LIT;',
     '\t\treturn PohData.ALTAR_PERCENT[tier - 1] + lit * PohData.ALTAR_LIT;'),
    (PLUGIN, 'the altar\'s room taken from the scene, not the world',
     '\t\tint roomX = (sceneTileX + sceneBaseX) >> 3;',
     '\t\tint roomX = sceneTileX >> 3;'),
    (PLUGIN, 'unlit lights counted towards the altar',
     '\t\t\tif (i >= 0 && PohData.KIND[i] == PohData.LIT && PohData.BURNER[i] && (loc.sceneTileX + sceneBaseX) >> 3 == roomX',
     '\t\t\tif (i >= 0 && PohData.KIND[i] != PohData.EXIT && (loc.sceneTileX + sceneBaseX) >> 3 == roomX'),
    (PLUGIN, 'a lit torch counted towards the altar',
     '\t\t\tif (i >= 0 && PohData.KIND[i] == PohData.LIT && PohData.BURNER[i] && (loc.sceneTileX + sceneBaseX) >> 3 == roomX',
     '\t\t\tif (i >= 0 && PohData.KIND[i] == PohData.LIT && (loc.sceneTileX + sceneBaseX) >> 3 == roomX'),
    (PLUGIN, 'a house taken to be anywhere east of 6400',
     '\t\treturn worldX >= INSTANCE_LOW && worldX <= INSTANCE_HIGH',
     '\t\treturn worldX <= INSTANCE_HIGH'),
    (PLUGIN, 'the labels left up after walking out of the house',
     '\t\t\tthis.found = new ArrayList<SceneLoc>();\n\t\t\treturn;\n\t\t}\n\t\tthis.found = this.ctx.findLocs',
     '\t\t\treturn;\n\t\t}\n\t\tthis.found = this.ctx.findLocs'),
    (PLUGIN, 'the portal setting ignored',
     '\t\t\t\treturn this.showPortals ? PohData.LABEL[i] : null;',
     '\t\t\t\treturn PohData.LABEL[i];'),
    (PLUGIN, 'unlit lights drawn in the lit colour',
     '\t\t\t\treturn PluginConfig.parseColour(this.unlitColour);',
     '\t\t\t\treturn PluginConfig.parseColour(this.litColour);'),

    # ---- THE TABLE AND THE GENERATOR.
    (TABLE, 'what a lit burner adds to the altar changed by hand',
     '\tstatic final int ALTAR_LIT = 50;',
     '\tstatic final int ALTAR_LIT = 25;'),
    (GENERATOR, 'a light paired by its name alone, so the dungeon\'s always-burning torch reads Lit',
     "        elif (name, c.get('model')) in unlit:",
     "        elif name in {n for n, _m in unlit}:"),
    (GENERATOR, 'the way out labelled something else',
     "            kind, label = 'EXIT', 'Exit'",
     "            kind, label = 'EXIT', 'Portal'"),
    (GENERATOR, 'every lit light taken for a burner, torches too',
     "    lit = [KIND_ORDER[r[0]] == 'LIT' and r[3] in burners for r in rows]",
     "    lit = [KIND_ORDER[r[0]] == 'LIT' for r in rows]\n    burners = set(range(sum(lit)))"),
    (GENERATOR, 'every altar written as the plainest',
     '        tiers.append(tier_of[item_of[r[3]]])',
     '        tiers.append(1)'),
]

if __name__ == '__main__':
    sys.exit(main('poh', 'run_pohtest.py', MUTS))
