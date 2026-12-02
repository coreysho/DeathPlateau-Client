#!/usr/bin/env python3
"""Generates BossRespawns.java - which bosses come back and after how long - from the content.

WHERE EACH PART COMES FROM, all in ../DeathPlateau-Content:

  - WHICH NPCS ARE BOSSES: scripts/bosses/configs/boss_kills.enum, [boss_kill_index]. It is the
    content's own list, the one the boss kill counter keeps, so a boss added there is a boss here.
  - THEIR IDS: pack/npc.pack.
  - HOW LONG THEY TAKE TO COME BACK: respawnrate= in the npc's own config, in ticks. A config that
    does not say gets the engine's default of 100 (Engine-TS src/cache/config/NpcType.ts:
    "respawnrate = 100"). The engine starts that clock at npc_del (script/handlers/NpcOps.ts
    NPC_DEL -> World.removeNpc), which is the moment the client sees the npc go - so it is the
    clock from the despawn, exactly what the plugin counts from.
  - WHETHER THEY COME BACK AT ALL: a boss is only timed if it, or the npc it starts the fight as,
    has a static spawn in maps/*.jm2 (the NPC sections). TzTok-Jad and Zulrah are spawned by
    script into a fight of your own and never respawn, so they are left out and said so.
  - THE PICTURE: the pet the boss's death script rolls (~bosspet_roll(<item>, ...) in its
    [ai_queue3,<boss>], or the label that jumps to), from pack/obj.pack. A boss with no pet has
    no picture and the box shows its name.

The respawn is scaled down slightly by how many players are on (Engine-TS World.scaleByPlayerCount:
rate * (4000 - players) / 4000) - 2.5% sooner with 100 online. The client cannot see that count,
so the table holds the unscaled figure, which is the longest the wait can be.

    python3 tools/bosstimers/make_bosses.py [--check] [--content DIR]
"""
import argparse
import glob
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin/BossRespawns.java')
DEFAULT_CONTENT = os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

# Engine-TS src/cache/config/NpcType.ts: "respawnrate = 100; // default to 1-minute"
DEFAULT_RESPAWN = 100

# A boss that dies as a different npc from the one the map spawns. Neither link is a literal the
# generator could read off a script line, so they are written down here with where they are.
SPAWNS_AS = {
    # areas/area_kalphite/scripts/kalphite_queen.rs2:50 - the first form's death is
    # npc_changetype_keepall(kalphite_flyingqueen, ...); the map spawns kalphite_queen.
    'kalphite_flyingqueen': 'kalphite_queen',
    # areas/area_kraken_cove/scripts/kraken_combat.rs2:38 - a disturbed kraken_whirlpool becomes
    # the Kraken (npc_changetype($into, ...)), and "the npc then respawns as the whirlpool".
    'kraken': 'kraken_whirlpool',
}


def read_pack(path):
    """name -> id from a pack file's 'id=name' lines."""
    ids = {}
    for line in open(path, encoding='utf-8'):
        m = re.match(r'(\d+)=(\S+)\s*$', line.strip())
        if m:
            ids[m.group(2)] = int(m.group(1))
    return ids


def read_bosses(content):
    """The debug names in boss_kill_index, in its order."""
    path = os.path.join(content, 'scripts/bosses/configs/boss_kills.enum')
    out = []
    here = False
    for line in open(path, encoding='utf-8'):
        line = line.strip()
        if line.startswith('['):
            here = line == '[boss_kill_index]'
            continue
        m = re.match(r'val=(\w+),(-?\d+)$', line)
        if here and m and m.group(1) not in out:
            out.append(m.group(1))
    return out


def read_npc_configs(content):
    """debugname -> {'name', 'respawnrate', 'where', ...} from every .npc file.

    Also wanderrange, maxrange and size where the config says, which make_respawns.py reads.
    """
    configs = {}
    for path in sorted(glob.glob(os.path.join(content, 'scripts', '**', '*.npc'), recursive=True)):
        rel = os.path.relpath(path, content).replace('\\', '/')
        current = None
        for number, line in enumerate(open(path, encoding='utf-8', errors='replace'), 1):
            line = line.strip()
            m = re.match(r'\[(\w+)\]$', line)
            if m:
                current = m.group(1)
                if current in configs:
                    configs[current]['dupes'].append('%s:%d' % (rel, number))
                else:
                    configs[current] = {'name': None, 'respawnrate': None,
                                        'where': '%s:%d' % (rel, number), 'dupes': []}
                continue
            if current is None:
                continue
            if line.startswith('name='):
                configs[current]['name'] = line[5:]
            elif line.startswith('respawnrate='):
                configs[current]['respawnrate'] = int(line[12:])
                configs[current]['rate_at'] = '%s:%d' % (rel, number)
            elif line.startswith('wanderrange=') or line.startswith('maxrange=') or line.startswith('size='):
                # For make_respawns.py: how far from its spawn an npc can be when it dies.
                key, _, value = line.partition('=')
                configs[current][key] = int(value)
    return configs


def read_spawn_tiles(content):
    """npc id -> [(x, z, level), ...]: every static spawn, in world tiles.

    A jm2 NPC line is "level x z: id" with x and z local to the square the file is named after
    (m<mx>_<mz>.jm2), so the world tile is the square times 64 plus the local one - the tile the
    engine puts in the npc's startX/startZ and brings it back to (World.addNpc).

    Shared with make_respawns.py, which times every npc the maps place rather than only the
    bosses: one reader of the spawns, so the two tables cannot disagree about where an npc is.
    """
    tiles = {}
    for path in sorted(glob.glob(os.path.join(content, 'maps', '*.jm2'))):
        square = re.match(r'm(\d+)_(\d+)\.jm2$', os.path.basename(path))
        if not square:
            continue
        base_x, base_z = int(square.group(1)) * 64, int(square.group(2)) * 64
        text = open(path, encoding='utf-8', errors='replace').read()
        at = text.find('==== NPC ====')
        if at < 0:
            continue
        end = text.find('====', at + 13)
        section = text[at + 13:end if end >= 0 else len(text)]
        for m in re.finditer(r'^\s*(\d+) (\d+) (\d+): (\d+)', section, re.M):
            level, x, z, npc = (int(g) for g in m.groups())
            tiles.setdefault(npc, []).append((base_x + x, base_z + z, level))
    return tiles


def read_static_spawns(content):
    """The npc ids placed in any map's NPC section."""
    return set(read_spawn_tiles(content))


HEADER = re.compile(r'^(\[\w+,[^\]]+\])', re.M)


def read_scripts(content):
    """'[trigger,subject]' -> (body text, file:line), for the death triggers and labels."""
    blocks = {}
    for path in glob.glob(os.path.join(content, 'scripts', '**', '*.rs2'), recursive=True):
        text = open(path, encoding='utf-8', errors='replace').read()
        if '[ai_queue3,' not in text and '[label,' not in text:
            continue
        rel = os.path.relpath(path, content).replace('\\', '/')
        heads = list(HEADER.finditer(text))
        for i, m in enumerate(heads):
            key = m.group(1)
            if not (key.startswith('[ai_queue3,') or key.startswith('[label,')):
                continue
            body = text[m.end():heads[i + 1].start() if i + 1 < len(heads) else len(text)]
            where = '%s:%d' % (rel, text.count('\n', 0, m.start()) + 1)
            was = blocks.get(key, ('', ''))
            blocks[key] = (was[0] + body, was[1] or where)
    return blocks


def pet_of(boss, blocks):
    """The pet item the boss's death rolls, following one jump to a label, or None."""
    death = blocks.get('[ai_queue3,%s]' % boss)
    if not death:
        return None, None
    text, where = death
    for label in re.findall(r'@(\w+)', text):
        jumped = blocks.get('[label,%s]' % label)
        if jumped:
            text += jumped[0]
    m = re.search(r'~bosspet_roll\((\w+)', text)
    return (m.group(1), where) if m else (None, where)


def read(content):
    npc_ids = read_pack(os.path.join(content, 'pack/npc.pack'))
    obj_ids = read_pack(os.path.join(content, 'pack/obj.pack'))
    configs = read_npc_configs(content)
    spawns = read_static_spawns(content)
    blocks = read_scripts(content)
    rows, left_out = [], []
    for boss in read_bosses(content):
        config = configs.get(boss)
        if boss not in npc_ids or config is None:
            left_out.append((boss, 'no npc config or pack id'))
            continue
        if config['dupes']:
            left_out.append((boss, 'configured twice (%s, %s)' % (config['where'], ', '.join(config['dupes']))))
            continue
        spawned = SPAWNS_AS.get(boss, boss)
        if npc_ids.get(spawned) not in spawns:
            left_out.append((boss, 'not placed on any map - spawned by script, so it never respawns'))
            continue
        rate = config['respawnrate'] if config['respawnrate'] is not None else DEFAULT_RESPAWN
        pet, death_at = pet_of(boss, blocks)
        rows.append({
            'debug': boss,
            'id': npc_ids[boss],
            'spawn': npc_ids[spawned],
            'spawn_debug': spawned,
            'name': config['name'] or boss,
            'ticks': rate,
            'rate_at': config.get('rate_at') or ('%s (no respawnrate: the engine default)' % config['where']),
            'pet': obj_ids.get(pet, -1) if pet else -1,
            'pet_name': pet or '',
            'death_at': death_at or '',
        })
    return rows, left_out


def render(rows, left_out):
    q = lambda s: '"' + s.replace('\\', '\\\\').replace('"', '\\"') + '"'
    lines = [
        'package jagex2.client.plugin.builtin;',
        '',
        '/**',
        ' * Which bosses come back, after how long, and the picture for each.',
        ' *',
        ' * GENERATED by tools/bosstimers/make_bosses.py from the content - do not hand-edit;',
        ' * regenerate instead. BossTimersTest runs the generator again with --check when the content',
        ' * repo is beside this one, so a boss added there and not here is a failing test.',
        ' *',
        ' * The bosses are the content\'s own list (scripts/bosses/configs/boss_kills.enum), the times',
        ' * each npc config\'s respawnrate in ticks (100 where it does not say, the engine\'s default),',
        ' * counted from the npc_del the client sees as the boss despawning.',
    ]
    if left_out:
        lines.append(' *')
        lines.append(' * LEFT OUT:')
        for boss, why in left_out:
            lines.append(' * - %s: %s' % (boss, why))
    lines += [
        ' */',
        'final class BossRespawns {',
        '',
        '\tprivate BossRespawns() {',
        '\t}',
        '',
        '\t/** The npc that dies (pack/npc.pack). */',
        '\tstatic final int[] NPC = {',
    ]
    lines += ['\t\t%d, // %s' % (r['id'], r['debug']) for r in rows]
    lines += ['\t};', '', '\t/** The npc the map puts back: the same one, unless the fight starts as another. */',
              '\tstatic final int[] SPAWN = {']
    lines += ['\t\t%d, // %s' % (r['spawn'], r['spawn_debug']) for r in rows]
    lines += ['\t};', '', '\t/** What it is called, off its own npc config. */', '\tstatic final String[] NAME = {']
    lines += ['\t\t%s,' % q(r['name']) for r in rows]
    lines += ['\t};', '', '\t/** Ticks from despawn to respawn. */', '\tstatic final int[] TICKS = {']
    lines += ['\t\t%d, // %s' % (r['ticks'], r['rate_at']) for r in rows]
    lines += ['\t};', '', '\t/** The pet item its death rolls, for the picture; -1 for none. */', '\tstatic final int[] PET = {']
    lines += ['\t\t%d, // %s' % (r['pet'], ('%s, %s' % (r['pet_name'], r['death_at'])) if r['pet_name'] else 'no pet') for r in rows]
    lines += [
        '\t};',
        '',
        '\t/** Where an npc id is in the table, or -1 for one that is not a boss. */',
        '\tstatic int indexOf(int npcId) {',
        '\t\tfor (int i = 0; i < NPC.length; i++) {',
        '\t\t\tif (NPC[i] == npcId) {',
        '\t\t\t\treturn i;',
        '\t\t\t}',
        '\t\t}',
        '\t\treturn -1;',
        '\t}',
        '}',
    ]
    return '\n'.join(lines) + '\n'


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--check', action='store_true', help='fail if the file is out of date')
    ap.add_argument('--content', default=DEFAULT_CONTENT)
    args = ap.parse_args()

    if not os.path.isdir(args.content):
        print('make_bosses: no content repo at %s' % args.content)
        return 2                      # not a failure: the content is simply not here
    rows, left_out = read(args.content)
    if not rows:
        print('make_bosses: read no bosses at all - the patterns have gone stale')
        return 1
    want = render(rows, left_out)
    if args.check:
        have = open(OUT, encoding='utf-8').read() if os.path.exists(OUT) else ''
        if have.replace('\r\n', '\n') == want:
            print('make_bosses: up to date (%d bosses)' % len(rows))
            return 0
        print('make_bosses: OUT OF DATE - %d bosses in the content, regenerate with' % len(rows))
        print('  python3 tools/bosstimers/make_bosses.py')
        return 1
    with open(OUT, 'w', encoding='utf-8', newline='\n') as f:
        f.write(want)
    print('make_bosses: wrote %d bosses to %s' % (len(rows), os.path.relpath(OUT, ROOT)))
    for boss, why in left_out:
        print('  left out %s: %s' % (boss, why))
    return 0


if __name__ == '__main__':
    sys.exit(main())
