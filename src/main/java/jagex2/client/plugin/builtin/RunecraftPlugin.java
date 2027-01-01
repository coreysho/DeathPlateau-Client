package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.Actor;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.ItemOverlay;
import jagex2.client.plugin.ItemSlot;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.SceneLoc;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;
import jagex2.client.plugin.event.MenuOptionClicked;

/**
 * RuneLite's Runecraft: the Abyss's rifts marked with the rune each one leads to, how much essence
 * is in each pouch written on the pouch, how many fills a pouch has before it next wears, a
 * notification when one does, and the Dark mage marked while you carry a worn pouch for him to mend.
 *
 * WHAT IS RUNELITE'S. Its settings, keys and defaults (RunecraftConfig): a switch per rift, "Show
 * rifts in abyss", "Show rift click box", "Show pouch count", "Show pouch fills", "Highlight Dark
 * mage NPC" and "Notify when pouch degrades". The rift box is its magenta outline over a fill of
 * alpha 20; the count is at the pouch's top left, yellow while the pouch is part full and cyan when
 * it is empty or full; the fills are under it, red on a worn pouch, yellow at one fill left, cyan
 * otherwise. The Dark mage's mark is a green tile, and only while a worn pouch is in the bag. The
 * notification is RuneLite's own words, on the content's "Your pouch has decayed through use."
 *
 * WHAT IS CHANGED. RuneLite draws each rift's rune on the MINIMAP; this client has no way for a
 * plugin to draw there, so "Show rifts in abyss" writes the rune's name over the rift instead. The
 * click box is the rift's tiles rather than its model's hull, which is what this client can
 * outline. The fills use this game's wear (randominc(3) a piece, so 1.5 on average) rather than
 * OSRS's curve. And the outer ring's obstacles are marked too, with what clicking each one does
 * (Mine, Chop, Squeeze-through, Burn-down, Distract, Go-through) - RuneLite does not, and it is
 * a switch of its own that can be turned off.
 *
 * THE COLOSSAL POUCH's contents and wear are always sent, so they are only read. Its size goes by the
 * Runecraft level.
 *
 * THE POUCHES' VARPS. The counts (abyssal_pouches1) and the wear (rcu_pouch_degradation_*) are
 * not transmit=yes today. While they are not sent, EssencePouches counts from the clicks, the bag
 * and the content's lines, a count it has not seen yet is "?", and the fills are not drawn at all,
 * because the wear is only on the server. Once the server sends them, both are the server's.
 */
@PluginDescriptor(
	name = "Runecraft",
	description = "Marks the Abyss's rifts and obstacles, and shows the essence in your pouches",
	key = "runecraft",
	apiLevel = 17
)
public final class RunecraftPlugin extends Plugin {

	/** RuneLite's rift colours: Color.MAGENTA, and the fill new Color(255, 0, 255, 20). */
	static final int RIFT_COLOUR = 0xFF00FF;
	static final int RIFT_FILL_ALPHA = 20;

	/** RuneLite's essence colours: Color.YELLOW, Color.CYAN and Color.RED. */
	static final int YELLOW = 0xFFFF00;
	static final int CYAN = 0x00FFFF;
	static final int RED = 0xFF0000;

	/** The Dark mage's tile, RuneLite's Color.GREEN. */
	static final int MAGE_COLOUR = 0x00FF00;

	/** How high a label floats over what it names, in scene units. */
	static final int LABEL_HEIGHT = 120;

	// ------------------------------------------------------------------ RuneLite's settings

	@ConfigItem(keyName = "showPouch", name = "Show pouch count",
		description = "Configures whether the pouch essence count is displayed")
	public boolean showPouch = true;

	@ConfigItem(keyName = "pouchDegrade", name = "Show pouch fills",
		description = "Configures whether the pouch durability is displayed, in approximate fills left")
	public boolean pouchDegrade = true;

	@ConfigItem(keyName = "showRifts", name = "Show rifts in abyss",
		description = "Configures whether the rifts in the abyss will be displayed")
	public boolean showRifts = true;

	@ConfigItem(keyName = "showClickBox", name = "Show rift click box",
		description = "Configures whether to display the click box of the rift")
	public boolean showClickBox = true;

	@ConfigItem(keyName = "showAir", name = "Show air rift")
	public boolean showAir = true;

	@ConfigItem(keyName = "showBlood", name = "Show blood rift")
	public boolean showBlood = true;

	@ConfigItem(keyName = "showBody", name = "Show body rift")
	public boolean showBody = true;

	@ConfigItem(keyName = "showChaos", name = "Show chaos rift")
	public boolean showChaos = true;

	@ConfigItem(keyName = "showCosmic", name = "Show cosmic rift")
	public boolean showCosmic = true;

	@ConfigItem(keyName = "showDeath", name = "Show death rift")
	public boolean showDeath = true;

	@ConfigItem(keyName = "showEarth", name = "Show earth rift")
	public boolean showEarth = true;

	@ConfigItem(keyName = "showFire", name = "Show fire rift")
	public boolean showFire = true;

	@ConfigItem(keyName = "showLaw", name = "Show law rift")
	public boolean showLaw = true;

	@ConfigItem(keyName = "showMind", name = "Show mind rift")
	public boolean showMind = true;

	@ConfigItem(keyName = "showNature", name = "Show nature rift")
	public boolean showNature = true;

	@ConfigItem(keyName = "showSoul", name = "Show soul rift")
	public boolean showSoul = true;

	@ConfigItem(keyName = "showWater", name = "Show water rift")
	public boolean showWater = true;

	// RuneLite's key, spelling and all, so a setting carried over keeps its meaning.
	@ConfigItem(keyName = "hightlightDarkMage", name = "Highlight Dark mage NPC",
		description = "Configures whether to highlight the Dark mage when pouches are degraded")
	public boolean hightlightDarkMage = true;

	@ConfigItem(keyName = "degradingNotification", name = "Notify when pouch degrades",
		description = "Send a notification when a pouch degrades")
	public boolean degradingNotification = true;

	// ------------------------------------------------------------------ this game's addition

	@ConfigItem(keyName = "showObstacles", name = "Show abyss obstacles",
		description = "Marks the outer ring's ways in, with what clicking each one does")
	public boolean showObstacles = true;

	@ConfigItem(keyName = "obstacleColour", name = "Obstacle colour", colour = true)
	public String obstacleColour = "FFB000";

	// ------------------------------------------------------------------ state

	/** What the last tick's scan of the scene found. */
	private List<SceneLoc> found;

	/** The Dark mage, if he is in the scene, as of the last tick. */
	private Actor mage;

	final EssencePouches pouches = new EssencePouches();

	/** Whose pouches those are, "" before a name is known. */
	String account = "";

	/** The last notification sent, for the test: a desktop notification cannot be read back. */
	String lastNotified;

	private static int[] scanIds;

	/** The rifts and the twelve obstacles, together, for one scan of the scene a tick. */
	static int[] scanIds() {
		if (scanIds == null) {
			int[] ids = new int[RunecraftData.RIFT_ID.length + RunecraftData.OBSTACLE_ID.length];
			System.arraycopy(RunecraftData.RIFT_ID, 0, ids, 0, RunecraftData.RIFT_ID.length);
			System.arraycopy(RunecraftData.OBSTACLE_ID, 0, ids, RunecraftData.RIFT_ID.length, RunecraftData.OBSTACLE_ID.length);
			scanIds = ids;
		}
		return scanIds;
	}

	protected void startUp() {
		this.found = null;
		this.mage = null;
		this.account = "";
		this.pouches.reset();
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public boolean movable() {
				return false;
			}

			public void render(OverlayGraphics g) {
				RunecraftPlugin.this.drawScene(g);
			}
		});
		this.addItemOverlay(new Pouches());
	}

	protected void shutDown() {
		this.save();
		this.found = null;
		this.mage = null;
		this.pouches.reset();
		this.account = "";
	}

	// ------------------------------------------------------------------ events

	@Subscribe
	public void onGameTick(GameTick event) {
		if (!this.ctx.isLoggedIn()) {
			this.found = null;
			this.mage = null;
			return;
		}
		this.found = this.ctx.findLocs(scanIds());
		this.mage = this.hightlightDarkMage && this.carryingWornPouch() ? darkMage(this.ctx.getNpcs()) : null;
	}

	/** The Dark mage among the npcs in view, or null. By id: rcu_zammy_mage2, RuneLite's RCU_ZAMMY_MAGE2. */
	static Actor darkMage(List<Actor> npcs) {
		for (int i = 0; npcs != null && i < npcs.size(); i++) {
			if (npcs.get(i).npcId == RunecraftData.DARK_MAGE) {
				return npcs.get(i);
			}
		}
		return null;
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		this.claimAccount();
		if (!this.ctx.isLoggedIn()) {
			return;
		}
		int essence = this.ctx.countObj(RunecraftData.PURE_ESSENCE) + this.ctx.countObj(RunecraftData.RUNE_ESSENCE);
		if (this.pouches.frame(essence)) {
			this.save();
			this.ctx.requestSidebarRedraw();
		}
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event) {
		int kind = kindOf(event.action);
		if (kind > 0 && RunecraftData.pouch(event.paramA) >= 0) {
			this.pouches.clicked(event.paramA, kind);
		}
	}

	/** Which pouch op a bag row is, from the client's action for it (RunecraftData.ACTION_*). */
	static int kindOf(int action) {
		if (action == RunecraftData.ACTION_FILL) {
			return EssencePouches.FILL;
		}
		if (action == RunecraftData.ACTION_EMPTY) {
			return EssencePouches.EMPTY;
		}
		return action == RunecraftData.ACTION_CHECK ? EssencePouches.CHECK : 0;
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (event.type != 0 || event.message == null) {
			return;
		}
		this.claimAccount();
		String line = ChatMatcher.strip(event.message).trim();
		this.pouches.line(line);
		if (line.equals(RunecraftData.DECAYED) || line.equals(RunecraftData.DESTROYED)) {
			this.notifyDegraded();
		}
	}

	/** RuneLite's notification, in its words; the content's line is already in the chatbox. */
	void notifyDegraded() {
		if (!this.degradingNotification) {
			return;
		}
		this.lastNotified = RunecraftData.DEGRADE_NOTICE;
		this.ctx.notifyDesktop("Runecraft", RunecraftData.DEGRADE_NOTICE);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (event.state == GameStateChanged.LOGIN_SCREEN) {
			this.save();
			this.pouches.reset();
			this.account = "";
			this.found = null;
			this.mage = null;
		}
	}

	// ------------------------------------------------------------------ per account

	/** The file an account's pouch counts are kept in: a hash of the name, as the loot tracker's. */
	static String fileFor(String account) {
		return "pouches-" + LootTrackerPlugin.fileFor(account).substring("loot-".length());
	}

	private void save() {
		if (this.account.length() > 0) {
			this.writeData(fileFor(this.account), this.pouches.save());
		}
	}

	void claimAccount() {
		if (this.ctx == null || !this.ctx.isLoggedIn() || this.account.length() > 0) {
			return;
		}
		String who = this.ctx.getPlayerName();
		if (who == null || who.length() == 0) {
			return;
		}
		this.account = who;
		this.pouches.reset();
		this.pouches.load(this.readData(fileFor(who)));
		this.ctx.requestSidebarRedraw();
	}

	// ------------------------------------------------------------------ the pouches

	/** Whether the server sends the counts. */
	boolean countsSent() {
		return this.ctx != null && this.ctx.isVarpSent(RunecraftData.VARP_POUCHES);
	}

	/** Whether the server sends this pouch's wear. Never for the small pouch, which has none. */
	boolean wearSent(int pouch) {
		int varp = RunecraftData.DEGRADE_VARP[pouch];
		return varp >= 0 && this.ctx != null && this.ctx.isVarpSent(varp);
	}

	/** Essence in a pouch: the server's when it is sent, else the count kept here, -1 for "?". */
	int essenceIn(int pouch) {
		if (this.countsSent()) {
			return this.ctx.getVarbit(RunecraftData.COUNT_VARBIT[pouch]);
		}
		return this.pouches.count[pouch];
	}

	/** What a pouch holds full, -1 when the client cannot know (a worn pouch, its wear not sent). */
	int limitOf(int pouch, boolean worn) {
		if (this.wearSent(pouch)) {
			return EssencePouches.capacity(pouch, this.ctx.getVarp(RunecraftData.DEGRADE_VARP[pouch]));
		}
		return this.pouches.capacityOf(pouch, worn);
	}

	/** Fills before the next wear, -1 when there is nothing to say (see EssencePouches.fillsLeft). */
	int fillsOf(int pouch) {
		if (!this.wearSent(pouch)) {
			return -1;
		}
		return EssencePouches.fillsLeft(pouch, this.ctx.getVarp(RunecraftData.DEGRADE_VARP[pouch]));
	}

	/** Essence in the colossal pouch, -1 until the server has sent it. */
	int colossalEssence() {
		return this.ctx.isVarpSent(RunecraftData.COLOSSAL_VARP) ? this.ctx.getVarbit(RunecraftData.COLOSSAL_COUNT_VARBIT) : -1;
	}

	int colossalLimit() {
		return EssencePouches.colossalCapacity(this.runecraftLevel(), this.ctx.getVarbit(RunecraftData.COLOSSAL_WEAR_VARBIT));
	}

	int colossalFills() {
		return this.ctx.isVarpSent(RunecraftData.COLOSSAL_VARP)
			? EssencePouches.colossalFills(this.runecraftLevel(), this.ctx.getVarbit(RunecraftData.COLOSSAL_WEAR_VARBIT)) : -1;
	}

	/** The unboosted level, as the content's stat_base: a boost does not make the pouch bigger. */
	private int runecraftLevel() {
		return this.ctx.getBaseLevel(RunecraftData.SKILL);
	}

	/** RuneLite's count colour: yellow part full, cyan empty or full. "?" is yellow, as unsure. */
	static int countColour(int amount, int limit) {
		return amount < 0 || (amount != 0 && amount != limit) ? YELLOW : CYAN;
	}

	/** RuneLite's fills colour: red on a worn pouch, yellow at one fill or fewer, cyan otherwise. */
	static int fillsColour(int fills, boolean worn) {
		if (worn) {
			return RED;
		}
		return fills <= 1 ? YELLOW : CYAN;
	}

	/** RuneLite's EssencePouchOverlay: the count at y + 15, the fills at y + 30. */
	final class Pouches extends ItemOverlay {

		@Override
		public int shownOn() {
			return ItemSlot.IN_INVENTORY;
		}

		@Override
		public void render(OverlayGraphics g, ItemSlot item) {
			int pouch = RunecraftData.pouch(item.itemId());
			boolean colossal = RunecraftData.colossal(item.itemId());
			if (pouch < 0 && !colossal) {
				return;
			}
			boolean worn = colossal ? item.itemId() == RunecraftData.COLOSSAL_DEGRADED : RunecraftData.degraded(item.itemId());
			g.setFont(OverlayGraphics.FONT_SMALL);
			if (RunecraftPlugin.this.showPouch) {
				int amount = colossal ? RunecraftPlugin.this.colossalEssence() : RunecraftPlugin.this.essenceIn(pouch);
				int limit = colossal ? RunecraftPlugin.this.colossalLimit() : RunecraftPlugin.this.limitOf(pouch, worn);
				g.text(item.x(), item.y() + 15, amount < 0 ? "?" : String.valueOf(amount), countColour(amount, limit));
			}
			if (RunecraftPlugin.this.pouchDegrade) {
				int fills = colossal ? RunecraftPlugin.this.colossalFills() : RunecraftPlugin.this.fillsOf(pouch);
				if (fills >= 0) {
					g.text(item.x(), item.y() + 30, String.valueOf(fills), fillsColour(fills, worn));
				}
			}
		}
	}

	/** Whether a worn pouch is in the bag, which is when RuneLite marks the Dark mage. */
	boolean carryingWornPouch() {
		if (this.ctx.hasObj(RunecraftData.COLOSSAL_DEGRADED)) {
			return true;
		}
		for (int i = 0; i < RunecraftData.POUCH_DEGRADED.length; i++) {
			int obj = RunecraftData.POUCH_DEGRADED[i];
			if (obj >= 0 && this.ctx.hasObj(obj)) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ the scene

	/** Whether a rift's own switch is on. By RuneLite's switch order; see RunecraftData.RIFT_SWITCH. */
	boolean riftWanted(int rift) {
		boolean[] on = {
			this.showAir, this.showBlood, this.showBody, this.showChaos, this.showCosmic, this.showDeath,
			this.showEarth, this.showFire, this.showLaw, this.showMind, this.showNature, this.showSoul,
			this.showWater
		};
		return rift >= 0 && on[RunecraftData.RIFT_SWITCH[rift]];
	}

	/** What a rift or an obstacle gets drawn as this frame. */
	static final class Mark {

		final SceneLoc loc;
		final int colour;
		/** RuneLite's clickbox: the faint fill under the outline. */
		final boolean box;
		final String label;

		Mark(SceneLoc loc, int colour, boolean box, String label) {
			this.loc = loc;
			this.colour = colour;
			this.box = box;
			this.label = label;
		}
	}

	/**
	 * What to draw, from what the scan found. Pure but for resolving an obstacle's form, so the
	 * switches can be checked without a scene.
	 */
	List<Mark> marks(List<SceneLoc> locs) {
		List<Mark> out = new ArrayList<Mark>();
		if (locs == null) {
			return out;
		}
		for (int i = 0; i < locs.size(); i++) {
			SceneLoc loc = locs.get(i);
			int rift = RunecraftData.rift(loc.id);
			if (rift >= 0) {
				// RuneLite draws nothing at all unless "Show rifts in abyss" is on.
				if (!this.showRifts || !this.riftWanted(rift)) {
					continue;
				}
				out.add(new Mark(loc, RIFT_COLOUR, this.showClickBox, RunecraftData.RIFT_RUNE[rift]));
				continue;
			}
			if (!this.showObstacles) {
				continue;
			}
			int way = RunecraftData.passable(this.ctx.resolveLoc(loc.id));
			if (way >= 0) {
				out.add(new Mark(loc, PluginConfig.parseColour(this.obstacleColour), true, RunecraftData.PASSABLE_OP[way]));
			}
		}
		return out;
	}

	private void drawScene(OverlayGraphics g) {
		if (!this.ctx.isLoggedIn()) {
			return;
		}
		List<Mark> marks = this.marks(this.found);
		g.setFont(OverlayGraphics.FONT_SMALL);
		for (int i = 0; i < marks.size(); i++) {
			Mark mark = marks.get(i);
			SceneLoc loc = mark.loc;
			if (mark.box) {
				for (int dx = 0; dx < loc.width; dx++) {
					for (int dz = 0; dz < loc.length; dz++) {
						TileIndicatorsPlugin.fillTile(this.ctx, g, loc.sceneTileX + dx, loc.sceneTileZ + dz, mark.colour, RIFT_FILL_ALPHA);
						TileIndicatorsPlugin.outlineTile(this.ctx, g, loc.sceneTileX + dx, loc.sceneTileZ + dz, mark.colour);
					}
				}
			}
			int x = loc.sceneTileX * 128 + loc.width * 64;
			int z = loc.sceneTileZ * 128 + loc.length * 64;
			if (this.ctx.project(x, z, LABEL_HEIGHT)) {
				g.textCentredOutlined(this.ctx.getProjectedX(), this.ctx.getProjectedY(), mark.label, mark.colour);
			}
		}
		Actor mage = this.mage;
		if (mage != null && this.hightlightDarkMage) {
			TileIndicatorsPlugin.outlineTile(this.ctx, g, mage.sceneTileX, mage.sceneTileZ, MAGE_COLOUR);
		}
	}

	/** The scan's result, for the test. */
	List<SceneLoc> found() {
		return this.found;
	}

	Actor mage() {
		return this.mage;
	}
}
