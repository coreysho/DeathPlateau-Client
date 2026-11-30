/*
 * A picture of Animation Smoothing: the player throwing a punch, drawn by the client's own software
 * renderer (Model.method380) at every client cycle of two frames, once with the switches off and
 * once with them on. Off, each frame holds for its whole delay and then jumps; on, every cycle is a
 * step of the way. The bottom row is the two laid over each other, off in red and on in green, so
 * the cycles where they part are the ones smoothing changed.
 *
 * Run by tools/clienttests/run_animationsmoothingpreview.py.
 */
package jagex2.client.plugin.builtin;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

import jagex2.config.SeqType;
import jagex2.dash3d.ClientPlayer;
import jagex2.dash3d.Model;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix3D;

public class AnimationSmoothingPreview {

	static final int CELL = 120;
	static final int LABEL = 92;
	static final int TOP = 26;
	static final int BACK = 0x0E0909;

	public static void main(String[] args) throws Exception {
		AnimationPoses.load(args[0]);
		File out = new File(args[1]);
		out.mkdirs();
		int seqId = args.length > 2 ? Integer.parseInt(args[2]) : AnimationPoses.PUNCH;
		int first = args.length > 3 ? Integer.parseInt(args[3]) : 1;
		SeqType seq = SeqType.field775[seqId];

		// The cycles of two frames, and the first cycle of the frame after: where the jump lands.
		java.util.List<int[]> steps = new java.util.ArrayList<int[]>();
		for (int f = first; f < first + 2 && f < seq.field776; f++) {
			for (int c = 0; c < seq.method214(f); c++) {
				steps.add(new int[] { f, c });
			}
		}
		if (first + 2 < seq.field776) {
			steps.add(new int[] { first + 2, 0 });
		}

		int width = LABEL + steps.size() * CELL;
		int height = TOP + 3 * CELL;
		int[] raster = new int[width * height];
		Pix2D.bind(width, height, raster);
		Pix2D.setClipping(0, 0, height, width);
		int[] offsets = new int[height];
		for (int y = 0; y < height; y++) {
			offsets[y] = width * y;
		}
		Pix3D.lineOffset = offsets;
		Pix2D.fillRect(height, 0, BACK, width, 0);

		int[][] offPixels = new int[steps.size()][];
		int[][] onPixels = new int[steps.size()][];
		for (int row = 0; row < 2; row++) {
			Model.smoothPlayers = row == 1;
			for (int i = 0; i < steps.size(); i++) {
				int x = LABEL + i * CELL;
				int y = TOP + row * CELL;
				Pix2D.drawRect(y, CELL, 0x2A1A1B, x, CELL);
				ClientPlayer p = AnimationPoses.player();
				p.field1171 = seqId;
				p.field1172 = steps.get(i)[0];
				p.field1173 = steps.get(i)[1];
				Model m = AnimationPoses.twice(p);
				draw(m, x, y);
				int[] cell = copy(raster, width, x, y);
				if (row == 0) {
					offPixels[i] = cell;
				} else {
					onPixels[i] = cell;
				}
			}
		}
		Model.smoothPlayers = false;
		// The overlay: off in red, on in green, where both drew a yellow.
		for (int i = 0; i < steps.size(); i++) {
			int x = LABEL + i * CELL;
			int y = TOP + 2 * CELL;
			for (int dy = 1; dy < CELL - 1; dy++) {
				for (int dx = 1; dx < CELL - 1; dx++) {
					boolean a = offPixels[i][dy * CELL + dx] != BACK;
					boolean b = onPixels[i][dy * CELL + dx] != BACK;
					raster[(y + dy) * width + x + dx] = a && b ? 0x8C8C3C : a ? 0xD23C3C : b ? 0x3CC85A : BACK;
				}
			}
			Pix2D.drawRect(y, CELL, 0x2A1A1B, x, CELL);
		}

		BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		img.setRGB(0, 0, width, height, raster, 0, width);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
		g.setColor(new Color(0xFF981F));
		String[] rows = { "Off", "On", "Both" };
		for (int row = 0; row < 3; row++) {
			g.drawString(rows[row], 8, TOP + row * CELL + CELL / 2);
		}
		g.setColor(new Color(0xC8C8C8));
		for (int i = 0; i < steps.size(); i++) {
			g.drawString("frame " + steps.get(i)[0] + "  c" + steps.get(i)[1], LABEL + i * CELL + 8, 17);
		}
		g.dispose();
		File file = new File(out, "animsmoothing.png");
		ImageIO.write(img, "png", file);
		System.out.println("seq " + seqId + " frames " + first + "-" + (first + 1) + ": " + steps.size() + " cycles");
		int differ = 0;
		for (int i = 0; i < steps.size(); i++) {
			differ += java.util.Arrays.equals(offPixels[i], onPixels[i]) ? 0 : 1;
		}
		System.out.println(differ + " of " + steps.size() + " cycles drawn differently with smoothing on");
		System.out.println("wrote " + file);
	}

	/** The player, side on, standing in the middle of the cell. */
	static void draw(Model m, int x, int y) {
		Pix3D.centerX = x + CELL / 2;
		Pix3D.centerY = y + CELL / 2;
		Pix2D.setClipping(y + 1, x + 1, y + CELL - 1, x + CELL - 1);
		m.method363();
		// The height of the body at rest, not this pose's: a raised fist must not move the camera.
		int height = 200;
		m.method380(0, 1536 - 256, 0, 0, 0, height / 2, height * 6);
		Pix2D.setClipping(0, 0, Pix2D.height2d, Pix2D.width2d);
	}

	static int[] copy(int[] raster, int width, int x, int y) {
		int[] cell = new int[CELL * CELL];
		for (int dy = 0; dy < CELL; dy++) {
			System.arraycopy(raster, (y + dy) * width + x, cell, dy * CELL, CELL);
		}
		return cell;
	}
}
