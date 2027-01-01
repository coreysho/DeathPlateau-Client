"""Prayer: one row per kind of bone, for what burying it pays.

Every bone carries its experience on itself - param=bone_exp, in tenths - and bury_bone.rs2 pays
exactly that for any obj in category bones. So the rows are every obj with a bone_exp, less the
ones nothing in the game can give you (an obj named by no drop table, script, shop or npc), with
bones that share a name and a value folded into one (the tutorial's Bones, seven kinds of Monkey
bones).

THE ALTARS ARE OPTIONS, not rows, because each multiplies a bone's own bone_exp and nothing else:
the Ectofuntus (ectofuntus.rs2, four times, for every bone that grinds into bonemeal), the
Wilderness chaos altar (chaos_altar.rs2, ^chaos_altar_xp_num / ^chaos_altar_xp_den) and the house
altar (poh_furn_ops.rs2, a percentage per altar tier in ~poh_furn_altar_bonus's switch, plus
^poh_altar_burner a lit incense burner). They are exclusive: a bone is offered at one of them.
"""
import os
import re

from common import Action, Bonus, fail

SKILL = 'prayer'

BURY = 'skill_prayer/scripts/bury_bone.rs2'
ECTO = 'skill_prayer/scripts/ectofuntus.rs2'
CHAOS = 'skill_prayer/scripts/chaos_altar.rs2'
POH = 'skill_construction/scripts/poh_furn_ops.rs2'

MACHINE = 'areas/area_fossil_island/scripts/fossil_hill.rs2'

COVERS = [
    BURY,
    ECTO,
    CHAOS,
    POH,
    MACHINE,
    'skilling_outfits/scripts/outfit_xp.rs2',
]

SKIPS = {
    'quests/*': 'a quest reward is paid once, not trained',
}


def _bones(ctx):
    """[(debugname, entries)] of every obj with a bone_exp, in config order."""
    out = []
    for name, entries in ctx.configs('.obj').items():
        v = ctx.param(entries, 'bone_exp')
        if v is not None and int(v) > 0:
            out.append((name, entries))
    if not out:
        fail('no obj has a bone_exp any more')
    return out


def _mentioned(ctx, names):
    """The names some drop table, script, shop or npc names - i.e. something can give you them.
    An obj named only by its own .obj and by enums (the Ectofuntus' bonemeal pairing names every
    bone, obtainable or not) is not one."""
    names = set(names)
    pat = re.compile(r'\b(?:%s)\b' % '|'.join(re.escape(n) for n in sorted(names, key=len, reverse=True)))
    found = set()
    for path in ctx.files(''):
        rel = ctx.rel(path)
        if rel.startswith('_unpack/') or rel.endswith(('.obj', '.enum', '.param')):
            continue
        found.update(pat.findall(ctx.text(rel)))
    return found & names


def _ecto_bones(ctx):
    return set(k for k, _v in ctx.enum('bone_to_bonemeal'))


def extract(ctx):
    ctx.require(BURY, '[opheld1,_bones] @bury_bones(last_slot);', 'Bury is every obj in category bones')
    # ~pyre_burial_xp is the xp unchanged but for the boosted burials a pyre ship earns.
    ctx.require(BURY, '~prayer_xp(~pyre_burial_xp(oc_param($last_item, bone_exp)));', 'burying pays the bone_exp')
    bones = [(n, e) for n, e in _bones(ctx) if ctx.field(e, 'category') == 'bones']
    reachable = _mentioned(ctx, [n for n, _e in bones])
    ecto = _ecto_bones(ctx)
    by_name = {}
    for debug, entries in bones:
        if debug not in reachable:
            continue
        by_name.setdefault(ctx.obj_name(debug), []).append((debug, int(ctx.param(entries, 'bone_exp'))))
    out = []
    for name, objs in by_name.items():
        if len(set(xp for _d, xp in objs)) != 1:
            fail('two obtainable bones called %s pay different experience: %r' % (name, objs))
        # The plainest debugname is the one the row shows (bones over newbiebones).
        debug, xp = min(objs, key=lambda o: (len(o[0]), o[0]))
        excluded = () if any(d in ecto for d, _x in objs) else ('ecto',)
        out.append(Action(name, 1, xp, debug, 'obj %s bone_exp' % debug, excluded))
    # Fossil Island's enriched bones: only the machine at the House on the Hill takes them, and no altar.
    ctx.require(MACHINE, '~prayer_xp(oc_param($bone, enriched_xp));', 'the machine pays the enriched_xp')
    altars = tuple(b.key for b in bonuses(ctx))
    for debug, entries in ctx.configs('.obj').items():
        xp = ctx.param(entries, 'enriched_xp')
        if xp is not None:
            out.append(Action(ctx.obj_name(debug), 1, int(xp), debug, 'obj %s enriched_xp' % debug, altars))
    return out


def bonuses(ctx):
    out = []

    m = re.search(r'~prayer_xp\(multiply\(oc_param\(\$bone, bone_exp\), (\d+)\)\);', ctx.text(ECTO))
    if not m:
        fail('%s no longer pays bone_exp times a number' % ECTO)
    n = int(m.group(1))
    out.append(Bonus('ecto', 'Ectofuntus', n, 1, 'altar', ECTO))

    ctx.require(CHAOS, '~prayer_xp(calc(oc_param($bone, bone_exp) * ^chaos_altar_xp_num / ^chaos_altar_xp_den));',
                'the chaos altar pays bone_exp * num / den')
    num, den = ctx.int_constant('chaos_altar_xp_num'), ctx.int_constant('chaos_altar_xp_den')
    out.append(Bonus('chaos', 'Chaos altar', num, den, 'altar', CHAOS))

    # The house altar: the best tier any altar's [oplocu] offers at, unlit and with both burners.
    ctx.require(POH, '~prayer_xp(calc(oc_param($bone, bone_exp) * $pct / 100));', 'the altar pays a percentage')
    body = ctx.section(POH, '[proc,poh_furn_altar_bonus]')
    first = re.search(r'def_int \$pct = (\d+);\s*switch_int \(enum\(int, int, poh_furn_tier, \$item\)\) \{', body)
    if not first:
        fail('%s: ~poh_furn_altar_bonus no longer picks a percentage by altar tier' % POH)
    pct = dict((int(t), int(p)) for t, p in re.findall(r'case (\d+) : \$pct = (\d+);', body))
    pct[1] = int(first.group(1))
    ctx.require(POH, 'return(calc($pct + ~poh_furn_lit_in_room * ^poh_altar_burner));', 'each lit burner adds to it')
    ctx.require(POH, 'the two incense burners', 'a chapel has two burners')
    items = [int(x) for x in re.findall(r'~poh_furn_offer\((\d+)\);', ctx.text(POH))]
    if not items:
        fail('%s offers bones at no altar' % POH)
    tiers = dict((int(k), int(v)) for k, v in ctx.enum('poh_furn_tier'))
    top = max(tiers[i] for i in items)
    if top not in pct:
        fail('%s: no percentage for altar tier %d' % (POH, top))
    base = pct[top]
    lit = base + 2 * ctx.int_constant('poh_altar_burner')
    out.append(Bonus('house', 'House altar', base, 100, 'altar', POH))
    out.append(Bonus('house_lit', 'House altar, 2 burners', lit, 100, 'altar', POH))
    return out
