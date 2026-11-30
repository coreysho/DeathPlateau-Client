#!/usr/bin/env python3
"""A cache signlink keeps is one the client can seek all the way through (DeathPlateau-Bugs#141).

WHY. FileStream.method328 refused every position past 60MB - it printed "Badseek", slept for a
second and went to the 60MB mark instead - while signlink had been changed to keep a cache up to
512MB. A player whose main_file_cache.dat had grown past 60MB stalled a second on every sector past
it, and read the wrong sector or wrote over another file's. The cap is now worked out from
signlink.CACHE_LIMIT, so the two cannot drift apart again.

FileStreamTest writes files through the client's own FileStream into scratch caches that are
already past 60MB, near the 512MB limit and past it by a session's growth (sparse files, so no disk
is spent), and asks that each reads back, sits where its sector numbers say, and never said
Badseek or stalled. It needs javac and java and nothing else: no engine, no cache, no display.

    python3 tools/clienttests/run_filestreamtest.py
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
    """signlink's startup check reads the limit FileStream's cap is worked out from, so they move together."""
    with open(os.path.join(SRC, 'sign/signlink.java'), encoding='utf-8') as f:
        text = f.read()
    if re.search(r'main_file_cache\.dat"\);\s*if \(var2\.exists\(\) && var2\.length\(\) > CACHE_LIMIT\)', text):
        print('  ok    signlink deletes the cache at startup by CACHE_LIMIT, the limit FileStream.MAX_SEEK is worked out from')
        return 0
    print('FAIL  signlink\'s startup size check no longer reads CACHE_LIMIT, so the cache it keeps and the cache')
    print('      FileStream can seek through can drift apart again')
    return 1


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        print('run_filestreamtest: SKIP - needs javac and java on PATH')
        return 2
    bad = source_checks()
    work = tempfile.mkdtemp(prefix='filestream')
    try:
        build = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', work,
                                '-sourcepath', SRC + os.pathsep + LAUNCHER_SRC,
                                os.path.join(HERE, 'FileStreamTest.java')], capture_output=True, text=True)
        if build.returncode != 0:
            print(build.stderr[-4000:])
            print('FAIL  FileStreamTest does not compile')
            return 1
        run = subprocess.run([java, '-Djava.awt.headless=true', '-cp', work, 'FileStreamTest'],
                             capture_output=True, text=True, timeout=300)
        sys.stdout.write(run.stdout)
        if run.returncode != 0:
            if 'FAIL' not in run.stdout:
                print(run.stderr[-4000:])
                print('FAIL  FileStreamTest crashed')
            bad += 1
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print('run_filestreamtest: %s' % ('PASS' if bad == 0 else 'FAIL'))
    return 0 if bad == 0 else 1


if __name__ == '__main__':
    sys.exit(main())
