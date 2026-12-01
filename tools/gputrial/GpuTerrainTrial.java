/*
 * GPU RENDERER TRIAL (DeathPlateau-Bugs#130): the client's terrain drawn by OpenGL, beside the
 * same terrain drawn by the client's own software renderer, from the same camera.
 *
 * A PROTOTYPE, NOT A FEATURE. Nothing here is in the client or the player jar. The question it
 * answers is whether the scene the client builds can be handed to a GPU as it stands - the first
 * thing RuneLite's GPU plugin, and 117HD on top of it, depend on.
 *
 * THE SCENE IS THE CLIENT'S. WorldMapRender's loaders read the packed cache as the client does,
 * and World.method22 / World.method15 build and light a real World3D, exactly as MapSquare does
 * for the world map. The scenery is left out on purpose: this trial is terrain only, and the
 * software picture has to be terrain only too for the two to be compared.
 *
 * WHAT IS UPLOADED, per tile, is what World3D.method315 (a flat tile, QuickGround) and method316
 * (a shaped tile, Ground) hand to Pix3D: the corner positions and the HSL colour at each corner.
 *
 * THE CAMERA IS THE CLIENT'S MATH, run in the vertex shader: the same yaw then pitch rotation by
 * Model.sinTable/cosTable, the same divide by depth times Pix3D.zoom, the same screen centre. The
 * colour is the packed HSL value Pix3D.gouraudTriangle interpolates, looked up in
 * Pix3D.colourTable, uploaded as a texture (see Gpu() for how it is interpolated). So
 * where the two pictures differ, it is the rasteriser, not a second idea of what the ground is.
 *
 * KNOWN GAPS, which the report counts against the full job:
 *   - (step 1 only) textures were drawn with their average colour, as low detail does. Step 2
 *     draws them for real: the client's own texels in a texture array, placed from each face's
 *     P, M, N points and shaded with Pix3D's four brightness steps, against a high detail picture
 *   - faces at the same depth are settled as the software renderer's paint order settles them:
 *     by layer (ground, walls and locs, ground decorations, wall decorations) and by Model's face
 *     priority, as a small nudge towards the camera (NUDGE)
 *   - see-through faces are sorted back to front once, on the CPU, for the one camera
 *   - the software renderer drops a whole tile when any corner is nearer than 50 units; the GPU
 *     clips the triangle at the near plane instead, so the bottom edge can differ by a sliver
 *   - painter's order versus a depth buffer: equal except where the software sort is wrong
 *
 * STEP 2 (the owner's option A on #130) adds the scenery: every wall, wall decoration, ground
 * decoration and placed loc the scene holds, each Model put where World3D.draw puts it (the same
 * yaw, the same position) with the face colours Model's lighting gave it. Faces the client would
 * cull as facing away are culled the same way, and see-through faces are blended after the solid
 * ones. Mode "terrain" leaves the scenery out, as step 1 did.
 *
 * Usage: GpuTerrainTrial <packDir> <outDir> <squareX,squareZ> [yaw] [pitch] [height] [scene|terrain]
 */
package jagex2.client;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

import javax.imageio.ImageIO;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;

import jagex2.dash3d.CollisionMap;
import jagex2.dash3d.Decor;
import jagex2.dash3d.Ground;
import jagex2.dash3d.GroundDecor;
import jagex2.dash3d.GroundObject;
import jagex2.dash3d.Model;
import jagex2.dash3d.ModelSource;
import jagex2.dash3d.QuickGround;
import jagex2.dash3d.Sprite;
import jagex2.dash3d.Square;
import jagex2.dash3d.Wall;
import jagex2.dash3d.World;
import jagex2.dash3d.World3D;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix3D;
import jagex2.io.FileStream;

public class GpuTerrainTrial {

	static final int W = 512;            // the client's fixed viewport
	static final int H = 334;
	static final int SCENE = 104;
	static final int SQUARE = 64;
	static final int MARGIN = 20;
	static final int TEXTURES = Pix3D.TEXTURE_COUNT;      // 128 in this client, not 377's 50
	static final int LAYER_WALL = 1;                      // walls and locs
	static final int LAYER_GROUND_DECOR = 2;
	static final int LAYER_DECOR = 3;                     // wall decorations: window panes, torches
	/**
	 * How far, in world units towards the camera, each layer is moved for the depth test. The
	 * software renderer paints a tile's wall decorations after its wall, so a window pane set a
	 * little INTO the wall still shows; a depth buffer would hide it. A quarter of a tile lets a
	 * decoration beat its own wall. Ground decorations get a little, to beat the ground under them.
	 */
	static final float[] NUDGE = { 0f, 0f, 1f, 32f };

	public static void main(String[] args) throws Exception {
		File pack = new File(args[0]);
		File out = new File(args[1]);
		out.mkdirs();
		String[] sq = args[2].split(",");
		int sx = Integer.parseInt(sq[0]);
		int sz = Integer.parseInt(sq[1]);
		int yaw = args.length > 3 ? Integer.parseInt(args[3]) : 0;
		int pitch = args.length > 4 ? Integer.parseInt(args[4]) : 300;
		int lift = args.length > 5 ? Integer.parseInt(args[5]) : 900;
		boolean scenery = !(args.length > 6 && "terrain".equals(args[6]));

		long t0 = System.nanoTime();
		Pix3D.lowMem = false;                               // high detail: 128px textures, perspective
		WorldMapRender.loadConfig(pack);
		if (scenery) {
			WorldMapRender.loadModels(pack);
		}
		WorldMapRender.loadIndex(pack);
		WorldMapRender.maps = new FileStream(5, 600000,
			new RandomAccessFile(new File(pack, "main_file_cache.dat"), "r"),
			new RandomAccessFile(new File(pack, "main_file_cache.idx4"), "r"));
		World3D scene = build(WorldMapRender.gather(sx, sz, 0), scenery ? WorldMapRender.gather(sx, sz, 1) : null, sx, sz);
		System.out.printf("scene built from the cache: %d ms%n", (System.nanoTime() - t0) / 1000000);

		// The camera: the middle of the square, `lift` units above its ground, looking `yaw`.
		int camX = (MARGIN + SQUARE / 2) * 128 + 64;
		int camZ = (MARGIN + SQUARE / 2) * 128 + 64;
		int camY = scene.field1017[0][MARGIN + SQUARE / 2][MARGIN + SQUARE / 2] - lift;
		System.out.printf("camera %d,%d,%d yaw %d pitch %d%n", camX, camY, camZ, yaw, pitch);

		// ---------------------------------------------------------------- software, as the client
		int[] distance = new int[9];
		for (int x = 0; x < 9; x++) {
			int angle = x * 32 + 128 + 15;
			distance[x] = (angle * 3 + 600) * Pix3D.sinTable[angle] >> 16;
		}
		World3D.init(H, distance, 800, 500, W);
		int[] soft = new int[W * H];
		Pix2D.bind(W, H, soft);
		Pix3D.init3D(H, W);
		// High detail, as the GPU side: textured ground and models (step 1 compared low detail).
		World3D.lowMem = false;
		scene.draw(camX, 3, camY, camZ, yaw, pitch);       // once to warm Pix3D's texture pool
		java.util.Arrays.fill(soft, 0);
		long ts = System.nanoTime();
		scene.draw(camX, 3, camY, camZ, yaw, pitch);
		long softNs = System.nanoTime() - ts;
		ImageIO.write(image(soft), "png", new File(out, "software.png"));

		// ---------------------------------------------------------------- the same ground, on a GPU
		Mesh mesh = mesh(scene, camX, camZ);
		System.out.printf("terrain: %d triangles from %d flat and %d shaped tiles%n",
			mesh.terrainEnd / 3, mesh.flat, mesh.shaped);
		System.out.printf("textured triangles: %d%n", mesh.textured);
		System.out.printf("scenery: %d solid and %d see-through triangles from %d models%n",
			(mesh.count - mesh.terrainEnd) / 3, mesh.alphaCount / 3, mesh.models);
		if (mesh.skipped > 0) {
			System.out.printf("  %d animated locs left out (they need a logged-in client to choose a model)%n", mesh.skipped);
		}
		int[] gpu = new int[W * H];
		long[] gpuNs = gl(mesh, camX, camY, camZ, yaw, pitch, gpu);
		ImageIO.write(image(gpu), "png", new File(out, "gpu.png"));

		// ---------------------------------------------------------------- how close
		int both = 0, same = 0, near = 0, onlySoft = 0, onlyGpu = 0;
		int[] diff = new int[W * H];
		for (int i = 0; i < W * H; i++) {
			int a = soft[i], b = gpu[i];
			if (a == 0 && b == 0) {
				continue;
			}
			if (a == 0) {
				onlyGpu++;
				diff[i] = 0x0000ff;
				continue;
			}
			if (b == 0) {
				onlySoft++;
				diff[i] = 0xff0000;
				continue;
			}
			both++;
			int d = Math.max(Math.abs((a >> 16 & 255) - (b >> 16 & 255)),
				Math.max(Math.abs((a >> 8 & 255) - (b >> 8 & 255)), Math.abs((a & 255) - (b & 255))));
			if (d == 0) {
				same++;
			} else if (d <= 8) {
				near++;
			} else {
				diff[i] = 0xffff00;
			}
		}
		ImageIO.write(image(diff), "png", new File(out, "diff.png"));
		int drawn = both + onlySoft + onlyGpu;
		System.out.printf("pixels drawn by either: %d%n", drawn);
		System.out.printf("  identical colour     %6.2f%%%n", 100.0 * same / drawn);
		System.out.printf("  within 8 of 255      %6.2f%%%n", 100.0 * near / drawn);
		System.out.printf("  further apart        %6.2f%%%n", 100.0 * (both - same - near) / drawn);
		System.out.printf("  software only        %6.2f%%%n", 100.0 * onlySoft / drawn);
		System.out.printf("  gpu only             %6.2f%%%n", 100.0 * onlyGpu / drawn);
		System.out.printf("software frame: %.2f ms (one CPU core)%n", softNs / 1e6);
		System.out.printf("gpu upload: %.2f ms, gpu frame: %.2f ms (%s)%n", gpuNs[0] / 1e6, gpuNs[1] / 1e6,
			System.getProperty("trial.renderer", "?"));
	}

	/** MapSquare.build, terrain only: the square at MARGIN with its eight neighbours round it. */
	static World3D build(byte[][][] land, byte[][][] locs, int sx, int sz) {
		int[][][] heightmap = new int[4][SCENE + 1][SCENE + 1];
		byte[][][] flags = new byte[4][SCENE][SCENE];
		CollisionMap[] collision = new CollisionMap[4];
		for (int i = 0; i < 4; i++) {
			collision[i] = new CollisionMap(SCENE, SCENE);
		}
		World.lowMem = false;
		World world = new World(heightmap, flags, SCENE, SCENE);
		int baseX = sx * SQUARE - MARGIN;
		int baseZ = sz * SQUARE - MARGIN;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				byte[] ground = land[dx + 1][dz + 1];
				int offX = MARGIN + dx * SQUARE;
				int offZ = MARGIN + dz * SQUARE;
				if (ground == null) {
					world.method28(offX, offZ, SQUARE, SQUARE);
				} else {
					world.method22(offZ, baseZ, offX, ground, baseX, collision);
				}
			}
		}
		World3D scene = new World3D(heightmap, SCENE, 4, SCENE);
		if (locs != null) {                                // as MapSquare: the neighbours' scenery too
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					byte[] scenery = locs[dx + 1][dz + 1];
					if (scenery != null) {
						world.method27(MARGIN + dz * SQUARE, collision, MARGIN + dx * SQUARE, scene, scenery);
					}
				}
			}
		}
		World.field104 = 10;
		World.field126 = 20;
		world.method15(collision, scene);
		return scene;
	}

	/**
	 * Nine floats a vertex: x, y, z, colour, opacity, texture, u, v, bias. For a plain face colour is a
	 * Pix3D.colourTable index (HSL) and texture is -1. For a textured face colour is the shade Model
	 * or World gave it (0 bright to 127 dark) and u, v place the vertex on the texture, worked out
	 * from the face's P, M, N triangle as Pix3D.textureTriangle does. Terrain comes first, then
	 * solid scenery; see-through faces go in their own buffer, drawn last.
	 */
	public static final class Mesh {
		FloatBuffer data = BufferUtils.createFloatBuffer(9 << 21);
		FloatBuffer alpha = BufferUtils.createFloatBuffer(9 << 19);
		public int count;
		public int alphaCount;
		int terrainEnd;
		int flat;
		int shaped;
		public int models;
		public int skipped;
		int textured;
		/**
		 * Which of two faces at the same depth shows, as the software renderer settles it: by draw
		 * order between models (ground, then walls and locs, then ground decorations, then wall
		 * decorations, each painted over what came before) and by Model's face priority (0-11)
		 * inside one. Turned into a nudge towards the camera, in world units: NUDGE for the layer
		 * plus 0.01 a priority step, which settles ties and nothing else.
		 */
		float bias;

		/** One triangle. tex is -1 for a plain one; p, m, n are its texture's P, M, N points. */
		void tri(int[] a, int[] b, int[] c, float ca, float cb, float cc, float opacity, int tex, int[] p, int[] mm, int[] n) {
			FloatBuffer to = opacity < 1f ? this.alpha : this.data;
			float[] ua = UV0, ub = UV0, uc = UV0;
			if (tex >= 0) {
				this.textured++;
				ua = uv(p, mm, n, a);
				ub = uv(p, mm, n, b);
				uc = uv(p, mm, n, c);
			}
			put(to, a, ca, opacity, tex, ua);
			put(to, b, cb, opacity, tex, ub);
			put(to, c, cc, opacity, tex, uc);
			if (opacity < 1f) {
				this.alphaCount += 3;
			} else {
				this.count += 3;
			}
		}

		void put(FloatBuffer to, int[] v, float colour, float opacity, int tex, float[] uv) {
			to.put(v[0]).put(v[1]).put(v[2]).put(colour).put(opacity).put(tex).put(uv[0]).put(uv[1]).put(this.bias);
		}
	}

	static final float[] UV0 = { 0f, 0f };

	/**
	 * Where v falls on the texture laid across P (0,0), M (1,0) and N (0,1): v - P written as
	 * u(M - P) + w(N - P) plus some of the plane's normal, solved for u and w.
	 */
	static float[] uv(int[] p, int[] m, int[] n, int[] v) {
		double fx = m[0] - p[0], fy = m[1] - p[1], fz = m[2] - p[2];
		double gx = n[0] - p[0], gy = n[1] - p[1], gz = n[2] - p[2];
		double nx = fy * gz - fz * gy, ny = fz * gx - fx * gz, nz = fx * gy - fy * gx;
		double ax = gy * nz - gz * ny, ay = gz * nx - gx * nz, az = gx * ny - gy * nx;    // g x normal
		double bx = ny * fz - nz * fy, by = nz * fx - nx * fz, bz = nx * fy - ny * fx;    // normal x f
		double dx = v[0] - p[0], dy = v[1] - p[1], dz = v[2] - p[2];
		double du = fx * ax + fy * ay + fz * az, dw = gx * bx + gy * by + gz * bz;
		if (du == 0 || dw == 0) {
			return UV0;
		}
		return new float[] { (float) ((dx * ax + dy * ay + dz * az) / du), (float) ((dx * bx + dy * by + dz * bz) / dw) };
	}

	static int[] at(int x, int y, int z) {
		return new int[] { x, y, z };
	}

	/**
	 * Every tile the software renderer could draw from here (the same 25-tile reach), then every
	 * model on those tiles.
	 */
	static Mesh mesh(World3D scene, int camX, int camZ) {
		return mesh(scene, camX, camZ, World3D.MIN_DISTANCE, 3);
	}

	/**
	 * As World3D.draw sees it: the tiles within `reach` of the camera, and only squares whose
	 * level is at most `topLevel` - the client lowers it indoors, which is what takes the roof off.
	 */
	public static Mesh mesh(World3D scene, int camX, int camZ, int reach, int topLevel) {
		return mesh(scene, camX, camZ, reach, topLevel, null, 0);
	}

	/**
	 * With `extra` too: sprites the client added for one frame only - players, NPCs, projectiles,
	 * spot animations - which World3D.clearLocChanges takes back out of the squares the moment the
	 * scene is drawn, so a caller that runs after the draw has to have kept them.
	 */
	public static Mesh mesh(World3D scene, int camX, int camZ, int reach, int topLevel, Sprite[] extra, int extraCount) {
		Mesh m = new Mesh();
		int cx = camX / 128, cz = camZ / 128;
		for (int level = 0; level < 4; level++) {
			Square[][] squares = scene.field1018[level];
			for (int x = Math.max(0, cx - reach); x < Math.min(SCENE, cx + reach); x++) {
				for (int z = Math.max(0, cz - reach); z < Math.min(SCENE, cz + reach); z++) {
					Square s = squares[x][z];
					if (s == null || s.field1394 > topLevel) {
						continue;
					}
					if (s.field1384 != null) {
						flat(scene, m, s.field1384, level, x, z);
					}
					if (s.field1385 != null) {
						shaped(m, s.field1385);
					}
				}
			}
		}
		m.terrainEnd = m.count;                         // the ground: layer 0, bias 0
		java.util.Set<Object> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Object, Boolean>());
		for (int level = 0; level < 4; level++) {
			Square[][] squares = scene.field1018[level];
			for (int x = Math.max(0, cx - reach); x < Math.min(SCENE, cx + reach); x++) {
				for (int z = Math.max(0, cz - reach); z < Math.min(SCENE, cz + reach); z++) {
					for (Square s = squares[x][z]; s != null; s = s.field1402) {
						if (s.field1394 <= topLevel) {
							scenery(m, s, seen, camX, camZ);
						}
					}
				}
			}
		}
		for (int i = 0; i < extraCount; i++) {
			Sprite e = extra[i];
			if (e != null && seen.add(e)) {
				model(m, LAYER_WALL, e.field80, e.field81, e.field78, e.field77, e.field79);
			}
		}
		m.data.flip();
		m.alpha.flip();
		return m;
	}

	/** What World3D.draw hands to Model.method381 for one square. */
	static void scenery(Mesh m, Square s, java.util.Set<Object> seen, int camX, int camZ) {
		Wall w = s.field1386;
		if (w != null && seen.add(w)) {
			model(m, LAYER_WALL, w.field1537, 0, w.field1533, w.field1532, w.field1534);
			model(m, LAYER_WALL, w.field1538, 0, w.field1533, w.field1532, w.field1534);
		}
		Decor d = s.field1387;
		if (d != null && seen.add(d)) {
			if ((d.field1409 & 0xFF) != 0) {
				model(m, LAYER_DECOR, d.field1411, d.field1410, d.field1407, d.field1406, d.field1408);
			} else if ((d.field1409 & 0x300) != 0) {
				// A decoration on a diagonal wall has a face for each side it is flagged for (0x100,
				// 0x200). World3D picks one by where the camera is; here both are drawn and culling
				// and the depth test keep the one facing the camera, which needs no camera at all.
				int rot = d.field1410;
				if ((d.field1409 & 0x100) != 0) {
					model(m, LAYER_DECOR, d.field1411, rot * 512 + 256, d.field1407 + World3D.field1040[rot], d.field1406,
						d.field1408 + World3D.field1041[rot]);
				}
				if ((d.field1409 & 0x200) != 0) {
					model(m, LAYER_DECOR, d.field1411, rot * 512 + 1280 & 0x7FF, d.field1407 + World3D.field1042[rot], d.field1406,
						d.field1408 + World3D.field1043[rot]);
				}
			}
		}
		GroundObject objs = s.field1389;
		if (objs != null && seen.add(objs)) {                // a pile of dropped items, up to three models
			int y = objs.field636 - objs.field643;         // raised onto a table, as World3D draws it
			model(m, LAYER_GROUND_DECOR, objs.field639, 0, objs.field637, y, objs.field638);
			model(m, LAYER_GROUND_DECOR, objs.field640, 0, objs.field637, y, objs.field638);
			model(m, LAYER_GROUND_DECOR, objs.field641, 0, objs.field637, y, objs.field638);
		}
		GroundDecor g = s.field1388;
		if (g != null && seen.add(g)) {
			model(m, LAYER_GROUND_DECOR, g.field1313, 0, g.field1311, g.field1310, g.field1312);
		}
		for (int i = 0; i < s.field1390; i++) {
			Sprite loc = s.field1391[i];
			if (loc != null && seen.add(loc)) {               // a big loc is listed on every tile it covers
				model(m, LAYER_WALL, loc.field80, loc.field81, loc.field78, loc.field77, loc.field79);
			}
		}
	}

	/** One Model.method381: turned by yaw about its origin, moved to x, y, z, faces as the client lit them. */
	static void model(Mesh m, int layer, ModelSource source, int yaw, int x, int y, int z) {
		Model model;
		try {
			model = source instanceof Model ? (Model) source : source == null ? null : source.method239();
		} catch (RuntimeException notOffline) {
			// An animated loc (ClientLocAnim) asks the varbits which model it is, and there are none
			// without a logged-in client. Animation is a later piece of the trial.
			m.skipped++;
			return;
		}
		if (model == null) {
			return;
		}
		m.models++;
		int sin = yaw == 0 ? 0 : Model.sinTable[yaw];
		int cos = yaw == 0 ? 65536 : Model.cosTable[yaw];
		int[][] v = new int[model.field1195][];
		for (int i = 0; i < model.field1195; i++) {
			int px = model.field1196[i], pz = model.field1198[i];
			if (yaw != 0) {
				int turned = sin * pz + cos * px >> 16;
				pz = cos * pz - sin * px >> 16;
				px = turned;
			}
			v[i] = at(x + px, y + model.field1197[i], z + pz);
		}
		for (int f = 0; f < model.field1199; f++) {
			int info = model.field1206 == null ? 0 : model.field1206[f];
			if (info == -1) {
				continue;                                    // Model.method382 skips these
			}
			float opacity = model.field1208 == null ? 1f : (256 - (model.field1208[f] & 0xFF)) / 256f;
			m.bias = NUDGE[layer] + 0.01f * (model.field1207 == null ? 0 : model.field1207[f]);
			int type = info & 3;
			int[] a = v[model.field1200[f]], b = v[model.field1201[f]], c = v[model.field1202[f]];
			if (type == 0) {
				m.tri(a, b, c, model.field1203[f], model.field1204[f], model.field1205[f], opacity, -1, null, null, null);
			} else if (type == 1) {
				float flatColour = model.field1203[f];
				m.tri(a, b, c, flatColour, flatColour, flatColour, opacity, -1, null, null, null);
			} else {
				// Model.method383: types 2 and 3 are textured, P M N from textured face info >> 2,
				// shaded per vertex (2) or across the whole face (3).
				int tf = info >> 2;
				int[] p = v[model.field1212[tf]], mm = v[model.field1213[tf]], n = v[model.field1214[tf]];
				float sa = model.field1203[f];
				float sb = type == 2 ? model.field1204[f] : sa;
				float sc = type == 2 ? model.field1205[f] : sa;
				m.tri(a, b, c, sa, sb, sc, opacity, model.faceColour[f], p, mm, n);
			}
		}
	}

	/** World3D.method315's two triangles: NE, NW, SE then SW, SE, NW, with its texture points. */
	static void flat(World3D scene, Mesh m, QuickGround g, int level, int x, int z) {
		int[][] h = scene.field1017[level];
		int x0 = x << 7, z0 = z << 7, x1 = x0 + 128, z1 = z0 + 128;
		int[] sw = at(x0, h[x][z], z0), se = at(x1, h[x + 1][z], z0);
		int[] ne = at(x1, h[x + 1][z + 1], z1), nw = at(x0, h[x][z + 1], z1);
		int tex = g.field62;
		if (tex == -1 && g.field60 == 12345678 && g.field58 == 12345678) {
			return;
		}
		m.flat++;
		if (tex != -1 || g.field60 != 12345678) {
			if (tex == -1) {
				m.tri(ne, nw, se, g.field60, g.field61, g.field59, 1f, -1, null, null, null);
			} else if (g.field63) {
				m.tri(ne, nw, se, g.field60, g.field61, g.field59, 1f, tex, sw, se, nw);
			} else {
				m.tri(ne, nw, se, g.field60, g.field61, g.field59, 1f, tex, ne, nw, se);
			}
		}
		if (tex != -1 || g.field58 != 12345678) {
			m.tri(sw, se, nw, g.field58, g.field59, g.field61, 1f, tex, sw, se, nw);
		}
	}

	/** World3D.method316's triangles, from the Ground's own world-space vertices. */
	static void shaped(Mesh m, Ground g) {
		m.shaped++;
		for (int t = 0; t < g.field908.length; t++) {
			int tex = g.field911 == null ? -1 : g.field911[t];
			if (tex == -1 && g.field905[t] == 12345678) {
				continue;
			}
			int i = g.field908[t], j = g.field909[t], k = g.field910[t];
			int[] a = at(g.field902[i], g.field903[i], g.field904[i]);
			int[] b = at(g.field902[j], g.field903[j], g.field904[j]);
			int[] c = at(g.field902[k], g.field903[k], g.field904[k]);
			if (tex == -1) {
				m.tri(a, b, c, g.field905[t], g.field906[t], g.field907[t], 1f, -1, null, null, null);
			} else if (g.field912) {
				m.tri(a, b, c, g.field905[t], g.field906[t], g.field907[t], 1f, tex,
					at(g.field902[0], g.field903[0], g.field904[0]), at(g.field902[1], g.field903[1], g.field904[1]),
					at(g.field902[3], g.field903[3], g.field904[3]));
			} else {
				m.tri(a, b, c, g.field905[t], g.field906[t], g.field907[t], 1f, tex, a, b, c);
			}
		}
	}

	static final String VERTEX = "#version 330 core\n"
		+ "layout(location = 0) in vec4 pos;\n"            // x, y, z, colour (HSL, or a texture's shade)
		+ "layout(location = 1) in vec4 extra;\n"          // opacity, texture, u, v
		+ "layout(location = 2) in float bias;\n"          // world units towards the camera
		+ "uniform ivec3 cam;\n"
		+ "uniform vec4 rot;\n"                            // pitch sin, pitch cos, yaw sin, yaw cos
		+ "uniform vec3 view;\n"                           // width, height, zoom
		+ "uniform vec2 centre;\n"                         // Pix3D.centerX, centerY
		+ "SHADE_INTERP out float shade;\n"               // smooth by default; see Gpu()
		+ "out vec2 uv;\n"                                 // ...and texture coordinates with perspective
		+ "flat out int tex;\n"
		+ "out float alpha;\n"
		+ "out float tooNear;\n"                          // > 0 across a triangle with a corner nearer than 50
		+ "void main() {\n"
		+ "  vec3 d = pos.xyz - vec3(cam);\n"
		// World3D.method315/316 and Model.method381: yaw about y, then pitch about x
		+ "  float x1 = rot.w * d.x + rot.z * d.z;\n"
		+ "  float z1 = rot.w * d.z - rot.z * d.x;\n"
		+ "  float y1 = rot.y * d.y - rot.x * z1;\n"
		+ "  float depth = rot.x * d.y + rot.y * z1;\n"
		// Screen x is x1 * zoom / depth + centre, as World3D has it. Written already multiplied
		// by depth (GL divides by w = depth itself), so a vertex near or behind the camera does not
		// go through a division by almost nothing first.
		+ "  float cx = (x1 * view.z + centre.x * depth) * 2.0 / view.x - depth;\n"
		+ "  float cy = depth - (y1 * view.z + centre.y * depth) * 2.0 / view.y;\n"
		// The depth buffer is linear in depth here, about 0.0004 units a step.
		+ "  float nz = (depth - bias - 50.0) / (6000.0 - 50.0) * 2.0 - 1.0;\n"
		+ "  gl_Position = vec4(cx, cy, nz * depth, depth);\n"
		+ "  shade = pos.w;\n"
		+ "  alpha = extra.x;\n"
		+ "  tex = int(extra.y);\n"
		+ "  uv = extra.zw;\n"
		+ "  tooNear = depth < 50.0 ? 1.0 : 0.0;\n"
		+ "}\n";

	static final String FRAGMENT = "#version 330 core\n"
		+ "SHADE_INTERP in float shade;\n"
		+ "in vec2 uv;\n"
		+ "flat in int tex;\n"
		+ "in float alpha;\n"
		+ "in float tooNear;\n"
		+ "uniform int dropNear;\n"
		+ "uniform sampler2D palette;\n"                   // Pix3D.colourTable, 256 x 256
		+ "uniform usampler2DArray texels;\n"              // Pix3D.getTexels, 128 x 128 each, packed RGB
		+ "out vec4 colour;\n"
		+ "void main() {\n"
		// World3D.method315/316 draw no part of a ground tile with a corner nearer than 50; the
		// rest of the tile, clipped, would be coloured from a corner behind the camera.
		+ "  if (dropNear == 1 && tooNear > 0.0) discard;\n"
		+ "  if (tex < 0) {\n"
		+ "    int i = clamp(int(shade), 0, 65535);\n"
		+ "    colour = texelFetch(palette, ivec2(i & 255, i >> 8), 0);\n"
		+ "  } else {\n"
		// Pix3D.textureRaster clamps rather than wraps, and a texel of 0 is a hole
		+ "    ivec2 t = clamp(ivec2(floor(uv * 128.0)), ivec2(0), ivec2(127));\n"
		+ "    uint c = texelFetch(texels, ivec3(t, tex), 0).r;\n"
		+ "    if (c == 0u) discard;\n"
		// Pix3D.getTexels' four brightness steps, picked by bits 4-5 of the shade, then halved by bit 6
		+ "    int s = clamp(int(shade), 0, 127);\n"
		+ "    int step = (s >> 4) & 3;\n"
		+ "    if (step == 1) c = (c - (c >> 3)) & 0xF8F8FFu;\n"
		+ "    else if (step == 2) c = (c - (c >> 2)) & 0xF8F8FFu;\n"
		+ "    else if (step == 3) c = (c - (c >> 2) - (c >> 3)) & 0xF8F8FFu;\n"
		+ "    c = c >> uint(s >> 6);\n"
		+ "    colour = vec4(float((c >> 16) & 255u), float((c >> 8) & 255u), float(c & 255u), 255.0) / 255.0;\n"
		+ "  }\n"
		+ "  colour.a = alpha;\n"
		+ "}\n";

	/**
	 * An OpenGL renderer that lives across frames: a hidden GLFW window for the context, an
	 * offscreen framebuffer the size of the viewport, the shaders, Pix3D's colour table and every
	 * texture, uploaded once. Make it on the thread that will draw with it; the context is current
	 * there only.
	 */
	public static final class Gpu {

		final int w;
		final int h;
		final long window;
		final int program;
		final int vbo;
		final ByteBuffer pixels;
		final IntBuffer texelsUploaded;
		public long lastUploadNs;
		public long lastDrawNs;

		public Gpu(int w, int h) {
			this.w = w;
			this.h = h;
			if (!glfwInit()) {
				throw new IllegalStateException("glfwInit failed - no display? run under xvfb-run");
			}
			glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
			glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
			this.window = glfwCreateWindow(w, h, "gpu trial", 0, 0);
			if (this.window == 0) {
				throw new IllegalStateException("no OpenGL 3.3 core context");
			}
			glfwMakeContextCurrent(this.window);
			GL.createCapabilities();
			System.setProperty("trial.renderer", glGetString(GL_RENDERER) + ", " + glGetString(GL_VERSION));

			int fbo = glGenFramebuffers();
			glBindFramebuffer(GL_FRAMEBUFFER, fbo);
			int colourRb = glGenRenderbuffers();
			glBindRenderbuffer(GL_RENDERBUFFER, colourRb);
			glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, w, h);
			glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, colourRb);
			int depthRb = glGenRenderbuffers();
			glBindRenderbuffer(GL_RENDERBUFFER, depthRb);
			glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT24, w, h);
			glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depthRb);

			ByteBuffer palette = BufferUtils.createByteBuffer(65536 * 4);
			for (int i = 0; i < 65536; i++) {
				int rgb = Pix3D.colourTable[i];
				palette.put((byte) (rgb >> 16)).put((byte) (rgb >> 8)).put((byte) rgb).put((byte) 255);
			}
			palette.flip();
			int tex = glGenTextures();
			glBindTexture(GL_TEXTURE_2D, tex);
			glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 256, 256, 0, GL_RGBA, GL_UNSIGNED_BYTE, palette);
			glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
			glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);

			// Every texture at 128 x 128, its first brightness step as Pix3D.getTexels builds it.
			IntBuffer texels = BufferUtils.createIntBuffer(128 * 128 * TEXTURES);
			for (int t = 0; t < TEXTURES; t++) {
				int[] from = Pix3D.getTexels(t);
				for (int i = 0; i < 128 * 128; i++) {
					texels.put(from.length >= 65536 ? from[i] : 0);
				}
			}
			texels.flip();
			this.texelsUploaded = texels;
			glActiveTexture(GL_TEXTURE1);
			int array = glGenTextures();
			glBindTexture(GL_TEXTURE_2D_ARRAY, array);
			glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_R32UI, 128, 128, TEXTURES, 0, GL_RED_INTEGER, GL_UNSIGNED_INT, texels);
			glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
			glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
			glActiveTexture(GL_TEXTURE0);

			this.program = glCreateProgram();
			// Pix3D interpolates colour linearly on the screen, which GLSL calls noperspective. On a
			// triangle the GPU clips near the camera that came out black here (Mesa's llvmpipe), while
			// perspective-correct interpolation scores the same over whole frames and has no such
			// failure, so it is the default; -Dtrial.shadeinterp=noperspective brings back the other.
			String interp = System.getProperty("trial.shadeinterp", "smooth");
			glAttachShader(this.program, shader(GL_VERTEX_SHADER, VERTEX.replace("SHADE_INTERP", interp)));
			glAttachShader(this.program, shader(GL_FRAGMENT_SHADER, FRAGMENT.replace("SHADE_INTERP", interp)));
			glLinkProgram(this.program);
			if (glGetProgrami(this.program, GL_LINK_STATUS) == 0) {
				throw new IllegalStateException(glGetProgramInfoLog(this.program));
			}
			glUseProgram(this.program);
			glUniform1i(glGetUniformLocation(this.program, "palette"), 0);
			glUniform1i(glGetUniformLocation(this.program, "texels"), 1);

			int vao = glGenVertexArrays();
			glBindVertexArray(vao);
			this.vbo = glGenBuffers();
			glBindBuffer(GL_ARRAY_BUFFER, this.vbo);
			glVertexAttribPointer(0, 4, GL_FLOAT, false, 36, 0L);
			glEnableVertexAttribArray(0);
			glVertexAttribPointer(1, 4, GL_FLOAT, false, 36, 16L);
			glEnableVertexAttribArray(1);
			glVertexAttribPointer(2, 1, GL_FLOAT, false, 36, 32L);
			glEnableVertexAttribArray(2);
			this.pixels = BufferUtils.createByteBuffer(w * h * 4);
		}

		/**
		 * One frame: the mesh from this camera, with World3D's projection (zoom and the screen
		 * centre as Pix3D has them), read back into `into` (w * h, 0 where nothing was drawn).
		 */
		public void render(Mesh mesh, int camX, int camY, int camZ, int yaw, int pitch, int zoom, int centreX,
			int centreY, int[] into) {
			long t0 = System.nanoTime();
			FloatBuffer all = BufferUtils.createFloatBuffer((mesh.count + mesh.alphaCount) * 9);
			mesh.data.rewind();
			mesh.alpha.rewind();
			all.put(mesh.data).put(backToFront(mesh.alpha, camX, camY, camZ, yaw, pitch)).flip();
			glBufferData(GL_ARRAY_BUFFER, all, GL_STREAM_DRAW);
			glUniform3i(glGetUniformLocation(this.program, "cam"), camX, camY, camZ);
			glUniform4f(glGetUniformLocation(this.program, "rot"), Model.sinTable[pitch] / 65536f,
				Model.cosTable[pitch] / 65536f, Model.sinTable[yaw] / 65536f, Model.cosTable[yaw] / 65536f);
			glUniform3f(glGetUniformLocation(this.program, "view"), this.w, this.h, zoom);
			glUniform2f(glGetUniformLocation(this.program, "centre"), centreX, centreY);
			glFinish();
			this.lastUploadNs = System.nanoTime() - t0;

			long t1 = System.nanoTime();
			glViewport(0, 0, this.w, this.h);
			glEnable(GL_DEPTH_TEST);
			glClearColor(0, 0, 0, 0);
			glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
			// The ground: no culling, and no tile with a corner nearer than 50, as World3D.
			glDisable(GL_CULL_FACE);
			glUniform1i(glGetUniformLocation(this.program, "dropNear"), 1);
			glDrawArrays(GL_TRIANGLES, 0, mesh.terrainEnd);
			// Models are clipped at the near plane instead, as Model.method384 does.
			glUniform1i(glGetUniformLocation(this.program, "dropNear"), 0);
			// Models: Model.method382 draws a face only when it winds one way on the screen. With
			// this projection that is GL's counter-clockwise (found by trying both: the other way
			// shows the insides of the walls and loses the roofs).
			glEnable(GL_CULL_FACE);
			glFrontFace(GL_CCW);
			glCullFace(GL_BACK);
			glDrawArrays(GL_TRIANGLES, mesh.terrainEnd, mesh.count - mesh.terrainEnd);
			// See-through faces last, farthest first (backToFront), blended, without writing depth.
			glEnable(GL_BLEND);
			glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
			glDepthMask(false);
			glDrawArrays(GL_TRIANGLES, mesh.count, mesh.alphaCount);
			glDepthMask(true);
			glDisable(GL_BLEND);
			glFinish();
			this.lastDrawNs = System.nanoTime() - t1;

			this.pixels.clear();
			glReadPixels(0, 0, this.w, this.h, GL_RGBA, GL_UNSIGNED_BYTE, this.pixels);
			for (int y = 0; y < this.h; y++) {
				for (int x = 0; x < this.w; x++) {
					int at = ((this.h - 1 - y) * this.w + x) * 4;   // GL's rows run bottom to top
					int a = this.pixels.get(at + 3) & 255;          // 0 only where nothing was drawn
					into[y * this.w + x] = a == 0 ? 0
						: (this.pixels.get(at) & 255) << 16 | (this.pixels.get(at + 1) & 255) << 8 | this.pixels.get(at + 2) & 255;
				}
			}
		}

		public int width() {
			return this.w;
		}

		public int height() {
			return this.h;
		}

		public void close() {
			glfwDestroyWindow(this.window);
			glfwTerminate();
		}
	}

	/** The offline trial's frame: the best draw of 20, since the first pays for compiling. */
	static long[] gl(Mesh mesh, int camX, int camY, int camZ, int yaw, int pitch, int[] into) {
		Gpu gpu = new Gpu(W, H);
		System.out.println("OpenGL: " + System.getProperty("trial.renderer"));
		long upload = 0, frame = Long.MAX_VALUE;
		for (int run = 0; run < 20; run++) {
			gpu.render(mesh, camX, camY, camZ, yaw, pitch, Pix3D.zoom, W / 2, H / 2, into);
			upload = run == 0 ? gpu.lastUploadNs : upload;
			frame = Math.min(frame, gpu.lastDrawNs);
		}
		gpu.close();
		return new long[] { upload, frame };
	}

	/**
	 * See-through triangles, farthest first, by the depth of their middle from this camera - what
	 * Model.method382 does with its depth buckets before it paints. A GPU renderer has to redo this
	 * whenever the camera moves; RuneLite does it in a compute shader, which is why it needs
	 * OpenGL 4.3. Here, with one camera, it is done once on the CPU.
	 */
	static FloatBuffer backToFront(FloatBuffer alpha, int camX, int camY, int camZ, int yaw, int pitch) {
		final int floats = 27;                              // three vertices of nine floats
		int tris = alpha.remaining() / floats;
		float[] all = new float[tris * floats];
		alpha.get(all);
		Integer[] order = new Integer[tris];
		final float[] depth = new float[tris];
		float ps = Model.sinTable[pitch] / 65536f, pc = Model.cosTable[pitch] / 65536f;
		float ys = Model.sinTable[yaw] / 65536f, yc = Model.cosTable[yaw] / 65536f;
		for (int t = 0; t < tris; t++) {
			order[t] = t;
			float dx = 0, dy = 0, dz = 0;
			for (int v = 0; v < 3; v++) {
				dx += all[t * floats + v * 9] - camX;
				dy += all[t * floats + v * 9 + 1] - camY;
				dz += all[t * floats + v * 9 + 2] - camZ;
			}
			float z1 = yc * dz - ys * dx;
			depth[t] = ps * dy + pc * z1;
		}
		java.util.Arrays.sort(order, new java.util.Comparator<Integer>() {

			public int compare(Integer a, Integer b) {
				return Float.compare(depth[b], depth[a]);
			}
		});
		FloatBuffer sorted = BufferUtils.createFloatBuffer(all.length);
		for (int t = 0; t < tris; t++) {
			sorted.put(all, order[t] * floats, floats);
		}
		sorted.flip();
		return sorted;
	}

	static int shader(int type, String source) {
		int s = glCreateShader(type);
		glShaderSource(s, source);
		glCompileShader(s);
		if (glGetShaderi(s, GL_COMPILE_STATUS) == 0) {
			throw new IllegalStateException(glGetShaderInfoLog(s));
		}
		return s;
	}

	static BufferedImage image(int[] rgb) {
		BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		img.setRGB(0, 0, W, H, rgb, 0, W);
		return img;
	}
}
