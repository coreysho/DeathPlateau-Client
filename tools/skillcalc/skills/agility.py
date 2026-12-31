"""Agility: one row per course lap, as RuneLite lists them, plus the Agility Arena's ticket trade.

A LAP IS EVERY OBSTACLE OF THE COURSE ONCE, PLUS THE LAP BONUS. Every course script marks its
obstacles the same way: the trigger pays the obstacle's xp and then calls the course's progress
proc with the obstacle's number (~canifis_progress(3), ~update_gnome_varp(3)), and the progress
proc pays the lap bonus, if any, when the last number comes round. So the lap is read off the
script: the xp paid in each numbered block, once per number (two pipes on the gnome course are the
same obstacle 7), plus whatever ~agility_xp the progress proc pays. Where a block is guarded by
`if (loc_coord = ...)` the obstacle is one of several placed in a row (the Barbarian Outpost's
three crumbling walls) and it is paid at every one of them, so it counts once per placement.

The rooftop courses keep their xp in <course>.constant (^canifis_xp_gap3); the three 2004 courses
pass literals. Either is read as written. What is NOT part of a lap is left out: the Barbarian
Outpost's entry pipe and the Wilderness course's gate are the way in, not the loop.

THE PYRAMID AND THE WEREWOLF COURSE are not shaped like that and are read on their own:
  - Agility Pyramid: twenty obstacles counted from the script and the map (stone blocks, low walls,
    gap jumps, hand-holds, ledges, planks), and a capstone bonus of base + per-level x Agility,
    capped. The bonus grows with level, so it is two rows: the lap at the course's level, and the
    lap from the level the cap is reached.
  - Werewolf course: stones, three hurdles, pipe, skull slope, zip line and the stick, checked
    against the ^werewolf_lap total its constant file states.

THE AGILITY ARENA'S TICKETS are a row each for the five trade sizes Jackie offers, in xp per
ticket. The arena's own obstacles pay a few xp each between pillars with no fixed lap, and are
skipped; the tickets are how the arena is counted, which is how RuneLite counts it too.
"""
import math
import os
import re

from common import Action, fail

SKILL = 'agility'

COURSES = 'skill_agility/scripts'
HELPERS = 'skill_agility/scripts/agility.rs2'
ARENA = 'minigames/game_agilityarena/scripts/agilityarena_tickettrader.rs2'

SEA = 'areas/area_fossil_island/scripts/mermaids_domain.rs2'

COVERS = [
    HELPERS,
    'skill_agility/scripts/*_course.rs2',
    ARENA,
    'skilling_outfits/scripts/outfit_xp.rs2',
    SEA,
]

SKIPS = {
    'quests/*': 'a quest reward is paid once, not trained',
    'areas/area_ardougne_east/scripts/king_lathas.rs2': "Regicide's reward, paid once",
    'areas/area_abyss/scripts/abyss_outer.rs2': 'the Abyss passages are a way in, not a way to train',
    'areas/area_brimhaven/scripts/brimhaven_dungeon.rs2': 'the Brimhaven pipes are shortcuts',
    'areas/area_canafis/scripts/slayer_tower.rs2': 'the Slayer Tower chain is a shortcut',
    'areas/area_yanille/scripts/agility_dungeon.rs2': "the Yanille dungeon's obstacles are shortcuts",
    'skill_agility/scripts/shortcuts.rs2': 'shortcuts are travel, paid per use, not a course',
    'skill_agility/scripts/shortcuts_2005.rs2': 'shortcuts are travel, paid per use, not a course',
    'minigames/game_agilityarena/scripts/agilityarena.rs2':
        "the arena's obstacles pay a little each with no fixed lap; its tickets are the row",
    'minigames/game_agilityarena/scripts/agilityarena_zones.rs2':
        "the arena's traps pay a little each with no fixed lap; its tickets are the row",
    'minigames/game_blast_furnace/scripts/blast_furnace.rs2': "the Blast Furnace pedals' side xp",
    'minigames/game_gnomeball/scripts/gnomeball_shoot.rs2': 'a gnomeball goal, a minigame',
    'minigames/game_skullball/scripts/skullball.rs2':
        'Skullball pays by the time a game took, not a fixed amount',
    'skill_fishing/scripts/fishing_spots/barbarian.rs2':
        "barbarian fishing's Agility share, counted with the fish it comes from",
}

# The courses shaped as numbered obstacles: (row name, script, progress proc, icon). The script is
# skill_agility/scripts/<file>; every *_course.rs2 there has to be in this table or in SPECIAL.
LAPS = [
    ('Gnome Stronghold', 'gnome_course.rs2', 'update_gnome_varp', 'logs'),
    ('Draynor rooftop', 'draynor_course.rs2', 'draynor_progress', 'mark_of_grace'),
    ('Al Kharid rooftop', 'alkharid_course.rs2', 'alkharid_progress', 'mark_of_grace'),
    ('Varrock rooftop', 'varrock_course.rs2', 'varrock_progress', 'mark_of_grace'),
    ('Barbarian Outpost', 'barbarian_course.rs2', 'update_barbarian_varp', 'logs'),
    ('Canifis rooftop', 'canifis_course.rs2', 'canifis_progress', 'mark_of_grace'),
    ('Ape Atoll', 'apeatoll_course.rs2', 'apeatoll_progress', 'banana'),
    ('Falador rooftop', 'falador_course.rs2', 'falador_progress', 'mark_of_grace'),
    ('Wilderness course', 'wilderness_course.rs2', 'update_wilderness_varp', 'skull'),
    ("Seers' rooftop", 'seers_course.rs2', 'seers_progress', 'mark_of_grace'),
    ('Pollnivneach rooftop', 'pollnivneach_course.rs2', 'pollnivneach_progress', 'mark_of_grace'),
    ('Rellekka rooftop', 'rellekka_course.rs2', 'rellekka_progress', 'mark_of_grace'),
    ('Ardougne rooftop', 'ardougne_course.rs2', 'ardougne_progress', 'mark_of_grace'),
]
SPECIAL = ['pyramid_course.rs2', 'werewolf_course.rs2']


def code(text):
    """The script with // comments taken out."""
    return '\n'.join(l.split('//', 1)[0] for l in text.split('\n'))


def blocks(text):
    """[(header, body)] for every [trigger,name] block."""
    out = []
    parts = re.split(r'^(\[[^\]\n]+\][^\n]*)$', text, flags=re.M)
    for i in range(1, len(parts), 2):
        out.append((parts[i].strip(), parts[i + 1]))
    return out


def paying_procs(ctx):
    """Every agility proc whose FIRST argument is xp it pays: ~agility_xp itself, and any proc
    declared (int $xp, ...) that hands $xp on to one that does. Read from the course scripts and
    the helpers, so a new helper is found rather than listed."""
    decls = {}
    for path in ctx.files('.rs2', COURSES):
        for header, body in blocks(code(ctx.text(ctx.rel(path)))):
            m = re.match(r'\[proc,(\w+)\]\(int \$xp\b', header)
            if m:
                decls[m.group(1)] = body
    paying = {'agility_xp'}
    changed = True
    while changed:
        changed = False
        for name, body in decls.items():
            if name in paying:
                continue
            for called in re.findall(r'~(\w+)\(\$xp\b', body):
                if called in paying:
                    paying.add(name)
                    changed = True
                    break
    return paying


def const(ctx, name):
    """^name as an int (Ctx.int_constant: the content's own, trailing comment cut off)."""
    return ctx.int_constant(name)


def value(ctx, token):
    return const(ctx, token[1:]) if token.startswith('^') else int(token)


def block_xp(body, paying):
    """The xp tokens a block pays: the first argument of every paying call in it."""
    out = []
    for proc, arg in re.findall(r'~(\w+)\((\^\w+|\d+)\s*[,)]', body):
        if proc in paying:
            out.append(arg)
    return out


def loc_placements(ctx, loc):
    """How many times a loc is placed across maps/*.jm2."""
    lid = ctx.pack('loc').get(loc)
    if lid is None:
        fail('loc %s is not in pack/loc.pack' % loc)
    return ctx.loc_placements().get(lid, 0)


def course_level(ctx, rel, text):
    """The level the course checks: its ^<course>_level, else the highest literal stat(agility)
    check in the script (the Wilderness gate's 52 over its pipe's 49; the Barbarian pipe's 35),
    else 1 - Draynor checks none, as Old School has not since May 2024."""
    m = re.findall(r'stat\(agility\) < \^(\w+_level)\b', text)
    if m:
        if len(set(m)) != 1:
            fail('scripts/%s checks more than one level constant: %s' % (rel, sorted(set(m))))
        return const(ctx, m[0])
    lits = [int(x) for x in re.findall(r'stat\(agility\) < (\d+)', text)]
    return max(lits) if lits else 1


def lap(ctx, name, file, progress, icon, paying):
    rel = '%s/%s' % (COURSES, file)
    text = code(ctx.text(rel))
    stages = {}
    for header, body in blocks(text):
        calls = re.findall(r'~%s\((\d+)\)' % progress, body)
        if not calls or header.startswith('[proc,%s]' % progress):
            continue
        if len(set(calls)) != 1:
            fail('scripts/%s %s reaches two obstacle numbers' % (rel, header))
        xp = sum(value(ctx, t) for t in block_xp(body, paying))
        times = 1
        if re.search(r'if\s*\(\s*loc_coord\s*=', body):
            # paid at every placement of the loc(s) that run this block; the lap only counts once
            # it reaches the last of them
            locs = [l for l in re.findall(r'\[oploc\d,(\w+)\]\s*@(\w+)', text)
                    if header == '[label,%s]' % l[1]]
            target = [l[0] for l in locs] or re.findall(r'\[oploc\d,(\w+)\]', header)
            times = sum(loc_placements(ctx, l) for l in target)
            if times < 1:
                fail('scripts/%s %s: its loc is not placed' % (rel, header))
        stages.setdefault(int(calls[0]), set()).add(xp * times)
    if not stages:
        fail('scripts/%s has no ~%s(n) obstacles' % (rel, progress))
    count = max(stages)
    if sorted(stages) != list(range(1, count + 1)):
        fail('scripts/%s numbers its obstacles %s' % (rel, sorted(stages)))
    for n, xs in stages.items():
        if len(xs) != 1:
            fail('scripts/%s: obstacle %d pays differently by route: %s' % (rel, n, sorted(xs)))
    total = sum(next(iter(xs)) for xs in stages.values())
    body = ctx.section(rel, '[proc,%s]' % progress)
    bonus = re.findall(r'~agility_xp\((\^\w+|\d+)\)', code(body))
    if len(bonus) > 1:
        fail('scripts/%s [proc,%s] pays more than one lap bonus' % (rel, progress))
    total += sum(value(ctx, t) for t in bonus)
    m = re.search(r'\^(\w+_obstacles)\b', code(body))
    if m and const(ctx, m.group(1)) != count:
        fail('scripts/%s has %d obstacles, ^%s says %s' % (rel, count, m.group(1),
                                                         ctx.constant(m.group(1))))
    level = course_level(ctx, rel, text)
    return Action(name, level, total, icon, '%s, %d obstacles + lap bonus' % (rel, count))


def pyramid(ctx):
    rel = COURSES + '/pyramid_course.rs2'
    text = code(ctx.text(rel))
    ctx.require(rel, '~agility_xp(^pyramid_xp_stone_block);', 'a stone block pays')
    ctx.require(rel, '~agility_xp(^pyramid_xp_low_wall);', 'a low wall pays')
    ctx.require(rel, '~agility_xp(^pyramid_xp_gap_jump);', 'a gap jump pays')
    ctx.require(rel, '~agility_force_move(^pyramid_xp_gap_cross,', 'a hand-hold gap pays')
    ctx.require(rel, '~agility_force_move(^pyramid_xp_ledge,', 'a ledge pays')
    ctx.require(rel, '~agility_force_move(^pyramid_xp_plank,', 'a plank pays')
    ctx.require(rel, '~agility_xp(~pyramid_lap_xp);', 'the doorway pays the capstone bonus')
    ctx.require(rel, 'return(min(add(^pyramid_xp_lap_base, multiply(^pyramid_xp_lap_per_level, '
                     'stat_base(agility))), ^pyramid_xp_lap_cap));', 'the bonus is base + per x level, capped')
    counts = {
        'stone_block': len(re.findall(r'^\[oploc1,agility_pyramid_tilting_floor_multi_\d+\]\s*@pyramid_stone_block\(',
                                      text, re.M)),
        'low_wall': loc_placements(ctx, 'agility_pyramid_low_wall'),
        'gap_jump': loc_placements(ctx, 'agility_pyramid_jump_hotspot'),
        'gap_cross': len(set(re.findall(r'^\[label,(pyramid_hang_\w+)\][^\n]*\n@pyramid_hang\(', text, re.M))),
        'ledge': len(set(re.findall(r'@pyramid_ledge\((\^\w+), (\^\w+),', text))),
        'plank': len(set(re.findall(r'\$low = (\^\w+); \$high = (\^\w+);', ctx.section(rel, '[label,pyramid_plank]')))),
    }
    obstacles = 0
    for key, n in counts.items():
        if n < 1:
            fail('scripts/%s: found no %s' % (rel, key))
        obstacles += n * const(ctx, 'pyramid_xp_' + key)
    base = const(ctx, 'pyramid_xp_lap_base')
    per = const(ctx, 'pyramid_xp_lap_per_level')
    cap = const(ctx, 'pyramid_xp_lap_cap')
    level = course_level(ctx, rel, text)
    capped = int(math.ceil((cap - base) / float(per)))
    src = '%s, %s' % (rel, ' + '.join('%d %s' % (n, k) for k, n in counts.items()))
    return [
        Action('Agility Pyramid', level, obstacles + min(base + per * level, cap),
               'agility_pyramid_gold_pyramid', src + ' + capstone at level %d' % level),
        Action('Agility Pyramid (full bonus)', capped, obstacles + cap,
               'agility_pyramid_gold_pyramid', src + ' + capstone, capped from level %d' % capped),
    ]


def werewolf(ctx):
    rel = COURSES + '/werewolf_course.rs2'
    text = code(ctx.text(rel))
    for snippet in ('~agility_xp(^werewolf_xp_stones);', '~agility_xp(^werewolf_xp_hurdle);',
                    '~agility_xp(^werewolf_xp_pipe);', '~agility_roof_climb(^werewolf_xp_slope,',
                    '~agility_xp(^werewolf_xp_zip);', '~agility_xp(^werewolf_xp_stick);'):
        ctx.require(rel, snippet)
    hurdles = len(re.findall(r'^\[oploc1,\w+\]\s*\n~werewolf_hurdle;', text, re.M))
    if hurdles < 1:
        fail('scripts/%s: found no hurdles' % rel)
    total = sum(const(ctx, 'werewolf_xp_' + k) for k in ('stones', 'pipe', 'slope', 'zip', 'stick'))
    total += hurdles * const(ctx, 'werewolf_xp_hurdle')
    if total != const(ctx, 'werewolf_lap'):
        fail('the Werewolf lap adds to %d, ^werewolf_lap says %s' % (total, ctx.constant('werewolf_lap')))
    return Action('Werewolf course', course_level(ctx, rel, text), total, 'waa_stick',
                  '%s, ^werewolf_lap (%d hurdles)' % (rel, hurdles))


def tickets(ctx):
    ctx.require(ARENA, 'inv_del(inv, agilityarena_ticket, $cost);\n~agility_xp($xp);',
                'a trade takes $cost tickets and pays $xp')
    trades = sorted(set((int(c), int(x)) for c, x in
                        re.findall(r'@agilityarena_buy_xp\((\d+), (\d+)\)', code(ctx.text(ARENA)))))
    if not trades:
        fail('scripts/%s offers no xp trade' % ARENA)
    out = []
    for cost, xp in trades:
        if xp % cost:
            fail('scripts/%s: %d tickets for %d is not a whole xp per ticket' % (ARENA, cost, xp))
        name = 'Arena ticket' if cost == 1 else 'Arena ticket (%d at once)' % cost
        out.append(Action(name, 1, xp // cost, 'agilityarena_ticket',
                          '%s: %d tickets for %d' % (ARENA, cost, xp)))
    return out


def extract(ctx):
    have = sorted(os.path.basename(p) for p in ctx.files('.rs2', COURSES) if p.endswith('_course.rs2'))
    known = sorted([f for _n, f, _p, _i in LAPS] + SPECIAL)
    if have != known:
        fail('skill_agility has courses %s; skills/agility.py knows %s' % (have, known))
    paying = paying_procs(ctx)
    out = [lap(ctx, n, f, p, i, paying) for n, f, p, i in LAPS]
    out += pyramid(ctx)
    out.append(werewolf(ctx))
    out += tickets(ctx)
    ctx.require(SEA, '~agility_xp(^fossil_chest_xp);', 'a clam or chest under the sea pays')
    ctx.require(SEA, '~agility_xp(^fossil_sea_obstacle_xp);', 'and a crack, tunnel or hole')
    if ctx.int_constant('fossil_chest_xp') != ctx.int_constant('fossil_sea_obstacle_xp'):
        fail('scripts/%s: a chest and an obstacle pay differently now - give each a row' % SEA)
    out.append(Action('Clam, chest or obstacle (under the sea)', 1, ctx.int_constant('fossil_chest_xp'), 'mermaids_tear',
                      SEA + ' ^fossil_chest_xp'))
    return out
