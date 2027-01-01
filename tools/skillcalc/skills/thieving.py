"""Thieving: pockets, stalls, chests, the Rogues' Den safe, the Yanille rock cake counter and
Pyramid Plunder.

POCKETS are pickpocket.dbrow: @attempt_pick_pocket checks `level` and ~pick_pocket pays
`experience` (thieving.rs2). Named after the row's `pocket` ("man's pocket" -> Man); two rows that
come out with the same name (the Feud's two kinds of bandit) are told apart by the npcs' combat
level. A row none of whose npcs has a Pickpocket op is left out, as is one that pays nothing (the
Feud's villagers, who are knocked out first).

STALLS are stealing.dbrow (`level`, `experience`), CHESTS trapped_chest.dbrow, each listed only if
its loc is on the map; the fish and vegetable stalls of Miscellania and Etceteria are the same
stall twice and fold into one row each. THE SAFE is wall_safe.constant. THE ROCK CAKE COUNTER and
PYRAMID PLUNDER are literals and constants their scripts name: an urn, a golden chest and a tomb
door per room (the door without a lockpick, which halves it), and the spear trap at the door of
every room. The sarcophagi pay Strength, not Thieving.
"""
import re

from common import Action, fail, placed_locs

SKILL = 'thieving'

THIEVING = 'skill_thieving/scripts/thieving.rs2'
POCKET = 'skill_thieving/scripts/pickpocketing/pickpocket.rs2'
STALL = 'skill_thieving/scripts/stalls/stealing.rs2'
# Stalls that share a name and pay differently, told apart by where they stand.
STALL_TOWNS = {
    'stealing_mm_crafting_stall': 'Ape Atoll',
    'stealing_dwarf_crafting_stall': 'Keldagrim',
}
CHEST = 'skill_thieving/scripts/chest/trapped_chest.rs2'
SAFE = 'skill_thieving/scripts/safes/wall_safe.rs2'
ROCKCAKE = 'areas/area_yanille/scripts/ogre_trader.rs2'
PLUNDER = 'minigames/game_plunder/scripts/plunder.rs2'

SEA = 'areas/area_fossil_island/scripts/mermaids_domain.rs2'

COVERS = [
    THIEVING,
    CHEST,
    SAFE,
    ROCKCAKE,
    PLUNDER,
    SEA,
    'skilling_outfits/scripts/outfit_xp.rs2',
]

SKIPS = {
    'quests/*': 'a quest reward is paid once, not trained',
    'skill_thieving/scripts/doors/locked_door.rs2': 'a picked lock is a way through a door, a few xp per door',
    'areas/area_abyss/scripts/abyss_outer.rs2': 'distracting the Abyss eyes is a way in, not a way to train',
}


def _cap(s):
    return s[:1].upper() + s[1:]


def _pickpocket_npcs(ctx):
    """Npc debugnames a player can pickpocket: their own op3 is Pickpocket, or a multinpc child's is."""
    npcs = ctx.configs('.npc')
    direct = set(n for n, e in npcs.items() if ctx.field(e, 'op3') == 'Pickpocket')
    out = set(direct)
    for n, e in npcs.items():
        for k, v in e:
            if k == 'multinpc' and v.split(',', 1)[1] in direct:
                out.add(n)
    return out, npcs


def _pockets(ctx):
    ctx.require(POCKET, 'def_int $thieving_level = db_getfield($data, pickpocket:level, 0);', 'a pocket\'s level')
    ctx.require(POCKET, 'if ($current_level < $thieving_level) {', 'the level is checked')
    ctx.require(THIEVING, 'def_int $experience = db_getfield($data, pickpocket:experience, 0);', 'a pocket\'s xp')
    can, npcs = _pickpocket_npcs(ctx)
    rows = []
    for row, cols, src in ctx.dbrows('pickpocket'):
        xp = int(ctx.col(cols, 'experience', '0'))
        targets = cols.get('npc', [])
        if xp <= 0 or not any(t in can for t in targets):
            continue
        pocket = ctx.col(cols, 'pocket')
        m = re.match(r"^(.*?)'s pocket$", pocket or '')
        if not m:
            fail('%s %s: pocket %r is not "<who>\'s pocket"' % (src, row, pocket))
        vis = None
        for t in targets:
            v = ctx.field(npcs.get(t), 'vislevel')
            if v and v.isdigit():
                vis = v
                break
        rows.append([_cap(m.group(1)), int(ctx.col(cols, 'level', '1')), xp, '%s %s' % (src, row), vis])
    names = [r[0] for r in rows]
    out = []
    for name, level, xp, source, vis in rows:
        if names.count(name) > 1:
            if vis is None:
                fail('two pockets are called %s and %s has no combat level to tell them apart' % (name, source))
            name = '%s (level %s)' % (name, vis)
        out.append(Action(name, level, xp, None, source))
    return out


def _first_loot(cols):
    loot = cols.get('loot')
    return loot[0].split(',')[0] if loot else None


def _stalls(ctx):
    ctx.require(STALL, 'def_int $thieving_level = db_getfield($data, stealing:level, 0);', 'a stall\'s level')
    ctx.require(STALL, 'if ($current_level < $thieving_level) {', 'the level is checked')
    ctx.require(THIEVING, 'def_int $experience = db_getfield($data, stealing:experience, 0);', 'a stall\'s xp')
    placed = placed_locs(ctx)
    out = {}
    for row, cols, src in ctx.dbrows('stealing'):
        if ctx.col(cols, 'loc') not in placed:
            continue
        name = _cap(ctx.col(cols, 'stall'))
        if row in STALL_TOWNS:
            name = '%s (%s)' % (name, STALL_TOWNS[row])
        a = Action(name, int(ctx.col(cols, 'level', '1')), int(ctx.col(cols, 'experience')),
                   _first_loot(cols), '%s %s' % (src, row))
        if name in out:
            if (out[name].level, out[name].xp) != (a.level, a.xp):
                fail('two stalls are called %s and pay differently: %s, %s' % (name, out[name].source, a.source))
            continue  # the same stall in another town
        out[name] = a
    return list(out.values())


def _chests(ctx):
    ctx.require(CHEST, 'def_int $thieving_level = db_getfield($data, trapped_chest:level, 0);', 'a chest\'s level')
    ctx.require(CHEST, 'if ($current_level < $thieving_level) {', 'the level is checked')
    ctx.require(CHEST, 'def_int $experience = db_getfield($data, trapped_chest:experience, 0);', 'a lock\'s xp')
    ctx.require(THIEVING, 'def_int $experience = db_getfield($data, trapped_chest:experience, 0);', 'a trap\'s xp')
    placed = placed_locs(ctx)
    out = []
    for row, cols, src in ctx.dbrows('trapped_chest'):
        loc = ctx.col(cols, 'loc')
        if loc not in placed:
            continue
        what = loc[len('chest_'):] if loc.startswith('chest_') else loc
        out.append(Action('Chest (%s)' % what.replace('_', ' '), int(ctx.col(cols, 'level', '1')),
                          int(ctx.col(cols, 'experience')), _first_loot(cols), '%s %s' % (src, row)))
    return out


def _safe(ctx):
    ctx.require(SAFE, '[oploc1,roguesden_walldecor_safe] @roguesden_safe_crack;', 'the safe is the wall safe')
    ctx.require(SAFE, 'if (stat(thieving) < ^roguesden_safe_level) {', 'the safe\'s level')
    ctx.require(SAFE, '~thieving_xp(^roguesden_safe_xp);', 'the safe\'s xp')
    if 'roguesden_walldecor_safe' not in placed_locs(ctx):
        return []
    name = ctx.field(ctx.configs('.loc').get('roguesden_walldecor_safe'), 'name') or 'Wall safe'
    return [Action(name, ctx.int_constant('roguesden_safe_level'), ctx.int_constant('roguesden_safe_xp'),
                   None, 'wall_safe.constant')]


def _rockcake(ctx):
    header = '[oploc1,rockcounter_withcakes]'
    body = ctx.section(ROCKCAKE, header)
    level = re.search(r'if \(stat\(thieving\) < (\d+)\) \{', body)
    xp = re.search(r'~thieving_xp\((\d+)\);', body)
    obj = re.search(r'inv_add\(inv, (\w+), 1\);', body)
    if not (level and xp and obj):
        fail('%s %s no longer checks a level, adds a cake and pays a literal' % (ROCKCAKE, header))
    if 'rockcounter_withcakes' not in placed_locs(ctx):
        return []
    return [Action('%s (stall)' % ctx.obj_name(obj.group(1)), int(level.group(1)), int(xp.group(1)),
                   obj.group(1), '%s %s' % (ROCKCAKE, header))]


def _const(ctx, name):
    """^name as an int; plunder.constant puts comments after some values."""
    return int(ctx.constant(name).split('//', 1)[0].strip())


def _per_room(ctx, proc, rooms):
    """{room: constant value} out of a [proc,<proc>](int $room) switch; the switch's fall-through
    return is every room without a case. A literal 0 there is no value."""
    body = ctx.section(PLUNDER, '[proc,%s](int $room)(int)' % proc)
    out = {}
    for room, const in re.findall(r'case (\d+) : return\(\^(\w+)\);', body):
        out[int(room)] = _const(ctx, const)
    tail = re.search(r'^\}\s*\nreturn\((\^\w+|0)\);', body, re.M)
    if not out or not tail:
        fail('%s ~%s is no longer a switch on the room' % (PLUNDER, proc))
    for room in range(1, rooms + 1):
        if room not in out and tail.group(1) != '0':
            out[room] = _const(ctx, tail.group(1)[1:])
    return out


def _plunder(ctx):
    ctx.require(PLUNDER, 'if (stat(thieving) < ~plunder_room_level($room)) {', 'each room has a level')
    ctx.require(PLUNDER, '~thieving_xp(~plunder_urn_xp(%plunder_room));', 'an urn pays its room\'s xp')
    ctx.require(PLUNDER, '~thieving_xp(~plunder_chest_xp(%plunder_room));', 'a chest pays its room\'s xp')
    ctx.require(PLUNDER, 'def_int $xp = ~plunder_door_xp(%plunder_room);', 'a door pays its room\'s xp')
    ctx.require(PLUNDER, 'if ($lockpick = true) { $xp = divide($xp, 2); }', 'a lockpick halves it')
    ctx.require(PLUNDER, '~thieving_xp(^plunder_xp_trap);', 'the spear trap pays a constant')
    rooms = _const(ctx, 'plunder_rooms')
    levels = _per_room(ctx, 'plunder_room_level', rooms)
    out = [Action('Plunder spear trap', levels[1], _const(ctx, 'plunder_xp_trap'), None, PLUNDER)]
    for what, proc in (('urn', 'plunder_urn_xp'), ('chest', 'plunder_chest_xp'), ('door', 'plunder_door_xp')):
        for room, xp in sorted(_per_room(ctx, proc, rooms).items()):
            out.append(Action('Plunder %s (room %d)' % (what, room), levels[room], xp, None,
                              '%s ~%s room %d' % (PLUNDER, proc, room)))
    return out


def extract(ctx):
    ctx.require(SEA, '~thieving_xp(^fossil_chest_xp);', 'a clam or chest under the sea pays')
    sea = Action('Clam or chest (under the sea)', 1, ctx.int_constant('fossil_chest_xp'), 'mermaids_tear', SEA + ' ^fossil_chest_xp')
    return _pockets(ctx) + _stalls(ctx) + _chests(ctx) + _safe(ctx) + _rockcake(ctx) + _plunder(ctx) + [sea]
