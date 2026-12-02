#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_godwarstest.py.

Breaks the God Wars plugin, its altar clock, its generated table and the generator one plausible
way at a time, and checks run_godwarstest notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. An altar timer is a believable countdown whichever way it is wrong: ten
minutes from the click when the content wakes it on a minute boundary, started by Lumbridge's
altar saying the same words, missing the full-prayer click the content still charges, or
forgotten by a client restart the server does not forget.

    python3 tools/clienttests/mutate_godwars.py [filter]
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from areas_mutate import GENERATOR, builtin, main  # noqa: E402  (after the sys.path line, necessarily)

ALTAR = builtin('GodWarsAltar.java')
PLUGIN = builtin('GodWarsPlugin.java')
TABLE = builtin('GodWarsData.java')

MUTS = [
    # ---- THE CLOCK.
    (ALTAR, 'ten minutes from the click, not from the minute it was in',
     '\t\tthis.readyAt = (now / MINUTE + GodWarsData.ALTAR_MINUTES) * MINUTE;',
     '\t\tthis.readyAt = now + GodWarsData.ALTAR_MINUTES * MINUTE;'),
    (ALTAR, 'the dormant line\'s minutes counted from the second it arrived',
     '\t\t\tthis.readyAt = (now / MINUTE + minutes) * MINUTE;',
     '\t\t\tthis.readyAt = now + minutes * MINUTE;'),
    (ALTAR, 'the dormant line read from the wrong place, so its number is never found',
     '\t\tint at = GodWarsData.DORMANT.length();',
     '\t\tint at = GodWarsData.DORMANT.length() - 7;'),

    # ---- THE PLUGIN.
    (PLUGIN, 'an ordinary altar outside the dungeon starting the God Wars clock',
     '\t\t} else if (GodWarsAltar.isPrayed(event.message)\n'
     '\t\t\t&& GodWarsAltar.inDungeon(this.ctx.getWorldX(), this.ctx.getWorldZ())) {',
     '\t\t} else if (GodWarsAltar.isPrayed(event.message)) {'),
    (PLUGIN, 'another player typing the dormant line setting your clock',
     '\t\tif (event.type != 0 || !this.ctx.isLoggedIn()) {',
     '\t\tif (!this.ctx.isLoggedIn()) {'),
    (PLUGIN, 'a line before the first tick overwritten by the file',
     '\t\t// tick\'s load would otherwise put the file\'s older answer over it.\n\t\tthis.load();',
     '\t\t// tick\'s load would otherwise put the file\'s older answer over it.'),
    (PLUGIN, 'the clock not read back after a restart',
     '\t\tthis.altar.readyAt = readyAt(this.readData(FILE), name);',
     '\t\tthis.altar.readyAt = 0;'),
    (PLUGIN, 'lines whose time has passed kept in the file for ever',
     '\t\t\tif (readyAt(line, line.substring(0, bar)) > now) {',
     '\t\t\tif (true) {'),
    (PLUGIN, 'the /40 put on with the setting off',
     'this.showNeeded ? "/" + GodWarsData.KILLCOUNT_NEEDED : null);',
     '"/" + GodWarsData.KILLCOUNT_NEEDED);'),
    (PLUGIN, 'only the first devoted item of each god looked for',
     '\t\tfor (int i = 0; i < items.length; i++) {\n\t\t\tn += this.ctx.countWornObj(items[i]) > 0 ? 1 : 0;',
     '\t\tfor (int i = 0; i < 1; i++) {\n\t\t\tn += this.ctx.countWornObj(items[i]) > 0 ? 1 : 0;'),
    (PLUGIN, 'one devoted piece read as not enough',
     '\t\t\tif (worn[god] > 0) {',
     '\t\t\tif (worn[god] > 1) {'),

    # ---- THE TABLE AND THE GENERATOR.
    (TABLE, 'the full-prayer line dropped from the table by hand',
     '\t\t"You already have full prayer points.",\n',
     ''),
    (GENERATOR, 'the generator keeping the dormant line\'s whole first wording as its prefix',
     "    prefix = prefix[:prefix.rfind(' ') + 1]",
     "    prefix = dormant[0]"),
    (GENERATOR, 'the generator writing nine minutes for the altar',
     "        'minutes': int(const['gwd_altar_minutes']),",
     "        'minutes': 9,"),
]

if __name__ == '__main__':
    sys.exit(main('godwars', 'run_godwarstest.py', MUTS))
