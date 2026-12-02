#!/usr/bin/env python3
"""Renders the Areas round's overlays to PNGs: Barrows, its door puzzle, God Wars and the house.

The real plugins draw through the real overlay pass onto a hand-painted background - a floor for
the scenes, the puzzle's three picks where barrows_puzzle.if puts them, and a stand-in for the
server's God Wars killcount panel with the plugin's suffix asked for as the client asks for it.
See AreasPreview.java for what is real in each picture and what is not.

Output goes to build/preview/. Needs a display, or xvfb-run.

    python3 tools/clienttests/run_areaspreview.py
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')
RES = os.path.join(ROOT, 'src/main/resources')
PREVIEWS = [os.path.join(HERE, 'AreasPreview.java'), os.path.join(HERE, 'PuzzlePreview.java')]

SHOTS = [('barrows', ['barrows']), ('barrows-puzzle', ['puzzle']), ('godwars', ['godwars']), ('poh', ['poh'])]


def unique_colours(path):
    """How many distinct colours a PNG holds, read with nothing but the standard library."""
    import struct
    import zlib
    with open(path, 'rb') as f:
        data = f.read()
    pos = 8
    width = height = 0
    raw = b''
    while pos < len(data):
        length, kind = struct.unpack('>I4s', data[pos:pos + 8])
        body = data[pos + 8:pos + 8 + length]
        if kind == b'IHDR':
            width, height = struct.unpack('>II', body[:8])
        elif kind == b'IDAT':
            raw += body
        pos += 12 + length
    pixels = zlib.decompress(raw)
    stride = width * 3
    seen = set()
    prev = bytearray(stride)
    i = 0
    for _y in range(height):
        kind = pixels[i]
        row = bytearray(pixels[i + 1:i + 1 + stride])
        i += 1 + stride
        for x in range(stride):
            a = row[x - 3] if x >= 3 else 0
            b = prev[x]
            c = prev[x - 3] if x >= 3 else 0
            if kind == 1:
                row[x] = (row[x] + a) & 0xFF
            elif kind == 2:
                row[x] = (row[x] + b) & 0xFF
            elif kind == 3:
                row[x] = (row[x] + (a + b) // 2) & 0xFF
            elif kind == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                row[x] = (row[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 0xFF
        for x in range(0, stride, 3):
            seen.add(bytes(row[x:x + 3]))
        prev = row
    return len(seen)


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_areaspreview: needs javac and java on PATH')
    work = tempfile.mkdtemp(prefix='areaspreview')
    fails = 0
    try:
        sources = []
        for where in (SRC, LAUNCHER_SRC):
            for root, _dirs, files in os.walk(where):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        # An argfile, because the source list is longer than a Windows command line.
        argfile = os.path.join(work, 'sources.txt')
        with open(argfile, 'w', encoding='utf-8') as f:
            for source in sources:
                f.write('"' + source.replace(os.sep, '/') + '"' + chr(10))
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes, '@' + argfile],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_areaspreview: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', work]
                           + PREVIEWS, capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_areaspreview: the preview does not compile')

        out_dir = os.path.join(ROOT, 'build', 'preview')
        os.makedirs(out_dir, exist_ok=True)
        cache = os.path.join(work, 'cache')
        os.makedirs(cache)
        launcher = []
        if not os.environ.get('DISPLAY') and os.name != 'nt':
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        for name, args in SHOTS:
            png = os.path.join(out_dir, name + '.png')
            r = subprocess.run(launcher + [java, '-Dlostcity.cachedir=' + cache,
                                           '-Duser.home=' + cache,
                                           '-cp', os.pathsep.join([classes, RES, work]),
                                           'jagex2.client.AreasPreview', png] + args,
                               capture_output=True, text=True, cwd=work)
            ok = r.returncode == 0 and os.path.exists(png)
            n = unique_colours(png) if ok else 0
            # The overlay fonts are one-bit masks, so a drawn picture is a handful of colours
            # rather than hundreds; a blank one is the background alone.
            ok = ok and n > 4
            print(('  ok   ' if ok else 'FAIL   ') + '%s rendered (%d colours) -> %s' % (name, n, png))
            if not ok:
                print(r.stderr[-1500:])
                fails += 1
    finally:
        shutil.rmtree(work, ignore_errors=True)
    print()
    print('ALL PASS' if not fails else '%d FAILED' % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
