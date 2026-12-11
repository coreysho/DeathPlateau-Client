package jagex2.client.plugin;

import java.io.Closeable;
import java.io.File;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

import jagex2.client.DevLog;

/**
 * Turns a folder of jars into plugin classes.
 *
 * Split out of {@link PluginManager} because this half needs nothing from the client - give it a
 * directory and it gives back classes - which means it can be driven headlessly by
 * tools/clienttests/run_plugintest.py. Loading code out of a jar is the part most worth having a
 * test for and the part hardest to check by playing the game.
 *
 * ONE CLASS LOADER PER JAR, parented to the client's own. A plugin therefore sees the client's
 * classes (and so its Plugin is the same class as the client's Plugin), while the client never
 * sees a plugin's. Two jars cannot collide with each other either, except where they both resolve
 * a name through the shared parent.
 *
 * NOTHING HERE THROWS. A jar that is corrupt, compiled against a different client, or not a plugin
 * jar at all is logged and skipped; the others still load.
 *
 * ON A PHONE (the Android app, DeathPlateau-Bugs#220) the same folder holds the hub's PHONE BUILDS
 * of plugins: the desktop jar converted by android/buildSrc's PluginDexer, its classes moved onto
 * the app's shim and compiled to classes.dex. Android cannot define a class from a .class file, so
 * there a jar is loaded with Android's own dalvik.system.DexClassLoader, reached by name because
 * the desktop client has no such class to compile against. Everything else - the manifest, one
 * loader per jar parented to the client's, nothing throwing - is the same.
 */
public final class PluginLoader {

	/** Manifest attribute naming a jar's plugin classes, comma separated. */
	public static final String MANIFEST_ATTRIBUTE = "Plugin-Class";

	/** Set by the Android app before the client starts: the hub offers phone builds. */
	public static final String PHONE_PROPERTY = "deathplateau.phone";

	/** What a phone build carries in place of class files. */
	static final String DEX_ENTRY = "classes.dex";

	/**
	 * The class that loads dex. A field, not a constant, so the headless test can stand a class of
	 * its own in for it - the desktop JVM the tests run on has no dalvik.system package.
	 */
	static String dexLoaderClass = "dalvik.system.DexClassLoader";

	/** For the headless test: null means ask the runtime. */
	static Boolean dexOverride;

	/**
	 * Whether this client runs in the Android app, and so wants the hub's phone builds. Separate
	 * from {@link #loadsDex()}: the app's own tests run it on a desktop JVM (Robolectric), which is
	 * a phone as far as the hub is concerned but still loads class files.
	 */
	public static boolean onPhone() {
		return Boolean.getBoolean(PHONE_PROPERTY) || loadsDex();
	}

	/** Whether this runtime loads dex rather than class files: Android's, which calls itself Dalvik. */
	public static boolean loadsDex() {
		if (dexOverride != null) {
			return dexOverride.booleanValue();
		}
		String vm = System.getProperty("java.vm.name");
		return vm != null && vm.toLowerCase().indexOf("dalvik") >= 0;
	}

	/** A plugin class and the jar it came out of. */
	public static final class Found {

		public final Class<?> type;
		public final String source;

		/** The jar's loader, so it can be closed when the plugin is dropped. */
		final ClassLoader loader;

		Found(Class<?> type, String source, ClassLoader loader) {
			this.type = type;
			this.source = source;
			this.loader = loader;
		}
	}

	/**
	 * Closes a jar's class loader, releasing the file.
	 *
	 * WHY THIS MATTERS. A URLClassLoader holds its jar open for as long as it exists, and on
	 * Windows an open file cannot be replaced or deleted. Without this, installing an update over
	 * a plugin already loaded fails, uninstalling leaves the jar on disk, and Reload re-reads the
	 * old file - all of them silently, because the failure is an IOException on a file move rather
	 * than anything the player did wrong.
	 *
	 * Closing does NOT unload the classes already loaded from it; those live as long as something
	 * references them, which is why the manager shuts the plugin down before closing its loader.
	 *
	 * A phone's dex loader has no close, and needs none: on Linux a file that is open can still be
	 * replaced or deleted.
	 */
	public static void close(Found found) {
		close(found == null ? null : found.loader, found == null ? null : found.source);
	}

	private static void close(ClassLoader loader, String source) {
		if (!(loader instanceof Closeable)) {
			return;
		}
		try {
			((Closeable) loader).close();
		} catch (Throwable error) {
			DevLog.log("PLUGIN", "could not close the loader for " + source + ": " + error);
		}
	}

	private PluginLoader() {
	}

	/** Every plugin class in every jar in the folder. Empty when there is no folder. */
	public static List<Found> scan(File directory) {
		List<Found> found = new ArrayList<Found>();
		File[] files;
		try {
			if (directory == null || !directory.isDirectory()) {
				return found;                      // no folder, no plugins: not a problem
			}
			files = directory.listFiles();
		} catch (Throwable error) {
			DevLog.log("PLUGIN", "cannot read " + directory + ": " + error);
			return found;
		}
		if (files == null) {
			return found;
		}
		// Sorted so the list is the same on every machine and every launch - a folder's natural
		// order is whatever the filesystem feels like, and a plugin list that reshuffles itself
		// between launches is a bad list.
		Arrays.sort(files);
		for (int i = 0; i < files.length; i++) {
			File file = files[i];
			if (file.isFile() && file.getName().toLowerCase().endsWith(".jar")) {
				readJar(file, found);
			}
		}
		return found;
	}

	private static void readJar(File file, List<Found> found) {
		JarFile jar = null;
		try {
			jar = new JarFile(file);
			List<String> classNames = classNames(jar);
			if (classNames.isEmpty()) {
				DevLog.log("PLUGIN", file.getName() + " has no classes in it");
				return;
			}
			ClassLoader loader;
			if (loadsDex()) {
				loader = dexLoader(file, jar);
				if (loader == null) {
					return;
				}
			} else {
				loader = new URLClassLoader(new URL[] { file.toURI().toURL() }, PluginLoader.class.getClassLoader());
			}
			int before = found.size();
			for (int i = 0; i < classNames.size(); i++) {
				// Loaded WITHOUT initialising: a class that turns out not to be a plugin must not
				// get to run its static initialiser on the way past.
				String className = classNames.get(i);
				try {
					Class<?> type = Class.forName(className, false, loader);
					if (isPlugin(type)) {
						found.add(new Found(type, file.getName(), loader));
					}
				} catch (Throwable error) {
					DevLog.log("PLUGIN", "could not load " + className + " from " + file.getName() + ": " + error);
				}
			}
			if (found.size() == before) {
				DevLog.log("PLUGIN", file.getName() + " has no plugin classes in it");
				close(loader, file.getName());      // nothing came of it, so do not hold the file open
			}
		} catch (Throwable error) {
			DevLog.log("PLUGIN", "could not read " + file.getName() + ": " + error);
		} finally {
			try {
				if (jar != null) {
					jar.close();
				}
			} catch (Exception ignored) {
			}
		}
	}

	/**
	 * A phone's loader for one jar, or null (said in the log) when the jar is not a phone build.
	 *
	 * READ-ONLY FIRST. Android 14 refuses to load dex from a file the app could still write - a
	 * guard against code being swapped under a loader - and throws SecurityException for it, so a
	 * jar installed by the hub is made read-only before it is handed over. Replacing or removing
	 * it later still works: on Linux that is a property of the folder, not of the file.
	 */
	private static ClassLoader dexLoader(File file, JarFile jar) throws Exception {
		if (jar.getEntry(DEX_ENTRY) == null) {
			// A desktop jar copied over by hand: its class files cannot be loaded here.
			DevLog.log("PLUGIN", file.getName() + " is a desktop plugin jar - a phone needs the hub's phone build of it");
			return null;
		}
		if (!file.setReadOnly()) {
			DevLog.log("PLUGIN", "could not make " + file.getName() + " read-only, which Android needs before it loads it");
		}
		return (ClassLoader) Class.forName(dexLoaderClass)
			.getConstructor(String.class, String.class, String.class, ClassLoader.class)
			// The optimized-output folder is ignored from Android 8 (API 26), the app's lowest.
			.newInstance(file.getPath(), null, null, PluginLoader.class.getClassLoader());
	}

	private static boolean isPlugin(Class<?> type) {
		return Plugin.class.isAssignableFrom(type)
			&& type != Plugin.class
			&& !Modifier.isAbstract(type.getModifiers());
	}

	/**
	 * The classes to look at in a jar: whatever its manifest names, or failing that every class in
	 * it. The manifest route is there so a jar with a library inside it is not walked class by
	 * class, and so an author can say which classes are the plugins.
	 */
	private static List<String> classNames(JarFile jar) throws Exception {
		List<String> names = new ArrayList<String>();
		Manifest manifest = jar.getManifest();
		String declared = manifest == null ? null : manifest.getMainAttributes().getValue(MANIFEST_ATTRIBUTE);
		if (declared != null && declared.trim().length() > 0) {
			String[] split = declared.split(",");
			for (int i = 0; i < split.length; i++) {
				String name = split[i].trim();
				if (name.length() > 0) {
					names.add(name);
				}
			}
			return names;
		}
		Enumeration<JarEntry> entries = jar.entries();
		while (entries.hasMoreElements()) {
			String name = entries.nextElement().getName();
			// Inner and anonymous classes are reached through the class that owns them, and an
			// anonymous Overlay subclass would otherwise be picked up as a plugin of its own.
			if (name.endsWith(".class") && name.indexOf('$') < 0) {
				names.add(name.substring(0, name.length() - 6).replace('/', '.'));
			}
		}
		return names;
	}
}
