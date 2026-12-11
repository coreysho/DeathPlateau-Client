/*
 * Headless test for the Shooting Stars plugin.
 *
 * WHAT THIS GUARDS. The plugin is three translations of somebody else's data, and each one can go
 * wrong while the page still looks right:
 *
 *   - THE FEED. One varp, packed by the content (shooting_stars.varp, star_feed). A field read one
 *     bit along reads a size 7 star as a size 3 at a different mine, and nothing looks broken.
 *     The packing is checked here against numbers worked out by hand, and - with the content beside
 *     this repository - against the content's own constants, varp id and obj id.
 *   - THE SITES. The feed names a site by number; ShootingStarSites is generated from
 *     star_sites.dbrow and the generator is run again with --check, so a site added there and not
 *     here is a failing test rather than the wrong mine.
 *   - THE ROUTES. ShootingStarsData is written by hand, so every line is checked: a spell or a
 *     piece of jewellery must be a destination in WorldMapPoints (generated from the content) and
 *     land within reach of the site, in the direction the line says to walk; a fairy ring code must
 *     dial somewhere; and every other kind of travel must be found in the content script that does
 *     it. A route the test does not know how to check fails, so nothing goes in unexamined.
 */
package jagex2.client.plugin.builtin;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jagex2.client.plugin.WorldMapPoint;

public class ShootingStarsTest {

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String what) {
		System.out.println("  SKIP  " + what);
	}

	public static void main(String[] args) {
		System.out.println("1. the feed's packing");
		decodeTests();
		System.out.println();
		System.out.println("2. what the box and the page say");
		textTests();
		System.out.println();
		System.out.println("3. when a landing is news");
		noticeTests();
		System.out.println();
		System.out.println("4. the world map");
		mapTests();
		System.out.println();
		System.out.println("5. every site has its routes, and every route is real");
		routeTests();
		System.out.println();
		System.out.println("6. the site table against the content it came from");
		generatedTests();
		System.out.println();
		System.out.println("7. the varp, the obj and the routes against the content");
		contentTests();
		System.out.println();
		System.out.println("8. the plugin ships");
		shippedTests();

		System.out.println();
		if (fails == 0) {
			System.out.println("all checks passed");
		} else {
			System.out.println(fails + " CHECK(S) FAILED");
		}
		System.exit(fails == 0 ? 0 : 1);
	}

	/** The content's packing, written out a second time: site + size*32 + %*512 + sprite*65536 + minutes*131072. */
	static int pack(int site, int size, int percent, int sprite, int minutes) {
		return site + size * 32 + percent * 512 + sprite * 65536 + minutes * 131072;
	}

	// ------------------------------------------------------------------ 1. decode

	static void decodeTests() {
		ShootingStarsPlugin.Star s = ShootingStarsPlugin.decode(pack(8, 7, 42, 0, 0));
		check(s.site == 8 && s.size == 7 && s.percent == 42 && !s.sprite && s.nextMinutes == 0,
			"a size 7 star at site 8, 42% through its layer, reads back whole");
		check(s.down() && s.siteId() == 7, "...is down, at site_id 7 (the feed sends site_id + 1)");
		s = ShootingStarsPlugin.decode(pack(20, 9, 99, 0, 0));
		check(s.site == 20 && s.size == 9 && s.percent == 99, "the largest values in every field survive together");
		s = ShootingStarsPlugin.decode(pack(4, 0, 0, 1, 90));
		check(s.site == 4 && s.sprite && !s.down() && s.nextMinutes == 90,
			"a sprite at site 4 with the next star 90 minutes off is a sprite, not a star");
		s = ShootingStarsPlugin.decode(pack(0, 0, 0, 0, 250));
		check(!s.down() && !s.sprite && s.nextMinutes == 250, "a quiet sky carries the window, up to its 250 cap");
		s = ShootingStarsPlugin.decode(0);
		check(!s.down() && !s.sprite && s.nextMinutes == 0 && s.site == 0, "0 is nothing known");
		check(ShootingStarsPlugin.levelFor(9) == 90 && ShootingStarsPlugin.levelFor(1) == 10,
			"a size needs ten Mining a size (90 for a 9, 10 for a 1)");
		check(ShootingStarsPlugin.layerMinutesLeft(0) == 7 && ShootingStarsPlugin.layerMinutesLeft(99) == 1
			&& ShootingStarsPlugin.layerMinutesLeft(50) == 4,
			"a layer is seven minutes of mining: 7 left untouched, 4 at half, 1 at 99%");
	}

	// ------------------------------------------------------------------ 2. text

	static void textTests() {
		ShootingStarsPlugin.Star star = ShootingStarsPlugin.decode(pack(8, 7, 42, 0, 0));
		check("7".equals(ShootingStarsPlugin.boxText(star)), "the box shows the size");
		check(ShootingStarsPlugin.boxColour(star, 70) == ShootingStarsPlugin.CAN_MINE,
			"green at exactly the level it needs");
		check(ShootingStarsPlugin.boxColour(star, 69) == ShootingStarsPlugin.CANNOT_MINE, "red one level short");
		String tip = ShootingStarsPlugin.tooltip(star, 69);
		check(tip.contains("Size 7, Mining 70 (you have 69)") && tip.contains("The Karamja jungle mine")
			&& tip.contains("42% of this layer mined"), "the hover says size, need, where and how far: " + tip);
		ShootingStarsPlugin.Star sprite = ShootingStarsPlugin.decode(pack(4, 0, 0, 1, 90));
		check("Spr".equals(ShootingStarsPlugin.boxText(sprite)), "a sprite is Spr on the box");
		ShootingStarsPlugin.Star none = ShootingStarsPlugin.decode(pack(0, 0, 0, 0, 40));
		check("40m".equals(ShootingStarsPlugin.boxText(none)), "no star shows Dusuri's window");
		check(ShootingStarsPlugin.tooltip(none, 50).contains("within about 40 minutes"),
			"...and says it in his words");
		check("-".equals(ShootingStarsPlugin.boxText(ShootingStarsPlugin.decode(0))), "and nothing known is a dash");

		String[][] rows = ShootingStarsPlugin.rows(star, 69);
		check(rows.length >= 4 && "Size 7 star".equals(rows[0][0]) && "Mining 70".equals(rows[0][2]),
			"the page leads with the size and what it needs");
		check(rows[0][1].contains("you have Mining 69"), "...says when the player is short of it");
		check("This layer".equals(rows[1][0]) && "42".equals(rows[1][3]) && rows[1][1].contains("then size 6, Mining 60"),
			"the layer row carries a bar at 42% and says what comes after it");
		check("Getting there".equals(rows[2][0]) && rows[3][0].equals(ShootingStarsData.ROUTES[7][0]),
			"then the ways to the Karamja jungle mine, quickest first");
		String[][] last = ShootingStarsPlugin.rows(ShootingStarsPlugin.decode(pack(8, 1, 10, 0, 0)), 99);
		check(last[1][1].contains("star sprite is next"), "the last layer says the sprite comes next");
		String[][] spriteRows = ShootingStarsPlugin.rows(sprite, 50);
		check("Star sprite".equals(spriteRows[0][0]) && spriteRows[0][1].contains("the Al Kharid mine")
			&& spriteRows.length > 2, "a sprite is named, placed, and has the routes to it");
		String[][] noneRows = ShootingStarsPlugin.rows(none, 50);
		check(noneRows.length == 1 && "No star down".equals(noneRows[0][0]) && noneRows[0][1].contains("40 minutes"),
			"no star is one row with the window");
		check(ShootingStarsPlugin.rows(null, 50).length == 0, "and with no feed the page shows its message");
		check(new ShootingStarsPlugin().rowCount() == 0, "a plugin with no world behind it has no rows");
	}

	// ------------------------------------------------------------------ 3. notices

	static void noticeTests() {
		ShootingStarsPlugin p = new ShootingStarsPlugin();
		ShootingStarsPlugin.Star landed = ShootingStarsPlugin.decode(pack(8, 7, 0, 0, 0));
		int quiet = pack(0, 0, 0, 0, 30);
		String said = p.landingNotice(quiet, landed, 70);
		check(said != null && said.contains("size 7") && said.contains("the Karamja jungle mine"),
			"a size 7 landing after a quiet sky is news to a level 70 miner: " + said);
		check(p.landingNotice(quiet, landed, 69) == null, "...and not to a level 69 one");
		check(p.landingNotice(-1, landed, 99) == null, "the first look after login is not a landing");
		check(p.landingNotice(0, landed, 99) == null, "nor is the 0 sent before the login script writes the feed");
		check(p.landingNotice(pack(8, 8, 50, 0, 0), landed, 99) == null, "a star shrinking is not a landing");
		check(p.landingNotice(pack(3, 6, 20, 0, 0), landed, 99) != null, "a new star replacing an old one is");
		check(p.landingNotice(pack(8, 0, 0, 1, 60), landed, 99) != null,
			"and so is one landing on the site the last one's sprite is at");
		check(p.landingNotice(quiet, ShootingStarsPlugin.decode(pack(8, 0, 0, 1, 60)), 99) == null,
			"a sprite coming out is not a landing");
		p.notifyMinSize = "8";
		check(p.landingNotice(quiet, landed, 99) == null, "below the chosen size, nothing");
		check(p.landingNotice(quiet, ShootingStarsPlugin.decode(pack(8, 8, 0, 0, 0)), 99) != null, "at it, the notice");
		p.notifyMinSize = "1";
		p.notifyLanding = false;
		check(p.landingNotice(quiet, landed, 99) == null, "and nothing at all with the setting off");
		check(ShootingStarsPlugin.minSize("nonsense") == 1 && ShootingStarsPlugin.minSize("12") == 9,
			"a setting that does not read falls back to 1, and one too big to 9");
	}

	// ------------------------------------------------------------------ 4. the map

	static void mapTests() {
		List<WorldMapPoint> pts = ShootingStarsPlugin.mapPoints(ShootingStarsPlugin.decode(pack(8, 7, 42, 0, 0)));
		check(pts.size() == 1 && pts.get(0).x == ShootingStarSites.TILE[7][0] && pts.get(0).z == ShootingStarSites.TILE[7][1]
			&& pts.get(0).level == 0, "the star is marked on its site's tile");
		check(pts.size() == 1 && pts.get(0).lines[0].equals("Shooting star, size 7") && pts.get(0).lines[1].equals("Mining 70"),
			"with its size and what it needs");
		pts = ShootingStarsPlugin.mapPoints(ShootingStarsPlugin.decode(pack(4, 0, 0, 1, 90)));
		check(pts.size() == 1 && "Star sprite".equals(pts.get(0).lines[0]) && pts.get(0).x == ShootingStarSites.TILE[3][0],
			"a sprite is marked where its star was");
		check(ShootingStarsPlugin.mapPoints(ShootingStarsPlugin.decode(pack(0, 0, 0, 0, 40))).isEmpty(),
			"nothing down, nothing marked");
		check(ShootingStarsPlugin.mapPoints(ShootingStarsPlugin.decode(pack(30, 7, 0, 0, 0))).isEmpty(),
			"and a site this table does not know is not marked anywhere");
	}

	// ------------------------------------------------------------------ 5. routes

	/** Destinations in a WorldMapPoints table: { x, z } by every name a row gives, "Spell" and "Item|Place". */
	static java.util.Map<String, int[]> destinations(String[] rows) {
		java.util.Map<String, int[]> out = new java.util.HashMap<String, int[]>();
		for (String row : rows) {
			String[] parts = row.split("\\|");
			String[] at = parts[0].split(",");
			int[] xz = { Integer.parseInt(at[0]), Integer.parseInt(at[1]) };
			for (int i = 2; i < parts.length; i++) {
				out.put(parts[i], xz);
				if (i + 1 < parts.length) {
					out.put(parts[i] + "|" + parts[i + 1], xz);
				}
			}
		}
		return out;
	}

	static final String[] JEWELLERY = { "Amulet of glory", "Ring of dueling", "Combat bracelet", "Skills necklace",
		"Burning amulet", "Necklace of passage", "Digsite pendant" };

	/** Compass words and their direction, z growing north as the world's does. */
	static final String[] COMPASS = { "north-east", "north-west", "south-east", "south-west", "north", "south", "east", "west" };
	static final double[][] VECTOR = { { 1, 1 }, { -1, 1 }, { 1, -1 }, { -1, -1 }, { 0, 1 }, { 0, -1 }, { 1, 0 }, { -1, 0 } };

	/** Whether the way from a landing to a site is within 67.5 degrees of the compass word for it. */
	static boolean heads(String word, int fx, int fz, int tx, int tz) {
		for (int i = 0; i < COMPASS.length; i++) {
			if (COMPASS[i].equals(word)) {
				double dx = tx - fx;
				double dz = tz - fz;
				double len = Math.sqrt(dx * dx + dz * dz);
				double vl = Math.sqrt(VECTOR[i][0] * VECTOR[i][0] + VECTOR[i][1] * VECTOR[i][1]);
				double cos = (dx * VECTOR[i][0] + dz * VECTOR[i][1]) / (len * vl);
				return len > 0 && cos >= Math.cos(Math.toRadians(67.5));
			}
		}
		return false;
	}

	/** How far a teleport may land from its site and still be called a way there. */
	static final int REACH = 250;

	/** The content-only routes, matched by their words: { pattern, file, text the file must hold }. */
	static final String[][] CONTENT_ROUTES = {
		{ "^Teleport to House in Rimmington\\b", "scripts/skill_construction/configs/poh_locations.enum", "val=0,Rimmington" },
		{ "^Teleport to House in Rellekka\\b", "scripts/skill_construction/configs/poh_locations.enum", "val=3,Rellekka" },
		{ "^Teleport to House in Brimhaven\\b", "scripts/skill_construction/configs/poh_locations.enum", "val=4,Brimhaven" },
		{ "^Teleport to House in Yanille\\b", "scripts/skill_construction/configs/poh_locations.enum", "val=5,Yanille" },
		{ "^Canoe to the Champions' Guild\\b", "scripts/canoeing/configs/canoeing.constant", "^canoe_land_championsguild =" },
		{ "^Canoe to Barbarian Village\\b", "scripts/canoeing/configs/canoeing.constant", "^canoe_land_barbarianvillage =" },
		{ "^Waka canoe to the Wilderness pond\\b", "scripts/canoeing/configs/canoeing.constant", "^canoe_land_wilderness =" },
		{ "^Charter ship to Port Khazard\\b", "scripts/charter/configs/charter_docks.constant", "^charter_khazard_arrive =" },
		{ "^Charter ship to Brimhaven\\b", "scripts/charter/configs/charter_docks.constant", "^charter_brimhaven_arrive =" },
		{ "^Magic carpet from the Shantay Pass to Bedabin\\b", "scripts/areas/area_desert/scripts/rug_merchants.rs2", "\"Bedabin Camp\"" },
		{ "^Magic carpet from the Shantay Pass to Uzer\\b", "scripts/areas/area_desert/scripts/rug_merchants.rs2", "\"the Ruins of Uzer\"" },
		{ "^Magic carpet from Pollnivneach to Menaphos\\b", "scripts/areas/area_desert/scripts/rug_merchants.rs2", "\"Menaphos\"" },
		{ "^Cart from Shilo Village to Brimhaven\\b", "scripts/areas/area_shilo/scripts/vigroy.rs2", "p_teleport(" },
		{ "^Boat from Port Sarim to Karamja\\b", "scripts/areas/area_port_sarim/scripts/sailors.rs2", "^sail_port_sarim_to_karamja" },
		{ "^Ardougne cloak 4 to the Monastery\\b", "scripts/general/scripts/diary_rewards/diary_teleports.rs2",
			"[opheld3,ardougne_cloak_4] ~diary_teleport(^diary_coord_ardougne_monastery);" },
		{ "^Fremennik sea boots 4 to Rellekka\\b", "scripts/general/scripts/diary_rewards/diary_teleports.rs2",
			"[opheld3,fremennik_sea_boots_4] ~diary_teleport(^diary_coord_rellekka);" },
		{ "^Quest point cape to the Legends' Guild\\b", "scripts/skillcapes/scripts/skillcape_perks.rs2",
			"[opheld3,quest_point_cape] @skillcape_teleport(" },
		{ "\\bCrafting cape to the Crafting Guild\\b", "scripts/skillcapes/scripts/skillcape_perks.rs2",
			"[opheld3,crafting_cape] @skillcape_teleport(" },
		{ "^Eagle from Eagles' Peak to the desert\\b", "scripts/quests/quest_eaglespeak/scripts/eaglespeak_transport.rs2",
			"[opnpcu,eagle_desert_eagle] @eaglespeak_lasso(" },
	};

	static final Pattern WALK = Pattern.compile(", then walk (north-east|north-west|south-east|south-west|north|south|east|west)$");
	static final Pattern SPELL = Pattern.compile("^([A-Z][a-z]+(?: [A-Z][a-z]+)?) Teleport, then walk ");
	static final Pattern RING = Pattern.compile("^Fairy ring ([A-D][I-L][P-S]), then walk ");

	static void routeTests() {
		check(ShootingStarsData.ROUTES.length == ShootingStarSites.count(),
			"a row of routes for each of the " + ShootingStarSites.count() + " sites, no more");
		java.util.Map<String, int[]> tele = destinations(WorldMapPoints.TELEPORTS);
		java.util.Map<String, int[]> rings = destinations(WorldMapPoints.FAIRY_RINGS);
		int before = fails;
		int checked = 0;
		int unknown = 0;
		for (int site = 0; site < ShootingStarsData.ROUTES.length; site++) {
			String[] routes = ShootingStarsData.ROUTES[site];
			String where = site + " " + ShootingStarSites.name(site);
			check(routes.length >= 1 && routes.length <= 4, where + ": one to four ways there (" + routes.length + ")");
			int tx = ShootingStarSites.TILE[site][0];
			int tz = ShootingStarSites.TILE[site][1];
			for (String route : routes) {
				if (route.length() > 72) {
					check(false, where + ": \"" + route + "\" is one short line (" + route.length() + " characters)");
				}
				Matcher walk = WALK.matcher(route);
				String dir = walk.find() ? walk.group(1) : null;
				int[] from = null;
				String via = null;
				Matcher m = SPELL.matcher(route);
				if (route.startsWith("Teleport to House")) {
					from = null; // a content route, below
				} else if (m.find()) {
					via = m.group(1) + " Teleport";
					from = tele.get(via);
				} else if ((m = RING.matcher(route)).find()) {
					via = "Fairy ring " + m.group(1);
					from = rings.get(via);
				} else {
					for (String item : JEWELLERY) {
						if (route.startsWith(item)) {
							String rest = route.substring(item.length());
							Matcher to = Pattern.compile("^(?: or [A-Za-z ]+)? to (?:the )?([A-Z][A-Za-z' ]+?)(?:, then walk .*)?$").matcher(rest);
							if (to.find()) {
								via = item + "|" + to.group(1);
								from = tele.get(via);
							} else if (rest.startsWith(", then walk ")) {
								via = item;
								from = tele.get(item);
							}
						}
					}
				}
				if (via != null) {
					checked++;
					if (from == null) {
						check(false, where + ": \"" + route + "\" - " + via + " is not a destination this game has");
						continue;
					}
					int d = Math.max(Math.abs(from[0] - tx), Math.abs(from[1] - tz));
					if (d > REACH) {
						check(false, where + ": " + via + " lands " + d + " tiles from the star");
					}
					if (dir != null && !heads(dir, from[0], from[1], tx, tz)) {
						check(false, where + ": \"" + route + "\" - from " + from[0] + "," + from[1] + " the star is not " + dir);
					}
					continue;
				}
				boolean known = false;
				for (String[] rule : CONTENT_ROUTES) {
					if (Pattern.compile(rule[0]).matcher(route).find()) {
						known = true;
					}
				}
				if (known) {
					checked++;
				} else {
					unknown++;
					check(false, where + ": \"" + route + "\" is a kind of route this test cannot check - add a rule, or drop it");
				}
			}
		}
		check(fails == before, "every spell, piece of jewellery and fairy ring is a real destination, within "
			+ REACH + " tiles of its star, with the walk pointing the right way");
		check(unknown == 0 && checked > 40, "every route is one this test knows how to check (" + checked + " routes)");
	}

	// ------------------------------------------------------------------ 6. the generator

	static java.io.File content() {
		String root = System.getProperty("dp.root", ".");
		return new java.io.File(new java.io.File(root).getParentFile(), "DeathPlateau-Content");
	}

	static void generatedTests() {
		check(ShootingStarSites.count() == 20, "twenty sites, as the content has");
		check("the south-east Varrock mine".equals(ShootingStarSites.name(0)), "site 0 is the south-east Varrock mine");
		check("the clay rocks by Uzer".equals(ShootingStarSites.name(19)), "site 19 is the clay rocks by Uzer");
		check("".equals(ShootingStarSites.name(20)) && "".equals(ShootingStarSites.name(-1)),
			"and an id past either end names nothing");
		java.io.File content = content();
		if (!content.isDirectory()) {
			skip("no content repo beside this one, so the table cannot be checked against it");
			return;
		}
		try {
			String root = System.getProperty("dp.root", ".");
			ProcessBuilder pb = new ProcessBuilder(python(), "tools/stars/make_sites.py", "--check", "--content",
				content.getAbsolutePath());
			pb.directory(new java.io.File(root));
			pb.redirectErrorStream(true);
			Process p = pb.start();
			byte[] out = readAll(p.getInputStream());
			int code = p.waitFor();
			String said = new String(out, "UTF-8").trim();
			check(code == 0, "ShootingStarSites is up to date with star_sites.dbrow (" + said + ")");
		} catch (Throwable error) {
			check(false, "the generator ran (" + error + ")");
		}
	}

	/** python3 where there is one, python on a Windows machine that only has that. */
	static String python() {
		String name = System.getProperty("dp.python");
		return name == null || name.length() == 0 ? "python3" : name;
	}

	static byte[] readAll(java.io.InputStream in) throws java.io.IOException {
		java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
		byte[] buf = new byte[4096];
		int n;
		while ((n = in.read(buf)) > 0) {
			out.write(buf, 0, n);
		}
		return out.toByteArray();
	}

	static String read(java.io.File f) throws java.io.IOException {
		return new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8").replace("\r\n", "\n");
	}

	// ------------------------------------------------------------------ 7. the content

	static void contentTests() {
		check(ShootingStarsPlugin.VARP_FEED == 3000, "the feed is varp 3000");
		check(ShootingStarsPlugin.STARDUST == 12600, "the box's picture is stardust, obj 12600");
		java.io.File content = content();
		if (!content.isDirectory()) {
			skip("no content repo beside this one, so the ids and routes cannot be read back out of it");
			return;
		}
		try {
			String varps = read(new java.io.File(content, "pack/varp.pack"));
			check(("\n" + varps).contains("\n3000=star_feed\n"), "pack/varp.pack gives star_feed the id 3000");
			String objs = read(new java.io.File(content, "pack/obj.pack"));
			check(("\n" + objs).contains("\n12600=stardust\n"), "pack/obj.pack gives stardust the id 12600");
			String varp = read(new java.io.File(content, "scripts/shooting_stars/configs/shooting_stars.varp"));
			int at = varp.indexOf("[star_feed]");
			String block = at < 0 ? "" : varp.substring(at, Math.min(varp.length(), at + 80));
			check(block.contains("transmit=yes"), "and the content sends it (transmit=yes)");
			String constants = read(new java.io.File(content, "scripts/shooting_stars/configs/shooting_stars.constant"));
			check(constants.contains("^star_feed_size = 32\n") && constants.contains("^star_feed_percent = 512\n")
				&& constants.contains("^star_feed_sprite = 65536\n") && constants.contains("^star_feed_next = 131072\n"),
				"the content packs it as this decodes it: size *32, per cent *512, sprite *65536, minutes *131072");
			check(constants.contains("^star_layer_ticks = 700\n"), "a layer is 700 ticks, the seven minutes the page counts");
			for (String[] rule : CONTENT_ROUTES) {
				String file = read(new java.io.File(content, rule[1]));
				boolean used = false;
				for (String[] routes : ShootingStarsData.ROUTES) {
					for (String route : routes) {
						if (Pattern.compile(rule[0]).matcher(route).find()) {
							used = true;
						}
					}
				}
				check(file.contains(rule[2]), (used ? "" : "(unused) ") + rule[0].replace("^", "").replace("\\b", "")
					+ " - " + rule[1].substring(rule[1].lastIndexOf('/') + 1) + " has it");
			}
		} catch (java.io.IOException unreadable) {
			check(false, "the content could be read (" + unreadable + ")");
		}
	}

	// ------------------------------------------------------------------ 8. shipped

	static void shippedTests() {
		String root = System.getProperty("dp.root", ".");
		try {
			String manager = read(new java.io.File(root, "src/main/java/jagex2/client/plugin/PluginManager.java"));
			check(manager.contains("\"jagex2.client.plugin.builtin.ShootingStarsPlugin\""), "the plugin is built in");
			String readme = read(new java.io.File(root, "plugins/README.md"));
			check(readme.contains("| Shooting Stars |"), "and listed with the others in plugins/README.md");
		} catch (java.io.IOException unreadable) {
			check(false, "the sources could be read (" + unreadable + ")");
		}
		check(jagex2.client.plugin.ui.Icons.isKnown("star"), "its page wears an icon of its own");
		jagex2.client.plugin.PluginDescriptor d = ShootingStarsPlugin.class.getAnnotation(jagex2.client.plugin.PluginDescriptor.class);
		check(d != null && d.apiLevel() <= jagex2.client.plugin.PluginApi.LEVEL, "and asks for an API level this client has");
	}
}
