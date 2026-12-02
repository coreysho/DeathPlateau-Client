package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * God Wars: the altar's ten minutes, the kills each door still wants, and which gods' followers
 * leave you alone in what you are wearing.
 *
 * WHAT THE SERVER ALREADY DOES, AND SO WHAT THIS DOES NOT. The dungeon has its own killcount panel
 * (gwd_killcount_overlay.rs2, an overlay the server writes with if_settext), so there is no second
 * killcount here - only "/40" after each of the server's own numbers, which is the one thing that
 * panel does not say. Boss respawns are the Boss timers plugin's, and are not repeated.
 *
 * WHAT IT ADDS, all of it from what the client is already shown:
 *   - THE ALTAR. A God Wars altar sleeps for ten minutes after you pray at it, and the only way to
 *     find out how long is left is to click it and be told. The clock is in GodWarsAltar; it is
 *     kept across a restart of the client, because the server keeps it across a logout.
 *   - PROTECTION. Each god's followers hunt you unless you wear at least one item devoted to that
 *     god (gwd.hunt: check_invparam=worn,gwd_prot_<god>,<1). Which items are devoted is a param on
 *     the item the server never sends, so GodWarsData lists them, generated from the content. The
 *     count beside each god is also the altar's bonus: +1 Prayer per devoted piece (gwd_altars.rs2).
 *
 * WHAT NEEDS NOTHING FROM THE CONTENT. The four killcounts (%gwd_kc_*) are NOT TRANSMITTED, and
 * this does not need them: the server's own panel already shows each number, and the suffix rides
 * on its text.
 */
@PluginDescriptor(
	name = "God Wars",
	description = "The altar's cooldown, kills each door wants, and which followers leave you alone",
	key = "god-wars",
	apiLevel = 15
)
public final class GodWarsPlugin extends Plugin {

	@ConfigItem(keyName = "showAltar", name = "Show the altar timer",
		description = "How long until a God Wars altar will recharge your prayer again")
	public boolean showAltar = true;

	@ConfigItem(keyName = "showNeeded", name = "Show the kills a door needs",
		description = "Puts /40 after each count on the dungeon's killcount panel")
	public boolean showNeeded = true;

	@ConfigItem(keyName = "showProtection", name = "Show which followers leave you alone",
		description = "In the dungeon: each god, and how many of his items you are wearing")
	public boolean showProtection = true;

	@ConfigItem(keyName = "font", name = "Text size", choices = {
		OverlayGraphics.FONT_CHOICE_SMALL,
		OverlayGraphics.FONT_CHOICE_NORMAL,
		OverlayGraphics.FONT_CHOICE_BOLD
	})
	public String font = OverlayGraphics.FONT_CHOICE_SMALL;

	/** Where the panel starts: under the server's killcount panel, which is 6,6 and 74 high. */
	private static final int X = 6;
	private static final int Y = 86;

	static final int SAFE = 0x00FF00;
	static final int HUNTED = 0xFF0000;

	/** The file the altar's clock is kept in, one line per account: name|readyAt. */
	static final String FILE = "altar.txt";

	/** The clock. A field so GodWarsTest can run the plugin on a clock of its own. */
	TimersPlugin.Clock clock = new TimersPlugin.Clock();

	GodWarsAltar altar = new GodWarsAltar();

	private final InfoBox altarBox = new InfoBox("God Wars altar");

	/** Whose clock is loaded, so another account on the same client gets its own. */
	private String account = "";

	/** Devoted pieces worn per god, counted on the tick. */
	int[] worn = new int[GodWarsData.GOD.length];

	private boolean suffixed;

	@Override
	protected void startUp() {
		this.altar = new GodWarsAltar();
		this.account = "";
		this.suffixed = false;
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				GodWarsPlugin.this.drawPanel(g);
			}
		});
	}

	@Override
	protected void shutDown() {
		this.save();
		this.account = "";
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (!event.isLoggedIn()) {
			this.save();
			this.account = "";
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		this.suffixes();
		if (!this.ctx.isLoggedIn()) {
			return;
		}
		this.load();
		for (int god = 0; god < GodWarsData.GOD.length; god++) {
			this.worn[god] = this.devotedWorn(god);
		}
		this.sync();
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		if (this.ctx.isLoggedIn()) {
			this.sync();
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (event.type != 0 || !this.ctx.isLoggedIn()) {
			return;
		}
		// Whose clock this is, before it is set: a line can arrive ahead of the first tick, and the
		// tick's load would otherwise put the file's older answer over it.
		this.load();
		long now = this.clock.now();
		int minutes = GodWarsAltar.dormantMinutes(event.message);
		if (minutes > 0) {
			this.altar.dormant(now, minutes);
		} else if (GodWarsAltar.isPrayed(event.message)
			&& GodWarsAltar.inDungeon(this.ctx.getWorldX(), this.ctx.getWorldZ())) {
			// The lines are the ordinary altar's too; only in the dungeon are they these altars'.
			this.altar.prayed(now);
		} else {
			return;
		}
		this.save();
		this.sync();
	}

	/** "/40" after each of the server's four counts, or nothing when the setting is off. */
	void suffixes() {
		if (this.suffixed == this.showNeeded) {
			return;
		}
		for (int i = 0; i < GodWarsData.KILLCOUNT_LINE.length; i++) {
			this.setTextSuffix(GodWarsData.KILLCOUNT_LINE[i], this.showNeeded ? "/" + GodWarsData.KILLCOUNT_NEEDED : null);
		}
		this.suffixed = this.showNeeded;
	}

	/** How many items devoted to one god the player has on. */
	int devotedWorn(int god) {
		int n = 0;
		int[] items = GodWarsData.DEVOTED[god];
		for (int i = 0; i < items.length; i++) {
			n += this.ctx.countWornObj(items[i]) > 0 ? 1 : 0;
		}
		return n;
	}

	/** The altar's box: up while it sleeps, gone when it is awake. */
	void sync() {
		long left = this.altar.remaining(this.clock.now());
		if (!this.showAltar || left <= 0) {
			this.removeInfoBox(this.altarBox);
			return;
		}
		String time = EffectTimers.text(left);
		this.altarBox.setLabel("Altar");
		this.altarBox.setIcon(this.prayerIcon());
		this.altarBox.setText(time);
		this.altarBox.setTooltip("God Wars altar|Recharges prayer again in " + time);
		if (!this.hasInfoBox(this.altarBox)) {
			this.addInfoBox(this.altarBox);
		}
	}

	InfoBox altarBox() {
		return this.altarBox;
	}

	boolean altarShown() {
		return this.hasInfoBox(this.altarBox);
	}

	private jagex2.client.plugin.Sprite prayerIcon() {
		for (int i = 0; i < this.ctx.getSkillCount(); i++) {
			if ("prayer".equalsIgnoreCase(this.ctx.getSkillName(i))) {
				return this.ctx.getSkillIcon(i);
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ the clock on disk

	private void load() {
		String name = this.ctx.getPlayerName().toLowerCase();
		if (name.length() == 0 || name.equals(this.account)) {
			return;
		}
		this.account = name;
		this.altar = new GodWarsAltar();
		this.altar.readyAt = readyAt(this.readData(FILE), name);
	}

	private void save() {
		if (this.account.length() == 0) {
			return;
		}
		String text = withReadyAt(this.readData(FILE), this.account, this.altar.readyAt, this.clock.now());
		this.writeData(FILE, text);
	}

	/** An account's saved time out of the file, or 0. */
	static long readyAt(String file, String account) {
		for (String line : file.split("\n")) {
			int bar = line.lastIndexOf('|');
			if (bar > 0 && line.substring(0, bar).equals(account)) {
				try {
					return Long.parseLong(line.substring(bar + 1).trim());
				} catch (NumberFormatException bad) {
					return 0;
				}
			}
		}
		return 0;
	}

	/** The file with one account's line replaced, and every line already past dropped. */
	static String withReadyAt(String file, String account, long readyAt, long now) {
		StringBuilder out = new StringBuilder();
		for (String line : file.split("\n")) {
			int bar = line.lastIndexOf('|');
			if (bar <= 0 || line.substring(0, bar).equals(account)) {
				continue;
			}
			if (readyAt(line, line.substring(0, bar)) > now) {
				out.append(line.trim()).append('\n');
			}
		}
		if (readyAt > now) {
			out.append(account).append('|').append(readyAt).append('\n');
		}
		return out.toString();
	}

	// ------------------------------------------------------------------ the panel

	/** The panel's rows, {god, state, colour}: hunted, or safe with how many pieces. */
	static List<Object[]> rows(int[] worn) {
		List<Object[]> out = new ArrayList<Object[]>();
		for (int god = 0; god < GodWarsData.GOD.length; god++) {
			if (worn[god] > 0) {
				out.add(new Object[] { GodWarsData.GOD[god], "Safe (" + worn[god] + ")", SAFE });
			} else {
				out.add(new Object[] { GodWarsData.GOD[god], "Hunted", HUNTED });
			}
		}
		return out;
	}

	private void drawPanel(OverlayGraphics g) {
		if (!this.showProtection || !this.ctx.isLoggedIn()
			|| !GodWarsAltar.inDungeon(this.ctx.getWorldX(), this.ctx.getWorldZ())) {
			return;
		}
		g.setFont(OverlayGraphics.fontFor(this.font));
		BarrowsPlugin.drawRows(g, X, Y, "Followers", rows(this.worn));
	}
}
