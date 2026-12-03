/*
 * Headless test for the Opponent round: Opponent information, and Boosts as info boxes.
 *
 * WHAT THIS GUARDS, in the order a fight goes:
 *
 *   - THE HEALTH. The hit mask's two bytes are exact up to 255 and scaled above it; the content's
 *     hitpoints turn a scaled bar back into numbers. Checked over EVERY hitpoint of every
 *     over-255 npc in the table, against the engine's own scaling, not at a spot or two.
 *   - WHO YOU ARE FIGHTING. RuneLite's rule in this client's terms (OpponentTracker): what you
 *     face once its health bar is up, else what is hitting you - never a banker, never a
 *     shopkeeper looking your way, never a different npc that took a dead one's slot.
 *   - WHEN THE BOX GOES: five seconds after the fight, five seconds after the killing blow.
 *   - THE CLIENT'S SIDE, through a real Client and a real PluginManager: the new PluginContext
 *     reads, the plugin's tick, and what it draws.
 *   - BOOSTS AS INFO BOXES: off by default, the stats' own boxes when asked, in skill order,
 *     and Hitpoints and Prayer never among them.
 *   - THE TABLE against the content (make_hitpoints.py --check), and the engine's scaling that
 *     the arithmetic undoes.
 *
 * The client sections need a display (a Client is an Applet), so the runner provides one; the
 * rules above them are pure and run anywhere.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jagex2.client.Client;
import jagex2.client.plugin.Actor;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginManager;
import jagex2.config.NpcType;
import jagex2.dash3d.ClientNpc;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.PixFont;

public class OpponentTest {

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String why) {
		System.out.println("  SKIP  " + why);
	}

	public static void main(String[] args) {
		System.out.println("1. the health: exact bytes, and a scaled bar turned back into hitpoints");
		healthTests();
		System.out.println();
		System.out.println("2. what is written on the bar");
		textTests();
		System.out.println();
		System.out.println("3. who you are fighting");
		chooseTests();
		System.out.println();
		System.out.println("4. when the box goes");
		timingTests();
		System.out.println();
		System.out.println("5. whom it is fighting");
		targetTests();
		System.out.println();
		System.out.println("6. the hitpoints table");
		tableTests();
		System.out.println();
		System.out.println("7. the client: PluginContext, the plugin's tick, and what it draws");
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
		} else {
			clientTests();
			System.out.println();
			System.out.println("8. Boosts as info boxes");
			boostTests();
		}
		System.out.println();
		System.out.println("9. the content, the engine and the source");
		sourceTests();

		System.out.println();
		System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
		System.exit(fails == 0 ? 0 : 1);
	}

	// ---------------------------------------------------------------- 1

	/** Engine-TS World.ts, as it sends an npc's health bar: exact to 255, scaled into a byte above. */
	static int[] engineBar(int hp, int max) {
		int barMax = max > 255 ? 255 : max;
		int barHp = max > 255 ? Math.min(barMax, (int) Math.ceil((hp * 255.0) / max)) : hp;
		return new int[] { barHp, barMax };
	}

	static void healthTests() {
		int[] small = OpponentTracker.hitpoints(12, 31, 31);
		check(small != null && small[0] == 12 && small[1] == 31, "12 of 31 is read as 12/31");
		int[] noTable = OpponentTracker.hitpoints(12, 31, -1);
		check(noTable != null && noTable[0] == 12 && noTable[1] == 31,
			"...with no table entry too: under 255 the bytes are the numbers");
		int[] scriptChanged = OpponentTracker.hitpoints(40, 80, 60);
		check(scriptChanged != null && scriptChanged[1] == 80,
			"under 255 the bytes win over the table, which a script may have overruled (40/80, table 60)");
		check(OpponentTracker.hitpoints(-1, -1, 31) == null, "an npc never hit has no numbers, table or not");
		int[] graardor = OpponentTracker.hitpoints(200, 255, 255);
		check(graardor != null && graardor[0] == 200 && graardor[1] == 255,
			"a bar of 255 for an npc with exactly 255 is exact (General Graardor 200/255)");
		check(OpponentTracker.hitpoints(128, 255, -1) == null,
			"a bar of 255 with nothing in the table is only a fraction");
		check(OpponentTracker.hitpoints(128, 255, 200) == null,
			"...and so is one whose table says less than 255, which no engine could have scaled");

		// EVERY HITPOINT, for every size of boss this content has and two it may yet have.
		int[] maxes = { 256, 270, 290, 300, 320, 400, 500, 550, 1000, 2000 };
		boolean allClose = true;
		boolean fullExact = true;
		boolean zero = true;
		boolean monotonic = true;
		String worst = "";
		for (int m : maxes) {
			int last = -1;
			int width = (m + 254) / 255;
			for (int hp = 0; hp <= m; hp++) {
				int[] bar = engineBar(hp, m);
				int[] got = OpponentTracker.hitpoints(bar[0], bar[1], m);
				if (got == null || got[1] != m) {
					allClose = false;
					worst = m + ": no reading at " + hp;
					continue;
				}
				// Within half a byte's step of the truth, except on the full byte, which reads as
				// full and so may be up to a step high for a boss that has only been scratched.
				if (bar[0] == 255 ? Math.abs(got[0] - hp) >= width : Math.abs(got[0] - hp) * 2 > width) {
					allClose = false;
					worst = m + ": " + hp + " read as " + got[0];
				}
				if (got[0] < last) {
					monotonic = false;
				}
				last = got[0];
				if (hp == m && got[0] != m) {
					fullExact = false;
				}
				if (hp == 0 && got[0] != 0) {
					zero = false;
				}
			}
		}
		check(allClose, "every hitpoint of a scaled boss reads back within half a byte's step of the truth, a step on the full byte"
			+ (worst.length() > 0 ? " (" + worst + ")" : ""));
		check(fullExact, "...a boss at full health reads its full hitpoints exactly");
		check(zero, "...a dead one reads 0");
		check(monotonic, "...and more health never reads as less");
		int[] zulrah = OpponentTracker.hitpoints(128, 255, 500);
		check(zulrah != null && zulrah[0] == 250 && zulrah[1] == 500, "Zulrah's 128/255 is 250/500");
		int[] sliver = OpponentTracker.hitpoints(1, 255, 400);
		check(sliver != null && sliver[0] >= 1, "a living boss on its last byte never reads 0 (" + (sliver == null ? "-" : sliver[0]) + ")");

		check(OpponentTracker.fraction(-1, -1, 31) < 0, "no bar at all for an npc never hit");
		check(Math.abs(OpponentTracker.fraction(3, 5, 5) - 0.6) < 1e-9, "a bar 3/5 full is 0.6 full");
		check(Math.abs(OpponentTracker.fraction(128, 255, -1) - 128 / 255.0) < 1e-9,
			"a fraction-only bar is as full as the bytes say");
		check(OpponentTracker.fraction(40, 30, -1) == 1.0, "and never fuller than full");
	}

	// ---------------------------------------------------------------- 2

	static void textTests() {
		String hp = OpponentInfoPlugin.STYLE_HITPOINTS;
		String pc = OpponentInfoPlugin.STYLE_PERCENTAGE;
		String both = OpponentInfoPlugin.STYLE_BOTH;
		check("12/35".equals(OpponentTracker.healthText(12, 35, 35, hp)), "numbers: 12/35");
		check("34.3%".equals(OpponentTracker.healthText(12, 35, 35, pc)),
			"percentage: 34.3% (" + OpponentTracker.healthText(12, 35, 35, pc) + ")");
		check("12/35 (34.3%)".equals(OpponentTracker.healthText(12, 35, 35, both)),
			"both: 12/35 (34.3%) (" + OpponentTracker.healthText(12, 35, 35, both) + ")");
		check("250/500".equals(OpponentTracker.healthText(128, 255, 500, hp)), "a scaled boss in numbers: 250/500");
		check("50.2%".equals(OpponentTracker.healthText(128, 255, -1, hp)),
			"only a fraction: a percentage whatever the style says (" + OpponentTracker.healthText(128, 255, -1, hp) + ")");
		check(OpponentTracker.healthText(-1, -1, 31, hp) == null, "never hit: nothing written");
		check("12/35".equals(OpponentTracker.healthText(12, 35, 35, "something old")),
			"a style this release does not offer reads as numbers, not as nothing");
		check("100.0%".equals(OpponentTracker.percent(5, 5)) && "0.0%".equals(OpponentTracker.percent(0, 5))
			&& "66.7%".equals(OpponentTracker.percent(2, 3)),
			"percentages to a tenth, rounded: 100.0%, 0.0%, 66.7%");
		check("0.0%".equals(OpponentTracker.percent(3, 0)), "a zero most is 0.0%, not a division by zero");
	}

	// ---------------------------------------------------------------- 3

	/** A world the test owns: actors by number, whom each faces, whose bar is up. */
	static final class FakeWorld implements OpponentTracker.World {

		int me = 32768 + 12;
		final Map<Integer, Actor> actors = new HashMap<Integer, Actor>();
		final Map<Integer, Integer> faces = new HashMap<Integer, Integer>();
		final List<Integer> combat = new ArrayList<Integer>();

		public int localEntity() {
			return this.me;
		}

		public int interacting(int entity) {
			Integer to = this.faces.get(entity);
			return to == null || !this.actors.containsKey(entity) ? -1 : to;
		}

		public Actor actor(int entity) {
			return this.actors.get(entity);
		}

		public int[] facingYou() {
			List<Integer> out = new ArrayList<Integer>();
			for (Map.Entry<Integer, Integer> e : this.faces.entrySet()) {
				if (e.getValue() == this.me && e.getKey() != this.me && this.actors.containsKey(e.getKey())) {
					out.add(e.getKey());
				}
			}
			java.util.Collections.sort(out);
			int[] ids = new int[out.size()];
			for (int i = 0; i < ids.length; i++) {
				ids[i] = out.get(i);
			}
			return ids;
		}

		public boolean inCombat(int entity) {
			return this.combat.contains(entity);
		}

		void hit(int entity) {
			if (!this.combat.contains(entity)) {
				this.combat.add(entity);
			}
		}

		void calm(int entity) {
			this.combat.remove(Integer.valueOf(entity));
		}
	}

	static Actor npc(String name, int level, int id, int health, int max) {
		return new Actor(name, level, id, 64, 64, 1, false, health, max);
	}

	static Actor player(String name, boolean self) {
		return new Actor(name, 90, -1, 64, 64, 1, self);
	}

	static FakeWorld world() {
		FakeWorld w = new FakeWorld();
		w.actors.put(w.me, player("Tester", true));
		return w;
	}

	static String opponentName(OpponentTracker t, long now) {
		Actor a = t.opponent(now);
		return a == null ? null : a.name;
	}

	static void chooseTests() {
		// You click Attack on a goblin: you face it at once, before anything has hit it.
		FakeWorld w = world();
		w.actors.put(5, npc("Goblin", 2, 100, -1, -1));
		w.faces.put(w.me, 5);
		OpponentTracker t = new OpponentTracker();
		t.tick(w, 1000);
		check(t.opponent(1000) == null, "facing a goblin nothing has hit yet is not a fight: no box");
		// The first swing lands.
		w.actors.put(5, npc("Goblin", 2, 100, 3, 5));
		w.hit(5);
		t.tick(w, 1600);
		check("Goblin".equals(opponentName(t, 1600)), "the first hit on it makes it your opponent");
		check(t.opponent(1600).health == 3 && t.opponent(1600).maxHealth == 5, "...with the health the hit mask sent");
		// A slow weapon: its bar times out between hits, and you are still facing it.
		w.calm(5);
		t.tick(w, 8000);
		check("Goblin".equals(opponentName(t, 8000)), "an opponent stays it while you face it, between slow hits");

		// Talking to a banker: you face it, nothing is hitting anything.
		FakeWorld b = world();
		b.actors.put(9, npc("Banker", 0, 494, -1, -1));
		b.faces.put(b.me, 9);
		b.faces.put(9, b.me);
		OpponentTracker tb = new OpponentTracker();
		tb.tick(b, 1000);
		check(tb.opponent(1000) == null, "talking to a banker draws no box");

		// Auto retaliate off: you face nothing, the goblin faces you and has just hit you.
		FakeWorld r = world();
		r.actors.put(9, npc("Banker", 0, 494, -1, -1));
		r.faces.put(9, r.me);
		r.actors.put(14, npc("Goblin", 2, 100, -1, -1));
		r.faces.put(14, r.me);
		OpponentTracker tr = new OpponentTracker();
		tr.tick(r, 1000);
		check(tr.opponent(1000) == null, "an npc facing you while nothing has hit you is not a fight");
		r.hit(r.me);
		tr.tick(r, 1600);
		check("Goblin".equals(opponentName(tr, 1600)),
			"something hitting you while you face nothing is your opponent - the goblin, not the banker nearer it");
		check(tr.opponent(1600).health < 0, "...shown with no bar until you hit it back");

		// A player attacking you: their name, and their health once a bar has shown it.
		FakeWorld p = world();
		p.actors.put(32768 + 40, player("Zezima", false));
		p.faces.put(32768 + 40, p.me);
		p.hit(p.me);
		OpponentTracker tp = new OpponentTracker();
		tp.tick(p, 1000);
		check("Zezima".equals(opponentName(tp, 1000)), "a player hitting you is your opponent");
		check(tp.opponent(1000).health < 0 && tp.opponent(1000).maxHealth < 0, "...with no numbers before any bar");
		FakeWorld ph = world();
		ph.actors.put(32768 + 40, new Actor("Zezima", 90, -1, 64, 64, 1, false, 61, 99));
		ph.faces.put(32768 + 40, ph.me);
		ph.hit(ph.me);
		OpponentTracker tph = new OpponentTracker();
		tph.tick(ph, 1000);
		Actor pk = tph.opponent(1000);
		check(pk != null && "61/99".equals(OpponentTracker.healthText(pk.health, pk.maxHealth, -1, "Hitpoints")),
			"a player you fight shows their exact hitpoints, 61/99");

		// You attack a player: you face them, and their bar is up once you hit.
		FakeWorld pv = world();
		pv.actors.put(32768 + 40, player("Zezima", false));
		pv.faces.put(pv.me, 32768 + 40);
		OpponentTracker tpv = new OpponentTracker();
		tpv.tick(pv, 1000);
		check(tpv.opponent(1000) == null, "following a player is not fighting them");
		pv.hit(32768 + 40);
		tpv.tick(pv, 1600);
		check("Zezima".equals(opponentName(tpv, 1600)), "hitting the player you face makes them your opponent");

		// Your own number never counts, even if a fake world says you face yourself.
		FakeWorld self = world();
		self.faces.put(self.me, self.me);
		self.hit(self.me);
		OpponentTracker ts = new OpponentTracker();
		ts.tick(self, 1000);
		check(ts.opponent(1000) == null, "you are never your own opponent");

		// Logged out: everything goes.
		w.me = -1;
		t.tick(w, 8600);
		check(t.opponent(8600) == null && t.entity == -1, "logging out forgets the fight");
	}

	// ---------------------------------------------------------------- 4

	static void timingTests() {
		FakeWorld w = world();
		w.actors.put(5, npc("Goblin", 2, 100, 3, 5));
		w.faces.put(w.me, 5);
		w.hit(5);
		OpponentTracker t = new OpponentTracker();
		t.tick(w, 10000);
		// You walk away: your interaction ends, its bar times out.
		w.faces.remove(w.me);
		w.calm(5);
		t.tick(w, 10600);
		check("Goblin".equals(opponentName(t, 14900)), "the box is still there 4.9 seconds after the fight");
		t.tick(w, 15000);
		check("Goblin".equals(opponentName(t, 15000)), "...and at exactly five");
		t.tick(w, 15100);
		check(t.opponent(15100) == null, "...and gone after five, as RuneLite's WAIT");

		// The killing blow: its bar reads 0 and you are still facing it.
		FakeWorld d = world();
		d.actors.put(5, npc("Goblin", 2, 100, 2, 5));
		d.faces.put(d.me, 5);
		d.hit(5);
		OpponentTracker td = new OpponentTracker();
		td.tick(d, 20000);
		d.actors.put(5, npc("Goblin", 2, 100, 0, 5));
		td.tick(d, 20600);
		check(td.opponent(20600) != null && td.opponent(20600).health == 0, "the killing blow is shown, at 0");
		td.tick(d, 24000);
		td.tick(d, 25200);
		check(td.opponent(25200) == null,
			"a dead opponent goes five seconds after it died, even while you still face it");

		// It despawns, and the client hands its slot to a different npc.
		FakeWorld s = world();
		s.actors.put(5, npc("Goblin", 2, 100, 1, 5));
		s.faces.put(s.me, 5);
		s.hit(5);
		OpponentTracker tsl = new OpponentTracker();
		tsl.tick(s, 30000);
		s.faces.remove(s.me);
		s.calm(5);
		s.actors.put(5, npc("Rat", 1, 47, 2, 2));
		tsl.tick(s, 30600);
		Actor shown = tsl.opponent(30600);
		check(shown != null && "Goblin".equals(shown.name),
			"an npc that left keeps its last picture; the rat that took its slot is not read as it");
		check(tsl.entity == -1, "...and the slot is let go of");

		// A new fight replaces the old one at once.
		FakeWorld n = world();
		n.actors.put(5, npc("Goblin", 2, 100, 3, 5));
		n.actors.put(6, npc("Rat", 1, 47, 1, 2));
		n.faces.put(n.me, 5);
		n.hit(5);
		OpponentTracker tn = new OpponentTracker();
		tn.tick(n, 40000);
		n.faces.put(n.me, 6);
		n.hit(6);
		tn.tick(n, 40600);
		check("Rat".equals(opponentName(tn, 40600)), "turning to a new opponent shows the new one at once");
	}

	// ---------------------------------------------------------------- 5

	static void targetTests() {
		FakeWorld w = world();
		w.actors.put(5, npc("Goblin", 2, 100, 3, 5));
		w.actors.put(32768 + 40, player("Zezima", false));
		w.faces.put(w.me, 5);
		w.faces.put(5, 32768 + 40);
		w.hit(5);
		OpponentTracker t = new OpponentTracker();
		t.tick(w, 1000);
		check("Zezima".equals(t.targetName) && !t.targetIsYou, "a goblin turned on somebody else is fighting them");
		w.faces.put(5, w.me);
		t.tick(w, 1600);
		check("Tester".equals(t.targetName) && t.targetIsYou, "one turned on you is fighting you");
		w.faces.remove(5);
		t.tick(w, 2200);
		check(t.targetName == null, "one facing nobody is fighting nobody");
	}

	// ---------------------------------------------------------------- 6

	static void tableTests() {
		int[] table = NpcHitpoints.TABLE;
		check(table.length > 2000 && table.length % 2 == 0, "the table holds pairs, a thousand or more (" + table.length / 2 + ")");
		boolean sorted = true;
		boolean positive = true;
		for (int i = 0; i + 2 < table.length; i += 2) {
			if (table[i] >= table[i + 2]) {
				sorted = false;
			}
		}
		for (int i = 1; i < table.length; i += 2) {
			if (table[i] <= 0) {
				positive = false;
			}
		}
		check(sorted, "in strictly rising id order, which the halving search needs");
		check(positive, "every npc in it has hitpoints to draw a bar from");
		boolean found = true;
		for (int i = 0; i < table.length; i += 2) {
			if (NpcHitpoints.of(table[i]) != table[i + 1]) {
				found = false;
			}
		}
		check(found, "every id is found by the search, and finds its own hitpoints");
		check(NpcHitpoints.of(-1) == -1 && NpcHitpoints.of(999999) == -1, "an id the table lacks is -1");
		int scaled = 0;
		for (int i = 1; i < table.length; i += 2) {
			if (table[i] > 255) {
				scaled++;
			}
		}
		check(scaled > 0, "and some npcs have more than 255, which is what the table is for (" + scaled + ")");
	}

	// ---------------------------------------------------------------- 7

	static Client client;
	static PluginManager manager;
	static RecordingFont font;

	static final int SLOT = 7;
	static final int PID = 12;
	static final int GOBLIN = 100;

	static void clientTests() {
		try {
			client = new Client();
		} catch (Throwable error) {
			check(false, "a client can be built (" + error + ")");
			return;
		}
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		Client.localPlayer.field1157 = 52 * 128 + 64;
		Client.localPlayer.field1158 = 52 * 128 + 64;
		client.localPid = PID;
		font = new RecordingFont();
		manager = new PluginManager(client, font, font, font);
		manager.reload();
		for (PluginManager.Entry entry : manager.getPlugins()) {
			if (entry.isEnabled()) {
				manager.setEnabled(entry, false);
			}
		}
		PluginManager.Entry entry = entry("opponent-info");
		check(entry != null, "Opponent information is one of the built-in plugins");
		if (entry == null) {
			return;
		}
		PluginManager fresh = new PluginManager(client, font, font, font);
		fresh.reload();
		PluginManager.Entry first = null;
		for (PluginManager.Entry e : fresh.getPlugins()) {
			if (e.key.equals("opponent-info")) {
				first = e;
			}
		}
		check(first != null && !first.isEnabled(), "...and it ships switched off");
		check(OpponentInfoPlugin.STYLE_HITPOINTS.equals(text(entry, "hitpointsDisplayStyle")),
			"health is shown as numbers until a player asks otherwise");
		check("true".equals(text(entry, "showOpponentsOpponent")), "and whom it is fighting is on, as RuneLite");
		PluginConfig.Item style = setting(entry, "hitpointsDisplayStyle");
		check(style != null && style.choices().length == 3,
			"the health setting offers RuneLite's three styles");

		NpcType goblinType = goblinType();
		ClientNpc goblin = new ClientNpc();
		goblin.field1370 = goblinType;
		goblin.field1157 = 53 * 128 + 64;
		goblin.field1158 = 52 * 128 + 64;
		client.npcs[SLOT] = goblin;
		client.npcIds[0] = SLOT;
		client.npcCount = 1;
		PluginContext ctx = context();

		check(ctx.getLocalEntity() == PID + 32768, "you are your slot plus 32768 (" + ctx.getLocalEntity() + ")");
		check(ctx.getInteracting(ctx.getLocalEntity()) == -1, "facing nothing reads -1");
		Client.localPlayer.field1156 = SLOT;
		check(ctx.getInteracting(ctx.getLocalEntity()) == SLOT, "facing the goblin reads its slot");
		Actor seen = ctx.getActor(SLOT);
		check(seen != null && seen.npcId == GOBLIN && seen.health == -1, "its slot reads back as the goblin, never hit");
		check(!ctx.isInCombat(SLOT), "...whose health bar is not up");
		goblin.field1143 = 3;
		goblin.field1144 = 5;
		goblin.field1142 = Client.loopCycle + 300;
		seen = ctx.getActor(SLOT);
		check(seen != null && seen.health == 3 && seen.maxHealth == 5, "hit, it reads 3 of 5");
		check(ctx.isInCombat(SLOT), "...and its health bar is up");
		check(!ctx.isInCombat(ctx.getLocalEntity()), "nothing has hit you");
		Actor me = ctx.getActor(ctx.getLocalEntity());
		check(me != null && me.self && me.health == -1, "your own number reads as you, with no health on it");
		check(ctx.getEntitiesFacingYou().length == 0, "the goblin is not facing you yet");
		goblin.field1156 = PID + 32768;
		int[] facing = ctx.getEntitiesFacingYou();
		check(facing.length == 1 && facing[0] == SLOT, "now it is, by its slot");
		check(ctx.getInteracting(SLOT) == PID + 32768, "...and its own facing names you");

		// A player next to you, facing you.
		ClientPlayer other = new ClientPlayer();
		other.name = "Zezima";
		setBoolean(other, "field1680", true);
		other.field1157 = 51 * 128 + 64;
		other.field1158 = 52 * 128 + 64;
		other.field1156 = PID + 32768;
		other.field1143 = 40;
		other.field1144 = 99;
		client.players[40] = other;
		client.playerIds[0] = 40;
		client.playerCount = 1;
		facing = ctx.getEntitiesFacingYou();
		check(facing.length == 2, "a player facing you is counted with the npcs (" + facing.length + ")");
		Actor them = ctx.getActor(32768 + 40);
		check(them != null && "Zezima".equals(them.name) && them.health == 40 && them.maxHealth == 99,
			"a player reads by name, with their last health bar");
		boolean listQuiet = true;
		for (Actor a : ctx.getPlayers()) {
			listQuiet &= a.health == -1 && a.maxHealth == -1;
		}
		check(listQuiet, "...but getPlayers still hands over nobody's health");
		other.field1144 = 0;
		Actor unhit = ctx.getActor(32768 + 40);
		check(unhit != null && unhit.health == -1 && unhit.maxHealth == -1,
			"a player nobody has hit in view has no health to show");
		other.field1144 = 99;
		// Out of the live list: the arrays still hold them, the client does not.
		client.npcCount = 0;
		check(ctx.getActor(SLOT) == null && ctx.getInteracting(SLOT) == -1 && !ctx.isInCombat(SLOT),
			"an npc no longer in the live list is nobody, whatever npcs[] still holds");
		client.npcCount = 1;
		client.playerCount = 0;
		check(ctx.getActor(32768 + 40) == null, "...and so is a player");
		check(ctx.getActor(-1) == null && ctx.getActor(99999) == null, "nonsense numbers are nobody");

		// The plugin, on a real game tick.
		manager.setEnabled(entry, true);
		OpponentInfoPlugin plugin = (OpponentInfoPlugin) plugin(entry);
		manager.onGameTick();
		Actor opponent = plugin.tracker.opponent(System.currentTimeMillis());
		check(opponent != null && opponent.npcId == GOBLIN, "a game tick makes the goblin your opponent");
		List<String> drawn = draw(-1, -1);
		check(drawn.contains(goblinType.field1455) && drawn.contains("3/5"),
			"the box says its name and 3/5: " + drawn);
		check(!drawn.contains("Tester"), "...and not whom it is fighting, while that is only you");
		drawn = draw(20, 14);
		check(drawn.contains("Tester"), "hovering over the box names whom it is fighting: " + drawn);
		setText(entry, "hitpointsDisplayStyle", OpponentInfoPlugin.STYLE_BOTH);
		drawn = draw(-1, -1);
		check(drawn.contains("3/5 (60.0%)"), "the style setting reaches the box: " + drawn);
		setText(entry, "hitpointsDisplayStyle", OpponentInfoPlugin.STYLE_HITPOINTS);
		setBoolean(entry, "showOpponentsOpponent", false);
		drawn = draw(20, 14);
		check(!drawn.contains("Tester"), "with the setting off, hovering names nobody");
		setBoolean(entry, "showOpponentsOpponent", true);

		// A boss over 255: the hit mask's 128/255 is turned back into its own hitpoints.
		int boss = -1;
		int most = 0;
		for (int i = 0; i < NpcHitpoints.TABLE.length; i += 2) {
			if (NpcHitpoints.TABLE[i + 1] > 255) {
				boss = NpcHitpoints.TABLE[i];
				most = NpcHitpoints.TABLE[i + 1];
				break;
			}
		}
		goblinType.field1431 = boss;
		goblin.field1143 = 128;
		goblin.field1144 = 255;
		manager.onGameTick();
		int[] expect = OpponentTracker.hitpoints(128, 255, most);
		drawn = draw(-1, -1);
		check(expect != null && drawn.contains(expect[0] + "/" + most),
			"a boss with " + most + " hitpoints at 128/255 on the wire is drawn as " + (expect == null ? "-" : expect[0])
				+ "/" + most + ", from the table: " + drawn);
		goblinType.field1431 = GOBLIN;
		goblin.field1143 = 3;
		goblin.field1144 = 5;
		manager.onGameTick();
		client.ingame = false;
		drawn = draw(-1, -1);
		check(drawn.isEmpty(), "nothing is drawn over the login screen");
		client.ingame = true;
		plugin.clock = new OpponentInfoPlugin.Clock() {
			long now() {
				return System.currentTimeMillis() + 60000;
			}
		};
		Client.localPlayer.field1156 = -1;
		goblin.field1156 = -1;
		goblin.field1142 = 0;
		manager.onGameTick();
		check(draw(-1, -1).isEmpty(), "a minute after the fight the box is gone");
		manager.setEnabled(entry, false);
	}

	static NpcType goblinType() {
		NpcType type = new NpcType();
		type.field1455 = "Goblin";
		type.field1442 = 2;
		type.field1431 = GOBLIN;
		return type;
	}

	static List<String> draw(int mouseX, int mouseY) {
		client.mouseX = mouseX < 0 ? -1 : mouseX + jagex2.client.Layout.fixed().vpX;
		client.mouseY = mouseY < 0 ? -1 : mouseY + jagex2.client.Layout.fixed().vpY;
		font.rows.clear();
		int[] pixels = new int[512 * 334];
		jagex2.graphics.Pix2D.bind(512, 334, pixels);
		manager.renderOverlays(512, 334, Overlay.LAYER_SCREEN);
		return new ArrayList<String>(font.rows);
	}

	// ---------------------------------------------------------------- 8

	static void boostTests() {
		PluginManager.Entry boosts = entry("boosts");
		check(boosts != null, "Boosts is still a built-in plugin");
		if (boosts == null) {
			return;
		}
		manager.setEnabled(boosts, true);
		check(BoostsPlugin.DISPLAY_PANEL.equals(text(boosts, "display")), "Boosts still starts as the panel");
		for (int i = 0; i < client.skillLevel.length; i++) {
			client.skillLevel[i] = 50;
			client.skillBaseLevel[i] = 50;
		}
		client.skillLevel[0] = 67;   // attack, boosted
		client.skillLevel[1] = 45;   // defence, drained
		client.skillLevel[3] = 30;   // hitpoints, hurt
		client.skillLevel[5] = 20;   // prayer, drained
		client.skillLevel[6] = 55;   // magic, boosted
		manager.onGameTick();
		check(boxes().isEmpty(), "as the panel, Boosts puts nothing on the info box row");
		List<String> drawn = draw(-1, -1);
		check(drawn.contains("Attack 67/50"), "...and draws its panel: " + drawn);

		setText(boosts, "display", BoostsPlugin.DISPLAY_INFO_BOXES);
		manager.onGameTick();
		List<InfoBox> row = boxes();
		check(names(row).equals("Attack Defence Magic"),
			"as info boxes: one per boosted or drained stat, in skill order - " + names(row));
		check(names(row).indexOf("Hitpoints") < 0 && names(row).indexOf("Prayer") < 0,
			"Hitpoints and Prayer are never boxes, hurt or drained");
		InfoBox attack = find(row, "Attack");
		InfoBox defence = find(row, "Defence");
		check(attack != null && "67".equals(attack.getText()), "the box says the level, 67, as RuneLite's does");
		check(attack != null && attack.getTextColour() == PluginConfig.parseColour(BoostsPlugin.DEFAULT_BOOSTED)
			&& defence != null && defence.getTextColour() == PluginConfig.parseColour(BoostsPlugin.DEFAULT_DRAINED),
			"a boost in the boosted colour, a drain in the drained one");
		check(attack != null && attack.getTooltip().startsWith("Attack 67/50"),
			"hovering says Attack 67/50: " + (attack == null ? "-" : attack.getTooltip()));
		drawn = draw(-1, -1);
		check(!drawn.contains("Attack 67/50") && !drawn.contains("Boosts"), "and the panel is gone: " + drawn);

		setBoolean(boosts, "relative", true);
		manager.onGameTick();
		check("+17".equals(find(boxes(), "Attack").getText()) && "-5".equals(find(boxes(), "Defence").getText()),
			"Show the difference reaches the boxes: +17 and -5");
		setBoolean(boosts, "relative", false);

		// Strength boosted after the others: it goes in its place, not on the end.
		client.skillLevel[2] = 60;
		manager.onGameTick();
		check(names(boxes()).equals("Attack Defence Strength Magic"),
			"a stat boosted later takes its place in skill order - " + names(boxes()));
		client.skillLevel[0] = 50;
		manager.onGameTick();
		check(names(boxes()).equals("Defence Strength Magic"), "one wearing off takes its box with it - " + names(boxes()));

		setText(boosts, "skills", "magic");
		manager.onGameTick();
		check(names(boxes()).equals("Magic"), "the skills filter reaches the boxes - " + names(boxes()));
		setText(boosts, "skills", "");

		setText(boosts, "display", BoostsPlugin.DISPLAY_BOTH);
		manager.onGameTick();
		drawn = draw(-1, -1);
		check(boxes().size() == 3 && drawn.contains("Magic 55/50"), "both: the boxes and the panel");

		client.ingame = false;
		manager.onGameTick();
		check(boxes().isEmpty(), "logged out, the boxes come off the row");
		client.ingame = true;
		manager.onGameTick();
		check(boxes().size() == 3, "and back on at the next tick in game");
		manager.setEnabled(boosts, false);
		check(boxes().isEmpty(), "switching Boosts off takes its boxes away");
		manager.setEnabled(boosts, true);
		manager.onGameTick();
		check(boxes().size() == 3, "and switching it back on puts them back, once each");
		setText(boosts, "display", BoostsPlugin.DISPLAY_PANEL);
		manager.onGameTick();
		check(boxes().isEmpty(), "back to the panel, the row is clear");
		manager.setEnabled(boosts, false);
	}

	static String names(List<InfoBox> row) {
		StringBuilder out = new StringBuilder();
		for (InfoBox box : row) {
			out.append(out.length() > 0 ? " " : "").append(box.getName());
		}
		return out.toString();
	}

	static InfoBox find(List<InfoBox> row, String name) {
		for (InfoBox box : row) {
			if (box.getName().equals(name)) {
				return box;
			}
		}
		return null;
	}

	@SuppressWarnings("unchecked")
	static List<InfoBox> boxes() {
		try {
			Method m = PluginManager.class.getDeclaredMethod("visibleInfoBoxes");
			m.setAccessible(true);
			return (List<InfoBox>) m.invoke(manager);
		} catch (Exception e) {
			check(false, "the info box row can be read (" + e + ")");
			return new ArrayList<InfoBox>();
		}
	}

	// ---------------------------------------------------------------- 9

	static void sourceTests() {
		String root = System.getProperty("dp.root", ".");
		String manager = read(new File(root, "src/main/java/jagex2/client/plugin/PluginManager.java"));
		check(manager != null && manager.indexOf("\"jagex2.client.plugin.builtin.OpponentInfoPlugin\"") >= 0,
			"the plugin is in the built-in list");
		String plugin = read(new File(root, "src/main/java/jagex2/client/plugin/builtin/OpponentInfoPlugin.java"));
		check(plugin != null && plugin.indexOf("enabledByDefault = true") < 0, "the plugin does not ask to be on");
		check(plugin != null && plugin.indexOf("apiLevel = 20") >= 0, "and declares the level its PluginContext calls came in at");
		String clientSource = read(new File(root, "src/main/java/jagex2/client/Client.java"));
		check(clientSource != null && clientSource.indexOf("arg2.field1142 = loopCycle + 300;") >= 0,
			"the client still keeps a health bar up for 300 cycles, the six seconds isInCombat promises");
		String readme = read(new File(root, "plugins/README.md"));
		check(readme != null && readme.indexOf("| Opponent information | no |") >= 0,
			"the README lists it, off by default");
		check(readme != null && readme.indexOf("getEntitiesFacingYou") >= 0, "...and documents the new PluginContext reads");

		File content = new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
		if (!content.isDirectory()) {
			skip("no content repo at " + content + ", so the table cannot be checked against it");
		} else {
			String[] said = run(root, System.getProperty("dp.python", "python3"), "tools/opponent/make_hitpoints.py",
				"--check", "--content", content.getAbsolutePath());
			check("0".equals(said[0]), "NpcHitpoints is up to date with the content (" + said[1] + ")");
		}
		String engine = read(new File(System.getProperty("dp.engine", "../Engine-TS"), "src/engine/World.ts"));
		if (engine == null) {
			skip("no Engine-TS beside this one, so the health bar's scaling cannot be checked");
		} else {
			check(engine.indexOf("const barMax = hpMax > 255 ? 255 : hpMax;") >= 0
				&& engine.indexOf("Math.ceil((hp * 255) / hpMax)") >= 0,
				"the engine still scales a bar over 255 as ceil(hp * 255 / max) into 255, which the plugin undoes");
		}
		String npcType = read(new File(System.getProperty("dp.engine", "../Engine-TS"), "src/cache/config/NpcType.ts"));
		if (npcType != null) {
			check(npcType.indexOf("stats = [1, 1, 1, 1, 1, 1];") >= 0,
				"an npc config with no hitpoints still has the engine's 1, which the table leaves out");
		}
	}

	static String[] run(String dir, String... command) {
		try {
			ProcessBuilder pb = new ProcessBuilder(command);
			pb.directory(new File(dir));
			pb.redirectErrorStream(true);
			Process p = pb.start();
			java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
			byte[] buf = new byte[4096];
			int n;
			java.io.InputStream in = p.getInputStream();
			while ((n = in.read(buf)) > 0) {
				out.write(buf, 0, n);
			}
			return new String[] { String.valueOf(p.waitFor()), new String(out.toByteArray(), "UTF-8").trim() };
		} catch (Throwable error) {
			return new String[] { "-1", error.toString() };
		}
	}

	// ---------------------------------------------------------------- plumbing

	static PluginManager.Entry entry(String key) {
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals(key)) {
				return e;
			}
		}
		return null;
	}

	static Plugin plugin(PluginManager.Entry entry) {
		try {
			Field f = PluginManager.Entry.class.getDeclaredField("plugin");
			f.setAccessible(true);
			return (Plugin) f.get(entry);
		} catch (Exception e) {
			return null;
		}
	}

	static PluginContext context() {
		try {
			Field f = Plugin.class.getDeclaredField("ctx");
			f.setAccessible(true);
			java.lang.reflect.Constructor<PluginContext> make = PluginContext.class.getDeclaredConstructor(Client.class);
			make.setAccessible(true);
			return make.newInstance(client);
		} catch (Exception e) {
			check(false, "a PluginContext can be built (" + e + ")");
			return null;
		}
	}

	static void setBoolean(Object target, String field, boolean value) {
		try {
			Field f = target.getClass().getField(field);
			f.setBoolean(target, value);
		} catch (Exception e) {
			check(false, "set " + field + " (" + e + ")");
		}
	}

	static PluginConfig.Item setting(PluginManager.Entry entry, String key) {
		for (PluginConfig.Item item : entry.getConfig().getItems()) {
			if (item.key.equals(key)) {
				return item;
			}
		}
		return null;
	}

	static String text(PluginManager.Entry entry, String key) {
		PluginConfig.Item item = setting(entry, key);
		return item == null ? "" : item.stringValue();
	}

	static void setText(PluginManager.Entry entry, String key, String value) {
		PluginConfig.Item item = setting(entry, key);
		check(item != null && entry.getConfig().set(item, value), "setting " + entry.key + "." + key + " to " + value);
	}

	static void setBoolean(PluginManager.Entry entry, String key, boolean value) {
		setText(entry, key, String.valueOf(value));
	}

	static String read(File file) {
		try {
			return new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8").replace("\r\n", "\n");
		} catch (Exception missing) {
			return null;
		}
	}

	/** Records every string drawn, which is the measurement for a box of words. */
	static final class RecordingFont extends PixFont {

		final List<String> rows = new ArrayList<String>();

		RecordingFont() {
			this.height = 12;
			java.util.Arrays.fill(this.charAdvance, 4);
		}

		public int stringWid(String text) {
			return text == null ? 0 : text.length() * 4;
		}

		public int stringWidTag(String text) {
			return text == null ? 0 : text.length() * 4;
		}

		public void drawStringTag(int colour, int x, int y, boolean shadow, String text) {
			this.rows.add(text);
		}

		public void drawString(int x, int colour, int y, String text) {
			this.rows.add(text);
		}
	}
}
