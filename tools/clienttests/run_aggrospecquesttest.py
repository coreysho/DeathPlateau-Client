#!/usr/bin/env python3
"""Headless test for the NPC Aggression Timer, Special Attack Counter, Smelting and Quest List
plugins, and for API level 28, which three of them need.

The aggression timer models a rule the server never sends, so the model is checked move by move
and, when Engine-TS is beside this repo (or DP_ENGINE says where), against Player.updateAfkZones
itself. The smelting lines, the special attack weapons and the quest tab's rows and colours are
checked against the content beside this repo (or DP_CONTENT). Without either, that part SKIPs.
The plugins are then driven through the real PluginManager, and the quest list through the
client's own menu and hit test.

Constructing a Client needs a display (it extends Applet), so this runs under xvfb when there is
no DISPLAY and xvfb-run is installed.

    python3 tools/clienttests/run_aggrospecquesttest.py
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
TEST = os.path.join(HERE, 'AggroSpecQuestTest.java')
# Beside this repo by default; DP_CONTENT / DP_ENGINE say where when they are not.
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_aggrospecquesttest: needs javac and java on PATH')

    work = tempfile.mkdtemp(prefix='aggrospecquest')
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
            raise SystemExit('run_aggrospecquesttest: the client does not compile')
        print('client compiles: %d sources' % len(sources))

        # Into `classes`, so the test shares the plugins' package and reaches what is not public.
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes,
                            '-d', classes, TEST], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_aggrospecquesttest: the test does not compile')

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
                                       '-Ddp.engine=' + ENGINE,
                                       '-cp', classes,
                                       'jagex2.client.plugin.builtin.AggroSpecQuestTest'],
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
        return 0 if r.returncode == 0 else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
