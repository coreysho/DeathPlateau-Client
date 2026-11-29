#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_chatnotificationstest.py.

Breaks Chat notifications one plausible way at a time and checks run_chatnotificationstest
notices - and notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below leaves a plugin that runs and highlights something.
A case-sensitive word list, a name that only matches with spaces, a yell notified as a broadcast,
your own lines lit up, a colour that falls off the line as the next one arrives: each is a chatbox
that looks fine on the line somebody happened to test.

    python3 tools/clienttests/mutate_chatnotifications.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAVA = os.path.join(ROOT, 'src/main/java/jagex2/client')
MATCHER = os.path.join(JAVA, 'plugin/builtin/ChatMatcher.java')
PLUGIN = os.path.join(JAVA, 'plugin/builtin/ChatNotificationsPlugin.java')
CTX = os.path.join(JAVA, 'plugin/PluginContext.java')
CLIENT = os.path.join(JAVA, 'Client.java')
RUNNER = os.path.join(HERE, 'run_chatnotificationstest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    # ---- THE WORD LIST.
    (MATCHER, 'the words matched case-sensitively',
     '(?:\\\\b|(?=\\\\s)|\\\\z)", Pattern.CASE_INSENSITIVE);',
     '(?:\\\\b|(?=\\\\s)|\\\\z)");'),
    (MATCHER, 'a word matched inside a longer one',
     'return Pattern.compile("(?:\\\\b|(?<=\\\\s)|\\\\A)(?:" + joined',
     'return Pattern.compile("(?:" + joined'),
    (MATCHER, '* taken literally rather than as a wildcard',
     '\t\t\tjoined.append(Pattern.quote(words.get(i)).replace("*", "\\\\E.*?\\\\Q"));',
     '\t\t\tjoined.append(Pattern.quote(words.get(i)));'),
    (MATCHER, 'the words split on spaces as well as commas',
     '\t\tString[] parts = csv.split(",");',
     '\t\tString[] parts = csv.split("[, ]");'),
    (MATCHER, 'colour tags left in the line when matching',
     '\t\treturn pattern != null && pattern.matcher(strip(text)).find();',
     '\t\treturn pattern != null && pattern.matcher(text).find();'),

    # ---- YOUR NAME.
    (MATCHER, 'a name matched only with a space, not an underscore',
     '\t\t\t\tout.append("[ _\\\\u00A0]+");',
     '\t\t\t\tout.append(" ");'),
    (MATCHER, 'a name matched inside a longer one',
     '\t\treturn Pattern.compile("(?<![A-Za-z0-9])" + out + "(?![A-Za-z0-9])", Pattern.CASE_INSENSITIVE);',
     '\t\treturn Pattern.compile(out.toString(), Pattern.CASE_INSENSITIVE);'),
    (MATCHER, 'your own name told apart by its case',
     '\t\treturn displayName(name).replace(\'\\u00A0\', \' \').replaceAll(" +", " ").toLowerCase();',
     '\t\treturn displayName(name).replace(\'\\u00A0\', \' \').replaceAll(" +", " ");'),
    (MATCHER, 'underscores kept in a name as shown',
     "\t\treturn strip(name).replace('_', ' ').trim();",
     '\t\treturn strip(name).trim();'),

    # ---- WHICH LINE IS WHICH.
    (MATCHER, 'a yell notified as a broadcast',
     '\t\treturn !message.startsWith("[Yell]", 10);',
     '\t\treturn true;'),
    (MATCHER, 'any game message counted as a broadcast',
     '\t\tif (type != GAME || message == null || message.length() < 12 || !message.startsWith("@sh1@")) {',
     '\t\tif (type != GAME || message == null) {'),
    (MATCHER, 'a trade request recognised by its words alone, whoever typed them',
     '\t\treturn type == TRADE_REQUEST && message != null',
     '\t\treturn message != null'),

    # ---- THE PLUGIN.
    (PLUGIN, 'your own lines highlighted',
     '\t\tif (ownLine(ownName, sender, type)) {\n\t\t\treturn false;\n\t\t}',
     '\t\tif (false) {\n\t\t\treturn false;\n\t\t}'),
    (PLUGIN, 'a message you sent counted as somebody else\'s',
     '\t\tif (type == ChatMatcher.PRIVATE_OUT) {\n\t\t\treturn true;',
     '\t\tif (type == ChatMatcher.PRIVATE_OUT) {\n\t\t\treturn false;'),
    (PLUGIN, 'highlight own name switched off and still highlighting',
     '\t\tif (this.highlightOwnName && ChatMatcher.finds(this.name(ownName), message)) {',
     '\t\tif (ChatMatcher.finds(this.name(ownName), message)) {'),
    (PLUGIN, 'the word list never read again after it changes',
     '\t\tif (!now.equals(this.wordsFor)) {',
     '\t\tif (this.wordsFor == null) {'),
    (PLUGIN, 'your name notifying from game lines, not only from chat',
     '\t\tif (this.notifyOnOwnName && this.highlightOwnName && ChatMatcher.isPlayerChat(type)\n',
     '\t\tif (this.notifyOnOwnName && this.highlightOwnName\n'),
    (PLUGIN, 'private messages notifying with the setting off',
     '\t\tif ((type == ChatMatcher.PRIVATE_IN || type == ChatMatcher.PRIVATE_IN_STAFF) && this.notifyOnPM) {',
     '\t\tif (type == ChatMatcher.PRIVATE_IN || type == ChatMatcher.PRIVATE_IN_STAFF) {'),
    (PLUGIN, 'a broadcast notified with its colour tags in it',
     '\t\t\t\treturn ChatMatcher.strip(message).trim();',
     '\t\t\t\treturn message;'),
    (PLUGIN, 'the notification put in the chatbox as well, so every line arrives twice',
     '\t\t\tthis.ctx.notifyDesktop(TITLE, text);',
     '\t\t\tthis.ctx.notify(TITLE, text);'),
    (CTX, 'notifyDesktop writing the chat line it was meant to leave out',
     '\t\t\tboolean focused = this.client.hasFocus;\n',
     '\t\t\tthis.addChatMessage(message);\n\t\t\tboolean focused = this.client.hasFocus;\n'),

    # ---- THE CLIENT.
    (CLIENT, 'the highlight not kept with the line',
     '\t\t\tthis.messageColour[0] = highlight;\n',
     ''),
    (CLIENT, 'the highlight left behind when the line moves up',
     '\t\t\tthis.messageColour[var5] = this.messageColour[var5 - 1];\n',
     ''),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    if not os.path.isdir(CONTENT):
        print('no content repo at %s - the format checks will skip' % CONTENT)
    env = dict(os.environ, DP_CONTENT=CONTENT)
    _work, inside = workspace('chatnotifications')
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
