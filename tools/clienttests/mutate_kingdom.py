#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_kingdomtest.py.

Breaks the Kingdom of Miscellania plugin one plausible way at a time, and checks run_kingdomtest
notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every one of these draws a believable box: 64/127 read as 63%, a told 50%
turned back into 49%, a week away that decays below the 25% floor or not at all, the marriage bit
read as a billion coins, another npc's "rating" believed, a reminder at 50% when the threshold was
50%, or one every tick, one account's kingdom shown to the next.

    python3 tools/clienttests/mutate_kingdom.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
PLUGIN = os.path.join(BUILTIN, 'KingdomPlugin.java')
RUNNER = os.path.join(HERE, 'run_kingdomtest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    # ---- THE SUMS.
    (PLUGIN, 'approval out of 128, so 64 reads 50% and 127 reads 99%',
     '\t\treturn approval * 100 / MAX_APPROVAL;',
     '\t\treturn approval * 100 / 128;'),
    (PLUGIN, 'a told percentage turned back rounding down, so 50% becomes 63 and reads 49%',
     '\t\treturn (p * MAX_APPROVAL + 99) / 100;',
     '\t\treturn p * MAX_APPROVAL / 100;'),
    (PLUGIN, 'the decay not stopping at the 25% floor',
     '\t\t\t\ta = Math.max(APPROVAL_FLOOR, a - (DECAY_BASE - a + 14) / 15);',
     '\t\t\t\ta = a - (DECAY_BASE - a + 14) / 15;'),
    (PLUGIN, 'the decay rounded down rather than up',
     '\t\t\t\ta = Math.max(APPROVAL_FLOOR, a - (DECAY_BASE - a + 14) / 15);',
     '\t\t\t\ta = Math.max(APPROVAL_FLOOR, a - (DECAY_BASE - a) / 15);'),
    (PLUGIN, 'the daily wage not capped at 50,000',
     '\t\t\tc -= Math.min(Math.min(5 + c / 10, WAGE_MAX), c);',
     '\t\t\tc -= Math.min(5 + c / 10, c);'),
    (PLUGIN, 'the stack count in thousands from 10,000 rather than 100,000',
     '\t\tif (n < 100000) {',
     '\t\tif (n < 10000) {'),
    (PLUGIN, 'the kingdom stopping short of Etceteria',
     '\t\treturn x >= 2496 && x <= 2623 && z >= 3816 && z <= 3903;',
     '\t\treturn x >= 2496 && x <= 2582 && z >= 3816 && z <= 3903;'),

    # ---- THE VARPS.
    (PLUGIN, 'the coffer varp read whole, marriage bit and all',
     '\t\t\tthis.coffer = this.ctx.getVarp(VARP_COFFER) & COFFER_MASK;',
     '\t\t\tthis.coffer = this.ctx.getVarp(VARP_COFFER);'),
    (PLUGIN, 'the approval read a bit too low in its varp',
     '\t\t\tthis.approval = this.ctx.getVarp(VARP_APPROVAL) >> APPROVAL_SHIFT & APPROVAL_MASK;',
     '\t\t\tthis.approval = this.ctx.getVarp(VARP_APPROVAL) >> 17 & APPROVAL_MASK;'),
    (PLUGIN, 'the approval varp ignored when the server sends it',
     '\t\tif (this.ctx.isVarpSent(VARP_APPROVAL)) {',
     '\t\tif (false) {'),
    (PLUGIN, 'the quest varp ignored when the server sends it',
     '\t\tif (this.ctx.isVarpSent(VARP_QUEST)) {',
     '\t\tif (false) {'),
    (PLUGIN, 'coins in the coffer not taken as the regency',
     '\t\t\tif (this.coffer > 0) {\n\t\t\t\tthis.regent = true;\n\t\t\t}\n',
     ''),

    # ---- THE WORDS.
    (PLUGIN, 'anybody\'s "approval rating" believed, not only Ghrim\'s',
     '\t\t\tif (!GHRIM.equals(plain(this.ctx.getInterfaceText(chat + 2)))) {\n\t\t\t\treturn;\n\t\t\t}\n',
     ''),
    (PLUGIN, 'any quest\'s journal read as Throne of Miscellania\'s',
     '\n\t\t\t&& plain(this.ctx.getInterfaceText(JOURNAL_TITLE)).equals(QUEST_NAME)) {',
     ') {'),
    (PLUGIN, 'a journal part way through the quest leaving an old regency standing',
     '\t\tthis.regent = complete;',
     '\t\tthis.regent = this.regent || complete;'),
    (PLUGIN, 'a told percentage overwriting the server\'s exact approval',
     '\t\tif (this.approvalExact) {\n\t\t\treturn;\n\t\t}\n\t\tthis.approval = approvalFromPercent(percent);',
     '\t\tthis.approval = approvalFromPercent(percent);'),
    (PLUGIN, 'the colour tags left in, so "@dre@40%" is not a number',
     "\t\t\tif (c == '@' && i + 4 < text.length() && text.charAt(i + 4) == '@') {",
     "\t\t\tif (false) {"),

    # ---- TIME AND THE REMINDER.
    (PLUGIN, 'a told approval never aged, so a week away still reads the day you left',
     '\t\treturn this.approvalExact ? this.approval : decayApproval(this.approval, this.today() - this.approvalDay);',
     '\t\treturn this.approval;'),
    (PLUGIN, 'the reminder at the threshold, not below it',
     '\t\tboolean low = c >= 0 && c < Math.min(this.cofferThreshold, MAX_COFFER)\n\t\t\t|| pct >= 0 && pct < Math.min(this.approvalThreshold, MAX_APPROVAL_PERCENT);',
     '\t\tboolean low = c >= 0 && c <= Math.min(this.cofferThreshold, MAX_COFFER)\n\t\t\t|| pct >= 0 && pct <= Math.min(this.approvalThreshold, MAX_APPROVAL_PERCENT);'),
    (PLUGIN, 'the reminder sent every tick, not once a login',
     '\t\tthis.loginTicks = -1;\n\t\tString message = this.reminder();',
     '\t\tString message = this.reminder();'),
    (PLUGIN, 'the reminder sent with notifications switched off',
     '\t\tif (!this.sendNotifications || !this.regent) {',
     '\t\tif (!this.regent) {'),
    (PLUGIN, 'one account\'s kingdom kept when another logs in',
     '\t\tthis.forget();\n\t\tthis.account = who;',
     '\t\tthis.account = who;'),
    (PLUGIN, 'the regency not read back from the file',
     '\t\tthis.regent = saved.containsKey("regent") && saved.get("regent") == 1;',
     '\t\tthis.regent = false;'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    _work, inside = workspace('kingdom')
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
