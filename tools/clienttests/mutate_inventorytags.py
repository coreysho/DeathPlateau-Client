#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_inventorytagstest.py.

Breaks Inventory tags, and the item menu API it adds its rows through, one plausible way at a time
and checks run_inventorytagstest notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below still offers rows and still draws a coloured line. Rows
without shift, Mark and Remove swapped, a row that sits on top as the left click, an outline round
the slot rather than the item: each is a menu or a mark a player acts on.

    python3 tools/clienttests/mutate_inventorytags.py [filter]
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
PLUGIN = os.path.join(JAVA, 'plugin/builtin/InventoryTagsPlugin.java')
GRAPHICS = os.path.join(JAVA, 'plugin/OverlayGraphics.java')
OPENING = os.path.join(JAVA, 'plugin/event/ItemMenuOpening.java')
CLIENT = os.path.join(JAVA, 'Client.java')
RUNNER = os.path.join(HERE, 'run_inventorytagstest.py')

MUTS = [
    # ---- THE MENU.
    (PLUGIN, 'the rows offered without shift',
     '\t\tif (event.componentId != ItemSlot.INVENTORY || !this.ctx.isShiftHeld() || this.account.length() == 0) {',
     '\t\tif (event.componentId != ItemSlot.INVENTORY || this.account.length() == 0) {'),
    (PLUGIN, 'the rows offered on the worn tab and in the bank',
     '\t\tif (event.componentId != ItemSlot.INVENTORY || !this.ctx.isShiftHeld() || this.account.length() == 0) {',
     '\t\tif (!this.ctx.isShiftHeld() || this.account.length() == 0) {'),
    (PLUGIN, 'Mark and Remove swapped',
     '\t\t\tString option = GROUPS[i].equals(current) ? MENU_REMOVE : MENU_SET;',
     '\t\t\tString option = GROUPS[i].equals(current) ? MENU_SET : MENU_REMOVE;'),
    (PLUGIN, 'a stale Remove taking off a tag from another group',
     '\t\t} else if (MENU_REMOVE.equals(event.option) && group.equals(this.tagOf(event.itemId))) {',
     '\t\t} else if (MENU_REMOVE.equals(event.option)) {'),
    (PLUGIN, "another plugin's row taken for a tag",
     '\t\tif (this.groupColour(group) < 0) {\n\t\t\treturn;',
     '\t\tif (false) {\n\t\t\treturn;'),
    (CLIENT, 'the rows put on the menu bottom first, Group 6 on top',
     '\t\tfor (int i = rows.size() - 1; i >= 0 && this.menuSize < 400; i--) {',
     '\t\tfor (int i = 0; i < rows.size() && this.menuSize < 400; i++) {'),
    (CLIENT, "the rows sorted above the item's own options, one of them the left click",
     '\tpublic static final int PLUGIN_ITEM_ACTION = 1778;',
     '\tpublic static final int PLUGIN_ITEM_ACTION = 778;'),
    (OPENING, "a row's option allowed colour tags, so it can pose as the game's",
     '\t\tthis.rows.add(new String[] { option.trim().replace("@", ""), target == null ? "" : target });',
     '\t\tthis.rows.add(new String[] { option.trim(), target == null ? "" : target });'),
    (OPENING, 'the nearest menu colour judged by red alone',
     '\t\t\tlong distance = dr * dr + dg * dg + db * db;',
     '\t\t\tlong distance = dr * dr;'),

    # ---- THE SETTINGS AND THE FILE.
    (PLUGIN, "Group 3 not RuneLite's blue",
     '\tpublic String groupColor3 = "0000FF";',
     '\tpublic String groupColor3 = "0000FE";'),
    (PLUGIN, 'the outline off by default, unlike RuneLite',
     '\tpublic boolean showTagOutline = true;',
     '\tpublic boolean showTagOutline = false;'),
    (PLUGIN, 'a saved tag to no group read back',
     '\t\t\t\t\tif (GROUPS[i].equals(group) && id >= 0) {',
     '\t\t\t\t\tif (id >= 0) {'),
    (PLUGIN, "one account's tags kept for the next",
     '\t\tif (event.state == GameStateChanged.LOGIN_SCREEN) {\n\t\t\tthis.tags.clear();\n',
     '\t\tif (event.state == GameStateChanged.LOGIN_SCREEN) {\n'),

    # ---- THE DRAWING.
    (PLUGIN, "the underline on the slot's bottom edge rather than under it",
     '\t\t\t\tg.hline(item.x(), item.y() + item.height() + 2, item.width() + 1, colour);',
     '\t\t\t\tg.hline(item.x(), item.y() + item.height() - 1, item.width() + 1, colour);'),
    (PLUGIN, 'the fill opacity ignored',
     '\t\t\t\tg.itemFill(item, colour, Math.max(0, Math.min(255, InventoryTagsPlugin.this.fillOpacity)));',
     '\t\t\t\tg.itemFill(item, colour, 255);'),
    (PLUGIN, 'no tags on the worn tab',
     '\t\t\treturn ItemSlot.IN_INVENTORY | ItemSlot.IN_EQUIPMENT;',
     '\t\t\treturn ItemSlot.IN_INVENTORY;'),
    (GRAPHICS, 'the outline taking a corner too, a pixel thicker on a diagonal',
     '\t\t\t\tif (opaque(icon, px - 1, py) || opaque(icon, px + 1, py) || opaque(icon, px, py - 1) || opaque(icon, px, py + 1)) {',
     '\t\t\t\tif (opaque(icon, px - 1, py) || opaque(icon, px + 1, py) || opaque(icon, px, py - 1) || opaque(icon, px, py + 1) || opaque(icon, px - 1, py - 1)) {'),
    (GRAPHICS, 'the outline painted over the item itself',
     '\t\t\t\tif (opaque(icon, px, py)) {\n\t\t\t\t\tcontinue;\n\t\t\t\t}\n',
     ''),
    (GRAPHICS, 'the fill painting the whole slot, not the picture',
     '\t\t\t\tif (opaque(icon, px, py)) {\n\t\t\t\t\tplot(left + px, top + py, colour, a);',
     '\t\t\t\tif (true) {\n\t\t\t\t\tplot(left + px, top + py, colour, a);'),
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
    _work, inside = workspace('inventorytags')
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
