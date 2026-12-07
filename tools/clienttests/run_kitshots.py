"""The Old School identity kits, from the real client logged in to a LOCAL server: the character
design screen stepped onto the newest hairstyles and beards (a man's and a woman's), that man in the
world face on and side on, and the Falador hairdresser's style browser with his dialogue - the
player's own face in the chatbox - before and after it. ResizableShots.java's "kits" mode does the
driving; this compiles it and runs it at the hairdresser.

Set up exactly as run_resizableshots.py describes (an engine on its own ports, and that engine's
login key's modulus in a file):

    python3 tools/clienttests/run_kitshots.py --rsan rsan.txt --out shots/kits

It prints the design kits and the appearance the client holds at every step: a kit past 255 is sent
as 0xc000 + kit and printed as k<kit>, so k84 and up are the Old School ones.
"""
import argparse
import os
import random
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAR = os.path.join(ROOT, 'build/libs/rs2client-dev.jar')
# inside the Falador hairdresser's, beside him (2946,3379)
HAIRDRESSER = '0,46,52,3,51'


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--rsan', required=True)
    ap.add_argument('--out', required=True)
    ap.add_argument('--jar', help='client jar to drive (default build/libs/rs2client-dev.jar)')
    ap.add_argument('--user', help='account to log in as (default: a fresh throwaway)')
    ap.add_argument('--port', type=int, default=43694)
    ap.add_argument('--webport', type=int, default=8694)
    ap.add_argument('--from', dest='start', choices=['hairdresser', 'thessalia'],
                    help='start at that shop, on an account (--user) that has done what comes before')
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
    user = a.user or ('kits%04d' % random.randint(0, 9999))
    home = os.path.join(out, 'home')
    os.makedirs(home, exist_ok=True)
    cmd = ['java', '-Dshots.rsan=' + rsan, '-Dlostcity.host=127.0.0.1', '-Dlostcity.port=%d' % a.port,
           '-Dlostcity.webport=%d' % a.webport, '-Duser.home=' + home, '-Dshots.tele=' + HAIRDRESSER,
           '-Dshots.kitsfrom=' + (a.start or ''),
           '-cp', jar + os.pathsep + classes, 'ResizableShots', out, 'kits', '765', '503', user, 'kits']
    print('account: ' + user)
    p = subprocess.run(cmd, capture_output=True, text=True, cwd=out)
    for line in p.stdout.split('\n'):
        if line.startswith(('  ', 'FAIL', 'shot', 'zoom', 'no ', 'found', 'done')):
            print('   ' + line)
    if p.returncode != 0:
        print(p.stdout[-3000:] + p.stderr[-3000:])
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
