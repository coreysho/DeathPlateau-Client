/*
 * Cloud sync of the settings profiles, driven by tools/clienttests/run_settingssynctest.py.
 *
 * TWO COMPUTERS IN ONE PROCESS. Each is a home folder and a cache folder of its own; switching
 * user.home and lostcity.cachedir and forgetting what was read is switching computers. Each has
 * its own settings files, its own saved logins, its own Display, and the launcher's sign-in file.
 *
 * TWO SITES. By default a fake one on a loopback port, which keeps the newest of each setting the
 * way the website does and can be made to refuse; with --live <url> the real website, run against
 * a database with the engine's tables in it (the runner's docstring says how), so the two folders
 * converge through the real merge and the real storage.
 *
 * WHAT HAS TO HOLD, none of it visible from one computer:
 *
 *   * a new computer gets the player's settings, not its own fresh defaults, though the defaults'
 *     files are newer - and a profile it already had is kept apart, not poured into another
 *   * a setting changed on either is the newest on both, one setting at a time, so two computers
 *     changing different settings both keep their change
 *   * a setting changed while a sync was in the air is kept, and sent next time
 *   * saved logins and Display never leave the computer
 *   * a plugin's file is not swapped under it while that account is logged in
 *   * a server that is down, refusing or full changes no setting on the computer
 *   * undo puts the last version back everywhere
 */
package jagex2.client;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import jagex2.client.plugin.hub.Json;

public class SettingsSyncTest {

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	/** Two launchers signed in as the same Discord account, and one signed in as somebody else. */
	static String DESKTOP = "aaaabbbbccccddddeeee";
	static String LAPTOP = "ffffgggghhhhiiiijjjj";
	static String STRANGER = "kkkkllllmmmmnnnnoooo";
	static final String NOBODY = "zzzzyyyyxxxxwwwwvvvv";

	static File base;
	static String siteUrl;
	static boolean live;

	// ------------------------------------------------------------------------------- the fake site

	/** The website's rules, small: newest wins per unit on the server's clock, 512 KB, five back. */
	static final class FakeSite implements HttpHandler {

		final Map<String, String> accounts = new LinkedHashMap<String, String>();
		final Map<String, Map<String, Object[]>> docs = new LinkedHashMap<String, Map<String, Object[]>>();
		final Map<String, List<Map<String, Object[]>>> history = new LinkedHashMap<String, List<Map<String, Object[]>>>();
		final Map<String, Integer> revs = new LinkedHashMap<String, Integer>();
		final List<String> bodies = new ArrayList<String>();
		volatile int requests;
		volatile int force;

		public void handle(HttpExchange x) {
			try {
				this.requests++;
				byte[] in = readAll(x.getRequestBody());
				String body = new String(in, "UTF-8");
				this.bodies.add(body);
				String auth = x.getRequestHeaders().getFirst("Authorization");
				String token = auth != null && auth.startsWith("Bearer ") ? auth.substring(7) : "";
				String who = this.accounts.get(token);
				if (this.force != 0) {
					send(x, this.force, "{\"error\":\"forced\"}");
					return;
				}
				if (who == null) {
					send(x, 401, "{\"error\":\"signedout\"}");
					return;
				}
				Map<String, Object[]> doc = this.docs.get(who);
				if (doc == null) {
					doc = new TreeMap<String, Object[]>();
				}
				long now = System.currentTimeMillis();
				String path = x.getRequestURI().getPath();
				if (path.endsWith("/restore")) {
					List<Map<String, Object[]>> h = this.history.get(who);
					if (h == null || h.isEmpty()) {
						send(x, 404, "{\"error\":\"nohistory\"}");
						return;
					}
					Map<String, Object[]> back = new TreeMap<String, Object[]>();
					for (Map.Entry<String, Object[]> e : h.get(h.size() - 1).entrySet()) {
						back.put(e.getKey(), new Object[] { e.getValue()[0], now });
					}
					for (String name : doc.keySet()) {
						if (!back.containsKey(name)) {
							back.put(name, new Object[] { null, now });
						}
					}
					this.store(who, doc, back);
					send(x, 200, reply(who, back));
					return;
				}
				if ("POST".equals(x.getRequestMethod())) {
					Map<?, ?> req = (Map<?, ?>) Json.parse(body);
					Object clockValue = req.get("clock");
					long offset = clockValue instanceof Double ? now - Math.round((Double) clockValue) : 0L;
					Map<String, Object[]> next = new TreeMap<String, Object[]>(doc);
					int accepted = 0;
					Map<?, ?> changes = (Map<?, ?>) req.get("changes");
					for (Map.Entry<?, ?> e : changes.entrySet()) {
						Map<?, ?> c = (Map<?, ?>) e.getValue();
						String v = (String) c.get("v");
						long t = Math.min(now, Math.round((Double) c.get("at")) + offset);
						Object[] had = next.get(e.getKey());
						// Deleting what is not there, or is already deleted, changes nothing.
						if (v == null && (had == null || had[0] == null)) {
							continue;
						}
						if (had == null || t > (Long) had[1] || t == (Long) had[1] && v != null
							&& (had[0] == null || v.compareTo((String) had[0]) > 0)) {
							next.put((String) e.getKey(), new Object[] { v, t });
							accepted++;
						}
					}
					String text = reply(who, next);
					if (text.getBytes("UTF-8").length > 512 * 1024) {
						send(x, 413, "{\"error\":\"toolarge\"}");
						return;
					}
					if (accepted > 0) {
						this.store(who, doc, next);
					}
					send(x, 200, reply(who, accepted > 0 ? next : doc));
					return;
				}
				send(x, 200, reply(who, doc));
			} catch (Throwable error) {
				error.printStackTrace();
				try {
					send(x, 500, "{}");
				} catch (Exception ignored) {
				}
			}
		}

		void store(String who, Map<String, Object[]> old, Map<String, Object[]> next) {
			List<Map<String, Object[]>> h = this.history.get(who);
			if (h == null) {
				h = new ArrayList<Map<String, Object[]>>();
				this.history.put(who, h);
			}
			if (this.docs.containsKey(who)) {
				h.add(old);
			}
			this.docs.put(who, next);
			Integer rev = this.revs.get(who);
			this.revs.put(who, rev == null ? 1 : rev + 1);
		}

		String reply(String who, Map<String, Object[]> doc) {
			StringBuilder s = new StringBuilder();
			Integer rev = this.revs.get(who);
			s.append("{\"rev\":").append(rev == null ? 0 : rev).append(",\"doc\":{");
			boolean first = true;
			for (Map.Entry<String, Object[]> e : doc.entrySet()) {
				if (!first) {
					s.append(',');
				}
				first = false;
				SettingsSync.quote(s, e.getKey());
				s.append(":{\"v\":");
				if (e.getValue()[0] == null) {
					s.append("null");
				} else {
					SettingsSync.quote(s, (String) e.getValue()[0]);
				}
				s.append(",\"t\":").append(e.getValue()[1]).append('}');
			}
			return s.append("}}").toString();
		}

		static void send(HttpExchange x, int status, String body) throws java.io.IOException {
			byte[] bytes = body.getBytes("UTF-8");
			x.getResponseHeaders().set("Content-Type", "application/json");
			x.sendResponseHeaders(status, bytes.length);
			OutputStream out = x.getResponseBody();
			out.write(bytes);
			out.close();
		}
	}

	static FakeSite fake;

	// ------------------------------------------------------------------------------- the computers

	/** What the client's game thread would be: logged in or not, and what it was asked to do. */
	static final class TestHost implements SettingsSync.Host {

		boolean loggedIn;
		int reloads;
		int saves;
		Runnable onSecondSave;
		final Set<String> restarted = new HashSet<String>();

		public void onGameThread(Runnable task) {
			task.run();
		}

		public boolean loggedIn() {
			return this.loggedIn;
		}

		public void saveStores() {
			this.saves++;
			if (this.saves == 2 && this.onSecondSave != null) {
				Runnable r = this.onSecondSave;
				this.onSecondSave = null;
				r.run();
			}
		}

		public void reloadStores() {
			this.reloads++;
		}

		public void restartAround(Set<String> folders, Runnable write) {
			this.restarted.addAll(folders);
			write.run();
		}

		/** No hub: a client whose plugin system did not start. Section 14 has real ones. */
		public Set<String> hubInstalled() {
			return null;
		}

		public Set<String> hubApply(Set<String> install, Set<String> remove) {
			return null;
		}
	}

	static TestHost host = new TestHost();

	static File home(String computer) {
		return new File(new File(base, computer), "home");
	}

	static File cache(String computer) {
		return new File(new File(base, computer), "cache");
	}

	static File dp(String computer) {
		return new File(home(computer), ".deathplateau");
	}

	/** Become this computer: its folders, its launcher sign-in (none for null). */
	static void be(String computer, String token) throws Exception {
		dp(computer).mkdirs();
		cache(computer).mkdirs();
		System.setProperty("user.home", home(computer).getAbsolutePath());
		System.setProperty("lostcity.cachedir", cache(computer).getAbsolutePath());
		File launcher = new File(dp(computer), "launcher.properties");
		if (token == null) {
			launcher.delete();
		} else {
			write(launcher, "discord.token=" + token + "\ndiscord.accounts=lord_fooby\n");
		}
		LauncherAccounts.reload();
		SettingsProfiles.forget();
		SettingsSync.resetSession();
		host = new TestHost();
	}

	static int sync() {
		return SettingsSync.sync(host, SettingsSync.Mode.NORMAL, 8000);
	}

	static File dataFile(String computer, String folder, String name) {
		return new File(new File(new File(dp(computer), "plugin-data"), folder), name);
	}

	static String key(File file, String key) {
		String text = file.isFile() ? SettingsSync.read(file) : null;
		return text == null ? null : SettingsSync.parseKeyed(text).get(key);
	}

	// ------------------------------------------------------------------------------- the run

	public static void main(String[] args) throws Exception {
		base = new File(args[0]);
		for (int i = 1; i < args.length; i++) {
			if ("--live".equals(args[i])) {
				live = true;
				siteUrl = args[++i].replaceAll("/+$", "");
			}
		}
		HttpServer server = null;
		if (!live) {
			fake = new FakeSite();
			fake.accounts.put(DESKTOP, "1001");
			fake.accounts.put(LAPTOP, "1001");
			fake.accounts.put(STRANGER, "2002");
			server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 8);
			server.createContext("/launcher/settings", fake);
			server.start();
			siteUrl = "http://127.0.0.1:" + server.getAddress().getPort();
		}
		System.setProperty("lostcity.syncsite", siteUrl);
		System.out.println("site: " + (live ? siteUrl + " (the real website)" : "a fake one on " + siteUrl));
		try {
			run();
		} finally {
			if (server != null) {
				server.stop(0);
			}
		}
		System.out.println();
		System.out.println(fails == 0 ? "settings sync works" : fails + " CHECK(S) FAILED");
		System.exit(fails == 0 ? 0 : 1);
	}

	static void run() throws Exception {
		long now = System.currentTimeMillis();

		System.out.println("1. without a launcher sign-in nothing happens");
		be("desktop", null);
		write(new File(cache("desktop"), "plugins.dat"), "xptracker.enabled=1\n");
		int asked = fake == null ? 0 : fake.requests;
		check(sync() == SettingsSync.NO_SIGNIN, "no sign-in: the sync says so");
		check(fake == null || fake.requests == asked, "...and asks the site nothing");
		check(!new File(SettingsProfiles.root(), "sync-state.properties").exists(), "...and writes nothing");

		System.out.println();
		System.out.println("2. the desktop's first sync puts everything up");
		be("desktop", DESKTOP);
		write(new File(cache("desktop"), "plugins.dat"), "xptracker.enabled=1\nxptracker.colour=ff0000\ngroundmarkers.enabled=0\n");
		write(new File(cache("desktop"), "qol_swaps.dat"), "version=1\r\nnpc|Banker|Bank\r\n");
		write(new File(cache("desktop"), "qol_settings.dat"), "version=3\nshiftdrop=1\n");
		write(new File(dp("desktop"), "display.properties"), "mode=2\nwidth=1920\n# SCREEN-OF-THE-DESKTOP\n");
		write(new File(dp("desktop"), "profiles.properties"), "lord_fooby.token=SAVED-LOGIN-SECRET\n");
		write(dataFile("desktop", "bank-tags", "banktags-lord_fooby"), "tag\trunes\t554,555\n");
		write(dataFile("desktop", "notes", "notes.txt"), "Buy feathers\nété");
		write(dataFile("desktop", "loot-tracker", "loot-lord_fooby"), "LOOT-IS-A-RECORD\n");
		String pvm = SettingsProfiles.create("PvM", SettingsProfiles.DEFAULT_ID);
		SettingsProfiles.link("Lord Fooby", pvm);
		write(new File(new File(SettingsProfiles.root(), pvm), "plugins.dat"), "xptracker.enabled=0\nboss.enabled=1\n");
		long desktopAt = now - 60000L;
		ageAll("desktop", desktopAt);
		check(sync() == SettingsSync.SYNCED, "the first sync works");
		SettingsSync.Reply stored = get(DESKTOP);
		check(stored.doc.containsKey("default/plugins.dat#xptracker.colour") && "ff0000".equals(stored.doc.get("default/plugins.dat#xptracker.colour").v),
			"a plugin setting is up, one line one setting");
		check(stored.doc.containsKey("index#name." + pvm) && stored.doc.containsKey("index#link.lord_fooby"),
			"the profile and its link to the account are up");
		check(stored.doc.containsKey(pvm + "/plugins.dat#boss.enabled"), "the profile's own settings are up");
		check(stored.doc.containsKey("data/bank-tags/banktags-lord_fooby") && stored.doc.containsKey("data/notes/notes.txt"),
			"bank tags and notes are up");
		String all = everything(stored);
		check(!all.contains("SAVED-LOGIN-SECRET"), "SAVED LOGINS NEVER LEAVE THE COMPUTER");
		check(!all.contains("SCREEN-OF-THE-DESKTOP") && !all.contains("display.properties"), "nor does Display");
		check(!all.contains("LOOT-IS-A-RECORD"), "nor a tracker's record");
		check(!all.contains("index#last"), "nor which profile is in use here");
		if (fake != null) {
			check(!String.valueOf(fake.bodies).contains("SAVED-LOGIN-SECRET"), "...not in any request either");
			check(!String.valueOf(fake.bodies).contains(DESKTOP), "and the token is never in a request body");
		}
		// THE SAME SWAPS WITH THE OTHER LINE ENDINGS ARE NOT A CHANGE. The desktop wrote them with
		// \r\n; a client on another computer writes \n. Were the endings part of what is compared,
		// each computer would read the other's copy as its own new change and send it back, every
		// sync, for ever.
		File swapsFile = new File(cache("desktop"), "qol_swaps.dat");
		long swapsAt = swapsFile.lastModified();
		write(swapsFile, "version=1\nnpc|Banker|Bank\n");
		check(!SettingsSync.changes(SettingsSync.snapshot(), SettingsSync.readHashes(), now, false).containsKey("default/qol_swaps.dat"),
			"Menu Swapper's swaps written again with \\n line endings, not \\r\\n: not a change to send");
		write(swapsFile, "version=1\r\nnpc|Banker|Bank\r\n");
		swapsFile.setLastModified(swapsAt);

		System.out.println();
		System.out.println("3. a new laptop gets the player's settings, not its own fresh defaults");
		be("laptop", LAPTOP);
		// A fresh install writes its defaults on its first start: NEWER files than the desktop's.
		write(new File(cache("laptop"), "plugins.dat"), "xptracker.enabled=0\nxptracker.colour=ffffff\nlaptoponly.enabled=1\n");
		write(new File(dp("laptop"), "display.properties"), "mode=0\nwidth=765\n");
		write(new File(dp("laptop"), "profiles.properties"), "someone.token=LAPTOP-LOGIN\n");
		// ...and a profile of its own that happens to have the same folder id as the desktop's PvM.
		new File(SettingsProfiles.root(), pvm).mkdirs();
		write(new File(SettingsProfiles.root(), "index.properties"), "order=" + pvm + "\nname." + pvm + "=Skilling\nlast=default\n");
		write(new File(new File(SettingsProfiles.root(), pvm), "plugins.dat"), "woodcutting.enabled=1\n");
		SettingsProfiles.forget();
		check(sync() == SettingsSync.SYNCED, "the laptop's first sync works");
		File laptopPlugins = new File(cache("laptop"), "plugins.dat");
		check("1".equals(key(laptopPlugins, "xptracker.enabled")) && "ff0000".equals(key(laptopPlugins, "xptracker.colour")),
			"THE DESKTOP'S SETTINGS WIN, though the laptop's defaults were newer: " + key(laptopPlugins, "xptracker.colour"));
		check("1".equals(key(laptopPlugins, "laptoponly.enabled")), "a setting only the laptop had is kept");
		check("npc|Banker|Bank".equals(lines(new File(cache("laptop"), "qol_swaps.dat"))[1]), "Menu Swapper's swaps came down");
		check(SettingsSync.read(dataFile("laptop", "bank-tags", "banktags-lord_fooby")) != null, "bank tags came down");
		check("Buy feathers\nété".equals(new String(SettingsSync.read(dataFile("laptop", "notes", "notes.txt")).getBytes("ISO-8859-1"), "UTF-8")),
			"notes came down, accents and all, byte for byte");
		check(host.restarted.contains("notes") && host.restarted.contains("bank-tags"), "...with those plugins stopped round the write");
		check(pvm.equals(SettingsProfiles.profileFor("lord_fooby")) && "PvM".equals(nameOf(pvm)), "the PvM profile and its link came down");
		check("1".equals(key(new File(new File(SettingsProfiles.root(), pvm), "plugins.dat"), "boss.enabled")), "...with its settings");
		String skilling = idOf("Skilling");
		check(skilling != null && !skilling.equals(pvm), "the laptop's own Skilling profile is KEPT APART, under a new id: " + skilling);
		check(skilling != null && "1".equals(key(new File(new File(SettingsProfiles.root(), skilling), "plugins.dat"), "woodcutting.enabled"))
			&& key(new File(new File(SettingsProfiles.root(), skilling), "plugins.dat"), "boss.enabled") == null,
			"...with its own settings and none of PvM's");
		check(SettingsSync.read(new File(dp("laptop"), "display.properties")).contains("width=765"), "the laptop's Display is its own");
		check(SettingsSync.read(new File(dp("laptop"), "profiles.properties")).contains("LAPTOP-LOGIN"), "and so are its saved logins");
		check(host.reloads > 0, "the client was told to read its settings again");

		System.out.println();
		System.out.println("4. a change on either is the newest on both, one setting at a time");
		be("desktop", DESKTOP);
		check(sync() == SettingsSync.SYNCED, "the desktop picks up what the laptop added");
		check(skilling != null && "Skilling".equals(nameOf(skilling)), "...the laptop's Skilling profile is on the desktop now");
		File desktopPlugins = new File(cache("desktop"), "plugins.dat");
		edit(desktopPlugins, "xptracker.colour", "00ff00", now - 20000L);
		check(sync() == SettingsSync.SYNCED, "the desktop changes the xp colour");
		be("laptop", LAPTOP);
		edit(laptopPlugins, "groundmarkers.enabled", "1", now - 15000L);
		check(sync() == SettingsSync.SYNCED, "the laptop, meanwhile, turned ground markers on");
		check("00ff00".equals(key(laptopPlugins, "xptracker.colour")), "the laptop has the desktop's colour");
		check("1".equals(key(laptopPlugins, "groundmarkers.enabled")), "and its own change survived it");
		be("desktop", DESKTOP);
		check(sync() == SettingsSync.SYNCED && "1".equals(key(desktopPlugins, "groundmarkers.enabled")) && "00ff00".equals(key(desktopPlugins, "xptracker.colour")),
			"the desktop ends with both changes: THE TWO FOLDERS AGREE");
		// The same setting on both: the newer one wins on both, whichever syncs first.
		edit(desktopPlugins, "xptracker.colour", "0000ff", now - 5000L);
		sync();
		be("laptop", LAPTOP);
		edit(laptopPlugins, "xptracker.colour", "123456", now - 10000L);
		sync();
		check("0000ff".equals(key(laptopPlugins, "xptracker.colour")), "the same setting changed on both: the NEWER change wins, though it synced first");
		check(same(SettingsSync.snapshot(), snapshotOf("desktop")), "every synced setting is the same on both computers");

		System.out.println();
		System.out.println("5. a change made while a sync is in the air is kept");
		be("desktop", DESKTOP);
		edit(desktopPlugins, "xptracker.colour", "aaaaaa", now - 1000L);
		sync();
		be("laptop", LAPTOP);
		host.onSecondSave = new Runnable() {

			public void run() {
				edit(new File(cache("laptop"), "plugins.dat"), "xptracker.colour", "bbbbbb", System.currentTimeMillis());
			}
		};
		sync();
		check("bbbbbb".equals(key(laptopPlugins, "xptracker.colour")), "the player's change from a moment ago is not overwritten by the sync");
		sync();
		be("desktop", DESKTOP);
		sync();
		check("bbbbbb".equals(key(desktopPlugins, "xptracker.colour")), "...and it went up with the next sync");

		System.out.println();
		System.out.println("6. a plugin's file waits for the login screen");
		edit(dataFile("desktop", "bank-tags", "banktags-lord_fooby"), null, "tag\trunes\t554,555,556\n", System.currentTimeMillis());
		sync();
		be("laptop", LAPTOP);
		host.loggedIn = true;
		sync();
		check(!SettingsSync.read(dataFile("laptop", "bank-tags", "banktags-lord_fooby")).contains("556"),
			"logged in, the bank tags file is NOT swapped under the plugin that has it open");
		check("bbbbbb".equals(key(laptopPlugins, "xptracker.colour")), "(settings still come down while logged in)");
		host.loggedIn = false;
		sync();
		check(SettingsSync.read(dataFile("laptop", "bank-tags", "banktags-lord_fooby")).contains("556"), "on the login screen it comes down");

		System.out.println();
		System.out.println("7. deleting a profile deletes it everywhere");
		be("desktop", DESKTOP);
		check(skilling != null && SettingsProfiles.delete(skilling), "the desktop deletes Skilling");
		sync();
		be("laptop", LAPTOP);
		sync();
		check(idOf("Skilling") == null, "it is gone from the laptop's list too");
		check(skilling != null && !new File(SettingsProfiles.root(), skilling).exists() && graveyardHolds(skilling),
			"...and its folder went to deleted/, not erased");
		check(idOf("PvM") != null, "the other profile is untouched");

		System.out.println();
		System.out.println("8. the way out sends, and writes nothing");
		// The desktop changes something the laptop has not heard of yet...
		be("desktop", DESKTOP);
		edit(desktopPlugins, "groundmarkers.enabled", "0", System.currentTimeMillis() - 2000L);
		sync();
		be("laptop", LAPTOP);
		// ...and the laptop, closing, has a change of its own.
		edit(laptopPlugins, "xptracker.colour", "cccccc", System.currentTimeMillis());
		// ...and has cleared Menu Swapper's swaps, a deletion for the way out to send.
		check(new File(cache("laptop"), "qol_swaps.dat").delete(), "the laptop clears its swaps before closing");
		String before = SettingsSync.read(laptopPlugins);
		check(SettingsSync.sync(SettingsSync.direct(), SettingsSync.Mode.EXIT, 3000) == SettingsSync.SYNCED, "the sync on exit works");
		check("cccccc".equals(get(LAPTOP).doc.get("default/plugins.dat#xptracker.colour").v), "the change made just before closing is up");
		SettingsSync.Unit swaps = get(LAPTOP).doc.get("default/qol_swaps.dat");
		check(swaps != null && swaps.v == null, "and so is clearing the swaps");
		check(before.equals(SettingsSync.read(laptopPlugins)), "and the closing computer's files were not rewritten with the desktop's change");
		// The next start has nothing new to send: in particular not the profile the desktop deleted
		// in section 7, which the way out already sent. Sent every time, each one would be a new
		// version and push the real ones out of the five kept for undo.
		long revBefore = get(LAPTOP).rev;
		int bodiesBefore = fake == null ? 0 : fake.bodies.size();
		sync();
		check("0".equals(key(laptopPlugins, "groundmarkers.enabled")), "the desktop's change arrives at the laptop's next start instead");
		check(get(LAPTOP).rev == revBefore, "a sync with nothing new is not a new version");
		check(fake == null || fake.bodies.get(bodiesBefore).length() == 0, "...and sends no changes at all, not even old deletions");

		System.out.println();
		System.out.println("9. undo");
		be("desktop", DESKTOP);
		sync();
		check("cccccc".equals(key(desktopPlugins, "xptracker.colour")), "the desktop has cccccc");
		check(SettingsSync.sync(host, SettingsSync.Mode.UNDO, 8000) == SettingsSync.SYNCED, "undo last sync");
		check("bbbbbb".equals(key(desktopPlugins, "xptracker.colour")), "the colour before the last sync is back: " + key(desktopPlugins, "xptracker.colour"));
		be("laptop", LAPTOP);
		sync();
		check("bbbbbb".equals(key(laptopPlugins, "xptracker.colour")), "and on the laptop when it next syncs");

		System.out.println();
		System.out.println("10. when the site cannot help, nothing on the computer changes");
		String snap = SettingsSync.read(laptopPlugins);
		edit(laptopPlugins, "xptracker.colour", "dddddd", System.currentTimeMillis());
		snap = SettingsSync.read(laptopPlugins);
		System.setProperty("lostcity.syncsite", "http://127.0.0.1:1");
		check(sync() == SettingsSync.OFFLINE, "a site that is not there: OFFLINE, and no exception");
		check(SettingsSync.describe(System.currentTimeMillis()).startsWith("Could not reach the server"), "...in words: " + SettingsSync.describe(System.currentTimeMillis()));
		check(snap.equals(SettingsSync.read(laptopPlugins)), "...and the settings are as they were");
		System.setProperty("lostcity.syncsite", siteUrl);
		if (fake != null) {
			fake.force = 503;
			check(sync() == SettingsSync.OFFLINE && snap.equals(SettingsSync.read(laptopPlugins)), "a 503 is the same");
			fake.force = 0;
		}
		be("laptop", NOBODY);
		check(sync() == SettingsSync.SIGNED_OUT, "a sign-in the site does not know is SIGNED_OUT");
		check(snap.equals(SettingsSync.read(laptopPlugins)), "...and still nothing changed");
		int askedBefore = fake == null ? 0 : fake.requests;
		check(sync() == SettingsSync.SIGNED_OUT && (fake == null || fake.requests == askedBefore),
			"and is not tried again this session");
		be("laptop", LAPTOP);
		StringBuilder big = new StringBuilder();
		while (big.length() < 200 * 1024) {
			big.append("a note that goes on and on and on ");
		}
		for (int i = 0; i < 3; i++) {
			write(dataFile("laptop", "friend-notes", "friendnotes-alt" + i), big.toString());
		}
		check(sync() == SettingsSync.TOO_LARGE, "settings over 512 KB: TOO_LARGE");
		check(dataFile("laptop", "friend-notes", "friendnotes-alt2").length() > 200 * 1024 && snap.equals(SettingsSync.read(laptopPlugins)),
			"...and nothing on the computer is lost");
		check(!get(LAPTOP).doc.containsKey("data/friend-notes/friendnotes-alt0"), "and none of it was stored");
		for (int i = 0; i < 3; i++) {
			dataFile("laptop", "friend-notes", "friendnotes-alt" + i).delete();
		}
		check(sync() == SettingsSync.SYNCED, "smaller again, it syncs");

		System.out.println();
		System.out.println("11. somebody else's Discord account shares nothing");
		be("stranger", STRANGER);
		check(sync() == SettingsSync.SYNCED, "a stranger's first sync works");
		check(!new File(cache("stranger"), "plugins.dat").exists() && idOf("PvM") == null, "and gets none of the player's settings");

		System.out.println();
		System.out.println("12. the switch");
		be("laptop", LAPTOP);
		SettingsSync.setEnabled(false);
		check(sync() == SettingsSync.OFF && SettingsSync.status() == SettingsSync.OFF, "turned off, it does not sync");
		check("Sync is off on this computer.".equals(SettingsSync.describe(0L)), "and says so");
		SettingsSync.setEnabled(true);
		check(sync() == SettingsSync.SYNCED && SettingsSync.describe(System.currentTimeMillis()).startsWith("Last synced just now"),
			"on again: " + SettingsSync.describe(System.currentTimeMillis()));

		System.out.println();
		System.out.println("13. in a running client, through the game thread's queue");
		inAClient();

		System.out.println();
		System.out.println("14. plugins from the hub");
		fromHub();
	}

	// ------------------------------------------------------------------------------- the hub

	/** A real PluginManager for whichever computer this is now, with a thread draining its queue as the game loop does. */
	static final class Running {

		final jagex2.client.plugin.PluginManager manager;
		final SettingsSync.Host host;
		volatile boolean stop;

		Running() throws Exception {
			Client client = new Client();
			this.manager = new jagex2.client.plugin.PluginManager(client, null, null, null);
			client.plugins = this.manager;
			this.manager.reload();
			this.host = SettingsSync.forManager(this.manager);
			final java.lang.reflect.Method drain = jagex2.client.plugin.PluginManager.class.getDeclaredMethod("drainTasks");
			drain.setAccessible(true);
			Thread loop = new Thread(new Runnable() {

				public void run() {
					while (!Running.this.stop) {
						try {
							drain.invoke(Running.this.manager);
							Thread.sleep(10L);
						} catch (Exception ignored) {
						}
					}
				}
			}, "game-loop");
			loop.setDaemon(true);
			loop.start();
		}

		int sync() {
			return SettingsSync.sync(this.host, SettingsSync.Mode.NORMAL, 8000);
		}

		/** The hub page's Install or Remove, waited on. Null when it worked. */
		String press(final String id, final boolean install) throws Exception {
			final jagex2.client.plugin.hub.Hub hub = this.manager.hub();
			final String[] error = new String[1];
			final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
			final jagex2.client.plugin.hub.Hub.Callback callback = new jagex2.client.plugin.hub.Hub.Callback() {

				public void onFinished(String e) {
					error[0] = e;
					done.countDown();
				}
			};
			if (hub.getIndex() == null) {
				hub.refresh(callback);
				done.await(20, java.util.concurrent.TimeUnit.SECONDS);
				if (error[0] != null) {
					return error[0];
				}
			}
			final java.util.concurrent.CountDownLatch done2 = new java.util.concurrent.CountDownLatch(1);
			jagex2.client.plugin.hub.Hub.Callback second = new jagex2.client.plugin.hub.Hub.Callback() {

				public void onFinished(String e) {
					error[0] = e;
					done2.countDown();
				}
			};
			jagex2.client.plugin.hub.HubEntry entry = hub.getIndex().byId(id);
			if (install) {
				hub.install(entry, null, second);
			} else {
				hub.remove(entry, second);
			}
			done2.await(20, java.util.concurrent.TimeUnit.SECONDS);
			return error[0];
		}
	}

	static String hubEntry(String id, String url, String sha, int clientApi) {
		return "{\"id\":\"" + id + "\",\"name\":\"" + id + "\",\"author\":\"Tester\",\"version\":\"1.0\",\"description\":\"A plugin\",\"url\":\""
			+ url + "\",\"sha256\":\"" + sha + "\"" + (clientApi > 0 ? ",\"clientApi\":" + clientApi : "") + "}";
	}

	static File pluginJar(String computer, String id) {
		return new File(new File(dp(computer), "plugins"), id + ".jar");
	}

	/**
	 * Hub plugins: a name in the cloud, and the other computer's OWN hub doing the install from its
	 * own index, checksum and all. The index and the jars are on a loopback port, the managers real.
	 */
	static void fromHub() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			check(false, "no display, so a Client cannot be constructed - run under xvfb-run");
			return;
		}
		java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
		java.util.jar.JarOutputStream jar = new java.util.jar.JarOutputStream(bytes, new java.util.jar.Manifest());
		jar.putNextEntry(new java.util.jar.JarEntry("readme.txt"));
		jar.write("a plugin from the hub".getBytes("UTF-8"));
		jar.closeEntry();
		jar.close();
		final byte[] jarBytes = bytes.toByteArray();
		byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(jarBytes);
		StringBuilder hex = new StringBuilder();
		for (int i = 0; i < d.length; i++) {
			hex.append(String.format("%02x", d[i] & 0xff));
		}
		final String good = hex.toString();
		final String wrong = good.replace(good.charAt(0), good.charAt(0) == 'f' ? 'e' : 'f');

		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 8);
		final String[] index = new String[1];
		server.createContext("/", new HttpHandler() {

			public void handle(HttpExchange x) throws java.io.IOException {
				String path = x.getRequestURI().getPath();
				byte[] body = path.endsWith(".jar") ? jarBytes : path.endsWith("index.json") ? index[0].getBytes("UTF-8") : null;
				if (body == null) {
					x.sendResponseHeaders(404, -1);
					x.close();
					return;
				}
				x.sendResponseHeaders(200, body.length);
				OutputStream out = x.getResponseBody();
				out.write(body);
				out.close();
			}
		});
		server.start();
		String at = "http://127.0.0.1:" + server.getAddress().getPort();
		System.setProperty("lostcity.pluginindex", at + "/index.json");
		int tooNew = jagex2.client.plugin.PluginApi.LEVEL + 1;
		index[0] = "[" + hubEntry("boss-timer", at + "/boss-timer.jar", good, 0) + ","
			+ hubEntry("tampered", at + "/tampered.jar", wrong, 0) + ","
			+ hubEntry("too-new", at + "/too-new.jar", good, tooNew) + ","
			+ hubEntry("xptracker", at + "/xptracker.jar", good, 0) + "]";

		Running desktop = null;
		Running laptop = null;
		try {
			// The desktop had three installed before: one whose index entry has since gone bad, one
			// that needs a newer client than the laptop's, and the old hub XP tracker a built-in
			// replaced. And a jar dropped in by hand, which is not the hub's.
			be("desktop", DESKTOP);
			File plugins = new File(dp("desktop"), "plugins");
			plugins.mkdirs();
			for (String id : new String[] { "tampered", "too-new", "xptracker", "handmade" }) {
				java.nio.file.Files.write(new File(plugins, id + ".jar").toPath(), jarBytes);
			}
			write(new File(plugins, "installed.txt"), "tampered\t1.0\ntoo-new\t1.0\nxptracker\t1.0\n");
			desktop = new Running();
			check(desktop.press("boss-timer", true) == null && pluginJar("desktop", "boss-timer").isFile(),
				"the desktop installs Boss Timer from the hub page");
			check(desktop.sync() == SettingsSync.SYNCED, "and syncs");
			Map<String, SettingsSync.Unit> doc = get(DESKTOP).doc;
			check(doc.get("hub#boss-timer") != null && "1".equals(doc.get("hub#boss-timer").v), "the cloud has Boss Timer installed");
			check(doc.get("hub#tampered") != null && doc.get("hub#too-new") != null && doc.get("hub#xptracker") != null,
				"and the three it had before");
			check(!doc.containsKey("hub#handmade"), "but not the jar dropped in by hand, which the hub never installed");

			desktop.stop = true;
			be("laptop", LAPTOP);
			laptop = new Running();
			check(laptop.sync() == SettingsSync.SYNCED, "the laptop syncs");
			check(pluginJar("laptop", "boss-timer").isFile() && laptop.manager.hub().installedIds().contains("boss-timer"),
				"BOSS TIMER IS INSTALLED ON THE LAPTOP, through its own hub");
			check(!pluginJar("laptop", "tampered").exists(), "a download that fails the index's checksum is not installed");
			check(!pluginJar("laptop", "too-new").exists(), "nor one that needs a newer client");
			check(!pluginJar("laptop", "xptracker").exists(), "nor one a built-in replaced");
			check(!pluginJar("laptop", "handmade").exists(), "nor the desktop's hand-dropped jar");
			doc = get(LAPTOP).doc;
			check(doc.get("hub#tampered") != null && "1".equals(doc.get("hub#tampered").v),
				"what the laptop could not install is not sent back as removed");

			// The index is fixed: the next sync tries again, without anyone pressing anything.
			index[0] = index[0].replace(wrong, good);
			check(laptop.sync() == SettingsSync.SYNCED && pluginJar("laptop", "tampered").isFile(),
				"once the index is fixed, the next sync installs it");
			int requestsBefore = laptop.manager.hub().installedIds().size();
			check(laptop.sync() == SettingsSync.SYNCED && laptop.manager.hub().installedIds().size() == requestsBefore,
				"and a sync after that changes nothing");

			// Removed on the desktop, removed on the laptop.
			laptop.stop = true;
			be("desktop", DESKTOP);
			desktop.stop = false;
			desktop = new Running();
			check(desktop.press("boss-timer", false) == null && !pluginJar("desktop", "boss-timer").exists(),
				"the desktop removes Boss Timer");
			check(desktop.sync() == SettingsSync.SYNCED, "and syncs");
			desktop.stop = true;
			be("laptop", LAPTOP);
			laptop = new Running();
			check(laptop.sync() == SettingsSync.SYNCED && !pluginJar("laptop", "boss-timer").exists()
				&& !laptop.manager.hub().installedIds().contains("boss-timer"), "it is gone from the laptop too");
			check(pluginJar("laptop", "tampered").isFile(), "and the rest are still there");

			// A client whose plugins did not start has no hub: it neither installs nor removes, and
			// says nothing about the hub to the cloud.
			laptop.stop = true;
			be("laptop", LAPTOP);
			int bodiesBefore = fake == null ? 0 : fake.bodies.size();
			edit(new File(cache("laptop"), "plugins.dat"), "xptracker.colour", "dddddd", System.currentTimeMillis());
			check(sync() == SettingsSync.SYNCED, "the laptop syncs with no hub");
			doc = get(LAPTOP).doc;
			check(doc.get("hub#tampered") != null && "1".equals(doc.get("hub#tampered").v),
				"and its hub plugins are still installed in the cloud");
			check(fake == null || !fake.bodies.get(bodiesBefore).contains("hub#"), "...because it said nothing about them");
		} finally {
			if (desktop != null) {
				desktop.stop = true;
			}
			if (laptop != null) {
				laptop.stop = true;
			}
			server.stop(0);
		}
	}

	/**
	 * The sections above drive the sync with a stand-in for the game thread. This one is the real
	 * PluginManager: the sync waits on its queue, a thread here drains the queue as the game loop
	 * does, and a plugin the other computer turned on has to actually be running afterwards.
	 */
	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			check(false, "no display, so a Client cannot be constructed - run under xvfb-run");
			return;
		}
		be("desktop", DESKTOP);
		sync();
		edit(new File(cache("desktop"), "plugins.dat"), "chat-notifications.enabled", "1", System.currentTimeMillis());
		check(sync() == SettingsSync.SYNCED, "the desktop turns Chat Notifications on");

		be("laptop", LAPTOP);
		Client client = new Client();
		final jagex2.client.plugin.PluginManager manager = new jagex2.client.plugin.PluginManager(client, null, null, null);
		client.plugins = manager;
		manager.reload();
		jagex2.client.plugin.PluginManager.Entry chat = null;
		jagex2.client.plugin.PluginManager.Entry xp = null;
		for (jagex2.client.plugin.PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("chat-notifications")) {
				chat = e;
			}
			if (e.key.equals("xp-tracker")) {
				xp = e;
			}
		}
		check(chat != null && !chat.isEnabled(), "on the laptop it is off to begin with");
		if (chat == null) {
			return;
		}
		// The game loop's drain, which is private: what Client.update() reaches every frame.
		final java.lang.reflect.Method drain = jagex2.client.plugin.PluginManager.class.getDeclaredMethod("drainTasks");
		drain.setAccessible(true);
		final boolean[] stop = new boolean[1];
		Thread loop = new Thread(new Runnable() {

			public void run() {
				while (!stop[0]) {
					try {
						drain.invoke(manager);
						Thread.sleep(10L);
					} catch (Exception ignored) {
					}
				}
			}
		}, "game-loop");
		loop.setDaemon(true);
		loop.start();
		try {
			SettingsSync.Host real = SettingsSync.forManager(manager);
			check(SettingsSync.sync(real, SettingsSync.Mode.NORMAL, 8000) == SettingsSync.SYNCED, "the laptop syncs through the game thread");
			check(chat.isEnabled(), "CHAT NOTIFICATIONS IS RUNNING ON THE LAPTOP NOW, without a restart");

			// The other way: a plugin toggled in the client is written by its store, and the next
			// sync finds it there.
			if (xp != null) {
				final jagex2.client.plugin.PluginManager.Entry target = xp;
				final boolean want = !xp.isEnabled();
				manager.invokeOnClientThread(new Runnable() {

					public void run() {
						manager.setEnabled(target, want);
					}
				});
				Thread.sleep(300L);
				check(SettingsSync.sync(real, SettingsSync.Mode.NORMAL, 8000) == SettingsSync.SYNCED, "the laptop toggles the XP tracker in the client and syncs");
				be("desktop", DESKTOP);
				sync();
				check((want ? "1" : "0").equals(key(new File(cache("desktop"), "plugins.dat"), "xp-tracker.enabled")),
					"and the desktop has it: " + key(new File(cache("desktop"), "plugins.dat"), "xp-tracker.enabled"));
			} else {
				check(false, "the XP tracker is built in");
			}
		} finally {
			stop[0] = true;
		}
	}

	// ------------------------------------------------------------------------------- helpers

	static SettingsSync.Reply get(String token) throws Exception {
		return SettingsSync.request("GET", "/launcher/settings", null, token, 8000);
	}

	static String everything(SettingsSync.Reply reply) {
		StringBuilder s = new StringBuilder();
		for (Map.Entry<String, SettingsSync.Unit> e : reply.doc.entrySet()) {
			s.append(e.getKey()).append('=').append(e.getValue().v).append('\n');
		}
		return s.toString();
	}

	static Map<String, String> snapshotOf(String computer) throws Exception {
		String home = System.getProperty("user.home");
		String cacheDir = System.getProperty("lostcity.cachedir");
		System.setProperty("user.home", home(computer).getAbsolutePath());
		System.setProperty("lostcity.cachedir", cache(computer).getAbsolutePath());
		SettingsProfiles.forget();
		Map<String, String> out = SettingsSync.snapshot();
		System.setProperty("user.home", home);
		System.setProperty("lostcity.cachedir", cacheDir);
		SettingsProfiles.forget();
		return out;
	}

	static boolean same(Map<String, String> a, Map<String, String> b) {
		if (!a.equals(b)) {
			Set<String> keys = new java.util.TreeSet<String>(a.keySet());
			keys.addAll(b.keySet());
			for (String k : keys) {
				String x = a.get(k);
				String y = b.get(k);
				if (x == null ? y != null : !x.equals(y)) {
					System.out.println("         differs: " + k + " = " + x + " / " + y);
				}
			}
			return false;
		}
		return true;
	}

	static String nameOf(String id) {
		for (SettingsProfiles.Profile p : SettingsProfiles.list()) {
			if (p.id.equals(id)) {
				return p.name;
			}
		}
		return null;
	}

	static String idOf(String name) {
		for (SettingsProfiles.Profile p : SettingsProfiles.list()) {
			if (p.name.equals(name)) {
				return p.id;
			}
		}
		return null;
	}

	static boolean graveyardHolds(String id) {
		File[] dead = new File(SettingsProfiles.root(), "deleted").listFiles();
		if (dead != null) {
			for (File f : dead) {
				if (f.getName().startsWith(id + "-")) {
					return true;
				}
			}
		}
		return false;
	}

	static String[] lines(File file) {
		return SettingsSync.read(file).replace("\r\n", "\n").split("\n");
	}

	/** One key of a key=value file set (key null: the whole file), with the file dated `at`. */
	static void edit(File file, String key, String value, long at) {
		try {
			if (key == null) {
				write(file, value);
			} else {
				Map<String, String> change = new LinkedHashMap<String, String>();
				change.put(key, value);
				SettingsSync.writeKeyed(file, change);
			}
			file.setLastModified(at);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	/** Every synced file on a computer dated `at`, as if it had been set up a while ago. */
	static void ageAll(String computer, long at) {
		age(home(computer), at);
		age(cache(computer), at);
	}

	static void age(File f, long at) {
		File[] in = f.listFiles();
		if (in != null) {
			for (File g : in) {
				age(g, at);
			}
		}
		f.setLastModified(at);
	}

	static void write(File file, String text) throws Exception {
		file.getAbsoluteFile().getParentFile().mkdirs();
		OutputStream out = new FileOutputStream(file);
		try {
			out.write(text.getBytes("UTF-8"));
		} finally {
			out.close();
		}
	}

	static byte[] readAll(InputStream in) throws java.io.IOException {
		java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
		byte[] buf = new byte[8192];
		int n;
		while ((n = in.read(buf)) > 0) {
			out.write(buf, 0, n);
		}
		return out.toByteArray();
	}
}
