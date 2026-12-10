package shim.javax.sound.sampled;

import java.io.IOException;
import java.io.InputStream;

/** javax.sound.sampled.AudioInputStream: a WAV file's samples, with their format. */
public class AudioInputStream extends InputStream {

	private final InputStream in;
	private final AudioFormat format;
	private final long frames;

	public AudioInputStream(InputStream stream, AudioFormat format, long length) {
		this.in = stream;
		this.format = format;
		this.frames = length;
	}

	public AudioFormat getFormat() {
		return this.format;
	}

	public long getFrameLength() {
		return this.frames;
	}

	public int read() throws IOException {
		return this.in.read();
	}

	public int read(byte[] b, int off, int len) throws IOException {
		return this.in.read(b, off, len);
	}

	public int available() throws IOException {
		return this.in.available();
	}

	public void close() throws IOException {
		this.in.close();
	}
}
