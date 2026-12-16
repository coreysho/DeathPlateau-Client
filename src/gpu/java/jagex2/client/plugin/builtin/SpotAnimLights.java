package jagex2.client.plugin.builtin;

/**
 * THE HD PLUGIN'S SPELL AND PROJECTILE LIGHTS: which spot animations give light, and its kind, by the
 * spot animation's number (DeathPlateau-Bugs#146). The kinds come from the content's names for them
 * (tools/hd/make_spotanim_lights.py): a spell's flash, its projectile and its hit each light up their
 * surroundings in the spell's colour, as 117HD's spell lights do.
 */
final class SpotAnimLights {

	private SpotAnimLights() {
	}

	// do not hand-edit, regenerate: python3 tools/hd/make_spotanim_lights.py
	static final String KINDS = ""
		+ "ffca..tt........cf.......cf...........................f..............f.....cl.f...lih..iii.........f"
		+ "ff.........t..............ffffff....................f..fff..................x.............tthhffff.."
		+ "........................................x.....ru.ww........h..................wwww.....x....f....f.."
		+ "........................l.................tt..x..........fccccccccccccccbbbbbb..............tf.cl..."
		+ ".........t...................a........ffff..hffffff..f.t...............ww...............w........ffc"
		+ "c..ttx....................ww.wwwwww..bbcc......x............l..................f..f................."
		+ ".........w..............c.waaa................fffxxxxxt............................................f"
		+ "....................................h..h.t.........................................................."
		+ "..................................................................................f................."
		+ "...................................................................................................."
		+ "...................................................................................................."
		+ "...................................................................................................."
		+ "...................................................................................................."
		+ "...................................................................................................."
		+ "...................................................................................................."
		+ "...................................................................................................."
		+ "...................................................................................................."
		+ "....";

	/**
	 * A kind's light: reach in tiles, red, green, blue, flicker (1 or 0) - as GpuScene.LIGHTS has them.
	 * Fire, Iban's, ice, a teleport, lightning, holy light, acid, blood, an explosion, and red, blue,
	 * green and white glows.
	 */
	static final String LETTERS = "ifctlhabxrugw";
	static final float[][] LIGHT = {
		{ 3.5f, 0.85f, 0.25f, 0.15f, 1f },                 // i: Iban
		{ 3.5f, 1.00f, 0.55f, 0.20f, 1f },                 // f: fire
		{ 3.0f, 0.55f, 0.80f, 1.00f, 0f },                 // c: ice
		{ 3.0f, 0.75f, 0.55f, 1.00f, 0f },                 // t: teleport
		{ 3.5f, 0.80f, 0.85f, 1.00f, 1f },                 // l: lightning
		{ 3.0f, 1.00f, 0.95f, 0.70f, 0f },                 // h: holy
		{ 2.5f, 0.50f, 1.00f, 0.30f, 0f },                 // a: acid
		{ 2.5f, 0.90f, 0.10f, 0.10f, 0f },                 // b: blood
		{ 4.0f, 1.00f, 0.60f, 0.25f, 1f },                 // x: explosion
		{ 2.5f, 1.00f, 0.25f, 0.20f, 0f },                 // r: red glow
		{ 2.5f, 0.30f, 0.45f, 1.00f, 0f },                 // u: blue glow
		{ 2.5f, 0.35f, 1.00f, 0.40f, 0f },                 // g: green glow
		{ 2.5f, 1.00f, 1.00f, 0.95f, 0f },                 // w: white glow
	};

	/** The light a spot animation gives (reach, red, green, blue, flicker), or null. */
	static float[] of(int id) {
		if (id < 0 || id >= KINDS.length()) {
			return null;
		}
		int k = LETTERS.indexOf(KINDS.charAt(id));
		return k < 0 ? null : LIGHT[k];
	}
}
