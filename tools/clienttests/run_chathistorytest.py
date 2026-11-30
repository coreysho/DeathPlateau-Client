#!/usr/bin/env python3
"""Headless test for Chat history.

What is kept and what is not, Tab through the private message contacts, Clear history per
button and Copy to clipboard - fed straight to the plugin, the welcome line read from
../DeathPlateau-Content, and where there is a display (xvfb when there is no DISPLAY) a real
Client that takes the lines through addMessage, logs out, takes the welcome line and is clicked.

    python3 tools/clienttests/run_chathistorytest.py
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
TEST = os.path.join(HERE, 'ChatHistoryTest.java')
# The content repo, for the checks against what the server sends. Beside this one normally; the
# mutation runner builds its copy in a temp directory, where nothing is beside it, so DP_CONTENT
# says where the real one is.
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_chathistorytest: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='chathistorytest')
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
            raise SystemExit('run_chathistorytest: the client does not compile')
        print('client compiles: %d sources' % len(sources))

        # Into `classes` so the test shares the plugin's package and can reach its rules.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes,
                            '-d', classes, TEST], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_chathistorytest: the test does not compile')

        # Settings and the plugin store go in a throwaway cache dir and home, not the real ones.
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
                                       '-Ddp.content=' + CONTENT,
                                       '-cp', classes,
                                       'jagex2.client.plugin.builtin.ChatHistoryTest'],
                           capture_output=True, text=True, cwd=work, timeout=600)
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


if __name__ == '__main__':
    sys.exit(main())
