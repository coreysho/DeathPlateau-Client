package shim.javax.sound.sampled;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

import shim.impl.TrackLine;

/**
 * javax.sound.sampled.AudioSystem: WAV parsing, and lines that are Android AudioTracks. The client's
 * sound effects are 8-bit 22050 Hz mono WAVs (jagex2/sound/Wave) and its ambient mixer writes 16-bit
 * little-endian PCM, both of which an AudioTrack plays as they are.
 */
public final class AudioSystem {

	private AudioSystem() {
	}

	public static AudioInputStream getAudioInputStream(InputStream stream) throws UnsupportedAudioFileException, IOException {
		DataInputStream in = new DataInputStream(stream);
		if (readTag(in) != 0x52494646 /* RIFF */) {
			throw new UnsupportedAudioFileException("not a RIFF file");
		}
		readLE32(in);
		if (readTag(in) != 0x57415645 /* WAVE */) {
			throw new UnsupportedAudioFileException("not a WAVE file");
		}
		AudioFormat format = null;
		while (true) {
			int tag = readTag(in);
			int size = readLE32(in);
			if (tag == 0x666d7420 /* "fmt " */) {
				int pcm = readLE16(in);
				int channels = readLE16(in);
				int rate = readLE32(in);
				readLE32(in);
				readLE16(in);
				int bits = readLE16(in);
				skip(in, size - 16);
				if (pcm != 1) {
					throw new UnsupportedAudioFileException("not PCM: " + pcm);
				}
				format = new AudioFormat(rate, bits, channels, bits > 8, false);
			} else if (tag == 0x64617461 /* data */) {
				if (format == null) {
					throw new UnsupportedAudioFileException("data before fmt");
				}
				byte[] data = new byte[Math.max(0, size)];
				int got = 0;
				while (got < data.length) {
					int n = in.read(data, got, data.length - got);
					if (n < 0) {
						break;
					}
					got += n;
				}
				return new AudioInputStream(new ByteArrayInputStream(data, 0, got), format, got / Math.max(1, format.getFrameSize()));
			} else {
				skip(in, size + (size & 1));
			}
		}
	}

	public static Line getLine(Line.Info info) throws LineUnavailableException {
		return new TrackLine();
	}

	public static SourceDataLine getSourceDataLine(AudioFormat format) throws LineUnavailableException {
		return new TrackLine();
	}

	private static int readTag(DataInputStream in) throws IOException {
		return in.readInt();
	}

	private static int readLE32(DataInputStream in) throws IOException {
		int b0 = in.readUnsignedByte();
		int b1 = in.readUnsignedByte();
		int b2 = in.readUnsignedByte();
		int b3 = in.readUnsignedByte();
		return b0 | b1 << 8 | b2 << 16 | b3 << 24;
	}

	private static int readLE16(DataInputStream in) throws IOException {
		int b0 = in.readUnsignedByte();
		int b1 = in.readUnsignedByte();
		return b0 | b1 << 8;
	}

	private static void skip(DataInputStream in, int n) throws IOException {
		while (n > 0) {
			int s = (int) in.skip(n);
			if (s <= 0) {
				in.readByte();
				s = 1;
			}
			n -= s;
		}
	}
}
