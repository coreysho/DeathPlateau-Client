#!/usr/bin/env python3
"""Headless test for the Woodcutting, Fishing, Mining and Cooking plugins.

Each of the four is a box of numbers nobody can check against anything - 412 logs an hour looks
the same whether or not it is true - so they are checked here: the session as arithmetic on a
clock the test moves by hand, the lines each one counts against the content's own scripts, the
respawn timers against hand-made scans, and the plugins themselves driven through the real
PluginManager with their boxes read back off a recording font.

First, the generated table: tools/skilling/make_skilling.py --check, which fails when the content
beside this repo has a tree, rock, fishing spot, animation or line SkillingData.java does not.
Without the content that part (and the content section of the suite) SKIPs.

Constructing a Client needs a display (it extends Applet), so this runs under xvfb when there is
no DISPLAY and xvfb-run is installed.

    python3 tools/clienttests/run_skillingtest.py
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
TEST = os.path.join(HERE, 'SkillingTest.java')
GENERATOR = os.path.join(ROOT, 'tools/skilling/make_skilling.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_skillingtest: needs javac and java on PATH')

    print('0. the generated table')
    failed = False
    r = subprocess.run([sys.executable, GENERATOR, '--check', '--content', CONTENT],
                       capture_output=True, text=True)
    said = (r.stdout + r.stderr).strip().split('\n')[-1]
    if r.returncode == 0:
        print('  ok   table: SkillingData.java matches the content (' + said + ')')
    elif r.returncode == 2:
        print('  SKIP  table: no content beside this repo to check SkillingData.java against')
    else:
        print('FAIL   table: SkillingData.java does not match the content - ' + said)
        failed = True
    print()

    work = tempfile.mkdtemp(prefix='skillingtest')
    try:
        sources = []
        for where in (SRC, LAUNCHER_SRC):
            for root, _dirs, files in os.walk(where):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        # AN ARGUMENT FILE, not the list on the command line: nine hundred absolute paths are
        # past Windows' 32K command-line limit whenever the checkout sits somewhere deep.
        argfile = os.path.join(work, 'sources.txt')
        with open(argfile, 'w', encoding='utf-8') as f:
            for s in sources:
                f.write('"' + s.replace(os.sep, '/') + '"' + chr(10))
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes, '@' + argfile],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_skillingtest: the client does not compile')
        print('client compiles: %d sources' % len(sources))

        # Into `classes`, so the test shares the plugins' package and reaches what is not public.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes,
                            '-d', classes, TEST], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_skillingtest: the test does not compile')

        # Settings and the plugin folder go in the work dir, never the machine's own.
        cache = os.path.join(work, 'cache')
        home = os.path.join(work, 'home')
        os.makedirs(cache)
        os.makedirs(home)
        launcher = []
        if not os.environ.get('DISPLAY') and sys.platform != 'win32':
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java,
                                       '-Dfile.encoding=UTF-8',
                                       '-Dlostcity.cachedir=' + cache,
                                       '-Duser.home=' + home,
                                       '-Ddp.root=' + ROOT,
                                       '-Ddp.content=' + CONTENT,
                                       '-cp', classes,
                                       'jagex2.client.plugin.builtin.SkillingTest'],
                           capture_output=True, text=True, cwd=work)
        lines = [l for l in r.stdout.split('\n') if l.strip()]
        for l in lines:
            print(l)
        if not lines:
            print(r.stderr[-4000:])
            return 1
        if r.returncode != 0 and not any(l.startswith('FAIL') for l in lines):
            # Non-zero with no failure named means the suite died part way; the reason is on stderr.
            print(r.stderr[-4000:])
        return 0 if r.returncode == 0 and not failed else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
