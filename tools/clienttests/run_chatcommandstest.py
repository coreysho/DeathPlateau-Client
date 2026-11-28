#!/usr/bin/env python3
"""Test for the Chat Commands plugin (RuneLite's): "!lvl wc" in chat, answered from the hiscores.

What a line asks (RuneLite's commands and short names, the content's boss names), the answer read
off the site's /hiscores/lookup body (the same body HiscoreTest feeds the Hiscores page), the cache
that asks about a name at most once a minute and never twice at once, and the rewrite itself, done
on a real Client's chat buffer and read back line by line - wrapped, unwrapped and scrolled away.

Constructing a Client needs a display (it extends Applet), so this runs under xvfb when there is no
DISPLAY; without either, that section says it skipped and the rest still runs.

    python3 tools/clienttests/run_chatcommandstest.py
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
TEST = os.path.join(HERE, 'ChatCommandsTest.java')
# The site's body, shared with the Hiscores page's test so the two read one shape.
BODY = os.path.join(HERE, 'HiscoreTest.java')


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_chatcommandstest: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='chatcommandstest')
    try:
        sources = []
        for where in (SRC, LAUNCHER_SRC):
            for root, _dirs, files in os.walk(where):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes] + sources,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_chatcommandstest: the client does not compile')
        print('client compiles: %d sources' % len(sources))

        # Into `classes` so the test shares the plugin's package and reaches its rules directly.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', classes, TEST, BODY],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_chatcommandstest: the test does not compile')

        # The cache folder and the home folder both inside the run, so nothing here writes a
        # ~/.deathplateau on whatever machine this is.
        cache = os.path.join(work, 'cache')
        os.makedirs(cache)
        home = os.path.join(work, 'home')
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
                                       '-cp', classes,
                                       'jagex2.client.plugin.builtin.ChatCommandsTest'],
                           capture_output=True, text=True, cwd=work, timeout=600)
        lines = [l for l in r.stdout.split('\n') if l.strip()]
        for l in lines:
            print(l)
        if not lines:
            print(r.stderr[-4000:])
            return 1
        if r.returncode != 0 and not any(l.startswith('FAIL') for l in lines):
            # Non-zero with no failure named: the suite died part way, and stderr says why.
            print(r.stderr[-4000:])
        return 0 if r.returncode == 0 else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
