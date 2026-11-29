/*
 * Headless test for the Timers plugin.
 *
 * WHAT THIS GUARDS. A timer is a promise about the next few minutes - "your antifire has 40
 * seconds left" - and every way of getting one wrong still draws a tidy box with a plausible
 * number in it. A superantipoison read as an antipoison says you are safe for 90 seconds when it
 * is 6 minutes, or the other way round; a re-drink that adds instead of restarting says 12
 * minutes of antifire; a pause that keeps counting through a logout throws away a potion's worth;
 * a freeze that restarts on every Barrage splash in the immune window says you are held when you
 * can walk. None of that can be seen working from the game, so the rules are a model with no
 * client in it (EffectTimers), fed the server's own words and graphics on a clock of the test's
 * choosing.
 *
 * The content checks at the end read ../DeathPlateau-Content, when it is there, and fail if a
 * message, a duration or an id this plugin relies on has moved.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.util.List;

import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.event.ChatMessage;

public class TimersTest {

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

	static final long T = EffectTimers.TICK;
	static final long MIN = EffectTimers.MINUTE;

	/** A moment safely inside a minute, so the minute-rounded timers have something to round. */
	static final long BASE = 1_800_000_000_000L + 20_000;

	static final int X = 3200;
	static final int Z = 3200;

	static EffectTimers fresh() {
		EffectTimers t = new EffectTimers();
		t.onLogin("Tester", BASE);
		return t;
	}

	static long left(EffectTimers t, EffectTimers.Kind kind, long now) {
		EffectTimers.Timer timer = t.get(kind, now);
		return timer == null ? -1 : timer.remaining(now);
	}

	static boolean has(EffectTimers t, EffectTimers.Kind kind, long now) {
		return t.get(kind, now) != null;
	}

	public static void main(String[] args) {
		System.out.println("1. what starts each one, and for how long");
		starts();
		System.out.println();
		System.out.println("2. holds");
		holds();
		System.out.println();
		System.out.println("3. a second start");
		refresh();
		System.out.println();
		System.out.println("4. running out, and the warning");
		expiry();
		System.out.println();
		System.out.println("5. logging out");
		logout();
		System.out.println();
		System.out.println("6. the boxes");
		plugin();
		System.out.println();
		System.out.println("7. the client hooks");
		hooks();
		System.out.println();
		System.out.println("8. against the content");
		content();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
	}

	static void starts() {
		EffectTimers t = fresh();
		t.onMessage("You drink some of your dragon potion.", BASE);
		check(left(t, EffectTimers.ANTIFIRE, BASE) == 600 * T, "an antifire sip is six minutes");

		t = fresh();
		t.onItemClicked(181, BASE - 1200);
		t.onMessage("You drink some of your antipoison potion.", BASE);
		check(has(t, EffectTimers.SUPERANTIPOISON, BASE), "the same words after clicking a Superantipoison(3) are a superantipoison");
		check(left(t, EffectTimers.SUPERANTIPOISON, BASE) == 600 * T, "...which is six minutes, 20 poison ticks of 30");

		t = fresh();
		t.onItemClicked(177, BASE - 1200);
		t.onMessage("You drink some of your antipoison potion.", BASE);
		check(has(t, EffectTimers.ANTIPOISON, BASE) && left(t, EffectTimers.ANTIPOISON, BASE) == 150 * T,
			"after an Antipoison(2) they are an antipoison, 90 seconds");

		t = fresh();
		t.onItemClicked(2448, BASE - 60000);
		t.onMessage("You drink some of your antipoison potion.", BASE);
		check(has(t, EffectTimers.ANTIPOISON, BASE), "a superantipoison clicked a minute ago is not the one just drunk");

		t = fresh();
		t.onMessage("You drink some of your antidote potion.", BASE);
		check(left(t, EffectTimers.ANTIDOTE_PP, BASE) == 1200 * T, "antidote++ is twelve minutes");
		t.onMessage("You drink some of your super antivenom potion.", BASE);
		check(left(t, EffectTimers.ANTIVENOM_PLUS, BASE) == 1500 * T, "anti-venom+ is fifteen, and takes the slot from the antidote");
		check(!has(t, EffectTimers.ANTIDOTE_PP, BASE), "...so there is one poison box, not two");
		t = fresh();
		t.onMessage("You drink some of your antivenom potion.", BASE);
		check(left(t, EffectTimers.ANTIVENOM, BASE) == 1200 * T, "anti-venom is twelve");

		t = fresh();
		t.onMessage("You feel charged with magic power.", BASE);
		check(left(t, EffectTimers.CHARGE, BASE) == 700 * T, "Charge is 350 steps of 2 ticks, seven minutes");
		t.onMessage("Your magical charge fades away.", BASE + 5000);
		check(!has(t, EffectTimers.CHARGE, BASE + 5000), "and goes when the server says it has faded");

		t = fresh();
		t.onGraphic(EffectTimers.GFX_VENGEANCE, BASE, false, X, Z, 0);
		check(left(t, EffectTimers.VENGEANCE, BASE) == 50 * T, "casting Vengeance is a 30-second cooldown");
		check(has(t, EffectTimers.VENGEANCE_ACTIVE, BASE), "...and Vengeance active");
		t.onPublicChat("Somebody", "Taste vengeance!", "Tester");
		check(has(t, EffectTimers.VENGEANCE_ACTIVE, BASE), "someone else's 'Taste vengeance!' is not yours");
		t.onPublicChat("@cr1@Tester", "Taste vengeance!", "Tester");
		check(!has(t, EffectTimers.VENGEANCE_ACTIVE, BASE), "your own ends it");
		check(has(t, EffectTimers.VENGEANCE, BASE), "...and leaves the cooldown running");
		t = fresh();
		t.onMessage("You have the power of vengeance!", BASE);
		check(has(t, EffectTimers.VENGEANCE_ACTIVE, BASE) && !has(t, EffectTimers.VENGEANCE, BASE),
			"Vengeance cast on you is active with no cooldown of yours");

		t = fresh();
		t.onMessage("You are charged to combine runes!", BASE);
		check(left(t, EffectTimers.MAGIC_IMBUE, BASE) == 21 * T, "Magic Imbue is 21 ticks");
		t.onMessage("Your Magic Imbue charge has ended.", BASE + 21 * T);
		check(!has(t, EffectTimers.MAGIC_IMBUE, BASE), "and ends on its line");

		t = fresh();
		t.onMessage("You swap to the Ancient Magicks for your next spell.", BASE);
		check(left(t, EffectTimers.SPELLBOOK_SWAP, BASE) == 200 * T, "Spellbook Swap is two minutes");
		t.onMessage("Your spellbook returns to the Lunar spellbook.", BASE + 3000);
		check(!has(t, EffectTimers.SPELLBOOK_SWAP, BASE + 3000), "and ends when the book comes back");

		t = fresh();
		t.onAnimation(EffectTimers.ANIM_DFS, BASE);
		check(left(t, EffectTimers.DFS, BASE) == 193 * T, "the shield's blast is 193 ticks of cooldown");
		t.onAnimation(1234, BASE);
		check(left(t, EffectTimers.DFS, BASE) == 193 * T, "any other animation leaves it");

		// THE MINUTE TIMERS. Cast at 20s into a minute, a 7-minute wait ends at the start of the
		// seventh minute after - 6:40 from now, not 7:00.
		t = fresh();
		t.onMessage("Your imbued heart invigorates you, boosting your Magic.", BASE);
		check(left(t, EffectTimers.IMBUED_HEART, BASE) == 7 * MIN - 20000,
			"the heart is ready at the turn of the seventh minute (6:40 from 20s in)");
		t = fresh();
		t.onMessage("The heart is still drained of its power. Judging by how it feels, it will be ready in around 3 minutes.", BASE);
		check(left(t, EffectTimers.IMBUED_HEART, BASE) == 3 * MIN - 20000, "'around 3 minutes' is the turn of the third minute");
		t.onMessage("The heart is still drained of its power. Judging by how it feels, it will be ready in around 1 minute.", BASE + 2 * MIN);
		check(left(t, EffectTimers.IMBUED_HEART, BASE + 2 * MIN) == MIN - 20000, "...and 'around 1 minute' the next");

		t = fresh();
		t.onTick(BASE, X, Z, 0);
		t.onGraphic(EffectTimers.GFX_HOME_TELEPORT, BASE, false, X, Z, 0);
		t.onTick(BASE + T, X, Z, 0);
		check(!has(t, EffectTimers.HOME_TELEPORT, BASE + T), "the home teleport's last stage alone starts nothing");
		t.onTick(BASE + 3 * T, 3222, 3218, 0);
		check(left(t, EffectTimers.HOME_TELEPORT, BASE + 3 * T) == 15 * MIN - 20000 - 3 * T,
			"arriving somewhere else does - fifteen minutes from the minute you went");
		t = fresh();
		t.onTick(BASE, X, Z, 0);
		t.onGraphic(EffectTimers.GFX_HOME_TELEPORT, BASE, false, X, Z, 0);
		for (int i = 1; i <= 12; i++) {
			t.onTick(BASE + i * T, X + (i > 11 ? 0 : 1), Z, 0);
		}
		t.onTick(BASE + 20 * T, 3222, 3218, 0);
		check(!has(t, EffectTimers.HOME_TELEPORT, BASE + 20 * T), "a teleport cancelled by a click, then a later jump, is no cooldown");
		t = fresh();
		t.onMessage("You need to wait another 4 minutes to cast this spell.", BASE);
		check(left(t, EffectTimers.HOME_TELEPORT, BASE) == 4 * MIN - 20000, "'another 4 minutes' sets it");
		t.onMessage("You need to wait another minute to cast this spell.", BASE + 3 * MIN);
		check(left(t, EffectTimers.HOME_TELEPORT, BASE + 3 * MIN) == MIN - 20000, "...and 'another minute' too");

		t = fresh();
		t.onLocClicked(18697, BASE - 4000);
		t.onMessage("You recharge your prayer points.", BASE);
		check(left(t, EffectTimers.GOD_WARS_ALTAR, BASE) == 10 * MIN - 20000, "praying at Bandos's altar is ten minutes to the turn");
		t = fresh();
		t.onLocClicked(409, BASE - 4000);
		t.onMessage("You recharge your prayer points.", BASE);
		check(!has(t, EffectTimers.GOD_WARS_ALTAR, BASE), "an ordinary altar says the same and starts nothing");
		t = fresh();
		t.onMessage("You boost your prayer points.", BASE);
		check(!has(t, EffectTimers.GOD_WARS_ALTAR, BASE), "nor does praying with no altar clicked");
		t.onMessage("The altar is dormant. It will be ready again in around 6 minutes.", BASE);
		check(left(t, EffectTimers.GOD_WARS_ALTAR, BASE) == 6 * MIN - 20000, "the dormant line sets it");

		t = fresh();
		t.onMessage("You fail to pick the hero's pocket.", BASE);
		t.onMessage("You've been stunned!", BASE + 2 * T);
		check(left(t, EffectTimers.PICKPOCKET_STUN, BASE + 2 * T) == 10 * T, "a hero's stun is 10 ticks");
		t = fresh();
		t.onMessage("You fail to pick the man's pocket.", BASE);
		t.onMessage("You've been stunned!", BASE + 2 * T);
		check(left(t, EffectTimers.PICKPOCKET_STUN, BASE + 2 * T) == 8 * T, "a man's is 8");
		t = fresh();
		t.onMessage("You fail to pick the workman's pocket.", BASE);
		t.onMessage("You've been stunned!", BASE + 2 * T);
		check(!has(t, EffectTimers.PICKPOCKET_STUN, BASE + 2 * T), "a pocket the table does not have is not timed");
		t = fresh();
		t.onMessage("You've been stunned!", BASE);
		check(!has(t, EffectTimers.PICKPOCKET_STUN, BASE), "nor is a stun with no failed pickpocket before it");

		t = fresh();
		t.onCannon(2, 1500, BASE);
		check(left(t, EffectTimers.CANNON, BASE) == 1500 * T, "a working cannon shows what the varp says");
		t.onCannon(2, 1500, BASE + 3 * T);
		check(left(t, EffectTimers.CANNON, BASE + 3 * T) == 1497 * T, "...and counts down between readings");
		t.onCannon(3, 1000, BASE + 5 * T);
		EffectTimers.Timer cannon = t.get(EffectTimers.CANNON, BASE + 5 * T);
		check(cannon != null && cannon.remaining(BASE + 5 * T) == 1000 * T && cannon.detail.startsWith("Broken"),
			"a broken one shows the decay");
		t.onCannon(0, 0, BASE + 6 * T);
		check(!has(t, EffectTimers.CANNON, BASE + 6 * T), "and none at all once it is gone");
	}

	static void holds() {
		EffectTimers t = fresh();
		int[][] cases = {
			{ EffectTimers.GFX_BIND, 8 }, { EffectTimers.GFX_SNARE, 16 }, { EffectTimers.GFX_ENTANGLE, 24 },
			{ EffectTimers.GFX_ICE_RUSH, 8 }, { EffectTimers.GFX_ICE_BURST, 16 },
			{ EffectTimers.GFX_ICE_BLITZ, 24 }, { EffectTimers.GFX_ICE_BARRAGE, 32 }, { EffectTimers.GFX_JADE, 8 }
		};
		String[] names = { "Bind", "Snare", "Entangle", "Ice rush", "Ice burst", "Ice blitz", "Ice barrage", "Jade bolt" };
		for (int i = 0; i < cases.length; i++) {
			t = fresh();
			t.onGraphic(cases[i][0], BASE, false, X, Z, 0);
			EffectTimers.Timer hold = t.timers(BASE).isEmpty() ? null : t.timers(BASE).get(0);
			check(hold != null && hold.kind.name.equals(names[i]) && hold.remaining(BASE) == cases[i][1] * T,
				names[i] + " holds for " + cases[i][1] + " ticks");
		}
		t = fresh();
		t.onGraphic(EffectTimers.GFX_ICE_BARRAGE, BASE, true, X, Z, 0);
		check(left(t, EffectTimers.ICE_BARRAGE, BASE) == 16 * T, "Protect from Magic halves a Barrage");
		t = fresh();
		t.onGraphic(EffectTimers.GFX_JADE, BASE, true, X, Z, 0);
		check(left(t, EffectTimers.JADE_BOLT, BASE) == 8 * T, "...but not a jade bolt");

		t = fresh();
		t.onGraphic(EffectTimers.GFX_ICE_BARRAGE, BASE, false, X, Z, 0);
		t.onGraphic(EffectTimers.GFX_ICE_RUSH, BASE + 10 * T, false, X, Z, 0);
		check(has(t, EffectTimers.ICE_BARRAGE, BASE + 10 * T) && left(t, EffectTimers.ICE_BARRAGE, BASE + 10 * T) == 22 * T,
			"a second spell on a held player holds nothing new");
		t.onGraphic(EffectTimers.GFX_ICE_BARRAGE, BASE + 34 * T, false, X, Z, 0);
		check(!has(t, EffectTimers.ICE_BARRAGE, BASE + 34 * T), "nor does one in the five immune ticks after");
		t.onGraphic(EffectTimers.GFX_ICE_BARRAGE, BASE + 37 * T, false, X, Z, 0);
		check(left(t, EffectTimers.ICE_BARRAGE, BASE + 37 * T) == 32 * T, "one after them does");

		t = fresh();
		t.onGraphic(EffectTimers.GFX_ENTANGLE, BASE, false, X, Z, 0);
		t.onTick(BASE + T, X, Z, 0);
		check(has(t, EffectTimers.ENTANGLE, BASE + T), "standing still, still held");
		t.onTick(BASE + 2 * T, X + 1, Z, 0);
		check(!has(t, EffectTimers.ENTANGLE, BASE + 2 * T), "a step means the hold is over");

		t = fresh();
		t.onGraphic(EffectTimers.GFX_SNARE, BASE, false, X, Z, 0);
		t.onMessage("You drink some of your antidote potion.", BASE);
		t.onMessage("You drink some of your dragon potion.", BASE);
		t.onMessage("Oh dear you are dead!", BASE + T);
		check(!has(t, EffectTimers.SNARE, BASE + T), "dying ends a hold");
		check(!has(t, EffectTimers.ANTIDOTE_PP, BASE + T), "...and the poison immunity, as death.rs2 clears %poison");
		check(has(t, EffectTimers.ANTIFIRE, BASE + T), "...but not an antifire, which death leaves alone");
		t.onGraphic(EffectTimers.GFX_SNARE, BASE + 2 * T, false, X, Z, 0);
		check(has(t, EffectTimers.SNARE, BASE + 2 * T), "and a fresh hold can land at once after a death");
	}

	static void refresh() {
		EffectTimers t = fresh();
		t.onMessage("You drink some of your dragon potion.", BASE);
		t.onMessage("You drink some of your dragon potion.", BASE + 4 * MIN);
		check(left(t, EffectTimers.ANTIFIRE, BASE + 4 * MIN) == 600 * T, "a second antifire starts the six minutes again, not adds");

		t = fresh();
		t.onItemClicked(2448, BASE);
		t.onMessage("You drink some of your antipoison potion.", BASE);
		t.onItemClicked(2446, BASE + MIN);
		t.onMessage("You drink some of your antipoison potion.", BASE + MIN);
		check(has(t, EffectTimers.SUPERANTIPOISON, BASE + MIN) && left(t, EffectTimers.SUPERANTIPOISON, BASE + MIN) == 5 * MIN,
			"an antipoison under a superantipoison changes nothing");
		t.onItemClicked(2448, BASE + 2 * MIN);
		t.onMessage("You drink some of your antipoison potion.", BASE + 2 * MIN);
		check(left(t, EffectTimers.SUPERANTIPOISON, BASE + 2 * MIN) == 6 * MIN, "a second superantipoison does refresh it");

		t = fresh();
		t.onItemClicked(2446, BASE);
		t.onMessage("You drink some of your antipoison potion.", BASE);
		t.onItemClicked(2448, BASE + 30000);
		t.onMessage("You drink some of your antipoison potion.", BASE + 30000);
		check(has(t, EffectTimers.SUPERANTIPOISON, BASE + 30000), "a superantipoison over an antipoison replaces it");

		t = fresh();
		t.onMessage("You feel charged with magic power.", BASE);
		t.onMessage("You feel charged with magic power.", BASE + 2 * MIN);
		check(left(t, EffectTimers.CHARGE, BASE + 2 * MIN) == 700 * T, "recasting Charge starts it again");
	}

	static void expiry() {
		EffectTimers t = fresh();
		t.onMessage("You drink some of your dragon potion.", BASE);
		EffectTimers.Timer timer = t.get(EffectTimers.ANTIFIRE, BASE);
		check(!EffectTimers.warning(timer, BASE), "a fresh antifire is not warning");
		check(!EffectTimers.warning(timer, BASE + 4 * MIN + 59000), "...nor with a minute and a second left");
		check(EffectTimers.warning(timer, BASE + 5 * MIN), "it is with a minute left");
		check(has(t, EffectTimers.ANTIFIRE, BASE + 600 * T - 1), "still there a moment before the end");
		check(!has(t, EffectTimers.ANTIFIRE, BASE + 600 * T), "gone at the end");

		t = fresh();
		t.onGraphic(EffectTimers.GFX_ICE_BARRAGE, BASE, false, X, Z, 0);
		timer = t.get(EffectTimers.ICE_BARRAGE, BASE);
		check(!EffectTimers.warning(timer, BASE + 25 * T), "a Barrage with seven ticks left is not warning");
		check(EffectTimers.warning(timer, BASE + 26 * T), "with the last fifth left, it is");
		check(!EffectTimers.warning(new EffectTimers.Timer(EffectTimers.VENGEANCE_ACTIVE, BASE, Long.MAX_VALUE), BASE),
			"a box with no end never warns");

		check(EffectTimers.text(6 * MIN).equals("6:00"), "six minutes reads 6:00");
		check(EffectTimers.text(4800).equals("0:05"), "4.8 seconds reads 0:05, rounded up");
		check(EffectTimers.text(65000).equals("1:05"), "65 seconds reads 1:05");
		check(EffectTimers.text(Long.MAX_VALUE).equals(""), "no end reads nothing");
		check(EffectTimers.minuteEnd(BASE, 15) - BASE == 15 * MIN - 20000, "the minute arithmetic is from the minute's start");
	}

	static void logout() {
		EffectTimers t = fresh();
		t.onMessage("You drink some of your dragon potion.", BASE);
		t.onMessage("You feel charged with magic power.", BASE);
		t.onGraphic(EffectTimers.GFX_VENGEANCE, BASE, false, X, Z, 0);
		t.onMessage("Your imbued heart invigorates you, boosting your Magic.", BASE);
		t.onMessage("You drink some of your antidote potion.", BASE);
		t.onLogout(BASE + 4 * MIN);
		check(t.timers(BASE + 4 * MIN).isEmpty(), "nothing shows at the login screen");
		t.onLogin("Tester", BASE + 14 * MIN);
		long now = BASE + 14 * MIN;
		check(left(t, EffectTimers.ANTIFIRE, now) == 2 * MIN, "an antifire with 2:00 left still has 2:00 ten minutes later");
		check(left(t, EffectTimers.ANTIDOTE_PP, now) == 8 * MIN, "the poison immunity paused too");
		check(!has(t, EffectTimers.CHARGE, now), "Charge did not come back");
		check(!has(t, EffectTimers.VENGEANCE, now) && !has(t, EffectTimers.VENGEANCE_ACTIVE, now), "nor Vengeance");
		check(!has(t, EffectTimers.IMBUED_HEART, now), "the heart's seven minutes ran out while away, as they do");

		t = fresh();
		t.onMessage("You need to wait another 10 minutes to cast this spell.", BASE);
		t.onLogout(BASE + MIN);
		t.onLogin("Tester", BASE + 5 * MIN);
		check(left(t, EffectTimers.HOME_TELEPORT, BASE + 5 * MIN) == 5 * MIN - 20000, "the home teleport counted on while away");

		t = fresh();
		t.onMessage("You drink some of your dragon potion.", BASE);
		t.onLogout(BASE + MIN);
		t.onLogin("Someone else", BASE + 2 * MIN);
		check(!has(t, EffectTimers.ANTIFIRE, BASE + 2 * MIN), "another account does not get your antifire");
		t.onMessage("You feel charged with magic power.", BASE + 2 * MIN);
		t.onLogout(BASE + 3 * MIN);
		t.onLogin("TESTER", BASE + 4 * MIN);
		check(left(t, EffectTimers.ANTIFIRE, BASE + 4 * MIN) == 5 * MIN, "you get it back, whatever the case of the name");
		check(!has(t, EffectTimers.CHARGE, BASE + 4 * MIN), "...and not their Charge");

		t = fresh();
		t.onMessage("You drink some of your dragon potion.", BASE);
		t.onMessage("You need to wait another 10 minutes to cast this spell.", BASE);
		t.onMessage("You feel charged with magic power.", BASE);
		String saved = t.save(BASE + MIN);
		EffectTimers back = new EffectTimers();
		back.load(saved, BASE + 2 * MIN);
		back.onLogin("tester", BASE + 3 * MIN);
		check(left(back, EffectTimers.ANTIFIRE, BASE + 3 * MIN) == 5 * MIN, "a saved antifire comes back with what it had left");
		check(left(back, EffectTimers.HOME_TELEPORT, BASE + 3 * MIN) == 7 * MIN - 20000, "a saved home teleport keeps its end");
		check(!has(back, EffectTimers.CHARGE, BASE + 3 * MIN), "Charge is not saved");
		back.load("junk|nope|x|y|z\nhalf|antifire\n", BASE);
		check(true, "a file with rubbish in it reads without throwing");
	}

	static void plugin() {
		TimersPlugin plugin = new TimersPlugin();
		final long[] now = { BASE };
		plugin.clock = new TimersPlugin.Clock() {

			long now() {
				return now[0];
			}
		};
		plugin.startUp();
		plugin.model().onLogin("Tester", BASE);
		plugin.onChatMessage(new ChatMessage("", "You drink some of your dragon potion.", 0));
		InfoBox box = plugin.boxes().get("antifire");
		check(box != null && box.getText().equals("6:00"), "a sip puts an Antifire box up reading 6:00");
		check(box != null && box.getObjIcon() == EffectTimers.OBJ_ANTIFIRE, "...with the antifire potion as its picture");
		check(box != null && box.getTextColour() == 0xFFFFFF, "...in white");
		now[0] = BASE + 5 * MIN + 30000;
		plugin.sync();
		check(box != null && box.getText().equals("0:30") && box.getTextColour() == 0xFF3030,
			"with 30 seconds left it reads 0:30, in red");
		now[0] = BASE + 6 * MIN;
		plugin.sync();
		check(plugin.boxes().isEmpty(), "at six minutes the box is gone");

		plugin.onChatMessage(new ChatMessage("", "You drink some of your dragon potion.", 2));
		check(plugin.boxes().isEmpty(), "a player SAYING the words starts nothing");

		plugin.showCharge = false;
		plugin.onChatMessage(new ChatMessage("", "You feel charged with magic power.", 0));
		check(plugin.boxes().isEmpty(), "with Charge switched off, no Charge box");
		plugin.showCharge = true;
		plugin.sync();
		check(plugin.boxes().containsKey("charge"), "switched back on, the running Charge appears");
		check(plugin.shown(EffectTimers.GROUP_FREEZE) && plugin.shown(EffectTimers.GROUP_CANNON),
			"every group has a switch that answers");
		plugin.showFreezes = false;
		check(!plugin.shown(EffectTimers.GROUP_FREEZE), "...and the freeze switch is the freeze switch");
		plugin.showFreezes = true;

		plugin.onChatMessage(new ChatMessage("", "You have the power of vengeance!", 0));
		InfoBox veng = plugin.boxes().get("vengeanceactive");
		check(veng != null && veng.getText().length() == 0, "Vengeance active is a box with no countdown");

		boolean everyGroup = true;
		for (EffectTimers.Kind kind : EffectTimers.ALL) {
			if (!plugin.shown(kind.group)) {
				everyGroup = false;
			}
		}
		check(everyGroup, "every kind of timer is shown by default");
		plugin.shutDown();
		check(plugin.boxes().isEmpty() && plugin.model() == null, "turning it off leaves nothing");
	}

	static void hooks() {
		String client = read("src/main/java/jagex2/client/Client.java");
		if (client == null) {
			skip("Client.java not found from dp.root");
			return;
		}
		int spot = client.indexOf("this.plugins.onLocalGraphic(arg2.field1161");
		check(spot >= 0 && client.lastIndexOf("arg2 == localPlayer", spot) > spot - 200,
			"the player update tells the plugins about a graphic on YOU");
		int anim = client.indexOf("this.plugins.onLocalAnimation(var7)");
		check(anim >= 0 && client.lastIndexOf("arg2 == localPlayer", anim) > anim - 200,
			"...and an animation, only yours");
		String manager = read("src/main/java/jagex2/client/plugin/PluginManager.java");
		check(manager != null && manager.indexOf("\"jagex2.client.plugin.builtin.TimersPlugin\"") >= 0,
			"the plugin is in the built-in list");
	}

	static void content() {
		File content = new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
		if (!content.isDirectory()) {
			skip("no content repo at " + content + ", so the words and ids cannot be checked");
			return;
		}
		String[][] said = {
			{ "scripts/player/configs/consumption/consume_messages.dbrow", EffectTimers.DRINK_ANTIFIRE },
			{ "scripts/player/configs/consumption/consume_messages.dbrow", EffectTimers.DRINK_ANTIPOISON },
			{ "scripts/player/configs/consumption/consume_messages.dbrow", EffectTimers.DRINK_ANTIDOTE_PP },
			{ "scripts/player/configs/consumption/consume_messages.dbrow", EffectTimers.DRINK_ANTIVENOM },
			{ "scripts/player/configs/consumption/consume_messages.dbrow", EffectTimers.DRINK_ANTIVENOM_PLUS },
			{ "scripts/skill_magic/scripts/spells/charge.rs2", EffectTimers.CHARGE_START },
			{ "scripts/skill_magic/scripts/spells/charge.rs2", EffectTimers.CHARGE_END },
			{ "scripts/skill_magic/scripts/lunar/vengeance.rs2", EffectTimers.VENGEANCE_GIVEN },
			{ "scripts/skill_magic/scripts/lunar/vengeance.rs2", EffectTimers.VENGEANCE_SAY },
			{ "scripts/skill_slayer/scripts/superiors.rs2", EffectTimers.HEART_START },
			{ "scripts/skill_slayer/scripts/superiors.rs2", EffectTimers.HEART_WAIT },
			{ "scripts/skill_magic/scripts/spells/home_teleport.rs2", EffectTimers.HOME_WAIT_ONE },
			{ "scripts/skill_magic/scripts/spells/home_teleport.rs2", EffectTimers.HOME_WAIT },
			{ "scripts/skill_magic/scripts/lunar/lunar_imbue.rs2", EffectTimers.IMBUE_START },
			{ "scripts/skill_magic/scripts/lunar/lunar_imbue.rs2", EffectTimers.IMBUE_END },
			{ "scripts/skill_magic/scripts/lunar/lunar_contact.rs2", EffectTimers.SWAP_START },
			{ "scripts/skill_magic/scripts/lunar/lunar_contact.rs2", EffectTimers.SWAP_END },
			{ "scripts/bosses/godwars/scripts/gwd_altars.rs2", EffectTimers.ALTAR_WAIT },
			{ "scripts/skill_prayer/scripts/altar.rs2", EffectTimers.ALTAR_PRAYED[0] },
			{ "scripts/skill_thieving/scripts/thieving.rs2", EffectTimers.PICK_FAIL },
			{ "scripts/skill_thieving/scripts/thieving.rs2", EffectTimers.STUNNED },
			{ "scripts/player/scripts/death.rs2", EffectTimers.DIED },
		};
		int missing = 0;
		for (int i = 0; i < said.length; i++) {
			String text = read(new File(content, said[i][0]));
			if (text == null || text.indexOf(said[i][1]) < 0) {
				System.out.println("         not in " + said[i][0] + ": " + said[i][1]);
				missing++;
			}
		}
		check(missing == 0, "every line the timers listen for is in the content, where it is cited");

		check(constant(content, "scripts/skill_magic/configs/lunar.constant", "vengeance_cooldown_ticks") * T == EffectTimers.VENGEANCE.duration,
			"the Vengeance cooldown is lunar.constant's");
		check(constant(content, "scripts/skill_magic/configs/lunar.constant", "spellbook_swap_ticks") * T == EffectTimers.SPELLBOOK_SWAP.duration,
			"Spellbook Swap's is lunar.constant's");
		check(constant(content, "scripts/skill_magic/configs/lunar_skilling.constant", "magic_imbue_ticks") * T == EffectTimers.MAGIC_IMBUE.duration,
			"Magic Imbue's is lunar_skilling.constant's");
		check(constant(content, "scripts/dragonfire_shield/configs/dragonfire_shield.constant", "dfs_special_cooldown") * T == EffectTimers.DFS.duration,
			"the shield's is dragonfire_shield.constant's");
		check(constant(content, "scripts/skill_magic/configs/home_teleport.constant", "home_teleport_wait") * MIN == EffectTimers.HOME_TELEPORT.duration,
			"the home teleport's is home_teleport.constant's");
		check(constant(content, "scripts/bosses/godwars/configs/gwd.constant", "gwd_altar_minutes") * MIN == EffectTimers.GOD_WARS_ALTAR.duration,
			"the altars' is gwd.constant's");
		check(constant(content, "scripts/antivenom/configs/antivenom.constant", "antidote_pp_poison_immunity") * 30 * T == EffectTimers.ANTIDOTE_PP.duration
			&& constant(content, "scripts/antivenom/configs/antivenom.constant", "antivenom_poison_immunity") * 30 * T == EffectTimers.ANTIVENOM.duration
			&& constant(content, "scripts/antivenom/configs/antivenom.constant", "antivenom_plus_poison_immunity") * 30 * T == EffectTimers.ANTIVENOM_PLUS.duration,
			"the three anti-venom immunities are antivenom.constant's");
		String antifire = read(new File(content, "scripts/player/scripts/consumption/effects/scripts/anti_fire.rs2"));
		check(antifire != null && antifire.indexOf("%dragonresist = calc(map_clock + 600);") >= 0, "antifire is still map_clock + 600");
		String charge = read(new File(content, "scripts/skill_magic/scripts/spells/charge.rs2"));
		check(charge != null && charge.indexOf("%magearena_charge = 350;") >= 0 && charge.indexOf("settimer(charge, 2);") >= 0,
			"Charge is still 350 steps of 2 ticks");
		String poison = read(new File(content, "scripts/skill_combat/scripts/poison.rs2"));
		check(poison != null && poison.indexOf("settimer(poison, 30);") >= 0, "the poison timer is still every 30 ticks");

		int[][] graphics = {
			{ EffectTimers.GFX_BIND, 0 }, { EffectTimers.GFX_SNARE, 0 }, { EffectTimers.GFX_ENTANGLE, 0 },
			{ EffectTimers.GFX_ICE_RUSH, 0 }, { EffectTimers.GFX_ICE_BURST, 0 }, { EffectTimers.GFX_ICE_BLITZ, 0 },
			{ EffectTimers.GFX_ICE_BARRAGE, 0 }, { EffectTimers.GFX_JADE, 0 }, { EffectTimers.GFX_HOME_TELEPORT, 0 },
			{ EffectTimers.GFX_VENGEANCE, 0 }
		};
		String[] spotNames = { "bind_impact", "snare_impact", "entangle_impact", "ice_rush_impact", "ice_blitz_impact",
			"ice_burst_impact", "ice_barrage_impact", "bolt_jade_effect", "hometele_5", "vengeance" };
		String spot = read(new File(content, "pack/spotanim.pack"));
		int wrong = 0;
		for (int i = 0; i < graphics.length; i++) {
			if (spot == null || spot.indexOf("\n" + graphics[i][0] + "=" + spotNames[i] + "\n") < 0) {
				System.out.println("         spotanim " + graphics[i][0] + " is not " + spotNames[i]);
				wrong++;
			}
		}
		check(wrong == 0, "every graphic id is the spotanim it is named for in pack/spotanim.pack");
		String seq = read(new File(content, "pack/seq.pack"));
		check(seq != null && seq.indexOf("\n" + EffectTimers.ANIM_DFS + "=seq_474_6696\n") >= 0, "the shield's animation is seq_474_6696");
		String obj = read(new File(content, "pack/obj.pack"));
		check(obj != null && obj.indexOf("\n181=3dose2antipoison\n") >= 0 && obj.indexOf("\n2448=4dose2antipoison\n") >= 0
			&& obj.indexOf("\n2446=4doseantipoison\n") >= 0 && obj.indexOf("\n177=2doseantipoison\n") >= 0,
			"the antipoison and superantipoison ids are obj.pack's");
		String loc = read(new File(content, "pack/loc.pack"));
		check(loc != null && loc.indexOf("\n18697=gwd_altar_bandos\n") >= 0 && loc.indexOf("\n18807=gwd_altar_saradomin\n") >= 0,
			"the God Wars altars are loc.pack's");
		String com = read(new File(content, "pack/interface.pack"));
		check(com != null && com.indexOf("\n" + EffectTimers.COM_VENGEANCE + "=lunar_magic:vengeance\n") >= 0
			&& com.indexOf("\n" + EffectTimers.COM_CHARGE + "=magic:charge\n") >= 0
			&& com.indexOf("\n" + EffectTimers.COM_ICE_BARRAGE + "=ancient_magic:ice_barrage\n") >= 0,
			"the spell icons are the spells' own components");
	}

	static int constant(File content, String path, String name) {
		String text = read(new File(content, path));
		if (text == null) {
			return -1;
		}
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\^" + name + "\\s*=\\s*(\\d+)").matcher(text);
		return m.find() ? Integer.parseInt(m.group(1)) : -1;
	}

	static String read(String repoPath) {
		return read(new File(System.getProperty("dp.root", "."), repoPath));
	}

	static String read(File file) {
		try {
			return new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8").replace("\r\n", "\n");
		} catch (Exception missing) {
			return null;
		}
	}
}
