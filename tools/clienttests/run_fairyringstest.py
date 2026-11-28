#!/usr/bin/env python3
"""Test for the Fairy rings plugin.

The plugin dials a ring by pressing its arrows, and a wrong press leaves the dial on a code
that goes somewhere else with nothing on screen to say so. So the dial is checked against the
server's own turning rule for every code from every start, the page with a recorder in place of
the client's button, the PluginContext methods against a hand-built window (that section needs a
display, or xvfb-run, and says it skipped without one), and the generated FairyRingCodes against
../DeathPlateau-Content when it is beside this repo.

Needs no network and no cache.

    python3 tools/clienttests/run_fairyringstest.py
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
TEST = os.path.join(HERE, 'FairyRingsTest.java')

# WHERE THE CONTENT REPO IS, for the checks against it. Beside this one, normally - but the
# mutation runner builds its copy in a temp directory, where "beside" is nothing at all, and a
# mutation only the content can catch would quietly skip. DP_CONTENT lets that run say where the
# real one is, as run_cluetest does.
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_fairyringstest: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='fairytest')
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
            raise SystemExit('run_fairyringstest: the client does not compile')
        print('client compiles: %d sources' % len(sources))

        # Into `classes` so the test shares the package and can reach FairyRingDial and the
        # plugin's page without either having to be public.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes,
                            '-d', classes, TEST], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_fairyringstest: the test does not compile')

        # NOT headless: the window section builds a real Client, which needs a display.
        launcher = []
        if not os.environ.get('DISPLAY') and os.name != 'nt':
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java, '-Duser.home=' + os.path.join(work, 'home'),
                            # cwd is the temp work dir, so the source checks need to be told
                            # where the repository is.
                            '-Ddp.root=' + ROOT,
                            '-Ddp.content=' + CONTENT,
                            '-cp', classes,
                            'jagex2.client.plugin.builtin.FairyRingsTest'],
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
