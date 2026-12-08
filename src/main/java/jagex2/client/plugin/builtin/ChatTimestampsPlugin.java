package jagex2.client.plugin.builtin;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;

/**
 * A time in front of every chat line, "[12:34] Zezima: hi". RuneLite's Chat Timestamps.
 *
 * WHAT IS RUNELITE'S. The format setting, its key and its default "[HH:mm]", written in Java's
 * SimpleDateFormat letters, and a broken format falling back to that default rather than to
 * nothing. The stamp is in front of the name, on every kind of line - game messages, public and
 * private chat, the clan channel, trade and duel requests - and on the split private chat over the
 * game as well. Turning the plugin on stamps the lines already there, because the client keeps
 * when each message arrived; turning it off takes every stamp away again.
 *
 * THE PLAYER'S OWN TIME ZONE, NOT THE SERVER'S. A message's time is the moment it reached this
 * client, and it is written in the zone this computer is set to (TimeZone.getDefault, as RuneLite
 * formats with ZoneId.systemDefault) - so someone in London sees London time and someone in Ohio
 * sees Ohio time, whatever zone the server's box runs on. Nothing here names a zone.
 *
 * WHAT IS DIFFERENT. RuneLite has two colours, for the opaque and the transparent chatbox, both
 * unset by default so a stamp takes the colour of its line. This chatbox is never transparent, so
 * there is one colour, and "unset" is a switch: Colour timestamps off (the default) draws each
 * stamp in its line's colour, as RuneLite's unset colour does. The words of AM/PM and of month names
 * are English whatever the computer's language, because the game's font draws only the Latin
 * alphabet - a Chinese locale's afternoon would come out as boxes.
 *
 * HOW. The client draws the stamp (Plugin.chatTimestamp, API 25) and makes room for it when it
 * wraps a line, so a full line does not run under the scrollbar; a change of format wraps the
 * chatbox again. Chat history keeps each message's time, so a line put back after a login keeps
 * the time it was said.
 */
@PluginDescriptor(
	name = "Chat timestamps",
	description = "Add timestamps to chat messages",
	key = "chat-timestamps",
	apiLevel = 25
)
public final class ChatTimestampsPlugin extends Plugin {

	/** RuneLite's default, and what a format that will not parse falls back to. */
	static final String DEFAULT_FORMAT = "[HH:mm]";

	@ConfigItem(keyName = "format", name = "Timestamp format",
		description = "yyyy year, MM month, dd day, HH hour (24-hour), hh hour (12-hour), mm minute, ss second, a AM/PM")
	public String format = DEFAULT_FORMAT;

	@ConfigItem(keyName = "colourTimestamps", name = "Colour timestamps",
		description = "Draw timestamps in the colour below, not in the colour of their line")
	public boolean colourTimestamps = false;

	@ConfigItem(keyName = "opaqueTimestamp", name = "Timestamp colour", colour = true,
		description = "The colour of timestamps, when Colour timestamps is on")
	public String opaqueTimestamp = "000000";

	/** The formatter for {@link #builtFor} in {@link #builtIn}, rebuilt when either changes. */
	private SimpleDateFormat formatter;
	private String builtFor;
	private TimeZone builtIn;

	/** The zone the stamps are written in: this computer's. A field so the test can pin one. */
	TimeZone zone;

	@Override
	protected void startUp() {
		this.formatter = null;
		this.builtFor = null;
	}

	@Override
	protected void shutDown() {
		this.formatter = null;
		this.builtFor = null;
	}

	/** RuneLite's updateFormatter: the setting's format, or the default when it does not parse. */
	static SimpleDateFormat formatterFor(String format, TimeZone zone) {
		SimpleDateFormat out;
		try {
			out = new SimpleDateFormat(format == null ? DEFAULT_FORMAT : format, Locale.ENGLISH);
		} catch (IllegalArgumentException broken) {
			out = new SimpleDateFormat(DEFAULT_FORMAT, Locale.ENGLISH);
		}
		out.setTimeZone(zone != null ? zone : TimeZone.getDefault());
		return out;
	}

	/** RuneLite's generateTimestamp: the moment, in the player's zone, in the player's format. */
	String stamp(long millis) {
		String want = this.format == null ? DEFAULT_FORMAT : this.format;
		TimeZone in = this.zone != null ? this.zone : TimeZone.getDefault();
		if (this.formatter == null || !want.equals(this.builtFor) || !in.equals(this.builtIn)) {
			this.formatter = formatterFor(want, in);
			this.builtFor = want;
			this.builtIn = in;
		}
		// the font draws no tags in a chat line, so a stamp never carries one
		return this.formatter.format(new Date(millis)).replace("@", "");
	}

	@Override
	protected String chatTimestamp(long millis) {
		String stamp = this.stamp(millis);
		return stamp.trim().length() == 0 ? null : stamp;
	}

	@Override
	protected int chatTimestampColour() {
		return this.colourTimestamps ? PluginConfig.parseColour(this.opaqueTimestamp) : -1;
	}
}
