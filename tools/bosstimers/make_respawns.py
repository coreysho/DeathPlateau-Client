#!/usr/bin/env python3
"""Generates NpcRespawns.java - where every npc the maps place comes back, and after how long.

THE BOSS TABLE, GENERALISED. make_bosses.py times a dozen bosses from the same three facts this
reads for every npc: the static spawn in maps/*.jm2, the npc config's respawnrate (100 ticks where
it does not say, the engine's default), and the npc_del the client sees as the despawn the clock
starts from. The readers are make_bosses.py's own, imported rather than copied, so the two tables
cannot disagree about where an npc stands or how long it takes.

WHAT THE ENGINE DOES, which is what the client is predicting. A static spawn is added with its
startX/startZ set to the jm2 tile; when it dies its death script ends in npc_del, which is
World.removeNpc(npc, type.respawnrate); respawnrate ticks later (scaled down a little by how many
are online, World.scaleByPlayerCount) World.addNpc puts it back on startX/startZ as its base type.

  - WHERE: the spawn tile, every one of them, in world tiles.
  - WHEN: respawnrate ticks from the despawn. The scaling is never more than a few percent and
    the client cannot see the player count, so the table holds the unscaled figure, the longest
    the wait can be.
  - WHICH SPAWN: the client sees an npc die somewhere, not which spawn it came from. An npc can
    only be so far from its spawn - it wanders within wanderrange and gives up a chase past
    maxrange (Engine-TS Npc.ts; maxrange defaults to wanderrange + 2, wanderrange to 5) - so each
    row carries that reach, and the plugin only considers spawns within it.
  - DIES AS ANOTHER NPC: make_bosses.py's SPAWNS_AS - the Kalphite Queen dies as her flying form
    and the map puts back the first; the Kraken dies as the Kraken and comes back a whirlpool.

    python3 tools/bosstimers/make_respawns.py [--check] [--content DIR]
"""
import argparse
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import make_bosses  # noqa: E402  (after the sys.path line, necessarily)

ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin/NpcRespawns.java')
DEFAULT_CONTENT = make_bosses.DEFAULT_CONTENT

# Engine-TS src/cache/config/NpcType.ts: "wanderrange = 5;" and "maxrange = -1; // default to
# wanderrange + 2 if not set", raised to wanderrange when a config sets it lower.
DEFAULT_WANDER = 5
MAXRANGE_OVER_WANDER = 2

# A Java string constant is at most 65535 bytes. One npc's row is far short of it - the most
# placed npc, the rat, is a few kilobytes - but a row that grew past it would not compile, and a
# generator that says so is better than a javac error about a constant.
LONGEST_ROW = 60000


def reach_of(config):
    """How far from its spawn the npc can be when it dies, in tiles."""
    wander = config.get('wanderrange', DEFAULT_WANDER)
    most = config.get('maxrange', -1)
    if most == -1:
        most = wander + MAXRANGE_OVER_WANDER
    return max(most, wander)


def read(content):
    npc_ids = make_bosses.read_pack(os.path.join(content, 'pack/npc.pack'))
    debug_of = dict((v, k) for k, v in npc_ids.items())
    configs = make_bosses.read_npc_configs(content)
    tiles = make_bosses.read_spawn_tiles(content)
    rows, left_out = [], []
    for npc in sorted(tiles):
        debug = debug_of.get(npc)
        config = configs.get(debug) if debug else None
        if config is None:
            left_out.append((npc, debug or '?', 'placed on the map, but no npc config or pack name'))
            continue
        if config['dupes']:
            left_out.append((npc, debug, 'configured twice (%s, %s)' % (config['where'], ', '.join(config['dupes']))))
            continue
        rate = config['respawnrate'] if config['respawnrate'] is not None else make_bosses.DEFAULT_RESPAWN
        spawns = sorted(set(tiles[npc]), key=lambda t: (t[2], t[0], t[1]))
        rows.append({
            'id': npc,
            'debug': debug,
            'ticks': rate,
            'reach': reach_of(config),
            'size': config.get('size', 1),
            'spawns': spawns,
            'rate_from': 'respawnrate' if config['respawnrate'] is not None else 'default',
        })
    dies_as = []
    for died, spawned in sorted(make_bosses.SPAWNS_AS.items()):
        if died in npc_ids and spawned in npc_ids and npc_ids[spawned] in tiles and died in configs:
            # THE DYING TYPE'S RESPAWNRATE, not the spawned one's: npc_del reads the npc's type as it
            # is at that moment (NpcOps NPC_DEL: state.activeNpc.type), and by then it has changed.
            rate = configs[died]['respawnrate']
            rate = rate if rate is not None else make_bosses.DEFAULT_RESPAWN
            dies_as.append((npc_ids[died], npc_ids[spawned], rate, died, spawned))
    return rows, dies_as, left_out


def row_text(row):
    return '%d %d %d %d %s' % (row['id'], row['ticks'], row['reach'], row['size'],
                            ' '.join('%d,%d,%d' % s for s in row['spawns']))


def render(rows, dies_as, left_out):
    total = sum(len(r['spawns']) for r in rows)
    lines = [
        'package jagex2.client.plugin.builtin;',
        '',
        '/**',
        ' * Where every npc the maps place comes back, and after how long.',
        ' *',
        ' * GENERATED by tools/bosstimers/make_respawns.py from the content - do not hand-edit;',
        ' * regenerate instead. NpcRespawnTest runs the generator again with --check when the content',
        ' * repo is beside this one, so an npc moved or retimed there and not here is a failing test.',
        ' *',
        ' * The same facts BossRespawns is built from, for every npc rather than a dozen bosses: the',
        ' * spawn tiles are the maps\' NPC sections, the time each npc config\'s respawnrate in ticks',
        ' * (100 where it does not say, the engine\'s default), counted from the npc_del the client sees',
        ' * as the npc despawning, and the reach how far from its spawn it can be when it dies',
        ' * (maxrange, or wanderrange + 2, wanderrange being 5 where the config does not say). Size is',
        ' * the npc\'s own, so a big one\'s timer covers the tiles it will stand on.',
        ' *',
        ' * %d npcs, %d spawns.' % (len(rows), total),
    ]
    if left_out:
        lines.append(' *')
        lines.append(' * LEFT OUT:')
        for npc, debug, why in left_out:
            lines.append(' * - %s (%d): %s' % (debug, npc, why))
    lines += [
        ' */',
        'final class NpcRespawns {',
        '',
        '\tprivate NpcRespawns() {',
        '\t}',
        '',
        '\t/**',
        '\t * One row per npc: "id ticks reach size x,z,level x,z,level ...", world tiles, sorted by id.',
        '\t *',
        '\t * TEXT RATHER THAN ARRAYS because there are twelve thousand spawns, and a static array',
        '\t * initialiser that size is past the 64 kilobytes a Java method may be. A row a string is a',
        '\t * few thousand constants, parsed once by NpcRespawnTimers when the setting is first on.',
        '\t */',
        '\tstatic final String[] ROWS = {',
    ]
    for row in rows:
        text = row_text(row)
        if len(text) > LONGEST_ROW:
            raise SystemExit('make_respawns: %s has a row of %d characters, past what a Java string holds'
                             % (row['debug'], len(text)))
        lines.append('\t\t"%s", // %s%s' % (text, row['debug'],
                                             '' if row['rate_from'] == 'respawnrate' else ', default respawn'))
    lines += [
        '\t};',
        '',
        '\t/**',
        '\t * {died as, spawned as, ticks}: an npc whose death is a different id from the one the map',
        '\t * puts back, and the dying one\'s respawnrate, which is the one npc_del reads.',
        '\t */',
        '\tstatic final int[][] DIES_AS = {',
    ]
    lines += ['\t\t{ %d, %d, %d }, // %s -> %s' % d for d in dies_as]
    lines += ['\t};', '}']
    return '\n'.join(lines) + '\n'


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--check', action='store_true', help='fail if the file is out of date')
    ap.add_argument('--content', default=DEFAULT_CONTENT)
    args = ap.parse_args()

    if not os.path.isdir(args.content):
        print('make_respawns: no content repo at %s' % args.content)
        return 2                      # not a failure: the content is simply not here
    rows, dies_as, left_out = read(args.content)
    if not rows:
        print('make_respawns: read no spawns at all - the patterns have gone stale')
        return 1
    want = render(rows, dies_as, left_out)
    spawns = sum(len(r['spawns']) for r in rows)
    if args.check:
        have = open(OUT, encoding='utf-8').read() if os.path.exists(OUT) else ''
        if have.replace('\r\n', '\n') == want:
            print('make_respawns: up to date (%d npcs, %d spawns)' % (len(rows), spawns))
            return 0
        print('make_respawns: OUT OF DATE - %d npcs and %d spawns in the content, regenerate with'
              % (len(rows), spawns))
        print('  python3 tools/bosstimers/make_respawns.py')
        return 1
    with open(OUT, 'w', encoding='utf-8', newline='\n') as f:
        f.write(want)
    print('make_respawns: wrote %d npcs, %d spawns to %s' % (len(rows), spawns, os.path.relpath(OUT, ROOT)))
    for npc, debug, why in left_out:
        print('  left out %s (%d): %s' % (debug, npc, why))
    return 0


if __name__ == '__main__':
    sys.exit(main())
