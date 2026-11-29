#!/usr/bin/env python3
"""Generates the Item identification and Item charges tables from the content.

    ItemIdentifications.java   obj id -> RuneLite's category, short name and medium name
    ItemChargeTable.java       obj id -> RuneLite's charge type and the charges in the id

WHERE EACH HALF COMES FROM. The names, abbreviations and charge counts are RuneLite's, from its
ItemIdentification and ItemWithCharge enums (runelite_items.py has them as data). The ids are this
game's: RuneLite names items by the game's own debug names, which are the names the content packs
its objs under in pack/obj.pack, so every RuneLite row is resolved by name and kept only when the
game has that obj. An item the game lacks is left out - nothing here is invented.

NOTES ARE IDENTIFIED TOO, as RuneLite's overlay canonicalises a noted item to the item before it
looks it up: every obj whose .obj says certlink=<an identified obj> gets that obj's label. Charges
are not - RuneLite's charge overlay looks the id up as it is, and a note has no charges.

EVERY CHARGE IS CHECKED against the content's display name where the name carries one: a row that
says amulet_of_glory_4 has four charges must be an obj called "...(4)". A disagreement fails the
run rather than ship a wrong number.

    python3 tools/items/make_item_tables.py [--check] [--content DIR] [--verbose]
"""
import argparse
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import runelite_items as rl  # noqa: E402  (after the sys.path line, necessarily)

ROOT = os.path.dirname(os.path.dirname(HERE))
OUT_DIR = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin')
OUT_ID = os.path.join(OUT_DIR, 'ItemIdentifications.java')
OUT_CHARGE = os.path.join(OUT_DIR, 'ItemChargeTable.java')
DEFAULT_CONTENT = os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

SECTION = re.compile(r'^\[([^\]]+)\]\s*$')


def read_objs(content):
    """{debugname: {'name': display, 'certlink': name}} over every .obj file under scripts/."""
    objs = {}
    for root, _dirs, files in os.walk(os.path.join(content, 'scripts')):
        for name in sorted(files):
            if not name.endswith('.obj'):
                continue
            current = None
            with open(os.path.join(root, name), encoding='utf-8', errors='replace') as f:
                for line in f:
                    line = line.strip()
                    m = SECTION.match(line)
                    if m:
                        current = objs.setdefault(m.group(1), {})
                        continue
                    if current is None or '=' not in line or line.startswith('//'):
                        continue
                    key, value = line.split('=', 1)
                    if key in ('name', 'certlink') and key not in current:
                        current[key] = value.strip()
    return objs


def read_ids(content):
    """{debugname: id} from pack/obj.pack."""
    ids = {}
    with open(os.path.join(content, 'pack', 'obj.pack'), encoding='utf-8') as f:
        for line in f:
            line = line.strip()
            if '=' not in line:
                continue
            num, name = line.split('=', 1)
            if num.isdigit():
                ids[name] = int(num)
    return ids


def content_name(runelite_name):
    """RuneLite's ItemID name as this content spells the same obj."""
    if runelite_name in rl.ALIASES:
        return rl.ALIASES[runelite_name]
    return runelite_name.lower().lstrip('_')


def java_string(text):
    return '"' + text.replace('\\', '\\\\').replace('"', '\\"') + '"'


def build(content):
    ids = read_ids(content)
    objs = read_objs(content)
    notes = {}
    for debug, props in objs.items():
        link = props.get('certlink')
        if link and debug in ids:
            notes.setdefault(link, []).append(ids[debug])

    missing = []
    problems = []

    # ---- identification
    type_index = {t: i for i, (t, _key) in enumerate(rl.ID_TYPES)}
    ident = {}
    for const, type_, med, short, names in rl.IDENTIFICATION:
        for rname in names:
            name = content_name(rname)
            if name not in ids:
                missing.append(('identification', const, rname))
                continue
            for obj in [ids[name]] + sorted(notes.get(name, [])):
                if obj in ident and ident[obj][0] != type_index[type_]:
                    problems.append('obj %d (%s) is in two categories' % (obj, name))
                label = name if obj == ids[name] else name + ' (note)'
                ident.setdefault(obj, (type_index[type_], short, med, label))

    # ---- charges
    charge_index = {t: i for i, (t, _key) in enumerate(rl.CHARGE_TYPES)}
    charges = {}
    for type_, rname, count in rl.CHARGES:
        name = content_name(rname)
        if name not in ids:
            missing.append(('charges', type_, rname))
            continue
        shown = objs.get(name, {}).get('name', '')
        m = re.search(r'\((\d+)\)\s*$', shown)
        if m and int(m.group(1)) != count:
            problems.append('%s is "%s" but RuneLite says %d' % (name, shown, count))
            continue
        charges[ids[name]] = (charge_index[type_], count, name)
    return ident, charges, missing, problems


def render_ident(ident):
    keys = sorted(ident)
    out = []
    out.append('package jagex2.client.plugin.builtin;')
    out.append('')
    out.append('/**')
    out.append(' * What Item identification writes on an item: RuneLite\'s category, short name and medium name,')
    out.append(' * by obj id.')
    out.append(' *')
    out.append(' * GENERATED by tools/items/make_item_tables.py from RuneLite\'s ItemIdentification table and the')
    out.append(' * content\'s pack/obj.pack and .obj files - do not hand-edit; regenerate instead.')
    out.append(' * ItemIdentificationTest runs the generator again with --check when the content repo is beside')
    out.append(' * this one. Notes carry the label of the item they are a note of, as RuneLite\'s do.')
    out.append(' *')
    out.append(' * %d objs.' % len(keys))
    out.append(' */')
    out.append('final class ItemIdentifications {')
    out.append('')
    out.append('\tprivate ItemIdentifications() {')
    out.append('\t}')
    out.append('')
    out.append('\t/** RuneLite\'s categories, in its order; TYPE indexes this. */')
    out.append('\tstatic final String[] TYPES = {')
    for t, _key in rl.ID_TYPES:
        out.append('\t\t%s,' % java_string(t))
    out.append('\t};')
    out.append('')
    out.append('\t/** Obj ids, ascending, for a binary search. */')
    out.append('\tstatic final int[] ID = {')
    for i in range(0, len(keys), 12):
        out.append('\t\t' + ' '.join('%d,' % n for n in keys[i:i + 12]))
    out.append('\t};')
    out.append('')
    out.append('\t/** Each obj\'s category, as an index into TYPES. */')
    out.append('\tstatic final byte[] TYPE = {')
    for i in range(0, len(keys), 24):
        out.append('\t\t' + ' '.join('%d,' % ident[n][0] for n in keys[i:i + 24]))
    out.append('\t};')
    out.append('')
    out.append('\t/** RuneLite\'s short names ("Identification type: Short"), one per obj, with the obj named. */')
    out.append('\tstatic final String[] SHORT = {')
    for n in keys:
        out.append('\t\t%s, // %d %s' % (java_string(ident[n][1]), n, ident[n][3]))
    out.append('\t};')
    out.append('')
    out.append('\t/** RuneLite\'s medium names ("Identification type: Medium"). */')
    out.append('\tstatic final String[] MEDIUM = {')
    for i in range(0, len(keys), 8):
        out.append('\t\t' + ' '.join('%s,' % java_string(ident[n][2]) for n in keys[i:i + 8]))
    out.append('\t};')
    out.append('')
    out.append('\t/** Where an obj is in the table, or -1 for one RuneLite does not identify. */')
    out.append('\tstatic int find(int objId) {')
    out.append('\t\tint at = java.util.Arrays.binarySearch(ID, objId);')
    out.append('\t\treturn at < 0 ? -1 : at;')
    out.append('\t}')
    out.append('}')
    out.append('')
    return '\n'.join(out)


def render_charges(charges):
    keys = sorted(charges)
    out = []
    out.append('package jagex2.client.plugin.builtin;')
    out.append('')
    out.append('/**')
    out.append(' * The charges an item keeps in its id - a glory(4), a games necklace(8), a 3-dose potion - by obj')
    out.append(' * id, with RuneLite\'s charge type for the setting that shows it.')
    out.append(' *')
    out.append(' * GENERATED by tools/items/make_item_tables.py from RuneLite\'s ItemWithCharge table and the')
    out.append(' * content\'s pack/obj.pack - do not hand-edit; regenerate instead. Every count was checked against')
    out.append(' * the "(N)" in the content\'s own name for the obj where it has one. ItemChargesTest runs the')
    out.append(' * generator again with --check when the content repo is beside this one.')
    out.append(' *')
    out.append(' * %d objs.' % len(keys))
    out.append(' */')
    out.append('final class ItemChargeTable {')
    out.append('')
    out.append('\tprivate ItemChargeTable() {')
    out.append('\t}')
    out.append('')
    out.append('\t/** RuneLite\'s charge types, in its order; TYPE indexes this. */')
    out.append('\tstatic final String[] TYPES = {')
    for t, _key in rl.CHARGE_TYPES:
        out.append('\t\t%s,' % java_string(t))
    out.append('\t};')
    out.append('')
    out.append('\t/** Obj ids, ascending, for a binary search. */')
    out.append('\tstatic final int[] ID = {')
    for i in range(0, len(keys), 12):
        out.append('\t\t' + ' '.join('%d,' % n for n in keys[i:i + 12]))
    out.append('\t};')
    out.append('')
    out.append('\t/** Each obj\'s charge type, as an index into TYPES. */')
    out.append('\tstatic final byte[] TYPE = {')
    for i in range(0, len(keys), 24):
        out.append('\t\t' + ' '.join('%d,' % charges[n][0] for n in keys[i:i + 24]))
    out.append('\t};')
    out.append('')
    out.append('\t/** The charges, one per obj, with the obj named. */')
    out.append('\tstatic final int[] CHARGES = {')
    for n in keys:
        out.append('\t\t%d, // %d %s' % (charges[n][1], n, charges[n][2]))
    out.append('\t};')
    out.append('')
    out.append('\t/** Where an obj is in the table, or -1 for one with no charges in its id. */')
    out.append('\tstatic int find(int objId) {')
    out.append('\t\tint at = java.util.Arrays.binarySearch(ID, objId);')
    out.append('\t\treturn at < 0 ? -1 : at;')
    out.append('\t}')
    out.append('}')
    out.append('')
    return '\n'.join(out)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--check', action='store_true', help='fail if the committed tables are out of date')
    ap.add_argument('--content', default=DEFAULT_CONTENT)
    ap.add_argument('--verbose', action='store_true', help='list the RuneLite items this game does not have')
    args = ap.parse_args()
    if not os.path.isfile(os.path.join(args.content, 'pack', 'obj.pack')):
        print('make_item_tables: no content at %s' % args.content)
        return 2

    ident, charges, missing, problems = build(args.content)
    if args.verbose:
        for kind, what, name in missing:
            print('  not in this game (%s): %s %s' % (kind, what, name))
    if problems:
        for p in problems:
            print('PROBLEM ' + p)
        return 1
    files = [(OUT_ID, render_ident(ident)), (OUT_CHARGE, render_charges(charges))]
    if args.check:
        stale = []
        for path, text in files:
            have = open(path, encoding='utf-8').read().replace('\r', '') if os.path.isfile(path) else ''
            if have != text:
                stale.append(os.path.basename(path))
        if stale:
            print('out of date: %s - rerun tools/items/make_item_tables.py' % ', '.join(stale))
            return 1
        print('%d identified objs and %d charged objs, up to date' % (len(ident), len(charges)))
        return 0
    for path, text in files:
        with open(path, 'w', encoding='utf-8', newline='\n') as f:
            f.write(text)
    print('wrote %d identified objs and %d charged objs (%d RuneLite names not in this game)'
          % (len(ident), len(charges), len(missing)))
    return 0


if __name__ == '__main__':
    sys.exit(main())
