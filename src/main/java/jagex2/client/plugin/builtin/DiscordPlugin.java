package jagex2.client.plugin.builtin;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.StatChanged;
import jagex2.client.worldmap.MapLabels;

/**
 * Shows what you are doing in game on your Discord profile: "Playing Death Plateau", the skill
 * you are training, where you are and how long you have been on. After RuneLite's Discord plugin.
 *
 * WHICH DISCORD APPLICATION. The status names a Discord application, and it is the one the
 * launcher's and the website's "Sign in with Discord" already use, so a player sees one Death
 * Plateau on Discord, not two. Its id is public - it is in every sign-in link the site hands out -
 * and it is not a secret or a key: an application id lets a program say "I am this game" to the
 * Discord app on the same computer and nothing else.
 *
 * WHAT IT SAYS, each line switchable:
 * - Activity: "Training Woodcutting" for five minutes after the last experience in it, "In combat"
 *   for the six combat skills, and the combat and total levels when there is neither.
 * - Location: one of the places in {@link #AREAS}, or else the nearest landmark or town on the
 *   world map - the same place names the map draws, from the content's maps/labels.txt - or the
 *   kingdom or island when nothing closer has a name, or the dungeon when underground. In the Wilderness it says only that, never the level: a status is seen by
 *   everyone who shares a server with you, and the level is where to find you.
 * - Time: how long since you logged in.
 * - Your character's name: off unless you turn it on.
 *
 * Nothing here talks to the game server or the website. The plugin hands its lines to the Discord
 * app on this computer ({@link DiscordIpc}), and Discord's own "Display current activity" setting
 * still decides whether anyone sees them.
 *
 * On by default, as RuneLite's is: a player who does not have Discord running sees nothing happen.
 */
@PluginDescriptor(
	name = "Discord",
	description = "Shows what you are doing in game on your Discord profile",
	key = "discord",
	enabledByDefault = true,
	apiLevel = 30
)
public final class DiscordPlugin extends Plugin {

	/** The "Death Plateau" Discord application: its name is what profiles show after "Playing". Public, not a key. */
	static final String APPLICATION_ID = "1583998815768420354";

	/** The picture on the status card, on the website: the server's Discord avatar, 512 square. */
	static final String IMAGE_PATH = "/brand/discord-avatar.png";

	/** How long after the last experience the status still says you are training that skill. */
	static final long ACTIVE_MS = 5L * 60L * 1000L;

	/** How often the status is worked out again. The pipe thread only sends what changed. */
	static final long REFRESH_MS = 1000L;

	/** A landmark's name holds for this many tiles around its label: a guild, a camp, a village. */
	static final int PLACE_RANGE = 32;

	/** A town's, when no landmark is that close. Ardougne's market is 64 from its label. */
	static final int TOWN_RANGE = 64;

	/** A kingdom's or an island's, when no town is that close either. */
	static final int REGION_RANGE = 200;

	/** Where the overworld ends and the dungeons, 6400 tiles north on the map, begin. */
	static final int UNDERGROUND_Z = 6400;

	/** The six skills whose experience means a fight, not a skill being trained. */
	static final String[] COMBAT_SKILLS = { "attack", "defence", "strength", "hitpoints", "ranged", "magic" };

	/**
	 * Places the 2006 world map has no label for - the later lands, the minigames, the dungeons
	 * under them - as "x1,z1,x2,z2|what the status says", looked at before the labels, the first
	 * that holds a tile winning. Each was checked against the npcs the content spawns inside it
	 * (DiscordTest names one of them per box), so a box that drifted off its place fails a test.
	 */
	static final String[] AREAS = {
		"2365,3070,2480,3140|At Castle Wars",
		"2620,2560,2690,2690|At Pest Control",
		"3545,3265,3585,3310|At the Barrows",
		"3520,9670,3580,9725|In the Barrows crypts",
		"2368,5056,2431,5119|In the Fight Caves",
		"2430,5100,2500,5180|In TzHaar City",
		"2820,5250,2950,5380|In the God Wars Dungeon",
		"3350,3290,3375,3330|At the Mage Training Arena",
		"2830,3580,2880,3620|On Death Plateau",
		"2830,3620,2930,3720|On Trollheim",
		"3470,3460,3520,3515|In Canifis",
		"3650,3455,3705,3510|In Port Phasmatys",
		"3400,3150,3840,3600|In Morytania",
		"2615,3640,2700,3720|In Rellekka",
		"2810,10140,2940,10230|In Keldagrim",
		"3330,2940,3380,3005|In Pollnivneach",
		"3395,2880,3450,2935|In Nardah",
		"3270,2750,3325,2810|In Sophanem",
		"3150,2600,3520,3115|In the Kharidian Desert",
		"2690,2690,2815,2815|On Ape Atoll",
		"3640,2920,3860,3080|On Mos Le'Harmless",
		"2050,3840,2180,3960|On Lunar Isle",
		"2490,3830,2630,3900|In Miscellania",
		"2370,4350,2490,4480|In Zanaris",
	};

	/**
	 * The world map's landmarks the status may name, with how it names them. Most of the map's
	 * small labels are inside a town already ("Palace", "Market", "Jail") or are not a place to be
	 * ("Flax", "Beehives"), so this is a list of the ones that are, not a list of exceptions.
	 * DiscordTest checks every name here is still a label on the map.
	 */
	static final String[] PLACES = {
		"Catherby|In Catherby",
		"Taverley|In Taverley",
		"Rimmington|In Rimmington",
		"Hemenster|In Hemenster",
		"Tai Bwo Wannai|In Tai Bwo Wannai",
		"Gu'Tanoth|In Gu'Tanoth",
		"Tree Gnome/Village|In the Tree Gnome Village",
		"Barbarian Outpost|At the Barbarian Outpost",
		"Camelot/Castle|At Camelot Castle",
		"Monastery|At the Monastery",
		"Fishing/Guild|At the Fishing Guild",
		"Cooks/Guild|At the Cooks' Guild",
		"Warriors/Guild|At the Warriors' Guild",
		"Wizards/Guild|At the Wizards' Guild",
		"Legends/Guild|At the Legends' Guild",
		"Hero's/Guild|At the Heroes' Guild",
		"Wizards's Tower|At the Wizards' Tower",
		"Dig Site|At the Dig Site",
		"Exam Centre|At the Exam Centre",
		"Grand Tree|At the Grand Tree",
		"Fight/Arena|At the Fight Arena",
		"Observatory|At the Observatory",
		"Lumber Yard|At the Lumber Yard",
		"Shantay/Pass|At the Shantay Pass",
		"Druids/Circle|At the Druids' Circle",
		"Bedabin/Camp|At the Bedabin Camp",
		"Desert Mining/Camp|At the Desert Mining Camp",
		"Sinclair Mansion|At the Sinclair Mansion",
		"Combat/Training/Camp|At the Combat Training Camp",
		"Melzar's/Maze|At Melzar's Maze",
		"Keep/Le Faye|At Keep Le Faye",
		"Black Knights|At the Black Knights' Fortress",
		"Dark Wizards/Tower|At the Dark Wizards' Tower",
		"Ship Yard|At the Shipyard",
		"Cairn Isle|On Cairn Isle",
		"Kharazi Jungle|In the Kharazi Jungle",
		"Baxtorian/Falls|At Baxtorian Falls",
		"Underground/Pass|At the Underground Pass",
		"Fishing/Platform|At the Fishing Platform",
		"McGrubor's/Wood|In McGrubor's Wood",
	};

	@ConfigItem(keyName = "showActivity", name = "Show activity",
		description = "The skill you are training, or that you are in combat")
	public boolean showActivity = true;

	@ConfigItem(keyName = "showLocation", name = "Show location",
		description = "The town or area you are in. In the Wilderness it never says which level")
	public boolean showLocation = true;

	@ConfigItem(keyName = "showLevels", name = "Show levels",
		description = "Your combat and total levels")
	public boolean showLevels = true;

	@ConfigItem(keyName = "showElapsed", name = "Show time played",
		description = "How long since you logged in")
	public boolean showElapsed = true;

	@ConfigItem(keyName = "showName", name = "Show character name",
		description = "Your character's name, when someone points at the picture")
	public boolean showName = false;

	@ConfigItem(keyName = "showButton", name = "Show website button",
		description = "A button on your status that opens the Death Plateau website")
	public boolean showButton = true;

	DiscordIpc ipc;

	/** When this login began, for the time-played line; 0 on the login screen. */
	long loginAt;
	/** The skill experience last came in, or -1; and when. */
	int lastSkill = -1;
	long lastXpAt;
	private long nextRefreshAt;

	@Override
	protected void startUp() {
		this.loginAt = this.ctx.isLoggedIn() ? System.currentTimeMillis() : 0L;
		this.lastSkill = -1;
		this.nextRefreshAt = 0L;
		this.ipc = new DiscordIpc(APPLICATION_ID);
		this.ipc.start();
	}

	@Override
	protected void shutDown() {
		DiscordIpc i = this.ipc;
		this.ipc = null;
		if (i != null) {
			i.stop();
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		this.loginAt = event.isLoggedIn() ? System.currentTimeMillis() : 0L;
		this.lastSkill = -1;
		this.nextRefreshAt = 0L;
	}

	@Subscribe
	public void onStatChanged(StatChanged event) {
		// Gained is 0 for login's sync of every skill, so only real experience counts.
		if (event.gained > 0) {
			this.lastSkill = event.skill;
			this.lastXpAt = System.currentTimeMillis();
		}
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		DiscordIpc i = this.ipc;
		long now = System.currentTimeMillis();
		if (i == null || now < this.nextRefreshAt) {
			return;
		}
		this.nextRefreshAt = now + REFRESH_MS;
		i.show(this.activity(now));
	}

	/** The status as it stands, as the activity object's JSON. */
	String activity(long now) {
		String site = this.ctx.getSiteUrl();
		String image = site + IMAGE_PATH;
		String button = this.showButton ? site : null;
		if (!this.ctx.isLoggedIn()) {
			return json("On the login screen", null, 0L, image, "Death Plateau", button);
		}
		String levels = levels(this.ctx.getCombatLevel(), this.totalLevel());
		String doing = null;
		if (this.showActivity && this.lastSkill >= 0 && now - this.lastXpAt < ACTIVE_MS) {
			doing = doing(this.ctx.getSkillName(this.lastSkill));
		}
		String details = doing != null ? doing : this.showLevels ? levels : null;
		String state = this.showLocation ? place(this.ctx.getWorldX(), this.ctx.getWorldZ()) : null;
		String name = this.showName ? this.ctx.getPlayerName() : "";
		String hover = (name.length() > 0 ? name + " - " : "") + (this.showLevels ? levels : "Death Plateau");
		return json(details, state, this.showElapsed ? this.loginAt : 0L, image, hover, button);
	}

	/** The total level the stats tab shows: every real skill's base level, the unused slots left out. */
	int totalLevel() {
		int total = 0;
		for (int skill = 0; skill < this.ctx.getSkillCount(); skill++) {
			String name = this.ctx.getSkillName(skill);
			if (name.length() > 0 && !name.startsWith("-")) {
				total += this.ctx.getBaseLevel(skill);
			}
		}
		return total;
	}

	// ------------------------------------------------------------------ the words, with no client

	static String levels(int combat, int total) {
		return "Combat level " + combat + " - Total level " + total;
	}

	/** "Training Woodcutting", or "In combat" for a combat skill; null for no skill. */
	static String doing(String skill) {
		if (skill == null || skill.length() == 0 || skill.startsWith("-")) {
			return null;
		}
		for (String c : COMBAT_SKILLS) {
			if (c.equals(skill)) {
				return "In combat";
			}
		}
		return "Training " + Character.toUpperCase(skill.charAt(0)) + skill.substring(1);
	}

	/** Whether a tile is in the Wilderness: above ground, or in the dungeons under it. */
	static boolean wilderness(int x, int z) {
		if (x < 2944 || x > 3391) {
			return false;
		}
		return z >= 3520 && z <= 3967 || z >= 9920 && z <= 10367;
	}

	/**
	 * Where a tile is, as the status words it - "In Varrock", "On Karamja", "In the Varrock
	 * Sewers" - or null when nothing on the map is near enough to say.
	 */
	static String place(int x, int z) {
		if (wilderness(x, z)) {
			return "In the Wilderness";
		}
		for (String area : AREAS) {
			int bar = area.indexOf('|');
			String[] box = area.substring(0, bar).split(",");
			if (x >= Integer.parseInt(box[0]) && z >= Integer.parseInt(box[1])
				&& x <= Integer.parseInt(box[2]) && z <= Integer.parseInt(box[3])) {
				return area.substring(bar + 1);
			}
		}
		boolean underground = z >= UNDERGROUND_Z;
		String landmark = landmark(x, z);
		if (landmark != null) {
			return landmark;
		}
		int town = nearest(x, z, MapLabels.RANK_TOWN, TOWN_RANGE);
		if (town >= 0) {
			return phrase(MapLabels.NAME[town], underground);
		}
		if (!underground) {
			int region = nearest(x, z, MapLabels.RANK_REGION, REGION_RANGE);
			if (region >= 0) {
				return phrase(MapLabels.NAME[region], false);
			}
		}
		return underground ? "In a dungeon" : null;
	}

	/** The nearest landmark from {@link #PLACES} within {@link #PLACE_RANGE}, worded; or null. */
	static String landmark(int x, int z) {
		String best = null;
		int bestDistance = PLACE_RANGE + 1;
		for (int i = 0; i < MapLabels.NAME.length; i++) {
			if (MapLabels.RANK[i] != MapLabels.RANK_PLACE) {
				continue;
			}
			String words = placeWords(MapLabels.NAME[i]);
			if (words == null) {
				continue;
			}
			int d = Math.max(Math.abs(MapLabels.X[i] - x), Math.abs(MapLabels.Z[i] - z));
			if (d < bestDistance) {
				best = words;
				bestDistance = d;
			}
		}
		return best;
	}

	/** How {@link #PLACES} words a map label, or null when the status does not name it. */
	static String placeWords(String label) {
		for (String place : PLACES) {
			int bar = place.indexOf('|');
			if (place.substring(0, bar).equals(label)) {
				return place.substring(bar + 1);
			}
		}
		return null;
	}

	/** The label of this rank nearest a tile and no further than {@code range} away, or -1. */
	static int nearest(int x, int z, int rank, int range) {
		int best = -1;
		int bestDistance = range + 1;
		for (int i = 0; i < MapLabels.NAME.length; i++) {
			if (MapLabels.RANK[i] != rank || "Wilderness".equals(MapLabels.NAME[i])) {
				continue;
			}
			// Square distance, which is how far a tile is in this world: a step is one, either way.
			int d = Math.max(Math.abs(MapLabels.X[i] - x), Math.abs(MapLabels.Z[i] - z));
			if (d < bestDistance) {
				best = i;
				bestDistance = d;
			}
		}
		return best;
	}

	/** A map label as a place to be: its line breaks closed up, and the right little word before it. */
	static String phrase(String label, boolean underground) {
		String[] lines = MapLabels.lines(label);
		StringBuilder b = new StringBuilder();
		for (String line : lines) {
			if (b.length() > 0) {
				b.append(' ');
			}
			b.append(line.trim());
		}
		// The labels are drawn as Jagex spelled them ("Seers's Village"); a status is read as text.
		String name = b.toString().replace("s's ", "s' ").replace(" Of ", " of ");
		if (name.startsWith("Kingdom")) {
			return "In the " + name;
		}
		if (name.equals("Karamja") || name.equals("Crandor") || name.equals("Entrana")
			|| name.equals("Tutorial Island") || name.endsWith("Mountain")) {
			return "On " + name;
		}
		if (name.equals("Duel Arena")) {
			return "At the Duel Arena";
		}
		if (underground || name.equals("Tree Gnome Stronghold") || name.equals("Feldip Hills")) {
			return "In the " + name;
		}
		return "In " + name;
	}

	/**
	 * The activity object. Discord wants each line 2 to 128 characters and a button's label at
	 * most 32, and refuses the whole status over one line that is not, so a line too short is left
	 * out and one too long is cut.
	 */
	static String json(String details, String state, long start, String image, String hover, String buttonUrl) {
		StringBuilder b = new StringBuilder("{\"type\":0");
		if (line(details) != null) {
			b.append(",\"details\":").append(DiscordIpc.quote(line(details)));
		}
		if (line(state) != null) {
			b.append(",\"state\":").append(DiscordIpc.quote(line(state)));
		}
		if (start > 0L) {
			b.append(",\"timestamps\":{\"start\":").append(start).append('}');
		}
		b.append(",\"assets\":{\"large_image\":").append(DiscordIpc.quote(image));
		if (line(hover) != null) {
			b.append(",\"large_text\":").append(DiscordIpc.quote(line(hover)));
		}
		b.append('}');
		if (buttonUrl != null && buttonUrl.startsWith("https://")) {
			b.append(",\"buttons\":[{\"label\":\"Play Death Plateau\",\"url\":").append(DiscordIpc.quote(buttonUrl)).append("}]");
		}
		return b.append('}').toString();
	}

	/** A line Discord will take: null when under two characters, cut to 128. */
	static String line(String s) {
		if (s == null) {
			return null;
		}
		s = s.trim();
		if (s.length() < 2) {
			return null;
		}
		return s.length() > 128 ? s.substring(0, 127) + "\u2026" : s;
	}
}
