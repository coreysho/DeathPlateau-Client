#!/usr/bin/env python3
"""Renders Opponent information's box and Boosts' info boxes to build/preview/*.png.

A HEALTH BAR IS ONLY USEFUL IF IT CAN BE READ AT A GLANCE, mid-fight. OpponentTest proves the
numbers are right - who the opponent is, what 128/255 of a 500-hitpoint boss comes to, when the
box goes - and nothing there proves the numbers fit on the bar, that the bar reads green over red,
or that the Boosts boxes carry the stat's own icon with a level that can be read over it. So this
draws them in the game's own fonts and icons (../Engine-TS/data/pack/client, read only): a goblin
fight set up as the client holds one and run through a real game tick, the box with the cursor on
it, a column of the harder cases, and Boosts as info boxes beside its panel.

The pictures are checked for what a machine can judge - the box's border, the bar's green and red,
the boost colours on the row - and looked at for the rest.

    python3 tools/clienttests/run_opponentpreview.py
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
PREVIEWS = [os.path.join(HERE, 'OpponentPreview.java'), os.path.join(HERE, 'CombatPreview.java'),
            os.path.join(HERE, 'PuzzlePreview.java')]
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

# SkillingBox's outer border, which the opponent box shares, and Boosts' default colours.
BORDER = (0x38, 0x30, 0x23)
BOOSTED = (0x44, 0xDD, 0x44)
DRAINED = (0xFF, 0x44, 0x44)
# The Boosts panel's grey border (OverlayGraphics.panel's, which Boosts draws by hand).
PANEL = (0x5A, 0x5A, 0x5A)

SHOTS = ('opponent-box', 'opponent-hover', 'opponent-cases', 'boosts-infoboxes', 'boosts-infobox-hover',
         'boosts-infoboxes-only')

fails = 0


def check(ok, what):
    global fails
    print(('  ok   ' if ok else 'FAIL   ') + what)
    if not ok:
        fails += 1


def greenish(pixels):
    """Pixels of the bar's green, blended over the scene at RuneLite's alpha."""
    return sum(n for (r, g, b), n in pixels.items() if g > 100 and r < 40 and 30 < b < 90)


def reddish(pixels):
    """Pixels of the bar's dark red."""
    return sum(n for (r, g, b), n in pixels.items() if 80 < r < 130 and g < 40 and b < 40)


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_opponentpreview: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='opponentpreview')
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
            raise SystemExit('run_opponentpreview: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', work] + PREVIEWS,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_opponentpreview: the preview does not compile')

        if not os.path.isdir(os.path.join(ENGINE, 'data', 'pack', 'client')):
            print('  SKIP  no packed cache at %s, so there are no fonts or npcs to draw with' % ENGINE)
            return 2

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
                                       'jagex2.client.OpponentPreview', out_dir, ENGINE],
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

        box = shot('opponent-box')
        check(box is not None and box.get(BORDER, 0) > 100, 'the goblin fight drew the box, from a real game tick')
        check(box is not None and greenish(box) > 200 and reddish(box) > 100,
              '...with a bar in green and red (%d green, %d red)' % (greenish(box or {}), reddish(box or {})))
        hover = shot('opponent-hover')
        check(hover is not None and box is not None and sum(hover.values()) == sum(box.values())
              and hover.get(BORDER, 0) > box.get(BORDER, 0),
              'hovering adds the line naming whom it is fighting, so the box grows')
        cases = shot('opponent-cases')
        check(cases is not None and cases.get(BORDER, 0) > 800, 'the column of cases drew a box each')
        boosts = shot('boosts-infoboxes')
        check(boosts is not None and boosts.get(BOOSTED, 0) > 20 and boosts.get(DRAINED, 0) > 20,
              'Boosts drew its stats in the boosted and drained colours')
        alone = shot('boosts-infoboxes-only')
        check(boosts is not None and alone is not None and boosts.get(PANEL, 0) > 100 and alone.get(PANEL, 0) == 0
              and alone.get(BOOSTED, 0) > 10,
              'set to info boxes alone, the boxes stay and the panel goes')
        for name in SHOTS:
            path = os.path.join(out_dir, name + '.png')
            if os.path.exists(path):
                print('         -> ' + path)
    finally:
        shutil.rmtree(work, ignore_errors=True)

    print()
    print('ALL PASS' if not fails else '%d FAILED' % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
