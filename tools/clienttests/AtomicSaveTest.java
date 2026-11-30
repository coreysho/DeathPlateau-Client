// EVERY SETTINGS FILE IS REPLACED WHOLE, NEVER REWRITTEN IN PLACE (DeathPlateau-Bugs#131). Opening a
// file for writing empties it before a byte of the new contents goes in, so a client or launcher
// closed in between left an empty file and whatever it held was lost - saved logins first, caught on
// coreysho/DeathPlateau-Client#55. Every store now writes beside its file and moves the new one over
// it (lostcity.AtomicFile). This asks, of each store, in a scratch home:
//
//   - a save leaves a DIFFERENT file at the path (a new inode): replaced, not rewritten in place;
//   - nothing half-written is left beside it;
//   - and what was saved is in it.
//
// And of AtomicFile itself: a process killed at random moments while it saves never leaves the
// file empty or half-written, and a secret file is its owner's alone.
//
// Where the filesystem gives files no identity (fileKey is null on Windows) the first check has
// nothing to compare and says so; the rest still run.
//
// Run by tools/clienttests/run_atomicsavetest.py.
import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;

import jagex2.client.DisplaySettings;
import jagex2.client.GroundItemPrefs;
import jagex2.client.MenuSwaps;
import jagex2.client.QolSettings;
import jagex2.client.SettingsProfiles;
import jagex2.client.plugin.hub.HubState;
import lostcity.AtomicFile;

public class AtomicSaveTest {

	static int ok;
	static int bad;
	static File home;

	interface Save {
		void run() throws Exception;
	}

	public static void main(String[] args) throws Exception {
		if (args.length > 0 && args[0].equals("writer")) {
			writer(new File(args[1]), args.length > 2);
			return;
		}
		home = Files.createTempDirectory("dp-atomic").toFile();
		System.setProperty("user.home", home.getAbsolutePath());
		File cache = new File(home, "cache");
		cache.mkdirs();
		System.setProperty("lostcity.cachedir", cache.getAbsolutePath());

		// A profile of its own, so every store's file is under the scratch home.
		String id = SettingsProfiles.create("Atomic", null);
		check(id != null && SettingsProfiles.setActive(id), "a scratch settings profile to save into", "");

		System.out.println("1. each store replaces its file whole");
		store("QoL settings", SettingsProfiles.file("qol_settings.dat"), new Save() {
			public void run() {
				QolSettings.toggle(0);
			}
		}, "version=");
		store("menu swaps", SettingsProfiles.file("qol_swaps.dat"), new Save() {
			int n;

			public void run() {
				MenuSwaps.add("npc", "Banker", "Bank" + (n++ % 2 == 0 ? "" : " "));
			}
		}, "Banker");
		store("ground item rules", SettingsProfiles.file("qol_grounditems.dat"), new Save() {
			int n;

			public void run() {
				GroundItemPrefs.set("Dragon bones", n++ % 2 == 0 ? GroundItemPrefs.HIDE : GroundItemPrefs.HIGHLIGHT);
			}
		}, "Dragon bones");
		final int[] distances = { 35, 45 };
		store("display settings", SettingsProfiles.file("display.properties"), new Save() {
			int n;

			public void run() {
				DisplaySettings.setDrawDistance(distances[n++ % 2]);
			}
		}, "drawdistance=");
		final File plugins = new File(home, "plugins");
		plugins.mkdirs();
		final HubState hub = new HubState(plugins);
		store("the plugin hub's installed versions", new File(plugins, hubFileName()), new Save() {
			int n;

			public void run() {
				hub.record("example", "1." + n++);
			}
		}, "example");
		final Method signIn = Class.forName("lostcity.DiscordSignIn").getDeclaredMethod("save", String.class, List.class);
		signIn.setAccessible(true);
		File discord = discordFile();
		store("the launcher's Discord sign-in", discord, new Save() {
			int n;

			public void run() throws Exception {
				signIn.invoke(null, "token-" + n++, new ArrayList<String>(Arrays.asList("Zezima")));
			}
		}, "Zezima");
		ownerOnly("the launcher's Discord sign-in", discord);

		// A NEW PROFILE COPIED FROM ANOTHER: its files are put in place whole too.
		String copy = SettingsProfiles.create("Atomic copy", id);
		File copied = copy == null ? null : new File(SettingsProfiles.file("qol_settings.dat").getParentFile().getParentFile(), copy);
		check(copy != null && copied != null && new File(copied, "qol_settings.dat").isFile() && leftovers(copied).isEmpty(),
			"a profile copied from another gets its files whole, with nothing half-written beside them",
			copied == null ? "" : "left: " + leftovers(copied));

		System.out.println();
		System.out.println("2. AtomicFile, killed while it saves");
		killed(false);
		killed(true);
		File secret = new File(home, "secret.properties");
		AtomicFile.write(secret, "x=1\n".getBytes(StandardCharsets.UTF_8), true);
		ownerOnly("a secret file", secret);

		System.out.println();
		System.out.println(ok + " ok, " + bad + " FAIL");
		System.exit(bad == 0 ? 0 : 1);
	}

	/** Two saves; the second must replace the first's file, leave nothing beside it, and say `want`. */
	static void store(String name, File file, Save save, String want) {
		try {
			save.run();
			Object before = key(file);
			save.run();
			Object after = key(file);
			String text = file.isFile() ? new String(Files.readAllBytes(file.toPath()), StandardCharsets.ISO_8859_1) : "";
			if (before != null && after != null) {
				check(!before.equals(after), name + ": a save replaces the file whole, never rewrites it in place", before + " -> " + after);
			} else {
				System.out.println("  --    " + name + ": no file identity here to compare (" + file + ")");
			}
			check(leftovers(file.getParentFile()).isEmpty(), name + ": nothing half-written is left beside it",
				"left: " + leftovers(file.getParentFile()));
			check(text.contains(want), name + ": and the file holds what was saved", "the file is " + text.length() + " bytes");
		} catch (Throwable e) {
			check(false, name + ": saves", e.toString());
		}
	}

	static Object key(File f) throws Exception {
		return f.isFile() ? Files.readAttributes(f.toPath(), BasicFileAttributes.class).fileKey() : null;
	}

	static List<String> leftovers(File dir) {
		List<String> left = new ArrayList<String>();
		File[] files = dir == null ? null : dir.listFiles();
		if (files != null) {
			for (File f : files) {
				if (f.getName().endsWith(".tmp")) {
					left.add(f.getName());
				}
			}
		}
		return left;
	}

	static void ownerOnly(String name, File f) {
		try {
			Set<PosixFilePermission> perms = Files.getPosixFilePermissions(f.toPath());
			boolean others = perms.contains(PosixFilePermission.GROUP_READ) || perms.contains(PosixFilePermission.OTHERS_READ)
				|| perms.contains(PosixFilePermission.GROUP_WRITE) || perms.contains(PosixFilePermission.OTHERS_WRITE);
			check(!others, name + ": readable by its owner alone", perms.toString());
		} catch (UnsupportedOperationException noPosix) {
			System.out.println("  --    " + name + ": no POSIX permissions on this filesystem to check");
		} catch (Exception e) {
			check(false, name + ": its permissions can be read", e.toString());
		}
	}

	static String hubFileName() throws Exception {
		java.lang.reflect.Field f = HubState.class.getDeclaredField("FILE_NAME");
		f.setAccessible(true);
		return (String) f.get(null);
	}

	static File discordFile() throws Exception {
		Method m = Class.forName("lostcity.DiscordSignIn").getDeclaredMethod("file");
		m.setAccessible(true);
		return (File) m.invoke(null);
	}

	/** The child side of killed(): saves a file with a numbered line, as fast as it can, until killed. */
	static void writer(File target, boolean secret) throws Exception {
		StringBuilder body = new StringBuilder();
		for (int i = 0; i < 200; i++) {
			body.append("padding.").append(i).append("=the rest of a settings file\n");
		}
		// "writing" only once the first save is done: a kill before it finds no file at all, which is
		// right (nothing was ever saved) and not what this asks about - a file that was there must stay
		// whole. A secret's save syncs to the disk, slow enough on a busy machine for the first kill to
		// land before it.
		AtomicFile.write(target, ("count=0\n" + body + "end=yes\n").getBytes(StandardCharsets.UTF_8), secret);
		System.out.println("writing");
		System.out.flush();
		for (int n = 1;; n++) {
			AtomicFile.write(target, ("count=" + n + "\n" + body + "end=yes\n").getBytes(StandardCharsets.UTF_8), secret);
		}
	}

	/**
	 * KILLED MID-SAVE, 25 times at random moments. The file must be there each time, whole: its first
	 * line and its last, which an emptied or half-written file would not have.
	 */
	static void killed(boolean secret) {
		File dir = new File(home, "killed-" + secret);
		dir.mkdirs();
		File target = new File(dir, "settings.properties");
		String java = new File(new File(System.getProperty("java.home"), "bin"), "java").getAbsolutePath();
		Random random = new Random(131);
		int kills = 0, whole = 0;
		String broke = null;
		for (int i = 0; i < 25; i++) {
			Process child = null;
			try {
				List<String> cmd = new ArrayList<String>(Arrays.asList(java, "-cp", System.getProperty("java.class.path"),
					"AtomicSaveTest", "writer", target.getAbsolutePath()));
				if (secret) {
					cmd.add("secret");
				}
				child = new ProcessBuilder(cmd).redirectErrorStream(true).start();
				java.io.InputStream from = child.getInputStream();
				while (from.read() != '\n') {
					// until it says it is writing
				}
				Thread.sleep(20 + random.nextInt(150));
			} catch (Exception e) {
				check(false, "the writer starts", e.toString());
				return;
			} finally {
				if (child != null) {
					child.destroyForcibly();
					try {
						child.waitFor();
					} catch (InterruptedException ignored) {
					}
				}
			}
			kills++;
			try {
				String text = target.isFile() ? new String(Files.readAllBytes(target.toPath()), StandardCharsets.UTF_8) : "";
				if (text.startsWith("count=") && text.endsWith("end=yes\n")) {
					whole++;
				} else if (broke == null) {
					broke = "after kill " + kills + " the file is " + text.length() + " bytes";
				}
			} catch (Exception e) {
				if (broke == null) {
					broke = e.toString();
				}
			}
		}
		check(whole == kills, "killed " + kills + " times while saving" + (secret ? " a secret" : "") + ", the file is whole every time ("
			+ whole + ")", broke == null ? "" : broke);
	}

	static void check(boolean pass, String what, String detail) {
		if (pass) {
			ok++;
			System.out.println("ok    " + what);
		} else {
			bad++;
			System.out.println("FAIL  " + what + (detail == null || detail.isEmpty() ? "" : "   " + detail));
		}
	}
}
