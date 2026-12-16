package lostcity;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.Image;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * The window's own title bar, drawn rather than asked for.
 *
 * WHY DRAW ONE. A desktop draws the bar above a window in its own colours and there is no way to
 * ask it for different ones - no Java API, no look and feel, nothing. A dark client under a
 * bright grey Windows bar looks like a dark client somebody forgot to finish. The only way to a
 * window that is dark all the way to its edges is to turn the real bar off and put this in its
 * place, which is exactly what RuneLite does.
 *
 * WHAT IS GIVEN UP, because it is not nothing. An undecorated window has no title bar as far as
 * the desktop is concerned, so the behaviours the desktop attached to that bar have to be
 * rebuilt here or lost: dragging to move, double-click to maximise and the three buttons are
 * below; dragging the edges to resize is in WindowResizer. Snapping a window to the side of the
 * screen by dragging it there is the desktop's, and does not come back.
 *
 * EXCEPT IN THE GAME ON WINDOWS, which no longer pays that. There the window stays a real
 * decorated window and only its bar's strip is handed over (jagex2.client.NativeFrame); the
 * desktop is told which part of this bar is "the caption" through {@link #isDragArea}, and moves,
 * snaps and maximises the window itself. {@link #setNativeFrame} switches the hand-built moving
 * below off for that window, since the desktop never passes the bar's mouse events on.
 *
 * Everything is painted by hand rather than built from Swing buttons. A JButton brings the
 * player's look and feel with it, which is the thing being avoided.
 */
public final class TitleBar extends JPanel {

	/**
	 * Tall enough for a 16px icon with air around it, and what a Windows 11 title bar gives you -
	 * at 100% scaling. The bar as drawn is BAR_H times {@link #SCALE}, like every size in it.
	 *
	 * NOT CALLED HEIGHT, and the reason is worth keeping. Component implements ImageObserver,
	 * which declares HEIGHT = 2 - so inside the Button class below, an inherited constant named
	 * HEIGHT shadows this outer one, and Java scoping prefers it silently. The buttons came out
	 * one pixel tall with their glyphs clipped to a few specks, and nothing warned about it.
	 */
	public static final int BAR_H = 32;

	/** Windows 11's own caption buttons are 46 wide, and a narrower one reads as cramped beside them. */
	private static final int BUTTON_W = 46;

	/**
	 * How much bigger than 100% the desktop draws things, for the sizes Swing will NOT scale.
	 *
	 * ON JAVA 8 NOTHING IS SCALED. It runs system-DPI aware, so a pixel to Swing is a pixel on the
	 * screen, and at 150% a 28px bar came out about two thirds the height of every other title
	 * bar on the desktop, its buttons a speck. Java 9 and later scale Swing themselves (the
	 * default transform is 1.5 there), so the screen's DPI over that transform is 1 and this
	 * multiplies by nothing. -Dlostcity.titlebar.scale overrides it.
	 */
	public static final float SCALE = scale();

	private static float scale() {
		try {
			String forced = System.getProperty("lostcity.titlebar.scale");
			if (forced != null) {
				return Math.max(1f, Math.min(4f, Float.parseFloat(forced)));
			}
			double desktop = Toolkit.getDefaultToolkit().getScreenResolution() / 96.0;
			double swing = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
				.getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform().getScaleX();
			return (float) Math.max(1.0, Math.min(4.0, desktop / Math.max(1.0, swing)));
		} catch (Throwable headlessOrOdd) {
			return 1f;
		}
	}

	/** A size at 100%, as drawn on this screen. */
	public static int px(float size) {
		return Math.round(size * SCALE);
	}

	static final int MINIMISE = 0;
	static final int MAXIMISE = 1;
	static final int CLOSE = 2;
	static final int SCREENSHOT = 3;
	static final int SIDEBAR = 4;

	/**
	 * What the two left-hand buttons do. The window knows how to take a picture of the game and
	 * where its sidebar is; the title bar only knows where to draw the buttons.
	 */
	public interface Actions {

		void onScreenshot();

		void onToggleSidebar();

		/** Whether the sidebar is showing, which decides which way the chevron points. */
		boolean isSidebarOpen();
	}

	private final JFrame frame;
	private final Actions actions;
	private final Button maximise;
	private final Button sidebar;

	/** Where in the window the drag started, so the window keeps its grip on the cursor. */
	private Point grab;

	/** The window is a real one and the desktop moves it (NativeFrame): no hand-built move or maximise. */
	private boolean nativeFrame;

	/** The row of buttons, whose left edge is where the draggable part of the bar stops. */
	private final JPanel buttons;

	/**
	 * Where a drag moves the window, in the FRAME's coordinates: the bar, less its buttons.
	 * Volatile because the desktop asks from AWT's toolkit thread (isDragArea), which must not
	 * touch Swing; the event thread keeps it current from the listeners in trackDragArea.
	 */
	private volatile Rectangle dragArea = new Rectangle();

	public TitleBar(JFrame frame, String title, Actions actions) {
		this.frame = frame;
		this.actions = actions;
		this.setLayout(new BorderLayout());
		this.setBackground(Theme.TITLE_BAR);
		this.setOpaque(true);
		this.setPreferredSize(new Dimension(0, px(BAR_H)));
		// A hairline under the bar, so it reads as a separate surface from the game below it.
		this.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.SEPARATOR));

		JPanel left = new JPanel();
		left.setLayout(new BoxLayout(left, BoxLayout.X_AXIS));
		left.setOpaque(false);
		left.setBorder(BorderFactory.createEmptyBorder(0, px(10), 0, 0));

		int iconSize = px(16);
		Image icon = Branding.iconAtLeast(iconSize);
		if (icon != null) {
			JLabel badge = new JLabel(new javax.swing.ImageIcon(
				icon.getScaledInstance(iconSize, iconSize, Image.SCALE_SMOOTH)));
			badge.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, px(10)));
			left.add(badge);
		}
		JLabel text = new JLabel(title);
		text.setForeground(Theme.TEXT);
		text.setFont(Theme.FONT_TITLE.deriveFont(Theme.FONT_TITLE.getSize2D() * SCALE));
		left.add(text);
		this.add(left, BorderLayout.WEST);

		JPanel buttons = new JPanel();
		this.buttons = buttons;
		buttons.setLayout(new BoxLayout(buttons, BoxLayout.X_AXIS));
		buttons.setOpaque(false);
		// Ours first, then the window's own three. Nobody expects close to move.
		// NO ACTIONS MEANS NO GAME BEHIND THE BAR. The launcher uses this same bar and has
		// nothing to photograph and no sidebar to fold away, so those two buttons are the
		// game's and are simply absent there - rather than present and dead, which is worse.
		if (this.actions == null) {
			this.sidebar = null;
		} else {
			buttons.add(new Button(SCREENSHOT));
			this.sidebar = new Button(SIDEBAR);
			this.sidebar.setVisible(false);      // until there is a sidebar to show or hide
			buttons.add(this.sidebar);
		}
		buttons.add(new Button(MINIMISE));
		this.maximise = new Button(MAXIMISE);
		buttons.add(this.maximise);
		buttons.add(new Button(CLOSE));
		this.add(buttons, BorderLayout.EAST);

		this.installDrag();
		this.trackDragArea();
		// Snapped, maximised or restored by the desktop (Win+Up, a drag to the top of the
		// screen, the taskbar), and the maximise button's picture has to follow.
		frame.addWindowStateListener(new java.awt.event.WindowStateListener() {

			public void windowStateChanged(java.awt.event.WindowEvent event) {
				TitleBar.this.maximise.repaint();
			}
		});
	}

	/**
	 * Hands moving and maximising the window to the desktop. Called once the window has become a
	 * real decorated one with this bar in its caption's place (jagex2.client.NativeFrame).
	 */
	public void setNativeFrame(boolean on) {
		this.nativeFrame = on;
	}

	/**
	 * Whether a point in the frame's coordinates is on the bar but not on a button. Safe from any
	 * thread: it reads one volatile rectangle and nothing else.
	 */
	public boolean isDragArea(int x, int y) {
		return this.isShowing() && this.dragArea.contains(x, y);
	}

	private void trackDragArea() {
		java.awt.event.ComponentAdapter moved = new java.awt.event.ComponentAdapter() {

			public void componentResized(java.awt.event.ComponentEvent event) {
				TitleBar.this.measureDragArea();
			}

			public void componentMoved(java.awt.event.ComponentEvent event) {
				TitleBar.this.measureDragArea();
			}

			public void componentShown(java.awt.event.ComponentEvent event) {
				TitleBar.this.measureDragArea();
			}
		};
		this.addComponentListener(moved);
		this.buttons.addComponentListener(moved);
		// The bar keeps its place in its parent when the window is maximised and the frame's
		// insets grow, so its own events say nothing: the ancestors' do.
		this.addHierarchyBoundsListener(new java.awt.event.HierarchyBoundsAdapter() {

			public void ancestorMoved(java.awt.event.HierarchyEvent event) {
				TitleBar.this.measureDragArea();
			}

			public void ancestorResized(java.awt.event.HierarchyEvent event) {
				TitleBar.this.measureDragArea();
			}
		});
	}

	private void measureDragArea() {
		if (!this.isShowing() && !this.isDisplayable()) {
			return;
		}
		Point at = javax.swing.SwingUtilities.convertPoint(this, 0, 0, this.frame);
		int width = this.buttons.isVisible() ? this.buttons.getX() : this.getWidth();
		this.dragArea = new Rectangle(at.x, at.y, Math.max(0, width), this.getHeight());
	}

	/** Hides the maximise button in fixed mode, where the window cannot change size at all. */
	public void setMaximiseAllowed(boolean allowed) {
		this.maximise.setVisible(allowed);
		this.revalidate();
		this.repaint();
	}

	/** Shows the sidebar chevron, once the window has a sidebar for it to act on. */
	public void setSidebarAvailable(boolean available) {
		if (this.sidebar == null) {
			return;
		}
		this.sidebar.setVisible(available);
		this.revalidate();
		this.repaint();
	}

	/** Repaints the chevron after the sidebar is shown or hidden by any other route, F8 included. */
	public void sidebarChanged() {
		if (this.sidebar != null) {
			this.sidebar.repaint();
		}
	}

	// ------------------------------------------------------------------ moving the window

	private void installDrag() {
		MouseAdapter press = new MouseAdapter() {

			public void mousePressed(MouseEvent event) {
				TitleBar.this.grab = event.getPoint();
			}

			public void mouseReleased(MouseEvent event) {
				TitleBar.this.grab = null;
				// The game owns the keyboard. A click up here must not leave it without focus,
				// or the next keypress goes nowhere.
				TitleBar.this.frame.getContentPane().requestFocusInWindow();
			}

			public void mouseClicked(MouseEvent event) {
				if (event.getClickCount() == 2 && TitleBar.this.frame.isResizable() && !TitleBar.this.nativeFrame) {
					TitleBar.this.toggleMaximised();
				}
			}
		};
		this.addMouseListener(press);
		this.addMouseMotionListener(new MouseMotionAdapter() {

			public void mouseDragged(MouseEvent event) {
				TitleBar.this.drag(event);
			}
		});
	}

	private void drag(MouseEvent event) {
		if (this.grab == null || this.nativeFrame) {
			return;
		}
		Point onScreen = event.getLocationOnScreen();
		if (isMaximised(this.frame)) {
			// Dragging a maximised window restores it and keeps it under the cursor, left to
			// right, which is what every desktop does and what the hand expects.
			int wasWidth = this.frame.getWidth();
			this.frame.setExtendedState(Frame.NORMAL);
			int nowWidth = this.frame.getWidth();
			int gripX = wasWidth == 0 ? this.grab.x : this.grab.x * nowWidth / wasWidth;
			this.grab = new Point(gripX, this.grab.y);
		}
		this.frame.setLocation(onScreen.x - this.grab.x, onScreen.y - this.grab.y);
	}

	void toggleMaximised() {
		// Guarded here as well as where the button is hidden: setMaximiseAllowed only runs when
		// the client applies a display mode, so between opening the window and that call the
		// button is on screen and a fixed window must not answer it.
		if (!this.frame.isResizable()) {
			return;
		}
		if (isMaximised(this.frame)) {
			this.frame.setExtendedState(this.frame.getExtendedState() & ~Frame.MAXIMIZED_BOTH);
		} else {
			// A real window is maximised by the desktop, which knows where the taskbar is on
			// every screen. Only an undecorated one has to be told.
			if (!this.nativeFrame) {
				limitMaximisedBounds(this.frame);
			}
			this.frame.setExtendedState(this.frame.getExtendedState() | Frame.MAXIMIZED_BOTH);
		}
		this.maximise.repaint();
	}

	public static boolean isMaximised(JFrame frame) {
		return (frame.getExtendedState() & Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH;
	}

	/**
	 * Keeps a maximised window off the taskbar's strip of screen.
	 *
	 * HERE RATHER THAN IN ViewBox, which is where it was written, because the bar is what calls
	 * it and the bar is now shared with the launcher - a class in the client jar alone is not
	 * reachable from here. Nothing in it is about the game: a frame, its screen and the insets
	 * the desktop reserves.
	 */
	public static void limitMaximisedBounds(JFrame frame) {
		try {
			GraphicsConfiguration gc = frame.getGraphicsConfiguration();
			if (gc == null) {
				return;
			}
			Rectangle screen = gc.getBounds();
			Insets taken = Toolkit.getDefaultToolkit().getScreenInsets(gc);
			frame.setMaximizedBounds(new Rectangle(
				screen.x + taken.left, screen.y + taken.top,
				screen.width - taken.left - taken.right,
				screen.height - taken.top - taken.bottom));
		} catch (Throwable ignored) {
			// No insets to be had: maximise over the whole screen rather than not at all.
		}
	}

	// ------------------------------------------------------------------ the three buttons

	/** One window button: a glyph drawn with two or three strokes, and a hover behind it. */
	private final class Button extends JComponent {

		private final int kind;
		private boolean hovered;
		/** Pressed on this button and not yet let go: a release over it is the click. */
		private boolean pressed;

		Button(int kind) {
			this.kind = kind;
			this.setPreferredSize(new Dimension(px(BUTTON_W), px(BAR_H)));
			this.setMaximumSize(new Dimension(px(BUTTON_W), px(BAR_H)));
			this.addMouseListener(new MouseAdapter() {

				public void mouseEntered(MouseEvent event) {
					Button.this.hovered = true;
					Button.this.repaint();
				}

				public void mouseExited(MouseEvent event) {
					Button.this.hovered = false;
					Button.this.repaint();
				}

				// PRESS, THEN RELEASE OVER THE BUTTON, as a desktop's own buttons work - not
				// mouseClicked, which Swing withholds if the mouse moved even a pixel between the
				// two. A hand on a mouse nearly always moves, so minimise and close were ignored
				// often enough to feel broken.
				public void mousePressed(MouseEvent event) {
					if (javax.swing.SwingUtilities.isLeftMouseButton(event)) {
						Button.this.pressed = true;
						Button.this.repaint();
					}
				}

				public void mouseReleased(MouseEvent event) {
					boolean was = Button.this.pressed;
					Button.this.pressed = false;
					Button.this.repaint();
					if (was && javax.swing.SwingUtilities.isLeftMouseButton(event) && Button.this.contains(event.getPoint())) {
						Button.this.hovered = false;
						Button.this.act();
					}
				}
			});
		}

		private void act() {
			if (this.kind == SCREENSHOT) {
				TitleBar.this.actions.onScreenshot();
			} else if (this.kind == SIDEBAR) {
				TitleBar.this.actions.onToggleSidebar();
				this.repaint();
			} else if (this.kind == MINIMISE) {
				TitleBar.this.frame.setExtendedState(TitleBar.this.frame.getExtendedState() | Frame.ICONIFIED);
			} else if (this.kind == MAXIMISE) {
				TitleBar.this.toggleMaximised();
			} else {
				// The same road as the real close button: let the frame's own closing handler
				// decide, rather than killing the process from here.
				TitleBar.this.frame.dispatchEvent(new java.awt.event.WindowEvent(
					TitleBar.this.frame, java.awt.event.WindowEvent.WINDOW_CLOSING));
			}
		}

		protected void paintComponent(Graphics g) {
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			int w = this.getWidth();
			int h = this.getHeight();
			if (this.hovered || this.pressed) {
				g2.setColor(this.kind == CLOSE ? Theme.CLOSE_HOVER : Theme.BUTTON_HOVER);
				g2.fillRect(0, 0, w, h);
			}
			// White on the close hover, because the red behind it is too dark for the dim grey.
			g2.setColor(this.hovered && this.kind == CLOSE ? Color.WHITE : Theme.TEXT);
			// THE GLYPHS ARE DRAWN AT 100% and scaled about the button's centre, so they grow with
			// the bar instead of staying a 10px speck in a 69px button.
			g2.translate(w / 2.0, h / 2.0);
			g2.scale(SCALE, SCALE);
			g2.setStroke(new BasicStroke(1.1f));
			int cx = 0;
			int cy = 0;
			if (this.kind == SCREENSHOT) {
				// A camera: a body, the bump over the lens, and the lens.
				g2.drawRect(cx - 6, cy - 3, 12, 8);
				g2.drawLine(cx - 2, cy - 5, cx + 2, cy - 5);
				g2.drawLine(cx - 2, cy - 5, cx - 3, cy - 3);
				g2.drawLine(cx + 2, cy - 5, cx + 3, cy - 3);
				g2.drawOval(cx - 2, cy - 1, 4, 4);
			} else if (this.kind == SIDEBAR) {
				// A chevron pointing the way the sidebar will go: closed pulls it out from the
				// right, open pushes it back.
				int dir = TitleBar.this.actions.isSidebarOpen() ? 1 : -1;
				g2.drawLine(cx - 2 * dir, cy - 4, cx + 2 * dir, cy);
				g2.drawLine(cx + 2 * dir, cy, cx - 2 * dir, cy + 4);
			} else if (this.kind == MINIMISE) {
				g2.drawLine(cx - 5, cy, cx + 5, cy);
			} else if (this.kind == MAXIMISE) {
				if (isMaximised(TitleBar.this.frame)) {
					// Restore: the window in front, and the shape it would go back to behind it.
					g2.drawRect(cx - 5, cy - 3, 8, 8);
					g2.drawLine(cx - 3, cy - 5, cx + 5, cy - 5);
					g2.drawLine(cx + 5, cy - 5, cx + 5, cy + 3);
				} else {
					g2.drawRect(cx - 5, cy - 5, 10, 10);
				}
			} else {
				g2.drawLine(cx - 5, cy - 5, cx + 5, cy + 5);
				g2.drawLine(cx + 5, cy - 5, cx - 5, cy + 5);
			}
			g2.dispose();
		}
	}
}
