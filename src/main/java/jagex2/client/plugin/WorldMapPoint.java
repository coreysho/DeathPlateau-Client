package jagex2.client.plugin;

/**
 * One point a plugin puts on the world map (Map round): a world tile, a colour, and what its
 * tooltip says. Handed to {@link PluginContext#setWorldMapLayer} a layer at a time.
 *
 * WORLD TILES, unlike an {@link Actor}'s scene-local ones, because the map is the whole world
 * and a layer is usually a table of places rather than something in the scene.
 *
 * Public, like {@link Actor} and {@link GroundItemPile}, so a plugin from a jar can build one.
 */
public final class WorldMapPoint {

	public final int x;
	public final int z;
	public final int level;

	/** The point's own colour, 0xRRGGBB, or 0 to be drawn in its layer's. */
	public final int colour;

	/** The tooltip's lines, the first being what it is - "Log balance", then "Agility 20". */
	public final String[] lines;

	public WorldMapPoint(int x, int z, int level, int colour, String... lines) {
		this.x = x;
		this.z = z;
		this.level = level;
		this.colour = colour & 0xFFFFFF;
		this.lines = lines == null ? new String[0] : lines.clone();
	}
}
