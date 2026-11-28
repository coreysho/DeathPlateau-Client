#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_screenshotstest.py.

Breaks the Screenshot plugin one plausible way at a time and checks run_screenshotstest notices -
and notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every break below still takes pictures. A shot taken the frame the message
arrives is a picture of the moment before the level-up box; a chest window reopened is a second
chest; a stack valued as one item is a valuable drop missed; a capture frame that forgets to give
PixMap.target back sends every later frame of the fixed layout through the capture's copy; a name
that keeps its slashes writes outside the folder. None of it throws, and nobody looks for the
screenshot that was not taken.

    python3 tools/clienttests/mutate_screenshots.py [filter]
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
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
RULES = os.path.join(BUILTIN, 'ScreenshotRules.java')
PLUGIN = os.path.join(BUILTIN, 'ScreenshotPlugin.java')
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client/Client.java')
RUNNER = os.path.join(HERE, 'run_screenshotstest.py')

MUTS = [
    # ---- WHAT IS ONE.
    (RULES, 'a line in public chat read as the game saying it',
     '\t\tif (type != 0 || raw == null) {',
     '\t\tif (raw == null) {'),
    (RULES, 'colour tags left on, so a collection log item is named "@dre@Abyssal whip"',
     '\t\tString text = untag(raw).trim();',
     '\t\tString text = raw.trim();'),
    (RULES, 'RuneLite\'s "Oh dear, you are dead!" in place of the content\'s',
     '\tstatic final String DEATH_TEXT = "Oh dear you are dead!";',
     '\tstatic final String DEATH_TEXT = "Oh dear, you are dead!";'),
    (RULES, 'the pet that goes into the pack forgotten',
     '\t\t"You feel something weird sneaking into your backpack.",\n',
     ''),

    # ---- WHEN.
    (RULES, 'a shot taken the frame its trigger is seen, before a finished frame has it',
     '\t\t\tboolean settled = p.metAt >= 0 && p.age - p.metAt >= SETTLE;',
     '\t\t\tboolean settled = p.metAt >= 0;'),
    (RULES, 'a level up not waiting for its box',
     '\t\t\t\t|| p.chat && game.chatInterface() != -1;',
     '\t\t\t\t|| p.chat;'),
    (RULES, 'a level up with the box switched off never taken',
     '\t\t\tif (!settled && p.age < WAIT_TICKS) {',
     '\t\t\tif (!settled) {'),
    (RULES, 'two levels in one skill at once taken twice',
     '\t\t\tif (stat >= 0 && this.on(LEVEL) && !this.levelPending(stat)) {',
     '\t\t\tif (stat >= 0 && this.on(LEVEL)) {'),
    (RULES, 'a window counted while it is open rather than as it opens',
     '\t\tif (viewport != this.lastViewport) {',
     '\t\tif (viewport != -1) {'),

    # ---- QUESTS, CASKETS AND CHESTS.
    (RULES, 'the quest scroll\'s " Quest" left on the name',
     '\t\tif (text.endsWith(" Quest")) {',
     '\t\tif (text.endsWith(" Quest!!")) {'),
    (RULES, 'the scroll\'s line break left in the quest\'s name',
     '\t\tString text = untag(line).replace("\\\\n", " ").replace(\'\\n\', \' \').trim();',
     '\t\tString text = untag(line).replace(\'\\n\', \' \').trim();'),
    (RULES, 'an old casket\'s count given to a new one',
     '\t\tif (this.clueTier == null || this.clueAge >= CLUE_MEMORY) {',
     '\t\tif (this.clueTier == null) {'),
    (RULES, 'a Barrows window reopened counted as a second chest',
     '\t\t\t\treturn game.interfaceText(BARROWS_SUBTITLE).indexOf(BARROWS_NEW) >= 0 ? "Barrows" : null;',
     '\t\t\t\treturn "Barrows";'),
    (RULES, 'a Barrows chest filed with the clue caskets',
     '\t\t\tdue.add(new Shot(p.kind, p.namer == NAME_BARROWS ? FOLDERS[BOSS] : FOLDERS[p.kind], name));',
     '\t\t\tdue.add(new Shot(p.kind, FOLDERS[p.kind], name));'),

    # ---- DROPS.
    (RULES, 'a stack valued as one of it',
     '\t\t\tlong worth = game.objValue(item.id) * (long) item.count;',
     '\t\t\tlong worth = game.objValue(item.id);'),
    (RULES, 'a player\'s loot counted as a valuable drop',
     '\t\tif (!LootReceived.NPC.equals(event.type) || !this.on(VALUABLE) || game == null) {',
     '\t\tif (!this.on(VALUABLE) || game == null) {'),
    (RULES, 'the threshold fixed rather than the setting\'s',
     '\t\tint threshold = Math.max(0, this.switches.valuableThreshold());',
     '\t\tint threshold = 100000;'),

    # ---- THE FILE.
    (RULES, 'a name that can climb out of the screenshots folder',
     '\t\t\t\t|| c == \' \' || c == \'-\' || c == \'_\';\n\t\t\tout.append(ok ? c : \'_\');\n\t\t}\n\t\tString folder',
     '\t\t\t\t|| c == \' \' || c == \'-\' || c == \'_\' || c == \'.\' || c == \'/\';\n\t\t\tout.append(ok ? c : \'_\');\n\t\t}\n\t\tString folder'),
    (RULES, 'a slash kept in a file name',
     '\t\t\tboolean bad = c < 32 || c == \'<\' || c == \'>\' || c == \':\' || c == \'"\' || c == \'/\' || c == \'\\\\\'',
     '\t\t\tboolean bad = c < 32 || c == \'<\' || c == \'>\' || c == \':\' || c == \'"\' || c == \'\\\\\''),
    (PLUGIN, 'a second picture in the same second overwriting the first',
     '\t\t\tfor (int n = 2; file.exists() && n < 100; n++) {',
     '\t\t\tfor (int n = 2; file.exists() && n < 2; n++) {'),

    # ---- THE PLUGIN.
    (PLUGIN, 'the hotkey also typed into the game',
     '\t\t\tevent.consume();\n\t\t\tthis.rules.manual();',
     '\t\t\tthis.rules.manual();'),
    (PLUGIN, 'Open opening the folder of every account rather than the player\'s',
     '\t\topener.open(account == null ? dir : new File(dir, account));',
     '\t\topener.open(dir);'),
    (PLUGIN, 'the chatbox never told where the picture went',
     '\t\tif (this.notifyWhenTaken && this.ctx != null) {',
     '\t\tif (!this.notifyWhenTaken && this.ctx != null) {'),

    # ---- THE CLIENT'S CAPTURE.
    (CLIENT, 'the fixed layout\'s areas not copied, so the picture is black',
     '\t\t\tcopyRect(area.data, area.width, 0, 0, area.width, area.height, this.captureFixed, Layout.FIXED_W, Layout.FIXED_H, x, y);',
     '\t\t\t;'),
    (CLIENT, 'the stone not redrawn, so a capture frame has holes where it was not',
     '\t\t\tthis.redrawFrame = true;\n\t\t\tthis.captureTarget = PixMap.target;',
     '\t\t\tthis.captureTarget = PixMap.target;'),
    (CLIENT, 'PixMap.target not given back after a capture',
     '\t\t\tPixMap.target = this.captureTarget;\n',
     ''),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in (RULES, PLUGIN, CLIENT):
        orig[path] = read_source(path)
    _work, inside = workspace('screenshots')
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
                               timeout=900)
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
