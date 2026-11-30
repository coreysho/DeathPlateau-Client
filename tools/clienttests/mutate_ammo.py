#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_ammotest.py.

Breaks the Ammo plugin, its generated table and the generator one plausible way at a time, and
checks run_ammotest notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every one of these draws a believable number: the quiver's arrows while
the hand throws knives, the arrows a blowpipe does not fire, "12K" for 12,999, a box left on the
row after the last dart, one account's blowpipe darts shown on the next. And the table is
generated, so a generator that reads the wrong slot or lets the blowpipe in as a thrown pile
writes a wrong table that compiles. The generator mutations are caught by the test's --check
against the content, so this needs the content repo: beside this one, or named by DP_CONTENT.

    python3 tools/clienttests/mutate_ammo.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
PLUGIN = os.path.join(BUILTIN, 'AmmoPlugin.java')
TABLE = os.path.join(BUILTIN, 'AmmoItems.java')
GENERATOR = os.path.join(ROOT, 'tools/ammo/make_ammo.py')
RUNNER = os.path.join(HERE, 'run_ammotest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    # ---- THE DARTS THE SERVER SENDS (API 17).
    (PLUGIN, 'the darts varps ignored, so the box keeps the last Check',
     'boolean sent = this.ctx.isVarpSent(AmmoItems.VARP_DARTS) && this.ctx.isVarpSent(AmmoItems.VARP_DART_TYPE);',
     'boolean sent = false;'),
    (PLUGIN, 'the darts believed with only one of the two varps sent',
     'boolean sent = this.ctx.isVarpSent(AmmoItems.VARP_DARTS) && this.ctx.isVarpSent(AmmoItems.VARP_DART_TYPE);',
     'boolean sent = this.ctx.isVarpSent(AmmoItems.VARP_DARTS);'),

    # ---- WHAT COUNTS.
    (PLUGIN, 'a thrown weapon in hand ignored, so the quiver\'s arrows are shown instead',
     '\t\tif (isThrown(weapon) && weaponCount > 0) {\n\t\t\treturn new Shown(weapon, weaponCount, "");\n\t\t}\n',
     ''),
    (PLUGIN, 'a blowpipe falling through to the arrows it does not fire',
     '\t\t\t\treturn new Shown(type, darts, sent ? "In your blowpipe" : "In your blowpipe, at your last Check");\n\t\t\t}\n\t\t\treturn null;',
     '\t\t\t\treturn new Shown(type, darts, sent ? "In your blowpipe" : "In your blowpipe, at your last Check");\n\t\t\t}'),
    (PLUGIN, 'the weapon slot read as the ammo slot, so a bow counts itself',
     '\t\tint ammo = slot(worn, AmmoItems.SLOT_AMMO);',
     '\t\tint ammo = slot(worn, AmmoItems.SLOT_WEAPON);'),

    # ---- THE COUNT.
    (PLUGIN, 'thousands from four digits, so 9999 reads 9.9K',
     '\t\tif (plain.length() <= 4) {',
     '\t\tif (plain.length() <= 3) {'),
    (PLUGIN, 'the count rounded rather than cut, so 12,399 reads 12.4K',
     '\t\tlong tenths = quantity * 10L / scale;',
     '\t\tlong tenths = (quantity * 10L + scale / 2) / scale;'),

    # ---- THE BLOWPIPE.
    (PLUGIN, 'the Check count read without its comma, so 1,432 is not a number',
     '.replace(",", ""));',
     ');'),
    (PLUGIN, 'the lines that empty a blowpipe ignored',
     '\t\t\tif (text.equals(AmmoItems.EMPTY[i])) {',
     '\t\t\tif (false) {'),
    (PLUGIN, 'the darts kept when another account logs in',
     '\t\t\t\tthis.account = name;\n\t\t\t\tthis.pipeDart = -1;\n\t\t\t\tthis.pipeDarts = -1;',
     '\t\t\t\tthis.account = name;'),
    (PLUGIN, 'any chat line read, so a player typing the words sets the darts',
     '\t\tif (event.type == CHAT_GAME && this.onMessage(event.message)) {',
     '\t\tif (this.onMessage(event.message)) {'),
    (PLUGIN, 'the tooltip not saying the blowpipe count is from the last Check',
     'sent ? "In your blowpipe" : "In your blowpipe, at your last Check"',
     '"In your blowpipe"'),

    # ---- THE BOX.
    (PLUGIN, 'a new item put on the old box, so the knives show the arrows\' picture',
     '\t\tif (this.box == null || this.boxObj != shown.obj) {',
     '\t\tif (this.box == null) {'),
    (PLUGIN, 'the box left on the row when nothing counts',
     '\t\t\tif (this.box != null) {\n\t\t\t\tthis.removeInfoBox(this.box);\n\t\t\t\tthis.box = null;',
     '\t\t\tif (this.box != null) {\n\t\t\t\tthis.box = null;'),
    (PLUGIN, 'the old box left beside the new one when the item changes',
     '\t\t\tif (this.box != null) {\n\t\t\t\tthis.removeInfoBox(this.box);\n\t\t\t}\n\t\t\tthis.box = new InfoBox(name)',
     '\t\t\tthis.box = new InfoBox(name)'),

    # ---- THE TABLE.
    (TABLE, 'rune knives typed out of the thrown list and not regenerated',
     '\t\t868, // Rune knife (rune_knife)\n',
     ''),

    # ---- THE GENERATOR.
    (GENERATOR, 'the stackable test dropped, so the blowpipe is a thrown pile of one',
     "        (thrown if props.get('stackable') == 'yes' else holders).append(row)",
     "        thrown.append(row)"),
    (GENERATOR, 'the ammo slot read as the shield slot',
     "    for name in ('wearpos_rhand', 'wearpos_quiver'):",
     "    for name in ('wearpos_rhand', 'wearpos_lhand'):"),
    (GENERATOR, 'only the plain thrown tab\'s categories, so chinchompas are not thrown',
     "THROWN_TABS = ('combat_thrown', 'combat_chinchompa')",
     "THROWN_TABS = ('combat_bow',)"),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isdir(CONTENT):
        print('mutate_ammo: no content repo at %s - the generator mutations need it' % CONTENT)
        return 2
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    _work, inside = workspace('ammo')
    env = dict(os.environ, DP_CONTENT=CONTENT)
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
