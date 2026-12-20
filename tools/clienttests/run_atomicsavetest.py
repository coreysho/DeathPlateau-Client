#!/usr/bin/env python3
"""Every settings file is replaced whole, never rewritten in place (DeathPlateau-Bugs#131).

WHY. Opening a file for writing empties it before a byte of the new contents goes in, so a client or
launcher closed in between left an empty file and whatever it held was gone with nothing said. Saved
logins went that way first (caught on coreysho/DeathPlateau-Client#55); display settings, menu swaps,
QoL toggles, ground item rules, the plugin hub's list and the launcher's Discord sign-in were all
written the same way. Each now writes beside its file and moves the new one over it, through
lostcity.AtomicFile.

TWO HALVES.
  - AtomicSaveTest saves each store twice in a scratch home and asks that the second save left a
    different file at the path (replaced, not rewritten), nothing half-written beside it, and the
    saved value in it; then kills a process 25 times at random moments while AtomicFile saves, and
    asks that the file is whole every time. Secrets are its owner's alone.
  - THE SOURCE. No code in the client or the launcher may open a file for writing in place except
    the few listed below, each with the reason it is safe. A new store that writes its file the old
    way fails here, by name, before it can lose anybody's settings.

    python3 tools/clienttests/run_atomicsavetest.py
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

WRITERS = re.compile(r'new FileOutputStream\(|new FileWriter\(|Files\.write\(|Files\.newOutputStream\(|'
                     r'Files\.newBufferedWriter\(|new RandomAccessFile\(|Files\.copy\(')

# What may still open a file for writing, and why each is not a settings file written in place.
# Keyed by the file's path under the repository and the line's text, so a moved or reworded line is
# looked at again rather than waved through.
ALLOWED = {
    ('launcher/src/lostcity/AtomicFile.java', 'FileOutputStream out = new FileOutputStream(tmp);'):
        'the one place that writes: to the file beside the target, which is then moved over it',
    ('src/main/java/jagex2/client/DevLog.java', 'writer = new PrintWriter(new FileWriter("dev-client.log", true), true);'):
        'a log, appended to - nothing is emptied',
    ('src/main/java/sign/signlink.java', 'cache_dat = new RandomAccessFile(var1 + "main_file_cache.dat", "rw");'):
        'the game cache, written in place by design and checked on read',
    ('src/main/java/sign/signlink.java', 'cache_idx[var3] = new RandomAccessFile(var1 + "main_file_cache.idx" + var3, "rw");'):
        'the game cache index, as above',
    ('src/main/java/sign/signlink.java', 'FileOutputStream var7 = new FileOutputStream(var1 + savereq);'):
        'a cache file the server sent, fetched again if it is damaged',
    ('src/main/java/jagex2/client/SettingsProfiles.java', 'lockFile = new RandomAccessFile(new File(dir, ".lock"), "rw");'):
        'a lock file, never written to',
    ('src/main/java/jagex2/client/plugin/builtin/DiscordIpc.java', 'final RandomAccessFile file = new RandomAccessFile(path, "rw");'):
        'Discord\'s named pipe (\\\\.\\pipe\\discord-ipc-N), not a file on disk: opening it empties nothing',
    ('src/main/java/jagex2/client/SettingsProfiles.java', 'out = new FileOutputStream(tmp);'):
        'the profile index, written beside itself and moved over (replace)',
    ('src/main/java/jagex2/client/SettingsProfiles.java',
     'java.nio.file.Files.copy(from.toPath(), tmp.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);'):
        'a new profile\'s copy of a file, beside it and moved over (replace)',
    ('src/main/java/jagex2/client/plugin/PluginStore.java', 'writer = new PrintWriter(new FileWriter(tmp));'):
        'a plugin\'s settings, written beside the file and moved over it',
    ('src/main/java/jagex2/client/plugin/hub/HubClient.java', 'out = new FileOutputStream(temp);'):
        'a plugin download, into a temporary file checked before it is installed',
    ('launcher/src/lostcity/Launcher.java', 'try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {'):
        'the client download, into a .part file checked and then moved over the jar',
    ('launcher/src/lostcity/Launcher.java', 'FileOutputStream out = new FileOutputStream(file, true);'):
        'the launcher log, appended to',
    ('launcher/src/lostcity/Launcher.java', 'Files.copy(oldJar.toPath(), jarPart.toPath(), StandardCopyOption.REPLACE_EXISTING);'):
        'the old folder\'s client, copied beside the jar and moved over it',
    ('launcher/src/lostcity/Launcher.java', 'Files.copy(oldVersion.toPath(), versionPart.toPath(), StandardCopyOption.REPLACE_EXISTING);'):
        'the old folder\'s version, copied beside the file and moved over it',
    ('launcher/src/lostcity/Launcher.java', 'Files.copy(jar.toPath(), copy.toPath(), StandardCopyOption.REPLACE_EXISTING);'):
        'launcher-run.jar, copied again right before every hand-over, so a half copy never runs',
    ('src/main/java/jagex2/client/Client.java',
     'java.nio.file.Files.copy(jar.toPath(), copy.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);'):
        'launcher-run.jar, as above, from the client\'s side',
}


def source_checks():
    bad = 0
    found = []
    for base in (SRC, LAUNCHER_SRC):
        for dirpath, _dirs, files in os.walk(base):
            for name in files:
                if not name.endswith('.java'):
                    continue
                path = os.path.join(dirpath, name)
                rel = os.path.relpath(path, ROOT).replace(os.sep, '/')
                with open(path, encoding='utf-8', errors='replace') as f:
                    for n, line in enumerate(f, 1):
                        text = line.strip()
                        if text.startswith('//') or text.startswith('*'):
                            continue
                        if WRITERS.search(text):
                            found.append((rel, n, text))
    unknown = [(rel, n, text) for rel, n, text in found if (rel, text) not in ALLOWED]
    for rel, n, text in unknown:
        print('FAIL  %s:%d opens a file for writing outside AtomicFile: %s' % (rel, n, text))
        print('      write it through lostcity.AtomicFile, or add it to ALLOWED here with why it is safe')
    bad += len(unknown)
    if not unknown:
        print('ok    nothing in the client or the launcher writes a file in place but the %d listed, each for its reason'
              % len(found))
    stale = [k for k in ALLOWED if k not in [(rel, text) for rel, _n, text in found]]
    for rel, text in stale:
        print('FAIL  ALLOWED names a line that is no longer there, so it allows nothing: %s: %s' % (rel, text))
    bad += len(stale)
    return bad


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        print('run_atomicsavetest: SKIP - needs javac and java on PATH')
        return 2
    bad = source_checks()
    work = tempfile.mkdtemp(prefix='atomicsave')
    try:
        # Client and DiscordSignIn by name: the test reaches DiscordSignIn by reflection, and every
        # store compiles with the client.
        build = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', work, '-sourcepath', SRC + os.pathsep + LAUNCHER_SRC,
                                os.path.join(HERE, 'AtomicSaveTest.java'), os.path.join(SRC, 'jagex2/client/Client.java'),
                                os.path.join(LAUNCHER_SRC, 'lostcity/DiscordSignIn.java')], capture_output=True, text=True)
        if build.returncode != 0:
            print(build.stderr[-4000:])
            print('FAIL  AtomicSaveTest does not compile')
            return 1
        run = subprocess.run([java, '-Djava.awt.headless=true', '-cp', work, 'AtomicSaveTest'], capture_output=True, text=True,
                             timeout=600)
        sys.stdout.write(run.stdout)
        if run.returncode != 0:
            if 'FAIL' not in run.stdout:
                print(run.stderr[-4000:])
                print('FAIL  AtomicSaveTest crashed')
            bad += 1
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print('run_atomicsavetest: %s' % ('PASS' if bad == 0 else 'FAIL'))
    return 0 if bad == 0 else 1


if __name__ == '__main__':
    sys.exit(main())
