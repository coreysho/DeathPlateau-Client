package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * RuneLite's Mining plugin: a session box saying "Mining" or "NOT mining", the ore mined this
 * session and per hour, and a pie on every rock you have seen run out, filling until it is due back.
 *
 * COUNTED FROM THE GAME'S OWN LINES. Ore is announced by mining.rs2:156 and :199, "You manage to
 * mine some <ore_name>.", which SkillingData.ORE_MESSAGES holds for every ore_name in mine.dbrow,
 * and a gem rock by mining.rs2:261, "You just mined <a gem>!". A gem that turns up while you mine
 * something else ("You just found ...!", mining.rs2:132) is a bonus and not a rock mined, so it is
 * not counted - RuneLite's count, which is of Mining actions, does not count it either.
 *
 * ESSENCE SAYS NOTHING. mining.rs2's get_ore_essence adds the essence and the experience and sends
 * no line at all, so an essence session would read 0 for ever. So essence is counted the one way
 * the client can see it: the essence you are carrying going up while you swing a pickaxe. The swing
 * is what keeps a withdrawal from the bank from counting as a hundred essence mined.
 *
 * THE PIES ARE THE ROCK'S OWN SWAP. A rock running out becomes its next_loc_stage_mining loc and
 * comes back when the server says so; RespawnTimers says how that is watched, and why the time it
 * fills against is the content's rock_respawnrate rather than an exact one.
 */
@PluginDescriptor(
	name = "Mining",
	description = "Ore mined this session, whether you are mining, and rock respawn timers",
	key = "mining",
	apiLevel = 15
)
public final class MiningPlugin extends Plugin {

	/** mining.rs2:261 - a gem rock's "You just mined an Opal!" and the rest. */
	static final String GEM_ROCK_PREFIX = "You just mined ";

	@ConfigItem(keyName = "statTimeout", name = "Reset stats",
		description = "Minutes without mining before the session is cleared. 0 keeps it until you log out")
	public int statTimeout = 5;

	@ConfigItem(keyName = "showMiningStats", name = "Show session stats")
	public boolean showMiningStats = true;

	@ConfigItem(keyName = "showMiningState", name = "Show current mining state",
		description = "'Mining' / 'NOT mining' across the top of the box")
	public boolean showMiningState = true;

	@ConfigItem(keyName = "showRespawnTimers", name = "Show rock respawn timers")
	public boolean showRespawnTimers = true;

	final SkillingSession session = new SkillingSession();

	final RespawnTimers timers = new RespawnTimers(SkillingData.ROCK_LIVE, SkillingData.ROCK_DEPLETED,
		SkillingData.ROCK_RESPAWN_TICKS);

	/** Essence carried at the last tick, or -1 before the first look. */
	int essence = -1;

	protected void startUp() {
		this.session.reset();
		this.timers.clear();
		this.essence = -1;
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				MiningPlugin.this.drawBox(g);
			}
		});
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public boolean movable() {
				return false;
			}

			public void render(OverlayGraphics g) {
				if (MiningPlugin.this.showRespawnTimers && MiningPlugin.this.ctx.isLoggedIn()) {
					SkillingBox.drawTimers(MiningPlugin.this.ctx, g, MiningPlugin.this.timers.timers(),
						SkillingSession.clock.now());
				}
			}
		});
	}

	protected void shutDown() {
		this.session.reset();
		this.timers.clear();
	}

	/** Whether a game line is a rock mined. */
	static boolean isOre(String message) {
		return SkillingSession.contains(SkillingData.ORE_MESSAGES, message)
			|| (message.startsWith(GEM_ROCK_PREFIX) && message.endsWith("!"));
	}

	/**
	 * How many essence a tick's change in what is carried is: the rise, while mining, and nothing
	 * otherwise. -1 before is "not looked yet", which counts nothing - logging in with a full pack
	 * is not 28 essence mined.
	 */
	static int essenceMined(int before, int now, boolean mining) {
		if (before < 0 || !mining || now <= before) {
			return 0;
		}
		return now - before;
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (event.type != 0) {
			return;
		}
		if (isOre(SkillingSession.plain(event.message))) {
			this.session.record(SkillingSession.clock.now());
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		long now = SkillingSession.clock.now();
		this.session.expire(now, this.statTimeout);
		if (!this.ctx.isLoggedIn()) {
			this.essence = -1;
			return;
		}
		boolean swinging = SkillingSession.contains(SkillingData.MINING_ANIMS, this.ctx.getPlayerAnimation());
		if (swinging) {
			this.session.sawAnimation(now);
		}
		int carried = 0;
		for (int i = 0; i < SkillingData.ESSENCE.length; i++) {
			carried += this.ctx.countObj(SkillingData.ESSENCE[i]);
		}
		int mined = essenceMined(this.essence, carried, this.session.isSkilling(now, swinging));
		for (int i = 0; i < mined; i++) {
			this.session.record(now);
		}
		this.essence = carried;
		if (this.showRespawnTimers) {
			this.timers.scan(now, SkillingBox.scan(this.ctx, this.timers.ids), SkillingBox.scene(this.ctx));
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (!event.isLoggedIn()) {
			this.session.reset();
			this.timers.clear();
			this.essence = -1;
		}
	}

	private void drawBox(OverlayGraphics g) {
		if (!this.ctx.isLoggedIn() || !this.session.active()) {
			return;
		}
		long now = SkillingSession.clock.now();
		boolean mining = this.session.isSkilling(now,
			SkillingSession.contains(SkillingData.MINING_ANIMS, this.ctx.getPlayerAnimation()));
		g.setFont(OverlayGraphics.FONT_SMALL);
		SkillingBox.draw(g, SkillingBox.X, SkillingBox.Y,
			this.showMiningState ? SkillingBox.title("Mining", mining) : null,
			mining ? SkillingBox.GREEN : SkillingBox.RED,
			rows(this.session, now, this.showMiningStats));
	}

	/** RuneLite's rows: the total mined, and the rate once there are three to make one from. */
	static List<String[]> rows(SkillingSession session, long now, boolean showStats) {
		List<String[]> rows = new ArrayList<String[]>();
		if (!showStats || session.count() <= 0) {
			return rows;
		}
		rows.add(new String[] { "Total mined:", Integer.toString(session.count()) });
		if (session.count() > 2) {
			rows.add(new String[] { "Mined/hr:", Integer.toString(session.perHour(now)) });
		}
		return rows;
	}
}
