#!/usr/bin/env python3
"""HD scene (DeathPlateau-Bugs#146, phase 1): what the GPU scene hands the HD shader - normals, unlit
colours, baked shadows - and the sun's view, the HD shader's text and the HD plugin's light,
checked without a graphics card. See HdSceneTest.java.

    python3 tools/clienttests/run_hdscenetest.py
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
        print('run_hdscenetest: SKIP - needs javac and java on PATH')
        return 2
    if not os.path.isfile(JAR):
        print('run_hdscenetest: SKIP - no %s (LWJGL); run ./gradlew build first' % os.path.relpath(JAR, ROOT))
        return 2
    bad = 0
    work = tempfile.mkdtemp(prefix='hdscene')
    try:
        # The client's own classes from the source too, ahead of the jar's on the class path.
        build = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', work, '-cp', JAR,
                                '-sourcepath', GPU_SRC + os.pathsep + SRC + os.pathsep + LAUNCHER_SRC,
                                os.path.join(GPU_SRC, 'jagex2/client/plugin/builtin/GpuScene.java'),
                                os.path.join(GPU_SRC, 'jagex2/client/plugin/builtin/GpuPlugin.java'),
                                os.path.join(GPU_SRC, 'jagex2/client/plugin/builtin/HdPlugin.java'),
                                os.path.join(HERE, 'HdDataTest.java'),
                                os.path.join(HERE, 'HdSceneTest.java')], capture_output=True, text=True)
        if build.returncode != 0:
            print(build.stderr[-4000:])
            print('FAIL  HdSceneTest compiles')
            return 1
        # A home of its own: the draw distance checks save the Display settings, as F9 does.
        home = os.path.join(work, 'home')
        os.makedirs(home)
        # the generator's sorting, by the names it sorts (no content needed)
        sys.path.insert(0, os.path.join(ROOT, 'tools/hd'))
        import make_spotanim_lights as spot
        sys.path.pop(0)
        want = {'firestrike_travel': 'f', 'ice_arrow_travel': 'c', 'teleport_casting': 't', 'telegrab_casting': '.',
                'windstrike_travel': '.', 'ibanblast_travel': 'i', 'saradomin_lightning': 'l', 'sp_attackglow_red': 'r'}
        wrong = dict((n, spot.kind(n)) for n in want if spot.kind(n) != want[n])
        if wrong:
            print('FAIL  the spell lights sort each name by its words (' + repr(wrong) + ')')
            print('run_hdscenetest: FAIL')
            return 1
        print('ok    the spell lights sort each name by its words: fire, ice, teleport, Iban, lightning, a red glow; Telegrab and wind none')
        # the spell lights' table against the content's names, where the content is beside this repo
        gen = subprocess.run([sys.executable, os.path.join(ROOT, 'tools/hd/make_spotanim_lights.py'), '--check'],
                             capture_output=True, text=True)
        if gen.returncode == 1:
            print('FAIL  the spell lights are up to date with the content (' + gen.stdout.strip() + ')')
            print('run_hdscenetest: FAIL')
            return 1
        print('ok    the spell lights are up to date with the content' if gen.returncode == 0
              else 'ok    the spell lights: no content beside this repo to check them against')
        run = subprocess.run([java, '-Djava.awt.headless=true', '-Duser.home=' + home, '-Dclient.root=' + ROOT,
                              '-cp', work + os.pathsep + JAR, 'HdSceneTest'],
                             capture_output=True, text=True, timeout=300, cwd=work)
        sys.stdout.write(run.stdout)
        if run.returncode != 0 and 'FAIL' not in run.stdout:
            print(run.stderr[-4000:])
            print('FAIL  HdSceneTest crashed')
        if run.returncode != 0:
            bad += 1
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print('run_hdscenetest: %s' % ('PASS' if bad == 0 else 'FAIL'))
    return 0 if bad == 0 else 1


if __name__ == '__main__':
    sys.exit(main())
