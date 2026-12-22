// PICK ONLY (DeathPlateau-Bugs#131, phase 4): with the GPU plugin drawing the scene, Client.drawScene
// runs World3D.draw with Pix3D.pickOnly set - every face projected and hit-tested, none painted. This
// builds a small scene by hand (a flat field and one cube, no cache), draws it both ways from the same
// camera with the mouse at each point of a grid, and asks that:
//
//   - the two picks agree exactly: the tile under the mouse (World3D.clickTileX/Z) and the models
//     the menu is built from (Model.field1256[0 .. pickedCount)) - and that some points did pick
//     the cube and a tile, so the agreement is about something;
//   - pick-only paints nothing at all, and painting does paint (so the first is not vacuous);
//   - a textured face drawn pick-only still counts as used this frame (Pix3D.textureCycle), which is
//     what Client.updateTextures reads to keep water and lava moving on the GPU, and loads no texels;
//   - interface models are unaffected: the flag is off again outside the one call;
//   - an item's icon is the same picture at any window size (DeathPlateau-Bugs#260): a plugin's scene
//     overlay asks for icons while Pix3D.zoom is still the window's, and they are cached for the pack.
//
// Run by tools/clienttests/run_pickonlytest.py.
import jagex2.config.ObjType;
import jagex2.dash3d.Model;
import jagex2.dash3d.World3D;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix32;
import jagex2.graphics.Pix3D;

public class PickOnlyTest {

	static final int W = 512;
	static final int H = 334;
	static final int SENTINEL = 0x00ABCDEF;
	static final int TYPECODE = 0x5EED;
	static int ok;
	static int bad;

	public static void main(String[] args) {
		int[] pixels = new int[W * H];
		Pix2D.bind(W, H, pixels);
		Pix3D.init3D(H, W);
		Pix3D.initColourTable(0.8D);
		Pix3D.zoom = 512;

		int[] distance = new int[9];
		for (int x = 0; x < 9; x++) {
			int angle = x * 32 + 128 + 15;
			distance[x] = (angle * 3 + 600) * Pix3D.sinTable[angle] >> 16;
		}
		World3D.init(H, distance, 800, 500, W);

		World3D scene = new World3D(new int[4][105][105], 104, 4, 104);
		for (int x = 40; x < 60; x++) {
			for (int z = 40; z < 60; z++) {
				int hsl = (x + z) % 2 == 0 ? 8000 : 8200;    // a chequer, so neighbouring tiles differ
				scene.method279(0, x, z, 0, 0, -1, 0, 0, 0, 0, hsl, hsl, hsl, hsl, 0, 0, 0, 0, 0x00FF00, 0x00FF00);
			}
		}
		Model cube = cube();
		check("the cube goes into the scene", scene.method287(0, 50, 52, 1, 1, 50 * 128 + 64, 52 * 128 + 64, 0, cube, 0, false,
			TYPECODE, (byte) 0), "");

		int camX = 50 * 128 + 64, camY = -700, camZ = 45 * 128, yaw = 0, pitch = 300;
		int points = 0, same = 0, cubes = 0, tiles = 0;
		String firstDiff = null;
		boolean paintedSomething = false, pickOnlyPainted = false;
		for (int my = 10; my < H; my += 16) {
			for (int mx = 10; mx < W; mx += 16) {
				String[] picked = new String[2];
				for (int pass = 0; pass < 2; pass++) {
					java.util.Arrays.fill(pixels, SENTINEL);
					Model.checkHover = true;
					Model.pickedCount = 0;
					Model.mouseX = mx;
					Model.mouseY = my;
					scene.method312(mx, my);
					Pix3D.pickOnly = pass == 1;
					try {
						scene.draw(camX, 3, camY, camZ, yaw, pitch);
					} finally {
						Pix3D.pickOnly = false;
					}
					StringBuilder b = new StringBuilder("tile " + World3D.clickTileX + "," + World3D.clickTileZ + " models");
					for (int i = 0; i < Model.pickedCount; i++) {
						b.append(' ').append(Model.field1256[i]);
					}
					picked[pass] = b.toString();
					boolean touched = false;
					for (int p : pixels) {
						if (p != SENTINEL) {
							touched = true;
							break;
						}
					}
					if (pass == 0) {
						paintedSomething |= touched;
						cubes += Model.pickedCount > 0 && Model.field1256[0] == TYPECODE ? 1 : 0;
						tiles += World3D.clickTileX >= 0 ? 1 : 0;
					} else {
						pickOnlyPainted |= touched;
					}
				}
				points++;
				if (picked[0].equals(picked[1])) {
					same++;
				} else if (firstDiff == null) {
					firstDiff = "at " + mx + "," + my + ": painted " + picked[0] + "; pick-only " + picked[1];
				}
			}
		}
		check("painting paints the scene", paintedSomething, "");
		check("pick-only paints nothing", !pickOnlyPainted, "");
		check("pick-only picks exactly what painting picks (" + same + " of " + points + " mouse points)", same == points,
			firstDiff == null ? "" : firstDiff);
		check("and the points picked something: the cube at " + cubes + ", a tile at " + tiles, cubes > 0 && tiles > points / 4, "");

		far(distance);

		// TEXTURES: counted as used, never loaded.
		if (Pix3D.textureCycle == null) {
			Pix3D.textureCycle = new int[Pix3D.TEXTURE_COUNT];
		}
		int tex = 7;
		Pix3D.textureCycle[tex] = 0;
		Pix3D.cycle = Math.max(Pix3D.cycle, 1);
		int cycleBefore = Pix3D.cycle;
		java.util.Arrays.fill(pixels, SENTINEL);
		Pix3D.pickOnly = true;
		try {
			Pix3D.textureTriangle(10, 100, 50, 10, 10, 100, 1000, 1000, 1000, 0, 100, 0, 0, 0, 100, 600, 600, 600, tex);
			Pix3D.gouraudTriangle(10, 100, 50, 10, 10, 100, 1000, 1000, 1000);
			Pix3D.flatTriangle(10, 100, 50, 10, 10, 100, 0xFFFFFF);
		} finally {
			Pix3D.pickOnly = false;
		}
		check("a textured face drawn pick-only counts as used this frame", Pix3D.textureCycle[tex] >= cycleBefore
			&& Pix3D.cycle > cycleBefore, "textureCycle " + Pix3D.textureCycle[tex] + ", cycle " + cycleBefore + " -> " + Pix3D.cycle);
		boolean clean = true;
		for (int p : pixels) {
			clean &= p == SENTINEL;
		}
		check("and the triangle fillers paint nothing pick-only", clean, "");
		check("nor load the texture's texels", Pix3D.activeTexels == null || Pix3D.activeTexels[tex] == null, "");
		Pix3D.gouraudTriangle(10, 100, 50, 10, 10, 100, 1000, 1000, 1000);
		Pix3D.flatTriangle(10, 100, 50, 10, 10, 100, 0xFFFFFF);
		boolean drawn = false;
		for (int p : pixels) {
			drawn |= p != SENTINEL;
		}
		check("with the flag off again, they paint (an interface model is drawn as ever)", drawn, "");

		icons();

		System.out.println(ok + " ok, " + bad + " FAIL");
		System.exit(bad == 0 ? 0 : 1);
	}

	/**
	 * FAR MODELS (DeathPlateau-Bugs#131, phase 5). A cube 43 tiles out, with the camera on the horizon:
	 * at the 25-tile draw distance it is out of reach, at 52 it is drawn and on the menu. Model had its
	 * own far clip, 3500 (27 tiles), that did not move with the draw distance, so past 27 tiles the
	 * ground was drawn and nothing standing on it - in software, and in the menu either way.
	 */
	static void far(int[] distances) {
		World3D scene = new World3D(new int[4][105][105], 104, 4, 104);
		for (int z = 40; z < 95; z++) {
			for (int x = 44; x < 57; x++) {
				scene.method279(0, x, z, 0, 0, -1, 0, 0, 0, 0, 8000, 8000, 8000, 8000, 0, 0, 0, 0, 0x00FF00, 0x00FF00);
			}
		}
		final int farCode = 0x7A12;
		scene.method287(0, 50, 88, 1, 1, 50 * 128 + 64, 88 * 128 + 64, 0, cube(), 0, false, farCode, (byte) 0);
		int[] at = { 0, 0 };
		for (int tiles : new int[] { 25, 52 }) {
			World3D.drawDistance = tiles;
			World3D.init(H, distances, 800, 500, W);
			int picked = 0;
			for (int my = 2; my < H; my += 4) {
				for (int mx = 2; mx < W; mx += 4) {
					Model.checkHover = true;
					Model.pickedCount = 0;
					Model.mouseX = mx;
					Model.mouseY = my;
					scene.draw(50 * 128 + 64, 3, -500, 45 * 128, 0, 128);
					for (int i = 0; i < Model.pickedCount; i++) {
						if (Model.field1256[i] == farCode) {
							picked++;
							break;
						}
					}
				}
			}
			at[tiles == 25 ? 0 : 1] = picked;
		}
		World3D.drawDistance = 25;
		World3D.init(H, distances, 800, 500, W);
		check("at 25 tiles, a cube 43 tiles out is out of reach (" + at[0] + " mouse points on it)", at[0] == 0, "");
		check("at 52 tiles it is drawn and on the menu, as far as the ground is (" + at[1] + " mouse points on it)", at[1] > 0,
			"Model.farClip " + Model.farClip);
	}

	/** ICONS: drawn at 377's own scale whatever the scene's is, and the scene's is given back. */
	static void icons() {
		ObjType.field818 = new ObjType[10];
		for (int i = 0; i < 10; i++) {
			ObjType.field818[i] = new ObjType();
		}
		final int obj = 1;
		ObjType.field818[0].field845 = obj;
		ObjType.field818[0].method232();
		ObjType.field818[0].field851 = 6000; // the config's 2dzoom: far enough back for the cube to fit
		ObjType.field819.put(cube(), obj);
		int[][] icon = new int[2][];
		int[] zooms = { 512, 900 };
		for (int i = 0; i < 2; i++) {
			ObjType.field828.clear();
			Pix3D.zoom = zooms[i];
			Pix32 drawn = ObjType.method230(0, 1, obj);
			icon[i] = drawn.pixels;
			check("drawing an icon at a scene scale of " + zooms[i] + " leaves that scale set", Pix3D.zoom == zooms[i], "it is " + Pix3D.zoom);
		}
		Pix3D.zoom = 512;
		int filled = 0;
		for (int p : icon[0]) {
			filled += p == 0 ? 0 : 1;
		}
		check("the icon is a picture of something, with room round it (" + filled + " of 1024 pixels)", filled > 20 && filled < 1000, "");
		check("an icon asked for at a bigger window's scale is the same picture", java.util.Arrays.equals(icon[0], icon[1]), "");
	}

	/** A 120-unit cube standing on the ground, lit flat grey, every face hit-testable. */
	static Model cube() {
		Model m = new Model(0);
		int[][] v = { { -60, 0, -60 }, { 60, 0, -60 }, { 60, 0, 60 }, { -60, 0, 60 }, { -60, -240, -60 }, { 60, -240, -60 },
			{ 60, -240, 60 }, { -60, -240, 60 } };
		int[][] f = { { 0, 1, 2 }, { 0, 2, 3 }, { 4, 6, 5 }, { 4, 7, 6 }, { 0, 4, 5 }, { 0, 5, 1 }, { 1, 5, 6 }, { 1, 6, 2 },
			{ 2, 6, 7 }, { 2, 7, 3 }, { 3, 7, 4 }, { 3, 4, 0 } };
		m.field1195 = v.length;
		m.field1196 = new int[v.length];
		m.field1197 = new int[v.length];
		m.field1198 = new int[v.length];
		for (int i = 0; i < v.length; i++) {
			m.field1196[i] = v[i][0];
			m.field1197[i] = v[i][1];
			m.field1198[i] = v[i][2];
		}
		m.field1199 = f.length;
		m.field1200 = new int[f.length];
		m.field1201 = new int[f.length];
		m.field1202 = new int[f.length];
		m.field1203 = new int[f.length];
		m.field1204 = new int[f.length];
		m.field1205 = new int[f.length];
		for (int i = 0; i < f.length; i++) {
			m.field1200[i] = f[i][0];
			m.field1201[i] = f[i][1];
			m.field1202[i] = f[i][2];
			m.field1203[i] = 100;
			m.field1204[i] = 100;
			m.field1205[i] = 100;
		}
		m.method363();
		return m;
	}

	static void check(String what, boolean pass, String detail) {
		if (pass) {
			ok++;
			System.out.println("ok    " + what);
		} else {
			bad++;
			System.out.println("FAIL  " + what + (detail.isEmpty() ? "" : "   " + detail));
		}
	}
}
