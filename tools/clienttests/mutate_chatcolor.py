#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_chatcolortest.py.

Breaks Chat colour one plausible way at a time and checks run_chatcolortest notices - and notices
by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below leaves a plugin that runs and colours something. Sent
and received swapped, the examine mark lost as lines move, your own name in a friend's colour, a
default that repaints the chatbox before anything is picked, a colour that beats Chat
notifications' highlight, a name drawn in the old black whatever was chosen: each is a setting
that looks like it does nothing, or does the wrong thing only to some lines.

    python3 tools/clienttests/mutate_chatcolor.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAVA = os.path.join(ROOT, 'src/main/java/jagex2/client')
PLUGIN = os.path.join(JAVA, 'plugin/builtin/ChatColorPlugin.java')
MANAGER = os.path.join(JAVA, 'plugin/PluginManager.java')
CLIENT = os.path.join(JAVA, 'Client.java')
RUNNER = os.path.join(HERE, 'run_chatcolortest.py')

MUTS = [
    # ---- THE KINDS.
    (PLUGIN, 'sent private messages in the received colour',
     '\t\t\tcase PRIVATE_OUT:\n\t\t\t\treturn this.opaquePrivateMessageSent;',
     '\t\t\tcase PRIVATE_OUT:\n\t\t\t\treturn this.opaquePrivateMessageReceived;'),
    (PLUGIN, 'an examine in the game message colour',
     '\t\t\t\treturn examine ? this.opaqueExamine : this.opaqueGameMessage;',
     '\t\t\t\treturn this.opaqueGameMessage;'),
    (PLUGIN, 'the logged-in notices left out of the received colour',
     '\t\t\tcase PRIVATE_IN_STAFF:\n\t\t\tcase PRIVATE_NOTICE:\n\t\t\t\treturn this.opaquePrivateMessageReceived;',
     '\t\t\tcase PRIVATE_IN_STAFF:\n\t\t\t\treturn this.opaquePrivateMessageReceived;'),
    (PLUGIN, 'trade and duel requests in one colour',
     '\t\t\tcase DUEL_REQUEST:\n\t\t\t\treturn this.opaqueDuelRequest;',
     '\t\t\tcase DUEL_REQUEST:\n\t\t\t\treturn this.opaqueTradeRequest;'),
    (PLUGIN, 'staff public chat left the game\'s blue',
     '\t\t\tcase PUBLIC:\n\t\t\tcase PUBLIC_STAFF:\n\t\t\t\treturn this.opaquePublicChat;',
     '\t\t\tcase PUBLIC:\n\t\t\t\treturn this.opaquePublicChat;'),

    # ---- THE NAMES.
    (PLUGIN, 'your own name in the friend colour',
     '\t\t\t\tif (this.people.isSelf(sender)) {\n\t\t\t\t\treturn this.opaquePlayerUsername;',
     '\t\t\t\tif (this.people.isSelf(sender)) {\n\t\t\t\t\treturn this.opaquePublicFriendUsernames;'),
    (PLUGIN, 'a friend\'s name in the usernames colour',
     '\t\t\t\treturn this.people.isFriend(sender) ? this.opaquePublicFriendUsernames : this.opaqueUsername;',
     '\t\t\t\treturn this.opaqueUsername;'),
    (PLUGIN, 'clan names in the public usernames colour',
     '\t\t\t\treturn this.people.isSelf(sender) ? this.opaquePlayerUsername : this.opaqueClanChatUsernames;',
     '\t\t\t\treturn this.people.isSelf(sender) ? this.opaquePlayerUsername : this.opaqueUsername;'),
    (PLUGIN, 'a channel colour on lines that have no channel',
     '\t\t\tsetting = type == CLAN ? this.opaqueClanChatChannelName : null;',
     '\t\t\tsetting = this.opaqueClanChatChannelName;'),

    # ---- THE DEFAULTS ARE THE GAME'S.
    (PLUGIN, 'public chat defaulting to a blue the game does not use',
     '\tpublic String opaquePublicChat = "0000FF";',
     '\tpublic String opaquePublicChat = "0000C0";'),
    (PLUGIN, 'clan chat defaulting to the private colour',
     '\tpublic String opaqueClanMessage = "7F0000";',
     '\tpublic String opaqueClanMessage = "800000";'),
    (PLUGIN, 'duel requests defaulting to the trade colour',
     '\tpublic String opaqueDuelRequest = "7E3200";',
     '\tpublic String opaqueDuelRequest = "800080";'),

    # ---- REDRAWING.
    (PLUGIN, 'a colour changed and the chatbox not redrawn',
     '\t\tif (!now.equals(this.drawnWith)) {',
     '\t\tif (this.drawnWith == null) {'),
    (PLUGIN, 'the chatbox redrawn every frame',
     '\t\t\tthis.drawnWith = now;\n\t\t\tthis.ctx.requestChatRedraw();',
     '\t\t\tthis.ctx.requestChatRedraw();'),

    # ---- THE CLIENT.
    (CLIENT, 'the plugin\'s colour beating Chat notifications\' highlight',
     '\t\treturn colour >= 0 ? colour : this.chatPartColour(line, jagex2.client.plugin.Plugin.CHAT_TEXT, normal);',
     '\t\tint picked = this.chatPartColour(line, jagex2.client.plugin.Plugin.CHAT_TEXT, -1);\n\t\treturn picked >= 0 ? picked : colour >= 0 ? colour : normal;'),
    (CLIENT, 'the examine mark left behind when the lines move up',
     '\t\t\tthis.messageExamine[var5] = this.messageExamine[var5 - 1]; // Chat colour\n',
     ''),
    (CLIENT, 'the examine mark lost when a line above is rewritten',
     '\t\t\tthis.messageExamine[at] = have && oldExamine[from];\n',
     ''),
    (CLIENT, 'an examine written as a plain game message',
     '\t\tthis.nextMessageExamine = true;\n',
     ''),
    (CLIENT, 'a public name drawn in the old black whatever was picked',
     'var5.drawString(var13, this.chatNameColour(var7), var10, var11 + ":"); // Chat colour',
     'var5.drawString(var13, 0, var10, var11 + ":");'),
    (CLIENT, 'the clan channel drawn in the old blue whatever was picked',
     'var5.drawString(x, this.chatChannelColour(var7), var10, chan); // Chat colour',
     'var5.drawString(x, 255, var10, chan);'),
    (MANAGER, 'a plugin\'s colour asked for and the client\'s own used anyway',
     '\t\t\t\tint colour = entry.plugin.chatPartColour(type, examine, part, sender == null ? "" : sender);\n\t\t\t\tif (colour >= 0) {\n\t\t\t\t\treturn colour & 0xFFFFFF;',
     '\t\t\t\tint colour = entry.plugin.chatPartColour(type, examine, part, sender == null ? "" : sender);\n\t\t\t\tif (colour >= 0) {\n\t\t\t\t\treturn normal;'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    _work, inside = workspace('chatcolor')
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
            r = subprocess.run([sys.executable, inside(RUNNER)], capture_output=True, text=True, timeout=900)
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
