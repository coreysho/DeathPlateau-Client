/*
 * Headless test for the Pest Control plugin.
 *
 * WHAT THIS GUARDS. Everything the plugin shows is worked out, not told: the server sends no
 * clock, no knight hitpoints and no portal states (configs/pest_solo.varp), so the island is found
 * from where a portal stands, the clock is counted from the lander's teleport, and a portal is
 * destroyed when its last hitsplat read 0. Each of those fails quietly - a corner one tile out
 * finds no game at all, a clock started a tick late is a tick wrong for eight minutes, a portal
 * walked out of view reads destroyed - and every failure still draws a tidy panel.
 *
 * So the model (PestControlGame) is fed npcs and chat by hand, and the content's own numbers
 * are read back out of DeathPlateau-Content when it is checked out beside this repo.
 */
package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import jagex2.client.plugin.Actor;
import jagex2.client.plugin.event.ChatMessage;

public class PestControlTest {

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

	/** Where this run's island is: an instance corner, nowhere near the template square. */
	static final int BX = 6400 + 128 * 3;
	static final int BZ = 6400 + 128 * 5;

	static PestControlGame.Seen knight() {
		return new PestControlGame.Seen(PestControlGame.KNIGHT_ID, BX + 32, BZ + 32, -1, -1);
	}

	static PestControlGame.Seen portal(int i, int health, int max) {
		return new PestControlGame.Seen(PestControlGame.PORTAL_ID[i], BX + PestControlGame.PORTAL_AT[i][0],
			BZ + PestControlGame.PORTAL_AT[i][1], health, max);
	}

	static List<PestControlGame.Seen> of(PestControlGame.Seen... seen) {
		return new ArrayList<PestControlGame.Seen>(Arrays.asList(seen));
	}

	/** The outpost, where the lander squire stands: 0_41_41_33_24 = (2657, 2648). */
	static final int OUT_X = 2657;
	static final int OUT_Z = 2648;

	/** ^pest_solo_landing, 0_41_40_35_19, inside this run's instance. */
	static final int LAND_X = BX + 35;
	static final int LAND_Z = BZ + 19;

	/** A game watched from the pier: a tick on the outpost, then the lander puts you down. */
	static PestControlGame landed() {
		PestControlGame g = new PestControlGame();
		g.tick(of(), OUT_X, OUT_Z);
		g.tick(of(knight(), portal(2, -1, -1), portal(3, -1, -1)), LAND_X, LAND_Z);
		return g;
	}

	public static void main(String[] args) {
		System.out.println("1. finding the island");
		finding();
		System.out.println();
		System.out.println("2. the clock");
		clock();
		System.out.println();
		System.out.println("3. the portals");
		portals();
		System.out.println();
		System.out.println("4. the Void Knight");
		knight_();
		System.out.println();
		System.out.println("5. leaving");
		leaving();
		System.out.println();
		System.out.println("6. what is drawn");
		drawn();
		System.out.println();
		System.out.println("7. the client's numbers");
		clientNumbers();
		System.out.println();
		System.out.println("8. against the content");
		content();
		System.out.println();
		if (fails == 0) {
			System.out.println("ALL PASS" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		} else {
			System.out.println(fails + " FAILED");
		}
		System.exit(fails == 0 ? 0 : 1);
	}

	static void finding() {
		PestControlGame g = landed();
		check(g.inGame, "the knight in view with the player on his island is a game");
		check(g.baseX == BX && g.baseZ == BZ, "the island's corner is the knight's tile less 32,32");

		for (int i = 0; i < 4; i++) {
			PestControlGame one = new PestControlGame();
			one.tick(of(portal(i, -1, -1)), BX + 30, BZ + 30);
			check(one.inGame && one.baseX == BX && one.baseZ == BZ,
				PestControlGame.PORTAL_NAME[i] + " portal alone finds the same corner");
		}

		PestControlGame away = new PestControlGame();
		away.tick(of(knight()), BX + 70, BZ + 30);
		check(!away.inGame, "a knight seen from off his island is not a game");

		PestControlGame other = new PestControlGame();
		other.tick(of(new PestControlGame.Seen(3786, BX + 32, BZ + 32, -1, -1)), BX + 32, BZ + 30);
		check(!other.inGame, "the outpost's own Void Knight (pest_voidknight_1) is not the game's");

		check(PestControlGame.portalIndex(3777) == 0 && PestControlGame.portalIndex(3780) == 3
			&& PestControlGame.portalIndex(3781) == -1, "portal ids are 3777-3780 and nothing else");
	}

	static void clock() {
		PestControlGame g = landed();
		check(g.fromStart, "a game found the tick the lander lands is watched from its start");
		check(g.ticksLeft() == 800, "it starts with the content's 800 ticks");
		check(g.lines(true, true).get(0).equals("Time left: 8:00"), "which is 8:00");
		for (int i = 0; i < 10; i++) {
			g.tick(of(knight()), LAND_X, LAND_Z);
		}
		check(g.ticksLeft() == 790, "ten ticks later, 790");
		check(g.lines(true, true).get(0).equals("Time left: 7:54"), "which is 7:54");

		PestControlGame late = new PestControlGame();
		late.tick(of(), OUT_X, OUT_Z);
		late.tick(of(), LAND_X, LAND_Z);
		late.tick(of(), LAND_X, LAND_Z);
		late.tick(of(knight()), LAND_X, LAND_Z);
		check(late.fromStart && late.ticksLeft() == 798,
			"seen two ticks after the teleport, the clock has already lost two");

		PestControlGame mid = new PestControlGame();
		mid.tick(of(knight()), BX + 30, BZ + 30);
		check(mid.inGame && !mid.fromStart && mid.ticksLeft() == -1,
			"a game the plugin did not see start has no clock");
		check(mid.lines(true, true).get(0).equals("Time left: not known"), "and says so");

		PestControlGame walked = new PestControlGame();
		walked.tick(of(), LAND_X - 1, LAND_Z - 1);
		walked.tick(of(knight()), LAND_X, LAND_Z);
		check(!walked.fromStart, "a step is not a teleport, so no clock from one");

		PestControlGame stale = new PestControlGame();
		stale.tick(of(), OUT_X, OUT_Z);
		// Five, written out: the slack is a few ticks for a late packet, and a test that read
		// the constant would agree with any value it was changed to.
		for (int i = 0; i < 5; i++) {
			stale.tick(of(), LAND_X, LAND_Z);
		}
		stale.tick(of(knight()), LAND_X, LAND_Z);
		check(!stale.fromStart, "an island first seen long after the teleport has no clock");

		check(!g.lines(false, true).get(0).startsWith("Time"), "the time line can be switched off");
	}

	static void portals() {
		PestControlGame g = landed();
		check(g.portalsLeft() == 4, "a game watched from its start has four portals standing");
		check(g.portalState(0, true).equals("ATK"), "one never hit is attackable, with no health claimed for it");

		g.tick(of(portal(2, 37, 50)), LAND_X + 5, LAND_Z);
		check(g.healthText(2).equals("37/50"), "a hitsplat's two bytes are its health");
		check(g.portalState(2, true).equals("ATK 37/50"), "and the panel says so");
		check(g.portalState(2, false).equals("ATK"), "or not, with health switched off");
		check(g.inView[2] && !g.inView[0], "only what is in view is in view");

		g.tick(of(), LAND_X + 5, LAND_Z);
		check(!g.destroyed[2] && g.healthText(2).equals("37/50"),
			"a portal walked out of view is still standing, at its last health");
		check(!g.inView[2], "and no longer in view, so nothing is drawn where it was");

		g.tick(of(portal(2, 0, 50)), LAND_X + 5, LAND_Z);
		check(g.destroyed[2], "a last hitsplat of 0 is a destroyed portal");
		g.tick(of(), LAND_X + 5, LAND_Z);
		check(g.destroyed[2] && g.portalState(2, true).equals("destroyed"), "and it stays destroyed");
		check(g.portalsLeft() == 3, "three left");

		g.tick(of(portal(1, 60, 50)), LAND_X + 5, LAND_Z);
		check(g.health[1] == 60, "the model keeps what it was told (Actor is what clamps)");

		PestControlGame mid = new PestControlGame();
		mid.tick(of(knight(), portal(3, 20, 50)), BX + 30, BZ + 20);
		check(mid.portalState(0, true).equals("not seen yet"),
			"halfway into a game, a portal never seen might be gone, so it is not called ATK");
		check(mid.portalState(3, true).equals("ATK 20/50"), "one in view is");
		check(mid.portalsLeft() == -1, "and the count is not known");
		check(mid.lines(true, true).get(1).equals("Portals left: ? of 4"), "the panel says ?");

		PestControlGame far = landed();
		PestControlGame.Seen elsewhere = new PestControlGame.Seen(3777, BX + 200, BZ + 4, 0, 50);
		far.tick(of(elsewhere), LAND_X, LAND_Z);
		check(!far.destroyed[0], "a portal in the instance next door is not this game's");
	}

	static void knight_() {
		PestControlGame g = landed();
		check(g.lines(true, true).get(2).equals("Void Knight: above half"), "he starts above half");
		g.chat("@dbl@The Void Knight is wounded.@bla@");
		check(g.knight == PestControlGame.KNIGHT_WOUNDED, "the game's line, colour tags and all, wounds him");
		check(g.lines(true, true).get(2).equals("Void Knight: wounded"), "and the panel says so");
		g.chat("@dre@The Void Knight is badly wounded!@bla@");
		check(g.knight == PestControlGame.KNIGHT_BADLY_WOUNDED, "badly wounded at a quarter");
		g.chat("@dbl@The Void Knight is wounded.@bla@");
		check(g.knight == PestControlGame.KNIGHT_BADLY_WOUNDED, "a late half-way line does not heal him");

		PestControlGame idle = new PestControlGame();
		idle.chat("The Void Knight is wounded.");
		check(idle.knight == PestControlGame.KNIGHT_ABOVE_HALF, "out of a game the line means nothing");

		PestControlPlugin p = new PestControlPlugin();
		p.game = landed();
		p.onChatMessage(new ChatMessage("Somebody", "The Void Knight is badly wounded!", 2));
		check(p.game.knight == PestControlGame.KNIGHT_ABOVE_HALF, "a player typing it in public chat wounds nobody");
		p.onChatMessage(new ChatMessage("", "@dre@The Void Knight is badly wounded!@bla@", 0));
		check(p.game.knight == PestControlGame.KNIGHT_BADLY_WOUNDED, "a game message does");
	}

	static void leaving() {
		PestControlGame g = landed();
		g.tick(of(portal(2, 0, 50)), LAND_X, LAND_Z);
		g.tick(of(), OUT_X, OUT_Z);
		check(!g.inGame, "the teleport back to the outpost ends the game");
		check(g.lines(true, true).isEmpty(), "and the panel goes");
		g.tick(of(), OUT_X, OUT_Z);
		g.tick(of(knight(), portal(2, -1, -1)), LAND_X, LAND_Z);
		check(g.inGame && g.fromStart && g.ticksLeft() == 800, "the next landing is a new game, clock and all");
		check(!g.destroyed[2] && g.maxHealth[2] == -1, "with nothing carried over from the last");
		check(g.knight == PestControlGame.KNIGHT_ABOVE_HALF, "the knight too");
		g.tick(of(), BX + 64, BZ + 10);
		check(!g.inGame, "a step past the island's edge is off it");
	}

	static void drawn() {
		PestControlGame g = landed();
		check(PestControlPlugin.label(g, 2, true).equals("ATK"), "RuneLite's word on an unhurt portal");
		g.tick(of(portal(2, 12, 50)), LAND_X, LAND_Z);
		check(PestControlPlugin.label(g, 2, true).equals("ATK 12/50"), "with its health once hit");
		check(PestControlPlugin.label(g, 2, false).equals("ATK"), "or without");
		g.tick(of(portal(2, 0, 50)), LAND_X, LAND_Z);
		check(PestControlPlugin.label(g, 2, true).equals("DEAD"), "and DEAD while it dies");

		List<String> lines = landed().lines(true, true);
		check(lines.size() == 7, "time, portals left, knight and four portals");
		check(lines.get(3).startsWith("West:") && lines.get(4).startsWith("East:")
			&& lines.get(5).startsWith("South-east:") && lines.get(6).startsWith("South-west:"),
			"the four in the content's index order, named by where they stand");

		int[][] ring = PestControlPlugin.ring(10, 20, 3);
		check(ring.length == 13, "a 3x3 outline is 12 tile edges, 13 corners");
		check(ring[0][0] == 10 && ring[0][1] == 20 && ring[12][0] == 10 && ring[12][1] == 20,
			"it starts and closes on the south-west corner");
		check(ring[3][0] == 13 && ring[3][1] == 20 && ring[6][0] == 13 && ring[6][1] == 23
			&& ring[9][0] == 10 && ring[9][1] == 23, "and turns at the other three corners");
		boolean adjacent = true;
		for (int i = 1; i < ring.length; i++) {
			int step = Math.abs(ring[i][0] - ring[i - 1][0]) + Math.abs(ring[i][1] - ring[i - 1][1]);
			adjacent &= step == 1;
		}
		check(adjacent, "one tile edge at a time, so the line follows the ground");
	}

	static void clientNumbers() {
		check(PestControlPlugin.southWest(5 * 128 + 3 * 64, 3) == 5,
			"a 3x3 npc's fine x is its middle (tile * 128 + size * 64): back to the corner it was placed by");
		check(PestControlPlugin.southWest(5 * 128 + 64, 1) == 5, "a 1x1 npc's is its own tile");

		Actor hit = new Actor("Portal", 0, 3777, 640, 640, 3, false, 37, 50);
		check(hit.health == 37 && hit.maxHealth == 50, "an npc carries its health bar's two bytes");
		Actor over = new Actor("Portal", 0, 3777, 640, 640, 3, false, 80, 50);
		check(over.health == 50, "never more than its most");
		Actor never = new Actor("Portal", 0, 3777, 640, 640, 3, false, -1, -1);
		check(never.health == -1 && never.maxHealth == -1, "-1 before anything has hit it");
		Actor old = new Actor("Portal", 0, 3777, 640, 640, 3, false);
		check(old.health == -1 && old.maxHealth == -1, "the old constructor still builds one, with no health");
		Actor player = new Actor("Somebody", 3, -1, 640, 640, 1, false, 7, 10);
		check(player.health == 7 && player.maxHealth == 10,
			"a player built with a health bar carries it (getActor, for Opponent information)");

		String ctx = read("src/main/java/jagex2/client/plugin/PluginContext.java");
		int at = ctx.indexOf("public List<Actor> getNpcs()");
		int end = at < 0 ? -1 : ctx.indexOf("sortByDistanceFromPlayer", at);
		String body = at < 0 || end < 0 ? "" : ctx.substring(at, end);
		check(body.indexOf("npc.field1144 > 0 ? npc.field1143 : -1") >= 0,
			"getNpcs passes the DAMAGE mask's current health (field1143)");
		check(body.indexOf("npc.field1144 > 0 ? npc.field1144 : -1") >= 0,
			"and its most (field1144), -1 until the first hitsplat");
		String client = read("src/main/java/jagex2/client/Client.java");
		check(client.indexOf("var7.field1143 = arg0.g1();") >= 0 && client.indexOf("var7.field1144 = arg0.g1_alt3();") >= 0,
			"the npc DAMAGE mask still writes those two fields");
	}

	static void content() {
		String root = System.getProperty("dp.root", ".");
		String named = System.getProperty("dp.content", "");
		java.io.File dir = named.length() > 0 ? new java.io.File(named)
			: new java.io.File(new java.io.File(root).getAbsoluteFile().getParentFile(), "DeathPlateau-Content");
		if (!dir.isDirectory()) {
			skip("no content repo beside this one, so the numbers cannot be checked against it");
			return;
		}
		String pack = file(dir, "pack/npc.pack");
		for (int i = 0; i < 4; i++) {
			check(pack.indexOf("\n" + PestControlGame.PORTAL_ID[i] + "=pest_portal_" + (i + 1) + "_active\n") >= 0,
				"npc " + PestControlGame.PORTAL_ID[i] + " is pest_portal_" + (i + 1) + "_active");
		}
		check(pack.indexOf("\n" + PestControlGame.KNIGHT_ID + "=pest_voidknight_control1\n") >= 0,
			"npc " + PestControlGame.KNIGHT_ID + " is pest_voidknight_control1");

		String game = "scripts/minigames/game_pest/";
		String constant = file(dir, game + "configs/pest_solo.constant");
		String[] suffix = { "w", "e", "se", "sw" };
		for (int i = 0; i < 4; i++) {
			check(constant.indexOf("^pest_solo_portal_" + suffix[i] + " = 0_41_40_" + PestControlGame.PORTAL_AT[i][0]
				+ "_" + PestControlGame.PORTAL_AT[i][1] + "\n") >= 0,
				PestControlGame.PORTAL_NAME[i] + " portal stands where pest_solo.constant puts it");
		}
		String enumFile = file(dir, game + "configs/pest_solo.enum");
		for (int i = 0; i < 4; i++) {
			check(enumFile.indexOf("val=" + i + ",^pest_solo_portal_" + suffix[i] + "\n") >= 0
				&& enumFile.indexOf("val=" + i + ",pest_portal_" + (i + 1) + "_active\n") >= 0,
				"pest_solo.enum index " + i + " pairs portal " + (i + 1) + " with the " + suffix[i] + " frame");
		}
		check(constant.indexOf("^pest_solo_knight_coord = 0_41_40_" + PestControlGame.KNIGHT_AT[0] + "_"
			+ PestControlGame.KNIGHT_AT[1] + "\n") >= 0, "the knight stands where pest_solo.constant puts him");
		check(constant.indexOf("^pest_solo_ticks = " + PestControlGame.GAME_TICKS + "\n") >= 0,
			"the game lasts ^pest_solo_ticks");
		check(constant.indexOf("^pest_solo_template = 0_41_40_0_0\n") >= 0
			&& constant.indexOf("^pest_solo_zones = 8\n") >= 0, "the island is one whole 64x64 square");

		String script = file(dir, game + "scripts/pest_solo.rs2");
		check(script.indexOf("mes(\"@dbl@" + PestControlGame.WOUNDED + "@bla@\");") >= 0,
			"the half-way line is the game's, word for word");
		check(script.indexOf("mes(\"@dre@" + PestControlGame.BADLY_WOUNDED + "@bla@\");") >= 0,
			"so is the quarter line");
		int start = script.indexOf("[proc,pest_solo_start]");
		int build = script.indexOf("[proc,pest_solo_build]");
		String body = start < 0 || build < 0 ? "" : script.substring(start, build);
		int tele = body.indexOf("p_teleport(~pest_solo_at(^pest_solo_landing));\n~pest_solo_spawn_knight;");
		check(tele >= 0 && body.indexOf("settimer(pest_solo_tick, 1);", tele) > tele,
			"the lander's teleport, the knight and the clock all start in one script, which the count relies on");
		check(script.indexOf("shield") < 0, "the game has no portal shields to show");

		String varp = file(dir, game + "configs/pest_solo.varp");
		check(varp.indexOf("[pest_solo_ticks]") >= 0 && varp.indexOf("transmit") < 0,
			"the clock and the knight are not sent to the client - if that changes, read them instead");
	}

	static String file(java.io.File dir, String rel) {
		try {
			byte[] bytes = java.nio.file.Files.readAllBytes(new java.io.File(dir, rel).toPath());
			return new String(bytes, "UTF-8").replace("\r\n", "\n");
		} catch (Throwable missing) {
			return "";
		}
	}

	static String read(String path) {
		return file(new java.io.File(System.getProperty("dp.root", ".")), path);
	}
}
