#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_groundmarkerstest.py.

Breaks Ground markers, the client's bare-ground settings menu and the minimap projection one
plausible way at a time, and checks the suite notices by NAMING a check. The ones worth having: a
stale cursor tile trusted (a marker lands somewhere the player never pointed), the cursor's tile
asked for every frame whether or not Shift is down (a hit test nobody asked for), and the minimap
turned the wrong way.

    python3 tools/clienttests/mutate_groundmarkers.py [filter]
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from markers_mutate import BUILTIN, CLIENT, HERE, PLUGIN_API, run  # noqa: E402

PLUGIN = os.path.join(BUILTIN, 'GroundMarkersPlugin.java')
SHAPES = os.path.join(BUILTIN, 'MarkerShapes.java')
CONTEXT = os.path.join(PLUGIN_API, 'PluginContext.java')
RUNNER = os.path.join(HERE, 'run_groundmarkerstest.py')

MUTS = [
    # ---- WHICH TILE.
    (PLUGIN, 'the first answer after Shift goes down trusted, though it is a stale tile',
     'if (this.shiftFrames < FRESH_FRAMES || this.hoverX < 0',
     'if (this.hoverX < 0'),
    (PLUGIN, "the cursor's tile asked for every frame, Shift or not",
     'if (!this.ctx.isShiftHeld() || !this.ctx.isLoggedIn()) {',
     'if (!this.ctx.isLoggedIn()) {'),

    # ---- THE CLIENT'S SETTINGS MENU OVER BARE GROUND.
    (CLIENT, 'bare ground never asked about, so Mark tile never appears',
     'if (n == 0 && !hasWalk) {',
     'if (n == 0) {'),
    (CLIENT, 'a settings menu of nothing but Cancel opened when no plugin answers',
     '\t\tif (size <= 1) {',
     '\t\tif (false) {'),

    # ---- DRAWING.
    (PLUGIN, "a marker's own colour kept even when the player said not to",
     'return this.rememberColour && m.colour >= 0 ? m.colour : MarkerShapes.colour(this.colour);',
     'return m.colour >= 0 ? m.colour : MarkerShapes.colour(this.colour);'),
    (PLUGIN, 'markers drawn on every level',
     '\t\t\tif (m.level != level) {\n\t\t\t\tcontinue;\n\t\t\t}\n\t\t\tint sx = this.ctx.worldToSceneX(m.x);\n'
     '\t\t\tint sz = this.ctx.worldToSceneZ(m.z);\n\t\t\tif (!this.ctx.isInScene(sx, sz)) {\n\t\t\t\tcontinue;\n'
     '\t\t\t}\n\t\t\tdrawn++;',
     '\t\t\tint sx = this.ctx.worldToSceneX(m.x);\n\t\t\tint sz = this.ctx.worldToSceneZ(m.z);\n'
     '\t\t\tif (!this.ctx.isInScene(sx, sz)) {\n\t\t\t\tcontinue;\n\t\t\t}\n\t\t\tdrawn++;'),
    (PLUGIN, 'labels drawn with the switch off',
     'if (this.labels && m.label.length() > 0',
     'if (m.label.length() > 0'),
    (PLUGIN, 'the border width ignored',
     '\t\tint width = MarkerShapes.borderFor(this.borderWidth);\n\t\tint alpha = MarkerShapes.alphaFor(this.fillOpacity);\n\t\tint drawn',
     '\t\tint width = 1;\n\t\tint alpha = MarkerShapes.alphaFor(this.fillOpacity);\n\t\tint drawn'),
    (PLUGIN, 'minimap dots with the setting off',
     'if (!this.minimap || !this.ctx.isLoggedIn()) {',
     'if (!this.ctx.isLoggedIn()) {'),
    (SHAPES, 'a minimap dot that is only its black rim',
     '\t\tg.fill(x - 1, y - 1, 3, 3, colour);\n',
     ''),

    # ---- THE MINIMAP'S ARITHMETIC.
    (CONTEXT, 'north on the minimap drawn south',
     'int y = MINIMAP_CENTRE_Y - (dz * cos - dx * sin >> 16);',
     'int y = MINIMAP_CENTRE_Y + (dz * cos - dx * sin >> 16);'),
    (CONTEXT, "the camera's turn ignored on the minimap",
     'int angle = this.client.orbitCameraYaw + this.client.macroMinimapAngle & 0x7FF;',
     'int angle = this.client.macroMinimapAngle & 0x7FF;'),
    (CONTEXT, 'dots drawn on a blacked-out minimap',
     'if (me == null || this.client.minimapType == 2) {',
     'if (me == null) {'),

    # ---- THE SAVED TEXT.
    (PLUGIN, 'a label with a comma in it cut at the comma',
     'String[] f = entries[i].split(",", 5);',
     'String[] f = entries[i].split(",");'),
    (PLUGIN, '"no colour of its own" saved as a colour',
     '.append(m.colour < 0 ? "-" : jagex2.client.plugin.PluginConfig.toHex(m.colour));\n\t\t\tif (m.label',
     '.append(jagex2.client.plugin.PluginConfig.toHex(m.colour));\n\t\t\tif (m.label'),
    (SHAPES, 'a typed colour with a sign in it taken',
     '\t\t\tif (Character.digit(t.charAt(i), 16) < 0) {',
     '\t\t\tif (false) {'),
]

if __name__ == '__main__':
    sys.exit(run('groundmarkers', MUTS, RUNNER))
