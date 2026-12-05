#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_itemidentificationtest.py.

Breaks Item identification, and the item-slot overlay API it draws through, one plausible way at a
time and checks run_itemidentificationtest notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below still draws a few letters on an item. A herb labelled
by the seeds' switch, a medium name where a short one was asked for, a label on the worn tab or
missing from the bank, a label left behind when the plugin stops: each is a picture a player trusts.

    python3 tools/clienttests/mutate_itemidentification.py [filter]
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
PLUGIN = os.path.join(JAVA, 'plugin/builtin/ItemIdentificationPlugin.java')
BASE = os.path.join(JAVA, 'plugin/Plugin.java')
MANAGER = os.path.join(JAVA, 'plugin/PluginManager.java')
SLOT = os.path.join(JAVA, 'plugin/ItemSlot.java')
CLIENT = os.path.join(JAVA, 'Client.java')
GENERATOR = os.path.join(ROOT, 'tools/items/make_item_tables.py')
RUNNER = os.path.join(HERE, 'run_itemidentificationtest.py')

MUTS = [
    # ---- THE WORDS.
    (PLUGIN, 'Short and Medium swapped',
     '\t\treturn MEDIUM.equals(this.identificationType) ? ItemIdentifications.MEDIUM[at] : ItemIdentifications.SHORT[at];',
     '\t\treturn MEDIUM.equals(this.identificationType) ? ItemIdentifications.SHORT[at] : ItemIdentifications.MEDIUM[at];'),
    (PLUGIN, 'herbs switched by the herb seeds setting',
     '\t\t} else if ("HERB".equals(type)) {\n\t\t\treturn this.showHerbs;',
     '\t\t} else if ("HERB".equals(type)) {\n\t\t\treturn this.showHerbSeeds;'),
    (PLUGIN, 'potions shown whatever the setting says',
     '\t\t} else if ("POTION".equals(type)) {\n\t\t\treturn this.showPotions;',
     '\t\t} else if ("POTION".equals(type)) {\n\t\t\treturn true;'),
    (PLUGIN, 'saplings off by default, unlike RuneLite',
     '\tpublic boolean showSaplings = true;',
     '\tpublic boolean showSaplings = false;'),
    (PLUGIN, 'herbs on by default, unlike RuneLite',
     '\tpublic boolean showHerbs = false;',
     '\tpublic boolean showHerbs = true;'),

    # ---- WHERE.
    (PLUGIN, 'labels on the worn tab too',
     '\t\t\treturn ItemSlot.IN_INVENTORY | ItemSlot.IN_BANK;',
     '\t\t\treturn ItemSlot.IN_INVENTORY | ItemSlot.IN_BANK | ItemSlot.IN_EQUIPMENT;'),
    (PLUGIN, 'no labels in the bank',
     '\t\t\treturn ItemSlot.IN_INVENTORY | ItemSlot.IN_BANK;',
     '\t\t\treturn ItemSlot.IN_INVENTORY;'),
    (PLUGIN, 'the label drawn at the top of the slot, over the stack number',
     '\t\t\tg.text(item.x() - 1, item.y() + item.height() - 1, text,',
     '\t\t\tg.text(item.x() - 1, item.y() + 10, text,'),
    (PLUGIN, 'the colour setting ignored',
     'PluginConfig.parseColour(ItemIdentificationPlugin.this.textColor));',
     '0xFFFFFF);'),

    # ---- THE TABLE.
    (GENERATOR, 'notes left unlabelled',
     '            for obj in [ids[name]] + sorted(notes.get(name, [])):',
     '            for obj in [ids[name]]:'),
    (GENERATOR, "this game's own names for RuneLite's items ignored",
     '    if runelite_name in rl.ALIASES:',
     '    if False:'),

    # ---- THE API UNDER IT.
    (CLIENT, "the client's item loop never calls the overlays",
     '\t\t\t\t\t\t\t\t\t\tif (!lifted && this.plugins != null && this.plugins.hasItemOverlays()) {\n',
     '\t\t\t\t\t\t\t\t\t\tif (false) {\n'),
    (MANAGER, 'an overlay drawn on every grid, whatever it asked for',
     '\t\t\t\t\tif ((overlay.shownOn() & item.where) == 0) {',
     '\t\t\t\t\tif (false) {'),
    (MANAGER, 'a setting changed from the sidebar not repainting the inventory',
     '\t\t\tthis.itemSettingsMayHaveChanged(); // Item identification, charges and tags\n',
     ''),
    (BASE, 'the labels left in the cached sidebar when the plugin stops',
     "\t\t// the marks are part of the cached sidebar's picture, so it is painted once more without them\n\t\tif (this.ctx != null) {\n\t\t\tthis.ctx.requestSidebarRedraw();\n\t\t}\n",
     ''),
    (SLOT, 'the bank taken for the bag',
     '\t\tif (componentId == BANK) {\n\t\t\treturn IN_BANK;',
     '\t\tif (componentId == BANK) {\n\t\t\treturn IN_INVENTORY;'),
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
    _work, inside = workspace('itemidentification')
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
