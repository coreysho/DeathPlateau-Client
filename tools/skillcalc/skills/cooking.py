"""Cooking: the range-and-fire table, gnome cooking, and the handful of mixes that pay Cooking xp.

THE TABLE. cooking.rs2 looks a raw obj up in cooking_generic, checks `levelrequired` and pays
`experience` for every success; a row per dbrow that pays anything. Cooked meat from beef, rat or
bear is one row. Karambwan is the one fish with two cooks: the dbrow is the poor cook, and the
thorough cook overrides level and xp with ^karambwan_thorough_level / _xp.

GNOME COOKING is a chain, and the row is the dish: the raw batta/bowl/crunchies baked half (its
cooking_generic row), the ingredients added and baked again (the half-baked obj's own row, which pays
nothing), then either the oven finishes it (the ~gnome_batta/~gnome_bowl procs pay for the two that
are done there) or a topping does (gnome_food_finish.rs2 pays when the product has no
gnome_cooking_type left). Cocktails likewise: gnome_cocktail_finish.rs2 pays when the product is in
category gnome_cocktail, and a heating step on the way is a cooking_generic row (drunk dragon's is
where all its xp is). None of it checks a Cooking level - our gnome cooking has no level gates.

THE REST are literals in their scripts, each parsed and checked: churning, baked potato toppings,
wine, sinew, wrapping oomlie, the chocolate on a chocolate cake, pizza toppings (pizza_topping_struct), ugthanki kebab, the brewery's
vats (the brewing dbtable - one batch per row), gutting leaping fish, and Rantz's spit after the quest.
"""
import re

from common import Action, fail

SKILL = 'cooking'

COOKING = 'skill_cooking/scripts/cooking.rs2'
BATTAS = 'skill_cooking/scripts/gnome_cooking/gnome_battas.rs2'
BOWLS = 'skill_cooking/scripts/gnome_cooking/gnome_bowls.rs2'
CRUNCHIES = 'skill_cooking/scripts/gnome_cooking/gnome_crunchies.rs2'
FOOD_FINISH = 'skill_cooking/scripts/gnome_cooking/gnome_food_finish.rs2'
COCKTAIL_FINISH = 'skill_cooking/scripts/gnome_cooking/gnome_cocktail_finish.rs2'
CHURN = 'skill_cooking/scripts/churn/churn.rs2'
POTATOES = 'skill_cooking/scripts/cooking_inv/scripts/potatoes/potatoes.rs2'
WINE = 'skill_cooking/scripts/cooking_inv/scripts/wine/wine.rs2'
SINEW = 'skill_cooking/scripts/sinew.rs2'
OOMLIE = 'skill_cooking/scripts/cooking_inv/scripts/oomlie_bird_meat/oomlie_bird_meat.rs2'
CAKES = 'skill_cooking/scripts/cooking_inv/scripts/cakes/cakes.rs2'
PIZZA = 'skill_cooking/scripts/cooking_inv/scripts/pizza/pizza.rs2'
KEBAB = 'skill_cooking/scripts/cooking_inv/scripts/ugthanki_kebab/ugthanki_kebab.rs2'
BREWING = 'skill_cooking/scripts/brewing/brewing.rs2'
GUTTING = 'skill_fishing/scripts/barbarian_gutting.rs2'
CHOMPY = 'quests/quest_chompybird/scripts/raw_chompy.rs2'

COVERS = [
    COOKING, BATTAS, BOWLS, FOOD_FINISH, COCKTAIL_FINISH, CHURN, POTATOES, WINE, SINEW, OOMLIE, CAKES, PIZZA,
    KEBAB, BREWING, GUTTING, CHOMPY,
]

SKIPS = {
    'quests/*': 'a quest reward or quest step is paid once, not trained',
    'skill_magic/scripts/lunar/lunar_skilling.rs2':
        'Bake Pie is a Magic spell; its Cooking xp is the cooking_generic row already listed',
    'areas/area_gnome/scripts/gnome_restaurant.rs2':
        'Gianne\'s restaurant pays per delivered order, on top of making the dish',
}


class _Row(object):
    """An Action before the names are settled: `qualifier` is added in brackets only if another row
    has the same name with different numbers."""

    def __init__(self, name, level, xp, icon, source, qualifier=None):
        self.name, self.level, self.xp, self.icon = name, level, xp, icon
        self.source, self.qualifier = source, qualifier


def _int(value, default=0):
    if value in (None, '', 'null'):
        return default
    return int(value)


def _search(rel, pattern, text, why, flags=re.S):
    m = re.search(pattern, text, flags)
    if not m:
        fail('scripts/%s no longer matches %s (%s)' % (rel, pattern, why))
    return m


# ------------------------------------------------------------------- the range-and-fire table

def _generic_rows(ctx):
    ctx.require(COOKING, 'db_find(cooking_generic:uncooked, $uncooked_item);')
    ctx.require(COOKING, 'def_int $levelrequired = db_getfield($data,cooking_generic:levelrequired,0);',
                'the level a raw obj needs')
    ctx.require(COOKING, 'if (stat(cooking) < $levelrequired) {')
    ctx.require(COOKING, 'def_int $experience = db_getfield($data,cooking_generic:experience,0);',
                'the xp a cook pays')
    ctx.require(COOKING, 'stat_advance(cooking, $experience);')
    out = []
    for row, cols, src in ctx.dbrows('cooking_generic'):
        out.append((row, ctx.col(cols, 'uncooked'), ctx.col(cols, 'cooked'),
                    _int(ctx.col(cols, 'levelrequired'), 1), _int(ctx.col(cols, 'experience')), src))
    return out


def _karambwan(ctx, generic):
    ctx.require(COOKING, 'if ($uncooked_item = tbwt_raw_karambwan & ~tbwt_karambwan_taught = true) {',
                'the thorough cook')
    ctx.require(COOKING, 'if (stat(cooking) < ^karambwan_thorough_level) {')
    ctx.require(COOKING, '$cooked_item = tbwt_cooked_karambwan;')
    ctx.require(COOKING, '$experience = ^karambwan_thorough_xp;')
    if not any(raw == 'tbwt_raw_karambwan' for _r, raw, _c, _l, _x, _s in generic):
        fail('cooking_generic has no tbwt_raw_karambwan row for the thorough cook to override')
    return [_Row(ctx.obj_name('tbwt_cooked_karambwan'), ctx.int_constant('karambwan_thorough_level'),
                 ctx.int_constant('karambwan_thorough_xp'), 'tbwt_cooked_karambwan',
                 '%s ^karambwan_thorough_xp' % COOKING, 'thorough')]


# ------------------------------------------------------------------- gnome cooking

def _gnome_type(ctx, obj):
    value = ctx.obj_param(obj, 'gnome_cooking_type')
    return None if value in (None, 'null') else value


def _gnome_food(ctx, generic):
    """The finished battas, bowls and crunchies, each with the xp of its whole chain."""
    switch = ctx.section(COOKING, '[label,cook_item]')
    procs = re.findall(r'case (\w+) : \$cooked_item = ~(\w+);', switch)
    if not procs:
        fail('%s: [label,cook_item] no longer hands half-baked dishes to a gnome proc' % COOKING)
    ctx.require(COOKING, 'if ($cooked_item = half_baked_batta | $cooked_item = half_baked_bowl | '
                         '$cooked_item = half_baked_crunchy) {')

    finish = ctx.section(FOOD_FINISH, '[label,gnome_topping_add]')
    topping_xp = int(_search(FOOD_FINISH, r'if \(oc_param\(\$product, gnome_cooking_type\) = null\) '
                             r'\{ // finished\s*stat_advance\(cooking, (\d+)\);', finish,
                             'a topping pays when the dish is finished').group(1))
    edges = {}
    current = None
    for line in ctx.section(FOOD_FINISH, '[label,finish_gnome_food]').split('\n'):
        case = re.search(r'case ([\w+]+) :', line)
        if case and ctx.configs('.obj').get(case.group(1)) is not None \
                and _gnome_type(ctx, case.group(1)) is not None:
            current = case.group(1)
        add = re.search(r'@gnome_topping_add\(\$food, \$ingredient, \w+, ([\w+]+), \w+\);', line)
        if add and current and not add.group(1).startswith('spoilt'):
            edges.setdefault(current, set()).add(add.group(1))
    if not edges:
        fail('%s: no topping recipes found in [label,finish_gnome_food]' % FOOD_FINISH)

    def finished(start, seen):
        if start in seen:
            return set()
        seen.add(start)
        if _gnome_type(ctx, start) is None:
            return {start}
        out = set()
        for nxt in edges.get(start, ()):
            out |= finished(nxt, seen)
        return out

    files = {'gnome_batta': BATTAS, 'gnome_bowl': BOWLS, 'gnome_crunchies': CRUNCHIES}
    rows = []
    for half, proc in procs:
        base = [x for _r, _raw, cooked, _l, x, _s in generic if cooked == half]
        again = [x for _r, raw, _c, _l, x, _s in generic if raw == half]
        if len(base) != 1 or len(again) != 1:
            fail('cooking_generic should have one row baking %s and one baking it again' % half)
        rel = files.get(proc)
        if rel is None:
            fail('%s hands %s to ~%s, which this module does not know' % (COOKING, half, proc))
        body = ctx.section(rel, '[proc,%s]' % proc)
        returns = re.findall(r'\{\s*(?:stat_advance\(cooking, (\d+)\);[^\n]*\n\s*)?return\((\S+?)\);\s*\}', body)
        if not returns:
            fail('%s: ~%s returns no dish any more' % (rel, proc))
        for oven_xp, product in returns:
            if product.startswith('spoilt'):
                continue
            dishes = finished(product, set())
            if not dishes:
                fail('%s: %s leads to no finished dish' % (rel, product))
            for dish in dishes:
                if _gnome_type(ctx, product) is None:
                    xp = _int(oven_xp)
                    how = 'oven'
                else:
                    if oven_xp:
                        fail('%s: ~%s pays for %s, which is not finished' % (rel, proc, product))
                    xp = topping_xp
                    how = 'topping'
                total = base[0] + again[0] + xp
                rows.append(_Row(ctx.obj_name(dish), 1, total, dish,
                                 '%s: bake %d + %d, %s %d' % (rel, base[0], again[0], how, xp)))
    return rows


def _gnome_cocktails(ctx, generic):
    """The finished cocktails, and the raw objs of every cooking_generic row on their way."""
    add = ctx.section(COCKTAIL_FINISH, '[label,gnome_drink_add]')
    finish_xp = int(_search(COCKTAIL_FINISH, r'if \(oc_category\(\$product\) = gnome_cocktail\) '
                            r'\{ // finished\s*stat_advance\(cooking, (\d+)\);', add,
                            'a cocktail pays when it is finished').group(1))
    edges = {}
    for src, product in re.findall(r'case ([\w+]+) : @gnome_drink_add\(\$cocktail, \$ingredient, \w+, ([\w+]+), \w+\);',
                                   ctx.section(COCKTAIL_FINISH, '[label,finish_cocktail]')):
        if src == product:
            continue
        cocktail = ctx.field(ctx.obj(product), 'category') == 'gnome_cocktail'
        edges.setdefault(src, []).append((product, finish_xp if cocktail else 0, 'finish'))
    if not edges:
        fail('%s: no cocktail recipes in [label,finish_cocktail]' % COCKTAIL_FINISH)
    nodes = set(edges) | {p for v in edges.values() for p, _x, _h in v}
    heated = set()
    for row, raw, cooked, _l, xp, _s in generic:
        if raw in nodes:
            edges.setdefault(raw, []).append((cooked, xp, 'heat'))
            heated.add(raw)
    targets = {p for v in edges.values() for p, _x, _h in v}
    roots = [n for n in edges if n not in targets]
    rows = []

    def walk(node, total, path):
        if ctx.field(ctx.obj(node), 'category') == 'gnome_cocktail':
            rows.append(_Row(ctx.obj_name(node), 1, total, node, '%s: %s' % (COCKTAIL_FINISH, ' + '.join(path))))
            return
        for nxt, xp, how in edges.get(node, ()):
            walk(nxt, total + xp, path + (['%s %d' % (how, xp)] if xp else []))

    for root in sorted(roots):
        walk(root, 0, [])
    if not rows:
        fail('%s: no finished cocktail found' % COCKTAIL_FINISH)
    return rows, heated


# ------------------------------------------------------------------- the literals

def _churn(ctx):
    body = ctx.section(CHURN, '[label,churn_go]')
    if 'if (stat(cooking) < $level) {' not in body:
        fail('%s: [label,churn_go] no longer checks $level' % CHURN)
    ctx.require(CHURN, 'stat_advance(cooking, $xp);')
    rows = []
    for src, dst, level, xp in re.findall(r'@churn_go\((\w+), (\w+), (\d+), (\d+)\);', ctx.text(CHURN)):
        rows.append(_Row(ctx.obj_name(dst), int(level), int(xp), dst, CHURN,
                         'from ' + ctx.obj_name(src).split(' ')[-1].lower()))
    if not rows:
        fail('%s has no @churn_go calls' % CHURN)
    return rows


def _potatoes(ctx):
    rows = []
    for label, product in (('make_potato_butter', 'potato_butter'), ('make_cheese_potato', 'potato_cheese')):
        body = ctx.section(POTATOES, '[label,%s]' % label)
        level = _search(POTATOES, r'if \(stat_base\(cooking\) < (\d+)\)', body, 'the level check')
        xp = _search(POTATOES, r'inv_add\(inv, %s, 1\);\s*stat_advance\(cooking, (\d+)\);' % product, body, 'the xp')
        rows.append(_Row(ctx.obj_name(product), int(level.group(1)), int(xp.group(1)), product,
                         '%s [label,%s]' % (POTATOES, label)))
    return rows


def _wine(ctx):
    level = _search(WINE, r'if \(stat\(cooking\) < (\d+)\)', ctx.section(WINE, '[label,make_wine]'), 'the level check')
    timer = ctx.section(WINE, '[timer,fermenting_wine]')
    xp = _search(WINE, r'stat_advance\(cooking, (\d+)\);\s*\} else \{\s*// if skilling roll is failed\s*'
                       r'inv_add\(inv, jug_bad_wine, 1\);', timer, 'the xp per jug')
    ctx.require(WINE, 'inv_add(inv, jug_wine, 1);')
    return [_Row(ctx.obj_name('jug_wine'), int(level.group(1)), int(xp.group(1)), 'jug_wine', WINE)]


def _sinew(ctx):
    body = ctx.section(SINEW, '[proc,dry_sinew]')
    xp = _search(SINEW, r'inv_add\(inv, (\w+), 1\);\s*stat_advance\(cooking, (\d+)\);', body, 'the xp')
    if 'stat(cooking)' in body:
        fail('%s: drying sinew checks a level now' % SINEW)
    return [_Row(ctx.obj_name(xp.group(1)), 1, int(xp.group(2)), xp.group(1), SINEW)]


def _oomlie(ctx):
    body = ctx.section(OOMLIE, '[label,make_oomlie_wrap]')
    level = _search(OOMLIE, r'if \(stat\(cooking\) < (\d+)\)', body, 'the level check')
    product = _search(OOMLIE, r'inv_add\(inv, (\w+), 1\);', body, 'the product').group(1)
    xp = _search(OOMLIE, r'stat_advance\(cooking, (\d+)\);', body, 'the xp')
    return [_Row(ctx.obj_name(product), int(level.group(1)), int(xp.group(1)), product, OOMLIE)]


def _chocolate_cake(ctx):
    # The baked cake is a cooking_generic row; this is the chocolate added to it afterwards.
    body = ctx.section(CAKES, '[label,make_chocolate_cake]')
    level = _search(CAKES, r'if \(stat\(cooking\) < (\d+)\)', body, 'the level check')
    xp = _search(CAKES, r'inv_add\(inv, chocolate_cake, 1\);.*?\s*stat_advance\(cooking, (\d+)\);', body, 'the xp')
    return [_Row(ctx.obj_name('chocolate_cake'), int(level.group(1)), int(xp.group(1)), 'chocolate_cake',
                 '%s [label,make_chocolate_cake]' % CAKES)]


def _pizza(ctx):
    body = ctx.section(PIZZA, '[label,make_pizza_with_topping]')
    for snippet in ('def_struct $struct = oc_param($ingredient, pizza_topping_struct);',
                    'if (stat(cooking) < struct_param($struct, levelrequired)) {',
                    'inv_add(inv, struct_param($struct, product), 1);',
                    'stat_advance(cooking, struct_param($struct, productexp));'):
        if snippet not in body:
            fail('%s: [label,make_pizza_with_topping] no longer says %r' % (PIZZA, snippet))
    structs = set()
    for _name, entries in ctx.configs('.obj').items():
        s = ctx.param(entries, 'pizza_topping_struct')
        if s and s != 'null':
            structs.add(s)
    rows = []
    for s in sorted(structs):
        entries = ctx.struct(s)
        product = ctx.param(entries, 'product')
        rows.append(_Row(ctx.obj_name(product), _int(ctx.param(entries, 'levelrequired'), 1),
                         _int(ctx.param(entries, 'productexp')), product, 'pizza.struct %s' % s))
    return rows


def _kebab(ctx):
    body = ctx.section(KEBAB, '[label,make_ugthanki_kebab]')
    xp = _search(KEBAB, r'stat_advance\(cooking, (\d+)\);', body, 'the xp')
    made = re.findall(r'inv_add\(inv, (\w+), 1\);', body[:xp.start()])
    if not made or 'stat(cooking)' in body:
        fail('%s: the kebab no longer adds the kebab before its xp, or checks a level now' % KEBAB)
    return [_Row(ctx.obj_name(made[-1]), 1, int(xp.group(1)), made[-1], KEBAB)]


def _brewing(ctx):
    ctx.require(BREWING, 'def_int $level = db_getfield($row, brewing:level, 0);', 'the level a brew needs')
    ctx.require(BREWING, 'if (stat(cooking) < $level) {')
    ctx.require(BREWING, 'stat_advance(cooking, db_getfield($row, brewing:experience, 0));', 'the xp a batch pays')
    rows = []
    for row, cols, src in ctx.dbrows('brewing'):
        drink = ctx.col(cols, 'drink')
        rows.append(_Row(ctx.obj_name(drink) + ' (vat)', _int(ctx.col(cols, 'level'), 1),
                         _int(ctx.col(cols, 'experience')), drink, '%s %s' % (src, row)))
    return rows


def _gutting(ctx):
    body = ctx.section(GUTTING, '[proc,barbfish_gut]')
    eggs = _search(GUTTING, r'def_namedobj \$eggs = (\w+);', body, 'the default eggs').group(1)
    xp = int(_search(GUTTING, r'def_int \$exp = (\d+);', body, 'the default xp').group(1))
    if 'stat_advance(cooking, $exp);' not in body or 'stat(cooking)' in body.split('random($in)')[0]:
        fail('%s: ~barbfish_gut no longer pays $exp without a level check' % GUTTING)
    found = {eggs: xp}
    for case in re.split(r'\n\s*case ', body)[1:]:
        case = case.split('\n    case')[0]
        e = re.search(r'\$eggs = (\w+);', case)
        x = re.search(r'\$exp = (\d+);', case)
        found[e.group(1) if e else eggs] = int(x.group(1)) if x else xp
    return [_Row(ctx.obj_name(obj), 1, x, obj, GUTTING, 'gutting') for obj, x in found.items()]


def _chompy(ctx):
    level = _search(CHOMPY, r'\[oplocu,multi_chompybird_spitroast_entity\]\s*if \(stat\(cooking\) < (\d+)\)',
                    ctx.text(CHOMPY), 'the spit-roast level check')
    body = ctx.section(CHOMPY, '[label,cook_chompy_offquest]')
    xp = _search(CHOMPY, r'inv_add\(inv, cooked_chompy, 1\);\s*stat_advance\(cooking, (\d+)\);', body, 'the xp')
    return [_Row(ctx.obj_name('cooked_chompy') + " (Rantz's spit)", int(level.group(1)), int(xp.group(1)),
                 'cooked_chompy', '%s [label,cook_chompy_offquest]' % CHOMPY)]


# ------------------------------------------------------------------- together

def extract(ctx):
    generic = _generic_rows(ctx)
    gnome_food = _gnome_food(ctx, generic)
    cocktails, heated = _gnome_cocktails(ctx, generic)
    halves = set(re.findall(r'case (\w+) : \$cooked_item = ~\w+;', ctx.section(COOKING, '[label,cook_item]')))
    rows = []
    for row, raw, cooked, level, xp, src in generic:
        if xp <= 0 or cooked in halves or raw in halves or raw in heated:
            continue  # nothing, or a step of a gnome dish or cocktail that has its own row
        qualifier = 'poor' if raw == 'tbwt_raw_karambwan' else ctx.obj_name(raw).lower()
        rows.append(_Row(ctx.obj_name(cooked), level, xp, cooked, '%s %s' % (src, row), qualifier))
    rows += _karambwan(ctx, generic) + gnome_food + cocktails
    rows += _churn(ctx) + _potatoes(ctx) + _wine(ctx) + _sinew(ctx) + _oomlie(ctx) + _chocolate_cake(ctx)
    rows += _pizza(ctx)
    rows += _kebab(ctx) + _brewing(ctx) + _gutting(ctx) + _chompy(ctx)

    by_name = {}
    for r in rows:
        by_name.setdefault(r.name, []).append(r)
    out = []
    for name, group in by_name.items():
        distinct = {(r.level, r.xp) for r in group}
        seen = set()
        for r in group:
            if (r.level, r.xp) in seen:
                continue  # the same cook from another raw obj (beef, rat, bear)
            seen.add((r.level, r.xp))
            label = name
            if len(distinct) > 1:
                if not r.qualifier:
                    fail('two different %s rows and nothing to tell them apart' % name)
                label = '%s (%s)' % (name, r.qualifier)
            out.append(Action(label, r.level, r.xp, r.icon, r.source))
    return out
