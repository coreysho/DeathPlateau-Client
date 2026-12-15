#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_combatleveltest.py.

Breaks the Combat Level plugin one plausible way at a time, and checks run_combatleveltest notices
- by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every one of these is a believable number: 3.375 for a new account, a
ranger's level a whole one high, "3.40", a Defence row that quietly counts Hitpoints, a Prayer row
the owner said must not be there, a decimal glued to a level the server has not sent yet, a range
under the Wilderness level that goes below 3, a range left where the box was when the window grew.

    python3 tools/clienttests/mutate_combatlevel.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
PLUGIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin/CombatLevelPlugin.java')
CONTEXT = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/PluginContext.java')
RUNNER = os.path.join(HERE, 'run_combatleveltest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
# AND DP_ENGINE, TOO. THE RUNNER RUNS IN A COPY (mutate_guard.workspace), so its own default -
# ../Engine-TS beside ITS root - is beside a temp directory, where there is none. Without this the
# check of the engine's getCombatLevel skipped on every mutation, so no mutation could be caught by it.
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

MUTS = [
    # ---- THE SUMS.
    (PLUGIN, 'ranged times 3 over 2 not rounded down before the 13',
     '\t\tint range = 13 * (ranged * 3 / 2);',
     '\t\tint range = 13 * ranged * 3 / 2;'),
    (PLUGIN, 'half prayer rounded up',
     '\t\tint base = 10 * (defence + hitpoints + prayer / 2);',
     '\t\tint base = 10 * (defence + hitpoints + (prayer + 1) / 2);'),
    (PLUGIN, 'the decimal kept with its trailing zeros, "3.40"',
     '\t\twhile (digits.endsWith("0")) {',
     '\t\twhile (digits.endsWith("00")) {'),
    (PLUGIN, 'a fortieth taken as 0.02',
     '\t\tint thousandths = fortieths % 40 * 25;',
     '\t\tint thousandths = fortieths % 40 * 20;'),
    (PLUGIN, 'boosted levels instead of base levels',
     '\t\t\tlevels[i] = this.ctx.getBaseLevel(i);',
     '\t\t\tlevels[i] = this.ctx.getSkillLevel(i);'),

    # ---- THE ROWS, AND THE OWNER'S RULE.
    (PLUGIN, "RuneLite's Defence/Hitpoints row put back",
     '\t\tadd(lines, needed(levels, new int[] { DEFENCE }), "Defence");',
     '\t\tadd(lines, needed(levels, new int[] { DEFENCE, HITPOINTS }), "Defence/Hitpoints");'),
    (PLUGIN, "RuneLite's Prayer row put back",
     '\t\tadd(lines, needed(levels, new int[] { MAGIC }), "Magic");',
     '\t\tadd(lines, needed(levels, new int[] { MAGIC }), "Magic");\n\t\tadd(lines, needed(levels, new int[] { PRAYER }), "Prayer");'),
    (PLUGIN, 'the levels needed one too many',
     '\t\t\tif (level(next) > now) {\n\t\t\t\treturn added;',
     '\t\t\tif (level(next) > now) {\n\t\t\t\treturn added + 1;'),
    (PLUGIN, 'a skill at 99 still counted as trainable',
     '\t\t\t\tif (next[skills[i]] < MAX_LEVEL && (lowest == -1 || next[skills[i]] < next[lowest])) {',
     '\t\t\t\tif (next[skills[i]] < MAX_LEVEL + 50 && (lowest == -1 || next[skills[i]] < next[lowest])) {'),

    # ---- WHERE THE DECIMAL GOES.
    (PLUGIN, "the combat tab's decimal added to a level the server has not sent yet",
     '\t\tboolean tabAgrees = fraction != null && this.ctx.getCombatLevel() == level;',
     '\t\tboolean tabAgrees = fraction != null;'),
    (PLUGIN, "the summary's decimal added to a number the server has not updated",
     '\t\tboolean summaryAgrees = fraction != null && this.ctx.getInterfaceText(SUMMARY_COMBAT).trim().equals(String.valueOf(level));',
     '\t\tboolean summaryAgrees = fraction != null;'),
    (PLUGIN, 'Show precise combat level ignored',
     '\t\tif (this.showPreciseCombatLevel && levels != null) {',
     '\t\tif (levels != null) {'),
    (PLUGIN, 'the remembered decimals not forgotten when switched off, so they never come back',
     '\t\t// forgotten with the plugin\'s own copy (Plugin.clearOverlays), or they would never be set again\n\t\tthis.suffixes.clear();\n',
     ''),

    # ---- THE BOX.
    (PLUGIN, 'Calculate next level ignored',
     '\t\tthis.hovered = this.showLevelsUntil && levels != null ? this.hoveredLevel() : null;',
     '\t\tthis.hovered = levels != null ? this.hoveredLevel() : null;'),
    (PLUGIN, 'the box drawn over the level instead of under it',
     '\t\tint y = at[1] + at[3] + 2;',
     '\t\tint y = Math.max(0, at[1] - 10);'),

    # ---- THE WILDERNESS.
    (PLUGIN, 'a range at Wilderness level 100 and up, which the box does not show',
     '\t\treturn level > 0 && level < 100 ? level : 0;',
     '\t\treturn level > 0 ? level : 0;'),
    (PLUGIN, 'the range allowed below level 3',
     '\t\treturn Math.max(MIN_COMBAT, combat - wilderness) + "-"',
     '\t\treturn (combat - wilderness) + "-"'),
    (PLUGIN, 'underground counted from the surface',
     ' : overlay == UNDERGROUND_OVERLAY ? UNDERGROUND_BASE_Z : -1;',
     ' : overlay == UNDERGROUND_OVERLAY ? WILDERNESS_BASE_Z : -1;'),
    (PLUGIN, 'Show level range in wilderness ignored',
     '\t\tif (!this.wildernessAttackLevelRange || !this.ctx.isLoggedIn()) {',
     '\t\tif (!this.ctx.isLoggedIn()) {'),
    (CONTEXT, 'the range left where the box was when the window grows',
     '\t\t\tif (x + child.width / 2 > root.width / 2) {\n\t\t\t\tx += shift[0];\n\t\t\t}',
     ''),
]

def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isfile(os.path.join(ENGINE, 'src/engine/entity/Player.ts')):
        print('mutate_combatlevel: no engine at %s (DP_ENGINE) - the server formula check needs it' % ENGINE)
        return 2
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    _work, inside = workspace('combatlevel')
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
