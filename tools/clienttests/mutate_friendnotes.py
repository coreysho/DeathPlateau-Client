#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_friendnotestest.py.

Breaks Friend Notes, and the API it works through (the friends and ignore list rows, the game's
input box, getSocialListRows), one plausible way at a time and checks run_friendnotestest notices -
by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below still offers a row, still takes a note and still
draws an icon. Add and Edit swapped, the row as the left click, a box that forgets the note it is
editing, an icon on the world column or hanging over the list's edge, a reload taken for every
friend being removed: each is a note a player trusted and lost, or a mark in the wrong place.

    python3 tools/clienttests/mutate_friendnotes.py [filter]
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
PLUGIN = os.path.join(JAVA, 'plugin/builtin/FriendNotesPlugin.java')
CONTEXT = os.path.join(JAVA, 'plugin/PluginContext.java')
MANAGER = os.path.join(JAVA, 'plugin/PluginManager.java')
OPENING = os.path.join(JAVA, 'plugin/event/FriendMenuOpening.java')
CLIENT = os.path.join(JAVA, 'Client.java')
RUNNER = os.path.join(HERE, 'run_friendnotestest.py')

MUTS = [
    # ---- THE MENU.
    (PLUGIN, 'Add Note and Edit Note swapped',
     '\t\tevent.add(this.noteFor(event.name) == null ? ADD_NOTE : EDIT_NOTE);',
     '\t\tevent.add(this.noteFor(event.name) == null ? EDIT_NOTE : ADD_NOTE);'),
    (CLIENT, 'no note row on the ignore list',
     '\t\t\tthis.addPluginFriendOptions(arg0.text, true); // Friend Notes (API 18): "Add Note"\n',
     ''),
    (CLIENT, 'the note row sorted above the game\'s own, as the left click',
     '\t\t\tthis.menuAction[this.menuSize] = PLUGIN_NAME_ACTION;\n\t\t\tthis.menuParamA[this.menuSize] = this.pluginMenuNames.size();\n\t\t\tthis.menuParamB[this.menuSize] = 0;\n\t\t\tthis.menuParamC[this.menuSize] = 0;\n\t\t\tthis.pluginMenuNames.add(name);',
     '\t\t\tthis.menuAction[this.menuSize] = PLUGIN_NAME_ACTION - 1000;\n\t\t\tthis.menuParamA[this.menuSize] = this.pluginMenuNames.size();\n\t\t\tthis.menuParamB[this.menuSize] = 0;\n\t\t\tthis.menuParamC[this.menuSize] = 0;\n\t\t\tthis.pluginMenuNames.add(name);'),
    (OPENING, "a row's word allowed colour tags, so it can pose as the game's",
     '\t\tString word = option.trim().replace("@", "");',
     '\t\tString word = option.trim();'),

    # ---- THE INPUT BOX.
    (PLUGIN, 'Edit Note opening an empty box rather than the note',
     '\t\tthis.openTextInput(prompt(name), note == null ? "" : note, new java.util.function.Consumer<String>() {',
     '\t\tthis.openTextInput(prompt(name), "", new java.util.function.Consumer<String>() {'),
    (PLUGIN, "the prompt not RuneLite's",
     '\tstatic final String NOTE_PROMPT_FORMAT = "%s\'s Notes (Limit %s Characters)";',
     '\tstatic final String NOTE_PROMPT_FORMAT = "Enter a note for %s (%s)";'),
    (CLIENT, 'Enter in the box never reaching the plugin',
     '\t\t\t\t\t\t\t\tthis.plugins.onTextInput(this.socialInput); // Friend Notes (API 18): a plugin\'s question answered\n',
     ''),
    (MANAGER, 'a stopped plugin leaving its question open',
     '\t\tthis.ctx.cancelTextInput(entry.plugin); // Friend Notes (API 18): its open question goes with it\n',
     ''),

    # ---- THE NOTE AND THE FILE.
    (PLUGIN, 'colour tags kept in a note',
     '\t\tString text = note.replaceAll("@[a-zA-Z0-9]{3}@", "");',
     '\t\tString text = note;'),
    (PLUGIN, 'an empty line kept as a note rather than taking it away',
     '\t\tif (clean.length() == 0) {\n\t\t\tthis.notes.remove(k);',
     '\t\tif (false) {\n\t\t\tthis.notes.remove(k);'),
    (PLUGIN, 'names told apart by their case',
     "\t\tString trimmed = name.replace('\\u00A0', ' ').trim().toLowerCase(java.util.Locale.ROOT);",
     "\t\tString trimmed = name.replace('\\u00A0', ' ').trim();"),
    (PLUGIN, 'a note never written to the file',
     '\t\t\tthis.writeData(fileFor(this.account), save(this.notes));',
     '\t\t\t;'),
    (PLUGIN, "one account's notes kept after logging out",
     '\t\tif (event.state == GameStateChanged.LOGIN_SCREEN) {\n\t\t\tthis.notes.clear();\n',
     '\t\tif (event.state == GameStateChanged.LOGIN_SCREEN) {\n'),

    # ---- A FRIEND REMOVED.
    (PLUGIN, "a removed friend's note kept",
     '\t\t\t\tthis.setNote(gone, null);',
     '\t\t\t\t;'),
    (PLUGIN, 'the list reloading taken for every friend being removed',
     '\t\tif (now == null) {\n\t\t\tthis.lastFriends = null;\n\t\t\treturn;\n\t\t}',
     '\t\tif (now == null) {\n\t\t\tnow = new ArrayList<String>();\n\t\t}'),
    (CONTEXT, 'the friends list handed over while it is still loading',
     '\t\tif (!this.isLoggedIn() || this.client.friendlistStatus != 2 || this.client.friendName == null) {\n\t\t\treturn null;',
     '\t\tif (!this.isLoggedIn() || this.client.friendName == null) {\n\t\t\treturn null;'),

    # ---- WHERE THE NAMES ARE.
    (CONTEXT, "the list's scroll ignored",
     '\t\t\tint cy = layer.childY[i] + y - scroll + child.field741;',
     '\t\t\tint cy = layer.childY[i] + y + child.field741;'),
    (CONTEXT, "rows clipped by the sidebar rather than the list's box",
     '\t\t\t\t\tthis.socialRows(child, cx, cy, child.field713, Math.max(clipTop, cy), Math.min(clipBottom, cy + child.height), depth + 1, out);',
     '\t\t\t\t\tthis.socialRows(child, cx, cy, child.field713, clipTop, clipBottom, depth + 1, out);'),

    # ---- THE DRAWING.
    (PLUGIN, 'the icon at the start of the name, not after it',
     '\t\t\t\t\t\tdrawIcon(g, iconX(row, g.textWidth(row.name + " ")), row.y + ICON_DROP);',
     '\t\t\t\t\t\tdrawIcon(g, iconX(row, 0), row.y + ICON_DROP);'),
    (PLUGIN, "a long name's icon run into the world column",
     '\t\treturn Math.min(row.x + nameWidth, row.x + row.width - ICON_W);',
     '\t\treturn row.x + nameWidth;'),
    (PLUGIN, "an icon hung over the list's edge on a name cut by it",
     '\t\t\t\t\tif (row.isWhole() && plugin.noteFor(row.name) != null) {',
     '\t\t\t\t\tif (plugin.noteFor(row.name) != null) {'),
    (PLUGIN, 'Show icons ignored',
     '\t\t\tif (plugin.showIcons && !plugin.notes.isEmpty()) {',
     '\t\t\tif (!plugin.notes.isEmpty()) {'),
    (PLUGIN, 'the tooltip shown over an open menu',
     '\t\tthis.shown = this.ctx.isMenuOpen() ? null : this.hoveredNote();',
     '\t\tthis.shown = this.hoveredNote();'),
    (PLUGIN, 'the tooltip left behind on the cached sidebar',
     '\t\tif (up || this.sidebarDirty || this.drawnIcons != this.showIcons) {',
     '\t\tif (up || this.drawnIcons != this.showIcons) {'),
    (PLUGIN, 'a long note drawn on one line, off the sidebar',
     '\t\t\t\tList<String> lines = wrap(g, note, g.width() - ItemPricesPlugin.PAD * 2 - 4);',
     '\t\t\t\tList<String> lines = wrap(g, note, 1000);'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    if not os.path.isdir(CONTENT):
        print('no content repo at %s - the generator mutation below will survive, honestly'
              % CONTENT)
    env = dict(os.environ, DP_CONTENT=CONTENT, DP_ENGINE=ENGINE)
    _work, inside = workspace('friendnotes')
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
