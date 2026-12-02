/*
 * Paints the world map window with the World map plugin's layers on it, so somebody can look.
 *
 * WorldMapLayersTest checks the layers as arithmetic - the rows read, the points land on the tiles
 * the content says, the tooltip says what the row says. Whether a disc is findable on grass, whether
 * the key in the corner covers anything, whether a tooltip reads: those are looked at.
 *
 * THE REAL WINDOW over a packed cache, set up the way MapWindowPreview sets it up, with the layers
 * put on through the same MapLayers the plugin's PluginContext calls feed, from the plugin's own
 * table and its own parse. A tooltip is painted onto the picture by hand where the mouse would be,
 * because Swing only ever shows one on a screen.
 *
 * Driven by tools/clienttests/run_worldmaplayerspreview.py, which needs a display.
 */
package jagex2.client;

import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JToolTip;

import jagex2.client.plugin.WorldMapPoint;
import jagex2.client.worldmap.MapIcons;
import jagex2.client.worldmap.MapLayers;
import jagex2.client.worldmap.MapWindow;
import jagex2.client.worldmap.WorldMap;

public class WorldMapLayersPreview {

	public static void main(String[] args) throws Exception {
		File pack = new File(args[0]);
		File out = new File(args[1]);
		if (!out.isDirectory() && !out.mkdirs()) {
			throw new IllegalStateException("cannot make " + out);
		}
		WorldMapRender.loadConfig(pack);
		MapIcons.useSprites(WorldMapRender.mapfunctions(pack));
		WorldMapRender.loadModels(pack);
		WorldMapRender.loadIndex(pack);
		WorldMapRender.maps = new jagex2.io.FileStream(5, 600000,
			new java.io.RandomAccessFile(new File(pack, "main_file_cache.dat"), "r"),
			new java.io.RandomAccessFile(new File(pack, "main_file_cache.idx4"), "r"));
		final WorldMap map = new WorldMap(new WorldMap.Supply() {

			public int fileFor(int x, int z, int type) {
				return WorldMapRender.fileFor(x, z, type);
			}

			public void request(int file) {
				try {
					MapWindowPreview.held.arrived(file, WorldMapRender.fetch(file));
				} catch (Exception broken) {
					MapWindowPreview.held.arrived(file, null);
				}
			}

			public void prefetchAll() {
			}

			public int[] squares() {
				int[] all = new int[WorldMapRender.mapIndex.length];
				System.arraycopy(WorldMapRender.mapIndex, 0, all, 0, all.length);
				return all;
			}
		});
		MapWindowPreview.held = map;
		for (int i = 0; i < WorldMapRender.mapIndex.length; i++) {
			int sx = WorldMapRender.mapIndex[i] >> 8;
			int sz = WorldMapRender.mapIndex[i] & 0xFF;
			map.icons().add(sx, sz, WorldMapRender.fetch(WorldMapRender.fileFor(sx, sz, 1)));
		}

		// Every layer on, as the plugin ships, the shortcuts judged against a level-40 player so
		// both of their colours are in the picture.
		int total = 0;
		for (int i = 0; i < jagex2.client.plugin.builtin.WorldMapLayersAccess.count(); i++) {
			java.util.List<WorldMapPoint> points = jagex2.client.plugin.builtin.WorldMapLayersAccess.points(i, 40);
			java.util.List<MapLayers.Point> drawn = new java.util.ArrayList<MapLayers.Point>();
			for (WorldMapPoint p : points) {
				drawn.add(new MapLayers.Point(p.x, p.z, p.level, p.colour, p.lines));
			}
			MapLayers.set("preview:" + i, jagex2.client.plugin.builtin.WorldMapLayersAccess.title(i),
				jagex2.client.plugin.builtin.WorldMapLayersAccess.colour(i), drawn);
			total += drawn.size();
		}
		System.out.println("layer points: " + total);

		MapWindow window = new MapWindow(map);
		window.setPlayer(3222, 3218, 0);
		window.setVisible(true);

		shot(window, map, out, "layers-lumbridge", 3170, 3260, -1, -1);
		shot(window, map, out, "layers-seers", 2700, 3420, -1, -1);
		press(window, "+");
		// Zoomed in over the Falador underwall tunnel, with the mouse on it.
		shot(window, map, out, "layers-tooltip", 2950, 3320, 2948, 3310);
		System.out.println("wrote 3 pictures to " + out);
		System.exit(0);
	}

	/** A view, worked until its squares are in, with a tooltip painted where the mouse would be. */
	static void shot(MapWindow window, WorldMap map, File out, String name, int atX, int atZ,
			int hoverX, int hoverZ) throws Exception {
		window.setPlayer(-1, -1, 0);
		window.centreOn(atX, atZ);
		for (int pass = 0; pass < 4; pass++) {
			MapWindowPreview.paint(window);
			for (int frame = 0; frame < 400; frame++) {
				map.tick();
			}
		}
		BufferedImage img = MapWindowPreview.paint(window);
		if (hoverX >= 0) {
			Component view = window.getContentPane().getComponent(0);
			int zoom = zoomOf(window);
			int px = MapWindow.acrossOf(MapWindow.originAcross(view.getWidth(), atX, zoom), hoverX, zoom) + zoom / 2;
			int py = MapWindow.downOf(MapWindow.originDown(view.getHeight(), atZ, zoom), hoverZ, zoom) + zoom / 2;
			String text = window.layerTip(px, py, view.getWidth(), view.getHeight());
			System.out.println(name + " tooltip: " + text);
			if (text != null) {
				JToolTip tip = new JToolTip();
				tip.setTipText(text);
				tip.setSize(tip.getPreferredSize());
				MapWindowPreview.layOut(tip);
				Graphics2D g = img.createGraphics();
				g.translate(view.getX() + px + 10, view.getY() + py + 14);
				tip.paint(g);
				g.dispose();
			}
		}
		ImageIO.write(img, "png", new File(out, name + ".png"));
	}

	static int zoomOf(MapWindow window) throws Exception {
		java.lang.reflect.Field f = MapWindow.class.getDeclaredField("zoom");
		f.setAccessible(true);
		return f.getInt(window);
	}

	static void press(java.awt.Container in, String label) {
		for (int i = 0; i < in.getComponentCount(); i++) {
			Component c = in.getComponent(i);
			if (c instanceof JButton && label.equals(((JButton) c).getText())) {
				((JButton) c).doClick();
				return;
			}
			if (c instanceof java.awt.Container) {
				press((java.awt.Container) c, label);
			}
		}
	}
}
