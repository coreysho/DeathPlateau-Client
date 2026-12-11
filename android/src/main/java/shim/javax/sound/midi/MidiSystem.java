package shim.javax.sound.midi;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

import shim.impl.MediaMidi;

/**
 * javax.sound.midi.MidiSystem, on Android's MediaPlayer (which plays .mid files itself).
 *
 * The client's music path writes each song to a .mid file, reads it back as a Sequence, and plays
 * it through a Sequencer into a Synthesizer, with sign.MidiPlayer in between to scale every
 * channel's volume. MediaPlayer plays the file whole, so here the Sequence is the file, the
 * Sequencer plays it, and the Synthesizer's receiver takes the volume MidiPlayer sends and applies
 * it to the player (MediaMidi). Songs, loops, stops and the volume slider and fades all work;
 * what is lost is only MidiPlayer's per-channel scaling, which a whole-file player cannot do.
 */
public final class MidiSystem {

	private MidiSystem() {
	}

	public static Sequence getSequence(File file) throws InvalidMidiDataException, IOException {
		if (!file.isFile()) {
			throw new IOException("no such file: " + file);
		}
		return new Sequence(file);
	}

	public static Sequencer getSequencer(boolean connected) throws MidiUnavailableException {
		return MediaMidi.sequencer();
	}

	public static Synthesizer getSynthesizer() throws MidiUnavailableException {
		return MediaMidi.synthesizer();
	}

	public static Soundbank getSoundbank(InputStream stream) throws InvalidMidiDataException, IOException {
		throw new InvalidMidiDataException("soundbanks are not supported on Android");
	}
}
