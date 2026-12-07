#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_uidtest.py (DeathPlateau-Bugs#202).

    python3 tools/clienttests/mutate_uid.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN - see mutate_guard.workspace.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SIGNLINK = os.path.join(ROOT, 'src/main/java/sign/signlink.java')
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client/Client.java')
RUNNER = os.path.join(HERE, 'run_uidtest.py')

PREFS_FIRST = '\t\tint value = uidPrefsRead();\n\t\tif (value < 0) {\n\t\t\tvalue = uidFileRead(home);\n\t\t}\n'

MUTS = [
    # THE BUG ITSELF: the cache's uid.dat the only copy, as the 2004 client had it.
    (SIGNLINK, 'the cache copy the only one read',
     PREFS_FIRST + '\t\tif (value < 0) {\n\t\t\tvalue = uidFileRead(cache);\n\t\t}\n',
     '\t\tint value = uidFileRead(cache);\n'),
    # EACH OTHER COPY NEVER READ
    (SIGNLINK, 'the preferences never read',
     '\t\tint value = uidPrefsRead();\n\t\tif (value < 0) {\n\t\t\tvalue = uidFileRead(home);\n\t\t}\n',
     '\t\tint value = uidFileRead(home);\n'),
    (SIGNLINK, 'the home folder\'s copy never read',
     '\t\tif (value < 0) {\n\t\t\tvalue = uidFileRead(home);\n\t\t}\n', ''),
    # A LOST COPY NOT PUT BACK
    (SIGNLINK, 'the preferences not written back',
     '\t\t\tuidPrefsWrite(value);\n', ''),
    (SIGNLINK, 'the home folder\'s copy not written back',
     '\t\t\tuidFileWrite(home, value);\n', ''),
    (SIGNLINK, 'the cache\'s copy not written back',
     '\t\t\tuidFileWrite(cache, value);\n', ''),
    # THE ORDER: the cache, the easiest to lose, winning a disagreement
    (SIGNLINK, 'the cache read first, so it wins a disagreement',
     PREFS_FIRST + '\t\tif (value < 0) {\n\t\t\tvalue = uidFileRead(cache);\n\t\t}\n',
     '\t\tint value = uidFileRead(cache);\n\t\tif (value < 0) {\n\t\t\tvalue = uidPrefsRead();\n\t\t}\n\t\tif (value < 0) {\n\t\t\tvalue = uidFileRead(home);\n\t\t}\n'),
    # A DAMAGED COPY TAKEN AS AN ID
    (SIGNLINK, 'a file copy out of range taken as it is',
     '\t\t\treturn value >= 0 && value < UID_LIMIT ? value : -1;\n\t\t} catch (Throwable ignore) {\n\t\t\treturn -1;\n\t\t} finally {',
     '\t\t\treturn value;\n\t\t} catch (Throwable ignore) {\n\t\t\treturn -1;\n\t\t} finally {'),
    # THE NUMBER SENT: the stored value, not plus one, so a stored 0 reads as "unknown"
    (SIGNLINK, 'the id sent without its plus one',
     '\t\treturn kept ? value + 1 : 0;', '\t\treturn kept ? value : 0;'),
    # THE LOGIN BLOCK
    (CLIENT, 'the login block no longer sends the id',
     'this.out.p4(signlink.uid);', 'this.out.p4(0);'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('uid')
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
            print('  %-5s %-60s %s' % ('GREEN', why, 'NOT CAUGHT'))
            bad += 1
        elif fired:
            print('  %-5s %-60s %s' % ('red', why, 'caught by: ' + fired[0][:60]))
        else:
            print('  %-5s %-60s %s' % ('red', why,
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
