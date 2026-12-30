#!/usr/bin/env python3
"""The client waits for its file store before it looks for it, and says so when there is none.

WHY. signlink opens main_file_cache.dat on its own thread and Client.load looks at it once.
startpriv used to come back as soon as that thread was running, with the machine id still to read
and the synthesizer still to open before it got to the files, so the client usually looked first: no
file store for the whole session, nothing saved, nothing fetched in the background, everything
downloaded again next time. And nothing logged.

CacheStartTest drives the real signlink.startpriv and the real Client.load up to its first download,
a case a process:
  slow   the cache folder is slow to answer: the store is still there
  uid    the machine id is slow to read: the store is there, and start-up did not wait for the id
  nodat  the cache cannot be opened: no store, no hang, one [CACHE] line with the reason
  noidx  one index cannot be opened: no store rather than part of one, and the line
  hang   the disk never answers: start-up gives up, and the line
  again  startpriv a second time waits as the first did

It needs javac, java and a display (xvfb-run is used when there is none), and no engine or cache.
user.home, the cache folder and the preferences are all scratch ones.

    python3 tools/clienttests/run_cachestarttest.py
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

# Each case, and what its one [CACHE] line has to say, or None for no line at all.
CASES = [
    ('slow', None),
    ('uid', None),
    ('nodat', 'main_file_cache.dat'),
    ('noidx', 'main_file_cache.idx3'),
    ('hang', 'had not opened in time'),
    ('again', None),
]


def run_case(launch, classes, work, case):
    """What the case printed and how many of its checks failed."""
    name, wanted = case
    where = os.path.join(work, name)
    home, cache = os.path.join(where, 'home'), os.path.join(where, 'cache')
    os.makedirs(home)
    os.makedirs(cache)
    out = ['case: ' + name]
    try:
        run = subprocess.run(launch + ['-Duser.home=' + home,
                              '-Dlostcity.cachedir=' + cache,
                              '-Djava.util.prefs.PreferencesFactory=CacheStartTest$SlowPreferences',
                              '-cp', classes, 'CacheStartTest', name],
                             cwd=where, capture_output=True, text=True, timeout=60)
    except subprocess.TimeoutExpired:
        return out + ['FAIL  %s: still not started after a minute' % name], 1
    lines = run.stdout.splitlines()
    out += [l for l in lines if l.startswith('  ok    ') or l.startswith('FAIL')]
    bad = sum(1 for l in lines if l.startswith('FAIL'))
    if run.returncode != 0 and not bad:
        out += [run.stdout[-1000:], run.stderr[-3000:], 'FAIL  %s: the test crashed' % name]
        bad += 1
    said = [l for l in lines if '[CACHE]' in l]
    if wanted is None:
        ok, what = not said, 'nothing is logged about the store'
    else:
        ok, what = len(said) == 1 and wanted in said[0], 'one line says there is no store, and why (%s)' % wanted
    out.append(('  ok    ' if ok else 'FAIL  ') + what)
    if not ok:
        out += ['      logged: ' + (' | '.join(said) or 'nothing')]
        bad += 1
    return out, bad


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        print('run_cachestarttest: SKIP - needs javac and java on PATH')
        return 2
    launch = [java]
    if os.name != 'nt' and sys.platform != 'darwin' and not os.environ.get('DISPLAY'):
        xvfb = shutil.which('xvfb-run')
        if not xvfb:
            print('run_cachestarttest: SKIP - needs a display, or xvfb-run, to build a Client')
            return 2
        launch = [xvfb, '-a', java]
    bad = 0
    work = tempfile.mkdtemp(prefix='cachestart')
    try:
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        build = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes,
                                '-sourcepath', SRC + os.pathsep + LAUNCHER_SRC,
                                os.path.join(HERE, 'CacheStartTest.java')], capture_output=True, text=True)
        if build.returncode != 0:
            print(build.stderr[-4000:])
            print('FAIL  CacheStartTest does not compile')
            return 1
        for case in CASES:
            out, failed = run_case(launch, classes, work, case)
            print('\n'.join(out))
            bad += failed
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print('run_cachestarttest: %s' % ('PASS' if bad == 0 else 'FAIL'))
    return 0 if bad == 0 else 1


if __name__ == '__main__':
    sys.exit(main())
