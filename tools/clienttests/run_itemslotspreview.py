#!/usr/bin/env python3
"""Renders Item identification, Item charges and Inventory tags on real inventory frames.

A LABEL, A COUNT AND AN OUTLINE ON A 32-PIXEL ITEM ARE ONLY WORTH ANYTHING IF THEY CAN BE READ.
The three suites prove the words and the numbers; they say nothing about whether "TOA" fits under a
herb, whether a charge count is clear of the stack number, or whether an outline reads round a
lobster rather than round its square. So this draws them through the client's own
Client.drawInterface, over the game's own interfaces, fonts and item models - the packed cache in
../Engine-TS/data/pack and the models in ../DeathPlateau-Content - and checks what a machine can
judge before the pictures are looked at:

  items-inventory.png         short names, charges, tags outlined
  items-inventory-medium.png  medium names, potion doses, tags underlined and filled
  items-worn.png              the worn tab: a glory's charges, a tag, a ring of forging's count
  items-bank.png              the bank: labels, and no charges or tags, as RuneLite

Each is written at 3x too, for looking at. Exit code 2 when the cache or the content is missing.

    python3 tools/clienttests/run_itemslotspreview.py
"""
import os
import shutil
import subprocess
import sys
import tempfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from run_puzzlepreview import png_pixels  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')
PREVIEW = [os.path.join(HERE, 'ItemSlotsPreview.java'), os.path.join(HERE, 'WorldMapRender.java')]
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

WHITE = (0xFF, 0xFF, 0xFF)
RED = (0xFF, 0x00, 0x00)       # Group 1, and the very low charge colour
GREEN = (0x00, 0xFF, 0x00)     # Group 2
BLUE = (0x00, 0x00, 0xFF)      # Group 3
YELLOW = (0xFF, 0xFF, 0x00)    # Group 5, and the low charge colour

fails = 0


def check(ok, what):
    global fails
    print(('  ok   ' if ok else 'FAIL   ') + what)
    if not ok:
        fails += 1


def main():
    pack = os.path.join(ENGINE, 'data', 'pack')
    if not os.path.isfile(os.path.join(pack, 'client', 'interface')) or not os.path.isfile(os.path.join(CONTENT, 'pack', 'model.pack')):
        print('run_itemslotspreview: SKIP - needs the packed cache at %s and the content at %s' % (pack, CONTENT))
        return 2
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_itemslotspreview: needs javac and java on PATH')
    work = tempfile.mkdtemp(prefix='itemslotspreview')
    try:
        sources = []
        for where in (SRC, LAUNCHER_SRC):
            for root, _dirs, files in os.walk(where):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes] + sources,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_itemslotspreview: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', work] + PREVIEW,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_itemslotspreview: the preview does not compile')

        out_dir = os.path.join(ROOT, 'build', 'preview')
        os.makedirs(out_dir, exist_ok=True)
        home = os.path.join(work, 'home')
        os.makedirs(home)
        launcher = []
        if os.name != 'nt' and not os.environ.get('DISPLAY'):
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java, '-Xmx1g', '-Dfile.encoding=UTF-8', '-Dlostcity.cachedir=' + home,
                                       '-Duser.home=' + home, '-cp', os.pathsep.join([classes, work]),
                                       'jagex2.client.ItemSlotsPreview', out_dir, pack, CONTENT],
                           capture_output=True, text=True, cwd=work)
        for line in r.stdout.split('\n'):
            if line.strip() and '[PLUGIN]' not in line:
                print('         ' + line)
        check(r.returncode == 0, 'the previews rendered' + ('' if r.returncode == 0 else ' -- ' + r.stderr[-800:]))
        if r.returncode != 0:
            return 1

        names = ('items-inventory', 'items-inventory-medium', 'items-worn', 'items-bank')
        shots = {n: os.path.join(out_dir, n + '.png') for n in names}
        for n, png in shots.items():
            check(os.path.exists(png), '%s.png written' % n)
        inv = png_pixels(shots['items-inventory'])
        check(inv.get(WHITE, 0) > 300, 'the bag: white labels and counts on the items (%d px)' % inv.get(WHITE, 0))
        check(inv.get(RED, 0) > 40, '...the whip outlined in Group 1 red, and a skills necklace(1) in the very low colour (%d)' % inv.get(RED, 0))
        check(inv.get(GREEN, 0) > 150, '...four lobsters outlined in Group 2 green (%d)' % inv.get(GREEN, 0))
        check(inv.get(BLUE, 0) > 30, '...the super attack in Group 3 blue (%d)' % inv.get(BLUE, 0))
        medium = png_pixels(shots['items-inventory-medium'])
        check(medium.get(WHITE, 0) > inv.get(WHITE, 0), 'medium names are longer than short ones (%d white px)' % medium.get(WHITE, 0))
        check(medium.get(GREEN, 0) >= 4 * 33, 'the lobsters underlined, a full line under each (%d)' % medium.get(GREEN, 0))
        worn = png_pixels(shots['items-worn'])
        check(worn.get(YELLOW, 0) > 30 and worn.get(WHITE, 0) > 10, 'the worn tab: the glory tagged and counted (%d yellow, %d white)'
              % (worn.get(YELLOW, 0), worn.get(WHITE, 0)))
        bank = png_pixels(shots['items-bank'])
        check(bank.get(WHITE, 0) > 80, 'the bank: labels on the items (%d white px)' % bank.get(WHITE, 0))
        for png in shots.values():
            print('         -> ' + png.replace('.png', '-3x.png'))
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print()
    print('ALL PASS' if not fails else '%d FAILED' % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
