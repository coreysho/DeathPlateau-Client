package shim.javax.sound.sampled;

/** javax.sound.sampled.Control. */
public abstract class Control {

	public static class Type {

		private final String name;

		protected Type(String name) {
			this.name = name;
		}

		public String toString() {
			return this.name;
		}
	}

	private final Type type;

	protected Control(Type type) {
		this.type = type;
	}

	public Type getType() {
		return this.type;
	}
}
