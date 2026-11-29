#!/usr/bin/env python3
"""Generates SkillingData.java - the ids and messages the four skilling plugins recognise.

WHY THE CLIENT CARRIES THIS AT ALL. The Woodcutting, Fishing, Mining and Cooking plugins work the
way RuneLite's do: they count the game's own chat lines ("You get some logs.") and judge whether
you are still at it from your animation. Every one of those is a fact about THIS server's
content, not about Old School: the lines are written in its scripts, the animations are packed
ids that the content assigns, and the rocks, trees and fishing spots are packed loc and npc ids
that move whenever the content is renumbered. A table copied from RuneLite would match nothing.

GENERATED, SO IT CANNOT SILENTLY GO STALE. Run with --check and it fails if the committed file
disagrees with the content; SkillingTest runs that whenever the content is checked out beside
this repo, which it is in CI.

What is read, and from where (paths under the content repo):

  animations   skill_woodcutting/configs/axes: every struct an axe's woodcutting_struct names,
               and its skill_anim (woodcut.rs2 plays it). Every obj's mining_animation
               (mining.rs2 plays it). Every anim() in skill_fishing/scripts/fishing_spots.
               cooking.rs2's `$anim =` choices and sinew.rs2's anim(). Resolved via pack/seq.pack.
  logs         trees.dbrow's product column, as woodcut.rs2:129 words it:
               "You get some <lowercase(oc_name($product))>."
  ores         mine.dbrow's ore_name column, as mining.rs2:156 words it:
               "You manage to mine some <ore_name>."
  cooking      cooking_generic.dbrow's successmessage / burnmessage columns, exactly; the
               defaults cooking.rs2 builds when a row has none are prefixes in the plugin.
  trees        trees.dbrow rows with a fixed respawnrate, each tree's next_loc_stage stump.
  rocks        mine.dbrow rows with a rock_respawnrate, each rock's next_loc_stage_mining.
  spots        every npc whose category (or name) a fishing_spots script binds, minus the
               anti-macro whirlpools, labelled with what the script catches there.

    python3 tools/skilling/make_skilling.py [--check] [--content DIR]
"""
import argparse
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin/SkillingData.java')
DEFAULT_CONTENT = os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

# THE FISHING SPOT KINDS. Keyed by the category (or, for the two spots bound by name, the npc
# name) that skill_fishing/scripts/fishing_spots binds, labelled RuneLite's way - the fish the spot
# is known for - and given the raw fish whose icon RuneLite would draw. Every fish named here is
# checked against the script that catches it, so a label cannot claim a fish the spot never gives.
SPOT_KINDS = [
    # (key, label, icon obj, script that catches it, fish it must name)
    ('saltfish', 'Shrimps, Anchovies', 'raw_shrimp', 'saltfish.rs2', ['raw_shrimp', 'raw_anchovies']),
    ('freshfish', 'Trout, Salmon', 'raw_trout', 'freshfish.rs2', ['raw_trout', 'raw_salmon']),
    ('rarefish', 'Lobster, Swordfish, Tuna', 'raw_lobster', 'rarefish.rs2',
     ['raw_lobster', 'raw_swordfish', 'raw_tuna']),
    ('memberfish', 'Shark, Bass', 'raw_shark', 'memberfish.rs2', ['raw_shark', 'raw_bass']),
    ('cavefish', 'Frog spawn, Cave eel', 'raw_cave_eel', 'cavefish.rs2',
     ['giant_frogspawn', 'raw_cave_eel']),
    ('slimey_eel', 'Slimy eel', 'mort_slimey_eel', 'slimeyeel.rs2', ['mort_slimey_eel']),
    ('0_45_152_lavafish', 'Lava eel', 'raw_lava_eel', 'lavafish.rs2', ['raw_lava_eel']),
    ('barbfish', 'Sturgeon, Salmon, Trout', 'leaping_trout', '../../configs/barbarian_fishing.struct',
     ['leaping_sturgeon', 'leaping_salmon', 'leaping_trout']),
    ('wildyfish', 'Sea turtle, Manta ray', 'raw_seaturtle', 'wildyfish.rs2',
     ['raw_seaturtle', 'raw_mantaray']),
    ('karambwan', 'Karambwan', 'tbwt_raw_karambwan', '../../../quests/quest_tbwt/scripts/quest_tbwt.rs2',
     ['tbwt_raw_karambwan']),
]

# Spots the scripts bind by NAME rather than by category, and which kind they are.
SPOT_BY_NAME = {
    '0_45_152_lavafish': '0_45_152_lavafish',   # lavafish.rs2:2
    'barbarian_fishing_spot': 'barbfish',       # barbarian.rs2:16
}

# Cooking lines that are not in cooking_generic.dbrow, each with the file that sends it. Checked:
# the generator fails if the line is no longer in that file, rather than carrying a dead string.
COOKED_EXTRAS = [
    ('You cook the karambwan through. It is safe.', 'skill_cooking/scripts/cooking.rs2'),
    ('You dry a piece of meat and extract the sinew.', 'skill_cooking/scripts/sinew.rs2'),
    ('Eventually the chompy is cooked.', 'quests/quest_chompybird/scripts/raw_chompy.rs2'),
    ('You remove the bread from the oven.', 'tutorial/scripts/skills/tut_cooking.rs2'),
    ('The shrimps are now nicely cooked.', 'tutorial/scripts/skills/tut_cooking.rs2'),
    ('The meat is now nicely cooked.', 'tutorial/scripts/skills/tut_cooking.rs2'),
]


def fail(why):
    raise SystemExit('make_skilling: ' + why)


def pack(content, kind):
    """name -> id out of pack/<kind>.pack ("id=name" lines)."""
    out = {}
    for line in open(os.path.join(content, 'pack', kind + '.pack'), encoding='utf-8'):
        line = line.strip()
        if '=' in line:
            num, name = line.split('=', 1)
            if num.isdigit():
                out[name] = int(num)
    return out


def files(content, ext, under='scripts'):
    base = os.path.join(content, under)
    for root, _dirs, names in os.walk(base):
        for name in sorted(names):
            if name.endswith(ext):
                yield os.path.join(root, name)


def configs(content, ext):
    """name -> [(key, value)] for every [section] in every *.ext under scripts.

    THE CONTENT'S OWN FILES WIN OVER _unpack. The unpacked 377 configs are the base the build
    starts from; a config written again outside _unpack is the one that ships.
    """
    out = {}
    paths = sorted(files(content, ext), key=lambda p: ('_unpack' not in p, p))
    for path in paths:
        current = None
        for raw in open(path, encoding='utf-8', errors='replace'):
            line = raw.strip()
            if not line or line.startswith('//'):
                continue
            if line.startswith('[') and line.endswith(']'):
                current = line[1:-1]
                out[current] = []
                continue
            if current is not None and '=' in line:
                key, value = line.split('=', 1)
                out[current].append((key, value))
    return out


def param(entries, name):
    for key, value in entries or []:
        if key == 'param' and value.startswith(name + ','):
            return value[len(name) + 1:]
    return None


def field(entries, name):
    for key, value in entries or []:
        if key == name:
            return value
    return None


def dbrows(path):
    """[(row, {column: [value, ...]})] in file order."""
    rows = []
    current = None
    for raw in open(path, encoding='utf-8'):
        line = raw.strip()
        if not line or line.startswith('//'):
            continue
        if line.startswith('[') and line.endswith(']'):
            current = (line[1:-1], {})
            rows.append(current)
        elif current is not None and line.startswith('data='):
            col, _, value = line[5:].partition(',')
            current[1].setdefault(col, []).append(value)
    return rows


def seq_ids(seqs, names, what):
    out = []
    for name in sorted(set(names)):
        if name not in seqs:
            fail('%s animation %s is not in pack/seq.pack' % (what, name))
        out.append((seqs[name], name))
    if not out:
        fail('found no %s animations' % what)
    return sorted(out)


def read(content):
    scripts = os.path.join(content, 'scripts')
    seqs = pack(content, 'seq')
    locs = pack(content, 'loc')
    npcs = pack(content, 'npc')
    objs = pack(content, 'obj')
    obj_cfg = configs(content, '.obj')
    loc_cfg = configs(content, '.loc')
    npc_cfg = configs(content, '.npc')
    struct_cfg = configs(content, '.struct')
    data = {}

    # ---- animations
    wc_structs = set()
    mining = []
    for name, entries in obj_cfg.items():
        s = param(entries, 'woodcutting_struct')
        if s:
            wc_structs.add(s)
        m = param(entries, 'mining_animation')
        if m and m != 'null':
            mining.append(m)
    wc = []
    for s in wc_structs:
        anim = param(struct_cfg.get(s), 'skill_anim')
        if not anim:
            fail('woodcutting struct %s has no skill_anim' % s)
        wc.append(anim)
    fishing = []
    for path in files(content, '.rs2', 'scripts/skill_fishing/scripts/fishing_spots'):
        fishing += [a for a in re.findall(r'\banim\((\w+),', open(path, encoding='utf-8').read())
                    if a != 'null']
    cooking = re.findall(r'\$anim = (\w+);',
                         open(os.path.join(scripts, 'skill_cooking/scripts/cooking.rs2'),
                              encoding='utf-8').read())
    cooking += [a for a in re.findall(r'\banim\((\w+),', open(
        os.path.join(scripts, 'skill_cooking/scripts/sinew.rs2'), encoding='utf-8').read())
        if a != 'null']
    data['WOODCUTTING_ANIMS'] = seq_ids(seqs, wc, 'woodcutting')
    data['MINING_ANIMS'] = seq_ids(seqs, mining, 'mining')
    data['FISHING_ANIMS'] = seq_ids(seqs, fishing, 'fishing')
    data['COOKING_ANIMS'] = seq_ids(seqs, cooking, 'cooking')

    # ---- woodcutting: the lines and the trees
    trees = dbrows(os.path.join(scripts, 'skill_woodcutting/configs/trees.dbrow'))
    logs = set()
    tree_rows = []
    for row, cols in trees:
        for product in cols.get('product', []):
            name = field(obj_cfg.get(product), 'name')
            if not name:
                fail('tree product %s has no name' % product)
            logs.add('You get some %s.' % name.lower())
        respawn = int((cols.get('respawnrate') or ['0'])[0])
        if respawn <= 0:
            # A normal tree's respawnrate is 0, which woodcut.rs2 turns into add(120, random(80)):
            # a time nobody outside the server can know, so it gets no timer.
            continue
        for tree in cols.get('tree', []):
            stump = param(loc_cfg.get(tree), 'next_loc_stage')
            if not stump or tree not in locs or stump not in locs:
                continue
            tree_rows.append((locs[tree], locs[stump], respawn, tree, stump))
    data['LOGS_MESSAGES'] = sorted(logs)
    data['TREES'] = sorted(set(tree_rows))

    # ---- mining: the lines, the rocks and the essence
    mine = dbrows(os.path.join(scripts, 'skill_mining/configs/mine.dbrow'))
    ores = set()
    rock_rows = []
    essence = set()
    for row, cols in mine:
        for ore in cols.get('ore_name', []):
            ores.add('You manage to mine some %s.' % ore)
        if row == 'rune_essence_table':
            for out in cols.get('rock_output', []):
                essence.add(out)
        respawn = int((cols.get('rock_respawnrate') or ['0'])[0])
        if respawn <= 0:
            continue
        for rock in cols.get('rock', []):
            empty = param(loc_cfg.get(rock), 'next_loc_stage_mining')
            if not empty or rock not in locs or empty not in locs:
                continue
            rock_rows.append((locs[rock], locs[empty], respawn, rock, empty))
    # mining.rs2's get_ore_essence: members at 30 Mining get blankrune_high instead.
    mining_rs2 = open(os.path.join(scripts, 'skill_mining/scripts/mining.rs2'), encoding='utf-8').read()
    if 'inv_add(inv, blankrune_high, 1);' not in mining_rs2:
        fail('mining.rs2 no longer gives blankrune_high from essence')
    essence.add('blankrune_high')
    data['ORE_MESSAGES'] = sorted(ores)
    data['ROCKS'] = sorted(set(rock_rows))
    data['ESSENCE'] = sorted((objs[e], e) for e in essence)

    # ---- cooking
    cook = dbrows(os.path.join(scripts, 'skill_cooking/configs/cooking_source/cooking_generic.dbrow'))
    cooked = set()
    burnt = set()
    for row, cols in cook:
        for m in cols.get('successmessage', []):
            if m != '0':
                cooked.add(m)
        for m in cols.get('burnmessage', []):
            if m != '0':
                burnt.add(m)
    for message, where in COOKED_EXTRAS:
        if message not in open(os.path.join(scripts, where), encoding='utf-8').read():
            fail('"%s" is no longer in %s' % (message, where))
        cooked.add(message)
    data['COOKED_MESSAGES'] = sorted(cooked)
    data['BURNT_MESSAGES'] = sorted(burnt)

    # ---- fishing spots
    spot_dir = os.path.join(scripts, 'skill_fishing/scripts/fishing_spots')
    kinds = {}
    for index, (key, label, icon, script, fish) in enumerate(SPOT_KINDS):
        text = open(os.path.normpath(os.path.join(spot_dir, script)), encoding='utf-8').read()
        for f in fish:
            if f not in text:
                fail('%s does not catch %s, but the %s label says it does' % (script, f, key))
        if icon not in objs:
            fail('icon %s is not in pack/obj.pack' % icon)
        kinds[key] = index
    bound = set()
    for path in files(content, '.rs2', 'scripts/skill_fishing/scripts/fishing_spots'):
        for name in re.findall(r'^\[opnpc\d,(_?\w+)\]', open(path, encoding='utf-8').read(), re.M):
            bound.add(name)
    spots = []
    for name, entries in npc_cfg.items():
        if name.startswith('macro_') or name not in npcs:
            # The anti-macro whirlpools answer the same handlers - that is how a player loses a
            # rod to one - and marking one as a fishing spot would invite exactly that click.
            continue
        kind = None
        cat = field(entries, 'category')
        if cat and ('_' + cat) in bound and cat in kinds:
            kind = cat
        elif name in SPOT_BY_NAME and name in bound:
            kind = SPOT_BY_NAME[name]
        if kind is not None:
            spots.append((npcs[name], kinds[kind], name))
    for key in kinds:
        if not any(s[1] == kinds[key] for s in spots):
            fail('no npc is a %s fishing spot' % key)
    data['SPOTS'] = sorted(spots)
    data['SPOT_KINDS'] = [(label, objs[icon], key) for key, label, icon, _s, _f in SPOT_KINDS]
    return data


def jstr(s):
    return '"' + s.replace('\\', '\\\\').replace('"', '\\"') + '"'


def render(d):
    L = []
    a = L.append
    a('package jagex2.client.plugin.builtin;')
    a('')
    a('/**')
    a(' * The ids and chat lines the Woodcutting, Fishing, Mining and Cooking plugins recognise.')
    a(' *')
    a(' * GENERATED by tools/skilling/make_skilling.py from DeathPlateau-Content - do not hand-edit;')
    a(' * regenerate instead. SkillingTest runs the generator again with --check when the content is')
    a(' * beside this repo, so a tree, rock, spot or line added there and not here is a failing test.')
    a(' *')
    a(' * EVERY NUMBER HERE IS A PACKED ID FROM THIS CONTENT, not an Old School one: seq ids from')
    a(' * pack/seq.pack, loc ids from pack/loc.pack, npc ids from pack/npc.pack, obj ids from')
    a(' * pack/obj.pack. The generator says which script or config each list comes from.')
    a(' */')
    a('final class SkillingData {')
    a('')
    a('\tprivate SkillingData() {')
    a('\t}')

    def ints(name, rows, doc):
        a('')
        a('\t/** %s */' % doc)
        a('\tstatic final int[] %s = {' % name)
        for num, label in rows:
            a('\t\t%d, // %s' % (num, label))
        a('\t};')

    def strings(name, rows, doc):
        a('')
        a('\t/** %s */' % doc)
        a('\tstatic final String[] %s = {' % name)
        for s in rows:
            a('\t\t%s,' % jstr(s))
        a('\t};')

    def table(prefix, rows, doc):
        a('')
        a('\t/** %s */' % doc)
        a('\tstatic final int[] %s_LIVE = {' % prefix)
        for live, _e, _r, ln, _en in rows:
            a('\t\t%d, // %s' % (live, ln))
        a('\t};')
        a('')
        a('\tstatic final int[] %s_DEPLETED = {' % prefix)
        for _l, empty, _r, ln, en in rows:
            a('\t\t%d, // %s -> %s' % (empty, ln, en))
        a('\t};')
        a('')
        a('\t/** Game ticks, before the server scales it by how many are online (see the plugin). */')
        a('\tstatic final int[] %s_RESPAWN_TICKS = {' % prefix)
        for _l, _e, ticks, ln, _en in rows:
            a('\t\t%d, // %s' % (ticks, ln))
        a('\t};')

    ints('WOODCUTTING_ANIMS', d['WOODCUTTING_ANIMS'],
         'Each axe\'s chop: the skill_anim of every struct an axe\'s woodcutting_struct names (woodcut.rs2:67).')
    ints('MINING_ANIMS', d['MINING_ANIMS'],
         'Each pickaxe\'s swing: every obj\'s mining_animation param (mining.rs2:62).')
    ints('FISHING_ANIMS', d['FISHING_ANIMS'],
         'Every anim() played under skill_fishing/scripts/fishing_spots.')
    ints('COOKING_ANIMS', d['COOKING_ANIMS'],
         'cooking.rs2\'s $anim choices - a range or oven, and a fire - and sinew.rs2\'s.')
    strings('LOGS_MESSAGES', d['LOGS_MESSAGES'],
            'woodcut.rs2:129, "You get some <lowercase(oc_name($product))>.", for every trees.dbrow product.')
    strings('ORE_MESSAGES', d['ORE_MESSAGES'],
            'mining.rs2:156, "You manage to mine some <ore_name>.", for every mine.dbrow ore_name.')
    strings('COOKED_MESSAGES', d['COOKED_MESSAGES'],
            'cooking_generic.dbrow\'s own successmessage lines, and the few sent from elsewhere.')
    strings('BURNT_MESSAGES', d['BURNT_MESSAGES'],
            'cooking_generic.dbrow\'s own burnmessage lines.')
    ints('ESSENCE', d['ESSENCE'],
         'What an essence rock gives (mine.dbrow rune_essence_table, mining.rs2 get_ore_essence) - with no chat line.')
    table('TREE', d['TREES'],
          'Trees with a fixed respawn (trees.dbrow respawnrate > 0) and the stump each becomes.')
    table('ROCK', d['ROCKS'],
          'Rocks (mine.dbrow) and the empty rock each becomes (next_loc_stage_mining).')
    a('')
    a('\t/** What each kind of fishing spot is called, RuneLite\'s way: the fish it is known for. */')
    a('\tstatic final String[] SPOT_KIND_NAMES = {')
    for label, _icon, key in d['SPOT_KINDS']:
        a('\t\t%s, // %s' % (jstr(label), key))
    a('\t};')
    a('')
    a('\t/** The raw fish whose icon marks each kind (pack/obj.pack). */')
    a('\tstatic final int[] SPOT_KIND_ICONS = {')
    for label, icon, key in d['SPOT_KINDS']:
        a('\t\t%d, // %s' % (icon, key))
    a('\t};')
    a('')
    a('\t/** Every fishing spot npc (pack/npc.pack), and SPOT_KIND alongside it. */')
    a('\tstatic final int[] SPOT_NPCS = {')
    for npc, _kind, name in d['SPOTS']:
        a('\t\t%d, // %s' % (npc, name))
    a('\t};')
    a('')
    a('\tstatic final int[] SPOT_KIND = {')
    for _npc, kind, name in d['SPOTS']:
        a('\t\t%d, // %s' % (kind, name))
    a('\t};')
    a('}')
    return '\n'.join(L) + '\n'


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--check', action='store_true', help='fail if the file is out of date')
    ap.add_argument('--content', default=os.environ.get('DP_CONTENT') or DEFAULT_CONTENT)
    args = ap.parse_args()
    if not os.path.isdir(os.path.join(args.content, 'scripts')):
        print('make_skilling: no content at %s' % args.content)
        return 2
    text = render(read(args.content))
    if args.check:
        try:
            with open(OUT, encoding='utf-8', newline='') as f:
                have = f.read().replace('\r\n', '\n')
        except OSError:
            have = ''
        if have != text:
            print('make_skilling: %s is out of date - rerun tools/skilling/make_skilling.py' % OUT)
            return 1
        print('make_skilling: %s matches the content' % os.path.basename(OUT))
        return 0
    with open(OUT, 'w', encoding='utf-8', newline='\n') as f:
        f.write(text)
    print('make_skilling: wrote %s' % OUT)
    return 0


if __name__ == '__main__':
    sys.exit(main())
