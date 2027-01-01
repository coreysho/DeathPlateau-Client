package jagex2.client.plugin.builtin;

import java.util.List;

import jagex2.client.plugin.Actor;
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
 * RuneLite's Drift Net: how full each net is, the shoals still to be chased, and Annette while there
 * is no net in your pack.
 *
 * AFTER RuneLite's driftnet plugin, Copyright (c) 2020, dekvall; BSD 2-Clause, see
 * resources/deathplateau/plugins/NOTICE.txt.
 *
 * A net is a multiloc on drift_net_state_1 or _2 - 0 not set, 1 set, 2 catching, 3 full - and its
 * fish are drift_net_caught_1 and _2, both in varps the server sends (fossil_sea.varp).
 *
 * NO "TAGGED TIMEOUT". RuneLite has to remember which shoal you chased and for how long. Here a
 * shoal you chase turns into fish_shoal_scared until it calms down, so an untagged one is simply one
 * that is still a fish_shoal, and there is nothing to time.
 */
@PluginDescriptor(
	name = "Drift Net",
	description = "Display information about drift nets",
	key = "drift-net",
	apiLevel = 20
)
public final class DriftNetPlugin extends Plugin {

	/** pack/loc.pack: drift_net_1, drift_net_2 and annette_loc. */
	static final int NET_1 = 28027;
	static final int NET_2 = 28028;
	static final int ANNETTE = 24241;

	/** pack/varbit.pack, the second net's one after the first's. */
	static final int STATE_VARBIT = 3820;
	static final int CAUGHT_VARBIT = 3824;

	/** pack/obj.pack: drift_net. */
	static final int DRIFT_NET = 14761;

	/** pack/npc.pack: fish_shoal, the one nobody has chased. */
	static final int SHOAL = 6075;

	static final int UNSET = 0;
	static final int FULL = 3;

	/** fossil_sea.constant's ^drift_net_holds. */
	static final int NET_HOLDS = 10;

	@ConfigItem(keyName = "showNetStatus", name = "Show net status",
		description = "Show net status and fish count")
	public boolean showNetStatus = true;

	@ConfigItem(keyName = "countColor", name = "Fish count color",
		description = "Color of the fish count text", colour = true)
	public String countColour = "FFFFFF";

	@ConfigItem(keyName = "highlightUntaggedFish", name = "Highlight untagged fish",
		description = "Highlight the untagged fish")
	public boolean highlightUntagged = true;

	@ConfigItem(keyName = "untaggedFishColor", name = "Untagged fish color",
		description = "Color of untagged fish", colour = true)
	public String untaggedColour = "00FFFF";

	@ConfigItem(keyName = "tagAnnette", name = "Tag Annette when no nets in inventory",
		description = "Tag Annette when no nets in inventory")
	public boolean tagAnnette = true;

	@ConfigItem(keyName = "annetteTagColor", name = "Annette tag color",
		description = "Color of Annette tag", colour = true)
	public String annetteColour = "FF0000";

	private List<SceneLoc> found;

	protected void startUp() {
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public void render(OverlayGraphics g) {
				DriftNetPlugin.this.draw(g);
			}
		});
	}

	protected void shutDown() {
		this.found = null;
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		this.found = null;
		// Your own copy of the chamber is the only place to fish with a net; the sea bed the copy is
		// made from has the same rings of rope in it, and RuneLite marks nothing there either.
		if (!this.ctx.isLoggedIn() || !this.ctx.hasVarbit(STATE_VARBIT)
				|| FossilMarks.sceneTouches(this.ctx, FossilMarks.SEA)) {
			return;
		}
		List<SceneLoc> locs = this.ctx.findLocs(new int[] { NET_1, NET_2, ANNETTE });
		for (int i = 0; i < locs.size(); i++) {
			if (locs.get(i).id != ANNETTE) {
				this.found = locs;
			}
		}
	}

	/** RuneLite's DriftNetStatus: yellow not set, green set or catching, red full. */
	static int colourOf(int state) {
		return state == UNSET ? 0xFFFF00 : state == FULL ? 0xFF0000 : 0x00FF00;
	}

	/** "7/10", or nothing over a net that is not set. */
	static String countText(int state, int caught) {
		return state == UNSET ? "" : caught + "/" + NET_HOLDS;
	}

	private void draw(OverlayGraphics g) {
		List<SceneLoc> locs = this.found;
		if (locs == null || !this.ctx.isLoggedIn()) {
			return;
		}
		g.setFont(OverlayGraphics.FONT_NORMAL);
		if (this.highlightUntagged) {
			int colour = PluginConfig.parseColour(this.untaggedColour);
			List<Actor> npcs = this.ctx.getNpcs();
			for (int i = 0; i < npcs.size(); i++) {
				Actor fish = npcs.get(i);
				if (fish.npcId == SHOAL) {
					FossilMarks.area(g, FossilMarks.footprint(this.ctx, fish.sceneTileX, fish.sceneTileZ, fish.size, fish.size),
						colour, FossilMarks.TILE_BORDER, 0x000000, FossilMarks.TILE_FILL_ALPHA);
				}
			}
		}
		for (int i = 0; i < locs.size(); i++) {
			SceneLoc loc = locs.get(i);
			if (loc.id == ANNETTE) {
				if (this.tagAnnette && !this.ctx.hasObj(DRIFT_NET)) {
					int colour = PluginConfig.parseColour(this.annetteColour);
					FossilMarks.area(g, FossilMarks.shape(this.ctx, loc), colour, FossilMarks.TILE_BORDER, 0x000000,
						FossilMarks.TILE_FILL_ALPHA);
				}
			} else if (this.showNetStatus) {
				int net = loc.id - NET_1;
				int state = this.ctx.getVarbit(STATE_VARBIT + net);
				FossilMarks.area(g, FossilMarks.shape(this.ctx, loc), colourOf(state), FossilMarks.TILE_BORDER, 0x000000,
					FossilMarks.TILE_FILL_ALPHA);
				String text = countText(state, this.ctx.getVarbit(CAUGHT_VARBIT + net));
				if (text.length() > 0 && this.ctx.project(loc.sceneTileX * FossilMarks.TILE + loc.width * 64,
						loc.sceneTileZ * FossilMarks.TILE + loc.length * 64, 0)) {
					g.textCentred(this.ctx.getProjectedX(), this.ctx.getProjectedY(), text,
						PluginConfig.parseColour(this.countColour));
				}
			}
		}
	}
}
