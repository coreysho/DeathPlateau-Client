#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_itemstatstest.py.

Breaks the Item stats plugin, its generated table and the generator one plausible way at a time,
and checks run_itemstatstest notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every number in an item stats box is believable. A shark that says +20
at 95 hitpoints, a brew whose drain is worked off the base level, a Zamorak brew's damage off the
wrong hitpoints, a two-handed sword compared against the sword alone: each is a tidy line in a
tidy box, a few levels out, and a player eats or swaps on it. And the table is generated, so a
generator that skips the category triggers or a switch case writes a wrong table that compiles.
Every one of those is below.

The generator mutations are caught by the test's --check against the content, so this needs the
content repo: beside this one, or named by DP_CONTENT.

    python3 tools/clienttests/mutate_itemstats.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
MODEL = os.path.join(BUILTIN, 'ItemStats.java')
TABLE = os.path.join(BUILTIN, 'ItemStatTable.java')
PLUGIN = os.path.join(BUILTIN, 'ItemStatsPlugin.java')
PRICES = os.path.join(BUILTIN, 'ItemPricesPlugin.java')
CONTEXT = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/PluginContext.java')
GENERATOR = os.path.join(ROOT, 'tools/itemstats/make_itemstats.py')
RUNNER = os.path.join(HERE, 'run_itemstatstest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

MUTS = [
    # ---- THE ARITHMETIC.
    (MODEL, 'a heal not stopped at the base: a shark at 95 says +20',
     '\t\t\t\tlevel[skill] = Math.max(Math.min(current + heal, base), current);',
     '\t\t\t\tlevel[skill] = current + heal;'),
    (MODEL, 'a boost not capped at base + boost, so a second brew stacks',
     '\t\t\t\tint boosted = Math.max(Math.min(current + boost, base + boost), current);',
     '\t\t\t\tint boosted = current + boost;'),
    (MODEL, 'a drain worked off the base level rather than the current one',
     '\t\t\t\tint amount = constant + current * percent / 100;',
     '\t\t\t\tint amount = constant + base * percent / 100;'),
    (MODEL, 'a Zamorak brew\'s damage off the base hitpoints, not the current',
     '\t\t\t\tint damage = percent * current / 100 + constant;',
     '\t\t\t\tint damage = percent * base / 100 + constant;'),
    (MODEL, 'every step read off the starting levels, not the last step\'s',
     '\t\t\tint current = level[skill];',
     '\t\t\tint current = levels[skill];'),
    (MODEL, 'run energy restored past full',
     '\t\t\t\trun = Math.min(Math.max(run + constant, 0), 10000);',
     '\t\t\t\trun = run + constant;'),
    (MODEL, 'a partly capped heal coloured as a full one',
     '\t\treturn relative >= c.theoretical ? BETTER_UNCAPPED : BETTER_SOMECAPPED;',
     '\t\treturn BETTER_UNCAPPED;'),

    # ---- EQUIPMENT.
    (MODEL, 'a two-handed sword compared against the right hand alone, forgetting the shield',
     '\t\t\t\tif (a[i] == b[j]) {',
     '\t\t\t\tif (i == 0 && j == 0 && a[i] == b[j]) {'),
    (MODEL, 'a second scimitar treated as a stack, so a swap that changes nothing shows a box',
     '\t\tfor (int slot = 0; slot < wornIds.length && row[STACKABLE] == 1; slot++) {',
     '\t\tfor (int slot = 0; slot < wornIds.length; slot++) {'),
    (PLUGIN, 'the item you are wearing compared with itself, so its box is empty',
     'int[] b = worn || !this.compareEquipped ?',
     'int[] b = !this.compareEquipped ?'),

    # ---- THE BOX.
    (PLUGIN, 'a box for a bank placeholder',
     '\t\tif (count <= 0 || !this.shownIn(comId)) {',
     '\t\tif (!this.shownIn(comId)) {'),
    (PLUGIN, 'a gain written without its plus sign',
     '\t\treturn n >= 0 ? "+" + n : String.valueOf(n);',
     '\t\treturn String.valueOf(n);'),
    (PLUGIN, 'drawn before Item prices\' box, so it cannot go under it',
     '\t\t\treturn 101;',
     '\t\t\treturn 99;'),
    (PRICES, 'a price box\'s record never cleared, so the stats box sits under a box that is gone',
     '\t\t\tif (drawn != null && drawn[4] == this.layer) {\n\t\t\t\tdrawn = null;\n\t\t\t}\n',
     ''),
    (CONTEXT, 'run energy read as always full',
     '\t\treturn this.client.runenergy;',
     '\t\treturn 100;'),

    # ---- THE TABLE.
    (TABLE, 'the shark retuned by hand and not regenerated',
     '"385|H3,20,0", // shark, heal_20',
     '"385|H3,22,0", // shark, heal_20'),

    # ---- THE GENERATOR.
    (GENERATOR, 'a negative percent with a zero constant read as a boost (the Zamorak brew\'s damage)',
     '                    if constant < 0 or percent < 0:',
     '                    if constant < 0:'),
    (GENERATOR, 'the category triggers forgotten, so every ordinary food drops out',
     "    if props.get('category'):\n        keys.append(",
     "    if False:\n        keys.append("),
    (GENERATOR, 'a switch_obj case ignored, so an antipoison reads as a stat potion',
     '        if debug in names:\n            return text\n',
     ''),
    (GENERATOR, 'wearpos2 forgotten, so a two-handed sword no longer takes the shield',
     "        for key in ('wearpos', 'wearpos2', 'wearpos3'):",
     "        for key in ('wearpos', 'wearpos3', 'wearpos3'):"),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isdir(CONTENT):
        print('mutate_itemstats: no content repo at %s - the generator mutations need it' % CONTENT)
        return 2
    orig = {}
    for path in (MODEL, TABLE, PLUGIN, PRICES, CONTEXT, GENERATOR):
        orig[path] = read_source(path)
    _work, inside = workspace('itemstats')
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
