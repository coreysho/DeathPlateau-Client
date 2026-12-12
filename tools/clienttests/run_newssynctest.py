#!/usr/bin/env python3
"""Checks tools/news/sync_news.py, which builds the launcher's patch notes from the website's posts.

WHAT IT PROVES. Only posts the live site is serving become notes, newest first, news before
updates on the same day, never more than the launcher reads and never one from before the notes
began or from _pending. The front matter is read the way the posts write it - quoted, unquoted,
carried over indented lines, and as `|` and `>` blocks - and a block under another key (the
`discord` notes) is never mistaken for a field. Markdown and web addresses do not reach the
launcher. A live page with no posts on it writes nothing. And what comes out is read by the
launcher's own News.parse, entry for entry.

Needs javac and java for that last part; skips (exit 2) without them.

    python3 tools/clienttests/run_newssynctest.py
"""
import importlib.util
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SYNC = os.path.join(ROOT, 'tools', 'news', 'sync_news.py')
LAUNCHER = os.path.join(ROOT, 'launcher', 'src', 'lostcity')

spec = importlib.util.spec_from_file_location('sync_news', SYNC)
sync = importlib.util.module_from_spec(spec)
spec.loader.exec_module(sync)

ok = bad = 0


def check(what, got, want):
    global ok, bad
    if got == want:
        ok += 1
        print(f'  ok   {what}')
    else:
        bad += 1
        print(f'  FAIL {what}\n       got:  {got!r}\n       want: {want!r}')


def post(web, name, body, sub=''):
    folder = os.path.join(web, 'content', 'news', sub)
    os.makedirs(folder, exist_ok=True)
    with open(os.path.join(folder, name), 'w', encoding='utf-8', newline='\n') as f:
        f.write(body)


def live(*slugs):
    return ''.join(f'<article class="post" id="{s}"><h2>x</h2></article>' for s in slugs)


PARSE = r'''
package lostcity;
import java.nio.file.*;
public class NewsSyncParse {
	public static void main(String[] a) throws Exception {
		String text = new String(Files.readAllBytes(Paths.get(a[0])), "UTF-8");
		for (News.Entry e : News.parse(text)) {
			System.out.println(e.date + "\t" + e.title + "\t" + e.body);
		}
	}
}
'''


def launcher_parse(path, work):
    """What the launcher reads out of `path`: (date, title, body) for each entry."""
    out = subprocess.run(['java', '-cp', work, 'lostcity.NewsSyncParse', path], capture_output=True, text=True)
    if out.returncode != 0:
        return ('java failed', out.stderr.strip())
    return [tuple(line.split('\t')) for line in out.stdout.splitlines() if line]


def main():
    if not shutil.which('javac') or not shutil.which('java'):
        print('run_newssynctest: SKIP - needs javac and java on PATH')
        return 2
    tmp = tempfile.mkdtemp(prefix='newssync')
    try:
        work = os.path.join(tmp, 'classes')
        os.makedirs(os.path.join(tmp, 'src', 'lostcity'))
        with open(os.path.join(tmp, 'src', 'lostcity', 'NewsSyncParse.java'), 'w') as f:
            f.write(PARSE)
        srcs = [os.path.join(LAUNCHER, n) for n in ('News.java', 'AtomicFile.java')]
        r = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', work] + srcs
                           + [os.path.join(tmp, 'src', 'lostcity', 'NewsSyncParse.java')], capture_output=True, text=True)
        if r.returncode != 0:
            print('FAIL  the launcher News parser compiles\n' + (r.stdout + r.stderr).strip())
            return 1

        web = os.path.join(tmp, 'web')
        post(web, '2026-12-20-b-update.md', '---\n'
             'title: "The \\"big\\" one: part 2"\n'
             'category: update\n'
             'summary: Read **this** and `that`, see [the notes](https://example.com/notes), or get it at deathplateau.com/download/android.\n'
             'discord: |\n'
             '  **title: not a field**\n'
             '  summary: not a field either\n'
             '---\n\nBody text.\n')
        post(web, '2026-12-20-a-news.md', "---\ntitle: It's news\ncategory: news\nsummary: 'A ''quoted'' summary.'\n---\n")
        post(web, '2026-12-19-folded.md', '---\ntitle: Folded\nsummary: >\n  One line\n  and the next.\n---\n')
        post(web, '2026-12-19-continued.md', '---\ntitle: Carried on\nsummary: Starts here\n  and carries on.\ncategory: update\n---\n')
        post(web, '2026-12-18-not-live.md', '---\ntitle: Not deployed\nsummary: Waiting.\n---\n')
        post(web, '2026-12-07-too-old.md', '---\ntitle: Before the notes began\nsummary: Old.\n---\n')
        post(web, '2026-12-05-old-and-broken.md', '---\ntitle: Old, no summary\n---\n')
        post(web, '2026-12-21-pending.md', '---\ntitle: Pending\nsummary: Not yet.\n---\n', sub='_pending')
        html = live('2026-12-20-b-update', '2026-12-20-a-news', '2026-12-19-folded', '2026-12-19-continued',
                    '2026-12-07-too-old', '2026-12-05-old-and-broken', '2026-12-21-pending')
        page = os.path.join(tmp, 'news.html')
        with open(page, 'w') as f:
            f.write(html)
        out = os.path.join(tmp, 'news.txt')

        print('== a sync of what the site is serving')
        rc = sync.main(['--web', web, '--live', page, '--out', out])
        check('it succeeds', rc, 0)
        got = launcher_parse(out, work)
        check('the launcher reads exactly these notes, in this order', got, [
            ('2026-12-20', "It's news", "A 'quoted' summary."),
            ('2026-12-20', 'The "big" one: part 2', 'Read this and that, see the notes, or get it at the website.'),
            ('2026-12-19', 'Folded', 'One line and the next.'),
            ('2026-12-19', 'Carried on', 'Starts here and carries on.'),
        ])
        text = open(out, encoding='utf-8').read()
        check('nothing from the discord block became a field', 'not a field' in text, False)
        check('no web address is left in the file', any(s in text for s in ('http', '.com', 'example')), False)
        check('it ends with a newline, and has no CR', (text.endswith('\n'), '\r' in text), (True, False))

        print('\n== held back and left out')
        _, chosen, waiting = sync.build(web, html)
        check('a post the site is not serving yet is held back', waiting, ['2026-12-18-not-live'])
        slugs = [p['slug'] for p in chosen]
        check('a post from before the notes began is left out, even when live', '2026-12-07-too-old' in slugs, False)
        check('a broken post from before the notes began does not stop the run', len(slugs), 4)
        check('_pending is never read, even with its slug on the page', '2026-12-21-pending' in slugs, False)

        print('\n== a second run changes nothing')
        before = open(out, 'rb').read()
        mtime = os.stat(out).st_mtime_ns
        check('it succeeds', sync.main(['--web', web, '--live', page, '--out', out]), 0)
        check('the file is byte for byte the same, and not rewritten', (open(out, 'rb').read() == before, os.stat(out).st_mtime_ns), (True, mtime))

        print('\n== the deploy catches up')
        with open(page, 'a') as f:
            f.write(live('2026-12-18-not-live'))
        sync.main(['--web', web, '--live', page, '--out', out])
        check('the held-back post arrives once the site serves it', [e[1] for e in launcher_parse(out, work)][-1], 'Not deployed')

        print('\n== a page that did not load writes nothing')
        empty = os.path.join(tmp, 'empty.html')
        with open(empty, 'w') as f:
            f.write('<html><body>Checking your browser...</body></html>')
        before = open(out, 'rb').read()
        check('it fails', sync.main(['--web', web, '--live', empty, '--out', out]), 1)
        check('the notes are left as they were', open(out, 'rb').read() == before, True)

        print('\n== a live post with no summary stops the run, and writes nothing')
        post(web, '2026-12-22-no-summary.md', '---\ntitle: No summary\n---\n')
        with open(page, 'a') as f:
            f.write(live('2026-12-22-no-summary'))
        check('it fails', sync.main(['--web', web, '--live', page, '--out', out]), 1)
        check('the notes are left as they were', open(out, 'rb').read() == before, True)
        os.remove(os.path.join(web, 'content', 'news', '2026-12-22-no-summary.md'))

        print('\n== never more than the launcher reads')
        many = os.path.join(tmp, 'many')
        slugs = []
        for i in range(40):
            slug = f'2026-12-{10 + i % 20:02d}-post-{i:02d}'
            slugs.append(slug)
            post(many, slug + '.md', f'---\ntitle: Post {i:02d}\nsummary: Number {i}.\n---\n')
        text, chosen, _ = sync.build(many, live(*slugs))
        check(f'{sync.MAX_ENTRIES} notes, the newest', (len(chosen), chosen[0]['date'], chosen[-1]['date'] >= '2026-12-15'),
              (sync.MAX_ENTRIES, '2026-12-29', True))
        manyout = os.path.join(tmp, 'many.txt')
        with open(manyout, 'w') as f:
            f.write(text)
        check('and the launcher reads every one of them', len(launcher_parse(manyout, work)), sync.MAX_ENTRIES)
    finally:
        shutil.rmtree(tmp, ignore_errors=True)

    print(f'\n{ok} ok, {bad} FAIL')
    print('run_newssynctest: ' + ('FAIL' if bad else 'ALL PASS'))
    return 1 if bad else 0


if __name__ == '__main__':
    sys.exit(main())
