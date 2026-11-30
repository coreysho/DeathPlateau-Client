package jagex2.client.plugin.builtin;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import org.lwjgl.BufferUtils;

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
import jagex2.dash3d.World3D;
import jagex2.graphics.Pix3D;

/**
 * The client's 3D scene on the GPU (DeathPlateau-Bugs#131, phase 3) - the renderer the trial on
 * DeathPlateau-Bugs#130 proved, moved into the plugin and made to keep up with a game in progress.
 *
 * WHAT IS DRAWN is exactly what World3D.draw is handed: every ground tile (QuickGround, Ground) and
 * every model on the scene's squares - walls, wall decorations, ground decorations, piles of items,
 * locs - plus the frame's own players, NPCs, projectiles and spot animations, each turned and placed
 * as the client places it, coloured with the client's lighting and textured with its own texels. The
 * camera is World3D's maths in the vertex shader. How each of those was matched to the software
 * renderer, and how closely, is written up on DeathPlateau-Bugs#130.
 *
 * WHAT IS KEPT. The scene is cut into 8 x 8 tile chunks. A chunk's ground and plain models go to the
 * GPU once and stay there; every frame each chunk is fingerprinted - the identity of everything on
 * its squares - and only a chunk whose fingerprint moved (a door opened, an item dropped, a new
 * region) is built again. Anything that changes by itself from one frame to the next is built every
 * frame instead: the frame's players and NPCs, and any model that is not a plain Model (an animated
 * loc, a pile of items, which the client poses or chooses as it draws).
 *
 * WHAT THE SHADER DECIDES. Every vertex carries the tile and level of the square it belongs to, so
 * the draw distance and the roofs that come off indoors are the vertex shader's decision, made
 * the way World3D.draw makes them, and a chunk never has to be built again because the camera moved.
 *
 * THREADS (phase 5). prepare() runs on the game thread straight after World3D.draw, touches no
 * OpenGL, and fills a Frame: the camera, a reference to each chunk's mesh as it stands (a chunk's
 * mesh is never changed once built - a rebuild makes a new one), and this frame's moving things.
 * draw() runs on the presenter's render thread with the context current and draws one Frame, so
 * the game thread never waits for the graphics card. Textures go the same way through a queue,
 * which a dropped frame cannot lose: the game thread reads Pix3D (getTexels changes its caches),
 * the render thread uploads.
 */
final class GpuScene {

	static final int TILES = 104;                          // World3D's scene, as MapSquare.SCENE
	static final int CHUNK = 8;
	static final int CHUNKS = TILES / CHUNK;
	static final int FLOATS = 12;                          // see Mesh

	static final int LAYER_GROUND = 0;
	static final int LAYER_WALL = 1;                       // walls and locs
	static final int LAYER_GROUND_DECOR = 2;
	static final int LAYER_DECOR = 3;                      // wall decorations
	/**
	 * How far each layer is moved towards the camera for the depth test, in world units, standing in
	 * for World3D's paint order: a wall decoration painted after its wall shows even where it is set a
	 * little into it, and a ground decoration beats the ground under it. Model's face priority adds
	 * 0.01 a step. Both far smaller than any real gap between two things.
	 */
	static final float[] NUDGE = { 0f, 0f, 1f, 32f };

	/**
	 * Twelve floats a vertex: x, y, z, colour, opacity, texture, u, v, nudge, tile x, tile z, level.
	 * Colour is a Pix3D.colourTable index (HSL) for a plain face, the shade (0 bright, 127 dark) for a
	 * textured one; texture is -1 for a plain face.
	 */
	static final class Mesh {

		float[] v = new float[FLOATS * 3 * 64];
		int n;                                              // floats used

		void reset() {
			this.n = 0;
		}

		int vertices() {
			return this.n / FLOATS;
		}

		void put(int[] p, float colour, float opacity, int tex, float u, float w, float nudge, int tileX, int tileZ, int level) {
			if (this.n + FLOATS > this.v.length) {
				this.v = Arrays.copyOf(this.v, this.v.length * 2);
			}
			float[] a = this.v;
			int i = this.n;
			a[i] = p[0];
			a[i + 1] = p[1];
			a[i + 2] = p[2];
			a[i + 3] = colour;
			a[i + 4] = opacity;
			a[i + 5] = tex;
			a[i + 6] = u;
			a[i + 7] = w;
			a[i + 8] = nudge;
			a[i + 9] = tileX;
			a[i + 10] = tileZ;
			a[i + 11] = level;
			this.n = i + FLOATS;
		}
	}

	/** Where faces go while a chunk or the frame's moving things are built. */
	static final class Target {

		final Mesh ground = new Mesh();
		final Mesh solid = new Mesh();
		final Mesh alpha = new Mesh();
		int tileX;
		int tileZ;
		int level;
		float nudge;

		void reset() {
			this.ground.reset();
			this.solid.reset();
			this.alpha.reset();
		}

		/** One triangle; p, m, n are the texture's P, M, N points when tex >= 0. */
		void tri(Mesh to, int[] a, int[] b, int[] c, float ca, float cb, float cc, float opacity, int tex, int[] p, int[] m,
			int[] n) {
			float ua = 0, wa = 0, ub = 0, wb = 0, uc = 0, wc = 0;
			if (tex >= 0) {
				float[] t = UV;
				uv(p, m, n, a, t);
				ua = t[0];
				wa = t[1];
				uv(p, m, n, b, t);
				ub = t[0];
				wb = t[1];
				uv(p, m, n, c, t);
				uc = t[0];
				wc = t[1];
			}
			to.put(a, ca, opacity, tex, ua, wa, this.nudge, this.tileX, this.tileZ, this.level);
			to.put(b, cb, opacity, tex, ub, wb, this.nudge, this.tileX, this.tileZ, this.level);
			to.put(c, cc, opacity, tex, uc, wc, this.nudge, this.tileX, this.tileZ, this.level);
		}
	}

	static final float[] UV = new float[2];

	/** A model that changes by itself, kept so it can be built again every frame. */
	static final class Moving {

		final ModelSource source;
		final int layer;
		final int yaw;
		final int x;
		final int y;
		final int z;
		final int tileX;
		final int tileZ;
		final int level;

		Moving(ModelSource source, int layer, int yaw, int x, int y, int z, int tileX, int tileZ, int level) {
			this.source = source;
			this.layer = layer;
			this.yaw = yaw;
			this.x = x;
			this.y = y;
			this.z = z;
			this.tileX = tileX;
			this.tileZ = tileZ;
			this.level = level;
		}
	}

	static final class Chunk {

		int fingerprint = Integer.MIN_VALUE;
		/** Whether any of its tiles is within the draw distance this frame; only those are checked and drawn. */
		boolean near;
		/** Never changed once built: a rebuild makes a new one, so a Frame's reference stays good. */
		Target built = new Target();
		/** Counts rebuilds, so the render thread knows when its copy on the GPU is old. */
		int version;
		final List<Moving> moving = new ArrayList<Moving>();
	}

	/** One frame's scene, made on the game thread by prepare() and drawn on the render thread. */
	static final class Frame {

		int camX;
		int camY;
		int camZ;
		int yaw;
		int pitch;
		int topLevel;
		int reach;
		int zoom;
		int centreX;
		int centreY;
		int vpX;
		int vpY;
		int vpW;
		int vpH;
		int fogTiles;
		final boolean[] near = new boolean[CHUNKS * CHUNKS];
		final Target[] built = new Target[CHUNKS * CHUNKS];
		final int[] version = new int[CHUNKS * CHUNKS];
		/** The frame's players, NPCs and everything else posed afresh. Reused: Frames are pooled. */
		final Target moving = new Target();
	}

	/**
	 * Texture layers waiting to go to the GPU, newest per layer. Filled on the game thread, emptied on
	 * the render thread at the start of each draw - so an animation step reaches the GPU even when
	 * the frame it was read for is dropped.
	 */
	static final class TextureQueue {

		private final java.util.Map<Integer, int[]> waiting = new java.util.HashMap<Integer, int[]>();

		synchronized void put(int layer, int[] texels) {
			this.waiting.put(Integer.valueOf(layer), texels);
		}

		synchronized java.util.Map<Integer, int[]> take() {
			if (this.waiting.isEmpty()) {
				return java.util.Collections.emptyMap();
			}
			java.util.Map<Integer, int[]> out = new java.util.HashMap<Integer, int[]>(this.waiting);
			this.waiting.clear();
			return out;
		}
	}

	final TextureQueue textureQueue = new TextureQueue();
	/** Each texture's pixel array as last read; Client.updateTextures swaps in a new one to animate it. Game thread. */
	private Object[] seenPixels;

	private final Chunk[] chunks = new Chunk[CHUNKS * CHUNKS];
	private World3D last;
	private final Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
	private final Set<Object> temporaries = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());

	int rebuilt;                                           // chunks built again this frame, for the log
	long lastPrepareMs;
	/** Of lastPrepareMs, microseconds: checking the chunks, and posing this frame's moving things. */
	long lastCheckUs;
	long lastMovingUs;
	long lastDrawMs;
	/** Tiles of fog at the edge of the draw distance; 0 is none. Set by the plugin's settings. */
	volatile int fogTiles;

	// OpenGL, made in init() - render thread only
	private final int[] vbo = new int[CHUNKS * CHUNKS];
	private final int[] uploadedVersion = new int[CHUNKS * CHUNKS];
	private final Target[] uploadedTarget = new Target[CHUNKS * CHUNKS];
	private final int[] groundVertices = new int[CHUNKS * CHUNKS];
	private final int[] solidVertices = new int[CHUNKS * CHUNKS];
	private int program;
	private int vao;
	private int frameVbo;
	private int alphaVbo;
	private int palette;
	private int texels;
	private FloatBuffer upload;
	private float[] sortScratch;
	private IntBuffer layer;

	GpuScene() {
		for (int i = 0; i < this.chunks.length; i++) {
			this.chunks[i] = new Chunk();
		}
	}

	// ----------------------------------------------------------------------- game thread, no OpenGL

	/** Everything the next draw() needs, read off the scene as World3D.draw left it, into `out`. */
	void prepare(Frame out, World3D scene, int camX, int camY, int camZ, int yaw, int pitch, int topLevel, int reach, int zoom,
		int centreX, int centreY, int vpX, int vpY, int vpW, int vpH) {
		long t0 = System.nanoTime();
		out.camX = camX;
		out.camY = camY;
		out.camZ = camZ;
		out.yaw = yaw & 0x7FF;
		out.pitch = pitch & 0x7FF;
		out.topLevel = topLevel;
		out.reach = reach;
		out.zoom = zoom;
		out.centreX = centreX;
		out.centreY = centreY;
		out.vpX = vpX;
		out.vpY = vpY;
		out.vpW = vpW;
		out.vpH = vpH;
		out.fogTiles = this.fogTiles;
		this.queueTextures();

		if (scene != this.last) {
			this.last = scene;
			for (Chunk c : this.chunks) {
				c.fingerprint = Integer.MIN_VALUE;
			}
		}
		this.temporaries.clear();
		for (int i = 0; i < scene.field1020; i++) {
			if (scene.field1021[i] != null) {
				this.temporaries.add(scene.field1021[i]);
			}
		}

		// ONLY WHAT IS IN REACH. The vertex shader drops every tile outside World3D.draw's own
		// square - [camera tile - reach, camera tile + reach) - so a chunk wholly outside it is neither
		// checked nor drawn this frame, and a moving thing outside it is not posed. A chunk is checked
		// again the frame it comes into reach, so it is never drawn stale.
		int ctx = camX >> 7, ctz = camZ >> 7;
		this.loX = Math.max(0, ctx - reach);
		this.hiX = Math.min(TILES, ctx + reach);
		this.loZ = Math.max(0, ctz - reach);
		this.hiZ = Math.min(TILES, ctz + reach);
		this.rebuilt = 0;
		for (int cx = 0; cx < CHUNKS; cx++) {
			for (int cz = 0; cz < CHUNKS; cz++) {
				Chunk c = this.chunks[cx * CHUNKS + cz];
				c.near = cx * CHUNK < this.hiX && cx * CHUNK + CHUNK > this.loX && cz * CHUNK < this.hiZ && cz * CHUNK + CHUNK > this.loZ;
				if (!c.near) {
					continue;
				}
				int fp = this.fingerprint(scene, cx, cz);
				if (fp != c.fingerprint) {
					c.fingerprint = fp;
					this.build(scene, cx, cz, c);
					this.rebuilt++;
				}
			}
		}

		long t1 = System.nanoTime();
		// THE THINGS THAT CHANGE BY THEMSELVES: the frame's players and NPCs, and every model the
		// chunks set aside as not plain.
		Target f = out.moving;
		f.reset();
		for (int k = 0; k < this.chunks.length; k++) {
			Chunk c = this.chunks[k];
			out.near[k] = c.near;
			out.built[k] = c.built;
			out.version[k] = c.version;
			if (!c.near) {
				continue;
			}
			for (int i = 0; i < c.moving.size(); i++) {
				Moving m = c.moving.get(i);
				if (!this.inReach(m.tileX, m.tileZ)) {
					continue;
				}
				f.tileX = m.tileX;
				f.tileZ = m.tileZ;
				f.level = m.level;
				model(f, m.layer, m.source, m.yaw, m.x, m.y, m.z);
			}
		}
		for (int i = 0; i < scene.field1020; i++) {
			Sprite e = scene.field1021[i];
			if (e != null && this.inReach(e.field82, e.field84)) {
				f.tileX = e.field82;
				f.tileZ = e.field84;
				f.level = e.field76;
				model(f, LAYER_WALL, e.field80, e.field81, e.field78, e.field77, e.field79);
			}
		}
		long t2 = System.nanoTime();
		this.lastPrepareMs = (t2 - t0) / 1000000;
		this.lastCheckUs = (t1 - t0) / 1000;
		this.lastMovingUs = (t2 - t1) / 1000;
	}

	// this frame's reach, in tiles: [lo, hi) on each axis
	private int loX;
	private int hiX;
	private int loZ;
	private int hiZ;

	private boolean inReach(int tileX, int tileZ) {
		return tileX >= this.loX && tileX < this.hiX && tileZ >= this.loZ && tileZ < this.hiZ;
	}

	/** The identity of everything on a chunk's squares, apart from this frame's moving things. */
	private int fingerprint(World3D scene, int cx, int cz) {
		int h = 1;
		for (int level = 0; level < 4; level++) {
			Square[][] squares = scene.field1018[level];
			for (int x = cx * CHUNK; x < cx * CHUNK + CHUNK; x++) {
				for (int z = cz * CHUNK; z < cz * CHUNK + CHUNK; z++) {
					for (Square s = squares[x][z]; s != null; s = s.field1402) {
						h = h * 31 + System.identityHashCode(s);
						h = h * 31 + System.identityHashCode(s.field1384);
						h = h * 31 + System.identityHashCode(s.field1385);
						h = h * 31 + System.identityHashCode(s.field1386);
						h = h * 31 + System.identityHashCode(s.field1387);
						h = h * 31 + System.identityHashCode(s.field1388);
						h = h * 31 + System.identityHashCode(s.field1389);
						h = h * 31 + s.field1394;
						for (int i = 0; i < s.field1390; i++) {
							Sprite sp = s.field1391[i];
							if (sp != null && !this.temporaries.contains(sp)) {
								h = h * 31 + System.identityHashCode(sp);
							}
						}
					}
				}
			}
		}
		return h;
	}

	/** One chunk's ground and plain models, into its own meshes; the rest into its moving list. */
	private void build(World3D scene, int cx, int cz, Chunk c) {
		Target t = new Target();
		c.built = t;
		c.version++;
		c.moving.clear();
		this.seen.clear();
		for (int level = 0; level < 4; level++) {
			Square[][] squares = scene.field1018[level];
			for (int x = cx * CHUNK; x < cx * CHUNK + CHUNK; x++) {
				for (int z = cz * CHUNK; z < cz * CHUNK + CHUNK; z++) {
					for (Square s = squares[x][z]; s != null; s = s.field1402) {
						t.tileX = x;
						t.tileZ = z;
						t.level = s.field1394;
						t.nudge = 0f;
						if (s.field1384 != null) {
							// A bridge's square (field1402) is drawn on level 0's heights, as
							// World3D.method315 is called for it.
							flat(scene, t, s.field1384, s == squares[x][z] ? level : 0, x, z);
						}
						if (s.field1385 != null) {
							shaped(t, s.field1385);
						}
						this.scenery(t, c, s, x, z);
					}
				}
			}
		}
	}

	/** What World3D.draw hands to Model.method381 for one square. */
	private void scenery(Target t, Chunk c, Square s, int x, int z) {
		Wall w = s.field1386;
		if (w != null && this.seen.add(w)) {
			this.place(t, c, LAYER_WALL, w.field1537, 0, w.field1533, w.field1532, w.field1534);
			this.place(t, c, LAYER_WALL, w.field1538, 0, w.field1533, w.field1532, w.field1534);
		}
		Decor d = s.field1387;
		if (d != null && this.seen.add(d)) {
			if ((d.field1409 & 0xFF) != 0) {
				this.place(t, c, LAYER_DECOR, d.field1411, d.field1410, d.field1407, d.field1406, d.field1408);
			} else if ((d.field1409 & 0x300) != 0) {
				// A decoration on a diagonal wall has a face for each side it is flagged for. World3D
				// picks one by where the camera is; both are drawn here and culling keeps the near one.
				int rot = d.field1410;
				if ((d.field1409 & 0x100) != 0) {
					this.place(t, c, LAYER_DECOR, d.field1411, rot * 512 + 256, d.field1407 + World3D.field1040[rot], d.field1406,
						d.field1408 + World3D.field1041[rot]);
				}
				if ((d.field1409 & 0x200) != 0) {
					this.place(t, c, LAYER_DECOR, d.field1411, rot * 512 + 1280 & 0x7FF, d.field1407 + World3D.field1042[rot],
						d.field1406, d.field1408 + World3D.field1043[rot]);
				}
			}
		}
		GroundObject objs = s.field1389;
		if (objs != null && this.seen.add(objs)) {
			this.place(t, c, LAYER_GROUND_DECOR, objs.field639, 0, objs.field637, objs.field636, objs.field638);
			this.place(t, c, LAYER_GROUND_DECOR, objs.field640, 0, objs.field637, objs.field636, objs.field638);
			this.place(t, c, LAYER_GROUND_DECOR, objs.field641, 0, objs.field637, objs.field636, objs.field638);
		}
		GroundDecor g = s.field1388;
		if (g != null && this.seen.add(g)) {
			this.place(t, c, LAYER_GROUND_DECOR, g.field1313, 0, g.field1311, g.field1310, g.field1312);
		}
		for (int i = 0; i < s.field1390; i++) {
			Sprite loc = s.field1391[i];
			// A big loc is listed on every square it covers; it belongs to the chunk of its corner.
			if (loc == null || this.temporaries.contains(loc) || loc.field82 != x || loc.field84 != z || !this.seen.add(loc)) {
				continue;
			}
			this.place(t, c, LAYER_WALL, loc.field80, loc.field81, loc.field78, loc.field77, loc.field79);
		}
	}

	/** A plain Model is built into the chunk; anything else is posed by the client each frame. */
	private void place(Target t, Chunk c, int layer, ModelSource source, int yaw, int x, int y, int z) {
		if (source == null) {
			return;
		}
		if (source instanceof Model) {
			model(t, layer, source, yaw, x, y, z);
		} else {
			c.moving.add(new Moving(source, layer, yaw, x, y, z, t.tileX, t.tileZ, t.level));
		}
	}

	/** One Model.method381: turned by yaw about its origin, moved to x, y, z, faces as the client lit them. */
	static void model(Target t, int layer, ModelSource source, int yaw, int x, int y, int z) {
		Model model;
		try {
			model = source instanceof Model ? (Model) source : source.method239();
		} catch (RuntimeException notReady) {
			return;                                         // a model whose data has not arrived yet
		}
		if (model == null || model.field1195 == 0) {
			return;
		}
		int sin = yaw == 0 ? 0 : Model.sinTable[yaw & 0x7FF];
		int cos = yaw == 0 ? 65536 : Model.cosTable[yaw & 0x7FF];
		int[][] v = vertices(model.field1195);
		for (int i = 0; i < model.field1195; i++) {
			int px = model.field1196[i], pz = model.field1198[i];
			if (yaw != 0) {
				int turned = sin * pz + cos * px >> 16;
				pz = cos * pz - sin * px >> 16;
				px = turned;
			}
			int[] at = v[i];
			at[0] = x + px;
			at[1] = y + model.field1197[i];
			at[2] = z + pz;
		}
		for (int f = 0; f < model.field1199; f++) {
			int info = model.field1206 == null ? 0 : model.field1206[f];
			if (info == -1) {
				continue;                                   // Model.method382 skips these
			}
			float opacity = model.field1208 == null ? 1f : (256 - (model.field1208[f] & 0xFF)) / 256f;
			t.nudge = NUDGE[layer] + 0.01f * (model.field1207 == null ? 0 : model.field1207[f]);
			Mesh to = opacity < 1f ? t.alpha : t.solid;
			int type = info & 3;
			int[] a = v[model.field1200[f]], b = v[model.field1201[f]], c = v[model.field1202[f]];
			if (type == 0) {
				t.tri(to, a, b, c, model.field1203[f], model.field1204[f], model.field1205[f], opacity, -1, null, null, null);
			} else if (type == 1) {
				float flat = model.field1203[f];
				t.tri(to, a, b, c, flat, flat, flat, opacity, -1, null, null, null);
			} else {
				int tf = info >> 2;
				int[] p = v[model.field1212[tf]], m = v[model.field1213[tf]], n = v[model.field1214[tf]];
				float sa = model.field1203[f];
				float sb = type == 2 ? model.field1204[f] : sa;
				float sc = type == 2 ? model.field1205[f] : sa;
				t.tri(to, a, b, c, sa, sb, sc, opacity, model.faceColour[f], p, m, n);
			}
		}
		t.nudge = 0f;
	}

	/**
	 * Scratch for one model's placed vertices, kept between calls: every moving thing is posed again
	 * each frame, and a fresh int[3] per vertex was most of what that allocated. Game thread only;
	 * Target.tri copies the numbers out, so nothing holds on to these.
	 */
	private static int[][] scratch = new int[0][];

	private static int[][] vertices(int n) {
		if (scratch.length < n) {
			int[][] grown = new int[Math.max(n, scratch.length * 2)][];
			System.arraycopy(scratch, 0, grown, 0, scratch.length);
			for (int i = scratch.length; i < grown.length; i++) {
				grown[i] = new int[3];
			}
			scratch = grown;
		}
		return scratch;
	}

	/** World3D.method315's two triangles: NE, NW, SE then SW, SE, NW, with its texture points. */
	static void flat(World3D scene, Target t, QuickGround g, int level, int x, int z) {
		int[][] h = scene.field1017[level];
		int x0 = x << 7, z0 = z << 7, x1 = x0 + 128, z1 = z0 + 128;
		int[] sw = { x0, h[x][z], z0 }, se = { x1, h[x + 1][z], z0 };
		int[] ne = { x1, h[x + 1][z + 1], z1 }, nw = { x0, h[x][z + 1], z1 };
		int tex = g.field62;
		if (tex == -1 && g.field60 == 12345678 && g.field58 == 12345678) {
			return;
		}
		if (tex != -1 || g.field60 != 12345678) {
			if (tex == -1) {
				t.tri(t.ground, ne, nw, se, g.field60, g.field61, g.field59, 1f, -1, null, null, null);
			} else if (g.field63) {
				t.tri(t.ground, ne, nw, se, g.field60, g.field61, g.field59, 1f, tex, sw, se, nw);
			} else {
				t.tri(t.ground, ne, nw, se, g.field60, g.field61, g.field59, 1f, tex, ne, nw, se);
			}
		}
		if (tex != -1 || g.field58 != 12345678) {
			t.tri(t.ground, sw, se, nw, g.field58, g.field59, g.field61, 1f, tex, sw, se, nw);
		}
	}

	/** World3D.method316's triangles, from the Ground's own world-space vertices. */
	static void shaped(Target t, Ground g) {
		for (int i = 0; i < g.field908.length; i++) {
			int tex = g.field911 == null ? -1 : g.field911[i];
			if (tex == -1 && g.field905[i] == 12345678) {
				continue;
			}
			int a = g.field908[i], b = g.field909[i], c = g.field910[i];
			int[] pa = { g.field902[a], g.field903[a], g.field904[a] };
			int[] pb = { g.field902[b], g.field903[b], g.field904[b] };
			int[] pc = { g.field902[c], g.field903[c], g.field904[c] };
			if (tex == -1) {
				t.tri(t.ground, pa, pb, pc, g.field905[i], g.field906[i], g.field907[i], 1f, -1, null, null, null);
			} else if (g.field912) {
				t.tri(t.ground, pa, pb, pc, g.field905[i], g.field906[i], g.field907[i], 1f, tex,
					new int[] { g.field902[0], g.field903[0], g.field904[0] }, new int[] { g.field902[1], g.field903[1], g.field904[1] },
					new int[] { g.field902[3], g.field903[3], g.field904[3] });
			} else {
				t.tri(t.ground, pa, pb, pc, g.field905[i], g.field906[i], g.field907[i], 1f, tex, pa, pb, pc);
			}
		}
	}

	/** Where v falls on the texture laid across P (0,0), M (1,0) and N (0,1). */
	static void uv(int[] p, int[] m, int[] n, int[] v, float[] out) {
		double fx = m[0] - p[0], fy = m[1] - p[1], fz = m[2] - p[2];
		double gx = n[0] - p[0], gy = n[1] - p[1], gz = n[2] - p[2];
		double nx = fy * gz - fz * gy, ny = fz * gx - fx * gz, nz = fx * gy - fy * gx;
		double ax = gy * nz - gz * ny, ay = gz * nx - gx * nz, az = gx * ny - gy * nx;
		double bx = ny * fz - nz * fy, by = nz * fx - nx * fz, bz = nx * fy - ny * fx;
		double dx = v[0] - p[0], dy = v[1] - p[1], dz = v[2] - p[2];
		double du = fx * ax + fy * ay + fz * az, dw = gx * bx + gy * by + gz * bz;
		if (du == 0 || dw == 0) {
			out[0] = 0;
			out[1] = 0;
			return;
		}
		out[0] = (float) ((dx * ax + dy * ay + dz * az) / du);
		out[1] = (float) ((dx * bx + dy * by + dz * bz) / dw);
	}

	// ----------------------------------------------------------------------- OpenGL, context current

	static final String VERTEX = "#version 330 core\n"
		+ "layout(location = 0) in vec3 pos;\n"
		+ "layout(location = 1) in vec4 look;\n"           // colour, opacity, texture, nudge
		+ "layout(location = 2) in vec2 tuv;\n"
		+ "layout(location = 3) in vec3 square;\n"         // tile x, tile z, level
		+ "uniform ivec3 cam;\n"
		+ "uniform vec4 rot;\n"                            // pitch sin, pitch cos, yaw sin, yaw cos
		+ "uniform vec3 view;\n"                           // viewport width, height, zoom
		+ "uniform vec2 centre;\n"
		+ "uniform ivec4 reach;\n"                         // camera tile x, z, draw distance, top level
		+ "out float shade;\n"
		+ "out vec2 uv;\n"
		+ "flat out int tex;\n"
		+ "out float alpha;\n"
		+ "out float tooNear;\n"
		+ "out float tiles;\n"                              // how far out, in tiles, for the fog
		+ "void main() {\n"
		// World3D.draw: only squares within the draw distance of the camera's tile, and on a level no
		// higher than the top level - which is how a roof comes off indoors.
		+ "  ivec2 t = ivec2(square.xy);\n"
		+ "  if (t.x < max(0, reach.x - reach.z) || t.x >= min(104, reach.x + reach.z)\n"
		+ "      || t.y < max(0, reach.y - reach.z) || t.y >= min(104, reach.y + reach.z) || int(square.z) > reach.w) {\n"
		+ "    gl_Position = vec4(2.0, 2.0, 2.0, 1.0);\n"   // outside the clip volume: the triangle goes
		+ "    return;\n"
		+ "  }\n"
		+ "  vec3 d = pos - vec3(cam);\n"
		+ "  float x1 = rot.w * d.x + rot.z * d.z;\n"
		+ "  float z1 = rot.w * d.z - rot.z * d.x;\n"
		+ "  float y1 = rot.y * d.y - rot.x * z1;\n"
		+ "  float depth = rot.x * d.y + rot.y * z1;\n"
		// THE NUDGE (NUDGE, face priority): the vertex moved look.w nearer along its own line of sight,
		// so it lands on the same pixel and only its depth changes. x, y and w all scale by s, which
		// leaves the point on the screen exactly where it was.
		// AND THE LEVEL. World3D draws the scene a level at a time, bottom up, so where two levels
		// have surfaces in the same place the higher one is painted over the lower; with a depth
		// test they were a tie, and a tie on a GPU is decided afresh at every pixel and every frame -
		// the salt-and-pepper flicker in the Barrows crypts (the owner, 30 Nov 2026), where levels
		// share a floor height. Two units a level - a 64th of a tile - settles it as World3D does.
		+ "  float nudge = look.w + square.z * 2.0;\n"
		+ "  float s = depth > nudge + 1.0 ? (depth - nudge) / depth : 1.0;\n"
		+ "  float cx = ((x1 * view.z + centre.x * depth) * 2.0 / view.x - depth) * s;\n"
		+ "  float cy = (depth - (y1 * view.z + centre.y * depth) * 2.0 / view.y) * s;\n"
		+ "  float w = depth * s;\n"
		// DEPTH AS EVERY GPU EXPECTS IT: z / w = A + B / w, which is what the rasteriser can interpolate
		// across a triangle correctly. It used to be straight-line in depth (z / w = depth scaled to
		// -1..1), and a GPU interpolates z / w linearly across the screen - so inside a big triangle,
		// the ground above all, the depth it tested against was off, by more the steeper the view,
		// and a fence or a rock standing on the ground sank into it or stood out of it by an amount
		// that changed as the camera moved: flicker on certain objects while running around (the
		// owner, 30 Nov 2026). Near plane 50 (World3D's), far plane 16384 (52 tiles across a
		// diagonal with the camera zoomed right out).
		+ "  const float N = 50.0, F = 16384.0;\n"
		+ "  gl_Position = vec4(cx, cy, (F + N) / (F - N) * w - 2.0 * F * N / (F - N), w);\n"
		+ "  shade = look.x;\n"
		+ "  alpha = look.y;\n"
		+ "  tex = int(look.z);\n"
		+ "  uv = tuv;\n"
		+ "  tooNear = depth < 50.0 ? 1.0 : 0.0;\n"
		// Square, like the draw distance itself: the fog meets its edge at the same line everywhere.
		+ "  tiles = max(abs(d.x), abs(d.z)) / 128.0;\n"
		+ "}\n";

	static final String FRAGMENT = "#version 330 core\n"
		+ "in float shade;\n"
		+ "in vec2 uv;\n"
		+ "flat in int tex;\n"
		+ "in float alpha;\n"
		+ "in float tooNear;\n"
		+ "in float tiles;\n"
		+ "uniform int dropNear;\n"
		+ "uniform vec2 fog;\n"                              // where it starts and where it is whole, in tiles"
		+ "uniform sampler2D palette;\n"
		+ "uniform usampler2DArray texels;\n"
		+ "out vec4 colour;\n"
		+ "void main() {\n"
		// How many texels one pixel covers, taken first: derivatives are only defined before a
		// fragment of the 2 x 2 block has been discarded.
		+ "  vec2 t128 = uv * 128.0;\n"
		+ "  vec2 ddx = dFdx(t128), ddy = dFdy(t128);\n"
		// World3D draws no part of a ground tile with a corner nearer than 50; models are clipped.
		+ "  if (dropNear == 1 && tooNear > 0.0) discard;\n"
		+ "  if (tex < 0) {\n"
		// A QUARTER BEFORE TRUNCATING. The colour index is up to 65535, and interpolated across a
		// triangle in floating point it is a few hundredths out - so a face whose corners all have
		// index V came out V on one pixel and V - 1 on the next, two shades of the floor in salt and
		// pepper that crawled as the camera moved (the Barrows crypts, 30 Nov 2026). Pix3D works in
		// integers and gets V. The quarter takes the error up; a pixel genuinely between two
		// indices is moved by a quarter of a step at most.
		+ "    int i = clamp(int(shade + 0.25), 0, 65535);\n"
		+ "    colour = texelFetch(palette, ivec2(i & 255, i >> 8), 0);\n"
		+ "  } else {\n"
		// THE LEVEL: the full texture while a texel is a pixel or more, a smaller averaged copy as
		// they shrink below that. Sampled whole at a distance or nearly edge-on, a 128 x 128 texture
		// picks one texel in many per pixel, a different one each frame the camera moves: noise
		// that crawls (the owner's flicker at Barrows, 30 Nov 2026). Pix3D never shows that - at
		// those angles it clamps to the texture's edge colour - so neither should this.
		+ "    float rho = max(dot(ddx, ddx), dot(ddy, ddy));\n"
		+ "    int lod = clamp(int(floor(0.5 * log2(max(rho, 1.0)))), 0, 7);\n"
		// Pix3D.textureRaster clamps rather than wraps, and a texel of 0 is a hole
		+ "    ivec2 p = clamp(ivec2(floor(t128)), ivec2(0), ivec2(127)) >> lod;\n"
		// The copies sit side by side in one 192 x 128 sheet a texture (see SHEET_X, SHEET_Y).
		+ "    const ivec2 sheet[8] = ivec2[8](ivec2(0, 0), ivec2(128, 0), ivec2(128, 64), ivec2(160, 64), ivec2(176, 64),\n"
		+ "      ivec2(184, 64), ivec2(188, 64), ivec2(190, 64));\n"
		+ "    uint c = texelFetch(texels, ivec3(sheet[lod] + p, tex), 0).r;\n"
		+ "    if (c == 0u) discard;\n"
		// Pix3D.getTexels' four brightness steps, picked by bits 4-5 of the shade, halved by bit 6
		+ "    int s = clamp(int(shade), 0, 127);\n"
		+ "    int step = (s >> 4) & 3;\n"
		+ "    if (step == 1) c = (c - (c >> 3)) & 0xF8F8FFu;\n"
		+ "    else if (step == 2) c = (c - (c >> 2)) & 0xF8F8FFu;\n"
		+ "    else if (step == 3) c = (c - (c >> 2) - (c >> 3)) & 0xF8F8FFu;\n"
		+ "    c = c >> uint(s >> 6);\n"
		+ "    colour = vec4(float((c >> 16) & 255u), float((c >> 8) & 255u), float(c & 255u), 255.0) / 255.0;\n"
		+ "  }\n"
		// FOG fades to black, the colour past the draw distance in every 2006 frame, so the world ends
		// in a fade rather than a hard line. Off (start == end) unless the player turns it on.
		+ "  if (fog.y > fog.x) colour.rgb *= 1.0 - clamp((tiles - fog.x) / (fog.y - fog.x), 0.0, 1.0);\n"
		+ "  colour.a = alpha;\n"
		+ "}\n";

	void init() {
		this.program = GpuPresenter.Canvas.program(VERTEX, FRAGMENT);
		this.vao = glGenVertexArrays();
		this.frameVbo = glGenBuffers();
		this.alphaVbo = glGenBuffers();

		{
			java.nio.ByteBuffer pal = BufferUtils.createByteBuffer(65536 * 4);
			for (int i = 0; i < 65536; i++) {
				int rgb = Pix3D.colourTable[i];
				pal.put((byte) (rgb >> 16)).put((byte) (rgb >> 8)).put((byte) rgb).put((byte) 255);
			}
			pal.flip();
			this.palette = glGenTextures();
			glBindTexture(GL_TEXTURE_2D, this.palette);
			glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 256, 256, 0, GL_RGBA, GL_UNSIGNED_BYTE, pal);
			glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
			glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
		}
		// Room for every texture, filled from the queue: the game thread queues all of them on its
		// first prepare(), and each animated one again as it moves.
		this.texels = glGenTextures();
		glBindTexture(GL_TEXTURE_2D_ARRAY, this.texels);
		// ONE SHEET A TEXTURE, 192 x 128: the texture itself, and its smaller copies packed down the
		// right (SHEET_X, SHEET_Y). Not GL mip levels: on an integer texture those came back as
		// garbage from at least one driver (Mesa's llvmpipe drew every far wall as rainbow noise),
		// and a sheet read at level 0 only asks of a driver what the rest of this already does.
		glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_R32UI, SHEET_W, 128, Pix3D.TEXTURE_COUNT, 0, GL_RED_INTEGER, GL_UNSIGNED_INT,
			(IntBuffer) null);
		glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
		glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
	}

	/**
	 * THE TEXTURES, read on the game thread: every one the first time, and after that each animated one
	 * - water, lava, the fountain - whose pixel array Client.updateTextures has swapped. Each goes on
	 * the queue as its 128 x 128 texels, its first brightness step as Pix3D.getTexels builds it (in low
	 * detail getTexels makes them 64 x 64, and each texel is then drawn as a 2 x 2 block).
	 */
	private void queueTextures() {
		int count = Pix3D.TEXTURE_COUNT;
		boolean first = this.seenPixels == null;
		if (first) {
			this.seenPixels = new Object[count];
		}
		for (int t = 0; t < count; t++) {
			Object now = Pix3D.textures[t] == null ? null : Pix3D.textures[t].pixels;
			if (first || now != this.seenPixels[t]) {
				this.seenPixels[t] = now;
				this.textureQueue.put(t, texels(t));
			}
		}
	}

	/** One texture's 128 x 128 texels, from Pix3D.getTexels. Game thread. */
	private static int[] texels(int t) {
		int[] from = Pix3D.getTexels(t);
		int[] out = new int[128 * 128];
		boolean small = from.length < 65536;
		for (int y = 0; y < 128; y++) {
			for (int x = 0; x < 128; x++) {
				out[y * 128 + x] = small ? from[(y >> 1) * 64 + (x >> 1)] : from[y * 128 + x];
			}
		}
		return out;
	}

	/** The layers the game thread has queued, onto the GPU. Render thread. */
	private void uploadTextures() {
		java.util.Map<Integer, int[]> layers = this.textureQueue.take();
		if (layers.isEmpty()) {
			return;
		}
		if (this.layer == null) {
			this.layer = BufferUtils.createIntBuffer(128 * 128);
		}
		glBindTexture(GL_TEXTURE_2D_ARRAY, this.texels);
		for (java.util.Map.Entry<Integer, int[]> e : layers.entrySet()) {
			int[] level = e.getValue();
			for (int l = 0, size = 128; l < MIP_LEVELS; l++, size >>= 1) {
				if (l > 0) {
					level = half(level, size * 2);
				}
				this.layer.clear();
				this.layer.put(level, 0, size * size).flip();
				glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, SHEET_X[l], SHEET_Y[l], e.getKey().intValue(), size, size, 1, GL_RED_INTEGER,
					GL_UNSIGNED_INT, this.layer);
			}
		}
	}

	/** 128 x 128 down to 1 x 1. */
	static final int MIP_LEVELS = 8;
	/** Where each copy sits in a texture's sheet - the same table as the fragment shader's. */
	static final int[] SHEET_X = { 0, 128, 128, 160, 176, 184, 188, 190 };
	static final int[] SHEET_Y = { 0, 0, 64, 64, 64, 64, 64, 64 };
	static final int SHEET_W = 192;

	/**
	 * The next level down: each texel the average of the 2 x 2 above it. A texel of 0 is a hole
	 * (Pix3D draws nothing there), so holes are left out of the average, and the texel is a hole
	 * itself only when most of its four were - a fence keeps its bars at a distance and a grille its
	 * gaps. An average that comes out 0 is made 1, the darkest colour that is not a hole.
	 * Every average is masked as Pix3D's colours are (see the comment inside).
	 */
	static int[] half(int[] from, int size) {
		int h = size / 2;
		int[] out = new int[h * h];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < h; x++) {
				int r = 0, g = 0, b = 0, n = 0;
				for (int k = 0; k < 4; k++) {
					int c = from[(y * 2 + (k >> 1)) * size + x * 2 + (k & 1)];
					if (c != 0) {
						r += c >> 16 & 255;
						g += c >> 8 & 255;
						b += c & 255;
						n++;
					}
				}
				if (n >= 2) {
					// & 0xF8F8FF, as every colour in a Pix3D texture is: the shader's brightness steps
					// - (c - (c >> 3)) & 0xF8F8FF - subtract a whole packed colour at once, which only
					// keeps the channels apart when the low three bits of red and green are clear.
					// Left in, an average borrowed across channels and came out as rainbow noise.
					int c = ((r / n) << 16 | (g / n) << 8 | b / n) & 0xF8F8FF;
					out[y * h + x] = c == 0 ? 1 : c;
				}
			}
		}
		return out;
	}

	/**
	 * Draws the prepared scene into the window rectangle (x, y, w, h) - framebuffer pixels, y from
	 * the top - that the viewport covers on the screen.
	 */
	void draw(Frame f, int x, int y, int w, int h, int framebufferH) {
		if (f == null || w <= 0 || h <= 0) {
			return;
		}
		long t0 = System.nanoTime();
		this.uploadTextures();
		glEnable(GL_SCISSOR_TEST);
		glViewport(x, framebufferH - y - h, w, h);
		glScissor(x, framebufferH - y - h, w, h);
		glClearColor(0f, 0f, 0f, 1f);
		glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
		glEnable(GL_DEPTH_TEST);
		glDepthFunc(GL_LESS);
		glUseProgram(this.program);
		glUniform3i(glGetUniformLocation(this.program, "cam"), f.camX, f.camY, f.camZ);
		glUniform4f(glGetUniformLocation(this.program, "rot"), Model.sinTable[f.pitch] / 65536f,
			Model.cosTable[f.pitch] / 65536f, Model.sinTable[f.yaw] / 65536f, Model.cosTable[f.yaw] / 65536f);
		glUniform3f(glGetUniformLocation(this.program, "view"), f.vpW, f.vpH, f.zoom);
		glUniform2f(glGetUniformLocation(this.program, "centre"), f.centreX, f.centreY);
		glUniform4i(glGetUniformLocation(this.program, "reach"), f.camX >> 7, f.camZ >> 7, f.reach, f.topLevel);
		int fogDepth = Math.max(0, Math.min(f.fogTiles, f.reach));
		glUniform2f(glGetUniformLocation(this.program, "fog"), f.reach - fogDepth, f.reach);
		glUniform1i(glGetUniformLocation(this.program, "palette"), 0);
		glUniform1i(glGetUniformLocation(this.program, "texels"), 1);
		glActiveTexture(GL_TEXTURE0);
		glBindTexture(GL_TEXTURE_2D, this.palette);
		glActiveTexture(GL_TEXTURE1);
		glBindTexture(GL_TEXTURE_2D_ARRAY, this.texels);
		glActiveTexture(GL_TEXTURE0);
		glBindVertexArray(this.vao);
		int dropNear = glGetUniformLocation(this.program, "dropNear");

		// The kept chunks: ground without culling and with near tiles dropped, then models culled as
		// Model.method382 culls them (counter-clockwise is the face it draws, with this projection).
		glFrontFace(GL_CCW);
		glCullFace(GL_BACK);
		for (int k = 0; k < f.near.length; k++) {
			if (!f.near[k] || f.built[k] == null) {
				continue;
			}
			// A chunk built again since it went up - or one never sent - goes up now. The Target is
			// the Frame's, which nobody changes, so the game thread building the next one is no race.
			if (this.uploadedTarget[k] != f.built[k] || this.uploadedVersion[k] != f.version[k]) {
				this.uploadChunk(k, f.built[k], f.version[k]);
			}
			if (this.groundVertices[k] + this.solidVertices[k] == 0) {
				continue;
			}
			glBindBuffer(GL_ARRAY_BUFFER, this.vbo[k]);
			attributes();
			glDisable(GL_CULL_FACE);
			glUniform1i(dropNear, 1);
			glDrawArrays(GL_TRIANGLES, 0, this.groundVertices[k]);
			glEnable(GL_CULL_FACE);
			glUniform1i(dropNear, 0);
			glDrawArrays(GL_TRIANGLES, this.groundVertices[k], this.solidVertices[k]);
		}

		// This frame's moving things.
		Target m = f.moving;
		if (m.solid.n > 0) {
			glBindBuffer(GL_ARRAY_BUFFER, this.frameVbo);
			glBufferData(GL_ARRAY_BUFFER, this.buffer(m.solid.v, m.solid.n), GL_STREAM_DRAW);
			attributes();
			glDrawArrays(GL_TRIANGLES, 0, m.solid.vertices());
		}

		// See-through faces last, farthest first, blended, without writing depth.
		int alphaFloats = m.alpha.n;
		for (int k = 0; k < f.near.length; k++) {
			alphaFloats += f.near[k] && f.built[k] != null ? f.built[k].alpha.n : 0;
		}
		if (alphaFloats > 0) {
			float[] all = this.sortScratch == null || this.sortScratch.length < alphaFloats ? new float[alphaFloats] : this.sortScratch;
			this.sortScratch = all;
			int at = 0;
			for (int k = 0; k < f.near.length; k++) {
				if (!f.near[k] || f.built[k] == null) {
					continue;
				}
				System.arraycopy(f.built[k].alpha.v, 0, all, at, f.built[k].alpha.n);
				at += f.built[k].alpha.n;
			}
			System.arraycopy(m.alpha.v, 0, all, at, m.alpha.n);
			at += m.alpha.n;
			glBindBuffer(GL_ARRAY_BUFFER, this.alphaVbo);
			glBufferData(GL_ARRAY_BUFFER, this.backToFront(f, all, at), GL_STREAM_DRAW);
			attributes();
			glEnable(GL_BLEND);
			glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
			glDepthMask(false);
			glDrawArrays(GL_TRIANGLES, 0, at / FLOATS);
			glDepthMask(true);
			glDisable(GL_BLEND);
		}
		glDisable(GL_CULL_FACE);
		glDisable(GL_DEPTH_TEST);
		glDisable(GL_SCISSOR_TEST);
		this.lastDrawMs = (System.nanoTime() - t0) / 1000000;
	}

	private void uploadChunk(int k, Target t, int version) {
		this.uploadedTarget[k] = t;
		this.uploadedVersion[k] = version;
		this.groundVertices[k] = t.ground.vertices();
		this.solidVertices[k] = t.solid.vertices();
		if (this.vbo[k] == 0) {
			this.vbo[k] = glGenBuffers();
		}
		int n = t.ground.n + t.solid.n;
		FloatBuffer fb = BufferUtils.createFloatBuffer(Math.max(1, n));
		fb.put(t.ground.v, 0, t.ground.n).put(t.solid.v, 0, t.solid.n).flip();
		glBindBuffer(GL_ARRAY_BUFFER, this.vbo[k]);
		glBufferData(GL_ARRAY_BUFFER, fb, GL_STATIC_DRAW);
	}

	private FloatBuffer buffer(float[] v, int n) {
		if (this.upload == null || this.upload.capacity() < n) {
			this.upload = BufferUtils.createFloatBuffer(Math.max(n, 1024) * 2);
		}
		this.upload.clear();
		this.upload.put(v, 0, n).flip();
		return this.upload;
	}

	private static void attributes() {
		int stride = FLOATS * 4;
		glVertexAttribPointer(0, 3, GL_FLOAT, false, stride, 0L);
		glEnableVertexAttribArray(0);
		glVertexAttribPointer(1, 4, GL_FLOAT, false, stride, 12L);
		glEnableVertexAttribArray(1);
		glVertexAttribPointer(2, 2, GL_FLOAT, false, stride, 24L);
		glEnableVertexAttribArray(2);
		glVertexAttribPointer(3, 3, GL_FLOAT, false, stride, 36L);
		glEnableVertexAttribArray(3);
	}

	/** See-through triangles, farthest first by the depth of their middle - Model.method382's order. */
	private FloatBuffer backToFront(Frame f, float[] all, int n) {
		final int per = FLOATS * 3;
		int tris = n / per;
		Integer[] order = new Integer[tris];
		final float[] depth = new float[tris];
		float ps = Model.sinTable[f.pitch] / 65536f, pc = Model.cosTable[f.pitch] / 65536f;
		float ys = Model.sinTable[f.yaw] / 65536f, yc = Model.cosTable[f.yaw] / 65536f;
		for (int t = 0; t < tris; t++) {
			order[t] = t;
			float dx = 0, dy = 0, dz = 0;
			for (int v = 0; v < 3; v++) {
				dx += all[t * per + v * FLOATS] - f.camX;
				dy += all[t * per + v * FLOATS + 1] - f.camY;
				dz += all[t * per + v * FLOATS + 2] - f.camZ;
			}
			depth[t] = ps * dy + pc * (yc * dz - ys * dx);
		}
		Arrays.sort(order, new java.util.Comparator<Integer>() {

			public int compare(Integer a, Integer b) {
				return Float.compare(depth[b], depth[a]);
			}
		});
		FloatBuffer out = n <= (this.upload == null ? 0 : this.upload.capacity()) ? this.upload : BufferUtils.createFloatBuffer(n * 2);
		this.upload = out;
		out.clear();
		for (int t = 0; t < tris; t++) {
			out.put(all, order[t] * per, per);
		}
		out.flip();
		return out;
	}
}
