package jagex2.client.plugin.builtin;

import jagex2.client.plugin.PluginApi;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.worldmap.MapLabels;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Discord status plugin: the frames it writes, the words it shows, where it says you are, and
 * how it behaves towards a Discord that is there, missing, refusing, pinging and going away.
 *
 * Run by run_discordtest.py, which also runs this with "pipe PATH" or "socket PATH" against a
 * stand-in Discord listening on a real Windows named pipe or Unix socket, so the code that opens
 * the operating system's pipe runs too - not only the in-memory one below.
 */
public class DiscordTest {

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

	public static void main(String[] args) throws Exception {
		if (args.length == 2) {
			realPipe(args[0], args[1]);
			System.exit(fails > 0 ? 1 : 0);
		}
		System.out.println("1. the wire");
		wire();
		System.out.println();
		System.out.println("2. the words");
		words();
		System.out.println();
		System.out.println("3. where you are");
		places();
		content(System.getProperty("dp.content", ""));
		System.out.println();
		System.out.println("4. towards a Discord");
		discord();
		System.out.println();
		System.out.println("5. the plugin itself");
		plugin();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed");
		System.exit(0);
	}

	// ------------------------------------------------------------------ 1

	static void wire() throws IOException {
		byte[] f = DiscordIpc.frame(1, "{}");
		check(Arrays.equals(f, new byte[] { 1, 0, 0, 0, 2, 0, 0, 0, '{', '}' }),
			"a frame is the opcode and the length, little-endian, then the JSON: " + Arrays.toString(f));
		byte[] big = DiscordIpc.frame(0x01020304, new String(new char[300]).replace('\0', 'a'));
		check(big[0] == 4 && big[3] == 1 && big[4] == 44 && big[5] == 1, "300 bytes is 44, 1 - the low byte first");
		String accented = "Zézima \u2603";
		DiscordIpc.Frame back = DiscordIpc.read(new java.io.ByteArrayInputStream(DiscordIpc.frame(3, accented)));
		check(back.op == 3 && back.payload.equals(accented), "a frame reads back as it was written, in UTF-8");
		check(DiscordIpc.getIntLE(DiscordIpc.frame(1, accented), 4) == accented.getBytes(StandardCharsets.UTF_8).length,
			"the length counts bytes, not characters (" + accented.length() + " characters)");
		boolean refused = false;
		byte[] huge = new byte[8];
		DiscordIpc.putIntLE(huge, 0, 1);
		DiscordIpc.putIntLE(huge, 4, Integer.MAX_VALUE);
		try {
			DiscordIpc.read(new java.io.ByteArrayInputStream(huge));
		} catch (IOException e) {
			refused = true;
		} catch (Throwable t) {
			refused = false;
		}
		check(refused, "a frame claiming two gigabytes is refused, not allocated");
		check(DiscordIpc.quote("a\"b\\c\nd\u0001").equals("\"a\\\"b\\\\c\\nd\\u0001\""),
			"quotes, backslashes, newlines and control characters are escaped: " + DiscordIpc.quote("a\"b\\c\nd\u0001"));
		String set = DiscordIpc.setActivity(42L, null, "7");
		check(set.equals("{\"cmd\":\"SET_ACTIVITY\",\"args\":{\"pid\":42,\"activity\":null},\"nonce\":\"7\"}"),
			"clearing is SET_ACTIVITY with a null activity: " + set);
		check(DiscordIpc.pid() > 0L, "this process's id is found (" + DiscordIpc.pid() + ")");
	}

	// ------------------------------------------------------------------ 2

	static void words() {
		check("Training Woodcutting".equals(DiscordPlugin.doing("woodcutting")), "woodcutting reads as Training Woodcutting");
		check("Training Runecraft".equals(DiscordPlugin.doing("runecraft")), "and runecraft as Training Runecraft");
		for (String c : new String[] { "attack", "defence", "strength", "hitpoints", "ranged", "magic" }) {
			check("In combat".equals(DiscordPlugin.doing(c)), c + " is a fight, not a skill being trained");
		}
		check("Training Prayer".equals(DiscordPlugin.doing("prayer")), "prayer is trained, not fought (bones)");
		check(DiscordPlugin.doing("-unused-") == null && DiscordPlugin.doing("") == null, "an unused slot says nothing");

		String j = DiscordPlugin.json("Training Fishing", "In Catherby", 1234L, "https://x.test/i.png", "Combat level 3", "https://x.test");
		check(j.contains("\"details\":\"Training Fishing\"") && j.contains("\"state\":\"In Catherby\""), "the two lines: " + j);
		check(j.contains("\"timestamps\":{\"start\":1234}"), "the time played counts from the login, in milliseconds");
		check(j.contains("\"large_image\":\"https://x.test/i.png\"") && j.contains("\"large_text\":\"Combat level 3\""), "the picture and its words");
		check(j.contains("\"buttons\":[{\"label\":\"Play Death Plateau\",\"url\":\"https://x.test\"}]"), "the website button");
		check("Play Death Plateau".length() <= 32, "the button's label is in Discord's 32");
		String bare = DiscordPlugin.json(null, "x", 0L, "https://x.test/i.png", null, "http://x.test");
		check(!bare.contains("details") && !bare.contains("state") && !bare.contains("timestamps"),
			"a line too short for Discord, a missing one and no login time are all left out: " + bare);
		check(!bare.contains("buttons"), "a button that is not https is left out, as Discord would refuse it");
		String longLine = new String(new char[300]).replace('\0', 'w');
		String cut = DiscordPlugin.line(longLine);
		check(cut.length() == 128, "a line over Discord's 128 is cut to 128 (" + cut.length() + ")");
		check(DiscordPlugin.levels(87, 1520).equals("Combat level 87 - Total level 1520"), "the levels line");
	}

	// ------------------------------------------------------------------ 3

	/** Tiles everyone knows, mostly the game's own teleports, and what the status should say there. */
	static final String[][] SPOTS = {
		{ "3213,3424", "In Varrock", "Varrock Teleport" },
		{ "3221,3218", "In Lumbridge", "Lumbridge Teleport" },
		{ "2965,3378", "In Falador", "Falador Teleport" },
		{ "2661,3301", "In East Ardougne", "Ardougne Teleport, the market" },
		{ "2757,3478", "At Camelot Castle", "Camelot Teleport" },
		{ "2804,3433", "In Catherby", "Catherby Teleport" },
		{ "2692,3489", "In Seers' Village", "Seers' Village, spelled as a reader expects" },
		{ "2441,3090", "At Castle Wars", "ring of dueling" },
		{ "3565,3289", "At the Barrows", "the mounds, inside Morytania's box" },
		{ "3087,3496", "In Edgeville", "amulet of glory" },
		{ "3105,3251", "In Draynor Village", "amulet of glory" },
		{ "3293,3163", "In Al Kharid", "amulet of glory" },
		{ "3315,3235", "At the Duel Arena", "ring of dueling" },
		{ "3052,3488", "At the Monastery", "combat bracelet" },
		{ "2865,3546", "At the Warriors' Guild", "combat bracelet" },
		{ "2611,3393", "At the Fishing Guild", "skills necklace" },
		{ "3113,3163", "At the Wizards' Tower", "necklace of passage" },
		{ "3492,3471", "In Canifis", "Kharyrll Teleport" },
		{ "2802,2705", "On Ape Atoll", "Ape Atoll Teleport" },
		{ "2891,3671", "On Trollheim", "Trollheim Teleport" },
		{ "2113,3915", "On Lunar Isle", "Moonclan Teleport" },
		{ "2865,3600", "On Death Plateau", "the plateau itself" },
		{ "3190,9833", "In the Varrock Sewers", "a labelled dungeon" },
		{ "3100,3600", "In the Wilderness", "level 11" },
		{ "3100,3920", "In the Wilderness", "level 51 - and never which level" },
		{ "3045,10323", "In the Wilderness", "the dungeon under it" },
		{ "2500,9300", "In a dungeon", "underground with no name near" },
	};

	static void places() {
		for (String[] spot : SPOTS) {
			String[] xz = spot[0].split(",");
			String got = DiscordPlugin.place(Integer.parseInt(xz[0]), Integer.parseInt(xz[1]));
			check(spot[1].equals(got), spot[0] + " (" + spot[2] + ") says \"" + spot[1] + "\" (got \"" + got + "\")");
		}
		check(DiscordPlugin.place(2000, 2000) == null, "the open sea says nothing rather than something wrong");
		check(!DiscordPlugin.wilderness(3087, 3519) && DiscordPlugin.wilderness(3087, 3520), "the Wilderness starts at the ditch, z 3520");

		// Every teleport the world map knows lands somewhere the status can name, or deliberately
		// nowhere: a place with no name is better than a wrong one, so the count is reported.
		int named = 0;
		List<String> unnamed = new ArrayList<>();
		for (String t : WorldMapPoints.TELEPORTS) {
			String[] parts = t.split("\\|");
			String[] xz = parts[0].split(",");
			if (DiscordPlugin.place(Integer.parseInt(xz[0]), Integer.parseInt(xz[1])) != null) {
				named++;
			} else {
				unnamed.add(parts[2]);
			}
		}
		check(named * 10 >= WorldMapPoints.TELEPORTS.length * 8,
			named + " of " + WorldMapPoints.TELEPORTS.length + " teleports land somewhere named; not: " + unnamed);

		for (String p : DiscordPlugin.PLACES) {
			String label = p.substring(0, p.indexOf('|'));
			int at = Arrays.asList(MapLabels.NAME).indexOf(label);
			check(at >= 0 && MapLabels.RANK[at] == MapLabels.RANK_PLACE, "\"" + label + "\" is still a landmark on the world map");
		}
		for (String a : DiscordPlugin.AREAS) {
			String[] box = a.substring(0, a.indexOf('|')).split(",");
			check(Integer.parseInt(box[0]) < Integer.parseInt(box[2]) && Integer.parseInt(box[1]) < Integer.parseInt(box[3]),
				a + " is a box the right way round");
		}
	}

	/** Each area, and an npc the content spawns inside it - what each box was checked against. */
	static final String[][] AREA_NPCS = {
		{ "At Castle Wars", "castlewars_" },
		{ "At Pest Control", "pest_" },
		{ "At the Barrows", "barrows_" },
		{ "In the Barrows crypts", "barrows_" },
		{ "In TzHaar City", "tzhaar_" },
		{ "In the God Wars Dungeon", "gwd_" },
		{ "At the Mage Training Arena", "magictraining_" },
		{ "On Death Plateau", "death_troll" },
		{ "On Trollheim", "troll_" },
		{ "In Canifis", "canafis_" },
		{ "In Port Phasmatys", "ahoy_ghost" },
		{ "In Morytania", "vampire_" },
		{ "In Rellekka", "viking_" },
		{ "In Keldagrim", "dwarf_city" },
		{ "In Pollnivneach", "feud_" },
		{ "In Nardah", "elid_" },
		{ "In Sophanem", "ics_little_priest" },
		{ "In the Kharidian Desert", "ugthanki" },
		{ "On Ape Atoll", "mm_" },
		{ "On Mos Le'Harmless", "fever_pirate" },
		{ "On Lunar Isle", "moonclan" },
		{ "In Miscellania", "misc_" },
		{ "In Zanaris", "fairy" },
	};

	/** Reads the content's map npcs and checks every area still holds the npcs it was drawn round. */
	static void content(String root) throws IOException {
		File maps = new File(root, "maps");
		File pack = new File(root, "pack/npc.pack");
		if (root.length() == 0 || !maps.isDirectory() || !pack.isFile()) {
			skip("the content is not beside this repository (DP_CONTENT), so the areas are not checked against its npcs");
			return;
		}
		Map<Integer, String> names = new HashMap<>();
		for (String line : lines(pack)) {
			int eq = line.indexOf('=');
			if (eq > 0) {
				names.put(Integer.parseInt(line.substring(0, eq).trim()), line.substring(eq + 1).trim());
			}
		}
		List<int[]> where = new ArrayList<>();
		List<String> who = new ArrayList<>();
		Pattern square = Pattern.compile("m(\\d+)_(\\d+)\\.jm2");
		Pattern npc = Pattern.compile("(\\d+) (\\d+) (\\d+): (\\d+)");
		for (File f : maps.listFiles()) {
			Matcher m = square.matcher(f.getName());
			if (!m.matches()) {
				continue;
			}
			int mx = Integer.parseInt(m.group(1));
			int mz = Integer.parseInt(m.group(2));
			boolean inNpcs = false;
			for (String line : lines(f)) {
				if (line.startsWith("====")) {
					inNpcs = line.startsWith("==== NPC");
					continue;
				}
				Matcher n = npc.matcher(line);
				if (inNpcs && n.lookingAt()) {
					where.add(new int[] { mx * 64 + Integer.parseInt(n.group(2)), mz * 64 + Integer.parseInt(n.group(3)) });
					String name = names.get(Integer.parseInt(n.group(4)));
					who.add(name == null ? "" : name);
				}
			}
		}
		check(where.size() > 1000, where.size() + " npc spawns read from the content's maps");
		for (String[] want : AREA_NPCS) {
			String area = null;
			for (String a : DiscordPlugin.AREAS) {
				if (a.endsWith("|" + want[0])) {
					area = a;
				}
			}
			if (area == null) {
				check(false, "\"" + want[0] + "\" is one of the areas");
				continue;
			}
			String[] box = area.substring(0, area.indexOf('|')).split(",");
			int hits = 0;
			for (int i = 0; i < where.size(); i++) {
				int[] t = where.get(i);
				if (t[0] >= Integer.parseInt(box[0]) && t[1] >= Integer.parseInt(box[1]) && t[0] <= Integer.parseInt(box[2])
					&& t[1] <= Integer.parseInt(box[3]) && who.get(i).startsWith(want[1])) {
					hits++;
				}
			}
			check(hits > 0, want[0] + ": the content spawns " + hits + " " + want[1] + "* npcs inside it");
		}
		// The Fight Caves have no npcs until a wave starts; the box is the content's template square.
		File constant = new File(root, "scripts/minigames/game_fightcave/configs/fightcave.constant");
		if (constant.isFile()) {
			boolean template = false;
			for (String line : lines(constant)) {
				if (line.replace(" ", "").startsWith("^fightcave_template=0_37_79_")) {
					template = true;
				}
			}
			check(template, "the Fight Caves box is the content's ^fightcave_template square, 37_79 (x 2368, z 5056)");
		}
	}

	static List<String> lines(File f) throws IOException {
		List<String> out = new ArrayList<>();
		try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
			String line;
			while ((line = r.readLine()) != null) {
				out.add(line);
			}
		}
		return out;
	}

	// ------------------------------------------------------------------ 4

	/** A clock the test moves by hand. */
	static final class Hand implements DiscordIpc.Clock {
		long now = 1000000L;

		@Override
		public long now() {
			return this.now;
		}
	}

	/**
	 * A Discord in memory: answers a handshake with READY and every command with an echo, and
	 * keeps every frame it was sent. It can be absent, refuse commands, ping first, or go away.
	 */
	static final class FakeDiscord implements DiscordIpc.Opener {
		final int index;
		volatile boolean up = true;
		volatile boolean refuse;
		volatile boolean pingFirst;
		volatile String readyEvt = "READY";
		int opens;
		final List<String> frames = new ArrayList<>();
		final List<String> pongs = new ArrayList<>();
		private PipedOutputStream toClient;
		private Thread server;

		FakeDiscord(int index) {
			this.index = index;
		}

		@Override
		public DiscordIpc.Connection open(int at) throws IOException {
			this.opens++;
			if (!this.up || at != this.index) {
				throw new IOException("no pipe " + at);
			}
			final PipedInputStream clientIn = new PipedInputStream(1 << 16);
			final PipedOutputStream serverOut = new PipedOutputStream(clientIn);
			final PipedInputStream serverIn = new PipedInputStream(1 << 16);
			final PipedOutputStream clientOut = new PipedOutputStream(serverIn);
			this.toClient = serverOut;
			this.server = new Thread(new Runnable() {
				@Override
				public void run() {
					FakeDiscord.this.serve(serverIn, serverOut);
				}
			});
			this.server.setDaemon(true);
			this.server.start();
			return new DiscordIpc.Connection() {
				@Override
				public InputStream in() {
					return clientIn;
				}

				@Override
				public OutputStream out() {
					return clientOut;
				}

				@Override
				public void close() {
					try {
						clientOut.close();
						clientIn.close();
					} catch (IOException ignored) {
						// Gone.
					}
				}
			};
		}

		void serve(InputStream in, OutputStream out) {
			try {
				while (true) {
					DiscordIpc.Frame f = DiscordIpc.read(in);
					if (f.op == DiscordIpc.OP_PONG) {
						synchronized (this) {
							this.pongs.add(f.payload);
						}
						continue;
					}
					synchronized (this) {
						this.frames.add(f.op + " " + f.payload);
					}
					if (f.op == DiscordIpc.OP_HANDSHAKE) {
						DiscordIpc.write(out, DiscordIpc.OP_FRAME, "{\"cmd\":\"DISPATCH\",\"evt\":\"" + this.readyEvt + "\",\"data\":{\"v\":1}}");
						continue;
					}
					if (this.pingFirst) {
						DiscordIpc.write(out, DiscordIpc.OP_PING, "{\"ping\":1}");
					}
					if (this.refuse) {
						DiscordIpc.write(out, DiscordIpc.OP_FRAME, "{\"cmd\":\"SET_ACTIVITY\",\"evt\":\"ERROR\",\"data\":{\"code\":4000,\"message\":\"no\"}}");
					} else {
						DiscordIpc.write(out, DiscordIpc.OP_FRAME, "{\"cmd\":\"SET_ACTIVITY\",\"evt\":null,\"data\":{}}");
					}
				}
			} catch (IOException e) {
				// The client closed, or the test took Discord away.
			}
		}

		/** Discord quits: the pipe it was holding closes under the client. */
		void quit() throws IOException {
			this.up = false;
			if (this.toClient != null) {
				this.toClient.close();
			}
		}

		synchronized List<String> sent() {
			return new ArrayList<>(this.frames);
		}

		synchronized String last() {
			return this.frames.isEmpty() ? "" : this.frames.get(this.frames.size() - 1);
		}
	}

	static void discord() throws Exception {
		Hand clock = new Hand();
		FakeDiscord fake = new FakeDiscord(1);
		fake.up = false;
		DiscordIpc ipc = new DiscordIpc("123", fake, clock);
		ipc.show("{\"details\":\"A\"}");
		ipc.step();
		check(!ipc.ready && fake.opens == 10, "with no Discord, every pipe 0 to 9 is tried once (" + fake.opens + ") and nothing breaks");
		clock.now += 5000L;
		ipc.step();
		check(fake.opens == 10, "and not again five seconds later - no hammering a Discord that is not there");
		fake.up = true;
		clock.now += DiscordIpc.RETRY_MS;
		ipc.step();
		check(ipc.ready, "Discord started: found on pipe 1 at the next try, " + DiscordIpc.RETRY_MS / 1000 + " seconds on");
		List<String> sent = fake.sent();
		check(sent.size() == 2 && sent.get(0).equals("0 {\"v\":1,\"client_id\":\"123\"}"),
			"a handshake naming the application first: " + (sent.isEmpty() ? "" : sent.get(0)));
		check(sent.size() == 2 && sent.get(1).startsWith("1 {\"cmd\":\"SET_ACTIVITY\"") && sent.get(1).contains("\"activity\":{\"details\":\"A\"}"),
			"then the activity, straight away: " + fake.last());
		check(ipc.answered == 1 && ipc.lastError == null, "Discord's answer was read");

		ipc.step();
		clock.now += DiscordIpc.RESEND_MS - 1000L;
		ipc.step();
		check(fake.sent().size() == 2, "the same activity is not sent again for a minute");
		clock.now += 1000L;
		ipc.step();
		check(fake.sent().size() == 3 && fake.last().contains("\"A\""),
			"then once more, a minute on: writing is the only way to notice a Discord that has gone");

		ipc.show("{\"details\":\"B\"}");
		clock.now += DiscordIpc.MIN_GAP_MS;
		ipc.step();
		check(fake.sent().size() == 4 && fake.last().contains("\"B\""), "a change goes out as soon as the gap since the last send allows");
		ipc.show("{\"details\":\"C\"}");
		clock.now += 1000L;
		ipc.step();
		ipc.show("{\"details\":\"C2\"}");
		clock.now += 1000L;
		ipc.step();
		check(fake.sent().size() == 4, "changes a second apart wait: five in twenty seconds is Discord's limit");
		clock.now += DiscordIpc.MIN_GAP_MS;
		ipc.step();
		check(fake.sent().size() == 5 && fake.last().contains("\"C2\""),
			"then only the latest goes out, " + DiscordIpc.MIN_GAP_MS / 1000 + " seconds after the one before it - the one walked past is dropped");

		fake.pingFirst = true;
		ipc.show("{\"details\":\"D\"}");
		clock.now += DiscordIpc.MIN_GAP_MS;
		ipc.step();
		Thread.sleep(100L);
		check(fake.last().contains("\"D\"") && ipc.ready, "a ping before the answer does not lose the answer");
		check(fake.pongs.size() == 1 && fake.pongs.get(0).equals("{\"ping\":1}"), "and is answered with a pong carrying it back");
		fake.pingFirst = false;

		fake.refuse = true;
		ipc.show("{\"details\":\"E\"}");
		clock.now += DiscordIpc.MIN_GAP_MS;
		ipc.step();
		check(ipc.lastError != null && ipc.lastError.startsWith("refused") && ipc.ready,
			"a refused status is noted, and the pipe kept: Discord is fine, the status was not");
		int beforeRetry = fake.sent().size();
		clock.now += DiscordIpc.MIN_GAP_MS;
		ipc.step();
		check(fake.sent().size() == beforeRetry, "and the same refused status is not sent again and again");
		fake.refuse = false;

		ipc.show(null);
		clock.now += DiscordIpc.MIN_GAP_MS;
		ipc.step();
		check(fake.last().contains("\"activity\":null"), "nothing to show clears the status: " + fake.last());

		ipc.show("{\"details\":\"F\"}");
		clock.now += DiscordIpc.MIN_GAP_MS;
		ipc.step();
		check(fake.last().contains("\"F\""), "F shown");
		fake.quit();
		clock.now += DiscordIpc.RESEND_MS;
		ipc.step();
		check(!ipc.ready, "Discord quitting is noticed at the minute's resend, with nothing changed in game (" + ipc.lastError + ")");
		fake.up = true;
		int opens = fake.opens;
		clock.now += 1000L;
		ipc.step();
		check(fake.opens == opens, "and it is not looked for again at once");
		clock.now += DiscordIpc.RETRY_MS;
		ipc.step();
		int before = fake.sent().size();
		ipc.step();
		check(ipc.ready && fake.sent().size() == before && fake.last().contains("\"F\"") && fake.sent().get(before - 2).startsWith("0 "),
			"a Discord started again is found and shown the same status straight away, not a minute later: " + fake.last());

		FakeDiscord fresh = new FakeDiscord(0);
		DiscordIpc quiet = new DiscordIpc("123", fresh, new Hand());
		quiet.step();
		check(quiet.ready && fresh.sent().size() == 1, "a Discord found before the game has said anything gets the handshake and nothing else: " + fresh.sent());

		FakeDiscord notReady = new FakeDiscord(0);
		notReady.readyEvt = "ERROR";
		DiscordIpc wrongApp = new DiscordIpc("123", notReady, new Hand());
		wrongApp.step();
		check(!wrongApp.ready && wrongApp.lastError != null && wrongApp.lastError.startsWith("handshake"),
			"a handshake Discord does not answer with READY is not a connection: " + wrongApp.lastError);

		// The thread: started, shows, and clears the status when stopped.
		FakeDiscord live = new FakeDiscord(0);
		DiscordIpc threaded = new DiscordIpc("123", live, DiscordIpc.SYSTEM);
		threaded.show("{\"details\":\"G\"}");
		threaded.start();
		long until = System.currentTimeMillis() + 5000L;
		while (threaded.answered < 1 && System.currentTimeMillis() < until) {
			Thread.sleep(20L);
		}
		check(threaded.answered == 1 && live.last().contains("\"G\""), "on its own thread, the status goes out");
		long stopAt = System.currentTimeMillis();
		threaded.stop();
		long took = System.currentTimeMillis() - stopAt;
		Thread.sleep(100L);
		check(live.last().contains("\"activity\":null"), "switching the plugin off clears the status: " + live.last());
		check(took < 1500L, "and does not keep the game waiting (" + took + "ms)");
	}

	// ------------------------------------------------------------------ 5

	static void plugin() throws Exception {
		PluginDescriptor d = DiscordPlugin.class.getAnnotation(PluginDescriptor.class);
		check(d != null && d.enabledByDefault(), "on by default, as RuneLite's is: without Discord running it does nothing");
		check(d != null && d.apiLevel() <= PluginApi.LEVEL, "its API level " + (d == null ? -1 : d.apiLevel()) + " is one this client has (" + PluginApi.LEVEL + ")");
		java.lang.reflect.Field f = jagex2.client.plugin.PluginManager.class.getDeclaredField("BUILT_IN");
		f.setAccessible(true);
		check(Arrays.asList((String[]) f.get(null)).contains(DiscordPlugin.class.getName()), "it is one of the built-in plugins");
		check(DiscordPlugin.APPLICATION_ID.matches("[0-9]{17,20}"), "the application id is a Discord snowflake");
		DiscordPlugin p = new DiscordPlugin();
		p.onStatChanged(new jagex2.client.plugin.event.StatChanged(8, 1, 0, 0));
		check(p.lastSkill == -1, "login's sync of every skill (gained 0) is not training");
		p.onStatChanged(new jagex2.client.plugin.event.StatChanged(8, 1, 25, 25));
		check(p.lastSkill == 8, "25 woodcutting experience is");
		check(!p.showName, "the character's name is off unless the player turns it on");
		check(p.showActivity && p.showLocation && p.showLevels && p.showElapsed && p.showButton, "the rest are on");
	}

	// ------------------------------------------------------------------ against a real pipe

	/** "pipe PATH" or "socket PATH": the operating system's own pipe, with a stand-in Discord on it. */
	static void realPipe(final String kind, final String path) throws Exception {
		System.out.println("a real " + kind + ": " + path);
		DiscordIpc.Opener opener = new DiscordIpc.Opener() {
			@Override
			public DiscordIpc.Connection open(int index) throws IOException {
				if (index != 0) {
					throw new IOException("only one");
				}
				return kind.equals("pipe") ? DiscordIpc.pipe(path) : DiscordIpc.socket(path);
			}
		};
		DiscordIpc ipc = new DiscordIpc(DiscordPlugin.APPLICATION_ID, opener, DiscordIpc.SYSTEM);
		ipc.show(DiscordPlugin.json("Training Woodcutting", "In Varrock", 1234L, "https://x.test/i.png", "Combat level 3", "https://x.test"));
		ipc.start();
		long until = System.currentTimeMillis() + 10000L;
		while (ipc.answered < 1 && System.currentTimeMillis() < until) {
			Thread.sleep(20L);
		}
		check(ipc.answered == 1 && ipc.lastError == null, "connected, handshook and set the activity (" + ipc.lastError + ")");
		ipc.stop();
		check(ipc.answered == 2, "and cleared it on the way out");
	}
}
