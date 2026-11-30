package lostcity;

/**
 * The launcher's memory for a 32-bit Java (Launcher.heapFlag, javaAccepts): see run_launcherheaptest.py.
 * In package lostcity because the methods are package-private.
 */
public class LauncherHeapTest {

	static int ok;
	static int bad;

	public static void main(String[] args) {
		check("a 64-bit Java gets nothing added (it already has a quarter of the machine)",
			Launcher.heapFlag(false, mb -> true) == null, "");
		check("a 32-bit Java that starts with a gigabyte gets a gigabyte",
			"-Xmx1024m".equals(Launcher.heapFlag(true, mb -> true)), String.valueOf(Launcher.heapFlag(true, mb -> true)));
		check("one that cannot reserve a gigabyte gets the most it can (768 MB)",
			"-Xmx768m".equals(Launcher.heapFlag(true, mb -> mb <= 768)), "");
		check("and one that starts with none of them starts as it always has, with nothing added",
			Launcher.heapFlag(true, mb -> false) == null, "");
		check("never less than 512 MB is asked for: the default 256 is what ran out",
			"-Xmx512m".equals(Launcher.heapFlag(true, mb -> mb == 512)) && Launcher.heapFlag(true, mb -> mb < 512) == null, "");
		// and the real try, against the Java this runs on: 512 MB starts anywhere this test runs
		check("a real Java starts with -Xmx512m, and refuses an impossible size (2 PB, past any address space)",
			Launcher.javaAccepts(512) && !Launcher.javaAccepts(Integer.MAX_VALUE), "");
		java.util.List<String> cmd = Launcher.javaCommand("-Xmx768m");
		check("the chosen size goes on the game's command line, straight after the Java", cmd.size() == 2 && "-Xmx768m".equals(cmd.get(1)),
			cmd.toString());
		check("and with none, nothing does", Launcher.javaCommand(null).size() == 1, "");
		System.out.println(ok + " ok, " + bad + " FAIL");
		System.exit(bad == 0 ? 0 : 1);
	}

	static void check(String what, boolean pass, String detail) {
		if (pass) {
			ok++;
			System.out.println("ok    " + what);
		} else {
			bad++;
			System.out.println("FAIL  " + what + (detail.isEmpty() ? "" : " (" + detail + ")"));
		}
	}
}
