package jagex2.client.plugin.builtin;

import java.util.List;

import jagex2.client.plugin.Actor;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * The Warriors' Guild's cyclops rooms: how many warrior guild tokens you have, and how long until
 * the next ten crumble away. RuneLite has no plugin of this name; this is two of its info boxes -
 * a count, as Item Charges draws one, and a countdown, as Timers does - for the one place the game
 * takes something from you on a clock.
 *
 * THE CLOCK IS THE CONTENT'S (minigames/game_warriorsguild/scripts/wguild.rs2). Walking into a
 * cyclops room costs ten tokens and starts the softtimer wguild_tokens, every ^wguild_token_interval
 * = 100 ticks (wguild.constant), which takes ten more each time it fires (:84-123). Both say "10 of
 * your tokens crumble away." (:87, :120), and the walk in also says which defender the cyclopes
 * will drop (:92-101), so each of those lines is the moment the next minute starts. A softtimer
 * keeps its own beat, so the countdown is the minute since the last of them, round and round,
 * until you leave the room.
 *
 * THE ATTACK CAPE. Worn, nothing is taken (:85, :112), so there is no countdown, only the count.
 *
 * RUNNING OUT. With none left the timer says "You have run out of tokens. You have one minute
 * before you are removed from the room." (:122), and the next beat shows you out (:113-117), so the
 * countdown then is the time until you are moved.
 *
 * THE CYCLOPES, outlined while you are in a room, since whichever you kill can drop the defender the
 * room said: the six top-floor and six basement cyclopes (pack/npc.pack:3867-3878). And the seven
 * animated armours (npc.pack:3879-3885), which the Magical Animator brings to life downstairs
 * (wguild_animator.rs2). The client cannot tell whose armour is whose, so every one in view is
 * outlined.
 */
@PluginDescriptor(
	name = "Warriors' Guild",
	description = "Shows your warrior guild tokens and the time until the next ten crumble away in the cyclops rooms",
	key = "warriors-guild",
	apiLevel = 17
)
public final class WarriorsGuildPlugin extends Plugin {

	/** warrior_guild_token (pack/obj.pack:8160). */
	static final int TOKEN = 8164;
	/** attack_cape and attack_cape_t (obj.pack:7968-7969): wguild.rs2 [proc,wguild_has_attack_cape]. */
	static final int ATTACK_CAPE = 7972;
	static final int ATTACK_CAPE_T = 7973;
	/** ^wguild_token_interval and ^wguild_token_charge (wguild.constant). */
	static final int INTERVAL = 100;
	static final int CHARGE = 10;

	/** wguild_cyclops_1..6, wguild_cyclops_basement_1..6 (npc.pack:3867-3878). */
	static final int CYCLOPS_FIRST = 3866;
	static final int CYCLOPS_LAST = 3877;
	/** wguild_armour_bronze..rune (npc.pack:3879-3885). */
	static final int ARMOUR_FIRST = 3878;
	static final int ARMOUR_LAST = 3884;

	/** The guild's lines (wguild.rs2). */
	static final String CRUMBLE = "10 of your tokens crumble away.";
	static final String DROP_PREFIX = "The cyclopes will drop a ";
	static final String NO_DEFENDER_PREFIX = "You have no defender, so the cyclopes will drop a ";
	static final String DROP_END = " for you.";
	static final String BASEMENT = "The cyclopes down here may drop a dragon defender.";
	static final String RUN_OUT = "You have run out of tokens. You have one minute before you are removed from the room.";
	static final String SHOWN_OUT = "You have run out of tokens, so you are shown out of the room.";

	/** Chat types (Client.addMessage): 0 is a game message. */
	static final int CHAT_GAME = 0;

	@ConfigItem(keyName = "showTokens", name = "Token count",
		description = "A box with how many warrior guild tokens you have, in the cyclops rooms.")
	public boolean showTokens = true;

	@ConfigItem(keyName = "showTimer", name = "Token timer",
		description = "A box counting down to the next ten tokens crumbling away.")
	public boolean showTimer = true;

	@ConfigItem(keyName = "highlightCyclopes", name = "Highlight cyclopes",
		description = "Outline the cyclopes while you are in a cyclops room.")
	public boolean highlightCyclopes = true;

	@ConfigItem(keyName = "highlightArmour", name = "Highlight animated armour",
		description = "Outline animated armour from the Magical Animator.")
	public boolean highlightArmour = true;

	@ConfigItem(keyName = "highlightColour", name = "Highlight colour",
		description = "The colour of the outlines.", colour = true)
	public String highlightColour = "00FFFF";

	/** Ticks seen, counted here so a test can drive the clock. */
	int tick;
	/** The tick the last "crumble" or walk-in line arrived on, -1 for none this visit. */
	int beat = -1;
	/** Which defender the room said the cyclopes drop, "" for not told. */
	String drops = "";
	/** True after the warning that you have none left. */
	boolean outOfTokens;
	/** Whether the player was in a room on the last tick. */
	boolean wasInRoom;

	private InfoBox tokens;
	private InfoBox timer;

	protected void startUp() {
		this.reset();
		this.tokens = null;
		this.timer = null;
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				WarriorsGuildPlugin.this.drawOutlines(g);
			}

			public int layer() {
				return LAYER_SCENE;
			}

			public boolean movable() {
				return false;
			}
		});
	}

	protected void shutDown() {
		this.reset();
		this.drop();
	}

	private void reset() {
		this.beat = -1;
		this.drops = "";
		this.outOfTokens = false;
		this.wasInRoom = false;
	}

	// ------------------------------------------------------------------ the rooms

	/** wguild.rs2 [proc,wguild_in_top_room]: level 2 of the guild less the stair lobby. */
	static boolean inTopRoom(int x, int z, int level) {
		if (level != 2 || x < 2838 || x > 2876 || z < 3537 || z > 3556) {
			return false;
		}
		return !(x <= 2846 && z <= 3541);
	}

	/** wguild.rs2 [proc,wguild_in_basement]: the basement less the ladder room. */
	static boolean inBasement(int x, int z, int level) {
		if (level != 0 || x < 2905 || x > 2940 || z < 9957 || z > 9973) {
			return false;
		}
		return !(x <= 2910 && z >= 9967);
	}

	static boolean inRoom(int x, int z, int level) {
		return inTopRoom(x, z, level) || inBasement(x, z, level);
	}

	static boolean isCyclops(int npcId) {
		return npcId >= CYCLOPS_FIRST && npcId <= CYCLOPS_LAST;
	}

	static boolean isArmour(int npcId) {
		return npcId >= ARMOUR_FIRST && npcId <= ARMOUR_LAST;
	}

	// ------------------------------------------------------------------ the words

	/** A game message from the guild. True when it was one. */
	boolean onMessage(String text) {
		if (text == null) {
			return false;
		}
		if (text.equals(CRUMBLE)) {
			this.beat = this.tick;
			return true;
		}
		String prefix = text.startsWith(DROP_PREFIX) ? DROP_PREFIX : text.startsWith(NO_DEFENDER_PREFIX) ? NO_DEFENDER_PREFIX : null;
		if (prefix != null && text.endsWith(DROP_END) && text.length() > prefix.length() + DROP_END.length()) {
			this.walkedIn(text.substring(prefix.length(), text.length() - DROP_END.length()));
			return true;
		}
		if (text.equals(BASEMENT)) {
			this.walkedIn("Dragon defender");
			return true;
		}
		if (text.equals(RUN_OUT)) {
			this.outOfTokens = true;
			return true;
		}
		if (text.equals(SHOWN_OUT)) {
			this.reset();
			return true;
		}
		return false;
	}

	/** The walk in: the softtimer starts again from here (wguild.rs2:103). */
	private void walkedIn(String defender) {
		this.beat = this.tick;
		this.drops = defender;
		this.outOfTokens = false;
	}

	/** Ticks until the softtimer next fires, or -1 when there is no beat to count from. */
	int ticksLeft() {
		if (this.beat < 0) {
			return -1;
		}
		int since = Math.max(0, this.tick - this.beat);
		return INTERVAL - since % INTERVAL;
	}

	/** "1:00", "0:06": ticks as minutes and seconds, rounded up so it never reads 0:00 while running. */
	static String clock(int ticks) {
		int seconds = (ticks * 600 + 999) / 1000;
		return (seconds / 60) + ":" + (seconds % 60 < 10 ? "0" : "") + (seconds % 60);
	}

	// ------------------------------------------------------------------ events

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		this.reset();
		this.sync();
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (event.type == CHAT_GAME && this.onMessage(event.message)) {
			this.sync();
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		this.tick++;
		this.sync();
	}

	// ------------------------------------------------------------------ the boxes

	boolean inRoomNow() {
		return this.ctx != null && this.ctx.isLoggedIn()
			&& inRoom(this.ctx.getTrueTileX(), this.ctx.getTrueTileZ(), this.ctx.getPlane());
	}

	boolean capeWorn() {
		return this.ctx.countWornObj(ATTACK_CAPE) > 0 || this.ctx.countWornObj(ATTACK_CAPE_T) > 0;
	}

	void sync() {
		boolean in = this.inRoomNow();
		if (!in && this.wasInRoom) {
			// out of the room: the softtimer stops at its next beat (wguild.rs2:107-110)
			this.reset();
		}
		this.wasInRoom = in;
		if (!in) {
			this.drop();
			return;
		}
		int count = this.ctx.countObj(TOKEN);
		boolean cape = this.capeWorn();
		int left = this.ticksLeft();

		if (this.showTokens) {
			if (this.tokens == null) {
				this.tokens = new InfoBox("Warrior guild tokens").setObjIcon(TOKEN).setLabel("Tokens");
				this.addInfoBox(this.tokens);
			}
			this.tokens.setText(AmmoPlugin.count(count));
			this.tokens.setTextColour(!cape && count < CHARGE ? 0xFF3030 : 0xFFFFFF);
			this.tokens.setTooltip(this.tokensTooltip(count, cape, left));
		} else if (this.tokens != null) {
			this.removeInfoBox(this.tokens);
			this.tokens = null;
		}

		boolean wantTimer = this.showTimer && !cape && left > 0;
		if (wantTimer) {
			if (this.timer == null) {
				this.timer = new InfoBox("Token timer").setObjIcon(TOKEN).setLabel("Drain");
				this.addInfoBox(this.timer);
			}
			this.timer.setText(clock(left));
			boolean soon = this.outOfTokens || count < CHARGE;
			this.timer.setTextColour(soon ? 0xFF3030 : 0xFFFFFF);
			this.timer.setTooltip(this.outOfTokens || count == 0
				? "Token timer|You will be shown out in " + clock(left)
				: "Token timer|" + Math.min(count, CHARGE) + " tokens crumble away in " + clock(left));
		} else if (this.timer != null) {
			this.removeInfoBox(this.timer);
			this.timer = null;
		}
	}

	/** "Warrior guild tokens: 340|Enough for 34 more minutes|The cyclopes drop: Rune defender" */
	String tokensTooltip(int count, boolean cape, int left) {
		StringBuilder out = new StringBuilder("Warrior guild tokens: ").append(AmmoPlugin.count(count));
		if (cape) {
			out.append("|Your Attack cape: no tokens are taken");
		} else {
			int minutes = count / CHARGE;
			out.append(minutes == 1 ? "|Enough for 1 more minute" : "|Enough for " + minutes + " more minutes");
		}
		if (this.drops.length() > 0) {
			out.append("|The cyclopes drop: ").append(this.drops);
		}
		return out.toString();
	}

	private void drop() {
		if (this.tokens != null) {
			this.removeInfoBox(this.tokens);
			this.tokens = null;
		}
		if (this.timer != null) {
			this.removeInfoBox(this.timer);
			this.timer = null;
		}
	}

	InfoBox tokensBox() {
		return this.tokens;
	}

	InfoBox timerBox() {
		return this.timer;
	}

	// ------------------------------------------------------------------ the outlines

	/** Which npcs get an outline now. */
	boolean outlined(Actor npc, boolean inRoom) {
		if (npc == null || !npc.isNpc()) {
			return false;
		}
		if (isCyclops(npc.npcId)) {
			return this.highlightCyclopes && inRoom;
		}
		return isArmour(npc.npcId) && this.highlightArmour;
	}

	private void drawOutlines(OverlayGraphics g) {
		if (this.ctx == null || !this.ctx.isLoggedIn() || !this.highlightCyclopes && !this.highlightArmour) {
			return;
		}
		boolean in = this.inRoomNow();
		int colour = PluginConfig.parseColour(this.highlightColour);
		List<Actor> npcs = this.ctx.getNpcs();
		for (int i = 0; i < npcs.size(); i++) {
			Actor npc = npcs.get(i);
			if (this.outlined(npc, in)) {
				PestControlPlugin.outlineArea(this.ctx, g, npc.sceneTileX, npc.sceneTileZ, Math.max(1, npc.size), colour);
			}
		}
	}
}
