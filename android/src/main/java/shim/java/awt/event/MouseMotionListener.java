package shim.java.awt.event;

import java.util.EventListener;

/** java.awt.event.MouseMotionListener. */
public interface MouseMotionListener extends EventListener {

	void mouseDragged(MouseEvent e);

	void mouseMoved(MouseEvent e);
}
