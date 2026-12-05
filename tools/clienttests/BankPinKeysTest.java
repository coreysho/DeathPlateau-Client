/*
 * Typing a bank PIN on the keyboard (jagex2.client.BankPinKeys, QoL setting BANKPIN_KEYS).
 *
 * WHAT THIS GUARDS. The owner: "sometimes if you do it too fast, it messes up and says wrong pin".
 * The keypad's server reshuffles the buttons after every press and the client only sees the new
 * layout a tick later, so a key typed in between was mapped through the old layout, and a 200 ms
 * debounce dropped keys outright. Here a simulated server - bank_pin.rs2's own flow and shuffle,
 * answering one server tick (600 ms) after each press, with network delay both ways - takes the
 * keys, and a PIN typed as fast as a keyboard can must go in exactly as typed.
 *
 *   python3 tools/clienttests/run_bankpinkeystest.py
 */
package jagex2.client;

import java.awt.event.KeyEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import jagex2.config.Component;

public class BankPinKeysTest {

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
		System.out.println("1. the simulated server, and the race it reproduces");
		control();
		System.out.println();
		System.out.println("2. a PIN typed as fast as a keyboard can");
		fast();
		System.out.println();
		System.out.println("3. held keys, lost answers, the keypad closing, the setting off");
		edges();
		System.out.println();
		System.out.println("4. in a client");
		inAClient();
		System.out.println();
		System.out.println("5. against the content and the client");
		againstContent();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
	}

	// ------------------------------------------------------------------ the simulation

	static final int VERIFY_ACCESS = 1;
	static final int ENTER_NEW = 2;
	static final int CONFIRM_NEW = 3;
	static final String[] HINTS = {
		"Click the 1st digit of your PIN...", "Click the 2nd digit of your PIN...",
		"Click the 3rd digit of your PIN...", "Click the 4th digit of your PIN...", "" };

	/**
	 * bank_pin.rs2's keypad flow on a server ticking every 600 ms, a client cycling every 20 ms,
	 * and a random delay of up to 150 ms each way between them.
	 */
	static final class Sim {
		static final int CYCLE = 20;
		static final int TICK = 600;

		final Random rng;
		/** The shuffle deals the same layout every time, after the first. */
		final boolean repeat;
		/** Presses the server never sees, from the first. */
		int lose;
		/** The old client: map and send the moment a key is typed. */
		boolean naive;

		// the server
		int shift = -1;
		int step = -1;
		final int[] map = new int[10];
		int flow;
		int entry;
		int count;
		int pendingFirst;
		int pin = -1;
		boolean serverOpen;
		boolean verified;
		long verifiedAt = -1;
		boolean wrong;
		boolean pinSet;
		boolean mismatch;
		/** Every digit the server took, in order, and in each stage. */
		final List<Integer> took = new ArrayList<Integer>();
		final List<Integer> tookConfirm = new ArrayList<Integer>();
		/** What the server sent this tick, delivered together after a delay. */
		final List<Object[]> outbox = new ArrayList<Object[]>();

		// the network
		final List<long[]> toServer = new ArrayList<long[]>(); // {arrives, button}
		final List<Object[]> toClient = new ArrayList<Object[]>(); // {arrives, List<Object[]>}

		// the client
		final Map<Integer, String> texts = new HashMap<Integer, String>();
		boolean clientOpen;
		final BankPinKeys keys = new BankPinKeys();
		final List<long[]> typing = new ArrayList<long[]>(); // {at, digit}
		final List<Long> sent = new ArrayList<Long>();
		long now;

		final BankPinKeys.Keypad keypad = new BankPinKeys.Keypad() {
			public String text(int id) {
				return texts.get(id);
			}

			public void press(int button) {
				sent.add(now);
				toServer.add(new long[] { now + rng.nextInt(150), button });
			}
		};

		Sim(long seed, boolean repeat) {
			this.rng = new Random(seed);
			this.repeat = repeat;
		}

		// -- bank_pin.rs2

		void settext(int id, String text) {
			outbox.add(new Object[] { id, text });
		}

		/** ~bankpin_shuffle: a random shift, and a step coprime with 10. */
		void shuffle() {
			if (!repeat || shift == -1) {
				shift = rng.nextInt(10);
				int stepidx = rng.nextInt(4);
				step = stepidx == 1 ? 3 : stepidx == 2 ? 7 : stepidx == 3 ? 9 : 1;
			}
			for (int i = 0; i < 10; i++) {
				map[i] = (shift + step * i) % 10;
				settext(BankPinKeys.LABEL_IDS[i], String.valueOf(map[i]));
			}
		}

		void resetDisplay() {
			for (int id : BankPinKeys.DIGIT_IDS) {
				settext(id, "?");
			}
			settext(BankPinKeys.HINT_ID, HINTS[count]);
		}

		/** ~bankpin_start_entry. */
		void startEntry(int flow) {
			this.flow = flow;
			entry = 0;
			count = 0;
			shuffle();
			serverOpen = true;
			outbox.add(new Object[] { "open" });
			resetDisplay();
		}

		void close() {
			serverOpen = false;
			outbox.add(new Object[] { "close" });
		}

		/** ~bankpin_digit_pressed. */
		void digitPressed(int digit) {
			if (count >= 4) {
				return;
			}
			entry = entry * 10 + digit;
			count++;
			(flow == CONFIRM_NEW ? tookConfirm : took).add(digit);
			settext(BankPinKeys.DIGIT_IDS[count - 1], "*");
			shuffle();
			settext(BankPinKeys.HINT_ID, HINTS[count]);
			if (count == 4) {
				finalizeEntry();
			}
		}

		/** ~bankpin_finalize_entry, for the bank's own gate and for setting a new PIN. */
		void finalizeEntry() {
			if (flow == VERIFY_ACCESS) {
				if (entry == pin) {
					verified = true;
					verifiedAt = now;
				} else {
					wrong = true;
				}
				close();
			} else if (flow == ENTER_NEW) {
				flow = CONFIRM_NEW;
				pendingFirst = entry;
				entry = 0;
				count = 0;
				shuffle();
				resetDisplay();
			} else if (flow == CONFIRM_NEW) {
				if (entry == pendingFirst) {
					pinSet = true;
					pin = entry;
				} else {
					mismatch = true;
				}
				close();
			}
		}

		/** [if_button,bankpin_main:a_button..j_button]. */
		void button(int id) {
			if (!serverOpen) {
				return;
			}
			for (int i = 0; i < 10; i++) {
				if (BankPinKeys.BUTTON_IDS[i] == id) {
					digitPressed(map[i]);
				}
			}
		}

		// -- time

		/** A server action, sent to the client with this tick's packets. */
		void serverTick() {
			List<long[]> arrived = new ArrayList<long[]>();
			for (long[] p : new ArrayList<long[]>(toServer)) {
				if (p[0] <= now) {
					arrived.add(p);
					toServer.remove(p);
				}
			}
			for (long[] p : arrived) {
				if (lose > 0) {
					lose--;
					continue;
				}
				button((int) p[1]);
			}
			flush();
		}

		void flush() {
			if (!outbox.isEmpty()) {
				toClient.add(new Object[] { now + rng.nextInt(150), new ArrayList<Object[]>(outbox) });
				outbox.clear();
			}
		}

		@SuppressWarnings("unchecked")
		void clientCycle() {
			for (Object[] d : new ArrayList<Object[]>(toClient)) {
				if ((Long) d[0] <= now) {
					toClient.remove(d);
					for (Object[] p : (List<Object[]>) d[1]) {
						if (p[0].equals("open")) {
							clientOpen = true;
						} else if (p[0].equals("close")) {
							clientOpen = false;
							texts.clear(); // the client unloads a closed interface's state
						} else {
							texts.put((Integer) p[0], (String) p[1]);
						}
					}
				}
			}
			// Client.updateGame: the queue's cycle first, then the keys typed this cycle
			keys.cycle(clientOpen, now, keypad);
			for (long[] k : new ArrayList<long[]>(typing)) {
				if (k[0] <= now) {
					typing.remove(k);
					if (!clientOpen) {
						continue;
					}
					if (naive) {
						int button = BankPinKeys.buttonFor((int) k[1], keypad);
						if (button != -1) {
							keypad.press(button);
						}
					} else {
						keys.typed((int) k[1], now, keypad);
					}
				}
			}
		}

		/** Runs to {@code until}; the server's ticks fall on {@code offset} + a multiple of 600. */
		int offset;

		void runUntil(long until) {
			while (now < until) {
				now += CYCLE;
				if ((now - offset) % TICK == 0) {
					serverTick();
				}
				clientCycle();
			}
		}

		void type(long at, int... digits) {
			for (int d : digits) {
				typing.add(new long[] { at, d });
			}
		}

		/** The bank's PIN gate opens the keypad on a tick; the client has it by {@code now}. */
		void openVerify(int pin) {
			this.pin = pin;
			startEntry(VERIFY_ACCESS);
			flush();
		}

		/** Opens the keypad and waits until the client shows it. */
		void openAndShow(int flow, int pin) {
			if (flow == VERIFY_ACCESS) {
				openVerify(pin);
			} else {
				startEntry(flow);
				flush();
			}
			runUntil(now + 200);
		}
	}

	static int[] digits(Random r) {
		int[] d = new int[4];
		for (int i = 0; i < 4; i++) {
			d[i] = r.nextInt(10);
		}
		return d;
	}

	static int value(int[] d) {
		return d[0] * 1000 + d[1] * 100 + d[2] * 10 + d[3];
	}

	static List<Integer> list(int[] d) {
		List<Integer> l = new ArrayList<Integer>();
		for (int x : d) {
			l.add(x);
		}
		return l;
	}

	static String str(int[] d) {
		return "" + d[0] + d[1] + d[2] + d[3];
	}

	// ------------------------------------------------------------------ 1

	static void control() {
		// Without a control this suite could pass on a simulation that never races at all.
		int wrong = 0;
		int runs = 200;
		for (int seed = 0; seed < runs; seed++) {
			Sim s = new Sim(seed, false);
			s.naive = true;
			s.offset = 20 * (seed % 30);
			int[] pin = digits(new Random(seed * 31 + 7));
			s.openAndShow(VERIFY_ACCESS, value(pin));
			s.type(s.now + 20, pin);
			s.runUntil(s.now + 6000);
			if (!s.verified) {
				wrong++;
			}
		}
		check(wrong > runs / 2, "the old way (send each key at once, through the layout on screen) says wrong PIN in "
			+ wrong + " of " + runs + " PINs typed within one tick: the simulation reproduces the bug");

		// A sim player clicking one button a tick, the way a mouse does, always gets in.
		int ok = 0;
		for (int seed = 0; seed < runs; seed++) {
			Sim s = new Sim(seed, false);
			s.naive = true;
			int[] pin = digits(new Random(seed * 31 + 7));
			s.openAndShow(VERIFY_ACCESS, value(pin));
			for (int i = 0; i < 4; i++) {
				s.type(s.now + 20 + i * 1200, pin[i]);
			}
			s.runUntil(s.now + 6000);
			if (s.verified) {
				ok++;
			}
		}
		check(ok == runs, "...and the same keys typed a second apart get in every time (" + ok + " of " + runs + "): the server is right");
	}

	// ------------------------------------------------------------------ 2

	static void fast() {
		int runs = 500;
		int bad = 0;
		String firstBad = "";
		for (int seed = 0; seed < runs; seed++) {
			Sim s = new Sim(1000 + seed, false);
			s.offset = 20 * (seed % 30);
			int[] pin = digits(new Random(seed));
			s.openAndShow(VERIFY_ACCESS, value(pin));
			s.type(s.now + 20, pin);
			s.runUntil(s.now + 8000);
			if (!s.verified || !s.took.equals(list(pin)) || s.sent.size() != 4) {
				bad++;
				if (firstBad.isEmpty()) {
					firstBad = " - e.g. seed " + seed + ": typed " + str(pin) + ", server took " + s.took + ", " + s.sent.size() + " presses";
				}
			}
		}
		check(bad == 0, "all four digits in the same instant: the bank opens, every digit taken in order, four presses ("
			+ (runs - bad) + " of " + runs + " shuffles)" + firstBad);

		bad = 0;
		firstBad = "";
		for (int seed = 0; seed < runs; seed++) {
			Sim s = new Sim(5000 + seed, false);
			s.offset = 20 * (seed % 30);
			Random r = new Random(seed + 99);
			int[] pin = digits(r);
			s.openAndShow(VERIFY_ACCESS, value(pin));
			long t = s.now;
			for (int i = 0; i < 4; i++) {
				t += 20 + r.nextInt(130); // four keys within 600 ms
				s.type(t, pin[i]);
			}
			s.runUntil(s.now + 8000);
			if (!s.verified || !s.took.equals(list(pin))) {
				bad++;
				if (firstBad.isEmpty()) {
					firstBad = " - e.g. seed " + seed + ": typed " + str(pin) + ", server took " + s.took;
				}
			}
		}
		check(bad == 0, "four digits typed 20-150 ms apart, landing anywhere in a tick: the bank opens every time ("
			+ (runs - bad) + " of " + runs + ")" + firstBad);

		// The shuffle can deal the layout it just dealt. Then the labels do not change at all, and
		// only the "*" boxes and the hint say the press was taken - waiting for the labels alone
		// would sit out the two-second timeout on every digit.
		bad = 0;
		long slowest = 0;
		for (int seed = 0; seed < 100; seed++) {
			Sim s = new Sim(9000 + seed, true);
			s.offset = 20 * (seed % 30);
			int[] pin = digits(new Random(seed + 7));
			s.openAndShow(VERIFY_ACCESS, value(pin));
			long start = s.now + 20;
			s.type(start, pin);
			s.runUntil(s.now + 12000);
			if (!s.verified || !s.took.equals(list(pin))) {
				bad++;
			} else {
				slowest = Math.max(slowest, s.verifiedAt - start);
			}
		}
		check(bad == 0, "the shuffle dealing the same layout again every press: still the right PIN (" + (100 - bad) + " of 100)");
		// One digit a tick at worst: 150 ms there, a tick, 150 ms back and a cycle - four of them
		// well under the 6 s three timeouts would take.
		check(bad == 0 && slowest <= 4 * (Sim.TICK + 300 + Sim.CYCLE), "...and as quickly, one digit a tick, not one per timeout (slowest " + slowest + " ms)");

		// Setting a PIN: typed, then typed again to confirm, each as fast as possible.
		bad = 0;
		firstBad = "";
		for (int seed = 0; seed < 200; seed++) {
			Sim s = new Sim(20000 + seed, false);
			s.offset = 20 * (seed % 30);
			int[] pin = digits(new Random(seed + 3));
			s.openAndShow(ENTER_NEW, -1);
			s.type(s.now + 20, pin);
			s.runUntil(s.now + 4000); // the boxes go back to "?" and the keypad asks again
			s.type(s.now + 20, pin);
			s.runUntil(s.now + 4000);
			if (!s.pinSet || s.pin != value(pin) || !s.tookConfirm.equals(list(pin))) {
				bad++;
				if (firstBad.isEmpty()) {
					firstBad = " - e.g. seed " + seed + ": typed " + str(pin) + " twice, took " + s.took + " then " + s.tookConfirm;
				}
			}
		}
		check(bad == 0, "setting a new PIN, typed fast and then typed fast again to confirm: set every time ("
			+ (200 - bad) + " of 200)" + firstBad);
	}

	// ------------------------------------------------------------------ 3

	static void edges() {
		// A held key's auto-repeat: thirty 7s, 30 ms apart. The PIN is 7777 and nothing spills.
		Sim s = new Sim(42, false);
		s.openAndShow(ENTER_NEW, -1);
		for (int i = 0; i < 30; i++) {
			s.type(s.now + 20 + i * 30, 7);
		}
		s.runUntil(s.now + 6000);
		check(s.took.equals(list(new int[] { 7, 7, 7, 7 })) && s.tookConfirm.isEmpty() && s.keys.pending() == 0,
			"a 7 held down (30 repeats) enters 7777 and nothing more: took " + s.took + ", confirm stage took " + s.tookConfirm);

		// Only what the PIN still needs is kept: two in, then five typed fast keeps two.
		s = new Sim(43, false);
		s.openAndShow(ENTER_NEW, -1);
		s.type(s.now + 20, 1);
		s.type(s.now + 1300, 2);
		s.runUntil(s.now + 2600);
		check(s.took.size() == 2, "two digits in, one at a time: " + s.took);
		s.type(s.now + 20, 3, 4, 5, 6, 8);
		s.runUntil(s.now + 6000);
		check(s.took.equals(list(new int[] { 1, 2, 3, 4 })) && s.tookConfirm.isEmpty(),
			"then five typed at once: the two the PIN needs go in, the rest are not carried into the confirm stage ("
			+ s.took + ", then " + s.tookConfirm + ")");

		// A press the server never answers: the next digit goes after the timeout, not never.
		s = new Sim(44, false);
		s.lose = 1;
		s.openAndShow(VERIFY_ACCESS, 1234);
		long start = s.now + 20;
		s.type(start, 9, 2, 3, 4);
		s.runUntil(start + BankPinKeys.TIMEOUT_MS - 100);
		check(s.sent.size() == 1, "a press lost on the way: nothing more is sent while it might still be answered ("
			+ s.sent.size() + " sent in " + (BankPinKeys.TIMEOUT_MS - 100) + " ms)");
		s.runUntil(start + 8000);
		check(s.sent.size() == 4 && s.sent.get(1) - s.sent.get(0) >= BankPinKeys.TIMEOUT_MS
			&& s.sent.get(1) - s.sent.get(0) <= BankPinKeys.TIMEOUT_MS + Sim.CYCLE,
			"...then after " + BankPinKeys.TIMEOUT_MS + " ms the rest go, one at a time ("
			+ (s.sent.size() > 1 ? s.sent.get(1) - s.sent.get(0) : -1) + " ms to the second press, " + s.sent.size() + " in all)");
		check(s.took.equals(list(new int[] { 2, 3, 4 })), "...each still the digit typed: " + s.took);

		// The keypad closing (Cancel) forgets what was typed: nothing reaches the next one.
		s = new Sim(45, false);
		s.openAndShow(VERIFY_ACCESS, 1234);
		s.type(s.now + 20, 1, 2, 3, 4);
		s.runUntil(s.now + 40);
		check(s.keys.pending() == 4, "four typed at once: one sent, three waiting (" + s.keys.pending() + ")");
		s.close();
		s.flush();
		s.runUntil(s.now + 400);
		check(!s.clientOpen && s.keys.pending() == 0, "the keypad closes: everything waiting is forgotten (" + s.keys.pending() + " left)");
		int before = s.sent.size();
		s.startEntry(VERIFY_ACCESS);
		s.flush();
		s.runUntil(s.now + 3000);
		check(s.sent.size() == before && s.count == 0, "...and the next keypad gets none of it (" + (s.sent.size() - before) + " presses)");

		// Another interface replacing the keypad, or the setting turned off: the client reports
		// either as not open, and the queue goes.
		BankPinKeys keys = new BankPinKeys();
		final Map<Integer, String> texts = new HashMap<Integer, String>();
		final List<Integer> pressed = new ArrayList<Integer>();
		BankPinKeys.Keypad keypad = new BankPinKeys.Keypad() {
			public String text(int id) {
				return texts.get(id);
			}

			public void press(int button) {
				pressed.add(button);
			}
		};
		layout(texts, 0, 1);
		keys.typed(5, 0, keypad);
		keys.typed(6, 0, keypad);
		check(pressed.size() == 1 && keys.pending() == 2, "two typed: the first sent, the second held (" + pressed.size() + " sent)");
		keys.cycle(false, 20, keypad);
		texts.put(BankPinKeys.DIGIT_IDS[0], "*");
		keys.cycle(true, 40, keypad);
		check(keys.pending() == 0 && pressed.size() == 1, "not open any more (closed, replaced, or the setting off): the held digit is forgotten, not sent");

		// A label that does not show the digit yet: held, not dropped.
		keys = new BankPinKeys();
		pressed.clear();
		texts.clear();
		keys.typed(3, 0, keypad);
		check(pressed.isEmpty() && keys.pending() == 1, "typed before the labels are there: held");
		layout(texts, 0, 1);
		keys.cycle(true, 20, keypad);
		check(pressed.size() == 1 && pressed.get(0) == BankPinKeys.BUTTON_IDS[3], "...and sent to the right button once they arrive");
	}

	/** The labels for a shift and step, and an empty PIN. */
	static void layout(Map<Integer, String> texts, int shift, int step) {
		for (int i = 0; i < 10; i++) {
			texts.put(BankPinKeys.LABEL_IDS[i], String.valueOf((shift + step * i) % 10));
		}
		for (int id : BankPinKeys.DIGIT_IDS) {
			texts.put(id, "?");
		}
		texts.put(BankPinKeys.HINT_ID, HINTS[0]);
	}

	// ------------------------------------------------------------------ 4

	static java.awt.Component source;

	static void tap(Client c, int code, char ch) {
		c.keyPressed(new KeyEvent(source, KeyEvent.KEY_PRESSED, 0L, 0, code, ch));
		c.keyReleased(new KeyEvent(source, KeyEvent.KEY_RELEASED, 0L, 0, code, ch));
	}

	static Component com(int id, String text) {
		Component c = new Component();
		c.text = text;
		Component.types[id] = c;
		return c;
	}

	/** IF_BUTTON packets in the buffer since {@code from}, as button ids; -1 for anything else. */
	static List<Integer> buttons(jagex2.io.Packet out, int from, jagex2.io.Isaac twin) {
		List<Integer> ids = new ArrayList<Integer>();
		for (int p = from; p + 3 <= out.pos; p += 3) {
			int op = (out.data[p] - twin.nextInt()) & 0xff;
			ids.add(op == 79 ? ((out.data[p + 1] & 0xff) << 8) | (out.data[p + 2] & 0xff) : -1);
		}
		return ids;
	}

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		source = new java.awt.Canvas();
		Client client = new Client();
		client.ingame = true;
		Component.types = new Component[20000];
		Component.data = new byte[20000][];
		for (int i = 0; i < 10; i++) {
			com(BankPinKeys.LABEL_IDS[i], String.valueOf((3 + 7 * i) % 10));
			com(BankPinKeys.BUTTON_IDS[i], "");
		}
		for (int id : BankPinKeys.DIGIT_IDS) {
			com(id, "?");
		}
		com(BankPinKeys.HINT_ID, HINTS[0]);
		jagex2.io.Packet out = new jagex2.io.Packet(new byte[5000]);
		out.field1284 = new jagex2.io.Isaac(new int[4]);
		jagex2.io.Isaac twin = new jagex2.io.Isaac(new int[4]);
		client.out = out;
		client.viewportInterfaceId = BankPinKeys.INTERFACE_ID;

		if (QolSettings.on(QolSettings.BANKPIN_KEYS)) {
			QolSettings.toggle(QolSettings.BANKPIN_KEYS);
		}
		tap(client, KeyEvent.VK_5, '5');
		client.handleInputKey();
		client.cycleBankPinKeys();
		check(out.pos == 0 && client.bankPinKeys.pending() == 0, "the setting off: a typed 5 sends nothing (" + out.pos + " bytes)");
		client.chatTyped = "";

		QolSettings.toggle(QolSettings.BANKPIN_KEYS);
		check(QolSettings.on(QolSettings.BANKPIN_KEYS), "the setting on");
		tap(client, KeyEvent.VK_5, '5');
		tap(client, KeyEvent.VK_2, '2');
		client.handleInputKey();
		List<Integer> sent = buttons(out, 0, twin);
		// shift 3 step 7: 3 0 7 4 1 8 5 2 9 6, so 5 is g (index 6) and 2 is h (index 7)
		check(sent.size() == 1 && sent.get(0) == BankPinKeys.BUTTON_IDS[6],
			"5 then 2 typed in one cycle: one IF_BUTTON, for the button labelled 5 (" + sent + ")");
		check(client.bankPinKeys.pending() == 2, "...and the 2 held back (" + client.bankPinKeys.pending() + " pending)");
		int mark = out.pos;
		client.cycleBankPinKeys();
		check(out.pos == mark, "a game cycle before the server answers: still held");

		// The server's answer: a "*" in the first box, a new layout (shift 0 step 9), the hint on.
		Component.types[BankPinKeys.DIGIT_IDS[0]].text = "*";
		for (int i = 0; i < 10; i++) {
			Component.types[BankPinKeys.LABEL_IDS[i]].text = String.valueOf((9 * i) % 10);
		}
		Component.types[BankPinKeys.HINT_ID].text = HINTS[1];
		client.cycleBankPinKeys();
		sent = buttons(out, mark, twin);
		// shift 0 step 9: 0 9 8 7 6 5 4 3 2 1, so 2 is i (index 8)
		check(sent.size() == 1 && sent.get(0) == BankPinKeys.BUTTON_IDS[8],
			"the answer arrives: the 2 goes, to the button labelled 2 in the NEW layout (" + sent + ")");

		tap(client, KeyEvent.VK_1, '1');
		client.handleInputKey();
		check(client.bankPinKeys.pending() == 2, "another typed while the 2 is out: held (" + client.bankPinKeys.pending() + ")");
		client.viewportInterfaceId = 5292; // the bank, opened over it
		client.cycleBankPinKeys();
		check(client.bankPinKeys.pending() == 0, "another interface replaces the keypad: forgotten");
		client.viewportInterfaceId = BankPinKeys.INTERFACE_ID;
		tap(client, KeyEvent.VK_1, '1');
		client.handleInputKey();
		check(client.bankPinKeys.pending() == 1, "(back on the keypad, a 1 is taken again)");
		QolSettings.toggle(QolSettings.BANKPIN_KEYS);
		client.cycleBankPinKeys();
		check(client.bankPinKeys.pending() == 0, "the setting turned off with a digit out: forgotten");
	}

	// ------------------------------------------------------------------ 5

	static void againstContent() throws Exception {
		File root = new File(System.getProperty("dp.root", "."));
		String client = new String(Files.readAllBytes(new File(root, "src/main/java/jagex2/client/Client.java").toPath()),
			StandardCharsets.UTF_8).replace("\r\n", "\n");
		int cycle = client.indexOf("\t\t\tthis.cycleBankPinKeys();\n\t\t\tthis.handleInputKey();");
		check(cycle != -1 && client.lastIndexOf("public void updateGame()", cycle) > client.lastIndexOf("public void handleInputKey()", cycle),
			"Client.updateGame cycles the keypad queue every game cycle, just before the keys");

		String dir = System.getProperty("dp.content", "");
		File pack = new File(dir, "pack/interface.pack");
		File script = new File(dir, "scripts/interface_bank/scripts/bank_pin.rs2");
		if (!pack.isFile() || !script.isFile()) {
			skip("no content checkout at " + dir);
			return;
		}
		Map<String, Integer> ids = new HashMap<String, Integer>();
		for (String line : new String(Files.readAllBytes(pack.toPath()), StandardCharsets.UTF_8).split("\r?\n")) {
			int eq = line.indexOf('=');
			if (eq > 0) {
				ids.put(line.substring(eq + 1).trim(), Integer.parseInt(line.substring(0, eq).trim()));
			}
		}
		String letters = "abcdefghij";
		String wrong = "";
		if (!Integer.valueOf(BankPinKeys.INTERFACE_ID).equals(ids.get("bankpin_main"))) {
			wrong += " bankpin_main";
		}
		for (int i = 0; i < 10; i++) {
			if (!Integer.valueOf(BankPinKeys.LABEL_IDS[i]).equals(ids.get("bankpin_main:" + letters.charAt(i) + "_text"))) {
				wrong += " " + letters.charAt(i) + "_text";
			}
			if (!Integer.valueOf(BankPinKeys.BUTTON_IDS[i]).equals(ids.get("bankpin_main:" + letters.charAt(i) + "_button"))) {
				wrong += " " + letters.charAt(i) + "_button";
			}
		}
		for (int i = 0; i < 4; i++) {
			if (!Integer.valueOf(BankPinKeys.DIGIT_IDS[i]).equals(ids.get("bankpin_main:digit" + (i + 1)))) {
				wrong += " digit" + (i + 1);
			}
		}
		if (!Integer.valueOf(BankPinKeys.HINT_ID).equals(ids.get("bankpin_main:digithint"))) {
			wrong += " digithint";
		}
		check(wrong.isEmpty(), "every id BankPinKeys uses is the content's (interface.pack)" + (wrong.isEmpty() ? "" : ":" + wrong + " differ"));

		String rs = new String(Files.readAllBytes(script.toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n");
		String[] shuffle = { "def_int $shift = random(10);", "def_int $stepidx = random(4);", "case 1 : $step = 3;",
			"case 2 : $step = 7;", "case 3 : $step = 9;", "%bankpin_map_a = modulo(add($shift, multiply($step, 0)), 10);",
			"%bankpin_map_j = modulo(add($shift, multiply($step, 9)), 10);",
			"if_settext(bankpin_main:a_text, \"<tostring(%bankpin_map_a)>\");" };
		String missing = "";
		for (String s : shuffle) {
			if (!rs.contains(s)) {
				missing += "\n        " + s;
			}
		}
		check(missing.isEmpty(), "the simulated shuffle is bank_pin.rs2's: a random shift and a step of 1, 3, 7 or 9" + missing);
		int pressed = rs.indexOf("[proc,bankpin_digit_pressed]");
		int end = pressed == -1 ? -1 : rs.indexOf("\n[", pressed + 1);
		String body = pressed == -1 ? "" : rs.substring(pressed, end == -1 ? rs.length() : end);
		check(body.contains("if_settext(bankpin_main:digit1, \"*\");") && body.contains("if_settext(bankpin_main:digit4, \"*\");")
			&& body.contains("~bankpin_shuffle;") && body.contains("~bankpin_update_hint;"),
			"and every accepted press writes a \"*\", reshuffles and moves the hint on - what the client waits for");
		check(rs.contains("if_settext(bankpin_main:digit1, \"?\");"), "and a new stage puts the boxes back to \"?\"");
	}
}
