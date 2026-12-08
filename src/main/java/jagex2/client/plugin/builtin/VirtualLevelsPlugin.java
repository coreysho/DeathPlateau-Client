package jagex2.client.plugin.builtin;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;
import jagex2.client.plugin.event.StatChanged;

/**
 * Levels past 99 on the skills tab, worked out from your experience: a 99 with 25M experience reads
 * 105, its hover says when 106 is, and the total level counts the 105. RuneLite's Virtual Levels.
 *
 * WHAT IS RUNELITE'S. The plugin answers the three numbers RuneLite's answers - a skill's level as
 * the tab shows it ("skillTabBaseLevel"), the level the tab treats as the top ("skillTabMaxLevel",
 * 126, which is what lets the hover keep saying "Next level at" past 99) and the total
 * ("skillTabTotalLevel", only with "Virtual total level" on, as RuneLite's one setting). Off by
 * default, as RuneLite's is: it changes a number everybody knows the meaning of.
 *
 * HOW IT REACHES THE TAB. This tab is 377's interface, drawn by client-script ops rather than
 * RuneLite's clientscripts, so the client asks {@link Plugin#skillTabValue} where those ops read a
 * base level, the next level's experience and the total, and where a skill's "below 99" test reads
 * its 99 - for the interface on the skills tab only. A quest, a level-up box or anything that gates
 * on a level still sees the real one.
 *
 * WHAT IS ADDED. A chat line when your experience passes a level past 99 ("Virtual level-up
 * messages", on): the game says nothing at 100, and RuneLite's plugin says nothing either. It is a
 * game message on this screen only, worded so it is never taken for the server's own level-up line
 * - which the Screenshot plugin and the chat commands both read.
 */
@PluginDescriptor(
	name = "Virtual levels",
	description = "Shows virtual levels (beyond 99) and virtual skill total on the skills tab",
	key = "virtual-levels",
	apiLevel = 26
)
public final class VirtualLevelsPlugin extends Plugin {

	/** The game's top level. */
	static final int MAX_REAL_LEVEL = 99;

	/** RuneLite's Experience.MAX_VIRT_LEVEL: 200M experience is level 126. */
	static final int MAX_VIRTUAL_LEVEL = 126;

	@ConfigItem(keyName = "virtualTotalLevel", name = "Virtual total level",
		description = "Count virtual levels towards total level.")
	public boolean virtualTotalLevel = true;

	@ConfigItem(keyName = "virtualLevelUpMessages", name = "Virtual level-up messages",
		description = "A chat message when your experience reaches a level past 99.")
	public boolean virtualLevelUpMessages = true;

	/** levelXp[n] is the experience it takes to BE level n, 1 to 126; built at start-up. */
	private int[] levelXp;

	/** Each skill's virtual level as last seen, 0 before the login's stats have arrived. */
	private int[] seen;

	/** The settings as the tab was last drawn with, so a change repaints it. */
	private boolean drawnTotal;

	@Override
	protected void startUp() {
		this.levelXp = XpTrackerPlugin.levelTable(this.ctx);
		this.seen = new int[this.ctx.getSkillCount()];
		if (this.ctx.isLoggedIn()) {
			for (int skill = 0; skill < this.seen.length; skill++) {
				this.seen[skill] = this.level(this.ctx.getExperience(skill));
			}
		}
		this.drawnTotal = this.virtualTotalLevel;
		// RuneLite's simulateSkillChange: the tab is drawn into the cached sidebar, so it is painted
		// again with the plugin's numbers - and, in shutDown, without them.
		this.ctx.requestSidebarRedraw();
	}

	@Override
	protected void shutDown() {
		this.ctx.requestSidebarRedraw();
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (this.drawnTotal != this.virtualTotalLevel) {
			this.drawnTotal = this.virtualTotalLevel;
			this.ctx.requestSidebarRedraw();
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (event.state == GameStateChanged.LOGIN_SCREEN && this.seen != null) {
			// The next login's stats are what the account has, not levels it just reached.
			java.util.Arrays.fill(this.seen, 0);
		}
	}

	/**
	 * A level past 99 reached, said in the chat. The login's stats (gained 0) only set what is known;
	 * a level-only change (a boost or a drain) never moves the experience, so it never says anything.
	 */
	@Subscribe
	public void onStatChanged(StatChanged event) {
		if (this.seen == null || event.skill < 0 || event.skill >= this.seen.length) {
			return;
		}
		int now = this.level(event.experience);
		int was = this.seen[event.skill];
		this.seen[event.skill] = now;
		if (event.gained <= 0 || was == 0 || now <= was || now <= MAX_REAL_LEVEL) {
			return;
		}
		if (this.virtualLevelUpMessages) {
			this.ctx.addChatMessage(levelUpMessage(BoostsPlugin.name(this.ctx.getSkillName(event.skill)), now));
		}
		// The tab shows the new level too, rather than when something else repaints it.
		this.ctx.requestSidebarRedraw();
	}

	/** "Congratulations, your Attack has reached virtual level 100." */
	static String levelUpMessage(String skill, int level) {
		return "Congratulations, your " + skill + " has reached virtual level " + level + ".";
	}

	// ------------------------------------------------------------------ the tab's three numbers

	@Override
	protected int skillTabValue(int what, int skill, int value) {
		if (this.levelXp == null) {
			return value;
		}
		if (what == SKILL_TAB_MAX_LEVEL) {
			return MAX_VIRTUAL_LEVEL;
		}
		if (what == SKILL_TAB_LEVEL) {
			if (skill < 0 || skill >= this.ctx.getSkillCount()) {
				return value;
			}
			return shownLevel(value, this.level(this.ctx.getExperience(skill)));
		}
		if (what == SKILL_TAB_TOTAL && this.virtualTotalLevel) {
			return this.virtualTotal(value);
		}
		return value;
	}

	/**
	 * A skill's level on the tab: the virtual one, but never below what the server says it is - the
	 * server's level is the game's, and a level from experience only ever adds to it past 99.
	 */
	static int shownLevel(int base, int virtual) {
		return virtual > base ? virtual : base;
	}

	/**
	 * The total with every skill's virtual level in it. Built from the client's own total - the levels
	 * past 99 added to it - so the skills it counts are the client's (op 9's enabled slots), with no
	 * second list here to disagree about Construction or Hunter.
	 */
	int virtualTotal(int total) {
		int extra = 0;
		for (int skill = 0; skill < this.ctx.getSkillCount(); skill++) {
			int base = this.ctx.getBaseLevel(skill);
			if (base < MAX_REAL_LEVEL || !counted(this.ctx.getSkillName(skill))) {
				continue;
			}
			extra += shownLevel(base, this.level(this.ctx.getExperience(skill))) - base;
		}
		return total + extra;
	}

	/** Whether a skill slot is a real one: the client calls the two spare slots "-unused-". */
	static boolean counted(String name) {
		return name != null && name.length() > 0 && name.charAt(0) != '-';
	}

	/** The level an amount of experience is, 1 to 126. RuneLite's Experience.getLevelForXp. */
	int level(int experience) {
		return levelFor(this.levelXp, experience);
	}

	static int levelFor(int[] levelXp, int experience) {
		int level = 1;
		for (int next = 2; next <= MAX_VIRTUAL_LEVEL && next < levelXp.length; next++) {
			if (experience < levelXp[next]) {
				break;
			}
			level = next;
		}
		return level;
	}
}
