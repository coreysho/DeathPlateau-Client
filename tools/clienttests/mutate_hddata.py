#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_hddatatest.py (DeathPlateau-Bugs#146).

    python3 tools/clienttests/mutate_hddata.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN - see mutate_guard.workspace.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
MODEL = os.path.join(ROOT, 'src/main/java/jagex2/dash3d/Model.java')
WORLD3D = os.path.join(ROOT, 'src/main/java/jagex2/dash3d/World3D.java')
RUNNER = os.path.join(HERE, 'run_hddatatest.py')

MUTS = [
    (MODEL, 'lighting throwing the unlit colours away again',
     '\t\tthis.faceColourUnlit = this.faceColour;\n', ''),
    (MODEL, 'lighting keeping faceColour, so every interface model is lit again each frame',
     '\t\tthis.faceColour = null;\n\t}\n', '\t}\n'),
    (MODEL, 'an animated frame without them',
     '\t\tthis.faceColourUnlit = arg1.faceColourUnlit;\n', ''),
    (MODEL, 'a loc copy without them',
     '\t\tthis.faceColourUnlit = arg3.faceColourUnlit;\n', ''),
    (MODEL, 'a merge of lit models without them',
     '\t\t\t\tunlit |= var18.faceColourUnlit != null;\n', ''),
    (MODEL, 'a merged part with none taking a colour that is not its own',
     'var12.faceColourUnlit == null ? -1 : var12.faceColourUnlit[var15]', 'var12.faceColourUnlit == null ? 0 : var12.faceColourUnlit[var15]'),
    (WORLD3D, 'the last region\'s ground left in the tables',
     '\t\t\t\tjava.util.Arrays.fill(this.groundUnder[level][x], -1);\n', ''),
]

def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('hddata')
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
            r = subprocess.run([sys.executable, inside(RUNNER)], capture_output=True, text=True)
        finally:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path])
        fired = [l.strip()[5:].strip() for l in r.stdout.split('\n') if l.startswith('FAIL')]
        if r.returncode == 0:
            print('  %-5s %-80s %s' % ('GREEN', why, 'NOT CAUGHT'))
            bad += 1
        elif fired:
            print('  %-5s %-80s %s' % ('red', why, 'caught by: ' + fired[0][:52]))
        else:
            print('  %-5s %-80s %s' % ('red', why,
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
