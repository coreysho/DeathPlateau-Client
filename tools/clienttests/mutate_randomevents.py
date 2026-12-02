#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_randomeventstest.py.

Breaks the Random events plugin, the context's face-entity reading, the generated table and the
generator one plausible way at a time, and checks run_randomeventstest notices - by NAMING a check,
not by crashing.

WHY THIS NEEDS A SUITE. Read the face-entity wrong and every genie in town is yours, or none is;
move the wrong menu rows and YOUR random event's Talk-to sits under Walk here, where a left click
can no longer answer it.

    python3 tools/clienttests/mutate_randomevents.py [filter]
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from areas_mutate import CONTEXT, GENERATOR, builtin, main  # noqa: E402  (after the sys.path line, necessarily)

PLUGIN = builtin('RandomEventsPlugin.java')
TABLE = builtin('RandomEventData.java')

MUTS = [
    # ---- THE CONTEXT.
    (CONTEXT, 'the local player\'s slot compared the wrong way',
     '\t\treturn entity - 32768 == this.client.localPid ? FACING_YOU : FACING_ANOTHER_PLAYER;',
     '\t\treturn entity - 32768 != this.client.localPid ? FACING_YOU : FACING_ANOTHER_PLAYER;'),
    (CONTEXT, 'an npc facing another npc read as facing a player',
     '\t\tif (entity < 32768) {\n\t\t\treturn FACING_AN_NPC;',
     '\t\tif (entity < 32768) {\n\t\t\treturn FACING_ANOTHER_PLAYER;'),
    (CONTEXT, 'an outlevelled npc\'s row left at its +2000 action',
     '\t\tif (action >= 2000) {\n\t\t\taction -= 2000;\n\t\t}\n\t\tint paramA',
     '\t\tint paramA'),
    (CONTEXT, 'every npc facing anyone counted as facing you',
     '\t\t\tif (this.facing(npc.field1156) != FACING_YOU) {',
     '\t\t\tif (this.facing(npc.field1156) == FACING_NOBODY) {'),

    # ---- THE PLUGIN.
    (PLUGIN, 'RuneLite\'s sixty-tick cooldown dropped',
     '\t\tif (message == null || tick - this.lastNotified < COOLDOWN) {',
     '\t\tif (message == null) {'),
    (PLUGIN, 'any npc facing you announced as a random event',
     '\t\t\tif (!npc.isNpc() || !RandomEventData.isEventNpc(npc.npcId)) {',
     '\t\t\tif (!npc.isNpc()) {'),
    (PLUGIN, 'an event announced every tick it stays',
     '\t\t\tif (!this.facing.contains(npc.npcId) && message == null) {',
     '\t\t\tif (message == null) {'),
    (PLUGIN, 'logging in on a room taken as being taken there',
     '\t\tif (onRoom && this.inRoom != null && !this.inRoom.booleanValue() && message == null) {',
     '\t\tif (onRoom && (this.inRoom == null || !this.inRoom.booleanValue()) && message == null) {'),
    (PLUGIN, 'an event facing nobody pushed down as if it were somebody else\'s',
     '\t\treturn npcId >= 0 && facing == PluginContext.FACING_ANOTHER_PLAYER && RandomEventData.isEventNpc(npcId);',
     '\t\treturn npcId >= 0 && facing != PluginContext.FACING_YOU && RandomEventData.isEventNpc(npcId);'),
    (PLUGIN, 'rows pushed down while you are in an event\'s room yourself',
     '\t\tif (!this.pushDown || this.inRoom == null || this.inRoom.booleanValue()) {',
     '\t\tif (!this.pushDown || this.inRoom == null) {'),
    (PLUGIN, 'the pushed rows moved one by one from stale indices',
     '\t\t\t\tthis.ctx.deprioritiseMenuEntry(order[j]);',
     '\t\t\t\tthis.ctx.deprioritiseMenuEntry(this.rows[j]);'),

    # ---- THE TABLE AND THE GENERATOR.
    (TABLE, 'the first random event npc dropped from the table by hand',
     '\tstatic final int[] NPC = {\n\t\t',
     '\tstatic final int[] NPC = {\n\t\t// '),
    (GENERATOR, 'the generator naming the room north of each landing',
     '            square = (x // 64, z // 64)',
     '            square = (x // 64, z // 64 + 1)'),
    (GENERATOR, 'the generator looking for event npcs among the scripts, where there are none',
     "    configs = read_configs(content, 'npc', under='scripts/macro events')",
     "    configs = read_configs(content, 'npc', under='scripts/macro events/scripts')"),
]

if __name__ == '__main__':
    sys.exit(main('randomevents', 'run_randomeventstest.py', MUTS))
