"""Magic: one row per spell, for the experience one cast pays.

Every spell is a row of magic_spell_table (skill_magic/configs/*.dbrow, skill_combat/configs/magic/
*.dbrow), and every cast pays that row's `experience` through ~give_spell_xp (magic.rs2), after
the cast checks its `levelrequired`. Combat spells pay it too, on every cast; the damage
experience combat.rs2 adds on top depends on the hit and is not part of the row.

A row is listed only if a player can cast it: its spell constant (or its spell component) is named
by a script under skill_magic/scripts or skill_combat/scripts/player. That leaves out the npc-only
rows (a skeleton mage's Rot) and Teleport to House's 377 row, which only the house tablet reads.

NAMES are the dbrow's `name`, else the title of the spell's hover box in the spellbook interface
("Level 21 : Low Level Alchemy"), else - for the crossbow bolt enchantments, which share one window
and have no box each - the enchanted bolts' own name. ICONS are the first thing the spell turns an
item into (convertobj), else the spell's first non-elemental rune, else none.
"""
import os
import re

from common import Action, fail

SKILL = 'magic'

MAGIC = 'skill_magic/scripts/magic.rs2'

COVERS = [
    MAGIC,
]

SKIPS = {
    'areas/area_fossil_island/scripts/ancient_wyvern_shield.rs2': 'one ancient wyvern shield per wyvern visage, a drop from a wyvern once in thousands',
    'quests/*': 'a quest reward is paid once, not trained',
    'skill_combat/scripts/combat.rs2': 'damage experience, on top of a combat spell\'s cast xp, varies with the hit',
    'skill_combat/scripts/pvp/pvp_combat.rs2': 'damage experience against players, on top of the cast xp',
    'skill_combat/scripts/player/specs/scripts/pvm_godswords.rs2': 'a godsword special\'s by-product, not a spell',
    'skill_combat/scripts/pvp/specs/scripts/pvp_godswords.rs2': 'a godsword special\'s by-product, not a spell',
    'skill_construction/scripts/poh_tablets.rs2': 'a tablet pays its spell\'s own experience at the spell\'s own '
                                                  'level, which the spell\'s row already shows',
    'areas/area_mage_training_arena/*': 'the Arena\'s deposit and maze rewards come on top of the spell\'s own '
                                        'xp, which its row shows; they depend on the room, not the cast',
}

INTERFACES = ['skill_magic/interfaces/magic.if', 'skill_magic/interfaces/ancient_magic.if',
              'skill_magic/interfaces/lunar_magic.if']
CAST_DIRS = ['skill_magic/scripts', 'skill_combat/scripts/player']
ELEMENTAL = ('airrune', 'waterrune', 'earthrune', 'firerune')


def _components(ctx, rel):
    """{component: {key: first value}} of one .if."""
    out = {}
    current = None
    for line in ctx.text(rel).split('\n'):
        line = line.strip()
        if line.startswith('[') and line.endswith(']'):
            current = out.setdefault(line[1:-1], {})
        elif current is not None and '=' in line and not line.startswith('//'):
            k, v = line.split('=', 1)
            current.setdefault(k, v)
    return out


def _titles(ctx):
    """{(interface, component): (level, name)} out of each spell's hover box: the component's
    overlayer holds a text 'Level N : Name'."""
    out = {}
    for rel in INTERFACES:
        name = os.path.basename(rel)[:-3]
        coms = _components(ctx, rel)
        texts = {}
        for com, kv in coms.items():
            m = re.match(r'^Level\s*(\d+)\s*:\s*(.+?)\s*$', kv.get('text', ''))
            if m and kv.get('layer'):
                texts.setdefault(kv['layer'], (int(m.group(1)), m.group(2)))
        for com, kv in coms.items():
            over = kv.get('overlayer')
            if over in texts:
                out[(name, com)] = texts[over]
    if not out:
        fail('no spell hover boxes in %s' % ', '.join(INTERFACES))
    return out


def _cast_text(ctx):
    texts = []
    for d in CAST_DIRS:
        for path in ctx.files('.rs2', d):
            with open(path, encoding='utf-8', errors='replace') as f:
                texts.append(f.read())
    return '\n'.join(texts)


def _icon(ctx, cols):
    conv = cols.get('convertobj')
    if conv:
        return conv[0].split(',')[1]
    runes = []
    for v in cols.get('runesrequired', []) + cols.get('rune4', []):
        parts = v.split(',')
        runes += [parts[i] for i in range(0, len(parts), 2) if parts[i] and parts[i] != 'null']
    for r in runes:
        if r not in ELEMENTAL:
            return r
    return runes[0] if runes else None


def extract(ctx):
    ctx.require(MAGIC, 'if (stat(magic) < db_getfield($spell_data, magic_spell_table:levelrequired, 0)) {',
                'a spell checks its levelrequired')
    ctx.require(MAGIC, '[proc,give_spell_xp](dbrow $spell_data)\n'
                       'stat_advance(magic, db_getfield($spell_data, magic_spell_table:experience, 0));',
                'a cast pays the row\'s experience')
    titles = _titles(ctx)
    cast = _cast_text(ctx)
    out = []
    for row, cols, src in ctx.dbrows('magic_spell_table'):
        xp = int(ctx.col(cols, 'experience', '0'))
        if xp <= 0:
            continue  # an npc's spell
        spell = ctx.col(cols, 'spell')
        if not spell or not spell.startswith('^'):
            fail('%s %s has no spell constant' % (src, row))
        const = spell[1:]
        com = ctx.col(cols, 'spellcom')
        names = [const] + ([com.split(':', 1)[1]] if com else [])
        if not any(re.search(r'\^%s\b|:%s\]' % (n, n), cast) for n in names):
            continue  # nothing a player does casts it
        name = ctx.col(cols, 'name')
        if name:
            name = name.strip('"')
        else:
            keys = ([tuple(com.split(':', 1))] if com else []) + \
                   [(os.path.basename(r)[:-3], const) for r in INTERFACES]
            for k in keys:
                if k in titles:
                    name = titles[k][1]
                    break
        if not name and cols.get('convertobj'):
            name = ctx.obj_name(cols['convertobj'][0].split(',')[1])
        if not name:
            fail('%s %s: no name in the dbrow, the spellbook or its convertobj' % (src, row))
        out.append(Action(name, int(ctx.col(cols, 'levelrequired', '1')), xp, _icon(ctx, cols),
                          '%s %s' % (src, row)))
    seen = {}
    for a in out:
        if a.name in seen:
            fail('two spells are called %s: %s and %s' % (a.name, seen[a.name], a.source))
        seen[a.name] = a.source
    return out
