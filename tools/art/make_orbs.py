#!/usr/bin/env python3
"""Lifts Old School's minimap orb sprites out of an OSRS cache, into the client's resources.

The status orbs (StatusOrbs.java) are drawn from these, one PNG per sprite, under
src/main/resources/deathplateau/orbs/. The PNGs are committed, so a build never needs the OSRS
cache; run this only to regenerate them:

    python3 tools/art/make_orbs.py ../caches/osrs-2746
    python3 tools/art/make_orbs.py ../caches/osrs-2746 --sheet /tmp/orbs-sheet.png   # to look at

The cache is the "flat" layout tools/models/disk2flat.py writes (one N.flatcache text file per
index); index 8 is the sprites. Nothing else in the cache is read.

WHICH SPRITES. The ids are RuneLite's SpriteID.MINIMAP_ORB_* constants, and each one was checked
by rendering it (--sheet) rather than trusted by name. The same ids are what interface 160 (the
minimap orbs) and its scripts hang on the orbs: 446 (hitpoints), 82/456 (prayer), 447/454 (run)
and 2069 (special attack) set the fill and icon sprites; 449 sizes the empty part and colours the
number.

ALPHA IS KEPT. An OSRS sprite can carry an alpha byte per pixel after its palette indices (flag 2);
the orb frame's rim and the balls' edges are anti-aliased that way. A flat colour key would leave
a hard grey fringe round every orb, so the PNGs are RGBA and the client blends them itself.
"""
import argparse
import base64
import bz2
import gzip
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(ROOT, 'src/main/resources/deathplateau/orbs')

# file name -> (sprite id, RuneLite's name for it). The order is the sheet's.
SPRITES = [
    ('frame', 1071, 'MINIMAP_ORB_FRAME'),
    ('empty', 1059, 'MINIMAP_ORB_EMPTY'),
    ('hitpoints', 1060, 'MINIMAP_ORB_HITPOINTS'),
    ('hitpoints_poison', 1061, 'MINIMAP_ORB_HITPOINTS_POISON'),
    ('hitpoints_venom', 1102, 'MINIMAP_ORB_HITPOINTS_VENOM'),
    ('hitpoints_icon', 1067, 'MINIMAP_ORB_HITPOINTS_ICON'),
    ('prayer', 1063, 'MINIMAP_ORB_PRAYER'),
    ('prayer_active', 1066, 'MINIMAP_ORB_PRAYER_ACTIVATED'),
    ('prayer_icon', 1068, 'MINIMAP_ORB_PRAYER_ICON'),
    ('prayer_icon_active', 1058, 'MINIMAP_ORB_PRAYER_ICON_ACTIVATED'),
    ('run', 1064, 'MINIMAP_ORB_RUN'),
    ('run_active', 1065, 'MINIMAP_ORB_RUN_ACTIVATED'),
    ('walk_icon', 1069, 'MINIMAP_ORB_WALK_ICON'),
    ('run_icon', 1070, 'MINIMAP_ORB_RUN_ICON'),
    ('special', 1607, 'MINIMAP_ORB_SPECIAL'),
    ('special_active', 1608, 'MINIMAP_ORB_SPECIAL_ACTIVATED'),
    ('special_icon', 1610, 'MINIMAP_ORB_SPECIAL_ICON'),
]


def group(cache, index, gid):
    """One group of one index out of a flat cache, decompressed."""
    path = os.path.join(cache, '%d.flatcache' % index)
    found = None
    with open(path, 'rb') as fh:
        for line in fh:
            if line.startswith(b'id='):
                found = int(line[3:]) == gid
            elif found and line.startswith(b'contents='):
                d = base64.b64decode(line[9:].strip())
                break
        else:
            sys.exit('sprite %d is not in %s' % (gid, path))
    comp, clen = d[0], int.from_bytes(d[1:5], 'big')
    if comp == 0:
        return d[5:5 + clen]
    dlen = int.from_bytes(d[5:9], 'big')
    payload = d[9:9 + clen]
    if comp == 1:
        return bz2.decompress(b'BZh1' + payload)[:dlen]
    if comp == 2:
        return gzip.decompress(payload)[:dlen]
    sys.exit('sprite %d: compression %d is not handled here' % (gid, comp))


def sprite(b):
    """The first frame of a sprite group: (canvas w, canvas h, x, y, w, h, [ARGB]).

    The trailer is read from the end (count, canvas size, palette size, the four per-frame arrays),
    then the palette before it; the pixels run from the start, a flag byte then an index per pixel,
    then an alpha byte per pixel if flag 2 is set. Every count must land exactly, or this refuses.
    """
    n = int.from_bytes(b[-2:], 'big')
    p = len(b) - 7 - n * 8

    def g2():
        nonlocal p
        p += 2
        return int.from_bytes(b[p - 2:p], 'big')

    cw, ch = g2(), g2()
    pal_n = b[p] + 1
    p += 1
    ox = [g2() for _ in range(n)]
    oy = [g2() for _ in range(n)]
    sw = [g2() for _ in range(n)]
    sh = [g2() for _ in range(n)]
    head = len(b) - 7 - n * 8
    pp = head - (pal_n - 1) * 3
    palette = [0] + [int.from_bytes(b[pp + 3 * i:pp + 3 * i + 3], 'big') or 1 for i in range(pal_n - 1)]
    w, h = sw[0], sh[0]
    flags = b[0]
    q = 1
    idx = [0] * (w * h)
    order = [(y * w + x) for x in range(w) for y in range(h)] if flags & 1 else range(w * h)
    for k in order:
        idx[k] = b[q]
        q += 1
    alpha = [255] * (w * h)
    if flags & 2:
        for k in order:
            alpha[k] = b[q]
            q += 1
    px = []
    for k in range(w * h):
        if idx[k] == 0:
            px.append(0)
        else:
            px.append((alpha[k] << 24) | palette[idx[k]])
    return cw, ch, ox[0], oy[0], w, h, px


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('cache', help='an OSRS cache in the flat layout (caches/osrs-2746)')
    ap.add_argument('--out', default=OUT)
    ap.add_argument('--sheet', help='also write every sprite side by side, four times the size')
    a = ap.parse_args()
    from PIL import Image

    os.makedirs(a.out, exist_ok=True)
    images = []
    for name, gid, rl in SPRITES:
        cw, ch, x, y, w, h, px = sprite(group(a.cache, 8, gid))
        # On its full canvas, so the offsets the cache gives are kept and every orb sprite lines
        # up with the interface's 26x26 (or 57x34) box the way the game draws it.
        img = Image.new('RGBA', (cw, ch), (0, 0, 0, 0))
        for j in range(h):
            for i in range(w):
                c = px[j * w + i]
                if c:
                    img.putpixel((x + i, y + j), (c >> 16 & 255, c >> 8 & 255, c & 255, c >> 24 & 255))
        img.save(os.path.join(a.out, name + '.png'))
        images.append(img)
        print('%-20s %5d  %-36s %dx%d' % (name, gid, rl, cw, ch))
    if a.sheet:
        cell = 60
        sheet = Image.new('RGBA', (cell * len(images), cell), (40, 40, 40, 255))
        for i, img in enumerate(images):
            sheet.alpha_composite(img, (i * cell + (cell - img.width) // 2, (cell - img.height) // 2))
        sheet = sheet.resize((sheet.width * 4, sheet.height * 4), Image.NEAREST)
        sheet.save(a.sheet)
        print('sheet', a.sheet)


if __name__ == '__main__':
    main()
