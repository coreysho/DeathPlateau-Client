package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.Actor;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.SceneLoc;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.GameTick;
import jagex2.client.plugin.event.MenuOptionClicked.Target;

/**
 * The Plugin Hub's Underwater Agility: the sea bed's obstacles, currents, bubbles, holes, puffer fish
 * and the chest or clam that is open, how long until the next one opens, and the oxygen you have
 * left. Everything is off until it is asked for, as it is there.
 *
 * AFTER underwateragility, Copyright (c) 2024, roundshoe; BSD 2-Clause, see
 * resources/deathplateau/plugins/NOTICE.txt. The pairs of holes and the chests with a bubble beside
 * them are the plugin's own lists, checked against this map.
 *
 * WHAT IS DIFFERENT, and why:
 * - One colour for each thing rather than an outline and a fill: the fill is the same colour at the
 *   plugin's own strength. A current has the fill alone, as there.
 * - Tears are counted from the game's line for finding one, not the animation.
 * - No "Replace Swim Animation", "Hide Water Widget" or "Hide Scenery": nothing a plugin may do here
 *   changes a player's animation or takes scenery out, and this game draws no water over the screen.
 * - The panel has no menu of its own to reset the tears from. They start again when you go back
 *   under water.
 */
@PluginDescriptor(
	name = "Underwater Agility",
	description = "A plugin for Underwater Agility.",
	key = "underwateragility",
	apiLevel = 31
)
public final class UnderwaterAgilityPlugin extends Plugin {

	static final String OFF = "Off";
	static final String PERCENT = "Percent";
	static final String TICKS = "Ticks";
	static final String CLICKBOX = "Clickbox";
	static final String TILE = "Tile";
	static final String SCENE = "Scene";
	static final String MINIMAP = "Minimap";
	static final String BOTH = "Both";
	static final String SHIFT = "Shift";
	static final String CTRL = "Ctrl";
	static final String ALT = "Alt";

	/** UWAConfig.DEFAULT_ALPHA. */
	static final int FILL_ALPHA = 40;

	/** ^fossil_chest_ticks: how long a chest or clam stays open before the next one. */
	static final int CHEST_TICKS = 100;

	/** ^fossil_oxygen_ticks: a hundredth of your oxygen goes every three ticks. */
	static final int OXYGEN_TICKS = 3;

	/** pack/obj.pack: mermaids_tear. */
	static final int TEAR = 14763;

	static final String TEAR_LINE = "You find a mermaid's tear, and another that glistens.";

	// pack/loc.pack.
	static final int[] OBSTACLES = { 24230, 24233, 24235 }; // fossil_sea_tunnel, _crack, _gap
	static final int[] CURRENTS = { 24210, 24211, 24212, 24213, 24214 }; // osrsloc_30779 to 30782, fossil_current
	static final int[] BUBBLES = { 24229 }; // fossil_air_bubble
	static final int[] HOLES = { 24237 }; // fossil_sea_hole
	static final int[] CHESTS = { 28004, 28005 }; // fossil_clam_open, fossil_sea_chest_open

	/** pack/npc.pack: puffer_fish. */
	static final int PUFFER = 6073;

	/** The holes that lead to each other: {x, z, x, z}. */
	static final int[][] HOLE_PAIRS = {
		{ 3772, 10267, 3823, 10247 }, { 3772, 10280, 3816, 10271 }, { 3789, 10298, 3833, 10289 },
		{ 3754, 10241, 3779, 10241 }, { 3779, 10277, 3716, 10243 }
	};

	/** Chests and clams with a bubble near enough to breathe at. */
	static final int[][] BUBBLE_CHESTS = {
		{ 3742, 10242 }, { 3744, 10242 }, { 3751, 10267 }, { 3752, 10269 }, { 3753, 10266 }, { 3760, 10259 },
		{ 3766, 10264 }, { 3777, 10279 }, { 3779, 10274 }, { 3782, 10254 }, { 3782, 10256 }, { 3785, 10266 },
		{ 3787, 10254 }, { 3791, 10255 }, { 3804, 10265 }, { 3811, 10261 }, { 3813, 10249 }, { 3814, 10270 },
		{ 3815, 10285 }, { 3816, 10267 }, { 3817, 10284 }, { 3818, 10270 }, { 3821, 10248 }, { 3833, 10243 }
	};

	@ConfigItem(keyName = "oxygenBar", name = "Oxygen Overlay",
		description = "Overlay oxygen on the player.", choices = { OFF, PERCENT, TICKS })
	public String oxygenBar = OFF;

	@ConfigItem(keyName = "obstaclesOverlay", name = "Obstacle Overlay",
		description = "Overlay obstacle clickboxes.", choices = { OFF, CLICKBOX, TILE })
	public String obstaclesOverlay = OFF;

	@ConfigItem(keyName = "currentOverlay", name = "Current Overlay", description = "Outline currents.")
	public boolean currentOverlay = false;

	@ConfigItem(keyName = "bubbleOverlay", name = "Bubble Overlay",
		description = "Overlay bubbles.", choices = { OFF, SCENE, MINIMAP, BOTH })
	public String bubbleOverlay = OFF;

	@ConfigItem(keyName = "chestClamOverlay", name = "Chest/Clam Overlay",
		description = "Outline active chest/clam.", choices = { OFF, SCENE, MINIMAP, BOTH })
	public String chestClamOverlay = OFF;

	@ConfigItem(keyName = "holeOverlay", name = "Hole Overlay",
		description = "Outline holes.", choices = { OFF, SCENE, MINIMAP, BOTH })
	public String holeOverlay = OFF;

	@ConfigItem(keyName = "pufferFishOverlay", name = "Puffer Fish Overlay",
		description = "Overlay puffer fish.", choices = { OFF, SCENE, MINIMAP, BOTH })
	public String pufferFishOverlay = OFF;

	@ConfigItem(keyName = "chestClamTimer", name = "Chest/Clam Timer",
		description = "Display an infobox timer when the chest/clam moves.")
	public boolean chestClamTimer = false;

	@ConfigItem(keyName = "chestClamLine", name = "Chest/Clam Line",
		description = "Draw a line between the player and the chest/clam.")
	public boolean chestClamLine = false;

	@ConfigItem(keyName = "holeLines", name = "Hole Lines",
		description = "Draw lines between connecting holes.")
	public boolean holeLines = false;

	@ConfigItem(keyName = "linesPressKey", name = "Lines Require Key Press",
		description = "Draw lines only while holding down configured key.")
	public boolean linesPressKey = false;

	@ConfigItem(keyName = "linesKey", name = "Lines Key",
		description = "The key to press to draw lines.", choices = { SHIFT, CTRL, ALT })
	public String linesKey = SHIFT;

	@ConfigItem(keyName = "hideOxygenWidget", name = "Hide Oxygen Widget",
		description = "Hide the oxygen widget.")
	public boolean hideOxygenWidget = false;

	@ConfigItem(keyName = "informationPanelOverlay", name = "Information Panel Overlay",
		description = "Display an information panel overlay.")
	public boolean informationPanelOverlay = false;

	@ConfigItem(keyName = "infoPanelTicks", name = "Panel: Ticks Until Switch",
		description = "Show ticks remaining until next chest/clam switch.")
	public boolean infoPanelTicks = true;

	@ConfigItem(keyName = "infoPanelDistance", name = "Panel: Distance From Chest",
		description = "Show distance between player's tile and active chest/clam.")
	public boolean infoPanelDistance = true;

	@ConfigItem(keyName = "infoPanelOxygen", name = "Panel: Oxygen Ticks",
		description = "Show oxygen ticks remaining.")
	public boolean infoPanelOxygen = true;

	@ConfigItem(keyName = "infoPanelTearsPerHour", name = "Panel: Tears Per Hour",
		description = "Show number of successful thieves per hour.")
	public boolean infoPanelTearsPerHour = true;

	@ConfigItem(keyName = "infoPanelElapsed", name = "Panel: Elapsed",
		description = "Show time elapsed.")
	public boolean infoPanelElapsed = true;

	@ConfigItem(keyName = "infoPanelBubble", name = "Panel: Bubbles Nearby",
		description = "Show if there is a bubble nearby the active chest.")
	public boolean infoPanelBubble = true;

	@ConfigItem(keyName = "obstaclesColor", name = "Obstacle color",
		description = "Obstacle outline and fill color.", colour = true)
	public String obstaclesColour = "00FF00";

	@ConfigItem(keyName = "currentColor", name = "Current color",
		description = "Current fill color.", colour = true)
	public String currentColour = "FF0000";

	@ConfigItem(keyName = "bubbleColor", name = "Bubble color",
		description = "Bubbles outline and fill color.", colour = true)
	public String bubbleColour = "00FFFF";

	@ConfigItem(keyName = "chestClamColor", name = "Chest/Clam color",
		description = "Chest/clam outline and fill color.", colour = true)
	public String chestClamColour = "FF00FF";

	@ConfigItem(keyName = "holeColor", name = "Hole color",
		description = "Hole outline and fill color.", colour = true)
	public String holeColour = "FFFF00";

	@ConfigItem(keyName = "pufferFishColor", name = "Puffer Fish color",
		description = "Puffer fish outline color.", colour = true)
	public String pufferFishColour = "0000FF";

	/** What the last tick's walk found, or null away from the sea bed. */
	private List<SceneLoc> found;

	/** Where the arrow points, as a world {x, z}, or null. */
	private int[] target;

	int ticksRemaining = -1;
	int distance = -1;
	boolean bubbleNearby;

	int oxygen = -1;
	int oxygenTicks;

	int tears;
	long firstTear;

	private InfoBox timer;

	protected void startUp() {
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public void render(OverlayGraphics g) {
				UnderwaterAgilityPlugin.this.drawScene(g);
			}
		});
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_MINIMAP;
			}

			public void render(OverlayGraphics g) {
				UnderwaterAgilityPlugin.this.drawMinimap(g);
			}
		});
		this.addOverlay(new Overlay() {

			public boolean movable() {
				return true;
			}

			public void render(OverlayGraphics g) {
				UnderwaterAgilityPlugin.this.drawPanel(g);
			}
		});
	}

	protected void shutDown() {
		this.leave();
	}

	/** Out of the water: everything that was about this swim goes. */
	private void leave() {
		this.found = null;
		this.target = null;
		this.ticksRemaining = -1;
		this.distance = -1;
		this.bubbleNearby = false;
		this.oxygen = -1;
		this.oxygenTicks = 0;
		this.tears = 0;
		this.firstTear = 0;
		this.dropTimer();
		this.setHiddenComponents(null);
	}

	private void dropTimer() {
		if (this.timer != null) {
			this.removeInfoBox(this.timer);
			this.timer = null;
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (event.type == 0 && this.found != null && TEAR_LINE.equals(SkillingSession.plain(event.message))) {
			if (this.tears++ == 0) {
				this.firstTear = System.currentTimeMillis();
			}
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (!this.ctx.isLoggedIn() || !FossilMarks.sceneTouches(this.ctx, FossilMarks.SEA)) {
			if (this.found != null) {
				this.leave();
			}
			return;
		}
		this.setHiddenComponents(this.hideOxygenWidget
			? new int[] { FossilMarks.OXYGEN_PANEL, FossilMarks.OXYGEN_RED_PANEL } : null);
		this.breathe(FossilMarks.oxygen(this.ctx));
		this.aim(this.ctx.getHintArrowTile());
		if (this.target != null) {
			this.distance = Math.max(Math.abs(this.ctx.getWorldX() - this.target[0]),
				Math.abs(this.ctx.getWorldZ() - this.target[1]));
		}
		this.updateTimer();
		this.found = this.ctx.findLocs(join(new int[][] { OBSTACLES, CURRENTS, BUBBLES, HOLES, CHESTS }));
	}

	/** One tick's breath. A fresh reading sets the ticks; between two readings they run down. */
	void breathe(int now) {
		if (now != this.oxygen) {
			this.oxygen = now;
			this.oxygenTicks = now < 0 ? 0 : now * OXYGEN_TICKS;
		} else if (now < 100 && this.oxygenTicks > 0) {
			this.oxygenTicks--;
		}
	}

	/** One tick of the chest's clock, which starts again whenever the arrow points somewhere new. */
	void aim(int[] tile) {
		if (this.ticksRemaining >= 0) {
			this.ticksRemaining--;
		}
		if (tile == null) {
			this.target = null;
			return;
		}
		if (this.target != null && this.target[0] == tile[0] && this.target[1] == tile[1]) {
			return;
		}
		this.target = tile;
		this.ticksRemaining = CHEST_TICKS;
		this.bubbleNearby = hasBubble(tile[0], tile[1]);
	}

	static boolean hasBubble(int x, int z) {
		for (int i = 0; i < BUBBLE_CHESTS.length; i++) {
			if (BUBBLE_CHESTS[i][0] == x && BUBBLE_CHESTS[i][1] == z) {
				return true;
			}
		}
		return false;
	}

	private void updateTimer() {
		if (!this.chestClamTimer || this.ticksRemaining <= 0) {
			this.dropTimer();
			return;
		}
		if (this.timer == null) {
			this.timer = new InfoBox("Underwater Agility").setObjIcon(TEAR).setTooltip("Underwater Agility");
			this.addInfoBox(this.timer);
		}
		this.timer.setText(clock(this.ticksRemaining));
	}

	/** Ticks as RuneLite's Timer writes them: "1:00", "0:59". */
	static String clock(int ticks) {
		int seconds = (ticks * 3 + 4) / 5;
		return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
	}

	static int[] join(int[][] lists) {
		int n = 0;
		for (int i = 0; i < lists.length; i++) {
			n += lists[i].length;
		}
		int[] out = new int[n];
		n = 0;
		for (int i = 0; i < lists.length; i++) {
			System.arraycopy(lists[i], 0, out, n, lists[i].length);
			n += lists[i].length;
		}
		return out;
	}

	static boolean has(int[] list, int id) {
		for (int i = 0; i < list.length; i++) {
			if (list[i] == id) {
				return true;
			}
		}
		return false;
	}

	static boolean onScene(String style) {
		return SCENE.equals(style) || BOTH.equals(style);
	}

	static boolean onMinimap(String style) {
		return MINIMAP.equals(style) || BOTH.equals(style);
	}

	/** Whether the lines are up: always, or only with the key held when the player asked for that. */
	boolean linesShown() {
		if (!this.linesPressKey) {
			return true;
		}
		return CTRL.equals(this.linesKey) ? this.ctx.isCtrlHeld()
			: ALT.equals(this.linesKey) ? this.ctx.isAltHeld() : this.ctx.isShiftHeld();
	}

	// ------------------------------------------------------------------ the scene

	private void drawScene(OverlayGraphics g) {
		List<SceneLoc> locs = this.found;
		if (locs == null || !this.ctx.isLoggedIn()) {
			return;
		}
		for (int i = 0; this.currentOverlay && i < locs.size(); i++) {
			if (has(CURRENTS, locs.get(i).id)) {
				FossilMarks.area(g, FossilMarks.footprint(this.ctx, locs.get(i)), 0, 0,
					PluginConfig.parseColour(this.currentColour), FILL_ALPHA);
			}
		}
		if ((this.holeLines || this.chestClamLine) && this.linesShown()) {
			for (int i = 0; this.holeLines && i < HOLE_PAIRS.length; i++) {
				int[] p = HOLE_PAIRS[i];
				this.worldLine(g, p[0], p[1], p[2], p[3], 0x00FFFF);
			}
			if (this.chestClamLine && this.target != null) {
				this.worldLine(g, this.ctx.getWorldX(), this.ctx.getWorldZ(), this.target[0], this.target[1], 0xFF00FF);
			}
		}
		for (int i = 0; i < locs.size(); i++) {
			SceneLoc loc = locs.get(i);
			if (has(OBSTACLES, loc.id)) {
				if (!OFF.equals(this.obstaclesOverlay)) {
					this.mark(g, CLICKBOX.equals(this.obstaclesOverlay) ? FossilMarks.shape(this.ctx, loc)
						: FossilMarks.footprint(this.ctx, loc), this.obstaclesColour);
				}
			} else if (has(BUBBLES, loc.id)) {
				if (onScene(this.bubbleOverlay)) {
					this.mark(g, FossilMarks.footprint(this.ctx, loc), this.bubbleColour);
				}
			} else if (has(HOLES, loc.id)) {
				if (onScene(this.holeOverlay)) {
					this.mark(g, FossilMarks.shape(this.ctx, loc), this.holeColour);
				}
			} else if (has(CHESTS, loc.id) && onScene(this.chestClamOverlay)) {
				int colour = PluginConfig.parseColour(this.chestClamColour);
				this.ctx.drawOutline(g, new Target(Target.LOC, loc.id, 0, loc.sceneTileX, loc.sceneTileZ), colour, 255, 3, 4);
				FossilMarks.area(g, FossilMarks.shape(this.ctx, loc), 0, 0, colour, FILL_ALPHA);
			}
		}
		if (onScene(this.pufferFishOverlay)) {
			int[] fish = this.ctx.findNpcs(new int[] { PUFFER });
			for (int i = 0; i < fish.length; i++) {
				this.ctx.drawOutline(g, new Target(Target.NPC, PUFFER, 0, -1, -1, fish[i]),
					PluginConfig.parseColour(this.pufferFishColour), 255, 2, 4);
			}
		}
		this.drawOxygen(g);
	}

	private void mark(OverlayGraphics g, int[] shape, String hex) {
		int colour = PluginConfig.parseColour(hex);
		FossilMarks.area(g, shape, colour, 1, colour, FILL_ALPHA);
	}

	/** What the oxygen overlay says, or null for nothing. */
	static String oxygenText(String style, int oxygen, int ticks) {
		if (oxygen <= 0 || OFF.equals(style)) {
			return null;
		}
		return TICKS.equals(style) ? String.valueOf(ticks) : oxygen + "%";
	}

	/** Red with none left, green with all of it. */
	static int oxygenColour(int oxygen) {
		int green = 255 * Math.max(0, Math.min(100, oxygen)) / 100;
		return 255 - green << 16 | green << 8;
	}

	private void drawOxygen(OverlayGraphics g) {
		String text = oxygenText(this.oxygenBar, this.oxygen, this.oxygenTicks);
		Actor me = text == null ? null : this.ctx.getActor(this.ctx.getLocalEntity());
		if (me != null && this.ctx.project(me.sceneX, me.sceneZ, 0)) {
			g.setFont(OverlayGraphics.FONT_BOLD);
			g.textCentredOutlined(this.ctx.getProjectedX(), this.ctx.getProjectedY(), text, oxygenColour(this.oxygen));
		}
	}

	/**
	 * A line along the sea bed between the middles of two world tiles, as much of it as is loaded.
	 *
	 * IN STEPS OF A TILE. The plugin draws one straight stroke and gives up when either end is behind
	 * the camera, which over this sea bed is most of the time; a step that cannot be placed is left
	 * out instead, and the rest of the line still says which way to go.
	 */
	private void worldLine(OverlayGraphics g, int x0, int z0, int x1, int z1, int colour) {
		int steps = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(z1 - z0)));
		boolean had = false;
		int px = 0;
		int py = 0;
		int sx0 = this.ctx.worldToSceneX(x0) * FossilMarks.TILE + 64;
		int sz0 = this.ctx.worldToSceneZ(z0) * FossilMarks.TILE + 64;
		int dx = (x1 - x0) * FossilMarks.TILE;
		int dz = (z1 - z0) * FossilMarks.TILE;
		for (int i = 0; i <= steps; i++) {
			int x = sx0 + dx * i / steps;
			int z = sz0 + dz * i / steps;
			boolean placed = this.ctx.isInScene(x >> 7, z >> 7) && this.ctx.project(x, z, 0);
			if (placed) {
				int nx = this.ctx.getProjectedX();
				int ny = this.ctx.getProjectedY();
				if (had) {
					TileIndicatorsPlugin.line(g, px, py, nx, ny, colour);
				}
				px = nx;
				py = ny;
			}
			had = placed;
		}
	}

	// ------------------------------------------------------------------ the minimap

	private void drawMinimap(OverlayGraphics g) {
		List<SceneLoc> locs = this.found;
		if (locs == null || !this.ctx.isLoggedIn()) {
			return;
		}
		for (int i = 0; i < locs.size(); i++) {
			SceneLoc loc = locs.get(i);
			String hex = has(BUBBLES, loc.id) && onMinimap(this.bubbleOverlay) ? this.bubbleColour
				: has(HOLES, loc.id) && onMinimap(this.holeOverlay) ? this.holeColour
				: has(CHESTS, loc.id) && onMinimap(this.chestClamOverlay) ? this.chestClamColour : null;
			if (hex != null) {
				FossilMarks.dot(this.ctx, g, loc, PluginConfig.parseColour(hex));
			}
		}
		if (onMinimap(this.pufferFishOverlay)) {
			List<Actor> npcs = this.ctx.getNpcs();
			for (int i = 0; i < npcs.size(); i++) {
				if (npcs.get(i).npcId == PUFFER) {
					FossilMarks.dot(this.ctx, g, npcs.get(i).sceneX, npcs.get(i).sceneZ,
						PluginConfig.parseColour(this.pufferFishColour));
				}
			}
		}
	}

	// ------------------------------------------------------------------ the panel

	static final String TITLE = "Underwater Agility";
	static final int PANEL_WIDTH = 129;
	static final int MARGIN = 5;

	/** The panel's lines, {left, right}, for the ones that are switched on. */
	List<String[]> panelLines(long now) {
		List<String[]> out = new ArrayList<String[]>();
		if (this.infoPanelTicks) {
			out.add(new String[] { "Ticks:", this.ticksRemaining >= 0 ? String.valueOf(this.ticksRemaining) : "?" });
		}
		if (this.infoPanelDistance) {
			out.add(new String[] { "Distance:", this.distance >= 0 ? String.valueOf(this.distance) : "?" });
		}
		if (this.infoPanelOxygen) {
			out.add(new String[] { "Oxygen:", String.valueOf(this.oxygenTicks) });
		}
		long elapsed = this.tears > 0 ? Math.max(0, now - this.firstTear) : -1;
		if (this.infoPanelTearsPerHour) {
			out.add(new String[] { "Tears:", elapsed > 0
				? Math.round(this.tears * 3600000.0 / elapsed) + " / hr" : "?" });
		}
		if (this.infoPanelElapsed) {
			out.add(new String[] { "Elapsed:", elapsed < 0 ? "?" : two(elapsed / 60000) + ":" + two(elapsed / 1000 % 60) });
		}
		if (this.infoPanelBubble) {
			out.add(new String[] { "Bubble:", this.bubbleNearby ? "Yes" : "No" });
		}
		return out;
	}

	private static String two(long n) {
		return n < 10 ? "0" + n : String.valueOf(n);
	}

	private void drawPanel(OverlayGraphics g) {
		if (!this.informationPanelOverlay || this.found == null || !this.ctx.isLoggedIn()) {
			return;
		}
		List<String[]> lines = this.panelLines(System.currentTimeMillis());
		g.setFont(OverlayGraphics.FONT_NORMAL);
		int line = g.lineHeight() + 2;
		int height = 8 + line * (lines.size() + 1);
		int x = g.width() - PANEL_WIDTH - MARGIN;
		int y = g.height() - height - MARGIN;
		g.fillAlpha(x, y, PANEL_WIDTH, height, 0x000000, 160);
		g.box(x, y, PANEL_WIDTH, height, 0x5A5A5A);
		int base = y + 4 + g.lineHeight();
		g.textCentred(x + PANEL_WIDTH / 2, base, TITLE, 0x00FFFF);
		for (int i = 0; i < lines.size(); i++) {
			String[] row = lines.get(i);
			base += line;
			g.text(x + 4, base, row[0], 0xFFFFFF);
			g.textRight(x + PANEL_WIDTH - 4, base, row[1],
				"Bubble:".equals(row[0]) ? this.bubbleNearby ? 0x00FF00 : 0xFF0000 : 0xFFFFFF);
		}
	}
}
