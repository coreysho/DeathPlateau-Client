#!/usr/bin/env python3
"""Builds the launcher's patch notes (news.txt on this repository's `news` branch) from the
website's news posts, so a patch note is written once, on the website, and the launcher follows.

    python3 tools/news/sync_news.py --web <DeathPlateau-Web checkout> --live <news page HTML> --out news.txt

Run every hour by .github/workflows/news-sync.yml, which commits the result to `news` when it
changed. Each entry is a post's own `title` and `summary`, newest first.

ONLY WHAT THE SITE IS SERVING. A post committed to the website is not out yet: it goes live when
the website is deployed, and that is also when it is announced on Discord. So a post is only taken
once the live news page carries it (every post there is an element with id="<slug>"). Until the
deploy, the launcher keeps saying what the site says. A page with no posts on it at all is not
read as "nothing is out" - it is a page that did not load properly, and the run stops without
writing anything.

WHAT IS LEFT OUT:
  - content/news/_pending/, which the site never reads either;
  - posts dated before SINCE. The launcher's notes start there, and the posts before it include
    work the owner asked to keep out of patch notes;
  - everything past the newest MAX_ENTRIES, the most the launcher reads (News.MAX_ENTRIES).

LENGTH IS THE LAUNCHER'S BUSINESS. It cuts a title past 80 characters and a text past 600 with an
ellipsis (News.cap), so a long post is shortened there rather than stopping every note here.

THE TEXT IS MADE PLAIN. The launcher draws text, not markdown, so **bold**, `code` and [links](..)
are reduced to their words, and a web address becomes "the website": a note cannot be clicked,
and this repository keeps hostnames out of what it commits.

Exit codes: 0 written (changed or not), 1 could not build the notes (nothing is written).
"""
import argparse
import os
import re
import sys

SINCE = '2026-12-08'
MAX_ENTRIES = 30

HEADER = [
    '# Death Plateau patch notes, shown in the launcher. Newest first.',
    '# Each entry: a line "YYYY-MM-DD | Title", then its text on the lines below, then a blank line.',
    '# Lines starting with # are comments and are not shown.',
    "# The titles and text are the website posts' titles and summaries.",
    '# Written by tools/news/sync_news.py on dev-logging: change a post on the website, not this file.',
]

DATE = re.compile(r'^(\d{4})-(\d{2})-(\d{2})-')
ADDRESS = re.compile(r'(?:https?://)?(?:[a-z0-9-]+\.)+(?:com|net|org|io|gg|co|uk)(?:/[^\s,;)]*[^\s,;).:!?])?', re.I)


class NotesError(Exception):
    pass


def unquote(value, where):
    """One YAML scalar on one line: plain, 'single' or "double" quoted."""
    if value[:1] == "'":
        if len(value) < 2 or value[-1] != "'":
            raise NotesError(f'{where}: unterminated single-quoted value')
        return value[1:-1].replace("''", "'")
    if value[:1] == '"':
        if len(value) < 2 or value[-1] != '"':
            raise NotesError(f'{where}: unterminated double-quoted value')
        inner = value[1:-1]
        return re.sub(r'\\(.)', lambda m: {'n': ' ', 't': ' '}.get(m.group(1), m.group(1)), inner)
    return value


def front_matter(text, where):
    """The top-level string fields of a post's front matter.

    Not a YAML library, because the runner's Python is not promised one. It reads what the posts
    are written with - `key: value`, quoted or not, a value that carries on over indented lines,
    and `|` or `>` blocks - and refuses anything else rather than guess."""
    lines = text.replace('\r\n', '\n').split('\n')
    if not lines or lines[0].strip() != '---':
        raise NotesError(f'{where}: no front matter')
    try:
        end = lines.index('---', 1)
    except ValueError:
        raise NotesError(f'{where}: front matter is not closed')
    fields = {}
    i = 1
    while i < end:
        line = lines[i]
        m = re.match(r'^([A-Za-z0-9_]+):(.*)$', line)
        if not m:
            i += 1
            continue
        key, rest = m.group(1), m.group(2).strip()
        body = []
        j = i + 1
        while j < end and (lines[j].startswith((' ', '\t')) or lines[j].strip() == ''):
            body.append(lines[j])
            j += 1
        if rest[:1] in ('|', '>'):
            value = ' '.join(b.strip() for b in body if b.strip())
        else:
            value = ' '.join([rest] + [b.strip() for b in body if b.strip()]).strip()
            value = unquote(value, f'{where} {key}')
        fields[key] = value
        i = j
    return fields


def plain(text):
    text = re.sub(r'\[([^\]]*)\]\([^)]*\)', r'\1', text)
    text = text.replace('**', '').replace('__', '').replace('`', '')
    text = ADDRESS.sub('the website', text)
    return re.sub(r'\s+', ' ', text).strip()


def posts(web):
    folder = os.path.join(web, 'content', 'news')
    if not os.path.isdir(folder):
        raise NotesError(f'{folder}: no news folder - is this a checkout of DeathPlateau-Web?')
    out = []
    for name in sorted(os.listdir(folder)):
        path = os.path.join(folder, name)
        if not name.endswith('.md') or not os.path.isfile(path):
            continue
        m = DATE.match(name)
        if not m:
            raise NotesError(f'{name}: a post is named YYYY-MM-DD-slug.md')
        with open(path, encoding='utf-8') as f:
            fields = front_matter(f.read(), name)
        slug = name[:-3]
        title = plain(fields.get('title', ''))
        summary = plain(fields.get('summary', ''))
        out.append({'slug': slug, 'date': slug[:10], 'news': fields.get('category') == 'news',
                    'title': title, 'summary': summary})
    return out


def live_slugs(html):
    return set(re.findall(r'\bid="(\d{4}-\d{2}-\d{2}-[^"]+)"', html))


def build(web, html, since=SINCE, limit=MAX_ENTRIES):
    """The notes file's text, and the posts held back because the site is not serving them yet."""
    live = live_slugs(html)
    if not live:
        raise NotesError('the live news page has no posts on it - not loaded properly, so nothing is written')
    chosen, waiting = [], []
    for p in posts(web):
        if p['date'] < since:
            continue
        if not p['title'] or not p['summary']:
            raise NotesError(f"{p['slug']}.md: has no title or no summary")
        (chosen if p['slug'] in live else waiting).append(p)
    chosen.sort(key=lambda p: (p['date'], p['news'], p['slug']), reverse=True)
    chosen = chosen[:limit]
    lines = list(HEADER) + ['']
    for p in chosen:
        lines += [f"{p['date']} | {p['title']}", p['summary'], '']
    return '\n'.join(lines), chosen, sorted(p['slug'] for p in waiting)


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    ap.add_argument('--web', required=True, help='a checkout of DeathPlateau-Web')
    ap.add_argument('--live', required=True, help="the live site's news page, saved as HTML")
    ap.add_argument('--out', required=True, help='news.txt to write')
    a = ap.parse_args(argv)
    try:
        with open(a.live, encoding='utf-8', errors='replace') as f:
            html = f.read()
        text, chosen, waiting = build(a.web, html)
    except (NotesError, OSError) as e:
        print(f'sync_news: {e}', file=sys.stderr)
        return 1
    old = None
    if os.path.exists(a.out):
        with open(a.out, encoding='utf-8') as f:
            old = f.read()
    if old != text:
        with open(a.out, 'w', encoding='utf-8', newline='\n') as f:
            f.write(text)
    print(f'sync_news: {len(chosen)} notes, {"changed" if old != text else "unchanged"}')
    for slug in waiting:
        print(f'  not on the site yet, held back: {slug}')
    return 0


if __name__ == '__main__':
    sys.exit(main())
