package jagex2.client.plugin.builtin;

import java.io.File;

import org.lwjgl.system.Platform;

/**
 * WHY OPENGL WOULD NOT LOAD (DeathPlateau-Bugs#137). LWJGL is Java on top of a native library of its
 * own (lwjgl.dll, liblwjgl.so, liblwjgl.dylib), which the client carries inside its jar, one copy for
 * each system and processor, and which LWJGL copies to the temp folder and loads the first time it is
 * used. When that fails all LWJGL says is "Failed to locate library: lwjgl.dll" - the same words for
 * a jar that has no copy for this Java (a 32-bit Java on 64-bit Windows, say) and for one whose copy
 * could not be written or loaded (a temp folder antivirus will not let it run from). A player's report
 * cannot tell those apart, and they need different answers. This tells them apart.
 *
 * Only LWJGL's Platform is used here: it reads the os.name and os.arch properties and loads no
 * native code, so it still works after the native library has failed.
 */
final class GpuNatives {

	private GpuNatives() {
	}

	/** Did this go wrong in LWJGL's own native library rather than in OpenGL? */
	static boolean isNativeLoadFailure(Throwable error) {
		for (Throwable t = error; t != null; t = t.getCause() == t ? null : t.getCause()) {
			String m = String.valueOf(t.getMessage());
			if (t instanceof UnsatisfiedLinkError || m.contains("Failed to locate library")
				|| t instanceof NoClassDefFoundError && m.contains("org.lwjgl")) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Where in the jar LWJGL looks for its core library on this Java, e.g.
	 * "windows/x86/org/lwjgl/lwjgl.dll"; null when LWJGL does not know this system at all.
	 *
	 * LWJGL's own Platform decides the system and the processor (so a 32-bit Java on 64-bit Windows
	 * is x86 here exactly as it is to LWJGL); the folder and file names are the layout of LWJGL's
	 * natives jars, which Platform keeps to itself. run_gpunativestest.py checks the answer against
	 * the built jar for every system the client supports, so a wrong name here fails there.
	 */
	static String bundledPath() {
		try {
			Platform system = Platform.get();
			String arch = Platform.getArchitecture().name().toLowerCase(java.util.Locale.ROOT);
			if (system == Platform.WINDOWS) {
				return "windows/" + arch + "/org/lwjgl/lwjgl.dll";
			}
			if (system == Platform.MACOSX) {
				return "macos/" + arch + "/org/lwjgl/liblwjgl.dylib";
			}
			return (system == Platform.FREEBSD ? "freebsd/" : "linux/") + arch + "/org/lwjgl/liblwjgl.so";
		} catch (Throwable unknown) {
			return null;
		}
	}

	/** "Windows, 32-bit Java (x86)": what the player would recognise. */
	static String describeJava() {
		String os = System.getProperty("os.name", "?");
		String arch = System.getProperty("os.arch", "?");
		String bits = System.getProperty("sun.arch.data.model", "");
		String system = os.startsWith("Windows") ? "Windows" : os.startsWith("Mac") || os.startsWith("Darwin") ? "macOS" : os;
		return system + ", " + (bits.equals("32") || bits.equals("64") ? bits + "-bit " : "") + "Java (" + arch + ")";
	}

	/**
	 * The words for chat when LWJGL's library would not load: which of the two it was, and what the
	 * player can do. Writes the details to dev-client.log as well.
	 */
	static String explain(Throwable error) {
		String path = bundledPath();
		boolean inJar = path != null && GpuNatives.class.getClassLoader().getResource(path) != null;
		String tmp = System.getProperty("java.io.tmpdir", "");
		File tmpDir = new File(tmp);
		jagex2.client.DevLog.log("GPU", "LWJGL's native library did not load: " + chain(error));
		jagex2.client.DevLog.log("GPU", "  os " + System.getProperty("os.name") + " " + System.getProperty("os.version") + ", os.arch "
			+ System.getProperty("os.arch") + ", data model " + System.getProperty("sun.arch.data.model") + ", Java "
			+ System.getProperty("java.version") + " by " + System.getProperty("java.vendor"));
		jagex2.client.DevLog.log("GPU", "  looked for " + (path == null ? "(LWJGL does not know this system)" : path) + ": "
			+ (inJar ? "in the client" : "NOT in the client") + "; temp folder " + (tmpDir.isDirectory() ? "there" : "missing")
			+ (tmpDir.canWrite() ? ", writable" : ", not writable"));
		if (!inJar) {
			return "this client has no OpenGL library for " + describeJava()
				+ ("32".equals(System.getProperty("sun.arch.data.model")) ? "; a 64-bit Java will work" : "");
		}
		return "the OpenGL library is in the client but " + describeJava() + " would not load it from the temp folder"
			+ " - antivirus can block that; dev-client.log has the details";
	}

	private static String chain(Throwable error) {
		StringBuilder b = new StringBuilder();
		for (Throwable t = error; t != null; t = t.getCause() == t ? null : t.getCause()) {
			b.append(b.length() == 0 ? "" : " <- ").append(t);
		}
		return b.toString();
	}
}
