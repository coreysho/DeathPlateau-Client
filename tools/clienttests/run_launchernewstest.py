#!/usr/bin/env python3
"""Checks the launcher's patch notes: launcher/src/lostcity/News.java and the What's new strip and
panel in LauncherWindow.java, driven by LauncherNewsTest.java.

WHAT IT PROVES. The notes file (news.txt on this repository's `news` branch) is read the way it is
documented, and nothing in it can do more than be drawn. Who is shown the panel by itself: a
returning player sees what they have not seen, a new player is not shown a pile of old notes, and
a corrected title does not bring an old note back. A missing file, a dead network or a file far
too big all end as "no notes", never as a launcher that will not start. And the real window: the
link opens the panel, the panel marks the notes seen, Play under the panel does not answer while
it is open, the wheel scrolls it, and Close and Escape shut it.

Needs a display for the window half: xvfb-run where there is none, and a skip (exit 2) where
there is neither.

    python3 tools/clienttests/run_launchernewstest.py
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'launcher', 'src')
TEST = os.path.join(HERE, 'LauncherNewsTest.java')


def display():
    """The prefix that gives a java command a screen, or None if there is no way to."""
    if os.environ.get('DISPLAY'):
        return []
    xvfb = shutil.which('xvfb-run')
    return [xvfb, '-a'] if xvfb else None


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        print('run_launchernewstest: SKIP - needs javac and java on PATH')
        return 2
    screen = display()
    if screen is None:
        print('run_launchernewstest: SKIP - no display and no xvfb-run for the window half')
        return 2
    work = tempfile.mkdtemp(prefix='launchernews')
    try:
        srcs = [os.path.join(b, f) for b, _, fs in os.walk(SRC) for f in fs if f.endswith('.java')]
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', work] + srcs + [TEST],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print('FAIL  LauncherNewsTest compiles\n' + (r.stdout + r.stderr).strip())
            print('run_launchernewstest: FAIL')
            return 1
        # The window's icons are resources; without them it still opens, with a plain icon.
        res = os.path.join(ROOT, 'src', 'main', 'resources', 'deathplateau')
        if os.path.isdir(res):
            shutil.copytree(res, os.path.join(work, 'deathplateau'))
        r = subprocess.run(screen + [java, '-cp', work, 'lostcity.LauncherNewsTest'],
                           capture_output=True, text=True, timeout=180)
        print(r.stdout.strip())
        if r.returncode != 0:
            print(r.stderr.strip()[-3000:])
        print('run_launchernewstest: ' + ('PASS' if r.returncode == 0 else 'FAIL'))
        return 0 if r.returncode == 0 else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
