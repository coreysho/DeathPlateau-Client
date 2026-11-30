#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_animationsmoothingtest.py.

Breaks Animation Smoothing one plausible way at a time, and checks run_animationsmoothingtest
notices - by NAMING a check, not by crashing.

WHY THIS NEEDS A SUITE. Every one of these still draws a moving model, most of them a convincing
one: a rotation that goes the long way round only spins for one frame in twenty, an angle rounded
to the frame's own resolution looks like the old stutter at a slower speed, a loop counted one
too many blends the last frame into one the client never shows, and a half-way loc pose kept in
the frame cache is right until the plugin is switched off. And three of them break the one
promise that matters most - that with the switches off nothing is posed differently at all -
which only the comparison with the client before smoothing can see.

The client before smoothing is built once, from git, and handed to every run.

    python3 tools/clienttests/mutate_animationsmoothing.py [filter]
"""
import os
import subprocess
import sys
import tempfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
J = os.path.join(ROOT, 'src/main/java/jagex2')
MODEL = os.path.join(J, 'dash3d/Model.java')
SEQ = os.path.join(J, 'config/SeqType.java')
ENTITY = os.path.join(J, 'dash3d/ClientEntity.java')
PLAYER = os.path.join(J, 'dash3d/ClientPlayer.java')
NPC = os.path.join(J, 'dash3d/ClientNpc.java')
LOCTYPE = os.path.join(J, 'config/LocType.java')
LOCANIM = os.path.join(J, 'dash3d/ClientLocAnim.java')
COMPONENT = os.path.join(J, 'config/Component.java')
CLIENT = os.path.join(J, 'client/Client.java')
CONTEXT = os.path.join(J, 'client/plugin/PluginContext.java')
PLUGIN = os.path.join(J, 'client/plugin/builtin/AnimationSmoothingPlugin.java')
RUNNER = os.path.join(HERE, 'run_animationsmoothingtest.py')
ENGINE = os.environ.get('DP_ENGINE') or os.path.join(os.path.dirname(ROOT), 'Engine-TS')

MUTS = [
    # ---- THE BLEND.
    (MODEL, 'a cycle before the frame started blends backwards past frame A',
     '\t\tif (nextId == -1 || cycle <= 0 || delay <= 0) {\n\t\t\tthis.applyTransform(frameId);',
     '\t\tif (nextId == -1 || delay <= 0) {\n\t\t\tthis.applyTransform(frameId);'),
    (MODEL, 'a cycle past the delay overshoots frame B',
     'this.smoothFrames(a, b, cycle > delay ? delay : cycle, delay, null, false);',
     'this.smoothFrames(a, b, cycle, delay, null, false);'),
    (MODEL, 'rotations the long way round (250 to 6 through 128)',
     '\t\tif (delta >= 128) {\n\t\t\tdelta -= 256;\n\t\t}\n\t\treturn',
     '\t\treturn'),
    (MODEL, "rotations at the frame's own resolution, multiples of 8",
     'return ((a & 0xFF) * 8 + delta * 8 * n / d) & 0x7FF;',
     'return ((a & 0xFF) + delta * n / d) * 8 & 0x7FF;'),
    (MODEL, 'a group only one frame has taken as scale 0, not 128',
     'int identity = type == 3 ? 128 : 0;',
     'int identity = 0;'),
    (MODEL, "alpha held at frame A's, as RuneLite holds it",
     'this.method369(type, base.labels[g], ax + (bx - ax) * n / d, ay + (by - ay) * n / d, az + (bz - az) * n / d);',
     'this.method369(type, base.labels[g], type == 5 ? ax : ax + (bx - ax) * n / d, ay + (by - ay) * n / d, az + (bz - az) * n / d);'),
    (MODEL, 'a next frame on another skeleton blended anyway',
     'return b != null && sameSkeleton(a.base, b.base) ? b : null;',
     'return b;'),

    # ---- THE WALK-MERGE.
    (MODEL, 'the walk-merge mask turned inside out in the blend',
     '\t\t\t\tif ((m == g) != inMask && type != 0) {',
     '\t\t\t\tif ((m == g) == inMask && type != 0) {'),
    (MODEL, 'the origins of the other half skipped in a blended half',
     '\t\t\t\tif ((m == g) != inMask && type != 0) {',
     '\t\t\t\tif ((m == g) != inMask) {'),
    (MODEL, 'crossskeleton 1 drops the primary animation after all',
     '\t\t\tif (cross == 1) {\n\t\t\t\tthis.applyTransform(primId, primNext, primCycle, primDelay);',
     '\t\t\tif (cross == 2) {\n\t\t\t\tthis.applyTransform(primId, primNext, primCycle, primDelay);'),
    (MODEL, "the movement half timed by the primary animation's clock",
     'this.smoothFrames(mov, movB, movCycle > movDelay ? movDelay : movCycle, movDelay, mask, true);',
     'this.smoothFrames(mov, movB, primCycle > primDelay ? primDelay : primCycle, primDelay, mask, true);'),
    (MODEL, 'the movement half of a walk-merge never moves',
     'AnimFrame movB = movCycle > 0 && movDelay > 0 ? smoothTarget(mov, movNext) : null;',
     'AnimFrame movB = null;'),

    # ---- WHICH FRAME IS NEXT.
    (SEQ, 'a looping seq taken to end instead of replaying',
     'next = replays ? next - this.field780 : otherwise;',
     'next = otherwise;'),
    (ENTITY, 'one loop too many: the last loop blends into a frame it never shows',
     'int next = seq.smoothNext(this.field1172, this.field1175 + 1 < seq.field786, -1);',
     'int next = seq.smoothNext(this.field1172, this.field1175 < seq.field786, -1);'),
    (ENTITY, 'the movement seq taken to stop at its end instead of going round',
     'int next = move.smoothNext(this.field1136, false, 0);',
     'int next = move.smoothNext(this.field1136, false, -1);'),
    (ENTITY, "a spot animation timed by the primary animation's clock",
     '\t\tthis.smoothCycle = this.field1163;',
     '\t\tthis.smoothCycle = this.field1173;'),
    (LOCANIM, "a loc's last frame taken to stop instead of replaying",
     'int next = this.field1338.smoothNext(index, true, -1);',
     'int next = this.field1338.smoothNext(index, false, -1);'),

    # ---- OFF IS THE OLD CLIENT.
    (PLAYER, 'players posed in between with their switch off',
     '\t\tboolean smooth = Model.smoothPlayers;',
     '\t\tboolean smooth = true;'),
    (NPC, 'npcs posed in between with their switch off',
     '\t\tboolean smooth = Model.smoothNpcs;',
     '\t\tboolean smooth = true;'),

    # ---- THE LOC CACHE.
    (LOCTYPE, 'a half-way loc pose kept in the frame cache',
     '\t\tif (!between) {\n\t\t\tfield1616.put(var20, var6);',
     '\t\tif (true) {\n\t\t\tfield1616.put(var20, var6);'),
    (LOCTYPE, 'the frame cache answering for a half-way loc pose',
     'Model var15 = between ? null : (Model) field1616.get(var6);',
     'Model var15 = (Model) field1616.get(var6);'),

    # ---- INTERFACES.
    (COMPONENT, 'a chat head whose iframe ignores its next frame',
     'model.applyTransform(secondaryTransformId, secondaryNext, cycle, delay);',
     'model.applyTransform(secondaryTransformId);'),
    (COMPONENT, 'a chat head that ignores its next frame',
     'model.applyTransform(primaryTransformId, primaryNext, cycle, delay);',
     'model.applyTransform(primaryTransformId);'),
    (CLIENT, 'an animated interface not drawn again between its frames',
     '\t\t\t\t\tif (Model.smoothWidgets && arg0 > 0) {\n\t\t\t\t\t\tvar4 = true;',
     '\t\t\t\t\tif (Model.smoothWidgets && arg0 > 99999) {\n\t\t\t\t\t\tvar4 = true;'),

    # ---- THE PLUGIN AND ITS API.
    (PLUGIN, 'the interface switch left on when the plugin stops',
     '\t\tthis.ctx.setInterpolateWidgetAnimations(false);\n',
     ''),
    (PLUGIN, "the npc setting wired to the player switch",
     '\t\tthis.ctx.setInterpolateNpcAnimations(this.smoothNpcAnimations);',
     '\t\tthis.ctx.setInterpolateNpcAnimations(this.smoothPlayerAnimations);'),
    (CONTEXT, 'the object switch setting the npc one',
     'jagex2.dash3d.Model.smoothLocs = interpolate;',
     'jagex2.dash3d.Model.smoothNpcs = interpolate;'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    orig = {}
    for path in set(m[0] for m in MUTS):
        orig[path] = read_source(path)
    _work, inside = workspace('animationsmoothing')

    # The client before smoothing, built once from git rather than once a mutation.
    baseline = os.path.join(_work, 'baseline-classes')
    r = subprocess.run([sys.executable, RUNNER, '--baseline-only', baseline], capture_output=True, text=True)
    env = dict(os.environ, DP_ENGINE=ENGINE, DP_GIT_ROOT=ROOT)
    if r.returncode == 0:
        env['DP_ANIM_BASELINE_CLASSES'] = baseline
    else:
        print('no client before smoothing to compare with: ' + (r.stdout + r.stderr).strip()[-300:])

    muts = [m for m in MUTS if not only or only in m[1]]
    print('running %d of %d mutations' % (len(muts), len(MUTS)))
    bad = loose = 0
    for path, why, find, repl in muts:
        n = orig[path].count(find)
        if n != 1:
            print('  SKIP (pattern %s) %s'
                  % ('not found' if n == 0 else 'matches %d times' % n, why))
            bad += 1
            continue
        try:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path].replace(find, repl))
            r = subprocess.run([sys.executable, inside(RUNNER)], capture_output=True, text=True,
                               timeout=900, env=env)
        except subprocess.TimeoutExpired:
            print('  %-5s %-76s %s' % ('HUNG', why, 'the suite never finished - not a catch'))
            loose += 1
            continue
        finally:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path])
        fired = [l.strip()[5:].strip() for l in r.stdout.split('\n') if l.startswith('FAIL')]
        if r.returncode == 0:
            print('  %-5s %-76s %s' % ('GREEN', why, 'NOT CAUGHT'))
            bad += 1
        elif fired:
            print('  %-5s %-76s %s' % ('red', why, 'caught by: ' + fired[0][:44]))
        else:
            print('  %-5s %-76s %s' % ('red', why,
                  'caught, but by a non-zero exit with no check named - a crash is not a catch'))
            loose += 1
    print()
    if bad:
        print('%d MUTATIONS SURVIVED OR SKIPPED' % bad)
    elif loose:
        print('every mutation was caught, but %d only by a crash' % loose)
    else:
        print('every mutation was caught, each by a named check')
    return 1 if bad or loose else 0


if __name__ == '__main__':
    sys.exit(main())
