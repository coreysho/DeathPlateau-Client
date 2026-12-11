package deathplateau.tooling;

import java.util.List;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

/**
 * THE ONE RULE THAT MOVES DESKTOP JAVA ONTO THE SHIM.
 *
 * Every reference to a package Android does not have is moved under {@link #PREFIX}, where the
 * app's src/main/java/shim implements it. Kept apart from {@link ClientJar} (a Gradle task) so the
 * same rule, byte for byte, is what {@link PluginDexer} applies to a hub plugin outside Gradle: a
 * plugin compiled against the desktop client calls java.awt.Color exactly as the client does, and
 * on a phone it has to reach the same shim class the client's own calls reach.
 */
public final class Relocation {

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

	private Relocation() {
	}

	public static boolean moved(String internalName) {
		for (String p : MOVED) {
			if (internalName.startsWith(p)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether a class is one of those listed: "a/b/C" is that class and its inner classes, "a/b/"
	 * is the whole package.
	 */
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
}
