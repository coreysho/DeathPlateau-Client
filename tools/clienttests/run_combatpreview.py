#!/usr/bin/env python3
"""Renders the Attack Styles box, the Ammo box and the real combat tab to build/preview/*.png.

A STYLE BOX IS ONLY USEFUL IF IT CAN BE READ AT A GLANCE, and "Remove warned styles" is only
right if the tab it leaves behind still reads as a combat tab. AttackStylesTest and AmmoTest prove
the words and the counts; nothing there proves the box fits its words, sits where RuneLite's does,
turns red, or that the tab with two styles taken off is the tab a player expects. So this draws
them: the box white and warned, a long style name, the Ammo box and its tooltip on the shared row,
and the scimitar's tab from the game's own cache (../Engine-TS/data/pack/client, read only)
before and after the warned styles and Auto Retaliate come off.

The pictures are checked for what a machine can judge - the box's border and the warning red are
there, the removed tab has fewer of the tab's pixels than the whole one - and looked at for the rest.

    python3 tools/clienttests/run_combatpreview.py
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
PREVIEWS = [os.path.join(HERE, 'CombatPreview.java'), os.path.join(HERE, 'PuzzlePreview.java')]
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
        raise SystemExit('run_combatpreview: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='combatpreview')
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
            raise SystemExit('run_combatpreview: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', work] + PREVIEWS,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_combatpreview: the preview does not compile')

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
                                       'jagex2.client.CombatPreview', out_dir, ENGINE],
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

        box = shot('attackstyles-box')
        check(box is not None and box.get(BORDER, 0) > 100 and box.get(WHITE, 0) > 30 and box.get(RED, 0) == 0,
              'the box: its border, white words, no red')
        warned = shot('attackstyles-warned')
        check(warned is not None and warned.get(RED, 0) > 30, 'warned: the words in red')
        tip = shot('ammo-tooltip')
        check(tip is not None and tip.get((0x0E, 0x0E, 0x0E), 0) > 100, 'the ammo box and its tooltip are drawn')
        whole = shot('attackstyles-tab')
        removed = shot('attackstyles-tab-removed')
        if whole is None:
            print('  skip no cache beside this repo, so the real combat tab was not drawn')
        else:
            same = sum(min(whole.get(k, 0), removed.get(k, 0)) for k in whole) if removed else 0
            check(removed is not None and same < sum(whole.values()) - 2000,
                  'the tab with warned styles removed differs from the whole tab (%d of %d pixels alike)'
                  % (same, sum(whole.values())))
        for name in ('attackstyles-box', 'attackstyles-warned', 'attackstyles-long', 'ammo-tooltip',
                     'attackstyles-tab', 'attackstyles-tab-removed', 'attackstyles-staff-removed'):
            if os.path.exists(os.path.join(out_dir, name + '.png')):
                print('         -> ' + os.path.join(out_dir, name + '.png'))
    finally:
        shutil.rmtree(work, ignore_errors=True)

    print()
    print('ALL PASS' if not fails else '%d FAILED' % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
