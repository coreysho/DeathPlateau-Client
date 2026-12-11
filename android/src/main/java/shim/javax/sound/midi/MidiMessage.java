package shim.javax.sound.midi;

/** javax.sound.midi.MidiMessage: raw bytes, status first. */
public abstract class MidiMessage implements Cloneable {

	protected byte[] data;
	protected int length;

	protected MidiMessage(byte[] data) {
		this.data = data;
		this.length = data == null ? 0 : data.length;
	}

	public byte[] getMessage() {
		byte[] out = new byte[this.length];
		System.arraycopy(this.data, 0, out, 0, this.length);
		return out;
	}

	public int getStatus() {
		return this.length > 0 ? this.data[0] & 0xff : 0;
	}

	public int getLength() {
		return this.length;
	}
}
