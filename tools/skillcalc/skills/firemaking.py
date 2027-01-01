"""Firemaking: one row per kind of log, plus the Shades of Mort'ton pyre.

firemaking.rs2 lights anything in the logs category (category_22), checks the log's own
`levelrequire` param and pays its `productexp` param; a Forester's campfire (bonfire.rs2) reads
the same two params for every log fed into it, so the campfire is the same rows, not more.

The Mort'ton temple, once the quest has rebuilt it, is a repeatable loop with Firemaking in it:
sacred oil worked into logs makes pyre logs (a level per log, one flat xp), and a loaded pyre
pays a flat xp when it is lit. Those are literals in quest_mortton.rs2, parsed out of it. The
same file's temple altar also pays Firemaking, but only when it is relit after the temple's
decay timer runs out - upkeep, not a row.
"""
import re

from common import Action, fail

SKILL = 'firemaking'

FIRE = 'skill_firemaking/scripts/firemaking.rs2'
CAMPFIRE = 'skill_firemaking/scripts/bonfire.rs2'
MORTTON = 'quests/quest_mortton/scripts/quest_mortton.rs2'
PYRE = 'areas/area_ancient_cavern/scripts/pyre_ships.rs2'

COVERS = [
    FIRE,
    CAMPFIRE,
    MORTTON,
    PYRE,
    'skilling_outfits/scripts/outfit_xp.rs2',
]

SKIPS = {
    'quests/*': 'a quest reward is paid once, not trained',
    'areas/area_abyss/scripts/abyss_outer.rs2': 'the Abyss passages are a way in, not a way to train',
}


def extract(ctx):
    ctx.require(FIRE, 'case category_22 : @light_logs_inv(last_useslot);', 'logs are category_22')
    for rel in (FIRE, CAMPFIRE):
        ctx.require(rel, 'def_int $level = oc_param($log, levelrequire);', 'the level a log needs')
        ctx.require(rel, 'if (stat(firemaking) < $level) {', 'the level a log needs')
        ctx.require(rel, '~firemaking_xp(oc_param($log, productexp));', 'the xp a log pays')

    out = []
    for name, entries in sorted(ctx.configs('.obj').items()):
        if ctx.field(entries, 'category') != 'category_22':
            continue
        level = ctx.param(entries, 'levelrequire')
        xp = ctx.param(entries, 'productexp')
        if level is None or xp is None:
            fail('log %s has no levelrequire/productexp' % name)
        out.append(Action(ctx.obj_name(name), int(level), int(xp), name, 'obj %s' % name))
    if not out:
        fail('no category_22 logs')
    out += mortton(ctx)
    out += pyre_ships(ctx, 2)
    return out


def pyre_ships(ctx, which):
    """A barbarian's pyre ship, one row per log: which is 1 for its Crafting, 2 for its Firemaking."""
    ctx.require(PYRE, 'if (stat(crafting) < $level | stat(firemaking) < $level) {', 'the level a ship needs')
    ctx.require(PYRE, 'stat_advance(crafting, $craft);', 'the Crafting a ship pays')
    ctx.require(PYRE, '~firemaking_xp($fire);', 'the Firemaking a ship pays')
    ctx.require(PYRE, '$level, $craft, $fire, $burials = ~pyre_logs($log);', 'where the numbers come from')
    rows = re.findall(r'case (?!default)(\w+)[^:]*: return\((\d+), (\d+), (\d+), \d+\);', ctx.section(PYRE, '[proc,pyre_logs]'))
    if not rows:
        fail('scripts/%s: ~pyre_logs no longer lists the logs a ship is made of' % PYRE)
    return [Action('Pyre ship (%s)' % ctx.obj_name(row[0]).lower(), int(row[1]), int(row[1 + which]), row[0],
                   '%s ~pyre_logs (%s)' % (PYRE, row[0])) for row in rows]


def mortton(ctx):
    """Pyre logs, one row per log the oil works into, and the lit pyre."""
    body = ctx.section(MORTTON, '[label,mortton_oil_logs]')
    cases = re.findall(r'case (\w+) : \$pyre = (\w+); \$level = (\d+); \$needed = \d+;', body)
    if not cases:
        fail('scripts/%s: mortton_oil_logs no longer lists the logs it oils' % MORTTON)
    if 'if (stat(firemaking) < $level) {' not in body:
        fail('scripts/%s: mortton_oil_logs no longer checks $level' % MORTTON)
    m = re.findall(r'stat_advance\(firemaking, (\d+)\);', body)
    if len(m) != 1:
        fail('scripts/%s: mortton_oil_logs no longer pays one firemaking xp' % MORTTON)
    oil_xp = int(m[0])
    out = []
    for log, pyre, level in cases:
        out.append(Action(ctx.obj_name(pyre), int(level), oil_xp, pyre,
                          '%s mortton_oil_logs (%s)' % (MORTTON, log)))

    body = ctx.section(MORTTON, '[label,mortton_light_pyre]')
    if 'stat(firemaking)' in body:
        fail('scripts/%s: mortton_light_pyre checks a level now - read it' % MORTTON)
    m = re.findall(r'stat_advance\(firemaking, (\d+)\);', body)
    if len(m) != 1:
        fail('scripts/%s: mortton_light_pyre no longer pays one firemaking xp' % MORTTON)
    # No level of its own, but a pyre is only built out of pyre logs, so the least of those is the
    # least a player can light one at.
    least = min(int(level) for _log, _pyre, level in cases)
    out.append(Action('Shade pyre', least, int(m[0]), 'shade_bones1', '%s mortton_light_pyre' % MORTTON))
    return out
