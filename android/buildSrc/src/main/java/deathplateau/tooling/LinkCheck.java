package deathplateau.tooling;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

/**
 * NO APK IN WHICH THE CLIENT CALLS SOMETHING A PHONE DOES NOT HAVE.
 *
 * Java resolves a call when it is first made, not when the app is installed. An APK whose client
 * calls a shim method that was never written, or a JDK method Android lacks, installs and starts
 * normally and then dies the first time a player does the thing that makes the call - which may
 * be an hour in. So before an APK is built, every class, method and field the client refers to is
 * looked up the way the phone will look it up:
 *
 *   - in the client itself, the shim (src/main/java), or the Android platform (android.jar);
 *   - methods and fields through superclasses and interfaces, as the runtime does;
 *   - and every abstract shim method a client class must implement (a listener interface, say)
 *     actually implemented, since a missing one is an AbstractMethodError on the first event.
 *
 * Anything that does not resolve fails the build, with who refers to it.
 *
 * The one exception is the desktop-only classes ClientJar leaves out. The client does refer to
 * them - the plugin sidebar, the world map window - behind checks that are false on a phone (no
 * window frame). Each such reference has to be listed, with that reason, in desktop-only.txt; a
 * new one fails the build until someone has looked at it and listed it, and a listed one that is
 * no longer there fails it too, so the list stays the truth.
 */
public abstract class LinkCheck extends DefaultTask {

	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getClientJar();

	/** The app's own compiled classes: the shim and the Android host. */
	@Classpath
	public abstract ConfigurableFileCollection getAppClasses();

	/** android.jar: what the phone provides. */
	@Classpath
	public abstract ConfigurableFileCollection getPlatform();

	@Input
	public abstract ListProperty<String> getExcluded();

	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	public abstract RegularFileProperty getAllowed();

	@OutputFile
	public abstract RegularFileProperty getReport();

	private final Linkage world = new Linkage();

	@TaskAction
	public void check() throws IOException {
		List<String> excluded = getExcluded().get();

		for (File f : getPlatform().getFiles()) {
			this.world.load(f, "platform");
		}
		for (File f : getAppClasses().getFiles()) {
			this.world.load(f, "app");
		}
		Set<String> client = this.world.load(getClientJar().get().getAsFile(), "client");

		Linkage.Findings findings = new Linkage.Findings();
		Map<String, Set<String>> missingClasses = findings.missingClasses;
		Map<String, Set<String>> missingMembers = findings.missingMembers;
		Map<String, Set<String>> desktopRefs = findings.desktopRefs;
		Map<String, Set<String>> unimplemented = findings.unimplemented;

		try (JarFile jar = new JarFile(getClientJar().get().getAsFile())) {
			for (JarEntry e : java.util.Collections.list(jar.entries())) {
				if (!e.getName().endsWith(".class")) {
					continue;
				}
				try (InputStream in = jar.getInputStream(e)) {
					this.world.check(in.readAllBytes(), excluded, findings);
				}
			}
		}

		// The desktop-only references: listed, or the build stops.
		Map<String, String> allowed = new LinkedHashMap<>();
		for (String line : Files.readAllLines(getAllowed().get().getAsFile().toPath(), StandardCharsets.UTF_8)) {
			String l = line.trim();
			if (l.isEmpty() || l.startsWith("#")) {
				continue;
			}
			int hash = l.indexOf('#');
			String pair = (hash < 0 ? l : l.substring(0, hash)).trim().replaceAll("\\s+", " ");
			allowed.put(pair, hash < 0 ? "" : l.substring(hash + 1).trim());
		}
		List<String> unlisted = new ArrayList<>();
		for (Map.Entry<String, Set<String>> e : desktopRefs.entrySet()) {
			if (!allowed.containsKey(e.getKey())) {
				unlisted.add(e.getKey() + "   (" + String.join(", ", e.getValue()) + ")");
			}
		}
		List<String> stale = new ArrayList<>();
		for (String pair : allowed.keySet()) {
			if (!desktopRefs.containsKey(pair)) {
				stale.add(pair);
			}
		}

		StringBuilder report = new StringBuilder();
		report.append("client classes checked: ").append(client.size()).append('\n');
		section(report, "MISSING CLASSES (nothing on a phone provides them)", missingClasses);
		section(report, "MISSING METHODS AND FIELDS (the class is there, the member is not)", missingMembers);
		section(report, "SHIM METHODS A CLIENT CLASS DOES NOT IMPLEMENT", unimplemented);
		if (!unlisted.isEmpty()) {
			report.append("\nDESKTOP-ONLY CLASSES REFERRED TO, NOT LISTED IN desktop-only.txt\n");
			report.append("  (say in desktop-only.txt why a phone never gets there, or keep the class)\n");
			for (String u : unlisted) {
				report.append("  ").append(u).append('\n');
			}
		}
		if (!stale.isEmpty()) {
			report.append("\nLISTED IN desktop-only.txt, NO LONGER REFERRED TO (take them off the list)\n");
			for (String s : stale) {
				report.append("  ").append(s).append('\n');
			}
		}
		boolean ok = missingClasses.isEmpty() && missingMembers.isEmpty() && unimplemented.isEmpty() && unlisted.isEmpty() && stale.isEmpty();
		report.append(ok ? "\nOK: every reference resolves on a phone\n" : "\nFAILED\n");

		File out = getReport().get().getAsFile();
		out.getParentFile().mkdirs();
		Files.write(out.toPath(), report.toString().getBytes(StandardCharsets.UTF_8));
		if (!ok) {
			throw new GradleException("the client refers to things a phone does not have:\n" + report);
		}
		getLogger().lifecycle("link check: {} client classes, every reference resolves on a phone ({} listed desktop-only references)",
			client.size(), desktopRefs.size());
	}

	private static void section(StringBuilder out, String title, Map<String, Set<String>> items) {
		if (items.isEmpty()) {
			return;
		}
		out.append('\n').append(title).append('\n');
		for (Map.Entry<String, Set<String>> e : items.entrySet()) {
			out.append("  ").append(e.getKey()).append("   <- ").append(String.join(", ", e.getValue())).append('\n');
		}
	}
}
