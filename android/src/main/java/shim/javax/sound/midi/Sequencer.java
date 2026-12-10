package shim.javax.sound.midi;

/** javax.sound.midi.Sequencer: plays a Sequence. */
public interface Sequencer extends MidiDevice {

	int LOOP_CONTINUOUSLY = -1;

	void setSequence(Sequence sequence) throws InvalidMidiDataException;

	void setLoopCount(int count);

	void start();

	void stop();

	boolean isRunning();

	Transmitter getTransmitter() throws MidiUnavailableException;
}
