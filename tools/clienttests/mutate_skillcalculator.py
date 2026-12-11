#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_skillcalculatortest.py.

Breaks the Skill calculator, its generated table and the page API under it (ConfigList.fields, the
PanelPage boxes, Sprite.copy) one plausible way at a time and checks run_skillcalculatortest
notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below still shows a calculator with numbers in it. A count
rounded the wrong way, a bonus applied to an action it does not cover, the rate left out, a level
typed and never answered with its experience: each is a page that looks right and tells the player
the wrong number of logs.

    python3 tools/clienttests/mutate_skillcalculator.py [filter]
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
PLUGIN = os.path.join(JAVA, 'plugin/builtin/SkillCalculatorPlugin.java')
DATA = os.path.join(JAVA, 'plugin/builtin/SkillCalculatorData.java')
PAGE = os.path.join(JAVA, 'plugin/ui/PanelPage.java')
MANAGER = os.path.join(JAVA, 'plugin/PluginManager.java')
SPRITE = os.path.join(JAVA, 'plugin/Sprite.java')
ICONS = os.path.join(JAVA, 'plugin/ui/Icons.java')
RUNNER = os.path.join(HERE, 'run_skillcalculatortest.py')

MUTS = [
    # ---- THE ARITHMETIC.
    (PLUGIN, 'a bonus rounded up, where the content rounds down',
     '\t\t\t\txp = xp * SkillCalculatorData.BONUS_NUM[c][i] / SkillCalculatorData.BONUS_DEN[c][i];',
     '\t\t\t\txp = (xp * SkillCalculatorData.BONUS_NUM[c][i] + SkillCalculatorData.BONUS_DEN[c][i] - 1) / SkillCalculatorData.BONUS_DEN[c][i];'),
    (PLUGIN, 'a bonus applied to an action it does not cover',
     '\t\t\tif ((excluded & (1 << i)) == 0) {',
     '\t\t\tif (true) {'),
    (PLUGIN, 'the experience rate left out',
     '\t\treturn xp * SkillCalculatorData.RATES[this.rate];',
     '\t\treturn xp;'),
    (PLUGIN, 'the count rounded down, a log short of the target',
     '\t\treturn (needed * 10 - 1) / tenths + 1;',
     '\t\treturn needed * 10 / tenths;'),
    (PLUGIN, 'the selection counted as its last action, not their sum',
     '\t\t\t\t\txp += p.actionXp(a.intValue());',
     '\t\t\t\t\txp = p.actionXp(a.intValue());'),
    (PLUGIN, 'the curve worked out in whole sevenths',
     '\t\t\tpoints += (int) Math.floor(level + 300.0 * Math.pow(2.0, level / 7.0));',
     '\t\t\tpoints += (int) Math.floor(level + 300.0 * Math.pow(2.0, level / 7));'),

    # ---- THE BOXES' MEANING.
    (PLUGIN, "the player's own experience not read when a skill opens",
     '\t\tthis.currentXp = this.ctx == null ? 0 : bound(this.ctx.getExperience(stat), 0, MAX_SKILL_XP);',
     '\t\tthis.currentXp = 0;'),
    (PLUGIN, 'levels capped at 99, not at RuneLite\'s 126',
     '\t\t\tthis.currentLevel = bound(value, 1, MAX_VIRT_LEVEL);',
     '\t\t\tthis.currentLevel = bound(value, 1, 99);'),
    (PLUGIN, 'a target below the current experience left there',
     '\t\tif (this.targetXp < this.currentXp) {',
     '\t\tif (false) {'),
    (PLUGIN, '"1,000,000 xp" not read as a million',
     '\t\tString digits = text == null ? "" : text.replaceAll("\\\\D", "");',
     '\t\tString digits = text == null ? "" : text.trim();'),
    (PLUGIN, 'an action at your level called locked',
     '\t\tif (this.currentLevel >= level) {',
     '\t\tif (this.currentLevel > level) {'),

    # ---- THE OPTIONS, THE SEARCH, THE RATE.
    (PLUGIN, 'exclusive bonuses stacked',
     '\t\tif (group >= 0) {',
     '\t\tif (false) {'),
    (PLUGIN, 'the options carried over to another skill',
     '\t\t\tthis.bonuses.clear();\n',
     ''),
    (PLUGIN, 'the search ignored',
     '\t\t\tif (want.length() == 0 || names[i].toLowerCase(Locale.ROOT).contains(want)) {',
     '\t\t\tif (true) {'),
    (PLUGIN, 'an option labelled with its whole multiplier, "102.5%", not what it adds',
     '\t\tint basis = Math.round(10000f * (num - den) / den);',
     '\t\tint basis = Math.round(10000f * num / den);'),
    (PLUGIN, 'the page left on the last skill when the plugin is switched off and on',
     '\t\tthis.calculator = -1;\n\t\tthis.bonuses.clear();',
     '\t\tthis.bonuses.clear();'),
    (PLUGIN, 'the rate never kept',
     '\t\t\t\tp.writeData(RATE_FILE, SkillCalculatorData.RATE_NAMES[p.rate]);',
     '\t\t\t\t;'),

    # ---- THE TABLE.
    (DATA, 'a hand edit of the generated table',
     '\t\t\t675, // Willow logs - skill_woodcutting/configs/trees.dbrow willow_tree_table',
     '\t\t\t676, // Willow logs - skill_woodcutting/configs/trees.dbrow willow_tree_table'),

    # ---- THE PAGE API.
    (MANAGER, 'what was typed handed over as nothing',
     '\t\t\tthis.list.onField(index, text == null ? "" : text);',
     '\t\t\tthis.list.onField(index, "");'),
    (MANAGER, "a box's tooltip never read",
     '\t\t\t\tthis.fieldTips[i] = panel.list.fieldTip(i);',
     '\t\t\t\tthis.fieldTips[i] = null;'),
    (PAGE, 'the boxes never put on the page',
     '\t\tif (this.fieldBoxes.length > 0) {\n\t\t\tthis.rows.add(this.fieldsBox);',
     '\t\tif (false) {\n\t\t\tthis.rows.add(this.fieldsBox);'),
    (PAGE, "the plugin's text written over the typing",
     '\t\t\tif (!this.fieldDirty[i] && !box.getText().equals(text)) {',
     '\t\t\tif (!box.getText().equals(text)) {'),
    (PAGE, 'the answer left until the sidebar next ticks',
     '\t\t\t\t\t\t\t\t\tPanelPage.this.show(fresh);',
     '\t\t\t\t\t\t\t\t\t;'),
    (PAGE, 'a box left without Enter never handed over',
     '\t\t\t\t\tif (PanelPage.this.fieldDirty[which]) {',
     '\t\t\t\t\tif (false) {'),
    (PAGE, "a box handed over keeps its typing when the plugin's answer is unchanged",
     '\t\t\tthis.pluginFieldTexts[index] = null;\n',
     ''),
    (ICONS, 'the calculator icon missing from the known set, so the page takes the fallback',
     ', "marker", "calc", "star" };',
     ', "marker", "star" };'),
    (SPRITE, "a copy that shares the cache's pixels",
     '\t\tPix32 out = new Pix32(this.image.wi, this.image.hi);\n\t\tint[] from = this.image.pixels;\n\t\tif (from != null) {',
     '\t\tPix32 out = new Pix32(this.image.wi, this.image.hi);\n\t\tint[] from = this.image.pixels;\n\t\tout.pixels = from;\n\t\tif (false) {'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    if not os.path.isdir(CONTENT):
        print('no content repo at %s - the table mutation below may survive, honestly' % CONTENT)
    env = dict(os.environ, DP_CONTENT=CONTENT)
    _work, inside = workspace('skillcalculator')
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
                               timeout=1800, env=env)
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
