#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_pluginsctest.py.

Breaks Inventory grid, Interact highlight, Metronome and Screen markers - and the level 27 API
under them - one plausible way at a time, and checks run_pluginsctest notices by NAMING a check,
not by crashing.

WHY THIS NEEDS A SUITE. Every mutation below still draws something or still plays something. A grid
that comes up on a click, an outline one pixel thin or painted over the npc, a metronome that tocks
every beat, a marker a pixel bigger than it was drawn or left behind in the side panel's pixels:
each is a thing on the screen or in the ear that a player would trust and that would be wrong.

    python3 tools/clienttests/mutate_pluginsc.py [filter]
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
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')
GRID = os.path.join(JAVA, 'plugin/builtin/InventoryGridPlugin.java')
INTERACT = os.path.join(JAVA, 'plugin/builtin/InteractHighlightPlugin.java')
METRONOME = os.path.join(JAVA, 'plugin/builtin/MetronomePlugin.java')
MARKERS = os.path.join(JAVA, 'plugin/builtin/ScreenMarkersPlugin.java')
OUTLINE = os.path.join(JAVA, 'plugin/ModelOutline.java')
CTX = os.path.join(JAVA, 'plugin/PluginContext.java')
MANAGER = os.path.join(JAVA, 'plugin/PluginManager.java')
CLIENT = os.path.join(JAVA, 'Client.java')
RUNNER = os.path.join(HERE, 'run_pluginsctest.py')

MUTS = [
    # ---- INVENTORY GRID.
    (GRID, "the grid drawn on any grid that is dragged, the worn tab's and the bank's too",
     '\t\t\tif (GRIDS[i] == comId) {',
     '\t\t\tif (true) {'),
    (GRID, 'the bag beside the bank left out',
     '\tstatic final int[] GRIDS = { ItemSlot.INVENTORY, ItemSlot.BANK_SIDE };',
     '\tstatic final int[] GRIDS = { ItemSlot.INVENTORY };'),
    (GRID, 'the slot under the cursor reaching into the gap after it',
     '\t\t\tboolean in = mouseX >= b[0] && mouseX < b[0] + b[2] && mouseY >= b[1] && mouseY < b[1] + b[3];',
     '\t\t\tboolean in = mouseX >= b[0] && mouseX < b[0] + b[2] + 6 && mouseY >= b[1] && mouseY < b[1] + b[3];'),
    (GRID, 'the hovered slot in the grid colour',
     '\t\tint highlightColour = PluginConfig.parseColour(this.highlightColor);',
     '\t\tint highlightColour = PluginConfig.parseColour(this.gridColor);'),
    (GRID, 'the swapped item previewed where the dragged one goes, not back where it came from',
     '\t\t\t\t\tg.sprite(fromBounds[0], fromBounds[1], back, PREVIEW_ALPHA);',
     '\t\t\t\t\tg.sprite(b[0], b[1], back, PREVIEW_ALPHA);'),
    (GRID, 'the preview solid, not see-through',
     '\tstatic final int PREVIEW_ALPHA = 77;',
     '\tstatic final int PREVIEW_ALPHA = 255;'),
    (GRID, 'the highlight off by default, unlike RuneLite',
     '\tpublic boolean showHighlight = true;',
     '\tpublic boolean showHighlight = false;'),
    (CTX, "a drag before Anti-drag's hold is up",
     '\t\t\t|| this.client.objDragCycles < this.client.pluginDragCycles) {',
     '\t\t\t|| this.client.objDragCycles < 5) {'),
    (CTX, 'a drag before the cursor has moved five pixels',
     '\t\tif (this.client.objDragArea == 0 || !this.client.objGrabThreshold\n',
     '\t\tif (this.client.objDragArea == 0\n'),
    (CTX, "the bank's side panel not looked at for a grid's cells",
     '\tpublic int[] getSidebarInvCellBounds(int comId, int cell) {\n\t\tint root = this.client.sidebarInterfaceId != -1 ? this.client.sidebarInterfaceId',
     '\tpublic int[] getSidebarInvCellBounds(int comId, int cell) {\n\t\tint root = false ? this.client.sidebarInterfaceId'),

    # ---- THE OUTLINE.
    (OUTLINE, 'every ring taking the diagonals, so corners come out square',
     '\t\t\tboolean diagonals = ring % 2 == 0;',
     '\t\t\tboolean diagonals = true;'),
    (OUTLINE, 'the feather ignored',
     '\t\t\t\t\tat = a * (w - d + 1) / (fade + 1);',
     '\t\t\t\t\tat = a;'),
    (OUTLINE, 'the outline painted over the model itself',
     '\t\t\t\tif (d < 1 || d > w || a == 0) {',
     '\t\t\t\tif (d < 0 || d > w || a == 0) {'),
    (OUTLINE, 'one ring short of the width',
     '\t\tfor (int ring = 1; ring <= w; ring++) {',
     '\t\tfor (int ring = 1; ring < w; ring++) {'),
    (OUTLINE, "the faces the scene leaves out outlined anyway",
     '\t\t\tif (model.field1206 != null && f < model.field1206.length && model.field1206[f] == -1) {',
     '\t\t\tif (model.field1206 != null && f < model.field1206.length && model.field1206[f] == -2) {'),
    (OUTLINE, 'faces behind the near plane projected',
     '\t\t\tthis.near[i] = depth < 50;',
     '\t\t\tthis.near[i] = depth < 0;'),
    (OUTLINE, 'the mask left full after drawing, so the next outline has this one in it',
     '\t\t\t\tint d = this.mask[row + x] - 1;\n\t\t\t\tthis.mask[row + x] = 0;\n',
     '\t\t\t\tint d = this.mask[row + x] - 1;\n'),

    # ---- INTERACT HIGHLIGHT.
    (INTERACT, 'the click flashing yellow, not white',
     '\tstatic final int CLICK_COLOUR = 0xFFFFFF;',
     '\tstatic final int CLICK_COLOUR = 0xFFFF00;'),
    (INTERACT, 'Examine taking the target',
     '\t\tif (examine(option)) {\n\t\t\treturn;\n\t\t}\n',
     ''),
    (INTERACT, 'Attack not counted as an attack',
     '\t\t\tthis.remember(t, t.op == 2 || spell(t, option));',
     '\t\t\tthis.remember(t, spell(t, option));'),
    (INTERACT, 'any npc despawning letting go of the target',
     '\t\tif (t != null && t.is(Target.NPC) && t.index == event.npcIndex) {',
     '\t\tif (t != null && t.is(Target.NPC)) {'),
    (INTERACT, 'Walk here keeping the target',
     ' || option.startsWith("Walk here")) {',
     ') {'),
    (INTERACT, 'an npc matched by its type, so every goblin is the one you clicked',
     '\t\t\treturn a.index == b.index;',
     '\t\t\treturn a.id == b.id;'),
    (CLIENT, "a floor item's second op taken for its third",
     '\t\t\tcase 26:\n\t\t\t\treturn groundTarget(paramA, 2, paramB, paramC);',
     '\t\t\tcase 26:\n\t\t\t\treturn groundTarget(paramA, 3, paramB, paramC);'),
    (CLIENT, 'a player row carrying no index',
     'Target.PLAYER, paramA, 0, -1, -1, paramA);',
     'Target.PLAYER, paramA, 0, -1, -1, -1);'),
    (CLIENT, "the hovered row of a closed menu the top one, not the left click's",
     '\t\treturn this.menuSize - 1;\n\t}\n\n\t/** A screen x in the open menu',
     '\t\treturn 0;\n\t}\n\n\t/** A screen x in the open menu'),
    (CLIENT, "this frame's npcs and players taken out of the scene before the scene-layer overlays",
     '\t\t// Plugin overlays on the scene layer - ground item names among them.',
     '\t\tthis.scene.clearLocChanges();\n\t\t// Plugin overlays on the scene layer - ground item names among them.'),

    # ---- METRONOME.
    (METRONOME, 'every beat a tock',
     '\t\tif (this.shouldTock && tock > 0) {',
     '\t\tif (tock > 0) {'),
    (METRONOME, 'the tick count ignored',
     '\t\tif (++this.tickCounter % this.tickCount != 0) {',
     '\t\tif (++this.tickCounter < 0) {'),
    (METRONOME, 'the tick and tock the same sound',
     '\tstatic final int TICK_SOUND = 476;',
     '\tstatic final int TICK_SOUND = 475;'),
    (METRONOME, "the tick at full volume, not RuneLite's medium high",
     '\tpublic int tickVolume = VOLUME_MEDIUM_HIGH;',
     '\tpublic int tickVolume = VOLUME_MAX;'),

    # ---- SCREEN MARKERS.
    (MARKERS, 'the border drawn outward, a marker bigger than it was drawn',
     '\t\t\tg.fill(x, y, w, t, border);',
     '\t\t\tg.fill(x, y - t, w, t, border);'),
    (MARKERS, 'the fill a pixel short of the border, a stripe of the game showing through',
     '\t\t\t\tg.fill(x + t, y + t, w - t * 2, h - t * 2, fill);',
     '\t\t\t\tg.fill(x + t, y + t, w - t * 2 - 1, h - t * 2, fill);'),
    (MARKERS, 'a new marker two pixels thick, not three',
     '\tstatic final int DEFAULT_THICKNESS = 3;',
     '\tstatic final int DEFAULT_THICKNESS = 2;'),
    (MARKERS, 'a click with no drag a box of nothing',
     '\t\treturn new int[] { x, y, Math.max(MIN_SIZE, Math.abs(x1 - x0)), Math.max(MIN_SIZE, Math.abs(y1 - y0)) };',
     '\t\treturn new int[] { x, y, Math.abs(x1 - x0), Math.abs(y1 - y0) };'),
    (MARKERS, 'a right-click not cancelling',
     '\t\t\tif (button == 2) {',
     '\t\t\tif (button == 3) {'),
    (MARKERS, 'a comma in a name splitting the saved text',
     '\t\t\tString[] f = entries[i].split(",", 10);',
     '\t\t\tString[] f = entries[i].split(",");'),
    (MARKERS, 'a change that leaves the old box in the side panel until it next redraws',
     '\t\tMarkerShapes.save(this.config, "markers", text);\n\t\tif (this.ctx != null) {\n\t\t\tthis.ctx.requestFrameRedraw();\n\t\t}',
     '\t\tMarkerShapes.save(this.config, "markers", text);'),
    (MARKERS, 'the top layer always on, so fixed mode copies every area for nothing',
     '\t\t\t\treturn ScreenMarkersPlugin.this.anythingToDraw();',
     '\t\t\t\treturn true;'),
    (MANAGER, 'an overlay with nothing to draw still counted',
     '\t\t\tif (overlay.layer() == Overlay.LAYER_TOP && activeQuietly(overlay)) {',
     '\t\t\tif (overlay.layer() == Overlay.LAYER_TOP) {'),
    (MANAGER, "the top layer drawn at the area's own origin, not the window's",
     '\t\t\t\tthis.graphics.reset(width, height, null, overlay.owner, -originX, -originY);',
     '\t\t\t\tthis.graphics.reset(width, height, null, overlay.owner, 0, 0);'),
    (MANAGER, 'the box not following the cursor while the button is held',
     '\t\t\t\t\tcapture.dragged(x, y);\n',
     ''),
    (CLIENT, "fixed mode's area left with the marker in it",
     '\t\t\tSystem.arraycopy(under, 0, area.data, 0, Math.min(under.length, area.data.length));',
     ''),
    (CLIENT, "the plain fixed frame never routed through the top layer",
     '\t\t\tPixMap.target = this.ingame && this.plugins != null && this.plugins.hasTopOverlays() ? this : null;',
     '\t\t\tPixMap.target = null;'),
    (CLIENT, "the fixed frame left routed through the client after the last marker goes",
     '\t\t\tPixMap.target = this.ingame && this.plugins != null && this.plugins.hasTopOverlays() ? this : null;',
     '\t\t\tPixMap.target = this.ingame && this.plugins != null ? this : null;'),
    (CLIENT, "the top layer's target chosen nowhere",
     '\t\tthis.chooseFixedTarget();\n',
     ''),
    (CLIENT, "the client's own raster not bound again after the top layer",
     '\t\t\tPix2D.data = data;\n\t\t\tPix2D.width2d = w;\n',
     ''),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    if not os.path.isdir(CONTENT):
        print('no content repo at %s - the sound id mutation below will survive, honestly'
              % CONTENT)
    env = dict(os.environ, DP_CONTENT=CONTENT, DP_ENGINE=ENGINE)
    _work, inside = workspace('pluginsc')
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
