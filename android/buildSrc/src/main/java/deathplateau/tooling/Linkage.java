package deathplateau.tooling;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * WHAT A PHONE CAN RESOLVE, AND WHAT A CLASS FILE ASKS IT FOR.
 *
 * The working half of {@link LinkCheck}, with nothing of Gradle in it, so the same lookup runs in
 * two places: the APK build, over the client, and {@link PluginDexer}, over a hub plugin being
 * converted for phones. A plugin is held to exactly the rule the client is - every class, method
 * and field it names resolves the way the phone will resolve it - because the failure is the same:
 * a plugin that installs, loads and then dies the first time it reaches the missing call.
 *
 * Load the world first ({@link #load}: android.jar, the app's shim, the client), then hand each
 * class to be checked to {@link #check}; what does not resolve collects in the {@link Findings}.
 */
public final class Linkage {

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

	/** Whether a class of this name is loaded - in the world or among the checked classes. */
	public boolean has(String internalName) {
		return this.classes.containsKey(internalName);
	}

	/** What did not resolve, by what, for every class handed to {@link #check}. */
	public static final class Findings {

		/** Missing class -> the classes that name it. */
		public final Map<String, Set<String>> missingClasses = new TreeMap<>();

		/** Missing "owner.name desc" -> the classes that use it. */
		public final Map<String, Set<String>> missingMembers = new TreeMap<>();

		/** "from -> desktop-only class" -> what of it is used. */
		public final Map<String, Set<String>> desktopRefs = new TreeMap<>();

		/** Class -> the abstract shim methods it fails to implement. */
		public final Map<String, Set<String>> unimplemented = new TreeMap<>();

		public boolean resolves() {
			return this.missingClasses.isEmpty() && this.missingMembers.isEmpty() && this.unimplemented.isEmpty();
		}
	}

	/**
	 * Checks one class file, which must already be loaded (so its own supertypes are known).
	 * A reference to a class {@code excluded} names - a desktop-only class ClientJar left out -
	 * goes to desktopRefs rather than missingClasses, for the caller to judge.
	 */
	public void check(byte[] data, final List<String> excluded, final Findings f) {
		final Map<String, Info> classes = this.classes;
		final Map<String, Set<String>> missingClasses = f.missingClasses;
		final Map<String, Set<String>> missingMembers = f.missingMembers;
		final Map<String, Set<String>> desktopRefs = f.desktopRefs;
		final Map<String, Set<String>> unimplemented = f.unimplemented;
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
				if (Relocation.excluded(name, excluded)) {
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
				if (Relocation.excluded(owner, excluded)) {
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

	public static String outerOf(String name) {
		return name.contains("$") ? name.substring(0, name.indexOf('$')) : name;
	}

	// ------------------------------------------------------------------ the class table

	/** Every class in a jar or a directory of class files, added to the world; returns their names. */
	public Set<String> load(File f, String origin) throws IOException {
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

	/** One class file, added to the world; returns its name. */
	public String add(byte[] data, String origin) {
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
			if (c.startsWith(Relocation.PREFIX)) {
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
