#!/usr/bin/env python3
"""Headless test for OSRS's chat tabs under the chatbox (ChatTabsTest.java).

A left click shows only that tab's lines; a right click offers "Switch tab" and the tab's privacy
modes. Checked against the real Client: which lines each tab lists, the menu rows and what choosing
one does, and - with Engine-TS's packed client data beside this checkout - the shipped drawChat,
counting the rows it lists for every tab. The pictures go to build/preview/chattab-*.png.

    python3 tools/clienttests/run_chattabstest.py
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
RES = os.path.join(ROOT, 'src/main/resources')
CLIENT = os.path.join(SRC, 'jagex2/client/Client.java')
TESTS = [os.path.join(HERE, 'ChatTabsTest.java'), os.path.join(HERE, 'CombatPreview.java'),
         os.path.join(HERE, 'PuzzlePreview.java')]
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_chattabstest: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='chattabstest')
    try:
        sources = []
        for where in (SRC, LAUNCHER_SRC):
            for root, _dirs, files in os.walk(where):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        # An argument file, because the whole source list is longer than Windows allows a command.
        listing = os.path.join(work, 'sources.txt')
        with open(listing, 'w', encoding='utf-8') as out:
            out.write('\n'.join('"%s"' % s.replace('\\', '/') for s in sources))
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes, '@' + listing],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_chattabstest: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', work] + TESTS,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_chattabstest: the test does not compile')

        out_dir = os.path.join(ROOT, 'build', 'preview')
        if not os.path.exists(out_dir):
            os.makedirs(out_dir)
        # Settings go in a throwaway home, not the player's.
        home = os.path.join(work, 'home')
        os.makedirs(home)
        launcher = []
        if os.name != 'nt' and not os.environ.get('DISPLAY'):
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        engine = ENGINE if os.path.isdir(os.path.join(ENGINE, 'data', 'pack', 'client')) else os.path.join(work, 'none')
        r = subprocess.run(launcher + [java, '-Dfile.encoding=UTF-8',
                                       '-Dlostcity.cachedir=' + home,
                                       '-Duser.home=' + home,
                                       '-cp', os.pathsep.join([classes, RES, work]),
                                       'jagex2.client.ChatTabsTest', out_dir, engine, CLIENT],
                           capture_output=True, text=True, cwd=work, timeout=600)
        lines = [l for l in r.stdout.split('\n') if l.strip() and not l.startswith('[')]
        for line in lines:
            print(line)
        if r.returncode != 0 and not any(l.startswith('FAIL') for l in lines):
            print(r.stderr[-4000:])
        return 0 if r.returncode == 0 else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
