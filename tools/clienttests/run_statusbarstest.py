#!/usr/bin/env python3
"""Headless test for the Status bars plugin.

What each bar shows, what a hovered food or potion would restore (Item stats' own numbers), the
poison read off the splats and lines the client sees, and where the bars go beside the bag - then
the bars drawn by a real PluginManager onto a sidebar raster and read back pixel by pixel. The
varp ids the plugin hard-codes are checked against ../Engine-TS's packed cache, and the lines it
listens for against ../DeathPlateau-Content, when those are there (DP_ENGINE / DP_CONTENT say
where when they are not).

The drawing half builds a Client, which needs a display: xvfb-run is used where there is none,
and without either that half is skipped rather than failed.

    python3 tools/clienttests/run_statusbarstest.py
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
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')
TEST = os.path.join(HERE, 'StatusBarsTest.java')


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_statusbarstest: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='statusbarstest')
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
            raise SystemExit('run_statusbarstest: the client does not compile')
        print('client compiles: %d sources' % len(sources))

        # Into `classes` so the test shares the package and can reach the plugin's
        # package-private model without any of it having to be public.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes,
                            '-d', classes, TEST], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_statusbarstest: the test does not compile')

        # Settings and the plugin store live under the cache dir and the home folder; both point
        # into the temp dir so a run never touches the machine's real ones.
        cache = os.path.join(work, 'cache')
        os.makedirs(cache)
        home = os.path.join(work, 'home')
        os.makedirs(home)
        launcher = []
        if os.name != 'nt' and not os.environ.get('DISPLAY'):
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java,
                                       '-Dlostcity.cachedir=' + cache,
                                       '-Duser.home=' + home,
                                       '-Ddp.root=' + ROOT,
                                       '-Ddp.content=' + CONTENT,
                                       '-Ddp.engine=' + ENGINE,
                                       '-cp', classes,
                                       'jagex2.client.plugin.builtin.StatusBarsTest'],
                           capture_output=True, text=True, cwd=work)
        lines = [l for l in r.stdout.split('\n') if l.strip() and '[PLUGIN]' not in l]
        for l in lines:
            print(l)
        if not lines:
            print(r.stderr[-4000:])
            return 1
        if r.returncode != 0 and not any(l.startswith('FAIL') for l in lines):
            # Non-zero with no failure named means the suite died part way through, and the
            # reason is on stderr.
            print(r.stderr[-4000:])
        return 0 if r.returncode == 0 else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
