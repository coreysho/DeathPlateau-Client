/*
 * Headless test for the Warriors' Guild plugin.
 *
 * WHAT THIS GUARDS. The countdown is what a player stays in the cyclops room by: when do the next
 * ten tokens go, and how long have I got. It is wrong in quiet ways - a minute of 60 ticks rather
 * than 100, a countdown that stops at 0:00 instead of going round, one that keeps running after you
 * walk out, a timer for an Attack cape wearer who pays nothing, "a Rune defender" read as the whole
 * sentence, the stair lobby counted as the room. Each draws a tidy box. So the rooms are the
 * content's corners, the lines fed are the content's own (checked in section 6), and the plugin is
 * run in a real Client against the inventory and worn components the server fills.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.Actor;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;

public class WarriorsGuildTest {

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
		System.out.println("1. the rooms");
		rooms();
		System.out.println();
		System.out.println("2. the guild's words");
		words();
		System.out.println();
		System.out.println("3. the clock");
		clock();
		System.out.println();
		System.out.println("4. the outlines");
		outlines();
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

	// ------------------------------------------------------------------ 1

	static void rooms() {
		check(WarriorsGuildPlugin.inTopRoom(2860, 3545, 2) && WarriorsGuildPlugin.inTopRoom(2838, 3556, 2)
			&& WarriorsGuildPlugin.inTopRoom(2876, 3537, 2), "the top floor's cyclops room, corners and all");
		check(!WarriorsGuildPlugin.inTopRoom(2846, 3541, 2) && !WarriorsGuildPlugin.inTopRoom(2840, 3538, 2),
			"...not its stair lobby in the south-west corner");
		check(WarriorsGuildPlugin.inTopRoom(2847, 3541, 2) && WarriorsGuildPlugin.inTopRoom(2846, 3542, 2),
			"...but the tiles beside the lobby are the room");
		check(!WarriorsGuildPlugin.inTopRoom(2860, 3545, 1) && !WarriorsGuildPlugin.inTopRoom(2877, 3545, 2)
			&& !WarriorsGuildPlugin.inTopRoom(2860, 3557, 2), "...not the floor below, nor past its walls");
		check(WarriorsGuildPlugin.inBasement(2925, 9965, 0) && WarriorsGuildPlugin.inBasement(2905, 9957, 0)
			&& WarriorsGuildPlugin.inBasement(2940, 9973, 0), "the basement's cyclops room");
		check(!WarriorsGuildPlugin.inBasement(2908, 9970, 0) && !WarriorsGuildPlugin.inBasement(2925, 9965, 1)
			&& !WarriorsGuildPlugin.inBasement(2904, 9965, 0), "...not its ladder room, another plane, or outside");
		check(WarriorsGuildPlugin.inBasement(2911, 9970, 0) && WarriorsGuildPlugin.inBasement(2908, 9966, 0),
			"...but the tiles beside the ladder room are the room");
		check(!WarriorsGuildPlugin.inRoom(2855, 3545, 0) && !WarriorsGuildPlugin.inRoom(3222, 3218, 0),
			"the guild's ground floor and Lumbridge are no room");
	}

	// ------------------------------------------------------------------ 2

	static void words() {
		WarriorsGuildPlugin p = new WarriorsGuildPlugin();
		p.tick = 50;
		check(p.ticksLeft() == -1, "nothing said yet: no countdown");
		check(p.onMessage("10 of your tokens crumble away."), "\"10 of your tokens crumble away.\" is read");
		check(p.beat == 50 && p.ticksLeft() == 100, "...and the next ten go 100 ticks later");
		check(p.onMessage("The cyclopes will drop a Rune defender for you."), "the walk-in's defender line is read");
		check(p.drops.equals("Rune defender"), "...as the defender's name alone (" + p.drops + ")");
		check(p.onMessage("You have no defender, so the cyclopes will drop a Bronze defender for you.") && p.drops.equals("Bronze defender"),
			"the no-defender wording too (" + p.drops + ")");
		check(p.onMessage("The cyclopes down here may drop a dragon defender.") && p.drops.equals("Dragon defender"), "the basement's line");
		p.tick = 80;
		check(p.onMessage("You have run out of tokens. You have one minute before you are removed from the room.") && p.outOfTokens,
			"running out is noticed");
		check(p.beat == 50, "...and does not restart the minute: it is the same softtimer");
		p.onMessage("The cyclopes will drop a Rune defender for you.");
		check(!p.outOfTokens && p.beat == 80, "walking in again restarts the minute and clears the warning");
		check(p.onMessage("You have run out of tokens, so you are shown out of the room.") && p.beat == -1 && p.drops.equals(""),
			"shown out: nothing left to count");
		check(!p.onMessage("The cyclopes will drop a  for you.") && !p.onMessage("10 of your tokens crumble away") && !p.onMessage(null),
			"a line that is not quite the guild's is not believed");
	}

	// ------------------------------------------------------------------ 3

	static void clock() {
		WarriorsGuildPlugin p = new WarriorsGuildPlugin();
		p.onMessage("10 of your tokens crumble away.");
		check(p.ticksLeft() == 100 && WarriorsGuildPlugin.clock(100).equals("1:00"), "100 ticks is a minute: 1:00");
		p.tick = 1;
		check(p.ticksLeft() == 99 && WarriorsGuildPlugin.clock(99).equals("1:00"), "a tick on, 99 ticks is 59.4 seconds, rounded up to 1:00");
		check(WarriorsGuildPlugin.clock(50).equals("0:30") && WarriorsGuildPlugin.clock(1).equals("0:01") && WarriorsGuildPlugin.clock(17).equals("0:11"),
			"50 ticks 0:30, 1 tick 0:01, 17 ticks 0:11");
		p.tick = 99;
		check(p.ticksLeft() == 1, "a tick before the beat: 1 left");
		p.tick = 100;
		check(p.ticksLeft() == 100, "the beat with its line missed: round again, not 0:00 for ever");
		p.tick = 130;
		check(p.ticksLeft() == 70, "...and keeps its time (" + p.ticksLeft() + ")");
		String tip = p.tokensTooltip(340, false, 70);
		check(tip.equals("Warrior guild tokens: 340|Enough for 34 more minutes"), "the tokens' tooltip (" + tip + ")");
		p.drops = "Rune defender";
		tip = p.tokensTooltip(10, false, 70);
		check(tip.equals("Warrior guild tokens: 10|Enough for 1 more minute|The cyclopes drop: Rune defender"), "...one minute, and the defender (" + tip + ")");
		tip = p.tokensTooltip(0, true, 70);
		check(tip.startsWith("Warrior guild tokens: 0|Your Attack cape: no tokens are taken"), "...an Attack cape takes nothing (" + tip + ")");
	}

	// ------------------------------------------------------------------ 4

	static Actor npc(int id) {
		return new Actor("x", 56, id, 64, 64, 1, false);
	}

	static void outlines() {
		WarriorsGuildPlugin p = new WarriorsGuildPlugin();
		check(p.outlined(npc(3866), true) && p.outlined(npc(3877), true), "the first top-floor and last basement cyclops are outlined in a room");
		check(!p.outlined(npc(3866), false), "...not from outside the room");
		check(p.outlined(npc(3878), false) && p.outlined(npc(3884), true), "bronze and rune animated armour, anywhere");
		check(!p.outlined(npc(116), true) && !p.outlined(npc(4979), true) && !p.outlined(npc(3885), true) && !p.outlined(npc(3865), true),
			"not the cache's other cyclops, the God Wars one, Kamfreena or the npc before the guild's");
		p.highlightCyclopes = false;
		p.highlightArmour = false;
		check(!p.outlined(npc(3866), true) && !p.outlined(npc(3880), true), "both switched off: nothing");
		check(!p.outlined(null, true), "no npc: nothing");
	}

	// ------------------------------------------------------------------ 5

	static final int INV = 3214;
	static final int WORN = 1688;

	static Component inv(int id, int slots) {
		Component c = new Component();
		c.id = id;
		c.type = 2;
		c.width = 4;
		c.height = 7;
		c.invSlotObjId = new int[slots];
		c.invSlotObjCount = new int[slots];
		c.invSlotOffsetX = new int[20];
		c.invSlotOffsetY = new int[20];
		Component.types[id] = c;
		return c;
	}

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		Component.types = new Component[20000];
		Component.data = new byte[20000][];
		Component pack = inv(INV, 28);
		Component worn = inv(WORN, 14);
		pack.invSlotObjId[0] = WarriorsGuildPlugin.TOKEN + 1;
		pack.invSlotObjCount[0] = 340;
		// the stair lobby of the top floor
		client.currentLevel = 2;
		client.sceneBaseTileX = 2800;
		client.sceneBaseTileZ = 3500;
		stand(client, 2840, 3538);

		PluginManager manager = new PluginManager(client, null, null, null);
		manager.reload();
		PluginManager.Entry entry = null;
		boolean startedOn = false;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("warriors-guild")) {
				entry = e;
				startedOn = e.isEnabled();
			}
			if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
		check(entry != null, "the plugin is built in");
		if (entry == null) {
			return;
		}
		check(!startedOn, "and starts switched off");
		manager.setEnabled(entry, true);
		WarriorsGuildPlugin p = (WarriorsGuildPlugin) KingdomTest.plugin(entry);
		manager.onGameTick();
		check(p.tokensBox() == null && visible(manager).isEmpty(), "in the stair lobby: nothing on the row");

		// Through the door: ten taken at the door, the defender named, then the player is in.
		pack.invSlotObjCount[0] = 330;
		manager.onChatMessage("", "10 of your tokens crumble away.", 0);
		manager.onChatMessage("", "The cyclopes will drop a Rune defender for you.", 0);
		stand(client, 2850, 3545);
		manager.onGameTick();
		InfoBox tokens = p.tokensBox();
		InfoBox timer = p.timerBox();
		check(tokens != null && tokens.getText().equals("330") && tokens.getObjIcon() == WarriorsGuildPlugin.TOKEN && rowHas(manager, tokens),
			"in the room: the tokens' box, 330, with the token's picture (" + (tokens == null ? "none" : tokens.getText()) + ")");
		check(tokens != null && tokens.getTooltip().endsWith("|The cyclopes drop: Rune defender"), "...its tooltip naming the defender (" + (tokens == null ? "" : tokens.getTooltip()) + ")");
		check(timer != null && rowHas(manager, timer) && timer.getText().equals("1:00"), "...and the timer, from the walk in (" + (timer == null ? "none" : timer.getText()) + ")");
		for (int i = 0; i < 50; i++) {
			manager.onGameTick();
		}
		check(timer.getText().equals("0:30") && timer.getTooltip().equals("Token timer|10 tokens crumble away in 0:30"),
			"fifty ticks later: 0:30 (" + timer.getText() + ", " + timer.getTooltip() + ")");
		manager.onChatMessage("Someone", "10 of your tokens crumble away.", 2);
		manager.onGameTick();
		check(timer.getText().equals("0:29"), "a player typing the line in public chat does not restart it");
		for (int i = 0; i < 48; i++) {
			manager.onGameTick();
		}
		pack.invSlotObjCount[0] = 5;
		manager.onChatMessage("", "10 of your tokens crumble away.", 0);
		manager.onGameTick();
		check(p.timerBox() == timer && timer.getText().equals("1:00") && timer.getTextColour() == 0xFF3030,
			"the next ten go: the same box back at 1:00, red with fewer than ten left");
		check(tokens.getText().equals("5") && tokens.getTextColour() == 0xFF3030, "the count follows the pack, red under ten");
		pack.invSlotObjId[0] = 0;
		pack.invSlotObjCount[0] = 0;
		manager.onChatMessage("", "You have run out of tokens. You have one minute before you are removed from the room.", 0);
		manager.onGameTick();
		check(timer.getTooltip().startsWith("Token timer|You will be shown out in "), "out of tokens: the timer is the time until you are moved (" + timer.getTooltip() + ")");

		// An Attack cape pays nothing.
		worn.invSlotObjId[1] = WarriorsGuildPlugin.ATTACK_CAPE + 1;
		worn.invSlotObjCount[1] = 1;
		manager.onGameTick();
		check(p.timerBox() == null && !rowHas(manager, timer) && p.tokensBox() != null, "an Attack cape worn: the count stays, the timer goes");
		check(tokens.getTextColour() == 0xFFFFFF, "...and the count is not red, since nothing will be taken");
		worn.invSlotObjId[1] = WarriorsGuildPlugin.ATTACK_CAPE_T + 1;
		manager.onGameTick();
		check(p.timerBox() == null, "...and so does a trimmed one");
		worn.invSlotObjId[1] = 0;

		// Out of the room.
		stand(client, 2840, 3538);
		manager.onGameTick();
		check(visible(manager).isEmpty() && p.beat == -1, "back in the lobby: both boxes go, and the minute with them");
		stand(client, 2850, 3545);
		manager.onGameTick();
		check(p.tokensBox() != null && p.timerBox() == null, "in again without the door's words: the count, but no timer it cannot know");

		// The basement.
		client.currentLevel = 0;
		client.sceneBaseTileX = 2880;
		client.sceneBaseTileZ = 9920;
		stand(client, 2925, 9965);
		pack.invSlotObjId[0] = WarriorsGuildPlugin.TOKEN + 1;
		pack.invSlotObjCount[0] = 1000;
		manager.onChatMessage("", "The cyclopes down here may drop a dragon defender.", 0);
		manager.onGameTick();
		check(p.tokensBox() != null && p.tokensBox().getTooltip().endsWith("|The cyclopes drop: Dragon defender") && p.timerBox() != null,
			"the basement: tokens, the dragon defender, and a timer");
		p.showTimer = false;
		manager.onGameTick();
		check(p.timerBox() == null && p.tokensBox() != null, "Token timer off: only the count");
		p.showTokens = false;
		manager.onGameTick();
		check(visible(manager).isEmpty(), "Token count off too: nothing");
		p.showTokens = true;
		p.showTimer = true;
		manager.onGameTick();
		manager.setEnabled(entry, false);
		check(visible(manager).isEmpty(), "the plugin off: its boxes go with it");
	}

	static void stand(Client client, int x, int z) {
		Client.localPlayer.routeTileX[0] = x - client.sceneBaseTileX;
		Client.localPlayer.routeTileZ[0] = z - client.sceneBaseTileZ;
	}

	static List<InfoBox> visible(PluginManager manager) throws Exception {
		return KingdomTest.visible(manager);
	}

	static boolean rowHas(PluginManager manager, InfoBox box) throws Exception {
		return KingdomTest.rowHas(manager, box);
	}

	// ------------------------------------------------------------------ 6

	static void content() throws Exception {
		String root = System.getProperty("dp.root", ".");
		String manager = KingdomTest.read(new File(root, "src/main/java/jagex2/client/plugin/PluginManager.java"));
		check(manager != null && manager.indexOf("\"jagex2.client.plugin.builtin.WarriorsGuildPlugin\"") >= 0, "the plugin is in the built-in list");
		File content = new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
		if (!content.isDirectory()) {
			skip("no content repo at " + content + ", so the guild cannot be checked against it");
			return;
		}
		String dir = "scripts/minigames/game_warriorsguild/";
		String guild = KingdomTest.read(new File(content, dir + "scripts/wguild.rs2"));
		check(guild != null && guild.indexOf("mes(\"10 of your tokens crumble away.\");") >= 0
			&& guild.indexOf("mes(\"You have no defender, so the cyclopes will drop a <oc_name($d)> for you.\");") >= 0
			&& guild.indexOf("mes(\"The cyclopes will drop a <oc_name($d)> for you.\");") >= 0
			&& guild.indexOf("mes(\"The cyclopes down here may drop a dragon defender.\");") >= 0
			&& guild.indexOf("mes(\"You have run out of tokens. You have one minute before you are removed from the room.\");") >= 0
			&& guild.indexOf("mes(\"You have run out of tokens, so you are shown out of the room.\");") >= 0,
			"the guild's six lines are the ones this test feeds");
		check(guild != null && guild.indexOf("softtimer(wguild_tokens, ^wguild_token_interval);") >= 0
			&& guild.indexOf("[softtimer,wguild_tokens]") >= 0, "the drain is a softtimer on ^wguild_token_interval, started at the walk in");
		check(guild != null && guild.indexOf("if ($x < 2838 | $x > 2876 | $z < 3537 | $z > 3556) return(false);\nif ($x <= 2846 & $z <= 3541) return(false);") >= 0
			&& guild.indexOf("if ($x < 2905 | $x > 2940 | $z < 9957 | $z > 9973) return(false);\nif ($x <= 2910 & $z >= 9967) return(false);") >= 0
			&& guild.indexOf("if (coordy($c) ! 2) return(false);") >= 0 && guild.indexOf("if (coordy($c) ! 0) return(false);") >= 0,
			"the two rooms are the content's, lobby and ladder room left out");
		check(guild != null && guild.indexOf("if (inv_total(worn, attack_cape) > 0 | inv_total(worn, attack_cape_t) > 0) return(true);") >= 0,
			"an Attack cape, trimmed or not, is what pays nothing");
		String constants = KingdomTest.read(new File(content, dir + "configs/wguild.constant"));
		check(constants != null && constants.indexOf("^wguild_token_charge = 10\n") >= 0 && constants.indexOf("^wguild_token_interval = 100\n") >= 0,
			"ten tokens every 100 ticks");
		String objs = KingdomTest.read(new File(content, "pack/obj.pack"));
		check(objs != null && objs.indexOf("\n8164=warrior_guild_token\n") >= 0 && objs.indexOf("\n7972=attack_cape\n") >= 0
			&& objs.indexOf("\n7973=attack_cape_t\n") >= 0, "the token and the two capes are the content's ids");
		String npcs = KingdomTest.read(new File(content, "pack/npc.pack"));
		check(npcs != null && npcs.indexOf("\n3866=wguild_cyclops_1\n") >= 0 && npcs.indexOf("\n3877=wguild_cyclops_basement_6\n") >= 0
			&& npcs.indexOf("\n3878=wguild_armour_bronze\n") >= 0 && npcs.indexOf("\n3884=wguild_armour_rune\n") >= 0
			&& npcs.indexOf("\n3885=wguild_kamfreena\n") >= 0 && npcs.indexOf("\n3865=wguild_") < 0,
			"the guild's cyclopes are 3866-3877 and its armour 3878-3884; Kamfreena after them is neither");
	}
}
