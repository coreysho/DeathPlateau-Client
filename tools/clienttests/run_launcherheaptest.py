#!/usr/bin/env python3
"""Checks the launcher's memory for a 32-bit Java: launcher/src/lostcity/Launcher.java heapFlag and
javaAccepts, driven by LauncherHeapTest.java.

WHY IT MATTERS. Started with no -Xmx, a 32-bit Java gives the game 256 MB, and players on one saw
"GPU: drawing stopped - not enough memory" (30 Nov 2026). The launcher now asks for the most of
1024, 768 and 512 MB that the Java will start with, and nothing on a 64-bit Java. What it proves:
the choice for each kind of Java, that a size the Java refuses is never used (the game would not
start), and that the real try against a real Java tells a size that starts from one that does not.

    python3 tools/clienttests/run_launcherheaptest.py
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'launcher', 'src')
TEST = os.path.join(HERE, 'LauncherHeapTest.java')


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        print('run_launcherheaptest: SKIP - needs javac and java on PATH')
        return 2
    work = tempfile.mkdtemp(prefix='launcherheap')
    try:
        srcs = [os.path.join(b, f) for b, _, fs in os.walk(SRC) for f in fs if f.endswith('.java')]
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', work] + srcs + [TEST], capture_output=True, text=True)
        if r.returncode != 0:
            print('FAIL  LauncherHeapTest compiles\n' + (r.stdout + r.stderr).strip())
            print('run_launcherheaptest: FAIL')
            return 1
        r = subprocess.run([java, '-Djava.awt.headless=true', '-cp', work, 'lostcity.LauncherHeapTest'],
                           capture_output=True, text=True, timeout=120)
        print(r.stdout.strip())
        if r.returncode != 0:
            print(r.stderr.strip()[-2000:])
        print('run_launcherheaptest: ' + ('PASS' if r.returncode == 0 else 'FAIL'))
        return 0 if r.returncode == 0 else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
