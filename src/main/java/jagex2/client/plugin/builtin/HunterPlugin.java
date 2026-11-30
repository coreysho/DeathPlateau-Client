package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.SceneLoc;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * RuneLite's Hunter: a timer on every trap you set, coloured by what state it is in.
 *
 * AS RUNELITE DRAWS IT (TrapOverlay). A pie on the trap, full when it was laid and running down
 * clockwise to empty as the trap's time runs out. Yellow while it is open, turning to the empty
 * colour in its last quarter; red once it has sprung empty; green with something in it; a full
 * orange circle in the tick or two it spends shutting. The four colours are RuneLite's settings
 * and defaults, the fill is the colour at RuneLite's alpha (its alpha / 2.5) and the ring at full.
 *
 * THE TIME IS THIS GAME'S. RuneLite runs every pie over a fixed minute. Here a trap lasts the
 * content's ^hunter_trap_duration, 200 ticks (two minutes), from its last change of state - every
 * change is a loc_change with a fresh duration - and when that runs out it falls over. So a pie
 * here empties exactly when the trap goes. See HunterTraps for which traps are yours and how.
 *
 * THE NOTIFICATION is RuneLite's maniacal monkey one, which is the only one its Hunter plugin has.
 * This game has no monkey traps, so it is offered for every trap instead: off by default, as
 * RuneLite's is, it tells you when one of yours catches something or comes up empty.
 *
 * Only your own traps: another hunter's traps beside yours get nothing.
 */
@PluginDescriptor(
	name = "Hunter",
	description = "Shows the state of your traps, and how long each has left",
	key = "hunter",
	apiLevel = 17
)
public final class HunterPlugin extends Plugin {

	/** The five coord varps that say which traps are yours (pack/varp.pack: hunter_trap1-5). */
	static final int[] TRAP_VARPS = { 1218, 1219, 1220, 1221, 1222 };

	/** hunter_traps.rs2:68 (and 116, 156; hunter_nettrap.rs2:58): the line only the layer hears. */
	static final String LAY_MESSAGE = "You begin setting up the trap.";

	/** RuneLite's TIMER_LOW: an open trap's fill turns to the empty colour under a quarter left. */
	static final double TIMER_LOW = 0.25;

	/** RuneLite's ProgressPieComponent is 25 pixels across. */
	static final int PIE_RADIUS = 12;

	/** The fill's alpha: RuneLite's colour alpha (255) / 2.5. */
	static final int FILL_ALPHA = 102;

	@ConfigItem(keyName = "hexColorOpenTrap", name = "Open trap", description = "Colour of open trap timer.",
		colour = true)
	public String openColour = "FFFF00";

	@ConfigItem(keyName = "hexColorFullTrap", name = "Full trap", description = "Colour of full trap timer.",
		colour = true)
	public String fullColour = "00FF00";

	@ConfigItem(keyName = "hexColorEmptyTrap", name = "Empty trap", description = "Colour of empty trap timer.",
		colour = true)
	public String emptyColour = "FF0000";

	@ConfigItem(keyName = "hexColorTransTrap", name = "Transitioning trap",
		description = "Colour of transitioning trap timer.", colour = true)
	public String transColour = "FFC800";

	@ConfigItem(keyName = "trapNotify", name = "Trap notification",
		description = "Send a notification when one of your traps catches something or comes up empty.")
	public boolean trapNotify = false;

	final HunterTraps traps = new HunterTraps();

	/** The game tick count, which the traps are timed in. */
	int tick;

	/** Where the server had the player last tick - RuneLite's lastTickLocalPlayerLocation. */
	private int lastX = -1;
	private int lastZ = -1;

	protected void startUp() {
		this.traps.clear();
		this.lastX = -1;
		this.lastZ = -1;
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public boolean movable() {
				return false;
			}

			public void render(OverlayGraphics g) {
				if (HunterPlugin.this.ctx.isLoggedIn()) {
					HunterPlugin.this.draw(g);
				}
			}
		});
	}

	protected void shutDown() {
		this.traps.clear();
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		// A game message only: anybody can say the words in public chat.
		if (event.type != 0 || !this.ctx.isLoggedIn()) {
			return;
		}
		if (SkillingSession.plain(event.message).equals(LAY_MESSAGE)) {
			this.traps.laid(this.ctx.getTrueTileX(), this.ctx.getTrueTileZ(), this.ctx.getPlane(), this.tick);
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		this.tick = event.count;
		if (!this.ctx.isLoggedIn()) {
			return;
		}
		List<HunterTraps.Change> changes = this.traps.tick(this.tick, scan(this.ctx), this.lastX, this.lastZ,
			owned(this.ctx), scene(this.ctx));
		if (this.trapNotify) {
			for (int i = 0; i < changes.size(); i++) {
				this.ctx.notify("Hunter", message(changes.get(i).to));
			}
		}
		this.lastX = this.ctx.getTrueTileX();
		this.lastZ = this.ctx.getTrueTileZ();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (!event.isLoggedIn()) {
			this.traps.clear();
			this.lastX = -1;
			this.lastZ = -1;
		}
	}

	/** What the notification says for a trap that has just become full or empty. */
	static String message(int state) {
		return state == HunterTraps.FULL ? "One of your traps has caught something."
			: "Something got away from one of your traps.";
	}

	/** The five varps when the server sends them, else null: then the lay line decides. */
	static int[] owned(PluginContext ctx) {
		if (!ctx.isVarpSent(TRAP_VARPS[0])) {
			return null;
		}
		int[] owned = new int[TRAP_VARPS.length];
		for (int i = 0; i < TRAP_VARPS.length; i++) {
			owned[i] = ctx.getVarp(TRAP_VARPS[i]);
		}
		return owned;
	}

	/** Every trap loc in the scene, in world coordinates. Once a tick: findLocs walks the scene. */
	static List<HunterTraps.Seen> scan(PluginContext ctx) {
		List<SceneLoc> found = ctx.findLocs(HunterTraps.IDS);
		List<HunterTraps.Seen> seen = new ArrayList<HunterTraps.Seen>(found.size());
		for (int i = 0; i < found.size(); i++) {
			SceneLoc loc = found.get(i);
			seen.add(new HunterTraps.Seen(loc.id, ctx.sceneToWorldX(loc.sceneTileX), ctx.sceneToWorldZ(loc.sceneTileZ),
				loc.level, loc.width, loc.length));
		}
		return seen;
	}

	static HunterTraps.Scene scene(final PluginContext ctx) {
		return new HunterTraps.Scene() {
			public boolean contains(int x, int z, int level) {
				return level == ctx.getPlane() && ctx.isInScene(ctx.worldToSceneX(x), ctx.worldToSceneZ(z));
			}
		};
	}

	/** A pie's look: what fills it, what rings it, and how much of it there is. */
	static final class Look {

		final int fill;
		final int border;
		final double progress;

		Look(int fill, int border, double progress) {
			this.fill = fill;
			this.border = border;
			this.progress = progress;
		}
	}

	/** RuneLite's drawTraps, as a value: what one trap's pie looks like now. */
	Look look(HunterTraps.Trap trap, int now) {
		int open = PluginConfig.parseColour(this.openColour);
		int empty = PluginConfig.parseColour(this.emptyColour);
		int full = PluginConfig.parseColour(this.fullColour);
		int trans = PluginConfig.parseColour(this.transColour);
		switch (trap.state) {
			case HunterTraps.TRANSITION:
				return new Look(trans, trans, 1.0);
			case HunterTraps.FULL:
				return trap.timed ? new Look(full, full, trap.timeLeft(now)) : new Look(full, full, 1.0);
			case HunterTraps.EMPTY:
				return trap.timed ? new Look(empty, empty, trap.timeLeft(now)) : new Look(empty, empty, 1.0);
			default:
				if (!trap.timed) {
					return new Look(open, open, 1.0);
				}
				double left = trap.timeLeft(now);
				// Only the fill turns: RuneLite keeps the open colour's ring on a low open trap.
				return new Look(left > TIMER_LOW ? open : empty, open, left);
		}
	}

	private void draw(OverlayGraphics g) {
		List<HunterTraps.Trap> all = this.traps.traps();
		int plane = this.ctx.getPlane();
		for (int i = 0; i < all.size(); i++) {
			HunterTraps.Trap t = all.get(i);
			if (!t.present || t.level != plane) {
				continue;
			}
			int sx = this.ctx.worldToSceneX(t.locX);
			int sz = this.ctx.worldToSceneZ(t.locZ);
			if (!this.ctx.isInScene(sx, sz)) {
				continue;
			}
			// Over the middle of what is there: a deadfall's boulder is two tiles, a sprung net two.
			if (!this.ctx.project(sx * 128 + t.locWidth * 64, sz * 128 + t.locLength * 64, 0)) {
				continue;
			}
			Look look = this.look(t, this.tick);
			SkillingBox.pie(g, this.ctx.getProjectedX(), this.ctx.getProjectedY(), PIE_RADIUS, look.progress,
				look.fill, FILL_ALPHA, look.border);
		}
	}
}
