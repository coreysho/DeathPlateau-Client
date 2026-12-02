/*
 * Headless test for the Item stats plugin.
 *
 * WHAT THIS GUARDS. An item stats box is a number a player acts on in a fight: eat now or not,
 * brew or shark. It is wrong in quiet ways. A heal shown uncapped (+20 at 95 of 99) says the shark
 * is worth eating when it is not; Old School's brew where this server's is different says the wrong
 * defence; a drain worked off the base level rather than the current one, or a Zamorak brew's
 * damage worked off the wrong hitpoints, is a few levels out and looks perfectly ordinary; a
 * two-handed sword compared against the sword alone forgets the shield it takes off. And the table
 * is generated, so a generator that misreads a row writes a wrong table that compiles.
 *
 * So the table is checked against rows read by hand out of the content, the arithmetic is run
 * against levels the test picks and compared with the engine's formulas worked by hand, the box's
 * lines and settings are read back as text and colour, and the generator is rerun with --check
 * against the content, and the engine's formulas are checked to still be the ones copied here,
 * when those repos are beside this one.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.util.List;

public class ItemStatsTest {

	static int fails;
	static int skips;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String why) {
		System.out.println("  skip " + why);
		skips++;
	}

	// pack/obj.pack
	static final int SHARK = 385;
	static final int LOBSTER = 379;
	static final int DWARVEN_STOUT = 1913;
	static final int KEBAB = 1971;
	static final int POTATO = 1942;
	static final int ANTIPOISON = 2446;
	static final int PRAYER_POTION = 2434;
	static final int ZAMORAK_BREW = 2450;
	static final int ENERGY_POTION = 3008;
	static final int SUPER_RESTORE = 3024;
	static final int SARADOMIN_BREW = 6685;
	static final int NETTLE_TEA = 4239;
	static final int RUNE_ARROW = 892;
	static final int RUNE_PLATEBODY = 1127;
	static final int RUNE_KITESHIELD = 1201;
	static final int RUNE_SCIMITAR = 1333;
	static final int WHIP = 4151;
	static final int DRAGON_2H = 7158;

	// the client's skill indices (Stats.field1504)
	static final int ATTACK = 0;
	static final int DEFENCE = 1;
	static final int STRENGTH = 2;
	static final int HITPOINTS = 3;
	static final int RANGED = 4;
	static final int PRAYER = 5;
	static final int MAGIC = 6;
	static final int MINING = 14;
	static final int SMITHING = 13;

	static final int SKILLS = jagex2.client.Stats.field1504.length;

	static int[] all(int level) {
		int[] out = new int[SKILLS];
		java.util.Arrays.fill(out, level);
		return out;
	}

	/** A player at the given levels, with these bases, run energy and worn items. */
	static ItemStatsPlugin.Player who(final int[] levels, final int[] bases, final int energy, final int[] worn) {
		return new ItemStatsPlugin.Player() {
			public int[] levels() {
				return levels;
			}

			public int[] bases() {
				return bases;
			}

			public int runEnergy() {
				return energy;
			}

			public int[] worn() {
				return worn;
			}
		};
	}

	static int[] nothingWorn() {
		int[] out = new int[14];
		java.util.Arrays.fill(out, -1);
		return out;
	}

	static ItemStats.Change change(List<ItemStats.Change> changes, int skill) {
		if (changes == null) {
			return null;
		}
		for (int i = 0; i < changes.size(); i++) {
			if (changes.get(i).skill == skill) {
				return changes.get(i);
			}
		}
		return null;
	}

	/** "after/relative/theoretical" for one skill, or "none" - one string, so a failure says it all. */
	static String says(List<ItemStats.Change> changes, int skill) {
		ItemStats.Change c = change(changes, skill);
		return c == null ? "none" : c.after + "/" + c.relative() + "/" + c.theoretical;
	}

	static String text(List<ItemStatsPlugin.Line> lines) {
		if (lines == null) {
			return "null";
		}
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < lines.size(); i++) {
			if (i > 0) {
				b.append(" | ");
			}
			b.append(lines.get(i));
		}
		return b.toString();
	}

	public static void main(String[] args) {
		System.out.println("1. the table");
		table();
		System.out.println();
		System.out.println("2. food and potions");
		consumables();
		System.out.println();
		System.out.println("3. equipment");
		equipment();
		System.out.println();
		System.out.println("4. the box");
		box();
		System.out.println();
		System.out.println("5. where it is drawn");
		placement();
		System.out.println();
		System.out.println("6. the client");
		client();
		System.out.println();
		System.out.println("7. against the content and the engine");
		content();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
	}

	// ------------------------------------------------------------------ 1

	static void table() {
		check(java.util.Arrays.equals(ItemStatTable.SKILLS, jagex2.client.Stats.field1504),
			"the table was generated against the client's own skill list, in its order");
		check(ItemStats.consumableCount() > 300, "hundreds of foods and potions (" + ItemStats.consumableCount() + ")");
		check(ItemStats.wearableCount() > 2000, "thousands of wearables (" + ItemStats.wearableCount() + ")");
		boolean ascending = true;
		int last = -1;
		for (int i = 0; i < ItemStatTable.CONSUMABLE.length; i++) {
			int id = Integer.parseInt(ItemStatTable.CONSUMABLE[i].substring(0, ItemStatTable.CONSUMABLE[i].indexOf('|')));
			ascending &= id > last;
			last = id;
		}
		last = -1;
		for (int i = 0; i < ItemStatTable.WORN.length; i++) {
			int id = Integer.parseInt(ItemStatTable.WORN[i].substring(0, ItemStatTable.WORN[i].indexOf('|')));
			ascending &= id > last;
			last = id;
		}
		check(ascending, "both halves are in strictly ascending id order, which the binary search needs");

		// rows read by hand out of player/configs/consumption/*.dbrow
		check(java.util.Arrays.equals(ItemStats.steps(SHARK), new int[] { ItemStats.HEAL, HITPOINTS, 20, 0 }),
			"a shark heals 20 (heal_20)");
		check(java.util.Arrays.equals(ItemStats.steps(SARADOMIN_BREW), new int[] {
			ItemStats.BOOST, HITPOINTS, 2, 15, ItemStats.BOOST, DEFENCE, 2, 20,
			ItemStats.DRAIN, ATTACK, 2, 10, ItemStats.DRAIN, STRENGTH, 2, 10,
			ItemStats.DRAIN, MAGIC, 2, 10, ItemStats.DRAIN, RANGED, 2, 10 }),
			"a Saradomin brew is this server's: hitpoints +2 +15%, defence +2 +20%, four drains of 2 + 10%");
		int[] zammy = ItemStats.steps(ZAMORAK_BREW);
		check(zammy != null && zammy.length == 20 && zammy[12] == ItemStats.DAMAGE && zammy[13] == HITPOINTS
			&& zammy[14] == 0 && zammy[15] == 12 && zammy[16] == ItemStats.HEAL && zammy[17] == PRAYER,
			"a Zamorak brew's hitpoints cost is damage, 12% (a negative hitpoints stat_change), and its prayer heal comes after the changes");
		int[] stout = ItemStats.steps(DWARVEN_STOUT);
		check(stout != null && stout[8] == ItemStats.DRAIN && stout[9] == ATTACK && stout[10] == 2 && stout[11] == 4,
			"the dwarven stout's attack,-2,4 is a drain of 2 + 4%: a negative constant drains whatever the percent says");
		check(java.util.Arrays.equals(ItemStats.steps(ENERGY_POTION), new int[] { ItemStats.ENERGY, ItemStats.RUN_ENERGY, 1000, 0 }),
			"an energy potion restores 1000 hundredths, 10%");
		check(ItemStats.steps(KEBAB) == null, "a kebab, whose effect is a random roll, is not in the table");
		check(ItemStats.steps(ANTIPOISON) == null, "an antipoison, which changes no stat, is not either");
		// A potato healed nothing until content's consumables fix (DeathPlateau-Content#203, 2 Dec 2026)
		// gave it, the onion and the chopped bowls rows in the consume table; it now heals 1.
		check(java.util.Arrays.equals(ItemStats.steps(POTATO), new int[] { ItemStats.HEAL, HITPOINTS, 1, 0 }),
			"a raw potato heals 1 hitpoint, as the content has it since its consumables fix");
		check(ItemStats.steps(RUNE_SCIMITAR) == null, "a scimitar is not food");

		// obj configs
		check(java.util.Arrays.equals(ItemStats.bonuses(RUNE_SCIMITAR), new int[] { 7, 45, -2, 0, 0, 0, 1, 0, 0, 0, 44, 0, 0 }),
			"the rune scimitar's params, in ~equip_get_bonuses's order");
		int[] twoh = ItemStats.worn(DRAGON_2H);
		check(twoh != null && twoh[0] == 3 && twoh[1] == 5 && twoh[2] == -1,
			"the dragon 2h sword is worn in the right hand and takes the left (wearpos2=lefthand)");
		int[] arrows = ItemStats.worn(RUNE_ARROW);
		check(arrows != null && arrows[0] == 13 && arrows[ItemStats.STACKABLE] == 1
			&& arrows[ItemStats.FIRST_BONUS + ItemStats.RANGED_STRENGTH] == 49,
			"rune arrows go in the quiver, stack, and have 49 ranged strength");
		check(twoh != null && twoh[ItemStats.STACKABLE] == 0, "a sword does not stack");
		check(ItemStats.worn(SHARK) == null, "a shark cannot be worn");
	}

	// ------------------------------------------------------------------ 2

	static void consumables() {
		int[] bases = all(99);
		check(says(ItemStats.consume(SHARK, all(99), bases, 100), HITPOINTS).equals("99/0/20"),
			"a shark at full health: still 99, +0, would have been +20 (" + says(ItemStats.consume(SHARK, all(99), bases, 100), HITPOINTS) + ")");
		int[] hurt = all(99);
		hurt[HITPOINTS] = 95;
		check(says(ItemStats.consume(SHARK, hurt, bases, 100), HITPOINTS).equals("99/4/20"),
			"at 95: +4, to 99 - a heal stops at the base (" + says(ItemStats.consume(SHARK, hurt, bases, 100), HITPOINTS) + ")");
		hurt[HITPOINTS] = 50;
		check(says(ItemStats.consume(SHARK, hurt, bases, 100), HITPOINTS).equals("70/20/20"),
			"at 50: the full +20");

		// stat_boost: boost = 2 + 99*15/100 = 16, so 115; defence 2 + 99*20/100 = 21, so 120;
		// stat_drain off the CURRENT level: 2 + 99*10/100 = 11, so 88
		List<ItemStats.Change> brew = ItemStats.consume(SARADOMIN_BREW, all(99), bases, 100);
		check(says(brew, HITPOINTS).equals("115/16/16"), "a brew at 99: hitpoints to 115 (" + says(brew, HITPOINTS) + ")");
		check(says(brew, DEFENCE).equals("120/21/21"), "defence to 120 (" + says(brew, DEFENCE) + ")");
		check(says(brew, ATTACK).equals("88/-11/-11") && says(brew, MAGIC).equals("88/-11/-11"),
			"attack and magic down 11 to 88 (" + says(brew, ATTACK) + ")");
		check(brew != null && brew.size() == 6 && brew.get(0).skill == HITPOINTS && brew.get(5).skill == RANGED,
			"six lines, in the row's order");
		int[] boosted = all(99);
		boosted[HITPOINTS] = 110;
		boosted[ATTACK] = 50;
		List<ItemStats.Change> second = ItemStats.consume(SARADOMIN_BREW, boosted, bases, 100);
		check(says(second, HITPOINTS).equals("115/5/16"),
			"a second brew at 110 hitpoints: only to 115, base + boost, not 126 (" + says(second, HITPOINTS) + ")");
		check(says(second, ATTACK).equals("43/-7/-7"),
			"and a drain at 50 attack is 2 + 10% of 50, not of 99 (" + says(second, ATTACK) + ")");

		// Zamorak brew: damage is 12% of current hitpoints, scale(12, 100, 99) = 11
		List<ItemStats.Change> zammy = ItemStats.consume(ZAMORAK_BREW, all(99), bases, 100);
		check(says(zammy, HITPOINTS).equals("88/-11/-11"), "a Zamorak brew at 99 hitpoints costs 11 (" + says(zammy, HITPOINTS) + ")");
		check(says(zammy, ATTACK).equals("120/21/21"), "and gives 2 + 20% attack (" + says(zammy, ATTACK) + ")");
		int[] low = all(99);
		low[HITPOINTS] = 20;
		check(says(ItemStats.consume(ZAMORAK_BREW, low, bases, 100), HITPOINTS).equals("18/-2/-2"),
			"at 20 hitpoints it costs 12% of 20, which is 2 - the current level, not the base");

		int[] drained = all(99);
		drained[PRAYER] = 10;
		drained[ATTACK] = 60;
		List<ItemStats.Change> restore = ItemStats.consume(SUPER_RESTORE, drained, bases, 100);
		check(says(restore, PRAYER).equals("42/32/32"), "a super restore at 10 prayer: 8 + 25% of 99 = 32 (" + says(restore, PRAYER) + ")");
		check(says(restore, ATTACK).equals("92/32/32"), "attack too");
		check(says(restore, STRENGTH).equals("99/0/32"), "and a full strength stays full, capped");
		drained[PRAYER] = 90;
		check(says(ItemStats.consume(PRAYER_POTION, drained, bases, 100), PRAYER).equals("99/9/31"),
			"a prayer potion at 90 stops at 99: +9 of a possible 31");

		List<ItemStats.Change> stout = ItemStats.consume(DWARVEN_STOUT, all(99), bases, 100);
		check(says(stout, ATTACK).equals("94/-5/-5"), "a dwarven stout drains 2 + 4% of 99 attack = 5 (" + says(stout, ATTACK) + ")");
		check(says(stout, MINING).equals("100/1/1") && says(stout, SMITHING).equals("100/1/1"),
			"and boosts mining and smithing by 1");

		check(says(ItemStats.consume(ENERGY_POTION, all(99), bases, 95), ItemStats.RUN_ENERGY).equals("100/5/10"),
			"an energy potion at 95% energy: +5, to 100 (" + says(ItemStats.consume(ENERGY_POTION, all(99), bases, 95), ItemStats.RUN_ENERGY) + ")");
		check(says(ItemStats.consume(ENERGY_POTION, all(99), bases, 40), ItemStats.RUN_ENERGY).equals("50/10/10"),
			"at 40%: the whole +10");

		// the order: each step reads the level the last one left
		List<ItemStats.Change> order = ItemStats.run(ItemStats.parseSteps("B0,10,0;D0,0,50"), all(80), all(80), 100);
		check(says(order, ATTACK).equals("45/-35/-35"),
			"a boost then a half drain of one stat: 80 to 90, then half of 90 - not half of 80 (" + says(order, ATTACK) + ")");
		check(order != null && order.size() == 1, "...and one line for the stat, not two");

		ItemStats.Change capped = change(ItemStats.consume(SHARK, all(99), bases, 100), HITPOINTS);
		ItemStats.Change some = change(ItemStats.consume(SHARK, hurt(95), bases, 100), HITPOINTS);
		ItemStats.Change full = change(ItemStats.consume(SHARK, hurt(50), bases, 100), HITPOINTS);
		ItemStats.Change worse = change(zammy, HITPOINTS);
		check(ItemStats.positivity(capped) == ItemStats.BETTER_CAPPED && ItemStats.positivity(some) == ItemStats.BETTER_SOMECAPPED
			&& ItemStats.positivity(full) == ItemStats.BETTER_UNCAPPED && ItemStats.positivity(worse) == ItemStats.WORSE,
			"RuneLite's four colours: capped, partly capped, uncapped, worse");
		ItemStats.Change none = change(ItemStats.run(ItemStats.parseSteps("H3,0,0"), all(99), all(99), 100), HITPOINTS);
		check(ItemStats.positivity(none) == ItemStats.NO_CHANGE, "a heal of nothing is no change");
	}

	static int[] hurt(int hitpoints) {
		int[] out = all(99);
		out[HITPOINTS] = hitpoints;
		return out;
	}

	// ------------------------------------------------------------------ 3

	static void equipment() {
		int[] worn = nothingWorn();
		check(java.util.Arrays.equals(ItemStats.compared(RUNE_SCIMITAR, worn), ItemStats.bonuses(RUNE_SCIMITAR)),
			"with nothing worn, a scimitar compares as its own bonuses");
		worn[3] = WHIP;
		int[] vsWhip = ItemStats.compared(RUNE_SCIMITAR, worn);
		check(vsWhip != null && vsWhip[ItemStats.SLASH_ATTACK] == 45 - 82 && vsWhip[ItemStats.STAB_ATTACK] == 7
			&& vsWhip[ItemStats.STRENGTH] == 44 - 82, "against a whip: slash -37, stab +7, strength -38");
		worn[5] = RUNE_KITESHIELD;
		worn[4] = RUNE_PLATEBODY;
		int[] twoh = ItemStats.compared(DRAGON_2H, worn);
		check(twoh != null && twoh[ItemStats.SLASH_DEFENCE] == 0 - 48 && twoh[ItemStats.SLASH_ATTACK] == 92 - 82,
			"a two-handed sword is compared against the whip AND the shield it takes off (slash defence -48)");
		int[] wornTwoh = nothingWorn();
		wornTwoh[3] = DRAGON_2H;
		int[] shield = ItemStats.compared(RUNE_KITESHIELD, wornTwoh);
		check(shield != null && shield[ItemStats.SLASH_ATTACK] == -92 && shield[ItemStats.SLASH_DEFENCE] == 48,
			"and a shield over a two-handed sword is compared against the sword it takes off");
		int[] quiver = nothingWorn();
		quiver[13] = RUNE_ARROW;
		int[] more = ItemStats.compared(RUNE_ARROW, quiver);
		check(more != null && more[ItemStats.RANGED_STRENGTH] == 49,
			"more of the arrows already worn go on the stack, so they read as their own bonuses, not as nothing");
		check(ItemStats.compared(SHARK, worn) == null, "a shark has no bonuses to compare");
		check(ItemStats.conflicts(ItemStats.worn(RUNE_PLATEBODY), ItemStats.worn(RUNE_PLATEBODY))
			&& !ItemStats.conflicts(ItemStats.worn(RUNE_PLATEBODY), ItemStats.worn(RUNE_KITESHIELD)),
			"~wearpos_conflicts: a body takes off a body, not a shield");
	}

	// ------------------------------------------------------------------ 4

	static void box() {
		ItemStatsPlugin p = new ItemStatsPlugin();
		int[] worn = nothingWorn();
		worn[3] = WHIP;
		ItemStatsPlugin.Player at95 = who(hurt(95), all(99), 100, worn);
		List<ItemStatsPlugin.Line> shark = p.lines(ItemPricesPlugin.INVENTORY, SHARK, 1, at95);
		check(text(shark).equals("Hitpoints +4 (99)"), "a shark at 95: \"Hitpoints +4 (99)\" (" + text(shark) + ")");
		check(shark != null && shark.get(0).colour == 0x9CEE33, "in the partly-capped green");
		check(text(p.lines(ItemPricesPlugin.BANK, SHARK, 12, who(all(99), all(99), 100, worn))).equals("Hitpoints +0 (99)"),
			"in the bank, at full health: +0");
		check(p.lines(ItemPricesPlugin.BANK, SHARK, 0, at95) == null, "nothing for a bank placeholder");
		check(p.lines(9999, SHARK, 1, at95) == null, "nothing in a shop's stock or anywhere else Item prices shows nothing");
		check(ItemStatsPlugin.shownIn(ItemPricesPlugin.TRADE_SIDE) && ItemStatsPlugin.shownIn(ItemPricesPlugin.WORN),
			"the bag beside a trade and the worn tab are shown");
		List<ItemStatsPlugin.Line> brew = p.lines(ItemPricesPlugin.INVENTORY, SARADOMIN_BREW, 1, who(all(99), all(99), 100, worn));
		check(text(brew).equals("Hitpoints +16 (115) | Defence +21 (120) | Attack -11 (88) | Strength -11 (88) | Magic -11 (88) | Ranged -11 (88)"),
			"a brew: " + text(brew));
		check(brew != null && brew.get(0).colour == 0x33EE33 && brew.get(2).colour == 0xEE3333, "boosts in green, drains in red");
		check(text(p.lines(ItemPricesPlugin.INVENTORY, ENERGY_POTION, 1, who(all(99), all(99), 95, worn))).equals("Run energy +5% (100%)"),
			"an energy potion: \"Run energy +5% (100%)\"");

		p.theoretical = true;
		check(text(p.lines(ItemPricesPlugin.INVENTORY, SHARK, 1, at95)).equals("Hitpoints +4/+20 (99)"),
			"\"show the most it can do\": +4/+20");
		p.absolute = false;
		p.relative = false;
		check(text(p.lines(ItemPricesPlugin.INVENTORY, SHARK, 1, at95)).equals("Hitpoints +20"), "the most it can do alone: +20");
		p.theoretical = false;
		p.absolute = true;
		check(text(p.lines(ItemPricesPlugin.INVENTORY, SHARK, 1, at95)).equals("Hitpoints 99"), "the level after alone: 99");
		p.relative = true;
		p.colorBetterSomeCapped = "112233";
		check(p.lines(ItemPricesPlugin.INVENTORY, SHARK, 1, at95).get(0).colour == 0x112233, "a colour setting is the colour drawn");
		p.consumableStats = false;
		check(p.lines(ItemPricesPlugin.INVENTORY, SHARK, 1, at95) == null, "food changes off: nothing");
		p.consumableStats = true;

		List<ItemStatsPlugin.Line> scim = p.lines(ItemPricesPlugin.INVENTORY, RUNE_SCIMITAR, 1, at95);
		check(text(scim).equals("Melee strength: -38 | Attack bonus | Stab: +7 | Slash: -37 | Crush: -2 | Defence bonus | Slash: +1"),
			"a scimitar against a whip: " + text(scim));
		check(scim != null && scim.get(0).colour == 0xEE3333 && scim.get(1).colour == ItemStatsPlugin.HEADING
			&& scim.get(2).colour == 0x33EE33, "lower in red, higher in green, the headings in the game's orange");
		check(text(p.lines(ItemPricesPlugin.WORN, WHIP, 1, at95)).equals("Melee strength: +82 | Attack bonus | Slash: +82"),
			"hovering the whip you are wearing shows its own bonuses, not nothing");
		p.compareEquipped = false;
		check(text(p.lines(ItemPricesPlugin.INVENTORY, RUNE_SCIMITAR, 1, at95)).startsWith("Melee strength: +44"),
			"comparing off: the scimitar's own +44");
		p.compareEquipped = true;
		int[] same = nothingWorn();
		same[3] = RUNE_SCIMITAR;
		check(p.lines(ItemPricesPlugin.INVENTORY, RUNE_SCIMITAR, 1, who(all(99), all(99), 100, same)) == null,
			"a second scimitar while wearing one is a swap that changes nothing, so no box - the stack rule is for stacks");
		p.equipmentStats = false;
		check(p.lines(ItemPricesPlugin.INVENTORY, RUNE_SCIMITAR, 1, at95) == null, "equipment off: nothing");
	}

	// ------------------------------------------------------------------ 5

	static void placement() {
		int[] at = ItemStatsPlugin.place(50, 50, 80, 40, 190, 261, null);
		int[] prices = ItemPricesPlugin.place(50, 50, 80, 40, 190, 261);
		check(at[0] == prices[0] && at[1] == prices[1], "alone, the box goes where Item prices would put its own");
		int[] above = { 62, 66, 100, 30 };
		at = ItemStatsPlugin.place(50, 50, 80, 40, 190, 261, above);
		check(at[0] == 62 && at[1] == 66 + 30 + 2, "with a price box drawn, it goes under it, lined up on the left");
		above = new int[] { 62, 220, 100, 30 };
		at = ItemStatsPlugin.place(50, 210, 80, 40, 190, 261, above);
		check(at[1] + 40 <= 220, "with no room under it, above it instead");
		above = new int[] { 150, 66, 40, 30 };
		at = ItemStatsPlugin.place(140, 50, 80, 40, 190, 261, above);
		check(at[0] + 80 <= 190, "and never off the right edge");

		String prices2 = read(new File(System.getProperty("dp.root", "."), "src/main/java/jagex2/client/plugin/builtin/ItemPricesPlugin.java"));
		check(prices2 != null && prices2.indexOf("if (drawn != null && drawn[4] == this.layer) {\n\t\t\t\tdrawn = null;") >= 0,
			"Item prices clears its box's record at the start of each pass, so a stale box is never stacked under");
		check(prices2 != null && prices2.indexOf("drawn = new int[] { box[0], box[1], box[2], box[3], this.layer };") >= 0,
			"...and records the one it draws");
		check(prices2 != null && prices2.indexOf("this.shown = null;\n\t\tdrawn = null;") >= 0, "...and forgets it when turned off");
		ItemStatsPlugin p = new ItemStatsPlugin();
		check(p.new Box(jagex2.client.plugin.Overlay.LAYER_SIDEBAR).priority() > 100, "it is drawn after Item prices' box (priority 100)");
	}

	// ------------------------------------------------------------------ 6

	static void client() {
		String root = System.getProperty("dp.root", ".");
		String manager = read(new File(root, "src/main/java/jagex2/client/plugin/PluginManager.java"));
		check(manager != null && manager.indexOf("\"jagex2.client.plugin.builtin.ItemStatsPlugin\"") >= 0, "the plugin is in the built-in list");
		String ctx = read(new File(root, "src/main/java/jagex2/client/plugin/PluginContext.java"));
		check(ctx != null && ctx.indexOf("public int getRunEnergy() {\n\t\treturn this.client.runenergy;") >= 0,
			"ctx.getRunEnergy reads what UPDATE_RUNENERGY wrote");
		String client = read(new File(root, "src/main/java/jagex2/client/Client.java"));
		check(client != null && client.indexOf("// UPDATE_RUNENERGY") >= 0 && client.indexOf("this.runenergy = this.in.g1();") >= 0,
			"...which is the whole percent the server sends");
		String plugin = read(new File(root, "src/main/java/jagex2/client/plugin/builtin/ItemStatsPlugin.java"));
		String lower = plugin == null ? "" : plugin.toLowerCase();
		int at = lower.indexOf("@configitem");
		boolean clean = true;
		while (at >= 0) {
			int end = lower.indexOf(")\n", at);
			String item = lower.substring(at, end < 0 ? lower.length() : end);
			clean &= item.indexOf(" bot") < 0 && item.indexOf(" sim") < 0 && item.indexOf(" ai ") < 0 && item.indexOf("automat") < 0;
			at = lower.indexOf("@configitem", at + 1);
		}
		check(plugin != null && clean, "the settings a player reads say nothing about automation");
	}

	// ------------------------------------------------------------------ 7

	static void content() {
		String root = System.getProperty("dp.root", ".");
		File content = new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
		if (!content.isDirectory()) {
			skip("no content repo at " + content + ", so the table cannot be checked against it");
		} else {
			try {
				ProcessBuilder pb = new ProcessBuilder(System.getProperty("dp.python", "python3"),
					"tools/itemstats/make_itemstats.py", "--check", "--content", content.getAbsolutePath());
				pb.directory(new File(root));
				pb.redirectErrorStream(true);
				Process p = pb.start();
				java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
				byte[] buf = new byte[4096];
				int n;
				java.io.InputStream in = p.getInputStream();
				while ((n = in.read(buf)) > 0) {
					out.write(buf, 0, n);
				}
				int code = p.waitFor();
				check(code == 0, "ItemStatTable is up to date with the content (" + new String(out.toByteArray(), "UTF-8").trim() + ")");
			} catch (Throwable error) {
				check(false, "the generator ran (" + error + ")");
			}
			String apply = read(new File(content, "scripts/player/scripts/consumption/effects/scripts/consume_effects.rs2"));
			if (apply == null) {
				check(false, "consume_effects.rs2 is where ~consume_effect_stats was");
			} else {
				check(apply.indexOf("if ($constant < 0 | $percent < 0) {") >= 0,
					"the content still makes any negative stat_change a decrease, which the D and X steps assume");
				check(apply.indexOf("def_int $damage = calc(scale(abs($percent), 100, stat(hitpoints)) + abs($constant));") >= 0,
					"...a hitpoints one still damage off the current hitpoints");
				int changes = apply.indexOf("consume_table:stat_change, $i);");
				int heals = apply.indexOf("stat_heal(db_getfield($effect_data, consume_table:stat_heal, $i));");
				int energy = apply.indexOf("healenergy(db_getfield($effect_data, consume_table:healenergy, 0));");
				check(changes >= 0 && heals > changes && energy > heals,
					"...and the steps still run changes, then heals, then energy");
			}
		}
		File engine = new File(System.getProperty("dp.engine", "../Engine-TS"));
		String ops = read(new File(engine, "src/engine/script/handlers/PlayerOps.ts"));
		if (ops == null) {
			skip("no Engine-TS beside this one, so the formulas cannot be checked against it");
		} else {
			check(ops.indexOf("const boost = (constant + (base * percent) / 100) | 0;") >= 0
				&& ops.indexOf("const boosted = Math.max(Math.min(current + boost, base + boost), current);") >= 0,
				"the engine's stat_boost is still the one ItemStats copies");
			check(ops.indexOf("const subbed = current - ((constant + (current * percent) / 100) | 0);") >= 0,
				"its stat_drain too, off the current level");
			check(ops.indexOf("const healed = current + ((constant + (base * percent) / 100) | 0);") >= 0
				&& ops.indexOf("player.levels[stat] = Math.max(Math.min(healed, base), current);") >= 0,
				"and its stat_heal, capped at the base");
			check(ops.indexOf("player.runenergy = Math.min(Math.max(player.runenergy + amount, 0), 10000);") >= 0,
				"and healenergy, in hundredths up to 10000");
		}
		String objType = read(new File(engine, "src/cache/config/ObjType.ts"));
		if (objType == null) {
			skip("no Engine-TS ObjType.ts, so the wearpos numbers cannot be checked");
		} else {
			String[] names = { "hat", "back", "front", "righthand", "torso", "lefthand", "arms", "legs", "head", "hands", "feet", "jaw", "ring", "quiver" };
			boolean same = true;
			for (int i = 0; i < names.length; i++) {
				same &= objType.replaceAll("\\s+", " ").indexOf("case '" + names[i] + "': return " + i + ";") >= 0;
			}
			check(same, "the engine still numbers the fourteen wearpos names as the generator does");
		}
	}

	static String read(File file) {
		try {
			return new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8").replace("\r\n", "\n");
		} catch (Exception missing) {
			return null;
		}
	}
}
