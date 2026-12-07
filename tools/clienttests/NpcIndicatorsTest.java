// Driven by tools/clienttests/run_npctest.py.
//
// ActorTest owns this plugin's PURE rules - matching, term colours, the exact-term arithmetic the
// Tag row is built on, the clamps - because they need no client at all and that suite deliberately
// has none. What is here is everything that does: the marks on screen, the colour on a menu row,
// the Tag and Tag-All rows on the settings menu, and the notice when a marked npc appears. All of
// it through the real PluginManager, exactly as Client.java drives it - and section 6 through the
// client's own buildSwapMenu, which is where a settings menu target learns which npc it is.
package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginApi;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.event.SettingsMenuOpening;
import jagex2.config.NpcType;
import jagex2.dash3d.ClientNpc;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;
import jagex2.graphics.Pix3D;
import jagex2.graphics.PixFont;

/**
 * Headless test for the Npc indicators plugin.
 *
 * THE SCENE IS REAL. Npcs are pushed into the client's own npcs[]/npcIds[] the way its entity
 * handler fills them, with real NpcTypes behind them, and the marks are projected by the real
 * Client.projectFromGround against a heightmap and a camera set so one named tile lands dead
 * centre. That is what makes "the outline is on the npc's tile" an assertion about arithmetic the
 * client actually does rather than about a number the test chose.
 *
 * The font records and paints nothing, so a name tag is a recorded call and a tile outline is
 * pixels - which is the right way round: the tag is text and the outline is the only thing here
 * that has a shape.
 */
public class NpcIndicatorsTest {

	static final int W = 512;
	static final int H = 334;

	/** The tile the camera is pointed at, so a mark on it lands in the middle of the buffer. */
	static final int MID_X = 64;
	static final int MID_Z = 64;

	static final int GREEN = 0x00FF00;

	static int fails;
	static int passes;

	static Client client;
	static PluginManager manager;
	static PluginManager.Entry entry;
	static NpcIndicatorsPlugin plugin;
	static RecordingFont font;
	static int[] pixels = new int[W * H];

	static void check(boolean ok, String what) {
		if (ok) {
			passes++;
			System.out.println("  ok   " + what);
		} else {
			fails++;
			System.out.println("FAIL   " + what);
		}
	}

	public static void main(String[] args) {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			System.out.println("  SKIP  no display, so a Client cannot be constructed - run with xvfb-run");
			System.out.println("ALL PASS (skipped)");
			System.exit(0);
		}

		setUp();
		System.out.println("1. the settings, and what they are out of the box");
		settingTests();
		System.out.println("2. marks on screen");
		markTests();
		System.out.println("3. the right-click menu");
		menuTests();
		System.out.println("4. tagging with shift-right-click");
		tagTests();
		System.out.println("5. a marked npc appearing");
		appearTests();
		System.out.println("6. tagging one npc, not every npc of its name");
		singleTagTests();

		System.out.println();
		System.out.println(fails == 0 ? (passes + " CHECKS, ALL PASS")
			: (fails + " FAILED of " + (passes + fails)));
		System.exit(fails == 0 ? 0 : 1);
	}

	// ---------------------------------------------------------------- 1

	static void settingTests() {
		check(PluginApi.LEVEL >= 22, "colouring menu rows is API level 6, and a Tag row naming one npc is 22");

		// READ BEFORE ANYTHING WRITES THEM.
		check(text("names").length() == 0,
			"THE LIST STARTS EMPTY, and an empty list marks nothing: a blank one that meant "
				+ "everything would outline the whole scene the first time anyone turned this on");
		check(text("colour").equals("00FF00"), "the marker colour starts green");
		check(bool("tile") && bool("tag"), "both marks are on");
		check(!bool("level"), "the combat level is off");
		check(text("tagPosition").equals(NpcIndicatorsPlugin.ABOVE), "the name sits above");
		check(text("tileStyle").equals(NpcIndicatorsPlugin.EVERY_TILE),
			"every tile a big npc stands on is outlined");
		check(number("borderWidth") == 1, "the outline is one pixel");
		check(!bool("textOutline"), "the text outline is off");
		check(number("maxDrawn") == NpcIndicatorsPlugin.DEFAULT_MAX_DRAWN, "thirty-two at once");
		check(!bool("menuColour") && !bool("notifyAppears"),
			"and the menu colouring and the notice are both off");

		String[] colours = { "colour" };
		for (int i = 0; i < colours.length; i++) {
			check(setting(colours[i]) != null && setting(colours[i]).isColour(),
				colours[i] + " is edited as a colour");
		}
		String[] numbers = { "borderWidth", "maxDrawn" };
		for (int i = 0; i < numbers.length; i++) {
			check(setting(numbers[i]) != null && setting(numbers[i]).isInt(),
				numbers[i] + " is a number a player types");
		}
		check(setting("names") != null && setting("names").isString(),
			"and the list is text, so it can be typed as well as tagged");

		// A drop-down whose entries no branch matches is a control that silently does nothing,
		// and the compiler cannot see it: both sides are strings.
		check(hasChoice("tileStyle", NpcIndicatorsPlugin.EVERY_TILE)
				&& hasChoice("tileStyle", NpcIndicatorsPlugin.ANCHOR_TILE),
			"both tile styles the code branches on are offered");
		check(hasChoice("tagPosition", NpcIndicatorsPlugin.ABOVE)
				&& hasChoice("tagPosition", NpcIndicatorsPlugin.AT_FEET),
			"and both tag positions");

		// THE EARLY RETURN, which nothing here can run. With both marks off the draw produces
		// exactly the same nothing either way - the difference is that without the guard it still
		// calls getNpcs(), which walks the scene and allocates, on every frame of every session
		// where a player has turned both off. The audit found it deletable with every check green,
		// and a cost is not a pixel, so it is read out of the source the way menutest reads the
		// menu's per-frame clear.
		String plugin = read("src/main/java/jagex2/client/plugin/builtin/NpcIndicatorsPlugin.java");
		check(plugin.indexOf("if (!this.ctx.isLoggedIn() || (!this.tile && !this.tag)) {") >= 0,
			"the draw returns before walking the scene when there is nothing to mark");
		check(plugin.indexOf("List<Actor> npcs = this.ctx.getNpcs();") >= 0
				&& plugin.indexOf("if (!this.ctx.isLoggedIn() || (!this.tile && !this.tag)) {")
					< plugin.indexOf("List<Actor> npcs = this.ctx.getNpcs();"),
			"...and the guard comes before the walk, which is the only order that saves anything");

		int count = entry.getConfig().getItems().size();
		check(read("plugins/README.md").indexOf("### Npc indicators, in detail") >= 0,
			"the README has a section for this plugin");
		check(read("plugins/README.md").indexOf("Fourteen settings") >= 0 && count == 14,
			"...and says how many settings it has, which is " + count);
	}

	// ---------------------------------------------------------------- 2

	static void markTests() {
		restore();
		spawn("Goblin", 2, 1, MID_X, MID_Z);

		check(painted() == 0 && frame().isEmpty(),
			"with no names listed, nothing is marked - not a tile, not a tag");

		set("names", "goblin");
		check(painted() > 0, "naming it outlines its tile");
		List<Drawn> tags = frame();
		check(tags.size() == 1 && tags.get(0).text.equals("Goblin"), "...and tags it by name");
		check(tags.get(0).colour == GREEN, "...in the marker colour");

		// The colour setting, and then a term's own colour, which must win over it.
		set("colour", "FF0000");
		check(frame().get(0).colour == 0xFF0000, "a colour a player picks is what gets drawn");
		check(countPixels(0xFF0000) > 0, "...on the outline too, not only the tag");
		set("names", "goblin=0000FF");
		check(frame().get(0).colour == 0x0000FF,
			"and a term's own colour wins over the plugin's, so three marks can be told apart");
		check(countPixels(0x0000FF) > 0, "...on its outline as well");
		set("names", "goblin");
		set("colour", "00FF00");

		// The two marks, separately. Each off alone, and both off is the early return.
		set("tag", "false");
		check(painted() > 0 && frame().isEmpty(), "the tile alone outlines without tagging");
		set("tag", "true");
		set("tile", "false");
		check(frame().size() == 1 && countPixels(GREEN) == 0,
			"the tag alone names without outlining");
		set("tile", "true");

		// The combat level.
		set("level", "true");
		check(frame().get(0).text.equals("Goblin (level-2)"), "the level follows the name when on");
		set("level", "false");

		// THE TEXT OUTLINE. Four flat passes plus the coloured one.
		check(frame().size() == 1, "without the outline a tag is one draw");
		set("textOutline", "true");
		List<Drawn> outlined = frame();
		check(outlined.size() == 5, "with it, four black passes and the coloured one ("
			+ outlined.size() + ")");
		int black = 0;
		for (int i = 0; i < outlined.size(); i++) {
			if (outlined.get(i).colour == 0) {
				black++;
			}
		}
		check(black == 4, "...one each way, with the colour on top");
		set("textOutline", "false");

		// A BIG NPC stands on several tiles, and which of them are outlined is a choice. Counted
		// as pixels: a 3x3 ring is longer than a 1x1 one, which is the only thing that can tell
		// "every tile" from "the anchor" apart without reading the projection back.
		clearNpcs();
		spawn("Goblin", 2, 3, MID_X, MID_Z);
		int everyTile = countPixels(GREEN);
		set("tileStyle", NpcIndicatorsPlugin.ANCHOR_TILE);
		int anchorOnly = countPixels(GREEN);
		check(everyTile > anchorOnly,
			"a 3x3 npc outlined on every tile draws more than on its anchor alone ("
				+ everyTile + " vs " + anchorOnly + ")");
		set("tileStyle", NpcIndicatorsPlugin.EVERY_TILE);

		// THE BORDER WIDTH, as rings pulled toward each tile's centre.
		int thin = countPixels(GREEN);
		set("borderWidth", "3");
		int thick = countPixels(GREEN);
		check(thick > thin, "a thicker border draws more pixels (" + thin + " -> " + thick + ")");
		set("borderWidth", "1");
		check(countPixels(GREEN) == thin, "...and back to one is back to where it was");

		// AND THE INSET ITSELF, as arithmetic. "Thicker draws more" is true of several wrong
		// insets: the audit removed toward()'s clamp and its by == 0 shortcut and the pixel
		// counts above did not move, because at this camera the tile is wide enough that
		// neither case arises. Both are about a tile only a few pixels across, which is most of
		// them once a player is looking at anything but their own feet.
		check(TileIndicatorsPlugin.toward(10, 20, 0) == 10,
			"a ring with no inset sits on the tile's own corner ("
				+ TileIndicatorsPlugin.toward(10, 20, 0) + ")");
		check(TileIndicatorsPlugin.toward(10, 12, 5) == 12,
			"...and an inset bigger than the tile stops at its centre rather than crossing it ("
				+ TileIndicatorsPlugin.toward(10, 12, 5) + ")");
		check(TileIndicatorsPlugin.toward(20, 12, 5) == 15,
			"...while an inset that fits moves by exactly itself, from either side ("
				+ TileIndicatorsPlugin.toward(20, 12, 5) + ")");
		check(TileIndicatorsPlugin.toward(14, 12, 5) == 12,
			"...and overshooting from the far side stops at the centre too");

		// A BORDER OF NOUGHT IS STILL A BORDER. outlineTile is a static the other plugins call,
		// so it cannot assume its caller clamped the width: a loop bounded by the raw width
		// draws nothing at all, which is a marked npc with no mark.
		clearPixels();
		TileIndicatorsPlugin.outlineTile(context(), graphics(), MID_X, MID_Z, GREEN, 0);
		int ringAtZero = painted(GREEN);
		check(ringAtZero > 0,
			"a border width of nought still draws one ring rather than none ("
				+ ringAtZero + " pixels)");

		// THE CAP. A term matching a crowd is bounded, and the nearest are the ones kept, since
		// getNpcs sorts by distance and they are what a player is looking for.
		clearNpcs();
		for (int i = 0; i < 6; i++) {
			spawn("Goblin", 2, 1, MID_X + i, MID_Z);
		}
		check(frame().size() == 6, "six goblins, six tags (" + frame().size() + ")");
		set("maxDrawn", "2");
		check(frame().size() == 2, "a cap of two draws two");
		set("maxDrawn", "1");
		List<Drawn> nearest = frame();
		check(nearest.size() == 1, "...and one, one");
		set("maxDrawn", Integer.toString(NpcIndicatorsPlugin.DEFAULT_MAX_DRAWN));

		// An npc that is not named is not marked, even standing beside one that is.
		clearNpcs();
		spawn("Goblin", 2, 1, MID_X, MID_Z);
		spawn("Cow", 2, 1, MID_X + 1, MID_Z);
		List<Drawn> mixed = frame();
		check(mixed.size() == 1 && mixed.get(0).text.equals("Goblin"),
			"a cow beside a goblin is not marked with it");
	}

	// ---------------------------------------------------------------- 3

	static void menuTests() {
		restore();
		set("names", "goblin");

		menu(new String[] { "Walk here", "Attack @yel@Goblin", "Take @lre@Bones" },
			new int[] { Client.WALK_HERE_ACTION, 7, 684 });
		manager.onMenuBuilt(client.menuSize);
		check(colourAt(1) == 0 && colourAt(2) == 0 && colourAt(3) == 0,
			"with the setting off, no row is recoloured");

		set("menuColour", "true");
		menu(new String[] { "Walk here", "Attack @yel@Goblin", "Take @lre@Bones" },
			new int[] { Client.WALK_HERE_ACTION, 7, 684 });
		manager.onMenuBuilt(client.menuSize);
		check(colourAt(2) == GREEN, "the marked npc's row is drawn in its colour");
		check(colourAt(1) == 0, "...and Walk here is left alone");
		check(colourAt(3) == 0,
			"...AND SO IS THE GROUND ITEM ROW, which only the kind tag distinguishes: without "
				+ "that check a term like 'bones' would colour rows about items");

		// Every row about the npc, not just Attack: a player who marked something wants all of
		// its options to stand out.
		menu(new String[] { "Attack @yel@Goblin", "Examine @yel@Goblin" }, new int[] { 7, 1001 });
		manager.onMenuBuilt(client.menuSize);
		check(colourAt(1) == GREEN && colourAt(2) == GREEN, "every row about it is coloured");

		// A term's own colour reaches the menu too, so the floor and the menu agree.
		set("names", "goblin=FF00FF");
		menu(new String[] { "Attack @yel@Goblin" }, new int[] { 7 });
		manager.onMenuBuilt(client.menuSize);
		check(colourAt(1) == 0xFF00FF, "a term's own colour is what the row is drawn in");
		set("names", "goblin");

		// An npc nobody named.
		menu(new String[] { "Attack @yel@Cow" }, new int[] { 7 });
		manager.onMenuBuilt(client.menuSize);
		check(colourAt(1) == 0, "an npc nobody named keeps the white the client drew it in");

		// The combat level in the row does not stop a term matching it.
		menu(new String[] { "Attack @yel@Goblin@gr2@ (level-2)" }, new int[] { 7 });
		manager.onMenuBuilt(client.menuSize);
		check(colourAt(1) == GREEN, "a row carrying a combat level still matches its term");

		// ONLY ROWS ABOUT NPCS. The kind tag in a menu option says what the row is about -
		// @yel@ for an npc, @lre@ for an item - and a term is a term for npcs. "bones" as a
		// term must not colour the row that takes bones off the floor, which is Ground items'
		// business and may be wearing its own colour already.
		set("names", "goblin, bones");
		menu(new String[] { "Attack @yel@Goblin", "Take @lre@Bones" }, new int[] { 7, 684 });
		manager.onMenuBuilt(client.menuSize);
		check(colourAt(1) == GREEN, "the npc row is coloured");
		check(colourAt(2) == 0,
			"...and a ground item whose name is a term is left alone, because a term is about "
				+ "npcs (" + Integer.toHexString(colourAt(2)) + ")");
		set("names", "goblin");

		// THE MARKED ONES, NOT EVERY ONE. Two npc rows in one menu, one named and one not: with
		// a single unnamed row the fallback colour is the only thing on screen and "nothing is
		// coloured" and "everything is" look alike from the one index being checked.
		menu(new String[] { "Attack @yel@Goblin", "Attack @yel@Cow" }, new int[] { 7, 7 });
		manager.onMenuBuilt(client.menuSize);
		check(colourAt(1) == GREEN && colourAt(2) == 0,
			"of two npc rows side by side, the marked one is coloured and the other is not ("
				+ Integer.toHexString(colourAt(1)) + " and "
				+ Integer.toHexString(colourAt(2)) + ")");

		// ...AND THE OTHER IS LEFT ALONE, not written with 0.
		//
		// termColour returns 0 for a name no term matches, and setMenuColour writes whatever
		// it is handed - so dropping the matches() test does not colour the unmarked row, it
		// stamps 0 over it. Against a menu nobody else has touched those are the same thing,
		// which is why this fixture could not tell them apart: it turns every other plugin
		// off so that a colour can only have come from this one. In the real client Ground
		// items colours rows of the same menu, and whichever of the two ran second would
		// erase the other's work. Pre-coloured here the way the first plugin would leave it.
		menu(new String[] { "Attack @yel@Goblin", "Attack @yel@Cow" }, new int[] { 7, 7 });
		client.menuColour[2] = 0x123456;
		manager.onMenuBuilt(client.menuSize);
		check(colourAt(2) == 0x123456,
			"a row this plugin has no term for keeps the colour another plugin gave it, "
				+ "rather than being written with 0 (" + Integer.toHexString(colourAt(2)) + ")");
		check(colourAt(1) == GREEN, "...and the marked one is still coloured beside it");

		// AND THE WALK NEVER TOUCHES INDEX 0. In 377 index 0 is Cancel - the client builds every
		// menu that way - so the loop starts at 1. Written as a row that WOULD be coloured if
		// anything read it, because an index nothing looks at cannot be checked any other way.
		menu(new String[] { "Walk here" }, new int[] { Client.WALK_HERE_ACTION });
		client.menuOption[0] = "Attack @yel@Goblin";
		client.menuAction[0] = 7;
		client.menuColour[0] = 0;
		manager.onMenuBuilt(client.menuSize);
		check(colourAt(0) == 0,
			"index 0 is Cancel and is never read as an npc row, however it reads ("
				+ Integer.toHexString(colourAt(0)) + ")");

		// NOTHING IS MOVED. Level 6 offers order as well as colour, and this uses only the
		// colour: moving an npc's Attack row changes what a click does.
		menu(new String[] { "Walk here", "Attack @yel@Goblin" },
			new int[] { Client.WALK_HERE_ACTION, 7 });
		String before = menuText();
		manager.onMenuBuilt(client.menuSize);
		check(menuText().equals(before), "and no row is moved, only coloured");
	}

	// ---------------------------------------------------------------- 4

	/**
	 * The Tag-All row, which is how a player will actually add a name to the list.
	 *
	 * Driven through the real SettingsMenuOpening, so what is checked is the row the client would
	 * put in front of them and what running it does to the setting the config box holds. These
	 * targets carry no npc index (-1, a target the client could not tie to one npc), so Tag-All
	 * is the only row; Tag, which needs the index, is section 6.
	 */
	static void tagTests() {
		restore();

		List<SettingsMenuOpening.Row> event = settingsMenu(target("yel", "Goblin"));
		check(event.size() == 1, "an npc with no index under the cursor gets one row, Tag-All");
		check(event.get(0).label.equals("Tag-All @yel@Goblin"),
			"...which offers to tag every Goblin, in RuneLite's words (" + event.get(0).label + ")");

		event.get(0).action.run();
		check(NpcIndicatorsPlugin.hasTerm(text("names"), "Goblin"),
			"running it adds the npc to the list");
		check(text("names").equals("Goblin"), "...as the whole list, there being nothing else");

		// AND IT PERSISTS - ACROSS A RESTART, not merely in the field.
		//
		// PluginConfig.Item.stringValue() reads the plugin's own field by reflection, so this
		// check and text() above see the same in-memory string whether or not anything reached
		// the store. The audit deleted the write to the store and every one of them stayed
		// green. A reload is the restart: the manager builds the plugins again and bind() fills
		// their fields from what was saved.
		check(setting("names").stringValue().equals("Goblin"),
			"...and the config box shows it");
		manager.reload();
		refindEntry();
		check(text("names").equals("Goblin"),
			"...and it is still there after the manager restarts the plugins, which is what "
				+ "surviving a restart means (\"" + text("names") + "\")");
		restore();
		settingsMenu(target("yel", "Goblin")).get(0).action.run();

		// The same npc now offers to untag.
		event = settingsMenu(target("yel", "Goblin"));
		check(event.get(0).label.equals("Un-tag-All @yel@Goblin"),
			"a tagged name offers to un-tag it (" + event.get(0).label + ")");
		event.get(0).action.run();
		check(!NpcIndicatorsPlugin.hasTerm(text("names"), "Goblin"), "and running that removes it");
		check(text("names").length() == 0, "leaving an empty list rather than a stray comma");

		// A SECOND NPC goes alongside the first rather than replacing it.
		settingsMenu(target("yel", "Goblin")).get(0).action.run();
		settingsMenu(target("yel", "Cow")).get(0).action.run();
		check(text("names").equals("Goblin, Cow"), "two tags make a list of two");
		settingsMenu(target("yel", "Goblin")).get(0).action.run();
		check(text("names").equals("Cow"), "and untagging one leaves the other");

		// SUBSTRING MATCHING MUST NOT LEAK INTO TAGGING. Goblin Guard is matched by the term
		// "Goblin", but it is not that term - so it offers to Tag, not to Untag, and tagging it
		// leaves both.
		set("names", "Goblin");
		event = settingsMenu(target("yel", "Goblin Guard"));
		check(event.get(0).label.equals("Tag-All @yel@Goblin Guard"),
			"an npc merely MATCHED by a term still offers Tag-All, because it is not that term");
		event.get(0).action.run();
		check(text("names").equals("Goblin, Goblin Guard"), "...and tagging it keeps both");
		settingsMenu(target("yel", "Goblin")).get(0).action.run();
		check(text("names").equals("Goblin Guard"),
			"and untagging Goblin does not take Goblin Guard with it");

		// ONLY NPCS. The settings menu offers targets of every kind, and a Tag row over a tree or
		// a ground item would be a row that does nothing.
		restore();
		check(settingsMenu(target("lre", "Bones")).isEmpty(),
			"a ground item gets no Tag row");
		check(settingsMenu(target("cya", "Tree")).isEmpty(), "...nor scenery");
		check(settingsMenu(target("whi", "Zezima")).isEmpty(), "...nor a player");
		check(settingsMenu(target("gre", "Button")).isEmpty(), "...nor an interface");

		// One row per npc, however many of its options the menu was offering.
		List<SettingsMenuOpening.Row> twice = settingsMenu(
			new SettingsMenuOpening.Target("yel", "Goblin", "Attack"),
			new SettingsMenuOpening.Target("yel", "Goblin", "Examine"));
		check(twice.size() == 1,
			"an npc offering two options still gets one Tag-All row (" + twice.size() + ")");
		List<SettingsMenuOpening.Row> two = settingsMenu(target("yel", "Goblin"), target("yel", "Cow"));
		check(two.size() == 2, "and two different npcs get one each");

		// A tag says so in chat, because a menu row that looks like nothing happened is the
		// commonest way a player decides a feature is broken.
		restore();
		int before = chatLines();
		settingsMenu(target("yel", "Goblin")).get(0).action.run();
		check(chatLines() > before, "tagging says so in chat");
		before = chatLines();
		settingsMenu(target("yel", "Goblin")).get(0).action.run();
		check(chatLines() > before, "and so does untagging");
	}

	// ---------------------------------------------------------------- 5

	/**
	 * "One you named has appeared", which is a difference between two ticks.
	 *
	 * BY NAME, NOT BY NPC: Actor carries the config id, which every Goblin shares, so nothing
	 * here could tell one Goblin from another - and a notice fired every time one of six wandered
	 * in and out of the scene would be noise rather than information.
	 */
	static void appearTests() {
		restore();
		set("names", "goblin");

		// THE FIRST TICK REPORTS NOTHING. Everything is new on a first scan, and a player who
		// just turned this on does not want the crowd they are standing in read out to them.
		set("notifyAppears", "true");
		spawn("Goblin", 2, 1, MID_X, MID_Z);
		sleep(COOLDOWN_MS);
		int before = chatLines();
		tick();
		check(chatLines() == before, "the first tick after turning it on says nothing");

		// Still nothing while it stays there.
		sleep(COOLDOWN_MS);
		before = chatLines();
		tick();
		check(chatLines() == before, "and nothing while it is still standing there");

		// GONE AND BACK IS AN APPEARANCE.
		clearNpcs();
		tick();
		sleep(COOLDOWN_MS);
		before = chatLines();
		spawn("Goblin", 2, 1, MID_X, MID_Z);
		tick();
		check(chatLines() > before, "one arriving where there was none says so");

		// An npc nobody named arriving says nothing.
		clearNpcs();
		tick();
		sleep(COOLDOWN_MS);
		before = chatLines();
		spawn("Cow", 2, 1, MID_X, MID_Z);
		tick();
		check(chatLines() == before, "an npc nobody named arriving says nothing");

		// With the setting off, nothing is said - and turning it on does not then announce the
		// scene, because what was seen is forgotten while it is off.
		clearNpcs();
		tick();
		set("notifyAppears", "false");
		spawn("Goblin", 2, 1, MID_X, MID_Z);
		sleep(COOLDOWN_MS);
		before = chatLines();
		tick();
		check(chatLines() == before, "with the setting off, an arrival says nothing");
		set("notifyAppears", "true");
		sleep(COOLDOWN_MS);
		before = chatLines();
		tick();
		check(chatLines() == before,
			"and turning it back on does not announce the npcs already standing there");

		// ...but the next real arrival does, so the forgetting is not a permanent silence.
		clearNpcs();
		tick();
		sleep(COOLDOWN_MS);
		before = chatLines();
		spawn("Goblin", 2, 1, MID_X, MID_Z);
		tick();
		check(chatLines() > before, "and the next real arrival still does");
	}

	// ---------------------------------------------------------------- the harness

	/** PluginContext rate-limits notifications to one every 1500ms, across every plugin. */
	static final long COOLDOWN_MS = 1600L;

	static void setUp() {
		client = new Client();
		client.levelHeightmap = new int[4][105][105];
		client.levelTileFlags = new byte[4][104][104];
		client.currentLevel = 0;
		client.cameraPitch = 0;
		client.cameraYaw = 0;
		client.cameraX = MID_X * 128 + 64;
		client.cameraZ = MID_Z * 128 + 64 - 1024;
		client.cameraY = -24;
		client.ingame = true;

		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.field1157 = MID_X * 128;
		Client.localPlayer.field1158 = MID_Z * 128;

		Pix3D.zoom = 512;
		Pix3D.centerX = W / 2;
		Pix3D.centerY = H / 2;

		font = new RecordingFont();
		manager = new PluginManager(client, font, font, font);
		// The client asks this manager on a shift-right-click (buildSwapMenu, section 6).
		client.plugins = manager;
		manager.reload();

		List<PluginManager.Entry> entries = manager.getPlugins();
		for (int i = 0; i < entries.size(); i++) {
			PluginManager.Entry e = entries.get(i);
			if ("npc-indicators".equals(e.key)) {
				entry = e;
			} else if (e.isEnabled()) {
				// Everything else off, so a mark, a pixel, a menu colour or a chat line can only
				// have come from this plugin.
				manager.setEnabled(e, false);
			}
		}
		check(entry != null, "the Npc indicators plugin is there");
		if (entry == null) {
			System.out.println("1 FAILED");
			System.exit(1);
		}
		// It ships off, being an addition rather than a client feature that became a plugin.
		check(!entry.isEnabled(), "...and ships off, the way every addition does");
		manager.setEnabled(entry, true);
		check(entry.isEnabled(), "...and can be turned on");
	}

	/** Every setting back to its default, with no npcs in the scene and nothing listed. */
	static void restore() {
		set("names", "");
		set("colour", "00FF00");
		set("tile", "true");
		set("tag", "true");
		set("level", "false");
		set("tagPosition", NpcIndicatorsPlugin.ABOVE);
		set("tileStyle", NpcIndicatorsPlugin.EVERY_TILE);
		set("borderWidth", "1");
		set("textOutline", "false");
		set("maxDrawn", Integer.toString(NpcIndicatorsPlugin.DEFAULT_MAX_DRAWN));
		set("menuColour", "false");
		set("notifyAppears", "false");
		clearNpcs();
		tick();
	}

	/** An npc in the scene, the way the client's entity handler puts one there. */
	static void spawn(String name, int combatLevel, int size, int tileX, int tileZ) {
		NpcType type = new NpcType();
		type.field1455 = name;
		type.field1442 = combatLevel;
		type.field1431 = nextId++;
		ClientNpc npc = new ClientNpc();
		npc.field1370 = type;
		npc.field1148 = size;
		npc.field1157 = tileX * 128 + size * 64;
		npc.field1158 = tileZ * 128 + size * 64;
		int slot = client.npcCount;
		client.npcs[slot] = npc;
		client.npcIds[slot] = slot;
		client.npcCount = slot + 1;
	}

	static int nextId = 100;

	static void clearNpcs() {
		for (int i = 0; i < client.npcCount; i++) {
			client.npcs[client.npcIds[i]] = null;
		}
		client.npcCount = 0;
	}

	/** One game tick through the real manager, which is where the appearance scan runs. */
	static void tick() {
		manager.onClientTick(ticks++);
		manager.onGameTick();
	}

	static int ticks = 1;

	/** One frame, into a cleared buffer with a cleared font. Both accumulate. */
	static List<Drawn> frame() {
		font.rows.clear();
		java.util.Arrays.fill(pixels, 0);
		Pix2D.bind(W, H, pixels);
		manager.renderOverlays(W, H, Overlay.LAYER_SCENE);
		// A COPY: the next frame clears and refills the font's own list, so a held reference
		// would describe the later frame and a comparison between two could never fail.
		return new ArrayList<Drawn>(font.rows);
	}

	static int painted() {
		frame();
		int n = 0;
		for (int i = 0; i < pixels.length; i++) {
			if (pixels[i] != 0) {
				n++;
			}
		}
		return n;
	}

	/** The scene's own context, for the statics this plugin shares with Tile indicators. */
	static jagex2.client.plugin.PluginContext context() {
		try {
			java.lang.reflect.Field field = PluginManager.class.getDeclaredField("ctx");
			field.setAccessible(true);
			return (jagex2.client.plugin.PluginContext) field.get(manager);
		} catch (Throwable error) {
			throw new IllegalStateException("cannot reach the context: " + error);
		}
	}

	/** The manager's own OverlayGraphics, reset to a full-screen clip. */
	static jagex2.client.plugin.OverlayGraphics graphics() {
		try {
			java.lang.reflect.Field field = PluginManager.class.getDeclaredField("graphics");
			field.setAccessible(true);
			jagex2.client.plugin.OverlayGraphics g = (jagex2.client.plugin.OverlayGraphics) field.get(manager);
			java.lang.reflect.Method reset = jagex2.client.plugin.OverlayGraphics.class.getDeclaredMethod("reset",
				int.class, int.class, jagex2.client.plugin.InteractiveRegions.class,
				jagex2.client.plugin.Plugin.class, int.class, int.class);
			reset.setAccessible(true);
			reset.invoke(g, Integer.valueOf(W), Integer.valueOf(H), null, null,
				Integer.valueOf(0), Integer.valueOf(0));
			return g;
		} catch (Throwable error) {
			throw new IllegalStateException("cannot reach the overlay graphics: " + error);
		}
	}

	static void clearPixels() {
		java.util.Arrays.fill(pixels, 0);
		Pix2D.bind(W, H, pixels);
	}

	/**
	 * Pixels of one colour in the buffer AS IT STANDS.
	 *
	 * countPixels() draws a frame first, which is right for every check about what the plugin
	 * renders and wrong for one that called a static by hand - the frame would wipe it.
	 */
	static int painted(int colour) {
		int n = 0;
		for (int i = 0; i < pixels.length; i++) {
			if (pixels[i] == colour) {
				n++;
			}
		}
		return n;
	}

	/**
	 * Finds this plugin's entry again, with everything else off, after a reload.
	 *
	 * manager.reload() builds new Entry objects, so the one the fixture held is stale - and a
	 * check reading a setting off a stale entry reads the state from before the restart, which
	 * is exactly the thing a restart check is trying to disprove.
	 */
	static void refindEntry() {
		List<PluginManager.Entry> entries = manager.getPlugins();
		for (int i = 0; i < entries.size(); i++) {
			PluginManager.Entry e = entries.get(i);
			if ("npc-indicators".equals(e.key)) {
				entry = e;
				manager.setEnabled(e, true);
			} else if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
	}

	static int countPixels(int colour) {
		frame();
		int n = 0;
		for (int i = 0; i < pixels.length; i++) {
			if ((pixels[i] & 0xFFFFFF) == colour) {
				n++;
			}
		}
		return n;
	}

	/** A menu the way the client builds one: Cancel at 0, the rest appended above it. */
	static void menu(String[] options, int[] actions) {
		for (int i = 0; i < client.menuColour.length; i++) {
			client.menuColour[i] = 0;
		}
		client.menuOption[0] = "Cancel";
		client.menuAction[0] = 1016;
		client.menuSize = 1;
		for (int i = 0; i < options.length; i++) {
			client.menuOption[client.menuSize] = options[i];
			client.menuAction[client.menuSize] = actions[i];
			client.menuSize++;
		}
	}

	static int colourAt(int index) {
		return client.menuColour[index];
	}

	static String menuText() {
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < client.menuSize; i++) {
			if (i > 0) {
				out.append('|');
			}
			out.append(jagex2.client.DevLog.stripTags(client.menuOption[i]));
		}
		return out.toString();
	}

	static SettingsMenuOpening.Target target(String kind, String name) {
		return new SettingsMenuOpening.Target(kind, name, "Attack");
	}

	/**
	 * A shift-right-click, through the real manager, with these things under the cursor.
	 *
	 * Returns the rows the plugins added, which is what the client takes back and builds the
	 * menu from - so a check on them is a check on what a player would see.
	 */
	static List<SettingsMenuOpening.Row> settingsMenu(SettingsMenuOpening.Target... targets) {
		List<SettingsMenuOpening.Target> list = new ArrayList<SettingsMenuOpening.Target>();
		for (int i = 0; i < targets.length; i++) {
			list.add(targets[i]);
		}
		return manager.onSettingsMenuOpening(list, true, 32);
	}

	// ---------------------------------------------------------------- 6

	/** Npc config ids for section 6: the two goblins share one, as every goblin in a field does. */
	static final int GOBLIN = 4001;
	static final int COW = 4002;

	/**
	 * Tag, for one npc: through the client's own buildSwapMenu, so the npc index a target carries
	 * is read off the menu rows the way the game builds them, and chosen through applySwapChoice,
	 * the click.
	 *
	 * Two goblins with ONE npc id and one name, on two tiles - the case the owner asked about. The
	 * combat level is on, and they differ in it, so a tag in the frame says which goblin it is.
	 */
	static void singleTagTests() {
		restore();
		set("level", "true");
		npcAt(0, "Goblin", GOBLIN, 2, MID_X, MID_Z);
		npcAt(1, "Goblin", GOBLIN, 5, MID_X + 2, MID_Z);
		tick();

		// ---- THE ROWS. RuneLite's words and order: Tag above Tag-All.
		check(shiftClickOver(0), "shift-right-click on one goblin opens the settings menu");
		check(client.menuSize == 3, "...with two rows above Cancel (" + client.menuSize + ")");
		check("Tag-All @yel@Goblin".equals(client.menuOption[1]),
			"Tag-All, by RuneLite's word for it (" + client.menuOption[1] + ")");
		check("Tag @yel@Goblin".equals(client.menuOption[2]),
			"...and Tag above it, RuneLite's order (" + client.menuOption[2] + ")");

		// Both goblins under the cursor: a Tag each, and one Tag-All for the name they share.
		check(shiftClickOver(0, 1), "with both goblins under the cursor too");
		check(client.menuSize == 4 && count("Tag @yel@Goblin") == 2 && count("Tag-All @yel@Goblin") == 1,
			"...each goblin gets its own Tag and the name gets one Tag-All (" + menuText() + ")");

		// ---- TAG MARKS THAT ONE.
		shiftClickOver(0);
		choose(row("Tag @yel@Goblin"));
		check(plugin().isTagged(0) && !plugin().isTagged(1), "Tag marks the goblin clicked and not the other");
		check(text("names").length() == 0, "...and writes nothing to the list, which is for names");
		List<Drawn> one = frame();
		check(one.size() == 1 && one.get(0).text.equals("Goblin (level-2)"),
			"one goblin of two is drawn, and it is the one tagged (" + one + ")");
		check(one.size() == 1 && one.get(0).colour == GREEN, "...in the marker colour");
		check(countPixels(GREEN) > 0, "...with its tile outlined, exactly as a listed one is");

		// The tagged one now offers Un-tag; the other still offers Tag.
		shiftClickOver(0, 1);
		check(count("Un-tag @yel@Goblin") == 1 && count("Tag @yel@Goblin") == 1,
			"the tagged goblin offers Un-tag and the other Tag (" + menuText() + ")");

		// ---- TAG-ALL MARKS BOTH, AND WRITES THE SETTING.
		shiftClickOver(1);
		choose(row("Tag-All @yel@Goblin"));
		check(text("names").equals("Goblin"), "Tag-All writes the name to the list (" + text("names") + ")");
		check(frame().size() == 2, "...and both goblins are drawn (" + frame().size() + ")");
		check(frame().size() == 2 && !frame().get(0).text.equals(frame().get(1).text),
			"...once each: the one tagged both ways is not drawn twice (" + frame() + ")");

		// AN NPC HIGHLIGHTED ONLY BY NAME shows Tag for itself and Un-tag-All for the name.
		shiftClickOver(1);
		check(row("Tag @yel@Goblin") > 0 && row("Un-tag-All @yel@Goblin") > 0,
			"a goblin marked only by its name offers Tag and Un-tag-All (" + menuText() + ")");

		// ---- UN-TAG-ALL LEAVES THE SINGLE TAG.
		shiftClickOver(0);
		choose(row("Un-tag-All @yel@Goblin"));
		check(text("names").length() == 0, "Un-tag-All takes the name off the list");
		check(plugin().isTagged(0), "...and leaves the goblin tagged on its own");
		List<Drawn> left = frame();
		check(left.size() == 1 && left.get(0).text.equals("Goblin (level-2)"),
			"...which is still drawn, alone (" + left + ")");

		// ---- AND UN-TAG LEAVES THE NAME.
		shiftClickOver(0);
		choose(row("Tag-All @yel@Goblin"));
		shiftClickOver(0);
		choose(row("Un-tag @yel@Goblin"));
		check(!plugin().isTagged(0), "Un-tag takes the single tag off");
		check(text("names").equals("Goblin"), "...and leaves the name on the list");
		check(frame().size() == 2, "...so both goblins are still drawn, by their name");
		set("names", "");
		check(frame().isEmpty(), "and with the name gone too, nothing is");

		// ---- A TAG IN ITS TERM'S COLOUR when its name is listed with one, as RuneLite's
		// per-npc colour wins over its global one.
		tagOne(0);
		set("names", "Goblin=FF00FF");
		check(frame().size() == 2 && frame().get(0).colour == 0xFF00FF && frame().get(1).colour == 0xFF00FF,
			"a tagged goblin whose name is listed with a colour is drawn in that colour");
		set("names", "");

		// ---- THE MENU COLOUR follows the single tag: that npc's rows, not every Goblin's.
		set("menuColour", "true");
		menuRows(new String[] { "Attack @yel@Goblin", "Attack @yel@Goblin" }, new int[] { 0, 1 });
		manager.onMenuBuilt(client.menuSize);
		check(colourAt(1) == GREEN && colourAt(2) == 0,
			"with Colour their right-click options on, the tagged goblin's row is coloured and the "
				+ "other goblin's is not (" + Integer.toHexString(colourAt(1)) + ", "
				+ Integer.toHexString(colourAt(2)) + ")");
		set("menuColour", "false");

		// ---- THE NPC LEAVES: its tag goes with it, and a NEW npc given its index is not marked.
		// The same npc id and the same name, so nothing but the despawn can tell them apart - which
		// is exactly why the client says which index went.
		check(plugin().isTagged(0), "(the goblin is tagged)");
		despawn(0);
		check(!plugin().isTagged(0), "a tagged npc leaving the client's list takes its tag with it");
		npcAt(0, "Goblin", GOBLIN, 2, MID_X, MID_Z);
		check(frame().isEmpty(),
			"...and a new goblin given the same index straight away is NOT marked (" + frame() + ")");

		// An index taken over in place by a different npc, which no despawn reports: not drawn even
		// before the tick that drops the tag, and dropped by it.
		tagOne(0);
		npcAt(0, "Cow", COW, 2, MID_X, MID_Z);
		check(frame().isEmpty(), "an index now holding a different npc is not drawn, even before a tick");
		tick();
		check(!plugin().isTagged(0), "...and the next tick drops the tag");
		npcAt(0, "Goblin", GOBLIN, 2, MID_X, MID_Z);
		check(frame().isEmpty(), "...so the goblin that comes back is not marked either");

		// A slot emptied without the despawn (as a region change can): gone at the next tick.
		tagOne(0);
		client.npcs[0] = null;
		removeId(0);
		tick();
		check(!plugin().isTagged(0), "an index left empty drops its tag at the next tick");
		npcAt(0, "Goblin", GOBLIN, 2, MID_X, MID_Z);

		// A MENU LEFT OPEN while its npc was replaced does not tag the stranger.
		shiftClickOver(0);
		int stale = row("Tag @yel@Goblin");
		npcAt(0, "Cow", COW, 2, MID_X, MID_Z);
		choose(stale);
		check(!plugin().isTagged(0),
			"a Tag row chosen after its goblin was replaced by a cow tags nothing");
		npcAt(0, "Goblin", GOBLIN, 2, MID_X, MID_Z);

		// AND A MENU OPENED OVER A REPLACED NPC, before any tick, does not offer to Un-tag it: a
		// different goblin (another npc id, the same name) now holds the tagged index.
		tagOne(0);
		npcAt(0, "Goblin", GOBLIN + 100, 2, MID_X, MID_Z);
		shiftClickOver(0);
		check(row("Tag @yel@Goblin") > 0 && row("Un-tag @yel@Goblin") < 0,
			"a different npc in a tagged index is offered Tag, not Un-tag, even before a tick ("
				+ menuText() + ")");
		check(!plugin().isTagged(0), "...and opening the menu dropped the stale tag");
		npcAt(0, "Goblin", GOBLIN, 2, MID_X, MID_Z);

		// ---- THE CAP still holds: single tags count toward "Most npcs marked at once".
		tagOne(0);
		tagOne(1);
		set("maxDrawn", "1");
		check(frame().size() == 1, "two single tags under a cap of one draw one (" + frame().size() + ")");
		set("maxDrawn", Integer.toString(NpcIndicatorsPlugin.DEFAULT_MAX_DRAWN));
		check(frame().size() == 2, "...and both without it");

		// ---- TURNING THE PLUGIN OFF forgets them: turned back on, nothing is marked.
		manager.setEnabled(entry, false);
		manager.setEnabled(entry, true);
		check(plugin().taggedCount() == 0 && frame().isEmpty(),
			"turning the plugin off and on again forgets every single tag (" + plugin().taggedCount() + ")");

		// ---- THE CLIENT SAYS WHICH NPC WENT. This suite reports a despawn through the manager, so
		// the client's own call is read from its source, as BossTimersTest reads the rest of it.
		String clientSource = read("src/main/java/jagex2/client/Client.java");
		check(clientSource.indexOf("(gone.field1158 - corner) >> 7, var6);") >= 0,
			"the npc update passes the index of the npc that left to the plugins");

		// ---- LOGOUT CLEARS THEM, and they are not saved: a reload brings none back.
		tagOne(0);
		tagOne(1);
		check(plugin().taggedCount() == 2, "(two goblins tagged)");
		client.ingame = false;
		tick();
		client.ingame = true;
		tick();
		check(plugin().taggedCount() == 0, "a logout clears every single tag");
		check(frame().isEmpty(), "...so logging back in, nothing is marked");
		tagOne(0);
		manager.reload();
		refindEntry();
		check(plugin().taggedCount() == 0, "and a single tag is not saved: a restart has none");
		check(text("names").length() == 0, "...and was never written to the list");

		// ---- WHICH ROWS ARE ABOUT AN NPC. A target is given an index only for a row the client
		// resolves to an npc that is there; every other row is -1.
		menuRows(new String[] { "Attack @yel@Goblin" }, new int[] { 1 });
		check(rowNpcIndex(1) == 1, "an npc row's target is that npc's index (" + rowNpcIndex(1) + ")");
		client.menuAction[1] = 2000 + NPC_OP1;
		check(rowNpcIndex(1) == 1, "...the same when the npc outlevels you and the row is raised by 2000");
		menuRows(new String[] { "Attack @yel@Goblin" }, new int[] { 9 });
		check(rowNpcIndex(1) == -1, "an npc row for an index with no npc in it is -1");
		menu(new String[] { "Take @lre@Bones", "Chop down @cya@Tree", "Walk here" },
			new int[] { 234, 35, Client.WALK_HERE_ACTION });
		client.menuParamA[1] = 0;
		client.menuParamA[2] = 0;
		client.menuParamA[3] = 0;
		check(rowNpcIndex(1) == -1 && rowNpcIndex(2) == -1 && rowNpcIndex(3) == -1,
			"a ground item, scenery and Walk here are -1, even with paramA naming a live npc's slot");
		check(new SettingsMenuOpening.Target("lre", "Bones", "Take").npcIndex == -1,
			"and a target built the old way, without an index, is -1");
		check(context().getMenuNpcIndex(2) == -1, "ctx.getMenuNpcIndex agrees for scenery");
		menuRows(new String[] { "Attack @yel@Goblin" }, new int[] { 1 });
		check(context().getMenuNpcIndex(1) == 1, "...and for an npc row");

		set("level", "false");
		clearNpcs();
	}

	/** npc option 1 (Client.resolveMenuTarget's 318). Any npc action carries the index in paramA. */
	static final int NPC_OP1 = 318;

	/** The plugin itself, for the single-tag checks. Entry.plugin is package-private, hence reflection. */
	static NpcIndicatorsPlugin plugin() {
		try {
			java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
			field.setAccessible(true);
			return (NpcIndicatorsPlugin) field.get(entry);
		} catch (Throwable error) {
			throw new IllegalStateException("cannot reach the plugin: " + error);
		}
	}

	/** An npc in this exact slot - its index - with this config id, as the npc update does. */
	static void npcAt(int index, String name, int id, int level, int tileX, int tileZ) {
		NpcType type = new NpcType();
		type.field1455 = name;
		type.field1442 = level;
		type.field1431 = id;
		ClientNpc npc = new ClientNpc();
		npc.field1370 = type;
		npc.field1148 = 1;
		npc.field1157 = tileX * 128 + 64;
		npc.field1158 = tileZ * 128 + 64;
		client.npcs[index] = npc;
		for (int i = 0; i < client.npcCount; i++) {
			if (client.npcIds[i] == index) {
				return;
			}
		}
		client.npcIds[client.npcCount++] = index;
	}

	/** Takes an index out of npcIds[], as the npc update does when an npc leaves. */
	static void removeId(int index) {
		int n = 0;
		for (int i = 0; i < client.npcCount; i++) {
			if (client.npcIds[i] != index) {
				client.npcIds[n++] = client.npcIds[i];
			}
		}
		client.npcCount = n;
	}

	/** The npc at this index leaving the list, as Client.getNpcPos reports it and then empties it. */
	static void despawn(int index) {
		ClientNpc gone = client.npcs[index];
		manager.onNpcDespawned((int) gone.field1370.field1431, gone.field1370.field1455, false,
			gone.field1157 >> 7, gone.field1158 >> 7, index);
		client.npcs[index] = null;
		removeId(index);
	}

	/** The real menu over these npcs - an Attack and an Examine row each - then shift-right-click. */
	static boolean shiftClickOver(int... indexes) {
		String[] options = new String[indexes.length * 2 + 1];
		int[] npcs = new int[options.length];
		options[0] = "Walk here";
		npcs[0] = -1;
		for (int i = 0; i < indexes.length; i++) {
			options[1 + i * 2] = "Examine @yel@Goblin";
			options[2 + i * 2] = "Attack @yel@Goblin@gr2@ (level-2)";
			npcs[1 + i * 2] = indexes[i];
			npcs[2 + i * 2] = indexes[i];
		}
		menuRows(options, npcs);
		client.menuAction[1] = Client.WALK_HERE_ACTION;
		for (int i = 0; i < indexes.length; i++) {
			client.menuAction[1 + 1 + i * 2] = 1668;          // Examine
		}
		return (Boolean) call("buildSwapMenu", new Class<?>[0]);
	}

	/** Menu rows about npcs: each an npc op 1 row whose paramA is that npc's index. */
	static void menuRows(String[] options, int[] indexes) {
		int[] actions = new int[options.length];
		java.util.Arrays.fill(actions, NPC_OP1);
		menu(options, actions);
		for (int i = 0; i < indexes.length; i++) {
			client.menuParamA[1 + i] = indexes[i];
			client.menuParamB[1 + i] = 0;
			client.menuParamC[1 + i] = 0;
		}
	}

	/** Tags this goblin through its own Tag row, the way a player does. */
	static void tagOne(int index) {
		shiftClickOver(index);
		choose(row("Tag @yel@Goblin"));
	}

	/** Chooses a row of the settings menu, as the client does on a click. */
	static void choose(int row) {
		call("applySwapChoice", new Class<?>[] { int.class }, Integer.valueOf(row));
	}

	/** The row of the menu as it stands whose text is exactly this, or -1. */
	static int row(String text) {
		for (int i = 0; i < client.menuSize; i++) {
			if (text.equals(client.menuOption[i])) {
				return i;
			}
		}
		return -1;
	}

	/** How many rows of the menu as it stands read exactly this. */
	static int count(String text) {
		int n = 0;
		for (int i = 0; i < client.menuSize; i++) {
			if (text.equals(client.menuOption[i])) {
				n++;
			}
		}
		return n;
	}

	/** The npc index the client gives a settings menu target built from this row. */
	static int rowNpcIndex(int row) {
		return ((Integer) call("menuRowNpcIndex", new Class<?>[] { int.class }, Integer.valueOf(row))).intValue();
	}

	static Object call(String name, Class<?>[] types, Object... args) {
		try {
			java.lang.reflect.Method method = Client.class.getDeclaredMethod(name, types);
			method.setAccessible(true);
			return method.invoke(client, args);
		} catch (Throwable error) {
			throw new IllegalStateException("cannot call Client." + name + ": " + error);
		}
	}

	static int chatLines() {
		int n = 0;
		for (int i = 0; i < client.messageText.length; i++) {
			if (client.messageText[i] != null) {
				n++;
			}
		}
		return n;
	}

	static void set(String key, String value) {
		List<PluginConfig.Item> items = entry.getConfig().getItems();
		for (int i = 0; i < items.size(); i++) {
			if (items.get(i).key.equals(key)) {
				check(entry.getConfig().set(items.get(i), value),
					"setting " + key + " to \"" + value + "\" is accepted");
				return;
			}
		}
		check(false, "there is a setting called " + key);
	}

	static PluginConfig.Item setting(String key) {
		List<PluginConfig.Item> items = entry.getConfig().getItems();
		for (int i = 0; i < items.size(); i++) {
			if (items.get(i).key.equals(key)) {
				return items.get(i);
			}
		}
		return null;
	}

	static boolean bool(String key) {
		PluginConfig.Item item = setting(key);
		return item != null && item.booleanValue();
	}

	static int number(String key) {
		PluginConfig.Item item = setting(key);
		return item == null ? -1 : item.intValue();
	}

	static String text(String key) {
		PluginConfig.Item item = setting(key);
		return item == null ? "" : item.stringValue();
	}

	static boolean hasChoice(String key, String choice) {
		PluginConfig.Item item = setting(key);
		if (item == null) {
			return false;
		}
		String[] choices = item.choices();
		for (int i = 0; i < choices.length; i++) {
			if (choices[i].equals(choice)) {
				return true;
			}
		}
		return false;
	}

	static void sleep(long ms) {
		try {
			Thread.sleep(ms);
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		}
	}

	static String read(String path) {
		try {
			return new String(java.nio.file.Files.readAllBytes(
				new java.io.File(System.getProperty("dp.root", "."), path).toPath()), "UTF-8");
		} catch (Throwable missing) {
			check(false, "cannot read " + path + " (" + missing + ")");
			return "";
		}
	}

	/** One drawn string, as the font saw it. */
	static final class Drawn {

		final int x;
		final int y;
		final int colour;
		final String text;

		Drawn(int x, int y, int colour, String text) {
			this.x = x;
			this.y = y;
			this.colour = colour;
			this.text = text;
		}

		public String toString() {
			return text + "@" + y;
		}
	}

	/** Paints nothing and records every call, because recording it IS the measurement. */
	static final class RecordingFont extends PixFont {

		static final int ADVANCE = 4;

		final List<Drawn> rows = new ArrayList<Drawn>();

		RecordingFont() {
			this.height = 12;
			java.util.Arrays.fill(this.charAdvance, ADVANCE);
		}

		int widthOf(String text) {
			return text == null ? 0 : text.length() * ADVANCE;
		}

		public int stringWid(String text) {
			return this.widthOf(text);
		}

		public int stringWidTag(String text) {
			return this.widthOf(text);
		}

		public void drawStringTag(int colour, int x, int y, boolean shadow, String text) {
			this.rows.add(new Drawn(x, y, colour, text));
		}

		public void drawString(int x, int colour, int y, String text) {
			this.rows.add(new Drawn(x, y, colour, text));
		}
	}
}
