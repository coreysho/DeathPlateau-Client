#!/usr/bin/env python3
"""The mutation loop the Areas round's four suites share: Barrows, God Wars, Random events, house.

Each mutate_<name>.py lists its mutations - (file, why, find, replace) - and hands them here with
the suite that must catch them. Every mutation is written into a throwaway copy of the repository
(mutate_guard.workspace), the suite is run against the copy, and the mutation counts as caught only
when a check is NAMED as failing: a crash is not a catch.

The generator mutations are caught by the suites' --check against the content, so this needs the
content repo: beside this one, or named by DP_CONTENT.
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
CONTEXT = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/PluginContext.java')
GENERATOR = os.path.join(ROOT, 'tools/areas/make_areas.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')


def builtin(name):
    return os.path.join(BUILTIN, name)


def main(name, runner, muts):
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isdir(CONTENT):
        print('%s: no content repo at %s - the generator mutations need it' % (name, CONTENT))
        return 2
    orig = {}
    for path, _why, _find, _repl in muts:
        if path not in orig:
            orig[path] = read_source(path)
    _work, inside = workspace(name)
    env = dict(os.environ, DP_CONTENT=CONTENT, DP_ENGINE=ENGINE)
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
            r = subprocess.run([sys.executable, inside(os.path.join(HERE, runner))], capture_output=True,
                               text=True, timeout=900, env=env)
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
