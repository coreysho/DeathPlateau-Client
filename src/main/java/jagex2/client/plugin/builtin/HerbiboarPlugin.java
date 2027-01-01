package jagex2.client.plugin.builtin;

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
 * RuneLite's Herbiboar: the rocks a trail starts from, the prints you have found, the thing to
 * search next, and the tunnel the herbiboar is hiding in.
 *
 * AFTER RuneLite's herbiboars plugin, Copyright (c) 2017, Tyler and (c) 2020, dekvall; BSD
 * 2-Clause, see resources/deathplateau/plugins/NOTICE.txt.
 *
 * ALL OF IT IS THE SERVER'S OWN STATE. A trail's prints are three multilocs on a varbit of its own
 * (herbiboar_trail_1 to _24): 3 to 6 is a trail that is showing. Where you have got to and what you
 * are looking for are herbiboar_place and herbiboar_target (fossil_island.varp): no place is no hunt,
 * a target is the number in the searched thing's own name, and a place without a target is the end
 * of the trail, where the tunnel is. RuneLite works the same three things out from its own table of
 * trails.
 */
@PluginDescriptor(
	name = "Herbiboar",
	description = "Highlight starting rocks, trails, and the objects to search at the end of each trail",
	key = "herbiboar",
	apiLevel = 20
)
public final class HerbiboarPlugin extends Plugin {

	/** The island's mushroom forest: map squares 57_59, 57_60, 58_59 and 58_60. */
	static final int[] FOREST = { 3648, 3776, 3775, 3903 };

	/** pack/varbit.pack: herbiboar_trail_1 to herbiboar_trail_24. */
	static final int TRAIL_VARBIT = 3521;
	static final int TRAILS = 24;

	/** The first state a trail's prints can be seen in; 1 and 2 are laid and not yet found. */
	static final int TRAIL_SEEN = 3;

	/** pack/varp.pack. */
	static final int PLACE_VARP = 3369;
	static final int TARGET_VARP = 3370;

	/** pack/loc.pack: herbiboar_tracks_31303 on, three to a trail. */
	static final int TRACKS = 23754;
	static final int TRACKS_EACH = 3;

	/** pack/loc.pack: herbiboar_start_1 to _5. */
	static final int START = 23914;
	static final int STARTS = 5;

	static final int TUNNEL = 23919;

	/** The things to search: the number in each one's name, and its pack/loc.pack id. */
	static final int[] SPOT_NUMBER = {
		30533, 30534, 30535, 30536, 30537, 30539, 30540, 30541, 30542, 30543, 30544, 30545, 30546,
		30547, 30549, 30550, 30551, 31479, 31480
	};
	static final int[] SPOT_LOC = {
		23920, 23921, 23922, 23923, 23924, 23925, 23926, 23927, 23928, 23929, 23930, 23931, 23932,
		23933, 23934, 23935, 23936, 24152, 24153
	};

	/** ~herbiboar_tunnel_at: {place, x, z}. */
	static final int[][] TUNNEL_AT = {
		{ 1, 3685, 3869 }, { 2, 3693, 3798 }, { 3, 3702, 3808 }, { 4, 3703, 3826 }, { 5, 3751, 3849 },
		{ 8, 3700, 3877 }, { 9, 3710, 3881 }, { 10, 3681, 3863 }, { 15, 3715, 3840 }
	};

	/** RuneLite's clickbox fill: a twelfth of the colour's own 255. */
	static final int CLICKBOX_ALPHA = 255 / 12;

	static final int NONE = 0;
	static final int KIND_START = 1;
	static final int KIND_TRAIL = 2;
	static final int KIND_OBJECT = 3;
	static final int KIND_TUNNEL = 4;

	@ConfigItem(keyName = "showStart", name = "Show start objects",
		description = "Show highlights for starting rocks and logs.")
	public boolean showStart = true;

	@ConfigItem(keyName = "showClickboxes", name = "Show clickboxes",
		description = "Show clickboxes on trail objects and tunnels instead of tiles.")
	public boolean showClickboxes = false;

	@ConfigItem(keyName = "colorStart", name = "Start color",
		description = "Color for rocks that start the trails.", colour = true)
	public String colorStart = "00FFFF";

	@ConfigItem(keyName = "showTunnel", name = "Show end tunnels",
		description = "Show highlights for tunnels with herbiboars.")
	public boolean showTunnel = true;

	@ConfigItem(keyName = "colorTunnel", name = "Tunnel color",
		description = "Color for tunnels with herbiboars.", colour = true)
	public String colorTunnel = "00FF00";

	@ConfigItem(keyName = "showObject", name = "Show trail objects",
		description = "Show highlights for mushrooms, mud, seaweed, etc.")
	public boolean showObject = true;

	@ConfigItem(keyName = "colorGameObject", name = "Trail object color",
		description = "Color for mushrooms, mud, seaweed, etc.", colour = true)
	public String colorObject = "00FFFF";

	@ConfigItem(keyName = "showTrail", name = "Show trail",
		description = "Show highlights for trail prints.")
	public boolean showTrail = true;

	@ConfigItem(keyName = "colorTrail", name = "Trail color",
		description = "Color for the trail prints.", colour = true)
	public String colorTrail = "FFFFFF";

	/** What the last tick's walk of the scene found, or null away from the forest. */
	private List<SceneLoc> found;

	private int place;
	private int target;
	private final int[] trail = new int[TRAILS];

	protected void startUp() {
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public void render(OverlayGraphics g) {
				HerbiboarPlugin.this.draw(g, false);
			}
		});
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_MINIMAP;
			}

			public void render(OverlayGraphics g) {
				HerbiboarPlugin.this.draw(g, true);
			}
		});
	}

	protected void shutDown() {
		this.found = null;
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (!this.ctx.isLoggedIn() || !FossilMarks.sceneTouches(this.ctx, FOREST)
				|| !this.ctx.hasVarbit(TRAIL_VARBIT)) {
			this.found = null;
			return;
		}
		this.place = this.ctx.getVarp(PLACE_VARP);
		this.target = this.ctx.getVarp(TARGET_VARP);
		for (int i = 0; i < TRAILS; i++) {
			this.trail[i] = this.ctx.getVarbit(TRAIL_VARBIT + i);
		}
		this.found = this.ctx.findLocs(ids());
	}

	/** Every loc this can ever mark. */
	static int[] ids() {
		int tracks = TRAILS * TRACKS_EACH;
		int[] out = new int[tracks + STARTS + 1 + SPOT_LOC.length];
		for (int i = 0; i < tracks; i++) {
			out[i] = TRACKS + i;
		}
		for (int i = 0; i < STARTS; i++) {
			out[tracks + i] = START + i;
		}
		out[tracks + STARTS] = TUNNEL;
		System.arraycopy(SPOT_LOC, 0, out, tracks + STARTS + 1, SPOT_LOC.length);
		return out;
	}

	/**
	 * What a loc is to the hunt as it stands, or NONE.
	 *
	 * A tunnel counts only at the place the trail ended: there are nine holes in the forest and the
	 * herbiboar is down one.
	 */
	static int kindOf(int id, int worldX, int worldZ, int place, int target, int[] trail) {
		if (id >= TRACKS && id < TRACKS + TRAILS * TRACKS_EACH) {
			return trail[(id - TRACKS) / TRACKS_EACH] >= TRAIL_SEEN ? KIND_TRAIL : NONE;
		}
		if (id >= START && id < START + STARTS) {
			return place == 0 ? KIND_START : NONE;
		}
		if (place == 0) {
			return NONE;
		}
		if (id == TUNNEL) {
			for (int i = 0; target == 0 && i < TUNNEL_AT.length; i++) {
				if (TUNNEL_AT[i][0] == place) {
					return TUNNEL_AT[i][1] == worldX && TUNNEL_AT[i][2] == worldZ ? KIND_TUNNEL : NONE;
				}
			}
			return NONE;
		}
		for (int i = 0; target != 0 && i < SPOT_LOC.length; i++) {
			if (SPOT_LOC[i] == id) {
				return SPOT_NUMBER[i] == target ? KIND_OBJECT : NONE;
			}
		}
		return NONE;
	}

	/** The colour a kind is marked in, or null when the player has it switched off. */
	String colourFor(int kind) {
		switch (kind) {
			case KIND_START:
				return this.showStart ? this.colorStart : null;
			case KIND_TRAIL:
				return this.showTrail ? this.colorTrail : null;
			case KIND_OBJECT:
				return this.showObject ? this.colorObject : null;
			case KIND_TUNNEL:
				return this.showTunnel ? this.colorTunnel : null;
			default:
				return null;
		}
	}

	private void draw(OverlayGraphics g, boolean minimap) {
		List<SceneLoc> locs = this.found;
		if (locs == null || !this.ctx.isLoggedIn()) {
			return;
		}
		for (int i = 0; i < locs.size(); i++) {
			SceneLoc loc = locs.get(i);
			int kind = kindOf(loc.id, this.ctx.sceneToWorldX(loc.sceneTileX), this.ctx.sceneToWorldZ(loc.sceneTileZ),
				this.place, this.target, this.trail);
			String hex = this.colourFor(kind);
			if (hex == null) {
				continue;
			}
			int colour = PluginConfig.parseColour(hex);
			boolean clickbox = this.showClickboxes && (kind == KIND_OBJECT || kind == KIND_TUNNEL);
			if (minimap) {
				// RuneLite draws a clickbox instead of the whole tile overlay, its dot included.
				if (!clickbox) {
					FossilMarks.dot(this.ctx, g, loc, colour);
				}
			} else if (clickbox) {
				FossilMarks.area(g, FossilMarks.shape(this.ctx, loc), colour, 1, colour, CLICKBOX_ALPHA);
			} else {
				FossilMarks.tile(this.ctx, g, loc, colour);
			}
		}
	}
}
