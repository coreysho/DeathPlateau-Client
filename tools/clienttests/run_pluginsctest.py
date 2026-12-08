#!/usr/bin/env python3
"""Headless test for the fourth plugin round: Inventory grid, Interact highlight, Metronome and
Screen markers, and API level 27 under them.

The outline's rings, the click flash, the beat and the markers' saved text run with no client;
where there is a display a real Client draws the grid over a dragged bag item, resolves floor-item
menu rows, and draws markers over the whole game - in fixed mode over each area only as it goes on
the screen.

    python3 tools/clienttests/run_pluginsctest.py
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
TESTS = [os.path.join(HERE, 'ItemSlotTesting.java'), os.path.join(HERE, 'OutlineProbe.java'),
         os.path.join(HERE, 'PluginsCTest.java')]
# The content repo, for the sound ids (synth.pack). Beside this one normally; the mutation
# runner builds its copy in a temp directory, where nothing is beside it, so DP_CONTENT
# says where the real one is (as run_cluetest does).
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
# The packed cache, for the game's own fonts; stand-in fonts without it.
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_pluginsctest: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='pluginsctest')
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
            raise SystemExit('run_pluginsctest: the client does not compile')
        print('client compiles: %d sources' % len(sources))

        # Into `classes` so the test shares the package and can reach the plugin's lines and
        # sums without any of them having to be public.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes,
                            '-d', classes] + TESTS, capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_pluginsctest: the test does not compile')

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
                                       'jagex2.client.plugin.builtin.PluginsCTest'],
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
