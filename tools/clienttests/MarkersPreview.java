// Renders Ground markers, Object markers and Player indicators into PNGs, with the minimap.
//
// WHAT IS REAL IN THESE PICTURES. Every mark is drawn by the shipped plugin's own overlay, started
// by a real PluginManager and rendered through the real OverlayGraphics over a flat scene, with the
// camera 45 degrees down so tiles project as they would in game. The object outline is
// PluginContext.getLocHull projecting a real model in a real scene square. The fonts are the game's
// own, read from the packed cache (DP_ENGINE) when it is there. Not real: the ground is a flat
// colour with a faint grid, the "tree" is its own outline filled brown, and the people are
// stand-in posts - a headless run has no models to draw.
//
// Driven by tools/clienttests/run_markerspreview.py.
package jagex2.client.plugin.builtin;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;

import javax.imageio.ImageIO;

import jagex2.client.Client;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.SceneLoc;
import jagex2.config.LocType;
import jagex2.dash3d.ClientPlayer;
import jagex2.dash3d.Model;
import jagex2.dash3d.Sprite;
import jagex2.dash3d.Square;
import jagex2.dash3d.World3D;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix3D;
import jagex2.graphics.Pix8;
import jagex2.graphics.PixFont;
import jagex2.io.Jagfile;

public class MarkersPreview {

	static final int W = 512;
	static final int H = 334;
	static final int MID_X = 50;
	static final int MID_Z = 50;
	static final int MAP_W = 172;
	static final int MAP_H = 156;

	static final int GRASS = 0x4E5F35;
	static final int GRID = 0x45552F;
	static final int BARK = 0x5C3A1E;
	static final int MAP_GROUND = 0x3E6B2A;

	static Client client;
	static PluginManager manager;
	static PluginContext ctx;

	public static void main(String[] args) throws Exception {
		File dir = new File(args[0]);
		File pack = new File(args.length > 1 ? args[1] : "", "data/pack/client/title");
		client = new Client();
		client.ingame = true;
		client.levelHeightmap = new int[4][105][105];
		client.levelTileFlags = new byte[4][104][104];
		client.currentLevel = 0;
		client.sceneBaseTileX = 3200 - MID_X;
		client.sceneBaseTileZ = 3200 - MID_Z;
		client.scene = new World3D(client.levelHeightmap, 104, 4, 104);
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		Client.localPlayer.field1680 = true;
		Client.localPlayer.field1148 = 1;
		Client.localPlayer.field1157 = MID_X * 128 + 64;
		Client.localPlayer.field1158 = MID_Z * 128 + 64;
		double bearing = 300 * 2.0 * Math.PI / 2048.0;
		client.cameraPitch = 256;
		client.cameraYaw = 300;
		client.cameraX = MID_X * 128 + 64 + (int) (900 * Math.sin(bearing));
		client.cameraZ = MID_Z * 128 + 64 - (int) (900 * Math.cos(bearing));
		client.cameraY = -900;
		Pix3D.zoom = 420;
		Pix3D.centerX = W / 2;
		Pix3D.centerY = H / 2;
		PixFont[] fonts = fonts(pack);
		manager = new PluginManager(client, fonts[0], fonts[1], fonts[2]);
		client.plugins = manager;
		manager.reload();
		java.lang.reflect.Field f = PluginManager.class.getDeclaredField("ctx");
		f.setAccessible(true);
		ctx = (PluginContext) f.get(manager);
		minimapSetUp();

		ground(new File(dir, "markers-ground.png"));
		objects(new File(dir, "markers-objects.png"));
		players(new File(dir, "markers-players.png"));
		minimap(new File(dir, "markers-minimap.png"));
		System.exit(0);
	}

	/** Four marked tiles round you: a label, three colours, a fill, and one left plain. */
	static void ground(File out) throws Exception {
		only("ground-markers");
		setting("ground-markers", "markers", "3200,3200,0,FFFF00,Safe spot;3202,3200,0,FF0000;3201,3202,0,00FFFF,Cannon;"
			+ "3198,3199,0,FF8000;3197,3202,0,-");
		setting("ground-markers", "colour", "FF00FF");
		int[] pixels = scene();
		manager.renderOverlays(W, H, Overlay.LAYER_SCENE);
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);
		write(pixels, W, H, 1, out);
	}

	/** A marked tree, outlined; an unmarked one beside it; and a two-tile table marked by its tiles. */
	static void objects(File out) throws Exception {
		only("object-markers");
		primeLocTypes();
		putScenery(1276, MID_X + 1, MID_Z, 1, box(50, 260));
		putScenery(1276, MID_X - 2, MID_Z + 1, 1, box(50, 260));
		putScenery(595, MID_X - 1, MID_Z - 2, 2, null);
		setting("object-markers", "objects", "1276,3201,3200,0,FFFF00;595,3199,3198,0,00FFFF");
		setting("object-markers", "fillOpacity", "40");
		manager.onGameTick();
		int[] pixels = scene();
		// The two trees, drawn as their own outlines filled brown, so the marker has something to hug.
		for (SceneLoc loc : ctx.findLocs(new int[] { 1276 })) {
			int[] hull = ctx.getLocHull(loc);
			if (hull != null) {
				MarkerShapes.fill(graphics(), hull, BARK, 255);
			}
		}
		manager.renderOverlays(W, H, Overlay.LAYER_SCENE);
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);
		write(pixels, W, H, 1, out);
	}

	/** You, two friends (one in the clan), a clan-mate and two strangers, everyone marked. */
	static void players(File out) throws Exception {
		only("player-indicators");
		setting("player-indicators", "self", "true");
		setting("player-indicators", "others", "true");
		setting("player-indicators", "tiles", "true");
		setting("player-indicators", "level", "true");
		player("Alice", MID_X - 3, MID_Z + 1);
		player("Bob", MID_X + 3, MID_Z);
		player("Carol", MID_X + 1, MID_Z + 3);
		player("Dave", MID_X - 1, MID_Z - 3);
		player("Erin", MID_X + 2, MID_Z - 2);
		client.friendlistStatus = 2;
		client.friendName[0] = "Alice";
		client.friendName[1] = "Carol";
		client.friendCount = 2;
		java.lang.reflect.Field list = Client.class.getDeclaredField("clanMemberName37");
		list.setAccessible(true);
		long[] clan = (long[]) list.get(client);
		clan[0] = jagex2.jstring.JString.toBase37("Bob");
		clan[1] = jagex2.jstring.JString.toBase37("Carol");
		java.lang.reflect.Field count = Client.class.getDeclaredField("clanCount");
		count.setAccessible(true);
		count.setInt(client, 2);
		int[] pixels = scene();
		// Stand-in people: a grey post from the ground to head height on each one's tile.
		for (int i = -1; i < client.playerCount; i++) {
			ClientPlayer p = i < 0 ? Client.localPlayer : client.players[client.playerIds[i]];
			post(p.field1157, p.field1158);
		}
		manager.renderOverlays(W, H, Overlay.LAYER_SCENE);
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);
		write(pixels, W, H, 1, out);
	}

	/** The minimap with Player indicators' dots and Ground markers' tiles, three times the size. */
	static void minimap(File out) throws Exception {
		for (PluginManager.Entry e : manager.getPlugins()) {
			manager.setEnabled(e, e.key.equals("player-indicators") || e.key.equals("ground-markers"));
		}
		setting("player-indicators", "minimap", "true");
		setting("ground-markers", "minimap", "true");
		int[] map = new int[MAP_W * MAP_H];
		for (int i = 0; i < map.length; i++) {
			map[i] = client.imageMapback.pixels[i] == 0 ? MAP_GROUND : 0x2B2620;
		}
		Pix2D.bind(MAP_W, MAP_H, map);
		// The game's own white dots for the other players, as drawOnMinimap would put them, under the plugins'.
		for (int i = 0; i < client.playerCount; i++) {
			ClientPlayer p = client.players[client.playerIds[i]];
			int[] at = ctx.projectMinimap(p.field1157, p.field1158);
			if (at != null) {
				Pix2D.fillRect(4, at[1] - 2, 0xFFFFFF, 4, at[0] - 2);
			}
		}
		manager.renderOverlays(MAP_W, MAP_H, Overlay.LAYER_MINIMAP);
		// Your own dot, which the game draws last.
		Pix2D.fillRect(3, 78, 0xFFFFFF, 3, 97);
		write(map, MAP_W, MAP_H, 3, out);
	}

	// ---------------------------------------------------------------- plumbing

	/** A cleared viewport: grass, with each tile's edge drawn faintly so the tiles read. */
	static int[] scene() {
		int[] pixels = new int[W * H];
		Arrays.fill(pixels, GRASS);
		Pix2D.bind(W, H, pixels);
		OverlayGraphics g = graphics();
		for (int x = MID_X - 8; x <= MID_X + 8; x++) {
			for (int z = MID_Z - 8; z <= MID_Z + 8; z++) {
				TileIndicatorsPlugin.outlineTile(ctx, g, x, z, GRID, 1);
			}
		}
		return pixels;
	}

	static void post(int sceneX, int sceneZ) {
		if (!ctx.project(sceneX, sceneZ, 0)) {
			return;
		}
		int x = ctx.getProjectedX();
		int foot = ctx.getProjectedY();
		ctx.project(sceneX, sceneZ, 190);
		int head = ctx.getProjectedY();
		Pix2D.fillRect(foot - head, head, 0x9A9A9A, 9, x - 4);
		Pix2D.fillRect(7, head - 6, 0xC8A27A, 7, x - 3);
	}

	static void player(String name, int tileX, int tileZ) {
		ClientPlayer p = new ClientPlayer();
		p.name = name;
		p.field1680 = true;
		p.field1148 = 1;
		p.field1675 = 40 + name.length() * 7;
		p.field1157 = tileX * 128 + 64;
		p.field1158 = tileZ * 128 + 64;
		int slot = client.playerCount + 1;
		client.players[slot] = p;
		client.playerIds[client.playerCount] = slot;
		client.playerCount++;
	}

	/**
	 * The two loc types the scene holds, put straight into LocType's twenty-slot cache so findLocs can
	 * size them with no cache file. AFTER turning plugins on and off: Barrows doors forgets every
	 * decoded type when it starts or stops, which would empty a cache primed any earlier.
	 */
	static void primeLocTypes() {
		LocType.field1612 = new int[20000];
		LocType.field1636 = new LocType[20];
		for (int i = 0; i < 20; i++) {
			LocType.field1636[i] = new LocType();
			LocType.field1636[i].field1627 = -1;
		}
		LocType.field1636[0].field1627 = 1276;
		LocType.field1636[0].field1655 = 1;
		LocType.field1636[0].field1629 = 1;
		LocType.field1636[1].field1627 = 595;
		LocType.field1636[1].field1655 = 2;
		LocType.field1636[1].field1629 = 1;
	}

	static Model box(int half, int tall) {
		Model m = new Model(0);
		m.field1195 = 8;
		m.field1196 = new int[8];
		m.field1197 = new int[8];
		m.field1198 = new int[8];
		for (int i = 0; i < 8; i++) {
			m.field1196[i] = (i & 1) == 0 ? -half : half;
			m.field1198[i] = (i & 2) == 0 ? -half : half;
			m.field1197[i] = (i & 4) == 0 ? 0 : -tall;
		}
		return m;
	}

	static void putScenery(int id, int tileX, int tileZ, int width, Model model) {
		Square square = client.scene.field1018[0][tileX][tileZ];
		if (square == null) {
			square = new Square(0, tileX, tileZ);
			client.scene.field1018[0][tileX][tileZ] = square;
		}
		Sprite sprite = new Sprite();
		sprite.field88 = id << 14 | tileZ << 7 | tileX | 2 << 29;
		sprite.field82 = tileX;
		sprite.field84 = tileZ;
		sprite.field83 = tileX + width - 1;
		sprite.field85 = tileZ;
		sprite.field78 = tileX * 128 + width * 64;
		sprite.field79 = tileZ * 128 + 64;
		sprite.field80 = model;
		square.field1391[square.field1390++] = sprite;
	}

	static void minimapSetUp() throws Exception {
		java.lang.reflect.Field f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
		f.setAccessible(true);
		Object unsafe = f.get(null);
		Pix8 back = (Pix8) unsafe.getClass().getMethod("allocateInstance", Class.class).invoke(unsafe, Pix8.class);
		back.wi = MAP_W;
		back.hi = MAP_H;
		back.pixels = new byte[MAP_W * MAP_H];
		for (int y = 0; y < MAP_H; y++) {
			for (int x = 0; x < MAP_W; x++) {
				int dx = x - 98;
				int dy = y - 79;
				back.pixels[y * MAP_W + x] = (byte) (dx * dx + dy * dy <= 72 * 72 ? 0 : 1);
			}
		}
		client.imageMapback = back;
		client.orbitCameraYaw = 300;
	}

	static OverlayGraphics graphics() {
		try {
			java.lang.reflect.Field field = PluginManager.class.getDeclaredField("graphics");
			field.setAccessible(true);
			OverlayGraphics g = (OverlayGraphics) field.get(manager);
			java.lang.reflect.Method reset = OverlayGraphics.class.getDeclaredMethod("reset", int.class, int.class,
				jagex2.client.plugin.InteractiveRegions.class, jagex2.client.plugin.Plugin.class, int.class, int.class);
			reset.setAccessible(true);
			reset.invoke(g, Integer.valueOf(W), Integer.valueOf(H), null, null, Integer.valueOf(0), Integer.valueOf(0));
			return g;
		} catch (Throwable error) {
			throw new IllegalStateException("cannot reach the overlay graphics: " + error);
		}
	}

	static void only(String key) {
		for (PluginManager.Entry e : manager.getPlugins()) {
			manager.setEnabled(e, e.key.equals(key));
		}
	}

	static void setting(String plugin, String key, String value) {
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals(plugin)) {
				for (PluginConfig.Item item : e.getConfig().getItems()) {
					if (item.key.equals(key)) {
						e.getConfig().set(item, value);
						return;
					}
				}
			}
		}
		throw new IllegalStateException("no setting " + plugin + "." + key);
	}

	/** The game's fonts from the packed title archive, or AWT's if there is no cache beside this. */
	static PixFont[] fonts(File title) {
		if (title.isFile()) {
			try {
				Jagfile jag = new Jagfile(Files.readAllBytes(title.toPath()));
				System.out.println("fonts: the game's own, from " + title);
				return new PixFont[] { new PixFont(false, jag, "p11_full"), new PixFont(false, jag, "p12_full"),
					new PixFont(false, jag, "b12_full") };
			} catch (Exception unreadable) {
				System.out.println("fonts: " + title + " unreadable (" + unreadable + "), using AWT's");
			}
		} else {
			System.out.println("fonts: no packed cache at " + title + ", using AWT's");
		}
		return new PixFont[] { new HunterPreview.AwtFont(java.awt.Font.PLAIN, 11), new HunterPreview.AwtFont(java.awt.Font.PLAIN, 12),
			new HunterPreview.AwtFont(java.awt.Font.BOLD, 12) };
	}

	static void write(int[] pixels, int width, int height, int scale, File out) throws Exception {
		BufferedImage image = new BufferedImage(width * scale, height * scale, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < height * scale; y++) {
			for (int x = 0; x < width * scale; x++) {
				image.setRGB(x, y, pixels[(y / scale) * width + x / scale]);
			}
		}
		ImageIO.write(image, "png", out);
		System.out.println("wrote " + out);
	}
}
