#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_barrowstest.py.

Breaks the Barrows plugin, its model, its generated table and the generator one plausible way at a
time, and checks run_barrowstest notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every number the plugin shows is a bit range of a varp, and one wrong
range is a believable wrong answer: a potential short of the brothers' two points, the tunnel
pinned on the brother beside the right one, a drain counted from a login that started nothing.

    python3 tools/clienttests/mutate_barrows.py [filter]
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from areas_mutate import GENERATOR, builtin, main  # noqa: E402  (after the sys.path line, necessarily)

RUN = builtin('BarrowsRun.java')
DRAIN = builtin('BarrowsDrain.java')
PLUGIN = builtin('BarrowsPlugin.java')
TABLE = builtin('BarrowsData.java')

MUTS = [
    # ---- THE RUN.
    (RUN, 'the brothers\' two points each left out of the potential',
     '\t\treturn Math.min(pool + this.brothersSlain() * BarrowsData.POTENTIAL_BROTHER, BarrowsData.POTENTIAL_MAX);',
     '\t\treturn Math.min(pool, BarrowsData.POTENTIAL_MAX);'),
    (RUN, 'the monster pool not capped at 1000',
     '\t\tint pool = Math.min(this.monsterPool(), BarrowsData.POTENTIAL_CAP);',
     '\t\tint pool = this.monsterPool();'),
    (RUN, 'the tunnel brother read without taking the plus one off',
     '\t\t\tif (BarrowsData.BIT[i] == entry - 1) {',
     '\t\t\tif (BarrowsData.BIT[i] == entry) {'),
    (RUN, 'the percentage to a whole number instead of RuneLite\'s tenth',
     '\t\tint tenths = (int) Math.round(this.potential() * 1000.0 / BarrowsData.POTENTIAL_MAX);',
     '\t\tint tenths = (int) Math.round(this.potential() * 100.0 / BarrowsData.POTENTIAL_MAX) * 10;'),
    (RUN, 'the blood rune band drawn yellow, not RuneLite\'s green',
     '\t\t\treturn 0x00FF00;',
     '\t\t\treturn 0xFFFF00;'),
    (RUN, 'the drain\'s size forgetting the slain brothers',
     '\t\treturn BarrowsData.DRAIN_BASE + this.brothersSlain();',
     '\t\treturn BarrowsData.DRAIN_BASE;'),
    (RUN, 'the puzzle answer guessed rather than read from the table',
     '? BarrowsData.PUZZLE_ANSWER[puzzle] : -1;',
     '? puzzle % 3 : -1;'),

    # ---- THE DRAIN.
    (DRAIN, 'a login underground taken as an arrival, so a drain that is not running is shown',
     '\t\t} else if (this.where != UNSEEN && now != this.where) {',
     '\t\t} else if (now != this.where) {'),
    (DRAIN, 'the passage from a crypt to the tunnels not starting the count again',
     '\t\t} else if (this.where != UNSEEN && now != this.where) {',
     '\t\t} else if (this.where == NOWHERE) {'),
    (DRAIN, 'a drain line heard on the surface starting a count',
     '\t\tif (this.where == CRYPT || this.where == TUNNEL) {\n\t\t\tthis.anchor = tick;',
     '\t\tif (true) {\n\t\t\tthis.anchor = tick;'),

    # ---- THE PLUGIN.
    (PLUGIN, 'the run read before the server has sent its varps',
     '\t\tboolean known = this.ctx.isVarpSent(BarrowsData.VARP_RUN) && this.ctx.isVarpSent(BarrowsData.VARP_KILLS);',
     '\t\tboolean known = true;'),
    (PLUGIN, 'the two varps swapped',
     'return new BarrowsRun(this.ctx.getVarp(BarrowsData.VARP_RUN), this.ctx.getVarp(BarrowsData.VARP_KILLS), known);',
     'return new BarrowsRun(this.ctx.getVarp(BarrowsData.VARP_KILLS), this.ctx.getVarp(BarrowsData.VARP_RUN), known);'),
    (PLUGIN, 'a player typing the drain\'s line resetting the count',
     '\t\tif (event.type == 0 && BarrowsData.DRAIN_MESSAGE.equals(event.message)) {',
     '\t\tif (BarrowsData.DRAIN_MESSAGE.equals(event.message)) {'),
    (PLUGIN, 'the puzzle outlined with the window shut',
     '|| this.ctx.getOpenInterfaceId() != BarrowsData.PUZZLE_INTERFACE) {',
     ') {'),
    (PLUGIN, 'the door setting read once and never again',
     '\t\tthis.tick = event.count;\n\t\tthis.applyDoors();',
     '\t\tthis.tick = event.count;'),
    (PLUGIN, 'the door\'s green left on when the plugin stops',
     '\tprotected void shutDown() {\n\t\tthis.ctx.setBarrowsDoorsHighlighted(false);',
     '\tprotected void shutDown() {'),
    (PLUGIN, 'the tunnel brother shown with the setting off',
     '\t\tint tunnel = showTunnel && run.inProgress() ? run.tunnelBrother() : -1;',
     '\t\tint tunnel = run.inProgress() ? run.tunnelBrother() : -1;'),

    # ---- THE TABLE AND THE GENERATOR.
    (TABLE, 'the kills varp renumbered by hand',
     '\tstatic final int VARP_KILLS = 453;',
     '\tstatic final int VARP_KILLS = 454;'),
    (GENERATOR, 'the generator writing one point a brother',
     "'per_brother': int(const['barrows_potential_brother']),",
     "'per_brother': 1,"),
    (GENERATOR, 'the generator reading a coord\'s local x and z the wrong way round',
     '    return level, mx * 64 + lx, mz * 64 + lz',
     '    return level, mx * 64 + lz, mz * 64 + lx'),
]

if __name__ == '__main__':
    sys.exit(main('barrows', 'run_barrowstest.py', MUTS))
