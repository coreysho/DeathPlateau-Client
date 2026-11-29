#!/usr/bin/env python3
"""Settings profiles, like RuneLite's (DeathPlateau-Bugs#129).

    python3 tools/clienttests/run_settingsprofilestest.py

Compiles SettingsProfilesTest with the whole client and launcher, and runs it with a fake home and
a fake cache folder, so no player's real settings are read or written. Sections 1-7 drive
SettingsProfiles, PluginStore, PluginConfig and DisplaySettings directly; section 8 builds a real
Client and PluginManager (under xvfb-run when there is no display) and switches profiles in it.
Exit 0 pass, 1 fail.
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
TEST = os.path.join(HERE, 'SettingsProfilesTest.java')


HOOK = ('LoginProfiles.remember(arg0);\n'
        '\t\t\t\t// A settings profile linked to this account loads now (DeathPlateau-Bugs#129).\n'
        '\t\t\t\tif (this.plugins != null) {\n'
        '\t\t\t\t\tthis.plugins.onLoginAccepted(arg0);\n')


def login_hook():
    """Section 8 calls onLoginAccepted itself; this is what shows the client does too."""
    with open(os.path.join(SRC, 'jagex2/client/Client.java'), encoding='utf-8') as f:
        client = f.read()
    logins = client.count('LoginProfiles.remember(arg0);')
    hooked = client.count(HOOK)
    print('\n9. the client calls the login hook')
    ok = logins == 2 and hooked == 2
    print('%s both accepted-login paths (login and reconnect) hand the account to the manager (%d of %d)'
          % ('  ok  ' if ok else 'FAIL  ', hooked, logins))
    return ok


def main():
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_settingsprofilestest: needs javac and java on PATH')
    work = tempfile.mkdtemp(prefix='settingsprofiles')
    try:
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        # Every source, not just what the test names: the built-in plugins are loaded by name, so
        # a switch is only tested against the real set of them if they are all compiled.
        sources = [TEST]
        for top in (SRC, os.path.join(ROOT, 'launcher/src')):
            for root, _, files in os.walk(top):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes] + sources,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_settingsprofilestest: does not compile')
        home = os.path.join(work, 'home')
        cache = os.path.join(work, 'cache')
        os.makedirs(home)
        os.makedirs(cache)
        # Section 8 builds a real Client, which needs a display.
        launcher = []
        if os.name != 'nt' and not os.environ.get('DISPLAY'):
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java, '-Dfile.encoding=UTF-8', '-Dlostcity.cachedir=' + cache,
                                       '-Duser.home=' + home, '-cp', classes,
                                       'jagex2.client.plugin.SettingsProfilesTest', home, cache],
                           capture_output=True, text=True, timeout=300, cwd=work)
        # The plugin log lines go to stdout too; only the checks and headings are the report.
        for line in r.stdout.split('\n'):
            if not line.startswith('['):
                print(line)
        if r.returncode != 0 and 'FAIL' not in r.stdout:
            sys.stdout.write(r.stderr[-4000:])
        hooked = login_hook()
        passed = r.returncode == 0 and hooked
        print('\n' + ('EVERY SECTION PASSES' if passed else 'SETTINGS PROFILES FAIL'))
        return 0 if passed else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
