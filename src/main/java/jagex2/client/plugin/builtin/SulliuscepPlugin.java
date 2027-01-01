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
 * The Plugin Hub's Sulliuscep run: the mushroom that is up, the vines in the way, and the mud pit
 * while there is nothing in it.
 *
 * AFTER tictac7x-sulliuscep, Copyright (c) 2021, TicTac7x; BSD 2-Clause, see
 * resources/deathplateau/plugins/NOTICE.txt. The six mushrooms and the eight vines are the plugin's
 * own list, every one of them checked against this map.
 */
@PluginDescriptor(
	name = "Sulliuscep run",
	description = "Helpful clickboxes for sulliuscep run",
	key = "sulliuscep",
	apiLevel = 20
)
public final class SulliuscepPlugin extends Plugin {

	static final String ALL = "All";
	static final String NEXT = "Next";
	static final String OFF = "None";

	/** The swamp and the forest above it: map squares 57_57 to 57_60, RuneLite's 14649 to 14652. */
	static final int[] SWAMP = { 3648, 3648, 3711, 3903 };

	/** pack/varbit.pack: fossil_sulliuscep, which mushroom is up (0 to 5), and fossil_pit_filled. */
	static final int ACTIVE_VARBIT = 3723;
	static final int PIT_VARBIT = 3724;

	// pack/loc.pack.
	static final int VINES = 23999;
	static final int THICK_VINE = 24001;
	static final int THICK_VINES = 24002;
	static final int SULLIUSCEP_1 = 25668;
	static final int MUD_PIT = 25674;

	/** Where each mushroom stands, in the order the varbit counts them: {x, z}. */
	static final int[][] SULLIUSCEPS = {
		{ 3683, 3758 }, { 3678, 3733 }, { 3683, 3775 }, { 3663, 3781 }, { 3663, 3802 }, { 3678, 3806 }
	};

	/** {loc, x, z, the mushroom it is on the way to}. */
	static final int[][] OBSTACLES = {
		{ THICK_VINE, 3678, 3743, 1 },
		{ THICK_VINES, 3669, 3746, 2 }, { THICK_VINES, 3671, 3760, 2 }, { THICK_VINES, 3672, 3764, 2 },
		{ VINES, 3674, 3771, 3 },
		{ THICK_VINES, 3666, 3788, 4 }, { THICK_VINES, 3670, 3792, 4 }, { THICK_VINE, 3672, 3801, 4 }
	};

	/** The plugin draws in its colours at 40 of 255, and the line round them at 70: here the line is solid. */
	static final int FILL_ALPHA = 40;

	static final String WARNING = "MUD PIT EMPTY!";

	@ConfigItem(keyName = "sulliuscep", name = "Sulliuscep color",
		description = "Choose the color of the sulliuscep.", colour = true)
	public String sulliuscepColour = "00FF00";

	@ConfigItem(keyName = "obstacles", name = "Highlighted obstacles",
		description = "Select which obstacles to highlight.", choices = { ALL, NEXT, OFF })
	public String obstacles = ALL;

	@ConfigItem(keyName = "obstacles_color", name = "Obstacles",
		description = "Choose the color of the obstacles.", colour = true)
	public String obstaclesColour = "FF9600";

	@ConfigItem(keyName = "mudpit_widget", name = "Show empty warning",
		description = "Show warning if the mud pit is empty and needs to be filled with mushrooms.")
	public boolean showWarning = true;

	@ConfigItem(keyName = "mudpit_color", name = "Mud pit color",
		description = "Choose the color of the mud pit.", colour = true)
	public String mudPitColour = "FF0000";

	private List<SceneLoc> found;
	private int active;
	private boolean pitFilled;

	protected void startUp() {
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public void render(OverlayGraphics g) {
				SulliuscepPlugin.this.draw(g);
			}
		});
		this.addOverlay(new Overlay() {

			public boolean movable() {
				return true;
			}

			public void render(OverlayGraphics g) {
				SulliuscepPlugin.this.warn(g);
			}
		});
	}

	protected void shutDown() {
		this.found = null;
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (!this.ctx.isLoggedIn() || !FossilMarks.sceneTouches(this.ctx, SWAMP)
				|| !this.ctx.hasVarbit(ACTIVE_VARBIT)) {
			this.found = null;
			return;
		}
		this.active = this.ctx.getVarbit(ACTIVE_VARBIT);
		this.pitFilled = this.ctx.getVarbit(PIT_VARBIT) == 1;
		this.found = this.ctx.findLocs(new int[] { VINES, THICK_VINE, THICK_VINES, SULLIUSCEP_1, SULLIUSCEP_1 + 1,
			SULLIUSCEP_1 + 2, SULLIUSCEP_1 + 3, SULLIUSCEP_1 + 4, SULLIUSCEP_1 + 5, MUD_PIT });
	}

	/** The colour setting a loc is marked in as the run stands, or null for not marked. */
	String colourFor(int id, int worldX, int worldZ, int active, boolean pitFilled) {
		if (id == MUD_PIT) {
			return pitFilled ? null : this.mudPitColour;
		}
		if (id >= SULLIUSCEP_1 && id < SULLIUSCEP_1 + SULLIUSCEPS.length) {
			return active >= 0 && active < SULLIUSCEPS.length && SULLIUSCEPS[active][0] == worldX
				&& SULLIUSCEPS[active][1] == worldZ ? this.sulliuscepColour : null;
		}
		for (int i = 0; !OFF.equals(this.obstacles) && i < OBSTACLES.length; i++) {
			int[] o = OBSTACLES[i];
			if (o[0] == id && o[1] == worldX && o[2] == worldZ) {
				return !NEXT.equals(this.obstacles) || o[3] == active ? this.obstaclesColour : null;
			}
		}
		return null;
	}

	private void draw(OverlayGraphics g) {
		List<SceneLoc> locs = this.found;
		if (locs == null || !this.ctx.isLoggedIn()) {
			return;
		}
		for (int i = 0; i < locs.size(); i++) {
			SceneLoc loc = locs.get(i);
			String hex = this.colourFor(loc.id, this.ctx.sceneToWorldX(loc.sceneTileX),
				this.ctx.sceneToWorldZ(loc.sceneTileZ), this.active, this.pitFilled);
			if (hex != null) {
				int colour = PluginConfig.parseColour(hex);
				FossilMarks.area(g, FossilMarks.shape(this.ctx, loc), colour, 1, colour, FILL_ALPHA);
			}
		}
	}

	private void warn(OverlayGraphics g) {
		if (this.found == null || !this.showWarning || this.pitFilled || !this.ctx.isLoggedIn()) {
			return;
		}
		g.setFont(OverlayGraphics.FONT_NORMAL);
		int width = Math.max(129, g.textWidth(WARNING) + 8);
		int height = g.lineHeight() + 8;
		g.fillAlpha(X, Y, width, height, PluginConfig.parseColour(this.mudPitColour), FILL_ALPHA);
		g.textCentred(X + width / 2, Y + 4 + g.lineHeight() - 2, WARNING, 0xFFFFFF);
	}

	/** RuneLite's top left: in from the edge, and under the line that says what a click would do. */
	static final int X = 5;
	static final int Y = 20;
}
