#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_osrsbanktest.py (the OSRS bank's client half, phase 3).

Every mutation is a plausible slip in the full menus, the tab menus, the drop targets, the drag
codes, the main-first All view or the switch that keeps all of it off against a server without
it. Each must be caught by a named check.

    python3 tools/clienttests/mutate_osrsbank.py [filter]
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
OSRS = os.path.join(J, 'client/BankOsrs.java')
CLIENT = os.path.join(J, 'client/Client.java')
COM = os.path.join(J, 'config/Component.java')
RUNNER = os.path.join(HERE, 'run_osrsbanktest.py')
# THE RUNNER RUNS IN A COPY (mutate_guard.workspace), so its own default - ../DeathPlateau-Content
# beside ITS root - is beside a temp directory, where there is none. Without this the content
# section (11 checks against bank.constant, bank.rs2 and bank_main.if) skipped on every mutation,
# so no mutation could be caught by them.
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    # ---- the switch
    (OSRS, 'the switch trusts a value left over from another login',
     'return varps != null && sent != null && sent[VARP_SWITCH] && varps[VARP_SWITCH] >= 1;',
     'return varps != null && sent != null && varps[VARP_SWITCH] >= 1;'),
    (OSRS, 'the switch needs 2, so phase 2 content never turns it on',
     'sent[VARP_SWITCH] && varps[VARP_SWITCH] >= 1;', 'sent[VARP_SWITCH] && varps[VARP_SWITCH] > 1;'),
    (CLIENT, 'the grid keeps its tab counts with the switch off',
     'grid.invTabCounts = this.bankOsrsOn() ? BankOsrs.tabCounts(this.varps) : null;',
     'grid.invTabCounts = BankOsrs.tabCounts(this.varps);'),
    (CLIENT, 'the switch going off leaves the main-first map up',
     '\t\tif (!this.bankOsrsOn() && grid.invTabCounts == null) {\n\t\t\treturn; // off',
     '\t\tif (!this.bankOsrsOn()) {\n\t\t\treturn; // off'),
    (CLIENT, 'a login does not zero the switch, so its first arrival is not a change',
     '\t\t\t\tthis.varps[BankOsrs.VARP_SWITCH] = 0;\n', ''),

    # ---- the drag-mode table
    (OSRS, 'tab 9 onto tab b is one short', 'return MODE_TAB9_ONTO + to;', 'return MODE_TAB9_ONTO + to - 1;'),
    (OSRS, 'tab a onto tab 9 is one short', 'return MODE_ONTO_TAB9 + from;', 'return MODE_ONTO_TAB9 + from - 1;'),
    (OSRS, 'the two tab 9 ranges swapped',
     '\t\tif (from == TABS) {\n\t\t\treturn MODE_TAB9_ONTO + to;\n\t\t}\n\t\tif (to == TABS) {\n\t\t\treturn MODE_ONTO_TAB9 + from;',
     '\t\tif (from == TABS) {\n\t\t\treturn MODE_ONTO_TAB9 + to;\n\t\t}\n\t\tif (to == TABS) {\n\t\t\treturn MODE_TAB9_ONTO + from;'),
    (OSRS, 'a tab dropped on itself sends a reorder',
     'if (from < 1 || from > TABS || to < 1 || to > TABS || from == to) {', 'if (from < 1 || from > TABS || to < 1 || to > TABS) {'),
    (OSRS, 'the 8 x 8 block written row-major the other way round',
     'return MODE_TAB_SWAP + (from - 1) * 8 + (to - 1);', 'return MODE_TAB_SWAP + (to - 1) * 8 + (from - 1);'),
    (OSRS, 'the incinerator drop is mode 221', 'public static final int MODE_INCINERATE = 222;', 'public static final int MODE_INCINERATE = 221;'),
    (OSRS, 'the incinerator looked for on clientcode 223', 'public static final int INCINERATOR_CODE = 222;', 'public static final int INCINERATOR_CODE = 223;'),
    (OSRS, 'tab 9 left out of the tab buttons', 'public static final int TAB_CODE_LAST = 216;', 'public static final int TAB_CODE_LAST = 215;'),
    (OSRS, 'tab 9 hovered with the switch off',
     'return on ? TAB_CODE_LAST : TAB_CODE_LAST_377;', 'return TAB_CODE_LAST;'),
    (OSRS, "tab 9's count read from 1163, past tab 8's",
     'return tab == TABS ? VARP_TAB_C9 : VARP_TAB_C1 + tab - 1;', 'return VARP_TAB_C1 + tab - 1;'),
    (OSRS, 'Configure-Charges sent as mode 248, the last full-menu entry',
     'public static final int MODE_CHARGES = 249;', 'public static final int MODE_CHARGES = 248;'),
    (CLIENT, 'Configure-Charges offered on every obj in the grid',
     'if (var13.clientCode == BankOsrs.GRID_CODE && BankCharges.is(var23.field845)) {',
     'if (var13.clientCode == BankOsrs.GRID_CODE) {'),
    (CLIENT, 'Configure-Charges offered in the pack beside the bank too',
     'if (var13.clientCode == BankOsrs.GRID_CODE && BankCharges.is(var23.field845)) {',
     'if (BankCharges.is(var23.field845)) {'),
    (CLIENT, 'Configure-Charges sends the full menu\'s first mode',
     'this.out.p1_alt1(BankOsrs.MODE_CHARGES);', 'this.out.p1_alt1(BankOsrs.MODE_FULLOP);'),
    (CLIENT, 'Configure-Charges sends slot 0',
     '\t\t\tthis.out.p1_alt1(BankOsrs.MODE_CHARGES);\n\t\t\tthis.out.p2_alt2(var4);\n\t\t\tthis.out.p2_alt1(var3);',
     '\t\t\tthis.out.p1_alt1(BankOsrs.MODE_CHARGES);\n\t\t\tthis.out.p2_alt2(var4);\n\t\t\tthis.out.p2_alt1(0);'),
    (CLIENT, 'the Configure-Charges row cannot start a drag',
     '\t\t\t|| action == BANK_CHARGES_ACTION || action', '\t\t\t|| false || action'),
    (CLIENT, 'a rune pouch in the pack gets no Configure or Empty',
     'if (this.bankPackPouch(var13, var23.field845)) {', 'if (false) {'),
    (CLIENT, 'every obj in the pack gets Configure and Empty',
     'return (BankOsrs.isRunePouch(obj) || BankOsrs.isBag(obj)) && com.clientCode', 'return com.clientCode'),
    (CLIENT, 'a bag in the pack gets no Empty',
     '(BankOsrs.isRunePouch(obj) || BankOsrs.isBag(obj))', 'BankOsrs.isRunePouch(obj)'),
    (CLIENT, 'a bag gets Configure as well',
     'if (BankOsrs.isRunePouch(var23.field845)) {', 'if (true) {'),
    (OSRS, 'the colossal pouch is not a bag', ', 15032, 15033 };', ' };'),
    (OSRS, 'the fish sack is a bag', ' && obj != FISH_SACK_OBJ;', ';'),
    (CLIENT, 'the pouch rows without the bank open',
     '&& this.bankOpen() && com.layer == this.sidebarInterfaceId;', '&& com.layer == this.sidebarInterfaceId;'),
    (CLIENT, 'the pouch rows whatever the side panel shows',
     '&& this.bankOpen() && com.layer == this.sidebarInterfaceId;', '&& this.bankOpen();'),
    (CLIENT, 'Configure and Empty send each other\'s mode',
     'var5 == BANK_POUCH_CONFIGURE_ACTION ? BankOsrs.MODE_POUCH_CONFIGURE : BankOsrs.MODE_POUCH_EMPTY',
     'var5 == BANK_POUCH_CONFIGURE_ACTION ? BankOsrs.MODE_POUCH_EMPTY : BankOsrs.MODE_POUCH_CONFIGURE'),
    (CLIENT, 'a pouch row sends slot 0',
     '\t\t\tthis.out.p1_alt1(var5 == BANK_POUCH_CONFIGURE_ACTION ? BankOsrs.MODE_POUCH_CONFIGURE : BankOsrs.MODE_POUCH_EMPTY);\n\t\t\tthis.out.p2_alt2(var4);\n\t\t\tthis.out.p2_alt1(var3);',
     '\t\t\tthis.out.p1_alt1(var5 == BANK_POUCH_CONFIGURE_ACTION ? BankOsrs.MODE_POUCH_CONFIGURE : BankOsrs.MODE_POUCH_EMPTY);\n\t\t\tthis.out.p2_alt2(var4);\n\t\t\tthis.out.p2_alt1(0);'),
    (OSRS, 'the divine rune pouch is not a pouch',
     'return obj == RUNE_POUCH_OBJ || obj == DIVINE_RUNE_POUCH_OBJ;', 'return obj == RUNE_POUCH_OBJ;'),
    (OSRS, 'the rune pouch is the obj after it', 'public static final int RUNE_POUCH_OBJ = 8370;', 'public static final int RUNE_POUCH_OBJ = 8369;'),
    # ---- Wear and Wield beside the bank
    (CLIENT, 'the pack beside the bank offers every option the item has',
     'boolean bankPack = var13.interactable && this.bankPackOps(var13);', 'boolean bankPack = false;'),
    (CLIENT, 'the pack beside the bank offers no Wear or Wield',
     'if ((interactable || bankPack) && var23.field830 != null) {', 'if (interactable && var23.field830 != null) {'),
    (CLIENT, 'Use and spells reach the pack beside the bank',
     'boolean interactable = var13.interactable && !bankPack;', 'boolean interactable = var13.interactable;'),
    (CLIENT, 'the banking menu whatever the main panel shows (Equipment Stats loses its Rub and Drop)',
     'return com.layer == this.sidebarInterfaceId && this.bankOpen() || com.layer == this.viewportInterfaceId;',
     'return com.layer == this.sidebarInterfaceId || com.layer == this.viewportInterfaceId;'),
    (CLIENT, 'the deposit box pack keeps every option',
     'return com.layer == this.sidebarInterfaceId && this.bankOpen() || com.layer == this.viewportInterfaceId;',
     'return com.layer == this.sidebarInterfaceId && this.bankOpen();'),
    (CLIENT, 'the settings toggle is ignored',
     'return BankOsrs.isBankItemOp(op) && this.varps[BankOsrs.VARP_ITEM_OPS_OFF] == 0;', 'return BankOsrs.isBankItemOp(op);'),
    (OSRS, 'the toggle is read from the varp after it', 'public static final int VARP_ITEM_OPS_OFF = 3351;',
     'public static final int VARP_ITEM_OPS_OFF = 3352;'),
    (OSRS, 'every option is offered while banking',
     'return op != null && (op.equalsIgnoreCase("Eat")', 'return op != null || (op.equalsIgnoreCase("Eat")'),
    (OSRS, 'a potion cannot be drunk beside the bank',
     'return op != null && (op.equalsIgnoreCase("Eat") || op.equalsIgnoreCase("Drink")', 'return op != null && (op.equalsIgnoreCase("Eat")'),
    (OSRS, 'a greegree cannot be held beside the bank',
     '|| op.equalsIgnoreCase("Equip") || op.equalsIgnoreCase("Hold"));', '|| op.equalsIgnoreCase("Equip"));'),
    (OSRS, 'Empty rides Configure\'s mode', 'public static final int MODE_POUCH_EMPTY = 251;', 'public static final int MODE_POUCH_EMPTY = 250;'),
    (OSRS, 'the filler is the obj after it', 'public static final int FILLER_OBJ = 11900;', 'public static final int FILLER_OBJ = 11901;'),

    # ---- the full menus
    (CLIENT, 'ops 6..14 thrown away on arrival, as the 377 client did',
     '\t\t\t\t\topTarget.iop = java.util.Arrays.copyOf(opTarget.iop, BankOsrs.FULLOP_LAST);\n', ''),
    (CLIENT, 'ops 6..14 stored only once the switch is on - which is after they arrive',
     'if (opTarget != null && opTarget.iop != null && opIndex > opTarget.iop.length && opIndex <= BankOsrs.FULLOP_LAST) {',
     'if (opTarget != null && opTarget.iop != null && opIndex > opTarget.iop.length && opIndex <= BankOsrs.FULLOP_LAST && this.bankOsrsOn()) {'),
    (CLIENT, 'the full menu shown with the switch off',
     'if (!this.bankOsrsOn() || com.iop == null || com.iop.length < BankOsrs.FULLOP_LAST) {',
     'if (com.iop == null || com.iop.length < BankOsrs.FULLOP_LAST) {'),
    (CLIENT, 'a full menu of blanks replaces the five with nothing',
     '\t\t\tif (com.iop[op - 1] != null) {\n\t\t\t\treturn true;\n\t\t\t}\n\t\t}\n\t\treturn false;',
     '\t\t\treturn true;\n\t\t}\n\t\treturn false;'),
    (CLIENT, 'the full menu drawn upside down, op 14 on top',
     'for (int op = BankOsrs.FULLOP_LAST; op >= BankOsrs.FULLOP_FIRST; op--) {',
     'for (int op = BankOsrs.FULLOP_FIRST; op <= BankOsrs.FULLOP_LAST; op++) {'),
    (CLIENT, "each row carries the next op's action",
     'this.menuAction[this.menuSize] = BANK_FULLOP_ACTION + op - BankOsrs.FULLOP_FIRST;',
     'this.menuAction[this.menuSize] = BANK_FULLOP_ACTION + op - BankOsrs.FULLOP_FIRST + 1;'),
    (CLIENT, 'the full menu numbered above 1000, where the sort sinks it under Examine',
     'public static final int BANK_FULLOP_ACTION = 740;', 'public static final int BANK_FULLOP_ACTION = 1740;'),
    (CLIENT, 'every entry sends mode 240',
     'this.out.p1_alt1(BankOsrs.MODE_FULLOP + var5 - BANK_FULLOP_ACTION);', 'this.out.p1_alt1(BankOsrs.MODE_FULLOP);'),
    (CLIENT, 'the full menu sends slot 0, not the slot clicked',
     '\t\t\tthis.out.p2_alt3(var3);\n\t\t\tthis.out.p1_alt1(BankOsrs.MODE_FULLOP',
     '\t\t\tthis.out.p2_alt3(0);\n\t\t\tthis.out.p1_alt1(BankOsrs.MODE_FULLOP'),
    (CLIENT, 'the Deposit menu sent on the bank grid',
     'this.out.p1_alt1(BankOsrs.MODE_FULLOP + var5 - BANK_FULLOP_ACTION);\n\t\t\tthis.out.p2_alt2(var4);',
     'this.out.p1_alt1(BankOsrs.MODE_FULLOP + var5 - BANK_FULLOP_ACTION);\n\t\t\tthis.out.p2_alt2(this.bankGridCom);'),
    (CLIENT, 'a press on a full-menu row is never a drag',
     '\t\t\t|| action >= BANK_FULLOP_ACTION && action <= BANK_FULLOP_ACTION + BankOsrs.FULLOP_LAST - BankOsrs.FULLOP_FIRST\n',
     ''),
    (CLIENT, 'a filler reads Clear with the switch off',
     'boolean filler = var23.field845 == BankOsrs.FILLER_OBJ && this.bankOsrsOn();', 'boolean filler = var23.field845 == BankOsrs.FILLER_OBJ;'),

    # ---- the tab menu
    (CLIENT, 'tab rows with the switch off',
     'if (!this.bankOsrsOn() || this.bankGridCom == -1\n', 'if (this.bankGridCom == -1\n'),
    (CLIENT, 'an empty tab offers Collapse and Release',
     '\t\tif (tab >= 1 && BankOsrs.tabCount(this.varps, tab) <= 0) {\n\t\t\treturn;\n\t\t}\n', ''),
    (CLIENT, 'tab rows offered with an empty bank, where slot 0 is no item and the engine drops the packet',
     ' || grid.invSlotObjId[0] <= 0) {', ') {'),
    (CLIENT, 'All offers Collapse tab', '\t\tif (tab >= 1) {\n\t\t\tthis.menuOption[this.menuSize] = "Collapse tab";',
     '\t\tif (tab >= 0) {\n\t\t\tthis.menuOption[this.menuSize] = "Collapse tab";'),
    (CLIENT, 'the tab rows go above View, so a left click collapses the tab',
     '\t\t\t\t\tthis.addBankTabOptions(var13); // the OSRS bank: under the tab\'s View, so in first\n'
     '\t\t\t\t\tthis.menuOption[this.menuSize] = var13.option;\n\t\t\t\t\tthis.menuAction[this.menuSize] = 518;\n'
     '\t\t\t\t\tthis.menuParamC[this.menuSize] = var13.id;\n\t\t\t\t\tthis.menuSize++;\n',
     '\t\t\t\t\tthis.menuOption[this.menuSize] = var13.option;\n\t\t\t\t\tthis.menuAction[this.menuSize] = 518;\n'
     '\t\t\t\t\tthis.menuParamC[this.menuSize] = var13.id;\n\t\t\t\t\tthis.menuSize++;\n'
     '\t\t\t\t\tthis.addBankTabOptions(var13);\n'),
    (CLIENT, 'Collapse and Release send each other\'s modes',
     '(var5 == BANK_TAB_COLLAPSE_ACTION ? BankOsrs.MODE_COLLAPSE : BankOsrs.MODE_RELEASE) + var6',
     '(var5 == BANK_TAB_COLLAPSE_ACTION ? BankOsrs.MODE_RELEASE : BankOsrs.MODE_COLLAPSE) + var6'),
    (CLIENT, 'the tab rows sent on the tab button, which the engine rejects',
     '\t\t\tthis.out.p1_alt1((var5 == BANK_TAB_COLLAPSE_ACTION ? BankOsrs.MODE_COLLAPSE : BankOsrs.MODE_RELEASE) + var6);\n\t\t\tthis.out.p2_alt2(this.bankGridCom);',
     '\t\t\tthis.out.p1_alt1((var5 == BANK_TAB_COLLAPSE_ACTION ? BankOsrs.MODE_COLLAPSE : BankOsrs.MODE_RELEASE) + var6);\n\t\t\tthis.out.p2_alt2(var4);'),

    # ---- drops and drags
    (CLIENT, 'tab 9 hovered with the switch off (hard-coded range)',
     'if (var13.clientCode >= 207 && var13.clientCode <= BankOsrs.lastTabCode(this.bankOsrsOn()) && arg5 >= var14',
     'if (var13.clientCode >= 207 && var13.clientCode <= 216 && arg5 >= var14'),
    (CLIENT, 'tab 9 never hovered (the old range)',
     'if (var13.clientCode >= 207 && var13.clientCode <= BankOsrs.lastTabCode(this.bankOsrsOn()) && arg5 >= var14',
     'if (var13.clientCode >= 207 && var13.clientCode <= 215 && arg5 >= var14'),
    (CLIENT, 'the incinerator a target with the switch off',
     'if (var13.clientCode == BankOsrs.INCINERATOR_CODE && this.bankOsrsOn() && arg5',
     'if (var13.clientCode == BankOsrs.INCINERATOR_CODE && arg5'),
    (CLIENT, 'a drop on the incinerator falls through to the slot code',
     'if (this.bankIncinHovered && this.objDragInterfaceId != -1 &&', 'if (false && this.objDragInterfaceId != -1 &&'),
    (CLIENT, "the pack's items can be dropped on the incinerator",
     'Component.get(this.objDragInterfaceId).clientCode == BankOsrs.GRID_CODE) {', 'Component.get(this.objDragInterfaceId).clientCode >= 0) {'),
    (CLIENT, 'the incinerator drop names slot 0',
     '\t\t\tthis.out.p2_alt3(this.objDragSlot);\n\t\t\tthis.out.p1_alt1(BankOsrs.MODE_INCINERATE);',
     '\t\t\tthis.out.p2_alt3(0);\n\t\t\tthis.out.p1_alt1(BankOsrs.MODE_INCINERATE);'),
    (CLIENT, 'the incinerator target is not forgotten once used',
     '\t\t\tthis.bankIncinHovered = false;\n\t\t// Bank tabs: dropped on a tab button', '\t\t// Bank tabs: dropped on a tab button'),
    (CLIENT, 'tab onto tab with the 377 formula, so tab 9 lands on 214..222',
     'int tabMode = BankOsrs.tabOntoTab(tabFrom, tabTo);',
     'int tabMode = tabTo >= 1 && tabTo != tabFrom ? 150 + (tabFrom - 1) * 8 + tabTo - 1 : -1;'),
    (CLIENT, 'a tab drag sent before the grid is known',
     '\t\tif (tabMode >= 0 && this.bankGridCom != -1) {', '\t\tif (tabMode >= 0) {'),
    (CLIENT, "tab 9's button leaves a search running",
     'var66.clientCode <= BankOsrs.lastTabCode(this.bankOsrsOn()) && this.bankSearchText', 'var66.clientCode <= 215 && this.bankSearchText'),

    # ---- the All view
    (COM, 'the All view judged by the varp alone: any window from slot 0 counts',
     '\t\treturn this.invWindowCount >= tabbed;', '\t\treturn true;'),
    (COM, 'a window from anywhere counts as All',
     'if (this.invTabCounts == null || this.invWindowCount < 0 || this.invWindowFirst != 0) {',
     'if (this.invTabCounts == null || this.invWindowCount < 0) {'),
    (COM, 'the main-first map never used',
     '\t\tif (this.invAllView()) {\n\t\t\tthis.rebuildAllViewMap(cells);\n\t\t\treturn;\n\t\t}\n', ''),
    (COM, 'the main tab left out', 'for (int block = 0; block <= c.length && cell < cells; block++) {',
     'for (int block = 1; block <= c.length && cell < cells; block++) {'),
    (COM, 'the main tab drawn last again, after tab 9',
     'int from = block == 0 ? start[c.length] : start[block - 1];\n\t\t\tint to = block == 0 ? end : start[block];',
     'int from = block == c.length ? start[c.length] : start[block];\n\t\t\tint to = block == c.length ? end : start[block + 1];'),
    (COM, 'blocks run on without a fresh row',
     '\t\t\t\tif (cell % this.width != 0) {\n\t\t\t\t\tint pad = cell + this.width - cell % this.width;\n\t\t\t\t\twhile (cell < pad && cell < cells) {\n\t\t\t\t\t\tdrop[cell] = prevLast;',
     '\t\t\t\tif (false) {\n\t\t\t\t\tint pad = cell + this.width - cell % this.width;\n\t\t\t\t\twhile (cell < pad && cell < cells) {\n\t\t\t\t\t\tdrop[cell] = prevLast;'),
    (COM, 'padding is no drop target', '\t\t\t\t\t\tdrop[cell] = prevLast;\n', '\t\t\t\t\t\tdrop[cell] = -1;\n'),
    (COM, "padding aimed at the block's first item", '\t\t\tprevLast = to - 1;\n', '\t\t\tprevLast = from;\n'),
    (COM, 'no rule above a block', '\t\t\t\tif (cell < cells) {\n\t\t\t\t\trule[cell] = true;\n\t\t\t\t}\n\t\t\t}\n\t\t\tfor (int slot = from;',
     '\t\t\t}\n\t\t\tfor (int slot = from;'),
    (CLIENT, 'a count varp does not redraw', '\t\t\tthis.bankOsrsVarpChanged();\n\t\t}\n\t\tint var3 = VarpType', '\t\t}\n\t\tint var3 = VarpType'),
    (CLIENT, "tab 9's count varp does not redraw",
     'if (arg1 == BankOsrs.VARP_SWITCH || arg1 == BankOsrs.VARP_TAB_C9\n', 'if (arg1 == BankOsrs.VARP_SWITCH\n'),
    (CLIENT, "tabs 1..8's count varps do not redraw",
     '\t\t\t\t|| arg1 >= BankOsrs.VARP_TAB_C1 && arg1 < BankOsrs.VARP_TAB_C1 + 8) {', '\t\t\t\t) {'),
    (CLIENT, 'the window does not hand the grid its counts',
     '\t\t\t\t\tthis.syncBankTabCounts(winTarget);\n', ''),
    (CLIENT, "the window's re-fit is to its item count, not to the main-first rows",
     '\t\t\t\t\tif (winTarget.invAllView()) {', '\t\t\t\t\tif (false) {'),
    (CLIENT, 'a search no longer starts at the top',
     '\t\t\tsearchParent.field713 = 0;\n', ''),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isfile(os.path.join(CONTENT, 'scripts/interface_bank/configs/bank.constant')):
        print('mutate_osrsbank: no content repo at %s (DP_CONTENT) - the content checks need it' % CONTENT)
        return 2
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('osrsbank')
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
