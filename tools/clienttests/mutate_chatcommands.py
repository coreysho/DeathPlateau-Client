#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_chatcommandstest.py.

Breaks the Chat Commands plugin one plausible way at a time and checks run_chatcommandstest
notices - and notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every break below still answers. "!lvl hp" with somebody's Strength; a rank
of nothing printed as "Rank: 0"; a total past two billion wrapped negative; your own private message
answered with the recipient's figures; three commands as three requests; an answer written over the
wrong line because the chat moved, or into two lines in the wrong order. Each one is a sentence in
the chatbox that looks like the hiscores said it.

    python3 tools/clienttests/mutate_chatcommands.py [filter]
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
COMMANDS = os.path.join(BUILTIN, 'ChatCommands.java')
LOOKUPS = os.path.join(BUILTIN, 'ChatLookups.java')
PLUGIN = os.path.join(BUILTIN, 'ChatCommandsPlugin.java')
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client/Client.java')
MANAGER = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/PluginManager.java')
RUNNER = os.path.join(HERE, 'run_chatcommandstest.py')

MUTS = [
    # ---- WHAT A LINE ASKS.
    (COMMANDS, '!lvl hp read as Strength',
     '\t\tskill(3, "hp", "hit", "hits", "hitpoint", "health");',
     '\t\tskill(2, "hp", "hit", "hits", "hitpoint", "health");'),
    (COMMANDS, 'a command anywhere in the line, not only at its start',
     '\t\tif (line.length() < 2 || line.charAt(0) != \'!\') {',
     '\t\tif (line.indexOf(\'!\') < 0) {\n\t\t\treturn null;\n\t\t}\n\t\tline = line.substring(line.indexOf(\'!\'));\n\t\tif (line.length() < 2) {'),
    (COMMANDS, 'a game message taken for somebody asking',
     '\t\treturn type == 1 || type == 2 || type == 3 || type == 6 || type == 7 || type == 11;',
     '\t\treturn type == 0 || type == 1 || type == 2 || type == 3 || type == 6 || type == 7 || type == 11;'),
    (COMMANDS, 'your own private message looked up under its recipient',
     '\t\tif (type == 6) {',
     '\t\tif (type == 66) {'),
    (COMMANDS, 'the crown left on the name, so the site is asked about "@cr1@Lord Fooby"',
     '\t\twhile (name.length() >= 5 && name.charAt(0) == \'@\' && name.charAt(4) == \'@\') {',
     '\t\tif (name.length() >= 5 && name.charAt(0) == \'@\' && name.charAt(4) == \'@\') {'),

    # ---- THE ANSWER.
    (COMMANDS, 'a skill nobody ranks said as "Rank: 0"',
     '\t\treturn rank > 0 ? " Rank: " + LootTracker.commas(rank) : "";',
     '\t\treturn " Rank: " + LootTracker.commas(rank);'),
    (COMMANDS, 'total experience squeezed into an int',
     '\t\t\t\t\t+ LootTracker.commas(HiscorePlugin.Player.number(o, "xp")) + rank(HiscorePlugin.Player.number(o, "rank"));',
     '\t\t\t\t\t+ LootTracker.commas((int) HiscorePlugin.Player.number(o, "xp")) + rank(HiscorePlugin.Player.number(o, "rank"));'),
    (COMMANDS, 'a boss the site has no row for left unanswered rather than 0',
     '\t\t\t\t\t\treturn BOSSES[i] + " kill count: 0";',
     '\t\t\t\t\t\treturn null;'),
    (COMMANDS, '!cmb\'s Attack read from Hitpoints',
     '\t\t\t\t\t+ " A: " + level(player, 0) + " S: "',
     '\t\t\t\t\t+ " A: " + level(player, 3) + " S: "'),
    (COMMANDS, 'quest points found by any tracked row',
     '\t\t\t\t\tif ("quest".equals(Json.string(t, "key", "")) || squash(Json.string(t, "label", "")).equals("questpoints")) {',
     '\t\t\t\t\tif (true) {'),

    # ---- ASKING THE SITE.
    (LOOKUPS, 'a second request for a name already being fetched',
     '\t\tif (this.asking.contains(key)) {\n\t\t\treturn;\n\t\t}',
     ''),
    (LOOKUPS, 'the same player written two ways asked about twice',
     '\t\treturn HiscorePlugin.clean(name).toLowerCase(Locale.ROOT);',
     '\t\treturn name;'),
    (LOOKUPS, 'a kept answer never used',
     '\t\tif (have != null && now - have.at < FRESH_MS) {',
     '\t\tif (have != null && false) {'),
    (LOOKUPS, 'a kept answer used forever',
     '\t\tif (have != null && now - have.at < FRESH_MS) {',
     '\t\tif (have != null) {'),
    (LOOKUPS, 'a request the stopped executor refused left in flight for ever',
     '\t\t\tthis.asking.remove(key);\n\t\t\tthis.waiting.remove(key);',
     ''),

    # ---- THE LINE.
    (CLIENT, 'the number not moved with its line, so a rewrite finds nothing once chat moves on',
     '\t\t\tthis.messageId[var5] = this.messageId[var5 - 1];\n',
     ''),
    (CLIENT, 'a rewritten answer\'s two lines put in the wrong order',
     '\t\t\tint line = n - 1 - i;',
     '\t\t\tint line = i;'),
    (CLIENT, 'the second line of an answer not marked as carrying on',
     '\t\t\tthis.messageCont[at] = line > 0;',
     '\t\t\tthis.messageCont[at] = false;'),
    (CLIENT, 'a line of the older chat lost under a rewrite',
     '\t\tfor (int from = high + 1, at = low + n; at < 100; from++, at++) {',
     '\t\tfor (int from = high + 2, at = low + n; at < 100; from++, at++) {'),
    (MANAGER, 'the plugins told every message is number 0',
     '\t\t\t\tthis.client.lastMessageId));',
     '\t\t\t\t0));'),
    (PLUGIN, 'the level command\'s setting ignored',
     '\t\t\tcase ChatCommands.LEVEL:\n\t\t\t\treturn this.lvl;',
     '\t\t\tcase ChatCommands.LEVEL:\n\t\t\t\treturn true;'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in (COMMANDS, LOOKUPS, PLUGIN, CLIENT, MANAGER):
        orig[path] = read_source(path)
    _work, inside = workspace('chatcommands')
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
