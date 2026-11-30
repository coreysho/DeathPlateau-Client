#!/usr/bin/env python3
"""Writes the HD plugin's spell and projectile lights: which spot animations give light, and what kind.

The client knows a spot animation (a spell's flash, a projectile, a graphic on a tile) only by number;
its name is in DeathPlateau-Content's pack/spotanim.pack. This reads the names and sorts each by the
words in it - firestrike_travel is fire, ice_arrow_launch is ice, teleport_casting a teleport - into
the generated block of SpotAnimLights.java. Wind, water and earth give none, as in 117HD.

    python3 tools/hd/make_spotanim_lights.py           # write it
    python3 tools/hd/make_spotanim_lights.py --check   # exit 1 if it is out of date with the content
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
PACK = os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content', 'pack', 'spotanim.pack')
OUT = os.path.join(ROOT, 'src/gpu/java/jagex2/client/plugin/builtin/SpotAnimLights.java')

# a kind's letter, and the words (found anywhere in the name) that make it; first match wins
KINDS = [
    ('i', ['iban']),                                    # Iban's blast and bolt: dark, fiery red
    ('f', ['fire', 'flame', 'lava', 'magma', 'burn', 'blaze', 'inferno']),
    ('c', ['ice', 'frost', 'freez', 'blizzard']),
    ('t', ['teleport']),
    ('l', ['lightning', 'zap', 'thunder', 'electr']),
    ('h', ['heal', 'holy', 'bless']),
    ('a', ['acid', 'poison']),
    ('b', ['blood']),
    ('x', ['explod', 'explosion']),
    ('r', ['glow_red', 'glowred', 'red_glow']),
    ('u', ['glow_blue', 'glowblue', 'blue_glow']),
    ('g', ['glow_green', 'glowgreen', 'green_glow']),
]

def kind(name):
    n = name.lower()
    for letter, words in KINDS:
        if any(w in n for w in words):
            return letter
    if 'glow' in n:
        return 'w'                                      # a glow of no named colour: white
    return '.'


def table():
    names = {}
    with open(PACK, encoding='utf-8') as f:
        for line in f:
            m = re.match(r'(\d+)=(\S+)', line.strip())
            if m:
                names[int(m.group(1))] = m.group(2)
    size = max(names) + 1
    return ''.join(kind(names.get(i, '')) for i in range(size))


def block(kinds):
    rows = [kinds[i:i + 100] for i in range(0, len(kinds), 100)]
    body = '\n'.join('\t\t+ "%s"' % r for r in rows)
    return ('\t// do not hand-edit, regenerate: python3 tools/hd/make_spotanim_lights.py\n'
            '\tstatic final String KINDS = ""\n' + body + ';\n')


def main():
    if not os.path.isfile(PACK):
        print('make_spotanim_lights: no %s' % PACK)
        return 2
    want = block(table())
    text = open(OUT, encoding='utf-8').read()
    start = text.index('\t// do not hand-edit, regenerate')
    end = text.index(';\n', start) + 2
    if '--check' in sys.argv:
        if text[start:end] != want:
            print('make_spotanim_lights: OUT OF DATE - regenerate with python3 tools/hd/make_spotanim_lights.py')
            return 1
        print('make_spotanim_lights: up to date')
        return 0
    open(OUT, 'w', encoding='utf-8', newline='\n').write(text[:start] + want + text[end:])
    print('make_spotanim_lights: wrote %d spot animations, %d giving light' % (len(table()), sum(c != '.' for c in table())))
    return 0


if __name__ == '__main__':
    sys.exit(main())
