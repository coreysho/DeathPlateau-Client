#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_filestreamtest.py (DeathPlateau-Bugs#141).

    python3 tools/clienttests/mutate_filestream.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN - see mutate_guard.workspace.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
FILESTREAM = os.path.join(ROOT, 'src/main/java/jagex2/io/FileStream.java')
SIGNLINK = os.path.join(ROOT, 'src/main/java/sign/signlink.java')
RUNNER = os.path.join(HERE, 'run_filestreamtest.py')

CAP = 'public static final int MAX_SEEK = (int) Math.min(Integer.MAX_VALUE, signlink.CACHE_LIMIT * 2L);'
GUARD = '\t\tif (arg1 < 0 || arg1 > MAX_SEEK) {'

MUTS = [
    # THE BUG ITSELF: the 2006 client's 60MB cap, under a cache signlink keeps to 512MB.
    (FILESTREAM, 'the seek cap back at 60MB',
     '\t\tif (arg1 < 0 || arg1 > MAX_SEEK) {\n\t\t\tSystem.out.println("Badseek - pos:" + arg1 + " len:" + arg2.length());\n\t\t\targ1 = MAX_SEEK;',
     '\t\tif (arg1 < 0 || arg1 > 62914560) {\n\t\t\tSystem.out.println("Badseek - pos:" + arg1 + " len:" + arg2.length());\n\t\t\targ1 = 62914560;'),
    # THE CAP EXACTLY AT THE LIMIT: a cache kept at launch that grows in the session goes back to Badseek.
    (FILESTREAM, 'the seek cap at the startup limit, with no room for a session to grow',
     CAP, 'public static final int MAX_SEEK = (int) signlink.CACHE_LIMIT;'),
    # MORE ROOM, WITHOUT THE CLAMP: twice 1GB is past an int, and the cap turns negative.
    (FILESTREAM, 'the cap given more room without the int clamp, so it overflows',
     CAP, 'public static final int MAX_SEEK = (int) (signlink.CACHE_LIMIT * 4L);'),
    # THE CAP UNTIED FROM SIGNLINK and set by hand to something smaller than the cache it keeps.
    (FILESTREAM, 'the cap written by hand, below what signlink keeps',
     CAP, 'public static final int MAX_SEEK = 268435456;'),
    # THE GUARD ITSELF: a negative position thrown out of the seek, or a bad one followed.
    (FILESTREAM, 'a negative position no longer refused', GUARD, '\t\tif (arg1 > MAX_SEEK) {'),
    (FILESTREAM, 'a bad position followed rather than clamped',
     '\t\t\targ1 = MAX_SEEK;\n', ''),
    (FILESTREAM, 'the cap refusing itself (> becomes >=)', GUARD, '\t\tif (arg1 < 0 || arg1 >= MAX_SEEK) {'),
    # SIGNLINK UNTIED: its startup check back to a literal, so the two can drift apart again.
    (SIGNLINK, 'signlink\'s startup check back to a literal instead of CACHE_LIMIT',
     'if (var2.exists() && var2.length() > CACHE_LIMIT) {', 'if (var2.exists() && var2.length() > 536870912L) {'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('filestream')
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
