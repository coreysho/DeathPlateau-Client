#!/usr/bin/env python3
"""Generates SkillCalculatorData.java - every action the Skill calculator lists, from the content.

WHY NOT RUNELITE'S TABLES. RuneLite's calculator is a set of enums of Old School actions with Old
School numbers. This game is the 2004-era game with ported Old School content on top, and the
two do not agree everywhere: what exists, the level it needs and the experience it pays are all
the content's. A row copied from RuneLite would be a promise the game does not keep.

ONE MODULE PER SKILL, in tools/skillcalc/skills/. Each reads the dbtables, configs and scripts
its skill is built from, checks the script still reads them the way it assumes (common.Ctx
.require), and returns the rows. common.py says what a module looks like.

EVERY SCRIPT THAT PAYS THE SKILL IS ACCOUNTED FOR. A module names the scripts its rows come from
(COVERS) and every other script that pays its skill experience, with the reason it is not a row
(SKIPS). One that is in neither stops the generator: a new way to train a skill is a failing
build here, not a calculator that silently leaves it out.

THE OPTIONS ARE THE CONTENT'S TOO. The skilling outfits' bonus is read out of
skilling_outfits/scripts/outfit_xp.rs2 - which skill's ~<skill>_xp asks ~outfit_xp_bonus, what
the outfit is called and how much it adds - and the experience rates out of
gamemodes/configs/gamemode.constant. The server never tells the client which rate an account
plays at, so the calculator offers the rates and the player picks theirs.

    python3 tools/skillcalc/make_skillcalc.py [--check] [--summary] [--content DIR]
"""
import argparse
import importlib
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(ROOT, 'src/main/java/jagex2/client/plugin/builtin/SkillCalculatorData.java')
DEFAULT_CONTENT = os.path.join(os.path.dirname(ROOT), 'DeathPlateau-Content')

sys.path.insert(0, HERE)
sys.path.insert(0, os.path.join(HERE, 'skills'))
import common  # noqa: E402
from common import Bonus, Ctx, covered, fail  # noqa: E402

# RuneLite's tab order (CalculatorType), less what this game does not have (Sailing) and less any
# skill with no module. A skill is listed here and has no module only while it is being written;
# the generator says which.
ORDER = ['mining', 'agility', 'smithing', 'herblore', 'fishing', 'thieving', 'cooking', 'prayer',
         'crafting', 'firemaking', 'magic', 'fletching', 'woodcutting', 'runecraft', 'farming',
         'construction', 'hunter']

OUTFITS = 'skilling_outfits/scripts/outfit_xp.rs2'


def modules():
    out = {}
    for name in ORDER:
        if os.path.isfile(os.path.join(HERE, 'skills', name + '.py')):
            out[name] = importlib.import_module(name)
    return out


def stat_ids(ctx):
    """{skill: stat index} - the engine's stat order, which the client's skill arrays share.
    gamemode.constant carries it for the XP lock (^xplock_<skill>), generated from the engine."""
    out = {}
    for skill in ORDER:
        out[skill] = ctx.int_constant('xplock_' + skill)
    return out


def outfit_bonuses(ctx):
    """{skill: Bonus} for every [proc,<skill>_xp] that adds ~outfit_xp_bonus.

    Most are in outfit_xp.rs2; Farming's is ~farming_xp in farming_actions.rs2, which was its
    chokepoint before the outfits came. So every script is searched, not one file.

    The bonus is in tenths of a percent and comes to the full-set figure, which is what RuneLite's
    tick box offers too: 4 + 8 + 6 + 2 is 20, and a full set is raised to 25 - 2.5%.

    The extra is written one of two ways. Most skills drop the fraction, xp * bonus / 1000. Agility
    rolls it, (xp * bonus + random(1000)) / 1000, because an obstacle pays so little that dropping
    it would lose much of the bonus; what that pays on average is still xp * bonus / 1000, so the
    ratio is the same.
    """
    text = ctx.text(OUTFITS)
    if not re.search(r'if \(\$bonus = 20\) \{\s*\$bonus = 25;', text):
        fail('%s no longer raises a full set to 25 (2.5%%)' % OUTFITS)
    full = 25
    names = dict(ctx.enum('outfit_name'))
    out = {}
    for path in ctx.files('.rs2'):
        rel = ctx.rel(path)
        body_text = ctx.text(rel)
        if '~outfit_xp_bonus' not in body_text:
            continue
        for m in re.finditer(r'^\[proc,(\w+)_xp\]\(int \$(\w+)\)\n(.*?)(?=^\[|\Z)', body_text, re.M | re.S):
            skill, var, body = m.group(1), m.group(2), m.group(3)
            if '~outfit_xp_bonus' not in body:
                continue
            extras = ('def_int $extra = calc(($%s * $bonus) / 1000);' % var,
                      'def_int $extra = calc(($%s * $bonus + random(1000)) / 1000);' % var)
            if not any(e in body for e in extras) or 'calc($%s + $extra)' % var not in body:
                fail('%s: ~%s_xp no longer adds xp * bonus / 1000' % (rel, skill))
            if skill in out:
                fail('two procs pay the %s outfit bonus' % skill)
            roll = re.search(r'~outfit_roll\(\^(outfit_\w+)', body)
            if roll:
                name = names.get(str(ctx.int_constant(roll.group(1))))
                if not name:
                    fail('outfit_name has no name for ^%s' % roll.group(1))
                name += ' outfit'
            else:
                # No roll, so no entry in outfit_name (the Farmer's outfit): each piece is
                # "<Outfit> <piece>", and what the pieces share is the outfit's name.
                piece = re.search(r'~outfit_xp_bonus\((\w+),', body).group(1)
                name = ' '.join(ctx.obj_name(piece).split(' ')[:-1]) + ' outfit'
            out[skill] = Bonus('outfit', name, 1000 + full, 1000, None, '%s ~%s_xp' % (rel, skill))
    if not out:
        fail('found no outfit bonus in %s' % OUTFITS)
    return out


def xp_rates(ctx):
    """[(rate, label)] in the order the chooser offers them."""
    rates = [(ctx.int_constant('xprate_realism'), 'Realism (1x)'),
             (ctx.int_constant('xprate_5x'), '5x'),
             (ctx.int_constant('xprate_10x'), '10x')]
    if ctx.int_constant('xprate_modes') != len(rates):
        fail('gamemode.constant offers %s rates, not %d' % (ctx.constant('xprate_modes'), len(rates)))
    return rates


def read(content):
    ctx = Ctx(content)
    mods = modules()
    stats = stat_ids(ctx)
    outfits = outfit_bonuses(ctx)
    skills = []
    for skill in ORDER:
        mod = mods.get(skill)
        if mod is None:
            continue
        if mod.SKILL != skill:
            fail('skills/%s.py says it is %s' % (skill, mod.SKILL))
        sites = ctx.xp_sites(skill)
        for rel in sites:
            if not covered(rel, mod.COVERS) and not covered(rel, list(mod.SKIPS)):
                fail('scripts/%s pays %s experience and skills/%s.py neither covers nor skips it'
                     % (rel, skill, skill))
        for pattern in mod.COVERS:
            if not any(covered(rel, [pattern]) for rel in sites) and '*' not in pattern:
                # A covered file that no longer pays the skill is a module reading the wrong place.
                fail('skills/%s.py covers scripts/%s, which no longer pays %s experience'
                     % (skill, pattern, skill))
        actions = sorted(mod.extract(ctx), key=lambda a: a.key())
        if not actions:
            fail('skills/%s.py found nothing' % skill)
        bonuses = []
        if skill in outfits:
            bonuses.append(outfits[skill])
        if hasattr(mod, 'bonuses'):
            bonuses += mod.bonuses(ctx)
        keys = [b.key for b in bonuses]
        if len(set(keys)) != len(keys):
            fail('skills/%s.py has two bonuses called the same' % skill)
        objs = ctx.pack('obj')
        for a in actions:
            if a.icon is not None and a.icon not in objs:
                fail('%s: icon %s is not in pack/obj.pack' % (a.name, a.icon))
            for k in a.excluded:
                if k not in keys:
                    fail('%s excludes a bonus %s has not got: %s' % (a.name, skill, k))
        skills.append((skill, stats[skill], actions, bonuses))
    return {'skills': skills, 'rates': xp_rates(ctx), 'objs': ctx.pack('obj')}


def jstr(s):
    return '"' + s.replace('\\', '\\\\').replace('"', '\\"') + '"'


def brace(items):
    items = list(items)
    return '{ %s }' % ', '.join(items) if items else '{}'


def render(d):
    L = []
    a = L.append
    objs = d['objs']
    a('package jagex2.client.plugin.builtin;')
    a('')
    a('/**')
    a(' * Every action the Skill calculator lists, with the level it needs and the experience it pays.')
    a(' *')
    a(' * GENERATED by tools/skillcalc/make_skillcalc.py from DeathPlateau-Content - do not hand-edit;')
    a(' * regenerate instead. SkillCalculatorTest runs the generator again with --check when the content')
    a(' * is beside this repo, so an action added or changed there and not here is a failing test.')
    a(' *')
    a(' * EXPERIENCE IS IN TENTHS, as the content writes it: 250 is 25 xp. Icons are obj ids from')
    a(' * pack/obj.pack, or -1. Skills are the engine\'s stat indices, which the client\'s arrays share.')
    a(' */')
    a('final class SkillCalculatorData {')
    a('')
    a('\tprivate SkillCalculatorData() {')
    a('\t}')
    a('')
    a('\t/** The calculators, in RuneLite\'s order: each one\'s stat index. */')
    a('\tstatic final int[] SKILLS = {')
    for skill, stat, _acts, _b in d['skills']:
        a('\t\t%d, // %s' % (stat, skill))
    a('\t};')
    a('')
    a('\t/** The experience rates an account can play at (gamemode.constant), and what to call each. */')
    a('\tstatic final int[] RATES = { %s };' % ', '.join(str(r) for r, _l in d['rates']))
    a('')
    a('\tstatic final String[] RATE_NAMES = { %s };' % ', '.join(jstr(l) for _r, l in d['rates']))
    a('')
    a('\t/** Each calculator\'s options: name, num / den on the xp, and an exclusive group or -1. */')
    a('\tstatic final String[][] BONUS_NAMES = {')
    for skill, _s, _acts, bonuses in d['skills']:
        a('\t\t%s, // %s' % (brace(jstr(b.name) for b in bonuses), skill))
    a('\t};')
    a('')
    a('\tstatic final int[][] BONUS_NUM = {')
    for skill, _s, _acts, bonuses in d['skills']:
        a('\t\t%s,' % brace(str(b.num) for b in bonuses))
    a('\t};')
    a('')
    a('\tstatic final int[][] BONUS_DEN = {')
    for skill, _s, _acts, bonuses in d['skills']:
        a('\t\t%s,' % brace(str(b.den) for b in bonuses))
    a('\t};')
    a('')
    a('\tstatic final int[][] BONUS_GROUP = {')
    for skill, _s, _acts, bonuses in d['skills']:
        groups = []
        for b in bonuses:
            if b.group is None:
                groups.append(-1)
            else:
                names = [x.group for x in bonuses if x.group is not None]
                groups.append(sorted(set(names)).index(b.group))
        a('\t\t%s,' % brace(str(g) for g in groups))
    a('\t};')

    def table(name, doc, fmt):
        a('')
        a('\t/** %s */' % doc)
        a('\tstatic final %s[][] %s = {' % ('String' if name == 'NAMES' else 'int', name))
        for skill, _s, acts, bonuses in d['skills']:
            a('\t\t{ // %s' % skill)
            for act in acts:
                a('\t\t\t%s' % fmt(act, bonuses))
            a('\t\t},')
        a('\t};')

    table('NAMES', 'What each action is called.', lambda x, b: jstr(x.name) + ',')
    table('LEVELS', 'The level each action needs.', lambda x, b: '%d, // %s' % (x.level, x.name))
    table('XP', 'The experience each action pays, in tenths, before any option.',
          lambda x, b: '%d, // %s - %s' % (x.xp, x.name, x.source))
    table('ICONS', 'Each action\'s picture: an obj id, or -1.',
          lambda x, b: '%d, // %s' % (objs[x.icon] if x.icon else -1, x.icon or '-'))

    def excluded(x, bonuses):
        mask = 0
        for i, b in enumerate(bonuses):
            if b.key in x.excluded:
                mask |= 1 << i
        return '%d,' % mask

    table('EXCLUDED', 'The options an action does not get, one bit per option.', excluded)
    a('}')
    return '\n'.join(L) + '\n'


def summary(d):
    for skill, stat, acts, bonuses in d['skills']:
        print('== %s (stat %d): %d actions; options: %s' % (
            skill, stat, len(acts), ', '.join('%s %d/%d' % (b.name, b.num, b.den) for b in bonuses) or '-'))
        for x in acts:
            xp = '%d.%d' % divmod(x.xp, 10) if x.xp % 10 else str(x.xp // 10)
            print('  %3d  %-8s %-40s %-28s %s%s' % (x.level, xp, x.name, x.icon or '-', x.source,
                                                    ('  [no ' + ','.join(x.excluded) + ']') if x.excluded else ''))
    missing = [s for s in ORDER if s not in [k for k, _s, _a, _b in d['skills']]]
    if missing:
        print('NO MODULE: ' + ', '.join(missing))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--check', action='store_true', help='fail if the file is out of date')
    ap.add_argument('--summary', action='store_true', help='print the tables instead of writing')
    ap.add_argument('--content', default=os.environ.get('DP_CONTENT') or DEFAULT_CONTENT)
    args = ap.parse_args()
    if not os.path.isdir(os.path.join(args.content, 'scripts')):
        print('make_skillcalc: no content at %s' % args.content)
        return 2
    try:
        data = read(args.content)
    except common.Fail as why:
        print(why)
        return 1
    if args.summary:
        summary(data)
        return 0
    text = render(data)
    if args.check:
        try:
            with open(OUT, encoding='utf-8', newline='') as f:
                have = f.read().replace('\r\n', '\n')
        except OSError:
            have = ''
        if have != text:
            print('make_skillcalc: %s is out of date - rerun tools/skillcalc/make_skillcalc.py' % OUT)
            return 1
        print('make_skillcalc: %s matches the content' % os.path.basename(OUT))
        return 0
    with open(OUT, 'w', encoding='utf-8', newline='\n') as f:
        f.write(text)
    print('make_skillcalc: wrote %s' % OUT)
    return 0


if __name__ == '__main__':
    sys.exit(main())
