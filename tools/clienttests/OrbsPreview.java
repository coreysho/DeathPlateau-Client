// Renders the status orbs and the Regeneration Meter on the minimap panel, into PNGs.
//
// WHAT IS REAL IN THESE PICTURES. The minimap's frame, the compass, the world map button and the
// font are the game's own, read from the packed cache (DP_ENGINE); the orbs are drawn by the
// client's own Client.drawStatusOrbs out of the client's own skill levels, run energy and varps;
// the arcs are drawn by the shipped Regeneration Meter, started by a real PluginManager, fed a
// session of game ticks and rendered through the minimap layer exactly as Client.drawMinimap
// does. NOT REAL: the ground inside the round map is a stand-in (a headless run has no map
// squares to draw), and the resizable picture's scene is a chequer.
//
// Three pictures, each three times the size:
//   orbs-fixed.png       the top-right of the fixed frame, panel in place, mid-fight values
//   orbs-resizable.png   the panel alone over the scene, as both resizable layouts lay it out,
//                        with an overheal, walking, no prayer and a full special attack bar
//   orbs-off.png         the same panel with the orbs switched off in F9
//
// Driven by tools/clienttests/run_orbspreview.py.
package jagex2.client.plugin.builtin;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;

import javax.imageio.ImageIO;

import jagex2.client.Client;
import jagex2.client.QolSettings;
import jagex2.client.StatusOrbs;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginManager;
import jagex2.client.worldmap.MapOrb;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix32;
import jagex2.graphics.Pix8;
import jagex2.graphics.PixFont;
import jagex2.io.Jagfile;

public class OrbsPreview {

	static final int W = 172;
	static final int H = 156;
	static final int SCALE = 3;

	static Client client;
	static PluginManager manager;
	static RegenMeterPlugin meter;
	static Pix8 mapback;
	static Pix32 compass;
	static int[] compassOffsets = new int[33];
	static int[] compassLengths = new int[33];
	static Jagfile media;
	static byte[] mediaIndex;

	public static void main(String[] args) throws Exception {
		File dir = new File(args[0]);
		File engine = new File(args[1]);
		media = new Jagfile(Files.readAllBytes(new File(engine, "data/pack/client/media").toPath()));
		mediaIndex = media.read("index.dat", null);
		Jagfile title = new Jagfile(Files.readAllBytes(new File(engine, "data/pack/client/title").toPath()));
		mapback = new Pix8(media.read("mapback.dat", null), mediaIndex, 0);
		compass = new Pix32(media.read("compass.dat", null), mediaIndex, 0);
		// The compass's hole, measured from the mapback as Client's startup does.
		for (int y = 0; y < 33; y++) {
			int left = 999;
			int right = 0;
			for (int x = 0; x < 34; x++) {
				if (mapback.pixels[mapback.wi * y + x] == 0) {
					if (left == 999) {
						left = x;
					}
				} else if (left != 999) {
					right = x;
					break;
				}
			}
			compassOffsets[y] = left;
			compassLengths[y] = right - left;
		}

		client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		client.fontPlain11 = new PixFont(false, title, "p11_full");
		client.imageMapback = mapback;
		manager = new PluginManager(client, client.fontPlain11, new PixFont(false, title, "p12_full"),
			new PixFont(false, title, "b12_full"));
		client.plugins = manager;
		manager.reload();
		for (PluginManager.Entry e : manager.getPlugins()) {
			manager.setEnabled(e, e.key.equals("regen-meter"));
			if (e.key.equals("regen-meter")) {
				meter = (RegenMeterPlugin) pluginOf(e);
			}
		}
		if (meter == null || !meter.isRunning()) {
			throw new IllegalStateException("the Regeneration Meter did not start");
		}
		if (!QolSettings.on(QolSettings.STATUS_ORBS)) {
			QolSettings.toggle(QolSettings.STATUS_ORBS);
		}

		// Mid-fight: hitpoints 72 of 99 a little over half way to the next point, prayer 31/70,
		// running on 58%, special attack at 70% a third of the way to the next tenth.
		session(72, 99, 31, 70, 700, 58, 17);
		client.runenergy = 58;
		client.varps[StatusOrbs.VARP_OPTION_RUN] = 1;
		int[] panel = panel(true);
		fixed(panel, new File(dir, "orbs-fixed.png"));

		// The other states: an overheal running DOWN, no prayer left, walking, the bar full.
		session(105, 99, 0, 70, 1000, 30, 0);
		client.runenergy = 100;
		client.varps[StatusOrbs.VARP_OPTION_RUN] = 0;
		int[] second = panel(true);
		resizable(second, new File(dir, "orbs-resizable.png"));

		QolSettings.toggle(QolSettings.STATUS_ORBS);
		int[] off = panel(true);
		resizable(off, new File(dir, "orbs-off.png"));
		QolSettings.toggle(QolSettings.STATUS_ORBS);
		System.exit(0);
	}

	/**
	 * Plays a session into the meter: hitpoints moving a point every 100 ticks for three beats,
	 * which is what it learns the phase from, then `hpAfter` ticks more. The special attack bar
	 * sits full until `specAfter` ticks before the end, when a special takes it down to `spec` -
	 * the tick the server's timer starts. Then the levels and varps the picture shows.
	 */
	static void session(int hp, int hpBase, int prayer, int prayerBase, int spec, int hpAfter, int specAfter) {
		int skills = 25;
		int[] level = new int[skills];
		int[] base = new int[skills];
		for (int s = 0; s < skills; s++) {
			level[s] = base[s] = 50;
		}
		base[RegenMeterPlugin.SKILL_HITPOINTS] = hpBase;
		base[RegenMeterPlugin.SKILL_PRAYER] = prayerBase;
		level[RegenMeterPlugin.SKILL_PRAYER] = prayer;
		// Healing counts up to hp from below; an overheal drains down to it from above.
		int step = hp > hpBase ? -1 : 1;
		level[RegenMeterPlugin.SKILL_HITPOINTS] = hp - step * 3;
		meter.forget();
		int t = 1000;
		int end = 1300 + hpAfter;
		int drop = spec < 1000 ? end - specAfter : Integer.MAX_VALUE;
		for (; t <= end; t++) {
			if (t > 1000 && t <= 1300 && (t - 1000) % 100 == 0) {
				level[RegenMeterPlugin.SKILL_HITPOINTS] += step;
			}
			meter.step(t, level.clone(), base.clone(), t >= drop ? spec : 1000, 0, 0);
		}
		for (int s = 0; s < skills; s++) {
			client.skillLevel[s] = level[s];
			client.skillBaseLevel[s] = base[s];
		}
		client.varps[StatusOrbs.VARP_SA_ENERGY] = spec;
	}

	/** The plugin an entry holds, which the manager keeps to itself. */
	static Object pluginOf(PluginManager.Entry e) throws Exception {
		java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
		field.setAccessible(true);
		return field.get(e);
	}

	/** The minimap panel as Client.drawMinimap leaves it: frame, ground, compass, orbs, plugins, button. */
	static int[] panel(boolean ground) throws Exception {
		int[] px = new int[W * H];
		Pix2D.bind(W, H, px);
		mapback.plotSprite(0, 0);
		for (int y = 0; y < H; y++) {
			for (int x = 0; x < W; x++) {
				if (ground && mapback.pixels[y * W + x] == 0 && (x > 34 || y > 34)) {
					int c = (x / 8 + y / 8) % 2 == 0 ? 0x3E6B2A : 0x456F2E;
					if (Math.abs(x - 60 - (y - 50) / 2) < 2) {
						c = 0x7A6A50;
					}
					if (x > 112 && y > 26 && y < 66) {
						c = 0x2C5A86;
					}
					px[y * W + x] = c;
				}
			}
		}
		compass.drawRotatedMasked(0, 33, 25, 33, compassLengths, 0, 0, 256, compassOffsets, 25);
		java.lang.reflect.Method orbs = Client.class.getDeclaredMethod("drawStatusOrbs");
		orbs.setAccessible(true);
		orbs.invoke(client);
		manager.renderOverlays(W, H, Overlay.LAYER_MINIMAP);
		Pix2D.fillRect(3, 78, 0xFFFFFF, 3, 97);
		MapOrb.draw(false);
		return px;
	}

	/** The panel in the fixed frame's top-right corner, with the stone round it. */
	static void fixed(int[] panel, File out) throws Exception {
		int fw = 765;
		int fh = 210;
		int[] frame = new int[fw * fh];
		Pix2D.bind(fw, fh, frame);
		String[] names = { "backtop1", "backvmid1", "backright1" };
		int[][] at = { { 0, 0 }, { 4, 516 }, { 4, 717 } };
		for (int i = 0; i < names.length; i++) {
			new Pix32(media.read(names[i] + ".dat", null), mediaIndex, 0).quickPlotSprite(at[i][0], at[i][1]);
		}
		new Pix8(media.read("backhmid1.dat", null), mediaIndex, 0).plotSprite(160, 516);
		for (int y = 0; y < H; y++) {
			System.arraycopy(panel, y * W, frame, (y + 4) * fw + 545, W);
		}
		BufferedImage img = new BufferedImage(fw, fh, BufferedImage.TYPE_INT_RGB);
		img.setRGB(0, 0, fw, fh, frame, 0, fw);
		write(img.getSubimage(500, 0, 265, fh), out);
	}

	/** The panel alone in the top-right of a scene, as both resizable layouts place it. */
	static void resizable(int[] panel, File out) throws Exception {
		int rw = 260;
		int rh = 180;
		BufferedImage img = new BufferedImage(rw, rh, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < rh; y++) {
			for (int x = 0; x < rw; x++) {
				img.setRGB(x, y, (x / 16 + y / 16) % 2 == 0 ? 0x55703A : 0x4D6634);
			}
		}
		img.setRGB(rw - W, 0, W, H, panel, 0, W);
		write(img, out);
	}

	static void write(BufferedImage src, File out) throws Exception {
		BufferedImage big = new BufferedImage(src.getWidth() * SCALE, src.getHeight() * SCALE, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < big.getHeight(); y++) {
			for (int x = 0; x < big.getWidth(); x++) {
				big.setRGB(x, y, src.getRGB(x / SCALE, y / SCALE));
			}
		}
		ImageIO.write(big, "png", out);
		System.out.println("wrote " + out);
	}
}
