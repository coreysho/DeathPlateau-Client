"""Construction: one row per piece of furniture that can be built into a house hotspot.

ONE TABLE DRIVES IT. skill_construction/configs/poh_furniture.enum is generated (tools/genfurn.py)
with one key per buildable piece: poh_furn_name, poh_furn_level, poh_furn_xp (tenths), and the
family it belongs to (poh_furn_fam). ~poh_furn_pick refuses a piece below poh_furn_level and
~poh_furn_click_at pays poh_furn_xp for it - with materials or from a flatpack, the same either
way. Nothing else in the content pays Construction.

A piece is listed only if its family has a hotspot: some trigger calls ~poh_furn_click or
~poh_furn_click_at with that family's ^poh_fam_* constant. Bagged plants in the gardens pay the same
again in Farming (poh_furn_garden); only the Construction part is counted here.

NAMES are the loc's own (poh_furn_name). Where two pieces share one - a Gilded bench in the dining
room and another in the throne room, an Oak tree in the garden and the formal garden - the room
(poh_fam_room) is added, as the in-game guide does, and then the family (poh_fam_name). The icon is
the piece's flatpack where it has one, else its first material, as the guide shows.
"""
import re

from common import Action, fail

SKILL = 'construction'

FURN = 'skill_construction/scripts/poh_furniture.rs2'
MENUS = 'skill_construction/scripts/poh_menus.rs2'

COVERS = [FURN, 'skilling_outfits/scripts/outfit_xp.rs2']

SKIPS = {
    'areas/area_fossil_island/scripts/fossil_build.rs2': "each of the museum camp's six is built once and stays built",
    'quests/*': 'a quest reward is paid once, not trained',
}


def const(ctx, name):
    """^name as an int (Ctx.int_constant: the content's own, trailing comment cut off)."""
    return ctx.int_constant(name)


def enum(ctx, name):
    return dict(ctx.enum(name))


def extract(ctx):
    ctx.require(FURN, 'def_int $cxp = enum(int, int, poh_furn_xp, $item);\n~construction_xp($cxp);',
                'building pays poh_furn_xp')
    ctx.require(MENUS, 'if (stat(construction) >= enum(int, int, poh_furn_level, $pick)) {',
                'the menu refuses a piece below poh_furn_level')
    ctx.require(FURN, 'def_int $item = calc(enum(int, int, poh_fam_first, $fam) + $n);',
                "a family's pieces are poh_fam_first..poh_fam_last")

    names = enum(ctx, 'poh_furn_name')
    levels = enum(ctx, 'poh_furn_level')
    xps = enum(ctx, 'poh_furn_xp')
    fams = enum(ctx, 'poh_furn_fam')
    mat1 = enum(ctx, 'poh_furn_mat1')
    flat = enum(ctx, 'poh_furn_flat')
    rooms = enum(ctx, 'poh_fam_room')
    famnames = enum(ctx, 'poh_fam_name')
    first = enum(ctx, 'poh_fam_first')
    last = enum(ctx, 'poh_fam_last')

    # the families some hotspot builds into
    built = set()
    for path in ctx.files('.rs2', 'skill_construction'):
        text = '\n'.join(l.split('//', 1)[0] for l in ctx.text(ctx.rel(path)).split('\n'))
        for name in re.findall(r'~poh_furn_click(?:_at)?\(\^(poh_fam_\w+)', text):
            built.add(str(const(ctx, name)))
    if not built:
        fail('no hotspot calls ~poh_furn_click with a family')

    rows = []
    for item, name in names.items():
        fam = fams.get(item)
        if fam is None:
            fail('poh_furn_fam has no family for piece %s (%s)' % (item, name))
        if fam not in built:
            continue  # no hotspot builds this family
        if not int(first[fam]) <= int(item) <= int(last[fam]):
            fail('piece %s (%s) is outside its family %s' % (item, name, fam))
        xp = int(xps.get(item, '0'))
        if xp <= 0:
            continue
        icon = flat.get(item) or mat1.get(item)
        if icon == 'null':
            icon = None
        rows.append([name, int(levels[item]), xp, icon, item, fam])

    # disambiguate shared names: by room, then by family
    for extra in (lambda r: rooms.get(r[5]), lambda r: famnames.get(r[5])):
        seen = {}
        for r in rows:
            seen.setdefault(r[0], []).append(r)
        for name, group in seen.items():
            if len(group) > 1 and len(set(extra(r) for r in group)) > 1:
                for r in group:
                    r[0] = '%s (%s)' % (name, extra(r))
    out = []
    taken = {}
    for name, level, xp, icon, item, fam in rows:
        if name in taken:
            if taken[name] != (level, xp):
                fail('two pieces called %s differ and cannot be told apart' % name)
            continue  # the same piece in two families of one room: one row
        taken[name] = (level, xp)
        out.append(Action(name, level, xp, icon, 'poh_furniture.enum piece %s' % item))
    return out
