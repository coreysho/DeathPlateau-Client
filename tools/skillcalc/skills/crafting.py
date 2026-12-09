"""Crafting: gems, glass, pottery, spinning, jewellery, silver, leather and the smaller trades.

Most of it is data the scripts read through a struct on an obj or a dbrow, and a row is made for every
one a script can actually reach:

  gems         gem_cutting_table, for the uncut gems the chisel trigger sends to @crafting_gem
  glass        crafting_glass_struct of every obj glass.rs2's panel buttons make; molten glass itself
               is the furnace's literal
  pottery      crafting_pottery_struct: shaping pays processexp at levelrequire; firing pays productexp
               and checks no level at all (pottery.rs2 says so)
  spinning     crafting_spinning_struct of the objs that carry one
  jewellery    crafting_jewelry_struct of every obj the gold panel puts in its strips (the invis_*
               stand-ins it sets and the gold items the invs stock), of silver_casting.rs2's products,
               and of the bracelets and opal pieces furnace_gems.rs2's menus offer
  leather      craft_leather_table, for every product leather.rs2 names or a dragonhide row offers
  studded      crafting_studded_struct of the two products studded.rs2 makes
  battlestaves crafting_staff_struct of the orbs battlestaves.rs2 takes
  xerician     the recipe constants xerician.rs2's ~xerician_recipe returns
  snakeskin    the same for snakeskin.rs2's ~snakeskin_recipe
  weaving      the same for weaving.rs2's ~weave_recipe (sacks and baskets on a loom)

and the literals, each parsed out of its script: stringing an amulet (one flat amount for all), dyeing
a cape, the Slayer ring, and the Crafting half of chiselling wolf bone arrowtips.

"""
import re

from common import Action, fail

SKILL = 'crafting'

GEM = 'skill_crafting/scripts/gem/uncut_gem.rs2'
GLASS = 'skill_crafting/scripts/glass/glass.rs2'
POTTERY = 'skill_crafting/scripts/pottery/pottery.rs2'
SPINNING = 'skill_crafting/scripts/spinning/spinning.rs2'
JEWELLERY = 'skill_crafting/scripts/jewellery/jewellery.rs2'
SILVER = 'skill_crafting/scripts/jewellery/silver_casting.rs2'
FURNACE_GEMS = 'skill_crafting/scripts/jewellery/furnace_gems.rs2'
STRINGING = 'skill_crafting/scripts/jewellery/stringing.rs2'
LEATHER = 'skill_crafting/scripts/leather/leather.rs2'
STUDDED = 'skill_crafting/scripts/studded/studded.rs2'
STAVES = 'skill_crafting/scripts/battlestaves/battlestaves.rs2'
XERICIAN = 'skill_crafting/scripts/xerician.rs2'
SNAKESKIN = 'skill_crafting/scripts/snakeskin.rs2'
WEAVING = 'skill_crafting/scripts/weaving/weaving.rs2'
DYE = 'skill_crafting/scripts/dye_cape/dye_cape.rs2'
SLAYER = 'skill_slayer/scripts/slayer_rewards.rs2'
OGRE = 'skill_fletching/scripts/ogre_arrows.rs2'

COVERS = [GEM, GLASS, POTTERY, SPINNING, JEWELLERY, SILVER, FURNACE_GEMS, STRINGING, LEATHER, STUDDED, STAVES, XERICIAN,
          SNAKESKIN, WEAVING, DYE, SLAYER, OGRE]

SKIPS = {
    'quests/*': 'a quest reward or quest step is paid once, not trained',
    'areas/area_zulrah/scripts/serpentine_helm.rs2': 'one helm per serpentine visage, a rare Zulrah drop',
    'minigames/game_trawler/scripts/trawler_net.rs2': 'mending the net is part of the Fishing Trawler minigame',
    'skill_farming/scripts/amulet_of_nature.rs2': 'stringing one special amulet, the same flat xp as any amulet',
    'skill_magic/scripts/lunar/lunar_skilling.rs2': 'Superglass Make and String Jewellery are Magic spells',
}


def _search(rel, pattern, text, why, flags=re.S):
    m = re.search(pattern, text, flags)
    if not m:
        fail('scripts/%s no longer matches %s (%s)' % (rel, pattern, why))
    return m


def _param_default(ctx, name):
    entries = ctx.configs('.param').get(name)
    if entries is None:
        fail('param %s is not configured' % name)
    return ctx.field(entries, 'default')


def _sp(ctx, entries, name):
    """A struct's int param, or the param's configured default."""
    value = ctx.param(entries, name)
    if value is None:
        value = _param_default(ctx, name)
    return 0 if value in (None, 'null', '') else int(value)


def _struct_of(ctx, obj, param):
    s = ctx.obj_param(obj, param)
    if s in (None, 'null'):
        fail('obj %s has no %s' % (obj, param))
    return s, ctx.struct(s)


def _requires(ctx, rel, *snippets):
    for s in snippets:
        ctx.require(rel, s)


def _gems(ctx):
    _requires(ctx, GEM, 'def_int $level = db_getfield($data, gem_cutting_table:level, 0);',
              'if (stat(crafting) < $level) {',
              'stat_advance(crafting, db_getfield($data, gem_cutting_table:experience, 0));')
    case = _search(GEM, r'case ([\w, ]+) : @crafting_gem\(last_useitem\);', ctx.text(GEM), 'the chisel sends uncut gems')
    reached = {g.strip() for g in case.group(1).split(',')}
    out = []
    for row, cols, src in ctx.dbrows('gem_cutting_table'):
        uncut = ctx.col(cols, 'uncut_gem')
        if uncut not in reached:
            continue
        cut = ctx.col(cols, 'cut_gem')
        out.append(Action(ctx.obj_name(cut), int(ctx.col(cols, 'level', '1')), int(ctx.col(cols, 'experience')),
                          cut, '%s %s' % (src, row)))
    return out


def _glass(ctx):
    smelt = ctx.section(GLASS, '[label,smelt_glass]')
    level = _search(GLASS, r'if \(stat\(crafting\) < (\d+)\)', smelt, 'the level check')
    xp = _search(GLASS, r'stat_advance\(crafting, (\d+)\);', smelt, 'the xp')
    made = re.findall(r'inv_add\(inv, (\w+), 1\);', smelt[:xp.start()])
    out = [Action(ctx.obj_name(made[-1]), int(level.group(1)), int(xp.group(1)), made[-1],
                  '%s [label,smelt_glass]' % GLASS)]
    run = ctx.section(GLASS, '[queue,glass_craft_run]')
    for s in ('if (stat(crafting) < struct_param($struct, levelrequire)) {',
              'stat_advance(crafting, struct_param($struct, productexp));'):
        if s not in run:
            fail('%s: [queue,glass_craft_run] no longer says %r' % (GLASS, s))
    seen = set()
    for obj in re.findall(r'@crafting_glass\((\w+), ', ctx.text(GLASS)):
        if obj in seen:
            continue
        seen.add(obj)
        s, entries = _struct_of(ctx, obj, 'crafting_glass_struct')
        product = ctx.param(entries, 'product') or obj
        out.append(Action(ctx.obj_name(product), _sp(ctx, entries, 'levelrequire'), _sp(ctx, entries, 'productexp'),
                          product, 'glass.struct %s' % s))
    return out


def _pottery(ctx):
    shape = ctx.section(POTTERY, '[label,craft_pottery]')
    fire = ctx.section(POTTERY, '[label,fire_pottery]')
    for body, s in ((shape, 'if (stat(crafting) < $level)'), (shape, 'stat_advance(crafting, struct_param($struct, processexp));'),
                    (fire, 'stat_advance(crafting, struct_param($struct, productexp));')):
        if s not in body:
            fail('%s no longer says %r' % (POTTERY, s))
    if 'stat(crafting)' in fire:
        fail('%s: firing checks a level now' % POTTERY)
    unfired = _search(POTTERY, r'case ([\w, ]+) : @fire_pottery\(last_useslot\);', ctx.text(POTTERY), 'what fires')
    out = []
    for obj in [o.strip() for o in unfired.group(1).split(',')]:
        s, entries = _struct_of(ctx, obj, 'crafting_pottery_struct')
        product = ctx.param(entries, 'product')
        out.append(Action(ctx.obj_name(obj), _sp(ctx, entries, 'levelrequire'), _sp(ctx, entries, 'processexp'),
                          obj, 'pottery.struct %s processexp' % s))
        out.append(Action(ctx.obj_name(product) + ' (fired)', 1, _sp(ctx, entries, 'productexp'),
                          product, 'pottery.struct %s productexp' % s))
    return out


def _spinning(ctx):
    _requires(ctx, SPINNING, 'def_int $level = struct_param($struct, levelrequire);',
              'stat_advance(crafting, struct_param($struct, productexp));')
    case = ctx.section(SPINNING, '[proc,spinning_ingredient]')
    out = []
    for product, ingredient in re.findall(r'case (\w+) : return\((\w+)\);', case):
        if product == 'default':
            continue
        s = ctx.obj_param(ingredient, 'crafting_spinning_struct')
        if s in (None, 'null'):
            continue  # no struct on the obj: spinning it pays nothing
        entries = ctx.struct(s)
        made = ctx.param(entries, 'product')
        out.append(Action(ctx.obj_name(made), _sp(ctx, entries, 'levelrequire'), _sp(ctx, entries, 'productexp'),
                          made, 'spinning.struct %s' % s))
    if not out:
        fail('%s: nothing spins' % SPINNING)
    return out


def _jewellery(ctx):
    gold = ctx.section(JEWELLERY, '[label,craft_gold]')
    for s in ('def_struct $struct = oc_param($jewelry_obj, crafting_jewelry_struct);',
              'def_int $level = struct_param($struct, levelrequired);',
              'def_int $productexp = struct_param($struct, productexp);'):
        if s not in gold:
            fail('%s: [label,craft_gold] no longer says %r' % (JEWELLERY, s))
    ctx.require(JEWELLERY, 'stat_advance(crafting, $productexp);')
    objs = []
    for inv in sorted(set(re.findall(r'inv_setslot\((crafting_make_\w+), \d+, (\w+), 1\);', ctx.text(JEWELLERY)))):
        objs.append(inv[1])
    invs = ctx.configs('.inv')
    for inv in sorted(set(re.findall(r'@craft_gold\((crafting_make_\w+),', ctx.text(JEWELLERY)))):
        for key, value in invs.get(inv) or []:
            if key.startswith('stock'):
                objs.append(value.split(',')[0])
    run = ctx.section(SILVER, '[queue,silver_casting_run]')
    for s in ('def_struct $struct = oc_param($product, crafting_jewelry_struct);',
              'def_int $level = struct_param($struct, levelrequired);',
              'stat_advance(crafting, struct_param($struct, productexp));'):
        if s not in run:
            fail('%s: [queue,silver_casting_run] no longer says %r' % (SILVER, s))
    objs += re.findall(r'@silver_casting_go\((\w+), \w+, \d+\);', ctx.text(SILVER))
    run = ctx.section(FURNACE_GEMS, '[queue,furnace_jewellery_run]')
    for s in ('def_struct $struct = oc_param($product, crafting_jewelry_struct);',
              'def_int $level = struct_param($struct, levelrequired);',
              'stat_advance(crafting, struct_param($struct, productexp));'):
        if s not in run:
            fail('%s: [queue,furnace_jewellery_run] no longer says %r' % (FURNACE_GEMS, s))
    gems = [g for g in re.findall(r'\$c\d = (\w+);', ctx.section(FURNACE_GEMS, '[proc,furnace_gem_open]')) if g != 'null']
    gems += re.findall(r'~furnace_jewellery_pick\((\w+),', ctx.section(FURNACE_GEMS, '[proc,furnace_bracelet_mould_open]'))
    if not gems:
        fail('%s: the furnace menus offer nothing' % FURNACE_GEMS)
    objs += gems
    out = []
    seen = set()
    for obj in objs:
        s, entries = _struct_of(ctx, obj, 'crafting_jewelry_struct')
        if s in seen:
            continue
        seen.add(s)
        product = ctx.param(entries, 'product')
        out.append(Action(ctx.obj_name(product), _sp(ctx, entries, 'levelrequired'), _sp(ctx, entries, 'productexp'),
                          product, 'jewellery.struct %s' % s))
    return out


def _stringing(ctx):
    body = ctx.section(STRINGING, '[label,string_amulet]')
    xp = _search(STRINGING, r'stat_advance\(crafting, (\d+)\);', body, 'the flat xp')
    if 'stat(crafting)' in body:
        fail('%s: stringing checks a level now' % STRINGING)
    return [Action('String an amulet', 1, int(xp.group(1)), 'ball_of_wool', '%s [label,string_amulet]' % STRINGING)]


def _leather(ctx):
    body = ctx.section(LEATHER, '[label,craft_leather]')
    for s in ('def_int $level = db_getfield($product_data, craft_leather_table:levelrequired, 0);',
              'if (stat(crafting) < $level) {',
              'stat_advance(crafting, db_getfield($product_data, craft_leather_table:productexp, 0));'):
        if s not in body:
            fail('%s: [label,craft_leather] no longer says %r' % (LEATHER, s))
    ctx.require(LEATHER, '$interface_item1, $interface_item2, $interface_item3 = db_getfield($leather_data, '
                         'dhide_interface_table:interface_items, 0);')
    reached = set(re.findall(r'@craft_leather\((\w+)\);', ctx.text(LEATHER)))
    for _row, cols, _src in ctx.dbrows('dhide_interface_table'):
        reached |= set(ctx.col(cols, 'interface_items', '').split(','))
    out = []
    for row, cols, src in ctx.dbrows('craft_leather_table'):
        product = ctx.col(cols, 'product')
        if product not in reached:
            continue
        out.append(Action(ctx.obj_name(product), int(ctx.col(cols, 'levelrequired', '1')),
                          int(ctx.col(cols, 'productexp')), product, '%s %s' % (src, row)))
    return out


def _struct_products(ctx, rel, label, call, param, level, xp):
    body = ctx.section(rel, label)
    for s in ('stat(crafting) < struct_param($struct, %s)' % level if level != 'levelrequire'
              else 'def_int $level = struct_param($struct, levelrequire);',
              'stat_advance(crafting, struct_param($struct, %s));' % xp):
        if s not in body:
            fail('%s: %s no longer says %r' % (rel, label, s))
    out = []
    seen = set()
    for obj in re.findall(call, ctx.text(rel)):
        for o in [x.strip() for x in obj.split(',')]:
            s, entries = _struct_of(ctx, o, param)
            if s in seen:
                continue
            seen.add(s)
            product = ctx.param(entries, 'product')
            out.append(Action(ctx.obj_name(product), _sp(ctx, entries, level), _sp(ctx, entries, xp), product,
                              '%s %s' % (param, s)))
    if not out:
        fail('%s makes nothing' % rel)
    return out


def _recipes(ctx, rel, sew, recipe):
    """A xerician.rs2-shaped script: ~<sew> checks $level and pays $xp, and ~<recipe> returns
    (^level, ..., ^xp) per product: the level first and the xp last."""
    body = ctx.section(rel, '[proc,%s]' % sew)
    if 'stat(crafting) < $level' not in body or 'stat_advance(crafting, $xp);' not in body:
        fail('%s: ~%s no longer checks $level and pays $xp' % (rel, sew))
    out = []
    for product, level, xp in re.findall(r'case (\w+) : return\(\^(\w+), [^;]*?\^(\w+)\);',
                                         ctx.section(rel, '[proc,%s]' % recipe)):
        out.append(Action(ctx.obj_name(product), ctx.int_constant(level), ctx.int_constant(xp), product,
                          '%s ^%s' % (rel, xp)))
    if not out:
        fail('%s: no recipes in ~%s' % (rel, recipe))
    return out


def _dye(ctx):
    body = ctx.section(DYE, '[label,craft_capes]')
    xp = _search(DYE, r'stat_advance\(crafting, (\d+)\);', body, 'the xp')
    if 'stat(crafting)' in body:
        fail('%s: dyeing checks a level now' % DYE)
    cape = _search(DYE, r'@craft_capes\((\w+_cape), \w+\);', ctx.text(DYE), 'a cape to show').group(1)
    return [Action('Dye a cape', 1, int(xp.group(1)), cape, '%s [label,craft_capes]' % DYE)]


def _slayer_ring(ctx):
    body = ctx.section(SLAYER, '[label,slayer_craft_ring]')
    level = _search(SLAYER, r'if \(stat\(crafting\) < (\d+)\)', body, 'the level check')
    xp = _search(SLAYER, r'stat_advance\(crafting, (\d+)\);', body, 'the xp')
    made = re.findall(r'inv_add\(inv, (\w+), 1\);', body[:xp.start()])
    return [Action(ctx.obj_name(made[-1]), int(level.group(1)), int(xp.group(1)), made[-1],
                   '%s [label,slayer_craft_ring]' % SLAYER)]


def _wolf_bone_tips(ctx):
    body = ctx.section(OGRE, '[label,make_wolf_bone_tips]')
    level = _search(OGRE, r'if \(stat\(crafting\) < (\d+)\)', body, 'the Crafting level check')
    xp = _search(OGRE, r'stat_advance\(crafting, multiply\(\$tip_count, (\d+)\)\);', body, 'the xp per tip')
    tip = _search(OGRE, r'inv_add\(inv, (\w+), \$tip_count\);', body, 'the tips').group(1)
    return [Action(ctx.obj_name(tip), int(level.group(1)), int(xp.group(1)), tip,
                   '%s [label,make_wolf_bone_tips], per tip' % OGRE)]


def extract(ctx):
    out = _gems(ctx) + _glass(ctx) + _pottery(ctx) + _spinning(ctx) + _jewellery(ctx) + _stringing(ctx)
    out += _leather(ctx)
    out += _struct_products(ctx, STUDDED, '[label,craft_studded]', r'@craft_studded\((\w+)\);',
                            'crafting_studded_struct', 'levelrequired', 'productexp')
    out += _struct_products(ctx, STAVES, '[label,craft_staff]', r'case ([\w, ]+) : @craft_staff\(last_useslot\);',
                            'crafting_staff_struct', 'levelrequire', 'productexp')
    out += _recipes(ctx, XERICIAN, 'sew_xerician', 'xerician_recipe')
    out += _recipes(ctx, SNAKESKIN, 'sew_snakeskin', 'snakeskin_recipe')
    out += _recipes(ctx, WEAVING, 'weave_one', 'weave_recipe')
    out += _dye(ctx) + _slayer_ring(ctx) + _wolf_bone_tips(ctx)
    return out
