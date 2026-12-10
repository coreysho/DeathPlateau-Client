package deathplateau.tooling;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.objectweb.asm.ClassReader;

/**
 * A HUB PLUGIN, CONVERTED FOR PHONES (DeathPlateau-Bugs#220).
 *
 * A plugin on the hub is a jar of Java class files compiled against the desktop client. A phone
 * cannot load class files at all - Android runs dex - and even as dex, the plugin's calls to
 * java.awt would name classes a phone does not have. So the plugin repository's CI runs this over
 * every jar it publishes and offers the result to phones beside the desktop jar:
 *
 *   1. every class is rewritten by {@link Relocation}, the same rule the APK's client went
 *      through, so the plugin's java.awt.Color is the client's shim Color;
 *   2. every reference is looked up by {@link Linkage} the way a phone will look it up - in
 *      android.jar, the app's shim and the client as the APK carries it. A plugin that reaches
 *      something a phone lacks (a Swing window, a desktop-only part of the client) is refused here,
 *      with what it reaches, rather than shipped to die on the first frame that makes the call;
 *   3. D8 turns the classes into classes.dex;
 *   4. the jar is written reproducibly - sorted entries, one fixed time - with the manifest the
 *      client's loader reads, so the same input always gives the same bytes and the index's
 *      checksum is a claim anyone can check.
 *
 *     java -jar plugin-dexer.jar --android-jar android.jar --d8 d8.jar in.jar out.jar
 *
 * EXIT CODES: 0 converted; 3 this plugin cannot run on a phone (said why - an ordinary answer for a
 * plugin built around a desktop window, and the publisher then offers it to desktops only);
 * 1 anything else (bad arguments, an unreadable jar, D8 failing), which is a real failure.
 *
 * The phone's side of the lookup - the client as the APK carries it, and the app's own classes -
 * is packed into this jar when it is built (android/build.gradle, pluginDexer), from the same
 * build that made the APK. So a dexer from client release N checks a plugin against release N.
 */
public final class PluginDexer {

	/** Where the phone's own classes are packed inside the dexer jar. */
	static final String RESOURCES = "deathplateau/dexer/";

	/** Read by the client's loader: see jagex2.client.plugin.PluginLoader. */
	static final String PLUGIN_CLASS = "Plugin-Class";

	/** Marks a jar as converted, and from what: the checksum of the desktop jar it came from. */
	static final String CONVERTED_FROM = "Dexed-From-Sha256";

	/** The lowest Android the app runs on (android/build.gradle, minSdk). */
	static final int MIN_API = 26;

	public static final int OK = 0;
	public static final int FAILED = 1;
	public static final int NOT_FOR_PHONES = 3;

	/** One fixed time on every entry, so the output is the same bytes on any machine, in any zone. */
	private static final LocalDateTime EPOCH = LocalDateTime.of(1980, 1, 1, 0, 0, 0);

	/** A problem worth one sentence, with the exit code it ends in. */
	static final class Stop extends Exception {

		final int code;

		Stop(int code, String message) {
			super(message);
			this.code = code;
		}
	}

	public static void main(String[] args) {
		try {
			run(args);
			System.exit(OK);
		} catch (Stop stop) {
			System.out.println((stop.code == NOT_FOR_PHONES ? "not for phones: " : "failed: ") + stop.getMessage());
			System.exit(stop.code);
		} catch (Throwable error) {
			System.out.println("failed: " + error);
			error.printStackTrace();
			System.exit(FAILED);
		}
	}

	static void run(String[] args) throws Exception {
		File androidJar = null;
		File d8 = null;
		File phone = null;
		List<String> files = new ArrayList<>();
		for (int i = 0; i < args.length; i++) {
			String a = args[i];
			if (a.equals("--android-jar") && i + 1 < args.length) {
				androidJar = new File(args[++i]);
			} else if (a.equals("--d8") && i + 1 < args.length) {
				d8 = new File(args[++i]);
			} else if (a.equals("--phone-classes") && i + 1 < args.length) {
				// For the build's own test, before the dexer jar exists: a directory holding
				// what pluginDexer packs (client-android.jar, app-classes.jar, desktop-only-classes.txt).
				phone = new File(args[++i]);
			} else if (a.startsWith("--")) {
				throw new Stop(FAILED, "unknown option " + a);
			} else {
				files.add(a);
			}
		}
		if (androidJar == null || d8 == null || files.size() != 2) {
			throw new Stop(FAILED, "usage: plugin-dexer --android-jar android.jar --d8 d8.jar in.jar out.jar");
		}
		if (!androidJar.isFile()) {
			throw new Stop(FAILED, "no android.jar at " + androidJar);
		}
		if (!d8.isFile()) {
			throw new Stop(FAILED, "no d8.jar at " + d8);
		}
		File in = new File(files.get(0));
		File out = new File(files.get(1));

		Path work = Files.createTempDirectory("plugin-dexer");
		try {
			if (phone == null) {
				phone = work.resolve("phone").toFile();
				unpackPhone(phone);
			}
			convert(in, out, androidJar, d8, phone, work);
		} finally {
			delete(work.toFile());
		}
	}

	/** The jar's own copy of the phone's classes, out onto disk where Linkage and D8 can read them. */
	private static void unpackPhone(File into) throws IOException, Stop {
		into.mkdirs();
		for (String name : new String[] { "client-android.jar", "app-classes.jar", "desktop-only-classes.txt" }) {
			try (InputStream r = PluginDexer.class.getClassLoader().getResourceAsStream(RESOURCES + name)) {
				if (r == null) {
					throw new Stop(FAILED, "this dexer was built without " + name + " - build it with the pluginDexer task");
				}
				Files.copy(r, new File(into, name).toPath());
			}
		}
	}

	static void convert(File in, File out, File androidJar, File d8, File phone, Path work) throws Exception {
		// ---- read the desktop jar
		Map<String, byte[]> classes = new TreeMap<>();
		Map<String, byte[]> resources = new TreeMap<>();
		String declared = null;
		byte[] whole = Files.readAllBytes(in.toPath());
		try (JarFile jar = new JarFile(in)) {
			Manifest manifest = jar.getManifest();
			if (manifest != null) {
				declared = manifest.getMainAttributes().getValue(PLUGIN_CLASS);
			}
			for (JarEntry e : Collections.list(jar.entries())) {
				String name = e.getName();
				if (e.isDirectory() || name.startsWith("META-INF/")) {
					continue;
				}
				byte[] data;
				try (InputStream r = jar.getInputStream(e)) {
					data = r.readAllBytes();
				}
				if (name.endsWith(".class")) {
					classes.put(name, data);
				} else if (name.endsWith(".dex")) {
					throw new Stop(FAILED, in.getName() + " already has dex in it");
				} else {
					resources.put(name, data);
				}
			}
		} catch (IOException error) {
			throw new Stop(FAILED, in.getName() + " is not a jar: " + error.getMessage());
		}
		if (classes.isEmpty()) {
			throw new Stop(FAILED, in.getName() + " has no classes in it");
		}

		// What the client's loader will look at. A phone cannot list the classes in a dex the way
		// the desktop loader walks .class entries, so a jar that does not say is given the same
		// answer the desktop loader would have worked out: every top-level class.
		String pluginClasses;
		if (declared != null && declared.trim().length() > 0) {
			pluginClasses = declared.trim();
		} else {
			List<String> top = new ArrayList<>();
			for (String name : classes.keySet()) {
				if (name.indexOf('$') < 0) {
					top.add(name.substring(0, name.length() - ".class".length()).replace('/', '.'));
				}
			}
			pluginClasses = String.join(",", top);
		}

		// ---- 1. onto the shim
		Map<String, byte[]> moved = new TreeMap<>();
		for (Map.Entry<String, byte[]> e : classes.entrySet()) {
			moved.put(e.getKey(), Relocation.relocate(e.getValue()));
		}

		// ---- 2. does every reference resolve on a phone?
		Linkage world = new Linkage();
		world.load(androidJar, "platform");
		File clientJar = new File(phone, "client-android.jar");
		File appClasses = new File(phone, "app-classes.jar");
		world.load(appClasses, "app");
		world.load(clientJar, "client");
		List<String> desktopOnly = new ArrayList<>();
		for (String line : Files.readAllLines(new File(phone, "desktop-only-classes.txt").toPath(), StandardCharsets.UTF_8)) {
			if (line.trim().length() > 0) {
				desktopOnly.add(line.trim());
			}
		}
		for (String name : moved.keySet()) {
			String internal = name.substring(0, name.length() - ".class".length());
			if (world.has(internal)) {
				// A plugin may not bring a class of the client's, the app's or Android's own: on
				// a phone the parent loader's copy wins, so the plugin's would silently not run.
				throw new Stop(NOT_FOR_PHONES, internal + " is a class the phone already has, and a plugin cannot replace it");
			}
		}
		for (byte[] data : moved.values()) {
			world.add(data, "plugin");
		}
		Linkage.Findings findings = new Linkage.Findings();
		for (byte[] data : moved.values()) {
			world.check(data, desktopOnly, findings);
		}
		if (!findings.resolves() || !findings.desktopRefs.isEmpty()) {
			throw new Stop(NOT_FOR_PHONES, "it uses what a phone does not have:\n" + report(findings));
		}
		for (String name : pluginClasses.split(",")) {
			String internal = name.trim().replace('.', '/');
			if (internal.length() > 0 && !moved.containsKey(internal + ".class")) {
				throw new Stop(FAILED, PLUGIN_CLASS + " names " + name.trim() + ", which is not in the jar");
			}
		}

		// ---- 3. D8
		File input = work.resolve("relocated.jar").toFile();
		try (JarOutputStream jar = new JarOutputStream(new FileOutputStream(input))) {
			for (Map.Entry<String, byte[]> e : moved.entrySet()) {
				put(jar, e.getKey(), e.getValue());
			}
		}
		File dexOut = work.resolve("dex").toFile();
		dexOut.mkdirs();
		List<String> cmd = new ArrayList<>();
		cmd.add(new File(System.getProperty("java.home"), "bin/java").getPath());
		cmd.add("-cp");
		cmd.add(d8.getPath());
		cmd.add("com.android.tools.r8.D8");
		cmd.add("--release");
		cmd.add("--min-api");
		cmd.add(String.valueOf(MIN_API));
		cmd.add("--lib");
		cmd.add(androidJar.getPath());
		cmd.add("--classpath");
		cmd.add(clientJar.getPath());
		cmd.add("--classpath");
		cmd.add(appClasses.getPath());
		cmd.add("--output");
		cmd.add(dexOut.getPath());
		cmd.add(input.getPath());
		Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
		String said = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		if (p.waitFor() != 0) {
			throw new Stop(FAILED, "D8 failed:\n" + said);
		}
		File[] dexes = dexOut.listFiles((d, n) -> n.endsWith(".dex"));
		if (dexes == null || dexes.length == 0) {
			throw new Stop(FAILED, "D8 wrote no dex");
		}

		// ---- 4. the phone's jar
		Map<String, byte[]> entries = new TreeMap<>();
		for (File dex : dexes) {
			entries.put(dex.getName(), Files.readAllBytes(dex.toPath()));
		}
		entries.putAll(resources);
		String manifest = "Manifest-Version: 1.0\r\n"
			+ PLUGIN_CLASS + ": " + pluginClasses + "\r\n"
			+ CONVERTED_FROM + ": " + hex(sha256(whole)) + "\r\n\r\n";
		out.getAbsoluteFile().getParentFile().mkdirs();
		try (OutputStream file = new FileOutputStream(out); JarOutputStream jar = new JarOutputStream(file)) {
			// The manifest first, as java.util.jar expects to find it.
			put(jar, "META-INF/MANIFEST.MF", manifest.getBytes(StandardCharsets.UTF_8));
			for (Map.Entry<String, byte[]> e : entries.entrySet()) {
				put(jar, e.getKey(), e.getValue());
			}
		}
		System.out.println("ok " + in.getName() + ": " + classes.size() + " classes, " + dexes.length + " dex, "
			+ out.length() + " bytes, sha256 " + hex(sha256(Files.readAllBytes(out.toPath()))));
	}

	static String report(Linkage.Findings f) {
		StringBuilder out = new StringBuilder();
		section(out, "classes no phone has", f.missingClasses);
		section(out, "methods and fields no phone has", f.missingMembers);
		section(out, "desktop-only parts of the client", f.desktopRefs);
		section(out, "shim methods it does not implement", f.unimplemented);
		return out.toString().trim();
	}

	private static void section(StringBuilder out, String title, Map<String, Set<String>> items) {
		if (items.isEmpty()) {
			return;
		}
		out.append("  ").append(title).append(":\n");
		for (Map.Entry<String, Set<String>> e : items.entrySet()) {
			out.append("    ").append(e.getKey()).append("   <- ").append(String.join(", ", e.getValue())).append('\n');
		}
	}

	private static void put(JarOutputStream jar, String name, byte[] data) throws IOException {
		JarEntry e = new JarEntry(name);
		e.setTimeLocal(EPOCH);
		jar.putNextEntry(e);
		jar.write(data);
		jar.closeEntry();
	}

	static byte[] sha256(byte[] data) throws Exception {
		return MessageDigest.getInstance("SHA-256").digest(data);
	}

	static String hex(byte[] bytes) {
		StringBuilder out = new StringBuilder();
		for (byte b : bytes) {
			out.append(String.format("%02x", b & 0xFF));
		}
		return out.toString();
	}

	private static void delete(File f) {
		File[] children = f.listFiles();
		if (children != null) {
			for (File c : children) {
				delete(c);
			}
		}
		f.delete();
	}

	private PluginDexer() {
	}
}
