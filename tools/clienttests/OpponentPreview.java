// Renders Opponent information's box and Boosts' info boxes into PNGs, in the game's own fonts.
//
// WHAT IS REAL. The fight in the first two pictures is set up the way the client would hold one -
// a goblin in npcs[] with its config read from the cache and the hit mask's two health bytes on it,
// your own player facing it - and a real PluginManager runs the real plugin on a game tick, which
// asks the real PluginContext who you are fighting. The fonts, the skill icons and the npc's name
// come from Engine-TS's packed data/pack/client, read and never written. The rest of the opponent
// pictures are the plugin's own draw() fed the cases a fight would be slow to set up: a scaled
// boss, a reading that is only a fraction, a player, a long name.
//
// Driven by tools/clienttests/run_opponentpreview.py.
package jagex2.client;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;

import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginManager;
import jagex2.config.NpcType;
import jagex2.dash3d.ClientNpc;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.io.Jagfile;

public class OpponentPreview {

	static final int W = 512;
	static final int H = 334;

	/** The goblin (pack/npc.pack 100), five hitpoints, and the npc slot it is given. */
	static final int GOBLIN = 100;
	static final int SLOT = 7;
	static final int PID = 12;

	public static void main(String[] args) throws Exception {
		File out = new File(args[0]);
		File pack = new File(args.length > 1 ? args[1] : "../Engine-TS", "data/pack/client");
		CombatPreview.load(pack);
		NpcType.unpack(new Jagfile(Files.readAllBytes(new File(pack, "config").toPath())));

		Client client = new Client();
		PuzzlePreview.set(client, "layout", Layout.fixed());
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		Client.localPlayer.field1157 = 52 * 128 + 64;
		Client.localPlayer.field1158 = 52 * 128 + 64;
		client.localPid = PID;
		PluginManager manager = new PluginManager(client, CombatPreview.small, CombatPreview.normal, CombatPreview.bold);
		client.plugins = manager;
		manager.reload();
		Plugin opponent = null;
		Plugin boosts = null;
		for (PluginManager.Entry entry : manager.getPlugins()) {
			boolean want = entry.key.equals("opponent-info") || entry.key.equals("boosts");
			if (entry.isEnabled() != want) {
				manager.setEnabled(entry, want);
			}
			if (entry.key.equals("opponent-info")) {
				opponent = CombatPreview.plugin(entry);
			} else if (entry.key.equals("boosts")) {
				boosts = CombatPreview.plugin(entry);
			}
		}
		if (opponent == null || boosts == null) {
			throw new IllegalStateException("Opponent information or Boosts is not loaded, so nothing was drawn");
		}

		// 1 and 2. A goblin you are hitting, 3 of its 5 hitpoints left, facing you back.
		ClientNpc goblin = new ClientNpc();
		goblin.field1370 = NpcType.get(GOBLIN);
		goblin.field1157 = 53 * 128 + 64;
		goblin.field1158 = 52 * 128 + 64;
		goblin.field1143 = 3;
		goblin.field1144 = 5;
		goblin.field1142 = Client.loopCycle + 300;
		goblin.field1156 = PID + 32768;
		client.npcs[SLOT] = goblin;
		client.npcIds[0] = SLOT;
		client.npcCount = 1;
		Client.localPlayer.field1156 = SLOT;
		manager.onGameTick();
		scene(manager, new File(out, "opponent-box.png"), -1, -1);
		scene(manager, new File(out, "opponent-hover.png"), 40, 14);
		CombatPreview.write(statics(), W, H, new File(out, "opponent-cases.png"));

		// 4 and 5. Boosts as info boxes, beside the panel - Attack 107/90 as in RuneLite's picture.
		// Opponent information is switched off first: its box starts in the same corner as the
		// Boosts panel, and this picture is about the boxes.
		for (PluginManager.Entry entry : manager.getPlugins()) {
			if (entry.key.equals("opponent-info")) {
				manager.setEnabled(entry, false);
			}
		}
		set(boosts, "display", "Both");
		int[] levels = { 107, 85, 118, 50, 99, 43, 92, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99 };
		int[] bases = { 90, 99, 99, 50, 99, 50, 90, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99 };
		for (int i = 0; i < levels.length && i < client.skillLevel.length; i++) {
			client.skillLevel[i] = levels[i];
			client.skillBaseLevel[i] = bases[i];
		}
		Client.localPlayer.field1156 = -1;
		client.npcCount = 0;
		manager.onGameTick();
		scene(manager, new File(out, "boosts-infoboxes.png"), -1, -1);
		scene(manager, new File(out, "boosts-infobox-hover.png"), 130 + 12, 6 + 14);
		// 6. The boxes alone, the way RuneLite ships Boosts: no panel in the corner.
		set(boosts, "display", "Info boxes");
		manager.onGameTick();
		scene(manager, new File(out, "boosts-infoboxes-only.png"), -1, -1);
		StringBuilder said = new StringBuilder();
		for (InfoBox box : CombatPreview.boxes(manager)) {
			said.append(box.getName()).append('=').append(box.getText()).append(' ');
		}
		System.out.println("boost boxes: " + said.toString().trim());
		System.exit(0);
	}

	/** The cases that are slow to stage as a fight, through the plugin's own draw(), in a column. */
	static int[] statics() throws Exception {
		int[] pixels = background();
		Pix2D.bind(W, H, pixels);
		OverlayGraphics g = graphics();
		Method draw = Class.forName("jagex2.client.plugin.builtin.OpponentInfoPlugin").getDeclaredMethod("draw",
			OverlayGraphics.class, int.class, int.class, String.class, String.class, double.class, String.class,
			boolean.class, int.class, int.class);
		draw.setAccessible(true);
		Method text = Class.forName("jagex2.client.plugin.builtin.OpponentTracker").getDeclaredMethod("healthText",
			int.class, int.class, int.class, String.class);
		text.setAccessible(true);
		Method fraction = Class.forName("jagex2.client.plugin.builtin.OpponentTracker").getDeclaredMethod("fraction",
			int.class, int.class, int.class);
		fraction.setAccessible(true);
		Object[][] cases = {
			// name, health byte, max byte, table, style, fighting, always
			{ "Hill Giant", 12, 35, 35, "Hitpoints", null, false },
			{ "Hill Giant", 12, 35, 35, "Percentage", null, false },
			{ "Hill Giant", 12, 35, 35, "Both", null, false },
			{ "Zulrah", 128, 255, 500, "Hitpoints", "Somebody Else", true },
			{ "Mystery boss", 128, 255, -1, "Hitpoints", null, false },
			{ "Guard", -1, -1, 22, "Hitpoints", null, false },
			{ "Zezima", 61, 99, -1, "Hitpoints", null, false },
			{ "Greater abyssal demon (superior)", 1, 255, 400, "Both", null, false },
		};
		int x = 6;
		int y = 6;
		for (Object[] c : cases) {
			int health = (Integer) c[1];
			int max = (Integer) c[2];
			int table = (Integer) c[3];
			String said = (String) text.invoke(null, health, max, table, c[4]);
			double full = (Double) fraction.invoke(null, health, max, table);
			int used = (Integer) draw.invoke(null, g, x, y, c[0], said, full, c[5], c[6], -1, -1);
			System.out.println("case " + c[0] + " " + health + "/" + max + " (table " + table + ", " + c[4] + "): " + said);
			y += used + 4;
			if (y > H - 50) {
				y = 6;
				x += 200;
			}
		}
		return pixels;
	}

	static OverlayGraphics graphics() throws Exception {
		java.lang.reflect.Constructor<OverlayGraphics> make = OverlayGraphics.class.getDeclaredConstructor(
			jagex2.graphics.PixFont.class, jagex2.graphics.PixFont.class, jagex2.graphics.PixFont.class);
		make.setAccessible(true);
		OverlayGraphics g = make.newInstance(CombatPreview.small, CombatPreview.normal, CombatPreview.bold);
		Method reset = OverlayGraphics.class.getDeclaredMethod("reset", int.class, int.class,
			Class.forName("jagex2.client.plugin.InteractiveRegions"), Plugin.class, int.class, int.class);
		reset.setAccessible(true);
		reset.invoke(g, W, H, null, null, 0, 0);
		return g;
	}

	static int[] background() {
		int[] pixels = new int[W * H];
		for (int i = 0; i < pixels.length; i++) {
			pixels[i] = (i / W) > 250 ? 0x2A3F1C : 0x3C5A28;
		}
		return pixels;
	}

	static void scene(PluginManager manager, File png, int mouseX, int mouseY) throws Exception {
		Client client = CombatPreview.clientOf(manager);
		client.mouseX = mouseX < 0 ? -1 : mouseX + Layout.fixed().vpX;
		client.mouseY = mouseY < 0 ? -1 : mouseY + Layout.fixed().vpY;
		int[] pixels = background();
		Pix2D.bind(W, H, pixels);
		manager.renderOverlays(W, H, Overlay.LAYER_SCREEN);
		CombatPreview.write(pixels, W, H, png);
	}

	static void set(Plugin plugin, String field, String value) throws Exception {
		Field f = plugin.getClass().getDeclaredField(field);
		f.setAccessible(true);
		f.set(plugin, value);
	}
}
