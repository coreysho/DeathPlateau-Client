/*
 * The button beside the minimap that teleports you home, as typing ::home does.
 *
 * IT IS ::home, NOT A SECOND TELEPORT. A click sends the server the very line the chatbox sends
 * for a typed ::home (Client.sendCommand), so where it goes, when it is refused and what it says
 * when it is are the server's one answer for both. Nothing about the rules is in here: a copy
 * would be right until the day the server's changed.
 *
 * WHERE IT GOES. The minimap's panel is 172 by 156 with a round map in it, which leaves its two
 * right-hand corners as stone. The world map's button has the bottom one (MapOrb) and this has
 * the top, the same distance from the map's middle, so it too meets the rim without covering any
 * map. Inside the panel for MapOrb's reason: every layout draws the panel, and a click in it
 * already arrives in the panel's own pixels.
 *
 * NO VERSION OF THE GAME HAD THIS BUTTON, so there is no art to match. It is the world map
 * button's stone disc with a cottage on it.
 */
package jagex2.client;

import jagex2.client.worldmap.MapOrb;
import jagex2.graphics.Pix2D;

public final class HomeOrb {

	/** The command a click sends, without its colons. */
	public static final String COMMAND = "home";

	/** What the top-left of the screen says with the cursor on it. */
	public static final String OPTION = "Teleport @lre@Home";

	/** The orb's middle, in the minimap panel's own pixels, and how far out it goes. */
	public static final int CENTRE_X = 158;

	public static final int CENTRE_Y = 18;

	public static final int RADIUS = 11;

	private static final int RIM_DARK = 0x1C1711;
	private static final int RIM_LIGHT = 0x6E6354;
	private static final int STONE = 0x3E3529;
	private static final int STONE_LIT = 0x584C3C;

	/** "r" roof, "c" chimney, "w" wall, "g" window, "d" door, " " the stone behind. */
	private static final String[] HOUSE = {
		"       r       ",
		"      rrr      ",
		"     rrrrr c   ",
		"    rrrrrrrc   ",
		"   rrrrrrrrr   ",
		"  rrrrrrrrrrr  ",
		" rrrrrrrrrrrrr ",
		"   wwwwwwwww   ",
		"   wwwwwwwww   ",
		"   wwgggwdww   ",
		"   wwgggwdww   ",
		"   wwwwwwdww   ",
		"   wwwwwwdww   ",
	};

	private static final String PARTS = "rcwgd";
	private static final int[] PLAIN = { 0xA8402C, 0x6A5A4A, 0xD8C8A0, 0x3A6A9A, 0x5A3A1E };
	private static final int[] LIT = { 0xC8553C, 0x857260, 0xF0E2BC, 0x5A8ABA, 0x74502C };

	private HomeOrb() {
	}

	/** Whether a point in the minimap panel is on the orb: round, so the corners stay the map's. */
	public static boolean contains(int localX, int localY) {
		int dx = localX - CENTRE_X;
		int dy = localY - CENTRE_Y;
		return dx * dx + dy * dy <= RADIUS * RADIUS;
	}

	/** How far the orb reaches into the round map: nothing, or it is negative (MapOrb.overlapsMap). */
	public static int overlapsMap() {
		int dx = CENTRE_X - (MapOrb.MAP_LEFT + MapOrb.MAP_WIDE / 2);
		int dy = CENTRE_Y - (MapOrb.MAP_TOP + MapOrb.MAP_HIGH / 2);
		return MapOrb.MAP_WIDE / 2 + RADIUS - (int) Math.sqrt(dx * dx + dy * dy);
	}

	/** Draws it into whatever Pix2D is bound, which is the minimap panel. */
	public static void draw(boolean hover) {
		disc(RADIUS, RIM_DARK);
		disc(RADIUS - 1, hover ? STONE_LIT : STONE);
		for (int i = 0; i < RADIUS; i++) {
			int dy = -RADIUS + 1 + i;
			int half = (int) Math.sqrt((RADIUS - 1) * (RADIUS - 1) - dy * dy);
			Pix2D.hline(CENTRE_X - half, RIM_LIGHT, CENTRE_Y + dy, 2);
		}
		int[] colours = hover ? LIT : PLAIN;
		int left = CENTRE_X - HOUSE[0].length() / 2;
		int top = CENTRE_Y - HOUSE.length / 2;
		for (int y = 0; y < HOUSE.length; y++) {
			for (int x = 0; x < HOUSE[y].length(); x++) {
				int part = PARTS.indexOf(HOUSE[y].charAt(x));
				if (part != -1) {
					Pix2D.hline(left + x, colours[part], top + y, 1);
				}
			}
		}
	}

	private static void disc(int radius, int colour) {
		for (int dy = -radius; dy <= radius; dy++) {
			int half = (int) Math.sqrt(radius * radius - dy * dy);
			Pix2D.hline(CENTRE_X - half, colour, CENTRE_Y + dy, half * 2 + 1);
		}
	}
}
