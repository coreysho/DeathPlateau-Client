// THE SEE-THROUGH BYTE (DeathPlateau-Bugs#131). With the GPU plugin on, the client leaves the viewport
// as GpuHost.HOLE (0xFF000000) and the presenter shows the GPU's scene wherever a pixel's top byte is
// set, by that much: 255 is all scene, 0 is all client. Every translucent draw keeps the share of the
// scene that shows through it (Pix2D.seeThrough). This asks, of every translucent blend the client has:
//
//   - OVER AN ORDINARY PIXEL (top byte 0, which is every pixel with the plugin off) the colour is
//     exactly what the blend always gave, and the top byte stays 0 - so software drawing is unchanged.
//     That includes reds of 128 and up, where Pix32.transPlot and PixFont's translucent letters used
//     to sign-extend a top byte of 0xFF into the frame - harmless in software, a hole for the GPU;
//   - OVER A HOLE the colour is the draw's own share alone (its colour times alpha) and the top byte
//     is the share of the scene left showing, 255 * (256 - alpha) / 256;
//   - an overlay's colours lose any top byte: java.awt.Color.getRGB() sets it, and a plugin passing
//     one straight in would otherwise punch a hole in the picture.
//
// Run by tools/clienttests/run_seethroughtest.py.
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Random;

import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix32;
import jagex2.graphics.PixFont;

public class SeeThroughTest {

	static final int HOLE = 0xFF000000;
	static int ok;
	static int bad;

	interface Blend {
		/** The blend of colour at alpha over one pixel `under`, as the client draws it. */
		int over(int under, int colour, int alpha) throws Exception;
	}

	public static void main(String[] args) throws Exception {
		final int[] px = new int[16 * 16];
		Pix2D.bind(16, 16, px);

		run("Pix2D.fillRectTrans", new Blend() {
			public int over(int under, int colour, int alpha) {
				px[17] = under;
				Pix2D.fillRectTrans(colour, 1, 1, 1, alpha, 1);
				return px[17];
			}
		}, MIX);
		run("Pix2D.hlineTrans", new Blend() {
			public int over(int under, int colour, int alpha) {
				px[17] = under;
				Pix2D.hlineTrans(1, 1, 1, alpha, colour);
				return px[17];
			}
		}, MIX);
		run("Pix2D.vlineTrans", new Blend() {
			public int over(int under, int colour, int alpha) {
				px[17] = under;
				Pix2D.vlineTrans(1, 1, colour, 1, alpha);
				return px[17];
			}
		}, MIX);
		final Pix32 sprite = new Pix32(1, 1);
		run("Pix32.transPlot (translucent sprites)", new Blend() {
			public int over(int under, int colour, int alpha) {
				int[] dst = { under };
				sprite.transPlot(1, 0, 0, 0, 0, alpha, 0, 1, dst, new int[] { colour == 0 ? 1 : colour });
				return dst[0];
			}
		}, MIX);
		final PixFont font = (PixFont) unsafe().allocateInstance(PixFont.class);
		run("PixFont.plotLetterTransInner (translucent text)", new Blend() {
			public int over(int under, int colour, int alpha) {
				int[] dst = { under };
				font.plotLetterTransInner(0, 0, 0, 0, alpha, dst, colour, 1, 1, new byte[] { 1 });
				return dst[0];
			}
		}, SPLIT);
		final Method blendRect = method("jagex2.client.Client", "blendRect");
		run("Client.blendRect (the modern layout's panels)", new Blend() {
			public int over(int under, int colour, int alpha) throws Exception {
				int[] dst = { under };
				blendRect.invoke(null, new int[] { colour }, 1, 0, 0, 1, 1, dst, 1, 1, 0, 0, alpha);
				return dst[0];
			}
		}, MIX);
		final Method scaleRect = method("jagex2.client.Client", "scaleRect");
		run("Client.scaleRect (the modern layout's panels, scaled)", new Blend() {
			public int over(int under, int colour, int alpha) throws Exception {
				int[] dst = { under };
				scaleRect.invoke(null, new int[] { colour }, 1, 0, 0, dst, 1, 1, 0, 0, 1, 1, new int[] { 0 }, alpha, null, 1);
				return dst[0];
			}
		}, MIX);

		overlay(px);
		System.out.println(ok + " ok, " + bad + " FAIL");
		System.exit(bad == 0 ? 0 : 1);
	}

	/** How a blend has always rounded: the colour it gives over a pixel with no top byte. */
	interface Rounding {
		int mix(int c, int d, int a);
	}

	/** Each channel (c * alpha + d * (256 - alpha)) >> 8 - the fills, sprites and panels. */
	static final Rounding MIX = new Rounding() {
		public int mix(int c, int d, int a) {
			return SeeThroughTest.mix(c, d, a);
		}
	};

	/** The letter's share and the background's rounded apart, then added - translucent text. */
	static final Rounding SPLIT = new Rounding() {
		public int mix(int c, int d, int a) {
			int inv = 256 - a;
			int own = ((c & 0xFF00FF) * a & 0xFF00FF00) + ((c & 0xFF00) * a & 0xFF0000) >>> 8;
			int rest = ((d & 0xFF00FF) * inv & 0xFF00FF00) + ((d & 0xFF00) * inv & 0xFF0000) >>> 8;
			return own + rest & 0xFFFFFF;
		}
	};

	static void run(String name, Blend blend, Rounding rounding) throws Exception {
		Random r = new Random(131);
		int opaqueSame = 0, opaqueTop = 0, holeColour = 0, holeShare = 0, n = 0;
		String first = null;
		for (int i = 0; i < 3000; i++) {
			int colour = r.nextInt(0x1000000);
			int under = r.nextInt(0x1000000);
			if (i % 3 == 0) {
				colour |= 0x800000;                        // red 128 and up, where >> used to sign-extend
				under |= 0x800000;
			}
			int alpha = 1 + r.nextInt(255);
			int want = rounding.mix(colour, under, alpha);
			int got = blend.over(under, colour, alpha);
			n++;
			if ((got & 0xFFFFFF) == want) {
				opaqueSame++;
			} else if (first == null) {
				first = String.format("over %06x: %06x at %d gave %08x, want %06x", under, colour, alpha, got, want);
			}
			if (got >>> 24 == 0) {
				opaqueTop++;
			} else if (first == null) {
				first = String.format("over %06x: %06x at %d gave a top byte, %08x", under, colour, alpha, got);
			}
			int onHole = blend.over(HOLE, colour, alpha);
			if ((onHole & 0xFFFFFF) == rounding.mix(colour, 0, alpha)) {
				holeColour++;
			} else if (first == null) {
				first = String.format("over HOLE: %06x at %d gave colour %06x, want %06x", colour, alpha, onHole & 0xFFFFFF,
					rounding.mix(colour, 0, alpha));
			}
			if (onHole >>> 24 == 255 * (256 - alpha) >> 8) {
				holeShare++;
			} else if (first == null) {
				first = String.format("over HOLE at alpha %d: scene share %d, want %d", alpha, onHole >>> 24, 255 * (256 - alpha) >> 8);
			}
		}
		check(name + ": over the client's own pixels, the colour it always gave (" + opaqueSame + " of " + n + ")"
			+ " and no top byte (" + opaqueTop + ")", opaqueSame == n && opaqueTop == n, first);
		check(name + ": over the GPU's scene, its own share of colour (" + holeColour + ") and the scene's share left"
			+ " showing (" + holeShare + ")", holeColour == n && holeShare == n, first);
	}

	static int mix(int c, int d, int a) {
		int inv = 256 - a;
		int r = ((c >> 16 & 255) * a + (d >> 16 & 255) * inv) >> 8;
		int g = ((c >> 8 & 255) * a + (d >> 8 & 255) * inv) >> 8;
		int b = ((c & 255) * a + (d & 255) * inv) >> 8;
		return r << 16 | g << 8 | b;
	}

	/** A plugin drawing with a java.awt.Color's getRGB(), 0xFF in the top byte. */
	static void overlay(int[] px) throws Exception {
		Class<?> c = Class.forName("jagex2.client.plugin.OverlayGraphics");
		Constructor<?> make = c.getDeclaredConstructor(PixFont.class, PixFont.class, PixFont.class);
		make.setAccessible(true);
		Object g = make.newInstance(null, null, null);
		String[] calls = { "fill", "box", "hline", "vline" };
		for (String call : calls) {
			java.util.Arrays.fill(px, 0);
			Method m = null;
			for (Method each : c.getMethods()) {
				if (each.getName().equals(call)) {
					m = each;
				}
			}
			if (call.equals("fill") || call.equals("box")) {
				m.invoke(g, 2, 2, 3, 3, 0xFF112233);
			} else {
				m.invoke(g, 2, 2, 3, 0xFF112233);
			}
			boolean drew = false, top = false;
			for (int p : px) {
				drew |= (p & 0xFFFFFF) == 0x112233;
				top |= p >>> 24 != 0;
			}
			check("OverlayGraphics." + call + " with a java.awt.Color colour draws it without a top byte", drew && !top,
				"drew " + drew + ", top byte " + top);
		}
	}

	static Method method(String cls, String name) throws Exception {
		for (Method m : Class.forName(cls).getDeclaredMethods()) {
			if (m.getName().equals(name)) {
				m.setAccessible(true);
				return m;
			}
		}
		throw new NoSuchMethodException(cls + "." + name);
	}

	static sun.misc.Unsafe unsafe() throws Exception {
		Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
		f.setAccessible(true);
		return (sun.misc.Unsafe) f.get(null);
	}

	static void check(String what, boolean pass, String detail) {
		if (pass) {
			ok++;
			System.out.println("ok    " + what);
		} else {
			bad++;
			System.out.println("FAIL  " + what + (detail == null || detail.isEmpty() ? "" : "   " + detail));
		}
	}
}
