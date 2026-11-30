/*
 * What RunecraftTest and BlastFurnaceTest share: a scene built by hand on ItemSlotTesting's real
 * Client, so findLocs, resolveLoc, getVarbit and the projection the plugins draw through are the
 * shipped code, the way AgilityTest builds one.
 *
 * NO CACHE. LocType and VarbitType answer from entries put straight into their tables: LocType's
 * twenty-slot cache is walked by id before anything is decoded, and VarbitType.field1760 is the
 * table getVarbit reads. A loc is put on a square the way the map decode leaves it, a bitfield in
 * one of the square's four slots.
 */
package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.SceneLoc;
import jagex2.config.LocType;
import jagex2.config.VarbitType;
import jagex2.dash3d.Decor;
import jagex2.dash3d.GroundDecor;
import jagex2.dash3d.Sprite;
import jagex2.dash3d.Square;
import jagex2.dash3d.Wall;
import jagex2.dash3d.World3D;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix3D;

final class SceneTesting {

	private SceneTesting() {
	}

	static final int W = 512;
	static final int H = 334;
	static final int MID_X = 50;
	static final int MID_Z = 50;

	static int[] pixels;

	/** A flat scene round the player at MID_X, MID_Z, with a camera above and behind. */
	static void build() {
		Client client = ItemSlotTesting.client;
		client.levelHeightmap = new int[4][105][105];
		client.levelTileFlags = new byte[4][104][104];
		client.currentLevel = 0;
		client.sceneBaseTileX = 0;
		client.sceneBaseTileZ = 0;
		client.scene = new World3D(client.levelHeightmap, 104, 4, 104);
		Client.localPlayer.field1157 = MID_X * 128;
		Client.localPlayer.field1158 = MID_Z * 128;
		int yaw = 300;
		int away = 900;
		double bearing = yaw * 2.0 * Math.PI / 2048.0;
		client.cameraPitch = 320;
		client.cameraYaw = yaw;
		client.cameraX = MID_X * 128 + 64 + (int) (away * Math.sin(bearing));
		client.cameraZ = MID_Z * 128 + 64 - (int) (away * Math.cos(bearing));
		client.cameraY = -660;
		Pix3D.zoom = 420;
		Pix3D.centerX = W / 2;
		Pix3D.centerY = H / 2;
		pixels = new int[W * H];
		LocType.field1612 = new int[20000];
		LocType.field1636 = new LocType[20];
		for (int i = 0; i < 20; i++) {
			LocType.field1636[i] = new LocType();
			LocType.field1636[i].field1627 = -1;
		}
		nextSlot = 0;
		VarbitType.field1760 = new VarbitType[4000];
	}

	private static int nextSlot;

	/** One loc type the scene can answer for: its id and size, and for a multiloc its varbit and forms. */
	static LocType locType(int id, int width, int length, int varbit, int[] children) {
		LocType type = LocType.field1636[nextSlot++];
		type.field1627 = id;
		type.field1655 = width;
		type.field1629 = length;
		type.field1632 = varbit;
		type.field1635 = -1;
		type.field1659 = children;
		return type;
	}

	/** A varbit getVarbit can read: its varp and the bits it covers, lsb to msb inclusive. */
	static void varbit(int id, int varp, int lsb, int msb) {
		VarbitType bit = new VarbitType();
		bit.field1762 = varp;
		bit.field1763 = lsb;
		bit.field1764 = msb;
		VarbitType.field1760[id] = bit;
	}

	/** Puts a loc on a square, in one of the four slots (SceneLoc.LAYER_*). */
	static void putLoc(int layer, int tileX, int tileZ, int id, int rotation) {
		Client client = ItemSlotTesting.client;
		Square square = client.scene.field1018[0][tileX][tileZ];
		if (square == null) {
			square = new Square(0, tileX, tileZ);
			client.scene.field1018[0][tileX][tileZ] = square;
		}
		int packed = id << 14;
		if (layer == SceneLoc.LAYER_WALL) {
			Wall wall = new Wall();
			wall.field1539 = packed;
			wall.field1540 = (byte) (rotation << 6);
			square.field1386 = wall;
		} else if (layer == SceneLoc.LAYER_WALL_DECOR) {
			Decor decor = new Decor();
			decor.field1412 = packed;
			decor.field1413 = (byte) (rotation << 6);
			square.field1387 = decor;
		} else if (layer == SceneLoc.LAYER_SCENERY) {
			Sprite sprite = new Sprite();
			sprite.field88 = packed | 2 << 29;
			sprite.field82 = tileX;
			sprite.field84 = tileZ;
			sprite.field89 = (byte) (rotation << 6);
			square.field1391[square.field1390] = sprite;
			square.field1390++;
		} else {
			GroundDecor decor = new GroundDecor();
			decor.field1314 = packed;
			decor.field1315 = (byte) (rotation << 6);
			square.field1388 = decor;
		}
	}

	/** One scene-layer frame and one screen-layer frame, through the manager, onto a black view. */
	static int[] frame() {
		java.util.Arrays.fill(pixels, 0);
		Pix2D.bind(W, H, pixels);
		ItemSlotTesting.manager.renderOverlays(W, H, Overlay.LAYER_SCENE);
		ItemSlotTesting.manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);
		return pixels;
	}

	static int count(int colour) {
		int n = 0;
		for (int i = 0; i < pixels.length; i++) {
			if ((pixels[i] & 0xFFFFFF) == colour) {
				n++;
			}
		}
		return n;
	}

	/** Pixels in a colour near a tile's projected centre, within a box of this half-size. */
	static int countNear(int tileX, int tileZ, int half, int colour) {
		jagex2.client.plugin.PluginContext ctx = context();
		if (!ctx.projectTile(tileX, tileZ, 0)) {
			return 0;
		}
		int cx = ctx.getProjectedX();
		int cy = ctx.getProjectedY();
		int n = 0;
		for (int y = Math.max(0, cy - half); y < Math.min(H, cy + half); y++) {
			for (int x = Math.max(0, cx - half); x < Math.min(W, cx + half); x++) {
				if ((pixels[y * W + x] & 0xFFFFFF) == colour) {
					n++;
				}
			}
		}
		return n;
	}

	static jagex2.client.plugin.PluginContext context() {
		try {
			java.lang.reflect.Field f = jagex2.client.plugin.PluginManager.class.getDeclaredField("ctx");
			f.setAccessible(true);
			return (jagex2.client.plugin.PluginContext) f.get(ItemSlotTesting.manager);
		} catch (Throwable error) {
			throw new IllegalStateException("cannot reach the context: " + error);
		}
	}

	/** The lines in a content file that match, for citing. */
	static List<String> grep(String text, String needle) {
		List<String> out = new ArrayList<String>();
		for (String line : text.split("\n")) {
			if (line.contains(needle)) {
				out.add(line);
			}
		}
		return out;
	}
}
