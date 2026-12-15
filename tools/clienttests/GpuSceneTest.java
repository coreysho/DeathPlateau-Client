// GPU SCENE GROUND (DeathPlateau-Bugs#142): the ground the GPU plugin builds stands where the software
// renderer draws it. Built by hand - no cache, no OpenGL: GpuScene's chunk build is plain Java, and
// its triangles are read straight out of the chunk's ground mesh.
//
// THE BRIDGE. A map square flagged as a bridge (the Lumbridge bridge over the River Lum is one) has
// its walkway on level 1, over the river on level 0. World3D.method276 moves the walkway down into
// level 0's slot so it is drawn with the ground, keeps the river under it as the square's field1402,
// and leaves the walkway's own level in field1383 - which is the level whose heights World3D.draw
// uses for it (method315 with var7 = field1383). The GPU scene used the slot's level, 0, so the
// walkway lay flat at the river's height, under the water: "the bridge walkway disappears and turns
// see-through".
//
// Run by tools/clienttests/run_gpuscenetest.py, with the client jar (LWJGL) on the class path.
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import jagex2.dash3d.World3D;

public class GpuSceneTest {

	static final int WATER = 0;         // level 0's height: the river
	static final int DECK = -300;       // level 1's height: the walkway, 300 above it (y is down)
	static int ok;
	static int bad;

	public static void main(String[] args) throws Exception {
		int[][][] heights = new int[4][105][105];
		for (int x = 0; x < 105; x++) {
			for (int z = 0; z < 105; z++) {
				heights[0][x][z] = WATER;
				heights[1][x][z] = DECK;
			}
		}
		World3D scene = new World3D(heights, 104, 4, 104);
		// THE BRIDGE at 50,50: the river below, the walkway above, then made a bridge as World.build
		// does for a square whose level 1 is flagged 2.
		tile(scene, 0, 50, 50, 8000);
		tile(scene, 1, 50, 50, 9000);
		scene.method276(true, 50, 50);
		// AN UPPER FLOOR at 52,50, no bridge: level 1 stays level 1. The control - drawn at DECK before
		// the fix and after it.
		tile(scene, 0, 52, 50, 8000);
		tile(scene, 1, 52, 50, 9000);

		List<int[]> ground = build(scene, 50 / 8, 50 / 8);
		List<Integer> bridge = heightsAt(ground, 50, 50);
		List<Integer> floor = heightsAt(ground, 52, 50);
		int deck = count(bridge, DECK), river = count(bridge, WATER);
		check("the bridge's walkway is built at its own level's height, above the river (" + deck + " of 6 corners)", deck == 6,
			"heights " + bridge);
		check("and the river under it at level 0's (" + river + " of 6 corners)", river == 6, "heights " + bridge);
		check("a plain upper floor is at its level's height, as ever", count(floor, DECK) == 6 && count(floor, WATER) == 6,
			"heights " + floor);
		// THE GROUND PUSHED BACK in the depth test (GROUND_SINK): its nudge, float 6, is negative, so a
		// model whose feet reach below a slope still shows them (a blue dragon's legs, Taverly).
		Field sinkField = Class.forName("jagex2.client.plugin.builtin.GpuScene").getDeclaredField("GROUND_SINK");
		sinkField.setAccessible(true);
		float sink = sinkField.getFloat(null);
		int low = 0, lowSunk = 0, high = 0, highSunk = 0;
		for (int[] p : ground) {
			boolean sunk = p[3] == Math.round(sink);
			if (p[1] == WATER) {
				low++;
				lowSunk += sunk ? 1 : 0;
			} else if (p[1] == DECK) {
				high++;
				highSunk += sunk ? 1 : 0;
			}
		}
		check("the ground is pushed back in the depth test (" + sink + "), so feet below a slope still show (" + lowSunk + " of "
			+ low + " corners)", sink < -16f && low > 0 && lowSunk == low, "");
		// BUT NOT AN UPPER FLOOR, nor a bridge's walkway: they sit on the tops of the walls and doors
		// below, and pushed back past them those drew through the floor (Lumbridge castle, 30 Nov 2026).
		check("an upper floor and a bridge's walkway are not pushed back (" + highSunk + " of " + high + " corners)",
			high > 0 && highSunk == 0, "");
		// yet still marked as ground (a nudge below 0), so the HD shader lights them as ground, not as
		// a model's side (which took a third off an upstairs floor's sky light)
		int marked = 0;
		for (int[] p : ground) {
			marked += p[4];
		}
		check("every floor, upstairs too, is marked as ground for HD's light (" + marked + " of " + ground.size() + " corners)",
			marked == ground.size() && !ground.isEmpty(), "");

		// A FACE PRIORITY STEP the graphics card can tell apart (PRIORITY_STEP): the star on Lumbridge
		// castle's blue rugs is priority 1 in the rug's own plane, and at 0.01 a step the rug hid it.
		// And no more than the gap between the decoration layers, so priority 11 reorders nothing.
		Class<?> gs = Class.forName("jagex2.client.plugin.builtin.GpuScene");
		Field stepField = gs.getDeclaredField("PRIORITY_STEP");
		Field nudgeField = gs.getDeclaredField("NUDGE");
		stepField.setAccessible(true);
		nudgeField.setAccessible(true);
		float step = stepField.getFloat(null);
		float[] nudges = (float[]) nudgeField.get(null);
		check("a face priority step is big enough to tell coplanar faces apart (" + step + ")", step >= 0.1f, "");
		check("a wall decoration is drawn whole over its wall, as the game paints it: 16 units, the depth of the kitchen's pans ("
			+ nudges[3] + ")", nudges[3] >= 16f && nudges[3] <= 32f, "");
		check("and priority 11 stays under the gap between ground and wall decorations (" + 11 * step + " < "
			+ (nudges[3] - nudges[2]) + ")", 11 * step < nudges[3] - nudges[2], "");
		// A PLAYER'S OR NPC'S face priority is its paint order, and gets the room to be (DeathPlateau-Bugs#190): the
		// skill capes' picture on the back sits about 28 units behind the cape's outer layer, and shows only because the
		// game paints priority 6 over priority 0. At the world's 0.25 a step the picture was gone with the GPU plugin on.
		Method nudgeOf = gs.getDeclaredMethod("priorityNudge", int.class, boolean.class);
		nudgeOf.setAccessible(true);
		float cape = (Float) nudgeOf.invoke(null, 6, true) - (Float) nudgeOf.invoke(null, 0, true);
		check("on an actor, priority 6 beats priority 0 by more than the 28 units the Fishing cape's picture is behind (" + cape + ")",
			cape > 28f, "");
		check("on an actor, priority 9 stays under half a tile, so nobody shows through a wall they stand beside ("
			+ (Float) nudgeOf.invoke(null, 9, true) + ")", (Float) nudgeOf.invoke(null, 9, true) < 64f, "");
		float sorted = (Float) nudgeOf.invoke(null, 10, true);
		check("an actor's depth-sorted buckets 10 and 11 sit in the middle, not above everything (" + sorted + ")",
			sorted == (Float) nudgeOf.invoke(null, 11, true) && sorted > (Float) nudgeOf.invoke(null, 0, true)
				&& sorted < (Float) nudgeOf.invoke(null, 9, true), "");
		check("scenery keeps the world's small step (" + nudgeOf.invoke(null, 6, false) + ")",
			(Float) nudgeOf.invoke(null, 6, false) == 6 * step, "");
		// and a model's face priority reaches its faces: two flat faces, priority 0 and priority 2
		World3D rugScene = new World3D(new int[4][105][105], 104, 4, 104);
		jagex2.dash3d.Model rug = new jagex2.dash3d.Model(0);
		rug.field1195 = 4;
		rug.field1196 = new int[] { -60, 60, 60, -60 };
		rug.field1197 = new int[] { 0, 0, 0, 0 };
		rug.field1198 = new int[] { -60, -60, 60, 60 };
		rug.field1199 = 2;
		rug.field1200 = new int[] { 0, 0 };
		rug.field1201 = new int[] { 1, 2 };
		rug.field1202 = new int[] { 2, 3 };
		rug.faceColour = new int[] { 21140, 9145 };
		rug.field1207 = new int[] { 0, 2 };
		rug.field1212 = new int[0];
		rug.field1213 = new int[0];
		rug.field1214 = new int[0];
		rug.calculateNormals(64, 768, -50, -10, -50, true);
		rugScene.method287(0, 51, 52, 1, 1, 51 * 128 + 64, 52 * 128 + 64, 0, rug, 0, false, 0x77, (byte) 0);
		java.util.Set<Float> faceNudges = new java.util.TreeSet<Float>();
		Object rugChunk = makeAndBuild(rugScene, 6, 6);
		Object rugMesh = get(get(rugChunk, "built"), "solid");
		float[] rv = (float[]) get(rugMesh, "v");
		int rn = (Integer) get(rugMesh, "n");
		Field floatsField = gs.getDeclaredField("FLOATS");
		floatsField.setAccessible(true);
		int stride = floatsField.getInt(null);
		for (int i = 0; i + stride <= rn; i += stride) {
			faceNudges.add(rv[i + 6]);
		}
		check("a model's face priority moves its face nearer by that many steps (nudges " + faceNudges + ")",
			faceNudges.size() == 2 && faceNudges.contains(0f) && faceNudges.contains(2 * step), "");

		// THE TILE PAINT ORDER (TILE_STEP): World3D paints far tiles first, so of two things in all
		// but the same place the nearer tile's shows - the Port Sarim ships' porthole glass, 4 units
		// behind the trim of the hull piece on the next tile (2 priority steps more).
		Field tileField = gs.getDeclaredField("TILE_STEP");
		tileField.setAccessible(true);
		float tileStep = tileField.getFloat(null);
		Field vertexField = gs.getDeclaredField("VERTEX");
		vertexField.setAccessible(true);
		String vertex = (String) vertexField.get(null);
		check("a tile further from the camera is pushed back by TILE_STEP a tile (" + tileStep + ")",
			vertex.contains("- " + tileStep + " * float(max(abs(t.x - reach.x), abs(t.y - reach.y)))"), "");
		check("more than the porthole's 4 units and 2 priority steps, and well under a tile", tileStep > 4f + 2 * step && tileStep <= 16f,
			"TILE_STEP " + tileStep);
		// and only in front of the camera: behind it a push back flung vertices across the screen
		check("a nudge moves only vertices in front of the camera", vertex.contains("depth > max(nudge, 0.0) + 1.0 ?"), "");

		far();
		failures();
		memory(scene);
		distance();
		locAnim();
		nearlyOpaque();
		chunkAlpha();
		sortKeys();
		viewCull();

		System.out.println(ok + " ok, " + bad + " FAIL");
		System.exit(bad == 0 ? 0 : 1);
	}

	/**
	 * EXTENDED MAP LOADING (FarScene): a draw-only scene wider than the game's 104 tiles. World decodes
	 * a tile past 103 there (it used to drop it); the GPU draws its chunks outside the game's scene
	 * only, moved into the game's scene's tiles (west and south of it go negative).
	 */
	static void far() throws Exception {
		int[][][] heights = new int[4][121][121];
		jagex2.dash3d.World wide = new jagex2.dash3d.World(heights, new byte[4][120][120], 120, 120);
		wide.method31(0, 0, new jagex2.io.Packet(new byte[] { 1, 10 }), 0, 110, 0, 5);
		check("a draw-only scene 120 tiles wide keeps a tile at x 110 (height " + heights[0][110][5] + ")", heights[0][110][5] == -80, "");
		int[][][] narrow = new int[4][105][105];
		new jagex2.dash3d.World(narrow, new byte[4][104][104], 104, 104).method31(0, 0, new jagex2.io.Packet(new byte[] { 1, 10 }), 0,
			103, 0, 5);
		check("and the game's own 104 still keeps x 103 as ever", narrow[0][103][5] == -80, "");

		// a far scene 8 tiles wider each side: a tile at its (2, 2) is the game's (-6, -6); its (60, 60)
		// is inside the game's scene and not the far scene's to draw
		int m = 8, size = 104 + 2 * m;
		int[][][] fh = new int[4][size + 1][size + 1];
		World3D far = new World3D(fh, size, 4, size);
		tile(far, 0, 2, 2, 8000);
		tile(far, 0, 60, 60, 8000);
		Class<?> gs = Class.forName("jagex2.client.plugin.builtin.GpuScene");
		Constructor<?> make = gs.getDeclaredConstructor();
		make.setAccessible(true);
		Object gpu = make.newInstance();
		Method prepareFar = gs.getDeclaredMethod("prepareFar", World3D.class, int.class, int.class, int.class, int.class, int.class);
		prepareFar.setAccessible(true);
		prepareFar.invoke(gpu, far, m, 1, 0, 0, 60);
		Object[] chunks = (Object[]) get(gpu, "farChunks");
		int sideChunks = (Integer) staticGet(gs, "FAR_CHUNKS");
		Object corner = chunks[0];
		Object inside = chunks[(60 / 8) * sideChunks + 60 / 8];
		Object mesh = get(get(corner, "built"), "ground");
		float[] v = (float[]) get(mesh, "v");
		int n = (Integer) get(mesh, "n");
		boolean shifted = n > 0;
		for (int i = 0; i + 24 <= n; i += 24) {
			shifted &= v[i] >= -6 * 128 && v[i] <= -5 * 128 && v[i + 2] >= -6 * 128 && v[i + 2] <= -5 * 128 && v[i + 7] == -6 && v[i + 8] == -6;
		}
		check("the far scene's corner chunk is drawn, moved into the game's scene's tiles (-6, -6)",
			Boolean.TRUE.equals(get(corner, "near")) && shifted, n + " floats");
		check("and a far chunk inside the game's scene is not drawn (the game's own is)", Boolean.FALSE.equals(get(inside, "near")), "");
		Class<?> fs = Class.forName("jagex2.client.FarScene");
		Method want = fs.getDeclaredMethod("want", int.class);
		want.invoke(null, 13);
		int a = (Integer) staticGet(fs, "wanted");
		want.invoke(null, 99);
		int b = (Integer) staticGet(fs, "wanted");
		want.invoke(null, 0);
		check("the setting is taken in whole chunks, at most 40 tiles (13 -> " + a + ", 99 -> " + b + ")", a == 8 && b == 40, "");
		Field vertexField = gs.getDeclaredField("VERTEX");
		vertexField.setAccessible(true);
		String vertex = (String) vertexField.get(null);
		check("the shader draws past the game's 104 tiles, out to the far plane at 92 tiles across a diagonal",
			vertex.contains("if (t.x < reach.x - reach.z || t.x >= reach.x + reach.z") && !vertex.contains("min(104")
				&& vertex.contains("F = 32768.0"), "");
	}

	static Object staticGet(Class<?> c, String name) throws Exception {
		Field f = c.getDeclaredField(name);
		f.setAccessible(true);
		return f.get(null);
	}

	/**
	 * WHY DRAWING STOPPED. When the game thread's half of a frame throws - the scene's preparation or
	 * the hand-over - GpuHost lets the presenter go and the game draws in software. A player saw
	 * "GPU: drawing stopped" three times with no reason (30 Nov 2026): GpuHost logged the error and
	 * kept nothing, so the plugin had nothing to say. Now it keeps it, until a new presenter goes in.
	 */
	static void failures() throws Exception {
		Class<?> host = Class.forName("jagex2.client.GpuHost");
		Method sceneDrawn = host.getDeclaredMethod("sceneDrawn", World3D.class, int.class, int.class, int.class, int.class, int.class,
			int.class, int.class, int.class, int.class, int.class, int.class, int.class, int.class, int.class);
		Method present = host.getDeclaredMethod("present", int[].class, int.class, int.class, int.class, int.class, int.class,
			int.class, int.class, int.class);
		sceneDrawn.setAccessible(true);
		present.setAccessible(true);
		World3D scene = new World3D(new int[4][105][105], 104, 4, 104);

		jagex2.client.GpuHost.install(new Throwing("the scene broke", true));
		sceneDrawn.invoke(null, scene, 0, 0, 0, 0, 0, 0, 25, 512, 256, 167, 0, 0, 512, 334);
		Throwable why = jagex2.client.GpuHost.lastFailure();
		check("a scene that throws on the game thread lets the presenter go", !jagex2.client.GpuHost.installed(), "");
		check("and GpuHost keeps why", why != null && "the scene broke".equals(why.getMessage()), "kept: " + why);

		jagex2.client.GpuHost.install(new Throwing("the hand-over broke", false));
		check("a new presenter starts with no reason left over from the last", jagex2.client.GpuHost.lastFailure() == null, "");
		present.invoke(null, new int[4], 2, 2, 0, 0, 2, 2, 2, 2);
		why = jagex2.client.GpuHost.lastFailure();
		check("a hand-over that throws is kept too", !jagex2.client.GpuHost.installed() && why != null
			&& "the hand-over broke".equals(why.getMessage()), "kept: " + why);
	}

	/**
	 * MEMORY (DeathPlateau-Bugs#137): two players on a 32-bit Java 8 - 256 MB in all - ran out the
	 * moment the plugin built its scene, because every chunk's mesh was kept on the Java side after
	 * it was on the graphics card. Uploading needs OpenGL, so this asks the two halves that do not:
	 * a released mesh holds nothing, and a scene told to build again (a second context, whose
	 * buffers are gone with the old one) builds every chunk again on its next frame.
	 */
	static void memory(World3D scene) throws Exception {
		Class<?> gs = Class.forName("jagex2.client.plugin.builtin.GpuScene");
		Class<?> meshClass = Class.forName("jagex2.client.plugin.builtin.GpuScene$Mesh");
		Constructor<?> makeMesh = meshClass.getDeclaredConstructor();
		makeMesh.setAccessible(true);
		Object mesh = makeMesh.newInstance();
		// A VERTEX IN IT FIRST. A new mesh starts empty (#130, 12 Dec), so releasing one that was
		// never filled showed nothing: a release() that kept the floats passed every night after.
		Method put = meshClass.getDeclaredMethod("put", int[].class, float.class, float.class, int.class, float.class, int.class,
			int.class, int.class, int[].class, int[].class, int[].class, float[].class, float.class, float.class);
		put.setAccessible(true);
		put.invoke(mesh, new int[] { 64, 0, 64 }, 0f, 1f, -1, 0f, 0, 0, 0, null, null, null, new float[] { 0f, -1f, 0f }, -1f, 0f);
		int held = ((float[]) get(mesh, "v")).length;
		Method release = meshClass.getDeclaredMethod("release");
		release.setAccessible(true);
		release.invoke(mesh);
		int after = ((float[]) get(mesh, "v")).length;
		check("an uploaded mesh lets go of its floats", held > 0 && after == 0 && (Integer) get(mesh, "n") == 0,
			held + " floats held before release, " + after + " after");

		Constructor<?> make = gs.getDeclaredConstructor();
		make.setAccessible(true);
		Object gpu = make.newInstance();
		Class<?> frameClass = Class.forName("jagex2.client.plugin.builtin.GpuScene$Frame");
		Constructor<?> makeFrame = frameClass.getDeclaredConstructor();
		makeFrame.setAccessible(true);
		Method prepare = gs.getDeclaredMethod("prepare", frameClass, World3D.class, int.class, int.class, int.class, int.class, int.class,
			int.class, int.class, int.class, int.class, int.class, int.class, int.class, int.class, int.class);
		prepare.setAccessible(true);
		Object[] chunks = (Object[]) get(gpu, "chunks");
		Object chunk = chunks[6 * 13 + 6];                  // the bridge's, at 50,50
		prepare.invoke(gpu, makeFrame.newInstance(), scene, 50 * 128, -600, 45 * 128, 0, 300, 3, 25, 512, 256, 167, 0, 0, 512, 334);
		int built = (Integer) get(chunk, "version");
		prepare.invoke(gpu, makeFrame.newInstance(), scene, 50 * 128, -600, 45 * 128, 0, 300, 3, 25, 512, 256, 167, 0, 0, 512, 334);
		check("a chunk is built once and kept while nothing on it changes (" + built + " builds)", built > 0
			&& (Integer) get(chunk, "version") == built, "now " + get(chunk, "version"));
		// AT MOST BUILD_BUDGET CHUNKS A FRAME (#137, #146): a fresh scene builds the nearest first and the
		// rest over the next frames, so their meshes never all sit in memory at once.
		Object fresh = make.newInstance();
		Field rebuiltField = gs.getDeclaredField("rebuilt");
		rebuiltField.setAccessible(true);
		Field budgetField = gs.getDeclaredField("BUILD_BUDGET");
		budgetField.setAccessible(true);
		int budget = budgetField.getInt(null);
		prepare.invoke(fresh, makeFrame.newInstance(), scene, 50 * 128, -600, 45 * 128, 0, 300, 3, 25, 512, 256, 167, 0, 0, 512, 334);
		int first = rebuiltField.getInt(fresh);
		Object[] freshChunks = (Object[]) get(fresh, "chunks");
		check("a fresh scene builds at most " + budget + " chunks in its first frame (" + first + ")", first == budget, "");
		check("the camera's own chunk among them", (Integer) get(freshChunks[6 * 13 + 5], "version") == 1, "");
		int frames = 1, more;
		do {
			prepare.invoke(fresh, makeFrame.newInstance(), scene, 50 * 128, -600, 45 * 128, 0, 300, 3, 25, 512, 256, 167, 0, 0, 512, 334);
			more = rebuiltField.getInt(fresh);
			frames++;
		} while (more > 0 && frames < 50);
		check("and the rest over the next frames (" + frames + " in all), then nothing more", more == 0 && frames > 2 && frames < 20, "");

		Field again = gs.getDeclaredField("rebuildAll");
		again.setAccessible(true);
		again.setBoolean(gpu, true);
		prepare.invoke(gpu, makeFrame.newInstance(), scene, 50 * 128, -600, 45 * 128, 0, 300, 3, 25, 512, 256, 167, 0, 0, 512, 334);
		check("a scene told to build again builds every chunk again on its next frame", (Integer) get(chunk, "version") == built + 1
			&& !again.getBoolean(gpu), "version " + get(chunk, "version") + ", still asked: " + again.getBoolean(gpu));
	}

	/**
	 * DRAW DISTANCE in the GPU plugin's settings: one setting in three places (F9, the Display page,
	 * the plugin). Whichever moved is followed; the game's wins when both did (a settings profile
	 * switched in). No client here, so GpuHost sets DisplaySettings directly, as F9 would.
	 */
	static void distance() throws Exception {
		Class<?> pluginClass = Class.forName("jagex2.client.plugin.builtin.GpuPlugin");
		Object plugin = pluginClass.getDeclaredConstructor().newInstance();
		Method sync = pluginClass.getDeclaredMethod("syncDistance");
		sync.setAccessible(true);
		Field setting = pluginClass.getField("drawDistance");
		jagex2.client.DisplaySettings.setDrawDistance(25);

		sync.invoke(plugin);
		check("the setting starts out showing the game's draw distance", "25".equals(setting.get(plugin)), "shows " + setting.get(plugin));
		jagex2.client.DisplaySettings.setDrawDistance(45);
		sync.invoke(plugin);
		check("F9 (or the Display page) moves it, and the setting follows", "45".equals(setting.get(plugin)), "shows " + setting.get(plugin));
		setting.set(plugin, "35");
		sync.invoke(plugin);
		check("choosing 35 in the plugin's settings sets the game to 35", jagex2.client.DisplaySettings.drawDistance() == 35,
			"game at " + jagex2.client.DisplaySettings.drawDistance());
		jagex2.client.DisplaySettings.setDrawDistance(52);
		setting.set(plugin, "25");
		sync.invoke(plugin);
		check("both moved at once (a settings profile switched in): the game's 52 wins", jagex2.client.DisplaySettings.drawDistance() == 52
			&& "52".equals(setting.get(plugin)), "game at " + jagex2.client.DisplaySettings.drawDistance() + ", setting " + setting.get(plugin));
		setting.set(plugin, "40");
		sync.invoke(plugin);
		check("a value that is not a step is rounded down, and the setting shows what the game took",
			jagex2.client.DisplaySettings.drawDistance() == 35 && "35".equals(setting.get(plugin)),
			"game at " + jagex2.client.DisplaySettings.drawDistance() + ", setting " + setting.get(plugin));

		String[] choices = setting.getAnnotation(jagex2.client.plugin.ConfigItem.class).choices();
		StringBuilder want = new StringBuilder();
		for (int tiles : jagex2.client.DisplaySettings.DRAW_DISTANCES) {
			want.append(want.length() == 0 ? "" : ",").append(tiles);
		}
		check("its choices are the game's draw distances (" + want + ")", String.join(",", choices).equals(want.toString()),
			"choices " + String.join(",", choices));
	}

	static final class Throwing implements jagex2.client.GpuHost.Presenter, jagex2.client.GpuHost.SceneHook {

		final String message;
		final boolean inScene;

		Throwing(String message, boolean inScene) {
			this.message = message;
			this.inScene = inScene;
		}

		public boolean present(int[] pixels, int width, int height, int dx, int dy, int dw, int dh, int windowW, int windowH,
			boolean smooth) {
			throw new IllegalStateException(this.message);
		}

		public boolean sceneDrawn(World3D scene, int camX, int camY, int camZ, int yaw, int pitch, int topLevel, int reach, int zoom,
			int centreX, int centreY, int vpX, int vpY, int vpW, int vpH) {
			if (this.inScene) {
				throw new IllegalStateException(this.message);
			}
			return false;
		}

		public boolean drawsScene() {
			return true;
		}
	}

	/**
	 * A LOC THAT STARTS TO ANIMATE (DeathPlateau-Bugs#163, "cannon doesnt rotate when gpu is on"). The
	 * multicannon has no animation of its own, so World builds it as a plain Model and the GPU scene
	 * bakes it into its chunk. The server turns it with loc_anim every tick, and the client's LOC_ANIM
	 * puts a new ClientLocAnim on the SAME Sprite (Client.java, packet 142). The chunk's fingerprint
	 * hashed the Sprite and not its model, so the chunk was never built again and the GPU drew the
	 * cannon's first pose for ever, while the software scene (and so clicking) turned it.
	 */
	static void locAnim() throws Exception {
		World3D scene = new World3D(new int[4][105][105], 104, 4, 104);
		for (int x = 48; x < 56; x++) {
			for (int z = 48; z < 56; z++) {
				tile(scene, 0, x, z, 8000);
			}
		}
		// A 1x1 loc at 50,50, as World.addLoc places a loc with no animation: a plain Model.
		scene.method284(0, 1, 50, box(240), (byte) 10, 0, 50, 1, 0, 1);
		jagex2.dash3d.Sprite loc = scene.field1018[0][50][50].field1391[0];

		Class<?> gs = Class.forName("jagex2.client.plugin.builtin.GpuScene");
		Constructor<?> make = gs.getDeclaredConstructor();
		make.setAccessible(true);
		Object gpu = make.newInstance();
		Class<?> frameClass = Class.forName("jagex2.client.plugin.builtin.GpuScene$Frame");
		Constructor<?> makeFrame = frameClass.getDeclaredConstructor();
		makeFrame.setAccessible(true);
		Method prepare = gs.getDeclaredMethod("prepare", frameClass, World3D.class, int.class, int.class, int.class, int.class, int.class,
			int.class, int.class, int.class, int.class, int.class, int.class, int.class, int.class, int.class);
		prepare.setAccessible(true);
		Field rebuiltField = gs.getDeclaredField("rebuilt");
		rebuiltField.setAccessible(true);
		Object chunk = ((Object[]) get(gpu, "chunks"))[6 * 13 + 6];

		Object frame = null;
		for (int i = 0; i < 50; i++) {
			frame = makeFrame.newInstance();
			prepare.invoke(gpu, frame, scene, 50 * 128, -600, 45 * 128, 0, 300, 3, 25, 512, 256, 167, 0, 0, 512, 334);
			if (rebuiltField.getInt(gpu) == 0) {
				break;
			}
		}
		int built = (Integer) get(chunk, "version");
		check("a plain loc is built into its chunk (" + count(get(chunk, "built")) + " floats), nothing posed each frame",
			count(get(chunk, "built")) > 0 && ((List<?>) get(chunk, "moving")).isEmpty(), "");

		// LOC_ANIM: the same Sprite is handed a model posed by the client.
		loc.field80 = new Posed(box(240));
		frame = makeFrame.newInstance();
		prepare.invoke(gpu, frame, scene, 50 * 128, -600, 45 * 128, 0, 300, 3, 25, 512, 256, 167, 0, 0, 512, 334);
		check("a loc given an animation builds its chunk again (version " + built + " -> " + get(chunk, "version") + ")",
			(Integer) get(chunk, "version") == built + 1, "");
		check("and is posed each frame, not left baked in its first pose (" + ((List<?>) get(chunk, "moving")).size() + " moving)",
			((List<?>) get(chunk, "moving")).size() == 1 && count(get(frame, "moving")) > 0, "");

		// The next tick's turn: another new ClientLocAnim on the same Sprite.
		loc.field80 = new Posed(box(480));
		frame = makeFrame.newInstance();
		prepare.invoke(gpu, frame, scene, 50 * 128, -600, 45 * 128, 0, 300, 3, 25, 512, 256, 167, 0, 0, 512, 334);
		float top = top(get(frame, "moving"));
		check("each new animation is drawn as it is handed over (top at " + top + ", the new model's -480)", Math.round(top) == -480, "");
		check("without building the chunk again every game tick (version " + get(chunk, "version") + ")",
			(Integer) get(chunk, "version") == built + 1, "");
	}

	/**
	 * ALPHA 1 IS OPAQUE (the owner, 4 Dec 2026: "the new slayer dungeons are laggy with the gpu plugin
	 * on"). The Wilderness Slayer Cave's stalactites - Old School's loc 31570, the same model as the
	 * Giant Mole's - are 425 faces each, every one of them alpha 1. The GPU scene sent any face with an
	 * alpha down the see-through path, which is copied out of every chunk, sorted farthest first and
	 * sent to the graphics card again EVERY FRAME: 37,825 triangles at the default draw distance, and
	 * the render thread went from 6 ms a frame to 18. But the game's own blend takes (behind * alpha) >> 8
	 * of what is behind, and at alpha 1 that is 0 for every 8-bit channel there is: the face is opaque.
	 * So the GPU draws it solid - and only it: alpha 2 lets something through and stays see-through.
	 */
	static void nearlyOpaque() throws Exception {
		Class<?> gs = Class.forName("jagex2.client.plugin.builtin.GpuScene");
		// THE PREMISE, asked of the game's own rasteriser rather than written out again here: one span
		// of every grey, over every grey behind it, then over black - any pixel that differs showed through.
		int at = showsThrough(1), past = showsThrough(2);
		check("the game's own blend at alpha 1 shows nothing of what is behind it (" + at + " pixels differ)", at == 0, "");
		check("and at alpha 2 it does (" + past + " pixels differ), so only alpha 1 and under are opaque", past > 0, "");

		// ONE MODEL, FOUR FACES: alpha 0 (none), 1 (the stalactites'), 2, and 128.
		int[] alphas = { 0, 1, 2, 128 };
		jagex2.dash3d.Model m = new jagex2.dash3d.Model(0);
		m.field1195 = alphas.length * 3;
		m.field1196 = new int[m.field1195];
		m.field1197 = new int[m.field1195];
		m.field1198 = new int[m.field1195];
		m.field1199 = alphas.length;
		m.field1200 = new int[alphas.length];
		m.field1201 = new int[alphas.length];
		m.field1202 = new int[alphas.length];
		m.faceColour = new int[alphas.length];
		m.field1208 = new int[alphas.length];
		for (int f = 0; f < alphas.length; f++) {
			int x = -60 + f * 30;
			m.field1196[f * 3] = x;
			m.field1196[f * 3 + 1] = x + 20;
			m.field1196[f * 3 + 2] = x;
			m.field1197[f * 3] = 0;
			m.field1197[f * 3 + 1] = 0;
			m.field1197[f * 3 + 2] = -80;
			m.field1200[f] = f * 3;
			m.field1201[f] = f * 3 + 1;
			m.field1202[f] = f * 3 + 2;
			m.faceColour[f] = 9145;
			m.field1208[f] = alphas[f];
		}
		m.field1212 = new int[0];
		m.field1213 = new int[0];
		m.field1214 = new int[0];
		m.calculateNormals(64, 768, -50, -10, -50, true);
		World3D scene = new World3D(new int[4][105][105], 104, 4, 104);
		scene.method287(0, 51, 52, 1, 1, 51 * 128 + 64, 52 * 128 + 64, 0, m, 0, false, 0x77, (byte) 0);
		Object built = get(makeAndBuild(scene, 6, 6), "built");
		int stride = (Integer) staticGet(gs, "FLOATS");
		java.util.List<Float> solid = opacities(get(built, "solid"), stride), seeThrough = opacities(get(built, "alpha"), stride);
		boolean solidOpaque = solid.size() == 6;
		for (float o : solid) {
			solidOpaque &= o == 1f;
		}
		check("faces of alpha 0 and 1 are built solid, at full opacity (" + solid.size() / 3 + " solid faces, opacities "
			+ new java.util.TreeSet<Float>(solid) + ")", solidOpaque, "");
		check("faces of alpha 2 and 128 stay see-through, at the game's own opacity (" + seeThrough.size() / 3 + " faces, opacities "
			+ new java.util.TreeSet<Float>(seeThrough) + ")", seeThrough.size() == 6 && seeThrough.contains(254f / 256f)
				&& seeThrough.contains(128f / 256f), "");
	}

	/**
	 * A CHUNK'S SEE-THROUGH FACES STAY ON THE CARD (DeathPlateau-Bugs#223). The TzHaar city's 71 Sulphur
	 * vents put 8 to 10 million floats a frame through the copy-sort-upload of every chunk's see-through
	 * faces, though a chunk does not change between rebuilds. They are kept in a buffer a chunk, sorted
	 * for the camera that drew the chunk, and drawn chunk by chunk farthest first with the frame's own
	 * moving see-through triangles slotted in by depth. The rules of that, which need no graphics card:
	 * when a sort has gone stale, which chunk is farther, and where a moving triangle falls among them.
	 */
	static void chunkAlpha() throws Exception {
		Class<?> gs = Class.forName("jagex2.client.plugin.builtin.GpuScene");
		Method stale = gs.getDeclaredMethod("alphaStale", int.class, int.class, int.class, int.class, int.class, int.class, int.class, int.class);
		stale.setAccessible(true);
		// sorted at x 1000, z 2000, yaw 500, pitch 200 - then the camera:
		check("a camera that has not moved leaves the order alone", !(Boolean) stale.invoke(null, 1000, 2000, 500, 200, 1000, 2000, 500, 200), "");
		check("a nudge of a few degrees and a step leaves it alone", !(Boolean) stale.invoke(null, 1000, 2000, 500, 200, 1100, 2050, 540, 210), "");
		check("a long turn makes it stale", (Boolean) stale.invoke(null, 1000, 2000, 500, 200, 1000, 2000, 700, 200), "");
		check("so does a long turn the other way, across the top of the circle", (Boolean) stale.invoke(null, 1000, 2000, 2000, 200, 1000, 2000, 100, 200), "");
		check("a long tilt does", (Boolean) stale.invoke(null, 1000, 2000, 500, 200, 1000, 2000, 500, 330), "");
		check("a long walk does", (Boolean) stale.invoke(null, 1000, 2000, 500, 200, 1600, 2000, 500, 200), "");
		check("and a turn the short way round is short, not nearly a whole circle", !(Boolean) stale.invoke(null, 1000, 2000, 2040, 200, 1000, 2000, 30, 200), "");

		Method far = gs.getDeclaredMethod("farToNear", int[].class, int.class, float[].class);
		far.setAccessible(true);
		float[] depth = new float[6];
		depth[1] = 40f;
		depth[3] = 900f;
		depth[4] = -20f;
		int[] order = (int[]) far.invoke(null, new int[] { 1, 3, 4, 0, 0, 0 }, 3, depth);
		check("chunks are drawn farthest first (" + java.util.Arrays.toString(order) + ")", order.length == 3 && order[0] == 3 && order[1] == 1 && order[2] == 4, "");

		Method before = gs.getDeclaredMethod("movingBefore", float[].class, int.class, int[].class, float[].class);
		before.setAccessible(true);
		// moving triangles, farthest first: 1000, 950, 500, 300, 10, -50. Chunks, farthest first: slot 3 (900), slot 1 (40), slot 4 (-20).
		int[] at = (int[]) before.invoke(null, new float[] { 1000f, 950f, 500f, 300f, 10f, -50f }, 6, order, depth);
		check("two moving triangles are farther than the farthest chunk and go before it (" + java.util.Arrays.toString(at) + ")",
			at[0] == 2, "");
		check("two more are farther than the next, one more than the nearest, and the last is nearer than every chunk and comes after them", at[1] == 4 && at[2] == 5, "");
		int[] none = (int[]) before.invoke(null, new float[0], 0, order, depth);
		check("with no moving triangles nothing goes before any chunk", none[0] == 0 && none[1] == 0 && none[2] == 0, "");
	}

	/**
	 * THE SEE-THROUGH SORT WITHOUT BOXING (the GPU plugin lag pass). backToFront and farToNear sort a
	 * long per triangle - farFirst(depth, index) - instead of an Integer with a comparator, and must put
	 * them in exactly the order the comparator did: depth largest first, equal depths in the order they
	 * came, NaN, infinities and the two zeros where Float.compare puts them.
	 */
	static void sortKeys() throws Exception {
		Class<?> gs = Class.forName("jagex2.client.plugin.builtin.GpuScene");
		Method key = gs.getDeclaredMethod("farFirst", float.class, int.class);
		key.setAccessible(true);
		java.util.Random r = new java.util.Random(223);
		float[] special = { Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0f, -0f, Float.MIN_VALUE, -Float.MIN_VALUE,
			Float.MAX_VALUE, -Float.MAX_VALUE, 1f, -1f };
		int n = 5000;
		final float[] depth = new float[n];
		for (int i = 0; i < n; i++) {
			int pick = r.nextInt(10);
			depth[i] = pick == 0 ? special[r.nextInt(special.length)] : pick < 4 ? (float) r.nextInt(20) - 10f : (float) r.nextGaussian() * 5000f;
		}
		Integer[] boxed = new Integer[n];
		long[] keys = new long[n];
		for (int i = 0; i < n; i++) {
			boxed[i] = i;
			keys[i] = (Long) key.invoke(null, depth[i], i);
		}
		java.util.Arrays.sort(boxed, new java.util.Comparator<Integer>() {

			public int compare(Integer a, Integer b) {
				return Float.compare(depth[b], depth[a]);
			}
		});
		java.util.Arrays.sort(keys);
		int same = 0;
		for (int i = 0; i < n; i++) {
			same += boxed[i].intValue() == (int) keys[i] ? 1 : 0;
		}
		check("the long keys sort " + n + " depths - ties, NaN, infinities, both zeros - exactly as the comparator did (" + same + " of " + n
			+ " in the same place)", same == n, "");
	}

	/**
	 * ONLY WHAT CAN BE SEEN IS POSED (the GPU plugin lag pass). The frame's moving things are posed only
	 * when their box reaches the viewport - and with the sun's shadows on, when their shadow does.
	 * Camera at the origin, 1000 up, tilted 45 degrees down and facing +z, a 765 x 503 viewport.
	 */
	static void viewCull() throws Exception {
		Class<?> gs = Class.forName("jagex2.client.plugin.builtin.GpuScene");
		Class<?> frameClass = Class.forName("jagex2.client.plugin.builtin.GpuScene$Frame");
		Class<?> viewClass = Class.forName("jagex2.client.plugin.builtin.GpuScene$View");
		java.lang.reflect.Constructor<?> fc = frameClass.getDeclaredConstructor();
		fc.setAccessible(true);
		Object f = fc.newInstance();
		String[] names = { "camX", "camY", "camZ", "yaw", "pitch", "zoom", "vpW", "vpH", "centreX", "centreY" };
		int[] values = { 0, -1000, 0, 0, 256, 512, 765, 503, 382, 251 };
		for (int i = 0; i < names.length; i++) {
			Field fl = frameClass.getDeclaredField(names[i]);
			fl.setAccessible(true);
			fl.setInt(f, values[i]);
		}
		java.lang.reflect.Constructor<?> vc = viewClass.getDeclaredConstructor();
		vc.setAccessible(true);
		Object view = vc.newInstance();
		Method set = viewClass.getDeclaredMethod("set", frameClass, float[].class);
		Method sees = viewClass.getDeclaredMethod("sees", int.class, int.class, int.class, int.class, int.class, int.class);
		set.setAccessible(true);
		sees.setAccessible(true);
		check("with no shadows the view can cull", (Boolean) set.invoke(view, f, null), "");
		check("an NPC in front of the camera is posed", (Boolean) sees.invoke(view, -60, 60, -200, 0, 940, 1060), "");
		check("one just past the right edge, but reaching into it, is posed", (Boolean) sees.invoke(view, 560, 900, -200, 0, 900, 1100), "");
		check("one far off to the side is not", !(Boolean) sees.invoke(view, 4000, 4120, -200, 0, 940, 1060), "");
		check("nor one behind the camera", !(Boolean) sees.invoke(view, -60, 60, -200, 0, -2560, -2440), "");
		// a tall thing behind the camera, with the sun low behind it too: its shadow falls forward into view
		int[] tall = { -50, 50, -1500, 0, -2600, -2500 };
		check("a tall thing behind the camera is not posed without shadows", !(Boolean) sees.invoke(view, tall[0], tall[1], tall[2], tall[3],
			tall[4], tall[5]), "");
		check("with the sun's shadows on the view can still cull", (Boolean) set.invoke(view, f, new float[] { 0f, -0.6f, -0.8f }), "");
		check("and the same thing is posed, its shadow falling into view", (Boolean) sees.invoke(view, tall[0], tall[1], tall[2], tall[3],
			tall[4], tall[5]), "");
		check("one far off to the side still is not", !(Boolean) sees.invoke(view, 9000, 9120, -200, 0, 940, 1060), "");
		check("with the sun nearly on the horizon nothing is culled", !(Boolean) set.invoke(view, f, new float[] { 0.99f, -0.1f, 0f }), "");
	}

	/** How many pixels of Pix3D's flat span at this alpha change with what was behind them. */
	static int showsThrough(int alpha) {
		int was = jagex2.graphics.Pix3D.field1593;
		boolean clip = jagex2.graphics.Pix3D.hclip;
		jagex2.graphics.Pix3D.hclip = false;
		jagex2.graphics.Pix3D.field1593 = alpha;
		int differ = 0;
		try {
			for (int c = 0; c < 256; c++) {
				int colour = c * 0x010101;
				// a pixel to spare past the span: the rasteriser reads one ahead of the one it writes
				int[] over = new int[257], black = new int[257];
				for (int i = 0; i < 257; i++) {
					over[i] = (i & 0xFF) * 0x010101;
				}
				jagex2.graphics.Pix3D.flatRaster(over, 0, colour, 0, 0, 256);
				jagex2.graphics.Pix3D.flatRaster(black, 0, colour, 0, 0, 256);
				for (int i = 0; i < 256; i++) {
					differ += over[i] != black[i] ? 1 : 0;
				}
			}
		} finally {
			jagex2.graphics.Pix3D.field1593 = was;
			jagex2.graphics.Pix3D.hclip = clip;
		}
		return differ;
	}

	/** Every vertex's opacity (float 4) in a chunk's mesh. */
	static java.util.List<Float> opacities(Object mesh, int stride) throws Exception {
		float[] v = (float[]) get(mesh, "v");
		int n = (Integer) get(mesh, "n");
		java.util.List<Float> out = new java.util.ArrayList<Float>();
		for (int i = 0; i + stride <= n; i += stride) {
			out.add(v[i + 4]);
		}
		return out;
	}

	/** A model posed by the client, as a ClientLocAnim is: not a plain Model. */
	static final class Posed extends jagex2.dash3d.ModelSource {

		final jagex2.dash3d.Model model;

		Posed(jagex2.dash3d.Model model) {
			this.model = model;
		}

		@Override
		public jagex2.dash3d.Model method239() {
			return this.model;
		}
	}

	/** A 120-wide box standing on the ground, `height` tall, as PickOnlyTest's cube. */
	static jagex2.dash3d.Model box(int height) {
		jagex2.dash3d.Model m = new jagex2.dash3d.Model(0);
		int[][] v = { { -60, 0, -60 }, { 60, 0, -60 }, { 60, 0, 60 }, { -60, 0, 60 }, { -60, -height, -60 }, { 60, -height, -60 },
			{ 60, -height, 60 }, { -60, -height, 60 } };
		int[][] f = { { 0, 1, 2 }, { 0, 2, 3 }, { 4, 6, 5 }, { 4, 7, 6 }, { 0, 4, 5 }, { 0, 5, 1 }, { 1, 5, 6 }, { 1, 6, 2 },
			{ 2, 6, 7 }, { 2, 7, 3 }, { 3, 7, 4 }, { 3, 4, 0 } };
		m.field1195 = v.length;
		m.field1196 = new int[v.length];
		m.field1197 = new int[v.length];
		m.field1198 = new int[v.length];
		for (int i = 0; i < v.length; i++) {
			m.field1196[i] = v[i][0];
			m.field1197[i] = v[i][1];
			m.field1198[i] = v[i][2];
		}
		m.field1199 = f.length;
		m.field1200 = new int[f.length];
		m.field1201 = new int[f.length];
		m.field1202 = new int[f.length];
		m.field1203 = new int[f.length];
		m.field1204 = new int[f.length];
		m.field1205 = new int[f.length];
		for (int i = 0; i < f.length; i++) {
			m.field1200[i] = f[i][0];
			m.field1201[i] = f[i][1];
			m.field1202[i] = f[i][2];
			m.field1203[i] = 100;
			m.field1204[i] = 100;
			m.field1205[i] = 100;
		}
		m.method363();
		return m;
	}

	/** How many floats a Target's models (solid and see-through) hold. */
	static int count(Object target) throws Exception {
		return (Integer) get(get(target, "solid"), "n") + (Integer) get(get(target, "alpha"), "n");
	}

	/** The highest point (least y) of a Target's models. */
	static float top(Object target) throws Exception {
		Field floats = Class.forName("jagex2.client.plugin.builtin.GpuScene").getDeclaredField("FLOATS");
		floats.setAccessible(true);
		int stride = floats.getInt(null);
		float top = Float.MAX_VALUE;
		for (String mesh : new String[] { "solid", "alpha" }) {
			float[] v = (float[]) get(get(target, mesh), "v");
			int n = (Integer) get(get(target, mesh), "n");
			for (int i = 0; i + stride <= n; i += stride) {
				top = Math.min(top, v[i + 1]);
			}
		}
		return top;
	}

	/** A flat, plain-coloured tile, as PickOnlyTest makes them. */
	static void tile(World3D scene, int level, int x, int z, int hsl) {
		scene.method279(level, x, z, 0, 0, -1, 0, 0, 0, 0, hsl, hsl, hsl, hsl, 0, 0, 0, 0, 0x00FF00, 0x00FF00);
	}

	/** GpuScene's own build of one chunk, the chunk itself. */
	static Object makeAndBuild(World3D scene, int cx, int cz) throws Exception {
		Class<?> gs = Class.forName("jagex2.client.plugin.builtin.GpuScene");
		Class<?> chunkClass = Class.forName("jagex2.client.plugin.builtin.GpuScene$Chunk");
		Constructor<?> make = gs.getDeclaredConstructor();
		make.setAccessible(true);
		Object gpu = make.newInstance();
		Constructor<?> makeChunk = chunkClass.getDeclaredConstructor();
		makeChunk.setAccessible(true);
		Object chunk = makeChunk.newInstance();
		Method build = gs.getDeclaredMethod("build", World3D.class, int.class, int.class, chunkClass);
		build.setAccessible(true);
		build.invoke(gpu, scene, cx, cz, chunk);
		return chunk;
	}

	/** GpuScene's own build of one chunk; every ground vertex as { x, y, z }. */
	static List<int[]> build(World3D scene, int cx, int cz) throws Exception {
		Class<?> gs = Class.forName("jagex2.client.plugin.builtin.GpuScene");
		Class<?> chunkClass = Class.forName("jagex2.client.plugin.builtin.GpuScene$Chunk");
		Constructor<?> make = gs.getDeclaredConstructor();
		make.setAccessible(true);
		Object gpu = make.newInstance();
		Constructor<?> makeChunk = chunkClass.getDeclaredConstructor();
		makeChunk.setAccessible(true);
		Object chunk = makeChunk.newInstance();
		Method build = gs.getDeclaredMethod("build", World3D.class, int.class, int.class, chunkClass);
		build.setAccessible(true);
		build.invoke(gpu, scene, cx, cz, chunk);
		Object target = get(chunk, "built");
		Object mesh = get(target, "ground");
		float[] v = (float[]) get(mesh, "v");
		int n = (Integer) get(mesh, "n");
		Field floats = gs.getDeclaredField("FLOATS");
		floats.setAccessible(true);
		int stride = floats.getInt(null);
		List<int[]> out = new ArrayList<int[]>();
		for (int i = 0; i + stride <= n; i += stride) {
			out.add(new int[] { Math.round(v[i]), Math.round(v[i + 1]), Math.round(v[i + 2]), Math.round(v[i + 6]), v[i + 6] < 0f ? 1 : 0 });
		}
		return out;
	}

	/** The heights of every vertex on one tile. */
	static List<Integer> heightsAt(List<int[]> vertices, int tileX, int tileZ) {
		List<Integer> out = new ArrayList<Integer>();
		for (int[] p : vertices) {
			if (p[0] >= tileX * 128 && p[0] <= tileX * 128 + 128 && p[2] >= tileZ * 128 && p[2] <= tileZ * 128 + 128) {
				out.add(p[1]);
			}
		}
		return out;
	}

	static int count(List<Integer> values, int value) {
		int n = 0;
		for (int v : values) {
			n += v == value ? 1 : 0;
		}
		return n;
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
