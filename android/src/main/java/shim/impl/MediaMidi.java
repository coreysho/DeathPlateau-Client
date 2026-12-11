package shim.impl;

import android.media.AudioAttributes;
import android.media.MediaPlayer;
import shim.javax.sound.midi.InvalidMidiDataException;
import shim.javax.sound.midi.MidiMessage;
import shim.javax.sound.midi.Receiver;
import shim.javax.sound.midi.Sequence;
import shim.javax.sound.midi.Sequencer;
import shim.javax.sound.midi.Soundbank;
import shim.javax.sound.midi.Synthesizer;
import shim.javax.sound.midi.Transmitter;

/**
 * The client's music on Android's MediaPlayer. See shim.javax.sound.midi.MidiSystem for the shape.
 *
 * VOLUME. sign.MidiPlayer sets the music volume by sending every channel a volume controller
 * (CC 7) scaled by the player's setting: at the loudest setting (128) that is 50, at the quietest
 * (32) about 12, and fades step it towards 0. Channel 0's value, over 50, is the player volume.
 */
public final class MediaMidi {

	/** CC 7 at the loudest setting, which is full volume here. */
	private static final float FULL = 50f;

	private static final Object LOCK = new Object();
	private static MediaPlayer player;
	private static float volume = 1f;
	private static boolean running;

	private MediaMidi() {
	}

	public static Sequencer sequencer() {
		return new Sequencer() {

			private Sequence sequence;
			private boolean loop;
			private boolean open;

			public void open() {
				this.open = true;
			}

			public void close() {
				this.stop();
				this.open = false;
			}

			public boolean isOpen() {
				return this.open;
			}

			public void setSequence(Sequence s) throws InvalidMidiDataException {
				this.sequence = s;
			}

			public void setLoopCount(int count) {
				this.loop = count != 0;
			}

			public void start() {
				if (this.sequence != null) {
					play(this.sequence.shimFile().getAbsolutePath(), this.loop);
				}
			}

			public void stop() {
				stopPlayer();
			}

			public boolean isRunning() {
				synchronized (LOCK) {
					return running;
				}
			}

			public Transmitter getTransmitter() {
				// MediaPlayer plays the file itself; nothing is ever transmitted.
				return new Transmitter() {

					private Receiver receiver;

					public void setReceiver(Receiver r) {
						this.receiver = r;
					}

					public Receiver getReceiver() {
						return this.receiver;
					}

					public void close() {
					}
				};
			}
		};
	}

	public static Synthesizer synthesizer() {
		return new Synthesizer() {

			private boolean open;

			public void open() {
				this.open = true;
			}

			public void close() {
				this.open = false;
			}

			public boolean isOpen() {
				return this.open;
			}

			public Receiver getReceiver() {
				return new Receiver() {

					public void send(MidiMessage message, long timeStamp) {
						byte[] m = message.getMessage();
						if (m.length >= 3 && (m[0] & 0xff) == 0xB0 && m[1] == 7) {
							setVolume(Math.min(1f, (m[2] & 0xff) / FULL));
						}
					}

					public void close() {
					}
				};
			}

			public Soundbank getDefaultSoundbank() {
				return null;
			}

			public boolean loadAllInstruments(Soundbank soundbank) {
				return false;
			}

			public void unloadAllInstruments(Soundbank soundbank) {
			}
		};
	}

	static void play(String path, boolean loop) {
		synchronized (LOCK) {
			release();
			MediaPlayer p = new MediaPlayer();
			try {
				p.setAudioAttributes(new AudioAttributes.Builder()
					.setUsage(AudioAttributes.USAGE_GAME)
					.setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
					.build());
				p.setDataSource(path);
				p.setLooping(loop);
				p.prepare();
				p.setVolume(volume, volume);
				p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {

					public void onCompletion(MediaPlayer mp) {
						synchronized (LOCK) {
							if (player == mp && !mp.isLooping()) {
								running = false;
							}
						}
					}
				});
				p.start();
				player = p;
				running = true;
			} catch (Exception e) {
				p.release();
				running = false;
			}
		}
	}

	static void stopPlayer() {
		synchronized (LOCK) {
			release();
		}
	}

	private static void release() {
		if (player != null) {
			try {
				player.stop();
			} catch (IllegalStateException ignore) {
			}
			player.release();
			player = null;
		}
		running = false;
	}

	static void setVolume(float v) {
		synchronized (LOCK) {
			volume = v;
			if (player != null) {
				try {
					player.setVolume(v, v);
				} catch (IllegalStateException ignore) {
				}
			}
		}
	}

	/** The app going to the background pauses the music; coming back resumes it. */
	public static void pause() {
		synchronized (LOCK) {
			if (player != null && player.isPlaying()) {
				player.pause();
			}
		}
	}

	public static void resume() {
		synchronized (LOCK) {
			if (player != null && running) {
				try {
					player.start();
				} catch (IllegalStateException ignore) {
				}
			}
		}
	}
}
