#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_pickonlytest.py (DeathPlateau-Bugs#131, phase 4).

    python3 tools/clienttests/mutate_pickonly.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN - see mutate_guard.workspace.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
PIX3D = os.path.join(ROOT, 'src/main/java/jagex2/graphics/Pix3D.java')
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client/Client.java')
OBJTYPE = os.path.join(ROOT, 'src/main/java/jagex2/config/ObjType.java')
RUNNER = os.path.join(HERE, 'run_pickonlytest.py')

MUTS = [
    # THE FILLERS: each has to stop painting, and the textured one has to keep its texture moving.
    (PIX3D, 'the gouraud filler painting pick-only',
     'int arg5, int arg6, int arg7, int arg8) {\n\t\tif (pickOnly) {',
     'int arg5, int arg6, int arg7, int arg8) {\n\t\tif (false) {'),
    (PIX3D, 'the flat filler painting pick-only',
     'public static void flatTriangle(int arg0, int arg1, int arg2, int arg3, int arg4, int arg5, int arg6) {\n\t\tif (pickOnly) {',
     'public static void flatTriangle(int arg0, int arg1, int arg2, int arg3, int arg4, int arg5, int arg6) {\n\t\tif (false) {'),
    (PIX3D, 'the texture filler painting pick-only',
     '\t\t\t\ttextureCycle[arg18] = cycle++;\n\t\t\t}\n\t\t\treturn;\n',
     '\t\t\t\ttextureCycle[arg18] = cycle++;\n\t\t\t}\n'),
    (PIX3D, 'a texture drawn pick-only no longer counted as used, so water stops moving on the GPU',
     '\t\t\t\ttextureCycle[arg18] = cycle++;\n', ''),
    # FAR MODELS: the model far clip moves out with the draw distance.
    (os.path.join(ROOT, 'src/main/java/jagex2/dash3d/World3D.java'), 'models clipped at 27 tiles whatever the draw distance',
     '\t\tModel.farClip = 3500 + (r - MIN_DISTANCE) * 128;\n', '\t\tModel.farClip = 3500;\n'),
    # ICONS (DeathPlateau-Bugs#260): 377's scale whatever the window's, and the window's put back.
    (OBJTYPE, 'an icon drawn at the window\'s scale, so a plugin over the scene caches a close-up',
     '\t\tPix3D.zoom = 512;\n', ''),
    (OBJTYPE, 'the window\'s scale not put back after an icon, so the rest of the overlay is out of place',
     '\t\tPix3D.zoom = zoom;\n', ''),
    # THE CLIENT: set from the plugin, around the one draw, reset whatever happens.
    (CLIENT, 'pick-only never set, so the software renderer paints under the GPU for nothing',
     '\t\tPix3D.pickOnly = GpuHost.installed() && GpuHost.drawsScene();\n',
     '\t\tPix3D.pickOnly = false;\n'),
    (CLIENT, 'pick-only left set after the scene, so the interface\'s models vanish',
     '\t\t} finally {\n\t\t\tPix3D.pickOnly = false;\n\t\t}\n',
     '\t\t} finally {\n\t\t}\n'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('pickonly')
    muts = [m for m in MUTS if not only or only in m[1]]
    print('running %d of %d mutations' % (len(muts), len(MUTS)))
    bad = loose = 0
    for path, why, find, repl in muts:
        n = orig[path].count(find)
        if n != 1:
            print('  SKIP (pattern %s) %s'
                  % ('not found' if n == 0 else 'matches %d times' % n, why))
            bad += 1
            continue
        try:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path].replace(find, repl))
            r = subprocess.run([sys.executable, inside(RUNNER)], capture_output=True, text=True)
        finally:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path])
        fired = [l.strip()[5:].strip() for l in r.stdout.split('\n') if l.startswith('FAIL')]
        if r.returncode == 0:
            print('  %-5s %-80s %s' % ('GREEN', why, 'NOT CAUGHT'))
            bad += 1
        elif fired:
            print('  %-5s %-80s %s' % ('red', why, 'caught by: ' + fired[0][:52]))
        else:
            print('  %-5s %-80s %s' % ('red', why,
                  'caught, but by a non-zero exit with no check named - a crash is not a catch'))
            loose += 1
    print()
    if bad:
        print('%d MUTATIONS SURVIVED OR SKIPPED' % bad)
    elif loose:
        print('every mutation was caught, but %d only by a crash' % loose)
    else:
        print('every mutation was caught, each by a named check')
    return 1 if bad or loose else 0


if __name__ == '__main__':
    sys.exit(main())
