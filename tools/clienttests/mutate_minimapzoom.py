#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_minimapzoomtest.py.

Breaks minimap zoom one plausible way at a time, and checks run_minimapzoomtest notices - by
NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. A minimap at the wrong zoom still looks like a minimap. A dot drawn at the
old scale sits a tile or two off its npc and nobody can say which is wrong; a click that rounds the
other way walks to the tile next door one time in four; a reach tested in texels hides a dot at
the edge of the map zoomed out; a wheel turn left in mouseScrollDelta zooms the camera the next
time the mouse crosses the viewport, long after anyone would connect the two. Every one of those
is below.

The client sections need the packed cache (DP_ENGINE, or ../Engine-TS) for the real mapback.

    python3 tools/clienttests/mutate_minimapzoom.py [filter]
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
CLIENT_DIR = os.path.join(ROOT, 'src/main/java/jagex2/client')
ZOOM = os.path.join(CLIENT_DIR, 'MinimapZoom.java')
CLIENT = os.path.join(CLIENT_DIR, 'Client.java')
QOL = os.path.join(CLIENT_DIR, 'QolSettings.java')
CTX = os.path.join(CLIENT_DIR, 'plugin/PluginContext.java')
PIX32 = os.path.join(ROOT, 'src/main/java/jagex2/graphics/Pix32.java')
RUNNER = os.path.join(HERE, 'run_minimapzoomtest.py')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

MUTS = [
    # ---- RUNELITE'S NUMBERS.
    (ZOOM, 'zoomed out further than RuneLite goes',
     '\tpublic static final double MIN = 2.0;',
     '\tpublic static final double MIN = 1.0;'),
    (ZOOM, 'zoomed in further than RuneLite goes',
     '\tpublic static final double MAX = 8.0;',
     '\tpublic static final double MAX = 16.0;'),
    (ZOOM, 'a default that is not the game\'s own 4',
     '\tpublic static final double DEFAULT = 4.0;',
     '\tpublic static final double DEFAULT = 5.0;'),
    (ZOOM, 'half a tile\'s pixel a notch, not a quarter',
     '\tpublic static final double STEP = 0.25;',
     '\tpublic static final double STEP = 0.5;'),
    (ZOOM, 'the wheel the wrong way round, up zooming out',
     '\t\treturn clamp(level - rotation * STEP);',
     '\t\treturn clamp(level + rotation * STEP);'),
    (ZOOM, 'a level that is not a number let through',
     '\t\tif (Double.isNaN(level)) {\n\t\t\treturn DEFAULT;',
     '\t\tif (false) {\n\t\t\treturn DEFAULT;'),
    (ZOOM, 'the scale ignoring the zoom',
     '\t\treturn (int) Math.round((256 + macroZoom) * TEXELS_PER_TILE / clamp(pixelsPerTile));',
     '\t\treturn 256 + macroZoom;'),
    (ZOOM, 'the scale dropping 377\'s anti-macro wobble',
     '\t\treturn (int) Math.round((256 + macroZoom) * TEXELS_PER_TILE / clamp(pixelsPerTile));',
     '\t\treturn (int) Math.round(256 * TEXELS_PER_TILE / clamp(pixelsPerTile));'),
    (ZOOM, 'the reach measured in texels, not on the screen',
     '\t\tlong pixels = (texels << 16) / ((long) scale * scale);',
     '\t\tlong pixels = texels;'),
    (ZOOM, 'the click\'s texel rounded up where the picture rounds down',
     '\t\tint row = (centreRow << 16) + (dy * c - dx * s) >> 16;',
     '\t\tint row = (centreRow << 16) + (dy * c - dx * s) + 65535 >> 16;'),
    (ZOOM, 'the click\'s texel from a sine the picture does not use',
     '\t\tint sin = (int) (Math.sin((double) angle / 326.11D) * 65536.0D);',
     '\t\tint sin = jagex2.graphics.Pix3D.sinTable[angle];'),

    # ---- THE SWITCH AND THE SAVED LEVEL.
    (QOL, 'the switch off by default, where RuneLite\'s is on',
     '\n\t\tfalse, true, true, true, true\n\t};',
     '\n\t\tfalse, true, true, false, true\n\t};'),
    (QOL, 'the switch left out of the F9 panel',
     '\tpublic static final int PANEL_COUNT = LOGIN_MUSIC;',
     '\tpublic static final int PANEL_COUNT = MINIMAP_ZOOM;'),
    (QOL, 'the level never written to the file',
     '\t\t\twriter.println(MINIMAP_ZOOM_KEY + "=" + minimapZoom);\n',
     ''),
    (QOL, 'the level written but never read back',
     '\t\t\t\t\t\tminimapZoom = MinimapZoom.clamp(Double.parseDouble(value));',
     '\t\t\t\t\t\tminimapZoom = MinimapZoom.DEFAULT;'),
    (QOL, 'a saved level out of range taken as it is',
     '\t\t\t\t\t\tminimapZoom = MinimapZoom.clamp(Double.parseDouble(value));',
     '\t\t\t\t\t\tminimapZoom = Double.parseDouble(value);'),
    (QOL, 'a reload keeping the last profile\'s level when the file has none',
     '\t\tminimapZoom = MinimapZoom.DEFAULT;\n\t\tloaded = true;',
     '\t\tloaded = true;'),
    (QOL, 'a level set past the end kept',
     '\t\tminimapZoom = MinimapZoom.clamp(level);',
     '\t\tminimapZoom = level;'),

    # ---- THE WHEEL.
    (CLIENT, 'the wheel over the minimap never handled',
     '\t\t\tthis.handleMinimapScroll();\n',
     ''),
    (CLIENT, 'the turn left in mouseScrollDelta for the camera to find later',
     '\t\tsuper.mouseScrollDelta = 0;\n\t}\n\n\t/** The zoom set to',
     '\t}\n\n\t/** The zoom set to'),
    (CLIENT, 'the F9 switch ignored by the wheel',
     '\t\tif (QolSettings.on(QolSettings.MINIMAP_ZOOM) && this.minimapType == 0) {',
     '\t\tif (this.minimapType == 0) {'),
    (CLIENT, 'a blacked-out map zoomed',
     '\t\tif (QolSettings.on(QolSettings.MINIMAP_ZOOM) && this.minimapType == 0) {',
     '\t\tif (QolSettings.on(QolSettings.MINIMAP_ZOOM)) {'),
    (CLIENT, 'the minimap zoomed under a fullscreen interface',
     ' || this.fullscreenInterfaceId0 != -1 || !this.overMinimap(super.mouseX, super.mouseY)) {',
     ' || !this.overMinimap(super.mouseX, super.mouseY)) {'),
    (CLIENT, 'the map drawn at the saved level with the switch off',
     '\t\treturn QolSettings.on(QolSettings.MINIMAP_ZOOM) ? QolSettings.minimapZoom() : MinimapZoom.DEFAULT;',
     '\t\treturn QolSettings.minimapZoom();'),
    (CLIENT, 'the status orbs taken for the map',
     '\t\treturn !this.statusOrbsDrawn || StatusOrbs.orbAt(x, y) == -1;',
     '\t\treturn true;'),
    (CLIENT, 'the whole rectangle taken for the map, frame and compass and all',
     '\t\tif (ly < 0 || ly >= 151 || lx < this.minimapMaskLineOffsets[ly]\n'
     '\t\t\t\t|| lx >= this.minimapMaskLineOffsets[ly] + this.minimapMaskLineLengths[ly]) {',
     '\t\tif (ly < 0 || ly >= 151 || lx < 0 || lx >= 146) {'),
    (CLIENT, 'the compass\'s corner measured as part of the hole',
     ' == 0 && (x > 34 || y > 34)) {',
     ' == 0) {'),
    (CLIENT, 'the level never saved once the wheel stops',
     '\t\t\tthis.minimapZoomSaveAt = 0;\n\t\t\tQolSettings.save();',
     '\t\t\tthis.minimapZoomSaveAt = 0;'),
    (CLIENT, 'the whole settings file written on every notch',
     '\t\t\tthis.minimapZoomSaveAt = System.currentTimeMillis();',
     '\t\t\tQolSettings.save();'),

    # ---- THE PICTURE.
    (CLIENT, 'the map drawn at 377\'s scale whatever the zoom',
     ' var6, this.minimapScale(), this.minimapMaskLineOffsets, var9);',
     ' var6, this.macroMinimapZoom + 256, this.minimapMaskLineOffsets, var9);'),
    (CLIENT, 'the map drawn unclipped, reading past the picture zoomed out',
     '\t\tthis.imageMinimap.drawRotatedMaskedClipped(',
     '\t\tthis.imageMinimap.drawRotatedMasked('),
    (PIX32, 'the clip testing the index, so a texel left of the picture is the row above\'s end',
     'int colour = tx >= 0 && ty >= 0 && tx < this.wi && ty < this.hi ? this.pixels[tx + ty * this.wi] : 0;',
     'int colour = tx + ty * this.wi >= 0 && tx + ty * this.wi < this.pixels.length ? this.pixels[tx + ty * this.wi] : 0;'),

    # ---- WHAT IS ON THE MAP.
    (CLIENT, 'the dots, the flag and the icons drawn at 377\'s scale',
     '\t\tint scale = this.minimapScale();\n\t\tint var6 = MinimapZoom.screenDistanceSquared(arg0, arg3, scale);',
     '\t\tint scale = 256 + this.macroMinimapZoom;\n\t\tint var6 = MinimapZoom.screenDistanceSquared(arg0, arg3, scale);'),
    (CLIENT, 'the dots\' reach left in texels, so zoomed out they vanish half way to the edge',
     '\t\tint var6 = MinimapZoom.screenDistanceSquared(arg0, arg3, scale);',
     '\t\tint var6 = arg0 * arg0 + arg3 * arg3;'),
    (CLIENT, 'the hint arrow taking over at 65 texels, not 65 pixels',
     '\t\tint var5 = MinimapZoom.screenDistanceSquared(arg0, arg3, scale);',
     '\t\tint var5 = arg0 * arg0 + arg3 * arg3;'),
    (CLIENT, 'the hint arrow\'s "too far" measured on the screen, so zoomed in a hint loses its arrow',
     '\t\tif (var5 <= 4225 || arg0 * arg0 + arg3 * arg3 >= 90000) {',
     '\t\tif (var5 <= 4225 || var5 >= 90000) {'),
    (PIX32, 'the edge arrow read from the trimmed pixels as if they were the frame',
     '\t\t\t\t\tint sx = (var22 >> 16) - this.xof;\n\t\t\t\t\tint sy = (var23 >> 16) - this.yof;',
     '\t\t\t\t\tint sx = var22 >> 16;\n\t\t\t\t\tint sy = var23 >> 16;'),
    (CTX, 'projectMinimap at 377\'s scale, so plugin dots drift off the game\'s',
     '\t\tint scale = this.client.minimapScale();',
     '\t\tint scale = 256 + this.client.macroMinimapZoom;'),
    (CTX, 'projectMinimap\'s reach left in texels',
     '\t\tif (jagex2.client.MinimapZoom.screenDistanceSquared(dx, dz, scale) > 6400) {',
     '\t\tif (dx * dx + dz * dz > 6400) {'),

    # ---- THE CLICK.
    (CLIENT, 'the click at 377\'s scale, walking to the wrong tile zoomed',
     '\t\t\tvar4, this.minimapScale());',
     '\t\t\tvar4, 256 + this.macroMinimapZoom);'),
    (CLIENT, 'the click\'s tile from the texel a row off',
     '\t\tint var12 = 463 - texel[1] >> 2;',
     '\t\tint var12 = 464 - texel[1] >> 2;'),

    # ---- RIGHT-CLICK.
    (CLIENT, 'a right-click on the map not resetting the zoom',
     '\t\t\tthis.setMinimapZoom(MinimapZoom.DEFAULT);\n',
     ''),
    (CLIENT, 'a right-click resetting the zoom with the switch off',
     '\t\tif (super.mouseClickButton == 2 && QolSettings.on(QolSettings.MINIMAP_ZOOM)\n',
     '\t\tif (super.mouseClickButton == 2\n'),
    (CLIENT, 'a right-click anywhere on the panel resetting it, compass and all',
     '\t\t\t\t&& this.overMinimap(super.mouseClickX, super.mouseClickY)) {\n\t\t\tthis.setMinimapZoom(MinimapZoom.DEFAULT);',
     ') {\n\t\t\tthis.setMinimapZoom(MinimapZoom.DEFAULT);'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    if not os.path.isfile(os.path.join(ENGINE, 'data/pack/client/media')):
        print('mutate_minimapzoom: no packed cache at %s - the client sections need it' % ENGINE)
        return 2
    paths = sorted(set(m[0] for m in MUTS))
    orig = {}
    for path in paths:
        orig[path] = read_source(path)
    _work, inside = workspace('minimapzoom')
    env = dict(os.environ, DP_ENGINE=ENGINE)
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
