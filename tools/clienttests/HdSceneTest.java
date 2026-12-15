// HD SCENE (DeathPlateau-Bugs#146, phase 1): what the GPU scene hands the HD shader, checked without a
// graphics card - GpuScene's chunk build is plain Java, and its vertex data is read straight out.
//
//   - normals point out of every face, as Model.calculateNormals's do, and turn with the placement;
//   - each vertex carries its surface's unlit colour: a model's from faceColourUnlit (none for a
//     textured face, whose slot is its texture), the ground's from World3D's tables, the overlay's
//     on an overlay tile - and -1 where there is none, so the baked colour is used;
//   - the sun's view (lightMatrix) puts the camera's spot in the middle and nearer the sun nearer;
//   - the HD shader is the plain one with the HD parts really put in (String.replace says nothing
//     when the text it looks for has changed);
//   - the HD plugin's settings make the light they say.
//
// Run by tools/clienttests/run_hdscenetest.py, with the client jar (LWJGL) on the class path.
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import jagex2.dash3d.Model;
import jagex2.dash3d.World3D;

public class HdSceneTest {

	static int ok;
	static int bad;
	static Class<?> gs;
	static int floats;

	public static void main(String[] args) throws Exception {
		gs = Class.forName("jagex2.client.plugin.builtin.GpuScene");
		floats = (Integer) staticField("FLOATS");
		normals();
		vertexData();
		sunView();
		sunReach();
		shaders();
		plugin();
		lights();
		System.out.println(ok + " ok, " + bad + " FAIL");
		System.exit(bad == 0 ? 0 : 1);
	}

	/**
	 * Every face's normal points away from the cube's middle - out of the face, as the game's do. The
	 * cube is wound the game's way round: of 2271 models standing in Lumbridge, 76% of the faces'
	 * normals point out of their model (the live harness's "facing" line; the rest are hollows).
	 * HdDataTest's cube is wound the other way, which is all one to lighting baked into colours.
	 */
	static void normals() throws Exception {
		Model cube = HdDataTest.cube(new int[12]);
		for (int f = 0; f < cube.field1199; f++) {
			int b = cube.field1201[f];
			cube.field1201[f] = cube.field1202[f];
			cube.field1202[f] = b;
		}
		int[][] v = placed(cube, 0);
		Method normals = gs.getDeclaredMethod("normals", Model.class, int[][].class);
		normals.setAccessible(true);
		normals.invoke(null, cube, v);
		Method faceNormal = gs.getDeclaredMethod("faceNormal", int.class);
		faceNormal.setAccessible(true);
		int out = 0;
		for (int f = 0; f < cube.field1199; f++) {
			float[] n = (float[]) faceNormal.invoke(null, f);
			float cx = 0, cy = 0, cz = 0;
			for (int[] p : new int[][] { v[cube.field1200[f]], v[cube.field1201[f]], v[cube.field1202[f]] }) {
				cx += p[0] / 3f;
				cy += (p[1] + 120) / 3f;                       // the cube's middle is 120 up (y down)
				cz += p[2] / 3f;
			}
			out += n[0] * cx + n[1] * cy + n[2] * cz > 0 ? 1 : 0;
		}
		check("every face's normal points out of the model (" + out + " of 12)", out == 12, "");
		float[] top = null;
		for (int f = 0; f < cube.field1199; f++) {
			float[] n = (float[]) faceNormal.invoke(null, f);
			if (v[cube.field1200[f]][1] == -240 && v[cube.field1201[f]][1] == -240 && v[cube.field1202[f]][1] == -240) {
				top = n;
			}
		}
		check("the top's points straight up (-y, as the game's axes have it)", top != null && top[1] < -0.99f,
			top == null ? "no top" : top[0] + "," + top[1] + "," + top[2]);
	}

	static int[][] placed(Model m, int yaw) {
		int[][] v = new int[m.field1195][3];
		for (int i = 0; i < m.field1195; i++) {
			v[i][0] = m.field1196[i];
			v[i][1] = m.field1197[i];
			v[i][2] = m.field1198[i];
		}
		return v;
	}

	/** Built through the chunk code, as the game's scene is: models, ground, underlay and overlay. */
	static void vertexData() throws Exception {
		World3D scene = new World3D(new int[4][105][105], 104, 4, 104);
		// a plain tile at 50,50 with its unlit underlay known, an overlay tile at 52,50, one at 54,50
		// with nothing known
		scene.method279(0, 50, 50, 0, 0, -1, 0, 0, 0, 0, 7000, 7000, 7000, 7000, 0, 0, 0, 0, 0, 0);
		scene.groundUnder[0][50][50] = 6000;
		scene.method279(0, 52, 50, 1, 0, -1, 0, 0, 0, 0, 0, 0, 0, 0, 7100, 7100, 7100, 7100, 0, 0);
		scene.groundUnder[0][52][50] = 6100;
		scene.groundOver[0][52][50] = 6200;
		scene.groundShadow[0][52][50] = 40;
		scene.method279(0, 54, 50, 0, 0, -1, 0, 0, 0, 0, 7200, 7200, 7200, 7200, 0, 0, 0, 0, 0, 0);
		int[] colours = { 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000, 1100, 1200 };
		Model cube = HdDataTest.cube(colours.clone());
		cube.calculateNormals(64, 768, -50, -10, -50, true);
		scene.method287(0, 51, 52, 1, 1, 51 * 128 + 64, 52 * 128 + 64, 0, cube, 0, false, 0x77, (byte) 0);

		Object chunk = build(scene, 6, 6);
		Object target = get(chunk, "built");
		float[] ground = (float[]) get(get(target, "ground"), "v");
		int groundN = (Integer) get(get(target, "ground"), "n");
		float under = -9, over = -9, none = -9, shadow = -9, ny = 0;
		for (int i = 0; i + floats <= groundN; i += floats) {
			int tx = Math.round(ground[i + 7]);
			if (tx == 50) {
				under = ground[i + 22];
				ny = ground[i + 20];
			} else if (tx == 52) {
				over = ground[i + 22];
				shadow = Math.max(shadow, ground[i + 23]);
			} else if (tx == 54) {
				none = ground[i + 22];
			}
		}
		check("a plain tile carries its unlit underlay colour", under == 6000f, "got " + under);
		check("an overlay tile carries its overlay's, not the underlay's", over == 6200f, "got " + over);
		check("a tile with nothing known carries -1 (its baked colour is drawn)", none == -1f, "got " + none);
		check("and the ground's baked loc shadow comes with it", shadow == 40f, "got " + shadow);
		check("flat ground's normal points straight up", ny < -0.99f, "y " + ny);

		float[] solid = (float[]) get(get(target, "solid"), "v");
		int solidN = (Integer) get(get(target, "solid"), "n");
		java.util.Set<Integer> seen = new java.util.TreeSet<Integer>();
		for (int i = 0; i + floats <= solidN; i += floats) {
			seen.add(Math.round(solid[i + 22]));
		}
		java.util.Set<Integer> want = new java.util.TreeSet<Integer>();
		for (int c : colours) {
			want.add(c);
		}
		check("a model's faces carry their own unlit colours " + want, seen.equals(want), "carried " + seen);
	}

	static Object build(World3D scene, int cx, int cz) throws Exception {
		Constructor<?> make = gs.getDeclaredConstructor();
		make.setAccessible(true);
		Object gpu = make.newInstance();
		Class<?> chunkClass = Class.forName("jagex2.client.plugin.builtin.GpuScene$Chunk");
		Constructor<?> makeChunk = chunkClass.getDeclaredConstructor();
		makeChunk.setAccessible(true);
		Object chunk = makeChunk.newInstance();
		Method build = gs.getDeclaredMethod("build", World3D.class, int.class, int.class, chunkClass);
		build.setAccessible(true);
		build.invoke(gpu, scene, cx, cz, chunk);
		return chunk;
	}

	/** The sun's view: the camera's spot in the middle, something nearer the sun nearer. */
	static void sunView() throws Exception {
		Method lightMatrix = gs.getDeclaredMethod("lightMatrix", float[].class, float[].class, int.class, int.class, int.class, int.class);
		lightMatrix.setAccessible(true);
		float[] sun = { -0.45f, -0.77f, -0.45f };
		float[] m = new float[16];
		lightMatrix.invoke(null, m, sun, 6400, -800, 6400, 25);
		float[] middle = apply(m, 6400, -800, 6400);
		float[] towardsSun = apply(m, 6400 - 450, -800 - 770, 6400 - 450);
		float[] edge = apply(m, 6400 + 25 * 128, -800, 6400 + 25 * 128);
		check("the camera's spot is the middle of the sun's view", Math.abs(middle[0]) < 1e-3 && Math.abs(middle[1]) < 1e-3,
			middle[0] + "," + middle[1]);
		check("something nearer the sun is nearer in its view (it casts the shadow)", towardsSun[2] < middle[2],
			towardsSun[2] + " vs " + middle[2]);
		check("the draw distance's far corner is still in view", Math.abs(edge[0]) < 1f && Math.abs(edge[1]) < 1f && Math.abs(edge[2]) < 1f,
			edge[0] + "," + edge[1] + "," + edge[2]);
	}

	/**
	 * EXTENDED MAP LOADING AND THE SHADOW MAP (DeathPlateau-Bugs#164). The shadow map covers the game's
	 * own draw distance - never the far margin extended loading adds to the frame's reach, which
	 * stretched it up to twice as wide each way (every shadow blockier) and drew the far scenery into
	 * it for nothing. The rule is shadowReach and shadowChunk; the source checks are that the shadow
	 * pass is the one using them, and that the frame keeps the game's reach before the margin.
	 */
	static void sunReach() throws Exception {
		Method shadowReach = gs.getDeclaredMethod("shadowReach", int.class);
		shadowReach.setAccessible(true);
		Method shadowChunk = gs.getDeclaredMethod("shadowChunk", int.class, int.class, int.class, int.class, int.class);
		shadowChunk.setAccessible(true);
		check("the shadow map reaches the game's draw distance: 25", (Integer) shadowReach.invoke(null, 25) == 25, "" + shadowReach.invoke(null, 25));
		check("...and 52 at most", (Integer) shadowReach.invoke(null, 52) == 52 && (Integer) shadowReach.invoke(null, 92) == 52,
			shadowReach.invoke(null, 52) + "," + shadowReach.invoke(null, 92));
		check("a chunk round the camera is drawn into the shadow map", (Boolean) shadowChunk.invoke(null, 48, 48, 52, 52, 25), "");
		check("a chunk past the shadow reach is not", !(Boolean) shadowChunk.invoke(null, 0, 0, 52, 52, 25), "");
		check("nor a far chunk, out in the extended margin", !(Boolean) shadowChunk.invoke(null, -40, 52, 52, 52, 25), "");
		check("the reach's last tile is in, the one after is out", (Boolean) shadowChunk.invoke(null, 76, 52, 52, 52, 25)
			&& !(Boolean) shadowChunk.invoke(null, 77, 52, 52, 52, 25), "");

		String src = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(System.getProperty("client.root"),
			"src/gpu/java/jagex2/client/plugin/builtin/GpuScene.java")), "UTF-8");
		int from = src.indexOf("private void shadowPass(Frame f, HdLight light, float[] lightDir) {");
		int to = src.indexOf("\n\t}\n", from);
		// the code only: its comments are allowed to talk about f.reach
		String pass = from < 0 || to < 0 ? "" : src.substring(from, to).replaceAll("//[^\\n]*", "");
		check("the shadow pass is in GpuScene", pass.length() > 0, "");
		check("its sun's view is sized by shadowReach of the game's reach", pass.contains("int sunReach = shadowReach(f.gameReach);")
			&& pass.contains("lightMatrix(this.lightMatrix, lightDir, f.camX, f.camY, f.camZ, sunReach);"), "");
		check("it culls to that reach, not the extended one", pass.contains("f.camZ >> 7, sunReach, 3);") && !pass.contains("f.reach"), "");
		check("and draws only the chunks inside it", pass.contains("!f.shadowNear[k]") && !pass.contains("!f.near[k]"), "");
		int kept = src.indexOf("out.gameReach = reach;"), added = src.indexOf("reach += farMargin;");
		check("the frame keeps the game's reach before the far margin is added", kept > 0 && added > kept, kept + " < " + added);
	}

	static float[] apply(float[] m, float x, float y, float z) {
		float[] out = new float[3];
		for (int r = 0; r < 3; r++) {
			out[r] = m[r] * x + m[4 + r] * y + m[8 + r] * z + m[12 + r];
		}
		return out;
	}

	/**
	 * THE SETTINGS FROM RUNELITE'S GPU PLUGIN AND 117HD (30 Nov 2026): each in the shader where it acts,
	 * at its default, and each setting reaching the scene's light as the shader takes it.
	 */
	static void looks(String f, String fhd, Class<?> hdPlugin, Object plugin) throws Exception {
		check("colour blindness corrects the plain and the HD picture, HD's after its grading",
			f.contains("  colour.rgb = colourBlind(colour.rgb);\n") && fhd.contains("  colour.rgb = colourBlind(hdGrade(colour.rgb));\n")
				&& f.contains("if (colourBlindMode == 1) L = 2.02344 * M - 2.52581 * S;")
				&& f.contains("else if (colourBlindMode == 2) M = 0.494207 * L + 1.24827 * S;")
				&& f.contains("else S = -0.395913 * L + 0.801109 * M;"), "");
		check("banding is smoothed in the plain picture, and in HD only where the game's own colour is drawn",
			f.contains("    colour.rgb = unband(colour.rgb, shade);\n  } else {\n")
				&& fhd.contains("      colour.rgb = unband(colour.rgb, shade);\n    }\n")
				&& !fhd.contains("    }\n    colour.rgb = unband(colour.rgb, shade);\n"), "");
		check("shadow filtering: smooth 3 x 3, soft 5 x 5 and wider, pixelated one sample",
			fhd.contains("int r = shadowFilter == 2 ? 0 : shadowFilter == 1 ? 2 : 1;") && fhd.contains("return lit / float((2 * r + 1) * (2 * r + 1));"), "");
		check("flat shading lights by each face's own facing", fhd.contains("vec3 n = hdNormal();") && fhd.contains("cross(dFdx(world), dFdy(world))"), "");
		check("glare and water reflections reach the water's glint and polish's shine",
			fhd.contains("sunShadow() * glare * float(waterReflections);") && fhd.contains("pow(max(dot(reflect(-sunDir, n), eye), 0.0), 24.0) * sunShadow() * glare;"), "");
		check("saturation, contrast and the colour filter grade HD's picture",
			fhd.contains("c = mix(vec3(y), c, saturation);") && fhd.contains("c = (c - 0.5) * contrast + 0.5;") && fhd.contains("if (colourFilter == 1)"), "");

		Class<?> gp = Class.forName("jagex2.client.plugin.builtin.GpuPlugin");
		Method lookOf = gp.getDeclaredMethod("look", boolean.class, String.class, int.class);
		lookOf.setAccessible(true);
		Object deut = lookOf.invoke(null, true, "Deuteranopia", 60);
		check("the GPU plugin's colour blindness reaches the scene (Deuteranopia at 60 -> mode 2, 0.6)",
			Integer.valueOf(2).equals(field(deut, "colourBlind")) && Float.valueOf(0.6f).equals(field(deut, "colourBlindStrength"))
				&& Boolean.TRUE.equals(field(deut, "smoothBanding")), "");
		Constructor<?> makeGpu = gp.getDeclaredConstructor();
		makeGpu.setAccessible(true);
		Object gpu = makeGpu.newInstance();
		check("and it is off by default, banding the game's own", "None".equals(gp.getDeclaredField("colourBlindness").get(gpu))
			&& !gp.getDeclaredField("smoothBanding").getBoolean(gpu), "");

		// HD's: set each, apply, and read the light the scene gets
		hdPlugin.getDeclaredField("shadowFiltering").set(plugin, "Soft");
		hdPlugin.getDeclaredField("terrainShadows").setBoolean(plugin, false);
		hdPlugin.getDeclaredField("fogMode").set(plugin, "Static");
		hdPlugin.getDeclaredField("overrideSky").setBoolean(plugin, true);
		hdPlugin.getDeclaredField("saturation").setInt(plugin, 50);
		hdPlugin.getDeclaredField("colourFilter").set(plugin, "Sepia");
		hdPlugin.getDeclaredField("anisotropicFiltering").setInt(plugin, 40);
		hdPlugin.getDeclaredField("glare").setInt(plugin, 30);
		Method apply = hdPlugin.getDeclaredMethod("apply");
		apply.setAccessible(true);
		apply.invoke(plugin);
		Object light = staticField("hd");
		check("HD's settings reach the scene's light (soft 1, no terrain shadows, static fog, sky overridden, saturation 0.5,"
			+ " sepia 2, anisotropy held to 16, glare 0.3)",
			Integer.valueOf(1).equals(field(light, "shadowFilter")) && Boolean.FALSE.equals(field(light, "terrainShadows"))
				&& Boolean.TRUE.equals(field(light, "staticFog")) && Boolean.TRUE.equals(field(light, "overrideSky"))
				&& Float.valueOf(0.5f).equals(field(light, "saturation")) && Integer.valueOf(2).equals(field(light, "colourFilter"))
				&& Integer.valueOf(16).equals(field(light, "anisotropy")) && Float.valueOf(0.3f).equals(field(light, "glare")), "");
	}

	/**
	 * WIND AND PASSERS-BY: a mostly green ground decoration is a plant, and its plain faces carry each
	 * corner's height above its root, which the shader bends by - the root not at all.
	 */
	static void wind(String vhd) throws Exception {
		Class<?> gs = Class.forName("jagex2.client.plugin.builtin.GpuScene");
		Method isPlant = gs.getDeclaredMethod("isPlant", Model.class);
		isPlant.setAccessible(true);
		int green = (16 << 10) | (5 << 7) | 40, grey = (0 << 10) | (0 << 7) | 60;
		int[] greens = new int[12], greys = new int[12];
		java.util.Arrays.fill(greens, green);
		java.util.Arrays.fill(greys, grey);
		Model grass = HdDataTest.cube(greens.clone()), rock = HdDataTest.cube(greys.clone());
		grass.faceColourUnlit = greens;
		rock.faceColourUnlit = greys;
		check("a green ground decoration is a plant, a grey one (a rock) is not",
			Boolean.TRUE.equals(isPlant.invoke(null, grass)) && Boolean.FALSE.equals(isPlant.invoke(null, rock)), "");
		// the cube's base is at y 0 and its top 240 up: placed as a ground decoration, its plain faces
		// carry 0 at the root and 240 at the top in P
		grass.calculateNormals(64, 768, -50, -10, -50, true);
		Class<?> targetClass = Class.forName("jagex2.client.plugin.builtin.GpuScene$Target");
		Constructor<?> makeTarget = targetClass.getDeclaredConstructor();
		makeTarget.setAccessible(true);
		Object t = makeTarget.newInstance();
		Method model = gs.getDeclaredMethod("model", targetClass, int.class, jagex2.dash3d.ModelSource.class, int.class, int.class, int.class, int.class);
		model.setAccessible(true);
		model.invoke(null, t, (Integer) staticField("LAYER_GROUND_DECOR"), grass, 0, 6400, 0, 6400);
		Object mesh = field(t, "solid");
		float[] v = (float[]) field(mesh, "v");
		int n = (Integer) field(mesh, "n");
		java.util.Set<Integer> heights = new java.util.TreeSet<Integer>();
		boolean rootStill = true;
		for (int i = 0; i + 24 <= n; i += 24) {
			for (int k = 10; k <= 12; k++) {
				heights.add(Math.round(v[i + k]));
			}
		}
		check("a plant's plain faces carry their corners' heights above the root (0 at the root, 240 at the top)",
			heights.contains(0) && heights.contains(240) && heights.size() == 2, "heights " + heights);
		Object rocks = makeTarget.newInstance();
		rock.calculateNormals(64, 768, -50, -10, -50, true);
		model.invoke(null, rocks, (Integer) staticField("LAYER_GROUND_DECOR"), rock, 0, 6400, 0, 6400);
		float[] rv = (float[]) field(field(rocks, "solid"), "v");
		int rn = (Integer) field(field(rocks, "solid"), "n");
		boolean none = rn > 0;
		for (int i = 0; i + 24 <= rn; i += 24) {
			none &= rv[i + 10] == 0f && rv[i + 11] == 0f && rv[i + 12] == 0f;
		}
		check("and a rock carries none, so the wind leaves it be", none, "");
		check("the shader bends a plant's corner by its own height (the triangle's corner), a leaf a little, and pushes grass from passers-by",
			vhd.contains("float h = t < 0 ? min(corner == 0 ? tp.x : corner == 1 ? tp.y : tp.z, 96.0) : 0.0;")
				&& vhd.contains("if (h > 0.0) off += gust * h * 0.09;") && vhd.contains("else if (leaf) off += gust * 3.0;")
				&& vhd.contains("off += away / dist * (1.0 - dist / 96.0) * h * 0.45;")
				&& vhd.contains("  vec3 d = hdWind(pos) - vec3(cam);\n"), "");
		Class<?> hp = Class.forName("jagex2.client.plugin.builtin.HdPlugin");
		Constructor<?> mk = hp.getDeclaredConstructor();
		mk.setAccessible(true);
		Object plugin = mk.newInstance();
		check("a face is a plant's (for the seasons) only when plain with heights above a root - not a player's green shirt",
			vhd.contains("  isPlant = int(look.z) < 0 && tp.x + tp.y + tp.z > 0.0 ? 1 : 0;\n"), "");
		check("Wind and Character displacement are on by default", hp.getDeclaredField("wind").getBoolean(plugin)
			&& hp.getDeclaredField("characterDisplacement").getBoolean(plugin), "");
	}

	/** MODEL TEXTURES, SEASONS AND GROUND FOG. */
	static void seasons(String fhd) throws Exception {
		Class<?> hp = Class.forName("jagex2.client.plugin.builtin.HdPlugin");
		Method season = hp.getDeclaredMethod("season", String.class, int.class);
		season.setAccessible(true);
		int[] auto = new int[12];
		for (int m = 0; m < 12; m++) {
			auto[m] = (Integer) season.invoke(null, "Automatic", m);
		}
		check("seasons: Summer, Autumn and Winter as asked; Automatic by the month (autumn Sep-Nov, winter Dec-Feb) "
			+ java.util.Arrays.toString(auto),
			(Integer) season.invoke(null, "Summer", 11) == 0 && (Integer) season.invoke(null, "Autumn", 5) == 1
				&& (Integer) season.invoke(null, "Winter", 5) == 2
				&& java.util.Arrays.equals(auto, new int[] { 2, 2, 0, 0, 0, 0, 0, 0, 1, 1, 1, 2 }), "");
		Constructor<?> mk = hp.getDeclaredConstructor();
		mk.setAccessible(true);
		Object plugin = mk.newInstance();
		check("the seasonal theme is Summer (the game's own look) and ground fog on, by default",
			"Summer".equals(hp.getDeclaredField("seasonalTheme").get(plugin)) && hp.getDeclaredField("groundFog").getBoolean(plugin), "");
		check("a plain model's grey takes rock's detail and its brown a neutral wear, laid on from the side it faces, with Model textures",
			fhd.contains("else if (hdTexturesOn == 1 && isGround == 0) colour.rgb = hdModelDetail(colour.rgb, unlitColour);")
				&& fhd.contains("stone * texture(hdTextures, vec3(uv, base + 5.0)).r + wood * texture(hdTextures, vec3(uv, base + 6.0)).r")
				&& fhd.contains("vec2 uv = an.y >= max(an.x, an.z) ? world.xz : an.x > an.z ? world.zy : world.xy;"), "");
		check("the seasons reach the ground, plants (not a player's green shirt), leaves and (in winter) roofs",
			fhd.contains("if (season > 0 && isGround == 1) colour.rgb = hdSeasonGround(colour.rgb, unlitColour);")
				&& fhd.contains("else if (season > 0 && isPlant == 1) colour.rgb = hdSeasonPlant(colour.rgb);")
				&& fhd.contains(") return hdSeasonPlant(lit);") && fhd.contains("if (season == 2 && ("), "");
		check("ground fog lies below the ground about the camera, thicker with distance",
			fhd.contains("* clamp((world.y - (feetY - 160.0)) / 200.0, 0.0, 1.0) * smoothstep(3.0, 20.0, tiles));"), "");
		float[][] areas = (float[][]) staticField("AREAS");
		check("Morytania has the thickest ground fog, the Wilderness some, the desert none",
			areas[0][10] == 1f && areas[1][10] == 0.5f && areas[2][10] == 0f, "");
	}

	/**
	 * LIGHTS THAT MOVE: a spell's kind by its spot animation (from the content's names), an NPC's by
	 * its name (whole words), and the frame's lights taking them in with the locs'.
	 */
	static void movingLights() throws Exception {
		Class<?> sal = Class.forName("jagex2.client.plugin.builtin.SpotAnimLights");
		Method of = sal.getDeclaredMethod("of", int.class);
		of.setAccessible(true);
		float[] fire = (float[]) of.invoke(null, 100), ice = (float[]) of.invoke(null, 16), tele = (float[]) of.invoke(null, 111);
		check("Fire Strike's projectile gives a fire's light, an ice arrow ice's, a teleport its own; Wind Strike and Telegrab none",
			fire != null && fire[1] > fire[3] && ice != null && ice[3] > ice[1] && tele != null && of.invoke(null, 91) == null
				&& of.invoke(null, 142) == null && of.invoke(null, -1) == null && of.invoke(null, 99999) == null, "");
		Class<?> gs = Class.forName("jagex2.client.plugin.builtin.GpuScene");
		Method npc = gs.getDeclaredMethod("npcLight", String.class);
		npc.setAccessible(true);
		float[] giant = (float[]) npc.invoke(null, "Fire giant"), ghost = (float[]) npc.invoke(null, "Ghost");
		check("a fire giant glows like fire and a ghost pale blue; a giant spider and a 'Firefly' (not the word fire) do not",
			giant != null && giant[1] > giant[3] && ghost != null && ghost[3] > ghost[1] && npc.invoke(null, "Giant spider") == null
				&& npc.invoke(null, "Firefly") == null && npc.invoke(null, (Object) null) == null, "");
		Constructor<?> make = gs.getDeclaredConstructor();
		make.setAccessible(true);
		Object gpu = make.newInstance();
		@SuppressWarnings("unchecked")
		java.util.List<float[]> dynamic = (java.util.List<float[]>) field(gpu, "dynamic");
		dynamic.add(new float[] { 640f, -100f, 640f, 384f, 1f, 0.5f, 0.2f, -1f, 0f });
		dynamic.add(new float[] { 640f, -340f, 640f, 384f, 1f, 0.5f, 0.2f, -1f, 2f });
		Class<?> frameClass = Class.forName("jagex2.client.plugin.builtin.GpuScene$Frame");
		Constructor<?> makeFrame = frameClass.getDeclaredConstructor();
		makeFrame.setAccessible(true);
		Object frame = makeFrame.newInstance();
		Method gather = gs.getDeclaredMethod("gatherLights", frameClass, int.class, int.class, int.class);
		gather.setAccessible(true);
		gather.invoke(gpu, frame, 640, 640, 0);
		check("the frame's lights take in a moving light, and not one on a floor that is not drawn",
			Integer.valueOf(1).equals(field(frame, "lightCount")), "count " + field(frame, "lightCount"));
		Class<?> hp = Class.forName("jagex2.client.plugin.builtin.HdPlugin");
		Constructor<?> mk = hp.getDeclaredConstructor();
		mk.setAccessible(true);
		Object plugin = mk.newInstance();
		check("NPC lights and Spell lights are on by default", hp.getDeclaredField("npcLights").getBoolean(plugin)
			&& hp.getDeclaredField("spellLights").getBoolean(plugin), "");
	}

	/**
	 * DAY AND NIGHT: the time of day for each setting, and the light and sky it gives - at noon exactly
	 * the cycle switched off, at midnight the moon, dim and cool, with stars.
	 */
	static void dayNight() throws Exception {
		Class<?> gs = Class.forName("jagex2.client.plugin.builtin.GpuScene");
		Class<?> hp = Class.forName("jagex2.client.plugin.builtin.HdPlugin");
		Method lightFor = hp.getDeclaredMethod("light", int.class, int.class, int.class, int.class, int.class, int.class, int.class);
		lightFor.setAccessible(true);
		Object light = lightFor.invoke(null, 100, 100, 100, 50, 225, 0, 100);
		Method timeOf = gs.getDeclaredMethod("timeOfDay", light.getClass(), long.class, java.util.TimeZone.class);
		Method skyAt = gs.getDeclaredMethod("daySky", light.getClass(), float.class, float[].class);
		timeOf.setAccessible(true);
		skyAt.setAccessible(true);
		java.util.TimeZone utc = java.util.TimeZone.getTimeZone("UTC");
		Field cycle = light.getClass().getDeclaredField("cycle");
		cycle.setAccessible(true);
		check("off: no time of day, so nothing changes", (Float) timeOf.invoke(null, light, 0L, utc) < 0f, "");
		cycle.setInt(light, 1);
		check("default: a day an hour (a quarter past the hour is sunrise)",
			Math.abs((Float) timeOf.invoke(null, light, 15 * 60000L, utc) - 0.25f) < 1e-4f, "");
		cycle.setInt(light, 2);
		check("real time: the clock (18:00 is sunset)", Math.abs((Float) timeOf.invoke(null, light, 18 * 3600000L, utc) - 0.75f) < 1e-4f, "");
		check("in the player's own time zone (16:00 UTC is 18:00, sunset, two hours east)",
			Math.abs((Float) timeOf.invoke(null, light, 16 * 3600000L, java.util.TimeZone.getTimeZone("GMT+02:00")) - 0.75f) < 1e-4f, "");
		cycle.setInt(light, 6);
		check("held at Day: noon", (Float) timeOf.invoke(null, light, 123456789L, utc) == 0.5f, "");
		float[] day = { 0.55f, 0.68f, 0.84f };
		Object noon = skyAt.invoke(null, light, 0.5f, day);
		float[] sunDir = (float[]) field(light, "sunDir");
		float[] towards = (float[]) field(noon, "light"), lm = (float[]) field(noon, "lightMul"), am = (float[]) field(noon, "ambientMul");
		float[] horizon = (float[]) field(noon, "horizon");
		boolean same = true;
		for (int i = 0; i < 3; i++) {
			same &= Math.abs(towards[i] - sunDir[i]) < 1e-3f && Math.abs(lm[i] - 1f) < 1e-3f && Math.abs(am[i] - 1f) < 1e-3f
				&& Math.abs(horizon[i] - day[i]) < 1e-3f;
		}
		check("at noon the sun, its light, the sky light and the fog are those of the cycle switched off", same,
			java.util.Arrays.toString(towards) + " vs " + java.util.Arrays.toString(sunDir));
		Object midnight = skyAt.invoke(null, light, 0f, day);
		float[] night = (float[]) field(midnight, "light"), nm = (float[]) field(midnight, "lightMul");
		float[] na = (float[]) field(midnight, "ambientMul"), nh = (float[]) field(midnight, "horizon");
		check("at midnight the moon is up and lights, dim and cool, under a dark sky full of stars",
			night[1] < 0f && nm[2] > nm[0] && nm[0] < 0.3f && na[0] < 0.5f && nh[0] < 0.1f && (Float) field(midnight, "stars") > 0.99f, "");
		Field nightBright = light.getClass().getDeclaredField("nightBrightness");
		nightBright.setAccessible(true);
		nightBright.setFloat(light, 0f);
		float dark = ((float[]) field(skyAt.invoke(null, light, 0f, day), "ambientMul"))[0];
		nightBright.setFloat(light, 2f);
		float light2 = ((float[]) field(skyAt.invoke(null, light, 0f, day), "ambientMul"))[0];
		nightBright.setFloat(light, 1f);
		check("night brightness lights the night: 0% dark, 200% twice 100% (" + dark + ", " + light2 + ")",
			dark < 1e-3f && Math.abs(light2 - 2f * na[0]) < 1e-3f, "");
		Object sunset = skyAt.invoke(null, light, 0.74f, day);
		float[] sl = (float[]) field(sunset, "lightMul");
		check("at sunset the sun is low and warm", ((float[]) field(sunset, "light"))[1] > -0.2f && sl[0] > sl[2] * 1.5f, "");
		String fs = (String) staticField("FRAGMENT_SKY");
		check("the sky runs the camera's projection backwards to each pixel's line of sight",
			fs.contains("float dy = rot.y * c.y + rot.x * c.z;") && fs.contains("float z1 = rot.y * c.z - rot.x * c.y;")
				&& fs.contains("rot.w * c.x - rot.z * z1") && fs.contains("rot.z * c.x + rot.w * z1"), "");
	}

	/** String.replace finds nothing quietly: each HD part must really be in the HD shader. */
	static void shaders() throws Exception {
		String vhd = (String) staticField("VERTEX_HD"), fhd = (String) staticField("FRAGMENT_HD");
		String v = (String) staticField("VERTEX"), f = (String) staticField("FRAGMENT");
		check("the HD vertex shader passes the normal, unlit colour, shadow and position on",
			!vhd.equals(v) && vhd.contains("in vec3 normal;") && vhd.contains("nrm = normal;") && vhd.contains("unlitColour = int(hd.x);")
				&& vhd.contains("world = pos;"), "");
		check("the HD fragment shader lights the unlit colour", fhd.contains("colour = vec4(hdPalette(clamp(unlitColour, 0, 65535)), 1.0);"), "");
		check("in the game's lightness steps (sand stays gold in the shade), between the nearest two",
			fhd.contains("float lit = clamp(float(hsl & 127) * hdLevel(l) * gameLevel(hsl), 2.0, 126.0);") && fhd.contains("mix(a, b, vanillaBanding == 1 ? 0.0 : fract(lit))"), "");
		check("and lights a texel instead of shading it the game's way",
			fhd.contains("colour = vec4(hdMaterial(hdSample(uv, c)), 1.0);") && fhd.contains("  vec3 lit = hdTexel(rgb);")
				&& fhd.contains("    int s = 0;\n"), "");
		check("and keeps the plain shader's fog and see-through", fhd.contains("fog.y > fog.x") && fhd.contains("colour.a = alpha;"), "");
		check("the plain shaders are untouched by it", !f.contains("hdLight") && !v.contains("unlitColour"), "");
		check("HD's fog fades into the sky's colour, not to black",
			fhd.contains("colour.rgb = mix(colour.rgb, fogColour, clamp((tiles - fog.x) / (fog.y - fog.x), 0.0, 1.0));")
				&& !fhd.contains("colour.rgb *= 1.0 - clamp((tiles - fog.x)"), "");
		check("water (texture " + staticField("WATER_TEXTURE") + ") catches the sun's glint and the sky",
			fhd.contains("if (tex == 1 || tex == 17 || tex == 24 || tex == 25) return hdWater(lit);") && fhd.contains("reflect(-sunDir, n)"), "");
		// MATERIALS (phase 4): lava gives its own light, lava crust's cracks glow, polish shines, and
		// a texture is smoothed between its texels - but a hole is still the nearest texel's.
		check("lava, the fire cape's lava and the imbue sparkle show their own colour in any light",
			fhd.contains("if (tex == 31 || tex == 40 || tex == 51) return rgb;"), "");
		// THE FIRE CAPE (owner, 14 Dec 2026: "fire cape model looks awful in HD"): its texture, 40, is
		// called jungleleaf4 in the pack and was on the leaf list, so the wind tore the cape apart on a
		// player's back and winter frosted it. It is lava, and no plant uses it.
		int[] leaves = (int[]) staticField("LEAF_TEXTURES");
		boolean capeIsLeaf = false;
		for (int t : leaves) {
			capeIsLeaf |= t == (Integer) staticField("FIRE_CAPE_TEXTURE");
		}
		String seasonLine = fhd.substring(fhd.lastIndexOf('\n', fhd.indexOf("return hdSeasonPlant(lit);")), fhd.indexOf("return hdSeasonPlant(lit);"));
		String leafLine = vhd.substring(vhd.indexOf("bool leaf = "), vhd.indexOf(';', vhd.indexOf("bool leaf = ")));
		check("the fire cape's texture is not a leaf, so the wind and the seasons leave it be (" + leafLine.trim() + ")",
			!capeIsLeaf && leafLine.contains("t == 8") && !leafLine.contains("t == 40 ") && !leafLine.endsWith("t == 40")
				&& seasonLine.contains("tex == 8") && !seasonLine.contains("tex == 40 ") && !seasonLine.contains("tex == 40)")
				&& (Integer) staticField("FIRE_CAPE_TEXTURE") == 40, "");
		// THE INFERNAL CAPE: a crack is red over blue, so the yellow-hot middle of one glows with its
		// red edges (red over green and blue lit the yellow like the rock, and it came out olive).
		check("lava crust's cracks glow - red, orange and yellow - and its rock takes the light",
			fhd.contains("if (tex == 50) lit = mix(lit, rgb, smoothstep(0.15, 0.45, rgb.r - rgb.b));"), "");
		check("railings, marble and chain mail catch a shine from the sun",
			fhd.contains("if (tex == 12 || tex == 15 || tex == 37) return hdShine(lit);") && fhd.contains("pow(max(dot(reflect(-sunDir, n), eye), 0.0), 24.0)"), "");
		check("smoothing blends the four nearest texels, leaving out holes",
			fhd.contains("if (smoothTextures == 0) return hdRgb(nearest);") && fhd.contains("if (c != 0u) {") && fhd.contains("sum / total"), "");
		check("and a hole is still decided by the nearest texel, so every edge stays where the game has it",
			fhd.contains("    if (c == 0u) discard;\n") && fhd.indexOf("    if (c == 0u) discard;\n") < fhd.indexOf("hdMaterial(hdSample(uv, c))"), "");
		Class<?> hdPlugin = Class.forName("jagex2.client.plugin.builtin.HdPlugin");
		Constructor<?> makePlugin = hdPlugin.getDeclaredConstructor();
		makePlugin.setAccessible(true);
		Object plugin = makePlugin.newInstance();
		Method lightFor = hdPlugin.getDeclaredMethod("light", int.class, int.class, int.class, int.class, int.class, int.class, int.class);
		lightFor.setAccessible(true);
		Object smoothDefault = lightFor.invoke(null, 100, 100, 100, 50, 225, 0, 100);
		Field pluginSmooth = hdPlugin.getDeclaredField("smoothTextures");
		Field lightSmooth = smoothDefault.getClass().getDeclaredField("smoothTextures");
		lightSmooth.setAccessible(true);
		check("Smooth textures is on by default", pluginSmooth.getBoolean(plugin) && lightSmooth.getBoolean(smoothDefault), "");
		// THE HD TEXTURES: CC0 materials, each in the client at 256 x 256, each named in the notice with
		// where it came from; the shader takes one only for its own game texture, the holes are still
		// the game's, and the setting is off unless the player turns it on.
		int[] hdIds = (int[]) staticField("HD_TEXTURE_IDS");
		String[] hdFiles = (String[]) staticField("HD_TEXTURE_FILES");
		String notice = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(System.getProperty("client.root"), "src/main/resources/deathplateau/hd/textures/NOTICE.txt")), "UTF-8");
		String[] groundFiles = (String[]) staticField("HD_GROUND_FILES");
		java.util.List<String> allFiles = new java.util.ArrayList<String>(java.util.Arrays.asList(hdFiles));
		allFiles.addAll(java.util.Arrays.asList(groundFiles));
		java.util.List<String> badFiles = new java.util.ArrayList<String>();
		for (String name : allFiles) {
			java.io.File file = new java.io.File(System.getProperty("client.root"), "src/main/resources/deathplateau/hd/textures/" + name + ".jpg");
			java.awt.image.BufferedImage im = file.isFile() ? javax.imageio.ImageIO.read(file) : null;
			if (im == null || im.getWidth() != 256 || im.getHeight() != 256 || !notice.contains(name + ".jpg")) {
				badFiles.add(name);
			}
		}
		check("every HD texture is in the client, 256 x 256, and in the notice (" + allFiles.size() + ")",
			hdIds.length == hdFiles.length && hdFiles.length > 0 && badFiles.isEmpty(), "bad " + badFiles);
		// The game's own names for those ids (DeathPlateau-Content pack/texture.pack), so each HD texture
		// stands in for the texture it was tinted to.
		java.util.Map<Integer, String> gameNames = new java.util.HashMap<Integer, String>();
		String[] packed = { "2=wall", "5=darkwood", "6=roof", "15=marble", "16=wood2", "18=thatched", "19=cargonet",
			"31=lava", "32=bark", "43=stone_tiles", "46=pebblefloor", "47=rockwall", "49=canvas" };
		for (String line : packed) {
			gameNames.put(Integer.valueOf(line.substring(0, line.indexOf('='))), line.substring(line.indexOf('=') + 1));
		}
		boolean named = true;
		for (int i = 0; i < hdIds.length; i++) {
			named &= hdFiles[i].equals(gameNames.get(Integer.valueOf(hdIds[i])));
		}
		check("each HD texture is for the game texture of its own name", named, "");
		check("the notice gives each one's source and licence, and 117HD's BSD licence in full as it asks",
			notice.contains("CC0 1.0 Universal") && notice.contains("ambientcg.com") && notice.contains("BSD 2-Clause License")
				&& notice.contains("Copyright (c) 2021, 117") && notice.contains("Redistributions in binary form must reproduce"), "");
		check("the ground's detail is picked by its colour and multiplied into it, only with the setting on",
			fhd.contains("if (groundTexturesOn == 1 && isGround == 1) colour.rgb = hdGround(colour.rgb, unlitColour);")
				&& fhd.contains("return clamp(c * mix(1.0, d * 2.0, 0.6), 0.0, 1.0);")
				&& fhd.split(java.util.regex.Pattern.quote("float base = " + hdFiles.length + ".0;"), -1).length == 4, "");
		boolean mapped = true;
		for (int i = 0; i < hdIds.length; i++) {
			mapped &= fhd.contains("  if (t == " + hdIds[i] + ") return " + i + ";\n");
		}
		check("the shader takes each HD texture for its own game texture only", mapped && fhd.contains("  return -1;\n}"), "");
		check("an HD texture only where the setting is on, and before the game's own",
			fhd.contains("int layer = hdTexturesOn == 1 ? hdLayerOf(tex) : -1;")
				&& fhd.indexOf("if (layer >= 0) return texture(hdTextures") < fhd.indexOf("if (smoothTextures == 0) return hdRgb(nearest);"), "");
		// NORMAL MAPS: those that have one, 256 x 256 and in the notice; the shader tilts the normal
		// along the texture's own across and down, and the ground's by its blend of kinds
		String[] bumpy = { "wall", "roof", "wood2", "thatched", "cargonet", "bark", "stone_tiles", "pebblefloor", "rockwall",
			"ground_dirt", "ground_sand", "ground_snow", "ground_gravel" };
		java.util.List<String> badBumps = new java.util.ArrayList<String>();
		for (String name : bumpy) {
			java.io.File file = new java.io.File(System.getProperty("client.root"), "src/main/resources/deathplateau/hd/textures/" + name + "_n.png");
			java.awt.image.BufferedImage im = file.isFile() ? javax.imageio.ImageIO.read(file) : null;
			if (im == null || im.getWidth() != 256 || im.getHeight() != 256 || !notice.contains(name + "_n.png")) {
				badBumps.add(name);
			}
		}
		check("every normal map is in the client, 256 x 256, and in the notice (" + bumpy.length + ")", badBumps.isEmpty(), "bad " + badBumps);
		check("a texture's normal map tilts the face's normal along the texture's across and down (its top is down's opposite)",
			fhd.split(java.util.regex.Pattern.quote("hdBump = normalize(across * t.x - down * t.y + n * t.z);"), -1).length == 3
				&& fhd.contains("vec3 f = fm - fp, g = fn - fp;")
				&& fhd.contains("if (dot(hdBump, hdBump) > 0.0) return hdBump;"), "");
		check("the ground's bumps come before its light, only with ground textures and normal mapping on",
			fhd.indexOf("if (groundTexturesOn == 1 && normalMapping == 1 && isGround == 1) hdGroundBump(unlitColour);")
				< fhd.indexOf("colour = vec4(hdPalette(clamp(unlitColour, 0, 65535)), 1.0);") && fhd.contains("hdGroundBump(unlitColour);"), "");
		check("normal mapping is on by default", hdPlugin.getDeclaredField("normalMapping").getBoolean(plugin), "");
		Field pluginHdTex = hdPlugin.getDeclaredField("hdTextures");
		Field pluginGroundTex = hdPlugin.getDeclaredField("groundTextures");
		check("model and ground textures are on by default (the owner tried them: \"everything looks good\")",
			pluginHdTex.getBoolean(plugin) && pluginGroundTex.getBoolean(plugin), "");
		looks(f, fhd, hdPlugin, plugin);
		dayNight();
		movingLights();
		wind((String) staticField("VERTEX_HD"));
		seasons((String) staticField("FRAGMENT_HD"));
		check("and its surface ripples, so the open sea's glint breaks up across it instead of one spot",
			fhd.contains("vec3 n = hdRipple(") && fhd.contains("time * 1.3") && fhd.contains("0.06 * pow(toward, 10.0)"), "");
		// A uniform used but not declared stops the HD shader compiling, and HD falls back to plain
		// GPU without a word on screen - the ripples' first try used the camera undeclared.
		java.util.List<String> undeclared = new java.util.ArrayList<String>();
		java.util.regex.Matcher u = java.util.regex.Pattern.compile("uniform \\w+ (\\w+)").matcher(vhd);
		while (u.find()) {
			String name = u.group(1);
			boolean used = java.util.regex.Pattern.compile("\\b" + name + "\\b").matcher(fhd).find();
			if (used && !fhd.contains(" " + name + ";") && !fhd.contains(" " + name + "[")) {
				undeclared.add(name);
			}
		}
		check("every vertex-shader uniform the HD fragment shader uses is declared in it too", undeclared.isEmpty(), "undeclared " + undeclared);
		check("the ground's baked loc shadow always darkens the sky's light (a room's floor by its walls and furniture)",
			fhd.contains("return ambientColour * occluded * shape + sunColour * sun * baked + pointLights(n);"), "");
		check("each colour keeps a share of the game's own shading (its baked lightness over its unlit one)",
			fhd.contains("float baked = shade - float(hsl & 0xFF80);") && fhd.contains("* hdLevel(l) * gameLevel(hsl)"), "");
		check("and each texel the game's shading steps", fhd.contains("vec3 l = hdLightAt() * gameTexel();"), "");
		check("a model's sky light comes from a side, so it keeps its shape out of the sun; the ground's stays even",
			fhd.contains("float shape = isGround == 1 ? 1.0 :") && fhd.contains("ambientColour * occluded * shape"), "");
		String shadow = (String) staticField("FRAGMENT_SHADOW");
		check("the gaps in a textured face (between leaves, between slats) cast no shadow",
			shadow.contains("if (texelFetch(texels, ivec3(p, tex), 0).r == 0u) discard;"), "");
	}

	/** The HD plugin's settings and the light they make. */
	static void plugin() throws Exception {
		Class<?> hp = Class.forName("jagex2.client.plugin.builtin.HdPlugin");
		Method size = hp.getDeclaredMethod("shadowSize", String.class);
		size.setAccessible(true);
		check("shadows Off, Low, Medium, High are none, 1024, 2048, 4096 texels",
			(Integer) size.invoke(null, "Off") == 0 && (Integer) size.invoke(null, "Low") == 1024
				&& (Integer) size.invoke(null, "Medium") == 2048 && (Integer) size.invoke(null, "High") == 4096, "");
		Method light = hp.getDeclaredMethod("light", int.class, int.class, int.class, int.class, int.class, int.class, int.class);
		light.setAccessible(true);
		Object noon = light.invoke(null, 100, 100, 100, 90, 225, 2048, 100);
		float[] dir = (float[]) get(noon, "sunDir");
		check("a sun 90 degrees up is straight overhead (-y)", dir[1] < -0.999f, dir[0] + "," + dir[1] + "," + dir[2]);
		Object usual = light.invoke(null, 100, 100, 100, 50, 225, 0, 100);
		float[] d = (float[]) get(usual, "sunDir");
		check("direction 225 is the side the game's own light comes from (-x, -z)", d[0] < 0 && d[2] < 0 && Math.abs(d[0] - d[2]) < 1e-4,
			d[0] + "," + d[2]);
		Object bright = light.invoke(null, 200, 100, 100, 50, 225, 0, 100);
		check("brightness 200 is twice 100", Math.abs((Float) get(bright, "brightness") - 2f * (Float) get(usual, "brightness")) < 1e-5, "");
		check("the shadow quality goes with the light", (Integer) get(noon, "shadowSize") == 2048 && (Integer) get(usual, "shadowSize") == 0, "");
	}

	/**
	 * POINT LIGHTS (phase 2): which locs give light, by whole words in their names, and which reach
	 * the frame - the nearest MAX_LIGHTS to the camera, none from a floor that is not drawn.
	 */
	static void lights() throws Exception {
		Method kind = gs.getDeclaredMethod("lightKind", String.class);
		kind.setAccessible(true);
		String[] lit = { "Torch", "Wall torch", "Fire", "Fireplace", "Candles", "Chandelier", "Lamp", "Furnace", "Cooking range", "Brazier" };
		String[] dark = { "Grange", "Fireproof chest", "Candlemaker", "Table", "Rangefinder", null };
		boolean allLit = true, noneDark = true;
		String wrong = "";
		for (String n : lit) {
			if (kind.invoke(null, n) == null) {
				allLit = false;
				wrong += " " + n;
			}
		}
		for (String n : dark) {
			if (kind.invoke(null, n) != null) {
				noneDark = false;
				wrong += " " + n;
			}
		}
		check("torches, fires, candles, lamps, furnaces and ranges give light", allLit, wrong);
		check("and only whole words count (a Grange is not a range)", noneDark, wrong);
		float[] fire = (float[]) kind.invoke(null, "Fire"), lamp = (float[]) kind.invoke(null, "Lamp");
		check("a fire flickers and a lamp does not", fire[4] > 0 && lamp[4] == 0, "");

		Constructor<?> make = gs.getDeclaredConstructor();
		make.setAccessible(true);
		Object gpu = make.newInstance();
		Object[] chunks = (Object[]) get(gpu, "chunks");
		int per = (Integer) staticField("LIGHT"), max = (Integer) staticField("MAX_LIGHTS");
		// forty lights in a row on the near chunk, one upstairs
		Object c = chunks[6 * 13 + 6];
		Field near = c.getClass().getDeclaredField("near");
		near.setAccessible(true);
		near.setBoolean(c, true);
		@SuppressWarnings("unchecked")
		java.util.List<float[]> list = (java.util.List<float[]>) get(c, "lights");
		for (int i = 0; i < 40; i++) {
			list.add(new float[] { 6410 + i * 10, -100, 6400, 512, 1, 0.5f, 0.2f, -1, 0 });
		}
		list.add(new float[] { 6401, -100, 6400, 512, 1, 1, 1, -1, 2 });
		Field loX = gs.getDeclaredField("loX"), hiX = gs.getDeclaredField("hiX"), loZ = gs.getDeclaredField("loZ"), hiZ = gs.getDeclaredField("hiZ");
		for (Field fl : new Field[] { loX, hiX, loZ, hiZ }) {
			fl.setAccessible(true);
		}
		loX.setInt(gpu, 0);
		loZ.setInt(gpu, 0);
		hiX.setInt(gpu, 104);
		hiZ.setInt(gpu, 104);
		Class<?> frameClass = Class.forName("jagex2.client.plugin.builtin.GpuScene$Frame");
		Constructor<?> makeFrame = frameClass.getDeclaredConstructor();
		makeFrame.setAccessible(true);
		Object frame = makeFrame.newInstance();
		Method gather = gs.getDeclaredMethod("gatherLights", frameClass, int.class, int.class, int.class);
		gather.setAccessible(true);
		gather.invoke(gpu, frame, 6400, 6400, 0);
		int count = (Integer) get(frame, "lightCount");
		float[] got = (float[]) get(frame, "lights");
		float farthest = 0;
		boolean upstairs = false;
		for (int i = 0; i < count; i++) {
			farthest = Math.max(farthest, got[i * per] - 6400);
			upstairs |= got[i * per + 8] > 0;
		}
		check("a frame takes the " + max + " lights nearest the camera (" + count + ", the farthest " + farthest + " out)",
			count == max && farthest == max * 10, "");
		check("and none from a floor that is not drawn", !upstairs, "");
		gather.invoke(gpu, frame, 6400, 6400, 3);
		got = (float[]) get(frame, "lights");
		check("with the floor drawn, its lamp is the nearest", got[8] == 2, "level of the first " + got[8]);

		String fhd = (String) staticField("FRAGMENT_HD");
		check("the HD shader adds the point lights to the sun and the sky", fhd.contains("+ sunColour * sun * baked + pointLights(n);"), "");

		// UNDERGROUND (phase 3): the Barrows crypts are at world z 9600-9800, Lumbridge at 3200.
		Method under = gs.getDeclaredMethod("underground", int.class, int.class);
		under.setAccessible(true);
		check("the Barrows crypt is underground and Lumbridge is not",
			(Boolean) under.invoke(null, 9648, 50 * 128) && !(Boolean) under.invoke(null, 3168, 50 * 128), "");
		check("underground starts at world z 6400", (Boolean) under.invoke(null, 6352, 48 * 128) && !(Boolean) under.invoke(null, 6352, 47 * 128), "");
		check("underground the sun's light still comes (without shadows), so cave walls keep their faces",
			(Float) staticField("UNDERGROUND_SUN") > 0.3f, "UNDERGROUND_SUN " + staticField("UNDERGROUND_SUN"));

		// AREAS (phase 3): their own sky and fog.
		Method area = gs.getDeclaredMethod("area", int.class, int.class);
		area.setAccessible(true);
		float[] canifis = (float[]) area.invoke(null, 3495, 3480), lumbridge = (float[]) area.invoke(null, 3222, 3218);
		float[] desert = (float[]) area.invoke(null, 3300, 3100), wilderness = (float[]) area.invoke(null, 3100, 3700);
		check("Canifis is Morytania's grey-green gloom, with more fog", canifis != null && canifis[5] > canifis[6] && canifis[7] >= 12, "");
		check("the desert south of Al Kharid has its haze, the Wilderness its smoke", desert != null && desert[4] > desert[6]
			&& wilderness != null && wilderness != desert, "");
		check("and Lumbridge is the plain day (the HD plugin's own sky)", lumbridge == null, "");
	}

	static Object field(Object o, String name) throws Exception {
		Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(o);
	}

	static Object staticField(String name) throws Exception {
		Field f = gs.getDeclaredField(name);
		f.setAccessible(true);
		return f.get(null);
	}

	static Object get(Object o, String name) throws Exception {
		Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(o);
	}

	static void check(String what, boolean pass, String detail) {
		if (pass) {
			ok++;
			System.out.println("ok    " + what);
		} else {
			bad++;
			System.out.println("FAIL  " + what + (detail.isEmpty() ? "" : "   " + detail));
		}
	}
}
