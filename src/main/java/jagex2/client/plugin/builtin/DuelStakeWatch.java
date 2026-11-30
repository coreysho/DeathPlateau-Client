package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Notices the stake or the rules changing after you accepted them.
 *
 * WHAT ACCEPTING IS. The first screen's status line says "Waiting for other player..." once you
 * have pressed Accept and the other player has not (duel_arena.rs2:89-90). Any change to either
 * stake or to a rule after that clears both players' acceptance and wipes the line
 * (duel_arena.rs2:180-185 and :218-223, duel_arena_settings.rs2:74-82) - in the same tick as the
 * change - so the server already makes you accept again. What it does not do is say what moved,
 * and an "Accept" pressed again without reading the screen is how a stake gets swapped. This
 * keeps what the screen held when you accepted and lists every difference after it.
 *
 * ONLY THEIR STAKE AND THE RULES COUNT. Your own stake moves only when you move it
 * (~removefromduel / ~movetoduel act on your own dueloffer), so a change there is not news;
 * a rule can be toggled by either of you, so it is.
 *
 * The warning stays up through the second screen, where the decision is made, and goes when both
 * screens are closed.
 */
final class DuelStakeWatch {

	/** Resolves an obj id to the name the player reads. */
	interface Names {
		String name(int objId);
	}

	/** What one screen holds: their stake by obj, and the rule bits. */
	static final class Offer {

		final Map<Integer, Long> theirs;
		final int rules;

		Offer(Map<Integer, Long> theirs, int rules) {
			this.theirs = theirs;
			this.rules = rules;
		}

		static Offer of(int[] ids, int[] counts, int rules) {
			Map<Integer, Long> theirs = new TreeMap<Integer, Long>();
			if (ids != null) {
				for (int i = 0; i < ids.length; i++) {
					int count = counts != null && i < counts.length ? counts[i] : 0;
					if (ids[i] >= 0 && count > 0) {
						Long had = theirs.get(ids[i]);
						theirs.put(ids[i], (had == null ? 0L : had) + count);
					}
				}
			}
			return new Offer(theirs, rules);
		}

		boolean same(Offer other) {
			return other != null && this.rules == other.rules && this.theirs.equals(other.theirs);
		}
	}

	private Offer accepted;
	/** Every change seen after an acceptance, oldest first, as lines to show. */
	final List<String> changes = new ArrayList<String>();

	boolean warning() {
		return !this.changes.isEmpty();
	}

	/**
	 * One tick. Answers true on the tick a change after acceptance is first seen.
	 *
	 * @param selectOpen the first screen is open
	 * @param confirmOpen the second screen is open
	 * @param status the first screen's status line, colour tags off
	 */
	boolean tick(boolean selectOpen, boolean confirmOpen, String status, Offer now, Names names) {
		if (!selectOpen && !confirmOpen) {
			this.accepted = null;
			this.changes.clear();
			return false;
		}
		if (!selectOpen) {
			// On the second screen nothing can change: it is built once, from the first.
			return false;
		}
		boolean changed = false;
		if (this.accepted != null && !this.accepted.same(now)) {
			this.changes.addAll(diff(this.accepted, now, names));
			this.accepted = null;
			changed = true;
		}
		if (DuelArenaRules.WAITING.equals(status) && this.accepted == null) {
			this.accepted = now;
		}
		return changed;
	}

	/** The lines that say how {@code after} differs from {@code before}. */
	static List<String> diff(Offer before, Offer after, Names names) {
		List<String> out = new ArrayList<String>();
		TreeMap<Integer, Boolean> ids = new TreeMap<Integer, Boolean>();
		for (Integer id : before.theirs.keySet()) {
			ids.put(id, true);
		}
		for (Integer id : after.theirs.keySet()) {
			ids.put(id, true);
		}
		for (Integer id : ids.keySet()) {
			long was = count(before, id);
			long is = count(after, id);
			if (was == is) {
				continue;
			}
			String name = names == null ? "Item " + id : names.name(id);
			if (is == 0) {
				out.add("Removed: " + name + amount(was));
			} else if (was == 0) {
				out.add("Added: " + name + amount(is));
			} else {
				out.add(name + ": " + LootTracker.commas(was) + " now " + LootTracker.commas(is));
			}
		}
		for (int bit : DuelArenaRules.BOXES) {
			boolean was = DuelArenaRules.on(before.rules, bit);
			boolean is = DuelArenaRules.on(after.rules, bit);
			if (was != is) {
				out.add(DuelArenaRules.label(bit) + (is ? " turned on" : " turned off"));
			}
		}
		return out;
	}

	private static long count(Offer offer, int id) {
		Long n = offer.theirs.get(id);
		return n == null ? 0 : n;
	}

	private static String amount(long n) {
		return n == 1 ? "" : " x " + LootTracker.commas(n);
	}
}
