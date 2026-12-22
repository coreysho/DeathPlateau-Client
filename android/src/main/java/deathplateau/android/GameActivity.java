package deathplateau.android;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ContextThemeWrapper;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import shim.impl.MediaMidi;
import shim.impl.TrackLine;
import shim.java.awt.Component;
import shim.java.awt.event.FocusEvent;
import shim.java.awt.event.KeyEvent;

/**
 * The app's one screen: the game, full screen and sideways, with a button for the phone's keyboard,
 * one for the plugin panel (the desktop's plugin sidebar, see PluginPanel) and one that holds Shift
 * down (GameView.setShift). Back closes the
 * panel when it is open; otherwise it is the Escape key, which closes whatever the game has open,
 * as it does on a desktop.
 */
public class GameActivity extends Activity {

	private Game game;
	private GameView view;
	private boolean keyboard;
	private ShiftButton shift;
	private OnBackInvokedCallback back;
	PluginPanel panel;
	MapScreen map;
	private final Handler main = new Handler(Looper.getMainLooper());

	/**
	 * Hands the panel the plugin manager's callbacks, and the client the way to open the map, as
	 * soon as the game has them.
	 */
	private final Runnable attach = new Runnable() {

		public void run() {
			GameActivity.this.panel.attach();
			jagex2.client.Client c = GameActivity.this.game.client();
			if (c != null && c.worldMapOpener == null) {
				// The minimap's orb and F7: on the game thread, so over to this one.
				c.worldMapOpener = new Runnable() {

					public void run() {
						GameActivity.this.main.post(new Runnable() {

							public void run() {
								if (GameActivity.this.map.isOpen()) {
									GameActivity.this.map.close();
								} else {
									GameActivity.this.map.open();
								}
							}
						});
					}
				};
			}
			if (GameActivity.this.panel.manager() == null || c == null || c.worldMapOpener == null) {
				GameActivity.this.main.postDelayed(this, 1000);
			}
		}
	};

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);
		this.requestWindowFeature(Window.FEATURE_NO_TITLE);
		this.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
		// The keyboard sits over the game rather than squashing it: the chat box is at the bottom
		// in every layout, and the player can hide the keyboard to see what it covered.
		this.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);

		this.game = Game.get(this);
		this.view = new GameView(this, this.game);

		final FrameLayout root = new FrameLayout(this);
		root.setBackgroundColor(Color.BLACK);
		root.addView(this.view, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

		// Three buttons in a column, the middle one half way down. In the resizable layout the chat
		// box fills the bottom left corner, so the column must not reach further down than this.
		int size = Math.round(44 * this.getResources().getDisplayMetrics().density);
		int step = size + Math.round(12 * this.getResources().getDisplayMetrics().density);
		FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(size, size, Gravity.START | Gravity.CENTER_VERTICAL);
		at.bottomMargin = step;
		KeyboardButton button = new KeyboardButton(this);
		button.setContentDescription("Keyboard");
		button.setOnClickListener(new View.OnClickListener() {

			public void onClick(View v) {
				GameActivity.this.keyboard = !GameActivity.this.keyboard;
				GameActivity.this.view.showKeyboard(GameActivity.this.keyboard);
			}
		});
		root.addView(button, at);

		FrameLayout.LayoutParams pat = new FrameLayout.LayoutParams(size, size, Gravity.START | Gravity.CENTER_VERTICAL);
		PluginsButton plugins = new PluginsButton(this);
		plugins.setContentDescription("Plugins");
		plugins.setTag("panel:open");
		plugins.setOnClickListener(new View.OnClickListener() {

			public void onClick(View v) {
				if (GameActivity.this.panel.isOpen()) {
					GameActivity.this.panel.close();
				} else {
					GameActivity.this.panel.open(GameActivity.this.panel.current());
				}
			}
		});
		root.addView(plugins, pat);

		FrameLayout.LayoutParams sat = new FrameLayout.LayoutParams(size, size, Gravity.START | Gravity.CENTER_VERTICAL);
		sat.topMargin = step;
		this.shift = new ShiftButton(this);
		this.shift.setContentDescription("Shift");
		this.shift.setTag("key:shift");
		this.shift.setOnClickListener(new View.OnClickListener() {

			public void onClick(View v) {
				v.setSelected(GameActivity.this.view.setShift(!v.isSelected()));
			}
		});
		root.addView(this.shift, sat);

		// The panel: Material widgets (the game's own theme is the plain black one), on the right,
		// half the screen wide within reason, so the game stays playable beside it.
		this.panel = new PluginPanel(new ContextThemeWrapper(this, android.R.style.Theme_Material), this.game);
		final float density = this.getResources().getDisplayMetrics().density;
		final FrameLayout.LayoutParams panelAt = new FrameLayout.LayoutParams(Math.round(420 * density), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END);
		// The world map, full screen over the game and its buttons; the panel can still open over it.
		this.map = new MapScreen(new ContextThemeWrapper(this, android.R.style.Theme_Material), this.game);
		root.addView(this.map, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
		root.addView(this.panel, panelAt);
		root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {

			public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
				int w = r - l;
				int want = Math.max(Math.round(320 * density), Math.min(Math.round(440 * density), w / 2));
				want = Math.min(want, w - Math.round(64 * density));
				if (want > 0 && want != panelAt.width) {
					panelAt.width = want;
					GameActivity.this.panel.setLayoutParams(panelAt);
				}
			}
		});

		// Keep the game clear of a camera cut into the screen: the whole picture moves in by the
		// cut's depth, the same on every side the phone reports one.
		root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {

			public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
				int l = 0;
				int t = 0;
				int r = 0;
				int b = 0;
				if (Build.VERSION.SDK_INT >= 30) {
					android.graphics.Insets cut = insets.getInsets(WindowInsets.Type.displayCutout());
					l = cut.left;
					t = cut.top;
					r = cut.right;
					b = cut.bottom;
				} else if (Build.VERSION.SDK_INT >= 28) {
					DisplayCutout cut = insets.getDisplayCutout();
					if (cut != null) {
						l = cut.getSafeInsetLeft();
						t = cut.getSafeInsetTop();
						r = cut.getSafeInsetRight();
						b = cut.getSafeInsetBottom();
					}
				}
				v.setPadding(l, t, r, b);
				return insets;
			}
		});
		this.setContentView(root);

		if (Build.VERSION.SDK_INT >= 33) {
			this.back = new OnBackInvokedCallback() {

				public void onBackInvoked() {
					GameActivity.this.escape();
				}
			};
			this.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, this.back);
		}
	}

	@Override
	@SuppressWarnings("deprecation")
	public void onBackPressed() {
		// Before Android 13; from 13 on the callback registered in onCreate takes it.
		this.escape();
	}

	private void escape() {
		if (this.panel.back()) {
			return;
		}
		if (this.map.isOpen()) {
			this.map.close();
			return;
		}
		this.view.key(KeyEvent.VK_ESCAPE, KeyEvent.CHAR_UNDEFINED);
	}

	@Override
	public void onWindowFocusChanged(boolean hasFocus) {
		super.onWindowFocusChanged(hasFocus);
		if (hasFocus) {
			this.immersive();
		}
	}

	@SuppressWarnings("deprecation")
	private void immersive() {
		Window w = this.getWindow();
		if (Build.VERSION.SDK_INT >= 30) {
			w.setDecorFitsSystemWindows(false);
			WindowInsetsController c = w.getInsetsController();
			if (c != null) {
				c.hide(WindowInsets.Type.systemBars());
				c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
			}
		} else {
			w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
				| View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
				| View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
		}
	}

	@Override
	protected void onResume() {
		super.onResume();
		this.game.screen.start();
		TrackLine.setMuted(false);
		MediaMidi.resume();
		this.focus(FocusEvent.FOCUS_GAINED);
		this.view.requestFocus();
		this.main.removeCallbacks(this.attach);
		this.main.post(this.attach);
	}

	@Override
	protected void onPause() {
		this.main.removeCallbacks(this.attach);
		this.shift.setSelected(this.view.setShift(false));
		this.focus(FocusEvent.FOCUS_LOST);
		MediaMidi.pause();
		TrackLine.setMuted(true);
		this.game.screen.stop();
		if (this.keyboard) {
			this.keyboard = false;
			this.view.showKeyboard(false);
		}
		super.onPause();
	}

	@Override
	protected void onDestroy() {
		if (this.back != null && Build.VERSION.SDK_INT >= 33) {
			this.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(this.back);
		}
		super.onDestroy();
	}

	/** Like a desktop window losing focus: keys held down are let go, and the game knows it. */
	private void focus(int id) {
		Component c = this.game.client();
		if (c != null) {
			c.shimDispatch(new FocusEvent(c, id));
		}
	}

	/** The plugin panel's button: the same rounded box, with a cog. */
	private static final class PluginsButton extends View {

		private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final RectF box = new RectF();

		PluginsButton(Context c) {
			super(c);
			this.fill.setColor(0x99000000);
			this.line.setColor(0xDDFFFFFF);
			this.line.setStyle(Paint.Style.STROKE);
			this.line.setStrokeWidth(2 * c.getResources().getDisplayMetrics().density);
			this.setClickable(true);
			this.setFocusable(false);
		}

		@Override
		protected void onDraw(Canvas c) {
			float w = this.getWidth();
			float h = this.getHeight();
			float r = w * 0.18f;
			this.box.set(2, 2, w - 2, h - 2);
			c.drawRoundRect(this.box, r, r, this.fill);
			float cx = w / 2f;
			float cy = h / 2f;
			float ring = w * 0.17f;
			c.drawCircle(cx, cy, ring, this.line);
			c.drawCircle(cx, cy, w * 0.06f, this.line);
			for (int i = 0; i < 8; i++) {
				double a = Math.PI * i / 4;
				float x0 = cx + (float) Math.cos(a) * ring;
				float y0 = cy + (float) Math.sin(a) * ring;
				float x1 = cx + (float) Math.cos(a) * w * 0.27f;
				float y1 = cy + (float) Math.sin(a) * w * 0.27f;
				c.drawLine(x0, y0, x1, y1, this.line);
			}
		}
	}

	/** The Shift button: the same rounded box with the key's name, filled gold while Shift is held. */
	private static final class ShiftButton extends View {

		private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final RectF box = new RectF();

		ShiftButton(Context c) {
			super(c);
			this.text.setTextAlign(Paint.Align.CENTER);
			this.text.setFakeBoldText(true);
			this.text.setTextSize(14 * c.getResources().getDisplayMetrics().density);
			this.setClickable(true);
			this.setFocusable(false);
		}

		@Override
		protected void onDraw(Canvas c) {
			float w = this.getWidth();
			float h = this.getHeight();
			float r = w * 0.18f;
			boolean on = this.isSelected();
			this.fill.setColor(on ? 0xEEFFC83D : 0x99000000);
			this.text.setColor(on ? 0xFF000000 : 0xDDFFFFFF);
			this.box.set(2, 2, w - 2, h - 2);
			c.drawRoundRect(this.box, r, r, this.fill);
			c.drawText("Shift", w / 2f, h / 2f - (this.text.ascent() + this.text.descent()) / 2f, this.text);
		}
	}

	/** A small key-shaped button: a rounded box with three rows of keys. */
	private static final class KeyboardButton extends View {

		private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final RectF box = new RectF();

		KeyboardButton(Context c) {
			super(c);
			this.fill.setColor(0x99000000);
			this.line.setColor(0xDDFFFFFF);
			this.line.setStyle(Paint.Style.STROKE);
			this.line.setStrokeWidth(2 * c.getResources().getDisplayMetrics().density);
			this.setClickable(true);
			this.setFocusable(false);
		}

		@Override
		protected void onDraw(Canvas c) {
			float w = this.getWidth();
			float h = this.getHeight();
			float r = w * 0.18f;
			this.box.set(2, 2, w - 2, h - 2);
			c.drawRoundRect(this.box, r, r, this.fill);
			float kw = w * 0.56f;
			float kh = h * 0.36f;
			float x0 = (w - kw) / 2f;
			float y0 = (h - kh) / 2f;
			this.box.set(x0, y0, x0 + kw, y0 + kh);
			c.drawRoundRect(this.box, r / 3, r / 3, this.line);
			Paint dot = this.line;
			float step = kw / 5f;
			for (int row = 0; row < 2; row++) {
				for (int i = 1; i < 5; i++) {
					float x = x0 + i * step;
					float y = y0 + kh * (row + 1) / 3.6f;
					c.drawPoint(x, y, dot);
				}
			}
			c.drawLine(x0 + step * 1.5f, y0 + kh * 0.78f, x0 + step * 3.5f, y0 + kh * 0.78f, dot);
		}
	}
}
