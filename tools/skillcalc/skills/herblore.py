"""Herblore: cleaning herbs, mixing potions, anti-venom, herb tar and imp repellent.

CLEANING. identify.rs2 has one [opheld1,unidentified_*] per grimy herb, each handing the clean herb to
~attempt_identify_herb, which checks the clean herb's identified_herb_level param and pays its
identified_herb_exp param. A row per trigger, with the params' defaults (herbs.obj leaves guam's level
out) read from the .param config. The Herblore cape's clean-on-the-way-into-the-vial pays the same.

POTIONS. brew_potion.rs2 finds a brew_potion struct through the brew_potion_struct(_secondary,
_tertiary) params of the two objs used together, checks brew_potion_level and pays brew_potion_exp. A
row per struct some obj points at; the unfinished potions and the Legends'/Zogre mixtures pay nothing
and so are not rows. Relicym's balm has two recipes for one result - one row.

ANTI-VENOM (antivenom.rs2) is Zulrah's scales on an antidote++, ^antivenom_xp_per_dose a dose - the
row is the four-dose, which is how it is made - and anti-venom+ is torstol on an anti-venom(4).

HERB TAR (hunter_tar.rs2) is a herb ground into 15 swamp tar; its levels and xp are constants.
IMP REPELLENT (hunter_puro.rs2) is a flower in anchovy oil, the level and xp literals in the script.
"""
import re

from common import Action, fail

SKILL = 'herblore'

IDENTIFY = 'skill_herblore/scripts/identifying/identify.rs2'
HERBLORE = 'skill_herblore/scripts/herblore.rs2'
BREW = 'skill_herblore/scripts/brewing/brew_potion.rs2'
ANTIVENOM = 'antivenom/scripts/antivenom.rs2'
TAR = 'skill_hunter/scripts/hunter_tar.rs2'
PURO = 'skill_hunter/scripts/hunter_puro.rs2'

COVERS = [
    HERBLORE,
    ANTIVENOM,
    TAR,
    PURO,
]

SKIPS = {
    'areas/area_fossil_island/scripts/herbiboar.rs2': "a herbiboar's herbs, paid by how many it carried; catching it is a Hunter row",
    'quests/*': 'a quest reward or a quest-only potion is paid once, not trained',
}


def _param_default(ctx, name):
    entries = ctx.configs('.param').get(name)
    if entries is None:
        fail('param %s is not configured' % name)
    return ctx.field(entries, 'default')


def _int_param(ctx, entries, name):
    value = ctx.param(entries, name)
    if value is None:
        value = _param_default(ctx, name)
    if value in (None, 'null'):
        return 0
    return int(value)


def _identify(ctx):
    ctx.require(HERBLORE, 'def_int $experience = oc_param($identified_herb, identified_herb_exp);',
                'cleaning pays the clean herb\'s identified_herb_exp')
    ctx.require(HERBLORE, 'stat_advance(herblore, $experience);')
    ctx.require(IDENTIFY, 'def_int $herb_level = oc_param($identified_herb, identified_herb_level);',
                'cleaning checks the clean herb\'s identified_herb_level')
    out = []
    pairs = re.findall(r'^\[opheld1,(\w+)\]\s*\n~attempt_identify_herb\((\w+), last_slot\(\)\);',
                       ctx.text(IDENTIFY), re.M)
    if not pairs:
        fail('%s has no [opheld1,...] ~attempt_identify_herb triggers any more' % IDENTIFY)
    for grimy, clean in pairs:
        entries = ctx.obj(clean)
        xp = _int_param(ctx, entries, 'identified_herb_exp')
        if xp <= 0:
            continue
        out.append(Action('Clean ' + ctx.obj_name(clean).lower(), _int_param(ctx, entries, 'identified_herb_level'),
                          xp, clean, '%s %s' % (IDENTIFY, grimy)))
    return out


def _brews(ctx):
    ctx.require(BREW, 'def_int $herb_level = struct_param($struct, brew_potion_level);', 'the level a mix needs')
    ctx.require(BREW, 'def_int $experience = struct_param($struct, brew_potion_exp);', 'the xp a mix pays')
    ctx.require(BREW, 'def_namedobj $mixture = struct_param($struct, brew_potion_mixture);')
    ctx.require(HERBLORE, '[proc,brew_potion](struct $struct, namedobj $ingredient, namedobj $solvent, string $message, namedobj $mixture, int $experience)')
    keys = ('brew_potion_struct', 'brew_potion_struct_secondary', 'brew_potion_struct_tertiary')
    for key in keys:
        ctx.require(BREW, 'oc_param($secondary, %s)' % key, 'where a mix is looked up')
    reached = {}
    for name, entries in ctx.configs('.obj').items():
        for key in keys:
            struct = ctx.param(entries, key)
            if struct and struct != 'null':
                reached.setdefault(struct, name)
    out = []
    seen = set()
    for struct in sorted(reached):
        entries = ctx.struct(struct)
        xp = _int_param(ctx, entries, 'brew_potion_exp')
        if xp <= 0:
            continue  # an unfinished potion or a quest mixture: a step, not xp
        mixture = ctx.param(entries, 'brew_potion_mixture')
        level = _int_param(ctx, entries, 'brew_potion_level')
        name = ctx.obj_name(mixture)
        if (name, level, xp) in seen:
            continue  # the same potion by a second recipe (Relicym's balm)
        seen.add((name, level, xp))
        out.append(Action(name, level, xp, mixture, 'brew_potion.struct %s' % struct))
    return out


def _antivenom(ctx):
    ctx.require(ANTIVENOM, '[opheldu,antidote++4] @antivenom_mix(4, antivenom4);', 'the four-dose mix')
    ctx.require(ANTIVENOM, 'if (stat(herblore) < ^antivenom_level) {')
    ctx.require(ANTIVENOM, 'stat_advance(herblore, multiply($doses, ^antivenom_xp_per_dose));')
    ctx.require(ANTIVENOM, 'if (stat(herblore) < ^antivenom_plus_level) {')
    ctx.require(ANTIVENOM, 'inv_setslot(inv, last_slot, antivenom+4, 1);')
    ctx.require(ANTIVENOM, 'stat_advance(herblore, ^antivenom_plus_xp);')
    return [
        Action(ctx.obj_name('antivenom4'), ctx.int_constant('antivenom_level'),
               4 * ctx.int_constant('antivenom_xp_per_dose'), 'antivenom4',
               '%s 4 x ^antivenom_xp_per_dose' % ANTIVENOM),
        Action(ctx.obj_name('antivenom+4'), ctx.int_constant('antivenom_plus_level'),
               ctx.int_constant('antivenom_plus_xp'), 'antivenom+4', '%s ^antivenom_plus_xp' % ANTIVENOM),
    ]


def _tar(ctx):
    body = ctx.section(TAR, '[label,hunter_make_tar]')
    if 'if (stat(herblore) < $level) {' not in body or 'stat_advance(herblore, $xp);' not in body:
        fail('%s: [label,hunter_make_tar] no longer checks $level and pays $xp' % TAR)
    cases = re.findall(r'case (\w+) : \$level = \^(\w+); \$xp = \^(\w+);', body)
    if not cases:
        fail('%s: no tar recipes found in [label,hunter_make_tar]' % TAR)
    return [Action(ctx.obj_name(tar), ctx.int_constant(level), ctx.int_constant(xp), tar,
                   '%s ^%s' % (TAR, xp)) for tar, level, xp in cases]


def _imp_repellent(ctx):
    body = ctx.section(PURO, '[label,imp_repellent_make]')
    level = re.search(r'if \(stat\(herblore\) < (\d+)\) \{', body)
    xp = re.search(r'inv_add\(inv, (\w+), 1\);\s*stat_advance\(herblore, (\d+)\);', body)
    if not level or not xp:
        fail('%s: [label,imp_repellent_make] no longer reads as a level check and a stat_advance' % PURO)
    return [Action(ctx.obj_name(xp.group(1)), int(level.group(1)), int(xp.group(2)), xp.group(1),
                   '%s [label,imp_repellent_make]' % PURO)]


def extract(ctx):
    return _identify(ctx) + _brews(ctx) + _antivenom(ctx) + _tar(ctx) + _imp_repellent(ctx)
