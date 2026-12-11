#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_gpuscenetest.py (DeathPlateau-Bugs#142).

    python3 tools/clienttests/mutate_gpuscene.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN - see mutate_guard.workspace.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
WORLD = os.path.join(ROOT, 'src/main/java/jagex2/dash3d/World.java')
FARSCENE = os.path.join(ROOT, 'src/main/java/jagex2/client/FarScene.java')
SCENE = os.path.join(ROOT, 'src/gpu/java/jagex2/client/plugin/builtin/GpuScene.java')
RUNNER = os.path.join(HERE, 'run_gpuscenetest.py')
HOST = os.path.join(ROOT, 'src/main/java/jagex2/client/GpuHost.java')
PLUGIN = os.path.join(ROOT, 'src/gpu/java/jagex2/client/plugin/builtin/GpuPlugin.java')

MUTS = [
    (SCENE, 'a square drawn on the heights of the slot it sits in, so a bridge\'s walkway sinks under the river',
     'int own = s == squares[x][z] ? s.field1383 : 0;',
     'int own = s == squares[x][z] ? level : 0;'),
    (SCENE, 'the ground under a bridge raised to the walkway',
     'int own = s == squares[x][z] ? s.field1383 : 0;',
     'int own = s.field1383 + (s == squares[x][z] ? 0 : 1);'),
    # WHY DRAWING STOPPED: kept by GpuHost, cleared for a new presenter, read by the plugin.
    (HOST, 'GpuHost forgetting why it let a presenter go',
     '\t\tlastFailure = error;\n', ''),
    (HOST, 'an old reason left over for a new presenter',
     '\t\tlastFailure = null;\n\t\tpresenter = p;\n', '\t\tpresenter = p;\n'),
    (PLUGIN, 'the plugin saying only the render thread\'s reason',
     'Throwable why = p.failed != null ? p.failed : GpuHost.lastFailure();', 'Throwable why = p.failed;'),
    # MEMORY: released once uploaded, built again for a new context.
    (SCENE, 'an uploaded mesh keeping its floats',
     '\t\t\tthis.v = EMPTY;\n', ''),
    (SCENE, 'a scene told to build again building nothing',
     'this.rebuildAll = false;\n\t\t\tfor (Chunk c : this.chunks) {\n\t\t\t\tc.fingerprint = Integer.MIN_VALUE;\n', 'this.rebuildAll = false;\n\t\t\tfor (Chunk c : this.chunks) {\n'),
    (SCENE, 'the request to build again never cleared, so every frame builds everything',
     '\t\t\tthis.rebuildAll = false;\n', ''),
    # DRAW DISTANCE: the plugin's setting and the game's, kept as one.
    (PLUGIN, 'F9 no longer shown in the plugin\'s setting',
     '\t\t\tthis.seenDistance = now;\n\t\t\tthis.writeSetting(String.valueOf(now));\n', '\t\t\tthis.seenDistance = now;\n'),
    (PLUGIN, 'the plugin\'s setting never reaching the game',
     '\t\t\tGpuHost.setDrawDistance(want);\n', ''),
    (PLUGIN, 'a profile switch won by the plugin\'s old setting',
     '\t\tif (now != this.seenDistance) {\n', '\t\tif (now != this.seenDistance && this.drawDistance.equals(this.seenSetting)) {\n'),
    # AT MOST BUILD_BUDGET CHUNKS A FRAME
    (SCENE, 'every changed chunk built in one frame again (all their meshes in memory at once)',
     '\t\t\tif (i < BUILD_BUDGET) {\n', '\t\t\tif (true) {\n'),
    (SCENE, 'the far chunks built before the camera\'s own',
     'return Math.max(Math.abs(a[0] - ccx), Math.abs(a[1] - ccz)) - Math.max(Math.abs(b[0] - ccx), Math.abs(b[1] - ccz));',
     'return Math.max(Math.abs(b[0] - ccx), Math.abs(b[1] - ccz)) - Math.max(Math.abs(a[0] - ccx), Math.abs(a[1] - ccz));'),
    (SCENE, 'the ground not pushed back, so a dragon\'s legs sink into a slope again',
     't.nudge = own == 0 ? GROUND_SINK : -0.01f;', 't.nudge = -0.01f;'),
    (SCENE, 'a face priority step too small to see, so the star on Lumbridge castle\'s rugs is hidden again',
     'static final float PRIORITY_STEP = 0.25f;', 'static final float PRIORITY_STEP = 0.01f;'),
    (SCENE, 'a face priority step so big a priority-11 face jumps a wall decoration',
     'static final float PRIORITY_STEP = 0.25f;', 'static final float PRIORITY_STEP = 1.5f;'),
    (SCENE, 'face priority ignored again',
     't.nudge = NUDGE[layer] + priorityNudge(model.field1207 == null ? 0 : model.field1207[f], actor);', 't.nudge = NUDGE[layer];'),
    # A PLAYER'S AND NPC'S PRIORITY IS ITS PAINT ORDER (DeathPlateau-Bugs#190)
    (SCENE, 'an actor given the world\'s small step, so a skill cape\'s picture is lost again',
     'static final float ACTOR_PRIORITY_STEP = 5f;', 'static final float ACTOR_PRIORITY_STEP = 0.25f;'),
    (SCENE, 'an actor\'s priority step so big it shows through walls',
     'static final float ACTOR_PRIORITY_STEP = 5f;', 'static final float ACTOR_PRIORITY_STEP = 12f;'),
    (SCENE, 'an actor\'s depth-sorted buckets above everything',
     'return ACTOR_PRIORITY_STEP * (priority >= 10 ? ACTOR_SORTED_PRIORITY : priority);', 'return ACTOR_PRIORITY_STEP * priority;'),
    (SCENE, 'scenery given the actor\'s step',
     '\t\tif (!actor) {\n\t\t\treturn PRIORITY_STEP * priority;\n\t\t}\n', ''),
    (SCENE, 'the frame\'s players and NPCs not marked as actors',
     'e.field80, e.field81, e.field78, e.field77, e.field79, e.field80 instanceof jagex2.dash3d.ClientEntity);', 'e.field80, e.field81, e.field78, e.field77, e.field79, false);'),
    (SCENE, 'the tiles in no paint order, so the ship\'s porthole glass is hidden again',
     ' - " + TILE_STEP + " * float(max(abs(t.x - reach.x), abs(t.y - reach.y)));', ';'),
    (SCENE, 'a tile step too small for the porthole',
     'static final float TILE_STEP = 8f;', 'static final float TILE_STEP = 4f;'),
    (SCENE, 'a nudge behind the camera again, so the ground is flung across the screen',
     'depth > max(nudge, 0.0) + 1.0 ?', 'depth > nudge + 1.0 ?'),
    (SCENE, 'wall decorations nudged only 4 again, so the kitchen pans lose their backs into the wall',
     'static final float[] NUDGE = { 0f, 0f, 1f, 16f };', 'static final float[] NUDGE = { 0f, 0f, 1f, 4f };'),
    (SCENE, 'an upstairs floor no longer marked as ground, so HD lights it as a model\'s side',
     't.nudge = own == 0 ? GROUND_SINK : -0.01f;', 't.nudge = own == 0 ? GROUND_SINK : 0f;'),
    (WORLD, 'a tile past 103 dropped again, so the far scene has holes',
     'if (arg5 < 0 || arg5 >= this.field114 || arg7 < 0 || arg7 >= this.field115) {', 'if (arg5 < 0 || arg5 >= 104 || arg7 < 0 || arg7 >= 104) {'),
    (SCENE, 'far chunks drawn where they are in the far scene, not moved into the game\'s',
     '\t\t\tshift(c.built, margin);\n', ''),
    (SCENE, 'far chunks drawn inside the game\'s scene too, over its own',
     'boolean inside = x0 >= 0 && x0 < TILES && z0 >= 0 && z0 < TILES;', 'boolean inside = false;'),
    (FARSCENE, 'the setting taken to the tile, not in chunks',
     'wanted = Math.max(0, Math.min(MAX_MARGIN, tiles)) / 8 * 8;', 'wanted = Math.max(0, Math.min(MAX_MARGIN, tiles));'),
    (SCENE, 'the far plane back at 52 tiles',
     '"  const float N = 50.0, F = 32768.0;', '"  const float N = 50.0, F = 16384.0;'),
    (SCENE, 'every floor pushed back, so the walls and doors below show through an upstairs floor',
     't.nudge = own == 0 ? GROUND_SINK : -0.01f;', 't.nudge = GROUND_SINK;'),
    # A LOC THAT STARTS TO ANIMATE (DeathPlateau-Bugs#163): the multicannon's turn.
    (SCENE, 'a loc\'s model left out of its chunk\'s fingerprint, so a cannon given LOC_ANIM keeps its first pose',
     '\t\t\t\t\t\t\t\th = h * 31 + shape(sp.field80);\n', ''),
    (SCENE, 'a posed loc drawn from the model it had when its chunk was built, not the one it has now',
     'return slotOf(this.holder, this.slot, this.source);', 'return this.source;'),
    (SCENE, 'every posed model in the fingerprint by identity, so a turning cannon builds its chunk every tick',
     'return source == null ? 0 : source instanceof Model ? System.identityHashCode(source) : 1;',
     'return source == null ? 0 : System.identityHashCode(source);'),
    # ALPHA 1 IS OPAQUE: the Wilderness Slayer Cave's 425-face stalactites, sorted and re-sent every frame.
    (SCENE, 'alpha 1 see-through again, so every stalactite face is sorted and sent again each frame',
     'static final int OPAQUE_ALPHA = 1;', 'static final int OPAQUE_ALPHA = 0;'),
    (SCENE, 'alpha 2 drawn solid, though the game lets what is behind it show',
     'static final int OPAQUE_ALPHA = 1;', 'static final int OPAQUE_ALPHA = 2;'),
    (SCENE, 'every face with an alpha drawn solid',
     'return alpha <= OPAQUE_ALPHA ? 1f : (256 - alpha) / 256f;', 'return 1f;'),
    (SCENE, 'an opaque face kept at the opacity its alpha says, so it still goes the see-through way',
     'return alpha <= OPAQUE_ALPHA ? 1f : (256 - alpha) / 256f;', 'return (256 - alpha) / 256f;'),
    (SCENE, "a model's faces given their opacity without asking which alphas are opaque",
     'float opacity = model.field1208 == null ? 1f : opacity(model.field1208[f]);',
     'float opacity = model.field1208 == null ? 1f : (256 - (model.field1208[f] & 0xFF)) / 256f;'),
    # A CHUNK'S SEE-THROUGH FACES STAY ON THE CARD (the TzHaar city's vents): the rules that need no card.
    (SCENE, 'a chunk\'s see-through order never going stale, so it is wrong after the camera turns',
     'return dyaw > RESORT_TURN || dpitch > RESORT_TURN || Math.abs(camX - sortX) + Math.abs(camZ - sortZ) > RESORT_MOVE;',
     'return false;'),
    (SCENE, 'a turn measured the long way round the circle, so a few degrees across the top looks like a whole one',
     'int dyaw = Math.abs(((yaw - sortYaw + 1024) & 2047) - 1024);', 'int dyaw = Math.abs(yaw - sortYaw);'),
    (SCENE, 'chunks drawn nearest first, so a far chunk\'s steam is blended over a near one\'s',
     'order[i] = chunks[i];\n\t\t}\n\t\tArrays.sort(order, new java.util.Comparator<Integer>() {\n\n\t\t\tpublic int compare(Integer a, Integer b) {\n\t\t\t\treturn Float.compare(depth[b], depth[a]);',
     'order[i] = chunks[i];\n\t\t}\n\t\tArrays.sort(order, new java.util.Comparator<Integer>() {\n\n\t\t\tpublic int compare(Integer a, Integer b) {\n\t\t\t\treturn Float.compare(depth[a], depth[b]);'),
    (SCENE, 'the frame\'s moving see-through triangles all drawn after every chunk',
     'while (at < movingTris && movingDepth[at] >= chunkDepth[order[i]]) {', 'while (at < 0 && movingDepth[at] >= chunkDepth[order[i]]) {'),
]


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('gpuscene')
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
            r = subprocess.run([sys.executable, inside(RUNNER)], capture_output=True, text=True)
        finally:
            with open(inside(path), 'w', encoding='utf-8', newline='') as f:
                f.write(orig[path])
        fired = [l.strip()[5:].strip() for l in r.stdout.split('\n') if l.startswith('FAIL')]
        if r.returncode == 0:
            print('  %-5s %-80s %s' % ('GREEN', why, 'NOT CAUGHT'))
            bad += 1
        elif fired:
            print('  %-5s %-80s %s' % ('red', why, 'caught by: ' + fired[0][:52]))
        else:
            print('  %-5s %-80s %s' % ('red', why,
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
