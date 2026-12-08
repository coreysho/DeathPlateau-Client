package jagex2.client;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import jagex2.client.plugin.hub.Json;

/**
 * Cloud sync of the settings profiles, like RuneLite's: a player signed in to the launcher with
 * Discord gets the same plugins and settings on every computer.
 *
 * WHAT GOES. Every settings profile (SettingsProfiles.SYNCED_FILES: which plugins are on and each
 * one's settings, DP settings, Menu Swapper's swaps, the ground item lists), the profiles' names
 * and which account each is linked to, and the files of the plugins whose data is a setting rather
 * than a record - bank tags, notes, friend notes, inventory tags (DATA_FOLDERS) - and which
 * plugins are installed from the plugin hub.
 *
 * HUB PLUGINS GO AS A NAME, NEVER AS CODE. Each one the hub installed here is a unit "hub#<id>";
 * a computer that finds one it lacks asks its own hub to install that id (Hub.syncTo), which
 * downloads what ITS index offers under that id and checks it against the index's checksum, the
 * same as pressing Install. A jar dropped into the plugins folder by hand is not the hub's and is
 * not sent. A plugin's on/off and settings were already in plugins.dat, which keeps the keys of a
 * plugin that is not installed yet, so they are waiting for it when it arrives. A client whose
 * plugin system did not start has no hub (Host.hubInstalled() is null) and leaves these units
 * alone in both directions.
 *
 * WHAT NEVER GOES. Saved logins (LoginProfiles, profiles.properties): not one byte of them is read
 * here. Display (display.properties): window size and scale belong to the screen, not the player.
 * Which profile is in use on this computer. Loot, xp and other trackers, which are records.
 *
 * WHO. The launcher's Discord sign-in token (LauncherAccounts.token()), sent in a header to the
 * website's /launcher/settings. That token cannot log in to the game and nothing here changes it:
 * the site stores the settings against the Discord account the token stands for.
 *
 * HOW IT IS CUT UP. One UNIT per setting line in the key=value files and per whole file for the
 * lists, named for where it lives ("p123456/plugins.dat#xptracker.enabled", "default/qol_swaps.dat",
 * "index#name.p123456", "data/bank-tags/banktags-lord_fooby"). sync-state.properties remembers a
 * hash of every unit as it was after the last sync, so a sync sends only what changed since, with
 * the time its file was written; the site keeps the newest of each (src/lib/settingsmerge.ts on
 * that side, which also takes this computer's clock error off) and answers with the whole merged
 * set, which this computer then makes its own.
 *
 * A COMPUTER'S FIRST SYNC IS THE CLOUD'S. A new install writes its default settings on its first
 * start, and those files are NEWER than the settings the player has spent a year on - so on the
 * first sync (or the first with a different sign-in) nothing this computer has is sent except what
 * the cloud has never heard of. A profile here with the same folder id as a DIFFERENT profile in
 * the cloud is given a new id first, so the two are kept apart rather than poured into each other.
 *
 * NOTHING HERE MAY STOP THE GAME. Every sync runs on its own thread; files are only written on the
 * game thread, where the stores live; a setting changed while a sync was in the air is kept and
 * sent next time, never overwritten; a server that is down, slow or refusing is a line of status
 * text and nothing else. Without a sign-in this does nothing at all.
 */
public final class SettingsSync {

	/** The plugins whose own files (Plugin.readData) are settings, by data folder. */
	static final String[] DATA_FOLDERS = { "notes", "bank-tags", "friend-notes", "inventory-tags" };

	/** The key=value files, synced per line. The others in SYNCED_FILES go whole. */
	static final String[] KEYED_FILES = { "plugins.dat", "qol_settings.dat" };

	static final String INDEX = "index#";
	static final String DATA = "data/";
	static final String HUB = "hub#";
	/** A hub unit's value: installed. Presence is what syncs, not the version - each hub updates itself. */
	static final String HUB_INSTALLED = "1";

	/** A plugin data file bigger than this is not a setting, and is left out. */
	static final int MAX_DATA_FILE = 256 * 1024;
	static final int MAX_NAME = 300;

	/** Never synced: this computer's sync switch and where it is up to. */
	private static final String STATE_FILE = "sync.properties";
	private static final String HASH_FILE = "sync-state.properties";

	private static final Charset BYTES = Charset.forName("ISO-8859-1");
	private static final Charset UTF8 = Charset.forName("UTF-8");

	/** How often the thread looks for changed files, and how long a change must sit still first. */
	static long pollMillis = 5000L;
	private static final long RETRY_MILLIS = 60000L;

	// ----------------------------------------------------------------------------- what is shown

	public static final int OFF = 0;
	public static final int NO_SIGNIN = 1;
	public static final int SYNCING = 2;
	public static final int SYNCED = 3;
	public static final int OFFLINE = 4;
	public static final int SIGNED_OUT = 5;
	public static final int TOO_LARGE = 6;
	public static final int NEVER = 7;

	private static volatile int status = NEVER;
	private static volatile long lastSynced;
	private static volatile int lastSettings;
	private static final List<Runnable> listeners = new ArrayList<Runnable>();

	// ----------------------------------------------------------------------------- the game's side

	/**
	 * What a sync needs from the running client. PluginManager is the real one; tests and a client
	 * whose plugin system did not start use direct(), which runs everything where it is called.
	 */
	public interface Host {

		/** Runs `task` on the game thread and returns when it has run. */
		void onGameThread(Runnable task);

		boolean loggedIn();

		/** The plugin store written out, so its file says what the client holds. */
		void saveStores();

		/** Every store read again from the files of the profile in use. */
		void reloadStores();

		/** Stops the plugins with these data folders, runs `write`, starts them again. */
		void restartAround(Set<String> folders, Runnable write);

		/** The ids the plugin hub installed here, or null when this client has no hub. Any thread. */
		Set<String> hubInstalled();

		/**
		 * Installs and removes hub plugins, on the SYNC thread (a download must never hold up the
		 * game), and returns what is installed afterwards - or null when nothing could be done now.
		 */
		Set<String> hubApply(Set<String> install, Set<String> remove);
	}

	public static Host direct() {
		return new Host() {

			public void onGameThread(Runnable task) {
				task.run();
			}

			public boolean loggedIn() {
				return false;
			}

			public void saveStores() {
			}

			public void reloadStores() {
				QolSettings.load();
				MenuSwaps.load();
				GroundItemPrefs.load();
			}

			public void restartAround(Set<String> folders, Runnable write) {
				write.run();
			}

			public Set<String> hubInstalled() {
				return null;
			}

			public Set<String> hubApply(Set<String> install, Set<String> remove) {
				return null;
			}
		};
	}

	/** The real host: PluginManager's game-thread queue, waited on. */
	public static Host forManager(final jagex2.client.plugin.PluginManager manager) {
		return new Host() {

			public void onGameThread(final Runnable task) {
				final CountDownLatch done = new CountDownLatch(1);
				final Throwable[] thrown = new Throwable[1];
				manager.invokeOnClientThread(new Runnable() {

					public void run() {
						try {
							task.run();
						} catch (Throwable error) {
							thrown[0] = error;
						} finally {
							done.countDown();
						}
					}
				});
				// syncSoon() wakes the sync thread with an interrupt, and a logout can do that
				// in the middle of a sync. That is a request for ANOTHER sync, not a reason to
				// abandon this one, so the wait carries on and the interrupt is kept for later.
				// Long, because the first sync is asked for while the client is still loading - a first
				// install downloads its cache before the game loop starts and drains this queue.
				long deadline = System.currentTimeMillis() + 180000L;
				boolean woken = false;
				while (true) {
					try {
						if (done.await(Math.max(1L, deadline - System.currentTimeMillis()), TimeUnit.MILLISECONDS)) {
							break;
						}
						throw new IllegalStateException("the game thread did not run the sync in time");
					} catch (InterruptedException interrupted) {
						woken = true;
					}
				}
				if (woken) {
					Thread.currentThread().interrupt();
				}
				if (thrown[0] != null) {
					throw new IllegalStateException(thrown[0]);
				}
			}

			public boolean loggedIn() {
				return manager.loggedInAccount() != null;
			}

			public void saveStores() {
				manager.saveSettings();
			}

			public void reloadStores() {
				manager.reloadSettings();
			}

			public void restartAround(Set<String> folders, Runnable write) {
				manager.restartAround(folders, write);
			}

			public Set<String> hubInstalled() {
				return manager.hub().installedIds();
			}

			public Set<String> hubApply(Set<String> install, Set<String> remove) {
				return manager.hub().syncTo(install, remove);
			}
		};
	}

	private static volatile Host host;
	private static Thread thread;
	private static volatile boolean requested;
	private static volatile boolean stopping;
	private static final ReentrantLock lock = new ReentrantLock();

	private SettingsSync() {
	}

	// ----------------------------------------------------------------------------- the switch

	/** On unless the player turned it off on this computer. */
	public static boolean enabled() {
		return !"0".equals(readProps(stateFile()).getProperty("enabled"));
	}

	public static void setEnabled(boolean on) {
		Properties p = readProps(stateFile());
		p.setProperty("enabled", on ? "1" : "0");
		writeProps(stateFile(), p);
		if (on) {
			syncSoon();
		} else {
			setStatus(OFF);
		}
	}

	/** True when this client has a launcher sign-in to sync with. */
	public static boolean signedIn() {
		return LauncherAccounts.token().length() > 0;
	}

	public static int status() {
		if (!signedIn()) {
			return NO_SIGNIN;
		}
		if (!enabled()) {
			return OFF;
		}
		return status;
	}

	/** Wall-clock time of the last sync that worked, from this or an earlier session; 0 for never. */
	public static long lastSynced() {
		if (lastSynced == 0L) {
			try {
				lastSynced = Long.parseLong(readProps(stateFile()).getProperty("last", "0"));
			} catch (NumberFormatException ignored) {
			}
		}
		return lastSynced;
	}

	/** One line for the profiles page: what the sync is doing, in a player's words. */
	public static String describe(long now) {
		switch (status()) {
			case NO_SIGNIN:
				return "Sign in with Discord in the launcher to keep your settings the same on every computer.";
			case OFF:
				return "Sync is off on this computer.";
			case SYNCING:
				return "Syncing...";
			case SIGNED_OUT:
				return "Your Discord sign-in has run out. Sign in again in the launcher to sync.";
			case TOO_LARGE:
				return "Your settings are over 512 KB, too big to sync. Nothing was lost.";
			case OFFLINE:
				return "Could not reach the server" + (lastSynced() > 0 ? " - last synced " + ago(now - lastSynced()) : "")
					+ ". Will try again.";
			default:
				return lastSynced() > 0 ? "Last synced " + ago(now - lastSynced()) + "." : "Not synced yet.";
		}
	}

	static String ago(long ms) {
		long s = Math.max(0L, ms / 1000L);
		if (s < 60) {
			return "just now";
		}
		long m = s / 60;
		if (m < 60) {
			return m + (m == 1 ? " minute ago" : " minutes ago");
		}
		long h = m / 60;
		if (h < 48) {
			return h + (h == 1 ? " hour ago" : " hours ago");
		}
		return (h / 24) + " days ago";
	}

	public static void addListener(Runnable listener) {
		synchronized (listeners) {
			listeners.add(listener);
		}
	}

	private static void setStatus(int s) {
		status = s;
		List<Runnable> copy;
		synchronized (listeners) {
			copy = new ArrayList<Runnable>(listeners);
		}
		for (int i = 0; i < copy.size(); i++) {
			try {
				copy.get(i).run();
			} catch (Throwable ignored) {
			}
		}
	}

	// ----------------------------------------------------------------------------- the thread

	/**
	 * Starts syncing: once now, before login, and then whenever settings change. Called by the
	 * client once its plugins are up. Safe to call again; the second call does nothing.
	 */
	public static synchronized void start(Host gameHost) {
		host = gameHost;
		if (thread != null) {
			return;
		}
		requested = true;
		thread = new Thread(new Runnable() {

			public void run() {
				loop();
			}
		}, "settings-sync");
		thread.setDaemon(true);
		thread.start();
	}

	/** A sync as soon as the thread next looks: logging out, the switch turned on, Sync now. */
	public static void syncSoon() {
		requested = true;
		Thread t = thread;
		if (t != null) {
			t.interrupt();
		}
	}

	private static void loop() {
		String waiting = null;
		long retryAt = 0L;
		while (!stopping) {
			try {
				Thread.sleep(requested ? 0L : pollMillis);
			} catch (InterruptedException woken) {
			}
			if (stopping) {
				return;
			}
			try {
				if (!signedIn() || !enabled() || signedOut) {
					requested = false;
					continue;
				}
				boolean now = requested;
				if (!now) {
					if (System.currentTimeMillis() < retryAt || !synced()) {
						continue;
					}
					// A change is sent once it has sat still for one poll, so dragging a slider
					// is one sync and not twenty.
					Host here = host;
					Map<String, Change> pending = changes(snapshot(here), readHashes(), System.currentTimeMillis(), hasHub(here));
					if (pending.isEmpty()) {
						waiting = null;
						continue;
					}
					String signature = signature(pending);
					if (!signature.equals(waiting)) {
						waiting = signature;
						continue;
					}
				}
				requested = false;
				waiting = null;
				int result = syncNow(false);
				retryAt = result == OFFLINE ? System.currentTimeMillis() + RETRY_MILLIS : 0L;
			} catch (Throwable error) {
				DevLog.log("SYNC", "the settings sync thread caught", error);
			}
		}
	}

	/** True once this computer has synced with this sign-in at least once. */
	static boolean synced() {
		Properties p = readProps(stateFile());
		return p.getProperty("rev") != null && fingerprint(LauncherAccounts.token()).equals(p.getProperty("who"));
	}

	private static volatile boolean signedOut;

	/** A sync now, on the calling thread. Returns the status it ended with. Not the game thread. */
	public static int syncNow(boolean undo) {
		Host h = host == null ? direct() : host;
		lock.lock();
		try {
			return sync(h, undo ? Mode.UNDO : Mode.NORMAL, 8000);
		} finally {
			lock.unlock();
		}
	}

	/**
	 * The last changes sent on the way out, within `budgetMs`, and nothing written: the game is
	 * closing. Plugins have already been shut down, so what they hold is on disk. A first sync is
	 * never done here - that one needs the cloud's answer applied.
	 */
	public static void syncOnExit(long budgetMs) {
		stopping = true;
		try {
			if (!signedIn() || !enabled() || signedOut || !synced()) {
				return;
			}
			if (!lock.tryLock(budgetMs, TimeUnit.MILLISECONDS)) {
				return;
			}
			try {
				sync(direct(), Mode.EXIT, (int) Math.max(500L, budgetMs));
			} finally {
				lock.unlock();
			}
		} catch (Throwable error) {
			DevLog.log("SYNC", "the sync on exit failed", error);
		}
	}

	enum Mode {
		NORMAL, UNDO, EXIT
	}

	// ----------------------------------------------------------------------------- one sync

	static int sync(final Host h, Mode mode, int timeoutMs) {
		String token = LauncherAccounts.token();
		if (token.length() == 0) {
			setStatus(NO_SIGNIN);
			return NO_SIGNIN;
		}
		if (!enabled()) {
			setStatus(OFF);
			return OFF;
		}
		if (signedOut) {
			// The site said this sign-in is gone. Asking again every few seconds would change
			// nothing; the launcher signs in again on its next start.
			setStatus(SIGNED_OUT);
			return SIGNED_OUT;
		}
		if (mode != Mode.EXIT) {
			setStatus(SYNCING);
		}
		final boolean first = !synced();
		try {
			Reply reply;
			final Map<String, String>[] before = newMapHolder();
			if (first) {
				// THE CLOUD FIRST. What it has wins; only what it has never heard of is sent.
				final Reply remote = request("GET", "/launcher/settings", null, token, timeoutMs);
				if (remote.status != 200) {
					return failed(remote);
				}
				h.onGameThread(new Runnable() {

					public void run() {
						keepProfilesApart(remote.doc, h);
						h.saveStores();
						before[0] = snapshot(h);
					}
				});
				Map<String, Change> send = new TreeMap<String, Change>();
				for (Map.Entry<String, String> unit : before[0].entrySet()) {
					Unit there = remote.doc.get(unit.getKey());
					if (there == null) {
						send.put(unit.getKey(), new Change(unit.getValue(), modified(unit.getKey())));
					}
				}
				reply = send.isEmpty() ? remote : request("POST", "/launcher/settings", body(send), token, timeoutMs);
			} else if (mode == Mode.EXIT) {
				before[0] = snapshot(h);
				Map<String, Change> send = changes(before[0], readHashes(), System.currentTimeMillis(), hasHub(h));
				if (send.isEmpty()) {
					return SYNCED;
				}
				reply = request("POST", "/launcher/settings", body(send), token, timeoutMs);
			} else {
				h.onGameThread(new Runnable() {

					public void run() {
						h.saveStores();
						before[0] = snapshot(h);
					}
				});
				if (mode == Mode.UNDO) {
					reply = request("POST", "/launcher/settings/restore", "{}", token, timeoutMs);
				} else {
					Map<String, Change> send = changes(before[0], readHashes(), System.currentTimeMillis(), hasHub(h));
					reply = request(send.isEmpty() ? "GET" : "POST", "/launcher/settings", send.isEmpty() ? null : body(send),
						token, timeoutMs);
				}
			}
			if (reply.status != 200) {
				return failed(reply);
			}

			final Map<String, String> hashes = readHashes();
			if (mode == Mode.EXIT) {
				// Nothing is written on the way out. What the cloud now holds as this computer
				// holds it is remembered as synced; anything else is settled on the next start.
				for (Map.Entry<String, String> unit : before[0].entrySet()) {
					Unit there = reply.doc.get(unit.getKey());
					if (there != null && unit.getValue().equals(there.v)) {
						hashes.put(unit.getKey(), hash(unit.getValue()));
					}
				}
				// ...and a deletion sent is settled too, so it is not sent again at the next start.
				for (Map.Entry<String, String> known : new TreeMap<String, String>(hashes).entrySet()) {
					Unit there = reply.doc.get(known.getKey());
					if (!before[0].containsKey(known.getKey()) && (there == null || there.v == null)) {
						hashes.put(known.getKey(), GONE);
					}
				}
				writeHashes(hashes);
			} else {
				final Reply answer = reply;
				final HubWork[] hub = new HubWork[1];
				h.onGameThread(new Runnable() {

					public void run() {
						hub[0] = apply(answer.doc, before[0], hashes, h);
					}
				});
				applyHub(hub[0], hashes, h);
				writeHashes(hashes);
			}

			Properties p = readProps(stateFile());
			p.setProperty("rev", String.valueOf(reply.rev));
			p.setProperty("who", fingerprint(token));
			p.setProperty("last", String.valueOf(System.currentTimeMillis()));
			writeProps(stateFile(), p);
			lastSynced = Long.parseLong(p.getProperty("last"));
			lastSettings = reply.settings;
			if (mode != Mode.EXIT) {
				setStatus(SYNCED);
			}
			DevLog.log("SYNC", (first ? "first " : "") + mode.name().toLowerCase() + " sync: revision " + reply.rev + ", "
				+ reply.doc.size() + " units");
			return SYNCED;
		} catch (Throwable error) {
			DevLog.log("SYNC", "settings sync failed", error);
			if (mode != Mode.EXIT) {
				setStatus(OFFLINE);
			}
			return OFFLINE;
		}
	}

	@SuppressWarnings("unchecked")
	private static Map<String, String>[] newMapHolder() {
		return new Map[1];
	}

	private static int failed(Reply reply) {
		int s;
		if (reply.status == 401) {
			// Gone: expired, or /unlink in Discord. Not tried again this session; the launcher
			// asks for a new sign-in the next time it starts.
			signedOut = true;
			s = SIGNED_OUT;
		} else if (reply.status == 413) {
			s = TOO_LARGE;
		} else {
			s = OFFLINE;
		}
		DevLog.log("SYNC", "the site answered " + reply.status);
		setStatus(s);
		return s;
	}

	/**
	 * Before a computer's first sync: a profile here whose folder id the cloud already uses for a
	 * profile of a DIFFERENT name gets a new id, so the two stay two profiles. Game thread.
	 */
	static void keepProfilesApart(Map<String, Unit> remote, Host h) {
		boolean reload = false;
		List<SettingsProfiles.Profile> list = SettingsProfiles.list();
		for (int i = 0; i < list.size(); i++) {
			SettingsProfiles.Profile p = list.get(i);
			if (SettingsProfiles.DEFAULT_ID.equals(p.id)) {
				continue;
			}
			Unit there = remote.get(INDEX + "name." + p.id);
			if (there != null && there.v != null && !there.v.equalsIgnoreCase(p.name)) {
				boolean wasActive = p.id.equals(SettingsProfiles.activeId());
				String fresh = SettingsProfiles.reassign(p.id);
				DevLog.log("SYNC", "profile '" + p.name + "' moved from " + p.id + " to " + fresh + " to keep it apart from the cloud's");
				reload |= wasActive && fresh != null;
			}
		}
		if (reload) {
			h.reloadStores();
		}
	}

	// ----------------------------------------------------------------------------- what is here

	/** One unit sent: its value, null for gone, and when its file was written. */
	static final class Change {

		final String v;
		final long at;

		Change(String v, long at) {
			this.v = v;
			this.at = at;
		}
	}

	/** One unit received. */
	static final class Unit {

		final String v;
		final long t;

		Unit(String v, long t) {
			this.v = v;
			this.t = t;
		}
	}

	/** Every unit this computer holds now, by name, without the hub's (a client with no hub). */
	static Map<String, String> snapshot() {
		return snapshot(null);
	}

	/** Every unit this computer holds now, by name. */
	static Map<String, String> snapshot(Host h) {
		Map<String, String> out = new TreeMap<String, String>();
		Set<String> hub = h == null ? null : h.hubInstalled();
		if (hub != null) {
			for (String id : hub) {
				put(out, HUB + id, HUB_INSTALLED);
			}
		}
		Map<String, String> index = SettingsProfiles.syncedIndex();
		for (Map.Entry<String, String> e : index.entrySet()) {
			put(out, INDEX + e.getKey(), e.getValue());
		}
		List<SettingsProfiles.Profile> list = SettingsProfiles.list();
		for (int i = 0; i < list.size(); i++) {
			String id = list.get(i).id;
			for (int f = 0; f < SettingsProfiles.SYNCED_FILES.length; f++) {
				String name = SettingsProfiles.SYNCED_FILES[f];
				File file = SettingsProfiles.fileIn(id, name);
				if (!file.isFile()) {
					continue;
				}
				String text = read(file);
				if (text == null) {
					continue;
				}
				if (keyed(name)) {
					for (Map.Entry<String, String> line : parseKeyed(text).entrySet()) {
						put(out, id + "/" + name + "#" + line.getKey(), line.getValue());
					}
				} else {
					put(out, id + "/" + name, text.replace("\r\n", "\n"));
				}
			}
		}
		File data = jagex2.client.plugin.PluginManager.dataDirectory();
		for (int d = 0; d < DATA_FOLDERS.length; d++) {
			File[] files = new File(data, DATA_FOLDERS[d]).listFiles();
			if (files == null) {
				continue;
			}
			for (int i = 0; i < files.length; i++) {
				File file = files[i];
				if (!file.isFile() || file.getName().endsWith(".tmp") || file.length() > MAX_DATA_FILE) {
					continue;
				}
				String text = read(file);
				if (text != null) {
					put(out, DATA + DATA_FOLDERS[d] + "/" + file.getName(), text);
				}
			}
		}
		return out;
	}

	private static void put(Map<String, String> out, String name, String value) {
		if (validName(name)) {
			out.put(name, value);
		}
	}

	static boolean validName(String name) {
		if (name.length() == 0 || name.length() > MAX_NAME) {
			return false;
		}
		for (int i = 0; i < name.length(); i++) {
			char c = name.charAt(i);
			if (c < 0x20 || c > 0x7e) {
				return false;
			}
		}
		return true;
	}

	static boolean keyed(String file) {
		for (int i = 0; i < KEYED_FILES.length; i++) {
			if (KEYED_FILES[i].equals(file)) {
				return true;
			}
		}
		return false;
	}

	/** "key=value" lines as the stores read them: key trimmed, the rest of the line as written. */
	static Map<String, String> parseKeyed(String text) {
		Map<String, String> out = new LinkedHashMap<String, String>();
		String[] lines = text.split("\n", -1);
		for (int i = 0; i < lines.length; i++) {
			String line = lines[i];
			if (line.endsWith("\r")) {
				line = line.substring(0, line.length() - 1);
			}
			int split = line.indexOf('=');
			if (split <= 0) {
				continue;
			}
			String key = line.substring(0, split).trim();
			if (key.length() > 0) {
				out.put(key, line.substring(split + 1));
			}
		}
		return out;
	}

	/** The file a unit lives in, for the time it changed. */
	static File fileOf(String unit) {
		if (unit.startsWith(INDEX)) {
			return new File(SettingsProfiles.root(), "index.properties");
		}
		if (unit.startsWith(DATA)) {
			return new File(jagex2.client.plugin.PluginManager.dataDirectory(), unit.substring(DATA.length()));
		}
		if (unit.startsWith(HUB)) {
			// Installed when its jar was written; gone, it is the time it was noticed gone.
			return new File(jagex2.client.plugin.PluginManager.pluginFolder(), unit.substring(HUB.length()) + ".jar");
		}
		int slash = unit.indexOf('/');
		int hash = unit.indexOf('#');
		String id = unit.substring(0, slash);
		String name = hash < 0 ? unit.substring(slash + 1) : unit.substring(slash + 1, hash);
		return SettingsProfiles.fileIn(id, name);
	}

	static long modified(String unit) {
		long at = fileOf(unit).lastModified();
		return at > 0L ? at : System.currentTimeMillis();
	}

	static boolean hasHub(Host h) {
		return h != null && h.hubInstalled() != null;
	}

	/**
	 * What changed here since the last sync, each with the time its file was written. `hasHub`
	 * false is a client whose plugins did not start: it cannot see what the hub installed, so a
	 * hub plugin missing from its snapshot is unknown, not removed.
	 */
	static Map<String, Change> changes(Map<String, String> local, Map<String, String> hashes, long now, boolean hasHub) {
		Map<String, Change> out = new TreeMap<String, Change>();
		for (Map.Entry<String, String> unit : local.entrySet()) {
			if (!hash(unit.getValue()).equals(hashes.get(unit.getKey()))) {
				out.put(unit.getKey(), new Change(unit.getValue(), modified(unit.getKey())));
			}
		}
		for (Map.Entry<String, String> known : hashes.entrySet()) {
			if (!hasHub && known.getKey().startsWith(HUB)) {
				continue;
			}
			if (!local.containsKey(known.getKey()) && !GONE.equals(known.getValue())) {
				// Gone since the last sync. When, the file cannot say if it is gone too.
				File file = fileOf(known.getKey());
				out.put(known.getKey(), new Change(null, file.isFile() ? file.lastModified() : now));
			}
		}
		return out;
	}

	private static String signature(Map<String, Change> pending) {
		StringBuilder s = new StringBuilder();
		for (Map.Entry<String, Change> e : pending.entrySet()) {
			s.append(e.getKey()).append('\u0000').append(hash(e.getValue().v)).append('\u0000');
		}
		return hash(s.toString());
	}

	// ----------------------------------------------------------------------------- making it so

	/**
	 * The cloud's answer made this computer's. Game thread. `before` is what was here when the
	 * sync started; a unit that has changed since is somebody's setting from the last few seconds
	 * and is left alone, to go up next time. `hashes` is updated with what is now in step.
	 */
	static HubWork apply(Map<String, Unit> doc, Map<String, String> before, Map<String, String> hashes, Host h) {
		h.saveStores();
		Map<String, String> now = snapshot(h);
		boolean loggedIn = h.loggedIn();
		boolean hasHub = h.hubInstalled() != null;
		HubWork hub = new HubWork();

		Map<String, String> index = new LinkedHashMap<String, String>();
		boolean indexChanged = false;
		Map<String, Map<String, String>> keyedWrites = new TreeMap<String, Map<String, String>>();
		Map<String, String> wholeWrites = new TreeMap<String, String>();
		Map<String, String> dataWrites = new TreeMap<String, String>();
		Map<String, String> settled = new TreeMap<String, String>();

		for (Map.Entry<String, String> unit : now.entrySet()) {
			if (unit.getKey().startsWith(INDEX)) {
				index.put(unit.getKey().substring(INDEX.length()), unit.getValue());
			}
		}

		Set<String> names = new HashSet<String>(doc.keySet());
		for (Map.Entry<String, Unit> e : doc.entrySet()) {
			String name = e.getKey();
			String want = e.getValue().v;
			String here = now.get(name);
			if (!same(here, before.get(name)) || !validName(name)) {
				continue; // changed while the sync was in the air
			}
			if (same(here, want)) {
				settled.put(name, hash(want)); // already in step: nothing to write
				continue;
			}
			if (name.startsWith(DATA) && loggedIn) {
				continue; // a plugin has this account's file open; on the login screen instead
			}
			if (name.startsWith(HUB)) {
				// Not settled here: the install is a download, done after this on the sync thread,
				// and only what it managed is settled (applyHub). No hub here, nothing done at all.
				if (hasHub) {
					(want == null ? hub.remove : hub.install).add(name.substring(HUB.length()));
				}
			} else if (name.startsWith(INDEX)) {
				String key = name.substring(INDEX.length());
				if (!same(here, want)) {
					indexChanged = true;
					if (want == null) {
						index.remove(key);
					} else {
						index.put(key, want);
					}
				}
				settled.put(name, hash(want));
			} else if (name.startsWith(DATA)) {
				String rest = name.substring(DATA.length());
				int slash = rest.indexOf('/');
				if (slash <= 0 || !dataFolder(rest.substring(0, slash)) || !safeFile(rest.substring(slash + 1))) {
					continue;
				}
				if (!same(here, want)) {
					dataWrites.put(name, want);
				}
				settled.put(name, hash(want));
			} else {
				if (!same(here, want)) {
					int hashAt = name.indexOf('#');
					if (hashAt >= 0) {
						String file = name.substring(0, hashAt);
						Map<String, String> lines = keyedWrites.get(file);
						if (lines == null) {
							lines = new LinkedHashMap<String, String>();
							keyedWrites.put(file, lines);
						}
						lines.put(name.substring(hashAt + 1), want);
					} else {
						wholeWrites.put(name, want);
					}
				}
				settled.put(name, hash(want));
			}
		}

		boolean reload = false;
		if (indexChanged) {
			reload |= SettingsProfiles.applySynced(index);
		}
		Set<String> profiles = new HashSet<String>();
		List<SettingsProfiles.Profile> list = SettingsProfiles.list();
		for (int i = 0; i < list.size(); i++) {
			profiles.add(list.get(i).id);
		}
		for (Map.Entry<String, Map<String, String>> file : keyedWrites.entrySet()) {
			String unit = file.getKey();
			String id = unit.substring(0, unit.indexOf('/'));
			String fileName = unit.substring(unit.indexOf('/') + 1);
			if (!profiles.contains(id) || !syncedFile(fileName) || !keyed(fileName)) {
				// A profile not here (deleted, or its name not yet come down): nothing to write. A
				// deletion of it is settled - there is nothing of it left to delete - but a value is
				// left unsettled, to be written once the profile exists.
				forget(settled, unit + "#", file.getValue());
				continue;
			}
			writeKeyed(SettingsProfiles.fileIn(id, fileName), file.getValue());
			reload = true;
		}
		for (Map.Entry<String, String> file : wholeWrites.entrySet()) {
			String unit = file.getKey();
			int slash = unit.indexOf('/');
			String id = unit.substring(0, slash);
			String fileName = unit.substring(slash + 1);
			if (!profiles.contains(id) || !syncedFile(fileName) || keyed(fileName)) {
				if (file.getValue() != null) {
					settled.remove(unit);
				}
				continue;
			}
			File target = SettingsProfiles.fileIn(id, fileName);
			if (file.getValue() == null) {
				target.delete();
			} else {
				write(target, file.getValue().replace("\n", System.getProperty("line.separator")));
			}
			reload = true;
		}
		if (!dataWrites.isEmpty()) {
			final Map<String, String> writes = dataWrites;
			Set<String> folders = new HashSet<String>();
			for (String unit : writes.keySet()) {
				String rest = unit.substring(DATA.length());
				folders.add(rest.substring(0, rest.indexOf('/')));
			}
			h.restartAround(folders, new Runnable() {

				public void run() {
					File data = jagex2.client.plugin.PluginManager.dataDirectory();
					for (Map.Entry<String, String> unit : writes.entrySet()) {
						File target = new File(data, unit.getKey().substring(DATA.length()));
						if (unit.getValue() == null) {
							target.delete();
						} else {
							target.getParentFile().mkdirs();
							write(target, unit.getValue());
						}
					}
				}
			});
		}
		if (reload || indexChanged) {
			h.reloadStores();
		}
		hashes.putAll(settled);
		// What neither side has any more is forgotten, so the file does not grow for ever.
		for (java.util.Iterator<Map.Entry<String, String>> it = hashes.entrySet().iterator(); it.hasNext();) {
			Map.Entry<String, String> e = it.next();
			if (GONE.equals(e.getValue()) && !names.contains(e.getKey()) && !now.containsKey(e.getKey())) {
				it.remove();
			}
		}
		DevLog.log("SYNC", "applied: " + keyedWrites.size() + " settings files, " + wholeWrites.size() + " lists, "
			+ dataWrites.size() + " plugin files" + (indexChanged ? ", the profile list" : ""));
		return hub;
	}

	/** Hub plugins to install and remove, found by apply() on the game thread, done off it. */
	static final class HubWork {

		final Set<String> install = new java.util.TreeSet<String>();
		final Set<String> remove = new java.util.TreeSet<String>();
	}

	/**
	 * The hub's half of applying, on the sync thread. What is in step with the cloud afterwards is
	 * settled; an install that failed is not, so the next sync tries it again - and it is never sent
	 * back as a deletion, because only a SETTLED unit that goes missing is one.
	 */
	static void applyHub(HubWork work, Map<String, String> hashes, Host h) {
		if (work == null || work.install.isEmpty() && work.remove.isEmpty()) {
			return;
		}
		Set<String> after = h.hubApply(work.install, work.remove);
		if (after == null) {
			return;
		}
		for (String id : work.install) {
			if (after.contains(id)) {
				hashes.put(HUB + id, hash(HUB_INSTALLED));
			}
		}
		for (String id : work.remove) {
			if (!after.contains(id)) {
				hashes.put(HUB + id, GONE);
			}
		}
		DevLog.log("SYNC", "hub plugins: " + work.install.size() + " to install, " + work.remove.size() + " to remove, "
			+ after.size() + " installed now");
	}

	private static void forget(Map<String, String> settled, String prefix, Map<String, String> values) {
		for (Map.Entry<String, String> e : values.entrySet()) {
			if (e.getValue() != null) {
				settled.remove(prefix + e.getKey());
			}
		}
	}

	static boolean dataFolder(String folder) {
		for (int i = 0; i < DATA_FOLDERS.length; i++) {
			if (DATA_FOLDERS[i].equals(folder)) {
				return true;
			}
		}
		return false;
	}

	static boolean syncedFile(String name) {
		for (int i = 0; i < SettingsProfiles.SYNCED_FILES.length; i++) {
			if (SettingsProfiles.SYNCED_FILES[i].equals(name)) {
				return true;
			}
		}
		return false;
	}

	/** A file name a plugin could have written (Plugin.safeName): nothing that climbs out of its folder. */
	static boolean safeFile(String name) {
		if (name.length() == 0 || name.length() > 64 || name.charAt(0) == '.') {
			return false;
		}
		for (int i = 0; i < name.length(); i++) {
			char c = name.charAt(i);
			boolean ok = c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '-' || c == '_' || c == '.';
			if (!ok) {
				return false;
			}
		}
		return true;
	}

	/** A key=value file with these keys set (or, for null, taken out); every other line as it was. */
	static void writeKeyed(File file, Map<String, String> changes) {
		String text = file.isFile() ? read(file) : "";
		if (text == null) {
			return;
		}
		String nl = System.getProperty("line.separator");
		StringBuilder out = new StringBuilder();
		Set<String> done = new HashSet<String>();
		String[] lines = text.split("\n", -1);
		for (int i = 0; i < lines.length; i++) {
			String line = lines[i];
			if (line.endsWith("\r")) {
				line = line.substring(0, line.length() - 1);
			}
			if (i == lines.length - 1 && line.length() == 0) {
				break;
			}
			int split = line.indexOf('=');
			String key = split > 0 ? line.substring(0, split).trim() : null;
			if (key != null && changes.containsKey(key)) {
				if (done.add(key) && changes.get(key) != null) {
					out.append(key).append('=').append(changes.get(key)).append(nl);
				}
				continue;
			}
			out.append(line).append(nl);
		}
		List<String> added = new ArrayList<String>();
		for (Map.Entry<String, String> e : changes.entrySet()) {
			if (!done.contains(e.getKey()) && e.getValue() != null) {
				added.add(e.getKey());
			}
		}
		Collections.sort(added);
		for (String key : added) {
			out.append(key).append('=').append(changes.get(key)).append(nl);
		}
		write(file, out.toString());
	}

	// ----------------------------------------------------------------------------- the wire

	static final class Reply {

		int status;
		long rev;
		int settings;
		Map<String, Unit> doc = new LinkedHashMap<String, Unit>();
	}

	/** Where the site is. A test points it at a loopback port. */
	static String site() {
		String given = System.getProperty("lostcity.syncsite");
		return given != null && given.length() > 0 ? given : Client.SITE_URL;
	}

	static Reply request(String method, String path, String body, String token, int timeoutMs) throws java.io.IOException {
		HttpURLConnection c = (HttpURLConnection) new URL(site() + path).openConnection();
		Reply reply = new Reply();
		try {
			c.setRequestMethod(method);
			c.setConnectTimeout(Math.min(timeoutMs, 5000));
			c.setReadTimeout(timeoutMs);
			c.setUseCaches(false);
			// THE TOKEN IN A HEADER, never the url: urls end up in logs.
			c.setRequestProperty("Authorization", "Bearer " + token);
			c.setRequestProperty("Accept", "application/json");
			if (body != null) {
				byte[] bytes = body.getBytes(UTF8);
				c.setDoOutput(true);
				c.setRequestProperty("Content-Type", "application/json");
				c.setFixedLengthStreamingMode(bytes.length);
				OutputStream out = c.getOutputStream();
				try {
					out.write(bytes);
				} finally {
					out.close();
				}
			}
			reply.status = c.getResponseCode();
			if (reply.status != 200) {
				return reply;
			}
			InputStream in = c.getInputStream();
			String text;
			try {
				text = new String(readAll(in, 4 * 1024 * 1024), UTF8);
			} finally {
				in.close();
			}
			parseReply(text, reply);
			return reply;
		} finally {
			c.disconnect();
		}
	}

	static void parseReply(String text, Reply reply) {
		Object parsed = Json.parse(text);
		if (!(parsed instanceof Map)) {
			throw new IllegalArgumentException("not an object");
		}
		Map<?, ?> top = (Map<?, ?>) parsed;
		Object rev = top.get("rev");
		reply.rev = rev instanceof Double ? Math.round((Double) rev) : 0L;
		reply.settings = Json.integer(top, "settings", 0);
		Object doc = top.get("doc");
		if (!(doc instanceof Map)) {
			throw new IllegalArgumentException("no doc");
		}
		for (Map.Entry<?, ?> e : ((Map<?, ?>) doc).entrySet()) {
			if (!(e.getKey() instanceof String) || !(e.getValue() instanceof Map)) {
				continue;
			}
			Map<?, ?> unit = (Map<?, ?>) e.getValue();
			Object v = unit.get("v");
			Object t = unit.get("t");
			if (v != null && !(v instanceof String) || !(t instanceof Double)) {
				continue;
			}
			reply.doc.put((String) e.getKey(), new Unit((String) v, Math.round((Double) t)));
		}
	}

	static String body(Map<String, Change> changes) {
		StringBuilder s = new StringBuilder();
		s.append("{\"clock\":").append(System.currentTimeMillis()).append(",\"changes\":{");
		boolean firstOne = true;
		for (Map.Entry<String, Change> e : changes.entrySet()) {
			if (!firstOne) {
				s.append(',');
			}
			firstOne = false;
			quote(s, e.getKey());
			s.append(":{\"v\":");
			if (e.getValue().v == null) {
				s.append("null");
			} else {
				quote(s, e.getValue().v);
			}
			s.append(",\"at\":").append(e.getValue().at).append('}');
		}
		return s.append("}}").toString();
	}

	static void quote(StringBuilder s, String text) {
		s.append('"');
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '"' || c == '\\') {
				s.append('\\').append(c);
			} else if (c < 0x20 || c > 0x7e) {
				s.append(String.format("\\u%04x", (int) c));
			} else {
				s.append(c);
			}
		}
		s.append('"');
	}

	// ----------------------------------------------------------------------------- files

	private static File stateFile() {
		return new File(SettingsProfiles.root(), STATE_FILE);
	}

	private static File hashFile() {
		return new File(SettingsProfiles.root(), HASH_FILE);
	}

	/** What a gone unit is remembered as. */
	static final String GONE = "-";

	static String hash(String value) {
		if (value == null) {
			return GONE;
		}
		try {
			byte[] d = MessageDigest.getInstance("SHA-256").digest(value.getBytes(UTF8));
			StringBuilder s = new StringBuilder();
			for (int i = 0; i < 10; i++) {
				s.append(String.format("%02x", d[i] & 0xff));
			}
			return s.toString();
		} catch (Exception impossible) {
			return Integer.toHexString(value.hashCode());
		}
	}

	private static String fingerprint(String token) {
		return token.length() == 0 ? "" : hash("dp-sync:" + token).substring(0, 12);
	}

	static Map<String, String> readHashes() {
		Properties p = readProps(hashFile());
		Map<String, String> out = new TreeMap<String, String>();
		for (String key : p.stringPropertyNames()) {
			out.put(key, p.getProperty(key));
		}
		return out;
	}

	static void writeHashes(Map<String, String> hashes) {
		Properties p = new Properties();
		for (Map.Entry<String, String> e : hashes.entrySet()) {
			p.setProperty(e.getKey(), e.getValue());
		}
		writeProps(hashFile(), p);
	}

	/**
	 * What this session remembers, forgotten - not the files. For tests, which play two computers
	 * in one process by pointing user.home and the cache folder somewhere else.
	 */
	static synchronized void resetSession() {
		lastSynced = 0L;
		status = NEVER;
		signedOut = false;
	}

	private static Properties readProps(File file) {
		Properties p = new Properties();
		InputStream in = null;
		try {
			if (file.isFile()) {
				in = new FileInputStream(file);
				p.load(in);
			}
		} catch (Exception ignored) {
		} finally {
			close(in);
		}
		return p;
	}

	private static void writeProps(File file, Properties p) {
		try {
			File dir = file.getAbsoluteFile().getParentFile();
			if (!dir.isDirectory() && !dir.mkdirs()) {
				return;
			}
			ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			p.store(bytes, "Death Plateau settings sync - this computer only, never sent");
			lostcity.AtomicFile.write(file, bytes.toByteArray(), false);
		} catch (Exception unwritable) {
			DevLog.log("SYNC", "could not write " + file.getName(), unwritable);
		}
	}

	/** A file's bytes as one char each, so what is written back is the same bytes. */
	static String read(File file) {
		InputStream in = null;
		try {
			in = new FileInputStream(file);
			return new String(readAll(in, 8 * 1024 * 1024), BYTES);
		} catch (Exception unreadable) {
			return null;
		} finally {
			close(in);
		}
	}

	static void write(File file, String text) {
		try {
			lostcity.AtomicFile.write(file, text.getBytes(BYTES), false);
		} catch (Exception unwritable) {
			DevLog.log("SYNC", "could not write " + file.getName(), unwritable);
		}
	}

	private static byte[] readAll(InputStream in, int max) throws java.io.IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] buf = new byte[8192];
		int n;
		while ((n = in.read(buf)) > 0) {
			out.write(buf, 0, n);
			if (out.size() > max) {
				throw new java.io.IOException("too large");
			}
		}
		return out.toByteArray();
	}

	private static boolean same(String a, String b) {
		return a == null ? b == null : a.equals(b);
	}

	private static void close(java.io.Closeable c) {
		try {
			if (c != null) {
				c.close();
			}
		} catch (Exception ignored) {
		}
	}
}
