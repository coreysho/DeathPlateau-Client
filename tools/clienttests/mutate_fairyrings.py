#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_fairyringstest.py.

Breaks the Fairy rings plugin one plausible way at a time and checks run_fairyringstest
notices - and notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. The plugin dials a ring by pressing its arrows, and a wrong press is
silent: the dial lands on a plausible code that goes somewhere else, the page still lists thirty
places, and the player pulls the lever anyway. A left taken for a right, a dial counted
alphabetically, a second dial counted from letters that have not caught up - each of those is a
teleport to the wrong end of the map with nothing on screen to say so.

The window section of the suite builds a real Client, so the PluginContext mutations need a
display (or xvfb-run) to be caught, as the nightly job has.

    python3 tools/clienttests/mutate_fairyrings.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN. Mutations go into a throwaway copy of the repository - see
# mutate_guard.workspace - and its check() is the standalone pass that every pattern below still
# matches its source exactly once.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
API = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin')
BUILTIN = os.path.join(API, 'builtin')
DIAL = os.path.join(BUILTIN, 'FairyRingDial.java')
PLUGIN = os.path.join(BUILTIN, 'FairyRingsPlugin.java')
CONTEXT = os.path.join(API, 'PluginContext.java')
PAGE = os.path.join(API, 'ui/PanelPage.java')
GENERATOR = os.path.join(ROOT, 'tools/fairyrings/make_codes.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
RUNNER = os.path.join(HERE, 'run_fairyringstest.py')

MUTS = [
    # ---- TURNING THE DIAL.
    (DIAL, 'three on taken as one back the wrong way',
     '\t\t\tif (turn == 3) {',
     '\t\t\tif (turn == 1) {'),
    (DIAL, 'the left arrow pressed for the right',
     '\t\t\t\t\tout.add(FairyRingCodes.RIGHT[dial]);',
     '\t\t\t\t\tout.add(FairyRingCodes.LEFT[dial]);'),
    (DIAL, 'the dials counted alphabetically, not in turning order',
     '\t\treturn FairyRingCodes.DIALS[dial].indexOf(Character.toUpperCase(letter.charAt(0)));',
     '\t\treturn "ABCDIJKLPQRS".indexOf(Character.toUpperCase(letter.charAt(0))) % 4;'),
    (DIAL, 'the turn taken without wrapping',
     '\t\t\tint turn = (want - at + 4) % 4;',
     '\t\t\tint turn = Math.abs(want - at);'),

    # ---- ONE DIAL AT A TIME.
    (DIAL, 'a second dial counted from letters that have not caught up',
     '\t\tif (this.pending != null) {\n\t\t\tthis.queued',
     '\t\tif (false) {\n\t\t\tthis.queued'),
    (DIAL, 'the letters catching up not noticed, so a queued dial waits for the timeout',
     '\t\tif (this.pending.equals(current) || ++this.pendingAge > TIMEOUT) {',
     '\t\tif (++this.pendingAge > TIMEOUT) {'),
    (DIAL, 'a lost press waited on for ever',
     '\t\tif (this.pending.equals(current) || ++this.pendingAge > TIMEOUT) {',
     '\t\tif (this.pending.equals(current) || ++this.pendingAge > TIMEOUT * 100) {'),

    # ---- WHAT IT SAYS.
    (DIAL, 'RuneLite\'s "Invalid location" for a code this game says does nothing',
     '\t\t\treturn code == null ? "" : "Nothing happens";',
     '\t\t\treturn code == null ? "" : "Invalid location";'),
    (DIAL, 'a code\'s gate left off the place',
     '\t\treturn needs.length() == 0 ? FairyRingCodes.PLACE[i]',
     '\t\treturn true ? FairyRingCodes.PLACE[i]'),

    # ---- SEARCHING.
    (DIAL, 'a search that cares about case',
     '\t\tString q = query == null ? "" : query.trim().toLowerCase();',
     '\t\tString q = query == null ? "" : query.trim();'),
    (DIAL, 'RuneLite\'s spaces left in a code search',
     '\t\tString squashed = q.replace(" ", "");',
     '\t\tString squashed = q;'),
    (DIAL, 'what a code needs not searched',
     '\t\t\t\t|| FairyRingCodes.NEEDS[i].toLowerCase().contains(q)) {',
     '\t\t\t\t) {'),

    # ---- THE PAGE.
    (PLUGIN, 'the page opening every tick the dial is open, or with the setting off',
     '\t\treturn opened && this.autoOpen;',
     '\t\treturn nowOpen;'),
    (PLUGIN, 'the dial remembered after the window closes, so Dial is offered with none open',
     '\t\tif (!nowOpen) {\n\t\t\tthis.current = null;',
     '\t\tif (!nowOpen) {'),
    (PLUGIN, 'a refused press leaving the dial waited on',
     '\t\t\t\t// The window went, or the button would not take: nothing after it can land.\n\t\t\t\tthis.dial.reset();',
     '\t\t\t\t// The window went, or the button would not take: nothing after it can land.'),
    (PLUGIN, 'the search waiting for Enter',
     '\t\tpublic boolean searchAsYouType() {\n\t\t\treturn true;',
     '\t\tpublic boolean searchAsYouType() {\n\t\t\treturn false;'),
    (PAGE, 'every page searching on every keystroke, the hiscores included',
     '\t\t\t\tif (shown != null && shown.searchAsYouType) {',
     '\t\t\t\tif (shown != null) {'),

    # ---- THE CLIENT.
    (CONTEXT, 'any component pressable, not only a button',
     '\t\tif (com == null || com.buttonType != 1 || com.clientCode != 0) {',
     '\t\tif (com == null || com.clientCode != 0) {'),
    (CONTEXT, 'a client-coded button pressed without its client code',
     '\t\tif (com == null || com.buttonType != 1 || com.clientCode != 0) {',
     '\t\tif (com == null || com.buttonType != 1) {'),
    (CONTEXT, 'the press sent as a continue rather than IF_BUTTON',
     '\t\tthis.client.out.p1isaac(79);\n\t\tthis.client.out.p2(comId);\n\t\treturn true;',
     '\t\tthis.client.out.p1isaac(226);\n\t\tthis.client.out.p2(comId);\n\t\treturn true;'),
    # ---- ONLY THE DIAL (DeathPlateau-Bugs#201): clickComponent was a click with no mouse behind
    # it for any button of any open window - a bot hook. Now it turns the dial and nothing else.
    (CONTEXT, 'any ordinary button pressable again, the bot hook that was',
     '\t\tif (!isDialArrow(comId)) {\n\t\t\treturn false;\n\t\t}\n',
     ''),
    (CONTEXT, 'the lever pressable, so a plugin could send the player travelling',
     '\t\t\tif (comId == FairyRingCodes.LEFT[d] || comId == FairyRingCodes.RIGHT[d]) {',
     '\t\t\tif (comId == FairyRingCodes.LEFT[d] || comId == FairyRingCodes.RIGHT[d] || comId == FairyRingCodes.ENTER) {'),
    (CONTEXT, 'the right arrows refused, so the dial only turns one way',
     '\t\t\tif (comId == FairyRingCodes.LEFT[d] || comId == FairyRingCodes.RIGHT[d]) {',
     '\t\t\tif (comId == FairyRingCodes.LEFT[d]) {'),
    (CONTEXT, 'text read off a component that is not in the open window',
     '\t\tif (this.locateInMainWindow(comId) == null) {\n\t\t\treturn null;\n\t\t}\n\t\tComponent com = component(comId);\n\t\treturn com == null ? null : com.text;',
     '\t\tComponent com = component(comId);\n\t\treturn com == null ? null : com.text;'),

    # ---- THE TABLE.
    (GENERATOR, 'the generator weighting dial 1 highest, the encoding the content gave up',
     '        total += at << (2 * i)',
     '        total += at << (2 * (2 - i))'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in (DIAL, PLUGIN, CONTEXT, PAGE, GENERATOR):
        orig[path] = read_source(path)
    if not os.path.isdir(CONTENT):
        print('no content repo at %s - the mutations only it can catch will survive, honestly'
              % CONTENT)
    env = dict(os.environ, DP_CONTENT=CONTENT)
    _work, inside = workspace('fairyrings')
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
