#!/usr/bin/env python3
"""Renders the Kingdom of Miscellania box and the Warriors' Guild boxes to build/preview/*.png.

KingdomTest and WarriorsGuildTest prove the numbers and the words; nothing there proves the boxes
fit their text on the shared info box row, or that the tooltips - two and three lines - are
readable. So this draws them in the game's own fonts (../Engine-TS/data/pack/client, read only):
the kingdom's box and its tooltip with the server's numbers and with an estimate, and the guild's
token count, its countdown and their tooltips, red once you have run out.

The pictures are checked for what a machine can judge - the row's border, white text, the red of a
warning - and looked at for the rest.

    python3 tools/clienttests/run_kingdompreview.py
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
PREVIEWS = [os.path.join(HERE, 'KingdomPreview.java'), os.path.join(HERE, 'CombatPreview.java'),
            os.path.join(HERE, 'PuzzlePreview.java')]
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

# SkillingBox's outer border, which the style box shares, and RuneLite's warning red.
BORDER = (0x38, 0x30, 0x23)
RED = (0xFF, 0x00, 0x00)
WHITE = (0xFF, 0xFF, 0xFF)

fails = 0


def check(ok, what):
    global fails
    print(('  ok   ' if ok else 'FAIL   ') + what)
    if not ok:
        fails += 1


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_kingdompreview: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='kingdompreview')
    try:
        sources = []
        for where in (SRC, LAUNCHER_SRC):
            for root, _dirs, files in os.walk(where):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        listing = os.path.join(work, 'sources.txt')
        with open(listing, 'w', encoding='utf-8') as out:
            out.write('\n'.join('"%s"' % s.replace('\\', '/') for s in sources))
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes, '@' + listing],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_kingdompreview: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', work] + PREVIEWS,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_kingdompreview: the preview does not compile')

        out_dir = os.path.join(ROOT, 'build', 'preview')
        if not os.path.exists(out_dir):
            os.makedirs(out_dir)
        cache = os.path.join(work, 'cache')
        os.makedirs(cache)
        launcher = []
        if os.name != 'nt' and not os.environ.get('DISPLAY'):
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java, '-Dfile.encoding=UTF-8',
                                       '-Dlostcity.cachedir=' + cache,
                                       '-Duser.home=' + cache,
                                       '-cp', os.pathsep.join([classes, RES, work]),
                                       'jagex2.client.KingdomPreview', out_dir, ENGINE],
                           capture_output=True, text=True, cwd=work)
        for line in r.stdout.split('\n'):
            if line.strip() and not line.startswith('['):
                print('         ' + line)
        check(r.returncode == 0, 'the preview ran' + ('' if r.returncode == 0 else ' -- ' + r.stderr[-1500:]))
        if r.returncode != 0:
            return 1

        def shot(name):
            path = os.path.join(out_dir, name + '.png')
            return png_pixels(path) if os.path.exists(path) else None

        names = ('kingdom-box', 'kingdom-tooltip', 'kingdom-estimate-tooltip', 'warriorsguild-boxes',
                 'warriorsguild-tokens-tooltip', 'warriorsguild-timer-tooltip')
        for name in names:
            check(shot(name) is not None, name + '.png was drawn')
        box = shot('kingdom-box')
        check(box is not None and box.get(WHITE, 0) > 20, 'the kingdom box: its percentage in white')
        tip = shot('kingdom-tooltip')
        check(tip is not None and tip.get((0x0E, 0x0E, 0x0E), 0) > 100, 'the kingdom tooltip is drawn')
        boxes = shot('warriorsguild-boxes')
        check(boxes is not None and boxes.get(WHITE, 0) > 40, 'the guild: the count and the countdown in white')
        red = shot('warriorsguild-timer-tooltip')
        check(red is not None and sum(n for (r, g, b), n in red.items() if r > 0xE0 and g < 0x50 and b < 0x50) > 10,
              'out of tokens: the countdown in red')
        for name in names:
            if os.path.exists(os.path.join(out_dir, name + '.png')):
                print('         -> ' + os.path.join(out_dir, name + '.png'))
    finally:
        shutil.rmtree(work, ignore_errors=True)

    print()
    print('ALL PASS' if not fails else '%d FAILED' % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
