#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_chatfiltertest.py.

Breaks Chat filter one plausible way at a time and checks run_chatfiltertest notices - and
notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below leaves a filter that runs and censors something. A
case-sensitive word list, a dot taken as any letter, a bad regex that takes the good ones down
with it, an asterisk count that gives away the word, a friend censored against the setting, a
trade request filtered as game chat, a tag asterisked into "@***@", a collapse that leaves the
older copy behind: each is a chatbox that looks right on the line somebody happened to test.

    python3 tools/clienttests/mutate_chatfilter.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAVA = os.path.join(ROOT, 'src/main/java/jagex2/client')
PLUGIN = os.path.join(JAVA, 'plugin/builtin/ChatFilterPlugin.java')
MANAGER = os.path.join(JAVA, 'plugin/PluginManager.java')
CLIENT = os.path.join(JAVA, 'Client.java')
RUNNER = os.path.join(HERE, 'run_chatfiltertest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    # ---- THE LISTS.
    (PLUGIN, 'the words matched case-sensitively',
     '\t\t\tnext.add(Pattern.compile(Pattern.quote(this.accents(words.get(i))), Pattern.CASE_INSENSITIVE));',
     '\t\t\tnext.add(Pattern.compile(Pattern.quote(this.accents(words.get(i)))));'),
    (PLUGIN, 'a word taken as a regular expression',
     '\t\t\tnext.add(Pattern.compile(Pattern.quote(this.accents(words.get(i))), Pattern.CASE_INSENSITIVE));',
     '\t\t\tnext.add(Pattern.compile(this.accents(words.get(i)), Pattern.CASE_INSENSITIVE));'),
    (PLUGIN, 'the regex list read one per line only, not ;;',
     '\t\tString[] parts = text.split("\\r?\\n|;;");',
     '\t\tString[] parts = text.split("\\r?\\n");'),
    (PLUGIN, 'a bad regex taking the list down with it',
     '\t\t\t} catch (PatternSyntaxException error) {\n\t\t\t\t// RuneLite\'s: a bad pattern is left out, and the rest still filter\n\t\t\t}',
     '\t\t\t} catch (PatternSyntaxException error) {\n\t\t\t\treturn new ArrayList<Pattern>();\n\t\t\t}'),
    (PLUGIN, 'Strip accents ignored',
     '\t\treturn this.stripAccents ? stripAccents(text) : text;',
     '\t\treturn text;'),
    (PLUGIN, 'the list never read again after it changes',
     '\t\tif (key.equals(this.patternsFor)) {',
     '\t\tif (this.patternsFor != null) {'),

    # ---- CENSORING.
    (PLUGIN, 'one asterisk short over every match',
     '\t\t\t\tfor (int i = m.start(); i < m.end(); i++) {',
     '\t\t\t\tfor (int i = m.start(); i < m.end() - 1; i++) {'),
    (PLUGIN, 'Censor message removing the line instead',
     '\t\t\t\tif (CENSOR_MESSAGE.equals(this.filterType)) {\n\t\t\t\t\treturn CENSORED;',
     '\t\t\t\tif (CENSOR_MESSAGE.equals(this.filterType)) {\n\t\t\t\t\treturn null;'),
    (PLUGIN, 'Remove message censoring instead',
     '\t\t\t\tif (REMOVE_MESSAGE.equals(this.filterType)) {\n\t\t\t\t\treturn null;\n\t\t\t\t}\n\t\t\t\tif (CENSOR_MESSAGE',
     '\t\t\t\tif (REMOVE_MESSAGE.equals(this.filterType) && false) {\n\t\t\t\t\treturn null;\n\t\t\t\t}\n\t\t\t\tif (CENSOR_MESSAGE'),
    (PLUGIN, 'a filtered name not filtered',
     '\t\tboolean byName = sender != null && this.nameFiltered(sender);',
     '\t\tboolean byName = false;'),
    (PLUGIN, 'a name matched with its icon tags in it',
     '\t\tString name = ChatMatcher.displayName(this.accents(sender == null ? "" : sender));',
     '\t\tString name = this.accents(sender == null ? "" : sender);'),
    (PLUGIN, 'colour tags asterisked like words',
     '\t\t\tif (tags && i + 4 < message.length() && message.charAt(i) == \'@\'',
     '\t\t\tif (false && i + 4 < message.length() && message.charAt(i) == \'@\''),

    # ---- WHO AND WHAT.
    (PLUGIN, 'your own lines filtered',
     '\t\tif (this.people.isSelf(name)) {\n\t\t\treturn false;',
     '\t\tif (this.people.isSelf(name) && false) {\n\t\t\treturn false;'),
    (PLUGIN, 'friends filtered with Filter friends off',
     '\t\tif (!this.filterFriends && this.people.isFriend(name)) {',
     '\t\tif (this.filterFriends && this.people.isFriend(name)) {'),
    (PLUGIN, 'clan members filtered with the setting off',
     '\t\treturn this.filterClanChat || !this.people.isClanMember(name);',
     '\t\treturn true;'),
    (PLUGIN, 'game chat filtered with the setting off',
     '\t\t} else if (isGameChat(type) && this.filterGameChat) {',
     '\t\t} else if (isGameChat(type)) {'),
    (PLUGIN, 'trade requests and login notices counted as game chat',
     '\t\treturn type == GAME;\n\t}\n\n\t/** Public chat',
     '\t\treturn type == GAME || type == 4 || type == 5;\n\t}\n\n\t/** Public chat'),
    (PLUGIN, 'the words over a friend\'s head censored',
     '\t\tif (!this.canFilterPlayer(sender)) {\n\t\t\treturn message;',
     '\t\tif (false) {\n\t\t\treturn message;'),

    # ---- REPEATS.
    (PLUGIN, 'a collapsed line leaving its older copy behind',
     '\t\t\t\tthis.chatbox.remove(previous);',
     '\t\t\t\tthis.chatbox.getClass();'),
    (PLUGIN, 'the count left off a collapsed line',
     '\t\t\treturn out + " (" + seen.count + ")";',
     '\t\t\treturn out;'),
    (PLUGIN, 'player chat collapsed under the game chat switch',
     '\t\treturn isPublic(type) ? this.collapsePlayerChat : isGameChat(type) && this.collapseGameChat;',
     '\t\treturn isPublic(type) ? this.collapseGameChat : isGameChat(type) && this.collapseGameChat;'),
    (PLUGIN, 'the repeat filter one late',
     '\t\tif (isPublic(type) && this.maxRepeatedPublicChats > 0 && seen.count > this.maxRepeatedPublicChats) {',
     '\t\tif (isPublic(type) && this.maxRepeatedPublicChats > 0 && seen.count > this.maxRepeatedPublicChats + 1) {'),
    (PLUGIN, 'a line put back after a login counted as a repeat',
     '\t\tif (out == null || restored || !(isPublic(type) || isGameChat(type))) {',
     '\t\tif (out == null || !(isPublic(type) || isGameChat(type))) {'),
    (PLUGIN, 'the same player in another case counted apart',
     '\t\tString key = ChatMatcher.displayName(sender).toLowerCase() + ":" + message;',
     '\t\tString key = ChatMatcher.displayName(sender) + ":" + message;'),
    (PLUGIN, 'the repeat cache never forgetting',
     '\t\t\treturn this.size() > MAX_DUPLICATES;',
     '\t\t\treturn false;'),

    # ---- THE CLIENT.
    (CLIENT, 'the filter asked and its answer ignored',
     '\t\tif (this.plugins != null && (arg2 = this.plugins.filterChatMessage(arg0, arg2, arg3)) == null) {',
     '\t\tif (this.plugins != null && this.plugins.filterChatMessage(arg0, arg2, arg3) == null) {'),
    (CLIENT, 'the other plugins told what the chatbox shows, not what arrived',
     '\t\t\tthis.plugins.onChatMessage(arg0, arrived, arg3);\n\t\t}\n\t}',
     '\t\t\tthis.plugins.onChatMessage(arg0, arg2, arg3);\n\t\t}\n\t}'),
    (MANAGER, 'a filter told the number of the message before, so a collapse takes the wrong line',
     '\t\tint id = this.client == null ? 0 : this.client.lastMessageId + 1;',
     '\t\tint id = this.client == null ? 0 : this.client.lastMessageId;'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    env = dict(os.environ, DP_CONTENT=CONTENT)
    _work, inside = workspace('chatfilter')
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
