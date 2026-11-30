#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_itemchargestest.py.

Breaks Item charges one plausible way at a time and checks run_itemchargestest notices - by NAMING a
check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below still draws a number on an item. A count in the wrong
colour, a "?" turned into "-1", a ring of forging that spends a charge for the ring that just
melted, plain runes spending a binding necklace, a player's chat line counted as the game's: each
is a number somebody teleports or smelts on.

    python3 tools/clienttests/mutate_itemcharges.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAVA = os.path.join(ROOT, 'src/main/java/jagex2/client')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')
PLUGIN = os.path.join(JAVA, 'plugin/builtin/ItemChargesPlugin.java')
RUNNER = os.path.join(HERE, 'run_itemchargestest.py')

CLIENT = os.path.join(JAVA, 'Client.java')

MUTS = [
    # ---- THE COUNTS THE SERVER SENDS (API 17).
    (PLUGIN, 'the varps ignored, so a sent count still reads chat\'s',
     '\t\tif (varp >= 0 && this.ctx != null && this.ctx.isVarpSent(varp)) {',
     '\t\tif (false) {'),
    (PLUGIN, 'the varps believed even when the server never sent them',
     '\t\tif (varp >= 0 && this.ctx != null && this.ctx.isVarpSent(varp)) {',
     '\t\tif (varp >= 0 && this.ctx != null) {'),
    (PLUGIN, 'the ring of forging\'s varp read as charges left, not used',
     '\t\t\treturn Math.max(0, FORGING_MAX - value);',
     '\t\t\treturn value;'),
    (PLUGIN, 'a never-used necklace or amulet read as 0 charges',
     '\t\treturn value <= 0 ? max : value;',
     '\t\treturn value;'),
    (CLIENT, 'a batched varp not marked as sent',
     '\t\tthis.varCache[varp] = value;\n\t\tthis.varpSent[varp] = true;',
     '\t\tthis.varCache[varp] = value;'),

    # ---- THE COLOURS AND THE TEXT.
    (PLUGIN, 'the very low colour only under the warning, not at it',
     '\t\tif (charges <= this.veryLowWarning) {',
     '\t\tif (charges < this.veryLowWarning) {'),
    (PLUGIN, 'the low colour only under the warning, not at it',
     '\t\tif (charges <= this.lowWarning) {',
     '\t\tif (charges < this.lowWarning) {'),
    (PLUGIN, 'an unknown count drawn as -1 rather than "?"',
     '\t\treturn charges < 0 ? "?" : String.valueOf(charges);',
     '\t\treturn String.valueOf(charges);'),

    # ---- THE SETTINGS.
    (PLUGIN, 'potion doses switched by the teleport setting',
     '\t\t\treturn this.showPotionDoseCount;',
     '\t\t\treturn this.showTeleportCharges;'),
    (PLUGIN, 'potion doses on by default, unlike RuneLite',
     '\tpublic boolean showPotionDoseCount = false;',
     '\tpublic boolean showPotionDoseCount = true;'),
    (PLUGIN, 'the recoil notification on by default, unlike RuneLite',
     '\tpublic boolean recoilNotification = false;',
     '\tpublic boolean recoilNotification = true;'),
    (PLUGIN, 'the chemistry notification ignoring its setting',
     '\t\t\tthis.notifyIf(this.amuletOfChemistryNotification, line);',
     '\t\t\tthis.notifyIf(true, line);'),

    # ---- THE LINES.
    (PLUGIN, '"1 charge left." not read, only the plural',
     'Pattern.compile("^Your amulet of chemistry has (\\\\d+) charges? left\\\\.$");',
     'Pattern.compile("^Your amulet of chemistry has (\\\\d+) charges left\\\\.$");'),
    (PLUGIN, 'a crumbled amulet leaving the next one at 0',
     '\t\t\treturn this.set(KEY_CHEMISTRY, CHEMISTRY_MAX);',
     '\t\t\treturn this.set(KEY_CHEMISTRY, 0);'),
    (PLUGIN, "the old ring's last bar spent off the new ring",
     '\t\t\tif (this.forgingJustMelted) {\n\t\t\t\tthis.forgingJustMelted = false;\n\t\t\t\treturn false;\n\t\t\t}\n',
     ''),
    (PLUGIN, 'an iron bar spending a ring that is not worn',
     '\t\t\treturn this.wearing(RING_OF_FORGING) && this.spend(KEY_FORGING);',
     '\t\t\treturn this.spend(KEY_FORGING);'),
    (PLUGIN, 'plain runes spending the binding necklace',
     'Pattern.compile("^You bind the temple\'s power into (Mist|Dust|Mud|Smoke|Steam|Lava) rune\\\\.$");',
     'Pattern.compile("^You bind the temple\'s power into .*$");'),
    (PLUGIN, "the old necklace's last bind spent off the new one",
     '\t\t\tif (this.bindingJustBroke) {\n\t\t\t\tthis.bindingJustBroke = false;\n\t\t\t\treturn false;\n\t\t\t}\n',
     ''),
    (PLUGIN, 'a use with no known count turned into a count of 0',
     '\t\tif (value == null) {\n\t\t\treturn false;\n\t\t}\n\t\treturn this.set(key, Math.max(0, value - 1));',
     '\t\tif (value == null) {\n\t\t\treturn this.set(key, 0);\n\t\t}\n\t\treturn this.set(key, Math.max(0, value - 1));'),
    (PLUGIN, 'a colour tag hiding the line',
     '\t\tString line = ChatMatcher.strip(raw).trim();',
     '\t\tString line = raw.trim();'),
    (PLUGIN, "a player's chat counted as the game's",
     '\t\tif (event.type != 0 || event.message == null) {',
     '\t\tif (event.message == null) {'),
    (PLUGIN, 'the ring melting after 141, not 140',
     '\tstatic final int FORGING_MAX = 140;',
     '\tstatic final int FORGING_MAX = 141;'),

    # ---- PER ACCOUNT, WHERE, AND THE BOXES.
    (PLUGIN, "one account's counts kept for the next",
     '\t\t\tthis.save();\n\t\t\tthis.tracked.clear();\n\t\t\tthis.account = "";\n\t\t\tthis.forgingJustMelted = false;',
     '\t\t\tthis.save();\n\t\t\tthis.account = "";\n\t\t\tthis.forgingJustMelted = false;'),
    (PLUGIN, 'counts drawn in the bank too',
     '\t\t\treturn ItemSlot.IN_INVENTORY | ItemSlot.IN_EQUIPMENT;',
     '\t\t\treturn ItemSlot.IN_INVENTORY | ItemSlot.IN_EQUIPMENT | ItemSlot.IN_BANK;'),
    (PLUGIN, 'the count drawn at the bottom of the slot, under an identification label',
     '\t\t\tg.text(item.x() - 1, item.y() + 15,',
     '\t\t\tg.text(item.x() - 1, item.y() + 31,'),
    (PLUGIN, "a worn item's box left on the row when it comes off",
     '\t\t\t\tif (box != null) {\n\t\t\t\t\tthis.removeInfoBox(box);\n\t\t\t\t\tthis.boxes.remove(slot);\n\t\t\t\t}\n\t\t\t\tcontinue;',
     '\t\t\t\tcontinue;'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    if not os.path.isdir(CONTENT):
        print('no content repo at %s - the generator mutation below will survive, honestly'
              % CONTENT)
    env = dict(os.environ, DP_CONTENT=CONTENT, DP_ENGINE=ENGINE)
    _work, inside = workspace('itemcharges')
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
