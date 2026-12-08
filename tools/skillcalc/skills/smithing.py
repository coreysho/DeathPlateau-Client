"""Smithing: smelting a bar, smithing an item at the anvil, and the anvil's odd jobs.

SMELTING. smelting.rs2 turns an ore (category_91) into the bar its `smeltsto` param names (coal
and iron-with-coal into steel), and pays the bar's smelting_struct: `levelrequired` and
`productexp`. The Smelt window, Superheat Item and the Blast Furnace all read the same struct, so
they are the same rows. Goldsmith gauntlets multiply a gold bar's xp - the one option here.

THE ANVIL. smithing.rs2 looks the clicked item up in the `smithing` dbtable, checks its
`levelrequired`, and pays `experience` where a row has one and otherwise bar_amount times the
bar's smithing_anvil_struct `xpperbar`. A row is only reachable if the window can show it: its
ifproduct is in one of the invs smithing.rs2 transmits, or the blurite chooser offers it.

THE REST - cannonballs, the dragon square shield, godsword shards, the mithril grapple tip, the
dragonfire shield and Belle's folly - each pays a literal or a ^constant from its own script,
parsed out of it.
"""
import re

from common import Action, Bonus, fail

SKILL = 'smithing'

SMELT = 'skill_smithing/scripts/smelting/smelting.rs2'
CANNON = 'skill_smithing/scripts/smelting/cannonballs.rs2'
ANVIL = 'skill_smithing/scripts/smithing/smithing.rs2'
DRAGON_SQ = 'skill_smithing/scripts/smithing/dragon_sq.rs2'
GODSWORD = 'bosses/godwars/scripts/godsword.rs2'
GRAPPLE = 'bosses/godwars/scripts/gwd_grapple.rs2'
DFS = 'dragonfire_shield/scripts/dragonfire_shield.rs2'
BELLE = 'drop_tables/scripts/belles_folly.rs2'

COVERS = [
    SMELT,
    CANNON,
    ANVIL,
    DRAGON_SQ,
    GODSWORD,
    GRAPPLE,
    DFS,
    BELLE,
    # Same bars, same smelting_struct xp as the smelting rows (the gauntlets included).
    'skill_magic/scripts/spells/superheat.rs2',
    'minigames/game_blast_furnace/scripts/blast_furnace.rs2',
    'skilling_outfits/scripts/outfit_xp.rs2',
]

SKIPS = {
    'quests/*': 'a quest reward or a quest-only item, paid once, not trained',
}

# Bars a furnace would smelt that are not a way to train, and why.
NOT_TRAINING = {
    'perfect_gold_bar': "Family Crest's 'perfect' gold, from the quest's own mine",
}

GOLDSMITH = 'goldsmith'


def gold_bonus(ctx):
    body = ctx.section(SMELT, '[proc,smelt_bar]')
    m = re.search(r'if \(\$bar = (\w+) & \(inv_total\(worn, (\w+)\) > 0[^\n]*\n\s*'
                  r'\$xp = scale\((\d+), (\d+), \$xp\);', body)
    if not m:
        fail('scripts/%s: ~smelt_bar no longer scales one bar\'s xp for the gauntlets' % SMELT)
    return m.group(1), m.group(2), int(m.group(3)), int(m.group(4))


def bonuses(ctx):
    bar, gloves, num, den = gold_bonus(ctx)
    name = ctx.obj_name(gloves)
    if not name.endswith('s'):
        name += 's'  # the obj is 'Goldsmith gauntlet'; the box is for the pair
    return [Bonus(GOLDSMITH, name, num, den, None, '%s ~smelt_bar' % SMELT)]


def extract(ctx):
    out = smelting(ctx)
    out += anvil(ctx)
    out += odd_jobs(ctx)
    return out


def smelting(ctx):
    ctx.require(SMELT, 'if (oc_category(last_useitem) = category_91) {', 'ores are category_91')
    ctx.require(SMELT, 'def_namedobj $bar = oc_param($last, smeltsto);', 'an ore names its bar')
    ctx.require(SMELT, 'def_struct $struct = oc_param($bar, smelting_struct);', 'a bar carries its struct')
    ctx.require(SMELT, 'if (stat(smithing) < struct_param($struct, levelrequired)) {', 'the level a bar needs')
    ctx.require(SMELT, 'def_int $xp = struct_param($struct, productexp);', 'the xp a bar pays')
    ctx.require(SMELT, '~smithing_xp($xp);', 'the xp a bar pays')
    gold, _gloves, _n, _d = gold_bonus(ctx)

    bars = {}
    for name, entries in ctx.configs('.obj').items():
        if ctx.field(entries, 'category') == 'category_91':
            bar = ctx.param(entries, 'smeltsto')
            if bar:
                bars.setdefault(bar, name)
    body = ctx.section(SMELT, '[label,smelt_ore]')
    for bar in re.findall(r'\| \$last = coal\) \{\s*\$bar = (\w+);', body):
        bars.setdefault(bar, 'coal')
    if not bars:
        fail('no ore smelts to anything')

    out = []
    for bar, ore in bars.items():
        if bar in NOT_TRAINING:
            continue
        struct = ctx.obj_param(bar, 'smelting_struct')
        if struct is None:
            fail('%s (from %s) has no smelting_struct' % (bar, ore))
        s = ctx.struct(struct)
        level, xp = ctx.param(s, 'levelrequired'), ctx.param(s, 'productexp')
        if level is None or xp is None:
            fail('%s has no levelrequired/productexp' % struct)
        excluded = () if bar == gold else (GOLDSMITH,)
        out.append(Action(ctx.obj_name(bar), int(level), int(xp), bar, 'struct %s' % struct, excluded))

    # Cannonballs: a steel bar on a furnace, with the mould.
    ctx.require(SMELT, 'case steel_bar : @smelt_cannonballs;', 'steel on a furnace makes cannonballs')
    ctx.require(CANNON, 'if (stat(smithing) < ^cannonball_level) {', 'the cannonball level')
    ctx.require(CANNON, 'inv_add(inv, mcannonball, calc(^cannonball_per_bar * $bars));', 'what a bar makes')
    ctx.require(CANNON, '~smithing_xp(calc(^cannonball_xp * $bars));', 'the xp a bar pays')
    out.append(Action('%s (x%d)' % (ctx.obj_name('mcannonball'), ctx.int_constant('cannonball_per_bar')),
                      ctx.int_constant('cannonball_level'), ctx.int_constant('cannonball_xp'),
                      'mcannonball', '%s ^cannonball_xp' % CANNON, (GOLDSMITH,)))
    return out


def anvil(ctx):
    ctx.require(ANVIL, 'def_int $levelrequired = db_getfield($data,smithing:levelrequired,0);', 'the level')
    ctx.require(ANVIL, 'if (stat(smithing) < $levelrequired) {', 'the level')
    ctx.require(ANVIL, '~smithing_xp(db_getfield($data, smithing:experience, 0));', 'a row\'s own xp')
    ctx.require(ANVIL, '~smithing_xp(calc($bar_amount * struct_param($struct, xpperbar)));', 'bars x xpperbar')
    ctx.require(ANVIL, 'def_struct $struct = oc_param($bar, smithing_anvil_struct);', 'a bar carries its struct')

    # What the window can show: every inv smithing.rs2 sends it, and what the blurite chooser offers.
    text = ctx.text(ANVIL)
    invs = ctx.configs('.inv')
    shown = set()
    for inv in re.findall(r'inv_transmit\((\w+), smithing:\w+\);', text):
        if inv not in invs:
            fail('scripts/%s transmits %s, which is not configured' % (ANVIL, inv))
        for key, val in invs[inv]:
            if re.match(r'stock\d+$', key):
                shown.add(val.split(',')[0])
    m = re.search(r'~multiobj2\("[^"]*",\s*(\w+), [^\n]*\n\s*(\w+), ', ctx.section(ANVIL, '[label,smith_blurite]'))
    if not m:
        fail('scripts/%s: smith_blurite no longer offers two things' % ANVIL)
    shown |= {m.group(1), m.group(2)}
    if not shown:
        fail('the anvil window shows nothing')

    out = []
    names = {}
    for row, cols, src in ctx.dbrows('smithing'):
        item = ctx.col(cols, 'ifproduct')
        if item not in shown:
            continue  # the window never offers it
        product = ctx.col(cols, 'product')
        bar = ctx.col(cols, 'bar')
        amount = int(ctx.col(cols, 'bar_amount', '1'))
        struct = ctx.obj_param(bar, 'smithing_anvil_struct')
        if struct is None:
            fail('%s: %s has no smithing_anvil_struct' % (row, bar))
        if cols.get('experience'):
            xp = int(ctx.col(cols, 'experience'))
        else:
            per = ctx.param(ctx.struct(struct), 'xpperbar')
            if per is None:
                fail('%s has no xpperbar' % struct)
            xp = amount * int(per)
        level = int(ctx.col(cols, 'levelrequired', '1'))
        name = ctx.obj_name(product)
        count = int(ctx.col(cols, 'product_amount', '1'))
        if count > 1:
            name = '%s (x%d)' % (name, count)
        if name in names:
            fail('two anvil rows make %s: %s and %s' % (name, names[name], row))
        names[name] = row
        out.append(Action(name, level, xp, product, '%s %s' % (src, row), (GOLDSMITH,)))
    return out


def literal(ctx, rel, header, pattern, what):
    m = re.search(pattern, ctx.section(rel, header), re.S)
    if not m:
        fail('scripts/%s %s no longer reads as %s' % (rel, header, what))
    return m


def num(ctx, text):
    return ctx.int_constant(text[1:]) if text.startswith('^') else int(text)


def odd_jobs(ctx):
    out = []
    lvl = r'if \(stat\(smithing\) < (\^\w+|\d+)\) \{'

    # Two shield halves at an anvil.
    ctx.require(ANVIL, '@make_dragon_sq;', 'the shield halves go on the anvil')
    m = literal(ctx, DRAGON_SQ, '[label,make_dragon_sq]',
                lvl + r'.*inv_add\(inv, (\w+), 1\);.*~smithing_xp\((\d+)\);', 'a level, a shield and an xp')
    out.append(Action(ctx.obj_name(m.group(2)), num(ctx, m.group(1)), int(m.group(3)), m.group(2),
                      '%s make_dragon_sq' % DRAGON_SQ, (GOLDSMITH,)))

    # Godsword shards: each join of two pieces pays, and a blade is two joins.
    ctx.require(ANVIL, '@godsword_join_at_anvil;', 'the shards go on the anvil')
    lv = literal(ctx, GODSWORD, '[label,godsword_join_at_anvil]', lvl, 'a level')
    xp = literal(ctx, GODSWORD, '[label,godsword_join]', r'~smithing_xp\((\d+)\);', 'an xp')
    out.append(Action('Godsword shards (join)', num(ctx, lv.group(1)), int(xp.group(1)), 'godsword_blade',
                      '%s godsword_join' % GODSWORD, (GOLDSMITH,)))

    # The mithril grapple tip, hammered out of a bar.
    m = literal(ctx, GRAPPLE, '[label,gwd_grapple_tip]',
                lvl + r'.*inv_add\(inv, (\w+), 1\);\s*~smithing_xp\((\^\w+|\d+)\);',
                'a level, a tip and an xp')
    out.append(Action(ctx.obj_name(m.group(2)), num(ctx, m.group(1)), num(ctx, m.group(3)), m.group(2),
                      '%s gwd_grapple_tip' % GRAPPLE, (GOLDSMITH,)))

    # The dragonfire shield: a visage on an anti-dragon shield.
    ctx.require(ANVIL, '@dfs_smith_at_anvil;', 'the visage goes on the anvil')
    m = literal(ctx, DFS, '[label,dfs_smith_at_anvil]',
                lvl + r'.*inv_add\(inv, (\w+), 1\);\s*stat_advance\(smithing, (\^\w+|\d+)\);',
                'a level, a shield and an xp')
    out.append(Action(ctx.obj_name(m.group(2)), num(ctx, m.group(1)), num(ctx, m.group(3)), m.group(2),
                      '%s dfs_smith_at_anvil' % DFS, (GOLDSMITH,)))

    # Belle's folly: the tarnished blade polished with a hammer.
    m = literal(ctx, BELLE, '[label,belles_folly_polish]',
                lvl + r'.*inv_setslot\(inv, \$slot, (\w+), 1\);.*~smithing_xp\((\^\w+|\d+)\);',
                'a level, a blade and an xp')
    out.append(Action(ctx.obj_name(m.group(2)), num(ctx, m.group(1)), num(ctx, m.group(3)), m.group(2),
                      '%s belles_folly_polish' % BELLE, (GOLDSMITH,)))
    return out
