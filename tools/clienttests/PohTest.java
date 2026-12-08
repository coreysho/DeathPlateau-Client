/*
 * Headless test for the Player-owned house plugin.
 *
 * WHAT THIS GUARDS. A label on the wrong piece is a portal that says Varrock and goes to Camelot,
 * and an altar's percentage counted from the wrong room is a number that looks right and is not.
 * The table is generated, so a generator that misfiles a lit torch as an unlit one writes a table
 * that compiles. So the labels are drawn through the real PluginManager onto a flat scene and read
 * back off a recording font, the altar's arithmetic is checked against the content's own
 * expression, and the table is regenerated against the content.
 */
package jagex2.client.plugin.builtin;

import static jagex2.client.plugin.builtin.AreasTesting.*;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.SceneLoc;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix3D;

public class PohTest {

	static final int W = 512;
	static final int H = 334;

	public static void main(String[] args) {
		section("1. the table");
		table();
		section("2. the altar and the rooms");
		altar();
		section("3. the labels, drawn");
		drawn();
		section("4. against the content and the engine");
		content();
		finish();
	}

	static int first(int kind) {
		for (int i = 0; i < PohData.LOC.length; i++) {
			if (PohData.KIND[i] == kind) {
				return i;
			}
		}
		return -1;
	}

	/** The first lit light that is (or, with false, is not) an incense burner. */
	static int lit(boolean burner) {
		for (int i = 0; i < PohData.LOC.length; i++) {
			if (PohData.KIND[i] == PohData.LIT && PohData.BURNER[i] == burner) {
				return i;
			}
		}
		return -1;
	}

	static int labelled(String label) {
		for (int i = 0; i < PohData.LOC.length; i++) {
			if (PohData.LABEL[i].equals(label)) {
				return i;
			}
		}
		return -1;
	}

	static void table() {
		check(PohData.LOC.length == PohData.KIND.length && PohData.LOC.length == PohData.LABEL.length
			&& PohData.LOC.length == PohData.TIER.length && PohData.LOC.length == PohData.BURNER.length,
			"every column has a row for every piece");
		check(first(PohData.EXIT) >= 0 && PohData.LABEL[first(PohData.EXIT)].equals("Exit"), "the way out is labelled Exit");
		String[] towns = { "Varrock", "Lumbridge", "Falador", "Camelot", "Ardougne", "Yanille", "Trollheim" };
		boolean all = true;
		for (String town : towns) {
			int n = 0;
			for (int i = 0; i < PohData.LOC.length; i++) {
				n += PohData.KIND[i] == PohData.PORTAL && PohData.LABEL[i].equals(town) ? 1 : 0;
			}
			all &= n == 3;
		}
		check(all, "every destination has its three frames - teak, mahogany and marble - labelled by town");
		boolean tiers = true;
		for (int i = 0; i < PohData.LOC.length; i++) {
			tiers &= PohData.KIND[i] == PohData.ALTAR ? PohData.TIER[i] >= 1 && PohData.TIER[i] <= 7 : PohData.TIER[i] == 0;
		}
		check(tiers && first(PohData.ALTAR) >= 0, "every altar has a tier from 1 to 7, and nothing else has one");
		int lit = 0;
		int unlit = 0;
		for (int i = 0; i < PohData.LOC.length; i++) {
			lit += PohData.KIND[i] == PohData.LIT ? 1 : 0;
			unlit += PohData.KIND[i] == PohData.UNLIT ? 1 : 0;
		}
		check(lit == unlit && lit > 0, "every light has a lit form and an unlit one (" + lit + " each)");
		int burners = 0;
		boolean onlyLit = true;
		for (int i = 0; i < PohData.LOC.length; i++) {
			burners += PohData.BURNER[i] ? 1 : 0;
			onlyLit &= !PohData.BURNER[i] || PohData.KIND[i] == PohData.LIT;
		}
		check(burners == 3 && onlyLit && lit(false) >= 0,
			"the three lit incense burners are the lights that count, and a lit torch is not one of them");
		check(PohData.indexOf(PohData.LOC[0]) == 0 && PohData.indexOf(-5) == -1, "a loc finds its own row, and nonsense finds none");
	}

	static SceneLoc loc(int row, int x, int z) {
		return new SceneLoc(PohData.LOC[row], x, z, 0, SceneLoc.LAYER_SCENERY, 0, 1, 1);
	}

	static void altar() {
		// 2006's chapel: 100% at the oak altar, 250% at the gilded one, and 50% a lit burner.
		check(PohPlugin.altarPercent(1, 0) == 100 && PohData.ALTAR_PERCENT[1] == 100, "a plain altar in a dark room pays 100%");
		check(PohPlugin.altarPercent(7, 2) == 350 && PohData.ALTAR_PERCENT[7] + 2 * PohData.ALTAR_LIT == 350,
			"the best altar with both burners lit pays 350%");
		int lit = lit(true);
		int torch = lit(false);
		int unlit = first(PohData.UNLIT);
		List<SceneLoc> locs = new ArrayList<SceneLoc>();
		// Scene base 6400 + 48: tiles 0..7 of the scene are world 6448..6455, one room.
		locs.add(loc(lit, 1, 1));
		locs.add(loc(lit, 6, 6));
		locs.add(loc(torch, 2, 2));
		locs.add(loc(unlit, 3, 3));
		locs.add(loc(lit, 8, 3));
		check(PohPlugin.litInRoom(locs, 6448, 6448, 4, 4) == 2,
			"two lit burners in the altar's room; a lit torch, the unlit one and the one in the next room do not count");
		check(PohPlugin.litInRoom(locs, 6448, 6448, 9, 4) == 1, "the next room has its own one");
		// Shift the scene four tiles west: scene 4 is world 6448 now, and the room it is in holds
		// scene 4..11 - the lights at 6 and 8, not the one at 1.
		check(PohPlugin.litInRoom(locs, 6444, 6448, 4, 4) == 2 && PohPlugin.litInRoom(locs, 6444, 6448, 1, 4) == 1,
			"a room is the world's 8x8 block, not the scene's: shift the scene and the count follows the world");
		check(PohPlugin.inHouse(6400, 10495) && !PohPlugin.inHouse(6399, 7000) && !PohPlugin.inHouse(3222, 3218),
			"a house is the instance block, and Lumbridge is not");
	}

	static void drawn() {
		client();
		client.levelHeightmap = new int[4][105][105];
		client.levelTileFlags = new byte[4][104][104];
		client.currentLevel = 0;
		client.cameraPitch = 0;
		client.cameraYaw = 0;
		client.cameraX = 52 * 128 + 64;
		client.cameraZ = 52 * 128 + 64 - 1024;
		client.cameraY = -24;
		Pix3D.zoom = 512;
		Pix3D.centerX = W / 2;
		Pix3D.centerY = H / 2;
		place(6400 + 52, 6400 + 52, 0);
		PluginManager.Entry entry = entry("poh");
		check(entry != null && entry.name.equals("Player-owned house"), "Player-owned house is its own row in the plugin list");
		if (entry == null) {
			return;
		}
		check(!entry.isEnabled(), "and starts switched off");
		manager.setEnabled(entry, true);
		PohPlugin p = (PohPlugin) AreasTesting.plugin(entry);

		int varrock = labelled("Varrock");
		int altar = first(PohData.ALTAR);
		int lit = lit(true);
		int unlit = first(PohData.UNLIT);
		int glory = first(PohData.GLORY);
		// The altar's room is world 6448..6455 (scene 48..55, since the scene starts at 6400).
		List<SceneLoc> locs = new ArrayList<SceneLoc>();
		locs.add(loc(varrock, 50, 60));
		locs.add(loc(altar, 52, 54));
		locs.add(loc(lit, 49, 54));
		locs.add(loc(lit, 55, 54));
		locs.add(loc(unlit, 53, 55));
		locs.add(loc(glory, 54, 58));
		p.found = locs;
		int tier = PohData.TIER[altar];
		String altarText = "Altar " + PohPlugin.altarPercent(tier, 2) + "%";
		List<Drawn> rows = frame();
		check(find(rows, "Varrock") != null && find(rows, "Varrock").colour == 0x00FFFF, "the portal says where it goes, in cyan");
		check(find(rows, altarText) != null, "the altar says what it pays with its room's two lights: " + altarText);
		check(find(rows, "Lit") != null && find(rows, "Lit").colour == 0x00FF00 && find(rows, "Unlit") != null
			&& find(rows, "Unlit").colour == 0xFF0000, "lights are marked lit in green and unlit in red");
		check(find(rows, "Glory") != null, "the glory is labelled");
		p.showLights = false;
		p.showPortals = false;
		rows = frame();
		check(find(rows, "Lit") == null && find(rows, "Varrock") == null && find(rows, altarText) != null,
			"each setting takes its own labels away and no others");
		p.showLights = true;
		p.showPortals = true;
		place(3222, 3218, 0);
		tick();
		check(p.found.isEmpty() && frame().isEmpty(), "outside a house nothing is searched for or drawn");
	}

	static List<Drawn> frame() {
		font.rows.clear();
		int[] pixels = new int[W * H];
		Pix2D.bind(W, H, pixels);
		manager.renderOverlays(W, H, Overlay.LAYER_SCENE);
		return new ArrayList<Drawn>(font.rows);
	}

	static Drawn find(List<Drawn> rows, String text) {
		for (Drawn d : rows) {
			if (d.text.equals(text) && d.colour != 0) {
				return d;
			}
		}
		return null;
	}

	static void content() {
		String list = repoFile("src/main/java/jagex2/client/plugin/PluginManager.java");
		check(list != null && list.indexOf("\"jagex2.client.plugin.builtin.PohPlugin\"") >= 0, "Player-owned house is in the built-in list");
		String engine = engineFile("src/engine/InstanceMap.ts");
		if (engine == null) {
			skip("no Engine-TS, so the instance block cannot be checked");
		} else {
			check(engine.indexOf("static readonly BASE_X: number = 6400;") >= 0 && engine.indexOf("static readonly BASE_Z: number = 6400;") >= 0
				&& engine.indexOf("static readonly INSTANCE_ZONES: number = 16;") >= 0 && engine.indexOf("static readonly GRID: number = 32;") >= 0,
				"houses are still laid out from 6400 in a 32 x 32 grid of 16-zone slots, which inHouse assumes");
		}
		if (!AreasTesting.content().isDirectory()) {
			skip("no content repo at " + AreasTesting.content() + ", so the table cannot be checked against it");
			return;
		}
		check(generator("Poh"), "PohData is up to date with the content");
		String ops = contentFile("scripts/skill_construction/scripts/poh_furn_ops.rs2");
		check(ops != null && ops.indexOf("switch_int (enum(int, int, poh_furn_tier, $item)) {") >= 0
			&& ops.indexOf("return(calc($pct + ~poh_furn_lit_in_room * ^poh_altar_burner));") >= 0
			&& ops.indexOf("~poh_furn_field($v, ^poh_furn_bit_lit, 1) = 1 & ~poh_furn_item($v) >= ") >= 0,
			"the altar still pays a share by tier plus a share a lit burner, which altarPercent copies");
		int lights = 0;
		int unlights = 0;
		for (String rel : new String[] { "poh.rs2", "poh_build.rs2", "poh_furn_ops.rs2", "poh_furniture.rs2", "poh_decor.rs2" }) {
			String text = contentFile("scripts/skill_construction/scripts/" + rel);
			lights += count(text, "setbit_range_toint($v, 1, ^poh_furn_bit_lit, ^poh_furn_bit_lit)");
			unlights += count(text, "setbit_range_toint($v, 0, ^poh_furn_bit_lit, ^poh_furn_bit_lit)");
		}
		check(lights == 1 && unlights == 0, "a light is lit in one place and put out nowhere, which is why there is no burner timer");
	}
}
