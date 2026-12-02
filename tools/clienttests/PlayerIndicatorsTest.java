// Driven by tools/clienttests/run_playerindicatorstest.py.
package jagex2.client.plugin.builtin;

import java.util.List;

import jagex2.client.Client;

import static jagex2.client.plugin.builtin.MarkersTesting.*;

/**
 * Headless test for Player indicators, through a real Client and PluginManager.
 *
 * THE PEOPLE ARE IN THE CLIENT'S OWN ARRAYS, the friends list is the client's own friendName[]
 * with friendlistStatus loaded, and the clan channel is the client's own clanMemberName37 - so who
 * counts as a friend or a clan-mate is the client's answer (PluginContext.isFriend/isClanMember),
 * not one the test hands the plugin.
 *
 * WHAT IS CHECKED HARDEST IS THE ORDER. A friend in your clan is a friend; a group switched off
 * hands the person to the next one rather than claiming them; "everyone else" never takes a friend
 * or a clan-mate. Each of those is one wrong comparison away from a crowd in the wrong colours.
 */
public class PlayerIndicatorsTest {

	static final int SELF = 0x00B8D4;
	static final int FRIEND = 0x00FF00;
	static final int CLAN = 0xAA00FF;
	static final int OTHER = 0xFF0000;

	static PlayerIndicatorsPlugin plugin;

	public static void main(String[] args) {
		setUp("player-indicators");
		plugin = (PlayerIndicatorsPlugin) plugin();
		System.out.println("1. the settings");
		settingTests();
		System.out.println("2. who is which colour");
		groupTests();
		System.out.println("3. names, tiles and the minimap");
		drawTests();
		System.out.println("4. the right-click menu");
		menuTests();
		finish();
	}

	/** Four people round you: a friend, a clan-mate, a friend who is also in the clan, a stranger. */
	static void crowd() {
		clearPlayers();
		player("Alice", MID_X - 3, MID_Z);
		player("Bob", MID_X + 3, MID_Z);
		player("Carol", MID_X, MID_Z + 3);
		player("Dave", MID_X, MID_Z - 3);
		friends("Alice", "Carol");
		clan("Bob", "Carol", "Tester");
	}

	// ---------------------------------------------------------------- 1

	static void settingTests() {
		check(!bool("self") && bool("friends") && bool("clan") && !bool("others"),
			"friends and clan chat are marked out of the box; you and everyone else are not");
		check(text("selfColour").equals("00B8D4") && text("friendColour").equals("00FF00")
				&& text("clanColour").equals("AA00FF") && text("otherColour").equals("FF0000"),
			"in RuneLite's colours");
		check(setting("selfColour").isColour() && setting("friendColour").isColour() && setting("clanColour").isColour()
				&& setting("otherColour").isColour(), "each colour is a swatch");
		check(text("namePosition").equals(PlayerIndicatorsPlugin.ABOVE), "the name is over their head");
		check(hasChoice("namePosition", PlayerIndicatorsPlugin.ABOVE) && hasChoice("namePosition", PlayerIndicatorsPlugin.AT_FEET)
				&& hasChoice("namePosition", PlayerIndicatorsPlugin.NONE),
			"and every position the code branches on is offered");
		check(!bool("tiles") && !bool("minimap") && bool("menuColour") && !bool("level"),
			"tiles and the minimap off, the menu coloured, no combat level");
		wordsCheck();
		int count = entry.getConfig().getItems().size();
		check(read("plugins/README.md").indexOf("Player indicators has thirteen settings") >= 0 && count == 13,
			"the README says how many settings Player indicators has, which is " + count);
	}

	// ---------------------------------------------------------------- 2

	static void groupTests() {
		crowd();
		check(plugin.group("Alice", false) == PlayerIndicatorsPlugin.FRIEND, "a friend is a friend");
		check(plugin.group("Bob", false) == PlayerIndicatorsPlugin.CLAN, "a clan-mate is clan");
		check(plugin.group("Carol", false) == PlayerIndicatorsPlugin.FRIEND, "A FRIEND IN YOUR CLAN IS A FRIEND, as RuneLite has it");
		check(plugin.group("Dave", false) == -1, "a stranger is not marked while everyone else is off");
		check(plugin.group("Tester", true) == -1, "and you are not, while yourself is off");
		check(plugin.group("ALICE", false) == PlayerIndicatorsPlugin.FRIEND, "the friends list ignores case, as the client's does");

		set("friends", "false");
		check(plugin.group("Carol", false) == PlayerIndicatorsPlugin.CLAN,
			"FRIENDS OFF HANDS A CLAN-MATE FRIEND ON to the clan colour, rather than to no colour");
		check(plugin.group("Alice", false) == -1, "...and a friend outside the clan to nothing");
		set("others", "true");
		check(plugin.group("Alice", false) == -1,
			"EVERYONE ELSE NEVER TAKES A FRIEND, even with friends off - it is the people in neither group");
		check(plugin.group("Dave", false) == PlayerIndicatorsPlugin.OTHER, "...and does take a stranger");
		set("others", "false");
		set("friends", "true");
		set("clan", "false");
		check(plugin.group("Bob", false) == -1, "clan off: a clan-mate who is not a friend is not marked");
		set("clan", "true");
		set("self", "true");
		check(plugin.group("Tester", true) == PlayerIndicatorsPlugin.SELF, "yourself on: you are yours");
		set("self", "false");

		// The lists not loaded: nobody is a friend yet, and nothing throws.
		client.friendlistStatus = 0;
		check(plugin.group("Alice", false) == -1 || plugin.group("Alice", false) == PlayerIndicatorsPlugin.FRIEND,
			"while the friends list loads, the answer is the client's, and nothing throws");
		client.friendlistStatus = 2;
	}

	// ---------------------------------------------------------------- 3

	static void drawTests() {
		crowd();
		List<Drawn> drawn = frame();
		check(names(drawn, FRIEND).equals("Alice,Carol"), "friends are named in green (" + names(drawn, FRIEND) + ")");
		check(names(drawn, CLAN).equals("Bob"), "the clan-mate in purple (" + names(drawn, CLAN) + ")");
		check(names(drawn, OTHER).length() == 0 && names(drawn, SELF).length() == 0, "and nobody else");
		set("others", "true");
		set("self", "true");
		drawn = frame();
		check(names(drawn, OTHER).equals("Dave") && names(drawn, SELF).equals("Tester"),
			"everyone else and yourself, once switched on (" + names(drawn, OTHER) + "; " + names(drawn, SELF) + ")");
		set("others", "false");
		set("self", "false");

		// Above the head, or at the feet: the same x, the head higher on screen.
		drawn = frame();
		int above = yOf(drawn, "Alice");
		set("namePosition", PlayerIndicatorsPlugin.AT_FEET);
		int feet = yOf(frame(), "Alice");
		check(above < feet - 20, "a name over the head is drawn well above one at the feet (" + above + " vs " + feet + ")");
		set("namePosition", PlayerIndicatorsPlugin.NONE);
		check(frame().isEmpty(), "and None draws no names");
		set("namePosition", PlayerIndicatorsPlugin.ABOVE);
		set("level", "true");
		check(names(frame(), FRIEND).equals("Alice (level-3),Carol (level-3)"), "the combat level, when asked for");
		set("level", "false");

		check(count(FRIEND) == 0, "no tiles out of the box");
		set("tiles", "true");
		frame();
		check(countNearTile(MID_X - 3, MID_Z, 30, FRIEND) > 20 && countNearTile(MID_X + 3, MID_Z, 30, CLAN) > 20,
			"tiles on: each marked person's tile in their colour (" + countNearTile(MID_X - 3, MID_Z, 30, FRIEND) + ", "
				+ countNearTile(MID_X + 3, MID_Z, 30, CLAN) + " of " + count(FRIEND) + ", " + count(CLAN) + ")");
		check(countNearTile(MID_X, MID_Z - 3, 30, OTHER) == 0, "and the stranger's left alone");
		set("tiles", "false");

		// The minimap: Alice is three tiles west, twelve pixels left of your dot.
		minimapFrame();
		check(count(mapPixels, FRIEND) == 0, "no dots while the minimap setting is off");
		set("minimap", "true");
		minimapFrame();
		check(countNear(mapPixels, MAP_W, MAP_H, 98 - 12, 79, 1, FRIEND) == 9,
			"on, a friend's dot in green where the game puts theirs");
		check(countNear(mapPixels, MAP_W, MAP_H, 98 + 12, 79, 1, CLAN) == 9, "a clan-mate's in purple");
		check(countNear(mapPixels, MAP_W, MAP_H, 98, 79 + 12, 1, OTHER) == 0
				&& count(mapPixels, OTHER) == 0, "and the stranger keeps the game's own white one");
		set("self", "true");
		minimapFrame();
		check(count(mapPixels, SELF) == 0, "your own dot is the game's white one, drawn over this layer, so none is added");
		set("self", "false");
		set("minimap", "false");

		// Nobody on: the draw returns before looking at anybody.
		set("friends", "false");
		set("clan", "false");
		check(frame().isEmpty(), "every group off, nothing is drawn");
		set("friends", "true");
		set("clan", "true");
		String src = read("src/main/java/jagex2/client/plugin/builtin/PlayerIndicatorsPlugin.java");
		check(src.indexOf("if (!this.ctx.isLoggedIn() || !this.anyGroup() || (!names && !this.tiles)) {")
				< src.indexOf("List<Actor> players = this.ctx.getPlayers();")
				&& src.indexOf("if (!this.ctx.isLoggedIn() || !this.anyGroup() || (!names && !this.tiles)) {") > 0,
			"...and it says so before walking the players, which is the only order that saves anything");
	}

	static String names(List<Drawn> drawn, int colour) {
		List<Drawn> in = inColour(drawn, colour);
		java.util.List<String> out = new java.util.ArrayList<String>();
		for (int i = 0; i < in.size(); i++) {
			out.add(in.get(i).text);
		}
		java.util.Collections.sort(out);
		StringBuilder s = new StringBuilder();
		for (int i = 0; i < out.size(); i++) {
			s.append(i > 0 ? "," : "").append(out.get(i));
		}
		return s.toString();
	}

	static int yOf(List<Drawn> drawn, String text) {
		for (int i = 0; i < drawn.size(); i++) {
			if (drawn.get(i).text.equals(text)) {
				return drawn.get(i).y;
			}
		}
		return -1;
	}

	// ---------------------------------------------------------------- 4

	static void menuTests() {
		crowd();
		String[] rows = { "Walk here", "Trade with @whi@Alice", "Follow @whi@Bob@gr2@ (level-3)", "Trade with @whi@Dave",
			"Attack @yel@Goblin@gr2@ (level-2)", "Take @lre@Bones" };
		int[] actions = { Client.WALK_HERE_ACTION, 677, 918, 677, 318, 684 };
		menu(rows, actions, null, null, null);
		manager.onMenuBuilt(client.menuSize);
		check(client.menuColour[2] == FRIEND, "the friend's row is green");
		check(client.menuColour[3] == CLAN, "the clan-mate's purple, combat level and all");
		check(client.menuColour[4] == 0, "the stranger's left white while everyone else is off");
		check(client.menuColour[5] == 0 && client.menuColour[6] == 0 && client.menuColour[1] == 0,
			"AND ONLY PLAYERS' ROWS - an npc's and an item's are left alone, and Walk here");
		check(client.menuAction[2] == 677 && client.menuAction[3] == 918, "nothing is moved: colour only");
		set("others", "true");
		menu(rows, actions, null, null, null);
		manager.onMenuBuilt(client.menuSize);
		check(client.menuColour[4] == OTHER && client.menuColour[5] == 0 && client.menuColour[6] == 0,
			"with everyone else on, the stranger's row is red - and still not the goblin's or the bones'");
		set("others", "false");
		set("menuColour", "false");
		menu(rows, actions, null, null, null);
		manager.onMenuBuilt(client.menuSize);
		check(client.menuColour[2] == 0 && client.menuColour[3] == 0, "and none of it with the setting off");
		set("menuColour", "true");
	}
}
