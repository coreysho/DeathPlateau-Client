package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.ConfigList;
import jagex2.client.plugin.MouseCapture;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;

/**
 * RuneLite's Screen Markers: boxes the player draws on the game screen and keeps there - round the
 * prayer to flick, the inventory slot the food goes in, the corner of the minimap a boss's attack
 * shows in. Each has a name, a border colour and thickness, a fill, and can be hidden or labelled.
 *
 * THE PANEL. RuneLite keeps markers in a sidebar panel of their own, with a "+" to start one and a
 * box per marker. This is that panel on the rail ("Screen markers", the marker icon): the first row
 * is the creation control - Add, then Cancel while drawing, then Save once a box is drawn - and
 * every marker below it has a Show/Hide button and a right-click menu for what RuneLite's box has
 * spinners, colour pickers and a delete button for. Colours are typed into the game's own
 * input box, a name such as red or six hex digits, as Ground markers' and Object markers' are.
 *
 * DRAWING ONE is RuneLite's: press Add, press on the game where a corner goes and drag to the
 * other, and let go; drag again to redo it, then Save. A right-click while drawing cancels, as
 * RuneLite's does. While a box is being drawn the plugin has the mouse (Plugin.setMouseCapture)
 * and the game does not see the clicks, so drawing round a prayer does not switch it on.
 *
 * OVER EVERYTHING (Overlay.LAYER_TOP), in the game window's coordinates - RuneLite's ALWAYS_ON_TOP
 * - so a box round an inventory slot sits over the side panel and a box over the minimap over the
 * minimap. Fixed mode's frame is 765x503 and never moves; a resizable window's panels move with its
 * size, and a marker stays where it was put on the window, which is what RuneLite's do too.
 *
 * WHERE THEY ARE KEPT. In the plugin's own "markers" setting, as text, so they are saved with every
 * other setting, follow a settings profile, and can be copied out and pasted into another player's
 * client. One marker is "x,y,width,height,border,thickness,fill,fillOpacity,flags,name", markers
 * separated by ";"; flags holds v for shown and l for labelled.
 *
 * COLOURS WITHOUT ALPHA. RuneLite's border and fill colours each carry their own see-through; the
 * fill has an opacity here instead (RuneLite's default fill is a colour with none, so the box is
 * empty until a fill colour is chosen - and then it is RuneLite's 75 of 255, as its picker does),
 * and the border is solid.
 */
@PluginDescriptor(
	name = "Screen markers",
	description = "Draw boxes on the game screen and keep them there",
	key = "screen-markers",
	apiLevel = 27,
	enabledByDefault = true
)
public final class ScreenMarkersPlugin extends Plugin {

	/** RuneLite's new marker: green, three pixels thick, nothing inside, shown, unlabelled. */
	static final int DEFAULT_BORDER = 0x00FF00;
	static final int DEFAULT_THICKNESS = 3;
	static final int DEFAULT_FILL = 0x00FF00;
	static final int DEFAULT_FILL_OPACITY = 0;

	/** What RuneLite's picker gives a fill chosen over a fully see-through one. */
	static final int PICKED_FILL_OPACITY = 75;

	/** Thickest border a player can type. RuneLite's spinner has no top; a box this wide is solid. */
	static final int MAX_THICKNESS = 50;

	/** RuneLite's DEFAULT_SIZE: a press with no drag is a 2x2 box rather than none. */
	static final int MIN_SIZE = 2;

	/** The menu on a marker's row, in this order. */
	static final String RENAME = "Rename";
	static final String BORDER_COLOUR = "Border colour";
	static final String THICKNESS = "Border thickness";
	static final String FILL_COLOUR = "Fill colour";
	static final String FILL_OPACITY = "Fill opacity";
	static final String SHOW_LABEL = "Show label";
	static final String HIDE_LABEL = "Hide label";
	static final String REDRAW = "Redraw";
	static final String DELETE = "Delete";

	@ConfigItem(keyName = "markers", name = "Saved markers (copy to share, paste to import)",
		description = "x,y,width,height,border,thickness,fill,fillOpacity,flags,name for each marker, separated by ;")
	public String markers = "";

	/** One marker, in the game window's coordinates. */
	static final class Marker {

		int x;
		int y;
		int width;
		int height;
		int border = DEFAULT_BORDER;
		int thickness = DEFAULT_THICKNESS;
		int fill = DEFAULT_FILL;
		int fillOpacity = DEFAULT_FILL_OPACITY;
		boolean visible = true;
		boolean labelled;
		String name = "";
	}

	private String parsedFrom;
	private List<Marker> parsed = Collections.emptyList();

	/** Drawing a box: true from Add until Save or Cancel. */
	boolean creating;
	/** The marker a Redraw is redrawing, or null for a new one. */
	Marker redrawing;
	/** The box so far, or null before the first press. */
	int[] drawn;
	/** Where the press that started the box was. */
	private int startX;
	private int startY;

	private final MouseCapture capture = new MouseCapture() {

		public void pressed(int x, int y, int button) {
			if (button == 2) {
				// RuneLite: any other button while drawing gives the marker up.
				ScreenMarkersPlugin.this.finish(true);
				return;
			}
			ScreenMarkersPlugin.this.startX = x;
			ScreenMarkersPlugin.this.startY = y;
			ScreenMarkersPlugin.this.drawn = new int[] { x, y, MIN_SIZE, MIN_SIZE };
			ScreenMarkersPlugin.this.ctx.requestFrameRedraw();
		}

		public void dragged(int x, int y) {
			ScreenMarkersPlugin.this.drawn = box(ScreenMarkersPlugin.this.startX, ScreenMarkersPlugin.this.startY, x, y);
			ScreenMarkersPlugin.this.ctx.requestFrameRedraw();
		}

		public void released(int x, int y) {
			ScreenMarkersPlugin.this.drawn = box(ScreenMarkersPlugin.this.startX, ScreenMarkersPlugin.this.startY, x, y);
			ScreenMarkersPlugin.this.ctx.requestFrameRedraw();
		}
	};

	protected void startUp() {
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				ScreenMarkersPlugin.this.draw(g);
			}

			public int layer() {
				return LAYER_TOP;
			}

			public boolean movable() {
				return false;
			}

			public boolean active() {
				return ScreenMarkersPlugin.this.anythingToDraw();
			}
		});
		this.addPanel("Screen markers", "marker", this.panel());
	}

	protected void shutDown() {
		boolean had = this.anythingToDraw();
		this.creating = false;
		this.redrawing = null;
		this.drawn = null;
		this.setMouseCapture(null);
		if (had && this.ctx != null) {
			// The boxes were laid over the side panel and the chatbox as they went on the screen;
			// put the plain ones back.
			this.ctx.requestFrameRedraw();
		}
	}

	// ------------------------------------------------------------------ drawing a box

	/** The box with corners at the press and the cursor, either way round, never under 2x2. */
	static int[] box(int x0, int y0, int x1, int y1) {
		int x = Math.min(x0, x1);
		int y = Math.min(y0, y1);
		return new int[] { x, y, Math.max(MIN_SIZE, Math.abs(x1 - x0)), Math.max(MIN_SIZE, Math.abs(y1 - y0)) };
	}

	/** Add, or Redraw on a marker: the next press on the game starts a box. */
	void begin(Marker redraw) {
		this.creating = true;
		this.redrawing = redraw;
		this.drawn = null;
		this.setMouseCapture(this.capture);
		this.ctx.requestFrameRedraw();
	}

	/** Save (aborted false) or Cancel. */
	void finish(boolean aborted) {
		if (!aborted && this.creating && this.drawn != null) {
			List<Marker> list = new ArrayList<Marker>(this.markers());
			Marker m = this.redrawing;
			if (m == null || !list.contains(m)) {
				m = new Marker();
				m.name = "Marker " + (list.size() + 1);
				list.add(m);
			}
			m.x = this.drawn[0];
			m.y = this.drawn[1];
			m.width = this.drawn[2];
			m.height = this.drawn[3];
			this.store(list);
		}
		this.creating = false;
		this.redrawing = null;
		this.drawn = null;
		this.setMouseCapture(null);
		this.ctx.requestFrameRedraw();
	}

	// ------------------------------------------------------------------ the overlay

	boolean anythingToDraw() {
		if (this.creating && this.drawn != null) {
			return true;
		}
		List<Marker> list = this.markers();
		for (int i = 0; i < list.size(); i++) {
			if (list.get(i).visible) {
				return true;
			}
		}
		return false;
	}

	void draw(OverlayGraphics g) {
		List<Marker> list = this.markers();
		for (int i = 0; i < list.size(); i++) {
			Marker m = list.get(i);
			// The marker being redrawn shows where it is going, not where it was.
			if (m.visible && !(this.creating && this.drawn != null && m == this.redrawing)) {
				drawMarker(g, m.x, m.y, m.width, m.height, m.border, m.thickness, m.fill, m.fillOpacity,
					m.labelled ? m.name : null);
			}
		}
		if (this.creating && this.drawn != null) {
			Marker look = this.redrawing;
			drawMarker(g, this.drawn[0], this.drawn[1], this.drawn[2], this.drawn[3],
				look == null ? DEFAULT_BORDER : look.border, look == null ? DEFAULT_THICKNESS : look.thickness,
				look == null ? DEFAULT_FILL : look.fill, look == null ? DEFAULT_FILL_OPACITY : look.fillOpacity, null);
		}
	}

	/**
	 * RuneLite's ScreenMarkerRenderable: the fill inside the border, the border drawn INWARD from
	 * the box's edge so a marker is exactly the size it was drawn (its stroke is centred half a
	 * thickness in for that reason), and the label on the line just above the top left corner -
	 * RuneLite draws it at (0, 0), which puts its baseline on the box's top edge.
	 */
	static void drawMarker(OverlayGraphics g, int x, int y, int w, int h, int border, int thickness, int fill,
		int fillOpacity, String label) {
		int t = Math.max(0, Math.min(thickness, Math.min(w, h) / 2 + 1));
		if (fillOpacity > 0 && w - t * 2 > 0 && h - t * 2 > 0) {
			// 255 is the colour itself: the client's blend takes it as 255/256, a shade off.
			if (fillOpacity >= 255) {
				g.fill(x + t, y + t, w - t * 2, h - t * 2, fill);
			} else {
				g.fillAlpha(x + t, y + t, w - t * 2, h - t * 2, fill, MarkerShapes.alphaFor(fillOpacity));
			}
		}
		if (t > 0) {
			g.fill(x, y, w, t, border);
			g.fill(x, y + h - t, w, t, border);
			if (h - t * 2 > 0) {
				g.fill(x, y + t, t, h - t * 2, border);
				g.fill(x + w - t, y + t, t, h - t * 2, border);
			}
		}
		if (label != null && label.length() > 0) {
			g.text(x, y, label, border);
		}
	}

	// ------------------------------------------------------------------ the panel

	private ConfigList panel() {
		return new ConfigList() {

			public int size() {
				return 1 + ScreenMarkersPlugin.this.markers().size();
			}

			public String label(int index) {
				if (index == 0) {
					return ScreenMarkersPlugin.this.redrawing != null
						? "Redrawing " + ScreenMarkersPlugin.this.redrawing.name : "New marker";
				}
				Marker m = ScreenMarkersPlugin.this.marker(index);
				return m == null ? null : m.name;
			}

			public String detail(int index) {
				if (index == 0) {
					return ScreenMarkersPlugin.this.creationHint();
				}
				Marker m = ScreenMarkersPlugin.this.marker(index);
				return m == null ? null : describe(m);
			}

			public String action(int index) {
				if (index == 0) {
					ScreenMarkersPlugin p = ScreenMarkersPlugin.this;
					return !p.creating ? "Add" : p.drawn == null ? "Cancel" : "Save";
				}
				Marker m = ScreenMarkersPlugin.this.marker(index);
				return m == null ? null : m.visible ? "Hide" : "Show";
			}

			public void onAction(int index) {
				ScreenMarkersPlugin p = ScreenMarkersPlugin.this;
				if (index == 0) {
					if (!p.creating) {
						p.begin(null);
					} else {
						p.finish(p.drawn == null);
					}
					return;
				}
				Marker m = p.marker(index);
				if (m != null) {
					m.visible = !m.visible;
					p.store(p.markers());
				}
			}

			/** A rail page has no cross on its rows; Delete is on the menu, where a slip cannot reach it. */
			public boolean removable(int index) {
				return false;
			}

			public String[] menu(int index) {
				if (index == 0) {
					ScreenMarkersPlugin p = ScreenMarkersPlugin.this;
					return p.creating && p.drawn != null ? new String[] { "Cancel" } : null;
				}
				Marker m = ScreenMarkersPlugin.this.marker(index);
				if (m == null) {
					return null;
				}
				return new String[] { RENAME, BORDER_COLOUR, THICKNESS, FILL_COLOUR, FILL_OPACITY,
					m.labelled ? HIDE_LABEL : SHOW_LABEL, REDRAW, DELETE };
			}

			public void onMenu(ConfigList.Row row, int option) {
				if (row == null || row.menu == null || option < 0 || option >= row.menu.length) {
					return;
				}
				if (row.index == 0) {
					ScreenMarkersPlugin.this.finish(true);
					return;
				}
				ScreenMarkersPlugin.this.choose(row.index, row.menu[option]);
			}

			public String emptyMessage() {
				return "Press Add, then drag a box on the game screen.";
			}
		};
	}

	String creationHint() {
		if (!this.creating) {
			return "Press Add, then drag a box anywhere on the game screen.";
		}
		if (this.drawn == null) {
			return "Drag a box on the game screen. Right-click to cancel.";
		}
		return "Drag again to redo it, or save it. Right-click the game to cancel.";
	}

	static String describe(Marker m) {
		StringBuilder out = new StringBuilder();
		out.append(m.width).append(" x ").append(m.height).append(" at ").append(m.x).append(", ").append(m.y);
		if (!m.visible) {
			out.append(" - hidden");
		}
		return out.toString();
	}

	/** The marker a panel row (1 onwards) shows. */
	Marker marker(int row) {
		List<Marker> list = this.markers();
		return row >= 1 && row <= list.size() ? list.get(row - 1) : null;
	}

	void delete(int row) {
		Marker m = this.marker(row);
		if (m == null) {
			return;
		}
		if (m == this.redrawing) {
			this.finish(true);
		}
		List<Marker> list = new ArrayList<Marker>(this.markers());
		list.remove(m);
		this.store(list);
	}

	void choose(int row, String word) {
		final Marker m = this.marker(row);
		if (m == null || word == null) {
			return;
		}
		if (RENAME.equals(word)) {
			this.openTextInput("Name for this marker", m.name, new java.util.function.Consumer<String>() {

				public void accept(String typed) {
					String name = MarkerShapes.clean(typed);
					if (name.length() > 0) {
						m.name = name;
						ScreenMarkersPlugin.this.store(ScreenMarkersPlugin.this.markers());
					}
				}
			});
		} else if (BORDER_COLOUR.equals(word) || FILL_COLOUR.equals(word)) {
			final boolean fill = FILL_COLOUR.equals(word);
			this.openTextInput((fill ? "Fill" : "Border") + " colour: a name such as red, or six hex digits",
				PluginConfig.toHex(fill ? m.fill : m.border), new java.util.function.Consumer<String>() {

					public void accept(String typed) {
						int colour = MarkerShapes.typedColour(typed);
						if (colour < 0) {
							ScreenMarkersPlugin.this.ctx.addChatMessage("That is not a colour: try red, green, blue, "
								+ "yellow, cyan, orange, pink, purple, white, or six hex digits like FF8000.");
							return;
						}
						if (fill) {
							m.fill = colour;
							if (m.fillOpacity == 0) {
								m.fillOpacity = PICKED_FILL_OPACITY;
							}
						} else {
							m.border = colour;
						}
						ScreenMarkersPlugin.this.store(ScreenMarkersPlugin.this.markers());
					}
				});
		} else if (THICKNESS.equals(word) || FILL_OPACITY.equals(word)) {
			final boolean opacity = FILL_OPACITY.equals(word);
			this.openTextInput(opacity ? "Fill opacity: 0 is see-through, 255 is solid"
				: "Border thickness in pixels: 0 to " + MAX_THICKNESS, String.valueOf(opacity ? m.fillOpacity : m.thickness),
				new java.util.function.Consumer<String>() {

					public void accept(String typed) {
						int value;
						try {
							value = Integer.parseInt(typed.trim());
						} catch (NumberFormatException notANumber) {
							ScreenMarkersPlugin.this.ctx.addChatMessage("That is not a number.");
							return;
						}
						if (opacity) {
							m.fillOpacity = MarkerShapes.alphaFor(value);
						} else {
							m.thickness = thickness(value);
						}
						ScreenMarkersPlugin.this.store(ScreenMarkersPlugin.this.markers());
					}
				});
		} else if (SHOW_LABEL.equals(word) || HIDE_LABEL.equals(word)) {
			m.labelled = SHOW_LABEL.equals(word);
			this.store(this.markers());
		} else if (REDRAW.equals(word)) {
			this.begin(m);
		} else if (DELETE.equals(word)) {
			this.delete(row);
		}
	}

	static int thickness(int value) {
		return value < 0 ? 0 : value > MAX_THICKNESS ? MAX_THICKNESS : value;
	}

	// ------------------------------------------------------------------ the saved text

	List<Marker> markers() {
		String text = this.markers == null ? "" : this.markers;
		if (!text.equals(this.parsedFrom)) {
			this.parsed = parse(text);
			this.parsedFrom = text;
		}
		return this.parsed;
	}

	/** Saves the list as it is now, and puts the screen right. */
	void store(List<Marker> list) {
		String text = format(list);
		this.markers = text;
		this.parsed = list;
		this.parsedFrom = text;
		MarkerShapes.save(this.config, "markers", text);
		if (this.ctx != null) {
			this.ctx.requestFrameRedraw();
		}
	}

	/** Lenient, like the other markers: a bad entry is skipped, not the whole list. */
	static List<Marker> parse(String text) {
		List<Marker> out = new ArrayList<Marker>();
		if (text == null) {
			return out;
		}
		String[] entries = text.split(";");
		for (int i = 0; i < entries.length; i++) {
			// The name is last and the only free text, so it keeps any commas it has.
			String[] f = entries[i].split(",", 10);
			if (f.length < 4) {
				continue;
			}
			try {
				Marker m = new Marker();
				m.x = Integer.parseInt(f[0].trim());
				m.y = Integer.parseInt(f[1].trim());
				m.width = Integer.parseInt(f[2].trim());
				m.height = Integer.parseInt(f[3].trim());
				if (m.width < 1 || m.height < 1) {
					continue;
				}
				if (f.length > 4) {
					int c = MarkerShapes.typedColour(f[4]);
					m.border = c < 0 ? DEFAULT_BORDER : c;
				}
				if (f.length > 5) {
					m.thickness = thickness(Integer.parseInt(f[5].trim()));
				}
				if (f.length > 6) {
					int c = MarkerShapes.typedColour(f[6]);
					m.fill = c < 0 ? DEFAULT_FILL : c;
				}
				if (f.length > 7) {
					m.fillOpacity = MarkerShapes.alphaFor(Integer.parseInt(f[7].trim()));
				}
				if (f.length > 8) {
					String flags = f[8].trim();
					m.visible = flags.indexOf('v') >= 0;
					m.labelled = flags.indexOf('l') >= 0;
				}
				m.name = f.length > 9 ? MarkerShapes.clean(f[9]) : "";
				if (m.name.length() == 0) {
					m.name = "Marker " + (out.size() + 1);
				}
				out.add(m);
			} catch (NumberFormatException skipped) {
				// one bad entry, not a bad list
			}
		}
		return out;
	}

	static String format(List<Marker> list) {
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < list.size(); i++) {
			Marker m = list.get(i);
			if (out.length() > 0) {
				out.append(';');
			}
			out.append(m.x).append(',').append(m.y).append(',').append(m.width).append(',').append(m.height)
				.append(',').append(PluginConfig.toHex(m.border)).append(',').append(m.thickness)
				.append(',').append(PluginConfig.toHex(m.fill)).append(',').append(m.fillOpacity)
				.append(',').append(m.visible ? "v" : "").append(m.labelled ? "l" : "").append(m.visible || m.labelled ? "" : "-")
				.append(',').append(MarkerShapes.clean(m.name));
		}
		return out.toString();
	}
}
