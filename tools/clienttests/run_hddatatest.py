#!/usr/bin/env python3
"""HD data (DeathPlateau-Bugs#146, phase 1): the unlit colours the HD plugin lights by itself are kept
where the client used to throw them away - models' faceColourUnlit, and World3D's unlit ground
tables - without changing what the software renderer does. See HdDataTest.java.

    python3 tools/clienttests/run_hddatatest.py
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



def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        print('run_hddatatest: SKIP - needs javac and java on PATH')
        return 2
    bad = 0
    work = tempfile.mkdtemp(prefix='hddata')
    try:
        build = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', work, '-sourcepath', SRC + os.pathsep + LAUNCHER_SRC,
                                os.path.join(HERE, 'HdDataTest.java')], capture_output=True, text=True)
        if build.returncode != 0:
            print(build.stderr[-4000:])
            print('FAIL  HdDataTest does not compile')
            return 1
        run = subprocess.run([java, '-Djava.awt.headless=true', '-cp', work, 'HdDataTest'], capture_output=True, text=True,
                             timeout=300)
        sys.stdout.write(run.stdout)
        if run.returncode != 0 and 'FAIL' not in run.stdout:
            print(run.stderr[-4000:])
            print('FAIL  HdDataTest crashed')
        if run.returncode != 0:
            bad += 1
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print('run_hddatatest: %s' % ('PASS' if bad == 0 else 'FAIL'))
    return 0 if bad == 0 else 1


if __name__ == '__main__':
    sys.exit(main())
