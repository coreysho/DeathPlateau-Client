package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.ConfigList;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * The Duel Arena: the duel's rules set out plainly on the confirm screen, a warning when the stake
 * or the rules change after you accepted them, and your duels won and lost.
 *
 * WHAT IS TAKEN FROM RUNELITE. RuneLite's Duel Arena helpers - the rules restated over the confirm
 * screen with the dangerous ones picked out, a loud warning when the other side changes the stake
 * after you accepted, and a win/loss count kept per account.
 *
 * WHAT IS DIFFERENT. Old School's confirm screen and rule set are not this game's. The rules here
 * are the eleven tick boxes the 2006 first screen has (DuelArenaRules), named in its own words;
 * there are no worn-slot restrictions to list because nothing in the content sets them. The
 * win/loss count reads the content's own result lines (DuelRecord), and since the game says
 * nothing when you forfeit, a forfeit is recognised from the trapdoor's question.
 *
 * Nothing about either player's health or prayer is shown, before or during a fight.
 */
@PluginDescriptor(
	name = "Duel Arena",
	description = "The duel's rules on the confirm screen, a warning when the stake changes, and your wins and losses",
	key = "duel-arena",
	apiLevel = 15
)
public final class DuelArenaPlugin extends Plugin {

	@ConfigItem(keyName = "showRules", name = "Show the rules",
		description = "Set out on the confirm screen")
	public boolean showRules = true;

	@ConfigItem(keyName = "warnChanges", name = "Warn when the stake changes",
		description = "After you accepted: their stake or a rule")
	public boolean warnChanges = true;

	@ConfigItem(keyName = "notifyChanges", name = "Notify when the stake changes",
		description = "A chat line, and a desktop notice if the game is not in front")
	public boolean notifyChanges = true;

	@ConfigItem(keyName = "showRecord", name = "Show wins and losses",
		description = "In a box while you are at the arena")
	public boolean showRecord = true;

	@ConfigItem(keyName = "font", name = "Text size", choices = {
		OverlayGraphics.FONT_CHOICE_SMALL,
		OverlayGraphics.FONT_CHOICE_NORMAL,
		OverlayGraphics.FONT_CHOICE_BOLD
	})
	public String font = OverlayGraphics.FONT_CHOICE_SMALL;

	static final int CHAT_GAME = 0;

	static final String RULES_TITLE = "Duel rules";
	static final String NO_RULES = "No rules: normal combat";
	static final String WORN_OFF = "Some worn items will be taken off.";
	static final String WARNING_TITLE = "The stake changed after you accepted!";
	static final String NOTICE = "The duel stake changed after you accepted it.";
	static final String RECORD_TITLE = "Duel Arena";

	static final int TEXT = 0xFFFFFF;
	static final int TRAP = 0xFF3030;
	static final int RULE = 0xFFD37A;
	static final int ALLOWED = 0x80FF80;
	static final int WARNING = 0xFF3030;

	/** Where the rules sit when the confirm screen's own heading cannot be found. */
	static final int RULES_X = 262;
	static final int RULES_Y = 52;

	final DuelStakeWatch watch = new DuelStakeWatch();
	final DuelRecord record = new DuelRecord();

	/** Whose record is loaded, "" before a name is known. */
	String account = "";

	/** How many change notices this plugin has given, for the test to count. */
	int notices;

	@Override
	protected void startUp() {
		this.account = "";
		this.record.reset();
		this.watch.changes.clear();
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				DuelArenaPlugin.this.drawRules(g);
			}
		});
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				DuelArenaPlugin.this.drawWarning(g);
			}
		});
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				DuelArenaPlugin.this.drawRecord(g);
			}
		});
		this.addConfigList("Duel record", new ConfigList() {

			public int size() {
				return 1;
			}

			public String label(int i) {
				return recordLine(DuelArenaPlugin.this.record);
			}

			public String detail(int i) {
				return DuelArenaPlugin.this.record.last;
			}

			public String action(int i) {
				return "Reset";
			}

			public void onAction(int i) {
				DuelArenaPlugin.this.record.reset();
				DuelArenaPlugin.this.save();
			}
		});
	}

	@Override
	protected void shutDown() {
		this.save();
		this.account = "";
		this.record.reset();
		this.watch.changes.clear();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (event.state == GameStateChanged.LOGIN_SCREEN) {
			this.save();
			this.account = "";
			this.record.reset();
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (this.ctx == null || !this.ctx.isLoggedIn()) {
			return;
		}
		this.claimAccount();
		int open = this.ctx.getOpenInterfaceId();
		boolean select = open == DuelArenaRules.SELECT;
		boolean confirm = open == DuelArenaRules.CONFIRM;
		if (select) {
			String with = ChatMatcher.strip(this.ctx.getInterfaceText(DuelArenaRules.SELECT_OTHERPLAYER)).trim();
			if (with.startsWith(DuelArenaRules.DUELING_WITH)) {
				this.record.opponent = with.substring(DuelArenaRules.DUELING_WITH.length()).trim();
			}
		}
		DuelStakeWatch.Offer now = DuelStakeWatch.Offer.of(this.ctx.getInvSlots(DuelArenaRules.SELECT_OTHERINV),
			this.ctx.getInvCounts(DuelArenaRules.SELECT_OTHERINV), this.ctx.getVarp(DuelArenaRules.VARP_OPTIONS));
		String status = ChatMatcher.strip(this.ctx.getInterfaceText(DuelArenaRules.SELECT_STATUS)).trim();
		boolean changed = this.watch.tick(select, confirm, status, now, new DuelStakeWatch.Names() {

			public String name(int objId) {
				return nameOr(DuelArenaPlugin.this.ctx.getObjName(objId), objId);
			}
		});
		if (changed && this.warnChanges && this.notifyChanges) {
			this.notices++;
			this.ctx.notify(NOTICE);
		}

		boolean asked = this.ctx.getChatInterfaceId() == DuelArenaRules.MULTI2
			&& DuelArenaRules.FORFEIT_QUESTION.equals(
				ChatMatcher.strip(this.ctx.getInterfaceText(DuelArenaRules.MULTI2_HEADER)).trim());
		if (this.record.tick(DuelArenaRules.inFight(this.ctx.getWorldX(), this.ctx.getWorldZ(), this.ctx.getPlane()),
				asked)) {
			this.save();
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (event.type != CHAT_GAME) {
			return;
		}
		if (this.record.chat(ChatMatcher.strip(event.message).trim())) {
			this.save();
		}
	}

	/** The first moment a name is known, that account's record comes back. */
	void claimAccount() {
		if (this.account.length() > 0) {
			return;
		}
		String who = this.ctx.getPlayerName();
		if (who == null || who.length() == 0) {
			return;
		}
		this.account = who;
		int wins = this.record.wins;
		int losses = this.record.losses;
		String last = this.record.last;
		this.record.load(this.readData(fileFor(who)));
		// a duel settled before the name was known is added to what was saved
		this.record.wins += wins;
		this.record.losses += losses;
		if (last.length() > 0) {
			this.record.last = last;
		}
	}

	void save() {
		if (this.account.length() > 0) {
			this.writeData(fileFor(this.account), this.record.save());
		}
	}

	/** An item's name, or "Item <id>" while its config has not been read: never an empty line. */
	static String nameOr(String name, int objId) {
		return name == null || name.trim().length() == 0 ? "Item " + objId : name;
	}

	/** duels-<account>.txt, made safe the way the loot tracker's file is. */
	static String fileFor(String account) {
		return "duels-" + LootTrackerPlugin.fileFor(account).substring("loot-".length());
	}

	static String recordLine(DuelRecord record) {
		return "Wins: " + record.wins + "   Losses: " + record.losses;
	}

	// ------------------------------------------------------------------ what is drawn

	/** The confirm screen's box: the rules, one a line, then what you may fight with. */
	static List<String> ruleLines(int options, List<Integer> colours) {
		List<String> out = new ArrayList<String>();
		List<Integer> active = DuelArenaRules.active(options);
		if (active.isEmpty() && !DuelArenaRules.takesOffWorn(options)) {
			add(out, colours, NO_RULES, ALLOWED);
			return out;
		}
		for (int bit : active) {
			add(out, colours, DuelArenaRules.label(bit), DuelArenaRules.isTrap(bit) ? TRAP : RULE);
		}
		if (DuelArenaRules.takesOffWorn(options)) {
			add(out, colours, WORN_OFF, RULE);
		}
		add(out, colours, DuelArenaRules.fightWith(options), ALLOWED);
		return out;
	}

	private static void add(List<String> lines, List<Integer> colours, String line, int colour) {
		lines.add(line);
		if (colours != null) {
			colours.add(colour);
		}
	}

	static int[] rgb(List<Integer> colours) {
		int[] out = new int[colours.size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = colours.get(i);
		}
		return out;
	}

	private boolean shown() {
		return this.ctx != null && this.ctx.isLoggedIn();
	}

	private void drawRules(OverlayGraphics g) {
		if (!this.showRules || !this.shown() || this.ctx.getOpenInterfaceId() != DuelArenaRules.CONFIRM) {
			return;
		}
		List<Integer> colours = new ArrayList<Integer>();
		List<String> lines = ruleLines(this.ctx.getVarp(DuelArenaRules.VARP_OPTIONS), colours);
		int x = RULES_X;
		int y = RULES_Y;
		int[] at = this.ctx.getComponentBounds(DuelArenaRules.CONFIRM_BEFORE_HEADING);
		if (at != null) {
			x = at[0];
			y = at[1];
		}
		g.setFont(OverlayGraphics.fontFor(this.font));
		MinigameBox.draw(g, x, y, RULES_TITLE, TEXT, lines.toArray(new String[0]), rgb(colours));
	}

	private void drawWarning(OverlayGraphics g) {
		if (!this.warnChanges || !this.shown() || !this.watch.warning()) {
			return;
		}
		int open = this.ctx.getOpenInterfaceId();
		if (open != DuelArenaRules.SELECT && open != DuelArenaRules.CONFIRM) {
			return;
		}
		String[] lines = this.watch.changes.toArray(new String[0]);
		int[] colours = new int[lines.length];
		java.util.Arrays.fill(colours, TEXT);
		g.setFont(OverlayGraphics.FONT_BOLD);
		int width = MinigameBox.size(g, WARNING_TITLE, lines)[0];
		MinigameBox.draw(g, (g.width() - width) / 2, 4, WARNING_TITLE, WARNING, lines, colours);
	}

	private void drawRecord(OverlayGraphics g) {
		if (!this.showRecord || !this.shown() || this.ctx.getOpenInterfaceId() != -1
			|| !DuelArenaRules.inArena(this.ctx.getWorldX(), this.ctx.getWorldZ(), this.ctx.getPlane())) {
			return;
		}
		String[] lines = this.record.last.length() > 0
			? new String[] { recordLine(this.record), "Last: " + this.record.last }
			: new String[] { recordLine(this.record) };
		g.setFont(OverlayGraphics.fontFor(this.font));
		MinigameBox.draw(g, 6, 24, RECORD_TITLE, TEXT, lines, null);
	}
}
