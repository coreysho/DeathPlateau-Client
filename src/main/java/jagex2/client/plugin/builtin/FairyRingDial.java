package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

/**
 * The fairy ring dial as a plugin sees it: what the dial says, where that goes, which codes a
 * search finds, and which arrows to press to turn the dial to a code.
 *
 * NO CLIENT UNDER IT. The plugin reads the three letters off the window and hands them in; a
 * dial is three arrows' worth of component ids handed back. FairyRingsTest drives it with
 * letters typed by hand.
 *
 * HOW THE DIAL TURNS, from DeathPlateau-Content's area_lostcity:
 *   - each dial holds four letters in a fixed order, A D C B / I L K J / P S R Q
 *     (configs/fairy_rings.enum), which FairyRingCodes.DIALS carries;
 *   - a right arrow is one on in that order and a left arrow one back, wrapping at the ends
 *     (scripts/fairy_rings.rs2:173-188, [label,fairy_ring_turn] and the six [if_button]s);
 *   - each press sets the varp and writes the letter back with if_settext (fairy_rings.rs2:168-171),
 *     and the varp itself is not transmit=yes (configs/fairy_rings.varp), so THE LETTERS ON THE
 *     WINDOW ARE THE ONLY PLACE THE CLIENT LEARNS THE CODE.
 *
 * So dialling a code is at most two presses a dial, six in all - the same arrows a player would
 * click, in the same order. The lever is never pressed from here: going is the player's call.
 */
final class FairyRingDial {

	/**
	 * Ticks a dial may take to show on the letters before it is given up on. The presses go out
	 * together and the server answers each within the tick (USER_EVENT takes ten a tick), so the
	 * letters normally match one tick later; this is for a lost packet, not a wait.
	 */
	static final int TIMEOUT = 5;

	/** The code the dial is being turned to, or null; and how long it has been on its way. */
	String pending;
	int pendingAge;

	/** A code asked for while another was still turning, dialled once that one lands. */
	String queued;

	/** Where a letter sits on its dial, 0-3, or -1 for a letter that dial does not carry. */
	static int letterIndex(int dial, String letter) {
		if (dial < 0 || dial >= FairyRingCodes.DIALS.length || letter == null || letter.length() != 1) {
			return -1;
		}
		return FairyRingCodes.DIALS[dial].indexOf(Character.toUpperCase(letter.charAt(0)));
	}

	/** The code three letters spell, or null when any of them is not a letter its dial carries. */
	static String code(String first, String second, String third) {
		String[] letters = { first, second, third };
		StringBuilder out = new StringBuilder(3);
		for (int dial = 0; dial < 3; dial++) {
			String letter = letters[dial] == null ? null : letters[dial].trim();
			if (letterIndex(dial, letter) < 0) {
				return null;
			}
			out.append(Character.toUpperCase(letter.charAt(0)));
		}
		return out.toString();
	}

	/** The code's row in FairyRingCodes, or -1 for one that goes nowhere. */
	static int indexOf(String code) {
		if (code == null) {
			return -1;
		}
		for (int i = 0; i < FairyRingCodes.CODE.length; i++) {
			if (FairyRingCodes.CODE[i].equals(code)) {
				return i;
			}
		}
		return -1;
	}

	/**
	 * Where a code goes, as the window shows it: the place, what else it needs, or the game's own
	 * "nothing happens" for a code the ENTER switch does not answer (fairy_rings.rs2:239).
	 */
	static String destination(String code) {
		int i = indexOf(code);
		if (i < 0) {
			return code == null ? "" : "Nothing happens";
		}
		String needs = FairyRingCodes.NEEDS[i];
		return needs.length() == 0 ? FairyRingCodes.PLACE[i]
			: FairyRingCodes.PLACE[i] + " (needs " + needs + ")";
	}

	/**
	 * The arrows to press, in order, to turn the dial from one code to another; empty when it is
	 * already there and null when either is not a code the dials can show.
	 *
	 * The short way round each dial: one on is a right press, one back a left press, and two
	 * away is two right presses, since either way is two clicks and right is the one a player
	 * reads as "next".
	 */
	static int[] presses(String from, String to) {
		if (from == null || to == null || from.length() != 3 || to.length() != 3) {
			return null;
		}
		List<Integer> out = new ArrayList<Integer>();
		for (int dial = 0; dial < 3; dial++) {
			int at = letterIndex(dial, from.substring(dial, dial + 1));
			int want = letterIndex(dial, to.substring(dial, dial + 1));
			if (at < 0 || want < 0) {
				return null;
			}
			int turn = (want - at + 4) % 4;
			if (turn == 3) {
				out.add(FairyRingCodes.LEFT[dial]);
			} else {
				for (int i = 0; i < turn; i++) {
					out.add(FairyRingCodes.RIGHT[dial]);
				}
			}
		}
		int[] array = new int[out.size()];
		for (int i = 0; i < array.length; i++) {
			array[i] = out.get(i);
		}
		return array;
	}

	/**
	 * The rows a search shows, as indices into FairyRingCodes, in code order.
	 *
	 * RuneLite matches the code with its spaces taken out, and the ring's tags; here a code, a
	 * place or what it needs, part of any being enough, without caring about case. Empty finds
	 * every code.
	 */
	static List<Integer> search(String query) {
		List<Integer> out = new ArrayList<Integer>();
		String q = query == null ? "" : query.trim().toLowerCase();
		String squashed = q.replace(" ", "");
		for (int i = 0; i < FairyRingCodes.CODE.length; i++) {
			if (q.length() == 0
				|| FairyRingCodes.CODE[i].toLowerCase().contains(squashed)
				|| FairyRingCodes.PLACE[i].toLowerCase().contains(q)
				|| FairyRingCodes.NEEDS[i].toLowerCase().contains(q)) {
				out.add(i);
			}
		}
		return out;
	}

	/**
	 * Asks for the dial to be turned to a code. The presses to send now, or null for none: the
	 * dial is unreadable, already there, or still turning to an earlier ask - in which case this
	 * one waits and {@link #tick} hands its presses back once that one lands.
	 */
	int[] request(String current, String target) {
		if (target == null || indexOf(target) < 0) {
			return null;
		}
		if (this.pending != null) {
			this.queued = target.equals(this.pending) ? null : target;
			return null;
		}
		return this.begin(current, target);
	}

	/** One game tick, with what the dial shows now. Presses to send for a queued ask, or null. */
	int[] tick(String current) {
		if (this.pending == null) {
			return null;
		}
		if (this.pending.equals(current) || ++this.pendingAge > TIMEOUT) {
			this.pending = null;
			String next = this.queued;
			this.queued = null;
			return next == null ? null : this.begin(current, next);
		}
		return null;
	}

	/** The window closed: nothing in flight can land now. */
	void reset() {
		this.pending = null;
		this.queued = null;
		this.pendingAge = 0;
	}

	private int[] begin(String current, String target) {
		int[] presses = presses(current, target);
		if (presses == null || presses.length == 0) {
			return null;
		}
		this.pending = target;
		this.pendingAge = 0;
		return presses;
	}
}
