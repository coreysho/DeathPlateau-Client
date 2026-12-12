#!/usr/bin/env python3
"""Frame times with the GPU and HD plugins off and on, in a real window (GpuLagProbe.java).

Needs the engine running locally on CourseCam's ports (see run_gputrial_live.py) and the client jar
built with ./gradlew jar. Runs on a Java 9 or later (the harness opens java.lang to reflection).

    python3 tools/gputrial/run_gpulag.py OUT_DIR [label]

Settings, as -D options in GPU_LAG_OPTS: lag.seconds (10), lag.places (name:x:z,...), lag.modes
(off,gpu,gpu+hd), lag.w / lag.h (765x503), lag.mode (0 fixed, 1 and 2 resizable), lag.distance.
Appends one line per place and mode to OUT_DIR/gpulag-table.txt.
"""
import os
import subprocess
import sys
import tempfile
import time

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.join(ROOT, 'tools/clienttests'))
import run_gputrial_live  # noqa: E402
import enginecheck  # noqa: E402

JAR = os.path.join(ROOT, 'build/libs/rs2client-dev.jar')


def main():
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    out = os.path.abspath(sys.argv[1])
    label = sys.argv[2] if len(sys.argv) > 2 else 'run'
    engine = os.environ.get('DP_ENGINE', run_gputrial_live.ENGINE)
    enginecheck.require(run_gputrial_live.PORT, run_gputrial_live.WEBPORT, engine, suite='run_gpulag')
    work = tempfile.mkdtemp(prefix='gpulag')
    classes = os.path.join(work, 'classes')
    os.makedirs(classes)
    javac = os.environ.get('JAVAC', 'javac')
    java = os.environ.get('JAVA', 'java')
    r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', JAR, '-d', classes,
                        os.path.join(HERE, 'GpuLagProbe.java'), os.path.join(ROOT, 'tools/clienttests/CourseCam.java')],
                       capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stderr[-4000:])
        raise SystemExit('run_gpulag: does not compile')
    os.makedirs(out, exist_ok=True)
    home = os.path.join(out, 'home')                  # kept between runs: a warm cache
    os.makedirs(home, exist_ok=True)
    extra = os.environ.get('GPU_LAG_OPTS', '').split()
    cmd = [java, '--add-opens', 'java.base/java.lang=ALL-UNNAMED'] + extra + [
        '-Dlag.label=' + label,
        '-Dshots.rsan=' + run_gputrial_live.modulus(engine), '-Dlostcity.host=localhost',
        '-Dlostcity.port=%d' % run_gputrial_live.PORT, '-Dlostcity.webport=%d' % run_gputrial_live.WEBPORT,
        '-Duser.home=' + home, '-Dorg.lwjgl.system.SharedLibraryExtractPath=' + os.path.join(work, 'natives'),
        '-cp', JAR + os.pathsep + classes, 'GpuLagProbe', out, 'gpulag%d' % (int(time.time()) % 100000)]
    return subprocess.run(cmd, cwd=out).returncode


if __name__ == '__main__':
    sys.exit(main())
