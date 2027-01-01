"""What every skill's extractor shares: reading the content, and the shape of an action.

Each module under tools/skillcalc/skills/ is one skill. It has:

    SKILL   = 'woodcutting'            the stat, as the content spells it in stat_advance()
    COVERS  = ['skill_woodcutting/scripts/woodcut.rs2', ...]
              every script (path under scripts/, fnmatch globs allowed) whose experience the
              table accounts for
    SKIPS   = {'quests/*': 'a quest reward is paid once, not trained', ...}
              every OTHER script that pays this skill experience, and why it is not a row
    def extract(ctx): -> [Action, ...]           and optionally
    def bonuses(ctx): -> [Bonus, ...]            options of the skill's own, beside the outfit

THE COVERAGE CHECK IS THE POINT OF COVERS AND SKIPS. Every .rs2 that awards the skill - a
stat_advance(<skill>, ...) or a ~<skill>_xp(...) - has to be named in one or the other, or the
generator stops. A new way to train a skill added to the content and not here is then a failing
build, not a calculator that quietly leaves it out.

THE XP IS IN TENTHS, as the content writes it: stat_advance(woodcutting, 250) is 25 xp, and so is
productexp=250 in trees.dbrow. Nothing here divides; the client shows tenths as "25" or "25.5".
"""
import fnmatch
import os
import re


class Fail(SystemExit):
    pass


def fail(why):
    raise Fail('make_skillcalc: ' + why)


class Action(object):
    """One row of the calculator: something done once for `xp` tenths, from `level`.

    name    what the player sees - usually the item made or the thing done
    icon    an obj debugname whose picture the row shows, or None
    source  where the numbers came from, for the generated file's comment (a dbrow, a file:line)
    tags    bonus keys this row is NOT eligible for (an outfit that does not cover it)
    """

    __slots__ = ('name', 'level', 'xp', 'icon', 'source', 'excluded')

    def __init__(self, name, level, xp, icon=None, source='', excluded=()):
        if not isinstance(level, int) or not isinstance(xp, int):
            fail('%s: level and xp must be ints, got %r and %r' % (name, level, xp))
        if level < 1:
            level = 1
        if xp <= 0:
            fail('%s pays no experience (%r) - leave it out instead' % (name, xp))
        self.name = name
        self.level = level
        self.xp = xp
        self.icon = icon
        self.source = source
        self.excluded = tuple(excluded)

    def key(self):
        return (self.level, self.name.lower(), self.xp)


class Bonus(object):
    """A tick box: the xp of every eligible row times num/den, rounded down the way the content
    rounds it. `group` makes boxes exclusive: ticking one unticks the rest of its group (RuneLite's
    canBeStackedWith); None stacks with everything."""

    __slots__ = ('key', 'name', 'num', 'den', 'group', 'source')

    def __init__(self, key, name, num, den, group=None, source=''):
        self.key = key
        self.name = name
        self.num = num
        self.den = den
        self.group = group
        self.source = source


class Ctx(object):
    """The content, read once and shared by every extractor."""

    def __init__(self, content):
        self.content = content
        self.scripts = os.path.normpath(os.path.join(content, 'scripts'))
        self._packs = {}
        self._configs = {}
        self._texts = {}
        self._dbrows = None
        self._rs2 = None
        self._walk = None
        self._placements = None
        self._constants = None

    # ---------------------------------------------------------------- files

    def path(self, rel):
        return os.path.join(self.scripts, rel)

    def text(self, rel):
        """A file under scripts/, whole. Fails if it is gone."""
        if rel not in self._texts:
            p = self.path(rel)
            if not os.path.isfile(p):
                fail('scripts/%s is gone' % rel)
            with open(p, encoding='utf-8', errors='replace') as f:
                self._texts[rel] = f.read()
        return self._texts[rel]

    def require(self, rel, snippet, why=''):
        """Stops unless `snippet` is still in the file: what an extractor assumes about a script,
        checked rather than trusted."""
        if snippet not in self.text(rel):
            fail('scripts/%s no longer says %r%s' % (rel, snippet, (' (' + why + ')') if why else ''))

    def section(self, rel, header):
        """The body of one [trigger,name] block of a script, up to the next block."""
        text = self.text(rel)
        start = text.find(header)
        if start < 0:
            fail('no %s in scripts/%s' % (header, rel))
        nxt = re.search(r'^\[', text[start + len(header):], re.M)
        return text[start:start + len(header) + nxt.start()] if nxt else text[start:]

    def files(self, ext, under=''):
        """Every *ext under scripts/ (or scripts/<under>), in a fixed order. The tree is walked
        once: every extractor asks, and a walk of scripts/ is thousands of directories."""
        if self._walk is None:
            self._walk = []
            for root, dirs, names in os.walk(self.scripts):
                dirs.sort()
                for name in sorted(names):
                    self._walk.append(os.path.join(root, name))
        base = os.path.join(os.path.normpath(os.path.join(self.scripts, under)), '')
        for path in self._walk:
            if path.endswith(ext) and path.startswith(base):
                yield path

    def rel(self, path):
        return os.path.relpath(path, self.scripts).replace(os.sep, '/')

    # ---------------------------------------------------------------- packs and configs

    def pack(self, kind):
        """{name: id} out of pack/<kind>.pack."""
        if kind not in self._packs:
            out = {}
            with open(os.path.join(self.content, 'pack', kind + '.pack'), encoding='utf-8') as f:
                for line in f:
                    line = line.strip()
                    if '=' in line:
                        num, name = line.split('=', 1)
                        if num.isdigit():
                            out[name] = int(num)
            self._packs[kind] = out
        return self._packs[kind]

    def configs(self, ext):
        """{name: [(key, value), ...]} for every [section] of every *.ext under scripts/.

        THE CONTENT'S OWN FILES WIN OVER _unpack: the unpacked 377 configs are what the build
        starts from, and a config written again outside _unpack is the one that ships.
        """
        if ext not in self._configs:
            out = {}
            paths = sorted(self.files(ext), key=lambda p: ('_unpack' not in p, p))
            for path in paths:
                current = None
                with open(path, encoding='utf-8', errors='replace') as f:
                    for raw in f:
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
            self._configs[ext] = out
        return self._configs[ext]

    @staticmethod
    def field(entries, name):
        for key, value in entries or []:
            if key == name:
                return value
        return None

    @staticmethod
    def param(entries, name):
        for key, value in entries or []:
            if key == 'param' and value.startswith(name + ','):
                return value[len(name) + 1:]
        return None

    def obj(self, name):
        entries = self.configs('.obj').get(name)
        if entries is None:
            fail('obj %s has no config' % name)
        return entries

    def obj_name(self, name):
        """What the game calls an obj: its name=, or its certificate's original's."""
        entries = self.obj(name)
        n = self.field(entries, 'name')
        if n is None:
            link = self.field(entries, 'certlink')
            if link:
                return self.obj_name(link)
            fail('obj %s has no name' % name)
        return n

    def obj_param(self, name, param):
        return self.param(self.obj(name), param)

    def struct(self, name):
        entries = self.configs('.struct').get(name)
        if entries is None:
            fail('struct %s is not configured' % name)
        return entries

    def enum(self, name):
        """[(key, value), ...] of an enum's val= lines, in order."""
        entries = self.configs('.enum').get(name)
        if entries is None:
            fail('enum %s is not configured' % name)
        out = []
        for key, value in entries:
            if key == 'val':
                k, _, v = value.partition(',')
                out.append((k, v))
        return out

    def constant(self, name):
        """^name's value, from every *.constant (content's own over _unpack), less any trailing
        // comment. Read once: an extractor asks for dozens, and there are hundreds of files."""
        if self._constants is None:
            table = {}
            for path in sorted(self.files('.constant'), key=lambda p: ('_unpack' not in p, p)):
                with open(path, encoding='utf-8', errors='replace') as f:
                    for line in f:
                        m = re.match(r'^\^(\w+)\s*=\s*(.*?)\s*(?://.*)?$', line)
                        if m:
                            table[m.group(1)] = m.group(2)
            self._constants = table
        if name not in self._constants:
            fail('no ^%s in any .constant' % name)
        return self._constants[name]

    def int_constant(self, name):
        return int(self.constant(name))

    # ---------------------------------------------------------------- dbtables

    def dbrows(self, table=None, rel=None):
        """[(row, {column: [value, ...]}, rel)] in file order - every row of `table`, or every row
        of one file. A column given more than once (a LIST) keeps every value, in order."""
        if self._dbrows is None:
            rows = []
            for path in self.files('.dbrow'):
                r = self.rel(path)
                current = None
                with open(path, encoding='utf-8', errors='replace') as f:
                    for raw in f:
                        line = raw.strip()
                        if not line or line.startswith('//'):
                            continue
                        if line.startswith('[') and line.endswith(']'):
                            current = [line[1:-1], {}, r, None]
                            rows.append(current)
                        elif current is not None and line.startswith('table='):
                            current[3] = line[6:].strip()
                        elif current is not None and line.startswith('data='):
                            col, _, value = line[5:].partition(',')
                            current[1].setdefault(col, []).append(value)
            self._dbrows = rows
        out = []
        for row, cols, r, t in self._dbrows:
            if (table is None or t == table) and (rel is None or r == rel):
                out.append((row, cols, r))
        if not out:
            fail('no dbrows for %s' % (table or rel))
        return out

    @staticmethod
    def col(cols, name, default=None):
        """A column's single value, or default."""
        values = cols.get(name)
        if not values:
            return default
        return values[0]

    # ---------------------------------------------------------------- the map

    def loc_placements(self):
        """{loc id: how many times a map places it}, out of the ==== LOC ==== sections of
        maps/*.jm2. Read once: three skills ask, and the maps are the biggest thing read."""
        if self._placements is None:
            counts = {}
            maps = os.path.join(self.content, 'maps')
            row = re.compile(rb'^\d+ \d+ \d+: (\d+)', re.M)
            for name in sorted(os.listdir(maps)):
                if not name.endswith('.jm2'):
                    continue
                with open(os.path.join(maps, name), 'rb') as f:
                    data = f.read()
                start = data.find(b'==== LOC ====')
                if start < 0:
                    continue
                end = data.find(b'====', start + 13)
                for x in row.findall(data, start, end if end >= 0 else len(data)):
                    counts[int(x)] = counts.get(int(x), 0) + 1
            if not counts:
                fail('found no placed locs under %s' % maps)
            self._placements = counts
        return self._placements

    # ---------------------------------------------------------------- who pays experience

    def xp_sites(self, skill):
        """Every .rs2 under scripts/ that pays `skill` experience, as a path under scripts/."""
        if self._rs2 is None:
            self._rs2 = []
            for path in self.files('.rs2'):
                rel = self.rel(path)
                text = self.text(rel)
                if 'stat_advance(' in text or '_xp(' in text:
                    # comments out, once: a commented-out award pays nothing
                    code = '\n'.join(l.split('//', 1)[0] for l in text.split('\n'))
                    self._rs2.append((rel, code))
        pat = re.compile(r'stat_advance\(\s*%s\s*,|~%s_xp\(' % (re.escape(skill), re.escape(skill)))
        return [rel for rel, code in self._rs2 if pat.search(code)]


def birdhouses(ctx, skill):
    """Fossil Island's bird houses: birdhouses.dbrow has what making one ('craft') and emptying one ('hunter') asks and pays."""
    out = []
    for row, cols, src in ctx.dbrows('birdhouses'):
        level, xp = ctx.col(cols, skill).split(',')
        house = ctx.col(cols, 'house')
        out.append(Action(ctx.obj_name(house), int(level), int(xp), house, '%s %s' % (src, row)))
    if not out:
        fail('no row of birdhouses')
    return out


def shoals(ctx, rel, skill):
    """Drift net fishing pays each skill by its level, in straight lines between the levels the script names: a row at each."""
    body = ctx.section(rel, '[proc,drift_net_%s_xp]' % skill)
    at = dict((int(l), int(x)) for l, x in re.findall(r'drift_net_between\([^,]+(?:, \d+\))?, (\d+), (\d+), \d+, \d+\)', body))
    m = re.search(r'if \(\$level >= (\d+)\) return\((\d+)\);', body)
    if m:
        at[int(m.group(1))] = int(m.group(2))
    if len(at) != 6 or ctx.int_constant('drift_net_%s' % skill) != min(at):
        fail('scripts/%s: drift_net_%s_xp reads as %r' % (rel, skill, at))
    return [Action('Drift net shoal (level %d)' % l, l, x, 'drift_net', '%s drift_net_%s_xp' % (rel, skill)) for l, x in sorted(at.items())]


def covered(rel, globs):
    return any(fnmatch.fnmatch(rel, g) for g in globs)


def placed_locs(ctx):
    """The loc debugnames the map places somewhere (pack/loc.pack names for Ctx.loc_placements).
    A loc a script only ever loc_change()s into is not in here; ask about the loc the map starts
    with."""
    counts = ctx.loc_placements()
    return set(n for n, i in ctx.pack('loc').items() if i in counts)
