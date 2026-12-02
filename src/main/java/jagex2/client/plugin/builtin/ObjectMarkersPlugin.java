package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jagex2.client.MenuSwaps;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.SceneLoc;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameTick;
import jagex2.client.plugin.event.MenuOptionClicked;
import jagex2.client.plugin.event.SettingsMenuOpening;

/**
 * RuneLite's Object Markers: shift-right-click a piece of scenery and "Mark object", and it is
 * outlined from then on - the bank booth you use, the rock you mine, the one ladder of four that
 * goes where you want.
 *
 * ONE OBJECT, NOT EVERY ONE OF ITS KIND. A marker is the loc's id AND the world tile it stands on,
 * as RuneLite keys it, so marking one tree does not light up the forest. The tile is the loc's
 * south-west corner, which is what the menu row carries and what PluginContext.findLocs reports, so
 * a two-tile table is one marker however it is clicked.
 *
 * THE ID IS THE ONE IN THE SCENE, which for a multiloc - a door, a farming patch, a quest's
 * changing scenery - is the parent rather than the form it is showing. So a marked door stays
 * marked open or shut, which is what a player who marked it wanted.
 *
 * DRAWN AS ITS SHAPE: the outline of its model as the scene drew it (PluginContext.getLocHull),
 * RuneLite's "hull". Where there is no shape to have - a diagonal wall decoration - it falls back to
 * the tiles it stands on, and the tiles can be asked for as well. A fill is a wash over the shape.
 *
 * KEPT IN THE PLUGIN'S OWN SETTING, as text, the way Ground markers keeps tiles: "id,x,z,level,colour"
 * per object, separated by ";". It follows the settings profile, and it is RuneLite's import and
 * export - copy the box, paste it elsewhere.
 *
 * THE SCENE IS WALKED ON A TICK, NOT A FRAME. findLocs is a walk of the whole 104x104 grid, so it
 * is done once a game tick for the objects marked on this level, and at once when one is marked or
 * unmarked; each frame only projects what that walk found.
 */
@PluginDescriptor(
	name = "Object markers",
	description = "Shift-right-click an object to outline it, wherever you see it again",
	key = "object-markers",
	apiLevel = 20
)
public final class ObjectMarkersPlugin extends Plugin {

	static final String MARK = "Mark object";
	static final String UNMARK = "Unmark object";
	static final String COLOUR = "Colour object";

	/** The client's kind tag for a loc's menu rows ("Chop down @cya@Tree"). */
	static final String LOC_KIND = "cya";

	@ConfigItem(keyName = "colour", name = "Marker colour",
		description = "For a new marker, and for every marker that has no colour of its own", colour = true)
	public String colour = "FFFF00";

	@ConfigItem(keyName = "rememberColour", name = "Each marker keeps its own colour",
		description = "Off: every marker is drawn in the colour above")
	public boolean rememberColour = true;

	@ConfigItem(keyName = "hull", name = "Outline the object's shape")
	public boolean hull = true;

	@ConfigItem(keyName = "tile", name = "Outline the tiles it stands on")
	public boolean tile = false;

	@ConfigItem(keyName = "borderWidth", name = "Outline thickness, in pixels")
	public int borderWidth = 2;

	@ConfigItem(keyName = "fillOpacity", name = "How solid the fill is",
		description = "0 is no fill, 255 is opaque")
	public int fillOpacity = 20;

	@ConfigItem(keyName = "objects", name = "Saved objects (copy to share, paste to import)",
		description = "id,x,z,level,colour for each marked object, separated by ;")
	public String objects = "";

	/** One marked object: its id and its south-west tile in world coordinates. colour -1 is the plugin's. */
	static final class Marker {

		final int id;
		final int x;
		final int z;
		final int level;
		final int colour;

		Marker(int id, int x, int z, int level, int colour) {
			this.id = id;
			this.x = x;
			this.z = z;
			this.level = level;
			this.colour = colour;
		}

		boolean is(int id, int x, int z, int level) {
			return this.id == id && this.x == x && this.z == z && this.level == level;
		}
	}

	/** A marked object the last walk of the scene found, and the colour it is drawn in. */
	static final class Found {

		final SceneLoc loc;
		final Marker marker;

		Found(SceneLoc loc, Marker marker) {
			this.loc = loc;
			this.marker = marker;
		}
	}

	private String parsedFrom;
	private List<Marker> parsed = Collections.emptyList();

	/** What the last scan found. Replaced whole, never edited, so a frame mid-scan sees one or the other. */
	private List<Found> found = Collections.emptyList();

	protected void startUp() {
		this.found = Collections.emptyList();
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public void render(OverlayGraphics g) {
				ObjectMarkersPlugin.this.draw(g);
			}
		});
	}

	protected void shutDown() {
		this.found = Collections.emptyList();
	}

	// ------------------------------------------------------------------ finding them

	@Subscribe
	public void onGameTick(GameTick event) {
		this.scan();
	}

	/** Walks the scene for the objects marked on this level. Package-visible for the test. */
	void scan() {
		if (!this.ctx.isLoggedIn()) {
			this.found = Collections.emptyList();
			return;
		}
		List<Marker> list = this.markers();
		int level = this.ctx.getPlane();
		int[] ids = new int[list.size()];
		int n = 0;
		for (int i = 0; i < list.size(); i++) {
			Marker m = list.get(i);
			if (m.level == level && this.ctx.isInScene(this.ctx.worldToSceneX(m.x), this.ctx.worldToSceneZ(m.z))) {
				ids[n++] = m.id;
			}
		}
		if (n == 0) {
			// Nothing marked here, so the grid is not walked at all - the common case, every tick.
			this.found = Collections.emptyList();
			return;
		}
		List<SceneLoc> locs = this.ctx.findLocs(java.util.Arrays.copyOf(ids, n));
		List<Found> next = new ArrayList<Found>();
		for (int i = 0; i < locs.size(); i++) {
			SceneLoc loc = locs.get(i);
			Marker m = find(list, loc.id, this.ctx.sceneToWorldX(loc.sceneTileX),
				this.ctx.sceneToWorldZ(loc.sceneTileZ), loc.level);
			if (m != null) {
				next.add(new Found(loc, m));
			}
		}
		this.found = next;
	}

	// ------------------------------------------------------------------ drawing

	private void draw(OverlayGraphics g) {
		List<Found> list = this.found;
		if (list.isEmpty() || !this.ctx.isLoggedIn() || (!this.hull && !this.tile)) {
			return;
		}
		int width = MarkerShapes.borderFor(this.borderWidth);
		int alpha = MarkerShapes.alphaFor(this.fillOpacity);
		for (int i = 0; i < list.size(); i++) {
			Found f = list.get(i);
			int colour = this.colourOf(f.marker);
			boolean outlined = false;
			if (this.hull) {
				int[] shape = this.ctx.getLocHull(f.loc);
				if (shape != null) {
					MarkerShapes.fill(g, shape, colour, alpha);
					MarkerShapes.outline(g, shape, colour, width);
					outlined = true;
				}
			}
			// The tiles when asked for, and in place of a shape the object does not have - a marked
			// thing that draws nothing at all would look like a marker that did not take.
			if (this.tile || !outlined) {
				for (int dx = 0; dx < f.loc.width; dx++) {
					for (int dz = 0; dz < f.loc.length; dz++) {
						if (!outlined) {
							TileIndicatorsPlugin.fillTile(this.ctx, g, f.loc.sceneTileX + dx, f.loc.sceneTileZ + dz, colour, alpha);
						}
						TileIndicatorsPlugin.outlineTile(this.ctx, g, f.loc.sceneTileX + dx, f.loc.sceneTileZ + dz, colour, width);
					}
				}
			}
		}
	}

	int colourOf(Marker m) {
		return this.rememberColour && m.colour >= 0 ? m.colour : MarkerShapes.colour(this.colour);
	}

	// ------------------------------------------------------------------ the settings menu

	/**
	 * A row per object under the cursor. The targets the event carries are names and verbs; the id
	 * and the tile are only in the real menu's rows, which are still in place while this runs, so
	 * the rows are walked (PluginContext.getMenuTarget). One object offers several rows - Chop
	 * down, Examine - and gets one Mark.
	 */
	@Subscribe
	public void onSettingsMenuOpening(SettingsMenuOpening event) {
		if (!event.isWorldMenu() || !this.ctx.isLoggedIn()) {
			return;
		}
		List<int[]> seen = new ArrayList<int[]>();
		int size = this.ctx.getMenuSize();
		for (int i = 1; i < size; i++) {
			MenuOptionClicked.Target target = this.ctx.getMenuTarget(i);
			if (!target.is(MenuOptionClicked.Target.LOC) || target.id < 0 || target.sceneTileX < 0
				|| target.sceneTileZ < 0) {
				continue;
			}
			boolean dup = false;
			for (int j = 0; j < seen.size(); j++) {
				int[] s = seen.get(j);
				if (s[0] == target.id && s[1] == target.sceneTileX && s[2] == target.sceneTileZ) {
					dup = true;
					break;
				}
			}
			if (dup) {
				continue;
			}
			seen.add(new int[] { target.id, target.sceneTileX, target.sceneTileZ });
			this.addRows(event, target.id, target.sceneTileX, target.sceneTileZ, this.nameFor(i, target.id));
		}
	}

	private void addRows(SettingsMenuOpening event, final int id, int sceneX, int sceneZ, String name) {
		final int x = this.ctx.sceneToWorldX(sceneX);
		final int z = this.ctx.sceneToWorldZ(sceneZ);
		final int level = this.ctx.getPlane();
		String shown = " @" + LOC_KIND + "@" + name;
		if (find(this.markers(), id, x, z, level) == null) {
			event.addRow(MARK + shown, new Runnable() {

				public void run() {
					ObjectMarkersPlugin.this.mark(id, x, z, level);
				}
			});
			return;
		}
		event.addRow(COLOUR + shown, new Runnable() {

			public void run() {
				ObjectMarkersPlugin.this.askColour(id, x, z, level);
			}
		});
		event.addRow(UNMARK + shown, new Runnable() {

			public void run() {
				ObjectMarkersPlugin.this.unmark(id, x, z, level);
			}
		});
	}

	/** The name on the row - a multiloc's current form's, as the player sees it - or the cache's. */
	private String nameFor(int row, int id) {
		String option = this.ctx.getMenuOption(row);
		int at = MenuSwaps.tagAt(option);
		if (at >= 0) {
			String name = MenuSwaps.parseTarget(option, at);
			if (name.length() > 0) {
				return name;
			}
		}
		String cached = this.ctx.getLocName(id);
		return cached.length() > 0 ? cached : "object";
	}

	void mark(int id, int x, int z, int level) {
		List<Marker> list = new ArrayList<Marker>(this.markers());
		if (find(list, id, x, z, level) == null) {
			list.add(new Marker(id, x, z, level, this.rememberColour ? MarkerShapes.colour(this.colour) : -1));
			this.store(list);
		}
	}

	void unmark(int id, int x, int z, int level) {
		List<Marker> list = new ArrayList<Marker>(this.markers());
		for (int i = list.size() - 1; i >= 0; i--) {
			if (list.get(i).is(id, x, z, level)) {
				list.remove(i);
			}
		}
		this.store(list);
	}

	void setColour(int id, int x, int z, int level, int colour) {
		List<Marker> list = new ArrayList<Marker>(this.markers());
		for (int i = 0; i < list.size(); i++) {
			if (list.get(i).is(id, x, z, level)) {
				list.set(i, new Marker(id, x, z, level, colour & 0xFFFFFF));
			}
		}
		this.store(list);
	}

	private void askColour(final int id, final int x, final int z, final int level) {
		this.openTextInput("Colour for this object: a name such as red, or six hex digits", "",
			new java.util.function.Consumer<String>() {

				public void accept(String typed) {
					int colour = MarkerShapes.typedColour(typed);
					if (colour < 0) {
						ObjectMarkersPlugin.this.ctx.addChatMessage("That is not a colour: try red, green, blue, "
							+ "yellow, cyan, orange, pink, purple, white, or six hex digits like FF8000.");
						return;
					}
					ObjectMarkersPlugin.this.setColour(id, x, z, level, colour);
				}
			});
	}

	// ------------------------------------------------------------------ the saved text

	List<Marker> markers() {
		String text = this.objects == null ? "" : this.objects;
		if (!text.equals(this.parsedFrom)) {
			this.parsed = parse(text);
			this.parsedFrom = text;
		}
		return this.parsed;
	}

	/** Saves, and looks again at once, so a mark appears now rather than on the next tick. */
	private void store(List<Marker> list) {
		String text = format(list);
		this.objects = text;
		MarkerShapes.save(this.config, "objects", text);
		this.scan();
	}

	static Marker find(List<Marker> list, int id, int x, int z, int level) {
		for (int i = 0; i < list.size(); i++) {
			if (list.get(i).is(id, x, z, level)) {
				return list.get(i);
			}
		}
		return null;
	}

	/** Lenient, like Ground markers': a bad entry is skipped, not the whole list. */
	static List<Marker> parse(String text) {
		List<Marker> out = new ArrayList<Marker>();
		if (text == null) {
			return out;
		}
		String[] entries = text.split(";");
		for (int i = 0; i < entries.length; i++) {
			String[] f = entries[i].split(",");
			if (f.length < 4) {
				continue;
			}
			try {
				int id = Integer.parseInt(f[0].trim());
				int x = Integer.parseInt(f[1].trim());
				int z = Integer.parseInt(f[2].trim());
				int level = Integer.parseInt(f[3].trim());
				if (id < 0 || level < 0 || level > 3 || x < 0 || z < 0) {
					continue;
				}
				int colour = f.length > 4 ? MarkerShapes.typedColour(f[4]) : -1;
				if (find(out, id, x, z, level) == null) {
					out.add(new Marker(id, x, z, level, colour));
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
			out.append(m.id).append(',').append(m.x).append(',').append(m.z).append(',').append(m.level)
				.append(',').append(m.colour < 0 ? "-" : jagex2.client.plugin.PluginConfig.toHex(m.colour));
		}
		return out.toString();
	}
}
