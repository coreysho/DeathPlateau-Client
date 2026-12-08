package jagex2.client.plugin.builtin;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * A clock, a session timer or another reading on the Report button under the chatbox, in place of
 * "Report abuse". RuneLite's Report Button.
 *
 * WHAT IS RUNELITE'S. The two settings, their keys and their words - "Display options" and "Time
 * format" - and the readings: the date ("Dec. 07, 2026"), how long you have been logged in
 * (the default), the time in UTC, your own local time, game ticks since you logged in, and how long
 * you have been idle; 12-hour (the default) or 24-hour clocks, with seconds. The button still opens
 * the report screen: only its words change.
 *
 * WHAT IS DIFFERENT.
 * <ul>
 * <li>"Jagex HQ Time" is "Server Time": the time where this game's server is, US Eastern
 *     (America/New_York), which is the zone its machine runs on. It is the one reading that names
 *     a zone, because naming one is what it is for; Local Time is this computer's.</li>
 * <li>"Idle Time" is the time since this client last sent the server something it counts as you
 *     being there - the clock the server's idle logout runs on (ctx.getMillisSinceInput) - where
 *     RuneLite's is the client's own mouse and keyboard counters. A key typed into the chat line
 *     sends nothing until Enter, so here it does not reset the clock, and nor does it for the server.</li>
 * <li>The 12-hour clock is written "1:02:03 PM" in English rather than in the computer's locale's
 *     medium time style, which in some languages has letters the game's font cannot draw.</li>
 * <li>A login timer past a day keeps counting ("25:00:00") where RuneLite's wraps to zero.</li>
 * </ul>
 */
@PluginDescriptor(
	name = "Report button",
	description = "Replace the text on the Report button with the current time",
	key = "report-button",
	apiLevel = 25
)
public final class ReportButtonPlugin extends Plugin {

	// RuneLite's TimeStyle, in its order, with Jagex HQ Time as this game's server time.
	static final String DATE = "Date";
	static final String LOGIN_TIME = "Login Timer";
	static final String UTC = "UTC Time";
	static final String SERVER = "Server Time";
	static final String LOCAL_TIME = "Local Time";
	static final String GAME_TICKS = "Game Ticks";
	static final String IDLE_TIME = "Idle Time";

	static final String TIME_12H = "12-hour";
	static final String TIME_24H = "24-hour";

	/** Where the server is. See the class comment: the one reading that names a zone. */
	static final String SERVER_ZONE = "America/New_York";

	@ConfigItem(keyName = "time", name = "Display options", description = "What the Report button shows",
		choices = { DATE, LOGIN_TIME, UTC, SERVER, LOCAL_TIME, GAME_TICKS, IDLE_TIME })
	public String time = LOGIN_TIME;

	@ConfigItem(keyName = "switchTimeFormat", name = "Time format", description = "A 12-hour or a 24-hour clock",
		choices = { TIME_12H, TIME_24H })
	public String switchTimeFormat = TIME_12H;

	/** When this session began, by System.currentTimeMillis(); 0 before a login has been seen. */
	long loginTime;

	/** Game ticks since the login. */
	int ticksSinceLogin;

	/** Where "now" comes from. The test sets its own. */
	interface Clock {
		long now();
	}

	Clock clock = new Clock() {
		public long now() {
			return System.currentTimeMillis();
		}
	};

	/** This computer's zone, for Local Time. A field so the test can pin one. */
	TimeZone localZone;

	@Override
	protected void startUp() {
		// Turned on mid-session: the timer counts from now, as RuneLite's does until the next login.
		this.loginTime = this.ctx != null && this.ctx.isLoggedIn() ? this.clock.now() : 0L;
		this.ticksSinceLogin = 0;
	}

	@Override
	protected void shutDown() {
		this.loginTime = 0L;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (event.isLoggedIn()) {
			this.loginTime = this.clock.now();
			this.ticksSinceLogin = 0;
		} else {
			this.loginTime = 0L;
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		this.ticksSinceLogin++;
	}

	@Override
	protected String reportButtonText() {
		if (this.ctx == null || !this.ctx.isLoggedIn()) {
			return null;
		}
		return this.text(this.clock.now(), this.ctx.getMillisSinceInput());
	}

	/** What the button says at {@code now}, with {@code idleMillis} since the last input (-1 unknown). */
	String text(long now, long idleMillis) {
		String style = this.time == null ? LOGIN_TIME : this.time;
		if (style.equals(DATE)) {
			return date(now, this.localZone);
		}
		if (style.equals(UTC)) {
			return clock(now, TimeZone.getTimeZone("UTC"), this.switchTimeFormat);
		}
		if (style.equals(SERVER)) {
			return clock(now, TimeZone.getTimeZone(SERVER_ZONE), this.switchTimeFormat);
		}
		if (style.equals(LOCAL_TIME)) {
			return clock(now, this.localZone != null ? this.localZone : TimeZone.getDefault(), this.switchTimeFormat);
		}
		if (style.equals(GAME_TICKS)) {
			return Integer.toString(this.ticksSinceLogin);
		}
		if (style.equals(IDLE_TIME)) {
			return idleMillis < 0 ? null : minutesSeconds(idleMillis);
		}
		// Login Timer, and any value a later release no longer offers
		return this.loginTime <= 0L ? null : hoursMinutesSeconds(now - this.loginTime);
	}

	/** RuneLite's DATE_FORMAT, "MMM. dd, yyyy". */
	static String date(long now, TimeZone zone) {
		SimpleDateFormat format = new SimpleDateFormat("MMM. dd, yyyy", Locale.ENGLISH);
		format.setTimeZone(zone != null ? zone : TimeZone.getDefault());
		return format.format(new Date(now));
	}

	/** A clock with seconds: "1:02:03 PM", or "13:02:03" on the 24-hour setting. */
	static String clock(long now, TimeZone zone, String timeFormat) {
		SimpleDateFormat format = new SimpleDateFormat(TIME_24H.equals(timeFormat) ? "HH:mm:ss" : "h:mm:ss a", Locale.ENGLISH);
		format.setTimeZone(zone);
		return format.format(new Date(now));
	}

	/** "HH:mm:ss" of a length of time, hours not wrapping at a day. */
	static String hoursMinutesSeconds(long millis) {
		long seconds = Math.max(0L, millis) / 1000L;
		return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600L, seconds / 60L % 60L, seconds % 60L);
	}

	/** DurationFormatUtils' "mm:ss": every minute in the first field, as RuneLite's idle time shows it. */
	static String minutesSeconds(long millis) {
		long seconds = Math.max(0L, millis) / 1000L;
		return String.format(Locale.ROOT, "%02d:%02d", seconds / 60L, seconds % 60L);
	}
}
