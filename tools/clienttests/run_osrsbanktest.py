#!/usr/bin/env python3
"""Headless test for the OSRS bank's client half (phase 3): jagex2.client.BankOsrs, the full
Withdraw and Deposit menus, the tab right-click menu, tab 9 and the incinerator as drop targets,
the All view drawn main tab first, and everything off while varp 2567 is.

Every INV_BUTTOND mode byte the client sends is checked against the content's drag-mode table
(bank.constant) and bank.rs2's own dispatch, which needs the content at DP_CONTENT or
../DeathPlateau-Content; a content checkout older than the OSRS bank's phase 2 skips that section.
The client sections need a display (xvfb when there is no DISPLAY).

    python3 tools/clienttests/run_osrsbanktest.py
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')
TEST = os.path.join(HERE, 'OsrsBankTest.java')
NAME = 'run_osrsbanktest'
MAIN = 'jagex2.client.OsrsBankTest'
# Beside this repo by default; DP_CONTENT says where when it is not, which is how a mutation run
# in a copy of the repo still checks against the real one.
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit(NAME + ': needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix=NAME)
    try:
        sources = []
        for where in (SRC, LAUNCHER_SRC):
            for root, _dirs, files in os.walk(where):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        # The list goes in a file: a deep checkout's thousand paths are past what Windows
        # allows on one command line.
        listing = os.path.join(work, 'sources.txt')
        with open(listing, 'w', encoding='utf-8') as out:
            out.write('\n'.join('"%s"' % s.replace('\\', '/') for s in sources))
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes, '@' + listing],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit(NAME + ': the client does not compile')
        print('client compiles: %d sources' % len(sources))

        # Into `classes` so the test shares the package and can reach the client's
        # package-private members without them having to be public.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes,
                            '-d', classes, TEST], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit(NAME + ': the test does not compile')

        # Settings and the plugin store go in a throwaway cache dir and home, not the real ones.
        cache = os.path.join(work, 'cache')
        home = os.path.join(work, 'home')
        os.makedirs(cache)
        os.makedirs(home)
        launcher = []
        if os.name != 'nt' and not os.environ.get('DISPLAY'):
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java,
                                       '-Dfile.encoding=UTF-8',
                                       '-Dlostcity.cachedir=' + cache,
                                       '-Duser.home=' + home,
                                       '-Ddp.root=' + ROOT,
                                       '-Ddp.content=' + CONTENT,
                                       '-Ddp.python=' + sys.executable,
                                       '-cp', classes, MAIN],
                           capture_output=True, text=True, cwd=work)
        # The client's DevLog prints every menu click as "[hh:mm:ss.mmm] [ACTION] ..."; not ours to show.
        lines = [l for l in r.stdout.split('\n') if l.strip() and not re.match(r'^\[\d\d:\d\d:\d\d', l)]
        for l in lines:
            print(l)
        if not lines:
            print(r.stderr[-4000:])
            return 1
        if r.returncode != 0 and not any(l.startswith('FAIL') for l in lines):
            # Non-zero with no failure named: the suite died part way, and why is on stderr.
            print(r.stderr[-4000:])
        return 0 if r.returncode == 0 else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
