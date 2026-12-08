#!/usr/bin/env python3
"""Test for the Mage Training Arena plugin.

The arena sends the client nothing about itself, so every number the plugin shows is arithmetic on
values copied out of the content's area_mage_training_arena scripts. The rules and the rotation
clock are driven by hand against a pretend server, the maze solver is run on all ten mazes against
the walls in the content's own map (maps/m52_151.jm2), the plugin is driven through the real
PluginManager in a Client, and the ids, coords, values and lines are read back out of
../DeathPlateau-Content when it is beside this repo (skipped otherwise). Constructs a Client, so on
Linux it needs a display or xvfb-run.

Needs no network and no cache.

    python3 tools/clienttests/run_mtatest.py
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')
TEST = os.path.join(HERE, 'MageTrainingArenaTest.java')

# Beside this repo normally; DP_CONTENT says where when the mutation runner builds its copy in a
# temp directory, where "beside" is nothing at all (as run_pestcontroltest does).
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_mtatest: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='mtatest')
    try:
        sources = []
        for where in (SRC, LAUNCHER_SRC):
            for root, _dirs, files in os.walk(where):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        # An argfile, because the source list is longer than a Windows command line.
        argfile = os.path.join(work, 'sources.txt')
        with open(argfile, 'w', encoding='utf-8') as f:
            for s in sources:
                f.write('"' + s.replace(os.sep, '/') + '"' + chr(10))
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes, '@' + argfile],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_mtatest: the client does not compile')
        print('client compiles: %d sources' % len(sources))

        # Into `classes` so the test shares the package and can reach the plugin's own helpers.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes,
                            '-d', classes, TEST], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_mtatest: the test does not compile')

        cache = os.path.join(work, 'cache')
        home = os.path.join(work, 'home')
        os.makedirs(cache)
        os.makedirs(home)
        # The client is an Applet, which refuses to exist headless: a display, or xvfb on Linux.
        launcher = []
        if not os.environ.get('DISPLAY') and sys.platform != 'win32':
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java, '-Dfile.encoding=UTF-8',
                                       '-Dlostcity.cachedir=' + cache, '-Duser.home=' + home,
                                       '-Ddp.root=' + ROOT,
                                       '-Ddp.content=' + CONTENT,
                                       '-cp', classes,
                                       'jagex2.client.plugin.builtin.MageTrainingArenaTest'],
                           capture_output=True, text=True, cwd=work)
        lines = [l for l in r.stdout.split(chr(10)) if l.strip()]
        for l in lines:
            print(l)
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
