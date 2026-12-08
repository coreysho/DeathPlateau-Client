#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_pluginsbtest.py.

Breaks batch B's five plugins - Virtual Levels, XP Globes, Prayer, Rune Pouch and Inventory Viewer -
one plausible way at a time, and checks run_pluginsbtest notices, by NAMING a check, not by
crashing.

WHY THIS NEEDS A SUITE. Every one of these still shows a tidy number or a tidy ring: a virtual
level one off, a quest journal that suddenly reads 105, a hover that stops at 99, a globe for a
potion's boost, a ring running anticlockwise, a prayer estimate on Old School's drain rates or the
wrong varp, a dose ring that says "drink" when a dose would be wasted, runes read from the wrong
inventory, a viewer panel whose key also types into the chat.

    python3 tools/clienttests/mutate_pluginsb.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
VIRTUAL = os.path.join(BUILTIN, 'VirtualLevelsPlugin.java')
GLOBES = os.path.join(BUILTIN, 'XpGlobesPlugin.java')
PRAYER = os.path.join(BUILTIN, 'PrayerPlugin.java')
POUCH = os.path.join(BUILTIN, 'RunePouchPlugin.java')
VIEWER = os.path.join(BUILTIN, 'InventoryViewerPlugin.java')
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client/Client.java')
MANAGER = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/PluginManager.java')
GRAPHICS = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/OverlayGraphics.java')
SPRITE = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/Sprite.java')
RUNNER = os.path.join(HERE, 'run_pluginsbtest.py')
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    # ---- VIRTUAL LEVELS: the tab's three numbers, and only on the tab.
    (VIRTUAL, "the hover's top left at 99, so it stops saying when the next level is",
     '\t\tif (what == SKILL_TAB_MAX_LEVEL) {\n\t\t\treturn MAX_VIRTUAL_LEVEL;',
     '\t\tif (what == SKILL_TAB_MAX_LEVEL) {\n\t\t\treturn value;'),
    (VIRTUAL, "the virtual level shown even below the server's",
     '\t\treturn virtual > base ? virtual : base;',
     '\t\treturn virtual;'),
    (VIRTUAL, 'the spare "-unused-" skill slots counted as skills',
     "\t\treturn name != null && name.length() > 0 && name.charAt(0) != '-';",
     '\t\treturn name != null;'),
    (VIRTUAL, 'Virtual total level ignored',
     '\t\tif (what == SKILL_TAB_TOTAL && this.virtualTotalLevel) {',
     '\t\tif (what == SKILL_TAB_TOTAL) {'),
    (VIRTUAL, 'a gain inside the same virtual level announced as a new one',
     '\t\tif (event.gained <= 0 || was == 0 || now <= was || now <= MAX_REAL_LEVEL) {',
     '\t\tif (event.gained <= 0 || was == 0 || now <= MAX_REAL_LEVEL) {'),
    (VIRTUAL, 'Virtual level-up messages ignored',
     '\t\tif (this.virtualLevelUpMessages) {',
     '\t\tif (true) {'),
    (VIRTUAL, 'a level reached one experience point late',
     '\t\t\tif (experience < levelXp[next]) {',
     '\t\t\tif (experience <= levelXp[next]) {'),
    (CLIENT, 'every interface reading a base level fooled, not only the skills tab',
     '\t\treturn this.plugins != null && this.plugins.hasSkillTabHook() && this.onSkillTab(com);',
     '\t\treturn this.plugins != null && this.plugins.hasSkillTabHook();'),
    (CLIENT, "op 6's next level from the real level, so the hover says 100 for a 105",
     '\t\tint level = this.shownBaseLevel(skill, com);',
     '\t\tint level = this.skillBaseLevel[skill];'),
    (CLIENT, "the formula past 99 in whole sevenths",
     '\t\t\tpoints += (long) Math.floor(i + 300.0 * Math.pow(2.0, i / 7.0));',
     '\t\t\tpoints += (long) Math.floor(i + 300.0 * Math.pow(2.0, i / 7));'),
    (CLIENT, "every below-99 gate raised to 126, a quest's as well as the tab's",
     '\t\tif (ops == null || ops.length < 3 || ops[0] != 2 || ops[2] != 0 || !this.skillTabHooked(com)) {',
     '\t\tif (ops == null || ops.length < 3 || ops[0] != 2 || ops[2] != 0) {'),
    (MANAGER, "the plugins' answer thrown away",
     '\t\t\t\tvalue = entry.plugin.askSkillTabValue(what, skill, value);',
     '\t\t\t\tentry.plugin.askSkillTabValue(what, skill, value);'),

    # ---- XP GLOBES.
    (GLOBES, "a boost (no experience) draws a globe",
     '\t\tif (cached != null && cached.currentXp >= currentXp) {',
     '\t\tif (cached != null && cached.currentXp > currentXp) {'),
    (GLOBES, 'globes in the order they came, not skill order',
     '\t\twhile (at < this.globes.size() && this.globes.get(at).skill < globe.skill) {',
     '\t\twhile (at < this.globes.size()) {'),
    (GLOBES, 'the newest globe dropped for a sixth instead of the oldest',
     '\t\t\t\tif (this.globes.get(i).time < oldest.time) {',
     '\t\t\t\tif (this.globes.get(i).time > oldest.time) {'),
    (GLOBES, 'Hide maxed skills ignored',
     '\t\t\tif (this.hideMaxed) {\n\t\t\t\treturn;\n\t\t\t}\n',
     ''),
    (GLOBES, 'the progress ring runs anticlockwise',
     '\t\tdouble sweep = -(3.6 * progress(startXp, globe.currentXp, goalXp));',
     '\t\tdouble sweep = 3.6 * progress(startXp, globe.currentXp, goalXp);'),
    (GLOBES, 'a globe kept for a tenth of its duration',
     '\t\tlong expire = now - Math.max(0, this.xpOrbDuration) * 1000L;',
     '\t\tlong expire = now - Math.max(0, this.xpOrbDuration) * 10000L;'),
    (GRAPHICS, "an arc's angles measured with screen y running up",
     '\t\t\t\t\tdouble angle = Math.toDegrees(Math.atan2(-dy, dx));',
     '\t\t\t\t\tdouble angle = Math.toDegrees(Math.atan2(dy, dx));'),

    # ---- PRAYER.
    (PRAYER, "Piety drained at a made-up rate rather than prayers.enum's 24",
     '\t\tnew Prayer("Piety", 1216, 24,',
     '\t\tnew Prayer("Piety", 1216, 20,'),
    (PRAYER, 'Sharp Eye read off the next varp',
     '\t\tnew Prayer("Sharp Eye", 1209,',
     '\t\tnew Prayer("Sharp Eye", 1210,'),
    (PRAYER, 'the prayer bonus counted once, not twice, in the resistance',
     '\t\tint resistance = Math.max(1, 2 * bonus + 60);',
     '\t\tint resistance = Math.max(1, bonus + 60);'),
    (PRAYER, 'the dose ring on when a dose would waste points',
     '\t\tif (missing <= 0 || missing < this.restoreAmount) {',
     '\t\tif (missing <= 0) {'),
    (PRAYER, "a dose's 25% of the level left out",
     '\t\t\t\tbest = Math.max(best, steps[at + 2] + prayerLevel * steps[at + 3] / 100);',
     '\t\t\t\tbest = Math.max(best, steps[at + 2]);'),
    (PRAYER, 'the worn bonus read from the strength column',
     '\t\t\t\ttotal += bonuses[ItemStats.PRAYER];',
     '\t\t\t\ttotal += bonuses[ItemStats.STRENGTH];'),
    (PRAYER, 'overheads boxed without the Overhead indicator',
     '\t\t\tboolean wanted = this.isActive(prayer) && (!prayer.overhead || this.prayerIndicatorOverheads);',
     '\t\t\tboolean wanted = this.isActive(prayer);'),
    (PRAYER, "the orb's words left behind when the plugin stops",
     '\t\tthis.ctx.setStatusOrbText(PluginContext.ORB_PRAYER, null);\n\t\tthis.ctx.setStatusOrbMarker(PluginContext.ORB_PRAYER, -1, 0, 0);\n\t}',
     '\t\tthis.ctx.setStatusOrbMarker(PluginContext.ORB_PRAYER, -1, 0, 0);\n\t}'),
    (PRAYER, 'the orb shows 9:59 style past ten minutes, too wide for it',
     '\t\tif (forOrb && (hours > 0 || minutes > 9)) {',
     '\t\tif (forOrb && hours > 0) {'),
    (PRAYER, 'Hide bar while out-of-combat ignored',
     '\t\treturn !(this.hideIfOutOfCombat && !this.ctx.isInCombat(this.ctx.getLocalEntity()));',
     '\t\treturn true;'),
    (PRAYER, 'the flick helper on the orb whatever the location says',
     '\t\t\t&& (where.equals(this.prayerFlickLocation) || FLICK_BOTH.equals(this.prayerFlickLocation));',
     '\t\t\t&& !FLICK_NONE.equals(this.prayerFlickLocation);'),

    # ---- RUNE POUCH.
    (POUCH, 'the runes read from the mirror\'s parent, not rune_pouch_mirror:runes',
     '\tstatic final int POUCH_MIRROR = 19964;',
     '\tstatic final int POUCH_MIRROR = 19963;'),
    (POUCH, 'an empty pouch slot kept as a rune',
     '\t\t\tif (ids[i] >= 0 && counts[i] > 0) {',
     '\t\t\tif (counts[i] >= 0) {'),
    (POUCH, 'four kinds drawn as a list rather than the grid',
     '\t\tif (runes.size() < 4) {',
     '\t\tif (runes.size() <= 4) {'),
    (POUCH, 'every bar green',
     '\t\treturn amount < 1000 ? 0xFF0000 : 0x00FF00;',
     '\t\treturn 0x00FF00;'),
    (POUCH, 'Mouse hover mode still draws on the item',
     '\t\treturn !MODE_MOUSE_HOVER.equals(this.runePouchOverlayMode);',
     '\t\treturn true;'),
    (POUCH, 'a thousand written out rather than "1K"',
     '\t\treturn amount < 1000 ? String.valueOf(amount) : amount / 1000 + "K";',
     '\t\treturn amount <= 1000 ? String.valueOf(amount) : amount / 1000 + "K";'),
    (SPRITE, "the trimmed icon a pixel narrow",
     '\t\t\t\t\tright = Math.max(right, x);',
     '\t\t\t\t\tright = Math.max(right, x - 1);'),

    # ---- INVENTORY VIEWER.
    (VIEWER, 'the toggle key also typed into the chat',
     '\t\t\tthis.hidden = !this.hidden;\n\t\t\tevent.consume();',
     '\t\t\tthis.hidden = !this.hidden;'),
    (VIEWER, 'Hidden on inventory tab only hides for the bank',
     '\t\tif (this.hideIfInventoryActive && (this.ctx.getSelectedTab() == INVENTORY_TAB || this.ctx.isBankOpen())) {',
     '\t\tif (this.hideIfInventoryActive && this.ctx.isBankOpen()) {'),
    (VIEWER, 'Hidden by default ignored',
     '\t\tthis.hidden = this.hiddenDefault;',
     '\t\tthis.hidden = false;'),
    (VIEWER, 'the panel at the top instead of the bottom right',
     '\t\tint top = g.height() - height - MARGIN;',
     '\t\tint top = MARGIN;'),
]

def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    _work, inside = workspace('pluginsb')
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
