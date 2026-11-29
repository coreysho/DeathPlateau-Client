#!/usr/bin/env python3
"""Renders the Item prices box, the bank title and a highlighted chat line to build/preview/.

A PRICE BOX IS ONLY USEFUL IF IT CAN BE READ. ItemPricesTest proves the numbers; it says nothing
about whether a three-line box fits on a 190-pixel sidebar, flips at the edge rather than running
off it, or whether the bank's title still fits its window with a value after it. So this draws
them with the real overlay and the game's own fonts (from ../Engine-TS/data/pack/client when it
is there), and checks the one thing a machine can judge - that a box was drawn, in its colours,
inside the picture - before they are looked at for the rest.

    python3 tools/clienttests/run_pricespreview.py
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
RES = os.path.join(ROOT, 'src/main/resources')
PREVIEW = os.path.join(HERE, 'PricesPreview.java')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

WHITE = (0xFF, 0xFF, 0xFF)
RED = (0xFF, 0x00, 0x00)
GREEN = (0x00, 0xFF, 0x00)
TITLE = (0xFF, 0x98, 0x1F)
HIGHLIGHT = (0xC0, 0x00, 0x00)

fails = 0


def check(ok, what):
    global fails
    print(('  ok   ' if ok else 'FAIL   ') + what)
    if not ok:
        fails += 1


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_pricespreview: needs javac and java on PATH')
    work = tempfile.mkdtemp(prefix='pricespreview')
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
            raise SystemExit('run_pricespreview: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', work, PREVIEW],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_pricespreview: the preview does not compile')

        out_dir = os.path.join(ROOT, 'build', 'preview')
        os.makedirs(out_dir, exist_ok=True)
        cache = os.path.join(work, 'cache')
        os.makedirs(cache)
        launcher = []
        if os.name != 'nt' and not os.environ.get('DISPLAY'):
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java, '-Dfile.encoding=UTF-8', '-Dlostcity.cachedir=' + cache,
                                       '-Duser.home=' + cache,
                                       '-cp', os.pathsep.join([classes, RES, work]),
                                       'jagex2.client.PricesPreview', out_dir, ENGINE],
                           capture_output=True, text=True, cwd=work)
        for line in r.stdout.split('\n'):
            if line.strip() and '[PLUGIN]' not in line and '[CHAT]' not in line:
                print('         ' + line)
        check(r.returncode == 0, 'the previews rendered' + ('' if r.returncode == 0 else ' -- ' + r.stderr[-600:]))
        if r.returncode != 0:
            return 1

        shots = {name: os.path.join(out_dir, name + '.png')
                 for name in ('prices-inventory', 'prices-inventory-edge', 'prices-bank', 'chat-highlight')}
        for name, png in shots.items():
            check(os.path.exists(png), '%s.png written' % name)
        inv = png_pixels(shots['prices-inventory'])
        check(inv.get(WHITE, 0) > 150, 'the bag box has its white lines (%d pixels)' % inv.get(WHITE, 0))
        check(inv.get(GREEN, 0) + inv.get(RED, 0) > 20, '...and the profit in green or red')
        edge = png_pixels(shots['prices-inventory-edge'])
        check(edge.get(WHITE, 0) > 150, 'the box at the right edge is drawn too, flipped inside (%d)' % edge.get(WHITE, 0))
        bank = png_pixels(shots['prices-bank'])
        check(bank.get(WHITE, 0) > 150, 'the bank box (%d white pixels)' % bank.get(WHITE, 0))
        check(bank.get(TITLE, 0) > 150, 'the bank title with its value (%d pixels)' % bank.get(TITLE, 0))
        chat = png_pixels(shots['chat-highlight'])
        check(chat.get(HIGHLIGHT, 0) > 80, 'the highlighted chat lines in the highlight (%d pixels)' % chat.get(HIGHLIGHT, 0))
        for png in shots.values():
            print('         -> ' + png)
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print()
    print('ALL PASS' if not fails else '%d FAILED' % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
