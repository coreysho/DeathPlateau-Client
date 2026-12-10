package shim.javax.sound.sampled;

/** javax.sound.sampled.Line. */
public interface Line extends AutoCloseable {

	class Info {

		private final Class<?> lineClass;

		public Info(Class<?> lineClass) {
			this.lineClass = lineClass;
		}

		public Class<?> getLineClass() {
			return this.lineClass;
		}
	}

	Line.Info getLineInfo();

	void open() throws LineUnavailableException;

	void close();

	boolean isOpen();

	Control[] getControls();

	boolean isControlSupported(Control.Type control);

	Control getControl(Control.Type control);
}
