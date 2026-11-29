#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_friendmenutest.py (DeathPlateau-Bugs#126).

    python3 tools/clienttests/mutate_friendmenu.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN - see mutate_guard.workspace.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client/Client.java')
RUNNER = os.path.join(HERE, 'run_friendmenutest.py')

MUTS = [
    # THE BUG ITSELF: the guard knowing only "Add friend", so a left-click on a friend's name runs
    # the "Remove friend" row on top of the menu.
    (CLIENT, 'the left-click guard back to Add friend only, so a left-click removes a friend',
     '\t\treturn var3 == 762 || var3 == 775;', '\t\treturn var3 == 762;'),
    (CLIENT, 'the guard knowing only Remove friend, so a left-click on a stranger adds them',
     '\t\treturn var3 == 762 || var3 == 775;', '\t\treturn var3 == 775;'),
    (CLIENT, 'the guard ignoring the split private chat offset, so a split PM line still removes',
     '\t\tint var3 = this.menuAction[arg0];\n\t\tif (var3 >= 2000) {\n\t\t\tvar3 -= 2000;\n\t\t}\n\t\t// 775',
     '\t\tint var3 = this.menuAction[arg0];\n\t\t// 775'),
    (CLIENT, 'the viewport left-click no longer asking the guard',
     '} else if ((this.oneMouseButton == 1 || this.isAddFriendOption(this.menuSize - 1)) && this.menuSize > 2) {',
     '} else if ((this.oneMouseButton == 1) && this.menuSize > 2) {'),
    # A NEIGHBOUR, to show the suite reads the menu it builds: the friend row losing its action.
    (CLIENT, 'the friend row sending Add friend for a friend, so Remove friend never works',
     '\t\t\tthis.menuAction[this.menuSize] = offset + 775;', '\t\t\tthis.menuAction[this.menuSize] = offset + 762;'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {CLIENT: read_source(CLIENT)}
    _work, inside = workspace('friendmenu')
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
