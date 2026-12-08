package jagex2.client.plugin.builtin;

import jagex2.client.plugin.Actor;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameTick;
import jagex2.client.plugin.event.MenuOptionClicked;
import jagex2.client.plugin.event.MenuOptionClicked.Target;
import jagex2.client.plugin.event.NpcDespawned;

/**
 * RuneLite's Interact Highlight: an outline round the npc, player, object or item on the floor the
 * cursor is on, and another round the one you last clicked, for as long as you are dealing with it.
 *
 * THE MODEL'S OWN OUTLINE (ctx.drawOutline), as RuneLite's ModelOutlineRenderer draws it: round the
 * silhouette the scene drew this frame, `Border width` pixels thick, its outer `Outline feather`
 * rings fading - not a tile and not a box. An animated npc's outline moves with its animation.
 *
 * HOVER IS WHAT A CLICK WOULD ACT ON (ctx.getHoveredMenuIndex): the row the cursor is on in an open
 * menu, or the left click's row when there is none - so hovering "Attack" on a goblin that stands
 * behind a tree outlines the goblin, not the tree. An npc whose row is its second option (Attack, on
 * every monster) or a spell is drawn in the attack hover colour, RuneLite's NPC_SECOND_OPTION rule.
 *
 * THE CLICKED ONE is kept until something else is clicked, the player walks off ("Walk here"), uses
 * an item, or - for an object or an item on the floor - arrives (the minimap flag comes down), as
 * RuneLite drops it when the local destination clears. An npc or a player is also taken up when your
 * player turns to face it without a click, as when something attacks you and you fight back. On a
 * click the outline flashes white and settles into the interact colour over ten client cycles,
 * RuneLite's getClickColor.
 *
 * COLOURS WITHOUT ALPHA. RuneLite gives every colour its own see-through (0x90 of 0xFF on all ten
 * defaults); a colour setting here is six hex digits, so one opacity serves them all, at RuneLite's
 * 0x90. The flash runs up to solid white and back, as RuneLite's opaque INTERACT_CLICK_COLOR does.
 *
 * RuneLite's player hover check reads the npc "Show on interact" switch by mistake; this reads the
 * player one.
 */
@PluginDescriptor(
	name = "Interact highlight",
	description = "Outlines entities you interact with or hover over",
	key = "interact-highlight",
	apiLevel = 27
)
public final class InteractHighlightPlugin extends Plugin {

	/** RuneLite's 0x90 on every default colour. */
	static final int DEFAULT_OPACITY = 0x90;

	/** RuneLite's flash: to white over five client cycles, then to the interact colour over five. */
	static final int CLICK_FADE = 5;
	static final int CLICK_COLOUR = 0xFFFFFF;

	// ---- NPCs

	@ConfigItem(keyName = "npcShowHover", name = "NPCs: show on hover", description = "Outline NPCs when hovered.")
	public boolean npcShowHover = true;

	@ConfigItem(keyName = "npcShowInteract", name = "NPCs: show on interact", description = "Outline NPCs when interacted.")
	public boolean npcShowInteract = true;

	@ConfigItem(keyName = "npcHoverHighlightColor", name = "NPC hover",
		description = "The color of the hover outline for NPCs.", colour = true)
	public String npcHoverHighlightColor = "FFFF00";

	@ConfigItem(keyName = "npcAttackHoverHighlightColor", name = "NPC attack hover",
		description = "The color of the attack hover outline for NPCs.", colour = true)
	public String npcAttackHoverHighlightColor = "FFFF00";

	@ConfigItem(keyName = "npcInteractHighlightColor", name = "NPC interact",
		description = "The color of the target outline for NPCs.", colour = true)
	public String npcInteractHighlightColor = "FF0000";

	@ConfigItem(keyName = "npcAttackHighlightColor", name = "NPC attack",
		description = "The color of the outline on attacked NPCs.", colour = true)
	public String npcAttackHighlightColor = "FF0000";

	// ---- Players

	@ConfigItem(keyName = "playerShowHover", name = "Players: show on hover", description = "Outline players when hovered.")
	public boolean playerShowHover = true;

	@ConfigItem(keyName = "playerShowInteract", name = "Players: show on interact", description = "Outline players when interacted.")
	public boolean playerShowInteract = true;

	@ConfigItem(keyName = "playerHoverHighlightColor", name = "Player hover",
		description = "The color of the hover outline for players.", colour = true)
	public String playerHoverHighlightColor = "00FFFF";

	@ConfigItem(keyName = "playerInteractHighlightColor", name = "Player interact",
		description = "The color of the target outline for players.", colour = true)
	public String playerInteractHighlightColor = "FF0000";

	// ---- Objects

	@ConfigItem(keyName = "objectShowHover", name = "Objects: show on hover", description = "Outline objects when hovered.")
	public boolean objectShowHover = true;

	@ConfigItem(keyName = "objectShowInteract", name = "Objects: show on interact", description = "Outline objects when interacted.")
	public boolean objectShowInteract = true;

	@ConfigItem(keyName = "objectHoverHighlightColor", name = "Object hover",
		description = "The color of the hover outline for objects.", colour = true)
	public String objectHoverHighlightColor = "00FFFF";

	@ConfigItem(keyName = "objectInteractHighlightColor", name = "Object interact",
		description = "The color of the target outline for objects.", colour = true)
	public String objectInteractHighlightColor = "FF0000";

	// ---- Items

	@ConfigItem(keyName = "itemShowHover", name = "Items: show on hover", description = "Outline items when hovered.")
	public boolean itemShowHover = true;

	@ConfigItem(keyName = "itemShowInteract", name = "Items: show on interact", description = "Outline items when interacted.")
	public boolean itemShowInteract = true;

	@ConfigItem(keyName = "itemHoverHighlightColor", name = "Item hover",
		description = "The color of the hover outline for items.", colour = true)
	public String itemHoverHighlightColor = "00FFFF";

	@ConfigItem(keyName = "itemInteractHighlightColor", name = "Item interact",
		description = "The color of the target outline for items.", colour = true)
	public String itemInteractHighlightColor = "FF0000";

	// ---- Every outline

	@ConfigItem(keyName = "opacity", name = "Outline opacity",
		description = "How solid every outline is, 0 to 255.")
	public int opacity = DEFAULT_OPACITY;

	@ConfigItem(keyName = "borderWidth", name = "Border width", description = "Width of the outlined border.")
	public int borderWidth = 4;

	@ConfigItem(keyName = "outlineFeather", name = "Outline feather",
		description = "Specify between 0-4 how much of the model outline should be faded.")
	public int outlineFeather = 4;

	/** What was last clicked, or null. Kept as the click's own target: which npc, which loc. */
	Target interacted;
	/** Whether that was an attack, for the attack colours. */
	boolean attacked;
	/** The game tick and client cycle of the click. */
	private int clickTick = -1;
	private int clickCycle;
	/** The tick and client cycle now. */
	private int tick;
	private int cycle;
	/** Whom your player faced last tick, to see it change. */
	private int lastFacing = -1;
	/** Where the scene was and which plane, for a loc or an item: a tile means nothing after either moves. */
	private int baseX;
	private int baseZ;
	private int plane;

	protected void startUp() {
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				InteractHighlightPlugin.this.draw(g);
			}

			public int layer() {
				return LAYER_SCENE;
			}

			public int priority() {
				return 10; // RuneLite's PRIORITY_HIGH: over the other scene markers
			}

			public boolean movable() {
				return false;
			}
		});
	}

	protected void shutDown() {
		this.interacted = null;
		this.attacked = false;
		this.clickTick = -1;
		this.lastFacing = -1;
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		this.cycle = event.cycle;
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event) {
		Target t = event.target;
		String option = event.option == null ? "" : event.option;
		if (examine(option)) {
			return;
		}
		if (t.is(Target.LOC) || t.is(Target.GROUND)) {
			this.remember(t, false);
		} else if (t.is(Target.NPC) && t.index >= 0) {
			this.remember(t, t.op == 2 || spell(t, option));
		} else if (t.is(Target.PLAYER) && t.index >= 0) {
			this.remember(t, false);
		} else if (t.is(Target.OBJ) || t.is(Target.WORN) || option.startsWith("Walk here")) {
			// RuneLite's WALK, WIDGET_TARGET_ON_WIDGET and item ops: you have gone and done
			// something else.
			this.interacted = null;
		}
	}

	private void remember(Target t, boolean attack) {
		this.interacted = t;
		this.attacked = attack;
		this.clickTick = this.tick;
		this.clickCycle = this.cycle;
		this.baseX = this.ctx.sceneToWorldX(0);
		this.baseZ = this.ctx.sceneToWorldZ(0);
		this.plane = this.ctx.getPlane();
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		this.tick = event.count;
		if (!this.ctx.isLoggedIn()) {
			this.interacted = null;
			this.lastFacing = -1;
			return;
		}
		// RuneLite's onInteractingChanged: your player turned to face someone, or stopped, and it
		// was not this tick's click that did it.
		int facing = this.ctx.getInteracting(this.ctx.getLocalEntity());
		if (facing != this.lastFacing) {
			this.lastFacing = facing;
			if (this.tick > this.clickTick) {
				Actor actor = facing < 0 ? null : this.ctx.getActor(facing);
				if (actor == null) {
					this.interacted = null;
				} else {
					boolean npc = facing < 32768;
					this.interacted = new Target(npc ? Target.NPC : Target.PLAYER, npc ? actor.npcId : facing - 32768, 0,
						actor.sceneTileX, actor.sceneTileZ, npc ? facing : facing - 32768);
					// No flash: nothing was clicked. The click's own time stays, as RuneLite's does,
					// so this lands on the interact colour straight away.
					this.attacked = actor.combatLevel > 0;
				}
			}
		}
		Target t = this.interacted;
		if (t == null) {
			return;
		}
		if (t.is(Target.LOC) || t.is(Target.GROUND)) {
			// Arrived (RuneLite: the local destination cleared), or the tile has moved under it.
			if (this.tick > this.clickTick && !this.ctx.hasDestination()
				|| this.ctx.sceneToWorldX(0) != this.baseX || this.ctx.sceneToWorldZ(0) != this.baseZ
				|| this.ctx.getPlane() != this.plane) {
				this.interacted = null;
			}
		} else if (this.ctx.getActor(entityOf(t)) == null) {
			this.interacted = null; // RuneLite's despawn
		}
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned event) {
		Target t = this.interacted;
		if (t != null && t.is(Target.NPC) && t.index == event.npcIndex) {
			this.interacted = null;
		}
	}

	/** The FACE_ENTITY number of an npc or player target. */
	static int entityOf(Target t) {
		return t.is(Target.NPC) ? t.index : t.index + 32768;
	}

	/** A row that only looks: never taken as the thing you are dealing with. */
	static boolean examine(String option) {
		return option.startsWith("Examine");
	}

	/**
	 * A spell cast on it. The three op-less rows on an npc are "Use <item> with", Examine and a
	 * spell (Client.resolveMenuTarget), so an op-less row that is neither of the first two is a cast
	 * - RuneLite's WIDGET_TARGET_ON_NPC from the spellbook.
	 */
	static boolean spell(Target t, String option) {
		return t.op == 0 && !option.startsWith("Use ") && !examine(option);
	}

	/** Two targets are the same thing: the same npc or player, or the same loc or item on the same tile. */
	static boolean same(Target a, Target b) {
		if (a == null || b == null || !a.kind.equals(b.kind)) {
			return false;
		}
		if (a.is(Target.NPC) || a.is(Target.PLAYER)) {
			return a.index == b.index;
		}
		return a.id == b.id && a.sceneTileX == b.sceneTileX && a.sceneTileZ == b.sceneTileZ;
	}

	void draw(OverlayGraphics g) {
		if (!this.ctx.isLoggedIn()) {
			return;
		}
		this.drawHover(g);
		this.drawTarget(g);
	}

	private void drawHover(OverlayGraphics g) {
		int index = this.ctx.getHoveredMenuIndex();
		if (index < 0) {
			return;
		}
		Target t = this.ctx.getMenuTarget(index);
		boolean isTarget = same(t, this.interacted);
		int alpha = clamp(this.opacity);
		if (t.is(Target.LOC)) {
			if (this.objectShowHover && (!isTarget || !this.objectShowInteract)) {
				this.outline(g, t, this.objectHoverHighlightColor, alpha);
			}
		} else if (t.is(Target.GROUND)) {
			if (this.itemShowHover && (!isTarget || !this.itemShowInteract)) {
				this.outline(g, t, this.itemHoverHighlightColor, alpha);
			}
		} else if (t.is(Target.NPC) && t.index >= 0) {
			if (this.npcShowHover && (!isTarget || !this.npcShowInteract)) {
				String option = this.ctx.getMenuOption(index);
				boolean attack = t.op == 2 || spell(t, option == null ? "" : option);
				this.outline(g, t, attack ? this.npcAttackHoverHighlightColor : this.npcHoverHighlightColor, alpha);
			}
		} else if (t.is(Target.PLAYER) && t.index >= 0) {
			if (this.playerShowHover && (!isTarget || !this.playerShowInteract)) {
				this.outline(g, t, this.playerHoverHighlightColor, alpha);
			}
		}
	}

	private void drawTarget(OverlayGraphics g) {
		Target t = this.interacted;
		if (t == null) {
			return;
		}
		int elapsed = this.cycle - this.clickCycle;
		if (t.is(Target.GROUND) && this.itemShowInteract) {
			this.flash(g, t, this.itemHoverHighlightColor, this.itemInteractHighlightColor, elapsed);
		} else if (t.is(Target.LOC) && this.objectShowInteract) {
			this.flash(g, t, this.objectHoverHighlightColor, this.objectInteractHighlightColor, elapsed);
		} else if (t.is(Target.NPC) && this.npcShowInteract) {
			this.flash(g, t, this.attacked ? this.npcAttackHoverHighlightColor : this.npcHoverHighlightColor,
				this.attacked ? this.npcAttackHighlightColor : this.npcInteractHighlightColor, elapsed);
		} else if (t.is(Target.PLAYER) && this.playerShowInteract) {
			this.flash(g, t, this.playerHoverHighlightColor, this.playerInteractHighlightColor, elapsed);
		}
	}

	private void flash(OverlayGraphics g, Target t, String start, String end, int elapsed) {
		int alpha = clamp(this.opacity);
		int[] c = clickColour(PluginConfig.parseColour(start), PluginConfig.parseColour(end), alpha, elapsed);
		this.ctx.drawOutline(g, t, c[0], c[1], this.borderWidth, feather(this.outlineFeather));
	}

	private void outline(OverlayGraphics g, Target t, String colour, int alpha) {
		this.ctx.drawOutline(g, t, PluginConfig.parseColour(colour), alpha, this.borderWidth, feather(this.outlineFeather));
	}

	/**
	 * RuneLite's getClickColor, colour and alpha: from the hover colour to white over the first five
	 * client cycles after the click, from white to the interact colour over the next five, then the
	 * interact colour. {colour, alpha}.
	 */
	static int[] clickColour(int start, int end, int alpha, int elapsed) {
		if (elapsed < 0) {
			elapsed = 0;
		}
		if (elapsed < CLICK_FADE) {
			return new int[] { lerp(start, CLICK_COLOUR, elapsed, CLICK_FADE), alpha + (255 - alpha) * elapsed / CLICK_FADE };
		}
		if (elapsed < CLICK_FADE * 2) {
			int t = elapsed - CLICK_FADE;
			return new int[] { lerp(CLICK_COLOUR, end, t, CLICK_FADE), 255 + (alpha - 255) * t / CLICK_FADE };
		}
		return new int[] { end, alpha };
	}

	/** Colour a to b, num/den of the way. */
	static int lerp(int a, int b, int num, int den) {
		int r = ((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * num / den;
		int gr = ((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * num / den;
		int bl = (a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * num / den;
		return r << 16 | gr << 8 | bl;
	}

	/** RuneLite's @Range(max = 4). */
	static int feather(int value) {
		return value < 0 ? 0 : value > 4 ? 4 : value;
	}

	static int clamp(int alpha) {
		return alpha < 0 ? 0 : alpha > 255 ? 255 : alpha;
	}
}
