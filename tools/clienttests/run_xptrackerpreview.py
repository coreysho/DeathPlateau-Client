#!/usr/bin/env python3
"""Renders the XP Tracker's on-screen boxes to build/preview/xptracker-canvas.png.

A box of numbers can pass every check and still be unreadable: a value that runs into its label,
a bar label on top of the percentage, an icon taller than the box. So this draws them - the real
plugin through the real overlay path, in the game's own fonts and with the stats tab's own skill
icons out of the engine's packed cache - three skills put on the canvas from their own menus, one
of them paused. The picture is checked for the one thing a machine can judge, that the boxes were
drawn, and looked at for the rest.

Needs ../Engine-TS with a packed cache for the fonts, and a display (a Client is an Applet); skips
with exit code 2 without the cache.

    python3 tools/clienttests/run_xptrackerpreview.py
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
PREVIEW = os.path.join(HERE, 'XpTrackerPreview.java')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')
OUT = os.path.join(ROOT, 'build/preview/xptracker-canvas.png')


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_xptrackerpreview: needs javac and java on PATH')
    if not os.path.isfile(os.path.join(ENGINE, 'data/pack/client/title')):
        print('SKIP  no packed cache at %s, so no game fonts to draw with' % ENGINE)
        return 2

    work = tempfile.mkdtemp(prefix='xptrackerpreview')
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
            raise SystemExit('run_xptrackerpreview: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', classes,
                            PREVIEW], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_xptrackerpreview: the preview does not compile')

        os.makedirs(os.path.dirname(OUT), exist_ok=True)
        cache = os.path.join(work, 'cache')
        home = os.path.join(work, 'home')
        os.makedirs(cache)
        os.makedirs(home)
        launcher = []
        if os.name != 'nt' and not os.environ.get('DISPLAY'):
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java, '-Dlostcity.cachedir=' + cache, '-Duser.home=' + home,
                                       '-cp', classes, 'jagex2.client.plugin.builtin.XpTrackerPreview',
                                       OUT, ENGINE], capture_output=True, text=True)
        said = [l for l in r.stdout.split('\n') if l.strip() and not l.startswith('[')]
        for l in said:
            print(l)
        if r.returncode == 2:
            return 2
        if r.returncode != 0 or not os.path.isfile(OUT):
            print(r.stderr[-3000:])
            print('FAIL   the canvas did not render')
            return 1
        print('  ok   the canvas rendered -> %s' % OUT)
        return 0
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
