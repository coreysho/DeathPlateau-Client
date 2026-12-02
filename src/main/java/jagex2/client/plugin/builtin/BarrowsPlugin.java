package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.SceneLoc;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * RuneLite's Barrows Brothers: which brothers are dead this run, the reward potential, each
 * brother's grave marked with his name, the prayer drain's timer and the chest's value - and,
 * because this server sends it, which brother is waiting in the tunnel.
 *
 * IT REPLACES "BARROWS DOORS", which only kept the cache's green on the one door that opens. That
 * is a setting here now ("Keep the open door's green", on as it always was), and the plugin keeps
 * that row's key and its old QoL setting so a player who had it on or off finds it the same.
 *
 * EVERYTHING IS READ FROM WHAT THE SERVER SENDS. The run is two varps, %barrows and
 * %barrows_kills, both transmit=yes - see BarrowsRun for what each bit means and the content's
 * rules, which are not quite Old School's. The drain is a server timer the client never hears
 * about directly - see BarrowsDrain for how it is counted. The numbers behind all of it are
 * BarrowsData, generated from the content.
 *
 * WHAT IS RUNELITE'S. The panel (each brother with his state, then "Potential" in RuneLite's
 * three colours), the grave colours (cyan, and red once he is dead), the chest's worth said in
 * chat, the drain as a countdown, and the right answer outlined on the door puzzle - which here
 * is this server's own puzzle, but the same idea: %barrows_puzzle is sent, and which pick is
 * right for each puzzle is a table in the content (barrows_puzzle_answer).
 *
 * WHAT RUNELITE DOES NOT HAVE: the tunnel brother. Old School never tells the client which crypt
 * hides the passage; this server keeps it in %barrows, which it sends, so the panel says so - and
 * a setting turns it off for anyone who would rather find it themselves.
 *
 * WHAT IS LEFT OUT, AND WHY:
 *   - the minimap marks: a plugin cannot draw on the minimap in this client, so the marks are
 *     in the world instead, over each mound and each sarcophagus;
 *   - the chest's Grand Exchange value: there is none. The worth is the item's store value, the
 *     same number the loot tracker and Item prices use.
 */
@PluginDescriptor(
	name = "Barrows",
	description = "Brothers slain, reward potential, the tunnel, the graves and the prayer drain",
	key = "barrows-doors",
	enabledByDefault = true,
	legacySetting = "barrows_doors",
	apiLevel = 17
)
public final class BarrowsPlugin extends Plugin {

	@ConfigItem(keyName = "showPanel", name = "Show the run panel",
		description = "Brothers slain and the reward potential, while you are at the Barrows")
	public boolean showPanel = true;

	@ConfigItem(keyName = "showTunnel", name = "Show the tunnel brother",
		description = "Which brother's crypt hides the passage this run")
	public boolean showTunnel = true;

	@ConfigItem(keyName = "showGraves", name = "Mark the brothers' graves",
		description = "Each brother's name over his mound and his sarcophagus")
	public boolean showGraves = true;

	@ConfigItem(keyName = "graveColour", name = "Grave colour", colour = true)
	public String graveColour = "00FFFF";

	@ConfigItem(keyName = "slainColour", name = "Slain brother's grave colour", colour = true)
	public String slainColour = "FF0000";

	@ConfigItem(keyName = "showDrain", name = "Show the prayer drain timer",
		description = "How long until a brother's face next drains your prayer")
	public boolean showDrain = true;

	@ConfigItem(keyName = "showPuzzleAnswer", name = "Show the puzzle answer",
		description = "Outline the right pick on the door before the chest")
	public boolean showPuzzleAnswer = true;

	@ConfigItem(keyName = "puzzleColour", name = "Puzzle answer colour", colour = true)
	public String puzzleColour = "00FF00";

	@ConfigItem(keyName = "showChestValue", name = "Say what the chest is worth",
		description = "A chat line with the reward's store value when the chest opens")
	public boolean showChestValue = true;

	@ConfigItem(keyName = "highlightDoors", name = "Keep the open door's green",
		description = "The tunnel door that opens for you keeps the green the cache ships it in")
	public boolean highlightDoors = true;

	@ConfigItem(keyName = "font", name = "Text size", choices = {
		OverlayGraphics.FONT_CHOICE_SMALL,
		OverlayGraphics.FONT_CHOICE_NORMAL,
		OverlayGraphics.FONT_CHOICE_BOLD
	})
	public String font = OverlayGraphics.FONT_CHOICE_SMALL;

	/** Where the panel starts before the player drags it (hold Alt). */
	private static final int X = 6;
	private static final int Y = 24;

	/** How high over a grave its name sits, in scene units: above a sarcophagus's lid. */
	static final int LABEL_HEIGHT = 160;

	/** And over a mound's top, which is bare ground: a little above it, so the slope does not hide it. */
	static final int MOUND_HEIGHT = 64;

	static final int SLAIN = 0x00FF00;
	static final int ALIVE = 0xFF0000;
	static final int TUNNEL = 0xFFFF00;

	BarrowsDrain drain = new BarrowsDrain();

	/** The sarcophagi in the scene, found on a tick - a grid walk is too dear for every frame. */
	List<SceneLoc> sarcophagi = new ArrayList<SceneLoc>();

	/** Whether the chest's window was open last tick, so its worth is said once per opening. */
	private boolean chestOpen;

	/** The door setting as last given to the client, so a change is passed on once. */
	private Boolean doorsApplied;

	private final InfoBox drainBox = new InfoBox("Prayer drain");

	private int tick;

	@Override
	protected void startUp() {
		this.drain = new BarrowsDrain();
		this.sarcophagi = new ArrayList<SceneLoc>();
		this.chestOpen = false;
		this.doorsApplied = null;
		this.applyDoors();
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				BarrowsPlugin.this.drawPanel(g);
			}
		});
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				BarrowsPlugin.this.drawGraves(g);
			}

			public int layer() {
				return LAYER_SCENE;
			}

			public boolean movable() {
				return false;
			}
		});
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				BarrowsPlugin.this.drawPuzzle(g);
			}

			public boolean movable() {
				return false;
			}
		});
	}

	@Override
	protected void shutDown() {
		this.ctx.setBarrowsDoorsHighlighted(false);
		this.doorsApplied = null;
		this.sarcophagi = new ArrayList<SceneLoc>();
	}

	/** Passes the door setting to the client when it changes: changing it rebuilds every loc type. */
	void applyDoors() {
		if (this.doorsApplied == null || this.doorsApplied.booleanValue() != this.highlightDoors) {
			this.ctx.setBarrowsDoorsHighlighted(this.highlightDoors);
			this.doorsApplied = Boolean.valueOf(this.highlightDoors);
		}
	}

	/** The run as the two varps say it is now. */
	BarrowsRun run() {
		boolean known = this.ctx.isVarpSent(BarrowsData.VARP_RUN) && this.ctx.isVarpSent(BarrowsData.VARP_KILLS);
		return new BarrowsRun(this.ctx.getVarp(BarrowsData.VARP_RUN), this.ctx.getVarp(BarrowsData.VARP_KILLS), known);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		this.drain.reset();
		this.chestOpen = false;
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		this.tick = event.count;
		this.applyDoors();
		if (!this.ctx.isLoggedIn()) {
			return;
		}
		int x = this.ctx.getWorldX();
		int z = this.ctx.getWorldZ();
		int plane = this.ctx.getPlane();
		this.drain.tick(this.tick, BarrowsRun.inCrypt(x, z, plane) ? BarrowsDrain.CRYPT
			: BarrowsRun.inTunnels(x, z, plane) ? BarrowsDrain.TUNNEL : BarrowsDrain.NOWHERE);
		this.sarcophagi = BarrowsRun.inCrypt(x, z, plane) && this.showGraves
			? this.ctx.findLocs(BarrowsData.SARCOPHAGUS) : new ArrayList<SceneLoc>();
		this.syncDrainBox(this.run());
		this.chest();
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		// Type 0 is a game message, which is what mes() sends; nobody can drain you by typing it.
		if (event.type == 0 && BarrowsData.DRAIN_MESSAGE.equals(event.message)) {
			this.drain.drained(this.tick);
			this.syncDrainBox(this.run());
		}
	}

	/** The drain's box: up while a drain is known to be coming, gone otherwise. */
	void syncDrainBox(BarrowsRun run) {
		int left = this.drain.ticksLeft(this.tick);
		if (!this.showDrain || left < 0) {
			this.removeInfoBox(this.drainBox);
			return;
		}
		String time = EffectTimers.text(left * BossRespawnTimers.TICK);
		this.drainBox.setLabel("Pray");
		this.drainBox.setIcon(this.prayerIcon());
		this.drainBox.setText(time);
		this.drainBox.setTooltip("Prayer drain|" + (run.known ? "-" + run.drainAmount() + " prayer in " : "In ") + time);
		if (!this.hasInfoBox(this.drainBox)) {
			this.addInfoBox(this.drainBox);
		}
	}

	private jagex2.client.plugin.Sprite prayerIcon() {
		for (int i = 0; i < this.ctx.getSkillCount(); i++) {
			if ("prayer".equalsIgnoreCase(this.ctx.getSkillName(i))) {
				return this.ctx.getSkillIcon(i);
			}
		}
		return null;
	}

	InfoBox drainBox() {
		return this.drainBox;
	}

	boolean drainShown() {
		return this.hasInfoBox(this.drainBox);
	}

	// ------------------------------------------------------------------ the chest

	/**
	 * RuneLite's "Your chest is worth around ... coins.", once each time the reward window opens.
	 *
	 * The loot grid is filled before the window opens (barrows_chest_window: inv_transmit, then
	 * if_openmain), so it is full by the first tick the window is up.
	 */
	void chest() {
		boolean open = this.ctx.getOpenInterfaceId() == BarrowsData.CHEST_INTERFACE;
		if (open && !this.chestOpen && this.showChestValue) {
			long worth = this.chestWorth();
			if (worth > 0) {
				this.ctx.addChatMessage(chestMessage(worth));
			}
		}
		this.chestOpen = open;
	}

	/** RuneLite's words, with the number written out in full as RuneLite writes it. */
	static String chestMessage(long worth) {
		return "Your chest is worth around " + LootTracker.commas(worth) + " coins.";
	}

	/** The store value of everything in the reward window, or 0 when it holds nothing. */
	long chestWorth() {
		int[] objs = this.ctx.getInvSlots(BarrowsData.CHEST_LOOT);
		int[] counts = this.ctx.getInvCounts(BarrowsData.CHEST_LOOT);
		if (objs == null || counts == null) {
			return 0;
		}
		long worth = 0;
		for (int i = 0; i < objs.length && i < counts.length; i++) {
			if (objs[i] >= 0 && counts[i] > 0) {
				worth += (long) this.ctx.getObjValue(objs[i]) * counts[i];
			}
		}
		return worth;
	}

	// ------------------------------------------------------------------ the panel

	/** Whether the player is somewhere the run matters: the mounds, a crypt or the tunnels. */
	boolean atBarrows() {
		int x = this.ctx.getWorldX();
		int z = this.ctx.getWorldZ();
		int plane = this.ctx.getPlane();
		return BarrowsRun.onSurface(x, z, plane) || BarrowsRun.inCrypt(x, z, plane) || BarrowsRun.inTunnels(x, z, plane);
	}

	/**
	 * The panel's rows, {left, right, colour}: a row per brother, then the potential. Pure on the
	 * run so BarrowsTest can read the words without drawing them.
	 */
	static List<Object[]> rows(BarrowsRun run, boolean showTunnel) {
		List<Object[]> out = new ArrayList<Object[]>();
		if (!run.known) {
			out.add(new Object[] { "Not sent by this server", "", 0xFFFFFF });
			return out;
		}
		int tunnel = showTunnel && run.inProgress() ? run.tunnelBrother() : -1;
		for (int i = 0; i < BarrowsData.NAME.length; i++) {
			String name = BarrowsRun.shortName(i);
			if (run.slain(i)) {
				out.add(new Object[] { name, "Slain", SLAIN });
			} else if (i == tunnel) {
				out.add(new Object[] { name, "Tunnel", TUNNEL });
			} else {
				out.add(new Object[] { name, "Alive", ALIVE });
			}
		}
		if (run.inProgress() && run.chestPaid()) {
			out.add(new Object[] { "Chest", "Looted", 0xFFFFFF });
		} else {
			out.add(new Object[] { "Potential", run.percentText(), run.potentialColour() });
		}
		return out;
	}

	private void drawPanel(OverlayGraphics g) {
		if (!this.showPanel || !this.ctx.isLoggedIn() || !this.atBarrows()) {
			return;
		}
		g.setFont(OverlayGraphics.fontFor(this.font));
		drawRows(g, X, Y, "Barrows", rows(this.run(), this.showTunnel));
	}

	/**
	 * RuneLite's panel: the title, then each row with its words on the left and its state on the
	 * right in the state's colour. MinigameBox's look - the same padding, the see-through black,
	 * the grey edge - with a second column, because a state belongs beside its name.
	 */
	static int[] drawRows(OverlayGraphics g, int x, int y, String title, List<Object[]> rows) {
		int pad = MinigameBox.PADDING;
		int gap = 10;
		int left = 0;
		int right = 0;
		for (Object[] row : rows) {
			left = Math.max(left, g.textWidth((String) row[0]));
			right = Math.max(right, g.textWidth((String) row[1]));
		}
		int width = Math.max(g.textWidth(title), left + gap + right) + pad * 2;
		int lineHeight = g.lineHeight() + 2;
		int height = pad * 2 + lineHeight * (rows.size() + 1);
		g.fillAlpha(x, y, width, height, 0x000000, 160);
		g.box(x, y, width, height, 0x5A5A5A);
		int baseline = y + pad + g.lineHeight();
		g.textFlat(x + pad, baseline, title, 0xFF9900);
		for (Object[] row : rows) {
			baseline += lineHeight;
			g.text(x + pad, baseline, (String) row[0], 0xFFFFFF);
			g.textRight(x + width - pad, baseline, (String) row[1], ((Integer) row[2]).intValue());
		}
		return new int[] { width, height };
	}

	// ------------------------------------------------------------------ the puzzle

	/** The component to outline on the open puzzle, or -1 when there is nothing to outline. */
	int puzzlePick(BarrowsRun run) {
		if (!this.showPuzzleAnswer || !run.known || this.ctx.getOpenInterfaceId() != BarrowsData.PUZZLE_INTERFACE) {
			return -1;
		}
		int answer = run.puzzleAnswer();
		return answer < 0 || answer >= BarrowsData.PUZZLE_PICK.length ? -1 : BarrowsData.PUZZLE_PICK[answer];
	}

	/** RuneLite's outline round the right answer, two pixels thick, on the window itself. */
	private void drawPuzzle(OverlayGraphics g) {
		int pick = this.puzzlePick(this.run());
		int[] at = pick < 0 ? null : this.ctx.getComponentBounds(pick);
		if (at == null) {
			return;
		}
		int colour = PluginConfig.parseColour(this.puzzleColour);
		g.box(at[0] - 1, at[1] - 1, at[2] + 2, at[3] + 2, colour);
		g.box(at[0] - 2, at[1] - 2, at[2] + 4, at[3] + 4, colour);
	}

	// ------------------------------------------------------------------ the graves

	/** What is written over brother i's grave: his name, and the tunnel's mark when it is his. */
	static String graveLabel(BarrowsRun run, int brother, boolean showTunnel) {
		String name = BarrowsRun.shortName(brother);
		if (showTunnel && run.known && run.inProgress() && run.tunnelBrother() == brother && !run.slain(brother)) {
			return name + " (tunnel)";
		}
		return name;
	}

	private void drawGraves(OverlayGraphics g) {
		if (!this.showGraves || !this.ctx.isLoggedIn()) {
			return;
		}
		BarrowsRun run = this.run();
		int alive = PluginConfig.parseColour(this.graveColour);
		int dead = PluginConfig.parseColour(this.slainColour);
		g.setFont(OverlayGraphics.fontFor(this.font));
		int x = this.ctx.getWorldX();
		int z = this.ctx.getWorldZ();
		if (BarrowsRun.onSurface(x, z, this.ctx.getPlane())) {
			// The mounds are terrain, so there is no loc to find: the content's own measured tops.
			for (int i = 0; i < BarrowsData.NAME.length; i++) {
				int sx = this.ctx.worldToSceneX(BarrowsData.MOUND_X[i]);
				int sz = this.ctx.worldToSceneZ(BarrowsData.MOUND_Z[i]);
				if (this.ctx.isInScene(sx, sz) && this.ctx.projectTile(sx, sz, MOUND_HEIGHT)) {
					g.textCentredOutlined(this.ctx.getProjectedX(), this.ctx.getProjectedY(),
						graveLabel(run, i, this.showTunnel), run.known && run.slain(i) ? dead : alive);
				}
			}
			return;
		}
		for (SceneLoc loc : this.sarcophagi) {
			int brother = indexOf(BarrowsData.SARCOPHAGUS, loc.id);
			if (brother < 0) {
				continue;
			}
			int fx = loc.sceneTileX * 128 + loc.width * 64;
			int fz = loc.sceneTileZ * 128 + loc.length * 64;
			if (this.ctx.project(fx, fz, LABEL_HEIGHT)) {
				g.textCentredOutlined(this.ctx.getProjectedX(), this.ctx.getProjectedY(),
					graveLabel(run, brother, this.showTunnel), run.known && run.slain(brother) ? dead : alive);
			}
		}
	}

	static int indexOf(int[] table, int value) {
		for (int i = 0; i < table.length; i++) {
			if (table[i] == value) {
				return i;
			}
		}
		return -1;
	}
}
