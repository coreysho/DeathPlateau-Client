package shim.java.awt.event;

import shim.java.awt.AWTEvent;
import shim.java.awt.Component;

/** java.awt.event.ComponentEvent. */
public class ComponentEvent extends AWTEvent {

	public ComponentEvent(Component source, int id) {
		super(source, id);
	}

	public Component getComponent() {
		return (Component) this.getSource();
	}
}
