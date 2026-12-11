#!/usr/bin/env python3
"""Mutation test for the phone half of tools/clienttests/run_hubtest.py (DeathPlateau-Bugs#220):
the hub offering a plugin's phone build, and the loader handing it to Android's dex loader.

    python3 tools/clienttests/mutate_hubphone.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN - see mutate_guard.workspace.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
P = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin')
ENTRY = os.path.join(P, 'hub/HubEntry.java')
CLIENT = os.path.join(P, 'hub/HubClient.java')
LOADER = os.path.join(P, 'PluginLoader.java')
RUNNER = os.path.join(HERE, 'run_hubtest.py')

MUTS = [
    (ENTRY, 'a phone downloads the desktop jar',
     '\t\treturn jagex2.client.plugin.PluginLoader.onPhone() ? this.androidUrl : this.url;',
     '\t\treturn this.url;'),
    (ENTRY, 'a desktop downloads the phone build',
     '\t\treturn jagex2.client.plugin.PluginLoader.onPhone() ? this.androidUrl : this.url;',
     '\t\treturn this.androidUrl.length() > 0 ? this.androidUrl : this.url;'),
    (ENTRY, "a phone build checked against the desktop jar's checksum",
     '\t\treturn jagex2.client.plugin.PluginLoader.onPhone() ? this.androidSha256 : this.sha256;',
     '\t\treturn this.sha256;'),
    (ENTRY, 'the phone checksum compared in whatever case the index wrote it',
     '\t\tthis.androidSha256 = Json.string(object, "androidSha256", "").trim().toLowerCase();',
     '\t\tthis.androidSha256 = Json.string(object, "androidSha256", "").trim();'),
    (ENTRY, 'a phone build url that is not http accepted',
     '\n\t\t\t&& (this.androidUrl.length() == 0 || isHttpUrl(this.androidUrl));', ';'),
    (ENTRY, 'an entry with no phone build offered to phones',
     '\t\treturn jagex2.client.plugin.PluginLoader.onPhone() && this.androidUrl.length() == 0;',
     '\t\treturn false;'),
    (CLIENT, 'installing an entry with no phone build goes ahead on a phone',
     '\t\tif (entry.notOnPhones()) {', '\t\tif (false) {'),
    (CLIENT, 'a "phone build" with no dex in it installed on a phone',
     '\t\t\tif (jagex2.client.plugin.PluginLoader.loadsDex() && jar.getEntry("classes.dex") == null) {',
     '\t\t\tif (false) {'),
    (LOADER, 'a phone loads jars with the desktop loader',
     '\t\t\tif (loadsDex()) {', '\t\t\tif (false) {'),
    (LOADER, 'the jar not made read-only, which Android 14 refuses to load',
     '\t\tif (!file.setReadOnly()) {', '\t\tif (false) {'),
    (LOADER, 'a desktop jar handed to the dex loader',
     '\t\tif (jar.getEntry(DEX_ENTRY) == null) {', '\t\tif (false) {'),
    (LOADER, "the app's phone setting ignored",
     '\t\treturn Boolean.getBoolean(PHONE_PROPERTY) || loadsDex();', '\t\treturn loadsDex();'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('hubphone')
    muts = [m for m in MUTS if not only or only in m[1]]
    print('running %d of %d mutations' % (len(muts), len(MUTS)))
    bad = loose = 0
    for path, why, find, repl in muts:
        n = orig[path].count(find)
        if n != 1:
            print('  SKIP (pattern %s) %s'
                  % ('not found' if n == 0 else 'matches %d times' % n, why))
            bad += 1
            continue
        try:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path].replace(find, repl))
            r = subprocess.run([sys.executable, inside(RUNNER)], capture_output=True, text=True)
        finally:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path])
        fired = [l.strip()[5:].strip() for l in r.stdout.split('\n') if l.startswith('FAIL')]
        if r.returncode == 0:
            print('  %-5s %-80s %s' % ('GREEN', why, 'NOT CAUGHT'))
            bad += 1
        elif fired:
            print('  %-5s %-80s %s' % ('red', why, 'caught by: ' + fired[0][:52]))
        else:
            print('  %-5s %-80s %s' % ('red', why,
                  'caught, but by a non-zero exit with no check named - a crash is not a catch'))
            loose += 1
    print()
    if bad:
        print('%d MUTATIONS SURVIVED OR SKIPPED' % bad)
    elif loose:
        print('every mutation was caught, but %d only by a crash' % loose)
    else:
        print('every mutation was caught, each by a named check')
    return 1 if bad or loose else 0


if __name__ == '__main__':
    sys.exit(main())
