#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_banktagstest.py.

Breaks Bank tags - the plugin, the client's tag tab column and the bank grid's views - one plausible
way at a time and checks run_banktagstest notices, by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. A tag tab is a view of the bank, and every mutation below still shows one. A
view that leaks into a bank without the Old School switch, a layout drag that sends the bank's own
rearrange packet, a tab whose cells withdraw the wrong slot, an export another client cannot read:
each looks like a working bank tab until it moves or withdraws the wrong thing.

    python3 tools/clienttests/mutate_banktags.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAVA = os.path.join(ROOT, 'src/main/java/jagex2')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')
PLUGIN = os.path.join(JAVA, 'client/plugin/builtin/BankTagsPlugin.java')
DATA = os.path.join(JAVA, 'client/plugin/builtin/BankTagsData.java')
BASE = os.path.join(JAVA, 'client/plugin/Plugin.java')
COLUMN = os.path.join(JAVA, 'client/BankTags.java')
CLIENT = os.path.join(JAVA, 'client/Client.java')
COMPONENT = os.path.join(JAVA, 'config/Component.java')
RUNNER = os.path.join(HERE, 'run_banktagstest.py')

MUTS = [
    # ---- THE GRID'S MAPS. A view is the client's own cell map, so every withdraw reads it.
    (COMPONENT, 'a filter that shows every item',
     '\t\t\t\tif (id <= 0 || !this.invViewFilter.test(id - 1)) {',
     '\t\t\t\tif (id <= 0) {'),
    (COMPONENT, "a filter in slot order rather than the All view's, main tab last",
     '\t\tif (this.invTabCounts != null) {\n\t\t\tint[] c = this.invTabCounts;\n\t\t\tint[] begin',
     '\t\tif (false) {\n\t\t\tint[] c = this.invTabCounts;\n\t\t\tint[] begin'),
    (COMPONENT, 'no rule between the real tabs in a filter',
     '\t\t\t\tif (!opened && lastShown >= 0 && this.invViewRules) {',
     '\t\t\t\tif (false) {'),
    (COMPONENT, "a layout's missing item drawn as nothing at all",
     '\t\t\t\tghost[i] = obj;\n',
     ''),
    (COMPONENT, 'the scroll fitted to the last item, cutting off a faded one under it',
     '\t\tif (this.invCellGhost != null) {\n\t\t\tfor (int i = last + 1;',
     '\t\tif (false) {\n\t\t\tfor (int i = last + 1;'),
    (COMPONENT, "a plugin's HIDE ignored, so tag:food shows everything",
     '\t\t\t\tif (says == SEARCH_HIDE) {\n\t\t\t\t\tcontinue;',
     '\t\t\t\tif (false) {\n\t\t\t\t\tcontinue;'),
    (COMPONENT, "a plugin's SHOW ignored, so a tag never finds an item by itself",
     "\t\t\t\tif (says != SEARCH_SHOW && (obj == null",
     "\t\t\t\tif ((obj == null"),

    # ---- THE CLIENT. Off is off: no Old School bank, no view and no column.
    (CLIENT, 'a view put on the grid with the switch off',
     '\t\tjagex2.client.plugin.BankView view = this.plugins != null && this.bankOsrsOn() ? this.plugins.bankView() : null;',
     '\t\tjagex2.client.plugin.BankView view = this.plugins != null ? this.plugins.bankView() : null;'),
    (CLIENT, 'the plugins asked about a search with the switch off',
     '\t\tgrid.invSearchMatcher = this.plugins != null && this.bankOsrsOn() ? this.bankSearchMatcher : null;',
     '\t\tgrid.invSearchMatcher = this.plugins != null ? this.bankSearchMatcher : null;'),
    (CLIENT, 'the bank open with the switch off',
     '\t\tif (this.bankGridCom == -1 || this.viewportInterfaceId == -1 || !this.bankOsrsOn()) {\n\t\t\treturn false;\n\t\t}\n\t\tComponent grid = Component.get(this.bankGridCom);',
     '\t\tif (this.bankGridCom == -1 || this.viewportInterfaceId == -1) {\n\t\t\treturn false;\n\t\t}\n\t\tComponent grid = Component.get(this.bankGridCom);'),
    (CLIENT, 'the bank open whatever window is',
     '\t\treturn grid != null && grid.layer == this.viewportInterfaceId;',
     '\t\treturn grid != null;'),
    (CLIENT, 'the column never drawn',
     '\t\t\t\t\tthis.bankTags.draw(arg2, arg1, arg0,',
     '\t\t\t\t\tif (false) this.bankTags.draw(arg2, arg1, arg0,'),
    (CLIENT, "a layout's drag sent as the bank's own rearrange",
     '\t\tif (grid.invViewLayout != null) {\n\t\t\tif (this.bankHoveredCell >= 0 && this.objDragCell >= 0',
     '\t\tif (false) {\n\t\t\tif (this.bankHoveredCell >= 0 && this.objDragCell >= 0'),
    (CLIENT, 'an item dropped on a tag tab goes nowhere',
     '\t\tif (this.bankTags.hovered >= 0) {\n\t\t\treturn this.bankTags.dropItem(',
     '\t\tif (false) {\n\t\t\treturn this.bankTags.dropItem('),
    (CLIENT, 'Prevent tag tab item dragging ignored',
     '\t\treturn view != null && view.locksDrags();\n\t}',
     '\t\treturn false;\n\t}'),
    (CLIENT, "a layout's missing item drawn solid, as if the bank held it",
     '\t\t\ticon.transPlotSprite(x, y, 70);\n\t\t\treturn;',
     '\t\t\ticon.plotSprite(y, x);\n\t\t\treturn;'),
    (CLIENT, "a layout's missing item given no menu",
     '\t\t\t\t\t\t\t\t\t\t\tthis.addPluginItemOptions(var13.id, -1, ghost, 0, var18);\n',
     ''),
    (CLIENT, "the grid's cell lost between the menu and the click",
     '\t\t\tthis.pluginItemRows.add(new int[] { comId, slot, obj, count, cell });',
     '\t\t\tthis.pluginItemRows.add(new int[] { comId, slot, obj, count, -1 });'),
    (CLIENT, 'a real tab clicked leaves the tag tab up',
     '\t\t\t\tthis.closeBankView();\n\t\t\t\tthis.applyBankSearch();\n\t\t\t}\n\t\t\tthis.out.p1isaac(79);',
     '\t\t\t\tthis.applyBankSearch();\n\t\t\t}\n\t\t\tthis.out.p1isaac(79);'),
    (CLIENT, 'the search opened over a tag tab, searching only the tab',
     '\t\t\tthis.closeBankView(); // Bank tags: a search is of the whole bank, as Old School\'s is\n',
     ''),

    # ---- THE COLUMN.
    (COLUMN, 'the incinerator ignored, so the tabs run under it',
     '\t\tif (incinTop >= 0 && incinTop < bottom) {\n\t\t\tbottom = incinTop;',
     '\t\tif (false) {\n\t\t\tbottom = incinTop;'),
    (COLUMN, 'room left for one arrow, not two',
     '\t\tint count = Math.max(0, (bottom - upY - 2 * ARROW_H) / STEP);',
     '\t\tint count = Math.max(0, (bottom - upY - ARROW_H) / STEP);'),
    (COLUMN, 'a click on a scrolled column taken as the top tab',
     '\t\t\t\tint index = scroll + row;',
     '\t\t\t\tint index = row;'),
    (COLUMN, 'the wheel over the column also scrolls whatever is under it',
     '\t\t\tc.mouseScrollDelta = 0;\n',
     ''),
    (COLUMN, 'the tabs scrolled until one is left',
     '\t\treturn Math.max(0, tabs - count);',
     '\t\treturn Math.max(0, tabs - 1);'),
    (COLUMN, 'a tab let go on another dropped on itself',
     '\t\tint to = this.hovered;\n\t\tFrame f = this.frame();',
     '\t\tint to = from;\n\t\tFrame f = this.frame();'),

    # ---- THE PLUGIN.
    (PLUGIN, 'Edit-tags offered with the switch off',
     '\t\tif (event.componentId != ItemSlot.BANK || this.account.length() == 0 || !this.ctx.isBankOpen()) {',
     '\t\tif (event.componentId != ItemSlot.BANK || this.account.length() == 0) {'),
    (PLUGIN, 'tag:food read as a tag called "tag:food"',
     '\t\t\tString tag = search.substring(TAG_SEARCH.length()).trim();',
     '\t\t\tString tag = search;'),
    (PLUGIN, 'a plain search never finds an item by its tag',
     '\t\treturn search.length() > 0 && this.data.findTag(item, search.trim()) ? SEARCH_SHOW : SEARCH_UNDECIDED;',
     '\t\treturn SEARCH_UNDECIDED;'),
    (PLUGIN, 'Remove-layout offered on an item the layout shows once',
     '\t\t\tif (event.slot < 0 || this.data.countIn(open, layout[event.cell]) > 1) {',
     '\t\t\tif (true) {'),
    (PLUGIN, 'the open tab clicked again stays open',
     '\t\t\tthis.data.active = tab.equals(this.data.active) ? null : tab;',
     '\t\t\tthis.data.active = tab;'),
    (PLUGIN, 'Remember last Tag Tab always on',
     '\t\t\tif (open && !this.bankWasOpen && !this.rememberTab) {',
     '\t\t\tif (false) {'),
    (PLUGIN, 'nothing written to the file',
     '\t\t\tthis.writeData(fileFor(this.account), this.data.save());',
     '\t\t\tthis.data.save();'),
    (BASE, "a stopped plugin's view left on the bank",
     '\t\tif (had && this.ctx != null) {\n\t\t\tthis.ctx.bankViewChanged();',
     '\t\tif (false) {\n\t\t\tthis.ctx.bankViewChanged();'),

    # ---- THE MODEL: RuneLite's formats and RuneLite's layout moves.
    (DATA, "the export's version not RuneLite's",
     '\t\tStringBuilder out = new StringBuilder("banktags,1,");',
     '\t\tStringBuilder out = new StringBuilder("banktags,2,");'),
    (DATA, "a layout exported item before cell",
     "\t\t\t\t\tout.append(',').append(i).append(',').append(layout[i]);",
     "\t\t\t\t\tout.append(',').append(layout[i]).append(',').append(i);"),
    (DATA, 'an insert that drops the item it shifts',
     '\t\t\tfor (int i = gap; i > to; i--) {',
     '\t\t\tfor (int i = gap; i > to + 1; i--) {'),
    (DATA, "a new tagged item put on the layout's end, past its gaps",
     '\t\t\tint gap = indexOf(layout, -1);\n\t\t\tif (gap < 0) {\n\t\t\t\tlayout = Arrays.copyOf(layout, layout.length + 1);',
     '\t\t\tint gap = -1;\n\t\t\tif (gap < 0) {\n\t\t\t\tlayout = Arrays.copyOf(layout, layout.length + 1);'),
    (DATA, 'the open tab not read back from the file',
     '\t\t\t\t\tdata.active = tag.length() == 0 ? null : tag;',
     '\t\t\t\t\tdata.active = null;'),
    (DATA, 'a rename into an existing tag tags the item twice',
     '\t\t\tif (list.contains(to)) {\n\t\t\t\tlist.remove(at);',
     '\t\t\tif (false) {\n\t\t\t\tlist.remove(at);'),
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
    _work, inside = workspace('banktags')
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
