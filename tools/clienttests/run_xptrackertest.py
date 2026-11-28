#!/usr/bin/env python3
"""Headless test for the XP Tracker, RuneLite's XP Tracker ported.

Every number its page shows is a rate, an estimate or a countdown that nobody reading it can check:
a clock that runs while paused reads as a slow session, an average over the wrong window turns two
actions left into twenty, a login packet read as a gain puts an account's whole experience in the
first box. So the sums (XpTracker) are driven with experience changes and a clock the test owns,
every figure worked out by hand beside it; then the plugin is started through the real manager on
a real Client and fed stat packets the way the client feeds them, for the parts a sum cannot show -
which packets are gains, whose trackers these are, and what the page, its menus and the canvas say.

Constructing a Client needs a display, so this runs under xvfb when there is no DISPLAY. Without
either, the plugin half says it skipped and the sums are still tested.

    python3 tools/clienttests/run_xptrackertest.py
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
TEST = os.path.join(HERE, 'XpTrackerTest.java')


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_xptrackertest: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='xptrackertest')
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
            raise SystemExit('run_xptrackertest: the client does not compile')
        print('client compiles: %d sources' % len(sources))

        # Into `classes` so the test shares the package and reaches XpTracker and the plugin's
        # helpers without any of them having to be public.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes,
                            '-d', classes, TEST], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_xptrackertest: the test does not compile')

        # A home and a cache folder of the run's own: the plugin writes each account's trackers
        # under the home, and the manager its settings under the cache folder. Without these the
        # test would read and write somebody's real ones.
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
                                       '-cp', classes,
                                       'jagex2.client.plugin.builtin.XpTrackerTest'],
                           capture_output=True, text=True, encoding='utf-8', errors='replace',
                           cwd=work)
        # The manager's own log lines start with a timestamp in brackets; the checks do not.
        lines = [l for l in r.stdout.split('\n') if l.strip() and not l.startswith('[')]
        for l in lines:
            print(l)
        if not lines:
            print(r.stderr[-4000:])
            return 1
        if r.returncode != 0 and not any(l.startswith('FAIL') for l in lines):
            # NON-ZERO WITH NO FAILURE NAMED means the suite died part way, and why is on stderr.
            print(r.stderr[-4000:])
        return 0 if r.returncode == 0 else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
