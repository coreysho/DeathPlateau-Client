#!/usr/bin/env python3
"""Renders the Item stats box to build/preview/, under Item prices' box and on its own.

A STATS BOX IS ONLY USEFUL IF IT CAN BE READ. ItemStatsTest proves the numbers; it says nothing
about whether a brew's six lines fit on a 190-pixel sidebar under a price box, flip at the edge
rather than run off it, or go above the price box when the cursor is low. So this draws them with
the real overlays and the game's own fonts (from ../Engine-TS/data/pack/client when it is there),
and checks what a machine can judge - that each box was drawn, in its colours - before they are
looked at for the rest.

    python3 tools/clienttests/run_itemstatspreview.py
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
PREVIEWS = [os.path.join(HERE, 'PricesPreview.java'), os.path.join(HERE, 'ItemStatsPreview.java')]
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

WHITE = (0xFF, 0xFF, 0xFF)
BETTER = (0x33, 0xEE, 0x33)
SOMECAPPED = (0x9C, 0xEE, 0x33)
WORSE = (0xEE, 0x33, 0x33)
HEADING = (0xFF, 0x98, 0x1F)

fails = 0


def check(ok, what):
    global fails
    print(('  ok   ' if ok else 'FAIL   ') + what)
    if not ok:
        fails += 1


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_itemstatspreview: needs javac and java on PATH')
    work = tempfile.mkdtemp(prefix='itemstatspreview')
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
            raise SystemExit('run_itemstatspreview: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', work] + PREVIEWS,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_itemstatspreview: the preview does not compile')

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
                                       'jagex2.client.ItemStatsPreview', out_dir, ENGINE],
                           capture_output=True, text=True, cwd=work)
        for line in r.stdout.split('\n'):
            if line.strip() and '[PLUGIN]' not in line and '[CHAT]' not in line:
                print('         ' + line)
        check(r.returncode == 0, 'the previews rendered' + ('' if r.returncode == 0 else ' -- ' + r.stderr[-600:]))
        if r.returncode != 0:
            return 1

        names = ('itemstats-shark', 'itemstats-brew', 'itemstats-scimitar', 'itemstats-low', 'itemstats-alone')
        shots = {name: os.path.join(out_dir, name + '.png') for name in names}
        for name, png in shots.items():
            check(os.path.exists(png), '%s.png written' % name)
        shark = png_pixels(shots['itemstats-shark'])
        check(shark.get(SOMECAPPED, 0) > 20, 'the shark at 95 hitpoints is in the partly-capped green (%d pixels)' % shark.get(SOMECAPPED, 0))
        check(shark.get(WHITE, 0) > 250, '...under the price box, both in white text (%d)' % shark.get(WHITE, 0))
        brew = png_pixels(shots['itemstats-brew'])
        check(brew.get(BETTER, 0) > 30 and brew.get(WORSE, 0) > 60,
              'the brew\'s boosts in green and drains in red (%d, %d)' % (brew.get(BETTER, 0), brew.get(WORSE, 0)))
        scim = png_pixels(shots['itemstats-scimitar'])
        check(scim.get(HEADING, 0) > 30 and scim.get(WORSE, 0) > 20,
              'the scimitar against the whip: headings in orange, losses in red (%d, %d)' % (scim.get(HEADING, 0), scim.get(WORSE, 0)))
        low = png_pixels(shots['itemstats-low'])
        check(low.get(BETTER, 0) + low.get(SOMECAPPED, 0) > 20, 'low down, the energy potion box is still drawn (%d)'
              % (low.get(BETTER, 0) + low.get(SOMECAPPED, 0)))
        alone = png_pixels(shots['itemstats-alone'])
        check(alone.get(WORSE, 0) > 20 and alone.get(HEADING, 0) > 30,
              'with Item prices off, the two-handed sword\'s box alone (%d red)' % alone.get(WORSE, 0))
        for png in shots.values():
            print('         -> ' + png)
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print()
    print('ALL PASS' if not fails else '%d FAILED' % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
