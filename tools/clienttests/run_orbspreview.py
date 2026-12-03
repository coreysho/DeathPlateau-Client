#!/usr/bin/env python3
"""Renders the status orbs and the Regeneration Meter's arcs on the minimap panel, to
build/preview/orbs-*.png.

The suites show the orbs sit off the map and the meter learns the server's timing; they cannot show
whether a player can READ an orb - whether three digits fit, whether the arc sits on the rim or on
the number, whether the four look like they belong to the frame. So this draws them, through the
client's own Client.drawStatusOrbs and the shipped plugin over the game's own minimap frame and
fonts from the packed cache (DP_ENGINE, or ../Engine-TS), and checks what a machine can judge: that
the colours each picture is about were drawn, and the ones it is not about were not. The rest is
for looking at.

    python3 tools/clienttests/run_orbspreview.py

Needs a packed cache; exits 2 (skipped) without one.
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from run_puzzlepreview import png_pixels  # noqa: E402  (after the sys.path line, necessarily)

ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')
PREVIEW = os.path.join(HERE, 'OrbsPreview.java')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

HP_ARC = (0xFF, 0x5A, 0x4A)
OVERHEAL_ARC = (0xFF, 0xB0, 0x40)
SPEC_ARC = (0x5A, 0xE8, 0xE0)
GREEN_TEXT = (0x00, 0xFF, 0x00)
RED_TEXT = (0xFF, 0x00, 0x00)

SHOTS = [
    ('orbs-fixed', [(HP_ARC, True, "the hitpoints arc"), (SPEC_ARC, True, "the special attack arc"),
                    (OVERHEAL_ARC, False, "no overheal arc while healing")]),
    ('orbs-resizable', [(OVERHEAL_ARC, True, "the overheal arc, counting down"),
                        (SPEC_ARC, False, "no special attack arc at a full bar"),
                        (HP_ARC, False, "no healing arc above base"),
                        (RED_TEXT, True, "an empty prayer orb's number in red"),
                        (GREEN_TEXT, True, "a full orb's number in green")]),
    ('orbs-off', [(HP_ARC, False, "no arc with the orbs off"), (OVERHEAL_ARC, False, "no overheal arc with the orbs off"),
                  (GREEN_TEXT, False, "no orb numbers with the orbs off")]),
]

fails = 0


def check(ok, what):
    global fails
    print(('  ok   ' if ok else 'FAIL   ') + what)
    if not ok:
        fails += 1


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_orbspreview: needs javac and java on PATH')
    if not os.path.isfile(os.path.join(ENGINE, 'data/pack/client/media')):
        print('skip: no packed cache at %s (set DP_ENGINE)' % ENGINE)
        return 2
    work = tempfile.mkdtemp(prefix='orbspreview')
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
            raise SystemExit('run_orbspreview: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', classes, PREVIEW],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_orbspreview: the preview does not compile')

        out_dir = os.path.join(ROOT, 'build', 'preview')
        os.makedirs(out_dir, exist_ok=True)
        cache = os.path.join(work, 'cache')
        home = os.path.join(work, 'home')
        os.makedirs(cache)
        os.makedirs(home)
        # Not headless: Client is an Applet, which refuses to be built without a display. On a
        # machine with none, xvfb-run gives it one, as run_markerspreview does.
        launcher = []
        if not os.environ.get('DISPLAY') and sys.platform not in ('win32', 'darwin'):
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java, '-Dlostcity.cachedir=' + cache, '-Duser.home=' + home,
                                       '-cp', classes, 'jagex2.client.plugin.builtin.OrbsPreview',
                                       out_dir, ENGINE],
                           capture_output=True, text=True, cwd=work)
        check(r.returncode == 0, 'the preview ran' + ('' if r.returncode == 0 else ' -- ' + (r.stdout + r.stderr)[-900:]))
        for name, wants in SHOTS:
            png = os.path.join(out_dir, name + '.png')
            if not os.path.exists(png):
                check(False, name + ' was written')
                continue
            pixels = png_pixels(png)
            for colour, present, what in wants:
                n = pixels.get(colour, 0)
                check((n > 10) if present else (n == 0), '%s: %s (%d pixels)' % (name, what, n))
            print('         -> ' + png)
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print()
    print('ALL PASS' if not fails else '%d FAILED' % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
