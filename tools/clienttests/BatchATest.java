/*
 * Headless test for batch A: Chat timestamps, Report button, Friend list, Examine and Logout timer.
 *
 * WHAT THIS GUARDS.
 *
 * Chat timestamps: a stamp in the server's zone rather than the player's is a clock an hour or a
 * continent wrong for most people; a format that will not parse leaving every line unstamped looks
 * like the plugin is off; a stamp with no room made for it runs a full line under the scrollbar; and a
 * line that forgets when it arrived - moved up the buffer, rewrapped, put back by Chat history - shows
 * the wrong time with total confidence.
 *
 * Report button: the 12- and 24-hour clocks crossed, "Server Time" in some zone other than the
 * server's, a login timer that wraps at a day.
 *
 * Friend list: a count against Old School's limits rather than this server's says 12/400 to a player
 * the server will stop at 200; a title on a list still loading says 0/200; a retitle that could reach
 * a button breaks the rule that plugins cannot relabel what a player presses; and a hidden friend's
 * login line that still shows is the option doing nothing.
 *
 * Examine: a shop's stock priced as its whole stack, coins priced at all, a note priced as a note
 * (nothing), the price going on whatever game message comes next after a click that wrote none.
 *
 * Logout timer: a warning on the wrong clock is worse than none. The ten minutes, and which packets
 * count, are checked against the engine's own source; the client's clock is driven through the real
 * outgoing buffer, opcode by opcode.
 *
 * Plugin logic runs with no client; where there is a display a real Client wraps, rewraps and
 * restores lines, retitles the lists and keeps the idle clock.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jagex2.client.Client;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.FriendMenuOpening;
import jagex2.client.plugin.event.MenuOptionClicked;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;

public class BatchATest {

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String why) {
		System.out.println("  SKIP  " + why);
	}

	static final TimeZone UTC = TimeZone.getTimeZone("UTC");
	static final TimeZone TOKYO = TimeZone.getTimeZone("Asia/Tokyo");

	/** 7 December 2026, 18:02:03 UTC: 1:02:03 PM in New York, 3:02:03 AM on the 8th in Tokyo. */
	static final long T;

	static {
		Calendar c = Calendar.getInstance(UTC);
		c.clear();
		c.set(2026, Calendar.DECEMBER, 7, 18, 2, 3);
		T = c.getTimeInMillis();
	}

	public static void main(String[] args) throws Exception {
		System.out.println("1. chat timestamps");
		timestamps();
		System.out.println();
		System.out.println("2. report button");
		reportButton();
		System.out.println();
		System.out.println("3. friend list");
		friendList();
		System.out.println();
		System.out.println("4. examine");
		examine();
		System.out.println();
		System.out.println("5. logout timer");
		logoutTimer();
		System.out.println();
		System.out.println("6. the engine's rules and the content's ids");
		engine();
		content();
		System.out.println();
		System.out.println("7. in a client");
		inAClient();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed");
		System.exit(0);
	}

	static String plain(String tagged) {
		return tagged == null ? null : tagged.replaceAll("@[a-z0-9]{3}@", "");
	}

	// ------------------------------------------------------------------ 1

	static void timestamps() {
		ChatTimestampsPlugin p = new ChatTimestampsPlugin();
		check("[HH:mm]".equals(p.format), "RuneLite's default format, [HH:mm]");
		p.zone = UTC;
		check("[18:02]".equals(p.stamp(T)), "a stamp in the zone it is given: [18:02] in UTC (" + p.stamp(T) + ")");
		p.zone = TOKYO;
		p.format = "[HH:mm]";
		check("[03:02]".equals(p.stamp(T)), "and [03:02] in Tokyo, the same moment (" + p.stamp(T) + ")");

		TimeZone was = TimeZone.getDefault();
		try {
			TimeZone.setDefault(TOKYO);
			ChatTimestampsPlugin fresh = new ChatTimestampsPlugin();
			check("[03:02]".equals(fresh.stamp(T)), "with no zone pinned, the computer's own zone - no zone is hard-coded (" + fresh.stamp(T) + ")");
			TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
			ChatTimestampsPlugin west = new ChatTimestampsPlugin();
			check("[10:02]".equals(west.stamp(T)), "...and a player on the west coast sees west-coast time (" + west.stamp(T) + ")");
		} finally {
			TimeZone.setDefault(was);
		}

		p.zone = UTC;
		p.format = "hh:mm:ss a";
		check("06:02:03 PM".equals(p.stamp(T)), "the format setting is used, AM/PM in English (" + p.stamp(T) + ")");
		p.format = "[HH:mm 'oops";
		check("[18:02]".equals(p.stamp(T)), "a format that will not parse falls back to [HH:mm], as RuneLite's does (" + p.stamp(T) + ")");
		p.format = "[QQ]";
		check("[18:02]".equals(p.stamp(T)), "...an unknown letter too (" + p.stamp(T) + ")");
		p.format = "'@red@'HH";
		check("red18".equals(p.stamp(T)), "a stamp carries no colour tag (" + p.stamp(T) + ")");

		check(p.chatTimestampColour() == -1, "Colour timestamps off: the line's own colour");
		p.colourTimestamps = true;
		p.opaqueTimestamp = "12AB34";
		check(p.chatTimestampColour() == 0x12AB34, "on: the chosen colour");
	}

	// ------------------------------------------------------------------ 2

	static ReportButtonPlugin report(final long[] now) {
		ReportButtonPlugin p = new ReportButtonPlugin();
		p.clock = new ReportButtonPlugin.Clock() {
			public long now() {
				return now[0];
			}
		};
		p.localZone = TOKYO;
		return p;
	}

	static void reportButton() {
		long[] now = { T };
		ReportButtonPlugin p = report(now);
		check(ReportButtonPlugin.LOGIN_TIME.equals(p.time), "Login Timer is the default, as RuneLite's");
		check(ReportButtonPlugin.TIME_12H.equals(p.switchTimeFormat), "and the 12-hour clock");

		p.time = ReportButtonPlugin.LOGIN_TIME;
		check(p.text(T, 0) == null, "no login seen yet: the button keeps its own words");
		p.loginTime = T - (3600 + 65) * 1000L;
		check("01:01:05".equals(p.text(T, 0)), "a session timer, 01:01:05 (" + p.text(T, 0) + ")");
		p.loginTime = T - 25 * 3600 * 1000L;
		check("25:00:00".equals(p.text(T, 0)), "past a day it keeps counting (" + p.text(T, 0) + ")");

		p.time = ReportButtonPlugin.UTC;
		check("6:02:03 PM".equals(p.text(T, 0)), "UTC on the 12-hour clock (" + p.text(T, 0) + ")");
		p.switchTimeFormat = ReportButtonPlugin.TIME_24H;
		check("18:02:03".equals(p.text(T, 0)), "...and on the 24-hour one (" + p.text(T, 0) + ")");
		p.switchTimeFormat = ReportButtonPlugin.TIME_12H;

		p.time = ReportButtonPlugin.SERVER;
		check("1:02:03 PM".equals(p.text(T, 0)), "Server Time is US Eastern, where the server is (" + p.text(T, 0) + ")");
		p.time = ReportButtonPlugin.LOCAL_TIME;
		check("3:02:03 AM".equals(p.text(T, 0)), "Local Time is the computer's zone (" + p.text(T, 0) + ")");
		p.time = ReportButtonPlugin.DATE;
		check("Dec. 08, 2026".equals(p.text(T, 0)), "the date, RuneLite's MMM. dd, yyyy, in the computer's zone (" + p.text(T, 0) + ")");

		p.time = ReportButtonPlugin.GAME_TICKS;
		p.ticksSinceLogin = 0;
		p.onGameTick(null);
		p.onGameTick(null);
		p.onGameTick(null);
		check("3".equals(p.text(T, 0)), "game ticks since the login (" + p.text(T, 0) + ")");

		p.time = ReportButtonPlugin.IDLE_TIME;
		check("12:05".equals(p.text(T, 725000L)), "idle time in mm:ss, every minute in the first field (" + p.text(T, 725000L) + ")");
		check(p.text(T, -1L) == null, "idle time unknown: the button's own words");
	}

	// ------------------------------------------------------------------ 3

	static void friendList() {
		check("Friends - W2 (12/200)".equals(FriendListPlugin.friendsTitle(2, 12, 200)), "RuneLite's friends title, world and count against the limit");
		check("Ignores - W2 (3/100)".equals(FriendListPlugin.ignoreTitle(2, 3, 100)), "and the ignore list's");
		check(FriendListPlugin.friendsTitle(2, -1, 200) == null && FriendListPlugin.ignoreTitle(2, -1, 100) == null,
			"a list still loading keeps its own title");

		check("Zezima".equals(FriendListPlugin.loginName("Zezima has logged in.")), "whose login line this is");
		check("Zezima".equals(FriendListPlugin.loginName("Zezima has logged out.")), "and logout line");
		check(FriendListPlugin.loginName("You have logged in.x") == null, "any other line is nobody's");

		FriendListPlugin p = new FriendListPlugin();
		p.setHidden("Zezima", true);
		check(p.filterChatMessage(1, "", "Zezima has logged in.", 5, false) == null, "a hidden friend's login line is hidden");
		check(p.filterChatMessage(1, "", "zezima has logged out.", 5, false) == null, "and their logout line, whatever the case");
		check("Alice has logged in.".equals(p.filterChatMessage(1, "", "Alice has logged in.", 5, false)), "another friend's still shows");
		check("Zezima has logged in.".equals(p.filterChatMessage(1, "Zezima", "Zezima has logged in.", 2, false)),
			"public chat that happens to say it is left alone");

		FriendMenuOpening row = new FriendMenuOpening("Zezima", false);
		p.onFriendMenuOpening(row);
		check(row.rows().contains(FriendListPlugin.SHOW_NOTIFICATIONS), "a hidden friend's menu offers Show notifications");
		FriendMenuOpening other = new FriendMenuOpening("Alice", false);
		p.onFriendMenuOpening(other);
		check(other.rows().contains(FriendListPlugin.HIDE_NOTIFICATIONS), "another's offers Hide notifications");
		FriendMenuOpening ignored = new FriendMenuOpening("Alice", true);
		p.onFriendMenuOpening(ignored);
		check(ignored.rows().isEmpty(), "and the ignore list offers neither");

		java.util.List<String> back = FriendListPlugin.load(FriendListPlugin.save(p.hidden));
		check(back.size() == 1 && back.contains("zezima"), "the hidden names survive the file (" + back + ")");
		p.setHidden("Zezima", false);
		check(!p.isHidden("Zezima"), "Show notifications brings them back");
	}

	// ------------------------------------------------------------------ 4

	static final int LOBSTER = 379;
	static final int LOBSTER_NOTE = 380;
	static final int JUNK = 1;

	static ExaminePlugin examiner() {
		ExaminePlugin p = new ExaminePlugin();
		p.prices = new ExaminePlugin.Prices() {
			public String name(int objId) {
				return objId == ExaminePlugin.PLATINUM_TOKEN ? "Platinum token" : objId == JUNK ? "Junk" : objId == ExaminePlugin.COINS ? "Coins" : "Lobster";
			}

			public long value(int objId) {
				return objId == LOBSTER ? 150 : objId == ExaminePlugin.COINS ? 1 : 0;
			}

			public int unnoted(int objId) {
				return objId == LOBSTER_NOTE ? LOBSTER : objId;
			}
		};
		return p;
	}

	static void examine() {
		ExaminePlugin p = examiner();
		String one = p.priceLine(LOBSTER, 1);
		check("Price of Lobster: Value 150 HA value 90".equals(plain(one)), "one: RuneLite's line, store value in place of GE (" + plain(one) + ")");
		check(one != null && one.startsWith("@bla@Price of @blu@Lobster@bla@:"), "the name in the examine blue, the rest black");
		String three = p.priceLine(LOBSTER, 3);
		check("Price of 3 x Lobster: Value 450 (150ea) HA value 270 (90ea)".equals(plain(three)), "a stack: the whole and each (" + plain(three) + ")");
		check(three != null && three.indexOf("@blu@450") >= 0 && three.indexOf("@blu@150@bla@ea)") >= 0, "the numbers in blue");
		String noted = p.priceLine(LOBSTER_NOTE, 1);
		check("Price of Lobster: Value 150 HA value 90".equals(plain(noted)), "a note is priced as what it is a note of (" + plain(noted) + ")");
		check(p.priceLine(ExaminePlugin.COINS, 1000) == null, "nothing for coins");
		check(p.priceLine(JUNK, 1) == null, "nothing for an item worth nothing");
		String plat = p.priceLine(ExaminePlugin.PLATINUM_TOKEN, 5);
		check("Price of 5 x Platinum token: Value 5,000 (1,000ea)".equals(plain(plat)), "platinum: 1,000 each and no alch (" + plain(plat) + ")");

		p.onMenuOptionClicked(new MenuOptionClicked("Examine", ExaminePlugin.EXAMINE_GROUND, LOBSTER, 0, 0));
		check(p.pending != null && p.pending[0] == LOBSTER, "an examine of an item on the ground is noted");
		p.onClientTick(new ClientTick(1));
		check(p.pending == null, "and forgotten at the next frame if no line came");
		MenuOptionClicked consumed = new MenuOptionClicked("Examine", ExaminePlugin.EXAMINE_GROUND, LOBSTER, 0, 0);
		consumed.consume();
		p.onMenuOptionClicked(consumed);
		check(p.pending == null, "a click another plugin stopped is not");
		p.onMenuOptionClicked(new MenuOptionClicked("Examine", 1025, 5, 0, 0));
		check(p.pending == null, "an npc's examine is the server's and is left alone");
	}

	// ------------------------------------------------------------------ 5

	static void logoutTimer() {
		check(LogoutTimerPlugin.IDLE_LOGOUT_MS == 600000L, "ten minutes: 1000 ticks of 600ms");
		check(LogoutTimerPlugin.left(540000L) == 60000L, "a minute left after nine idle");
		check(LogoutTimerPlugin.left(700000L) == 0L, "never below nothing");
		check("1:00".equals(LogoutTimerPlugin.clock(60000L)) && "0:30".equals(LogoutTimerPlugin.clock(29001L)),
			"the countdown rounds up, so 0:00 is the moment and not a second before (" + LogoutTimerPlugin.clock(29001L) + ")");
		check("0:00".equals(LogoutTimerPlugin.clock(0L)) && "10:00".equals(LogoutTimerPlugin.clock(600000L)), "0:00 and 10:00");
		String w = LogoutTimerPlugin.warning(60000L);
		check("You will be logged out for being idle in 1 minute. Move the mouse or click to stay logged in.".equals(w), "the warning (" + w + ")");
		check(LogoutTimerPlugin.warning(45000L).indexOf("in 45 seconds.") > 0, "seconds when it is not whole minutes");
		LogoutTimerPlugin p = new LogoutTimerPlugin();
		check(p.warnSeconds == 60 && p.warnMillis() == 60000L, "a minute's warning by default");
		p.warnSeconds = 2;
		check(p.warnMillis() == 10000L, "never less than ten seconds");
		p.warnSeconds = 9999;
		check(p.warnMillis() == 540000L, "never more than nine minutes");
		check(!new LogoutTimerPlugin().getClass().getAnnotation(jagex2.client.plugin.PluginDescriptor.class).enabledByDefault(),
			"off by default, as RuneLite's");
	}

	// ------------------------------------------------------------------ 6

	static File engineRepo() {
		String named = System.getProperty("dp.engine", "");
		return named.length() > 0 ? new File(named) : new File(new File(System.getProperty("dp.root", ".")).getAbsoluteFile().getParentFile(), "Engine-TS");
	}

	static String read(File f) throws Exception {
		return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).replace("\r", "");
	}

	static void engine() throws Exception {
		File engine = engineRepo();
		File prot = new File(engine, "src/network/game/client/ClientGameProt.ts");
		if (!prot.isFile()) {
			skip("no engine at " + engine + ", so the idle rules cannot be checked against it");
			return;
		}
		Map<String, Integer> ids = new HashMap<String, Integer>();
		Matcher m = Pattern.compile("static readonly ([A-Z_0-9]+) = new ClientGameProt\\((\\d+),").matcher(read(prot));
		while (m.find()) {
			ids.put(m.group(1), Integer.valueOf(m.group(2)));
		}
		String[] never = { "NO_TIMEOUT", "PONG", "IDLE_TIMER", "EVENT_APPLET_FOCUS", "EVENT_HAS_WINDOW", "EVENT_SYNTH_ERROR",
			"MAP_BUILD_COMPLETE", "ANTICHEAT_OPLOGIC1", "ANTICHEAT_OPLOGIC2", "ANTICHEAT_OPLOGIC3", "ANTICHEAT_OPLOGIC4",
			"ANTICHEAT_OPLOGIC5", "ANTICHEAT_CYCLELOGIC1", "ANTICHEAT_CYCLELOGIC2", "ANTICHEAT_CYCLELOGIC3",
			"ANTICHEAT_CYCLELOGIC4", "ANTICHEAT_CYCLELOGIC5", "ANTICHEAT_CYCLELOGIC6", "EVENT_MOUSE_MOVE" };
		Set<Integer> want = new HashSet<Integer>();
		for (String name : never) {
			want.add(ids.get(name));
		}
		Set<Integer> have = new HashSet<Integer>();
		int[] list = (int[]) staticField(Client.class, "NOT_USER_INPUT");
		for (int op : list) {
			have.add(op);
		}
		check(want.equals(have), "the packets that never count are the engine's keep-alives, focus, anticheat and mouse-move (" + have.size() + " of " + want.size() + ")");
		check(counts(ids.get("EVENT_MOUSE_CLICK")) && counts(ids.get("EVENT_CAMERA_POSITION")) && counts(ids.get("OPHELD1"))
			&& counts(ids.get("MESSAGE_PUBLIC")) && counts(ids.get("IF_BUTTON")) && counts(ids.get("MOVE_GAMECLICK")),
			"a click, the camera, an item op, a chat line, a button and a walk all count");
		check(!counts(ids.get("NO_TIMEOUT")) && !counts(ids.get("IDLE_TIMER")), "the keep-alive and the client's own idle report do not");

		File input = new File(engine, "src/engine/entity/tracking/UserInput.ts");
		if (input.isFile()) {
			String text = read(input);
			check(text.indexOf("ClientGameProtCategory.USER_EVENT") >= 0 && text.indexOf("EVENT_MOUSE_CLICK") >= 0
				&& text.indexOf("EVENT_CAMERA_POSITION") >= 0 && text.indexOf("message.data.length > 0") >= 0,
				"UserInput.isUserInput still reads: a user event, a click, the camera, a mouse move with a position");
		}
		File env = new File(engine, "src/util/Environment.ts");
		if (env.isFile()) {
			Matcher t = Pattern.compile("NODE_IDLE_LOGOUT_TICKS: tryParseInt\\(process\\.env\\.NODE_IDLE_LOGOUT_TICKS, (\\d+)\\)").matcher(read(env));
			int ticks = t.find() ? Integer.parseInt(t.group(1)) : -1;
			check(ticks == LogoutTimerPlugin.IDLE_LOGOUT_TICKS, "the idle logout is the engine's default, " + ticks + " ticks");
		}
		File world = new File(engine, "src/engine/World.ts");
		if (world.isFile()) {
			String text = read(world);
			check(text.indexOf("player.staffModLevel < 3") >= 0, "the engine spares staff level 3 and up, which the login rank byte calls 2");
		}
		File friends = new File(engine, "src/server/friend/FriendServerRepository.ts");
		if (friends.isFile()) {
			String text = read(friends);
			Matcher f = Pattern.compile("const limit = account\\.members \\? (\\d+) : (\\d+);").matcher(text);
			boolean found = f.find();
			check(found && Integer.parseInt(f.group(1)) == Client.FRIEND_LIMIT_MEMBERS && Integer.parseInt(f.group(2)) == Client.FRIEND_LIMIT_FREE,
				"friends: " + (found ? f.group(1) + " for a member, " + f.group(2) + " for anyone else" : "the limit line is gone") + ", as the engine allows");
			Matcher i = Pattern.compile("selectFrom\\('ignorelist'\\)[\\s\\S]*?>= (\\d+)\\)").matcher(text);
			boolean ifound = i.find();
			check(ifound && Integer.parseInt(i.group(1)) == Client.IGNORE_LIMIT, "ignores: " + (ifound ? i.group(1) : "?") + ", as the engine allows");
		}
	}

	static boolean counts(Integer op) throws Exception {
		Method m = Client.class.getDeclaredMethod("countsAsUserInput", int.class);
		m.setAccessible(true);
		return op != null && (Boolean) m.invoke(null, op.intValue());
	}

	static File contentRepo() {
		String named = System.getProperty("dp.content", "");
		return named.length() > 0 ? new File(named) : new File(new File(System.getProperty("dp.root", ".")).getAbsoluteFile().getParentFile(), "DeathPlateau-Content");
	}

	static Map<String, Integer> pack(File file) throws Exception {
		Map<String, Integer> out = new HashMap<String, Integer>();
		for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
			int eq = line.indexOf('=');
			if (eq > 0) {
				try {
					out.put(line.substring(eq + 1).trim(), Integer.parseInt(line.substring(0, eq).trim()));
				} catch (NumberFormatException notAnId) {
					// a header
				}
			}
		}
		return out;
	}

	static void content() throws Exception {
		File content = contentRepo();
		if (!new File(content, "pack/interface.pack").isFile()) {
			skip("no content repo at " + content + ", so the ids cannot be checked against it");
			return;
		}
		Map<String, Integer> ifs = pack(new File(content, "pack/interface.pack"));
		check(Integer.valueOf(FriendListPlugin.FRIENDS_TITLE).equals(ifs.get("friends:com_1")), "the friends title is friends:com_1, " + ifs.get("friends:com_1"));
		check(Integer.valueOf(FriendListPlugin.IGNORE_TITLE).equals(ifs.get("ignore:com_1")), "the ignore title is ignore:com_1, " + ifs.get("ignore:com_1"));
		check(Integer.valueOf(ExaminePlugin.SHOP_STOCK).equals(ifs.get("shop_template:inv")), "a shop's stock is shop_template:inv, " + ifs.get("shop_template:inv"));
		Map<String, Integer> objs = pack(new File(content, "pack/obj.pack"));
		check(Integer.valueOf(ExaminePlugin.COINS).equals(objs.get("coins")), "coins are " + objs.get("coins"));
		check(Integer.valueOf(ExaminePlugin.PLATINUM_TOKEN).equals(objs.get("platinum_token")), "a platinum token is " + objs.get("platinum_token"));
	}

	// ------------------------------------------------------------------ 7

	static Object staticField(Class<?> c, String name) throws Exception {
		Field f = c.getDeclaredField(name);
		f.setAccessible(true);
		return f.get(null);
	}

	static Object field(Object o, String name) throws Exception {
		Class<?> c = o.getClass();
		while (c != null) {
			try {
				Field f = c.getDeclaredField(name);
				f.setAccessible(true);
				return f.get(o);
			} catch (NoSuchFieldException up) {
				c = c.getSuperclass();
			}
		}
		throw new NoSuchFieldException(name);
	}

	static Object invoke(Object o, String name, Class<?>[] types, Object... args) throws Exception {
		Class<?> c = o.getClass();
		while (true) {
			try {
				Method m = c.getDeclaredMethod(name, types);
				m.setAccessible(true);
				return m.invoke(o, args);
			} catch (NoSuchMethodException up) {
				c = c.getSuperclass();
				if (c == null) {
					throw up;
				}
			}
		}
	}

	/** Whether every line of the message with this id says it arrived at {@code time}. */
	static boolean allArrived(Client client, int id, long time) throws Exception {
		int[] ids = (int[]) field(client, "messageId");
		long[] times = (long[]) field(client, "messageTime");
		boolean any = false;
		for (int i = 0; i < 100; i++) {
			if (client.messageText[i] != null && ids[i] == id) {
				any = true;
				if (times[i] != time) {
					return false;
				}
			}
		}
		return any;
	}

	static int lineOf(Client client, String text) {
		for (int i = 0; i < 100; i++) {
			if (client.messageText[i] != null && client.messageText[i].startsWith(text)) {
				return i;
			}
		}
		return -1;
	}

	/** How many lines the message with this id takes. */
	static int linesOf(Client client, int id) throws Exception {
		int[] ids = (int[]) field(client, "messageId");
		int n = 0;
		for (int i = 0; i < 100; i++) {
			if (client.messageText[i] != null && ids[i] == id) {
				n++;
			}
		}
		return n;
	}

	static PluginManager.Entry entry(PluginManager manager, String key) {
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals(key)) {
				return e;
			}
		}
		return null;
	}

	static Plugin pluginOf(PluginManager.Entry e) throws Exception {
		Field pf = PluginManager.Entry.class.getDeclaredField("plugin");
		pf.setAccessible(true);
		return (Plugin) pf.get(e);
	}

	static boolean hasBox(Plugin p, jagex2.client.plugin.InfoBox box) throws Exception {
		Method m = Plugin.class.getDeclaredMethod("hasInfoBox", jagex2.client.plugin.InfoBox.class);
		m.setAccessible(true);
		return (Boolean) m.invoke(p, box);
	}

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Lord Fooby";
		PluginManager manager = new PluginManager(client, null, null, null);
		client.plugins = manager;
		manager.reload();
		String[] keys = { "chat-timestamps", "report-button", "friend-list", "examine", "logout-timer" };
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
		boolean all = true;
		for (String key : keys) {
			all &= entry(manager, key) != null;
		}
		check(all, "all five are built in");
		if (!all) {
			return;
		}
		jagex2.graphics.PixFont font = new jagex2.graphics.PixFont() {
		};
		java.util.Arrays.fill(font.charAdvance, 6);
		client.fontPlain12 = font;
		client.hasFocus = true; // so a warning makes no desktop notification
		manager.onClientTick(1);

		timestampsInAClient(client, manager, font);
		friendListInAClient(client, manager);
		examineInAClient(client, manager);
		idleInAClient(client, manager);
		reportInAClient(client, manager);
	}

	static void timestampsInAClient(Client client, PluginManager manager, jagex2.graphics.PixFont font) throws Exception {
		PluginManager.Entry e = entry(manager, "chat-timestamps");
		ChatTimestampsPlugin p = (ChatTimestampsPlugin) pluginOf(e);
		int prefix = (Integer) invoke(client, "chatPrefixWidth", new Class<?>[] { String.class, String.class, int.class }, "Someone", "x", 2);
		int chatWidth = (Integer) staticField(Client.class, "CHAT_WIDTH");
		// A line that just fits beside its name, and will not once a stamp is in front of it.
		int room = (chatWidth - prefix - 24) / 6;
		StringBuilder words = new StringBuilder();
		while (words.length() < room - 3) {
			words.append("ab ");
		}
		String text = words.toString().trim();
		client.addMessage("Someone", text, 2);
		int[] ids = (int[]) field(client, "messageId");
		int id = ids[lineOf(client, "ab ab")];
		long[] times = (long[]) field(client, "messageTime");
		long arrived = client.messageTimeOf(id);
		check(arrived > 0L && Math.abs(System.currentTimeMillis() - arrived) < 60000L, "a message keeps when it arrived");
		check(linesOf(client, id) == 1, "with no stamp it fits on one line");

		manager.setEnabled(e, true);
		p.zone = UTC;
		manager.onClientTick(100);
		int shift = (Integer) invoke(client, "chatStampShift", new Class<?>[] { jagex2.graphics.PixFont.class, int.class }, font, lineOf(client, "ab ab"));
		String stamp = manager.chatTimestamp(T);
		check("[18:02]".equals(stamp), "the client asks the plugin for the stamp (" + stamp + ")");
		check(shift == font.stringWid(p.stamp(arrived) + " "), "a stamped line moves right by the stamp and a space (" + shift + ")");
		check(linesOf(client, id) == 2, "turning it on wraps the lines already there to make room (" + linesOf(client, id) + " lines)");
		boolean fits = true;
		for (int i = 0; i < 100; i++) {
			if (client.messageText[i] != null && ids[i] == id) {
				int width = font.stringWid(client.messageText[i]) + shift + (client.messageCont[i] ? client.messageIndent[i] : prefix);
				fits &= width <= chatWidth;
			}
		}
		check(fits, "and every line of it fits the chatbox with its stamp");
		check(allArrived(client, id, arrived), "rewrapped, every line of it still arrived when it did");
		int cont = -1;
		for (int i = 0; i < 100; i++) {
			if (client.messageText[i] != null && ids[i] == id && client.messageCont[i]) {
				cont = i;
			}
		}
		int contShift = cont < 0 ? -1 : (Integer) invoke(client, "chatStampShift", new Class<?>[] { jagex2.graphics.PixFont.class, int.class }, font, cont);
		check(contShift == shift, "its second line moves right too, under its text");

		client.addMessage("", "You catch a shrimp.", 0);
		check(allArrived(client, id, arrived), "a newer message pushes it up the buffer and its time goes with it");

		p.colourTimestamps = true;
		p.opaqueTimestamp = "00FF00";
		check(manager.chatTimestampColour() == 0x00FF00, "the stamp's colour is the plugin's when it has one");
		p.colourTimestamps = false;
		check(manager.chatTimestampColour() == -1, "and the line's own when not");

		// Chat history puts a line back with the time it was said.
		PluginManager.Entry history = entry(manager, "chat-history");
		if (history != null) {
			manager.setEnabled(history, true);
			client.addMessage("Alice", "hello from before", 2);
			long said = client.messageTimeOf(ids[lineOf(client, "hello from before")]);
			Thread.sleep(40);
			client.addMessage("", ChatHistoryPlugin.WELCOME + ".", 0);
			int back = lineOf(client, "hello from before");
			check(back >= 0 && back < lineOf(client, ChatHistoryPlugin.WELCOME) && times[back] == said,
				"a line Chat history puts back keeps the time it was said, not the login's");
			manager.setEnabled(history, false);
		}
		client.restoreMessage("Bob", "restored", 2, "", T);
		check(times[lineOf(client, "restored")] == T, "a restored line is stamped with the time it is given");

		manager.setEnabled(e, false);
		manager.onClientTick(101);
		check(linesOf(client, id) == 1, "turning it off wraps them back (" + linesOf(client, id) + " lines)");
		check(manager.chatTimestamp(T) == null, "and nothing is stamped");
		String[] whole = (String[]) field(client, "messageWhole");
		check(text.equals(whole[lineOf(client, "ab ab")]), "a message's whole text is kept through every rewrap");
	}

	static void friendListInAClient(Client client, PluginManager manager) throws Exception {
		PluginManager.Entry e = entry(manager, "friend-list");
		FriendListPlugin p = (FriendListPlugin) pluginOf(e);
		Client.nodeId = 11;
		client.friendlistStatus = 2;
		client.friendCount = 12;
		client.ignoreCount = 3;
		client.membersAccount = 1;
		client.friendName[0] = "Alice";
		client.friendName37[0] = jagex2.jstring.JString.toBase37("Alice");
		client.friendWorld[0] = 12;
		manager.setEnabled(e, true);
		manager.onClientTick(200);
		String own = "Friends List - World 2";
		check("Friends - W2 (12/200)".equals(manager.componentText(FriendListPlugin.FRIENDS_TITLE, own, false)),
			"a member's friends title, 12 of 200 (" + manager.componentText(FriendListPlugin.FRIENDS_TITLE, own, false) + ")");
		check("Ignores - W2 (3/100)".equals(manager.componentText(FriendListPlugin.IGNORE_TITLE, "Ignore List", false)),
			"the ignore title, 3 of 100 (" + manager.componentText(FriendListPlugin.IGNORE_TITLE, "Ignore List", false) + ")");
		check(own.equals(manager.componentText(FriendListPlugin.FRIENDS_TITLE, own, true)), "words set for a label never reach a button");
		client.membersAccount = 0;
		manager.onClientTick(201);
		check("Friends - W2 (12/100)".equals(manager.componentText(FriendListPlugin.FRIENDS_TITLE, own, false)), "a free account's limit is 100");
		client.friendlistStatus = 1;
		manager.onClientTick(202);
		check(own.equals(manager.componentText(FriendListPlugin.FRIENDS_TITLE, own, false)), "a list still loading keeps its own title");
		client.friendlistStatus = 2;
		client.membersAccount = 1;
		manager.onClientTick(203);

		p.showWorldOnLogin = true;
		client.addMessage("", "Alice has logged in.", 5);
		check(lineOf(client, "Alice has logged in. (World 3)") >= 0, "Show world on login: the world as the list writes it, node 12 is World 3");
		p.setHidden("Alice", true);
		client.addMessage("", "Alice has logged out.", 5);
		check(lineOf(client, "Alice has logged out.") < 0, "a hidden friend's logout line never reaches the chatbox");
		manager.onPlayerMenuOption(FriendListPlugin.SHOW_NOTIFICATIONS, "Alice");
		check(!p.isHidden("Alice") && lineOf(client, "Login notifications for Alice are now shown.") >= 0, "Show notifications says so");
		manager.onPlayerMenuOption(FriendListPlugin.HIDE_NOTIFICATIONS, "Alice");
		String saved = (String) invoke(p, "readData", new Class<?>[] { String.class }, FriendListPlugin.HIDDEN_FILE);
		check(FriendListPlugin.load(saved).contains("alice"), "a hidden friend is written to the file, for the next login");
		manager.onPlayerMenuOption(FriendListPlugin.SHOW_NOTIFICATIONS, "Alice");

		manager.setEnabled(e, false);
		client.friendCount = 13;
		manager.setEnabled(e, true);
		String stale = manager.componentText(FriendListPlugin.FRIENDS_TITLE, own, false);
		check(own.equals(stale), "turned back on, no count left over from before it was off (" + stale + ")");
		manager.onClientTick(204);
		check("Friends - W2 (13/200)".equals(manager.componentText(FriendListPlugin.FRIENDS_TITLE, own, false)),
			"and the next frame counts again");
		manager.setEnabled(e, false);
		check(own.equals(manager.componentText(FriendListPlugin.FRIENDS_TITLE, own, false)), "turned off, the title is the game's again");
	}

	static void examineInAClient(Client client, PluginManager manager) throws Exception {
		PluginManager.Entry e = entry(manager, "examine");
		ExaminePlugin p = (ExaminePlugin) pluginOf(e);
		manager.setEnabled(e, true);
		ExaminePlugin stub = examiner();
		p.prices = stub.prices;
		Component.types = new Component[6000];
		Component.data = new byte[6000][];
		int bag = ItemPricesPlugin.INVENTORY;
		for (int com : new int[] { bag, ExaminePlugin.SHOP_STOCK }) {
			Component c = new Component();
			c.id = com;
			c.type = 2;
			c.width = 4;
			c.height = 7;
			c.invSlotObjId = new int[28];
			c.invSlotObjCount = new int[28];
			c.invSlotOffsetX = new int[20];
			c.invSlotOffsetY = new int[20];
			c.invSlotObjId[5] = LOBSTER + 1;
			c.invSlotObjCount[5] = 7;
			Component.types[com] = c;
		}
		manager.onMenuOptionClicked("Examine", ExaminePlugin.EXAMINE_HELD, LOBSTER, 5, bag);
		client.addMessage("", "Some nicely cooked lobster.", 0);
		check(plain(client.messageText[0]).equals("Price of 7 x Lobster: Value 1,050 (150ea) HA value 630 (90ea)")
			&& "Some nicely cooked lobster.".equals(client.messageText[1]),
			"a stack in the pack is priced whole, after its examine (" + plain(client.messageText[0]) + ")");
		manager.onMenuOptionClicked("Examine", ExaminePlugin.EXAMINE_HELD, LOBSTER, 5, ExaminePlugin.SHOP_STOCK);
		client.addMessage("", "Some nicely cooked lobster.", 0);
		check("Price of Lobster: Value 150 HA value 90".equals(plain(client.messageText[0])),
			"a shop's stock is priced as one, as RuneLite's (" + plain(client.messageText[0]) + ")");
		manager.onMenuOptionClicked("Examine", ExaminePlugin.EXAMINE_GROUND, LOBSTER, 0, 0);
		manager.onClientTick(300);
		client.addMessage("", "You catch a shrimp.", 0);
		check("You catch a shrimp.".equals(client.messageText[0]), "a game message after a click that wrote no line is not priced");
		manager.setEnabled(e, false);
		Component.types = null;
		Component.data = null;
	}

	static void idleInAClient(Client client, PluginManager manager) throws Exception {
		jagex2.client.plugin.PluginContext ctx = (jagex2.client.plugin.PluginContext) field(manager, "ctx");
		client.out.field1284 = new jagex2.io.Isaac(new int[4]);
		client.out.opcodeSent = (java.util.function.IntConsumer) field(client, "outgoingWatch");
		client.lastUserInputMillis = 1L;
		client.out.pos = 0;
		client.out.p1isaac(40);
		client.out.p1isaac(202);
		client.out.p1isaac(171);
		check(client.lastUserInputMillis == 1L, "a keep-alive, the idle report and an empty mouse report do not reset the idle clock");
		client.out.p1isaac(19);
		check(System.currentTimeMillis() - client.lastUserInputMillis < 5000L, "a mouse click does");
		client.lastUserInputMillis = System.currentTimeMillis() - 5000L;
		long idle = ctx.getMillisSinceInput();
		check(idle >= 5000L && idle < 15000L, "the idle clock reads the time since (" + idle + "ms)");
		client.out.pos = 0;

		PluginManager.Entry e = entry(manager, "logout-timer");
		LogoutTimerPlugin p = (LogoutTimerPlugin) pluginOf(e);
		manager.setEnabled(e, true);
		client.staffmodlevel = 0;
		client.lastUserInputMillis = System.currentTimeMillis() - (LogoutTimerPlugin.IDLE_LOGOUT_MS - 30000L);
		manager.onClientTick(400);
		check(hasBox(p, p.box) && p.box.getText() != null && p.box.getText().startsWith("0:"), "inside the warning time the countdown is up (" + p.box.getText() + ")");
		check(lineOf(client, "You will be logged out for being idle in 30 seconds.") >= 0, "and the warning is said");
		client.lastUserInputMillis = System.currentTimeMillis();
		manager.onClientTick(401);
		check(!hasBox(p, p.box) && !p.warned, "any input takes it down, and the next idle stretch is warned again");
		client.lastUserInputMillis = System.currentTimeMillis() - (LogoutTimerPlugin.IDLE_LOGOUT_MS - 120000L);
		manager.onClientTick(402);
		check(!hasBox(p, p.box), "not before the warning time");
		client.staffmodlevel = 1;
		client.lastUserInputMillis = System.currentTimeMillis() - (LogoutTimerPlugin.IDLE_LOGOUT_MS - 30000L);
		manager.onClientTick(403);
		check(hasBox(p, p.box), "a moderator is logged out for being idle like anyone, so is warned");
		client.staffmodlevel = 2;
		manager.onClientTick(404);
		check(!hasBox(p, p.box), "an administrator never is, so is not");
		client.staffmodlevel = 0;
		manager.setEnabled(e, false);

		client.ingame = false;
		check(ctx.getMillisSinceInput() == -1L, "logged out, there is no idle clock");
		client.ingame = true;
	}

	static void reportInAClient(Client client, PluginManager manager) throws Exception {
		PluginManager.Entry e = entry(manager, "report-button");
		ReportButtonPlugin p = (ReportButtonPlugin) pluginOf(e);
		final long[] now = { T };
		p.clock = new ReportButtonPlugin.Clock() {
			public long now() {
				return now[0];
			}
		};
		String label = (String) invoke(client, "reportButtonLabel", new Class<?>[0]);
		check("Report abuse".equals(label), "with no plugin the button says Report abuse");
		manager.setEnabled(e, true);
		now[0] = T + 65000L;
		label = (String) invoke(client, "reportButtonLabel", new Class<?>[0]);
		check("00:01:05".equals(label), "turned on mid-session, the login timer counts from then (" + label + ")");
		client.ingame = false;
		label = (String) invoke(client, "reportButtonLabel", new Class<?>[0]);
		check("Report abuse".equals(label), "logged out, Report abuse");
		client.ingame = true;
		manager.setEnabled(e, false);
		label = (String) invoke(client, "reportButtonLabel", new Class<?>[0]);
		check("Report abuse".equals(label), "turned off, Report abuse");
	}
}
