#!/usr/bin/env python3
"""The Mage Training Arena plugin in the real arena, from the real client logged in to a LOCAL
server. Nothing is stubbed: ResizableShots.java's "mta" mode stands a throwaway account in the
Alchemists' Playground and searches a cupboard through the client's own right-click menu until the
plugin has pinned the room's rotation, then logs in again on a Telekinetic maze's casting square,
where the server puts the maze's statue back, and the solver draws.

What it checks, from the plugin's own state:
  - the alchemy clock is pinned from the cupboards' readings alone (the arena sends no timer)
  - the plugin finds the maze it is in and the statue standing in it

Set up exactly as run_resizableshots.py describes (an engine on its own ports, members on, and that
engine's login key's modulus in a file):

    python3 tools/clienttests/run_mtashots.py --rsan rsan.txt --out shots/mta

It writes <out>/mta_alchemy.png, <out>/mta_telekinetic.png and mta.log. It builds nothing: it runs
build/libs/rs2client-dev.jar (gradlew build first), or --jar.
"""
import argparse
import os
import random
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAR = os.path.join(ROOT, 'build/libs/rs2client-dev.jar')

# The Alchemists' Playground, on the square the boots' cupboard is searched from (it faces north).
ALCH = '2,52,150,32,33'
# Maze 1's south side, so the whole maze is north of the camera's centre.
MAZE = '0,52,151,15,10'


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--rsan', required=True)
    ap.add_argument('--out', required=True)
    ap.add_argument('--jar', help='client jar to drive (default build/libs/rs2client-dev.jar)')
    ap.add_argument('--port', type=int, default=43694)
    ap.add_argument('--webport', type=int, default=8694)
    ap.add_argument('--width', type=int, default=1280)
    ap.add_argument('--height', type=int, default=800)
    ap.add_argument('--alch', default=ALCH)
    ap.add_argument('--maze', default=MAZE)
    ap.add_argument('--titlewait', type=int, default=600,
                    help='seconds to wait for the title screen; a first run fills an empty file store')
    a = ap.parse_args()
    jar = os.path.abspath(a.jar) if a.jar else JAR
    out = os.path.abspath(a.out)
    os.makedirs(out, exist_ok=True)
    rsan = open(a.rsan).read().strip()
    classes = os.path.join(out, 'classes')
    os.makedirs(classes, exist_ok=True)
    r = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-cp', jar, '-d', classes,
                        os.path.join(HERE, 'ResizableShots.java')], capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stdout + r.stderr)
        return 1

    user = 'mta%04d' % random.randint(0, 9999)
    # Its own cache, beside --out rather than in it, so a second run starts with the world filled in.
    home = os.path.join(os.path.dirname(out), 'home_mta')
    os.makedirs(home, exist_ok=True)
    print('%dx%d as %s' % (a.width, a.height, user))
    # and its own file store, not the shared c:/.file_store_33 another run may be filling for a
    # different server's pack
    cache = os.path.join(home, 'cache')
    cmd = ['java', '-Dfile.encoding=UTF-8', '-Dlostcity.cachedir=' + cache, '-Dshots.rsan=' + rsan,
           '-Dlostcity.host=127.0.0.1',
           '-Dlostcity.port=%d' % a.port, '-Dlostcity.webport=%d' % a.webport, '-Duser.home=' + home,
           '-Dshots.titlewait=%d' % a.titlewait, '-Dshots.normprio=true',
           '-Dshots.alch=' + a.alch, '-Dshots.maze=' + a.maze, '-cp', jar + os.pathsep + classes,
           'ResizableShots', out, 'mta', str(a.width), str(a.height), user, 'mta']
    p = subprocess.run(cmd, capture_output=True, text=True, cwd=out)
    fails = 0
    for line in p.stdout.split('\n'):
        if line.startswith(('ok', 'FAIL', 'shot', '  ')):
            print('   ' + line)
        if line.startswith('FAIL'):
            fails += 1
    if p.returncode != 0:
        print(p.stdout[-3000:] + p.stderr[-3000:])
        fails = max(fails, 1)
    print('')
    print('ALL PASS' if not fails else '%d FAILED' % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
