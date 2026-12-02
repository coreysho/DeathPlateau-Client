#!/usr/bin/env python3
"""What the Markers round's four runners share: compile the whole client, compile one suite with
MarkersTesting.java beside it into the same package, and run it with a throwaway cache folder and
home so no setting reaches the real ones.

Not run on its own. run_groundmarkerstest.py, run_objectmarkerstest.py,
run_playerindicatorstest.py and run_entityhidertest.py each name their suite and call run().
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
# The client's source set is BOTH directories - build.gradle says so, and the client jar compiles
# launcher/src in. Compiling src/main/java alone builds a subset of the real client.
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')
SHARED = os.path.join(HERE, 'MarkersTesting.java')


def argfile(work, name, paths):
    """The paths in a file for javac's @, since a deep checkout's are past what Windows takes on one line."""
    listing = os.path.join(work, name)
    with open(listing, 'w', encoding='utf-8') as out:
        out.write('\n'.join('"%s"' % p.replace('\\', '/') for p in paths))
    return '@' + listing


def run(name, test_file, main_class):
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit(name + ': needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix=name)
    try:
        sources = []
        for where in (SRC, LAUNCHER_SRC):
            for root, _dirs, files in os.walk(where):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes,
                            argfile(work, 'sources.txt', sources)], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit(name + ': the client does not compile')
        print('client compiles: %d sources' % len(sources))

        # Into `classes` so the suite shares the plugins' package and reaches what is package-private.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', classes,
                            SHARED, os.path.join(HERE, test_file)], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit(name + ': the test does not compile')

        # Settings and the plugin store in a throwaway cache dir and home, not the real ones.
        cache = os.path.join(work, 'cache')
        home = os.path.join(work, 'home')
        os.makedirs(cache)
        os.makedirs(home)
        launcher = []
        if os.name != 'nt' and not os.environ.get('DISPLAY'):
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java,
                                       '-Dfile.encoding=UTF-8',
                                       '-Dlostcity.cachedir=' + cache,
                                       '-Duser.home=' + home,
                                       '-Ddp.root=' + ROOT,
                                       '-cp', classes, main_class],
                           capture_output=True, text=True, cwd=work)
        lines = [l for l in r.stdout.split('\n') if l.strip()]
        for l in lines:
            print(l)
        if not lines:
            print(r.stderr[-4000:])
            return 1
        if r.returncode != 0 and not any(l.startswith('FAIL') for l in lines):
            # NON-ZERO WITH NO FAILURE NAMED means the suite died part way through, and the
            # reason is on stderr.
            print(r.stderr[-4000:])
        return 0 if r.returncode == 0 else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit('markers_runner.py is imported by the run_*test.py scripts, not run itself')
