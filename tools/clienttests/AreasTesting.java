/*
 * What the Areas round's four suites share - BarrowsTest, GodWarsTest, RandomEventsTest, PohTest:
 * the ok/FAIL lines, a client with nothing behind it, a font that measures without painting, the
 * generator's --check, and reading a file out of the content. areas_runner.py compiles it beside
 * whichever suite it runs.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginManager;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.PixFont;

final class AreasTesting {

	private AreasTesting() {
	}

	static int fails;
	static int skips;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String why) {
		System.out.println("  skip " + why);
		skips++;
	}

	static void section(String title) {
		System.out.println();
		System.out.println(title);
	}

	/** Prints the tally and exits: 1 for any failure, else 0. */
	static void finish() {
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		System.exit(0);
	}

	// ------------------------------------------------------------------ a client

	static Client client;
	static PluginManager manager;
	static RecordingFont font;
	static int ticks = 1;

	/** A Client logged in with nobody about, and a PluginManager over it with every built-in loaded. */
	static void client() {
		client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		font = new RecordingFont();
		manager = new PluginManager(client, font, font, font);
		manager.reload();
	}

	static PluginManager.Entry entry(String key) {
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (key.equals(e.key)) {
				return e;
			}
		}
		return null;
	}

	static Plugin plugin(PluginManager.Entry e) {
		try {
			java.lang.reflect.Field f = PluginManager.Entry.class.getDeclaredField("plugin");
			f.setAccessible(true);
			return (Plugin) f.get(e);
		} catch (Exception error) {
			throw new RuntimeException(error);
		}
	}

	/** Stands the player on a world tile, in the middle of a scene built round it. */
	static void place(int x, int z, int level) {
		client.sceneBaseTileX = x - 52;
		client.sceneBaseTileZ = z - 52;
		client.currentLevel = level;
		Client.localPlayer.field1157 = 52 * 128 + 64;
		Client.localPlayer.field1158 = 52 * 128 + 64;
	}

	static void tick() {
		manager.onClientTick(ticks++);
		manager.onGameTick();
	}

	/** The newest line in the chatbox: the client shifts its buffer down, newest at 0. */
	static String lastLine() {
		String line = client.messageText[0];
		return line == null ? "" : line;
	}

	// ------------------------------------------------------------------ the content

	/** tools/areas/make_areas.py --check for one table; true when it is up to date. */
	static boolean generator(String only) {
		File content = content();
		try {
			ProcessBuilder pb = new ProcessBuilder(System.getProperty("dp.python", "python3"), "tools/areas/make_areas.py",
				"--check", "--only", only, "--content", content.getAbsolutePath());
			pb.directory(new File(System.getProperty("dp.root", ".")));
			pb.redirectErrorStream(true);
			Process proc = pb.start();
			java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
			byte[] buf = new byte[4096];
			int n;
			while ((n = proc.getInputStream().read(buf)) > 0) {
				out.write(buf, 0, n);
			}
			int code = proc.waitFor();
			System.out.println("       " + new String(out.toByteArray(), "UTF-8").trim());
			return code == 0;
		} catch (Throwable error) {
			System.out.println("       " + error);
			return false;
		}
	}

	static File content() {
		return new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
	}

	static String contentFile(String rel) {
		return read(new File(content(), rel));
	}

	static String engineFile(String rel) {
		return read(new File(System.getProperty("dp.engine", "../Engine-TS"), rel));
	}

	static String repoFile(String rel) {
		return read(new File(System.getProperty("dp.root", "."), rel));
	}

	static String read(File file) {
		try {
			return new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8").replace("\r\n", "\n");
		} catch (Exception missing) {
			return null;
		}
	}

	static int count(String text, String what) {
		int n = 0;
		for (int at = text == null ? -1 : text.indexOf(what); at >= 0; at = text.indexOf(what, at + 1)) {
			n++;
		}
		return n;
	}

	// ------------------------------------------------------------------ the font

	static final class Drawn {

		final int x;
		final int y;
		final int colour;
		final String text;

		Drawn(int x, int y, int colour, String text) {
			this.x = x;
			this.y = y;
			this.colour = colour;
			this.text = text;
		}
	}

	/** Paints nothing, measures every character as four pixels, and records what was drawn. */
	static final class RecordingFont extends PixFont {

		final List<Drawn> rows = new ArrayList<Drawn>();

		RecordingFont() {
			this.height = 12;
			java.util.Arrays.fill(this.charAdvance, 4);
		}

		public int stringWid(String text) {
			return text == null ? 0 : text.length() * 4;
		}

		public int stringWidTag(String text) {
			return this.stringWid(text);
		}

		public void drawStringTag(int colour, int x, int y, boolean shadow, String text) {
			this.rows.add(new Drawn(x, y, colour, text));
		}

		public void drawString(int x, int colour, int y, String text) {
			this.rows.add(new Drawn(x, y, colour, text));
		}
	}
}
