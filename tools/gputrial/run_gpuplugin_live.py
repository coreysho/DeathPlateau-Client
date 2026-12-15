#!/usr/bin/env python3
"""The built-in GPU plugin in a real window (DeathPlateau-Bugs#131): the client logged in to a local
engine, the plugin switched on, and the screen compared with the frame the client handed over, in
the fixed and the resizable layouts; then switched off again.

Needs the engine running locally (see run_gputrial_live.py) and the client jar built with
./gradlew build, which now carries LWJGL and the plugin.

    python3 tools/gputrial/run_gpuplugin_live.py OUT_DIR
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
    engine = os.environ.get('DP_ENGINE', run_gputrial_live.ENGINE)
    enginecheck.require(run_gputrial_live.PORT, run_gputrial_live.WEBPORT, engine, suite='run_gpuplugin_live')
    work = tempfile.mkdtemp(prefix='gpuplugin-live')
    classes = os.path.join(work, 'classes')
    os.makedirs(classes)
    r = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-cp', JAR, '-d', classes,
                        os.path.join(HERE, 'GpuPluginLive.java'), os.path.join(ROOT, 'tools/clienttests/CourseCam.java')],
                       capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stderr[-4000:])
        raise SystemExit('run_gpuplugin_live: does not compile')
    os.makedirs(out, exist_ok=True)
    home = os.path.join(work, 'home')                 # a fresh profile, so the plugin starts off
    os.makedirs(home)
    launcher = []
    if os.name != 'nt' and sys.platform != 'darwin' and not os.environ.get('DISPLAY'):
        launcher = ['xvfb-run', '-a', '-s', '-screen 0 1280x1024x24']
    # GPU_LIVE_OPTS: extra -D settings for the harness, e.g. -Dgpu.startOn=true to start the client
    # with the plugin already saved on.
    extra = os.environ.get('GPU_LIVE_OPTS', '').split()
    # GPU_LIVE_USER: log in as this account instead of a new one each run - a new account is still
    # on Tutorial Island until its second login, so pictures of worn items need the same name twice
    user = os.environ.get('GPU_LIVE_USER') or 'gpuplug%d' % (int(time.time()) % 100000)
    cmd = launcher + ['java', '--add-opens', 'java.base/java.lang=ALL-UNNAMED'] + extra + [
                      '-Dshots.rsan=' + run_gputrial_live.modulus(engine), '-Dlostcity.host=127.0.0.1',
                      '-Dlostcity.port=%d' % run_gputrial_live.PORT, '-Dlostcity.webport=%d' % run_gputrial_live.WEBPORT,
                      '-Duser.home=' + home, '-Dorg.lwjgl.system.SharedLibraryExtractPath=' + os.path.join(work, 'natives'),
                      '-cp', JAR + os.pathsep + classes, 'GpuPluginLive', out, user]
    return subprocess.run(cmd, cwd=out).returncode


if __name__ == '__main__':
    sys.exit(main())
