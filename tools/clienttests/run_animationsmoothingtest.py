#!/usr/bin/env python3
"""Headless test for Animation Smoothing: models posed between the frames of an animation.

Real frames from the packed cache (../Engine-TS/data/pack, or DP_ENGINE): t = 0 is frame A, t = 1
is frame B, rotations go the short way, another skeleton or a missing frame falls back to A, the
walk-merge moves both halves, the next frame is the one the client really shows next, posing
allocates nothing, and the plugin sets and clears the client's four switches.

AND OFF IS THE OLD CLIENT. This builds the client as it was before smoothing - the merge base with
origin/dev-logging, out of git, never the working tree - and poses the same player, npc, loc and
chat head through both clients' call sites; with the switches off the numbers must match exactly.
DP_ANIM_BASE names another ref; DP_ANIM_BASELINE_CLASSES hands over one already built (the
mutation suite builds it once); DP_GIT_ROOT says which repository to ask when this runs in a copy.

    python3 tools/clienttests/run_animationsmoothingtest.py
    python3 tools/clienttests/run_animationsmoothingtest.py --baseline-only DIR   # just build the old client
"""
import io
import os
import shutil
import subprocess
import sys
import tarfile
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')
TEST = os.path.join(HERE, 'AnimationSmoothingTest.java')
POSES = os.path.join(HERE, 'AnimationPoses.java')
# The GPU plugin's scene builder, when the built jar is here to lend it LWJGL.
JAR = os.path.join(ROOT, 'build/libs/rs2client-dev.jar')
GPU_SRC = os.path.join(ROOT, 'src/gpu/java')
NAME = 'run_animationsmoothingtest'
MAIN = 'jagex2.client.plugin.builtin.AnimationSmoothingTest'
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')


def compile_tree(javac, roots, classes, work, label):
    sources = []
    for where in roots:
        for root, _dirs, files in os.walk(where):
            sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
    os.makedirs(classes, exist_ok=True)
    # The list goes in a file: a deep checkout's thousand paths are past what Windows allows on
    # one command line.
    listing = os.path.join(work, label + '-sources.txt')
    with open(listing, 'w', encoding='utf-8') as out:
        out.write('\n'.join('"%s"' % s.replace('\\', '/') for s in sources))
    r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes, '@' + listing],
                       capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stderr[-4000:])
        return None
    return len(sources)


def build_baseline(javac, work, into):
    """The client before smoothing, from git. Returns (classes dir or None, why)."""
    git = shutil.which('git')
    if not git:
        return None, 'git is not on PATH'
    repo = os.environ.get('DP_GIT_ROOT') or ROOT
    ref = os.environ.get('DP_ANIM_BASE')
    if not ref:
        r = subprocess.run([git, '-C', repo, 'merge-base', 'HEAD', 'origin/dev-logging'],
                           capture_output=True, text=True)
        ref = r.stdout.strip() if r.returncode == 0 and r.stdout.strip() else 'HEAD'
    r = subprocess.run([git, '-C', repo, 'archive', '--format=tar', ref, 'src/main/java', 'launcher/src'],
                       capture_output=True)
    if r.returncode != 0:
        return None, 'git archive %s failed: %s' % (ref, r.stderr.decode('utf-8', 'replace')[-300:])
    tree = os.path.join(work, 'baseline-src')
    with tarfile.open(fileobj=io.BytesIO(r.stdout)) as tar:
        if hasattr(tarfile, 'data_filter'):
            tar.extractall(tree, filter='data')
        else:
            tar.extractall(tree)
    n = compile_tree(javac, [os.path.join(tree, 'src/main/java'), os.path.join(tree, 'launcher/src')],
                     into, work, 'baseline')
    if n is None:
        return None, 'the client at %s does not compile' % ref
    print('client before smoothing (%s) compiles: %d sources' % (ref[:12], n))
    return into, ref


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit(NAME + ': needs javac and java on PATH')

    if len(sys.argv) > 2 and sys.argv[1] == '--baseline-only':
        work = tempfile.mkdtemp(prefix=NAME)
        try:
            classes, why = build_baseline(javac, work, sys.argv[2])
            if not classes:
                print(why)
                return 1
            return 0
        finally:
            shutil.rmtree(work, ignore_errors=True)

    work = tempfile.mkdtemp(prefix=NAME)
    try:
        classes = os.path.join(work, 'classes')
        n = compile_tree(javac, [SRC, LAUNCHER_SRC], classes, work, 'client')
        if n is None:
            raise SystemExit(NAME + ': the client does not compile')
        print('client compiles: %d sources' % n)

        # Into `classes` so the test shares the package and the class loaders see one tree.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes,
                            '-d', classes, TEST, POSES], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit(NAME + ': the test does not compile')
        # AnimationPoses alone, for the old client's loader to find beside the old classes.
        scen = os.path.join(work, 'scen')
        os.makedirs(scen)
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes,
                            '-d', scen, POSES], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit(NAME + ': AnimationPoses does not compile')

        # GpuScene from the source, against the jar for LWJGL, so the test can hand it a posed model.
        # Without the jar the GPU checks say skip.
        classpath = classes
        if os.path.isfile(JAR):
            r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes + os.pathsep + JAR,
                                '-sourcepath', GPU_SRC, '-d', classes,
                                os.path.join(GPU_SRC, 'jagex2/client/plugin/builtin/GpuScene.java')],
                               capture_output=True, text=True)
            if r.returncode != 0:
                print(r.stderr[-4000:])
                raise SystemExit(NAME + ': GpuScene does not compile')
            classpath = classes + os.pathsep + JAR

        baseline = os.environ.get('DP_ANIM_BASELINE_CLASSES')
        why = 'handed over by DP_ANIM_BASELINE_CLASSES'
        if not baseline or not os.path.isdir(baseline):
            baseline, why = build_baseline(javac, work, os.path.join(work, 'baseline'))

        cache = os.path.join(work, 'cache')
        home = os.path.join(work, 'home')
        os.makedirs(cache)
        os.makedirs(home)
        launcher = []
        if os.name != 'nt' and not os.environ.get('DISPLAY'):
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java, '-Xmx1500m',
                                       '-Dfile.encoding=UTF-8',
                                       '-Dlostcity.cachedir=' + cache,
                                       '-Duser.home=' + home,
                                       '-Ddp.root=' + ROOT,
                                       '-Ddp.engine=' + ENGINE,
                                       '-Ddp.classes=' + classes,
                                       '-Ddp.scen=' + scen,
                                       '-Ddp.baseline=' + (baseline or ''),
                                       '-Ddp.baselineWhy=' + (why or ''),
                                       '-cp', classpath, MAIN],
                           capture_output=True, text=True, cwd=work)
        lines = [l for l in r.stdout.split('\n') if l.strip()]
        for l in lines:
            print(l)
        if r.returncode == 2:
            return 2
        if not lines:
            print(r.stderr[-4000:])
            return 1
        if r.returncode != 0 and not any(l.startswith('FAIL') for l in lines):
            # Non-zero with no failure named: the suite died part way, and why is on stderr.
            print(r.stderr[-4000:])
        return 0 if r.returncode == 0 else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
