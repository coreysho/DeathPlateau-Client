#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_keydiagnosticstest.py (what dev-client.log says when a
key does not type).

    python3 tools/clienttests/mutate_keydiagnostics.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN - see mutate_guard.workspace.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
J = os.path.join(ROOT, 'src/main/java/jagex2/client')
DIAG = os.path.join(J, 'KeyDiagnostics.java')
SHELL = os.path.join(J, 'GameShell.java')
CLIENT = os.path.join(J, 'Client.java')
EVENT = os.path.join(J, 'plugin/event/KeyPressed.java')
MANAGER = os.path.join(J, 'plugin/PluginManager.java')
RUNNER = os.path.join(HERE, 'run_keydiagnosticstest.py')

MUTS = [
    (SHELL, 'the key listener never asks the diagnostics, so nothing is written for a player',
     '\t\tKeyDiagnostics.pressed(code, e.getKeyChar(), e.getModifiersEx(), e.isActionKey(), unmapped, ch, this.keyboardLanguage());\n', ''),
    (CLIENT, 'a key a plugin takes is never written',
     '\t\t\t\t\t\tKeyDiagnostics.taken(key, this.plugins.lastKeyTakenBy());\n', ''),
    (MANAGER, 'the plugin that took a key is never recorded, so the log cannot say which',
     '\t\tthis.lastKeyTakenBy = event.consumedBy();\n', ''),
    (EVENT, 'the consumer read from the wrong frame, naming KeyPressed itself',
     '\t\t\t\tString name = stack[1].getClassName();', '\t\t\t\tString name = stack[0].getClassName();'),
    (DIAG, 'a change of keyboard language not written, only remembered',
     '\t\t\t\twrite("keyboard language for the game window changed: " + language + " -> " + locale + held(modifiers)',
     '\t\t\t\tString unused = ("keyboard language for the game window changed: " + language + " -> " + locale + held(modifiers)'),
    (DIAG, 'Ctrl and Alt shortcuts written as keys that did not type',
     ' || (modifiers & (InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK)) != 0', ''),
    (DIAG, 'action keys (F-keys) taken for typing keys',
     '\t\tif (actionKey) {\n\t\t\treturn false;\n\t\t}\n', ''),
    (DIAG, 'the same key written every time it is pressed',
     '\t\t\tif (seen.add("char/" + code + "/" + (int) keyChar + "/" + language)) {', '\t\t\tif (true) {'),
    (SHELL, 'the 2006 drop: a key typed while a tick ran is lost with the unread ones',
     '\t\tif (read < waiting) {\n\t\t\tthis.keyQueueReadPos = waitingTo;\n\t\t}\n',
     '\t\tthis.keyQueueReadPos = this.keyQueueWritePos;\n'),
    (SHELL, 'unread keys never dropped, so typing piles up while no screen reads keys',
     '\t\tif (read < waiting) {\n\t\t\tthis.keyQueueReadPos = waitingTo;\n\t\t}\n', ''),
    (DIAG, 'no cap, so a stuck key fills the log',
     '\t\tif (lines >= MAX_LINES) {\n\t\t\treturn;\n\t\t}\n', ''),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('keydiagnostics')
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
