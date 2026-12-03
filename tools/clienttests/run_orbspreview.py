#!/usr/bin/env python3
"""Renders the status orbs and the Regeneration Meter's arcs, to build/preview/orbs-*.png, and holds
them against Old School's own.

The suites show the orbs are where interface 160 puts them and the meter learns the server's
timing; they cannot show whether the result LOOKS like Old School. So this draws them through the
client's own code (OrbsPreview: renderStatusOrbs, the three places the fixed frame lays them, and
presentGame for resizable) with the shipped plugin, over the game's own frame and font from the
packed cache (DP_ENGINE, or ../Engine-TS), and checks what a machine can judge: that the colours each
picture is about were drawn, and the ones it is not about were not.

Then, with an Old School cache (DP_OSRS_CACHE, or ../caches/osrs-2746), orbs_reference.py draws Old
School's orbs for the same values straight from that cache's sprites, font, interface and script
449 onto the same frame, and every pixel must agree: orbs-compare.png is the two side by side with
the difference.

    python3 tools/clienttests/run_orbspreview.py

Needs a packed cache; exits 2 (skipped) without one. Without an Old School cache the comparison is
skipped and said so.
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
OSRS_CACHE = os.environ.get('DP_OSRS_CACHE') or os.path.join(os.path.dirname(ROOT), 'caches', 'osrs-2746')
RESOURCES = os.path.join(ROOT, 'src/main/resources')

# RuneLite's RegenMeterOverlay colours: brighter(0x9B0703) and brighter(0x1E95B0). An overheal
# runs down in the hitpoints colour, as RuneLite's does.
HP_ARC = (0xFF, 0x07, 0x00)
SPEC_ARC = (0x00, 0xD0, 0xFF)
GREEN_TEXT = (0x00, 0xFF, 0x00)
RED_TEXT = (0xFF, 0x00, 0x00)
# A number's colour by script 449: prayer 31 of 70 is (255, 255*31/35, 0).
PRAYER_31_TEXT = (0xFF, 0xE1, 0x00)

SHOTS = [
    ('orbs-fixed', [(HP_ARC, True, "the hitpoints arc"), (SPEC_ARC, True, "the special attack arc"),
                    (PRAYER_31_TEXT, True, "prayer 31 of 70 in script 449's orange-yellow")]),
    ('orbs-resizable', [(HP_ARC, True, "the overheal arc, counting down, in the hitpoints colour"),
                        (SPEC_ARC, False, "no special attack arc at a full bar"),
                        (RED_TEXT, True, "an empty prayer orb's number in red"),
                        (GREEN_TEXT, True, "a full orb's number in green")]),
    ('orbs-off', [(HP_ARC, False, "no arc with the orbs off"), (SPEC_ARC, False, "no special arc with the orbs off"),
                  (PRAYER_31_TEXT, False, "no orb numbers with the orbs off")]),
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
                                       '-cp', classes + os.pathsep + RESOURCES, 'jagex2.client.plugin.builtin.OrbsPreview',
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
        if os.path.isfile(os.path.join(OSRS_CACHE, '8.flatcache')):
            r = subprocess.run([sys.executable, '-I', os.path.join(HERE, 'orbs_reference.py'), OSRS_CACHE, out_dir],
                               capture_output=True, text=True)
            for line in (r.stdout + r.stderr).strip().split(chr(10)):
                print('         ' + line)
            check(r.returncode == 0, "the client's orbs are Old School's, pixel for pixel, drawn from the Old School cache")
        else:
            print('  skip no Old School cache at %s (DP_OSRS_CACHE), so the comparison is not drawn' % OSRS_CACHE)
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print()
    print('ALL PASS' if not fails else '%d FAILED' % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
