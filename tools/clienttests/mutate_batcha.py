#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_batchatest.py.

Breaks batch A - Chat timestamps, Report button, Friend list, Examine and Logout timer - and the
client hooks they work through, one plausible way at a time, and checks run_batchatest notices by
NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below still draws a stamp, a clock, a title, a price or a
countdown. A stamp in UTC, a line that forgets when it arrived, a count against Old School's
limits, a shop's stock priced as its stack, an idle clock a keep-alive resets: each looks right on
a glance and tells the player something false.

    python3 tools/clienttests/mutate_batcha.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAVA = os.path.join(ROOT, 'src/main/java/jagex2/client')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')
BUILTIN = os.path.join(JAVA, 'plugin/builtin')
STAMPS = os.path.join(BUILTIN, 'ChatTimestampsPlugin.java')
REPORT = os.path.join(BUILTIN, 'ReportButtonPlugin.java')
FRIENDS = os.path.join(BUILTIN, 'FriendListPlugin.java')
EXAMINE = os.path.join(BUILTIN, 'ExaminePlugin.java')
LOGOUT = os.path.join(BUILTIN, 'LogoutTimerPlugin.java')
HISTORY = os.path.join(BUILTIN, 'ChatHistoryPlugin.java')
CONTEXT = os.path.join(JAVA, 'plugin/PluginContext.java')
MANAGER = os.path.join(JAVA, 'plugin/PluginManager.java')
CLIENT = os.path.join(JAVA, 'Client.java')
RUNNER = os.path.join(HERE, 'run_batchatest.py')

MUTS = [
    # ---- CHAT TIMESTAMPS.
    (STAMPS, "stamps in the server's zone, not the player's",
     '\t\tTimeZone in = this.zone != null ? this.zone : TimeZone.getDefault();',
     '\t\tTimeZone in = this.zone != null ? this.zone : TimeZone.getTimeZone("America/New_York");'),
    (STAMPS, 'a change of zone not picked up by the formatter already built',
     ' || !in.equals(this.builtIn)) {',
     ') {'),
    (STAMPS, 'a format that will not parse stamps nothing rather than the default',
     '\t\t\tout = new SimpleDateFormat(DEFAULT_FORMAT, Locale.ENGLISH);\n\t\t}',
     '\t\t\tout = new SimpleDateFormat("", Locale.ENGLISH);\n\t\t}'),
    (STAMPS, 'Colour timestamps ignored',
     '\t\treturn this.colourTimestamps ? PluginConfig.parseColour(this.opaqueTimestamp) : -1;',
     '\t\treturn PluginConfig.parseColour(this.opaqueTimestamp);'),
    (CLIENT, 'no room made for the stamp when a line is wrapped',
     '\t\tint first = CHAT_WIDTH - stamp - prefix;\n\t\tint rest = indented ? first : CHAT_WIDTH - stamp;',
     '\t\tint first = CHAT_WIDTH - prefix;\n\t\tint rest = indented ? first : CHAT_WIDTH;'),
    (CLIENT, "a line's time not moved up the buffer with it",
     '\t\t\tthis.messageTime[var5] = this.messageTime[var5 - 1]; // Chat timestamps\n',
     ''),
    (CLIENT, 'a rewrapped message takes the time of the rewrap',
     '\t\t\tthis.messageTime[at] = time;\n\t\t\tthis.messageWhole[at] = text;',
     '\t\t\tthis.messageTime[at] = System.currentTimeMillis();\n\t\t\tthis.messageWhole[at] = text;'),
    (CLIENT, 'a restored line stamped with now, not when it was said',
     '\t\tthis.nextMessageTime = time;\n\t\ttry {',
     '\t\tthis.nextMessageTime = 0L;\n\t\ttry {'),
    (CLIENT, "a continuation line not moved under its message's text",
     '\t\treturn line < 0 || line >= 100 ? 0 : this.chatStampWidth(font, this.messageTime[line]);',
     '\t\treturn line < 0 || line >= 100 || this.messageCont[line] ? 0 : this.chatStampWidth(font, this.messageTime[line]);'),
    (MANAGER, 'turning the plugin on or off never rewraps the chatbox',
     '\t\tthis.watchChatTimestamps();\n\t\tif (this.idle()) {',
     '\t\tif (this.idle()) {'),
    (MANAGER, "the stamp's colour never the plugin's",
     '\t\t\t\t\treturn colour < 0 ? -1 : colour & 0xFFFFFF;',
     '\t\t\t\t\treturn -1;'),
    (HISTORY, 'Chat history puts a line back with the time of the login',
     '\t\t\t\t\tthis.ctx.restoreChatMessage(line.sender, line.text, line.type, line.channel, line.time);',
     '\t\t\t\t\tthis.ctx.restoreChatMessage(line.sender, line.text, line.type, line.channel, 0L);'),

    # ---- REPORT BUTTON.
    (REPORT, '12- and 24-hour clocks crossed',
     '\t\tSimpleDateFormat format = new SimpleDateFormat(TIME_24H.equals(timeFormat) ? "HH:mm:ss" : "h:mm:ss a", Locale.ENGLISH);',
     '\t\tSimpleDateFormat format = new SimpleDateFormat(TIME_12H.equals(timeFormat) ? "HH:mm:ss" : "h:mm:ss a", Locale.ENGLISH);'),
    (REPORT, 'Server Time in UTC',
     '\tstatic final String SERVER_ZONE = "America/New_York";',
     '\tstatic final String SERVER_ZONE = "UTC";'),
    (REPORT, 'Local Time in the server\'s zone',
     '\t\t\treturn clock(now, this.localZone != null ? this.localZone : TimeZone.getDefault(), this.switchTimeFormat);',
     '\t\t\treturn clock(now, TimeZone.getTimeZone(SERVER_ZONE), this.switchTimeFormat);'),
    (REPORT, 'the login timer wraps at a day',
     '\t\treturn String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600L, seconds / 60L % 60L, seconds % 60L);',
     '\t\treturn String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600L % 24L, seconds / 60L % 60L, seconds % 60L);'),
    (REPORT, 'idle time minutes wrap at an hour',
     '\t\treturn String.format(Locale.ROOT, "%02d:%02d", seconds / 60L, seconds % 60L);',
     '\t\treturn String.format(Locale.ROOT, "%02d:%02d", seconds / 60L % 10L, seconds % 60L);'),
    (REPORT, 'turned on mid-session, no timer until the next login',
     '\t\tthis.loginTime = this.ctx != null && this.ctx.isLoggedIn() ? this.clock.now() : 0L;',
     '\t\tthis.loginTime = 0L;'),
    (CLIENT, 'the Report button keeps saying Report abuse',
     '\t\treturn text == null || text.length() == 0 ? "Report abuse" : text.replace("@", "");',
     '\t\treturn "Report abuse";'),

    # ---- FRIEND LIST.
    (CLIENT, "Old School's friends limit, not this server's",
     '\tpublic static final int FRIEND_LIMIT_MEMBERS = 200;',
     '\tpublic static final int FRIEND_LIMIT_MEMBERS = 400;'),
    (CLIENT, "Old School's ignore limit",
     '\tpublic static final int IGNORE_LIMIT = 100;',
     '\tpublic static final int IGNORE_LIMIT = 400;'),
    (CLIENT, 'every account given the members limit',
     '\t\treturn this.membersAccount == 1 ? FRIEND_LIMIT_MEMBERS : FRIEND_LIMIT_FREE;',
     '\t\treturn FRIEND_LIMIT_MEMBERS;'),
    (CONTEXT, 'a count while the friends list is still loading',
     '\t\tif (!this.isLoggedIn() || this.client.friendlistStatus != 2) {\n\t\t\treturn -1;\n\t\t}\n\t\treturn this.client.friendCount;',
     '\t\tif (!this.isLoggedIn()) {\n\t\t\treturn -1;\n\t\t}\n\t\treturn this.client.friendCount;'),
    (CONTEXT, "a friend's world as the node number",
     '\t\t\t\treturn node == 0 ? 0 : node < 200 ? node - 9 : node - 219;',
     '\t\t\t\treturn node;'),
    (MANAGER, 'a plugin can relabel a button',
     '\t\tfor (int i = 0; i < this.entries.size() && !button; i++) {',
     '\t\tfor (int i = 0; i < this.entries.size(); i++) {'),
    (MANAGER, "a stopped plugin's titles left on the lists",
     '\t\tentry.plugin.clearComponentTexts(); // Friend list (API 25): its titles go back\n',
     ''),
    (FRIENDS, 'the friends title counts the ignore list',
     '\t\t\tfriends = friendsTitle(world, this.ctx.getFriendCount(), this.ctx.getFriendListLimit());',
     '\t\t\tfriends = friendsTitle(world, this.ctx.getIgnoreCount(), this.ctx.getFriendListLimit());'),
    (FRIENDS, "a hidden friend's login line still shown",
     '\t\tif (this.isHidden(name)) {\n\t\t\treturn null;\n\t\t}',
     '\t\tif (this.isHidden(name) && false) {\n\t\t\treturn null;\n\t\t}'),
    (FRIENDS, 'the notification row on the ignore list too',
     '\t\tif (event.ignoreList) {\n\t\t\treturn;\n\t\t}\n\t\tevent.add(',
     '\t\tevent.add('),
    (FRIENDS, 'a hidden friend never written to the file',
     '\t\t\tthis.writeData(HIDDEN_FILE, save(this.hidden));',
     '\t\t\t;'),
    (FRIENDS, 'names told apart by case',
     '\t\treturn this.hidden.contains(FriendNotesPlugin.key(name));',
     '\t\treturn this.hidden.contains(name);'),
    (FRIENDS, 'the friends title on the wrong component',
     '\tstatic final int FRIENDS_TITLE = 5067;',
     '\tstatic final int FRIENDS_TITLE = 5066;'),

    # ---- EXAMINE.
    (EXAMINE, "a shop's stock priced as its whole stack",
     '\t\tif (comId == SHOP_STOCK || this.ctx == null) {',
     '\t\tif (this.ctx == null) {'),
    (EXAMINE, 'a stack priced as one',
     '\t\t\tthis.pending = new int[] { event.paramA, this.quantity(event.paramC, event.paramB) };',
     '\t\t\tthis.pending = new int[] { event.paramA, 1 };'),
    (EXAMINE, 'coins priced',
     '\t\tif (item == COINS) {\n\t\t\treturn null;\n\t\t}',
     ''),
    (EXAMINE, 'a note priced as the note',
     '\t\tlong value = item == PLATINUM_TOKEN ? 1000L : this.prices.value(item);',
     '\t\tlong value = item == PLATINUM_TOKEN ? 1000L : this.prices.value(objId);'),
    (EXAMINE, 'platinum tokens alched',
     '\t\tlong alch = item == PLATINUM_TOKEN ? 0L : LootTracker.highAlch(value);',
     '\t\tlong alch = LootTracker.highAlch(value);'),
    (EXAMINE, '"(ea)" on a single item',
     '\t\tif (quantity > 1) {\n\t\t\tout.append(NORMAL).append(" (")',
     '\t\tif (quantity > 0) {\n\t\t\tout.append(NORMAL).append(" (")'),
    (EXAMINE, 'the next game message priced after a click that wrote no line',
     '\t\t// the examine line comes in the same call as the click, or not at all\n\t\tthis.pending = null;',
     '\t\t// the examine line comes in the same call as the click, or not at all\n'),
    (EXAMINE, "a click another plugin stopped still priced",
     '\t\tif (event.isConsumed()) {\n\t\t\treturn;\n\t\t}\n\t\tif (event.action == EXAMINE_HELD)',
     '\t\tif (event.action == EXAMINE_HELD)'),
    (EXAMINE, "the shop's stock on the wrong component",
     '\tstatic final int SHOP_STOCK = 3900;',
     '\tstatic final int SHOP_STOCK = 3901;'),

    # ---- LOGOUT TIMER AND THE IDLE CLOCK.
    (LOGOUT, "Old School's five minutes, not this server's ten",
     '\tstatic final int IDLE_LOGOUT_TICKS = 1000;',
     '\tstatic final int IDLE_LOGOUT_TICKS = 500;'),
    (LOGOUT, 'the countdown rounds down, so it says 0:00 a second early',
     '\t\tlong seconds = (Math.max(0L, millis) + 999L) / 1000L;',
     '\t\tlong seconds = Math.max(0L, millis) / 1000L;'),
    (LOGOUT, 'an administrator warned about a logout that never comes',
     '\t\tlong idle = this.ctx.isAdministrator() ? -1L : this.ctx.getMillisSinceInput();',
     '\t\tlong idle = this.ctx.getMillisSinceInput();'),
    (LOGOUT, 'warned once a session, never again after input',
     '\t\tif (!due) {\n\t\t\tthis.warned = false;',
     '\t\tif (!due) {'),
    (LOGOUT, 'the warning time not clamped',
     '\t\treturn Math.max(10, Math.min(540, this.warnSeconds)) * 1000L;',
     '\t\treturn this.warnSeconds * 1000L;'),
    (CONTEXT, 'a moderator taken for an administrator',
     '\t\treturn this.isLoggedIn() && this.client.staffmodlevel >= 2;',
     '\t\treturn this.isLoggedIn() && this.client.staffmodlevel >= 1;'),
    (CONTEXT, 'an idle clock while logged out',
     '\t\tif (!this.isLoggedIn() || this.client.lastUserInputMillis <= 0L) {\n\t\t\treturn -1L;',
     '\t\tif (this.client.lastUserInputMillis <= 0L) {\n\t\t\treturn -1L;'),
    (CLIENT, 'the keep-alive resets the idle clock',
     '\tstatic final int[] NOT_USER_INPUT = { 40, 2, 202,',
     '\tstatic final int[] NOT_USER_INPUT = { 2, 202,'),
    (CLIENT, 'an empty mouse report resets the idle clock',
     ' 248, 22, 171 };',
     ' 248, 22 };'),
    (CLIENT, 'nothing sent ever resets the idle clock',
     '\t\t\t\tClient.this.lastUserInputMillis = System.currentTimeMillis();\n\t\t\t}\n\t\t}\n\t};',
     '\t\t\t}\n\t\t}\n\t};'),
]

def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    if not os.path.isdir(CONTENT):
        print('no content repo at %s - the id mutations below will survive, honestly' % CONTENT)
    env = dict(os.environ, DP_CONTENT=CONTENT, DP_ENGINE=ENGINE)
    _work, inside = workspace('batcha')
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
