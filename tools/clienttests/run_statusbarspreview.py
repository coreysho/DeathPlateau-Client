#!/usr/bin/env python3
"""Renders the Status bars beside the inventory to build/preview/, in the game's fonts and icons.

A BAR IS ONLY USEFUL IF IT CAN BE READ. StatusBarsTest proves the fills and colours pixel by pixel;
it says nothing about whether a 13-pixel bar beside a 377 bag reads at a glance, whether a
shrunk heart is still a heart, or whether "100" fits. So this draws three states with the real
overlay, the game's own fonts and skill icons (from ../Engine-TS/data/pack/client when it is
there), checks what a machine can judge - that each bar was drawn, in its colours - and leaves
the rest to be looked at: build/preview/statusbars-preview.png has all three, doubled.

    python3 tools/clienttests/run_statusbarspreview.py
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
PREVIEWS = [os.path.join(HERE, 'PricesPreview.java'), os.path.join(HERE, 'StatusBarsPreview.java')]
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

fails = 0


def check(ok, what):
    global fails
    print(('  ok   ' if ok else 'FAIL   ') + what)
    if not ok:
        fails += 1


def blend(under, colour, alpha):
    """Pix2D.fillRectTrans, for one pixel."""
    inv = 256 - alpha
    return tuple((c * alpha + u * inv) >> 8 for c, u in zip(colour, under))


def near(pixels, rgb, tolerance=40):
    """How many pixels are within a few levels of rgb - the stone under the bars is not one colour."""
    return sum(n for p, n in pixels.items() if all(abs(a - b) <= tolerance for a, b in zip(p, rgb)))


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_statusbarspreview: needs javac and java on PATH')
    work = tempfile.mkdtemp(prefix='statusbarspreview')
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
            raise SystemExit('run_statusbarspreview: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', work] + PREVIEWS,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_statusbarspreview: the preview does not compile')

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
                                       'jagex2.client.StatusBarsPreview', out_dir, ENGINE],
                           capture_output=True, text=True, cwd=work)
        for line in r.stdout.split('\n'):
            if line.strip() and '[PLUGIN]' not in line and '[CHAT]' not in line:
                print('         ' + line)
        check(r.returncode == 0, 'the previews rendered' + ('' if r.returncode == 0 else ' -- ' + r.stderr[-600:]))
        if r.returncode != 0:
            return 1

        names = ('statusbars-shark', 'statusbars-poison', 'statusbars-run-spec', 'statusbars-preview')
        shots = {name: os.path.join(out_dir, name + '.png') for name in names}
        for name, png in shots.items():
            check(os.path.exists(png), '%s.png written' % name)

        # Colours as they land on the inventory's stone, roughly: each fill over the black
        # background over a mid-brown, within a tolerance for the stone's texture.
        stone = (0x3E, 0x35, 0x29)
        bg = blend(stone, (0, 0, 0), 150)
        red = blend(bg, (0xE1, 0x23, 0x00), 125)
        orange = blend(bg, (0xFF, 0x70, 0x06), 150)
        cyan = blend(bg, (0x32, 0xC8, 0xC8), 175)
        green = blend(bg, (0x00, 0x91, 0x00), 150)
        pale = blend(bg, (0xD8, 0xFF, 0x8B), 150)
        bright = blend(bg, (0x39, 0xFF, 0xBA), 225)
        yellow = blend(bg, (0xC7, 0xAE, 0x00), 220)
        spec = blend(bg, (0x03, 0x99, 0x00), 195)
        shark = png_pixels(shots['statusbars-shark'])
        check(near(shark, red) > 600, 'hitpoints in red (%d pixels)' % near(shark, red))
        check(near(shark, orange) > 200, '...with the shark\'s heal on top in orange (%d)' % near(shark, orange))
        check(near(shark, cyan) > 900, 'prayer in cyan (%d)' % near(shark, cyan))
        poison = png_pixels(shots['statusbars-poison'])
        check(near(poison, green) > 900, 'poisoned, the hitpoints bar is green (%d)' % near(poison, green))
        check(near(poison, pale, 25) > 20, '...the shark\'s overheal pale green at the top (%d)' % near(poison, pale, 25))
        check(near(poison, bright) > 900, '...and the prayer bar brighter with a prayer on (%d)' % near(poison, bright))
        runspec = png_pixels(shots['statusbars-run-spec'])
        check(near(runspec, yellow) > 600, 'run energy in yellow (%d)' % near(runspec, yellow))
        check(near(runspec, spec) > 1500, 'special attack in green, full (%d)' % near(runspec, spec))
        for png in shots.values():
            print('         -> ' + png)
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print()
    print('ALL PASS' if not fails else '%d FAILED' % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
