#!/usr/bin/env python3
"""Draws Animation Smoothing before and after, in the client's own renderer, against a real cache.

The player throwing a punch (human_unarmedpunch, seq 422), one picture per client cycle across two
of its frames: the top row with the switches off, the middle row with them on, the bottom row the
two laid over each other (off red, on green, both yellow). A headless test can say the numbers
are in between; only a picture says whether in between looks like movement. LOOK at it.

    python3 tools/clienttests/run_animationsmoothingpreview.py [out-dir] [path/to/data/pack] [seq] [first frame]
"""
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
CLASSES = os.path.join(ROOT, 'build/classes/java/main')
OUT = os.path.join(ROOT, 'build/animsmoothingpreview')

PACKS = [
    os.environ.get('DP_PACK'),
    os.path.join(os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS'), 'data/pack'),
    os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Engine/data/pack'),
]


def find_pack(argv):
    for where in ([argv[0]] if argv else []) + PACKS:
        if where and os.path.exists(os.path.join(where, 'main_file_cache.idx2')):
            return where
    return None


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else OUT
    pack = find_pack(sys.argv[2:3])
    if not pack:
        print('run_animationsmoothingpreview: no packed cache found. Build the engine, pass its data/pack, or set DP_PACK.')
        return 2
    if not os.path.isdir(CLASSES):
        raise SystemExit('run_animationsmoothingpreview: no compiled client. Run ./gradlew compileJava first.')

    classes = os.path.join(out, 'classes')
    os.makedirs(classes, exist_ok=True)
    sources = [os.path.join(HERE, name) for name in ('AnimationSmoothingPreview.java', 'AnimationPoses.java')]
    subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-cp', CLASSES, '-d', classes] + sources, check=True)
    cmd = ['java', '-Xmx1g', '-Dfile.encoding=UTF-8', '-cp', os.pathsep.join([classes, CLASSES]),
           'jagex2.client.plugin.builtin.AnimationSmoothingPreview', pack, out] + sys.argv[3:5]
    r = subprocess.run(cmd, capture_output=True, text=True)
    for line in r.stdout.split('\n'):
        if line.strip() and '[npcmodel]' not in line and '[animframe]' not in line:
            print(line)
    if r.returncode != 0:
        print(r.stderr[-3000:])
    return r.returncode


if __name__ == '__main__':
    sys.exit(main())
