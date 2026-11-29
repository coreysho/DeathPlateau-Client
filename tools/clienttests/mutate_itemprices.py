#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_itempricestest.py.

Breaks Item prices one plausible way at a time and checks run_itempricestest notices - and
notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below still draws a box with a number in it. A stack priced
as one of it, an alch at full value, a profit that forgot the rune, a bank tab totalled over the
whole bank, a box for the item one cell over in a bank tab: each is a tooltip a player believes.

    python3 tools/clienttests/mutate_itemprices.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAVA = os.path.join(ROOT, 'src/main/java/jagex2/client')
PLUGIN = os.path.join(JAVA, 'plugin/builtin/ItemPricesPlugin.java')
TRACKER = os.path.join(JAVA, 'plugin/builtin/LootTracker.java')
CTX = os.path.join(JAVA, 'plugin/PluginContext.java')
BASE = os.path.join(JAVA, 'plugin/Plugin.java')
MANAGER = os.path.join(JAVA, 'plugin/PluginManager.java')
CLIENT = os.path.join(JAVA, 'Client.java')
GENERATOR = os.path.join(ROOT, 'tools/prices/make_untradeables.py')
RUNNER = os.path.join(HERE, 'run_itempricestest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    # ---- THE BOX.
    (PLUGIN, 'a stack valued as one of it',
     '\t\t\tout.add("Value: " + LootTracker.gp(each * count) + " gp"',
     '\t\t\tout.add("Value: " + LootTracker.gp(each) + " gp"'),
    (PLUGIN, 'the alch line at the full store value',
     '\t\tlong alch = LootTracker.highAlch(each);\n',
     '\t\tlong alch = each;\n'),
    (PLUGIN, 'the profit forgetting the nature rune',
     '\t\t\t\tlong profit = alch - this.lookup.value(NATURE_RUNE);',
     '\t\t\t\tlong profit = alch;'),
    (PLUGIN, 'a losing alch drawn in green',
     '\t\t\t\tString colour = profit >= 0 ? "@gre@" : "@red@";',
     '\t\t\t\tString colour = profit >= 0 ? "@red@" : "@gre@";'),
    (PLUGIN, '"ea" on a single item',
     '\t\tboolean showEach = this.showEA && count > 1;',
     '\t\tboolean showEach = this.showEA;'),
    (PLUGIN, 'a box for a bank placeholder',
     '\t\tif (count <= 0) {\n\t\t\t// a bank placeholder',
     '\t\tif (count < 0) {\n\t\t\t// a bank placeholder'),
    (PLUGIN, 'coins priced and alched like any item',
     '\t\tif (objId == COINS || objId == PLATINUM_TOKEN) {\n\t\t\treturn new String[]',
     '\t\tif (false) {\n\t\t\treturn new String[]'),
    (PLUGIN, 'hide-untradeables ignored',
     '\t\tif (this.hideUntradeables && this.lookup.untradeable(objId)) {',
     '\t\tif (false) {'),
    (PLUGIN, 'a box for an item with no store price',
     '\t\tif (each <= 0) {\n\t\t\t// RuneLite',
     '\t\tif (each < 0) {\n\t\t\t// RuneLite'),

    # ---- WHERE.
    (PLUGIN, 'the bank following the inventory setting',
     '\t\tif (comId == BANK) {\n\t\t\treturn this.showWhileBanking;',
     '\t\tif (comId == BANK) {\n\t\t\treturn this.showInventory;'),
    (PLUGIN, 'a box on a shop\'s stock',
     '\t\t// a shop\'s stock, a trade offer, a reward window: RuneLite shows nothing there either\n\t\treturn false;',
     '\t\t// a shop\'s stock, a trade offer, a reward window: RuneLite shows nothing there either\n\t\treturn true;'),
    (PLUGIN, 'a box while a right-click menu is open',
     '\t\tint[] hovered = this.ctx.isMenuOpen() ? null : this.ctx.getHoveredItem();',
     '\t\tint[] hovered = this.ctx.getHoveredItem();'),
    (PLUGIN, 'the sidebar not repainted once the box goes, so it stays behind',
     '\t\tif (onSidebar || this.sidebarDirty) {',
     '\t\tif (onSidebar) {'),
    (PLUGIN, 'the box not flipped at the right edge, so it runs off it',
     '\t\tif (x + w > width) {\n\t\t\tx = mx - w - 4;\n\t\t}',
     '\t\tif (x + w > width) {\n\t\t\tx = mx + 12;\n\t\t}'),

    # ---- THE BANK TITLE.
    (PLUGIN, 'the value labelled even when it is alone',
     '\t\t\tif (showAlch) {\n\t\t\t\tout.append("Value: ");',
     '\t\t\tif (true) {\n\t\t\t\tout.append("Value: ");'),
    (PLUGIN, 'exact bank value ignored',
     "\t\t\tout.append(exact ? LootTracker.commas(value) : LootTracker.gp(value)).append(')');",
     "\t\t\tout.append(LootTracker.gp(value)).append(')');"),
    (PLUGIN, 'coins in the bank alched at 60%',
     '\t\tif (objId == COINS || objId == PLATINUM_TOKEN) {\n\t\t\treturn this.valueEach(objId);',
     '\t\tif (false) {\n\t\t\treturn this.valueEach(objId);'),
    (PLUGIN, 'the title kept after the bank closes',
     '\t\tif (!this.showBankValue || this.ctx.getOpenInterfaceId() != BANK_WINDOW) {',
     '\t\tif (!this.showBankValue) {'),
    (CTX, 'the bank tab ignored: every slot counted, in slot order',
     '\t\tint[] map = com.invCellSlot;\n',
     '\t\tint[] map = null;\n'),

    # ---- THE API AND THE CLIENT UNDER IT.
    (CLIENT, 'the hover recorded as the grid cell, not the real slot behind it',
     '\t\t\t\t\t\t\t\t\tthis.hoveredItemSlot = realSlot;\n',
     '\t\t\t\t\t\t\t\t\tthis.hoveredItemSlot = var18;\n'),
    (CTX, 'the bag\'s box put on the game view',
     '\t\tint layer = area == 1 ? Overlay.LAYER_SIDEBAR',
     '\t\tint layer = area == 0 ? Overlay.LAYER_SIDEBAR'),
    (MANAGER, 'a suffix that replaces the title instead of following it',
     '\t\t\t\tout = out + suffix;\n',
     '\t\t\t\tout = suffix;\n'),
    (BASE, 'the title\'s words left behind when the plugin stops',
     '\t\tthis.textSuffixes = null; // Item prices: the bank title goes back to its own words\n',
     ''),

    # ---- THE SAME PRICES.
    (TRACKER, 'the alch floor of one coin dropped',
     '\t\treturn value <= 0 ? 0 : Math.max(value * 6 / 10, 1);',
     '\t\treturn value <= 0 ? 0 : value * 6 / 10;'),
    (GENERATOR, 'notes of untradeable items left off the untradeable list',
     '    return link is not None and untradeable(objs, link, depth + 1)',
     '    return False'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    if not os.path.isdir(CONTENT):
        print('no content repo at %s - the generator mutation below will survive, honestly'
              % CONTENT)
    env = dict(os.environ, DP_CONTENT=CONTENT)
    _work, inside = workspace('itemprices')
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
