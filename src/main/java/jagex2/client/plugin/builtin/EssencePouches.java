package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How much essence is in each pouch, and how worn each one is: the arithmetic of the content's own
 * pouch scripts (skill_runecraft/scripts/rcu_essence_pouches.rs2), and the count the client keeps
 * for itself when the server does not send the pouch varps.
 *
 * TWO SOURCES, as Ammo and Item charges have. The counts live in the abyssal_pouches1 varp and the
 * wear in three rcu_pouch_degradation_* varps, none of them transmit=yes today. When the server
 * sends them (ctx.isVarpSent, API 17) RunecraftPlugin reads them and nothing here is used but
 * {@link #capacity} and {@link #fillsLeft}. When it does not, this counts: every Fill, Empty and
 * Check clicked on a pouch is remembered, and what the bag's essence did and what the content said
 * afterwards settles each one. That is how RuneLite counted pouches before OSRS had the varbits.
 *
 * SETTLED IN BATCHES, NOT LINE BY LINE. A server cycle's chat lines and its inventory update
 * arrive in one burst but are read five packets a frame (Client.updateGame), so a line can land a
 * frame before or after the essence it explains. So nothing is decided while things are still
 * arriving: a batch is settled once {@link #QUIET_FRAMES} frames have passed with nothing new.
 */
final class EssencePouches {

	/** Frames with nothing new before a batch is settled. A server cycle is 30 frames apart. */
	static final int QUIET_FRAMES = 8;

	/** Frames a click waits for the server before it is given up on: five seconds. */
	static final int GIVE_UP_FRAMES = 250;

	static final int FILL = 1;
	static final int EMPTY = 2;
	static final int CHECK = 3;

	// ------------------------------------------------------------------ the content's arithmetic

	/**
	 * What a pouch holds at this much wear: ~rcu_pouch_capacity_medium/large/giant
	 * (rcu_essence_pouches.rs2:95-117). The small pouch never wears.
	 */
	static int capacity(int pouch, int degradation) {
		int[] at = RunecraftData.DEGRADE_AT[pouch];
		for (int i = 0; i < at.length; i++) {
			if (degradation >= at[i]) {
				return RunecraftData.DEGRADE_TO[pouch][i];
			}
		}
		return RunecraftData.MAX_FILL[pouch];
	}

	/**
	 * About how many more full fills before the pouch next holds less - RuneLite's "pouch fills".
	 * -1 for the small pouch, which never wears, and for one with nothing left to lose.
	 *
	 * RuneLite turns the wear left into essence with OSRS's curve (0.4 * x^1.07). This game adds
	 * randominc(3) a piece instead (rcu_essence_pouches.rs2:265) - 1.5 on average - so the wear
	 * left over 1.5 is the essence left, and that over what a fill holds is the fills.
	 */
	static int fillsLeft(int pouch, int degradation) {
		int[] at = RunecraftData.DEGRADE_AT[pouch];
		int next = -1;
		for (int i = 0; i < at.length; i++) {
			if (at[i] > degradation) {
				next = at[i];
			}
		}
		int limit = capacity(pouch, degradation);
		if (next < 0 || limit <= 0) {
			return -1;
		}
		int wear = next - degradation;
		int essence = (wear * 10 + RunecraftData.WEAR_PER_ESSENCE_TENTHS - 1) / RunecraftData.WEAR_PER_ESSENCE_TENTHS;
		return (essence + limit - 1) / limit;
	}

	/** What the colossal pouch holds at this Runecraft level and wear: ~rcu_pouch_capacity_colossal. */
	static int colossalCapacity(int level, int wear) {
		int size = 0;
		for (int i = 0; i < RunecraftData.COLOSSAL_LEVEL.length && size == 0; i++) {
			if (level >= RunecraftData.COLOSSAL_LEVEL[i]) {
				size = RunecraftData.COLOSSAL_SIZE[i];
			}
		}
		for (int i = 0; i < RunecraftData.COLOSSAL_AT.length; i++) {
			if (wear >= RunecraftData.COLOSSAL_AT[i]) {
				return (size * RunecraftData.COLOSSAL_TO[i] + 39) / 40;
			}
		}
		return size;
	}

	/** Full fills before the colossal pouch next holds less: one wear an essence, so no guess in it. */
	static int colossalFills(int level, int wear) {
		int next = -1;
		for (int i = 0; i < RunecraftData.COLOSSAL_AT.length; i++) {
			if (RunecraftData.COLOSSAL_AT[i] > wear) {
				next = RunecraftData.COLOSSAL_AT[i];
			}
		}
		int limit = colossalCapacity(level, wear);
		return next < 0 || limit <= 0 ? -1 : (next - wear + limit - 1) / limit;
	}

	// ------------------------------------------------------------------ the count kept here

	/** Essence in each pouch as counted here, -1 for not known. */
	final int[] count = { -1, -1, -1, -1 };

	/**
	 * What each WORN pouch was last seen to hold when full, -1 for not known: a worn pouch's
	 * capacity is in the wear, which this client is not sent. A pouch that is not worn holds its
	 * RunecraftData.MAX_FILL.
	 */
	final int[] wornCapacity = { -1, -1, -1, -1 };

	/** A click on a pouch, waiting for the server. */
	static final class Op {

		final int pouch;
		final int kind;
		/** Whether the pouch clicked was a worn one. */
		final boolean worn;
		int age;
		/** Essence it moved, once the bag has said: +in for a fill, +out for an empty. */
		int moved;
		boolean gotEssence;
		boolean gotLine;
		boolean decayed;

		Op(int pouch, int kind, boolean worn) {
			this.pouch = pouch;
			this.kind = kind;
			this.worn = worn;
		}
	}

	final List<Op> pending = new ArrayList<Op>();

	/** Lines since the last batch, in the order they came. */
	final List<String> lines = new ArrayList<String>();

	/** The bag's essence at the last batch, -1 before it is known. */
	int essence = -1;

	/** The essence the bag holds now, as last seen, and how long it has been quiet. */
	private int seen = -1;
	private int quiet;

	void clicked(int objId, int kind) {
		int pouch = RunecraftData.pouch(objId);
		if (pouch >= 0 && kind >= FILL && kind <= CHECK) {
			this.pending.add(new Op(pouch, kind, RunecraftData.degraded(objId)));
			this.quiet = 0;
		}
	}

	/** A game message. Only the pouch lines are kept. */
	void line(String text) {
		if (text != null && isPouchLine(text)) {
			this.lines.add(text);
			this.quiet = 0;
		}
	}

	static boolean isPouchLine(String text) {
		return text.equals(RunecraftData.NO_ESSENCE) || text.equals(RunecraftData.ALREADY_FULL)
			|| text.equals(RunecraftData.NOW_FULL) || text.equals(RunecraftData.EMPTY_ALREADY)
			|| text.equals(RunecraftData.EMPTIED) || text.equals(RunecraftData.NO_ROOM)
			|| text.equals(RunecraftData.DECAYED) || text.equals(RunecraftData.DESTROYED)
			|| text.equals(RunecraftData.WRONG_NORMAL) || text.equals(RunecraftData.WRONG_PURE)
			|| isLevelLine(text) || checked(text) >= 0;
	}

	static boolean isLevelLine(String text) {
		return text.startsWith(RunecraftData.LEVEL_PREFIX) && text.endsWith(" pouch.") && text.contains(" Runecraft to fill a ");
	}

	/** Check's line: "There are six pure essences in this pouch." (rcu_essence_pouches.rs2:119-152). */
	static final Pattern CHECK_LINE = Pattern.compile("^There (is|are) (\\w+) (?:(?:normal|pure) )?essences? in this pouch\\.$");

	/**
	 * The count a Check line says, or -1 for a line that is not one. "There is one ..." is one, and
	 * so is "There is many ...": before content #173 the switch had no case 1 and fell to "many", and
	 * a server not yet deployed past it still says so.
	 */
	static int checked(String text) {
		Matcher m = CHECK_LINE.matcher(text);
		if (!m.matches()) {
			return -1;
		}
		String word = m.group(2);
		if ("is".equals(m.group(1))) {
			return "one".equals(word) || "many".equals(word) ? 1 : -1;
		}
		for (int n = 2; n < RunecraftData.COUNT_WORDS.length; n++) {
			if (RunecraftData.COUNT_WORDS[n].equals(word)) {
				return n;
			}
		}
		return -1;
	}

	/**
	 * One client frame, with the essence in the bag now. True when a batch was settled and a count
	 * changed, so the sidebar wants repainting.
	 */
	boolean frame(int essenceNow) {
		if (essenceNow != this.seen) {
			this.seen = essenceNow;
			this.quiet = 0;
		} else {
			this.quiet++;
		}
		for (int i = 0; i < this.pending.size(); i++) {
			this.pending.get(i).age++;
		}
		if (this.quiet < QUIET_FRAMES) {
			return false;
		}
		boolean changed = this.settle(essenceNow);
		for (int i = this.pending.size() - 1; i >= 0; i--) {
			Op op = this.pending.get(i);
			if (op.gotEssence || op.gotLine || op.age > GIVE_UP_FRAMES) {
				this.pending.remove(i);
			}
		}
		return changed;
	}

	/** What happened since the last batch, put to the clicks it answers. */
	boolean settle(int essenceNow) {
		boolean changed = false;
		int delta = this.essence < 0 || essenceNow < 0 ? 0 : essenceNow - this.essence;
		this.essence = essenceNow;
		if (this.pending.isEmpty()) {
			// Essence that moved with no pouch clicked - banked, crafted, picked up - is not a pouch's.
			this.lines.clear();
			return false;
		}
		// THE ESSENCE FIRST, in the order the server ran the clicks: each fill takes what its room
		// allows, as the fill labels do (min of the essence and the room), and each empty gives
		// back what it held.
		int out = delta < 0 ? -delta : 0;
		int in = delta > 0 ? delta : 0;
		for (int i = 0; i < this.pending.size(); i++) {
			Op op = this.pending.get(i);
			if (op.gotEssence) {
				continue;
			}
			if (op.kind == FILL && out > 0) {
				int n = Math.min(out, this.room(op));
				if (n > 0) {
					op.moved = n;
					op.gotEssence = true;
					out -= n;
					if (this.count[op.pouch] >= 0) {
						this.count[op.pouch] += n;
					}
					changed = true;
				}
			} else if (op.kind == EMPTY && in > 0) {
				int held = this.count[op.pouch] >= 0 ? this.count[op.pouch] : RunecraftData.MAX_FILL[op.pouch];
				int n = Math.min(in, held);
				if (n > 0) {
					op.moved = n;
					op.gotEssence = true;
					in -= n;
					if (this.count[op.pouch] >= 0) {
						this.count[op.pouch] -= n;
					}
					changed = true;
				}
			}
		}
		// THEN THE LINES, which say what a pouch holds now and so overrule the arithmetic.
		for (int i = 0; i < this.lines.size(); i++) {
			changed |= this.apply(this.lines.get(i));
		}
		this.lines.clear();
		return changed;
	}

	/** Room left in the pouch a fill was clicked on: its capacity less what it holds. */
	private int room(Op op) {
		int cap = this.capacityOf(op.pouch, op.worn);
		if (cap < 0) {
			cap = RunecraftData.MAX_FILL[op.pouch];
		}
		int held = this.count[op.pouch] < 0 ? 0 : this.count[op.pouch];
		return Math.max(0, cap - held);
	}

	/** What a pouch holds when full as far as this client knows, -1 for a worn one it has not seen full. */
	int capacityOf(int pouch, boolean worn) {
		return worn ? this.wornCapacity[pouch] : RunecraftData.MAX_FILL[pouch];
	}

	/** The first click of this kind still waiting for a line, preferring one that moved essence or did not. */
	private Op first(int kind, int otherKind, Boolean moved) {
		for (int pass = 0; pass < 2; pass++) {
			for (int i = 0; i < this.pending.size(); i++) {
				Op op = this.pending.get(i);
				if ((op.kind != kind && op.kind != otherKind) || op.gotLine) {
					continue;
				}
				if (pass == 0 && moved != null && op.gotEssence != moved.booleanValue()) {
					continue;
				}
				return op;
			}
		}
		return null;
	}

	private boolean apply(String text) {
		int said = checked(text);
		if (said >= 0) {
			Op op = this.first(CHECK, CHECK, null);
			return op != null && this.set(op, said);
		}
		if (text.equals(RunecraftData.EMPTY_ALREADY)) {
			Op op = this.first(CHECK, EMPTY, Boolean.FALSE);
			return op != null && this.set(op, 0);
		}
		if (text.equals(RunecraftData.EMPTIED)) {
			Op op = this.first(EMPTY, EMPTY, Boolean.TRUE);
			return op != null && this.set(op, 0);
		}
		if (text.equals(RunecraftData.NO_ROOM)) {
			Op op = this.first(EMPTY, EMPTY, Boolean.FALSE);
			if (op != null) {
				op.gotLine = true;
			}
			return false;
		}
		if (text.equals(RunecraftData.DECAYED)) {
			// The pouch now holds the essence THIS fill put in it and no more: the content sets the
			// count to what it was filling rather than adding it (rcu_essence_pouches.rs2:280), so
			// whatever was in it before is gone. Its new capacity is not said.
			Op op = null;
			for (int i = 0; i < this.pending.size() && op == null; i++) {
				Op o = this.pending.get(i);
				if (o.kind == FILL && o.gotEssence && !o.gotLine && !o.decayed) {
					op = o;
				}
			}
			if (op == null) {
				return false;
			}
			op.decayed = true;
			this.wornCapacity[op.pouch] = -1;
			this.count[op.pouch] = op.moved;
			return true;
		}
		if (text.equals(RunecraftData.DESTROYED)) {
			Op op = this.first(FILL, FILL, null);
			if (op == null) {
				return false;
			}
			this.wornCapacity[op.pouch] = -1;
			return this.set(op, 0);
		}
		if (text.equals(RunecraftData.NOW_FULL) || text.equals(RunecraftData.ALREADY_FULL)) {
			boolean now = text.equals(RunecraftData.NOW_FULL);
			Op op = null;
			for (int i = 0; i < this.pending.size() && op == null; i++) {
				Op o = this.pending.get(i);
				// a decayed fill may still go on to say it is full (rcu_essence_pouches.rs2:291)
				if (o.kind == FILL && (!o.gotLine || o.decayed) && o.gotEssence == now) {
					op = o;
				}
			}
			if (op == null) {
				op = this.first(FILL, FILL, null);
			}
			if (op == null) {
				return false;
			}
			op.gotLine = true;
			if (op.worn || op.decayed) {
				// A worn pouch full is the one moment its capacity shows.
				if (this.count[op.pouch] >= 0) {
					this.wornCapacity[op.pouch] = this.count[op.pouch];
				}
				return false;
			}
			return this.set(op, RunecraftData.MAX_FILL[op.pouch]);
		}
		// No essence, the wrong essence, too low a level: a fill that did nothing.
		Op op = this.first(FILL, FILL, Boolean.FALSE);
		if (op != null) {
			op.gotLine = true;
		}
		return false;
	}

	private boolean set(Op op, int value) {
		op.gotLine = true;
		int before = this.count[op.pouch];
		this.count[op.pouch] = value;
		return before != value;
	}

	/** When the plugin starts or an account changes: nothing is known and nothing is waiting. */
	void reset() {
		for (int i = 0; i < 4; i++) {
			this.count[i] = -1;
			this.wornCapacity[i] = -1;
		}
		this.pending.clear();
		this.lines.clear();
		this.essence = -1;
		this.seen = -1;
		this.quiet = 0;
	}

	// ------------------------------------------------------------------ the file

	/** "count=3,-1,9,12\nworn=-1,-1,7,-1\n" */
	String save() {
		return "count=" + join(this.count) + "\nworn=" + join(this.wornCapacity) + "\n";
	}

	void load(String text) {
		if (text == null) {
			return;
		}
		for (String row : text.split("\n")) {
			int eq = row.indexOf('=');
			if (eq <= 0) {
				continue;
			}
			String key = row.substring(0, eq).trim();
			int[] into = "count".equals(key) ? this.count : "worn".equals(key) ? this.wornCapacity : null;
			if (into == null) {
				continue;
			}
			String[] parts = row.substring(eq + 1).split(",");
			for (int i = 0; i < 4 && i < parts.length; i++) {
				try {
					int v = Integer.parseInt(parts[i].trim());
					into[i] = v < -1 ? -1 : Math.min(v, RunecraftData.MAX_FILL[i]);
				} catch (NumberFormatException garbled) {
					into[i] = -1;
				}
			}
		}
	}

	private static String join(int[] values) {
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < values.length; i++) {
			if (i > 0) {
				out.append(',');
			}
			out.append(values[i]);
		}
		return out.toString();
	}
}
