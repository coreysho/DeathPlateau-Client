#!/usr/bin/env python3
"""Generates AmmoItems.java - where the ammo is, what counts as thrown, what a blowpipe says - from the content.

RuneLite's Ammo plugin shows the ammo slot, unless the weapon in your hand is its own ammo. Which
slot is which, which weapons are thrown and how a blowpipe reports its darts are all content, and
all of it is read here, from ../DeathPlateau-Content:

  - THE WORN EQUIPMENT: login.rs2's inv_transmit(worn, <component>) names the component the
    client is sent the worn items in; its id is in pack/interface.pack. The slots are the inv's own
    indices, which are the wearpos constants (scripts/player/configs/equip.constant):
    ^wearpos_rhand for the weapon and ^wearpos_quiver for the ammo.
  - THROWN WEAPONS: every obj whose category is one of the two the thrown combat tab is shown
    for - the categories ~update_weapon_category sends to combat_thrown (and the chinchompa's tab)
    in skill_combat/scripts/player/player_attackstyles.rs2 - AND that is stackable, so the hand
    holds a pile that runs down as it is thrown. That is RuneLite's own rule (a stackable weapon is
    the ammo), here read off the content's configs rather than assumed.
  - WEAPONS THAT HOLD THEIR AMMO: the objs in those categories that are NOT stackable, which today
    are the two toxic blowpipes. Their darts are the player's (toxic_blowpipe/configs/blowpipe.varp)
    and are only told to the client by the Check message (toxic_blowpipe/scripts/blowpipe.rs2,
    [proc,blowpipe_check]) unless those varps are transmit=yes. The darts it takes are the enum
    blowpipe_darts (toxic_blowpipe/configs/blowpipe.enum), with their names and ids.
  - THE MESSAGES that mean "no darts in it", each checked to be in the content word for word.

    python3 tools/ammo/make_ammo.py [--check] [--content DIR]
"""
import argparse
import glob
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin/AmmoItems.java')
DEFAULT_CONTENT = os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

LOGIN = 'scripts/login_logout/scripts/login.rs2'
EQUIP = 'scripts/player/configs/equip.constant'
STYLES_PROC = 'scripts/skill_combat/scripts/player/player_attackstyles.rs2'
BLOWPIPE_RS2 = 'scripts/toxic_blowpipe/scripts/blowpipe.rs2'
BLOWPIPE_VARP = 'scripts/toxic_blowpipe/configs/blowpipe.varp'
BLOWPIPE_ENUM = 'scripts/toxic_blowpipe/configs/blowpipe.enum'

# The tabs a thrown weapon is shown: the categories that reach them are the thrown categories.
THROWN_TABS = ('combat_thrown', 'combat_chinchompa')

# The lines that mean the blowpipe in your hand has no darts left, and the file each is in.
EMPTY_MESSAGES = [
    ('scripts/toxic_blowpipe/scripts/blowpipe_combat.rs2', 'Your blowpipe contains no darts.'),
    ('scripts/toxic_blowpipe/scripts/blowpipe_combat.rs2', 'Your blowpipe has run out of scales and darts.'),
    (BLOWPIPE_RS2, 'You uncharge the blowpipe.'),
]


def read_pack(path):
    ids = {}
    for line in open(path, encoding='utf-8'):
        m = re.match(r'(\d+)=(\S+)\s*$', line.strip())
        if m:
            ids[m.group(2)] = int(m.group(1))
    return ids


def line_of(text, at):
    return text.count('\n', 0, at) + 1


def read_text(content, rel):
    return open(os.path.join(content, rel), encoding='utf-8', errors='replace').read()


def read_objs(content):
    """obj debugname -> {props, where}, from every .obj file; a name defined twice is an error."""
    objs = {}
    for path in sorted(glob.glob(os.path.join(content, 'scripts', '**', '*.obj'), recursive=True)):
        rel = os.path.relpath(path, content).replace('\\', '/')
        current = None
        for number, line in enumerate(open(path, encoding='utf-8', errors='replace'), 1):
            line = line.strip()
            m = re.match(r'\[(.+)\]$', line)
            if m:
                current = m.group(1)
                if current in objs:
                    raise SystemExit('make_ammo: %s is configured twice (%s, %s:%d)'
                                     % (current, objs[current]['where'], rel, number))
                objs[current] = {'props': {}, 'where': '%s:%d' % (rel, number)}
                continue
            if current and '=' in line and not line.startswith('//'):
                k, v = line.split('=', 1)
                objs[current]['props'].setdefault(k, v)
    return objs


def thrown_categories(content):
    text = read_text(content, STYLES_PROC)
    m = re.search(r'^\[proc,update_weapon_category\][^\n]*\n', text, re.M)
    if not m:
        raise SystemExit('make_ammo: no [proc,update_weapon_category]')
    end = re.search(r'^\[', text[m.end():], re.M)
    body = text[m.end():m.end() + (end.start() if end else len(text))]
    cats = []
    current = None
    for line in body.split('\n'):
        stripped = line.strip()
        c = re.match(r'case ([\w, ]+?) :(.*)$', stripped)
        if c:
            current = [x.strip() for x in c.group(1).split(',')]
            rest = c.group(2)
        elif current is not None and line.startswith('        '):
            rest = stripped
        else:
            continue
        for tab in re.findall(r'~weapon_category_tab_attack\(\w+:\w+, (\w+),', rest):
            if tab in THROWN_TABS:
                cats += [x for x in current if x not in cats]
    if not cats:
        raise SystemExit('make_ammo: no category reaches %s any more' % ' or '.join(THROWN_TABS))
    return cats, '%s:%d' % (STYLES_PROC, line_of(text, m.start()))


def read(content):
    obj_ids = read_pack(os.path.join(content, 'pack/obj.pack'))
    com_ids = read_pack(os.path.join(content, 'pack/interface.pack'))
    varp_ids = read_pack(os.path.join(content, 'pack/varp.pack'))

    login = read_text(content, LOGIN)
    m = re.search(r'inv_transmit\(worn, (\w+:\w+)\)', login)
    if not m or m.group(1) not in com_ids:
        raise SystemExit('make_ammo: login.rs2 no longer transmits worn to a component this pack knows')
    worn = {'name': m.group(1), 'id': com_ids[m.group(1)], 'where': '%s:%d' % (LOGIN, line_of(login, m.start()))}

    equip = read_text(content, EQUIP)
    slots = {}
    for name in ('wearpos_rhand', 'wearpos_quiver'):
        s = re.search(r'^\^%s = (\d+)' % name, equip, re.M)
        if not s:
            raise SystemExit('make_ammo: no ^%s in %s' % (name, EQUIP))
        slots[name] = (int(s.group(1)), '%s:%d' % (EQUIP, line_of(equip, s.start())))

    cats, cats_at = thrown_categories(content)
    objs = read_objs(content)
    thrown, holders = [], []
    for name, obj in objs.items():
        props = obj['props']
        if props.get('category') not in cats or 'certlink' in props:
            continue
        if name not in obj_ids:
            raise SystemExit('make_ammo: %s has no id in pack/obj.pack' % name)
        row = {'id': obj_ids[name], 'debug': name, 'name': props.get('name', name), 'where': obj['where']}
        (thrown if props.get('stackable') == 'yes' else holders).append(row)
    thrown.sort(key=lambda r: r['id'])
    holders.sort(key=lambda r: r['id'])

    # The blowpipe's report: "Darts: <name> x <n>. Scales: ..." or "Darts: None. Scales: ...".
    pipe = read_text(content, BLOWPIPE_RS2)
    check = re.search(r'^\[proc,blowpipe_check\]', pipe, re.M)
    if not check:
        raise SystemExit('make_ammo: no [proc,blowpipe_check]')
    body = pipe[check.end():check.end() + 1200]
    none = re.search(r'def_string \$darts = "(\w+)";', body)
    each = re.search(r'\$darts = "<oc_name\(%blowpipe_dart_type\)>( x )<~misc_commas\(%blowpipe_darts\)>";', body)
    said = re.search(r'mes\("(Darts: )<\$darts>(\. Scales: )', body)
    if not (none and each and said):
        raise SystemExit('make_ammo: blowpipe_check no longer says "Darts: <name> x <n>. Scales: ..."')
    check_at = '%s:%d' % (BLOWPIPE_RS2, line_of(pipe, check.start()))

    for rel, words in EMPTY_MESSAGES:
        if 'mes("%s")' % words not in read_text(content, rel):
            raise SystemExit('make_ammo: %s no longer says "%s"' % (rel, words))

    enum = read_text(content, BLOWPIPE_ENUM)
    e = re.search(r'^\[blowpipe_darts\]\n(.*?)(?:\n\n|\n\[|\Z)', enum, re.M | re.S)
    if not e:
        raise SystemExit('make_ammo: no [blowpipe_darts] enum')
    darts = []
    for d in re.findall(r'^val=(\w+),', e.group(1), re.M):
        if d not in obj_ids or d not in objs:
            raise SystemExit('make_ammo: blowpipe dart %s has no obj' % d)
        darts.append({'id': obj_ids[d], 'debug': d, 'name': objs[d]['props'].get('name', d)})

    varp_text = read_text(content, BLOWPIPE_VARP)
    sent = True
    for v in ('blowpipe_darts', 'blowpipe_dart_type'):
        block = re.search(r'^\[%s\]\n(.*?)(?:\n\n|\n\[|\n//|\Z)' % v, varp_text, re.M | re.S)
        if not block or v not in varp_ids:
            raise SystemExit('make_ammo: no varp %s' % v)
        if 'transmit=yes' not in block.group(1):
            sent = False

    return {
        'worn': worn, 'slots': slots, 'cats': cats, 'cats_at': cats_at,
        'thrown': thrown, 'holders': holders, 'darts': darts,
        'check': (said.group(1), each.group(1), said.group(2), none.group(1)), 'check_at': check_at,
        'empty': EMPTY_MESSAGES, 'varps': (varp_ids['blowpipe_darts'], varp_ids['blowpipe_dart_type']),
        'sent': sent,
    }


def render(t):
    def q(s):
        return '"' + s.replace('\\', '\\\\').replace('"', '\\"') + '"'

    prefix, sep, end, none = t['check']
    lines = [
        'package jagex2.client.plugin.builtin;',
        '',
        '/**',
        ' * Where the ammo is, which weapons are their own ammo, and what a blowpipe says about its darts.',
        ' *',
        ' * GENERATED by tools/ammo/make_ammo.py from the content - do not hand-edit; regenerate',
        ' * instead. AmmoTest runs it again with --check when the content repo is beside this one.',
        ' */',
        'final class AmmoItems {',
        '',
        '\tprivate AmmoItems() {',
        '\t}',
        '',
        '\t/** The component the worn equipment is sent to (%s, %s). */' % (t['worn']['name'], t['worn']['where']),
        '\tstatic final int WORN = %d;' % t['worn']['id'],
        '',
        '\t/** The weapon slot, ^wearpos_rhand (%s). */' % t['slots']['wearpos_rhand'][1],
        '\tstatic final int SLOT_WEAPON = %d;' % t['slots']['wearpos_rhand'][0],
        '',
        '\t/** The ammo slot, ^wearpos_quiver (%s). */' % t['slots']['wearpos_quiver'][1],
        '\tstatic final int SLOT_AMMO = %d;' % t['slots']['wearpos_quiver'][0],
        '',
        '\t/**',
        '\t * Stackable weapons in the thrown categories (%s, from %s): a' % (', '.join(t['cats']), t['cats_at']),
        '\t * pile in the hand that is thrown one at a time. Sorted, for a binary search.',
        '\t */',
        '\tstatic final int[] THROWN = {',
    ]
    lines += ['\t\t%d, // %s (%s)' % (r['id'], r['name'], r['debug']) for r in t['thrown']]
    lines += [
        '\t};',
        '',
        '\t/** Weapons in those categories that are not stackable: they hold their darts inside. Sorted. */',
        '\tstatic final int[] HOLDS_DARTS = {',
    ]
    lines += ['\t\t%d, // %s (%s, %s)' % (r['id'], r['name'], r['debug'], r['where']) for r in t['holders']]
    lines += [
        '\t};',
        '',
        '\t/** The darts a blowpipe takes (enum blowpipe_darts), by id, with their names. */',
        '\tstatic final int[] DART = {',
    ]
    lines += ['\t\t%d, // %s' % (d['id'], d['debug']) for d in t['darts']]
    lines += ['\t};', '', '\tstatic final String[] DART_NAME = {']
    lines += ['\t\t%s,' % q(d['name']) for d in t['darts']]
    lines += [
        '\t};',
        '',
        '\t/** The Check message (%s): "%s<name>%s<n>%s..." or "%s%s%s...". */'
        % (t['check_at'], prefix, sep, end, prefix, none, end),
        '\tstatic final String CHECK_PREFIX = %s;' % q(prefix),
        '\tstatic final String CHECK_COUNT = %s;' % q(sep),
        '\tstatic final String CHECK_END = %s;' % q(end),
        '\tstatic final String CHECK_NONE = %s;' % q(none),
        '',
        '\t/** Lines that mean the blowpipe holds no darts now. */',
        '\tstatic final String[] EMPTY = {',
    ]
    lines += ['\t\t%s, // %s' % (q(words), rel) for rel, words in t['empty']]
    lines += [
        '\t};',
        '',
        '\t/** The player\'s %blowpipe_darts and %blowpipe_dart_type (pack/varp.pack). */',
        '\tstatic final int VARP_DARTS = %d;' % t['varps'][0],
        '\tstatic final int VARP_DART_TYPE = %d;' % t['varps'][1],
        '',
        '\t/**',
        '\t * Whether the content sends those two varps (transmit=yes in toxic_blowpipe/configs/blowpipe.varp).',
        '\t * While it does not, the client only learns the darts from the Check message.',
        '\t */',
        '\tstatic final boolean DARTS_SENT = %s;' % ('true' if t['sent'] else 'false'),
        '}',
    ]
    return '\n'.join(lines) + '\n'


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--check', action='store_true', help='fail if the file is out of date')
    ap.add_argument('--content', default=DEFAULT_CONTENT)
    args = ap.parse_args()
    if not os.path.isdir(args.content):
        print('make_ammo: no content repo at %s' % args.content)
        return 2
    table = read(args.content)
    if not table['thrown']:
        print('make_ammo: read no thrown weapons at all - the patterns have gone stale')
        return 1
    want = render(table)
    if args.check:
        have = open(OUT, encoding='utf-8').read() if os.path.exists(OUT) else ''
        if have.replace('\r\n', '\n') == want:
            print('make_ammo: up to date (%d thrown weapons)' % len(table['thrown']))
            return 0
        print('make_ammo: OUT OF DATE - %d thrown weapons in the content, regenerate with' % len(table['thrown']))
        print('  python3 tools/ammo/make_ammo.py')
        return 1
    with open(OUT, 'w', encoding='utf-8', newline='\n') as f:
        f.write(want)
    print('make_ammo: wrote %d thrown weapons to %s' % (len(table['thrown']), os.path.relpath(OUT, ROOT)))
    return 0


if __name__ == '__main__':
    sys.exit(main())
