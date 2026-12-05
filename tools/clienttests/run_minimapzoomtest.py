#!/usr/bin/env python3
"""Test for minimap zoom: the wheel over the round map zooms it, as RuneLite's Minimap plugin does.

Holds the client to RuneLite's numbers (2 to 8 pixels a tile, a quarter a notch, 4 by default, up
zooms in, right-click resets), the F9 switch and the saved level, the wheel's routing through the
client's own updateOrbitCamera in fixed and both resizable layouts, and - through the client's own
drawMinimap, over the real mapback from the packed cache (DP_ENGINE) and a map whose every texel is
its own colour - that every pixel of the round map is the texel the zoom says, that every pixel
clicked walks to the tile drawn under it, and that the dots, the flag, the icons, the hint arrow and
PluginContext.projectMinimap all land on their tiles at every zoom.

A Client is an Applet and needs a display: on a machine without one this runs under xvfb-run if it
can, and the in-client sections skip if not. Without a packed cache they skip too.

    python3 tools/clienttests/run_minimapzoomtest.py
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
# Beside this repo by default; DP_ENGINE says where when it is not, which is how a mutation run in
# a copy of the repo still reads the real cache.
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')
RESOURCES = os.path.join(ROOT, 'src/main/resources')
TEST = os.path.join(HERE, 'MinimapZoomTest.java')


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_minimapzoomtest: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='minimapzoomtest')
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
            out.write('\n'.join('"%s"' % s.replace(os.sep, '/') for s in sources))
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes, '@' + listing],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_minimapzoomtest: the client does not compile')
        print('client compiles: %d sources' % len(sources))

        # Into `classes` so the test shares jagex2.client and can reach what is package-private.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes,
                            '-d', classes, TEST], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_minimapzoomtest: the test does not compile')

        # Settings go in a throwaway cache dir and home, not the real ones.
        cache = os.path.join(work, 'cache')
        home = os.path.join(work, 'home')
        os.makedirs(cache)
        os.makedirs(home)
        launcher = []
        if os.name != 'nt' and sys.platform != 'darwin' and not os.environ.get('DISPLAY'):
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java, '-Dfile.encoding=UTF-8',
                            '-Dlostcity.cachedir=' + cache,
                            '-Duser.home=' + home,
                            '-Ddp.engine=' + ENGINE,
                            # The status orbs' sprites are resources, as they are in the jar.
                            '-cp', classes + os.pathsep + RESOURCES,
                            'jagex2.client.MinimapZoomTest'],
                           capture_output=True, text=True, cwd=work)
        lines = [l for l in r.stdout.split('\n') if l.strip()]
        for l in lines:
            print(l)
        if not lines:
            print(r.stderr[-4000:])
            return 1
        if r.returncode != 0 and not any(l.startswith('FAIL') for l in lines):
            # Non-zero with no failure named: the suite died part way, and stderr says why.
            print(r.stderr[-4000:])
        return 0 if r.returncode == 0 else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
