package jagex2.client;

/**
 * Typing a bank PIN on the keyboard (QoL setting BANKPIN_KEYS, F9 panel).
 *
 * The keypad (bankpin_main, content's scripts/interface_bank/scripts/bank_pin.rs2) is ten buttons
 * whose digits the SERVER reshuffles after every press, and shows on ten text labels. A typed digit
 * is entered by finding the label that shows it and clicking that label's button (IF_BUTTON).
 *
 * The layout a press is judged against is the server's, and the client only learns the new one a
 * server tick (600 ms) after a press. So a digit typed before that arrives - a fast typist, or two
 * keys in one tick - was mapped through the OLD layout and entered the wrong digit, and the old
 * 200 ms debounce dropped keys outright. Both read as "wrong PIN" (owner, Dec 2026: "sometimes if
 * you do it too fast, it messes up and says wrong pin").
 *
 * So typed digits wait here, in order. One is sent; the next is held until the server has answered
 * that press, then mapped through the labels as they are at that moment. "Answered" is any change
 * to the labels, the four PIN boxes or the hint line since the press was sent: every accepted press
 * writes a "*" into the next box (or resets them all to "?" when a stage ends), and moves the hint
 * on, so this holds even when the reshuffle happens to deal the same layout again. A press the
 * server never answers is given up on after {@link #TIMEOUT_MS}, so a lost response cannot jam the
 * keys. At most the digits the PIN still needs are kept, so a held key's auto-repeat cannot pile
 * up, and everything is forgotten when the keypad closes or another interface replaces it.
 */
public final class BankPinKeys {

	/** bankpin_main. Ids read from content's pack/interface.pack. */
	public static final int INTERFACE_ID = 7424;
	/** a_text..j_text: the digit each button currently means. */
	static final int[] LABEL_IDS = {14883, 14884, 14885, 14886, 14887, 14888, 14889, 14890, 14891, 14892};
	/** a_button..j_button, in the same order as the labels. */
	static final int[] BUTTON_IDS = {14873, 14874, 14875, 14876, 14877, 14878, 14879, 14880, 14881, 14882};
	/** digit1..digit4: "?" until a digit is in, then "*". */
	static final int[] DIGIT_IDS = {14913, 14914, 14915, 14916};
	/** digithint: "Click the 1st digit of your PIN..." and so on. */
	static final int HINT_ID = 15313;

	/** How long a press may go unanswered before the next digit is sent anyway. */
	static final long TIMEOUT_MS = 2000L;

	/** Everything that changes when the server takes a press. */
	private static final int[] WATCHED = new int[LABEL_IDS.length + DIGIT_IDS.length + 1];

	static {
		System.arraycopy(LABEL_IDS, 0, WATCHED, 0, LABEL_IDS.length);
		System.arraycopy(DIGIT_IDS, 0, WATCHED, LABEL_IDS.length, DIGIT_IDS.length);
		WATCHED[WATCHED.length - 1] = HINT_ID;
	}

	/** The keypad as the client has it: the components' text, and the button packet. */
	interface Keypad {
		/** A component's current text, or null when there is none. */
		String text(int componentId);

		/** Clicks a button: IF_BUTTON. */
		void press(int buttonId);
	}

	private final int[] queue = new int[DIGIT_IDS.length];
	private int queued;
	private boolean waiting;
	private long sentAt;
	private final String[] seen = new String[WATCHED.length];

	/** A digit typed while the keypad is open and the setting is on. */
	void typed(int digit, long now, Keypad keypad) {
		if (digit < 0 || digit > 9) {
			return;
		}
		if (queued + (waiting ? 1 : 0) >= stillNeeded(keypad)) {
			// The PIN is already full with what is waiting: a held key repeating.
			return;
		}
		this.queue[this.queued++] = digit;
		this.pump(now, keypad);
	}

	/**
	 * Every client cycle. {@code open} is whether the keypad is the open interface and the setting
	 * is on; when it is not, whatever was typed is forgotten.
	 */
	void cycle(boolean open, long now, Keypad keypad) {
		if (!open) {
			this.clear();
			return;
		}
		this.pump(now, keypad);
	}

	/** Forgets every typed digit, and any press still waiting for its answer. */
	void clear() {
		this.queued = 0;
		this.waiting = false;
	}

	/** Digits typed and not yet answered: waiting here, plus the one sent. For tests. */
	int pending() {
		return this.queued + (this.waiting ? 1 : 0);
	}

	private void pump(long now, Keypad keypad) {
		if (this.waiting) {
			if (!this.answered(keypad) && now - this.sentAt < TIMEOUT_MS) {
				return;
			}
			this.waiting = false;
		}
		if (this.queued == 0) {
			return;
		}
		int button = buttonFor(this.queue[0], keypad);
		if (button == -1) {
			// No label shows it yet: try again next cycle.
			return;
		}
		this.queued--;
		System.arraycopy(this.queue, 1, this.queue, 0, this.queued);
		for (int i = 0; i < WATCHED.length; i++) {
			this.seen[i] = keypad.text(WATCHED[i]);
		}
		this.waiting = true;
		this.sentAt = now;
		keypad.press(button);
	}

	/** Whether anything the server writes on a press has changed since the last one was sent. */
	private boolean answered(Keypad keypad) {
		for (int i = 0; i < WATCHED.length; i++) {
			String now = keypad.text(WATCHED[i]);
			if (now == null ? this.seen[i] != null : !now.equals(this.seen[i])) {
				return true;
			}
		}
		return false;
	}

	/** The button whose label shows this digit right now, or -1. */
	static int buttonFor(int digit, Keypad keypad) {
		String text = String.valueOf(digit);
		for (int i = 0; i < LABEL_IDS.length; i++) {
			if (text.equals(keypad.text(LABEL_IDS[i]))) {
				return BUTTON_IDS[i];
			}
		}
		return -1;
	}

	/** Digits the PIN on screen still needs: the boxes not yet showing "*". */
	static int stillNeeded(Keypad keypad) {
		int needed = 0;
		for (int id : DIGIT_IDS) {
			if (!"*".equals(keypad.text(id))) {
				needed++;
			}
		}
		return needed;
	}
}
