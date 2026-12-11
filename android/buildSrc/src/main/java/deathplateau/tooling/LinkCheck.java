package deathplateau.tooling;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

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

	static final class Info {
		String name;
		String superName;
		String[] interfaces = new String[0];
		int access;
		final Map<String, Integer> methods = new HashMap<>();
		final Set<String> fields = new HashSet<>();
		/** Where it came from: client, app or platform. */
		String origin;
	}

	private final Map<String, Info> classes = new HashMap<>();

	@TaskAction
	public void check() throws IOException {
		List<String> excluded = getExcluded().get();

		for (File f : getPlatform().getFiles()) {
			load(f, "platform");
		}
		for (File f : getAppClasses().getFiles()) {
			load(f, "app");
		}
		Set<String> client = load(getClientJar().get().getAsFile(), "client");

		Map<String, Set<String>> missingClasses = new TreeMap<>();
		Map<String, Set<String>> missingMembers = new TreeMap<>();
		Map<String, Set<String>> desktopRefs = new TreeMap<>();
		Map<String, Set<String>> unimplemented = new TreeMap<>();

		try (JarFile jar = new JarFile(getClientJar().get().getAsFile())) {
			for (JarEntry e : java.util.Collections.list(jar.entries())) {
				if (!e.getName().endsWith(".class")) {
					continue;
				}
				byte[] data;
				try (InputStream in = jar.getInputStream(e)) {
					data = in.readAllBytes();
				}
				ClassReader reader = new ClassReader(data);
				final String from = reader.getClassName();
				final String outer = from.contains("$") ? from.substring(0, from.indexOf('$')) : from;

				final Refs refs = new Refs() {

					@Override
					void type(String name) {
						if (name == null) {
							return;
						}
						while (name.startsWith("[")) {
							name = name.substring(1);
						}
						if (name.startsWith("L") && name.endsWith(";")) {
							name = name.substring(1, name.length() - 1);
						} else if (name.length() == 1) {
							return;
						}
						if (classes.containsKey(name)) {
							return;
						}
						if (ClientJar.excluded(name, excluded)) {
							desktopRefs.computeIfAbsent(outer + " -> " + outerOf(name), k -> new TreeSet<>()).add(name);
							return;
						}
						missingClasses.computeIfAbsent(name, k -> new TreeSet<>()).add(outer);
					}

					@Override
					void member(String owner, String name, String desc, boolean method) {
						if (owner.startsWith("[")) {
							return;
						}
						if (ClientJar.excluded(owner, excluded)) {
							desktopRefs.computeIfAbsent(outer + " -> " + outerOf(owner), k -> new TreeSet<>()).add(owner + "." + name);
							return;
						}
						if (!classes.containsKey(owner)) {
							// Reported as a missing class already.
							return;
						}
						// MethodHandle.invoke and friends take any descriptor.
						if (method && (owner.equals("java/lang/invoke/MethodHandle") || owner.equals("java/lang/invoke/VarHandle"))) {
							return;
						}
						boolean found = method ? findMethod(owner, name + desc) != null : findField(owner, name + ":" + desc);
						if (!found) {
							missingMembers.computeIfAbsent(owner + "." + name + (method ? "" : ":") + desc, k -> new TreeSet<>()).add(outer);
						}
					}
				};
				reader.accept(refs.visitor(), 0);

				Info self = classes.get(from);
				if ((self.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_INTERFACE)) == 0) {
					for (String m : abstractShimMethods(from)) {
						Info impl = findMethod(from, m);
						if (impl == null || (impl.methods.get(m) & Opcodes.ACC_ABSTRACT) != 0) {
							unimplemented.computeIfAbsent(from, k -> new TreeSet<>()).add(m);
						}
					}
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

	private static String outerOf(String name) {
		return name.contains("$") ? name.substring(0, name.indexOf('$')) : name;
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

	// ------------------------------------------------------------------ the class table

	private Set<String> load(File f, String origin) throws IOException {
		Set<String> names = new TreeSet<>();
		if (f.isDirectory()) {
			List<Path> files;
			try (Stream<Path> walk = Files.walk(f.toPath())) {
				files = walk.filter(p -> p.toString().endsWith(".class")).collect(Collectors.toList());
			}
			for (Path p : files) {
				names.add(add(Files.readAllBytes(p), origin));
			}
		} else if (f.isFile() && (f.getName().endsWith(".jar") || f.getName().endsWith(".zip"))) {
			try (JarFile jar = new JarFile(f)) {
				for (JarEntry e : java.util.Collections.list(jar.entries())) {
					if (e.getName().endsWith(".class") && !e.getName().startsWith("META-INF/")) {
						try (InputStream in = jar.getInputStream(e)) {
							names.add(add(in.readAllBytes(), origin));
						}
					}
				}
			}
		}
		return names;
	}

	private String add(byte[] data, String origin) {
		ClassReader reader = new ClassReader(data);
		final Info info = new Info();
		info.origin = origin;
		reader.accept(new ClassVisitor(Opcodes.ASM9) {

			@Override
			public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
				info.name = name;
				info.access = access;
				info.superName = superName;
				info.interfaces = interfaces == null ? new String[0] : interfaces;
			}

			@Override
			public FieldVisitor visitField(int access, String name, String desc, String signature, Object value) {
				info.fields.add(name + ":" + desc);
				return null;
			}

			@Override
			public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
				info.methods.put(name + desc, access);
				return null;
			}
		}, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		classes.put(info.name, info);
		return info.name;
	}

	/** The class that declares this method, found as the runtime finds it; null if none. */
	Info findMethod(String owner, String nameDesc) {
		for (String c = owner; c != null; ) {
			Info info = classes.get(c);
			if (info == null) {
				break;
			}
			if (info.methods.containsKey(nameDesc)) {
				return info;
			}
			c = info.superName;
		}
		Set<String> seen = new HashSet<>();
		ArrayList<String> queue = new ArrayList<>();
		for (String c = owner; c != null; ) {
			Info info = classes.get(c);
			if (info == null) {
				break;
			}
			java.util.Collections.addAll(queue, info.interfaces);
			c = info.superName;
		}
		Info abstractOne = null;
		while (!queue.isEmpty()) {
			String i = queue.remove(0);
			if (!seen.add(i)) {
				continue;
			}
			Info info = classes.get(i);
			if (info == null) {
				continue;
			}
			Integer access = info.methods.get(nameDesc);
			if (access != null) {
				if ((access & Opcodes.ACC_ABSTRACT) == 0) {
					return info;
				}
				abstractOne = info;
			}
			java.util.Collections.addAll(queue, info.interfaces);
		}
		return abstractOne;
	}

	boolean findField(String owner, String nameDesc) {
		ArrayList<String> queue = new ArrayList<>();
		queue.add(owner);
		Set<String> seen = new HashSet<>();
		while (!queue.isEmpty()) {
			String c = queue.remove(0);
			if (c == null || !seen.add(c)) {
				continue;
			}
			Info info = classes.get(c);
			if (info == null) {
				continue;
			}
			if (info.fields.contains(nameDesc)) {
				return true;
			}
			queue.add(info.superName);
			java.util.Collections.addAll(queue, info.interfaces);
		}
		return false;
	}

	/** Every abstract method a shim supertype of this class declares. */
	Set<String> abstractShimMethods(String name) {
		Set<String> out = new TreeSet<>();
		ArrayList<String> queue = new ArrayList<>();
		queue.add(name);
		Set<String> seen = new HashSet<>();
		while (!queue.isEmpty()) {
			String c = queue.remove(0);
			if (c == null || !seen.add(c)) {
				continue;
			}
			Info info = classes.get(c);
			if (info == null) {
				continue;
			}
			if (c.startsWith(ClientJar.PREFIX)) {
				for (Map.Entry<String, Integer> m : info.methods.entrySet()) {
					if ((m.getValue() & Opcodes.ACC_ABSTRACT) != 0) {
						out.add(m.getKey());
					}
				}
			}
			queue.add(info.superName);
			java.util.Collections.addAll(queue, info.interfaces);
		}
		return out;
	}

	// ------------------------------------------------------------------ what a class refers to

	/** Walks one class file and reports every type and member it names. */
	abstract static class Refs {

		abstract void type(String internalNameOrDesc);

		abstract void member(String owner, String name, String desc, boolean method);

		void desc(String desc) {
			Type t = Type.getType(desc);
			if (t.getSort() == Type.METHOD) {
				for (Type a : t.getArgumentTypes()) {
					sort(a);
				}
				sort(t.getReturnType());
			} else {
				sort(t);
			}
		}

		private void sort(Type t) {
			if (t.getSort() == Type.ARRAY) {
				t = t.getElementType();
			}
			if (t.getSort() == Type.OBJECT) {
				type(t.getInternalName());
			}
		}

		ClassVisitor visitor() {
			return new ClassVisitor(Opcodes.ASM9) {

				@Override
				public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
					type(superName);
					if (interfaces != null) {
						for (String i : interfaces) {
							type(i);
						}
					}
				}

				@Override
				public FieldVisitor visitField(int access, String name, String desc, String signature, Object value) {
					desc(desc);
					return null;
				}

				@Override
				public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
					desc(desc);
					if (exceptions != null) {
						for (String e : exceptions) {
							type(e);
						}
					}
					return new MethodVisitor(Opcodes.ASM9) {

						@Override
						public void visitTypeInsn(int opcode, String t) {
							type(t);
						}

						@Override
						public void visitFieldInsn(int opcode, String owner, String name, String d) {
							type(owner);
							desc(d);
							member(owner, name, d, false);
						}

						@Override
						public void visitMethodInsn(int opcode, String owner, String name, String d, boolean itf) {
							type(owner);
							desc(d);
							member(owner, name, d, true);
						}

						@Override
						public void visitInvokeDynamicInsn(String name, String d, Handle bsm, Object... args) {
							desc(d);
							for (Object a : args) {
								if (a instanceof Handle) {
									Handle h = (Handle) a;
									type(h.getOwner());
									desc(h.getDesc());
									member(h.getOwner(), h.getName(), h.getDesc(), h.getTag() >= Opcodes.H_INVOKEVIRTUAL);
								} else if (a instanceof Type) {
									Type t = (Type) a;
									desc(t.getDescriptor());
								}
							}
						}

						@Override
						public void visitLdcInsn(Object value) {
							if (value instanceof Type) {
								desc(((Type) value).getDescriptor());
							}
						}

						@Override
						public void visitMultiANewArrayInsn(String d, int dims) {
							desc(d);
						}

						@Override
						public void visitTryCatchBlock(Label start, Label end, Label handler, String t) {
							type(t);
						}

						@Override
						public void visitLocalVariable(String name, String d, String signature, Label start, Label end, int index) {
						}
					};
				}
			};
		}
	}
}
