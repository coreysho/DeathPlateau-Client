// GPU NATIVES (DeathPlateau-Bugs#137): one JVM per system, started by run_gpunativestest.py with
// os.name, os.arch and sun.arch.data.model set to that system's. Asks GpuNatives where LWJGL would
// look for its library there, and checks that the jar on the class path has it - and, for a system
// the client does not carry, that the player is told so in words they can act on.
//
//     java -Dos.name=... -Dos.arch=... -cp <client jar>:<compiled GpuNatives> GpuNativesTest <expected path> <carried: yes|no> <words>
import java.lang.reflect.Method;

public class GpuNativesTest {

	static int ok;
	static int bad;

	public static void main(String[] args) throws Exception {
		String want = args[0];
		boolean carried = args[1].equals("yes");
		String words = args[2];
		String system = System.getProperty("os.name") + " " + System.getProperty("os.arch");
		Class<?> c = Class.forName("jagex2.client.plugin.builtin.GpuNatives");
		Method bundledPath = method(c, "bundledPath");
		Method explain = method(c, "explain", Throwable.class);
		Method isNative = method(c, "isNativeLoadFailure", Throwable.class);

		String path = (String) bundledPath.invoke(null);
		check(system + ": LWJGL looks for " + want, want.equals(path), "GpuNatives says " + path);
		boolean there = path != null && GpuNativesTest.class.getClassLoader().getResource(path) != null;
		check(system + ": the client " + (carried ? "carries" : "does not carry") + " it", there == carried, "");

		String said = (String) explain.invoke(null, new UnsatisfiedLinkError("Failed to locate library: lwjgl.dll"));
		check(system + ": the player is told \"" + words + "\"", said.contains(words), "said: " + said);

		// WHAT COUNTS AS LWJGL'S LIBRARY, AND WHAT DOES NOT: an OpenGL failure is the driver's and
		// keeps the old message and the retry with plainer settings. Asked once, in the first JVM.
		if (args.length > 3) {
			check("a missing library is LWJGL's", (Boolean) isNative.invoke(null, new UnsatisfiedLinkError("Failed to locate library: lwjgl.dll")), "");
			check("so is the second try, after LWJGL's class failed to start",
				(Boolean) isNative.invoke(null, new IllegalStateException(new NoClassDefFoundError("Could not initialize class org.lwjgl.system.Library"))), "");
			check("so is one wrapped in another", (Boolean) isNative.invoke(null, new RuntimeException("x", new UnsatisfiedLinkError("no lwjgl_opengl"))), "");
			check("a machine with no OpenGL 3.3 is not",
				!(Boolean) isNative.invoke(null, new IllegalStateException("no OpenGL 3.3 context: java.lang.IllegalStateException: WGL_ARB_create_context_profile is unavailable")), "");
		}

		System.out.println(ok + " ok, " + bad + " FAIL");
		System.exit(bad == 0 ? 0 : 1);
	}

	static Method method(Class<?> c, String name, Class<?>... types) throws Exception {
		Method m = c.getDeclaredMethod(name, types);
		m.setAccessible(true);
		return m;
	}

	static void check(String what, boolean pass, String detail) {
		if (pass) {
			ok++;
			System.out.println("ok    " + what);
		} else {
			bad++;
			System.out.println("FAIL  " + what + (detail.isEmpty() ? "" : "   " + detail));
		}
	}
}
