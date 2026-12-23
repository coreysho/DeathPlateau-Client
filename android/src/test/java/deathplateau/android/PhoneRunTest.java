package deathplateau.android;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.time.Duration;
import java.util.function.BooleanSupplier;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.GraphicsMode;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.TextView;
import android.app.AlertDialog;
import android.content.DialogInterface;

import org.robolectric.shadows.ShadowAlertDialog;

import jagex2.client.Client;
import jagex2.client.GameShell;
import jagex2.client.MenuSwaps;
import jagex2.client.QolSettings;
import jagex2.client.SettingsProfiles;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginManager;
import jagex2.client.worldmap.MapGeometry;
import jagex2.client.worldmap.MapLabels;
import jagex2.client.worldmap.MapOrb;
import jagex2.client.worldmap.MapSquare;
import jagex2.client.worldmap.WorldMap;
import jagex2.config.Component;

/**
 * THE APP, PLAYED. The real GameActivity on a pretend 2400x1080 phone, with the unchanged client
 * inside it, logged in to a local engine - the same arrangement as tools/clienttests, and the same
 * engine. Nothing in the game is stubbed: every press below goes through GameView's touch and
 * keyboard handling, which is the code a player's fingers reach.
 *
 * Checks, each printed ok/FAIL:
 *   - the title screen draws, and a typed name and password reach the login box
 *   - a tap on the ENTER button logs in
 *   - holding a finger still opens the right-click menu, and a tap elsewhere closes it
 *   - one finger swiped across the game world turns the camera (Old School mobile's control),
 *     and the same swipe over the inventory does not
 *   - two fingers dragged sideways turn the camera; spread apart they zoom in
 *   - the Shift button: on, holding a finger on something offers its left-click swaps and a tap on
 *     one sets it, and a tap on an item drops it; off, or after leaving the app, neither happens
 *   - typed chat reaches the chat line and backspace takes it away again
 *   - the resizable layout takes the phone's shape (1118x503 here), and fixed comes back to 765x503
 *   - the plugin panel (the desktop's plugin sidebar): its button opens it with every plugin listed;
 *     a plugin's switch, a plugin's own setting, a DP setting, the layout buttons and the profiles
 *     (new, use, delete) all work by touch; the pages tab lists the plugins' pages; Back closes it
 *   - the world map: the minimap's orb opens it on the player with the ground drawn; a finger
 *     drags it, two pinch it, zoomed right out every square in view is drawn and stays, search finds a place, the floor and underground buttons move it,
 *     Me comes back, and Back and the close button shut it
 *   - the plugin hub, from an index served here: a plugin with a phone build installs (the phone
 *     build is what is fetched), loads, turns on and is removed again; one without is listed with
 *     nothing to press
 *
 * Screenshots of what the phone shows go to build/reports/phone. Skipped without an engine; see
 * android/build.gradle for how to point it at one.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PhoneRunTest {

	private static final int PHONE_W = 2400;
	private static final int PHONE_H = 1080;

	private Game game;
	private GameView view;
	private File out;
	private int failures;

	@Test
	public void playsOnAPhone() throws Exception {
		String rsan = System.getProperty("dp.rsan");
		assumeTrue("no engine given (-PdpEnginePort); skipped", rsan != null);
		Client.LOGIN_RSAN = new BigInteger(rsan);
		this.out = new File(System.getProperty("dp.out"));
		this.out.mkdirs();
		// The hub reads this index rather than the real one: it serves a plugin of the test's own.
		ServerSocket hubServer = this.serveHub();

		GameActivity activity = Robolectric.buildActivity(GameActivity.class).setup().get();
		this.game = Game.get(activity);
		this.view = (GameView) find(activity.getWindow().getDecorView(), GameView.class);
		// No real surface in a test: say what size it would be, which places the game on it.
		this.game.screen.surface(null, PHONE_W, PHONE_H);

		this.waitFor("the client", 30000, () -> this.game.client() != null);
		Client c = this.game.client();
		this.waitFor("the title screen", 180000, () -> c.titleScreenState == 0 && c.imageTitle4 != null && c.fps > 0);
		this.pause(1500);
		this.shot("title");
		this.check("the game is the fixed 765x503 on a phone that is wider", this.game.screen.width() == 765 && c.getWidth() == 765);

		String user = "and" + (System.currentTimeMillis() / 1000 % 1000000);
		this.typeLogin(user);
		this.check("typed name and password reached the login box (" + c.username + ")",
			user.equals(c.username) && "phone123".equals(c.password));
		this.shot("login");

		this.enter(c);
		this.check("a tap on ENTER logged in", c.ingame);
		this.pause(4000);
		this.shot("ingame_fixed");

		// A new account starts in the character designer, which holds the camera still: Accept it.
		if (c.viewportInterfaceId != -1) {
			// The tutorial's "To talk, start each line... Click to continue" box takes the first
			// left click anywhere, as it does on a desktop (Client: modalMessage), so it goes first.
			if (c.modalMessage != null) {
				this.tap(260, 420);
				this.waitFor("the message box to go", 3000, () -> c.modalMessage == null);
				this.check("a tap dismissed \"Click to continue\"", c.modalMessage == null);
			}
			// Then one tap on Accept, not one of several.
			this.tap(260, 286);
			this.waitFor("the designer to close", 8000, () -> c.viewportInterfaceId == -1);
			this.check("a tap on Accept closed the character designer", c.viewportInterfaceId == -1);
			this.pause(1500);
			this.shot("designed");
		}

		// Out of the tutorial, for the inventory shiftButton needs: the tabs come at the next login.
		// Typed now, before any tap reaches the world. The camera starts at a random angle, so a tap
		// can land on the door or the guide, and Space then answers the dialogue that opens instead
		// of going into the command.
		this.typeText("::setvar tutorial 1000\n");
		this.waitFor("the server's answer", 5000, () -> c.modalMessage != null && c.modalMessage.contains("tutorial"));
		this.tap(260, 420);
		this.waitFor("the message box to go", 3000, () -> c.modalMessage == null);

		// A finger held still on the scene: the menu of options.
		this.hold(256, 170);
		this.waitFor("the menu", 3000, () -> c.menuVisible);
		this.check("holding a finger still opened the menu", c.menuVisible);
		this.pause(500);
		this.shot("hold_menu");
		this.tap(60, 300);
		this.waitFor("the menu to close", 3000, () -> !c.menuVisible);
		this.check("a tap elsewhere closed it", !c.menuVisible);

		// One finger swiped across the world turns the camera, as on Old School mobile.
		int yaw = c.orbitCameraYaw;
		this.swipe(150, 170, 350, 170, 8);
		this.pause(1000);
		this.check("one finger swiped across the world turned the camera (" + yaw + " -> " + c.orbitCameraYaw + ")", c.orbitCameraYaw != yaw);
		this.check("and opened no menu", !c.menuVisible);
		// The same swipe over the inventory is the left button dragged, as it always was.
		yaw = c.orbitCameraYaw;
		this.swipe(590, 300, 700, 300, 8);
		this.pause(1000);
		this.check("the same swipe over the inventory left the camera alone (" + yaw + " -> " + c.orbitCameraYaw + ")", c.orbitCameraYaw == yaw);

		// Two fingers: sideways turns the camera, apart zooms in.
		yaw = c.orbitCameraYaw;
		this.twoFingers(200, 170, 300, 170, 330, 170, 430, 170, 8);
		this.pause(1000);
		this.check("two fingers dragged sideways turned the camera (" + yaw + " -> " + c.orbitCameraYaw + ")", c.orbitCameraYaw != yaw);
		int zoom = c.cameraZoomOffset;
		int notches = this.view.wheelNotches;
		this.twoFingers(230, 170, 280, 170, 170, 170, 340, 170, 8);
		this.pause(1000);
		System.out.println("     pinch: " + (this.view.wheelNotches - notches) + " wheel notches sent");
		this.check("spreading two fingers zoomed in (" + zoom + " -> " + c.cameraZoomOffset + ")", c.cameraZoomOffset > zoom);
		this.shot("camera");

		// The keyboard: what is typed goes to the chat line, backspace takes it off.
		this.typeText("hi phone");
		this.pause(600);
		this.check("typed chat reached the chat line (" + c.chatTyped + ")", "hi phone".equals(c.chatTyped));
		this.shot("chat_typed");
		for (int i = 0; i < 8; i++) {
			this.view.type('\b');
		}
		this.pause(600);
		this.check("backspace took it away", c.chatTyped.isEmpty());

		// Resizable: the phone's own shape.
		c.setDisplayMode(1);
		this.waitFor("the resizable layout", 10000, () -> c.isResizable() && this.game.screen.width() > 765);
		this.pause(3000);
		int want = Math.round(503f * PHONE_W / PHONE_H);
		this.check("resizable fills the phone (" + this.game.screen.width() + "x" + this.game.screen.height() + ", want " + want + "x503)",
			this.game.screen.width() == want && c.getWidth() == want);
		this.shot("ingame_resizable");
		this.hold(want / 2, 200);
		this.waitFor("the menu", 3000, () -> c.menuVisible);
		this.check("holding still opens the menu in resizable too", c.menuVisible);
		this.shot("resizable_menu");
		this.tap(want / 2 - 200, 120);
		this.waitFor("the menu to close", 3000, () -> !c.menuVisible);
		yaw = c.orbitCameraYaw;
		this.swipe(want / 2 - 150, 200, want / 2 + 50, 200, 8);
		this.pause(1000);
		this.check("a swipe on the world turns the camera in resizable too (" + yaw + " -> " + c.orbitCameraYaw + ")", c.orbitCameraYaw != yaw);

		c.setDisplayMode(0);
		this.waitFor("the fixed layout", 10000, () -> !c.isResizable() && this.game.screen.width() == 765);
		this.check("fixed comes back at 765x503", this.game.screen.width() == 765 && c.getWidth() == 765);

		this.pluginPanel(activity, c);
		this.hubPlugins(activity, c);
		this.worldMap(activity, c);
		this.shiftButton(activity, c, user);
		hubServer.close();

		System.out.println(this.failures == 0 ? "ALL PASS" : this.failures + " FAILED");
		assertEquals("checks failed; see the lines above", 0, this.failures);
	}

	private void typeLogin(String user) {
		this.typeText(user);
		this.view.type('\n');
		this.typeText("phone123");
		this.pause(800);
	}

	/** Taps ENTER (and the button for a new name) on the login box until the game is up. */
	private void enter(Client c) {
		int[][] buttons = { { 765 / 2, 503 / 2 + 95 }, { 765 / 2 - 80, 503 / 2 + 70 } };
		long giveUp = System.currentTimeMillis() + 120000;
		for (int i = 0; !(c.ingame && c.sceneState == 2); i++) {
			assertTrue("never got in: " + c.loginMessage0 + " " + c.loginMessage1, System.currentTimeMillis() < giveUp);
			this.tap(buttons[i % 2][0], buttons[i % 2][1]);
			try {
				this.waitFor("the game", 15000, () -> c.ingame && c.sceneState == 2);
			} catch (AssertionError e) {
				System.out.println("   not in yet: " + c.loginMessage0 + " " + c.loginMessage1);
			}
		}
	}

	// ------------------------------------------------------------------ the Shift button

	/** Where the inventory's first slot is, in the fixed layout. */
	private static final int SLOT_X = 579;
	private static final int SLOT_Y = 229;
	private static final int INVENTORY = 3214;

	/** The menu's "Left-click <verb> <target>" row, or -1: only the menu Shift opens has one. */
	private static int swapRow(Client c) {
		for (int i = 1; i < c.menuSize; i++) {
			if (c.menuOption[i].startsWith("Left-click ") && !c.menuOption[i].startsWith("Left-click " + MenuSwaps.WALK)) {
				return i;
			}
		}
		return -1;
	}

	private static boolean hasRow(Client c, String start) {
		for (int i = 1; i < c.menuSize; i++) {
			if (c.menuOption[i].startsWith(start)) {
				return true;
			}
		}
		return false;
	}

	/** What is in an inventory slot, as the client keeps it: 0 is empty. */
	private static int held(int slot) {
		return Component.get(INVENTORY).invSlotObjId[slot];
	}

	/** A finger has no Shift, so a button holds it: everything the game does with Shift, by touch. */
	private void shiftButton(GameActivity activity, Client c, String user) throws Exception {
		final View shift = activity.getWindow().getDecorView().findViewWithTag("key:shift");
		this.check("Shift starts off", !shift.isSelected() && c.actionKey[GameShell.KEY_SHIFT] == 0);

		// Log in again for the side tabs, now that the account is past the tutorial.
		if (c.modalMessage != null) {
			this.tap(260, 420);
		}
		this.tap(641, 484);
		this.waitFor("the logout tab", 3000, () -> c.selectedTab == 10);
		this.pause(500);
		this.tap(641, 376);
		this.waitFor("the title screen again", 15000, () -> !c.ingame);
		this.check("the logout button logged out", !c.ingame);
		this.pause(1000);
		this.typeLogin(user);
		this.enter(c);
		this.pause(4000);

		// A development engine lets anyone give themselves an item.
		this.typeText("::give bucket_empty 2\n");
		this.waitFor("two buckets", 5000, () -> held(0) > 0 && held(1) > 0);

		this.hold(SLOT_X, SLOT_Y);
		this.waitFor("the item's menu", 3000, () -> c.menuVisible);
		this.check("with Shift off, holding on an item opens its ordinary menu", c.menuVisible && hasRow(c, "Drop ") && swapRow(c) == -1);
		this.tap(60, 300);
		this.waitFor("the menu to close", 3000, () -> !c.menuVisible);

		shift.performClick();
		this.pause(300);
		this.check("a tap on the button holds Shift", shift.isSelected() && c.actionKey[GameShell.KEY_SHIFT] == 1);
		// Phone keyboards press and let go of their own Shift around a capital letter.
		this.view.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_SHIFT_LEFT));
		this.view.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_SHIFT_LEFT));
		this.check("and the phone keyboard's own Shift does not let it go", c.actionKey[GameShell.KEY_SHIFT] == 1);

		this.hold(SLOT_X, SLOT_Y);
		this.waitFor("the swap menu", 3000, () -> c.menuVisible);
		final int row = swapRow(c);
		this.check("holding on the item now offers its left-click swaps (" + (row < 0 ? "none" : c.menuOption[row]) + ")", row > 0);
		this.shot("shift_menu");
		int swaps = MenuSwaps.count();
		if (row > 0) {
			// The sidebar's menu area starts at 553,205; rows are drawn from the bottom of the list up.
			this.tap(553 + c.menuX + c.menuWidth / 2, 205 + c.menuY + 31 + (c.menuSize - 1 - row) * 15 - 4);
			this.waitFor("the menu to close", 3000, () -> !c.menuVisible);
		}
		this.check("and a tap on one set it (" + (MenuSwaps.count() == 0 ? "none" : MenuSwaps.verb(0) + " on " + MenuSwaps.target(0)) + ")",
			MenuSwaps.count() == swaps + 1);
		while (MenuSwaps.count() > swaps) {
			MenuSwaps.remove(MenuSwaps.kindTag(MenuSwaps.count() - 1), MenuSwaps.target(MenuSwaps.count() - 1));
		}
		this.check("and dropped nothing", held(0) > 0);

		this.tap(SLOT_X, SLOT_Y);
		this.waitFor("the drop", 5000, () -> held(0) <= 0);
		this.check("a tap on the item dropped it", held(0) <= 0 && held(1) > 0);

		shift.performClick();
		this.pause(300);
		this.check("a second tap on the button lets Shift go", !shift.isSelected() && c.actionKey[GameShell.KEY_SHIFT] == 0);
		this.tap(SLOT_X + 42, SLOT_Y);
		this.pause(1500);
		this.check("and a tap on an item no longer drops it", held(1) > 0);
		if (c.objSelected == 1) {
			this.tap(SLOT_X + 42, SLOT_Y + 200); // put the "Use" the tap began away again
		}

		// Leaving the app lets go of every key; the button must not say otherwise.
		shift.performClick();
		activity.onPause();
		this.check("leaving the app turns it off", !shift.isSelected() && c.actionKey[GameShell.KEY_SHIFT] == 0);
		activity.onResume();
		this.pause(500);
	}

	// ------------------------------------------------------------------ the world map

	/** The world map screen: opened from the minimap's orb, as on Old School mobile. */
	private void worldMap(GameActivity activity, Client c) throws Exception {
		final MapScreen map = activity.map;
		// The orb, bottom right of the minimap's panel (MapOrb.CENTRE_X/Y from Client.MAP_X, 4).
		this.tap(545 + MapOrb.CENTRE_X, 4 + MapOrb.CENTRE_Y);
		this.waitFor("the map", 5000, () -> map.isOpen());
		this.check("a tap on the minimap's world map orb opened the map", map.isOpen());
		this.layOut(map);
		this.waitFor("the map to find the player", 5000, () -> map.playerX >= 0 && map.centreX == map.playerX);
		this.check("it opened on the player (" + map.centreX + ", " + map.centreZ + " and they are at " + c.playerTileX() + ", " + c.playerTileZ() + ")",
			map.centreX == c.playerTileX() && map.centreZ == c.playerTileZ());
		this.settle(map);
		Bitmap drawn = this.drawMap(map);
		int lit = this.lit(drawn);
		this.check("the ground round the player is drawn (" + map.mapView().drawnSquares + " squares, " + lit + " of the middle's samples not black)",
			map.mapView().drawnSquares > 0 && lit > 100);
		this.mapShot("map_open", map);

		// One finger drags it: dragging left shows what is east.
		int x = map.centreX;
		int z = map.centreZ;
		this.drag(map.mapView(), 1400, 540, 1000, 340);
		int want = x + 400 / map.zoom;
		this.check("dragging left and up moved the map east and south (" + x + "," + z + " -> " + map.centreX + "," + map.centreZ + ")",
			map.centreX == want && map.centreZ == z - 200 / map.zoom);

		// Two pinch it.
		int zoom = map.zoom;
		this.pinch(map.mapView(), 1200, 540, 150, 450);
		this.check("spreading two fingers zoomed in (" + zoom + " -> " + map.zoom + " pixels a tile)", map.zoom > zoom);
		zoom = map.zoom;
		this.pinch(map.mapView(), 1200, 540, 450, 150);
		this.check("and pinching them together zoomed out again (" + zoom + " -> " + map.zoom + ")", map.zoom < zoom);

		this.wideMap(map, c);

		// Search: a place by its name.
		EditText search = (EditText) map.findViewWithTag("map:search");
		search.setText("lumbridge");
		search.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
		this.waitFor("the search", 5000, () -> !map.hits().isEmpty());
		int at = -1;
		for (int i = 0; i < MapLabels.NAME.length; i++) {
			if (MapLabels.NAME[i].equalsIgnoreCase("Lumbridge")) {
				at = i;
			}
		}
		final int lumbridge = at;
		this.check("searching \"lumbridge\" went to Lumbridge (" + map.foundText() + ")",
			lumbridge >= 0 && map.centreX == MapLabels.X[lumbridge] && map.centreZ == MapLabels.Z[lumbridge]);
		this.layOut(map);
		this.settle(map);
		this.mapShot("map_lumbridge", map);

		// Floors, and the other band.
		map.findViewWithTag("map:floor-up").performClick();
		this.check("+ showed the floor above", map.level == 1);
		map.findViewWithTag("map:floor-down").performClick();
		this.check("and - came back down", map.level == 0);
		map.findViewWithTag("map:depth").performClick();
		this.check("Underground went under (" + map.centreZ + ")", MapGeometry.isUnderground(map.centreZ));
		this.settle(map);
		this.mapShot("map_underground", map);
		map.findViewWithTag("map:depth").performClick();
		this.check("and Surface came back up (" + map.centreZ + ")", !MapGeometry.isUnderground(map.centreZ));

		map.findViewWithTag("map:me").performClick();
		this.check("Me went back to the player", map.centreX == c.playerTileX() && map.centreZ == c.playerTileZ());

		activity.onBackPressed();
		this.pause(300);
		this.check("Back closed the map", !map.isOpen());
		this.tap(545 + MapOrb.CENTRE_X, 4 + MapOrb.CENTRE_Y);
		this.waitFor("the map again", 5000, () -> map.isOpen());
		this.check("and the orb opens it again", map.isOpen());
		map.findViewWithTag("map:close").performClick();
		this.check("the close button shuts it", !map.isOpen());
	}

	/**
	 * Zoomed right out, where a phone shows far more squares than WorldMap keeps: every one of them
	 * has to come in AND STAY. The map once kept 64 of its own, so the later squares pushed the
	 * earlier ones off a screen they were still on, and most of it was black (DeathPlateau-Bugs#287).
	 */
	private void wideMap(MapScreen map, Client c) throws Exception {
		// Mid-pinch, before the fingers lift: the map asks for what the zoom is heading to, not for
		// half the world, which is a queue the squares on the screen would then wait behind.
		long t = SystemClock.uptimeMillis();
		int cx = 1200;
		int cy = 540;
		this.to(map.mapView(), MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, cx - 700, cy, 0));
		this.to(map.mapView(), rawTwo(t, t + 10, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), cx - 700, cy, cx + 700, cy));
		for (int i = 1; i <= 12; i++) {
			int half = 700 - 50 * i;
			this.to(map.mapView(), rawTwo(t, t + 10 + i * 16, MotionEvent.ACTION_MOVE, cx - half, cy, cx + half, cy));
		}
		this.drawMap(map);
		int queued = this.queuedSquares(c.worldMap);
		int most = (PHONE_W / (MapSquare.SQUARE * MapScreen.ZOOMS[0]) + 2) * (PHONE_H / (MapSquare.SQUARE * MapScreen.ZOOMS[0]) + 2);
		this.check("a hard pinch out asks for no more squares than the widest zoom shows (" + queued + " queued, " + most + " at most)", queued <= most);
		this.to(map.mapView(), rawTwo(t, t + 220, MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), cx - 100, cy, cx + 100, cy));
		this.to(map.mapView(), MotionEvent.obtain(t, t + 240, MotionEvent.ACTION_UP, cx - 100, cy, 0));
		this.check("and it zoomed right out (" + map.zoom + " pixels a tile)", map.zoom == MapScreen.ZOOMS[0]);

		this.settle(map);
		int cell = MapSquare.SQUARE * map.zoom;
		int originX = MapGeometry.originAcross(PHONE_W, map.centreX, map.zoom);
		int originZ = MapGeometry.originDown(PHONE_H, map.centreZ, map.zoom);
		int inView = 0;
		for (int x = Math.floorDiv(-originX, cell); x <= Math.floorDiv(PHONE_W - originX, cell); x++) {
			for (int z = Math.floorDiv(originZ - PHONE_H, cell); z <= Math.floorDiv(originZ, cell); z++) {
				inView += c.worldMap.exists(x, z) ? 1 : 0;
			}
		}
		this.check("the widest zoom shows more squares than WorldMap keeps, or this proves nothing (" + inView + ")", inView > 64);
		// Several draws, because the fault was a map that kept changing its mind.
		int fewest = Integer.MAX_VALUE;
		int darkest = Integer.MAX_VALUE;
		for (int i = 0; i < 8; i++) {
			darkest = Math.min(darkest, this.lit(this.drawMap(map)));
			fewest = Math.min(fewest, map.mapView().drawnSquares);
			this.pause(150);
		}
		this.mapShot("map_widest", map);
		this.check("zoomed right out, every square in view is drawn and stays drawn (" + fewest + " of " + inView + ")", fewest >= inView);
		this.check("and there is ground on them, not black (" + darkest + " of the middle's 2550 samples)", darkest > 2300);
	}

	/** How many samples of the middle of the screen have something drawn on them, of 2550. */
	private int lit(Bitmap drawn) {
		int lit = 0;
		for (int y = PHONE_H / 4; y < PHONE_H * 3 / 4; y += 16) {
			for (int x = PHONE_W / 4; x < PHONE_W * 3 / 4; x += 16) {
				lit += (drawn.getPixel(x, y) & 0xFFFFFF) != 0 ? 1 : 0;
			}
		}
		return lit;
	}

	private int queuedSquares(WorldMap map) throws Exception {
		java.lang.reflect.Field queued = WorldMap.class.getDeclaredField("queued");
		queued.setAccessible(true);
		return ((java.util.Set) queued.get(map)).size();
	}

	/**
	 * Until the squares in view have all come in: a square is drawn on the game thread once its
	 * files arrive, one a frame, so the screen fills over a few seconds. Done when the count has
	 * stopped rising for three seconds (or a minute has gone).
	 */
	private void settle(MapScreen map) {
		long giveUp = System.currentTimeMillis() + 60000;
		int was = -1;
		long since = System.currentTimeMillis();
		while (System.currentTimeMillis() < giveUp) {
			this.drawMap(map);
			int now = map.mapView().drawnSquares;
			if (now != was) {
				was = now;
				since = System.currentTimeMillis();
			} else if (now > 0 && System.currentTimeMillis() - since > 3000) {
				return;
			}
			this.pause(250);
		}
	}

	/** The map at the pretend phone's size: Robolectric lays the window out smaller than a phone. */
	private void layOut(View v) {
		v.measure(View.MeasureSpec.makeMeasureSpec(PHONE_W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(PHONE_H, View.MeasureSpec.EXACTLY));
		v.layout(0, 0, PHONE_W, PHONE_H);
	}

	private Bitmap drawMap(MapScreen map) {
		this.layOut(map);
		Bitmap b = Bitmap.createBitmap(PHONE_W, PHONE_H, Bitmap.Config.ARGB_8888);
		map.draw(new Canvas(b));
		return b;
	}

	private void mapShot(String name, MapScreen map) throws Exception {
		Bitmap full = this.drawMap(map);
		Bitmap half = Bitmap.createScaledBitmap(full, PHONE_W / 2, PHONE_H / 2, true);
		save(half, new File(this.out, name + "_phone.png"));
		System.out.println("     shot " + name);
	}

	/** One finger across a view, in its own pixels. */
	private void drag(View v, int ax, int ay, int bx, int by) {
		long t = SystemClock.uptimeMillis();
		this.to(v, MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, ax, ay, 0));
		for (int i = 1; i <= 10; i++) {
			this.to(v, MotionEvent.obtain(t, t + i * 16, MotionEvent.ACTION_MOVE, ax + (bx - ax) * i / 10f, ay + (by - ay) * i / 10f, 0));
		}
		this.to(v, MotionEvent.obtain(t, t + 200, MotionEvent.ACTION_UP, bx, by, 0));
	}

	/** Two fingers either side of (cx, cy), from this far apart to that far apart, in a view's pixels. */
	private void pinch(View v, int cx, int cy, int from, int to) {
		long t = SystemClock.uptimeMillis();
		this.to(v, MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, cx - from / 2f, cy, 0));
		this.to(v, rawTwo(t, t + 10, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), cx - from / 2f, cy, cx + from / 2f, cy));
		for (int i = 1; i <= 12; i++) {
			float half = (from + (to - from) * i / 12f) / 2f;
			this.to(v, rawTwo(t, t + 10 + i * 16, MotionEvent.ACTION_MOVE, cx - half, cy, cx + half, cy));
		}
		this.to(v, rawTwo(t, t + 220, MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), cx - to / 2f, cy, cx + to / 2f, cy));
		this.to(v, MotionEvent.obtain(t, t + 240, MotionEvent.ACTION_UP, cx - to / 2f, cy, 0));
	}

	private static MotionEvent rawTwo(long down, long at, int action, float ax, float ay, float bx, float by) {
		MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[2];
		MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[2];
		for (int i = 0; i < 2; i++) {
			props[i] = new MotionEvent.PointerProperties();
			props[i].id = i;
			props[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
			coords[i] = new MotionEvent.PointerCoords();
			coords[i].x = i == 0 ? ax : bx;
			coords[i].y = i == 0 ? ay : by;
			coords[i].pressure = 1f;
			coords[i].size = 1f;
		}
		return MotionEvent.obtain(down, at, action, 2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0);
	}

	private void to(View v, MotionEvent e) {
		v.dispatchTouchEvent(e);
		e.recycle();
		shadowOf(Looper.getMainLooper()).idle();
	}

	// ------------------------------------------------------------------ the plugin panel

	/** The desktop's plugin sidebar as the phone has it: opened, used and closed by touch. */
	private void pluginPanel(GameActivity activity, Client c) throws Exception {
		final PluginPanel panel = activity.panel;
		final PluginManager m = c.plugins;
		this.check("the game has its plugins on a phone (" + m.getPlugins().size() + ")", !m.getPlugins().isEmpty());

		activity.getWindow().getDecorView().findViewWithTag("panel:open").performClick();
		this.waitFor("the panel", 5000, () -> panel.isOpen() && panel.findViewWithTag("plugin:" + m.getPlugins().get(0).key) != null);
		int rows = 0;
		for (PluginManager.Entry e : m.getPlugins()) {
			if (panel.findViewWithTag("plugin:" + e.key) != null) {
				rows++;
			}
		}
		this.check("the plugins button opened the panel with a row for each plugin (" + rows + " of " + m.getPlugins().size() + ")",
			rows == m.getPlugins().size());
		this.panelShot("panel_plugins", panel);

		// A plugin's switch turns it off and on.
		final PluginManager.Entry first = m.getPlugins().get(0);
		final boolean was = first.isEnabled();
		((View) panel.findViewWithTag("plugin-switch:" + first.key)).performClick();
		this.waitFor("the plugin to switch", 5000, () -> first.isEnabled() != was);
		this.check("a plugin's switch turned " + first.name + (was ? " off" : " on"), first.isEnabled() != was);
		this.waitFor("the list to catch up", 5000, () -> {
			View sw = panel.findViewWithTag("plugin-switch:" + first.key);
			return sw instanceof CompoundButton && ((CompoundButton) sw).isChecked() == first.isEnabled();
		});
		((View) panel.findViewWithTag("plugin-switch:" + first.key)).performClick();
		this.waitFor("the plugin to switch back", 5000, () -> first.isEnabled() == was);
		this.check("and back" + (was ? " on" : " off"), first.isEnabled() == was);

		// A plugin's own settings: flip a yes/no setting, then put it back.
		PluginManager.Entry withSwitch = null;
		PluginConfig.Item flag = null;
		for (PluginManager.Entry e : m.getPlugins()) {
			if (!e.isEnabled()) {
				continue;
			}
			for (PluginConfig.Item item : e.getConfig().getItems()) {
				if (item.isBoolean()) {
					withSwitch = e;
					flag = item;
					break;
				}
			}
			if (flag != null) {
				break;
			}
		}
		this.check("some plugin has a yes/no setting to try", flag != null);
		if (flag != null) {
			final PluginConfig.Item item = flag;
			final boolean before = item.booleanValue();
			panel.plugins.openSettings(withSwitch.key);
			this.waitFor("the settings page", 5000, () -> panel.findViewWithTag("item:" + item.key) != null);
			this.panelShot("panel_settings", panel);
			((View) panel.findViewWithTag("item:" + item.key)).performClick();
			this.waitFor("the setting to change", 5000, () -> item.booleanValue() != before);
			this.check("tapping \"" + item.name + "\" in " + withSwitch.name + "'s settings changed it", item.booleanValue() != before);
			this.waitFor("the page to catch up", 5000, () -> {
				View r = panel.findViewWithTag("item:" + item.key);
				return r != null && ((CompoundButton) findIn(r, CompoundButton.class)).isChecked() == item.booleanValue();
			});
			((View) panel.findViewWithTag("item:" + item.key)).performClick();
			this.waitFor("the setting to change back", 5000, () -> item.booleanValue() == before);
			this.check("and tapping it again put it back", item.booleanValue() == before);
			this.check("Back left the settings page for the list", panel.back() && panel.findViewWithTag("settings:back") == null && panel.isOpen());
		}

		// The DP settings (F9 in game).
		panel.findViewWithTag("tab:" + PluginPanel.SETTINGS).performClick();
		this.waitFor("the DP settings", 5000, () -> panel.findViewWithTag("qol:" + QolSettings.ROOFS_OFF) != null);
		final boolean roofs = QolSettings.on(QolSettings.ROOFS_OFF);
		((View) panel.findViewWithTag("qol:" + QolSettings.ROOFS_OFF)).performClick();
		this.waitFor("the setting", 5000, () -> QolSettings.on(QolSettings.ROOFS_OFF) != roofs);
		this.check("the DP settings tab switched \"" + QolSettings.label(QolSettings.ROOFS_OFF) + "\"", QolSettings.on(QolSettings.ROOFS_OFF) != roofs);
		this.panelShot("panel_dp_settings", panel);
		this.waitFor("the tab to catch up", 5000, () -> {
			View r = panel.findViewWithTag("qol:" + QolSettings.ROOFS_OFF);
			return r != null && ((CompoundButton) findIn(r, CompoundButton.class)).isChecked() == QolSettings.on(QolSettings.ROOFS_OFF);
		});
		((View) panel.findViewWithTag("qol:" + QolSettings.ROOFS_OFF)).performClick();
		this.waitFor("the setting back", 5000, () -> QolSettings.on(QolSettings.ROOFS_OFF) == roofs);
		this.check("and back", QolSettings.on(QolSettings.ROOFS_OFF) == roofs);

		// The pages the plugins add (the XP tracker, notes and the rest).
		panel.findViewWithTag("tab:" + PluginPanel.PAGES).performClick();
		this.waitFor("the pages", 8000, () -> !panel.pages.titles().isEmpty() && panel.findViewWithTag("page-rows") != null);
		this.check("the pages tab lists the plugins' pages " + panel.pages.titles(), !panel.pages.titles().isEmpty());
		this.panelShot("panel_pages", panel);

		// Display: the layout buttons.
		panel.findViewWithTag("tab:" + PluginPanel.DISPLAY).performClick();
		this.waitFor("the display tab", 5000, () -> panel.findViewWithTag("display-mode:1") != null);
		panel.findViewWithTag("display-mode:1").performClick();
		this.waitFor("the resizable layout", 10000, () -> c.isResizable() && this.game.screen.width() > 765);
		this.check("the display tab's Resizable button made the game resizable", c.isResizable());
		this.pause(2000);
		this.panelShot("panel_display", panel);
		this.waitFor("the display tab to catch up", 5000, () -> panel.findViewWithTag("display-mode:0") != null);
		panel.findViewWithTag("display-mode:0").performClick();
		this.waitFor("the fixed layout", 10000, () -> !c.isResizable() && this.game.screen.width() == 765);
		this.check("and Fixed brought it back", !c.isResizable());

		// Profiles: make one, switch to it, switch back and delete it.
		panel.findViewWithTag("tab:" + PluginPanel.PROFILES).performClick();
		final String home = SettingsProfiles.activeId();
		this.waitFor("the profiles", 5000, () -> panel.findViewWithTag("profile:" + home) != null);
		java.util.Set<String> had = new java.util.HashSet<String>();
		for (SettingsProfiles.Profile p : SettingsProfiles.list()) {
			had.add(p.id);
		}
		panel.findViewWithTag("profile-new").performClick();
		this.pause(300);
		AlertDialog ask = ShadowAlertDialog.getLatestAlertDialog();
		this.check("New profile asked for a name", ask != null && ask.isShowing());
		String made = null;
		if (ask != null) {
			((EditText) findIn(ask.getWindow().getDecorView(), EditText.class)).setText("Phone test");
			ask.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
			this.pause(500);
			for (SettingsProfiles.Profile p : SettingsProfiles.list()) {
				if (!had.contains(p.id)) {
					made = p.id;
				}
			}
		}
		this.check("and made the profile (" + made + ")", made != null);
		if (made != null) {
			final String id = made;
			this.waitFor("its row", 5000, () -> panel.findViewWithTag("profile-use:" + id) != null);
			this.panelShot("panel_profiles", panel);
			TextView label = (TextView) findIn(panel.findViewWithTag("profile:" + id), TextView.class);
			this.check("the new profile shows its name (" + (label == null ? null : label.getText() + ", " + label.getWidth() + "px wide") + ")",
				label != null && "Phone test".contentEquals(label.getText()) && label.getWidth() > 0);
			panel.findViewWithTag("profile-use:" + id).performClick();
			this.waitFor("the switch", 5000, () -> id.equals(SettingsProfiles.activeId()));
			this.check("Use switched to it", id.equals(SettingsProfiles.activeId()));
			this.waitFor("the tab to catch up", 5000, () -> panel.findViewWithTag("profile-use:" + home) != null);
			panel.findViewWithTag("profile-use:" + home).performClick();
			this.waitFor("the switch back", 5000, () -> home.equals(SettingsProfiles.activeId()));
			this.check("and back", home.equals(SettingsProfiles.activeId()));
			this.waitFor("its delete button", 5000, () -> panel.findViewWithTag("profile-delete:" + id) != null);
			panel.findViewWithTag("profile-delete:" + id).performClick();
			this.pause(300);
			AlertDialog sure = ShadowAlertDialog.getLatestAlertDialog();
			if (sure != null && sure != ask) {
				sure.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
			}
			this.pause(500);
			boolean gone = true;
			for (SettingsProfiles.Profile p : SettingsProfiles.list()) {
				gone &= !p.id.equals(id);
			}
			this.check("Delete, once confirmed, removed it", gone);
		}

		// Back closes the panel and the game has its touches again.
		activity.onBackPressed();
		this.pause(500);
		this.check("Back closed the panel", !panel.isOpen());
	}

	// ------------------------------------------------------------------ the plugin hub

	private final List<String> hubFetched = Collections.synchronizedList(new ArrayList<String>());
	private byte[] hubJar;

	/**
	 * A hub index of the test's own, on localhost: the example Coordinates plugin with a phone
	 * build, and a plugin with none. Robolectric runs class files, so the "phone build" here is the
	 * class-file jar (android/build.gradle, hubTestPlugin) - served under its own path, so the test
	 * can see that the phone build is what the hub fetched.
	 */
	private ServerSocket serveHub() throws Exception {
		this.hubJar = Files.readAllBytes(new File(System.getProperty("dp.hubjar")).toPath());
		final byte[] jar = this.hubJar;
		// A plain socket: the unit tests compile against android.jar, which has no HTTP server.
		final ServerSocket server = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
		String base = "http://127.0.0.1:" + server.getLocalPort();
		String sha = sha256(jar);
		final byte[] index = ("{\"plugins\":["
			+ "{\"id\":\"coordinates\",\"name\":\"Coordinates\",\"description\":\"Shows your world position\","
			+ "\"author\":\"Corey\",\"version\":\"1.0\",\"url\":\"" + base + "/desktop.jar\",\"sha256\":\"" + sha + "\","
			+ "\"androidUrl\":\"" + base + "/phone.jar\",\"androidSha256\":\"" + sha + "\"},"
			+ "{\"id\":\"deskonly\",\"name\":\"Desk only\",\"description\":\"Needs a desktop\","
			+ "\"author\":\"Test\",\"version\":\"2.0\",\"url\":\"" + base + "/desktop.jar\"}"
			+ "]}").getBytes("UTF-8");
		Thread t = new Thread(() -> {
			while (!server.isClosed()) {
				try (Socket s = server.accept()) {
					java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(s.getInputStream(), "ISO-8859-1"));
					String request = in.readLine();
					for (String h = in.readLine(); h != null && h.length() > 0; h = in.readLine()) {
						// the headers, unread
					}
					String path = request == null ? "" : request.split(" ")[1];
					this.hubFetched.add(path);
					byte[] body = path.equals("/index.json") ? index : path.endsWith(".jar") ? jar : null;
					OutputStream o = s.getOutputStream();
					if (body == null) {
						o.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes("ISO-8859-1"));
					} else {
						o.write(("HTTP/1.1 200 OK\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n\r\n").getBytes("ISO-8859-1"));
						o.write(body);
					}
					o.flush();
				} catch (Exception closed) {
					// the test is over, or a client went away
				}
			}
		}, "hub-index");
		t.setDaemon(true);
		t.start();
		System.setProperty("lostcity.pluginindex", base + "/index.json");
		return server;
	}

	private static String sha256(byte[] data) throws Exception {
		StringBuilder s = new StringBuilder();
		for (byte b : java.security.MessageDigest.getInstance("SHA-256").digest(data)) {
			s.append(String.format("%02x", b & 0xFF));
		}
		return s.toString();
	}

	private void hubPlugins(GameActivity activity, Client c) throws Exception {
		final PluginPanel panel = activity.panel;
		final PluginManager m = c.plugins;
		activity.getWindow().getDecorView().findViewWithTag("panel:open").performClick();
		this.waitFor("the panel", 5000, () -> panel.isOpen());
		// It opens on the tab it was left on.
		panel.findViewWithTag("tab:" + PluginPanel.PLUGINS).performClick();
		this.waitFor("the plugin list", 5000, () -> panel.findViewWithTag("plugins:hub") != null);
		this.check("the plugin list starts with the hub", panel.findViewWithTag("plugins:hub") != null);
		((View) panel.findViewWithTag("plugins:hub")).performClick();
		this.waitFor("the hub's list", 15000, () -> panel.findViewWithTag("hub:coordinates") != null);
		this.check("the hub read the index and lists its plugins",
			panel.findViewWithTag("hub:coordinates") != null && panel.findViewWithTag("hub:deskonly") != null);
		View deskOnly = panel.findViewWithTag("hub:deskonly");
		this.check("a plugin with no phone build is listed with nothing to install",
			panel.findViewWithTag("hub-install:deskonly") == null && deskOnly != null && text(deskOnly).contains("no phone version yet"));
		this.check("a plugin with a phone build can be installed", panel.findViewWithTag("hub-install:coordinates") != null);
		this.panelShot("panel_hub", panel);

		final File jar = new File(m.getPluginDirectory(), "coordinates.jar");
		jar.delete();
		this.hubFetched.clear();
		((View) panel.findViewWithTag("hub-install:coordinates")).performClick();
		this.waitFor("the install", 20000, () -> statusOf(panel).startsWith("Installed") || statusOf(panel).startsWith("Failed"));
		this.check("Install said so (" + statusOf(panel) + ")", statusOf(panel).equals("Installed Coordinates."));
		this.check("the phone build is what was fetched " + this.hubFetched,
			this.hubFetched.contains("/phone.jar") && !this.hubFetched.contains("/desktop.jar"));
		this.check("the jar is in the plugins folder, as served",
			jar.isFile() && java.util.Arrays.equals(Files.readAllBytes(jar.toPath()), this.hubJar));
		this.waitFor("the plugin to load", 10000, () -> entry(m, "coordinates") != null);
		this.check("the plugins folder was rescanned and Coordinates loaded", entry(m, "coordinates") != null);
		this.waitFor("the row to catch up", 5000, () -> panel.findViewWithTag("hub-remove:coordinates") != null);
		this.check("its row now offers Remove", panel.findViewWithTag("hub-remove:coordinates") != null);
		this.panelShot("panel_hub_installed", panel);

		// It is a plugin like any other: on in the list, off again.
		this.check("Back went from the hub to the list", panel.back() && panel.findViewWithTag("hub:back") == null);
		this.waitFor("its row in the list", 5000, () -> panel.findViewWithTag("plugin-switch:coordinates") != null);
		final PluginManager.Entry e = entry(m, "coordinates");
		final boolean was = e.isEnabled();
		((View) panel.findViewWithTag("plugin-switch:coordinates")).performClick();
		this.waitFor("it to switch", 5000, () -> e.isEnabled() != was);
		this.check("the installed plugin turns " + (was ? "off" : "on") + " from the list", e.isEnabled() != was);
		if (e.isEnabled()) {
			this.pause(600);
			this.shot("hub_plugin_on");
		}

		((View) panel.findViewWithTag("plugins:hub")).performClick();
		this.waitFor("the hub", 5000, () -> panel.findViewWithTag("hub-remove:coordinates") != null);
		((View) panel.findViewWithTag("hub-remove:coordinates")).performClick();
		this.waitFor("the removal", 20000, () -> statusOf(panel).startsWith("Removed") || statusOf(panel).startsWith("Failed"));
		this.check("Remove said so (" + statusOf(panel) + ")", statusOf(panel).equals("Removed Coordinates."));
		this.check("the jar is gone", !jar.exists());
		this.waitFor("the plugin to go", 10000, () -> entry(m, "coordinates") == null);
		this.check("and so is the plugin", entry(m, "coordinates") == null);

		activity.onBackPressed();
		this.pause(300);
		activity.onBackPressed();
		this.pause(500);
		this.check("Back twice left the hub and closed the panel", !panel.isOpen());
	}

	private static String statusOf(View panel) {
		View v = panel.findViewWithTag("hub:status");
		return v instanceof TextView ? ((TextView) v).getText().toString() : "";
	}

	private static PluginManager.Entry entry(PluginManager m, String key) {
		for (PluginManager.Entry e : new ArrayList<PluginManager.Entry>(m.getPlugins())) {
			if (e.key.equals(key)) {
				return e;
			}
		}
		return null;
	}

	/** Every piece of text in a view, joined. */
	private static String text(View v) {
		StringBuilder s = new StringBuilder();
		if (v instanceof TextView) {
			s.append(((TextView) v).getText()).append('\n');
		}
		if (v instanceof ViewGroup) {
			ViewGroup g = (ViewGroup) v;
			for (int i = 0; i < g.getChildCount(); i++) {
				s.append(text(g.getChildAt(i)));
			}
		}
		return s.toString();
	}

	/** The phone with the panel open on the right, as wide as it is on a 420dpi phone (half size). */
	private void panelShot(String name, View panel) throws Exception {
		this.pause(400);
		Bitmap phone = this.phone();
		float density = panel.getResources().getDisplayMetrics().density;
		float real = 2.625f;
		int hDp = Math.round(PHONE_H / real);
		int wDp = Math.min(440, Math.round(PHONE_W / real / 2));
		int w = Math.round(wDp * density);
		int h = Math.round(hDp * density);
		panel.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
		panel.layout(0, 0, w, h);
		Bitmap drawn = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
		panel.draw(new Canvas(drawn));
		int pw = Math.round(wDp * real / 2);
		Canvas g = new Canvas(phone);
		g.drawBitmap(drawn, new Rect(0, 0, w, h), new Rect(PHONE_W / 2 - pw, 0, PHONE_W / 2, PHONE_H / 2), new Paint(Paint.FILTER_BITMAP_FLAG));
		save(phone, new File(this.out, name + "_phone.png"));
		// Put it back as the activity lays it out.
		panel.requestLayout();
		System.out.println("     shot " + name);
	}

	private static View findIn(View v, Class<?> type) {
		if (type.isInstance(v)) {
			return v;
		}
		if (v instanceof ViewGroup) {
			ViewGroup g = (ViewGroup) v;
			for (int i = 0; i < g.getChildCount(); i++) {
				View f = findIn(g.getChildAt(i), type);
				if (f != null) {
					return f;
				}
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ fingers

	private float px(int x) {
		return this.game.screen.scale() * x + offset(true);
	}

	private float py(int y) {
		return this.game.screen.scale() * y + offset(false);
	}

	private float offset(boolean x) {
		Screen s = this.game.screen;
		// Inverse of toLogical: where logical 0 lands.
		float scale = s.scale();
		return x ? (PHONE_W - s.width() * scale) / 2f : (PHONE_H - s.height() * scale) / 2f;
	}

	private void tap(int x, int y) {
		long t = SystemClock.uptimeMillis();
		this.touch(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, this.px(x), this.py(y), 0));
		// A quick tap: the finger is up again in less time than the game takes to draw twice here.
		this.touch(MotionEvent.obtain(t, t + 80, MotionEvent.ACTION_UP, this.px(x), this.py(y), 0));
		this.pause(300);
	}

	private void hold(int x, int y) {
		long t = SystemClock.uptimeMillis();
		this.touch(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, this.px(x), this.py(y), 0));
		// The hold's half second is skipped on the test's clock but not on the game's, and the game
		// needs a few frames with the finger there before the menu is about what is under it.
		this.pause(200);
		shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
		this.pause(300);
		this.touch(MotionEvent.obtain(t, t + 800, MotionEvent.ACTION_UP, this.px(x), this.py(y), 0));
		this.pause(300);
	}

	/** One finger from (ax,ay) to (bx,by), in steps. Logical coordinates. */
	private void swipe(int ax, int ay, int bx, int by, int steps) {
		long t = SystemClock.uptimeMillis();
		this.touch(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, this.px(ax), this.py(ay), 0));
		for (int i = 1; i <= steps; i++) {
			this.pause(40);
			this.touch(MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE,
				this.px(ax + (bx - ax) * i / steps), this.py(ay + (by - ay) * i / steps), 0));
		}
		this.touch(MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, this.px(bx), this.py(by), 0));
	}

	/** Two fingers from (ax,ay),(bx,by) to (cx,cy),(dx,dy), in steps. Logical coordinates. */
	private void twoFingers(int ax, int ay, int bx, int by, int cx, int cy, int dx, int dy, int steps) {
		long t = SystemClock.uptimeMillis();
		this.touch(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, this.px(ax), this.py(ay), 0));
		this.touch(two(t, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), ax, ay, bx, by));
		for (int i = 1; i <= steps; i++) {
			this.pause(40);
			this.touch(two(t, MotionEvent.ACTION_MOVE, ax + (cx - ax) * i / steps, ay + (cy - ay) * i / steps,
				bx + (dx - bx) * i / steps, by + (dy - by) * i / steps));
		}
		this.touch(two(t, MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), cx, cy, dx, dy));
		this.touch(MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, this.px(cx), this.py(cy), 0));
	}

	private MotionEvent two(long down, int action, int ax, int ay, int bx, int by) {
		MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[2];
		MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[2];
		for (int i = 0; i < 2; i++) {
			props[i] = new MotionEvent.PointerProperties();
			props[i].id = i;
			props[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
			coords[i] = new MotionEvent.PointerCoords();
			coords[i].x = this.px(i == 0 ? ax : bx);
			coords[i].y = this.py(i == 0 ? ay : by);
			coords[i].pressure = 1f;
			coords[i].size = 1f;
		}
		return MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0);
	}

	private void touch(MotionEvent e) {
		this.view.onTouchEvent(e);
		e.recycle();
		shadowOf(Looper.getMainLooper()).idle();
	}

	private void typeText(String s) {
		for (int i = 0; i < s.length(); i++) {
			this.view.type(s.charAt(i));
			this.pause(30);
		}
	}

	// ------------------------------------------------------------------ plumbing

	private void check(String what, boolean ok) {
		System.out.println((ok ? "ok   " : "FAIL ") + what);
		if (!ok) {
			this.failures++;
		}
	}

	private void pause(long ms) {
		long until = System.currentTimeMillis() + ms;
		while (System.currentTimeMillis() < until) {
			// Robolectric's clock only moves when told to: keep it with the real one, so what the
			// app posts for later (a held finger, a tap waiting on a frame) happens when it would.
			shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20));
			try {
				Thread.sleep(20);
			} catch (InterruptedException e) {
				return;
			}
		}
	}

	private void waitFor(String what, long ms, BooleanSupplier done) {
		long until = System.currentTimeMillis() + ms;
		while (!done.getAsBoolean()) {
			if (System.currentTimeMillis() > until) {
				throw new AssertionError("timed out waiting for " + what);
			}
			this.pause(50);
		}
	}

	/** What the phone shows: the game's frame scaled onto the screen, bars and all (half size). */
	private void shot(String name) throws Exception {
		save(this.frame(), new File(this.out, name + "_frame.png"));
		save(this.phone(), new File(this.out, name + "_phone.png"));
		System.out.println("     shot " + name);
	}

	private Bitmap frame() {
		Screen s = this.game.screen;
		int w;
		int h;
		int[] px;
		synchronized (s.lock()) {
			w = s.width();
			h = s.height();
			px = s.pixels().clone();
		}
		for (int i = 0; i < px.length; i++) {
			px[i] |= 0xFF000000;
		}
		return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
	}

	private Bitmap phone() {
		Screen s = this.game.screen;
		Bitmap frame = this.frame();
		int w = frame.getWidth();
		int h = frame.getHeight();
		Bitmap phone = Bitmap.createBitmap(PHONE_W / 2, PHONE_H / 2, Bitmap.Config.ARGB_8888);
		Canvas g = new Canvas(phone);
		g.drawColor(0xFF000000);
		float sc = s.scale() / 2f;
		int ox = Math.round(this.offset(true) / 2f);
		int oy = Math.round(this.offset(false) / 2f);
		g.drawBitmap(frame, new Rect(0, 0, w, h), new Rect(ox, oy, ox + Math.round(w * sc), oy + Math.round(h * sc)), new Paint(Paint.FILTER_BITMAP_FLAG));
		return phone;
	}

	private static void save(Bitmap b, File f) throws Exception {
		try (FileOutputStream o = new FileOutputStream(f)) {
			b.compress(Bitmap.CompressFormat.PNG, 100, o);
		}
	}

	private static android.view.View find(android.view.View v, Class<?> type) {
		if (type.isInstance(v)) {
			return v;
		}
		if (v instanceof android.view.ViewGroup) {
			android.view.ViewGroup g = (android.view.ViewGroup) v;
			for (int i = 0; i < g.getChildCount(); i++) {
				android.view.View f = find(g.getChildAt(i), type);
				if (f != null) {
					return f;
				}
			}
		}
		return null;
	}
}
