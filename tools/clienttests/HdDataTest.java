// HD DATA (DeathPlateau-Bugs#146, phase 1, step 1): what the HD plugin needs to light the world
// itself, kept from where the client used to throw it away - and nothing the software renderer
// does changed by keeping it.
//
//   - A model's unlit face colours (faceColourUnlit) survive its lighting, and faceColour is still
//     dropped exactly as before (Component reads faceColour == null as "already lit").
//   - They travel with the model: the animated-frame copy (method361, players and NPCs every frame),
//     the loc copy, and a merge of lit models (-1 for a part that had none).
//   - The unlit ground tables are cleared with each region, so the next one never shows the last's.
//
// Run by tools/clienttests/run_hddatatest.py.
import jagex2.dash3d.Model;
import jagex2.dash3d.World3D;

public class HdDataTest {

	static int ok;
	static int bad;

	public static void main(String[] args) {
		int[] colours = { 8000, 8100, 8200, 8300, 8400, 8500, 8600, 8700, 8800, 8900, 9000, 9100 };
		Model lit = cube(colours.clone());
		lit.calculateNormals(64, 768, -50, -10, -50, true);
		check("lighting still drops faceColour, as the software renderer and Component expect", lit.faceColour == null, "");
		check("and keeps the unlit colours beside it", lit.faceColourUnlit != null && java.util.Arrays.equals(lit.faceColourUnlit, colours),
			java.util.Arrays.toString(lit.faceColourUnlit));
		boolean lightingApplied = false;
		for (int i = 0; i < colours.length; i++) {
			lightingApplied |= lit.field1203[i] != colours[i];
		}
		check("while the baked colours are lit as ever", lightingApplied, "");

		Model frame = new Model(0);
		frame.method361(true, lit);
		check("an animated frame (method361, players and NPCs) carries them", frame.faceColourUnlit == lit.faceColourUnlit, "");
		Model copy = new Model(false, false, 0, lit);
		check("so does a loc's copy", copy.faceColourUnlit == lit.faceColourUnlit, "");

		Model bare = cube(colours.clone());
		bare.calculateNormals(64, 768, -50, -10, -50, true);
		bare.faceColourUnlit = null;                          // as a model built some other way
		Model merged = new Model(2, false, 0, new Model[] { lit, bare });
		boolean first = merged.faceColourUnlit != null, second = merged.faceColourUnlit != null;
		for (int i = 0; first && i < colours.length; i++) {
			first &= merged.faceColourUnlit[i] == colours[i];
			second &= merged.faceColourUnlit[colours.length + i] == -1;
		}
		check("a merge of lit models keeps each part's, in order", first, merged.faceColourUnlit == null ? "none" : "");
		check("with -1 for a part that had none (drawn with its baked colour)", second, "");

		World3D scene = new World3D(new int[4][105][105], 104, 4, 104);
		check("a new scene's unlit ground starts empty", scene.groundUnder[0][10][10] == -1
			&& scene.groundOver[0][10][10] == World3D.NO_OVERLAY && scene.groundLight[0][10][10] == 0, "");
		scene.groundUnder[1][20][30] = 1234;
		scene.groundOver[1][20][30] = 567;
		scene.groundLight[1][20][30] = 99;
		scene.groundShadow[1][20][30] = 7;
		scene.method274();
		check("and a region change clears the last region's", scene.groundUnder[1][20][30] == -1
			&& scene.groundOver[1][20][30] == World3D.NO_OVERLAY && scene.groundLight[1][20][30] == 0
			&& scene.groundShadow[1][20][30] == 0, "");

		System.out.println(ok + " ok, " + bad + " FAIL");
		System.exit(bad == 0 ? 0 : 1);
	}

	/** A cube of twelve smooth faces, as PickOnlyTest builds it, with these unlit colours. */
	static Model cube(int[] colours) {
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
		for (int i = 0; i < f.length; i++) {
			m.field1200[i] = f[i][0];
			m.field1201[i] = f[i][1];
			m.field1202[i] = f[i][2];
		}
		m.faceColour = colours;
		m.field1212 = new int[0];
		m.field1213 = new int[0];
		m.field1214 = new int[0];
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
