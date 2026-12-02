// THE MULTICANNON TURNING, AS THE GPU SCENE HOLDS IT (DeathPlateau-Bugs#163, "cannon doesnt rotate
// when gpu is on"). The real dwarf multicannon out of the packed cache, set down as World sets down a
// loc with no animation of its own (a plain Model), then handed each of its eight turns the way the
// LOC_ANIM packet hands them over: a new ClientLocAnim on the same Sprite. Each panel is drawn from
// above out of what GpuScene would send to the graphics card that frame - the chunk's kept mesh and
// the frame's posed models - at the turn's last frame.
//
// One row per GpuScene: run_cannongpupreview.py compiles this once against the scene on this branch
// and once against dev-logging's, and adds a row of what the software scene draws (ClientLocAnim's
// own pose) to compare both with. No OpenGL; nothing here opens a window.
//
//     java ... jagex2.client.plugin.builtin.CannonGpuPreview PACK OUT.png "row title" [software]
//     java ... jagex2.client.plugin.builtin.CannonGpuPreview --stitch OUT.png ROW.png...
package jagex2.client.plugin.builtin;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.imageio.ImageIO;

import jagex2.client.Client;
import jagex2.config.LocType;
import jagex2.config.SeqType;
import jagex2.dash3d.ClientLocAnim;
import jagex2.dash3d.Model;
import jagex2.dash3d.Sprite;
import jagex2.dash3d.World3D;
import jagex2.graphics.Pix3D;

public class CannonGpuPreview {

	static final String LOC = "dwarf_multicannon1";
	/** cannon_fire.rs2's eight turns, in the order the timer plays them: $dir 0 (north-east) to 7 (north). */
	static final String[] TURNS = { "mcannon_ne_turn", "mcannon_e_turn", "mcannon_se_turn", "mcannon_s_turn", "mcannon_sw_turn",
		"mcannon_w_turn", "mcannon_nw_turn", "mcannon_n_turn" };
	/** Their ids in the content's pack/seq.pack; checked against the cache by the frame counts below. */
	static final int FIRST_TURN = 514;                    // mcannon_n_turn; ne is 515 ... nw is 521
	static final int CANNON = 6;                          // pack/loc.pack: 6=dwarf_multicannon1

	static final int PANEL = 150;
	static final int LABEL = 150;
	static final int TOP = 22;

	public static void main(String[] args) throws Exception {
		if (args.length > 0 && args[0].equals("--stitch")) {
			stitch(args);
			return;
		}
		AnimationPoses.load(args[0]);
		File out = new File(args[1]);
		String title = args[2];
		boolean software = args.length > 3 && args[3].equals("software");

		LocType type = LocType.method561(CANNON);
		// the first ask requests a model and the second has it, as AnimationPoses loads them
		for (int id : type.field1617) {
			if (!Model.method360(id & 0xFFFF)) {
				Model.method360(id & 0xFFFF);
			}
		}
		System.out.println("loc " + CANNON + ": " + type.field1630 + ", animation " + type.field1657);
		World3D scene = new World3D(new int[4][105][105], 104, 4, 104);
		for (int x = 46; x < 56; x++) {
			for (int z = 46; z < 56; z++) {
				scene.method279(0, x, z, 0, 0, -1, 0, 0, 0, 0, 8000, 8000, 8000, 8000, 0, 0, 0, 0, 0x00FF00, 0x00FF00);
			}
		}
		// World.addLoc for a centrepiece (shape 10) with no animation: a plain Model, 3 x 3 from 49,49.
		Model plain = type.method569(10, 0, 0, 0, 0, 0, -1);
		int typecode = (CANNON << 14) + (49 << 7) + 49 + 0x40000000;
		scene.method284(0, 3, 49, plain, (byte) 10, 0, 49, 3, 0, typecode);
		Sprite loc = scene.field1018[0][49][49].field1391[0];

		GpuScene gpu = new GpuScene();
		GpuScene.Frame frame = settle(gpu, scene);
		List<BufferedImage> panels = new ArrayList<BufferedImage>();
		panels.add(panel(software ? posedAlone(plain) : everything(gpu, frame), "placed"));
		for (int dir = 0; dir < 8; dir++) {
			int seq = FIRST_TURN + (dir + 1) % 8;
			SeqType s = SeqType.field775[seq];
			int length = 0;
			for (int f = 0; f < s.field776; f++) {
				length += s.method214(f);
			}
			// LOC_ANIM: a new ClientLocAnim on the same Sprite, as Client.java's packet 142 makes it.
			Client.loopCycle = 1000 * (dir + 1);
			ClientLocAnim anim = new ClientLocAnim(seq, 0, 0, 0, 10, CANNON, false, 0, 0);
			loc.field80 = anim;
			// the turn's last frame: ClientLocAnim counts from loopCycle - 1
			Client.loopCycle += Math.max(0, length - 2);
			frame = new GpuScene.Frame();
			prepare(gpu, frame, scene);
			GpuScene.Target drawn;
			if (software) {
				drawn = posedAlone(anim.method239());
			} else {
				drawn = everything(gpu, frame);
			}
			System.out.println(TURNS[dir] + " (seq " + seq + ", " + s.field776 + " frames, " + length + " cycles): "
				+ drawn.solid.vertices() + " vertices drawn");
			panels.add(panel(drawn, TURNS[dir].replace("mcannon_", "").replace("_turn", "")));
		}
		row(panels, title, out);
		System.out.println("wrote " + out);
		System.exit(0);
	}

	static void prepare(GpuScene gpu, GpuScene.Frame frame, World3D scene) {
		gpu.prepare(frame, scene, 50 * 128, -600, 45 * 128, 0, 300, 3, 25, 512, 256, 167, 0, 0, 512, 334);
	}

	/** Frames until every chunk in reach is built. */
	static GpuScene.Frame settle(GpuScene gpu, World3D scene) throws Exception {
		GpuScene.Frame frame = null;
		java.lang.reflect.Field rebuilt = GpuScene.class.getDeclaredField("rebuilt");
		rebuilt.setAccessible(true);
		for (int i = 0; i < 50; i++) {
			frame = new GpuScene.Frame();
			prepare(gpu, frame, scene);
			if (rebuilt.getInt(gpu) == 0) {
				break;
			}
		}
		return frame;
	}

	/** The cannon's chunk as kept on the card, and this frame's posed models, in one Target. */
	static GpuScene.Target everything(GpuScene gpu, GpuScene.Frame frame) throws Exception {
		java.lang.reflect.Field chunks = GpuScene.class.getDeclaredField("chunks");
		chunks.setAccessible(true);
		GpuScene.Chunk c = ((GpuScene.Chunk[]) chunks.get(gpu))[6 * 13 + 6];
		GpuScene.Target all = new GpuScene.Target();
		copy(c.built.solid, all.solid);
		copy(c.built.alpha, all.solid);
		copy(frame.moving.solid, all.solid);
		copy(frame.moving.alpha, all.solid);
		return all;
	}

	/** One model as World3D.draw would place it, through GpuScene's own placing. */
	static GpuScene.Target posedAlone(Model m) {
		GpuScene.Target t = new GpuScene.Target();
		t.tileX = 50;
		t.tileZ = 50;
		GpuScene.model(t, GpuScene.LAYER_WALL, m, 0, 49 * 128 + 192, 0, 49 * 128 + 192);
		return t;
	}

	static void copy(GpuScene.Mesh from, GpuScene.Mesh to) {
		for (int i = 0; i + GpuScene.FLOATS <= from.n; i += GpuScene.FLOATS) {
			if (to.n + GpuScene.FLOATS > to.v.length) {
				to.v = java.util.Arrays.copyOf(to.v, Math.max(64, to.v.length * 2));
			}
			System.arraycopy(from.v, i, to.v, to.n, GpuScene.FLOATS);
			to.n += GpuScene.FLOATS;
		}
	}

	/** From above, north up: each triangle in its palette colour, the highest drawn last. */
	static BufferedImage panel(GpuScene.Target t, String label) {
		BufferedImage img = new BufferedImage(PANEL, PANEL + TOP, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(new Color(0x3a5a2a));
		g.fillRect(0, TOP, PANEL, PANEL);
		g.setColor(Color.BLACK);
		g.fillRect(0, 0, PANEL, TOP);
		g.setColor(Color.WHITE);
		g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
		g.drawString(label, 6, 16);
		float cx = 49 * 128 + 192, cz = 49 * 128 + 192, scale = PANEL / 448f;
		float[] v = t.solid.v;
		int stride = GpuScene.FLOATS;
		List<float[]> tris = new ArrayList<float[]>();
		for (int i = 0; i + 3 * stride <= t.solid.n; i += 3 * stride) {
			float y = (v[i + 1] + v[i + stride + 1] + v[i + 2 * stride + 1]) / 3f;
			float minY = Math.min(v[i + 1], Math.min(v[i + stride + 1], v[i + 2 * stride + 1]));
			if (minY >= -2f) {
				continue;                                    // the ground itself
			}
			tris.add(new float[] { -y, i });
		}
		Collections.sort(tris, (a, b) -> Float.compare(a[0], b[0]));
		for (float[] tri : tris) {
			int i = (int) tri[1];
			Polygon p = new Polygon();
			for (int k = 0; k < 3; k++) {
				int at = i + k * stride;
				p.addPoint(Math.round(PANEL / 2f + (v[at] - cx) * scale), TOP + Math.round(PANEL / 2f - (v[at + 2] - cz) * scale));
			}
			int tex = (int) v[i + 5];
			int rgb = tex >= 0 && Pix3D.averageTextureRgb != null ? Pix3D.averageTextureRgb[tex]
				: Pix3D.colourTable[Math.max(0, Math.min(65535, Math.round(v[i + 3])))];
			g.setColor(new Color(rgb));
			g.fillPolygon(p);
		}
		g.dispose();
		return img;
	}

	static void row(List<BufferedImage> panels, String title, File out) throws Exception {
		BufferedImage img = new BufferedImage(LABEL + panels.size() * (PANEL + 2), PANEL + TOP, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setColor(new Color(0x202020));
		g.fillRect(0, 0, img.getWidth(), img.getHeight());
		g.setColor(Color.WHITE);
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
		int y = 40;
		for (String line : title.split("\\|")) {
			g.drawString(line, 8, y);
			y += 18;
			g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
		}
		for (int i = 0; i < panels.size(); i++) {
			g.drawImage(panels.get(i), LABEL + i * (PANEL + 2), 0, null);
		}
		g.dispose();
		out.getAbsoluteFile().getParentFile().mkdirs();
		ImageIO.write(img, "png", out);
	}

	/** Rows one under another. */
	static void stitch(String[] args) throws Exception {
		List<BufferedImage> rows = new ArrayList<BufferedImage>();
		int w = 0, h = 0;
		for (int i = 2; i < args.length; i++) {
			BufferedImage r = ImageIO.read(new File(args[i]));
			rows.add(r);
			w = Math.max(w, r.getWidth());
			h += r.getHeight() + 4;
		}
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		int y = 0;
		for (BufferedImage r : rows) {
			g.drawImage(r, 0, y, null);
			y += r.getHeight() + 4;
		}
		g.dispose();
		ImageIO.write(img, "png", new File(args[1]));
		System.out.println("wrote " + args[1]);
	}
}
