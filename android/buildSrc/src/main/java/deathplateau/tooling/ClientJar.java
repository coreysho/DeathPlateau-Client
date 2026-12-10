package deathplateau.tooling;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputDirectory;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

/**
 * THE DESKTOP CLIENT, MADE LOADABLE ON A PHONE.
 *
 * The client is written against java.awt, java.applet and javax.sound, none of which Android has,
 * and an Android app may not define classes of its own in a java.* package. So the client's
 * compiled classes are rewritten here: every reference to one of those packages is moved under
 * {@link #PREFIX}, where src/main/java/shim implements the part the client uses on top of
 * android.graphics, AudioTrack and MediaPlayer. Nothing in the client's source changes, and the
 * desktop build never sees any of this.
 *
 * Classes that are only Swing windows (the plugin sidebar, the world map window, the launcher)
 * are left out: they cannot work without a desktop and the shim does not pretend otherwise.
 * {@link LinkCheck} is what makes sure nothing the phone does run reaches them unguarded.
 */
public abstract class ClientJar extends DefaultTask {

	/** Where the moved packages live in the APK. */
	public static final String PREFIX = "shim/";

	/** The packages that are moved: everything the client uses that Android does not have. */
	public static final String[] MOVED = {
		"java/awt/",
		"java/applet/",
		"javax/swing/",
		"javax/sound/",
		"javax/imageio/",
	};

	/** The client's compiled classes. */
	@InputDirectory
	@PathSensitive(PathSensitivity.RELATIVE)
	public abstract DirectoryProperty getClasses();

	/** The client's resources (images, the quest table), copied in unchanged. */
	@InputFiles
	@PathSensitive(PathSensitivity.RELATIVE)
	public abstract ConfigurableFileCollection getResources();

	/**
	 * Classes left out, as internal names: "a/b/C" is that class and its inner classes, "a/b/"
	 * is the whole package.
	 */
	@Input
	public abstract ListProperty<String> getExcluded();

	/** Resource paths left out, as prefixes ("deathplateau/hd/"). */
	@Input
	public abstract ListProperty<String> getExcludedResources();

	@OutputFile
	public abstract RegularFileProperty getJar();

	public static boolean moved(String internalName) {
		for (String p : MOVED) {
			if (internalName.startsWith(p)) {
				return true;
			}
		}
		return false;
	}

	public static boolean excluded(String internalName, List<String> excluded) {
		for (String e : excluded) {
			if (e.endsWith("/") ? internalName.startsWith(e) : internalName.equals(e) || internalName.startsWith(e + "$")) {
				return true;
			}
		}
		return false;
	}

	/** The rewrite itself, as a Remapper: one rule, applied to every name in a class file. */
	public static final Remapper REMAPPER = new Remapper() {

		@Override
		public String map(String internalName) {
			return moved(internalName) ? PREFIX + internalName : internalName;
		}
	};

	public static byte[] relocate(byte[] classFile) {
		ClassReader reader = new ClassReader(classFile);
		ClassWriter writer = new ClassWriter(0);
		reader.accept(new ClassRemapper(writer, REMAPPER), 0);
		return writer.toByteArray();
	}

	@TaskAction
	public void build() throws IOException {
		List<String> excluded = getExcluded().get();
		List<String> excludedResources = getExcludedResources().get();
		Path root = getClasses().get().getAsFile().toPath();
		File out = getJar().get().getAsFile();
		out.getParentFile().mkdirs();

		List<Path> classes;
		try (Stream<Path> walk = Files.walk(root)) {
			classes = walk.filter(p -> p.toString().endsWith(".class")).sorted().collect(Collectors.toList());
		}

		int kept = 0;
		int left = 0;
		try (JarOutputStream jar = new JarOutputStream(new FileOutputStream(out))) {
			for (Path p : classes) {
				String name = root.relativize(p).toString().replace(File.separatorChar, '/');
				String internal = name.substring(0, name.length() - ".class".length());
				if (excluded(internal, excluded)) {
					left++;
					continue;
				}
				put(jar, name, relocate(Files.readAllBytes(p)));
				kept++;
			}
			for (File dir : getResources().getFiles()) {
				if (!dir.isDirectory()) {
					continue;
				}
				Path base = dir.toPath();
				List<Path> files;
				try (Stream<Path> walk = Files.walk(base)) {
					files = walk.filter(Files::isRegularFile).sorted().collect(Collectors.toList());
				}
				for (Path p : files) {
					String name = base.relativize(p).toString().replace(File.separatorChar, '/');
					boolean skip = false;
					for (String e : excludedResources) {
						skip |= name.startsWith(e);
					}
					if (!skip) {
						put(jar, name, Files.readAllBytes(p));
					}
				}
			}
		}
		getLogger().lifecycle("client for android: {} classes moved onto the shim, {} desktop-only classes left out", kept, left);
	}

	private static void put(JarOutputStream jar, String name, byte[] data) throws IOException {
		JarEntry e = new JarEntry(name);
		// A fixed time, so the same classes always make the same jar.
		e.setTime(0L);
		jar.putNextEntry(e);
		jar.write(data);
		jar.closeEntry();
	}
}
