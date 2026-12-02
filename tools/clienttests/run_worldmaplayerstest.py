#!/usr/bin/env python3
"""Test for the World map plugin's layers.

The layers are a table generated from the content (tools/worldmap/make_layers.py): each row is read
and held to places the content names, and the table is regenerated with --check against
../DeathPlateau-Content when it is there. The plugin's parse and its shortcut colours, and the map's
layer store and tooltip hit test, are checked as arithmetic; the plugin is then driven through the
real PluginManager so a switch turned off is a layer gone from the map.

Section 4 constructs a Client, which needs a display; it runs under xvfb-run when there is no
DISPLAY and says it skipped when there is neither. The rest needs no display and no cache.

    python3 tools/clienttests/run_worldmaplayerstest.py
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
TEST = os.path.join(HERE, 'WorldMapLayersTest.java')


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_worldmaplayerstest: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='worldmaplayerstest')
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
            raise SystemExit('run_worldmaplayerstest: the client does not compile')
        print('client compiles: %d sources' % len(sources))

        # Into `classes` so the test shares the package and can reach the model and the
        # plugin's package-private methods without any of them having to be public.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes,
                            '-d', classes, TEST], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_worldmaplayerstest: the test does not compile')

        # The plugin settings and store live under signlink.findcachedir(), and the plugin folder
        # under user.home: both pointed into the temp dir, as run_npctest does, so a run never
        # touches the real ones.
        cache = os.path.join(work, 'cache')
        home = os.path.join(work, 'home')
        os.makedirs(cache)
        os.makedirs(home)
        launcher = []
        if not os.environ.get('DISPLAY') and sys.platform != 'win32':
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java,
                            '-Dlostcity.cachedir=' + cache,
                            '-Duser.home=' + home,
                            # cwd is the temp work dir, so the source checks need to be told
                            # where the repository is.
                            '-Ddp.root=' + ROOT,
                            '-Ddp.python=' + sys.executable,
                            '-Ddp.content=' + CONTENT,
                            '-Ddp.engine=' + ENGINE,
                            '-cp', classes,
                            'jagex2.client.plugin.builtin.WorldMapLayersTest'],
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
