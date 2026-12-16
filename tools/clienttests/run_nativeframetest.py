#!/usr/bin/env python3
"""Does the client's window behave like a Windows program's? (NativeFrameTest.java)

On Windows the client's window is a real decorated window with our title bar in its caption's
place (NativeFrame, NativeChrome), so Aero Snap, Win+Arrow, the taskbar and the window menu work
as they do for any program. This opens the real window and asks it what the desktop asks: its
styles, and what is under points of the bar, the buttons, the game and the top edge (WM_NCHITTEST);
then maximises it, works the sidebar's chevron both ways, and presses a title-bar button.

Windows only, and against the built jar, because NativeChrome needs LWJGL (./gradlew jar first).
Anywhere else it says so and returns 2, as a suite that could not run.

    python3 tools/clienttests/run_nativeframetest.py
"""
import glob
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
TEST = os.path.join(HERE, 'NativeFrameTest.java')


def main():
    if os.name != 'nt':
        print('not Windows: the native frame is Windows-only, so there is nothing to ask - skipped')
        return 2
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        print('needs javac and java on PATH - skipped')
        return 2
    jars = [j for j in glob.glob(os.path.join(ROOT, 'build', 'libs', '*.jar')) if not j.endswith('.rel.jar')]
    if not jars:
        print('no built client jar in build/libs (./gradlew jar) - skipped')
        return 2
    jar = max(jars, key=os.path.getmtime)

    work = tempfile.mkdtemp(prefix='nativeframetest')
    try:
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', jar, '-d', work, TEST],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_nativeframetest: the test does not compile against ' + jar)
        home = os.path.join(work, 'home')
        os.makedirs(home)
        r = subprocess.run([java, '-Dfile.encoding=UTF-8', '-Duser.home=' + home,
                            '-Dlostcity.cachedir=' + home,
                            '-cp', os.pathsep.join([work, jar]), 'jagex2.client.NativeFrameTest'],
                           capture_output=True, text=True, cwd=work, timeout=300)
        lines = [l for l in r.stdout.split('\n') if l.strip() and not l.startswith('[')]
        print('against ' + os.path.relpath(jar, ROOT))
        for line in lines:
            print(line)
        if r.returncode != 0 and not any(l.startswith('FAIL') for l in lines):
            print(r.stderr[-4000:])
        return 0 if r.returncode == 0 else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
