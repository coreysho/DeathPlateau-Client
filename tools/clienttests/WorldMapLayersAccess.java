// The World map plugin's layers, for WorldMapLayersPreview, which lives in another package and so
// cannot see them. Each answer is the plugin's own - its table, its parse, its colours - so the
// preview draws exactly what the plugin hands the map.
package jagex2.client.plugin.builtin;

import java.util.List;

import jagex2.client.plugin.WorldMapPoint;

public final class WorldMapLayersAccess {

	private WorldMapLayersAccess() {
	}

	public static int count() {
		return WorldMapPlugin.LAYERS.length;
	}

	public static String title(int i) {
		return WorldMapPlugin.LAYERS[i].title;
	}

	public static int colour(int i) {
		return WorldMapPlugin.LAYERS[i].colour;
	}

	/** Layer i's points, shortcuts judged against this Agility level. */
	public static List<WorldMapPoint> points(int i, int agility) {
		return WorldMapPlugin.points(WorldMapPlugin.LAYERS[i], agility);
	}
}
