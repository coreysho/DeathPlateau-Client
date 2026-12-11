package shim.java.awt;

import java.util.concurrent.CopyOnWriteArrayList;

import shim.impl.ProducedImage;
import shim.impl.Raster;
import shim.impl.RasterGraphics;
import shim.java.awt.event.FocusEvent;
import shim.java.awt.event.FocusListener;
import shim.java.awt.event.KeyEvent;
import shim.java.awt.event.KeyListener;
import shim.java.awt.event.MouseEvent;
import shim.java.awt.event.MouseListener;
import shim.java.awt.event.MouseMotionListener;
import shim.java.awt.event.MouseWheelEvent;
import shim.java.awt.event.MouseWheelListener;
import shim.java.awt.im.InputContext;
import shim.java.awt.image.ImageObserver;
import shim.java.awt.image.ImageProducer;

/**
 * java.awt.Component, for the one component there is: the game (Client, through GameShell and
 * Applet). Its size and its pixels are the phone's screen (deathplateau.android.Screen sets both),
 * and its listeners are fed by the touch and keyboard handling there, which builds the same
 * MouseEvents and KeyEvents a desktop would deliver. So GameShell's own input code runs unchanged.
 */
public class Component implements ImageObserver {

	private volatile int width;
	private volatile int height;
	private volatile Raster raster;
	private Dimension preferred;
	private Color background;
	private volatile boolean visible = true;

	private final CopyOnWriteArrayList<MouseListener> mouse = new CopyOnWriteArrayList<>();
	private final CopyOnWriteArrayList<MouseMotionListener> motion = new CopyOnWriteArrayList<>();
	private final CopyOnWriteArrayList<MouseWheelListener> wheel = new CopyOnWriteArrayList<>();
	private final CopyOnWriteArrayList<KeyListener> keys = new CopyOnWriteArrayList<>();
	private final CopyOnWriteArrayList<FocusListener> focus = new CopyOnWriteArrayList<>();

	// ------------------------------------------------------------------ size and pixels

	public int getWidth() {
		return this.width;
	}

	public int getHeight() {
		return this.height;
	}

	public Dimension getSize() {
		return new Dimension(this.width, this.height);
	}

	public void setSize(int width, int height) {
		this.width = width;
		this.height = height;
	}

	public void setSize(Dimension d) {
		this.setSize(d.width, d.height);
	}

	public void setPreferredSize(Dimension d) {
		this.preferred = d;
	}

	public Dimension getPreferredSize() {
		return this.preferred != null ? this.preferred : this.getSize();
	}

	public void setBackground(Color c) {
		this.background = c;
	}

	public Color getBackground() {
		return this.background;
	}

	public boolean isVisible() {
		return this.visible;
	}

	public void setVisible(boolean b) {
		this.visible = b;
	}

	public boolean isShowing() {
		return this.visible && this.raster != null;
	}

	/** The shim's own: what getGraphics draws into. */
	public void shimSetRaster(Raster r) {
		this.raster = r;
	}

	public Graphics getGraphics() {
		Raster r = this.raster;
		return r == null ? null : new RasterGraphics(r);
	}

	public Image createImage(ImageProducer producer) {
		return new ProducedImage(producer);
	}

	public Image createImage(int width, int height) {
		return new shim.java.awt.image.BufferedImage(width, height, shim.java.awt.image.BufferedImage.TYPE_INT_RGB);
	}

	public boolean prepareImage(Image image, ImageObserver observer) {
		return true;
	}

	public FontMetrics getFontMetrics(Font font) {
		return new FontMetrics(font);
	}

	public Toolkit getToolkit() {
		return Toolkit.getDefaultToolkit();
	}

	public InputContext getInputContext() {
		return InputContext.getInstance();
	}

	public void repaint() {
	}

	public void paint(Graphics g) {
	}

	public void update(Graphics g) {
		this.paint(g);
	}

	public void validate() {
	}

	public void requestFocus() {
	}

	public boolean requestFocusInWindow() {
		return true;
	}

	public void setFocusable(boolean b) {
	}

	public void setFocusTraversalKeysEnabled(boolean b) {
	}

	public boolean imageUpdate(Image img, int infoflags, int x, int y, int w, int h) {
		return true;
	}

	// ------------------------------------------------------------------ listeners

	public void addMouseListener(MouseListener l) {
		if (l != null) {
			this.mouse.add(l);
		}
	}

	public void addMouseMotionListener(MouseMotionListener l) {
		if (l != null) {
			this.motion.add(l);
		}
	}

	public void addMouseWheelListener(MouseWheelListener l) {
		if (l != null) {
			this.wheel.add(l);
		}
	}

	public void addKeyListener(KeyListener l) {
		if (l != null) {
			this.keys.add(l);
		}
	}

	public void addFocusListener(FocusListener l) {
		if (l != null) {
			this.focus.add(l);
		}
	}

	public void removeMouseListener(MouseListener l) {
		this.mouse.remove(l);
	}

	public void removeMouseMotionListener(MouseMotionListener l) {
		this.motion.remove(l);
	}

	public void removeMouseWheelListener(MouseWheelListener l) {
		this.wheel.remove(l);
	}

	public void removeKeyListener(KeyListener l) {
		this.keys.remove(l);
	}

	public void removeFocusListener(FocusListener l) {
		this.focus.remove(l);
	}

	/** The shim's own: hands an event to the listeners, as AWT's event thread would. */
	public void shimDispatch(Object e) {
		if (e instanceof MouseWheelEvent) {
			for (MouseWheelListener l : this.wheel) {
				l.mouseWheelMoved((MouseWheelEvent) e);
			}
		} else if (e instanceof MouseEvent) {
			MouseEvent m = (MouseEvent) e;
			switch (m.getID()) {
			case MouseEvent.MOUSE_PRESSED:
				for (MouseListener l : this.mouse) {
					l.mousePressed(m);
				}
				break;
			case MouseEvent.MOUSE_RELEASED:
				for (MouseListener l : this.mouse) {
					l.mouseReleased(m);
				}
				break;
			case MouseEvent.MOUSE_CLICKED:
				for (MouseListener l : this.mouse) {
					l.mouseClicked(m);
				}
				break;
			case MouseEvent.MOUSE_ENTERED:
				for (MouseListener l : this.mouse) {
					l.mouseEntered(m);
				}
				break;
			case MouseEvent.MOUSE_EXITED:
				for (MouseListener l : this.mouse) {
					l.mouseExited(m);
				}
				break;
			case MouseEvent.MOUSE_MOVED:
				for (MouseMotionListener l : this.motion) {
					l.mouseMoved(m);
				}
				break;
			case MouseEvent.MOUSE_DRAGGED:
				for (MouseMotionListener l : this.motion) {
					l.mouseDragged(m);
				}
				break;
			default:
				break;
			}
		} else if (e instanceof KeyEvent) {
			KeyEvent k = (KeyEvent) e;
			for (KeyListener l : this.keys) {
				if (k.getID() == KeyEvent.KEY_PRESSED) {
					l.keyPressed(k);
				} else if (k.getID() == KeyEvent.KEY_RELEASED) {
					l.keyReleased(k);
				} else {
					l.keyTyped(k);
				}
			}
		} else if (e instanceof FocusEvent) {
			FocusEvent f = (FocusEvent) e;
			for (FocusListener l : this.focus) {
				if (f.getID() == FocusEvent.FOCUS_GAINED) {
					l.focusGained(f);
				} else {
					l.focusLost(f);
				}
			}
		}
	}
}
