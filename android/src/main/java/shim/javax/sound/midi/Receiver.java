package shim.javax.sound.midi;

/** javax.sound.midi.Receiver. */
public interface Receiver extends AutoCloseable {

	void send(MidiMessage message, long timeStamp);

	void close();
}
