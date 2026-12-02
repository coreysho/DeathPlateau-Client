#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_playerindicatorstest.py.

Breaks Player indicators one plausible way at a time. Most of what can go wrong is the ORDER of the
groups: a friend in your clan drawn as clan, a switched-off group claiming people instead of
passing them on, "everyone else" repainting your friends.

    python3 tools/clienttests/mutate_playerindicators.py [filter]
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from markers_mutate import BUILTIN, HERE, run  # noqa: E402

PLUGIN = os.path.join(BUILTIN, 'PlayerIndicatorsPlugin.java')
RUNNER = os.path.join(HERE, 'run_playerindicatorstest.py')

MUTS = [
    (PLUGIN, 'a switched-off friends group still claiming friends',
     'if (friend && this.friends) {',
     'if (friend) {'),
    (PLUGIN, 'everyone else taking friends and clan-mates too',
     'return !friend && !clanMate && this.others ? OTHER : -1;',
     'return this.others ? OTHER : -1;'),
    (PLUGIN, 'a friend in your clan drawn as clan',
     '\t\tboolean friend = this.ctx.isFriend(name);\n',
     '\t\tboolean friend = this.ctx.isFriend(name) && !this.ctx.isClanMember(name);\n'),
    (PLUGIN, 'yourself marked with the switch off',
     'return this.self ? SELF : -1;',
     'return SELF;'),
    (PLUGIN, 'tiles drawn with the switch off',
     '\t\t\tif (this.tiles) {\n\t\t\t\tTileIndicatorsPlugin',
     '\t\t\tif (true) {\n\t\t\t\tTileIndicatorsPlugin'),
    (PLUGIN, 'the name always over the head',
     'AT_FEET.equals(this.namePosition) ? 0 : TAG_HEIGHT',
     'TAG_HEIGHT'),
    (PLUGIN, 'the combat level always shown',
     'this.level && p.combatLevel > 0 ?',
     'p.combatLevel > 0 ?'),
    (PLUGIN, 'a dot added over your own white one',
     '\t\t\tif (p.self) {\n\t\t\t\tcontinue;\n\t\t\t}\n',
     ''),
    (PLUGIN, 'minimap dots with the setting off',
     'if (!this.minimap || !this.ctx.isLoggedIn() || !this.anyGroup()) {',
     'if (!this.ctx.isLoggedIn() || !this.anyGroup()) {'),
    (PLUGIN, 'rows about npcs and items coloured as if they were people',
     'if (at < 0 || !"whi".equals(MenuSwaps.parseKind(option, at))) {',
     'if (at < 0) {'),
    (PLUGIN, 'menu rows coloured with the setting off',
     'if (!this.menuColour || !this.anyGroup()) {',
     'if (!this.anyGroup()) {'),
    (PLUGIN, 'the players walked every frame when nothing is on',
     'if (!this.ctx.isLoggedIn() || !this.anyGroup() || (!names && !this.tiles)) {',
     'if (!this.ctx.isLoggedIn()) {'),
]

if __name__ == '__main__':
    sys.exit(run('playerindicators', MUTS, RUNNER))
