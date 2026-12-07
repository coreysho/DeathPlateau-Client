#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_npctest.py.

The client-driven half of Npc indicators: the marks, the menu colour, the Tag row and the
appearance notice. The pure rules are mutated by mutate_actortest.py, which is where they are
tested.

Each entry breaks one thing and reports WHICH check caught it. The anchor must be UNIQUE in its
file - a mutation that lands in a comment is a green tick that means nothing.

    python3 tools/clienttests/mutate_npctest.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN. Mutations go into a throwaway copy of the repository, so
# the tree stays clean and committable for the whole run and a kill at the worst moment leaves a
# broken file in a temp directory nobody builds from. It is a snapshot too: an edit to the tree
# mid-run cannot reach the run. mutate_guard.workspace has the reasoning, and its check() is the
# standalone pass that every pattern still matches its source exactly once.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
PLUGIN = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin/NpcIndicatorsPlugin.java')
TILES = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin/TileIndicatorsPlugin.java')
MANAGER = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/PluginManager.java')
CONTEXT = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/PluginContext.java')
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client/Client.java')
RUNNER = os.path.join(HERE, 'run_npctest.py')

MUTS = [
    # ---- THE MARKS, and each switch actually reaching them.
    (PLUGIN, 'the tile outlined whether the player asked for it or not',
     '\t\tif (this.tile) {',
     '\t\tif (true) {'),
    (PLUGIN, 'the tile never outlined, so the switch does nothing',
     '\t\tif (this.tile) {',
     '\t\tif (false) {'),
    (PLUGIN, 'the tag drawn whether the player asked for it or not',
     '\t\tif (this.tag) {',
     '\t\tif (true) {'),
    (PLUGIN, 'the tag never drawn',
     '\t\tif (this.tag) {',
     '\t\tif (false) {'),
    (PLUGIN, 'the early return gone, so an unmarked scene is still walked and drawn',
     'if (!this.ctx.isLoggedIn() || (!this.tile && !this.tag)) {',
     'if (!this.ctx.isLoggedIn()) {'),
    (PLUGIN, 'the combat level on every tag whether asked for or not',
     '\t\tString text = label(npc, this.level);',
     '\t\tString text = label(npc, true);'),
    (PLUGIN, 'the colour left hardcoded, so the swatch does nothing',
     '\t\tint fallback = PluginConfig.parseColour(this.colour);\n\t\tint cap',
     '\t\tint fallback = 0x00FF00;\n\t\tint cap'),
    (PLUGIN, "a term's own colour ignored on the marks, so the whole feature is decoration",
     '\t\t\tint colour = termColour(npc.name, this.names, fallback);',
     '\t\t\tint colour = fallback;'),
    (PLUGIN, 'the text outline drawn whether the player asked for it or not',
     '\t\tif (this.textOutline) {',
     '\t\tif (true) {'),
    (PLUGIN, 'the text outline never drawn',
     '\t\tif (this.textOutline) {',
     '\t\tif (false) {'),

    # ---- THE TILES A BIG NPC STANDS ON.
    (PLUGIN, 'every tile outlined whatever the style says, so the drop-down does nothing',
     '\t\t\tint span = everyTile ? npc.size : 1;',
     '\t\t\tint span = npc.size;'),
    (PLUGIN, 'only the anchor tile ever outlined, so a 3x3 boss reads as a mis-aimed marker',
     '\t\t\tint span = everyTile ? npc.size : 1;',
     '\t\t\tint span = 1;'),

    # ---- THE BORDER, drawn as rings pulled toward the tile's centre.
    (PLUGIN, 'the border width ignored, so the setting does nothing',
     '\t\tint width = borderFor(this.borderWidth);',
     '\t\tint width = 1;'),
    (TILES, 'only one ring ever drawn, so a thick border is a thin one',
     'for (int ring = 0; ring < (width < 1 ? 1 : width); ring++) {',
     'for (int ring = 0; ring < 1; ring++) {'),
    (TILES, 'a zero width drawing no ring at all',
     'for (int ring = 0; ring < (width < 1 ? 1 : width); ring++) {',
     'for (int ring = 0; ring < width; ring++) {'),
    (TILES, 'the rings all drawn on top of each other, so thickness adds nothing',
     '''				line(g, toward(xs[i], midX, ring), toward(ys[i], midY, ring),
					toward(xs[next], midX, ring), toward(ys[next], midY, ring), colour);''',
     '\t\t\t\tline(g, xs[i], ys[i], xs[next], ys[next], colour);'),
    (TILES, 'the rings pushed outward, so a thick border leaves the tile it marks',
     '\t\tint step = from < centre ? by : -by;',
     '\t\tint step = from < centre ? -by : by;'),
    (TILES, 'the inset unclamped, so on a distant tile the corners cross the centre',
     '\t\treturn (step > 0) == (moved > centre) ? centre : moved;',
     '\t\treturn moved;'),
    (TILES, 'the first ring inset as well, so a one-pixel border is drawn shrunk',
     '\t\tif (from == centre || by <= 0) {',
     '\t\tif (from == centre) {'),

    # ---- THE CAP.
    (PLUGIN, 'the cap read from the constant rather than the setting',
     '\t\tint cap = maxDrawnFor(this.maxDrawn);',
     '\t\tint cap = DEFAULT_MAX_DRAWN;'),
    (PLUGIN, 'the cap removed, so a one-letter term costs a frame',
     'for (int i = 0; i < npcs.size() && drawn < cap; i++) {',
     'for (int i = 0; i < npcs.size(); i++) {'),
    (PLUGIN, 'the cap counting every npc rather than the marked ones, so it cuts in far too early',
     '''			int colour = termColour(npc.name, this.names, fallback);
			drawn++;''',
     '\t\t\tint colour = termColour(npc.name, this.names, fallback);'),

    # ---- THE MENU COLOUR. Level 6, and only the colour.
    (PLUGIN, 'menu rows coloured whether the player asked for it or not',
     '''		if (!this.menuColour) {
			return;
		}
''',
     ''),
    (PLUGIN, 'menu rows never coloured, so the switch does nothing',
     '\t\tif (!this.menuColour) {',
     '\t\tif (true) {'),
    (PLUGIN, 'the kind tag not checked, so a term colours rows about items and scenery too',
     '''		if (at < 0 || !"yel".equals(MenuSwaps.parseKind(option, at))) {
			return "";
		}''',
     '''		if (at < 0) {
			return "";
		}'''),
    (PLUGIN, 'the wrong kind tag, so no npc row is ever found',
     '\t\tif (at < 0 || !"yel".equals(MenuSwaps.parseKind(option, at))) {',
     '\t\tif (at < 0 || !"cya".equals(MenuSwaps.parseKind(option, at))) {'),
    (PLUGIN, 'every npc row coloured rather than the marked ones',
     '\t\t\tif (colour == 0) {\n\t\t\t\tcontinue;\n\t\t\t}\n\t\t\tthis.ctx.setMenuColour(i, colour);',
     '\t\t\tthis.ctx.setMenuColour(i, colour == 0 ? fallback : colour);'),
    (PLUGIN, "an unmarked row written with 0, erasing the colour another plugin gave it",
     '\t\t\tif (colour == 0) {\n\t\t\t\tcontinue;\n\t\t\t}\n\t\t\tthis.ctx.setMenuColour(i, colour);',
     '\t\t\tthis.ctx.setMenuColour(i, colour);'),
    (PLUGIN, "a term's own colour ignored in the menu, so the marks and the menu disagree",
     '\t\t\tint colour = termColour(name, this.names, fallback);',
     '\t\t\tint colour = matches(name, this.names) ? fallback : 0;'),
    (PLUGIN, "a single-tagged npc's rows never coloured, so the menu disagrees with the marks",
     '\t\t\tif (colour == 0 && !this.tagged.isEmpty() && this.isTagged(this.ctx.getMenuNpcIndex(i))) {',
     '\t\t\tif (false) {'),
    (PLUGIN, "one single tag colouring every npc row, the tagged goblin's and the other's alike",
     '\t\t\tif (colour == 0 && !this.tagged.isEmpty() && this.isTagged(this.ctx.getMenuNpcIndex(i))) {',
     '\t\t\tif (colour == 0 && !this.tagged.isEmpty()) {'),
    (PLUGIN, 'the menu walk starting at Cancel',
     '\t\tfor (int i = 1; i < event.size; i++) {\n\t\t\tString name = menuNpcName',
     '\t\tfor (int i = 0; i < event.size; i++) {\n\t\t\tString name = menuNpcName'),

    # ---- THE TAG-ALL ROW: every npc of the name, written to the setting.
    (PLUGIN, 'the Tag rows offered over everything, not only npcs',
     '\t\t\tif (!"yel".equals(target.kind)) {\n\t\t\t\tcontinue;\n\t\t\t}\n',
     ''),
    (PLUGIN, 'the Tag rows offered over the wrong kind, so they never appear on an npc',
     '\t\t\tif (!"yel".equals(target.kind)) {',
     '\t\t\tif (!"lre".equals(target.kind)) {'),
    (PLUGIN, 'a Tag-All row per option rather than per name, so Attack and Examine both add one',
     '\t\t\tif (!this.seenBefore(event, i)) {',
     '\t\t\tif (true) {'),
    (PLUGIN, 'the Tag-All row always reading Tag-All, so there is no way to see a name is listed',
     '\t\t\t\tboolean all = hasTerm(this.names, name);',
     '\t\t\t\tboolean all = false;'),
    (PLUGIN, 'the Tag-All label the wrong way round',
     '(all ? UNTAG_ALL : TAG_ALL)',
     '(all ? TAG_ALL : UNTAG_ALL)'),
    (PLUGIN, "RuneLite's words lost: Tag-All reading as the old Tag",
     'static final String TAG_ALL = "Tag-All";',
     'static final String TAG_ALL = "Tag";'),

    # ---- THE TAG ROW: one npc, by its index, in memory.
    (PLUGIN, 'a Tag row per option rather than per npc, so Attack and Examine both add one',
     '\t\t\tif (index >= 0 && !this.seenNpcBefore(event, i)) {',
     '\t\t\tif (index >= 0) {'),
    (PLUGIN, 'a Tag row for a target with no npc behind it, which can tag nothing',
     '\t\t\tif (index >= 0 && !this.seenNpcBefore(event, i)) {',
     '\t\t\tif (!this.seenNpcBefore(event, i)) {'),
    (PLUGIN, 'two goblins under the cursor sharing one Tag row, so the second cannot be tagged',
     '\t\t\tif ("yel".equals(other.kind) && other.npcIndex == target.npcIndex) {',
     '\t\t\tif ("yel".equals(other.kind) && other.name.equalsIgnoreCase(target.name)) {'),
    (PLUGIN, 'the Tag row always reading Tag, so a tagged npc cannot be seen to be one',
     '\t\t\t\tboolean one = this.isTagged(index);',
     '\t\t\t\tboolean one = false;'),
    (PLUGIN, 'the Tag label the wrong way round',
     '(one ? UNTAG : TAG)',
     '(one ? TAG : UNTAG)'),
    (PLUGIN, "Tag above Tag-All the wrong way up, against RuneLite's order",
     '''			if (!this.seenBefore(event, i)) {
				boolean all = hasTerm(this.names, name);
				event.addRow((all ? UNTAG_ALL : TAG_ALL) + " @yel@" + name, new Runnable() {

					public void run() {
						NpcIndicatorsPlugin.this.toggleTag(name);
					}
				});
			}
			// -1 is a target the client could not tie to one npc: it gets Tag-All and no Tag.
			final int index = target.npcIndex;
			if (index >= 0 && !this.seenNpcBefore(event, i)) {
				boolean one = this.isTagged(index);
				event.addRow((one ? UNTAG : TAG) + " @yel@" + name, new Runnable() {

					public void run() {
						NpcIndicatorsPlugin.this.toggleOne(index, name);
					}
				});
			}
''',
     '''			final int index = target.npcIndex;
			if (index >= 0 && !this.seenNpcBefore(event, i)) {
				boolean one = this.isTagged(index);
				event.addRow((one ? UNTAG : TAG) + " @yel@" + name, new Runnable() {

					public void run() {
						NpcIndicatorsPlugin.this.toggleOne(index, name);
					}
				});
			}
			if (!this.seenBefore(event, i)) {
				boolean all = hasTerm(this.names, name);
				event.addRow((all ? UNTAG_ALL : TAG_ALL) + " @yel@" + name, new Runnable() {

					public void run() {
						NpcIndicatorsPlugin.this.toggleTag(name);
					}
				});
			}
'''),
    (PLUGIN, 'the Tag row tagging the name, so one goblin marks them all',
     '\t\t\t\t\t\tNpcIndicatorsPlugin.this.toggleOne(index, name);',
     '\t\t\t\t\t\tNpcIndicatorsPlugin.this.toggleTag(name);'),
    (PLUGIN, 'Un-tag never taking the tag off',
     '\t\tif (this.tagged.remove(Integer.valueOf(index)) != null) {\n\t\t\treturn;\n\t\t}',
     '\t\tif (this.tagged.containsKey(Integer.valueOf(index))) {\n\t\t\treturn;\n\t\t}'),
    (PLUGIN, 'a Tag row chosen after its npc was replaced tagging the stranger',
     '\t\tif (npc == null || !npc.isNpc() || !npc.name.equalsIgnoreCase(name)) {',
     '\t\tif (npc == null) {'),
    (PLUGIN, 'the menu offering Un-tag for an npc that has been replaced, since stale tags stay',
     '\t\t// Stale tags out first, so a row never offers to Un-tag an npc that has been replaced.\n\t\tthis.pruneTags();\n',
     ''),

    # ---- A SINGLE TAG IS NEVER STALE.
    (PLUGIN, 'a tag kept when its npc leaves, so the next npc given the index is marked',
     '\t\tif (event.npcIndex >= 0) {\n\t\t\tthis.tagged.remove(Integer.valueOf(event.npcIndex));\n\t\t}\n',
     ''),
    (PLUGIN, 'an index holding a different npc still drawn as the tagged one',
     '\t\treturn npc == null || npc.npcId != npcId ? null : npc;',
     '\t\treturn npc;'),
    (PLUGIN, 'stale tags never dropped, only skipped',
     '\t\t\tif (this.taggedActor(tag.getKey().intValue(), tag.getValue().intValue()) == null) {\n\t\t\t\tit.remove();',
     '\t\t\tif (false) {\n\t\t\t\tit.remove();'),
    (PLUGIN, 'no check a tick, so an emptied or replaced index keeps its tag',
     '\tpublic void onTagTick(GameTick event) {\n\t\tthis.pruneTags();\n\t}',
     '\tpublic void onTagTick(GameTick event) {\n\t}'),
    (PLUGIN, 'a logout keeping the single tags, so the next world marks strangers',
     '\tpublic void onGameStateChanged(GameStateChanged event) {\n\t\tthis.tagged.clear();\n\t}',
     '\tpublic void onGameStateChanged(GameStateChanged event) {\n\t}'),
    (PLUGIN, 'the tags kept while the plugin is off',
     '\t\t\tthis.respawns.clear();\n\t\t}\n\t\tthis.tagged.clear();',
     '\t\t\tthis.respawns.clear();\n\t\t}'),

    # ---- A SINGLE TAG IS DRAWN AS A LISTED ONE IS.
    (PLUGIN, 'single tags never drawn',
     '\t\t\tthis.mark(g, npc, own == 0 ? fallback : own, everyTile, width);',
     ''),
    (PLUGIN, "a single tag ignoring its name's own colour",
     '\t\t\tthis.mark(g, npc, own == 0 ? fallback : own, everyTile, width);',
     '\t\t\tthis.mark(g, npc, fallback, everyTile, width);'),
    (PLUGIN, 'an npc tagged both ways drawn twice',
     '\t\t\tif (!matches(npc.name, this.names) || drawnAlready(singles, npc)) {',
     '\t\t\tif (!matches(npc.name, this.names)) {'),
    (PLUGIN, 'every npc sharing a single tag\'s id counted as drawn, so the other goblins vanish',
     '\t\t\tif (single.npcId == npc.npcId && single.sceneX == npc.sceneX && single.sceneZ == npc.sceneZ) {',
     '\t\t\tif (single.npcId == npc.npcId) {'),
    (PLUGIN, 'single tags past the cap',
     '\t\t\tif (npc == null || drawn >= cap) {',
     '\t\t\tif (npc == null) {'),
    (MANAGER, 'the despawn posted without its index, so no single tag ever goes with its npc',
     '\t\tthis.bus.post(new jagex2.client.plugin.event.NpcDespawned(npcId, name, dead, sceneTileX, sceneTileZ,\n\t\t\tnpcIndex));',
     '\t\tthis.bus.post(new jagex2.client.plugin.event.NpcDespawned(npcId, name, dead, sceneTileX, sceneTileZ,\n\t\t\t-1));'),
    (CLIENT, 'the client reporting a despawn without saying which npc went',
     '\t\t\t\t\t\t(gone.field1158 - corner) >> 7, var6);',
     '\t\t\t\t\t\t(gone.field1158 - corner) >> 7);'),
    (CLIENT, 'two goblins under the cursor folded into one target, so only one can be tagged',
     ' && npcIndexes[j] == npcIndex) {',
     ') {'),
    (CLIENT, 'every settings menu target given no npc index, so Tag is never offered',
     '\t\t\t\tseen.add(new SettingsMenuOpening.Target(kinds[i], targets[i], verbs[i], npcIndexes[i]));',
     '\t\t\t\tseen.add(new SettingsMenuOpening.Target(kinds[i], targets[i], verbs[i]));'),
    (CLIENT, 'a row about scenery or an item given the npc index its paramA happens to hold',
     '\t\tif (!target.is(jagex2.client.plugin.event.MenuOptionClicked.Target.NPC) || index < 0\n\t\t\t|| index >= this.npcs.length || this.npcs[index] == null) {',
     '\t\tif (index < 0\n\t\t\t|| index >= this.npcs.length || this.npcs[index] == null) {'),
    (CLIENT, 'an npc row for an empty slot given that index anyway',
     '\t\tif (!target.is(jagex2.client.plugin.event.MenuOptionClicked.Target.NPC) || index < 0\n\t\t\t|| index >= this.npcs.length || this.npcs[index] == null) {',
     '\t\tif (!target.is(jagex2.client.plugin.event.MenuOptionClicked.Target.NPC) || index < 0\n\t\t\t|| index >= this.npcs.length) {'),
    (CLIENT, 'the outlevels-you offset kept, so a stronger npc\'s row is not an npc row',
     '\t\tint action = this.menuAction[row];\n\t\tif (action >= 2000) {\n\t\t\taction -= 2000;\n\t\t}\n\t\tint index = this.menuParamA[row];',
     '\t\tint action = this.menuAction[row];\n\t\tint index = this.menuParamA[row];'),
    (CONTEXT, 'ctx.getMenuNpcIndex answering the config id rather than the index',
     '\t\treturn npc == null ? -1 : this.client.menuParamA[index];',
     '\t\treturn npc == null ? -1 : (int) npc.field1370.field1431;'),
    (PLUGIN, 'tagging matched by substring, so Goblin Guard reads as already tagged',
     '\t\tString after = hasTerm(before, name) ? removeTerm(before, name) : addTerm(before, name);',
     '\t\tString after = matches(name, before) ? removeTerm(before, name) : addTerm(before, name);'),
    (PLUGIN, 'the Tag row only ever adding, so nothing can be untagged from the menu',
     '\t\tString after = hasTerm(before, name) ? removeTerm(before, name) : addTerm(before, name);',
     '\t\tString after = addTerm(before, name);'),
    (PLUGIN, 'the tag never persisted, so it is gone on the next restart',
     '''		List<PluginConfig.Item> items = this.config.getItems();
		for (int i = 0; i < items.size(); i++) {
			if ("names".equals(items.get(i).key)) {
				this.config.set(items.get(i), value);
				return;
			}
		}
''',
     ''),
    # NOT MUTATED: `this.names = value;` in saveNames cannot be observed, so deleting it is
    # not a mutation. The next statements write the value through PluginConfig.set, and
    # PluginConfig.Item.set assigns the plugin's own field by reflection - the same field - so
    # the direct assignment is redundant whenever config is non-null, which is the whole life of
    # a started plugin and the only state in which a Tag row exists to run. It stays in the
    # source because it is the statement of intent and because the `config == null` guard below
    # it would otherwise be a silent no-op; what IS observable - the write reaching the store -
    # is mutated and now caught by the reload check in NpcIndicatorsTest.
    (PLUGIN, 'tagging silent, which is how a player decides a menu row is broken',
     '''		this.ctx.addChatMessage(hasTerm(after, name)
			? "Now marking " + name + "."
			: "No longer marking " + name + ".");''',
     ''),

    # ---- APPEARING. A difference between two ticks, by name.
    (PLUGIN, 'the notice given whether the player asked for it or not',
     '\t\tif (!this.notifyAppears || !this.ctx.isLoggedIn()) {',
     '\t\tif (!this.ctx.isLoggedIn()) {'),
    (PLUGIN, 'the notice never given, so the switch does nothing',
     '\t\tif (!this.notifyAppears || !this.ctx.isLoggedIn()) {',
     '\t\tif (true) {'),
    (PLUGIN, 'the first scan announcing the whole crowd a player is standing in',
     '\t\t\t\tif (this.scanned && this.seen.indexOf(key) < 0) {',
     '\t\t\t\tif (this.seen.indexOf(key) < 0) {'),
    (PLUGIN, 'nothing ever counting as a first scan, so no arrival is ever reported',
     '\t\tthis.scanned = true;',
     ''),
    (PLUGIN, 'an empty scene read as no last tick, so the boss coming back goes unreported',
     '\t\t\t\tif (this.scanned && this.seen.indexOf(key) < 0) {',
     '\t\t\t\tif (this.seen.length() > 0 && this.seen.indexOf(key) < 0) {'),
    (PLUGIN, 'what was seen not remembered, so a standing npc is announced every tick',
     '\t\tthis.seen = now.toString();',
     ''),
    (PLUGIN, 'the scene remembered while the setting is off, so turning it on announces nothing new',
     '''			this.seen = "";
			this.scanned = false;
			return;''',
     '\t\t\treturn;'),
    (PLUGIN, 'an npc nobody named announced when it arrives',
     '\t\t\tif (!matches(name, this.names)) {',
     '\t\t\tif (false) {'),

    # ---- THE DECLARED LEVEL.
    # NOT MUTATED HERE: this is ActorTest's claim, not this suite's. ActorTest checks
    # NpcIndicatorsPlugin's source for "apiLevel = 22" and says why it is 22, and
    # mutate_actortest.py mutates it there and catches it. Declaring the same mutation in two
    # suites means one of them reports a survivor for a thing the other pins, which reads as a
    # coverage gap and is not one.
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    # EVERY FILE ANY MUTATION TARGETS. A target missing from this tuple is not a skipped
    # mutation, it is a KeyError that kills the run partway through.
    for path in (PLUGIN, TILES, MANAGER, CONTEXT, CLIENT):
        orig[path] = read_source(path)
    # Written into a copy, never into the working tree - see mutate_guard.workspace.
    _work, inside = workspace('npctest')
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
            r = subprocess.run([sys.executable, inside(RUNNER)], capture_output=True, text=True)
        finally:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path])
        fired = [l.strip()[5:].strip() for l in r.stdout.split('\n') if l.startswith('FAIL')]
        if r.returncode == 0:
            print('  %-5s %-84s %s' % ('GREEN', why, 'NOT CAUGHT'))
            bad += 1
        elif fired:
            print('  %-5s %-84s %s' % ('red', why, 'caught by: ' + fired[0][:48]))
        else:
            print('  %-5s %-84s %s' % ('red', why,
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
