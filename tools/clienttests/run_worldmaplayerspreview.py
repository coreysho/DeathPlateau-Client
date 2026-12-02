#!/usr/bin/env python3
"""Paints the world map window with the World map plugin's layers on it, to build/worldmaplayers.

WorldMapLayersTest checks the layers as arithmetic. Whether a disc is findable on grass, whether
the key in the corner covers anything and whether a tooltip reads are things you look at, so this
paints them: the real window over a packed cache, as run_mapwindowpreview does, with every layer
on, and a tooltip painted where the mouse would be. It fails if a picture is blank or near it, or
if the layers' colours are not in it.

    python3 tools/clienttests/run_worldmaplayerspreview.py [output-dir] [path/to/data/pack]

Needs a display (xvfb-run is used when there is no DISPLAY; with neither it skips) and the cache
the engine packs, found the way run_mapwindowpreview finds it, or DP_PACK.
"""
import os
import shutil
import struct
import subprocess
import sys
import tempfile
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')
RENDER = os.path.join(HERE, 'WorldMapRender.java')
PREVIEW = os.path.join(HERE, 'MapWindowPreview.java')
LAYERS = os.path.join(HERE, 'WorldMapLayersPreview.java')
ACCESS = os.path.join(HERE, 'WorldMapLayersAccess.java')

GUESSES = [
    os.environ.get('DP_PACK'),
    os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Engine/data/pack'),
    # And under the name the engine used to have, which is still what a CI checkout calls it.
    os.path.join(os.path.dirname(ROOT), 'Engine-TS/data/pack'),
]

# How many colours each ought to have at the least. AN UPPER FLOOR IS MOSTLY BLACK and that is
# correct - it is a floor, not another copy of the ground - so it cannot be held to the same
# line as a view of a town, and holding it to one would be asking the map to be wrong. A window
# that drew nothing at all has the background and the legend, which is four; the first floor
# over Lumbridge has sixteen, so ten is the line between them with room either side.
SHOTS = [('layers-lumbridge', 200), ('layers-seers', 200), ('layers-tooltip', 200)]

# Each layer's colour, which WorldMapPlugin draws its discs in: the picture must have them.
LAYER_COLOURS = {'quests': (0x4F, 0xA3, 0xFF), 'shortcuts': (0x40, 0xE0, 0x40), 'teleports': (0xC0, 0x70, 0xFF),
                 'mining': (0xFF, 0x9A, 0x30)}


def find_pack(argv):
    for where in list(argv) + GUESSES:
        if where and os.path.exists(os.path.join(where, 'main_file_cache.idx4')):
            return os.path.abspath(where)
    return None


def colours(path):
    """The distinct colours a png has, straight out of its IDAT, as (r, g, b) byte strings.

    A WINDOW THAT DREW NOTHING is one colour; one that drew the background and the legend is
    three or four. Anything that is actually a map is hundreds, so the line between them is
    not a fine judgement and does not need a png library to find.
    """
    with open(path, 'rb') as f:
        data = f.read()
    pos, wide, high, raw = 8, 0, 0, b''
    while pos < len(data):
        length = struct.unpack('>I', data[pos:pos + 4])[0]
        kind = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        if kind == b'IHDR':
            wide, high = struct.unpack('>II', body[:8])
        elif kind == b'IDAT':
            raw += body
        pos += 12 + length
    flat = zlib.decompress(raw)
    stride = wide * 3 + 1
    seen = set()
    # Every other row and pixel: enough to tell a map from a blank, a quarter of the work.
    for y in range(0, high, 2):
        row = flat[y * stride + 1:(y + 1) * stride]
        for x in range(0, wide, 2):
            seen.add(row[x * 3:x * 3 + 3])
    return seen


def main():
    out = os.path.abspath(sys.argv[1]) if len(sys.argv) > 1 else os.path.join(ROOT, 'build/worldmaplayers')
    pack = find_pack(sys.argv[2:])
    if not pack:
        raise SystemExit('run_worldmaplayerspreview: no cache found. Pack the engine, pass its '
                         'data/pack, or set DP_PACK.')
    javac = shutil.which('javac')
    java = shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_worldmaplayerspreview: needs javac and java on PATH')
    if sys.platform != 'win32' and not os.environ.get('DISPLAY') and not shutil.which('xvfb-run'):
        print('run_worldmaplayerspreview: no display and no xvfb-run, skipping')
        return 0

    work = tempfile.mkdtemp(prefix='worldmaplayers')
    try:
        sources = []
        for where in (SRC, LAUNCHER_SRC):
            for root, _dirs, files in os.walk(where):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        # The list goes in a file: a deep checkout's thousand paths are past what Windows allows
        # on one command line.
        listing = os.path.join(work, 'sources.txt')
        with open(listing, 'w', encoding='utf-8') as f:
            f.write('\n'.join('"%s"' % s.replace('\\', '/') for s in sources))
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes, '@' + listing],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_worldmaplayerspreview: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes,
                            '-d', classes, RENDER, PREVIEW, LAYERS, ACCESS], capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_worldmaplayerspreview: the preview does not compile')

        cmd = [java, '-Xmx2g', '-cp', classes, 'jagex2.client.WorldMapLayersPreview', pack, out]
        if sys.platform != 'win32' and not os.environ.get('DISPLAY'):
            cmd = ['xvfb-run', '-a'] + cmd
        r = subprocess.run(cmd, capture_output=True, text=True, cwd=work)
        for line in r.stdout.split('\n'):
            if line.strip():
                print(line)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            return 1

        bad = 0
        for name, least in SHOTS:
            path = os.path.join(out, name + '.png')
            if not os.path.exists(path):
                print('FAIL %s was not written' % name)
                bad = 1
                continue
            seen = colours(path)
            n = len(seen)
            if n < least:
                print('FAIL %s is blank or near it: %d colours, wanted %d'
                      % (name, n, least))
                bad = 1
            else:
                print('ok   %s: %d colours' % (name, n))
            if name == 'layers-lumbridge':
                for layer, rgb in sorted(LAYER_COLOURS.items()):
                    if bytes(rgb) in seen:
                        print('ok   %s shows the %s layer' % (name, layer))
                    else:
                        print('FAIL %s has no %s disc in it' % (name, layer))
                        bad = 1
            print('     -> ' + path)
        if not any(l.startswith('layers-tooltip tooltip: <html>') for l in r.stdout.split('\n')):
            print('FAIL the mouse over the Falador underwall tunnel found no tooltip')
            bad = 1
        return bad
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
