#!/usr/bin/env python3
"""Cloud sync of the settings profiles: two computers' settings folders kept the same through the
launcher's Discord sign-in.

    python3 tools/clienttests/run_settingssynctest.py

Compiles SettingsSyncTest with the whole client and launcher and runs it against a fake website on
a loopback port, which keeps the newest of each setting the way the real one does. Two computers
are two home folders and two cache folders in a scratch directory; no player's real settings are
read or written, and nothing leaves this machine. Exit 0 pass, 1 fail.

THE REAL WEBSITE. The same test runs against the real site and the engine's tables with --live:

    node scripts/check-settingssync.mjs --make-db --db /tmp/sync/main.sqlite        # web repo
    DP_DISCORD_DB=/tmp/sync/main.sqlite npm run dev                                 # web repo
    python3 tools/clienttests/run_settingssynctest.py --live http://127.0.0.1:3000

The fixture's three sign-ins are the ones this test uses. Use a fresh fixture for each run: the
test starts from a player who has never synced.
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
TEST = os.path.join(HERE, 'SettingsSyncTest.java')


HOOKS = [
    ('Client.java', 'SettingsSync.start(this.plugins != null ? SettingsSync.forManager(this.plugins) : SettingsSync.direct());',
     'the client starts syncing once its plugins are up, before login'),
    ('Client.java', '\t\tSettingsSync.syncSoon();\n\t\t// System.gc() above is a full collection',
     'logging out syncs'),
    ('Client.java', '\t\t\tthis.plugins.shutdown();\n\t\t}\n\t\t// What the plugins just wrote on their way out, sent - briefly, and never in the way of\n'
     '\t\t// the window closing. Nothing is sent without a launcher sign-in.\n\t\tSettingsSync.syncOnExit(2500L);',
     'closing the game sends the last changes, after the plugins have saved theirs'),
    ('plugin/ui/ProfilesPanel.java', '\t\tthis.rows.add(this.syncSection());',
     'the Profiles page shows the sync switch and when it last synced'),
    ('plugin/ui/Sidebar.java', 'this.hubPanel = new HubPanel(manager.hub());',
     "the hub page and the sync share one hub, so each sees what the other installed"),
]


def hooks():
    """The test drives SettingsSync directly; this is what shows the client calls it."""
    print('')
    print('15. the client calls it')
    ok = True
    for name, text, what in HOOKS:
        with open(os.path.join(SRC, 'jagex2/client', name), encoding='utf-8') as f:
            source = f.read().replace('\r\n', '\n')
        found = source.count(text) == 1
        ok = ok and found
        print('%s %s' % ('  ok  ' if found else 'FAIL  ', what))
    return ok


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_settingssynctest: needs javac and java on PATH')
    work = tempfile.mkdtemp(prefix='settingssync')
    try:
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        sources = [TEST]
        for top in (SRC, os.path.join(ROOT, 'launcher/src')):
            for root, _, files in os.walk(top):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        # In a file rather than on the command line, which Windows caps far below a client's worth.
        argfile = os.path.join(work, 'sources.txt')
        with open(argfile, 'w', encoding='utf-8') as f:
            f.write('\n'.join('"%s"' % s.replace('\\', '/') for s in sources))
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes, '@' + argfile],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_settingssynctest: the client or the test does not compile')
        computers = os.path.join(work, 'computers')
        os.makedirs(computers)
        # Section 13 builds a real Client and PluginManager, which needs a display.
        launcher = []
        if os.name != 'nt' and not os.environ.get('DISPLAY'):
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        cmd = launcher + [java, '-Dfile.encoding=UTF-8', '-cp', classes, 'jagex2.client.SettingsSyncTest', computers]
        cmd += sys.argv[1:]
        r = subprocess.run(cmd, capture_output=True, text=True, cwd=work, timeout=600)
        lines = [l for l in r.stdout.split('\n') if l.strip() and not l.startswith('[')]
        for l in lines:
            print(l)
        if r.returncode != 0:
            # The client's own log of what the syncs did, which is where a failure is explained.
            print('\n'.join([l for l in r.stdout.split('\n') if l.startswith('[')][-40:]))
        if not lines or (r.returncode != 0 and not any(l.startswith('FAIL') for l in lines)):
            # Died part way through: the reason is on stderr, and a run that simply stopped is not
            # a pass.
            print(r.stderr[-4000:])
        hooked = hooks()
        return 0 if r.returncode == 0 and hooked else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
