package jagex2.client;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import jagex2.dash3d.CollisionMap;
import jagex2.dash3d.Occlude;
import jagex2.dash3d.Sprite;
import jagex2.dash3d.World;
import jagex2.dash3d.World3D;
import jagex2.io.OnDemand;

/**
 * EXTENDED MAP LOADING (the GPU plugin's, as RuneLite's; DeathPlateau-Bugs#146): a second scene, for
 * the GPU to draw and nothing else, of the map squares round the game's own 104 x 104 tiles.
 *
 * The game's scene is all the server works in - walking, clicking, what is where - and is 104 tiles
 * a side; the draw distance of 52 already reaches its edge. Past it the world is only scenery, and
 * the map files for it are on the client (or the server hands them over, as it does any map file).
 * So this builds the ground and scenery of a scene `margin` tiles wider on every side, the same way
 * Client.buildScene builds the game's, and the GPU draws the part outside the game's scene from it.
 * Nothing in it is clickable, nothing moves, and no NPC or player is in it - the server only sends
 * those close by anyway. Doors and the like are as the map has them.
 *
 * Game thread only: the build uses the game's static caches (LocType, models), as World does.
 */
public final class FarScene {

	/** The most it reaches past the game's scene, tiles: five chunks, as RuneLite's extended loading. */
	public static final int MAX_MARGIN = 40;
	/** Below this much heap (a 32-bit Java's 256 MB) it is not built: the scene is about 3x the game's. */
	static final long MIN_HEAP = 400L * 1024 * 1024;
	/** How often, at most, the models for the scene are checked for while waiting on them. */
	static final int CHECK_EVERY = 25;
	/**
	 * At most this many of its files asked for at once, and only while nothing else is waiting: the
	 * game's own scene comes first. Asked for all at once, its files queued ahead of the next area's
	 * own, and walking into a new area took longer to load (seen in the live harness, 30 Nov 2026).
	 */
	static final int AT_ONCE = 4;

	/** Tiles wanted past the game's scene on each side, a whole number of chunks; 0 is off. Any thread. */
	static volatile int wanted;

	private final OnDemand onDemand;

	// the game's scene this is round: its south-west tile in the world, and whether it is an instance
	private int areaX = -1;
	private int areaZ = -1;
	private boolean instanced;

	// what is being gathered: the map files, by file number, and the bytes as they come
	private int planX = -1;
	private int planZ = -1;
	private int planMargin;
	private int[] squares;
	private int[] landFiles;
	private int[] locFiles;
	private final Map<Integer, byte[]> files = new HashMap<Integer, byte[]>();
	private final Set<Integer> missing = new HashSet<Integer>();
	private final Set<Integer> asked = new HashSet<Integer>();
	private int waitTicks;

	// the result, for the GPU
	private volatile World3D scene;
	private volatile int margin;
	private volatile int version;
	/** How long the last build took, ms: for the log and the frame timings. */
	long lastBuildMs;

	FarScene(OnDemand onDemand) {
		this.onDemand = onDemand;
	}

	/** The built scene, or null; its margin and version go with it. */
	public World3D scene() {
		return this.scene;
	}

	public int margin() {
		return this.margin;
	}

	public int version() {
		return this.version;
	}

	/** Sets the tiles wanted past the game's scene: rounded down to whole chunks, at most MAX_MARGIN. */
	public static void want(int tiles) {
		wanted = Math.max(0, Math.min(MAX_MARGIN, tiles)) / 8 * 8;
	}

	/** Whether this Java has the memory for it. */
	public static boolean roomFor() {
		return Runtime.getRuntime().maxMemory() >= MIN_HEAP;
	}

	/** The game built its scene: this one follows it. */
	void areaLoaded(int baseX, int baseZ, boolean instance) {
		this.areaX = baseX;
		this.areaZ = baseZ;
		this.instanced = instance;
	}

	/** A map file came past (archive 3 or 93). */
	void arrived(int file, byte[] data) {
		Integer key = Integer.valueOf(file);
		if (this.landFiles == null || !this.wants(file)) {
			return;
		}
		if (data == null) {
			this.missing.add(key);
		} else {
			this.files.put(key, data);
		}
	}

	private boolean wants(int file) {
		for (int i = 0; i < this.landFiles.length; i++) {
			if (this.landFiles[i] == file || this.locFiles[i] == file) {
				return true;
			}
		}
		return false;
	}

	/** Lets go of everything: off, out of memory's way. */
	void drop() {
		this.scene = null;
		this.margin = 0;
		this.landFiles = null;
		this.locFiles = null;
		this.squares = null;
		this.files.clear();
		this.missing.clear();
		this.asked.clear();
		this.planX = -1;
	}

	/** Whether the game's own scene is loaded (not mid-load): set by the caller each frame. */
	private boolean sceneIdle;

	/** Once a frame, game thread: asks for what it needs, and builds when it all has come. */
	void tick(boolean sceneLoaded) {
		this.sceneIdle = sceneLoaded;
		int m = wanted;
		if (m == 0 || this.instanced || this.areaX < 0 || !roomFor()) {
			if (this.scene != null || this.landFiles != null) {
				this.drop();
			}
			return;
		}
		if (this.scene != null && this.planX == this.areaX && this.planZ == this.areaZ && this.planMargin == m) {
			return;                                        // built, for this area
		}
		if (this.planX != this.areaX || this.planZ != this.areaZ || this.planMargin != m || this.landFiles == null) {
			this.plan(m);
		}
		if (!this.gathered()) {
			return;
		}
		if (this.waitTicks++ % CHECK_EVERY != 0) {
			return;                                        // models: checked every CHECK_EVERY frames
		}
		if (!this.modelsReady()) {
			return;
		}
		long t0 = System.nanoTime();
		World3D built = this.build();
		this.lastBuildMs = (System.nanoTime() - t0) / 1000000;
		DevLog.log("GPU", "extended map: " + (this.squares.length) + " map squares round the scene built in " + this.lastBuildMs + "ms");
		this.margin = this.planMargin;
		this.scene = built;
		this.version++;
		// the bytes are in the scene now
		this.files.clear();
	}

	/** Which map squares cover the scene this wide, and their files. */
	private void plan(int m) {
		this.scene = null;
		this.planX = this.areaX;
		this.planZ = this.areaZ;
		this.planMargin = m;
		this.waitTicks = 0;
		this.files.clear();
		this.missing.clear();
		this.asked.clear();
		int x0 = (this.areaX - m) >> 6, x1 = (this.areaX + 104 + m - 1) >> 6;
		int z0 = (this.areaZ - m) >> 6, z1 = (this.areaZ + 104 + m - 1) >> 6;
		int n = (x1 - x0 + 1) * (z1 - z0 + 1);
		this.squares = new int[n];
		this.landFiles = new int[n];
		this.locFiles = new int[n];
		int i = 0;
		for (int mx = x0; mx <= x1; mx++) {
			for (int mz = z0; mz <= z1; mz++) {
				this.squares[i] = (mx << 8) + mz;
				this.landFiles[i] = mx < 0 || mz < 0 ? -1 : this.onDemand.getMapFile(mx, mz, 0);
				this.locFiles[i] = mx < 0 || mz < 0 ? -1 : this.onDemand.getMapFile(mx, mz, 1);
				i++;
			}
		}
	}

	/** Whether every file has come (or is known missing); asks once for each that has not. */
	private boolean gathered() {
		boolean all = true;
		for (int i = 0; i < this.squares.length; i++) {
			all &= this.have(this.landFiles[i]);
			all &= this.have(this.locFiles[i]);
		}
		return all;
	}

	private boolean have(int file) {
		if (file < 0) {
			return true;
		}
		Integer key = Integer.valueOf(file);
		if (this.files.containsKey(key) || this.missing.contains(key)) {
			return true;
		}
		// only while the game's scene is loaded and nothing else is waiting, a few at a time
		if (!this.asked.contains(key) && this.sceneIdle && this.onDemand.remaining() < AT_ONCE) {
			this.asked.add(key);
			this.onDemand.request(3, file);
		}
		return false;
	}

	/** Whether every loc's models are loaded (asking for those that are not), as Client.checkScene does. */
	private boolean modelsReady() {
		int size = 104 + 2 * this.planMargin;
		boolean ready = true;
		for (int i = 0; i < this.squares.length; i++) {
			byte[] locs = this.files.get(Integer.valueOf(this.locFiles[i]));
			if (locs != null) {
				ready &= World.method29(this.offX(i), this.offZ(i), locs, size);
			}
		}
		return ready;
	}

	private int offX(int i) {
		return (this.squares[i] >> 8) * 64 - (this.planX - this.planMargin);
	}

	private int offZ(int i) {
		return (this.squares[i] & 0xFF) * 64 - (this.planZ - this.planMargin);
	}

	/**
	 * The scene, as Client.buildScene builds the game's - land, holes filled, scenery, then lit - but
	 * wider, with a collision map nothing reads, and with what the game's own scene shares in statics
	 * kept as it was: World3D's occluders (a new World3D empties them), World's light (each build
	 * nudges it) and the level count World leaves.
	 */
	private World3D build() {
		int m = this.planMargin;
		int size = 104 + 2 * m;
		int baseX = this.planX - m, baseZ = this.planZ - m;
		int[] counts = World3D.field1050.clone();
		Occlude[][] occluders = new Occlude[World3D.field1051.length][];
		for (int l = 0; l < occluders.length; l++) {
			occluders[l] = World3D.field1051[l].clone();
		}
		Sprite[] temporaries = World3D.field1039.clone();
		int light = World.field104, ambient = World.field126, levels = World.field113;
		try {
			World.noOccluders = true;
			int[][][] heights = new int[4][size + 1][size + 1];
			byte[][][] flags = new byte[4][size][size];
			CollisionMap[] collision = new CollisionMap[4];
			for (int l = 0; l < 4; l++) {
				collision[l] = new CollisionMap(size, size);
			}
			World world = new World(heights, flags, size, size);
			for (int i = 0; i < this.squares.length; i++) {
				byte[] land = this.files.get(Integer.valueOf(this.landFiles[i]));
				if (land != null) {
					world.method22(this.offZ(i), baseZ, this.offX(i), land, baseX, collision);
				}
			}
			for (int i = 0; i < this.squares.length; i++) {
				byte[] land = this.files.get(Integer.valueOf(this.landFiles[i]));
				// a hole in the overworld is filled, as the game fills its own (not underground)
				if (land == null && (this.planZ >> 3) + 6 < 800) {
					world.method28(this.offX(i), this.offZ(i), 64, 64);
				}
			}
			World3D scene = new World3D(heights, size, 4, size);
			for (int i = 0; i < this.squares.length; i++) {
				byte[] locs = this.files.get(Integer.valueOf(this.locFiles[i]));
				if (locs != null) {
					world.method27(this.offZ(i), collision, this.offX(i), scene, locs);
				}
			}
			world.method15(collision, scene);
			scene.method275(0);
			return scene;
		} finally {
			World.noOccluders = false;
			World.field104 = light;
			World.field126 = ambient;
			World.field113 = levels;
			System.arraycopy(counts, 0, World3D.field1050, 0, counts.length);
			for (int l = 0; l < occluders.length; l++) {
				System.arraycopy(occluders[l], 0, World3D.field1051[l], 0, occluders[l].length);
			}
			System.arraycopy(temporaries, 0, World3D.field1039, 0, temporaries.length);
		}
	}
}
