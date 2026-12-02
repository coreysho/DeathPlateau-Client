#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_objectmarkerstest.py.

Breaks Object markers and the two context calls it stands on - getMenuTarget and getLocHull - one
plausible way at a time. The ones worth having: every object of a kind lit up when one was marked,
an object with no shape left with no mark at all, and a model's outline drawn unturned on a loc
that is placed turned.

    python3 tools/clienttests/mutate_objectmarkers.py [filter]
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from markers_mutate import BUILTIN, HERE, PLUGIN_API, run  # noqa: E402

PLUGIN = os.path.join(BUILTIN, 'ObjectMarkersPlugin.java')
CONTEXT = os.path.join(PLUGIN_API, 'PluginContext.java')
RUNNER = os.path.join(HERE, 'run_objectmarkerstest.py')

MUTS = [
    (PLUGIN, 'an object offering two rows given two Mark rows',
     '\t\t\tif (dup) {\n\t\t\t\tcontinue;\n\t\t\t}',
     ''),
    (PLUGIN, 'EVERY object of the kind marked, not the one on the tile',
     '\t\t\tif (m != null) {\n\t\t\t\tnext.add(new Found(loc, m));\n\t\t\t}',
     '\t\t\tnext.add(new Found(loc, m == null ? list.get(0) : m));'),
    (PLUGIN, 'an object with no shape given no mark at all',
     'if (this.tile || !outlined) {',
     'if (this.tile) {'),
    (PLUGIN, 'the shape outlined with its switch off',
     '\t\t\tif (this.hull) {\n\t\t\t\tint[] shape',
     '\t\t\tif (true) {\n\t\t\t\tint[] shape'),
    (PLUGIN, 'a mark that waits for the next tick to appear or go',
     '\t\tMarkerShapes.save(this.config, "objects", text);\n\t\tthis.scan();',
     '\t\tMarkerShapes.save(this.config, "objects", text);'),
    (PLUGIN, 'the fill opacity ignored',
     '\t\tint alpha = MarkerShapes.alphaFor(this.fillOpacity);\n\t\tfor (int i = 0; i < list.size(); i++) {\n\t\t\tFound f',
     '\t\tint alpha = 0;\n\t\tfor (int i = 0; i < list.size(); i++) {\n\t\t\tFound f'),
    (PLUGIN, 'a marker whose colour was changed keeping the old one',
     'list.set(i, new Marker(id, x, z, level, colour & 0xFFFFFF));',
     'list.set(i, new Marker(id, x, z, level, list.get(i).colour));'),
    (CONTEXT, "the loc's own angle ignored, so a turned loc is outlined unturned",
     '\t\t\tif (yaw != 0) {\n\t\t\t\tint turned',
     '\t\t\tif (false) {\n\t\t\t\tint turned'),
    (CONTEXT, 'a loc turned the wrong way round',
     'int turned = locSin * vz + locCos * vx >> 16;',
     'int turned = locCos * vx - locSin * vz >> 16;'),
    (CONTEXT, 'points on a straight line kept as hull corners',
     'cross(hx[k - 2], hy[k - 2], hx[k - 1], hy[k - 1], px, py) <= 0',
     'cross(hx[k - 2], hy[k - 2], hx[k - 1], hy[k - 1], px, py) < 0'),
    (CONTEXT, 'the loc drawn at its square\'s corner rather than where the scene placed it',
     'int camX = x - this.client.cameraX;',
     'int camX = (x & ~0x7F) - this.client.cameraX;'),
    (CONTEXT, 'a loc row read as a row about nothing',
     'action >= 2000 ? action - 2000 : action,',
     '-1,'),
]

if __name__ == '__main__':
    sys.exit(run('objectmarkers', MUTS, RUNNER))
