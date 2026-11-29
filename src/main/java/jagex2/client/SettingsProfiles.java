package jagex2.client;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import jagex2.jstring.JString;

/**
 * Named settings profiles, like RuneLite's: each one holds every setting the client keeps - which
 * plugins are on and each one's settings, DP settings, Menu Swapper's swaps, the ground item lists
 * and Display - and a profile can be linked to an account so it loads when that account logs in.
 * DeathPlateau-Bugs#129.
 *
 * NOT "profiles". LoginProfiles already has that name and that file (profiles.properties): the
 * login screen's saved accounts. These are settings, and are kept apart from them.
 *
 * THE DEFAULT PROFILE IS THE FILES AS THEY ALWAYS WERE. Every store asks file(name) for its path,
 * and while Default is active that is exactly the path it used before profiles existed. So nothing
 * is migrated, a client that has never made a second profile reads and writes what it always did,
 * and an older client run after this one still finds its settings, current. Only the profiles a
 * player makes get folders of their own, under root().
 *
 * WHERE root() IS. Beside the client's cache when the page or a test names one (lostcity.cachedir -
 * in a browser that is the one place that persists, and a test's run stays its own), and otherwise
 * ~/.deathplateau/settings-profiles, beside display.properties.
 *
 * NOTHING HERE MAY THROW. A missing, unreadable or hand-broken index is the Default profile and no
 * links: settings files are never a reason to fail to start a game.
 */
public final class SettingsProfiles {

	/** The profile that is the pre-profile files. Always there, never deleted. */
	public static final String DEFAULT_ID = "default";

	/** The files a profile holds, by the name each store uses for its file. */
	public static final String[] FILES = { "plugins.dat", "qol_settings.dat", "qol_swaps.dat", "qol_grounditems.dat",
		"display.properties" };

	public static final int MAX_NAME = 24;

	private static final String INDEX = "index.properties";

	/** One profile: a stable folder id and the name a player gave it. */
	public static final class Profile {

		public final String id;
		public String name;

		Profile(String id, String name) {
			this.id = id;
			this.name = name;
		}
	}

	private static boolean loaded;
	private static final List<Profile> profiles = new ArrayList<Profile>();
	private static final Map<String, String> links = new LinkedHashMap<String, String>();
	private static String active = DEFAULT_ID;

	private SettingsProfiles() {
	}

	// ----------------------------------------------------------------------------- where files are

	/** The folder profiles and their index live in. */
	public static File root() {
		String given = System.getProperty("lostcity.cachedir");
		if (given != null && given.length() > 0) {
			return new File(given, "settings-profiles");
		}
		return new File(new File(System.getProperty("user.home"), ".deathplateau"), "settings-profiles");
	}

	/** Where a store's file was before profiles, which is where the Default profile keeps it. */
	public static File legacy(String name) {
		if ("display.properties".equals(name)) {
			return new File(new File(System.getProperty("user.home"), ".deathplateau"), name);
		}
		String cache = sign.signlink.findcachedir();
		return new File((cache == null ? "" : cache) + name);
	}

	/** The file a store reads and writes for `name`, in the active profile. */
	public static synchronized File file(String name) {
		ensureLoaded();
		return fileIn(active, name);
	}

	static File fileIn(String id, String name) {
		if (DEFAULT_ID.equals(id)) {
			return legacy(name);
		}
		return new File(new File(root(), id), name);
	}

	// ----------------------------------------------------------------------------- reading

	public static synchronized String activeId() {
		ensureLoaded();
		return active;
	}

	public static synchronized String activeName() {
		ensureLoaded();
		Profile p = find(active);
		return p == null ? "Default" : p.name;
	}

	/** Every profile, Default first, in the order they were made. A copy. */
	public static synchronized List<Profile> list() {
		ensureLoaded();
		List<Profile> copy = new ArrayList<Profile>();
		for (Profile p : profiles) {
			copy.add(new Profile(p.id, p.name));
		}
		return copy;
	}

	/** The accounts linked to a profile, as the client writes names. */
	public static synchronized List<String> linkedAccounts(String id) {
		ensureLoaded();
		List<String> out = new ArrayList<String>();
		for (Map.Entry<String, String> link : links.entrySet()) {
			if (link.getValue().equals(id)) {
				out.add(link.getKey());
			}
		}
		Collections.sort(out);
		return out;
	}

	/** The profile an account is linked to, or null. */
	public static synchronized String profileFor(String account) {
		ensureLoaded();
		String key = safe(account);
		if (key == null) {
			return null;
		}
		String id = links.get(key);
		return id != null && find(id) != null ? id : null;
	}

	/**
	 * One spelling for an account however it was typed - "Lord Fooby", "lord_fooby" and
	 * " LORD FOOBY " are one player - the way the login screen's saved accounts match names.
	 */
	static String safe(String account) {
		if (account == null || account.trim().length() == 0) {
			return null;
		}
		long encoded = JString.toBase37(account.trim());
		if (encoded == 0L) {
			return null;
		}
		return JString.fromBase37(encoded);
	}

	// ----------------------------------------------------------------------------- changing

	/**
	 * Makes a profile and returns its id, or null with nothing changed if the name will not do.
	 * `copyOf` is a profile to start as a copy of, or null for a profile of defaults only.
	 */
	public static synchronized String create(String name, String copyOf) {
		ensureLoaded();
		String clean = cleanName(name);
		if (clean == null || nameTaken(clean, null)) {
			return null;
		}
		String id = nextId();
		File dir = new File(root(), id);
		if (!dir.mkdirs() && !dir.isDirectory()) {
			return null;
		}
		if (copyOf != null && find(copyOf) != null) {
			for (int i = 0; i < FILES.length; i++) {
				copy(fileIn(copyOf, FILES[i]), new File(dir, FILES[i]));
			}
		}
		profiles.add(new Profile(id, clean));
		save();
		return id;
	}

	/** Renames a profile. False, changing nothing, for an empty, over-long or duplicate name. */
	public static synchronized boolean rename(String id, String name) {
		ensureLoaded();
		Profile p = find(id);
		String clean = cleanName(name);
		if (p == null || clean == null || nameTaken(clean, id)) {
			return false;
		}
		p.name = clean;
		save();
		return true;
	}

	/**
	 * Deletes a profile. Refused - false - for Default, which is the pre-profile files, and for the
	 * active profile. The folder is moved to deleted/, never removed, and its links go with it.
	 */
	public static synchronized boolean delete(String id) {
		ensureLoaded();
		Profile p = find(id);
		if (p == null || DEFAULT_ID.equals(id) || id.equals(active)) {
			return false;
		}
		File dir = new File(root(), id);
		File graveyard = new File(root(), "deleted");
		graveyard.mkdirs();
		if (dir.isDirectory() && !dir.renameTo(new File(graveyard, id + "-" + System.currentTimeMillis()))) {
			return false;
		}
		profiles.remove(p);
		for (java.util.Iterator<Map.Entry<String, String>> it = links.entrySet().iterator(); it.hasNext();) {
			if (it.next().getValue().equals(id)) {
				it.remove();
			}
		}
		save();
		return true;
	}

	/**
	 * Makes a profile the active one and remembers it for the next start. Only the profile choice:
	 * reloading the stores is the caller's - PluginManager.switchProfile.
	 */
	public static synchronized boolean setActive(String id) {
		ensureLoaded();
		if (find(id) == null) {
			return false;
		}
		active = id;
		save();
		return true;
	}

	/** Links an account to a profile, moving it off any other. An account has one profile. */
	public static synchronized boolean link(String account, String id) {
		ensureLoaded();
		String key = safe(account);
		if (key == null || find(id) == null) {
			return false;
		}
		links.put(key, id);
		save();
		return true;
	}

	public static synchronized boolean unlink(String account) {
		ensureLoaded();
		String key = safe(account);
		if (key == null || links.remove(key) == null) {
			return false;
		}
		save();
		return true;
	}

	// ----------------------------------------------------------------------------- the index

	private static Profile find(String id) {
		if (id == null) {
			return null;
		}
		for (Profile p : profiles) {
			if (p.id.equals(id)) {
				return p;
			}
		}
		return null;
	}

	static String cleanName(String name) {
		if (name == null) {
			return null;
		}
		String clean = name.trim();
		if (clean.length() == 0 || clean.length() > MAX_NAME) {
			return null;
		}
		for (int i = 0; i < clean.length(); i++) {
			if (Character.isISOControl(clean.charAt(i))) {
				return null;
			}
		}
		return clean;
	}

	private static boolean nameTaken(String name, String except) {
		for (Profile p : profiles) {
			if (!p.id.equals(except) && p.name.equalsIgnoreCase(name)) {
				return true;
			}
		}
		return false;
	}

	private static String nextId() {
		int max = 0;
		for (Profile p : profiles) {
			if (p.id.startsWith("p")) {
				try {
					max = Math.max(max, Integer.parseInt(p.id.substring(1)));
				} catch (NumberFormatException ignored) {
				}
			}
		}
		// Never a number a deleted profile's folder still holds, so deleted/ is never overwritten.
		int n = max + 1;
		while (new File(root(), "p" + n).exists()) {
			n++;
		}
		return "p" + n;
	}

	private static void ensureLoaded() {
		if (!loaded) {
			loaded = true;
			load();
		}
	}

	/** Forgets what was read, so the next call reads the index again. For tests. */
	public static synchronized void forget() {
		loaded = false;
		profiles.clear();
		links.clear();
		active = DEFAULT_ID;
	}

	private static void load() {
		profiles.clear();
		links.clear();
		active = DEFAULT_ID;
		Properties p = new Properties();
		InputStream in = null;
		try {
			File index = new File(root(), INDEX);
			if (index.exists()) {
				in = new FileInputStream(index);
				p.load(in);
			}
		} catch (Exception ignored) {
		} finally {
			close(in);
		}
		profiles.add(new Profile(DEFAULT_ID, nameOr(p.getProperty("name." + DEFAULT_ID), "Default")));
		String order = p.getProperty("order", "");
		String[] ids = order.split(",");
		for (int i = 0; i < ids.length; i++) {
			String id = ids[i].trim();
			if (id.length() == 0 || DEFAULT_ID.equals(id) || find(id) != null || !id.matches("p[0-9]+")) {
				continue;
			}
			profiles.add(new Profile(id, nameOr(p.getProperty("name." + id), id)));
		}
		for (String key : p.stringPropertyNames()) {
			if (key.startsWith("link.")) {
				String id = p.getProperty(key).trim();
				if (find(id) != null) {
					links.put(key.substring(5), id);
				}
			}
		}
		String last = p.getProperty("last", DEFAULT_ID).trim();
		active = find(last) != null ? last : DEFAULT_ID;
	}

	private static String nameOr(String name, String fallback) {
		String clean = cleanName(name);
		return clean == null ? fallback : clean;
	}

	/**
	 * Writes the index whole, to a temporary file moved into place, under a lock on the folder,
	 * so two client windows never leave it half written.
	 */
	private static void save() {
		File dir = root();
		RandomAccessFile lockFile = null;
		FileLock lock = null;
		OutputStream out = null;
		try {
			if (!dir.isDirectory() && !dir.mkdirs()) {
				return;
			}
			lockFile = new RandomAccessFile(new File(dir, ".lock"), "rw");
			try {
				lock = lockFile.getChannel().lock();
			} catch (Exception unlockable) {
				// A filesystem that cannot lock still gets the atomic write below.
			}
			Properties p = new Properties();
			StringBuilder order = new StringBuilder();
			for (Profile profile : profiles) {
				p.setProperty("name." + profile.id, profile.name);
				if (!DEFAULT_ID.equals(profile.id)) {
					order.append(order.length() > 0 ? "," : "").append(profile.id);
				}
			}
			p.setProperty("version", "1");
			p.setProperty("order", order.toString());
			p.setProperty("last", active);
			for (Map.Entry<String, String> link : links.entrySet()) {
				p.setProperty("link." + link.getKey(), link.getValue());
			}
			File tmp = new File(dir, INDEX + ".tmp");
			out = new FileOutputStream(tmp);
			p.store(out, "Death Plateau settings profiles (DeathPlateau-Bugs#129)");
			out.close();
			out = null;
			replace(tmp, new File(dir, INDEX));
		} catch (Exception ignored) {
		} finally {
			close(out);
			try {
				if (lock != null) {
					lock.release();
				}
			} catch (Exception ignored) {
			}
			close(lockFile);
		}
	}

	/** Moves `tmp` over `target`, atomically where the filesystem allows it. */
	public static void replace(File tmp, File target) throws java.io.IOException {
		try {
			java.nio.file.Files.move(tmp.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
				java.nio.file.StandardCopyOption.ATOMIC_MOVE);
		} catch (java.nio.file.AtomicMoveNotSupportedException notAtomic) {
			java.nio.file.Files.move(tmp.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private static void copy(File from, File to) {
		try {
			if (from.isFile()) {
				java.nio.file.Files.copy(from.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (Exception ignored) {
			// A file that would not copy is a profile that starts with that store's defaults.
		}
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
