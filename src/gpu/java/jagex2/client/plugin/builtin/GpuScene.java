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
	/**
	 * EXTENDED MAP LOADING: the far scene (jagex2.client.FarScene) is the game's scene and up to
	 * MAX_MARGIN tiles more each side; its chunks outside the game's scene get slots after the game's.
	 */
	static final int FAR_CHUNKS = (TILES + 2 * jagex2.client.FarScene.MAX_MARGIN) / CHUNK;
	static final int SLOTS = CHUNKS * CHUNKS + FAR_CHUNKS * FAR_CHUNKS;
	static final int FLOATS = 24;                          // see Mesh

	/** Straight up, in the game's axes (y is down). */
	static final float[] UP = { 0f, -1f, 0f };

	static final int LAYER_GROUND = 0;
	static final int LAYER_WALL = 1;                       // walls and locs
	static final int LAYER_GROUND_DECOR = 2;
	static final int LAYER_DECOR = 3;                      // wall decorations
	/**
	 * How far each layer is moved towards the camera for the depth test, in world units, standing in
	 * for World3D's paint order: a wall decoration painted after its wall shows even where it is set a
	 * little into it, and a ground decoration beats the ground under it. Model's face priority adds
	 * PRIORITY_STEP a step. Both far smaller than any real gap between two things.
	 * A wall decoration's is 16: Lumbridge castle kitchen's pans hang 16 deep from the wall line and
	 * dip into the wall, and the game paints them whole over it (at 4 their backs were cut off).
	 */
	static final float[] NUDGE = { 0f, 0f, 1f, 16f };
	/**
	 * A face priority step, in world units. Model paints a higher priority over a lower one, so the
	 * star on Lumbridge castle's blue rugs - priority 1, in the very plane of the rug's priority 0 -
	 * always shows. At 0.01 a step the graphics card could not tell the two apart and the rug won
	 * (the owner's screenshot, 30 Nov 2026). Priority 11 is 2.75: still under the 15 between a ground
	 * decoration's nudge and a wall decoration's, so no priority reorders the layers.
	 */
	static final float PRIORITY_STEP = 0.25f;
	/**
	 * A face priority step for a PLAYER's or NPC's model, in world units (DeathPlateau-Bugs#190). A worn
	 * cape is built the way the game paints it, not the way a depth test sees it: the skill capes'
	 * picture on the back sits a long way behind the cape's outer layer (the Fishing cape's about 28
	 * units, because the picture is flat and the cape slopes) and shows only because Model paints
	 * priority 6 over priority 0 whatever the depth. At 0.25 a step the cape's back won and the picture
	 * was gone with the GPU or HD plugin on. Within one actor's model the priority is the paint order,
	 * so here it is given the room to be: 5 units a step, 45 for priority 9. Still under a wall's thickness,
	 * and only ever towards the camera, so a person is not shown through a wall they stand beside.
	 * Priorities 10 and 11 are the depth-sorted buckets (Model flushes them by depth among 0, 3 and 5):
	 * they take a middle step, ACTOR_SORTED_PRIORITY's.
	 */
	static final float ACTOR_PRIORITY_STEP = 5f;
	static final int ACTOR_SORTED_PRIORITY = 3;

	/** The nudge a face's priority gives it: see PRIORITY_STEP and ACTOR_PRIORITY_STEP. */
	static float priorityNudge(int priority, boolean actor) {
		if (!actor) {
			return PRIORITY_STEP * priority;
		}
		return ACTOR_PRIORITY_STEP * (priority >= 10 ? ACTOR_SORTED_PRIORITY : priority);
	}
	/**
	 * How far a tile one step further from the camera's tile is pushed back in the depth test: the
	 * game paints the nearer tile over it (see the vertex shader). More than the 4 units between the
	 * Port Sarim ships' porthole glass and the hull trim in front of it, and still a sixteenth of a
	 * tile, so only things in all but the same place are reordered.
	 */
	static final float TILE_STEP = 8f;
	/**
	 * THE GROUND, PUSHED BACK in the depth test only (not on the screen), by this much. World3D paints
	 * a tile's ground first and what stands on it after, so a model whose feet reach below a slope -
	 * a blue dragon's front legs on Taverly's slopes (a player, 30 Nov 2026) - is still drawn whole.
	 * With a depth test the ground hid them. A quarter-and-a-bit of a tile; something that far behind
	 * a crest of ground can show over it, which World3D's painting does too.
	 * Only ground with nothing under it: an upper floor is left where it is (see build).
	 */
	static final float GROUND_SINK = -48f;

	/**
	 * Nineteen floats a vertex: x, y, z, colour, opacity, texture, nudge, tile x, tile z, level, and the
	 * face's texture points P, M and N (x, y, z each; 0 for a plain face). Colour is a Pix3D.colourTable
	 * index (HSL) for a plain face, the shade (0 bright, 127 dark) for a textured one; texture is -1 for
	 * a plain face.
	 *
	 * P, M AND N, NOT A U AND V. Pix3D does not pin a texture to a face's corners: for each pixel it
	 * follows the line of sight out to the texture's own plane, through P, M and N, and reads the
	 * texture where it lands. A tree's canopy lays one texture plane over several faces, so the sides,
	 * square to that plane, still show leaves - seen along the line of sight, shifting a little as the
	 * camera moves. Corners projected straight onto the plane, as this used to, flattened those sides
	 * into streaks (the owner, 30 Nov 2026: "all trees look wrong"). The fragment shader now does what
	 * Pix3D.textureTriangle does.
	 */
	static final class Mesh {

		static final float[] EMPTY = new float[0];

		/**
		 * Empty until the first face: every chunk slot - 698 of them with the far scene's - starts with a
		 * Target, most never built, and three 18 KB arrays each were 38 MB made (and kept) every time the
		 * GPU plugin started.
		 */
		float[] v = EMPTY;
		int n;                                              // floats used

		void reset() {
			this.n = 0;
		}

		/**
		 * Lets go of the floats once they are on the graphics card. A chunk's ground and solid
		 * meshes are read once, by uploadChunk, and the copy kept on the Java side was most of the
		 * plugin's memory: 25 tiles of world held about 150 MB, which a 32-bit Java 8 (256 MB in all)
		 * cannot spare - two players ran out at once (DeathPlateau-Bugs#137).
		 */
		void release() {
			this.v = EMPTY;
			this.n = 0;
		}

		int vertices() {
			return this.n / FLOATS;
		}

		void put(int[] p, float colour, float opacity, int tex, float nudge, int tileX, int tileZ, int level, int[] tp, int[] tm,
			int[] tn, float[] normal, float unlit, float shadow) {
			if (this.n + FLOATS > this.v.length) {
				this.v = Arrays.copyOf(this.v, Math.max(FLOATS * 3 * 64, this.v.length * 2));
			}
			float[] a = this.v;
			int i = this.n;
			a[i] = p[0];
			a[i + 1] = p[1];
			a[i + 2] = p[2];
			a[i + 3] = colour;
			a[i + 4] = opacity;
			a[i + 5] = tex;
			a[i + 6] = nudge;
			a[i + 7] = tileX;
			a[i + 8] = tileZ;
			a[i + 9] = level;
			if (tp != null) {
				a[i + 10] = tp[0];
				a[i + 11] = tp[1];
				a[i + 12] = tp[2];
				a[i + 13] = tm[0];
				a[i + 14] = tm[1];
				a[i + 15] = tm[2];
				a[i + 16] = tn[0];
				a[i + 17] = tn[1];
				a[i + 18] = tn[2];
			} else {
				for (int k = 10; k < 19; k++) {
					a[i + k] = 0f;
				}
			}
			// FOR THE HD PLUGIN (DeathPlateau-Bugs#146), ignored by the plain GPU shader: the surface's
			// normal (world axes, y down, pointing out of the surface), its unlit 16-bit HSL colour
			// (-1: none known, the baked colour is used), and the ground's baked loc shadow.
			a[i + 19] = normal[0];
			a[i + 20] = normal[1];
			a[i + 21] = normal[2];
			a[i + 22] = unlit;
			a[i + 23] = shadow;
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
		/** The next triangle's normals, unlit colour and baked shadows, for the HD shader. */
		float[] na = UP, nb = UP, nc = UP;
		float unlit = -1f;
		float sa, sb, sc;

		/** No HD data: straight up, no unlit colour, no shadow. */
		void plain() {
			this.na = this.nb = this.nc = UP;
			this.unlit = -1f;
			this.sa = this.sb = this.sc = 0f;
		}

		void reset() {
			this.ground.reset();
			this.solid.reset();
			this.alpha.reset();
		}

		/** One triangle; p, m, n are the texture's P, M, N points when tex >= 0. */
		void tri(Mesh to, int[] a, int[] b, int[] c, float ca, float cb, float cc, float opacity, int tex, int[] p, int[] m,
			int[] n) {
			// a plain face's P is its three corners' heights above their root when it is a plant's (marked by
			// M being ZERO3, see model) - the wind's - and nothing otherwise
			boolean kept = tex >= 0 || (p != null && m == ZERO3);
			to.put(a, ca, opacity, tex, this.nudge, this.tileX, this.tileZ, this.level, kept ? p : null, m, n, this.na, this.unlit, this.sa);
			to.put(b, cb, opacity, tex, this.nudge, this.tileX, this.tileZ, this.level, kept ? p : null, m, n, this.nb, this.unlit, this.sb);
			to.put(c, cc, opacity, tex, this.nudge, this.tileX, this.tileZ, this.level, kept ? p : null, m, n, this.nc, this.unlit, this.sc);
		}
	}

	/**
	 * A model that changes by itself, kept so it can be built again every frame. It is read off the
	 * square's wall, decoration, item pile, ground decoration or loc (`holder`, and which of its
	 * models: `slot`) each frame, not kept: a loc animation (LOC_ANIM) puts a new ClientLocAnim on
	 * the same holder, and the multicannon gets one every turn (DeathPlateau-Bugs#163).
	 */
	static final class Moving {

		final ModelSource source;
		final Object holder;
		final int slot;
		final int layer;
		final int yaw;
		final int x;
		final int y;
		final int z;
		final int tileX;
		final int tileZ;
		final int level;

		Moving(ModelSource source, Object holder, int slot, int layer, int yaw, int x, int y, int z, int tileX, int tileZ, int level) {
			this.source = source;
			this.holder = holder;
			this.slot = slot;
			this.layer = layer;
			this.yaw = yaw;
			this.x = x;
			this.y = y;
			this.z = z;
			this.tileX = tileX;
			this.tileZ = tileZ;
			this.level = level;
		}

		/** The model its holder carries now, as World3D.draw reads it. */
		ModelSource current() {
			return slotOf(this.holder, this.slot, this.source);
		}
	}

	/**
	 * Which of a holder's models a slot names: a wall's two (0, 1), an item pile's three (0-2), and the
	 * one of a wall decoration, ground decoration or loc (0). `otherwise` when there is no holder.
	 */
	static ModelSource slotOf(Object holder, int slot, ModelSource otherwise) {
		if (holder instanceof Sprite) {
			return ((Sprite) holder).field80;
		} else if (holder instanceof Wall) {
			return slot == 0 ? ((Wall) holder).field1537 : ((Wall) holder).field1538;
		} else if (holder instanceof Decor) {
			return ((Decor) holder).field1411;
		} else if (holder instanceof GroundDecor) {
			return ((GroundDecor) holder).field1313;
		} else if (holder instanceof GroundObject) {
			GroundObject o = (GroundObject) holder;
			return slot == 0 ? o.field639 : slot == 1 ? o.field640 : o.field641;
		}
		return otherwise;
	}

	/**
	 * What a chunk's fingerprint takes from one model: a plain Model by its identity, since it is built
	 * into the chunk's mesh; anything else only as "posed each frame", since that is read again every
	 * frame anyway. So a loc that starts to animate (a plain cannon given LOC_ANIM's ClientLocAnim)
	 * builds its chunk once more, and one handed a fresh animation every game tick does not.
	 */
	static int shape(ModelSource source) {
		return source == null ? 0 : source instanceof Model ? System.identityHashCode(source) : 1;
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
		/** Emptied while it waits its turn to be built (prepare's BUILD_BUDGET). */
		boolean waiting;
		/** The point lights standing on it (DeathPlateau-Bugs#146, phase 2), LIGHT floats each. */
		final List<float[]> lights = new ArrayList<float[]>();
	}

	// ------------------------------------------------------------ point lights (#146, phase 2)

	/** Per light: x, y, z, reach (world units), red, green, blue, flicker (a phase, or -1), level. */
	static final int LIGHT = 9;
	/**
	 * How the HD light's brightness becomes the game's lightness steps: 1.0 is a colour as it was
	 * made. Sun and sky on flat open ground come to about 0.5, which this makes about 0.8 - where the
	 * game's own light (L = 96 + slope, over 128) puts it.
	 */
	static final float LIGHT_SCALE = 1.7f;

	/** The most chunks built in one frame (see prepare). */
	static final int BUILD_BUDGET = 8;
	/** prepare's scratch: the near chunks whose contents changed, as { cx, cz, fingerprint }. */
	private final List<int[]> stale = new ArrayList<int[]>();

	/** Where the underground begins, in world tiles north: every cave, crypt and dungeon is past it. */
	static final int UNDERGROUND_Z = 6400;
	/** Whether a camera this far into a scene that starts at this world z is underground. */
	static boolean underground(int sceneBaseZ, int camZ) {
		return sceneBaseZ + (camZ >> 7) >= UNDERGROUND_Z;
	}

	/** The game's water texture: every river, pond and fountain the live probes looked at is it. */
	static final int WATER_TEXTURE = 1;
	/** The game's other water: the fountain, the animated water and the swamp's gungy water. */
	static final int[] WATER_TEXTURES = { WATER_TEXTURE, 17, 24, 25 };
	/**
	 * Lava, the fire cape's lava and the imbue sparkle: they give their own light, so HD does not
	 * darken them. Texture 40 is called jungleleaf4 in the pack, but its picture is the fire cape's
	 * molten lava and only fire capes wear it (the Fire cape, the fire max cape and Nieve's model):
	 * no plant in the game uses it.
	 */
	static final int FIRE_CAPE_TEXTURE = 40;
	static final int[] GLOWING_TEXTURES = { 31, FIRE_CAPE_TEXTURE, 51 };
	/** Lava crust: dark rock with lava in its cracks, which glow. */
	static final int LAVA_CRUST_TEXTURE = 50;
	/** Railings, marble and chain mail: they catch a little shine from the sun. */
	static final int[] SHINY_TEXTURES = { 12, 15, 37 };
	/**
	 * THE HD TEXTURES (the HD plugin's "HD textures" setting): CC0 materials from ambientCG, each tinted
	 * to the colour and contrast of the game texture it stands in for. Where they come from is in
	 * src/main/resources/deathplateau/hd/textures/NOTICE.txt. Game texture ids, and the file for each.
	 * 117HD's own where one fits (CC0 and BSD-2-Clause, see the notice), ambientCG's otherwise. Not the
	 * planks: from the camera's distance any photo's boards blur to plain brown, where the game's show
	 * every one (Bob's axes, 30 Nov 2026).
	 */
	static final int[] HD_TEXTURE_IDS = { 2, 5, 6, 15, 16, 18, 19, 31, 32, 43, 46, 47, 49 };
	static final String[] HD_TEXTURE_FILES = { "wall", "darkwood", "roof", "marble", "wood2", "thatched", "cargonet", "lava", "bark",
		"stone_tiles", "pebblefloor", "rockwall", "canvas" };
	/**
	 * THE GROUND'S DETAIL (the same setting): grey, balanced on the middle, multiplied into the game's
	 * own ground colour as 117HD does, so the colours stay the game's. Which one by the ground's unlit
	 * colour (see hdGround), after the layers above.
	 */
	static final String[] HD_GROUND_FILES = { "ground_grass", "ground_dirt", "ground_sand", "ground_snow", "ground_gravel",
		"model_rock", "model_grime" };
	/** Lava: the game moves it down its texture, so the HD one moves too, this much a second. */
	static final float HD_LAVA_SCROLL = 0.05f;
	static final int HD_TEXTURE_SIZE = 256;

	/**
	 * AREAS (phase 3): where the sky and the fog are not the plain day's. Each: west, south, east, north
	 * in world tiles; sky red, green, blue (0-1); fog depth in tiles; the sun's and the sky light's share.
	 * The first that holds the camera counts; anywhere else is the HD plugin's own Sky colour and Fog.
	 */
	static final float[][] AREAS = {
		// Morytania: Canifis, Mort Myre, the Barrows, Port Phasmatys - grey-green and murky
		{ 3400, 3200, 3900, 3600, 0.40f, 0.44f, 0.40f, 14, 0.7f, 1f, 1f },
		// the Wilderness, north of the ditch - a dull, smoky sky
		{ 2944, 3523, 3392, 3968, 0.50f, 0.46f, 0.43f, 10, 0.8f, 1f, 0.5f },
		// the Kharidian desert, south of Al Kharid's gate - a hot, pale haze
		{ 3136, 2752, 3520, 3160, 0.82f, 0.78f, 0.66f, 10, 1.05f, 1.05f, 0f },
	};

	/** The area holding a world tile, or null for the plain day. */
	static float[] area(int worldX, int worldZ) {
		for (float[] a : AREAS) {
			if (worldX >= a[0] && worldZ >= a[1] && worldX < a[2] && worldZ < a[3]) {
				return a;
			}
		}
		return null;
	}

	/**
	 * UNDERGROUND the sun's light still comes, at this share and without its shadows: the game lights a
	 * cave's walls from the side as it lights a hill's, and with only the even sky light they lost the
	 * faces that give them their shape (Taverly dungeon, the owner, 30 Nov 2026).
	 */
	static final float UNDERGROUND_SUN = 0.75f;

	/** Indoors (a roof taken off): more of the sky's light, as through windows and doors. */
	static final float INDOOR_SKY = 1.7f;

	/** Underground: no sun, a dim cool sky light, and the torches doing the lighting. */
	static final float UNDERGROUND_SKY = 1.35f;
	static final float UNDERGROUND_LIGHTS = 0.4f;

	/** As many as the HD shader takes in one frame: the nearest to the camera. */
	static final int MAX_LIGHTS = 32;

	/**
	 * WHAT GIVES LIGHT, by the words in a loc's name - the same few kinds 117HD lights first: flames,
	 * lamps, and what glows. Each: the words, then reach in tiles, red, green, blue, flicker (1 or 0).
	 * Whole words only, so "Grange" is not a range and "Fireproof" is not a fire.
	 */
	static final Object[][] LIGHTS = {
		{ new String[] { "torch", "torches", "sconce" }, 5f, 1.00f, 0.56f, 0.22f, 1f },
		{ new String[] { "fire", "fireplace", "campfire", "bonfire", "firepit" }, 6f, 1.00f, 0.50f, 0.16f, 1f },
		{ new String[] { "brazier" }, 6f, 1.00f, 0.52f, 0.18f, 1f },
		{ new String[] { "candle", "candles", "candlestick" }, 3f, 1.00f, 0.74f, 0.40f, 1f },
		{ new String[] { "chandelier" }, 5f, 1.00f, 0.76f, 0.44f, 1f },
		{ new String[] { "lamp", "lantern", "lamppost" }, 5f, 1.00f, 0.82f, 0.56f, 0f },
		{ new String[] { "furnace" }, 5f, 1.00f, 0.45f, 0.14f, 1f },
		{ new String[] { "range", "stove" }, 3f, 1.00f, 0.50f, 0.18f, 1f },
		{ new String[] { "lava" }, 4f, 1.00f, 0.34f, 0.08f, 1f },
	};

	/** Scratch for gatherLights: every candidate light this frame, and its distance. Game thread only. */
	private final List<float[]> candidates = new ArrayList<float[]>();

	/**
	 * This frame's lights: those on near chunks, on a level that is drawn (a lamp upstairs is not lit
	 * while the floor above is off), the MAX_LIGHTS nearest the camera's spot.
	 */
	void gatherLights(Frame out, final int camX, final int camZ, int topLevel) {
		this.candidates.clear();
		for (float[] l : this.dynamic) {
			if (l[8] <= topLevel) {
				this.candidates.add(l);
			}
		}
		for (Chunk c : this.chunks) {
			if (!c.near) {
				continue;
			}
			for (float[] l : c.lights) {
				if (l[8] <= topLevel && this.inReach((int) l[0] >> 7, (int) l[2] >> 7)) {
					this.candidates.add(l);
				}
			}
		}
		if (this.candidates.size() > MAX_LIGHTS) {
			java.util.Collections.sort(this.candidates, new java.util.Comparator<float[]>() {

				public int compare(float[] a, float[] b) {
					float da = (a[0] - camX) * (a[0] - camX) + (a[2] - camZ) * (a[2] - camZ);
					float db = (b[0] - camX) * (b[0] - camX) + (b[2] - camZ) * (b[2] - camZ);
					return Float.compare(da, db);
				}
			});
		}
		int n = Math.min(MAX_LIGHTS, this.candidates.size());
		for (int i = 0; i < n; i++) {
			System.arraycopy(this.candidates.get(i), 0, out.lights, i * LIGHT, LIGHT);
		}
		out.lightCount = n;
	}

	/** A loc's light by its id, looked up once: null for none. Game thread only. */
	private final java.util.HashMap<Integer, float[]> lightKinds = new java.util.HashMap<Integer, float[]>();

	float[] lightKind(int locId) {
		Integer key = Integer.valueOf(locId);
		if (this.lightKinds.containsKey(key)) {
			return this.lightKinds.get(key);
		}
		float[] kind = null;
		try {
			kind = lightKind(jagex2.config.LocType.method561(locId).field1630);
		} catch (RuntimeException notLoaded) {
			kind = null;
		}
		this.lightKinds.put(key, kind);
		return kind;
	}

	/** The light a name gives - reach in tiles, red, green, blue, flicker - or null. */
	static float[] lightKind(String name) {
		return byWords(LIGHTS, name);
	}

	/** The first kind in a table whose words include a whole word of the name: its light, or null. */
	static float[] byWords(Object[][] table, String name) {
		if (name == null) {
			return null;
		}
		String[] words = name.toLowerCase(java.util.Locale.ROOT).split("[^a-z]+");
		for (Object[] kind : table) {
			for (String want : (String[]) kind[0]) {
				for (String word : words) {
					if (word.equals(want)) {
						return new float[] { (Float) kind[1], (Float) kind[2], (Float) kind[3], (Float) kind[4], (Float) kind[5] };
					}
				}
			}
		}
		return null;
	}

	/**
	 * NPCS THAT GLOW, by the words in their names, as locs: fire, lava and the like as a fire; ghosts,
	 * spirits and wisps a pale blue. Whole words, as the locs'.
	 */
	static final Object[][] NPC_LIGHTS = {
		{ new String[] { "fire", "flame", "flames", "lava", "magma", "inferno", "pyrefiend" }, 4f, 1f, 0.55f, 0.2f, 1f },
		{ new String[] { "ghost", "ghosts", "spirit", "wisp", "ghast", "shade", "revenant", "banshee" }, 2.5f, 0.5f, 0.7f, 1f, 0f },
	};

	/** An NPC's light by its name (reach, red, green, blue, flicker), or null. */
	static float[] npcLight(String name) {
		return byWords(NPC_LIGHTS, name);
	}

	/** This frame's lights on moving things: NPCs that glow, spells' flashes, projectiles, graphics. */
	private final List<float[]> dynamic = new ArrayList<float[]>();
	private final java.util.IdentityHashMap<Object, float[]> npcLights = new java.util.IdentityHashMap<Object, float[]>();
	private final java.util.IdentityHashMap<Object, Integer> spotAnimIds = new java.util.IdentityHashMap<Object, Integer>();
	private static final float[] NONE = new float[0];

	/**
	 * LIGHTS THAT MOVE (DeathPlateau-Bugs#146, as 117HD's NPC, animation and projectile lights): an NPC
	 * whose name glows (NPC lights), and a spell's flash on whoever casts it or is hit, a projectile in
	 * flight and a graphic on a tile (Spell lights) - each from its spot animation's kind
	 * (SpotAnimLights), at chest height. Game thread, each frame.
	 */
	private void dynamicLights(World3D scene, HdLight light) {
		this.dynamic.clear();
		if (light == null || light.pointStrength <= 0f || (!light.npcLights && !light.spellLights)) {
			return;
		}
		for (int i = 0; i < scene.field1020; i++) {
			Sprite e = scene.field1021[i];
			if (e == null || !this.inReach(e.field82, e.field84)) {
				continue;
			}
			ModelSource src = e.field80;
			float[] kind = null;
			if (light.spellLights && src instanceof jagex2.dash3d.ClientEntity) {
				jagex2.dash3d.ClientEntity who = (jagex2.dash3d.ClientEntity) src;
				if (who.field1161 != -1 && who.field1162 != -1) {
					kind = SpotAnimLights.of(who.field1161);
				}
			}
			if (kind == null && light.npcLights && src instanceof jagex2.dash3d.ClientNpc) {
				Object type = ((jagex2.dash3d.ClientNpc) src).field1370;
				if (type != null) {
					float[] k = this.npcLights.get(type);
					if (k == null) {
						k = npcLight(((jagex2.config.NpcType) type).field1455);
						this.npcLights.put(type, k == null ? NONE : k);
					}
					kind = k == NONE ? null : k;
				}
			}
			if (kind == null && light.spellLights && src instanceof jagex2.dash3d.ClientProj) {
				kind = SpotAnimLights.of(this.spotAnimId(((jagex2.dash3d.ClientProj) src).field974));
			}
			if (kind == null && light.spellLights && src instanceof jagex2.dash3d.MapSpotAnim) {
				kind = SpotAnimLights.of(this.spotAnimId(((jagex2.dash3d.MapSpotAnim) src).field1530));
			}
			if (kind != null) {
				int x = e.field78, z = e.field79;
				this.dynamic.add(new float[] { x, e.field77 - 100f, z, kind[0] * 128f, kind[1], kind[2], kind[3],
					kind[4] > 0f ? (x * 0.013f + z * 0.029f) % 6.283f : -1f, e.field76 });
			}
		}
	}

	/** The frame's players and NPCs, the MAX_ACTORS nearest the camera's spot. */
	static void gatherActors(Frame out, World3D scene, int camX, int camZ) {
		int n = 0;
		float[] best = new float[MAX_ACTORS];
		for (int i = 0; i < scene.field1020; i++) {
			Sprite e = scene.field1021[i];
			if (e == null || !(e.field80 instanceof jagex2.dash3d.ClientEntity)) {
				continue;
			}
			float d = (float) (e.field78 - camX) * (e.field78 - camX) + (float) (e.field79 - camZ) * (e.field79 - camZ);
			int at = n < MAX_ACTORS ? n++ : -1;
			if (at < 0) {
				int worst = 0;
				for (int k = 1; k < MAX_ACTORS; k++) {
					worst = best[k] > best[worst] ? k : worst;
				}
				if (d >= best[worst]) {
					continue;
				}
				at = worst;
			}
			best[at] = d;
			out.actors[at * 3] = e.field78;
			out.actors[at * 3 + 1] = e.field77;
			out.actors[at * 3 + 2] = e.field79;
		}
		out.actorCount = n;
	}

	/** A spot animation's number, from the game's table of them: looked up once. */
	private int spotAnimId(jagex2.config.SpotAnimType type) {
		if (type == null) {
			return -1;
		}
		Integer id = this.spotAnimIds.get(type);
		if (id == null) {
			id = Integer.valueOf(-1);
			jagex2.config.SpotAnimType[] all = jagex2.config.SpotAnimType.field1297;
			for (int i = 0; all != null && i < all.length; i++) {
				if (all[i] == type) {
					id = Integer.valueOf(i);
					break;
				}
			}
			this.spotAnimIds.put(type, id);
		}
		return id.intValue();
	}

	/**
	 * A loc's light, if it gives one, onto its chunk: three-quarters of the way up its model (where a
	 * flame or a lamp's glass is), or a little over head height for a model posed afresh each frame.
	 */
	private void light(Chunk c, int typecode, ModelSource source, int x, int y, int z, int level) {
		if ((typecode >> 29 & 0x3) != 2) {
			return;                                         // not a loc
		}
		float[] kind = this.lightKind(typecode >> 14 & 0x7FFF);
		if (kind == null) {
			return;
		}
		float top = -96f;
		if (source instanceof Model) {
			Model m = (Model) source;
			int min = 0;
			for (int i = 0; i < m.field1195; i++) {
				min = Math.min(min, m.field1197[i]);
			}
			if (min < 0) {
				top = min * 0.75f;
			}
		}
		c.lights.add(new float[] { x, y + top, z, kind[0] * 128f, kind[1], kind[2], kind[3],
			kind[4] > 0f ? (x * 0.013f + z * 0.029f) % 6.283f : -1f, level });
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
		/**
		 * The game's own draw distance, without what extended map loading adds to `reach`: what the
		 * sun's shadow map covers (shadowReach). DeathPlateau-Bugs#164.
		 */
		int gameReach;
		int zoom;
		int centreX;
		int centreY;
		int vpX;
		int vpY;
		int vpW;
		int vpH;
		int fogTiles;
		final boolean[] near = new boolean[SLOTS];
		/** The chunks the sun's shadow pass draws: near, and within shadowReach of the camera. */
		final boolean[] shadowNear = new boolean[SLOTS];
		final Target[] built = new Target[SLOTS];
		final int[] version = new int[SLOTS];
		/** The frame's players, NPCs and everything else posed afresh. Reused: Frames are pooled. */
		final Target moving = new Target();
		/**
		 * Underground (DeathPlateau-Bugs#146, phase 3): the camera is in a cave, a crypt or a dungeon -
		 * the map past world z 6400, as the game lays out every underground area. No sky there.
		 */
		boolean underground;
		/** The camera's world tile, for the area it is in (sky, fog: phase 3). */
		int worldX;
		int worldZ;
		/** This frame's point lights, nearest the camera first: LIGHT floats each. */
		final float[] lights = new float[MAX_LIGHTS * LIGHT];
		int lightCount;
		/** The ground's height under the camera's tile: where ground fog lies from. */
		float groundY;
		/** The players and NPCs nearest the camera, x, y, z each: they push grass aside (HD's wind). */
		final float[] actors = new float[MAX_ACTORS * 3];
		int actorCount;
	}

	/**
	 * Texture layers waiting to go to the GPU, newest per layer. Filled on the game thread, emptied on
	 * the render thread at the start of each draw - so an animation step reaches the GPU even when
	 * the frame it was read for is dropped.
	 */
	static final class TextureQueue {

		/** By layer, null where nothing waits. Swapped whole with the render thread's empty one. */
		private int[][] waiting = new int[0][];
		private boolean any;
		/**
		 * Arrays the render thread has sent and given back, for the next texels() to fill. The animated
		 * textures (water, lava, the fountain) are read again every frame, and a new 64 KB array each
		 * time was a steady stream of garbage on the game thread.
		 */
		private final java.util.ArrayDeque<int[]> spare = new java.util.ArrayDeque<int[]>();

		synchronized int[] spare() {
			int[] a = this.spare.poll();
			return a != null ? a : new int[128 * 128];
		}

		synchronized void recycle(int[] a) {
			if (a != null && this.spare.size() < 16) {
				this.spare.push(a);
			}
		}

		synchronized void put(int layer, int[] texels) {
			if (layer >= this.waiting.length) {
				this.waiting = Arrays.copyOf(this.waiting, Math.max(layer + 1, 64));
			}
			if (this.waiting[layer] != null) {
				this.recycle(this.waiting[layer]);       // a newer one came before it went up
			}
			this.waiting[layer] = texels;
			this.any = true;
		}

		/**
		 * What waits, by layer, in exchange for `empty` (all null, which becomes the queue's): null when
		 * nothing does. The caller sends the layers, nulls them and recycles the arrays.
		 */
		synchronized int[][] take(int[][] empty) {
			if (!this.any) {
				return null;
			}
			int[][] full = this.waiting;
			this.waiting = empty != null && empty.length >= full.length ? empty : new int[full.length][];
			this.any = false;
			return full;
		}
	}

	final TextureQueue textureQueue = new TextureQueue();
	/** Each texture's pixel array as last read; Client.updateTextures swaps in a new one to animate it. Game thread. */
	private Object[] seenPixels;

	private final Chunk[] chunks = new Chunk[CHUNKS * CHUNKS];
	/** The far scene's chunks (FAR_CHUNKS a side), and the far scene and version they were built from. */
	private final Chunk[] farChunks = new Chunk[FAR_CHUNKS * FAR_CHUNKS];
	private World3D lastFar;
	private int lastFarVersion = -1;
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
	private final int[] vbo = new int[SLOTS];
	private final int[] uploadedVersion = new int[SLOTS];
	private final Target[] uploadedTarget = new Target[SLOTS];
	private final int[] groundVertices = new int[SLOTS];
	private final int[] solidVertices = new int[SLOTS];
	/**
	 * EACH CHUNK'S SEE-THROUGH FACES, kept on the card (DeathPlateau-Bugs#223). They used to be copied
	 * out of every near chunk, sorted triangle by triangle and sent again every frame, though a chunk
	 * does not change between its rebuilds: at the TzHaar city 8 to 10 million floats a frame, from the
	 * 71 Sulphur vents' steam, and a render thread that took 64 to 98 ms against Varrock's 14. Now a
	 * chunk's faces go up once, sorted for the camera it was drawn from, and are sorted again only when
	 * the camera has turned or moved a long way (see alphaStale), a couple of chunks a frame.
	 */
	private final int[] chunkAlphaVbo = new int[SLOTS];
	private final int[] alphaVertices = new int[SLOTS];
	private final Target[] alphaTarget = new Target[SLOTS];
	/** Where the chunk's see-through faces are, middle of them: x, y, z - what the chunks are ordered by. */
	private final float[][] alphaCentre = new float[SLOTS][];
	private final Target[] alphaTargetCentre = new Target[SLOTS];
	/** The camera the chunk's buffer was last sorted for: x, z, yaw, pitch. */
	private final int[] alphaSortX = new int[SLOTS];
	private final int[] alphaSortZ = new int[SLOTS];
	private final int[] alphaSortYaw = new int[SLOTS];
	private final int[] alphaSortPitch = new int[SLOTS];
	/** Where the next frame's look for stale chunks starts, so no chunk is always the one left till last. */
	private int resortFrom;
	/** The depths of the triangles backToFront last sorted, in the order it put them. */
	private float[] lastSortedDepth;
	private int program;
	/** The HD shader (#146), 0 when it would not compile. */
	private int hdProgram;
	/** The sun's depth-only pass, and the shadow map it fills: made at the size asked, again when it changes. */
	private int shadowProgram;
	/** The sky behind the world when day and night are on; 0 when it would not compile. */
	private int skyProgram;
	private int shadowFbo;
	private int shadowTex;
	private int shadowMade;
	/** This frame's point lights, as glUniform4fv takes them. Render thread only. */
	private final float[] lightPos = new float[MAX_LIGHTS * 4];
	private final float[] lightColour = new float[MAX_LIGHTS * 4];
	/** The sun's view this frame, as glUniformMatrix4fv takes it (column by column). */
	private final float[] lightMatrix = new float[16];
	/** Whether the last frame was drawn with it - for the live harness and the frame-timings panel. */
	volatile boolean drewHd;
	/** Render thread: init has run once already. */
	private boolean initialised;
	/** Set by the render thread's init, read by the game thread's prepare: build every chunk again. */
	private volatile boolean rebuildAll;
	private int vao;
	private int frameVbo;
	private int alphaVbo;
	private int palette;
	private int texels;
	/** The HD textures' array, made the first time the setting is on; 0 until then, -1 if they would not load. */
	private int hdTextures;
	/** The anisotropic filtering last set on it, -1 for none yet. */
	private int anisotropySet = -1;
	/** Their normal maps, layer for layer (flat where a texture has none). */
	private int hdNormals;
	private FloatBuffer upload;
	private float[] sortScratch;
	private IntBuffer layer;

	GpuScene() {
		for (int i = 0; i < this.chunks.length; i++) {
			this.chunks[i] = new Chunk();
		}
		for (int i = 0; i < this.farChunks.length; i++) {
			this.farChunks[i] = new Chunk();
		}
	}

	// ----------------------------------------------------------------------- game thread, no OpenGL

	/** Everything the next draw() needs, read off the scene as World3D.draw left it, into `out`. */
	void prepare(Frame out, World3D scene, int camX, int camY, int camZ, int yaw, int pitch, int topLevel, int reach, int zoom,
		int centreX, int centreY, int vpX, int vpY, int vpW, int vpH) {
		long t0 = System.nanoTime();
		if (this.rebuildAll) {
			this.rebuildAll = false;
			for (Chunk c : this.chunks) {
				c.fingerprint = Integer.MIN_VALUE;
			}
		}
		out.camX = camX;
		out.camY = camY;
		out.camZ = camZ;
		out.yaw = yaw & 0x7FF;
		out.pitch = pitch & 0x7FF;
		out.topLevel = topLevel;
		// EXTENDED MAP LOADING: as far again as the far scene reaches past the game's
		World3D far = jagex2.client.GpuHost.farScene();
		int farMargin = far == null ? 0 : jagex2.client.GpuHost.farMargin();
		int farVersion = far == null ? -1 : jagex2.client.GpuHost.farVersion();
		out.gameReach = reach;
		reach += farMargin;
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
		this.stale.clear();
		for (int cx = 0; cx < CHUNKS; cx++) {
			for (int cz = 0; cz < CHUNKS; cz++) {
				Chunk c = this.chunks[cx * CHUNKS + cz];
				c.near = cx * CHUNK < this.hiX && cx * CHUNK + CHUNK > this.loX && cz * CHUNK < this.hiZ && cz * CHUNK + CHUNK > this.loZ;
				if (!c.near) {
					continue;
				}
				int fp = this.fingerprint(scene, cx, cz);
				if (fp != c.fingerprint) {
					this.stale.add(new int[] { cx, cz, fp });
				}
			}
		}
		// AT MOST BUILD_BUDGET CHUNKS A FRAME, the nearest the camera first. Built all at once - a new
		// region, or the plugin just switched on - every chunk's mesh sat on the Java side at the same
		// moment, before any went to the graphics card and was let go: more than a 32-bit Java 8's
		// 256 MB once HD made each vertex bigger (DeathPlateau-Bugs#137, #146). A few at a time, each
		// batch is on the card and freed before the next. One still waiting draws nothing, not what it
		// held before (the last region's ground, in the wrong place).
		if (this.stale.size() > BUILD_BUDGET) {
			final int ccx = camX >> 10, ccz = camZ >> 10;
			java.util.Collections.sort(this.stale, new java.util.Comparator<int[]>() {

				public int compare(int[] a, int[] b) {
					return Math.max(Math.abs(a[0] - ccx), Math.abs(a[1] - ccz)) - Math.max(Math.abs(b[0] - ccx), Math.abs(b[1] - ccz));
				}
			});
		}
		for (int i = 0; i < this.stale.size(); i++) {
			int[] w = this.stale.get(i);
			Chunk c = this.chunks[w[0] * CHUNKS + w[1]];
			if (i < BUILD_BUDGET) {
				c.fingerprint = w[2];
				this.build(scene, w[0], w[1], c);
				this.rebuilt++;
			} else if (!c.waiting) {
				c.built = new Target();                     // nothing, until its turn comes
				c.version++;
				c.moving.clear();
				c.lights.clear();
				c.waiting = true;
			}
		}

		this.prepareFar(far, farMargin, farVersion, camX, camZ, reach);
		this.dynamicLights(scene, hd);
		this.gatherLights(out, camX, camZ, topLevel);
		gatherActors(out, scene, camX, camZ);
		int[][] ground = scene.field1017[0];
		out.groundY = ground[Math.max(0, Math.min(ground.length - 1, camX >> 7))][Math.max(0, Math.min(ground[0].length - 1, camZ >> 7))];
		out.underground = underground(jagex2.client.GpuHost.sceneBaseZ(), camZ);
		out.worldX = jagex2.client.GpuHost.sceneBaseX() + (camX >> 7);
		out.worldZ = jagex2.client.GpuHost.sceneBaseZ() + (camZ >> 7);

		long t1 = System.nanoTime();
		// THE THINGS THAT CHANGE BY THEMSELVES: the frame's players and NPCs, and every model the
		// chunks set aside as not plain.
		Target f = out.moving;
		f.reset();
		cull = this.view.set(out, shadowLight(hd, out)) ? this.view : null;
		try {
			this.poseMoving(out, scene, far, farMargin, f);
		} finally {
			cull = null;
		}
		long t2 = System.nanoTime();
		this.lastPrepareMs = (t2 - t0) / 1000000;
		this.lastCheckUs = (t1 - t0) / 1000;
		this.lastMovingUs = (t2 - t1) / 1000;
	}

	/** The frame's moving things into f, and every chunk's state into out. Game thread. */
	private void poseMoving(Frame out, World3D scene, World3D far, int farMargin, Target f) {
		int camX = out.camX, camZ = out.camZ;
		int sunX = camX >> 7, sunZ = camZ >> 7, sunReach = shadowReach(out.gameReach);
		for (int k = 0; k < this.chunks.length; k++) {
			Chunk c = this.chunks[k];
			out.near[k] = c.near;
			out.shadowNear[k] = c.near && shadowChunk(k / CHUNKS * CHUNK, k % CHUNKS * CHUNK, sunX, sunZ, sunReach);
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
				model(f, m.layer, m.current(), m.yaw, m.x, m.y, m.z);
			}
		}
		for (int i = 0; i < scene.field1020; i++) {
			Sprite e = scene.field1021[i];
			if (e != null && this.inReach(e.field82, e.field84)) {
				f.tileX = e.field82;
				f.tileZ = e.field84;
				f.level = e.field76;
				model(f, LAYER_WALL, e.field80, e.field81, e.field78, e.field77, e.field79, e.field80 instanceof jagex2.dash3d.ClientEntity);
			}
		}
		for (int j = 0; j < this.farChunks.length; j++) {
			Chunk c = this.farChunks[j];
			int k = CHUNKS * CHUNKS + j;
			out.near[k] = c.near && far != null;
			out.shadowNear[k] = out.near[k]
				&& shadowChunk(j / FAR_CHUNKS * CHUNK - farMargin, j % FAR_CHUNKS * CHUNK - farMargin, sunX, sunZ, sunReach);
			out.built[k] = c.built;
			out.version[k] = c.version;
			if (!out.near[k]) {
				continue;
			}
			// a far chunk's animated scenery, posed where it is in the game's scene
			for (int i = 0; i < c.moving.size(); i++) {
				Moving m = c.moving.get(i);
				f.tileX = m.tileX - farMargin;
				f.tileZ = m.tileZ - farMargin;
				f.level = m.level;
				model(f, m.layer, m.current(), m.yaw, m.x - farMargin * 128, m.y, m.z - farMargin * 128);
			}
		}
	}

	/**
	 * The far scene's chunks: those outside the game's scene and in reach, built once each (within
	 * what is left of BUILD_BUDGET this frame, nearest first) and moved into the game's scene's
	 * tiles. A new far scene - a new area, or the setting changed - starts them all again.
	 */
	private void prepareFar(World3D far, int margin, int farVersion, int camX, int camZ, int reach) {
		if (far != this.lastFar || farVersion != this.lastFarVersion) {
			this.lastFar = far;
			this.lastFarVersion = farVersion;
			for (Chunk c : this.farChunks) {
				c.built = new Target();
				c.version++;
				c.moving.clear();
				c.lights.clear();
				c.near = false;
				c.waiting = true;                           // waiting to be built
			}
		}
		if (far == null) {
			return;
		}
		int side = (TILES + 2 * margin) / CHUNK;
		int ctx = camX >> 7, ctz = camZ >> 7;
		List<int[]> todo = new ArrayList<int[]>();
		for (int fx = 0; fx < FAR_CHUNKS; fx++) {
			for (int fz = 0; fz < FAR_CHUNKS; fz++) {
				Chunk c = this.farChunks[fx * FAR_CHUNKS + fz];
				int x0 = fx * CHUNK - margin, z0 = fz * CHUNK - margin;   // in the game's scene's tiles
				boolean inside = x0 >= 0 && x0 < TILES && z0 >= 0 && z0 < TILES;
				c.near = fx < side && fz < side && !inside && x0 < ctx + reach && x0 + CHUNK > ctx - reach && z0 < ctz + reach
					&& z0 + CHUNK > ctz - reach;
				if (c.near && c.waiting) {
					todo.add(new int[] { fx, fz, Math.max(Math.abs(x0 + 4 - ctx), Math.abs(z0 + 4 - ctz)) });
				}
			}
		}
		java.util.Collections.sort(todo, new java.util.Comparator<int[]>() {

			public int compare(int[] a, int[] b) {
				return a[2] - b[2];
			}
		});
		for (int i = 0; i < todo.size() && this.rebuilt < BUILD_BUDGET; i++) {
			int[] w = todo.get(i);
			Chunk c = this.farChunks[w[0] * FAR_CHUNKS + w[1]];
			this.build(far, w[0], w[1], c);
			shift(c.built, margin);
			c.lights.clear();                              // its lamps are left out: far, and few
			c.waiting = false;
			this.rebuilt++;
		}
	}

	/** Moves a built chunk `tiles` west and south: from the far scene's tiles into the game's scene's. */
	static void shift(Target t, int tiles) {
		Mesh[] meshes = { t.ground, t.solid, t.alpha };
		float d = tiles * 128f;
		for (Mesh m : meshes) {
			for (int i = 0; i + FLOATS <= m.n; i += FLOATS) {
				m.v[i] -= d;
				m.v[i + 2] -= d;
				m.v[i + 7] -= tiles;
				m.v[i + 8] -= tiles;
				if (m.v[i + 5] >= 0f) {                         // a texture's P, M and N
					m.v[i + 10] -= d;
					m.v[i + 12] -= d;
					m.v[i + 13] -= d;
					m.v[i + 15] -= d;
					m.v[i + 16] -= d;
					m.v[i + 18] -= d;
				}
			}
		}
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
						// The models on them too, not only the holders: LOC_ANIM swaps a holder's model
						// for a ClientLocAnim and leaves the holder where it was, so a plain cannon
						// given its turning animation kept its first pose (DeathPlateau-Bugs#163).
						Wall w = s.field1386;
						if (w != null) {
							h = h * 31 + shape(w.field1537);
							h = h * 31 + shape(w.field1538);
						}
						if (s.field1387 != null) {
							h = h * 31 + shape(s.field1387.field1411);
						}
						if (s.field1388 != null) {
							h = h * 31 + shape(s.field1388.field1313);
						}
						for (int i = 0; i < s.field1390; i++) {
							Sprite sp = s.field1391[i];
							// A loc's typecode (type 2) is never this frame's: players, NPCs, projectiles and
							// graphics are added with their own. Only the rest are looked up, which was most
							// of the per-frame check in a town full of locs.
							if (sp != null && (isLoc(sp.field88) || !this.temporaries.contains(sp))) {
								h = h * 31 + System.identityHashCode(sp);
								h = h * 31 + shape(sp.field80);
							}
						}
					}
				}
			}
		}
		return h;
	}

	/**
	 * Whether a scene typecode is a loc's (type 2 in bits 29-30), as World3D itself tells them apart. The
	 * frame's own sprites never are: a player's is its index << 14 (type 0), an NPC's has 0x20000000
	 * (type 1), a projectile's or a graphic's is -1 (type 3).
	 */
	static boolean isLoc(int typecode) {
		return (typecode >> 29 & 0x3) == 2;
	}

	/** One chunk's ground and plain models, into its own meshes; the rest into its moving list. */
	private void build(World3D scene, int cx, int cz, Chunk c) {
		Target t = new Target();
		c.built = t;
		c.version++;
		c.moving.clear();
		c.lights.clear();
		c.waiting = false;
		this.seen.clear();
		for (int level = 0; level < 4; level++) {
			Square[][] squares = scene.field1018[level];
			for (int x = cx * CHUNK; x < cx * CHUNK + CHUNK; x++) {
				for (int z = cz * CHUNK; z < cz * CHUNK + CHUNK; z++) {
					for (Square s = squares[x][z]; s != null; s = s.field1402) {
						t.tileX = x;
						t.tileZ = z;
						t.level = s.field1394;
						// Only ground with nothing under it is pushed back: an upper floor sits on the
						// tops of the walls and doors of the floor below, and pushed back past them they
						// drew through it, across Lumbridge castle's upstairs (the owner, 30 Nov 2026).
						int own = s == squares[x][z] ? s.field1383 : 0;
						// (An upper floor's -0.01 changes nothing in depth; it is how the HD shader knows
						// ground from a model - isGround, look.w below 0 - so it is lit as ground.)
						t.nudge = own == 0 ? GROUND_SINK : -0.01f;
						if (s.field1384 != null) {
							// Each square on its OWN level's heights (field1383), as World3D.draw
							// calls method315 with it - not the slot it sits in: a bridge's walkway
							// is moved down into level 0's slot (World3D.method276) and still stands
							// at level 1's height. On the slot's, the Lumbridge bridge's walkway lay
							// at the river's height, under the water (DeathPlateau-Bugs#142). The
							// ground under a bridge (field1402) is drawn on level 0's.
							flat(scene, t, s.field1384, own, x, z);
						}
						if (s.field1385 != null) {
							shaped(scene, t, s.field1385, own, x, z);
						}
						t.nudge = 0f;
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
			this.place(t, c, LAYER_WALL, w, 0, 0, w.field1533, w.field1532, w.field1534);
			this.place(t, c, LAYER_WALL, w, 1, 0, w.field1533, w.field1532, w.field1534);
			this.light(c, w.field1539, w.field1537, w.field1533, w.field1532, w.field1534, t.level);
		}
		Decor d = s.field1387;
		if (d != null && this.seen.add(d)) {
			this.light(c, d.field1412, d.field1411, d.field1407, d.field1406, d.field1408, t.level);
			if ((d.field1409 & 0xFF) != 0) {
				this.place(t, c, LAYER_DECOR, d, 0, d.field1410, d.field1407, d.field1406, d.field1408);
			} else if ((d.field1409 & 0x300) != 0) {
				// A decoration on a diagonal wall has a face for each side it is flagged for. World3D
				// picks one by where the camera is; both are drawn here and culling keeps the near one.
				int rot = d.field1410;
				if ((d.field1409 & 0x100) != 0) {
					this.place(t, c, LAYER_DECOR, d, 0, rot * 512 + 256, d.field1407 + World3D.field1040[rot], d.field1406,
						d.field1408 + World3D.field1041[rot]);
				}
				if ((d.field1409 & 0x200) != 0) {
					this.place(t, c, LAYER_DECOR, d, 0, rot * 512 + 1280 & 0x7FF, d.field1407 + World3D.field1042[rot],
						d.field1406, d.field1408 + World3D.field1043[rot]);
				}
			}
		}
		GroundObject objs = s.field1389;
		if (objs != null && this.seen.add(objs)) {
			// field643 is how far the pile is raised onto the loc under it - the top of a table, a
			// counter. World3D draws it that much above the ground and picks it there too, so leaving
			// it out drew an item on the floor under the table while its clickbox stayed on top.
			int y = objs.field636 - objs.field643;
			this.place(t, c, LAYER_GROUND_DECOR, objs, 0, 0, objs.field637, y, objs.field638);
			this.place(t, c, LAYER_GROUND_DECOR, objs, 1, 0, objs.field637, y, objs.field638);
			this.place(t, c, LAYER_GROUND_DECOR, objs, 2, 0, objs.field637, y, objs.field638);
		}
		GroundDecor g = s.field1388;
		if (g != null && this.seen.add(g)) {
			this.place(t, c, LAYER_GROUND_DECOR, g, 0, 0, g.field1311, g.field1310, g.field1312);
			this.light(c, g.field1314, g.field1313, g.field1311, g.field1310, g.field1312, t.level);
		}
		for (int i = 0; i < s.field1390; i++) {
			Sprite loc = s.field1391[i];
			// A big loc is listed on every square it covers; it belongs to the chunk of its corner.
			if (loc == null || this.temporaries.contains(loc) || loc.field82 != x || loc.field84 != z || !this.seen.add(loc)) {
				continue;
			}
			this.place(t, c, LAYER_WALL, loc, 0, loc.field81, loc.field78, loc.field77, loc.field79);
			this.light(c, loc.field88, loc.field80, loc.field78, loc.field77, loc.field79, t.level);
		}
	}

	/**
	 * A plain Model is built into the chunk; anything else is posed by the client each frame, read off
	 * its holder again each time (Moving.current).
	 */
	private void place(Target t, Chunk c, int layer, Object holder, int slot, int yaw, int x, int y, int z) {
		ModelSource source = slotOf(holder, slot, null);
		if (source == null) {
			return;
		}
		if (source instanceof Model) {
			model(t, layer, source, yaw, x, y, z);
		} else {
			c.moving.add(new Moving(source, holder, slot, layer, yaw, x, y, z, t.tileX, t.tileZ, t.level));
		}
	}

	/** One Model.method381: turned by yaw about its origin, moved to x, y, z, faces as the client lit them. */
	static final int[] ZERO3 = { 0, 0, 0 };

	/**
	 * THE MOST A FACE'S ALPHA CAN BE AND IT STILL HIDE WHAT IS BEHIND IT. Pix3D blends a see-through
	 * face as (behind * alpha >> 8) + (colour * (256 - alpha) >> 8), each 8-bit channel on its own, and
	 * at alpha 1 the first part is 255 >> 8 at most: 0. Nothing behind the face ever shows, so the game
	 * draws it opaque (a step darker). Jagex use alpha 1 on whole models - the Giant Mole's stalactites,
	 * 425 faces each, and the same model in Old School's Wilderness Slayer Cave, and the Soul Bane and
	 * tanglefoot walls - and each of those faces went down the see-through path: copied out of every
	 * chunk, sorted farthest first and sent to the graphics card again every frame. The Wilderness
	 * Slayer Cave held 37,825 such triangles at the default draw distance and 109,658 at 52: the render
	 * thread spent 15 ms a frame sorting them and took 18.5 ms a frame there, against 3 once they were
	 * drawn solid (a real window, Intel UHD; the owner, 4 Dec 2026: "the new slayer dungeons are laggy
	 * with the gpu plugin on").
	 */
	static final int OPAQUE_ALPHA = 1;

	/** A face's opacity on the GPU, from its Model alpha: 1 (solid) for any alpha that hides what is behind. */
	static float opacity(int alpha) {
		alpha &= 0xFF;
		return alpha <= OPAQUE_ALPHA ? 1f : (256 - alpha) / 256f;
	}

	/** Whether a model is a plant: most of its plain faces green (HSL hue 8-28, saturated), by its unlit colours. */
	static boolean isPlant(Model model) {
		int[] colours = model.faceColourUnlit;
		if (colours == null || model.field1199 == 0) {
			return false;
		}
		int green = 0, plain = 0;
		for (int f = 0; f < model.field1199; f++) {
			int info = model.field1206 == null ? 0 : model.field1206[f];
			if ((info & 2) != 0 || colours[f] < 0) {
				continue;
			}
			plain++;
			int hue = colours[f] >> 10, sat = colours[f] >> 7 & 7;
			if (hue >= 8 && hue <= 28 && sat >= 2) {
				green++;
			}
		}
		return plain > 0 && green * 10 >= plain * 6;
	}

	static void model(Target t, int layer, ModelSource source, int yaw, int x, int y, int z) {
		model(t, layer, source, yaw, x, y, z, false);
	}

	/** actor: the model is a player's or an NPC's, whose face priorities are its paint order (ACTOR_PRIORITY_STEP). */
	static void model(Target t, int layer, ModelSource source, int yaw, int x, int y, int z, boolean actor) {
		if (source == null) {
			return;
		}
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
		int loX = Integer.MAX_VALUE, loY = Integer.MAX_VALUE, loZ = Integer.MAX_VALUE;
		int hiX = Integer.MIN_VALUE, hiY = Integer.MIN_VALUE, hiZ = Integer.MIN_VALUE;
		for (int i = 0; i < model.field1195; i++) {
			int px = model.field1196[i], pz = model.field1198[i];
			if (yaw != 0) {
				int turned = sin * pz + cos * px >> 16;
				pz = cos * pz - sin * px >> 16;
				px = turned;
			}
			int[] at = v[i];
			int ax = at[0] = x + px;
			int ay = at[1] = y + model.field1197[i];
			int az = at[2] = z + pz;
			loX = Math.min(loX, ax);
			hiX = Math.max(hiX, ax);
			loY = Math.min(loY, ay);
			hiY = Math.max(hiY, ay);
			loZ = Math.min(loZ, az);
			hiZ = Math.max(hiZ, az);
		}
		View view = cull;
		if (view != null && !view.sees(loX, hiX, loY, hiY, loZ, hiZ)) {
			return;                                         // nowhere on the screen, nor its shadow
		}
		normals(model, v);
		int[] unlitColours = model.faceColourUnlit;
		// WIND (HD): a ground decoration that is mostly green is a plant - grass, a bush, a fern - and its
		// plain faces carry each corner's height above its root, for the wind and passers-by to bend
		boolean plant = layer == LAYER_GROUND_DECOR && isPlant(model);
		for (int f = 0; f < model.field1199; f++) {
			int info = model.field1206 == null ? 0 : model.field1206[f];
			if (info == -1) {
				continue;                                   // Model.method382 skips these
			}
			int ia = model.field1200[f], ib = model.field1201[f], ic = model.field1202[f];
			if ((info & 1) == 1) {
				t.na = t.nb = t.nc = faceNormal(f);
			} else {
				t.na = vertexNormal(ia);
				t.nb = vertexNormal(ib);
				t.nc = vertexNormal(ic);
			}
			// The face's own colour before lighting; a textured face's array slot is its texture.
			t.unlit = unlitColours != null && (info & 2) == 0 && unlitColours[f] >= 0 ? unlitColours[f] : -1f;
			float opacity = model.field1208 == null ? 1f : opacity(model.field1208[f]);
			t.nudge = NUDGE[layer] + priorityNudge(model.field1207 == null ? 0 : model.field1207[f], actor);
			Mesh to = opacity < 1f ? t.alpha : t.solid;
			int type = info & 3;
			int[] a = v[model.field1200[f]], b = v[model.field1201[f]], c = v[model.field1202[f]];
			int[] bend = null;
			if (plant) {
				bend = BEND;                                // Target.tri copies it out: one array does
				bend[0] = Math.max(0, -model.field1197[model.field1200[f]]);
				bend[1] = Math.max(0, -model.field1197[model.field1201[f]]);
				bend[2] = Math.max(0, -model.field1197[model.field1202[f]]);
			}
			if (type == 0) {
				t.tri(to, a, b, c, model.field1203[f], model.field1204[f], model.field1205[f], opacity, -1, bend, ZERO3, ZERO3);
			} else if (type == 1) {
				float flat = model.field1203[f];
				t.tri(to, a, b, c, flat, flat, flat, opacity, -1, bend, ZERO3, ZERO3);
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
		t.plain();
	}

	/** A plant face's three corner heights, for Target.tri to copy. Game thread only. */
	private static final int[] BEND = new int[3];

	/**
	 * The view the frame's moving things are posed for, or null to pose everything (a chunk's build).
	 * Set by prepare() around its posing, game thread only.
	 */
	static View cull;

	/**
	 * ONLY WHAT CAN BE SEEN IS POSED (the moving things: players, NPCs, projectiles, animated locs). They
	 * are built again every frame, and the whole draw distance's worth was: in a busy town three or four
	 * milliseconds of every game frame, three quarters of it on things behind or beside the camera. A
	 * model is now posed when its box, round the placed vertices, touches the viewport (with a margin) -
	 * the test Model.method381 makes in software, against the GPU's own projection. With the sun's
	 * shadows on, the box is stretched down the light to the ground first, so a model off the screen
	 * still casts its shadow onto it; with the light too low for that to be short, nothing is culled.
	 */
	static final class View {

		/** Pixels round the viewport a model may reach and still be posed. */
		static final float MARGIN = 64f;
		/** How far below its own base the ground under a model's shadow may lie, in scene units. */
		static final float SHADOW_DROP = 256f;

		float camX, camY, camZ, ps, pc, ys, yc, zoom;
		float right, left, bottom, top;
		float lenR, lenL, lenB, lenT;
		/** The way a shadow runs per unit it falls (x, y = 1, z), when shadows are cast; shadow false for none. */
		boolean shadow;
		float shadowX, shadowZ, shadowLen;

		/** false when the view cannot cull at all: the sun so low that every shadow is long. */
		boolean set(Frame f, float[] lightDir) {
			this.camX = f.camX;
			this.camY = f.camY;
			this.camZ = f.camZ;
			this.ps = Model.sinTable[f.pitch] / 65536f;
			this.pc = Model.cosTable[f.pitch] / 65536f;
			this.ys = Model.sinTable[f.yaw] / 65536f;
			this.yc = Model.cosTable[f.yaw] / 65536f;
			this.zoom = Math.max(1, f.zoom);
			this.right = f.vpW - f.centreX + MARGIN;
			this.left = f.centreX + MARGIN;
			this.bottom = f.vpH - f.centreY + MARGIN;
			this.top = f.centreY + MARGIN;
			this.lenR = (float) Math.sqrt(this.zoom * this.zoom + this.right * this.right);
			this.lenL = (float) Math.sqrt(this.zoom * this.zoom + this.left * this.left);
			this.lenB = (float) Math.sqrt(this.zoom * this.zoom + this.bottom * this.bottom);
			this.lenT = (float) Math.sqrt(this.zoom * this.zoom + this.top * this.top);
			this.shadow = lightDir != null;
			if (lightDir != null) {
				// The light points up at the sun (y down, so its y is below 0); a shadow runs the other
				// way, down to the ground: per unit it falls, -dir / -dir.y across.
				float up = -lightDir[1];
				if (up < 0.15f) {
					return false;
				}
				this.shadowX = -lightDir[0] / up;
				this.shadowZ = -lightDir[2] / up;
				this.shadowLen = (float) Math.sqrt(this.shadowX * this.shadowX + 1f + this.shadowZ * this.shadowZ);
			}
			return true;
		}

		/** Whether a box (placed scene units) - and its shadow, when there are shadows - reaches the viewport. */
		boolean sees(int loX, int hiX, int loY, int hiY, int loZ, int hiZ) {
			float cx = (loX + hiX) * 0.5f, cy = (loY + hiY) * 0.5f, cz = (loZ + hiZ) * 0.5f;
			float hx = (hiX - loX) * 0.5f, hy = (hiY - loY) * 0.5f, hz = (hiZ - loZ) * 0.5f;
			float r = (float) Math.sqrt(hx * hx + hy * hy + hz * hz);
			if (this.shadow) {
				// the box and its shadow, which falls from the top (loY) down past the base to the ground
				float fall = (hiY - loY) + SHADOW_DROP;
				cx += this.shadowX * fall * 0.5f;
				cy += fall * 0.5f;
				cz += this.shadowZ * fall * 0.5f;
				r += this.shadowLen * fall * 0.5f;
			}
			float dx = cx - this.camX, dy = cy - this.camY, dz = cz - this.camZ;
			float z1 = this.yc * dz - this.ys * dx;
			float x = this.ys * dz + this.yc * dx;
			float depth = this.ps * dy + this.pc * z1;
			float y = this.pc * dy - this.ps * z1;
			if (depth + r <= 0f) {
				// wholly behind the camera. Not World3D's near plane of 50: the shader pushes a far
				// tile's vertex back (nudge), and one a little nearer than 50 can still be drawn.
				return false;
			}
			return x * this.zoom - depth * this.right <= r * this.lenR && -x * this.zoom - depth * this.left <= r * this.lenL
				&& y * this.zoom - depth * this.bottom <= r * this.lenB && -y * this.zoom - depth * this.top <= r * this.lenT;
		}
	}

	/** The light the sun's shadow pass will use this frame, as draw() works it out, or null for no shadow pass. */
	static float[] shadowLight(HdLight light, Frame f) {
		if (light == null || light.shadowSize <= 0 || f.underground) {
			return null;
		}
		float[] where = light.overrideSky ? null : area(f.worldX, f.worldZ);
		float[] colour = where != null ? new float[] { where[4], where[5], where[6] } : light.sky;
		DaySky day = daySky(light, timeOfDay(light, System.currentTimeMillis(), ZONE), colour);
		return day != null ? day.light : light.sunDir;
	}

	private final View view = new View();

	/**
	 * NORMALS, as Model.calculateNormals makes them - (b - a) x (c - a), out of the face - but from the
	 * placed vertices: turned with the placement, and posed with an animation, so the light follows
	 * both (the game lights a model once, unturned and in its rest pose). A smooth face's corner takes
	 * the sum over the smooth faces that share the vertex; a flat face its own. Game thread only.
	 */
	private static float[][] faceNormals = new float[0][];
	private static float[][] vertexNormals = new float[0][];

	static void normals(Model model, int[][] v) {
		int faces = model.field1199, verts = model.field1195;
		faceNormals = grow(faceNormals, faces);
		vertexNormals = grow(vertexNormals, verts);
		for (int i = 0; i < verts; i++) {
			float[] n = vertexNormals[i];
			n[0] = n[1] = n[2] = 0f;
		}
		for (int f = 0; f < faces; f++) {
			int[] a = v[model.field1200[f]], b = v[model.field1201[f]], c = v[model.field1202[f]];
			float ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
			float wx = c[0] - a[0], wy = c[1] - a[1], wz = c[2] - a[2];
			float nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx;
			float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
			float[] fn = faceNormals[f];
			if (len > 0f) {
				fn[0] = nx / len;
				fn[1] = ny / len;
				fn[2] = nz / len;
			} else {
				fn[0] = UP[0];
				fn[1] = UP[1];
				fn[2] = UP[2];
			}
			int info = model.field1206 == null ? 0 : model.field1206[f];
			if (info != -1 && (info & 1) == 0) {
				add(vertexNormals[model.field1200[f]], fn);
				add(vertexNormals[model.field1201[f]], fn);
				add(vertexNormals[model.field1202[f]], fn);
			}
		}
		for (int i = 0; i < verts; i++) {
			float[] n = vertexNormals[i];
			float len = (float) Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
			if (len > 0f) {
				n[0] /= len;
				n[1] /= len;
				n[2] /= len;
			}
		}
	}

	static float[] faceNormal(int f) {
		return faceNormals[f];
	}

	static float[] vertexNormal(int i) {
		return vertexNormals[i];
	}

	private static void add(float[] to, float[] n) {
		to[0] += n[0];
		to[1] += n[1];
		to[2] += n[2];
	}

	private static float[][] grow(float[][] a, int n) {
		if (a.length >= n) {
			return a;
		}
		float[][] grown = new float[Math.max(n, a.length * 2)][];
		System.arraycopy(a, 0, grown, 0, a.length);
		for (int i = a.length; i < grown.length; i++) {
			grown[i] = new float[3];
		}
		return grown;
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
		// For the HD shader: each corner's normal and baked shadow, and the tile's unlit colour.
		float[] nsw = cornerNormal(scene, level, x, z), nse = cornerNormal(scene, level, x + 1, z);
		float[] nne = cornerNormal(scene, level, x + 1, z + 1), nnw = cornerNormal(scene, level, x, z + 1);
		int[][] shadow = scene.groundShadow[level];
		t.unlit = unlitGround(scene, level, x, z, g.overlay);
		if (tex != -1 || g.field60 != 12345678) {
			t.na = nne;
			t.nb = nnw;
			t.nc = nse;
			t.sa = shadow[x + 1][z + 1];
			t.sb = shadow[x][z + 1];
			t.sc = shadow[x + 1][z];
			if (tex == -1) {
				t.tri(t.ground, ne, nw, se, g.field60, g.field61, g.field59, 1f, -1, null, null, null);
			} else if (g.field63) {
				t.tri(t.ground, ne, nw, se, g.field60, g.field61, g.field59, 1f, tex, sw, se, nw);
			} else {
				t.tri(t.ground, ne, nw, se, g.field60, g.field61, g.field59, 1f, tex, ne, nw, se);
			}
		}
		if (tex != -1 || g.field58 != 12345678) {
			t.na = nsw;
			t.nb = nse;
			t.nc = nnw;
			t.sa = shadow[x][z];
			t.sb = shadow[x + 1][z];
			t.sc = shadow[x][z + 1];
			t.tri(t.ground, sw, se, nw, g.field58, g.field59, g.field61, 1f, tex, sw, se, nw);
		}
		t.plain();
	}

	/**
	 * The ground's normal at a tile corner, from the heightmap as World.build takes its slope - the
	 * heights a tile either side - but pointing up out of the ground (World's own has its up part
	 * the other way round, which darkens flat ground a touch; the HD light is a real light).
	 */
	static float[] cornerNormal(World3D scene, int level, int x, int z) {
		int[][] h = scene.field1017[level];
		int last = h.length - 1;
		int dx = h[Math.min(x + 1, last)][z] - h[Math.max(x - 1, 0)][z];
		int dz = h[x][Math.min(z + 1, h[x].length - 1)] - h[x][Math.max(z - 1, 0)];
		float len = (float) Math.sqrt((double) dx * dx + (double) dz * dz + 65536.0);
		return new float[] { dx / len, -256f / len, dz / len };
	}

	/** A tile's colour before lighting, underlay or overlay as it is drawn; -1 when there is none to light. */
	static float unlitGround(World3D scene, int level, int x, int z, boolean overlay) {
		int c = overlay ? scene.groundOver[level][x][z] : scene.groundUnder[level][x][z];
		return c >= 0 ? c : -1f;
	}

	/** World3D.method316's triangles, from the Ground's own world-space vertices. */
	static void shaped(World3D scene, Target t, Ground g, int level, int x, int z) {
		float[][] corner = { cornerNormal(scene, level, x, z), cornerNormal(scene, level, x + 1, z),
			cornerNormal(scene, level, x + 1, z + 1), cornerNormal(scene, level, x, z + 1) };
		int[][] shadow = scene.groundShadow[level];
		float[] cornerShadow = { shadow[x][z], shadow[x + 1][z], shadow[x + 1][z + 1], shadow[x][z + 1] };
		for (int i = 0; i < g.field908.length; i++) {
			int tex = g.field911 == null ? -1 : g.field911[i];
			if (tex == -1 && g.field905[i] == 12345678) {
				continue;
			}
			int a = g.field908[i], b = g.field909[i], c = g.field910[i];
			int[] pa = { g.field902[a], g.field903[a], g.field904[a] };
			int[] pb = { g.field902[b], g.field903[b], g.field904[b] };
			int[] pc = { g.field902[c], g.field903[c], g.field904[c] };
			// A shaped tile's points lie anywhere on it: each takes its normal and shadow from the
			// tile's four corners, weighted by where it is.
			t.na = blend(corner, pa, x, z);
			t.nb = blend(corner, pb, x, z);
			t.nc = blend(corner, pc, x, z);
			t.sa = blend(cornerShadow, pa, x, z);
			t.sb = blend(cornerShadow, pb, x, z);
			t.sc = blend(cornerShadow, pc, x, z);
			t.unlit = unlitGround(scene, level, x, z, g.overlay != null && g.overlay[i]);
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
		t.plain();
	}

	/** Corners SW, SE, NE, NW blended at a point on tile x, z. */
	static float[] blend(float[][] corner, int[] p, int x, int z) {
		float fx = Math.max(0f, Math.min(1f, (p[0] - (x << 7)) / 128f));
		float fz = Math.max(0f, Math.min(1f, (p[2] - (z << 7)) / 128f));
		float[] out = new float[3];
		for (int k = 0; k < 3; k++) {
			float south = corner[0][k] + (corner[1][k] - corner[0][k]) * fx;
			float north = corner[3][k] + (corner[2][k] - corner[3][k]) * fx;
			out[k] = south + (north - south) * fz;
		}
		float len = (float) Math.sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2]);
		if (len > 0f) {
			out[0] /= len;
			out[1] /= len;
			out[2] /= len;
		}
		return out;
	}

	static float blend(float[] corner, int[] p, int x, int z) {
		float fx = Math.max(0f, Math.min(1f, (p[0] - (x << 7)) / 128f));
		float fz = Math.max(0f, Math.min(1f, (p[2] - (z << 7)) / 128f));
		float south = corner[0] + (corner[1] - corner[0]) * fx;
		float north = corner[3] + (corner[2] - corner[3]) * fx;
		return south + (north - south) * fz;
	}

	// ----------------------------------------------------------------------- OpenGL, context current

	static final String VERTEX = "#version 330 core\n"
		+ "layout(location = 0) in vec3 pos;\n"
		+ "layout(location = 1) in vec4 look;\n"           // colour, opacity, texture, nudge
		+ "layout(location = 2) in vec3 tp;\n"             // the face's texture points, world space
		+ "layout(location = 3) in vec3 square;\n"         // tile x, tile z, level
		+ "layout(location = 4) in vec3 tm;\n"
		+ "layout(location = 5) in vec3 tn;\n"
		+ "uniform ivec3 cam;\n"
		+ "uniform vec4 rot;\n"                            // pitch sin, pitch cos, yaw sin, yaw cos
		+ "uniform vec3 view;\n"                           // viewport width, height, zoom
		+ "uniform vec2 centre;\n"
		+ "uniform ivec4 reach;\n"                         // camera tile x, z, draw distance, top level
		+ "out float shade;\n"
		+ "out vec3 rel;\n"                                // the vertex from the camera, world axes
		+ "flat out vec3 fp;\n"                            // P, M and N from the camera
		+ "flat out vec3 fm;\n"
		+ "flat out vec3 fn;\n"
		+ "flat out int tex;\n"
		+ "out float alpha;\n"
		+ "out float tooNear;\n"
		+ "out float tiles;\n"                              // how far out, in tiles, for the fog
		+ "void main() {\n"
		// World3D.draw: only squares within the draw distance of the camera's tile, and on a level no
		// higher than the top level - which is how a roof comes off indoors.
		+ "  ivec2 t = ivec2(square.xy);\n"
		// (not held to the game's 104 tiles: the far scene's chunks lie outside it - extended map loading)
		+ "  if (t.x < reach.x - reach.z || t.x >= reach.x + reach.z\n"
		+ "      || t.y < reach.y - reach.z || t.y >= reach.y + reach.z || int(square.z) > reach.w) {\n"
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
		// AND THE TILE. World3D paints the tiles far to near, so where two things from different tiles
		// overlap, the nearer tile's is painted last and shows. The ship hulls at Port Sarim overlap
		// that way: a plain hull piece's trim stands 4 units in front of the next tile's porthole
		// glass, and the game shows the glass (the owner's HD tests, 30 Nov 2026). TILE_STEP a tile
		// further from the camera's tile settles it as the game does; only things that near each
		// other are reordered.
		+ "  float nudge = look.w + square.z * 2.0 - " + TILE_STEP + " * float(max(abs(t.x - reach.x), abs(t.y - reach.y)));\n"
		// Only in front of the camera: behind it (depth below 0) a push back gave s below 0, and the
		// vertex was flung through the camera to the far side of the screen.
		+ "  float s = depth > max(nudge, 0.0) + 1.0 ? (depth - nudge) / depth : 1.0;\n"
		+ "  float cx = ((x1 * view.z + centre.x * depth) * 2.0 / view.x - depth) * s;\n"
		+ "  float cy = (depth - (y1 * view.z + centre.y * depth) * 2.0 / view.y) * s;\n"
		+ "  float w = depth * s;\n"
		// DEPTH AS EVERY GPU EXPECTS IT: z / w = A + B / w, which is what the rasteriser can interpolate
		// across a triangle correctly. It used to be straight-line in depth (z / w = depth scaled to
		// -1..1), and a GPU interpolates z / w linearly across the screen - so inside a big triangle,
		// the ground above all, the depth it tested against was off, by more the steeper the view,
		// and a fence or a rock standing on the ground sank into it or stood out of it by an amount
		// that changed as the camera moved: flicker on certain objects while running around (the
		// owner, 30 Nov 2026). Near plane 50 (World3D's), far plane 32768: 92 tiles (52 and extended
		// map loading's 40) across a diagonal with the camera zoomed right out.
		+ "  const float N = 50.0, F = 32768.0;\n"
		+ "  gl_Position = vec4(cx, cy, (F + N) / (F - N) * w - 2.0 * F * N / (F - N), w);\n"
		+ "  shade = look.x;\n"
		+ "  alpha = look.y;\n"
		+ "  tex = int(look.z);\n"
		+ "  rel = d;\n"
		+ "  fp = tp - vec3(cam);\n"
		+ "  fm = tm - vec3(cam);\n"
		+ "  fn = tn - vec3(cam);\n"
		+ "  tooNear = depth < 50.0 ? 1.0 : 0.0;\n"
		// Square, like the draw distance itself: the fog meets its edge at the same line everywhere.
		+ "  tiles = max(abs(d.x), abs(d.z)) / 128.0;\n"
		+ "}\n";

	/**
	 * THE LOOK SETTINGS (the GPU plugin's, as RuneLite's GPU plugin has them), in both the plain and
	 * the HD shader.
	 * REMOVE COLOUR BANDING: Pix3D shades a face in the palette's whole lightness steps, so a big
	 * smooth slope shows bands; this blends to the next step, within the same hue and saturation.
	 * COLOUR BLINDNESS: the colours a protanope, deuteranope or tritanope would lose are moved into
	 * ones they see (daltonisation: simulate in LMS space, then shift the difference into the
	 * channels still seen), as much as the intensity asks.
	 */
	static final String LOOK = ""
		+ "uniform int smoothBanding;\n"
		+ "uniform int colourBlindMode;\n"
		+ "uniform float colourBlindStrength;\n"
		+ "vec3 unband(vec3 c, float shade) {\n"
		+ "  if (smoothBanding == 0) return c;\n"
		+ "  float f = shade + 0.25;\n"
		+ "  int lo = clamp(int(floor(shade)), 0, 65535);\n"
		+ "  if ((lo & 127) >= 126) return c;\n"
		+ "  vec3 a = texelFetch(palette, ivec2(lo & 255, lo >> 8), 0).rgb;\n"
		+ "  vec3 b = texelFetch(palette, ivec2((lo + 1) & 255, (lo + 1) >> 8), 0).rgb;\n"
		+ "  return mix(a, b, fract(shade));\n"
		+ "}\n"
		+ "vec3 colourBlind(vec3 c) {\n"
		+ "  if (colourBlindMode == 0 || colourBlindStrength <= 0.0) return c;\n"
		+ "  float L = 17.8824 * c.r + 43.5161 * c.g + 4.11935 * c.b;\n"
		+ "  float M = 3.45565 * c.r + 27.1554 * c.g + 3.86714 * c.b;\n"
		+ "  float S = 0.0299566 * c.r + 0.184309 * c.g + 1.46709 * c.b;\n"
		+ "  if (colourBlindMode == 1) L = 2.02344 * M - 2.52581 * S;\n"
		+ "  else if (colourBlindMode == 2) M = 0.494207 * L + 1.24827 * S;\n"
		+ "  else S = -0.395913 * L + 0.801109 * M;\n"
		+ "  vec3 seen = vec3(0.0809444479 * L - 0.130504409 * M + 0.116721066 * S,\n"
		+ "      -0.0102485335 * L + 0.0540193266 * M - 0.113614708 * S,\n"
		+ "      -0.000365296938 * L - 0.00412161469 * M + 0.693511405 * S);\n"
		+ "  vec3 e = c - seen;\n"
		+ "  vec3 fixedUp = c + vec3(0.0, 0.7 * e.r + e.g, 0.7 * e.r + e.b);\n"
		+ "  return mix(c, clamp(fixedUp, 0.0, 1.0), colourBlindStrength);\n"
		+ "}\n";

	static final String FRAGMENT = "#version 330 core\n"
		+ "in float shade;\n"
		+ "in vec3 rel;\n"
		+ "flat in vec3 fp;\n"
		+ "flat in vec3 fm;\n"
		+ "flat in vec3 fn;\n"
		+ "flat in int tex;\n"
		+ "in float alpha;\n"
		+ "in float tooNear;\n"
		+ "in float tiles;\n"
		+ "uniform int dropNear;\n"
		+ "uniform vec2 fog;\n"                              // where it starts and where it is whole, in tiles"
		+ "uniform sampler2D palette;\n"
		+ "uniform usampler2DArray texels;\n"
		+ "out vec4 colour;\n"
		+ LOOK
		+ "void main() {\n"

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
		+ "    colour.rgb = unband(colour.rgb, shade);\n"
		+ "  } else {\n"
		// A texel of 0 is a hole. The whole texture at every distance, as Pix3D samples it:
		// smaller averaged copies were tried (30 Nov 2026) and turned tree canopies seen at a slant
		// into flat, solid panels.
		// Pix3D.textureTriangle: the line of sight through this pixel, out to the plane of P, M and N,
		// and where it lands there in steps of M - P and N - P (the texture's two edges).
		+ "    vec3 f = fm - fp, g = fn - fp;\n"
		+ "    vec3 nrm = cross(f, g);\n"
		+ "    float den = dot(rel, nrm);\n"
		+ "    vec2 uv = vec2(0.0);\n"
		+ "    if (abs(den) > 1e-6) {\n"
		+ "      vec3 hit = rel * (dot(fp, nrm) / den) - fp;\n"
		+ "      vec3 a = cross(g, nrm), b = cross(nrm, f);\n"
		+ "      uv = vec2(dot(hit, a) / dot(f, a), dot(hit, b) / dot(g, b));\n"
		+ "    }\n"
		// ACROSS CLAMPED, DOWN WRAPPED, as Pix3D.textureRaster does it: u is held to 7..16256 (texel
		// 0..127) and v is masked & 0x3F80. A canopy's sides run past the texture's edge, and down
		// them the leaves repeat; clamped both ways they were the edge row stretched into streaks.
		+ "    ivec2 p = ivec2(clamp(int(floor(uv.x * 128.0)), 0, 127), int(floor(uv.y * 128.0)) & 127);\n"
		+ "    uint c = texelFetch(texels, ivec3(p, tex), 0).r;\n"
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
		+ "  colour.rgb = colourBlind(colour.rgb);\n"
		+ "  colour.a = alpha;\n"
		+ "}\n";

	// ------------------------------------------------------------------ the HD shader (#146), phase 1

	/**
	 * THE HD SHADER: the plain one, lit by the HD plugin's light instead of the game's baked one. The
	 * vertex shader is the plain one with the normal, the unlit colour and the baked shadow passed
	 * on; the fragment shader takes the unlit colour (or the texel, unshaded), and lights it per
	 * pixel - ambient, plus the sun by the angle it meets the surface at, darkened by the ground's
	 * baked loc shadow - in linear light, then back to the screen's. A face with no unlit colour
	 * known keeps its baked one, unlit again, so nothing goes missing.
	 */
	/** At most this many players and NPCs push grass aside: the nearest the camera. */
	static final int MAX_ACTORS = 16;

	/** Roofs and thatch: in winter, snow lies on them where they face the sky. */
	static final int[] ROOF_TEXTURES = { 6, 18, 21, 27, 44, 52 };

	/**
	 * The textures that are leaves: a canopy sways a little as one, and turns with the season. Not
	 * 40 (FIRE_CAPE_TEXTURE), whatever its name says: swayed, the fire cape tore apart on a player's
	 * back, and in winter its lava was frosted.
	 */
	static final int[] LEAF_TEXTURES = { 8, 10, 30, 33, 34, 41, 42 };

	/**
	 * WIND AND PASSERS-BY (117HD's wind and character displacement; DeathPlateau-Bugs#146). A plant's
	 * corner bends by its height above its root (carried in P, see model) - its root stays put - with
	 * a gust that rolls across the land; a tree's leaves sway a little as one; and a player or NPC
	 * standing in grass pushes it aside, more the nearer and the taller. Only how it is drawn moves.
	 */
	static final String WIND = ""
		+ "uniform float time;\n"
		+ "uniform int windOn;\n"
		+ "uniform int pushOn;\n"
		+ "uniform int actorCount;\n"
		+ "uniform vec3 actors[" + MAX_ACTORS + "];\n"
		+ "vec3 hdWind(vec3 p) {\n"
		+ "  if (windOn == 0 && pushOn == 0) return p;\n"
		+ "  int t = int(look.z);\n"
		+ "  int corner = gl_VertexID % 3;\n"
		+ "  float h = t < 0 ? min(corner == 0 ? tp.x : corner == 1 ? tp.y : tp.z, 96.0) : 0.0;\n"
		+ "  bool leaf = " + anyOf(LEAF_TEXTURES).replace("tex", "t") + ";\n"
		+ "  vec2 off = vec2(0.0);\n"
		+ "  if (windOn == 1) {\n"
		+ "    float ph = time * 1.6 + p.x * 0.004 + p.z * 0.003;\n"
		+ "    vec2 gust = vec2(sin(ph), cos(ph * 0.7)) * (0.6 + 0.4 * sin(time * 0.37 + p.x * 0.0011));\n"
		+ "    if (h > 0.0) off += gust * h * 0.09;\n"
		+ "    else if (leaf) off += gust * 3.0;\n"
		+ "  }\n"
		+ "  if (pushOn == 1 && h > 0.0) {\n"
		+ "    for (int i = 0; i < actorCount; i++) {\n"
		+ "      vec2 away = p.xz - actors[i].xz;\n"
		+ "      float dist = length(away);\n"
		+ "      if (dist > 1.0 && dist < 96.0) off += away / dist * (1.0 - dist / 96.0) * h * 0.45;\n"
		+ "    }\n"
		+ "  }\n"
		+ "  return vec3(p.x + off.x, p.y, p.z + off.y);\n"
		+ "}\n";

	static final String VERTEX_HD = VERTEX
		.replace("layout(location = 5) in vec3 tn;\n",
			"layout(location = 5) in vec3 tn;\n"
			+ "layout(location = 6) in vec3 normal;\n"
			+ "layout(location = 7) in vec2 hd;\n"
			+ "out vec3 nrm;\n"
			+ "flat out int unlitColour;\n"
			+ "out float bakedShadow;\n"
			+ "out vec3 world;\n"
			+ "flat out int isGround;\n"
			+ "flat out int isPlant;\n"
			+ WIND)
		// the wind bends a plant before it is projected (world stays where it stands: its light)
		.replace("  vec3 d = pos - vec3(cam);\n", "  vec3 d = hdWind(pos) - vec3(cam);\n")
		.replace("  tiles = max(abs(d.x), abs(d.z)) / 128.0;\n}\n",
			"  tiles = max(abs(d.x), abs(d.z)) / 128.0;\n"
			+ "  nrm = normal;\n"
			+ "  unlitColour = int(hd.x);\n"
			+ "  bakedShadow = hd.y;\n"
			+ "  world = pos;\n"
			+ "  isGround = look.w < 0.0 ? 1 : 0;\n"
			// a plant's face: plain, with its corners' heights above the root (model) - the seasons'
			+ "  isPlant = int(look.z) < 0 && tp.x + tp.y + tp.z > 0.0 ? 1 : 0;\n"
			+ "}\n");

	static final String HD_LIGHT = ""
		+ "uniform int flatShading;\n"
		+ "uniform int vanillaBanding;\n"
		+ "uniform float glare;\n"
		+ "uniform int waterReflections;\n"
		+ "uniform int shadowFilter;\n"
		+ "in vec3 nrm;\n"
		// the normal-mapped normal for this pixel, set by the texture's lookup before the light; 0 for none
		+ "vec3 hdBump = vec3(0.0);\n"
		+ "flat in int unlitColour;\n"
		+ "in float bakedShadow;\n"
		+ "in vec3 world;\n"
		+ "flat in int isGround;\n"
		+ "flat in int isPlant;\n"
		+ "uniform vec3 sunDir;\n"                        // towards the sun, game axes (y down)
		+ "uniform vec3 sunColour;\n"                     // sun strength folded in
		+ "uniform vec3 ambientColour;\n"                 // ambient strength folded in
		+ "uniform float brightness;\n"
		+ "uniform float bakedShadowStrength;\n"          // 0 when real shadows take over
		+ "uniform int shadows;\n"                        // 1: the sun's shadow map is drawn
		+ "uniform mat4 lightMatrix;\n"
		+ "uniform sampler2D shadowMap;\n"
		+ "uniform int lightCount;\n"
		+ "uniform vec4 lightPos[32];\n"                  // x, y, z, reach
		+ "uniform vec4 lightColour[32];\n"               // red, green, blue, flicker phase (or -1)
		+ "uniform float pointStrength;\n"
		+ "uniform float time;\n"
		+ "float sunShadow();\n"
		// POINT LIGHTS: each one's colour, falling off smoothly to nothing at its reach, more where the
		// surface faces it (but some even where it does not - a flame lights a room, not a plane), and
		// a flame's gently rising and falling.
		+ "vec3 pointLights(vec3 n) {\n"
		+ "  vec3 sum = vec3(0.0);\n"
		+ "  for (int i = 0; i < lightCount; i++) {\n"
		+ "    vec3 d = lightPos[i].xyz - world;\n"
		+ "    float dist = length(d);\n"
		+ "    float r = lightPos[i].w;\n"
		+ "    if (dist >= r) continue;\n"
		+ "    float fall = 1.0 - dist / r;\n"
		+ "    fall *= fall;\n"
		+ "    float facing = dist > 1.0 ? max(dot(n, d / dist), 0.0) * 0.65 + 0.35 : 1.0;\n"
		+ "    float flicker = lightColour[i].w >= 0.0\n"
		+ "      ? 0.88 + 0.08 * sin(time * 9.0 + lightColour[i].w) + 0.04 * sin(time * 23.0 + lightColour[i].w * 3.0) : 1.0;\n"
		+ "    sum += lightColour[i].rgb * fall * facing * flicker;\n"
		+ "  }\n"
		+ "  return sum * pointStrength;\n"
		+ "}\n"
		// THE LIGHT AT THIS PIXEL: the sky, the sun where it reaches (and the ground's baked loc shadow
		// when there is no shadow map), and the point lights - a colour, whose brightness is how far up
		// or down the game's own lightness steps the colour is taken, and whose hue tints it.
		+ "uniform float lightScale;\n"
		+ "vec3 hdNormal() {\n"
		// FLAT SHADING: each face lit by its own facing, the low-poly look, from the screen's slope of
		// the world position; turned to face the eye.
		+ "  if (flatShading == 1) {\n"
		+ "    vec3 f = normalize(cross(dFdx(world), dFdy(world)));\n"
		+ "    return dot(f, rel) > 0.0 ? -f : f;\n"
		+ "  }\n"
		+ "  if (dot(hdBump, hdBump) > 0.0) return hdBump;\n"
		+ "  return length(nrm) > 0.001 ? normalize(nrm) : vec3(0.0, -1.0, 0.0);\n"
		+ "}\n"
		+ "vec3 hdLightAt() {\n"
		+ "  vec3 n = hdNormal();\n"
		+ "  float sun = max(dot(n, sunDir), 0.0) * sunShadow();\n"
		// THE GROUND'S BAKED LOC SHADOW (World.build's blur of what stands near each corner) darkens
		// the sky's light always - a room's floor by its walls and under its furniture, the grass round
		// a tree - as the game's own floors are; and the sun's too when there is no shadow map to do it.
		// Without it a room, where the roof keeps the sun off, was one flat grey (the owner, 30 Nov 2026).
		+ "  float occluded = 1.0 - clamp(bakedShadow / 110.0, 0.0, 0.65);\n"
		+ "  float baked = 1.0 - clamp(bakedShadow * bakedShadowStrength / 160.0, 0.0, 0.7);\n"
		// A MODEL'S SKY LIGHT COMES FROM A SIDE: more on the faces turned to the game's own light
		// (-50, -10, -50), less on those turned away - as the game lights every model - so a sack, a
		// barrel or a dragon keeps its shape where the sun does not reach (a room, the shade, a cave).
		// Even light on every face made them flat (the owner, 30 Nov 2026). The ground's stays even.
		+ "  float shape = isGround == 1 ? 1.0 : 0.55 + 0.9 * max(dot(n, normalize(vec3(-50.0, -10.0, -50.0))), 0.0);\n"
		+ "  return ambientColour * occluded * shape + sunColour * sun * baked + pointLights(n);\n"
		+ "}\n"
		+ "float hdLevel(vec3 l) {\n"
		+ "  return dot(l, vec3(0.2126, 0.7152, 0.0722)) * lightScale * brightness;\n"
		+ "}\n"
		+ "vec3 hdTint(vec3 l) {\n"
		+ "  float y = dot(l, vec3(0.2126, 0.7152, 0.0722));\n"
		+ "  return y > 0.001 ? mix(vec3(1.0), l / y, 0.32) : vec3(1.0);\n"
		+ "}\n"
		// A COLOUR THE GAME'S WAY (World.method19, Model.method379): its lightness - the low 7 bits of
		// the 16-bit HSL - times the light, read from the palette between the two nearest steps. In
		// RGB the same light turned sand from gold to beige, because a colour's full lightness is pale.
		// THE GAME'S OWN SHADING, PART-KEPT. The baked colour index (shade) is the unlit colour with its
		// lightness stepped by the game's light here - its per-model ambient and contrast, its angle,
		// a flame's glow - so shade's lightness over the unlit one is that light. A share of it (Game
		// shading) multiplies the HD light: what the game made darker stays darker, a flame stays
		// bright, every face keeps its own shade. Against 0.8, about where the game lights open ground.
		+ "uniform float gameShading;\n"
		+ "float gameLevel(int hsl) {\n"
		+ "  float own = float(hsl & 127);\n"
		+ "  float baked = shade - float(hsl & 0xFF80);\n"
		+ "  if (own < 2.0 || baked < 0.0 || baked > 127.0) return 1.0;\n"
		+ "  return pow(clamp(baked / own / 0.8, 0.15, 2.5), gameShading);\n"
		+ "}\n"
		+ "vec3 hdPalette(int hsl) {\n"
		+ "  vec3 l = hdLightAt();\n"
		+ "  float lit = clamp(float(hsl & 127) * hdLevel(l) * gameLevel(hsl), 2.0, 126.0);\n"
		+ "  int lo = (hsl & 0xFF80) | int(floor(lit));\n"
		+ "  int hi = (hsl & 0xFF80) | min(126, int(floor(lit)) + 1);\n"
		+ "  vec3 a = texelFetch(palette, ivec2(lo & 255, lo >> 8), 0).rgb;\n"
		+ "  vec3 b = texelFetch(palette, ivec2(hi & 255, hi >> 8), 0).rgb;\n"
		+ "  return clamp(mix(a, b, vanillaBanding == 1 ? 0.0 : fract(lit)) * hdTint(l), 0.0, 1.0);\n"
		+ "}\n"
		// WATER (texture 1 - the Lumbridge river and the Varrock fountain are all of it): the sun's
		// glint where its reflection meets the eye, where the sun reaches, and a little of the sky
		// at a glancing look across it.
		+ "uniform vec3 fogColour;\n"
		// RIPPLES. Flat, the water's one glint is a single tight spot, and over the open sea - the
		// coast at Port Sarim, Karamja - it was almost never where the camera looked: a wide sheet of
		// water with no glint at all (30 Nov 2026). Two sets of slow waves tilt it a few degrees, so
		// the sun's reflection breaks into glints across the water facing it, and a soft sheen shows
		// which way the sun is. Only the light moves; the water's colour and shape are the game's.
		+ "uniform ivec3 cam;\n"
		+ "vec3 hdRipple(vec3 n) {\n"
		+ "  vec2 w = (rel.xz + vec2(cam.xz)) / 128.0;\n"
		+ "  vec2 g = vec2(cos(w.x * 2.1 + w.y * 0.7 + time * 1.3), cos(w.y * 2.7 - w.x * 0.9 + time * 1.1)) * 0.06\n"
		+ "      + vec2(cos(w.x * 5.3 - w.y * 3.1 + time * 2.3), cos(w.y * 4.9 + w.x * 2.3 - time * 1.9)) * 0.035;\n"
		+ "  return normalize(n + vec3(g.x, 0.0, g.y));\n"
		+ "}\n"
		+ "vec3 hdWater(vec3 c) {\n"
		+ "  vec3 n = hdRipple(length(nrm) > 0.001 ? normalize(nrm) : vec3(0.0, -1.0, 0.0));\n"
		+ "  vec3 eye = normalize(-rel);\n"
		+ "  float toward = max(dot(reflect(-sunDir, n), eye), 0.0);\n"
		+ "  float glint = (pow(toward, 140.0) + 0.06 * pow(toward, 10.0)) * sunShadow() * glare * float(waterReflections);\n"
		+ "  float glance = pow(1.0 - max(dot(n, eye), 0.0), 4.0);\n"
		+ "  vec3 sunTint = sunColour / max(0.001, dot(sunColour, vec3(0.2126, 0.7152, 0.0722)));\n"
		+ "  return clamp(mix(c, fogColour, glance * 0.35) + sunTint * glint * 0.45 * min(1.0, length(sunColour) * 4.0), 0.0, 1.0);\n"
		+ "}\n"
		// A texel: the game shades textures by scaling their colour, so the light scales it here.
		// A texel's: Pix3D's four steps and the halving, from the shade, over the 7/8 of open ground.
		+ "float gameTexel() {\n"
		+ "  int s = clamp(int(shade), 0, 127);\n"
		+ "  float f = 1.0 - 0.125 * float((s >> 4) & 3);\n"
		+ "  if (s >= 64) f *= 0.5;\n"
		+ "  return pow(clamp(f / 0.875, 0.15, 2.5), gameShading);\n"
		+ "}\n"
		+ "vec3 hdTexel(vec3 rgb) {\n"
		+ "  vec3 l = hdLightAt() * gameTexel();\n"
		// The game shades a texel on open ground to 7/8 of it (Pix3D's step for a shade of 127 - L, L
		// about 96); the HD light there comes to about 0.72 - so a texel takes 1.15 times it.
		+ "  return clamp(rgb * hdLevel(l) * 1.15 * hdTint(l), 0.0, 1.0);\n"
		+ "}\n"
		+ "float sunShadow() {\n"
		+ "  if (shadows == 0) return 1.0;\n"
		+ "  vec3 n = length(nrm) > 0.001 ? normalize(nrm) : vec3(0.0, -1.0, 0.0);\n"
		+ "  vec4 lp = lightMatrix * vec4(world + n * 6.0, 1.0);\n"
		+ "  vec3 sc = lp.xyz * 0.5 + 0.5;\n"
		+ "  if (sc.x <= 0.0 || sc.x >= 1.0 || sc.y <= 0.0 || sc.y >= 1.0 || sc.z >= 1.0) return 1.0;\n"
		+ "  vec2 texel = 1.0 / vec2(textureSize(shadowMap, 0));\n"
		// SHADOW FILTERING: smooth (3 x 3 samples), soft (5 x 5, twice as wide) or pixelated (one)
		+ "  int r = shadowFilter == 2 ? 0 : shadowFilter == 1 ? 2 : 1;\n"
		+ "  float spread = shadowFilter == 1 ? 1.5 : 1.0;\n"
		+ "  float lit = 0.0;\n"
		+ "  for (int dx = -r; dx <= r; dx++) {\n"
		+ "    for (int dy = -r; dy <= r; dy++) {\n"
		+ "      float nearest = texture(shadowMap, sc.xy + vec2(dx, dy) * texel * spread).r;\n"
		+ "      lit += sc.z - 0.0015 > nearest ? 0.0 : 1.0;\n"
		+ "    }\n"
		+ "  }\n"
		+ "  return lit / float((2 * r + 1) * (2 * r + 1));\n"
		+ "}\n";

	/** The sun's view, depth only: what the shadow map holds. Culled to the draw distance as the scene is. */
	static final String VERTEX_SHADOW = "#version 330 core\n"
		+ "layout(location = 0) in vec3 pos;\n"
		+ "layout(location = 1) in vec4 look;\n"
		+ "layout(location = 2) in vec3 tp;\n"
		+ "layout(location = 3) in vec3 square;\n"
		+ "layout(location = 4) in vec3 tm;\n"
		+ "layout(location = 5) in vec3 tn;\n"
		+ "uniform mat4 lightMatrix;\n"
		+ "uniform ivec4 reach;\n"
		+ "out vec3 world;\n"
		+ "flat out vec3 fp;\n"
		+ "flat out vec3 fm;\n"
		+ "flat out vec3 fn;\n"
		+ "flat out int tex;\n"
		+ "void main() {\n"
		+ "  world = pos;\n"
		+ "  fp = tp;\n"
		+ "  fm = tm;\n"
		+ "  fn = tn;\n"
		+ "  tex = int(look.z);\n"
		+ "  ivec2 t = ivec2(square.xy);\n"
		// (not held to the game's 104 tiles: the far scene's chunks lie outside it - extended map loading)
		+ "  if (t.x < reach.x - reach.z || t.x >= reach.x + reach.z\n"
		+ "      || t.y < reach.y - reach.z || t.y >= reach.y + reach.z || int(square.z) > reach.w) {\n"
		+ "    gl_Position = vec4(2.0, 2.0, 2.0, 1.0);\n"
		+ "    return;\n"
		+ "  }\n"
		+ "  gl_Position = lightMatrix * vec4(pos, 1.0);\n"
		+ "}\n";

	/**
	 * Depth only - but a textured face's see-through texels (texel 0: the gaps between a tree's
	 * leaves, between a fence's slats) cast nothing, as they show nothing: where on the texture this
	 * point is, from its place on the face's P, M, N plane, as the main pass finds it.
	 */
	static final String FRAGMENT_SHADOW = "#version 330 core\n"
		+ "in vec3 world;\n"
		+ "flat in vec3 fp;\n"
		+ "flat in vec3 fm;\n"
		+ "flat in vec3 fn;\n"
		+ "flat in int tex;\n"
		+ "uniform usampler2DArray texels;\n"
		+ "void main() {\n"
		+ "  if (tex < 0) return;\n"
		+ "  vec3 f = fm - fp, g = fn - fp;\n"
		+ "  vec3 nrm = cross(f, g);\n"
		+ "  vec3 hit = world - fp;\n"
		+ "  vec3 a = cross(g, nrm), b = cross(nrm, f);\n"
		+ "  float da = dot(f, a), db = dot(g, b);\n"
		+ "  if (abs(da) < 1e-6 || abs(db) < 1e-6) return;\n"
		+ "  vec2 uv = vec2(dot(hit, a) / da, dot(hit, b) / db);\n"
		+ "  ivec2 p = ivec2(clamp(int(floor(uv.x * 128.0)), 0, 127), int(floor(uv.y * 128.0)) & 127);\n"
		+ "  if (texelFetch(texels, ivec3(p, tex), 0).r == 0u) discard;\n"
		+ "}\n";

	/** "tex == a || tex == b ..." for the shader. */
	static String anyOf(int[] textures) {
		StringBuilder b = new StringBuilder();
		for (int t : textures) {
			b.append(b.length() == 0 ? "" : " || ").append("tex == ").append(t);
		}
		return b.toString();
	}

	/**
	 * HD'S MATERIALS: how the game's textures take the HD light (phase 4 on DeathPlateau-Bugs#146).
	 * The game knows nothing of materials; these go by texture, which is all a face has to say.
	 */
	/** "int hdLayerOf(int t)": the HD texture's layer for a game texture, -1 for none. */
	static String hdLayerOf() {
		StringBuilder b = new StringBuilder("int hdLayerOf(int t) {\n");
		for (int i = 0; i < HD_TEXTURE_IDS.length; i++) {
			b.append("  if (t == ").append(HD_TEXTURE_IDS[i]).append(") return ").append(i).append(";\n");
		}
		return b.append("  return -1;\n}\n").toString();
	}

	static final String HD_MATERIAL = ""
		+ "uniform int smoothTextures;\n"
		+ "uniform int hdTexturesOn;\n"
		+ "uniform int groundTexturesOn;\n"
		+ "uniform int normalMapping;\n"
		+ "uniform sampler2DArray hdNormals;\n"
		+ "uniform float saturation;\n"
		+ "uniform float contrast;\n"
		+ "uniform int colourFilter;\n"
		+ "uniform int season;\n"
		+ "uniform float groundFog;\n"
		+ "uniform float feetY;\n"
		// SATURATION, CONTRAST AND A COLOUR FILTER (117HD's), on the scene's colour before the
		// colour-blind correction: greyscale, sepia, cool, warm.
		+ "vec3 hdGrade(vec3 c) {\n"
		+ "  float y = dot(c, vec3(0.2126, 0.7152, 0.0722));\n"
		+ "  c = mix(vec3(y), c, saturation);\n"
		+ "  c = (c - 0.5) * contrast + 0.5;\n"
		+ "  if (colourFilter == 1) c = vec3(dot(c, vec3(0.2126, 0.7152, 0.0722)));\n"
		+ "  else if (colourFilter == 2) c = vec3(dot(c, vec3(0.393, 0.769, 0.189)), dot(c, vec3(0.349, 0.686, 0.168)), dot(c, vec3(0.272, 0.534, 0.131)));\n"
		+ "  else if (colourFilter == 3) c *= vec3(0.9, 1.0, 1.12);\n"
		+ "  else if (colourFilter == 4) c *= vec3(1.1, 1.0, 0.88);\n"
		+ "  return clamp(c, 0.0, 1.0);\n"
		+ "}\n"
		+ "uniform sampler2DArray hdTextures;\n"
		+ hdLayerOf()
		+ "vec3 hdRgb(uint c) {\n"
		+ "  return vec3(float((c >> 16) & 255u), float((c >> 8) & 255u), float(c & 255u)) / 255.0;\n"
		+ "}\n"
		// SMOOTHING. Pix3D takes the one nearest texel, so up close the game's 128-texel textures are
		// big square blocks. Smoothed, a pixel blends the four nearest - leaving out holes, so leaves
		// and railings blend only with themselves - while whether there is a hole at all is still the
		// nearest texel's (the caller has discarded it), so every edge stays where the game has it.
		// AN HD TEXTURE, where the setting is on and the game texture has one: across clamped and down
		// wrapped as the game's, mipmapped, and smooth. Whether there is a hole is still the game's.
		+ "vec3 hdSample(vec2 uv, uint nearest) {\n"
		+ "  int layer = hdTexturesOn == 1 ? hdLayerOf(tex) : -1;\n"
		+ "  if (layer >= 0) {\n"
		+ "    float down = tex == 31 ? time * " + HD_LAVA_SCROLL + " : 0.0;\n"
		+ "    vec3 at = vec3(clamp(uv.x, 0.5 / " + HD_TEXTURE_SIZE + ".0, 1.0 - 0.5 / " + HD_TEXTURE_SIZE + ".0), uv.y + down, float(layer));\n"
		// NORMAL MAPPING: the texture's bumps tilt the face's normal, along the texture's own across
		// (M - P) and down (N - P) - a normal map's up is the picture's top, which is down's opposite
		+ "    if (normalMapping == 1 && length(nrm) > 0.001) {\n"
		+ "      vec3 t = texture(hdNormals, at).xyz * 2.0 - 1.0;\n"
		+ "      vec3 n = normalize(nrm);\n"
		+ "      vec3 f = fm - fp, g = fn - fp;\n"
		+ "      vec3 across = normalize(f - n * dot(f, n) + vec3(1e-6)), down = normalize(g - n * dot(g, n) + vec3(1e-6));\n"
		+ "      hdBump = normalize(across * t.x - down * t.y + n * t.z);\n"
		+ "    }\n"
		+ "    return texture(hdTextures, at).rgb;\n"
		+ "  }\n"
		+ "  if (smoothTextures == 0) return hdRgb(nearest);\n"
		+ "  vec2 f = uv * 128.0 - 0.5;\n"
		+ "  ivec2 b = ivec2(floor(f));\n"
		+ "  vec2 w = fract(f);\n"
		+ "  vec3 sum = vec3(0.0);\n"
		+ "  float total = 0.0;\n"
		+ "  for (int j = 0; j < 2; j++) {\n"
		+ "    for (int i = 0; i < 2; i++) {\n"
		+ "      uint c = texelFetch(texels, ivec3(clamp(b.x + i, 0, 127), (b.y + j) & 127, tex), 0).r;\n"
		+ "      float k = (i == 1 ? w.x : 1.0 - w.x) * (j == 1 ? w.y : 1.0 - w.y);\n"
		+ "      if (c != 0u) {\n"
		+ "        sum += hdRgb(c) * k;\n"
		+ "        total += k;\n"
		+ "      }\n"
		+ "    }\n"
		+ "  }\n"
		+ "  return total > 0.0 ? sum / total : hdRgb(nearest);\n"
		+ "}\n"
		// THE GROUND'S DETAIL. The game's ground is colour alone; which ground it is, is read from that
		// colour as the game's own maps use it: grey is road and rock, near white snow, green grass,
		// and the browns dirt below a lightness and sand above. Each blends into the next, as the
		// colours do across a tile, and the detail only darkens and lightens the game's colour.
		+ "void groundKinds(int hsl, out float grass, out float dirt, out float sand, out float snow, out float rock) {\n"
		+ "  float h = float(hsl >> 10), s = float((hsl >> 7) & 7), l = float(hsl & 127);\n"
		+ "  snow = smoothstep(92.0, 108.0, l) * (1.0 - smoothstep(2.0, 4.0, s));\n"
		+ "  rock = (1.0 - smoothstep(1.0, 2.5, s)) * (1.0 - snow);\n"
		+ "  float colourful = 1.0 - snow - rock;\n"
		+ "  float green = smoothstep(9.5, 12.5, h) * (1.0 - smoothstep(24.0, 30.0, h));\n"
		+ "  float light = smoothstep(40.0, 55.0, l);\n"
		+ "  grass = colourful * green;\n"
		+ "  sand = colourful * (1.0 - green) * light;\n"
		+ "  dirt = colourful * (1.0 - green) * (1.0 - light);\n"
		+ "}\n"
		// the ground's bumps: each kind's normal map as much as the ground is that kind (grass is flat);
		// across is east (x), and the picture's top is north's opposite, as the detail lies
		+ "void hdGroundBump(int hsl) {\n"
		+ "  float grass, dirt, sand, snow, rock;\n"
		+ "  groundKinds(hsl, grass, dirt, sand, snow, rock);\n"
		+ "  vec2 uv = world.xz / 256.0;\n"
		+ "  float base = " + HD_TEXTURE_FILES.length + ".0;\n"
		+ "  vec3 t = grass * vec3(0.0, 0.0, 1.0) + dirt * (texture(hdNormals, vec3(uv, base + 1.0)).xyz * 2.0 - 1.0)\n"
		+ "      + sand * (texture(hdNormals, vec3(uv, base + 2.0)).xyz * 2.0 - 1.0) + snow * (texture(hdNormals, vec3(uv, base + 3.0)).xyz * 2.0 - 1.0)\n"
		+ "      + rock * (texture(hdNormals, vec3(uv, base + 4.0)).xyz * 2.0 - 1.0);\n"
		+ "  if (length(t) < 0.001 || length(nrm) < 0.001) return;\n"
		+ "  vec3 n = normalize(nrm);\n"
		+ "  vec3 across = normalize(vec3(1.0, 0.0, 0.0) - n * n.x), down = normalize(vec3(0.0, 0.0, 1.0) - n * n.z);\n"
		+ "  hdBump = normalize(across * t.x - down * t.y + n * t.z);\n"
		+ "}\n"
		+ "vec3 hdGround(vec3 c, int hsl) {\n"
		+ "  float grass, dirt, sand, snow, rock;\n"
		+ "  groundKinds(hsl, grass, dirt, sand, snow, rock);\n"
		+ "  vec2 uv = world.xz / 256.0;\n"
		+ "  float base = " + HD_TEXTURE_FILES.length + ".0;\n"
		+ "  float d = grass * texture(hdTextures, vec3(uv, base)).r + dirt * texture(hdTextures, vec3(uv, base + 1.0)).r\n"
		+ "      + sand * texture(hdTextures, vec3(uv, base + 2.0)).r + snow * texture(hdTextures, vec3(uv, base + 3.0)).r\n"
		+ "      + rock * texture(hdTextures, vec3(uv, base + 4.0)).r;\n"
		+ "  return clamp(c * mix(1.0, d * 2.0, 0.6), 0.0, 1.0);\n"
		+ "}\n"
		// MODEL TEXTURES: a plain model's face by its colour - grey is stone (walls, statues, grey rocks) and
		// takes rock's detail; brown - wood, but tan rocks too, which colour cannot tell apart - takes a
		// neutral wear - laid on from whichever side it most faces (a model has no texture points of its
		// own), into the game's own colour.
		+ "vec3 hdModelDetail(vec3 c, int hsl) {\n"
		+ "  float h = float(hsl >> 10), s = float((hsl >> 7) & 7), l = float(hsl & 127);\n"
		+ "  float stone = (1.0 - smoothstep(1.0, 2.5, s)) * smoothstep(12.0, 24.0, l) * (1.0 - smoothstep(100.0, 115.0, l));\n"
		+ "  float wood = smoothstep(1.5, 2.5, s) * smoothstep(2.5, 4.0, h) * (1.0 - smoothstep(9.5, 11.5, h)) * (1.0 - smoothstep(55.0, 70.0, l));\n"
		+ "  if (stone + wood < 0.01 || length(nrm) < 0.001) return c;\n"
		+ "  vec3 an = abs(normalize(nrm));\n"
		+ "  vec2 uv = an.y >= max(an.x, an.z) ? world.xz : an.x > an.z ? world.zy : world.xy;\n"
		+ "  uv /= 128.0;\n"
		+ "  float base = " + HD_TEXTURE_FILES.length + ".0;\n"
		+ "  float d = stone * texture(hdTextures, vec3(uv, base + 5.0)).r + wood * texture(hdTextures, vec3(uv, base + 6.0)).r;\n"
		+ "  d += (1.0 - stone - wood) * 0.5;\n"
		+ "  return clamp(c * mix(1.0, d * 2.0, 0.45), 0.0, 1.0);\n"
		+ "}\n"
		// SEASONS (117HD's seasonal themes): autumn turns what is green golden and orange; winter frosts it
		// and lays snow on grassy and earthy ground and on what faces the sky - each by the light it has.
		+ "float hdLum(vec3 c) { return dot(c, vec3(0.3, 0.59, 0.11)); }\n"
		+ "vec3 hdSeasonPlant(vec3 c) {\n"
		+ "  if (season == 1) return mix(c, vec3(hdLum(c)) * vec3(1.45, 0.95, 0.45), 0.6);\n"
		+ "  if (season == 2) return mix(c, vec3(0.85, 0.9, 0.95) * max(hdLum(c) * 1.6, 0.3), 0.45);\n"
		+ "  return c;\n"
		+ "}\n"
		+ "vec3 hdSnow(vec3 c, float amount) {\n"
		+ "  return mix(c, vec3(0.92, 0.95, 1.0) * max(hdLum(c) * 2.2, 0.3), clamp(amount, 0.0, 1.0));\n"
		+ "}\n"
		+ "vec3 hdSeasonGround(vec3 c, int hsl) {\n"
		+ "  float grass, dirt, sand, snow, rock;\n"
		+ "  groundKinds(hsl, grass, dirt, sand, snow, rock);\n"
		+ "  if (season == 1) return mix(c, vec3(hdLum(c)) * vec3(1.4, 1.0, 0.5), grass * 0.7);\n"
		+ "  float up = length(nrm) > 0.001 ? smoothstep(0.6, 0.85, -normalize(nrm).y) : 1.0;\n"
		+ "  return hdSnow(c, (grass + dirt * 0.8 + rock * 0.3) * up * 0.9);\n"
		+ "}\n"

		// SHINE: the sun's highlight on a polished face, broader than water's glint.
		+ "vec3 hdShine(vec3 c) {\n"
		+ "  if (length(nrm) < 0.001) return c;\n"
		+ "  vec3 eye = normalize(-rel);\n"
		+ "  vec3 n = normalize(nrm);\n"
		+ "  if (dot(n, eye) < 0.0) n = -n;\n"
		+ "  float spec = pow(max(dot(reflect(-sunDir, n), eye), 0.0), 24.0) * sunShadow() * glare;\n"
		+ "  vec3 sunTint = sunColour / max(0.001, dot(sunColour, vec3(0.2126, 0.7152, 0.0722)));\n"
		+ "  return clamp(c + sunTint * spec * 0.3 * min(1.0, length(sunColour) * 4.0), 0.0, 1.0);\n"
		+ "}\n"
		// A texel by its material: lava shows its own colour in any light, as the game draws it at
		// full brightness; lava crust's cracks do, its rock takes the light; water and polish take
		// their shine. A crack is red over blue - red, orange and the yellow-hot middle alike (red
		// over green and blue left the yellow out, lit it like the rock, and the Infernal cape's
		// cracks came out olive) - and the rock is near black and grey with red a shade in it.
		+ "vec3 hdMaterial(vec3 rgb) {\n"
		+ "  if (" + anyOf(GLOWING_TEXTURES) + ") return rgb;\n"
		+ "  vec3 lit = hdTexel(rgb);\n"
		+ "  if (tex == " + LAVA_CRUST_TEXTURE + ") lit = mix(lit, rgb, smoothstep(0.15, 0.45, rgb.r - rgb.b));\n"
		+ "  if (" + anyOf(WATER_TEXTURES) + ") return hdWater(lit);\n"
		+ "  if (" + anyOf(SHINY_TEXTURES) + ") return hdShine(lit);\n"
		+ "  if (season > 0 && (" + anyOf(LEAF_TEXTURES) + ")) return hdSeasonPlant(lit);\n"
		+ "  if (season == 2 && (" + anyOf(ROOF_TEXTURES) + ") && length(nrm) > 0.001) return hdSnow(lit, smoothstep(0.35, 0.7, -normalize(nrm).y) * 0.85);\n"
		+ "  return lit;\n"
		+ "}\n";

	static final String FRAGMENT_HD = FRAGMENT
		.replace("out vec4 colour;\n", "out vec4 colour;\n" + HD_LIGHT + HD_MATERIAL)
		.replace("  colour.rgb = colourBlind(colour.rgb);\n", "  colour.rgb = colourBlind(hdGrade(colour.rgb));\n")
		// the fog fades into the sky rather than to black (black underground, where the sky is)
		.replace("  if (fog.y > fog.x) colour.rgb *= 1.0 - clamp((tiles - fog.x) / (fog.y - fog.x), 0.0, 1.0);\n",
			"  if (fog.y > fog.x) colour.rgb = mix(colour.rgb, fogColour, clamp((tiles - fog.x) / (fog.y - fog.x), 0.0, 1.0));\n"
			// GROUND FOG (117HD's, where an area has it): a mist lying low, below the ground about the
			// camera, thicker with distance - in the dips and hollows, not over the hills
			+ "  if (groundFog > 0.0) colour.rgb = mix(colour.rgb, fogColour, groundFog * 0.65"
			+ " * clamp((world.y - (feetY - 160.0)) / 200.0, 0.0, 1.0) * smoothstep(3.0, 20.0, tiles));\n")
		// the unlit colour where there is one, lit here; the baked one otherwise
		.replace("    int i = clamp(int(shade + 0.25), 0, 65535);\n"
			+ "    colour = texelFetch(palette, ivec2(i & 255, i >> 8), 0);\n",
			"    if (unlitColour >= 0) {\n"
			+ "      if (groundTexturesOn == 1 && normalMapping == 1 && isGround == 1) hdGroundBump(unlitColour);\n"
			+ "      colour = vec4(hdPalette(clamp(unlitColour, 0, 65535)), 1.0);\n"
			+ "      if (groundTexturesOn == 1 && isGround == 1) colour.rgb = hdGround(colour.rgb, unlitColour);\n"
			+ "      else if (hdTexturesOn == 1 && isGround == 0) colour.rgb = hdModelDetail(colour.rgb, unlitColour);\n"
			+ "      if (season > 0 && isGround == 1) colour.rgb = hdSeasonGround(colour.rgb, unlitColour);\n"
			+ "      else if (season > 0 && isPlant == 1) colour.rgb = hdSeasonPlant(colour.rgb);\n"
			+ "    } else {\n"
			+ "      int i = clamp(int(shade + 0.25), 0, 65535);\n"
			+ "      colour = texelFetch(palette, ivec2(i & 255, i >> 8), 0);\n"
			+ "    }\n")
		// the banding smoothed only where the game's baked colour is drawn; HD's own light blends its steps
		.replace("    }\n    colour.rgb = unband(colour.rgb, shade);\n", "      colour.rgb = unband(colour.rgb, shade);\n    }\n")
		// a texel lit here, not shaded by the game's four steps
		.replace("    int s = clamp(int(shade), 0, 127);\n", "    int s = 0;\n")
		.replace("    colour = vec4(float((c >> 16) & 255u), float((c >> 8) & 255u), float(c & 255u), 255.0) / 255.0;\n",
			"    colour = vec4(hdMaterial(hdSample(uv, c)), 1.0);\n");

	/**
	 * DAY AND NIGHT (117HD's cycle; DeathPlateau-Bugs#146): this moment's sun or moon, light and sky,
	 * from the HD settings and the clock. At noon the sun stands where the Sun height and Sun direction
	 * settings put it, and the light, sky and fog are exactly those of the cycle switched off; it rises
	 * in the east of that, warm and low, sets in the west, and through the night a dim, cool moon lights
	 * the world (and casts the shadows) while the sky light falls to Night brightness's share.
	 */
	static final class DaySky {

		/** The light that lights: the sun's while it is up, else the moon's. Towards it, game axes. */
		final float[] light = new float[3];
		/** Times the sun's colour, and times the sky's (ambient) colour. */
		final float[] lightMul = new float[3];
		final float[] ambientMul = new float[3];
		/** The sky at the horizon (the fog's colour) and overhead. */
		final float[] horizon = new float[3];
		final float[] zenith = new float[3];
		final float[] sun = new float[3];
		final float[] moon = new float[3];
		/** How much of the sun's and the moon's discs show, and of the stars, 0 to 1. */
		float sunShows;
		float moonShows;
		float stars;
		/** The time of day: 0 midnight, 0.25 sunrise, 0.5 noon, 0.75 sunset. */
		float time;
	}

	/** The fixed times the cycle setting can hold: dawn, sunrise, day, sunset, dusk, night. */
	static final float[] FIXED_TIMES = { 0.22f, 0.26f, 0.5f, 0.74f, 0.78f, 0f };

	/** This moment's time of day for the setting: -1 when the cycle is off. */
	static float timeOfDay(HdLight l, long millis, java.util.TimeZone zone) {
		switch (l.cycle) {
		case 1:                                            // one day an hour
			return (millis % 3600000L) / 3600000f;
		case 2: {                                          // the player's own clock
			long local = millis + zone.getOffset(millis);
			return (float) (((local % 86400000L) + 86400000L) % 86400000L) / 86400000f;
		}
		case 3: {                                          // a day every so many minutes
			long day = Math.max(1, l.cycleMinutes) * 60000L;
			return (millis % day) / (float) day;
		}
		default:
			return l.cycle >= 4 && l.cycle - 4 < FIXED_TIMES.length ? FIXED_TIMES[l.cycle - 4] : -1f;
		}
	}

	static float smooth(float a, float b, float x) {
		float t = Math.max(0f, Math.min(1f, (x - a) / (b - a)));
		return t * t * (3f - 2f * t);
	}

	/** The sky at this time of day, over the day's own sky colour; null when the cycle is off. */
	static DaySky daySky(HdLight l, float t, float[] day) {
		if (t < 0f) {
			return null;
		}
		DaySky d = new DaySky();
		d.time = t;
		double peak = Math.asin(Math.max(0.05, Math.min(1.0, -l.sunDir[1])));      // the setting's height
		double round = Math.atan2(l.sunDir[0], l.sunDir[2]);                         // and its direction
		double a = 2 * Math.PI * (t - 0.25);
		double elev = peak * Math.sin(a);
		double az = round + (t - 0.5) * Math.PI;
		d.sun[0] = (float) (Math.sin(az) * Math.cos(elev));
		d.sun[1] = (float) -Math.sin(elev);
		d.sun[2] = (float) (Math.cos(az) * Math.cos(elev));
		d.moon[0] = -d.sun[0];
		d.moon[1] = -d.sun[1];
		d.moon[2] = -d.sun[2];
		float s = (float) Math.sin(elev);
		float dayW = smooth(-0.10f, 0.20f, s);
		float warm = 1f - smooth(0.05f, 0.40f, s);
		float night = l.nightBrightness;
		float up = smooth(-0.02f, 0.12f, s);
		boolean sunUp = s >= -0.02f;
		System.arraycopy(sunUp ? d.sun : d.moon, 0, d.light, 0, 3);
		float[] warmSun = { 1.1f, 0.62f, 0.32f };
		float moonW = smooth(-0.02f, 0.15f, -s);
		float[] moonLight = { 0.28f, 0.34f, 0.5f };
		for (int i = 0; i < 3; i++) {
			d.lightMul[i] = sunUp ? (1f + (warmSun[i] - 1f) * warm) * up : moonLight[i] * 0.55f * night * moonW;
			float dayAmb = 1f + (new float[] { 1.12f, 0.86f, 0.7f }[i] - 1f) * warm * 0.8f;
			float nightAmb = new float[] { 0.24f, 0.28f, 0.42f }[i] * night;
			d.ambientMul[i] = nightAmb + (dayAmb - nightAmb) * dayW;
			float sunset = new float[] { 0.95f, 0.55f, 0.35f }[i];
			float dark = new float[] { 0.015f, 0.02f, 0.05f }[i];
			float lit = day[i] + (sunset - day[i]) * warm * 0.8f;
			d.horizon[i] = dark + (lit - dark) * dayW;
			d.zenith[i] = dark * 0.6f + (day[i] * new float[] { 0.75f, 0.85f, 1f }[i] - dark * 0.6f) * dayW;
		}
		d.sunShows = l.sunMoon ? up : 0f;
		d.moonShows = l.sunMoon ? moonW : 0f;
		d.stars = l.stars ? 1f - smooth(-0.25f, 0f, s) : 0f;
		return d;
	}

	/** The sky behind the world, when day and night are on: a whole-viewport triangle, no vertices. */
	static final String VERTEX_SKY = "#version 330 core\n"
		+ "out vec2 screen;\n"
		+ "void main() {\n"
		+ "  vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);\n"
		+ "  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);\n"
		+ "  screen = p;\n"
		+ "}\n";

	/**
	 * Each pixel's line of sight, the camera's projection run backwards (the scene's vertex shader
	 * forwards): the gradient from horizon to overhead, the sun's and the moon's discs, and stars.
	 */
	static final String FRAGMENT_SKY = "#version 330 core\n"
		+ "in vec2 screen;\n"
		+ "uniform vec4 rot;\n"
		+ "uniform vec3 view;\n"
		+ "uniform vec2 centre;\n"
		+ "uniform vec3 horizon;\n"
		+ "uniform vec3 zenith;\n"
		+ "uniform vec3 sunDir;\n"
		+ "uniform vec3 moonDir;\n"
		+ "uniform vec3 sunColour;\n"
		+ "uniform float sunShows;\n"
		+ "uniform float moonShows;\n"
		+ "uniform float stars;\n"
		+ "uniform float time;\n"
		+ "out vec4 colour;\n"
		+ "void main() {\n"
		+ "  vec2 px = vec2(screen.x * view.x, (1.0 - screen.y) * view.y);\n"
		+ "  vec3 c = vec3((px - centre) / view.z, 1.0);\n"                 // x1, y1, depth
		+ "  float dy = rot.y * c.y + rot.x * c.z;\n"
		+ "  float z1 = rot.y * c.z - rot.x * c.y;\n"
		+ "  vec3 d = normalize(vec3(rot.w * c.x - rot.z * z1, dy, rot.z * c.x + rot.w * z1));\n"
		+ "  float up = -d.y;\n"
		+ "  vec3 col = mix(horizon, zenith, smoothstep(0.0, 0.55, max(up, 0.0)));\n"
		+ "  float sd = dot(d, sunDir);\n"
		+ "  col += sunColour * (smoothstep(0.9990, 0.9994, sd) * 1.5 + pow(max(sd, 0.0), 300.0) * 0.5) * sunShows;\n"
		+ "  col += vec3(0.85, 0.88, 1.0) * smoothstep(0.99935, 0.99965, dot(d, moonDir)) * moonShows;\n"
		+ "  if (stars > 0.0 && up > 0.0) {\n"
		+ "    vec3 q = floor(d * 320.0);\n"
		+ "    float h = fract(sin(dot(q, vec3(12.9898, 78.233, 37.719))) * 43758.5453);\n"
		+ "    float dot0 = 1.0 - smoothstep(0.08, 0.22, length(fract(d * 320.0) - 0.5));\n"
		+ "    if (h > 0.996) col += vec3(stars * dot0 * (h - 0.996) / 0.004 * (0.75 + 0.25 * sin(time * 2.5 + h * 300.0)) * smoothstep(0.0, 0.15, up));\n"
		+ "  }\n"
		+ "  colour = vec4(clamp(col, 0.0, 1.0), 1.0);\n"
		+ "}\n";

	/** The HD plugin's light, or null when it is off: read on the render thread every frame. */
	static volatile HdLight hd;

	/** The GPU plugin's look settings, or null for the game's own: read on the render thread every frame. */
	static volatile Look look;

	/** Remove colour banding and colour blindness correction (see LOOK). */
	static final class Look {

		final boolean smoothBanding;
		/** 0 none, 1 protanopia, 2 deuteranopia, 3 tritanopia. */
		final int colourBlind;
		final float colourBlindStrength;

		Look(boolean smoothBanding, int colourBlind, float colourBlindStrength) {
			this.smoothBanding = smoothBanding;
			this.colourBlind = colourBlind;
			this.colourBlindStrength = colourBlindStrength;
		}
	}

	/** The HD plugin's settings, as the shader takes them. */
	static final class HdLight {

		final float[] sunDir;
		final float[] sunColour;
		final float[] ambientColour;
		final float brightness;
		final boolean bakedShadows;
		/** The shadow map's width and height in texels, 0 for no sun shadows. */
		final int shadowSize;
		/** How strong the point lights are, 0 for none. */
		final float pointStrength;
		/** How much of the game's own shading is kept, 0 (none) to 1 (all of it, relative). */
		float gameShading = 0.75f;
		/** Blend between texels rather than take the nearest (see HD_MATERIAL). */
		boolean smoothTextures = true;
		/** Draw the HD textures where a game texture has one (see HD_TEXTURE_IDS). */
		boolean hdTextures = true;
		/** And the ground's detail (see HD_GROUND_FILES). */
		boolean groundTextures = true;
		/** Anisotropic filtering on them, 0 (none) to 16. */
		int anisotropy = 16;
		/** 0 smooth, 1 soft, 2 pixelated shadow edges. */
		int shadowFilter;
		/** Whether the ground casts sun shadows (hills on what is behind them). */
		boolean terrainShadows = true;
		boolean waterReflections = true;
		/** The sun's glint on water and shine on polish, 0 to 1. */
		float glare = 1f;
		/** The Fog setting everywhere, not each area's own. */
		boolean staticFog;
		/** The Sky colour setting everywhere, not each area's own. */
		boolean overrideSky;
		float saturation = 1f;
		float contrast = 1f;
		/** 0 none, 1 greyscale, 2 sepia, 3 cool, 4 warm. */
		int colourFilter;
		boolean flatShading;
		/** The game's whole shading steps, unblended. */
		boolean vanillaBanding;
		boolean wireframe;
		/** Bumps on the HD textures (their normal maps). */
		boolean normalMapping = true;
		/** 0 summer (the game's own), 1 autumn, 2 winter; and ground fog where an area has it. */
		int season;
		boolean groundFog = true;
		/** Plants and leaves sway in the wind; players and NPCs push grass aside. */
		boolean wind = true;
		boolean push = true;
		/** Lights on NPCs that glow, and on spells, projectiles and graphics. */
		boolean npcLights = true;
		boolean spellLights = true;
		/** Day and night: 0 off, 1 a day an hour, 2 the player's clock, 3 custom, 4-9 a fixed time (FIXED_TIMES). */
		int cycle;
		int cycleMinutes = 60;
		/** How light the night stays, 0 to 3 (1 is 117HD's 100%). */
		float nightBrightness = 1f;
		boolean stars = true;
		boolean sunMoon = true;
		/** The sky behind the world and the fog's colour, red, green, blue 0-1; and the fog's depth in tiles. */
		float[] sky = { 0.55f, 0.68f, 0.84f };
		int fogTiles;

		HdLight(float[] sunDir, float[] sunColour, float[] ambientColour, float brightness, boolean bakedShadows, int shadowSize,
			float pointStrength) {
			this.pointStrength = pointStrength;
			this.sunDir = sunDir;
			this.sunColour = sunColour;
			this.ambientColour = ambientColour;
			this.brightness = brightness;
			this.bakedShadows = bakedShadows;
			this.shadowSize = shadowSize;
		}
	}

	void init() {
		if (this.initialised) {
			// A SECOND CONTEXT for the same scene: the old one's buffers went with it, and the
			// chunks' floats were let go once uploaded - so every chunk is built again.
			Arrays.fill(this.uploadedTarget, null);
			Arrays.fill(this.vbo, 0);
			Arrays.fill(this.alphaTarget, null);
			Arrays.fill(this.chunkAlphaVbo, 0);
			this.rebuildAll = true;
			this.hdTextures = 0;
			this.anisotropySet = -1;
		}
		this.initialised = true;
		this.program = GpuPresenter.Canvas.program(VERTEX, FRAGMENT);
		try {
			this.hdProgram = GpuPresenter.Canvas.program(VERTEX_HD, FRAGMENT_HD);
			this.shadowProgram = GpuPresenter.Canvas.program(VERTEX_SHADOW, FRAGMENT_SHADOW);
			this.skyProgram = GpuPresenter.Canvas.program(VERTEX_SKY, FRAGMENT_SKY);
		} catch (RuntimeException refused) {
			// A driver that will not take the HD shader still draws plain GPU.
			this.hdProgram = 0;
			jagex2.client.DevLog.log("GPU", "the HD shader would not compile: " + refused.getMessage());
		}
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
		glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_R32UI, 128, 128, Pix3D.TEXTURE_COUNT, 0, GL_RED_INTEGER, GL_UNSIGNED_INT,
			(IntBuffer) null);
		glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
		glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
	}

	/** Anisotropic filtering on a texture array, where the driver has it (GL 4.6 or the extension). */
	static void anisotropy(int tex, int level) {
		org.lwjgl.opengl.GLCapabilities caps = org.lwjgl.opengl.GL.getCapabilities();
		if (!caps.GL_EXT_texture_filter_anisotropic && !caps.GL_ARB_texture_filter_anisotropic) {
			return;
		}
		float most = glGetFloat(0x84FF);                     // MAX_TEXTURE_MAX_ANISOTROPY
		glBindTexture(GL_TEXTURE_2D_ARRAY, tex);
		glTexParameterf(GL_TEXTURE_2D_ARRAY, 0x84FE, Math.max(1f, Math.min(most, level)));   // TEXTURE_MAX_ANISOTROPY
		glBindTexture(GL_TEXTURE_2D_ARRAY, 0);
	}

	/**
	 * THE HD TEXTURES, READ OFF THE RENDER THREAD. Reading the 33 pictures took half a second to three
	 * seconds, and it was done on the render thread in the middle of a frame: switching HD on, or the
	 * GPU plugin starting again with it on (a new anti-aliasing setting), froze the picture that long.
	 * Now the first frame that wants them starts the reading on a thread of its own and draws without
	 * them; the frame after it finishes sends them to the card, which is all the render thread does.
	 */
	private void takeHdTextures() {
		java.util.concurrent.FutureTask<java.nio.ByteBuffer[]> load = this.hdLoad;
		if (load == null) {
			load = new java.util.concurrent.FutureTask<java.nio.ByteBuffer[]>(new java.util.concurrent.Callable<java.nio.ByteBuffer[]>() {

				public java.nio.ByteBuffer[] call() {
					return decodeHdTextures();
				}
			});
			this.hdLoad = load;
			this.hdLoadStarted = System.nanoTime();
			Thread t = new Thread(load, "HD textures");
			t.setDaemon(true);
			t.setPriority(Thread.MIN_PRIORITY);
			t.start();
			return;
		}
		if (!load.isDone()) {
			return;
		}
		this.hdLoad = null;
		java.nio.ByteBuffer[] decoded;
		try {
			decoded = load.get();
		} catch (Exception e) {
			decoded = null;
		}
		if (decoded == null) {
			this.hdTextures = -1;
			this.hdNormals = -1;
			return;
		}
		long sent = System.nanoTime();
		int n = HD_TEXTURE_FILES.length + HD_GROUND_FILES.length;
		this.hdTextures = array(decoded[0], n);
		this.hdNormals = array(decoded[1], n);
		this.anisotropySet = -1;
		jagex2.client.DevLog.log("GPU", "HD textures read in " + (sent - this.hdLoadStarted) / 1000000 + " ms on their own thread, sent in "
			+ (System.nanoTime() - sent) / 1000000 + " ms");
	}

	/** The HD textures being read, or null. Render thread. */
	private java.util.concurrent.FutureTask<java.nio.ByteBuffer[]> hdLoad;
	private long hdLoadStarted;

	/**
	 * The HD textures and their normal maps, as two buffers of RGBA layers, for array() to put into one
	 * array each, with mipmaps, repeated both ways. A file missing or unreadable gives null - the setting
	 * then does nothing (-1), with a line in the log, rather than stopping the scene. Any thread.
	 */
	static java.nio.ByteBuffer[] decodeHdTextures() {
		String[] files = new String[HD_TEXTURE_FILES.length + HD_GROUND_FILES.length];
		System.arraycopy(HD_TEXTURE_FILES, 0, files, 0, HD_TEXTURE_FILES.length);
		System.arraycopy(HD_GROUND_FILES, 0, files, HD_TEXTURE_FILES.length, HD_GROUND_FILES.length);
		int n = files.length, size = HD_TEXTURE_SIZE;
		java.nio.ByteBuffer pixels = BufferUtils.createByteBuffer(size * size * 4 * n);
		java.nio.ByteBuffer normals = BufferUtils.createByteBuffer(size * size * 4 * n);
		int[] row = new int[size * size];
		try {
			for (String name : files) {
				// its normal map, or flat (straight out of the face) for a texture with none
				java.awt.image.BufferedImage bumps = null;
				java.io.InputStream nin = GpuScene.class.getResourceAsStream("/deathplateau/hd/textures/" + name + "_n.png");
				if (nin != null) {
					try {
						bumps = javax.imageio.ImageIO.read(nin);
					} finally {
						nin.close();
					}
				}
				// one getRGB for the whole picture: a call per pixel was most of the time this took
				boolean bumpsFit = bumps != null && bumps.getWidth() == size && bumps.getHeight() == size;
				if (bumpsFit) {
					bumps.getRGB(0, 0, size, size, row, 0, size);
				}
				for (int i = 0; i < size * size; i++) {
					int rgb = bumpsFit ? row[i] : 0x8080FF;
					normals.put((byte) (rgb >> 16)).put((byte) (rgb >> 8)).put((byte) rgb).put((byte) 255);
				}
				java.io.InputStream in = GpuScene.class.getResourceAsStream("/deathplateau/hd/textures/" + name + ".jpg");
				if (in == null) {
					throw new java.io.IOException(name + ".jpg is not in the client");
				}
				java.awt.image.BufferedImage im;
				try {
					im = javax.imageio.ImageIO.read(in);
				} finally {
					in.close();
				}
				if (im == null || im.getWidth() != size || im.getHeight() != size) {
					throw new java.io.IOException(name + ".jpg is not a " + size + " x " + size + " picture");
				}
				im.getRGB(0, 0, size, size, row, 0, size);
				for (int i = 0; i < size * size; i++) {
					int rgb = row[i];
					pixels.put((byte) (rgb >> 16)).put((byte) (rgb >> 8)).put((byte) rgb).put((byte) 255);
				}
			}
		} catch (java.io.IOException e) {
			jagex2.client.DevLog.log("GPU", "the HD textures would not load, so the game's own are drawn: " + e.getMessage());
			return null;
		}
		pixels.flip();
		normals.flip();
		return new java.nio.ByteBuffer[] { pixels, normals };
	}

	/** n layers of HD_TEXTURE_SIZE squared RGBA into a texture array, mipmapped, repeated both ways. */
	static int array(java.nio.ByteBuffer pixels, int n) {
		int size = HD_TEXTURE_SIZE;
		int tex = glGenTextures();
		glBindTexture(GL_TEXTURE_2D_ARRAY, tex);
		glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, size, size, n, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
		glGenerateMipmap(GL_TEXTURE_2D_ARRAY);
		glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
		glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
		// Repeated both ways: the ground's detail runs on across the map. The game textures' swaps
		// are held across in the shader instead (hdSample), half a texel inside, as the game's are.
		glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_S, GL_REPEAT);
		glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_T, GL_REPEAT);
		glBindTexture(GL_TEXTURE_2D_ARRAY, 0);
		return tex;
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

	/**
	 * One texture's 128 x 128 texels, Pix3D.getTexels' first brightness step. Game thread.
	 *
	 * Read straight from the texture's palette, as getTexels reads it, and not through getTexels: an
	 * animated texture's pixels are new every frame (Client.updateTextures pushes its texels back to
	 * the pool), so getTexels built all four brightness steps - 65536 ints - again each frame for the
	 * one step used here. The texture is still marked as drawn this frame, as getTexels marks it, so
	 * it goes on animating while the GPU draws the scene (the software pass only picks, and reads no
	 * texels).
	 */
	private int[] texels(int t) {
		jagex2.graphics.Pix8 tex = Pix3D.textures[t];
		int[] out = this.textureQueue.spare();
		if (!Pix3D.lowMem && tex != null && Pix3D.texturePalette != null && Pix3D.texturePalette[t] != null && tex.pixels != null
			&& (tex.wi == 64 && tex.pixels.length >= 4096 || tex.wi == 128 && tex.pixels.length >= 16384)) {
			Pix3D.textureCycle[t] = Pix3D.cycle++;
			int[] palette = Pix3D.texturePalette[t];
			byte[] px = tex.pixels;
			if (tex.wi == 64) {
				for (int y = 0; y < 128; y++) {
					for (int x = 0; x < 128; x++) {
						out[y * 128 + x] = palette[px[(y >> 1 << 6) + (x >> 1)] & 0xFF] & 0xF8F8FF;
					}
				}
			} else {
				for (int i = 0; i < 16384; i++) {
					out[i] = palette[px[i] & 0xFF] & 0xF8F8FF;
				}
			}
			return out;
		}
		int[] from = Pix3D.getTexels(t);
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
		int[][] layers = this.textureQueue.take(this.drainedLayers);
		if (layers == null) {
			return;
		}
		if (this.layer == null) {
			this.layer = BufferUtils.createIntBuffer(128 * 128);
		}
		glBindTexture(GL_TEXTURE_2D_ARRAY, this.texels);
		for (int l = 0; l < layers.length; l++) {
			int[] texels = layers[l];
			if (texels == null) {
				continue;
			}
			layers[l] = null;
			this.layer.clear();
			this.layer.put(texels).flip();
			glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, l, 128, 128, 1, GL_RED_INTEGER, GL_UNSIGNED_INT, this.layer);
			this.textureQueue.recycle(texels);
		}
		this.drainedLayers = layers;                       // all null again: the queue's next
	}

	/** The queue's last batch, emptied, to hand back at the next take. Render thread. */
	private int[][] drainedLayers;

	/**
	 * Draws the prepared scene into the window rectangle (x, y, w, h) - framebuffer pixels, y from
	 * the top - that the viewport covers on the screen.
	 */
	void draw(Frame f, int x, int y, int w, int h, int framebufferH) {
		if (f == null || w <= 0 || h <= 0) {
			return;
		}
		long t0 = System.nanoTime();
		this.movingSent = null;
		this.uploadTextures();
		HdLight sunLight = hd;
		// DAY AND NIGHT: this frame's sun or moon and sky (none underground, where there is no day)
		DaySky day = null;
		if (sunLight != null && this.hdProgram != 0 && !f.underground) {
			float[] where = sunLight.overrideSky ? null : area(f.worldX, f.worldZ);
			float[] daySkyColour = where != null ? new float[] { where[4], where[5], where[6] } : sunLight.sky;
			day = daySky(sunLight, timeOfDay(sunLight, System.currentTimeMillis(), ZONE), daySkyColour);
		}
		boolean sunShadows = sunLight != null && sunLight.shadowSize > 0 && this.hdProgram != 0 && this.shadowProgram != 0
			&& !f.underground;
		if (sunShadows) {
			this.shadowPass(f, sunLight, day != null ? day.light : sunLight.sunDir);
		}
		glEnable(GL_SCISSOR_TEST);
		glViewport(x, framebufferH - y - h, w, h);
		glScissor(x, framebufferH - y - h, w, h);
		HdLight skyLight = hd;
		boolean skyBehind = skyLight != null && this.hdProgram != 0 && !f.underground;
		float[] skyArea = skyBehind && !skyLight.overrideSky ? area(f.worldX, f.worldZ) : null;
		if (day != null) {
			glClearColor(day.horizon[0], day.horizon[1], day.horizon[2], 1f);
		} else if (skyArea != null) {
			glClearColor(skyArea[4], skyArea[5], skyArea[6], 1f);
		} else if (skyBehind) {
			glClearColor(skyLight.sky[0], skyLight.sky[1], skyLight.sky[2], 1f);
		} else {
			glClearColor(0f, 0f, 0f, 1f);
		}
		glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
		if (day != null && this.skyProgram != 0) {
			this.drawSky(f, day);
		}
		glEnable(GL_DEPTH_TEST);
		glDepthFunc(GL_LESS);
		HdLight light = hd;
		int prog = light != null && this.hdProgram != 0 ? this.hdProgram : this.program;
		this.drewHd = prog == this.hdProgram && prog != 0;
		glUseProgram(prog);
		glUniform3i(glGetUniformLocation(prog, "cam"), f.camX, f.camY, f.camZ);
		glUniform4f(glGetUniformLocation(prog, "rot"), Model.sinTable[f.pitch] / 65536f,
			Model.cosTable[f.pitch] / 65536f, Model.sinTable[f.yaw] / 65536f, Model.cosTable[f.yaw] / 65536f);
		glUniform3f(glGetUniformLocation(prog, "view"), f.vpW, f.vpH, f.zoom);
		glUniform2f(glGetUniformLocation(prog, "centre"), f.centreX, f.centreY);
		glUniform4i(glGetUniformLocation(prog, "reach"), f.camX >> 7, f.camZ >> 7, f.reach, f.topLevel);
		float[] fogArea = light != null && this.drewHd && !f.underground && !light.staticFog ? area(f.worldX, f.worldZ) : null;
		int hdFog = light == null ? 0 : fogArea != null ? Math.max(light.fogTiles, (int) fogArea[7]) : light.fogTiles;
		int fogDepth = Math.max(0, Math.min(light != null && this.drewHd ? Math.max(f.fogTiles, hdFog) : f.fogTiles, f.reach));
		glUniform2f(glGetUniformLocation(prog, "fog"), f.reach - fogDepth, f.reach);
		glUniform1i(glGetUniformLocation(prog, "palette"), 0);
		glUniform1i(glGetUniformLocation(prog, "texels"), 1);
		glActiveTexture(GL_TEXTURE0);
		glBindTexture(GL_TEXTURE_2D, this.palette);
		glActiveTexture(GL_TEXTURE1);
		glBindTexture(GL_TEXTURE_2D_ARRAY, this.texels);
		glActiveTexture(GL_TEXTURE0);
		glBindVertexArray(this.vao);
		Look lk = look;
		glUniform1i(glGetUniformLocation(prog, "smoothBanding"), lk != null && lk.smoothBanding ? 1 : 0);
		glUniform1i(glGetUniformLocation(prog, "colourBlindMode"), lk != null ? lk.colourBlind : 0);
		glUniform1f(glGetUniformLocation(prog, "colourBlindStrength"), lk != null ? lk.colourBlindStrength : 0f);
		int dropNear = glGetUniformLocation(prog, "dropNear");
		if (this.drewHd) {
			float[] towards = day != null ? day.light : light.sunDir;
			glUniform3f(glGetUniformLocation(prog, "sunDir"), towards[0], towards[1], towards[2]);
			float[] where = f.underground ? null : area(f.worldX, f.worldZ);
			float sun = f.underground ? UNDERGROUND_SUN : where != null ? where[8] : 1f;
			// Indoors - the game has taken a roof off (top level under 3) - the roof's shade keeps the sun
			// off, and the light through windows and doors is the sky's: a little more of it.
			float sky = (f.underground ? UNDERGROUND_SKY : f.topLevel < 3 ? INDOOR_SKY : 1f) * (where != null ? where[9] : 1f);
			float[] lm = day != null ? day.lightMul : ONES, am = day != null ? day.ambientMul : ONES;
			glUniform3f(glGetUniformLocation(prog, "sunColour"), light.sunColour[0] * sun * lm[0], light.sunColour[1] * sun * lm[1],
				light.sunColour[2] * sun * lm[2]);
			glUniform3f(glGetUniformLocation(prog, "ambientColour"), light.ambientColour[0] * sky * am[0], light.ambientColour[1] * sky * am[1],
				light.ambientColour[2] * sky * 1.08f * am[2]);
			glUniform1f(glGetUniformLocation(prog, "brightness"), light.brightness);
			glUniform1f(glGetUniformLocation(prog, "lightScale"), LIGHT_SCALE);
			glUniform1f(glGetUniformLocation(prog, "gameShading"), light.gameShading);
			glUniform1i(glGetUniformLocation(prog, "smoothTextures"), light.smoothTextures ? 1 : 0);
			if ((light.hdTextures || light.groundTextures) && this.hdTextures == 0) {
				this.takeHdTextures();
			}
			boolean hdTex = (light.hdTextures || light.groundTextures) && this.hdTextures > 0;
			if (hdTex && this.anisotropySet != light.anisotropy) {
				anisotropy(this.hdTextures, light.anisotropy);
				anisotropy(this.hdNormals, light.anisotropy);
				this.anisotropySet = light.anisotropy;
			}
			glUniform1i(glGetUniformLocation(prog, "hdTexturesOn"), hdTex && light.hdTextures ? 1 : 0);
			glUniform1i(glGetUniformLocation(prog, "groundTexturesOn"), hdTex && light.groundTextures ? 1 : 0);
			glUniform1f(glGetUniformLocation(prog, "saturation"), light.saturation);
			glUniform1f(glGetUniformLocation(prog, "contrast"), light.contrast);
			glUniform1i(glGetUniformLocation(prog, "colourFilter"), light.colourFilter);
			glUniform1i(glGetUniformLocation(prog, "flatShading"), light.flatShading ? 1 : 0);
			glUniform1i(glGetUniformLocation(prog, "vanillaBanding"), light.vanillaBanding ? 1 : 0);
			glUniform1f(glGetUniformLocation(prog, "glare"), light.glare);
			glUniform1i(glGetUniformLocation(prog, "waterReflections"), light.waterReflections ? 1 : 0);
			glUniform1i(glGetUniformLocation(prog, "shadowFilter"), light.shadowFilter);
			glUniform1i(glGetUniformLocation(prog, "season"), f.underground ? 0 : light.season);
			glUniform1f(glGetUniformLocation(prog, "groundFog"), !f.underground && light.groundFog && where != null ? where[10] : 0f);
			glUniform1f(glGetUniformLocation(prog, "feetY"), f.groundY);
			glUniform1i(glGetUniformLocation(prog, "windOn"), light.wind ? 1 : 0);
			glUniform1i(glGetUniformLocation(prog, "pushOn"), light.push ? 1 : 0);
			glUniform1i(glGetUniformLocation(prog, "actorCount"), light.push ? f.actorCount : 0);
			if (light.push && f.actorCount > 0) {
				glUniform3fv(glGetUniformLocation(prog, "actors"), java.util.Arrays.copyOf(f.actors, f.actorCount * 3));
			}
			glUniform1i(glGetUniformLocation(prog, "hdTextures"), 3);
			glUniform1i(glGetUniformLocation(prog, "hdNormals"), 4);
			glUniform1i(glGetUniformLocation(prog, "normalMapping"), hdTex && light.normalMapping ? 1 : 0);
			glActiveTexture(GL_TEXTURE3);
			glBindTexture(GL_TEXTURE_2D_ARRAY, hdTex ? this.hdTextures : 0);
			glActiveTexture(GL_TEXTURE4);
			glBindTexture(GL_TEXTURE_2D_ARRAY, hdTex ? this.hdNormals : 0);
			glActiveTexture(GL_TEXTURE0);
			if (f.underground) {
				glUniform3f(glGetUniformLocation(prog, "fogColour"), 0f, 0f, 0f);
			} else if (day != null) {
				glUniform3f(glGetUniformLocation(prog, "fogColour"), day.horizon[0], day.horizon[1], day.horizon[2]);
			} else if (where != null && !light.overrideSky) {
				glUniform3f(glGetUniformLocation(prog, "fogColour"), where[4], where[5], where[6]);
			} else {
				glUniform3f(glGetUniformLocation(prog, "fogColour"), light.sky[0], light.sky[1], light.sky[2]);
			}
			glUniform1f(glGetUniformLocation(prog, "bakedShadowStrength"), light.bakedShadows && !sunShadows ? 1f : 0f);
			glUniform1i(glGetUniformLocation(prog, "shadows"), sunShadows ? 1 : 0);
			glUniformMatrix4fv(glGetUniformLocation(prog, "lightMatrix"), false, this.lightMatrix);
			glUniform1i(glGetUniformLocation(prog, "shadowMap"), 2);
			int lights = light.pointStrength > 0f ? f.lightCount : 0;
			glUniform1i(glGetUniformLocation(prog, "lightCount"), lights);
			glUniform1f(glGetUniformLocation(prog, "pointStrength"), light.pointStrength * (f.underground ? UNDERGROUND_LIGHTS : 1f));
			glUniform1f(glGetUniformLocation(prog, "time"), (System.nanoTime() / 1000000L % 1000000L) / 1000f);
			if (lights > 0) {
				for (int i = 0; i < lights; i++) {
					int o = i * LIGHT;
					this.lightPos[i * 4] = f.lights[o];
					this.lightPos[i * 4 + 1] = f.lights[o + 1];
					this.lightPos[i * 4 + 2] = f.lights[o + 2];
					this.lightPos[i * 4 + 3] = f.lights[o + 3];
					this.lightColour[i * 4] = f.lights[o + 4];
					this.lightColour[i * 4 + 1] = f.lights[o + 5];
					this.lightColour[i * 4 + 2] = f.lights[o + 6];
					this.lightColour[i * 4 + 3] = f.lights[o + 7];
				}
				glUniform4fv(glGetUniformLocation(prog, "lightPos"), this.lightPos);
				glUniform4fv(glGetUniformLocation(prog, "lightColour"), this.lightColour);
			}
			glActiveTexture(GL_TEXTURE2);
			glBindTexture(GL_TEXTURE_2D, sunShadows ? this.shadowTex : 0);
			glActiveTexture(GL_TEXTURE0);
		}

		// The kept chunks: ground without culling and with near tiles dropped, then models culled as
		// Model.method382 culls them (counter-clockwise is the face it draws, with this projection).
		glFrontFace(GL_CCW);
		glCullFace(GL_BACK);
		// WIREFRAME (HD's): every triangle's edges, nothing filled
		boolean wire = this.drewHd && light.wireframe;
		if (wire) {
			glPolygonMode(GL_FRONT_AND_BACK, GL_LINE);
		}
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

		// This frame's moving things: already on the card when the shadow pass sent them this frame.
		Target m = f.moving;
		if (m.solid.n > 0) {
			glBindBuffer(GL_ARRAY_BUFFER, this.frameVbo);
			if (this.movingSent != f) {
				glBufferData(GL_ARRAY_BUFFER, this.buffer(m.solid.v, m.solid.n), GL_STREAM_DRAW);
			}
			attributes();
			glDrawArrays(GL_TRIANGLES, 0, m.solid.vertices());
		}

		// See-through faces last, farthest first, blended, without writing depth. The chunks' own are
		// already on the card (a chunk at a time, nearest chunks last); only this frame's moving things
		// are sorted and sent now, and each is drawn among the chunks by how far away it is.
		int movingTris = 0;
		float[] movingDepth = null;
		if (m.alpha.n > 0) {
			glBindBuffer(GL_ARRAY_BUFFER, this.alphaVbo);
			glBufferData(GL_ARRAY_BUFFER, this.backToFront(f, m.alpha.v, m.alpha.n, this.movingSortedDepth), GL_STREAM_DRAW);
			movingTris = m.alpha.n / (FLOATS * 3);
			movingDepth = this.movingSortedDepth = this.lastSortedDepth;
		}
		if (this.alphaChunks.length < f.near.length) {
			this.alphaChunks = new int[f.near.length];
			this.alphaChunkDepth = new float[f.near.length];
		}
		int[] chunks = this.alphaChunks;
		int nChunks = 0;
		float[] chunkDepth = this.alphaChunkDepth;
		float ps = Model.sinTable[f.pitch] / 65536f, pc = Model.cosTable[f.pitch] / 65536f;
		float ys = Model.sinTable[f.yaw] / 65536f, yc = Model.cosTable[f.yaw] / 65536f;
		int resorts = 0;
		for (int i = 0; i < f.near.length; i++) {
			int k = (this.resortFrom + i) % f.near.length;
			if (!f.near[k] || f.built[k] == null) {
				continue;
			}
			if (this.alphaTarget[k] != f.built[k]) {
				this.uploadAlpha(k, f.built[k], f);
			} else if (this.alphaVertices[k] > 0 && resorts < MAX_RESORTS
				&& alphaStale(this.alphaSortX[k], this.alphaSortZ[k], this.alphaSortYaw[k], this.alphaSortPitch[k], f.camX, f.camZ, f.yaw, f.pitch)) {
				this.uploadAlpha(k, f.built[k], f);
				resorts++;
			}
			if (this.alphaVertices[k] > 0) {
				float[] c = this.alphaCentre[k];
				chunkDepth[k] = depth(ps, pc, ys, yc, c[0] - f.camX, c[1] - f.camY, c[2] - f.camZ);
				chunks[nChunks++] = k;
			}
		}
		this.resortFrom = (this.resortFrom + MAX_RESORTS) % f.near.length;
		if (nChunks > 0 || movingTris > 0) {
			glEnable(GL_BLEND);
			glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
			glDepthMask(false);
			int[] order = farToNear(chunks, nChunks, chunkDepth);
			int[] movingBefore = movingBefore(movingDepth, movingTris, order, chunkDepth);
			int drawn = 0;
			for (int i = 0; i <= order.length; i++) {
				int upTo = i < order.length ? movingBefore[i] : movingTris;
				if (upTo > drawn) {
					glBindBuffer(GL_ARRAY_BUFFER, this.alphaVbo);
					attributes();
					glDrawArrays(GL_TRIANGLES, drawn * 3, (upTo - drawn) * 3);
					drawn = upTo;
				}
				if (i < order.length) {
					int k = order[i];
					glBindBuffer(GL_ARRAY_BUFFER, this.chunkAlphaVbo[k]);
					attributes();
					glDrawArrays(GL_TRIANGLES, 0, this.alphaVertices[k]);
				}
			}
			glDepthMask(true);
			glDisable(GL_BLEND);
		}
		if (wire) {
			glPolygonMode(GL_FRONT_AND_BACK, GL_FILL);
		}
		glDisable(GL_CULL_FACE);
		glDisable(GL_DEPTH_TEST);
		glDisable(GL_SCISSOR_TEST);
		this.lastDrawMs = (System.nanoTime() - t0) / 1000000;
	}

	/**
	 * THE SUN'S VIEW (DeathPlateau-Bugs#146): everything solid within the draw distance, from the sun,
	 * square-on, into the shadow map - the ground, the kept chunks and this frame's moving things.
	 * See-through faces cast nothing. Leaves the default framebuffer bound, as it found it.
	 */
	static final float[] ONES = { 1f, 1f, 1f };
	static final java.util.TimeZone ZONE = java.util.TimeZone.getDefault();

	/** The sky behind the world (FRAGMENT_SKY), over the cleared viewport, before the scene. */
	private void drawSky(Frame f, DaySky day) {
		int p = this.skyProgram;
		glDisable(GL_DEPTH_TEST);
		glDepthMask(false);
		glUseProgram(p);
		glUniform4f(glGetUniformLocation(p, "rot"), Model.sinTable[f.pitch] / 65536f, Model.cosTable[f.pitch] / 65536f,
			Model.sinTable[f.yaw] / 65536f, Model.cosTable[f.yaw] / 65536f);
		glUniform3f(glGetUniformLocation(p, "view"), f.vpW, f.vpH, f.zoom);
		glUniform2f(glGetUniformLocation(p, "centre"), f.centreX, f.centreY);
		glUniform3f(glGetUniformLocation(p, "horizon"), day.horizon[0], day.horizon[1], day.horizon[2]);
		glUniform3f(glGetUniformLocation(p, "zenith"), day.zenith[0], day.zenith[1], day.zenith[2]);
		glUniform3f(glGetUniformLocation(p, "sunDir"), day.sun[0], day.sun[1], day.sun[2]);
		glUniform3f(glGetUniformLocation(p, "moonDir"), day.moon[0], day.moon[1], day.moon[2]);
		glUniform3f(glGetUniformLocation(p, "sunColour"), Math.min(1f, day.lightMul[0] + 0.2f), Math.min(1f, day.lightMul[1] + 0.15f),
			Math.min(1f, day.lightMul[2] + 0.1f));
		glUniform1f(glGetUniformLocation(p, "sunShows"), day.sunShows);
		glUniform1f(glGetUniformLocation(p, "moonShows"), day.moonShows);
		glUniform1f(glGetUniformLocation(p, "stars"), day.stars);
		glUniform1f(glGetUniformLocation(p, "time"), (System.nanoTime() / 1000000L % 1000000L) / 1000f);
		glBindVertexArray(this.vao);
		glDrawArrays(GL_TRIANGLES, 0, 3);
		glDepthMask(true);
	}

	private void shadowPass(Frame f, HdLight light, float[] lightDir) {
		int size = light.shadowSize;
		if (this.shadowMade != size) {
			if (this.shadowFbo == 0) {
				this.shadowFbo = glGenFramebuffers();
				this.shadowTex = glGenTextures();
			}
			glBindTexture(GL_TEXTURE_2D, this.shadowTex);
			glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, size, size, 0, GL_DEPTH_COMPONENT, GL_FLOAT, (java.nio.ByteBuffer) null);
			glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
			glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
			glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
			glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
			glBindFramebuffer(GL_FRAMEBUFFER, this.shadowFbo);
			glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, this.shadowTex, 0);
			glDrawBuffer(GL_NONE);
			glReadBuffer(GL_NONE);
			this.shadowMade = size;
		}
		// the shadow map covers the game's draw distance, not the far scene's too: spread over that
		// much more it would be coarse everywhere (past it the sun just lights). f.reach is NOT that
		// with extended map loading on - it has the far margin in it - so this is shadowReach of the
		// game's own (DeathPlateau-Bugs#164: turning extended loading up made every shadow blockier).
		int sunReach = shadowReach(f.gameReach);
		lightMatrix(this.lightMatrix, lightDir, f.camX, f.camY, f.camZ, sunReach);
		glBindFramebuffer(GL_FRAMEBUFFER, this.shadowFbo);
		glViewport(0, 0, size, size);
		glDisable(GL_SCISSOR_TEST);
		glClear(GL_DEPTH_BUFFER_BIT);
		glEnable(GL_DEPTH_TEST);
		glDepthFunc(GL_LESS);
		glDisable(GL_CULL_FACE);
		glUseProgram(this.shadowProgram);
		glUniformMatrix4fv(glGetUniformLocation(this.shadowProgram, "lightMatrix"), false, this.lightMatrix);
		// EVERY LEVEL: a roof the game takes off while you are indoors still keeps the sun off you,
		// as 117HD has it - the shadow pass is not culled by the top level, only by the draw distance.
		// and only what lands in it: the far scene past it is not drawn into the shadow map at all
		glUniform4i(glGetUniformLocation(this.shadowProgram, "reach"), f.camX >> 7, f.camZ >> 7, sunReach, 3);
		glUniform1i(glGetUniformLocation(this.shadowProgram, "texels"), 1);
		glActiveTexture(GL_TEXTURE1);
		glBindTexture(GL_TEXTURE_2D_ARRAY, this.texels);
		glActiveTexture(GL_TEXTURE0);
		glBindVertexArray(this.vao);
		for (int k = 0; k < f.near.length; k++) {
			if (!f.shadowNear[k] || f.built[k] == null) {
				continue;
			}
			if (this.uploadedTarget[k] != f.built[k] || this.uploadedVersion[k] != f.version[k]) {
				this.uploadChunk(k, f.built[k], f.version[k]);
			}
			// TERRAIN SHADOWS off: the ground (first in each chunk's buffer) casts none
			int first = light.terrainShadows ? 0 : this.groundVertices[k];
			int n = this.groundVertices[k] + this.solidVertices[k] - first;
			if (n == 0) {
				continue;
			}
			glBindBuffer(GL_ARRAY_BUFFER, this.vbo[k]);
			attributes();
			glDrawArrays(GL_TRIANGLES, first, n);
		}
		Target m = f.moving;
		if (m.solid.n > 0) {
			glBindBuffer(GL_ARRAY_BUFFER, this.frameVbo);
			glBufferData(GL_ARRAY_BUFFER, this.buffer(m.solid.v, m.solid.n), GL_STREAM_DRAW);
			this.movingSent = f;                            // the scene pass draws from it as it is
			attributes();
			glDrawArrays(GL_TRIANGLES, 0, m.solid.vertices());
		}
		glBindFramebuffer(GL_FRAMEBUFFER, 0);
	}

	/**
	 * How far the sun's shadow map reaches from the camera, in tiles: the game's own draw distance,
	 * never what extended map loading adds, and never past World3D.MAX_DISTANCE (DeathPlateau-Bugs#164).
	 */
	static int shadowReach(int gameReach) {
		return Math.min(gameReach, jagex2.dash3d.World3D.MAX_DISTANCE);
	}

	/** Whether the CHUNK-square chunk at tile x0, z0 overlaps the square `reach` tiles round the camera's tile. */
	static boolean shadowChunk(int x0, int z0, int camTileX, int camTileZ, int reach) {
		return x0 < camTileX + reach && x0 + CHUNK > camTileX - reach && z0 < camTileZ + reach && z0 + CHUNK > camTileZ - reach;
	}

	/**
	 * The sun's view as a matrix, column by column: square-on along the sunlight, centred on the
	 * camera's spot on the map, wide enough for the draw distance's corners, deep enough for any
	 * height. Static, so the offline test can ask what it does.
	 */
	static void lightMatrix(float[] out, float[] sunDir, int camX, int camY, int camZ, int reach) {
		float fx = -sunDir[0], fy = -sunDir[1], fz = -sunDir[2];          // the way the light travels
		float fl = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
		fx /= fl;
		fy /= fl;
		fz /= fl;
		float ux = 0f, uy = -1f, uz = 0f;                                 // up, in the game's axes
		if (Math.abs(fy) > 0.99f) {
			ux = 0f;
			uy = 0f;
			uz = 1f;
		}
		float rx = fy * uz - fz * uy, ry = fz * ux - fx * uz, rz = fx * uy - fy * ux;
		float rl = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
		rx /= rl;
		ry /= rl;
		rz /= rl;
		float vx = ry * fz - rz * fy, vy = rz * fx - rx * fz, vz = rx * fy - ry * fx;
		float half = (reach + 2) * 128f * 1.42f;
		float deep = half * 2f + 4096f;
		float cx = camX, cy = camY, cz = camZ;
		float[][] rows = {
			{ rx / half, ry / half, rz / half, -(rx * cx + ry * cy + rz * cz) / half },
			{ vx / half, vy / half, vz / half, -(vx * cx + vy * cy + vz * cz) / half },
			{ fx / deep, fy / deep, fz / deep, -(fx * cx + fy * cy + fz * cz) / deep },
			{ 0f, 0f, 0f, 1f } };
		for (int c = 0; c < 4; c++) {
			for (int r = 0; r < 4; r++) {
				out[c * 4 + r] = rows[r][c];
			}
		}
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
		// The one upload buffer, grown as needed, not a new one per chunk: direct memory is freed only
		// when the collector gets round to it, and a 32-bit Java has little of it to spare.
		if (this.upload == null || this.upload.capacity() < n) {
			this.upload = BufferUtils.createFloatBuffer(Math.max(n, 1024) * 2);
		}
		FloatBuffer fb = this.upload;
		fb.clear();
		fb.put(t.ground.v, 0, t.ground.n).put(t.solid.v, 0, t.solid.n).flip();
		glBindBuffer(GL_ARRAY_BUFFER, this.vbo[k]);
		glBufferData(GL_ARRAY_BUFFER, fb, GL_STATIC_DRAW);
		// On the card now, and never read here again: a Target is uploaded once per GpuScene (a new
		// one for each rebuild, by version), and a context made again rebuilds them all (init).
		t.ground.release();
		t.solid.release();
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
		// colour, opacity, texture, nudge: floats 3 to 6. (The nudge was read from float 6 when it
		// sat at float 8, so the layer nudges never applied; it is float 6 now.)
		glVertexAttribPointer(1, 4, GL_FLOAT, false, stride, 12L);
		glEnableVertexAttribArray(1);
		glVertexAttribPointer(3, 3, GL_FLOAT, false, stride, 28L);  // tile x, tile z, level
		glEnableVertexAttribArray(3);
		glVertexAttribPointer(2, 3, GL_FLOAT, false, stride, 40L);  // P
		glEnableVertexAttribArray(2);
		glVertexAttribPointer(4, 3, GL_FLOAT, false, stride, 52L);  // M
		glEnableVertexAttribArray(4);
		glVertexAttribPointer(5, 3, GL_FLOAT, false, stride, 64L);  // N
		glEnableVertexAttribArray(5);
		glVertexAttribPointer(6, 3, GL_FLOAT, false, stride, 76L);  // HD: normal
		glEnableVertexAttribArray(6);
		glVertexAttribPointer(7, 2, GL_FLOAT, false, stride, 88L);  // HD: unlit colour, baked shadow
		glEnableVertexAttribArray(7);
	}

	/** The most chunks whose see-through faces are sorted again in one frame. */
	static final int MAX_RESORTS = 2;
	/** How far the camera may turn (of 2048 to a circle) or move (units; 128 to a tile) before a chunk's order is stale. */
	static final int RESORT_TURN = 96;
	static final int RESORT_MOVE = 384;

	/**
	 * WHETHER A CHUNK'S SEE-THROUGH FACES ARE OUT OF ORDER for the camera now. They were sorted for
	 * the camera that drew the chunk first; the depth they were sorted by turns with the camera's yaw and
	 * pitch and shifts as it moves, so a long turn or a long walk makes the order wrong. Small ones do not:
	 * a few degrees changes which of two faces is nearer only for faces already close together.
	 */
	static boolean alphaStale(int sortX, int sortZ, int sortYaw, int sortPitch, int camX, int camZ, int yaw, int pitch) {
		int dyaw = Math.abs(((yaw - sortYaw + 1024) & 2047) - 1024);
		int dpitch = Math.abs(pitch - sortPitch);
		return dyaw > RESORT_TURN || dpitch > RESORT_TURN || Math.abs(camX - sortX) + Math.abs(camZ - sortZ) > RESORT_MOVE;
	}

	/** How far from the camera something is along the view, as Model.method382 reads it: bigger is farther. */
	static float depth(float ps, float pc, float ys, float yc, float dx, float dy, float dz) {
		return ps * dy + pc * (yc * dz - ys * dx);
	}

	/** The chunks, farthest first. `chunks` holds the slots; `depth` is indexed by slot. */
	static int[] farToNear(int[] chunks, int n, final float[] depth) {
		long[] keys = new long[n];
		for (int i = 0; i < n; i++) {
			keys[i] = farFirst(depth[chunks[i]], i);
		}
		Arrays.sort(keys);
		int[] out = new int[n];
		for (int i = 0; i < n; i++) {
			out[i] = chunks[(int) keys[i]];
		}
		return out;
	}

	/**
	 * A sort key that puts the larger depth first and, between equal depths, the lower index first:
	 * what a stable sort by Float.compare(depth[b], depth[a]) gives, NaN and -0.0 included, as one long
	 * that Arrays.sort(long[]) orders with no boxing and no comparator. The index is the low 32 bits.
	 */
	static long farFirst(float depth, int index) {
		int bits = Float.floatToIntBits(depth);
		int ascending = bits ^ (bits >> 31 & 0x7FFFFFFF);  // signed-int order is Float.compare's
		return (long) ~ascending << 32 | index & 0xFFFFFFFFL;
	}

	/**
	 * WHERE THE FRAME'S OWN SEE-THROUGH TRIANGLES FALL AMONG THE CHUNKS. `movingDepth` is their depths
	 * in the order they were sorted (farthest first); `order` the chunks farthest first. The answer, for
	 * chunk i, is how many of the moving triangles are at least as far as that chunk and so are drawn
	 * before it; the rest come after the last one. Never goes down.
	 */
	static int[] movingBefore(float[] movingDepth, int movingTris, int[] order, float[] chunkDepth) {
		int[] out = new int[order.length];
		int at = 0;
		for (int i = 0; i < order.length; i++) {
			while (at < movingTris && movingDepth[at] >= chunkDepth[order[i]]) {
				at++;
			}
			out[i] = at;
		}
		return out;
	}

	/**
	 * A chunk's see-through faces up to the card, sorted farthest first for this frame's camera - once when
	 * the chunk is built, and again when alphaStale says the order has gone. The floats stay in the
	 * Target: a sort again needs them, and they were never let go.
	 */
	private void uploadAlpha(int k, Target t, Frame f) {
		this.alphaTarget[k] = t;
		int n = t.alpha.n;
		this.alphaVertices[k] = n / FLOATS;
		if (n == 0) {
			return;
		}
		if (this.alphaCentre[k] == null || this.alphaTargetCentre[k] != t) {
			float sx = 0, sy = 0, sz = 0;
			int per = FLOATS * 3, tris = n / per;
			for (int i = 0; i < tris; i++) {
				sx += t.alpha.v[i * per];
				sy += t.alpha.v[i * per + 1];
				sz += t.alpha.v[i * per + 2];
			}
			this.alphaCentre[k] = new float[] { sx / tris, sy / tris, sz / tris };
			this.alphaTargetCentre[k] = t;
		}
		if (this.chunkAlphaVbo[k] == 0) {
			this.chunkAlphaVbo[k] = glGenBuffers();
		}
		glBindBuffer(GL_ARRAY_BUFFER, this.chunkAlphaVbo[k]);
		glBufferData(GL_ARRAY_BUFFER, this.backToFront(f, t.alpha.v, n, null), GL_DYNAMIC_DRAW);
		this.alphaSortX[k] = f.camX;
		this.alphaSortZ[k] = f.camZ;
		this.alphaSortYaw[k] = f.yaw;
		this.alphaSortPitch[k] = f.pitch;
	}

	/**
	 * See-through triangles, farthest first by the depth of their middle - Model.method382's order. When
	 * `sortedDepth` is given, their depths in that order go into it (grown as needed) and it is returned
	 * in lastSortedDepth.
	 *
	 * NO BOXING. This sorted an Integer per triangle with a comparator: at the TzHaar city, turning the
	 * camera re-sorts two chunks of the vents' steam a frame, and that sort was nearly half the render
	 * thread's time and most of the half a megabyte it threw away each frame. A long per triangle -
	 * depth and index in one (farFirst) - sorts in the same order with Arrays.sort(long[]), into
	 * arrays kept from frame to frame.
	 */
	private FloatBuffer backToFront(Frame f, float[] all, int n, float[] sortedDepth) {
		final int per = FLOATS * 3;
		int tris = n / per;
		if (this.sortKeys.length < tris) {
			this.sortKeys = new long[Math.max(tris, this.sortKeys.length * 2)];
		}
		long[] keys = this.sortKeys;
		float ps = Model.sinTable[f.pitch] / 65536f, pc = Model.cosTable[f.pitch] / 65536f;
		float ys = Model.sinTable[f.yaw] / 65536f, yc = Model.cosTable[f.yaw] / 65536f;
		for (int t = 0; t < tris; t++) {
			float dx = 0, dy = 0, dz = 0;
			for (int v = 0; v < 3; v++) {
				dx += all[t * per + v * FLOATS] - f.camX;
				dy += all[t * per + v * FLOATS + 1] - f.camY;
				dz += all[t * per + v * FLOATS + 2] - f.camZ;
			}
			keys[t] = farFirst(ps * dy + pc * (yc * dz - ys * dx), t);
		}
		Arrays.sort(keys, 0, tris);
		if (sortedDepth != null) {
			if (sortedDepth.length < tris) {
				sortedDepth = new float[Math.max(tris, sortedDepth.length * 2)];
			}
			for (int t = 0; t < tris; t++) {
				int ascending = ~(int) (keys[t] >> 32);
				sortedDepth[t] = Float.intBitsToFloat(ascending ^ (ascending >> 31 & 0x7FFFFFFF));
			}
			this.lastSortedDepth = sortedDepth;
		}
		FloatBuffer out = n <= (this.upload == null ? 0 : this.upload.capacity()) ? this.upload : BufferUtils.createFloatBuffer(n * 2);
		this.upload = out;
		out.clear();
		for (int t = 0; t < tris; t++) {
			out.put(all, (int) keys[t] * per, per);
		}
		out.flip();
		return out;
	}

	/** The frame whose moving solids frameVbo holds, sent by this draw's shadow pass; null when none. Render thread. */
	private Frame movingSent;

	/** draw()'s chunks with see-through faces, and their depths: kept between frames. Render thread. */
	private int[] alphaChunks = new int[0];
	private float[] alphaChunkDepth = new float[0];

	/** backToFront's keys, kept between frames. Render thread. */
	private long[] sortKeys = new long[0];
	/** The frame's moving see-through triangles' depths, farthest first. Render thread. */
	private float[] movingSortedDepth = new float[0];
}
