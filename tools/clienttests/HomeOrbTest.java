/*
 * The home button beside the minimap (HomeOrb): where it is, and that a click on it is ::home.
 *
 * THE RULE THIS HOLDS is that the button is not a second teleport. The bytes a click sends are
 * compared with the bytes the client itself sends for "::home" typed into the chatbox and entered,
 * not with a copy of them written down here, so the server cannot be asked for one thing by the
 * button and another by the command - and every refusal it has for one it has for both.
 *
 * Run by tools/clienttests/run_homeorbtest.py.
 */
package jagex2.client;

import java.util.Arrays;

import jagex2.client.worldmap.MapOrb;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.io.Isaac;
import jagex2.io.Packet;

public final class HomeOrbTest {

	private static final int MAP_X = 545;
	private static final int MAP_Y = 4;

	static int passes;
	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "ok   " : "FAIL ") + what);
		if (ok) {
			passes++;
		} else {
			fails++;
		}
	}

	public static void main(String[] args) throws Exception {
		place();
		picture();
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			System.out.println("SKIP no display, so a Client cannot be constructed");
		} else {
			inAClient();
		}
		System.out.println(fails == 0 ? passes + " CHECKS, ALL PASS" : fails + " FAILED of " + (passes + fails));
		System.exit(fails == 0 ? 0 : 1);
	}

	static void place() {
		int x = HomeOrb.CENTRE_X;
		int y = HomeOrb.CENTRE_Y;
		int r = HomeOrb.RADIUS;
		check(x - r >= 0 && y - r >= 0 && x + r < MapOrb.PANEL_WIDE && y + r < MapOrb.PANEL_HIGH,
			"the whole button is inside the minimap panel");
		check(HomeOrb.overlapsMap() <= 0, "it covers none of the round map (" + HomeOrb.overlapsMap() + " pixels)");
		int dx = x - MapOrb.CENTRE_X;
		int dy = y - MapOrb.CENTRE_Y;
		int apart = r + MapOrb.RADIUS;
		check(dx * dx + dy * dy > apart * apart, "nor any of the world map's button");
		check(HomeOrb.contains(x, y) && HomeOrb.contains(x + r, y) && HomeOrb.contains(x, y - r),
			"its middle and its rim are on it");
		check(!HomeOrb.contains(x + r + 1, y) && !HomeOrb.contains(x + r, y + r), "past the rim is not, nor the corner of its square");
	}

	static int[] drawn(boolean hover) {
		int[] px = new int[MapOrb.PANEL_WIDE * MapOrb.PANEL_HIGH];
		Pix2D.bind(MapOrb.PANEL_WIDE, MapOrb.PANEL_HIGH, px);
		Pix2D.resetClipping();
		HomeOrb.draw(hover);
		return px;
	}

	static void picture() {
		int[] cold = drawn(false);
		int stray = 0;
		int bare = 0;
		for (int y = 0; y < MapOrb.PANEL_HIGH; y++) {
			for (int x = 0; x < MapOrb.PANEL_WIDE; x++) {
				boolean painted = cold[y * MapOrb.PANEL_WIDE + x] != 0;
				if (painted != HomeOrb.contains(x, y)) {
					if (painted) {
						stray++;
					} else {
						bare++;
					}
				}
			}
		}
		check(stray == 0 && bare == 0, "it is drawn exactly where a click on it counts (" + stray + " stray, " + bare + " bare)");
		check(!Arrays.equals(cold, drawn(true)), "it lights up under the cursor");
	}

	// ------------------------------------------------------------------ the client

	static Client client;

	/** Everything the client sends while the action runs, from the same cipher start each time. */
	static byte[] sent(Runnable action) {
		Packet out = new Packet(new byte[5000]);
		out.field1284 = new Isaac(new int[4]);
		client.out = out;
		action.run();
		return Arrays.copyOf(out.data, out.pos);
	}

	static void click(int button, int x, int y) {
		client.mouseClickButton = button;
		client.mouseClickX = x;
		client.mouseClickY = y;
		client.handleMinimapInput();
	}

	static void inAClient() throws Exception {
		client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		final int x = MAP_X + HomeOrb.CENTRE_X;
		final int y = MAP_Y + HomeOrb.CENTRE_Y;

		byte[] typed = sent(new Runnable() {
			public void run() {
				for (char c : "::home\r".toCharArray()) {
					client.keyQueue[client.keyQueueWritePos] = c == '\r' ? 13 : c;
					client.keyQueueWritePos = client.keyQueueWritePos + 1 & 0x7F;
				}
				client.handleInputKey();
			}
		});
		check(new String(typed, "ISO-8859-1").endsWith("home\n"), "typing ::home sends the command (" + typed.length + " bytes)");
		byte[] clicked = sent(new Runnable() {
			public void run() {
				click(1, x, y);
			}
		});
		check(typed.length > 0 && Arrays.equals(typed, clicked), "a click on the button sends the same bytes, and nothing else");
		check(client.mouseClickButton == 0, "and is taken, so it cannot also walk you to the ground behind it");

		check(sent(new Runnable() {
			public void run() {
				click(2, x, y);
			}
		}).length == 0, "a right-click sends nothing");

		// Off the button and still in the panel: hidden, so the walk behind it is not in the way.
		client.minimapType = 2;
		check(sent(new Runnable() {
			public void run() {
				click(1, x, y - HomeOrb.RADIUS);
				click(1, x, y + HomeOrb.RADIUS);
				click(1, x - HomeOrb.RADIUS, y);
				click(1, x + HomeOrb.RADIUS, y);
			}
		}).length == 4 * typed.length, "so is one on its rim, at the top, the bottom and either side");
		check(sent(new Runnable() {
			public void run() {
				click(1, x + HomeOrb.RADIUS + 1, y);
				click(1, x, y + HomeOrb.RADIUS + 1);
			}
		}).length == 0, "a click just off it sends nothing");
		check(sent(new Runnable() {
			public void run() {
				click(1, x, y);
			}
		}).length == typed.length, "and it still works while the minimap is hidden");
		client.minimapType = 0;

		// The words top-left are the menu's top row; the menu itself must not act on the click too.
		client.mouseX = x;
		client.mouseY = y;
		client.handleInput();
		int top = client.menuSize - 1;
		check(top == 1 && HomeOrb.OPTION.equals(client.menuOption[top]) && client.menuAction[top] == Client.HOME_ORB_ACTION,
			"with the cursor on it the top row reads \"" + client.menuOption[top] + "\"");
		check(sent(new Runnable() {
			public void run() {
				client.mouseClickButton = 1;
				client.mouseClickX = x;
				client.mouseClickY = y;
				client.handleMouseInput();
				client.handleMinimapInput();
			}
		}).length == typed.length, "a click through the whole of the input path goes home once, not twice");
		client.mouseX = x;
		client.mouseY = y + HomeOrb.RADIUS + 1;
		client.handleInput();
		check(client.menuSize == 1, "and off it there is no row");
	}
}
