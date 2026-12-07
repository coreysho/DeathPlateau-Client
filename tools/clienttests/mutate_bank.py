#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_banktest.py.

Breaks the Bank plugin, Left-click swaps' bank shift-clicks and the client hooks they hang on, one
plausible way at a time, and checks run_banktest notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every one of these is a bank that still mostly works: a value search that
compares one feather where RuneLite compares the stack, ">=" read as ">", "1.5m" not a number, a
range missing its ends, a placeholder worth its full price; a Deposit inventory guard that guards
nothing, or guards with its setting off; Ctrl+F taking the box from someone typing an amount; a
shift-click that withdraws 10 when the player chose 1.

    python3 tools/clienttests/mutate_bank.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client')
PLUGIN = os.path.join(CLIENT, 'plugin/builtin/BankPlugin.java')
SWAPPER = os.path.join(CLIENT, 'plugin/builtin/MenuSwapperPlugin.java')
CONTEXT = os.path.join(CLIENT, 'plugin/PluginContext.java')
MANAGER = os.path.join(CLIENT, 'plugin/PluginManager.java')
CLIENT_JAVA = os.path.join(CLIENT, 'Client.java')
COMPONENT = os.path.join(ROOT, 'src/main/java/jagex2/config/Component.java')
RUNNER = os.path.join(HERE, 'run_banktest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    # ---- THE SYNTAX.
    (PLUGIN, '">=" not an operator of its own, so >=5 is no search at all',
     '+ " *(((?<op>[<>=]|>=|<=) *(?<num>" + NUMBER + "))|"',
     '+ " *(((?<op>[<>=]) *(?<num>" + NUMBER + "))|"'),
    (PLUGIN, 'no decimal point, so 1.5m is a name search',
     'private static final String NUMBER = "[0-9]+(\\\\.[0-9]+)?[kmb]?";',
     'private static final String NUMBER = "[0-9]+[kmb]?";'),
    (PLUGIN, 'case-sensitive, so >1M and QTY find nothing',
     '+ "((?<num1>" + NUMBER + ") *- *(?<num2>" + NUMBER + ")))$", Pattern.CASE_INSENSITIVE);',
     '+ "((?<num1>" + NUMBER + ") *- *(?<num2>" + NUMBER + ")))$");'),
    (PLUGIN, 'k read as a hundred',
     "long multiplier = last == 'k' ? 1000L :",
     "long multiplier = last == 'k' ? 100L :"),
    (PLUGIN, 'a number past a long wrapped round to a negative',
     '\t\t\tif (value.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) >= 0) {\n\t\t\t\treturn Long.MAX_VALUE;\n\t\t\t}\n',
     ''),

    # ---- THE COMPARISONS.
    (PLUGIN, '> taking the number itself',
     '\t\t\t\treturn value > this.low;',
     '\t\t\t\treturn value >= this.low;'),
    (PLUGIN, '< taking the number itself',
     '\t\t\t\treturn value < this.low;',
     '\t\t\t\treturn value <= this.low;'),
    (PLUGIN, '>= leaving the number out',
     '\t\t\t\treturn value >= this.low;',
     '\t\t\t\treturn value > this.low;'),
    (PLUGIN, '<= leaving the number out',
     '\t\t\t\treturn value <= this.low;',
     '\t\t\t\treturn value < this.low;'),
    (PLUGIN, 'a range leaving out its low end',
     '\t\t\t\treturn this.low <= value && value <= this.high;',
     '\t\t\t\treturn this.low < value && value <= this.high;'),
    (PLUGIN, 'a range leaving out its high end',
     '\t\t\t\treturn this.low <= value && value <= this.high;',
     '\t\t\t\treturn this.low <= value && value < this.high;'),

    # ---- WHAT IS COMPARED.
    (PLUGIN, 'one of an item compared, not the stack RuneLite compares',
     '\t\t\tlong qty = total <= 0 ? 0 : this.individual ? 1 : total;',
     '\t\t\tlong qty = total <= 0 ? 0 : 1;'),
    (PLUGIN, 'i/per ignored, so it compares the stack anyway',
     '\t\t\tlong qty = total <= 0 ? 0 : this.individual ? 1 : total;',
     '\t\t\tlong qty = total <= 0 ? 0 : total;'),
    (PLUGIN, 'a placeholder worth one of its item',
     '\t\t\tlong qty = total <= 0 ? 0 : this.individual ? 1 : total;',
     '\t\t\tlong qty = this.individual ? 1 : total;'),
    (PLUGIN, 'no prefix the store value alone, not the larger of the two',
     '\t\t\t\t\tvalue = Math.max(ge, ha);',
     '\t\t\t\t\tvalue = ge;'),
    (PLUGIN, 'ha the store value',
     '\t\t\t\tcase HA:\n\t\t\t\t\tvalue = ha;',
     '\t\t\t\tcase HA:\n\t\t\t\t\tvalue = ge;'),
    (PLUGIN, 'qty the value',
     '\t\t\t\tcase QTY:\n\t\t\t\t\tvalue = qty;',
     '\t\t\t\tcase QTY:\n\t\t\t\t\tvalue = ge;'),
    (PLUGIN, 'high alchemy at the full store value',
     '\t\treturn LootTracker.highAlch(valueEach(objId, cacheValue));',
     '\t\treturn valueEach(objId, cacheValue);'),
    (PLUGIN, 'coins at their cache value, not 1gp as Item prices has them',
     '\t\tif (objId == ItemPricesPlugin.COINS) {\n\t\t\treturn 1;',
     '\t\tif (objId == -2) {\n\t\t\treturn 1;'),
    (PLUGIN, 'a bank filler found by a value search',
     '\t\tif (this.lastQuery == null || objId == BankOsrs.FILLER_OBJ) {',
     '\t\tif (this.lastQuery == null) {'),
    (PLUGIN, 'the parsed search kept after the text changed',
     '\t\tif (!search.equals(this.lastSearch)) {',
     '\t\tif (this.lastSearch == null) {'),
    (COMPONENT, 'a stack per slot rather than the bank\'s whole holding of the item',
     '\t\t\ttotals.put(id - 1, had == null ? count : had + count);',
     '\t\t\ttotals.put(id - 1, count);'),
    (COMPONENT, 'the plugins never asked, so the search is by name only',
     '\t\t\t\tif (says != SEARCH_SHOW && !named && (totals == null || !this.invSearchMatch.matches(this.invSearch, id - 1, totals.get(id - 1)))) {',
     '\t\t\t\tif (says != SEARCH_SHOW && !named) {'),
    (CLIENT_JAVA, 'the bank search never handed the plugins\' matcher',
     '\t\tgrid.invSearchMatch = this.plugins == null ? null : this.plugins.bankSearchMatch();',
     '\t\tgrid.invSearchMatch = null;'),
    (MANAGER, 'a switched-off plugin still asked about the bank search',
     '''		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			try {
				if (entry.plugin.matchesBankSearch(search, objId, total)) {''',
     '''		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			try {
				if (entry.plugin.matchesBankSearch(search, objId, total)) {'''),

    # ---- DISABLE LEFT-CLICK.
    (PLUGIN, 'Deposit inventory guarded with its setting off',
     '\t\treturn com == DEPOSIT_INVENTORY && this.rightClickBankInventory',
     '\t\treturn com == DEPOSIT_INVENTORY'),
    (PLUGIN, 'Deposit worn items guarded by the inventory setting',
     '\t\t\t|| com == DEPOSIT_WORN && this.rightClickBankEquip',
     '\t\t\t|| com == DEPOSIT_WORN && this.rightClickBankInventory'),
    (PLUGIN, 'Release all placeholders, under the padlock, not guarded with it',
     '\t\t\t|| (com == PLACEHOLDERS || com == RELEASE_PLACEHOLDERS) && this.rightClickPlaceholders;',
     '\t\t\t|| com == PLACEHOLDERS && this.rightClickPlaceholders;'),
    (PLUGIN, 'the guards on without the Old School bank (varp 2567)',
     '\t\tif (!this.ctx.isBankOpen() || !osrsBank(this.ctx)) {\n\t\t\treturn;',
     '\t\tif (!this.ctx.isBankOpen()) {\n\t\t\treturn;'),
    (PLUGIN, 'the guards on with the bank closed',
     '\t\tif (!this.ctx.isBankOpen() || !osrsBank(this.ctx)) {\n\t\t\treturn;',
     '\t\tif (!osrsBank(this.ctx)) {\n\t\t\treturn;'),
    (CONTEXT, 'forceRightClick asking for nothing',
     '\t\tthis.client.menuForceRightClick = true;\n',
     ''),
    (CLIENT_JAVA, 'the left click not opening a forced menu, so Deposit inventory still empties the pack',
     '\t\t\tif (var2 == 1 && this.menuForceRightClick && this.menuSize > 1) {',
     '\t\t\tif (false) {'),
    (CLIENT_JAVA, 'the guard left over on the next menu, so every click after it opens a menu',
     '\t\tthis.menuForceRightClick = false;\n',
     ''),

    # ---- THE SHORTCUT.
    (PLUGIN, 'a modifier not named in the binding allowed, so Ctrl+Shift+F is Ctrl+F',
     '\t\tif (held != bind[1]) {',
     '\t\tif ((held & bind[1]) != bind[1]) {'),
    (PLUGIN, 'the shortcut taking keys from another text box',
     '\t\tif (!this.ctx.isLoggedIn() || !this.ctx.isBankOpen() || this.ctx.isTextInputOpen()) {',
     '\t\tif (!this.ctx.isLoggedIn() || !this.ctx.isBankOpen()) {'),
    (PLUGIN, 'the shortcut swallowing its key with the bank closed',
     '\t\tif (!this.ctx.isLoggedIn() || !this.ctx.isBankOpen() || this.ctx.isTextInputOpen()) {',
     '\t\tif (!this.ctx.isLoggedIn() || this.ctx.isTextInputOpen()) {'),
    (PLUGIN, 'a letter binding firing in the middle of a chat line',
     '\t\tif (types(bind) && this.ctx.getChatInput().length() > 0) {',
     '\t\tif (false) {'),
    (PLUGIN, 'the shortcut key not swallowed, so a letter binding also types',
     '\t\tthis.searchPending = true;\n\t\treturn 0;',
     '\t\tthis.searchPending = true;\n\t\treturn key;'),
    (PLUGIN, 'the shortcut left pending, so the search keeps reopening',
     '\t\t\tthis.searchPending = false;\n\t\t\tthis.ctx.openBankSearch();',
     '\t\t\tthis.ctx.openBankSearch();'),
    (PLUGIN, 'Shift+ read as Ctrl+',
     '\t\t\t\tmods |= SHIFT;',
     '\t\t\t\tmods |= CTRL;'),
    (PLUGIN, 'F1 read as F2',
     '\t\t\t\tcode = n >= 1 && n <= 12 ? VK_F1 - 1 + n : KeyRemappingPlugin.NONE;',
     '\t\t\t\tcode = n >= 1 && n <= 12 ? VK_F1 + n : KeyRemappingPlugin.NONE;'),
    (PLUGIN, 'Ctrl+a letter counted as typing one',
     '\t\treturn (bind[1] & (CTRL | ALT)) == 0 && !(bind[0] >= VK_F1 && bind[0] < VK_F1 + 12) && bind[0] != 27;',
     '\t\treturn !(bind[0] >= VK_F1 && bind[0] < VK_F1 + 12) && bind[0] != 27;'),
    (CONTEXT, 'Ctrl never held',
     '\t\treturn this.client.actionKey[GameShell.KEY_CTRL] == 1;',
     '\t\treturn false;'),
    (CLIENT_JAVA, 'the search opened over another text box - or closed, when it is the search',
     '\t\tif (!this.bankOpen() || this.isTypingElsewhere()) {',
     '\t\tif (!this.bankOpen()) {'),
    (CLIENT_JAVA, 'any window counted as the bank',
     '\t\treturn grid != null && grid.layer == this.viewportInterfaceId;',
     '\t\treturn grid != null;'),

    # ---- SHIFT AT THE BANK.
    (SWAPPER, 'the bank shift-click never asked',
     '\t\tif (this.shiftBankSwap(event.size)) {\n\t\t\treturn;\n\t\t}\n',
     ''),
    (SWAPPER, 'the bank shift-click without Shift',
     '\t\tif (!this.ctx.isShiftHeld() || !this.ctx.isBankOpen() || !BankPlugin.osrsBank(this.ctx)) {',
     '\t\tif (!this.ctx.isBankOpen() || !BankPlugin.osrsBank(this.ctx)) {'),
    (SWAPPER, 'the bank shift-click with the bank closed',
     '\t\tif (!this.ctx.isShiftHeld() || !this.ctx.isBankOpen() || !BankPlugin.osrsBank(this.ctx)) {',
     '\t\tif (!this.ctx.isShiftHeld() || !BankPlugin.osrsBank(this.ctx)) {'),
    (SWAPPER, 'the bank shift-click without the Old School bank (varp 2567)',
     '\t\tif (!this.ctx.isShiftHeld() || !this.ctx.isBankOpen() || !BankPlugin.osrsBank(this.ctx)) {',
     '\t\tif (!this.ctx.isShiftHeld() || !this.ctx.isBankOpen()) {'),
    (SWAPPER, 'withdraw and deposit settings swapped over',
     '\t\tString want = com == ItemPricesPlugin.BANK ? bankRow(this.bankWithdrawShiftClick)\n'
     '\t\t\t: com == ItemPricesPlugin.BANK_SIDE ? bankRow(this.bankDepositShiftClick) : null;',
     '\t\tString want = com == ItemPricesPlugin.BANK ? bankRow(this.bankDepositShiftClick)\n'
     '\t\t\t: com == ItemPricesPlugin.BANK_SIDE ? bankRow(this.bankWithdrawShiftClick) : null;'),
    (SWAPPER, 'an item anywhere swapped, not only in the bank',
     '\t\t\t: com == ItemPricesPlugin.BANK_SIDE ? bankRow(this.bankDepositShiftClick) : null;',
     '\t\t\t: bankRow(this.bankDepositShiftClick);'),
    (SWAPPER, 'rows matched by their start, so Withdraw-1 takes Withdraw 10',
     '\t\t\tif ((at < 0 ? option : option.substring(0, at)).equalsIgnoreCase(want)) {',
     '\t\t\tif (option.startsWith(want)) {'),
    (SWAPPER, 'a setting\'s dash kept, so it names no row',
     '\t\treturn dash < 0 ? choice : choice.substring(0, dash) + " " + choice.substring(dash + 1);',
     '\t\treturn choice;'),
    (SWAPPER, 'the promoted row not coloured',
     '\t\t\t\t\tthis.colourSwapped ? PluginConfig.parseColour(this.swapColour) : 0);',
     '\t\t\t\t\t0);'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    _work, inside = workspace('bank')
    env = dict(os.environ, DP_CONTENT=CONTENT)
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
