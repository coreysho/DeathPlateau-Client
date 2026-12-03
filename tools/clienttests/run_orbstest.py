#!/usr/bin/env python3
"""Test for the status orbs on the minimap and the Regeneration Meter (Orbs round).

The orbs are Old School's, so the test holds them against an Old School cache (DP_OSRS_CACHE, the
flat layout caches/osrs-2746 is in): every position, sprite and font advance, and client script 449
itself run on a grid of values. The arc is held against RuneLite's own Arc2D stroke, a click on an
orb is taken rather than walked in a real Client (fixed and resizable), and the meter's clock is fed
sessions of game ticks with no client under it. The ids and timings it assumes are read back out of
the content (DP_CONTENT) when it is there; without the cache or the content, those sections SKIP.

A Client is an Applet and needs a display: on a machine without one this runs under xvfb-run if it
can, and the in-client section skips if not.

    python3 tools/clienttests/run_orbstest.py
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
# Beside this repo by default; DP_CONTENT / DP_ENGINE say where when they are not, which is
# how a mutation run in a copy of the repo still checks against the real ones.
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')
OSRS_CACHE = os.environ.get('DP_OSRS_CACHE') or os.path.join(os.path.dirname(ROOT), 'caches', 'osrs-2746')
RESOURCES = os.path.join(ROOT, 'src/main/resources')
TEST = os.path.join(HERE, 'OrbsTest.java')


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_orbstest: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='orbstest')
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
            raise SystemExit('run_orbstest: the client does not compile')
        print('client compiles: %d sources' % len(sources))

        # Into `classes` so the test shares the package and can reach the model and the
        # plugin's package-private methods without any of them having to be public.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes,
                            '-d', classes, TEST], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_orbstest: the test does not compile')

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
                            # cwd is the temp work dir, so the source checks need to be told
                            # where the repository is.
                            '-Ddp.root=' + ROOT,
                            '-Ddp.python=' + sys.executable,
                            '-Ddp.content=' + CONTENT,
                            '-Ddp.engine=' + ENGINE,
                            '-Ddp.osrscache=' + OSRS_CACHE,
                            # The orbs' sprites are resources, as they are in the jar.
                            '-cp', classes + os.pathsep + RESOURCES,
                            'jagex2.client.plugin.builtin.OrbsTest'],
                           capture_output=True, text=True, cwd=work)
        lines = [l for l in r.stdout.split('\n') if l.strip()]
        for l in lines:
            print(l)
        if not lines:
            print(r.stderr[-4000:])
            return 1
        if r.returncode != 0 and not any(l.startswith('FAIL') for l in lines):
            # NON-ZERO WITH NO FAILURE NAMED means the suite died part way through, and the
            # reason is on stderr. Printing stdout alone here showed a run that simply stopped
            # mid-section with nothing to say why, which cost an afternoon once.
            print(r.stderr[-4000:])
        return 0 if r.returncode == 0 else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
