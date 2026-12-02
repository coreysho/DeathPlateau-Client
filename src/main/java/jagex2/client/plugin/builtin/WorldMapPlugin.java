package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.WorldMapPoint;
import jagex2.client.plugin.event.ClientTick;

/**
 * RuneLite's World Map plugin: extra layers on the world map, each switched on and off on its own.
 *
 * WHAT IT ADDS TO A MAP THAT ALREADY HAS ICONS. The map window draws the cache's own icons - a
 * loc with a mapfunction, a bank or a quest start or a pick - and nothing else, because a loc
 * says nothing more. What a player opens a map to ask is often the more: which quest starts here,
 * what Agility that wall needs, where a teleport lands, which code dials this ring. Every answer
 * is a point with a tooltip, from {@link WorldMapPoints}, which tools/worldmap/make_layers.py
 * reads out of the content - so these are this server's shortcuts and teleports, not Old
 * School's, and one the content adds is on the map when the table is next generated.
 *
 * SHORTCUTS SAY WHETHER YOU CAN, as RuneLite's do: green for one your Agility level is high
 * enough for, red for one it is not. Logged out there is no level to judge by, and they are all
 * the layer's own green rather than all red.
 *
 * LEFT OUT: minigames and dungeon entrances. The map already draws both, and the content has
 * nothing more to say about either than the icon does - see make_layers.py.
 *
 * NOTHING HERE CAN ACT. A layer is points to look at, the same line every plugin is drawn on.
 */
@PluginDescriptor(
	name = "World map",
	description = "Quest starts, shortcuts, teleports, fairy rings and more on the world map",
	key = "world-map",
	apiLevel = 19
)
public final class WorldMapPlugin extends Plugin {

	/** Every layer this plugin puts on the map is called this and then its own name. */
	static final String PREFIX = "world-map:";

	static final int QUEST_BLUE = 0x4FA3FF;
	static final int CAN_GREEN = 0x40E040;
	static final int CANNOT_RED = 0xE04040;
	static final int TELEPORT_PURPLE = 0xC070FF;
	static final int FAIRY_PINK = 0xFF80D0;
	static final int FARMING_TAN = 0xD8B060;
	static final int TREE_AQUA = 0x7FFFD4;
	static final int MINING_ORANGE = 0xFF9A30;

	@ConfigItem(keyName = "quests", name = "Quest start locations",
		description = "Who to talk to, or what to look at, to begin each quest")
	public boolean quests = true;

	@ConfigItem(keyName = "shortcuts", name = "Agility shortcuts",
		description = "With the Agility level each needs")
	public boolean shortcuts = true;

	@ConfigItem(keyName = "shortcutLevels", name = "Colour shortcuts by your Agility level",
		description = "Green for ones you can use, red for ones you cannot yet")
	public boolean shortcutLevels = true;

	@ConfigItem(keyName = "teleports", name = "Teleport destinations",
		description = "Where each spell and piece of jewellery takes you")
	public boolean teleports = true;

	@ConfigItem(keyName = "fairyRings", name = "Fairy rings",
		description = "Each ring, and the code that dials it")
	public boolean fairyRings = true;

	@ConfigItem(keyName = "farming", name = "Farming patches",
		description = "Each patch site, and the patches in it")
	public boolean farming = true;

	@ConfigItem(keyName = "rareTrees", name = "Rare trees",
		description = "Teak and up, with the Woodcutting level each needs")
	public boolean rareTrees = true;

	@ConfigItem(keyName = "mining", name = "Mining sites",
		description = "Each site's rocks, with the Mining level each needs")
	public boolean mining = true;

	/** What the map was last given, so a tick that changes nothing sends nothing. */
	private String shown = "";

	/** Where Agility is in the skill list, found by name once; see agilityLevel(). */
	private int agilitySkill = UNRESOLVED;

	private static final int UNRESOLVED = -2;
	private static final int NO_SUCH_SKILL = -1;

	/** One layer: its name, the key's word for it, its colour, its table and whether it is on. */
	static final class Layer {

		final String name;
		final String title;
		final int colour;
		final String[] rows;

		Layer(String name, String title, int colour, String[] rows) {
			this.name = name;
			this.title = title;
			this.colour = colour;
			this.rows = rows;
		}
	}

	static final Layer QUESTS = new Layer("quests", "Quest starts", QUEST_BLUE, WorldMapPoints.QUESTS);
	static final Layer SHORTCUTS = new Layer("shortcuts", "Agility shortcuts", CAN_GREEN, WorldMapPoints.SHORTCUTS);
	static final Layer TELEPORTS = new Layer("teleports", "Teleports", TELEPORT_PURPLE, WorldMapPoints.TELEPORTS);
	static final Layer FAIRY_RINGS = new Layer("fairy-rings", "Fairy rings", FAIRY_PINK, WorldMapPoints.FAIRY_RINGS);
	static final Layer FARMING = new Layer("farming", "Farming patches", FARMING_TAN, WorldMapPoints.FARMING);
	static final Layer RARE_TREES = new Layer("rare-trees", "Rare trees", TREE_AQUA, WorldMapPoints.RARE_TREES);
	static final Layer MINING = new Layer("mining", "Mining sites", MINING_ORANGE, WorldMapPoints.MINING);

	/** In the order the map's corner key lists them. */
	static final Layer[] LAYERS = { QUESTS, SHORTCUTS, TELEPORTS, FAIRY_RINGS, FARMING, RARE_TREES, MINING };

	protected void startUp() {
		this.shown = "";
		this.agilitySkill = UNRESOLVED;
		this.sync();
	}

	protected void shutDown() {
		for (int i = 0; i < LAYERS.length; i++) {
			this.ctx.clearWorldMapLayer(PREFIX + LAYERS[i].name);
		}
		this.shown = "";
	}

	/**
	 * Once a frame: if a switch or the Agility level has changed since the map was last given its
	 * layers, give it them again. The settings have no change event - the sidebar writes the
	 * fields - so it is asked, and the answer is a short string compared with the last one.
	 */
	@Subscribe
	public void onClientTick(ClientTick event) {
		this.sync();
	}

	boolean[] switches() {
		return new boolean[] { this.quests, this.shortcuts, this.teleports, this.fairyRings, this.farming,
			this.rareTrees, this.mining };
	}

	void sync() {
		boolean[] on = this.switches();
		int agility = this.shortcutLevels ? this.agilityLevel() : -1;
		StringBuilder now = new StringBuilder();
		for (int i = 0; i < on.length; i++) {
			now.append(on[i] ? '1' : '0');
		}
		now.append(':').append(agility);
		if (now.toString().equals(this.shown)) {
			return;
		}
		this.shown = now.toString();
		for (int i = 0; i < LAYERS.length; i++) {
			Layer layer = LAYERS[i];
			if (!on[i]) {
				this.ctx.clearWorldMapLayer(PREFIX + layer.name);
				continue;
			}
			this.ctx.setWorldMapLayer(PREFIX + layer.name, layer.title, layer.colour, points(layer, agility));
		}
	}

	/**
	 * A layer's table as map points. agility is the player's level, which colours the shortcuts
	 * and nothing else, or -1 to leave every point the layer's colour. Pure, so the rows can be
	 * checked without a map.
	 */
	static List<WorldMapPoint> points(Layer layer, int agility) {
		int judge = layer == SHORTCUTS ? agility : -1;
		List<WorldMapPoint> out = new ArrayList<WorldMapPoint>(layer.rows.length);
		for (int i = 0; i < layer.rows.length; i++) {
			WorldMapPoint p = parse(layer.rows[i], judge < 0 ? 0 : -1, judge);
			if (p != null) {
				out.add(p);
			}
		}
		return out;
	}

	/**
	 * "x,z,level|need|line|line..." as a point, or null for a row that does not read.
	 *
	 * colour 0 draws it in its layer's colour; -1 judges it by need against level: green if the
	 * level reaches it, red if not.
	 */
	static WorldMapPoint parse(String row, int colour, int level) {
		String[] parts = row.split("\\|");
		if (parts.length < 3) {
			return null;
		}
		String[] at = parts[0].split(",");
		try {
			int need = Integer.parseInt(parts[1]);
			int drawn = colour >= 0 ? colour : level >= need ? CAN_GREEN : CANNOT_RED;
			String[] lines = new String[parts.length - 2];
			System.arraycopy(parts, 2, lines, 0, lines.length);
			return new WorldMapPoint(Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2]),
				drawn, lines);
		} catch (RuntimeException unreadable) {
			return null;
		}
	}

	/**
	 * The player's Agility level, or -1 when there is nobody logged in to have one.
	 *
	 * Found by name, as AgilityPlugin finds it, rather than by the index a stock cache would put
	 * it at; a client with no such skill judges nothing and leaves every shortcut green.
	 */
	int agilityLevel() {
		if (!this.ctx.isLoggedIn()) {
			return -1;
		}
		if (this.agilitySkill == UNRESOLVED) {
			this.agilitySkill = NO_SUCH_SKILL;
			for (int skill = 0; skill < this.ctx.getSkillCount(); skill++) {
				if ("agility".equalsIgnoreCase(this.ctx.getSkillName(skill))) {
					this.agilitySkill = skill;
					break;
				}
			}
		}
		return this.agilitySkill == NO_SUCH_SKILL ? -1 : this.ctx.getBaseLevel(this.agilitySkill);
	}
}
