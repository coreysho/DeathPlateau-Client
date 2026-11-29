#!/usr/bin/env python3
"""Pick only (DeathPlateau-Bugs#131, phase 4): with the GPU plugin drawing the scene, the software
renderer still works out menus and clicks but paints nothing.

WHY IT MATTERS. Menu entries and the clicked tile come from World3D.draw - Model.method381/382 hit-
test every projected face against the mouse, World3D.method318 every ground triangle - and never
from painted pixels. So when the GPU plugin is drawing the scene, Client.drawScene sets
Pix3D.pickOnly around World3D.draw and the three triangle fillers return straight away. Two things
can go wrong, and this asks after both:

  - A PICK THAT DEPENDS ON PAINTING. If any hit test ever came to read the frame (or a filler did
    picking of its own), pick-only menus would quietly lose entries. PickOnlyTest builds a scene by
    hand - a field of ground tiles and one cube, no cache needed - and draws it both ways from the
    same camera at 672 mouse points: tile and models picked must agree at every one.
  - THE FLAG LEAKING. The fillers also draw every interface model - item icons, chat heads - so the
    flag must be set around that one World3D.draw call and nowhere else, and reset in a finally. That
    half is read from the source: Client.java must set it once, just before scene.draw, from
    GpuHost.drawsScene(), with the reset in a finally right after; nothing else may set it true.

Textures: a textured face drawn pick-only still marks the texture used this frame, which is what
Client.updateTextures reads to keep water and lava moving in the GPU's picture.

The live half - the same frame drawn painted and pick-only in a real logged-in client with the GPU
plugin on - is tools/gputrial/run_gpuplugin_live.py, which needs a display and an engine.

    python3 tools/clienttests/run_pickonlytest.py
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')
CLIENT = os.path.join(SRC, 'jagex2/client/Client.java')

SET = '\t\tPix3D.pickOnly = GpuHost.installed() && GpuHost.drawsScene();\n'
AROUND = (SET + '\t\ttry {\n'
          '\t\t\tthis.scene.draw(this.cameraX, var4, this.cameraY, this.cameraZ, this.cameraYaw, this.cameraPitch);\n'
          '\t\t} finally {\n'
          '\t\t\tPix3D.pickOnly = false;\n'
          '\t\t}\n')


def source_checks():
    bad = 0
    with open(CLIENT, encoding='utf-8', newline='') as f:
        client = f.read().replace('\r\n', '\n')

    def check(what, ok):
        nonlocal bad
        print(('ok    ' if ok else 'FAIL  ') + what)
        bad += 0 if ok else 1

    check('Client.drawScene sets pick-only from the GPU plugin, around World3D.draw, and resets it in a finally',
          client.count(AROUND) == 1)
    sets = []
    for dirpath, _dirs, files in os.walk(SRC):
        for name in files:
            if name.endswith('.java'):
                with open(os.path.join(dirpath, name), encoding='utf-8', errors='replace') as f:
                    for line in f:
                        if re.search(r'pickOnly\s*=(?!=)', line) and 'Pix3D.java' not in name:
                            sets.append((name, line.strip()))
    want = [('Client.java', SET.strip()), ('Client.java', 'Pix3D.pickOnly = false;')]
    check('nothing else in the client sets pick-only (found: %s)' % '; '.join('%s: %s' % s for s in sets),
          sorted(sets) == sorted(want))
    return bad


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        print('run_pickonlytest: SKIP - needs javac and java on PATH')
        return 2
    bad = source_checks()
    work = tempfile.mkdtemp(prefix='pickonly')
    try:
        build = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', work, '-sourcepath', SRC + os.pathsep + LAUNCHER_SRC,
                                os.path.join(HERE, 'PickOnlyTest.java')], capture_output=True, text=True)
        if build.returncode != 0:
            print(build.stderr[-4000:])
            print('FAIL  PickOnlyTest does not compile')
            return 1
        run = subprocess.run([java, '-Djava.awt.headless=true', '-cp', work, 'PickOnlyTest'], capture_output=True, text=True,
                             timeout=300)
        sys.stdout.write(run.stdout)
        if run.returncode != 0 and 'FAIL' not in run.stdout:
            print(run.stderr[-4000:])
            print('FAIL  PickOnlyTest crashed')
        if run.returncode != 0:
            bad += 1
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print('run_pickonlytest: %s' % ('PASS' if bad == 0 else 'FAIL'))
    return 0 if bad == 0 else 1


if __name__ == '__main__':
    sys.exit(main())
