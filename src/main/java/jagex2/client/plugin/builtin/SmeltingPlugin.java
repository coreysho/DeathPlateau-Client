package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * RuneLite's Smelting plugin: a session box saying "Smelting" or "NOT smelting", the bars smelted
 * and cannonballs made this session, and smithing actions an hour.
 *
 * COUNTED FROM THE GAME'S OWN LINES, which here are RuneLite's own. Every bar a furnace makes ends
 * on its smelting.struct row's productmessage, and every one of them starts "You retrieve a bar of"
 * (silver and gold add " from the furnace"; the Elemental Workshop's bar says it too,
 * quest_elemental_workshop.rs2). A failed iron bar says "The ore is too impure..." and no retrieve
 * line, so it is not counted - nor is it by RuneLite.
 *
 * CANNONBALLS ARE TWO LINES. cannonballs.rs2 says how many the mould made - "The molten metal cools
 * slowly to form 4 cannonballs." (8 from the double mould) - and then "You remove the cannonballs
 * from the mould.", which is when the balls and the experience are given. The count is taken from
 * the first and added on the second, as RuneLite does.
 *
 * NOT COUNTED, AS IN RUNELITE: the blast furnace (its pot says "The pot pours 5 iron bars into the
 * dispenser", never "You retrieve") and Superheat Item, which sends no line at all.
 *
 * ACTIONS are what RuneLite's xp tracker counts for Smithing here: one per experience drop, so a bar
 * is one and a pour of the mould is one, whichever mould. The rate is over the session, to now.
 *
 * "SMELTING" IS THE ANIMATION - the furnace (human_furnace, 899) or the pour (human_pickupfloor,
 * 827), RuneLite's two - or a bar or a pour in the last seven seconds, RuneLite's SMELT_TIMEOUT.
 * A bar every four ticks at a furnace leaves gaps with nothing playing, which seven seconds covers.
 */
@PluginDescriptor(
	name = "Smelting",
	description = "Bars smelted and cannonballs made this session, and whether you are smelting",
	key = "smelting",
	apiLevel = 15
)
public final class SmeltingPlugin extends Plugin {

	/** smelting.struct's every productmessage, and quest_elemental_workshop.rs2:298. */
	static final String BAR_PREFIX = "You retrieve a bar of";

	/** cannonballs.rs2:89, "The molten metal cools slowly to form <n> cannonballs.". */
	static final String FORM_PREFIX = "The molten metal cools slowly to form ";
	static final String FORM_SUFFIX = " cannonballs.";

	/** cannonballs.rs2:90 - the balls are handed over with this line. */
	static final String REMOVE_MESSAGE = "You remove the cannonballs from the mould.";

	/** pack/seq.pack: 899=human_furnace, 827=human_pickupfloor. */
	static final int[] SMELTING_ANIMS = { 899, 827 };

	/** RuneLite's SmeltingOverlay.SMELT_TIMEOUT: seven seconds. */
	static final long SMELT_TIMEOUT_MS = 7000L;

	@ConfigItem(keyName = "statTimeout", name = "Reset stats",
		description = "Minutes without smelting before the session is cleared. 0 keeps it until you log out")
	public int statTimeout = 5;

	/** Every bar and every pour - the actions the rate is made from. */
	final SkillingSession session = new SkillingSession();

	int bars;
	int cannonballs;

	/** How many the last "cools slowly to form" line said, for the "You remove" line after it. */
	int pendingBalls;

	/** When the last bar or pour came. */
	long lastItem;

	protected void startUp() {
		this.reset();
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				SmeltingPlugin.this.draw(g);
			}
		});
	}

	protected void shutDown() {
		this.reset();
	}

	void reset() {
		this.session.reset();
		this.bars = 0;
		this.cannonballs = 0;
		this.pendingBalls = 0;
		this.lastItem = 0L;
	}

	/**
	 * The number a "cools slowly to form" line names, or -1 for any other line. Read rather than
	 * assumed, so a new mould making a different number is counted as what it made.
	 */
	static int formed(String line) {
		if (!line.startsWith(FORM_PREFIX) || !line.endsWith(FORM_SUFFIX)) {
			return -1;
		}
		String n = line.substring(FORM_PREFIX.length(), line.length() - FORM_SUFFIX.length());
		try {
			int count = Integer.parseInt(n);
			return count > 0 ? count : -1;
		} catch (NumberFormatException notANumber) {
			return -1;
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (event.type != 0) {
			return;
		}
		String line = SkillingSession.plain(event.message);
		long now = SkillingSession.clock.now();
		if (line.startsWith(BAR_PREFIX)) {
			this.session.record(now);
			this.bars++;
			this.lastItem = now;
			return;
		}
		int formed = formed(line);
		if (formed > 0) {
			this.pendingBalls = formed;
			return;
		}
		if (line.equals(REMOVE_MESSAGE)) {
			this.session.record(now);
			this.cannonballs += this.pendingBalls;
			this.pendingBalls = 0;
			this.lastItem = now;
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (this.session.expire(SkillingSession.clock.now(), this.statTimeout)) {
			this.reset();
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (!event.isLoggedIn()) {
			this.reset();
		}
	}

	/** RuneLite's test: the furnace or the pour playing, or the last item within seven seconds. */
	static boolean isSmelting(int animation, long now, long lastItem) {
		return SkillingSession.contains(SMELTING_ANIMS, animation) || now - lastItem < SMELT_TIMEOUT_MS;
	}

	private void draw(OverlayGraphics g) {
		if (!this.ctx.isLoggedIn() || !this.session.active()) {
			return;
		}
		long now = SkillingSession.clock.now();
		boolean smelting = isSmelting(this.ctx.getPlayerAnimation(), now, this.lastItem);
		g.setFont(OverlayGraphics.FONT_SMALL);
		SkillingBox.draw(g, SkillingBox.X, SkillingBox.Y, SkillingBox.title("Smelting", smelting),
			smelting ? SkillingBox.GREEN : SkillingBox.RED, rows(this.bars, this.cannonballs, this.session, now));
	}

	/**
	 * RuneLite's rows: bars and cannonballs each only once there are some, and the rate once there
	 * are three actions to make one from.
	 */
	static List<String[]> rows(int bars, int cannonballs, SkillingSession session, long now) {
		List<String[]> rows = new ArrayList<String[]>();
		if (session.count() <= 0) {
			return rows;
		}
		if (bars > 0) {
			rows.add(new String[] { "Bars:", Integer.toString(bars) });
		}
		if (cannonballs > 0) {
			rows.add(new String[] { "Cannonballs:", Integer.toString(cannonballs) });
		}
		if (session.count() > 2) {
			rows.add(new String[] { "Actions/hr:", Integer.toString(session.perHour(now)) });
		}
		return rows;
	}
}
