"""Farming: per crop, what a patch pays for certain and, apart, what each harvested item pays.

THE CROP DATA IS ON THE SEED. Every plantable obj (a seed, or for trees the sapling you plant)
carries farming_crop, farming_family, farming_level, farming_plant_xp, farming_check_xp and
farming_harvest_xp (tenths) in its config, and farming_useitem.rs2 / farming_actions.rs2 read them:
planting checks farming_level and pays farming_plant_xp; a grown crop whose family has a
farming_check_state pays farming_check_xp once, at Check-health; every harvested item pays
farming_harvest_xp.

ROWS. A RuneLite-style "one number per crop" does not fit every family, because what a patch
yields is random for some and fixed for others. So:

  "<crop>"            what one patch is CERTAIN to pay: planting, plus the check-health where
                      the family has one, plus the harvest where the harvest is a single pick (a
                      flower with no chance-to-save table, belladonna). A magic tree is planting +
                      check; a marigold is planting + its one pick. Named "<crop> (plant)" when
                      planting is all it is (allotments, hops, herbs, mushrooms).
  "<crop> (harvest)"  each item of a harvest that runs the lives loop (allotments, hops, herbs,
                      limpwurt): how many come off a patch is a roll, so it is a row of its own.
  "<crop> (pick)"     each fruit, berry, spine or mushroom picked from a crop that holds produce.

A tree felled from a farming patch pays Woodcutting, not Farming, so trees have no harvest row.

Which harvest path a family takes is read from farming_op1's switch; only families some patch
belongs to (farming_patch_family) are listed. The compost bin (a bucket of compost or
supercompost taken out) and raking weeds are rows too: both are repeatable.
"""
import re

from common import Action, fail

SKILL = 'farming'

ACTIONS = 'skill_farming/scripts/farming_actions.rs2'
USEITEM = 'skill_farming/scripts/farming_useitem.rs2'
BIN = 'skill_farming/scripts/farming_compostbin.rs2'
STATE = 'skill_farming/scripts/farming_state.rs2'

COVERS = [ACTIONS, USEITEM, BIN]

SKIPS = {
    'areas/area_fossil_island/scripts/fossil_camp.rs2': 'the small vines are raked to clear the way, a few xp at a time',
    'areas/area_fossil_island/scripts/fossil_forest.rs2': 'stirring ash into supercompost, about one xp a bucket',
    'quests/*': 'a quest reward is paid once, not trained',
    'levelup/scripts/levelup.rs2': 'a debug command',
    'skill_construction/scripts/poh_furniture.rs2':
        "a bagged plant built in the house pays Farming too; it is a Construction row",
    'skill_magic/scripts/lunar/lunar_farming.rs2':
        "a Lunar spell's Farming share, on top of the Magic it pays for the cast",
}


def const(ctx, name):
    """^name as an int (Ctx.int_constant: the content's own, trailing comment cut off)."""
    return ctx.int_constant(name)


def oparam(entries, ctx, name, default=0):
    v = ctx.param(entries, name)
    return default if v is None else v


def families(ctx):
    """{family number: family name} from farming.constant's ^farming_family_*."""
    out = {}
    for name in ('allotment', 'hops', 'flower', 'herb', 'bush', 'tree', 'fruit_tree', 'cactus',
                 'calquat', 'mushroom', 'belladonna', 'spirit_tree', 'seaweed', 'hardwood'):
        out[const(ctx, 'farming_family_' + name)] = name
    return out


def harvest_paths(ctx, fams):
    """{family name: the proc farming_op1 sends a grown crop to}."""
    body = ctx.section(ACTIONS, '[proc,farming_op1]')
    out = {}
    default = None
    for fam, proc in re.findall(r'case \^farming_family_(\w+) : ~(farming_\w+)\(', body):
        out[fam] = proc
    m = re.search(r'case default : ~(farming_\w+)\(', body)
    if m:
        default = m.group(1)
    if not out or default is None:
        fail('scripts/%s [proc,farming_op1] no longer switches on the family' % ACTIONS)
    for fam in fams.values():
        out.setdefault(fam, default)
    return out


def patched(ctx):
    """The families some patch belongs to (farming_patch_family)."""
    body = ctx.section(STATE, '[proc,farming_patch_family]')
    found = set(re.findall(r'return\(\^farming_family_(\w+)\)', body))
    if not found:
        fail('scripts/%s: farming_patch_family returns no family' % STATE)
    return found


def label(ctx, seed, fam, produce):
    name = ctx.obj_name(seed)
    base = re.sub(r' (seeds?|sapling|spores?)$', '', name)
    if fam == 'seaweed':
        return ctx.obj_name(produce)
    if fam in ('tree', 'fruit_tree', 'calquat', 'spirit_tree', 'hardwood'):
        return base + ' tree'
    if fam == 'bush':
        return base + ' bush'
    if produce and fam in ('hops', 'mushroom'):
        pname = ctx.obj_name(produce)
        if fam == 'mushroom' or pname.endswith(' hops'):
            return pname
    return base


def extract(ctx):
    ctx.require(USEITEM, 'def_int $level = oc_param($item, farming_level);\nif (stat(farming) < $level) {',
                'planting checks farming_level')
    ctx.require(USEITEM, '~farming_xp(oc_param($item, farming_plant_xp));', 'planting pays farming_plant_xp')
    ctx.require(ACTIONS, 'if (oc_param($seed, farming_check_state) > 0 & ~farming_checked($patch) = false) {',
                'a family with a check state is checked first')
    ctx.require(ACTIONS, '~farming_xp(oc_param($seed, farming_check_xp));', 'check-health pays farming_check_xp')
    harvest = ctx.section(ACTIONS, '[proc,farming_harvest]')
    if 'if (~farming_cts($seed) <= 0) {' not in harvest \
            or harvest.count('~farming_xp(oc_param($seed, farming_harvest_xp));') != 2:
        fail('scripts/%s: farming_harvest no longer pays farming_harvest_xp per pick, '
             'once for a crop with no chance-to-save table' % ACTIONS)
    ctx.require(ACTIONS, 'if ($low <= 0) {\n    return(0);', 'no cts_low means no chance-to-save')
    pick = ctx.section(ACTIONS, '[proc,farming_pick_produce]')
    if '~farming_xp(oc_param($seed, farming_harvest_xp));' not in pick:
        fail('scripts/%s: farming_pick_produce no longer pays farming_harvest_xp' % ACTIONS)
    for proc in ('farming_chop_tree', 'farming_spirit_tree'):
        if 'farming_xp' in ctx.section(ACTIONS, '[proc,%s]' % proc):
            fail('scripts/%s: %s now pays Farming - give it a row' % (ACTIONS, proc))

    fams = families(ctx)
    paths = harvest_paths(ctx, fams)
    have = patched(ctx)
    out = []
    for seed, entries in ctx.configs('.obj').items():
        if int(oparam(entries, ctx, 'farming_crop')) == 0:
            continue
        plant = int(oparam(entries, ctx, 'farming_plant_xp'))
        if plant <= 0:
            continue  # the scarecrow: planted, pays nothing
        famno = int(oparam(entries, ctx, 'farming_family'))
        fam = fams.get(famno)
        if fam is None:
            fail('obj %s is in farming family %d, which farming.constant does not name' % (seed, famno))
        if fam not in have:
            continue  # no patch grows it
        level = int(oparam(entries, ctx, 'farming_level', 1))
        check = int(oparam(entries, ctx, 'farming_check_xp')) \
            if int(oparam(entries, ctx, 'farming_check_state')) > 0 else 0
        hxp = int(oparam(entries, ctx, 'farming_harvest_xp'))
        produce = ctx.param(entries, 'farming_produce')
        if produce == 'null':
            produce = None
        crop = label(ctx, seed, fam, produce)
        path = paths[fam]
        certain = plant + check
        per_item = None
        if hxp > 0 and produce:
            if path == 'farming_harvest':
                if int(oparam(entries, ctx, 'farming_cts_low')) <= 0:
                    certain += hxp  # one pick and the patch is clear
                else:
                    per_item = 'harvest'
            elif path == 'farming_pick_produce':
                per_item = 'pick'
            else:
                fail('obj %s pays harvest xp, but its family goes to ~%s' % (seed, path))
        src = 'obj %s' % seed
        name = crop if certain != plant else crop + ' (plant)'
        out.append(Action(name, level, certain, seed,
                          src + (' plant + check' if check else ' plant')
                          + (' + harvest' if certain > plant + check else '')))
        if per_item:
            out.append(Action('%s (%s)' % (crop, per_item), level, hxp, produce,
                              src + ' farming_harvest_xp, each'))

    # the compost bin and the rake
    take = ctx.section(BIN, '[proc,farming_bin_take]')
    for snippet in ('def_int $xp = ^farming_compost_xp;', '$xp = ^farming_supercompost_xp;', '~farming_xp($xp);'):
        if snippet not in take:
            fail('scripts/%s farming_bin_take no longer says %r' % (BIN, snippet))
    if 'stat(farming)' in ctx.text(BIN):
        fail('scripts/%s checks a level now - read it' % BIN)
    out.append(Action('Compost', 1, const(ctx, 'farming_compost_xp'), 'bucket_compost',
                      BIN + ' ^farming_compost_xp, a bucket taken out'))
    out.append(Action('Supercompost', 1, const(ctx, 'farming_supercompost_xp'), 'bucket_supercompost',
                      BIN + ' ^farming_supercompost_xp, a bucket taken out'))
    ctx.require(USEITEM, '~farming_xp(^farming_rake_xp);', 'a rake pays per weed')
    out.append(Action('Weeds (rake)', 1, const(ctx, 'farming_rake_xp'), 'weeds',
                      USEITEM + ' ^farming_rake_xp, each'))
    return out
