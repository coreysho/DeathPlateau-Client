package shim.javax.sound.sampled;

/** javax.sound.sampled.SourceDataLine: where the client writes its samples. */
public interface SourceDataLine extends DataLine {

	void open(AudioFormat format, int bufferSize) throws LineUnavailableException;

	void open(AudioFormat format) throws LineUnavailableException;

	int write(byte[] b, int off, int len);
}
