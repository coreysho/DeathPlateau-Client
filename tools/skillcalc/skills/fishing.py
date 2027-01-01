"""Fishing: one row per fish, read off the spot scripts that catch it.

THE XP IS THE FISH'S OWN. ~fish_roll (fishing.rs2) pays struct_param(<the fish's fishing_struct>,
productexp) for whatever it lands, so a fish's experience is the same at every spot that rolls it.

THE LEVELS ARE LITERALS IN THE SPOT SCRIPTS (or ^constants), so they are parsed out of them: the
first fish of a ~fish_roll(fish1, fish2, ...) needs the level its trigger gates on
(`if (stat(fishing) < X)` in the label, in a proc the label calls, or - when the roll sits in a
proc - in the labels that call it), and the second fish needs the `if (stat(fishing) >= X)` the
call sits under. Every ~fish_roll in fishing_spots/ has to resolve, so a new spot is a row or a
failing build.

Three catches do not go through ~fish_roll and are read on their own:
- the big net (memberfish.rs2 ~fish_roll_big_net), whose fish and xp are literals; the junk it
  also brings up (boots, gloves, seaweed, oysters, caskets) is a by-catch, not something to aim at;
- barbarian fishing, whose levels and xp are params on the leaping fish's structs (only the
  Fishing part counts here; the Agility and Strength it also pays are theirs);
- the Tai Bwo Wannai karambwan and karambwanji, and Swan Song's monkfish, whose spots are
  handled in the quest scripts but are fished for ever after.
A slimy eel pays more in the Lumbridge Swamp Caves than in Mort Myre (cavefish.rs2 tops the
struct's xp up), so it is two rows.
"""
import os
import re

from common import Action, fail, shoals

SKILL = 'fishing'

SPOTS = 'skill_fishing/scripts/fishing_spots'
FISHING = 'skill_fishing/scripts/fishing.rs2'
BARB = SPOTS + '/barbarian.rs2'
BIGNET = SPOTS + '/memberfish.rs2'
CAVES = SPOTS + '/cavefish.rs2'
TBWT = 'quests/quest_tbwt/scripts/quest_tbwt.rs2'
SWAN = 'quests/quest_swansong/scripts/quest_swansong.rs2'

NETS = 'areas/area_fossil_island/scripts/drift_nets.rs2'

COVERS = [
    FISHING,
    SPOTS + '/*',
    TBWT,
    SWAN,
    'skilling_outfits/scripts/outfit_xp.rs2',
    NETS,
]

SKIPS = {
    'quests/*': 'a quest reward is paid once, not trained',
    'areas/area_ardougne_east/scripts/caroline.rs2': "Sea Slug's reward, paid once",
    'minigames/game_trawler/*': "the Fishing Trawler's catch is a minigame's reward, rolled at the end",
}

ROLL = re.compile(r'~fish_roll(?:_loc)?\((\w+), (\w+),')
SECOND = re.compile(r'if \(stat\(fishing\) >= (\S+?)\) \{\s*~fish_roll(?:_loc)?\((\w+), (\w+),')
GATE = re.compile(r'stat\(fishing\) < (\d+|\^\w+)\)')


def value(ctx, text):
    return ctx.int_constant(text[1:]) if text.startswith('^') else int(text)


def blocks(ctx):
    """[(rel, header, kind, name, body)] for every trigger block of every spot script."""
    out = []
    for path in ctx.files('.rs2', SPOTS):
        rel = ctx.rel(path)
        text = ctx.text(rel)
        heads = list(re.finditer(r'^\[(\w+),([^\]]+)\]', text, re.M))
        for i, m in enumerate(heads):
            end = heads[i + 1].start() if i + 1 < len(heads) else len(text)
            out.append((rel, m.group(0), m.group(1), m.group(2), text[m.start():end]))
    if not out:
        fail('no fishing spot scripts under scripts/%s' % SPOTS)
    return out


def fish_xp(ctx, fish):
    struct = ctx.obj_param(fish, 'fishing_struct')
    if struct is None:
        fail('%s has no fishing_struct' % fish)
    xp = ctx.param(ctx.struct(struct), 'productexp')
    if xp is None:
        fail('%s has no productexp' % struct)
    return int(xp), struct


def extract(ctx):
    ctx.require(FISHING, '~fishing_xp(struct_param($struct2, productexp));', 'the second fish pays its struct')
    ctx.require(FISHING, '~fishing_xp(struct_param($struct1, productexp));', 'the first fish pays its struct')
    ctx.require(FISHING, 'def_struct $struct1 = oc_param($fish1, fishing_struct);', 'a fish carries its struct')

    bl = blocks(ctx)
    callable_ = {name: body for _r, _h, kind, name, body in bl if kind in ('proc', 'label')}

    def own_gates(body):
        gates = [value(ctx, g) for g in GATE.findall(body)]
        for called in re.findall(r'~(\w+)', body):
            if called in callable_ and called != 'fish_roll':
                gates += [value(ctx, g) for g in GATE.findall(callable_[called])]
        return gates

    def gate(header, kind, name, body):
        gates = set(own_gates(body))
        if not gates and kind == 'proc':
            for _r, _h, _k, _n, other in bl:
                if re.search(r'~%s\b' % re.escape(name), other):
                    gates |= set(own_gates(other))
        if len(gates) > 1:
            fail('%s gates on %s - which is the fish\'s?' % (header, sorted(gates)))
        return gates.pop() if gates else 1

    rows = {}  # (fish, extra) -> [level, xp, source]

    def add(key, level, xp, source):
        have = rows.get(key)
        if have is None:
            rows[key] = [level, xp, source]
            return
        if have[1] != xp:
            fail('%s pays %d in %s and %d in %s' % (key[0], have[1], have[2], xp, source))
        if level < have[0]:
            rows[key] = [level, xp, source]

    for rel, header, kind, name, body in bl:
        calls = ROLL.findall(body)
        if not calls:
            continue
        base = gate(header, kind, name, body)
        seconds = {f2: value(ctx, lvl) for lvl, _f1, f2 in SECOND.findall(body) if f2 != 'null'}
        # the pack alone, or the pack and the open fish barrel together
        bonus = re.search(r'if \((?:add\()?inv_total\(inv, (\w+)\)[^{]*> \$before\) \{\s*~fishing_xp\((\^\w+)\);', body)
        if not bonus and re.search(r'~fishing_xp\(\^\w*bonus\w*\);', body):
            fail('%s %s pays a bonus this does not read' % (rel, header))
        for f1, f2 in calls:
            for fish, level in ((f1, base), (f2, None)):
                if fish == 'null':
                    continue
                if level is None:
                    if fish not in seconds:
                        fail('%s %s: %s is rolled second with no level over it' % (rel, header, fish))
                    level = seconds[fish]
                xp, struct = fish_xp(ctx, fish)
                src = '%s %s (%s)' % (rel, header, struct)
                if bonus and bonus.group(1) == fish:
                    add((fish, 'caves'), level, xp + value(ctx, bonus.group(2)),
                        '%s + %s' % (src, bonus.group(2)))
                else:
                    add((fish, None), level, xp, src)
        if bonus and not any(bonus.group(1) in c for c in calls):
            fail('%s %s tops up %s, which it does not roll' % (rel, header, bonus.group(1)))

    out = []
    for (fish, extra), (level, xp, src) in rows.items():
        name = ctx.obj_name(fish) + (' (caves)' if extra else '')
        out.append(Action(name, level, xp, fish, src))
    out += big_net(ctx, gate)
    out += barbarian(ctx)
    out += quest_spots(ctx)
    return out


def big_net(ctx, gate):
    body = ctx.section(BIGNET, '[proc,fish_roll_big_net]')
    base = gate('[proc,fish_roll_big_net]', 'proc', 'fish_roll_big_net', body)
    seen = {}
    pos = 0
    for m in re.finditer(r'(?:inv_add\(inv, (\w+), 1\)|~gather_add\((\w+)\));\s*mes\("[^"]*"\);\s*'
                         r'~fishing_xp\((\d+)\);', body):
        fish, xp = m.group(1) or m.group(2), int(m.group(3))
        levels = [int(x) for x in re.findall(r'\$level >= (\d+)', body[:m.start()])]
        level = max([base] + levels)
        pos += 1
        if not fish.startswith('raw_'):
            continue  # the junk the net brings up beside the fish
        if fish in seen and seen[fish][1] != xp:
            fail('%s: the big net pays %s two ways' % (BIGNET, fish))
        if fish not in seen or level < seen[fish][0]:
            seen[fish] = (level, xp)
    if pos < 3 or not seen:
        fail('scripts/%s: ~fish_roll_big_net no longer reads as inv_add or ~gather_add, mes, ~fishing_xp' % BIGNET)
    return [Action(ctx.obj_name(f), lvl, xp, f, '%s ~fish_roll_big_net' % BIGNET)
            for f, (lvl, xp) in seen.items()]


def barbarian(ctx):
    ctx.require(BARB, 'if (~barbfish_roll_one(leaping_sturgeon) = true) {', 'the leaping fish')
    ctx.require(BARB, '~fishing_xp(struct_param($struct, productexp));', 'a leaping fish pays its struct')
    ctx.require(BARB, 'if (stat(fishing) < struct_param($struct, barbfish_fishing_level)',
                'the Fishing level a leaping fish needs')
    fishes = re.findall(r'~barbfish_roll_one\((\w+)\) = true', ctx.section(BARB, '[proc,barbfish_roll]'))
    if not fishes:
        fail('scripts/%s: ~barbfish_roll rolls no fish' % BARB)
    out = []
    for fish in fishes:
        xp, struct = fish_xp(ctx, fish)
        level = ctx.param(ctx.struct(struct), 'barbfish_fishing_level')
        if level is None:
            fail('%s has no barbfish_fishing_level' % struct)
        out.append(Action(ctx.obj_name(fish), int(level), xp, fish, '%s ~barbfish_roll (%s)' % (BARB, struct)))
    return out


def quest_spots(ctx):
    out = []
    # Karambwanji, netted in Tai Bwo Wannai: a literal level and xp.
    body = ctx.section(TBWT, '[label,tbwt_net_karambwanji]')
    lvl = re.search(r'if \(stat\(fishing\) < (\d+)\) \{', body)
    xp = re.search(r'inv_add\(inv, (\w+), 1\);\s*stat_advance\(fishing, (\d+)\);', body)
    if not lvl or not xp:
        fail('scripts/%s: tbwt_net_karambwanji no longer reads as a level and an xp' % TBWT)
    out.append(Action(ctx.obj_name(xp.group(1)), int(lvl.group(1)), int(xp.group(2)), xp.group(1),
                      '%s tbwt_net_karambwanji' % TBWT))

    # The karambwan: ^karambwan_level and the fish's own struct.
    body = ctx.section(TBWT, '[label,tbwt_karambwan_drop]')
    m = re.search(r'def_struct \$struct = oc_param\((\w+), fishing_struct\);\s*'
                  r'if \(stat\(fishing\) < (\^\w+|\d+)\) \{', body)
    if not m or '~fishing_xp(struct_param($struct, productexp));' not in body:
        fail('scripts/%s: tbwt_karambwan_drop no longer reads its struct and a level' % TBWT)
    fish = m.group(1)
    xp_, struct = fish_xp(ctx, fish)
    out.append(Action(ctx.obj_name(fish), value(ctx, m.group(2)), xp_, fish,
                      '%s tbwt_karambwan_drop (%s)' % (TBWT, struct)))

    # Swan Song's monkfish, which the Piscatoris spots go on giving after the quest.
    body = ctx.section(SWAN, '[label,swan_fish_attempt]')
    lvl = re.search(r'if \(stat\(fishing\) < (\d+)\) \{', body)
    xp = re.search(r'inv_add\(inv, (\w+), 1\);\s*stat_advance\(fishing, (\d+)\);', body)
    if not lvl or not xp:
        fail('scripts/%s: swan_fish_attempt no longer reads as a level and an xp' % SWAN)
    if '%swansong' in body[:lvl.start()]:
        fail('scripts/%s: swan_fish_attempt is gated on the quest now - is it still trainable?' % SWAN)
    out.append(Action(ctx.obj_name(xp.group(1)), int(lvl.group(1)), int(xp.group(2)), xp.group(1),
                      '%s swan_fish_attempt' % SWAN))
    return out + shoals(ctx, NETS, 'fishing')
