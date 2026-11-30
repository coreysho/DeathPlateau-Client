#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_atomicsavetest.py (DeathPlateau-Bugs#131).

    python3 tools/clienttests/mutate_atomicsave.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN - see mutate_guard.workspace.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAVA = os.path.join(ROOT, 'src/main/java/jagex2/client')
ATOMIC = os.path.join(ROOT, 'launcher/src/lostcity/AtomicFile.java')
DISCORD = os.path.join(ROOT, 'launcher/src/lostcity/DiscordSignIn.java')
LAUNCHER = os.path.join(ROOT, 'launcher/src/lostcity/Launcher.java')
RUNNER = os.path.join(HERE, 'run_atomicsavetest.py')

# What every text store's save does now, and the in-place write it replaced.
TEXT_SAVE = 'lostcity.AtomicFile.write(SettingsProfiles.file(FILE_NAME), text.toString().getBytes(java.nio.charset.Charset.defaultCharset()), false);'
IN_PLACE = 'java.nio.file.Files.write(SettingsProfiles.file(FILE_NAME).toPath(), text.toString().getBytes(java.nio.charset.Charset.defaultCharset()));'

MUTS = [
    # THE HELPER: written in place again, or a secret left readable while it is written.
    (ATOMIC, 'AtomicFile writing the file itself again, so a closed client leaves it empty',
     '        File tmp = new File(dir, target.getName() + ".tmp");', '        File tmp = target;'),
    (ATOMIC, 'a secret file not narrowed to its owner',
     '        if (secret) {\n            // These return false', '        if (false) {\n            // These return false'),
    # EACH STORE, back to writing its file in place.
    (os.path.join(JAVA, 'QolSettings.java'), 'the QoL toggles written in place again', TEXT_SAVE, IN_PLACE),
    (os.path.join(JAVA, 'MenuSwaps.java'), 'the menu swaps written in place again', TEXT_SAVE, IN_PLACE),
    (os.path.join(JAVA, 'GroundItemPrefs.java'), 'the ground item rules written in place again', TEXT_SAVE, IN_PLACE),
    (os.path.join(JAVA, 'plugin/hub/HubState.java'), 'the plugin hub\'s list written in place again',
     'lostcity.AtomicFile.write(this.file, text.toString().getBytes(java.nio.charset.Charset.defaultCharset()), false);',
     'java.nio.file.Files.write(this.file.toPath(), text.toString().getBytes(java.nio.charset.Charset.defaultCharset()));'),
    (os.path.join(JAVA, 'DisplaySettings.java'), 'the display settings written in place again',
     '\t\t\tlostcity.AtomicFile.write(f, bytes.toByteArray(), false);',
     '\t\t\tjava.nio.file.Files.write(f.toPath(), bytes.toByteArray());'),
    (DISCORD, 'the Discord sign-in written in place again',
     '            AtomicFile.write(f, bytes.toByteArray(), true);',
     '            java.nio.file.Files.write(f.toPath(), bytes.toByteArray());'),
    (os.path.join(JAVA, 'SettingsProfiles.java'), 'a new profile\'s files copied straight into place again',
     '\t\t\t\tjava.nio.file.Files.copy(from.toPath(), tmp.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);\n\t\t\t\treplace(tmp, to);',
     '\t\t\t\tjava.nio.file.Files.copy(from.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);'),
    (LAUNCHER, 'the old folder\'s client copied straight over the jar again',
     '                Files.copy(oldJar.toPath(), jarPart.toPath(), StandardCopyOption.REPLACE_EXISTING);',
     '                Files.copy(oldJar.toPath(), jar.toPath(), StandardCopyOption.REPLACE_EXISTING);'),
    (LAUNCHER, 'the launcher\'s version written in place again',
     '        AtomicFile.write(version, tag.getBytes(StandardCharsets.UTF_8), false);',
     '        Files.write(version.toPath(), tag.getBytes(StandardCharsets.UTF_8));'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('atomicsave')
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
