package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.SettingsMenuOpening;

/**
 * RuneLite's Ground Markers: shift-right-click a tile and "Mark tile", and it stays marked - the
 * safe spot for a boss, the tile to stand on for a cannon, where the next agility obstacle starts.
 * Each marker can carry a label and a colour of its own, and can show on the minimap.
 *
 * NOT TILE INDICATORS. That plugin outlines the tile under the cursor and the one you stand on,
 * both of which move; this keeps tiles the player chose, at world coordinates, for good.
 *
 * WHERE THEY ARE KEPT. In the plugin's own setting, as text, which is two things at once: it is
 * saved with every other setting (and so follows a settings profile, which can be linked to an
 * account), and it is RuneLite's import and export - copy the box on the settings page, paste it
 * into a friend's. One marker is "x,z,level,colour,label" in world tiles, separated by ";". A
 * colour of "-" means "whatever the colour setting says", which is what a marker made with "Each
 * marker keeps its own colour" off is.
 *
 * WHICH TILE. The settings menu has no target for bare ground - only Walk here, which carries the
 * cursor's screen position, not a tile. So the tile is the one under the cursor, which the client
 * answers a frame late and only while a plugin keeps asking (PluginContext.getHoverTileX). This
 * asks only while Shift is held, so a player who never marks anything pays nothing for it, and a
 * tile is trusted only once a few frames have been drawn with Shift down: the first answer after
 * Shift goes down is whatever was last asked, which could be anywhere.
 *
 * A SCENE-LAYER OVERLAY, under names and hitsplats, like Tile indicators, and for its reason.
 */
@PluginDescriptor(
	name = "Ground markers",
	description = "Shift-right-click a tile to mark it, with a label and colour of its own",
	key = "ground-markers",
	apiLevel = 20
)
public final class GroundMarkersPlugin extends Plugin {

	/** Frames drawn with Shift held before the tile under the cursor is trusted. See the class note. */
	static final int FRESH_FRAMES = 3;

	/** Fully clear to fully solid. RuneLite's default fill is a light wash. */
	static final int DEFAULT_FILL = 50;

	/**
	 * The most markers drawn in one frame. Only those in the loaded scene are drawn at all, so this
	 * is a guard against a pasted list of thousands on one spot, not a limit anyone meets.
	 */
	static final int MAX_DRAWN = 512;

	/** The settings menu's rows, as constants so the test and the code agree on them. */
	static final String MARK = "Mark tile";
	static final String UNMARK = "Unmark tile";
	static final String LABEL = "Label tile";
	static final String COLOUR = "Colour tile";

	@ConfigItem(keyName = "colour", name = "Marker colour",
		description = "For a new marker, and for every marker that has no colour of its own", colour = true)
	public String colour = "FFFF00";

	@ConfigItem(keyName = "rememberColour", name = "Each marker keeps its own colour",
		description = "Off: every marker is drawn in the colour above")
	public boolean rememberColour = true;

	@ConfigItem(keyName = "borderWidth", name = "Outline thickness, in pixels")
	public int borderWidth = 2;

	@ConfigItem(keyName = "fillOpacity", name = "How solid the fill is",
		description = "0 is no fill, 255 is opaque")
	public int fillOpacity = DEFAULT_FILL;

	@ConfigItem(keyName = "labels", name = "Show labels", description = "The words you gave a tile, on it")
	public boolean labels = true;

	@ConfigItem(keyName = "minimap", name = "Show markers on the minimap")
	public boolean minimap = false;

	@ConfigItem(keyName = "markers", name = "Saved markers (copy to share, paste to import)",
		description = "x,z,level,colour,label for each marked tile, separated by ;")
	public String markers = "";

	/** One marked tile, in world coordinates. colour is -1 for "the plugin's colour". */
	static final class Marker {

		final int x;
		final int z;
		final int level;
		final int colour;
		final String label;

		Marker(int x, int z, int level, int colour, String label) {
			this.x = x;
			this.z = z;
			this.level = level;
			this.colour = colour;
			this.label = label == null ? "" : label;
		}

		boolean at(int x, int z, int level) {
			return this.x == x && this.z == z && this.level == level;
		}
	}

	/** The text the list was last parsed from, so it is parsed when it changes and not per frame. */
	private String parsedFrom;
	private List<Marker> parsed = Collections.emptyList();

	/** The tile under the cursor while Shift is held, and for how many frames it has been asked. */
	private int hoverX = -1;
	private int hoverZ = -1;
	private int shiftFrames;

	protected void startUp() {
		this.shiftFrames = 0;
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public void render(OverlayGraphics g) {
				GroundMarkersPlugin.this.draw(g);
			}
		});
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_MINIMAP;
			}

			public void render(OverlayGraphics g) {
				GroundMarkersPlugin.this.drawMinimap(g);
			}
		});
	}

	protected void shutDown() {
		this.shiftFrames = 0;
		this.hoverX = -1;
		this.hoverZ = -1;
	}

	// ------------------------------------------------------------------ drawing

	private void draw(OverlayGraphics g) {
		this.trackCursor();
		if (!this.ctx.isLoggedIn()) {
			return;
		}
		List<Marker> list = this.markers();
		if (list.isEmpty()) {
			return;
		}
		int level = this.ctx.getPlane();
		int width = MarkerShapes.borderFor(this.borderWidth);
		int alpha = MarkerShapes.alphaFor(this.fillOpacity);
		int drawn = 0;
		for (int i = 0; i < list.size() && drawn < MAX_DRAWN; i++) {
			Marker m = list.get(i);
			if (m.level != level) {
				continue;
			}
			int sx = this.ctx.worldToSceneX(m.x);
			int sz = this.ctx.worldToSceneZ(m.z);
			if (!this.ctx.isInScene(sx, sz)) {
				continue;
			}
			drawn++;
			int colour = this.colourOf(m);
			// The fill first, so the outline sits on top of it rather than under its wash.
			TileIndicatorsPlugin.fillTile(this.ctx, g, sx, sz, colour, alpha);
			TileIndicatorsPlugin.outlineTile(this.ctx, g, sx, sz, colour, width);
			if (this.labels && m.label.length() > 0 && this.ctx.projectTile(sx, sz, 0)) {
				g.textCentred(this.ctx.getProjectedX(), this.ctx.getProjectedY() + 4, m.label, colour);
			}
		}
	}

	private void drawMinimap(OverlayGraphics g) {
		if (!this.minimap || !this.ctx.isLoggedIn()) {
			return;
		}
		List<Marker> list = this.markers();
		int level = this.ctx.getPlane();
		for (int i = 0; i < list.size(); i++) {
			Marker m = list.get(i);
			if (m.level != level) {
				continue;
			}
			int sx = this.ctx.worldToSceneX(m.x);
			int sz = this.ctx.worldToSceneZ(m.z);
			if (!this.ctx.isInScene(sx, sz)) {
				continue;
			}
			int[] at = this.ctx.projectMinimap(sx * 128 + 64, sz * 128 + 64);
			if (at != null) {
				MarkerShapes.minimapDot(g, at[0], at[1], this.colourOf(m));
			}
		}
	}

	/** A marker's own colour when it has one and the player wants them kept, else the setting. */
	int colourOf(Marker m) {
		return this.rememberColour && m.colour >= 0 ? m.colour : MarkerShapes.colour(this.colour);
	}

	/**
	 * Reads the tile under the cursor while Shift is down, and only then. Called every frame from
	 * the scene overlay: reading is what keeps the client answering (see the class note), and a
	 * frame is the unit the answer lags by.
	 */
	private void trackCursor() {
		if (!this.ctx.isShiftHeld() || !this.ctx.isLoggedIn()) {
			this.shiftFrames = 0;
			return;
		}
		this.hoverX = this.ctx.getHoverTileX();
		this.hoverZ = this.ctx.getHoverTileZ();
		if (this.shiftFrames < FRESH_FRAMES) {
			this.shiftFrames++;
		}
	}

	/** The scene tile to offer rows for, or null when there is no fresh one. */
	int[] cursorTile() {
		if (this.shiftFrames < FRESH_FRAMES || this.hoverX < 0 || this.hoverZ < 0
			|| !this.ctx.isInScene(this.hoverX, this.hoverZ)) {
			return null;
		}
		return new int[] { this.hoverX, this.hoverZ };
	}

	// ------------------------------------------------------------------ the settings menu

	@Subscribe
	public void onSettingsMenuOpening(SettingsMenuOpening event) {
		if (!event.isWorldMenu() || !this.ctx.isLoggedIn()) {
			return;
		}
		int[] tile = this.cursorTile();
		if (tile == null) {
			return;
		}
		final int x = this.ctx.sceneToWorldX(tile[0]);
		final int z = this.ctx.sceneToWorldZ(tile[1]);
		final int level = this.ctx.getPlane();
		final Marker existing = find(this.markers(), x, z, level);
		if (existing == null) {
			event.addRow(MARK, new Runnable() {

				public void run() {
					GroundMarkersPlugin.this.mark(x, z, level);
				}
			});
			return;
		}
		// Added bottom-up: the colour and the label, then Unmark at the top, where it is read first.
		event.addRow(COLOUR, new Runnable() {

			public void run() {
				GroundMarkersPlugin.this.askColour(x, z, level);
			}
		});
		event.addRow(LABEL, new Runnable() {

			public void run() {
				GroundMarkersPlugin.this.askLabel(x, z, level);
			}
		});
		event.addRow(UNMARK, new Runnable() {

			public void run() {
				GroundMarkersPlugin.this.unmark(x, z, level);
			}
		});
	}

	/** Marks a tile in the current colour (or none, if markers do not keep their own). */
	void mark(int x, int z, int level) {
		List<Marker> list = new ArrayList<Marker>(this.markers());
		if (find(list, x, z, level) != null) {
			return;
		}
		list.add(new Marker(x, z, level, this.rememberColour ? MarkerShapes.colour(this.colour) : -1, ""));
		this.store(list);
	}

	void unmark(int x, int z, int level) {
		List<Marker> list = new ArrayList<Marker>(this.markers());
		for (int i = list.size() - 1; i >= 0; i--) {
			if (list.get(i).at(x, z, level)) {
				list.remove(i);
			}
		}
		this.store(list);
	}

	/** Replaces one marker's label; "" takes it off. */
	void setLabel(int x, int z, int level, String label) {
		this.replace(x, z, level, null, MarkerShapes.clean(label));
	}

	/** Replaces one marker's colour. */
	void setColour(int x, int z, int level, int colour) {
		this.replace(x, z, level, Integer.valueOf(colour & 0xFFFFFF), null);
	}

	private void replace(int x, int z, int level, Integer colour, String label) {
		List<Marker> list = new ArrayList<Marker>(this.markers());
		for (int i = 0; i < list.size(); i++) {
			Marker m = list.get(i);
			if (m.at(x, z, level)) {
				list.set(i, new Marker(x, z, level, colour == null ? m.colour : colour.intValue(),
					label == null ? m.label : label));
			}
		}
		this.store(list);
	}

	private void askLabel(final int x, final int z, final int level) {
		Marker m = find(this.markers(), x, z, level);
		this.openTextInput("Label for this tile (leave it empty for none)", m == null ? "" : m.label,
			new java.util.function.Consumer<String>() {

				public void accept(String typed) {
					GroundMarkersPlugin.this.setLabel(x, z, level, typed);
				}
			});
	}

	private void askColour(final int x, final int z, final int level) {
		this.openTextInput("Colour for this tile: a name such as red, or six hex digits", "",
			new java.util.function.Consumer<String>() {

				public void accept(String typed) {
					int colour = MarkerShapes.typedColour(typed);
					if (colour < 0) {
						GroundMarkersPlugin.this.ctx.addChatMessage("That is not a colour: try red, green, blue, "
							+ "yellow, cyan, orange, pink, purple, white, or six hex digits like FF8000.");
						return;
					}
					GroundMarkersPlugin.this.setColour(x, z, level, colour);
				}
			});
	}

	// ------------------------------------------------------------------ the saved text

	/** The parsed list, re-read only when the setting's text has changed. */
	List<Marker> markers() {
		String text = this.markers == null ? "" : this.markers;
		if (!text.equals(this.parsedFrom)) {
			this.parsed = parse(text);
			this.parsedFrom = text;
		}
		return this.parsed;
	}

	private void store(List<Marker> list) {
		String text = format(list);
		this.markers = text;
		MarkerShapes.save(this.config, "markers", text);
	}

	static Marker find(List<Marker> list, int x, int z, int level) {
		for (int i = 0; i < list.size(); i++) {
			if (list.get(i).at(x, z, level)) {
				return list.get(i);
			}
		}
		return null;
	}

	/**
	 * The saved text, read leniently: a marker that does not parse is skipped rather than throwing
	 * the rest away, because this is a box a player pastes into, and one bad paste must not lose
	 * every marker they had. A repeated tile keeps its first copy.
	 */
	static List<Marker> parse(String text) {
		List<Marker> out = new ArrayList<Marker>();
		if (text == null) {
			return out;
		}
		String[] entries = text.split(";");
		for (int i = 0; i < entries.length; i++) {
			String[] f = entries[i].split(",", 5);
			if (f.length < 3) {
				continue;
			}
			try {
				int x = Integer.parseInt(f[0].trim());
				int z = Integer.parseInt(f[1].trim());
				int level = Integer.parseInt(f[2].trim());
				if (level < 0 || level > 3 || x < 0 || z < 0) {
					continue;
				}
				int colour = f.length > 3 ? MarkerShapes.typedColour(f[3]) : -1;
				String label = f.length > 4 ? MarkerShapes.clean(f[4]) : "";
				if (find(out, x, z, level) == null) {
					out.add(new Marker(x, z, level, colour, label));
				}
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
			out.append(m.x).append(',').append(m.z).append(',').append(m.level).append(',')
				.append(m.colour < 0 ? "-" : jagex2.client.plugin.PluginConfig.toHex(m.colour));
			if (m.label.length() > 0) {
				out.append(',').append(m.label);
			}
		}
		return out.toString();
	}
}
