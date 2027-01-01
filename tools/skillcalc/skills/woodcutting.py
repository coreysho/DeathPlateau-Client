"""Woodcutting: one row per tree in trees.dbrow, for the logs it gives.

woodcut.rs2 checks `levelrequired` and pays `productexp` for every `product` it hands over, so the
row is exactly that. The jungle tree row is Legends' Quest's - jungle_tree.rs2 cuts it with a
machete and its own roll, not with woodcut.rs2 - so it is left out (its row has no successchance,
which is how woodcut.rs2 tells it apart too).
"""
from common import Action

SKILL = 'woodcutting'

SULLIUSCEP = 'areas/area_fossil_island/scripts/fossil_swamp.rs2'

COVERS = [
    SULLIUSCEP,
    'skill_woodcutting/scripts/woodcut.rs2',
    'skilling_outfits/scripts/outfit_xp.rs2',
]

SKIPS = {
    'areas/area_fossil_island/scripts/fossil_camp.rs2': 'the vines are cut to clear the way, a few xp at a time',
    'quests/*': 'a quest reward is paid once, not trained',
    'areas/area_abyss/scripts/abyss_outer.rs2': 'the Abyss tendrils are a way in, not a way to train',
    'areas/area_desert/scripts/kharidian_cactus.rs2': 'a cactus is cut for water, a few xp at a time',
    'canoeing/scripts/canoeing.rs2': 'a canoe is travel, and its xp is paid once per trip',
    'minigames/game_tbw_cleanup/*': 'Tai Bwo Wannai repairs are a minigame with its own favour',
    'skill_farming/scripts/farming_actions.rs2': 'checking a grown tree pays Farming; this is its stump',
}


def extract(ctx):
    rel = 'skill_woodcutting/scripts/woodcut.rs2'
    ctx.require(rel, 'db_getfield($data, woodcutting_trees:levelrequired, 0)', 'the level a tree needs')
    ctx.require(rel, '~woodcutting_xp(db_getfield($data, woodcutting_trees:productexp, 0));',
                'the xp a log pays')
    out = []
    for row, cols, src in ctx.dbrows('woodcutting_trees'):
        if not cols.get('successchance'):
            continue  # cut by its own script, not woodcut.rs2
        product = ctx.col(cols, 'product')
        if 'fossil_sulliuscep_1' in cols.get('tree', []):  # its own script, the same figures; three things grow on it
            ctx.require(SULLIUSCEP, '~woodcutting_xp(db_getfield($data, woodcutting_trees:productexp, 0));', 'a cut pays')
            out.append(Action('Sulliuscep', int(ctx.col(cols, 'levelrequired', '1')), int(ctx.col(cols, 'productexp')),
                              'sulliuscep_cap', '%s %s' % (src, row)))
            continue
        out.append(Action(ctx.obj_name(product), int(ctx.col(cols, 'levelrequired', '1')),
                          int(ctx.col(cols, 'productexp')), product, '%s %s' % (src, row)))
    return out
