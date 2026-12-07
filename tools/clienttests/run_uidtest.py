#!/usr/bin/env python3
"""The machine id is kept in three places, and any one puts the other two back (DeathPlateau-Bugs#202).

WHY. The server links accounts by the id the client sends at login: the same non-zero id twice is
the same install, and the staff watchdog reads gold passed between such accounts. The 2004 client
kept the id in one 4-byte uid.dat in the cache folder, so deleting that one file - or wiping the
cache, which players do to fix a broken one - was a new machine. signlink.getuid now also keeps it
in ~/.deathplateau/uid.dat and in Java's per-user preferences.

UidTest drives the real signlink.getuid against a scratch cache folder, a scratch user.home and a
scratch preferences root, losing copies in every combination. It needs javac and java and nothing
else: no engine, no cache, no display. On anything but Linux the preferences root cannot be moved
off the real one (Windows keeps it in the registry), so it skips there rather than touch it.

    python3 tools/clienttests/run_uidtest.py
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')


def source_checks():
    """The id getuid keeps is still the one the login block sends."""
    with open(os.path.join(SRC, 'sign/signlink.java'), encoding='utf-8') as f:
        sign = f.read()
    with open(os.path.join(SRC, 'jagex2/client/Client.java'), encoding='utf-8') as f:
        client = f.read()
    bad = 0
    if re.search(r'\buid = getuid\(', sign):
        print('  ok    signlink.run sets signlink.uid from getuid')
    else:
        print('FAIL  signlink.run no longer sets signlink.uid from getuid')
        bad += 1
    if 'this.out.p4(signlink.uid);' in client:
        print('  ok    and the login block sends it')
    else:
        print('FAIL  the login block no longer sends signlink.uid')
        bad += 1
    return bad


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        print('run_uidtest: SKIP - needs javac and java on PATH')
        return 2
    if not sys.platform.startswith('linux'):
        print('run_uidtest: SKIP - the preferences root can only be moved to a scratch folder on Linux')
        return 2
    bad = source_checks()
    work = tempfile.mkdtemp(prefix='uidtest')
    try:
        classes = os.path.join(work, 'classes')
        build = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes,
                                '-sourcepath', SRC + os.pathsep + LAUNCHER_SRC,
                                os.path.join(HERE, 'UidTest.java')], capture_output=True, text=True)
        if build.returncode != 0:
            print(build.stderr[-4000:])
            print('FAIL  UidTest does not compile')
            return 1
        home = os.path.join(work, 'home')
        prefs = os.path.join(work, 'prefs')
        os.makedirs(home)
        os.makedirs(prefs)
        run = subprocess.run([java, '-Djava.awt.headless=true', '-Duser.home=' + home,
                              '-Djava.util.prefs.userRoot=' + prefs, '-cp', classes, 'UidTest',
                              os.path.join(work, 'cache')],
                             capture_output=True, text=True, timeout=300)
        sys.stdout.write(run.stdout)
        if run.returncode != 0:
            if 'FAIL' not in run.stdout:
                print(run.stderr[-4000:])
                print('FAIL  UidTest crashed')
            bad += 1
        # the scratch root is the only one it may have written to
        if not any(files for _, _, files in os.walk(prefs)):
            print('FAIL  nothing was written under the scratch preferences root, so the test used the real one')
            bad += 1
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print('run_uidtest: %s' % ('PASS' if bad == 0 else 'FAIL'))
    return 0 if bad == 0 else 1


if __name__ == '__main__':
    sys.exit(main())
