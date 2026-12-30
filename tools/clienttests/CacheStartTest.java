import java.io.File;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Properties;
import java.util.prefs.AbstractPreferences;
import java.util.prefs.Preferences;
import java.util.prefs.PreferencesFactory;

import jagex2.client.Client;
import sign.signlink;

/**
 * The client starts with its file store, or says why not. Run by run_cachestarttest.py, one case a
 * process: Client.load runs once in a process, and so does everything signlink keeps static.
 *
 * The real signlink.startpriv, then the real Client.load as far as its first download, which is the
 * first thing after the one look it takes at signlink.cache_dat.
 */
public class CacheStartTest extends Client {

	static int fails = 0;

	/** What load() had when it went for its first download. */
	static boolean loaded = false;
	static int streams = 0;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok    " : "FAIL  ") + what);
		if (!ok) {
			fails++;
		}
	}

	// No window: load() draws its progress and asks which site it came from before it opens the store.
	public void drawProgress(int percent, String message) {
	}

	public String getHost(int arg0) {
		return "127.0.0.1";
	}

	public void getJagCrc() {
		loaded = true;
		for (int i = 0; i < 5; i++) {
			if (this.fileStreams[i] != null) {
				streams++;
			}
		}
		throw new RuntimeException("far enough");
	}

	/** Holds up the first look for the cache folder, which is the first thing signlink's thread does. */
	static class SlowProperties extends Properties {
		private boolean waited;
		private final long ms;

		SlowProperties(long ms) {
			this.ms = ms;
		}

		public String getProperty(String key) {
			if ("lostcity.cachedir".equals(key) && !this.waited) {
				this.waited = true;
				CacheStartTest.sleep(this.ms);
			}
			return super.getProperty(key);
		}
	}

	/** Preferences that take three seconds to open and keep nothing: never the real ones. */
	public static class SlowPreferences implements PreferencesFactory {
		private static Preferences root;

		public synchronized Preferences userRoot() {
			if (root == null) {
				CacheStartTest.sleep(3000L);
				root = new Memory(null, "");
			}
			return root;
		}

		public Preferences systemRoot() {
			return this.userRoot();
		}
	}

	static class Memory extends AbstractPreferences {
		private final Properties values = new Properties();

		Memory(AbstractPreferences parent, String name) {
			super(parent, name);
		}

		protected void putSpi(String key, String value) {
			this.values.setProperty(key, value);
		}

		protected String getSpi(String key) {
			return this.values.getProperty(key);
		}

		protected void removeSpi(String key) {
			this.values.remove(key);
		}

		protected void removeNodeSpi() {
		}

		protected String[] keysSpi() {
			return this.values.stringPropertyNames().toArray(new String[0]);
		}

		protected String[] childrenNamesSpi() {
			return new String[0];
		}

		protected AbstractPreferences childSpi(String name) {
			return new Memory(this, name);
		}

		protected void syncSpi() {
		}

		protected void flushSpi() {
		}
	}

	static void sleep(long ms) {
		try {
			Thread.sleep(ms);
		} catch (InterruptedException ignore) {
		}
	}

	static void slowFolder(long ms) {
		Properties slow = new SlowProperties(ms);
		slow.putAll(System.getProperties());
		System.setProperties(slow);
	}

	/** startpriv, then load(): how long startpriv took. */
	static long startUp() throws Exception {
		long began = System.nanoTime();
		signlink.startpriv(InetAddress.getLocalHost());
		long took = (System.nanoTime() - began) / 1000000L;
		new CacheStartTest().load();
		check(loaded, "load() got as far as its first download");
		return took;
	}

	public static void main(String[] args) {
		try {
			run(args[0], new File(System.getProperty("lostcity.cachedir")));
		} catch (Throwable broken) {
			broken.printStackTrace();
			System.out.println("FAIL  the test itself fell over: " + broken);
			fails++;
		}
		System.out.flush();
		Runtime.getRuntime().halt(fails == 0 ? 0 : 1);
	}

	static void run(String name, File cache) throws Exception {
		if (name.equals("slow")) {
			slowFolder(1500L);
			startUp();
			check(streams == 5, "a cache folder that takes 1.5s to answer still gives a store (" + streams + " of 5 archives)");
		} else if (name.equals("uid")) {
			long took = startUp();
			check(streams == 5, "a machine id that takes 3s to read does not cost the store (" + streams + " of 5 archives)");
			check(took < 2500L, "and start-up does not wait for it (" + took + "ms)");
		} else if (name.equals("nodat")) {
			new File(cache, "main_file_cache.dat").mkdirs();
			long took = startUp();
			check(streams == 0, "a cache file that cannot be opened gives no store");
			check(took < 5000L, "and start-up goes on at once (" + took + "ms)");
		} else if (name.equals("noidx")) {
			new File(cache, "main_file_cache.idx3").mkdirs();
			startUp();
			check(streams == 0, "one index that cannot be opened gives no store, not four fifths of one (" + streams + " of 5 archives)");
		} else if (name.equals("hang")) {
			signlink.cachewait = 1000L;
			slowFolder(60000L);
			long took = startUp();
			check(streams == 0, "a disk that never answers gives no store");
			check(took < 10000L, "and start-up gives up on it (" + took + "ms)");
		} else if (name.equals("again")) {
			// The first thread has to stop, and the second to have opened the files, for this to come back.
			signlink.startpriv(InetAddress.getLocalHost());
			slowFolder(1500L);
			startUp();
			check(streams == 5, "started a second time, it waits again (" + streams + " of 5 archives)");
			ServerSocket server = new ServerSocket(0, 1, InetAddress.getLocalHost());
			Socket socket = signlink.opensocket(server.getLocalPort());
			check(socket.isConnected(), "and its thread answers requests");
			socket.close();
			server.close();
		} else {
			check(false, "unknown case " + name);
		}
	}
}
