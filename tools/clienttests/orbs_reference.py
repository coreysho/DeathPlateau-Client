#!/usr/bin/env python3
"""Old School's own minimap orbs, drawn straight out of an Old School cache, beside the client's.

Nothing here comes from the client. The positions are read from interface 160 in the cache, the
sprites from index 8, the number's font from sprite 494 (p11_full) and its metrics from index 13,
and the arithmetic is client script 449's (the number, its colour and how much of the ball is
empty), written out again from the script rather than shared with StatusOrbs.java. So when the two
pictures agree pixel for pixel, the client is drawing what Old School draws.

    python3 tools/clienttests/orbs_reference.py CACHE BUILD_PREVIEW_DIR

Reads orbs-compare-bare.png (the fixed frame without the orbs), orbs-compare-client.png (with the
client's) and orbs-compare-values.txt that OrbsPreview writes, draws Old School's orbs on the bare
frame with the same values, and writes orbs-osrs-reference.png and orbs-compare.png (client | Old
School | the pixels that differ, in magenta | Old School's orbs on Old School's own minimap frame,
sprites 1037, 1182, 1038 and 1611 where interface 548 puts them), three times the size. Prints how
many differ and exits 1 if any do.

The cache is the flat layout tools/models/disk2flat.py writes (caches/osrs-2746).
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(os.path.dirname(HERE), 'art'))
import make_orbs  # noqa: E402  (group() and sprite(): the cache readers the PNGs were made with)

# 548.9 - the minimap's corner of the fixed screen - is at (516,4), and 160's root fills 548.25 at
# (0,0) in it (see StatusOrbs.java). Interface 548 is not read again here: its geometry is checked
# by OrbsTest against the cache's 548.21/.22/.23 positions printed in the report.
ROOT = (516, 4)

ORBS = ['hitpoints', 'prayer', 'run', 'special']
# The containers, and the sprites script 446/456/454/2792 picks for each state.
CONTAINER = {'hitpoints': 7, 'prayer': 18, 'run': 26, 'special': 34}
FILL = {'hitpoints': [1060, 1061, 1102], 'prayer': [1063, 1066], 'run': [1064, 1065], 'special': [1607, 1608]}
ICON = {'hitpoints': [1067, 1067, 1067], 'prayer': [1068, 1058], 'run': [1069, 1070], 'special': [1610, 1610]}


def read_flat_named(cache, index, name):
    h = 0
    for c in name:
        h = (h * 31 + ord(c)) & 0xFFFFFFFF
    cur = None
    with open(os.path.join(cache, '%d.flatcache' % index), 'rb') as fh:
        for line in fh:
            if line.startswith(b'id='):
                cur = int(line[3:])
            elif line.startswith(b'namehash=') and int(line[9:]) == h:
                return cur
    raise SystemExit('%s is not in index %d' % (name, index))


def archive(cache, index, gid):
    """The files of one group: {file id: bytes}."""
    ids = []
    found = False
    with open(os.path.join(cache, '%d.flatcache' % index), 'rb') as fh:
        for line in fh:
            if line.startswith(b'id='):
                if found:
                    break
                found = int(line[3:]) == gid
            elif found and line.startswith(b'file='):
                ids.append(int(line[5:].split(b'=')[0]))
    data = make_orbs.group(cache, index, gid)
    n = len(ids)
    if n <= 1:
        return {ids[0] if ids else 0: data}
    chunks = data[-1]
    tab = len(data) - 1 - chunks * n * 4
    out = [bytearray() for _ in range(n)]
    q = 0
    for _ in range(chunks):
        acc = 0
        for f in range(n):
            acc += int.from_bytes(data[tab:tab + 4], 'big', signed=True)
            tab += 4
            out[f] += data[q:q + acc]
            q += acc
    return {ids[i]: bytes(out[i]) for i in range(n)}


def component(b):
    """An if3 component's position and size: (x, y, w, h, parent)."""
    assert b[0] == 0xFF, 'not an if3 component'
    t = b[1]
    x = int.from_bytes(b[4:6], 'big', signed=True)
    y = int.from_bytes(b[6:8], 'big', signed=True)
    w = int.from_bytes(b[8:10], 'big')
    h = int.from_bytes(b[10:12], 'big', signed=(t == 9))
    parent = int.from_bytes(b[16:18], 'big')
    return x, y, w, h, parent


def font(cache):
    """p11_full: glyph masks with their bearings, the advances, and the ascent."""
    gid = read_flat_named(cache, 8, 'p11_full')
    b = make_orbs.group(cache, 8, gid)
    n = int.from_bytes(b[-2:], 'big')
    p = len(b) - 7 - n * 8 + 4
    pal = b[p] + 1
    p += 1

    def arr():
        nonlocal p
        v = [int.from_bytes(b[p + 2 * i:p + 2 * i + 2], 'big') for i in range(n)]
        p += 2 * n
        return v
    ox, oy, sw, sh = arr(), arr(), arr(), arr()
    q = 0
    glyphs = []
    for f in range(n):
        w, h = sw[f], sh[f]
        flags = b[q]
        q += 1
        idx = [0] * (w * h)
        order = [(y * w + x) for x in range(w) for y in range(h)] if flags & 1 else range(w * h)
        for k in order:
            idx[k] = b[q]
            q += 1
        if flags & 2:
            q += w * h
        glyphs.append((ox[f], oy[f], w, h, idx))
    m = make_orbs.group(cache, 13, read_flat_named(cache, 13, 'p11_full'))
    assert len(m) == 257, 'p11_full metrics are not the plain kind'
    del pal
    return glyphs, list(m[:256]), m[256]


def script449(value, maximum):
    """(text, empty rows, colour) as client script 449 has them."""
    if maximum <= 0:
        maximum = 1
    if value <= 0:
        value = 0
    text = str(value)
    if value > maximum:
        value = maximum
    empty = 26 * (maximum - value) // maximum
    half = maximum // 2

    def clamp(v):
        return max(0, min(255, v))
    if half <= 0:
        colour = 0x00FF00 if value >= maximum else 0xFF0000
    elif value > half:
        colour = clamp(255 - (255 * (value - half)) // half) << 16 | 255 << 8
    else:
        colour = 255 << 16 | clamp(value * 255 // half) << 8
    return text, empty, colour


def main():
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    cache, out = sys.argv[1], sys.argv[2]
    from PIL import Image

    values = {}
    crop = (0, 0)
    with open(os.path.join(out, 'orbs-compare-values.txt')) as fh:
        for line in fh:
            parts = line.split()
            if parts[0] == 'crop':
                crop = (int(parts[1]), int(parts[2]))
            else:
                values[parts[0]] = tuple(int(v) for v in parts[1:])
    bare = Image.open(os.path.join(out, 'orbs-compare-bare.png')).convert('RGB')
    client = Image.open(os.path.join(out, 'orbs-compare-client.png')).convert('RGB')
    W, H = bare.size
    px = [list(bare.getpixel((x, y))) for y in range(H) for x in range(W)]

    def put(fx, fy, rgb, a=256):
        x, y = fx - crop[0], fy - crop[1]
        if 0 <= x < W and 0 <= y < H:
            d = px[y * W + x]
            px[y * W + x] = [(rgb[i] * a + d[i] * (256 - a)) >> 8 for i in range(3)]

    def draw_sprite(sid, fx, fy, trans=0, rows=None):
        cw, ch, sx, sy, w, h, pix = make_orbs.sprite(make_orbs.group(cache, 8, sid))
        for j in range(h):
            if rows is not None and sy + j >= rows:
                continue  # clipped by its container, which is `rows` tall
            for i in range(w):
                c = pix[j * w + i]
                if c:
                    put(fx + sx + i, fy + sy + j, (c >> 16 & 255, c >> 8 & 255, c & 255), 256 - trans)

    comps = archive(cache, 3, 160)
    glyphs, adv, ascent = font(cache)
    top = min(g[1] for g in glyphs if g[3])
    bottom = max(g[1] + g[3] for g in glyphs)
    max_ascent, max_descent = ascent - top, bottom - ascent

    def orbs():
        for name in ORBS:
            draw_orb(name)

    def draw_orb(name):
        value, maximum, state = values[name]
        c = CONTAINER[name]
        cx, cy, _, _, _ = component(comps[c])
        fx, fy = ROOT[0] + cx, ROOT[1] + cy
        frame = component(comps[c + 1])        # the frame graphic
        text = component(comps[c + 3])         # the number
        fill = component(comps[c + 4])         # the fill
        words, empty, colour = script449(value, maximum)
        draw_sprite(1071, fx + frame[0], fy + frame[1])
        # AbstractFont.drawLines, one line, centred both ways, shadowed.
        tx, ty, tw, th, _ = text
        width = sum(adv[ord(ch)] for ch in words)
        x = fx + tx + (tw - width) // 2 if tw >= width else fx + tx - ((width - tw) // 2)
        base = fy + ty + (th - max_ascent - max_descent) // 2 + max_ascent
        for ch in words:
            gx, gy, gw, gh, mask = glyphs[ord(ch)]
            for shade, off in ((0x000000, 1), (colour, 0)):
                for j in range(gh):
                    for i in range(gw):
                        if mask[j * gw + i]:
                            put(x + gx + i + off, base - ascent + gy + j + off,
                                (shade >> 16 & 255, shade >> 8 & 255, shade & 255))
            x += adv[ord(ch)]
        # The fill (transparency 25), the empty ball clipped to its container, the icon.
        draw_sprite(FILL[name][state], fx + fill[0], fy + fill[1], trans=25)
        poisoned = 100 if name == 'hitpoints' and state > 0 else 0
        draw_sprite(1059, fx + fill[0], fy + fill[1], trans=poisoned, rows=empty)
        draw_sprite(ICON[name][state], fx + fill[0], fy + fill[1])

    orbs()
    ref = Image.new('RGB', (W, H))
    ref.putdata([tuple(p) for p in px])
    # The same orbs on Old School's own frame: 548.19 (1037) at (0,0), 548.23 (1182) at (29,0),
    # 548.20 (1038) against the right and 548.18 (1611) centred under it, all from 548.9 at (516,4).
    px[:] = [list(bare.getpixel((x, y))) for y in range(H) for x in range(W)]
    for sid, x, y in ((1037, 516, 4), (1182, 545, 4), (1038, 717, 4), (1611, 516, 160)):
        draw_sprite(sid, x, y)
    orbs()
    own = Image.new('RGB', (W, H))
    own.putdata([tuple(p) for p in px])
    ref.save(os.path.join(out, 'orbs-osrs-reference.png'))
    diff = Image.new('RGB', (W, H))
    differ = 0
    worst = 0
    dp = []
    for y in range(H):
        for x in range(W):
            a, b = client.getpixel((x, y)), ref.getpixel((x, y))
            d = max(abs(a[i] - b[i]) for i in range(3))
            if d:
                differ += 1
                worst = max(worst, d)
                dp.append((255, 0, 255))
            else:
                g = sum(a) // 6
                dp.append((g, g, g))
    diff.putdata(dp)
    gap = 4
    sheet = Image.new('RGB', (W * 4 + gap * 3, H), (255, 255, 255))
    sheet.paste(client, (0, 0))
    sheet.paste(ref, (W + gap, 0))
    sheet.paste(diff, (2 * (W + gap), 0))
    sheet.paste(own, (3 * (W + gap), 0))
    sheet = sheet.resize((sheet.width * 3, sheet.height * 3), Image.NEAREST)
    sheet.save(os.path.join(out, 'orbs-compare.png'))
    print('client vs Old School: %d pixels differ (worst by %d)' % (differ, worst))
    print('         -> ' + os.path.join(out, 'orbs-compare.png'))
    return 1 if differ else 0


if __name__ == '__main__':
    sys.exit(main())
