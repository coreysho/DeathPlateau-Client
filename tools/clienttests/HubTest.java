// Driven by tools/clienttests/run_hubtest.py.
//
// The hub downloads code and puts it where the client will run it, so this drives the real
// HubClient against a real HTTP server on localhost - a real index, real jars, real downloads -
// rather than a mock of one. What it is mostly checking is the refusals: the entry that would
// write outside the plugins folder, the url that is not http, the jar that does not match its
// checksum, the download that is not a jar at all. Those are the paths nobody exercises by
// clicking Install on something that works.
package jagex2.client.plugin.hub;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.List;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

public class HubTest {

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static byte[] goodJar;
	static byte[] notAJar = "this is not a jar".getBytes();
	static String goodSha;

	public static void main(String[] args) throws Exception {
		File dir = new File(args[0]);
		goodJar = java.nio.file.Files.readAllBytes(new File(args[1]).toPath());
		goodSha = sha256(goodJar);

		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		serve(server, "/plugin.jar", "application/java-archive", goodJar);
		serve(server, "/broken.jar", "application/java-archive", notAJar);
		server.start();
		String base = "http://127.0.0.1:" + server.getAddress().getPort();

		// EVERYTHING IN A try/finally, AND THE EXIT IS NOT OPTIONAL. HttpServer's dispatcher is
		// a non-daemon thread, so a section that throws before stop() leaves the JVM alive with
		// nothing to do - the test does not fail, it HANGS, forever, and a mutation run waiting
		// on it waits all night. That happened: twenty minutes of a wedged JVM, found only by
		// looking at the process list. A test that cannot fail cleanly is not a test.
		try {
			System.out.println("1. reading the index");
			indexTests(base);
			System.out.println();
			System.out.println("2. installing");
			installTests(base, dir);
			System.out.println();
			System.out.println("3. refusing what it should");
			refusalTests(base, dir);
			System.out.println();
			System.out.println("4. the client API level an entry asks for");
			apiLevelTests(base);
			System.out.println();
			System.out.println("5. phones: the phone build, and loading it as dex");
			phoneTests(server, base, new File(dir, "phone"));
		} catch (Throwable error) {
			// Printed as a FAIL so a mutation run sees a named check rather than a bare exit
			// code, which it is right to distrust.
			System.out.println("FAIL   the suite threw rather than finishing: " + error);
			error.printStackTrace(System.out);
			fails++;
		} finally {
			server.stop(0);
		}

		System.out.println();
		System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
		System.exit(fails == 0 ? 0 : 1);
	}

	// ---------------------------------------------------------------- 1

	static void indexTests(String base) {
		HubIndex index = HubIndex.parse("{\"plugins\":[" + entry("good", base + "/plugin.jar", goodSha) + "]}");
		check(index.getEntries().size() == 1, "an index with one plugin reads one plugin");
		HubEntry entry = index.getEntries().get(0);
		check(entry.id.equals("good") && entry.name.equals("Good") && entry.version.equals("1.0"),
			"...with its fields");

		// The shape someone writes by hand the first time.
		check(HubIndex.parse("[" + entry("good", base + "/plugin.jar", "") + "]").getEntries().size() == 1,
			"a bare array is accepted as well as a plugins object");

		// Every one of these must be dropped, and the good one beside it must survive.
		String[][] bad = {
			{ "../../evil", "an id that climbs out of the folder" },
			{ "has space", "an id with a space in it" },
			{ "dots.in.id", "an id with dots in it" },
		};
		for (int i = 0; i < bad.length; i++) {
			HubIndex mixed = HubIndex.parse("[" + entry(bad[i][0], base + "/plugin.jar", "") + ","
				+ entry("good", base + "/plugin.jar", "") + "]");
			check(mixed.getEntries().size() == 1 && mixed.byId("good") != null, bad[i][1] + " is dropped");
		}

		HubIndex scheme = HubIndex.parse("[" + entry("local", "file:///etc/passwd", "") + ","
			+ entry("good", base + "/plugin.jar", "") + "]");
		check(scheme.getEntries().size() == 1 && scheme.byId("good") != null,
			"a url that is not http or https is dropped");

		HubIndex dupes = HubIndex.parse("[" + entry("good", base + "/plugin.jar", "") + ","
			+ entry("good", base + "/broken.jar", "") + "]");
		check(dupes.getEntries().size() == 1, "a duplicate id is dropped, not guessed at");

		boolean threw = false;
		try {
			HubIndex.parse("{\"plugins\": [ {\"id\": }");
		} catch (RuntimeException error) {
			threw = true;
		}
		check(threw, "malformed JSON throws rather than returning something wrong");

		// A hostile index must not be able to run the parser out of stack.
		StringBuilder deep = new StringBuilder();
		for (int i = 0; i < 2000; i++) {
			deep.append('[');
		}
		threw = false;
		try {
			HubIndex.parse(deep.toString());
		} catch (RuntimeException error) {
			threw = true;
		}
		check(threw, "an index nested 2000 deep is refused, not a stack overflow");
	}

	// ---------------------------------------------------------------- 2

	static void installTests(String base, File dir) throws Exception {
		HubState state = new HubState(dir);
		HubEntry entry = one(entry("good", base + "/plugin.jar", goodSha));

		check(state.installedVersion(dir, "good") == null, "nothing is installed to begin with");

		final long[] seen = new long[2];
		HubClient.install(entry, dir, state, new HubClient.Progress() {

			public void onProgress(long done, long total) {
				seen[0] = done;
				seen[1] = total;
			}
		});

		File jar = new File(dir, "good.jar");
		check(jar.isFile(), "the jar lands in the plugins folder");
		check(jar.length() == goodJar.length, "...whole (" + jar.length() + " of " + goodJar.length + " bytes)");
		check(seen[0] == goodJar.length, "...and progress was reported to the end");
		check("1.0".equals(state.installedVersion(dir, "good")), "the version is recorded");

		// A new HubState over the same folder is what a restart does.
		check("1.0".equals(new HubState(dir).installedVersion(dir, "good")),
			"and the record survives a restart");

		// The jar is loadable as a plugin: the whole point of installing it.
		List<jagex2.client.plugin.PluginLoader.Found> found = jagex2.client.plugin.PluginLoader.scan(dir);
		check(found.size() >= 1, "the installed jar loads as a plugin (" + found.size() + " found)");

		HubClient.remove("good", dir, state);
		check(!jar.isFile(), "removing deletes the jar");
		check(state.installedVersion(dir, "good") == null, "...and forgets the version");

		// A hand-deleted jar must not keep reading as installed.
		HubClient.install(entry, dir, state, null);
		new File(dir, "good.jar").delete();
		check(state.installedVersion(dir, "good") == null,
			"a jar deleted by hand reads as not installed");
	}

	// ---------------------------------------------------------------- 3

	static void refusalTests(String base, File dir) {
		HubState state = new HubState(dir);

		// The checksum is the one thing standing between the index and whatever answered the url.
		String wrong = "0000000000000000000000000000000000000000000000000000000000000000";
		check(!installs(one(entry("mismatch", base + "/plugin.jar", wrong)), dir, state),
			"a jar that does not match its checksum is refused");
		check(!new File(dir, "mismatch.jar").isFile(), "...and is not left on disk");

		check(!installs(one(entry("broken", base + "/broken.jar", "")), dir, state),
			"a download that is not a jar is refused");
		check(!new File(dir, "broken.jar").isFile(), "...and is not left on disk");

		check(!installs(one(entry("missing", base + "/nothing.jar", "")), dir, state),
			"a url that 404s is refused");

		boolean threw = false;
		try {
			HubClient.remove("../../client", dir, state);
		} catch (IOException error) {
			threw = true;
		}
		check(threw, "remove refuses an id that is not an id");

		threw = false;
		try {
			HubClient.fetchIndex("file:///etc/passwd");
		} catch (IOException error) {
			threw = true;
		}
		check(threw, "fetching an index refuses a non-http url");

		// An install that fails must leave a working plugin working.
		try {
			HubClient.install(one(entry("keep", base + "/plugin.jar", goodSha)), dir, state, null);
			long before = new File(dir, "keep.jar").length();
			installs(one(entry("keep", base + "/broken.jar", "")), dir, state);
			File kept = new File(dir, "keep.jar");
			check(kept.isFile() && kept.length() == before,
				"a failed update leaves the installed version untouched");
		} catch (IOException error) {
			check(false, "a failed update leaves the installed version untouched (" + error + ")");
		}
	}

	// ---------------------------------------------------------------- plumbing

	static boolean installs(HubEntry entry, File dir, HubState state) {
		try {
			HubClient.install(entry, dir, state, null);
			return true;
		} catch (IOException error) {
			return false;
		}
	}

	static HubEntry one(String json) {
		return HubIndex.parse("[" + json + "]").getEntries().get(0);
	}

	static String entry(String id, String url, String sha) {
		return "{\"id\":\"" + id + "\",\"name\":\"" + Character.toUpperCase(id.charAt(0)) + id.substring(1)
			+ "\",\"author\":\"Tester\",\"version\":\"1.0\",\"description\":\"A plugin\",\"url\":\"" + url
			+ "\"" + (sha.length() > 0 ? ",\"sha256\":\"" + sha + "\"" : "") + "}";
	}

	/** The same entry with a clientApi on it. */
	static String entry(String id, String url, String sha, int clientApi) {
		String base = entry(id, url, sha);
		return base.substring(0, base.length() - 1) + ",\"clientApi\":" + clientApi + "}";
	}

	// ---------------------------------------------------------------- 4

	/**
	 * What the index's clientApi does. This is the gate that keeps a jar built against a newer
	 * client off an older client's disk, so the thing being checked is not just that the number
	 * parses - it is that needsNewerClient() answers no for everything this client can run and
	 * yes for the first level it cannot.
	 */
	static void apiLevelTests(String base) {
		int level = jagex2.client.plugin.PluginApi.LEVEL;

		HubEntry says = one(entry("good", base + "/plugin.jar", "", level));
		check(says.clientApi == level, "an entry's clientApi is read off the index (" + says.clientApi + ")");
		check(!says.needsNewerClient(), "...and one asking for exactly this client's level is offered");

		HubEntry quiet = one(entry("good", base + "/plugin.jar", ""));
		check(quiet.clientApi == 0, "an entry with no clientApi reads as 0, not as a refusal");
		check(!quiet.needsNewerClient(), "...and is offered, the way every pre-levels plugin must be");

		HubEntry old = one(entry("good", base + "/plugin.jar", "", 1));
		check(!old.needsNewerClient(), "an entry asking for level 1 runs on this client");

		// Checked on the INDEX, not on an entry fished out of it: the failure worth catching here
		// is the entry being dropped altogether, and one() would throw on an empty list rather
		// than say so. A test that only crashes is a test that names nothing.
		HubIndex ahead = HubIndex.parse("[" + entry("good", base + "/plugin.jar", "", level + 1) + "]");
		check(ahead.getEntries().size() == 1,
			"a too-new entry is still LISTED, so the player can see what it needs ("
				+ ahead.getEntries().size() + " of 1)");
		if (ahead.getEntries().size() == 1) {
			HubEntry future = ahead.getEntries().get(0);
			check(future.needsNewerClient(),
				"...and asking for one level past this client is NOT offered");
			check(future.isUsable(), "...while still being a usable entry in every other way");
		}

		// The number comes off the network, so neither of these may become "supported".
		HubEntry silly = one(entry("good", base + "/plugin.jar", "", 9999));
		check(silly.needsNewerClient(), "an absurd clientApi is refused, not believed");

		HubIndex negative = HubIndex.parse("[" + entry("good", base + "/plugin.jar", "", -5) + "]");
		HubEntry under = negative.getEntries().get(0);
		check(under.clientApi == 0 && !under.needsNewerClient(),
			"a negative clientApi reads as \"does not say\" (" + under.clientApi + ")");

		// A string where a number belongs is the commonest hand-editing mistake. It must read as
		// "does not say" rather than taking the entry out of the index.
		HubIndex texty = HubIndex.parse("[{\"id\":\"good\",\"name\":\"Good\",\"url\":\""
			+ base + "/plugin.jar\",\"clientApi\":\"two\"}]");
		check(texty.getEntries().size() == 1 && texty.getEntries().get(0).clientApi == 0,
			"a clientApi that is not a number reads as 0 and keeps the entry");
	}

	// ---------------------------------------------------------------- 5

	/**
	 * The Android app (DeathPlateau-Bugs#220). There the hub downloads an entry's PHONE BUILD -
	 * androidUrl, checked against androidSha256 - and the loader hands each jar to Android's dex
	 * class loader, after making the file read-only as Android 14 demands. This JVM has no dex
	 * loader, so FakeDexLoader stands in for it: it records how it was called and reads the class
	 * files a test "phone build" carries beside its placeholder classes.dex.
	 */
	static void phoneTests(HttpServer server, String base, File dir) throws Exception {
		dir.mkdirs();
		byte[] phoneJar = withDex(goodJar);
		String phoneSha = sha256(phoneJar);
		serve(server, "/phone.jar", "application/java-archive", phoneJar);
		HubState state = new HubState(dir);
		String both = "{\"id\":\"good\",\"name\":\"Good\",\"version\":\"1.0\",\"url\":\"" + base
			+ "/broken.jar\",\"sha256\":\"" + goodSha + "\",\"androidUrl\":\"" + base
			+ "/phone.jar\",\"androidSha256\":\"" + phoneSha.toUpperCase() + "\"}";
		try {
			System.setProperty(jagex2.client.plugin.PluginLoader.PHONE_PROPERTY, "false");
			HubEntry desktop = one(both);
			check(desktop.downloadUrl().equals(base + "/broken.jar") && desktop.downloadSha256().equals(goodSha),
				"a desktop client downloads the desktop jar even where a phone build is offered");
			check(!desktop.notOnPhones(), "...and never reads an entry as phone-less");
			check(!one(entry("good", base + "/plugin.jar", goodSha)).notOnPhones(),
				"an entry with no phone build is offered to desktops as before");

			System.setProperty(jagex2.client.plugin.PluginLoader.PHONE_PROPERTY, "true");
			check(jagex2.client.plugin.PluginLoader.onPhone(), "the app's property makes this a phone");
			HubEntry phone = one(both);
			check(phone.downloadUrl().equals(base + "/phone.jar"), "a phone downloads the phone build");
			check(phone.downloadSha256().equals(phoneSha), "...checked against its own checksum, lower-cased");

			HubIndex plain = HubIndex.parse("[" + entry("good", base + "/plugin.jar", goodSha) + "]");
			check(plain.getEntries().size() == 1 && plain.getEntries().get(0).notOnPhones(),
				"an entry with no phone build is still LISTED on a phone, marked as not for phones");
			boolean refused = false;
			try {
				HubClient.install(plain.getEntries().get(0), dir, state, null);
			} catch (IOException expected) {
				refused = expected.getMessage().indexOf("phone") >= 0;
			}
			check(refused && !new File(dir, "good.jar").exists(),
				"...and installing it is refused rather than fetching a desktop jar a phone cannot load");

			HubIndex local = HubIndex.parse("[{\"id\":\"good\",\"name\":\"Good\",\"url\":\"" + base
				+ "/plugin.jar\",\"androidUrl\":\"file:///etc/passwd\"}]");
			check(local.getEntries().isEmpty(), "a phone build url that is not http or https drops the entry");

			HubClient.install(phone, dir, state, null);
			File jar = new File(dir, "good.jar");
			check(jar.isFile() && java.util.Arrays.equals(java.nio.file.Files.readAllBytes(jar.toPath()), phoneJar),
				"installing on a phone puts the phone build in the folder");

			String wrong = both.replace(phoneSha.toUpperCase(), goodSha);
			refused = false;
			try {
				HubClient.install(one(wrong), dir, state, null);
			} catch (IOException expected) {
				refused = expected.getMessage().indexOf("checksum") >= 0;
			}
			check(refused, "a phone build that does not match androidSha256 is refused");
			check(java.util.Arrays.equals(java.nio.file.Files.readAllBytes(jar.toPath()), phoneJar),
				"...and the one installed before is untouched");

			// ---- loading as dex
			setLoader("dexOverride", Boolean.TRUE);
			setLoader("dexLoaderClass", FakeDexLoader.class.getName());
			FakeDexLoader.paths.clear();
			List<jagex2.client.plugin.PluginLoader.Found> found = jagex2.client.plugin.PluginLoader.scan(dir);
			check(found.size() == 1, "a phone build loads as a plugin through the dex loader (" + found.size() + " found)");
			check(FakeDexLoader.paths.size() == 1 && FakeDexLoader.paths.get(0).equals(jar.getPath()),
				"...which was handed the jar's path");
			check(FakeDexLoader.readOnly, "...after the jar was made read-only, as Android 14 requires");
			check(found.size() == 1 && found.get(0).type.getClassLoader() instanceof FakeDexLoader,
				"...and the plugin class came out of that loader");
			boolean closed = true;
			try {
				jagex2.client.plugin.PluginLoader.close(found.get(0));
			} catch (Throwable error) {
				closed = false;
			}
			check(closed, "closing a dex loader, which has no close, is quietly nothing");

			HubClient.install(phone, dir, state, null);
			check(jar.isFile() && jar.canWrite(), "an update installs over the read-only jar");

			// A desktop jar dropped in by hand: class files a phone cannot load.
			java.nio.file.Files.write(new File(dir, "desktop.jar").toPath(), goodJar);
			FakeDexLoader.paths.clear();
			found = jagex2.client.plugin.PluginLoader.scan(dir);
			check(found.size() == 1 && !FakeDexLoader.paths.contains(new File(dir, "desktop.jar").getPath()),
				"a desktop jar in a phone's folder is skipped, not handed to the dex loader");
			new File(dir, "desktop.jar").delete();

			String desktopAsPhone = both.replace(base + "/phone.jar", base + "/plugin.jar")
				.replace(phoneSha.toUpperCase(), goodSha);
			refused = false;
			try {
				HubClient.install(one(desktopAsPhone), dir, state, null);
			} catch (IOException expected) {
				refused = expected.getMessage().indexOf("phone build") >= 0;
			}
			check(refused, "an index whose phone build is really a desktop jar is refused on a phone");

			jar.setReadOnly();
			HubClient.remove("good", dir, state);
			check(!jar.exists(), "removing deletes a read-only phone build");
		} finally {
			System.clearProperty(jagex2.client.plugin.PluginLoader.PHONE_PROPERTY);
			setLoader("dexOverride", null);
			setLoader("dexLoaderClass", "dalvik.system.DexClassLoader");
		}
	}

	/** The same jar with a placeholder classes.dex added: what marks a phone build. */
	static byte[] withDex(byte[] jar) throws Exception {
		java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
		java.util.zip.ZipInputStream in = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(jar));
		java.util.zip.ZipOutputStream out = new java.util.zip.ZipOutputStream(bytes);
		for (java.util.zip.ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
			out.putNextEntry(new java.util.zip.ZipEntry(e.getName()));
			byte[] buffer = new byte[8192];
			for (int n; (n = in.read(buffer)) > 0; ) {
				out.write(buffer, 0, n);
			}
			out.closeEntry();
		}
		out.putNextEntry(new java.util.zip.ZipEntry("classes.dex"));
		out.write("dex\n035\0".getBytes("ISO-8859-1"));
		out.closeEntry();
		out.close();
		return bytes.toByteArray();
	}

	static void setLoader(String field, Object value) throws Exception {
		java.lang.reflect.Field f = jagex2.client.plugin.PluginLoader.class.getDeclaredField(field);
		f.setAccessible(true);
		f.set(null, value);
	}

	/**
	 * Stands in for dalvik.system.DexClassLoader: the same constructor, and like it no close().
	 * Reads the class files the test's phone build carries, since this JVM cannot run dex.
	 */
	public static final class FakeDexLoader extends ClassLoader {

		static final java.util.List<String> paths = new java.util.ArrayList<String>();
		static boolean readOnly;

		private final String path;

		public FakeDexLoader(String dexPath, String optimizedDirectory, String librarySearchPath, ClassLoader parent) {
			super(parent);
			this.path = dexPath;
			paths.add(dexPath);
			// The permission bits, not canWrite(): a test run as root can write anything.
			try {
				readOnly = !java.nio.file.Files.getPosixFilePermissions(new File(dexPath).toPath())
					.contains(java.nio.file.attribute.PosixFilePermission.OWNER_WRITE);
			} catch (Exception error) {
				readOnly = !new File(dexPath).canWrite();
			}
		}

		protected Class<?> findClass(String name) throws ClassNotFoundException {
			try {
				java.util.jar.JarFile jar = new java.util.jar.JarFile(this.path);
				try {
					java.util.jar.JarEntry e = jar.getJarEntry(name.replace('.', '/') + ".class");
					if (e == null) {
						throw new ClassNotFoundException(name);
					}
					java.io.InputStream in = jar.getInputStream(e);
					java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
					byte[] buffer = new byte[8192];
					for (int n; (n = in.read(buffer)) > 0; ) {
						out.write(buffer, 0, n);
					}
					byte[] data = out.toByteArray();
					return defineClass(name, data, 0, data.length);
				} finally {
					jar.close();
				}
			} catch (IOException error) {
				throw new ClassNotFoundException(name, error);
			}
		}
	}

	static void serve(HttpServer server, String path, final String type, final byte[] body) {
		server.createContext(path, new HttpHandler() {

			public void handle(HttpExchange exchange) throws IOException {
				exchange.getResponseHeaders().add("Content-Type", type);
				exchange.sendResponseHeaders(200, body.length);
				OutputStream out = exchange.getResponseBody();
				out.write(body);
				out.close();
			}
		});
	}

	static String sha256(byte[] bytes) throws Exception {
		byte[] hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < hash.length; i++) {
			out.append(Character.forDigit((hash[i] & 0xFF) >> 4, 16));
			out.append(Character.forDigit(hash[i] & 15, 16));
		}
		return out.toString();
	}
}
