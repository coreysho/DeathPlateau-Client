// Renders the four skilling plugins' boxes, and the respawn pie, into PNGs.
//
// WHAT IS REAL IN THESE PICTURES. The boxes are drawn by the shipped plugins, started by a real
// PluginManager and fed the chat lines, animations and game ticks Client.java would feed them, then
// rendered through the real OverlayGraphics - only the fonts are AWT ones standing in for the
// cache's, and the ground under them is a flat colour, because a headless run has no scene. The
// pies are SkillingBox.pie drawn at five stages over the same ground.
//
// So the pictures answer what a preview is for: does each box read - title, rows, the numbers in
// their column - and is a quarter pie a quarter.
//
// Driven by tools/clienttests/run_skillingpreview.py.
package jagex2.client.plugin.builtin;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Constructor;

import javax.imageio.ImageIO;

import jagex2.client.Client;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.PluginManager;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.PixFont;

public class SkillingPreview {

	static final int W = 512;
	static final int H = 334;

	/** Grass, roughly: what most of these boxes will sit over. */
	static final int GROUND = 0x4E5F35;

	static long now = 50000000L;

	static PluginManager manager;

	public static void main(String[] args) throws Exception {
		File dir = new File(args[0]);
		SkillingSession.clock = new SkillingSession.Clock() {
			public long now() {
				return now;
			}
		};
		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		PixFont small = new AwtFont(Font.PLAIN, 11);
		PixFont normal = new AwtFont(Font.PLAIN, 12);
		PixFont bold = new AwtFont(Font.BOLD, 12);
		manager = new PluginManager(client, small, normal, bold);
		manager.reload();
		manager.onClientTick(1);

		// Woodcutting: an hour at the yews, swinging now.
		only("woodcutting");
		for (int i = 0; i < 37; i++) {
			chat("You get some yew logs.");
			now += 97000L;
		}
		Client.localPlayer.field1171 = 867;
		shot(new File(dir, "skilling-woodcutting.png"));

		// Fishing: stopped, so the red title.
		only("fishing");
		Client.localPlayer.field1171 = -1;
		for (int i = 0; i < 212; i++) {
			chat("You catch some shrimps.");
			now += 14000L;
		}
		now += 10000L;
		manager.onGameTick();
		shot(new File(dir, "skilling-fishing.png"));

		// Mining: one log-in's worth of iron.
		only("mining");
		Client.localPlayer.field1171 = 626;
		for (int i = 0; i < 1204; i++) {
			chat("You manage to mine some iron.");
			now += 3000L;
		}
		shot(new File(dir, "skilling-mining.png"));

		// Cooking: some burnt, and a wine fermenting.
		only("cooking");
		Client.localPlayer.field1171 = 897;
		for (int i = 0; i < 140; i++) {
			chat(i % 9 == 0 ? "You accidentally burn the lobster." : "You roast a lobster.");
			now += 2400L;
		}
		chat(CookingPlugin.WINE_MESSAGE);
		now += 4000L;
		shot(new File(dir, "skilling-cooking.png"));

		// The pies, at none, a quarter, a half, three quarters and all of it.
		int[] pixels = ground();
		Pix2D.bind(W, H, pixels);
		OverlayGraphics g = graphics(small, normal, bold);
		double[] stages = { 0.0, 0.25, 0.5, 0.75, 1.0 };
		for (int i = 0; i < stages.length; i++) {
			int cx = 60 + i * 90;
			Pix2D.fillRect(30, 140, 0x6E6A64, 30, cx - 15);  // a rock-coloured square under it
			SkillingBox.pie(g, cx, 155, SkillingBox.PIE_RADIUS, stages[i], SkillingBox.PIE_FILL, SkillingBox.PIE_BORDER);
		}
		write(pixels, new File(dir, "skilling-pies.png"));
		System.exit(0);
	}

	static void only(String key) {
		for (PluginManager.Entry e : manager.getPlugins()) {
			manager.setEnabled(e, e.key.equals(key));
		}
		manager.onGameTick();
	}

	static void chat(String line) {
		manager.onChatMessage("", line, 0);
	}

	static int[] ground() {
		int[] pixels = new int[W * H];
		java.util.Arrays.fill(pixels, GROUND);
		return pixels;
	}

	static void shot(File out) throws Exception {
		int[] pixels = ground();
		Pix2D.bind(W, H, pixels);
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);
		write(pixels, out);
	}

	static void write(int[] pixels, File out) throws Exception {
		BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, W, H, pixels, 0, W);
		ImageIO.write(image, "png", out);
		System.out.println("wrote " + out);
	}

	static OverlayGraphics graphics(PixFont small, PixFont normal, PixFont bold) throws Exception {
		Constructor<OverlayGraphics> make = OverlayGraphics.class.getDeclaredConstructor(PixFont.class, PixFont.class,
			PixFont.class);
		make.setAccessible(true);
		return make.newInstance(small, normal, bold);
	}

	/** A PixFont whose glyphs are drawn by AWT rather than read from the cache (as PuzzlePreview's). */
	static final class AwtFont extends PixFont {

		AwtFont(int style, int size) {
			Font font = new Font(Font.SANS_SERIF, style, size);
			BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
			FontMetrics metrics = probe.createGraphics().getFontMetrics(font);
			this.height = metrics.getHeight() - 2;
			for (int c = 0; c < 256; c++) {
				String ch = String.valueOf((char) c);
				int w = Math.max(1, metrics.charWidth((char) c));
				int h = Math.max(1, metrics.getAscent() + metrics.getDescent());
				BufferedImage glyph = new BufferedImage(w + 2, h + 2, BufferedImage.TYPE_INT_ARGB);
				Graphics2D g = glyph.createGraphics();
				g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
				g.setFont(font);
				g.setColor(Color.WHITE);
				g.drawString(ch, 1, metrics.getAscent());
				g.dispose();
				byte[] mask = new byte[(w + 2) * (h + 2)];
				for (int y = 0; y < h + 2; y++) {
					for (int x = 0; x < w + 2; x++) {
						mask[y * (w + 2) + x] = (byte) (((glyph.getRGB(x, y) >>> 24) > 128) ? 1 : 0);
					}
				}
				this.charMask[c] = mask;
				this.charMaskWidth[c] = w + 2;
				this.charMaskHeight[c] = h + 2;
				this.charOffsetX[c] = 0;
				this.charOffsetY[c] = 0;
				this.charAdvance[c] = w;
			}
		}
	}
}
