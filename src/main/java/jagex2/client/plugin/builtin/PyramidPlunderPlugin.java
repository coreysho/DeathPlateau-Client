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
 * RuneLite's Pyramid Plunder: a box on the info box row with the time left in the run, red when it
 * is low, its tooltip the room you are in and the Thieving level it needs; outlines on the urns, the
 * Grand Gold Chest and the sarcophagus still worth searching, from the room you choose on; the tomb
 * doors still locked; and the spear trap into the room you are up to.
 *
 * EVERYTHING IS THE SERVER'S OWN STATE. The whole run is two varps, plunder and plunder_urns
 * (minigames/game_plunder/configs/plunder.varp), both transmit=yes, with the room, the chest, the
 * sarcophagus, the doors, the wrong doors tried and the half-minutes left as varbits
 * (configs/plunder.varbit). The urns, chest, sarcophagus and doors are multilocs on those varbits
 * (configs/plunder_multi.loc), so what one shows - RuneLite's "impostor" - is ctx.resolveLoc.
 *
 * THE CLOCK. A run is ten half-minutes: plunder.rs2:87 sets %plunder_time_left to 10 and :90 starts a
 * fifty-tick timer that takes one off each time it fires (:102), ending the run at 0. So the moment
 * the client sees the count go down, there are exactly count x 50 ticks left, and the box counts down
 * from there tick by tick. Only a run already under way when the plugin started has no such moment;
 * it shows the count's upper bound until the next half-minute puts it right. RuneLite counts 501 ticks
 * from a varbit of ticks spent, which this game does not keep.
 *
 * WHAT IS DIFFERENT FROM RUNELITE, and why:
 * - No "Hide default timer": this game's run has no timer on screen to hide.
 * - Outlines on the tiles the thing stands on, not the model's own hull, which plugins here cannot get.
 * - A tomb door the game has already told you "leads nowhere" (%plunder_doors_tried) is not outlined,
 *   and no door is in the last room, where "there is nothing but rock beyond it" (plunder.rs2). The
 *   door that IS the way on is never shown, though the server sends it: that is the puzzle.
 * - The spear trap is outlined until you are through it ("...and get through unscratched.",
 *   plunder.rs2:180) - the game keeps no varbit for it, as Old School's trap-active one.
 * - A sarcophagus whose lid is off still needs searching here (state 1, "Search"), so it stays
 *   outlined until it is emptied; an urn checked and safe is still worth searching; an urn known to
 *   hold a snake is not.
 */
@PluginDescriptor(
	name = "Pyramid Plunder",
	description = "Time left in a Pyramid Plunder run, and what in the room is worth searching",
	key = "pyramidplunder",
	apiLevel = 17
)
public final class PyramidPlunderPlugin extends Plugin {

	/** pack/varp.pack: plunder, the varp every field below is part of. */
	static final int PLUNDER_VARP = 1954;

	/** pack/varbit.pack. */
	static final int ROOM_VARBIT = 3125;
	static final int DOORS_TRIED_VARBIT = 3132;
	static final int TIME_LEFT_VARBIT = 3134;

	/** plunder.rs2:90: a half-minute is fifty ticks. */
	static final int HALF_MINUTE_TICKS = 50;

	/** ^plunder_rooms (plunder.constant). */
	static final int ROOMS = 8;

	/** ^plunder_level_1 to _8 (plunder.constant): the Thieving each room wants. */
	static final int[] ROOM_LEVEL = { 21, 31, 41, 51, 61, 71, 81, 91 };

	/** The pyramid is map square 30_69 (every ^plunder_arrive / _inside / _trap coord is in it). */
	static final int SQUARE_X = 30;
	static final int SQUARE_Z = 69;

	/** pack/obj.pack: pharaohs_sceptre, RuneLite's picture for the box. */
	static final int SCEPTRE = 11398;

	// pack/loc.pack - the multiloc parents a room is built from, and the children worth a look.
	static final int URN_FIRST = 19171; // plunder_urn_1 .. plunder_urn_15 = 19185
	static final int URNS = 15;
	static final int CHEST = 19186; // plunder_chest
	static final int SARCOPHAGUS = 19187; // plunder_sarcophagus
	static final int DOOR_FIRST = 19188; // plunder_door_1 .. plunder_door_4 = 19191
	static final int SPEARTRAP = 19169; // plunder_speartrap

	/** plunder_urn_[a-d]_fresh 19153-19156 and _checked 19157-19160: not yet emptied, no snake known. */
	static final int URN_SEARCHABLE_FIRST = 19153;
	static final int URN_SEARCHABLE_LAST = 19160;
	static final int CHEST_CLOSED = 19138; // plunder_chest_closed
	static final int SARCOPHAGUS_CLOSED = 19147; // plunder_sarcophagus_closed
	static final int SARCOPHAGUS_OPENED = 19148; // plunder_sarcophagus_opened
	static final int DOOR_LOCKED = 19140; // plunder_door_locked

	/** ^plunder_trap_<room><a-d> (plunder.constant), as world x,z: each room's four spear trap locs. */
	static final int[][] TRAPS = {
		{ 1925, 4427, 1925, 4428, 1927, 4427, 1927, 4428 },
		{ 1943, 4424, 1943, 4425, 1945, 4424, 1945, 4425 },
		{ 1975, 4465, 1975, 4466, 1977, 4465, 1977, 4466 },
		{ 1973, 4423, 1973, 4424, 1975, 4423, 1975, 4424 },
		{ 1961, 4443, 1961, 4445, 1962, 4443, 1962, 4445 },
		{ 1930, 4451, 1930, 4453, 1931, 4451, 1931, 4453 },
		{ 1926, 4472, 1926, 4473, 1928, 4472, 1928, 4473 },
		{ 1953, 4473, 1953, 4474, 1955, 4473, 1955, 4474 },
	};

	/** plunder.rs2:180, the line for getting past a room's spear trap. */
	static final String PASSED = "...and get through unscratched.";

	/** RuneLite's MAX_DISTANCE, 2350 scene units: a little over eighteen tiles. */
	static final int MAX_TILES = 18;

	@ConfigItem(keyName = "showExactTimer", name = "Show exact timer",
		description = "Displays the amount of time remaining as an infobox.")
	public boolean showExactTimer = true;

	@ConfigItem(keyName = "timerLowWarning", name = "Timer low warning",
		description = "Determines the time when the timers colour will change.")
	public int timerLowWarning = 30;

	@ConfigItem(keyName = "highlightDoorsColor", name = "Highlight doors colour",
		description = "Selects the colour for highlighting tomb doors.", colour = true)
	public String doorsColour = "00FF00";

	@ConfigItem(keyName = "highlightDoors", name = "Highlight doors",
		description = "Highlights the four tomb doors in each room.")
	public boolean highlightDoors = true;

	@ConfigItem(keyName = "highlightSpeartrapColor", name = "Highlight speartrap colour",
		description = "Selects the colour for highlighting speartraps.", colour = true)
	public String speartrapColour = "FFC800";

	@ConfigItem(keyName = "highlightSpeartraps", name = "Highlight speartraps",
		description = "Highlight the spear traps at the entrance of each room.")
	public boolean highlightSpeartraps = true;

	@ConfigItem(keyName = "highlightContainersColor", name = "Highlight containers colour",
		description = "Selects the colour for highlighting urns, chests and sarcophagus.", colour = true)
	public String containersColour = "FFFF00";

	@ConfigItem(keyName = "highlightUrnsFloor", name = "Highlight urns room",
		description = "Highlight the urns starting at selected room and up.")
	public int highlightUrnsFloor = 9;

	@ConfigItem(keyName = "highlightedChestFloor", name = "Highlight chest room",
		description = "Highlight the grand gold chest starting at selected room and up.")
	public int highlightChestFloor = 9;

	@ConfigItem(keyName = "highlightedSarcophagusFloor", name = "Highlight sarcophagus room",
		description = "Highlight the sarcophagus starting at selected room and up.")
	public int highlightSarcophagusFloor = 9;

	/** The run's clock. */
	final Clock clock = new Clock();

	/** Which room's spear trap you have been through, 0 for none yet. */
	int passedRoom;

	int tick;

	private InfoBox box;

	/** What the last scan found to outline: { world x, z, width, length, kind }. */
	private List<int[]> marks = new ArrayList<int[]>();

	static final int MARK_CONTAINER = 0;
	static final int MARK_DOOR = 1;
	static final int MARK_TRAP = 2;

	/** The half-minute count, made into ticks. */
	static final class Clock {

		/** The tick the run ends on, or -1 for no run. */
		int end = -1;

		/** Whether end was fixed by seeing the count go down, rather than guessed from it. */
		boolean exact;

		/** The count at the last update, -1 before the first. */
		int last = -1;

		void update(int now, int room, int left) {
			if (room <= 0 || left <= 0) {
				this.end = -1;
				this.exact = false;
				this.last = 0;
				return;
			}
			if (this.last == -1) {
				// Already running when we first looked: at most this much is left.
				this.end = now + left * HALF_MINUTE_TICKS;
				this.exact = false;
			} else if (left != this.last) {
				// It just went down, or the run just started (0 to 10): the timer fired this tick.
				this.end = now + left * HALF_MINUTE_TICKS;
				this.exact = true;
			}
			this.last = left;
		}

		int ticksLeft(int now) {
			return this.end < 0 ? 0 : Math.max(0, this.end - now);
		}

		void reset() {
			this.end = -1;
			this.exact = false;
			this.last = -1;
		}
	}

	protected void startUp() {
		this.clock.reset();
		this.passedRoom = 0;
		this.marks = new ArrayList<int[]>();
		this.box = null;
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public boolean movable() {
				return false;
			}

			public void render(OverlayGraphics g) {
				if (PyramidPlunderPlugin.this.ctx.isLoggedIn()) {
					PyramidPlunderPlugin.this.draw(g);
				}
			}
		});
	}

	protected void shutDown() {
		this.hideBox();
		this.clock.reset();
		this.marks = new ArrayList<int[]>();
	}

	static boolean inPyramid(int x, int z) {
		return x >> 6 == SQUARE_X && z >> 6 == SQUARE_Z;
	}

	/** RuneLite's isInPyramidPlunder: in the pyramid, with a run going. */
	boolean inRun() {
		return this.ctx.isLoggedIn() && this.ctx.isVarpSent(PLUNDER_VARP)
			&& inPyramid(this.ctx.getWorldX(), this.ctx.getWorldZ())
			&& this.ctx.getVarbit(ROOM_VARBIT) > 0 && this.ctx.getVarbit(TIME_LEFT_VARBIT) > 0;
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (event.type == 0 && SkillingSession.plain(event.message).equals(PASSED) && this.ctx.isLoggedIn()) {
			this.passedRoom = this.ctx.getVarbit(ROOM_VARBIT);
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		this.tick = event.count;
		if (!this.ctx.isLoggedIn() || !this.ctx.isVarpSent(PLUNDER_VARP)) {
			this.clock.reset();
			this.hideBox();
			this.marks = new ArrayList<int[]>();
			return;
		}
		int room = this.ctx.getVarbit(ROOM_VARBIT);
		this.clock.update(this.tick, room, this.ctx.getVarbit(TIME_LEFT_VARBIT));
		if (room == 0) {
			this.passedRoom = 0;
		}
		if (!this.inRun()) {
			this.hideBox();
			this.marks = new ArrayList<int[]>();
			return;
		}
		this.showBox(room);
		this.marks = this.scan(room);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (!event.isLoggedIn()) {
			this.clock.reset();
			this.passedRoom = 0;
			this.hideBox();
			this.marks = new ArrayList<int[]>();
		}
	}

	private void showBox(int room) {
		if (!this.showExactTimer) {
			this.hideBox();
			return;
		}
		if (this.box == null) {
			this.box = new InfoBox("Pyramid Plunder").setObjIcon(SCEPTRE);
			this.addInfoBox(this.box);
		}
		int ticks = this.clock.ticksLeft(this.tick);
		this.box.setText(SkillingBox.clock(ticks * 600L));
		this.box.setTextColour(textColour(ticks, this.timerLowWarning));
		this.box.setTooltip(tooltip(room));
	}

	private void hideBox() {
		if (this.box != null) {
			this.removeInfoBox(this.box);
			this.box = null;
		}
	}

	/** RuneLite's getTextColor: red under the warning, in seconds; white otherwise. */
	static int textColour(int ticksLeft, int warningSeconds) {
		return ticksLeft * 600L < warningSeconds * 1000L ? 0xFF0000 : 0xFFFFFF;
	}

	/** RuneLite's getTooltip, in this game's word for a floor. */
	static String tooltip(int room) {
		int level = room >= 1 && room <= ROOMS ? ROOM_LEVEL[room - 1] : 0;
		return "Time remaining. Room: " + room + ". Thieving level: " + level;
	}

	/** Whether a container is worth searching: its parent, what it shows now, and the room. */
	static boolean worthSearching(int parent, int child, int room, int urnsFrom, int chestFrom, int sarcophagusFrom) {
		if (parent >= URN_FIRST && parent < URN_FIRST + URNS) {
			return room >= urnsFrom && child >= URN_SEARCHABLE_FIRST && child <= URN_SEARCHABLE_LAST;
		}
		if (parent == CHEST) {
			return room >= chestFrom && child == CHEST_CLOSED;
		}
		if (parent == SARCOPHAGUS) {
			return room >= sarcophagusFrom && (child == SARCOPHAGUS_CLOSED || child == SARCOPHAGUS_OPENED);
		}
		return false;
	}

	/** Whether a tomb door is outlined: locked, not a wrong one already tried, and not the last room's. */
	static boolean doorShown(int parent, int child, int tried, int room) {
		int index = parent - DOOR_FIRST;
		if (index < 0 || index > 3 || room >= ROOMS) {
			return false;
		}
		return child == DOOR_LOCKED && (tried & 1 << index) == 0;
	}

	/** Whether a spear trap loc at x,z is one of this room's, and you are not through it yet. */
	static boolean trapShown(int x, int z, int room, int passedRoom) {
		if (room < 1 || room > ROOMS || passedRoom == room) {
			return false;
		}
		int[] at = TRAPS[room - 1];
		for (int i = 0; i < at.length; i += 2) {
			if (at[i] == x && at[i + 1] == z) {
				return true;
			}
		}
		return false;
	}

	/** Every id a scan looks for. */
	static int[] ids() {
		int[] ids = new int[URNS + 7];
		for (int i = 0; i < URNS; i++) {
			ids[i] = URN_FIRST + i;
		}
		ids[URNS] = CHEST;
		ids[URNS + 1] = SARCOPHAGUS;
		for (int i = 0; i < 4; i++) {
			ids[URNS + 2 + i] = DOOR_FIRST + i;
		}
		ids[URNS + 6] = SPEARTRAP;
		return ids;
	}

	private List<int[]> scan(int room) {
		List<int[]> marks = new ArrayList<int[]>();
		List<SceneLoc> found = this.ctx.findLocs(ids());
		int px = this.ctx.getWorldX();
		int pz = this.ctx.getWorldZ();
		int tried = this.ctx.getVarbit(DOORS_TRIED_VARBIT);
		for (int i = 0; i < found.size(); i++) {
			SceneLoc loc = found.get(i);
			int x = this.ctx.sceneToWorldX(loc.sceneTileX);
			int z = this.ctx.sceneToWorldZ(loc.sceneTileZ);
			if (Math.max(Math.abs(x - px), Math.abs(z - pz)) > MAX_TILES) {
				continue;
			}
			int kind = -1;
			if (loc.id == SPEARTRAP) {
				if (this.highlightSpeartraps && trapShown(x, z, room, this.passedRoom)) {
					kind = MARK_TRAP;
				}
			} else if (loc.id >= DOOR_FIRST && loc.id < DOOR_FIRST + 4) {
				if (this.highlightDoors && doorShown(loc.id, this.ctx.resolveLoc(loc.id), tried, room)) {
					kind = MARK_DOOR;
				}
			} else if (worthSearching(loc.id, this.ctx.resolveLoc(loc.id), room, this.highlightUrnsFloor,
					this.highlightChestFloor, this.highlightSarcophagusFloor)) {
				kind = MARK_CONTAINER;
			}
			if (kind >= 0) {
				marks.add(new int[] { x, z, loc.width, loc.length, kind });
			}
		}
		return marks;
	}

	private void draw(OverlayGraphics g) {
		int containers = PluginConfig.parseColour(this.containersColour);
		int doors = PluginConfig.parseColour(this.doorsColour);
		int traps = PluginConfig.parseColour(this.speartrapColour);
		for (int i = 0; i < this.marks.size(); i++) {
			int[] m = this.marks.get(i);
			int colour = m[4] == MARK_CONTAINER ? containers : m[4] == MARK_DOOR ? doors : traps;
			for (int dx = 0; dx < m[2]; dx++) {
				for (int dz = 0; dz < m[3]; dz++) {
					int sx = this.ctx.worldToSceneX(m[0] + dx);
					int sz = this.ctx.worldToSceneZ(m[1] + dz);
					// RuneLite fills a door's or a trap's clickbox at a fifth of its alpha, and
					// only outlines a container's hull.
					if (m[4] != MARK_CONTAINER) {
						TileIndicatorsPlugin.fillTile(this.ctx, g, sx, sz, colour, 51);
					}
					TileIndicatorsPlugin.outlineTile(this.ctx, g, sx, sz, colour);
				}
			}
		}
	}
}
