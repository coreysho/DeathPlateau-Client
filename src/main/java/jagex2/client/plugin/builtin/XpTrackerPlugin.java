package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.ConfigList;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Sprite;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;
import jagex2.client.plugin.event.StatChanged;

/**
 * RuneLite's XP Tracker: a page with the session's overall gain at the top and a box per skill
 * trained under it, the most recently trained on top. Each box says what it has gained, its rate,
 * the actions done and left, the time to the next level, and has a bar to it. Click a box to fold
 * it to its bar; right-click it to reset it, reset the others, reset its rates, pause it, or put
 * it on the game screen. Right-click the overall box for the same across every skill.
 *
 * THE EXPERIENCE COMES FROM StatChanged, the event the XP drops and Skills plugins read, and the
 * sums are in XpTracker, which has no client under it. What is here is wiring: which account the
 * trackers belong to, which stat packets are a gain, and what the page and the canvas show.
 *
 * THE FIRST STAT PACKET OF EACH SKILL AFTER A LOGIN IS NOT A GAIN. The server sends every skill on
 * login (Engine-TS/src/engine/entity/NetworkPlayer.ts:371, updateStats), and the client's own
 * guard against reading that as experience gained (Client.xpDropStatSeen) was once reset only when
 * the client started, so logging into a different account in the same client reported the
 * difference between the two accounts as a gain. The client now resets it at each login; this
 * plugin still keeps its own per-login flag, the one piece of bookkeeping it does not leave to the
 * event, so it never depends on that.
 *
 * KEPT BETWEEN SESSIONS, as RuneLite keeps it: in memory across logouts while the client runs, and
 * per account in a file of the plugin's own when "Save between sessions" is on, which is RuneLite's
 * default. The file is named by a hash of the account, so no name is written down.
 *
 * WHAT IS NOT HERE. RuneLite's "Open Wise Old Man" (no such tracker for this game), the skill
 * tab's "Add to canvas" option (the 2006 stats tab is the game's own interface, and a plugin does
 * not add rows to it), the progress bar's intermediate level marks and its hover text (a page's bar
 * here is a bar and nothing else), and dragging boxes into an order of their own.
 */
@PluginDescriptor(
	name = "XP Tracker",
	description = "Experience this session per skill: xp/hr, actions, time to level. Right-click a box to reset or pause it.",
	key = "xp-tracker",
	apiLevel = 15
)
public final class XpTrackerPlugin extends Plugin {

	// What a box's four readings and the canvas's two lines can be. RuneLite's XpPanelLabel, by
	// the words its box prints in front of each.
	static final String LABEL_GAINED = "XP Gained";
	static final String LABEL_HOUR = "XP/hr";
	static final String LABEL_LEFT = "XP Left";
	static final String LABEL_ACTIONS_LEFT = "Actions";
	static final String LABEL_ACTIONS_HOUR = "Actions/hr";
	static final String LABEL_ACTIONS_DONE = "Actions Done";
	static final String LABEL_TTL = "Time to level";

	static final String[] LABELS = { LABEL_GAINED, LABEL_HOUR, LABEL_LEFT, LABEL_ACTIONS_LEFT,
		LABEL_ACTIONS_HOUR, LABEL_ACTIONS_DONE, LABEL_TTL };

	// RuneLite's XpProgressBarLabel.
	static final String BAR_PERCENT = "Percentage";
	static final String BAR_TIME = "Time to level";
	static final String BAR_HOURS = "Hours to level";

	static final String RATE_ACTIVE = "Active time";
	static final String RATE_SESSION = "Whole session";

	@ConfigItem(keyName = "saveState", name = "Save between sessions",
		description = "Keep this account's trackers when the client closes, as RuneLite does.")
	public boolean saveState = true;

	@ConfigItem(keyName = "hideMaxed", name = "Hide maxed skills",
		description = "Stop tracking skills at level 99.")
	public boolean hideMaxed = false;

	@ConfigItem(keyName = "logoutPausing", name = "Pause on logout",
		description = "Stop every skill's clock while you are logged out.")
	public boolean pauseOnLogout = true;

	@ConfigItem(keyName = "pauseSkillAfter", name = "Auto pause after (minutes)",
		description = "Pause a skill after this many minutes without experience. 0 is off.")
	public int pauseSkillAfter = 0;

	@ConfigItem(keyName = "resetSkillRateAfter", name = "Auto reset after (minutes)",
		description = "Reset a skill's per-hour rates after this many minutes without experience. 0 is off.")
	public int resetSkillRateAfter = 0;

	@ConfigItem(keyName = "rateTime", name = "Rates over",
		choices = { RATE_ACTIVE, RATE_SESSION },
		description = "The time a skill has been trained and not paused, or all the time since its first experience.")
	public String rateTime = RATE_ACTIVE;

	@ConfigItem(keyName = "goalLevel", name = "Goal level",
		description = "Count every skill below this level towards it instead of the next level. 0 is the next level.")
	public int goalLevel = 0;

	@ConfigItem(keyName = "xpPanelLabel1", name = "Box reading 1", choices = {
		LABEL_GAINED, LABEL_HOUR, LABEL_LEFT, LABEL_ACTIONS_LEFT, LABEL_ACTIONS_HOUR, LABEL_ACTIONS_DONE, LABEL_TTL },
		description = "The first reading in each skill's box.")
	public String xpPanelLabel1 = LABEL_GAINED;

	@ConfigItem(keyName = "xpPanelLabel2", name = "Box reading 2", choices = {
		LABEL_GAINED, LABEL_HOUR, LABEL_LEFT, LABEL_ACTIONS_LEFT, LABEL_ACTIONS_HOUR, LABEL_ACTIONS_DONE, LABEL_TTL },
		description = "The second reading in each skill's box.")
	public String xpPanelLabel2 = LABEL_LEFT;

	@ConfigItem(keyName = "xpPanelLabel3", name = "Box reading 3", choices = {
		LABEL_GAINED, LABEL_HOUR, LABEL_LEFT, LABEL_ACTIONS_LEFT, LABEL_ACTIONS_HOUR, LABEL_ACTIONS_DONE, LABEL_TTL },
		description = "The third reading in each skill's box.")
	public String xpPanelLabel3 = LABEL_HOUR;

	@ConfigItem(keyName = "xpPanelLabel4", name = "Box reading 4", choices = {
		LABEL_GAINED, LABEL_HOUR, LABEL_LEFT, LABEL_ACTIONS_LEFT, LABEL_ACTIONS_HOUR, LABEL_ACTIONS_DONE, LABEL_TTL },
		description = "The fourth reading in each skill's box.")
	public String xpPanelLabel4 = LABEL_ACTIONS_LEFT;

	@ConfigItem(keyName = "progressBarLabel", name = "Beside the bar",
		choices = { BAR_PERCENT, BAR_TIME, BAR_HOURS },
		description = "What each box shows on the right: how far to the goal, or the time it will take.")
	public String progressBarLabel = BAR_PERCENT;

	@ConfigItem(keyName = "prioritizeRecentXpSkills", name = "Move recently trained skills to top",
		description = "Put a skill's box at the top each time it gains experience.")
	public boolean prioritizeRecent = true;

	@ConfigItem(keyName = "onScreenDisplayMode", name = "On-screen box, top line", choices = {
		LABEL_GAINED, LABEL_HOUR, LABEL_LEFT, LABEL_ACTIONS_LEFT, LABEL_ACTIONS_HOUR, LABEL_ACTIONS_DONE, LABEL_TTL },
		description = "The first line of a skill added to the game screen.")
	public String onScreenTop = LABEL_GAINED;

	@ConfigItem(keyName = "onScreenDisplayModeBottom", name = "On-screen box, bottom line", choices = {
		LABEL_GAINED, LABEL_HOUR, LABEL_LEFT, LABEL_ACTIONS_LEFT, LABEL_ACTIONS_HOUR, LABEL_ACTIONS_DONE, LABEL_TTL },
		description = "The second line of a skill added to the game screen.")
	public String onScreenBottom = LABEL_HOUR;

	// The menus' words, RuneLite's.
	static final String MENU_RESET = "Reset";
	static final String MENU_RESET_OTHERS = "Reset others";
	static final String MENU_RESET_HOUR = "Reset/hr";
	static final String MENU_PAUSE = "Pause";
	static final String MENU_UNPAUSE = "Unpause";
	static final String MENU_ADD_CANVAS = "Add to canvas";
	static final String MENU_REMOVE_CANVAS = "Remove from canvas";
	static final String MENU_RESET_ALL = "Reset All";
	static final String MENU_RESET_ALL_HOUR = "Reset All/hr";
	static final String MENU_PAUSE_ALL = "Pause All";
	static final String MENU_UNPAUSE_ALL = "Unpause All";

	static final String OVERALL = "Overall";

	/** RuneLite saves the trackers once a minute as well as on the way out. */
	static final long SAVE_EVERY_MS = 60_000L;

	/** Where the on-screen boxes start, and how wide one is: RuneLite's standard panel width. */
	static final int CANVAS_X = 6;
	static final int CANVAS_Y = 6;
	static final int CANVAS_WIDTH = 129;

	XpTracker.Clock clock = XpTracker.SYSTEM;

	XpTracker tracker;

	/** The account the trackers belong to, "" before the first login. Kept across logouts. */
	String account = "";

	/** Whether this login's account has been worked out. Cleared at every logout. */
	private boolean claimed;

	/** Skills whose login packet has arrived this login, and so whose next change is a gain. */
	private boolean[] synced;

	/** Skills whose login packet came before the account was known, waiting for the claim. */
	private boolean[] seen;

	/** The skills on the game screen, in the order they were added. RuneLite does not save these. */
	final Set<Integer> canvas = new LinkedHashSet<Integer>();

	private long lastSave;

	/** The rows as last laid out: -1 is the overall box, anything else a skill. */
	private List<Integer> rows = new ArrayList<Integer>();

	private final Overlay canvasOverlay = new Overlay() {

		public void render(OverlayGraphics g) {
			XpTrackerPlugin.this.renderCanvas(g);
		}
	};

	@Override
	protected void startUp() {
		int skills = this.ctx.getSkillCount();
		this.tracker = new XpTracker(skills, levelTable(this.ctx));
		this.synced = new boolean[skills];
		this.seen = new boolean[skills];
		this.claimed = false;
		this.account = "";
		this.canvas.clear();
		this.lastSave = this.clock.now();
		this.applySettings();
		if (this.ctx.isLoggedIn()) {
			// Turned on in game: every skill's experience is already in the client, so each one
			// is known now rather than at the next login.
			for (int i = 0; i < skills; i++) {
				this.seen[i] = true;
			}
			this.claim();
		}
		this.addOverlay(this.canvasOverlay);
		this.addPanel("XP Tracker", "trend", this.page());
	}

	@Override
	protected void shutDown() {
		this.saveNow();
		this.canvas.clear();
	}

	/**
	 * The experience it takes to be each level, 1 to 126: the client's own table up to 100 and
	 * the same formula continued past it, which is the Skills page's continuation.
	 */
	static int[] levelTable(jagex2.client.plugin.PluginContext ctx) {
		int[] table = new int[XpTracker.MAX_VIRTUAL_LEVEL + 1];
		for (int level = 1; level <= XpTracker.MAX_VIRTUAL_LEVEL; level++) {
			table[level] = level <= SkillsPlugin.LAST_TABLED_LEVEL
				? ctx.getExperienceForLevel(level)
				: SkillsPlugin.continuedExperience(level);
		}
		return table;
	}

	private void applySettings() {
		XpTracker t = this.tracker;
		if (t == null) {
			return;
		}
		t.prioritizeRecent = this.prioritizeRecent;
		t.wholeSession = RATE_SESSION.equals(this.rateTime);
		t.goalLevel = this.goalLevel >= 2 && this.goalLevel <= XpTracker.MAX_VIRTUAL_LEVEL ? this.goalLevel : 0;
		t.pauseAfterMinutes = Math.max(0, this.pauseSkillAfter);
		t.resetAfterMinutes = Math.max(0, this.resetSkillRateAfter);
		t.pauseOnLogout = this.pauseOnLogout;
		t.hideMaxed = this.hideMaxed;
	}

	// ------------------------------------------------------------------ whose trackers these are

	/**
	 * Works out whose trackers these are, the first moment a name is known after a login.
	 *
	 * The same account picks up where it left off. A different one puts the last account's
	 * trackers away - saved, if saving is on - and starts from that account's own file, as
	 * RuneLite does when the account changes. Skills whose login packet arrived before the name
	 * did are matched to the client's experience now.
	 */
	private void claim() {
		if (this.claimed || this.ctx == null || !this.ctx.isLoggedIn()) {
			return;
		}
		String who = this.ctx.getPlayerName();
		if (who == null || who.length() == 0) {
			return;
		}
		long now = this.clock.now();
		if (!who.equalsIgnoreCase(this.account)) {
			this.saveNow();
			this.tracker.forget();
			this.canvas.clear();
			this.account = who;
			if (this.saveState) {
				this.tracker.load(this.readData(fileFor(who)), now);
			}
		}
		this.claimed = true;
		for (int i = 0; i < this.seen.length; i++) {
			if (this.seen[i] && !this.synced[i]) {
				this.synced[i] = true;
				this.tracker.sync(i, this.ctx.getExperience(i));
			}
		}
	}

	@Subscribe
	public void onStatChanged(StatChanged event) {
		int skill = event.skill;
		if (this.tracker == null || skill < 0 || skill >= this.synced.length) {
			return;
		}
		this.claim();
		if (!this.claimed) {
			this.seen[skill] = true;
			return;
		}
		if (!this.synced[skill]) {
			// The login packet: what the skill is, not what it gained.
			this.synced[skill] = true;
			this.tracker.sync(skill, event.experience);
			return;
		}
		boolean was = this.tracker.state(skill).gained() > 0;
		boolean shown = this.tracker.gain(skill, event.experience, this.clock.now());
		if (!shown && was && this.tracker.state(skill).gained() == 0) {
			// Hidden for being maxed, or started again because the experience went down.
			this.canvas.remove(Integer.valueOf(skill));
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		this.claim();
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		if (this.tracker == null) {
			return;
		}
		this.claim();
		this.applySettings();
		long now = this.clock.now();
		this.tracker.tick(now, this.ctx.isLoggedIn());
		if (now - this.lastSave >= SAVE_EVERY_MS) {
			if (this.tracker.overall().gained() > 0) {
				this.saveNow();
			} else {
				// Nothing to keep yet: no file written once a minute for a session of nothing.
				this.lastSave = now;
			}
		}
	}

	/**
	 * Logging out saves and forgets which skills have been synced - the next login's packets are
	 * the account's experience again, not gains - but keeps the trackers, as RuneLite does. If the
	 * next login is the same account, its boxes are still there.
	 */
	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (event.state != GameStateChanged.LOGIN_SCREEN || this.tracker == null) {
			return;
		}
		this.saveNow();
		this.claimed = false;
		for (int i = 0; i < this.synced.length; i++) {
			this.synced[i] = false;
			this.seen[i] = false;
		}
	}

	/** The file an account's trackers are kept in: a hash of the name, so no name is written down. */
	static String fileFor(String account) {
		String name = account.trim().toLowerCase().replace(' ', '_');
		try {
			java.security.MessageDigest sha = java.security.MessageDigest.getInstance("SHA-256");
			byte[] hash = sha.digest(name.getBytes("UTF-8"));
			StringBuilder out = new StringBuilder("xp-");
			for (int i = 0; i < 8; i++) {
				out.append(String.format("%02x", hash[i] & 0xFF));
			}
			return out.append(".txt").toString();
		} catch (Exception e) {
			return "xp-" + Integer.toHexString(name.hashCode()) + ".txt";
		}
	}

	private void saveNow() {
		long now = this.clock.now();
		this.lastSave = now;
		if (this.tracker != null && this.saveState && this.account.length() > 0) {
			this.writeData(fileFor(this.account), this.tracker.save(now));
		}
	}

	// ------------------------------------------------------------------ what the menus do

	void resetSkill(int skill) {
		this.tracker.reset(skill);
		this.canvas.remove(Integer.valueOf(skill));
	}

	void resetOthers(int skill) {
		this.tracker.resetOthers(skill);
		this.canvas.retainAll(java.util.Collections.singleton(Integer.valueOf(skill)));
	}

	/** RuneLite's resetAndInitState: everything goes, and the saved copy with it. */
	void resetAll() {
		this.tracker.resetAll();
		this.canvas.clear();
		this.saveNow();
	}

	void toggleCanvas(int skill) {
		Integer key = Integer.valueOf(skill);
		if (!this.canvas.remove(key)) {
			this.canvas.add(key);
		}
	}

	/** The skill a box is labelled with, or -1 for the overall box or no skill at all. */
	int skillNamed(String label) {
		if (label == null || this.ctx == null) {
			return -1;
		}
		for (int i = 0; i < this.tracker.skillCount(); i++) {
			if (label.equals(this.skillName(i))) {
				return i;
			}
		}
		return -1;
	}

	String skillName(int skill) {
		return BoostsPlugin.name(this.ctx.getSkillName(skill));
	}

	/**
	 * Attack, defence, strength, hitpoints and ranged: RuneLite leaves the actions off their boxes,
	 * because a hit is not an action anybody counts. Stats.field1504 is the order
	 * (src/main/java/jagex2/client/Stats.java:11), and magic is not among them - a cast is.
	 */
	static boolean isCombat(int skill) {
		return skill >= 0 && skill <= 4;
	}

	static boolean isActions(String label) {
		return LABEL_ACTIONS_LEFT.equals(label) || LABEL_ACTIONS_HOUR.equals(label)
			|| LABEL_ACTIONS_DONE.equals(label);
	}

	/** The word a reading is printed after: RuneLite's XpPanelLabel keys, "TTL" for the time. */
	static String key(String label) {
		return LABEL_TTL.equals(label) ? "TTL" : label;
	}

	/** A reading's value, as RuneLite's XpPanelLabel value functions say it. */
	static String reading(String label, XpTracker.Snapshot s) {
		if (LABEL_HOUR.equals(label)) {
			return XpTracker.quantity(s.xpPerHour);
		}
		if (LABEL_LEFT.equals(label)) {
			return XpTracker.quantity(s.xpLeft);
		}
		if (LABEL_ACTIONS_LEFT.equals(label)) {
			return XpTracker.quantityOrNa(s.actionsLeft);
		}
		if (LABEL_ACTIONS_HOUR.equals(label)) {
			return XpTracker.quantity(s.actionsPerHour);
		}
		if (LABEL_ACTIONS_DONE.equals(label)) {
			return XpTracker.quantity(s.actions);
		}
		if (LABEL_TTL.equals(label)) {
			return XpTracker.time(s.secondsLeft, XpTracker.TIME_SHORT);
		}
		return XpTracker.quantity(s.xpGained);
	}

	/** RuneLite's XpProgressBarLabel. */
	static String barLabel(String choice, XpTracker.Snapshot s) {
		if (BAR_TIME.equals(choice)) {
			return XpTracker.time(s.secondsLeft, XpTracker.TIME_DAYS);
		}
		if (BAR_HOURS.equals(choice)) {
			return XpTracker.time(s.secondsLeft, XpTracker.TIME_HOURS);
		}
		return XpTracker.percent(s.progress);
	}

	/** "Lvl. 40 to Lvl. 41", or "to 200M" once the levels run out, as RuneLite's bar ends say. */
	static String levels(XpTracker.Snapshot s) {
		return "Lvl. " + s.startLevel + " to "
			+ (s.endGoalXp == XpTracker.MAX_XP ? "200M" : "Lvl. " + s.endLevel);
	}

	/**
	 * One reading as a single word for the page's wrapping: the spaces inside it are non-breaking,
	 * so a line ends between readings and never between "XP" and "Gained".
	 */
	static String unbroken(String text) {
		return text.replace(' ', '\u00a0');
	}

	// ------------------------------------------------------------------ the page

	/** The rows: the overall box once anything is gained, then the skills, top first. */
	List<Integer> layOut() {
		List<Integer> out = new ArrayList<Integer>();
		if (this.tracker == null) {
			return out;
		}
		List<Integer> skills = this.tracker.order();
		if (skills.isEmpty() && this.tracker.overall().gained() <= 0) {
			return out;
		}
		out.add(Integer.valueOf(-1));
		out.addAll(skills);
		return out;
	}

	private int rowAt(int index) {
		return index >= 0 && index < this.rows.size() ? this.rows.get(index).intValue() : -2;
	}

	/**
	 * The detail of a skill's box: its four readings and its levels, one to a line. The page's
	 * wrapper breaks at each newline, so the readings line up from box to box as RuneLite's do.
	 */
	String detail(int skill, XpTracker.Snapshot s) {
		StringBuilder out = new StringBuilder();
		String[] chosen = { this.xpPanelLabel1, this.xpPanelLabel2, this.xpPanelLabel3, this.xpPanelLabel4 };
		for (int i = 0; i < chosen.length; i++) {
			if (isCombat(skill) && isActions(chosen[i])) {
				continue;
			}
			out.append(unbroken(key(chosen[i]) + ": " + reading(chosen[i], s))).append('\n');
		}
		return out.append(unbroken(levels(s))).toString();
	}

	/** The words right-clicking a row offers. */
	String[] menuFor(int row) {
		if (row == -1) {
			return new String[] { MENU_RESET_ALL, MENU_RESET_ALL_HOUR, MENU_PAUSE_ALL, MENU_UNPAUSE_ALL };
		}
		return new String[] { MENU_RESET, MENU_RESET_OTHERS, MENU_RESET_HOUR,
			this.tracker.isPaused(row) ? MENU_UNPAUSE : MENU_PAUSE,
			this.canvas.contains(Integer.valueOf(row)) ? MENU_REMOVE_CANVAS : MENU_ADD_CANVAS };
	}

	/** A word chosen on a box's menu: the box it was chosen on, by its label, and the word read. */
	void choose(String label, String word) {
		long now = this.clock.now();
		if (OVERALL.equals(label)) {
			if (MENU_RESET_ALL.equals(word)) {
				this.resetAll();
			} else if (MENU_RESET_ALL_HOUR.equals(word)) {
				this.tracker.resetAllPerHour(now);
			} else if (MENU_PAUSE_ALL.equals(word)) {
				this.tracker.pauseAll(true, now);
			} else if (MENU_UNPAUSE_ALL.equals(word)) {
				this.tracker.pauseAll(false, now);
			}
			return;
		}
		int skill = this.skillNamed(label);
		if (skill < 0) {
			return;
		}
		if (MENU_RESET.equals(word)) {
			this.resetSkill(skill);
		} else if (MENU_RESET_OTHERS.equals(word)) {
			this.resetOthers(skill);
		} else if (MENU_RESET_HOUR.equals(word)) {
			this.tracker.resetPerHour(skill, now);
		} else if (MENU_PAUSE.equals(word)) {
			this.tracker.pause(skill, true, now);
		} else if (MENU_UNPAUSE.equals(word)) {
			this.tracker.pause(skill, false, now);
		} else if (MENU_ADD_CANVAS.equals(word) || MENU_REMOVE_CANVAS.equals(word)) {
			this.toggleCanvas(skill);
		}
	}

	/**
	 * The page. NO SKILL ICON ON A ROW, unlike RuneLite's boxes: a row's words wrap at a fixed
	 * width, and the icon beside them pushed the percentage on the right off the edge of the
	 * sidebar (the preview showed "66.28%" cut to "66.2"). The name says which skill it is; the
	 * boxes on the game screen keep their icons.
	 */
	ConfigList page() {
		return new ConfigList() {

			public int size() {
				XpTrackerPlugin.this.rows = XpTrackerPlugin.this.layOut();
				return XpTrackerPlugin.this.rows.size();
			}

			public String label(int index) {
				int row = XpTrackerPlugin.this.rowAt(index);
				if (row == -2) {
					return null;
				}
				return row == -1 ? OVERALL : XpTrackerPlugin.this.skillName(row);
			}

			public String detail(int index) {
				int row = XpTrackerPlugin.this.rowAt(index);
				long now = XpTrackerPlugin.this.clock.now();
				if (row == -1) {
					XpTracker.Snapshot s = XpTrackerPlugin.this.tracker.overallSnapshot(now);
					return unbroken("Gained: " + XpTracker.quantity(s.xpGained)) + " "
						+ unbroken("Per hour: " + XpTracker.quantity(s.xpPerHour));
				}
				if (row < 0) {
					return null;
				}
				XpTracker.Snapshot s = XpTrackerPlugin.this.tracker.snapshot(row, now);
				return s.compact ? null : XpTrackerPlugin.this.detail(row, s);
			}

			public String value(int index) {
				int row = XpTrackerPlugin.this.rowAt(index);
				if (row < 0) {
					return null;
				}
				XpTracker.Snapshot s = XpTrackerPlugin.this.tracker.snapshot(row, XpTrackerPlugin.this.clock.now());
				// RuneLite dims a paused box's bar and writes "Paused" across it.
				return s.paused ? "Paused" : barLabel(XpTrackerPlugin.this.progressBarLabel, s);
			}

			public int progress(int index) {
				int row = XpTrackerPlugin.this.rowAt(index);
				if (row < 0) {
					return -1;
				}
				double p = XpTrackerPlugin.this.tracker.snapshot(row, XpTrackerPlugin.this.clock.now()).progress;
				return (int) Math.max(0.0, Math.min(100.0, p));
			}

			public boolean removable(int index) {
				return false;
			}

			/** RuneLite folds a box to its bar on a click. */
			public boolean clickable(int index) {
				return XpTrackerPlugin.this.rowAt(index) >= 0;
			}

			public void onClick(int index) {
				int row = XpTrackerPlugin.this.rowAt(index);
				if (row >= 0) {
					XpTracker.State s = XpTrackerPlugin.this.tracker.state(row);
					XpTrackerPlugin.this.tracker.setCompact(row, !s.compact);
				}
			}

			public String[] menu(int index) {
				int row = XpTrackerPlugin.this.rowAt(index);
				return row == -2 ? null : XpTrackerPlugin.this.menuFor(row);
			}

			public void onMenu(ConfigList.Row row, int option) {
				if (row != null && row.menu != null && option >= 0 && option < row.menu.length) {
					XpTrackerPlugin.this.choose(row.label, row.menu[option]);
				}
			}

			public String emptyMessage() {
				return "You have not gained experience yet. Train a skill and its box appears here; "
					+ "right-click a box to reset or pause it.";
			}
		};
	}

	// ------------------------------------------------------------------ the canvas

	/**
	 * RuneLite's skill colours, for the bars on the game screen (its ui/SkillColor). By name,
	 * because the two games number their skills differently past construction.
	 */
	static int colour(String skillName) {
		String[] names = { "attack", "defence", "strength", "hitpoints", "ranged", "prayer", "magic",
			"cooking", "woodcutting", "fletching", "fishing", "firemaking", "crafting", "smithing",
			"mining", "herblore", "agility", "thieving", "slayer", "farming", "runecraft", "hunter",
			"construction" };
		int[] rgb = { 0x9B2007, 0x6277BE, 0x04955A, 0x837E7E, 0x6D9017, 0x9F9323, 0x3250C1,
			0x702386, 0x348C25, 0x038D7D, 0x6A84A4, 0xBD7819, 0x976E4D, 0x6C6B52,
			0x5D8FA7, 0x078509, 0x3A3C89, 0x6C3457, 0x646464, 0x65983F, 0xAA8D1A, 0x5C5941,
			0x82745F };
		for (int i = 0; i < names.length; i++) {
			if (names[i].equals(skillName)) {
				return rgb[i];
			}
		}
		return 0x348C25;
	}

	/** The boxes for the skills added to the canvas, stacked down from the top left. */
	void renderCanvas(OverlayGraphics g) {
		if (this.canvas.isEmpty() || this.tracker == null || this.ctx == null || !this.ctx.isLoggedIn()) {
			return;
		}
		g.setFont(OverlayGraphics.FONT_SMALL);
		long now = this.clock.now();
		int y = CANVAS_Y;
		for (Integer skill : this.canvas) {
			y += this.renderBox(g, CANVAS_X, y, skill.intValue(), now) + 2;
		}
	}

	/**
	 * One skill's box, RuneLite's XpInfoBoxOverlay: the icon, two readings beside it, and a bar
	 * with the levels at its ends. Returns its height.
	 */
	private int renderBox(OverlayGraphics g, int x, int y, int skill, long now) {
		XpTracker.Snapshot s = this.tracker.snapshot(skill, now);
		Sprite icon = this.ctx.getSkillIcon(skill);
		int line = g.lineHeight() + 2;
		int iconW = icon == null ? 0 : icon.width();
		int iconH = icon == null ? 0 : icon.height();
		int textH = line * 2;
		int top = Math.max(iconH, textH);
		int barH = g.lineHeight() + 3;
		int height = 3 + top + 2 + barH + 3;

		g.fillAlpha(x, y, CANVAS_WIDTH, height, 0x000000, 160);
		g.box(x, y, CANVAS_WIDTH, height, 0x5A5A5A);
		if (icon != null) {
			g.sprite(x + 3, y + 3 + (top - iconH) / 2, icon);
		}
		int left = x + 3 + iconW + (iconW > 0 ? 4 : 0);
		int right = x + CANVAS_WIDTH - 4;
		int baseline = y + 3 + (top - textH) / 2 + g.lineHeight();
		g.text(left, baseline, key(this.onScreenTop) + ":", 0xFFFFFF);
		g.textRight(right, baseline, reading(this.onScreenTop, s), 0xFFFFFF);
		g.text(left, baseline + line, key(this.onScreenBottom) + ":", 0xFFFFFF);
		g.textRight(right, baseline + line, reading(this.onScreenBottom, s), 0xFFFFFF);

		int barX = x + 3;
		int barY = y + 3 + top + 2;
		int barW = CANVAS_WIDTH - 6;
		g.fill(barX, barY, barW, barH, 0x3D3831);
		int filled = (int) (barW * Math.max(0.0, Math.min(100.0, s.progress)) / 100.0);
		if (filled > 0) {
			g.fill(barX, barY, filled, barH, s.paused ? 0x505050 : colour(this.ctx.getSkillName(skill)));
		}
		int text = barY + barH - 2;
		g.text(barX + 2, text, String.valueOf(s.startLevel), 0xFFFFFF);
		g.textRight(barX + barW - 2, text, s.endGoalXp == XpTracker.MAX_XP ? "200M" : String.valueOf(s.endLevel), 0xFFFFFF);
		g.textCentred(barX + barW / 2, text, s.paused ? "Paused" : XpTracker.percent(s.progress), 0xFFFFFF);
		return height;
	}
}
