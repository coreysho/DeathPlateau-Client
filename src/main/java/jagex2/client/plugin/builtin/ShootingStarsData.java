package jagex2.client.plugin.builtin;

/**
 * The Shooting Stars plugin's tables: the quickest ways to each place a star can land.
 *
 * THE SITES ARE THE CONTENT'S. Their ids, names and tiles are in {@link ShootingStarSites}, which
 * tools/stars/make_sites.py generates from DeathPlateau-Content's
 * scripts/shooting_stars/configs/star_sites.dbrow, so ROUTES below is indexed the same way: by
 * site_id, 0 to 19. This table mirrors that file. A site added there needs a row here, and
 * ShootingStarsTest says so.
 *
 * THE ROUTES ARE THIS GAME'S, NOT OLD SCHOOL'S. Every one was checked against the content, and the
 * test checks them again on every run: a spell or a piece of jewellery has to be a destination in
 * {@link WorldMapPoints} (generated from the spell dbrows and the jewellery scripts) within reach of
 * the site, a fairy ring code has to be one that dials somewhere, and a boat, a canoe, a cart, a
 * carpet, a cape or a house has to be found in the content script that does it. The walk from each
 * landing was flooded over the real collision map, doors opened, before it went in - which is why,
 * for instance, the burning amulet's Lava Maze stop is not under the lava maze: that mine cannot be
 * walked to from where it lands. The rows are the quickest trip first, which is usually the
 * shortest walk; a route that needs a quest or a second ride goes after a plainer one.
 *
 * ONE SHORT LINE EACH, written for the sidebar: how, then which way to walk.
 */
final class ShootingStarsData {

	private ShootingStarsData() {
	}

	/** Ways to each site, by site_id, quickest first. */
	static final String[][] ROUTES = {
		// 0 the south-east Varrock mine
		{ "Varrock Teleport, then walk south-east", "Digsite pendant, then walk west" },
		// 1 the south-west Varrock mine
		{ "Combat bracelet to the Champions' Guild, then walk west", "Canoe to the Champions' Guild, then walk north-west",
			"Varrock Teleport, then walk south-west" },
		// 2 the Lumbridge Swamp mine
		{ "Amulet of glory to Draynor Village, then walk south-east", "Lumbridge Teleport, then walk south" },
		// 3 the Al Kharid mine
		{ "Ring of dueling to the Duel Arena, then walk north", "Amulet of glory to Al Kharid, then walk north",
			"Varrock Teleport, then walk south-east" },
		// 4 the Rimmington mine
		{ "Teleport to House in Rimmington, then walk north-east", "Skills necklace to the Crafting Guild, then walk south-east",
			"Fairy ring AIQ, then walk north" },
		// 5 the Crafting Guild
		{ "Skills necklace or Crafting cape to the Crafting Guild", "Teleport to House in Rimmington, then walk north",
			"Falador Teleport, then walk south" },
		// 6 the Barbarian Village mine
		{ "Canoe to Barbarian Village, then walk west", "Skills necklace to the Cooking Guild, then walk west",
			"Amulet of glory to Edgeville, then walk south" },
		// 7 the Karamja jungle mine
		{ "Fairy ring CKR, then walk north-east", "Teleport to House in Brimhaven, then walk south-east",
			"Boat from Port Sarim to Karamja, then walk south-west" },
		// 8 the skeleton mine in the Wilderness
		{ "Amulet of glory to Edgeville, then walk north-west", "Combat bracelet to the Monastery, then walk north",
			"Dareeyak Teleport, then walk south-east" },
		// 9 the hobgoblin mine in the Wilderness
		{ "Waka canoe to the Wilderness pond, then walk west", "Burning amulet to the Bandit Camp, then walk north-east",
			"Carrallanger Teleport, then walk north-west" },
		// 10 the lava maze in the Wilderness
		{ "Ice Plateau Teleport, then walk east", "Ghorrock Teleport, then walk east",
			"Burning amulet to the Chaos Temple, then walk east" },
		// 11 the mine west of Port Khazard
		{ "Khazard Teleport, then walk south-west", "Charter ship to Port Khazard, then walk west",
			"Teleport to House in Yanille, then walk north-east" },
		// 12 the mine by the Ardougne monastery
		{ "Ardougne cloak 4 to the Monastery", "Fairy ring BIS, then walk south", "Ardougne Teleport, then walk south-west" },
		// 13 the mine south of the Legends' Guild
		{ "Quest point cape to the Legends' Guild, then walk south-west", "Fairy ring BLR, then walk south-west",
			"Ardougne Teleport, then walk north-east" },
		// 14 the Brimhaven gold mine
		{ "Teleport to House in Brimhaven, then walk south-west", "Cart from Shilo Village to Brimhaven, then walk south-west",
			"Charter ship to Brimhaven, then walk south" },
		// 15 the Rellekka mine
		{ "Fremennik sea boots 4 to Rellekka, then walk north", "Teleport to House in Rellekka, then walk north",
			"Fairy ring AJR, then walk north-west" },
		// 16 the mine by the Keldagrim entrance
		{ "Teleport to House in Rellekka, then walk north-east", "Fairy ring DKS, then walk south",
			"Fairy ring AJR, then walk north-west" },
		// 17 the Piscatoris mine
		{ "Fairy ring AKQ, then walk north-east", "Necklace of passage to the Eagles' Eyrie, then walk north" },
		// 18 the desert quarry
		{ "Magic carpet from the Shantay Pass to Bedabin, then walk south",
			"Magic carpet from Pollnivneach to Menaphos, then walk north-west" },
		// 19 the clay rocks by Uzer
		{ "Magic carpet from the Shantay Pass to Uzer, then walk north-west", "Fairy ring DLQ, then walk north",
			"Eagle from Eagles' Peak to the desert, then walk east" }
	};

	/** The ways to a site, or none for an id the table does not have. */
	static String[] routes(int site) {
		return site < 0 || site >= ROUTES.length ? new String[0] : ROUTES[site];
	}
}
