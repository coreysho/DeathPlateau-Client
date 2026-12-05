#!/usr/bin/env python3
"""Renders the minimap at 2, 4 and 8 pixels a tile, to build/preview/minimapzoom*.png.

The suite (run_minimapzoomtest.py) shows every pixel is the texel the zoom says and every click
walks to the tile under it; it cannot show what the zoom LOOKS like. This draws it through the
client's own drawMinimap over the game's frame, compass, dots, flag, icons and font from the packed
cache (DP_ENGINE, or ../Engine-TS), with the status orbs up, so a person can look.

    python3 tools/clienttests/run_minimapzoompreview.py

Needs a packed cache; exits 2 (skipped) without one.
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
PREVIEW = os.path.join(HERE, 'MinimapZoomPreview.java')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')
RESOURCES = os.path.join(ROOT, 'src/main/resources')
SHOTS = ('minimapzoom', 'minimapzoom-arrow', 'minimapzoom-edge')


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_minimapzoompreview: needs javac and java on PATH')
    if not os.path.isfile(os.path.join(ENGINE, 'data/pack/client/media')):
        print('skip: no packed cache at %s (set DP_ENGINE)' % ENGINE)
        return 2
    work = tempfile.mkdtemp(prefix='minimapzoompreview')
    fails = 0
    try:
        sources = []
        for where in (SRC, LAUNCHER_SRC):
            for root, _dirs, files in os.walk(where):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        argfile = os.path.join(work, 'sources.txt')
        with open(argfile, 'w', encoding='utf-8') as f:
            for s in sources:
                f.write('"' + s.replace(os.sep, '/') + '"' + chr(10))
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes, '@' + argfile],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_minimapzoompreview: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', classes, PREVIEW],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_minimapzoompreview: the preview does not compile')
        out_dir = os.path.join(ROOT, 'build', 'preview')
        os.makedirs(out_dir, exist_ok=True)
        cache = os.path.join(work, 'cache')
        home = os.path.join(work, 'home')
        os.makedirs(cache)
        os.makedirs(home)
        # Not headless: Client is an Applet, which refuses to be built without a display.
        launcher = []
        if not os.environ.get('DISPLAY') and sys.platform not in ('win32', 'darwin'):
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java, '-Dlostcity.cachedir=' + cache, '-Duser.home=' + home,
                                       '-cp', classes + os.pathsep + RESOURCES, 'jagex2.client.MinimapZoomPreview',
                                       out_dir, ENGINE],
                           capture_output=True, text=True, cwd=work)
        ok = r.returncode == 0
        print(('  ok   ' if ok else 'FAIL   ') + 'the preview ran' + ('' if ok else ' -- ' + (r.stdout + r.stderr)[-900:]))
        fails += 0 if ok else 1
        for name in SHOTS:
            png = os.path.join(out_dir, name + '.png')
            ok = os.path.isfile(png)
            print(('  ok   ' if ok else 'FAIL   ') + name + ' was written')
            fails += 0 if ok else 1
            if ok:
                print('         -> ' + png)
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print()
    print('ALL PASS' if not fails else '%d FAILED' % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
