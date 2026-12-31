"""Hunter: one row per creature caught, and one per impling.

THE CREATURES ARE A NAMING CONVENTION. Every catch outside the implings pays a ^hunter_<key>_xp and
is gated by a ^hunter_<key>_level, both in skill_hunter's .constant files: a trap's catch switch
(~hunter_xp(^hunter_swift_xp)), tracking, the desert devil, the magic box's imp, and the two that
pass their numbers into a shared label - butterflies (@hunter_catch_butterfly(^..._level,
^..._xp, ...)) and falconry (@falconry_retrieve(fur, ^..._xp)). So the rows are every
^hunter_<key>_xp the hunter scripts pay, each checked to reach ~hunter_xp, with its level
constant, which must be read by some hunter script other than the guide (the check the catch
makes: the lure's `$lvl >= ^hunter_wagtail_level`, the butterfly label's `stat(hunter) < $level`).

THE NAME AND THE PICTURE ARE THE SKILL GUIDE'S. hunter_guide.rs2 lists every creature by its level
constant with what you keep from it (a jar, a feather, a fur) and what to call it, so a creature
with no guide row is a failure here rather than a row with no name.

IMPLINGS carry their numbers as npc params (impling_level, impling_xp, impling_jar) read by the one
[opnpc1,_impling]. Puro-Puro's implings are separate npcs paying Puro-Puro's figures, so each
impling is two rows: Gielinor's, and "(Puro-Puro)".
"""
import re

from common import Action, birdhouses, fail, shoals

SKILL = 'hunter'

DIR = 'skill_hunter/scripts'
GUIDE = DIR + '/hunter_guide.rs2'
IMPLINGS = DIR + '/hunter_implings.rs2'
# Fossil Island: each has rows of its own, below.
BIRDS = 'areas/area_fossil_island/scripts/birdhouse.rs2'
HERBI = 'areas/area_fossil_island/scripts/herbiboar.rs2'
NETS = 'areas/area_fossil_island/scripts/drift_nets.rs2'

COVERS = [
    DIR + '/hunter_butterflies.rs2',
    DIR + '/hunter_desert.rs2',
    DIR + '/hunter_falconry.rs2',
    IMPLINGS,
    DIR + '/hunter_imps.rs2',
    DIR + '/hunter_piscatoris.rs2',
    DIR + '/hunter_rellekka.rs2',
    DIR + '/hunter_tracking.rs2',
    DIR + '/hunter_traps.rs2',
    'skilling_outfits/scripts/outfit_xp.rs2',
    BIRDS,
    HERBI,
    NETS,
]

SKIPS = {
    'quests/*': 'a quest reward is paid once, not trained',
    DIR + '/hunter_debug.rs2': 'a debug command',
    'events/xmas/scripts/xmas_creatures.rs2': 'the Christmas snow creatures, only out while the event runs',
}


def const(ctx, name):
    """^name as an int (Ctx.int_constant: the content's own, trailing comment cut off)."""
    return ctx.int_constant(name)


def code(text):
    return '\n'.join(l.split('//', 1)[0] for l in text.split('\n'))


def blocks(text):
    """{name: body} of every [label,x] and [proc,x] block, and [(header, body)] of all blocks."""
    parts = re.split(r'^(\[[^\]\n]+\][^\n]*)$', text, flags=re.M)
    out = []
    for i in range(1, len(parts), 2):
        out.append((parts[i].strip(), parts[i + 1]))
    return out


def payers(text):
    """The labels and procs of the scripts that pay their $xp argument: ~hunter_xp($xp) in the body,
    or $xp handed on to one that does."""
    bodies = {}
    for header, body in blocks(text):
        m = re.match(r'\[(?:label|proc),(\w+)\]', header)
        if m:
            bodies[m.group(1)] = body
    paying = set(n for n, b in bodies.items() if '~hunter_xp($xp);' in b)
    changed = True
    while changed:
        changed = False
        for n, b in bodies.items():
            if n not in paying and any(c in paying for c in re.findall(r'[@~](\w+)\([^\n]*\$xp\b', b)):
                paying.add(n)
                changed = True
    return paying


def creatures(ctx):
    guide = code(ctx.text(GUIDE))
    rows = {}
    for key, icon, name in re.findall(r'~skillguide_row\(\d+, \$lvl, \^hunter_(\w+)_level, (\w+), "([^"]+)"\);', guide):
        rows[key] = (icon, name)
    # every hunter script but the guide, for the level checks
    readers = []
    for path in ctx.files('.rs2', 'skill_hunter'):
        rel = ctx.rel(path)
        if rel != GUIDE:
            readers.append(code(ctx.text(rel)))
    # labels and procs are global, so a butterfly in hunter_piscatoris.rs2 is paid by
    # hunter_butterflies.rs2's label
    paying = payers('\n'.join(readers))
    out = {}
    for rel in COVERS:
        if not rel.startswith(DIR) or rel == IMPLINGS:
            continue
        text = code(ctx.text(rel))
        for line in text.split('\n'):
            for key in re.findall(r'\^hunter_(\w+)_xp\b', line):
                direct = '~hunter_xp(^hunter_%s_xp)' % key in line
                via = [c for c in re.findall(r'[@~](\w+)\(', line) if c in paying]
                if not direct and not via:
                    fail('scripts/%s uses ^hunter_%s_xp without paying it: %s' % (rel, key, line.strip()))
                if key not in out:
                    out[key] = rel
    actions = []
    for key, rel in sorted(out.items()):
        if key not in rows:
            fail('^hunter_%s_xp is paid by scripts/%s but has no row in %s' % (key, rel, GUIDE))
        token = '^hunter_%s_level' % key
        if not any(re.search(re.escape(token) + r'\b', t) for t in readers):
            fail('nothing checks %s outside the guide' % token)
        icon, name = rows[key]
        actions.append(Action(name, const(ctx, 'hunter_%s_level' % key), const(ctx, 'hunter_%s_xp' % key),
                              icon, '%s ^hunter_%s_xp' % (rel, key)))
    return actions


def implings(ctx):
    for snippet in ('def_int $level = npc_param(impling_level);', 'if (stat(hunter) < $need) {',
                    'def_int $xp = npc_param(impling_xp);', '~hunter_xp($xp);'):
        ctx.require(IMPLINGS, snippet)
    ctx.require(IMPLINGS, '[opnpc1,_impling]', 'one trigger for every impling')
    out = []
    for npc, entries in ctx.configs('.npc').items():
        xp = ctx.param(entries, 'impling_xp')
        if xp is None or int(xp) <= 0:
            continue
        name = ctx.field(entries, 'name') or npc
        if ctx.param(entries, 'impling_puro') == '1':
            name += ' (Puro-Puro)'
        jar = ctx.param(entries, 'impling_jar')
        out.append(Action(name, int(ctx.param(entries, 'impling_level') or 1), int(xp),
                          jar if jar and jar != 'null' else None, 'npc %s impling_xp' % npc))
    if not out:
        fail('no npc carries impling_xp')
    return out


def herbiboar(ctx):
    """What stunning one pays goes up with the level, so it has a row at three of them."""
    ctx.require(HERBI, '~hunter_xp(~herbiboar_catch_xp(stat_base(hunter)));', 'a herbiboar pays by the level')
    body = ctx.section(HERBI, '[proc,herbiboar_catch_xp]')
    m = re.findall(r'multiply\(add\((\d+), multiply\(sub\(\$level, (\d+)\), (\d+)\)\), 10\)', body)
    if len(m) != 2:
        fail('scripts/%s: herbiboar_catch_xp is not two straight lines any more' % HERBI)
    high, low = [tuple(map(int, x)) for x in m]
    out = []
    for level in (low[1], 90, 99):
        base, start, step = high if level >= high[1] else low
        out.append(Action('Herbiboar (level %d)' % level, level, (base + (level - start) * step) * 10,
                          'skillpet_herbi_item', '%s herbiboar_catch_xp' % HERBI))
    return out


def extract(ctx):
    ctx.require(BIRDS, '$level, $xp = db_getfield($data, birdhouses:hunter, 0);', 'what emptying a bird house pays')
    return creatures(ctx) + implings(ctx) + birdhouses(ctx, 'hunter') + herbiboar(ctx) + shoals(ctx, NETS, 'hunter')
