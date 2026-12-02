#!/usr/bin/env python3
"""Generates ItemStatTable.java - what eating, drinking or wearing an item does - from the content.

WHERE EACH PART COMES FROM, all in ../DeathPlateau-Content:

  - WHAT A FOOD OR POTION DOES: the consume_table rows (player/configs/consumption/*.dbrow and any
    other .dbrow that says table=consume_table). ~consume_effect_apply (player/scripts/consumption/
    effects/scripts/consume_effects.rs2) finds the eaten obj's row and runs, in this order, every
    stat_change (a positive one is stat_boost, a negative one stat_drain - or, on hitpoints,
    ~damage_self of |percent| of CURRENT hitpoints plus |constant|), then every stat_heal, then
    healenergy. The client repeats that against the player's own levels, with the engine's formulas
    (Engine-TS src/engine/script/handlers/PlayerOps.ts STAT_BOOST, STAT_DRAIN, STAT_HEAL).
  - WHETHER EATING IT READS THAT ROW AT ALL: an obj is only in the table if its Eat or Drink
    option's trigger gets to ~consume_effect_apply. The trigger is [opheldN,<obj>], else
    [opheldN,_<its category>], else [opheldN,_] - the engine's own order - and a switch_obj in it
    is followed to the obj's case or the default. The labels it jumps to are followed until one
    calls ~consume_effect_apply. A kebab, an antipoison or an antifire potion goes somewhere else,
    and is LEFT OUT with where it goes: their effects are random, or are not a stat.
  - WHAT EQUIPMENT GIVES: the thirteen bonus params ~equip_get_bonuses adds up
    (player/scripts/equip.rs2) off every obj with a wearpos, and the wearpos, wearpos2 and wearpos3
    ~wearpos_conflicts compares to decide what an item takes off when it goes on. The names are
    numbered as Engine-TS src/cache/config/ObjType.ts getWearPosId numbers them.
  - THE IDS: pack/obj.pack.
  - THE SKILL NUMBERS: the client's own skill list, Stats.field1504 in this repo, by name - the
    content's stat names are the same words.

Nothing is invented and nothing comes from Old School memory: an obj whose effect cannot be read
off the content mechanically is LEFT OUT in the generated header with the reason.

    python3 tools/itemstats/make_itemstats.py [--check] [--content DIR]
"""
import argparse
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin/ItemStatTable.java')
STATS_JAVA = os.path.join(ROOT, 'src/main/java/jagex2/client/Stats.java')
DEFAULT_CONTENT = os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

# Engine-TS src/cache/config/ObjType.ts, getWearPosId. ItemStatsTest checks the engine still says
# these numbers when Engine-TS is beside this repo; they are also the worn inventory's slots.
WEARPOS = {
    'hat': 0, 'back': 1, 'front': 2, 'righthand': 3, 'torso': 4, 'lefthand': 5, 'arms': 6,
    'legs': 7, 'head': 8, 'hands': 9, 'feet': 10, 'jaw': 11, 'ring': 12, 'quiver': 13,
}

# The bonuses ~equip_get_bonuses adds up, in the order it returns them (player/scripts/equip.rs2).
BONUSES = ['stabattack', 'slashattack', 'crushattack', 'magicattack', 'rangeattack',
           'stabdefence', 'slashdefence', 'crushdefence', 'magicdefence', 'rangedefence',
           'strengthbonus', 'prayerbonus', 'rangebonus']

# What the client prints for each kind of effect; the letters are the table's.
BOOST, DRAIN, DAMAGE, HEAL, ENERGY = 'B', 'D', 'X', 'H', 'E'

EAT_OPS = ('Eat', 'Drink')
HEADER = re.compile(r'^\[(\w+),([^\]]+)\]', re.M)
APPLY = '~consume_effect_apply('
# Anything a label does to the player's stats or energy besides the table row.
EXTRA = re.compile(r'\b(stat_boost|stat_drain|stat_heal|stat_sub|stat_add|healenergy)\s*\(|~damage_self')


def rel(path, content):
    return os.path.relpath(path, content).replace('\\', '/')


def read_ids(content):
    ids = {}
    with open(os.path.join(content, 'pack', 'obj.pack'), encoding='utf-8') as f:
        for line in f:
            m = re.match(r'(\d+)=(\S+)\s*$', line.strip())
            if m:
                ids[m.group(2)] = int(m.group(1))
    return ids


def read_objs(content):
    """{debugname: {'name', 'category', 'iop1'.., 'wearpos'.., 'params': {}}} from every .obj."""
    objs = {}
    for root, _dirs, files in os.walk(os.path.join(content, 'scripts')):
        for name in sorted(files):
            if not name.endswith('.obj'):
                continue
            current = None
            with open(os.path.join(root, name), encoding='utf-8', errors='replace') as f:
                for line in f:
                    line = line.strip()
                    m = re.match(r'^\[([^\]]+)\]$', line)
                    if m:
                        current = objs.setdefault(m.group(1), {'params': {}})
                        continue
                    if current is None or '=' not in line or line.startswith('//'):
                        continue
                    key, value = line.split('=', 1)
                    if key == 'param' and ',' in value:
                        pkey, pvalue = value.split(',', 1)
                        current['params'].setdefault(pkey.strip(), pvalue.strip())
                    elif key not in current:
                        current[key] = value.strip()
    return objs


def read_skills():
    """The client's skill names, in its index order, out of Stats.field1504."""
    text = open(STATS_JAVA, encoding='utf-8').read()
    m = re.search(r'field1504\s*=\s*new String\[\]\s*\{([^}]*)\}', text)
    return re.findall(r'"([^"]*)"', m.group(1)) if m else []


def read_consume_rows(content):
    """{obj: [(row, where, effects)]} from every consume_table dbrow, effects in applied order."""
    rows = {}
    for root, _dirs, files in os.walk(os.path.join(content, 'scripts')):
        for name in sorted(files):
            if not name.endswith('.dbrow'):
                continue
            path = os.path.join(root, name)
            blocks = []
            current = None
            for number, line in enumerate(open(path, encoding='utf-8', errors='replace'), 1):
                line = line.strip()
                m = re.match(r'^\[([^\]]+)\]$', line)
                if m:
                    current = {'row': m.group(1), 'where': '%s:%d' % (rel(path, content), number),
                               'table': None, 'data': []}
                    blocks.append(current)
                    continue
                if current is None or line.startswith('//'):
                    continue
                if line.startswith('table='):
                    current['table'] = line[6:].strip()
                elif line.startswith('data='):
                    parts = [p.strip() for p in line[5:].split(',')]
                    current['data'].append(parts)
            for b in blocks:
                if b['table'] != 'consume_table':
                    continue
                changes = [d[1:] for d in b['data'] if d[0] == 'stat_change']
                heals = [d[1:] for d in b['data'] if d[0] == 'stat_heal']
                energy = [d[1:] for d in b['data'] if d[0] == 'healenergy']
                effects = []
                # ~consume_effect_stats: every stat_change, then every stat_heal, then healenergy
                for stat, constant, percent in changes:
                    constant, percent = int(constant), int(percent)
                    if constant < 0 or percent < 0:
                        kind = DAMAGE if stat == 'hitpoints' else DRAIN
                        effects.append((kind, stat, abs(constant), abs(percent)))
                    else:
                        effects.append((BOOST, stat, constant, percent))
                for stat, constant, percent in heals:
                    effects.append((HEAL, stat, int(constant), int(percent)))
                if energy:
                    effects.append((ENERGY, '', int(energy[0][0]), 0))
                for d in b['data']:
                    if d[0] == 'consumable':
                        rows.setdefault(d[1], []).append((b['row'], b['where'], effects))
    return rows


def read_scripts(content):
    """'[trigger,subject]' -> (body, the file it is in) for every script in the content."""
    blocks = {}
    for root, _dirs, files in os.walk(os.path.join(content, 'scripts')):
        for name in files:
            if not name.endswith('.rs2'):
                continue
            path = os.path.join(root, name)
            text = open(path, encoding='utf-8', errors='replace').read()
            heads = list(HEADER.finditer(text))
            for i, m in enumerate(heads):
                body = text[m.end():heads[i + 1].start() if i + 1 < len(heads) else len(text)]
                body = re.sub(r'//[^\n]*', '', body)
                # The file and not the line: these only explain a LEFT OUT row, and a line number
                # would fail the --check on every unrelated edit above it in a quest script.
                where = rel(path, content)
                blocks['[%s,%s]' % (m.group(1), m.group(2))] = (body, where)
    return blocks


def case_body(body, debug):
    """The part of a trigger an obj runs: its switch_obj case, the default, or the whole body."""
    at = body.find('switch_obj')
    if at < 0:
        return body
    cases = list(re.finditer(r'\bcase\s+([^:]+):', body[at:]))
    chosen = None
    for i, m in enumerate(cases):
        names = [n.strip() for n in m.group(1).split(',')]
        end = cases[i + 1].start() if i + 1 < len(cases) else len(body) - at
        text = body[at + m.end():at + end]
        if debug in names:
            return text
        if names == ['default']:
            chosen = text
    return chosen if chosen is not None else body[:at]


def route(debug, props, blocks):
    """(applies, label, where, extra) - whether eating the obj reaches ~consume_effect_apply."""
    op = None
    for n in range(1, 6):
        if props.get('iop%d' % n) in EAT_OPS:
            op = n
            break
    keys = ['[opheld%d,%s]' % (op, debug)]
    if props.get('category'):
        keys.append('[opheld%d,_%s]' % (op, props['category']))
    keys.append('[opheld%d,_]' % op)
    trigger = next((k for k in keys if k in blocks), None)
    if trigger is None:
        return False, None, None, 'its %s option has no script' % props['iop%d' % op]
    body, where = blocks[trigger]
    text = case_body(body, debug)
    # Follow the labels and procs it reaches, breadth first, a few steps deep: a wrapper such as
    # @player_consume_item(consume_effect_stat, ...) hands the effect label over as an argument.
    seen = []
    queue = re.findall(r'[@~](\w+)', text) + re.findall(r'\b(consume_effect_\w+)\b', text)
    effect = None
    while queue and len(seen) < 12:
        name = queue.pop(0)
        if name in seen:
            continue
        seen.append(name)
        block = blocks.get('[label,%s]' % name) or blocks.get('[proc,%s]' % name)
        if block is None:
            continue
        if APPLY in block[0]:
            outside = block[0].replace(APPLY, '')
            extra = EXTRA.search(outside)
            return True, name, block[1], (extra.group(0).rstrip('( ') if extra else None)
        if effect is None and name.startswith('consume_effect_'):
            effect = (name, block[1])
        queue += re.findall(r'\b(consume_effect_\w+)\b', block[0])
    if effect:
        return False, effect[0], effect[1], None
    return False, trigger, where, None


def build(content):
    ids = read_ids(content)
    objs = read_objs(content)
    skills = read_skills()
    skill_index = {name: i for i, name in enumerate(skills)}
    rows = read_consume_rows(content)
    blocks = read_scripts(content)

    consumables = []      # (id, debug, effects, kind)
    left_out = []         # (debug, why)
    partly = []           # (debug, what the label also does)
    problems = []
    for debug in sorted(objs, key=lambda d: ids.get(d, 1 << 30)):
        props = objs[debug]
        if debug not in ids:
            continue
        ops = [props.get('iop%d' % n) for n in range(1, 6)]
        kind = next((o for o in ops if o in EAT_OPS), None)
        if kind is None:
            continue
        applies, label, where, extra = route(debug, props, blocks)
        found = rows.get(debug, [])
        if not applies:
            if label is None:
                left_out.append((debug, extra))
            elif found:
                left_out.append((debug, 'has a consume_table row, but %s goes to %s (%s), which never reads it'
                                 % (kind, label, where)))
            else:
                left_out.append((debug, '%s goes to %s (%s), not the consume table' % (kind, label, where)))
            continue
        if not found:
            left_out.append((debug, 'reaches the consume table through %s but has no row in it, so it changes no stat'
                             % label))
            continue
        if len(found) > 1:
            left_out.append((debug, 'is in %d consume_table rows (%s), and which one the engine finds first is not in the content'
                             % (len(found), ', '.join(r[0] for r in found))))
            continue
        row, row_at, effects = found[0]
        bad = [e[1] for e in effects if e[0] != ENERGY and e[1] not in skill_index]
        if bad:
            problems.append('%s (%s) changes %s, which is not one of the client\'s skills' % (debug, row_at, bad))
            continue
        if extra:
            partly.append((debug, '%s also calls %s outside the table, which is not shown' % (label, extra)))
        consumables.append((ids[debug], debug, effects, kind, row, props.get('category')))

    # ---- equipment
    equipment = []        # (id, debug, (wp1, wp2, wp3), bonuses)
    for debug, props in objs.items():
        if debug not in ids or 'wearpos' not in props:
            continue
        pos = []
        for key in ('wearpos', 'wearpos2', 'wearpos3'):
            value = props.get(key)
            if value is None:
                pos.append(-1)
            elif value in WEARPOS:
                pos.append(WEARPOS[value])
            else:
                problems.append('%s has %s=%s, which the engine does not know' % (debug, key, value))
                pos.append(-1)
        bonuses = []
        for key in BONUSES:
            value = props['params'].get(key, '0')
            try:
                bonuses.append(int(value))
            except ValueError:
                problems.append('%s has param=%s,%s, not a number' % (debug, key, value))
                bonuses.append(0)
        # stackable=yes: ~try_equip puts more of a worn stack on it and takes nothing off
        pos.append(1 if props.get('stackable') == 'yes' else 0)
        equipment.append((ids[debug], debug, tuple(pos), bonuses))
    equipment.sort()
    consumables.sort()
    return skills, consumables, equipment, left_out, partly, problems


def effect_code(effects, skill_index):
    parts = []
    for kind, stat, constant, percent in effects:
        if kind == ENERGY:
            parts.append('%s%d' % (kind, constant))
        else:
            parts.append('%s%d,%d,%d' % (kind, skill_index[stat], constant, percent))
    return ';'.join(parts)


def render(skills, consumables, equipment, left_out, partly):
    skill_index = {name: i for i, name in enumerate(skills)}
    eats = sum(1 for c in consumables if c[3] == 'Eat')
    drinks = len(consumables) - eats
    potions = sum(1 for c in consumables if c[5] == 'potion')
    with_bonus = sum(1 for e in equipment if any(e[3]))
    lines = [
        'package jagex2.client.plugin.builtin;',
        '',
        '/**',
        ' * What eating, drinking or wearing an item does, by obj id: the food and potion rows of the',
        ' * content\'s consume table, and the bonus params of everything with a wearpos.',
        ' *',
        ' * GENERATED by tools/itemstats/make_itemstats.py from the content - do not hand-edit;',
        ' * regenerate instead. ItemStatsTest runs the generator again with --check when the content repo',
        ' * is beside this one, so a food retuned there and not regenerated here is a failing test.',
        ' *',
        ' * %d consumables (%d eaten, %d drunk, %d of them potions) and %d wearable objs, %d with a'
        % (len(consumables), eats, drinks, potions, len(equipment), with_bonus),
        ' * bonus.',
        ' *',
        ' * AN EFFECT is a list of steps, run in order against the player\'s levels, as',
        ' * ~consume_effect_stats runs them: B<skill>,<constant>,<percent> stat_boost; D the same',
        ' * stat_drain; X ~damage_self of percent of current hitpoints plus constant; H stat_heal;',
        ' * E<amount> healenergy, in hundredths of a percent. Skills are the client\'s Stats indices.',
    ]
    if partly:
        lines.append(' *')
        lines.append(' * SHOWN WITHOUT A CONDITIONAL EXTRA - the table\'s part is exact, the rest is not shown:')
        for debug, why in partly:
            lines.append(' * - %s: %s' % (debug, why))
    if left_out:
        lines.append(' *')
        lines.append(' * LEFT OUT (an Eat or Drink option whose effect is not a consume_table row):')
        for debug, why in left_out:
            lines.append(' * - %s: %s' % (debug, why))
    lines += [
        ' */',
        'final class ItemStatTable {',
        '',
        '\tprivate ItemStatTable() {',
        '\t}',
        '',
        '\t/** The client skill names the table was generated against, to catch a renumbering. */',
        '\tstatic final String[] SKILLS = {',
    ]
    lines += ['\t\t"%s",' % s for s in skills]
    lines += [
        '\t};',
        '',
        '\t/**',
        '\t * The food and drink, ascending by obj id: "<id>|<effect>", the effect\'s letters as above.',
        '\t *',
        '\t * ONE STRING A ROW, the id inside it, because a class\'s static initialiser is one method and',
        '\t * a method holds 64K of bytecode: an int array beside a String array of three thousand rows',
        '\t * comes close to that, one array of strings is under half of it. ItemStats parses these once.',
        '\t */',
        '\tstatic final String[] CONSUMABLE = {',
    ]
    lines += ['\t\t"%d|%s", // %s, %s' % (c[0], effect_code(c[2], skill_index), c[1], c[4]) for c in consumables]
    lines += [
        '\t};',
        '',
        '\t/**',
        '\t * Everything with a wearpos, ascending by obj id: "<id>|<wearpos> <wearpos2> <wearpos3>',
        '\t * <stackable>|<the thirteen bonuses>". -1 is no wearpos; stackable is 1 for stackable=yes. The',
        '\t * bonuses are in ~equip_get_bonuses\'s order: stab, slash, crush, magic, ranged attack; stab,',
        '\t * slash, crush, magic, ranged defence; strength, prayer, ranged strength.',
        '\t */',
        '\tstatic final String[] WORN = {',
    ]
    lines += ['\t\t"%d|%s|%s", // %s' % (e[0], ' '.join(str(q) for q in e[2]), ' '.join(str(b) for b in e[3]), e[1])
              for e in equipment]
    lines += ['\t};', '}']
    return '\n'.join(lines) + '\n'


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--check', action='store_true', help='fail if the file is out of date')
    ap.add_argument('--content', default=DEFAULT_CONTENT)
    args = ap.parse_args()

    if not os.path.isdir(args.content):
        print('make_itemstats: no content repo at %s' % args.content)
        return 2                      # not a failure: the content is simply not here
    skills, consumables, equipment, left_out, partly, problems = build(args.content)
    if problems:
        for p in problems:
            print('make_itemstats: ' + p)
        return 1
    if len(consumables) + len(equipment) > 5500:
        # see the CONSUMABLE comment: past this the class's initialiser nears the 64K method limit
        print('make_itemstats: %d rows will not fit one class - split the table'
              % (len(consumables) + len(equipment)))
        return 1
    if not skills or len(consumables) < 50 or len(equipment) < 500:
        print('make_itemstats: read %d skills, %d consumables and %d wearables - the patterns have gone stale'
              % (len(skills), len(consumables), len(equipment)))
        return 1
    want = render(skills, consumables, equipment, left_out, partly)
    summary = '%d consumables, %d wearables, %d left out' % (len(consumables), len(equipment), len(left_out))
    if args.check:
        have = open(OUT, encoding='utf-8').read() if os.path.exists(OUT) else ''
        if have.replace('\r\n', '\n') == want:
            print('make_itemstats: up to date (%s)' % summary)
            return 0
        print('make_itemstats: OUT OF DATE - %s in the content, regenerate with' % summary)
        print('  python3 tools/itemstats/make_itemstats.py')
        return 1
    with open(OUT, 'w', encoding='utf-8', newline='\n') as f:
        f.write(want)
    print('make_itemstats: wrote %s to %s' % (summary, os.path.relpath(OUT, ROOT)))
    return 0


if __name__ == '__main__':
    sys.exit(main())
