#!/usr/bin/env python3
"""Headless test for the Item identification plugin.

A label on an item is believed at a glance, so a wrong one is worse than none: "R" on a toadflax
sends a player to plant the wrong seed. The labels, the settings and the generated table run with
no client, the table is checked against ../DeathPlateau-Content and its generator when it is
there, and where there is a display (xvfb when there is no DISPLAY) a real Client draws a bag, a
worn tab and a bank through its own item loop, which is where the ItemOverlay API is exercised.

    python3 tools/clienttests/run_itemidentificationtest.py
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
TESTS = [os.path.join(HERE, 'ItemSlotTesting.java'), os.path.join(HERE, 'ItemIdentificationTest.java')]
# The content repo, for the id and format checks. Beside this one normally; the mutation
# runner builds its copy in a temp directory, where nothing is beside it, so DP_CONTENT
# says where the real one is (as run_cluetest does).
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
# The packed cache, for the game's own fonts; stand-in fonts without it.
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_itemidentificationtest: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='itemidentificationtest')
    try:
        sources = []
        for where in (SRC, LAUNCHER_SRC):
            for root, _dirs, files in os.walk(where):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes] + sources,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_itemidentificationtest: the client does not compile')
        print('client compiles: %d sources' % len(sources))

        # Into `classes` so the test shares the package and can reach the plugin's lines and
        # sums without any of them having to be public.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes,
                            '-d', classes] + TESTS, capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_itemidentificationtest: the test does not compile')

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
                                       '-Ddp.engine=' + ENGINE,
                                       '-Ddp.python=' + sys.executable,
                                       '-cp', classes,
                                       'jagex2.client.plugin.builtin.ItemIdentificationTest'],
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
