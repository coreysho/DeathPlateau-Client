#!/usr/bin/env python3
"""GPU scene ground (DeathPlateau-Bugs#142): the ground the GPU plugin builds stands where the
software renderer draws it - the Lumbridge bridge's walkway above the river, not under it.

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


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        print('run_gpuscenetest: SKIP - needs javac and java on PATH')
        return 2
    if not os.path.isfile(JAR):
        print('run_gpuscenetest: SKIP - no %s (LWJGL); run ./gradlew build first' % os.path.relpath(JAR, ROOT))
        return 2
    bad = 0
    work = tempfile.mkdtemp(prefix='gpuscene')
    try:
        # The client's own classes from the source too, ahead of the jar's on the class path.
        build = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', work, '-cp', JAR,
                                '-sourcepath', GPU_SRC + os.pathsep + SRC + os.pathsep + LAUNCHER_SRC,
                                os.path.join(GPU_SRC, 'jagex2/client/plugin/builtin/GpuScene.java'),
                                os.path.join(HERE, 'GpuSceneTest.java')], capture_output=True, text=True)
        if build.returncode != 0:
            print(build.stderr[-4000:])
            print('FAIL  GpuSceneTest compiles')
            return 1
        run = subprocess.run([java, '-Djava.awt.headless=true', '-cp', work + os.pathsep + JAR, 'GpuSceneTest'],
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
