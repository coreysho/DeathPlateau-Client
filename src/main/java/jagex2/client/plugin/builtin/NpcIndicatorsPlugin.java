package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import jagex2.client.plugin.Actor;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;
import jagex2.client.plugin.event.MenuBuilt;
import jagex2.client.plugin.event.NpcDespawned;
import jagex2.client.plugin.event.SettingsMenuOpening;
import jagex2.client.MenuSwaps;

/**
 * Marks the npcs you name, so you can find them in a crowd.
 *
 * The case it earns its keep in is a busy one: a slayer task in a dungeon of six other monsters,
 * an npc you need among the shop crowd in Varrock, a boss whose spawn you want to see the moment
 * it lands. A 2006 client gives you a name on hover and nothing at a glance.
 *
 * MATCHING IS BY SUBSTRING, case-insensitive, on a comma-separated list - so "goblin" finds a
 * Goblin and a Goblin Guard, and you do not have to know which of the two the config calls it.
 * The alternative, exact names, reads as "nothing happened" the first time a player guesses the
 * name slightly wrong, and a highlight that silently does nothing is worse than one that catches
 * a little too much.
 *
 * ADDING AND REMOVING IS ALSO SHIFT-RIGHT-CLICK, which is how a player will actually do it, with
 * RuneLite's two rows on the settings menu over any npc:
 *
 *   "Tag"     marks THAT npc and no other - one goblin of six. Kept by the npc's index, in memory
 *             only, and dropped the moment that npc leaves (see the single tags section).
 *   "Tag-All" marks every npc of that name. It writes the same comma-separated setting the box
 *             holds, so the two are one thing seen two ways rather than two stores to keep in
 *             step - and it is an EXACT term while matching is a substring, so "Un-tag-All
 *             Goblin" cannot take "Goblin Guard" with it.
 *
 * Typing a list is the escape hatch, not the path.
 *
 * A TERM MAY CARRY ITS OWN COLOUR, written "Goblin=FF0000". Three monsters marked in the same
 * green tell you which three are interesting and nothing else, which is the same argument the
 * per-item colours in Ground items are built on. A term with no colour uses the plugin's.
 *
 * A SCENE-LAYER OVERLAY, like Tile indicators and for the same reason: it is attached to things
 * in the world, so dragging it could only ever point it somewhere wrong.
 *
 * NOTHING HERE CAN ACT. An {@link Actor} is a snapshot of name, place and size, with no handle on
 * the entity behind it, so this draws and nothing more - no clicking, no following, no attacking.
 * That is the line the whole plugin API is drawn on: a plugin draws and reads, the client owns
 * input and the socket.
 */
@PluginDescriptor(
	name = "Npc indicators",
	description = "Marks the npcs you name or tag, by tile and by name tag",
	key = "npc-indicators",
	apiLevel = 22
)
public final class NpcIndicatorsPlugin extends Plugin {

	/**
	 * The settings menu's words, RuneLite's own (npchighlight/NpcIndicatorsPlugin): one npc, and
	 * every npc of the name. Constants, so the rows and the test agree.
	 */
	static final String TAG = "Tag";
	static final String UNTAG = "Un-tag";
	static final String TAG_ALL = "Tag-All";
	static final String UNTAG_ALL = "Un-tag-All";

	/** The two values {@link #tagPosition} takes. Constants, so the choices and the test agree. */
	static final String ABOVE = "Above";
	static final String AT_FEET = "At feet";

	/** The two values {@link #tileStyle} takes. */
	static final String EVERY_TILE = "Every tile";
	static final String ANCHOR_TILE = "South-west tile";

	/**
	 * How far above the ground the name tag is drawn, in scene units - 128 to a tile, so this is
	 * a little under two tiles up.
	 *
	 * A constant rather than the model's real height, because a plugin cannot see models. Too low
	 * and the tag sits inside the npc; this clears a human-sized one, and a bigger npc gets a
	 * little more from its size below.
	 */
	private static final int TAG_HEIGHT = 230;

	/** Extra height per tile of size, so a big npc's tag clears it too. */
	private static final int TAG_HEIGHT_PER_SIZE = 70;

	/**
	 * How many matching npcs are drawn in one frame.
	 *
	 * A cap because the cost is per-npc projection and text, and a name like "a" would match every
	 * npc in a crowded scene. Nearest first (getNpcs sorts), so the cap drops the far ones, which
	 * are the ones a player is least looking for.
	 */
	static final int DEFAULT_MAX_DRAWN = 32;
	static final int MIN_MAX_DRAWN = 1;
	static final int MAX_MAX_DRAWN = 64;

	/** A border is at least one pixel, and five is already thicker than a distant tile. */
	static final int MIN_BORDER = 1;
	static final int MAX_BORDER = 5;

	@ConfigItem(keyName = "names",
		name = "Npcs to mark, comma separated (part of a name is enough)")
	public String names = "";

	@ConfigItem(keyName = "colour", name = "Marker colour", colour = true)
	public String colour = "00FF00";

	@ConfigItem(keyName = "tile", name = "Outline the tiles they stand on")
	public boolean tile = true;

	@ConfigItem(keyName = "tag", name = "Show their name above them")
	public boolean tag = true;

	@ConfigItem(keyName = "level", name = "Include the combat level in the name")
	public boolean level = false;

	/**
	 * Over the npc's head, or on the ground at its feet.
	 *
	 * A drop-down rather than a boolean called something like "tagAtFeet", because there is no
	 * reading of that name that tells a player which way round it goes.
	 */
	@ConfigItem(keyName = "tagPosition", name = "Where the name sits",
		description = "Over its head, or on the ground", choices = { ABOVE, AT_FEET })
	public String tagPosition = ABOVE;

	@ConfigItem(keyName = "tileStyle", name = "Which tiles to outline",
		description = "A big npc stands on several", choices = { EVERY_TILE, ANCHOR_TILE })
	public String tileStyle = EVERY_TILE;

	@ConfigItem(keyName = "borderWidth", name = "Outline thickness, in pixels")
	public int borderWidth = MIN_BORDER;

	@ConfigItem(keyName = "textOutline", name = "Outline the name",
		description = "Instead of a drop shadow, which a light floor swallows")
	public boolean textOutline = false;

	@ConfigItem(keyName = "maxDrawn", name = "Most npcs marked at once",
		description = "A short term can match a whole crowd")
	public int maxDrawn = DEFAULT_MAX_DRAWN;

	@ConfigItem(keyName = "menuColour", name = "Colour their right-click options",
		description = "Every row for a marked npc, in its colour")
	public boolean menuColour = false;

	@ConfigItem(keyName = "notifyAppears", name = "Notify when a marked npc appears",
		description = "When one you named was not in the scene a moment ago")
	public boolean notifyAppears = false;

	// Map round: respawn timers, the setting RuneLite's NPC Indicators has. See NpcRespawnTimers.

	/** The two values {@link #respawnFor} takes. */
	static final String RESPAWN_MARKED = "Npcs I mark";
	static final String RESPAWN_EVERY = "Every npc";

	@ConfigItem(keyName = "respawnTimer", name = "Show when a killed npc will respawn",
		description = "A countdown on the tile it comes back to")
	public boolean respawnTimer = false;

	/**
	 * Marked npcs only, as RuneLite does it, or every npc that dies in view.
	 *
	 * EVERY NPC IS OFFERED because the case it is for - waiting on a slayer monster, or on the
	 * one cow nobody else is killing - is often an npc nobody thought to mark, and the timers
	 * only ever appear on tiles where something just died in front of you.
	 */
	@ConfigItem(keyName = "respawnFor", name = "Respawn timers for",
		description = "Only the npcs on your list, or anything you see die",
		choices = { RESPAWN_MARKED, RESPAWN_EVERY })
	public String respawnFor = RESPAWN_MARKED;

	/**
	 * Made on first use: the table is twelve thousand spawns, and most players never turn it on.
	 * Package-visible so NpcRespawnTest can hand it a table of its own.
	 */
	NpcRespawnTimers respawns;

	/** The clock. A field so NpcRespawnTest can run the timers on a clock of its own. */
	TimersPlugin.Clock respawnClock = new TimersPlugin.Clock();

	protected void startUp() {
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public void render(OverlayGraphics g) {
				NpcIndicatorsPlugin.this.draw(g);
			}
		});
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public void render(OverlayGraphics g) {
				NpcIndicatorsPlugin.this.drawRespawns(g);
			}
		});
	}

	protected void shutDown() {
		if (this.respawns != null) {
			this.respawns.clear();
		}
		this.tagged.clear();
	}

	private void draw(OverlayGraphics g) {
		if (!this.ctx.isLoggedIn() || (!this.tile && !this.tag)) {
			return;
		}
		// Asked for once per frame, not once per npc: getNpcs walks the scene and allocates.
		List<Actor> npcs = this.ctx.getNpcs();
		int fallback = PluginConfig.parseColour(this.colour);
		int cap = maxDrawnFor(this.maxDrawn);
		int width = borderFor(this.borderWidth);
		boolean everyTile = everyTile(this.tileStyle);
		int drawn = 0;
		// THE ONES TAGGED ONE AT A TIME FIRST. A player picked each by hand, so the cap - which
		// keeps the nearest of a crowd a short term matched - should not be what hides one. In
		// its term's colour when its name is listed as well, the plugin's otherwise, and marked
		// exactly as a listed one is.
		List<Actor> singles = new ArrayList<Actor>();
		for (Map.Entry<Integer, Integer> tag : this.tagged.entrySet()) {
			Actor npc = this.taggedActor(tag.getKey().intValue(), tag.getValue().intValue());
			if (npc == null || drawn >= cap) {
				continue;
			}
			int own = termColour(npc.name, this.names, fallback);
			singles.add(npc);
			drawn++;
			this.mark(g, npc, own == 0 ? fallback : own, everyTile, width);
		}
		for (int i = 0; i < npcs.size() && drawn < cap; i++) {
			Actor npc = npcs.get(i);
			if (!matches(npc.name, this.names) || drawnAlready(singles, npc)) {
				continue;
			}
			int colour = termColour(npc.name, this.names, fallback);
			drawn++;
			this.mark(g, npc, colour, everyTile, width);
		}
	}

	/** One npc's marks: its tiles and its name tag, whichever the player has on. */
	private void mark(OverlayGraphics g, Actor npc, int colour, boolean everyTile, int width) {
		if (this.tile) {
			// Every tile it occupies by default, not just the one it is anchored to: a 3x3
			// boss outlined on its south-west tile looks like a mis-aimed marker rather than
			// a boss. The anchor alone is offered for anyone who wants the quieter mark.
			int span = everyTile ? npc.size : 1;
			for (int dx = 0; dx < span; dx++) {
				for (int dz = 0; dz < span; dz++) {
					TileIndicatorsPlugin.outlineTile(this.ctx, g,
						npc.sceneTileX + dx, npc.sceneTileZ + dz, colour, width);
				}
			}
		}
		if (this.tag) {
			this.drawTag(g, npc, colour);
		}
	}

	/**
	 * Whether this npc from getNpcs was already marked as a single tag this frame. Actor carries
	 * no index, so it is the same npc when it is the same config at the same fine position - and
	 * two that share both would be drawn on top of each other in the same colour anyway.
	 */
	static boolean drawnAlready(List<Actor> singles, Actor npc) {
		for (int i = 0; i < singles.size(); i++) {
			Actor single = singles.get(i);
			if (single.npcId == npc.npcId && single.sceneX == npc.sceneX && single.sceneZ == npc.sceneZ) {
				return true;
			}
		}
		return false;
	}

	private void drawTag(OverlayGraphics g, Actor npc, int colour) {
		int height = tagHeight(this.tagPosition, npc.size);
		// centreX/centreZ, so a big npc's tag is over the middle of it. project answers false for
		// anything the scene cannot place - behind the camera, or on the outermost tiles, which
		// projectFromGround refuses - and drawing from a failed projection is how an overlay ends
		// up with text pinned in the corner of the screen.
		if (!this.ctx.project(npc.centreX(), npc.centreZ(), height)) {
			return;
		}
		String text = label(npc, this.level);
		if (this.textOutline) {
			g.textCentredOutlined(this.ctx.getProjectedX(), this.ctx.getProjectedY(), text, colour);
		} else {
			g.textCentred(this.ctx.getProjectedX(), this.ctx.getProjectedY(), text, colour);
		}
	}

	// ------------------------------------------------------------------ the right-click menu

	/**
	 * Every row for a marked npc, in its colour.
	 *
	 * COLOUR ONLY. Level 6 offers a row's colour and its order and nothing else, and this uses
	 * only the colour: moving an npc's Attack row is a change to what a click does, which is the
	 * client's business rather than a plugin's.
	 *
	 * Returns on the first line unless the player asked, because MenuBuilt fires on every frame
	 * the cursor is over anything.
	 */
	@Subscribe
	public void onMenuBuilt(MenuBuilt event) {
		if (!this.menuColour) {
			return;
		}
		int fallback = PluginConfig.parseColour(this.colour);
		for (int i = 1; i < event.size; i++) {
			String name = menuNpcName(this.ctx.getMenuOption(i));
			if (name.length() == 0) {
				continue;
			}
			int colour = termColour(name, this.names, fallback);
			// A single tag colours the rows of THAT npc: the row's index, not its name. Asked only
			// when something is tagged, because this runs every frame the cursor is over anything.
			if (colour == 0 && !this.tagged.isEmpty() && this.isTagged(this.ctx.getMenuNpcIndex(i))) {
				colour = fallback;
			}
			if (colour == 0) {
				continue;
			}
			this.ctx.setMenuColour(i, colour);
		}
	}

	/**
	 * The npc name out of a menu row, or "" for a row that is not about an npc.
	 *
	 * The kind tag is how the client says what a row is about, and an npc's is "yel". Read
	 * through MenuSwaps, which already strips the tags and the combat-level suffix, so a term
	 * matches here exactly the way it matches a name tag in the world.
	 */
	static String menuNpcName(String option) {
		int at = MenuSwaps.tagAt(option);
		if (at < 0 || !"yel".equals(MenuSwaps.parseKind(option, at))) {
			return "";
		}
		return MenuSwaps.parseTarget(option, at);
	}

	// ------------------------------------------------------------------ tagging, on shift-right

	/**
	 * RuneLite's two rows on the settings menu over any npc, which is how a player will actually
	 * add one: "Tag" for the npc under the cursor, "Tag-All" for every npc of its name.
	 *
	 * IN RUNELITE'S ORDER, Tag above Tag-All. Rows go in bottom-upwards, so Tag-All is added
	 * first. Tag-All once per name and Tag once per npc: two goblins under the cursor offer a
	 * Tag each and one Tag-All, since tagging all of them twice is the same thing.
	 *
	 * Tag-All writes the same comma-separated setting the config box holds - see saveNames - so
	 * the menu and the box are one thing seen two ways. It matches the term EXACTLY: a substring
	 * rule would let "Un-tag-All Goblin" quietly take "Goblin Guard" with it.
	 *
	 * The two are independent, as in RuneLite: an npc marked by its name offers "Tag" for itself
	 * and "Un-tag-All" for the name, and taking either away leaves the other.
	 */
	@Subscribe
	public void onSettingsMenuOpening(SettingsMenuOpening event) {
		// Stale tags out first, so a row never offers to Un-tag an npc that has been replaced.
		this.pruneTags();
		for (int i = 0; i < event.getTargets().size(); i++) {
			final SettingsMenuOpening.Target target = event.getTargets().get(i);
			// "yel" is the client's kind tag for an npc. Not the word "npc": Target.kind carries
			// the tag the menu row was written with.
			if (!"yel".equals(target.kind)) {
				continue;
			}
			final String name = target.name;
			if (!this.seenBefore(event, i)) {
				boolean all = hasTerm(this.names, name);
				event.addRow((all ? UNTAG_ALL : TAG_ALL) + " @yel@" + name, new Runnable() {

					public void run() {
						NpcIndicatorsPlugin.this.toggleTag(name);
					}
				});
			}
			// -1 is a target the client could not tie to one npc: it gets Tag-All and no Tag.
			final int index = target.npcIndex;
			if (index >= 0 && !this.seenNpcBefore(event, i)) {
				boolean one = this.isTagged(index);
				event.addRow((one ? UNTAG : TAG) + " @yel@" + name, new Runnable() {

					public void run() {
						NpcIndicatorsPlugin.this.toggleOne(index, name);
					}
				});
			}
		}
	}

	/** Whether an earlier target in the list is this same npc - its index - so it has its Tag row. */
	private boolean seenNpcBefore(SettingsMenuOpening event, int index) {
		SettingsMenuOpening.Target target = event.getTargets().get(index);
		for (int j = 0; j < index; j++) {
			SettingsMenuOpening.Target other = event.getTargets().get(j);
			if ("yel".equals(other.kind) && other.npcIndex == target.npcIndex) {
				return true;
			}
		}
		return false;
	}

	/** Whether an earlier target in the list has the same name, so it already has its Tag-All row. */
	private boolean seenBefore(SettingsMenuOpening event, int index) {
		SettingsMenuOpening.Target target = event.getTargets().get(index);
		for (int j = 0; j < index; j++) {
			SettingsMenuOpening.Target other = event.getTargets().get(j);
			if ("yel".equals(other.kind) && other.name.equalsIgnoreCase(target.name)) {
				return true;
			}
		}
		return false;
	}

	/** Adds the name, or takes it out if it is already an exact term. Package-visible for the test. */
	void toggleTag(String name) {
		String before = this.names;
		String after = hasTerm(before, name) ? removeTerm(before, name) : addTerm(before, name);
		this.saveNames(after);
		this.ctx.addChatMessage(hasTerm(after, name)
			? "Now marking " + name + "."
			: "No longer marking " + name + ".");
	}

	/**
	 * Writes the names setting and persists it, so a tag survives a restart.
	 *
	 * Through the plugin's own PluginConfig rather than a file of its own: the setting IS the
	 * store, and a second one would be two things to keep in step. The loop is because config is
	 * addressed by Item rather than by key - which is all a plugin needs, and not worth new API.
	 */
	private void saveNames(String value) {
		this.names = value;
		if (this.config == null) {
			return;
		}
		List<PluginConfig.Item> items = this.config.getItems();
		for (int i = 0; i < items.size(); i++) {
			if ("names".equals(items.get(i).key)) {
				this.config.set(items.get(i), value);
				return;
			}
		}
	}

	// ------------------------------------------------------------------ single tags

	/**
	 * The npcs tagged one at a time: index -> the npc id it had when tagged.
	 *
	 * BY INDEX, which is the only thing that tells one goblin from another: Actor's npc id is the
	 * config every goblin shares. The index is the npc's FACE_ENTITY number (getActor takes it).
	 *
	 * IN MEMORY, NOT SAVED. An index means nothing after a logout or on another world - the
	 * server hands them out afresh - so these go on any change of game state, and when the plugin
	 * stops. RuneLite keeps its npcTags the same way.
	 *
	 * AND NEVER STALE. An index is reused: when the npc leaves the client's list, the next npc to
	 * arrive may be given it. So a tag goes the moment its npc leaves (onNpcDespawned, which the
	 * client posts as it empties the slot) and is checked once a tick and on every use - the slot
	 * empty, or holding a different npc id, and it is gone. A stale tag would mark a stranger.
	 * RuneLite deliberately keeps a tag across a respawn; here the owner asked for one npc, so the
	 * npc that comes back is a new one and is not marked.
	 *
	 * THE ID, NOT THE NAME, is what is compared: a multinpc's shown name can change with a varbit
	 * while it stays the same npc, and the name follows from the id anyway.
	 */
	private final Map<Integer, Integer> tagged = new HashMap<Integer, Integer>();

	/** Whether this index is tagged on its own. Package-visible for the test. */
	boolean isTagged(int index) {
		return index >= 0 && this.tagged.containsKey(Integer.valueOf(index));
	}

	/** How many npcs are tagged on their own. Package-visible for the test. */
	int taggedCount() {
		return this.tagged.size();
	}

	/**
	 * Tags the npc at this index, or untags it if it already is. Package-visible for the test.
	 *
	 * THE MENU CAN STAY OPEN FOR TICKS, and the npc it was opened over may have left and its
	 * index been given away by the time the row is chosen - so the npc there now must still carry
	 * the name the row was showing, or nothing is tagged. Untagging needs no such check: it can
	 * only ever take a mark away.
	 */
	void toggleOne(int index, String name) {
		if (this.tagged.remove(Integer.valueOf(index)) != null) {
			return;
		}
		Actor npc = this.ctx.getActor(index);
		if (npc == null || !npc.isNpc() || !npc.name.equalsIgnoreCase(name)) {
			return;
		}
		this.tagged.put(Integer.valueOf(index), Integer.valueOf(npc.npcId));
	}

	/** The npc a tag names, or null when its slot is empty or now holds a different npc. */
	private Actor taggedActor(int index, int npcId) {
		Actor npc = this.ctx.getActor(index);
		return npc == null || npc.npcId != npcId ? null : npc;
	}

	/** Drops every tag whose npc has gone or been replaced. Package-visible for the test. */
	void pruneTags() {
		if (this.tagged.isEmpty()) {
			return;
		}
		// A logout is onGameStateChanged's: it clears the lot, so nothing here asks.
		Iterator<Map.Entry<Integer, Integer>> it = this.tagged.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Integer, Integer> tag = it.next();
			if (this.taggedActor(tag.getKey().intValue(), tag.getValue().intValue()) == null) {
				it.remove();
			}
		}
	}

	/**
	 * Once a tick, the check that catches what no despawn says: an npc whose id changed in
	 * place. A handler of its own, like onRespawnTick, because onGameTick returns early whenever
	 * "notify when a marked npc appears" is off.
	 */
	@Subscribe
	public void onTagTick(GameTick event) {
		this.pruneTags();
	}

	/** A logout, a login, a world change: every index is the old world's, so none is kept. */
	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		this.tagged.clear();
	}

	// ------------------------------------------------------------------ appearing

	/** The marked names in the scene at the last tick, for "one you named has appeared". */
	private String seen = "";

	/**
	 * Whether there has been a tick to compare against.
	 *
	 * A FLAG, NOT AN EMPTY `seen`. "Nothing was here last tick" and "there was no last tick" are
	 * different answers and the empty string was being used for both - so the first arrival after
	 * a scene emptied of marked npcs was read as a first scan and said nothing, which is exactly
	 * the case the feature exists for: the boss has gone and come back.
	 */
	private boolean scanned;

	/**
	 * Notifies when a marked npc is in the scene that was not a moment ago.
	 *
	 * BY NAME, NOT BY NPC. Actor carries the config id, which every Goblin shares, so there is
	 * nothing here that could tell one Goblin from another - and "a Goblin appeared" fired every
	 * time one of six wandered in and out would be noise. A name going from absent to present is
	 * the question a player actually has: the boss has spawned, the slayer monster is here.
	 */
	@Subscribe
	public void onGameTick(GameTick event) {
		if (!this.notifyAppears || !this.ctx.isLoggedIn()) {
			// Forgotten while it is off, so turning it on does not announce the whole scene -
			// and a logout does not leave last session's crowd behind.
			this.seen = "";
			this.scanned = false;
			return;
		}
		List<Actor> npcs = this.ctx.getNpcs();
		StringBuilder now = new StringBuilder();
		for (int i = 0; i < npcs.size(); i++) {
			String name = npcs.get(i).name;
			if (!matches(name, this.names)) {
				continue;
			}
			String key = "," + name.toLowerCase() + ",";
			if (now.indexOf(key) < 0) {
				now.append(key);
				if (this.scanned && this.seen.indexOf(key) < 0) {
					this.ctx.notify("Npc indicators", name + " has appeared.");
				}
			}
		}
		// THE FIRST TICK AFTER TURNING IT ON REPORTS NOTHING: everything is new on a first scan,
		// and a player who just enabled this does not want the crowd they are standing in read
		// out to them. Every tick after it has something to compare against, including one where
		// the scene held no marked npc at all.
		this.seen = now.toString();
		this.scanned = true;
	}

	/**
	 * How far above the ground the tag goes. Pure, so the rule is tested as one.
	 *
	 * Anything that is not "At feet" reads as above, including an empty string or a value left
	 * behind by a release that offered a third choice: an unknown setting must fall back to the
	 * default rather than put the tag somewhere nobody asked for.
	 */
	static int tagHeight(String position, int size) {
		if (AT_FEET.equals(position)) {
			return 0;
		}
		return TAG_HEIGHT + (size - 1) * TAG_HEIGHT_PER_SIZE;
	}

	/**
	 * What the tag says. Pure, so the combat-level rule can be checked without a scene.
	 *
	 * A level only when there is one to show: a banker and a shopkeeper have no combat level, and
	 * "Banker (level-0)" is worse than "Banker". This is the same rule the client's own menu rows
	 * follow - see the addNpcOptions comment about a fishing spot reading "(level-2)".
	 */
	static String label(Actor npc, boolean withLevel) {
		if (!withLevel || npc.combatLevel <= 0) {
			return npc.name;
		}
		return npc.name + " (level-" + npc.combatLevel + ")";
	}

	/**
	 * Whether this npc's name matches the player's list.
	 *
	 * Pure and static so the whole rule is testable: comma separated, case-insensitive, each term
	 * trimmed, blank terms ignored, and a term matches when the name contains it. An empty or
	 * blank list matches nothing at all - the plugin ships enabled with no names, and a list that
	 * meant "everything" when empty would outline the entire scene on first run.
	 */
	static boolean matches(String name, String terms) {
		return termColour(name, terms, 1) != 0;
	}

	/**
	 * The colour this npc should be marked in, or 0 for a name no term matches.
	 *
	 * ONE WALK, TWO ANSWERS. "Does it match" and "in what colour" are the same search, and two
	 * methods walking the list separately could disagree about which term won - so matches() is
	 * this with a non-zero fallback, and 0 means no match. The fallback is what a term with no
	 * colour of its own gets.
	 *
	 * THE FIRST MATCHING TERM WINS, which is the order they are written in. A later term cannot
	 * override an earlier one, so a player who wants "Goblin Guard" a different colour from
	 * "Goblin" writes the longer one first - and the chat line the Tag row prints is the thing
	 * that tells them the tag landed, whichever colour it ends up in.
	 */
	static int termColour(String name, String terms, int fallback) {
		if (name == null || terms == null || name.length() == 0) {
			return 0;
		}
		String lower = name.toLowerCase();
		int from = 0;
		while (from <= terms.length()) {
			int comma = terms.indexOf(',', from);
			String term = (comma < 0 ? terms.substring(from) : terms.substring(from, comma)).trim();
			String want = termName(term);
			if (want.length() > 0 && lower.indexOf(want.toLowerCase()) >= 0) {
				int own = termOwnColour(term);
				return own == 0 ? fallback : own;
			}
			if (comma < 0) {
				return 0;
			}
			from = comma + 1;
		}
		return 0;
	}

	/** "Goblin=FF0000" -> "Goblin". A term with no colour is its own name. */
	static String termName(String term) {
		if (term == null) {
			return "";
		}
		int equals = term.indexOf('=');
		return (equals < 0 ? term : term.substring(0, equals)).trim();
	}

	/**
	 * A term's own colour, or 0 for one that has none.
	 *
	 * 0 rather than -1 because 0 is already what termColour answers for "no match", so a rule
	 * written "Goblin=000000" is read as having no colour of its own - the same decision Ground
	 * items makes about a hand-edited black, and for the same reason: a marker drawn in the
	 * colour that means "not drawn" is an npc that silently stops being marked.
	 */
	static int termOwnColour(String term) {
		if (term == null) {
			return 0;
		}
		int equals = term.indexOf('=');
		if (equals < 0) {
			return 0;
		}
		String hex = term.substring(equals + 1).trim();
		if (hex.length() != 6) {
			return 0;
		}
		for (int i = 0; i < 6; i++) {
			if (Character.digit(hex.charAt(i), 16) < 0) {
				return 0;
			}
		}
		return Integer.parseInt(hex, 16);
	}

	/**
	 * Whether the list holds this name as a term of its own, matched whole.
	 *
	 * EXACT, unlike matches(). Tagging and untagging are about the term a player added, so
	 * "Untag Goblin" must not take "Goblin Guard" with it - and "is Goblin Guard already tagged"
	 * must answer no just because "Goblin" is, or the Tag row would offer to untag something it
	 * never added.
	 */
	static boolean hasTerm(String terms, String name) {
		return indexOfTerm(terms, name) >= 0;
	}

	/** Where this exact term starts in the list, or -1. */
	private static int indexOfTerm(String terms, String name) {
		if (terms == null || name == null || name.length() == 0) {
			return -1;
		}
		int from = 0;
		while (from <= terms.length()) {
			int comma = terms.indexOf(',', from);
			String term = (comma < 0 ? terms.substring(from) : terms.substring(from, comma)).trim();
			if (termName(term).equalsIgnoreCase(name.trim())) {
				return from;
			}
			if (comma < 0) {
				return -1;
			}
			from = comma + 1;
		}
		return -1;
	}

	/** The list with this name added, or unchanged if it is already an exact term. */
	static String addTerm(String terms, String name) {
		String add = name == null ? "" : name.trim();
		if (add.length() == 0 || add.indexOf(',') >= 0 || add.indexOf('=') >= 0) {
			// A name with a comma or an equals in it would be read back as two terms, or as a
			// colour. No npc in the cache has either, and silently mangling the list is worse
			// than declining a name that cannot be stored.
			return terms == null ? "" : terms;
		}
		if (hasTerm(terms, add)) {
			return terms;
		}
		String list = terms == null ? "" : terms.trim();
		return list.length() == 0 ? add : list + ", " + add;
	}

	/**
	 * The list with this exact term taken out, keeping the rest and its colours.
	 *
	 * Rebuilt term by term rather than cut out by index, because a term carries its colour with
	 * it and a substring splice would have to get the commas right on both sides of whichever
	 * position it landed in - including first and last, which is where that kind of code breaks.
	 */
	static String removeTerm(String terms, String name) {
		if (terms == null || name == null) {
			return terms == null ? "" : terms;
		}
		String want = name.trim();
		StringBuilder out = new StringBuilder();
		int from = 0;
		while (from <= terms.length()) {
			int comma = terms.indexOf(',', from);
			String term = (comma < 0 ? terms.substring(from) : terms.substring(from, comma)).trim();
			if (term.length() > 0 && !termName(term).equalsIgnoreCase(want)) {
				if (out.length() > 0) {
					out.append(", ");
				}
				out.append(term);
			}
			if (comma < 0) {
				break;
			}
			from = comma + 1;
		}
		return out.toString();
	}

	/** Whether every tile a big npc stands on is outlined, or only the one it is anchored to. */
	static boolean everyTile(String style) {
		return !ANCHOR_TILE.equals(style);
	}

	/** The outline thickness a player asked for, within what a tile can carry. */
	static int borderFor(int width) {
		if (width < MIN_BORDER) {
			return MIN_BORDER;
		}
		return width > MAX_BORDER ? MAX_BORDER : width;
	}

	/** How many npcs may be marked in one frame. */
	static int maxDrawnFor(int most) {
		if (most < MIN_MAX_DRAWN) {
			return MIN_MAX_DRAWN;
		}
		return most > MAX_MAX_DRAWN ? MAX_MAX_DRAWN : most;
	}

	// ------------------------------------------------------------------ respawn timers

	/** Whether a dead npc of this name gets a timer under the current settings. */
	static boolean timesRespawn(String name, String terms, boolean on, String which) {
		if (!on) {
			return false;
		}
		return RESPAWN_EVERY.equals(which) || matches(name, terms);
	}

	/** The timers, made the first time anything asks. Package-visible for the test. */
	NpcRespawnTimers respawns() {
		if (this.respawns == null) {
			this.respawns = new NpcRespawnTimers();
		}
		return this.respawns;
	}

	/**
	 * An npc left the scene. If it died and is one the settings time, a timer starts on the spawn
	 * it will come back to.
	 *
	 * THE PLANE IS THE PLAYER'S: the client is only sent the npcs on the floor it is standing on,
	 * so anything that left its list left from there.
	 */
	@Subscribe
	public void onNpcDespawned(NpcDespawned event) {
		// A SINGLE TAG GOES WITH ITS NPC: the index is free from this moment and the next npc to
		// arrive may be given it.
		if (event.npcIndex >= 0) {
			this.tagged.remove(Integer.valueOf(event.npcIndex));
		}
		if (!timesRespawn(event.name, this.names, this.respawnTimer, this.respawnFor)) {
			return;
		}
		this.respawns().onDespawn(event.npcId, event.name, event.dead,
			this.ctx.sceneToWorldX(event.sceneTileX), this.ctx.sceneToWorldZ(event.sceneTileZ),
			this.ctx.getPlane(), this.respawnClock.now());
	}

	/**
	 * Every npc in view, checked against the timers once a tick: one back on its own tile a little
	 * early - the engine's busy-world scaling - ends its timer rather than leaving it to run out
	 * over the npc's head. A second handler rather than a line in onGameTick, which returns early
	 * whenever "notify when a marked npc appears" is off.
	 */
	@Subscribe
	public void onRespawnTick(GameTick event) {
		if (this.respawns == null) {
			return;
		}
		if (!this.respawnTimer) {
			// Turned off: nothing is kept, so turning it back on does not show stale timers.
			this.respawns.clear();
			return;
		}
		if (!this.ctx.isLoggedIn()) {
			return;
		}
		long now = this.respawnClock.now();
		if (this.respawns.waiting(now).isEmpty()) {
			return;
		}
		List<Actor> npcs = this.ctx.getNpcs();
		int level = this.ctx.getPlane();
		for (int i = 0; i < npcs.size(); i++) {
			Actor npc = npcs.get(i);
			this.respawns.onSeen(npc.npcId, this.ctx.sceneToWorldX(npc.sceneTileX),
				this.ctx.sceneToWorldZ(npc.sceneTileZ), level, now);
		}
	}

	/**
	 * Each waiting spawn's tiles outlined, with how long is left written on them.
	 *
	 * IN THE NPC'S OWN MARKER COLOUR when it is a marked one, so a goblin marked red counts down
	 * in red; in the plugin's colour otherwise. Only on the floor the player is on, and only
	 * where the scene reaches - a timer for somewhere you have walked away from keeps counting
	 * and is drawn again when you are back.
	 */
	void drawRespawns(OverlayGraphics g) {
		if (this.respawns == null || !this.respawnTimer || !this.ctx.isLoggedIn()) {
			return;
		}
		long now = this.respawnClock.now();
		List<NpcRespawnTimers.Respawn> waiting = this.respawns.waiting(now);
		int plane = this.ctx.getPlane();
		int fallback = PluginConfig.parseColour(this.colour);
		int thickness = borderFor(this.borderWidth);
		for (int i = 0; i < waiting.size(); i++) {
			NpcRespawnTimers.Respawn r = waiting.get(i);
			if (r.level != plane) {
				continue;
			}
			int sx = this.ctx.worldToSceneX(r.x);
			int sz = this.ctx.worldToSceneZ(r.z);
			if (!this.ctx.isInScene(sx, sz)) {
				continue;
			}
			int colour = respawnColour(r.name, this.names, fallback);
			for (int dx = 0; dx < r.size; dx++) {
				for (int dz = 0; dz < r.size; dz++) {
					TileIndicatorsPlugin.outlineTile(this.ctx, g, sx + dx, sz + dz, colour, thickness);
				}
			}
			// The middle of what it will stand on, on the ground, as RuneLite writes it.
			if (this.ctx.project(sx * 128 + r.size * 64, sz * 128 + r.size * 64, 0)) {
				g.textCentredOutlined(this.ctx.getProjectedX(), this.ctx.getProjectedY(),
					respawnText(r.remaining(now)), colour);
			}
		}
	}

	/** A marked npc's own colour, or the plugin's for one that is not on the list. */
	static int respawnColour(String name, String terms, int fallback) {
		int own = termColour(name, terms, fallback);
		return own == 0 ? fallback : own;
	}

	/** "0:42", rounded up, so the last second reads 0:01 and not 0:00. */
	static String respawnText(long remaining) {
		return EffectTimers.text(remaining);
	}
}
