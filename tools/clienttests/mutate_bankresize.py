#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_bankresizetest.py (the OSRS bank, taller in resizable mode).

Every mutation is a plausible slip in Old School's sizing rule, in what grows, moves or repeats, in
putting the definitions back, in the draw and the menu agreeing, in the switch and fixed mode that
must see none of it, or in the dragged item drawn over the tab row. Each must be caught by a named
check.

    python3 tools/clienttests/mutate_bankresize.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN - see mutate_guard.workspace.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
J = os.path.join(ROOT, 'src/main/java/jagex2')
TALL = os.path.join(J, 'client/BankResize.java')
CLIENT = os.path.join(J, 'client/Client.java')
RUNNER = os.path.join(HERE, 'run_bankresizetest.py')
# THE RUNNER RUNS IN A COPY (mutate_guard.workspace), so its own default - ../DeathPlateau-Content
# beside ITS root - is beside a temp directory, where there is none. Without this every mutation
# ran against the fixture alone, and the check that the fixture IS the content's bank_main.if
# never ran, so no mutation could be caught by it.
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    # ---- Old School's rule (script 840)
    (TALL, 'the cap is 900, not 800', 'public static final int MAX_WINDOW_H = 800;', 'public static final int MAX_WINDOW_H = 900;'),
    (TALL, 'no margin: H, not H - 3', 'public static final int MARGIN = 3;', 'public static final int MARGIN = 0;'),
    (TALL, 'a short open area shrinks the bank',
     'return Math.max(0, Math.min(MAX_WINDOW_H, openH - MARGIN) - WINDOW_H);', 'return Math.min(MAX_WINDOW_H, openH - MARGIN) - WINDOW_H;'),
    (TALL, 'the root centred as if it were 334 tall',
     'return Math.max(0, (openH - (ROOT_H + extra)) / 2);', 'return Math.max(0, (openH - ROOT_H) / 2);'),
    (TALL, 'the root may start above the open area',
     'return Math.max(0, (openH - (ROOT_H + extra)) / 2);', 'return (openH - (ROOT_H + extra)) / 2 - 1;'),

    # ---- what grows, moves and repeats
    (TALL, 'a piece starting on the line stays put', 'if (y >= this.line) {', 'if (y > this.line) {'),
    (TALL, 'a layer across the line is not stretched',
     '\t\t\t\tif (c.type == 0 || c.type == 3) {\n\t\t\t\t\tthis.kind[i] = STRETCH;', '\t\t\t\tif (c.type == 3) {\n\t\t\t\t\tthis.kind[i] = STRETCH;'),
    (TALL, 'a tile across the line is not repeated', 'this.kind[i] = REPEAT;', 'this.kind[i] = KEEP;'),
    (TALL, 'the bottom group found one layer too shallow',
     'holds(c, BankOsrs.INCINERATOR_CODE, 2)', 'holds(c, BankOsrs.INCINERATOR_CODE, 1)'),
    (TALL, 'the root does not grow, so everything below 334 is clipped', '\t\tthis.root.height += this.extra;\n', ''),
    (TALL, 'nothing moves down', '\t\t\t\tthis.root.childY[i] += this.extra;\n', ''),
    (TALL, 'nothing stretches', '\t\t\t\tc.height += this.extra;\n', ''),
    (TALL, 'the taller layer keeps the short scroll height, so a bank that fits still scrolls',
     'if (c.scroll != 0 && c.scroll - slack <= c.height) {', 'if (false) {'),
    (TALL, 'the gap under the last row still scrolls the taller view',
     'int slack = i == this.items ? this.gridMarginY : 0;', 'int slack = 0;'),
    (TALL, 'the repeats stop a tile short of the gap', 'return next < this.extra ? next : this.extra;', 'return next < this.extra ? next : 0;'),
    (TALL, 'the repeats run past the bottom of the window', 'return next < this.extra ? next : this.extra;', 'return next;'),

    # ---- putting it back
    (TALL, 'restore leaves the moved pieces down', '\t\t\tthis.root.childY[i] = this.savedChildY[i];\n', ''),
    (TALL, 'restore leaves the stretched heights', '\t\t\t\tc.height = this.savedHeight[i];\n', ''),
    (TALL, 'restore leaves the taller scroll height', '\t\t\t\tc.scroll = this.savedScroll[i];\n', ''),
    (TALL, 'restore leaves the root tall', '\t\tthis.root.height = this.savedRootHeight;\n', ''),
    (CLIENT, 'nothing is ever put back', '\t\t\tthis.bankTall = null;\n\t\t\ttall.restore();', '\t\t\tthis.bankTall = null;'),

    # ---- the switch, fixed mode, and the draw and the menu agreeing
    (CLIENT, 'fixed mode stretched too', 'if (!this.layout.resizable || this.viewportInterfaceId == -1 || !this.bankOsrsOn()) {',
     'if (this.viewportInterfaceId == -1 || !this.bankOsrsOn()) {'),
    (CLIENT, 'stretched with the switch off', 'if (!this.layout.resizable || this.viewportInterfaceId == -1 || !this.bankOsrsOn()) {',
     'if (!this.layout.resizable || this.viewportInterfaceId == -1) {'),
    (CLIENT, 'never stretched at all', '\t\t\ttall.apply();\n\t\t\tthis.bankTall = tall;', '\t\t\tthis.bankTall = tall;'),
    (CLIENT, 'a read from inside the draw stretches it twice',
     '\t\tif (this.bankTall != null) {\n\t\t\treturn null;\n\t\t}\n\t\tBankResize tall', '\t\tBankResize tall'),
    (CLIENT, 'drawn short', '\t\tBankResize tall = this.stretchMain();\n\t\ttry {\n\t\t\tthis.drawInterface(',
     '\t\tBankResize tall = null;\n\t\ttry {\n\t\t\tthis.drawInterface('),
    (CLIENT, "drawn at the 334 root's place", 'this.drawInterface(this.mainInterfaceY(this.bankTall), this.layout.mainX, root, 0);',
     'this.drawInterface(this.layout.mainY, this.layout.mainX, root, 0);'),
    (CLIENT, 'the menu built against the short bank',
     '\t\tBankResize tall = this.stretchMain();\n\t\ttry {\n\t\t\tthis.handleInterfaceInput(',
     '\t\tBankResize tall = null;\n\t\ttry {\n\t\t\tthis.handleInterfaceInput('),
    (CLIENT, "the menu built at the 334 root's place",
     'this.handleInterfaceInput(this.layout.vpY + this.mainInterfaceY(this.bankTall), root, 0, 0,',
     'this.handleInterfaceInput(this.layout.vpY + this.layout.mainY, root, 0, 0,'),
    (CLIENT, 'a click on the taller part goes through to the scene',
     '\t\tBankResize tall = this.stretchMain();\n\t\ttry {\n\t\t\tint top', '\t\tBankResize tall = null;\n\t\ttry {\n\t\t\tint top'),
    (CLIENT, "a plugin is told the 334 root's place",
     'new int[] { this.layout.mainX, this.mainInterfaceY(this.bankTall != null ? this.bankTall : this.bankTallPlan()) };',
     'new int[] { this.layout.mainX, this.layout.mainY };'),
    (CLIENT, 'a plugin reads the bank short',
     '\t\tBankResize tall = this.stretchMain();\n\t\ttry {\n\t\t\treturn read.get();',
     '\t\tBankResize tall = null;\n\t\ttry {\n\t\t\treturn read.get();'),
    (CLIENT, 'the bank re-fits the root, as its 377 layer id says, so it scrolls past its rows',
     '\t\tComponent parent = parentOf(top, grid.id, 0);\n\t\treturn parent != null ? parent : top;', '\t\treturn top;'),
    (CLIENT, 'the scroll layer fix reaches the 377 bank too, with the switch off',
     'if (top == null || !this.bankOsrsOn()) {', 'if (top == null) {'),
    (CLIENT, 'the frame tiles are not repeated down the gap',
     'if (this.bankTall != null && arg2 == this.bankTall.root) {', 'if (false) {'),

    # ---- the dragged item
    (CLIENT, 'the dragged item is lifted with the switch off',
     'lifted = var14.clientCode == BankOsrs.GRID_CODE && this.bankOsrsOn();', 'lifted = var14.clientCode == BankOsrs.GRID_CODE;'),
    (CLIENT, 'the dragged item is never lifted, and stays clipped to the grid',
     'lifted = var14.clientCode == BankOsrs.GRID_CODE && this.bankOsrsOn();', 'lifted = false;'),
    (CLIENT, 'the lifted item is never drawn', '\t\t\t\tthis.drawLiftedObj();\n', ''),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isfile(os.path.join(CONTENT, 'scripts/interface_bank/interfaces/bank_main.if')):
        print('mutate_bankresize: no content repo at %s (DP_CONTENT) - the fixture check needs it' % CONTENT)
        return 2
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('bankresize')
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
                               env=dict(os.environ, DP_CONTENT=CONTENT))
        finally:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path])
        fired = [l.strip()[5:].strip() for l in r.stdout.split('\n') if l.startswith('FAIL')]
        if r.returncode == 0:
            print('  %-5s %-80s %s' % ('GREEN', why, 'NOT CAUGHT'))
            bad += 1
        elif fired:
            print('  %-5s %-80s %s' % ('red', why, 'caught by: ' + fired[0][:52]))
        else:
            print('  %-5s %-80s %s' % ('red', why,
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
