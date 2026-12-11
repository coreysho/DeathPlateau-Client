#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_shootingstarstest.py.

Breaks the Shooting Stars plugin one plausible way at a time and checks run_shootingstarstest
notices - and notices by NAMING a check, not by crashing.

EVERY ONE OF THESE LEAVES A PLUGIN THAT DRAWS AND READS. A feed decoded one bit along shows a
star at the wrong mine at the wrong size; a notice that fires on the login 0 tells everyone a
star landed whenever they log in; a route walking the wrong way, or to a fairy ring that dials
nowhere, sends a player across the map. None of them throws.

    python3 tools/clienttests/mutate_shootingstars.py [filter]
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
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
PLUGIN = os.path.join(BUILTIN, 'ShootingStarsPlugin.java')
DATA = os.path.join(BUILTIN, 'ShootingStarsData.java')
SITES = os.path.join(BUILTIN, 'ShootingStarSites.java')
ICONS = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/ui/Icons.java')
RUNNER = os.path.join(HERE, 'run_shootingstarstest.py')

MUTS = [
    # ---- THE FEED. The content packs it; a field read one bit along is a different star.
    (PLUGIN, 'the site read with one bit of the size in it, so a star lands at the wrong mine',
     '\t\treturn new Star(value & 31, value >> 5 & 15,',
     '\t\treturn new Star(value & 63, value >> 5 & 15,'),
    (PLUGIN, 'the size read one bit early, so a size 7 star reads as something else',
     '\t\treturn new Star(value & 31, value >> 5 & 15,',
     '\t\treturn new Star(value & 31, value >> 4 & 15,'),
    (PLUGIN, 'the sprite bit read from the per cent, so a half-mined layer looks like a sprite',
     '(value >> 16 & 1) == 1',
     '(value >> 15 & 1) == 1'),
    (PLUGIN, 'the feed read from the varp beside it',
     '\tstatic final int VARP_FEED = 3000;',
     '\tstatic final int VARP_FEED = 3001;'),

    # ---- WHAT A SIZE NEEDS.
    (PLUGIN, 'nine Mining a size rather than ten, so a level 63 miner is told a size 7 is theirs',
     '\t\treturn size * 10;',
     '\t\treturn size * 9;'),
    (PLUGIN, 'the box green one level short',
     'mining >= levelFor(star.size) ? CAN_MINE : CANNOT_MINE',
     'mining + 1 >= levelFor(star.size) ? CAN_MINE : CANNOT_MINE'),
    (PLUGIN, 'a layer counted as ten minutes, not seven',
     '\tstatic final int LAYER_MINUTES = 7;',
     '\tstatic final int LAYER_MINUTES = 10;'),

    # ---- THE NOTICE.
    (PLUGIN, 'the login 0 counted as a quiet sky, so every login announces the star',
     '\t\tif (!this.notifyLanding || beforeValue <= 0 || !now.down()) {',
     '\t\tif (!this.notifyLanding || beforeValue < 0 || !now.down()) {'),
    (PLUGIN, 'a shrinking star announced as a new one, every seven minutes',
     '\t\tif (before.down() && before.site == now.site) {',
     '\t\tif (false && before.site == now.site) {'),
    (PLUGIN, 'the notice given to a miner one level short',
     '\t\tif (now.size < minSize(this.notifyMinSize) || mining < levelFor(now.size)) {',
     '\t\tif (now.size < minSize(this.notifyMinSize) || mining + 1 < levelFor(now.size)) {'),
    (PLUGIN, 'the smallest-size setting ignored',
     '\t\tif (now.size < minSize(this.notifyMinSize) || mining < levelFor(now.size)) {',
     '\t\tif (mining < levelFor(now.size)) {'),

    # ---- THE MAP AND THE PAGE.
    (PLUGIN, 'the star marked at the next site along',
     '\t\tint[] tile = ShootingStarSites.TILE[id];',
     '\t\tint[] tile = ShootingStarSites.TILE[(id + 1) % ShootingStarSites.count()];'),
    (PLUGIN, 'the sprite never marked',
     '\t\tif (id < 0 || id >= ShootingStarSites.count() || !star.down() && !star.sprite) {',
     '\t\tif (id < 0 || id >= ShootingStarSites.count() || !star.down()) {'),
    (PLUGIN, 'the routes shown for the wrong site',
     '\t\tString[] routes = ShootingStarsData.routes(id);',
     '\t\tString[] routes = ShootingStarsData.routes(id + 1);'),

    # ---- THE ROUTES, which are the hand-written half.
    (DATA, 'a fairy ring code that dials nowhere',
     '"Fairy ring CKR, then walk north-east"',
     '"Fairy ring CKP, then walk north-east"'),
    (DATA, 'a walk pointed the wrong way',
     '"Fairy ring AKQ, then walk north-east"',
     '"Fairy ring AKQ, then walk south-west"'),
    (DATA, 'a teleport this game does not have',
     '"Varrock Teleport, then walk south-east", "Digsite pendant, then walk west"',
     '"Grand Exchange Teleport, then walk south-east", "Digsite pendant, then walk west"'),
    (DATA, 'a spell that lands far from the star it is offered for',
     '{ "Fairy ring AKQ, then walk north-east", "Necklace of passage to the Eagles\' Eyrie, then walk north" }',
     '{ "Fairy ring AKQ, then walk north-east", "Lumbridge Teleport, then walk north" }'),
    (DATA, 'a kind of travel nothing checks',
     '"Magic carpet from Pollnivneach to Menaphos, then walk north-west"',
     '"Hot air balloon to the desert, then walk north-west"'),
    (DATA, 'a site whose routes are missing, so the table is a row short',
     '\t\t// 19 the clay rocks by Uzer\n',
     '\t\t// 19 the clay rocks by Uzer\n\t\t};\n\tstatic final String[][] UNUSED = {\n'),

    # ---- ITS ICON.
    (ICONS, 'the star missing from the known set, so the page wears the plain list icon',
     ', "marker", "calc", "star" };',
     ', "marker", "calc" };'),

    # ---- THE SITES, which are generated.
    (SITES, 'a site renamed, as when the table falls behind the content',
     '\t\t"the south-east Varrock mine",',
     '\t\t"the Varrock mine",'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in (PLUGIN, DATA, SITES, ICONS):
        orig[path] = read_source(path)
    _work, inside = workspace('stars')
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
                               timeout=900)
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
