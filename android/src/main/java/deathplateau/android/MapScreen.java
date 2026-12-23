package deathplateau.android;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import jagex2.client.Client;
import jagex2.client.plugin.PluginManager;
import jagex2.client.worldmap.MapGeometry;
import jagex2.client.worldmap.MapIcons;
import jagex2.client.worldmap.MapLabels;
import jagex2.client.worldmap.MapLayers;
import jagex2.client.worldmap.MapSquare;
import jagex2.client.worldmap.WorldMap;

/**
 * The world map, full screen: the desktop's MapWindow for a phone, which cannot have a Swing
 * window. The minimap's world map orb opens it, as on Old School mobile (Client.worldMapOpener).
 *
 * THE SAME MAP, NOT A COPY OF ONE. The squares are WorldMap's, drawn by the game thread exactly as
 * for the desktop window; where things land is MapGeometry's, the arithmetic the window uses; the
 * icons, names and plugin layers are MapIcons', MapLabels' and MapLayers'. What is the phone's own
 * is only the touch: a finger drags the map, two pinch it, a tap on a point says what it is.
 *
 * THREADS. WorldMap.square is safe from here (it hands over finished arrays only), and MapLayers is
 * a published snapshot. The icon list and the player's whereabouts are the game thread's, so every
 * refresh asks the game thread for them (PluginManager.invokeOnClientThread) and draws what comes
 * back, rather than reading them while the game writes them.
 */
final class MapScreen extends FrameLayout {

	/** Pixels per tile, in the phone's own pixels. Whole numbers, so MapGeometry's sums hold. */
	static final int[] ZOOMS = { 2, 3, 4, 6, 8, 12, 16 };

	private static final int REFRESH_MS = 120;
	private static final int RETRY_MS = 1000;

	/** MapWindow's colours: the you-are-here yellow, the clue mark's green, the content's cream. */
	private static final int MARKER = 0xFFFFE000;
	private static final int MARK = 0xFF40FF60;
	private static final int LABEL = 0xFFFAD782;
	private static final int DARK = 0xFF201800;

	private final Game game;
	private final PanelUi ui;
	private final float density;
	private final Handler main = new Handler(Looper.getMainLooper());
	private final MapView view;
	private final EditText search;
	private final TextView found;
	private final Button depth;
	private final TextView floor;

	private boolean open;

	/** The tile in the middle of the screen, the zoom, and the floor shown. */
	int centreX = 3222;
	int centreZ = 3218;
	int zoom = 4;
	int level;

	/** What the game thread last said: where the player is, the clue mark, the icons in view. */
	int playerX = -1;
	int playerZ = -1;
	private int playerLevel;
	private int markX = -1;
	private int markZ;
	private int markLevel;
	private String markLabel = "";
	private List<MapIcons.Icon> icons = new ArrayList<MapIcons.Icon>();
	private boolean asking;

	/** The search: what was asked, the answers nearest first, and which one is shown. */
	private String asked = "";
	private final List<Hit> hits = new ArrayList<Hit>();
	private int hitAt = -1;

	static final class Hit {

		final String name;
		final int x;
		final int z;
		final MapIcons.Icon icon;

		Hit(String name, int x, int z, MapIcons.Icon icon) {
			this.name = name;
			this.x = x;
			this.z = z;
			this.icon = icon;
		}
	}

	private final Runnable refresh = new Runnable() {

		public void run() {
			if (!MapScreen.this.open) {
				return;
			}
			MapScreen.this.ask(false);
			MapScreen.this.view.invalidate();
			MapScreen.this.main.postDelayed(this, REFRESH_MS);
		}
	};

	MapScreen(Context context, Game game) {
		super(context);
		this.game = game;
		this.ui = new PanelUi(context);
		this.density = context.getResources().getDisplayMetrics().density;
		this.setBackgroundColor(0xFF000000);
		this.setVisibility(View.GONE);
		this.setClickable(true);

		this.view = new MapView(context);
		this.addView(this.view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

		// The bar along the top: close, search, back to me, the floor, and the other band.
		LinearLayout bar = new LinearLayout(context);
		bar.setOrientation(LinearLayout.HORIZONTAL);
		bar.setGravity(Gravity.CENTER_VERTICAL);
		bar.setBackgroundColor(0xE0242424);
		int pad = this.ui.dp(6);
		bar.setPadding(pad, pad, pad, pad);

		Button close = this.small("✕", new View.OnClickListener() {

			public void onClick(View v) {
				MapScreen.this.close();
			}
		});
		close.setTag("map:close");
		bar.addView(close);

		this.search = this.ui.field("", "Search: a place, a bank, an altar...", false);
		this.search.setTag("map:search");
		this.search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
		this.search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
		this.search.setOnEditorActionListener(new TextView.OnEditorActionListener() {

			public boolean onEditorAction(TextView v, int action, KeyEvent event) {
				MapScreen.this.find(MapScreen.this.search.getText().toString());
				return true;
			}
		});
		LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
		slp.leftMargin = pad;
		slp.rightMargin = pad;
		bar.addView(this.search, slp);

		Button me = this.small("Me", new View.OnClickListener() {

			public void onClick(View v) {
				MapScreen.this.centreOnPlayer();
			}
		});
		me.setTag("map:me");
		bar.addView(me);

		Button down = this.small("−", new View.OnClickListener() {

			public void onClick(View v) {
				MapScreen.this.setLevel(MapScreen.this.level - 1);
			}
		});
		down.setTag("map:floor-down");
		bar.addView(down);
		this.floor = this.ui.text("Floor 0", 13, PanelUi.TEXT, true);
		this.floor.setPadding(pad, 0, pad, 0);
		bar.addView(this.floor);
		Button up = this.small("+", new View.OnClickListener() {

			public void onClick(View v) {
				MapScreen.this.setLevel(MapScreen.this.level + 1);
			}
		});
		up.setTag("map:floor-up");
		bar.addView(up);

		this.depth = this.small("Underground", new View.OnClickListener() {

			public void onClick(View v) {
				MapScreen.this.toggleDepth();
			}
		});
		this.depth.setTag("map:depth");
		bar.addView(this.depth);

		this.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

		// Under the bar: what the search found, or how to search.
		this.found = this.ui.text("Drag to move, pinch to zoom, tap a dot to see what it is", 12, PanelUi.TEXT, false);
		this.found.setTag("map:found");
		this.found.setBackgroundColor(0xB0101010);
		this.found.setPadding(this.ui.dp(8), this.ui.dp(3), this.ui.dp(8), this.ui.dp(3));
		FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
		flp.topMargin = this.ui.dp(56);
		flp.leftMargin = this.ui.dp(8);
		this.addView(this.found, flp);
	}

	private Button small(String label, View.OnClickListener click) {
		Button b = this.ui.button(label, click);
		b.setMinWidth(0);
		b.setMinimumWidth(this.ui.dp(44));
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.leftMargin = this.ui.dp(2);
		b.setLayoutParams(lp);
		return b;
	}

	// ------------------------------------------------------------------ open and shut

	private Client client() {
		return this.game.client();
	}

	private WorldMap map() {
		Client c = this.client();
		return c == null ? null : c.worldMap;
	}

	/** On the game thread, or not at all when there is no game to ask yet. */
	private void game(Runnable task) {
		Client c = this.client();
		PluginManager m = c == null ? null : c.plugins;
		if (m != null) {
			m.invokeOnClientThread(task);
		}
	}

	boolean isOpen() {
		return this.open;
	}

	/** Shows the map on the player, on their floor. From the main thread. */
	void open() {
		final WorldMap map = this.map();
		if (map == null) {
			return;
		}
		this.open = true;
		this.setVisibility(View.VISIBLE);
		this.game(new Runnable() {

			public void run() {
				map.opened();
			}
		});
		// Once the game's next tick has dropped the squares that failed to draw: asked any sooner,
		// WorldMap would only hand the same blanks back.
		this.main.postDelayed(new Runnable() {

			public void run() {
				MapScreen.this.view.tryBlanksAgain();
			}
		}, RETRY_MS);
		this.ask(true);
		this.main.removeCallbacks(this.refresh);
		this.main.post(this.refresh);
	}

	/** The way out: the button, or Back. */
	void close() {
		if (!this.open) {
			return;
		}
		this.open = false;
		this.main.removeCallbacks(this.refresh);
		this.setVisibility(View.GONE);
		InputMethodManager imm = (InputMethodManager) this.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
		if (imm != null) {
			imm.hideSoftInputFromWindow(this.getWindowToken(), 0);
		}
		this.search.clearFocus();
		final WorldMap map = this.map();
		if (map != null) {
			// A closed map costs the game nothing: WorldMap.closed stops the drawing.
			this.game(new Runnable() {

				public void run() {
					map.closed();
				}
			});
		}
	}

	/**
	 * Asks the game thread where the player is and which icons are in view, and draws the answer.
	 * centre: also move the map onto the player, which is what opening it does.
	 */
	private void ask(final boolean centre) {
		final Client c = this.client();
		final WorldMap map = this.map();
		if (c == null || map == null || this.asking && !centre) {
			return;
		}
		this.asking = true;
		final int w = Math.max(1, this.view.getWidth());
		final int h = Math.max(1, this.view.getHeight());
		final int at = this.zoom;
		final int cx = this.centreX;
		final int cz = this.centreZ;
		final int lv = this.level;
		this.game(new Runnable() {

			public void run() {
				final int px = c.playerTileX();
				final int pz = c.playerTileZ();
				final int pl = c.currentLevel;
				final int mx = c.mapMarkX;
				final int mz = c.mapMarkZ;
				final int ml = c.mapMarkLevel;
				final String mlab = c.mapMarkLabel == null ? "" : c.mapMarkLabel;
				int originX = MapGeometry.originAcross(w, centre && px >= 0 ? px : cx, at);
				int originZ = MapGeometry.originDown(h, centre && px >= 0 ? pz : cz, at);
				int x0 = MapGeometry.tileAcross(0, originX, at) - 8;
				int x1 = MapGeometry.tileAcross(w, originX, at) + 8;
				int z0 = MapGeometry.tileDown(h, originZ, at) - 8;
				int z1 = MapGeometry.tileDown(0, originZ, at) + 8;
				final List<MapIcons.Icon> seen = new ArrayList<MapIcons.Icon>();
				List here = map.icons().within(x0, z0, x1, z1, centre && px >= 0 ? pl : lv);
				for (int i = 0; i < here.size(); i++) {
					seen.add((MapIcons.Icon) here.get(i));
				}
				MapScreen.this.main.post(new Runnable() {

					public void run() {
						MapScreen.this.asking = false;
						MapScreen.this.playerX = px;
						MapScreen.this.playerZ = pz;
						MapScreen.this.playerLevel = pl;
						MapScreen.this.markX = mx;
						MapScreen.this.markZ = mz;
						MapScreen.this.markLevel = ml;
						MapScreen.this.markLabel = mlab;
						MapScreen.this.icons = seen;
						if (centre && px >= 0) {
							MapScreen.this.centreX = px;
							MapScreen.this.centreZ = pz;
							MapScreen.this.setLevel(pl);
						}
						MapScreen.this.refreshButtons();
						MapScreen.this.view.invalidate();
					}
				});
			}
		});
	}

	// ------------------------------------------------------------------ moving about

	void centreOn(int x, int z) {
		this.centreX = x;
		this.centreZ = z;
		this.refreshButtons();
		this.ask(false);
		this.view.invalidate();
	}

	void centreOnPlayer() {
		if (this.playerX >= 0) {
			this.centreOn(this.playerX, this.playerZ);
			this.setLevel(this.playerLevel);
		}
	}

	void setLevel(int to) {
		this.level = Math.max(0, Math.min(3, to));
		this.floor.setText("Floor " + this.level);
		this.ask(false);
		this.view.invalidate();
	}

	/**
	 * Zoom by a pinch's scale to the nearest allowed zoom, keeping the tile under (fx, fy) where it
	 * is. A pinch that is plainly a pinch moves at least one step, however small the scale.
	 */
	void zoomBy(float scale, float fx, float fy) {
		int now = 0;
		for (int i = 0; i < ZOOMS.length; i++) {
			if (ZOOMS[i] == this.zoom) {
				now = i;
			}
		}
		float want = this.zoom * scale;
		int to = 0;
		for (int i = 0; i < ZOOMS.length; i++) {
			if (Math.abs(ZOOMS[i] - want) < Math.abs(ZOOMS[to] - want)) {
				to = i;
			}
		}
		if (scale > 1.15f && to <= now) {
			to = Math.min(ZOOMS.length - 1, now + 1);
		} else if (scale < 0.87f && to >= now) {
			to = Math.max(0, now - 1);
		}
		int best = ZOOMS[to];
		if (best == this.zoom) {
			return;
		}
		int w = this.view.getWidth();
		int h = this.view.getHeight();
		int tx = MapGeometry.tileAcross(Math.round(fx), MapGeometry.originAcross(w, this.centreX, this.zoom), this.zoom);
		int tz = MapGeometry.tileDown(Math.round(fy), MapGeometry.originDown(h, this.centreZ, this.zoom), this.zoom);
		this.zoom = best;
		// The same tile under the fingers: the centre moves by how far they are from the middle.
		this.centreX = tx - Math.round((fx - w / 2f) / best);
		this.centreZ = tz + Math.round((fy - h / 2f) / best);
		this.ask(false);
		this.view.invalidate();
	}

	/** Surface to underground and back, as MapWindow's button does. */
	void toggleDepth() {
		WorldMap map = this.map();
		if (map == null) {
			return;
		}
		boolean wantUnder = !MapGeometry.isUnderground(this.centreZ);
		int wantZ = MapGeometry.jumpTo(this.centreZ);
		if (wantZ >= 0 && map.exists(this.centreX / MapSquare.SQUARE, wantZ / MapSquare.SQUARE)) {
			this.centreOn(this.centreX, wantZ);
			return;
		}
		int fromX = this.centreX / MapSquare.SQUARE;
		int fromZ = (wantZ < 0 ? this.centreZ : wantZ) / MapSquare.SQUARE;
		int firstZ = wantUnder ? MapGeometry.UNDER_FROM / MapSquare.SQUARE : 0;
		int lastZ = wantUnder ? 0xFF : MapGeometry.UNDER_FROM / MapSquare.SQUARE - 1;
		int best = -1;
		long nearest = Long.MAX_VALUE;
		for (int x = 0; x <= 0xFF; x++) {
			for (int z = firstZ; z <= lastZ; z++) {
				if (!map.exists(x, z)) {
					continue;
				}
				long away = (long) (x - fromX) * (x - fromX) + (long) (z - fromZ) * (z - fromZ);
				if (away < nearest) {
					nearest = away;
					best = (x << 8) + z;
				}
			}
		}
		if (best >= 0) {
			this.centreOn((best >> 8) * MapSquare.SQUARE + MapSquare.SQUARE / 2, (best & 0xFF) * MapSquare.SQUARE + MapSquare.SQUARE / 2);
		}
	}

	private void refreshButtons() {
		this.depth.setText(MapGeometry.isUnderground(this.centreZ) ? "Surface" : "Underground");
	}

	// ------------------------------------------------------------------ search

	/**
	 * Places by name first (a phone's first question is "where is Varrock"), then the icons, nearest
	 * first, as MapWindow's search has them. The same words again steps to the next answer.
	 */
	void find(String text) {
		final String want = text == null ? "" : text.trim();
		if (want.isEmpty()) {
			return;
		}
		if (want.equalsIgnoreCase(this.asked) && !this.hits.isEmpty()) {
			this.show((this.hitAt + 1) % this.hits.size());
			return;
		}
		final WorldMap map = this.map();
		if (map == null) {
			return;
		}
		final int fx = this.centreX;
		final int fz = this.centreZ;
		this.game(new Runnable() {

			public void run() {
				final List<Hit> out = new ArrayList<Hit>();
				String lower = want.toLowerCase(Locale.ROOT);
				for (int i = 0; i < MapLabels.NAME.length; i++) {
					String name = MapLabels.NAME[i].replace('/', ' ');
					if (name.toLowerCase(Locale.ROOT).contains(lower)) {
						out.add(new Hit(name, MapLabels.X[i], MapLabels.Z[i], null));
					}
				}
				List icons = map.icons().search(want, fx, fz);
				for (int i = 0; i < icons.size(); i++) {
					MapIcons.Icon icon = (MapIcons.Icon) icons.get(i);
					out.add(new Hit(icon.name(), icon.x, icon.z, icon));
				}
				MapScreen.this.main.post(new Runnable() {

					public void run() {
						MapScreen.this.asked = want;
						MapScreen.this.hits.clear();
						MapScreen.this.hits.addAll(out);
						if (out.isEmpty()) {
							MapScreen.this.hitAt = -1;
							MapScreen.this.found.setText("Nothing called \"" + want + "\" on the map");
						} else {
							MapScreen.this.show(0);
						}
					}
				});
			}
		});
	}

	private void show(int i) {
		this.hitAt = i;
		Hit hit = this.hits.get(i);
		if (hit.icon != null) {
			this.setLevel(hit.icon.level);
		}
		this.centreOn(hit.x, hit.z);
		this.found.setText(hit.name + "  " + (i + 1) + " of " + this.hits.size() + "   (" + hit.x + ", " + hit.z + ")");
	}

	/** What the search last found, for the test. */
	List<Hit> hits() {
		return this.hits;
	}

	String foundText() {
		return this.found.getText().toString();
	}

	// ------------------------------------------------------------------ a tap

	/** What is under a tap: a plugin layer's point first, then a map icon; said in the strip. */
	void tapAt(float fx, float fy) {
		int w = this.view.getWidth();
		int h = this.view.getHeight();
		int originX = MapGeometry.originAcross(w, this.centreX, this.zoom);
		int originZ = MapGeometry.originDown(h, this.centreZ, this.zoom);
		int reach = this.ui.dp(16);
		MapLayers.Point p = MapLayers.near(MapLayers.all(), Math.round(fx), Math.round(fy), originX, originZ, this.zoom, this.level, reach);
		if (p != null && p.lines.length > 0) {
			StringBuilder s = new StringBuilder(p.lines[0]);
			for (int i = 1; i < p.lines.length; i++) {
				s.append(" · ").append(p.lines[i]);
			}
			this.found.setText(s.toString());
			return;
		}
		MapIcons.Icon best = null;
		long bestAway = (long) reach * reach;
		for (MapIcons.Icon icon : this.icons) {
			long dx = MapGeometry.acrossOf(originX, icon.x, this.zoom) + this.zoom / 2 - Math.round(fx);
			long dz = MapGeometry.downOf(originZ, icon.z, this.zoom) + this.zoom / 2 - Math.round(fy);
			long away = dx * dx + dz * dz;
			if (away <= bestAway) {
				bestAway = away;
				best = icon;
			}
		}
		if (best != null) {
			this.found.setText(best.name() + "   (" + best.x + ", " + best.z + ")");
		}
	}

	// ------------------------------------------------------------------ the picture

	/** The map itself. */
	final class MapView extends View {

		private final ScaleGestureDetector pinch;
		private final Paint plain = new Paint();
		private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
		private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
		private final Rect src = new Rect();
		private final Rect dst = new Rect();

		/**
		 * Squares as bitmaps, least recently drawn first.
		 *
		 * NEVER FEWER THAN ARE ON THE SCREEN. This was 64, WorldMap's own KEEP, and zoomed right out
		 * a phone shows a hundred and fifty: each square that came in pushed out one still in view,
		 * which was then asked for again, so most of the map was black and which part kept changing
		 * (DeathPlateau-Bugs#287). WorldMap can keep so few because whoever draws keeps its own.
		 * So how many are kept follows the view (letGo), and a square is kept no bigger than it is
		 * drawn, or two hundred of them would be fifty megabytes.
		 */
		private final Map<Integer, Bitmap> squares = new LinkedHashMap<Integer, Bitmap>(256, 0.75f, true);

		/**
		 * Squares that came back with nothing on them: most of any floor but the ground, and any
		 * square that failed to draw. No picture to keep, but not to be asked for again either -
		 * until the map is next opened, when WorldMap tries the failed ones again.
		 */
		private final Set<Integer> blank = new HashSet<Integer>();

		/** How many of the squares in view had come in last time, blank ones too. For the test. */
		int drawnSquares;

		/** The icons' pictures. */
		private final Map<Integer, Bitmap> art = new LinkedHashMap<Integer, Bitmap>();

		/** One finger: where the drag began. Two: the pinch, shown as a scale until it ends. */
		private float downX;
		private float downY;
		private int fromX;
		private int fromZ;
		private boolean dragging;
		private boolean pinching;
		private float pinchScale = 1f;
		private float pinchX;
		private float pinchY;

		MapView(Context context) {
			super(context);
			this.pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {

				public boolean onScaleBegin(ScaleGestureDetector d) {
					MapView.this.pinching = true;
					MapView.this.pinchScale = 1f;
					return true;
				}

				public boolean onScale(ScaleGestureDetector d) {
					// No further than the zoom can go: past it, the map would only spring back.
					float zoom = MapScreen.this.zoom;
					MapView.this.pinchScale = Math.max(ZOOMS[0] / zoom,
						Math.min(ZOOMS[ZOOMS.length - 1] / zoom, MapView.this.pinchScale * d.getScaleFactor()));
					MapView.this.pinchX = d.getFocusX();
					MapView.this.pinchY = d.getFocusY();
					MapView.this.invalidate();
					return true;
				}

				public void onScaleEnd(ScaleGestureDetector d) {
					MapView.this.endPinch();
				}
			});
			this.line.setStyle(Paint.Style.STROKE);
			this.line.setStrokeCap(Paint.Cap.ROUND);
		}

		void endPinch() {
			if (!this.pinching) {
				return;
			}
			this.pinching = false;
			float scale = this.pinchScale;
			this.pinchScale = 1f;
			MapScreen.this.zoomBy(scale, this.pinchX, this.pinchY);
			this.invalidate();
		}

		@Override
		public boolean onTouchEvent(MotionEvent e) {
			this.pinch.onTouchEvent(e);
			switch (e.getActionMasked()) {
			case MotionEvent.ACTION_DOWN:
				this.downX = e.getX();
				this.downY = e.getY();
				this.fromX = MapScreen.this.centreX;
				this.fromZ = MapScreen.this.centreZ;
				this.dragging = false;
				return true;
			case MotionEvent.ACTION_MOVE:
				if (this.pinching || e.getPointerCount() > 1) {
					this.dragging = true;
					return true;
				}
				float dx = e.getX() - this.downX;
				float dy = e.getY() - this.downY;
				if (!this.dragging && Math.hypot(dx, dy) > MapScreen.this.ui.dp(8)) {
					this.dragging = true;
				}
				if (this.dragging) {
					MapScreen.this.centreX = MapGeometry.pannedX(this.fromX, Math.round(dx), MapScreen.this.zoom);
					MapScreen.this.centreZ = MapGeometry.pannedZ(this.fromZ, Math.round(dy), MapScreen.this.zoom);
					this.invalidate();
				}
				return true;
			case MotionEvent.ACTION_UP:
				if (!this.dragging && !this.pinching) {
					MapScreen.this.tapAt(e.getX(), e.getY());
				} else {
					MapScreen.this.refreshButtons();
					MapScreen.this.ask(false);
				}
				this.dragging = false;
				return true;
			case MotionEvent.ACTION_POINTER_UP:
				// The finger left on the screen carries on dragging from where it is now.
				int stays = e.getActionIndex() == 0 ? 1 : 0;
				this.downX = e.getX(stays);
				this.downY = e.getY(stays);
				this.fromX = MapScreen.this.centreX;
				this.fromZ = MapScreen.this.centreZ;
				return true;
			case MotionEvent.ACTION_CANCEL:
				this.endPinch();
				this.dragging = false;
				return true;
			default:
				return true;
			}
		}

		/**
		 * A square's picture, side pixels across if it can be, or null if it has not come yet.
		 *
		 * ONE OF THE WRONG SIZE IS BETTER THAN NONE. A bigger one is shrunk where it is; a smaller
		 * one is drawn, blurred, until WorldMap has the square again. Not during a pinch, which
		 * passes through sizes it will not stop at.
		 */
		private Bitmap square(WorldMap map, Integer key, int x, int z, int side) {
			Bitmap have = this.squares.get(key);
			if (have != null && (have.getWidth() == side || this.pinching)) {
				return have;
			}
			if (have != null && have.getWidth() > side) {
				Bitmap small = Bitmap.createScaledBitmap(have, side, side, true);
				this.squares.put(key, small);
				return small;
			}
			int[] pixels = map.square(x, z, MapScreen.this.level);
			if (pixels == null) {
				return have;
			}
			int[] opaque = new int[pixels.length];
			boolean any = false;
			for (int i = 0; i < pixels.length; i++) {
				any |= (pixels[i] & 0xFFFFFF) != 0;
				opaque[i] = pixels[i] | 0xFF000000;
			}
			if (!any) {
				this.blank.add(key);
				return null;
			}
			Bitmap b = Bitmap.createBitmap(opaque, MapSquare.SIDE, MapSquare.SIDE, Bitmap.Config.ARGB_8888);
			if (side < MapSquare.SIDE) {
				b = Bitmap.createScaledBitmap(b, side, side, true);
			}
			this.squares.put(key, b);
			return b;
		}

		/** Lets the least recently drawn squares go, down to this many. */
		private void letGo(int keep) {
			Iterator<Integer> oldest = this.squares.keySet().iterator();
			while (this.squares.size() > keep) {
				oldest.next();
				oldest.remove();
			}
		}

		/** The map has been opened: the blank squares are worth asking for again. */
		void tryBlanksAgain() {
			this.blank.clear();
		}

		private Bitmap art(int function) {
			Integer key = Integer.valueOf(function);
			if (this.art.containsKey(key)) {
				return this.art.get(key);
			}
			shim.java.awt.image.BufferedImage sprite = MapIcons.sprite(function);
			Bitmap b = sprite == null ? null : PanelUi.bitmap(sprite);
			this.art.put(key, b);
			return b;
		}

		@Override
		protected void onDraw(Canvas g) {
			g.drawColor(0xFF000000);
			WorldMap map = MapScreen.this.map();
			if (map == null) {
				return;
			}
			int at = MapScreen.this.zoom;
			int cell = MapSquare.SQUARE * at;
			int wide = this.getWidth();
			int high = this.getHeight();
			int originX = MapGeometry.originAcross(wide, MapScreen.this.centreX, at);
			int originZ = MapGeometry.originDown(high, MapScreen.this.centreZ, at);

			int saved = g.save();
			if (this.pinching) {
				g.scale(this.pinchScale, this.pinchScale, this.pinchX, this.pinchY);
			}
			// While pinching out, the screen shows more than the zoom does: what is under each edge
			// of it once shrunk about the fingers, and no more. Every square looked at here is a
			// square asked for, one a frame, so asking wider than the screen leaves the screen black
			// behind squares nobody can see.
			float scale = this.pinching ? this.pinchScale : 1f;
			int left = Math.round(this.pinchX - this.pinchX / scale);
			int right = Math.round(this.pinchX + (wide - this.pinchX) / scale);
			int top = Math.round(this.pinchY - this.pinchY / scale);
			int bottom = Math.round(this.pinchY + (high - this.pinchY) / scale);
			if (scale == 1f) {
				left = 0;
				right = wide;
				top = 0;
				bottom = high;
			}
			int firstX = Math.floorDiv(left - originX, cell);
			int lastX = Math.floorDiv(right - originX, cell);
			int firstZ = Math.floorDiv(originZ - bottom, cell);
			int lastZ = Math.floorDiv(originZ - top, cell);
			// Pictures no bigger than they are drawn, which matters when there are hundreds.
			int side = at * scale <= MapSquare.SCALE / 2 ? MapSquare.SIDE / 2 : MapSquare.SIDE;
			// Shrinking a square is smoothed, as MapWindow's is; growing one keeps its tiles sharp.
			Paint how = at < MapSquare.SCALE ? this.smooth : this.plain;
			int drawn = 0;
			int looked = 0;
			for (int x = firstX; x <= lastX; x++) {
				for (int z = firstZ; z <= lastZ; z++) {
					// Where the world has no square there is nothing to wait for or to keep.
					if (!map.exists(x, z)) {
						continue;
					}
					looked++;
					Integer key = Integer.valueOf(WorldMap.key(x, z, MapScreen.this.level));
					if (this.blank.contains(key)) {
						drawn++;
						continue;
					}
					Bitmap one = this.square(map, key, x, z, side);
					if (one != null) {
						int across = MapGeometry.acrossOf(originX, x, cell);
						int down = MapGeometry.downOf(originZ, z, cell);
						this.src.set(0, 0, one.getWidth(), one.getHeight());
						this.dst.set(across, down, across + cell, down + cell);
						g.drawBitmap(one, this.src, this.dst, how);
						drawn++;
					}
				}
			}
			this.drawnSquares = drawn;
			// Everything in view, and as much again as a ring around it to pan into.
			this.letGo(looked + 2 * (lastX - firstX + lastZ - firstZ + 4));
			int x0 = firstX * MapSquare.SQUARE;
			int z0 = firstZ * MapSquare.SQUARE;
			int x1 = (lastX + 1) * MapSquare.SQUARE;
			int z1 = (lastZ + 1) * MapSquare.SQUARE;
			this.drawIcons(g, originX, originZ, at);
			this.drawLayers(g, originX, originZ, at, x0, z0, x1, z1);
			this.drawLabels(g, originX, originZ, at, x0, z0, x1, z1);
			this.drawMark(g, originX, originZ, at);
			this.drawPlayer(g, originX, originZ, at);
			g.restoreToCount(saved);
			this.drawLayerKey(g, wide, high);
		}

		/** Icons at a size a finger can find: the sprite's own, grown to the phone's density. */
		private void drawIcons(Canvas g, int originX, int originZ, int at) {
			float grow = Math.max(1f, MapScreen.this.density * 0.75f);
			Hit hit = MapScreen.this.hitAt >= 0 && MapScreen.this.hitAt < MapScreen.this.hits.size() ? MapScreen.this.hits.get(MapScreen.this.hitAt) : null;
			for (MapIcons.Icon icon : MapScreen.this.icons) {
				if (icon.level != MapScreen.this.level) {
					continue;
				}
				Bitmap b = this.art(icon.function);
				if (b == null) {
					continue;
				}
				float w = b.getWidth() * grow;
				float h = b.getHeight() * grow;
				float px = MapGeometry.acrossOf(originX, icon.x, at) + at / 2f - w / 2f;
				float pz = MapGeometry.downOf(originZ, icon.z, at) + at / 2f - h / 2f;
				g.drawBitmap(b, null, new RectF(px, pz, px + w, pz + h), this.plain);
				if (hit != null && hit.icon == icon) {
					this.line.setColor(MARKER);
					this.line.setStrokeWidth(2 * MapScreen.this.density);
					g.drawOval(new RectF(px - 3, pz - 3, px + w + 3, pz + h + 3), this.line);
				}
			}
		}

		private void drawLayers(Canvas g, int originX, int originZ, int at, int x0, int z0, int x1, int z1) {
			List<MapLayers.Layer> layers = MapLayers.all();
			float r = (at >= 4 ? 5 : 4) * MapScreen.this.density * 0.8f;
			for (MapLayers.Layer layer : layers) {
				for (MapLayers.Point p : layer.points) {
					if (p.level != MapScreen.this.level || p.x < x0 || p.x > x1 || p.z < z0 || p.z > z1) {
						continue;
					}
					float px = MapGeometry.acrossOf(originX, p.x, at) + at / 2f;
					float pz = MapGeometry.downOf(originZ, p.z, at) + at / 2f;
					this.fill.setColor(0xFF100C08);
					g.drawCircle(px, pz, r + 1.5f, this.fill);
					this.fill.setColor(0xFF000000 | (p.colour != 0 ? p.colour : layer.colour));
					g.drawCircle(px, pz, r, this.fill);
				}
			}
		}

		/** MapWindow.drawLabels: biggest names first, none on top of another, cream over a shadow. */
		private void drawLabels(Canvas g, int originX, int originZ, int at, int x0, int z0, int x1, int z1) {
			// MapWindow's zooms are 1, 2 and 4 of its pixels a tile; ours are the phone's pixels.
			int likeDesktop = at / MapScreen.this.density >= 1.5f ? 2 : 1;
			List<RectF> taken = new ArrayList<RectF>();
			for (int rank = MapLabels.RANK_REGION; rank >= MapLabels.RANK_PLACE; rank--) {
				if (!MapGeometry.labelShown(rank, likeDesktop)) {
					continue;
				}
				float size = rank == MapLabels.RANK_REGION ? 15 : rank == MapLabels.RANK_TOWN ? 13 : 11;
				this.text.setTextSize(size * MapScreen.this.density);
				this.text.setTypeface(rank == MapLabels.RANK_PLACE ? Typeface.DEFAULT : Typeface.DEFAULT_BOLD);
				Paint.FontMetrics fm = this.text.getFontMetrics();
				float lineHigh = fm.descent - fm.ascent;
				for (int i = 0; i < MapLabels.NAME.length; i++) {
					if (MapLabels.RANK[i] != rank) {
						continue;
					}
					int x = MapLabels.X[i];
					int z = MapLabels.Z[i];
					if (x < x0 || x > x1 || z < z0 || z > z1) {
						continue;
					}
					String[] lines = MapLabels.lines(MapLabels.NAME[i]);
					float widest = 0;
					for (String part : lines) {
						widest = Math.max(widest, this.text.measureText(part));
					}
					float px = MapGeometry.acrossOf(originX, x, at) + at / 2f;
					float pz = MapGeometry.downOf(originZ, z, at) + at / 2f - (lines.length - 1) * lineHigh / 2f;
					RectF box = new RectF(px - widest / 2, pz - lineHigh, px + widest / 2, pz - lineHigh + lines.length * lineHigh);
					boolean room = true;
					for (RectF other : taken) {
						if (RectF.intersects(other, box)) {
							room = false;
							break;
						}
					}
					if (!room) {
						continue;
					}
					taken.add(box);
					for (int part = 0; part < lines.length; part++) {
						float tx = px - this.text.measureText(lines[part]) / 2;
						float ty = pz + part * lineHigh;
						this.text.setColor(0xFF000000);
						g.drawText(lines[part], tx + MapScreen.this.density, ty + MapScreen.this.density, this.text);
						this.text.setColor(LABEL);
						g.drawText(lines[part], tx, ty, this.text);
					}
				}
			}
		}

		private void drawMark(Canvas g, int originX, int originZ, int at) {
			if (MapScreen.this.markX < 0 || MapScreen.this.markLevel != MapScreen.this.level) {
				return;
			}
			float d = MapScreen.this.density;
			float px = MapGeometry.acrossOf(originX, MapScreen.this.markX, at) + at / 2f;
			float pz = MapGeometry.downOf(originZ, MapScreen.this.markZ, at) + at / 2f;
			float ring = 10 * d;
			this.line.setStrokeWidth(3 * d);
			this.line.setColor(DARK);
			g.drawCircle(px, pz, ring, this.line);
			this.line.setStrokeWidth(2 * d);
			this.line.setColor(MARK);
			g.drawCircle(px, pz, ring, this.line);
			g.drawLine(px, pz - ring, px, pz + ring, this.line);
			g.drawLine(px - ring, pz, px + ring, pz, this.line);
			String label = MapScreen.this.markLabel;
			if (label.length() > 0) {
				this.text.setTextSize(12 * d);
				this.text.setTypeface(Typeface.DEFAULT_BOLD);
				float tx = px - this.text.measureText(label) / 2;
				float ty = pz + ring + 14 * d;
				this.text.setColor(DARK);
				g.drawText(label, tx + d, ty + d, this.text);
				this.text.setColor(MARK);
				g.drawText(label, tx, ty, this.text);
			}
		}

		private void drawPlayer(Canvas g, int originX, int originZ, int at) {
			if (MapScreen.this.playerX < 0 || MapScreen.this.playerLevel != MapScreen.this.level) {
				return;
			}
			float d = MapScreen.this.density;
			float px = MapGeometry.acrossOf(originX, MapScreen.this.playerX, at) + at / 2f;
			float pz = MapGeometry.downOf(originZ, MapScreen.this.playerZ, at) + at / 2f;
			float arm = 7 * d;
			this.line.setStrokeWidth(4 * d);
			this.line.setColor(DARK);
			g.drawLine(px - arm, pz - arm, px + arm, pz + arm, this.line);
			g.drawLine(px - arm, pz + arm, px + arm, pz - arm, this.line);
			this.line.setStrokeWidth(2 * d);
			this.line.setColor(MARKER);
			g.drawLine(px - arm, pz - arm, px + arm, pz + arm, this.line);
			g.drawLine(px - arm, pz + arm, px + arm, pz - arm, this.line);
		}

		/** MapWindow.drawLayerKey: what each colour of dot is, in the bottom-right corner. */
		private void drawLayerKey(Canvas g, int wide, int high) {
			List<MapLayers.Layer> layers = MapLayers.all();
			if (layers.isEmpty()) {
				return;
			}
			float d = MapScreen.this.density;
			this.text.setTextSize(11 * d);
			this.text.setTypeface(Typeface.DEFAULT);
			Paint.FontMetrics fm = this.text.getFontMetrics();
			float lineHigh = fm.descent - fm.ascent;
			float widest = 0;
			for (MapLayers.Layer layer : layers) {
				widest = Math.max(widest, this.text.measureText(layer.title));
			}
			float boxWide = widest + 26 * d;
			float boxHigh = layers.size() * lineHigh + 8 * d;
			float bx = wide - boxWide - 8 * d;
			float by = high - boxHigh - 8 * d;
			this.fill.setColor(0xC8100C08);
			g.drawRect(bx, by, bx + boxWide, by + boxHigh, this.fill);
			for (int i = 0; i < layers.size(); i++) {
				MapLayers.Layer layer = layers.get(i);
				float y = by + 4 * d + i * lineHigh;
				this.fill.setColor(0xFF000000 | layer.colour);
				g.drawCircle(bx + 10 * d, y + lineHigh / 2, 4 * d, this.fill);
				this.text.setColor(LABEL);
				g.drawText(layer.title, bx + 20 * d, y - fm.ascent, this.text);
			}
		}
	}

	MapView mapView() {
		return this.view;
	}

	@Override
	public boolean onTouchEvent(MotionEvent e) {
		// Nothing under the map is the game's while the map is up.
		return true;
	}
}
