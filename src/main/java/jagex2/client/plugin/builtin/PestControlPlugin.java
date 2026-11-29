package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.Actor;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * RuneLite's Pest Control, for this server's solo game: which portals are still standing, how
 * hurt each one is, how long is left, and the portals themselves marked on the island.
 *
 * WHAT IS TAKEN FROM RUNELITE. Its overlay writes "ATK" in red on every portal that can be
 * attacked and nothing on the rest, outlines the portal it is about, and shows the activity
 * bar as a percentage. Here "ATK" is the same word in the same red over each standing portal
 * in the world, with its outline, and the panel lists all four the way RuneLite's portal row does.
 *
 * WHAT IS DIFFERENT, AND WHY - see PestControlGame for the content behind each:
 *   - no shields and so no shield states: every portal is attackable from the start;
 *   - no "NEXT" prediction, which in RuneLite guesses the next shield to drop;
 *   - no spinners to highlight, because the solo game does not spawn them (pest_solo.enum:13);
 *   - no activity percentage, because there is no activity bar or requirement here;
 *   - no lander queue position, because there is no queue;
 *   - and a clock and a Void Knight line that RuneLite does not need, because Old School's own
 *     interface shows both and this game sends neither (configs/pest_solo.varp).
 *
 * THE CLOCK IS COUNTED, NOT TOLD. It starts on the tick the lander puts you on the island and
 * counts the content's 800 ticks down; a game the plugin did not see start (switched on halfway)
 * says "not known" rather than guessing.
 */
@PluginDescriptor(
	name = "Pest Control",
	description = "Portals, their health and the time left in a Pest Control game",
	key = "pest-control",
	apiLevel = 15
)
public final class PestControlPlugin extends Plugin {

	@ConfigItem(keyName = "showPanel", name = "Show the game panel",
		description = "Time left, the Void Knight and all four portals, in a corner")
	public boolean showPanel = true;

	@ConfigItem(keyName = "showTime", name = "Show the time left")
	public boolean showTime = true;

	@ConfigItem(keyName = "showHealth", name = "Show portal health",
		description = "As the portal's own health bar last showed it")
	public boolean showHealth = true;

	@ConfigItem(keyName = "highlightPortals", name = "Highlight portals",
		description = "Outline each portal on the island and mark it ATK")
	public boolean highlightPortals = true;

	@ConfigItem(keyName = "attackColour", name = "Attackable portal colour", colour = true)
	public String attackColour = "FF0000";

	@ConfigItem(keyName = "deadColour", name = "Destroyed portal colour", colour = true)
	public String deadColour = "808080";

	@ConfigItem(keyName = "font", name = "Text size", choices = {
		OverlayGraphics.FONT_CHOICE_SMALL,
		OverlayGraphics.FONT_CHOICE_NORMAL,
		OverlayGraphics.FONT_CHOICE_BOLD
	})
	public String font = OverlayGraphics.FONT_CHOICE_SMALL;

	/** Where the panel starts before the player drags it (hold Alt). */
	private static final int X = 6;
	private static final int Y = 24;

	/** How high over the portal's middle the ATK label sits, in scene units: above the 3x3 ring. */
	static final int LABEL_HEIGHT = 300;

	PestControlGame game = new PestControlGame();

	@Override
	protected void startUp() {
		this.game = new PestControlGame();
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				PestControlPlugin.this.drawPanel(g);
			}
		});
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				PestControlPlugin.this.drawPortals(g);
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
		this.game = new PestControlGame();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		// Logging out on the island is giving up (~pest_solo_logout), so a new session starts clean.
		this.game = new PestControlGame();
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (!this.ctx.isLoggedIn()) {
			return;
		}
		this.game.tick(seen(this.ctx, this.ctx.getNpcs()), this.ctx.getWorldX(), this.ctx.getWorldZ());
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		// Type 0 is a game message, which is what mes() sends; a player typing the same words in
		// public chat does not wound anybody.
		if (event.type == 0) {
			this.game.chat(event.message);
		}
	}

	/** The pest npcs in view, as world tiles at their south-west corner. */
	static List<PestControlGame.Seen> seen(PluginContext ctx, List<Actor> npcs) {
		List<PestControlGame.Seen> out = new ArrayList<PestControlGame.Seen>();
		for (Actor npc : npcs) {
			if (npc.npcId != PestControlGame.KNIGHT_ID && PestControlGame.portalIndex(npc.npcId) < 0) {
				continue;
			}
			out.add(new PestControlGame.Seen(npc.npcId, ctx.sceneToWorldX(southWest(npc.sceneX, npc.size)),
				ctx.sceneToWorldZ(southWest(npc.sceneZ, npc.size)), npc.health, npc.maxHealth));
		}
		return out;
	}

	/**
	 * The south-west tile of an npc from its fine position.
	 *
	 * The client keeps a big npc's fine x at the MIDDLE of what it covers (routeTileX * 128 +
	 * size * 64, Client.java), so sceneX >> 7 of a 3x3 portal is its centre tile, one in from the
	 * corner npc_add placed it by. Taking the size back off is what lines it up with the
	 * content's coordinates.
	 */
	static int southWest(int fine, int size) {
		return (fine - size * 64) >> 7;
	}

	private void drawPanel(OverlayGraphics g) {
		if (!this.showPanel || !this.ctx.isLoggedIn()) {
			return;
		}
		List<String> lines = this.game.lines(this.showTime, this.showHealth);
		if (lines.isEmpty()) {
			return;
		}
		g.setFont(OverlayGraphics.fontFor(this.font));
		g.panel(X, Y, "Pest Control", lines.toArray(new String[0]), 0xFFFFFF, 0xFFFFFF);
	}

	private void drawPortals(OverlayGraphics g) {
		if (!this.highlightPortals || !this.ctx.isLoggedIn() || !this.game.inGame) {
			return;
		}
		g.setFont(OverlayGraphics.fontFor(this.font));
		for (int i = 0; i < 4; i++) {
			if (!this.game.inView[i]) {
				continue;
			}
			boolean dead = this.game.destroyed[i];
			int colour = PluginConfig.parseColour(dead ? this.deadColour : this.attackColour);
			int sx = this.ctx.worldToSceneX(this.game.seenX[i]);
			int sz = this.ctx.worldToSceneZ(this.game.seenZ[i]);
			outlineArea(this.ctx, g, sx, sz, 3, colour);
			String label = label(this.game, i, this.showHealth);
			if (this.ctx.project(sx * 128 + 192, sz * 128 + 192, LABEL_HEIGHT)) {
				g.textCentredOutlined(this.ctx.getProjectedX(), this.ctx.getProjectedY(), label, colour);
			}
		}
	}

	/** What is written over a portal in the world: RuneLite's ATK, its health, or that it is down. */
	static String label(PestControlGame game, int i, boolean showHealth) {
		if (game.destroyed[i]) {
			return "DEAD";
		}
		return showHealth && game.maxHealth[i] > 0 ? "ATK " + game.healthText(i) : "ATK";
	}

	/**
	 * The outer edge of a size x size square of tiles, one tile edge at a time, so the line
	 * follows the ground rather than cutting through a slope between two far corners.
	 */
	static void outlineArea(PluginContext ctx, OverlayGraphics g, int sceneTileX, int sceneTileZ,
			int size, int colour) {
		int[][] ring = ring(sceneTileX, sceneTileZ, size);
		int lastX = 0;
		int lastY = 0;
		boolean have = false;
		for (int[] corner : ring) {
			if (corner[0] < 0 || corner[1] < 0 || corner[0] > 104 || corner[1] > 104
				|| !ctx.project(corner[0] * 128, corner[1] * 128, 0)) {
				have = false;
				continue;
			}
			int x = ctx.getProjectedX();
			int y = ctx.getProjectedY();
			if (have) {
				TileIndicatorsPlugin.line(g, lastX, lastY, x, y, colour);
			}
			lastX = x;
			lastY = y;
			have = true;
		}
	}

	/**
	 * The tile corners round the outside of the square, in order and back to the start: 4 * size
	 * edges, so 4 * size + 1 points. Pure, so the walk can be checked without a scene.
	 */
	static int[][] ring(int x, int z, int size) {
		int[][] out = new int[4 * size + 1][];
		int n = 0;
		for (int i = 0; i < size; i++) {
			out[n++] = new int[] { x + i, z };
		}
		for (int i = 0; i < size; i++) {
			out[n++] = new int[] { x + size, z + i };
		}
		for (int i = 0; i < size; i++) {
			out[n++] = new int[] { x + size - i, z + size };
		}
		for (int i = 0; i < size; i++) {
			out[n++] = new int[] { x, z + size - i };
		}
		out[n] = new int[] { x, z };
		return out;
	}
}
