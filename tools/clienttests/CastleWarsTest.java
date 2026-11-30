/*
 * Headless test for the Castle Wars plugin.
 *
 * WHAT THIS GUARDS. Everything the box says is decoded from numbers - a varp's top byte is a
 * score, two bits under it a standard, a square of tiles is a waiting room - and every one of them
 * fails quietly: a shift one bit out shows a score of 128, a room one tile short calls the waiting
 * room the arena and fires the start notice as you walk in, a clock synced a minute late is a
 * minute wrong for twenty. So each is checked as arithmetic, against the content's own numbers.
 *
 * Driven by tools/clienttests/run_castlewarstest.py.
 */
package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;

public class CastleWarsTest {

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

	// Tiles from castlewars.constant, as world coordinates: level_squareX_squareZ_x_z.
	static final int LOBBY_X = 38 * 64 + 9, LOBBY_Z = 48 * 64 + 18;          // ^castlewars_lobby_coord
	static final int SARA_ROOM_X = 37 * 64 + 13, SARA_ROOM_Z = 148 * 64 + 17; // ^saradomin_starting_coord
	static final int ZAM_ROOM_X = 37 * 64 + 54, ZAM_ROOM_Z = 148 * 64 + 52;   // ^zamorak_starting_coord
	static final int SARA_BASE_X = 37 * 64 + 59, SARA_BASE_Z = 48 * 64 + 4;   // ^castlewars_saradomin_starting_room_coord
	static final int TUNNELS_X = 37 * 64 + 32, TUNNELS_Z = 148 * 64 + 32;     // ^castlewars_underground_centre

	public static void main(String[] args) throws Exception {
		System.out.println("1. where you are");
		places();
		System.out.println();
		System.out.println("2. what the varps say");
		varps();
		System.out.println();
		System.out.println("3. the start");
		start();
		System.out.println();
		System.out.println("4. the clock");
		clock();
		System.out.println();
		System.out.println("5. what the box says");
		box();
		System.out.println();
		System.out.println("6. against the content");
		content();
		System.out.println();
		System.out.println("7. in a client");
		inAClient();
		System.out.println();
		if (fails == 0) {
			System.out.println("ALL PASS" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		} else {
			System.out.println(fails + " FAILED");
		}
		System.exit(fails == 0 ? 0 : 1);
	}

	static void places() {
		check(CastleWarsGame.place(LOBBY_X, LOBBY_Z) == CastleWarsGame.OUTSIDE, "Lanthus's lobby is outside the game");
		check(CastleWarsGame.place(SARA_ROOM_X, SARA_ROOM_Z) == CastleWarsGame.WAITING
			&& CastleWarsGame.roomTeam(SARA_ROOM_X, SARA_ROOM_Z) == CastleWarsGame.SARADOMIN,
			"Saradomin's waiting room is a waiting room, Saradomin's");
		check(CastleWarsGame.place(ZAM_ROOM_X, ZAM_ROOM_Z) == CastleWarsGame.WAITING
			&& CastleWarsGame.roomTeam(ZAM_ROOM_X, ZAM_ROOM_Z) == CastleWarsGame.ZAMORAK,
			"Zamorak's is Zamorak's");
		check(CastleWarsGame.place(SARA_BASE_X, SARA_BASE_Z) == CastleWarsGame.GAME, "the castle is the game");
		check(CastleWarsGame.place(TUNNELS_X, TUNNELS_Z) == CastleWarsGame.GAME
			&& CastleWarsGame.roomTeam(TUNNELS_X, TUNNELS_Z) == CastleWarsGame.TEAM_NONE,
			"the tunnels under it are the game too, and nobody's room");
		int ux = 37 * 64;
		int uz = 148 * 64;
		check(CastleWarsGame.place(ux + 25, uz + 25) == CastleWarsGame.WAITING
			&& CastleWarsGame.place(ux + 26, uz + 25) == CastleWarsGame.GAME
			&& CastleWarsGame.place(ux + 25, uz + 26) == CastleWarsGame.GAME, "Saradomin's room ends at 25,25");
		check(CastleWarsGame.place(ux + 40, uz + 40) == CastleWarsGame.WAITING
			&& CastleWarsGame.place(ux + 39, uz + 40) == CastleWarsGame.GAME
			&& CastleWarsGame.place(ux + 40, uz + 39) == CastleWarsGame.GAME
			&& CastleWarsGame.place(ux + 63, uz + 63) == CastleWarsGame.WAITING, "Zamorak's runs 40,40 to 63,63");
		check(CastleWarsGame.place(ux - 1, 48 * 64 + 5) == CastleWarsGame.OUTSIDE
			&& CastleWarsGame.place(ux + 64, 48 * 64 + 5) == CastleWarsGame.OUTSIDE
			&& CastleWarsGame.place(ux + 5, 48 * 64 + 64) == CastleWarsGame.OUTSIDE
			&& CastleWarsGame.place(ux + 5, 48 * 64 - 1) == CastleWarsGame.OUTSIDE, "the arena is one square, no wider");
		check(CastleWarsGame.place(ux + 5, uz - 1) == CastleWarsGame.OUTSIDE
			&& CastleWarsGame.place(ux + 5, uz + 64) == CastleWarsGame.OUTSIDE, "and so are the tunnels");
		check(CastleWarsGame.cloakTeam(1, 0) == CastleWarsGame.SARADOMIN && CastleWarsGame.cloakTeam(0, 1) == CastleWarsGame.ZAMORAK
			&& CastleWarsGame.cloakTeam(0, 0) == CastleWarsGame.TEAM_NONE, "the cloak says the team");
	}

	static int side(int score, int flag) {
		// Bits 24-31 and 21-22, written out (all.varbit castlewars_*_score and _flag): a test that read
		// the plugin's own shifts would agree with any value they were changed to.
		return score << 24 | flag << 21 | 0x1FFFFF;
	}

	static void varps() {
		CastleWarsGame g = new CastleWarsGame();
		int main = 7 << 21 | 12 << 10 | 0x3FF;
		g.tick(SARA_BASE_X, SARA_BASE_Z, CastleWarsGame.SARADOMIN, side(3, 1), side(2, 2), 17, main);
		check(g.score[CastleWarsGame.ZAMORAK] == 3 && g.score[CastleWarsGame.SARADOMIN] == 2,
			"each side's score is its varp's top byte, whatever is under it");
		check(g.flag[CastleWarsGame.ZAMORAK] == 1 && g.flag[CastleWarsGame.SARADOMIN] == 2,
			"each standard is the two bits under it");
		check(g.caps == 7 && g.kills == 12, "your captures and kills come out of castlewars_main when it is sent");
		g.tick(SARA_BASE_X, SARA_BASE_Z, CastleWarsGame.SARADOMIN, side(255, 0), 0, 17, -1);
		check(g.score[CastleWarsGame.ZAMORAK] == 255 && g.flag[CastleWarsGame.ZAMORAK] == 0,
			"a full byte reads 255, not a negative");
		check(g.caps == -1 && g.kills == -1, "and when it is not sent, neither is known");
		check(CastleWarsGame.flagText(0).equals("safe") && CastleWarsGame.flagText(1).equals("taken")
			&& CastleWarsGame.flagText(2).equals("dropped"), "0 safe, 1 taken, 2 dropped, as the overlay draws them");
		g.tick(ZAM_ROOM_X, ZAM_ROOM_Z, CastleWarsGame.TEAM_NONE, 0, 0, 3, -1);
		check(g.team == CastleWarsGame.ZAMORAK, "no cloak read yet in Zamorak's room: Zamorak, by the room");
		g.tick(ZAM_ROOM_X, ZAM_ROOM_Z, CastleWarsGame.SARADOMIN, 0, 0, 3, -1);
		check(g.team == CastleWarsGame.SARADOMIN, "a cloak wins over the room");
	}

	static void start() {
		CastleWarsGame g = new CastleWarsGame();
		check(!g.tick(LOBBY_X, LOBBY_Z, CastleWarsGame.TEAM_NONE, 0, 0, 0, -1), "the lobby: nothing");
		check(!g.tick(SARA_ROOM_X, SARA_ROOM_Z, CastleWarsGame.SARADOMIN, 0, 0, 2, -1), "into the waiting room: not a start");
		check(!g.tick(SARA_ROOM_X, SARA_ROOM_Z, CastleWarsGame.SARADOMIN, 0, 0, 2, -1), "waiting: not a start");
		check(g.tick(SARA_BASE_X, SARA_BASE_Z, CastleWarsGame.SARADOMIN, 0, 0, 20, -1), "moved into the castle: the game started");
		check(!g.tick(SARA_BASE_X, SARA_BASE_Z, CastleWarsGame.SARADOMIN, 0, 0, 20, -1), "once, not every tick of it");
		check(!g.tick(TUNNELS_X, TUNNELS_Z, CastleWarsGame.SARADOMIN, 0, 0, 20, -1), "down into the tunnels is still the same game");
		CastleWarsGame logged = new CastleWarsGame();
		check(!logged.tick(SARA_BASE_X, SARA_BASE_Z, CastleWarsGame.SARADOMIN, 0, 0, 12, -1),
			"logging in already in a game is not a start");
		check(!logged.tick(LOBBY_X, LOBBY_Z, CastleWarsGame.TEAM_NONE, 0, 0, 0, -1)
			&& !logged.tick(SARA_BASE_X, SARA_BASE_Z, CastleWarsGame.SARADOMIN, 0, 0, 12, -1),
			"nor is walking from the lobby straight in");
	}

	static void clock() {
		CastleWarsGame g = new CastleWarsGame();
		g.tick(SARA_BASE_X, SARA_BASE_Z, 0, 0, 0, 20, -1);
		check(g.timerTicks == -1 && g.timeText().equals("20 min"), "in from the start: \"20 min\", not a second claimed");
		g.tick(SARA_BASE_X, SARA_BASE_Z, 0, 0, 0, 20, -1);
		check(g.timeText().equals("20 min"), "still 20, still minutes");
		g.tick(SARA_BASE_X, SARA_BASE_Z, 0, 0, 0, 19, -1);
		check(g.timerTicks == 1900 && g.timeText().equals("19:00"), "the minute turns over: exactly 19:00 (" + g.timeText() + ")");
		for (int i = 0; i < 10; i++) {
			g.tick(SARA_BASE_X, SARA_BASE_Z, 0, 0, 0, 19, -1);
		}
		check(g.timeText().equals("18:54"), "ten ticks later, 18:54 (" + g.timeText() + ")");
		for (int i = 0; i < 200; i++) {
			g.tick(SARA_BASE_X, SARA_BASE_Z, 0, 0, 0, 19, -1);
		}
		check(g.timeText().equals("18:00"), "a late varp: held at the server's minute, never counted past it (" + g.timeText() + ")");
		g.tick(SARA_BASE_X, SARA_BASE_Z, 0, 0, 0, 18, -1);
		check(g.timeText().equals("18:00"), "and back in step when it comes");
		g.tick(SARA_BASE_X, SARA_BASE_Z, 0, 0, 0, 1, -1);
		check(g.timeText().equals("1 min"), "a jump of more than one is not a minute turning over");
		g.tick(SARA_BASE_X, SARA_BASE_Z, 0, 0, 0, 0, -1);
		check(g.timeText().equals("0:00"), "the last minute turning over is 0:00");

		CastleWarsGame room = new CastleWarsGame();
		room.tick(SARA_ROOM_X, SARA_ROOM_Z, 0, 0, 0, 3, -1);
		room.tick(SARA_ROOM_X, SARA_ROOM_Z, 0, 0, 0, 2, -1);
		check(room.timeText().equals("2:00"), "the waiting room's clock turns exact the same way");
		room.tick(SARA_BASE_X, SARA_BASE_Z, 0, 0, 0, 1, -1);
		check(room.timeText().equals("1 min"), "a different place is a different clock: 2 down to 1 across the move is no minute");
	}

	static List<String> lines(CastleWarsPlugin p, List<Integer> colours) {
		return p.lines(colours);
	}

	static void box() {
		CastleWarsPlugin p = new CastleWarsPlugin();
		p.game.tick(LOBBY_X, LOBBY_Z, CastleWarsGame.TEAM_NONE, 0, 0, 0, -1);
		check(p.lines(null).isEmpty(), "in the lobby, nothing");

		p.game.tick(SARA_ROOM_X, SARA_ROOM_Z, CastleWarsGame.SARADOMIN, 0, 0, 0, -1);
		List<Integer> colours = new ArrayList<Integer>();
		List<String> lines = p.lines(colours);
		check(lines.equals(Arrays.asList("Team: Saradomin", "Waiting for players to join the other team.")),
			"waiting with nobody on the other side: the game's own words (" + lines + ")");
		check(colours.get(0) == CastleWarsPlugin.SARADOMIN_COLOUR, "the team line in the team's colour");
		p.game.tick(SARA_ROOM_X, SARA_ROOM_Z, CastleWarsGame.SARADOMIN, 0, 0, 4, -1);
		check(p.lines(null).get(1).equals("Next game: 4 min"), "a game on its way: when it starts");
		p.showWaiting = false;
		check(p.lines(null).isEmpty(), "and none of it with the waiting room switched off");
		p.showWaiting = true;

		p.game.tick(SARA_BASE_X, SARA_BASE_Z, CastleWarsGame.ZAMORAK, side(1, 2), side(2, 0), 13, -1);
		colours = new ArrayList<Integer>();
		lines = p.lines(colours);
		check(lines.equals(Arrays.asList("Team: Zamorak", "Time left: 13 min",
			"Saradomin: 2 captured, standard safe", "Zamorak: 1 captured, standard dropped")),
			"in a game: team, time left, and each side's captures and standard (" + lines + ")");
		check(colours.get(0) == CastleWarsPlugin.ZAMORAK_COLOUR && colours.get(2) == CastleWarsPlugin.SARADOMIN_COLOUR
			&& colours.get(3) == CastleWarsPlugin.ZAMORAK_COLOUR, "each side in its own colour");
		p.showFlags = false;
		check(p.lines(null).get(2).equals("Saradomin: 2 captured"), "the standards can be left off");
		p.showFlags = true;
		p.game.tick(SARA_BASE_X, SARA_BASE_Z, CastleWarsGame.ZAMORAK, 0, 0, 13,
			4 << 21 | 9 << 10);
		lines = p.lines(null);
		check(lines.size() == 6 && lines.get(4).equals("Your captures: 4") && lines.get(5).equals("Your kills: 9"),
			"your own captures and kills, on a server that sends them");
		p.showGame = false;
		check(p.lines(null).isEmpty(), "the game box switched off: nothing in a game");
		boolean clean = true;
		p.showGame = true;
		for (String line : p.lines(null)) {
			String l = line.toLowerCase();
			clean &= l.indexOf("hitpoint") < 0 && l.indexOf("pray") < 0 && l.indexOf("health") < 0;
		}
		check(clean, "nothing about hitpoints, prayer or health");
	}

	static void content() {
		java.io.File dir = contentDir();
		if (dir == null) {
			skip("no content repo beside this one, so the numbers cannot be checked against it");
			return;
		}
		String pack = file(dir, "pack/varp.pack");
		check(pack.indexOf("\n" + CastleWarsGame.VARP_ZAMORAK + "=castlewars_zamorak\n") >= 0
			&& pack.indexOf("\n" + CastleWarsGame.VARP_SARADOMIN + "=castlewars_saradomin\n") >= 0
			&& pack.indexOf("\n" + CastleWarsGame.VARP_MAIN + "=castlewars_main\n") >= 0
			&& pack.indexOf("\n" + CastleWarsGame.VARP_TIMER + "=castlewars_timer\n") >= 0, "the four varp ids are the content's");
		String all = file(dir, "scripts/_unpack/377/all.varp");
		check(record(all, "castlewars_zamorak").indexOf("transmit=yes") >= 0
			&& record(all, "castlewars_saradomin").indexOf("transmit=yes") >= 0
			&& record(all, "castlewars_timer").indexOf("transmit=yes") >= 0, "the score, standards and timer are sent");
		check(record(all, "castlewars_main").indexOf("transmit=yes") >= 0,
			"castlewars_main is sent too (content #174); captures and kills still wait on isVarpSent, for a server older than that");
		check(record(all, "castlewars_team").indexOf("transmit") < 0, "and nor is the team, which is why the cloak is read");

		String bits = file(dir, "scripts/_unpack/377/all.varbit");
		check(varbit(bits, "castlewars_zamorak_score", "castlewars_zamorak", 24, 31)
			&& varbit(bits, "castlewars_saradomin_score", "castlewars_saradomin", 24, 31), "the scores are bits 24-31");
		check(varbit(bits, "castlewars_zamorak_flag", "castlewars_zamorak", 21, 22)
			&& varbit(bits, "castlewars_saradomin_flag", "castlewars_saradomin", 21, 22), "the standards bits 21-22");
		check(varbit(bits, "castlewars_kills", "castlewars_main", 10, 20)
			&& varbit(bits, "castlewars_caps", "castlewars_main", 21, 31), "kills 10-20 and captures 21-31");

		String obj = file(dir, "pack/obj.pack");
		check(obj.indexOf("\n" + CastleWarsGame.CLOAK_SARADOMIN + "=castlewars_cloak_saradomin\n") >= 0
			&& obj.indexOf("\n" + CastleWarsGame.CLOAK_ZAMORAK + "=castlewars_cloak_zamorak\n") >= 0, "the cloaks are 4041 and 4042");

		String game = "scripts/minigames/game_castlewars/";
		String script = file(dir, game + "scripts/castlewars.rs2");
		check(script.indexOf("inzone(0_37_48_0_0, 3_37_48_63_63, $coord)") >= 0
			&& script.indexOf("inzone(0_37_148_0_0, 0_37_148_63_63, $coord)") >= 0, "the game is square 37_48 and the tunnels 37_148");
		check(script.indexOf("inzone(0_37_148_0_0, 0_37_148_25_25, $coord) = true | inzone(0_37_148_40_40, 0_37_148_63_63, $coord)") >= 0,
			"the waiting rooms are its 0-25 and 40-63 corners");
		check(script.indexOf("inv_setslot(worn, ^wearpos_back, castlewars_cloak_zamorak, 1);") >= 0
			&& script.indexOf("inv_setslot(worn, ^wearpos_back, castlewars_cloak_saradomin, 1);") >= 0,
			"the waiting room puts the team's cloak on you");
		String constant = file(dir, game + "configs/castlewars.constant");
		check(constant.indexOf("^castlewars_team_saradomin = " + CastleWarsGame.SARADOMIN + "\n") >= 0
			&& constant.indexOf("^castlewars_team_zamorak = " + CastleWarsGame.ZAMORAK + "\n") >= 0, "Saradomin is team 0, Zamorak 1");
		String npc = file(dir, game + "configs/castlewars.npc");
		int judge = npc.indexOf("[castlewars_judge]");
		int next = judge < 0 ? -1 : npc.indexOf("\n[", judge + 1);
		check(judge >= 0 && npc.substring(judge, next < 0 ? npc.length() : next).indexOf("\ntimer=5\n") >= 0,
			"the judge ticks every 5, so 20 of his ticks are a minute");
		String controller = file(dir, game + "scripts/castlewars_controller.rs2");
		check(controller.indexOf("%castlewars_timer = sub(25, divide(%npc_int, 20));") >= 0
			&& controller.indexOf("if (%npc_int >= 500) { // game ends") >= 0, "the game's clock is 25 less his ticks over 20, ending at 500");
		String timer = file(dir, game + "scripts/castlewars_timer.rs2");
		check(timer.indexOf("%castlewars_timer = sub(5, divide(%npc_int, 20));") >= 0
			&& timer.indexOf("%castlewars_timer = 0;") >= 0, "and the waiting room's 5 less, with 0 for waiting for players");
		String overlay = file(dir, "scripts/interfaces/inter_221.if");
		check(overlay.indexOf("text=" + CastleWarsPlugin.WAITING_FOR_PLAYERS + "\n") >= 0, "the waiting line is inter_221's own");
		check(file(dir, "scripts/interfaces/inter_215.if").indexOf("script1op1=push_varbit,castlewars_saradomin_flag") >= 0,
			"the game's overlay draws the standards from the same bits");
	}

	static String record(String all, String name) {
		int at = all.indexOf("\n[" + name + "]\n");
		if (at < 0) {
			return "";
		}
		int end = all.indexOf("\n[", at + 2);
		return end < 0 ? all.substring(at) : all.substring(at, end);
	}

	static boolean varbit(String all, String name, String base, int start, int end) {
		String r = record(all, name);
		return r.indexOf("\nbasevar=" + base + "\n") >= 0 && r.indexOf("\nstartbit=" + start + "\n") >= 0
			&& r.indexOf("\nendbit=" + end + "\n") >= 0;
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
		Component.types = new Component[4000];
		Component.data = new byte[4000][];
		Component worn = new Component();
		worn.id = 1688;
		worn.type = 2;
		worn.width = 3;
		worn.height = 5;
		worn.invSlotObjId = new int[14];
		worn.invSlotObjCount = new int[14];
		worn.invSlotOffsetX = new int[20];
		worn.invSlotOffsetY = new int[20];
		Component.types[1688] = worn;
		worn.invSlotObjId[1] = CastleWarsGame.CLOAK_ZAMORAK + 1;
		worn.invSlotObjCount[1] = 1;
		stand(client, ZAM_ROOM_X, ZAM_ROOM_Z);

		PluginManager manager = new PluginManager(client, null, null, null);
		manager.reload();
		PluginManager.Entry entry = null;
		boolean startedOn = false;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("castle-wars")) {
				entry = e;
				startedOn = e.isEnabled();
			}
		}
		check(entry != null, "the plugin is built in");
		if (entry == null) {
			return;
		}
		check(!startedOn, "and starts switched off");
		manager.setEnabled(entry, true);
		CastleWarsPlugin p = (CastleWarsPlugin) plugin(entry);
		sendVarp(client, CastleWarsGame.VARP_TIMER, 3);
		manager.onGameTick();
		check(p.game.place == CastleWarsGame.WAITING && p.game.team == CastleWarsGame.ZAMORAK && p.game.timer == 3,
			"in Zamorak's waiting room with the cloak on and 3 on the timer: it reads all three");
		sendVarp(client, CastleWarsGame.VARP_ZAMORAK, side(1, 1) & ~0x1FFFFF);
		sendVarp(client, CastleWarsGame.VARP_SARADOMIN, side(4, 0) & ~0x1FFFFF);
		sendVarp(client, CastleWarsGame.VARP_TIMER, 20);
		stand(client, SARA_BASE_X - 50, SARA_BASE_Z + 50);
		manager.onGameTick();
		check(p.game.place == CastleWarsGame.GAME && p.notices == 1, "into the castle: one start notice");
		check(p.game.score[CastleWarsGame.SARADOMIN] == 4 && p.game.score[CastleWarsGame.ZAMORAK] == 1
			&& p.game.flag[CastleWarsGame.ZAMORAK] == 1, "the score and standards from the client's own varps");
		check(p.game.caps == -1, "castlewars_main never sent: no captures line");
		sendVarp(client, CastleWarsGame.VARP_MAIN, 2 << 21);
		manager.onGameTick();
		check(p.game.caps == 2 && p.notices == 1, "sent: your 2 captures, and no second notice");
		p.notifyStart = false;
		stand(client, ZAM_ROOM_X, ZAM_ROOM_Z);
		manager.onGameTick();
		stand(client, SARA_BASE_X, SARA_BASE_Z);
		manager.onGameTick();
		check(p.notices == 1, "with the notice switched off, the next start says nothing");
		manager.setEnabled(entry, false);
	}

	/** A varp as the server sends one: through Client.applyVarp, the body every varp packet shares. */
	static void sendVarp(Client client, int varp, int value) throws Exception {
		if (jagex2.config.VarpType.field1507 == null) {
			jagex2.config.VarpType.field1507 = new jagex2.config.VarpType[Client.VARP_COUNT];
			for (int i = 0; i < Client.VARP_COUNT; i++) {
				jagex2.config.VarpType.field1507[i] = new jagex2.config.VarpType();
			}
		}
		java.lang.reflect.Method m = Client.class.getDeclaredMethod("applyVarp", int.class, int.class);
		m.setAccessible(true);
		m.invoke(client, varp, value);
	}

	/** Puts the local player on a world tile, the way a region load and a position update would. */
	static void stand(Client client, int x, int z) {
		client.sceneBaseTileX = x - 52;
		client.sceneBaseTileZ = z - 52;
		Client.localPlayer.field1157 = 52 * 128 + 64;
		Client.localPlayer.field1158 = 52 * 128 + 64;
	}

	static Object plugin(PluginManager.Entry entry) throws Exception {
		java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
		field.setAccessible(true);
		return field.get(entry);
	}

	static java.io.File contentDir() {
		String root = System.getProperty("dp.root", ".");
		String named = System.getProperty("dp.content", "");
		java.io.File dir = named.length() > 0 ? new java.io.File(named)
			: new java.io.File(new java.io.File(root).getAbsoluteFile().getParentFile(), "DeathPlateau-Content");
		return dir.isDirectory() ? dir : null;
	}

	static String file(java.io.File dir, String rel) {
		try {
			byte[] bytes = java.nio.file.Files.readAllBytes(new java.io.File(dir, rel).toPath());
			return new String(bytes, "UTF-8").replace("\r\n", "\n");
		} catch (Throwable missing) {
			return "";
		}
	}
}
