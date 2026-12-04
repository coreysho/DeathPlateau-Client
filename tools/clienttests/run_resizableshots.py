#!/usr/bin/env python3
"""Screenshots and live checks of the resizable window, from the real client logged in to a LOCAL
server - nothing is stubbed: ResizableShots.java draws the client's frames onto an image instead of a
window and hands its mouse and key events to the client's own listeners.

Needs an engine running locally (its own ports, so nothing else is disturbed), e.g. from Engine-TS:
    NODE_PORT=43694 WEB_PORT=8694 WEB_MANAGEMENT_PORT=8794 npx tsx src/app.ts
and that engine's login key's modulus in a file (the client's built-in one is the live world's):
    node -e "const k=require('crypto').createPrivateKey(require('fs').readFileSync('data/config/login-rsa.pem'));
             console.log(BigInt('0x'+Buffer.from(k.export({format:'jwk'}).n,'base64url').toString('hex')).toString())" > rsan.txt

    python3 tools/clienttests/run_resizableshots.py --rsan rsan.txt --out shots [--base old-client.jar]

It builds nothing: it runs build/libs/rs2client-dev.jar (gradlew.bat build first), or --jar. Each run
logs in as a fresh throwaway account on the local server. What it does:
  - with --walkaway, only this: the bank, a shop and both trade screens opened in turn in each
    resizable layout, checking that a click inside the window stays with it, that the scene beside it
    offers "Walk here", and that one click there closes the window and walks (Old School behaviour)
  - clicks at a held frame rate (--clicks runs only this): 16 clicks on a row of the F9 panel at each
    of four frame rates, counting how many took effect, and at the slowest of them that a click acts
    once - six clicks bank six items, eight clicks on the scene run eight menu options. A panel row
    is read in the DRAW phase, which is where GameShell's catch-up loop used to lose a press: before
    the fix this was 16/16 at 20ms a frame, 7/16 at 31ms and 0/16 at 48ms and 65ms
  - draw distance: a 1920x1080 frame at each step of the F9 row, the ms/frame each one costs, and a
    click on the row stepping it on
  - each resizable layout (classic and modern) at 1280x800 and 1920x1080: the title screen centred,
    the game, a menu on the scene, the bank centred with a menu on it, a tab button, the minimap, a
    walk far outside the old 512x334, a mouse-picking sweep of the whole window, a fullscreen
    interface, the F9 row stepping fixed -> classic -> modern -> fixed, and the draw distance row -
    each check printed ok/FAIL. The modern runs go in <out>/modern.
  - fixed, switched to resizable and back in one session: the fixed frames before and after compared
  - with --base: the same still frames (npcs and anything that moves on its own hidden) from this
    client and from the old jar, compared pixel for pixel. The desert has nothing animated in view;
    in the Draynor house a torch's and a lantern's frames depend on the clock, so later frames there
    differ in those few pixels between any two runs, of either jar.
"""
import argparse
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import enginecheck  # noqa: E402  (after the sys.path line, necessarily)
import time

# A spot with a long open view, so a bigger draw distance has something to show.
DRAWDIST_SPOT = '0,50,50,22,22'

# How many viewport pixels may differ between two builds at each compare spot. The desert has
# nothing animated in view, so none may. In the Draynor house a torch's and a lantern's frames run
# off the clock, so a few dozen differ between any two runs, of either jar.
VIEWPORT_SLACK = {'desert': 0, 'draynor': 400}

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
JAR = os.path.join(ROOT, 'build/libs/rs2client-dev.jar')


def java(args, jar, classes, out, rsan, port, webport, props=()):
    home = os.path.join(out, 'home')         # display.properties goes here, not in the real ~
    os.makedirs(home, exist_ok=True)
    cmd = ['java', '-Dshots.rsan=' + rsan, '-Dlostcity.host=127.0.0.1', '-Dlostcity.port=%d' % port,
           '-Dlostcity.webport=%d' % webport, '-Duser.home=' + home] + ['-D' + p for p in props]
    cmd += ['-cp', jar + os.pathsep + classes, 'ResizableShots', out] + args
    r = subprocess.run(cmd, capture_output=True, text=True, cwd=out)
    lines = [l for l in r.stdout.split('\n') if l.startswith(('ok', 'FAIL', 'draw:', 'shot', 'resizable'))]
    for l in lines:
        print('   ' + l)
    if r.returncode != 0:
        print(r.stdout[-2000:] + r.stderr[-2000:])
    return r.returncode == 0 and not any(l.startswith('FAIL') for l in lines)


def same(a, b, crop=None):
    from PIL import Image, ImageChops
    ia = Image.open(a).convert('RGB')
    ib = Image.open(b).convert('RGB')
    if crop:
        ia = ia.crop(crop)
        ib = ib.crop(crop)
    if ia.size != ib.size:
        return False, 'sizes differ'
    box = ImageChops.difference(ia, ib).getbbox()
    return box is None, 'identical' if box is None else 'differ in %s' % (box,)


# The fixed frame's areas, for comparing two client builds area by area. A bounding box over the
# whole screen says nothing about WHAT moved; these counts do.
REGIONS = (('viewport', (4, 4, 516, 338)), ('minimap', (545, 4, 717, 160)), ('sidebar', (547, 205, 737, 466)),
           ('tabs', (516, 160, 765, 205)), ('tabs2', (519, 466, 765, 503)), ('chat', (0, 338, 519, 503)))


def regions(a, b):
    """Differing pixels per area of the fixed frame, as a dict."""
    from PIL import Image, ImageChops
    ia = Image.open(a).convert('RGB')
    ib = Image.open(b).convert('RGB')
    if ia.size != ib.size:
        return None
    d = ImageChops.difference(ia, ib).convert('L').point(lambda v: 255 if v else 0)
    return dict((name, sum(1 for px in d.crop(box).getdata() if px)) for name, box in REGIONS)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--rsan', required=True)
    ap.add_argument('--out', required=True)
    ap.add_argument('--base')
    ap.add_argument('--jar', help='client jar to drive (default build/libs/rs2client-dev.jar)')
    ap.add_argument('--clicks', action='store_true', help='only the click-rate check')
    ap.add_argument('--logout', action='store_true', help='only the logout timing')
    ap.add_argument('--walkaway', action='store_true',
                    help='only clicking the scene beside an open bank, shop and trade screen')
    ap.add_argument('--port', type=int, default=43694)
    ap.add_argument('--webport', type=int, default=8694)
    a = ap.parse_args()
    # THE ENGINE THIS IS ABOUT TO RENDER AGAINST, before a window is opened or a frame is drawn.
    # An engine that is not there fails loudly enough, but one whose pack is broken sends the
    # client to 404 and 30%, and one whose pack is merely STALE does not fail at all - it serves
    # the previous build, and the shots come out looking right. See enginecheck.
    enginecheck.require(a.port, a.webport)

    global JAR
    if a.jar:
        JAR = os.path.abspath(a.jar)
    out = os.path.abspath(a.out)
    if a.base:
        a.base = os.path.abspath(a.base)
    os.makedirs(out, exist_ok=True)
    rsan = open(a.rsan).read().strip()
    classes = os.path.join(out, 'classes')
    os.makedirs(classes, exist_ok=True)
    r = subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-cp', JAR, '-d', classes,
                        os.path.join(HERE, 'ResizableShots.java')], capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stderr)
        return 1
    tag = str(int(time.time()) % 100000)
    ok = True
    # How many clicks land, at each frame rate. Fixed 765x503, where the rate is set by padding the
    # frame rather than by the window size, so it is the same on any machine (and can be held at a
    # 1920x1080 frame rate without a 1920x1080 window). --clicks stops here.
    if a.logout:
        # BOTH WAYS ROUND, because the difference between them IS the measurement: the windowless
        # run logs out in a sixth of a second, so anything the reported twenty seconds are made of
        # has to be something only a real window does.
        print('logout timing, 1920x1080 resizable, no window')
        ok = java(['logout', '1920', '1080', 'lo' + tag, 'logout'], JAR, classes, out, rsan, a.port,
                  a.webport, ['shots.noflames=true', 'shots.pitch=200'])
        # shots.window=true opens a REAL ViewBox instead of drawing to a BufferedImage, which is
        # how every `super.frame != null` branch gets taken. NOT RUN HERE: the harness cannot get a
        # login through it yet - the keys go to the frame rather than to the canvas it types into -
        # so it is left as a switch to drive by hand rather than a check that fails every night.
        print()
        print('ALL PASS' if ok else 'FAILURES above')
        return 0 if ok else 1
    if a.walkaway:
        # The bank, a shop and both trade screens, each opened and then walked away from with one
        # click on the scene beside it - in both resizable layouts, where there is scene beside it.
        for layout in ('resizable', 'modern'):
            print('walking away from a window, %s 1280x800' % layout)
            ok &= java(['walkaway', '1280', '800',
                        'wa%s%s' % (layout[0], tag), 'walkaway_%s' % layout], JAR, classes, out, rsan,
                       a.port, a.webport, ['shots.noflames=true', 'shots.pitch=300']
                       + (['shots.modern=true'] if layout == 'modern' else []))
        print()
        print('ALL PASS' if ok else 'FAILURES above')
        return 0 if ok else 1
    print('clicks at a held frame rate')
    ok &= java(['clicks', '765', '503', 'ck' + tag, 'clicks'], JAR, classes, out, rsan, a.port, a.webport,
               ['shots.noflames=true', 'shots.tele=0,51,45,36,20'])
    if a.clicks:
        print()
        print('ALL PASS' if ok else 'FAILURES above')
        return 0 if ok else 1
    for w, h in ((1280, 800), (1920, 1080)):
        print('resizable %dx%d' % (w, h))
        ok &= java(['resizable', str(w), str(h), 'rz%d%s' % (w, int(tag) % 1000)], JAR, classes, out, rsan, a.port,
                   a.webport, ['shots.pitch=200'])
    modern = os.path.join(out, 'modern')
    os.makedirs(modern, exist_ok=True)
    for w, h in ((1280, 800), (1920, 1080)):
        print('modern layout %dx%d' % (w, h))
        ok &= java(['modern', str(w), str(h), 'md%d%s' % (w, int(tag) % 1000), 'modern_%dx%d' % (w, h)], JAR, classes,
                   modern, rsan, a.port, a.webport, ['shots.pitch=200'])
    print('draw distance, 1920x1080 resizable')
    ok &= java(['drawdist', '1920', '1080', 'dd' + tag, 'drawdist_1920x1080'], JAR, classes, out, rsan, a.port,
               a.webport, ['shots.noflames=true', 'shots.pitch=140', 'shots.tele=' + DRAWDIST_SPOT])
    print('fixed -> resizable -> fixed, one session')
    ok &= java(['toggle', '765', '503', 'tg' + tag, 'toggle'], JAR, classes, out, rsan, a.port, a.webport,
               ['shots.noflames=true', 'shots.pitch=383', 'shots.tele=0,51,45,36,20'])
    good, why = same(os.path.join(out, 'toggle_1fixed.png'), os.path.join(out, 'toggle_4fixed.png'), (0, 0, 765, 503))
    print(('   ok   ' if good else '   FAIL ') + 'the fixed screen after switching back: ' + why)
    ok &= good
    if a.base:
        for place, spot, pitch in (('desert', '0,51,45,36,20', '383'), ('draynor', '0,48,50,28,60', '260')):
            print('fixed screen, this client against %s (%s)' % (os.path.basename(a.base), place))
            for name, jar in (('base', a.base), ('new', JAR)):
                # a fresh account each (logging the same one in twice changes what the server sends
                # it the second time); a new account opens on the tutorial's chatbox, so no name shows
                ok &= java(['compare', '765', '503', 'c%s%s%s' % (name[0], place[0], tag), '%s_%s' % (place, name)], jar,
                           classes, out, rsan, a.port, a.webport,
                           ['shots.noflames=true', 'shots.pitch=' + pitch, 'shots.tele=' + spot])
            for shot in ('scene', 'menu', 'bank'):
                r = regions(os.path.join(out, '%s_base_%s.png' % (place, shot)),
                            os.path.join(out, '%s_new_%s.png' % (place, shot)))
                if r is None:
                    print('   FAIL %s %s: sizes differ' % (place, shot))
                    ok = False
                    continue
                # The viewport is what this is really asking about: the scene, drawn by the code that
                # changed. The minimap is redrawn from the player's exact position and differs by a
                # pixel of pan between any two logins; the chat carries the throwaway account's name.
                good = r['viewport'] <= VIEWPORT_SLACK[place] and r['sidebar'] == 0 and r['tabs'] == 0 and r['tabs2'] == 0
                print(('   ok   ' if good else '   DIFF ') + '%s %s: ' % (place, shot)
                      + ', '.join('%s %d' % (n, r[n]) for n, _ in REGIONS))
                ok &= good
    print()
    print('ALL PASS' if ok else 'FAILURES above')
    return 0 if ok else 1


if __name__ == '__main__':
    sys.exit(main())
