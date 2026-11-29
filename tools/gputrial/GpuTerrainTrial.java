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
 * colour is interpolated as Pix3D.gouraudTriangle does it - the packed HSL value, linearly in
 * SCREEN space (noperspective) - and looked up in Pix3D.colourTable, uploaded as a texture. So
 * where the two pictures differ, it is the rasteriser, not a second idea of what the ground is.
 *
 * KNOWN GAPS, which the report counts against the full job:
 *   - textures (water, paths) are drawn with their average colour, as the client's own low
 *     detail mode does; the software picture is taken in that mode too so the comparison is fair
 *   - the software renderer drops a whole tile when any corner is nearer than 50 units; the GPU
 *     clips the triangle at the near plane instead, so the bottom edge can differ by a sliver
 *   - painter's order versus a depth buffer: equal except where the software sort is wrong
 *
 * Usage: GpuTerrainTrial <packDir> <outDir> <squareX,squareZ> [yaw] [pitch] [height]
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
import jagex2.dash3d.Ground;
import jagex2.dash3d.Model;
import jagex2.dash3d.QuickGround;
import jagex2.dash3d.Square;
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

		long t0 = System.nanoTime();
		WorldMapRender.loadConfig(pack);
		WorldMapRender.loadIndex(pack);
		WorldMapRender.maps = new FileStream(5, 600000,
			new RandomAccessFile(new File(pack, "main_file_cache.dat"), "r"),
			new RandomAccessFile(new File(pack, "main_file_cache.idx4"), "r"));
		World3D scene = build(WorldMapRender.gather(sx, sz, 0), sx, sz);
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
		World3D.lowMem = true;
		long ts = System.nanoTime();
		scene.draw(camX, 3, camY, camZ, yaw, pitch);
		long softNs = System.nanoTime() - ts;
		ImageIO.write(image(soft), "png", new File(out, "software.png"));

		int[] textured = new int[W * H];
		Pix2D.bind(W, H, textured);
		World3D.lowMem = false;
		scene.draw(camX, 3, camY, camZ, yaw, pitch);
		ImageIO.write(image(textured), "png", new File(out, "software-textured.png"));
		World3D.lowMem = true;

		// ---------------------------------------------------------------- the same ground, on a GPU
		Mesh mesh = mesh(scene, camX, camZ);
		System.out.printf("terrain mesh: %d triangles from %d flat and %d shaped tiles%n",
			mesh.count / 3, mesh.flat, mesh.shaped);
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
	static World3D build(byte[][][] land, int sx, int sz) {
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
		World.field104 = 10;
		World.field126 = 20;
		world.method15(collision, scene);
		return scene;
	}

	static final class Mesh {
		FloatBuffer data = BufferUtils.createFloatBuffer(1 << 22);
		int count;
		int flat;
		int shaped;

		void vertex(int x, int y, int z, int hsl) {
			this.data.put(x).put(y).put(z).put(hsl);
			this.count++;
		}
	}

	/**
	 * Every tile the software renderer could draw from here (the same 25-tile reach), as
	 * triangles of x, y, z, hsl. The colours are World3D's low detail ones for a textured tile.
	 */
	static Mesh mesh(World3D scene, int camX, int camZ) {
		Mesh m = new Mesh();
		int cx = camX / 128, cz = camZ / 128, reach = World3D.MIN_DISTANCE;
		for (int level = 0; level < 4; level++) {
			Square[][] squares = scene.field1018[level];
			for (int x = Math.max(0, cx - reach); x < Math.min(SCENE, cx + reach); x++) {
				for (int z = Math.max(0, cz - reach); z < Math.min(SCENE, cz + reach); z++) {
					Square s = squares[x][z];
					if (s == null) {
						continue;
					}
					if (s.field1384 != null) {
						flat(scene, m, s.field1384, level, x, z);
					}
					if (s.field1385 != null) {
						shaped(scene, m, s.field1385);
					}
				}
			}
		}
		m.data.flip();
		return m;
	}

	/** World3D.method315's two triangles: NE, NW, SE then SW, SE, NW. */
	static void flat(World3D scene, Mesh m, QuickGround g, int level, int x, int z) {
		int[][] h = scene.field1017[level];
		int x0 = x << 7, z0 = z << 7, x1 = x0 + 128, z1 = z0 + 128;
		int sw = g.field58, se = g.field59, ne = g.field60, nw = g.field61;
		if (g.field62 != -1) {
			int avg = World3D.field1062[g.field62];
			sw = scene.method317(sw, avg);
			se = scene.method317(se, avg);
			ne = scene.method317(ne, avg);
			nw = scene.method317(nw, avg);
		} else if (ne == 12345678 && sw == 12345678) {
			return;
		}
		m.flat++;
		if (g.field62 != -1 || g.field60 != 12345678) {
			m.vertex(x1, h[x + 1][z + 1], z1, ne);
			m.vertex(x0, h[x][z + 1], z1, nw);
			m.vertex(x1, h[x + 1][z], z0, se);
		}
		if (g.field62 != -1 || g.field58 != 12345678) {
			m.vertex(x0, h[x][z], z0, sw);
			m.vertex(x1, h[x + 1][z], z0, se);
			m.vertex(x0, h[x][z + 1], z1, nw);
		}
	}

	/** World3D.method316's triangles, from the Ground's own world-space vertices. */
	static void shaped(World3D scene, Mesh m, Ground g) {
		m.shaped++;
		for (int t = 0; t < g.field908.length; t++) {
			int a = g.field905[t], b = g.field906[t], c = g.field907[t];
			if (g.field911 != null && g.field911[t] != -1) {
				int avg = World3D.field1062[g.field911[t]];
				a = scene.method317(a, avg);
				b = scene.method317(b, avg);
				c = scene.method317(c, avg);
			} else if (a == 12345678) {
				continue;
			}
			int i = g.field908[t], j = g.field909[t], k = g.field910[t];
			m.vertex(g.field902[i], g.field903[i], g.field904[i], a);
			m.vertex(g.field902[j], g.field903[j], g.field904[j], b);
			m.vertex(g.field902[k], g.field903[k], g.field904[k], c);
		}
	}

	static final String VERTEX = "#version 330 core\n"
		+ "layout(location = 0) in vec4 pos;\n"            // x, y, z, hsl
		+ "uniform ivec3 cam;\n"
		+ "uniform vec4 rot;\n"                            // pitch sin, pitch cos, yaw sin, yaw cos
		+ "uniform vec3 view;\n"                           // width, height, zoom
		+ "noperspective out float hsl;\n"
		+ "void main() {\n"
		+ "  vec3 d = pos.xyz - vec3(cam);\n"
		// World3D.method315/316: yaw about y, then pitch about x
		+ "  float x1 = rot.w * d.x + rot.z * d.z;\n"
		+ "  float z1 = rot.w * d.z - rot.z * d.x;\n"
		+ "  float y1 = rot.y * d.y - rot.x * z1;\n"
		+ "  float depth = rot.x * d.y + rot.y * z1;\n"
		+ "  float sx = x1 * view.z / depth + view.x * 0.5;\n"
		+ "  float sy = y1 * view.z / depth + view.y * 0.5;\n"
		+ "  float nx = sx / view.x * 2.0 - 1.0;\n"
		+ "  float ny = 1.0 - sy / view.y * 2.0;\n"
		+ "  float nz = (depth - 50.0) / (6000.0 - 50.0) * 2.0 - 1.0;\n"
		+ "  gl_Position = vec4(nx * depth, ny * depth, nz * depth, depth);\n"
		+ "  hsl = pos.w;\n"
		+ "}\n";

	static final String FRAGMENT = "#version 330 core\n"
		+ "noperspective in float hsl;\n"
		+ "uniform sampler2D palette;\n"                   // Pix3D.colourTable, 256 x 256
		+ "out vec4 colour;\n"
		+ "void main() {\n"
		+ "  int i = clamp(int(hsl), 0, 65535);\n"
		+ "  colour = texelFetch(palette, ivec2(i & 255, i >> 8), 0);\n"
		+ "}\n";

	/** Draws the mesh into an offscreen framebuffer and reads it back. Returns upload and frame time. */
	static long[] gl(Mesh mesh, int camX, int camY, int camZ, int yaw, int pitch, int[] into) {
		if (!glfwInit()) {
			throw new IllegalStateException("glfwInit failed - no display? run under xvfb-run");
		}
		glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
		glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
		glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
		glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
		long window = glfwCreateWindow(W, H, "gpu trial", 0, 0);
		if (window == 0) {
			throw new IllegalStateException("no OpenGL 3.3 core context");
		}
		glfwMakeContextCurrent(window);
		GL.createCapabilities();
		System.setProperty("trial.renderer", glGetString(GL_RENDERER) + ", " + glGetString(GL_VERSION));
		System.out.println("OpenGL: " + System.getProperty("trial.renderer"));

		long t0 = System.nanoTime();
		int fbo = glGenFramebuffers();
		glBindFramebuffer(GL_FRAMEBUFFER, fbo);
		int colourRb = glGenRenderbuffers();
		glBindRenderbuffer(GL_RENDERBUFFER, colourRb);
		glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, W, H);
		glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, colourRb);
		int depthRb = glGenRenderbuffers();
		glBindRenderbuffer(GL_RENDERBUFFER, depthRb);
		glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT24, W, H);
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

		int program = glCreateProgram();
		glAttachShader(program, shader(GL_VERTEX_SHADER, VERTEX));
		glAttachShader(program, shader(GL_FRAGMENT_SHADER, FRAGMENT));
		glLinkProgram(program);
		if (glGetProgrami(program, GL_LINK_STATUS) == 0) {
			throw new IllegalStateException(glGetProgramInfoLog(program));
		}
		glUseProgram(program);
		glUniform3i(glGetUniformLocation(program, "cam"), camX, camY, camZ);
		glUniform4f(glGetUniformLocation(program, "rot"), Model.sinTable[pitch] / 65536f,
			Model.cosTable[pitch] / 65536f, Model.sinTable[yaw] / 65536f, Model.cosTable[yaw] / 65536f);
		glUniform3f(glGetUniformLocation(program, "view"), W, H, Pix3D.zoom);
		glUniform1i(glGetUniformLocation(program, "palette"), 0);

		int vao = glGenVertexArrays();
		glBindVertexArray(vao);
		int vbo = glGenBuffers();
		glBindBuffer(GL_ARRAY_BUFFER, vbo);
		glBufferData(GL_ARRAY_BUFFER, mesh.data, GL_STATIC_DRAW);
		glVertexAttribPointer(0, 4, GL_FLOAT, false, 16, 0L);
		glEnableVertexAttribArray(0);
		glFinish();
		long upload = System.nanoTime() - t0;

		glViewport(0, 0, W, H);
		glEnable(GL_DEPTH_TEST);
		glDisable(GL_CULL_FACE);
		long frame = Long.MAX_VALUE;
		for (int run = 0; run < 20; run++) {                // the best of 20: the first pays for compiling
			long t1 = System.nanoTime();
			glClearColor(0, 0, 0, 0);
			glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
			glDrawArrays(GL_TRIANGLES, 0, mesh.count);
			glFinish();
			frame = Math.min(frame, System.nanoTime() - t1);
		}

		ByteBuffer pixels = BufferUtils.createByteBuffer(W * H * 4);
		glReadPixels(0, 0, W, H, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
		for (int y = 0; y < H; y++) {
			for (int x = 0; x < W; x++) {
				int at = ((H - 1 - y) * W + x) * 4;            // GL's rows run bottom to top
				int a = pixels.get(at + 3) & 255;
				into[y * W + x] = a == 0 ? 0
					: (pixels.get(at) & 255) << 16 | (pixels.get(at + 1) & 255) << 8 | pixels.get(at + 2) & 255;
			}
		}
		glfwDestroyWindow(window);
		glfwTerminate();
		return new long[] { upload, frame };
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
