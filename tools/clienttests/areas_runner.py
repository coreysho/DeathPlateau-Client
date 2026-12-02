#!/usr/bin/env python3
"""The one runner the Areas round's four suites share: Barrows, God Wars, Random events, the house.

Each run_<name>test.py is three lines that name its test class; this compiles the client and that
test into a temp directory, runs it headless with a home and a cache of its own, and passes on
what it printed. The test runs tools/areas/make_areas.py --check against the content when the
content is there (DP_CONTENT, or ../DeathPlateau-Content), so a table gone stale is a failure.

Constructs a Client, so on Linux it needs a display or xvfb-run.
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
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')


def run(name, test_class):
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('%s: needs javac and java on PATH' % name)
    test = os.path.join(HERE, test_class + '.java')
    work = tempfile.mkdtemp(prefix=name)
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
                f.write('"' + s.replace(os.sep, '/') + '"\n')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes, '@' + argfile],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('%s: the client does not compile' % name)
        print('client compiles: %d sources' % len(sources))
        # Into `classes` so the test shares the package and reaches the plugin's own helpers.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', classes, test,
                            os.path.join(HERE, 'AreasTesting.java')],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('%s: the test does not compile' % name)
        cache = os.path.join(work, 'cache')
        home = os.path.join(work, 'home')
        os.makedirs(cache)
        os.makedirs(home)
        launcher = []
        if not os.environ.get('DISPLAY') and sys.platform != 'win32':
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java, '-Dfile.encoding=UTF-8',
                                       '-Dlostcity.cachedir=' + cache, '-Duser.home=' + home,
                                       '-Ddp.root=' + ROOT, '-Ddp.python=' + sys.executable,
                                       '-Ddp.content=' + CONTENT, '-Ddp.engine=' + ENGINE,
                                       '-cp', classes, 'jagex2.client.plugin.builtin.' + test_class],
                           capture_output=True, text=True, cwd=work)
        lines = [l for l in r.stdout.split('\n') if l.strip()]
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
