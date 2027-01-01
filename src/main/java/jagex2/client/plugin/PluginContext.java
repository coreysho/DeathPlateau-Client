package jagex2.client.plugin;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.DevLog;
import jagex2.client.GameShell;
import jagex2.client.Stats;
import jagex2.client.plugin.builtin.FairyRingCodes;
import jagex2.config.Component;
import jagex2.config.LocType;
import jagex2.config.NpcType;
import jagex2.config.ObjType;
import jagex2.config.VarbitType;
import jagex2.dash3d.ClientNpc;
import jagex2.dash3d.ClientObj;
import jagex2.dash3d.ClientPlayer;
import jagex2.datastruct.LinkList;

/**
 * What a plugin is allowed to know and do. Every plugin gets one, as {@link Plugin#ctx}.
 *
 * WHY THIS EXISTS RATHER THAN HANDING OVER THE CLIENT. Client.java is 16,000 lines of decompiled
 * code whose fields are called things like field1157, and whose internals move whenever a feature
 * lands. A plugin written against those internals breaks on the next client build and takes the
 * blame with it. This is the seam: a small, named, documented surface the client promises to keep
 * working, with everything behind it free to change. It is the equivalent of RuneLite's api
 * package, at the size this client actually needs.
 *
 * IT IS DELIBERATELY SMALL. Only what the plugins written so far have needed is here. Adding to it
 * is easy and expected - but each addition is a promise to keep, so it is worth adding one method
 * that answers the question a plugin is really asking rather than exposing the field behind it.
 *
 * EVERY GETTER IS SAFE TO CALL AT ANY TIME, including on the login screen and mid-logout. Nothing
 * here throws or returns null for a String; positions read 0 and names read "" when there is no
 * player. A plugin should still check {@link #isLoggedIn()} before doing anything that assumes a
 * world, but forgetting to must not crash it.
 */
public final class PluginContext {

	private final Client client;

	/**
	 * The manager, for the one thing the client cannot answer: that a plugin is still interested
	 * in the tile under the cursor. See {@link #getHoverTileX()}.
	 */
	private PluginManager manager;

	/** Scene units per tile - the client stores entity positions at 128 to the tile. */
	private static final int TILE = 128;

	PluginContext(Client client) {
		this.client = client;
	}

	/**
	 * Set once, by the manager that owns this context.
	 *
	 * Not a constructor argument because the manager builds its context before it has finished
	 * building itself, and handing out a half-made this is the kind of thing that works until
	 * the day something reads a field during construction.
	 */
	void attachManager(PluginManager manager) {
		this.manager = manager;
	}

	// ------------------------------------------------------------------ player and world state

	/** True once in game. False on the login screen, and the moment a logout starts. */
	public boolean isLoggedIn() {
		return this.client.ingame && Client.localPlayer != null;
	}

	/** The local player's display name, or "" before one is known. */
	public String getPlayerName() {
		ClientPlayer self = Client.localPlayer;
		return self == null || self.name == null ? "" : self.name;
	}

	/** Absolute world x of the tile the player is standing on, the coordinate ::tele uses. */
	public int getWorldX() {
		ClientPlayer self = Client.localPlayer;
		return self == null ? 0 : (self.field1157 >> 7) + this.client.sceneBaseTileX;
	}

	/** Absolute world z (south-north) of the tile the player is standing on. */
	public int getWorldZ() {
		ClientPlayer self = Client.localPlayer;
		return self == null ? 0 : (self.field1158 >> 7) + this.client.sceneBaseTileZ;
	}

	/**
	 * Absolute world x of the tile the SERVER has the player on, which is not always the tile
	 * they appear to be standing on.
	 *
	 * TWO POSITIONS, AND THE DIFFERENCE IS THE POINT. getWorldX above reads field1157, the fine
	 * coordinate the renderer interpolates between tiles - so during a walk it slides, and a
	 * marker drawn from it tracks the player's feet. This reads routeTileX[0], the newest tile
	 * the server sent, which the renderer is still catching up to: mid-step it is the tile being
	 * moved ONTO, and standing still the two agree exactly.
	 *
	 * ClientEntity keeps a queue of up to ten pending steps. The newest is pushed at index 0 and
	 * Client.updateMovement chases routeTileX[field1180 - 1], the OLDEST unconsumed one, popping
	 * it on arrival - so index 0 is the far end of what the server has said, which is the
	 * server's idea of where the player is.
	 *
	 * This is what RuneLite calls the true tile, and what makes tick-perfect movement readable:
	 * the rendered tile tells you where you look, this tells you where the server will act from.
	 */
	public int getTrueTileX() {
		ClientPlayer self = Client.localPlayer;
		return self == null ? 0 : self.routeTileX[0] + this.client.sceneBaseTileX;
	}

	/** Absolute world z of the tile the server has the player on. See {@link #getTrueTileX()}. */
	public int getTrueTileZ() {
		ClientPlayer self = Client.localPlayer;
		return self == null ? 0 : self.routeTileZ[0] + this.client.sceneBaseTileZ;
	}

	/** The plane the player is on, 0 to 3. */
	public int getPlane() {
		return this.client.currentLevel;
	}

	/** Frames a second, as the client's own Fps counter reports it. */
	public int getFps() {
		return this.client.fps;
	}

	// ------------------------------------------------------------------ skills

	/** Number of skills the client knows about. Indices below this are safe to pass around. */
	public int getSkillCount() {
		return Stats.field1503;
	}

	/** Lower case name of a skill, e.g. "woodcutting", or "" for an index out of range. */
	public String getSkillName(int skill) {
		if (skill < 0 || skill >= Stats.field1504.length) {
			return "";
		}
		return Stats.field1504[skill];
	}

	/** Current (boosted or drained) level in a skill. */
	public int getSkillLevel(int skill) {
		return skill < 0 || skill >= this.client.skillLevel.length ? 0 : this.client.skillLevel[skill];
	}

	/** Level the skill's experience alone would give, ignoring boosts. */
	public int getBaseLevel(int skill) {
		return skill < 0 || skill >= this.client.skillBaseLevel.length ? 0 : this.client.skillBaseLevel[skill];
	}

	/** Total experience in a skill. */
	public int getExperience(int skill) {
		return skill < 0 || skill >= this.client.skillExperience.length ? 0 : this.client.skillExperience[skill];
	}

	/**
	 * The icon the stats tab uses for a skill, or null when there is none (a skill the cache has
	 * no art for, or an index out of range).
	 *
	 * Asked for by skill rather than by sheet and index on purpose. Which sprite sheet holds
	 * which skill is knowledge about this cache - researched out of stats.if, and different in
	 * every revision - and it belongs to the client, not to every plugin that wants to draw a
	 * skill.
	 */
	public Sprite getSkillIcon(int skill) {
		return Sprite.of(this.client.skillIcon(skill));
	}

	/**
	 * Total experience needed to BE the given level: 1 is 0, 2 is 83, 99 is 13,034,431.
	 *
	 * ANSWERS UP TO LEVEL 100, not 99. The client's table holds 99 entries, for levels 2 to 100,
	 * because level 100's figure is the experience a full 99 has. Ask for more than 100 and this
	 * returns level 100's figure for all of them - a plugin that wants true levels past the end
	 * of the game has to continue the curve itself. Below 1 is 0.
	 *
	 * The client's own table is offset by two - its entry 0 is the xp for level 2 - which is the
	 * sort of thing that is correct once and then wrong in every plugin that copies it. This is
	 * the question plugins actually ask.
	 */
	public int getExperienceForLevel(int level) {
		if (level <= 1) {
			return 0;
		}
		int[] table = Client.levelExperience;
		int index = level - 2;
		if (index >= table.length) {
			index = table.length - 1;
		}
		return table[index];
	}

	/** Whether the client's own fps counter is on, which an overlay in that corner must dodge. */
	public boolean isFpsShown() {
		return Client.displayFps;
	}

	// ------------------------------------------------------------------ varps and varbits

	/*
	 * THE SERVER'S OWN STATE. A varp is one of the two thousand numbers the server keeps per
	 * player and sends over as they change: how far through a quest somebody is, which stage a
	 * farming patch is at, what the settings tab has toggled. A varbit is a named slice of bits
	 * inside one of them, because most of those facts need three bits rather than thirty-two.
	 *
	 * READS ONLY, AND THERE IS DELIBERATELY NO SETTER. A varp is the server's copy of the truth.
	 * Writing the client's copy would not change the server's mind about anything - it would only
	 * make the client disagree with it until the next update arrived. A plugin that could do that
	 * could make a quest look finished or a patch look grown, and the bug report would come here.
	 *
	 * WHAT THIS STILL DOES NOT GIVE A PLUGIN IS WHICH NUMBER MEANS WHAT. That is content
	 * knowledge, not cache knowledge - farming_allotment_varp_1 is a name in the content repo,
	 * and nothing in this client knows it. Worse, a varp the content has not marked
	 * `transmit=yes` never leaves the server at all, so it reads 0 here forever however right the
	 * id is. Every slayer varp is like that today, which is a content change rather than one here.
	 */

	/** How many varps the client keeps. Indices below this are safe to pass to {@link #getVarp}. */
	public int getVarpCount() {
		int[] varps = this.client.varps;
		return varps == null ? 0 : varps.length;
	}

	/**
	 * One varp's whole value. 0 for an index out of range, and for any index at all before there
	 * is a world - the client throws its varps away on logout, and an overlay can outlive that.
	 */
	public int getVarp(int id) {
		int[] varps = this.client.varps;
		return varps == null || id < 0 || id >= varps.length ? 0 : varps[id];
	}

	/**
	 * Whether the server has sent this varp since you logged in (client API 17). A varp the content
	 * does not mark {@code transmit=yes} never arrives, and {@link #getVarp} reads 0 for it - the same
	 * 0 a sent varp has when it is 0. The server sends every transmitted varp at login, zeros
	 * included, so once you are in game false means this server does not send it, and a plugin
	 * should fall back to whatever else it has.
	 */
	public boolean isVarpSent(int id) {
		boolean[] sent = this.client.varpSent;
		return sent != null && id >= 0 && id < sent.length && sent[id];
	}

	/** How many varbits this cache defines. */
	public int getVarbitCount() {
		VarbitType[] all = VarbitType.field1760;
		return all == null ? 0 : all.length;
	}

	/**
	 * Whether this cache has an entry for the varbit at all. Worth asking before believing a 0:
	 * an id past the end of the table and a varbit that is honestly zero both read 0.
	 *
	 * It answers for the TABLE, not for the content: varbit.dat gives every id up to its count
	 * an entry, so this separates a real id from one somebody made up, and cannot tell you that
	 * a real id is one the server never sends.
	 */
	public boolean hasVarbit(int id) {
		return varbitType(id) != null;
	}

	/**
	 * One varbit's value - the bits it covers, shifted down to zero, so a three-bit varbit at its
	 * highest reads 7 rather than some multiple of eight. 0 for an id this cache does not define.
	 */
	public int getVarbit(int id) {
		VarbitType bit = varbitType(id);
		if (bit == null) {
			return 0;
		}
		return decodeVarbit(this.getVarp(bit.field1762), bit.field1763, bit.field1764);
	}

	/** The cache's entry for a varbit, or null for an id it does not define. */
	private static VarbitType varbitType(int id) {
		VarbitType[] all = VarbitType.field1760;
		return all == null || id < 0 || id >= all.length ? null : all[id];
	}

	/**
	 * The bits of a varp from lsb to msb INCLUSIVE, shifted down to zero.
	 *
	 * Static and separate because it is the one part of this that can be wrong invisibly. A mask
	 * one bit short reads a four-bit patch stage as its lower three bits - still a number, still
	 * a plausible patch stage, and nothing anywhere throws. Being a pure function, it is tested
	 * as one.
	 *
	 * THE MASK IS THE CLIENT'S OWN TABLE, not a copy of it: the same one LocType and NpcType read
	 * when they pick a model by varbit. Its last entry is -1 - every bit set - which is what a
	 * varbit spanning a whole varp needs, and what a hand-written (1 << 32) - 1 gets wrong.
	 *
	 * The shift is arithmetic, matching the client. That looks like a bug for a negative varp and
	 * is not: the sign bits it drags down land above the mask's top bit for every range msb can
	 * hold, so the mask clears all of them again.
	 */
	static int decodeVarbit(int varp, int lsb, int msb) {
		int[] masks = Client.VARBIT_MASKS;
		if (masks == null || lsb < 0 || msb < lsb || msb > 31 || msb - lsb >= masks.length) {
			return 0;
		}
		return varp >> lsb & masks[msb - lsb];
	}

	// ------------------------------------------------------------------ the player's inventory

	/*
	 * THE TWENTY-EIGHT SLOTS, as the client has them.
	 *
	 * The server binds the player's inventory to one interface component at login - the content's
	 * login script runs `inv_transmit(inv, inventory:inv)` - and keeps it up to date from then
	 * on, whatever tab is open and whether or not the bank is. So this reads that component.
	 *
	 * SLOTS, NOT A SHOPPING LIST. Slot order is what the player arranged, what a drop takes from,
	 * and the whole point of anti-drag, so it is kept: an empty slot in the middle reads empty
	 * rather than closing the gap up.
	 */

	/**
	 * The component the inventory is transmitted to, as the content's interface.pack numbers it
	 * (`3214=inventory:inv`).
	 *
	 * A NUMBER FROM THE CACHE, WHICH IS WHY IT IS HERE. Which component holds the inventory is
	 * knowledge about this revision's interfaces, the same kind as which sprite sheet holds a
	 * skill icon, and it belongs to the client rather than to every plugin that wants to know
	 * what it is carrying. If the content ever renumbers its interfaces this is the one line that
	 * moves, and the symptom would be an inventory that reads empty for everybody.
	 */
	private static final int INVENTORY_COM = 3214;

	/**
	 * The component the WORN equipment is transmitted to (`1688=wornitems:worn`), for the same
	 * reason the one above is here.
	 *
	 * Worn is not carried, and a plugin that asks "has the player got this" usually means both:
	 * an amulet round your neck is not in the bag, and a quest that handed you a disguise you
	 * are now wearing has still handed it to you.
	 */
	private static final int WORN_COM = 1688;

	/** How many slots the inventory has - 28 in game, 0 before there is a cache to ask. */
	public int getInventorySize() {
		int[] ids = inventoryObjIds();
		return ids == null ? 0 : ids.length;
	}

	/**
	 * The obj in a slot, or -1 for an empty slot and for a slot out of range.
	 *
	 * -1 rather than 0 because 0 is a real obj id in this cache, so a plugin that treated 0 as
	 * empty would be right about the slot and wrong about the item.
	 */
	public int getInventoryObjId(int slot) {
		int[] ids = inventoryObjIds();
		if (ids == null || slot < 0 || slot >= ids.length) {
			return -1;
		}
		return decodeSlotObj(ids[slot]);
	}

	/** How many are in a slot: 1 for anything unstackable, 0 for an empty slot. */
	public int getInventoryObjCount(int slot) {
		int[] ids = inventoryObjIds();
		int[] counts = inventoryObjCounts();
		if (ids == null || counts == null || slot < 0 || slot >= ids.length || slot >= counts.length) {
			return 0;
		}
		return decodeSlotObj(ids[slot]) == -1 ? 0 : counts[slot];
	}

	/** How many of an obj the player is carrying in total, adding up every stack of it. */
	public int countObj(int objId) {
		int[] ids = inventoryObjIds();
		int[] counts = inventoryObjCounts();
		if (ids == null || counts == null || objId < 0) {
			return 0;
		}
		int total = 0;
		for (int slot = 0; slot < ids.length && slot < counts.length; slot++) {
			if (decodeSlotObj(ids[slot]) == objId) {
				total += counts[slot];
			}
		}
		return total;
	}

	/** Whether any slot holds the obj at all. */
	public boolean hasObj(int objId) {
		return this.countObj(objId) > 0;
	}

	/**
	 * How many of an obj the player is WEARING, which the inventory count cannot see.
	 *
	 * The equipment is its own transmitted component, so a worn item is in neither the bag nor
	 * {@link #countObj}. A plugin asking whether somebody has a thing nearly always means either
	 * - see {@link #countObjCarriedOrWorn}.
	 */
	public int countWornObj(int objId) {
		Component com = component(WORN_COM);
		if (!Component.holdsInv(com) || objId < 0) {
			return 0;
		}
		int total = 0;
		for (int slot = 0; slot < com.invSlotObjId.length && slot < com.invSlotObjCount.length; slot++) {
			if (decodeSlotObj(com.invSlotObjId[slot]) == objId) {
				total += com.invSlotObjCount[slot];
			}
		}
		return total;
	}

	/** In the bag or on the body: how many of an obj the player has about them. */
	public int countObjCarriedOrWorn(int objId) {
		return this.countObj(objId) + this.countWornObj(objId);
	}

	/**
	 * An obj's name, e.g. "Rune scimitar", or "" for an id this cache has no name for.
	 *
	 * Here so that a plugin reading the inventory does not have to reach into ObjType for the one
	 * thing it wants from it. {@link GroundItem} already carries its own name for the same reason.
	 */
	public String getObjName(int objId) {
		ObjType type = objType(objId);
		return type == null || type.field811 == null ? "" : type.field811;
	}

	/**
	 * What one of an obj is worth: its value in the cache, the figure a general store starts from
	 * and high alchemy pays 60% of. 0 for an id the cache does not have.
	 *
	 * THE ONLY PRICE THE CLIENT HAS. There is no Grand Exchange here and the Trading Post's prices
	 * live on the server, so this is what a loot tracker can add up - the same number the ground
	 * items plugin's value rules already use.
	 */
	public int getObjValue(int objId) {
		ObjType type = objType(objId);
		return type == null ? 0 : type.field827;
	}

	/**
	 * How many objs this cache defines. Indices below this are safe to pass to the rest.
	 *
	 * Here so a plugin can WALK the obj table rather than be told an id. A page that wants the
	 * picture of a crop knows what the cache calls it - "Watermelon" - and not what number it
	 * is, and a number written into a plugin is a number that moves when the content is
	 * repacked.
	 */
	public int getObjCount() {
		int[] offsets = ObjType.field824;
		return offsets == null ? 0 : offsets.length;
	}

	/**
	 * An item's picture as the game draws it in an inventory slot, stack number and all, or null
	 * for an id this cache has no art for.
	 *
	 * THE COUNT IS PART OF THE PICTURE. The cache draws the yellow number into the icon itself
	 * above one, which is why this takes a count rather than handing back a bare image for a
	 * page to write a number next to: done here it is the game's own numeral, in the game's own
	 * colours and position, and a page showing a drop looks like the drop.
	 *
	 * Pass 1 for a single item. The icons are cached by the client, so asking every frame is
	 * what the game itself does.
	 */
	public Sprite getObjIcon(int objId, int count) {
		if (objType(objId) == null) {
			return null;
		}
		try {
			return Sprite.of(ObjType.method230(0, count, objId));
		} catch (RuntimeException noArt) {
			// A model this cache cannot build is not a reason to take a page down.
			return null;
		}
	}

	/**
	 * The client stores a slot's obj as its id PLUS ONE, so that a zero can mean empty.
	 *
	 * Static and separate for the same reason as {@link #decodeVarbit}: forgetting the plus one
	 * does not fail, it hands back the obj one id below the real one. In this cache that is a
	 * perfectly ordinary item with a perfectly ordinary name, so the only symptom is a plugin
	 * quietly talking about the wrong thing.
	 */
	static int decodeSlotObj(int raw) {
		return raw <= 0 ? -1 : raw - 1;
	}

	/** The inventory component, or null before the cache is loaded or after it is thrown away. */
	private static Component inventoryCom() {
		Component[] types = Component.types;
		byte[][] data = Component.data;
		if (types == null || data == null || INVENTORY_COM >= types.length || INVENTORY_COM >= data.length) {
			return null;
		}
		if (types[INVENTORY_COM] == null && data[INVENTORY_COM] == null) {
			// Not decoded yet, and nothing to decode it from - Component.get would throw.
			return null;
		}
		return Component.get(INVENTORY_COM);
	}

	private static int[] inventoryObjIds() {
		Component com = inventoryCom();
		return com == null ? null : com.invSlotObjId;
	}

	private static int[] inventoryObjCounts() {
		Component com = inventoryCom();
		return com == null ? null : com.invSlotObjCount;
	}

	/** The cache's entry for an obj, or null for an id it does not define. */
	private static ObjType objType(int id) {
		int[] offsets = ObjType.field824;
		if (offsets == null || id < 0 || id >= offsets.length) {
			return null;
		}
		return ObjType.get(id);
	}

	// ------------------------------------------------------------------ an open window

	/*
	 * THE WINDOW IN THE MIDDLE OF THE SCREEN, and the three questions a plugin drawing on one
	 * has to ask: which window is it, what is in its grid, and where on screen is a given cell.
	 *
	 * ADDED FOR THE PUZZLE BOX and kept general, because none of it is about clues: the three
	 * answers are the same shape for a bank, a shop or a trade. What a component id MEANS is
	 * the plugin's business - the puzzle box's two ids are generated into PuzzlePieces from the
	 * content's interface.pack, not written down here - and this answers only what is true of
	 * the window on screen right now.
	 */

	/** Which interface is open over the game view, or -1 when the player can see the world. */
	public int getOpenInterfaceId() {
		return this.client.viewportInterfaceId;
	}

	/**
	 * What is in an inventory component, slot by slot, or null when it is not one.
	 *
	 * -1 for an empty slot, for the reason {@link #getInventoryObjId} gives: 0 is a real obj in
	 * this cache. The array is a copy, so a plugin holding it cannot be surprised by the next
	 * packet, and cannot write into the client's.
	 */
	public int[] getInvSlots(int comId) {
		Component com = component(comId);
		if (!Component.holdsInv(com)) {
			return null;
		}
		int[] out = new int[com.invSlotObjId.length];
		for (int slot = 0; slot < out.length; slot++) {
			out[slot] = decodeSlotObj(com.invSlotObjId[slot]);
		}
		return out;
	}

	/**
	 * Where one cell of an open window's inventory grid is, as {x, y, width, height}.
	 *
	 * IN THE SAME COORDINATES AN OVERLAY DRAWS IN, which is the only reason this is worth a
	 * method: the client draws the main interface inside draw3DEntityElements against the
	 * viewport's raster, and the LAYER_SCREEN overlay pass runs a few lines later against the
	 * same one. So an overlay can take these numbers and draw on the window.
	 *
	 * Null when nothing is open, when that component is not in what is open, or when it is not
	 * a grid. A plugin calls this per frame and must cope with the window closing under it.
	 */
	public int[] getInvCellBounds(final int comId, final int cell) {
		// read against what is drawn: the OSRS bank, taller in resizable mode, is stretched around it
		return this.client.inMainInterfaceLayout(() -> {
			int[] origin = this.client.mainInterfaceOrigin();
			Component open = origin == null ? null : component(this.client.viewportInterfaceId);
			return open == null ? null : this.cellBounds(open, origin[1], origin[0], comId, cell);
		});
	}

	/**
	 * Where one cell of the inventory is on the SIDEBAR, as {x, y, width, height}, or null when
	 * the inventory tab is not the one showing.
	 *
	 * In the sidebar's own coordinates, which is what an {@link Overlay#LAYER_SIDEBAR} overlay
	 * draws in. Null is the ordinary answer and not an error: the player has the skills tab open,
	 * or a shop has taken the panel over, and there is nothing to mark.
	 */
	public int[] getSidebarInvCellBounds(int cell) {
		int root = this.client.sidebarInterfaceId != -1 ? this.client.sidebarInterfaceId
			: this.client.selectedTab >= 0 && this.client.selectedTab < this.client.tabInterfaceId.length
				? this.client.tabInterfaceId[this.client.selectedTab] : -1;
		Component open = root == -1 ? null : component(root);
		return open == null ? null : this.cellBounds(open, 0, 0, INVENTORY_COM, cell);
	}

	/** The shared half of the two above: walk the open tree for the grid, then index into it. */
	private int[] cellBounds(Component open, int originY, int originX, int comId, int cell) {
		Component com = component(comId);
		if (!Component.holdsInv(com) || com.width <= 0 || cell < 0 || cell >= com.width * com.height) {
			return null;
		}
		int[] at = new int[2];
		if (!locate(originY, originX, open, 0, comId, at)) {
			return null;
		}
		int x = at[0] + (com.marginX + CELL) * (cell % com.width);
		int y = at[1] + (com.marginY + CELL) * (cell / com.width);
		// The first twenty cells can each be nudged off the grid - 377 uses it for the equipment
		// window, where the slots are not in rows at all.
		if (cell < 20 && com.invSlotOffsetX != null && com.invSlotOffsetY != null
			&& cell < com.invSlotOffsetX.length && cell < com.invSlotOffsetY.length) {
			x += com.invSlotOffsetX[cell];
			y += com.invSlotOffsetY[cell];
		}
		return new int[] { x, y, CELL, CELL };
	}

	/** An item slot is 32 by 32, which is what the interface geometry is laid out in. */
	private static final int CELL = 32;

	/**
	 * Asks the client to repaint the sidebar this frame.
	 *
	 * THE SIDEBAR IS CACHED. The client redraws it when something it owns changes - an item
	 * moves, a tab is clicked, the mouse is over it - and otherwise leaves the raster alone, so
	 * an {@link Overlay#LAYER_SIDEBAR} overlay draws only in those frames and a mark would come
	 * and go with the mouse. A plugin that wants its mark to stay calls this on a tick while it
	 * has something to draw, which costs a 190x261 repaint in those frames and nothing in any
	 * other.
	 */
	public void requestSidebarRedraw() {
		this.client.redrawSidebar = true;
	}

	// ------------------------------------------------------------------ the dialogue on screen

	/**
	 * The lines of the "Select an Option" box, in the order they are drawn, or empty.
	 *
	 * The client already knows this shape and uses it for the number-key hotkey: multi2 to multi5
	 * are the four option interfaces, and an option's component is the open interface's id plus
	 * one plus its place. Asked the same way here, through the client's own
	 * dialogueOptionCount, so a plugin marking a line and the hotkey pressing one can never
	 * disagree about which line is which.
	 *
	 * Empty whenever there is no option box: an ordinary conversation, a level-up, nothing open.
	 */
	public List<String> getDialogueOptions() {
		List<String> out = new ArrayList<String>();
		int open = this.client.chatInterfaceId;
		int n = this.client.dialogueOptionCount(open);
		if (n <= 0) {
			return out;
		}
		for (int i = 1; i <= n; i++) {
			Component com = component(open + 1 + i);
			out.add(com == null || com.text == null ? "" : com.text);
		}
		return out;
	}

	/**
	 * Whether a conversation is open in the chatbox: an npc talking, a player talking back, an
	 * option box, a level-up - anything the chat area has been given over to.
	 *
	 * WHAT IT IS FOR. A talk is the one step in a quest that leaves no trace: nothing arrives in
	 * the bag and no flag moves, so the only way to know a conversation happened is to watch one
	 * happen. Open and then closed is a conversation that ran its course.
	 *
	 * It is the chatbox and not {@link #getOpenInterfaceId()}, which is the full-screen window a
	 * bank or a shop takes.
	 */
	public boolean isDialogueOpen() {
		return this.client.chatInterfaceId != -1;
	}

	/**
	 * Where one of those lines sits, in the CHAT AREA's coordinates, for an
	 * {@link Overlay#LAYER_CHAT} overlay. Null for an index that is not on screen.
	 *
	 * Taken from the option component's own geometry rather than by measuring its text: the
	 * interface says how wide a line's box is, and a mark drawn around the letters would be a
	 * different shape on every option.
	 */
	public int[] getDialogueOptionBounds(int index) {
		int open = this.client.chatInterfaceId;
		int n = this.client.dialogueOptionCount(open);
		if (index < 0 || index >= n) {
			return null;
		}
		Component layer = component(open);
		int comId = open + 1 + (index + 1);
		Component com = component(comId);
		if (layer == null || com == null) {
			return null;
		}
		int[] at = new int[2];
		if (!locate(Client.CHAT_IF_Y, Client.CHAT_IF_X, layer, 0, comId, at)) {
			return null;
		}
		return new int[] { at[0], at[1], com.width, com.height };
	}

	/**
	 * Asks the client to repaint the chatbox this frame, as
	 * {@link #requestSidebarRedraw()} does for the sidebar and for the same reason: the chat
	 * raster is kept between frames, so a mark on an option that nothing else is disturbing
	 * would flicker with the mouse.
	 */
	public void requestChatRedraw() {
		this.client.redrawChatback = true;
	}

	/**
	 * The website's address, without a trailing slash (Client.SITE_URL). Where the hiscores are,
	 * so a plugin reading them asks the same site the client's own ::vote and ::hiscores open.
	 */
	public String getSiteUrl() {
		return Client.SITE_URL;
	}

	/** Opens a plugin's page on the sidebar. See {@link Plugin#openPanel()}. */
	void openPanelFor(String pluginKey) {
		if (this.manager != null) {
			this.manager.openPanel(pluginKey);
		}
	}

	/**
	 * Walk the open window for a component, accumulating where it lands.
	 *
	 * THE SAME SUMS Client.drawInterfaceLayer DOES, in the same order: a child sits at its
	 * parent's childX/childY plus its own offset, less whatever the parent is scrolled by. A
	 * second copy of that arithmetic is a thing to keep in step, and the alternative - having
	 * the draw record where it put everything - costs every frame to answer a question a
	 * plugin asks once.
	 */
	private static boolean locate(int y, int x, Component layer, int scroll, int comId, int[] out) {
		if (layer.type != 0 || layer.children == null) {
			return false;
		}
		for (int i = 0; i < layer.children.length; i++) {
			Component child = component(layer.children[i]);
			if (child == null) {
				continue;
			}
			int childX = layer.childX[i] + x + child.field710;
			int childY = layer.childY[i] + y - scroll + child.field741;
			if (child.id == comId) {
				out[0] = childX;
				out[1] = childY;
				return true;
			}
			if (child.type == 0 && locate(childY, childX, child, child.field713, comId, out)) {
				return true;
			}
		}
		return false;
	}

	/** A component by id, or null for one this cache has never heard of. */
	private static Component component(int comId) {
		Component[] types = Component.types;
		byte[][] data = Component.data;
		if (comId < 0 || types == null || data == null
			|| comId >= types.length || comId >= data.length
			|| (types[comId] == null && data[comId] == null)) {
			return null;
		}
		try {
			return Component.get(comId);
		} catch (RuntimeException undecodable) {
			return null;
		}
	}

	// ------------------------------------------------------------------ the world map

	/**
	 * Mark a spot on the world map, with a word for it.
	 *
	 * THE PLUGIN KNOWS WHERE, THE CLIENT KNOWS HOW TO DRAW IT, which is the same split as
	 * everything else here. A clue scroll's dig spot is a fact about the player's bag and a
	 * table generated from the content - neither of which the client has any business knowing -
	 * and a ring drawn at the right pixel of a window that may not be open yet is entirely the
	 * client's business.
	 *
	 * THERE IS ONE MARK. A second plugin calling this replaces the first one's, and that is
	 * worth saying out loud rather than hiding: one is what the map has needed so far, and
	 * keying them by plugin is the obvious thing to do on the day a second one wants one.
	 *
	 * Pass a negative x to take the mark away.
	 */
	public void markWorldMap(int x, int z, int level, String label) {
		this.client.mapMarkX = x;
		this.client.mapMarkZ = z;
		this.client.mapMarkLevel = level;
		this.client.mapMarkLabel = label == null ? "" : label;
	}

	/** Whether there is a mark on the world map at the moment, and where. */
	public int[] getWorldMapMark() {
		return new int[] { this.client.mapMarkX, this.client.mapMarkZ, this.client.mapMarkLevel };
	}

	/**
	 * Map round: a layer of points on the world map, each with a tooltip, replacing any layer of
	 * the same name. An empty or null list takes the layer off.
	 *
	 * NOT THE MARK. The mark above is one spot, and a second plugin's replaces the first's; a
	 * layer is any number of points and is keyed by name, so two plugins only collide if they
	 * pick the same one. Prefix it with the plugin's own key. The title is what the map's corner
	 * key calls it, and the colour what its points are drawn in unless a point says otherwise.
	 *
	 * Drawn by the map window on its own thread from a copy, so this can be called from any
	 * handler; it is cheap enough for a tick but there is no need - set it when it changes, and
	 * take it off in shutDown, because nothing else will.
	 */
	public void setWorldMapLayer(String layer, String title, int colour, java.util.List<WorldMapPoint> points) {
		java.util.List<jagex2.client.worldmap.MapLayers.Point> out =
			new java.util.ArrayList<jagex2.client.worldmap.MapLayers.Point>();
		if (points != null) {
			for (int i = 0; i < points.size(); i++) {
				WorldMapPoint p = points.get(i);
				if (p != null) {
					out.add(new jagex2.client.worldmap.MapLayers.Point(p.x, p.z, p.level, p.colour, p.lines));
				}
			}
		}
		jagex2.client.worldmap.MapLayers.set(layer, title, colour, out);
	}

	/** Map round: takes a layer {@link #setWorldMapLayer} put on the map off it again. */
	public void clearWorldMapLayer(String layer) {
		jagex2.client.worldmap.MapLayers.remove(layer);
	}

	// ------------------------------------------------------------------ chat

	/**
	 * Puts a game message in the chatbox, as the client's own features do. Nothing is sent to the
	 * server - this is the plugin talking to the player, not the player talking to anyone.
	 */
	public void addChatMessage(String message) {
		if (message != null) {
			this.client.addMessage("", message, 0);
		}
	}

	/**
	 * How long must pass between two notifications, in milliseconds.
	 *
	 * SHARED BY EVERY PLUGIN, not one allowance each. There is a single PluginContext, so there
	 * is nothing here to attribute a call to - and the player does not care which plugin is
	 * shouting, only that something is. One spammy plugin can therefore drown out a well behaved
	 * one for a second and a half at a time, which is a worse answer than per-plugin budgets and
	 * a much better one than a tray balloon every frame.
	 */
	private static final long NOTIFY_EVERY_MS = 1500L;

	/**
	 * And between two sounds. Shorter, because a sound effect IS short and a plugin marking two
	 * things a quarter of a second apart is reasonable where two popups would not be.
	 */
	private static final long SOUND_EVERY_MS = 250L;

	private long lastNotify;
	private long lastSound;

	/**
	 * Tells the player something: a line in the chatbox, and a desktop notification if they are
	 * not looking at the game.
	 *
	 * The chat line always happens. The desktop half only fires when the window is unfocused -
	 * popping a tray balloon at someone who is already watching the screen is how a useful
	 * feature becomes an irritating one - and only if they have left desktop notifications on.
	 *
	 * RATE LIMITED, and silently. A plugin that calls this every tick gets one notification
	 * every {@value #NOTIFY_EVERY_MS}ms and no error, because the alternative is either a
	 * notification every frame or an exception thrown out of a game handler for something that
	 * is not the plugin's mistake so much as its enthusiasm.
	 *
	 * Nothing is sent to the server. This is the plugin talking to the player.
	 */
	public void notify(String message) {
		this.notify(null, message);
	}

	/** The same, with a title for the desktop notification. The chat line is just the message. */
	public void notify(String title, String message) {
		if (message == null || message.length() == 0) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now - this.lastNotify < NOTIFY_EVERY_MS) {
			return;
		}
		this.lastNotify = now;
		this.addChatMessage(message);
		jagex2.client.Notifier.desktop(title, message, this.client.hasFocus);
	}

	/**
	 * Plays one of the game's own sound effects, by its id in the cache.
	 *
	 * VALIDATED BEFORE IT IS QUEUED, and that is not politeness. An id with no sound behind it
	 * makes the client's audio loop throw, and its catch for that reports the failure TO THE
	 * SERVER - so an unchecked id here would be a plugin causing a packet to be sent, which is
	 * the one thing the plugin API does not do. A bad id is dropped and logged instead.
	 *
	 * Rate limited like {@link #notify}, and bounded again by the client's own fifty-sound queue.
	 * Does nothing when the player has sound effects turned off, which is the answer they already
	 * gave to this question.
	 */
	public void playSound(int id) {
		if (!this.client.waveEnabled || Client.lowMem) {
			return;
		}
		if (id < 0 || id >= jagex2.sound.Wave.field1471.length
			|| jagex2.sound.Wave.field1471[id] == null) {
			DevLog.log("PLUGIN", "a plugin asked for sound " + id + ", which this cache has none of");
			return;
		}
		long now = System.currentTimeMillis();
		if (now - this.lastSound < SOUND_EVERY_MS) {
			return;
		}
		this.lastSound = now;
		// The same queue the server's own SYNTH_SOUND fills, and the same cap on it.
		if (this.client.waveCount < this.client.waveIds.length) {
			this.client.waveIds[this.client.waveCount] = id;
			this.client.waveLoops[this.client.waveCount] = 0;
			this.client.waveDelay[this.client.waveCount] = 0;
			this.client.waveCount++;
		}
	}

	/** Whether this cache has a sound under that id, so a plugin can offer only ones that work. */
	public boolean hasSound(int id) {
		return id >= 0 && id < jagex2.sound.Wave.field1471.length
			&& jagex2.sound.Wave.field1471[id] != null;
	}

	// ------------------------------------------------------------------ asking the client to act

	/**
	 * Closes whatever interface is open - a bank, a shop, a dialogue - as the client's own
	 * Escape handling does. Nothing is sent to the server; this is the client putting its own
	 * windows away.
	 */
	public void closeInterfaces() {
		this.client.closeInterfaces();
	}

	/**
	 * How long a click must be held on an item before it starts dragging, in client cycles of
	 * 20ms. Five is what the client does on its own.
	 *
	 * A SETTING, NOT A CALL. The client turns a held click into a drag deep inside its input
	 * loop, in a method no event could usefully fire from, so a plugin says what it wants and
	 * the loop reads it - which also means a plugin that is turned off must put it back, as
	 * AntiDragPlugin does in shutDown(). Values outside 1..100 cycles are clamped: nothing a
	 * plugin passes here may make dragging impossible.
	 */
	public void setDragDelay(int cycles) {
		this.client.pluginDragCycles = cycles < 1 ? 1 : cycles > 100 ? 100 : cycles;
	}

	/** The hold a drag currently needs, in client cycles. */
	public int getDragDelay() {
		return this.client.pluginDragCycles;
	}

	/**
	 * Keeps the green the cache ships the opened Barrows doors in, so the one that will open for
	 * you stands out from the five that will not.
	 *
	 * DELIBERATELY THIS SPECIFIC. The recolour is chosen while a loc type is being DECODED, far
	 * below any frame or event, and the only thing that can be said at that point is yes or no.
	 * A general "recolour this loc" API would be a much bigger promise than the one feature that
	 * wants it, so this says exactly what it does. Changing it throws away the decoded types and
	 * built models, so the next frame builds the doors the new way.
	 */
	public void setBarrowsDoorsHighlighted(boolean highlighted) {
		jagex2.config.LocType.setBarrowsDoorsHighlighted(highlighted);
	}

	// ------------------------------------------------------------------ the right-click menu

	/**
	 * Whether the right-click menu is open on screen.
	 *
	 * Not "is there a menu" - there is always a menu, rebuilt every frame as the list of options
	 * a click would produce. This is whether the player has one OPEN in front of them, which is
	 * the question an overlay near the cursor has to ask: while a menu is open, the thing a LEFT
	 * click would do is not the thing the player is about to do.
	 */
	public boolean isMenuOpen() {
		return this.client.menuVisible;
	}

	/** Number of entries, including "Cancel" at index 0. */
	public int getMenuSize() {
		return this.client.menuSize;
	}

	/**
	 * An entry's text, tags and all, or "" out of range.
	 *
	 * ENTRIES ARE STORED UPSIDE DOWN. Index 0 is "Cancel" and the LAST entry is the one at the top
	 * of the menu - the one a left click performs. {@link #getLeftClickIndex()} spells that out so
	 * no plugin has to remember it.
	 */
	public String getMenuOption(int index) {
		if (index < 0 || index >= this.client.menuSize) {
			return "";
		}
		String option = this.client.menuOption[index];
		return option == null ? "" : option;
	}

	/** The client's action id for an entry, or -1 out of range. */
	public int getMenuAction(int index) {
		return index < 0 || index >= this.client.menuSize ? -1 : this.client.menuAction[index];
	}

	public int getMenuParamA(int index) {
		return index < 0 || index >= this.client.menuSize ? 0 : this.client.menuParamA[index];
	}

	public int getMenuParamB(int index) {
		return index < 0 || index >= this.client.menuSize ? 0 : this.client.menuParamB[index];
	}

	public int getMenuParamC(int index) {
		return index < 0 || index >= this.client.menuSize ? 0 : this.client.menuParamC[index];
	}

	/**
	 * Whether an entry is the "Walk here" the client offers on any ground you can reach.
	 *
	 * It has no target tag, so it cannot be found by reading the text - and a plugin reordering
	 * the menu needs to know where it is, because "always walk here" is a thing people set.
	 */
	public boolean isWalkHere(int index) {
		return this.getMenuAction(index) == Client.WALK_HERE_ACTION;
	}

	/** Index of the entry a left click would perform, or -1 when there is nothing but Cancel. */
	public int getLeftClickIndex() {
		return this.client.menuSize < 2 ? -1 : this.client.menuSize - 1;
	}

	/**
	 * The client's own action id for taking something off the floor.
	 *
	 * Private, and asked about through {@link #isGroundItemTake(int)}, because 684 is a number out
	 * of a decompiled switch and not a thing a plugin should be written against - it is exactly the
	 * sort of internal the whole context exists to keep out of plugins.
	 */
	private static final int TAKE_ACTION = 684;

	/** Whether this menu entry is "Take" on something lying on the floor. */
	public boolean isGroundItemTake(int index) {
		return this.getMenuAction(index) == TAKE_ACTION;
	}

	/**
	 * Draws one menu row in this colour instead of white. 0 puts it back.
	 *
	 * ONLY THE COLOUR. There is deliberately no way to change a row's text or its action: a plugin
	 * that could relabel a row could put "Bank" where "Attack" is, and the line the whole API is
	 * drawn on is that a plugin draws and reads while the client owns input.
	 *
	 * Set it from a {@link jagex2.client.plugin.event.MenuBuilt} handler. The overrides are
	 * cleared every frame the menu is rebuilt, because an index means nothing once the list has
	 * been rebuilt - so this has to be set again each time, which is also why a handler for it
	 * should do as little as possible.
	 *
	 * Hovering a row still highlights it, override or not. A recoloured row that stopped
	 * responding to the cursor would have traded a colour for the one piece of feedback that says
	 * which row is about to be clicked.
	 */
	public void setMenuColour(int index, int rgb) {
		if (index >= 0 && index < this.client.menuSize && index < this.client.menuColour.length) {
			this.client.menuColour[index] = rgb;
		}
	}

	/**
	 * Moves an entry to the bottom of the menu, keeping everything else in order.
	 *
	 * THE BOTTOM IS INDEX 1, NOT THE END OF THE ARRAY. The menu draws backwards - menuRowIndex is
	 * menuSize - 1 - p - so the HIGHEST index is the top row and the one a left click runs, and
	 * index 0 is Cancel, which stays at the bottom. "Deprioritise" therefore means moving down
	 * toward 1, which is the opposite of what the array makes it look like.
	 *
	 * Built on swapMenuEntries, so an entry's action and parameters travel with its text.
	 */
	public void deprioritiseMenuEntry(int index) {
		if (index <= 1 || index >= this.client.menuSize) {
			return;
		}
		for (int at = index; at > 1; at--) {
			this.swapMenuEntries(at, at - 1);
		}
	}

	/**
	 * Exchanges two entries, keeping each one's action, parameters and colour with its text.
	 *
	 * THE COLOUR TRAVELS TOO. Overrides are stored by index, so a plugin that recoloured a row and
	 * then moved it would have left the colour on whatever row took its place - and the two
	 * settings that want this are on the same handler, so that is the ordinary case rather than a
	 * corner of it.
	 */
	public void swapMenuEntries(int a, int b) {
		int size = this.client.menuSize;
		if (a == b || a < 0 || b < 0 || a >= size || b >= size) {
			return;
		}
		String option = this.client.menuOption[a];
		this.client.menuOption[a] = this.client.menuOption[b];
		this.client.menuOption[b] = option;
		int action = this.client.menuAction[a];
		this.client.menuAction[a] = this.client.menuAction[b];
		this.client.menuAction[b] = action;
		int paramA = this.client.menuParamA[a];
		this.client.menuParamA[a] = this.client.menuParamA[b];
		this.client.menuParamA[b] = paramA;
		int paramB = this.client.menuParamB[a];
		this.client.menuParamB[a] = this.client.menuParamB[b];
		this.client.menuParamB[b] = paramB;
		int paramC = this.client.menuParamC[a];
		this.client.menuParamC[a] = this.client.menuParamC[b];
		this.client.menuParamC[b] = paramC;
		if (a < this.client.menuColour.length && b < this.client.menuColour.length) {
			int colour = this.client.menuColour[a];
			this.client.menuColour[a] = this.client.menuColour[b];
			this.client.menuColour[b] = colour;
		}
	}

	/** Promotes an entry to the left click, leaving the rest of the menu as it was. */
	public void setLeftClick(int index) {
		this.swapMenuEntries(index, this.getLeftClickIndex());
	}

	// ------------------------------------------------------------------ the scene

	/** How many tiles the scene is across. The client's own grids are all 104 square. */
	private static final int SCENE_TILES = 104;

	/**
	 * Every piece of scenery in the scene whose id is one of these, at most one entry per loc.
	 *
	 * THE SCENE IS THE ONLY PLACE THIS LIVES. The client does not keep a list of locs: it keeps
	 * a 104x104 grid of squares, each with up to four slots - a wall, a wall decoration, a
	 * scenery entry and a ground decoration - and the id is packed into the top of each slot's
	 * bitfield. So "where are the obstacles" is a walk of the grid and nothing cheaper, which is
	 * why this takes the whole set of ids at once rather than answering one id at a time.
	 *
	 * ONCE PER LOC, NOT ONCE PER TILE. A multi-tile loc is stored against every square it
	 * covers; World3D.method302 only answers for the square it starts on, so a three-tile
	 * obstacle comes back as one entry with width 3 rather than three entries.
	 *
	 * THE LOC TYPE IS READ ONLY FOR MATCHES. LocType.method561 decodes into a twenty-slot
	 * cache, so asking it about every square in the scene would thrash that cache forty
	 * thousand times a call and decode most of them twice. Matches are few - a handful in a
	 * scene - so their sizes are cheap.
	 *
	 * COSTS A GRID WALK. Call it on a tick and keep the answer for the frames between; calling
	 * it per frame is the same answer computed fifty times a second.
	 *
	 * The ids array is not modified: it is copied before being sorted to search.
	 */
	public List<SceneLoc> findLocs(int[] ids) {
		List<SceneLoc> found = new ArrayList<SceneLoc>();
		if (ids == null || ids.length == 0 || this.client.scene == null) {
			return found;
		}
		int[] wanted = new int[ids.length];
		System.arraycopy(ids, 0, wanted, 0, ids.length);
		java.util.Arrays.sort(wanted);
		int level = this.client.currentLevel;
		for (int x = 0; x < SCENE_TILES; x++) {
			for (int z = 0; z < SCENE_TILES; z++) {
				this.keepLoc(found, wanted, level, x, z,
					this.client.scene.method300(level, x, z), SceneLoc.LAYER_WALL);
				this.keepLoc(found, wanted, level, x, z,
					this.client.scene.method301(x, level, z), SceneLoc.LAYER_WALL_DECOR);
				this.keepLoc(found, wanted, level, x, z,
					this.client.scene.method302(level, x, z), SceneLoc.LAYER_SCENERY);
				this.keepLoc(found, wanted, level, x, z,
					this.client.scene.method303(level, x, z), SceneLoc.LAYER_GROUND_DECOR);
			}
		}
		return found;
	}

	/** One slot of one square, kept if its id is wanted. See {@link #findLocs}. */
	private void keepLoc(List<SceneLoc> found, int[] wanted, int level, int x, int z, int packed,
			int layer) {
		if (packed == 0) {
			return;
		}
		// The id is the top of the bitfield, the same way Client.addLoc reads it.
		int id = packed >> 14 & 0x7FFF;
		if (java.util.Arrays.binarySearch(wanted, id) < 0) {
			return;
		}
		LocType type = LocType.method561(id);
		// TURNED WITH THE LOC. A three-by-one obstacle placed north-south covers three tiles of
		// z and one of x, and the type's own width and length are given unrotated - so a drawer
		// handed them raw outlines the wrong three tiles for half the obstacles in the game.
		// The rotation is the top two bits of the square's info byte, as Client.addLoc reads it.
		int info = this.client.scene.method304(level, x, z, packed);
		int rotation = info < 0 ? 0 : info >> 6 & 0x3;
		boolean turned = (rotation & 0x1) == 1;
		int width = turned ? type.field1629 : type.field1655;
		int length = turned ? type.field1655 : type.field1629;
		found.add(new SceneLoc(id, x, z, level, layer, rotation, width, length));
	}

	/**
	 * The npcs in the scene, nearest first.
	 *
	 * Reads the client's npcs[] through npcIds[], which is the only correct way round: npcs[] is
	 * 16384 long and mostly empty, and npcCount says how much of npcIds[] is live this tick. A
	 * plugin walking the array itself would read stale entries from npcs the server has since
	 * removed.
	 *
	 * An npc whose tile falls outside the 104x104 scene is left out. The client drops those too
	 * rather than drawing them - see pushPlayers - so a plugin that kept them would be projecting
	 * a position the scene cannot answer for, and getting a label in the corner of the screen.
	 *
	 * Allocates, so call it once a frame and walk the result.
	 */
	public List<Actor> getNpcs() {
		List<Actor> actors = new ArrayList<Actor>();
		if (Client.localPlayer == null) {
			return actors;
		}
		for (int i = 0; i < this.client.npcCount; i++) {
			int id = this.client.npcIds[i];
			if (id < 0 || id >= this.client.npcs.length) {
				continue;
			}
			ClientNpc npc = this.client.npcs[id];
			// field1370 is the config. It can be absent for a tick when an npc arrives before its
			// type does, and the client's own name lookup has the same "?" fallback.
			if (npc == null || !npc.method351() || npc.field1370 == null) {
				continue;
			}
			if (!inScene(npc.field1157, npc.field1158)) {
				continue;
			}
			// COPIED NOW, NOT HELD. NpcType.get hands out references into a 20-entry round-robin
			// cache and overwrites the oldest slot on a miss, so an npc's field1370 can come to
			// describe a different npc once more than 20 types are on screen. Reading it here, on
			// the game thread, is exactly what the client does for its own menu rows, so this is
			// no less correct than the game - but it is why Actor holds values and not a handle.
			// field1431 is the config id, a long only because NpcType.get compares it to a cache
			// key; the ids themselves are small.
			// The ID STAYS THE SHELL'S, which is what the server sent and what a plugin matches
			// on; only the words come from the child.
			NpcType shown = shown(npc.field1370);
			// Pest Control (level 15): field1143/field1144 are the health bar's two bytes from
			// the last hitsplat; field1144 is 0 until the first one arrives.
			actors.add(new Actor(shown.field1455, shown.field1442,
				(int) npc.field1370.field1431, npc.field1157, npc.field1158, npc.field1148, false,
				npc.field1144 > 0 ? npc.field1143 : -1, npc.field1144 > 0 ? npc.field1144 : -1));
		}
		sortByDistanceFromPlayer(actors);
		return actors;
	}

	/**
	 * The type a player actually sees for an npc, which for a multinpc is not the one it carries.
	 *
	 * A multinpc is ONE id whose name, combat level and right-click words live on a child chosen
	 * by a varp or varbit: the Feud's villagers, a quest npc that changes as the quest moves, a
	 * farmer with something different to say. The shell has none of that, and the name it carries
	 * is the config's placeholder - the literal four letters "null" - so a plugin reading the
	 * shell labelled the Feud's villager "null" over its head.
	 *
	 * The client resolves the child before it reads the name for its own right-click menu, so
	 * this is the same answer the game gives, taken the same way. Where it differs: the menu drops
	 * an npc whose varp selects no child at all, and here the shell is kept, because a marker with
	 * the step's own word on it beats no marker.
	 */
	private static NpcType shown(NpcType type) {
		if (type.field1425 == null) {
			return type;
		}
		NpcType child = type.method476();
		return child == null ? type : child;
	}

	/**
	 * The players in the scene, nearest first, the local player among them.
	 *
	 * The local player is NOT in playerIds[] - the client keeps it at LOCAL_PLAYER_INDEX and adds
	 * it separately - so it is added here, with Actor.self set. A plugin that wants only other
	 * people filters on that flag; one drawing a marker under its own feet wants it, and would
	 * otherwise have to reach for getWorldX and build half an Actor by hand.
	 *
	 * Allocates, so call it once a frame and walk the result.
	 */
	public List<Actor> getPlayers() {
		List<Actor> actors = new ArrayList<Actor>();
		ClientPlayer me = Client.localPlayer;
		if (me == null) {
			return actors;
		}
		if (inScene(me.field1157, me.field1158)) {
			actors.add(player(me, true));
		}
		for (int i = 0; i < this.client.playerCount; i++) {
			int id = this.client.playerIds[i];
			if (id < 0 || id >= this.client.players.length) {
				continue;
			}
			ClientPlayer other = this.client.players[id];
			if (other == null || other == me || !other.method351()) {
				continue;
			}
			if (!inScene(other.field1157, other.field1158)) {
				continue;
			}
			actors.add(player(other, false));
		}
		sortByDistanceFromPlayer(actors);
		return actors;
	}

	/** field1675 is the combat level; icons is kept out of the name on purpose. See Actor.name. */
	private static Actor player(ClientPlayer p, boolean self) {
		return new Actor(p.name, p.field1675, -1, p.field1157, p.field1158, p.field1148, self);
	}

	/** Whether a fine position lands on a tile the scene actually covers. */
	private static boolean inScene(int sceneX, int sceneZ) {
		int tileX = sceneX >> 7;
		int tileZ = sceneZ >> 7;
		return tileX >= 0 && tileX < 104 && tileZ >= 0 && tileZ < 104;
	}

	/**
	 * Nearest first, by squared distance from the player - no square root, because the ordering is
	 * the same and this runs over every actor in the scene every frame.
	 *
	 * Sorted because a plugin that draws only the closest few, or stops after the first match, has
	 * no other way to know which those are, and sorting a list it was already handed is wasted
	 * work done once per plugin instead of once here.
	 */
	private void sortByDistanceFromPlayer(List<Actor> actors) {
		final ClientPlayer me = Client.localPlayer;
		if (me == null || actors.size() < 2) {
			return;
		}
		final int fromX = me.field1157;
		final int fromZ = me.field1158;
		java.util.Collections.sort(actors, new java.util.Comparator<Actor>() {
			public int compare(Actor a, Actor b) {
				// Actor's own, so a plugin re-sorting a list it filtered gets the same order.
				return Actor.compareByDistance(a, b, fromX, fromZ);
			}
		});
	}



	/**
	 * What is lying on the ground within so many tiles of the player, a pile per tile.
	 *
	 * The scanning, the walk of each tile's stack and the merging of same-id drops are all done
	 * here, because every one of them is a detail of how this client stores a scene: objStacks
	 * is a three-deep array of LinkList walked tail-first, and a plugin that knew that would
	 * break the day it changed.
	 *
	 * Allocates a pile per occupied tile, so call it once a frame and walk the result rather
	 * than calling it per tile. Returns an empty list when logged out or when the radius is
	 * nonsense.
	 */
	public List<GroundItemPile> getGroundItemPiles(int radius) {
		List<GroundItemPile> piles = new ArrayList<GroundItemPile>();
		ClientPlayer self = Client.localPlayer;
		if (self == null || radius <= 0 || radius > 104) {
			return piles;
		}
		int level = this.client.currentLevel;
		if (this.client.objStacks == null || level < 0 || level >= this.client.objStacks.length) {
			return piles;
		}
		int centreX = self.field1157 >> 7;
		int centreZ = self.field1158 >> 7;
		int minX = Math.max(0, centreX - radius);
		int minZ = Math.max(0, centreZ - radius);
		int maxX = Math.min(103, centreX + radius);
		int maxZ = Math.min(103, centreZ + radius);

		for (int tileX = minX; tileX <= maxX; tileX++) {
			for (int tileZ = minZ; tileZ <= maxZ; tileZ++) {
				LinkList stack = this.client.objStacks[level][tileX][tileZ];
				if (stack == null) {
					continue;
				}
				List<GroundItem> items = this.readStack(stack);
				if (!items.isEmpty()) {
					piles.add(new GroundItemPile(tileX, tileZ, items));
				}
			}
		}
		return piles;
	}

	/**
	 * One tile's stack, merged by item id.
	 *
	 * Walked tail-first to match every other walk of objStacks in the client, which is what puts
	 * the top of the pile first.
	 */
	private List<GroundItem> readStack(LinkList stack) {
		List<GroundItem> items = new ArrayList<GroundItem>();
		for (ClientObj obj = (ClientObj) stack.tail(); obj != null; obj = (ClientObj) stack.prev()) {
			int id = obj.field873;
			int count = obj.field875;
			boolean merged = false;
			for (int i = 0; i < items.size(); i++) {
				if (items.get(i).id == id) {
					GroundItem was = items.get(i);
					items.set(i, new GroundItem(id, was.name, was.count + count, was.price, was.stackable));
					merged = true;
					break;
				}
			}
			if (merged) {
				continue;
			}
			try {
				ObjType type = ObjType.get(id);
				if (type == null || type.field811 == null) {
					continue;              // an item this cache has no name for: nothing to show
				}
				items.add(new GroundItem(id, type.field811, count, type.field827, type.field853));
			} catch (Throwable error) {
				// A decode that failed. One item missing beats an overlay that throws.
			}
		}
		return items;
	}

	// ------------------------------------------------------------------ what a loc looks like now

	/*
	 * A MULTILOC IS A LOC THAT CHANGES WITH A VARBIT. A door is open or shut, a farming patch is
	 * weeds or seedlings or a grown crop, and the cache holds the whole table: one child loc per
	 * value of the varbit, each with its own model, name, examine text and right-click options.
	 * The client resolves it every time it draws the thing.
	 *
	 * WHY A PLUGIN WANTS IT, and why it is worth a level of its own: the table is the only place
	 * that says what a state MEANS. A farming patch's state byte is 23, and the only thing in
	 * this client that knows 23 is a fully grown cabbage is the multiloc table - the crop names,
	 * the growth stages and the harvest option are all in the cache, and none of it is anywhere
	 * else. Without this a plugin would have to carry a copy of the server's crop tables and
	 * watch it rot.
	 *
	 * VALUES, NOT A HANDLE, like {@link Actor} and for the same reason: LocType.get hands out
	 * references into a 20-entry round-robin cache that recycles under you once more than 20
	 * types are looked at, so everything here is copied out on the spot.
	 *
	 * STILL A READ. Nothing here changes a loc, puts one anywhere, or clicks one.
	 */

	/** How many locs this cache defines. Indices below this are safe to pass to the rest. */
	public int getLocCount() {
		int[] offsets = LocType.field1612;
		return offsets == null ? 0 : offsets.length;
	}

	/**
	 * The varbit that chooses which form a multiloc takes, or -1 for a loc that is only ever
	 * itself.
	 *
	 * This is how a plugin FINDS the locs it cares about without being told their ids. Loc ids
	 * are assigned by whoever packed the interfaces and move when the content is renumbered;
	 * the varbit behind a farming patch is original cache data and does not.
	 */
	public int getLocVarbit(int locId) {
		LocType type = locType(locId);
		return type == null ? -1 : type.field1632;
	}

	/** The varp a multiloc uses directly, for the few that switch on a whole varp. -1 if none. */
	public int getLocVarp(int locId) {
		LocType type = locType(locId);
		return type == null ? -1 : type.field1635;
	}

	/**
	 * The loc the client would draw here right now: a multiloc resolved through its varbit, or
	 * the loc itself when it is not one. -1 when the current value picks nothing at all, which
	 * the cache uses for "draw no scenery" and is a real answer rather than an error.
	 */
	public int resolveLoc(int locId) {
		LocType type = locType(locId);
		if (type == null) {
			return -1;
		}
		int[] children = type.field1659;
		if (children == null) {
			return locId;
		}
		int value = type.field1632 != -1 ? this.getVarbit(type.field1632)
			: type.field1635 != -1 ? this.getVarp(type.field1635) : -1;
		return pickChild(children, value);
	}

	/**
	 * Which child of a multiloc a value selects, or -1 when it selects none.
	 *
	 * Static and separate for the same reason as {@link #decodeVarbit}: a table lookup with an
	 * off-by-one hands back a REAL loc, one state along. A farming patch would read as the
	 * growth stage either side of the one it is at, with the right name and a plausible
	 * picture, and nothing anywhere would throw.
	 *
	 * -1 is a real answer, not a failure: the cache uses an empty slot for "draw nothing here".
	 */
	static int pickChild(int[] children, int value) {
		return children == null || value < 0 || value >= children.length ? -1 : children[value];
	}

	/** A loc's name, e.g. "Herbs", or "" for one the cache has no name for. */
	public String getLocName(int locId) {
		LocType type = locType(locId);
		if (type == null || type.field1630 == null || "null".equals(type.field1630)) {
			return "";
		}
		return type.field1630;
	}

	/** A loc's examine text, or "" when it has none. */
	public String getLocDesc(int locId) {
		LocType type = locType(locId);
		if (type == null || type.field1637 == null) {
			return "";
		}
		return new String(type.field1637, StandardCharsets.ISO_8859_1);
	}

	/**
	 * One of a loc's right-click options, e.g. "Harvest", or "" for a slot it does not have.
	 *
	 * Slots are 0 to 4, as the cache numbers them. Worth more than it looks: whether a farming
	 * patch can be harvested is not a number anywhere, it is whether the form it is currently in
	 * offers Harvest.
	 */
	public String getLocOp(int locId, int slot) {
		LocType type = locType(locId);
		if (type == null || type.field1644 == null || slot < 0 || slot >= type.field1644.length) {
			return "";
		}
		String op = type.field1644[slot];
		return op == null ? "" : op;
	}

	/** The cache's entry for a loc, or null for an id it does not define. */
	private static LocType locType(int locId) {
		int[] offsets = LocType.field1612;
		if (offsets == null || locId < 0 || locId >= offsets.length) {
			return null;
		}
		return LocType.method561(locId);
	}

	// ------------------------------------------------------------------ keys held

	/**
	 * Whether Alt is held down right now.
	 *
	 * Read as a held key rather than from the key queue, because a held key auto-repeats and the
	 * queue cannot tell a genuine press from someone leaning on it.
	 */
	public boolean isAltHeld() {
		return this.client.actionKey[GameShell.KEY_ALT] == 1;
	}

	// ------------------------------------------------------------------ the cursor

	/**
	 * Where the cursor is, in the same viewport coordinates an overlay draws in, or -1 when it
	 * is not over the game at all.
	 *
	 * -1 rather than the last place it was: a plugin drawing something at the cursor should stop
	 * drawing it when the cursor leaves, and "the last known position" is how a tooltip gets
	 * stranded in a corner.
	 */
	public int getMouseX() {
		return this.client.mouseInViewport() ? this.client.viewportMouseX() : -1;
	}

	public int getMouseY() {
		return this.client.mouseInViewport() ? this.client.viewportMouseY() : -1;
	}

	/**
	 * The scene tile the cursor is over, or -1 when it is over none.
	 *
	 * ONE FRAME BEHIND, and it cannot be otherwise. The scene answers "what is at this screen
	 * point" while it draws, so the question has to be asked before a frame and read after it.
	 * At fifty frames a second that is twenty milliseconds, which nobody has ever seen.
	 *
	 * COSTS NOTHING UNTIL IT IS READ. Answering it is a hit test per tile, which the client only
	 * ever paid on a click; reading this is what asks for the next answer, so a plugin that does
	 * not care never makes anyone pay for it. Read it every frame you want it.
	 *
	 * Scene coordinates, the same ones {@link #projectTile} takes - 0 to 103 across the loaded
	 * area, not world coordinates. {@link #sceneToWorldX(int)} converts when something has to be
	 * remembered across a region change.
	 */
	public int getHoverTileX() {
		this.keepHoverAlive();
		return this.client.hoverTileX;
	}

	public int getHoverTileZ() {
		this.keepHoverAlive();
		return this.client.hoverTileZ;
	}

	/** Tells the manager the answer is still wanted. Harmless before one is attached. */
	private void keepHoverAlive() {
		if (this.manager != null) {
			this.manager.hoverTileRead();
		}
	}

	/**
	 * A scene tile as a world coordinate, which is what to save when something must outlive the
	 * loaded area.
	 *
	 * Scene coordinates are relative to whatever chunk of the map is loaded, so the same tile is
	 * a different pair of numbers after walking far enough for the client to reload around you.
	 * A marker saved in scene coordinates comes back pointing somewhere else entirely.
	 *
	 * FROM sceneBaseTileX, which is the world tile that scene tile 0 is, and is the exact inverse
	 * of {@link #worldToSceneX(int)}. It read `client.baseX` before, which is a different number
	 * with a similar name: the ZONE origin out of the last UPDATE_ZONE packet, scene-local and
	 * between 0 and 104, rewritten several times a tick. The two plugins that key tracked ground
	 * items and loot by "world" tile were keying them by a number that moved under them, and a
	 * quest marker asked to stand on a tile out of the server's own map landed nowhere near it.
	 */
	public int sceneToWorldX(int sceneTileX) {
		return sceneTileX + this.client.sceneBaseTileX;
	}

	public int sceneToWorldZ(int sceneTileZ) {
		return sceneTileZ + this.client.sceneBaseTileZ;
	}

	/** Whether Shift is held down right now. */
	public boolean isShiftHeld() {
		return this.client.actionKey[GameShell.KEY_SHIFT] == 1;
	}

	/**
	 * Whether Ctrl is held down right now (API 23). Ctrl and a letter puts nothing on the key queue
	 * - the character is a control code - so a Ctrl shortcut is a {@link Plugin#remapKey} that asks
	 * this, as the Bank plugin's Ctrl+F does. Safe on the input thread.
	 */
	public boolean isCtrlHeld() {
		return this.client.actionKey[GameShell.KEY_CTRL] == 1;
	}

	// ------------------------------------------------------------------ world to screen

	/** Last projection's x, or -1 when the point was off screen or behind the camera. */
	public int getProjectedX() {
		return this.client.projectX;
	}

	/** Last projection's y. */
	public int getProjectedY() {
		return this.client.projectY;
	}

	/**
	 * Projects the centre of a tile to the viewport, with height measured up from the ground.
	 * Returns false when the point is off screen, in which case there is nothing to draw and
	 * {@link #getProjectedX()} reads -1.
	 *
	 * Tile coordinates are scene-local (0 to 103), not world ones: subtract the scene base, or use
	 * {@link #worldToSceneX(int)}.
	 */
	public boolean projectTile(int sceneTileX, int sceneTileZ, int height) {
		return this.project(sceneTileX * TILE + TILE / 2, sceneTileZ * TILE + TILE / 2, height);
	}

	/** Projects a point in scene units (128 to a tile). */
	public boolean project(int sceneX, int sceneZ, int height) {
		this.client.projectFromGround(sceneX, height, sceneZ);
		return this.client.projectX != -1;
	}

	/** Turns an absolute world x into the scene-local tile x the projection methods want. */
	public int worldToSceneX(int worldX) {
		return worldX - this.client.sceneBaseTileX;
	}

	/** Turns an absolute world z into the scene-local tile z the projection methods want. */
	public int worldToSceneZ(int worldZ) {
		return worldZ - this.client.sceneBaseTileZ;
	}

	/** True when the tile is inside the loaded scene and so can be projected at all. */
	public boolean isInScene(int sceneTileX, int sceneTileZ) {
		return sceneTileX >= 0 && sceneTileX < 104 && sceneTileZ >= 0 && sceneTileZ < 104;
	}

	/**
	 * Whether one step from a tile to its neighbour north, south, east or west is walkable on the
	 * level you are on (API 29) - a wall on that side of either tile, a solid loc or a blocked floor
	 * on the far one says no. RuneLite's {@code WorldArea.canTravelInDirection} for a one-tile area,
	 * which the Mage Training Arena's maze solver slides its statue with.
	 *
	 * THE CLIENT'S OWN TEST, NOT A COPY OF ITS FLAGS. The masks are the ones Client's route finder
	 * steps with (0x1280108 going west, 0x1280180 east, 0x1280102 south, 0x1280120 north): the
	 * far tile's wall on the near side, its loc and floor bits, and the "not loaded" bit every
	 * tile starts with. The map the server walks is built from the same locs, so a step this says
	 * no to is one the server's line-of-walk refuses too.
	 *
	 * dx and dz are -1, 0 or 1 with exactly one of them non-zero; anything else, a tile outside the
	 * scene or no map loaded is false. Scene tiles, as every projection method here takes.
	 */
	public boolean canStep(int sceneTileX, int sceneTileZ, int dx, int dz) {
		if (Math.abs(dx) + Math.abs(dz) != 1 || dx < -1 || dx > 1 || dz < -1 || dz > 1) {
			return false;
		}
		int toX = sceneTileX + dx;
		int toZ = sceneTileZ + dz;
		if (!this.isInScene(sceneTileX, sceneTileZ) || !this.isInScene(toX, toZ)) {
			return false;
		}
		jagex2.dash3d.CollisionMap[] maps = this.client.levelCollisionMap;
		int level = this.client.currentLevel;
		if (maps == null || level < 0 || level >= maps.length || maps[level] == null || maps[level].field1585 == null) {
			return false;
		}
		int mask = dx == -1 ? 0x1280108 : dx == 1 ? 0x1280180 : dz == -1 ? 0x1280102 : 0x1280120;
		return (maps[level].field1585[toX][toZ] & mask) == 0;
	}

	// ------------------------------------------------------------------ Fairy rings (level 15)

	/*
	 * A COMPONENT OF THE WINDOW ON SCREEN: what it says, where it is, and one button press.
	 *
	 * Added for the fairy ring dial, whose letters are the only place the client learns the code:
	 * %fairy_ring_dial is not transmit=yes, so the server writes each letter with if_settext and
	 * that text is all there is. Kept general, as getInvCellBounds is - none of it is about rings.
	 *
	 * ALL THREE ANSWER ONLY FOR THE OPEN MAIN WINDOW. A component somewhere in the cache that is
	 * not on screen has no position, and pressing one would be sending a click the player could
	 * not have made - the server would drop it anyway (IfButtonHandler: isComponentVisible).
	 */

	/** The text a component of the open main window shows, or null when it is not in that window. */
	public String getComponentText(int comId) {
		if (this.locateInMainWindow(comId) == null) {
			return null;
		}
		Component com = component(comId);
		return com == null ? null : com.text;
	}

	/**
	 * Where a component of the open main window is, as {x, y, width, height} in the coordinates
	 * a {@link Overlay#LAYER_SCREEN} overlay draws in; null when it is not in that window.
	 */
	public int[] getComponentBounds(int comId) {
		int[] at = this.locateInMainWindow(comId);
		Component com = at == null ? null : component(comId);
		return com == null ? null : new int[] { at[0], at[1], com.width, com.height };
	}

	/**
	 * Turns a fairy ring dial one letter: presses one of the dial window's six arrows, as the
	 * IF_BUTTON packet the client sends when the player clicks it (Client menu action 352), and
	 * nothing else. True when it was sent.
	 *
	 * ONLY THE FAIRY RING DIAL'S ARROWS (DeathPlateau-Bugs#201). This used to press any ordinary
	 * button of the open window, which is a click with no mouse behind it - a ready-made bot hook
	 * for any plugin from the hub, on a bank, a make-X window or a quest's. Turning the dial is
	 * the one thing that needed it, and nothing is gained by it: Old School's own travel log turns
	 * the dials for you, and pulling the lever stays the player's. So every other id is refused,
	 * the lever ({@link FairyRingCodes#ENTER}) included.
	 *
	 * And as before, only an ordinary button (buttonType 1) with no client code behind it, in the
	 * window that is open, while logged in - the cases where a click is exactly one packet. The
	 * server still decides what the press does, exactly as it does for a mouse click.
	 */
	public boolean clickComponent(int comId) {
		if (!isDialArrow(comId)) {
			return false;
		}
		if (!this.isLoggedIn() || this.locateInMainWindow(comId) == null) {
			return false;
		}
		Component com = component(comId);
		if (com == null || com.buttonType != 1 || com.clientCode != 0) {
			return false;
		}
		DevLog.log("PLUGIN", "a plugin pressed button " + comId);
		// IF_BUTTON
		this.client.out.p1isaac(79);
		this.client.out.p2(comId);
		return true;
	}

	/** Whether a component is one of the fairy ring dial's arrows, the only buttons clickComponent presses. */
	static boolean isDialArrow(int comId) {
		for (int d = 0; d < FairyRingCodes.LEFT.length; d++) {
			if (comId == FairyRingCodes.LEFT[d] || comId == FairyRingCodes.RIGHT[d]) {
				return true;
			}
		}
		return false;
	}

	/** Where a component lands in the open main window, or null when it is not in it. */
	private int[] locateInMainWindow(final int comId) {
		// read against what is drawn: the OSRS bank, taller in resizable mode, is stretched around it
		return this.client.inMainInterfaceLayout(() -> {
			int[] origin = this.client.mainInterfaceOrigin();
			Component open = origin == null ? null : component(this.client.viewportInterfaceId);
			if (open == null) {
				return null;
			}
			int[] at = new int[2];
			return locate(origin[1], origin[0], open, 0, comId, at) ? at : null;
		});
	}

	// ------------------------------------------------------------------ Item prices and Chat notifications (API 15)

	/**
	 * The item under the cursor in an inventory grid - the bag, the bank, the worn equipment, a
	 * shop - as {component, slot, obj, count, layer}, or null when the cursor is over none.
	 *
	 * THE CLIENT'S OWN HIT TEST, not a second one. The menu build walks the grids every frame to
	 * decide what a click there would do, and records the cell it found; this reads that record.
	 * So it agrees with the right-click menu about which item is under the cursor, including in a
	 * bank tab, where a cell is not its slot: the slot here is the REAL slot, through the bank's
	 * cell map, as getInvSlots and getInvCounts index it.
	 *
	 * {@code layer} says where the grid is drawn: {@link Overlay#LAYER_SIDEBAR} for the bag and
	 * the worn tab, {@link Overlay#LAYER_SCREEN} for a window over the game such as the bank, so
	 * an overlay knows which layer to draw beside it in. Null while a menu is open is NOT
	 * promised - the record is from the last frame the menu was built - so ask
	 * {@link #isMenuOpen()} too.
	 */
	public int[] getHoveredItem() {
		int comId = this.client.hoveredItemCom;
		int slot = this.client.hoveredItemSlot;
		Component com = comId < 0 ? null : component(comId);
		if (!Component.holdsInv(com) || slot < 0 || slot >= com.invSlotObjId.length || slot >= com.invSlotObjCount.length) {
			return null;
		}
		int obj = decodeSlotObj(com.invSlotObjId[slot]);
		if (obj < 0) {
			return null;
		}
		int area = this.client.hoveredItemArea;
		int layer = area == 1 ? Overlay.LAYER_SIDEBAR : area == 2 || area == 3 ? Overlay.LAYER_CHAT : Overlay.LAYER_SCREEN;
		return new int[] { comId, slot, obj, com.invSlotObjCount[slot], layer };
	}

	/**
	 * How many are in each slot of an inventory component, or null when it is not one. 0 for an
	 * empty slot - and for a bank placeholder, which holds an item and none of it. A copy, as
	 * {@link #getInvSlots} is.
	 */
	public int[] getInvCounts(int comId) {
		Component com = component(comId);
		if (!Component.holdsInv(com)) {
			return null;
		}
		int[] out = new int[com.invSlotObjId.length];
		for (int slot = 0; slot < out.length && slot < com.invSlotObjCount.length; slot++) {
			out[slot] = decodeSlotObj(com.invSlotObjId[slot]) < 0 ? 0 : com.invSlotObjCount[slot];
		}
		return out;
	}

	/**
	 * The slots an inventory grid is SHOWING right now, in the order it draws them, or null when
	 * it is not a grid.
	 *
	 * Every slot, in order, for an ordinary grid. The bank is the exception: a tab, a search or
	 * the all-items view each show a different set through its cell map, and this is that map
	 * with the blank cells left out - so "what is in front of the player" is the bank tab they
	 * are looking at, which is what RuneLite's bank value adds up.
	 */
	public int[] getInvShownSlots(int comId) {
		Component com = component(comId);
		if (!Component.holdsInv(com)) {
			return null;
		}
		int[] map = com.invCellSlot;
		int n = 0;
		int[] out;
		if (map == null) {
			int cells = com.width * com.height;
			out = new int[Math.min(cells > 0 ? cells : com.invSlotObjId.length, com.invSlotObjId.length)];
			for (int slot = 0; slot < out.length; slot++) {
				out[n++] = slot;
			}
		} else {
			out = new int[map.length];
			// once each: a Bank tags layout can show one slot in two cells, and a bank's value
			// counted twice is wrong (every other map names a slot once, so this changes nothing there)
			boolean[] seen = new boolean[com.invSlotObjId.length];
			for (int cell = 0; cell < map.length; cell++) {
				if (map[cell] >= 0 && map[cell] < com.invSlotObjId.length && !seen[map[cell]]) {
					seen[map[cell]] = true;
					out[n++] = map[cell];
				}
			}
		}
		return n == out.length ? out : java.util.Arrays.copyOf(out, n);
	}

	/** The sidebar's left and top in the client's mouse coordinates (Client.SIDE_X, and 205). */
	private static final int SIDEBAR_X = 547;
	private static final int SIDEBAR_Y = 205;
	private static final int SIDEBAR_W = 190;
	private static final int SIDEBAR_H = 261;

	/**
	 * Where the cursor is in the SIDEBAR's own coordinates - the ones an
	 * {@link Overlay#LAYER_SIDEBAR} overlay draws in - or -1 when it is not over the sidebar.
	 * {@link #getMouseX()} is the game view's, and reads -1 over the sidebar.
	 */
	public int getSidebarMouseX() {
		return this.mouseInSidebar() ? this.client.mouseX - SIDEBAR_X : -1;
	}

	public int getSidebarMouseY() {
		return this.mouseInSidebar() ? this.client.mouseY - SIDEBAR_Y : -1;
	}

	private boolean mouseInSidebar() {
		int x = this.client.mouseX - SIDEBAR_X;
		int y = this.client.mouseY - SIDEBAR_Y;
		return x >= 0 && y >= 0 && x < SIDEBAR_W && y < SIDEBAR_H;
	}

	/**
	 * A desktop notification and nothing else: no line in the chatbox.
	 *
	 * FOR A LINE THAT IS ALREADY IN THE CHATBOX. {@link #notify} puts its message in chat as well,
	 * which is right for something the plugin noticed and wrong for a chat line it is pointing at -
	 * a trade request notified that way arrives twice. Same rules otherwise: only while the window
	 * is not focused, only with desktop notifications on, and the same shared rate limit.
	 */
	public void notifyDesktop(String title, String message) {
		if (message != null && message.length() > 0 && this.notifyDue()) {
			boolean focused = this.client.hasFocus;
			jagex2.client.Notifier.desktop(title, message, focused);
		}
	}

	/** The shared rate limit, as notify applies it: true, with the clock restarted, when one may go. */
	private boolean notifyDue() {
		long now = System.currentTimeMillis();
		if (now - this.lastNotify < NOTIFY_EVERY_MS) {
			return false;
		}
		this.lastNotify = now;
		return true;
	}

	// ---- Timers: a spell's own picture for an info box.

	/**
	 * The picture an interface component shows - a spell's button in a spellbook - or null when it
	 * has none, is out of range, or the interfaces have not loaded.
	 *
	 * By component, not by sprite sheet, for the reason getSkillIcon gives: which sheet and index
	 * holds a spell's icon is this cache's business (magic.if's [charge] reads "i474_322,0"), and
	 * the component is what the content names. {@code active} picks the picture a castable spell
	 * shows over the dimmed one.
	 */
	public Sprite getComponentSprite(int componentId, boolean active) {
		try {
			if (jagex2.config.Component.types == null || componentId < 0
					|| componentId >= jagex2.config.Component.types.length) {
				return null;
			}
			jagex2.config.Component com = jagex2.config.Component.types[componentId];
			if (com == null) {
				return null;
			}
			return Sprite.of(active && com.activeGraphic != null ? com.activeGraphic : com.graphic);
		} catch (RuntimeException notLoaded) {
			return null;
		}
	}

	// ------------------------------------------------------------------ level 15: Screenshot and Chat Commands

	/**
	 * Which interface is open in the chatbox - a level-up box, a conversation - or -1 when the
	 * chatbox is showing chat. The chatbox's counterpart of {@link #getOpenInterfaceId()}.
	 */
	public int getChatInterfaceId() {
		return this.client.chatInterfaceId;
	}

	/**
	 * The words on one interface component as the server last set them, or "" for a component
	 * with none or an id this cache does not have. Colour tags and the game's two-character
	 * "\n" line breaks are left in: what the text MEANS is the plugin's to work out.
	 *
	 * A READ. A plugin cannot set a component's text; the server writes the interfaces.
	 */
	public String getInterfaceText(int comId) {
		Component com = component(comId);
		return com == null || com.text == null ? "" : com.text;
	}

	/**
	 * A picture of the next frame the client draws, handed to {@code done}: the whole game as it
	 * is on screen - the view, the chatbox, the sidebar and the minimap, in whichever layout is
	 * in use - with every overlay on it. With {@code includeWindow} the window around the game is
	 * painted in too, its title bar and the plugin sidebar, as RuneLite's "include client frame".
	 *
	 * WHEN IT ARRIVES. The copy is made at the end of the next draw, so whatever opened during the
	 * tick this was asked in is in it. {@code done} runs on the game thread, or on the Swing thread
	 * when the window is included; it is given null when there is no game on screen to copy.
	 * Either way it must hand slow work - encoding an image, writing a file - to a thread of its
	 * own, because the frame waits for it.
	 *
	 * Call it from a handler, on the game thread. The image is the plugin's to keep.
	 */
	public void captureFrame(final boolean includeWindow, final java.util.function.Consumer<java.awt.image.BufferedImage> done) {
		if (done == null) {
			return;
		}
		// The client hands over plain pixels (Client.FrameReceiver); the image and the window are
		// made here, on the plugin side, which the browser build leaves out.
		this.client.requestFrameCapture(new Client.FrameReceiver() {

			public void frame(int[] rgb, int width, int height) {
				java.awt.image.BufferedImage image = null;
				if (rgb != null && width > 0 && height > 0) {
					image = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB);
					image.setRGB(0, 0, width, height, rgb, 0, width);
				}
				if (includeWindow && image != null) {
					captureWithWindow(PluginContext.this.client, image, done);
				} else {
					done.accept(image);
				}
			}
		});
	}

	/**
	 * The game's picture inside the window that holds it, as RuneLite's "include client frame":
	 * the window's own Swing parts painted into an image on the Swing thread, where Swing has to
	 * be painted, and the game laid over the space it occupies. Never invokeAndWait - the game
	 * thread does not wait on Swing. Anything that goes wrong hands over the game's picture alone.
	 */
	private static void captureWithWindow(final java.awt.Component canvas, final java.awt.image.BufferedImage game,
		final java.util.function.Consumer<java.awt.image.BufferedImage> done) {
		javax.swing.SwingUtilities.invokeLater(new Runnable() {

			public void run() {
				java.awt.image.BufferedImage out = game;
				try {
					java.awt.Window window = javax.swing.SwingUtilities.getWindowAncestor(canvas);
					if (window != null && window.isShowing() && window.getWidth() > 0 && window.getHeight() > 0) {
						java.awt.image.BufferedImage whole = new java.awt.image.BufferedImage(window.getWidth(),
							window.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
						java.awt.Graphics2D g = whole.createGraphics();
						try {
							if (window instanceof javax.swing.RootPaneContainer) {
								javax.swing.JRootPane root = ((javax.swing.RootPaneContainer) window).getRootPane();
								java.awt.Point rootAt = javax.swing.SwingUtilities.convertPoint(root, 0, 0, window);
								java.awt.Graphics rg = g.create(rootAt.x, rootAt.y, root.getWidth(), root.getHeight());
								try {
									root.paint(rg);
								} finally {
									rg.dispose();
								}
							}
							java.awt.Point at = javax.swing.SwingUtilities.convertPoint(canvas, 0, 0, window);
							int cw = canvas.getWidth();
							int ch = canvas.getHeight();
							if (cw <= 0 || ch <= 0 || cw == game.getWidth() && ch == game.getHeight()) {
								g.drawImage(game, at.x, at.y, null);
							} else {
								g.drawImage(game, at.x, at.y, cw, ch, null);
							}
						} finally {
							g.dispose();
						}
						out = whole;
					}
				} catch (Throwable error) {
					DevLog.log("SHOT", "the window could not be painted into a screenshot: " + error);
					out = game;
				}
				try {
					done.accept(out);
				} catch (Throwable error) {
					DevLog.log("SHOT", "a frame capture's receiver threw: " + error);
				}
			}
		});
	}

	/**
	 * Where screenshots go: the "screenshots" folder in the client's own folder in the player's
	 * home, beside the plugins folder - the folder the camera button already saves into. Not made
	 * here; a plugin writing into it makes what it needs.
	 */
	public java.io.File getScreenshotDirectory() {
		java.io.File data = PluginManager.dataDirectory().getAbsoluteFile();
		java.io.File parent = data.getParentFile();
		return new java.io.File(parent == null ? data : parent, "screenshots");
	}

	/**
	 * Rewrites a line already in the chatbox, by the {@link jagex2.client.plugin.event.ChatMessage#id}
	 * it arrived with: RuneLite's chat commands, where "!lvl wc" becomes the level it asked for.
	 * Who said it and where it sits stay as they were; the line is wrapped again for the new text.
	 * Returns false when the line has already scrolled out of the chatbox's hundred.
	 *
	 * ON THIS SCREEN ONLY. Nothing is sent and nobody else sees it; it is the plugin changing what
	 * this client shows, the way RuneLite's own command answers are local to each player running it.
	 */
	public boolean editChatMessage(int id, String text) {
		return text != null && this.client.replaceMessage(id, text);
	}

	// ------------------------------------------------------------------ level 15: Woodcutting, Fishing, Mining, Cooking

	/**
	 * The animation the local player is playing now, as a seq id, or -1 for none.
	 *
	 * WHAT IT IS FOR. RuneLite's skilling plugins say "Woodcutting" or "NOT woodcutting" from the
	 * player's animation, because the swing is the only thing on the client that says you are
	 * still at it between one log and the next. Without this the best a plugin could do was wait
	 * for the next chat line, which is late by a whole roll and wrong the moment you walk off.
	 *
	 * THE PRIMARY SEQ, as the server set it with the ANIM block of a player update and before the
	 * client clears it: -1 once the animation has run its loops, or the moment a walk aborts one.
	 * An id is a packed seq id from this content's pack/seq.pack - which one means what is the
	 * plugin's to know, not this method's.
	 *
	 * A READ. There is no way through this to play an animation.
	 */
	public int getPlayerAnimation() {
		ClientPlayer self = Client.localPlayer;
		return self == null ? -1 : self.field1171;
	}

	// ------------------------------------------------------------------ level 16: Attack Styles

	/**
	 * The interface a side tab is showing, or -1 for none: what the server's last IF_SETTAB for
	 * that tab said. Tab 0 is the combat options tab.
	 *
	 * WHAT IT IS FOR. The client is never told a weapon's category, but the server tells it which
	 * combat tab to show for it (~update_weapon_category), and that tab is exactly the category's
	 * list of styles. So "which tab is in slot 0" plus the style varp is how RuneLite's Attack
	 * Styles knows that the player is on Aggressive. A read; only the server sets a tab.
	 */
	public int getTabInterfaceId(int tab) {
		int[] tabs = this.client.tabInterfaceId;
		return tabs == null || tab < 0 || tab >= tabs.length ? -1 : tabs[tab];
	}

	// ------------------------------------------------------------------ level 18: Key Remapping

	/**
	 * Whether keys typed now go onto the public chat line: in game, with no other text box taking
	 * them (see {@link #isTextInputOpen()}), no conversation in the chatbox and no full-screen
	 * interface. The client's own test, the one its key loop makes before it adds a key to the line.
	 *
	 * Safe to ask from {@link Plugin#remapKey}'s input thread: it reads a few fields and changes
	 * nothing.
	 */
	public boolean isChatInputFocused() {
		return this.client.isChatLineFocused();
	}

	/**
	 * Whether a text box OTHER than the chat line is taking typed keys: a friend's name or a
	 * private message, "Enter amount", a name, the bank search, the report-abuse name, the bank
	 * PIN keypad, or the in-game plugin and settings panels. A plugin that remaps keys leaves every
	 * key alone while this is true. (The plugin sidebar's own text boxes never send keys to the
	 * game at all.) Safe on the input thread.
	 */
	public boolean isTextInputOpen() {
		return this.client.isTypingElsewhere();
	}

	/** What is typed on the chat line so far, without the "*" cursor. "" when nothing is. */
	public String getChatInput() {
		String typed = this.client.chatTyped;
		return typed == null ? "" : typed;
	}

	/** Empties the chat line, as sending it does. Nothing is sent. Game thread only. */
	public void clearChatInput() {
		this.client.chatTyped = "";
		this.client.redrawChatback = true;
	}

	/**
	 * Shows a side tab, as clicking its icon does - 0 combat, 1 skills, 2 quests, 3 inventory, 4
	 * worn equipment, 5 prayer, 6 magic, 7 clan chat, 8 friends, 9 ignore, 10 logout, 11 options,
	 * 12 emotes, 13 music (DeathPlateau-Content scripts/general/configs/tabs.constant). Nothing is
	 * sent: which tab is showing is the client's business. False for a tab the server has given no
	 * interface, which has no icon to click either. Game thread only.
	 */
	public boolean openTab(int tab) {
		return this.client.openTab(tab);
	}

	/** Which side tab is showing, as {@link #openTab} numbers them. */
	public int getSelectedTab() {
		return this.client.selectedTab;
	}

	// ------------------------------------------------------------------ level 18: Combat Level

	/**
	 * Your own combat level, as the server last sent it with your appearance - the number the
	 * combat tab's "Combat Lvl:" shows and the one other players see. 0 before there is a player.
	 */
	public int getCombatLevel() {
		ClientPlayer self = Client.localPlayer;
		return self == null ? 0 : self.field1675;
	}

	/**
	 * Where a component of the side panel that is showing is, as {x, y, width, height} in the
	 * sidebar's own coordinates (an {@link Overlay#LAYER_SIDEBAR} overlay's, and
	 * {@link #getSidebarMouseX()}'s); null when it is not on the tab that is open. The sidebar
	 * twin of {@link #getComponentBounds}.
	 */
	public int[] getSidebarComponentBounds(int comId) {
		int root = this.client.sidebarInterfaceId != -1 ? this.client.sidebarInterfaceId
			: this.client.selectedTab >= 0 && this.client.selectedTab < this.client.tabInterfaceId.length
				? this.client.tabInterfaceId[this.client.selectedTab] : -1;
		Component open = root == -1 ? null : component(root);
		Component com = component(comId);
		int[] at = new int[2];
		if (open == null || com == null || !locate(0, 0, open, 0, comId, at)) {
			return null;
		}
		return new int[] { at[0], at[1], com.width, com.height };
	}

	/**
	 * The interface the server has laid over the game view with if_openoverlay - the Wilderness
	 * level, a minigame's scoreboard - or -1 for none.
	 */
	public int getOverlayInterfaceId() {
		return this.client.viewportOverlayInterfaceId;
	}

	/**
	 * Where a component of that overlay interface is drawn, as {x, y, width, height} in the
	 * coordinates an {@link Overlay#LAYER_SCREEN} overlay draws in; null when it is not part of
	 * the overlay that is open.
	 *
	 * IN THE RESIZABLE MODES THE OVERLAY MOVES. The client keeps each of its top-level pieces on the
	 * side of the view it was laid out on (Client.drawViewportOverlay), so the Wilderness level,
	 * which sits bottom right of the 512x334 view, stays bottom right of a bigger one. This applies
	 * the same rule, so a plugin drawing beside such a piece stays beside it.
	 */
	public int[] getOverlayComponentBounds(int comId) {
		Component root = this.client.viewportOverlayInterfaceId == -1 ? null : component(this.client.viewportOverlayInterfaceId);
		Component com = component(comId);
		if (root == null || com == null || root.type != 0 || root.children == null || root.childX == null || root.childY == null) {
			return null;
		}
		int[] shift = this.client.viewportOverlayShift();
		for (int i = 0; i < root.children.length; i++) {
			Component child = component(root.children[i]);
			if (child == null) {
				continue;
			}
			int x = root.childX[i];
			int y = root.childY[i];
			// Client.drawViewportOverlay: right of the middle moves with the right edge, below it
			// with the bottom.
			if (x + child.width / 2 > root.width / 2) {
				x += shift[0];
			}
			if (y + child.height / 2 > root.height / 2) {
				y += shift[1];
			}
			x += child.field710;
			y += child.field741;
			if (child.id == comId) {
				return new int[] { x, y, com.width, com.height };
			}
			int[] at = new int[2];
			if (child.type == 0 && locate(y, x, child, child.field713, comId, at)) {
				return new int[] { at[0], at[1], com.width, com.height };
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ level 18: Friend Notes

	/**
	 * Every name on the friends list, in the order the list shows them, or null while the list is
	 * not loaded - at login, after a reconnect, on the login screen.
	 *
	 * NULL AND NOT EMPTY, because "nobody on the list" and "the list has not arrived yet" are
	 * different answers, and a plugin that took the second for the first would think every friend
	 * had just been removed. The client's own friends tab draws nothing in the same state
	 * (friendlistStatus is not 2).
	 */
	public List<String> getFriendNames() {
		if (!this.isLoggedIn() || this.client.friendlistStatus != 2 || this.client.friendName == null) {
			return null;
		}
		List<String> out = new ArrayList<String>(this.client.friendCount);
		for (int i = 0; i < this.client.friendCount && i < this.client.friendName.length; i++) {
			if (this.client.friendName[i] != null) {
				out.add(this.client.friendName[i]);
			}
		}
		return out;
	}

	/**
	 * The names on the friends or ignore list as the sidebar shows them right now, each with where
	 * it is drawn; empty when neither list is the tab showing.
	 *
	 * READ FROM THE COMPONENTS THE CLIENT FILLS IN. friends.if and ignore.if are a scroll layer of
	 * text components whose client codes say which slot of the client's list each one shows (1-100
	 * and 701-800 the friends, 401-500 the ignored), the way Client.updateInterfaceContent fills
	 * them. So a name is wherever the client put it, after the list's scroll and its reordering by
	 * who is online, and a row the client left blank is not here.
	 */
	public List<SocialListRow> getSocialListRows() {
		List<SocialListRow> out = new ArrayList<SocialListRow>();
		if (!this.isLoggedIn()) {
			return out;
		}
		int root = this.client.sidebarInterfaceId != -1 ? this.client.sidebarInterfaceId
			: this.client.selectedTab >= 0 && this.client.tabInterfaceId != null && this.client.selectedTab < this.client.tabInterfaceId.length
				? this.client.tabInterfaceId[this.client.selectedTab] : -1;
		Component open = root == -1 ? null : component(root);
		if (open != null) {
			this.socialRows(open, 0, 0, 0, 0, SIDEBAR_H, 0, out);
		}
		return out;
	}

	private void socialRows(Component layer, int x, int y, int scroll, int clipTop, int clipBottom, int depth, List<SocialListRow> out) {
		if (layer.type != 0 || layer.children == null || layer.childX == null || layer.childY == null || depth > 16) {
			return;
		}
		for (int i = 0; i < layer.children.length && i < layer.childX.length && i < layer.childY.length; i++) {
			Component child = component(layer.children[i]);
			if (child == null || this.manager != null && this.manager.isComponentHidden(child.id)) {
				continue;
			}
			int cx = layer.childX[i] + x + child.field710;
			int cy = layer.childY[i] + y - scroll + child.field741;
			if (child.type == 0) {
				if (!child.hide) {
					this.socialRows(child, cx, cy, child.field713, Math.max(clipTop, cy), Math.min(clipBottom, cy + child.height), depth + 1, out);
				}
				continue;
			}
			if (child.type != 4) {
				continue;
			}
			String name = this.socialName(child.clientCode);
			if (name == null || name.length() == 0 || cy + child.height <= clipTop || cy >= clipBottom) {
				continue;
			}
			out.add(new SocialListRow(name, child.clientCode >= 401 && child.clientCode <= 500, cx, cy,
				child.width, child.height, clipTop, clipBottom));
		}
	}

	/** The name a friends or ignore list text component shows, or null for any other component. */
	private String socialName(int code) {
		if (code >= 1 && code <= 100 || code >= 701 && code <= 800) {
			int slot = code > 700 ? code - 601 : code - 1;
			if (this.client.friendlistStatus != 2 || slot >= this.client.friendCount || this.client.friendName == null) {
				return null;
			}
			return this.client.friendName[slot];
		}
		if (code >= 401 && code <= 500) {
			int slot = code - 401;
			if (this.client.friendlistStatus == 0 || slot >= this.client.ignoreCount || this.client.ignoreName37 == null) {
				return null;
			}
			return jagex2.jstring.JString.formatDisplayName(jagex2.jstring.JString.fromBase37(this.client.ignoreName37[slot]));
		}
		return null;
	}

	/** Whose typed-in line the client's input box is asking for, and what to hand it back to. */
	private Plugin textInputOwner;
	private java.util.function.Consumer<String> textInputDone;

	/**
	 * Opens the client's own input box over the chat - the one "Enter name of friend to add to
	 * list" uses - asking {@code prompt}, with {@code value} already typed in it. Enter hands the
	 * line to {@code done} on the game thread. Up to 80 characters, the box's own limit.
	 */
	void openTextInput(Plugin owner, String prompt, String value, java.util.function.Consumer<String> done) {
		if (owner == null || done == null || !this.isLoggedIn()) {
			return;
		}
		String start = value == null ? "" : value;
		StringBuilder typed = new StringBuilder();
		for (int i = 0; i < start.length() && typed.length() < Client.PLUGIN_INPUT_MAX; i++) {
			char c = start.charAt(i);
			// what the box itself lets a key put in (Client.handleInputKeys: 32 to 122)
			if (c >= 32 && c <= 122) {
				typed.append(c);
			}
		}
		this.textInputOwner = owner;
		this.textInputDone = done;
		this.client.chatbackInputOpen = 0;
		this.client.showSocialInput = true;
		this.client.socialInput = typed.toString();
		this.client.socialInputType = Client.PLUGIN_INPUT;
		this.client.socialMessage = prompt == null ? "" : prompt;
		this.client.redrawChatback = true;
	}

	/** Enter in a box a plugin opened: the line goes to that plugin if it is still running. */
	void finishTextInput(String text) {
		Plugin owner = this.textInputOwner;
		java.util.function.Consumer<String> done = this.textInputDone;
		this.textInputOwner = null;
		this.textInputDone = null;
		if (owner == null || done == null || !owner.isRunning()) {
			return;
		}
		done.accept(text == null ? "" : text);
	}

	/** A plugin stopping takes its question away with it: a box it left open is closed. */
	void cancelTextInput(Plugin owner) {
		if (owner == null || owner != this.textInputOwner) {
			return;
		}
		this.textInputOwner = null;
		this.textInputDone = null;
		if (this.client.showSocialInput && this.client.socialInputType == Client.PLUGIN_INPUT) {
			this.client.showSocialInput = false;
			this.client.redrawChatback = true;
		}
	}

	// ------------------------------------------------------------------ level 18: Chat history, Chat filter

	/**
	 * Puts a chat message back in the chatbox as if it had just arrived - wrapped, filtered and
	 * coloured like any other line - but WITHOUT posting a ChatMessage for it, so nothing notifies,
	 * answers or records it twice. Chat history's restore after a login. {@code channel} is a clan
	 * line's channel name (type 11), ignored for every other type. Nothing is sent.
	 */
	public void restoreChatMessage(String sender, String message, int type, String channel) {
		if (this.manager != null && message != null) {
			this.manager.replayChatMessage(sender, message, type, channel);
		}
	}

	/**
	 * Takes one message out of the chatbox, every line it was wrapped onto, by its
	 * {@link jagex2.client.plugin.event.ChatMessage#id}. False when it has already gone. On this
	 * screen only - Chat filter collapsing a repeat into the newest copy.
	 */
	public boolean removeChatMessage(int id) {
		return this.client.removeMessage(id);
	}

	/**
	 * Takes every line of these message types out of the chatbox - Chat history's "Clear history".
	 * Returns how many lines went. On this screen only; nothing is sent.
	 */
	public int clearChatMessages(int[] types) {
		return types == null ? 0 : this.client.clearMessages(types);
	}

	/** A clan line's channel name, by its message number, or "" for any other line or one gone. */
	public String getChatChannel(int id) {
		String channel = this.client.messageChannelOf(id);
		return channel == null ? "" : channel;
	}

	/**
	 * Whether this name is on the player's friend list - only the list: unlike the game's own
	 * "may their chat reach me", your own name is not a friend. Icon tags and underscores are
	 * allowed in the name.
	 */
	public boolean isFriend(String name) {
		String plain = displayName(name);
		return plain.length() > 0 && this.client.isOnFriendList(plain);
	}

	/** Whether this name is in the clan channel the player is in now. */
	public boolean isClanMember(String name) {
		String plain = displayName(name);
		return plain.length() > 0 && this.client.isClanMember(plain);
	}

	private static String displayName(String name) {
		return name == null ? "" : name.replaceAll("@[a-z0-9]{3}@", "").replace('_', ' ').trim();
	}

	/**
	 * Who the private message being typed goes to, or "" when no private message is being typed.
	 * RuneLite's PM target cycling reads it to know where in the list it is.
	 */
	public String getPrivateMessageTarget() {
		if (!this.client.showSocialInput || this.client.socialInputType != 3 || this.client.socialName37 == 0L) {
			return "";
		}
		return jagex2.jstring.JString.formatDisplayName(jagex2.jstring.JString.fromBase37(this.client.socialName37));
	}

	/**
	 * Changes who the private message being typed goes to, keeping what has been typed so far, and
	 * the prompt above it with it. Only while a private message is being typed; false otherwise.
	 *
	 * NOTHING IS SENT. The message still goes only when the player presses Enter, to whoever the
	 * prompt names by then - this changes a box on the screen, the way Tab already opens one to
	 * the last person who messaged you.
	 */
	public boolean setPrivateMessageTarget(String name) {
		String plain = displayName(name);
		if (plain.length() == 0 || !this.client.showSocialInput || this.client.socialInputType != 3) {
			return false;
		}
		long name37 = jagex2.jstring.JString.toBase37(plain);
		if (name37 == 0L) {
			return false;
		}
		this.client.socialName37 = name37;
		// Client's own wording for the prompt (its Tab reply and the friends list's Message).
		this.client.socialMessage = "Enter message to send to " + jagex2.jstring.JString.formatDisplayName(jagex2.jstring.JString.fromBase37(name37));
		this.client.redrawChatback = true;
		return true;
	}

	// ------------------------------------------------------------------ level 19: Animation Smoothing

	/**
	 * Whether players are posed between the frames of their animations - and the spot animations
	 * on them - rather than jumping from frame to frame. RuneLite's setInterpolatePlayerAnimations.
	 *
	 * A SETTING THE MODEL CODE READS, like setDragDelay: posing happens deep in the renderer, so a
	 * plugin says what it wants and the client reads it. A plugin that turns it on must turn it off
	 * when it stops. Off, every model is posed exactly as it always was.
	 */
	public void setInterpolatePlayerAnimations(boolean interpolate) {
		jagex2.dash3d.Model.smoothPlayers = interpolate;
	}

	/** Whether player animations are posed between frames. */
	public boolean isInterpolatePlayerAnimations() {
		return jagex2.dash3d.Model.smoothPlayers;
	}

	/** The same for npcs and the spot animations on them. RuneLite's setInterpolateNpcAnimations. */
	public void setInterpolateNpcAnimations(boolean interpolate) {
		jagex2.dash3d.Model.smoothNpcs = interpolate;
	}

	/** Whether npc animations are posed between frames. */
	public boolean isInterpolateNpcAnimations() {
		return jagex2.dash3d.Model.smoothNpcs;
	}

	/**
	 * The same for animated scenery - RuneLite's setInterpolateObjectAnimations, which covers its
	 * animated objects and not projectiles or spot animations on the ground, and neither does this.
	 * Dearer than the other three: see LocType.method569.
	 */
	public void setInterpolateObjectAnimations(boolean interpolate) {
		jagex2.dash3d.Model.smoothLocs = interpolate;
	}

	/** Whether animated scenery is posed between frames. */
	public boolean isInterpolateObjectAnimations() {
		return jagex2.dash3d.Model.smoothLocs;
	}

	/** The same for models on interfaces, such as the chat heads. RuneLite's setInterpolateWidgetAnimations. */
	public void setInterpolateWidgetAnimations(boolean interpolate) {
		jagex2.dash3d.Model.smoothWidgets = interpolate;
	}

	/** Whether interface models are posed between frames. */
	public boolean isInterpolateWidgetAnimations() {
		return jagex2.dash3d.Model.smoothWidgets;
	}

	// ------------------------------------------------------------------ level 20: the Markers round

	/**
	 * What a row of the menu as it stands is about - an npc, a loc, a player, an item - worked out
	 * the way {@link jagex2.client.plugin.event.MenuOptionClicked#target} is, or a NONE target out
	 * of range.
	 *
	 * For a {@link jagex2.client.plugin.event.SettingsMenuOpening} handler that needs more than the
	 * name and verb its targets carry: Object markers keys a loc by its id and the tile it stands
	 * on, which only the row's own parameters hold. The client asks the plugins about the settings
	 * menu while the real rows are still in place (only Cancel's slot is rewritten first), so walking
	 * 1 to {@link #getMenuSize()} - 1 there reads what was under the cursor.
	 */
	public jagex2.client.plugin.event.MenuOptionClicked.Target getMenuTarget(int index) {
		if (index < 0 || index >= this.client.menuSize) {
			return new jagex2.client.plugin.event.MenuOptionClicked.Target(
				jagex2.client.plugin.event.MenuOptionClicked.Target.NONE, -1, 0, -1, -1);
		}
		int action = this.client.menuAction[index];
		// The 2000 is the client's "this npc outlevels you" offset, taken off as the click path does.
		return this.client.resolveMenuTarget(action >= 2000 ? action - 2000 : action,
			this.client.menuParamA[index], this.client.menuParamB[index], this.client.menuParamC[index]);
	}

	/**
	 * The outline of a loc's model as the last frame drew it: the convex hull of its projected
	 * vertices, as {x0, y0, x1, y1, ...} in viewport coordinates and ring order, or null when it
	 * has no model, is not there any more, or is off screen. RuneLite's object hull.
	 *
	 * PROJECTED THE WAY THE SCENE PROJECTED IT - the model's own vertices, turned by the loc's own
	 * angle and placed where the scene placed it, through the same camera as {@link #project} - so
	 * it is the shape the software pass hit-tests a click against. Where the GPU plugin draws a model
	 * somewhere else, this follows the click, which is the one that decides what gets clicked.
	 *
	 * A DIAGONAL WALL DECORATION is null: the scene draws those at a corner offset of its own, and
	 * an outline in the wrong place is worse than the tile outline a plugin falls back to.
	 *
	 * Call it from a scene-layer overlay, after the scene is drawn. It walks a few hundred vertices
	 * for an ordinary loc, so keep it to the locs that are actually marked.
	 */
	public int[] getLocHull(SceneLoc loc) {
		if (loc == null || this.client.scene == null || !this.isInScene(loc.sceneTileX, loc.sceneTileZ)
			|| loc.level < 0 || loc.level >= this.client.scene.field1018.length) {
			return null;
		}
		jagex2.dash3d.Square square = this.client.scene.field1018[loc.level][loc.sceneTileX][loc.sceneTileZ];
		if (square == null) {
			return null;
		}
		Points points = new Points();
		switch (loc.layer) {
			case SceneLoc.LAYER_WALL: {
				jagex2.dash3d.Wall wall = square.field1386;
				if (wall == null || (wall.field1539 >> 14 & 0x7FFF) != loc.id) {
					return null;
				}
				this.projectModel(wall.field1537, 0, wall.field1533, wall.field1532, wall.field1534, points);
				this.projectModel(wall.field1538, 0, wall.field1533, wall.field1532, wall.field1534, points);
				break;
			}
			case SceneLoc.LAYER_WALL_DECOR: {
				jagex2.dash3d.Decor decor = square.field1387;
				if (decor == null || (decor.field1412 >> 14 & 0x7FFF) != loc.id || (decor.field1409 & 0x300) != 0) {
					return null;
				}
				this.projectModel(decor.field1411, decor.field1410, decor.field1407, decor.field1406, decor.field1408, points);
				break;
			}
			case SceneLoc.LAYER_SCENERY: {
				for (int i = 0; i < square.field1390; i++) {
					jagex2.dash3d.Sprite sprite = square.field1391[i];
					if (sprite != null && (sprite.field88 >> 29 & 0x3) == 2 && (sprite.field88 >> 14 & 0x7FFF) == loc.id
						&& sprite.field82 == loc.sceneTileX && sprite.field84 == loc.sceneTileZ) {
						this.projectModel(sprite.field80, sprite.field81, sprite.field78, sprite.field77, sprite.field79, points);
						break;
					}
				}
				break;
			}
			case SceneLoc.LAYER_GROUND_DECOR: {
				jagex2.dash3d.GroundDecor decor = square.field1388;
				if (decor == null || (decor.field1314 >> 14 & 0x7FFF) != loc.id) {
					return null;
				}
				this.projectModel(decor.field1313, 0, decor.field1311, decor.field1310, decor.field1312, points);
				break;
			}
			default:
				return null;
		}
		return points.n < 3 ? null : convexHull(points.xs, points.ys, points.n);
	}

	/** Projected points, grown as a model's vertices are added. */
	private static final class Points {

		int[] xs = new int[64];
		int[] ys = new int[64];
		int n;

		void add(int x, int y) {
			if (this.n == this.xs.length) {
				this.xs = java.util.Arrays.copyOf(this.xs, this.n * 2);
				this.ys = java.util.Arrays.copyOf(this.ys, this.n * 2);
			}
			this.xs[this.n] = x;
			this.ys[this.n] = y;
			this.n++;
		}
	}

	/**
	 * Every vertex of one model, turned by `yaw` and placed at (x, y, z) in scene units, projected
	 * and added to `out`.
	 *
	 * The arithmetic is Model.method381's, line for line, with the camera projectFromGround uses:
	 * the loc's angle first, then the camera's yaw and pitch, then the perspective divide. A vertex
	 * closer than the near plane (50) is left out, as the scene leaves it out.
	 */
	private void projectModel(jagex2.dash3d.ModelSource source, int yaw, int x, int y, int z, Points out) {
		if (source == null) {
			return;
		}
		jagex2.dash3d.Model model = source instanceof jagex2.dash3d.Model ? (jagex2.dash3d.Model) source : source.method239();
		if (model == null || model.field1196 == null || model.field1197 == null || model.field1198 == null) {
			return;
		}
		int camX = x - this.client.cameraX;
		int camY = y - this.client.cameraY;
		int camZ = z - this.client.cameraZ;
		int pitchSin = jagex2.dash3d.Model.sinTable[this.client.cameraPitch & 0x7FF];
		int pitchCos = jagex2.dash3d.Model.cosTable[this.client.cameraPitch & 0x7FF];
		int yawSin = jagex2.dash3d.Model.sinTable[this.client.cameraYaw & 0x7FF];
		int yawCos = jagex2.dash3d.Model.cosTable[this.client.cameraYaw & 0x7FF];
		int locSin = yaw == 0 ? 0 : jagex2.dash3d.Model.sinTable[yaw & 0x7FF];
		int locCos = yaw == 0 ? 0 : jagex2.dash3d.Model.cosTable[yaw & 0x7FF];
		int n = Math.min(model.field1195, Math.min(model.field1196.length, Math.min(model.field1197.length, model.field1198.length)));
		for (int i = 0; i < n; i++) {
			int vx = model.field1196[i];
			int vy = model.field1197[i];
			int vz = model.field1198[i];
			if (yaw != 0) {
				int turned = locSin * vz + locCos * vx >> 16;
				vz = locCos * vz - locSin * vx >> 16;
				vx = turned;
			}
			int px = camX + vx;
			int py = camY + vy;
			int pz = camZ + vz;
			int across = pz * yawSin + px * yawCos >> 16;
			int ahead = pz * yawCos - px * yawSin >> 16;
			int up = py * pitchCos - pitchSin * ahead >> 16;
			int depth = py * pitchSin + pitchCos * ahead >> 16;
			if (depth < 50) {
				continue;
			}
			out.add(across * jagex2.graphics.Pix3D.zoom / depth + jagex2.graphics.Pix3D.centerX,
				up * jagex2.graphics.Pix3D.zoom / depth + jagex2.graphics.Pix3D.centerY);
		}
	}

	/**
	 * The convex hull of n points, anticlockwise on screen, flattened to {x0, y0, x1, y1, ...}.
	 * Andrew's monotone chain. Static and package-visible so it can be tested on points chosen to
	 * break it - duplicates, a straight line, a single point - without a scene.
	 */
	static int[] convexHull(int[] xs, int[] ys, int n) {
		if (n <= 0) {
			return null;
		}
		long[] points = new long[n];
		for (int i = 0; i < n; i++) {
			// x in the high half and y in the low, both offset to be positive, so a plain sort is
			// by x then y.
			points[i] = ((long) (xs[i] + (1 << 30)) << 32) | (ys[i] + (1L << 30));
		}
		java.util.Arrays.sort(points);
		int[] hx = new int[2 * n];
		int[] hy = new int[2 * n];
		int k = 0;
		for (int pass = 0; pass < 2; pass++) {
			int start = k;
			for (int j = 0; j < n; j++) {
				long p = points[pass == 0 ? j : n - 1 - j];
				int px = (int) ((p >>> 32) - (1 << 30));
				int py = (int) ((p & 0xFFFFFFFFL) - (1L << 30));
				while (k >= start + 2 && cross(hx[k - 2], hy[k - 2], hx[k - 1], hy[k - 1], px, py) <= 0) {
					k--;
				}
				hx[k] = px;
				hy[k] = py;
				k++;
			}
			k--; // the last point of each chain is the first of the other
		}
		if (k < 1) {
			k = 1;
		}
		int[] out = new int[k * 2];
		for (int i = 0; i < k; i++) {
			out[i * 2] = hx[i];
			out[i * 2 + 1] = hy[i];
		}
		return out;
	}

	private static long cross(int ox, int oy, int ax, int ay, int bx, int by) {
		return (long) (ax - ox) * (by - oy) - (long) (ay - oy) * (bx - ox);
	}

	/**
	 * Where a place in the scene is on the minimap, as {x, y} in the minimap panel's coordinates -
	 * the ones a {@link Overlay#LAYER_MINIMAP} overlay draws in - or null when it is off the round
	 * map, the map is blacked out, or there is no player to centre it on.
	 *
	 * Fine scene coordinates, 128 to a tile, as {@link #project} takes: a tile's middle is
	 * tile * 128 + 64. The arithmetic is the client's own drawOnMinimap, so a dot here sits exactly
	 * where the game would put its own dot for the same place - with the map's turn and zoom, the
	 * player's minimap zoom included - and the same 80-pixel reach; a point is also refused unless
	 * the round map's hole surrounds it by two pixels, so a small dot never lands on the frame
	 * around the map.
	 */
	public int[] projectMinimap(int sceneX, int sceneZ) {
		ClientPlayer me = Client.localPlayer;
		if (me == null || this.client.minimapType == 2) {
			return null;
		}
		int dx = sceneX / 32 - me.field1157 / 32;
		int dz = sceneZ / 32 - me.field1158 / 32;
		// At the minimap's zoom, as drawOnMinimap: the reach is 80 pixels of the screen.
		int scale = this.client.minimapScale();
		if (jagex2.client.MinimapZoom.screenDistanceSquared(dx, dz, scale) > 6400) {
			return null;
		}
		int angle = this.client.orbitCameraYaw + this.client.macroMinimapAngle & 0x7FF;
		int sin = jagex2.dash3d.Model.sinTable[angle] * 256 / scale;
		int cos = jagex2.dash3d.Model.cosTable[angle] * 256 / scale;
		int x = (dz * sin + dx * cos >> 16) + MINIMAP_CENTRE_X;
		int y = MINIMAP_CENTRE_Y - (dz * cos - dx * sin >> 16);
		return onMinimap(this.client.imageMapback, x, y) ? new int[] { x, y } : null;
	}

	/** Your own white dot's middle on the minimap panel: Client.drawMinimap's fillRect(3, 78, .., 3, 97). */
	static final int MINIMAP_CENTRE_X = 98;
	static final int MINIMAP_CENTRE_Y = 79;

	/** Whether a point and the two pixels round it are all inside the round map's hole. */
	static boolean onMinimap(jagex2.graphics.Pix8 mapback, int x, int y) {
		if (mapback == null || mapback.pixels == null || mapback.wi <= 0) {
			return false;
		}
		for (int dy = -2; dy <= 2; dy++) {
			for (int dx = -2; dx <= 2; dx++) {
				int px = x + dx;
				int py = y + dy;
				if (px < 0 || py < 0 || px >= mapback.wi || py >= mapback.hi
					|| py * mapback.wi + px >= mapback.pixels.length || mapback.pixels[py * mapback.wi + px] != 0) {
					return false;
				}
			}
		}
		return true;
	}

	// ------------------------------------------------------------------ Item stats

	/**
	 * Run energy in whole percent, 0 to 100, as the server last sent it (UPDATE_RUNENERGY). For
	 * Item stats, so an energy potion at 95% says +5 and not +20. The server counts in hundredths
	 * of a percent and sends the whole percent, so this is up to 0.99 below the truth.
	 */
	public int getRunEnergy() {
		return this.client.runenergy;
	}

	// ------------------------------------------------------------------ Areas round: whom an npc faces

	/*
	 * WHO AN NPC IS LOOKING AT, which is the server's own word for whose business it is.
	 *
	 * Added for Random Events. A random event npc is spawned beside one player and set to follow
	 * them (npc_setmode(playerfollow), "macro events" in the content), and the engine says so on
	 * the wire: its FACE_ENTITY mask names that player for as long as it is theirs (Engine-TS
	 * PathingEntity.setFaceEntity). The client keeps the number to turn the model (field1156: an
	 * npc index below 32768, a player's slot plus 32768 above it) and that is all this reads -
	 * which is also exactly RuneLite's test, npc.getInteracting() == the local player.
	 *
	 * A READ OF WHAT IS DRAWN. Every player near the npc is sent the same mask and sees the npc
	 * turn to face its target, so this says nothing the screen does not.
	 */

	/** {@link #getMenuNpcFacing}: the npc faces nothing in particular. */
	public static final int FACING_NOBODY = 0;
	/** {@link #getMenuNpcFacing}: the npc faces the player running this client. */
	public static final int FACING_YOU = 1;
	/** {@link #getMenuNpcFacing}: the npc faces some other player. */
	public static final int FACING_ANOTHER_PLAYER = 2;
	/** {@link #getMenuNpcFacing}: the npc faces another npc. */
	public static final int FACING_AN_NPC = 3;

	/**
	 * The npcs in the scene that are facing you, nearest first - each one built as
	 * {@link #getNpcs()} builds it. A monster fighting you is among them, and so is anything that
	 * has come to talk.
	 */
	public List<Actor> getNpcsFacingYou() {
		List<Actor> actors = new ArrayList<Actor>();
		if (Client.localPlayer == null) {
			return actors;
		}
		for (int n = 0; n < this.client.npcCount; n++) {
			int id = this.client.npcIds[n];
			if (id < 0 || id >= this.client.npcs.length) {
				continue;
			}
			ClientNpc npc = this.client.npcs[id];
			if (npc == null || !npc.method351() || npc.field1370 == null || !inScene(npc.field1157, npc.field1158)) {
				continue;
			}
			if (this.facing(npc.field1156) != FACING_YOU) {
				continue;
			}
			// Built as getNpcs builds one: the child's words, the shell's id, the last health bar.
			NpcType shown = shown(npc.field1370);
			int health = npc.field1144 > 0 ? npc.field1143 : -1;
			int maxHealth = npc.field1144 > 0 ? npc.field1144 : -1;
			actors.add(new Actor(shown.field1455, shown.field1442, (int) npc.field1370.field1431, npc.field1157,
				npc.field1158, npc.field1148, false, health, maxHealth));
		}
		sortByDistanceFromPlayer(actors);
		return actors;
	}

	/**
	 * The config id of the npc a menu row is about, or -1 for a row about anything else. The same
	 * id {@link #getNpcs()} and MenuOptionClicked report, read off the row the way the client
	 * reads it when the row is clicked (Client.resolveMenuTarget), so the two cannot disagree.
	 */
	public int getMenuNpcId(int index) {
		ClientNpc npc = this.menuNpc(index);
		return npc == null ? -1 : (int) npc.field1370.field1431;
	}

	/**
	 * WHICH npc a menu row is about, where {@link #getMenuNpcId} says what: its index in the
	 * client's npc list, its FACE_ENTITY number - the one {@link #getActor} takes - or -1 for a row
	 * about anything else. API level 22, for Npc indicators colouring the rows of one npc it was
	 * asked to mark rather than of every npc with its name. The same number a settings menu
	 * target carries as {@code npcIndex}.
	 */
	public int getMenuNpcIndex(int index) {
		ClientNpc npc = this.menuNpc(index);
		return npc == null ? -1 : this.client.menuParamA[index];
	}

	/**
	 * Whom the npc a menu row is about is facing: {@link #FACING_YOU}, {@link
	 * #FACING_ANOTHER_PLAYER}, {@link #FACING_AN_NPC} or {@link #FACING_NOBODY} - the last also for a
	 * row that is not about an npc at all.
	 */
	public int getMenuNpcFacing(int index) {
		ClientNpc npc = this.menuNpc(index);
		return npc == null ? FACING_NOBODY : this.facing(npc.field1156);
	}

	/** The npc a menu row acts on, or null. paramA is its index into npcs[] for every npc row. */
	private ClientNpc menuNpc(int index) {
		if (index < 0 || index >= this.client.menuSize) {
			return null;
		}
		int action = this.client.menuAction[index];
		// An npc that outlevels you has its row's action raised by 2000 when the menu is built, and
		// the client takes it off again before it resolves the click.
		if (action >= 2000) {
			action -= 2000;
		}
		int paramA = this.client.menuParamA[index];
		jagex2.client.plugin.event.MenuOptionClicked.Target target = this.client.resolveMenuTarget(action, paramA,
			this.client.menuParamB[index], this.client.menuParamC[index]);
		if (!target.is(jagex2.client.plugin.event.MenuOptionClicked.Target.NPC) || paramA < 0
			|| paramA >= this.client.npcs.length) {
			return null;
		}
		ClientNpc npc = this.client.npcs[paramA];
		return npc == null || npc.field1370 == null ? null : npc;
	}

	/** What a FACE_ENTITY value points at, from this client's side. See the note above. */
	private int facing(int entity) {
		if (entity < 0) {
			return FACING_NOBODY;
		}
		if (entity < 32768) {
			return FACING_AN_NPC;
		}
		// Client.java's own reading of the same field: a player slot plus 32768, and the local
		// player is the one whose slot the login packet gave as localPid.
		return entity - 32768 == this.client.localPid ? FACING_YOU : FACING_ANOTHER_PLAYER;
	}

	// ------------------------------------------------------------------ Orbs round: the status orbs

	/** {@link #getStatusOrb}: which orb. The order they run down the minimap's frame. */
	public static final int ORB_HITPOINTS = jagex2.client.StatusOrbs.HITPOINTS;
	public static final int ORB_PRAYER = jagex2.client.StatusOrbs.PRAYER;
	public static final int ORB_RUN = jagex2.client.StatusOrbs.RUN;
	public static final int ORB_SPECIAL = jagex2.client.StatusOrbs.SPECIAL;

	/**
	 * Where the middle of one of the four status orbs' balls is drawn, as {centreX, centreY,
	 * radius} in the minimap panel's coordinates - the ones a {@link Overlay#LAYER_MINIMAP} overlay
	 * draws in, so the three orbs hanging off the panel's left have a negative x - or null while
	 * the player has the orbs switched off (F9). The radius is the ball's, 13. The orbs are Old
	 * School's and the client's, and display only.
	 */
	public int[] getStatusOrb(int orb) {
		if (orb < 0 || orb >= jagex2.client.StatusOrbs.COUNT || !this.client.statusOrbsShown()) {
			return null;
		}
		int[] at = jagex2.client.StatusOrbs.ballCentre(orb);
		return new int[] { at[0] - 545, at[1] - 4, jagex2.client.StatusOrbs.BALL / 2 };
	}

	/**
	 * RuneLite's Regeneration Meter arc round one of the status orbs: clockwise from twelve o'clock,
	 * {@code part} of the way round (0 to 1), in {@code colour} (0xRRGGBB); 0 or less takes it
	 * away. It is RuneLite's RegenMeterOverlay stroke - 2 pixels on a circle 26 across round the
	 * ball, rasterised by Java2D as RuneLite's is (OrbArc) - and the client lays it in with the orbs,
	 * because most of an orb is outside the minimap panel, where no overlay layer reaches. It stays until it is changed, so a plugin that
	 * sets one takes it away again when it stops.
	 */
	public void setStatusOrbArc(int orb, double part, int colour) {
		jagex2.client.StatusOrbs.setArc(orb, part, OrbArc.mask(part), colour);
	}

	/**
	 * Special attack energy as the server keeps it, 0 to 1000 (100 is 10%) - content's sa_energy,
	 * varp 300 in its pack. 0 before the server has sent it, as any varp reads.
	 */
	public int getSpecialAttackEnergy() {
		return this.getVarp(jagex2.client.StatusOrbs.VARP_SA_ENERGY);
	}

	// ------------------------------------------------------------------ Prayer (API 26)

	/**
	 * Words drawn in place of an orb's number - RuneLite's prayer "Show time left" - or null to put
	 * the number back. Drawn in the number's own font, colour and place. It stays until it is
	 * changed, so a plugin that sets it clears it when it stops.
	 */
	public void setStatusOrbText(int orb, String text) {
		jagex2.client.StatusOrbs.setText(orb, text);
	}

	/**
	 * RuneLite's prayer flick helper on an orb's ball: a line one pixel wide, {@code across} of the
	 * way from the ball's left edge (0 to 1) and {@code tall} of its height (0 to 1), centred on the
	 * ball's middle, in {@code colour} (0xRRGGBB). An {@code across} below 0 takes it away. The orbs
	 * are drawn once a frame, so a line moved every frame moves smoothly.
	 */
	public void setStatusOrbMarker(int orb, double across, double tall, int colour) {
		jagex2.client.StatusOrbs.setMarker(orb, across, tall, colour);
	}

	/**
	 * Which status orb the cursor is on - its frame's drawn pixels - as an {@code ORB_*} constant, or
	 * -1 for none or with the orbs off. With {@link #getMinimapMouseX()} it is how a plugin puts a
	 * tooltip on an orb, from a {@link Overlay#LAYER_MINIMAP} overlay.
	 */
	public int getHoveredStatusOrb() {
		if (!jagex2.client.StatusOrbs.onScreen || !this.client.statusOrbsShown()) {
			return -1;
		}
		return jagex2.client.StatusOrbs.orbAt(this.client.mouseX, this.client.mouseY);
	}

	/**
	 * Where the cursor is in the MINIMAP panel's own coordinates - the ones a
	 * {@link Overlay#LAYER_MINIMAP} overlay and {@link #getStatusOrb} use, so an orb hanging off the
	 * panel's left reads a negative x - or -1 when it is not on the minimap panel or an orb.
	 */
	public int getMinimapMouseX() {
		return this.mouseOnMinimap() ? this.client.mouseX - 545 : -1;
	}

	public int getMinimapMouseY() {
		return this.mouseOnMinimap() ? this.client.mouseY - 4 : -1;
	}

	private boolean mouseOnMinimap() {
		int x = this.client.mouseX - 545;
		int y = this.client.mouseY - 4;
		return x >= 0 && y >= 0 && x < 172 && y < 156 || this.getHoveredStatusOrb() != -1;
	}

	/**
	 * Where the client draws an actor's health bar - over its head, whether or not one is showing -
	 * as {centreX, top} in the game view's coordinates, the ones {@link #project} answers in; the
	 * client's bar is 30 wide and 5 tall from there. Null for nobody in view or off the screen.
	 * RuneLite's prayer bar goes under it. A FACE_ENTITY number, as {@link #getActor} takes.
	 */
	public int[] getHealthBarPoint(int entity) {
		jagex2.dash3d.ClientEntity e = this.liveEntity(entity);
		if (e == null || !inScene(e.field1157, e.field1158)) {
			return null;
		}
		this.client.projectFromEntity(e, e.field1141 + 15);
		if (this.client.projectX == -1) {
			return null;
		}
		return new int[] { this.client.projectX, this.client.projectY - 3 };
	}

	// ------------------------------------------------------------------ Status bars round

	/**
	 * Where a whole inventory grid is on the side panel that is showing, as {x, y, width, height}
	 * in pixels in the sidebar's own coordinates (an {@link Overlay#LAYER_SIDEBAR} overlay's), or
	 * null when that grid is not on it.
	 *
	 * THE GRID'S PIXELS, NOT ITS CELLS. {@link #getSidebarComponentBounds} answers an inventory's
	 * width and height in cells, because that is what the component stores, and the gaps between
	 * cells are the component's margins, which a plugin cannot read. Status bars draws in the strip
	 * between the bag and the panel's edge, wherever a bag is showing - the inventory tab, or the
	 * bag beside a bank, a shop, a trade or a duel - and this is where that strip ends.
	 */
	public int[] getSidebarInvBounds(int comId) {
		int root = this.client.sidebarInterfaceId != -1 ? this.client.sidebarInterfaceId
			: this.client.selectedTab >= 0 && this.client.selectedTab < this.client.tabInterfaceId.length
				? this.client.tabInterfaceId[this.client.selectedTab] : -1;
		Component open = root == -1 ? null : component(root);
		Component com = component(comId);
		if (open == null || !Component.holdsInv(com) || com.width <= 0 || com.height <= 0) {
			return null;
		}
		int[] at = new int[2];
		if (!locate(0, 0, open, 0, comId, at)) {
			return null;
		}
		return new int[] { at[0], at[1], com.width * (CELL + com.marginX) - com.marginX,
			com.height * (CELL + com.marginY) - com.marginY };
	}

	/**
	 * The hitsplats showing on your own player right now, three ints to a splat: its type, the
	 * number on it, and the client cycle it appeared on ({@link
	 * jagex2.client.plugin.event.ClientTick#cycle}'s clock). An empty array when none are showing
	 * or there is no player.
	 *
	 * The type is the server's hitmark: 0 a block, 1 damage, 2 poison, 5 venom
	 * (DeathPlateau-Content skill_combat/configs/hitmark.constant). The cycle is what tells a new
	 * splat from one already seen - each stays up for 70 cycles, so a plugin asking every client
	 * tick sees every one, and one with a later cycle than the last it read is new.
	 *
	 * YOUR OWN ONLY, and only what is already drawn over your head. Status bars turns the health
	 * bar green from it, because the poison itself is a varp the server keeps to itself.
	 */
	public int[] getOwnHitsplats() {
		ClientPlayer me = Client.localPlayer;
		if (me == null || me.field1179 == null || me.field1178 == null || me.field1177 == null) {
			return new int[0];
		}
		int now = Client.loopCycle;
		int n = 0;
		int[] out = new int[me.field1179.length * 3];
		for (int i = 0; i < me.field1179.length && i < me.field1178.length && i < me.field1177.length; i++) {
			if (me.field1179[i] > now) {
				out[n++] = me.field1178[i];
				out[n++] = me.field1177[i];
				out[n++] = me.field1179[i] - HITSPLAT_CYCLES;
			}
		}
		return n == out.length ? out : java.util.Arrays.copyOf(out, n);
	}

	/** How long a hitsplat stays up: ClientEntity.method353 sets its end to loopCycle + 70. */
	private static final int HITSPLAT_CYCLES = 70;

	// ------------------------------------------------------------------ Opponent round: whom you are fighting

	/*
	 * AN NPC OR A PLAYER BY ITS FACE_ENTITY NUMBER. Added for Opponent information, which has to
	 * follow one npc from tick to tick - the goblin you are hitting, not every goblin - and an
	 * Actor is a snapshot with no identity that outlives the tick it was built in. So these name
	 * an actor the way the server's own FACE_ENTITY mask does, and the way the Areas round's notes
	 * above already describe it: an npc's index below 32768, a player's slot plus 32768. A plugin
	 * keeps the number and asks about it again next tick; the number is not a handle, and nothing
	 * here acts on anything.
	 *
	 * THE SLOT CAN CHANGE HANDS. When an npc leaves, the client may give its index to the next
	 * npc that arrives, so a plugin keeping a number should check the Actor it gets back is still
	 * the npc it meant (the same npcId), as OpponentTracker does.
	 *
	 * A READ OF WHAT IS DRAWN, like the facing methods above: whom each actor turns to face, and
	 * whether its health bar is up, are both on screen for every player nearby.
	 */

	/**
	 * The world tile the yellow hint arrow points at, as {x, z}, or null while there is no arrow or it
	 * is over an npc or a player. RuneLite's getHintArrowPoint. Added in API level 31, for Underwater
	 * Agility, whose chests are found by it.
	 *
	 * A READ OF WHAT IS DRAWN: the arrow is over the tile and on the minimap for the player already.
	 */
	public int[] getHintArrowTile() {
		// A tile arrow arrives as 2 to 6, which part of the tile it stands over, and is kept as 2.
		if (!this.isLoggedIn() || this.client.hintType != 2) {
			return null;
		}
		return new int[] { this.client.hintTileX, this.client.hintTileZ };
	}

	/**
	 * The npcs of these types in view, as FACE_ENTITY numbers - what {@link #getActor} takes, and what
	 * a {@link jagex2.client.plugin.event.MenuOptionClicked.Target} of an npc keeps as its index for
	 * {@link #drawOutline}. {@link #getNpcs()} says the same of every npc but not which one it is.
	 * Added in API level 31.
	 */
	public int[] findNpcs(int[] ids) {
		int[] out = new int[this.client.npcCount];
		int n = 0;
		for (int i = 0; ids != null && Client.localPlayer != null && i < this.client.npcCount; i++) {
			int index = this.client.npcIds[i];
			Actor npc = this.getActor(index);
			for (int j = 0; npc != null && j < ids.length; j++) {
				if (ids[j] == npc.npcId) {
					out[n++] = index;
					break;
				}
			}
		}
		return java.util.Arrays.copyOf(out, n);
	}

	/** The FACE_ENTITY number that names you - your slot plus 32768 - or -1 when not logged in. */
	public int getLocalEntity() {
		if (Client.localPlayer == null || this.client.localPid < 0) {
			return -1;
		}
		return this.client.localPid + 32768;
	}

	/**
	 * Whom an actor is facing, as a FACE_ENTITY number, or -1 for nobody (or an actor not in view).
	 *
	 * The server points FACE_ENTITY at whatever the actor is interacting with - attacking,
	 * talking to, following - and clears it when that ends (Engine-TS
	 * PathingEntity.setFaceEntity), so for your own player, {@code getInteracting(getLocalEntity())}
	 * is RuneLite's {@code getLocalPlayer().getInteracting()}.
	 */
	public int getInteracting(int entity) {
		jagex2.dash3d.ClientEntity e = this.liveEntity(entity);
		return e == null || e.field1156 < 0 || e.field1156 == 65535 ? -1 : e.field1156;
	}

	/**
	 * The actor a FACE_ENTITY number names, built as {@link #getNpcs()} and {@link #getPlayers()}
	 * build them - a multinpc's child's name, the last health bar for an npc, none for a player -
	 * or null for nobody in view.
	 */
	public Actor getActor(int entity) {
		jagex2.dash3d.ClientEntity e = this.liveEntity(entity);
		if (e == null || !inScene(e.field1157, e.field1158)) {
			return null;
		}
		if (e instanceof ClientPlayer) {
			// One player's last health bar, for Opponent information; see Actor.health.
			ClientPlayer p = (ClientPlayer) e;
			int barMost = p.field1144;
			return new Actor(p.name, p.field1675, -1, p.field1157, p.field1158, p.field1148, p == Client.localPlayer,
				barMost > 0 ? p.field1143 : -1, barMost > 0 ? barMost : -1);
		}
		ClientNpc npc = (ClientNpc) e;
		NpcType shown = shown(npc.field1370);
		// field1144 is 0 until the first hitsplat arrives, and then the bar's most.
		int most = npc.field1144;
		return new Actor(shown.field1455, shown.field1442, (int) npc.field1370.field1431, npc.field1157,
			npc.field1158, npc.field1148, false, most > 0 ? npc.field1143 : -1, most > 0 ? most : -1);
	}

	/**
	 * Every npc and player in view that is facing you, nearest first, as FACE_ENTITY numbers. The
	 * same test as {@link #getNpcsFacingYou()}, with players included and numbers handed back, so
	 * a plugin can follow one of them.
	 */
	public int[] getEntitiesFacingYou() {
		ClientPlayer me = Client.localPlayer;
		if (me == null) {
			return new int[0];
		}
		List<long[]> found = new ArrayList<long[]>();
		for (int n = 0; n < this.client.npcCount; n++) {
			int id = this.client.npcIds[n];
			if (id < 0 || id >= this.client.npcs.length) {
				continue;
			}
			ClientNpc npc = this.client.npcs[id];
			if (npc == null || !npc.method351() || npc.field1370 == null || !inScene(npc.field1157, npc.field1158)
				|| this.facing(npc.field1156) != FACING_YOU) {
				continue;
			}
			found.add(new long[] { distance(npc, me), id });
		}
		for (int n = 0; n < this.client.playerCount; n++) {
			int id = this.client.playerIds[n];
			if (id < 0 || id >= this.client.players.length) {
				continue;
			}
			ClientPlayer other = this.client.players[id];
			if (other == null || other == me || !other.method351() || !inScene(other.field1157, other.field1158)
				|| this.facing(other.field1156) != FACING_YOU) {
				continue;
			}
			found.add(new long[] { distance(other, me), id + 32768 });
		}
		java.util.Collections.sort(found, new java.util.Comparator<long[]>() {
			public int compare(long[] a, long[] b) {
				return a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : 0;
			}
		});
		int[] out = new int[found.size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = (int) found.get(i)[1];
		}
		return out;
	}

	/**
	 * Whether an actor's health bar is up: it took a hitsplat in the last six seconds (the 300
	 * client cycles Client.java keeps the bar for). Works for you too, with {@link
	 * #getLocalEntity()}: whether something has just hit you. Says nothing about how much.
	 */
	public boolean isInCombat(int entity) {
		jagex2.dash3d.ClientEntity e = this.liveEntity(entity);
		return e != null && e.field1142 > Client.loopCycle;
	}

	/** Squared distance between two actors' middles, in fine units. */
	private static long distance(jagex2.dash3d.ClientEntity a, jagex2.dash3d.ClientEntity b) {
		long dx = a.field1157 - b.field1157;
		long dz = a.field1158 - b.field1158;
		return dx * dx + dz * dz;
	}

	/**
	 * The npc or player a FACE_ENTITY number names, if it is in the client's live lists this tick.
	 *
	 * THE LIVE LISTS, not the arrays alone: npcs[] and players[] are mostly empty and can hold an
	 * entity the server has stopped sending, which is why getNpcs walks npcIds[] up to npcCount.
	 * The same walk here, so a number that has left the scene answers null.
	 */
	// ------------------------------------------------------------------ level 23: Bank

	/**
	 * Whether the bank is the main interface on show. Safe on the input thread: it reads two
	 * numbers.
	 */
	public boolean isBankOpen() {
		return this.client.bankOpen();
	}

	/**
	 * Opens the bank's search box, as its Search button does, and says whether it is open now.
	 * Nothing when the bank is not open, when any text box already has the keyboard (the search
	 * itself, an amount, a name, the PIN keypad - see {@link #isTextInputOpen}), so a shortcut never
	 * takes a box from under someone typing. Nothing is sent: the search is the client's. Game
	 * thread only.
	 */
	public boolean openBankSearch() {
		return this.client.openBankSearch();
	}

	/**
	 * A left click on this menu opens it instead of doing its top row, as a right click does -
	 * RuneLite's {@code MenuShouldLeftClick.setForceRightClick}. Ask from a
	 * {@link jagex2.client.plugin.event.MenuBuilt} handler: it lasts until the menu is rebuilt,
	 * which is every frame, so it is asked again each time and goes the moment the cursor leaves
	 * whatever it was about. Takes nothing away - every row is still on the menu - and a menu of
	 * Cancel alone is never forced open.
	 */
	public void forceRightClick() {
		this.client.menuForceRightClick = true;
	}

	private jagex2.dash3d.ClientEntity liveEntity(int entity) {
		ClientPlayer me = Client.localPlayer;
		if (entity < 0 || me == null) {
			return null;
		}
		if (entity < 32768) {
			for (int n = 0; n < this.client.npcCount; n++) {
				if (this.client.npcIds[n] == entity && entity < this.client.npcs.length) {
					ClientNpc npc = this.client.npcs[entity];
					return npc == null || npc.field1370 == null || !npc.method351() ? null : npc;
				}
			}
			return null;
		}
		int slot = entity - 32768;
		// Client.java's own reading: the local player is not in playerIds[], it is the one whose
		// slot the login packet gave as localPid.
		if (slot == this.client.localPid) {
			return me;
		}
		for (int n = 0; n < this.client.playerCount; n++) {
			if (this.client.playerIds[n] == slot && slot < this.client.players.length) {
				ClientPlayer p = this.client.players[slot];
				return p == null || p == me || !p.method351() ? null : p;
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ level 24: Bank tags

	/**
	 * Whether the Old School bank is open on screen: the bank window is the open main interface and
	 * the server speaks the newer bank (varp 2567). What {@link Plugin#setBankTagTabs} and
	 * {@link Plugin#setBankView} need to be true to show anything. The bank's items are
	 * {@code getInvSlots(ItemSlot.BANK)}.
	 */
	public boolean isOsrsBankOpen() {
		return this.client.bankTagsOpen();
	}

	/**
	 * The item a noted obj is a note of, or the obj itself when it is not a note - RuneLite's
	 * canonicalize, so a tag put on a noted item belongs to the item. A bank placeholder is already
	 * the item's own obj (with a count of 0), so it needs nothing.
	 */
	public int getUnnotedObj(int objId) {
		ObjType type = objType(objId);
		if (type == null || type.field825 == -1 || type.field815 < 0) {
			return objId;
		}
		return type.field815;
	}

	/** A plugin's bank view changed: rebuild the grid's map from what the running plugins want now. */
	void bankViewChanged() {
		this.client.applyBankSearch();
	}

	// ------------------------------------------------------------------ level 25: batch A
	// Chat timestamps, Report button, Friend list, Examine and Logout timer.

	/** The world this client is on, as the friends list's title says it ("World 1"). */
	public int getWorld() {
		return Client.nodeId - 9;
	}

	/** How many names are on the friends list, or -1 while it is still loading (as getFriendNames). */
	public int getFriendCount() {
		if (!this.isLoggedIn() || this.client.friendlistStatus != 2) {
			return -1;
		}
		return this.client.friendCount;
	}

	/** How many names are on the ignore list, or -1 before it has arrived. */
	public int getIgnoreCount() {
		if (!this.isLoggedIn() || this.client.friendlistStatus == 0) {
			return -1;
		}
		return this.client.ignoreCount;
	}

	/**
	 * How many friends this account may have: what the SERVER allows, 200 for a member and 100 for
	 * anyone else (Engine-TS FriendServerRepository.addFriend), by the members flag the server sent
	 * this session. A plugin saying "12/200" should not have to know the rule.
	 */
	public int getFriendListLimit() {
		return this.client.friendListLimit();
	}

	/** How many names this account may ignore: 100 for everyone (FriendServerRepository.addIgnore). */
	public int getIgnoreListLimit() {
		return Client.IGNORE_LIMIT;
	}

	/**
	 * The world a friend is on as the friends list writes it ("World 3" is 3), 0 when they are
	 * offline, and -1 for a name that is not on the list or a list still loading.
	 */
	public int getFriendWorld(String name) {
		if (name == null || !this.isLoggedIn() || this.client.friendlistStatus != 2 || this.client.friendName37 == null) {
			return -1;
		}
		long name37 = jagex2.jstring.JString.toBase37(name);
		for (int i = 0; i < this.client.friendCount && i < this.client.friendName37.length; i++) {
			if (this.client.friendName37[i] == name37) {
				int node = this.client.friendWorld[i];
				return node == 0 ? 0 : node < 200 ? node - 9 : node - 219;
			}
		}
		return -1;
	}

	/**
	 * How long it has been, in milliseconds, since this client last sent the server something the
	 * SERVER counts as the player being there - an action, a click, the camera, the mouse moved, a
	 * chat line - or -1 when not logged in. The clock the server's idle logout runs on (Engine-TS
	 * World.processLogouts and UserInput.isUserInput); see Client.lastUserInputMillis for what does
	 * and does not count. A read: nothing here keeps anybody logged in.
	 */
	public long getMillisSinceInput() {
		if (!this.isLoggedIn() || this.client.lastUserInputMillis <= 0L) {
			return -1L;
		}
		return Math.max(0L, System.currentTimeMillis() - this.client.lastUserInputMillis);
	}

	/**
	 * Whether the server counts this account as an administrator or above. The rank byte the server
	 * sends at login is the chat crown (ChatCrown.chatCrown), which is 2 or more exactly when the
	 * account's staff level is 3 or more - the level the idle logout leaves alone.
	 */
	public boolean isAdministrator() {
		return this.isLoggedIn() && this.client.staffmodlevel >= 2;
	}

	/**
	 * Chat history's restore, with the time the message first arrived, so a chat timestamp says when
	 * it was said rather than when it was put back. 0 is now.
	 */
	public void restoreChatMessage(String sender, String message, int type, String channel, long time) {
		if (this.manager != null && message != null) {
			this.manager.replayChatMessage(sender, message, type, channel, time);
		}
	}

	/** When a chat message arrived (System.currentTimeMillis()), by its ChatMessage.id; 0 once it has gone. */
	public long getChatMessageTime(int id) {
		return this.client.messageTimeOf(id);
	}

	// ------------------------------------------------------------------ level 27: Inventory grid, Interact highlight, Metronome, Screen markers

	/**
	 * The item being dragged out of an inventory grid, as {component, slot, obj, count, layer}, or
	 * null when nothing is - Inventory grid's RuneLite client.getDraggedWidget.
	 *
	 * ONLY ONCE IT IS A DRAG: the cursor has gone more than five pixels from the press and the press
	 * has been held for as long as the client wants before letting go moves the item - five client
	 * cycles, or what Anti-drag has asked for (setDragDelay). The same two tests the release makes,
	 * so a grid drawn from this is up exactly when letting go would drop the item somewhere, and
	 * not for an ordinary click. {@code layer} is where the grid is drawn, as getHoveredItem's is;
	 * {@code slot} is -1 for a bank layout's faded item, which has no slot.
	 */
	public int[] getDraggedItem() {
		if (this.client.objDragArea == 0 || !this.client.objGrabThreshold
			|| this.client.objDragCycles < this.client.pluginDragCycles) {
			return null;
		}
		Component com = component(this.client.objDragInterfaceId);
		int slot = this.client.objDragSlot;
		if (!Component.holdsInv(com)) {
			return null;
		}
		int obj = slot >= 0 && slot < com.invSlotObjId.length ? decodeSlotObj(com.invSlotObjId[slot]) : -1;
		int count = slot >= 0 && slot < com.invSlotObjCount.length ? com.invSlotObjCount[slot] : 0;
		int area = this.client.objDragArea;
		int layer = area == 2 ? Overlay.LAYER_SIDEBAR : area == 3 ? Overlay.LAYER_CHAT : Overlay.LAYER_SCREEN;
		return new int[] { com.id, slot, obj, count, layer };
	}

	/**
	 * Where one cell of any inventory grid on the side panel is, as {x, y, width, height} in the
	 * sidebar's own coordinates, or null when that grid is not showing there. {@link
	 * #getSidebarInvCellBounds(int)} for any grid rather than only the inventory tab's: the bag beside
	 * an open bank is a different component (ItemSlot.BANK_SIDE) in the same place.
	 */
	public int[] getSidebarInvCellBounds(int comId, int cell) {
		int root = this.client.sidebarInterfaceId != -1 ? this.client.sidebarInterfaceId
			: this.client.selectedTab >= 0 && this.client.selectedTab < this.client.tabInterfaceId.length
				? this.client.tabInterfaceId[this.client.selectedTab] : -1;
		Component open = root == -1 ? null : component(root);
		return open == null ? null : this.cellBounds(open, 0, 0, comId, cell);
	}

	/**
	 * The menu row the cursor is on while the right-click menu is open, or the row a left click
	 * would take while it is not, or -1 with no menu - for {@link #getMenuTarget}. What Interact
	 * highlight outlines as "hovered": the thing a click now would act on.
	 */
	public int getHoveredMenuIndex() {
		return this.client.hoveredMenuIndex();
	}

	/**
	 * Whether the player has somewhere to walk to - the flag on the minimap is up. It comes down
	 * when they arrive, which is how Interact highlight lets go of a loc once you are at it.
	 */
	public boolean hasDestination() {
		return this.client.flagSceneTileX != 0;
	}

	/** The one outline buffer, reused: see ModelOutline. */
	private final ModelOutline outline = new ModelOutline();

	/**
	 * Draws the outline of what a menu target is - an npc, a player, a loc or an obj on the floor -
	 * round the model the scene drew this frame, RuneLite's ModelOutlineRenderer.drawOutline: the
	 * silhouette's own edge, `width` pixels thick (1 to 16), in colour (0xRRGGBB) at alpha (0 to
	 * 255), its outermost `feather` rings fading. Returns false when there was nothing to outline:
	 * the thing is gone, hidden (Entity hider), or not on screen.
	 *
	 * WHICH ONE: an npc and a player by {@link jagex2.client.plugin.event.MenuOptionClicked.Target#index};
	 * a loc by its id and the tile the menu row carries (its south-west corner, as getLocHull's);
	 * an obj on the floor ({@code GROUND}) by its id and tile, and only while it is one of the three
	 * the pile shows.
	 *
	 * From a {@link Overlay#LAYER_SCENE} overlay, after the scene is drawn: it projects what the
	 * scene drew, the way the scene projects it, so the outline is where the click lands.
	 */
	public boolean drawOutline(OverlayGraphics g, jagex2.client.plugin.event.MenuOptionClicked.Target target,
		int colour, int alpha, int width, int feather) {
		if (g == null || target == null || this.client.scene == null || !this.isLoggedIn()) {
			return false;
		}
		jagex2.dash3d.Square[][][] squares = this.client.scene.field1018;
		int level = this.client.currentLevel;
		if (level < 0 || level >= squares.length) {
			return false;
		}
		this.outline.begin(jagex2.graphics.Pix2D.width2d, jagex2.graphics.Pix2D.height2d);
		if (target.is(jagex2.client.plugin.event.MenuOptionClicked.Target.NPC)
			|| target.is(jagex2.client.plugin.event.MenuOptionClicked.Target.PLAYER)) {
			jagex2.dash3d.ClientEntity entity = null;
			int i = target.index;
			if (target.is(jagex2.client.plugin.event.MenuOptionClicked.Target.NPC)) {
				entity = i >= 0 && i < this.client.npcs.length ? this.client.npcs[i] : null;
			} else {
				entity = i >= 0 && i < this.client.players.length ? this.client.players[i] : null;
			}
			if (entity == null) {
				return false;
			}
			jagex2.dash3d.Square square = this.squareAt(squares, level, entity.field1157 >> 7, entity.field1158 >> 7);
			for (int s = 0; square != null && s < square.field1390; s++) {
				// The scene's own entry for it: not there at all when it is hidden, or when it shares
				// a tile with another one the scene drew instead.
				jagex2.dash3d.Sprite sprite = square.field1391[s];
				if (sprite != null && sprite.field80 == entity) {
					this.outlineSource(sprite.field80, sprite.field81, sprite.field78, sprite.field77, sprite.field79);
					break;
				}
			}
		} else if (target.is(jagex2.client.plugin.event.MenuOptionClicked.Target.LOC)) {
			jagex2.dash3d.Square square = this.squareAt(squares, level, target.sceneTileX, target.sceneTileZ);
			if (square == null) {
				return false;
			}
			int id = target.id;
			jagex2.dash3d.Wall wall = square.field1386;
			if (wall != null && (wall.field1539 >> 14 & 0x7FFF) == id) {
				this.outlineSource(wall.field1537, 0, wall.field1533, wall.field1532, wall.field1534);
				this.outlineSource(wall.field1538, 0, wall.field1533, wall.field1532, wall.field1534);
			}
			jagex2.dash3d.Decor decor = square.field1387;
			// A diagonal decoration is drawn at a corner offset of the scene's own; getLocHull leaves
			// it out for the same reason, and so does this.
			if (decor != null && (decor.field1412 >> 14 & 0x7FFF) == id && (decor.field1409 & 0x300) == 0) {
				this.outlineSource(decor.field1411, decor.field1410, decor.field1407, decor.field1406, decor.field1408);
			}
			for (int s = 0; s < square.field1390; s++) {
				jagex2.dash3d.Sprite sprite = square.field1391[s];
				if (sprite != null && (sprite.field88 >> 29 & 0x3) == 2 && (sprite.field88 >> 14 & 0x7FFF) == id
					&& sprite.field82 == target.sceneTileX && sprite.field84 == target.sceneTileZ) {
					this.outlineSource(sprite.field80, sprite.field81, sprite.field78, sprite.field77, sprite.field79);
					break;
				}
			}
			jagex2.dash3d.GroundDecor ground = square.field1388;
			if (ground != null && (ground.field1314 >> 14 & 0x7FFF) == id) {
				this.outlineSource(ground.field1313, 0, ground.field1311, ground.field1310, ground.field1312);
			}
		} else if (target.is(jagex2.client.plugin.event.MenuOptionClicked.Target.GROUND)) {
			jagex2.dash3d.Square square = this.squareAt(squares, level, target.sceneTileX, target.sceneTileZ);
			jagex2.dash3d.GroundObject pile = square == null ? null : square.field1389;
			if (pile == null) {
				return false;
			}
			// The three the pile shows, each where the scene draws it - raised onto a table when the
			// tile has one (field643).
			jagex2.dash3d.ModelSource[] shown = { pile.field639, pile.field640, pile.field641 };
			for (int s = 0; s < shown.length; s++) {
				if (shown[s] instanceof ClientObj && ((ClientObj) shown[s]).field873 == target.id) {
					this.outlineSource(shown[s], 0, pile.field637, pile.field636 - pile.field643, pile.field638);
					break;
				}
			}
		} else {
			return false;
		}
		return this.outline.draw(g, colour & 0xFFFFFF, alpha, width, feather);
	}

	private jagex2.dash3d.Square squareAt(jagex2.dash3d.Square[][][] squares, int level, int x, int z) {
		if (x < 0 || z < 0 || x >= squares[level].length || z >= squares[level][x].length) {
			return null;
		}
		return squares[level][x][z];
	}

	/** One model of the thing, where the scene put it, into the outline's mask. */
	private void outlineSource(jagex2.dash3d.ModelSource source, int yaw, int x, int y, int z) {
		if (source == null) {
			return;
		}
		jagex2.dash3d.Model model;
		try {
			model = source instanceof jagex2.dash3d.Model ? (jagex2.dash3d.Model) source : source.method239();
		} catch (RuntimeException noModel) {
			return;
		}
		this.outline.addModel(model, yaw, x - this.client.cameraX, y - this.client.cameraY, z - this.client.cameraZ,
			jagex2.dash3d.Model.sinTable[this.client.cameraPitch & 0x7FF],
			jagex2.dash3d.Model.cosTable[this.client.cameraPitch & 0x7FF],
			jagex2.dash3d.Model.sinTable[this.client.cameraYaw & 0x7FF],
			jagex2.dash3d.Model.cosTable[this.client.cameraYaw & 0x7FF],
			jagex2.graphics.Pix3D.zoom, jagex2.graphics.Pix3D.centerX, jagex2.graphics.Pix3D.centerY);
	}

	/**
	 * Plays one of the game's sound effects NOW, at a volume of the plugin's own, 0 (none) to 127 -
	 * RuneLite's sound effect volume scale, where 96 is its "medium high" - whatever the Options
	 * tab's sound effect volume is set to, and whether it is on at all. RuneLite's metronome does
	 * exactly this by setting the game's volume around its call; here the volume goes with the
	 * sound instead, so the game's own setting is never touched.
	 *
	 * NOT IN THE SERVER'S QUEUE. playSound puts its sound in the queue the server's sounds wait in;
	 * this plays straight away beside them, on the client's voices, so a metronome is not held up
	 * behind a fight's sounds and cannot take the place of one. Checked as playSound checks, so a
	 * bad id is dropped and logged rather than reported to the server; rate limited to ten a second.
	 */
	public void playSound(int id, int volume) {
		if (Client.lowMem || volume <= 0) {
			return;
		}
		if (!this.hasSound(id)) {
			DevLog.log("PLUGIN", "a plugin asked for sound " + id + ", which this cache has none of");
			return;
		}
		long now = System.currentTimeMillis();
		if (now - this.lastVolumeSound < 100L) {
			return;
		}
		this.lastVolumeSound = now;
		try {
			jagex2.io.Packet wave = jagex2.sound.Wave.method479(1, (byte) 6, id);
			if (wave != null) {
				sign.signlink.pluginwave(wave.data, wave.pos, volume);
			}
		} catch (RuntimeException noSound) {
			DevLog.log("PLUGIN", "sound " + id + " could not be built", noSound);
		}
	}

	private long lastVolumeSound;

	/**
	 * Asks the client to put every part of the game window on the screen again next frame - for a
	 * {@link Overlay#LAYER_TOP} overlay whose drawing has changed over the side panel, the chatbox or
	 * the stone round them, which fixed mode draws only when they change. Resizable mode redraws the
	 * whole window every frame and needs nothing.
	 */
	public void requestFrameRedraw() {
		this.client.redrawFrame = true;
	}

	// ------------------------------------------------------------------ level 28: aggression, specs, quest list

	/**
	 * How many times the server has PLACED your player since the client started - a teleport move
	 * in player info, rather than a walked or run step - and {@link #isLastTeleportJump()} says
	 * whether the last of them was a jump.
	 *
	 * A plugin keeps the count and compares it each game tick: one more means this tick's position
	 * came by being put there, which a walk of a tile or two cannot be told apart from by position
	 * alone (a ladder's telejump of one tile reads exactly like a step).
	 *
	 * Logging in counts too - the first placement of every session is one of these.
	 */
	public int getTeleportCount() {
		return this.client.localTeleports;
	}

	/**
	 * Whether the last placement carried player info's telejump bit. The engine sets it for a
	 * p_telejump, any move to another level, a reconnect, and any same-level move of more than two
	 * tiles in a tick (PathingEntity.validateDistanceWalked) - which is why the Npc aggression
	 * timer still has to treat a long same-level jump as "one of two things".
	 */
	public boolean isLastTeleportJump() {
		return this.client.localTelejump;
	}

	/**
	 * The hitsplats showing on an npc or player right now, by its FACE_ENTITY number (see
	 * {@link #getActor}), three ints to a splat as {@link #getOwnHitsplats()} gives them: type,
	 * number, and the client cycle it appeared on. Empty for nobody in view.
	 *
	 * WHOSE HIT IT WAS IS NOT SAID: this client's hitsplats carry no "mine" flag, so on an npc
	 * that others are hitting too a plugin can only narrow by WHEN a splat arrived. What is on
	 * screen over every actor nearby, and a read.
	 */
	public int[] getHitsplats(int entity) {
		jagex2.dash3d.ClientEntity e = this.liveEntity(entity);
		if (e == null || e.field1179 == null || e.field1178 == null || e.field1177 == null) {
			return new int[0];
		}
		int now = Client.loopCycle;
		int n = 0;
		int[] out = new int[e.field1179.length * 3];
		for (int i = 0; i < e.field1179.length && i < e.field1178.length && i < e.field1177.length; i++) {
			if (e.field1179[i] > now) {
				out[n++] = e.field1178[i];
				out[n++] = e.field1177[i];
				out[n++] = e.field1179[i] - HITSPLAT_CYCLES;
			}
		}
		return n == out.length ? out : java.util.Arrays.copyOf(out, n);
	}

	/** The client's clock, in the cycles {@link #getHitsplats} stamps a splat with. */
	public int getClientCycle() {
		return Client.loopCycle;
	}

	/** The interface the side panel shows: a side modal's, else the open tab's; -1 for none. */
	private int sidebarRoot() {
		if (this.client.sidebarInterfaceId != -1) {
			return this.client.sidebarInterfaceId;
		}
		return this.getTabInterfaceId(this.client.selectedTab);
	}

	/** A component of the interface the side panel shows now, or null for anything else. */
	private Component onSidebar(int comId) {
		int root = this.sidebarRoot();
		Component com = root == -1 ? null : component(comId);
		return com == null || com.layer != root ? null : com;
	}

	/**
	 * The components inside a layer of the side panel, in the interface's own order, or null when
	 * the layer is not a layer of what the panel shows now. A quest list's rows are the children of
	 * its scroll layer.
	 */
	public int[] getSidebarChildren(int layerId) {
		Component layer = this.onSidebar(layerId);
		return layer == null || layer.type != 0 || layer.children == null ? null : layer.children.clone();
	}

	/**
	 * Where the interface puts a component of the side panel inside its layer, as {x, y}: the
	 * place the .if file gives it, before any scroll and before any move - by the server's
	 * if_setposition or a plugin's {@link Plugin#moveComponent}. Null when it is not on the panel.
	 */
	public int[] getSidebarComponentPlace(int comId) {
		Component com = this.onSidebar(comId);
		Component parent = com == null ? null : parentOf(component(com.layer), comId, 0);
		if (parent == null) {
			return null;
		}
		for (int i = 0; i < parent.children.length; i++) {
			if (parent.children[i] == comId) {
				return new int[] { parent.childX[i], parent.childY[i] };
			}
		}
		return null;
	}

	/** The layer holding a component, searched from the root down; null when it is not in it. */
	private static Component parentOf(Component layer, int comId, int depth) {
		if (layer == null || layer.type != 0 || layer.children == null || layer.childX == null
			|| layer.childY == null || depth > 16) {
			return null;
		}
		for (int i = 0; i < layer.children.length; i++) {
			if (layer.children[i] == comId) {
				return layer;
			}
			Component child = component(layer.children[i]);
			Component found = child == null ? null : parentOf(child, comId, depth + 1);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * The colour a text component of the side panel is drawn in now, 0xRRGGBB, or -1 when it is not
	 * on the panel. What the server last set with if_setcolour, or the .if file's own colour when it
	 * has set none.
	 *
	 * THE SERVER'S COLOURS ARRIVE IN FIFTEEN BITS. if_setcolour carries five bits a channel, and the
	 * client rebuilds a colour from them with the low three bits of each channel zero - the quest
	 * list's red, sent as 0xFF0000, reads 0xF80000 here, while a row the server never touched still
	 * reads the .if file's exact 0xFF0000. Compare channels' top five bits, not exact values.
	 */
	public int getSidebarComponentColour(int comId) {
		Component com = this.onSidebar(comId);
		return com == null ? -1 : com.colour;
	}

	/**
	 * A plugin's move of a component, done as the server's if_setposition does it - the offset the
	 * client adds to the place the interface gives the component, for drawing and the mouse alike.
	 * Remembered with what was there before, so it can be put back.
	 */
	boolean moveComponent(int comId, int dx, int dy) {
		Component com = this.onSidebar(comId);
		if (com == null || com.field710 == dx && com.field741 == dy) {
			return false;
		}
		com.field710 = dx;
		com.field741 = dy;
		this.client.redrawSidebar = true;
		return true;
	}

	/** The scroll height of a scroll layer of the side panel, clamping its scroll to fit. */
	boolean setScrollHeight(int comId, int height) {
		Component com = this.onSidebar(comId);
		// Never shorter than the layer itself, and compared as set: a list asked to be shorter
		// than its window would otherwise be "changed" - and the panel repainted - every frame.
		int target = Math.max(height, com == null ? 0 : com.height);
		if (com == null || com.type != 0 || com.scroll == target) {
			return false;
		}
		com.scroll = target;
		if (com.field713 > com.scroll - com.height) {
			com.field713 = com.scroll - com.height;
		}
		if (com.field713 < 0) {
			com.field713 = 0;
		}
		this.client.redrawSidebar = true;
		return true;
	}

	/**
	 * The component object the client holds for an id, decoded if it was not yet, so a plugin's
	 * move is remembered against - and undone only on - the very object it changed.
	 */
	static Object liveComponent(int comId) {
		return component(comId);
	}

	/** Puts a moved component's offset back, if the client still holds the object that was moved. */
	static void restoreComponent(int comId, Object instance, int dx, int dy, int scroll) {
		Component[] types = Component.types;
		Component com = types == null || comId < 0 || comId >= types.length ? null : types[comId];
		if (com == null || com != instance) {
			return; // reloaded from the cache since: it is the interface's own again already
		}
		com.field710 = dx;
		com.field741 = dy;
		if (scroll >= 0 && com.type == 0) {
			com.scroll = scroll;
			if (com.field713 > com.scroll - com.height) {
				com.field713 = Math.max(0, com.scroll - com.height);
			}
		}
	}

	/** Current offset and scroll height of a component object, for remembering before a move. */
	static int[] componentState(Object instance) {
		Component com = (Component) instance;
		return com == null ? null : new int[] { com.field710, com.field741, com.scroll };
	}

	/**
	 * What has been typed so far into the input box this plugin opened with
	 * {@link Plugin#openTextInput}, or null when that box is not open - a search that narrows as
	 * the player types, as RuneLite's quest search does.
	 */
	String getTextInput(Plugin owner) {
		if (owner == null || owner != this.textInputOwner || !this.client.showSocialInput
			|| this.client.socialInputType != Client.PLUGIN_INPUT) {
			return null;
		}
		return this.client.socialInput == null ? "" : this.client.socialInput;
	}
}
