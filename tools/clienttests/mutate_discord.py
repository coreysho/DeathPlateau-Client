#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_discordtest.py.

Breaks the Discord status plugin one plausible way at a time and checks run_discordtest notices by
NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below still shows a status on Discord. A frame whose length
counts characters works until someone's name has an accent in it; a status sent every frame works
until Discord rate-limits it into silence; a Wilderness level on a profile works exactly as written
and tells everyone where to find the player. None of it looks wrong from the game.

    python3 tools/clienttests/mutate_discord.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
IPC = os.path.join(BUILTIN, 'DiscordIpc.java')
PLUGIN = os.path.join(BUILTIN, 'DiscordPlugin.java')
MANAGER = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/PluginManager.java')
RUNNER = os.path.join(HERE, 'run_discordtest.py')

MUTS = [
    (IPC, 'the opcode written one off, so Discord reads a handshake as something else',
     '\t\tputIntLE(out, 0, op);',
     '\t\tputIntLE(out, 0, op + 1);'),
    (IPC, 'the length counted in characters, so a name with an accent cuts the JSON short',
     '\t\tputIntLE(out, 4, body.length);',
     '\t\tputIntLE(out, 4, json.length());'),
    (IPC, 'any length believed, so a bad pipe asks for two gigabytes',
     '\t\tif (length < 0 || length > MAX_FRAME) {',
     '\t\tif (length < 0) {'),
    (IPC, 'control characters passed through, which is not JSON',
     '\t\t\t\t\tif (ch < 0x20) {',
     '\t\t\t\t\tif (ch < 0x01) {'),
    (IPC, 'every pipe tried every quarter second while Discord is not running',
     '\t\t\tif (now < this.nextConnectAt) {',
     '\t\t\tif (false) {'),
    (IPC, 'a Discord that just went looked for again at once',
     '\t\t\tthis.nextConnectAt = now + RETRY_MS;\n\t\t}',
     '\t\t}'),
    (IPC, 'no gap between sends, so walking about trips Discord\'s rate limit',
     '\t\tif (now - this.lastSendAt < MIN_GAP_MS) {',
     '\t\tif (false) {'),
    (IPC, 'the same status sent over and over',
     '\t\tif (this.sentOnce && same(want, this.sent) && now - this.lastSendAt < RESEND_MS) {',
     '\t\tif (this.sentOnce && now - this.lastSendAt < RESEND_MS) {'),
    (IPC, 'an unchanged status never sent again, so a restarted Discord stays blank',
     '\t\tif (this.sentOnce && same(want, this.sent) && now - this.lastSendAt < RESEND_MS) {',
     '\t\tif (this.sentOnce && same(want, this.sent)) {'),
    (IPC, 'a new Discord assumed to have seen the last status already',
     '\t\t\t\tthis.sentOnce = false;\n\t\t\t\tthis.sent = null;\n',
     ''),
    (IPC, 'an empty status sent before the game has asked for one, spending one of the five',
     '\t\tif (!this.sentOnce && want == null) {',
     '\t\tif (false) {'),
    (IPC, 'a ping left unanswered',
     '\t\t\t\twrite(c.out(), OP_PONG, f.payload);\n',
     ''),
    (IPC, 'a refused status taken as the pipe breaking, so the plugin reconnects in a loop',
     '\t\t\tthis.lastError = "refused: " + answer.payload;',
     '\t\t\tthrow new IOException("refused");'),
    (IPC, 'a handshake taken as good whatever Discord answers',
     '\t\t\t\tif (answer.payload.indexOf("\\"READY\\"") < 0) {',
     '\t\t\t\tif (false) {'),
    (IPC, 'switching the plugin off leaves the status up',
     '\t\t\t\t\tthis.command(null);',
     '\t\t\t\t\tthis.connection.out().flush();'),

    (PLUGIN, 'the Wilderness level on the profile, telling everyone where to find the player',
     '\t\t\treturn "In the Wilderness";',
     '\t\t\treturn "In the Wilderness (level " + ((z % 6400 - 3520) / 8 + 1) + ")";'),
    (PLUGIN, 'the Wilderness one tile late, past the ditch',
     '\t\treturn z >= 3520 && z <= 3967',
     '\t\treturn z > 3520 && z <= 3967'),
    (PLUGIN, 'magic experience read as training, not combat',
     '"hitpoints", "ranged", "magic" };',
     '"hitpoints", "ranged" };'),
    (PLUGIN, 'the character\'s name shown unless turned off',
     '\tpublic boolean showName = false;',
     '\tpublic boolean showName = true;'),
    (PLUGIN, 'a town\'s name held for less, so Ardougne\'s market is nowhere',
     '\tstatic final int TOWN_RANGE = 64;',
     '\tstatic final int TOWN_RANGE = 48;'),
    (PLUGIN, 'the Barrows box gone, so the mounds say Morytania',
     '\t\t"3545,3265,3585,3310|At the Barrows",\n',
     ''),
    (PLUGIN, 'a line left over Discord\'s 128, so Discord refuses the whole status',
     '\t\treturn s.length() > 128 ? s.substring(0, 127) + "\\u2026" : s;',
     '\t\treturn s.length() > 200 ? s.substring(0, 199) + "\\u2026" : s;'),
    (PLUGIN, 'a button that is not https, which Discord refuses with the rest',
     '\t\tif (buttonUrl != null && buttonUrl.startsWith("https://")) {',
     '\t\tif (buttonUrl != null) {'),
    (PLUGIN, 'login\'s sync of every skill taken as training the last one',
     '\t\tif (event.gained > 0) {',
     '\t\tif (event.gained >= 0) {'),
    (PLUGIN, 'the map\'s spelling kept, "Seers\'s Village"',
     '.replace("s\'s ", "s\' ")',
     ''),

    (MANAGER, 'the plugin left out of the built-in list, so nobody has it',
     '\t\t"jagex2.client.plugin.builtin.DiscordPlugin",\n',
     '\t\t"jagex2.client.plugin.builtin.ShootingStarsPlugin",\n'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in (IPC, PLUGIN, MANAGER):
        orig[path] = read_source(path)
    _work, inside = workspace('discord')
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
