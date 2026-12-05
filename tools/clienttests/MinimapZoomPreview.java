// Renders the minimap at RuneLite's three marks - zoomed all the way out (2 pixels a tile), the
// game's own 4, and all the way in (8) - into PNGs, through the client's own drawMinimap.
//
// WHAT IS REAL IN THESE PICTURES. The frame (mapback), the compass, the dots, the flag, the hint
// arrow's marker and edge arrow, the map function icon and the font are the game's own, read from
// the packed cache (DP_ENGINE); the status orbs are the client's bundled sprites; and every pixel
// is laid by Client.drawMinimap - the map through drawRotatedMaskedClipped, everything on it through
// drawOnMinimap and drawMinimapArrow - at the zoom the wheel would have set. NOT REAL: the ground. A
// headless run has no map squares, so the scene's picture is a stand-in drawn the way createMinimap
// lays one out (four texels a tile, a 48-texel black margin): fields, a road, a river, two walled
// buildings and a fence, so the scale is easy to read.
//
// The pictures, each three times the size:
//   minimapzoom.png        the three zooms side by side, camera turned a little off north
//   minimapzoom-edge.png   2 pixels a tile beside the edge of the loaded scene: black past it
// Driven by tools/clienttests/run_minimapzoompreview.py.
package jagex2.client;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;

import javax.imageio.ImageIO;

import jagex2.config.NpcType;
import jagex2.dash3d.ClientNpc;
import jagex2.dash3d.ClientPlayer;
import jagex2.datastruct.LinkList;
import jagex2.graphics.Pix32;
import jagex2.graphics.Pix8;
import jagex2.graphics.PixFont;
import jagex2.graphics.PixMap;
import jagex2.io.Jagfile;
import jagex2.jstring.JString;

public class MinimapZoomPreview {

	static final int W = 172;
	static final int H = 156;
	static final int SCALE = 3;

	static Client client;

	public static void main(String[] args) throws Exception {
		File dir = new File(args[0]);
		File engine = new File(args[1]);
		Jagfile media = new Jagfile(Files.readAllBytes(new File(engine, "data/pack/client/media").toPath()));
		byte[] index = media.read("index.dat", null);
		Jagfile title = new Jagfile(Files.readAllBytes(new File(engine, "data/pack/client/title").toPath()));

		client = new Client();
		client.ingame = true;
		client.imageMapback = new Pix8(media.read("mapback.dat", null), index, 0);
		client.measureMinimapMask();
		client.imageCompass = new Pix32(media.read("compass.dat", null), index, 0);
		for (int y = 0; y < 33; y++) {
			int left = 999;
			int right = 0;
			for (int x = 0; x < 34; x++) {
				if (client.imageMapback.pixels[client.imageMapback.wi * y + x] == 0) {
					if (left == 999) {
						left = x;
					}
				} else if (left != 999) {
					right = x;
					break;
				}
			}
			client.compassMaskLineOffsets[y] = left;
			client.compassMaskLineLengths[y] = right - left;
		}
		byte[] dots = media.read("mapdots.dat", null);
		client.imageMapdot0 = new Pix32(dots, index, 0);
		client.imageMapdot1 = new Pix32(dots, index, 1);
		client.imageMapdot2 = new Pix32(dots, index, 2);
		client.imageMapdot3 = new Pix32(dots, index, 3);
		client.imageMapdot4 = new Pix32(dots, index, 4);
		byte[] marker = media.read("mapmarker.dat", null);
		client.imageMapmarker0 = new Pix32(marker, index, 0);
		client.imageMapmarker1 = new Pix32(marker, index, 1);
		client.imageMapedge = new Pix32(media.read("mapedge.dat", null), index, 0);
		Pix32 bank = new Pix32(media.read("mapfunction.dat", null), index, 5);
		client.fontPlain11 = new PixFont(false, title, "p11_full");
		client.areaMapback = new PixMap(H, client, W);
		client.areaViewport = new PixMap(334, client, 512);
		client.levelHeightmap = new int[4][105][105];
		client.levelTileFlags = new byte[4][104][104];
		client.sceneBaseTileX = 3200 - 52;
		client.sceneBaseTileZ = 3200 - 52;
		client.imageMinimap = new Pix32(512, 512);
		ground(client.imageMinimap.pixels);
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		Client.localPlayer.field1680 = true;
		at(Client.localPlayer, 52, 52);
		client.skillLevel[3] = 72;
		client.skillBaseLevel[3] = 99;
		client.skillLevel[5] = 43;
		client.skillBaseLevel[5] = 70;
		client.runenergy = 81;
		client.varps[StatusOrbs.VARP_SA_ENERGY] = 1000;
		if (!QolSettings.on(QolSettings.STATUS_ORBS)) {
			QolSettings.toggle(QolSettings.STATUS_ORBS);
		}
		if (!QolSettings.on(QolSettings.MINIMAP_ZOOM)) {
			QolSettings.toggle(QolSettings.MINIMAP_ZOOM);
		}

		// What is on the map: two items, an npc, two players (one a friend), the flag, a bank icon,
		// and a hint arrow on a tile 11 east and 7 south - on the map up to 4 pixels a tile, an
		// arrow at the edge zoomed in.
		client.objStacks[0][49][55] = new LinkList();
		client.objStacks[0][57][50] = new LinkList();
		ClientNpc npc = new ClientNpc();
		npc.field1370 = new NpcType();
		at(npc, 55, 54);
		client.npcs[5] = npc;
		client.npcIds[0] = 5;
		client.npcCount = 1;
		ClientPlayer bob = new ClientPlayer();
		bob.name = "Bob";
		bob.field1680 = true;
		at(bob, 48, 49);
		ClientPlayer fred = new ClientPlayer();
		fred.name = "Fred";
		fred.field1680 = true;
		at(fred, 53, 58);
		client.players[3] = bob;
		client.players[4] = fred;
		client.playerIds[0] = 3;
		client.playerIds[1] = 4;
		client.playerCount = 2;
		client.friendName37[0] = JString.toBase37("Fred");
		client.friendWorld[0] = 1;
		client.friendCount = 1;
		client.flagSceneTileX = 56;
		client.flagSceneTileZ = 49;
		client.activeMapFunctionX[0] = 45;
		client.activeMapFunctionZ[0] = 57;
		client.activeMapFunctions[0] = bank;
		client.activeMapFunctionCount = 1;
		client.hintType = 2;
		client.hintTileX = client.sceneBaseTileX + 63;
		client.hintTileZ = client.sceneBaseTileZ + 45;
		Client.loopCycle = 0;
		client.orbitCameraYaw = 150;

		double[] zooms = { MinimapZoom.MIN, MinimapZoom.DEFAULT, MinimapZoom.MAX };
		int gap = 6;
		int sw = W * zooms.length + gap * (zooms.length - 1);
		int[] strip = new int[sw * H];
		java.util.Arrays.fill(strip, 0x202020);
		for (int i = 0; i < zooms.length; i++) {
			QolSettings.setMinimapZoom(zooms[i]);
			int[] panel = panel();
			for (int y = 0; y < H; y++) {
				System.arraycopy(panel, y * W, strip, y * sw + i * (W + gap), W);
			}
		}
		write(strip, sw, H, new File(dir, "minimapzoom.png"));

		// The hint arrow at the map's edge: a tile 18 east and 9 south is past 65 pixels at the
		// game's own 4 and at 8, and on the map at 2.
		client.hintTileX = client.sceneBaseTileX + 70;
		client.hintTileZ = client.sceneBaseTileZ + 43;
		int[] arrows = new int[sw * H];
		java.util.Arrays.fill(arrows, 0x202020);
		for (int i = 0; i < zooms.length; i++) {
			QolSettings.setMinimapZoom(zooms[i]);
			int[] panel = panel();
			for (int y = 0; y < H; y++) {
				System.arraycopy(panel, y * W, arrows, y * sw + i * (W + gap), W);
			}
		}
		write(arrows, sw, H, new File(dir, "minimapzoom-arrow.png"));

		// Zoomed all the way out beside the edge of the loaded scene.
		QolSettings.setMinimapZoom(MinimapZoom.MIN);
		at(Client.localPlayer, 16, 30);
		client.npcCount = 0;
		client.playerCount = 0;
		client.flagSceneTileX = 0;
		client.hintType = 0;
		client.activeMapFunctionCount = 0;
		client.orbitCameraYaw = 0;
		write(panel(), W, H, new File(dir, "minimapzoom-edge.png"));
		QolSettings.setMinimapZoom(MinimapZoom.DEFAULT);
		QolSettings.save();
		System.exit(0);
	}

	static void at(jagex2.dash3d.ClientEntity e, int tileX, int tileZ) {
		e.field1157 = tileX * 128 + 64;
		e.field1158 = tileZ * 128 + 64;
	}

	static int[] panel() throws Exception {
		client.drawMinimap();
		return client.areaMapback.data.clone();
	}

	/**
	 * A stand-in scene, laid out as createMinimap lays one: tile (x, z) is the 4x4 texels at column
	 * 48 + 4x, row 460 - 4z, inside a black margin. Walls are the near-white 377 draws them in.
	 */
	static void ground(int[] px) {
		for (int r = 0; r < 512; r++) {
			for (int c = 0; c < 512; c++) {
				int x = c - 48;
				int z = 463 - r;
				if (x < 4 || z < 4 || x >= 412 || z >= 412) {
					px[r * 512 + c] = 0;
					continue;
				}
				int tx = x >> 2;
				int tz = z >> 2;
				int colour = ((tx >> 3) + (tz >> 3) & 1) == 0 ? 0x3F6B2C : 0x47722F;
				if ((tx + tz & 1) == 0) {
					colour += 0x030303;
				}
				// A river running north-east.
				int river = tz - (tx * 2 / 3 + 10);
				if (river >= 0 && river < 3) {
					colour = 0x285A8A;
				}
				// A road east-west and one north-south, through the middle.
				if (tz == 51 || tz == 52 || tx == 47 || tx == 48) {
					colour = 0x7A6A50;
				}
				px[r * 512 + c] = colour;
			}
		}
		building(px, 54, 46, 6, 5);
		building(px, 41, 55, 5, 4);
		// A fence: a wall along the west side of a field.
		for (int z = 60; z < 70; z++) {
			wall(px, 58, z, true);
		}
	}

	static void building(int[] px, int x0, int z0, int w, int h) {
		for (int x = x0; x < x0 + w; x++) {
			for (int z = z0; z < z0 + h; z++) {
				for (int i = 0; i < 4; i++) {
					for (int j = 0; j < 4; j++) {
						px[(460 - 4 * z + j) * 512 + 48 + 4 * x + i] = 0x5A4A3A;
					}
				}
			}
		}
		for (int x = x0; x < x0 + w; x++) {
			wall(px, x, z0, false);
			wall(px, x, z0 + h - 1, false);
		}
		for (int z = z0; z < z0 + h; z++) {
			wall(px, x0, z, true);
			wall(px, x0 + w - 1, z, true);
		}
	}

	/** A wall on a tile's west edge (west) or its south edge, as drawMinimapLoc draws one. */
	static void wall(int[] px, int x, int z, boolean west) {
		int base = (463 - 4 * z - 3) * 512 + 48 + 4 * x;
		for (int i = 0; i < 4; i++) {
			if (west) {
				px[base + i * 512] = 0xEEEEEE;
			} else {
				px[base + 3 * 512 + i] = 0xEEEEEE;
			}
		}
	}

	static void write(int[] px, int w, int h, File out) throws Exception {
		BufferedImage big = new BufferedImage(w * SCALE, h * SCALE, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < big.getHeight(); y++) {
			for (int x = 0; x < big.getWidth(); x++) {
				big.setRGB(x, y, px[(y / SCALE) * w + x / SCALE]);
			}
		}
		out.getParentFile().mkdirs();
		ImageIO.write(big, "png", out);
		System.out.println("wrote " + out);
	}
}
