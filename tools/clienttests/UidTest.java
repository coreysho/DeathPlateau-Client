import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.prefs.Preferences;

/**
 * The machine id survives losing any two of its three copies (DeathPlateau-Bugs#202). Run by
 * run_uidtest.py, which points user.home and java.util.prefs.userRoot at scratch folders, so
 * nothing here touches the real ones.
 */
public class UidTest {

	static int fails = 0;
	static File cacheDir;
	static File homeFile;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok    " : "FAIL  ") + what);
		if (!ok) {
			fails++;
		}
	}

	static Preferences node() {
		return Preferences.userRoot().node("deathplateau");
	}

	static int prefs() {
		return node().getInt("uid", -1);
	}

	static void setPrefs(int v) throws Exception {
		node().putInt("uid", v);
		node().flush();
	}

	static void clearPrefs() throws Exception {
		node().remove("uid");
		node().flush();
	}

	static File cacheFile() {
		return new File(cacheDir, "uid.dat");
	}

	static int read(File f) throws IOException {
		if (!f.isFile() || f.length() < 4) {
			return -1;
		}
		RandomAccessFile in = new RandomAccessFile(f, "r");
		try {
			return in.readInt();
		} finally {
			in.close();
		}
	}

	static void write(File f, int v) throws IOException {
		f.getParentFile().mkdirs();
		DataOutputStream out = new DataOutputStream(new FileOutputStream(f));
		out.writeInt(v);
		out.close();
	}

	static void clearAll() throws Exception {
		cacheFile().delete();
		homeFile.delete();
		clearPrefs();
	}

	static int uid() {
		return sign.signlink.getuid(cacheDir.getPath() + "/");
	}

	static boolean allHold(int stored) throws IOException {
		return prefs() == stored && read(homeFile) == stored && read(cacheFile()) == stored;
	}

	public static void main(String[] args) throws Exception {
		cacheDir = new File(args[0]);
		cacheDir.mkdirs();
		homeFile = new File(new File(System.getProperty("user.home"), ".deathplateau"), "uid.dat");

		System.out.println("1. a new install");
		clearAll();
		int id = uid();
		check(id >= 1 && id <= 99999999, "gets an id in the range it always had, 1 to 99,999,999: " + id);
		check(allHold(id - 1), "and all three copies hold it: the cache, ~/.deathplateau and the preferences");
		check(uid() == id, "the next launch sends the same one");

		System.out.println("2. any two copies lost, the third puts them back");
		cacheFile().delete();
		check(uid() == id && allHold(id - 1), "the cache's uid.dat deleted (or the cache wiped): the same id, and the file is back");
		cacheFile().delete();
		homeFile.delete();
		check(uid() == id && allHold(id - 1), "the cache's and the home folder's both deleted: the same id, from the preferences");
		clearPrefs();
		homeFile.delete();
		check(uid() == id && allHold(id - 1), "the preferences and the home folder's: the same id, from the cache");
		clearPrefs();
		cacheFile().delete();
		check(uid() == id && allHold(id - 1), "the preferences and the cache's: the same id, from the home folder");
		clearAll();
		check(uid() != 0, "all three: a new id, which is the one way left to reset it");

		System.out.println("3. an install that already has an id keeps it");
		clearAll();
		write(cacheFile(), 1234);
		check(uid() == 1235, "the 2004 client's uid.dat alone: the same id is sent as before");
		check(allHold(1234), "...and is copied to the other two");

		System.out.println("4. copies that disagree, or are damaged");
		setPrefs(5);
		write(homeFile, 6);
		write(cacheFile(), 7);
		check(uid() == 6, "the preferences win over the home folder and the cache");
		check(allHold(5), "...and the other two are put right");
		clearAll();
		write(homeFile, -5);
		write(cacheFile(), 42);
		check(uid() == 43 && read(homeFile) == 42, "a home uid.dat out of range is damaged, not an id: the cache's wins and replaces it");
		clearAll();
		write(homeFile, 100000000);
		write(cacheFile(), 42);
		check(uid() == 43 && read(homeFile) == 42, "...and so is one just past the top of the range, which would send an id no client makes");
		clearAll();
		new RandomAccessFile(homeFile, "rw").setLength(2);
		write(cacheFile(), 42);
		check(uid() == 43 && read(homeFile) == 42, "...and one too short to hold an id");
		clearAll();
		setPrefs(100000000);
		write(cacheFile(), 9);
		check(uid() == 10 && prefs() == 9, "a preference out of range is damaged too, and is replaced");

		clearAll();
		System.out.println(fails == 0 ? "\nALL PASS" : "\n" + fails + " FAILED");
		System.exit(fails == 0 ? 0 : 1);
	}
}
