/*
 * Points a plugin puts on the world map: a layer of its own, each point with a tooltip.
 *
 * THE MAP'S OWN ICONS ARE THE CACHE'S. A bank, an altar, a quest start is a loc carrying a
 * mapfunction, read out of the map files (MapIcons). What RuneLite's World Map plugin adds is the
 * other kind - a shortcut with the level it needs, a teleport with the spell that lands there, a
 * fairy ring with its code - which no loc says, and which only a plugin with a table of its own
 * can know. So the window draws two things: the cache's icons, and whatever layers are here.
 *
 * KEYED BY NAME, REPLACED WHOLE. A plugin hands over a layer's every point at once and takes it
 * away the same way, so there is never a half-updated layer for the window to draw, and two
 * plugins never collide as long as their names differ - which the one mark on the map
 * (PluginContext.markWorldMap) could not promise and said so.
 *
 * TWO THREADS. Layers are set from the game thread, where plugins run, and read from the event
 * dispatch thread, where the window paints. Every write builds a new list and swaps it in, so a
 * paint holds a snapshot that nothing changes under it, and no paint ever waits on a plugin.
 */
package jagex2.client.worldmap;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class MapLayers {

	private MapLayers() {
	}

	/** One point: a world tile, its colour, and the lines of its tooltip, the first saying what it is. */
	public static final class Point {

		public final int x;
		public final int z;
		public final int level;
		public final int colour;
		public final String[] lines;

		public Point(int x, int z, int level, int colour, String[] lines) {
			this.x = x;
			this.z = z;
			this.level = level;
			this.colour = colour & 0xFFFFFF;
			this.lines = lines == null ? new String[0] : lines.clone();
		}
	}

	/** One layer: what the key calls it, the colour it is drawn in, and its points. */
	public static final class Layer {

		public final String key;
		public final String title;
		public final int colour;
		public final List<Point> points;

		Layer(String key, String title, int colour, List<Point> points) {
			this.key = key;
			this.title = title == null ? key : title;
			this.colour = colour & 0xFFFFFF;
			this.points = Collections.unmodifiableList(new ArrayList<Point>(points));
		}
	}

	private static volatile List<Layer> layers = Collections.emptyList();

	/**
	 * Puts a layer on the map, replacing any of the same key. An empty or null list takes it off.
	 *
	 * In the order first set, which is the order the key in the corner lists them: a layer turned
	 * off and on again goes back where it was rather than to the bottom.
	 */
	public static synchronized void set(String key, String title, int colour, List<Point> points) {
		if (key == null) {
			return;
		}
		List<Layer> next = new ArrayList<Layer>(layers);
		int at = indexOf(next, key);
		if (points == null || points.isEmpty()) {
			if (at >= 0) {
				next.remove(at);
			}
		} else if (at >= 0) {
			next.set(at, new Layer(key, title, colour, points));
		} else {
			next.add(new Layer(key, title, colour, points));
		}
		layers = Collections.unmodifiableList(next);
	}

	/** Takes a layer off the map. Nothing happens for a key that is not there. */
	public static void remove(String key) {
		set(key, null, 0, null);
	}

	/** Every layer, as it is now. A snapshot: setting a layer afterwards does not change it. */
	public static List<Layer> all() {
		return layers;
	}

	private static int indexOf(List<Layer> list, String key) {
		for (int i = 0; i < list.size(); i++) {
			if (list.get(i).key.equals(key)) {
				return i;
			}
		}
		return -1;
	}

	/**
	 * The point under a window pixel on this level, or null: the nearest within reach pixels of its
	 * centre, which is what a tooltip asks. Pure arithmetic over the maps' own placement (MapGeometry), so the
	 * check can ask it without a window.
	 */
	public static Point near(List<Layer> from, int px, int py, int originX, int originZ, int zoom,
			int level, int reach) {
		Point best = null;
		long bestAway = (long) reach * reach;
		for (int l = 0; l < from.size(); l++) {
			List<Point> points = from.get(l).points;
			for (int i = 0; i < points.size(); i++) {
				Point p = points.get(i);
				if (p.level != level) {
					continue;
				}
				long dx = MapGeometry.acrossOf(originX, p.x, zoom) + zoom / 2 - px;
				long dz = MapGeometry.downOf(originZ, p.z, zoom) + zoom / 2 - py;
				long away = dx * dx + dz * dz;
				if (away <= bestAway) {
					bestAway = away;
					best = p;
				}
			}
		}
		return best;
	}

	/**
	 * A point's lines as a Swing tooltip: the first in bold, each after it on its own line.
	 *
	 * ESCAPED, because the lines are a plugin's and a tooltip is HTML: a quest called "<b>" would
	 * otherwise be markup, and a plugin from a jar should not get to style the client's window.
	 */
	public static String tooltip(Point p) {
		if (p == null || p.lines.length == 0) {
			return null;
		}
		StringBuilder out = new StringBuilder("<html><b>").append(escape(p.lines[0])).append("</b>");
		for (int i = 1; i < p.lines.length; i++) {
			out.append("<br>").append(escape(p.lines[i]));
		}
		return out.append("</html>").toString();
	}

	static String escape(String text) {
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '<') {
				out.append("&lt;");
			} else if (c == '>') {
				out.append("&gt;");
			} else if (c == '&') {
				out.append("&amp;");
			} else {
				out.append(c);
			}
		}
		return out.toString();
	}
}
