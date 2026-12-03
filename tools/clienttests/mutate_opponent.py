#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_opponenttest.py.

Breaks Opponent information, its PluginContext reads, its generated table and generator, and
Boosts' info boxes one plausible way at a time, and checks run_opponenttest notices - by NAMING a
check, not by crashing.

WHY THIS NEEDS A SUITE. A wrong opponent box is a believable one: a banker's name over an empty
bar, a boss at "128/255" that has 500 hitpoints, a box that never goes, a dead goblin's slot read
as the rat that took it. And Boosts' boxes are one exclusion away from putting Hitpoints on the
row. Every one of those is below.

The generator mutations are caught by the test's --check against the content, so this needs the
content repo: beside this one, or named by DP_CONTENT.

    python3 tools/clienttests/mutate_opponent.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
TRACKER = os.path.join(BUILTIN, 'OpponentTracker.java')
PLUGIN = os.path.join(BUILTIN, 'OpponentInfoPlugin.java')
TABLE = os.path.join(BUILTIN, 'NpcHitpoints.java')
BOOSTS = os.path.join(BUILTIN, 'BoostsPlugin.java')
CONTEXT = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/PluginContext.java')
GENERATOR = os.path.join(ROOT, 'tools/opponent/make_hitpoints.py')
RUNNER = os.path.join(HERE, 'run_opponenttest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

MUTS = [
    # ---- WHEN THE BOX GOES.
    (TRACKER, 'fifteen seconds instead of RuneLite\'s five',
     'static final long WAIT = 5000;',
     'static final long WAIT = 15000;'),
    (TRACKER, 'a dead opponent kept fresh while you face its body',
     '\t\t\tif (!dead(seen) || fresh) {',
     '\t\t\tif (true) {'),

    # ---- WHO YOU ARE FIGHTING.
    (TRACKER, 'whatever you face counts, health bar or not, so a banker gets a box',
     'if (actor != null && (world.inCombat(faced) || (faced == this.entity && same(actor, this.actor)))) {',
     'if (actor != null) {'),
    (TRACKER, 'an opponent dropped between two slow hits while you still face it',
     'if (actor != null && (world.inCombat(faced) || (faced == this.entity && same(actor, this.actor)))) {',
     'if (actor != null && world.inCombat(faced)) {'),
    (TRACKER, 'anything facing you counts, nothing having hit you',
     '\t\tif (world.inCombat(me)) {\n\t\t\tint[] facing = world.facingYou();',
     '\t\tif (true) {\n\t\t\tint[] facing = world.facingYou();'),
    (TRACKER, 'a shopkeeper facing you taken for what is hitting you',
     '(!actor.isNpc() || actor.combatLevel > 0)',
     'true'),
    (TRACKER, 'you counted as your own opponent',
     'if (faced >= 0 && faced != me) {',
     'if (faced >= 0) {'),
    (TRACKER, 'a slot that changed hands read as the same npc',
     'return a.isNpc() ? a.npcId == b.npcId : a.name.equals(b.name);',
     'return true;'),
    (TRACKER, 'whom it is fighting never said to be you',
     'this.targetIsYou = target == me;',
     'this.targetIsYou = false;'),

    # ---- THE HEALTH.
    (TRACKER, 'a bar of 255 believed exact, so Zulrah reads 128/255',
     '\t\tif (maxHealth < BYTE_MAX) {',
     '\t\tif (maxHealth <= BYTE_MAX) {'),
    (TRACKER, 'a bar of 255 for an npc with exactly 255 called a fraction',
     '\t\tif (tableMax == BYTE_MAX) {',
     '\t\tif (false) {'),
    (TRACKER, 'a scaled bar read as the top of its range, not the middle',
     'return new int[] { (int) ((lo + hi + 1) / 2), tableMax };',
     'return new int[] { (int) hi, tableMax };'),
    (TRACKER, 'a full bar read as the middle of the top byte, so an unhurt boss is a point short',
     '\t\tif (ratio == BYTE_MAX) {',
     '\t\tif (false) {'),
    (TRACKER, 'the percentage truncated, not rounded',
     'long tenths = ((long) Math.max(0, current) * 1000 + max / 2) / max;',
     'long tenths = ((long) Math.max(0, current) * 1000) / max;'),
    (TRACKER, 'the Both style showing only the numbers',
     '\t\tif (OpponentInfoPlugin.STYLE_BOTH.equals(style)) {',
     '\t\tif (false) {'),

    # ---- THE PLUGIN.
    (PLUGIN, 'the table never asked, so a boss reads as a percentage',
     'int tableMax = opponent.isNpc() ? NpcHitpoints.of(opponent.npcId) : -1;',
     'int tableMax = -1;'),
    (PLUGIN, 'the style setting ignored',
     'opponent.maxHealth, tableMax, this.hitpointsDisplayStyle);',
     'opponent.maxHealth, tableMax, STYLE_HITPOINTS);'),
    (PLUGIN, 'whom it is fighting always written, even when that is only you',
     'boolean always = fighting != null && !this.tracker.targetIsYou;',
     'boolean always = fighting != null;'),
    (PLUGIN, 'hovering over the box does nothing',
     'String under = fighting != null && (always || hovered) ? fighting : null;',
     'String under = fighting != null && always ? fighting : null;'),
    (PLUGIN, 'the "whom it is fighting" switch ignored',
     'String fighting = this.showOpponentsOpponent ? this.tracker.targetName : null;',
     'String fighting = this.tracker.targetName;'),
    (PLUGIN, 'the box drawn over the login screen',
     '\t\tif (!this.ctx.isLoggedIn()) {\n\t\t\treturn;\n\t\t}\n\t\tActor opponent',
     '\t\tActor opponent'),

    # ---- THE CONTEXT.
    (CONTEXT, 'your own number not resolved to you, so you are nobody',
     '\t\tif (slot == this.client.localPid) {\n\t\t\treturn me;',
     '\t\tif (false) {\n\t\t\treturn me;'),
    (CONTEXT, 'npcs[] read without the live list, so a gone npc is still somebody',
     '\t\t\tfor (int n = 0; n < this.client.npcCount; n++) {\n\t\t\t\tif (this.client.npcIds[n] == entity && entity < this.client.npcs.length) {',
     '\t\t\tfor (int n = 0; n < 1; n++) {\n\t\t\t\tif (entity < this.client.npcs.length) {'),
    (CONTEXT, 'a health bar that never went up called up',
     'return e != null && e.field1142 > Client.loopCycle;',
     'return e != null && e.field1142 != 0;'),
    (CONTEXT, 'a player opponent handed over with no health',
     '\t\t\t\tbarMost > 0 ? p.field1143 : -1, barMost > 0 ? barMost : -1);',
     '\t\t\t\t-1, -1);'),
    (CONTEXT, 'getPlayers handing over everyone\'s health',
     '\t\treturn new Actor(p.name, p.field1675, -1, p.field1157, p.field1158, p.field1148, self);',
     '\t\treturn new Actor(p.name, p.field1675, -1, p.field1157, p.field1158, p.field1148, self, p.field1143, p.field1144);'),
    (CONTEXT, 'players facing you left out',
     '\t\t\tfound.add(new long[] { distance(other, me), id + 32768 });\n',
     ''),

    # ---- BOOSTS' BOXES.
    (BOOSTS, 'the panel drawn whatever the display setting says',
     '\t\treturn !DISPLAY_INFO_BOXES.equals(this.display);',
     '\t\treturn true;'),
    (BOOSTS, 'boxes put on the row while Boosts is set to the panel',
     'List<Integer> want = this.showsBoxes() && this.ctx.isLoggedIn() ? this.changed() : new ArrayList<Integer>();',
     'List<Integer> want = this.ctx.isLoggedIn() ? this.changed() : new ArrayList<Integer>();'),
    (BOOSTS, 'boxes left on the row after a logout',
     'List<Integer> want = this.showsBoxes() && this.ctx.isLoggedIn() ? this.changed() : new ArrayList<Integer>();',
     'List<Integer> want = this.showsBoxes() ? this.changed() : new ArrayList<Integer>();'),
    (BOOSTS, 'a drain drawn in the boost colour on its box',
     'box.setTextColour(level > real ? upColour : downColour);',
     'box.setTextColour(upColour);'),
    (BOOSTS, '"Show the difference" ignored by the boxes',
     'box.setText(boxText(level, real, this.relative));',
     'box.setText(boxText(level, real, false));'),
    (BOOSTS, 'the plugin\'s handles on its boxes kept across a restart, so none come back',
     '\t\tthis.boxes.clear();\n\t}',
     '\t}'),
    (BOOSTS, 'the old boxes left on the row when the set changes, so a stat shows twice',
     '\t\t\t\tthis.removeInfoBox(box);\n',
     ''),

    # ---- THE TABLE.
    (TABLE, 'the goblin\'s hitpoints changed by hand and not regenerated',
     '\t\t100, 5, // goblin\n',
     '\t\t100, 6, // goblin\n'),

    # ---- THE GENERATOR.
    (GENERATOR, 'the rows left in file order, so the halving search misses',
     '    rows.sort()\n',
     ''),
    (GENERATOR, 'npcs with no hitpoints written in as 1',
     "        if config['hp'] is None:\n            silent += 1\n            continue\n",
     "        if config['hp'] is None:\n            config['hp'] = 1\n"),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isdir(CONTENT):
        print('mutate_opponent: no content repo at %s - the generator mutations need it' % CONTENT)
        return 2
    orig = {}
    for path in (TRACKER, PLUGIN, TABLE, BOOSTS, CONTEXT, GENERATOR):
        orig[path] = read_source(path)
    _work, inside = workspace('opponent')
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
