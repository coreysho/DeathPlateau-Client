#!/usr/bin/env python3
"""Headless test for the Bank plugin and Left-click swaps' bank shift-clicks.

RuneLite's value search (>1m, <100k, =5, 100k-1m, qty/ge/ha), the search shortcut (Ctrl+F) and the
left-click guards on Deposit inventory, Deposit worn items and the placeholder padlock; and Shift
making a chosen amount the left click on a bank item or an inventory item at the bank. The search
goes through the client's own search box and cell map, the keys through GameShell's key listener as
real KeyEvents, and a guarded click through Client.handleMouseInput. Where there is a display (xvfb
when there is no DISPLAY); the parser and the bindings run with none, and the content check needs
DeathPlateau-Content beside this repo (DP_CONTENT says where when it is not).

    python3 tools/clienttests/run_banktest.py
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')
TEST = os.path.join(HERE, 'BankTest.java')
NAME = 'run_banktest'
MAIN = 'jagex2.client.plugin.builtin.BankTest'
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

        # Into `classes` so the test shares the package and can reach the plugin's
        # package-private methods without any of them having to be public.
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
        lines = [l for l in r.stdout.split('\n') if l.strip()]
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
