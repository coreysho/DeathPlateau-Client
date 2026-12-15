#!/usr/bin/env python3
"""Mutation test for tools/clienttests/run_hdscenetest.py (DeathPlateau-Bugs#146).

    python3 tools/clienttests/mutate_hddata.py [filter]
"""
import os
import subprocess
import sys

# THE WORKING TREE IS NEVER WRITTEN - see mutate_guard.workspace.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mutate_guard import read_source, workspace  # noqa: E402  (after the sys.path line, necessarily)

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
SCENE = os.path.join(ROOT, 'src/gpu/java/jagex2/client/plugin/builtin/GpuScene.java')
SPOTLIGHTS = os.path.join(ROOT, 'src/gpu/java/jagex2/client/plugin/builtin/SpotAnimLights.java')
MAKESPOT = os.path.join(ROOT, 'tools/hd/make_spotanim_lights.py')
GPUPLUGIN = os.path.join(ROOT, 'src/gpu/java/jagex2/client/plugin/builtin/GpuPlugin.java')
HDPLUGIN = os.path.join(ROOT, 'src/gpu/java/jagex2/client/plugin/builtin/HdPlugin.java')
PLUGIN = os.path.join(ROOT, 'src/gpu/java/jagex2/client/plugin/builtin/HdPlugin.java')
RUNNER = os.path.join(HERE, 'run_hdscenetest.py')

MUTS = [
    (SCENE, 'a face\'s normal turned into the model',
     '\t\t\t\tfn[0] = nx / len;\n\t\t\t\tfn[1] = ny / len;\n\t\t\t\tfn[2] = nz / len;\n',
     '\t\t\t\tfn[0] = -nx / len;\n\t\t\t\tfn[1] = -ny / len;\n\t\t\t\tfn[2] = -nz / len;\n'),
    (SCENE, 'the ground\'s normal pointing down into it',
     'return new float[] { dx / len, -256f / len, dz / len };', 'return new float[] { dx / len, 256f / len, dz / len };'),
    (SCENE, 'an overlay tile lit with its underlay\'s colour',
     'int c = overlay ? scene.groundOver[level][x][z] : scene.groundUnder[level][x][z];',
     'int c = scene.groundUnder[level][x][z];'),
    (SCENE, 'a model\'s unlit colours not handed on',
     '\t\tint[] unlitColours = model.faceColourUnlit;\n', '\t\tint[] unlitColours = null;\n'),
    (SCENE, 'the flat ground\'s baked shadow taken from the wrong table',
     '\t\tint[][] shadow = scene.groundShadow[level];\n\t\tt.unlit = unlitGround(scene, level, x, z, g.overlay);\n',
     '\t\tint[][] shadow = scene.groundLight[level];\n\t\tt.unlit = unlitGround(scene, level, x, z, g.overlay);\n'),
    (SCENE, 'the sun\'s view with nearer and farther the wrong way round',
     '{ fx / deep, fy / deep, fz / deep, -(fx * cx + fy * cy + fz * cz) / deep },',
     '{ -fx / deep, -fy / deep, -fz / deep, (fx * cx + fy * cy + fz * cz) / deep },'),
    (SCENE, 'the HD vertex shader\'s inputs not put in (the replace finds nothing)',
     '\t\t.replace("layout(location = 5) in vec3 tn;\\n",\n', '\t\t.replace("layout(location = 5) in vec3 tn;;\\n",\n'),
    (SCENE, 'a texel shaded the game\'s way under the HD light',
     '.replace("    int s = clamp(int(shade), 0, 127);\\n", "    int s = 0;\\n")', '.replace("nothing", "nothing")'),
    (PLUGIN, 'Medium shadows at Low\'s size',
     '\t\tif ("Medium".equals(choice)) {\n\t\t\treturn 2048;', '\t\tif ("Medium".equals(choice)) {\n\t\t\treturn 1024;'),
    (PLUGIN, 'the sun on the other side from the game\'s light',
     'float[] towards = { (float) (Math.sin(round) * Math.cos(up)), (float) -Math.sin(up), (float) (Math.cos(round) * Math.cos(up)) };',
     'float[] towards = { (float) (-Math.sin(round) * Math.cos(up)), (float) -Math.sin(up), (float) (-Math.cos(round) * Math.cos(up)) };'),
    (SCENE, 'a tree\'s leaf gaps casting shadow',
     '+ "  if (texelFetch(texels, ivec3(p, tex), 0).r == 0u) discard;\\n"', '+ "\\n"'),
    # POINT LIGHTS (phase 2)
    (SCENE, 'any word containing a light\'s name counting (a Grange as a range)',
     '\t\t\t\t\tif (word.equals(want)) {\n', '\t\t\t\t\tif (word.contains(want)) {\n'),
    (SCENE, 'the frame taking lights in no order rather than the nearest',
     '\t\tif (this.candidates.size() > MAX_LIGHTS) {\n', '\t\tif (false) {\n'),
    (SCENE, 'a lamp on a floor that is not drawn still lighting',
     'if (l[8] <= topLevel && this.inReach(', 'if (this.inReach('),
    (SCENE, 'the point lights not added in the shader',
     'return ambientColour * occluded * shape + sunColour * sun * baked + pointLights(n);', 'return ambientColour * occluded * shape + sunColour * sun * baked;'),
    (SCENE, 'nowhere counted as underground',
     '\t\treturn sceneBaseZ + (camZ >> 7) >= UNDERGROUND_Z;\n', '\t\treturn false;\n'),
    (SCENE, 'a colour lit in RGB from its full lightness again (sand turns beige)',
     'float lit = clamp(float(hsl & 127) * hdLevel(l) * gameLevel(hsl), 2.0, 126.0);', 'float lit = clamp(float(hsl & 127) * gameLevel(hsl), 2.0, 126.0);'),
    (SCENE, 'HD\'s fog fading to black again',
     '"  if (fog.y > fog.x) colour.rgb = mix(colour.rgb, fogColour, clamp((tiles - fog.x) / (fog.y - fog.x), 0.0, 1.0));\\n"\n',
     '"  if (fog.y > fog.x) colour.rgb *= 1.0 - clamp((tiles - fog.x) / (fog.y - fog.x), 0.0, 1.0);\\n"\n'),
    (SCENE, 'water drawn like any other texture',
     '+ "  if (" + anyOf(WATER_TEXTURES) + ") return hdWater(lit);\\n"', ''),
    (SCENE, 'only the river\'s texture is water again (the fountain and swamp water lose their glint)',
     'static final int[] WATER_TEXTURES = { WATER_TEXTURE, 17, 24, 25 };', 'static final int[] WATER_TEXTURES = { WATER_TEXTURE };'),
    (SCENE, 'lava darkened by the HD light like rock',
     '+ "  if (" + anyOf(GLOWING_TEXTURES) + ") return rgb;\\n"', ''),
    (SCENE, 'lava crust\'s cracks lit like its rock',
     '+ "  if (tex == " + LAVA_CRUST_TEXTURE + ") lit = mix(lit, rgb, smoothstep(0.15, 0.45, rgb.r - rgb.b));\\n"', ''),
    # THE FIRE AND INFERNAL CAPES (owner, 14 Dec 2026: "fire cape model looks awful in HD")
    (SCENE, 'the Infernal cape\'s yellow-hot cracks lit like its rock again (they go olive)',
     'smoothstep(0.15, 0.45, rgb.r - rgb.b)', 'smoothstep(0.15, 0.45, rgb.r - max(rgb.g, rgb.b))'),
    (SCENE, 'the fire cape back among the leaves (torn by the wind, frosted in winter)',
     'static final int[] LEAF_TEXTURES = { 8, 10, 30, 33, 34, 41, 42 };', 'static final int[] LEAF_TEXTURES = { 8, 10, 30, 33, 34, 40, 41, 42 };'),
    (SCENE, 'the fire cape\'s lava darkened by the HD light again',
     'static final int[] GLOWING_TEXTURES = { 31, FIRE_CAPE_TEXTURE, 51 };', 'static final int[] GLOWING_TEXTURES = { 31, 51 };'),
    (SCENE, 'no shine on railings, marble and chain mail',
     '+ "  if (" + anyOf(SHINY_TEXTURES) + ") return hdShine(lit);\\n"', ''),
    (SCENE, 'smoothing blends holes in, so leaf edges darken',
     '+ "      if (c != 0u) {\\n"', '+ "      if (true) {\\n"'),
    (SCENE, 'smoothing off by default',
     'boolean smoothTextures = true;', 'boolean smoothTextures = false;'),
    (SCENE, 'Morytania lit and fogged like Lumbridge',
     '\t\t{ 3400, 3200, 3900, 3600, 0.40f, 0.44f, 0.40f, 14, 0.7f, 1f, 1f },\n', ''),
    (SCENE, 'a room\'s floor one flat grey again (no baked shading on the sky light)',
     'return ambientColour * occluded * shape + sunColour * sun * baked + pointLights(n);', 'return ambientColour * shape + sunColour * sun * baked + pointLights(n);'),
    (SCENE, 'the game\'s own shading dropped from colours (sacks and walls go flat)',
     'float(hsl & 127) * hdLevel(l) * gameLevel(hsl), 2.0', 'float(hsl & 127) * hdLevel(l), 2.0'),
    (SCENE, 'the game\'s texture shading dropped',
     '+ "  vec3 l = hdLightAt() * gameTexel();\\n"', '+ "  vec3 l = hdLightAt();\\n"'),
    (SCENE, 'a model\'s sky light even on every face again',
     '"  float shape = isGround == 1 ? 1.0 : 0.55 + 0.9 * max(dot(n, normalize(vec3(-50.0, -10.0, -50.0))), 0.0);', '"  float shape = 1.0;'),
    (SCENE, 'the water flat again, so the open sea has no glint',
     'vec3 n = hdRipple(length(nrm)', 'vec3 n = (length(nrm)'),
    (SCENE, 'the camera undeclared in the HD fragment shader, so HD will not compile',
     '+ "uniform ivec3 cam;\\n"\n\t\t+ "vec3 hdRipple', '+ "vec3 hdRipple'),
    (SCENE, 'HD textures drawn whether the setting is on or not',
     '+ "  int layer = hdTexturesOn == 1 ? hdLayerOf(tex) : -1;\\n"', '+ "  int layer = hdLayerOf(tex);\\n"'),
    (SCENE, 'an HD texture on the wrong game texture',
     'static final int[] HD_TEXTURE_IDS = { 2, 5, 6, 15, 16, 18, 19, 31, 32, 43, 46, 47, 49 };',
     'static final int[] HD_TEXTURE_IDS = { 5, 2, 6, 15, 16, 18, 19, 31, 32, 43, 46, 47, 49 };'),
    (SCENE, 'no ground detail with HD textures on',
     '+ "      if (groundTexturesOn == 1 && isGround == 1) colour.rgb = hdGround(colour.rgb, unlitColour);\\n"', ''),
    (SCENE, 'the ground\'s detail read from the wrong layers (the game-texture swaps\')',
     '+ "  float base = " + HD_TEXTURE_FILES.length + ".0;\\n"\n\t\t+ "  float d = grass', '+ "  float base = 0.0;\\n"\n\t\t+ "  float d = grass'),
    (SCENE, 'no colour blindness correction in the plain picture',
     '+ "  colour.rgb = colourBlind(colour.rgb);\\n"\n\t\t+ "  colour.a = alpha;', '+ "  colour.a = alpha;'),
    (SCENE, 'deuteranopia corrected as protanopia',
     '"  else if (colourBlindMode == 2) M = 0.494207 * L + 1.24827 * S;', '"  else if (colourBlindMode == 2) L = 2.02344 * M - 2.52581 * S;'),
    (SCENE, 'banding smoothing laid over HD\'s own lit colours',
     '.replace("    }\\n    colour.rgb = unband(colour.rgb, shade);\\n", "      colour.rgb = unband(colour.rgb, shade);\\n    }\\n")', '.replace("x", "x")'),
    (SCENE, 'shadow filtering always 3 x 3',
     '"  int r = shadowFilter == 2 ? 0 : shadowFilter == 1 ? 2 : 1;', '"  int r = 1;'),
    (SCENE, 'glare ignored on water',
     'sunShadow() * glare * float(waterReflections);', 'sunShadow() * float(waterReflections);'),
    (SCENE, 'saturation ignored',
     '"  c = mix(vec3(y), c, saturation);', '"  c = c;'),
    (GPUPLUGIN, 'colour blindness modes mixed up',
     ': "Deuteranopia".equals(colourBlindness) ? 2', ': "Deuteranopia".equals(colourBlindness) ? 1'),
    (HDPLUGIN, 'soft shadow filtering read as smooth',
     'light.shadowFilter = "Soft".equals(this.shadowFiltering) ? 1', 'light.shadowFilter = "Soft".equals(this.shadowFiltering) ? 0'),
    (HDPLUGIN, 'static fog read as per area',
     'light.staticFog = "Static".equals(this.fogMode);', 'light.staticFog = false;'),
    (HDPLUGIN, 'anisotropic filtering past 16',
     'light.anisotropy = clamp(this.anisotropicFiltering, 0, 16);', 'light.anisotropy = this.anisotropicFiltering;'),
    (SCENE, 'a day an hour run at the wrong speed',
     'return (millis % 3600000L) / 3600000f;', 'return (millis % 1800000L) / 1800000f;'),
    (SCENE, 'the time zone left out of real time',
     'long local = millis + zone.getOffset(millis);', 'long local = millis;'),
    (SCENE, 'the moon not lighting at night (the sun from under the ground)',
     'System.arraycopy(sunUp ? d.sun : d.moon, 0, d.light, 0, 3);', 'System.arraycopy(d.sun, 0, d.light, 0, 3);'),
    (SCENE, 'night brightness ignored',
     'float nightAmb = new float[] { 0.24f, 0.28f, 0.42f }[i] * night;', 'float nightAmb = new float[] { 0.24f, 0.28f, 0.42f }[i];'),
    (SCENE, 'the noon sun not where the settings put it',
     'double az = round + (t - 0.5) * Math.PI;', 'double az = round + t * Math.PI;'),
    (SCENE, 'the sky\'s line of sight with its pitch turned the wrong way',
     '"  float dy = rot.y * c.y + rot.x * c.z;', '"  float dy = rot.y * c.y - rot.x * c.z;'),
    (SCENE, 'the normal map\'s up read as down, so bumps are lit from below',
     'hdBump = normalize(across * t.x - down * t.y + n * t.z);\\n"\n\t\t+ "    }', 'hdBump = normalize(across * t.x + down * t.y + n * t.z);\\n"\n\t\t+ "    }'),
    (SCENE, 'the bumped normal never used by the light',
     '"  if (dot(hdBump, hdBump) > 0.0) return hdBump;', '"  if (false) return hdBump;'),
    (SCENE, 'the ground\'s bumps worked out after its light',
     '+ "      if (groundTexturesOn == 1 && normalMapping == 1 && isGround == 1) hdGroundBump(unlitColour);\\n"\n', ''),
    (SPOTLIGHTS, 'every spell\'s light read as the next kind\'s',
     'int k = LETTERS.indexOf(KINDS.charAt(id));', 'int k = (LETTERS.indexOf(KINDS.charAt(id)) + 1) % LETTERS.length();'),
    (SCENE, 'moving lights left out of the frame\'s',
     '\t\tfor (float[] l : this.dynamic) {\n\t\t\tif (l[8] <= topLevel) {', '\t\tfor (float[] l : new ArrayList<float[]>()) {\n\t\t\tif (l[8] <= topLevel) {'),
    (SCENE, 'a moving light upstairs lit while the floor above is off',
     '\t\t\tif (l[8] <= topLevel) {\n\t\t\t\tthis.candidates.add(l);\n\t\t\t}\n\t\t}\n\t\tfor (Chunk c', '\t\t\tif (true) {\n\t\t\t\tthis.candidates.add(l);\n\t\t\t}\n\t\t}\n\t\tfor (Chunk c'),
    (MAKESPOT, 'the generator calling ice fire',
     "    ('c', ['ice', 'frost', 'freez', 'blizzard']),", "    ('f', ['ice', 'frost', 'freez', 'blizzard']),"),
    (SCENE, 'a plant\'s heights dropped from its faces, so nothing bends',
     'boolean kept = tex >= 0 || (p != null && m == ZERO3);', 'boolean kept = tex >= 0;'),
    (SCENE, 'every ground decoration a plant, rocks and bones swaying',
     'return plain > 0 && green * 10 >= plain * 6;', 'return plain > 0;'),
    (SCENE, 'every corner of a plant bent by the first corner\'s height, its root dragged along',
     '"  float h = t < 0 ? min(corner == 0 ? tp.x : corner == 1 ? tp.y : tp.z, 96.0) : 0.0;', '"  float h = t < 0 ? min(tp.y, 96.0) : 0.0;'),
    (SCENE, 'the wind left out of the drawing',
     '.replace("  vec3 d = pos - vec3(cam);\\n", "  vec3 d = hdWind(pos) - vec3(cam);\\n")', '.replace("x", "x")'),
    (PLUGIN, 'Automatic\'s winter starting in November',
     'return month >= 8 && month <= 10 ? 1 : month == 11 || month <= 1 ? 2 : 0;', 'return month >= 8 && month <= 9 ? 1 : month >= 10 || month <= 1 ? 2 : 0;'),
    (SCENE, 'stone models taking the brown\'s wear and brown models stone\'s',
     'stone * texture(hdTextures, vec3(uv, base + 5.0)).r + wood * texture(hdTextures, vec3(uv, base + 6.0)).r', 'stone * texture(hdTextures, vec3(uv, base + 6.0)).r + wood * texture(hdTextures, vec3(uv, base + 5.0)).r'),
    (SCENE, 'no season on the ground',
     '+ "      if (season > 0 && isGround == 1) colour.rgb = hdSeasonGround(colour.rgb, unlitColour);\\n"\n', ''),
    (SCENE, 'ground fog over the hills as much as in the hollows',
     '* clamp((world.y - (feetY - 160.0)) / 200.0, 0.0, 1.0) * smoothstep(3.0, 20.0, tiles));', '* smoothstep(3.0, 20.0, tiles));'),
    (SCENE, 'every green face given the season, a player\'s shirt among them',
     '"  isPlant = int(look.z) < 0 && tp.x + tp.y + tp.z > 0.0 ? 1 : 0;', '"  isPlant = 1;'),
    # DeathPlateau-Bugs#164: extended map loading must not widen the shadow map or fill it with far scenery
    (SCENE, 'the shadow map sized by the extended reach again (blockier shadows)',
     '\t\tint sunReach = shadowReach(f.gameReach);', '\t\tint sunReach = shadowReach(f.reach);'),
    (SCENE, 'the shadow pass culled to the extended reach (far scenery drawn into it)',
     'f.camZ >> 7, sunReach, 3);', 'f.camZ >> 7, f.reach, 3);'),
    (SCENE, 'the shadow pass drawing every near chunk, far ones included',
     'if (!f.shadowNear[k] || f.built[k] == null) {', 'if (!f.near[k] || f.built[k] == null) {'),
    (SCENE, 'the shadow reach no longer capped at the game\'s furthest draw distance',
     '\t\treturn Math.min(gameReach, jagex2.dash3d.World3D.MAX_DISTANCE);', '\t\treturn gameReach;'),
    (SCENE, 'a chunk one tile past the shadow reach counted in',
     '\t\treturn x0 < camTileX + reach && x0 + CHUNK > camTileX - reach', '\t\treturn x0 <= camTileX + reach && x0 + CHUNK > camTileX - reach'),
    (SCENE, 'the game\'s reach recorded after the far margin is added',
     '\t\tout.gameReach = reach;\n\t\treach += farMargin;', '\t\treach += farMargin;\n\t\tout.gameReach = reach;'),
]

def main():
    only = sys.argv[1] if len(sys.argv) > 1 else None
    paths = sorted(set(m[0] for m in MUTS))
    orig = dict((p, read_source(p)) for p in paths)
    _work, inside = workspace('hdscene')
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
