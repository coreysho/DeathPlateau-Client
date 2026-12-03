/*
 * Headless test for the Status bars plugin.
 *
 * WHAT THIS GUARDS. A status bar is read at a glance in a fight, which is exactly when nobody checks
 * it against anything. The ways it goes wrong are quiet: a fill measured against the boosted level
 * instead of the base one, a shark's heal shown capped where RuneLite shows the whole of it (so the
 * pale "wasted" section never appears), a bar left green for ever after a poison wears off, a special
 * attack read off the wrong varp - which reads 0 and looks like an empty bar - or bars drawn over the
 * prayer book when the bag is not what the panel shows.
 *
 * So the numbers are checked against levels the test picks, the poison watch is driven through every
 * line and splat that moves it, the bars are drawn by a real PluginManager onto a sidebar raster and
 * read back pixel by pixel in the blend the client itself makes, and the ids the plugin hard-codes
 * are checked against the packed cache and the content when those are beside this repo.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.PixFont;

public class StatusBarsTest {

	static int fails;
	static int skips;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String why) {
		System.out.println("  skip " + why);
		skips++;
	}

	// pack/obj.pack
	static final int SHARK = 385;
	static final int PRAYER_POTION = 2434;
	static final int ENERGY_POTION = 3008;
	static final int ZAMORAK_BREW = 2450;
	static final int RUNE_SCIMITAR = 1333;

	static final int HITPOINTS = 3;
	static final int PRAYER = 5;
	static final int SKILLS = jagex2.client.Stats.field1504.length;

	static int[] all(int level) {
		int[] out = new int[SKILLS];
		java.util.Arrays.fill(out, level);
		return out;
	}

	static StatusBarsPlugin.Player who(final int[] levels, final int[] bases, final int energy, final int special,
			final boolean praying) {
		return new StatusBarsPlugin.Player() {
			public int[] levels() {
				return levels;
			}

			public int[] bases() {
				return bases;
			}

			public int runEnergy() {
				return energy;
			}

			public int specialEnergy() {
				return special;
			}

			public boolean prayerActive() {
				return praying;
			}
		};
	}

	public static void main(String[] args) {
		System.out.println("1. what each bar shows");
		barTests();
		System.out.println();
		System.out.println("2. what a hovered item would restore");
		restoreTests();
		System.out.println();
		System.out.println("3. poison, from the splats and the lines");
		poisonTests();
		System.out.println();
		System.out.println("4. where the bars go");
		geometryTests();
		System.out.println();
		System.out.println("5. drawn by the real manager, in pixels");
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
		} else {
			drawnTests();
		}
		System.out.println();
		System.out.println("6. the ids against the cache and the content");
		sourceTests();
		System.out.println();
		System.out.println(fails == 0 ? "ALL PASS" + (skips > 0 ? " (" + skips + " skipped)" : "") : fails + " FAILED");
		System.exit(fails == 0 ? 0 : 1);
	}

	// ---------------------------------------------------------------- 1

	static void barTests() {
		StatusBarsPlugin plugin = new StatusBarsPlugin();
		int[] levels = all(99);
		int[] bases = all(99);
		levels[HITPOINTS] = 55;
		levels[PRAYER] = 43;
		bases[PRAYER] = 70;
		StatusBarsPlugin.Player p = who(levels, bases, 64, 555, false);

		StatusBarsPlugin.Bar hp = plugin.bar(StatusBarsPlugin.HITPOINTS, p, -1, StatusBarsPlugin.Poison.NONE);
		check(hp != null && hp.current == 55 && hp.max == 99, "hitpoints is the current level over the base (" + hp + ")");
		check(hp != null && hp.colour == StatusBarsPlugin.HEALTH && hp.alpha == StatusBarsPlugin.HEALTH_ALPHA,
			"...in RuneLite's health red");
		StatusBarsPlugin.Bar poisoned = plugin.bar(StatusBarsPlugin.HITPOINTS, p, -1, StatusBarsPlugin.Poison.POISONED);
		check(poisoned != null && poisoned.colour == StatusBarsPlugin.POISONED && poisoned.alpha == StatusBarsPlugin.POISONED_ALPHA,
			"poisoned, the hitpoints bar is RuneLite's poison green");
		StatusBarsPlugin.Bar venomed = plugin.bar(StatusBarsPlugin.HITPOINTS, p, -1, StatusBarsPlugin.Poison.VENOMED);
		check(venomed != null && venomed.colour == StatusBarsPlugin.VENOMED && venomed.alpha == StatusBarsPlugin.VENOMED_ALPHA,
			"envenomed, its darker venom green");
		check(StatusBarsPlugin.POISONED != StatusBarsPlugin.VENOMED && StatusBarsPlugin.POISONED != StatusBarsPlugin.HEALTH,
			"...three different colours");

		StatusBarsPlugin.Bar pray = plugin.bar(StatusBarsPlugin.PRAYER, p, -1, StatusBarsPlugin.Poison.POISONED);
		check(pray != null && pray.current == 43 && pray.max == 70, "prayer is points left over the base level (" + pray + ")");
		check(pray != null && pray.colour == StatusBarsPlugin.PRAYER_COLOUR, "...and poison does not colour it");
		StatusBarsPlugin.Bar on = plugin.bar(StatusBarsPlugin.PRAYER, who(levels, bases, 64, 555, true), -1, 0);
		check(on != null && on.colour == StatusBarsPlugin.ACTIVE_PRAYER && on.alpha == StatusBarsPlugin.ACTIVE_PRAYER_ALPHA,
			"with a prayer on, the brighter active-prayer colour");

		StatusBarsPlugin.Bar run = plugin.bar(StatusBarsPlugin.RUN_ENERGY, p, -1, 0);
		check(run != null && run.current == 64 && run.max == 100 && run.colour == StatusBarsPlugin.ENERGY,
			"run energy is the percentage, out of 100 (" + run + ")");
		StatusBarsPlugin.Bar spec = plugin.bar(StatusBarsPlugin.SPECIAL_ATTACK, p, -1, 0);
		check(spec != null && spec.current == 55 && spec.max == 100 && spec.colour == StatusBarsPlugin.SPECIAL,
			"special attack is sa_energy over ten: 555 is 55% (" + spec + ")");
		StatusBarsPlugin.Bar full = plugin.bar(StatusBarsPlugin.SPECIAL_ATTACK, who(levels, bases, 100, 1000, false), -1, 0);
		check(full != null && full.current == 100, "...and 1000 is 100%");
		check(plugin.bar(StatusBarsPlugin.SPECIAL_ATTACK, who(levels, bases, 64, -1, false), -1, 0) == null,
			"no bar for a special attack the server has not sent, rather than an empty one");
		check(plugin.bar(StatusBarsPlugin.DISABLED, p, -1, 0) == null, "\"Nothing\" draws nothing");
		check(plugin.bar("Summoning", p, -1, 0) == null && plugin.bar(null, p, -1, 0) == null,
			"...and nor does a setting from some other release");

		check(StatusBarsPlugin.fillHeight(99, 55, 248) == 138, "the fill is RuneLite's rounded share: 55/99 of 248 is 138 ("
			+ StatusBarsPlugin.fillHeight(99, 55, 248) + ")");
		check(StatusBarsPlugin.fillHeight(99, 118, 248) == 248, "a boosted level fills the bar and no more");
		check(StatusBarsPlugin.fillHeight(99, 0, 248) == 0 && StatusBarsPlugin.fillHeight(0, 5, 248) == 0,
			"empty at 0, and nothing at all out of 0");
	}

	// ---------------------------------------------------------------- 2

	static void restoreTests() {
		StatusBarsPlugin plugin = new StatusBarsPlugin();
		int[] levels = all(99);
		int[] bases = all(99);
		levels[HITPOINTS] = 95;
		StatusBarsPlugin.Player p = who(levels, bases, 40, 1000, false);

		List<ItemStats.Change> shark = ItemStats.consume(SHARK, levels, bases, 40);
		int sharkUncapped = shark == null || shark.isEmpty() ? -1 : shark.get(0).theoretical;
		StatusBarsPlugin.Bar hp = plugin.bar(StatusBarsPlugin.HITPOINTS, p, SHARK, 0);
		check(sharkUncapped > 4 && hp != null && hp.heal == sharkUncapped,
			"a shark at 95 of 99 shows its whole heal, as RuneLite does, not the 4 that fits (" + (hp == null ? "null" : hp.heal)
				+ " vs Item stats' " + sharkUncapped + ")");
		check(hp != null && hp.healColour == StatusBarsPlugin.HEAL && hp.healAlpha == StatusBarsPlugin.HEAL_ALPHA,
			"...in RuneLite's heal orange");
		StatusBarsPlugin.Bar pray = plugin.bar(StatusBarsPlugin.PRAYER, p, SHARK, 0);
		check(pray != null && pray.heal == 0, "a shark restores no prayer");

		levels[PRAYER] = 10;
		List<ItemStats.Change> potion = ItemStats.consume(PRAYER_POTION, levels, bases, 40);
		ItemStats.Change prayerChange = null;
		for (int i = 0; potion != null && i < potion.size(); i++) {
			if (potion.get(i).skill == PRAYER) {
				prayerChange = potion.get(i);
			}
		}
		pray = plugin.bar(StatusBarsPlugin.PRAYER, p, PRAYER_POTION, 0);
		check(prayerChange != null && pray != null && pray.heal == prayerChange.theoretical && pray.heal > 0,
			"a prayer potion lights the prayer bar by what Item stats says it restores (" + (pray == null ? "null" : pray.heal) + ")");
		check(pray != null && pray.healColour == StatusBarsPlugin.PRAYER_HEAL, "...in the prayer restore colour");
		check(plugin.bar(StatusBarsPlugin.HITPOINTS, p, PRAYER_POTION, 0).heal == 0, "...and heals no hitpoints");

		StatusBarsPlugin.Bar run = plugin.bar(StatusBarsPlugin.RUN_ENERGY, p, ENERGY_POTION, 0);
		List<ItemStats.Change> energy = ItemStats.consume(ENERGY_POTION, levels, bases, 40);
		int energyUncapped = -1;
		for (int i = 0; energy != null && i < energy.size(); i++) {
			if (energy.get(i).skill == ItemStats.RUN_ENERGY) {
				energyUncapped = energy.get(i).theoretical;
			}
		}
		check(run != null && energyUncapped > 0 && run.heal == energyUncapped && run.healColour == StatusBarsPlugin.ENERGY_HEAL,
			"an energy potion lights the run bar by its percentage (" + (run == null ? "null" : run.heal) + ")");
		StatusBarsPlugin.Bar spec = plugin.bar(StatusBarsPlugin.SPECIAL_ATTACK, p, ENERGY_POTION, 0);
		check(spec != null && spec.heal == 0, "nothing in the bag restores the special attack bar");

		check(plugin.bar(StatusBarsPlugin.HITPOINTS, p, ZAMORAK_BREW, 0).heal == 0,
			"a Zamorak brew's damage is not shown as a heal, or as anything");
		check(plugin.bar(StatusBarsPlugin.HITPOINTS, p, RUNE_SCIMITAR, 0).heal == 0, "a scimitar restores nothing");

		plugin.enableRestorationBars = false;
		check(plugin.bar(StatusBarsPlugin.HITPOINTS, p, SHARK, 0).heal == 0, "with restoration off, the shark shows nothing");
	}

	// ---------------------------------------------------------------- 3

	static void poisonTests() {
		StatusBarsPlugin.Poison w = new StatusBarsPlugin.Poison();
		check(w.state() == StatusBarsPlugin.Poison.NONE, "clean to begin with");
		w.splat(1, 10);
		w.splat(0, 10);
		check(w.state() == StatusBarsPlugin.Poison.NONE, "a damage splat and a block say nothing about poison");
		w.splat(2, 10);
		check(w.state() == StatusBarsPlugin.Poison.POISONED, "a poison splat on you: poisoned");
		w.tick(10 + StatusBarsPlugin.Poison.WINDOW);
		check(w.state() == StatusBarsPlugin.Poison.POISONED, "still poisoned a whole poison timer later, waiting for the next hit");
		w.splat(2, 40);
		w.tick(40 + StatusBarsPlugin.Poison.WINDOW);
		check(w.state() == StatusBarsPlugin.Poison.POISONED, "...and each hit starts the wait again");
		w.tick(40 + StatusBarsPlugin.Poison.WINDOW + 1);
		check(w.state() == StatusBarsPlugin.Poison.NONE, "with no hit for longer than the timer, it has run out");
		check(StatusBarsPlugin.Poison.WINDOW > 30 && StatusBarsPlugin.Poison.WINDOW < 45,
			"the wait is the poison timer's 30 ticks and a little over (" + StatusBarsPlugin.Poison.WINDOW + ")");

		w.message("You have been poisoned!", 100);
		check(w.state() == StatusBarsPlugin.Poison.POISONED, "\"You have been poisoned!\" is poison before the first splat");
		w.message("You drink some of your antipoison potion.", 105);
		check(w.state() == StatusBarsPlugin.Poison.NONE, "an antipoison cures it");

		w.splat(5, 110);
		check(w.state() == StatusBarsPlugin.Poison.VENOMED, "a venom splat: envenomed");
		w.message("You drink some of your antipoison potion.", 111);
		check(w.state() == StatusBarsPlugin.Poison.POISONED, "an antipoison turns venom into poison, as ~venom_to_poison does");
		w.message("You drink some of your antidote potion.", 112);
		check(w.state() == StatusBarsPlugin.Poison.NONE, "...and a second dose - an antidote here - finishes it");
		w.message("You have been envenomed!", 113);
		check(w.state() == StatusBarsPlugin.Poison.VENOMED, "\"You have been envenomed!\"");
		w.message("You drink some of your antidote potion.", 114);
		check(w.state() == StatusBarsPlugin.Poison.POISONED, "an antidote is an antipoison to venom too");
		w.set(StatusBarsPlugin.Poison.VENOMED, 115);
		w.message("You drink some of your antivenom potion.", 115);
		check(w.state() == StatusBarsPlugin.Poison.NONE, "anti-venom cures venom outright");
		w.set(StatusBarsPlugin.Poison.VENOMED, 116);
		w.message("You drink some of your super antivenom potion.", 116);
		check(w.state() == StatusBarsPlugin.Poison.NONE, "...and so does anti-venom+");
		w.set(StatusBarsPlugin.Poison.VENOMED, 117);
		w.message("Lord Fooby weakens the venom in your body into ordinary poison.", 117);
		check(w.state() == StatusBarsPlugin.Poison.POISONED, "Cure Me on someone envenomed weakens it to poison");
		w.message("Lord Fooby has cured you of poison.", 118);
		check(w.state() == StatusBarsPlugin.Poison.NONE, "...and cures a poison");
		w.set(StatusBarsPlugin.Poison.VENOMED, 119);
		w.message("The venom in your body weakens into ordinary poison.", 119);
		check(w.state() == StatusBarsPlugin.Poison.POISONED, "Cure Me on yourself, envenomed");
		w.message("You have cured yourself of poison.", 120);
		check(w.state() == StatusBarsPlugin.Poison.NONE, "...and poisoned");
		w.set(StatusBarsPlugin.Poison.POISONED, 121);
		w.message("Oh dear you are dead!", 121);
		check(w.state() == StatusBarsPlugin.Poison.NONE, "dying cures it, as ~clear_poison does");
		w.set(StatusBarsPlugin.Poison.POISONED, 122);
		w.message("You eat the shark.", 122);
		w.message(null, 122);
		check(w.state() == StatusBarsPlugin.Poison.POISONED, "any other line leaves it alone");
		w.message("You drink some of your dragon potion.", 122);
		check(w.state() == StatusBarsPlugin.Poison.POISONED, "...an antifire included");
	}

	// ---------------------------------------------------------------- 4

	static void geometryTests() {
		// inventory.if: [inv] x=16 y=8, 4 by 7, margin 10,4 -> 158 by 248
		int[][] s = StatusBarsPlugin.strips(new int[] { 16, 8, 158, 248 }, 190);
		check(s != null && s[0] != null && s[0][0] == 1 && s[0][2] == 13 && s[0][0] + s[0][2] + StatusBarsPlugin.GAP == 16,
			"the left bar fills the strip from the panel's edge to two pixels short of the bag ("
				+ (s == null || s[0] == null ? "null" : s[0][0] + "+" + s[0][2]) + ")");
		check(s != null && s[1] != null && s[1][0] == 176 && s[1][2] == 13 && s[1][0] + s[1][2] == 189,
			"the right bar the same on the other side, one pixel in from the edge ("
				+ (s == null || s[1] == null ? "null" : s[1][0] + "+" + s[1][2]) + ")");
		check(s != null && s[0] != null && s[1] != null && s[0][1] == 8 && s[0][3] == 248 && s[1][1] == 8 && s[1][3] == 248,
			"both run the bag's height, top to bottom");
		check(StatusBarsPlugin.strips(null, 190) == null, "no bag, no strips");
		int[][] tight = StatusBarsPlugin.strips(new int[] { 6, 8, 178, 248 }, 190);
		check(tight != null && tight[0] == null && tight[1] == null, "a grid with no room beside it gets no bars, rather than slivers");
	}

	// ---------------------------------------------------------------- 5

	static Client client;
	static PluginManager manager;
	static StatusBarsPlugin plugin;
	static PluginManager.Entry entry;
	static final int SW = 190;
	static final int SH = 261;
	static final int PANEL = 0x3E3529;
	static int[] pixels = new int[SW * SH];
	static Recorder font;

	/** The client's own blend, Pix2D.fillRectTrans, worked once: what a translucent fill leaves. */
	static int blend(int under, int colour, int alpha) {
		int inv = 256 - alpha;
		int r = ((colour >> 16 & 0xFF) * alpha + (under >> 16 & 0xFF) * inv) >> 8;
		int g = ((colour >> 8 & 0xFF) * alpha + (under >> 8 & 0xFF) * inv) >> 8;
		int b = ((colour & 0xFF) * alpha + (under & 0xFF) * inv) >> 8;
		return r << 16 | g << 8 | b;
	}

	static int at(int x, int y) {
		return pixels[y * SW + x] & 0xFFFFFF;
	}

	static void frame() {
		java.util.Arrays.fill(pixels, PANEL);
		Pix2D.bind(SW, SH, pixels);
		font.drawn.clear();
		font.xs.clear();
		Client.loopCycle++;
		manager.onClientTick(Client.loopCycle);
		manager.renderOverlays(SW, SH, Overlay.LAYER_SIDEBAR);
	}

	static int changed() {
		int n = 0;
		for (int i = 0; i < pixels.length; i++) {
			if ((pixels[i] & 0xFFFFFF) != PANEL) {
				n++;
			}
		}
		return n;
	}

	static Component grid(int id) {
		Component com = new Component();
		com.id = id;
		com.type = 2;
		com.width = 4;
		com.height = 7;
		com.marginX = 10;
		com.marginY = 4;
		com.invSlotObjId = new int[28];
		com.invSlotObjCount = new int[28];
		Component.types[id] = com;
		return com;
	}

	static Component layer(int id, int child, int x, int y) {
		Component com = new Component();
		com.id = id;
		com.type = 0;
		com.width = SW;
		com.height = SH;
		com.children = new int[] { child };
		com.childX = new int[] { x };
		com.childY = new int[] { y };
		Component.types[id] = com;
		return com;
	}

	static void drawnTests() {
		try {
			client = new Client();
		} catch (Throwable error) {
			check(false, "a client can be built (" + error + ")");
			return;
		}
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		for (int i = 0; i < client.skillLevel.length; i++) {
			client.skillLevel[i] = 99;
			client.skillBaseLevel[i] = 99;
		}
		Component.types = new Component[25000];
		Component.data = new byte[25000][];
		Component bag = grid(3214);
		layer(3213, 3214, 16, 8);           // inventory.if
		grid(2006);
		layer(2005, 2006, 16, 8);           // bank_side.if
		Component other = new Component();  // a tab with no bag on it - the skills tab
		other.id = 3917;
		other.type = 0;
		other.children = new int[0];
		other.childX = new int[0];
		other.childY = new int[0];
		Component.types[3917] = other;
		client.tabInterfaceId[3] = 3213;
		client.tabInterfaceId[1] = 3917;
		client.selectedTab = 3;
		bag.invSlotObjId[0] = SHARK + 1;
		bag.invSlotObjCount[0] = 1;
		bag.invSlotObjId[1] = RUNE_SCIMITAR + 1;
		bag.invSlotObjCount[1] = 1;

		font = new Recorder();
		manager = new PluginManager(client, font, font, font);
		manager.reload();
		entry = null;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("status-bars")) {
				entry = e;
			} else if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
		check(entry != null, "Status bars is one of the built-in plugins");
		if (entry == null) {
			return;
		}
		check(!entry.isEnabled(), "...and does not turn itself on");
		check("Status bars".equals(entry.name), "...named as RuneLite names it");
		manager.setEnabled(entry, true);
		try {
			Field f = PluginManager.Entry.class.getDeclaredField("plugin");
			f.setAccessible(true);
			plugin = (StatusBarsPlugin) f.get(entry);
		} catch (Exception error) {
			check(false, "the plugin can be reached (" + error + ")");
			return;
		}
		check(plugin.leftBarMode.equals(StatusBarsPlugin.HITPOINTS) && plugin.rightBarMode.equals(StatusBarsPlugin.PRAYER),
			"hitpoints on the left and prayer on the right, by default");
		check(plugin.enableCounter && plugin.enableSkillIcon && plugin.enableRestorationBars,
			"numbers, icons and the restore section on by default");

		// ---- the two bars, half and full
		client.skillLevel[HITPOINTS] = 50;
		client.skillBaseLevel[HITPOINTS] = 99;
		client.skillLevel[PRAYER] = 99;
		frame();
		int bg = blend(PANEL, StatusBarsPlugin.BACKGROUND, StatusBarsPlugin.BACKGROUND_ALPHA);
		int red = blend(bg, StatusBarsPlugin.HEALTH, StatusBarsPlugin.HEALTH_ALPHA);
		int cyan = blend(bg, StatusBarsPlugin.PRAYER_COLOUR, StatusBarsPlugin.PRAYER_ALPHA);
		// 50/99 of 248 is 125: the fill's top is at 8 + 1 + 248 - 125 = 132
		check(at(5, 250) == red, "the left bar's bottom is filled in health red (" + Integer.toHexString(at(5, 250)) + ")");
		check(at(5, 133) == red && at(5, 131) == bg, "...up to half way, and dark above (" + Integer.toHexString(at(5, 131)) + ")");
		check(at(1, 250) == bg && at(13, 250) == bg && at(2, 250) == red && at(12, 250) == red,
			"...one pixel of the dark background round the fill");
		check(at(0, 250) == PANEL && at(14, 250) == PANEL && at(15, 250) == PANEL,
			"...and nothing outside the strip, the bag's two-pixel gap included");
		check(at(181, 20) == cyan && at(181, 250) == cyan, "the right bar is full of prayer");
		check(at(175, 250) == PANEL && at(189, 250) == PANEL, "...inside its own strip");
		boolean bagUntouched = true;
		for (int y = 8; y < 256; y++) {
			for (int x = 16; x < 174; x++) {
				if (at(x, y) != PANEL) {
					bagUntouched = false;
				}
			}
		}
		check(bagUntouched, "not a pixel on the bag itself");
		check(at(5, 4) == PANEL && at(5, 258) == PANEL, "...nor above or below it");
		check(font.has("50") && font.has("99"), "each bar says its number (" + font.drawn + ")");
		check(font.small > 0 && font.drawnX("50") >= 1 && font.drawnX("50") < 14,
			"...in the small font, on the left bar for hitpoints");

		// ---- the cache asked for a repaint only when something changed
		client.redrawSidebar = false;
		frame();
		check(!client.redrawSidebar, "nothing changed, so no repaint asked for: a still player costs nothing");
		client.skillLevel[HITPOINTS] = 60;
		frame();
		check(client.redrawSidebar, "a hit or a heal asks for the panel to be painted again");

		// ---- the shark hovered
		client.skillLevel[HITPOINTS] = 50;
		client.hoveredItemCom = 3214;
		client.hoveredItemSlot = 0;
		client.hoveredItemArea = 1;
		client.redrawSidebar = false;
		frame();
		check(client.redrawSidebar, "pointing at a shark asks for a repaint");
		List<ItemStats.Change> shark = ItemStats.consume(SHARK, client.skillLevel.clone(), client.skillBaseLevel.clone(), 0);
		int heal = shark.get(0).theoretical;
		int healH = StatusBarsPlugin.fillHeight(99, heal, 248);
		int orange = blend(bg, StatusBarsPlugin.HEAL, StatusBarsPlugin.HEAL_ALPHA);
		check(at(5, 131) == orange && at(5, 132 - healH) == orange && at(5, 131 - healH) == bg,
			"a lighter section the shark's " + heal + " tall sits on top of the fill (" + Integer.toHexString(at(5, 131)) + ")");
		check(at(5, 133) == red, "...and the fill under it is unchanged");
		client.skillLevel[HITPOINTS] = 95;
		frame();
		int pale = blend(bg, StatusBarsPlugin.OVERHEAL, StatusBarsPlugin.OVERHEAL_ALPHA);
		check(at(5, 9) == pale && at(5, 11) == pale, "at 95 of 99 the shark would overheal: what is left goes pale green ("
			+ Integer.toHexString(at(5, 11)) + ")");
		client.hoveredItemSlot = 1;
		frame();
		check(at(5, 11) != pale && at(5, 11) != orange, "a scimitar lights up nothing");
		client.menuVisible = true;
		client.hoveredItemSlot = 0;
		frame();
		check(at(5, 11) != pale, "with a menu open the hover does not count");
		client.menuVisible = false;
		client.hoveredItemCom = -1;
		client.skillLevel[HITPOINTS] = 50;

		// ---- poison from a splat over your head
		Client.loopCycle += 10;
		Client.localPlayer.field1178[0] = 2;
		Client.localPlayer.field1177[0] = 6;
		Client.localPlayer.field1179[0] = Client.loopCycle + 1 + 70;
		frame();
		int green = blend(bg, StatusBarsPlugin.POISONED, StatusBarsPlugin.POISONED_ALPHA);
		check(at(5, 250) == green, "a poison splat on you turns the bar green (" + Integer.toHexString(at(5, 250)) + ")");
		for (int i = 0; i < StatusBarsPlugin.Poison.WINDOW + 1; i++) {
			manager.onGameTick();
		}
		frame();
		check(at(5, 250) == red, "...and back to red when no more come");
		frame();
		check(at(5, 250) == red, "...and the splat still showing is not counted twice");
		Client.loopCycle += 5;
		Client.localPlayer.field1178[1] = 5;
		Client.localPlayer.field1179[1] = Client.loopCycle + 1 + 70;
		frame();
		int dark = blend(bg, StatusBarsPlugin.VENOMED, StatusBarsPlugin.VENOMED_ALPHA);
		check(at(5, 250) == dark, "a venom splat turns it venom green");
		manager.onChatMessage("", "You drink some of your antivenom potion.", 0);
		frame();
		check(at(5, 250) == red, "...and anti-venom's line turns it back");
		manager.onChatMessage("Someone", "You have been poisoned!", 2);
		frame();
		check(at(5, 250) == red, "someone typing the words in public chat does not poison you");
		manager.onChatMessage("", "You have been poisoned!", 0);
		frame();
		check(at(5, 250) == green, "the game saying them does");
		manager.onChatMessage("", "Oh dear you are dead!", 0);
		frame();

		// ---- prayer on
		client.varps[83] = 1;
		frame();
		int bright = blend(bg, StatusBarsPlugin.ACTIVE_PRAYER, StatusBarsPlugin.ACTIVE_PRAYER_ALPHA);
		check(at(181, 250) == bright, "a prayer switched on brightens the prayer bar");
		client.varps[83] = 0;
		client.varps[1216] = 1;
		frame();
		check(at(181, 250) == bright, "...the last of the newer prayers too");
		client.varps[1216] = 0;

		// ---- the other modes
		plugin.leftBarMode = StatusBarsPlugin.RUN_ENERGY;
		plugin.rightBarMode = StatusBarsPlugin.SPECIAL_ATTACK;
		client.runenergy = 100;
		client.varps[300] = 500;
		client.varpSent[300] = true;
		frame();
		int yellow = blend(bg, StatusBarsPlugin.ENERGY, StatusBarsPlugin.ENERGY_ALPHA);
		int spec = blend(bg, StatusBarsPlugin.SPECIAL, StatusBarsPlugin.SPECIAL_ALPHA);
		check(at(5, 20) == yellow, "run energy at 100 fills the left bar in yellow");
		// 50% of 248 is 124: top at 8 + 1 + 124 = 133
		check(at(181, 250) == spec && at(181, 134) == spec && at(181, 132) == bg,
			"special attack at 500 fills the right bar half way, from varp 300");
		check(font.has("100") && font.has("50"), "...saying 100 and 50");
		int x100 = font.drawnX("100");
		check(x100 == 0, "\"100\" is wider than the bar and is kept on the panel rather than off its edge (" + x100 + ")");
		check(font.drawnX("50") == 176 + (13 - 12) / 2, "...and \"50\" centred on the right bar (" + font.drawnX("50") + ")");
		client.varpSent[300] = false;
		frame();
		check(at(181, 250) == PANEL, "a special attack never sent draws no bar at all");
		plugin.leftBarMode = StatusBarsPlugin.DISABLED;
		frame();
		check(at(5, 250) == PANEL, "\"Nothing\" leaves the strip empty");
		plugin.leftBarMode = StatusBarsPlugin.HITPOINTS;
		plugin.rightBarMode = StatusBarsPlugin.PRAYER;
		plugin.enableCounter = false;
		frame();
		check(font.drawn.isEmpty(), "with the numbers off, no text");
		plugin.enableCounter = true;

		// ---- covered and folded
		client.selectedTab = 1;
		frame();
		check(changed() == 0, "on a tab with no bag - the skills tab - nothing is drawn over it");
		client.sidebarInterfaceId = 2005;
		frame();
		check(at(5, 250) == red && at(181, 250) == cyan, "the bag beside a bank has the bars too");
		client.sidebarInterfaceId = -1;
		client.selectedTab = 3;
		client.ingame = false;
		frame();
		check(changed() == 0, "logged out, nothing");
		client.ingame = true;
		frame();
		check(changed() > 0, "logged back in, the bars");

		// ---- turned off
		client.redrawSidebar = false;
		manager.setEnabled(entry, false);
		check(client.redrawSidebar, "turning it off repaints the panel without the bars");
		frame();
		check(changed() == 0, "...and draws nothing");
	}

	/** A font that draws nothing and remembers what it was asked to draw, and where. */
	static final class Recorder extends PixFont {

		final List<String> drawn = new ArrayList<String>();
		final List<Integer> xs = new ArrayList<Integer>();
		int small;

		Recorder() {
			this.height = 11;
			java.util.Arrays.fill(this.charAdvance, 6);
		}

		public int stringWid(String text) {
			return text == null ? 0 : text.length() * 6;
		}

		public int stringWidTag(String text) {
			return this.stringWid(text);
		}

		public void drawStringTag(int colour, int x, int y, boolean shadow, String text) {
			this.small++;
			this.drawn.add(text);
			this.xs.add(x);
		}

		public void drawString(int x, int colour, int y, String text) {
			this.small++;
			this.drawn.add(text);
			this.xs.add(x);
		}

		boolean has(String text) {
			return this.drawn.contains(text);
		}

		int drawnX(String text) {
			int i = this.drawn.indexOf(text);
			return i < 0 ? -1 : this.xs.get(i);
		}
	}

	// ---------------------------------------------------------------- 6

	static void sourceTests() {
		File engine = new File(System.getProperty("dp.engine", "../Engine-TS"));
		File varpDat = new File(engine, "data/pack/server/varp.dat");
		if (!varpDat.isFile()) {
			skip("no packed cache at " + varpDat + ", so the varp ids are not checked against it");
		} else {
			try {
				String[] names = new String[4096];
				boolean[] transmit = new boolean[4096];
				readVarps(Files.readAllBytes(varpDat.toPath()), names, transmit);
				check("sa_energy".equals(names[StatusBarsPlugin.VARP_SPECIAL]) && transmit[StatusBarsPlugin.VARP_SPECIAL],
					"varp " + StatusBarsPlugin.VARP_SPECIAL + " is sa_energy in the packed cache, and is sent ("
						+ names[StatusBarsPlugin.VARP_SPECIAL] + ")");
				boolean prayers = true;
				StringBuilder bad = new StringBuilder();
				for (int i = 0; i < StatusBarsPlugin.VARP_PRAYERS.length; i++) {
					int id = StatusBarsPlugin.VARP_PRAYERS[i];
					if (!("prayer" + i).equals(names[id]) || !transmit[id]) {
						prayers = false;
						bad.append(' ').append(id).append('=').append(names[id]);
					}
				}
				check(prayers, "the prayer varps are prayer0 to prayer25, in order, every one sent" + bad);
				int more = 0;
				for (int id = 0; id < names.length; id++) {
					if (names[id] != null && names[id].matches("prayer[0-9]+")) {
						more++;
					}
				}
				check(more == StatusBarsPlugin.VARP_PRAYERS.length, "...and there are no other prayerN varps (" + more + ")");
			} catch (Exception error) {
				check(false, "the packed varp.dat can be read (" + error + ")");
			}
		}

		File content = new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
		if (!new File(content, "scripts").isDirectory()) {
			skip("no content at " + content + ", so its lines and ids are not checked");
			return;
		}
		String iface = read(new File(content, "pack/interface.pack"));
		check(iface.contains("\n" + StatusBarsPlugin.RUN_ICON_COM + "=options:run_icon\n")
			|| iface.contains("\n" + StatusBarsPlugin.RUN_ICON_COM + "=options:run_icon\r\n"),
			"component " + StatusBarsPlugin.RUN_ICON_COM + " is options:run_icon");
		check(iface.contains("\n3214=inventory:inv") && iface.contains("\n2006=bank_side:inv"),
			"the bags Item prices lists are the content's");
		String poison = read(new File(content, "scripts/skill_combat/scripts/poison.rs2"));
		check(poison.contains("mes(\"" + StatusBarsPlugin.Poison.POISONED_LINE + "\")"), "poison.rs2 says \"You have been poisoned!\"");
		check(poison.contains("settimer(poison, 30)"), "...and hits every 30 ticks, which the wait is measured against");
		String venom = read(new File(content, "scripts/toxic_blowpipe/scripts/venom.rs2"));
		check(venom.contains("mes(\"" + StatusBarsPlugin.Poison.ENVENOMED_LINE + "\")"), "venom.rs2 says \"You have been envenomed!\"");
		String death = read(new File(content, "scripts/player/scripts/death.rs2"));
		check(death.contains("mes(\"" + StatusBarsPlugin.Poison.DEAD + "\")") && death.contains("~clear_poison"),
			"death.rs2 says \"Oh dear you are dead!\" and clears the poison");
		String cure = read(new File(content, "scripts/skill_magic/scripts/lunar/lunar_cure.rs2"));
		check(cure.contains(StatusBarsPlugin.Poison.CURED_SELF) && cure.contains(StatusBarsPlugin.Poison.CURED_BY)
			&& cure.contains(StatusBarsPlugin.Poison.WEAKENED_SELF) && cure.contains(StatusBarsPlugin.Poison.WEAKENED_BY),
			"Cure Me's four lines are lunar_cure.rs2's");
		String anti = read(new File(content, "scripts/player/scripts/consumption/effects/scripts/anti_poison.rs2"));
		check(count(anti, "if (~venom_to_poison = false)") == 4,
			"the four antipoisons and antidotes all turn venom to poison first ("
				+ count(anti, "if (~venom_to_poison = false)") + ")");
		String hitmark = read(new File(content, "scripts/skill_combat/configs/hitmark.constant"));
		check(hitmark.contains("^hitmark_poison = " + StatusBarsPlugin.Poison.SPLAT_POISON)
			&& hitmark.contains("^hitmark_venom = " + StatusBarsPlugin.Poison.SPLAT_VENOM),
			"the poison and venom splats are hitmarks 2 and 5");
		String varps = read(new File(content, "scripts/_unpack/377/all.varp"));
		int at = varps.indexOf("[sa_energy]");
		int end = at < 0 ? -1 : varps.indexOf("\n[", at + 1);
		check(at >= 0 && varps.substring(at, end < 0 ? varps.length() : end).contains("transmit=yes"),
			"all.varp sends sa_energy");
		int p = varps.indexOf("[poison]");
		int pEnd = p < 0 ? -1 : varps.indexOf("\n[", p + 1);
		check(p >= 0 && !varps.substring(p, pEnd < 0 ? varps.length() : pEnd).contains("transmit=yes"),
			"...and still does not send poison, which is why the bar reads splats (if this fails, read the varp instead)");
	}

	/** Engine-TS VarPlayerType.decode, enough to name each varp and say whether it is sent. */
	static void readVarps(byte[] d, String[] names, boolean[] transmit) {
		int n = (d[0] & 0xFF) << 8 | d[1] & 0xFF;
		int p = 2;
		for (int i = 0; i < n && i < names.length; i++) {
			while (true) {
				int code = d[p++] & 0xFF;
				if (code == 0) {
					break;
				} else if (code == 1 || code == 2) {
					p++;
				} else if (code == 4) {
					// protect=no
				} else if (code == 5) {
					p += 2;
				} else if (code == 6) {
					transmit[i] = true;
				} else if (code == 250) {
					int e = p;
					while (d[e] != 10) {
						e++;
					}
					names[i] = new String(d, p, e - p, StandardCharsets.ISO_8859_1);
					p = e + 1;
				} else {
					throw new IllegalStateException("varp " + i + ": unknown code " + code);
				}
			}
		}
	}

	static int count(String text, String what) {
		int n = 0;
		for (int i = text.indexOf(what); i >= 0; i = text.indexOf(what, i + 1)) {
			n++;
		}
		return n;
	}

	static String read(File file) {
		try {
			return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
		} catch (Exception error) {
			return "";
		}
	}
}
