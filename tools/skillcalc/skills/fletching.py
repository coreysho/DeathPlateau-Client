"""Fletching: logs, bows, ammunition, crossbows, and the ogre and brutal arrows.

CUTTING LOGS. cut_logs.rs2 looks the log up in fletch_bow_table. The panel offers arrow shafts when
the row has `shafts` (paying `shaftxp` for the whole log at `shaftlevel`), the two bows when it has
`objchoices` (each bow column is product,level,xp) and a stock when it has `stock` (the same shape).

FLETCHING_TABLE is everything made by combining two items, and a row belongs to whichever script its
`item` reaches:
  bolt tips      a gem or pearl the chisel sends to @make_bolt_tips - xp for the whole cut
  tipped bolts   tips (category_530) on bolts, @make_bolts - xp per bolt
  feathered bolts unfinished bolts the feather sends to @make_feathered_bolts - xp per bolt
  arrows         arrowheads (category_968) on headless arrows - xp per arrow
  darts          dart tips (category_969) with feathers - xp per dart
  bows           an unstrung bow (category unstrung_bow) and a bow string - xp per bow
A row that none of them reaches stops the generator, rather than being guessed at.

CROSSBOWS (fletch_crossbow_table): limbs on a stock pays limbs_experience, the string string_experience.

THE LITERALS: headless arrows (arrows.rs2), and ogre_arrows.rs2's shafts, flighted and finished ogre
arrows, wolf bone tips and brutal arrows, each per item made; the composite ogre bow carved in achey.rs2
is two Zogre Flesh Eaters constants.
"""
import re

from common import Action, fail

SKILL = 'fletching'

CUT = 'skill_fletching/scripts/cut_logs.rs2'
BOWS = 'skill_fletching/scripts/bows.rs2'
ARROWS = 'skill_fletching/scripts/arrows.rs2'
DARTS = 'skill_fletching/scripts/darts.rs2'
BOLTS = 'skill_fletching/scripts/bolts.rs2'
CROSSBOWS = 'skill_fletching/scripts/crossbows.rs2'
OGRE = 'skill_fletching/scripts/ogre_arrows.rs2'
ACHEY = 'skill_firemaking/scripts/achey.rs2'
CHISEL = 'skill_crafting/scripts/gem/uncut_gem.rs2'

COVERS = [CUT, BOWS, ARROWS, DARTS, BOLTS, CROSSBOWS, OGRE, ACHEY]

SKIPS = {
    'quests/*': 'a quest reward or quest step is paid once, not trained',
    'bosses/godwars/scripts/gwd_grapple.rs2': 'a mith grapple is made once, to get into the God Wars Dungeon',
    'toxic_blowpipe/scripts/blowpipe.rs2': 'one blowpipe per tanzanite fang, a rare Zulrah drop',
}


class _Row(object):
    def __init__(self, name, level, xp, icon, source, qualifier=None):
        self.name, self.level, self.xp, self.icon = name, level, xp, icon
        self.source, self.qualifier = source, qualifier


def _search(rel, pattern, text, why, flags=re.S):
    m = re.search(pattern, text, flags)
    if not m:
        fail('scripts/%s no longer matches %s (%s)' % (rel, pattern, why))
    return m


def _requires(ctx, rel, label, *snippets):
    body = ctx.section(rel, label) if label else ctx.text(rel)
    for s in snippets:
        if s not in body:
            fail('scripts/%s %sno longer says %r' % (rel, (label + ' ') if label else '', s))
    return body


def _triple(value):
    """'obj,level,xp' -> (obj, level, xp)"""
    obj, level, xp = value.split(',')
    return obj, int(level), int(xp)


def _cut_logs(ctx):
    _requires(ctx, CUT, '[label,fletch_log]',
              '$stock, $stock_level, $stock_experience = db_getfield($data, fletch_bow_table:stock, 0);',
              '$product, $level, $fletching_experience = db_getfield($data, fletch_bow_table:shortbow, 0);',
              '$product, $level, $fletching_experience = db_getfield($data, fletch_bow_table:longbow, 0);',
              '$level = db_getfield($data, fletch_bow_table:shaftlevel, 0);',
              '$fletching_experience = db_getfield($data, fletch_bow_table:shaftxp, 0);',
              'if (stat(fletching) < $level) {')
    _requires(ctx, CUT, '[label,fletch_log_one]', 'stat_advance(fletching, $experience);')
    rows = []
    for row, cols, src in ctx.dbrows('fletch_bow_table'):
        where = '%s %s' % (src, row)
        log = ctx.col(cols, 'log')
        wood = ctx.obj_name(log)[:-5].strip()  # the script's ~string_removeright(oc_name($log), 5)
        if int(ctx.col(cols, 'shafts', '0')) > 0:
            rows.append(_Row('Arrow shafts' + (' (%s)' % wood if wood else ''), int(ctx.col(cols, 'shaftlevel', '1')),
                             int(ctx.col(cols, 'shaftxp')), 'arrow_shaft', where + ' shaftxp'))
        if ctx.col(cols, 'objchoices'):
            for column in ('shortbow', 'longbow'):
                obj, level, xp = _triple(ctx.col(cols, column))
                rows.append(_Row(ctx.obj_name(obj), level, xp, obj, '%s %s' % (where, column)))
        if ctx.col(cols, 'stock'):
            obj, level, xp = _triple(ctx.col(cols, 'stock'))
            rows.append(_Row(ctx.obj_name(obj), level, xp, obj, where + ' stock'))
    return rows


def _fletching_table(ctx):
    _requires(ctx, BOLTS, '[label,make_bolt_tips]', 'def_int $level = db_getfield($data, fletching_table:level, 0);',
              'stat_advance(fletching, db_getfield($data, fletching_table:experience, 0));')
    _requires(ctx, BOLTS, '[label,make_bolts]', 'def_int $level = db_getfield($data, fletching_table:level, 0);',
              'stat_advance(fletching, multiply($bolts_count, db_getfield($data, fletching_table:experience, 0)));')
    _requires(ctx, BOLTS, None, '[opheldu,_category_530]')
    _requires(ctx, CROSSBOWS, '[label,make_feathered_bolts]',
              'def_int $level = db_getfield($data, fletching_table:level, 0);',
              'stat_advance(fletching, multiply($count, db_getfield($data, fletching_table:experience, 0)));')
    _requires(ctx, ARROWS, '[label,make_arrows]', 'def_int $level = db_getfield($data, fletching_table:level, 0);',
              'stat_advance(fletching, multiply($arrows_count, db_getfield($data, fletching_table:experience, 0)));')
    _requires(ctx, ARROWS, None, '[opheldu,_category_968]')
    _requires(ctx, DARTS, '[label,make_darts]', 'def_int $level = db_getfield($data, fletching_table:level, 0);',
              'stat_advance(fletching, multiply($darts_count, db_getfield($data, fletching_table:experience, 0)));')
    _requires(ctx, DARTS, None, '[opheldu,_category_969]')
    _requires(ctx, BOWS, '[label,string_bow]', 'def_int $level = db_getfield($data, fletching_table:level, 0);')
    _requires(ctx, BOWS, '[label,string_bow_one]',
              'stat_advance(fletching, db_getfield($data, fletching_table:experience, 0));')
    _requires(ctx, BOWS, None, '[opheldu,_unstrung_bow]')

    tips = _search(CHISEL, r'case ([\w, ]+) : @make_bolt_tips\(last_useitem\);', ctx.text(CHISEL), 'what the chisel cuts')
    tips = {t.strip() for t in tips.group(1).split(',')}
    feathered = _search(DARTS, r'case ([\w, ]+) : @make_feathered_bolts\(last_useitem\);', ctx.text(DARTS),
                        'what the feather finishes')
    feathered = {t.strip() for t in feathered.group(1).split(',')}
    by_category = {'category_530': 'per bolt', 'category_968': 'per arrow', 'category_969': 'per dart',
                   'unstrung_bow': None}
    rows = []
    for row, cols, src in ctx.dbrows('fletching_table'):
        item = ctx.col(cols, 'item')
        product = ctx.col(cols, 'product').split(',')[0]
        level, xp = int(ctx.col(cols, 'level', '1')), int(ctx.col(cols, 'experience', '0'))
        where = '%s %s' % (src, row)
        category = ctx.field(ctx.obj(item), 'category')
        if item in tips:
            rows.append(_Row(ctx.obj_name(product), level, xp, product, where + ', per cut', ctx.obj_name(item)))
        elif item in feathered:
            rows.append(_Row(ctx.obj_name(product), level, xp, product, where + ', per bolt', 'feathered'))
        elif category in by_category:
            per = by_category[category]
            rows.append(_Row(ctx.obj_name(product), level, xp, product, where + (', ' + per if per else '')))
        else:
            fail('%s: nothing in the fletching scripts reaches %s' % (where, item))
    return rows


def _crossbows(ctx):
    _requires(ctx, CROSSBOWS, '[label,fletch_crossbow_limbs]',
              'def_int $level = db_getfield($data, fletch_crossbow_table:level, 0);',
              'stat_advance(fletching, db_getfield($data, fletch_crossbow_table:limbs_experience, 0));')
    _requires(ctx, CROSSBOWS, '[label,string_crossbow]',
              'def_int $level = db_getfield($data, fletch_crossbow_table:level, 0);',
              'stat_advance(fletching, db_getfield($data, fletch_crossbow_table:string_experience, 0));')
    text = ctx.text(CROSSBOWS)
    stocks = set(re.findall(r'^\[opheldu,(\w+)\] @fletch_crossbow_limbs\(', text, re.M))
    strung = set(re.findall(r'@string_crossbow\((\w+)\);', text))
    rows = []
    for row, cols, src in ctx.dbrows('fletch_crossbow_table'):
        level = int(ctx.col(cols, 'level', '1'))
        if ctx.col(cols, 'stock') in stocks:
            obj = ctx.col(cols, 'unstrung')
            rows.append(_Row(ctx.obj_name(obj), level, int(ctx.col(cols, 'limbs_experience')), obj,
                             '%s %s limbs_experience' % (src, row)))
        if row in strung:
            obj = ctx.col(cols, 'strung')
            rows.append(_Row(ctx.obj_name(obj), level, int(ctx.col(cols, 'string_experience')), obj,
                             '%s %s string_experience' % (src, row)))
    return rows


def _headless(ctx):
    body = ctx.section(ARROWS, '[label,make_headless_arrows]')
    xp = _search(ARROWS, r'stat_advance\(fletching, multiply\(\$arrow_count, (\d+)\)\);\s*inv_add\(inv, (\w+), '
                         r'\$arrow_count\);', body, 'the xp per arrow')
    if 'stat(fletching)' in body:
        fail('%s: headless arrows check a level now' % ARROWS)
    return [_Row(ctx.obj_name(xp.group(2)), 1, int(xp.group(1)), xp.group(2), ARROWS + ' per arrow')]


def _ogre(ctx):
    rows = []
    for label, count in (('make_ogre_shafts', 'shaft_count'), ('make_wolf_bone_tips', 'tip_count'),
                         ('make_ogre_headless_arrows', 'arrow_count'), ('make_ogre_arrows', 'arrow_count')):
        body = ctx.section(OGRE, '[label,%s]' % label)
        level = _search(OGRE, r'if \(stat\(fletching\) < (\d+)\)', body, 'the level check')
        xp = _search(OGRE, r'stat_advance\(fletching, multiply\(\$%s, (\d+)\)\);' % count, body, 'the xp')
        made = _search(OGRE, r'inv_add\(inv, (\w+), \$%s\);' % count, body, 'what is made').group(1)
        rows.append(_Row(ctx.obj_name(made), int(level.group(1)), int(xp.group(1)), made,
                         '%s [label,%s], per item' % (OGRE, label)))
    body = ctx.section(OGRE, '[label,make_brutal_arrows]')
    if 'if (stat(fletching) < $level) {' not in body or 'stat_advance(fletching, multiply($count, $xp));' not in body:
        fail('%s: [label,make_brutal_arrows] no longer checks $level and pays $xp an arrow' % OGRE)
    brutal = re.findall(r'@make_brutal_arrows\(\w+, (\w+), (\d+), (\d+)\);', ctx.text(OGRE))
    if not brutal:
        fail('%s: no brutal arrow recipes' % OGRE)
    for arrow, level, xp in brutal:
        rows.append(_Row(ctx.obj_name(arrow), int(level), int(xp), arrow, '%s brutal, per arrow' % OGRE))
    return rows


def _comp_bow(ctx):
    body = _requires(ctx, ACHEY, '[label,make_comp_ogre_bow]', 'if (stat(fletching) < ^comp_ogre_bow_level) {',
                     'stat_advance(fletching, ^comp_ogre_bow_xp);')
    made = _search(ACHEY, r'inv_add\(inv, (\w+), 1\);', body, 'the bow').group(1)
    return [_Row(ctx.obj_name(made), ctx.int_constant('comp_ogre_bow_level'), ctx.int_constant('comp_ogre_bow_xp'),
                 made, '%s ^comp_ogre_bow_xp' % ACHEY)]


def extract(ctx):
    rows = _cut_logs(ctx) + _fletching_table(ctx) + _crossbows(ctx) + _headless(ctx) + _ogre(ctx) + _comp_bow(ctx)
    by_name = {}
    for r in rows:
        by_name.setdefault(r.name, []).append(r)
    out = []
    for name, group in by_name.items():
        distinct = {(r.level, r.xp, r.qualifier) for r in group}
        seen = set()
        for r in group:
            if (r.level, r.xp, r.qualifier) in seen:
                continue
            seen.add((r.level, r.xp, r.qualifier))
            label = name
            if len(distinct) > 1:
                if not r.qualifier:
                    fail('two different %s rows and nothing to tell them apart' % name)
                label = '%s (%s)' % (name, r.qualifier)
            out.append(Action(label, r.level, r.xp, r.icon, r.source))
    return out
