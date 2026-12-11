package shim.javax.sound.midi;

import java.io.File;

/** javax.sound.midi.Sequence: on a phone, the .mid file itself, which Android's player reads. */
public class Sequence {

	private final File file;

	public Sequence(File file) {
		this.file = file;
	}

	/** The shim's own. */
	public File shimFile() {
		return this.file;
	}
}
