#!/usr/bin/env python3
"""Generates WorldMapPoints.java - the World map plugin's layers - from the content.

RuneLite's World Map plugin puts extra icons on the map, each layer switched on and off on its
own: where quests start, the agility shortcuts with the level each needs, teleport destinations,
fairy rings by code, farming patches, rare trees, mining sites. Its lists are Old School's,
written by hand. These are THIS server's, read out of DeathPlateau-Content, so a shortcut the
content adds is on the map the next time this is run, and a teleport it moves moves.

EVERY POSITION IS THE CONTENT'S. Nothing here carries a coordinate of its own:

  quests      the npc the first step of each quest talks to (the client's own quest helper table,
              src/main/resources/deathplateau/quests.json, which is the engine's export of the
              quest walks) - and that npc's static spawn in the maps' NPC sections. Of several
              spawns, the one nearest the helper's start. A quest that starts at a loc (the
              Recipe for Disaster dinner guests) is that loc's placement. The name is the
              journal's own, quest_requirement.dbrow.
  shortcuts   every [oploc*,x] handler outside the agility courses that refuses a player below
              `stat(agility) < n`; the loc, or every loc in the category, placed in the maps'
              LOC sections; the loc's own name= for the label.
  teleports   magic_spell_table rows with a tele_coord (the standard, Ancient and Lunar books;
              Tele Other and the Lunar group spells land where the caster's own spell does, so
              they are not separate points), and the coordinates the enchanted jewellery scripts
              teleport to.
  fairy rings the ENTER switch in fairy_rings.rs2 and the ^fairy_to_* coordinate each code
              travels to - the ring at the far end - named the way FairyRingCodes names them.
  farming     every placed loc in category farming_patch, a site being the patches within a
              few tiles of each other, each named by its own multiloc's weeded child.
  rare trees  woodcutting_trees rows from level 35 up (teak and better), their locs placed in
              the maps, grouped by kind.
  mining      mining_table rows and their placed rocks, grouped into sites, with each ore's level.

LEFT OUT, and why:

  minigames and dungeon entrances. The map already draws both: they are minigame_start_icon and
  dungeonentrance_icon, locs with a mapfunction and nothing else - no name, no op, no script. A
  layer of its own would be the same icons again with names this generator had to invent.

    python3 tools/worldmap/make_layers.py [--check] [--content DIR]
"""
import argparse
import glob
import importlib.util
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin/WorldMapPoints.java')
QUESTS_JSON = os.path.join(ROOT, 'src/main/resources/deathplateau/quests.json')
DEFAULT_CONTENT = os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')


def sibling(name, rel):
    """Another generator here, as a module, so its readers are shared rather than copied."""
    spec = importlib.util.spec_from_file_location(name, os.path.join(ROOT, rel))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


bosses = sibling('make_bosses', 'tools/bosstimers/make_bosses.py')
fairy = sibling('make_codes', 'tools/fairyrings/make_codes.py')

# The layers, in the order the plugin numbers them.
LAYERS = ['QUESTS', 'SHORTCUTS', 'TELEPORTS', 'FAIRY_RINGS', 'FARMING', 'RARE_TREES', 'MINING']

# Agility handlers that are courses rather than shortcuts: the courses are on the map already
# (agility_training_icon), and a lap's obstacles one by one would bury the shortcuts.
COURSE_FILES = re.compile(r'(skill_agility/scripts/(\w+_course|agility_guide)\.rs2'
                          r'|minigames/game_agilityarena/|minigames/game_skullball/)')

# A tree is rare from teak up; willows and oaks are everywhere.
RARE_TREE_LEVEL = 35

# How close two things have to be to be one point on the map. A world map at its widest draws a
# tile a pixel, so a dozen rocks a few tiles apart are one icon whatever happens.
SITE_TILES = {'FARMING': 12, 'RARE_TREES': 10, 'MINING': 8, 'SHORTCUTS': 4}

# Two teleports landing this close are one point, with both on its tooltip.
SAME_PLACE = 3

COORD = re.compile(r'\b(\d)_(\d+)_(\d+)_(\d+)_(\d+)\b')


def coord(text):
    m = COORD.search(text)
    if not m:
        return None
    level, mx, mz, lx, lz = (int(g) for g in m.groups())
    return (mx * 64 + lx, mz * 64 + lz, level)


def rel(content, path):
    return os.path.relpath(path, content).replace('\\', '/')


# ------------------------------------------------------------------ readers


def read_locs(content):
    """debugname -> {'name', 'category', 'multiloc': [child, ...]} from every .loc file."""
    locs = {}
    for path in sorted(glob.glob(os.path.join(content, 'scripts', '**', '*.loc'), recursive=True)):
        current = None
        for line in open(path, encoding='utf-8', errors='replace'):
            line = line.strip()
            m = re.match(r'\[(\w+)\]$', line)
            if m:
                current = locs.setdefault(m.group(1), {'name': None, 'category': None, 'multiloc': []})
                continue
            if current is None:
                continue
            if line.startswith('name='):
                current['name'] = line[5:]
            elif line.startswith('category='):
                current['category'] = line[9:]
            elif line.startswith('multiloc='):
                current['multiloc'].append(line.split(',', 1)[1].strip())
    return locs


def read_bridges(content):
    """The world tiles whose level-1 floor is drawn at level 0: a bridge, a pier, a walkway.

    THE MAP SECTION'S f2 (LINK_BELOW). The engine moves every loc on such a tile down a level
    when it loads the map (GameMap: "bridged ? level - 1 : level"), so the loc file says level 1
    and the game has it on level 0 - and a map that believed the file would put the Coal truck
    log balance on a floor nobody can stand on.
    """
    bridged = set()
    for path in sorted(glob.glob(os.path.join(content, 'maps', '*.jm2'))):
        square = re.match(r'm(\d+)_(\d+)\.jm2$', os.path.basename(path))
        if not square:
            continue
        base_x, base_z = int(square.group(1)) * 64, int(square.group(2)) * 64
        text = open(path, encoding='utf-8', errors='replace').read()
        end = text.find('==== LOC ====')
        for m in re.finditer(r'^1 (\d+) (\d+):[^\n]*\bf(\d+)', text[:end if end >= 0 else len(text)], re.M):
            if int(m.group(3)) & 2:
                bridged.add((base_x + int(m.group(1)), base_z + int(m.group(2))))
    return bridged


def read_loc_tiles(content):
    """loc id -> [(x, z, level)] from every map's LOC section ("level x z: id shape angle").

    The level is the one the game puts the loc on, which a bridge tile lowers (read_bridges).
    """
    bridged = read_bridges(content)
    tiles = {}
    for path in sorted(glob.glob(os.path.join(content, 'maps', '*.jm2'))):
        square = re.match(r'm(\d+)_(\d+)\.jm2$', os.path.basename(path))
        if not square:
            continue
        base_x, base_z = int(square.group(1)) * 64, int(square.group(2)) * 64
        text = open(path, encoding='utf-8', errors='replace').read()
        at = text.find('==== LOC ====')
        if at < 0:
            continue
        end = text.find('====', at + 13)
        for m in re.finditer(r'^\s*(\d+) (\d+) (\d+): (\d+)', text[at + 13:end if end >= 0 else len(text)], re.M):
            level, x, z, loc = (int(g) for g in m.groups())
            if level >= 1 and (base_x + x, base_z + z) in bridged:
                level -= 1
            tiles.setdefault(loc, []).append((base_x + x, base_z + z, level))
    return tiles


HEADER = re.compile(r'^\[(\w+),([^\]]+)\]', re.M)


def read_handlers(content):
    """[(trigger, subject, body, file)] for every script block."""
    out = []
    for path in sorted(glob.glob(os.path.join(content, 'scripts', '**', '*.rs2'), recursive=True)):
        text = open(path, encoding='utf-8', errors='replace').read()
        heads = list(HEADER.finditer(text))
        for i, m in enumerate(heads):
            body = text[m.end():heads[i + 1].start() if i + 1 < len(heads) else len(text)]
            out.append((m.group(1), m.group(2), body, rel(content, path)))
    return out


def read_dbrows(content, table):
    """[(row, {column: [value, ...]}, file)] for one dbtable's rows."""
    out = []
    for path in sorted(glob.glob(os.path.join(content, 'scripts', '**', '*.dbrow'), recursive=True)):
        row, data = None, None
        for line in open(path, encoding='utf-8', errors='replace'):
            line = line.strip()
            m = re.match(r'\[(\w+)\]$', line)
            if m:
                if row and data.get('table') == [table]:
                    out.append((row, data, rel(content, path)))
                row, data = m.group(1), {}
                continue
            if row is None:
                continue
            if line.startswith('table='):
                data['table'] = [line[6:]]
            elif line.startswith('data='):
                key, _, value = line[5:].partition(',')
                data.setdefault(key, []).append(value)
        if row and data.get('table') == [table]:
            out.append((row, data, rel(content, path)))
    return out


# ------------------------------------------------------------------ grouping


def sites(tiles, reach):
    """Single-link groups of (x, z, level, payload): anything within reach of a member joins."""
    groups = []
    for t in sorted(tiles, key=lambda t: (t[2], t[0], t[1])):
        joined = [g for g in groups if g[0][2] == t[2]
                  and any(max(abs(m[0] - t[0]), abs(m[1] - t[1])) <= reach for m in g)]
        if not joined:
            groups.append([t])
            continue
        first = joined[0]
        first.append(t)
        for other in joined[1:]:
            first.extend(other)
            groups.remove(other)
    return groups


def centre(group):
    """The member nearest the middle, so the icon is on a thing rather than between two."""
    cx = sum(m[0] for m in group) / len(group)
    cz = sum(m[1] for m in group) / len(group)
    best = min(group, key=lambda m: ((m[0] - cx) ** 2 + (m[1] - cz) ** 2, m[0], m[1]))
    return best[0], best[1], best[2]


def title(text):
    return text[:1].upper() + text[1:]


# ------------------------------------------------------------------ the layers


def quests(content, npc_ids, loc_ids, npc_tiles, loc_tiles, left_out):
    names = {}
    for _row, data, _f in read_dbrows(content, 'quest_requirement'):
        if data.get('quest') and data.get('name'):
            names[data['quest'][0].split(':', 1)[-1]] = data['name'][0]
    table = json.load(open(QUESTS_JSON, encoding='utf-8'))['quests']
    points = []
    for quest in table:
        stage = quest['stages'][0] if quest.get('stages') else None
        steps = [s for s in (stage['steps'] if stage and stage.get('from') == 0 else [])
                 if s.get('kind') in ('talk', 'loc') and s.get('target')]
        name = names.get(quest['id']) or quest['name'].title()
        if not steps:
            left_out.append(('QUESTS', name, 'the helper table has no first person or thing to go to'))
            continue
        step = steps[0]
        if step['kind'] == 'talk':
            spawns = npc_tiles.get(npc_ids.get(step['target']), [])
        else:
            spawns = loc_tiles.get(loc_ids.get(step['target']), [])
        if not spawns:
            left_out.append(('QUESTS', name, '%s is not placed on any map' % step['target']))
            continue
        start = quest.get('start') or step.get('at')
        if start:
            spawns = sorted(spawns, key=lambda t: (max(abs(t[0] - start[0]), abs(t[1] - start[1])), t))
        who = step.get('label') or step['target']
        points.append((spawns[0], name, ('Talk to %s' % who) if step['kind'] == 'talk' else who))
    # TWO QUESTS, ONE PERSON: one point that names both, then who it is, rather than two discs on
    # one tile and a tooltip that can only ever find the top one.
    at = {}
    for tile, name, action in points:
        names, actions = at.setdefault(tile, ([], []))
        names.append(name)
        if action not in actions:
            actions.append(action)
    return [(t[0], t[1], t[2], 0, '|'.join(sorted(names) + actions)) for t, (names, actions) in at.items()]


def shortcuts(content, handlers, locs, loc_ids, loc_tiles, left_out):
    by_category = {}
    for debug, conf in locs.items():
        if conf['category']:
            by_category.setdefault(conf['category'], []).append(debug)
    found = []
    for trigger, subject, body, path in handlers:
        if not re.match(r'oploc[1-5]$', trigger) or COURSE_FILES.search(path):
            continue
        m = re.search(r'stat(?:_base)?\(agility\)\s*<\s*(\d+)', body)
        if not m:
            continue
        need = int(m.group(1))
        debugs = by_category.get(subject[1:], []) if subject.startswith('_') else [subject]
        tiles = []
        for debug in debugs:
            for t in loc_tiles.get(loc_ids.get(debug), []):
                tiles.append(t + (debug,))
        if not tiles:
            left_out.append(('SHORTCUTS', subject, 'gated at Agility %d in %s, but no loc it binds is placed' % (need, path)))
            continue
        for group in sites(tiles, SITE_TILES['SHORTCUTS']):
            x, z, level = centre(group)
            label = locs.get(group[0][3], {}).get('name') or 'Shortcut'
            found.append((x, z, level, need, '%s|Agility %d' % (label, need)))
    return found


def teleports(content, left_out):
    found = []
    for row, data, _path in read_dbrows(content, 'magic_spell_table'):
        if not data.get('tele_coord'):
            continue
        spell = (data.get('spell') or [''])[0].lstrip('^')
        if spell.startswith('teleother_') or spell.startswith('tele_group_'):
            # Somebody else's teleport, or your own with company: the same place either way.
            continue
        where = coord(data['tele_coord'][0])
        name = (data.get('name') or [''])[0].strip('"') or ' '.join(title(w) for w in spell.split('_'))
        need = int((data.get('levelrequired') or ['0'])[0])
        found.append((where[0], where[1], where[2], need, '%s|Magic %d' % (name, need)))
    folder = os.path.join(content, 'scripts', 'general', 'scripts', 'enchanted_jewellry')
    for path in sorted(glob.glob(os.path.join(folder, '*.rs2'))):
        item = title(os.path.basename(path)[:-4].replace('_', ' '))
        lines = open(path, encoding='utf-8', errors='replace').read().split('\n')
        # WHAT EACH CHOICE IS CALLED, where the script says: the menu it offers
        # (~p_choice5_header("Edgeville.", 1, "Karamja.", 2, ...)) or the comment over the label
        # ("// $choice: 1 the Duel Arena, 2 Castle Wars.").
        called = {}
        for line in lines:
            if '~p_choice' in line:
                for text, number in re.findall(r'"([^"]+)",\s*(\d+)', line):
                    # The first menu: a later one asks about something else (the ring of wealth's
                    # Features, and its "Yes, for 50,000 coins").
                    called.setdefault(int(number), text.rstrip('.'))
            m = re.search(r'//\s*\$choice:\s*(.+)$', line)
            if m:
                for number, text in re.findall(r'(\d+)\s+([^,.]+)', m.group(1)):
                    called[int(number)] = place_name(text)
        choice = None
        for line in lines:
            m = re.search(r'\bcase (\d+)\s*:|\$choice = (\d+)\)', line)
            if m:
                choice = int(m.group(1) or m.group(2))
            if 'player_teleport_normal(' not in line and 'map_findsquare(' not in line:
                continue
            where = coord(line)
            if not where:
                continue
            said = re.search(r'//\s*(.+?)\s*$', line)
            name = said.group(1) if said else called.get(choice) if 'case ' in line or choice else None
            found.append((where[0], where[1], where[2], 0, item + ('|' + name if name else '')))
    return found


def place_name(text):
    """'the Duel Arena' as 'Duel Arena', the way FairyRingCodes says a place."""
    text = text.strip()
    return title(text[4:] if text.lower().startswith('the ') else text)


def fairy_rings(content, left_out):
    area = os.path.join(content, fairy.AREA)
    to = {}
    for line in open(os.path.join(area, 'configs', 'fairy_rings.constant'), encoding='utf-8'):
        m = re.match(r'\^fairy_to_(\w+)\s*=\s*(\S+)', line.strip())
        if m:
            to[m.group(1)] = coord(m.group(2))
    script = open(os.path.join(area, 'scripts', 'fairy_rings.rs2'), encoding='utf-8').read()
    codes = fairy.read_codes(content)
    found = []
    for code, (target, _line) in sorted(fairy.read_switch(content).items()):
        if not target.startswith('fairy_to_'):
            # A case that jumps to a label of its own (DLS: the Myreque's cave, behind a quest).
            # Its destination is the travel in that label.
            label = re.search(r'\[label,%s\](.*?)(?=^\[)' % re.escape(target), script, re.S | re.M)
            travel = re.search(r'@fairy_ring_travel\(\^(fairy_to_\w+)\)', label.group(1)) if label else None
            if not travel:
                left_out.append(('FAIRY_RINGS', code, 'its case goes to @%s, which travels nowhere' % target))
                continue
            target = travel.group(1)
        where = to.get(target[len('fairy_to_'):])
        if not where or code not in codes:
            left_out.append(('FAIRY_RINGS', code, 'no ^%s coordinate' % target))
            continue
        place, needs = fairy.place(codes[code][1])
        found.append((where[0], where[1], where[2], 0,
                      'Fairy ring %s|%s%s' % (code, place, (' (' + needs + ')') if needs else '')))
    return found


def farming(locs, loc_ids, loc_tiles):
    tiles = []
    for debug, conf in locs.items():
        if conf['category'] != 'farming_patch':
            continue
        # THE WEEDED CHILD NAMES IT: "Allotment", "Herb Patch". The weedy stages before it are
        # called something generic, and the parent has no name of its own.
        kind = None
        for child in sorted(conf['multiloc'], key=lambda c: not c.endswith('_weeded')):
            name = (locs.get(child) or {}).get('name') or ''
            if name and (child.endswith('_weeded') or 'patch' in name.lower()):
                kind = name[:1].upper() + name[1:].lower()
                break
        kind = kind or 'Farming patch'
        # ONE PATCH, MANY TILES: an allotment is a loc on each of its eighteen tiles, so the
        # tiles of one loc are first made one patch, and the patches then one site.
        for patch in sites([t + (kind,) for t in loc_tiles.get(loc_ids.get(debug), [])], 1):
            tiles.append(centre(patch) + (kind,))
    found = []
    for group in sites(tiles, SITE_TILES['FARMING']):
        x, z, level = centre(group)
        counts = {}
        for member in group:
            counts[member[3]] = counts.get(member[3], 0) + 1
        found.append((x, z, level, 0, 'Farming patches|' + ', '.join(
            kind + ((' x%d' % n) if n > 1 else '') for kind, n in sorted(counts.items()))))
    return found


def rare_trees(content, locs, loc_ids, loc_tiles):
    found = []
    for _row, data, _path in read_dbrows(content, 'woodcutting_trees'):
        need = int((data.get('levelrequired') or ['1'])[0])
        if need < RARE_TREE_LEVEL:
            continue
        names = {}
        tiles = []
        for debug in data.get('tree', []):
            for t in loc_tiles.get(loc_ids.get(debug), []):
                tiles.append(t + (debug,))
                loc = locs.get(debug) or {}
                # a tree that changes with a varbit has no name of its own: the plainest of its states'
                name = loc.get('name') or min(filter(None, ((locs.get(c) or {}).get('name') for c in loc.get('multiloc') or ())), key=len, default=None)
                if name:
                    names[name] = names.get(name, 0) + 1
        if not tiles:
            continue
        name = max(sorted(names), key=lambda n: names[n]) if names else 'Tree'
        for group in sites(tiles, SITE_TILES['RARE_TREES']):
            x, z, level = centre(group)
            found.append((x, z, level, need, '%s%s|Woodcutting %d' % (
                name, (' x%d' % len(group)) if len(group) > 1 else '', need)))
    return found


def mining(content, loc_ids, loc_tiles):
    tiles = []
    for _row, data, _path in read_dbrows(content, 'mining_table'):
        ore = title((data.get('ore_name') or ['rock'])[0])
        need = int((data.get('rock_level') or ['1'])[0])
        for debug in data.get('rock', []):
            for t in loc_tiles.get(loc_ids.get(debug), []):
                tiles.append(t + ((ore, need),))
    found = []
    for group in sites(tiles, SITE_TILES['MINING']):
        x, z, level = centre(group)
        counts = {}
        for member in group:
            counts[member[3]] = counts.get(member[3], 0) + 1
        ores = sorted(counts.items(), key=lambda o: (o[0][1], o[0][0]))
        found.append((x, z, level, min(o[0][1] for o in ores), 'Mining site|' + ', '.join(
            '%s %d%s' % (ore, need, (' x%d' % n) if n > 1 else '') for (ore, need), n in ores)))
    return found


def merge(points, reach=SAME_PLACE, same_name=False):
    """Points of one layer that land on the same place, as one point with every line on it.

    same_name keeps two different things apart however close: the two ends of one underwall
    tunnel are one shortcut, a fence beside a stile is two.
    """
    out = []
    for p in points:
        for i, q in enumerate(out):
            if q[2] != p[2] or max(abs(q[0] - p[0]), abs(q[1] - p[1])) > reach:
                continue
            if same_name and q[4].split('|')[0] != p[4].split('|')[0]:
                continue
            lines = q[4].split('|')
            for line in p[4].split('|'):
                if line not in lines:
                    lines.append(line)
            out[i] = (q[0], q[1], q[2], q[3] if q[3] else p[3], '|'.join(lines))
            break
        else:
            out.append(p)
    return out


def read(content):
    npc_ids = bosses.read_pack(os.path.join(content, 'pack/npc.pack'))
    loc_ids = bosses.read_pack(os.path.join(content, 'pack/loc.pack'))
    npc_tiles = bosses.read_spawn_tiles(content)
    loc_tiles = read_loc_tiles(content)
    locs = read_locs(content)
    handlers = read_handlers(content)
    left_out = []
    layers = {
        'QUESTS': quests(content, npc_ids, loc_ids, npc_tiles, loc_tiles, left_out),
        'SHORTCUTS': merge(shortcuts(content, handlers, locs, loc_ids, loc_tiles, left_out),
                           SITE_TILES['SHORTCUTS'], same_name=True),
        'TELEPORTS': merge(teleports(content, left_out)),
        'FAIRY_RINGS': fairy_rings(content, left_out),
        'FARMING': farming(locs, loc_ids, loc_tiles),
        'RARE_TREES': rare_trees(content, locs, loc_ids, loc_tiles),
        'MINING': mining(content, loc_ids, loc_tiles),
    }
    for name in LAYERS:
        layers[name] = sorted(set(layers[name]), key=lambda p: (p[2], p[0], p[1], p[4]))
    return layers, left_out


def jstr(s):
    return '"' + s.replace('\\', '\\\\').replace('"', '\\"') + '"'


def render(layers, left_out):
    lines = [
        'package jagex2.client.plugin.builtin;',
        '',
        '/**',
        ' * What the World map plugin puts on the map: one list per layer.',
        ' *',
        ' * GENERATED by tools/worldmap/make_layers.py from the content - do not hand-edit; regenerate',
        ' * instead. WorldMapLayersTest runs the generator again with --check when the content repo is',
        ' * beside this one, so a shortcut, a teleport or a quest added there and not here fails.',
        ' *',
        ' * Each entry is "x,z,level|need|line|line...": a world tile, the level the point asks for (an',
        ' * Agility shortcut\'s, a spell\'s Magic, a tree\'s Woodcutting, a site\'s easiest ore; 0 for',
        ' * none), and the lines of its tooltip, the first being what it is.',
        ' *',
    ]
    for name in LAYERS:
        lines.append(' * %-12s %d' % (name.lower().replace('_', ' '), len(layers[name])))
    if left_out:
        lines.append(' *')
        lines.append(' * LEFT OUT:')
        for layer, what, why in left_out:
            lines.append(' * - %s %s: %s' % (layer.lower().replace('_', ' '), what, why))
    lines += [
        ' */',
        'final class WorldMapPoints {',
        '',
        '\tprivate WorldMapPoints() {',
        '\t}',
    ]
    for name in LAYERS:
        lines += ['', '\tstatic final String[] %s = {' % name]
        for x, z, level, need, text in layers[name]:
            lines.append('\t\t%s,' % jstr('%d,%d,%d|%d|%s' % (x, z, level, need, text)))
        lines.append('\t};')
    lines.append('}')
    return '\n'.join(lines) + '\n'


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--check', action='store_true', help='fail if the file is out of date')
    ap.add_argument('--content', default=DEFAULT_CONTENT)
    args = ap.parse_args()

    if not os.path.isdir(args.content):
        print('make_layers: no content repo at %s' % args.content)
        return 2                      # not a failure: the content is simply not here
    layers, left_out = read(args.content)
    empty = [n for n in LAYERS if not layers[n]]
    if empty:
        print('make_layers: read nothing for %s - the patterns have gone stale' % ', '.join(empty))
        return 1
    want = render(layers, left_out)
    summary = ', '.join('%d %s' % (len(layers[n]), n.lower().replace('_', ' ')) for n in LAYERS)
    if args.check:
        have = open(OUT, encoding='utf-8').read() if os.path.exists(OUT) else ''
        if have.replace('\r\n', '\n') == want:
            print('make_layers: up to date (%s)' % summary)
            return 0
        print('make_layers: OUT OF DATE (%s in the content), regenerate with' % summary)
        print('  python3 tools/worldmap/make_layers.py')
        return 1
    with open(OUT, 'w', encoding='utf-8', newline='\n') as f:
        f.write(want)
    print('make_layers: wrote %s to %s' % (summary, os.path.relpath(OUT, ROOT)))
    for layer, what, why in left_out:
        print('  left out %s %s: %s' % (layer.lower(), what, why))
    return 0


if __name__ == '__main__':
    sys.exit(main())
