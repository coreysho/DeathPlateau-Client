#!/usr/bin/env python3
"""GPU renderer trial (DeathPlateau-Bugs#130): the client's terrain drawn by OpenGL beside the software
renderer. A prototype, not a test suite and not part of the client or the player jar.

    python3 tools/gputrial/run_gputrial.py [out_dir] [square_x,square_z [yaw pitch height]]

Needs javac/java, a packed cache in ../DeathPlateau-Engine/data/pack (or DP_PACK), and on a machine
with no display xvfb-run plus Mesa. LWJGL is downloaded from Maven Central into
~/.cache/deathplateau/lwjgl and checked against Maven's SHA-1 for each jar; it is never committed.

Writes software.png, gpu.png and diff.png and prints how close they are. A last argument of
"terrain" leaves the scenery out, as step 1 did. TRIAL_JAVA_OPTS passes extra JVM options.
"""
import hashlib
import os
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
LWJGL_VERSION = '3.3.4'
LWJGL = ['lwjgl', 'lwjgl-glfw', 'lwjgl-opengl']
NATIVES = {'linux': 'natives-linux', 'win32': 'natives-windows', 'darwin': 'natives-macos'}
CACHE = os.path.join(os.path.expanduser('~'), '.cache', 'deathplateau', 'lwjgl', LWJGL_VERSION)
PACKS = [os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Engine/data/pack'),
         os.path.join(os.path.dirname(ROOT), 'Engine-TS/data/pack')]


def fetch(url, retries=5):
    for attempt in range(retries):
        try:
            with urllib.request.urlopen(url, timeout=60) as r:
                return r.read()
        except Exception as error:  # Maven Central answers 429 to bursts: back off and try again
            if attempt == retries - 1:
                raise SystemExit('run_gputrial: could not download %s: %s' % (url, error))
            time.sleep(5 * (attempt + 1))


def lwjgl_jars():
    os.makedirs(CACHE, exist_ok=True)
    native = NATIVES.get(sys.platform if sys.platform != 'linux2' else 'linux')
    jars = []
    for artifact in LWJGL:
        for classifier in ('', '-' + native):
            name = '%s-%s%s.jar' % (artifact, LWJGL_VERSION, classifier)
            path = os.path.join(CACHE, name)
            if not os.path.exists(path):
                base = 'https://repo1.maven.org/maven2/org/lwjgl/%s/%s/%s' % (artifact, LWJGL_VERSION, name)
                data = fetch(base)
                want = fetch(base + '.sha1').decode().split()[0].strip()
                got = hashlib.sha1(data).hexdigest()
                if got != want:
                    raise SystemExit('run_gputrial: %s does not match Maven\'s SHA-1' % name)
                with open(path, 'wb') as f:
                    f.write(data)
            jars.append(path)
    return jars


def main():
    out = os.path.abspath(sys.argv[1]) if len(sys.argv) > 1 else os.path.join(tempfile.gettempdir(), 'gputrial')
    view = sys.argv[2:] or ['50,50']
    pack = os.environ.get('DP_PACK') or next((p for p in PACKS if os.path.exists(os.path.join(p, 'main_file_cache.dat'))), None)
    if not pack:
        raise SystemExit('run_gputrial: no packed cache - build the engine pack, or set DP_PACK')
    jars = lwjgl_jars()
    cp = os.pathsep.join(jars)
    work = tempfile.mkdtemp(prefix='gputrial')
    try:
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        sources = [os.path.join(HERE, 'GpuTerrainTrial.java'),
                   os.path.join(ROOT, 'tools/clienttests/WorldMapRender.java')]
        for top in (os.path.join(ROOT, 'src/main/java'), os.path.join(ROOT, 'launcher/src')):
            for root, _, files in os.walk(top):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        r = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-cp', cp, '-d', classes] + sources,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_gputrial: does not compile')
        launcher = []
        if os.name != 'nt' and sys.platform != 'darwin' and not os.environ.get('DISPLAY') and shutil.which('xvfb-run'):
            launcher = ['xvfb-run', '-a', '-s', '-screen 0 1024x768x24']
        cmd = launcher + ['java'] + [a for a in os.environ.get('TRIAL_JAVA_OPTS', '').split() if a] + ['-Dorg.lwjgl.system.SharedLibraryExtractPath=' + os.path.join(work, 'natives'),
                          '-cp', cp + os.pathsep + classes, 'jagex2.client.GpuTerrainTrial', pack, out] + view
        return subprocess.run(cmd).returncode
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
