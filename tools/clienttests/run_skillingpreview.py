#!/usr/bin/env python3
"""Renders the Woodcutting, Fishing, Mining and Cooking boxes and the respawn pie to
build/preview/skilling-*.png.

SkillingTest already shows each box says the right words in the right colours; it cannot show
whether a player can READ them - whether the numbers sit in their column, whether a long rate
pushes the box wider than it should, whether a quarter pie looks like a quarter. So this draws them,
through the shipped plugins and the real OverlayGraphics, and checks the one thing a machine can
judge: that the colours each picture is about were actually drawn. The rest is for looking at.

    python3 tools/clienttests/run_skillingpreview.py
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from run_puzzlepreview import png_pixels  # noqa: E402  (after the sys.path line, necessarily)

ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')
PREVIEW = os.path.join(HERE, 'SkillingPreview.java')

GREEN = (0x00, 0xFF, 0x00)
RED = (0xFF, 0x00, 0x00)
WHITE = (0xFF, 0xFF, 0xFF)
RING = (0xFF, 0xA5, 0x00)

# Which picture should show which colour, and why.
SHOTS = [
    ('skilling-woodcutting', [(GREEN, 'the green Woodcutting title'), (WHITE, 'its rows')]),
    ('skilling-fishing', [(RED, 'the red NOT fishing title'), (WHITE, 'its rows')]),
    ('skilling-mining', [(GREEN, 'the green Mining title'), (WHITE, 'its rows')]),
    ('skilling-cooking', [(GREEN, 'the green Cooking title'), (WHITE, 'its rows and the wine box')]),
    ('skilling-pies', [(RING, 'the orange rings')]),
]

fails = 0


def check(ok, what):
    global fails
    print(('  ok   ' if ok else 'FAIL   ') + what)
    if not ok:
        fails += 1


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_skillingpreview: needs javac and java on PATH')
    work = tempfile.mkdtemp(prefix='skillingpreview')
    try:
        sources = []
        for where in (SRC, LAUNCHER_SRC):
            for root, _dirs, files in os.walk(where):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        argfile = os.path.join(work, 'sources.txt')
        with open(argfile, 'w', encoding='utf-8') as f:
            for s in sources:
                f.write('"' + s.replace(os.sep, '/') + '"' + chr(10))
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes, '@' + argfile],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_skillingpreview: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', classes,
                            PREVIEW], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_skillingpreview: the preview does not compile')

        out_dir = os.path.join(ROOT, 'build', 'preview')
        os.makedirs(out_dir, exist_ok=True)
        cache = os.path.join(work, 'cache')
        home = os.path.join(work, 'home')
        os.makedirs(cache)
        os.makedirs(home)
        launcher = []
        if not os.environ.get('DISPLAY') and sys.platform != 'win32':
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java, '-Dlostcity.cachedir=' + cache, '-Duser.home=' + home,
                                       '-cp', classes, 'jagex2.client.plugin.builtin.SkillingPreview',
                                       out_dir], capture_output=True, text=True, cwd=work)
        check(r.returncode == 0, 'the preview ran' + ('' if r.returncode == 0 else ' -- ' + r.stderr[-600:]))
        for name, wants in SHOTS:
            png = os.path.join(out_dir, name + '.png')
            if not os.path.exists(png):
                check(False, name + ' was written')
                continue
            pixels = png_pixels(png)
            for colour, what in wants:
                n = pixels.get(colour, 0)
                check(n > 10, '%s shows %s (%d pixels)' % (name, what, n))
            print('         -> ' + png)
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print()
    print('ALL PASS' if not fails else '%d FAILED' % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
