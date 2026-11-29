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
 * RuneLite's Woodcutting plugin: a session box saying "Woodcutting" or "NOT woodcutting", the logs
 * cut this session and per hour, a bird's nest notification, and respawn timers on felled trees.
 *
 * COUNTED FROM THE GAME'S OWN LINE, as RuneLite counts it. Every log is announced with
 * woodcut.rs2:129, "You get some <lowercase(oc_name($product))>.", and SkillingData.LOGS_MESSAGES
 * holds that line for every product in trees.dbrow - logs, oak logs, charcoal off a burnt tree,
 * bark off a hollow tree. Matched exactly, so "You get some wool." from shearing a sheep is not a
 * log.
 *
 * "WOODCUTTING" IS THE SWING, as in RuneLite: one of the axes' chop animations (every struct an
 * axe's woodcutting_struct names, woodcut.rs2:67), with SkillingSession's three seconds' grace
 * between one swing and the server's next.
 *
 * RESPAWN TIMERS ONLY ON THE TREES WITH A FIXED TIME. Oak, willow, maple, yew, magic, teak,
 * mahogany and the hollow trees have a respawnrate in trees.dbrow. A plain tree has 0 there, which
 * woodcut.rs2 turns into add(120, random(80)) ticks - a time the server rolls and never says - so
 * a plain stump gets no pie rather than one that is wrong by up to a minute.
 *
 * WHAT IS NOT HERE FROM RUNELITE: redwoods, the Forestry events and the clue nest are later Old
 * School content this game does not have.
 */
@PluginDescriptor(
	name = "Woodcutting",
	description = "Logs cut this session, whether you are chopping, and tree respawn timers",
	key = "woodcutting",
	apiLevel = 15
)
public final class WoodcuttingPlugin extends Plugin {

	/** bird_nest.rs2:9, the line the server sends as a nest drops at your feet. */
	static final String NEST_MESSAGE = "A bird's nest falls out of the tree.";

	@ConfigItem(keyName = "statTimeout", name = "Reset stats",
		description = "Minutes without a log before the session is cleared. 0 keeps it until you log out")
	public int statTimeout = 5;

	@ConfigItem(keyName = "showWoodcuttingStats", name = "Show session stats")
	public boolean showWoodcuttingStats = true;

	@ConfigItem(keyName = "showWoodcuttingState", name = "Show 'Woodcutting' / 'NOT woodcutting'")
	public boolean showWoodcuttingState = true;

	@ConfigItem(keyName = "showNestNotification", name = "Bird nest notification")
	public boolean showNestNotification = true;

	@ConfigItem(keyName = "showRespawnTimers", name = "Show respawn timers")
	public boolean showRespawnTimers = true;

	final SkillingSession session = new SkillingSession();

	final RespawnTimers timers = new RespawnTimers(SkillingData.TREE_LIVE, SkillingData.TREE_DEPLETED,
		SkillingData.TREE_RESPAWN_TICKS);

	protected void startUp() {
		this.session.reset();
		this.timers.clear();
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				WoodcuttingPlugin.this.drawBox(g);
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
				if (WoodcuttingPlugin.this.showRespawnTimers && WoodcuttingPlugin.this.ctx.isLoggedIn()) {
					SkillingBox.drawTimers(WoodcuttingPlugin.this.ctx, g, WoodcuttingPlugin.this.timers.timers(),
						SkillingSession.clock.now());
				}
			}
		});
	}

	protected void shutDown() {
		this.session.reset();
		this.timers.clear();
	}

	/** Whether a game line is a log. */
	static boolean isLog(String message) {
		return SkillingSession.contains(SkillingData.LOGS_MESSAGES, message);
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (event.type != 0) {
			// A game message only: anybody can SAY "You get some logs." in public chat.
			return;
		}
		String line = SkillingSession.plain(event.message);
		if (isLog(line)) {
			this.session.record(SkillingSession.clock.now());
		} else if (line.equals(NEST_MESSAGE) && this.showNestNotification) {
			this.ctx.notify("Woodcutting", "A bird's nest has fallen out of the tree!");
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		long now = SkillingSession.clock.now();
		this.session.expire(now, this.statTimeout);
		if (!this.ctx.isLoggedIn()) {
			return;
		}
		if (SkillingSession.contains(SkillingData.WOODCUTTING_ANIMS, this.ctx.getPlayerAnimation())) {
			this.session.sawAnimation(now);
		}
		if (this.showRespawnTimers) {
			this.timers.scan(now, SkillingBox.scan(this.ctx, this.timers.ids), SkillingBox.scene(this.ctx));
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (!event.isLoggedIn()) {
			this.session.reset();
			this.timers.clear();
		}
	}

	private void drawBox(OverlayGraphics g) {
		if (!this.ctx.isLoggedIn() || !this.session.active()) {
			return;
		}
		long now = SkillingSession.clock.now();
		boolean chopping = this.session.isSkilling(now,
			SkillingSession.contains(SkillingData.WOODCUTTING_ANIMS, this.ctx.getPlayerAnimation()));
		g.setFont(OverlayGraphics.FONT_SMALL);
		SkillingBox.draw(g, SkillingBox.X, SkillingBox.Y,
			this.showWoodcuttingState ? SkillingBox.title("Woodcutting", chopping) : null,
			chopping ? SkillingBox.GREEN : SkillingBox.RED,
			rows(this.session, now, this.showWoodcuttingStats));
	}

	/** RuneLite's rows: the logs cut, and the rate once there are three to make one from. */
	static List<String[]> rows(SkillingSession session, long now, boolean showStats) {
		List<String[]> rows = new ArrayList<String[]>();
		if (!showStats || session.count() <= 0) {
			return rows;
		}
		rows.add(new String[] { "Logs cut:", Integer.toString(session.count()) });
		if (session.count() > 2) {
			rows.add(new String[] { "Logs/hr:", Integer.toString(session.perHour(now)) });
		}
		return rows;
	}
}
