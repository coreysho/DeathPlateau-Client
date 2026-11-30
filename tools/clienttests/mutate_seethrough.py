#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_seethroughtest.py (DeathPlateau-Bugs#131).

    python3 tools/clienttests/mutate_seethrough.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN - see mutate_guard.workspace.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
GFX = os.path.join(ROOT, 'src/main/java/jagex2/graphics')
PIX2D = os.path.join(GFX, 'Pix2D.java')
PIX32 = os.path.join(GFX, 'Pix32.java')
FONT = os.path.join(GFX, 'PixFont.java')
CLIENT = os.path.join(ROOT, 'src/main/java/jagex2/client/Client.java')
OVERLAY = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/OverlayGraphics.java')
RUNNER = os.path.join(HERE, 'run_seethroughtest.py')

MUTS = [
    (PIX2D, 'no share of the scene kept anywhere: every translucent draw over the scene is over black',
     '\t\treturn (under >>> 24) * invAlpha >> 8 << 24;', '\t\treturn 0;'),
    (PIX2D, 'the share kept whole, so a translucent box over the scene is not there at all',
     '\t\treturn (under >>> 24) * invAlpha >> 8 << 24;', '\t\treturn under & 0xFF000000;'),
    (PIX2D, 'a translucent fill over the scene blended with black',
     '\t\t\t\tdata[offset++] = rgb | seeThrough(d, invAlpha);', '\t\t\t\tdata[offset++] = rgb;'),
    (PIX2D, 'a translucent horizontal line over the scene blended with black',
     '\n\t\t\tdata[offset++] = rgb | seeThrough(d, invAlpha);', '\n\t\t\tdata[offset++] = rgb;'),
    (PIX2D, 'a translucent vertical line over the scene blended with black',
     '\t\t\tdata[offset] = rgb | seeThrough(d, invAlpha);', '\t\t\tdata[offset] = rgb;'),
    (PIX32, 'translucent sprites sign-extending a top byte into the frame again',
     '& 0xFF0000) >>> 8) | Pix2D.seeThrough(var16, var12);', '& 0xFF0000) >> 8) | Pix2D.seeThrough(var16, var12);'),
    (PIX32, 'a translucent sprite over the scene blended with black',
     '& 0xFF0000) >>> 8) | Pix2D.seeThrough(var16, var12);', '& 0xFF0000) >>> 8);'),
    (FONT, 'translucent text sign-extending a top byte into the frame again',
     '((arg6 & 0xFF00) * arg4 & 0xFF0000) >>> 8;', '((arg6 & 0xFF00) * arg4 & 0xFF0000) >> 8;'),
    (FONT, 'translucent text over the scene blended with black',
     '\t\t\t\t\t\t| Pix2D.seeThrough(var16, var13);', '\t\t\t\t\t\t| 0;'),
    (CLIENT, 'a modern-layout panel over the scene blended with black',
     'shifted back with >>> and not >>.\n\t\t\t\tint rb = ((a & 0xFF00FF) * alpha + (b & 0xFF00FF) * rest) >>> 8 & 0xFF00FF;\n'
     '\t\t\t\tint g = ((a & 0xFF00) * alpha + (b & 0xFF00) * rest) >>> 8 & 0xFF00;\n\t\t\t\tdst[to + col] = rb | g | Pix2D.seeThrough(b, rest);',
     'shifted back with >>> and not >>.\n\t\t\t\tint rb = ((a & 0xFF00FF) * alpha + (b & 0xFF00FF) * rest) >>> 8 & 0xFF00FF;\n'
     '\t\t\t\tint g = ((a & 0xFF00) * alpha + (b & 0xFF00) * rest) >>> 8 & 0xFF00;\n\t\t\t\tdst[to + col] = rb | g;'),
    (CLIENT, 'a scaled modern-layout panel over the scene blended with black',
     "blendRect's arithmetic exactly.\n\t\t\t\tint rb = ((a & 0xFF00FF) * alpha + (b & 0xFF00FF) * rest) >>> 8 & 0xFF00FF;\n"
     '\t\t\t\tint g = ((a & 0xFF00) * alpha + (b & 0xFF00) * rest) >>> 8 & 0xFF00;\n\t\t\t\tdst[to + col] = rb | g | Pix2D.seeThrough(b, rest);',
     "blendRect's arithmetic exactly.\n\t\t\t\tint rb = ((a & 0xFF00FF) * alpha + (b & 0xFF00FF) * rest) >>> 8 & 0xFF00FF;\n"
     '\t\t\t\tint g = ((a & 0xFF00) * alpha + (b & 0xFF00) * rest) >>> 8 & 0xFF00;\n\t\t\t\tdst[to + col] = rb | g;'),
    (OVERLAY, 'a plugin\'s java.awt.Color fill punching a hole in the picture',
     'Pix2D.fillRect(height, this.ty(y), colour & 0xFFFFFF, width, this.tx(x));', 'Pix2D.fillRect(height, this.ty(y), colour, width, this.tx(x));'),
    (OVERLAY, 'a plugin\'s java.awt.Color line punching a hole in the picture',
     'Pix2D.hline(this.tx(x), colour & 0xFFFFFF, this.ty(y), width);', 'Pix2D.hline(this.tx(x), colour, this.ty(y), width);'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('seethrough')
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
            print('  %-5s %-80s %s' % ('GREEN', why, 'NOT CAUGHT'))
            bad += 1
        elif fired:
            print('  %-5s %-80s %s' % ('red', why, 'caught by: ' + fired[0][:52]))
        else:
            print('  %-5s %-80s %s' % ('red', why,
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
