package jagex2.client.plugin.builtin;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameStateChanged;

/**
 * A warning before you are logged out for being idle, and a countdown to it. After RuneLite's
 * Logout Timer.
 *
 * WHY NOT RUNELITE'S. RuneLite's plugin stretches Old School's five-minute idle timeout to up to
 * thirty, which it can do because there the CLIENT decides: it counts its own idle ticks and logs
 * itself out. Here the SERVER decides, so there is nothing a client could stretch, and a plugin
 * that seemed to would be lying. What a player can use is to know it is coming, so this warns.
 *
 * THE SERVER'S RULE (Engine-TS World.processLogouts, UserInput.isUserInput). Ten minutes - 1000
 * ticks, NODE_IDLE_LOGOUT_TICKS' default - after the last thing the server counted as you being
 * there, it logs you out, waiting first for any fight to end; after thirty it does not wait. What
 * counts: anything you do (a click on the world, an item, a button, a dialogue, a chat line sent),
 * a mouse click anywhere in the game, turning the camera, and moving the mouse over the game.
 * What does not: a key typed into the chat line (nothing is sent until Enter), the mouse moved
 * outside the window, and the client's own keep-alive packets. Administrators are never logged out
 * for being idle, so they are never warned.
 *
 * The client keeps the same clock (ctx.getMillisSinceInput): it knows exactly which packets it has
 * sent, and judges each the way the server does. Only a live server logs anybody out for being idle
 * (NODE_PRODUCTION); on a test server the warning comes and nothing follows it.
 *
 * Off by default, as RuneLite's is.
 */
@PluginDescriptor(
	name = "Logout timer",
	description = "Warns you before you are logged out for being idle",
	key = "logout-timer",
	apiLevel = 25
)
public final class LogoutTimerPlugin extends Plugin {

	/** Engine-TS Environment.NODE_IDLE_LOGOUT_TICKS' default: the idle logout, in server ticks. */
	static final int IDLE_LOGOUT_TICKS = 1000;
	/** One server tick. */
	static final long TICK_MS = 600L;
	/** Ten minutes. */
	static final long IDLE_LOGOUT_MS = IDLE_LOGOUT_TICKS * TICK_MS;

	@ConfigItem(keyName = "warnSeconds", name = "Warning time",
		description = "How many seconds before the idle logout to warn you (10 to 540)")
	public int warnSeconds = 60;

	@ConfigItem(keyName = "notify", name = "Notify",
		description = "A chat message, and a desktop notification when the game is not focused")
	public boolean notify = true;

	@ConfigItem(keyName = "showTimer", name = "Show countdown",
		description = "A box counting down to the logout while the warning is up")
	public boolean showTimer = true;

	final InfoBox box = new InfoBox("Idle logout").setLabel("Idle");

	/** Whether this idle stretch has been warned about. Any input starts a new stretch. */
	boolean warned;

	@Override
	protected void startUp() {
		this.warned = false;
	}

	@Override
	protected void shutDown() {
		this.warned = false;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		this.warned = false;
		this.removeInfoBox(this.box);
	}

	/** How long the warning is up for, clamped to something the ten minutes can hold. */
	long warnMillis() {
		return Math.max(10, Math.min(540, this.warnSeconds)) * 1000L;
	}

	/** Time left before the idle logout, after {@code idle} milliseconds without input; never below 0. */
	static long left(long idle) {
		return Math.max(0L, IDLE_LOGOUT_MS - idle);
	}

	/** "1:05", whole seconds rounded up, so the box reaches 0:00 when the time is up and not before. */
	static String clock(long millis) {
		long seconds = (Math.max(0L, millis) + 999L) / 1000L;
		return seconds / 60L + ":" + (seconds % 60L < 10L ? "0" : "") + seconds % 60L;
	}

	/** What the warning says, with this many milliseconds left. */
	static String warning(long left) {
		long seconds = (left + 999L) / 1000L;
		String when = seconds >= 60L && seconds % 60L == 0L
			? seconds / 60L + (seconds == 60L ? " minute" : " minutes")
			: seconds + (seconds == 1L ? " second" : " seconds");
		return "You will be logged out for being idle in " + when + ". Move the mouse or click to stay logged in.";
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		long idle = this.ctx.isAdministrator() ? -1L : this.ctx.getMillisSinceInput();
		if (idle < 0L) {
			this.warned = false;
			this.removeInfoBox(this.box);
			return;
		}
		long left = left(idle);
		boolean due = left <= this.warnMillis();
		if (!due) {
			this.warned = false;
			this.removeInfoBox(this.box);
			return;
		}
		if (!this.warned) {
			this.warned = true;
			if (this.notify) {
				this.ctx.notify("Logout timer", warning(left));
			}
		}
		if (this.showTimer) {
			this.box.setText(clock(left)).setTextColour(left <= 10000L ? 0xFF0000 : 0xFFFFFF)
				.setTooltip("Idle logout|Logged out for being idle in " + clock(left) + "|Move the mouse or click to stay logged in");
			this.addInfoBox(this.box);
		} else {
			this.removeInfoBox(this.box);
		}
	}
}
