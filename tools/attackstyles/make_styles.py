#!/usr/bin/env python3
"""Generates AttackStyleTable.java - which combat tab, which button, which style, which skills - from the content.

The client is told two things about how you fight: WHICH COMBAT TAB the server put in the first
side tab (IF_SETTAB; ~update_weapon_category picks it from the weapon's category), and %com_mode,
the style index that tab highlights (varp com_mode, transmit=yes). Everything between those two
numbers and "Aggressive (Strength)" is content, and all of it is read here, from
../DeathPlateau-Content:

  - THE TABS: skill_combat/scripts/player/player_attackstyles.rs2, [proc,update_weapon_category].
    Each `case <categories> :` names the tab it shows (~weapon_category_tab_attack(..., <tab>, ...),
    and the chinchompa's own tab inside the thrown case); `case default` and an empty or members'
    hand on a free world show [proc,weapon_category_tab_attack_unarmed]'s tab.
  - THE STYLE ROWS: skill_combat/scripts/combat.rs2, [proc,combat_get_weapon_style_data]: category
    -> dbrow, and the combat_style_table dbrows (skill_combat/configs/combat.dbrow, skill_hunter's
    hunter_weapons.dbrow): the dbrow's damagestyle list, one per %com_mode. Every category a tab is
    shown for must give the SAME damagestyles, or the tab would mean two things and this stops.
  - THE DAMAGESTYLES: skill_combat/configs/combat_damagestyles.constant.
  - WHAT EACH TRAINS: combat.rs2 [proc,give_combat_experience], the switch the game itself awards
    experience by (its ordinary branch, not the tutorial's or the Black Knight Titan's). Hitpoints is
    left out: every style trains it, and the owner's rule is that no plugin shows hitpoints.
  - THE BUTTONS: each tab's .if. A style button is the component whose script is
    `pushvar,com_mode` / `eq,N` - the very test that lights it up for mode N. The tab must have a
    button for every row the dbrow has, and none for a row it does not.
  - WHAT A BUTTON IS DRAWN AS: in 474's tabs a style is a button, an icon and a caption that are
    siblings rather than children. So "a button's parts" are every component whose centre lies
    inside the button's rectangle, worked out from the .if's own x/y/layer geometry. The same for
    Auto Retaliate. These are what Remove warned styles and Hide auto retaliate stop drawing.
  - THE IDS: pack/interface.pack, and com_mode's varp id from pack/varp.pack.

    python3 tools/attackstyles/make_styles.py [--check] [--content DIR]
"""
import argparse
import glob
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin/AttackStyleTable.java')
DEFAULT_CONTENT = os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

STYLES_PROC = 'scripts/skill_combat/scripts/player/player_attackstyles.rs2'
COMBAT_RS2 = 'scripts/skill_combat/scripts/combat.rs2'
DAMAGESTYLES = 'scripts/skill_combat/configs/combat_damagestyles.constant'

# What each damagestyle is called on screen: the constant's own last word, except the two magic
# ones, which the constants call "normal" and "defensive" and RuneLite's Attack Styles calls
# Casting and Defensive casting. Ranged's three keep the content's words, which are also the words
# on the bow tab's buttons (Accurate, Rapid, Longrange).
NAMES = {
    'style_magic_normal': 'Casting',
    'style_magic_defensive': 'Defensive casting',
}

# The skills the plugin can warn about, in RuneLite's order, by the content's stat names.
SKILLS = ['attack', 'strength', 'defence', 'ranged', 'magic']


def where(rel, text, at):
    return '%s:%d' % (rel, text.count('\n', 0, at) + 1)


def read_pack(path):
    """name -> id from a pack file's 'id=name' lines."""
    ids = {}
    for line in open(path, encoding='utf-8'):
        m = re.match(r'(\d+)=(\S+)\s*$', line.strip())
        if m:
            ids[m.group(2)] = int(m.group(1))
    return ids


def proc_body(text, name):
    """The text of one [proc,name] up to the next script header, and where it starts."""
    m = re.search(r'^\[proc,%s\][^\n]*\n' % re.escape(name), text, re.M)
    if not m:
        raise SystemExit('make_styles: no [proc,%s]' % name)
    end = re.search(r'^\[', text[m.end():], re.M)
    return text[m.end():m.end() + end.start() if end else len(text)], m.start()


def read_damagestyles(content):
    styles = {}
    for line in open(os.path.join(content, DAMAGESTYLES), encoding='utf-8'):
        m = re.match(r'\^(style_\w+)\s*=\s*(\d+)', line.strip())
        if m:
            styles[m.group(1)] = int(m.group(2))
    return styles


def read_experience(content, styles):
    """damagestyle constant -> [skill names], from give_combat_experience's ordinary branch."""
    text = open(os.path.join(content, COMBAT_RS2), encoding='utf-8').read()
    body, start = proc_body(text, 'give_combat_experience')
    # The last `} else {` is the branch after the tutorial's: the one every ordinary fight takes.
    at = body.rfind('} else {')
    if at < 0:
        raise SystemExit('make_styles: give_combat_experience has no ordinary branch any more')
    trains = {}
    current = []
    for line in body[at:].split('\n'):
        line = line.strip()
        m = re.match(r'case (.+?) :', line)
        if m:
            current = [s.strip().lstrip('^') for s in m.group(1).split(',')]
            for s in current:
                if s != 'default':
                    trains.setdefault(s, [])
            continue
        m = re.match(r'stat_advance\((\w+),', line)
        if m and current:
            for s in current:
                if s != 'default' and m.group(1) not in trains[s]:
                    trains[s].append(m.group(1))
    missing = [s for s in styles if not trains.get(s)]
    if missing:
        raise SystemExit('make_styles: give_combat_experience trains nothing for %s' % missing)
    return trains, where(COMBAT_RS2, text, start)


def read_rows(content):
    """dbrow name -> {'styles': [damagestyle constant names]} for every combat_style_table row."""
    rows = {}
    for path in sorted(glob.glob(os.path.join(content, 'scripts', '**', '*.dbrow'), recursive=True)):
        current = None
        is_style = False
        for line in open(path, encoding='utf-8', errors='replace'):
            line = line.strip()
            m = re.match(r'\[(\w+)\]$', line)
            if m:
                current = m.group(1)
                is_style = False
                continue
            if line == 'table=combat_style_table' and current:
                is_style = True
                rows[current] = {'styles': []}
            m = re.match(r'data=damagestyle,\^(\w+)$', line)
            if m and is_style:
                rows[current]['styles'].append(m.group(1))
    return rows


def read_category_rows(content):
    """weapon category -> dbrow, from combat_get_weapon_style_data; 'default' for the rest."""
    text = open(os.path.join(content, COMBAT_RS2), encoding='utf-8').read()
    body, start = proc_body(text, 'combat_get_weapon_style_data')
    out = {}
    for m in re.finditer(r'case ([\w, ]+?) : return\((\w+)\)', body):
        for cat in m.group(1).split(','):
            out[cat.strip()] = m.group(2)
    m = re.search(r'oc_members\(\$weapon\) = true\)\) \{\s*return\((\w+)\)', body)
    if not m:
        raise SystemExit('make_styles: combat_get_weapon_style_data no longer starts with the empty-hand row')
    out['(empty hand)'] = m.group(1)
    if 'default' not in out:
        raise SystemExit('make_styles: combat_get_weapon_style_data has no default row')
    return out, where(COMBAT_RS2, text, start)


def read_tabs(content):
    """weapon category -> [combat tab interface names], from ~update_weapon_category."""
    text = open(os.path.join(content, STYLES_PROC), encoding='utf-8').read()
    body, start = proc_body(text, 'update_weapon_category')
    unarmed_body, _ = proc_body(text, 'weapon_category_tab_attack_unarmed')
    m = re.search(r'if_settab\((\w+), 0\)', unarmed_body)
    if not m:
        raise SystemExit('make_styles: weapon_category_tab_attack_unarmed sets no tab')
    unarmed = m.group(1)
    tabs = {'(empty hand)': [unarmed]}
    switch = body.find('switch_category (oc_category($obj))')
    if switch < 0:
        raise SystemExit('make_styles: update_weapon_category no longer switches on the category')
    current = None
    for line in body[switch:].split('\n')[1:]:
        stripped = line.strip()
        m = re.match(r'case ([\w, ]+?) :(.*)$', stripped)
        if m:
            current = [c.strip() for c in m.group(1).split(',')]
            rest = m.group(2)
        elif current is not None and line.startswith('        '):
            rest = stripped           # inside a case's own block, the chinchompa's branch
        else:
            continue
        found = re.findall(r'~weapon_category_tab_attack\(\w+:\w+, (\w+),', rest)
        if '~weapon_category_tab_attack_unarmed' in rest:
            found.append(unarmed)
        for tab in found:
            for c in current:
                tabs.setdefault(c, [])
                if tab not in tabs[c]:
                    tabs[c].append(tab)
    return tabs, where(STYLES_PROC, text, start)


def find_if(content, name):
    found = glob.glob(os.path.join(content, 'scripts', '**', name + '.if'), recursive=True)
    if len(found) != 1:
        raise SystemExit('make_styles: %d files called %s.if' % (len(found), name))
    return found[0]


def read_if(path):
    """component name -> its properties, and the names in file order."""
    coms = {}
    order = []
    current = None
    for line in open(path, encoding='utf-8', errors='replace'):
        line = line.strip()
        m = re.match(r'\[(\w+)\]$', line)
        if m:
            current = m.group(1)
            coms[current] = {}
            order.append(current)
            continue
        if current and '=' in line and not line.startswith('//'):
            k, v = line.split('=', 1)
            coms[current].setdefault(k, v)
    return coms, order


def rect(coms, name):
    """x, y, width, height of a component in the tab's own coordinates, through its layers."""
    x = y = 0
    at = name
    seen = set()
    while at and at not in seen:
        seen.add(at)
        x += int(coms[at].get('x', 0))
        y += int(coms[at].get('y', 0))
        at = coms[at].get('layer')
    return x, y, int(coms[name].get('width', 0)), int(coms[name].get('height', 0))


def parts(coms, order, owner):
    """The owner and every other non-layer component whose centre is inside its rectangle."""
    ox, oy, ow, oh = rect(coms, owner)
    out = [owner]
    for name in order:
        if name == owner or coms[name].get('type') == 'layer':
            continue
        x, y, w, h = rect(coms, name)
        cx, cy = x + w // 2, y + h // 2
        if ox <= cx < ox + ow and oy <= cy < oy + oh:
            out.append(name)
    return out


def read(content):
    styles = read_damagestyles(content)
    trains, trains_at = read_experience(content, styles)
    rows = read_rows(content)
    category_rows, rows_at = read_category_rows(content)
    tabs, tabs_at = read_tabs(content)
    com_ids = read_pack(os.path.join(content, 'pack/interface.pack'))
    varps = read_pack(os.path.join(content, 'pack/varp.pack'))
    if 'com_mode' not in varps:
        raise SystemExit('make_styles: no com_mode in pack/varp.pack')

    # tab -> the damagestyles every category shown on it gives, which must agree.
    by_tab = {}
    for cat, tab_list in sorted(tabs.items()):
        row = category_rows.get(cat, category_rows['default'])
        if row not in rows:
            raise SystemExit('make_styles: category %s -> %s, which is no combat_style_table row' % (cat, row))
        for tab in tab_list:
            entry = by_tab.setdefault(tab, {'styles': rows[row]['styles'], 'cats': [], 'rows': set()})
            if entry['styles'] != rows[row]['styles']:
                raise SystemExit('make_styles: the %s tab means two things - %s gives %s, %s gave %s'
                                 % (tab, cat, rows[row]['styles'], entry['cats'], entry['styles']))
            entry['cats'].append(cat)
            entry['rows'].add(row)

    out = []
    for tab in sorted(by_tab, key=lambda t: com_ids.get(t, 1 << 30)):
        if tab not in com_ids:
            raise SystemExit('make_styles: no interface id for %s' % tab)
        path = find_if(content, tab)
        rel = os.path.relpath(path, content).replace('\\', '/')
        coms, order = read_if(path)
        buttons = {}
        for name in order:
            com = coms[name]
            if com.get('script1op1') == 'pushvar,com_mode':
                m = re.match(r'eq,(\d+)$', com.get('script1', ''))
                if not m:
                    raise SystemExit('make_styles: %s:%s tests com_mode some other way' % (tab, name))
                mode = int(m.group(1))
                if mode in buttons:
                    raise SystemExit('make_styles: %s has two buttons for mode %d' % (tab, mode))
                buttons[mode] = name
        n = len(by_tab[tab]['styles'])
        if sorted(buttons) != list(range(n)):
            raise SystemExit('make_styles: %s has buttons for modes %s but its row has %d styles'
                             % (tab, sorted(buttons), n))
        modes = []
        for mode in range(n):
            style = by_tab[tab]['styles'][mode]
            button = buttons[mode]
            names = parts(coms, order, button)
            modes.append({
                'style': styles[style], 'button': button,
                'option': coms[button].get('option', ''),
                'parts': [com_ids['%s:%s' % (tab, p)] for p in names],
                'part_names': names,
            })
        retaliate_names = parts(coms, order, 'auto_retaliate') if 'auto_retaliate' in coms else []
        out.append({'tab': tab, 'id': com_ids[tab], 'where': rel, 'modes': modes,
                    'cats': by_tab[tab]['cats'],
                    'retaliate': [com_ids['%s:%s' % (tab, p)] for p in retaliate_names],
                    'retaliate_names': retaliate_names})

    names = []
    skills = []
    for style, value in sorted(styles.items(), key=lambda kv: kv[1]):
        names.append((value, NAMES.get(style, style.split('_')[-1].capitalize()), style))
        skills.append([SKILLS.index(s) for s in trains[style] if s in SKILLS])
        unknown = [s for s in trains[style] if s not in SKILLS and s != 'hitpoints']
        if unknown:
            raise SystemExit('make_styles: %s trains %s, which the plugin has no switch for' % (style, unknown))
    if [v for v, _n, _s in names] != list(range(len(names))):
        raise SystemExit('make_styles: the damagestyle constants are no longer 0..%d' % (len(names) - 1))
    return {'tabs': out, 'names': names, 'skills': skills, 'com_mode': varps['com_mode'],
            'trains_at': trains_at, 'rows_at': rows_at, 'tabs_at': tabs_at}


def render(t):
    def q(s):
        return '"' + s.replace('\\', '\\\\').replace('"', '\\"') + '"'

    def ints(xs):
        return '{ ' + ', '.join(str(x) for x in xs) + ' }'

    lines = [
        'package jagex2.client.plugin.builtin;',
        '',
        '/**',
        ' * Which combat tab is which, what each of its buttons is, and what each style trains.',
        ' *',
        ' * GENERATED by tools/attackstyles/make_styles.py from the content - do not hand-edit;',
        ' * regenerate instead. AttackStylesTest runs it again with --check when the content repo is',
        ' * beside this one, so a tab, a button or a style changed there and not here fails.',
        ' *',
        ' * Read from: the tabs, ' + t['tabs_at'] + ' (~update_weapon_category);',
        ' * the style rows, ' + t['rows_at'] + ' and the combat_style_table dbrows;',
        ' * what each style trains, ' + t['trains_at'] + ' (hitpoints left out, see the generator);',
        ' * the buttons, each tab\'s own .if (the component lit by pushvar,com_mode / eq,N).',
        ' */',
        'final class AttackStyleTable {',
        '',
        '\tprivate AttackStyleTable() {',
        '\t}',
        '',
        '\t/** %com_mode (pack/varp.pack): the style the combat tab has highlighted, transmit=yes. */',
        '\tstatic final int VARP_COM_MODE = %d;' % t['com_mode'],
        '',
        '\t/** The skills a style can train; STYLE_SKILLS holds indices into this. */',
        '\tstatic final String[] SKILL_NAMES = { ' + ', '.join(q(s.capitalize()) for s in SKILLS) + ' };',
        '',
        '\t/** Each damagestyle\'s name, by its value in skill_combat/configs/combat_damagestyles.constant. */',
        '\tstatic final String[] STYLE_NAME = {',
    ]
    lines += ['\t\t%s, // %d ^%s' % (q(n), v, s) for v, n, s in t['names']]
    lines += ['\t};', '', '\t/** What each damagestyle trains, as SKILL_NAMES indices (give_combat_experience). */',
              '\tstatic final int[][] STYLE_SKILLS = {']
    lines += ['\t\t%s, // ^%s' % (ints(sk), t['names'][i][2]) for i, sk in enumerate(t['skills'])]
    lines += ['\t};', '', '\t/** The combat tabs, by interface id (pack/interface.pack). */', '\tstatic final int[] TAB = {']
    lines += ['\t\t%d, // %s, %s' % (tab['id'], tab['tab'], tab['where']) for tab in t['tabs']]
    lines += ['\t};', '', '\t/** [tab][%com_mode]: the damagestyle that mode is. */', '\tstatic final int[][] STYLE = {']
    for tab in t['tabs']:
        lines.append('\t\t%s, // %s: %s; shown for %s' % (ints(m['style'] for m in tab['modes']), tab['tab'],
                     ', '.join(m['option'] for m in tab['modes']), ', '.join(tab['cats'])))
    lines += ['\t};', '', '\t/** [tab][%com_mode]: the button\'s own word (its option=). */',
              '\tstatic final String[][] BUTTON = {']
    for tab in t['tabs']:
        lines.append('\t\t{ %s },' % ', '.join(q(m['option']) for m in tab['modes']))
    lines += ['\t};', '', '\t/** [tab][%com_mode]: the button and everything drawn inside it - its icon, its caption. */',
              '\tstatic final int[][][] PARTS = {']
    for tab in t['tabs']:
        lines.append('\t\t{ // %s' % tab['tab'])
        for m in tab['modes']:
            lines.append('\t\t\t%s, // %s' % (ints(m['parts']), ' '.join(m['part_names'])))
        lines.append('\t\t},')
    lines += ['\t};', '', '\t/** [tab]: the Auto Retaliate button and the words drawn on it. */',
              '\tstatic final int[][] AUTO_RETALIATE = {']
    lines += ['\t\t%s, // %s' % (ints(tab['retaliate']), ' '.join(tab['retaliate_names'])) for tab in t['tabs']]
    lines += [
        '\t};',
        '',
        '\t/** Where an interface is in TAB, or -1 for one that is not a combat tab. */',
        '\tstatic int indexOf(int interfaceId) {',
        '\t\tfor (int i = 0; i < TAB.length; i++) {',
        '\t\t\tif (TAB[i] == interfaceId) {',
        '\t\t\t\treturn i;',
        '\t\t\t}',
        '\t\t}',
        '\t\treturn -1;',
        '\t}',
        '}',
    ]
    return '\n'.join(lines) + '\n'


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--check', action='store_true', help='fail if the file is out of date')
    ap.add_argument('--content', default=DEFAULT_CONTENT)
    args = ap.parse_args()
    if not os.path.isdir(args.content):
        print('make_styles: no content repo at %s' % args.content)
        return 2                      # not a failure: the content is simply not here
    table = read(args.content)
    if not table['tabs']:
        print('make_styles: read no combat tabs at all - the patterns have gone stale')
        return 1
    want = render(table)
    if args.check:
        have = open(OUT, encoding='utf-8').read() if os.path.exists(OUT) else ''
        if have.replace('\r\n', '\n') == want:
            print('make_styles: up to date (%d tabs)' % len(table['tabs']))
            return 0
        print('make_styles: OUT OF DATE - %d tabs in the content, regenerate with' % len(table['tabs']))
        print('  python3 tools/attackstyles/make_styles.py')
        return 1
    with open(OUT, 'w', encoding='utf-8', newline='\n') as f:
        f.write(want)
    print('make_styles: wrote %d tabs to %s' % (len(table['tabs']), os.path.relpath(OUT, ROOT)))
    return 0


if __name__ == '__main__':
    sys.exit(main())
