#!/usr/bin/env python3
"""Renders the chatbox with Chat colour, Chat filter and Chat history to build/preview/chat-*.png.

ChatColorTest proves each kind of line asks for the right colour; nothing there proves the colours
read on the chatbox's parchment, that a game message's own coloured words survive a colour of the
player's, or that the menus fit. So this draws the real chatbox in the game's own fonts and sprites
(../Engine-TS/data/pack/client, read only): the lines plain, the same lines recoloured, a censored
and collapsed chat, and the two right-click menus.

The pictures are checked for what a machine can judge - each picked colour is on the page, the
plain one has none of them, the menus are drawn - and looked at for the rest.

    python3 tools/clienttests/run_chatpreview.py
"""
import os
import shutil
import subprocess
import sys
import tempfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from run_puzzlepreview import png_pixels  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SRC = os.path.join(ROOT, 'src/main/java')
LAUNCHER_SRC = os.path.join(ROOT, 'launcher/src')
RES = os.path.join(ROOT, 'src/main/resources')
PREVIEWS = [os.path.join(HERE, 'ChatPreview.java'), os.path.join(HERE, 'CombatPreview.java'),
            os.path.join(HERE, 'PuzzlePreview.java')]
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

# The colours ChatPreview picks, and the client's own blue for public chat.
PICKED = {
    'public chat': (0x1E, 0x7A, 0x1E),
    'usernames': (0x7A, 0x3E, 0x00),
    'a friend\'s name': (0xC0, 0x00, 0xC0),
    'your name': (0x00, 0x60, 0x60),
    'received private': (0x00, 0x50, 0xC0),
    'sent private': (0xA0, 0x00, 0x00),
    'clan chat': (0x6A, 0x00, 0xA0),
    'the clan channel': (0xC0, 0x50, 0x00),
    'clan usernames': (0x00, 0x70, 0x70),
    'trade requests': (0xB0, 0x00, 0x60),
    'game messages': (0x00, 0x40, 0x80),
    'examine': (0x80, 0x60, 0x00),
}
BLUE = (0x00, 0x00, 0xFF)
# The broadcast's own coloured words, which must survive the game message colour.
ORANGE = (0xFF, 0xB0, 0x00)
DARK_RED = (0x80, 0x00, 0x00)
MENU = (0x5D, 0x54, 0x47)

fails = 0


def check(ok, what):
    global fails
    print(('  ok   ' if ok else 'FAIL   ') + what)
    if not ok:
        fails += 1


def main():
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        raise SystemExit('run_chatpreview: needs javac and java on PATH')
    if not os.path.isdir(os.path.join(ENGINE, 'data', 'pack', 'client')):
        print('no packed cache at %s - skipped' % ENGINE)
        return 2

    work = tempfile.mkdtemp(prefix='chatpreview')
    try:
        sources = []
        for where in (SRC, LAUNCHER_SRC):
            for root, _dirs, files in os.walk(where):
                sources += [os.path.join(root, f) for f in files if f.endswith('.java')]
        classes = os.path.join(work, 'classes')
        os.makedirs(classes)
        listing = os.path.join(work, 'sources.txt')
        with open(listing, 'w', encoding='utf-8') as out:
            out.write('\n'.join('"%s"' % s.replace('\\', '/') for s in sources))
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-d', classes, '@' + listing],
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-4000:])
            raise SystemExit('run_chatpreview: the client does not compile')
        r = subprocess.run([javac, '-nowarn', '-encoding', 'UTF-8', '-cp', classes, '-d', work] + PREVIEWS,
                           capture_output=True, text=True)
        if r.returncode != 0:
            print(r.stderr[-6000:])
            raise SystemExit('run_chatpreview: the preview does not compile')

        out_dir = os.path.join(ROOT, 'build', 'preview')
        if not os.path.exists(out_dir):
            os.makedirs(out_dir)
        cache = os.path.join(work, 'cache')
        os.makedirs(cache)
        launcher = []
        if os.name != 'nt' and not os.environ.get('DISPLAY'):
            xvfb = shutil.which('xvfb-run')
            if xvfb:
                launcher = [xvfb, '-a']
        r = subprocess.run(launcher + [java, '-Dfile.encoding=UTF-8',
                                       '-Dlostcity.cachedir=' + cache,
                                       '-Duser.home=' + cache,
                                       '-cp', os.pathsep.join([classes, RES, work]),
                                       'jagex2.client.ChatPreview', out_dir, ENGINE],
                           capture_output=True, text=True, cwd=work, timeout=600)
        for line in r.stdout.split('\n'):
            if line.strip() and not line.startswith('['):
                print('         ' + line)
        check(r.returncode == 0, 'the preview ran' + ('' if r.returncode == 0 else ' -- ' + r.stderr[-1500:]))
        if r.returncode != 0:
            return 1

        def shot(name):
            path = os.path.join(out_dir, name + '.png')
            return png_pixels(path) if os.path.exists(path) else None

        names = ('chat-plain', 'chat-plain-older', 'chat-colours', 'chat-colours-older', 'chat-filter',
                 'chat-copy-menu', 'chat-clear-menu')
        for name in names:
            check(shot(name) is not None, name + '.png was drawn')

        def both(name):
            # the chatbox shows seven lines; the older ones are the same chat scrolled up
            out = dict(shot(name) or {})
            for rgb, n in (shot(name + '-older') or {}).items():
                out[rgb] = out.get(rgb, 0) + n
            return out
        plain = both('chat-plain')
        coloured = both('chat-colours')
        check(plain.get(BLUE, 0) > 30, 'plugin off: public chat in the game\'s blue')
        check(not any(plain.get(c, 0) for c in PICKED.values()), 'and none of the picked colours')
        for what, rgb in PICKED.items():
            check(coloured.get(rgb, 0) > 5, 'on: %s in its picked colour (%d pixels)' % (what, coloured.get(rgb, 0)))
        check(coloured.get(BLUE, 0) < plain.get(BLUE, 0), 'the game\'s blue gives way to the public colour')
        check(coloured.get(ORANGE, 0) > 5 and coloured.get(DARK_RED, 0) > 5,
              'a broadcast keeps its own coloured words in a recoloured game message')
        for name in ('chat-copy-menu', 'chat-clear-menu'):
            px = shot(name) or {}
            check(px.get(MENU, 0) > 200, name + ': the menu is drawn in the chatbox')
        for name in names:
            if os.path.exists(os.path.join(out_dir, name + '.png')):
                print('         -> ' + os.path.join(out_dir, name + '.png'))
    finally:
        shutil.rmtree(work, ignore_errors=True)

    print()
    print('ALL PASS' if not fails else '%d FAILED' % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())
