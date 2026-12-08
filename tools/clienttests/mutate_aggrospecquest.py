#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_aggrospecquesttest.py - NPC Aggression Timer, Special
Attack Counter, Smelting, Quest List and API level 28.

Breaks the four plugins and the API under them one plausible way at a time and checks
run_aggrospecquesttest notices - and notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below leaves a plugin that runs and draws something
believable: a timer that counts down from ten minutes with the box a tile too small, a special
attack credited with the splat a tick early, a cannonball counted before the mould is emptied, a
quest row hidden on screen that still answers a click. Nobody playing can tell, so it is checked here.

    python3 tools/clienttests/mutate_aggrospecquest.py [filter]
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
PLUGIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin')
BUILTIN = os.path.join(PLUGIN, 'builtin')
AREA = os.path.join(BUILTIN, 'AggressionArea.java')
AGGRO = os.path.join(BUILTIN, 'NpcAggroAreaPlugin.java')
SPEC = os.path.join(BUILTIN, 'SpecialCounterPlugin.java')
SMELT = os.path.join(BUILTIN, 'SmeltingPlugin.java')
QUEST = os.path.join(BUILTIN, 'QuestListPlugin.java')
CONTEXT = os.path.join(PLUGIN, 'PluginContext.java')
BASE = os.path.join(PLUGIN, 'Plugin.java')
MANAGER = os.path.join(PLUGIN, 'PluginManager.java')
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client/Client.java')
RUNNER = os.path.join(HERE, 'run_aggrospecquesttest.py')

# The copy has nothing beside it, so the runner is told where the real content and engine are.
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

MUTS = [
    # ---- THE AGGRESSION RULE (Engine-TS Player.updateAfkZones, modelled).
    (AREA, 'aggression: the box a tile smaller (19x19)',
     '\t\treturn Math.abs(x - cx) <= RADIUS && Math.abs(z - cz) <= RADIUS;',
     '\t\treturn Math.abs(x - cx) < RADIUS && Math.abs(z - cz) < RADIUS;'),
    (AREA, 'aggression: the counter never capped',
     '\t\t\tint ticks = Math.min(TOLERANCE_TICKS, s.ticks + 1);',
     '\t\t\tint ticks = s.ticks + 1;'),
    (AREA, 'aggression: the second box forgotten',
     '\t\t\tboolean in1 = s.known1 && within(s.x1, s.z1, x, z);',
     '\t\t\tboolean in1 = false;'),
    (AREA, 'aggression: a walk out treated as a jump',
     '\t\t\tif (kind == WALK || kind == AMBIGUOUS) {',
     '\t\t\tif (kind == AMBIGUOUS) {'),
    (AREA, 'aggression: a jump treated as a walk',
     '\t\t\tif (kind == JUMP || kind == AMBIGUOUS) {',
     '\t\t\tif (kind == AMBIGUOUS) {'),
    (AREA, 'aggression: a two-tile telejump called ambiguous',
     '\t\tif (planeChanged || distance <= 2) {',
     '\t\tif (planeChanged) {'),
    (AREA, 'aggression: another level not taken as a jump',
     '\t\tif (planeChanged || distance <= 2) {',
     '\t\tif (distance <= 2) {'),
    (AREA, 'aggression: the jump bit ignored',
     '\t\tif (!placed || !jumpBit) {',
     '\t\tif (!placed) {'),
    (AREA, 'aggression: a long walk calibrates',
     '\t\t\tif (had && kind != WALK && distance(fromX, fromZ, x, z) > CALIBRATE_DISTANCE) {',
     '\t\t\tif (had && distance(fromX, fromZ, x, z) > CALIBRATE_DISTANCE) {'),
    (AREA, "aggression: RuneLite's forty tiles, short of where a box can reach",
     '\tstatic final int CALIBRATE_DISTANCE = RADIUS * 6;',
     '\tstatic final int CALIBRATE_DISTANCE = RADIUS * 4;'),
    (AREA, 'aggression: an ambiguous first jump taken as a certain one',
     '\t\t\t\tif (kind == AMBIGUOUS) {\n\t\t\t\t\tthis.states.add(new State(x, z, false, fromX, fromZ, 0));',
     '\t\t\t\tif (false) {\n\t\t\t\t\tthis.states.add(new State(x, z, false, fromX, fromZ, 0));'),
    (AREA, 'aggression: the unknown box assumed to be elsewhere',
     '\t\t\tif (!s.known1 && distance(s.x1, s.z1, x, z) <= UNKNOWN_RADIUS) {',
     '\t\t\tif (false) {'),
    (AREA, 'aggression: expired a tick early',
     '\t\treturn this.calibrated() && this.fewestTicks() >= TOLERANCE_TICKS;',
     '\t\treturn this.calibrated() && this.fewestTicks() >= TOLERANCE_TICKS - 1;'),
    (AREA, 'aggression: the west edge of the lines missing',
     '\t\t\t\tif (!inside(centres, x - 1, z)) {',
     '\t\t\t\tif (false) {'),
    (AREA, 'aggression: a save believed on another tile',
     '\t\t\tif (parts.length < 3 || !"1".equals(parts[0]) || Integer.parseInt(parts[1]) != x\n\t\t\t\t|| Integer.parseInt(parts[2]) != z) {',
     '\t\t\tif (parts.length < 3 || !"1".equals(parts[0])) {'),
    (AREA, 'aggression: a damaged counter believed',
     '\t\t\t\tif (ticks < 0 || ticks > TOLERANCE_TICKS) {',
     '\t\t\t\tif (ticks < 0) {'),
    (AREA, 'aggression: a save with too many states believed',
     '\t\t\tif (read.isEmpty() || read.size() > MAX_STATES) {',
     '\t\t\tif (read.isEmpty()) {'),

    # ---- THE AGGRESSION PLUGIN.
    (AGGRO, 'aggression: the Wilderness a tile wider',
     '\t\treturn x >= 2944 && x < 3392 && (z >= 3520 && z < 6400 || z >= 9920 && z < 12800);',
     '\t\treturn x >= 2944 && x <= 3392 && (z >= 3520 && z < 6400 || z >= 9920 && z < 12800);'),
    (AGGRO, 'aggression: half a second a tick',
     '\t\treturn Math.max(0L, (AggressionArea.TOLERANCE_TICKS - ticks) * 600L);',
     '\t\treturn Math.max(0L, (AggressionArea.TOLERANCE_TICKS - ticks) * 500L);'),
    (AGGRO, 'aggression: the save never read back',
     '\t\t\t\tthis.area.load(this.readData(dataName(this.player)), x, z);',
     '\t\t\t\tthis.area.clear();'),
    (AGGRO, 'aggression: a placement never noticed',
     '\t\t\tboolean placed = teleports != this.lastTeleports;',
     '\t\t\tboolean placed = false;'),
    (AGGRO, 'aggression: a change of level never noticed',
     '\t\t\tint kind = AggressionArea.kind(placed, ctx.isLastTeleportJump(), plane != this.lastPlane,',
     '\t\t\tint kind = AggressionArea.kind(placed, ctx.isLastTeleportJump(), false,'),
    (AGGRO, 'aggression: the timer shown in the Wilderness',
     '\t\tif (!this.active || !this.showTimer || inWilderness(x, z)) {',
     '\t\tif (!this.active || !this.showTimer) {'),
    (AGGRO, 'aggression: the notification every tick once expired',
     '\t\tif (expired && !this.wasExpired && this.active && this.notifyExpire && !inWilderness(x, z)) {',
     '\t\tif (expired && this.active && this.notifyExpire && !inWilderness(x, z)) {'),
    (AGGRO, 'aggression: red at a minute exactly',
     '\t\t\t.setTextColour(unsure ? ORANGE : left < RED_UNDER_MS ? RED : SkillingBox.WHITE)',
     '\t\t\t.setTextColour(unsure ? ORANGE : left <= RED_UNDER_MS ? RED : SkillingBox.WHITE)'),
    (AGGRO, 'aggression: npc names matched case and all',
     '\t\tString lower = SkillingSession.plain(name).toLowerCase();',
     '\t\tString lower = SkillingSession.plain(name);'),
    (AGGRO, 'aggression: "wolves" not made "wolf"',
     '\t\tif (plural.endsWith("ves")) {',
     '\t\tif (false) {'),

    # ---- SPECIAL ATTACKS.
    (SPEC, 'specs: the splat taken a tick early',
     '\t\tif (this.pending != null && this.tick >= this.pendingTick + 2) {',
     '\t\tif (this.pending != null && this.tick >= this.pendingTick + 1) {'),
    (SPEC, 'specs: a late splat still credited',
     "\t\t\t// RuneLite's timeout: no splat on the tick it was due, and the spec is let go.\n\t\t\tthis.pending = null;",
     "\t\t\tif (hit >= 0) {\n\t\t\t\tthis.pending = null;\n\t\t\t}"),
    (SPEC, 'specs: splats compared as a set',
     '\t\t\t\tif (!used[j] && before[j * 3] == now[i]',
     '\t\t\t\tif (before[j * 3] == now[i]'),
    (SPEC, 'specs: a poison splat taken as the special',
     '\t\t\tif (fresh[i] == HIT_BLOCK || fresh[i] == HIT_DAMAGE) {',
     '\t\t\tif (true) {'),
    (SPEC, 'specs: the warhammer counting damage',
     '\t\t\treturn this.damage ? hit : Math.min(hit, 1);',
     '\t\t\treturn hit;'),
    (SPEC, 'specs: the warhammer draining on a miss',
     '\t\t\treturn this == DRAGON_WARHAMMER && hit > 0 ? 1f - DWH_DRAIN_PCT / 100f : 0f;',
     '\t\t\treturn this == DRAGON_WARHAMMER ? 1f - DWH_DRAIN_PCT / 100f : 0f;'),
    (SPEC, 'specs: drains added, not multiplied',
     '\t\t\tthis.defenceLeft *= drain;',
     '\t\t\tthis.defenceLeft -= 1f - drain;'),
    (SPEC, 'specs: a special on a player counted',
     '\t\tif (target < 0 || target >= 32768) {',
     '\t\tif (target < 0) {'),
    (SPEC, 'specs: a new npc carrying on the old count',
     '\t\tif (!this.interacted.contains(target)) {\n\t\t\tthis.removeCounters();',
     '\t\tif (false) {\n\t\t\tthis.removeCounters();'),
    (SPEC, 'specs: an npc walking off clearing the count',
     '\t\tif (event.dead && this.interacted.contains(event.npcIndex)) {',
     '\t\tif (this.interacted.contains(event.npcIndex)) {'),
    (SPEC, 'specs: a number rising for every miss',
     '\t\tif (counted > 0 || drain > 0f || this.specDropMisses) {',
     '\t\tif (true) {'),
    (SPEC, 'specs: green one past the threshold',
     '\t\t\treturn count >= threshold ? 0x00FF00 : 0xFF0000;',
     '\t\t\treturn count > threshold ? 0x00FF00 : 0xFF0000;'),
    (SPEC, 'specs: the ornament kit godsword forgotten',
     '\t\tBANDOS_GODSWORD("Bandos godsword", new int[] { 8134, 11185 }, true),',
     '\t\tBANDOS_GODSWORD("Bandos godsword", new int[] { 8134 }, true),'),
    (SPEC, 'specs: "1 times."',
     '(count == 1 ? " time." : " times.")',
     '" times."'),
    (SPEC, 'specs: the threshold notification always on',
     '\t\tif (this.thresholdNotification && threshold > 0 && this.counts[i] >= threshold) {',
     '\t\tif (threshold > 0 && this.counts[i] >= threshold) {'),

    # ---- SMELTING.
    (SMELT, "smelting: a player's chat counted",
     '\t\tif (event.type != 0) {',
     '\t\tif (false) {'),
    (SMELT, 'smelting: cannonballs counted before the mould is emptied',
     '\t\t\tthis.pendingBalls = formed;\n\t\t\treturn;',
     '\t\t\tthis.cannonballs += formed;\n\t\t\treturn;'),
    (SMELT, 'smelting: a mould emptied twice',
     '\t\t\tthis.cannonballs += this.pendingBalls;\n\t\t\tthis.pendingBalls = 0;',
     '\t\t\tthis.cannonballs += this.pendingBalls;'),
    (SMELT, 'smelting: seven seconds and a millisecond',
     '\t\treturn SkillingSession.contains(SMELTING_ANIMS, animation) || now - lastItem < SMELT_TIMEOUT_MS;',
     '\t\treturn SkillingSession.contains(SMELTING_ANIMS, animation) || now - lastItem <= SMELT_TIMEOUT_MS;'),
    (SMELT, 'smelting: the pour not smelting',
     '\tstatic final int[] SMELTING_ANIMS = { 899, 827 };',
     '\tstatic final int[] SMELTING_ANIMS = { 899 };'),
    (SMELT, 'smelting: a rate from a single bar',
     '\t\tif (session.count() > 2) {',
     '\t\tif (session.count() > 0) {'),
    (SMELT, 'smelting: logging out keeps the session',
     '\t\tif (!event.isLoggedIn()) {\n\t\t\tthis.reset();',
     '\t\tif (false) {\n\t\t\tthis.reset();'),
    (SMELT, 'smelting: a count read from any line',
     '\t\tif (!line.startsWith(FORM_PREFIX) || !line.endsWith(FORM_SUFFIX)) {',
     '\t\tif (!line.endsWith(FORM_SUFFIX)) {'),

    # ---- THE QUEST LIST.
    (QUEST, "quests: the cache's red not read as 15-bit red",
     '\t\tint r = colour >> 16 & 0xF8;',
     '\t\tint r = colour >> 16 & 0xFF;'),
    (QUEST, 'quests: a search inside the filter, not over it',
     '\t\tif (search != null && search.length() > 0) {',
     '\t\tif (search != null && search.length() > 0 && filter == ALL) {'),
    (QUEST, 'quests: the search case-sensitive',
     '\t\t\treturn name.toLowerCase().indexOf(search.toLowerCase()) < 0;',
     '\t\t\treturn name.indexOf(search) < 0;'),
    (QUEST, 'quests: Not Completed hiding nothing',
     '\t\t\treturn state == COMPLETE;',
     '\t\t\treturn false;'),
    (QUEST, 'quests: the step written in, not measured',
     '\t\t\t\tstep = sec.get(1).y - sec.get(0).y;',
     '\t\t\t\tstep = 15;'),
    (QUEST, 'quests: the headers left where they were',
     '\t\t\t\tplace.add(new int[] { header.id, y });',
     '\t\t\t\tplace.add(new int[] { header.id, header.y });'),
    (QUEST, 'quests: by progress putting not started first',
     '\t\tcase IN_PROGRESS:\n\t\t\treturn 0;\n\t\tcase NOT_STARTED:\n\t\t\treturn 1;',
     '\t\tcase IN_PROGRESS:\n\t\t\treturn 1;\n\t\tcase NOT_STARTED:\n\t\t\treturn 0;'),
    (QUEST, 'quests: the scroll left at the full list',
     '\t\tthis.setScrollHeight(LIST, bottom + BOTTOM_MARGIN);',
     '\t\t// (no scroll)'),
    (QUEST, 'quests: rows moved but never hidden',
     '\t\tthis.setHiddenComponents(hidden);',
     '\t\tthis.setHiddenComponents(null);'),
    (QUEST, 'quests: the search only on Enter',
     '\t\t\t} else {\n\t\t\t\tthis.search = typed;\n\t\t\t}',
     '\t\t\t} else {\n\t\t\t}'),
    (QUEST, 'quests: a search closed without Enter kept',
     '\t\t\t\tthis.searchOpen = false;\n\t\t\t\tthis.search = "";\n\t\t\t} else {',
     '\t\t\t\tthis.searchOpen = false;\n\t\t\t} else {'),
    (QUEST, 'quests: the left click repeating the filter shown',
     '\t\t\tint next = (this.filter + 1) % STATE_NAMES.length;',
     '\t\t\tint next = this.filter;'),
    (QUEST, 'quests: the filter button answering off its place',
     '\t\tif (event.isOver(FILTER_X, BUTTON_Y, BUTTON_SIZE, BUTTON_SIZE)) {',
     '\t\tif (event.isOver(FILTER_X, 0, BUTTON_SIZE, BUTTON_SIZE)) {'),
    (QUEST, 'quests: the buttons answering on any tab',
     '\t\tif (event.interfaceId != QUESTLIST || !this.listShown()) {',
     '\t\tif (false) {'),
    (QUEST, 'quests: the filter drawn the same whatever it is',
     'STATE_COLOURS[this.filter], 255, 0x3A3127);',
     'STATE_COLOURS[ALL], 255, 0x3A3127);'),

    # ---- THE API (level 28).
    (CLIENT, 'api: a placement not counted',
     '\t\t\tthis.localTeleports++;\n',
     '\n'),
    (CLIENT, 'api: the jump bit not kept',
     '\t\t\tthis.localTelejump = telejump == 1;',
     '\t\t\tthis.localTelejump = true;'),
    (CLIENT, "api: a plugin's side-panel row doing nothing",
     '\t\t\tthis.usePluginSidebarRow(var6);',
     '\t\t\t;'),
    (CLIENT, "api: a plugin's rows the wrong way up",
     '\t\tfor (int i = options.size() - 1; i >= 0 && this.menuSize < 400; i--) {\n\t\t\tthis.menuOption[this.menuSize] = options.get(i);\n\t\t\tthis.menuAction[this.menuSize] = PLUGIN_SIDEBAR_ACTION;',
     '\t\tfor (int i = 0; i < options.size() && this.menuSize < 400; i++) {\n\t\t\tthis.menuOption[this.menuSize] = options.get(i);\n\t\t\tthis.menuAction[this.menuSize] = PLUGIN_SIDEBAR_ACTION;'),
    (CONTEXT, 'api: a splat gone from the screen still read',
     '\t\t\tif (e.field1179[i] > now) {',
     '\t\t\tif (e.field1179[i] > 0) {'),
    (CONTEXT, 'api: a splat read with when it ends, not when it came',
     '\t\t\t\tout[n++] = e.field1179[i] - HITSPLAT_CYCLES;',
     '\t\t\t\tout[n++] = e.field1179[i];'),
    (CONTEXT, 'api: components off the panel read as if on it',
     '\t\treturn com == null || com.layer != root ? null : com;',
     '\t\treturn com;'),
    (CONTEXT, 'api: the tab read through an interface opened over it',
     '\t\tif (this.client.sidebarInterfaceId != -1) {\n\t\t\treturn this.client.sidebarInterfaceId;\n\t\t}\n\t\treturn this.getTabInterfaceId',
     '\t\tif (false) {\n\t\t\treturn this.client.sidebarInterfaceId;\n\t\t}\n\t\treturn this.getTabInterfaceId'),
    (CONTEXT, 'api: putting back a row the server has reloaded since',
     '\t\tif (com == null || com != instance) {',
     '\t\tif (com == null) {'),
    (CONTEXT, 'api: a scroll shorter than its window',
     '\t\tint target = Math.max(height, com == null ? 0 : com.height);',
     '\t\tint target = height;'),
    (CONTEXT, 'api: a closed input box still read as open',
     '\t\tif (owner == null || owner != this.textInputOwner || !this.client.showSocialInput\n',
     '\t\tif (owner == null || owner != this.textInputOwner\n'),
    (BASE, 'api: the original place overwritten by the moved one',
     '\t\tif (was == null || was[0] != live) {',
     '\t\tif (true) {'),
    (BASE, 'api: a stopped plugin leaving its rows moved',
     '\t\tthis.clearComponentMoves(); // Quest list: the rows go back where the interface puts them',
     '\t\t// (moves kept)'),
    (MANAGER, "api: the plugins' side-panel rows never asked for",
     '\t\t\tinterfaceId, x, y);\n\t\tthis.bus.post(event);\n\t\treturn event.options();',
     '\t\t\tinterfaceId, x, y);\n\t\treturn event.options();'),
]

def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    _work, inside = workspace('aggrospecquest')
    env = dict(os.environ)
    env['DP_CONTENT'] = CONTENT
    env['DP_ENGINE'] = ENGINE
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
