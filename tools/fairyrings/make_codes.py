#!/usr/bin/env python3
"""Generates FairyRingCodes.java from the content's fairy ring scripts.

WHAT IT READS, all under scripts/areas/area_lostcity in DeathPlateau-Content:

  configs/fairy_rings.enum      the letters on each dial, in the order the dial turns
  configs/fairy_rings.constant  ^fairy_code_xxx = <six bits>  // where it goes
  scripts/fairy_rings.rs2       the [if_button,fairy_rings:enter_box] switch: which codes go anywhere
  pack/interface.pack           the packed ids of the window, its letters and its arrows

ONLY A CODE THE SWITCH ANSWERS IS LISTED. A constant with no case behind it is a code that hums
and does nothing in game, and a list that offered it would be offering a teleport that is not
there. The reverse - a case with no constant - cannot compile in the content, so it is not checked.

EVERY CODE IS CHECKED AGAINST ITS OWN LETTERS. fairy_rings.constant says the code is
dial1 + dial2 * 4 + dial3 * 16 in turning order, and has once already carried two encodings that
disagreed (see the long note in that file). So each constant is recomputed from its name through
the enum and a mismatch stops the generator rather than shipping a list that dials the wrong code.

THE IDS ARE PACKED IDS. fairy_rings.if is hand-written, so its component ids are whatever the
content's packer assigned and move when it renumbers. Reading them out of interface.pack is what
keeps a dial click aimed at the arrow it means.

    python3 tools/fairyrings/make_codes.py [--check] [--content DIR]
"""
import argparse
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin/FairyRingCodes.java')
DEFAULT_CONTENT = os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')
AREA = 'scripts/areas/area_lostcity'

COMPONENTS = ['letter1', 'letter2', 'letter3', 'left1', 'left2', 'left3',
              'right1', 'right2', 'right3', 'enter_box']


class Stale(Exception):
    pass


def lines_of(content, rel):
    path = os.path.join(content, rel)
    with open(path, encoding='utf-8') as f:
        return [(i + 1, l.rstrip('\r\n')) for i, l in enumerate(f)]


def read_dials(content):
    """['ADCB', 'ILKJ', 'PSRQ'], each in the order its dial turns."""
    dials = {}
    current = None
    for _n, line in lines_of(content, AREA + '/configs/fairy_rings.enum'):
        m = re.match(r'\[fairy_dial(\d)\]\s*$', line.strip())
        if m:
            current = int(m.group(1))
            dials[current] = {}
            continue
        m = re.match(r'val=(\d+),([A-Z])\s*$', line.strip())
        if m and current is not None:
            dials[current][int(m.group(1))] = m.group(2)
    out = []
    for d in (1, 2, 3):
        if d not in dials or sorted(dials[d]) != [0, 1, 2, 3]:
            raise Stale('fairy_rings.enum: dial %d does not read four letters 0-3' % d)
        out.append(''.join(dials[d][i] for i in range(4)))
    return out


def read_codes(content):
    """code -> (value, description, line number in the constant file)."""
    codes = {}
    for n, line in lines_of(content, AREA + '/configs/fairy_rings.constant'):
        m = re.match(r'\^fairy_code_([a-z]{3})\s*=\s*(\d+)\s*//\s*(.+?)\s*$', line)
        if m:
            codes[m.group(1).upper()] = (int(m.group(2)), m.group(3), n)
    return codes


def read_switch(content):
    """code -> (target, line number) for every case of the ENTER switch."""
    cases = {}
    for n, line in lines_of(content, AREA + '/scripts/fairy_rings.rs2'):
        m = re.match(r'\s*case \^fairy_code_([a-z]{3})\s*:\s*@(\w+)(?:\(\^(\w+)\))?;', line)
        if m:
            cases[m.group(1).upper()] = (m.group(3) or m.group(2), n)
    return cases


def read_interfaces(content):
    out = {}
    for _n, line in lines_of(content, 'pack/interface.pack'):
        if '=' in line:
            num, name = line.strip().split('=', 1)
            out[name] = int(num)
    return out


def place(description):
    """(where, what it needs) from a constant's comment: 'the Myreque's cave, gated on X'."""
    needs = ''
    m = re.match(r'(.+?),\s*gated on (.+)$', description)
    if m:
        description, needs = m.group(1), m.group(2)
    if description.lower().startswith('the '):
        description = description[4:]
    return description[:1].upper() + description[1:], needs


def value_of(code, dials):
    total = 0
    for i, letter in enumerate(code):
        at = dials[i].find(letter)
        if at < 0:
            return -1
        total += at << (2 * i)
    return total


def read(content):
    dials = read_dials(content)
    codes = read_codes(content)
    cases = read_switch(content)
    ifs = read_interfaces(content)
    if not codes or not cases:
        raise Stale('read %d codes and %d switch cases - the patterns have gone stale'
                    % (len(codes), len(cases)))
    rows = []
    for code in sorted(cases):
        if code not in codes:
            raise Stale('fairy_rings.rs2 dials %s but fairy_rings.constant has no such code' % code)
        value, description, line = codes[code]
        if value_of(code, dials) != value:
            raise Stale('%s is %d in fairy_rings.constant:%d but its letters spell %d'
                        % (code, value, line, value_of(code, dials)))
        where, needs = place(description)
        rows.append((code, value, where, needs, line, cases[code][1]))
    window = ifs.get('fairy_rings')
    coms = {}
    for name in COMPONENTS:
        full = 'fairy_rings:' + name
        if full not in ifs:
            raise Stale('interface.pack has no %s' % full)
        coms[name] = ifs[full]
    if window is None:
        raise Stale('interface.pack has no fairy_rings')
    return dials, rows, window, coms


def jstr(s):
    return '"' + s.replace('\\', '\\\\').replace('"', '\\"') + '"'


def render(dials, rows, window, coms):
    o = []
    o.append('package jagex2.client.plugin.builtin;')
    o.append('')
    o.append('/**')
    o.append(' * Every fairy ring code that goes somewhere, and the ids of the dial that dials it.')
    o.append(' *')
    o.append(' * GENERATED by tools/fairyrings/make_codes.py from DeathPlateau-Content\'s')
    o.append(' * scripts/areas/area_lostcity (fairy_rings.enum, fairy_rings.constant, the ENTER switch in')
    o.append(' * fairy_rings.rs2) and pack/interface.pack - do not hand-edit; regenerate instead.')
    o.append(' * FairyRingsTest runs the generator again with --check when the content repo is beside')
    o.append(' * this one, so a ring added there and not here is a failing test rather than a missing row.')
    o.append(' *')
    o.append(' * A code is listed only when the switch answers it; every other code "hums for a moment,')
    o.append(' * and settles" in game (fairy_rings.rs2, the case default), so offering it would be')
    o.append(' * offering a teleport that is not there.')
    o.append(' *')
    o.append(' * %d codes.' % len(rows))
    o.append(' */')
    o.append('public final class FairyRingCodes {')
    o.append('')
    o.append('\tprivate FairyRingCodes() {')
    o.append('\t}')
    o.append('')
    o.append('\t/** The fairy ring window, as the main interface the client has open. */')
    o.append('\tpublic static final int WINDOW = %d;' % window)
    o.append('')
    o.append('\t/** The letter on each dial, which the server writes with if_settext. */')
    o.append('\tpublic static final int[] LETTER = { %d, %d, %d };'
             % (coms['letter1'], coms['letter2'], coms['letter3']))
    o.append('')
    o.append('\t/** Each dial\'s left arrow: one letter back in DIALS order (fairy_ring_turn -1). */')
    o.append('\tpublic static final int[] LEFT = { %d, %d, %d };'
             % (coms['left1'], coms['left2'], coms['left3']))
    o.append('')
    o.append('\t/** Each dial\'s right arrow: one letter on in DIALS order (fairy_ring_turn +1). */')
    o.append('\tpublic static final int[] RIGHT = { %d, %d, %d };'
             % (coms['right1'], coms['right2'], coms['right3']))
    o.append('')
    o.append('\t/** The lever. Pressing it is the player\'s; nothing in the plugin sends it. */')
    o.append('\tpublic static final int ENTER = %d;' % coms['enter_box'])
    o.append('')
    o.append('\t/** The four letters on each dial, in the order a right arrow turns them. */')
    o.append('\tpublic static final String[] DIALS = { %s };' % ', '.join(jstr(d) for d in dials))
    o.append('')
    o.append('\t/** The codes, alphabetical. */')
    o.append('\tpublic static final String[] CODE = {')
    for i in range(0, len(rows), 10):
        o.append('\t\t' + ' '.join(jstr(r[0]) + ',' for r in rows[i:i + 10]))
    o.append('\t};')
    o.append('')
    o.append('\t/** Where each one goes, from the comment on its line in fairy_rings.constant. */')
    o.append('\tpublic static final String[] PLACE = {')
    for r in rows:
        o.append('\t\t%s, // fairy_rings.constant:%d' % (jstr(r[2]), r[4]))
    o.append('\t};')
    o.append('')
    o.append('\t/** What else a code asks of you, or "" for the ring alone (Fairytale Part I). */')
    o.append('\tpublic static final String[] NEEDS = {')
    for r in rows:
        o.append('\t\t%s, // fairy_rings.rs2:%d' % (jstr(r[3]), r[5]))
    o.append('\t};')
    o.append('}')
    return '\n'.join(o) + '\n'


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--check', action='store_true', help='fail if the file is out of date')
    ap.add_argument('--content', default=DEFAULT_CONTENT)
    args = ap.parse_args()

    if not os.path.isdir(args.content):
        print('make_codes: no content repo at %s' % args.content)
        return 2                      # not a failure: the content is simply not here
    try:
        dials, rows, window, coms = read(args.content)
    except Stale as why:
        print('make_codes: %s' % why)
        return 1
    want = render(dials, rows, window, coms)
    if args.check:
        have = ''
        if os.path.exists(OUT):
            with open(OUT, encoding='utf-8', newline='') as f:
                have = f.read().replace('\r\n', '\n')
        if have == want:
            print('make_codes: up to date (%d codes)' % len(rows))
            return 0
        print('make_codes: OUT OF DATE - %d codes in the content, regenerate with' % len(rows))
        print('  python3 tools/fairyrings/make_codes.py')
        return 1
    with open(OUT, 'w', encoding='utf-8', newline='\n') as f:
        f.write(want)
    print('make_codes: wrote %d codes to %s' % (len(rows), os.path.relpath(OUT, ROOT)))
    return 0


if __name__ == '__main__':
    sys.exit(main())
