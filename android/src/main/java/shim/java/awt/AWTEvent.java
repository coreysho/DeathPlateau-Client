package shim.java.awt;

import java.util.EventObject;

/** java.awt.AWTEvent: an id and a consumed flag. */
public class AWTEvent extends EventObject {

	protected int id;
	protected boolean consumed;

	public AWTEvent(Object source, int id) {
		super(source);
		this.id = id;
	}

	public int getID() {
		return this.id;
	}

	public void consume() {
		this.consumed = true;
	}

	public boolean isConsumed() {
		return this.consumed;
	}
}
