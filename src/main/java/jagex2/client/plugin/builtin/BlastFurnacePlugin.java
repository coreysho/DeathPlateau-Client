package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.SceneLoc;
import jagex2.client.plugin.Sprite;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * RuneLite's Blast Furnace: what is in the machine, the conveyor belt and the bar dispenser marked
 * in the colours that say whether to load ore or take bars, and the Foreman's ten minutes counting
 * down on the info box row.
 *
 * THE MACHINE IS THIS GAME'S OWN (minigames/game_blast_furnace), worked by one player alone: put ore
 * on the belt, coke in the stove, air from the pump, then pedal. Its state is the 2006 machine's
 * twenty-four varbits in six varps (blast_furnace_readings and blast_furnace_1..5), every one of
 * them transmit=yes (_unpack/377/all.varp:1227-1245), so nothing here has to guess.
 *
 * WHAT IS RUNELITE'S. The panel of ores and bars, each its item picture with the count on it, side by
 * side in the top left, only while the belt is in view (BlastFurnaceOverlay over BarsOres). The belt
 * red while bars are pouring and green otherwise; the dispenser green when its bars can be taken -
 * cooled, or glowing with ice gloves on - and red otherwise (BlastFurnaceClickBoxOverlay), both off by
 * default as RuneLite's are. The Foreman's timer: ten minutes from the line he pays you off with,
 * under 60 Smithing only, called "Foreman Fee".
 *
 * WHAT IS CHANGED OR LEFT OUT.
 * <ul>
 * <li>THE COFFER. There is none here: the Foreman takes 2,500 coins for ten minutes, straight from
 *     your pack (blast_furnace.rs2:101-116), so RuneLite's coffer panel and "Show coffer time
 *     remaining" have nothing to show and are not here. The Foreman's timer is the whole of it.</li>
 * <li>THE TIMER counts the server's own clock - a queue of 1,000 ticks - rather than ten wall-clock
 *     minutes, starts again if you pay again, ends on "Your time on the blast furnace has run out.",
 *     and goes when you log out, because a queue does not outlive a logout on this server.</li>
 * <li>THE BARS NOTICE, which RuneLite's plugin does not have: a desktop notification as bars come
 *     out of the pot, in the dispenser's own words. A switch of its own.</li>
 * <li>Its ores are this game's ten, with no lead, nickel or other later metals, and with perfect
 *     gold, which the 2006 machine has. The icon on the timer is coins: RuneLite's certificate is
 *     not an item here.</li>
 * </ul>
 */
@PluginDescriptor(
	name = "Blast furnace",
	description = "Shows what is in the Blast Furnace, marks the belt and the dispenser, and times the Foreman's fee",
	key = "blast-furnace",
	apiLevel = 17
)
public final class BlastFurnacePlugin extends Plugin {

	// ------------------------------------------------------------------ the content

	/** blast_furnace_conveyer_belt_clickable (pack/loc.pack:9101), op1=Put-ore-on. */
	static final int CONVEYOR_BELT = 9100;
	/** blast_furnace_dispenser (loc.pack:9093), the multiloc on blast_furnace_bars_hot. */
	static final int BAR_DISPENSER = 9092;

	/**
	 * blast_furnace_bars_hot (pack/varbit.pack:937): 0 empty, 1 pouring, 2 glowing hot, 3 cooled
	 * (game_blast_furnace/configs/blast_furnace.constant, ^bf_bars_*).
	 */
	static final int VARBIT_DISPENSER = 936;
	static final int DISPENSER_POURING = 1;
	static final int DISPENSER_HOT = 2;
	static final int DISPENSER_COOLED = 3;

	/** ice_gloves (pack/obj.pack:1581): a glowing bar can be lifted in them (blast_furnace.rs2:466). */
	static final int ICE_GLOVES = 1580;

	/** coins (obj.pack:996), the timer's picture. */
	static final int COINS = 995;

	/**
	 * The ores and bars, RuneLite's BarsOres order, each with the varbit that counts it
	 * (pack/varbit.pack:942-960) and its obj (pack/obj.pack). Perfect gold, which the 2006 machine
	 * has and RuneLite's does not, follows gold.
	 */
	static final int[] ITEM_VARBIT = {
		959, // blast_furnace_copper_ore
		950, // blast_furnace_tin_ore
		951, // blast_furnace_iron_ore
		949, // blast_furnace_coal
		952, // blast_furnace_mithril_ore
		953, // blast_furnace_adamantite_ore
		954, // blast_furnace_runite_ore
		956, // blast_furnace_silver_ore
		955, // blast_furnace_gold_ore
		957, // blast_furnace_perfect_gold_ore
		941, // blast_furnace_bronze_bars
		942, // blast_furnace_iron_bars
		943, // blast_furnace_steel_bars
		944, // blast_furnace_mithril_bars
		945, // blast_furnace_adamantite_bars
		946, // blast_furnace_runite_bars
		948, // blast_furnace_silver_bars
		947, // blast_furnace_gold_bars
		958, // blast_furnace_perfect_gold_bars
	};

	static final int[] ITEM_OBJ = {
		436, // copper_ore
		438, // tin_ore
		440, // iron_ore
		453, // coal
		447, // mithril_ore
		449, // adamantite_ore
		451, // runite_ore
		442, // silver_ore
		444, // gold_ore
		446, // perfect_gold_ore
		2349, // bronze_bar
		2351, // iron_bar
		2353, // steel_bar
		2359, // mithril_bar
		2361, // adamantite_bar
		2363, // runite_bar
		2355, // silver_bar
		2357, // gold_bar
		2365, // perfect_gold_bar
	};

	/** A name for a picture the cache cannot give, so the panel still says something. */
	static final String[] ITEM_LABEL = {
		"Copper", "Tin", "Iron ore", "Coal", "Mithril ore", "Adamant ore", "Rune ore", "Silver ore",
		"Gold ore", "Perfect ore", "Bronze", "Iron", "Steel", "Mithril", "Adamant", "Rune", "Silver",
		"Gold", "Perfect gold"
	};

	/** The Foreman's chat lines: npcchat1..4 (pack/interface.pack:4303-4321), one to four lines. */
	static final int[] NPCCHAT = { 4882, 4887, 4893, 4900 };

	/** blast_furnace_instructor's name= (_unpack/377/all.npc:56915). */
	static final String FOREMAN = "Blast Furnace Foreman";

	/** What he says once you have paid (game_blast_furnace/scripts/blast_furnace.rs2:116). */
	static final String PAID_LINE = "Ten minutes of it, then. Mind the gauge.";

	/** And when the time is up (blast_furnace.rs2:121). */
	static final String EXPIRED_LINE = "Your time on the blast furnace has run out.";

	/** ^bf_free_level (blast_furnace.constant): no fee from here. */
	static final int FREE_LEVEL = 60;

	/** queue(bf_paid, calc(^bf_fee_minutes * 100), 0) (blast_furnace.rs2:115): ten minutes of ticks. */
	static final int FEE_TICKS = 1000;

	/** RuneLite's ForemanTimer tooltip. */
	static final String TIMER_NAME = "Foreman Fee";

	/** The dispenser's own words for its two full states (_unpack/377/all.loc, the dispenser's children). */
	static final String HOT_NOTICE = "The bars are glowing hot!";
	static final String READY_NOTICE = "Your bars are ready to take.";

	/** RuneLite's Color.RED and Color.GREEN, and the clickbox's fill alpha. */
	static final int RED = 0xFF0000;
	static final int GREEN = 0x00FF00;
	static final int FILL_ALPHA = 20;

	/** Top left, as RuneLite's, and under the info box row (InfoBoxOverlay: y 6, 35 high) so the fee box does not sit on it. */
	static final int X = 6;
	static final int Y = 46;

	// ------------------------------------------------------------------ RuneLite's settings

	@ConfigItem(keyName = "showConveyorBelt", name = "Show conveyor belt clickbox",
		description = "Configures whether or not the clickbox for the conveyor belt is displayed")
	public boolean showConveyorBelt = false;

	@ConfigItem(keyName = "showBarDispenser", name = "Show bar dispenser clickbox",
		description = "Configures whether or not the clickbox for the bar dispenser is displayed")
	public boolean showBarDispenser = false;

	// ------------------------------------------------------------------ this game's addition

	@ConfigItem(keyName = "barsNotification", name = "Notify when bars are ready",
		description = "A notification as bars come out of the pot into the dispenser")
	public boolean barsNotification = true;

	// ------------------------------------------------------------------ state

	private List<SceneLoc> found;

	private InfoBox timer;
	/** Ticks left on the Foreman's fee, 0 for none. */
	int feeTicks;
	/** Whether his paid line was on screen last tick, so a line left open does not restart it. */
	private boolean paidShowing;

	/** The dispenser's state last tick, -1 before one is known. */
	int lastDispenser = -1;

	/** The last notification sent, for the test. */
	String lastNotified;

	private static final int SMITHING_UNRESOLVED = -2;
	private int smithingSkill = SMITHING_UNRESOLVED;

	protected void startUp() {
		this.found = null;
		this.timer = null;
		this.feeTicks = 0;
		this.paidShowing = false;
		this.lastDispenser = -1;
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public boolean movable() {
				return false;
			}

			public void render(OverlayGraphics g) {
				BlastFurnacePlugin.this.drawBoxes(g);
			}
		});
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				BlastFurnacePlugin.this.drawPanel(g);
			}
		});
	}

	protected void shutDown() {
		this.stopTimer();
		this.found = null;
	}

	// ------------------------------------------------------------------ events

	@Subscribe
	public void onGameTick(GameTick event) {
		if (!this.ctx.isLoggedIn()) {
			this.found = null;
			return;
		}
		this.found = this.ctx.findLocs(new int[] { CONVEYOR_BELT, BAR_DISPENSER });
		this.watchForeman();
		if (this.feeTicks > 0) {
			this.feeTicks--;
			if (this.feeTicks == 0) {
				this.stopTimer();
			}
		}
		this.showTimer();
		this.watchDispenser();
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (event.type == 0 && event.message != null && ChatMatcher.strip(event.message).trim().equals(EXPIRED_LINE)) {
			this.stopTimer();
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (event.state == GameStateChanged.LOGIN_SCREEN) {
			// bf_paid is a queue, and a queue is not saved with the player (Player.save)
			this.stopTimer();
			this.lastDispenser = -1;
			this.paidShowing = false;
			this.found = null;
		}
	}

	// ------------------------------------------------------------------ the Foreman

	/** What the npc chat box says, its lines joined by spaces, or null when none is open. */
	String foremanSays() {
		int open = this.ctx.getChatInterfaceId();
		for (int i = 0; i < NPCCHAT.length; i++) {
			if (NPCCHAT[i] != open) {
				continue;
			}
			if (!FOREMAN.equals(ChatMatcher.strip(this.ctx.getInterfaceText(open + 2)).trim())) {
				return null;
			}
			StringBuilder said = new StringBuilder();
			for (int line = 0; line <= i; line++) {
				if (line > 0) {
					said.append(' ');
				}
				said.append(ChatMatcher.strip(this.ctx.getInterfaceText(open + 3 + line)).trim());
			}
			return said.toString();
		}
		return null;
	}

	/** Starts the ten minutes the tick his paid line appears, as RuneLite does under 60 Smithing. */
	void watchForeman() {
		boolean showing = PAID_LINE.equals(this.foremanSays());
		if (showing && !this.paidShowing && this.smithingLevel() < FREE_LEVEL) {
			this.feeTicks = FEE_TICKS;
		}
		this.paidShowing = showing;
	}

	int smithingLevel() {
		if (this.smithingSkill == SMITHING_UNRESOLVED) {
			this.smithingSkill = -1;
			for (int skill = 0; skill < this.ctx.getSkillCount(); skill++) {
				if ("smithing".equalsIgnoreCase(this.ctx.getSkillName(skill))) {
					this.smithingSkill = skill;
					break;
				}
			}
		}
		// No Smithing at all: nothing is free, so the timer runs.
		return this.smithingSkill < 0 ? 0 : this.ctx.getBaseLevel(this.smithingSkill);
	}

	private void showTimer() {
		if (this.feeTicks <= 0) {
			return;
		}
		if (this.timer == null) {
			this.timer = new InfoBox(TIMER_NAME).setObjIcon(COINS).setLabel("Fee");
			this.addInfoBox(this.timer);
		}
		String left = EffectTimers.text(this.feeTicks * 600L);
		this.timer.setText(left);
		this.timer.setTooltip(TIMER_NAME + "|" + left + " left");
	}

	void stopTimer() {
		this.feeTicks = 0;
		if (this.timer != null) {
			this.removeInfoBox(this.timer);
			this.timer = null;
		}
	}

	InfoBox timer() {
		return this.timer;
	}

	// ------------------------------------------------------------------ the dispenser

	boolean wearingIceGloves() {
		return this.ctx.countWornObj(ICE_GLOVES) > 0;
	}

	/** Whether bars in this state can be taken: cooled, or glowing with ice gloves on. */
	static boolean takeable(int state, boolean iceGloves) {
		return state == DISPENSER_COOLED || (state == DISPENSER_HOT && iceGloves);
	}

	/** RuneLite's belt: red while bars are pouring, green otherwise. */
	static int beltColour(int state) {
		return state == DISPENSER_POURING ? RED : GREEN;
	}

	/** RuneLite's dispenser: green when the bars can be taken, red otherwise. */
	static int dispenserColour(int state, boolean iceGloves) {
		return takeable(state, iceGloves) ? GREEN : RED;
	}

	/**
	 * The notice as bars come out of the pot - into the hot or cooled state from an empty or pouring
	 * one - and not when you cool them yourself. Null when there is nothing to say.
	 */
	static String barsNotice(int before, int now, boolean iceGloves) {
		if (before < 0 || before >= DISPENSER_HOT || now < DISPENSER_HOT) {
			return null;
		}
		return takeable(now, iceGloves) ? READY_NOTICE : HOT_NOTICE;
	}

	void watchDispenser() {
		int now = this.ctx.getVarbit(VARBIT_DISPENSER);
		String notice = barsNotice(this.lastDispenser, now, this.wearingIceGloves());
		this.lastDispenser = now;
		if (notice != null && this.barsNotification) {
			this.lastNotified = notice;
			this.ctx.notifyDesktop("Blast furnace", notice);
		}
	}

	// ------------------------------------------------------------------ drawing

	/** Whether the belt is in the scene, which is when RuneLite shows the panel at all. */
	boolean beltInView() {
		List<SceneLoc> locs = this.found;
		if (locs == null) {
			return false;
		}
		for (int i = 0; i < locs.size(); i++) {
			if (locs.get(i).id == CONVEYOR_BELT) {
				return true;
			}
		}
		return false;
	}

	/** The panel's entries, as {index into ITEM_*, count}, for what is in the machine now. */
	List<int[]> contents() {
		List<int[]> out = new ArrayList<int[]>();
		for (int i = 0; i < ITEM_VARBIT.length; i++) {
			int amount = this.ctx.getVarbit(ITEM_VARBIT[i]);
			if (amount > 0) {
				out.add(new int[] { i, amount });
			}
		}
		return out;
	}

	private void drawPanel(OverlayGraphics g) {
		if (!this.ctx.isLoggedIn() || !this.beltInView()) {
			return;
		}
		List<int[]> items = this.contents();
		if (items.isEmpty()) {
			return;
		}
		g.setFont(OverlayGraphics.FONT_SMALL);
		int pad = 4;
		int gap = 2;
		int width = pad * 2 - gap;
		Sprite[] icons = new Sprite[items.size()];
		int[] widths = new int[items.size()];
		for (int i = 0; i < items.size(); i++) {
			int[] item = items.get(i);
			icons[i] = this.ctx.getObjIcon(ITEM_OBJ[item[0]], item[1]);
			widths[i] = icons[i] != null ? 32 : Math.max(32, g.textWidth(ITEM_LABEL[item[0]]) + 4);
			width += widths[i] + gap;
		}
		int height = 32 + pad * 2;
		g.fillAlpha(X, Y, width, height, 0x000000, 160);
		g.box(X, Y, width, height, 0x5A5A5A);
		int x = X + pad;
		for (int i = 0; i < items.size(); i++) {
			int[] item = items.get(i);
			if (icons[i] != null) {
				// The count is part of the picture, as RuneLite's stackable image is.
				g.sprite(x, Y + pad, icons[i]);
			} else {
				g.textCentred(x + widths[i] / 2, Y + pad + 13, ITEM_LABEL[item[0]], 0xFFFFFF);
				g.textCentred(x + widths[i] / 2, Y + pad + 27, String.valueOf(item[1]), 0xFFFF00);
			}
			x += widths[i] + gap;
		}
	}

	private void drawBoxes(OverlayGraphics g) {
		List<SceneLoc> locs = this.found;
		if (locs == null || !this.ctx.isLoggedIn()) {
			return;
		}
		int state = this.ctx.getVarbit(VARBIT_DISPENSER);
		boolean gloves = this.wearingIceGloves();
		for (int i = 0; i < locs.size(); i++) {
			SceneLoc loc = locs.get(i);
			int colour;
			if (loc.id == CONVEYOR_BELT && this.showConveyorBelt) {
				colour = beltColour(state);
			} else if (loc.id == BAR_DISPENSER && this.showBarDispenser) {
				colour = dispenserColour(state, gloves);
			} else {
				continue;
			}
			for (int dx = 0; dx < loc.width; dx++) {
				for (int dz = 0; dz < loc.length; dz++) {
					TileIndicatorsPlugin.fillTile(this.ctx, g, loc.sceneTileX + dx, loc.sceneTileZ + dz, colour, FILL_ALPHA);
					TileIndicatorsPlugin.outlineTile(this.ctx, g, loc.sceneTileX + dx, loc.sceneTileZ + dz, colour);
				}
			}
		}
	}

	List<SceneLoc> found() {
		return this.found;
	}
}
