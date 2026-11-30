package jagex2.client.plugin.builtin;

import java.util.List;

import jagex2.client.plugin.Actor;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameTick;

/**
 * RuneLite's Implings: implings marked by type - their tile outlined and their name over them, in a
 * colour per type - with a setting for each type to leave it alone, highlight it, or also send a
 * notification when one is in the area; and in Puro-Puro, the places the maze's implings spawn.
 *
 * THE TYPES ARE THE CONTENT'S. skill_hunter/configs/hunter_implings.npc has every impling Old School
 * has but the crystal impling (Prifddinas, which this game does not have), each twice: the Gielinor
 * one and the Puro-Puro one (pack/npc.pack 4500-4510 and 4511-4521). Both of a type are one setting,
 * as RuneLite's two ids per type are. The settings' names, defaults and colours are RuneLite's:
 * everything off but dragon and lucky implings, which are highlighted.
 *
 * WHAT APPEARS. Most implings start as an invisible npc that turns into an impling
 * (hunter_implings.rs2:258, npc_changetype), which is RuneLite's NpcChanged: either way a new impling
 * of a type in view is what the notification is for. The client hands plugins npcs as snapshots with
 * no identity, so "a new one" is the count of that type in view going up since the last tick.
 *
 * THE SPAWN LOCATIONS are Puro-Puro's fixed implings, read out of the maze's own map
 * (maps/m40_67.jm2, its NPC section): 51 tiles, babies to eclectics. The rest of the maze's implings
 * are rolled at random by an invisible spawner and have no fixed place to show. Drawn, as RuneLite
 * does, only in Puro-Puro, within 32 tiles, and only for types not set to None.
 *
 * LEFT OUT: RuneLite's "Show name on minimap" - plugins here cannot draw on the minimap.
 */
@PluginDescriptor(
	name = "Implings",
	description = "Highlights implings by type, and where Puro-Puro's spawn",
	key = "implings",
	apiLevel = 17
)
public final class ImplingsPlugin extends Plugin {

	static final String NONE = "None";
	static final String HIGHLIGHT = "Highlight";
	static final String NOTIFY = "Notify";

	/** The types, in the content's order (hunter_implings.npc; the param impling_tier is this + 1). */
	static final String[] TYPES = { "Baby", "Young", "Gourmet", "Earth", "Essence", "Eclectic", "Nature",
		"Magpie", "Ninja", "Dragon", "Lucky" };

	/** pack/npc.pack: impling_baby is 4500, ... impling_lucky 4510. */
	static final int WORLD_FIRST = 4500;

	/** pack/npc.pack: impling_baby_puro is 4511, ... impling_lucky_puro 4521. */
	static final int PURO_FIRST = 4511;

	/**
	 * Puro-Puro's fixed implings, { npc, x, z }, from maps/m40_67.jm2's NPC section (all on level 0).
	 * ImplingsTest reads the map back and checks every one.
	 */
	static final int[][] SPAWNS = {
		{ 4511, 2563, 4291 },
		{ 4511, 2563, 4348 },
		{ 4511, 2567, 4323 },
		{ 4511, 2570, 4305 },
		{ 4511, 2570, 4337 },
		{ 4511, 2581, 4300 },
		{ 4511, 2584, 4344 },
		{ 4511, 2596, 4295 },
		{ 4511, 2609, 4339 },
		{ 4511, 2610, 4304 },
		{ 4511, 2614, 4322 },
		{ 4511, 2620, 4291 },
		{ 4511, 2620, 4348 },
		{ 4512, 2564, 4321 },
		{ 4512, 2573, 4321 },
		{ 4512, 2573, 4331 },
		{ 4512, 2587, 4300 },
		{ 4512, 2590, 4348 },
		{ 4512, 2592, 4291 },
		{ 4512, 2595, 4342 },
		{ 4512, 2611, 4309 },
		{ 4512, 2611, 4327 },
		{ 4512, 2619, 4322 },
		{ 4513, 2567, 4296 },
		{ 4513, 2567, 4327 },
		{ 4513, 2573, 4311 },
		{ 4513, 2580, 4342 },
		{ 4513, 2584, 4295 },
		{ 4513, 2597, 4292 },
		{ 4513, 2602, 4345 },
		{ 4513, 2608, 4317 },
		{ 4513, 2614, 4298 },
		{ 4513, 2614, 4342 },
		{ 4513, 2617, 4321 },
		{ 4514, 2567, 4317 },
		{ 4514, 2570, 4330 },
		{ 4514, 2573, 4305 },
		{ 4514, 2587, 4342 },
		{ 4514, 2590, 4298 },
		{ 4514, 2598, 4339 },
		{ 4514, 2611, 4310 },
		{ 4514, 2611, 4334 },
		{ 4515, 2573, 4317 },
		{ 4515, 2576, 4336 },
		{ 4515, 2585, 4298 },
		{ 4515, 2601, 4342 },
		{ 4515, 2611, 4318 },
		{ 4516, 2567, 4319 },
		{ 4516, 2591, 4295 },
		{ 4516, 2591, 4339 },
		{ 4516, 2614, 4326 }
	};

	/** Puro-Puro is map square 40_67 (hunter_implings.constant: ^puro_sw 0_40_67_0_0, ^puro_ne 0_40_67_63_63). */
	static final int PURO_SQUARE_X = 40;
	static final int PURO_SQUARE_Z = 67;

	/** RuneLite draws a spawn only this close to the player. */
	static final int SPAWN_RANGE = 32;

	@ConfigItem(keyName = "showbaby", name = "Baby implings",
		description = "Configures whether or not baby impling tags are displayed.", choices = { NONE, HIGHLIGHT, NOTIFY })
	public String showBaby = NONE;

	@ConfigItem(keyName = "babyColor", name = "Baby impling colour", description = "Text colour for baby implings.",
		colour = true)
	public String babyColour = "B18FB3";

	@ConfigItem(keyName = "showyoung", name = "Young implings",
		description = "Configures whether or not young impling tags are displayed.", choices = { NONE, HIGHLIGHT, NOTIFY })
	public String showYoung = NONE;

	@ConfigItem(keyName = "youngColor", name = "Young impling colour", description = "Text colour for young implings.",
		colour = true)
	public String youngColour = "AFA488";

	@ConfigItem(keyName = "showgourmet", name = "Gourmet implings",
		description = "Configures whether or not gourmet impling tags are displayed.", choices = { NONE, HIGHLIGHT, NOTIFY })
	public String showGourmet = NONE;

	@ConfigItem(keyName = "gourmetColor", name = "Gourmet impling colour", description = "Text colour for gourmet implings.",
		colour = true)
	public String gourmetColour = "A98362";

	@ConfigItem(keyName = "showearth", name = "Earth implings",
		description = "Configures whether or not earth impling tags are displayed.", choices = { NONE, HIGHLIGHT, NOTIFY })
	public String showEarth = NONE;

	@ConfigItem(keyName = "earthColor", name = "Earth impling colour", description = "Text colour for earth implings.",
		colour = true)
	public String earthColour = "3E5640";

	@ConfigItem(keyName = "showessence", name = "Essence implings",
		description = "Configures whether or not essence impling tags are displayed.", choices = { NONE, HIGHLIGHT, NOTIFY })
	public String showEssence = NONE;

	@ConfigItem(keyName = "essenceColor", name = "Essence impling colour", description = "Text colour for essence implings.",
		colour = true)
	public String essenceColour = "20595A";

	@ConfigItem(keyName = "showeclectic", name = "Eclectic implings",
		description = "Configures whether or not eclectic impling tags are displayed.", choices = { NONE, HIGHLIGHT, NOTIFY })
	public String showEclectic = NONE;

	@ConfigItem(keyName = "eclecticColor", name = "Eclectic impling colour", description = "Text colour for eclectic implings.",
		colour = true)
	public String eclecticColour = "919B45";

	@ConfigItem(keyName = "shownature", name = "Nature implings",
		description = "Configures whether or not nature impling tags are displayed.", choices = { NONE, HIGHLIGHT, NOTIFY })
	public String showNature = NONE;

	@ConfigItem(keyName = "natureColor", name = "Nature impling colour", description = "Text colour for nature implings.",
		colour = true)
	public String natureColour = "5C8A5F";

	@ConfigItem(keyName = "showmagpie", name = "Magpie implings",
		description = "Configures whether or not magpie impling tags are displayed.", choices = { NONE, HIGHLIGHT, NOTIFY })
	public String showMagpie = NONE;

	@ConfigItem(keyName = "magpieColor", name = "Magpie impling colour", description = "Text colour for magpie implings.",
		colour = true)
	public String magpieColour = "8E8E13";

	@ConfigItem(keyName = "showninja", name = "Ninja implings",
		description = "Configures whether or not ninja impling tags are displayed.", choices = { NONE, HIGHLIGHT, NOTIFY })
	public String showNinja = NONE;

	@ConfigItem(keyName = "ninjaColor", name = "Ninja impling colour", description = "Text colour for ninja implings.",
		colour = true)
	public String ninjaColour = "47464B";

	@ConfigItem(keyName = "showdragon", name = "Dragon implings",
		description = "Configures whether or not dragon impling tags are displayed.", choices = { NONE, HIGHLIGHT, NOTIFY })
	public String showDragon = HIGHLIGHT;

	@ConfigItem(keyName = "dragonColor", name = "Dragon impling colour", description = "Text colour for dragon implings.",
		colour = true)
	public String dragonColour = "D2554B";

	@ConfigItem(keyName = "showlucky", name = "Lucky implings",
		description = "Configures whether or not lucky impling tags are displayed.", choices = { NONE, HIGHLIGHT, NOTIFY })
	public String showLucky = HIGHLIGHT;

	@ConfigItem(keyName = "luckyColor", name = "Lucky impling colour", description = "Text colour for lucky implings.",
		colour = true)
	public String luckyColour = "660765";

	@ConfigItem(keyName = "showspawn", name = "Show spawn locations",
		description = "Configures whether or not spawn locations are displayed in Puro-Puro.")
	public boolean showSpawn = false;

	@ConfigItem(keyName = "spawnColor", name = "Impling spawn colour",
		description = "Text colour for impling spawns in Puro-Puro.", colour = true)
	public String spawnColour = "FFFFFF";

	/** How many of each type were in view at the last tick, or null before the first look. */
	int[] lastCounts;

	protected void startUp() {
		this.lastCounts = null;
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public boolean movable() {
				return false;
			}

			public void render(OverlayGraphics g) {
				if (ImplingsPlugin.this.ctx.isLoggedIn()) {
					ImplingsPlugin.this.draw(g);
				}
			}
		});
	}

	protected void shutDown() {
		this.lastCounts = null;
	}

	/** Which type an npc is, by its index in TYPES, or -1 for an npc that is not an impling. */
	static int type(int npcId) {
		if (npcId >= WORLD_FIRST && npcId < WORLD_FIRST + TYPES.length) {
			return npcId - WORLD_FIRST;
		}
		if (npcId >= PURO_FIRST && npcId < PURO_FIRST + TYPES.length) {
			return npcId - PURO_FIRST;
		}
		return -1;
	}

	/** Whether a type is drawn: RuneLite's showImpling, Highlight or Notify. */
	boolean shown(int type) {
		String mode = this.mode(type);
		return HIGHLIGHT.equals(mode) || NOTIFY.equals(mode);
	}

	static boolean inPuroPuro(int x, int z) {
		return x >> 6 == PURO_SQUARE_X && z >> 6 == PURO_SQUARE_Z;
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (!this.ctx.isLoggedIn()) {
			this.lastCounts = null;
			return;
		}
		int[] counts = counts(this.ctx.getNpcs());
		for (int t = 0; t < TYPES.length; t++) {
			// THE FIRST LOOK REPORTS NOTHING, so turning the plugin on in a field of implings is not
			// a burst of notifications.
			if (this.lastCounts != null && counts[t] > this.lastCounts[t] && NOTIFY.equals(this.mode(t))) {
				this.ctx.notify("Implings", message(t));
			}
		}
		this.lastCounts = counts;
	}

	/** RuneLite's words. */
	static String message(int type) {
		return TYPES[type] + " impling is in the area";
	}

	/** How many of each type are in a list of npcs. */
	static int[] counts(List<Actor> npcs) {
		int[] counts = new int[TYPES.length];
		for (int i = 0; i < npcs.size(); i++) {
			int t = type(npcs.get(i).npcId);
			if (t >= 0) {
				counts[t]++;
			}
		}
		return counts;
	}

	private void draw(OverlayGraphics g) {
		List<Actor> npcs = this.ctx.getNpcs();
		for (int i = 0; i < npcs.size(); i++) {
			Actor npc = npcs.get(i);
			int t = type(npc.npcId);
			if (t < 0 || !this.shown(t)) {
				continue;
			}
			int colour = this.colour(t);
			TileIndicatorsPlugin.outlineTile(this.ctx, g, npc.sceneTileX, npc.sceneTileZ, colour);
			if (this.ctx.project(npc.centreX(), npc.centreZ(),
					NpcIndicatorsPlugin.tagHeight(NpcIndicatorsPlugin.ABOVE, npc.size))) {
				g.textCentred(this.ctx.getProjectedX(), this.ctx.getProjectedY(), npc.name, colour);
			}
		}
		if (this.showSpawn) {
			this.drawSpawns(g);
		}
	}

	private void drawSpawns(OverlayGraphics g) {
		int px = this.ctx.getWorldX();
		int pz = this.ctx.getWorldZ();
		if (!inPuroPuro(px, pz) || this.ctx.getPlane() != 0) {
			return;
		}
		int colour = PluginConfig.parseColour(this.spawnColour);
		for (int i = 0; i < SPAWNS.length; i++) {
			int t = type(SPAWNS[i][0]);
			if (t < 0 || NONE.equals(this.mode(t)) || !nearEnough(SPAWNS[i][1], SPAWNS[i][2], px, pz)) {
				continue;
			}
			int sx = this.ctx.worldToSceneX(SPAWNS[i][1]);
			int sz = this.ctx.worldToSceneZ(SPAWNS[i][2]);
			if (!this.ctx.isInScene(sx, sz)) {
				continue;
			}
			TileIndicatorsPlugin.outlineTile(this.ctx, g, sx, sz, colour);
			if (this.ctx.projectTile(sx, sz, 0)) {
				g.textCentred(this.ctx.getProjectedX(), this.ctx.getProjectedY(), TYPES[t], colour);
			}
		}
	}

	/** RuneLite's rule (ImplingsOverlay.drawSpawn): nothing 32 or more tiles from the player. */
	static boolean nearEnough(int x, int z, int px, int pz) {
		return Math.max(Math.abs(x - px), Math.abs(z - pz)) < SPAWN_RANGE;
	}

	/** The setting for a type, by its index in TYPES. */
	String mode(int type) {
		switch (type) {
			case 0:
				return this.showBaby;
			case 1:
				return this.showYoung;
			case 2:
				return this.showGourmet;
			case 3:
				return this.showEarth;
			case 4:
				return this.showEssence;
			case 5:
				return this.showEclectic;
			case 6:
				return this.showNature;
			case 7:
				return this.showMagpie;
			case 8:
				return this.showNinja;
			case 9:
				return this.showDragon;
			case 10:
				return this.showLucky;
		}
		return NONE;
	}

	/** The colour for a type, by its index in TYPES. */
	int colour(int type) {
		switch (type) {
			case 0:
				return PluginConfig.parseColour(this.babyColour);
			case 1:
				return PluginConfig.parseColour(this.youngColour);
			case 2:
				return PluginConfig.parseColour(this.gourmetColour);
			case 3:
				return PluginConfig.parseColour(this.earthColour);
			case 4:
				return PluginConfig.parseColour(this.essenceColour);
			case 5:
				return PluginConfig.parseColour(this.eclecticColour);
			case 6:
				return PluginConfig.parseColour(this.natureColour);
			case 7:
				return PluginConfig.parseColour(this.magpieColour);
			case 8:
				return PluginConfig.parseColour(this.ninjaColour);
			case 9:
				return PluginConfig.parseColour(this.dragonColour);
			case 10:
				return PluginConfig.parseColour(this.luckyColour);
		}
		return 0xFFFFFF;
	}
}
