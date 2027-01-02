#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_nestedlayertest.py (a layer inside a scrolling layer).

Each mutation undoes one edge of the clip, or applies it where 377 leaves layers alone, and must be
caught by a named check.

    python3 tools/clienttests/mutate_nestedlayer.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN - see mutate_guard.workspace.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
J = os.path.join(ROOT, 'src/main/java/jagex2')
CLIENT = os.path.join(J, 'client/Client.java')
RUNNER = os.path.join(HERE, 'run_nestedlayertest.py')

MUTS = [
    (CLIENT, 'a nested layer is clipped to its own box alone, as in 377', 'if (this.scrollingLayers == 0) {', 'if (true) {'),
    (CLIENT, 'every nested layer is clipped to its parent', 'if (this.scrollingLayers == 0) {', 'if (this.tooltipDepth == 1) {'),
    (CLIENT, 'the top edge is not held', 'int top = Math.max(arg0, var7);', 'int top = arg0;'),
    (CLIENT, 'the bottom edge is not held', 'int bottom = Math.min(arg2.height + arg0, var9);', 'int bottom = arg2.height + arg0;'),
    (CLIENT, 'the count is never put back', '\t\t\t\t\t\tthis.scrollingLayers--;\n', ''),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('nestedlayer')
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
