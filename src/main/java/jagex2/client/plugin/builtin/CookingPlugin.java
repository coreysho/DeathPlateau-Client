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
 * RuneLite's Cooking plugin: a session box saying "Cooking" or "NOT cooking" with how many came
 * out cooked (and per hour) and how many burnt (and what share), and a countdown on fermenting wine.
 *
 * COUNTED FROM THE GAME'S OWN LINES. cooking.rs2 sends a row's own successmessage or burnmessage
 * from cooking_generic.dbrow when it has one, and otherwise builds "You successfully cook <an
 * item>." and "You accidentally burn the <item>." itself (cooking.rs2's attempt_cook_item). So a
 * line is cooked or burnt if it is one of the table's own lines (SkillingData, generated and held
 * to the table) or starts the way the two defaults do; the Lunar Bake Pie spell's "You
 * successfully bake ..." (lunar_skilling.rs2:127) and the handful of cooking lines sent from other
 * scripts - the karambwan cooked through, sinew, the chompy, Tutorial Island - are in the table
 * too, each checked to still be in the file it came from.
 *
 * "YOU DELIBERATELY BURN THE NICELY COOKED MEAT" IS COOKED. It is that row's success line - the
 * burnt meat is what was asked for - and it is matched as one before anything looks for "burn".
 *
 * "COOKING" IS THE ANIMATION - a range or oven, or a fire (cooking.rs2's $anim) - with three
 * seconds' grace between items, which is RuneLite's own allowance in this plugin.
 *
 * THE FERMENTING TIMER is wine.rs2's: squeezing grapes into a jug sends "You squeeze the grapes
 * into the jug. The wine begins to ferment." and starts a 20-tick timer (twelve seconds), and every
 * jug restarts it, since the server's settimer does. RuneLite counts the same twelve seconds.
 */
@PluginDescriptor(
	name = "Cooking",
	description = "Food cooked and burnt this session, whether you are cooking, and a wine timer",
	key = "cooking",
	apiLevel = 15
)
public final class CookingPlugin extends Plugin {

	static final int NEITHER = 0;
	static final int COOKED = 1;
	static final int BURNT = 2;

	/** cooking.rs2's default success line, and lunar_skilling.rs2:127's. */
	static final String[] COOKED_PREFIXES = { "You successfully cook ", "You successfully bake " };

	/** cooking.rs2's default burn line. */
	static final String BURNT_PREFIX = "You accidentally burn the ";

	/** wine.rs2:18. */
	static final String WINE_MESSAGE = "You squeeze the grapes into the jug. The wine begins to ferment.";

	/** wine.rs2:20, settimer(fermenting_wine, 20): twenty ticks. */
	static final long FERMENT_MS = 20 * 600L;

	@ConfigItem(keyName = "statTimeout", name = "Reset stats",
		description = "Minutes without cooking before the session is cleared. 0 keeps it until you log out")
	public int statTimeout = 5;

	@ConfigItem(keyName = "fermentTimer", name = "Fermenting timer",
		description = "How long until the wine you just made has fermented")
	public boolean fermentTimer = true;

	final SkillingSession session = new SkillingSession();

	/** When the wine will have fermented, or 0 for none fermenting. */
	long fermentDone;

	protected void startUp() {
		this.session.reset();
		this.fermentDone = 0L;
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				CookingPlugin.this.draw(g);
			}
		});
	}

	protected void shutDown() {
		this.session.reset();
		this.fermentDone = 0L;
	}

	/** Cooked, burnt or neither. See the class comment for the order. */
	static int classify(String message) {
		if (SkillingSession.contains(SkillingData.COOKED_MESSAGES, message)) {
			return COOKED;
		}
		if (SkillingSession.contains(SkillingData.BURNT_MESSAGES, message) || message.startsWith(BURNT_PREFIX)) {
			return BURNT;
		}
		for (int i = 0; i < COOKED_PREFIXES.length; i++) {
			if (message.startsWith(COOKED_PREFIXES[i])) {
				return COOKED;
			}
		}
		return NEITHER;
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (event.type != 0) {
			return;
		}
		String line = SkillingSession.plain(event.message);
		long now = SkillingSession.clock.now();
		int result = classify(line);
		if (result == COOKED) {
			this.session.record(now);
		} else if (result == BURNT) {
			this.session.recordBurnt(now);
		} else if (line.equals(WINE_MESSAGE)) {
			this.fermentDone = now + FERMENT_MS;
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		long now = SkillingSession.clock.now();
		this.session.expire(now, this.statTimeout);
		if (this.ctx.isLoggedIn()
				&& SkillingSession.contains(SkillingData.COOKING_ANIMS, this.ctx.getPlayerAnimation())) {
			this.session.sawAnimation(now);
		}
		if (this.fermentDone != 0L && now >= this.fermentDone) {
			this.fermentDone = 0L;
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (!event.isLoggedIn()) {
			this.session.reset();
			this.fermentDone = 0L;
		}
	}

	private void draw(OverlayGraphics g) {
		if (!this.ctx.isLoggedIn()) {
			return;
		}
		long now = SkillingSession.clock.now();
		g.setFont(OverlayGraphics.FONT_SMALL);
		int y = SkillingBox.Y;
		if (this.session.active()) {
			boolean cooking = this.session.isSkilling(now,
				SkillingSession.contains(SkillingData.COOKING_ANIMS, this.ctx.getPlayerAnimation()));
			y += SkillingBox.draw(g, SkillingBox.X, y, SkillingBox.title("Cooking", cooking),
				cooking ? SkillingBox.GREEN : SkillingBox.RED, rows(this.session, now)) + 4;
		}
		List<String[]> wine = fermentRows(this.fermentTimer, this.fermentDone, now);
		if (!wine.isEmpty()) {
			SkillingBox.draw(g, SkillingBox.X, y, "Fermenting", SkillingBox.WHITE, wine);
		}
	}

	/**
	 * RuneLite's rows: "Cooked:" with the rate beside it once there is one, and "Burnt:" with its
	 * share beside it once there is one. Both always shown, as in RuneLite - a session with no burns
	 * is worth seeing say 0.
	 */
	static List<String[]> rows(SkillingSession session, long now) {
		List<String[]> rows = new ArrayList<String[]>();
		int cooked = session.count();
		int burnt = session.burnt();
		rows.add(new String[] { "Cooked:", cooked + (cooked >= 1 ? " (" + session.perHour(now) + "/hr)" : "") });
		rows.add(new String[] { "Burnt:",
			burnt + (burnt >= 1 ? " (" + SkillingSession.burntPercent(cooked, burnt) + "%)" : "") });
		return rows;
	}

	/** The wine's countdown, or nothing when no wine is fermenting or the timer is off. */
	static List<String[]> fermentRows(boolean on, long done, long now) {
		List<String[]> rows = new ArrayList<String[]>();
		if (on && done != 0L && now < done) {
			rows.add(new String[] { "Wine:", SkillingBox.clock(done - now) });
		}
		return rows;
	}
}
