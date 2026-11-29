#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_skillingtest.py - Woodcutting, Fishing, Mining, Cooking.

Breaks the four skilling plugins one plausible way at a time and checks run_skillingtest notices -
and notices by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below leaves a plugin that runs and draws a box full of
believable numbers: a rate measured from the last log instead of the first, a reset a tick late, a
scorpion counted as a fish, a pie that fills anticlockwise, the deliberately burnt meat counted as
burnt. Nobody playing can tell, so it is checked here, plugin by plugin.

    python3 tools/clienttests/mutate_skilling.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN. Mutations go into a throwaway copy of the repository - see
# mutate_guard.workspace - and its check() is the standalone pass that every pattern below still
# matches its source exactly once.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
BUILTIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
SESSION = os.path.join(BUILTIN, 'SkillingSession.java')
TIMERS = os.path.join(BUILTIN, 'RespawnTimers.java')
BOX = os.path.join(BUILTIN, 'SkillingBox.java')
DATA = os.path.join(BUILTIN, 'SkillingData.java')
WOOD = os.path.join(BUILTIN, 'WoodcuttingPlugin.java')
FISH = os.path.join(BUILTIN, 'FishingPlugin.java')
MINE = os.path.join(BUILTIN, 'MiningPlugin.java')
COOK = os.path.join(BUILTIN, 'CookingPlugin.java')
CONTEXT = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/PluginContext.java')
MANAGER = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/PluginManager.java')
GENERATOR = os.path.join(ROOT, 'tools/skilling/make_skilling.py')
RUNNER = os.path.join(HERE, 'run_skillingtest.py')

# The copy has no content beside it, so the runner is told where the real one is.
CONTENT = os.environ.get('DP_CONTENT') or os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

MUTS = [
    # ---- THE SESSION (all four).
    (SESSION, 'the rate measured from the last item, not the first',
     '\t\tif (this.start < 0L) {\n\t\t\tthis.start = now;',
     '\t\tif (true) {\n\t\t\tthis.start = now;'),
    (SESSION, 'the rate measured to the last item rather than to now',
     '\t\treturn perHour(this.count, now - this.start);',
     '\t\treturn perHour(this.count, this.last - this.start);'),
    (SESSION, 'a rate read off the first instant, divided by next to nothing',
     '\t\tif (count <= 0 || elapsedMs < 1000L) {',
     '\t\tif (count <= 0 || elapsedMs <= 0L) {'),
    (SESSION, 'the grace a millisecond short',
     '\t\treturn animatingNow || now - this.animated <= GRACE_MS;',
     '\t\treturn animatingNow || now - this.animated < GRACE_MS;'),
    (SESSION, 'the reset a tick late, kept at exactly five minutes',
     '\t\tif (now - this.last < timeoutMinutes * MINUTE_MS) {',
     '\t\tif (now - this.last <= timeoutMinutes * MINUTE_MS) {'),
    (SESSION, 'a reset of 0 clearing the box at once',
     '\t\tif (!this.active() || timeoutMinutes <= 0) {',
     '\t\tif (!this.active()) {'),
    (SESSION, 'a burn counted as cooked',
     '\t\tthis.touch(now);\n\t\tthis.burnt++;',
     '\t\tthis.touch(now);\n\t\tthis.count++;'),
    (SESSION, 'a reset that remembers the last swing',
     '\t\tthis.burnt = 0;\n\t\tthis.animated = Long.MIN_VALUE / 2;',
     '\t\tthis.burnt = 0;'),
    (SESSION, 'the burnt share truncated, not rounded',
     '\t\tlong tenths = (burnt * 1000L + total / 2) / total;',
     '\t\tlong tenths = burnt * 1000L / total;'),
    (SESSION, 'the burnt share always with a decimal, 25.0%',
     '\t\treturn tenth == 0 ? Long.toString(whole) : whole + "." + tenth;',
     '\t\treturn whole + "." + tenth;'),
    (SESSION, 'colour tags left in a line',
     "\t\t\tif (c == '@' && i + 4 < message.length() && message.charAt(i + 4) == '@') {",
     '\t\t\tif (false) {'),

    # ---- THE RESPAWN TIMERS (Woodcutting and Mining).
    (TIMERS, 'any empty rock taken as this rock running out',
     '\t\t\tif (index >= 0 && this.depleted[index] == e.getValue().id) {',
     '\t\t\tif (index >= 0) {'),
    (TIMERS, 'a rock already empty when first seen given a timer',
     '\t\t\tif (was == null) {\n\t\t\t\tcontinue;\n\t\t\t}',
     '\t\t\tif (was == null) {\n\t\t\t\twas = this.live[this.live.length - 1];\n\t\t\t}'),
    (TIMERS, 'a timer dropped the moment its rock leaves the scene',
     '\t\t\t} else if (!emptyNow.containsKey(e.getKey()) && scene.contains(t.x, t.z, t.level)) {',
     '\t\t\t} else if (!emptyNow.containsKey(e.getKey())) {'),
    (TIMERS, 'a timer out of sight dropped at its time, not a minute after',
     '\t\t\t} else if (now - t.start > t.duration + STALE_MS) {',
     '\t\t\t} else if (now - t.start > t.duration) {'),
    (TIMERS, 'respawn ticks read as seconds',
     'this.respawnTicks[index] * TICK_MS',
     'this.respawnTicks[index] * 1000L'),
    (TIMERS, 'the pie running past full and below empty',
     '\t\t\treturn p < 0.0 ? 0.0 : p > 1.0 ? 1.0 : p;',
     '\t\t\treturn p;'),
    (TIMERS, 'the ids handed to findLocs unsorted',
     '\t\tjava.util.Arrays.sort(all);\n',
     ''),

    # ---- THE BOX AND THE PIE.
    (BOX, '"NOT Woodcutting" with a capital, unlike RuneLite',
     '\t\treturn skilling ? skill : "NOT " + skill.toLowerCase();',
     '\t\treturn skilling ? skill : "NOT " + skill;'),
    (BOX, 'the pie filling anticlockwise',
     '\t\tdouble angle = Math.atan2(dx, -dy);',
     '\t\tdouble angle = Math.atan2(-dx, -dy);'),
    (BOX, 'the ring only round the filled part',
     '\t\t\t\tif (dx <= radius && d2 <= r2 && d2 > inner2) {',
     '\t\t\t\tif (dx <= radius && d2 <= r2 && d2 > inner2 && inside(dx, dy, sweep)) {'),
    (BOX, 'a countdown that says 0:00 while there is still a part second to wait',
     '\t\tlong seconds = Math.max(0L, (ms + 999L) / 1000L);',
     '\t\tlong seconds = Math.max(0L, ms / 1000L);'),

    # ---- THE API.
    (CONTEXT, 'the animation read off the wrong field',
     '\t\treturn self == null ? -1 : self.field1171;',
     '\t\treturn self == null ? -1 : self.field1174;'),
    (MANAGER, 'Mining left out of the plugin list',
     '\t\t"jagex2.client.plugin.builtin.MiningPlugin",\n',
     ''),

    # ---- THE TABLE.
    (DATA, 'a product dropped from the generated table',
     '\t\t"You get some yew logs.",\n',
     ''),
    (GENERATOR, 'the generator giving a plain tree a timer it cannot know',
     "        if respawn <= 0:\n            # A normal tree's",
     "        if respawn < 0:\n            # A normal tree's"),

    # ---- WOODCUTTING.
    (WOOD, 'woodcutting: anything starting "You get some" is a log',
     '\t\treturn SkillingSession.contains(SkillingData.LOGS_MESSAGES, message);',
     '\t\treturn message.startsWith("You get some ");'),
    (WOOD, 'woodcutting: public chat counted',
     '\t\tif (event.type != 0) {\n\t\t\t// A game message only',
     '\t\tif (false) {\n\t\t\t// A game message only'),
    (WOOD, 'woodcutting: a rate from a single log',
     '\t\tif (session.count() > 2) {\n\t\t\trows.add(new String[] { "Logs/hr:"',
     '\t\tif (session.count() > 0) {\n\t\t\trows.add(new String[] { "Logs/hr:"'),
    (WOOD, 'woodcutting: the swing never remembered between ticks',
     '\t\t\tthis.session.sawAnimation(now);\n',
     ''),
    (WOOD, 'woodcutting: the swing playing now ignored by the box',
     '\t\tboolean chopping = this.session.isSkilling(now,\n\t\t\tSkillingSession.contains(',
     '\t\tboolean chopping = this.session.isSkilling(now, false &&\n\t\t\tSkillingSession.contains('),
    (WOOD, 'woodcutting: always green',
     '\t\t\tchopping ? SkillingBox.GREEN : SkillingBox.RED,',
     '\t\t\tSkillingBox.GREEN,'),
    (WOOD, 'woodcutting: the nest notified with the setting off',
     '\t\t} else if (line.equals(NEST_MESSAGE) && this.showNestNotification) {',
     '\t\t} else if (line.equals(NEST_MESSAGE)) {'),
    (WOOD, 'woodcutting: the state setting ignored',
     '\t\t\tthis.showWoodcuttingState ? SkillingBox.title("Woodcutting", chopping) : null,',
     '\t\t\tSkillingBox.title("Woodcutting", chopping),'),
    (WOOD, 'woodcutting: the stats setting ignored',
     '\t\t\trows(this.session, now, this.showWoodcuttingStats));',
     '\t\t\trows(this.session, now, true));'),
    (WOOD, 'woodcutting: the reset fixed at five minutes whatever the setting',
     '\t\tthis.session.expire(now, this.statTimeout);',
     '\t\tthis.session.expire(now, 5);'),
    (WOOD, 'woodcutting: logging out keeps the session',
     '\t\tif (!event.isLoggedIn()) {\n\t\t\tthis.session.reset();\n\t\t\tthis.timers.clear();\n\t\t}',
     '\t\tif (!event.isLoggedIn()) {\n\t\t\tthis.timers.clear();\n\t\t}'),

    # ---- FISHING.
    (FISH, 'fishing: the scorpion and the hurdle counted as fish',
     '\t\treturn !SkillingSession.contains(NOT_FISH, message);',
     '\t\treturn true;'),
    (FISH, 'fishing: "You catch an oyster shell" missed',
     '\t\tif (!message.startsWith("You catch a ") && !message.startsWith("You catch an ")',
     '\t\tif (!message.startsWith("You catch a ")'),
    (FISH, 'fishing: "You catch some shrimps" missed',
     '\n\t\t\t\t&& !message.startsWith("You catch some ")) {',
     ') {'),
    (FISH, 'fishing: every spot taken for the first kind',
     '\t\t\t\treturn SkillingData.SPOT_KIND[i];',
     '\t\t\t\treturn SkillingData.SPOT_KIND[0];'),
    (FISH, 'fishing: only-current still filtering after you stop',
     '\t\treturn !onlyCurrent || !fishing || currentKind < 0 || kind == currentKind;',
     '\t\treturn !onlyCurrent || currentKind < 0 || kind == currentKind;'),
    (FISH, 'fishing: any npc clicked becomes the current spot',
     '\t\t\tif (kind >= 0) {\n\t\t\t\tthis.currentKind = kind;',
     '\t\t\tif (true) {\n\t\t\t\tthis.currentKind = kind;'),
    (FISH, 'fishing: the box drawn with session stats off',
     '\t\tif (!this.ctx.isLoggedIn() || !this.session.active() || !this.showFishingStats) {',
     '\t\tif (!this.ctx.isLoggedIn() || !this.session.active()) {'),
    (FISH, 'fishing: the rate held back until a fourth fish',
     '\t\tif (session.count() > 2) {\n\t\t\trows.add(new String[] { "Fish/hr:"',
     '\t\tif (session.count() > 3) {\n\t\t\trows.add(new String[] { "Fish/hr:"'),
    (FISH, 'fishing: logging out keeps the current spot',
     '\t\tif (!event.isLoggedIn()) {\n\t\t\tthis.session.reset();\n\t\t\tthis.currentKind = -1;',
     '\t\tif (!event.isLoggedIn()) {\n\t\t\tthis.session.reset();'),
    (FISH, 'fishing: the cast playing now ignored',
     '\t\treturn this.session.isSkilling(now,\n\t\t\tSkillingSession.contains(SkillingData.FISHING_ANIMS, this.ctx.getPlayerAnimation()));',
     '\t\treturn this.session.isSkilling(now, false);'),
    (FISH, 'fishing: always green',
     '\t\t\tfishing ? SkillingBox.GREEN : SkillingBox.RED, rows(this.session, now));',
     '\t\t\tSkillingBox.GREEN, rows(this.session, now));'),

    # ---- MINING.
    (MINE, 'mining: anything starting "You manage to mine some" is ore',
     '\t\treturn SkillingSession.contains(SkillingData.ORE_MESSAGES, message)',
     '\t\treturn message.startsWith("You manage to mine some ")'),
    (MINE, 'mining: a gem found while mining counted as a rock',
     '\t\t\t|| (message.startsWith(GEM_ROCK_PREFIX) && message.endsWith("!"));',
     '\t\t\t|| message.endsWith("!");'),
    (MINE, 'mining: a tagged line not stripped',
     '\t\tif (isOre(SkillingSession.plain(event.message))) {',
     '\t\tif (isOre(event.message)) {'),
    (MINE, 'mining: the essence carried at login counted as mined',
     '\t\tif (before < 0 || !mining || now <= before) {',
     '\t\tif (!mining || now <= before) {'),
    (MINE, 'mining: essence counted whether mining or not',
     '\t\tif (before < 0 || !mining || now <= before) {',
     '\t\tif (before < 0 || now <= before) {'),
    (MINE, 'mining: pure essence not counted',
     '\t\tfor (int i = 0; i < SkillingData.ESSENCE.length; i++) {',
     '\t\tfor (int i = 0; i < 1; i++) {'),
    (MINE, 'mining: the essence count never remembered',
     '\t\tthis.essence = carried;\n',
     ''),
    (MINE, 'mining: logging out keeps the essence count',
     '\t\t\tthis.timers.clear();\n\t\t\tthis.essence = -1;\n\t\t}',
     '\t\t\tthis.timers.clear();\n\t\t}'),
    (MINE, 'mining: always green',
     '\t\t\tmining ? SkillingBox.GREEN : SkillingBox.RED,',
     '\t\t\tSkillingBox.GREEN,'),
    (MINE, 'mining: the state setting ignored',
     '\t\t\tthis.showMiningState ? SkillingBox.title("Mining", mining) : null,',
     '\t\t\tSkillingBox.title("Mining", mining),'),
    (MINE, 'mining: the stats setting ignored',
     '\t\t\trows(this.session, now, this.showMiningStats));',
     '\t\t\trows(this.session, now, true));'),
    (MINE, 'mining: the rate held back until a fourth ore',
     '\t\tif (session.count() > 2) {\n\t\t\trows.add(new String[] { "Mined/hr:"',
     '\t\tif (session.count() > 3) {\n\t\t\trows.add(new String[] { "Mined/hr:"'),

    # ---- COOKING.
    (COOK, 'cooking: anything with "burn" in it is burnt, the deliberate one too',
     '\t\tif (SkillingSession.contains(SkillingData.COOKED_MESSAGES, message)) {\n\t\t\treturn COOKED;\n\t\t}\n',
     '\t\tif (message.indexOf(" burn") >= 0) {\n\t\t\treturn BURNT;\n\t\t}\n'
     '\t\tif (SkillingSession.contains(SkillingData.COOKED_MESSAGES, message)) {\n\t\t\treturn COOKED;\n\t\t}\n'),
    (COOK, "cooking: a row's own burn line missed",
     '\t\tif (SkillingSession.contains(SkillingData.BURNT_MESSAGES, message) || message.startsWith(BURNT_PREFIX)) {',
     '\t\tif (message.startsWith(BURNT_PREFIX)) {'),
    (COOK, 'cooking: Bake Pie missed',
     '\tstatic final String[] COOKED_PREFIXES = { "You successfully cook ", "You successfully bake " };',
     '\tstatic final String[] COOKED_PREFIXES = { "You successfully cook " };'),
    (COOK, 'cooking: a burn recorded as cooked',
     '\t\t} else if (result == BURNT) {\n\t\t\tthis.session.recordBurnt(now);',
     '\t\t} else if (result == BURNT) {\n\t\t\tthis.session.record(now);'),
    (COOK, 'cooking: the burnt share upside down',
     'SkillingSession.burntPercent(cooked, burnt)',
     'SkillingSession.burntPercent(burnt, cooked)'),
    (COOK, 'cooking: the rate replaced by the count',
     '" (" + session.perHour(now) + "/hr)"',
     '" (" + session.count() + "/hr)"'),
    (COOK, 'cooking: always green',
     '\t\t\t\tcooking ? SkillingBox.GREEN : SkillingBox.RED, rows(this.session, now)) + 4;',
     '\t\t\t\tSkillingBox.GREEN, rows(this.session, now)) + 4;'),
    (COOK, 'cooking: wine fermenting for twenty seconds, not twenty ticks',
     '\tstatic final long FERMENT_MS = 20 * 600L;',
     '\tstatic final long FERMENT_MS = 20 * 1000L;'),
    (COOK, 'cooking: a second jug not restarting the timer',
     '\t\t} else if (line.equals(WINE_MESSAGE)) {',
     '\t\t} else if (line.equals(WINE_MESSAGE) && this.fermentDone == 0L) {'),
    (COOK, 'cooking: the timer shown with the setting off',
     '\t\tif (on && done != 0L && now < done) {',
     '\t\tif (done != 0L && now < done) {'),
    (COOK, 'cooking: logging out leaves the wine timer running',
     '\t\t\tthis.session.reset();\n\t\t\tthis.fermentDone = 0L;\n\t\t}\n\t}\n\n\tprivate void draw',
     '\t\t\tthis.session.reset();\n\t\t}\n\t}\n\n\tprivate void draw'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    _work, inside = workspace('skilling')
    env = dict(os.environ)
    env['DP_CONTENT'] = CONTENT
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
