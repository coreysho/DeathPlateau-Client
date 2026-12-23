#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_homeorbtest.py.

Breaks the home button one plausible way at a time and checks run_homeorbtest notices, by naming a
check. Each of these still looks like a home button; what is wrong is where it is, or what a
click on it asks the server for.

    python3 tools/clienttests/mutate_homeorb.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
ORB = os.path.join(ROOT, 'src/main/java/jagex2/client/HomeOrb.java')
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client/Client.java')
RUNNER = os.path.join(HERE, 'run_homeorbtest.py')

MUTS = [
    (ORB, 'place: grown over the edge of the map',
     '\tpublic static final int RADIUS = 11;',
     '\tpublic static final int RADIUS = 14;'),
    (ORB, 'place: put on top of the world map button',
     '\tpublic static final int CENTRE_Y = 18;',
     '\tpublic static final int CENTRE_Y = 142;'),
    (ORB, 'place: the click area made square, which takes the corner of the map',
     '\t\treturn dx * dx + dy * dy <= RADIUS * RADIUS;',
     '\t\treturn Math.abs(dx) <= RADIUS && Math.abs(dy) <= RADIUS;'),
    (ORB, 'place: drawn a pixel off where its click is',
     '\t\t\tPix2D.hline(CENTRE_X - half, colour, CENTRE_Y + dy, half * 2 + 1);',
     '\t\t\tPix2D.hline(CENTRE_X - half, colour, CENTRE_Y + dy + 1, half * 2 + 1);'),
    (ORB, 'click: a different command from the typed one',
     'COMMAND = "home";',
     'COMMAND = "sz";'),
    (CLIENT, 'click: not taken, so it walks you as well',
     '\t\t\tsuper.mouseClickButton = 0;\n\t\t\tDevLog.log("ACTION", "home button");',
     '\t\t\tDevLog.log("ACTION", "home button");'),
    (CLIENT, 'click: a right-click goes home too',
     'if (super.mouseClickButton == 1 && this.overHomeOrb(super.mouseClickX, super.mouseClickY)) {',
     'if (super.mouseClickButton != 0 && this.overHomeOrb(super.mouseClickX, super.mouseClickY)) {'),
    (CLIENT, 'click: the command sent a byte short',
     '\t\tthis.out.p1(line.length() + 1);\n\t\tthis.out.pjstr(line);',
     '\t\tthis.out.p1(line.length());\n\t\tthis.out.pjstr(line);'),
    (CLIENT, 'words: nothing named top-left with the cursor on it',
     '\t\t\tthis.menuAction[this.menuSize] = HOME_ORB_ACTION;\n\t\t\tthis.menuSize++;',
     '\t\t\tthis.menuAction[this.menuSize] = HOME_ORB_ACTION;'),
    (CLIENT, 'words: the hit test measured from the wrong corner',
     '\t\treturn HomeOrb.contains(x - MAP_X, y - 4);',
     '\t\treturn HomeOrb.contains(x - MAP_X, y);'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in (ORB, CLIENT):
        orig[path] = read_source(path)
    _work, inside = workspace('homeorb')
    muts = [m for m in MUTS if not only or only in m[1]]
    print('running %d of %d mutations' % (len(muts), len(MUTS)))
    bad = loose = 0
    for path, why, find, repl in muts:
        n = orig[path].count(find)
        if n != 1:
            print('  SKIP (pattern %s) %s'
                  % ('not found' if n == 0 else 'matches %d times' % n, why))
            bad += 1
            continue
        try:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path].replace(find, repl))
            r = subprocess.run([sys.executable, inside(RUNNER)], capture_output=True, text=True,
                               timeout=900)
        except subprocess.TimeoutExpired:
            print('  %-5s %-76s %s' % ('HUNG', why, 'the suite never finished - not a catch'))
            loose += 1
            continue
        finally:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path])
        fired = [l.strip()[5:].strip() for l in r.stdout.split('\n') if l.startswith('FAIL')]
        if r.returncode == 0:
            print('  %-5s %-76s %s' % ('GREEN', why, 'NOT CAUGHT'))
            bad += 1
        elif fired:
            print('  %-5s %-76s %s' % ('red', why, 'caught by: ' + fired[0][:44]))
        else:
            print('  %-5s %-76s %s' % ('red', why,
                  'caught, but by a non-zero exit with no check named - a crash is not a catch'))
            loose += 1
    print()
    if bad:
        print('%d MUTATIONS SURVIVED OR SKIPPED' % bad)
    elif loose:
        print('every mutation was caught, but %d only by a crash' % loose)
    else:
        print('every mutation was caught, each by a named check')
    return 1 if bad or loose else 0


if __name__ == '__main__':
    sys.exit(main())
