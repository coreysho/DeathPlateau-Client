#!/usr/bin/env python3
"""Npc indicators' Tag and Tag-All on real npcs, from the real client logged in to a LOCAL server.
Nothing is stubbed: ResizableShots.java's "npctag" mode stands the player in a cow field, sweeps the
scene with the mouse for two npcs of one name, shift-right-clicks each through the client's own
showContextMenu and clicks the rows where the menu drew them.

What it checks, from the plugin's own state after each click:
  - the settings menu offers Tag above Tag-All, in RuneLite's words
  - Tag marks the npc clicked and not the other one of the same name, and lists no name
  - Tag-All lists the name, and leaves the single tag
  - Un-tag-All takes the name off and leaves the single tag
  - teleporting away (the npc leaves the client's list) drops the tag, and coming back - when the
    server hands the same npc its same index - nothing is marked

Set up exactly as run_resizableshots.py describes (an engine on its own ports, and that engine's
login key's modulus in a file):

    python3 tools/clienttests/run_npctagshots.py --rsan rsan.txt --out shots/npctag

It writes <out>/npctag_menu.png, _tagged_one.png, _tagged_all.png, _after_untag_all.png, _back.png
and npctag.log. It builds nothing: it runs build/libs/rs2client-dev.jar (gradlew build first), or
--jar.
"""
import argparse
import os
import random
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAR = os.path.join(ROOT, 'build/libs/rs2client-dev.jar')

# Lumbridge's cow field, east of the river: level, square x, square z, x and z in the square.
FIELD = '0,50,51,58,20'
# Lumbridge's courtyard, far enough that every cow leaves the client's npc list.
AWAY = '0,50,50,22,22'


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--rsan', required=True)
    ap.add_argument('--out', required=True)
    ap.add_argument('--jar', help='client jar to drive (default build/libs/rs2client-dev.jar)')
    ap.add_argument('--port', type=int, default=43694)
    ap.add_argument('--webport', type=int, default=8694)
    ap.add_argument('--tele', default=FIELD, help='where two npcs of one name stand (default %s)' % FIELD)
    ap.add_argument('--away', default=AWAY, help='somewhere out of their sight (default %s)' % AWAY)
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

    user = 'tag%04d' % random.randint(0, 9999)
    # Its own cache, beside --out rather than in it, so a second run starts with the world filled in.
    home = os.path.join(os.path.dirname(out), 'home_npctag')
    os.makedirs(home, exist_ok=True)
    print('fixed 765x503 as %s' % user)
    cmd = ['java', '-Dshots.rsan=' + rsan, '-Dlostcity.host=127.0.0.1', '-Dlostcity.port=%d' % a.port,
           '-Dlostcity.webport=%d' % a.webport, '-Duser.home=' + home, '-Dshots.tele=' + a.tele,
           '-Dshots.away=' + a.away, '-cp', jar + os.pathsep + classes, 'ResizableShots', out, 'npctag',
           '765', '503', user, 'npctag']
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
