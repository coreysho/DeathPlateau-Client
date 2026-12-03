package jagex2.client.plugin.builtin;

import jagex2.client.plugin.Actor;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * RuneLite's Opponent Information: a small box with the name of what you are fighting, its health
 * bar, and its hitpoints as numbers.
 *
 * WHO YOU ARE FIGHTING, AND WHEN THE BOX GOES, are {@link OpponentTracker}'s - RuneLite's rules in
 * this client's terms, with no client under them so OpponentTest can drive them on a clock of its
 * own. This class only feeds it the world once a tick and draws what it says.
 *
 * WHERE THE NUMBERS COME FROM. RuneLite is sent a health RATIO and multiplies it out against a
 * table of npc hitpoints. This client is sent more: the 377 hit mask carries the npc's current and
 * most hitpoints as two bytes, the same two the bar over its head is drawn from, so for nearly
 * every npc "12/31" is simply what the server said. The content's own hitpoints table
 * (NpcHitpoints, generated) is only needed for the handful with more than 255, which the engine
 * squeezes into a byte; see {@link OpponentTracker#hitpoints}.
 *
 * WHAT IS LEFT OUT, AND WHY:
 *   - A player's health. The client is told it, but this server does not put a player's vitals
 *     in front of anyone, and an Actor never carries a player's health for exactly that reason.
 *     A player you are fighting gets the box with their name and no bar.
 *   - RuneLite's "Show opponents in menu", which marks your opponent's rows in the right-click
 *     menu. A menu row names an npc's config, not the npc, so every goblin's rows would be
 *     marked for the one goblin you are fighting.
 *   - Hiding behind a boss's own health bar widget: this game has none.
 */
@PluginDescriptor(
	name = "Opponent information",
	description = "The name and health of what you are fighting, in a corner",
	key = "opponent-info",
	apiLevel = 20
)
public final class OpponentInfoPlugin extends Plugin {

	/** RuneLite's HitpointsDisplayStyle, in its own words. */
	static final String STYLE_HITPOINTS = "Hitpoints";
	static final String STYLE_PERCENTAGE = "Percentage";
	static final String STYLE_BOTH = "Both";

	@ConfigItem(keyName = "hitpointsDisplayStyle", name = "Show health as",
		description = "Hitpoints as numbers (12/31), a percentage, or both",
		choices = { STYLE_HITPOINTS, STYLE_PERCENTAGE, STYLE_BOTH })
	public String hitpointsDisplayStyle = STYLE_HITPOINTS;

	@ConfigItem(keyName = "showOpponentsOpponent", name = "Show who it is fighting",
		description = "Under the bar when it is fighting someone else, and whenever you hover over the box")
	public boolean showOpponentsOpponent = true;

	/**
	 * Where the box starts before the player drags it (hold Alt): RuneLite's top-left corner.
	 *
	 * {@link #MIN_WIDTH} rather than RuneLite's 129 so that a box at 6 ends short of the info box
	 * row, which starts at 130 along the same top edge.
	 */
	static final int X = 6;
	static final int Y = 6;
	static final int MIN_WIDTH = 120;

	/** RuneLite's OpponentInfoOverlay colours: HP_GREEN (0, 146, 54) and HP_RED (102, 15, 16), at 230. */
	static final int HP_GREEN = 0x009236;
	static final int HP_RED = 0x660F10;
	static final int HP_ALPHA = 230;

	static final int PADDING = 4;
	static final int GAP = 3;

	OpponentTracker tracker = new OpponentTracker();

	/** The clock. A field so OpponentTest can run the plugin on a clock of its own. */
	Clock clock = new Clock();

	static class Clock {

		long now() {
			return System.currentTimeMillis();
		}
	}

	@Override
	protected void startUp() {
		this.tracker = new OpponentTracker();
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				OpponentInfoPlugin.this.draw(g);
			}
		});
	}

	@Override
	protected void shutDown() {
		this.tracker = new OpponentTracker();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		// A fight does not carry across a logout or a world hop.
		this.tracker.reset();
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (!this.ctx.isLoggedIn()) {
			this.tracker.reset();
			return;
		}
		this.tracker.tick(new ContextWorld(this.ctx), this.clock.now());
	}

	/** The world as PluginContext sees it, which is all the tracker is ever given in the game. */
	static final class ContextWorld implements OpponentTracker.World {

		private final PluginContext ctx;

		ContextWorld(PluginContext ctx) {
			this.ctx = ctx;
		}

		public int localEntity() {
			return this.ctx.getLocalEntity();
		}

		public int interacting(int entity) {
			return this.ctx.getInteracting(entity);
		}

		public Actor actor(int entity) {
			return this.ctx.getActor(entity);
		}

		public int[] facingYou() {
			return this.ctx.getEntitiesFacingYou();
		}

		public boolean inCombat(int entity) {
			return this.ctx.isInCombat(entity);
		}
	}

	private void draw(OverlayGraphics g) {
		if (!this.ctx.isLoggedIn()) {
			return;
		}
		Actor opponent = this.tracker.opponent(this.clock.now());
		if (opponent == null) {
			return;
		}
		int tableMax = opponent.isNpc() ? NpcHitpoints.of(opponent.npcId) : -1;
		String health = OpponentTracker.healthText(opponent.health, opponent.maxHealth, tableMax, this.hitpointsDisplayStyle);
		double fraction = OpponentTracker.fraction(opponent.health, opponent.maxHealth, tableMax);
		String fighting = this.showOpponentsOpponent ? this.tracker.targetName : null;
		boolean always = fighting != null && !this.tracker.targetIsYou;
		draw(g, X, Y, opponent.name, health, fraction, fighting, always, this.ctx.getMouseX(), this.ctx.getMouseY());
	}

	/**
	 * The box: the name centred across the top, the bar under it with the health written on it,
	 * and under that whom it is fighting - always when that is someone else, and on hover when it
	 * is you. Returns the height drawn.
	 *
	 * Static, with everything it reads passed in, so a preview and a test draw the same box the
	 * game does without a fight to set it up.
	 *
	 * @param fraction how full the bar is, 0 to 1, or below 0 for no bar at all
	 * @param fighting whom it is fighting, or null for nobody (or the setting off)
	 * @param always   draw that line whether or not the cursor is on the box
	 */
	static int draw(OverlayGraphics g, int x, int y, String name, String health, double fraction,
			String fighting, boolean always, int mouseX, int mouseY) {
		g.setFont(OverlayGraphics.FONT_NORMAL);
		int line = g.lineHeight() + 2;
		int barHeight = g.lineHeight() + 4;
		boolean bar = fraction >= 0;
		int width = Math.max(MIN_WIDTH, g.textWidth(name) + PADDING * 2);
		if (bar && health != null) {
			width = Math.max(width, g.textWidth(health) + PADDING * 4);
		}
		int baseHeight = PADDING * 2 + line + (bar ? GAP + barHeight : 0);
		// The hover is tested against the box as it stands without the extra line, so the line
		// appearing under the cursor cannot make it disappear again.
		boolean hovered = g.covers(x, y, width, baseHeight, mouseX, mouseY);
		String under = fighting != null && (always || hovered) ? fighting : null;
		if (under != null) {
			width = Math.max(width, g.textWidth(under) + PADDING * 2);
		}
		int height = baseHeight + (under != null ? line : 0);

		g.fillAlpha(x, y, width, height, SkillingBox.BACKGROUND, SkillingBox.BACKGROUND_ALPHA);
		g.box(x, y, width, height, SkillingBox.BORDER_OUTER);
		g.box(x + 1, y + 1, width - 2, height - 2, SkillingBox.BORDER_INNER);

		int baseline = y + PADDING + g.lineHeight();
		g.textCentred(x + width / 2, baseline, name, SkillingBox.WHITE);
		int top = y + PADDING + line;
		if (bar) {
			top += GAP;
			int inner = width - PADDING * 2;
			int filled = (int) Math.round(inner * Math.max(0, Math.min(1, fraction)));
			// A living npc never reads as an empty bar: a sliver for anything above nothing.
			if (filled == 0 && fraction > 0) {
				filled = 1;
			}
			g.fillAlpha(x + PADDING, top, filled, barHeight, HP_GREEN, HP_ALPHA);
			g.fillAlpha(x + PADDING + filled, top, inner - filled, barHeight, HP_RED, HP_ALPHA);
			if (health != null) {
				g.textCentred(x + width / 2, top + barHeight - 3, health, SkillingBox.WHITE);
			}
			top += barHeight;
		}
		if (under != null) {
			g.textCentred(x + width / 2, top + line - 1, under, SkillingBox.WHITE);
		}
		return height;
	}
}
