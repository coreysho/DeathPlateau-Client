#!/usr/bin/env python3
"""Renders the info box row - Timers' and Boss timers' boxes together - to build/preview/infobox-*.png.

A COUNTDOWN BOX IS ONLY USEFUL IF IT CAN BE READ AT A GLANCE, mid-fight, over whatever the
scene is behind it. TimersTest proves the numbers are right; nothing there proves the numbers
are legible, that two plugins' boxes share one row instead of landing on each other, that a row
wraps rather than running off the viewport, or that the tooltip stays on screen. So this draws
the real row, from boxes the real plugins made out of the server's own messages, over a dark
scene and a light one, and once with the cursor on a box.

The pictures are checked for what a machine can judge - that the boxes are there, in the row's
own colours, and the warning red is used - and looked at for the rest.

    python3 tools/clienttests/run_infoboxpreview.py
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
PREVIEWS = [os.path.join(HERE, 'InfoBoxPreview.java'), os.path.join(HERE, 'PuzzlePreview.java')]

# InfoBoxOverlay's border and the warning red TimersPlugin draws nearly-out text in.
BORDER = (0x0E, 0x0E, 0x0E)
WARNING = (0xFF, 0x30, 0x30)

SHOTS = [
    ('infobox-grass', '3C5A28', ''),     # a dark scene behind it
    ('infobox-sand', 'C8B482', ''),      # a light one, where a shadow alone loses the text
    ('infobox-hover', '3C5A28', 'hover'),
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
        raise SystemExit('run_infoboxpreview: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='infoboxpreview')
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
            raise SystemExit('run_infoboxpreview: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', work] + PREVIEWS,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_infoboxpreview: the preview does not compile')

        out_dir = os.path.join(ROOT, 'build', 'preview')
        if not os.path.exists(out_dir):
            os.makedirs(out_dir)
        cache = os.path.join(work, 'cache')
        os.makedirs(cache)
        launcher = []
        if not os.environ.get('DISPLAY'):
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']

        for name, background, mode in SHOTS:
            png = os.path.join(out_dir, name + '.png')
            r = subprocess.run(launcher + [java,
                                           '-Dlostcity.cachedir=' + cache,
                                           '-Duser.home=' + cache,
                                           '-cp', os.pathsep.join([classes, RES, work]),
                                           'jagex2.client.InfoBoxPreview', png, background, mode],
                               capture_output=True, text=True, cwd=work)
            ok = r.returncode == 0 and os.path.exists(png)
            check(ok, '%s rendered%s' % (name, '' if ok else ' -- ' + (r.stdout + r.stderr)[-600:]))
            if not ok:
                continue
            for line in r.stdout.split('\n'):
                if line.strip():
                    print('         ' + line)
            pixels = png_pixels(png)
            check(pixels.get(BORDER, 0) > 400,
                  '...with the boxes\' borders drawn (%d pixels)' % pixels.get(BORDER, 0))
            check(pixels.get(WARNING, 0) > 6,
                  '...and a nearly-out timer in the warning red (%d pixels)' % pixels.get(WARNING, 0))
            print('         -> ' + png)
    finally:
        shutil.rmtree(work, ignore_errors=True)

    print()
    print('ALL PASS' if not fails else '%d FAILED' % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
