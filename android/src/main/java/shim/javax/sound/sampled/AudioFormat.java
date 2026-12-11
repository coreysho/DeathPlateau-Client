package shim.javax.sound.sampled;

/** javax.sound.sampled.AudioFormat: linear PCM, which is all the client plays. */
public class AudioFormat {

	public static class Encoding {

		public static final Encoding PCM_SIGNED = new Encoding("PCM_SIGNED");
		public static final Encoding PCM_UNSIGNED = new Encoding("PCM_UNSIGNED");

		private final String name;

		public Encoding(String name) {
			this.name = name;
		}

		public String toString() {
			return this.name;
		}
	}

	private final float sampleRate;
	private final int bits;
	private final int channels;
	private final boolean signed;
	private final boolean bigEndian;

	public AudioFormat(float sampleRate, int sampleSizeInBits, int channels, boolean signed, boolean bigEndian) {
		this.sampleRate = sampleRate;
		this.bits = sampleSizeInBits;
		this.channels = channels;
		this.signed = signed;
		this.bigEndian = bigEndian;
	}

	public float getSampleRate() {
		return this.sampleRate;
	}

	public float getFrameRate() {
		return this.sampleRate;
	}

	public int getSampleSizeInBits() {
		return this.bits;
	}

	public int getChannels() {
		return this.channels;
	}

	public int getFrameSize() {
		return (this.bits + 7) / 8 * this.channels;
	}

	public boolean isBigEndian() {
		return this.bigEndian;
	}

	public Encoding getEncoding() {
		return this.signed ? Encoding.PCM_SIGNED : Encoding.PCM_UNSIGNED;
	}

	public String toString() {
		return this.getEncoding() + " " + this.sampleRate + " Hz, " + this.bits + " bit, " + this.channels + " channel(s)";
	}
}
