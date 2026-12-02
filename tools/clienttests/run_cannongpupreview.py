#!/usr/bin/env python3
"""Draws the dwarf multicannon turning, as the GPU scene holds it (DeathPlateau-Bugs#163).

The real cannon out of the packed cache, set down as a plain loc and handed its eight turns the way
the LOC_ANIM packet hands them over, drawn from above at each turn's last frame. Three rows: what
the software scene draws (ClientLocAnim's own pose), the GPU scene as it was on dev-logging (the
merge base, out of git - never the working tree; DP_GPU_BASE names another ref), and the GPU scene
in this checkout. The fixed row should match the software row; the old one stays as it was placed.

    python3 tools/clienttests/run_cannongpupreview.py [out-dir] [path/to/data/pack]
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAR = os.path.join(ROOT, 'build/libs/rs2client-dev.jar')
GPU_SRC = os.path.join(ROOT, 'src/gpu/java')
SRC = os.path.join(ROOT, 'src/main/java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')
SCENE = 'src/gpu/java/jagex2/client/plugin/builtin/GpuScene.java'
OUT = os.path.join(ROOT, 'build/cannongpupreview')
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


def compile_with(scene_src_root, classes):
    """The preview against the GpuScene under scene_src_root, the rest of the client from source."""
    os.makedirs(classes, exist_ok=True)
    r = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', classes, '-cp', JAR,
                        '-sourcepath', os.pathsep.join([scene_src_root, GPU_SRC, SRC, LAUNCHER_SRC]),
                        os.path.join(scene_src_root, 'jagex2/client/plugin/builtin/GpuScene.java'),
                        os.path.join(HERE, 'AnimationPoses.java'), os.path.join(HERE, 'CannonGpuPreview.java')],
                       capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stderr[-4000:])
        raise SystemExit('run_cannongpupreview: does not compile')


def run(classes, *args):
    r = subprocess.run(['java', '-Xmx1g', '-Djava.awt.headless=true', '-Dfile.encoding=UTF-8', '-cp', classes + os.pathsep + JAR,
                        'jagex2.client.plugin.builtin.CannonGpuPreview'] + list(args), capture_output=True, text=True)
    for line in r.stdout.splitlines():
        if line.strip() and not line.startswith('['):
            print('  ' + line)
    if r.returncode != 0:
        print(r.stderr[-3000:])
        raise SystemExit('run_cannongpupreview: the preview failed')


def main():
    out = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else OUT)
    pack = find_pack(sys.argv[2:3])
    if not pack:
        print('run_cannongpupreview: no packed cache found. Build the engine, pass its data/pack, or set DP_PACK.')
        return 2
    if not os.path.isfile(JAR):
        print('run_cannongpupreview: no %s (LWJGL); run ./gradlew build first' % os.path.relpath(JAR, ROOT))
        return 2
    os.makedirs(out, exist_ok=True)
    base_ref = os.environ.get('DP_GPU_BASE') or subprocess.run(
        ['git', '-C', ROOT, 'merge-base', 'HEAD', 'origin/dev-logging'], capture_output=True, text=True, check=True).stdout.strip()
    work = tempfile.mkdtemp(prefix='cannongpu')
    try:
        base_src = os.path.join(work, 'base-src')
        os.makedirs(os.path.join(base_src, 'jagex2/client/plugin/builtin'))
        old = subprocess.run(['git', '-C', ROOT, 'show', '%s:%s' % (base_ref, SCENE)], capture_output=True, check=True).stdout
        with open(os.path.join(base_src, 'jagex2/client/plugin/builtin/GpuScene.java'), 'wb') as f:
            f.write(old)
        compile_with(GPU_SRC, os.path.join(work, 'now'))
        compile_with(base_src, os.path.join(work, 'base'))
        rows = [os.path.join(out, name) for name in ('software.png', 'gpu-before.png', 'gpu-after.png')]
        print('software scene')
        run(os.path.join(work, 'now'), pack, rows[0], 'Software scene|what World3D draws', 'software')
        print('GPU scene, %s' % base_ref[:10])
        run(os.path.join(work, 'base'), pack, rows[1], 'GPU, before|dev-logging %s' % base_ref[:7])
        print('GPU scene, this checkout')
        run(os.path.join(work, 'now'), pack, rows[2], 'GPU, after|this branch')
        run(os.path.join(work, 'now'), '--stitch', os.path.join(out, 'cannon-gpu-turns.png'), *rows)
    finally:
        shutil.rmtree(work, True)
    return 0


if __name__ == '__main__':
    sys.exit(main())
