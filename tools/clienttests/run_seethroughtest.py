#!/usr/bin/env python3
"""The see-through byte (DeathPlateau-Bugs#131): translucent draws over the GPU plugin's scene let the
scene through, and with the plugin off they draw exactly as they always have.

WHY. With the GPU plugin on, the client leaves the viewport as GpuHost.HOLE (0xFF000000) and the
presenter shows the GPU's scene wherever a pixel's top byte is set, by that much. A translucent box,
line, sprite, letter or panel blended over the viewport used to blend with HOLE's black, so a
plugin's info panel or a see-through interface came out as a dark slab over the scene. Each blend now
keeps the share of the scene that shows through it in the top byte (Pix2D.seeThrough), and the
presenter adds that share of the scene back.

THE OTHER HALF IS THAT NOTHING ELSE CHANGES. With the plugin off no pixel has a top byte, so every
blend must give the colour it always gave and leave the top byte 0. Two of them did not leave it
0 even before: Pix32.transPlot and PixFont's translucent letters shifted a negative sum with >>,
filling the top byte with ones from red 128 up - nothing in software, a hole in the GPU's picture.
And java.awt.Color.getRGB() sets the top byte, so OverlayGraphics drops it from a plugin's colours.

SeeThroughTest runs each blend over 3000 random colours and alphas, over an ordinary pixel and over
HOLE. The live half - a translucent box over the real GPU scene, on the real screen - is
tools/gputrial/run_gpuplugin_live.py.

    python3 tools/clienttests/run_seethroughtest.py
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


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        print('run_seethroughtest: SKIP - needs javac and java on PATH')
        return 2
    work = tempfile.mkdtemp(prefix='seethrough')
    try:
        # Client and OverlayGraphics by name: the test reaches them by reflection, so -sourcepath
        # alone would not compile them.
        build = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', work, '-sourcepath', SRC + os.pathsep + LAUNCHER_SRC,
                                os.path.join(HERE, 'SeeThroughTest.java'), os.path.join(SRC, 'jagex2/client/Client.java'),
                                os.path.join(SRC, 'jagex2/client/plugin/OverlayGraphics.java')], capture_output=True, text=True)
        if build.returncode != 0:
            print(build.stderr[-4000:])
            print('FAIL  SeeThroughTest does not compile')
            return 1
        run = subprocess.run([java, '-Djava.awt.headless=true', '-cp', work, 'SeeThroughTest'], capture_output=True, text=True,
                             timeout=300)
        sys.stdout.write(run.stdout)
        if run.returncode != 0 and 'FAIL' not in run.stdout:
            print(run.stderr[-4000:])
            print('FAIL  SeeThroughTest crashed')
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print('run_seethroughtest: %s' % ('PASS' if run.returncode == 0 else 'FAIL'))
    return 0 if run.returncode == 0 else 1


if __name__ == '__main__':
    sys.exit(main())
