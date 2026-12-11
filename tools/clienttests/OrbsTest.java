/*
 * Headless test for the status orbs and the Regeneration Meter (Orbs round).
 *
 * WHAT THIS GUARDS. The orbs are meant to be Old School's exactly, and the ways they stop being
 * that are all quiet:
 *
 *   A NUMBER COPIED WRONG. Every position, size, transparency, sprite and the font's advances is
 *   read back out of an Old School cache (DP_OSRS_CACHE, by orbs_cachefacts.py) and held against
 *   StatusOrbs' constants - and the number's text, colour and the empty part of the ball against
 *   client script 449 itself, RUN on a grid of values, not against a formula someone wrote down.
 *
 *   A SPRITE THAT IS NOT THE CACHE'S. Each bundled PNG is hashed against the cache's sprite.
 *
 *   AN ARC THAT IS NOT RUNELITE'S. OrbArc strokes RegenMeterOverlay's Arc2D into a mask and
 *   StatusOrbs lays it into the orbs; the result is held against an Arc2D stroked where RuneLite
 *   strokes it on the orb's container, pixel for pixel (a hand-drawn ring is up to 16 pixels off).
 *
 *   A NUMBER OFF BY A PIXEL. The number and its shadow are held against Old School's layout of
 *   the same digits in the same font (orbs_cachefacts.py), pixel for pixel.
 *
 *   A CLICK THAT WALKS. The orbs are display only. A click on one - over the stone in the fixed
 *   frame, over the scene in resizable - must be taken, never handed to the walk-here under it.
 *
 *   A METER THAT GUESSES. An arc that fills at the right speed from the wrong tick is a tidy lie.
 *   So the clock is fed sessions of ticks - natural heals, a meal, a hit, a Rapid Heal press, a
 *   cape's two, an overheal, a special off a full bar - and must say "not known" until the
 *   changes prove the phase, and the right phase after. The periods and amounts it assumes are
 *   read back out of the content (DP_CONTENT) when it is there.
 */
package jagex2.client.plugin.builtin;

import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

import jagex2.client.Client;
import jagex2.client.Layout;
import jagex2.client.QolSettings;
import jagex2.client.StatusOrbs;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.PluginApi;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.PluginManager;
import jagex2.client.worldmap.MapOrb;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix8;
import jagex2.graphics.PixFont;
import jagex2.io.Jagfile;

public class OrbsTest {

	static int fails;
	static int skips;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String why) {
		System.out.println("  skip " + why);
		skips++;
	}

	public static void main(String[] args) throws Exception {
		System.out.println("1. against the Old School cache");
		cache();
		System.out.println();
		System.out.println("2. the sprites");
		sprites();
		System.out.println();
		System.out.println("3. what an orb shows");
		shows();
		System.out.println();
		System.out.println("4. the switch");
		settings();
		System.out.println();
		System.out.println("5. the clock");
		clock();
		System.out.println();
		System.out.println("6. hitpoints");
		hitpoints();
		System.out.println();
		System.out.println("7. special attack");
		special();
		System.out.println();
		System.out.println("8. the other stats");
		stats();
		System.out.println();
		System.out.println("9. the arc, against RuneLite's");
		arc();
		System.out.println();
		System.out.println("10. in a client: clicks, the switch, the layouts, the meter");
		inAClient();
		System.out.println();
		System.out.println("11. against the content");
		content();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
	}

	// ------------------------------------------------------------------ 1

	/** orbs_cachefacts.py's lines, keyed by their first two words; null without a cache. */
	static Map<String, String[]> facts;

	static Map<String, String[]> facts() throws Exception {
		if (facts != null) {
			return facts;
		}
		File cache = new File(System.getProperty("dp.osrscache", ""));
		if (!new File(cache, "8.flatcache").isFile()) {
			return null;
		}
		String python = System.getProperty("dp.python", "python3");
		File script = new File(System.getProperty("dp.root", "."), "tools/clienttests/orbs_cachefacts.py");
		Process p = new ProcessBuilder(python, "-I", script.getPath(), cache.getPath()).redirectErrorStream(true).start();
		String out = new String(readAll(p.getInputStream()), StandardCharsets.UTF_8);
		if (p.waitFor() != 0) {
			throw new IllegalStateException("orbs_cachefacts.py failed: " + out);
		}
		facts = new HashMap<String, String[]>();
		for (String line : out.split("\r?\n")) {
			String[] w = line.trim().split(" ");
			if (w.length >= 2) {
				String key = w[0] + " " + w[1] + (w[0].equals("script449") ? " " + w[2] : "");
				facts.put(key, w);
			}
		}
		return facts;
	}

	static byte[] readAll(java.io.InputStream in) throws Exception {
		java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
		byte[] buf = new byte[8192];
		for (int n; (n = in.read(buf)) > 0;) {
			out.write(buf, 0, n);
		}
		return out.toByteArray();
	}

	static int num(String[] line, int i) {
		return Integer.parseInt(line[i]);
	}

	static void cache() throws Exception {
		Map<String, String[]> f = facts();
		if (f == null) {
			skip("no Old School cache at " + System.getProperty("dp.osrscache") + " (DP_OSRS_CACHE), so nothing is held against it");
			return;
		}
		// The fixed screen: 548.9 is the minimap's corner, 548.25 the orbs' mount, 548.23 the frame.
		String[] corner = f.get("comp 548.9");
		check(num(corner, 2) == StatusOrbs.ROOT_X && num(corner, 3) == StatusOrbs.ROOT_Y,
			"548.9, the minimap's corner of the fixed screen, is at (" + corner[2] + "," + corner[3] + "): the orbs' root");
		String[] mount = f.get("comp 548.25");
		check(num(mount, 2) == 0 && num(mount, 3) == 0 && num(mount, 6) == 0,
			"548.25, a container at (0,0) in it, is what interface 160 fills");
		String[] frame = f.get("comp 548.23");
		check(num(frame, 7) == 1182 && StatusOrbs.ROOT_X + num(frame, 2) == 545 && StatusOrbs.ROOT_Y + num(frame, 3) == 4
			&& num(frame, 4) == MapOrb.PANEL_WIDE && num(frame, 5) == MapOrb.PANEL_HIGH,
			"Old School's minimap frame (1182) is 172x156 at (545,4) - 377's mapback, same place, same size");
		String[] map = f.get("comp 548.22");
		check(num(map, 2) - num(frame, 2) == 25 && num(map, 3) - num(frame, 3) == 5,
			"and its round map is at (25,5) inside it, as 377's is");
		String[] left = f.get("comp 548.19");
		check(num(left, 7) == 1037 && num(left, 2) == 0 && num(left, 4) == 545 - StatusOrbs.ROOT_X,
			"the 29 pixels of stone left of the frame are Old School's too (1037), where backvmid1 is");

		int[] container = { 7, 18, 26, 34 };
		int[] fill = { 1060, 1063, 1064, 1607 };
		int[] icon = { 1067, 1068, 1069, 1610 };
		for (int o = 0; o < StatusOrbs.COUNT; o++) {
			int c = container[o];
			String[] box = f.get("comp 160." + c);
			check(num(box, 2) == StatusOrbs.ORB_X[o] && num(box, 3) == StatusOrbs.ORB_Y[o]
				&& num(box, 4) == StatusOrbs.ORB_W && num(box, 5) == StatusOrbs.ORB_H,
				StatusOrbs.NAMES[o] + " is 160." + c + ": at (" + box[2] + "," + box[3] + "), " + box[4] + "x" + box[5]);
			String[] fr = f.get("comp 160." + (c + 1));
			check(num(fr, 7) == 1071 && num(fr, 2) == 0 && num(fr, 3) == 0, "  its frame is 1071 at (0,0)");
			String[] text = f.get("comp 160." + (c + 3));
			check(num(text, 6) == 4 && num(text, 2) == StatusOrbs.TEXT_X && num(text, 3) == StatusOrbs.TEXT_Y
				&& num(text, 4) == StatusOrbs.TEXT_W && num(text, 5) == StatusOrbs.TEXT_H,
				"  its number is a text component at (4,16), 23x13");
			String[] ball = f.get("comp 160." + (c + 4));
			check(num(ball, 7) == fill[o] && num(ball, 2) == StatusOrbs.BALL_X && num(ball, 3) == StatusOrbs.BALL_Y
				&& num(ball, 4) == StatusOrbs.BALL && num(ball, 8) == StatusOrbs.FILL_TRANS,
				"  its fill is " + fill[o] + " at (27,4), 26x26, transparency " + ball[8]);
		}
		check(num(f.get("comp 160.17"), 7) == icon[0] && num(f.get("comp 160.25"), 7) == icon[1]
			&& num(f.get("comp 160.33"), 7) == icon[2] && num(f.get("comp 160.42"), 7) == icon[3],
			"the icons are 1067, 1068, 1069 and 1610");
		check(num(f.get("comp 160.15"), 7) == 1059 && num(f.get("comp 160.14"), 4) == StatusOrbs.BALL
			&& num(f.get("comp 160.14"), 2) == StatusOrbs.BALL_X, "the empty ball is 1059, in a 26-wide container on the ball");

		boolean adv = true;
		for (int d = 0; d < 10; d++) {
			adv &= num(f.get("advance " + d), 2) == StatusOrbs.DIGIT_ADVANCE[d];
		}
		check(adv, "the digits' advances are font 494's (p11_full)");

		int seen = 0;
		int wrong = 0;
		String first = null;
		for (String[] line : f.values()) {
			if (!line[0].equals("script449")) {
				continue;
			}
			seen++;
			int v = num(line, 1);
			int m = num(line, 2);
			boolean ok = StatusOrbs.text(v).equals(line[3]) && StatusOrbs.emptyRows(v, m) == num(line, 4)
				&& StatusOrbs.textColour(v, m) == num(line, 5);
			if (!ok) {
				wrong++;
				if (first == null) {
					first = v + "/" + m + ": script says " + line[3] + ", " + line[4] + " rows, "
						+ Integer.toHexString(num(line, 5)) + "; StatusOrbs says " + StatusOrbs.text(v) + ", "
						+ StatusOrbs.emptyRows(v, m) + " rows, " + Integer.toHexString(StatusOrbs.textColour(v, m));
				}
			}
		}
		check(seen > 300 && wrong == 0, "the number, its colour and the empty rows are script 449's, run on " + seen
			+ " values and maxima" + (first == null ? "" : " - " + wrong + " differ, first " + first));

		// The number, pixel for pixel: where Old School puts each glyph and its shadow.
		File title = new File(System.getProperty("dp.engine", ""), "data/pack/client/title");
		if (!title.isFile()) {
			skip("no packed cache (DP_ENGINE), so the number is not held against Old School's");
			return;
		}
		PixFont font = new PixFont(false, new Jagfile(Files.readAllBytes(title.toPath())), "p11_full");
		int numbers = 0;
		String off = null;
		StatusOrbs.clearArcs();
		for (String[] line : f.values()) {
			if (!line[0].equals("number")) {
				continue;
			}
			numbers++;
			int v = num(line, 1);
			int m = num(line, 2);
			int[] with = new int[StatusOrbs.LAYER_W * StatusOrbs.LAYER_H];
			int[] without = new int[with.length];
			int[] vals = { v, 1, 1, 1 };
			int[] maxs = { m, 1, 1, 1 };
			StatusOrbs.render(with, vals, maxs, new int[4], font);
			StatusOrbs.render(without, vals, maxs, new int[4], null);
			StringBuilder rows = new StringBuilder();
			for (int y = 10; y < 34; y++) {
				if (y > 10) {
					rows.append('/');
				}
				for (int x = 0; x < 27; x++) {
					int i = (StatusOrbs.ORB_Y[0] - StatusOrbs.LAYER_Y + y) * StatusOrbs.LAYER_W + StatusOrbs.ORB_X[0] - StatusOrbs.LAYER_X + x;
					int a = with[i];
					rows.append(a == without[i] ? '.' : (a & 0xFFFFFF) == 0 ? 's' : (a & 0xFFFFFF) == StatusOrbs.textColour(v, m) ? 'c' : '?');
				}
			}
			if (!rows.toString().equals(line[3]) && off == null) {
				off = v + "/" + m;
			}
		}
		check(numbers >= 5 && off == null, "the number and its shadow are where Old School draws them, pixel for pixel, for "
			+ numbers + " values" + (off == null ? "" : " - not for " + off));
	}

	// ------------------------------------------------------------------ 2

	static void sprites() throws Exception {
		check(StatusOrbs.load(), "the bundled sprites load (src/main/resources/deathplateau/orbs)");
		Map<String, String[]> f = facts();
		int[] ids = { 1071, 1059, 1060, 1061, 1102, 1067, 1063, 1066, 1068, 1058, 1064, 1065, 1069, 1070, 1607, 1608, 1610 };
		check(ids.length == StatusOrbs.FILES.length, "one file per sprite");
		for (int i = 0; i < StatusOrbs.FILES.length; i++) {
			java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(
				StatusOrbs.class.getResourceAsStream("/deathplateau/orbs/" + StatusOrbs.FILES[i] + ".png"));
			int w = img.getWidth();
			int h = img.getHeight();
			int[] px = img.getRGB(0, 0, w, h, null, 0, w);
			int hash = 0;
			for (int p : px) {
				hash = hash * 31 + ((p >>> 24) == 0 ? 0 : p);
			}
			if (f == null) {
				check(w == (i == 0 ? 57 : 26) && h == (i == 0 ? 34 : 26), StatusOrbs.FILES[i] + ".png is " + w + "x" + h);
				continue;
			}
			String[] s = f.get("sprite " + ids[i]);
			check(num(s, 2) == w && num(s, 3) == h && num(s, 4) == hash,
				StatusOrbs.FILES[i] + ".png is sprite " + ids[i] + " from the cache, pixel for pixel");
		}
	}

	// ------------------------------------------------------------------ 3

	static void shows() throws Exception {
		check(StatusOrbs.textColour(99, 99) == 0x00FF00, "full is green");
		check(StatusOrbs.textColour(110, 99) == 0x00FF00, "boosted past full stays green");
		check(StatusOrbs.textColour(0, 99) == 0xFF0000, "empty is red");
		check(StatusOrbs.textColour(50, 100) == 0xFFFF00, "half is yellow");
		check(StatusOrbs.textColour(31, 70) == 0xFFE100, "prayer 31 of 70 is (255, 255*31/35, 0)");
		check(StatusOrbs.textColour(72, 99) == 0x88FF00, "hitpoints 72 of 99 is (255 - 255*23/49, 255, 0)");
		check(StatusOrbs.emptyRows(0, 99) == 26 && StatusOrbs.emptyRows(99, 99) == 0 && StatusOrbs.emptyRows(150, 99) == 0,
			"the ball is all empty at 0 and none at full and above");
		check(StatusOrbs.emptyRows(50, 100) == 13, "half is 13 rows of 26 empty");
		check(StatusOrbs.text(105).equals("105") && StatusOrbs.text(-3).equals("0"), "an overheal says 105; nothing says 0");
		check(StatusOrbs.VARP_SA_ENERGY == 300 && StatusOrbs.VARP_SA_ATTACK == 301 && StatusOrbs.VARP_OPTION_RUN == 173,
			"special attack is varps 300 and 301, run 173 - content's ids and Old School's");
		check(StatusOrbs.SKILL_HITPOINTS == 3 && StatusOrbs.SKILL_PRAYER == 5, "hitpoints is skill 3, prayer 5");

		// Drawn: a 40-of-99 hitpoints orb shows the empty ball in its top rows and the fill below.
		File title = new File(System.getProperty("dp.engine", ""), "data/pack/client/title");
		PixFont font = title.isFile() ? new PixFont(false, new Jagfile(Files.readAllBytes(title.toPath())), "p11_full") : null;
		int[] layer = new int[StatusOrbs.LAYER_W * StatusOrbs.LAYER_H];
		StatusOrbs.clearArcs();
		check(StatusOrbs.render(layer, new int[] { 40, 70, 100, 0 }, new int[] { 99, 70, 100, 100 }, new int[] { 0, 0, 1, 0 }, font),
			"render draws");
		int bx = StatusOrbs.ORB_X[0] - StatusOrbs.LAYER_X + StatusOrbs.BALL_X + 13;
		int by = StatusOrbs.ORB_Y[0] - StatusOrbs.LAYER_Y + StatusOrbs.BALL_Y;
		int empty = StatusOrbs.emptyRows(40, 99);
		int[] e = sprite(1);
		int[] fill = sprite(2);
		check((layer[(by + 2) * StatusOrbs.LAYER_W + bx] & 0xFFFFFF) == (e[2 * 26 + 13] & 0xFFFFFF),
			"hitpoints at 40 of 99: the top of the ball is the empty sprite");
		// A pixel below the empty rows that the heart does not cover. The fill is laid over the
		// frame (opaque there) at transparency 25, Old School's (src * 231 + dst * 25) >> 8.
		int row = empty + 2;
		int[] heart = sprite(5);
		int col = -1;
		for (int i = 0; i < 26 && col < 0; i++) {
			int u = sprite(0)[(StatusOrbs.BALL_Y + row) * 57 + StatusOrbs.BALL_X + i];
			if (heart[row * 26 + i] == 0 && fill[row * 26 + i] != 0 && u >>> 24 != 0) {
				col = i;
			}
		}
		int under = col < 0 ? 0 : sprite(0)[(StatusOrbs.BALL_Y + row) * 57 + StatusOrbs.BALL_X + col];
		int want = col < 0 ? -1 : StatusOrbs.mix(fill[row * 26 + col] & 0xFFFFFF, under & 0xFFFFFF, 256 - StatusOrbs.FILL_TRANS);
		int got = col < 0 ? -2 : layer[(by + row) * StatusOrbs.LAYER_W + bx - 13 + col] & 0xFFFFFF;
		check(got == want, "and below row " + empty + " it is the fill, at transparency 25 over the frame ("
			+ Integer.toHexString(got) + ", Old School's blend gives " + Integer.toHexString(want) + ")");
		int sx = StatusOrbs.ORB_X[3] - StatusOrbs.LAYER_X + StatusOrbs.BALL_X + 13;
		int sy = StatusOrbs.ORB_Y[3] - StatusOrbs.LAYER_Y + StatusOrbs.BALL_Y + 24;
		check((layer[sy * StatusOrbs.LAYER_W + sx] & 0xFFFFFF) == (e[24 * 26 + 13] & 0xFFFFFF),
			"special attack at 0: empty to the bottom");
		int rx = StatusOrbs.ORB_X[2] - StatusOrbs.LAYER_X + StatusOrbs.BALL_X;
		int ry = StatusOrbs.ORB_Y[2] - StatusOrbs.LAYER_Y + StatusOrbs.BALL_Y;
		int[] runLit = sprite(11);
		int[] runIcon = sprite(13);
		int litPixel = -1;
		for (int i = 0; i < 26 * 26 && litPixel < 0; i++) {
			if (runLit[i] != 0 && runIcon[i] == 0) {
				litPixel = i;
			}
		}
		check((layer[(ry + litPixel / 26) * StatusOrbs.LAYER_W + rx + litPixel % 26] & 0xFFFFFF)
			== StatusOrbs.mix(runLit[litPixel] & 0xFFFFFF, sprite(0)[(StatusOrbs.BALL_Y + litPixel / 26) * 57 + StatusOrbs.BALL_X + litPixel % 26] & 0xFFFFFF, 231),
			"running: run's ball is 1065, the lit one");
		if (font != null) {
			int ink = 0;
			for (int y = StatusOrbs.TEXT_Y; y < StatusOrbs.TEXT_Y + StatusOrbs.TEXT_H; y++) {
				for (int x = StatusOrbs.TEXT_X; x < StatusOrbs.TEXT_X + StatusOrbs.TEXT_W; x++) {
					int p = layer[(StatusOrbs.ORB_Y[0] - StatusOrbs.LAYER_Y + y) * StatusOrbs.LAYER_W + StatusOrbs.ORB_X[0] + x];
					if ((p & 0xFFFFFF) == StatusOrbs.textColour(40, 99)) {
						ink++;
					}
				}
			}
			check(ink > 10, "the number is in the plaque, in its colour (" + ink + " pixels)");
		} else {
			skip("no packed cache (DP_ENGINE), so the number's font is not drawn");
		}
		check(StatusOrbs.orbAt(StatusOrbs.ROOT_X + 2, StatusOrbs.ROOT_Y + 37 + 15) == StatusOrbs.HITPOINTS,
			"a point on the hitpoints plaque, over the stone, is the orb");
		int[] c = StatusOrbs.ballCentre(StatusOrbs.SPECIAL);
		check(StatusOrbs.orbAt(c[0], c[1]) == StatusOrbs.SPECIAL, "the special attack ball is the orb");
		check(StatusOrbs.orbAt(StatusOrbs.ROOT_X + 1, StatusOrbs.ROOT_Y + 37 + 1) == -1,
			"the frame's clear corner is not: the hit is the drawn frame, not its box");
		check(StatusOrbs.orbAt(545 + 98, 4 + 80) == -1, "the middle of the map is no orb");
	}

	/** One of StatusOrbs.FILES as ARGB, 0 where clear. */
	static int[] sprite(int i) throws Exception {
		java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(
			StatusOrbs.class.getResourceAsStream("/deathplateau/orbs/" + StatusOrbs.FILES[i] + ".png"));
		int[] px = img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth());
		for (int k = 0; k < px.length; k++) {
			if ((px[k] >>> 24) == 0) {
				px[k] = 0;
			}
		}
		return px;
	}

	// ------------------------------------------------------------------ 4

	static void settings() {
		check(QolSettings.STATUS_ORBS < QolSettings.PANEL_COUNT, "the switch is listed in the F9 panel");
		check(QolSettings.label(QolSettings.STATUS_ORBS).equals("Status orbs on the minimap"),
			"its row reads \"" + QolSettings.label(QolSettings.STATUS_ORBS) + "\"");
		check(QolSettings.on(QolSettings.STATUS_ORBS), "and the orbs are on by default");
		check(QolSettings.LOGIN_MUSIC == QolSettings.COUNT - 1 && QolSettings.PANEL_COUNT == QolSettings.LOGIN_MUSIC,
			"the login music is still the one switch the panel leaves to the title screen");
		check(QolSettings.PANEL_COUNT + 2 <= 20, "the F9 panel still fits its twenty rows");
	}

	// ------------------------------------------------------------------ 5

	static void clock() {
		RegenClock c = new RegenClock(false, 100, 50);
		check(!c.known() && c.since(5) == -1 && c.until(5) == -1, "a new clock knows nothing");
		c.observe(1000, 100);
		check(!c.known(), "one change is not proof");
		c.observe(1100, 100);
		check(c.known() && c.period() == 100 && c.anchor() == 1100, "two a period apart are");
		check(c.since(1160) == 60 && c.until(1160) == 40, "and it counts from the second: 60 since, 40 to go");
		c.observe(1201, 100);
		check(c.anchor() == 1201, "a beat a tick late (packets batch) is the beat");
		c.observe(1240, 100);
		check(c.known() && c.anchor() == 1201, "a change off the beat does not move a known clock");
		c.reset();
		check(!c.known(), "reset forgets");
		// A lock already forgets the changes it was learned from, so what a reset must forget is a
		// half-learned one: a heal seen, then Rapid Heal pressed, then a heal a period later.
		RegenClock half = new RegenClock(false, 100, 50);
		half.observe(1300, 100);
		half.reset();
		half.observe(1400, 100);
		check(!half.known(), "and the changes before a reset do not count after it");

		c.observe(2000, 100);
		c.observe(2300, 100);
		check(c.known() && c.period() == 100, "three whole periods apart is still the period");
		c.reset();
		c.observe(2000, 100);
		c.observe(2037, 100);
		check(!c.known(), "two changes 37 ticks apart are not a timer");
		c.observe(2137, 100);
		check(c.known() && c.anchor() == 2137, "the change after the odd one is matched with the one it fits");

		c.reset();
		c.observe(3000, 100);
		c.observe(3050, 100);
		check(!c.known(), "the unexpected period on two changes is not enough");
		c.observe(3100, 100);
		check(c.known() && c.period() == 100 && c.anchor() == 3100, "3000 and 3100 fit the expected 100 first");
		// Rapid Heal run dry: the varp says 100, the timer still says 50.
		c.observe(3150, 100);
		check(c.period() == 100, "one change on the half beat is not enough to halve it");
		c.observe(3200, 100);
		c.observe(3250, 100);
		check(c.known() && c.period() == 50 && c.anchor() == 3250,
			"a second is: heals every 50 with the varp saying 100 (prayer run dry leaves the timer at 50)");
		c.check(3301, true);
		check(!c.known(), "and if the 50s stop, the next quiet half beat drops it to be learned again");

		c.reset();
		c.observe(4000, 100);
		c.observe(4100, 100);
		for (int t = 4101; t < 4200; t++) {
			c.check(t, true);
		}
		check(c.known(), "quiet between beats is fine");
		c.check(4201, true);
		check(!c.known(), "a beat that passes with the stat off its base and untouched drops the lock");
		c.observe(4000, 100);
		c.observe(4100, 100);
		c.noise(4200);
		c.check(4201, true);
		check(c.known(), "a beat hidden under a hit says nothing");
		c.check(4301, false);
		check(c.known(), "and at its base the stat has nothing to show, so nothing is proved");

		RegenClock spec = new RegenClock(true, 50);
		spec.observe(500, 50);
		check(spec.known() && spec.anchor() == 500, "a clock that needs no pair takes the first change");
		spec.reset();
		spec.start(600, 50);
		check(spec.known() && spec.until(610) == 40, "a start is the timer starting, not a guess");
		check(RegenClock.whole(199, 100) && RegenClock.whole(201, 100) && !RegenClock.whole(202, 100),
			"a beat may be a tick off, not two");
	}

	// ------------------------------------------------------------------ 6

	static final int SKILLS = 25;

	static int[] levels(int hp, int hpBase) {
		int[] l = new int[SKILLS];
		java.util.Arrays.fill(l, 50);
		l[RegenMeterPlugin.SKILL_HITPOINTS] = hp;
		return l;
	}

	static int[] bases(int hpBase) {
		int[] b = new int[SKILLS];
		java.util.Arrays.fill(b, 50);
		b[RegenMeterPlugin.SKILL_HITPOINTS] = hpBase;
		return b;
	}

	/** A meter with nothing behind it - the step() half needs no client. */
	static RegenMeterPlugin meter() {
		RegenMeterPlugin m = new RegenMeterPlugin();
		m.forget();
		return m;
	}

	/** `ticks` ticks of nothing happening, from `from`; returns the tick after. */
	static int idle(RegenMeterPlugin m, int from, int ticks, int hp, int base, int spec, int heal) {
		for (int i = 0; i < ticks; i++) {
			m.step(from + i, levels(hp, base), bases(base), spec, heal, 0);
		}
		return from + ticks;
	}

	static void hitpoints() {
		RegenMeterPlugin m = meter();
		int t = idle(m, 1000, 30, 40, 99, 1000, 0);
		check(m.hitpointsProgress(0) == -1, "after login, before any heal: no arc");
		t = idle(m, t, 70, 40, 99, 1000, 0);
		m.step(t, levels(41, 99), bases(99), 1000, 0, 0);
		check(m.hitpointsProgress(0) == -1, "one heal: still no arc - a cabbage heals one too");
		t = idle(m, t + 1, 99, 41, 99, 1000, 0);
		m.step(t, levels(42, 99), bases(99), 1000, 0, 0);
		int beat = t;
		check(m.hitpointsProgress(0) == 0, "the second, 100 ticks on: the arc starts from empty");
		t = idle(m, t + 1, 25, 42, 99, 1000, 0);
		double p = m.hitpointsProgress(0);
		check(Math.abs(p - 25 / 100.0) < 1e-9, "25 ticks later it is a quarter round: " + p);
		check(m.hitpointsTicksLeft() == 75, "75 ticks to go: " + m.hitpointsTicksLeft());
		check(RegenMeterPlugin.seconds(75).equals("45s"), "75 ticks is 45s: " + RegenMeterPlugin.seconds(75));

		// A hit: noise, not a beat, and the arc goes on.
		m.step(t, levels(30, 99), bases(99), 1000, 0, 0);
		t = idle(m, t + 1, beat + 100 - t - 1, 30, 99, 1000, 0);
		m.step(t, levels(31, 99), bases(99), 1000, 0, 0);
		check(m.hitpointsProgress(0) == 0 && m.hp.anchor() == t, "a hit between beats leaves the beat where it was");

		// Rapid Heal pressed: the timer restarts on a tick the client cannot see.
		t = idle(m, t + 1, 10, 31, 99, 1000, 0);
		m.step(t, levels(31, 99), bases(99), 1000, 1, 0);
		check(m.hitpointsProgress(0) == -1, "Rapid Heal on: the phase is gone");
		t = idle(m, t + 1, 20, 31, 99, 1000, 1);
		m.step(t, levels(32, 99), bases(99), 1000, 1, 0);
		t = idle(m, t + 1, 49, 32, 99, 1000, 1);
		m.step(t, levels(33, 99), bases(99), 1000, 1, 0);
		check(m.hp.known() && m.hp.period() == 50, "two heals 50 apart with Rapid Heal on: learned, at 50");
		t = idle(m, t + 1, 10, 33, 99, 1000, 1);
		check(Math.abs(m.hitpointsProgress(0) - 10 / 50.0) < 1e-9, "and the arc runs twice as fast");

		// Full: no arc unless asked for.
		m.step(t, levels(99, 99), bases(99), 1000, 1, 0);
		check(m.hitpointsProgress(0) == -1, "at full hitpoints there is no arc");
		m.showWhenFull = true;
		check(m.hitpointsProgress(0) >= 0, "unless \"Show at full hitpoints\" is on");
		m.showWhenFull = false;
		m.showHitpoints = false;
		m.step(t + 1, levels(80, 99), bases(99), 1000, 1, 0);
		check(m.hitpointsProgress(0) == -1, "switched off, no arc");
		m.showHitpoints = true;

		// The cape: two at a time without Rapid Heal.
		RegenMeterPlugin cape = meter();
		t = idle(cape, 1000, 5, 40, 99, 1000, 0);
		cape.step(t, levels(42, 99), bases(99), 1000, 0, 0);
		t = idle(cape, t + 1, 99, 42, 99, 1000, 0);
		cape.step(t, levels(44, 99), bases(99), 1000, 0, 0);
		check(cape.hp.known(), "a Hitpoints cape's two a beat are beats");
		check(!RegenMeterPlugin.naturalHitpoints(40, 42, 99, true), "but two with Rapid Heal on is not health_regen");
		check(RegenMeterPlugin.naturalHitpoints(98, 99, 99, false) && !RegenMeterPlugin.naturalHitpoints(98, 100, 99, false),
			"a heal stops at base");

		// The regen bracelet: double, on top of the cape or Rapid Heal.
		check(RegenMeterPlugin.naturalHitpoints(40, 42, 99, true, true), "a regen bracelet's two a beat with Rapid Heal on");
		check(RegenMeterPlugin.naturalHitpoints(40, 44, 99, false, true) && !RegenMeterPlugin.naturalHitpoints(40, 44, 99, false),
			"and four with the cape, which is not health_regen without the bracelet");
		check(!RegenMeterPlugin.naturalHitpoints(40, 44, 99, true, true) && !RegenMeterPlugin.naturalHitpoints(40, 43, 99, false, true),
			"but not four with Rapid Heal on, and never three short of base");
		check(RegenMeterPlugin.naturalHitpoints(96, 99, 99, false, true) && !RegenMeterPlugin.naturalHitpoints(97, 100, 99, false, true),
			"three is the bracelet and cape stopping at base, and the heal never passes it");
		check(RegenMeterPlugin.naturalHitpoints(40, 41, 99, false, true), "one still counts, as a free world's bracelet does nothing");
		RegenMeterPlugin bracelet = meter();
		bracelet.regenBracelet = true;
		t = idle(bracelet, 1000, 5, 40, 99, 1000, 1);
		bracelet.step(t, levels(42, 99), bases(99), 1000, 1, 0);
		t = idle(bracelet, t + 1, 49, 42, 99, 1000, 1);
		bracelet.step(t, levels(44, 99), bases(99), 1000, 1, 0);
		check(bracelet.hp.known(), "a regen bracelet's two a beat under Rapid Heal are beats");

		// Above base: the drain.
		RegenMeterPlugin brew = meter();
		t = idle(brew, 1000, 5, 110, 99, 1000, 0);
		brew.step(t, levels(109, 99), bases(99), 1000, 0, 0);
		t = idle(brew, t + 1, 99, 109, 99, 1000, 0);
		brew.step(t, levels(108, 99), bases(99), 1000, 0, 0);
		t = idle(brew, t + 1, 30, 108, 99, 1000, 0);
		double down = brew.hitpointsProgress(0);
		check(brew.hp.known() && Math.abs(down - 0.7) < 1e-9, "over base the arc runs DOWN to the point lost: " + down);

		// A level: base and level both up one is not a heal.
		RegenMeterPlugin lvl = meter();
		t = idle(lvl, 1000, 5, 40, 98, 1000, 0);
		int[] up = levels(41, 99);
		lvl.step(t, up, bases(99), 1000, 0, 0);
		t = idle(lvl, t + 1, 99, 41, 99, 1000, 0);
		lvl.step(t, levels(42, 99), bases(99), 1000, 0, 0);
		check(!lvl.hp.known(), "a hitpoints level gained is not counted as a heal");

		// Lunar Dream's own heal every 50 cannot move a known beat.
		RegenMeterPlugin dream = meter();
		t = idle(dream, 1000, 5, 40, 99, 1000, 0);
		dream.step(t, levels(41, 99), bases(99), 1000, 0, 0);
		int first = t;
		t = idle(dream, t + 1, 99, 41, 99, 1000, 0);
		dream.step(t, levels(42, 99), bases(99), 1000, 0, 0);
		int hp = 42;
		for (int i = 1; i <= 6; i++) {
			// a dream heal 25 ticks after each beat and 75 after (50 apart), plus the beat itself
			t = idle(dream, t + 1, 24, hp, 99, 1000, 0);
			dream.step(t, levels(++hp, 99), bases(99), 1000, 0, 0);
			t = idle(dream, t + 1, 49, hp, 99, 1000, 0);
			dream.step(t, levels(++hp, 99), bases(99), 1000, 0, 0);
			t = idle(dream, t + 1, 24, hp, 99, 1000, 0);
			dream.step(t, levels(++hp, 99), bases(99), 1000, 0, 0);
		}
		check(dream.hp.known() && (dream.hp.anchor() - first) % 100 == 0,
			"Lunar Dream's heals between the beats leave the beat where it is");
	}

	// ------------------------------------------------------------------ 7

	static void special() {
		RegenMeterPlugin m = meter();
		int t = idle(m, 1000, 10, 99, 99, 1000, 0);
		check(m.specialProgress(0) == -1, "a full bar: no arc, the timer is not running");
		m.step(t, levels(99, 99), bases(99), 750, 0, 0);
		check(m.spec.known() && m.specialProgress(0) == 0, "a special off a full bar starts the timer that tick");
		int start = t;
		t = idle(m, t + 1, 20, 99, 99, 750, 0);
		check(Math.abs(m.specialProgress(0) - 20 / 50.0) < 1e-9 && m.specialTicksLeft() == 30,
			"20 ticks on: 40% round, 30 to go");
		m.step(t, levels(99, 99), bases(99), 500, 0, 0);
		check(m.spec.known() && m.spec.anchor() == start, "a second special below full does not restart it");
		t = idle(m, t + 1, start + 50 - t - 1, 99, 99, 500, 0);
		m.step(t, levels(99, 99), bases(99), 600, 0, 0);
		check(m.spec.anchor() == t && t == start + 50, "the tenth back on the beat");
		t = idle(m, t + 1, 49, 99, 99, 600, 0);
		m.step(t, levels(99, 99), bases(99), 700, 0, 0);
		t = idle(m, t + 1, 49, 99, 99, 700, 0);
		m.step(t, levels(99, 99), bases(99), 1000, 0, 0);
		check(!m.spec.known() && m.specialProgress(0) == -1, "full again (a reset): no timer, no arc");

		RegenMeterPlugin login = meter();
		t = idle(login, 1000, 10, 99, 99, 300, 0);
		check(login.specialProgress(0) == -1, "logged in below full: the server's start was its own tick, so unknown");
		login.step(t, levels(99, 99), bases(99), 400, 0, 0);
		check(login.spec.known() && login.specialProgress(0) == 0, "the first tenth back is the beat");
		t = idle(login, t + 1, 52, 99, 99, 400, 0);
		check(!login.spec.known(), "a beat that never came (nothing else touched the bar) drops it");
		login.showSpecial = false;
		check(login.specialProgress(0) == -1, "switched off, no arc");
	}

	// ------------------------------------------------------------------ 8

	static void stats() {
		RegenMeterPlugin m = meter();
		int[] base = bases(99);
		int[] lv = levels(99, 99);
		lv[0] = 60; // attack boosted over 50
		m.step(1000, lv.clone(), base, 1000, 0, 0);
		lv[0] = 59;
		m.step(1001, lv.clone(), base, 1000, 0, 0);
		int t = 1002;
		for (; t < 1101; t++) {
			m.step(t, lv.clone(), base, 1000, 0, 0);
		}
		lv[0] = 58;
		m.step(t, lv.clone(), base, 1000, 0, 0);
		check(m.boost.known() && m.statTicksLeft() == 100, "a boost wearing off a point a minute is learned: " + m.statTicksLeft());
		m.step(t + 1, lv.clone(), base, 1000, 0, 1);
		check(m.boost.known(), "Rapid Restore restarts stat_regen, not the boost timer");
		lv[0] = 50;
		m.step(t + 2, lv.clone(), base, 1000, 0, 1);
		check(m.statTicksLeft() == -1, "nothing boosted or drained: nothing to count");
	}


	// ------------------------------------------------------------------ 9

	static void arc() {
		check(RegenMeterPlugin.HITPOINTS_COLOUR == 0xFF0700, "the hitpoints arc is RuneLite's brighter(0x9B0703): "
			+ Integer.toHexString(RegenMeterPlugin.HITPOINTS_COLOUR));
		check(RegenMeterPlugin.SPECIAL_COLOUR == 0x00D0FF, "the special attack arc is RuneLite's brighter(0x1E95B0): "
			+ Integer.toHexString(RegenMeterPlugin.SPECIAL_COLOUR));
		// RegenMeterOverlay.renderRegen, on a container at the hitpoints orb's place: an Arc2D of 26
		// at bounds.x + 27, bounds.y + (34 / 2 - 13), from 90 degrees for -360 * percent, OPEN,
		// stroked BasicStroke(2, CAP_BUTT, JOIN_MITER) with STROKE_PURE and no antialiasing.
		double[] parts = { 0.01, 0.1, 0.25, 0.37, 0.5, 0.6, 0.75, 0.9, 0.99, 0.999, 1.0 };
		int worst = 0;
		String where = "";
		for (double part : parts) {
			BufferedImage img = new BufferedImage(StatusOrbs.LAYER_W, StatusOrbs.LAYER_H, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = img.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
			int bx = StatusOrbs.ORB_X[0] - StatusOrbs.LAYER_X;
			int by = StatusOrbs.ORB_Y[0] - StatusOrbs.LAYER_Y;
			Arc2D.Double a = new Arc2D.Double(bx + 27, by + (StatusOrbs.ORB_H / 2 - 26D / 2), 26D, 26D, 90.d, -360.d * part, Arc2D.OPEN);
			g.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
			g.setColor(java.awt.Color.WHITE);
			g.draw(a);
			g.dispose();
			int[] layer = new int[StatusOrbs.LAYER_W * StatusOrbs.LAYER_H];
			StatusOrbs.clearArcs();
			StatusOrbs.setArc(StatusOrbs.HITPOINTS, part, jagex2.client.plugin.OrbArc.mask(part), 0xFFFFFF);
			StatusOrbs.render(layer, new int[] { 1, 1, 1, 1 }, new int[] { 1, 1, 1, 1 }, new int[4], null);
			int differ = 0;
			for (int y = by - 2; y < by + StatusOrbs.ORB_H + 2; y++) {
				for (int x = bx + 20; x < bx + StatusOrbs.ORB_W; x++) {
					if (y < 0 || y >= StatusOrbs.LAYER_H) {
						continue;
					}
					boolean java2d = (img.getRGB(x, y) >>> 24) != 0;
					boolean ours = layer[y * StatusOrbs.LAYER_W + x] == 0xFFFFFFFF;
					if (java2d != ours) {
						differ++;
						where = part + " at (" + x + "," + y + ")";
					}
				}
			}
			worst = Math.max(worst, differ);
		}
		StatusOrbs.clearArcs();
		check(worst == 0, "the arc is RuneLite's Arc2D stroke, pixel for pixel, at " + parts.length
			+ " points round (" + worst + " differ" + (worst == 0 ? "" : ", e.g. " + where) + ")");
		StatusOrbs.setArc(StatusOrbs.SPECIAL, 0, jagex2.client.plugin.OrbArc.mask(0), 0xFF);
		check(jagex2.client.plugin.OrbArc.mask(0) == null && StatusOrbs.arcPart(StatusOrbs.SPECIAL) <= 0, "an arc at 0 is none");
		StatusOrbs.clearArcs();
	}

	// ------------------------------------------------------------------ 10

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		File title = new File(System.getProperty("dp.engine", ""), "data/pack/client/title");
		if (title.isFile()) {
			client.fontPlain11 = new PixFont(false, new Jagfile(Files.readAllBytes(title.toPath())), "p11_full");
		}
		java.lang.reflect.Method render = Client.class.getDeclaredMethod("renderStatusOrbs");
		render.setAccessible(true);
		client.skillLevel[3] = 40;
		client.skillBaseLevel[3] = 99;
		client.skillLevel[5] = 70;
		client.skillBaseLevel[5] = 70;
		client.runenergy = 100;
		client.varps[StatusOrbs.VARP_SA_ENERGY] = 0;
		render.invoke(client);
		check(StatusOrbs.onScreen, "renderStatusOrbs puts them on the screen");
		// What the client hands them: each value from its own place, each state from its own varp.
		java.lang.reflect.Field layerField = Client.class.getDeclaredField("statusOrbLayer");
		layerField.setAccessible(true);
		client.skillLevel[3] = 72;
		client.skillLevel[5] = 31;
		client.runenergy = 58;
		client.varps[StatusOrbs.VARP_SA_ENERGY] = 730;
		client.varps[StatusOrbs.VARP_OPTION_RUN] = 1;
		client.varps[StatusOrbs.VARP_SA_ATTACK] = 1;
		render.invoke(client);
		int[] want = new int[StatusOrbs.LAYER_W * StatusOrbs.LAYER_H];
		StatusOrbs.render(want, new int[] { 72, 31, 58, 73 }, new int[] { 99, 70, 100, 100 }, new int[] { 0, 0, 1, 1 }, client.fontPlain11);
		check(java.util.Arrays.equals(want, (int[]) layerField.get(client)),
			"the client draws hitpoints 72/99 and prayer 31/70 from the skills, run 58 lit from runenergy and varp 173,"
				+ " special 73 lit from varps 300 and 301");
		client.varps[StatusOrbs.VARP_OPTION_RUN] = 0;
		client.varps[StatusOrbs.VARP_SA_ATTACK] = 0;
		render.invoke(client);
		StatusOrbs.render(want, new int[] { 72, 31, 58, 73 }, new int[] { 99, 70, 100, 100 }, new int[4], client.fontPlain11);
		check(java.util.Arrays.equals(want, (int[]) layerField.get(client)), "and walking with the bar off, neither lit");
		client.skillLevel[3] = 40;
		client.skillLevel[5] = 70;
		client.runenergy = 100;
		client.varps[StatusOrbs.VARP_SA_ENERGY] = 0;
		render.invoke(client);

		java.lang.reflect.Method input = Client.class.getMethod("handleMinimapInput");
		for (int o = 0; o < StatusOrbs.COUNT; o++) {
			int[] c = StatusOrbs.ballCentre(o);
			int[][] at = { c, { StatusOrbs.ROOT_X + StatusOrbs.ORB_X[o] + 8, StatusOrbs.ROOT_Y + StatusOrbs.ORB_Y[o] + 20 } };
			for (int p = 0; p < at.length; p++) {
				for (int button = 1; button <= 2; button++) {
					client.mouseClickButton = button;
					client.mouseClickX = at[p][0];
					client.mouseClickY = at[p][1];
					String threw = null;
					try {
						input.invoke(client);
					} catch (java.lang.reflect.InvocationTargetException e) {
						threw = String.valueOf(e.getCause());
					}
					check(threw == null && client.mouseClickButton == 0,
						(button == 1 ? "a click" : "a right-click") + " on " + StatusOrbs.NAMES[o] + "'s " + (p == 0 ? "ball" : "number")
							+ " is taken, not walked" + (threw == null ? "" : " (it reached the walk code: " + threw + ")"));
				}
			}
		}
		client.mouseClickButton = 1;
		client.mouseClickX = StatusOrbs.ROOT_X + 3;
		client.mouseClickY = StatusOrbs.ROOT_Y + 3;
		check(StatusOrbs.orbAt(client.mouseClickX, client.mouseClickY) == -1, "the stone above them is no orb");
		input.invoke(client);
		check(client.mouseClickButton == 1, "and a click there is left alone");

		// The fixed frame: the panel gets the orbs' right-hand part, at Old School's offset.
		java.lang.reflect.Method draw = Client.class.getDeclaredMethod("drawStatusOrbs");
		draw.setAccessible(true);
		int[] px = new int[MapOrb.PANEL_WIDE * MapOrb.PANEL_HIGH];
		jagex2.graphics.Pix2D.bind(MapOrb.PANEL_WIDE, MapOrb.PANEL_HIGH, px);
		draw.invoke(client);
		int painted = 0;
		for (int o = 0; o < StatusOrbs.COUNT; o++) {
			int[] c = StatusOrbs.ballCentre(o);
			if (c[0] - 545 >= 0 && px[(c[1] - 4) * MapOrb.PANEL_WIDE + c[0] - 545] != 0) {
				painted++;
			}
		}
		check(painted == StatusOrbs.COUNT, "on the minimap panel each ball is drawn (" + painted + "); the plaques hang off its left onto the stone");
		java.util.Arrays.fill(px, 0);
		QolSettings.toggle(QolSettings.STATUS_ORBS);
		try {
			render.invoke(client);
			draw.invoke(client);
			int left = 0;
			for (int p : px) {
				if (p != 0) {
					left++;
				}
			}
			check(left == 0 && !StatusOrbs.onScreen, "and nothing at all with the switch off (" + left + " pixels)");
			client.mouseClickButton = 1;
			int[] c = StatusOrbs.ballCentre(StatusOrbs.HITPOINTS);
			client.mouseClickX = c[0];
			client.mouseClickY = c[1];
			input.invoke(client);
			check(client.mouseClickButton == 1, "and a switched-off orb takes no clicks");
		} finally {
			QolSettings.toggle(QolSettings.STATUS_ORBS);
		}
		render.invoke(client);

		String source = read(new File(System.getProperty("dp.root", "."), "src/main/java/jagex2/client/Client.java"));
		int minimap = source.indexOf("public void drawMinimap() {");
		int first = source.indexOf("this.renderStatusOrbs();", minimap);
		int hidden = source.indexOf("this.drawStatusOrbs();", minimap);
		int hiddenEnd = source.indexOf("return;", minimap);
		int shown = source.indexOf("this.drawStatusOrbs();", hiddenEnd);
		int layer = source.indexOf("jagex2.client.plugin.Overlay.LAYER_MINIMAP", minimap);
		check(minimap > 0 && first > minimap && first < hidden, "drawMinimap renders the orbs first");
		check(hidden > minimap && hidden < hiddenEnd, "and draws them with the map blacked out too");
		check(shown > hiddenEnd && shown < layer, "and with the map shown, before the plugins' minimap layer");
		int strip = source.indexOf("this.drawStatusOrbsOnStrip();");
		check(strip > 0 && source.indexOf("this.areaBackmid1.draw(160, 516", strip) - strip < 120,
			"the strip above the tabs gets the special attack orb's bottom rows before it is put up");
		int frame = source.indexOf("this.drawStatusOrbsOnFrame();");
		check(frame > 0 && source.lastIndexOf("this.areaMapback.draw(4, MAP_X, super.graphics);", frame) > frame - 120,
			"and the stone left of the minimap gets its part every frame, after the minimap");

		// Resizable: off the panel, over the scene, and still the minimap's to click.
		Layout layout = Layout.resizable(Layout.CLASSIC, 1000, 700);
		int k = layout.scale / 100;
		int[] c = { StatusOrbs.ROOT_X + StatusOrbs.ORB_X[StatusOrbs.PRAYER] + 8, StatusOrbs.ROOT_Y + StatusOrbs.ORB_Y[StatusOrbs.PRAYER] + 20 };
		int wx = layout.panelScreenX(Layout.MINIMAP) + (c[0] - layout.panelFixedX(Layout.MINIMAP)) * k;
		int wy = layout.panelScreenY(Layout.MINIMAP) + (c[1] - layout.panelFixedY(Layout.MINIMAP)) * k;
		check(wx < layout.panelScreenX(Layout.MINIMAP), "in resizable the prayer orb's plaque is left of the minimap panel, over the scene");
		check(layout.areaAt(wx, wy) == Layout.MINIMAP && layout.mapX(wx, wy, Layout.ANY) == c[0]
			&& layout.mapY(wx, wy, Layout.ANY) == c[1],
			"and a point on it is the minimap's, at the fixed-frame point it is drawn from - so the click is taken there too");
		check(layout.areaAt(wx - 20 * k, wy) == Layout.VIEWPORT, "the scene beside it is still the scene");
		int bottom = layout.panelScreenY(Layout.MINIMAP)
			+ (StatusOrbs.ROOT_Y + StatusOrbs.ORB_Y[3] + StatusOrbs.ORB_H - layout.panelFixedY(Layout.MINIMAP)) * k;
		boolean clear = true;
		for (int mode = Layout.CLASSIC; mode <= Layout.MODERN; mode++) {
			int[][] sizes = { { 765, 503 }, { 1000, 700 }, { 1920, 1080 }, { 1530, 1006 }, { 2560, 1440 }, { 3840, 2160 } };
			for (int[] s : sizes) {
				for (int scale : Layout.SCALES) {
					Layout l = Layout.resizable(mode, s[0], s[1], scale);
					int kk = l.scale / 100;
					int left = l.panelScreenX(Layout.MINIMAP) + (StatusOrbs.ROOT_X - l.panelFixedX(Layout.MINIMAP)) * kk;
					int low = l.panelScreenY(Layout.MINIMAP)
						+ (StatusOrbs.ROOT_Y + StatusOrbs.ORB_Y[3] + StatusOrbs.ORB_H - l.panelFixedY(Layout.MINIMAP)) * kk;
					int column = Math.min(l.panelScreenY(Layout.TABS_TOP), l.panelScreenY(Layout.SIDEBAR));
					if (left < 0 || low > column) {
						clear = false;
						System.out.println("         " + s[0] + "x" + s[1] + " at " + l.scale + "%: left " + left + ", bottom " + low + ", column " + column);
					}
				}
			}
		}
		check(clear && bottom > 0, "in both resizable layouts, at every size and HUD scale, the orbs are inside the window and clear of the side column");
		check(Layout.fit(200, 1530, 991) == 100 && Layout.fit(200, 1530, 994) == 200,
			"fit leaves 200% to a window tall enough for the orbs under the minimap as well as the column");

		PluginManager manager = new PluginManager(client, null, null, null);
		client.plugins = manager;
		manager.reload();
		java.lang.reflect.Field f = PluginManager.class.getDeclaredField("ctx");
		f.setAccessible(true);
		PluginContext ctx = (PluginContext) f.get(manager);
		int[] orb = ctx.getStatusOrb(PluginContext.ORB_SPECIAL);
		int[] sc = StatusOrbs.ballCentre(StatusOrbs.SPECIAL);
		check(orb != null && orb[0] == sc[0] - 545 && orb[1] == sc[1] - 4 && orb[2] == 13,
			"ctx.getStatusOrb says where the special attack ball is, in the minimap panel's coordinates");
		check(ctx.getStatusOrb(-1) == null && ctx.getStatusOrb(4) == null, "and nothing for an orb that is not one");
		client.varps[StatusOrbs.VARP_SA_ENERGY] = 730;
		check(ctx.getSpecialAttackEnergy() == 730, "ctx.getSpecialAttackEnergy reads varp 300");

		RegenMeterPlugin meter = null;
		PluginManager.Entry entry = null;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("regen-meter")) {
				entry = e;
				java.lang.reflect.Field pf = PluginManager.Entry.class.getDeclaredField("plugin");
				pf.setAccessible(true);
				meter = (RegenMeterPlugin) pf.get(e);
			}
		}
		check(meter != null, "the Regeneration Meter is a built-in plugin");
		if (meter == null) {
			return;
		}
		PluginDescriptor d = RegenMeterPlugin.class.getAnnotation(PluginDescriptor.class);
		check(!d.enabledByDefault() && !meter.isRunning(), "off by default, like every addition");
		manager.setEnabled(entry, true);
		check(meter.isRunning(), "and it starts when switched on");
		check(PluginApi.supports(d.apiLevel()) && d.apiLevel() >= 20, "at an API level this client has: " + d.apiLevel());
		String words = (d.name() + " " + d.description()).toLowerCase();
		for (java.lang.reflect.Field cf : RegenMeterPlugin.class.getFields()) {
			jagex2.client.plugin.ConfigItem item = cf.getAnnotation(jagex2.client.plugin.ConfigItem.class);
			if (item != null) {
				words += " " + item.name().toLowerCase() + " " + item.description().toLowerCase();
				check(!item.colour(), "no colour setting (" + item.name() + "): RuneLite's arcs have fixed colours");
			}
		}
		check(!words.matches(".*\\b(bot|bots|sim|sims|ai|automat\\w*)\\b.*"), "its words say nothing about bots or automation");

		// The arcs: learned, then handed to the client with RuneLite's colours.
		meter.forget();
		int t = 1000;
		meter.step(t, levels(40, 99), bases(99), 1000, 0, 0);
		meter.step(t + 1, levels(41, 99), bases(99), 1000, 0, 0);
		for (t = t + 2; t < 1101; t++) {
			meter.step(t, levels(41, 99), bases(99), 1000, 0, 0);
		}
		meter.step(t, levels(42, 99), bases(99), 1000, 0, 0);
		meter.step(t + 1, levels(42, 99), bases(99), 600, 0, 0);
		java.lang.reflect.Method arcs = RegenMeterPlugin.class.getDeclaredMethod("arcs");
		arcs.setAccessible(true);
		meter.tickAt = System.nanoTime();
		arcs.invoke(meter);
		check(StatusOrbs.arcPart(StatusOrbs.HITPOINTS) > 0 && StatusOrbs.arcPart(StatusOrbs.SPECIAL) > 0,
			"once learned, the meter hands the client both arcs: " + StatusOrbs.arcPart(StatusOrbs.HITPOINTS) + ", "
				+ StatusOrbs.arcPart(StatusOrbs.SPECIAL));
		check(StatusOrbs.arcPart(StatusOrbs.PRAYER) <= 0 && StatusOrbs.arcPart(StatusOrbs.RUN) <= 0, "and none for prayer or run");
		meter.boxes();
		check(!hasBox(meter, meter.hpBox) && !hasBox(meter, meter.specBox), "with the orbs on, the arcs are on them and there are no boxes");
		QolSettings.toggle(QolSettings.STATUS_ORBS);
		try {
			check(ctx.getStatusOrb(PluginContext.ORB_HITPOINTS) == null, "with the orbs off, ctx.getStatusOrb says so");
			meter.boxes();
			check(hasBox(meter, meter.hpBox) && meter.hpBox.getText().equals("60s"),
				"and the hitpoints box takes over: " + meter.hpBox.getText());
			check(hasBox(meter, meter.specBox) && meter.specBox.getText().equals("30s"),
				"and the special attack box: " + meter.specBox.getText());
			meter.infoBoxes = false;
			meter.boxes();
			check(!hasBox(meter, meter.hpBox) && !hasBox(meter, meter.specBox), "unless the boxes are switched off too");
			meter.infoBoxes = true;
		} finally {
			QolSettings.toggle(QolSettings.STATUS_ORBS);
		}
		check(!hasBox(meter, meter.statBox), "the stat box is off unless asked for");
		manager.setEnabled(entry, false);
		check(StatusOrbs.arcPart(StatusOrbs.HITPOINTS) <= 0 && StatusOrbs.arcPart(StatusOrbs.SPECIAL) <= 0,
			"switching the meter off takes its arcs away");
	}

	static boolean hasBox(RegenMeterPlugin meter, InfoBox box) {
		try {
			java.lang.reflect.Method m = jagex2.client.plugin.Plugin.class.getDeclaredMethod("hasInfoBox", InfoBox.class);
			m.setAccessible(true);
			return ((Boolean) m.invoke(meter, box)).booleanValue();
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	// ------------------------------------------------------------------ 11

	static void content() throws Exception {
		File content = new File(System.getProperty("dp.content", ""));
		File varps = new File(content, "pack/varp.pack");
		if (!varps.isFile()) {
			skip("no content at " + content + " (DP_CONTENT), so the ids and timings are not checked against it");
			return;
		}
		String pack = read(varps);
		check(pack.contains("\n" + StatusOrbs.VARP_SA_ENERGY + "=sa_energy\n"),
			"varp " + StatusOrbs.VARP_SA_ENERGY + " is sa_energy in pack/varp.pack");
		check(pack.contains("\n" + StatusOrbs.VARP_OPTION_RUN + "=option_run\n"),
			"varp " + StatusOrbs.VARP_OPTION_RUN + " is option_run");
		check(pack.contains("\n" + StatusOrbs.VARP_SA_ATTACK + "=sa_attack\n"),
			"varp " + StatusOrbs.VARP_SA_ATTACK + " is sa_attack, the bar switched on");
		check(pack.contains("\n" + RegenMeterPlugin.VARP_RAPID_RESTORE + "=prayer6\n")
			&& pack.contains("\n" + RegenMeterPlugin.VARP_RAPID_HEAL + "=prayer7\n"),
			"varps " + RegenMeterPlugin.VARP_RAPID_RESTORE + " and " + RegenMeterPlugin.VARP_RAPID_HEAL
				+ " are prayer6 (Rapid Restore) and prayer7 (Rapid Heal)");
		String all = read(new File(content, "scripts/_unpack/377/all.varp"));
		for (String name : new String[] { "sa_energy", "sa_attack", "option_run", "prayer6", "prayer7" }) {
			int at = all.indexOf("[" + name + "]");
			int end = at < 0 ? -1 : all.indexOf("\n[", at + 1);
			check(at >= 0 && all.substring(at, end < 0 ? all.length() : end).contains("transmit=yes"),
				name + " is transmit=yes, so the client is sent it");
		}
		int poison = all.indexOf("[poison]");
		int poisonEnd = all.indexOf("\n[", poison + 1);
		check(poison >= 0 && !all.substring(poison, poisonEnd).contains("transmit=yes"),
			"poison is NOT sent to the client, which is why the hitpoints orb never turns green");
		String stat = read(new File(content, "scripts/player/scripts/stat.rs2"));
		check(stat.contains("[timer,health_regen]") && stat.contains("stat_heal(hitpoints, 1, 0);")
			&& stat.contains("stat_heal(hitpoints, 2, 0);") && stat.contains("stat_sub(hitpoints, 1, 0);"),
			"health_regen heals 1, 2 with the cape, and drains 1 over base");
		String objs = read(new File(content, "pack/obj.pack"));
		String jewellery = read(new File(content, "scripts/general/scripts/enchanted_jewellry/osrs_enchanted_jewellery.rs2"));
		check(objs.contains("\n" + RegenMeterPlugin.REGEN_BRACELET + "=regen_bracelet\n") && stat.contains("~regen_bracelet_heal")
			&& jewellery.contains("[proc,regen_bracelet_heal]") && jewellery.contains("return(2);")
			&& stat.contains("$heal = multiply($heal, 2);"),
			"obj " + RegenMeterPlugin.REGEN_BRACELET + " is the regen bracelet, which doubles health_regen's heal, cape and all");
		String login = read(new File(content, "scripts/login_logout/scripts/login.rs2"));
		check(login.contains("settimer(health_regen, 100);") && login.contains("settimer(stat_regen, 100);")
			&& login.contains("settimer(stat_boost_restore, 100);"), "the three stat timers start at login, 100 ticks");
		String heal = read(new File(content, "scripts/skill_prayer/scripts/prayers/rapidheal.rs2"));
		check(heal.contains("settimer(health_regen, 50);") && heal.contains("settimer(health_regen, 100);"),
			"Rapid Heal restarts health_regen at 50, and off again at 100");
		String restore = read(new File(content, "scripts/skill_prayer/scripts/prayers/rapidrestore.rs2"));
		check(restore.contains("settimer(stat_regen, 50);") && restore.contains("%prayer6"),
			"Rapid Restore (prayer6) restarts stat_regen at 50");
		String constants = read(new File(content, "scripts/skill_combat/configs/combat.constant"));
		check(constants.contains("^sa_regen_interval = " + RegenMeterPlugin.SPEC_PERIOD)
			&& constants.contains("^sa_regen_amount = " + RegenMeterPlugin.SPEC_STEP)
			&& constants.contains("^sa_max_energy = " + RegenMeterPlugin.SPEC_MAX),
			"the special attack bar: 100 every 50 ticks, up to 1000");
		String spec = read(new File(content, "scripts/skill_combat/scripts/player/specwep.rs2"));
		int set = spec.indexOf("[proc,set_sa_vars]");
		check(set >= 0 && spec.indexOf("if (%sa_energy = ^sa_max_energy) {", set) > set
			&& spec.indexOf("settimer(sa_regen", set) > set,
			"a special off a full bar is where the timer starts (set_sa_vars)");
	}

	static String read(File f) throws Exception {
		return f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n") : "";
	}
}
