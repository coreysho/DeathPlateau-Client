// GPU RENDERER TRIAL, IN THE LIVE CLIENT (DeathPlateau-Bugs#130, step 2): the real client, logged in
// to a local engine, with its 3D scene drawn by OpenGL every frame and the interface drawn on top.
//
// WHERE IT HOOKS. Client.drawScene draws the scene with World3D.draw, runs the plugin overlays on
// LAYER_SCENE, and then calls draw2DEntityElements for names, hitsplats and head icons, after which
// the interface goes on. That call is the seam a GPU plugin would use, and it is public, so this
// subclass overrides it: the software scene is already in the viewport buffer, so it is copied out
// for comparison, the same scene is drawn by GpuTerrainTrial.Gpu from the client's own World3D and
// camera, and the GPU picture is written over the viewport before super.draw2DEntityElements()
// draws everything that sits on top. Nothing in the client is changed.
//
// WHAT THIS ADDS OVER THE OFFLINE TRIAL. Players, NPCs and animated locs. They live in the same
// Square sprite lists as scenery, and each one's ModelSource.method239 hands over the model as
// posed for the current animation frame, so the mesh is rebuilt every frame - the naive way, and
// the report says what it costs.
//
// Built on CourseCam, which starts the client without a window, logs it in and keeps every frame.
// Driven by tools/gputrial/run_gputrial_live.py.
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.net.InetAddress;

import javax.imageio.ImageIO;

import jagex2.client.Client;
import jagex2.client.GpuTerrainTrial;
import jagex2.dash3d.Sprite;
import jagex2.dash3d.World3D;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix3D;
import sign.signlink;

public class GpuLiveTrial extends CourseCam {

	/** Draw the scene with OpenGL every frame from now on. */
	static volatile boolean gpuOn;
	/** Keep the next GPU frame's pictures and numbers under this name. */
	static volatile String captureAs;
	static volatile boolean captured;
	static GpuTerrainTrial.Gpu gpu;
	static volatile String failure;

	static long frameCount;
	static long meshNsTotal;
	static long uploadNsTotal;
	static long drawNsTotal;
	static long softNsGuess;
	static int lastModels;
	static int lastTriangles;
	static int lastEntities;

	/** This frame's players, NPCs, projectiles and spot animations, kept before the scene drops them. */
	static Sprite[] frameSprites = new Sprite[0];
	static int frameSpriteCount;
	static int frameTopLevel = 3;

	/**
	 * Called after pushPlayers, pushNpcs, pushProjectiles and pushSpotanims and just before
	 * World3D.draw, with the top level the scene is drawn to. The sprites those pushes added are
	 * gone from the squares by draw2DEntityElements (World3D.clearLocChanges), so they are kept here.
	 */
	public int getTopLevel() {
		int top = super.getTopLevel();
		keepFrameSprites(top);
		return top;
	}

	public int getTopLevelCutscene() {
		int top = super.getTopLevelCutscene();
		keepFrameSprites(top);
		return top;
	}

	void keepFrameSprites(int top) {
		frameTopLevel = top;
		World3D sc = this.scene;
		if (!gpuOn || sc == null) {
			return;
		}
		if (frameSprites.length < sc.field1020) {
			frameSprites = new Sprite[sc.field1020 * 2];
		}
		System.arraycopy(sc.field1021, 0, frameSprites, 0, sc.field1020);
		frameSpriteCount = sc.field1020;
	}

	public void draw2DEntityElements() {
		if (gpuOn && failure == null) {
			try {
				gpuFrame();
			} catch (Throwable error) {
				failure = error.toString();
				error.printStackTrace();
			}
		}
		super.draw2DEntityElements();
	}

	void gpuFrame() throws Exception {
		int w = Pix2D.width2d;
		int h = Pix2D.height2d;
		int[] view = Pix2D.data;
		int[] soft = new int[w * h];
		System.arraycopy(view, 0, soft, 0, w * h);

		long t0 = System.nanoTime();
		GpuTerrainTrial.Mesh mesh = GpuTerrainTrial.mesh(this.scene, this.cameraX, this.cameraZ, reach(), frameTopLevel,
			frameSprites, frameSpriteCount);
		long meshNs = System.nanoTime() - t0;
		if (gpu == null || gpu.width() != w || gpu.height() != h) {
			if (gpu != null) {
				gpu.close();
			}
			gpu = new GpuTerrainTrial.Gpu(w, h);
			say("OpenGL: " + System.getProperty("trial.renderer"));
		}
		int[] drawn = new int[w * h];
		gpu.render(mesh, this.cameraX, this.cameraY, this.cameraZ, this.cameraYaw, this.cameraPitch, Pix3D.zoom,
			Pix3D.centerX, Pix3D.centerY, drawn);

		frameCount++;
		meshNsTotal += meshNs;
		uploadNsTotal += gpu.lastUploadNs;
		drawNsTotal += gpu.lastDrawNs;
		lastModels = mesh.models;
		lastEntities = frameSpriteCount;
		lastTriangles = (mesh.count + mesh.alphaCount) / 3;

		String name = captureAs;
		if (name != null) {
			captureAs = null;
			compare(name, soft, drawn, w, h, mesh, meshNs);
			captured = true;
		}

		// THE GPU PICTURE GOES IN. Where it drew nothing the software frame was cleared to black
		// too (Pix2D.cls before World3D.draw), so black stands.
		for (int i = 0; i < w * h; i++) {
			view[i] = drawn[i];
		}
	}

	static int reach() throws Exception {
		Field f = World3D.class.getDeclaredField("distance");
		f.setAccessible(true);
		return f.getInt(null);
	}

	static void compare(String name, int[] soft, int[] gpuPx, int w, int h, GpuTerrainTrial.Mesh mesh, long meshNs)
		throws Exception {
		int both = 0, same = 0, near = 0, onlySoft = 0, onlyGpu = 0;
		int[] diff = new int[w * h];
		for (int i = 0; i < w * h; i++) {
			int a = soft[i], b = gpuPx[i];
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
		ImageIO.write(image(soft, w, h), "png", new File(out, name + "-software.png"));
		ImageIO.write(image(gpuPx, w, h), "png", new File(out, name + "-gpu.png"));
		ImageIO.write(image(diff, w, h), "png", new File(out, name + "-diff.png"));
		int drawn = Math.max(1, both + onlySoft + onlyGpu);
		say(String.format("%s: %d moving things in the frame;", name, frameSpriteCount));
		say(String.format("%s: %d models, %d triangles; identical %.2f%%, within 8 %.2f%%, further %.2f%%, software only %.2f%%,"
			+ " gpu only %.2f%%; mesh %.1f ms, upload %.1f ms, draw %.1f ms", name, mesh.models,
			(mesh.count + mesh.alphaCount) / 3, 100.0 * same / drawn, 100.0 * near / drawn, 100.0 * (both - same - near) / drawn,
			100.0 * onlySoft / drawn, 100.0 * onlyGpu / drawn, meshNs / 1e6, gpu.lastUploadNs / 1e6, gpu.lastDrawNs / 1e6));
		if (mesh.skipped > 0) {
			say("  " + mesh.skipped + " models could not be built");
		}
	}

	static BufferedImage image(int[] rgb, int w, int h) {
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		img.setRGB(0, 0, w, h, rgb, 0, w);
		return img;
	}

	public static void main(String[] args) {
		try {
			live(args);
			System.exit(failure == null ? 0 : 1);
		} catch (Throwable e) {
			e.printStackTrace();
			System.exit(1);
		}
	}

	/** args: out dir, account name, x, z, level, yaw, pitch, zoom, captures */
	static void live(String[] args) throws Exception {
		out = new File(args[0]);
		out.mkdirs();
		user = args[1];
		int x = Integer.parseInt(args[2]), z = Integer.parseInt(args[3]), level = Integer.parseInt(args[4]);
		pinYaw = Integer.parseInt(args[5]);
		pinPitch = Integer.parseInt(args[6]);
		pinZoom = Integer.parseInt(args[7]);
		int captures = Integer.parseInt(args[8]);
		log = new PrintWriter(new FileWriter(new File(out, "live.log")));

		String rsan = System.getProperty("shots.rsan");
		if (rsan != null) {
			Client.LOGIN_RSAN = new java.math.BigInteger(rsan.trim());
		}
		Client.nodeId = 10;
		Client.portOffset = 0;
		Client.setHighMem();
		Client.membersWorld = true;
		signlink.storeid = 33;
		signlink.startpriv(InetAddress.getLocalHost());

		int w = Integer.getInteger("cam.w", 1024).intValue();
		int h = Integer.getInteger("cam.h", 768).intValue();
		app = new GpuLiveTrial();
		app.setSize(w, h);
		app.initApplet(765, 503);
		if (app.graphics == null) {
			synchronized (LOCK) {
				app.graphics = app.acquireGraphics();
			}
		}
		call("setDisplayMode", Integer.valueOf(1));        // classic resizable: the viewport is the window
		waitFor("the title screen", 120000, () -> geti("titleScreenState") == 0 && frames > 20 && get("imageTitle4") != null);
		waitFrames(10);
		logIn(w, h);
		command("::setvar tutorial 1000");
		waitFrames(20);
		command("::tele " + teleArg(x, z, level));
		pinCamera = true;
		waitFrames(80);                                     // the region, its NPCs and their models arrive

		// THE SOFTWARE FRAME FIRST, for the record: the same view with nothing replaced.
		shot("client-software");

		gpuOn = true;
		waitFrames(5);
		for (int i = 0; i < captures; i++) {
			captured = false;
			captureAs = "frame" + i;
			waitFor("a GPU frame", 120000, () -> captured || failure != null);
			if (failure != null) {
				break;
			}
			shot("frame" + i + "-client");                  // the whole window: GPU scene, interface on top
			waitFrames(15);                                 // let the NPCs move between samples
		}
		if (frameCount > 0) {
			say(String.format("over %d GPU frames: mesh %.1f ms, upload %.1f ms, draw %.1f ms a frame on average;"
				+ " last frame %d models, %d triangles", frameCount, meshNsTotal / 1e6 / frameCount,
				uploadNsTotal / 1e6 / frameCount, drawNsTotal / 1e6 / frameCount, lastModels, lastTriangles));
		}
		if (failure != null) {
			say("FAILED: " + failure);
		}
		log.close();
	}
}
