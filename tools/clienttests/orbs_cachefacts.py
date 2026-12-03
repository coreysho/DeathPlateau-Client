#!/usr/bin/env python3
"""What an Old School cache says about the minimap orbs, as plain lines for OrbsTest to check.

    python3 tools/clienttests/orbs_cachefacts.py CACHE

Prints, from the cache alone (nothing from the client):

    comp G.C X Y W H TYPE SPRITE TRANS   every component of interfaces 160 and 548 (if3 header)
    sprite ID W H HASH                   each orb sprite on its full canvas; HASH is h = h*31 + argb
                                         over every pixel, 0 where clear, as a Java int
    advance C N                          font 494 (p11_full)'s advance for each digit
    font ASCENT MAXASCENT MAXDESCENT
    script449 VALUE MAX TEXT EMPTY COLOUR  client script 449 RUN on those arguments by a small
                                         interpreter here, with proc 246 called as it calls it
    number VALUE MAX ROWS                the number as Old School draws it in a container: rows
                                         10 to 33, columns 0 to 26, joined by '/', each pixel
                                         '.' untouched, 's' its shadow, 'c' its colour

The cache is the flat layout tools/models/disk2flat.py writes (caches/osrs-2746).
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.join(os.path.dirname(HERE), 'art'))
import make_orbs  # noqa: E402
import orbs_reference  # noqa: E402

SPRITES = [1071, 1059, 1060, 1061, 1102, 1067, 1063, 1066, 1068, 1058, 1064, 1065, 1069, 1070, 1607, 1608, 1610]


def java_int(v):
    v &= 0xFFFFFFFF
    return v - (1 << 32) if v >= 1 << 31 else v


def if3(b):
    """The header of an if3 component, and a graphic's sprite and transparency."""
    t = b[1]
    x = int.from_bytes(b[4:6], 'big', signed=True)
    y = int.from_bytes(b[6:8], 'big', signed=True)
    w = int.from_bytes(b[8:10], 'big')
    h = int.from_bytes(b[10:12], 'big', signed=(t == 9))
    sprite, trans = -1, 0
    if t == 5:
        p = 19
        sprite = int.from_bytes(b[p:p + 4], 'big', signed=True)
        trans = b[p + 7]
    return t, x, y, w, h, sprite, trans


def script(cache, sid):
    b = make_orbs.group(cache, 12, sid)
    sw = int.from_bytes(b[-2:], 'big')
    end = len(b) - 2 - sw - 16
    n = int.from_bytes(b[end:end + 4], 'big')
    counts = [int.from_bytes(b[end + 4 + 2 * k:end + 6 + 2 * k], 'big') for k in range(6)]
    p = b.index(0) + 1
    ops = []
    for _ in range(n):
        op = int.from_bytes(b[p:p + 2], 'big')
        p += 2
        if op == 3:
            e = b.index(0, p)
            v = b[p:e].decode('latin1')
            p = e + 1
        elif op < 100 and op not in (21, 38, 39):
            v = int.from_bytes(b[p:p + 4], 'big', signed=True)
            p += 4
        else:
            v = b[p]
            p += 1
        ops.append((op, v))
    return ops, counts[0], counts[3]


def run(cache, sid, args, seen):
    """Runs a client script on int arguments. Only the instructions 449 and 246 use."""
    ops, locals_n, args_n = script(cache, sid)
    loc = list(args) + [0] * (locals_n - len(args))
    stack = []
    strings = []
    pc = 0
    while True:
        op, v = ops[pc]
        if op == 0:
            stack.append(v)
        elif op == 33:
            stack.append(loc[v])
        elif op == 34:
            loc[v] = stack.pop()
        elif op == 6:
            pc += v
        elif op in (7, 8, 9, 10, 31, 32):
            b2 = stack.pop()
            a = stack.pop()
            if {7: a != b2, 8: a == b2, 9: a < b2, 10: a > b2, 31: a <= b2, 32: a >= b2}[op]:
                pc += v
        elif op == 21:
            return stack
        elif op == 40:
            sub_ops, sub_locals, sub_args = script(cache, v)
            a = stack[len(stack) - sub_args:]
            del stack[len(stack) - sub_args:]
            stack += run(cache, v, a, seen)
        elif op in (4001, 4002, 4003, 4015):
            b2 = stack.pop()
            a = stack.pop()
            if op == 4001:
                stack.append(a - b2)
            elif op == 4002:
                stack.append(java_int(a * b2))
            elif op == 4003:
                q = abs(a) // abs(b2)
                stack.append(q if (a >= 0) == (b2 >= 0) else -q)
            else:
                stack.append(a | b2)
        elif op == 4106:
            strings.append(str(stack.pop()))
        elif op == 2112:
            stack.pop()
            seen['text'] = strings.pop()
        elif op == 2001:
            comp = stack.pop()
            stack.pop()
            stack.pop()
            h = stack.pop()
            w = stack.pop()
            seen['size'] = (w, h)
            del comp
        elif op == 2101:
            stack.pop()
            seen['colour'] = stack.pop()
        else:
            raise SystemExit('script %d: instruction %d is not one this runs' % (sid, op))
        pc += 1


def main():
    cache = sys.argv[1]
    for gid in (160, 548):
        for cid, b in sorted(orbs_reference.archive(cache, 3, gid).items()):
            if b and b[0] == 0xFF:
                t, x, y, w, h, sprite, trans = if3(b)
                print('comp %d.%d %d %d %d %d %d %d %d' % (gid, cid, x, y, w, h, t, sprite, trans))
    for sid in SPRITES:
        cw, ch, sx, sy, w, h, px = make_orbs.sprite(make_orbs.group(cache, 8, sid))
        canvas = [0] * (cw * ch)
        for j in range(h):
            for i in range(w):
                c = px[j * w + i]
                if c:
                    canvas[(sy + j) * cw + sx + i] = c
        hsh = 0
        for c in canvas:
            hsh = (hsh * 31 + c) & 0xFFFFFFFF
        print('sprite %d %d %d %d' % (sid, cw, ch, java_int(hsh)))
    glyphs, adv, ascent = orbs_reference.font(cache)
    for c in '0123456789':
        print('advance %s %d' % (c, adv[ord(c)]))
    top = min(g[1] for g in glyphs if g[3])
    bottom = max(g[1] + g[3] for g in glyphs)
    print('font %d %d %d' % (ascent, ascent - top, bottom - ascent))
    pairs = [(v, m) for m in (1, 2, 3, 10, 70, 99, 100) for v in range(-2, m + 3)] + [(5, 0), (0, 0), (150, 99)]
    for v, m in pairs:
        seen = {}
        run(cache, 449, [1, 2, v, m], seen)
        print('script449 %d %d %s %d %d' % (v, m, seen['text'], seen['size'][1], seen['colour']))
    # The number: 160.10's box, laid out as AbstractFont.drawLines lays one line centred both
    # ways, the shadow a pixel down and right first (orbs_reference.py draws it the same way).
    _, tx, ty, tw, th, _, _ = if3(orbs_reference.archive(cache, 3, 160)[10])
    max_ascent, max_descent = ascent - top, bottom - ascent
    for v, m in ((0, 99), (7, 99), (40, 99), (99, 99), (105, 99), (31, 70), (100, 100)):
        text = run_text(cache, v, m)
        grid = {}
        width = sum(adv[ord(ch)] for ch in text)
        x = tx + (tw - width) // 2
        base = ty + (th - max_ascent - max_descent) // 2 + max_ascent
        for ch in text:
            gx, gy, gw, gh, mask = glyphs[ord(ch)]
            for mark, off in (('s', 1), ('c', 0)):
                for j in range(gh):
                    for i in range(gw):
                        if mask[j * gw + i]:
                            grid[(x + gx + i + off, base - ascent + gy + j + off)] = mark
            x += adv[ord(ch)]
        assert all(0 <= px < 27 and 10 <= py < 34 for px, py in grid), 'the number left the box'
        rows = '/'.join(''.join(grid.get((px, py), '.') for px in range(27)) for py in range(10, 34))
        print('number %d %d %s' % (v, m, rows))


def run_text(cache, v, m):
    seen = {}
    run(cache, 449, [1, 2, v, m], seen)
    return seen['text']


if __name__ == '__main__':
    main()
