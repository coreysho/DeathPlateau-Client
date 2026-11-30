#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_notestest.py.

Breaks Notes, and the text box page API under it (ConfigList.textArea, the PanelPage box), one
plausible way at a time and checks run_notestest notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below still shows a box a player can type in. A note never
written to disk, one never read back, typing eaten by the plugin's echo of an older text, a note
lost by moving to another page: each looks fine while typing and loses the note afterwards.

    python3 tools/clienttests/mutate_notes.py [filter]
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
PLUGIN = os.path.join(JAVA, 'plugin/builtin/NotesPlugin.java')
PAGE = os.path.join(JAVA, 'plugin/ui/PanelPage.java')
MANAGER = os.path.join(JAVA, 'plugin/PluginManager.java')
RUNNER = os.path.join(HERE, 'run_notestest.py')

MUTS = [
    # ---- THE PLUGIN.
    (PLUGIN, 'the note never written to disk',
     '\t\tthis.writeData(FILE, next);',
     '\t\t;'),
    (PLUGIN, 'the note never read back on start',
     '\t\tthis.notesData = this.readData(FILE);',
     '\t\tthis.notesData = "";'),
    (PLUGIN, 'the page a page of rows, with no box',
     '\t\tpublic boolean textArea() {\n\t\t\treturn true;',
     '\t\tpublic boolean textArea() {\n\t\t\treturn false;'),
    (MANAGER, "the plugin's text never put in the box",
     '\t\t\tString note = this.textArea ? panel.list.textAreaText() : null;',
     '\t\t\tString note = null;'),
    (MANAGER, 'the typing handed over as nothing',
     '\t\t\tthis.list.onTextArea(text == null ? "" : text);',
     '\t\t\tthis.list.onTextArea("");'),

    # ---- THE BOX.
    (PAGE, 'saved only when the box is left, as RuneLite',
     '\t\t\t\t\tPanelPage.this.notesTimer.restart();',
     '\t\t\t\t\t;'),
    (PAGE, 'not saved when the box is left',
     '\t\t\tpublic void focusLost(java.awt.event.FocusEvent event) {\n\t\t\t\tPanelPage.this.flushNotes();',
     '\t\t\tpublic void focusLost(java.awt.event.FocusEvent event) {\n\t\t\t\t;'),
    (PAGE, "the plugin's echo written over the typing",
     '(first || !this.notesDirty && !this.notes.isFocusOwner())',
     '(true)'),
    (PAGE, "the plugin's own new note never shown",
     '(first || !this.notesDirty && !this.notes.isFocusOwner())',
     '(first)'),
    (PAGE, 'typing lost by moving to another page',
     '\t\t\t// another page: what was typed for the last one goes to the last one first\n\t\t\tthis.flushNotes();',
     '\t\t\t// another page: what was typed for the last one goes to the last one first'),
    (PAGE, "the box left on another plugin's page",
     '\t\tif (wanted != showing) {',
     '\t\tif (wanted && !showing) {'),
    (PAGE, '"Nothing here yet" over the box',
     '\t\tif (this.snapshot.rows.isEmpty() && !this.snapshot.textArea) { // Notes: the box says it, not this',
     '\t\tif (this.snapshot.rows.isEmpty()) {'),
    (PAGE, 'Ctrl+Z able to empty the box of the loaded note',
     '\t\t\t\tthis.notesUndo.discardAllEdits();',
     '\t\t\t\t;'),
    (PAGE, 'no undo at all',
     '\t\t\t\tPanelPage.this.notesUndo.addEdit(event.getEdit());',
     '\t\t\t\t;'),
    (PAGE, 'lines not wrapped, running off the side',
     '\t\tthis.notes.setLineWrap(true);',
     '\t\tthis.notes.setLineWrap(false);'),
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
    _work, inside = workspace('notes')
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
