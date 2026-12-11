package shim.javax.sound.midi;

/** javax.sound.midi.Transmitter. */
public interface Transmitter extends AutoCloseable {

	void setReceiver(Receiver receiver);

	Receiver getReceiver();

	void close();
}
