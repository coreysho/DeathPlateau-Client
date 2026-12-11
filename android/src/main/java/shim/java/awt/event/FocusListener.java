package shim.java.awt.event;

import java.util.EventListener;

/** java.awt.event.FocusListener. */
public interface FocusListener extends EventListener {

	void focusGained(FocusEvent e);

	void focusLost(FocusEvent e);
}
