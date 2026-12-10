package lostcity;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.Timer;

/**
 * The launcher's window: the mark on the left, what happens next on the right.
 *
 * PAINTED RATHER THAN BUILT OUT OF COMPONENTS, for the same reason {@link TitleBar} is. A JButton
 * is drawn by the player's look and feel - a grey Windows button, a blue macOS pill - and the one
 * thing this window must not look like is a Java dialog that wandered in. Everything below is one
 * panel, a few rectangles and two hit boxes.
 *
 * WHY IT IS LAID OUT ACROSS AND NOT DOWN. The obvious shape for a launcher is a tall poster -
 * badge, name, a panel with a button in it, a line of small print - and half the servers with a
 * launcher have exactly that, close enough to each other to be confused. This one reads left to
 * right instead: who we are on one side of a rule, what the button will do on the other, with the
 * plateau along the bottom of both. It is also the shape the artwork wants, the sigil being square
 * and heavy enough to hold a column of its own.
 *
 * THE WINDOW IS THE SAME CHROME AS THE GAME. It is undecorated with {@link TitleBar} on top, so
 * the launcher and the client have one title bar between them rather than two that drift. That is
 * also why TitleBar takes a null Actions: the screenshot and sidebar buttons are the game's.
 *
 * TWO STATES, and only the right-hand column changes between them: the Play button while it is
 * waiting to be pressed, and a bar in its place while something is happening. Failure is a dialog
 * over the top and not this class's business.
 *
 * WHAT'S NEW. When there are patch notes ({@link News}), the two lines of caption under Play give
 * way to the newest one's date and title and a "What's new" link, and the link opens a panel over
 * the right-hand column with all of them. The launcher opens that panel by itself once, the first
 * time it starts after notes the player has not seen; see Launcher.showNews.
 */
final class LauncherWindow {

	// 360 rather than 300: the Discord block below the caption needs the room, and the column
	// reads as a list of things you can do rather than a stack with no air in it.
	private static final int W = 580, H = 360;

	/** The rule between the two columns, and what sits either side of it. */
	private static final int DIVIDER_X = 236;
	private static final int MARK_CX = 116;
	private static final int COL_X = 270, COL_RIGHT = W - 24;
	private static final int COL_W = COL_RIGHT - COL_X;

	private static final int SIGIL_W = 148;
	private static final int WORDMARK_W = 186;

	/** The Play button, and the bar that takes its place. */
	private static final int ACTION_Y = 92, ACTION_H = 52;
	private static final int BAR_H = 12;

	private static final int HEADLINE_BASELINE = 64;
	private static final int CAPTION_BASELINE = 174;
	/** The Discord block: what it is, what you can do about it, and what just happened. */
	private static final int DISCORD_BASELINE = 220;
	private static final int DISCORD_ACTION_BASELINE = 236;
	private static final int DISCORD_MESSAGE_BASELINE = 254;
	private static final int DISCORD_LINE = 14;
	private static final int DEV_BASELINE = 296;
	private static final int FOOTER_RULE = H - 40;
	private static final int FOOTER_BASELINE = H - 15;

	/** How fast the indeterminate block crosses the bar, in pixels a frame at 40ms. */
	private static final int SWEEP_SPEED = 5;
	private static final int SWEEP_BLOCK = 120;

	/** The strip that stands in for the caption: the newest note, and the link to the rest. */
	private static final int NEWS_TITLE_BASELINE = CAPTION_BASELINE - 2;
	private static final int NEWS_LINK_BASELINE = CAPTION_BASELINE + 16;
	/** The What's new panel, over the right-hand column and a little wider than it. */
	private static final int PANEL_X = COL_X - 16, PANEL_Y = 36;
	private static final int PANEL_W = W - 12 - PANEL_X, PANEL_H = FOOTER_RULE - 6 - PANEL_Y;
	/** Where an entry's text starts, past its date. */
	private static final int PANEL_DATE_W = 44;
	private static final int PANEL_LINE = 14;
	/** Pixels the list moves per notch of the wheel: three lines, as a text box would. */
	private static final int PANEL_WHEEL = 3 * PANEL_LINE;
	private static final Color LINK = new Color(0x9A, 0x86, 0x84);
	private static final Color NEWS_DATE = new Color(0x8A, 0x76, 0x74);
	private static final Color NEWS_BODY = new Color(0xA8, 0x98, 0x96);
	private static final Color PANEL_BG = new Color(0x17, 0x10, 0x0F);

	interface Actions {

		void onPlay();

		/** The dev world, which only staff can get into and only staff are told about. */
		void onDev();

		/**
		 * Sign in with Discord, so the login screen offers the characters linked to it.
		 *
		 * EVERY ONE OF THESE WAITS ON SOMETHING - a browser, a person, an HTTP request - so none of
		 * them may be answered on the Swing thread. The launcher puts each on a thread of its own
		 * and reports back through setDiscord; this window only ever says a click happened.
		 */
		void onDiscordSignIn();

		/** Stop waiting for the browser. */
		void onDiscordCancel();

		/** The fallback for a machine where nothing may listen on a socket: type the code in. */
		void onDiscordCode();

		void onDiscordSignOut();
	}

	private final JFrame frame;
	private final Face face;
	private final Actions actions;
	private final String version;

	/** The line under the action: the countdown while waiting, the job while working. */
	private String status;
	private boolean busy;
	/** -1 while there is no size to measure against, else 0..1000. */
	private int permille = -1;
	private boolean choosable = true;

	private final Timer sweep;
	private int sweepAt;

	private Rectangle playBox = new Rectangle();
	private Rectangle devBox = new Rectangle();
	private boolean playHot, devHot;

	/** 0 idle, 1 waiting for the browser, 2 the website is showing a code to be typed in. */
	private int discordState;
	private boolean discordSignedIn;
	private int discordAccounts;
	/** The last thing that happened, in words for the player, or null for the standing caption. */
	private String discordMessage;
	private Rectangle discordBox = new Rectangle();
	private Rectangle discordActionBox = new Rectangle();
	private boolean discordHot, discordActionHot;

	/** The patch notes, newest first; empty while there are none, and then nothing about them shows. */
	private List<News.Entry> news = Collections.emptyList();
	/** How many of the first entries are new to this player, counted when the notes arrived. */
	private int newsFresh;
	/** Told every time the panel opens, so the launcher can note the entries as seen. */
	private Runnable newsSeen;
	private boolean newsOpen;
	/** How far the panel's list is scrolled, and how tall it was when last painted. */
	private int newsScroll, newsHeight;
	private Rectangle newsLinkBox = new Rectangle();
	private Rectangle newsCloseBox = new Rectangle();
	private boolean newsLinkHot, newsCloseHot;

	LauncherWindow(String title, String version, Actions actions) {
		this.actions = actions;
		this.version = version;
		this.face = new Face();

		this.frame = new JFrame(title);
		this.frame.setIconImages(Branding.icons());
		this.frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
		// The game's window is fixed and so is this one; two resizable windows read as two clients.
		this.frame.setResizable(false);
		this.frame.setLayout(new BorderLayout());

		TitleBar bar = decorate(title);
		this.frame.add(this.face, BorderLayout.CENTER);
		if (bar != null) {
			bar.setMaximiseAllowed(false);
		}

		this.sweep = new Timer(40, new ActionListener() {

			public void actionPerformed(ActionEvent event) {
				LauncherWindow.this.sweepAt += SWEEP_SPEED;
				LauncherWindow.this.face.repaint();
			}
		});

		// ENTER STILL PLAYS. The old window made World 1 the root pane's default button, which a
		// painted button cannot be - so the keystroke is bound directly, or a player who has
		// always pressed Enter would find it does nothing.
		this.frame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
			.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "play");
		this.frame.getRootPane().getActionMap().put("play", new AbstractAction() {

			public void actionPerformed(ActionEvent event) {
				if (LauncherWindow.this.choosable && !LauncherWindow.this.busy) {
					LauncherWindow.this.actions.onPlay();
				}
			}
		});
		// Escape closes the What's new panel, as it closes any panel that opened by itself.
		this.frame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
			.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeNews");
		this.frame.getRootPane().getActionMap().put("closeNews", new AbstractAction() {

			public void actionPerformed(ActionEvent event) {
				LauncherWindow.this.closeNews();
			}
		});

		this.frame.pack();
		this.frame.setLocationRelativeTo(null);
		this.frame.setVisible(true);
		this.frame.toFront();
	}

	/**
	 * Turns the desktop's title bar off and puts ours there, or leaves the real one if the
	 * desktop refuses - the same bargain the client's ViewBox strikes, and for the same reason:
	 * a launcher that will not open is worse than one with the wrong title bar.
	 */
	private TitleBar decorate(String title) {
		try {
			this.frame.setUndecorated(true);
		} catch (Throwable error) {
			return null;
		}
		TitleBar bar = new TitleBar(this.frame, title, null);
		this.frame.add(bar, BorderLayout.NORTH);
		this.face.setBorder(BorderFactory.createMatteBorder(0, 1, 1, 1, Theme.BORDER));
		return bar;
	}

	JFrame frame() {
		return this.frame;
	}

	/** The line under the action area. Does not change which state the window is in. */
	void setStatus(String text) {
		this.status = text;
		this.face.repaint();
	}

	/** Swaps the Play button for a bar, sweeping rather than filling until there is a size. */
	void setBusy(String text) {
		this.status = text;
		this.busy = true;
		this.permille = -1;
		this.startSweep(true);
		this.face.repaint();
	}

	void setProgress(int permille) {
		this.busy = true;
		this.permille = permille;
		this.startSweep(false);
		this.face.repaint();
	}

	/** Back to the Play button - after a dev world that could not be reached, say. */
	void setChoosing(String text) {
		this.status = text;
		this.busy = false;
		this.startSweep(false);
		this.face.repaint();
	}

	/**
	 * What the Discord block says. Called from the launcher's threads through its own run(), so it
	 * is always on the Swing thread by the time it gets here.
	 *
	 * `code` IS NOT A FAILURE. It means the loopback socket could not be bound - a firewall, an
	 * antivirus, a locked-down machine - so the website is printing a code instead and this offers
	 * somewhere to put it. Shown in the same place and the same colour as everything else here,
	 * because to the player it is simply the other half of the same sign-in.
	 */
	void setDiscord(boolean signedIn, int accounts, String message, boolean code) {
		this.discordSignedIn = signedIn;
		this.discordAccounts = accounts;
		this.discordMessage = message;
		this.discordState = code ? 2 : 0;
		this.face.repaint();
	}

	/** The browser is open and nothing can be done here but wait, or cancel. */
	void setDiscordWaiting(String message) {
		this.discordState = 1;
		this.discordMessage = message;
		this.face.repaint();
	}

	/** Whether Play and the dev link answer a click at all. */
	void setChoosable(boolean choosable) {
		this.choosable = choosable;
		this.face.repaint();
	}

	/**
	 * The patch notes to show, newest first, and how many of the first ones are new to this
	 * player. `seen` is run each time the panel opens. An empty list takes the strip away again.
	 */
	void setNews(List<News.Entry> entries, int fresh, Runnable seen) {
		this.news = entries == null ? Collections.<News.Entry>emptyList() : new ArrayList<News.Entry>(entries);
		this.newsFresh = Math.max(0, Math.min(fresh, this.news.size()));
		this.newsSeen = seen;
		if (this.news.isEmpty()) {
			this.newsOpen = false;
		}
		this.face.repaint();
	}

	/** Opens the What's new panel at the top of its list. Does nothing while there are no notes. */
	void openNews() {
		if (this.news.isEmpty()) {
			return;
		}
		this.newsOpen = true;
		this.newsScroll = 0;
		this.playHot = false;
		this.devHot = false;
		this.discordHot = false;
		this.discordActionHot = false;
		this.newsLinkHot = false;
		this.face.setCursor(Cursor.getDefaultCursor());
		if (this.newsSeen != null) {
			this.newsSeen.run();
		}
		this.face.repaint();
	}

	void closeNews() {
		if (!this.newsOpen) {
			return;
		}
		this.newsOpen = false;
		this.newsCloseHot = false;
		this.face.setCursor(Cursor.getDefaultCursor());
		this.face.repaint();
	}

	boolean newsOpen() {
		return this.newsOpen;
	}

	void dispose() {
		this.sweep.stop();
		this.frame.setVisible(false);
		this.frame.dispose();
	}

	private void startSweep(boolean on) {
		if (on && !this.sweep.isRunning()) {
			this.sweepAt = -SWEEP_BLOCK;
			this.sweep.start();
		} else if (!on && this.sweep.isRunning()) {
			this.sweep.stop();
		}
	}

	// ------------------------------------------------------------------ the face

	private final class Face extends JPanel {

		Face() {
			this.setPreferredSize(new Dimension(W, H));
			this.setOpaque(true);
			this.addMouseListener(new MouseAdapter() {

				public void mouseClicked(MouseEvent event) {
					Face.this.click(event);
				}

				public void mouseExited(MouseEvent event) {
					LauncherWindow.this.playHot = false;
					LauncherWindow.this.devHot = false;
					LauncherWindow.this.newsLinkHot = false;
					LauncherWindow.this.newsCloseHot = false;
					Face.this.repaint();
				}
			});
			this.addMouseWheelListener(new MouseWheelListener() {

				public void mouseWheelMoved(MouseWheelEvent event) {
					if (LauncherWindow.this.newsOpen) {
						LauncherWindow.this.newsScroll += event.getWheelRotation() * PANEL_WHEEL;
						Face.this.repaint();
					}
				}
			});
			this.addMouseMotionListener(new MouseMotionAdapter() {

				public void mouseMoved(MouseEvent event) {
					Face.this.hover(event);
				}
			});
		}

		private boolean live() {
			return LauncherWindow.this.choosable && !LauncherWindow.this.busy;
		}

		private void hover(MouseEvent event) {
			// WITH THE PANEL OPEN, ONLY THE PANEL ANSWERS. What it covers cannot be seen, so it
			// must not light up or take a click either.
			if (LauncherWindow.this.newsOpen) {
				boolean close = LauncherWindow.this.newsCloseBox.contains(event.getPoint());
				if (close != LauncherWindow.this.newsCloseHot) {
					LauncherWindow.this.newsCloseHot = close;
					this.setCursor(Cursor.getPredefinedCursor(close ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
					this.repaint();
				}
				return;
			}
			boolean link = LauncherWindow.this.newsLinkBox.contains(event.getPoint());
			if (link != LauncherWindow.this.newsLinkHot) {
				LauncherWindow.this.newsLinkHot = link;
				this.repaint();
			}
			boolean play = this.live() && LauncherWindow.this.playBox.contains(event.getPoint());
			boolean dev = LauncherWindow.this.choosable && LauncherWindow.this.devBox.contains(event.getPoint());
			boolean discord = LauncherWindow.this.discordBox.contains(event.getPoint());
			boolean discordAction = LauncherWindow.this.discordActionBox.contains(event.getPoint());
			if (play == LauncherWindow.this.playHot && dev == LauncherWindow.this.devHot
				&& discord == LauncherWindow.this.discordHot && discordAction == LauncherWindow.this.discordActionHot) {
				this.setCursor(Cursor.getPredefinedCursor(play || dev || discord || discordAction || link
					? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
				return;
			}
			LauncherWindow.this.playHot = play;
			LauncherWindow.this.devHot = dev;
			LauncherWindow.this.discordHot = discord;
			LauncherWindow.this.discordActionHot = discordAction;
			this.setCursor(Cursor.getPredefinedCursor(play || dev || discord || discordAction || link
				? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
			this.repaint();
		}

		private void click(MouseEvent event) {
			if (LauncherWindow.this.newsOpen) {
				if (LauncherWindow.this.newsCloseBox.contains(event.getPoint())) {
					LauncherWindow.this.closeNews();
				}
				return;
			}
			if (LauncherWindow.this.newsLinkBox.contains(event.getPoint())) {
				LauncherWindow.this.openNews();
				return;
			}
			if (this.live() && LauncherWindow.this.playBox.contains(event.getPoint())) {
				LauncherWindow.this.actions.onPlay();
			} else if (LauncherWindow.this.choosable && LauncherWindow.this.devBox.contains(event.getPoint())) {
				LauncherWindow.this.actions.onDev();
			} else if (LauncherWindow.this.discordBox.contains(event.getPoint())) {
				// The headline of the block only does anything when it is an invitation to sign in;
				// when it is reporting what is signed in, the action is the line below it.
				// NOT "Waiting for your browser" again - that is the headline this click puts up.
				// The line underneath is for the thing the player has to go and do.
				LauncherWindow.this.setDiscordWaiting("Authorise Death Plateau in the page that just opened.");
				LauncherWindow.this.actions.onDiscordSignIn();
			} else if (LauncherWindow.this.discordActionBox.contains(event.getPoint())) {
				if (LauncherWindow.this.discordState == 1) {
					LauncherWindow.this.setDiscord(LauncherWindow.this.discordSignedIn,
						LauncherWindow.this.discordAccounts, "Sign-in cancelled.", false);
					LauncherWindow.this.actions.onDiscordCancel();
				} else if (LauncherWindow.this.discordState == 2) {
					LauncherWindow.this.actions.onDiscordCode();
				} else if (LauncherWindow.this.discordSignedIn) {
					LauncherWindow.this.actions.onDiscordSignOut();
				}
			}
		}

		protected void paintComponent(Graphics g) {
			Graphics2D g2 = (Graphics2D) g.create();
			Art.smooth(g2);
			int w = this.getWidth();
			int h = this.getHeight();
			Art.vignette(g2, w, h, 120);
			Art.ridge(g2, w, h);

			this.mark(g2);
			this.divider(g2);
			this.column(g2);
			this.footer(g2, w, h);
			if (LauncherWindow.this.newsOpen) {
				this.panel(g2);
			}
			g2.dispose();
		}

		/** The left-hand column: the sigil, and the name under it. */
		private void mark(Graphics2D g2) {
			int bottom = Art.image(g2, Branding.sigil(), MARK_CX, 30, SIGIL_W);
			Art.image(g2, Branding.wordmark(), MARK_CX, bottom + 10, WORDMARK_W);
		}

		/**
		 * The rule between the columns, faded out at both ends.
		 *
		 * A line that stops dead against the background draws attention to its own ends; this one
		 * is a gradient to the backdrop, so it reads as a division rather than as a drawn object.
		 */
		private void divider(Graphics2D g2) {
			int top = 40, bottom = FOOTER_RULE - 10;
			Graphics2D line = (Graphics2D) g2.create();
			line.setPaint(new GradientPaint(
				0, top, new Color(0x3A, 0x22, 0x20, 0),
				0, (top + bottom) / 2, new Color(0x4A, 0x2C, 0x29)));
			line.fillRect(DIVIDER_X, top, 1, (bottom - top) / 2);
			line.setPaint(new GradientPaint(
				0, (top + bottom) / 2, new Color(0x4A, 0x2C, 0x29),
				0, bottom, new Color(0x3A, 0x22, 0x20, 0)));
			line.fillRect(DIVIDER_X, (top + bottom) / 2, 1, (bottom - top) / 2);
			line.dispose();
		}

		/** The right-hand column: what the button will do, the button, and the words under it. */
		private void column(Graphics2D g2) {
			// THE HEADLINE IS THE WORLD, not a greeting: this window's whole job is to start one,
			// and which one is the only thing about it a player cannot see from the artwork.
			String headline = LauncherWindow.this.busy && LauncherWindow.this.status != null
				? LauncherWindow.this.status
				: "World 1";
			g2.setFont(Theme.FONT_BOLD.deriveFont(14f));
			g2.setColor(LauncherWindow.this.busy ? Theme.TEXT : Color.WHITE);
			g2.drawString(headline, COL_X, HEADLINE_BASELINE);

			if (LauncherWindow.this.busy && LauncherWindow.this.permille >= 0) {
				String percent = (LauncherWindow.this.permille / 10) + "%";
				g2.setColor(Theme.ACCENT_BRIGHT);
				g2.drawString(percent, COL_RIGHT - g2.getFontMetrics().stringWidth(percent), HEADLINE_BASELINE);
			}

			g2.setColor(new Color(0x33, 0x22, 0x20));
			g2.drawLine(COL_X, HEADLINE_BASELINE + 12, COL_RIGHT, HEADLINE_BASELINE + 12);

			if (LauncherWindow.this.busy) {
				LauncherWindow.this.playBox = new Rectangle();
				this.bar(g2);
			} else {
				LauncherWindow.this.playBox = new Rectangle(COL_X, ACTION_Y, COL_W, ACTION_H);
				this.play(g2);
			}
			this.caption(g2);
			this.discord(g2);
			this.dev(g2);
		}

		/**
		 * SIGN IN WITH DISCORD, which is about the login screen and not about this window - so it
		 * sits under the caption as a line of its own rather than competing with Play.
		 *
		 * WHAT IT SAYS WHEN SIGNED IN IS A COUNT, not a Discord name. The launcher is never told the
		 * name (the website answers with character names and nothing else, and the paste path
		 * carries no name at all), and a count is the thing a player wants to check anyway: whether
		 * their characters are going to be offered on the next computer.
		 */
		private void discord(Graphics2D g2) {
			g2.setFont(Theme.FONT_SMALL);
			FontMetrics fm = g2.getFontMetrics();
			int state = LauncherWindow.this.discordState;
			boolean signedIn = LauncherWindow.this.discordSignedIn;

			String head = state == 1 ? "Waiting for your browser..."
				: signedIn ? (LauncherWindow.this.discordAccounts == 1
					? "Discord: 1 character linked"
					: "Discord: " + LauncherWindow.this.discordAccounts + " characters linked")
				: "Sign in with Discord \u203a";
			// Only an invitation is a link. The report of what is signed in is text, and its action
			// is Sign out below it.
			boolean headLive = state == 0 && !signedIn;
			int headWidth = fm.stringWidth(head);
			LauncherWindow.this.discordBox = headLive
				? new Rectangle(COL_X - 4, DISCORD_BASELINE - fm.getAscent() - 3, headWidth + 8, fm.getHeight() + 6)
				: new Rectangle();
			boolean headHot = headLive && LauncherWindow.this.discordHot;
			g2.setColor(headHot ? Theme.ACCENT_BRIGHT : headLive ? new Color(0x9A, 0x86, 0x84) : Theme.TEXT_DIM);
			g2.drawString(head, COL_X, DISCORD_BASELINE);
			if (headHot) {
				g2.drawLine(COL_X, DISCORD_BASELINE + 2, COL_X + headWidth, DISCORD_BASELINE + 2);
			}

			String action = state == 1 ? "Cancel"
				: state == 2 ? "Enter the code \u203a"
				: signedIn ? "Sign out" : null;
			if (action == null) {
				LauncherWindow.this.discordActionBox = new Rectangle();
				// Nothing signed in and nothing happening: say what the thing is for, once.
				g2.setColor(new Color(0x6A, 0x5A, 0x58));
				g2.drawString("Your characters follow you between computers", COL_X, DISCORD_ACTION_BASELINE);
			} else {
				int width = fm.stringWidth(action);
				LauncherWindow.this.discordActionBox = new Rectangle(COL_X - 4,
					DISCORD_ACTION_BASELINE - fm.getAscent() - 3, width + 8, fm.getHeight() + 6);
				boolean hot = LauncherWindow.this.discordActionHot;
				g2.setColor(hot ? Theme.ACCENT_BRIGHT : new Color(0x8A, 0x76, 0x74));
				g2.drawString(action, COL_X, DISCORD_ACTION_BASELINE);
				if (hot) {
					g2.drawLine(COL_X, DISCORD_ACTION_BASELINE + 2, COL_X + width, DISCORD_ACTION_BASELINE + 2);
				}
			}

			// WHAT JUST HAPPENED, wrapped over at most two lines. These sentences are written for a
			// player rather than for a log - "No characters are linked to your Discord yet - type
			// ::discord in game to link one" is the whole of what somebody in that position needs -
			// and a sentence that long does not fit a 286 pixel column on one line.
			String message = LauncherWindow.this.discordMessage;
			if (message == null || message.length() == 0) {
				// "" is a sign-in that worked and has nothing to add: the headline above already
				// says how many characters are linked. See DiscordSignIn.finish.
				return;
			}
			g2.setColor(new Color(0x7A, 0x66, 0x64));
			int y = DISCORD_MESSAGE_BASELINE;
			String rest = message;
			for (int line = 0; line < 2 && rest.length() > 0; line++) {
				int cut = fit(fm, rest, COL_W);
				g2.drawString(rest.substring(0, cut).trim(), COL_X, y);
				rest = rest.substring(cut).trim();
				y += DISCORD_LINE;
			}
		}

		/**
		 * How much of `text` fits in `width`, broken at a space where there is one.
		 *
		 * Java 8 has no line breaker worth the LineBreakMeasurer ceremony for two lines of small
		 * print, and a message cut mid-word reads as a message that was truncated by accident.
		 */
		private int fit(FontMetrics fm, String text, int width) {
			if (fm.stringWidth(text) <= width) {
				return text.length();
			}
			int cut = text.length();
			while (cut > 1 && fm.stringWidth(text.substring(0, cut)) > width) {
				cut--;
			}
			int space = text.lastIndexOf(' ', cut);
			return space > width / 20 ? space : cut;
		}

		private void play(Graphics2D g2) {
			boolean on = LauncherWindow.this.choosable;
			boolean hot = LauncherWindow.this.playHot && on;
			Color top = on ? (hot ? new Color(0xC8, 0x3E, 0x30) : Theme.ACCENT) : new Color(0x42, 0x2C, 0x2B);
			Color bottom = on ? (hot ? new Color(0x86, 0x20, 0x19) : new Color(0x6E, 0x1A, 0x14)) : new Color(0x2C, 0x20, 0x1F);
			g2.setPaint(new GradientPaint(0, ACTION_Y, top, 0, ACTION_Y + ACTION_H, bottom));
			g2.fillRect(COL_X, ACTION_Y, COL_W, ACTION_H);

			// A SQUARE BUTTON WITH ONE LIT EDGE. Rounded corners and a full outline are what every
			// launcher's button has; this is the sigil's own language - a hard edge with the red
			// catching along the top of it.
			g2.setColor(on ? new Color(0xE4, 0x74, 0x64) : new Color(0x4E, 0x38, 0x36));
			g2.drawLine(COL_X, ACTION_Y, COL_X + COL_W - 1, ACTION_Y);
			g2.setColor(on ? new Color(0x5A, 0x12, 0x0D) : new Color(0x24, 0x1A, 0x19));
			g2.drawLine(COL_X, ACTION_Y + ACTION_H - 1, COL_X + COL_W - 1, ACTION_Y + ACTION_H - 1);

			g2.setFont(Theme.FONT_BOLD.deriveFont(Font.BOLD, 20f));
			g2.setColor(on ? Color.WHITE : new Color(0x80, 0x72, 0x70));
			FontMetrics fm = g2.getFontMetrics();
			String text = "PLAY";
			// Letter-spaced by hand: a 20pt bold word in a 286px bar looks lost without it, and
			// Java 8 has no tracking attribute worth the Map it needs.
			int spacing = 6;
			int width = fm.stringWidth(text) + spacing * (text.length() - 1);
			int x = COL_X + (COL_W - width) / 2;
			int baseline = ACTION_Y + (ACTION_H + fm.getAscent() - fm.getDescent()) / 2;
			for (int i = 0; i < text.length(); i++) {
				String ch = text.substring(i, i + 1);
				g2.drawString(ch, x, baseline);
				x += fm.stringWidth(ch) + spacing;
			}
		}

		/**
		 * A slim bar where the button was, not a filled copy of it.
		 *
		 * The percentage is up on the headline rather than written inside the track: a number
		 * sitting on a moving fill has to be legible against both halves of it, which is why it
		 * ends up white and heavy, and that is a lot of weight for a progress bar to carry.
		 */
		private void bar(Graphics2D g2) {
			int y = ACTION_Y + (ACTION_H - BAR_H) / 2;
			g2.setColor(new Color(0x16, 0x10, 0x0F));
			g2.fillRect(COL_X, y, COL_W, BAR_H);

			Graphics2D clip = (Graphics2D) g2.create();
			clip.clip(new RoundRectangle2D.Float(COL_X + 1, y + 1, COL_W - 2, BAR_H - 2, 1, 1));
			clip.setPaint(new GradientPaint(0, y, Theme.ACCENT_BRIGHT, 0, y + BAR_H, new Color(0x6E, 0x1A, 0x14)));
			int permille = LauncherWindow.this.permille;
			if (permille >= 0) {
				clip.fillRect(COL_X + 1, y + 1, (COL_W - 2) * permille / 1000, BAR_H - 2);
			} else {
				// Nothing to measure: a block crossing the track, which says "working" without
				// claiming a fraction nobody knows.
				int at = COL_X + 1 + mod(LauncherWindow.this.sweepAt, COL_W + SWEEP_BLOCK) - SWEEP_BLOCK;
				clip.fillRect(at, y + 1, SWEEP_BLOCK, BAR_H - 2);
			}
			clip.dispose();

			g2.setColor(new Color(0x3A, 0x26, 0x24));
			g2.drawRect(COL_X, y, COL_W - 1, BAR_H - 1);
		}

		/**
		 * Two lines under the action: what the launcher is for, or whatever it is doing instead.
		 *
		 * The status takes the first line while the window is waiting, which is where the
		 * countdown to World 1 appears - it belongs beside the button it is about to press.
		 */
		private void caption(Graphics2D g2) {
			g2.setFont(Theme.FONT_SMALL);
			g2.setColor(Theme.TEXT_DIM);
			boolean waiting = !LauncherWindow.this.busy && LauncherWindow.this.status != null;
			if (waiting) {
				LauncherWindow.this.newsLinkBox = new Rectangle();
				g2.drawString(LauncherWindow.this.status, COL_X, CAPTION_BASELINE);
			} else if (!LauncherWindow.this.news.isEmpty()) {
				this.strip(g2);
			} else {
				LauncherWindow.this.newsLinkBox = new Rectangle();
				g2.drawString("Keeps the client and the cache up to date,", COL_X, CAPTION_BASELINE);
				g2.drawString("then starts the game.", COL_X, CAPTION_BASELINE + 16);
			}
		}

		/**
		 * THE NEWEST NOTE IN THE CAPTION'S PLACE: a NEW tag if it is new to this player, its date
		 * and its title, and under it the link to the rest with how many are new.
		 *
		 * The caption it replaces said what the launcher does, which nobody needs telling twice;
		 * what changed in the game since they last played is worth the same two lines.
		 */
		private void strip(Graphics2D g2) {
			News.Entry top = LauncherWindow.this.news.get(0);
			int x = COL_X;
			if (LauncherWindow.this.newsFresh > 0) {
				x = tag(g2, x, NEWS_TITLE_BASELINE) + 8;
			}
			g2.setFont(Theme.FONT_SMALL);
			g2.setColor(NEWS_DATE);
			String date = top.shortDate();
			g2.drawString(date, x, NEWS_TITLE_BASELINE);
			x += g2.getFontMetrics().stringWidth(date) + 8;
			g2.setFont(Theme.FONT_BOLD);
			g2.setColor(Color.WHITE);
			g2.drawString(ellipsis(g2.getFontMetrics(), top.title, COL_RIGHT - x), x, NEWS_TITLE_BASELINE);

			g2.setFont(Theme.FONT_SMALL);
			FontMetrics fm = g2.getFontMetrics();
			String more = "What's new \u203a";
			int width = fm.stringWidth(more);
			LauncherWindow.this.newsLinkBox = new Rectangle(COL_X - 4, NEWS_LINK_BASELINE - fm.getAscent() - 3,
				width + 8, fm.getHeight() + 6);
			boolean hot = LauncherWindow.this.newsLinkHot;
			g2.setColor(hot ? Theme.ACCENT_BRIGHT : LINK);
			g2.drawString(more, COL_X, NEWS_LINK_BASELINE);
			if (hot) {
				g2.drawLine(COL_X, NEWS_LINK_BASELINE + 2, COL_X + width, NEWS_LINK_BASELINE + 2);
			}
			int fresh = LauncherWindow.this.newsFresh;
			if (fresh > 0) {
				g2.setColor(new Color(0x6A, 0x5A, 0x58));
				String count = fresh == 1 ? "1 new since last time" : fresh + " new since last time";
				g2.drawString(ellipsis(fm, count, COL_RIGHT - COL_X - width - 10), COL_X + width + 10, NEWS_LINK_BASELINE);
			}
		}

		/**
		 * THE WHAT'S NEW PANEL, over the right-hand column: every note, newest first, scrolled with
		 * the wheel and closed with Close or Escape.
		 *
		 * While the launcher is busy behind it - an update downloading, the game starting - the
		 * panel's last line says what is happening, because the bar that would say it is under the
		 * panel.
		 */
		private void panel(Graphics2D g2) {
			int px = PANEL_X, py = PANEL_Y, pw = PANEL_W, ph = PANEL_H;
			g2.setColor(new Color(0, 0, 0, 120));
			g2.fillRect(px + 3, py + 4, pw, ph);
			g2.setColor(PANEL_BG);
			g2.fillRect(px, py, pw, ph);
			g2.setColor(new Color(0x3A, 0x26, 0x24));
			g2.drawRect(px, py, pw - 1, ph - 1);
			// The Play button's lit top edge, so the panel reads as the same family of thing.
			g2.setColor(new Color(0xE4, 0x74, 0x64));
			g2.drawLine(px, py, px + pw - 1, py);

			int x = px + 16, right = px + pw - 22;
			g2.setFont(Theme.FONT_BOLD.deriveFont(14f));
			g2.setColor(Color.WHITE);
			g2.drawString("What's new", x, py + 28);

			g2.setFont(Theme.FONT_SMALL);
			FontMetrics small = g2.getFontMetrics();
			String close = "Close \u00d7";
			int cw = small.stringWidth(close);
			int cx = px + pw - 16 - cw;
			LauncherWindow.this.newsCloseBox = new Rectangle(cx - 4, py + 28 - small.getAscent() - 3, cw + 8, small.getHeight() + 6);
			g2.setColor(LauncherWindow.this.newsCloseHot ? Theme.ACCENT_BRIGHT : LINK);
			g2.drawString(close, cx, py + 28);
			g2.setColor(new Color(0x33, 0x22, 0x20));
			g2.drawLine(x, py + 40, px + pw - 16, py + 40);

			int listTop = py + 46, listBottom = py + ph - 26, view = listBottom - listTop;
			int textX = x + PANEL_DATE_W, textW = right - textX;

			// Laid out first and drawn second: the scroll has to be clamped against the height
			// before anything is placed by it.
			FontMetrics bold = g2.getFontMetrics(Theme.FONT_BOLD);
			List<List<String>> bodies = new ArrayList<List<String>>();
			int height = 16;
			for (News.Entry e : LauncherWindow.this.news) {
				List<String> lines = lines(small, e.body, textW);
				bodies.add(lines);
				height += 16 + lines.size() * PANEL_LINE + 12;
			}
			LauncherWindow.this.newsHeight = height;
			int max = Math.max(0, height - view);
			LauncherWindow.this.newsScroll = Math.max(0, Math.min(LauncherWindow.this.newsScroll, max));
			int scroll = LauncherWindow.this.newsScroll;

			Graphics2D list = (Graphics2D) g2.create();
			list.clipRect(px + 1, listTop, pw - 2, view);
			int y = listTop + 16 - scroll;
			for (int i = 0; i < LauncherWindow.this.news.size(); i++) {
				News.Entry e = LauncherWindow.this.news.get(i);
				list.setFont(Theme.FONT_SMALL);
				list.setColor(i < LauncherWindow.this.newsFresh ? Theme.ACCENT_BRIGHT : NEWS_DATE);
				list.drawString(e.shortDate(), x, y);
				list.setFont(Theme.FONT_BOLD);
				list.setColor(Color.WHITE);
				list.drawString(ellipsis(bold, e.title, textW), textX, y);
				list.setFont(Theme.FONT_SMALL);
				list.setColor(NEWS_BODY);
				int ly = y + 16;
				for (String line : bodies.get(i)) {
					list.drawString(line, textX, ly);
					ly += PANEL_LINE;
				}
				y = ly + 12;
			}
			// More below: fade the list out rather than cut it dead, so it reads as scrollable.
			if (scroll < max) {
				list.setPaint(new GradientPaint(0, listBottom - 30, new Color(0x17, 0x10, 0x0F, 0), 0, listBottom, PANEL_BG));
				list.fillRect(px + 1, listBottom - 30, pw - 2, 30);
			}
			list.dispose();

			if (max > 0) {
				int sx = px + pw - 10, track = view - 8;
				int thumb = Math.max(20, track * view / height);
				int at = (track - thumb) * scroll / max;
				g2.setColor(new Color(0x24, 0x1A, 0x19));
				g2.fillRect(sx, listTop + 4, 3, track);
				g2.setColor(new Color(0x5A, 0x3C, 0x38));
				g2.fillRect(sx, listTop + 4 + at, 3, thumb);
			}

			if (LauncherWindow.this.busy && LauncherWindow.this.status != null) {
				String doing = LauncherWindow.this.status;
				if (LauncherWindow.this.permille >= 0) {
					doing += "  " + (LauncherWindow.this.permille / 10) + "%";
				}
				g2.setFont(Theme.FONT_SMALL);
				g2.setColor(Theme.TEXT_DIM);
				g2.drawString(ellipsis(small, doing, pw - 32), x, py + ph - 9);
			}
		}

		/** A small red NEW tag with its left edge at x. Returns its right edge. */
		private int tag(Graphics2D g2, int x, int baseline) {
			g2.setFont(Theme.FONT_BOLD.deriveFont(Font.BOLD, 9f));
			FontMetrics fm = g2.getFontMetrics();
			String text = "NEW";
			int tw = fm.stringWidth(text) + 8, th = fm.getAscent() + 3;
			g2.setColor(Theme.ACCENT);
			g2.fillRect(x, baseline - th + 2, tw, th);
			g2.setColor(Color.WHITE);
			g2.drawString(text, x + 4, baseline);
			return x + tw;
		}

		/** `text` broken into lines of at most `width`, at spaces where it can be. */
		private List<String> lines(FontMetrics fm, String text, int width) {
			List<String> out = new ArrayList<String>();
			String rest = text.trim();
			while (rest.length() > 0) {
				int cut = fit(fm, rest, width);
				out.add(rest.substring(0, cut).trim());
				rest = rest.substring(cut).trim();
			}
			return out;
		}

		/** `text` cut to `width` with an ellipsis, or whole if it fits. */
		private String ellipsis(FontMetrics fm, String text, int width) {
			if (fm.stringWidth(text) <= width) {
				return text;
			}
			String s = text;
			while (s.length() > 0 && fm.stringWidth(s + "\u2026") > width) {
				s = s.substring(0, s.length() - 1);
			}
			return s.trim() + "\u2026";
		}

		/**
		 * STAFF ONLY, AND QUIET ABOUT IT. The dev world is not for players and a second button
		 * beside Play would invite everyone to try it, so it is a line of small print under the
		 * column - findable by anyone told where to look, ignorable by everyone else.
		 */
		private void dev(Graphics2D g2) {
			g2.setFont(Theme.FONT_SMALL);
			FontMetrics fm = g2.getFontMetrics();
			String text = "Dev world ›";
			int width = fm.stringWidth(text);
			LauncherWindow.this.devBox = new Rectangle(COL_X - 4, DEV_BASELINE - fm.getAscent() - 3, width + 8, fm.getHeight() + 6);
			boolean hot = LauncherWindow.this.devHot && LauncherWindow.this.choosable;
			g2.setColor(hot ? Theme.ACCENT_BRIGHT : new Color(0x6A, 0x5A, 0x58));
			g2.drawString(text, COL_X, DEV_BASELINE);
			if (hot) {
				g2.drawLine(COL_X, DEV_BASELINE + 2, COL_X + width, DEV_BASELINE + 2);
			}
		}

		private void footer(Graphics2D g2, int w, int h) {
			g2.setColor(new Color(0x26, 0x18, 0x17));
			g2.drawLine(24, FOOTER_RULE, w - 24, FOOTER_RULE);

			// THE SLOGAN, NOT A WEB ADDRESS. There was a made-up domain here - deathplateau.com -
			// which is in none of these repositories and does not resolve, invented because the
			// layout had a slot shaped like a link. It shipped in client-144 and players were
			// shown it for three releases. If there is ever a real site it belongs here; until
			// then this says something true, and in the colour the branding already chose for it.
			g2.setFont(Theme.FONT_SMALL);
			g2.setColor(new Color(Branding.SLOGAN_COLOUR));
			g2.drawString(Branding.SLOGAN, 24, FOOTER_BASELINE);

			g2.setColor(new Color(0x5E, 0x50, 0x4E));
			String right = "Launcher v" + LauncherWindow.this.version;
			g2.drawString(right, w - 24 - g2.getFontMetrics().stringWidth(right), FOOTER_BASELINE);
		}
	}

	/** Java's % keeps the sign, and the sweep starts negative so the block slides in from the left. */
	private static int mod(int value, int by) {
		int m = value % by;
		return m < 0 ? m + by : m;
	}
}
