package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.SceneLoc;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameTick;

/**
 * RuneLite's Player-owned house: what the useful things in a house are, written over them - where
 * each portal goes, the way out, the altar, the glory, the lectern - and which lights are lit.
 *
 * WHAT IS RUNELITE'S. Its overlay puts an icon over each feature of a house it knows, so a player
 * walking in can see the Varrock portal from the door. This draws a word where RuneLite draws an
 * icon: a plugin here picks from the client's own pictures rather than shipping art, and there is
 * no picture in the cache for "the portal to Camelot". The features are the ones this content
 * builds (PohData, generated from poh.loc and poh_portal.loc).
 *
 * WHY THE BURNERS HAVE NO TIMER. RuneLite's burner timer counts down an Old School burner's two
 * minutes or so. Here a light never goes out: lighting one sets a bit in the furniture record and
 * it stays lit until the piece is removed (poh_furn_ops.rs2, "Lighting is REMEMBERED"). So the
 * useful thing to say is which ones are NOT lit - each lit incense burner in a room adds
 * ^poh_altar_burner to what that room's altar pays - and the altar says what it pays.
 *
 * THE ALTAR'S NUMBER is [proc,poh_furn_altar_bonus]: a share for the altar's own tier, plus a share
 * for every lit incense burner in its room, as a percentage of what burying the bones gives. Torches
 * and candles light, and are labelled, but add nothing. A room is an 8x8 zone
 * of the house, which is an 8x8 block of world tiles (InstanceMap lays houses out in whole zones),
 * so the lights counted are the ones in the altar's own zone.
 *
 * ONLY IN A HOUSE. Houses are instances, and Engine-TS's InstanceMap puts every instance in one
 * block of the world no map square uses (x and z 6400 to 10495) - so the scene is only searched
 * there, and a loc this table names cannot be anywhere else anyway.
 */
@PluginDescriptor(
	name = "Player-owned house",
	description = "Labels the portals, the altar and the rest of a house, and which lights are lit",
	key = "poh",
	apiLevel = 15
)
public final class PohPlugin extends Plugin {

	@ConfigItem(keyName = "showPortals", name = "Label the portals",
		description = "Where each portal goes, the way out, and a frame not yet directed")
	public boolean showPortals = true;

	@ConfigItem(keyName = "showAltar", name = "Label the altar",
		description = "With what it pays for bones, burners and all")
	public boolean showAltar = true;

	@ConfigItem(keyName = "showLights", name = "Mark lit and unlit burners",
		description = "Incense burners, torches and fireplaces")
	public boolean showLights = true;

	@ConfigItem(keyName = "showOther", name = "Label the glory, lectern and teleport focus")
	public boolean showOther = true;

	@ConfigItem(keyName = "portalColour", name = "Portal colour", colour = true)
	public String portalColour = "00FFFF";

	@ConfigItem(keyName = "featureColour", name = "Altar and feature colour", colour = true)
	public String featureColour = "FFFF00";

	@ConfigItem(keyName = "unlitColour", name = "Unlit colour", colour = true)
	public String unlitColour = "FF0000";

	@ConfigItem(keyName = "litColour", name = "Lit colour", colour = true)
	public String litColour = "00FF00";

	@ConfigItem(keyName = "font", name = "Text size", choices = {
		OverlayGraphics.FONT_CHOICE_SMALL,
		OverlayGraphics.FONT_CHOICE_NORMAL,
		OverlayGraphics.FONT_CHOICE_BOLD
	})
	public String font = OverlayGraphics.FONT_CHOICE_SMALL;

	/** Engine-TS InstanceMap: BASE_X/BASE_Z 6400, and GRID * INSTANCE_ZONES * 8 = 4096 tiles across. */
	static final int INSTANCE_LOW = 6400;
	static final int INSTANCE_HIGH = 6400 + 32 * 16 * 8 - 1;

	/** How high over a piece its words sit, in scene units: about head height. */
	static final int LABEL_HEIGHT = 150;

	/** The house's furniture in the scene, found on a tick - a grid walk is too dear for every frame. */
	List<SceneLoc> found = new ArrayList<SceneLoc>();

	@Override
	protected void startUp() {
		this.found = new ArrayList<SceneLoc>();
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				PohPlugin.this.draw(g);
			}

			public int layer() {
				return LAYER_SCENE;
			}

			public boolean movable() {
				return false;
			}
		});
	}

	@Override
	protected void shutDown() {
		this.found = new ArrayList<SceneLoc>();
	}

	static boolean inHouse(int worldX, int worldZ) {
		return worldX >= INSTANCE_LOW && worldX <= INSTANCE_HIGH && worldZ >= INSTANCE_LOW && worldZ <= INSTANCE_HIGH;
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (!this.ctx.isLoggedIn() || !inHouse(this.ctx.getWorldX(), this.ctx.getWorldZ())) {
			this.found = new ArrayList<SceneLoc>();
			return;
		}
		this.found = this.ctx.findLocs(PohData.LOC);
	}

	/**
	 * What [proc,poh_furn_altar_bonus] pays at an altar of this tier with this many lit incense
	 * burners in its room, as a percentage of burying.
	 */
	static int altarPercent(int tier, int lit) {
		return PohData.ALTAR_PERCENT[tier] + lit * PohData.ALTAR_LIT;
	}

	/** How many of these locs are lit incense burners in the same 8x8 room as the scene tile given. */
	static int litInRoom(List<SceneLoc> locs, int sceneBaseX, int sceneBaseZ, int sceneTileX, int sceneTileZ) {
		int roomX = (sceneTileX + sceneBaseX) >> 3;
		int roomZ = (sceneTileZ + sceneBaseZ) >> 3;
		int n = 0;
		for (SceneLoc loc : locs) {
			int i = PohData.indexOf(loc.id);
			if (i >= 0 && PohData.KIND[i] == PohData.LIT && PohData.BURNER[i] && (loc.sceneTileX + sceneBaseX) >> 3 == roomX
				&& (loc.sceneTileZ + sceneBaseZ) >> 3 == roomZ) {
				n++;
			}
		}
		return n;
	}

	/** The words over one piece, or null for a piece whose setting is off. */
	String label(SceneLoc loc, List<SceneLoc> all, int sceneBaseX, int sceneBaseZ) {
		int i = PohData.indexOf(loc.id);
		if (i < 0) {
			return null;
		}
		switch (PohData.KIND[i]) {
			case PohData.EXIT:
			case PohData.PORTAL:
			case PohData.FRAME:
				return this.showPortals ? PohData.LABEL[i] : null;
			case PohData.ALTAR:
				return this.showAltar ? PohData.LABEL[i] + " " + altarPercent(PohData.TIER[i],
					litInRoom(all, sceneBaseX, sceneBaseZ, loc.sceneTileX, loc.sceneTileZ)) + "%" : null;
			case PohData.UNLIT:
			case PohData.LIT:
				return this.showLights ? PohData.LABEL[i] : null;
			default:
				return this.showOther ? PohData.LABEL[i] : null;
		}
	}

	int colour(int kind) {
		switch (kind) {
			case PohData.EXIT:
			case PohData.PORTAL:
			case PohData.FRAME:
				return PluginConfig.parseColour(this.portalColour);
			case PohData.UNLIT:
				return PluginConfig.parseColour(this.unlitColour);
			case PohData.LIT:
				return PluginConfig.parseColour(this.litColour);
			default:
				return PluginConfig.parseColour(this.featureColour);
		}
	}

	private void draw(OverlayGraphics g) {
		if (!this.ctx.isLoggedIn() || this.found.isEmpty()) {
			return;
		}
		g.setFont(OverlayGraphics.fontFor(this.font));
		int baseX = this.ctx.sceneToWorldX(0);
		int baseZ = this.ctx.sceneToWorldZ(0);
		for (SceneLoc loc : this.found) {
			String text = this.label(loc, this.found, baseX, baseZ);
			if (text == null) {
				continue;
			}
			int fx = loc.sceneTileX * 128 + loc.width * 64;
			int fz = loc.sceneTileZ * 128 + loc.length * 64;
			if (this.ctx.project(fx, fz, LABEL_HEIGHT)) {
				g.textCentredOutlined(this.ctx.getProjectedX(), this.ctx.getProjectedY(), text,
					this.colour(PohData.KIND[PohData.indexOf(loc.id)]));
			}
		}
	}
}
