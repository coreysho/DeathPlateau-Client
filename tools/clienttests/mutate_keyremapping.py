#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_keyremappingtest.py.

Breaks the Key Remapping plugin, and the client hooks it hangs on, one plausible way at a time, and
checks run_keyremappingtest notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every one of these is a keyboard that still mostly works: W turning the
camera the wrong way, a camera that keeps turning after the key is let go, W turning the camera in
the middle of a bank search, a line left over sent by the Enter that only meant to unlock, Escape
that leaves chat and closes the bank too, locked keys still typed, a number key or an F-key
switching the side tab, which no key does here.

    python3 tools/clienttests/mutate_keyremapping.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client')
PLUGIN = os.path.join(CLIENT, 'plugin/builtin/KeyRemappingPlugin.java')
CLIENT_JAVA = os.path.join(CLIENT, 'Client.java')
GAMESHELL = os.path.join(CLIENT, 'GameShell.java')
RUNNER = os.path.join(HERE, 'run_keyremappingtest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    # ---- THE CAMERA.
    (PLUGIN, 'W answered as the down arrow',
     '\t\t\tif (code == keyCode(this.up)) {\n\t\t\t\treturn 3;',
     '\t\t\tif (code == keyCode(this.up)) {\n\t\t\t\treturn 4;'),
    (PLUGIN, 'a release not answered as its press, so the camera keeps turning',
     '\t\t\treturn was == null ? key : was.intValue();',
     '\t\t\treturn key;'),
    (GAMESHELL, 'the key listener not asking on a release at all',
     '\t\tch = (char) this.remapKey(code, ch, false); // Key Remapping: releases the arrow it pressed\n',
     ''),
    (PLUGIN, 'a lower-case binding read as its character, so "w" binds nothing',
     "\t\t\treturn c - 'a' + 'A'; // VK_A..VK_Z are the capitals",
     '\t\t\treturn c;'),

    # ---- OTHER TEXT BOXES.
    (PLUGIN, 'keys remapped while another text box is open',
     '\t\tif (!this.ctx.isLoggedIn() || this.ctx.isTextInputOpen()) {',
     '\t\tif (!this.ctx.isLoggedIn()) {'),
    (PLUGIN, 'keys remapped on the login screen',
     '\t\tif (!this.ctx.isLoggedIn() || this.ctx.isTextInputOpen()) {',
     '\t\tif (this.ctx.isTextInputOpen()) {'),
    (CLIENT_JAVA, 'the bank PIN keypad not counted as a text box',
     '\t\t\t|| this.viewportInterfaceId == BANKPIN_MAIN_INTERFACE_ID\n',
     ''),

    # ---- LOCKING AND UNLOCKING.
    (PLUGIN, 'the Enter that unlocks not swallowed, so a left-over line is sent by it',
     '\t\t\treturn key == ENTER ? 0 : key;',
     '\t\t\treturn key;'),
    (PLUGIN, 'Enter that sends the line not locking chat again',
     '\t\t\t\tthis.lock(); // the line goes as it always does, and chat is locked again\n',
     ''),
    (PLUGIN, "'/' and ':' not unlocking",
     "\t\tif (chatLine && (key == ENTER || key == '/' || key == ':')) {",
     '\t\tif (chatLine && key == ENTER) {'),
    (PLUGIN, 'Escape out of chat not swallowed, so it closes the bank too',
     '\t\t\tthis.clearOnEscape = false;\n\t\t\tevent.consume();',
     '\t\t\tthis.clearOnEscape = false;'),
    (PLUGIN, 'Escape out of chat leaving the line typed',
     '\t\t\tthis.ctx.clearChatInput();\n',
     ''),
    (PLUGIN, 'Backspace locking only on an already empty line',
     '\t\t\tif (key == BACKSPACE && this.ctx.getChatInput().length() <= 1) {',
     '\t\t\tif (key == BACKSPACE && this.ctx.getChatInput().length() == 0) {'),
    (PLUGIN, 'locked chat still taking letters',
     '\t\tif (key == BACKSPACE || key >= 32 && key <= 126) {',
     '\t\tif (key == BACKSPACE) {'),
    (PLUGIN, 'a login keeping chat unlocked',
     '\t\t// every login starts locked, with nothing held over from the last\n\t\tthis.typing = false;',
     '\t\t// every login starts locked, with nothing held over from the last'),
    (PLUGIN, 'no "Press Enter to Chat..." on the locked line',
     '\t\treturn this.typing ? null : PRESS_ENTER_TO_CHAT;',
     '\t\treturn null;'),

    # ---- ESCAPE AND SPACE, AND NO TAB KEYS.
    (PLUGIN, 'the Escape stand-in working with a conversation open, as RuneLite never does',
     '\t\tif (!dialogue && code == keyCode(this.esc)) {',
     '\t\tif (code == keyCode(this.esc)) {'),
    (PLUGIN, 'a number key taken for a side tab again (swallowed, as the old F-key remap did)',
     '\t\tif (!dialogue && code == keyCode(this.esc)) {',
     '\t\tif (!dialogue && code >= 49 && code <= 57) {\n\t\t\treturn 0;\n\t\t}\n'
     '\t\tif (!dialogue && code == keyCode(this.esc)) {'),
    (PLUGIN, 'the F-keys opening side tabs again',
     '\t\tif (!this.ctx.isChatInputFocused()) {\n\t\t\treturn;\n\t\t}',
     '\t\tif (key >= 1008 && key <= 1019 && this.ctx.openTab(key - 1008)) {\n\t\t\tevent.consume();\n\t\t\treturn;\n\t\t}\n'
     '\t\tif (!this.ctx.isChatInputFocused()) {\n\t\t\treturn;\n\t\t}'),
    (PLUGIN, 'the space key remapped in an options box, which never listens for space',
     '\t\tif (dialogue && !optionsDialogue && code == keyCode(this.space)) {',
     '\t\tif (dialogue && code == keyCode(this.space)) {'),
]

def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    _work, inside = workspace('keyremapping')
    env = dict(os.environ, DP_CONTENT=CONTENT)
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
            r = subprocess.run([sys.executable, inside(RUNNER)], capture_output=True, text=True,
                               timeout=900, env=env)
        except subprocess.TimeoutExpired:
            print('  %-5s %-76s %s' % ('HUNG', why, 'the suite never finished - not a catch'))
            loose += 1
            continue
        finally:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path])
        fired = [l.strip()[5:].strip() for l in r.stdout.split('\n') if l.startswith('FAIL')]
        if r.returncode == 0:
            print('  %-5s %-76s %s' % ('GREEN', why, 'NOT CAUGHT'))
            bad += 1
        elif fired:
            print('  %-5s %-76s %s' % ('red', why, 'caught by: ' + fired[0][:44]))
        else:
            print('  %-5s %-76s %s' % ('red', why,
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
