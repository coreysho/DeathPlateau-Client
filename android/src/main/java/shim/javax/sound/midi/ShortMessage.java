package shim.javax.sound.midi;

/** javax.sound.midi.ShortMessage: a status byte and up to two data bytes. */
public class ShortMessage extends MidiMessage {

	public static final int CONTROL_CHANGE = 0xB0;
	public static final int PROGRAM_CHANGE = 0xC0;
	public static final int NOTE_ON = 0x90;
	public static final int NOTE_OFF = 0x80;

	public ShortMessage() {
		super(new byte[] { (byte) NOTE_ON, 64, 127 });
	}

	public void setMessage(int status, int data1, int data2) throws InvalidMidiDataException {
		if (status < 0x80 || status > 0xff) {
			throw new InvalidMidiDataException("Invalid status byte: " + status);
		}
		if (data1 < 0 || data1 > 127 || data2 < 0 || data2 > 127) {
			throw new InvalidMidiDataException("Invalid data byte");
		}
		this.data = new byte[] { (byte) status, (byte) data1, (byte) data2 };
		this.length = 3;
	}

	public int getCommand() {
		return this.getStatus() & 0xf0;
	}

	public int getChannel() {
		return this.getStatus() & 0x0f;
	}

	public int getData1() {
		return this.length > 1 ? this.data[1] & 0xff : 0;
	}

	public int getData2() {
		return this.length > 2 ? this.data[2] & 0xff : 0;
	}
}
