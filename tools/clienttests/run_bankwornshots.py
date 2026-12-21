#!/usr/bin/env python3
"""The bank's worn items view, from the real client logged in to a LOCAL server. ResizableShots.java's
"bankworn" mode wears a throwaway account's kit from the pack beside the open bank, opens the view
with its button, takes the helm off with Remove and goes back to the items - in the fixed 765x503
frame, then again in a 1280x800 resizable window, where the bank is taller.

Set up exactly as run_resizableshots.py describes (an engine on its own ports, and that engine's
login key's modulus in a file):

    python3 tools/clienttests/run_bankwornshots.py --rsan rsan.txt --out shots/bankworn

It writes <out>/bankworn_fixed_*.png and <out>/bankworn_resizable_*.png (_items, _view, _menu,
_removed, _back) and a log each. It builds nothing: it runs build/libs/rs2client-dev.jar (gradlew
build first), or --jar.
"""
import argparse
import os
import random
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAR = os.path.join(ROOT, 'build/libs/rs2client-dev.jar')

RUNS = (
    ('bankworn', 765, 503, 'bankworn_fixed'),
    ('bankwornresizable', 1280, 800, 'bankworn_resizable'),
)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--rsan', required=True)
    ap.add_argument('--out', required=True)
    ap.add_argument('--jar', help='client jar to drive (default build/libs/rs2client-dev.jar)')
    ap.add_argument('--port', type=int, default=43694)
    ap.add_argument('--webport', type=int, default=8694)
    ap.add_argument('--only', choices=[r[0] for r in RUNS], help='run just this one mode')
    a = ap.parse_args()
    jar = os.path.abspath(a.jar) if a.jar else JAR
    out = os.path.abspath(a.out)
    os.makedirs(out, exist_ok=True)
    rsan = open(a.rsan).read().strip()
    classes = os.path.join(out, 'classes')
    os.makedirs(classes, exist_ok=True)
    r = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-cp', jar, '-d', classes,
                        os.path.join(HERE, 'ResizableShots.java')], capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stdout + r.stderr)
        return 1

    fails = 0
    for mode, w, h, prefix in RUNS:
        if a.only and mode != a.only:
            continue
        user = 'bworn%04d' % random.randint(0, 9999)
        # Its own cache, beside --out rather than in it, so a second run starts with the world filled in.
        home = os.path.join(os.path.dirname(out), 'home_bankworn')
        os.makedirs(home, exist_ok=True)
        print('%s %dx%d as %s' % (mode, w, h, user))
        cmd = ['java', '-Dshots.rsan=' + rsan, '-Dlostcity.host=127.0.0.1', '-Dlostcity.port=%d' % a.port,
               '-Dlostcity.webport=%d' % a.webport, '-Duser.home=' + home,
               '-cp', jar + os.pathsep + classes, 'ResizableShots', out, mode, str(w), str(h), user, prefix]
        p = subprocess.run(cmd, capture_output=True, text=True, cwd=out)
        for line in p.stdout.split('\n'):
            if line.startswith(('ok', 'FAIL', 'shot', '  ')):
                print('   ' + line)
            if line.startswith('FAIL'):
                fails += 1
        if p.returncode != 0:
            print(p.stdout[-3000:] + p.stderr[-3000:])
            fails = max(fails, 1)
    print('')
    print('ALL PASS' if not fails else '%d FAILED' % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
