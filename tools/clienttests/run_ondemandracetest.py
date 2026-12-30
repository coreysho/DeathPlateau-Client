#!/usr/bin/env python3
"""A file wanted urgently while it is already arriving in the background.

The client used to close its download connection when that happened, losing everything else on its
way and leaving models and world map squares missing until it had connected again.

And a file that arrives in pieces: it used to wait for the whole of a part before reading any of it,
which the other end can be waiting on too.

OnDemandRaceTest runs the real OnDemand against a server of its own that stops part way through a
file. It needs javac and java and nothing else: no engine, no cache, no display.

    python3 tools/clienttests/run_ondemandracetest.py
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SOURCES = os.pathsep.join([os.path.join(ROOT, 'src/main/java'), os.path.join(ROOT, 'launcher/src')])


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        print('run_ondemandracetest: SKIP - needs javac and java on PATH')
        return 2
    work = tempfile.mkdtemp(prefix='ondemandrace')
    try:
        classes = os.path.join(work, 'classes')
        os.mkdir(classes)
        build = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes, '-sourcepath', SOURCES,
                                os.path.join(HERE, 'OnDemandRaceTest.java')], capture_output=True, text=True)
        if build.returncode != 0:
            print(build.stderr[-4000:])
            print('FAIL  OnDemandRaceTest does not compile')
            return 1
        # In the scratch folder, because that is where its file store and dev-client.log go.
        return subprocess.run([java, '-cp', classes, 'jagex2.client.OnDemandRaceTest'], cwd=work, timeout=120).returncode
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
