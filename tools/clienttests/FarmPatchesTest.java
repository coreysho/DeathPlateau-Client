/*
 * Headless test for the farming page.
 *
 * WHAT THIS GUARDS. The client has every patch's picture and no clock: the appearance varp
 * transmits, farming_time_N does not. So the page says two kinds of thing, and they have
 * completely different standing. READY and DISEASED are read out of the cache's own multiloc
 * table and are exact. The minutes are WATCHED - the engine advances a patch at most once a
 * minute while you are online, so a cadence is measured by seeing it happen twice - and are an
 * estimate until then.
 *
 * The failure that matters is the page promising more than it knows. An interval measured from
 * the login that first saw a patch is not a cadence, it is how long ago you logged in; counting
 * the first sight of a patch as a change makes the page announce that all 32 just grew. Both
 * produce a confident number that a player plans a trip around, and neither throws.
 *
 * So the rules are a model with no client in it and are tested as arithmetic, the classifiers
 * are pure functions, and the patch table is checked against the cache ids it was derived from.
 */
package jagex2.client.plugin.builtin;

public class FarmPatchesTest {

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	public static void main(String[] args) {
		System.out.println("1. seeing a patch change");
		observeTests();
		System.out.println();
		System.out.println("2. a cadence has to be measured, not assumed");
		cadenceTests();
		System.out.println();
		System.out.println("3. spans a sidebar row has space for");
		spanTests();
		System.out.println();
		System.out.println("4. what the cache says a patch is doing");
		classifyTests();
		System.out.println();
		System.out.println("5. the order the page puts them in");
		orderTests();
		System.out.println();
		System.out.println("6. the patch table");
		tableTests();
		System.out.println();
		System.out.println("6b. the countdown the server works out");
		serverTests();
		System.out.println();
		System.out.println("6c. the crop's own picture, and the bar under the row");
		pictureTests();
		System.out.println();
		System.out.println("6d. the strip of tabs, and what each one shows");
		tabTests();
		System.out.println();
		System.out.println("6e. Fossil Island's rows, and its bird houses");
		fossilTests();
		System.out.println();
		System.out.println("7. the line the page is drawn on");
		sourceTests();

		System.out.println();
		if (fails == 0) {
			System.out.println("all checks passed");
		} else {
			System.out.println(fails + " CHECK(S) FAILED");
		}
		System.exit(fails == 0 ? 0 : 1);
	}

	// ------------------------------------------------------------------ 1. observing

	static void observeTests() {
		FarmPatches p = new FarmPatches(4);
		check(p.size() == 4, "it holds the patches it was made for");
		check(p.stateOf(0) == FarmPatches.UNSEEN, "a patch starts unseen");

		// THE FIRST SIGHT IS NOT A CHANGE. Logging in sets all 32 at once, and counting those
		// would have the page announce that every patch just grew.
		check(!p.observe(0, 23, 100), "the first sight of a patch is not a change");
		check(p.stateOf(0) == 23, "...but it is remembered");
		check(p.changes(0) == 0, "...and counts as no changes");

		check(!p.observe(0, 23, 101), "seeing the same thing again is not a change");
		check(p.observe(0, 24, 102), "a different state is");
		check(p.stateOf(0) == 24 && p.changes(0) == 1, "...and is remembered and counted");

		check(p.sinceChange(0, 107) == 5, "it knows how long ago that was");
		check(p.sinceChange(0, 102) == 0, "...which is 0 at the moment it happened");
		check(p.sinceChange(0, 90) == 0, "...and never negative, whatever the clock does");
		check(p.sinceChange(1, 107) == 0, "a patch never seen has no elapsed time");

		// Out of range must answer rather than throw: this is called per patch per tick.
		check(p.stateOf(-1) == FarmPatches.UNSEEN && p.stateOf(99) == FarmPatches.UNSEEN,
			"a patch out of range is simply unseen");
		check(!p.observe(-1, 1, 1) && !p.observe(99, 1, 1), "...and cannot be observed");
	}

	// ------------------------------------------------------------------ 2. the cadence

	static void cadenceTests() {
		FarmPatches p = new FarmPatches(2);
		p.observe(0, 10, 0);                 // first sight, at minute 0
		check(!p.isEstimateReady(0), "nothing is estimated off a first sight");
		check(p.untilNext(0, 0) == -1, "...and no next time is offered");

		p.observe(0, 11, 40);                // first change
		check(!p.isEstimateReady(0),
			"ONE change is still not a cadence - that interval is just when you logged in");
		check(p.untilNext(0, 40) == -1, "...so still no next time");

		p.observe(0, 12, 80);                // second change, 40 minutes later
		check(p.isEstimateReady(0), "two changes give a cadence");
		check(p.intervalOf(0) == 40, "...of the gap between them");
		check(p.untilNext(0, 80) == 40, "...and the next one is due a cadence later");
		check(p.untilNext(0, 100) == 20, "...counting down as time passes");
		check(p.untilNext(0, 130) == 0, "...and resting at 0 once it is overdue rather than going negative");

		// A changed cadence is followed, not averaged: a crop that moves to a different stage
		// length should not be reported as the average of the two.
		p.observe(0, 13, 100);
		check(p.intervalOf(0) == 20, "a new interval replaces the old one rather than averaging");

		// TWO CHANGES IN ONE MINUTE give an interval of zero, which is not a cadence: offered as
		// one it says "due now", for ever, on a patch that is quietly still growing.
		FarmPatches fast = new FarmPatches(1);
		fast.observe(0, 1, 500);
		fast.observe(0, 2, 500);
		fast.observe(0, 3, 500);
		check(fast.changes(0) == 2, "two changes inside one minute are still two changes");
		check(!fast.isEstimateReady(0), "...but an interval of zero minutes is not a cadence");
		check(fast.untilNext(0, 500) == -1, "...so no next time is offered off it");

		p.reset();
		check(p.stateOf(0) == FarmPatches.UNSEEN && !p.isEstimateReady(0) && p.changes(0) == 0,
			"and a reset forgets all of it");
	}

	// ------------------------------------------------------------------ 3. spans

	static void spanTests() {
		check("0m".equals(FarmPatches.span(0)), "no time at all is 0m");
		check("59m".equals(FarmPatches.span(59)), "under an hour is minutes");
		check("1h".equals(FarmPatches.span(60)), "a round hour has no minutes on it");
		check("1h 12m".equals(FarmPatches.span(72)), "and an unround one does");
		check("23h 59m".equals(FarmPatches.span(1439)), "up to a day");
		check("1d".equals(FarmPatches.span(1440)), "a round day has no hours on it");
		check("2d 3h".equals(FarmPatches.span(3060)), "and an unround one does");
		check("".equals(FarmPatches.span(-1)), "and a negative span is no span at all");
	}

	// ------------------------------------------------------------------ 4. classifying

	static void classifyTests() {
		// READY IS THE CACHE'S OWN OPTION, not a counted growth stage. The cache is what the
		// game goes by, so a patch that offers Harvest can be harvested by definition.
		check(FarmPatchesPlugin.isReady("Harvest", "Inspect", "Guide"), "a form offering Harvest is ready");
		check(FarmPatchesPlugin.isReady("Inspect", "Harvest", ""), "...in whichever slot it sits");
		check(FarmPatchesPlugin.isReady("Pick", "Inspect", ""), "a bush offers Pick instead, and counts");
		check(!FarmPatchesPlugin.isReady("Inspect", "Guide", "Rake"), "and a growing one is not ready");
		check(!FarmPatchesPlugin.isReady("", "", ""), "nor is one with no options at all");
		check(FarmPatchesPlugin.isReady("harvest", "", ""), "the option is matched whatever its case");

		check(FarmPatchesPlugin.isSick("Diseased Belladonna"), "a diseased form says so in its name");
		check(FarmPatchesPlugin.isSick("Dead potato plant"), "...and so does a dead one");
		check(!FarmPatchesPlugin.isSick("Potato plant"), "and a healthy one does not");
		check(!FarmPatchesPlugin.isSick(null), "nor does a form with no name at all");

		check(FarmPatchesPlugin.isEmpty("Herb patch"), "a bare patch is empty");
		check(FarmPatchesPlugin.isEmpty("Weeds"), "...and so are weeds");
		check(FarmPatchesPlugin.isEmpty(""), "...and so is nothing");
		check(!FarmPatchesPlugin.isEmpty("Potato plant"), "but a crop is not");
		check(!FarmPatchesPlugin.isEmpty("Guam"), "...whatever it is called");
	}

	// ------------------------------------------------------------------ 5. the order

	static void orderTests() {
		// Diseased first, because it is the one thing a player has to act on before it dies;
		// then ready; then growing; then empty.
		check(FarmPatchesPlugin.rank(false, true, false) < FarmPatchesPlugin.rank(true, false, false),
			"diseased sorts above ready");
		check(FarmPatchesPlugin.rank(true, false, false) < FarmPatchesPlugin.rank(false, false, false),
			"ready sorts above growing");
		check(FarmPatchesPlugin.rank(false, false, false) < FarmPatchesPlugin.rank(false, false, true),
			"growing sorts above empty");
		// A diseased patch that also offers Harvest is still diseased: it is the thing to do.
		check(FarmPatchesPlugin.rank(true, true, false) == FarmPatchesPlugin.rank(false, true, false),
			"and diseased wins over ready when a form is both");
	}

	// ------------------------------------------------------------------ 6. the table

	static void tableTests() {
		int[] varbits = FarmPatchesPlugin.PATCH_VARBIT;
		String[] names = FarmPatchesPlugin.PATCH_NAME;
		check(varbits.length == names.length,
			"every patch has a name (" + varbits.length + " varbits, " + names.length + " names)");
		check(varbits.length == 37, "and there are 37 of them: 32, and Fossil Island's five");

		// A DUPLICATE WOULD BE INVISIBLE: two rows reading the same patch, both plausible.
		int dupes = 0;
		for (int i = 0; i < varbits.length; i++) {
			for (int j = i + 1; j < varbits.length; j++) {
				if (varbits[i] == varbits[j]) {
					dupes++;
				}
			}
		}
		check(dupes == 0, "no two patches read the same varbit");
		int sameName = 0;
		for (int i = 0; i < names.length; i++) {
			for (int j = i + 1; j < names.length; j++) {
				if (names[i].equals(names[j])) {
					sameName++;
				}
			}
		}
		check(sameName == 0, "and no two are called the same thing");

		// THE IDS THEMSELVES, pinned. They were derived by crossing the content's
		// farming_state.rs2 accessor with the cache's varbit table, and a wrong one reads a
		// different patch - or somebody else's varbit entirely - with no symptom but a row that
		// never changes. Written out here so the derivation cannot quietly drift.
		check(varbits[0] == 708 && varbits[7] == 715, "allotments 1-8 are varbits 708-715");
		check(varbits[8] == 780 && varbits[11] == 783, "herbs 1-4 are 780-783");
		check(varbits[12] == 716 && varbits[15] == 719, "hops 1-4 are 716-719");
		check(varbits[16] == 728 && varbits[19] == 731, "flowers 1-4 are 728-731");
		check(varbits[20] == 732 && varbits[23] == 735, "bushes 1-4 are 732-735");
		check(varbits[24] == 700 && varbits[27] == 703, "trees 1-4 are 700-703");
		check(varbits[28] == 704 && varbits[31] == 707, "fruit trees 1-4 are 704-707");
		check(names[8].indexOf("Herb") == 0, "and the names line up with them");
		check(varbits[32] == 3722 && varbits[33] == 3720 && varbits[34] == 3721, "hardwood east, middle and west are 3722, 3720 and 3721");
		check(varbits[35] == 3513 && varbits[36] == 3514, "seaweed north and south are 3513 and 3514");
	}

	// ------------------------------------------------------------------ 6b. the real countdown

	/**
	 * The content's varp ids for the countdown, written down here as well as in the plugin.
	 *
	 * A SECOND COPY ON PURPOSE, as with the window and the inventory component: a test that
	 * reads the number it is checking cannot disagree with it. These are fixed assignments in
	 * the content's pack/varp.pack (1957=farming_due_0 ... 1996=farming_world_minute), not an
	 * order things happen to be packed in, so they move only when somebody edits that file -
	 * and when they do, this is what says so.
	 */
	static final int DUE_FIRST = 1957;
	static final int CLOCK = 1996;

	static void serverTests() {
		check(FarmPatchesPlugin.DUE_VARP_FIRST == DUE_FIRST,
			"farming_due_0 is varp " + DUE_FIRST + " (the plugin says "
				+ FarmPatchesPlugin.DUE_VARP_FIRST + ")");
		check(FarmPatchesPlugin.WORLD_MINUTE_VARP == CLOCK,
			"farming_world_minute is varp " + CLOCK + " (the plugin says "
				+ FarmPatchesPlugin.WORLD_MINUTE_VARP + ")");
		// The due varps run 1957..1995 for the content's 39 patches, so the clock must sit past
		// them: at 1995 or below it would BE one of them and every countdown would read nonsense.
		check(FarmPatchesPlugin.WORLD_MINUTE_VARP >= FarmPatchesPlugin.DUE_VARP_FIRST + 39,
			"...and the clock sits past the whole run of due varps, not inside it");

		// The content numbers its patches differently from the order this page lists them in,
		// so the mapping is the thing that can be silently wrong: a row reading another patch's
		// countdown is a plausible number against the wrong name.
		int[] index = FarmPatchesPlugin.PATCH_INDEX;
		check(index.length == 32 && index.length + FarmPatchesPlugin.DUE_VARP_LATER.length == FarmPatchesPlugin.PATCH_VARBIT.length,
			"every row has a content patch index, or a due varp of its own");
		int dupes = 0;
		int outOfRange = 0;
		for (int i = 0; i < index.length; i++) {
			if (index[i] < 0 || index[i] > 31) {
				outOfRange++;
			}
			for (int j = i + 1; j < index.length; j++) {
				if (index[i] == index[j]) {
					dupes++;
				}
			}
		}
		check(dupes == 0, "no two rows read the same patch's countdown");
		check(outOfRange == 0, "and every one is a real patch (0-31)");
		// The two orders really are different, which is the whole reason the mapping exists -
		// a mapping that is just 0,1,2,3... would mean somebody had dropped it.
		check(index[8] == 16, "herbs are listed second here and numbered 16-19 by the content");
		check(index[12] == 8, "...with hops the other way round");

		// The subtraction, and the three silences it folds together.
		check(FarmPatchesPlugin.minutesLeft(100, 128) == 28, "a due minute 28 past now is 28 minutes");
		check(FarmPatchesPlugin.minutesLeft(100, 100) == 0, "...and one at now is due now");
		check(FarmPatchesPlugin.minutesLeft(100, 95) == 0,
			"one already past does not go negative, which happens between falling due and the tick");
		check(FarmPatchesPlugin.minutesLeft(100, 0) == -1,
			"a patch with nothing coming is no answer, not a countdown of zero");
		check(FarmPatchesPlugin.minutesLeft(0, 128) == -1,
			"and a server that sends no clock is no answer either, not nine hundred thousand minutes");
		check(FarmPatchesPlugin.minutesLeft(0, 0) == -1, "...as is a server that sends neither");
		check(FarmPatchesPlugin.minutesLeft(-5, 128) == -1 && FarmPatchesPlugin.minutesLeft(100, -5) == -1,
			"nor does a negative either side read as a time");
		// A real pair, from the sim: world minute 959310, a potato due ten minutes on.
		check(FarmPatchesPlugin.minutesLeft(959310, 959320) == 10, "and a real pair reads plainly");
	}

	// ------------------------------------------------------------------ 6c. picture and bar

	static void pictureTests() {
		// THE NAME AS IT STANDS COMES FIRST, because some of the cache's patch names ARE item
		// names and anything clever would spoil them.
		String[] seed = FarmPatchesPlugin.cropItemNames("Potato seed");
        check(seed.length >= 1 && "Potato seed".equals(seed[0]),
			"a seedling is tried as itself first - Potato seed is a real item");
		String[] sapling = FarmPatchesPlugin.cropItemNames("Oak sapling");
		check("Oak sapling".equals(sapling[0]), "...and so is an Oak sapling");

		// And then with the words the patch adds taken off.
		String[] plant = FarmPatchesPlugin.cropItemNames("Potato plant");
		check(plant.length == 2 && "Potato".equals(plant[1]),
			"a growing crop falls back to the item it grows");
		String[] sick = FarmPatchesPlugin.cropItemNames("Diseased Belladonna");
		check(sick.length == 2 && "Belladonna".equals(sick[1]), "a diseased one drops the Diseased");
		String[] dead = FarmPatchesPlugin.cropItemNames("Dead potato plant");
		check(dead.length == 2 && "Potato".equals(dead[1]),
			"and a dead one drops both ends, and recapitalises what the cache lower-cased");
		String[] plain = FarmPatchesPlugin.cropItemNames("Watermelon");
		check(plain.length == 1, "a name that needs nothing taken off is tried once");
		check(FarmPatchesPlugin.cropItemNames("").length == 0, "and an empty name is not tried at all");
		check(FarmPatchesPlugin.cropItemNames(null).length == 0, "nor a missing one");

		// THE BAR. Between the minute the patch last changed and the minute it next advances.
		check(FarmPatchesPlugin.growthPercent(100, 140, 100) == 0, "a stage just begun is at 0");
		check(FarmPatchesPlugin.growthPercent(100, 140, 120) == 50, "...halfway at halfway");
		check(FarmPatchesPlugin.growthPercent(100, 140, 139) == 97, "...and nearly there near the end");
		check(FarmPatchesPlugin.growthPercent(100, 140, 140) == 100, "a stage that is up reads full");
		check(FarmPatchesPlugin.growthPercent(100, 140, 900) == 100,
			"...and stays full rather than running past 100 when the tick is late");
		check(FarmPatchesPlugin.growthPercent(100, 100, 100) == -1,
			"no span to measure is no bar, rather than a bar at 0");
		check(FarmPatchesPlugin.growthPercent(100, 90, 95) == -1, "nor is a due time already behind");
		check(FarmPatchesPlugin.growthPercent(100, 140, 50) == -1, "nor a clock before the change");
	}

	// ------------------------------------------------------------------ 6d. the tabs

	static void tabTests() {
		check(FarmPatchesPlugin.FAMILY_NAME.length == FarmPatchesPlugin.FAMILY_ITEM.length,
			"every family has pictures to try (" + FarmPatchesPlugin.FAMILY_NAME.length + ")");
		check("All".equals(FarmPatchesPlugin.FAMILY_NAME[0]),
			"the first tab is everything, so the page opens as it did before tabs existed");

		// THE FAMILY OF EVERY ROW, against the order PATCH_VARBIT is written in. This is the
		// one thing here that can be wrong and still look right: a row under the wrong tab is
		// a real patch with a real crop, filed one family along, and the page looks fine.
		int[] expect = new int[32];
		for (int i = 0; i < 8; i++) {
			expect[i] = 1;                    // allotments
		}
		for (int i = 8; i < 32; i++) {
			expect[i] = 2 + (i - 8) / 4;      // herbs, hops, flowers, bushes, trees, fruit
		}
		int wrong = 0;
		for (int i = 0; i < 32; i++) {
			if (FarmPatchesPlugin.familyOf(i) != expect[i]) {
				wrong++;
			}
		}
		check(wrong == 0, "every one of the 32 rows is filed under the right family");
		// And the families line up with the names, which is the half a loop cannot check.
		check(FarmPatchesPlugin.familyOf(0) == 1 && "Allotment".equals(FarmPatchesPlugin.FAMILY_NAME[1]),
			"row 0 is an allotment, and tab 1 is called Allotment");
		check(FarmPatchesPlugin.familyOf(8) == 2 && "Herb".equals(FarmPatchesPlugin.FAMILY_NAME[2]),
			"row 8 is a herb patch, and tab 2 is called Herb");
		check(FarmPatchesPlugin.familyOf(28) == 7 && "Fruit tree".equals(FarmPatchesPlugin.FAMILY_NAME[7]),
			"row 28 is a fruit tree, and tab 7 is called Fruit tree");
		check(FarmPatchesPlugin.familyOf(-1) == -1 && FarmPatchesPlugin.familyOf(99) == -1,
			"and a row that is not there belongs to no family");

		// What each tab shows.
		check(FarmPatchesPlugin.inTab(0, 0) && FarmPatchesPlugin.inTab(31, 0),
			"the All tab shows every patch");
		check(FarmPatchesPlugin.inTab(8, 2) && !FarmPatchesPlugin.inTab(0, 2),
			"the herb tab shows herbs and not allotments");
		check(!FarmPatchesPlugin.inTab(8, 1) && FarmPatchesPlugin.inTab(0, 1),
			"...and the allotment tab the other way round");
		check(FarmPatchesPlugin.inTab(5, -1),
			"a page with no tab chosen yet shows everything rather than nothing");

		// The fallback for a family whose picture the cache has not got is PanelPage's, and is
		// checked in IconsTest, which lives in that package.
	}

	// ------------------------------------------------------------------ 6e. Fossil Island

	static void fossilTests() {
		String[] names = FarmPatchesPlugin.FAMILY_NAME;
		int[] family = { 8, 8, 8, 9, 9, 10, 10, 10, 10 };
		boolean right = true;
		for (int i = 0; i < family.length; i++) {
			right &= FarmPatchesPlugin.familyOf(32 + i) == family[i];
		}
		check(right && "Hardwood".equals(names[8]) && "Seaweed".equals(names[9]) && "Bird house".equals(names[10]),
			"three hardwoods, two seaweeds and four bird houses, each on its own tab");
		check(FarmPatchesPlugin.ROWS == 41 && FarmPatchesPlugin.familyOf(41) == -1, "and there is no row past them");

		// Their due varps are not in the run the first thirty-two are in.
		check(FarmPatchesPlugin.dueVarp(0) == 1957 && FarmPatchesPlugin.dueVarp(8) == 1957 + 16, "the old rows' due minutes are where they were");
		int[] due = { 3509, 3503, 3506, 3380, 3383 };
		for (int i = 0; i < due.length; i++) {
			check(FarmPatchesPlugin.dueVarp(32 + i) == due[i], FarmPatchesPlugin.PATCH_NAME[32 + i] + "'s due minute is varp " + due[i]);
		}

		BirdHouses b = new BirdHouses();
		check("Empty".equals(b.status(0, 100)) && "No bird house".equals(b.houseName(0)) && b.houseObj(0) == -1 && b.progress(0, 100) == -1,
			"bare stones: empty, no picture and no bar");
		b.observe(0, 1, 100);
		check("Built".equals(b.status(0, 100)) && "Bird House".equals(b.houseName(0)) && b.progress(0, 100) == -1 && !b.isWaiting(),
			"a house with no seed in it: built, and nothing to wait for");
		check(b.observe(0, 2, 200), "seed going in is news");
		check(!b.observe(0, 2, 230), "...and the same again a while later is not");
		check(b.minutesLeft(0, 200) == 50 && b.minutesLeft(0, 230) == 20 && b.progress(0, 230) == 60 && b.isWaiting(), "fifty minutes from the seed: 20 left after 30, 60% of the way");
		check("Done in 20m".equals(b.status(0, 230)), "said as RuneLite says it (" + b.status(0, 230) + ")");
		check(b.minutesLeft(0, 900) == 1 && !b.isDone(0), "past fifty minutes and the server has not said full: one more, never done on this clock's word");
		check(b.minutesLeft(0, 100) == 50, "a clock put back never makes it longer than fifty");
		b.observe(1, 8, 200);
		check("Willow Bird House".equals(b.houseName(1)) && b.houseObj(1) == 14364, "state 8 is a seeded willow house");
		b.observe(0, 3, 250);
		check("Done".equals(b.status(0, 250)) && b.progress(0, 250) == 100 && !b.becameReady(true), "one full and one still filling: not ready yet");
		b.observe(1, 9, 260);
		check(b.becameReady(true) && !b.becameReady(false), "both full: ready, and only the once");
		BirdHouses emptied = new BirdHouses();
		check(!emptied.becameReady(true), "four spaces emptied while filling is nothing to dismantle");
		b.observe(2, 24, 300);
		check("Magic Bird House".equals(b.houseName(2)) && b.isDone(2) && BirdHouses.stateOf(25) == -1, "24 is a full magic house, the last there is");

		BirdHouses saved = new BirdHouses();
		saved.observe(3, 5, 1234);
		BirdHouses back = new BirdHouses();
		back.load(saved.save());
		check(back.valueOf(3) == 5 && back.minutesLeft(3, 1244) == 40 && !back.observe(3, 5, 1300), "what was seeded is remembered past a restart, and counted from then");
		back.load("5:12\n5:x\nrubbish");
		check(back.valueOf(0) == 5 && back.valueOf(1) == 0 && back.valueOf(2) == 0 && back.valueOf(3) == 0, "a damaged file loses its own lines and no more");
		check(!FarmPatchesPlugin.birdHouseFile("Some One").equals(FarmPatchesPlugin.birdHouseFile("Another"))
			&& FarmPatchesPlugin.birdHouseFile("Some One").startsWith("birdhouses-"), "and each character has their own");
		check(!new FarmPatchesPlugin().birdHouseNotification, "the notice about them is off until asked for, as in RuneLite");
	}

	// ------------------------------------------------------------------ 7. the line

	static void sourceTests() {
		String src = read("src/main/java/jagex2/client/plugin/builtin/FarmPatchesPlugin.java");
		check(src.length() > 0, "the plugin's source is where the test expects it");

		// AN ESTIMATE MUST SAY SO. The whole standing of this page is that the exact parts are
		// exact; a minute printed as fact that was inferred from two observations undoes that.
		// The METHOD, at one tab, not the one-line forwarder inside the anonymous ConfigList at
		// four. The first version of this matched the forwarder and read the wrong block.
		int detail = src.indexOf("\n\tString detail(int index) {");
		String body = detail < 0 ? "" : src.substring(detail, src.indexOf("\n\t}", detail));
		check(body.indexOf("isEstimateReady") >= 0,
			"a next time is only offered when a cadence has been measured");
		check(body.indexOf("estimated") >= 0, "...and is labelled as an estimate when it is");

		// THE ORDER OF THE THREE ANSWERS. The server's figure is exact and the measured one is
		// not, so the exact one has to be asked for first - the other way round, a page on a
		// world that sends real countdowns would show estimates instead and nobody would know.
		int server = body.indexOf("serverMinutesLeft");
		int guess = body.indexOf("isEstimateReady");
		check(server >= 0, "the server's own figure is asked for");
		check(server < guess, "...before the one this measured for itself, or the exact one is wasted");
		check(body.indexOf("next in ") >= 0, "and the exact one is not labelled an estimate");

		// The scan is spread, or it is a visible hitch on login.
		check(src.indexOf("SCAN_PER_TICK") >= 0, "the loc scan is done a slice at a time");

		// And the page reads, as every page here does.
		check(src.indexOf("setVarp") < 0 && src.indexOf("consume()") < 0,
			"the page changes nothing and consumes nothing");
	}

	/** A source file, for the checks that are about what the source says. */
	static String read(String path) {
		try {
			byte[] bytes = java.nio.file.Files.readAllBytes(
				java.nio.file.Paths.get(System.getProperty("dp.root", "."), path));
			return new String(bytes, "UTF-8");
		} catch (Throwable missing) {
			return "";
		}
	}
}
