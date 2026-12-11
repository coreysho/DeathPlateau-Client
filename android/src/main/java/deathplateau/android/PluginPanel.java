package deathplateau.android;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.PluginManager;

/**
 * THE PLUGIN SIDEBAR, ON A PHONE. The desktop's is Swing, which a phone does not have, so this is
 * the same five pages built from android.widget: the plugin list with each plugin's settings, the
 * plugins' own pages (XP tracker, loot tracker, notes and the rest), the DP settings, the display
 * and the settings profiles. It reads and writes through exactly the calls the Swing sidebar makes
 * (see the comment on each page), so a plugin needs nothing new to show up here.
 *
 * It slides in from the right over the game, which carries on underneath and still takes touches
 * on the part of the screen the panel leaves.
 *
 * THREADS. This is the main thread. Anything that changes the game goes through the plugin
 * manager's queue (invokeOnClientThread), which the game thread drains every tick, exactly as the
 * Swing sidebar's writes do; answers come back here through {@link #ui}. The manager's change
 * listener and panel opener are this panel's while it exists: there is no Swing sidebar on a phone
 * to share them with (Client.attachPluginSidebar returns at once without a window).
 */
final class PluginPanel extends FrameLayout {

	/** One page of the panel. Built on the main thread, rebuilt by {@link #refresh}. */
	abstract static class Tab {

		final PluginPanel panel;
		final PanelUi ui;

		Tab(PluginPanel panel) {
			this.panel = panel;
			this.ui = panel.ui;
		}

		abstract String title();

		/** What sits above the scrolling list and is not rebuilt with it (a search box), or null. */
		View header() {
			return null;
		}

		/** Fills the body (already emptied) from the current state. */
		abstract void build(LinearLayout body, PluginManager manager);

		/**
		 * A short description of what the page shows, read every second while it is open; the page
		 * is rebuilt when it changes. The settings that pages show can be changed from inside the
		 * game too (F9's DP settings, the title screen), and nothing announces it. Null: never.
		 */
		String signature(PluginManager manager) {
			return null;
		}

		/** Back pressed on this page: true if it went back a level inside itself. */
		boolean back() {
			return false;
		}

		void shown() {
		}
	}

	static final int PLUGINS = 0;
	static final int PAGES = 1;
	static final int SETTINGS = 2;
	static final int DISPLAY = 3;
	static final int PROFILES = 4;

	final PanelUi ui;
	private final Game game;
	private final Handler main = new Handler(Looper.getMainLooper());
	private final List<Tab> tabs = new ArrayList<Tab>();
	private final List<Button> tabButtons = new ArrayList<Button>();
	private final LinearLayout tabStrip;
	private final FrameLayout headerSlot;
	private final ScrollView scroll;
	private final LinearLayout body;
	private int current = PLUGINS;
	private boolean open;
	private PluginManager attached;
	private String lastSignature;

	final PluginsTab plugins;
	final PagesTab pages;

	private final Runnable poll = new Runnable() {

		public void run() {
			if (!PluginPanel.this.open) {
				return;
			}
			PluginPanel.this.attach();
			PluginManager m = PluginPanel.this.manager();
			if (m != null) {
				String sig = PluginPanel.this.tab().signature(m);
				if (sig != null && !sig.equals(PluginPanel.this.lastSignature)) {
					PluginPanel.this.refresh();
				}
			}
			PluginPanel.this.main.postDelayed(this, 1000);
		}
	};

	PluginPanel(Context context, Game game) {
		super(context);
		this.game = game;
		this.ui = new PanelUi(context);
		this.setBackgroundColor(PanelUi.BACKGROUND);
		this.setClickable(true);
		this.setVisibility(View.GONE);

		LinearLayout column = this.ui.column();
		column.setPadding(this.ui.dp(10), this.ui.dp(8), this.ui.dp(10), 0);

		// The tabs and a close button along the top.
		LinearLayout top = new LinearLayout(context);
		top.setOrientation(LinearLayout.HORIZONTAL);
		top.setGravity(Gravity.CENTER_VERTICAL);
		HorizontalScrollView strip = new HorizontalScrollView(context);
		strip.setHorizontalScrollBarEnabled(false);
		this.tabStrip = new LinearLayout(context);
		this.tabStrip.setOrientation(LinearLayout.HORIZONTAL);
		strip.addView(this.tabStrip);
		top.addView(strip, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		Button close = this.ui.button("✕", new View.OnClickListener() {

			public void onClick(View v) {
				PluginPanel.this.close();
			}
		});
		close.setContentDescription("Close");
		close.setTag("panel:close");
		top.addView(close);
		column.addView(top);

		this.headerSlot = new FrameLayout(context);
		column.addView(this.headerSlot);

		this.scroll = new ScrollView(context);
		this.scroll.setFillViewport(true);
		this.body = this.ui.column();
		this.body.setPadding(0, this.ui.dp(6), 0, this.ui.dp(24));
		this.scroll.addView(this.body);
		column.addView(this.scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
		this.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

		this.plugins = new PluginsTab(this);
		this.pages = new PagesTab(this);
		this.tabs.add(this.plugins);
		this.tabs.add(this.pages);
		this.tabs.add(new QolTab(this));
		this.tabs.add(new DisplayTab(this));
		this.tabs.add(new ProfilesTab(this));
		for (int i = 0; i < this.tabs.size(); i++) {
			final int index = i;
			Button b = this.ui.button(this.tabs.get(i).title(), new View.OnClickListener() {

				public void onClick(View v) {
					PluginPanel.this.show(index);
				}
			});
			b.setTag("tab:" + i);
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			lp.rightMargin = this.ui.dp(4);
			this.tabStrip.addView(b, lp);
			this.tabButtons.add(b);
		}
	}

	// ------------------------------------------------------------------ the game's side

	Client client() {
		return this.game.client();
	}

	/** The plugin manager, or null until the game has loaded far enough to have one. */
	PluginManager manager() {
		Client c = this.game.client();
		return c == null ? null : c.plugins;
	}

	/** Queues work for the game thread, the one every write to a plugin goes through. */
	void game(Runnable task) {
		PluginManager m = this.manager();
		if (m != null) {
			m.invokeOnClientThread(task);
		}
	}

	/** Back to the main thread, for an answer the game thread worked out. */
	void ui(Runnable task) {
		this.main.post(task);
	}

	/**
	 * Takes the manager's two callbacks: "something changed" (a plugin started or stopped, a reload,
	 * a profile switch) and "show this plugin's page". Both arrive on the game thread.
	 */
	void attach() {
		PluginManager m = this.manager();
		if (m == null || m == this.attached) {
			return;
		}
		this.attached = m;
		m.setChangeListener(new Runnable() {

			public void run() {
				PluginPanel.this.ui(new Runnable() {

					public void run() {
						if (PluginPanel.this.open) {
							PluginPanel.this.refresh();
						}
					}
				});
			}
		});
		m.setPanelOpener(new PluginManager.PanelOpener() {

			public void open(final String pluginKey) {
				PluginPanel.this.ui(new Runnable() {

					public void run() {
						PluginPanel.this.pages.select(pluginKey);
						PluginPanel.this.open(PAGES);
					}
				});
			}
		});
	}

	// ------------------------------------------------------------------ showing

	boolean isOpen() {
		return this.open;
	}

	void open(int tab) {
		this.attach();
		this.current = tab;
		if (!this.open) {
			this.open = true;
			this.setVisibility(View.VISIBLE);
			this.setTranslationX(this.getWidth() > 0 ? this.getWidth() : this.ui.dp(400));
			this.animate().translationX(0).setDuration(180).start();
			this.main.removeCallbacks(this.poll);
			this.main.postDelayed(this.poll, 1000);
		}
		this.show(tab);
	}

	void close() {
		if (!this.open) {
			return;
		}
		this.open = false;
		this.main.removeCallbacks(this.poll);
		View focus = this.findFocus();
		if (focus != null) {
			focus.clearFocus();
		}
		this.animate().translationX(this.getWidth()).setDuration(160).withEndAction(new Runnable() {

			public void run() {
				if (!PluginPanel.this.open) {
					PluginPanel.this.setVisibility(View.GONE);
				}
			}
		}).start();
	}

	/** Back: a level up inside the page first, then the panel closes. */
	boolean back() {
		if (!this.open) {
			return false;
		}
		if (!this.tab().back()) {
			this.close();
		}
		return true;
	}

	void show(int index) {
		this.current = index;
		for (int i = 0; i < this.tabButtons.size(); i++) {
			Button b = this.tabButtons.get(i);
			boolean on = i == index;
			b.setBackground(on ? this.ui.box(0xFF4A1F1B, PanelUi.ACCENT) : this.ui.box(PanelUi.ROW, PanelUi.BORDER));
			b.setTextColor(on ? 0xFFFFFFFF : PanelUi.TEXT);
		}
		this.headerSlot.removeAllViews();
		View header = this.tab().header();
		if (header != null) {
			if (header.getParent() instanceof ViewGroup) {
				((ViewGroup) header.getParent()).removeView(header);
			}
			this.headerSlot.addView(header);
		}
		this.tab().shown();
		this.refresh();
		this.scroll.scrollTo(0, 0);
	}

	Tab tab() {
		return this.tabs.get(this.current);
	}

	int current() {
		return this.current;
	}

	/**
	 * Rebuilds the open page. Not while the player is typing in it: a box that is rebuilt loses
	 * its cursor and the keyboard, so the page waits for them to finish.
	 */
	void refresh() {
		View focus = this.body.findFocus();
		if (focus instanceof EditText) {
			return;
		}
		PluginManager m = this.manager();
		final int y = this.scroll.getScrollY();
		this.body.removeAllViews();
		if (m == null) {
			this.body.addView(this.ui.dim("The plugins load with the game. Open this again once the title screen is up."));
			this.lastSignature = null;
			return;
		}
		try {
			this.tab().build(this.body, m);
		} catch (RuntimeException error) {
			// A plugin's list changing under the read: say so and let the next refresh try again.
			this.body.removeAllViews();
			this.body.addView(this.ui.dim("Could not read this page: " + error));
		}
		this.lastSignature = this.tab().signature(m);
		this.scroll.post(new Runnable() {

			public void run() {
				PluginPanel.this.scroll.scrollTo(0, y);
			}
		});
	}

	/** Stops a touch on the panel reaching the game behind it. */
	@Override
	public boolean onTouchEvent(MotionEvent e) {
		return true;
	}
}
