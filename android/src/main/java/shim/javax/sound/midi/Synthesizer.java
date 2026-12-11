package shim.javax.sound.midi;

/** javax.sound.midi.Synthesizer: where MIDI messages become sound. */
public interface Synthesizer extends MidiDevice {

	Receiver getReceiver() throws MidiUnavailableException;

	Soundbank getDefaultSoundbank();

	boolean loadAllInstruments(Soundbank soundbank);

	void unloadAllInstruments(Soundbank soundbank);
}
