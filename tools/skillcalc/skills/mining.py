"""Mining: one row per rock in mine.dbrow, for the ore it gives, plus pure essence.

mining.rs2 finds the rock's mining_table row, checks `rock_level` and pays `rock_exp` for every ore
it hands over (get_ore_normal / get_ore_fast / get_ore_essence / get_ore_gem_rock all pay the same
column). The essence rock gives pure essence instead from a Mining level the script spells out, for
the same xp - that is a row of its own, as it is in RuneLite.

The desert quarry's sandstone and granite (quarry.rs2) roll the size of the block with the ore, and
each size pays its own xp, so each size is a row - again as RuneLite has them.

A row whose rocks are on no map is left out (nothing can reach it), and so is the Tourist Trap's
punishment rock: it pays a token amount to a prisoner of the quest, it is not a way to train.
"""
import os
import re

from common import Action, fail

SKILL = 'mining'

COVERS = [
    'skill_mining/scripts/mining.rs2',
    'skill_mining/scripts/quarry.rs2',
    'skilling_outfits/scripts/outfit_xp.rs2',
    'shooting_stars/scripts/shooting_stars.rs2',
    'skill_mining/scripts/ash_pile.rs2',
    'areas/area_fossil_island/scripts/fossil_cleaning.rs2',
]

SKIPS = {
    'quests/*': 'a quest reward is paid once, not trained',
    'areas/area_fossil_island/scripts/volcanic_mine*.rs2':
        'the Volcanic Mine is a minigame: what a go pays depends on how it went and how many are in it',
    'areas/area_abyss/scripts/abyss_outer.rs2': 'the Abyss rocks are a way in, not a way to train',
    'minigames/game_tbw_cleanup/*': 'Tai Bwo Wannai repairs are a minigame with its own favour',
    'general/scripts/diary_rewards/diary_passives.rs2':
        "Varrock armour's chance of a second ore - a perk on top of a row, not a row",
    'shooting_stars/scripts/celestial_ring.rs2':
        "the celestial ring's chance of a second ore - a perk on top of a row, not a row",
}

# Rows of mining_table that are not a way to train, and why.
NOT_TRAINING = {
    'desertrescue_rock': "Tourist Trap's punishment rocks - a prisoner's chore inside the quest",
}

MINE = 'skill_mining/scripts/mining.rs2'
QUARRY = 'skill_mining/scripts/quarry.rs2'
STAR = 'shooting_stars/scripts/shooting_stars.rs2'
ASH = 'skill_mining/scripts/ash_pile.rs2'
SOIL = 'areas/area_fossil_island/scripts/fossil_cleaning.rs2'


def placed_locs(ctx):
    """Every loc id some map places (Ctx.loc_placements)."""
    return set(ctx.loc_placements())


def quarry_labels(ctx):
    """{quarry rock: the label that mines it}, from the first click on each."""
    found = dict(re.findall(r'^\[oploc1,(\w+)\] @mining_firstswing\((\w+)\);', ctx.text(QUARRY), re.M))
    if not found:
        fail('scripts/%s: no rock is mined through mining_firstswing any more' % QUARRY)
    ctx.require(QUARRY, '~mining_xp($xp);', 'the xp a block pays')
    return found


def extract(ctx):
    for label in ('get_ore_normal', 'get_ore_fast', 'get_ore_essence', 'get_ore_gem_rock'):
        body = ctx.section(MINE, '[label,%s]' % label)
        if '~mining_xp(db_getfield($data, mining_table:rock_exp, 0));' not in body:
            fail('scripts/%s: %s no longer pays rock_exp' % (MINE, label))
    ctx.require(MINE, 'def_int $levelreq = db_getfield($data, mining_table:rock_level, 0);',
                'the level a rock needs')
    ctx.require(MINE, 'if (stat(mining) < $levelreq) {', 'the level a rock needs')

    locs = ctx.pack('loc')
    placed = placed_locs(ctx)
    quarry = quarry_labels(ctx)
    out = []
    for row, cols, src in ctx.dbrows('mining_table'):
        if row in NOT_TRAINING:
            continue
        rocks = cols.get('rock', [])
        if not any(locs.get(r) in placed for r in rocks):
            continue  # on no map: nothing can mine it
        level = int(ctx.col(cols, 'rock_level', '1'))
        label = next((quarry[r] for r in rocks if r in quarry), None)
        if label is not None:
            blocks = re.findall(r'@quarry_ore\((\w+), (\d+)\);', ctx.section(QUARRY, '[label,%s]' % label))
            if not blocks:
                fail('scripts/%s: %s no longer gives a block' % (QUARRY, label))
            for block, paid in reversed(blocks):  # the script tries the biggest first
                out.append(Action(ctx.obj_name(block), level, int(paid), block, '%s %s' % (QUARRY, label)))
            continue
        if 'fossil_ash_pile' in rocks:  # its own script: what a go pays is a constant
            ctx.require(ASH, '~mining_xp(^ash_pile_xp);', 'the xp an ash pile pays')
            out.append(Action('Volcanic ash', level, ctx.int_constant('ash_pile_xp'), 'volcanic_ash',
                              '%s ^ash_pile_xp' % ASH))
            continue
        xp = int(ctx.col(cols, 'rock_exp'))
        product = ctx.col(cols, 'rock_output')
        where = '%s %s' % (src, row)
        if product is None:
            # The gem rock: what it gives is a roll on gem_rock_table.
            if 'gemrock' not in rocks:
                fail('%s gives nothing and is not the gem rock' % where)
            ctx.require(MINE, '$gem, $count = ~roll_on_drop_table(gem_rock_table);', 'the gem rock')
            drops = ctx.dbrows(None, 'skill_mining/configs/gem_rock_table.dbrow')[0][1].get('drop')
            if not drops:
                fail('gem_rock_table drops nothing')
            out.append(Action('Gem rock', level, xp, drops[0].split(',')[0], where))
            continue
        out.append(Action(ctx.obj_name(product), level, xp, product, where))
        if 'blankrunestone' in rocks:
            body = ctx.section(MINE, '[label,get_ore_essence]')
            m = re.search(r'if \(stat_base\(mining\) >= (\d+) & map_members = \^true\) \{\s*'
                          r'inv_add\(inv, (\w+), 1\);\s*'
                          r'~mining_xp\(db_getfield\(\$data, mining_table:rock_exp, 0\)\);', body)
            if not m:
                fail('scripts/%s: get_ore_essence no longer gives pure essence from a level' % MINE)
            pure = m.group(2)
            out.append(Action(ctx.obj_name(pure), int(m.group(1)), xp, pure,
                              '%s (%s get_ore_essence)' % (where, MINE)))
    # A shooting star pays ^star_xp a stardust (on a members world, as this calculator assumes)
    # from the level of its last layer: each size needs ten times itself, and size 1 is the last.
    ctx.require(STAR, '~mining_xp(^star_xp);', 'the xp a stardust pays')
    out.append(Action('Stardust (shooting star)', 10, ctx.int_constant('star_xp'), 'stardust',
                      'shooting_stars.constant ^star_xp'))
    ctx.require(SOIL, '~mining_xp(^fossil_dig_xp);', "the xp a dig in the camp's soil pays")
    out.append(Action('Fossil Island soil', 1, ctx.int_constant('fossil_dig_xp'), 'trowel', SOIL + ' ^fossil_dig_xp'))
    return out
