package jagex2.client.plugin.builtin;

import java.util.HashMap;
import java.util.Map;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * RuneLite's Kingdom of Miscellania: a box on the info box row while you are in the kingdom,
 * reading your approval as a percentage, with the approval and the coffer in its tooltip, and an
 * optional chat line at login when either is below a threshold.
 *
 * THE KINGDOM IS THE CONTENT'S, not Old School's: Managing Miscellania as it was before Royal
 * Trouble (quests/quest_misc/scripts/misc_kingdom.rs2). Approval runs 0-127 and the game shows
 * it as approval * 100 / 127 (quest_misc.rs2:425-426), which is RuneLite's formula too. The coffer
 * holds up to 5,000,000 rather than RuneLite's 7,500,000 (quest_misc.constant: ^misc_coffers_max),
 * so that is this plugin's top threshold.
 *
 * WHERE THE NUMBERS COME FROM. Both live in varbits the server keeps:
 *   misc_coffers   bits 0-26 of %misc_varbit_2, varp 362 - transmit=yes (_unpack/377/all.varp:683),
 *                  so the client always has it, exact.
 *   misc_approval  bits 18-24 of %misc_varbit_1, varp 361 - NOT transmitted (all.varp:680), so it
 *                  never reaches the client today.
 * When ctx.isVarpSent(361) says the server does send it (API 17), the box reads it, exact. When it
 * does not, the approval is whatever the game last told you in words: Advisor Ghrim's "Your current
 * approval rating is N%." (misc_kingdom.rs2:149,153) or "Currently, N% of the population supports
 * you." (quest_misc.rs2:418), or the quest journal's "Approval: N%" (misc_journal.rs2:23). That
 * number is remembered per account and, as RuneLite does, aged by the kingdom's own daily decay
 * between then and now - ~misc_kingdom_update, misc_kingdom.rs2:33-60, which the server runs at
 * every login - so a regent who comes back a week later sees roughly what Ghrim would say.
 *
 * WHETHER YOU RULE IT. RuneLite asks the quest's varp. %misc_quest (varp 359) is not transmitted
 * either, so this asks it when it is sent and otherwise believes what the game shows: coins in the
 * coffers (only the end of the quest puts any there, quest_misc.rs2:229, or an old save that
 * finished it, :597-602), Ghrim's after-the-quest rating, or the journal's QUEST COMPLETE. That too
 * is remembered per account, so an empty coffer still gets its reminder.
 *
 * THE KINGDOM'S TILES. RuneLite's two map squares, 10044 and 10300 (x 2496-2623, z 3840-3903), and
 * the island's south shore below them that the content counts as Miscellania (^misc_island_sw,
 * 2496,3816 - quest_misc.constant).
 */
@PluginDescriptor(
	name = "Kingdom of Miscellania",
	description = "Shows your kingdom's approval and coffer while you are in Miscellania, and can remind you at login when they are low",
	key = "kingdom",
	apiLevel = 17
)
public final class KingdomPlugin extends Plugin {

	// ------------------------------------------------------------------ the content's numbers

	/** %misc_quest (pack/varp.pack:360). Not transmitted. ^misc_complete = 100 (quest_misc.constant). */
	static final int VARP_QUEST = 359;
	static final int QUEST_COMPLETE = 100;

	/** %misc_varbit_1 (pack/varp.pack:362): misc_approval is bits 18-24. Not transmitted. */
	static final int VARP_APPROVAL = 361;
	static final int APPROVAL_SHIFT = 18;
	static final int APPROVAL_MASK = 0x7F;

	/** %misc_varbit_2 (pack/varp.pack:363): misc_coffers is bits 0-26. transmit=yes. */
	static final int VARP_COFFER = 362;
	static final int COFFER_MASK = 0x7FFFFFF;

	/** quest_misc.constant: ^misc_approval_max, ^misc_approval_floor, ^misc_decay_base. */
	static final int MAX_APPROVAL = 127;
	static final int APPROVAL_FLOOR = 32;
	static final int DECAY_BASE = 160;

	/** quest_misc.constant: ^misc_coffers_max, ^misc_wage_max. */
	static final int MAX_COFFER = 5000000;
	static final int WAGE_MAX = 50000;

	/** RuneLite's percentage cap. */
	static final int MAX_APPROVAL_PERCENT = 100;

	/** Coins (pack/obj.pack:996), the box's picture: RuneLite's teak treasure chest is not in this game. */
	static final int COINS = 995;

	/** npcchat1..4 (pack/interface.pack:4303-4328): the lines are com_2 on, three past the interface. */
	static final int[] NPC_CHAT = { 4882, 4887, 4893, 4900 };
	static final String GHRIM = "Advisor Ghrim";

	/** questjournal (interface.pack:7245): com_3 the title, com_4 and com_6 on the lines. */
	static final int JOURNAL = 8134;
	static final int JOURNAL_TITLE = 8144;
	static final int JOURNAL_FIRST_LINE = 8145;
	static final int JOURNAL_LAST_LINE = 8195;
	static final String QUEST_NAME = "Throne of Miscellania";

	/** The words that carry a number, from the content (see the class comment for where). */
	static final String SAID_RATING = "Your current approval rating is ";
	static final String SAID_SUPPORT = "Currently, ";
	static final String SAID_SUPPORT_END = "% of the population supports you.";
	static final String JOURNAL_APPROVAL = "Approval: ";
	static final String JOURNAL_COFFERS = "Coffers: ";
	static final String JOURNAL_COMPLETE = "QUEST COMPLETE!";

	// ------------------------------------------------------------------ settings, RuneLite's three

	@ConfigItem(keyName = "sendNotifications", name = "Send notifications",
		description = "Send chat notifications upon login showing current estimated coffer and approval.")
	public boolean sendNotifications = false;

	@ConfigItem(keyName = "cofferThreshold", name = "Coffer threshold",
		description = "Send notifications if coffer is below this value (at most 5,000,000).")
	public int cofferThreshold = MAX_COFFER;

	@ConfigItem(keyName = "approvalThreshold", name = "Approval threshold",
		description = "Send notifications if approval percentage is below this value.")
	public int approvalThreshold = MAX_APPROVAL_PERCENT;

	// ------------------------------------------------------------------ what is known

	/** Approval 0-127, -1 for never told. */
	int approval = -1;
	/** True when it came from the varp, so it is the server's number and not an estimate. */
	boolean approvalExact;
	/** The day (see {@link #today}) the approval was last seen. */
	int approvalDay;
	/** The coffer, -1 for never told. */
	int coffer = -1;
	boolean cofferExact;
	int cofferDay;
	/** Whether this account rules the kingdom. */
	boolean regent;

	String account = "";
	/** Game ticks since this account was claimed, for the login reminder; -1 once it has been decided. */
	int loginTicks = -1;

	private InfoBox box;

	/** The calendar, a field so KingdomTest can move it on. */
	Clock clock = new Clock();

	static class Clock {

		long now() {
			return System.currentTimeMillis();
		}
	}

	/**
	 * The kingdom's day: date_runeday is floor(ms / 86400000) - 11745 (Engine-TS NumberOps.ts), so
	 * the same UTC midnight. The offset does not matter here, only how many days apart two are.
	 */
	int today() {
		return (int) (this.clock.now() / 86400000L);
	}

	protected void startUp() {
		this.forget();
		this.box = null;
	}

	protected void shutDown() {
		this.save();
		if (this.box != null) {
			this.removeInfoBox(this.box);
		}
		this.box = null;
	}

	private void forget() {
		this.approval = -1;
		this.approvalExact = false;
		this.approvalDay = 0;
		this.coffer = -1;
		this.cofferExact = false;
		this.cofferDay = 0;
		this.regent = false;
		this.account = "";
		this.loginTicks = -1;
	}

	// ------------------------------------------------------------------ the sums

	/** RuneLite's, and the game's own (quest_misc.rs2:426): rounded down. */
	static int approvalPercent(int approval) {
		return approval * 100 / MAX_APPROVAL;
	}

	/** The least approval that reads as this percentage, so a told number turns back into one. */
	static int approvalFromPercent(int percent) {
		int p = Math.max(0, Math.min(MAX_APPROVAL_PERCENT, percent));
		return (p * MAX_APPROVAL + 99) / 100;
	}

	/** ~misc_kingdom_update's favour, day by day: down by ceil((160 - a) / 15) while above 32. */
	static int decayApproval(int approval, int days) {
		int a = approval;
		for (int d = 0; d < Math.min(days, 1000); d++) {
			if (a > APPROVAL_FLOOR) {
				a = Math.max(APPROVAL_FLOOR, a - (DECAY_BASE - a + 14) / 15);
			}
		}
		return a;
	}

	/** ~misc_kingdom_update's coffers, day by day: the wage is min(5 + c / 10, 50,000, c). */
	static int decayCoffer(int coffer, int days) {
		int c = coffer;
		for (int d = 0; d < Math.min(days, 1000); d++) {
			c -= Math.min(Math.min(5 + c / 10, WAGE_MAX), c);
		}
		return c;
	}

	/** The game's stack count, which RuneLite's quantityToStackSize copies: 99,999, 1234K, 12M. */
	static String stack(int n) {
		if (n < 100000) {
			return commas(n);
		}
		if (n < 10000000) {
			return (n / 1000) + "K";
		}
		return (n / 1000000) + "M";
	}

	static String commas(int n) {
		String plain = Integer.toString(n);
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < plain.length(); i++) {
			if (i > 0 && (plain.length() - i) % 3 == 0 && plain.charAt(i - 1) != '-') {
				out.append(',');
			}
			out.append(plain.charAt(i));
		}
		return out.toString();
	}

	/** Miscellania and Etceteria: RuneLite's squares 10044 and 10300, and the content's south shore. */
	static boolean inKingdom(int x, int z) {
		return x >= 2496 && x <= 2623 && z >= 3816 && z <= 3903;
	}

	/** The approval now: the server's, or the last told one aged to today. -1 for unknown. */
	int approvalNow() {
		if (this.approval < 0) {
			return -1;
		}
		return this.approvalExact ? this.approval : decayApproval(this.approval, this.today() - this.approvalDay);
	}

	int cofferNow() {
		if (this.coffer < 0) {
			return -1;
		}
		return this.cofferExact ? this.coffer : decayCoffer(this.coffer, this.today() - this.cofferDay);
	}

	// ------------------------------------------------------------------ the words

	/** "@dre@50%" -> "50%": the game's colour tags off, and its line breaks as spaces. */
	static String plain(String text) {
		if (text == null) {
			return "";
		}
		StringBuilder out = new StringBuilder();
		int i = 0;
		while (i < text.length()) {
			char c = text.charAt(i);
			if (c == '@' && i + 4 < text.length() && text.charAt(i + 4) == '@') {
				i += 5;
				continue;
			}
			if (c == '\\' && i + 1 < text.length() && text.charAt(i + 1) == 'n') {
				out.append(' ');
				i += 2;
				continue;
			}
			out.append(c);
			i++;
		}
		return out.toString();
	}

	/** The digits (and commas) at the start of a string, as a number, or -1. */
	static int leadingNumber(String text) {
		int end = 0;
		while (end < text.length() && (Character.isDigit(text.charAt(end)) || text.charAt(end) == ',' && end > 0)) {
			end++;
		}
		String digits = text.substring(0, end).replace(",", "");
		if (digits.length() == 0 || digits.length() > 10) {
			return -1;
		}
		long n = Long.parseLong(digits);
		return n > Integer.MAX_VALUE ? -1 : (int) n;
	}

	/**
	 * Advisor Ghrim's words, every line of the box joined. True when they carried the approval;
	 * the after-the-quest one also says you are the regent.
	 */
	boolean onGhrim(String said) {
		String text = plain(said);
		int at = text.indexOf(SAID_RATING);
		if (at >= 0) {
			int p = leadingNumber(text.substring(at + SAID_RATING.length()));
			if (p < 0 || p > MAX_APPROVAL_PERCENT || !text.startsWith("%", at + SAID_RATING.length() + Integer.toString(p).length())) {
				return false;
			}
			this.told(p);
			this.regent = true;
			return true;
		}
		at = text.indexOf(SAID_SUPPORT);
		int end = text.indexOf(SAID_SUPPORT_END);
		if (at >= 0 && end > at) {
			String middle = text.substring(at + SAID_SUPPORT.length(), end);
			int p = leadingNumber(middle);
			if (p < 0 || p > MAX_APPROVAL_PERCENT || !middle.equals(Integer.toString(p))) {
				return false;
			}
			this.told(p);
			return true;
		}
		return false;
	}

	/** The Throne of Miscellania journal, its lines in order. True when it said anything about the kingdom. */
	boolean onJournal(String[] lines) {
		boolean complete = false;
		boolean any = false;
		for (String raw : lines) {
			String line = plain(raw);
			if (line.indexOf(JOURNAL_COMPLETE) >= 0) {
				complete = true;
			}
			int at = line.indexOf(JOURNAL_APPROVAL);
			if (at >= 0) {
				String rest = line.substring(at + JOURNAL_APPROVAL.length());
				int p = leadingNumber(rest);
				if (p >= 0 && p <= MAX_APPROVAL_PERCENT && rest.startsWith(p + "%")) {
					this.told(p);
					any = true;
				}
			}
			at = line.indexOf(JOURNAL_COFFERS);
			if (at >= 0 && line.indexOf(" coins", at) > 0) {
				int c = leadingNumber(line.substring(at + JOURNAL_COFFERS.length()));
				if (c >= 0 && !this.cofferExact) {
					this.coffer = Math.min(c, MAX_COFFER);
					this.cofferDay = this.today();
					any = true;
				}
			}
		}
		// The journal is the quest's own word on whether it is finished.
		this.regent = complete;
		return any || complete;
	}

	/** A percentage the game said, kept unless the server's exact number is coming in. */
	private void told(int percent) {
		if (this.approvalExact) {
			return;
		}
		this.approval = approvalFromPercent(percent);
		this.approvalDay = this.today();
	}

	// ------------------------------------------------------------------ the tick

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (event.state == GameStateChanged.LOGIN_SCREEN) {
			this.save();
			this.forget();
			this.sync();
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (this.ctx == null || !this.ctx.isLoggedIn()) {
			return;
		}
		this.claimAccount();
		String before = this.saveText();
		this.readVarps();
		this.readScreen();
		if (!before.equals(this.saveText())) {
			this.save();
		}
		this.remind();
		this.sync();
	}

	/** The first moment a name is known, that account's kingdom comes back from its file. */
	void claimAccount() {
		String who = this.ctx.getPlayerName();
		if (who == null || who.length() == 0 || who.equals(this.account)) {
			return;
		}
		if (this.account.length() > 0) {
			this.save();
		}
		this.forget();
		this.account = who;
		this.load(this.readData(fileFor(who)));
		this.loginTicks = 0;
	}

	/** Whatever the server sends: the coffer always, the approval and the quest if it ever does. */
	void readVarps() {
		if (this.ctx.isVarpSent(VARP_COFFER)) {
			this.coffer = this.ctx.getVarp(VARP_COFFER) & COFFER_MASK;
			this.cofferExact = true;
			this.cofferDay = this.today();
			if (this.coffer > 0) {
				this.regent = true;
			}
		}
		if (this.ctx.isVarpSent(VARP_APPROVAL)) {
			this.approval = this.ctx.getVarp(VARP_APPROVAL) >> APPROVAL_SHIFT & APPROVAL_MASK;
			this.approvalExact = true;
			this.approvalDay = this.today();
		}
		if (this.ctx.isVarpSent(VARP_QUEST)) {
			this.regent = this.ctx.getVarp(VARP_QUEST) >= QUEST_COMPLETE;
		}
	}

	/** Ghrim talking, or the quest's journal open. */
	void readScreen() {
		int chat = this.ctx.getChatInterfaceId();
		for (int i = 0; i < NPC_CHAT.length; i++) {
			if (chat != NPC_CHAT[i]) {
				continue;
			}
			if (!GHRIM.equals(plain(this.ctx.getInterfaceText(chat + 2)))) {
				return;
			}
			StringBuilder said = new StringBuilder();
			for (int line = 0; line <= i; line++) {
				said.append(line > 0 ? " " : "").append(this.ctx.getInterfaceText(chat + 3 + line));
			}
			this.onGhrim(said.toString());
			return;
		}
		if (this.ctx.getOpenInterfaceId() == JOURNAL
			&& plain(this.ctx.getInterfaceText(JOURNAL_TITLE)).equals(QUEST_NAME)) {
			String[] lines = new String[JOURNAL_LAST_LINE - JOURNAL_FIRST_LINE];
			int n = 0;
			for (int com = JOURNAL_FIRST_LINE; com <= JOURNAL_LAST_LINE; com++) {
				if (com == JOURNAL_FIRST_LINE + 1) {
					continue; // com_5 is not a line (quest_journal.rs2:14-15)
				}
				lines[n++] = this.ctx.getInterfaceText(com);
			}
			this.onJournal(lines);
		}
	}

	/** RuneLite's login reminder, a couple of ticks in so the login varps have landed. */
	void remind() {
		if (this.loginTicks < 0) {
			return;
		}
		if (++this.loginTicks < 3) {
			return;
		}
		this.loginTicks = -1;
		String message = this.reminder();
		if (message != null) {
			this.ctx.addChatMessage(message);
		}
	}

	/** The reminder's words, or null for none. */
	String reminder() {
		if (!this.sendNotifications || !this.regent) {
			return null;
		}
		int a = this.approvalNow();
		int c = this.cofferNow();
		int pct = a < 0 ? -1 : approvalPercent(a);
		boolean low = c >= 0 && c < Math.min(this.cofferThreshold, MAX_COFFER)
			|| pct >= 0 && pct < Math.min(this.approvalThreshold, MAX_APPROVAL_PERCENT);
		if (!low) {
			return null;
		}
		if (pct >= 0 && c >= 0) {
			return "Your Kingdom of Miscellania approval is " + pct + "%, and your coffer has " + stack(c) + " coins.";
		}
		if (c >= 0) {
			return "Your Kingdom of Miscellania coffer has " + stack(c) + " coins.";
		}
		return "Your Kingdom of Miscellania approval is " + pct + "%.";
	}

	// ------------------------------------------------------------------ the box

	/** The box while you rule the kingdom and stand in it, and something about it is known. */
	void sync() {
		boolean want = this.ctx != null && this.ctx.isLoggedIn() && this.regent
			&& inKingdom(this.ctx.getTrueTileX(), this.ctx.getTrueTileZ())
			&& (this.approval >= 0 || this.coffer >= 0);
		if (!want) {
			if (this.box != null) {
				this.removeInfoBox(this.box);
				this.box = null;
			}
			return;
		}
		if (this.box == null) {
			this.box = new InfoBox("Kingdom of Miscellania").setObjIcon(COINS).setLabel("Misc");
			this.addInfoBox(this.box);
		}
		int a = this.approvalNow();
		this.box.setText(a < 0 ? "?" : approvalPercent(a) + "%");
		this.box.setTooltip(this.tooltip());
	}

	/** RuneLite's "Approval: 64/127" and "Coffer: 1234K", saying when a number is only what you were last told. */
	String tooltip() {
		int a = this.approvalNow();
		int c = this.cofferNow();
		String approvalLine;
		if (a < 0) {
			approvalLine = "Approval: ask Advisor Ghrim";
		} else if (this.approvalExact) {
			approvalLine = "Approval: " + a + "/" + MAX_APPROVAL;
		} else {
			int days = Math.max(0, this.today() - this.approvalDay);
			approvalLine = "Approval: about " + approvalPercent(a) + "% (told "
				+ (days == 0 ? "today" : days == 1 ? "yesterday" : days + " days ago") + ")";
		}
		String cofferLine = c < 0 ? "Coffer: ask Advisor Ghrim" : "Coffer: " + stack(c) + (this.cofferExact ? "" : ", from your journal");
		return approvalLine + "|" + cofferLine;
	}

	InfoBox box() {
		return this.box;
	}

	// ------------------------------------------------------------------ per account

	/** A hash of the name, as the loot tracker's. */
	static String fileFor(String account) {
		return "kingdom-" + LootTrackerPlugin.fileFor(account).substring("loot-".length());
	}

	/** Only what a later session cannot ask the server for: the told approval and whether you rule. */
	String saveText() {
		StringBuilder out = new StringBuilder();
		out.append("regent=").append(this.regent ? 1 : 0).append('\n');
		if (this.approval >= 0) {
			out.append("approval=").append(this.approval).append('\n');
			out.append("approvalDay=").append(this.approvalDay).append('\n');
		}
		if (this.coffer >= 0) {
			out.append("coffer=").append(this.coffer).append('\n');
			out.append("cofferDay=").append(this.cofferDay).append('\n');
		}
		return out.toString();
	}

	void load(String text) {
		Map<String, Integer> saved = new HashMap<String, Integer>();
		if (text != null) {
			for (String line : text.split("\n")) {
				int eq = line.indexOf('=');
				if (eq <= 0) {
					continue;
				}
				try {
					saved.put(line.substring(0, eq).trim(), Integer.parseInt(line.substring(eq + 1).trim()));
				} catch (NumberFormatException garbled) {
					// a hand-edited line is dropped
				}
			}
		}
		this.regent = saved.containsKey("regent") && saved.get("regent") == 1;
		if (saved.containsKey("approval") && saved.containsKey("approvalDay")) {
			this.approval = Math.max(0, Math.min(MAX_APPROVAL, saved.get("approval")));
			this.approvalDay = saved.get("approvalDay");
		}
		if (saved.containsKey("coffer") && saved.containsKey("cofferDay")) {
			this.coffer = Math.max(0, Math.min(MAX_COFFER, saved.get("coffer")));
			this.cofferDay = saved.get("cofferDay");
		}
		// what is read back is an old number until the server says otherwise
		this.approvalExact = false;
		this.cofferExact = false;
	}

	private void save() {
		if (this.account.length() > 0) {
			this.writeData(fileFor(this.account), this.saveText());
		}
	}
}
