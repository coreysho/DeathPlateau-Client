#!/usr/bin/env python3
"""Renders the keys round to build/preview/*.png: Combat Level and Key Remapping.

CombatLevelTest and KeyRemappingTest prove the numbers and the keys; nothing there proves the
decimal fits on the combat tab, that the next-level box is readable and stays inside the side
panel, that the attack range sits under the Wilderness level and not over it, or that "Press Enter
to Chat..." reads on the chatbox. So this draws them with the client's own drawInterface over the
cache's own interfaces and fonts (../Engine-TS/data/pack/client, read only).

The pictures are checked for what a machine can judge - the decimal's orange, the box's white,
the range's yellow, the input line's blue - and looked at for the rest.

    python3 tools/clienttests/run_keyspreview.py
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
PREVIEWS = [os.path.join(HERE, 'KeysPreview.java'), os.path.join(HERE, 'CombatPreview.java'),
            os.path.join(HERE, 'PuzzlePreview.java')]
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

WHITE = (0xFF, 0xFF, 0xFF)
ORANGE = (0xFF, 0x98, 0x1F)
YELLOW = (0xFF, 0xFF, 0x00)
BLUE = (0x00, 0x00, 0xFF)

fails = 0


def check(ok, what):
    global fails
    print(('  ok   ' if ok else 'FAIL   ') + what)
    if not ok:
        fails += 1


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_keyspreview: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='keyspreview')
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
            raise SystemExit('run_keyspreview: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', work] + PREVIEWS,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_keyspreview: the preview does not compile')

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
                                       'jagex2.client.KeysPreview', out_dir, ENGINE],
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

        names = ('combatlevel-tab', 'combatlevel-tab-hover', 'combatlevel-summary-hover', 'combatlevel-wilderness',
                 'combatlevel-wilderness-56', 'keyremapping-chat-locked', 'keyremapping-chat-typing')
        for name in names:
            check(shot(name) is not None, name + '.png was drawn')
        tab = shot('combatlevel-tab') or {}
        hover = shot('combatlevel-tab-hover') or {}
        check(tab.get(ORANGE, 0) > 50, 'the combat tab: "Combat Lvl: 76.25" in the tab orange')
        check(hover.get(WHITE, 0) > 80 and hover.get(ORANGE, 0) > tab.get(ORANGE, 0),
              'hovered: the next-level box, its lines in white and its header in orange')
        summary = shot('combatlevel-summary-hover') or {}
        check(summary.get(WHITE, 0) > 80, 'the Character Summary hovered: the box too')
        for name in ('combatlevel-wilderness', 'combatlevel-wilderness-56'):
            check((shot(name) or {}).get(YELLOW, 0) > 80, name + ': the level and the range in yellow')
        check((shot('keyremapping-chat-locked') or {}).get(BLUE, 0) > 60,
              'locked: "Press Enter to Chat..." in the input line blue')
        check((shot('keyremapping-chat-typing') or {}).get(BLUE, 0) > 60, 'typing: the words and the * cursor in blue')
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
