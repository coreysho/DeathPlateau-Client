package shim.javax.sound.midi;

/** javax.sound.midi.MidiDevice. */
public interface MidiDevice extends AutoCloseable {

	void open() throws MidiUnavailableException;

	void close();

	boolean isOpen();
}
