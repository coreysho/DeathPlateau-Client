package shim.impl;

import android.media.AudioAttributes;
import android.media.AudioTrack;
import shim.javax.sound.sampled.AudioFormat;
import shim.javax.sound.sampled.Control;
import shim.javax.sound.sampled.FloatControl;
import shim.javax.sound.sampled.Line;
import shim.javax.sound.sampled.LineUnavailableException;
import shim.javax.sound.sampled.SourceDataLine;

/**
 * A SourceDataLine that is an Android AudioTrack in streaming mode. write blocks until the track
 * has room, which is what paces the client's ambient mixer, as a desktop line does; drain waits
 * until everything written has been heard. MASTER_GAIN is the track's volume, in decibels.
 */
public final class TrackLine implements SourceDataLine {

	private static final float MIN_DB = -80f;
	private static final float MAX_DB = 6.0206f;

	private AudioTrack track;
	private AudioFormat format;
	private int frameSize = 1;
	private long written;
	private int bufferSize;
	private volatile boolean running;
	private volatile float volume = 1f;

	/** Every open line, so the app going to the background can quieten them all at once. */
	private static final java.util.Set<TrackLine> OPEN = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<TrackLine, Boolean>());
	private static volatile boolean muted;

	private final FloatControl gain = new FloatControl(FloatControl.Type.MASTER_GAIN, MIN_DB, MAX_DB, 0f) {

		protected void changed(float db) {
			float linear = db <= MIN_DB ? 0f : (float) Math.pow(10.0, db / 20.0);
			TrackLine.this.volume = Math.min(1f, linear);
			TrackLine.this.applyVolume();
		}
	};

	private void applyVolume() {
		AudioTrack t = this.track;
		if (t != null) {
			try {
				t.setVolume(muted ? 0f : this.volume);
			} catch (IllegalStateException ignore) {
			}
		}
	}

	/** Sound effects stop being heard while the game is not on screen, and come back with it. */
	public static void setMuted(boolean on) {
		muted = on;
		for (TrackLine l : OPEN) {
			l.applyVolume();
		}
	}

	public void open(AudioFormat format) throws LineUnavailableException {
		this.open(format, 0);
	}

	public synchronized void open(AudioFormat format, int bufferSize) throws LineUnavailableException {
		if (this.track != null) {
			return;
		}
		if (format.isBigEndian() && format.getSampleSizeInBits() > 8) {
			throw new LineUnavailableException("big-endian samples: " + format);
		}
		int encoding = format.getSampleSizeInBits() == 8 ? android.media.AudioFormat.ENCODING_PCM_8BIT : android.media.AudioFormat.ENCODING_PCM_16BIT;
		int channels = format.getChannels() == 2 ? android.media.AudioFormat.CHANNEL_OUT_STEREO : android.media.AudioFormat.CHANNEL_OUT_MONO;
		int rate = (int) format.getSampleRate();
		int min = AudioTrack.getMinBufferSize(rate, channels, encoding);
		if (min <= 0) {
			throw new LineUnavailableException("no output for " + format);
		}
		this.bufferSize = Math.max(min, bufferSize);
		try {
			this.track = new AudioTrack.Builder()
				.setAudioAttributes(new AudioAttributes.Builder()
					.setUsage(AudioAttributes.USAGE_GAME)
					.setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
					.build())
				.setAudioFormat(new android.media.AudioFormat.Builder()
					.setEncoding(encoding)
					.setSampleRate(rate)
					.setChannelMask(channels)
					.build())
				.setBufferSizeInBytes(this.bufferSize)
				.setTransferMode(AudioTrack.MODE_STREAM)
				.build();
		} catch (RuntimeException e) {
			throw new LineUnavailableException(String.valueOf(e.getMessage()));
		}
		this.format = format;
		this.frameSize = Math.max(1, format.getFrameSize());
		OPEN.add(this);
		this.applyVolume();
	}

	public void open() throws LineUnavailableException {
		throw new LineUnavailableException("a line needs a format");
	}

	public int write(byte[] b, int off, int len) {
		AudioTrack t = this.track;
		if (t == null || len <= 0) {
			return 0;
		}
		int done = 0;
		while (done < len) {
			int n = t.write(b, off + done, len - done);
			if (n <= 0) {
				break;
			}
			done += n;
		}
		this.written += done;
		return done;
	}

	public void drain() {
		AudioTrack t = this.track;
		if (t == null || !this.running) {
			return;
		}
		long frames = this.written / this.frameSize;
		// Never longer than the sound itself plus a little: a track that stopped moving is not waited on forever.
		long limit = System.currentTimeMillis() + frames * 1000L / Math.max(1, (int) this.format.getSampleRate()) + 500;
		while (System.currentTimeMillis() < limit) {
			long head = t.getPlaybackHeadPosition() & 0xffffffffL;
			if (head >= frames) {
				return;
			}
			try {
				Thread.sleep(10);
			} catch (InterruptedException e) {
				return;
			}
		}
	}

	public void flush() {
		AudioTrack t = this.track;
		if (t != null) {
			t.flush();
		}
	}

	public void start() {
		AudioTrack t = this.track;
		if (t != null) {
			t.play();
			this.running = true;
		}
	}

	public void stop() {
		AudioTrack t = this.track;
		if (t != null) {
			t.pause();
		}
		this.running = false;
	}

	public boolean isRunning() {
		return this.running;
	}

	public boolean isActive() {
		return this.running;
	}

	public AudioFormat getFormat() {
		return this.format;
	}

	public int getBufferSize() {
		return this.bufferSize;
	}

	public int available() {
		return this.bufferSize;
	}

	public synchronized void close() {
		AudioTrack t = this.track;
		this.track = null;
		this.running = false;
		OPEN.remove(this);
		if (t != null) {
			try {
				t.stop();
			} catch (IllegalStateException ignore) {
			}
			t.release();
		}
	}

	public boolean isOpen() {
		return this.track != null;
	}

	public Line.Info getLineInfo() {
		return new Line.Info(SourceDataLine.class);
	}

	public Control[] getControls() {
		return new Control[] { this.gain };
	}

	public boolean isControlSupported(Control.Type control) {
		return control == FloatControl.Type.MASTER_GAIN;
	}

	public Control getControl(Control.Type control) {
		if (control != FloatControl.Type.MASTER_GAIN) {
			throw new IllegalArgumentException("unsupported control " + control);
		}
		return this.gain;
	}
}
