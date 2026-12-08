/*
 * Headless test for batch B: RuneLite's Virtual Levels, XP Globes, Prayer, Rune Pouch and Inventory
 * Viewer.
 *
 * WHAT THIS GUARDS. Each of these shows a number or a ring a player reads at a glance, and each way
 * it goes wrong still looks right:
 * <ul>
 * <li>a virtual level one off, a skills tab whose hover stops at 99, a total that counts the two
 *     spare skill slots, or a quest gate that suddenly sees level 105 because the hook reached past
 *     the skills tab;</li>
 * <li>a globe for a boost, a sixth globe that pushes out the wrong one, a ring that runs the wrong
 *     way round;</li>
 * <li>a prayer-time estimate built on Old School's drain rates rather than this game's, a dose ring
 *     that says "drink" when a dose would be wasted, a prayer read off the wrong varp;</li>
 * <li>runes read from the wrong inventory, a bar in the wrong colour;</li>
 * <li>an inventory panel that will not hide.</li>
 * </ul>
 * So the sums are checked on their own, the plugins are run in a real Client against its own
 * client-script ops, varps and inventories, and the tables are checked against the content they
 * were read from (section 8).
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jagex2.client.Client;
import jagex2.client.StatusOrbs;
import jagex2.client.plugin.ItemSlot;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.Sprite;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix32;
import jagex2.graphics.PixFont;

public class PluginsBTest {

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

	public static void main(String[] args) throws Exception {
		System.out.println("1. virtual levels: the sums");
		virtualSums();
		System.out.println();
		System.out.println("2. drawing: circles, arcs, scaled and trimmed sprites");
		drawing();
		System.out.println();
		System.out.println("3. the prayer sums");
		prayerSums();
		System.out.println();
		System.out.println("4. the rune pouch and inventory viewer sums");
		pouchSums();
		System.out.println();
		System.out.println("5. in a client");
		inAClient();
		System.out.println();
		System.out.println("6. against the content");
		content();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		System.exit(0);
	}

	/** levelXp[n] is the experience to BE level n, 1 to 126, from the client's own formula. */
	static int[] table() {
		int[] t = new int[VirtualLevelsPlugin.MAX_VIRTUAL_LEVEL + 1];
		for (int level = 1; level < t.length; level++) {
			t[level] = Client.experienceForLevel(level);
		}
		return t;
	}

	// ------------------------------------------------------------------ 1

	static void virtualSums() {
		check(Client.experienceForLevel(1) == 0 && Client.experienceForLevel(2) == 83 && Client.experienceForLevel(99) == 13034431,
			"experienceForLevel: 1 is 0, 2 is 83, 99 is 13,034,431 - the client's table");
		check(Client.experienceForLevel(100) == 14391160, "100 is 14,391,160 (" + Client.experienceForLevel(100) + ")");
		check(Client.experienceForLevel(105) == 23611006 && Client.experienceForLevel(106) == 26068632,
			"past the table, the same formula: 105 is 23,611,006 and 106 is 26,068,632");
		check(Client.experienceForLevel(126) == 188884740, "126 is 188,884,740 (" + Client.experienceForLevel(126) + ")");
		check(Client.experienceForLevel(101) == SkillsPlugin.continuedExperience(101)
			&& Client.experienceForLevel(126) == SkillsPlugin.continuedExperience(126),
			"...and it agrees with the Skills plugin's continued table");
		int[] t = table();
		check(VirtualLevelsPlugin.levelFor(t, 0) == 1 && VirtualLevelsPlugin.levelFor(t, 82) == 1 && VirtualLevelsPlugin.levelFor(t, 83) == 2,
			"0 and 82 experience are level 1, 83 is 2");
		check(VirtualLevelsPlugin.levelFor(t, 13034431) == 99 && VirtualLevelsPlugin.levelFor(t, 14391159) == 99,
			"13,034,431 is 99, and one short of 100 still is");
		check(VirtualLevelsPlugin.levelFor(t, 14391160) == 100, "14,391,160 is virtual level 100");
		check(VirtualLevelsPlugin.levelFor(t, 25000000) == 105, "25M is 105 (" + VirtualLevelsPlugin.levelFor(t, 25000000) + ")");
		check(VirtualLevelsPlugin.levelFor(t, 200000000) == 126 && VirtualLevelsPlugin.levelFor(t, 188884740) == 126,
			"200M is 126, and 126 is the top");
		check(VirtualLevelsPlugin.shownLevel(99, 105) == 105 && VirtualLevelsPlugin.shownLevel(99, 50) == 99,
			"the tab shows the virtual level, never less than the server's");
		check(VirtualLevelsPlugin.counted("attack") && !VirtualLevelsPlugin.counted("-unused-") && !VirtualLevelsPlugin.counted(""),
			"the two spare skill slots are not skills");
		String message = VirtualLevelsPlugin.levelUpMessage("Attack", 100);
		check(message.equals("Congratulations, your Attack has reached virtual level 100."), "the level-up line: \"" + message + "\"");
		check(!ScreenshotRules.LEVEL_UP.matcher(message).find(),
			"...which the Screenshot plugin never takes for the server's own level-up");
	}

	// ------------------------------------------------------------------ 2

	/** Block glyphs, so text draws something wherever there are no real fonts. */
	static final class BlockFont extends PixFont {

		BlockFont() {
			this.height = 10;
			for (int c = 32; c < 127; c++) {
				byte[] mask = new byte[4 * 7];
				java.util.Arrays.fill(mask, (byte) 1);
				this.charMask[c] = mask;
				this.charMaskWidth[c] = 4;
				this.charMaskHeight[c] = 7;
				this.charOffsetY[c] = 3;
				this.charAdvance[c] = 5;
			}
		}
	}

	static final int CLEAR = 0x123456;

	/** An overlay's graphics on a fresh width x height raster filled with CLEAR. */
	static OverlayGraphics graphics(int[] pixels, int width, int height) throws Exception {
		java.util.Arrays.fill(pixels, CLEAR);
		Pix2D.bind(width, height, pixels);
		java.lang.reflect.Constructor<OverlayGraphics> k = OverlayGraphics.class
			.getDeclaredConstructor(PixFont.class, PixFont.class, PixFont.class);
		k.setAccessible(true);
		PixFont font = new BlockFont();
		OverlayGraphics g = k.newInstance(font, font, font);
		for (java.lang.reflect.Method m : OverlayGraphics.class.getDeclaredMethods()) {
			if (m.getName().equals("reset") && m.getParameterTypes().length == 6) {
				m.setAccessible(true);
				m.invoke(g, width, height, null, null, 0, 0);
			}
		}
		return g;
	}

	static Sprite sprite(Pix32 image) throws Exception {
		java.lang.reflect.Constructor<Sprite> k = Sprite.class.getDeclaredConstructor(Pix32.class);
		k.setAccessible(true);
		return k.newInstance(image);
	}

	static int count(int[] pixels, int colour) {
		int n = 0;
		for (int p : pixels) {
			if ((p & 0xFFFFFF) == colour) {
				n++;
			}
		}
		return n;
	}

	static void drawing() throws Exception {
		int[] px = new int[60 * 60];
		OverlayGraphics g = graphics(px, 60, 60);
		g.fillCircle(10, 10, 20, 0xFF0000, 255);
		check(px[20 * 60 + 20] == 0xFF0000 && px[11 * 60 + 11] == CLEAR && px[10 * 60 + 20] == 0xFF0000,
			"fillCircle: the middle and the top edge's middle are in, the box's corner is not");
		int area = count(px, 0xFF0000);
		check(Math.abs(area - Math.PI * 100) < 20, "...and it is a circle's area, about 314 pixels (" + area + ")");
		g = graphics(px, 60, 60);
		g.fillCircle(10, 10, 20, 0xFFFFFF, 127);
		int half = px[20 * 60 + 20] & 0xFF;
		check(half > (0x56 + 0xFF) / 2 - 8 && half < (0x56 + 0xFF) / 2 + 8, "fillCircle at 127: half the colour over what was there");

		// The arc: a quarter from twelve o'clock clockwise, as an XP globe's 25% is drawn.
		g = graphics(px, 60, 60);
		g.arc(10, 10, 40, 90, -90, 2, 0x00FF00, 255);
		check(px[10 * 60 + 31] == 0x00FF00, "arc 90, -90: twelve o'clock is lit");
		check(px[29 * 60 + 49] == 0x00FF00 && px[31 * 60 + 49] == CLEAR, "...down to three o'clock, and not a pixel past it");
		check(px[49 * 60 + 30] == CLEAR && px[30 * 60 + 10] == CLEAR, "...but not six or nine: it runs clockwise, not round the other way");
		check(px[30 * 60 + 30] == CLEAR, "...and it is a ring, not a wedge");
		g = graphics(px, 60, 60);
		g.arc(10, 10, 40, 0, 360, 5, 0x0000FF, 255);
		check(px[10 * 60 + 30] == 0x0000FF && px[30 * 60 + 10] == 0x0000FF && px[49 * 60 + 30] == 0x0000FF && px[30 * 60 + 49] == 0x0000FF,
			"a 360 is the whole ring");
		int thick = 0;
		for (int y = 0; y < 30; y++) {
			thick += px[y * 60 + 30] == 0x0000FF ? 1 : 0;
		}
		check(thick >= 4 && thick <= 6, "...stroked 5 wide across the line (" + thick + ")");

		Pix32 two = new Pix32(2, 2);
		two.pixels[0] = 0xAA0000;
		two.pixels[1] = 0x00AA00;
		two.pixels[2] = 0x0000AA;
		two.pixels[3] = 0;
		g = graphics(px, 60, 60);
		g.spriteScaled(5, 5, sprite(two), 4, 4);
		check(px[5 * 60 + 5] == 0xAA0000 && px[6 * 60 + 6] == 0xAA0000 && px[5 * 60 + 7] == 0x00AA00 && px[8 * 60 + 5] == 0x0000AA,
			"spriteScaled: 2x2 drawn at 4x4, each pixel a 2x2 block");
		check(px[8 * 60 + 8] == CLEAR, "...and a transparent pixel stays transparent");

		Pix32 icon = new Pix32(32, 32);
		for (int y = 7; y <= 24; y++) {
			for (int x = 9; x <= 20; x++) {
				icon.pixels[y * 32 + x] = 0x445566;
			}
		}
		Sprite cut = sprite(icon).trimmed();
		check(cut.width() == 12 && cut.height() == 18, "trimmed: a 32x32 icon cut to its drawn 12x18 (" + cut.width() + "x" + cut.height() + ")");
		Sprite empty = sprite(new Pix32(4, 4));
		check(empty.trimmed() == empty, "...and a blank one is left alone");
	}

	// ------------------------------------------------------------------ 3

	static void prayerSums() {
		check(PrayerPlugin.PRAYERS.length == 26, "26 prayers, this game's tab (" + PrayerPlugin.PRAYERS.length + ")");
		// The worked example: 43 points, Piety alone (24), no bonus - 43 x 0.6 x 60/24 = 64.5s.
		check(Math.abs(PrayerPlugin.secondsLeft(43, 0, 24) - 64.5) < 1e-9, "43 points under Piety alone: 64.5 seconds");
		check(Math.abs(PrayerPlugin.secondsLeft(10, 10, 3) - 10 * 0.6 * 80 / 3) < 1e-9, "a bonus of 10 is a resistance of 80");
		check(PrayerPlugin.secondsLeft(50, 0, 0) == -1, "nothing on: no estimate");
		check(PrayerPlugin.formatTime(-1, false).equals("N/A"), "-1 reads N/A");
		check(PrayerPlugin.formatTime(64.5, false).equals("1:04"), "64.5s reads 1:04 (" + PrayerPlugin.formatTime(64.5, false) + ")");
		check(PrayerPlugin.formatTime(3909, false).equals("1:05:09"), "3909s reads 1:05:09");
		check(PrayerPlugin.formatTime(599, true).equals("9:59") && PrayerPlugin.formatTime(600, true).equals("10m")
			&& PrayerPlugin.formatTime(3909, true).equals("65m"), "on the orb: 9:59, then whole minutes from ten - 10m, 65m");
		check(PrayerPlugin.restoreOf(2434, 70) == 7 + 70 / 4, "a prayer potion at 70 Prayer gives back 7 + 25% = 24 ("
			+ PrayerPlugin.restoreOf(2434, 70) + ")");
		check(PrayerPlugin.restoreOf(3024, 99) == 8 + 99 / 4, "a super restore at 99 gives back 8 + 25% = 32 ("
			+ PrayerPlugin.restoreOf(3024, 99) + ")");
		check(PrayerPlugin.restoreOf(385, 99) == 0, "a shark restores no Prayer");
		check(PrayerPlugin.barFill(35, 70) == 15 && PrayerPlugin.barFill(70, 70) == 30 && PrayerPlugin.barFill(80, 70) == 30
			&& PrayerPlugin.barFill(1, 99) == 1 && PrayerPlugin.barFill(5, 0) == 0,
			"the bar: half full at half, never past 30, a single point shows");
		check(PrayerPlugin.darken(0x00FFFF) == 0x005B5B, "the dose ring darkens to 36%, rounded down (" + Integer.toHexString(PrayerPlugin.darken(0x00FFFF)) + ")");
		check(PrayerPlugin.lerp(0x000000, 0xFFFFFF, 0.5) == 0x808080 && PrayerPlugin.lerp(0x00FFFF, 0x005C5C, 0) == 0x00FFFF,
			"lerp: halfway is halfway, 0 is the start");
	}

	// ------------------------------------------------------------------ 4

	static void pouchSums() {
		check(RunePouchPlugin.formatNumber(999).equals("999") && RunePouchPlugin.formatNumber(1000).equals("1K")
			&& RunePouchPlugin.formatNumber(12345).equals("12K"), "counts: 999, 1K, 12K");
		check(RunePouchPlugin.barHeight(50) == 0 && RunePouchPlugin.barHeight(500) == 5 && RunePouchPlugin.barHeight(2000) == 2
			&& RunePouchPlugin.barHeight(16000) == 10, "the bar: hundreds under a thousand, thousands up to ten");
		check(RunePouchPlugin.barColour(999) == 0xFF0000 && RunePouchPlugin.barColour(1000) == 0x00FF00, "red under a thousand, green from it");
		check(RunePouchPlugin.isPouch(8370) && RunePouchPlugin.isPouch(8371) && !RunePouchPlugin.isPouch(8369), "both pouches, and nothing else");
		check(InventoryViewerPlugin.panelWidth() == 4 * 2 + 4 * 36 + 3 * 6 && InventoryViewerPlugin.panelHeight() == 4 * 2 + 7 * 32 + 6 * 4,
			"the viewer's panel: four 36-wide cells, seven 32-tall rows, RuneLite's gaps and border");
		check(InventoryViewerPlugin.cellX(100, 5) == 100 + 4 + 42 && InventoryViewerPlugin.cellY(200, 5) == 200 + 4 + 36,
			"slot 5 is the second row's second cell");
	}

	// ------------------------------------------------------------------ 5

	static Client client;
	static PluginManager manager;

	static Component com(int id, int type, int layer) {
		Component c = new Component();
		c.id = id;
		c.type = type;
		c.layer = layer;
		Component.types[id] = c;
		Component.data[id] = new byte[0];
		return c;
	}

	static Component inv(int id, int slots) {
		Component c = com(id, 2, id);
		c.invSlotObjId = new int[slots];
		c.invSlotObjCount = new int[slots];
		return c;
	}

	static void put(Component c, int slot, int obj, int count) {
		c.invSlotObjId[slot] = obj < 0 ? 0 : obj + 1;
		c.invSlotObjCount[slot] = obj < 0 ? 0 : count;
	}

	static PluginManager.Entry entry(String key) {
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals(key)) {
				return e;
			}
		}
		return null;
	}

	static Object plugin(PluginManager.Entry entry) throws Exception {
		java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
		field.setAccessible(true);
		return field.get(entry);
	}

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		Component.types = new Component[40000];
		Component.data = new byte[40000][];
		manager = new PluginManager(client, null, null, null);
		client.plugins = manager;
		manager.reload();
		Map<String, Boolean> startedOn = new HashMap<String, Boolean>();
		for (PluginManager.Entry e : manager.getPlugins()) {
			startedOn.put(e.key, e.isEnabled());
			if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
		String[] keys = { "virtual-levels", "xp-globes", "prayer", "rune-pouch", "inventory-viewer" };
		boolean all = true;
		for (String key : keys) {
			all &= entry(key) != null;
		}
		check(all, "all five are built in");
		if (!all) {
			return;
		}
		check(!startedOn.get("virtual-levels") && !startedOn.get("xp-globes") && !startedOn.get("prayer")
			&& !startedOn.get("inventory-viewer"), "virtual levels, XP globes, prayer and the inventory viewer start off");
		check(startedOn.get("rune-pouch"), "the rune pouch starts on, as RuneLite's does");

		virtualInClient();
		globesInClient();
		prayerInClient();
		pouchInClient();
		viewerInClient();
		Client.localPlayer = null;
	}

	/** A component on the stats tab (3917) that runs one script. */
	static Component statsText(int id, int[] script) {
		Component c = com(id, 4, STATS);
		c.scripts = new int[][] { script };
		return c;
	}

	static final int STATS = 3917;

	static void virtualInClient() throws Exception {
		System.out.println("  -- virtual levels");
		com(STATS, 0, STATS);
		client.tabInterfaceId[1] = STATS;
		for (int s = 0; s < client.skillBaseLevel.length; s++) {
			client.skillBaseLevel[s] = 1;
			client.skillLevel[s] = 1;
			client.skillExperience[s] = 0;
		}
		client.skillBaseLevel[0] = 99;
		client.skillLevel[0] = 99;
		client.skillExperience[0] = 25000000;
		client.skillBaseLevel[2] = 99;
		client.skillLevel[2] = 99;
		client.skillExperience[2] = 13100000;
		Component base = statsText(4000, new int[] { 2, 0, 0 });
		Component next = statsText(4001, new int[] { 6, 0, 0 });
		Component total = statsText(4002, new int[] { 9, 0 });
		Component tooltip = statsText(4042, new int[] { 2, 0, 0 });
		tooltip.scriptComparator = new int[] { 2 };
		tooltip.scriptOperand = new int[] { 99 };
		// A component of another interface - a quest journal, say - reading the same level.
		com(5000, 0, 5000);
		Component elsewhere = com(5001, 4, 5000);
		elsewhere.scripts = new int[][] { { 2, 0, 0 } };
		Component elsewhereGate = com(5002, 4, 5000);
		elsewhereGate.scripts = new int[][] { { 2, 0, 0 } };
		elsewhereGate.scriptComparator = new int[] { 2 };
		elsewhereGate.scriptOperand = new int[] { 99 };
		int realTotal = 99 + 99 + 21;

		check(client.executeClientScript(0, base) == 99 && client.executeClientScript(0, next) == 14391160,
			"switched off: Attack reads 99 and its next level is 100's 14,391,160");
		check(client.executeClientScript(0, total) == realTotal && !client.executeInterfaceScript(tooltip),
			"...the total is " + realTotal + " and the hover's below-99 test is false");

		PluginManager.Entry entry = entry("virtual-levels");
		manager.setEnabled(entry, true);
		VirtualLevelsPlugin p = (VirtualLevelsPlugin) plugin(entry);
		check(client.executeClientScript(0, base) == 105, "on: 25M Attack reads 105 on the skills tab (" + client.executeClientScript(0, base) + ")");
		check(client.executeClientScript(0, next) == 26068632, "...and its next level is 106's 26,068,632 (" + client.executeClientScript(0, next) + ")");
		check(client.executeInterfaceScript(tooltip), "...so the hover's below-99 test is now below 126, and says when the next level is");
		check(client.executeClientScript(0, total) == realTotal + 6, "the total counts 105 for Attack: " + (realTotal + 6)
			+ " (" + client.executeClientScript(0, total) + ")");
		check(client.executeClientScript(0, elsewhere) == 99 && !client.executeInterfaceScript(elsewhereGate),
			"another interface reading Attack still sees 99 - nothing gated on a level is fooled");
		client.tabInterfaceId[1] = 6000;
		check(client.executeClientScript(0, base) == 99, "and the stats interface when it is not the skills tab's: 99");
		client.tabInterfaceId[1] = STATS;
		p.virtualTotalLevel = false;
		check(client.executeClientScript(0, total) == realTotal && client.executeClientScript(0, base) == 105,
			"Virtual total level off: the real total, with the skill still at 105");
		p.virtualTotalLevel = true;
		client.skillExperience[0] = 200000000;
		client.skillBaseLevel[3] = 99;
		client.skillExperience[3] = 13034431;
		check(client.executeClientScript(0, base) == 126 && client.executeInterfaceScript(tooltip) == false,
			"200M is 126, the top: no next level to show");
		check(client.executeClientScript(0, total) == realTotal + 98 + 27, "a skill at plain 99 adds nothing to the total");
		client.skillBaseLevel[3] = 1;
		client.skillExperience[3] = 0;

		// The chat line at a new virtual level.
		client.skillExperience[0] = 25000000;
		manager.onStatChanged(0, 99, 25000000, 0);
		manager.onStatChanged(0, 99, 25500000, 500000);
		check(client.messageText[0] == null || !client.messageText[0].contains("virtual level"),
			"experience within 105: nothing said");
		manager.onStatChanged(0, 99, 26068632, 568632);
		check("Congratulations, your Attack has reached virtual level 106.".equals(client.messageText[0]),
			"reaching 106: \"" + client.messageText[0] + "\"");
		manager.onStatChanged(2, 99, 13200000, 100000);
		check(client.messageText[0].contains("Attack") && client.messageText[0].contains("106"), "a gain inside 99 says nothing");
		p.virtualLevelUpMessages = false;
		manager.onStatChanged(0, 99, 29000000, 2931368);
		check(client.messageText[0].contains("106"), "Virtual level-up messages off: 107 (29M) is not announced");
		p.virtualLevelUpMessages = true;

		manager.setEnabled(entry, false);
		check(client.executeClientScript(0, base) == 99 && client.executeClientScript(0, total) == realTotal,
			"switched off: the server's numbers again");
	}

	/** A clock the test moves. */
	static final class TestClock implements XpTracker.Clock {

		long now = 1000000L;

		public long now() {
			return this.now;
		}
	}

	static void globesInClient() throws Exception {
		System.out.println("  -- XP globes");
		for (int s = 0; s < client.skillBaseLevel.length; s++) {
			client.skillBaseLevel[s] = 9;
			client.skillLevel[s] = 9;
			client.skillExperience[s] = 1000;
		}
		PluginManager.Entry entry = entry("xp-globes");
		manager.setEnabled(entry, true);
		XpGlobesPlugin p = (XpGlobesPlugin) plugin(entry);
		TestClock clock = new TestClock();
		p.clock = clock;
		check(p.globes.isEmpty(), "turned on: no globes");
		manager.onStatChanged(0, 9, 1100, 100);
		check(p.globes.size() == 1 && p.globes.get(0).skill == 0 && p.globes.get(0).currentXp == 1100,
			"100 Attack experience: an Attack globe");
		manager.onStatChanged(0, 12, 1100, 0);
		check(p.globes.size() == 1, "a boost (the level moved, the experience did not): nothing new");
		clock.now += 1000;
		manager.onStatChanged(6, 9, 1050, 50);
		clock.now += 1000;
		manager.onStatChanged(2, 9, 1050, 50);
		check(p.globes.size() == 3 && p.globes.get(0).skill == 0 && p.globes.get(1).skill == 2 && p.globes.get(2).skill == 6,
			"three globes, in skill order: Attack, Strength, Magic");
		for (int s = 7; s <= 9; s++) {
			clock.now += 1000;
			manager.onStatChanged(s, 9, 1050, 50);
		}
		check(p.globes.size() == XpGlobesPlugin.MAXIMUM_SHOWN_GLOBES, "never more than five");
		boolean attackGone = true;
		for (XpGlobesPlugin.Globe g : p.globes) {
			attackGone &= g.skill != 0;
		}
		check(attackGone, "...the oldest (Attack) went for the sixth");

		XpGlobesPlugin.Globe magic = null;
		for (XpGlobesPlugin.Globe g : p.globes) {
			if (g.skill == 6) {
				magic = g;
			}
		}
		List<String[]> lines = p.tooltipLines(magic, clock.now);
		check(lines.size() >= 3 && lines.get(0)[0].equals("Magic") && lines.get(0)[1].equals("9")
			&& lines.get(1)[0].equals("Current XP:") && lines.get(1)[1].equals("1,050"),
			"the tooltip: Magic 9, Current XP 1,050");
		boolean left = false;
		for (String[] line : lines) {
			left |= line[0].equals("XP left:") && line[1].equals("104");
		}
		check(left, "...and 104 XP left to 10 (1,154)");
		p.showXpLeft = false;
		left = false;
		for (String[] line : p.tooltipLines(magic, clock.now)) {
			left |= line[0].equals("XP left:");
		}
		check(!left, "Show XP left off: no such line");
		p.showXpLeft = true;
		check((int) XpGlobesPlugin.progress(969, 1050, 1154) == 43, "the ring: 1,050 between 969 and 1,154 is 43%");
		check(XpGlobesPlugin.progress(100, 100, 100) == 100.0, "a goal already met is a full ring");

		clock.now += 11000;
		manager.onClientTick(100);
		check(p.globes.isEmpty(), "ten seconds on: every globe has gone");
		manager.onStatChanged(6, 12, 1050, 0);
		check(p.globes.isEmpty(), "a boost to Magic after that (no experience) brings no globe back");

		client.skillBaseLevel[10] = 99;
		client.skillExperience[10] = 25000000;
		p.hideMaxed = true;
		manager.onStatChanged(10, 99, 25000000, 0);
		manager.onStatChanged(10, 99, 25000100, 100);
		check(p.globes.isEmpty(), "Hide maxed skills: a 99 gets no globe");
		p.hideMaxed = false;
		p.showVirtualLevel = true;
		manager.onStatChanged(10, 99, 25000200, 100);
		check(p.globes.size() == 1 && p.globes.get(0).currentLevel == 105, "Show virtual level: the globe says 105 ("
			+ (p.globes.isEmpty() ? "none" : String.valueOf(p.globes.get(0).currentLevel)) + ")");
		p.showVirtualLevel = false;

		// Drawn: an Attack globe at 1,050 of level 9's 969 to 1,154 is 43% round, from twelve o'clock
		// clockwise. (The tracker has Attack at 1,100, still level 9, so that is the goal it gives.)
		p.globes.clear();
		p.globes.add(new XpGlobesPlugin.Globe(0, 1050, 9, clock.now));
		int[] px = new int[512 * 334];
		OverlayGraphics graphics = graphics(px, 512, 334);
		client.mouseX = -1;
		client.mouseY = -1;
		p.renderGlobes(graphics);
		int size = p.orbSize();
		int offset = p.arcOffset();
		int x0 = (512 - (size + offset)) / 2 + offset;
		int y0 = XpGlobesPlugin.TOP + offset;
		int cx = x0 + size / 2;
		int cy = y0 + size / 2;
		int colour = XpTrackerPlugin.colour("attack");
		check((px[y0 * 512 + cx] & 0xFFFFFF) == colour, "the globe's ring is lit at twelve o'clock in Attack's colour");
		check((px[cy * 512 + x0 + size - 1] & 0xFFFFFF) == colour || (px[(cy + 1) * 512 + x0 + size - 1] & 0xFFFFFF) == colour,
			"...and at three o'clock (43% is past a quarter)");
		check((px[cy * 512 + x0] & 0xFFFFFF) == 0x000000, "...but nine o'clock is the black outline: it runs clockwise");
		check(px[cy * 512 + cx] != CLEAR, "the disc behind it is drawn");
		check(px[2 * 512 + 2] == CLEAR, "and nothing in the corner");
		manager.setEnabled(entry, false);
	}

	static void prayerInClient() throws Exception {
		System.out.println("  -- prayer");
		Component bag = inv(ItemSlot.INVENTORY, 28);
		Component worn = inv(ItemSlot.WORN, 14);
		put(bag, 0, 2434, 1);
		put(worn, 2, 1718, 1);
		put(worn, 4, 544, 1);
		client.skillBaseLevel[5] = 70;
		client.skillLevel[5] = 40;
		client.varps[83] = 1;
		client.varps[1216] = 1;
		PluginManager.Entry entry = entry("prayer");
		manager.setEnabled(entry, true);
		PrayerPlugin p = (PrayerPlugin) plugin(entry);
		TestClock clock = new TestClock();
		p.clock = clock;
		manager.onGameTick();
		check(p.prayersActive, "Thick Skin (varp 83) and Piety (varp 1216) on: praying");
		check(p.drainEffect() == 27, "their drain is 3 + 24 = 27 (" + p.drainEffect() + ")");
		check(p.prayerBonus == 13, "a blessed star and a monk's robe top: prayer bonus 8 + 5 = 13 (" + p.prayerBonus + ")");
		check(p.restoreAmount == 24, "a prayer potion in the bag at 70 Prayer: 24 a dose (" + p.restoreAmount + ")");
		String left = p.estimatedTimeRemaining(false);
		check(left.equals("1:16"), "40 points at 27 with a resistance of 86: 1:16 left (" + left + ")");
		check(p.doseRingColour(clock.now) >= 0, "30 points down and a dose gives 24: the ring is on");
		client.skillLevel[5] = 50;
		check(p.doseRingColour(clock.now) == -1, "20 down: a dose would waste some, no ring");
		client.skillLevel[5] = 40;
		p.showPrayerDoseIndicator = false;
		check(p.doseRingColour(clock.now) == -1, "Show prayer dose indicator off: no ring");
		p.showPrayerDoseIndicator = true;
		put(bag, 0, -1, 0);
		manager.onGameTick();
		check(p.restoreAmount == 0 && p.doseRingColour(clock.now) == -1, "no potion in the bag: no ring");
		put(bag, 0, 3024, 1);
		manager.onGameTick();
		check(p.restoreAmount == 8 + 70 / 4, "a super restore counts too: 25 a dose (" + p.restoreAmount + ")");

		p.replaceOrbText = true;
		manager.onClientTick(200);
		check("1:16".equals(StatusOrbs.textOverride(PluginContext.ORB_PRAYER)), "Show time left: the orb says 1:16 ("
			+ StatusOrbs.textOverride(PluginContext.ORB_PRAYER) + ")");
		String[] tip = p.orbTooltip();
		check(tip[0].equals("Prayer points remaining: 40") && tip[1].equals("Prayer Bonus: 13"),
			"...and the orb's tooltip says the points instead, then the bonus");
		p.replaceOrbText = false;
		manager.onClientTick(201);
		check(StatusOrbs.textOverride(PluginContext.ORB_PRAYER) == null, "off again: the orb's number is back");
		check(p.orbTooltip()[0].equals("Time Remaining: 1:16"), "the tooltip: Time Remaining: 1:16");

		p.prayerFlickLocation = PrayerPlugin.FLICK_ORB;
		clock.now = p.startOfLastTick + 300;
		manager.onClientTick(202);
		double across = StatusOrbs.markerAcross(PluginContext.ORB_PRAYER);
		check(Math.abs(across - 0.5) < 0.01, "the flick line, half a tick in, is half way across the orb (" + across + ")");
		p.prayerFlickLocation = PrayerPlugin.FLICK_BAR;
		manager.onClientTick(203);
		check(StatusOrbs.markerAcross(PluginContext.ORB_PRAYER) < 0, "Pray flick location on the bar only: none on the orb");
		p.prayerFlickLocation = PrayerPlugin.FLICK_NONE;

		p.prayerIndicator = true;
		client.varps[95] = 1;
		manager.onGameTick();
		check(p.counters[0] != null && p.counters[25] != null, "Boost indicator: a box for Thick Skin and for Piety");
		check(p.counters[16] == null, "...but not for Protect from Magic (an overhead) until asked");
		p.prayerIndicatorOverheads = true;
		manager.onGameTick();
		check(p.counters[16] != null, "Overhead indicator: Protect from Magic gets one");
		client.varps[83] = 0;
		manager.onGameTick();
		check(p.counters[0] == null, "Thick Skin off: its box goes");
		p.prayerIndicator = false;
		manager.onGameTick();
		check(p.counters[25] == null && p.counters[16] == null, "Boost indicator off: every box goes");

		check(!p.barShown(), "no local player in the scene yet: no prayer bar");
		client.localPid = 5;
		check(p.barShown(), "praying, in the scene: the prayer bar");
		p.hideIfOutOfCombat = true;
		check(!p.barShown(), "Hide bar while out-of-combat, out of combat: none");
		Client.localPlayer.field1142 = Client.loopCycle + 100;
		check(p.barShown(), "...in combat: shown");
		p.hideIfOutOfCombat = false;
		Client.localPlayer.field1142 = -1000;
		client.varps[1216] = 0;
		client.varps[95] = 0;
		manager.onGameTick();
		check(!p.prayersActive && p.estimatedTimeRemaining(false).equals("N/A"), "everything off: N/A");
		check(!p.barShown(), "...and Hide bar while prayer is inactive hides the bar");
		p.hideIfNotPraying = false;
		manager.onGameTick();
		check(p.barShown(), "with that off, the bar stays");
		client.localPid = -1;

		p.replaceOrbText = true;
		p.prayerFlickLocation = PrayerPlugin.FLICK_ORB;
		p.prayerFlickAlwaysOn = true;
		client.varps[83] = 1;
		manager.onGameTick();
		manager.onClientTick(204);
		manager.setEnabled(entry, false);
		check(StatusOrbs.textOverride(PluginContext.ORB_PRAYER) == null && StatusOrbs.markerAcross(PluginContext.ORB_PRAYER) < 0,
			"switched off: the orb's words and flick line are taken away");
		client.varps[83] = 0;
		put(worn, 2, -1, 0);
		put(worn, 4, -1, 0);
	}

	static void pouchInClient() throws Exception {
		System.out.println("  -- rune pouch");
		PluginManager.Entry entry = entry("rune-pouch");
		manager.setEnabled(entry, true);
		RunePouchPlugin p = (RunePouchPlugin) plugin(entry);
		check(p.runes().isEmpty(), "no mirror sent (no pouch carried): no runes");
		Component mirror = inv(RunePouchPlugin.POUCH_MIRROR, 4);
		put(mirror, 0, 556, 1000);
		put(mirror, 2, 554, 250);
		List<RunePouchPlugin.Rune> runes = p.runes();
		check(runes.size() == 2 && runes.get(0).objId == 556 && runes.get(0).amount == 1000 && runes.get(1).objId == 554
			&& runes.get(1).amount == 250, "rune_pouch_mirror:runes read: 1,000 air and 250 fire, the empty slot left out");
		check(p.tooltipLines().size() == 2 && p.tooltipLines().get(0).startsWith("1000 @yel@"), "the tooltip: \"1000 @yel@<name>\" a line");

		int[] px = new int[100 * 100];
		OverlayGraphics g = graphics(px, 100, 100);
		p.renderItem(g, new ItemSlot(ItemSlot.INVENTORY, 0, RunePouchPlugin.RUNE_POUCH, 1, 20, 20));
		check(count(px, 0xFFFF00) > 20, "on the pouch: the counts in yellow");
		g = graphics(px, 100, 100);
		p.renderItem(g, new ItemSlot(ItemSlot.INVENTORY, 0, 8369, 1, 20, 20));
		check(count(px, CLEAR) == px.length, "on anything else: nothing");
		p.fontColor = "00FF00";
		g = graphics(px, 100, 100);
		p.renderItem(g, new ItemSlot(ItemSlot.INVENTORY, 0, RunePouchPlugin.DIVINE_RUNE_POUCH, 1, 20, 20));
		check(count(px, 0x00FF00) > 20 && count(px, 0xFFFF00) == 0, "Font color green: the divine pouch's counts in green");
		p.fontColor = "FFFF00";
		p.runePouchOverlayMode = RunePouchPlugin.MODE_MOUSE_HOVER;
		g = graphics(px, 100, 100);
		p.renderItem(g, new ItemSlot(ItemSlot.INVENTORY, 0, RunePouchPlugin.RUNE_POUCH, 1, 20, 20));
		check(count(px, CLEAR) == px.length && p.showsTooltip(), "Display mode Mouse hover: nothing on the item, the tooltip only");
		p.runePouchOverlayMode = RunePouchPlugin.MODE_INVENTORY;
		check(p.showsOnItem() && !p.showsTooltip(), "Display mode Inventory: on the item, no tooltip");
		p.runePouchOverlayMode = RunePouchPlugin.MODE_BOTH;

		put(mirror, 1, 555, 2000);
		put(mirror, 3, 557, 50);
		g = graphics(px, 100, 100);
		p.renderItem(g, new ItemSlot(ItemSlot.INVENTORY, 0, RunePouchPlugin.RUNE_POUCH, 1, 20, 20));
		check(count(px, 0x00FF00) == 2 * (1 + 2) && count(px, 0xFF0000) == 2 * 2, "four kinds: the grid's bars, 2 wide - "
			+ "green 1 and 2 tall for 1,000 and 2,000, red 2 tall for 250, none for 50 ("
			+ count(px, 0x00FF00) + " green, " + count(px, 0xFF0000) + " red)");
		check(count(px, 0xFFFF00) == 0, "...and no counts in the grid");
		Component.types[RunePouchPlugin.POUCH_MIRROR] = null;
		Component.data[RunePouchPlugin.POUCH_MIRROR] = null;
		check(p.runes().isEmpty(), "the mirror stopped (the pouch banked): nothing");
		manager.setEnabled(entry, false);
	}

	static void viewerInClient() throws Exception {
		System.out.println("  -- inventory viewer");
		PluginManager.Entry entry = entry("inventory-viewer");
		manager.setEnabled(entry, true);
		InventoryViewerPlugin p = (InventoryViewerPlugin) plugin(entry);
		client.selectedTab = 5;
		check(p.shown(), "on, with the prayer tab open: shown");
		int[] px = new int[512 * 334];
		OverlayGraphics g = graphics(px, 512, 334);
		p.render(g);
		int w = InventoryViewerPlugin.panelWidth();
		int h = InventoryViewerPlugin.panelHeight();
		int inside = px[(334 - 4 - h / 2) * 512 + 512 - 4 - w / 2];
		check(inside != CLEAR && px[(334 - 2) * 512 + 510] == CLEAR && px[(334 - 4 - h - 2) * 512 + 512 - 4 - w / 2] == CLEAR,
			"its panel in the bottom right corner, " + w + "x" + h + ", 4 in from the edges");
		p.toggleKeybind = "F5";
		boolean consumed = manager.onKeyPressed(1012);
		check(consumed && !p.shown(), "F5: hidden, and the key does not go on to the chat");
		manager.onKeyPressed(1012);
		check(p.shown(), "F5 again: back");
		check(!manager.onKeyPressed('g'), "any other key: left alone");
		p.hideIfInventoryActive = true;
		check(p.shown(), "Hidden on inventory tab, on the prayer tab: shown");
		client.selectedTab = 3;
		check(!p.shown(), "...on the inventory tab: hidden");
		p.hideIfInventoryActive = false;
		check(p.shown(), "...and with it off, shown on the inventory tab too");
		p.hiddenDefault = true;
		manager.setEnabled(entry, false);
		manager.setEnabled(entry, true);
		p = (InventoryViewerPlugin) plugin(entry);
		check(!p.shown(), "Hidden by default: starts hidden");
		client.ingame = false;
		p.hidden = false;
		check(!p.shown(), "logged out: never shown");
		client.ingame = true;
		manager.setEnabled(entry, false);
	}

	// ------------------------------------------------------------------ 6

	static String read(File f) throws Exception {
		return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n");
	}

	/** name -> id from a content pack file. */
	static Map<String, Integer> pack(File content, String name) throws Exception {
		Map<String, Integer> out = new HashMap<String, Integer>();
		for (String line : read(new File(content, "pack/" + name)).split("\n")) {
			int eq = line.indexOf('=');
			if (eq > 0) {
				try {
					out.put(line.substring(eq + 1).trim(), Integer.parseInt(line.substring(0, eq).trim()));
				} catch (NumberFormatException notAnId) {
				}
			}
		}
		return out;
	}

	static void content() throws Exception {
		File content = new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
		if (!new File(content, "pack/interface.pack").exists()) {
			skip("no DeathPlateau-Content beside this repo: nothing checked against it");
			return;
		}
		Map<String, Integer> coms = pack(content, "interface.pack");
		Map<String, Integer> objs = pack(content, "obj.pack");
		Map<String, Integer> varps = pack(content, "varp.pack");

		// The rune pouch.
		check(Integer.valueOf(RunePouchPlugin.POUCH_MIRROR).equals(coms.get("rune_pouch_mirror:runes")),
			"19964 is rune_pouch_mirror:runes");
		check(Integer.valueOf(RunePouchPlugin.RUNE_POUCH).equals(objs.get("rune_pouch"))
			&& Integer.valueOf(RunePouchPlugin.DIVINE_RUNE_POUCH).equals(objs.get("divine_rune_pouch")),
			"8370 and 8371 are rune_pouch and divine_rune_pouch");
		String ui = read(new File(content, "scripts/storage_items/scripts/rune_pouch_ui.rs2"));
		check(ui.contains("inv_transmit(rune_pouch_store, rune_pouch_mirror:runes);")
			&& ui.contains("inv_stoptransmit(rune_pouch_mirror:runes);"),
			"the pouch's store is sent to the mirror, and stopped when no pouch is carried");
		String inv = read(new File(content, "scripts/storage_items/configs/storage_items.inv"));
		check(inv.contains("[rune_pouch_store]\nscope=perm\nsize=4\nstackall=yes"), "...a store of four, stacked");

		// The potions and the worn items the prayer test uses.
		check(Integer.valueOf(2434).equals(objs.get("4doseprayerrestore")) && Integer.valueOf(3024).equals(objs.get("4dose2restore"))
			&& Integer.valueOf(1718).equals(objs.get("blessedstar")) && Integer.valueOf(544).equals(objs.get("monkrobetop")),
			"2434, 3024, 1718 and 544 are a prayer potion, a super restore, a blessed star and a monk's robe top");

		// The prayers, one by one, against the tab, the varps, the drain table and the icons.
		String tab = read(new File(content, "scripts/skill_prayer/interfaces/prayer.if"));
		String enums = read(new File(content, "scripts/skill_prayer/configs/prayers.enum"));
		int heads = enums.indexOf("[prayer_headicons]");
		String drains = heads < 0 ? enums : enums.substring(0, heads);
		String headicons = heads < 0 ? "" : enums.substring(heads);
		int good = 0;
		String bad = "";
		java.util.Set<String> seen = new java.util.HashSet<String>();
		java.util.regex.Matcher m = java.util.regex.Pattern
			.compile("\\[prayer_([a-z]+)\\]\\n(?:[^\\[]*?)script1op1=pushvar,prayer(\\d+)\\n(?:[^\\[]*?)option=Activate @lre@([^\\n]+)")
			.matcher(tab);
		while (m.find()) {
			String slug = m.group(1);
			String name = m.group(3).trim();
			seen.add(name);
			PrayerPlugin.Prayer ours = null;
			for (PrayerPlugin.Prayer prayer : PrayerPlugin.PRAYERS) {
				if (prayer.name.equals(name)) {
					ours = prayer;
				}
			}
			java.util.regex.Matcher d = java.util.regex.Pattern.compile("val=\\^prayer_" + slug + ",(\\d+)").matcher(drains);
			Integer varp = varps.get("prayer" + m.group(2));
			Integer icon = coms.get("prayer:icon_" + slug);
			boolean overhead = headicons.contains("val=^prayer_" + slug + ",");
			if (ours != null && d.find() && Integer.parseInt(d.group(1)) == ours.drain && varp != null && varp == ours.varp
				&& icon != null && icon == ours.icon && overhead == ours.overhead) {
				good++;
			} else if (bad.isEmpty()) {
				bad = " - not " + name;
			}
		}
		check(good == 26 && seen.size() == 26, "every prayer on the tab is in the table with its name, varp, drain, icon and head "
			+ "icon as the content has them (" + good + " of " + seen.size() + bad + ")");
		check(drains.contains("val=^prayer_piety,24") && drains.contains("val=^prayer_thickskin,3"),
			"the drain is 2006's, not Old School's: Piety 24, Thick Skin 3");
		String equip = read(new File(content, "scripts/player/scripts/equip.rs2"));
		String prayerScript = read(new File(content, "scripts/skill_prayer/scripts/prayer.rs2"));
		check(equip.contains("%prayer_drain_resistance = add(60, multiply($prayerbonus, 2));"),
			"the resistance is 60 + 2 x prayer bonus (equip.rs2)");
		check(prayerScript.contains("settimer(prayer_drain, 5);")
			&& prayerScript.contains("%prayer_drain_counter = calc(%prayer_drain_effect * 5 + max(%prayer_drain_counter, 0));")
			&& prayerScript.contains("stat_sub(prayer, $reduce_points, 0);"),
			"every 5 ticks the counter gains 5 x the drain and pays a point per resistance: the drain a tick, as the estimate has it");

		// The skills tab.
		check(Integer.valueOf(STATS).equals(coms.get("stats")), "3917 is the stats interface");
		String stats = read(new File(content, "scripts/interfaces/stats.if"));
		check(stats.contains("script1op1=stat_base_level,attack\nscript1=lt,99\nscript2op1=stat_xp,attack\nscript3op1=stat_xp_remaining,attack"),
			"the hover is \"base level below 99\" then the next level's experience - the 99 and op 6 the plugin answers");
		check(stats.contains("script1op1=op9"), "the total is op 9");
		String tabs = read(new File(content, "scripts/general/configs/tabs.constant"));
		check(tabs.contains("^tab_skills = 1") && tabs.contains("^tab_inventory = 3") && tabs.contains("^tab_prayer = 5"),
			"the skills tab is 1, the inventory 3, the prayers 5");
	}
}
