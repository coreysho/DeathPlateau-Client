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
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * RuneLite's NPC Aggression Timer: how long until the monsters round you stop attacking, and the
 * lines you must not cross for that to keep counting.
 *
 * THE RULE IS THIS SERVER'S, read from Engine-TS rather than assumed from Old School - see
 * AggressionArea, which keeps it. It turns out to be Old School's: ten minutes (1000 ticks) and a
 * box ten tiles each way round two remembered tiles, the plane ignored. Two things differ, and the
 * plugin follows the server on both:
 * <ul>
 * <li>THE WILDERNESS HAS NO TOLERANCE here (Npc.huntPlayers skips the check inside it), so the
 *     timer and lines are not shown there - nothing in the Wilderness ever calms down. The counter
 *     still runs, as the server's does, so leaving it shows the right time.</li>
 * <li>A JUMP keeps both tiles at the landing (the engine's moveSpeed INSTANT branch), so a
 *     ladder, a spell or a level change calibrates the plugin outright - where RuneLite has to
 *     wait for a second reset. A long same-level placement is the one thing the client cannot
 *     name (see AggressionArea), and both answers are carried until they agree.</li>
 * </ul>
 *
 * THE COUNTER COUNTS TICKS, NOT SECONDS. The server's only goes up while your client is connected,
 * one per tick; a tick that runs long runs long for both. So does this: a game tick here is one
 * PLAYER_INFO from the server, which is the tick it counted.
 *
 * SAVED OVER A LOGOUT, as RuneLite saves it and as the engine does - the player save keeps the two
 * tiles and the counter (Player.ts afkZones), and time offline does not count. Logging back in on
 * the tile you left picks up where it stopped; anywhere else, it starts blind.
 *
 * WHEN IT SHOWS, RuneLite's choice: always, or only while an npc named in the list (with * for any
 * letters) - or your slayer task's monster - is in view.
 *
 * LEFT OUT: RuneLite skips npcs you outlevel by double when deciding whether to show. This server
 * applies that rule only to some hunts (check_nottoostrong=outside_wilderness: cowardly, ranged and
 * the like) and not to aggressive_melee, aggressive_ranged or the God Wars armies, and the client
 * cannot see an npc's hunt. A listed npc you outlevel shows the timer anyway - harmless, where
 * hiding it from a God Wars bodyguard who still hits you would not be.
 */
@PluginDescriptor(
	name = "NPC Aggression Timer",
	description = "Highlights the unaggressive area of NPCs nearby and the time until it takes effect",
	key = "npcunaggroarea",
	apiLevel = 28
)
public final class NpcAggroAreaPlugin extends Plugin {

	/** RuneLite's tooltip on the timer. */
	static final String TIMER_TOOLTIP = "Time until NPCs become unaggressive";

	/** RuneLite's UncalibratedInfobox, in this game's words. */
	static final String UNCALIBRATED_TOOLTIP = "Unaggressive NPC timers require calibration.|"
		+ "Teleport far away or enter a dungeon, then run until this box disappears.";

	static final String UNSURE_TOOLTIP = "Time until NPCs become unaggressive, at the latest.|"
		+ "You were moved somewhere in a way the game does not show, so it may be sooner.";

	/** RuneLite's notification. */
	static final String EXPIRED = "NPC aggression has expired!";

	/** pack/obj.pack 964=skull: RuneLite's box shows a demon head, which this cache does not have. */
	static final int ICON = 964;

	/** How far from you the lines are drawn: RuneLite's MAX_LOCAL_DRAW_LENGTH, twenty tiles. */
	static final int DRAW_REACH = 20;

	/** RuneLite's default aggressive colour is yellow at alpha 0x64; the calm one is solid. */
	static final int AGGRO_ALPHA = 0x64;

	/** The longest line drawn, in pixels: a projection gone absurd stops here. */
	static final int MAX_STEPS = 4096;

	/** RuneLite's timer turns red in its last minute. */
	static final long RED_UNDER_MS = 60000L;

	static final int RED = 0xFF4040;
	static final int ORANGE = 0xFFA040;

	@ConfigItem(keyName = "npcUnaggroAlwaysActive", name = "Always active",
		description = "Always show the timer and lines. Otherwise only while an npc in the list below is in view")
	public boolean alwaysActive = false;

	@ConfigItem(keyName = "npcUnaggroNames", name = "NPC names",
		description = "Names of npcs to show it for, separated by commas; * matches any letters")
	public String npcNamePatterns = "";

	@ConfigItem(keyName = "npcUnaggroShowTimer", name = "Show timer",
		description = "A timer until npcs become unaggressive")
	public boolean showTimer = true;

	@ConfigItem(keyName = "npcUnaggroShowAreaLines", name = "Show area lines",
		description = "Lines which, walked past, reset the unaggressive timer")
	public boolean showAreaLines = false;

	@ConfigItem(keyName = "npcAggroAreaColor", name = "Aggressive colour",
		description = "The lines while npcs are still aggressive", colour = true)
	public String aggroAreaColor = "#FFFF00";

	@ConfigItem(keyName = "npcUnaggroAreaColor", name = "Unaggressive colour",
		description = "The lines once npcs have stopped being aggressive", colour = true)
	public String unaggroAreaColor = "#FFFF00";

	@ConfigItem(keyName = "notifyExpire", name = "Notify expiration",
		description = "A notification when the unaggressive timer runs out")
	public boolean notifyExpire = false;

	@ConfigItem(keyName = "hideIfOutOfCombat", name = "Hide when out of combat",
		description = "Hides the lines while you are not in combat")
	public boolean hideIfOutOfCombat = false;

	@ConfigItem(keyName = "showOnSlayerTask", name = "Show on slayer task",
		description = "Also show it while your slayer task's monster is in view")
	public boolean showOnSlayerTask = false;

	final AggressionArea area = new AggressionArea();

	/** Whether the timer and lines are wanted now: always, or a listed npc is in view. */
	boolean active;

	/** The teleport count and plane last tick, and whether there has been a last tick. */
	int lastTeleports;
	int lastPlane;
	boolean ticking;

	/** Who is logged in, kept so the logout can still save under their name. */
	String player;

	/** Whether the last tick had ten minutes counted, so the notification fires once per expiry. */
	boolean wasExpired;

	/**
	 * Whether the next tick is the first of a login, when a save is read. Not when the plugin is
	 * switched on mid-session: the server has been counting all along, and a save from the last
	 * logout is older than what it has now.
	 */
	boolean freshLogin;

	private InfoBox box;

	protected void startUp() {
		this.area.clear();
		this.active = false;
		this.ticking = false;
		this.player = null;
		this.wasExpired = false;
		this.freshLogin = !this.ctx.isLoggedIn();
		this.box = new InfoBox("NPC aggression").setObjIcon(ICON).setLabel("Aggro");
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public boolean movable() {
				return false;
			}

			public void render(OverlayGraphics g) {
				NpcAggroAreaPlugin.this.drawLines(g);
			}
		});
	}

	protected void shutDown() {
		this.area.clear();
		this.ticking = false;
		this.box = null;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (!event.isLoggedIn() && this.ticking) {
			this.save();
			this.freshLogin = true;
			this.area.clear();
			this.ticking = false;
			this.active = false;
			this.wasExpired = false;
			this.showBox(false);
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		PluginContext ctx = this.ctx;
		if (!ctx.isLoggedIn()) {
			return;
		}
		int x = ctx.getTrueTileX();
		int z = ctx.getTrueTileZ();
		int plane = ctx.getPlane();
		int teleports = ctx.getTeleportCount();
		if (!this.ticking) {
			// The first tick of a login, or of the plugin: no move to judge, only a place to stand.
			this.ticking = true;
			this.player = ctx.getPlayerName();
			if (this.freshLogin && this.player != null) {
				// Read once and forgotten, as RuneLite's resetConfig does: a save is only ever true
				// of the login straight after the logout that wrote it.
				this.area.load(this.readData(dataName(this.player)), x, z);
				this.writeData(dataName(this.player), "");
			}
			this.freshLogin = false;
			this.area.tick(x, z, AggressionArea.WALK);
		} else {
			boolean placed = teleports != this.lastTeleports;
			int kind = AggressionArea.kind(placed, ctx.isLastTeleportJump(), plane != this.lastPlane,
				AggressionArea.distance(this.area.lastX, this.area.lastZ, x, z));
			this.area.tick(x, z, kind);
		}
		this.lastTeleports = teleports;
		this.lastPlane = plane;
		this.active = this.alwaysActive || this.npcInView();

		boolean expired = this.area.expired();
		if (expired && !this.wasExpired && this.active && this.notifyExpire && !inWilderness(x, z)) {
			ctx.notify(EXPIRED);
		}
		this.wasExpired = expired;
		this.updateBox(x, z);
	}

	/** RuneLite's test: any npc in view whose name a pattern matches, or the slayer task's. */
	private boolean npcInView() {
		List<String> patterns = patterns(this.npcNamePatterns);
		String task = "";
		if (this.showOnSlayerTask && SlayerPlugin.onTask(this.ctx.getVarp(SlayerPlugin.VARP_TARGET),
			this.ctx.getVarp(SlayerPlugin.VARP_COUNT))) {
			task = SlayerTasks.name(this.ctx.getVarp(SlayerPlugin.VARP_TARGET));
		}
		if (patterns.isEmpty() && task.length() == 0) {
			return false;
		}
		List<Actor> npcs = this.ctx.getNpcs();
		for (int i = 0; i < npcs.size(); i++) {
			String name = npcs.get(i).name;
			if (name != null && (matchesAny(patterns, name) || isTaskNpc(task, name))) {
				return true;
			}
		}
		return false;
	}

	/** The list setting split on commas, trimmed and lower-cased, empty entries dropped. */
	static List<String> patterns(String setting) {
		List<String> out = new ArrayList<String>();
		if (setting == null) {
			return out;
		}
		String[] parts = setting.split(",");
		for (int i = 0; i < parts.length; i++) {
			String p = parts[i].trim().toLowerCase();
			if (p.length() > 0) {
				out.add(p);
			}
		}
		return out;
	}

	static boolean matchesAny(List<String> patterns, String name) {
		String lower = SkillingSession.plain(name).toLowerCase();
		for (int i = 0; i < patterns.size(); i++) {
			if (wildcard(patterns.get(i), lower)) {
				return true;
			}
		}
		return false;
	}

	/** RuneLite's WildcardMatcher: the whole name, * for any run of letters, case already folded. */
	static boolean wildcard(String pattern, String text) {
		int p = 0;
		int t = 0;
		int star = -1;
		int mark = 0;
		while (t < text.length()) {
			if (p < pattern.length() && pattern.charAt(p) == text.charAt(t) && pattern.charAt(p) != '*') {
				p++;
				t++;
			} else if (p < pattern.length() && pattern.charAt(p) == '*') {
				star = p++;
				mark = t;
			} else if (star >= 0) {
				p = star + 1;
				t = ++mark;
			} else {
				return false;
			}
		}
		while (p < pattern.length() && pattern.charAt(p) == '*') {
			p++;
		}
		return p == pattern.length();
	}

	/**
	 * Whether an npc is what a slayer task names: "Goblins" is any npc called goblin, "Wolves" a
	 * wolf, "Black Knights" a black knight. The task table holds names, not npc lists, so this is
	 * the name in the singular, inside the npc's.
	 */
	static boolean isTaskNpc(String task, String npcName) {
		if (task == null || task.length() == 0) {
			return false;
		}
		String one = singular(task.toLowerCase());
		return one.length() > 0 && SkillingSession.plain(npcName).toLowerCase().indexOf(one) >= 0;
	}

	static String singular(String plural) {
		if (plural.endsWith("ves")) {
			return plural.substring(0, plural.length() - 3) + "f";
		}
		if (plural.endsWith("ies")) {
			return plural.substring(0, plural.length() - 3) + "y";
		}
		if (plural.endsWith("s")) {
			return plural.substring(0, plural.length() - 1);
		}
		return plural;
	}

	/** Engine-TS Player.isInWilderness, "copied from client": the two boxes with no tolerance. */
	static boolean inWilderness(int x, int z) {
		return x >= 2944 && x < 3392 && (z >= 3520 && z < 6400 || z >= 9920 && z < 12800);
	}

	/** What is left of the ten minutes after this many ticks, at the server's 600ms a tick. */
	static long remainingMs(int ticks) {
		return Math.max(0L, (AggressionArea.TOLERANCE_TICKS - ticks) * 600L);
	}

	private void updateBox(int x, int z) {
		if (!this.active || !this.showTimer || inWilderness(x, z)) {
			this.showBox(false);
			return;
		}
		if (!this.area.calibrated()) {
			this.box.setText("?").setTextColour(SkillingBox.WHITE).setTooltip(UNCALIBRATED_TOOLTIP);
			this.showBox(true);
			return;
		}
		if (this.area.expired()) {
			this.showBox(false);  // RuneLite's timer runs out and goes; the lines turn calm
			return;
		}
		long left = remainingMs(this.area.fewestTicks());
		boolean unsure = this.area.fewestTicks() != this.area.mostTicks();
		this.box.setText(SkillingBox.clock(left))
			.setTextColour(unsure ? ORANGE : left < RED_UNDER_MS ? RED : SkillingBox.WHITE)
			.setTooltip(unsure ? UNSURE_TOOLTIP : TIMER_TOOLTIP);
		this.showBox(true);
	}

	private void showBox(boolean on) {
		if (this.box == null) {
			return;
		}
		if (on && !this.hasInfoBox(this.box)) {
			this.addInfoBox(this.box);
		} else if (!on && this.hasInfoBox(this.box)) {
			this.removeInfoBox(this.box);
		}
	}

	/** At logout: the tiles and the count, under the player's name, for the next login to read. */
	private void save() {
		if (this.player != null) {
			this.writeData(dataName(this.player), this.area.calibrated() ? this.area.save() : "");
		}
	}

	static String dataName(String player) {
		return "area-" + player.toLowerCase();
	}

	// ------------------------------------------------------------------ the lines

	private void drawLines(OverlayGraphics g) {
		PluginContext ctx = this.ctx;
		if (!ctx.isLoggedIn() || !this.active || !this.showAreaLines || !this.area.calibrated()) {
			return;
		}
		int px = ctx.getTrueTileX();
		int pz = ctx.getTrueTileZ();
		if (inWilderness(px, pz)) {
			return;
		}
		if (this.hideIfOutOfCombat && !ctx.isInCombat(ctx.getLocalEntity())) {
			return;
		}
		boolean calm = this.area.expired();
		int colour = PluginConfig.parseColour(calm ? this.unaggroAreaColor : this.aggroAreaColor);
		int alpha = calm ? 255 : AGGRO_ALPHA;
		List<int[]> edges = AggressionArea.edges(this.area.centres(), px, pz, DRAW_REACH);
		for (int i = 0; i < edges.size(); i++) {
			int[] e = edges.get(i);
			int sx0 = ctx.worldToSceneX(e[0]);
			int sz0 = ctx.worldToSceneZ(e[1]);
			int sx1 = ctx.worldToSceneX(e[2]);
			int sz1 = ctx.worldToSceneZ(e[3]);
			// Corners on the scene's own edge have no ground under them to project from.
			if (!ctx.isInScene(sx0 - 1, sz0 - 1) || !ctx.isInScene(sx1, sz1) || !ctx.isInScene(sx0, sz0)
				|| !ctx.isInScene(sx1 - 1, sz1 - 1)) {
				continue;
			}
			if (!ctx.project(sx0 * 128, sz0 * 128, 0)) {
				continue;
			}
			int ax = ctx.getProjectedX();
			int ay = ctx.getProjectedY();
			if (!ctx.project(sx1 * 128, sz1 * 128, 0)) {
				continue;
			}
			line(g, ax, ay, ctx.getProjectedX(), ctx.getProjectedY(), colour, alpha);
		}
	}

	/** Bresenham, one pixel at a time, see-through as asked; TileIndicatorsPlugin.line with alpha. */
	static int line(OverlayGraphics g, int x0, int y0, int x1, int y1, int colour, int alpha) {
		int dx = Math.abs(x1 - x0);
		int dy = -Math.abs(y1 - y0);
		int stepX = x0 < x1 ? 1 : -1;
		int stepY = y0 < y1 ? 1 : -1;
		int error = dx + dy;
		for (int i = 0; i < MAX_STEPS; i++) {
			if (alpha >= 255) {
				g.fill(x0, y0, 1, 1, colour);
			} else {
				g.fillAlpha(x0, y0, 1, 1, colour, alpha);
			}
			if (x0 == x1 && y0 == y1) {
				return i + 1;
			}
			int twice = error * 2;
			if (twice >= dy) {
				error += dy;
				x0 += stepX;
			}
			if (twice <= dx) {
				error += dx;
				y0 += stepY;
			}
		}
		return MAX_STEPS;
	}
}
