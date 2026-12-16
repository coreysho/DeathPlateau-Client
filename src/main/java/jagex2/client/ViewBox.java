package jagex2.client;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.GraphicsConfiguration;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

import lostcity.Theme;
import lostcity.Branding;

import deob.ObfuscatedName;
import sign.signlink;
import lostcity.TitleBar;

public class ViewBox extends JFrame implements TitleBar.Actions {

	@ObfuscatedName("IEJCKZCR.a")
	public GameShell shell;

	public Insets insets;

	/** The plugin sidebar, when there is one. Null in the applet, which has no window to add to. */
	private java.awt.Component sidebar;

	/**
	 * The drawn title bar, or null if the desktop would not let us turn its own one off.
	 *
	 * SOME DESKTOPS REFUSE. setUndecorated throws if the window is already displayable, and a
	 * window manager may ignore it outright. Either way the client has to come up, so a failure
	 * here leaves an ordinary decorated window with the right icon on it and nothing else
	 * changed - which is worse looking and completely usable.
	 */
	private TitleBar titleBar;

	/**
	 * Non-null when the desktop runs this as a real window with our bar in its caption's place
	 * (Windows; see NativeFrame). Null means the undecorated window, or the applet.
	 */
	private NativeFrame nativeFrame;

	public ViewBox(int height, GameShell shell, int width) {
		this.shell = shell;
		this.setTitle(Client.SERVER_NAME);
		this.setResizable(false);
		this.setIconImages(Branding.icons());
		this.setBackground(Theme.BACKGROUND);

		BorderLayout manager = new BorderLayout();
		this.setLayout(manager);

		// Decided before the window is displayable, because after that it is decorated or not
		// for life: a real window whose bar we then failed to take over would show two bars.
		boolean wantNative = NativeFrame.available();
		this.decorate(wantNative);
		this.add(shell, BorderLayout.CENTER);
		this.pack();
		if (wantNative) {
			this.takeOverCaption();
		}

		this.setVisible(true);
		this.toFront();
		signalReady();
	}

	/**
	 * Tells the launcher the game is on screen, so it can take its own window down.
	 *
	 * THE LAUNCHER CANNOT SEE THIS WINDOW. It starts the client as a separate process and has no
	 * way to ask whether that process has drawn anything yet, so it used to close the moment the
	 * process was spawned - leaving the desktop empty for the few seconds a JVM takes to come up
	 * and read a cache. It now waits for this file instead, and gives up after ninety seconds so
	 * an older client, which writes nothing, still ends with the launcher gone.
	 *
	 * Nothing here throws: a marker that could not be written costs a launcher that waits out its
	 * timeout, which is untidy. Anything louder would be a client that will not start because it
	 * could not reassure a program that has already done its job.
	 */
	private static void signalReady() {
		try {
			String path = System.getProperty("lostcity.ready");
			if (path == null || path.length() == 0) {
				return;
			}
			java.io.FileOutputStream out = new java.io.FileOutputStream(path);
			try {
				out.write('1');
			} finally {
				out.close();
			}
		} catch (Throwable ignored) {
			// started by hand, read-only directory, no property: all of them mean "no launcher".
		}
	}

	/**
	 * Replaces the desktop's title bar with one we draw, and gives the window its own edge.
	 *
	 * The edge is not decoration. An undecorated window has no border at all, so without a line
	 * drawn around it a dark client sitting on a dark wallpaper has no visible extent - and the
	 * strip that line sits in is also the only place {@link WindowResizer} can feel a drag, the
	 * game being a heavyweight Canvas that swallows everything inside its own bounds.
	 */
	private void decorate(boolean nativeFrame) {
		if (nativeFrame) {
			// A real window: the desktop keeps its own borders (invisible on Windows 10 and 11,
			// and where it sizes the window from), so none of ours and no WindowResizer.
			this.titleBar = new TitleBar(this, Client.SERVER_NAME, this);
			this.add(this.titleBar, BorderLayout.NORTH);
			this.getContentPane().setBackground(Theme.TITLE_BAR);
			return;
		}
		try {
			this.setUndecorated(true);
		} catch (Throwable error) {
			// Already displayable, or a window manager that will not have it. Keep the real bar.
			return;
		}
		this.titleBar = new TitleBar(this, Client.SERVER_NAME, this);
		this.add(this.titleBar, BorderLayout.NORTH);
		this.paintBorder(false);
		this.getContentPane().setBackground(Theme.TITLE_BAR);
		WindowResizer.install(this);

		// The border is the only thing that says which window has the keyboard, now that the
		// desktop is not drawing a bar that changes colour.
		this.addWindowListener(new WindowAdapter() {

			public void windowActivated(WindowEvent event) {
				ViewBox.this.paintBorder(true);
			}

			public void windowDeactivated(WindowEvent event) {
				ViewBox.this.paintBorder(false);
			}
		});
	}

	/**
	 * Gives the desktop's caption strip to our bar (NativeFrame), on a window that is packed but
	 * not yet shown. If that cannot be done the window is an ordinary decorated one with the
	 * desktop's own bar, so ours goes, rather than show two: the screenshot button and the
	 * sidebar chevron are lost, and F8 still opens the sidebar.
	 */
	private void takeOverCaption() {
		final TitleBar bar = this.titleBar;
		this.nativeFrame = NativeFrame.install(this, new NativeFrame.Caption() {

			public boolean isCaption(int x, int y) {
				return bar.isDragArea(x, y);
			}
		});
		if (this.nativeFrame == null) {
			this.remove(bar);
			this.titleBar = null;
			this.getContentPane().setBackground(Theme.BACKGROUND);
		} else {
			bar.setNativeFrame(true);
		}
		// The insets have changed under the window - the caption has gone - so fit it again.
		this.pack();
	}

	/**
	 * The window's edge: one coloured line, then a dark gutter out to the grab margin.
	 *
	 * The line is all the edge that should be visible - a window outlined in four pixels of red
	 * looks like a frame around a picture rather than a window. The gutter behind it is not
	 * decoration at all: it is the strip {@link WindowResizer} needs to feel a drag in, because
	 * the game is a heavyweight Canvas and swallows every mouse event inside its own bounds.
	 */
	private void paintBorder(boolean focused) {
		java.awt.Container content = this.getContentPane();
		if (!(content instanceof JComponent)) {
			return;
		}
		int gutter = WindowResizer.MARGIN - 1;
		((JComponent) content).setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(1, 1, 1, 1,
				focused ? Theme.BORDER_FOCUSED : Theme.BORDER),
			BorderFactory.createMatteBorder(gutter, gutter, gutter, gutter, Theme.TITLE_BAR)));
		content.repaint();
	}

	/**
	 * Puts a panel down the right-hand side of the window, beside the game.
	 *
	 * The game canvas is added to CENTER and the sidebar to EAST, so the WINDOW grows to fit the
	 * sidebar and the game keeps whatever size its display mode gives it. The game is not resized,
	 * moved or drawn over. This is how the plugin sidebar attaches; see
	 * jagex2.client.plugin.ui.Sidebar.
	 *
	 * Call on the event dispatch thread.
	 */
	public void setSidebar(java.awt.Component sidebar) {
		if (this.sidebar != null) {
			this.remove(this.sidebar);
		}
		this.sidebar = sidebar;
		if (sidebar != null) {
			this.add(sidebar, BorderLayout.EAST);
		}
		if (this.titleBar != null) {
			// No sidebar, nothing for the chevron to do, so it is not drawn at all.
			this.titleBar.setSidebarAvailable(sidebar != null);
		}
		if (sidebar instanceof jagex2.client.plugin.ui.Sidebar) {
			// Folding its page away changes how wide it wants to be, and only the window can
			// act on that - and only in the order below, minimum first.
			((jagex2.client.plugin.ui.Sidebar) sidebar).setResizeListener(new Runnable() {

				public void run() {
					ViewBox.this.refit();
				}
			});
		}
		this.refit();
	}

	// ------------------------------------------------------------------ the title bar's buttons

	/**
	 * The camera button. The client takes the picture itself, at the end of its next frame -
	 * see Client.requestScreenshot, which explains why it cannot be done from here.
	 */
	public void onScreenshot() {
		if (this.shell instanceof Client) {
			((Client) this.shell).requestScreenshot();
		}
	}

	public void onToggleSidebar() {
		this.setSidebarVisible(!this.isSidebarVisible());
	}

	public boolean isSidebarOpen() {
		return this.isSidebarVisible();
	}

	/**
	 * Shows or hides the sidebar, shrinking the window back to the size of the game when it is
	 * hidden. BorderLayout leaves an invisible component out of its sizing, so a pack() is all it
	 * takes. Call on the event dispatch thread.
	 *
	 * THE MINIMUM SIZE IS LOWERED FIRST, and the order is the whole of it. The minimum includes
	 * whatever the sidebar is taking, so packing while the old one is still in force clamps the
	 * window at its old width and hiding the sidebar leaves a strip of empty background where it
	 * used to be. It did exactly that until the chevron gave a reason to check.
	 */
	public void setSidebarVisible(boolean visible) {
		if (this.sidebar == null || this.sidebar.isVisible() == visible) {
			return;
		}
		this.sidebar.setVisible(visible);
		if (this.titleBar != null) {
			// F8 and the chevron are the same switch; whichever was used, the arrow turns round.
			this.titleBar.sidebarChanged();
		}
		this.refit();
	}

	/**
	 * Fits the window round the game and the sidebar after the sidebar came, went or changed width.
	 *
	 * MAXIMISED, THE WINDOW STAYS PUT and the game gives the sidebar its room, as any program's
	 * side panel does. A pack() there would size a window the desktop still has marked as
	 * maximised to the game plus the sidebar, so the two would disagree about what the window is.
	 *
	 * OTHERWISE THE GAME KEEPS ITS SIZE and the window grows or shrinks by the sidebar - which
	 * means the game's size NOW, not the size the window opened at. pack() sizes the window from
	 * the game's preferred size, and that was only ever set when the display mode was applied, so
	 * a window dragged bigger snapped back to its opening size the moment the chevron was clicked.
	 *
	 * And a window that grows past the screen's right edge is moved back on, so the sidebar it
	 * was opened to show can be seen.
	 *
	 * Minimum BEFORE pack, always: see setSidebarVisible.
	 */
	private void refit() {
		this.applyMinimumSize();
		if (this.isMaximized() || (this.getExtendedState() & Frame.ICONIFIED) != 0) {
			this.validate();
			this.repaint();
			return;
		}
		if (this.isResizable() && this.shell.getWidth() > 0 && this.shell.getHeight() > 0) {
			this.shell.setPreferredSize(new Dimension(this.shell.getWidth(), this.shell.getHeight()));
		}
		this.pack();
		this.keepOnScreen();
	}

	/** Moves the window left (and up) until its right (and bottom) edge is on its screen again. */
	private void keepOnScreen() {
		try {
			GraphicsConfiguration gc = this.getGraphicsConfiguration();
			if (gc == null || !this.isShowing()) {
				return;
			}
			Rectangle screen = gc.getBounds();
			Insets taken = Toolkit.getDefaultToolkit().getScreenInsets(gc);
			Rectangle usable = new Rectangle(screen.x + taken.left, screen.y + taken.top,
				screen.width - taken.left - taken.right, screen.height - taken.top - taken.bottom);
			Rectangle at = this.getBounds();
			// The desktop's invisible borders are part of the bounds; let them hang off the edge.
			Insets in = this.getInsets();
			int x = at.x;
			int y = at.y;
			if (x + at.width - in.right > usable.x + usable.width) {
				x = usable.x + usable.width - at.width + in.right;
			}
			if (x + in.left < usable.x) {
				x = usable.x - in.left;
			}
			if (y + at.height - in.bottom > usable.y + usable.height) {
				y = usable.y + usable.height - at.height + in.bottom;
			}
			if (y < usable.y) {
				y = usable.y;
			}
			if (x != at.x || y != at.y) {
				this.setLocation(x, y);
			}
		} catch (Throwable ignored) {
			// No screen to measure against: leave the window where it is.
		}
	}

	public boolean hasSidebar() {
		return this.sidebar != null;
	}

	public boolean isSidebarVisible() {
		return this.sidebar != null && this.sidebar.isVisible();
	}

	/** Width the sidebar is taking up, which the window needs on top of the game's own minimum. */
	private int sidebarWidth() {
		return this.sidebar != null && this.sidebar.isVisible() ? this.sidebar.getPreferredSize().width : 0;
	}

	/**
	 * The smallest the window may be dragged to in resizable mode: the game's minimum plus the
	 * window's borders plus whatever the sidebar is taking. Without the sidebar's share, dragging
	 * the window in would squeeze the game below Layout.MIN_W and the panels would overlap.
	 *
	 * Only applies while resizable - a fixed window cannot be dragged at all, and giving it a
	 * minimum would stop pack() shrinking it back when the sidebar is hidden.
	 */
	private void applyMinimumSize() {
		if (!this.isResizable()) {
			this.setMinimumSize(null);
			return;
		}
		Insets in = this.getInsets();
		Insets chrome = this.chromeInsets();
		// DisplaySettings, not Layout, because a phone's screen is smaller than the smallest window
		// the panels can be laid out in - and there, the game is drawn scaled instead (Client).
		this.setMinimumSize(new Dimension(
			DisplaySettings.minWidth() + this.sidebarWidth() + in.left + in.right + chrome.left + chrome.right,
			DisplaySettings.minHeight() + in.top + in.bottom + chrome.top + chrome.bottom));
	}

	/**
	 * What the window spends on itself before the game gets any: the content pane's border and
	 * the drawn title bar.
	 *
	 * These used to be in getInsets(), which is where a decorated frame keeps its own border and
	 * bar. Undecorated, getInsets() reads zero and the chrome is a child and a border instead -
	 * so a minimum size built from getInsets() alone would be short by the height of the title
	 * bar, and dragging the window in would squeeze the game under Layout.MIN_H.
	 */
	private Insets chromeInsets() {
		Insets out = new Insets(0, 0, 0, 0);
		java.awt.Container content = this.getContentPane();
		if (content instanceof JComponent) {
			Insets border = ((JComponent) content).getInsets();
			out.top += border.top;
			out.bottom += border.bottom;
			out.left += border.left;
			out.right += border.right;
		}
		if (this.titleBar != null && this.titleBar.isVisible()) {
			out.top += this.titleBar.getPreferredSize().height;
		}
		return out;
	}

	/**
	 * Fixed: the 765x503 window 377 always had, which cannot be resized. Resizable: a window that
	 * can be dragged to any size from 765x503 up or maximised, opened at w x h (the size it was
	 * left at). Done on the event thread; the client picks up the new size at its next frame.
	 */
	public void setMode(final boolean resizable, final int w, final int h, final boolean maximized) {
		SwingUtilities.invokeLater(new Runnable() {
			public void run() {
				if (ViewBox.this.titleBar != null) {
					// Nothing to maximise to in fixed mode: the window is one size by definition.
					ViewBox.this.titleBar.setMaximiseAllowed(resizable);
				}
				if (resizable) {
					ViewBox.this.setResizable(true);
					ViewBox.this.styleChanged();
					ViewBox.this.shell.setPreferredSize(new Dimension(w, h));
					ViewBox.this.pack();
					ViewBox.this.applyMinimumSize();
					ViewBox.this.setLocationRelativeTo(null);
					if (maximized) {
						if (ViewBox.this.nativeFrame == null) {
							// Only an undecorated window needs telling where the taskbar is.
							TitleBar.limitMaximisedBounds(ViewBox.this);
						}
						ViewBox.this.setExtendedState(ViewBox.this.getExtendedState() | Frame.MAXIMIZED_BOTH);
					}
				} else {
					ViewBox.this.setExtendedState(Frame.NORMAL);
					ViewBox.this.setMinimumSize(null);
					ViewBox.this.setResizable(false);
					ViewBox.this.styleChanged();
					ViewBox.this.shell.setPreferredSize(new Dimension(Layout.FIXED_W, Layout.FIXED_H));
					ViewBox.this.pack();
				}
				ViewBox.this.shell.requestFocus();
			}
		});
	}

	/** setResizable changes the window's styles, so Windows is asked for the frame again. */
	private void styleChanged() {
		if (this.nativeFrame != null) {
			this.nativeFrame.frameChanged();
		}
	}

	public boolean isMaximized() {
		return (this.getExtendedState() & Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH;
	}

	public void update(Graphics g) {
		this.paint(g);
	}

	/**
	 * WHY super.paint IS HERE. This override is from when the frame WAS the game: hand the frame's
	 * paint straight to the shell and there is nothing else in the window to draw. But the method
	 * it overrides is Container.paint, which is the thing that walks the child list - so with the
	 * override in place and no super call, a lightweight Swing child is never painted by the
	 * window at all.
	 *
	 * The plugin sidebar is exactly that child, and it showed: the window opened with a black bar
	 * down the side, which filled in the moment the mouse went near it. A mouse-over repaints that
	 * component through its nearest heavyweight ancestor and never goes through the frame's paint,
	 * so hovering drew what the expose should have.
	 *
	 * The game shell is heavyweight and paints through its own peer, so it is unaffected by this
	 * and still gets its call below. Only an expose comes through here - a fresh window, an
	 * alt-tab, a resize - never the game's own frame loop, which blits through a Graphics it keeps.
	 * See tools/clienttests/SidebarPaintTest.java.
	 */
	public void paint(Graphics g) {
		super.paint(g);
		this.shell.paint(g);
	}
}
