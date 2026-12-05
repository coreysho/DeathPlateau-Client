#!/usr/bin/env python3
"""GPU scene ground (DeathPlateau-Bugs#142): the ground the GPU plugin builds stands where the
software renderer draws it - the Lumbridge bridge's walkway above the river, not under it. And when
the game thread's half of a frame throws, the player is told why drawing stopped (DeathPlateau-Bugs#137).
And a face of alpha 1, which the game draws opaque, is drawn solid - not sorted and sent again every
frame, which is what made the Wilderness Slayer Cave lag with the GPU plugin on.

See GpuSceneTest.java for the why. GpuScene is compiled from the source (so a change to it is what
is tested) against the client jar for LWJGL; nothing here opens a window or touches OpenGL.

    python3 tools/clienttests/run_gpuscenetest.py
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAR = os.path.join(ROOT, 'build/libs/rs2client-dev.jar')
GPU_SRC = os.path.join(ROOT, 'src/gpu/java')
SRC = os.path.join(ROOT, 'src/main/java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')
PLUGIN = os.path.join(GPU_SRC, 'jagex2/client/plugin/builtin/GpuPlugin.java')


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        print('run_gpuscenetest: SKIP - needs javac and java on PATH')
        return 2
    if not os.path.isfile(JAR):
        print('run_gpuscenetest: SKIP - no %s (LWJGL); run ./gradlew build first' % os.path.relpath(JAR, ROOT))
        return 2
    bad = 0
    # The reason GpuHost keeps only reaches the player if the plugin's "drawing stopped" asks for it.
    with open(PLUGIN, encoding='utf-8') as f:
        plugin = f.read()
    ok = 'Throwable why = p.failed != null ? p.failed : GpuHost.lastFailure();' in plugin
    print(('ok    ' if ok else 'FAIL  ') + 'GpuPlugin says why drawing stopped, whichever thread it stopped on')
    bad += 0 if ok else 1
    # The frame's players and NPCs go to the scene as actors, so their face priorities get an actor's step
    # (DeathPlateau-Bugs#190: a skill cape's picture on the back).
    with open(os.path.join(GPU_SRC, 'jagex2/client/plugin/builtin/GpuScene.java'), encoding='utf-8') as f:
        scene = f.read()
    ok = 'e.field80, e.field81, e.field78, e.field77, e.field79, e.field80 instanceof jagex2.dash3d.ClientEntity);' in scene
    print(('ok    ' if ok else 'FAIL  ') + "the frame's players and NPCs are drawn as actors")
    bad += 0 if ok else 1
    work = tempfile.mkdtemp(prefix='gpuscene')
    try:
        # The client's own classes from the source too, ahead of the jar's on the class path.
        build = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', work, '-cp', JAR,
                                '-sourcepath', GPU_SRC + os.pathsep + SRC + os.pathsep + LAUNCHER_SRC,
                                os.path.join(GPU_SRC, 'jagex2/client/plugin/builtin/GpuScene.java'),
                                os.path.join(GPU_SRC, 'jagex2/client/plugin/builtin/GpuPlugin.java'),
                                os.path.join(HERE, 'GpuSceneTest.java')], capture_output=True, text=True)
        if build.returncode != 0:
            print(build.stderr[-4000:])
            print('FAIL  GpuSceneTest compiles')
            return 1
        # A home of its own: the draw distance checks save the Display settings, as F9 does.
        home = os.path.join(work, 'home')
        os.makedirs(home)
        run = subprocess.run([java, '-Djava.awt.headless=true', '-Duser.home=' + home, '-cp', work + os.pathsep + JAR, 'GpuSceneTest'],
                             capture_output=True, text=True, timeout=300, cwd=work)
        sys.stdout.write(run.stdout)
        if run.returncode != 0 and 'FAIL' not in run.stdout:
            print(run.stderr[-4000:])
            print('FAIL  GpuSceneTest crashed')
        if run.returncode != 0:
            bad += 1
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print('run_gpuscenetest: %s' % ('PASS' if bad == 0 else 'FAIL'))
    return 0 if bad == 0 else 1


if __name__ == '__main__':
    sys.exit(main())
