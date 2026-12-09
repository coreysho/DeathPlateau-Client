"""Runecraft: one row per rune an altar binds, per combination rune at each altar, and per tiara.

RUNES come from runecraft.dbrow (runecraft_table): @runecraft_runes checks `level` and pays
`experience` for every essence bound. The xp is per essence, which is what a calculator counts in;
the multiple runes a high level gets from one essence are extra runes, not extra experience. A row
is listed only if an altar for it (a category rc_altar loc with that rune_type) is on the map.

COMBINATION RUNES are literals in runecraft_altars.rs2, one ~runecraft_combo_rune() per altar and
second rune: its level and the experience each rune that binds pays. Without a binding necklace half
of them fail and pay nothing - the row is the experience per rune made.

TIARAS are literals in runecraft_tiaras.rs2, a talisman bound into a tiara at its altar. No level is
checked beyond reaching the altar, so they are level 1. The blood altar's case is there but the
blood altar is not on the map, so its tiara is left out.
"""
import re

from common import Action, fail, placed_locs

SKILL = 'runecraft'

RUNES = 'skill_runecraft/scripts/runecraft.rs2'
COMBO = 'skill_runecraft/scripts/runecraft_combo_runes.rs2'
ALTARS = 'skill_runecraft/scripts/runecraft_altars.rs2'
TIARAS = 'skill_runecraft/scripts/runecraft_tiaras.rs2'

COVERS = [
    RUNES,
    COMBO,
    TIARAS,
    'skilling_outfits/scripts/outfit_xp.rs2',
]

SKIPS = {
    'quests/*': 'a quest reward or a quest step (The Slug Menace\'s carved runes) is paid once',
    'areas/area_ourania/scripts/ourania.rs2': 'the Ourania Altar binds a random rune per essence, so it has no one xp '
                                              'per essence to list; each rune\'s own altar row already stands',
}


def _altars(ctx):
    """{rune_type constant value: [altar loc debugname placed on the map]}."""
    placed = placed_locs(ctx)
    out = {}
    for name, entries in ctx.configs('.loc').items():
        if ctx.field(entries, 'category') != 'rc_altar' or name not in placed:
            continue
        t = ctx.param(entries, 'rune_type')
        if t is not None:
            out.setdefault(t, []).append(name)
    return out


def _runes(ctx):
    ctx.require(RUNES, 'def_int $levelreq = db_getfield($data, runecraft_table:level, 0);', 'the level a rune needs')
    ctx.require(RUNES, 'if ($level < $levelreq) {', 'the level is checked')
    ctx.require(RUNES, '~runecraft_xp(calc($total_ess * db_getfield($data, runecraft_table:experience, 0)));',
                'the xp an essence pays')
    altars = _altars(ctx)
    out = []
    for row, cols, src in ctx.dbrows('runecraft_table'):
        t = ctx.col(cols, 'type')
        if t not in altars:
            continue  # no altar of this kind is on the map
        rune = ctx.col(cols, 'rune')
        out.append(Action(ctx.obj_name(rune), int(ctx.col(cols, 'level', '1')),
                          int(ctx.col(cols, 'experience')), rune, '%s %s' % (src, row)))
    return out


def _short(ctx, rune):
    """'Air rune' -> 'air'."""
    n = ctx.obj_name(rune)
    return n[:-5].lower() if n.endswith(' rune') else n.lower()


def _combos(ctx):
    ctx.require(COMBO, 'if (stat_base(runecraft) < $levelrequire) {', 'a combination rune\'s level')
    ctx.require(COMBO, '~runecraft_xp(calc($runes_crafted * $experience));', 'xp per rune that binds')
    text = ctx.text(ALTARS)
    call = re.compile(r'~runecraft_combo_rune\((\w+), (\w+), (\w+), (\d+), (\d+), (\w+)\);')
    placed = placed_locs(ctx)
    out = []
    for m in re.finditer(r'^\[oplocu,(\w+)\]\n(.*?)(?=^\[|\Z)', text, re.M | re.S):
        altar, body = m.group(1), m.group(2)
        for c in call.finditer(body):
            _rune, _talisman, made, level, xp, altar_rune = c.groups()
            if altar not in placed:
                continue
            line = text.count('\n', 0, m.start(2) + c.start()) + 1
            out.append(Action('%s (%s)' % (ctx.obj_name(made), _short(ctx, altar_rune)), int(level), int(xp),
                              made, '%s:%d' % (ALTARS, line)))
    if not out:
        fail('%s binds no combination runes any more' % ALTARS)
    return out


def _tiaras(ctx):
    text = ctx.text(TIARAS)
    ctx.require(TIARAS, 'inv_setslot(inv, $useslot, $crafted_tiara, 1);\n~runecraft_xp($experience);',
                'a tiara pays its literal')
    case = re.compile(r'case (\w+) : @runecraft_craft_tiara\(\$useitem, \$useslot, (\w+), (\w+), (\d+)\);')
    placed = placed_locs(ctx)
    out = []
    for c in case.finditer(text):
        altar, _talisman, tiara, xp = c.groups()
        if altar not in placed:
            continue  # the blood altar: its case is written, the altar is not on the map
        line = text.count('\n', 0, c.start()) + 1
        out.append(Action(ctx.obj_name(tiara), 1, int(xp), tiara, '%s:%d' % (TIARAS, line)))
    if not out:
        fail('%s binds no tiaras any more' % TIARAS)
    return out


def extract(ctx):
    return _runes(ctx) + _combos(ctx) + _tiaras(ctx)
