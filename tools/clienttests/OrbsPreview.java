// Renders the status orbs and the Regeneration Meter's arcs, into PNGs.
//
// WHAT IS REAL IN THESE PICTURES. The minimap's frame, the stone round it, the compass, the world
// map button and the font are the game's own, read from the packed cache (DP_ENGINE); the orbs are
// Old School's sprites as the client bundles them, drawn by the client's own code -
// Client.renderStatusOrbs out of the client's own skill levels, run energy and varps, then
// drawStatusOrbs onto the minimap panel, drawStatusOrbsOnFrame onto the stone left of it and
// drawStatusOrbsOnStrip onto the strip above the tabs, exactly as the fixed frame does each frame;
// and the resizable picture is Client.presentGame's own output, panels and orbs over a scene. The
// arcs are the shipped Regeneration Meter's, started by a real PluginManager and fed a session of
// game ticks. NOT REAL: the ground inside the round map is a stand-in (a headless run has no map
// squares to draw), and the resizable picture's scene is a chequer.
//
// The pictures, each three times the size:
//   orbs-fixed.png       the top-right of the fixed frame, mid-fight values, with both arcs
//   orbs-resizable.png   the top-right of a classic resizable window from presentGame: an
//                        overheal running down, no prayer, walking, the special attack bar
//                        full and switched on
//   orbs-off.png         the fixed frame with the orbs switched off in F9 (the stone comes back)
// and, one to one, for run_orbspreview.py to hold against Old School's own drawing of the same
// values (orbs_reference.py): orbs-compare-client.png (no arcs - they are RuneLite's, not Old
// School's), orbs-compare-bare.png (the same frame without the orbs) and orbs-compare-values.txt.
//
// Driven by tools/clienttests/run_orbspreview.py.
package jagex2.client.plugin.builtin;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileWriter;
import java.nio.file.Files;

import javax.imageio.ImageIO;

import jagex2.client.Client;
import jagex2.client.Layout;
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
import jagex2.graphics.PixMap;
import jagex2.io.Jagfile;

public class OrbsPreview {

	static final int W = 172;
	static final int H = 156;
	static final int SCALE = 3;

	/** The fixed pictures: x 500 to 765, y 0 to 210 of the fixed frame. */
	static final int CROP_X = 500;
	static final int CROP_W = 265;
	static final int CROP_H = 210;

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
		client.imageBackhmid1 = new Pix8(media.read("backhmid1.dat", null), mediaIndex, 0);
		Pix32 backvmid1 = new Pix32(media.read("backvmid1.dat", null), mediaIndex, 0);
		set("imageBackvmid1", backvmid1);
		client.areaBackvmid1 = new PixMap(backvmid1.hi, client, backvmid1.wi);
		client.areaViewport = new PixMap(334, client, 512);
		client.graphics = new BufferedImage(765, 503, BufferedImage.TYPE_INT_RGB).getGraphics();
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
		client.varps[StatusOrbs.VARP_SA_ATTACK] = 0;
		write(fixed(), CROP_W, CROP_H, new File(dir, "orbs-fixed.png"), SCALE);

		// The same values without the arcs, and without the orbs, for the comparison with Old School.
		meter.forget();
		arcs();
		write(fixed(), CROP_W, CROP_H, new File(dir, "orbs-compare-client.png"), 1);
		QolSettings.toggle(QolSettings.STATUS_ORBS);
		int[] bare = fixed();
		write(bare, CROP_W, CROP_H, new File(dir, "orbs-compare-bare.png"), 1);
		write(bare, CROP_W, CROP_H, new File(dir, "orbs-off.png"), SCALE);
		QolSettings.toggle(QolSettings.STATUS_ORBS);
		try (FileWriter out = new FileWriter(new File(dir, "orbs-compare-values.txt"))) {
			// value max state, per orb, as the client handed them to StatusOrbs.render; and where the crop starts.
			out.write("crop " + CROP_X + " 0\n");
			out.write("hitpoints 72 99 0\nprayer 31 70 0\nrun 58 100 1\nspecial 70 100 0\n");
		}

		// The other states: an overheal running DOWN, no prayer left, walking, the bar full and on.
		session(105, 99, 0, 70, 1000, 30, 0);
		client.runenergy = 100;
		client.varps[StatusOrbs.VARP_OPTION_RUN] = 0;
		client.varps[StatusOrbs.VARP_SA_ATTACK] = 1;
		resizable(new File(dir, "orbs-resizable.png"));
		System.exit(0);
	}

	static void set(String field, Object value) throws Exception {
		java.lang.reflect.Field f = Client.class.getDeclaredField(field);
		f.setAccessible(true);
		f.set(client, value);
	}

	static Object call(String method) throws Exception {
		java.lang.reflect.Method m = Client.class.getDeclaredMethod(method);
		m.setAccessible(true);
		return m.invoke(client);
	}

	/** The meter's arcs for this moment, as its ClientTick hands them to the client. */
	static void arcs() throws Exception {
		meter.tickAt = System.nanoTime();
		java.lang.reflect.Method m = RegenMeterPlugin.class.getDeclaredMethod("arcs");
		m.setAccessible(true);
		m.invoke(meter);
	}

	/**
	 * Plays a session into the meter: hitpoints moving a point every 100 ticks for three beats,
	 * which is what it learns the phase from, then `hpAfter` ticks more. The special attack bar
	 * sits full until `specAfter` ticks before the end, when a special takes it down to `spec` -
	 * the tick the server's timer starts. Then the levels and varps the picture shows.
	 */
	static void session(int hp, int hpBase, int prayer, int prayerBase, int spec, int hpAfter, int specAfter) throws Exception {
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
		arcs();
	}

	/** The plugin an entry holds, which the manager keeps to itself. */
	static Object pluginOf(PluginManager.Entry e) throws Exception {
		java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
		field.setAccessible(true);
		return field.get(e);
	}

	/**
	 * The minimap panel as Client.drawMinimap leaves it: the orbs rendered first, the frame
	 * afresh, ground, compass, the orbs on it, the plugins' layer, the world map button.
	 */
	static int[] panel() throws Exception {
		call("renderStatusOrbs");
		int[] px = new int[W * H];
		Pix2D.bind(W, H, px);
		mapback.plotSprite(0, 0);
		for (int y = 0; y < H; y++) {
			for (int x = 0; x < W; x++) {
				if (mapback.pixels[y * W + x] == 0 && (x > 34 || y > 34)) {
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
		call("drawStatusOrbs");
		manager.renderOverlays(W, H, Overlay.LAYER_MINIMAP);
		Pix2D.fillRect(3, 78, 0xFFFFFF, 3, 97);
		MapOrb.draw(false);
		return px;
	}

	/**
	 * The fixed frame's top-right, 765x210, cropped to CROP_X: the stone, the minimap panel, the
	 * stone left of it as drawStatusOrbsOnFrame leaves it, and the strip above the tabs with
	 * drawStatusOrbsOnStrip's rows on it.
	 */
	static int[] fixed() throws Exception {
		int fw = 765;
		int fh = 210;
		int[] panel = panel();
		int[] frame = new int[fw * fh];
		Pix2D.bind(fw, fh, frame);
		new Pix32(media.read("backtop1.dat", null), mediaIndex, 0).quickPlotSprite(0, 0);
		new Pix32(media.read("backright1.dat", null), mediaIndex, 0).quickPlotSprite(4, 717);
		// The stone left of the minimap, through the client: every frame the orbs are up (and once after).
		set("statusOrbsWereShown", Boolean.TRUE);
		call("drawStatusOrbsOnFrame");
		paste(client.areaBackvmid1.data, client.areaBackvmid1.width, client.areaBackvmid1.height, frame, fw, 516, 4);
		// The strip above the tabs and the top row of tabs, as the side icons' redraw draws them.
		int[] mid = new int[249 * 45];
		Pix2D.bind(249, 45, mid);
		client.imageBackhmid1.plotSprite(0, 0);
		call("drawStatusOrbsOnStrip");
		paste(mid, 249, 45, frame, fw, 516, 160);
		paste(panel, W, H, frame, fw, 545, 4);
		int[] crop = new int[CROP_W * CROP_H];
		for (int y = 0; y < CROP_H; y++) {
			System.arraycopy(frame, y * fw + CROP_X, crop, y * CROP_W, CROP_W);
		}
		return crop;
	}

	/**
	 * A classic resizable window, 900x520, through Client.presentGame: the fixed frame in its
	 * buffer, the panels copied out of it onto a scene, and the orbs laid over that beside the map.
	 */
	static void resizable(File out) throws Exception {
		int ww = 900;
		int wh = 520;
		Layout layout = Layout.resizable(Layout.CLASSIC, ww, wh);
		set("layout", layout);
		java.lang.reflect.Method masks = Client.class.getDeclaredMethod("buildHudMasks", Layout.class);
		masks.setAccessible(true);
		masks.invoke(client, layout);
		int[] frameBuffer = new int[765 * 503];
		Pix2D.bind(765, 503, frameBuffer);
		client.imageBackhmid1.plotSprite(160, 516);
		set("frameBuffer", frameBuffer);
		// drawMinimap's work, which in resizable leaves the orbs off the panel for presentGame.
		int[] panel = panel();
		paste(panel, W, H, frameBuffer, 765, 545, 4);
		PixMap vp = new PixMap(wh, client, ww);
		for (int y = 0; y < wh; y++) {
			for (int x = 0; x < ww; x++) {
				vp.data[y * ww + x] = (x / 16 + y / 16) % 2 == 0 ? 0x55703A : 0x4D6634;
			}
		}
		client.areaViewport = vp;
		java.lang.reflect.Method present = Client.class.getDeclaredMethod("presentGame", boolean.class);
		present.setAccessible(true);
		present.invoke(client, false);
		int cw = 280;
		int ch = 230;
		int[] crop = new int[cw * ch];
		for (int y = 0; y < ch; y++) {
			System.arraycopy(vp.data, y * ww + ww - cw, crop, y * cw, cw);
		}
		write(crop, cw, ch, out, SCALE);
		set("layout", Layout.fixed());
	}

	static void paste(int[] src, int sw, int sh, int[] dst, int dw, int x, int y) {
		for (int j = 0; j < sh; j++) {
			System.arraycopy(src, j * sw, dst, (y + j) * dw + x, sw);
		}
	}

	static void write(int[] px, int w, int h, File out, int scale) throws Exception {
		BufferedImage big = new BufferedImage(w * scale, h * scale, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < big.getHeight(); y++) {
			for (int x = 0; x < big.getWidth(); x++) {
				big.setRGB(x, y, px[(y / scale) * w + x / scale]);
			}
		}
		ImageIO.write(big, "png", out);
		System.out.println("wrote " + out);
	}
}
