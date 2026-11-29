// Renders the XP Tracker's on-screen boxes - RuneLite's "Add to canvas" - into a PNG.
//
// WHAT IS REAL IN THIS PICTURE. The plugin, the manager, the overlay and every pixel it draws are
// the shipped code, drawn through the real OverlayGraphics in the game's own fonts and with the
// stats tab's own skill icons, both read out of the engine's packed cache beside this checkout.
// The session behind it is fed as the client feeds one - a login's stat packets, then ten minutes
// of gains on a clock the preview owns - and the boxes are put on the canvas from their own
// right-click menus.
//
// Driven by tools/clienttests/run_xptrackerpreview.py.
package jagex2.client.plugin.builtin;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;

import javax.imageio.ImageIO;

import jagex2.client.Client;
import jagex2.client.plugin.ConfigList;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginManager;
import jagex2.graphics.Pix2D;
import jagex2.graphics.PixFont;
import jagex2.io.Jagfile;

public class XpTrackerPreview {

	static final int W = 512;
	static final int H = 334;

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		File pack = new File(args.length > 1 ? args[1] : "../Engine-TS", "data/pack/client");
		File title = new File(pack, "title");
		if (!title.isFile()) {
			System.out.println("SKIP  no packed cache at " + pack + ", so no game fonts to draw with");
			System.exit(2);
		}
		Jagfile fonts = new Jagfile(Files.readAllBytes(title.toPath()));
		PixFont small = new PixFont(false, fonts, "p11_full");
		PixFont normal = new PixFont(false, fonts, "p12_full");
		PixFont bold = new PixFont(false, fonts, "b12_full");
		File media = new File(pack, "media");
		if (media.isFile()) {
			jagex2.config.Component.imageCache = new jagex2.datastruct.LruCache(50000);
			jagex2.config.Component.media = new Jagfile(Files.readAllBytes(media.toPath()));
		}

		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new jagex2.dash3d.ClientPlayer();
		Client.localPlayer.name = "Preview";
		PluginManager manager = new PluginManager(client, small, normal, bold);
		manager.reload();
		PluginManager.Entry entry = null;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
			if (e.key.equals("xp-tracker")) {
				entry = e;
			}
		}
		if (entry == null) {
			throw new IllegalStateException("the XP Tracker is not loaded, so it drew nothing");
		}
		java.lang.reflect.Field f = PluginManager.Entry.class.getDeclaredField("plugin");
		f.setAccessible(true);
		XpTrackerPlugin plugin = (XpTrackerPlugin) f.get(entry);
		final long[] now = { 1_700_000_000_000L };
		plugin.clock = new XpTracker.Clock() {

			public long now() {
				return now[0];
			}
		};

		int[] xp = new int[23];
		for (int i = 0; i < xp.length; i++) {
			xp[i] = 20_000;
		}
		xp[8] = 350_000;
		xp[14] = 180_300;
		xp[10] = 101_333;
		// In the client before the plugin starts, which reads every skill then.
		for (int i = 0; i < xp.length; i++) {
			client.skillExperience[i] = xp[i];
		}
		manager.setEnabled(entry, true);
		manager.onClientTick(0);
		int[] skill = { 8, 14, 10 };
		int[] every = { 6, 9, 20 };
		int[] amount = { 68, 35, 50 };
		for (int second = 1; second <= 600; second++) {
			now[0] += 1000L;
			for (int s = 0; s < skill.length; s++) {
				if (second % every[s] == 0) {
					xp[skill[s]] += amount[s];
					client.skillExperience[skill[s]] = xp[skill[s]];
					manager.onStatChanged(skill[s], 50, xp[skill[s]], amount[s]);
				}
			}
			manager.onClientTick(0);
		}

		// Onto the canvas from each box's own menu, the way a player puts one there.
		for (String name : new String[] { "Woodcutting", "Mining", "Fishing" }) {
			for (PluginManager.PanelSnapshot p : manager.snapshotPanels()) {
				if (!p.entry.key.equals("xp-tracker")) {
					continue;
				}
				for (ConfigList.Row row : p.rows) {
					if (row.label.equals(name)) {
						p.menu(row, java.util.Arrays.asList(row.menu).indexOf("Add to canvas"));
						if (name.equals("Fishing")) {
							p.menu(row, java.util.Arrays.asList(row.menu).indexOf("Pause"));
						}
					}
				}
			}
		}
		manager.onClientTick(0);
		if (plugin.canvas.size() != 3) {
			throw new IllegalStateException("only " + plugin.canvas.size() + " skills reached the canvas");
		}

		int[] pixels = new int[W * H];
		// A muddy green, near enough to the ground the boxes will sit over.
		java.util.Arrays.fill(pixels, 0x3E4A26);
		Pix2D.bind(W, H, pixels);
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);

		BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, W, H, pixels, 0, W);
		ImageIO.write(image, "png", out);
		// And the corner the boxes are in at three times the size, which is what gets looked at.
		BufferedImage zoom = new BufferedImage(170 * 3, 160 * 3, BufferedImage.TYPE_INT_RGB);
		java.awt.Graphics2D g = zoom.createGraphics();
		g.drawImage(image.getSubimage(0, 0, 170, 160), 0, 0, 170 * 3, 160 * 3, null);
		g.dispose();
		String path = out.getPath();
		File zoomed = new File(path.substring(0, path.length() - 4) + "-zoom.png");
		ImageIO.write(zoom, "png", zoomed);
		System.out.println("wrote " + out + " and " + zoomed + " (icons " + (media.isFile() ? "from the cache" : "missing") + ")");
		System.exit(0);
	}
}
