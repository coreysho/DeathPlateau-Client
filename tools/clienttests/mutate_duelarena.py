#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_duelarenatest.py.

Breaks the Duel Arena plugin one plausible way at a time and checks run_duelarenatest notices -
and notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. A rule read off the next bit lists rules the duel does not have; a change
check watching your own stake instead of theirs is silent about the swap it exists for; a record
that believes "Oh dear you are dead!" anywhere counts every death in the game as a duel lost. All of
them look like a working plugin until the one duel where they matter.

    python3 tools/clienttests/mutate_duelarena.py [filter]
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
API = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin')
BUILTIN = os.path.join(API, 'builtin')
RULES = os.path.join(BUILTIN, 'DuelArenaRules.java')
WATCH = os.path.join(BUILTIN, 'DuelStakeWatch.java')
RECORD = os.path.join(BUILTIN, 'DuelRecord.java')
PLUGIN = os.path.join(BUILTIN, 'DuelArenaPlugin.java')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
RUNNER = os.path.join(HERE, 'run_duelarenatest.py')

MUTS = [

    # ---- THE RULES.
    (RULES, 'every rule read off the bit above it',
     '\t\treturn (options >>> bit & 1) != 0;',
     '\t\treturn (options >>> (bit + 1) & 1) != 0;'),
    (RULES, 'special attacks listed last rather than after magic',
     'NO_MAGIC, NO_SPECS,\n\t\tNO_POTIONS, NO_FOOD, NO_PRAYER, OBSTACLES, FLOWER_POWER };',
     'NO_MAGIC,\n\t\tNO_POTIONS, NO_FOOD, NO_PRAYER, OBSTACLES, FLOWER_POWER, NO_SPECS };'),
    (RULES, 'obstacles on the jewellery bit',
     '\tstatic final int OBSTACLES = 10;',
     '\tstatic final int OBSTACLES = 11;'),
    (RULES, "Old School's word for drinks",
     '\t\tcase NO_POTIONS: return "No Drinks";',
     '\t\tcase NO_POTIONS: return "No Potions";'),
    (RULES, 'No Movement not picked out',
     '\t\treturn bit == NO_FORFEIT || bit == NO_MOVEMENT;',
     '\t\treturn bit == NO_FORFEIT;'),
    (RULES, 'Fun Weapons not saying flowers only',
     '\t\tif (on(options, FLOWER_POWER)) {\n\t\t\treturn "Fight with: flowers only";',
     '\t\tif (false) {\n\t\t\treturn "Fight with: flowers only";'),
    (RULES, 'the quiver\'s cross not counted as taking worn items off',
     '\t\tfor (int wearpos = 0; wearpos <= LAST_WEARPOS; wearpos++) {',
     '\t\tfor (int wearpos = 0; wearpos < LAST_WEARPOS; wearpos++) {'),
    (RULES, 'the worn-slot crosses read from the old window\'s bit 2 up',
     '\tstatic final int WORN_OPTIONS = 14;', '\tstatic final int WORN_OPTIONS = 2;'),
    (RULES, 'a worn-slot cross saying nothing again (No rules: normal combat)',
     '\t\t\tif (on(options, WORN_OPTIONS + wearpos)) {\n\t\t\t\treturn true;',
     '\t\t\tif (false) {\n\t\t\t\treturn true;'),
    (RULES, 'one slot past the quiver counted too',
     '\tstatic final int LAST_WEARPOS = 13;', '\tstatic final int LAST_WEARPOS = 14;'),
    (PLUGIN, 'every rule drawn in one colour',
     '\t\t\tadd(out, colours, DuelArenaRules.label(bit), DuelArenaRules.isTrap(bit) ? TRAP : RULE);',
     '\t\t\tadd(out, colours, DuelArenaRules.label(bit), RULE);'),

    # ---- THE ARENAS.
    (RULES, 'the first arena a column short',
     '\t\t{ 3333, 3244, 3357, 3258 },',
     '\t\t{ 3333, 3244, 3356, 3258 },'),
    (RULES, 'an obstacle arena left out',
     '\t\t// duel_arena_obstacle_fight_zones\n\t\t{ 3364, 3244, 3388, 3258 },',
     '\t\t// duel_arena_obstacle_fight_zones'),
    (RULES, 'upstairs counted as an arena',
     '\t\tif (plane != 0) {\n\t\t\treturn false;\n\t\t}\n\t\tfor (int[] zone : FIGHT_ZONES) {',
     '\t\tfor (int[] zone : FIGHT_ZONES) {'),

    # ---- A CHANGE AFTER ACCEPTING.
    (PLUGIN, 'your own stake watched instead of theirs',
     'DuelStakeWatch.Offer.of(this.ctx.getInvSlots(DuelArenaRules.SELECT_OTHERINV),\n\t\t\tthis.ctx.getInvCounts(DuelArenaRules.SELECT_OTHERINV)',
     'DuelStakeWatch.Offer.of(this.ctx.getInvSlots(DuelArenaRules.SELECT_INV),\n\t\t\tthis.ctx.getInvCounts(DuelArenaRules.SELECT_INV)'),
    (WATCH, 'their acceptance taken for yours',
     '\t\tif (DuelArenaRules.WAITING.equals(status) && this.accepted == null) {',
     '\t\tif (status.length() > 0 && this.accepted == null) {'),
    (WATCH, 'the warning taken down on the confirm screen',
     '\t\tif (!selectOpen) {\n\t\t\t// On the second screen nothing can change: it is built once, from the first.\n\t\t\treturn false;',
     '\t\tif (!selectOpen) {\n\t\t\tthis.changes.clear();\n\t\t\treturn false;'),
    (WATCH, 'the warning never taken down',
     '\t\tif (!selectOpen && !confirmOpen) {\n\t\t\tthis.accepted = null;\n\t\t\tthis.changes.clear();',
     '\t\tif (!selectOpen && !confirmOpen) {\n\t\t\tthis.accepted = null;'),
    (WATCH, 'one change warned about every tick after',
     '\t\t\tthis.changes.addAll(diff(this.accepted, now, names));\n\t\t\tthis.accepted = null;',
     '\t\t\tthis.changes.addAll(diff(this.accepted, now, names));'),
    (WATCH, 'before and after the wrong way round',
     '\t\t\t\tout.add(name + ": " + LootTracker.commas(was) + " now " + LootTracker.commas(is));',
     '\t\t\t\tout.add(name + ": " + LootTracker.commas(is) + " now " + LootTracker.commas(was));'),
    (WATCH, 'a stack over two slots counted as its last slot',
     '\t\t\t\t\t\ttheirs.put(ids[i], (had == null ? 0L : had) + count);',
     '\t\t\t\t\t\ttheirs.put(ids[i], (long) count);'),
    (WATCH, 'an empty slot counted as an item',
     '\t\t\t\t\tif (ids[i] >= 0 && count > 0) {',
     '\t\t\t\t\tif (ids[i] >= 0) {'),
    (WATCH, '"x 1" on every single item',
     '\t\treturn n == 1 ? "" : " x " + LootTracker.commas(n);',
     '\t\treturn " x " + LootTracker.commas(n);'),
    (PLUGIN, 'the change notice given with the setting off',
     '\t\tif (changed && this.warnChanges && this.notifyChanges) {',
     '\t\tif (changed && this.warnChanges) {'),

    # ---- WINS AND LOSSES.
    (RECORD, 'a result line counted anywhere',
     '\t\tif (!this.open()) {\n\t\t\treturn false;',
     '\t\tif (false) {\n\t\t\treturn false;'),
    (RECORD, 'a win counted every time the line is said',
     '\t\tthis.last = "Won against " + name;\n\t\tthis.settled = true;',
     '\t\tthis.last = "Won against " + name;'),
    (RECORD, 'a result long after the duel still counted',
     '\tstatic final int GRACE = 3;',
     '\tstatic final int GRACE = 30;'),
    (RECORD, 'a forfeit question from the start of a long fight taken for a forfeit',
     'this.sinceForfeitAsked >= 0 && this.sinceForfeitAsked <= FORFEIT_WINDOW',
     'this.sinceForfeitAsked >= 0'),
    (RECORD, 'an opponent timing out left open for a forfeit',
     '\t\tif (plain.equals(TIMED_OUT)) {\n\t\t\tthis.settled = true;',
     '\t\tif (plain.equals(TIMED_OUT)) {\n\t\t\tthis.settled = false;'),
    (RECORD, 'a hand-edited negative loaded as it is',
     '\t\t\t\t\tthis.losses = Math.max(0, Integer.parseInt(value.trim()));',
     '\t\t\t\t\tthis.losses = Integer.parseInt(value.trim());'),
    (PLUGIN, 'public chat counted as the game',
     '\t\tif (event.type != CHAT_GAME) {\n\t\t\treturn;',
     '\t\tif (false) {\n\t\t\treturn;'),
    (PLUGIN, 'the forfeit question looked for in the wrong box',
     '\t\tboolean asked = this.ctx.getChatInterfaceId() == DuelArenaRules.MULTI2\n',
     '\t\tboolean asked = this.ctx.getChatInterfaceId() == DuelArenaRules.MULTI2_HEADER\n'),
    (PLUGIN, 'the saved record never read back',
     '\t\tthis.record.load(this.readData(fileFor(who)));',
     '\t\tthis.record.load("");'),
    (PLUGIN, "logging out keeping the last account's record",
     '\t\tif (event.state == GameStateChanged.LOGIN_SCREEN) {\n\t\t\tthis.save();\n\t\t\tthis.account = "";',
     '\t\tif (event.state == GameStateChanged.LOGIN_SCREEN) {\n\t\t\tthis.save();'),
    (PLUGIN, "an unknown item's name left blank",
     '\t\treturn name == null || name.trim().length() == 0 ? "Item " + objId : name;',
     '\t\treturn name == null ? "Item " + objId : name;'),
]

def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in (RULES, WATCH, RECORD, PLUGIN,):
        orig[path] = read_source(path)
    if not os.path.isdir(CONTENT):
        print('no content repo at %s - the mutations only it can catch will survive, honestly'
              % CONTENT)
    env = dict(os.environ, DP_CONTENT=CONTENT)
    _work, inside = workspace('duelarena')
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
