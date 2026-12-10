package shim.javax.sound.sampled;

/** javax.sound.sampled.DataLine. */
public interface DataLine extends Line {

	class Info extends Line.Info {

		private final AudioFormat format;

		public Info(Class<?> lineClass, AudioFormat format) {
			super(lineClass);
			this.format = format;
		}

		public AudioFormat[] getFormats() {
			return new AudioFormat[] { this.format };
		}
	}

	void drain();

	void flush();

	void start();

	void stop();

	boolean isRunning();

	boolean isActive();

	AudioFormat getFormat();

	int getBufferSize();

	int available();
}
