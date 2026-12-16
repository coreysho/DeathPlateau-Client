#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_chathistorytest.py.

Breaks Chat history one plausible way at a time and checks run_chathistorytest notices - and
notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below leaves a plugin that runs and puts lines back. Game
messages kept, a hundred and one, the newest thrown away instead of the oldest, a welcome line
nobody sends, Tab going forwards or never wrapping, a Clear history that forgets the wrong kinds
or none, a row that fires on the left click: each is a chatbox that looks fine on the one login
somebody tried.

    python3 tools/clienttests/mutate_chathistory.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAVA = os.path.join(ROOT, 'src/main/java/jagex2/client')
PLUGIN = os.path.join(JAVA, 'plugin/builtin/ChatHistoryPlugin.java')
CTX = os.path.join(JAVA, 'plugin/PluginContext.java')
CLIENT = os.path.join(JAVA, 'Client.java')
RUNNER = os.path.join(HERE, 'run_chathistorytest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    # ---- WHAT IS KEPT.
    (PLUGIN, 'game messages kept as well',
     '\t\treturn type == PUBLIC || type == PUBLIC_STAFF || type == PRIVATE_IN',
     '\t\treturn type == GAME || type == PUBLIC || type == PUBLIC_STAFF || type == PRIVATE_IN'),
    (PLUGIN, 'a hundred and one kept',
     '\t\tif (this.queue.size() >= CAPACITY) {',
     '\t\tif (this.queue.size() > CAPACITY) {'),
    (PLUGIN, 'the newest thrown away when full, not the oldest',
     '\t\t\tthis.queue.removeFirst();',
     '\t\t\tthis.queue.removeLast();'),
    (PLUGIN, 'the welcome line matched exactly, so the full stop stops it',
     'return type == GAME && message != null && message.regionMatches(true, 0, WELCOME, 0, WELCOME.length());',
     'return type == GAME && message != null && message.equals(WELCOME);'),
    (PLUGIN, 'a player typing the welcome line restores the history',
     'return type == GAME && message != null && message.regionMatches(',
     'return message != null && message.regionMatches('),
    (PLUGIN, 'Retain chat history ignored',
     '\t\t\tif (this.retainChatHistory) {\n',
     '\t\t\tif (true) {\n'),
    (CLIENT, 'a clan line put back without its channel',
     '\t\t\tthis.addClanMessage(channel == null ? "" : channel, sender, text);',
     '\t\t\tthis.addMessage(sender, text, type);'),

    # ---- TAB.
    (PLUGIN, 'a contact again not moved to the newest end',
     '\t\t\tif (it.next().equalsIgnoreCase(name)) {\n\t\t\t\tit.remove();',
     '\t\t\tif (it.next().equalsIgnoreCase(name) && false) {\n\t\t\t\tit.remove();'),
    (PLUGIN, 'six contacts kept',
     '\t\tif (this.friends.size() >= FRIENDS_MAX) {',
     '\t\tif (this.friends.size() > FRIENDS_MAX) {'),
    (PLUGIN, 'Tab going forwards through the contacts',
     '\t\tIterator<String> it = this.friends.descendingIterator();',
     '\t\tIterator<String> it = this.friends.iterator();'),
    (PLUGIN, 'Tab wrapping from the oldest to the oldest',
     '\t\t\t\treturn it.hasNext() ? it.next() : this.friends.getLast();',
     '\t\t\t\treturn it.hasNext() ? it.next() : this.friends.getFirst();'),
    (PLUGIN, 'PM target cycling switched off and still cycling',
     '\t\tif (event.key != TAB || !this.pmTargetCycling) {',
     '\t\tif (event.key != TAB) {'),
    (PLUGIN, 'Tab cycling on some other key',
     '\t\tif (event.key != TAB || !this.pmTargetCycling) {',
     '\t\tif (event.key != 13 || !this.pmTargetCycling) {'),
    (CTX, 'the prompt left naming the old target',
     '\t\tthis.client.socialMessage = "Enter message to send to "',
     '\t\tString unused = "Enter message to send to "'),

    # ---- CLEAR HISTORY AND COPY.
    (PLUGIN, 'Private\'s Clear history keeping the contacts',
     '\t\tif (tab == TAB_ALL || tab == TAB_PRIVATE) {',
     '\t\tif (tab == TAB_ALL) {'),
    (PLUGIN, 'Private\'s Clear history missing the logged-in notices',
     '\t\t{ PRIVATE_IN, PRIVATE_NOTICE, PRIVATE_OUT, PRIVATE_IN_STAFF },',
     '\t\t{ PRIVATE_IN, PRIVATE_OUT, PRIVATE_IN_STAFF },'),
    (PLUGIN, 'Clear history forgetting but leaving the chatbox as it was',
     '\t\t\tthis.ctx.clearChatMessages(types);',
     '\t\t\tthis.ctx.getChatChannel(0);'),
    (PLUGIN, 'a copied line keeping its colour tags',
     '\t\treturn ChatMatcher.strip(text).replaceAll(" +", " ").trim();',
     '\t\treturn text.trim();'),
    (CLIENT, 'only one wrapped line of a message copied',
     '\t\t\t\tout.append(this.messageText[i]);\n\t\t\t}\n\t\t}\n\t\treturn out.toString();',
     '\t\t\t\tout.setLength(0);\n\t\t\t\tout.append(this.messageText[i]);\n\t\t\t}\n\t\t}\n\t\treturn out.toString();'),

    # ---- THE CLIENT'S MENU.
    (CLIENT, 'a hidden line taken for the one under the cursor',
     '\t\t\t\tif (var4 > rowsBefore && arg2 > var8 - 14 && arg2 <= var8) {',
     '\t\t\t\tif (arg2 > var8 - 14 && arg2 <= var8) {'),
    (CLIENT, 'a plugin chat row run by the left click',
     '(this.menuAction[this.menuSize - 1] == PLUGIN_CHAT_ACTION\n',
     '(this.menuAction[this.menuSize - 1] == -PLUGIN_CHAT_ACTION\n'),
    (CLIENT, 'the hover text naming a plugin chat row',
     '\t\tif (this.menuSize > 0 && this.menuAction[this.menuSize - 1] == PLUGIN_CHAT_ACTION) {\n\t\t\treturn;\n\t\t}\n\t\tString var2;',
     '\t\tString var2;'),
    (CLIENT, 'a button\'s menu closing under the pointer that opened it',
     '\t\t\tthis.menuReachBelow = chatTabMenu ? Math.max(0, super.mouseClickY - CHAT_Y - CHAT_H) : 0;',
     '\t\t\tthis.menuReachBelow = 0;'),
    (CLIENT, 'a button\'s menu never opened',
     '\t\tif (chatTabMenu || super.mouseClickX > CHAT_X',
     '\t\tif (super.mouseClickX > CHAT_X'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    if not os.path.isdir(CONTENT):
        print('no content repo at %s - the welcome line check will skip' % CONTENT)
    env = dict(os.environ, DP_CONTENT=CONTENT)
    _work, inside = workspace('chathistory')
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
