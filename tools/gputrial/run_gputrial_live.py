#!/usr/bin/env python3
"""GPU renderer trial in the live client (DeathPlateau-Bugs#130, step 2): the real client logged in to a
local engine, its 3D scene drawn by OpenGL every frame and the interface drawn on top. A prototype,
not a test suite and not part of the client or the player jar.

Needs an engine running locally on CourseCam's ports, from the engine checkout:

    NODE_PORT=43694 WEB_PORT=8694 WEB_MANAGEMENT_PORT=8794 npx tsx src/app.ts

then, from this repository, with the client jar built (./gradlew build):

    python3 tools/gputrial/run_gputrial_live.py OUT_DIR [x z level [yaw pitch zoom]]

The login key's public modulus is read from the engine's data/config/login-rsa.pem (the engine's
own, never made or changed here). Writes, per sampled frame, the software scene, the GPU scene, the
difference and the whole client window, and prints how close they are and what each frame cost.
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
import run_gputrial  # noqa: E402  (after the sys.path lines, necessarily)
import enginecheck  # noqa: E402

JAR = os.path.join(ROOT, 'build/libs/rs2client-dev.jar')
ENGINE = os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Engine')
PORT, WEBPORT = 43694, 8694


def modulus(engine):
    script = ("const k=require('crypto').createPrivateKey(require('fs').readFileSync('data/config/login-rsa.pem'));"
              "console.log(BigInt('0x'+Buffer.from(k.export({format:'jwk'}).n,'base64url').toString('hex')).toString())")
    return subprocess.run(['node', '-e', script], cwd=engine, capture_output=True, text=True, check=True).stdout.strip()


def main():
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    out = os.path.abspath(sys.argv[1])
    rest = sys.argv[2:]
    x, z, level = (rest[0:3] if len(rest) >= 3 else ['3213', '3428', '0'])
    yaw, pitch, zoom = (rest[3:6] if len(rest) >= 6 else ['0', '300', '600'])
    engine = os.environ.get('DP_ENGINE', ENGINE)
    enginecheck.require(PORT, WEBPORT, engine, suite='run_gputrial_live')
    if not os.path.exists(JAR):
        raise SystemExit('run_gputrial_live: no %s - run ./gradlew build first' % JAR)
    jars = run_gputrial.lwjgl_jars()
    work = tempfile.mkdtemp(prefix='gputrial-live')
    classes = os.path.join(work, 'classes')
    os.makedirs(classes)
    cp = os.pathsep.join([JAR] + jars)
    sources = [os.path.join(HERE, 'GpuTerrainTrial.java'), os.path.join(HERE, 'GpuLiveTrial.java'),
               os.path.join(ROOT, 'tools/clienttests/WorldMapRender.java'),
               os.path.join(ROOT, 'tools/clienttests/CourseCam.java')]
    r = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-cp', cp, '-d', classes] + sources,
                       capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stderr[-4000:])
        raise SystemExit('run_gputrial_live: does not compile')
    os.makedirs(out, exist_ok=True)
    home = os.path.join(os.path.dirname(out), 'gputrial_home')   # the client's cache, kept between runs
    os.makedirs(home, exist_ok=True)
    launcher = []
    if os.name != 'nt' and sys.platform != 'darwin' and not os.environ.get('DISPLAY'):
        launcher = ['xvfb-run', '-a', '-s', '-screen 0 1280x1024x24']
    cmd = launcher + ['java', '--add-opens', 'java.base/java.lang=ALL-UNNAMED',
                      '-Dshots.rsan=' + modulus(engine), '-Dlostcity.host=127.0.0.1',
                      '-Dlostcity.port=%d' % PORT, '-Dlostcity.webport=%d' % WEBPORT, '-Duser.home=' + home,
                      '-Dorg.lwjgl.system.SharedLibraryExtractPath=' + os.path.join(work, 'natives')]
    cmd += [a for a in os.environ.get('TRIAL_JAVA_OPTS', '').split() if a]
    cmd += [
                      '-cp', cp + os.pathsep + classes, 'GpuLiveTrial', out, 'gpu%d' % (int(time.time()) % 100000),
                      x, z, level, yaw, pitch, zoom, os.environ.get('CAPTURES', '4')]
    return subprocess.run(cmd, cwd=out).returncode


if __name__ == '__main__':
    sys.exit(main())
