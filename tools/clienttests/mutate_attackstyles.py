#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_attackstylestest.py.

Breaks the Attack Styles plugin, its generated table, the generator and the client hooks under it
one plausible way at a time, and checks run_attackstylestest notices - by NAMING a check, not by
crashing.

WHY THIS NEEDS A SUITE. Every one of these draws a box that looks right: a longrange style that
forgot it trains Defence, a warning that misses the second skill of two, a tab whose buttons are
named but whose styles are off by one, a "Remove warned styles" that only paints over a button the
player can still click. And the table is generated, so a generator that misreads the content
writes a wrong table that compiles. The generator mutations are caught by the test's --check
against the content, so this needs the content repo: beside this one, or named by DP_CONTENT.

    python3 tools/clienttests/mutate_attackstyles.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
PLUGIN = os.path.join(BUILTIN, 'AttackStylesPlugin.java')
TABLE = os.path.join(BUILTIN, 'AttackStyleTable.java')
GENERATOR = os.path.join(ROOT, 'tools/attackstyles/make_styles.py')
API = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin')
BASE = os.path.join(API, 'Plugin.java')
MANAGER = os.path.join(API, 'PluginManager.java')
CONTEXT = os.path.join(API, 'PluginContext.java')
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client/Client.java')
RUNNER = os.path.join(HERE, 'run_attackstylestest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    # ---- THE WORDS.
    (PLUGIN, 'Controlled named by its three skills instead of Shared',
     '\t\tif (skills.length >= 3) {',
     '\t\tif (skills.length >= 4) {'),
    (PLUGIN, 'two skills joined with a comma, "Ranged, Defence"',
     '\t\t\t\tout.append(" and ");',
     '\t\t\t\tout.append(", ");'),
    (PLUGIN, 'the mode read one past the button that is lit',
     '\t\treturn AttackStyleTable.STYLE[tab][mode];',
     '\t\treturn AttackStyleTable.STYLE[tab][Math.min(mode + 1, AttackStyleTable.STYLE[tab].length - 1)];'),

    # ---- THE WARNINGS.
    (PLUGIN, 'Warn for Strength wired to the Defence box',
     '\t\t\tcase 1:\n\t\t\t\treturn this.warnForStrength;',
     '\t\t\tcase 1:\n\t\t\t\treturn this.warnForDefence;'),
    (PLUGIN, 'a style warned only by its first skill, so Longrange never warns for Defence',
     '\t\tfor (int i = 0; i < skills.length; i++) {\n\t\t\tif (this.warnFor(skills[i])) {',
     '\t\tfor (int i = 0; i < Math.min(1, skills.length); i++) {\n\t\t\tif (this.warnFor(skills[i])) {'),
    (PLUGIN, 'Always show style off hiding a warned style too',
     '\t\treturn this.alwaysShowStyle || this.warned(style) ? text(style) : null;',
     '\t\treturn this.alwaysShowStyle ? text(style) : null;'),
    (PLUGIN, 'the warning never drawn in red',
     '\t\tint colour = this.warned(style(this.tab(), this.mode())) ? RED : WHITE;',
     '\t\tint colour = WHITE;'),

    # ---- WHAT COMES OFF THE TAB.
    (PLUGIN, 'warned styles taken off whether or not Remove warned styles is ticked',
     '\t\t\tif (this.removeWarnedStyles && this.warned(AttackStyleTable.STYLE[tab][mode])) {\n\t\t\t\tn += parts[mode].length;',
     '\t\t\tif (this.warned(AttackStyleTable.STYLE[tab][mode])) {\n\t\t\t\tn += parts[mode].length;'),
    (PLUGIN, 'only the button taken off, its icon and caption left floating',
     '\t\t\t\tSystem.arraycopy(parts[mode], 0, out, at, parts[mode].length);\n\t\t\t\tat += parts[mode].length;',
     '\t\t\t\tSystem.arraycopy(parts[mode], 0, out, at, 1);\n\t\t\t\tat += parts[mode].length;'),
    (PLUGIN, 'Hide auto retaliate making room for the button and never putting it in',
     '\t\tif (this.hideAutoRetaliate) {\n\t\t\tSystem.arraycopy(',
     '\t\tif (false) {\n\t\t\tSystem.arraycopy('),
    (PLUGIN, 'the frame check blind to Remove warned styles, so unticking it changes nothing',
     '\t\treturn (key * 2 + (this.removeWarnedStyles ? 1 : 0)) * 2 + (this.hideAutoRetaliate ? 1 : 0);',
     '\t\treturn key * 4 + (this.hideAutoRetaliate ? 1 : 0);'),

    # ---- THE API AND THE CLIENT.
    (BASE, 'a new hidden set that does not repaint the sidebar, so the button stays until a hover',
     '\t\tthis.hiddenComponents = next;\n\t\tif (this.ctx != null) {\n\t\t\t// The combat tab is on the sidebar, which the client only repaints when told.\n\t\t\tthis.ctx.requestSidebarRedraw();\n\t\t}',
     '\t\tthis.hiddenComponents = next;'),
    (BASE, 'the hidden set kept when the plugin stops, so it returns before the plugin has looked',
     '\t\tthis.clearHiddenComponents(); // Attack Styles: the combat tab\'s buttons come back\n',
     ''),
    (CONTEXT, 'getTabInterfaceId answering for the selected tab, not the one asked',
     '\t\treturn tabs == null || tab < 0 || tab >= tabs.length ? -1 : tabs[tab];',
     '\t\treturn tabs == null || tab < 0 || tab >= tabs.length ? -1 : tabs[this.client.selectedTab < 0 ? 0 : this.client.selectedTab];'),
    (CLIENT, 'a hidden button still drawn',
     '\t\t\tif (this.plugins != null && this.plugins.isComponentHidden(var14.id)) {\n\t\t\t\tcontinue; // Attack Styles: a style button a plugin has taken off the tab\n\t\t\t}\n',
     ''),
    (CLIENT, 'a hidden button still on the menu, so a click lands on the gap',
     '\t\t\tif (this.plugins != null && this.plugins.isComponentHidden(var13.id)) {\n\t\t\t\tcontinue; // Attack Styles: nor can a hidden button be hovered or clicked\n\t\t\t}\n',
     ''),

    # ---- THE TABLE.
    (TABLE, 'the whip\'s Lash typed in as Aggressive and not regenerated',
     '\t\t{ 0, 3, 2 }, // combat_whip',
     '\t\t{ 0, 1, 2 }, // combat_whip'),

    # ---- THE GENERATOR.
    (GENERATOR, 'only the first skill each style advances read, so Controlled trains Attack alone',
     "        if m and current:\n            for s in current:",
     "        if m and current and not any(trains.get(s) for s in current):\n            for s in current:"),
    (GENERATOR, 'a button\'s parts found by its top-left corner instead of its centre',
     '        cx, cy = x + w // 2, y + h // 2',
     '        cx, cy = x, y'),
    (GENERATOR, 'the magic styles named by the constants\' own words, "Normal" and "Defensive"',
     "    'style_magic_normal': 'Casting',\n    'style_magic_defensive': 'Defensive casting',\n",
     ''),
    (GENERATOR, 'the chinchompa\'s tab inside the thrown case missed, so it is no combat tab',
     "            rest = stripped           # inside a case's own block, the chinchompa's branch",
     "            continue"),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isdir(CONTENT):
        print('mutate_attackstyles: no content repo at %s - the generator mutations need it' % CONTENT)
        return 2
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    _work, inside = workspace('attackstyles')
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
