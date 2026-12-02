// Driven by tools/clienttests/run_groundmarkerstest.py.
package jagex2.client.plugin.builtin;

import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.PluginApi;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginManager;

import static jagex2.client.plugin.builtin.MarkersTesting.*;

/**
 * Headless test for Ground markers, through a real Client and PluginManager.
 *
 * THE MENU IS THE CLIENT'S. A shift-right-click on bare ground is the client's own buildSwapMenu
 * over a menu holding nothing but Walk here, so the check that "Mark tile" appears is a check that
 * the client now asks the plugins about bare ground at all - before this round it returned early
 * for a menu with no target - and that it still opens the real menu when no plugin answers.
 *
 * THE TILE IS THE CLIENT'S TOO: the hover tile as the scene answers it, which arrives a frame late
 * and only while asked. So the checks draw frames with Shift held before they right-click, and one
 * checks that a right-click before the answer can be trusted offers nothing rather than a stale
 * tile somewhere else.
 */
public class GroundMarkersTest {

	static final int YELLOW = 0xFFFF00;
	static final int RED = 0xFF0000;
	static final int CYAN = 0x00FFFF;

	/** The world tile of the scene's middle tile, which is where the camera looks. */
	static final int WX = 3200;
	static final int WZ = 3200;

	static GroundMarkersPlugin plugin;

	public static void main(String[] args) {
		setUp("ground-markers");
		plugin = (GroundMarkersPlugin) plugin();
		System.out.println("1. the settings");
		settingTests();
		System.out.println("2. marking a tile with shift-right-click");
		markTests();
		System.out.println("3. on screen");
		drawTests();
		System.out.println("4. the label, the colour and unmarking");
		editTests();
		System.out.println("5. the minimap");
		minimapTests();
		System.out.println("6. the saved text, and a restart");
		savedTests();
		finish();
	}

	// ---------------------------------------------------------------- 1

	static void settingTests() {
		check(PluginApi.LEVEL >= 20, "the minimap layer and the bare-ground settings menu are API level 20");
		check(text("markers").length() == 0, "nothing is marked out of the box");
		check(text("colour").equals("FFFF00"), "new markers are yellow, RuneLite's colour");
		check(bool("rememberColour"), "each marker keeps its own colour");
		check(number("borderWidth") == 2 && number("fillOpacity") == GroundMarkersPlugin.DEFAULT_FILL,
			"a two-pixel outline over a light fill");
		check(bool("labels") && !bool("minimap"), "labels on, the minimap off");
		check(setting("colour").isColour(), "the colour is a swatch");
		check(setting("borderWidth").isInt() && setting("fillOpacity").isInt(), "the thickness and fill are numbers");
		check(setting("markers").isString(), "and the saved markers are text, to copy and paste");
		wordsCheck();
		int count = entry.getConfig().getItems().size();
		String readme = read("plugins/README.md");
		check(readme.indexOf("### Ground markers, Object markers, Player indicators and Entity hider, in detail") >= 0,
			"the README has a section for the round");
		check(readme.indexOf("Ground markers has seven settings") >= 0 && count == 7,
			"...and says how many settings Ground markers has, which is " + count);
	}

	// ---------------------------------------------------------------- 2

	/** Walk here alone: what the client's menu holds over a tile with nothing on it. */
	static void bareGround() {
		menu(new String[] { "Walk here" }, new int[] { Client.WALK_HERE_ACTION }, null,
			new int[] { 300 }, new int[] { 200 });
	}

	/** The cursor over a tile with Shift down for `frames` frames, as the client answers it. */
	static void hover(int tileX, int tileZ, int frames) {
		shift(true);
		client.hoverTileX = tileX;
		client.hoverTileZ = tileZ;
		for (int i = 0; i < frames; i++) {
			frame();
		}
	}

	static void markTests() {
		shift(false);
		for (int i = 0; i < 4; i++) {
			frame();
		}
		check(!manager.wantsHoverTile(),
			"WITHOUT SHIFT THE CURSOR'S TILE IS NOT ASKED FOR, so a player who never marks anything pays "
				+ "nothing for the scene's hit test");

		hover(MID_X, MID_Z, 1);
		check(manager.wantsHoverTile(), "with Shift held it is asked for");
		bareGround();
		check(!buildSwapMenu() && client.menuSize == 2 && client.menuAction[1] == Client.WALK_HERE_ACTION,
			"ONE FRAME IN, THE ANSWER CANNOT BE TRUSTED - it is whatever was last asked - so nothing is "
				+ "offered and the real menu opens untouched (" + menuText() + ")");

		hover(MID_X, MID_Z, GroundMarkersPlugin.FRESH_FRAMES);
		bareGround();
		check(buildSwapMenu(), "a few frames later, shift-right-click on bare ground opens the settings menu");
		int mark = row(GroundMarkersPlugin.MARK);
		check(mark > 0 && client.menuSize == 2, "...with Mark tile and Cancel in it (" + menuText() + ")");
		choose(mark);
		check(text("markers").equals(WX + "," + WZ + ",0,FFFF00"),
			"choosing it saves the tile in world coordinates, level and colour (" + text("markers") + ")");
		check(plugin.markers().size() == 1, "...and the plugin has one marker");

		// Marked: the rows are about the marker now, and Mark is not offered twice.
		bareGround();
		check(buildSwapMenu(), "shift-right-click on it again");
		check(row(GroundMarkersPlugin.MARK) < 0 && row(GroundMarkersPlugin.UNMARK) == client.menuSize - 1
				&& row(GroundMarkersPlugin.LABEL) > 0 && row(GroundMarkersPlugin.COLOUR) > 0,
			"...offers Unmark at the top, with Label and Colour under it (" + menuText() + ")");

		// The plugin off: the client's bare-ground path must leave the menu alone.
		manager.setEnabled(entry, false);
		bareGround();
		check(!buildSwapMenu() && client.menuSize == 2 && client.menuAction[1] == Client.WALK_HERE_ACTION,
			"with no plugin answering, bare ground opens the real menu exactly as before (" + menuText() + ")");
		manager.setEnabled(entry, true);
		plugin = (GroundMarkersPlugin) plugin();
		hover(MID_X, MID_Z, GroundMarkersPlugin.FRESH_FRAMES);

		// Not over the scene at all.
		client.hoverTileX = -1;
		client.hoverTileZ = -1;
		frame();
		bareGround();
		check(!buildSwapMenu(), "with the cursor over no tile, nothing is offered");
		shift(false);
		frame();
	}

	// ---------------------------------------------------------------- 3

	static void drawTests() {
		set("markers", WX + "," + WZ + ",0,FFFF00");
		set("fillOpacity", "0");
		frame();
		check(countNearTile(MID_X, MID_Z, 30, YELLOW) > 20, "a marked tile is outlined in its colour ("
			+ countNearTile(MID_X, MID_Z, 30, YELLOW) + " pixels)");
		check(countNearTile(MID_X + 3, MID_Z + 3, 12, YELLOW) == 0, "...and a tile three away is not");
		int thick = count(YELLOW);
		set("borderWidth", "1");
		frame();
		int thin = count(YELLOW);
		check(thick > thin, "the thickness setting reaches the outline (" + thin + " -> " + thick + ")");
		set("borderWidth", "2");

		// The fill, as a wash: a black viewport turns dark yellow under it, not yellow.
		set("fillOpacity", "120");
		frame();
		PluginContext ctx = context();
		ctx.projectTile(MID_X, MID_Z, 0);
		int centre = pixels[ctx.getProjectedY() * W + ctx.getProjectedX()] & 0xFFFFFF;
		check(centre != 0 && centre != YELLOW && (centre & 0xFF) == 0 && (centre >> 16) == (centre >> 8 & 0xFF),
			"the fill is see-through yellow over the tile's middle (" + Integer.toHexString(centre) + ")");
		set("fillOpacity", "0");
		frame();
		ctx.projectTile(MID_X, MID_Z, 0);
		check((pixels[ctx.getProjectedY() * W + ctx.getProjectedX()] & 0xFFFFFF) == 0, "...and no fill at 0");
		set("fillOpacity", Integer.toString(GroundMarkersPlugin.DEFAULT_FILL));

		// The colour: a marker keeps the one it was made in until the player says otherwise.
		set("colour", "FF0000");
		set("fillOpacity", "0");
		frame();
		check(countNearTile(MID_X, MID_Z, 30, YELLOW) > 20 && count(RED) == 0,
			"a new colour does not repaint a marker made in the old one");
		set("rememberColour", "false");
		frame();
		check(countNearTile(MID_X, MID_Z, 30, RED) > 20 && count(YELLOW) == 0,
			"...unless markers do not keep their own, and then all are the setting's");
		set("rememberColour", "true");
		set("colour", "FFFF00");

		// Another level's marker is not drawn on this one.
		set("markers", WX + "," + WZ + ",1,FFFF00");
		frame();
		check(count(YELLOW) == 0, "a tile marked upstairs is not drawn downstairs");
		set("markers", (WX + 60) + "," + WZ + ",0,FFFF00");
		frame();
		check(count(YELLOW) == 0, "nor one outside the loaded scene");
		set("markers", WX + "," + WZ + ",0,FFFF00");
	}

	// ---------------------------------------------------------------- 4

	static void editTests() {
		set("markers", WX + "," + WZ + ",0,FFFF00");
		hover(MID_X, MID_Z, GroundMarkersPlugin.FRESH_FRAMES);
		bareGround();
		buildSwapMenu();
		choose(row(GroundMarkersPlugin.LABEL));
		check(client.showSocialInput && client.socialInputType == Client.PLUGIN_INPUT,
			"Label tile opens the game's own input box");
		manager.onTextInput("Safe spot");
		check(text("markers").equals(WX + "," + WZ + ",0,FFFF00,Safe spot"),
			"what is typed is saved as the label (" + text("markers") + ")");
		shift(false);
		List<Drawn> drawn = frame();
		check(inColour(drawn, YELLOW).size() == 1 && "Safe spot".equals(inColour(drawn, YELLOW).get(0).text),
			"and drawn on the tile in its colour (" + drawn + ")");
		set("labels", "false");
		check(inColour(frame(), YELLOW).isEmpty(), "the labels switch takes it off");
		set("labels", "true");

		hover(MID_X, MID_Z, GroundMarkersPlugin.FRESH_FRAMES);
		bareGround();
		buildSwapMenu();
		choose(row(GroundMarkersPlugin.COLOUR));
		manager.onTextInput("cyan");
		check(text("markers").equals(WX + "," + WZ + ",0,00FFFF,Safe spot"),
			"Colour tile takes a colour by name (" + text("markers") + ")");
		bareGround();
		buildSwapMenu();
		choose(row(GroundMarkersPlugin.COLOUR));
		manager.onTextInput("FF8000");
		check(text("markers").indexOf(",FF8000,") > 0, "...or as hex");
		bareGround();
		buildSwapMenu();
		choose(row(GroundMarkersPlugin.COLOUR));
		manager.onTextInput("rde");
		check(text("markers").indexOf(",FF8000,") > 0, "and refuses what is not a colour, rather than turning it yellow");
		check(MarkerShapes.typedColour("#00ff00") == 0x00FF00 && MarkerShapes.typedColour("-0FF00") == -1
				&& MarkerShapes.typedColour("FFF") == -1,
			"a # is allowed, a sign or a short code is not");
		shift(false);
		frame();
		check(countNearTile(MID_X, MID_Z, 30, 0xFF8000) > 20, "the new colour is what is drawn");

		hover(MID_X, MID_Z, GroundMarkersPlugin.FRESH_FRAMES);
		bareGround();
		buildSwapMenu();
		choose(row(GroundMarkersPlugin.UNMARK));
		check(text("markers").length() == 0 && plugin.markers().isEmpty(), "Unmark tile takes it away");
		shift(false);
		frame();
		check(count(0xFF8000) == 0, "...off the screen too");
	}

	// ---------------------------------------------------------------- 5

	static void minimapTests() {
		PluginContext ctx = context();
		int[] me = ctx.projectMinimap(Client.localPlayer.field1157, Client.localPlayer.field1158);
		check(me != null && me[0] == 98 && me[1] == 79,
			"your own place on the minimap is the middle of your white dot, 98,79 ("
				+ (me == null ? "null" : me[0] + "," + me[1]) + ")");
		int[] north = ctx.projectMinimap(Client.localPlayer.field1157, Client.localPlayer.field1158 + 5 * 128);
		check(north != null && north[0] == 98 && north[1] == 79 - 20,
			"five tiles north is twenty pixels up with the map unturned ("
				+ (north == null ? "null" : north[0] + "," + north[1]) + ")");
		client.orbitCameraYaw = 512;
		int[] turned = ctx.projectMinimap(Client.localPlayer.field1157, Client.localPlayer.field1158 + 5 * 128);
		// 19 or 20: the sine table's quarter turn is 65535, not 65536, so the shift rounds it down.
		check(turned != null && turned[1] == 79 && Math.abs(turned[0] - 98) >= 19 && Math.abs(turned[0] - 98) <= 20,
			"...and to the side once the camera has turned a quarter ("
				+ (turned == null ? "null" : turned[0] + "," + turned[1]) + ")");
		client.orbitCameraYaw = 0;
		check(ctx.projectMinimap(Client.localPlayer.field1157 + 30 * 128, Client.localPlayer.field1158) == null,
			"thirty tiles away is off the round map");
		client.minimapType = 2;
		check(ctx.projectMinimap(Client.localPlayer.field1157, Client.localPlayer.field1158) == null,
			"and nothing is anywhere while the minimap is blacked out");
		client.minimapType = 0;

		set("markers", WX + "," + (WZ + 5) + ",0,FF0000");
		minimapFrame();
		check(count(mapPixels, RED) == 0, "with the minimap setting off, no dot");
		set("minimap", "true");
		minimapFrame();
		check(countNear(mapPixels, MAP_W, MAP_H, 98, 59, 1, RED) == 9,
			"on, a dot in the marker's colour where the tile is (" + countNear(mapPixels, MAP_W, MAP_H, 98, 59, 1, RED) + ")");
		set("markers", (WX + 30) + "," + WZ + ",0,FF0000");
		minimapFrame();
		check(count(mapPixels, RED) == 0, "and none for a tile off the map");
		set("minimap", "false");
		set("markers", "");
	}

	// ---------------------------------------------------------------- 6

	static void savedTests() {
		List<GroundMarkersPlugin.Marker> parsed = GroundMarkersPlugin.parse(
			"junk;3200,3201,0,-,Safe spot, by the door;1,2;3200,3201,0,FF0000;3201,3201,4,FF0000;3202,3202,2,00ff00");
		check(parsed.size() == 2, "a pasted list keeps what parses and skips the rest - junk, a short entry, "
			+ "a repeat and level 4 (" + parsed.size() + ")");
		check(parsed.get(0).label.equals("Safe spot, by the door") && parsed.get(0).colour == -1,
			"a label may hold commas, and '-' is no colour of its own");
		check(parsed.get(1).colour == 0x00FF00 && parsed.get(1).level == 2, "lower-case hex reads");
		check(GroundMarkersPlugin.format(parsed).equals("3200,3201,0,-,Safe spot, by the door;3202,3202,2,00FF00"),
			"and it writes back the way it reads (" + GroundMarkersPlugin.format(parsed) + ")");
		check(MarkerShapes.clean("a;b\nc").equals("a b c"), "a label cannot carry the separator or a new line");

		// A RESTART: the saved text is in plugins.dat with the other settings, so a reload reads it back.
		plugin.mark(WX + 1, WZ, 0);
		String saved = text("markers");
		manager.reload();
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("ground-markers")) {
				entry = e;
			}
		}
		check(text("markers").equals(saved) && saved.length() > 0,
			"a marker survives a restart (" + text("markers") + ")");
	}
}
