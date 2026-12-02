#!/usr/bin/env python3
"""The loop the Markers round's four mutation suites share: mutate_groundmarkers.py,
mutate_objectmarkers.py, mutate_playerindicators.py and mutate_entityhider.py each hold a MUTS
table and call run() with it.

Each entry breaks one thing in a copy of the repository (mutate_guard.workspace - the working tree
is never written), runs the suite, and reports WHICH check caught it. A mutation the suite passes
is a survivor; one it only crashes on is counted too, because a crash is not a catch.
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
PLUGIN_API = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin')
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client/Client.java')


def run(name, muts, runner):
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for mut in muts:
        if mut[0] not in orig:
            orig[mut[0]] = read_source(mut[0])
    _work, inside = workspace(name)
    chosen = [m for m in muts if not only or only in m[1]]
    print('running %d of %d mutations' % (len(chosen), len(muts)))
    bad = loose = 0
    for path, why, find, repl in chosen:
        n = orig[path].count(find)
        if n != 1:
            print('  SKIP (pattern %s) %s' % ('not found' if n == 0 else 'matches %d times' % n, why))
            bad += 1
            continue
        try:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path].replace(find, repl))
            r = subprocess.run([sys.executable, inside(runner)], capture_output=True, text=True, timeout=900)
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
            print('  %-5s %-76s %s' % ('red', why, 'caught, but by a non-zero exit with no check named - a crash is not a catch'))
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
    sys.exit('markers_mutate.py is imported by the mutate_*.py scripts, not run itself')
