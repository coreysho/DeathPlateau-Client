#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_fossilislandtest.py.

Breaks the Fossil Island plugins, and the Farm patches page's rows for the island, one plausible way
at a time and checks the suite notices by NAMING a check. Every one of these leaves plugins that
compile and load and mark nothing, mark the wrong thing, or say a thing twice - which is what a
player would see and nothing would log.

ISLAND is the half only the content can catch: the numbers themselves. Content without the island
has nothing to say about them, so they are not run there, and it says so.

    python3 tools/clienttests/mutate_fossilisland.py [filter]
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
CONTEXT = os.path.join(PLUGIN, 'PluginContext.java')
HERBI = os.path.join(PLUGIN, 'builtin', 'HerbiboarPlugin.java')
NET = os.path.join(PLUGIN, 'builtin', 'DriftNetPlugin.java')
SULLI = os.path.join(PLUGIN, 'builtin', 'SulliuscepPlugin.java')
MINE = os.path.join(PLUGIN, 'builtin', 'VolcanicMinePlugin.java')
SPORE = os.path.join(PLUGIN, 'builtin', 'SeaweedSporePlugin.java')
AGILITY = os.path.join(PLUGIN, 'builtin', 'UnderwaterAgilityPlugin.java')
MARKS = os.path.join(PLUGIN, 'builtin', 'FossilMarks.java')
QUEUE = os.path.join(PLUGIN, 'builtin', 'NoticeQueue.java')
FARM = os.path.join(PLUGIN, 'builtin', 'FarmPatchesPlugin.java')
HOUSES = os.path.join(PLUGIN, 'builtin', 'BirdHouses.java')
RUNNER = os.path.join(HERE, 'run_fossilislandtest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

RULES = [
    (HERBI, 'a trail marked before the game shows it',
     '>= TRAIL_SEEN ? KIND_TRAIL',
     '>= TRAIL_SEEN - 1 ? KIND_TRAIL'),
    (HERBI, 'the prints counted two to a trail',
     'return trail[(id - TRACKS) / TRACKS_EACH]',
     'return trail[(id - TRACKS) / 2 % TRAILS]'),
    (HERBI, 'the starting rocks left marked while a hunt is on',
     'return place == 0 ? KIND_START : NONE;',
     'return KIND_START;'),
    (HERBI, 'every tunnel marked, and not the one the trail ends at',
     'return TUNNEL_AT[i][1] == worldX && TUNNEL_AT[i][2] == worldZ ? KIND_TUNNEL : NONE;',
     'return KIND_TUNNEL;'),
    (HERBI, 'the tunnel marked while there is still something to search',
     'for (int i = 0; target == 0 && i < TUNNEL_AT.length; i++) {',
     'for (int i = 0; i < TUNNEL_AT.length; i++) {'),
    (HERBI, 'every mushroom marked, and not the one to search',
     'return SPOT_NUMBER[i] == target ? KIND_OBJECT : NONE;',
     'return KIND_OBJECT;'),
    (HERBI, 'the target never read, so nothing to search is ever marked',
     'this.target = this.ctx.getVarp(TARGET_VARP);',
     'this.target = 0;'),
    (HERBI, 'marked anywhere in the world',
     '!this.ctx.isLoggedIn() || !FossilMarks.sceneTouches(this.ctx, FOREST)',
     '!this.ctx.isLoggedIn()'),
    (NET, 'a full net in the colour of a set one',
     'state == FULL ? 0xFF0000 : 0x00FF00;',
     '0x00FF00;'),
    (NET, 'a count over a net that is not set',
     'return state == UNSET ? "" : caught + "/" + NET_HOLDS;',
     'return caught + "/" + NET_HOLDS;'),
    (NET, 'Annette marked with nets in the pack',
     'if (this.tagAnnette && !this.ctx.hasObj(DRIFT_NET)) {',
     'if (this.tagAnnette) {'),
    (NET, 'both nets read off the first one',
     'int net = loc.id - NET_1;',
     'int net = 0;'),
    (NET, 'nets marked on the sea bed the chamber is copied from',
     '!this.ctx.hasVarbit(STATE_VARBIT)\n\t\t\t\t|| FossilMarks.sceneTouches(this.ctx, FossilMarks.SEA)) {',
     '!this.ctx.hasVarbit(STATE_VARBIT)) {'),
    (SULLI, 'the mushroom after the one that is up',
     'return active >= 0 && active < SULLIUSCEPS.length && SULLIUSCEPS[active][0] == worldX',
     'return active >= 0 && active < SULLIUSCEPS.length && SULLIUSCEPS[(active + 1) % 6][0] == worldX'),
    (SULLI, 'the mud pit marked once it is full',
     'return pitFilled ? null : this.mudPitColour;',
     'return this.mudPitColour;'),
    (SULLI, 'Next marking every vine, as All does',
     'return !NEXT.equals(this.obstacles) || o[3] == active ? this.obstaclesColour : null;',
     'return this.obstaclesColour;'),
    (SULLI, 'the warning left up with the pit filled',
     '!this.showWarning || this.pitFilled || ',
     '!this.showWarning || '),
    (MINE, 'the vent warning said again every tick',
     'this.warnedVent = true;',
     ''),
    (MINE, 'the vent warning said after they have shifted',
     ' && left > SHIFT_AT) {',
     ') {'),
    (MINE, 'warnings never armed again for the next game',
     '\t\tif (left < 0) {\n\t\t\tthis.warnedVent = false;\n\t\t\tthis.warnedEruption = false;',
     '\t\tif (left < 0) {'),
    (MINE, 'the clock before a game read as the clock of one',
     'PLAYING.equals(this.ctx.getInterfaceText(TIME_LABEL)) ? ',
     ''),
    (MINE, 'a platform going anywhere taken for the one underfoot',
     'if (now.contains(here) && !this.platforms.contains(here)) {',
     'if (!now.isEmpty() && !this.platforms.contains(here)) {'),
    (MINE, 'one boulder breaking said on every tick it takes',
     '\t\tthis.boulders = now;\n\t}',
     '\t}'),
    (SPORE, 'spores already lying there announced again',
     'this.seen = now;',
     ''),
    (SPORE, 'spores on dry land announced',
     'boolean listening = !this.onlyUnderwater || ',
     'boolean listening = true || '),
    (SPORE, 'the minimum not looked at',
     'fresh >= VolcanicMinePlugin.clamp(this.minQuantity, 1, 3)',
     'fresh >= 1'),
    (QUEUE, 'notices closer together than the client lets through',
     'static final int GAP_TICKS = 3;',
     'static final int GAP_TICKS = 2;'),
    (AGILITY, 'oxygen that does not run down between readings',
     '\t\t\tthis.oxygenTicks--;',
     ''),
    (AGILITY, 'a full breath running down',
     '} else if (now < 100 && this.oxygenTicks > 0) {',
     '} else if (this.oxygenTicks > 0) {'),
    (AGILITY, "the chest's clock not started again when the arrow moves",
     'if (this.target != null && this.target[0] == tile[0] && this.target[1] == tile[1]) {',
     'if (this.target != null) {'),
    (AGILITY, 'a tear counted when somebody says the line',
     'event.type == 0 && this.found != null && ',
     'this.found != null && '),
    (AGILITY, 'lines drawn without the key that was asked for',
     '\t\tif (!this.linesPressKey) {\n\t\t\treturn true;\n\t\t}',
     '\t\tif (true) {\n\t\t\treturn true;\n\t\t}'),
    (AGILITY, 'Minimap drawing in the scene as well',
     'return SCENE.equals(style) || BOTH.equals(style);',
     'return !OFF.equals(style);'),
    (AGILITY, "the last swim's tears kept for the next",
     '\t\tthis.tears = 0;\n',
     ''),
    (AGILITY, 'the oxygen panel left hidden out of the water',
     '\t\tthis.setHiddenComponents(null);\n',
     ''),
    (CONTEXT, 'an arrow over an npc given as a tile',
     'if (!this.isLoggedIn() || this.client.hintType != 2) {',
     'if (!this.isLoggedIn()) {'),
    (CONTEXT, 'npcs given by their place in the list and not their number',
     '\t\t\t\t\tout[n++] = index;',
     '\t\t\t\t\tout[n++] = i;'),
    (MARKS, 'a percentage with no percent sign read anyway',
     "if (t.length() < 2 || t.length() > 4 || t.charAt(t.length() - 1) != '%') {",
     'if (t.length() < 2 || t.length() > 4) {'),
    (FARM, "the island's tabs on a world without it",
     'new jagex2.client.plugin.Sprite[this.hasFossilIsland() ? FAMILY_NAME.length : HARDWOOD];',
     'new jagex2.client.plugin.Sprite[FAMILY_NAME.length];'),
    (FARM, 'bare bird house spaces not hidden with the empty patches',
     '|| this.birdHouses.valueOf(i - PATCH_VARBIT.length) > 0)) {',
     '|| true)) {'),
    (FARM, 'the bird house notice with its switch off',
     'if (this.birdHouses.becameReady(waiting) && this.birdHouseNotification) {',
     'if (this.birdHouses.becameReady(waiting)) {'),
]

# The numbers, which the content catches, so they are run only where it has the island.
ISLAND = [
    (HERBI, "the target's varp one out",
     'static final int TARGET_VARP = 3370;',
     'static final int TARGET_VARP = 3371;'),
    (HERBI, 'a tunnel a tile off',
     '{ 3, 3702, 3808 }',
     '{ 3, 3702, 3809 }'),
    (HERBI, 'two of the things to search swapped',
     '23920, 23921, 23922,',
     '23921, 23920, 23922,'),
    (NET, 'the count read from the varbit after it',
     'static final int CAUGHT_VARBIT = 3824;',
     'static final int CAUGHT_VARBIT = 3825;'),
    (SULLI, "the third sulliuscep's number one out",
     'static final int SULLIUSCEP_1 = 25668;',
     'static final int SULLIUSCEP_1 = 25669;'),
    (MINE, "the mine's clock read off its label",
     'static final int TIME = 31203;',
     'static final int TIME = 31204;'),
    (SPORE, 'giant seaweed taken for its spore',
     'static final int SPORE = 14355;',
     'static final int SPORE = 14360;'),
    (AGILITY, 'the scared shoal taken for a puffer fish',
     'static final int PUFFER = 6073;',
     'static final int PUFFER = 6077;'),
    (FARM, 'the east and west hardwoods swapped',
     '3722, 3720, 3721,',
     '3721, 3720, 3722,'),
    (FARM, "seaweed reading the hardwoods' due minute",
     '{ 3509, 3503, 3506, 3380, 3383 }',
     '{ 3509, 3503, 3506, 3383, 3380 }'),
    (HOUSES, 'willow and oak houses swapped',
     '14362, 14363, 14364,',
     '14362, 14364, 14363,'),
    (MARKS, "the red oxygen panel's number one out",
     'static final int OXYGEN_RED_AMOUNT = 31104;',
     'static final int OXYGEN_RED_AMOUNT = 31105;'),
]

# All of them, for mutate_guard, which wants every pattern to match whether or not it can be run.
MUTS = RULES + ISLAND


def has_island():
    """The same two items FossilIslandTest looks for before it checks a number."""
    try:
        with open(os.path.join(CONTENT, 'pack', 'obj.pack'), encoding='utf-8') as pack:
            names = set(line.strip().partition('=')[2] for line in pack)
    except OSError:
        return False
    return 'seaweed_spore' in names and 'drift_net' in names


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in sorted(set(m[0] for m in MUTS)):
        orig[path] = read_source(path)
    every = MUTS if has_island() else RULES
    if every is RULES:
        print('this content has no Fossil Island sea bed, so the %d wrong numbers are not run' % len(ISLAND))
    env = dict(os.environ, DP_CONTENT=CONTENT)
    _work, inside = workspace('fossilisland')
    muts = [m for m in every if not only or only in m[1]]
    print('running %d of %d mutations' % (len(muts), len(every)))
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
