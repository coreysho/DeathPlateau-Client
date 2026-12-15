#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_bankpinkeystest.py (typing a bank PIN on the keyboard).

    python3 tools/clienttests/mutate_bankpinkeys.py [filter]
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
KEYS = os.path.join(J, 'BankPinKeys.java')
CLIENT = os.path.join(J, 'Client.java')
RUNNER = os.path.join(HERE, 'run_bankpinkeystest.py')
# THE RUNNER RUNS IN A COPY (mutate_guard.workspace), so its own default - ../DeathPlateau-Content
# beside ITS root - is beside a temp directory, where there is none. Without this the content
# section skipped on every mutation and "the hint read from the wrong component" survived every
# night from 5 to 15 December, though section 5 has always checked HINT_ID against interface.pack.
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    (KEYS, 'every key sent the moment it is typed, through the layout on screen (the race)',
     '\t\tif (this.waiting) {\n\t\t\tif (!this.answered(keypad)', '\t\tif (false) {\n\t\t\tif (!this.answered(keypad)'),
    (KEYS, 'the answer judged by the labels alone, so a repeated layout waits out the timeout',
     '\t\tfor (int i = 0; i < WATCHED.length; i++) {\n\t\t\tString now = keypad.text(WATCHED[i]);',
     '\t\tfor (int i = 0; i < LABEL_IDS.length; i++) {\n\t\t\tString now = keypad.text(WATCHED[i]);'),
    (KEYS, 'no timeout, so a lost answer jams the keys for good',
     '\t\t\tif (!this.answered(keypad) && now - this.sentAt < TIMEOUT_MS) {', '\t\t\tif (!this.answered(keypad)) {'),
    (KEYS, 'a timeout shorter than a tick, so the next key goes before the answer',
     '\tstatic final long TIMEOUT_MS = 2000L;', '\tstatic final long TIMEOUT_MS = 200L;'),
    (KEYS, 'a key typed while one is out is dropped, as the old debounce did',
     '\t\tif (queued + (waiting ? 1 : 0) >= stillNeeded(keypad)) {', '\t\tif (waiting) {'),
    (KEYS, 'the cap a flat four, not what the PIN still needs, so extras spill into the next stage',
     '\t\tif (queued + (waiting ? 1 : 0) >= stillNeeded(keypad)) {', '\t\tif (queued + (waiting ? 1 : 0) >= 4) {'),
    (KEYS, 'the keypad closing does not forget what was typed',
     '\t\tif (!open) {\n\t\t\tthis.clear();\n\t\t\treturn;\n\t\t}', '\t\tif (!open) {\n\t\t\treturn;\n\t\t}'),
    (KEYS, 'clearing leaves the press that was out still waiting',
     '\t\tthis.queued = 0;\n\t\tthis.waiting = false;\n', '\t\tthis.queued = 0;\n'),
    (KEYS, 'the newest key sent first',
     '\t\tint button = buttonFor(this.queue[0], keypad);', '\t\tint button = buttonFor(this.queue[this.queued - 1], keypad);'),
    (KEYS, 'a digit no label shows yet is thrown away instead of held',
     '\t\t\t// No label shows it yet: try again next cycle.\n\t\t\treturn;',
     '\t\t\tSystem.arraycopy(this.queue, 1, this.queue, 0, --this.queued);\n\t\t\treturn;'),
    (KEYS, 'no snapshot taken at the press, so anything at all reads as answered',
     '\t\t\tthis.seen[i] = keypad.text(WATCHED[i]);', '\t\t\tkeypad.text(WATCHED[i]);'),
    (KEYS, 'the hint read from the wrong component',
     '\tstatic final int HINT_ID = 15313;', '\tstatic final int HINT_ID = 15312;'),
    (CLIENT, 'the game cycle never sends the held digits',
     '\t\t\tthis.cycleBankPinKeys();\n', ''),
    (CLIENT, 'the cycle ignores the setting, so turning it off leaves digits to go',
     '\t\tthis.bankPinKeys.cycle(this.viewportInterfaceId == BANKPIN_MAIN_INTERFACE_ID && QolSettings.on(QolSettings.BANKPIN_KEYS),',
     '\t\tthis.bankPinKeys.cycle(this.viewportInterfaceId == BANKPIN_MAIN_INTERFACE_ID,'),
    (CLIENT, 'number keys work on the keypad with the setting off',
     '} else if (this.viewportInterfaceId == BANKPIN_MAIN_INTERFACE_ID && key >= 48 && key <= 57 && QolSettings.on(QolSettings.BANKPIN_KEYS)) {',
     '} else if (this.viewportInterfaceId == BANKPIN_MAIN_INTERFACE_ID && key >= 48 && key <= 57) {'),
    (CLIENT, 'a typed digit never reaches the queue',
     '\t\t\t\t\t\tthis.bankPinKeys.typed(key - 48, System.currentTimeMillis(), this.bankPinKeypad);\n', ''),
    (CLIENT, 'the button sent as RESUME_PAUSEBUTTON, which the server ignores for these buttons',
     '\t\t\tClient.this.out.p1isaac(79);', '\t\t\tClient.this.out.p1isaac(226);'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isfile(os.path.join(CONTENT, 'pack/interface.pack')):
        print('mutate_bankpinkeys: no content repo at %s (DP_CONTENT) - the id mutations need it' % CONTENT)
        return 2
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('bankpinkeys')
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
                               env=dict(os.environ, DP_CONTENT=CONTENT))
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
