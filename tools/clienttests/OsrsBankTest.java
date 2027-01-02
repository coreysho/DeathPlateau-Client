/*
 * The OSRS bank, phase 3: the client half (jagex2.client.BankOsrs, Client, Component's cell map).
 *
 * WHAT THIS GUARDS. Phase 2 put Old School's bank on the server and wrote down what a newer client
 * has to draw and send (the content's bank.constant, "THE DRAG-MODE TABLE"). Every gesture rides
 * INV_BUTTOND's mode byte, so a client that sends the wrong byte does something else to the
 * player's bank - reorders the wrong tab, empties one, withdraws the wrong amount - and nothing
 * on screen says which number went. And a merged client is a release to every player, against a
 * live server that has none of this, so with varp 2567 off it must do exactly what it did before.
 *
 *   1. the drag-mode table: every mode the client can send, and that no two meanings share a byte
 *   2. against the content: the ids, the clientcodes and bank.rs2's own dispatch, mode by mode
 *   3. the full menus, the tab menus, the drops and the drags, in a real Client, on and off
 *   4. the All view, main tab first: random layouts, every slot clicked, the tab views unchanged
 *   5. through the packet loop: the order the server sends things in, and a stale switch
 *
 *   python3 tools/clienttests/run_osrsbanktest.py
 */
package jagex2.client;

import java.io.File;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jagex2.config.Component;
import jagex2.config.ObjType;
import jagex2.config.VarpType;
import jagex2.dash3d.ClientPlayer;
import jagex2.io.ClientStream;
import jagex2.io.Isaac;
import jagex2.io.Packet;
import jagex2.io.Protocol;

public class OsrsBankTest {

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

	public static void main(String[] args) throws Exception {
		System.out.println("1. the drag-mode table");
		table();
		System.out.println();
		System.out.println("2. against the content");
		againstContent();
		System.out.println();
		System.out.println("3. menus, drops and drags in a client");
		inAClient();
		System.out.println();
		System.out.println("4. the All view, main tab first");
		allView();
		System.out.println();
		System.out.println("5. through the packet loop");
		packets();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		System.exit(0);
	}

	// ------------------------------------------------------------------ 1

	// What each byte means, by the table in bank.constant. The client's half is computed from the
	// client's own functions and constants; section 2 holds the content to the same table.
	static final String ORDINARY = "slot onto slot";
	static final String DROP_TAB = "dropped on a tab";
	static final String COLLAPSE = "collapse a tab";
	static final String RELEASE = "release placeholders";
	static final String SWAP = "tab onto tab (1..8)";
	static final String TAB9_ONTO = "tab 9 onto a tab";
	static final String ONTO_TAB9 = "a tab onto tab 9";
	static final String APPEND = "dropped on a tab's padding";
	static final String INCIN = "dropped on the incinerator";
	static final String FULLOP = "full menu entry";
	static final String CHARGES = "Configure-Charges";
	static final String POUCH = "a rune pouch's option";

	/** Every byte the client can send, with its meaning and its argument (a tab, a pair, an entry). */
	static Map<Integer, String[]> clientModes() {
		Map<Integer, String[]> m = new LinkedHashMap<Integer, String[]>();
		put(m, 0, ORDINARY, "swap");
		put(m, 1, ORDINARY, "insert");
		for (int k = 0; k <= BankOsrs.TABS; k++) {
			put(m, BankOsrs.MODE_DROP_TAB + k, DROP_TAB, "" + k);
		}
		for (int k = 1; k <= BankOsrs.TABS; k++) {
			put(m, BankOsrs.MODE_COLLAPSE + k, COLLAPSE, "" + k);
		}
		for (int k = 0; k <= BankOsrs.TABS; k++) {
			put(m, BankOsrs.MODE_RELEASE + k, RELEASE, "" + k);
		}
		for (int a = 1; a <= BankOsrs.TABS; a++) {
			for (int b = 1; b <= BankOsrs.TABS; b++) {
				int mode = BankOsrs.tabOntoTab(a, b);
				if (mode >= 0) {
					put(m, mode, a == 9 ? TAB9_ONTO : b == 9 ? ONTO_TAB9 : SWAP, a + ">" + b);
				}
			}
		}
		put(m, 220, APPEND, "");
		put(m, BankOsrs.MODE_INCINERATE, INCIN, "");
		for (int op = BankOsrs.FULLOP_FIRST; op <= BankOsrs.FULLOP_LAST; op++) {
			put(m, BankOsrs.fullOpMode(op), FULLOP, "" + (op - BankOsrs.FULLOP_FIRST));
		}
		put(m, BankOsrs.MODE_CHARGES, CHARGES, "");
		put(m, BankOsrs.MODE_POUCH_CONFIGURE, POUCH, "Configure");
		put(m, BankOsrs.MODE_POUCH_EMPTY, POUCH, "Empty");
		return m;
	}

	static int collisions;

	static void put(Map<Integer, String[]> m, int mode, String what, String arg) {
		String[] had = m.get(mode);
		if (had != null) {
			System.out.println("       mode " + mode + " is both " + had[0] + " " + had[1] + " and " + what + " " + arg);
			collisions++;
		}
		m.put(mode, new String[] { what, arg });
	}

	static void table() {
		collisions = 0;
		Map<Integer, String[]> modes = clientModes();
		check(collisions == 0, "no two gestures share a mode byte (" + collisions + " shared)");
		int bad = 0;
		for (int mode : modes.keySet()) {
			if (mode < 0 || mode > 255) {
				bad++;
			}
		}
		check(bad == 0, "every mode fits the byte");

		// tab onto tab, all 81 pairs
		String wrong = "";
		for (int a = -1; a <= 10; a++) {
			for (int b = -1; b <= 10; b++) {
				int got = BankOsrs.tabOntoTab(a, b);
				int want;
				if (a < 1 || a > 9 || b < 1 || b > 9 || a == b) {
					want = -1;
				} else if (a == 9) {
					want = 223 + b;
				} else if (b == 9) {
					want = 231 + a;
				} else {
					want = 150 + (a - 1) * 8 + (b - 1);
				}
				if (got != want) {
					wrong += " " + a + ">" + b + "=" + got + "(want " + want + ")";
				}
			}
		}
		check(wrong.isEmpty(), "tab onto tab: 150 + (a-1)*8 + (b-1) for 1..8, 223 + b from tab 9, 231 + a onto tab 9, nothing for the same tab or a non-tab" + wrong);
		int lo = 255;
		int hi = 0;
		for (int a = 1; a <= 8; a++) {
			for (int b = 1; b <= 8; b++) {
				if (a != b) {
					lo = Math.min(lo, BankOsrs.tabOntoTab(a, b));
					hi = Math.max(hi, BankOsrs.tabOntoTab(a, b));
				}
			}
		}
		check(lo >= 150 && hi <= 213, "tabs 1..8 stay inside the 377 range 150..213 (" + lo + ".." + hi + ")");

		String ops = "";
		for (int op = 6; op <= 14; op++) {
			ops += BankOsrs.fullOpMode(op) + (op < 14 ? "," : "");
		}
		check(ops.equals("240,241,242,243,244,245,246,247,248"), "full menu ops 6..14 are modes 240..248 (" + ops + ")");
		check(BankOsrs.MODE_INCINERATE == 222 && BankOsrs.INCINERATOR_CODE == 222, "the incinerator: clientcode 222, mode 222");
		check(BankOsrs.MODE_CHARGES == 249, "Configure-Charges is mode 249, the first byte past the full menu's (" + BankOsrs.MODE_CHARGES + ")");
		check(BankOsrs.FILLER_OBJ == 11900, "a bank filler is obj 11900, bank_filler (" + BankOsrs.FILLER_OBJ + ")");
		check(BankOsrs.MODE_POUCH_CONFIGURE == 250 && BankOsrs.MODE_POUCH_EMPTY == 251,
			"a rune pouch's Configure and Empty are modes 250 and 251, past Configure-Charges");
		check(BankOsrs.isBankItemOp("Eat") && BankOsrs.isBankItemOp("Drink") && BankOsrs.isBankItemOp("Wear") && BankOsrs.isBankItemOp("Wield")
			&& BankOsrs.isBankItemOp("Equip") && BankOsrs.isBankItemOp("Hold") && BankOsrs.isBankItemOp("wield"),
			"Eat, Drink, Wear, Wield, Equip and Hold are offered while banking, in any case");
		check(!BankOsrs.isBankItemOp("Check") && !BankOsrs.isBankItemOp("Play-With") && !BankOsrs.isBankItemOp("Rub") && !BankOsrs.isBankItemOp("Empty")
			&& !BankOsrs.isBankItemOp("Drop") && !BankOsrs.isBankItemOp(null),
			"Check, Play-With, Rub, Empty, Drop and no option are not");
		check(BankOsrs.isRunePouch(8370) && BankOsrs.isRunePouch(8371) && !BankOsrs.isRunePouch(8369) && !BankOsrs.isRunePouch(8372),
			"the rune pouches are objs 8370 and 8371, and nothing either side");
		String bags = "";
		for (int obj = 0; obj < 20000; obj++) {
			if (BankOsrs.isBag(obj)) {
				bags += " " + obj;
			}
		}
		check(bags.equals(" 5509 5510 5511 5512 5513 5514 5515 8106 8107 8108 8160 8161 8162 15000 15001 15002 15003 15004 15005 15006 15007 15008 15010 15011 15032 15033"),
			"the bags the bank can empty:" + bags);
		check(BankOsrs.countVarp(1) == 1155 && BankOsrs.countVarp(8) == 1162 && BankOsrs.countVarp(9) == 2560,
			"tab counts: 1155..1162 for tabs 1..8, 2560 for tab 9");
		check(BankOsrs.lastTabCode(false) == 215 && BankOsrs.lastTabCode(true) == 216, "tab buttons 207..215 off, 207..216 on");

		int[] varps = new int[4000];
		boolean[] sent = new boolean[4000];
		check(!BankOsrs.on(varps, sent), "the switch: off when never sent");
		varps[2567] = 1;
		check(!BankOsrs.on(varps, sent), "the switch: off when the value is left over from another login (not sent this one)");
		sent[2567] = true;
		check(BankOsrs.on(varps, sent), "the switch: on at 1, sent this login");
		varps[2567] = 0;
		check(!BankOsrs.on(varps, sent), "the switch: off at 0");
		varps[2567] = 2;
		check(BankOsrs.on(varps, sent), "the switch: on above 1 (later phases)");

		String rows = "";
		for (int a : new int[] { 9, 225, 444, 564, 894, 961, 399, 324, 227, 891, 52, 1094 }) {
			if (!Client.isInvRowAction(a)) {
				rows += " " + a;
			}
		}
		for (int n = 0; n <= 8; n++) {
			if (!Client.isInvRowAction(Client.BANK_FULLOP_ACTION + n)) {
				rows += " full" + n;
			}
		}
		if (!Client.isInvRowAction(Client.BANK_CHARGES_ACTION)) {
			rows += " charges";
		}
		for (int a : new int[] { Client.BANK_FULLOP_ACTION - 1, Client.BANK_FULLOP_ACTION + 9, Client.BANK_TAB_COLLAPSE_ACTION, Client.BANK_TAB_RELEASE_ACTION, 518 }) {
			if (Client.isInvRowAction(a)) {
				rows += " !" + a;
			}
		}
		check(rows.isEmpty(), "a press on any item row may start a drag, the nine full-menu rows included; a tab row may not" + rows);
	}

	// ------------------------------------------------------------------ 2

	static void againstContent() throws Exception {
		String dir = System.getProperty("dp.content", "");
		File constant = new File(dir, "scripts/interface_bank/configs/bank.constant");
		File bankRs2 = new File(dir, "scripts/interface_bank/scripts/bank.rs2");
		File deposit = new File(dir, "scripts/interface_bank/scripts/bank_deposit.rs2");
		File iface = new File(dir, "scripts/interface_bank/interfaces/bank_main.if");
		if (!constant.isFile() || !bankRs2.isFile()) {
			skip("no content checkout at " + dir);
			return;
		}
		Map<String, Integer> k = constants(read(constant));
		if (!k.containsKey("bank_drag_op")) {
			skip("the content at " + dir + " predates the OSRS bank's phase 2 (no ^bank_drag_op)");
			return;
		}
		String wrong = "";
		wrong += same(k, "bank_drag_tab", BankOsrs.MODE_DROP_TAB);
		wrong += same(k, "bank_drag_tab_max", BankOsrs.MODE_DROP_TAB + BankOsrs.TABS);
		wrong += same(k, "bank_drag_collapse", BankOsrs.MODE_COLLAPSE);
		wrong += same(k, "bank_drag_release", BankOsrs.MODE_RELEASE);
		wrong += same(k, "bank_drag_release_max", BankOsrs.MODE_RELEASE + BankOsrs.TABS);
		wrong += same(k, "bank_drag_swap", BankOsrs.MODE_TAB_SWAP);
		wrong += same(k, "bank_drag_swap_max", BankOsrs.MODE_TAB_SWAP + 8 * 8 - 1); // the 8 x 8 block's top, 8 onto 8 included
		wrong += same(k, "bank_drag_append", 220);
		wrong += same(k, "bank_drag_incinerate", BankOsrs.MODE_INCINERATE);
		wrong += same(k, "bank_drag_tab9_onto", BankOsrs.MODE_TAB9_ONTO);
		wrong += same(k, "bank_drag_onto_tab9", BankOsrs.MODE_ONTO_TAB9);
		wrong += same(k, "bank_drag_tab9_max", BankOsrs.tabOntoTab(8, 9));
		wrong += same(k, "bank_drag_op", BankOsrs.MODE_FULLOP);
		wrong += same(k, "bank_drag_op_max", BankOsrs.fullOpMode(BankOsrs.FULLOP_LAST));
		wrong += same(k, "bank_drag_charges", BankOsrs.MODE_CHARGES);
		wrong += same(k, "bank_drag_pouch_configure", BankOsrs.MODE_POUCH_CONFIGURE);
		wrong += same(k, "bank_drag_pouch_empty", BankOsrs.MODE_POUCH_EMPTY);
		wrong += same(k, "bank_fullop_first", BankOsrs.FULLOP_FIRST);
		wrong += same(k, "bank_fullop_last", BankOsrs.FULLOP_LAST);
		wrong += same(k, "bank_tabs", BankOsrs.TABS);
		wrong += same(k, "bank_osrs_client_level", 1);
		check(wrong.isEmpty(), "bank.constant's drag-mode table is the client's" + wrong);

		Map<String, Integer> varps = pack(new File(dir, "pack/varp.pack"));
		wrong = "";
		wrong += same(varps, "bank_osrs_client", BankOsrs.VARP_SWITCH);
		wrong += same(varps, "banktab", BankOsrs.VARP_TAB);
		for (int t = 1; t <= 9; t++) {
			wrong += same(varps, "banktab_c" + t, BankOsrs.countVarp(t));
		}
		check(wrong.isEmpty(), "the varps: bank_osrs_client 2567, banktab 1154, banktab_c1..c8 1155..1162, banktab_c9 2560" + wrong);
		Map<String, Integer> objs = pack(new File(dir, "pack/obj.pack"));
		check(Integer.valueOf(BankOsrs.FILLER_OBJ).equals(objs.get("bank_filler")), "bank_filler is obj " + BankOsrs.FILLER_OBJ + " (" + objs.get("bank_filler") + ")");
		check(Integer.valueOf(BankOsrs.RUNE_POUCH_OBJ).equals(objs.get("rune_pouch")) && Integer.valueOf(BankOsrs.DIVINE_RUNE_POUCH_OBJ).equals(objs.get("divine_rune_pouch")),
			"the rune pouches are rune_pouch " + BankOsrs.RUNE_POUCH_OBJ + " and divine_rune_pouch " + BankOsrs.DIVINE_RUNE_POUCH_OBJ
			+ " (" + objs.get("rune_pouch") + ", " + objs.get("divine_rune_pouch") + ")");
		// The gathering bags arrive with their own content change: until it is there, the two that were here first.
		String[] bagNames = objs.containsKey("coal_bag")
			? new String[] { "herb_sack", "herb_sack_open", "seed_box", "seed_box_open", "coal_bag", "coal_bag_open", "gem_bag", "gem_bag_open", "plank_sack", "log_basket", "log_basket_open", "fish_barrel", "fish_barrel_open", "fish_sack_barrel", "fish_sack_barrel_open",
				"looting_bag", "looting_bag_open", "rcu_pouch_small", "rcu_pouch_medium", "rcu_pouch_medium_degrade", "rcu_pouch_large", "rcu_pouch_large_degrade", "rcu_pouch_giant", "rcu_pouch_giant_degrade", "rcu_pouch_colossal", "rcu_pouch_colossal_degrade" }
			: new String[] { "herb_sack", "herb_sack_open", "seed_box", "seed_box_open" };
		String notBags = "";
		for (String bag : bagNames) {
			if (objs.get(bag) == null || !BankOsrs.isBag(objs.get(bag))) {
				notBags += " " + bag;
			}
		}
		check(notBags.isEmpty() && (objs.get("fish_sack") == null || !BankOsrs.isBag(objs.get("fish_sack"))),
			bagNames.length + " bags are where the client looks for them, and the fish sack is not one:" + notBags);
		String[] gen = new String[1];
		int genCode = runCmd(new String[] { System.getProperty("dp.python", "python3"), "tools/bank/make_bank_charges.py", "--check",
			"--content", new File(dir).getAbsolutePath() }, System.getProperty("dp.root", "."), gen);
		check(genCode == 0, "BankCharges is up to date with the content's bank_configure_charges.enum (" + gen[0] + ")");
		check(BankCharges.is(13701) && BankCharges.is(13700) && Integer.valueOf(13701).equals(objs.get("warped_sceptre"))
			&& Integer.valueOf(13700).equals(objs.get("warped_sceptre_uncharged")) && !BankCharges.is(11900),
			"Configure-Charges is on the warped sceptre, charged and not, and not on everything");
		String tridents = "";
		for (String t : new String[] { "trident_of_the_seas", "trident_of_the_seas_uncharged", "trident_of_the_swamp", "trident_of_the_swamp_uncharged",
			"toxic_staff_of_the_dead", "toxic_staff_uncharged", "toxic_blowpipe", "toxic_blowpipe_empty",
			"serpentine_helm", "serpentine_helm_uncharged", "tanzanite_helm", "tanzanite_helm_uncharged", "magma_helm", "magma_helm_uncharged" }) {
			Integer tid = objs.get(t);
			if (tid == null || !BankCharges.is(tid)) {
				tridents += " " + t;
			}
		}
		Integer full = objs.get("trident_of_the_seas_full");
		Integer sotd = objs.get("staff_of_the_dead");
		Integer visage = objs.get("serpentine_visage");
		check(tridents.isEmpty() && full != null && !BankCharges.is(full) && sotd != null && !BankCharges.is(sotd)
			&& visage != null && !BankCharges.is(visage),
			"Configure-Charges is on both tridents, the toxic staff, the blowpipe and the three serpentine helms, charged and not, and not on the full trident, the staff of the dead or the visage" + tridents);

		if (iface.isFile()) {
			Map<String, Map<String, String>> coms = sections(read(iface));
			wrong = "";
			wrong += code(coms, "bank", BankOsrs.GRID_CODE);
			for (int t = 0; t <= 9; t++) {
				wrong += code(coms, "banktab" + t, BankOsrs.TAB_CODE_ALL + t);
			}
			wrong += code(coms, "bankincinbg", BankOsrs.INCINERATOR_CODE);
			check(wrong.isEmpty(), "bank_main.if: the grid is 206, banktab0..9 are 207..216, bankincinbg is 222" + wrong);
			int other = 0;
			for (Map.Entry<String, Map<String, String>> e : coms.entrySet()) {
				String cc = e.getValue().get("clientcode");
				if (cc != null && (Integer.parseInt(cc) == 216 || Integer.parseInt(cc) == 222)
					&& !e.getKey().equals("banktab9") && !e.getKey().equals("bankincinbg")) {
					other++;
				}
			}
			check(other == 0, "nothing else in the bank carries clientcode 216 or 222 (" + other + ")");
			Map<String, String> grid = coms.get("bank");
			check(grid != null && "yes".equals(grid.get("draggable")), "the grid is draggable, so the engine takes INV_BUTTOND on it");
		}
		File sideIf = new File(dir, "scripts/interface_bank/interfaces/bank_side.if");
		Map<String, String> inv = sideIf.isFile() ? sections(read(sideIf)).get("inv") : null;
		if (sideIf.isFile()) {
			check(inv != null && "yes".equals(inv.get("draggable")), "bank_side:inv is draggable, so the engine takes the full Deposit menu's INV_BUTTOND");
		}

		// THE BANKING ITEM OPTIONS' CONTENT. The client goes out before the content that makes the packs
		// interactable (or today's client would offer Drop, Use and Rub on them), so against content
		// from before it these are skipped, and checked from the first content that has the varp.
		File varpPack = new File(dir, "pack/varp.pack");
		boolean itemOps = varpPack.isFile() && read(varpPack).contains("=bank_inv_ops_off");
		if (!itemOps) {
			skip("the content at " + dir + " predates the banking item options (no bank_inv_ops_off varp)");
		} else {
			check(read(varpPack).contains("\n" + BankOsrs.VARP_ITEM_OPS_OFF + "=bank_inv_ops_off"),
				"varp " + BankOsrs.VARP_ITEM_OPS_OFF + " is bank_inv_ops_off, the settings' Item options");
			check(inv != null && "yes".equals(inv.get("interactable")), "bank_side:inv is interactable, so the engine takes Eat, Drink, Wear and Wield on it");
			File boxIf = new File(dir, "scripts/interfaces/inter_95.if");
			Map<String, String> box = boxIf.isFile() ? sections(read(boxIf)).get("com_62") : null;
			check(box != null && "yes".equals(box.get("interactable")) && box.getOrDefault("option1", "").startsWith("Deposit"),
				"the deposit box's pack (inter_95:com_62) is interactable, its options Deposit ones");
		}

		// bank.rs2's own dispatch, every byte the client sends
		Dispatch d = new Dispatch(read(bankRs2), k);
		check(d.branches.size() >= 10, "read [inv_buttond,bank_main:bank]'s dispatch (" + d.branches.size() + " branches)");
		Map<Integer, String[]> modes = clientModes();
		wrong = "";
		int checked = 0;
		for (Map.Entry<Integer, String[]> e : modes.entrySet()) {
			int mode = e.getKey();
			String want = e.getValue()[0];
			String arg = e.getValue()[1];
			Branch b = d.branchFor(mode);
			String got = b == null ? ORDINARY : b.kind;
			String gotArg = b == null ? null : b.arg(mode, k);
			if (want.equals(POUCH)) {
				// sent on the pack, never the grid: the grid's catch-all drops it rather than moving a slot
				want = "junk";
			}
			boolean argOk = want.equals(ORDINARY) || want.equals(APPEND) || want.equals(INCIN) || want.equals(CHARGES) || want.equals("junk") || arg.equals(gotArg);
			if (!want.equals(got) || !argOk) {
				wrong += " " + mode + ":" + want + "(" + arg + ")->" + got + "(" + gotArg + ")";
			}
			checked++;
		}
		check(wrong.isEmpty(), "bank.rs2 takes each of the " + checked + " modes the client sends to the branch, and the tab / pair / entry, the client means" + wrong);

		// the rune pouch's two, which ride the pack: bank_deposit.rs2 sends each to its proc
		File depositRs2 = new File(dir, "scripts/interface_bank/scripts/bank_deposit.rs2");
		String pouchDep = depositRs2.isFile() ? read(depositRs2) : "";
		check(pouchDep.contains("if (last_dragmode = ^bank_drag_pouch_configure) {\n    ~rune_pouch_bank_configure(last_slot);")
			&& pouchDep.contains("if (last_dragmode = ^bank_drag_pouch_empty) {\n    ~rune_pouch_bank_empty_op(last_slot);"),
			"[inv_buttond,bank_side:inv] sends mode 250 to the pouch's Configure and 251 to its Empty");

		if (deposit.isFile()) {
			String dep = read(deposit);
			boolean opRange = dep.contains("if (last_dragmode >= ^bank_drag_op & last_dragmode <= ^bank_drag_op_max) {");
			check(opRange, "bank_deposit.rs2 reads modes ^bank_drag_op..^bank_drag_op_max on bank_side:inv as the full Deposit menu");
		}
		File bar = new File(dir, "scripts/interface_bank/scripts/bank_bar.rs2");
		String bank = read(bankRs2) + (bar.isFile() ? read(bar) : "");
		check(bank.contains("^bank_fullop_first") && bank.contains("^bank_fullop_last"),
			"the content words the full menu on if_setinvop ops ^bank_fullop_first..^bank_fullop_last");
	}

	static int runCmd(String[] cmd, String dir, String[] out) {
		try {
			ProcessBuilder pb = new ProcessBuilder(cmd);
			pb.directory(new File(dir));
			pb.redirectErrorStream(true);
			Process p = pb.start();
			java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
			byte[] buf = new byte[4096];
			int n;
			while ((n = p.getInputStream().read(buf)) > 0) {
				bytes.write(buf, 0, n);
			}
			byte[] all = bytes.toByteArray();
			int code = p.waitFor();
			out[0] = new String(all, StandardCharsets.UTF_8).trim();
			return code;
		} catch (Exception e) {
			out[0] = e.toString();
			return -1;
		}
	}

	static String same(Map<String, Integer> k, String name, int want) {
		Integer got = k.get(name);
		return got != null && got == want ? "" : " " + name + "=" + got + "(client " + want + ")";
	}

	static String code(Map<String, Map<String, String>> coms, String name, int want) {
		Map<String, String> c = coms.get(name);
		String got = c == null ? null : c.get("clientcode");
		return got != null && Integer.parseInt(got) == want ? "" : " " + name + "=" + got + "(client " + want + ")";
	}

	static String read(File f) throws Exception {
		return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n");
	}

	static Map<String, Integer> constants(String text) {
		Map<String, Integer> k = new HashMap<String, Integer>();
		Matcher m = Pattern.compile("(?m)^\\^(\\w+)\\s*=\\s*(-?\\d+)").matcher(text);
		while (m.find()) {
			k.put(m.group(1), Integer.parseInt(m.group(2)));
		}
		return k;
	}

	static Map<String, Integer> pack(File f) throws Exception {
		Map<String, Integer> ids = new HashMap<String, Integer>();
		if (!f.isFile()) {
			return ids;
		}
		for (String line : read(f).split("\n")) {
			int eq = line.indexOf('=');
			if (eq > 0) {
				ids.put(line.substring(eq + 1).trim(), Integer.parseInt(line.substring(0, eq).trim()));
			}
		}
		return ids;
	}

	static Map<String, Map<String, String>> sections(String text) {
		Map<String, Map<String, String>> out = new HashMap<String, Map<String, String>>();
		Map<String, String> cur = null;
		for (String line : text.split("\n")) {
			line = line.trim();
			if (line.startsWith("[") && line.endsWith("]")) {
				cur = new HashMap<String, String>();
				out.put(line.substring(1, line.length() - 1), cur);
			} else if (cur != null && line.indexOf('=') > 0 && !line.startsWith("//")) {
				cur.put(line.substring(0, line.indexOf('=')), line.substring(line.indexOf('=') + 1));
			}
		}
		return out;
	}

	static final class Branch {
		final List<String[]> terms = new ArrayList<String[]>(); // {op, value}; empty + !mode = not a mode test
		boolean modeTest = true;
		String body = "";
		String kind;

		boolean matches(int mode, Map<String, Integer> k) {
			for (String[] t : this.terms) {
				int v = t[1].startsWith("^") ? k.get(t[1].substring(1)) : Integer.parseInt(t[1]);
				boolean ok;
				if (t[0].equals("=")) {
					ok = mode == v;
				} else if (t[0].equals(">=")) {
					ok = mode >= v;
				} else if (t[0].equals("<=")) {
					ok = mode <= v;
				} else if (t[0].equals(">")) {
					ok = mode > v;
				} else {
					ok = mode < v;
				}
				if (!ok) {
					return false;
				}
			}
			return true;
		}

		/** What the server makes of the mode's argument, by the arithmetic in the branch's body. */
		String arg(int mode, Map<String, Integer> k) {
			if (this.kind.equals(SWAP) && this.body.contains("def_int $pair = sub($mode, ^bank_drag_swap);")
				&& this.body.contains("~banktab_reorder(add(divide($pair, 8), 1), add(modulo($pair, 8), 1));")) {
				int pair = mode - k.get("bank_drag_swap");
				return (pair / 8 + 1) + ">" + (pair % 8 + 1);
			}
			if (this.kind.equals(TAB9_ONTO) && this.body.contains("~banktab_reorder(9, sub($mode, ^bank_drag_tab9_onto));")) {
				return "9>" + (mode - k.get("bank_drag_tab9_onto"));
			}
			if (this.kind.equals(ONTO_TAB9) && this.body.contains("~banktab_reorder(sub($mode, ^bank_drag_onto_tab9), 9);")) {
				return (mode - k.get("bank_drag_onto_tab9")) + ">9";
			}
			if (this.kind.equals(DROP_TAB) && this.body.contains("~banktab_move_to(last_slot, sub($mode, ^bank_drag_tab));")) {
				return "" + (mode - k.get("bank_drag_tab"));
			}
			if (this.kind.equals(COLLAPSE) && this.body.contains("~banktab_collapse(sub($mode, ^bank_drag_collapse));")) {
				return "" + (mode - k.get("bank_drag_collapse"));
			}
			if (this.kind.equals(RELEASE) && this.body.contains("~banktab_release(sub($mode, ^bank_drag_release));")) {
				return "" + (mode - k.get("bank_drag_release"));
			}
			if (this.kind.equals(FULLOP) && this.body.contains("~bank_fullop_kind(true, sub($mode, ^bank_drag_op))")) {
				return "" + (mode - k.get("bank_drag_op"));
			}
			return "?";
		}
	}

	/** [inv_buttond,bank_main:bank]'s if / else if chain, read from bank.rs2. */
	static final class Dispatch {
		final List<Branch> branches = new ArrayList<Branch>();
		final Map<String, Integer> k;

		Dispatch(String rs2, Map<String, Integer> k) {
			this.k = k;
			int at = rs2.indexOf("[inv_buttond,bank_main:bank]");
			if (at < 0) {
				return;
			}
			int end = rs2.indexOf("\n[", at + 1);
			String block = rs2.substring(at, end < 0 ? rs2.length() : end);
			Pattern head = Pattern.compile("^(?:\\} else )?if \\((.*)\\) \\{$");
			Pattern term = Pattern.compile("^\\$mode (>=|<=|=|>|<) (\\^\\w+|\\d+)$");
			Branch cur = null;
			for (String line : block.split("\n")) {
				Matcher h = head.matcher(line);
				if (h.matches()) {
					cur = new Branch();
					for (String t : h.group(1).split(" & ")) {
						Matcher tm = term.matcher(t.trim());
						if (tm.matches()) {
							cur.terms.add(new String[] { tm.group(1), tm.group(2) });
						} else {
							cur.modeTest = false;
						}
					}
					this.branches.add(cur);
				} else if (line.equals("} else {")) {
					cur = new Branch();
					cur.modeTest = false;
					this.branches.add(cur);
				} else if (cur != null && line.startsWith("    ")) {
					cur.body += line.trim() + "\n";
				}
			}
			for (Branch b : this.branches) {
				b.kind = kind(b);
			}
		}

		static String kind(Branch b) {
			if (!b.modeTest) {
				return ORDINARY;
			}
			String s = b.body;
			if (s.contains("~banktab_append(")) {
				return APPEND;
			}
			if (s.contains("~banktab_reorder(9,")) {
				return TAB9_ONTO;
			}
			if (s.contains("~banktab_reorder(sub(") && s.contains(", 9);")) {
				return ONTO_TAB9;
			}
			if (s.contains("~banktab_reorder(")) {
				return SWAP;
			}
			if (s.contains("~banktab_move_to(")) {
				return DROP_TAB;
			}
			if (s.contains("~banktab_collapse(")) {
				return COLLAPSE;
			}
			if (s.contains("~banktab_release(")) {
				return RELEASE;
			}
			if (s.contains("~bank_incinerator_load(")) {
				return INCIN;
			}
			if (s.contains("@bank_withdraw_kind(")) {
				return FULLOP;
			}
			if (s.contains("@bank_configure_charges(last_slot)")) {
				return CHARGES;
			}
			return "junk";
		}

		/** The branch a mode lands in, or null when it reaches the ordinary slot-onto-slot code. */
		Branch branchFor(int mode) {
			for (Branch b : this.branches) {
				if (!b.modeTest) {
					return null;
				}
				if (b.matches(mode, this.k)) {
					return b;
				}
			}
			return null;
		}
	}

	// ------------------------------------------------------------------ 3

	static Client client;
	static Isaac twin;

	// The bank window, built to the content's shape: the grid in a scroll layer, ten tab buttons, the
	// incinerator in a layer of its own, and the pack beside the bank in the sidebar.
	static final int ROOT = 5292;
	static final int LAYER = 5385;
	static final int GRID = 5382;
	static final int SIDE_ROOT = 2005;
	static final int SIDE = 2006;
	static final int TAB0 = 33100; // tab k's button is TAB0 + k
	static final int INCIN_LAYER = 33023;
	static final int INCIN_BG = 33024;
	static final int GRID_X = 12 + 9;
	static final int GRID_Y = 71;
	static final int TAB_Y = 35;
	static final int INCIN_X = 466;
	static final int INCIN_Y = 30;

	static int tabX(int k) {
		return 21 + 44 * k;
	}

	/** An obj BankCharges lists: the warped sceptre, which the content offers Configure-Charges on. */
	static final int SCEPTRE = 13701;
	static final int HERB_SACK = 8106;

	static final String[] BANK_OPS = { "Withdraw 1", "Withdraw 5", "Withdraw 10", "Withdraw All", "Withdraw X" };
	static final String[] FULL_OPS = { "Withdraw 10", "Withdraw 1", "Withdraw 5", "Withdraw 250", "Withdraw X",
		"Withdraw All", "Withdraw All-but-1", "Placeholder", "" };
	static final String[] DEPOSIT_OPS = { "Deposit 1", "Deposit 5", "Deposit 10", "Deposit All", "Deposit X" };
	static final String[] FULL_DEPOSIT = { "Deposit 1", "Deposit 5", "Deposit 10", "Deposit X", "Deposit All", "", "", "", "" };

	static void world() {
		int size = 40000;
		Component.types = new Component[size];
		Component.data = new byte[size][];
		Component grid = grid(GRID, 12, 126, 6);
		grid.clientCode = 206;
		grid.draggable = true;
		grid.layer = LAYER;
		grid.iop = BANK_OPS.clone();
		grid.invSlotObjId = new int[1410];
		grid.invSlotObjCount = new int[1410];
		Component layer = layer(LAYER, 468, 222, new int[] { GRID }, new int[] { 9 }, new int[] { 0 });
		layer.scroll = 4788;
		layer.layer = ROOT;
		int[] kids = new int[12];
		int[] xs = new int[12];
		int[] ys = new int[12];
		kids[0] = LAYER;
		xs[0] = 12;
		ys[0] = GRID_Y;
		for (int k = 0; k <= 9; k++) {
			Component tab = new Component();
			tab.id = TAB0 + k;
			tab.type = 3;
			tab.width = 42;
			tab.height = 32;
			tab.buttonType = 5;
			tab.clientCode = 207 + k;
			tab.option = k == 0 ? "View all items" : "View tab " + k;
			tab.layer = ROOT;
			Component.types[tab.id] = tab;
			kids[1 + k] = tab.id;
			xs[1 + k] = tabX(k);
			ys[1 + k] = TAB_Y;
		}
		Component bg = new Component();
		bg.id = INCIN_BG;
		bg.type = 5;
		bg.width = 36;
		bg.height = 36;
		bg.clientCode = 222;
		bg.layer = INCIN_LAYER;
		Component.types[INCIN_BG] = bg;
		Component incin = layer(INCIN_LAYER, 36, 36, new int[] { INCIN_BG }, new int[] { 0 }, new int[] { 0 });
		incin.layer = ROOT;
		incin.hide = true;
		kids[11] = INCIN_LAYER;
		xs[11] = INCIN_X;
		ys[11] = INCIN_Y;
		layer(ROOT, 512, 334, kids, xs, ys);

		Component side = grid(SIDE, 4, 7, 10);
		side.draggable = true;
		side.layer = SIDE_ROOT;
		side.iop = DEPOSIT_OPS.clone();
		side.invSlotObjId = new int[28];
		side.invSlotObjCount = new int[28];
		layer(SIDE_ROOT, 190, 261, new int[] { SIDE }, new int[] { 0 }, new int[] { 0 });
	}

	static Component grid(int id, int width, int height, int margin) {
		Component com = new Component();
		com.id = id;
		com.type = 2;
		com.width = width;
		com.height = height;
		com.marginX = margin;
		com.marginY = margin;
		com.invSlotOffsetX = new int[20];
		com.invSlotOffsetY = new int[20];
		Component.types[id] = com;
		return com;
	}

	static Component layer(int id, int width, int height, int[] children, int[] xs, int[] ys) {
		Component com = new Component();
		com.id = id;
		com.type = 0;
		com.width = width;
		com.height = height;
		com.children = children;
		com.childX = xs;
		com.childY = ys;
		Component.types[id] = com;
		return com;
	}

	/** A cache of objs with a name each, in the format ObjType.method227 reads. */
	static void objTable() {
		int count = 30000;
		java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
		data.write(0);
		int[] offsets = new int[count];
		for (int id = 1; id < 2100; id++) {
			offsets[id] = name(data, "Obj " + id);
		}
		offsets[BankOsrs.FILLER_OBJ] = name(data, "Bank filler");
		offsets[SCEPTRE] = name(data, "Warped sceptre");
		offsets[BankOsrs.RUNE_POUCH_OBJ] = name(data, "Rune pouch");
		offsets[BankOsrs.DIVINE_RUNE_POUCH_OBJ] = name(data, "Divine rune pouch");
		offsets[HERB_SACK] = name(data, "Herb sack");
		// Wear beside the bank: items with their own options
		offsets[WEAR_SWORD] = named(data, "Rune scimitar", null, "Wield", null, "Rub", null);
		offsets[WEAR_FOOD] = named(data, "Lobster", "Eat", null, null, null, null);
		offsets[WEAR_GREEGREE] = named(data, "Greegree", null, "Hold", null, null, null);
		offsets[WEAR_CHECK] = named(data, "Pharaoh's sceptre", null, "Check", null, null, null);
		offsets[WEAR_POTION] = named(data, "Prayer potion(4)", "Drink", null, null, null, "Empty");
		ObjType.field824 = offsets;
		ObjType.field855 = new Packet(data.toByteArray());
		ObjType.field818 = new ObjType[10];
		for (int i = 0; i < 10; i++) {
			ObjType.field818[i] = new ObjType();
			ObjType.field818[i].field845 = -1;
		}
	}

	/** An obj with a name and its five inventory options (ObjType opcodes 35..39), null for none. */
	static int named(java.io.ByteArrayOutputStream data, String name, String... iops) {
		int at = data.size();
		data.write(2);
		byte[] b = name.getBytes(StandardCharsets.US_ASCII);
		data.write(b, 0, b.length);
		data.write(10);
		for (int i = 0; i < iops.length; i++) {
			if (iops[i] != null) {
				data.write(35 + i);
				byte[] o = iops[i].getBytes(StandardCharsets.US_ASCII);
				data.write(o, 0, o.length);
				data.write(10);
			}
		}
		data.write(0);
		return at;
	}

	static final int WEAR_SWORD = 1333;
	static final int WEAR_FOOD = 379;
	static final int WEAR_GREEGREE = 4031;
	static final int WEAR_CHECK = 9044;
	static final int WEAR_POTION = 2434;
	static final int OPHELD1 = 203;

	static int name(java.io.ByteArrayOutputStream data, String name) {
		int at = data.size();
		data.write(2);
		byte[] b = name.getBytes(StandardCharsets.US_ASCII);
		data.write(b, 0, b.length);
		data.write(10);
		data.write(0);
		return at;
	}

	static void newClient() {
		client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		client.viewportInterfaceId = ROOT;
		Packet out = new Packet(new byte[200000]);
		out.field1284 = new Isaac(new int[4]);
		twin = new Isaac(new int[4]);
		client.out = out;
		VarpType.field1507 = new VarpType[Client.VARP_COUNT];
		for (int i = 0; i < Client.VARP_COUNT; i++) {
			VarpType.field1507[i] = new VarpType();
		}
	}

	static void setSwitch(boolean on) {
		client.varps[BankOsrs.VARP_SWITCH] = on ? 1 : 0;
		client.varpSent[BankOsrs.VARP_SWITCH] = on;
	}

	static void setCounts(int[] c) {
		for (int t = 1; t <= 9; t++) {
			client.varps[BankOsrs.countVarp(t)] = t <= c.length ? c[t - 1] : 0;
		}
	}

	/** Hover a point of the bank window and build its menu, as handleInput does. */
	static void hover(int x, int y) {
		client.menuSize = 0;
		client.hoveredSlotInterfaceId = -1;
		client.hoveredSlot = -1;
		client.hoveredSlotPad = false;
		client.bankTabHovered = -1;
		client.bankIncinHovered = false;
		try {
			client.handleInterfaceInput(0, Component.types[ROOT], 0, 0, 0, x, y);
			client.sortMenu(); // as handleInput does: the menu in the order it is drawn
		} catch (Throwable t) {
			check(false, "the client's hit test ran (" + t + ")");
		}
	}

	static void hoverSide(int cell) {
		client.menuSize = 0;
		client.hoveredSlotInterfaceId = -1;
		int x = 547 + (10 + 32) * (cell % 4) + 10;
		int y = 205 + (10 + 32) * (cell / 4) + 10;
		try {
			client.handleInterfaceInput(205, Component.types[SIDE_ROOT], 1, 0, 547, x, y);
			client.sortMenu();
		} catch (Throwable t) {
			check(false, "the client's hit test ran on the pack (" + t + ")");
		}
	}

	/** Hover the grid cell, scrolling the layer so its row is at the top. */
	static void hoverCell(int cell) {
		Component layer = Component.types[LAYER];
		int row = cell / 12;
		layer.field713 = (6 + 32) * row;
		hover(GRID_X + (6 + 32) * (cell % 12) + 10, GRID_Y + 10);
		layer.field713 = 0;
	}

	/** The menu as built, top row first: {text, action, paramA, paramB, paramC}. */
	static List<String> rows() {
		List<String> r = new ArrayList<String>();
		for (int i = client.menuSize - 1; i >= 0; i--) {
			r.add(client.menuOption[i] + "|" + client.menuAction[i] + "|" + client.menuParamA[i] + "|" + client.menuParamB[i] + "|" + client.menuParamC[i]);
		}
		return r;
	}

	static String texts() {
		String s = "";
		for (int i = client.menuSize - 1; i >= 0; i--) {
			s += (s.isEmpty() ? "" : " / ") + client.menuOption[i];
		}
		return s;
	}

	/** One packet the client sent: its opcode and its body. */
	static final class Sent {
		int op;
		byte[] body;

		Packet p() {
			return new Packet(this.body);
		}

		/** INV_BUTTOND as the engine decodes it: {com, slot, targetSlot, mode}. */
		int[] buttond() {
			Packet p = this.p();
			int target = p.g2_alt3();
			int mode = p.g1_alt1();
			int com = p.g2_alt2();
			int slot = p.g2_alt1();
			return new int[] { com, slot, target, mode };
		}

		public String toString() {
			if (this.op == 123) {
				int[] d = this.buttond();
				return "INV_BUTTOND(com " + d[0] + " slot " + d[1] + " target " + d[2] + " mode " + d[3] + ")";
			}
			return "op" + this.op + Arrays.toString(this.body);
		}
	}

	static int mark;

	static void mark() {
		mark = client.out.pos;
	}

	static final Map<Integer, Integer> LENGTHS = new HashMap<Integer, Integer>();

	static {
		LENGTHS.put(123, 7); // INV_BUTTOND
		LENGTHS.put(3, 6);   // INV_BUTTON1
		LENGTHS.put(177, 6); // INV_BUTTON2
		LENGTHS.put(91, 6);  // INV_BUTTON3
		LENGTHS.put(231, 6); // INV_BUTTON4
		LENGTHS.put(158, 6); // INV_BUTTON5
		LENGTHS.put(79, 2);  // IF_BUTTON
		LENGTHS.put(24, 6);  // OPHELD2
		LENGTHS.put(OPHELD1, 6); // OPHELD1
		LENGTHS.put(126, 1); // ANTICHEAT_OPLOGIC5
	}

	/** Every packet since mark(), decoded through a twin of the client's ISAAC. */
	static List<Sent> sent() {
		List<Sent> list = new ArrayList<Sent>();
		Packet out = client.out;
		int p = mark;
		while (p < out.pos) {
			Sent s = new Sent();
			s.op = (out.data[p] - twin.nextInt()) & 0xff;
			Integer len = LENGTHS.get(s.op);
			if (len == null) {
				check(false, "an opcode this test does not know: " + s.op);
				break;
			}
			s.body = Arrays.copyOfRange(out.data, p + 1, p + 1 + len);
			list.add(s);
			p += 1 + len;
		}
		mark = out.pos;
		return list;
	}

	/** Click row i (counting from the TOP) and return what went out. */
	static List<Sent> click(int fromTop) {
		mark();
		client.useMenuOption(client.menuSize - 1 - fromTop);
		return sent();
	}

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		newClient();
		objTable();
		world();
		Component grid = Component.types[GRID];
		Component side = Component.types[SIDE];
		client.bankGridCom = GRID;
		// slot 0: a stack of obj 101; 1: a placeholder; 2: a filler; 3..: stacks
		int[] ids = { 101, 102, BankOsrs.FILLER_OBJ, 104, 105, 106, SCEPTRE };
		int[] counts = { 50, 0, 0, 7, 1, 3, 1 };
		for (int i = 0; i < ids.length; i++) {
			grid.invSlotObjId[i] = ids[i] + 1;
			grid.invSlotObjCount[i] = counts[i];
		}
		side.invSlotObjId[0] = 201;
		side.invSlotObjCount[0] = 9;
		side.invSlotObjId[5] = 202;
		side.invSlotObjCount[5] = 1;
		side.invSlotObjId[6] = SCEPTRE + 1;
		side.invSlotObjCount[6] = 1;
		side.invSlotObjId[7] = BankOsrs.RUNE_POUCH_OBJ + 1;
		side.invSlotObjCount[7] = 1;
		side.invSlotObjId[8] = BankOsrs.DIVINE_RUNE_POUCH_OBJ + 1;
		side.invSlotObjCount[8] = 1;
		side.invSlotObjId[9] = WEAR_SWORD + 1;
		side.invSlotObjCount[9] = 1;
		side.invSlotObjId[10] = WEAR_FOOD + 1;
		side.invSlotObjCount[10] = 1;
		side.invSlotObjId[11] = WEAR_GREEGREE + 1;
		side.invSlotObjCount[11] = 1;
		side.invSlotObjId[12] = WEAR_CHECK + 1;
		side.invSlotObjCount[12] = 1;
		side.invSlotObjId[13] = WEAR_POTION + 1;
		side.invSlotObjCount[13] = 1;

		// ---- the switch off: ops 6..14 arrive and are stored, and nothing changes
		for (int op = 6; op <= 14; op++) {
			setInvOp(grid, op, FULL_OPS[op - 6]);
			setInvOp(side, op, FULL_DEPOSIT[op - 6]);
		}
		check(grid.iop.length == 14 && "Withdraw 10".equals(grid.iop[5]) && "Placeholder".equals(grid.iop[12]) && grid.iop[13] == null,
			"ops 6..14 are STORED with the switch off - they arrive before it does on every open (" + grid.iop.length + " ops)");
		check(side.iop.length == 14 && "Deposit All".equals(side.iop[9]), "...on the pack beside the bank too");
		setInvOpRaw(grid, 15, "Too far");
		check(grid.iop.length == 14, "an op past 14 is still dropped (" + grid.iop.length + ")");

		setSwitch(false);
		check(!client.bankOsrsOn(), "switch off");
		hoverCell(0);
		String offMenu = texts();
		check(offMenu.equals("Withdraw 1 @lre@Obj 101 / Withdraw 5 @lre@Obj 101 / Withdraw 10 @lre@Obj 101 / Withdraw All @lre@Obj 101 / Withdraw X @lre@Obj 101 / Examine @lre@Obj 101"),
			"off: the bank item's menu is the 377 five and Examine, exactly (" + offMenu + ")");
		int[] off377 = { 9, 225, 444, 564, 894, 1094 };
		String acts = "";
		for (int i = 0; i < 6; i++) {
			acts += client.menuAction[client.menuSize - 1 - i] + (i < 5 ? "," : "");
		}
		check(acts.equals("9,225,444,564,894,1094"), "off: rows are INV_BUTTON1..5 and Examine (" + acts + ")");
		// each row's packet, byte for byte the 377 encoding
		String bytes = "";
		int[] opcodes = { 3, 177, 91, 231, 158 };
		for (int i = 0; i < 5; i++) {
			hoverCell(0);
			List<Sent> s = click(i);
			byte[] want = inv377(opcodes[i], 101, GRID, 0);
			if (s.size() != 1 || s.get(0).op != opcodes[i] || !Arrays.equals(s.get(0).body, want)) {
				bytes += " row" + i + "=" + s;
			}
		}
		check(bytes.isEmpty(), "off: each of the five sends exactly the 377 INV_BUTTON packet" + bytes);
		hoverSide(0);
		check(texts().equals("Deposit 1 @lre@Obj 200 / Deposit 5 @lre@Obj 200 / Deposit 10 @lre@Obj 200 / Deposit All @lre@Obj 200 / Deposit X @lre@Obj 200 / Examine @lre@Obj 200"),
			"off: the pack beside the bank keeps its five (" + texts() + ")");
		hoverCell(1);
		check(texts().equals("Release @lre@Obj 102 / Examine @lre@Obj 102"), "off: a placeholder offers Release (" + texts() + ")");
		hoverCell(2);
		check(texts().equals("Release @lre@Bank filler / Examine @lre@Bank filler"), "off: a filler offers Release, as today (" + texts() + ")");
		hoverCell(6);
		check(texts().indexOf("Configure-Charges") < 0 && texts().startsWith("Withdraw 1 @lre@Warped sceptre"),
			"off: the warped sceptre has no Configure-Charges, only the 377 five (" + texts() + ")");

		// a stale switch: 1 left over from another login, not sent on this one
		client.varps[BankOsrs.VARP_SWITCH] = 1;
		client.varpSent[BankOsrs.VARP_SWITCH] = false;
		hoverCell(0);
		check(texts().equals(offMenu), "a switch left at 1 by a previous login but not sent on this one is OFF");
		setSwitch(false);

		// the tab buttons, off: View and nothing else, tab 9 not a tab
		setCounts(new int[] { 2, 0, 0, 0, 0, 0, 0, 0, 1 });
		String tabRows = "";
		for (int k = 0; k <= 9; k++) {
			hover(tabX(k) + 5, TAB_Y + 5);
			if (client.menuSize != 1 || client.menuAction[0] != 518) {
				tabRows += " tab" + k + "=" + texts();
			}
			int want = k <= 8 ? k : -1;
			if (client.bankTabHovered != want) {
				tabRows += " hovered" + k + "=" + client.bankTabHovered;
			}
		}
		check(tabRows.isEmpty(), "off: a tab button's menu is View alone, and tab 9's button is not a tab" + tabRows);
		Component.types[INCIN_LAYER].hide = false;
		hover(INCIN_X + 5, INCIN_Y + 5);
		check(!client.bankIncinHovered, "off: the incinerator is not a drop target, even shown");

		// drops, off
		mark();
		drop(3, tabX(9) + 5, TAB_Y + 5);
		List<Sent> s = sent();
		check(s.isEmpty(), "off: an item dropped on tab 9's button sends nothing, as today (" + s + ")");
		drop(3, INCIN_X + 5, INCIN_Y + 5);
		s = sent();
		check(s.isEmpty(), "off: an item dropped on the incinerator sends nothing (" + s + ")");
		drop(3, tabX(4) + 5, TAB_Y + 5);
		s = sent();
		check(s.size() == 1 && Arrays.equals(s.get(0).buttond(), new int[] { GRID, 3, 3, 104 }), "off: dropped on tab 4: mode 104, as today (" + s + ")");
		String swaps = "";
		mark();
		for (int a = 1; a <= 8; a++) {
			for (int b = 0; b <= 8; b++) {
				client.sendBankTabOntoTab(a, b);
				s = sent();
				boolean want = b >= 1 && a != b;
				if (want != (s.size() == 1) || want && !Arrays.equals(s.get(0).buttond(), new int[] { GRID, 0, 0, 150 + (a - 1) * 8 + b - 1 })) {
					swaps += " " + a + ">" + b + "=" + s;
				}
			}
		}
		check(swaps.isEmpty(), "off: tab onto tab for 1..8 is the 377 packet, 150 + (a-1)*8 + (b-1), slot 0, and nothing for a tab on itself" + swaps);

		// the search: a tab button closes it, 207..215 only while off
		client.bankSearchText = "obj";
		client.chatbackInputOpen = 4;
		hover(tabX(9) + 5, TAB_Y + 5);
		click(0);
		check(client.bankSearchText.equals("obj"), "off: tab 9's button does not close a search (it is no tab to a 377 client)");
		hover(tabX(3) + 5, TAB_Y + 5);
		click(0);
		check(client.bankSearchText.isEmpty(), "off: tab 3's button closes the search, as today");

		// ---- the switch on
		setSwitch(true);
		check(client.bankOsrsOn(), "switch on");
		hoverCell(0);
		String full = texts();
		check(full.equals("Withdraw 10 @lre@Obj 101 / Withdraw 1 @lre@Obj 101 / Withdraw 5 @lre@Obj 101 / Withdraw 250 @lre@Obj 101 / Withdraw X @lre@Obj 101 / Withdraw All @lre@Obj 101 / Withdraw All-but-1 @lre@Obj 101 / Placeholder @lre@Obj 101 / Examine @lre@Obj 101"),
			"on: the full Withdraw menu, ops 6..14 in order, op 6 on top, the empty op skipped (" + full + ")");
		String modes = "";
		for (int i = 0; i < 8; i++) {
			hoverCell(0);
			s = click(i);
			if (s.size() != 1 || !Arrays.equals(s.get(0).buttond(), new int[] { GRID, 0, 0, 240 + i })) {
				modes += " row" + i + "=" + s;
			}
		}
		check(modes.isEmpty(), "on: entry n sends INV_BUTTOND mode 240 + n, the clicked slot twice, on the grid" + modes);
		hoverCell(4);
		client.selectedInterface = -1;
		client.selectedItem = -1;
		s = click(0);
		check(s.size() == 1 && Arrays.equals(s.get(0).buttond(), new int[] { GRID, 4, 4, 240 }), "on: the left click on slot 4 is mode 240 on slot 4 (" + s + ")");
		check(client.selectedInterface == GRID && client.selectedItem == 4, "on: the click flashes the slot as INV_BUTTON does");

		// every pattern of blanks: the menu is exactly the non-empty ops, in order, with their own modes
		Random rng = new Random(2567);
		String patterns = "";
		for (int trial = 0; trial < 60; trial++) {
			List<Integer> present = new ArrayList<Integer>();
			for (int op = 6; op <= 14; op++) {
				boolean on = rng.nextInt(3) != 0;
				setInvOp(grid, op, on ? "Op" + op : "");
				if (on) {
					present.add(op);
				}
			}
			hoverCell(3);
			if (present.isEmpty()) {
				if (!texts().startsWith("Withdraw 1 @lre@")) {
					patterns += " [all blank: " + texts() + "]";
				}
				continue;
			}
			if (client.menuSize != present.size() + 1) {
				patterns += " [" + present + ": " + texts() + "]";
				continue;
			}
			for (int i = 0; i < present.size(); i++) {
				hoverCell(3);
				if (!client.menuOption[client.menuSize - 1 - i].equals("Op" + present.get(i) + " @lre@Obj 104")) {
					patterns += " [" + present + " row " + i + "]";
				}
				s = click(i);
				if (s.size() != 1 || !Arrays.equals(s.get(0).buttond(), new int[] { GRID, 3, 3, 240 + present.get(i) - 6 })) {
					patterns += " [" + present + " row " + i + " " + s + "]";
				}
			}
		}
		check(patterns.isEmpty(), "on: 60 random sets of blank ops - the rows are the sent ops in order and each sends its own op's mode" + patterns);
		// and every one of them blank, which the random sets almost never draw: the 377 five come back
		for (int op = 6; op <= 14; op++) {
			setInvOp(grid, op, "");
		}
		hoverCell(3);
		check(texts().startsWith("Withdraw 1 @lre@"),
			"on: ops 6..14 all sent blank - the menu is the 377 five, not a bare Cancel (" + texts() + ")");
		for (int op = 6; op <= 14; op++) {
			setInvOp(grid, op, FULL_OPS[op - 6]);
		}

		// the deposit menu
		hoverSide(5);
		check(texts().equals("Deposit 1 @lre@Obj 201 / Deposit 5 @lre@Obj 201 / Deposit 10 @lre@Obj 201 / Deposit X @lre@Obj 201 / Deposit All @lre@Obj 201 / Examine @lre@Obj 201"),
			"on: the pack beside the bank shows the full Deposit menu (" + texts() + ")");
		modes = "";
		for (int i = 0; i < 5; i++) {
			hoverSide(5);
			s = click(i);
			if (s.size() != 1 || !Arrays.equals(s.get(0).buttond(), new int[] { SIDE, 5, 5, 240 + i })) {
				modes += " row" + i + "=" + s;
			}
		}
		check(modes.isEmpty(), "on: Deposit entry n is INV_BUTTOND mode 240 + n on bank_side:inv, the pack slot twice" + modes);

		// Configure-Charges: on a BankCharges obj in the grid, under the Withdraw entries, mode 249
		hoverCell(6);
		check(texts().equals("Withdraw 10 @lre@Warped sceptre / Withdraw 1 @lre@Warped sceptre / Withdraw 5 @lre@Warped sceptre / Withdraw 250 @lre@Warped sceptre / Withdraw X @lre@Warped sceptre / Withdraw All @lre@Warped sceptre / Withdraw All-but-1 @lre@Warped sceptre / Placeholder @lre@Warped sceptre / Configure-Charges @lre@Warped sceptre / Examine @lre@Warped sceptre"),
			"on: the warped sceptre's menu has Configure-Charges under the Withdraw entries, above Examine (" + texts() + ")");
		hoverCell(6);
		s = click(8);
		check(s.size() == 1 && Arrays.equals(s.get(0).buttond(), new int[] { GRID, 6, 6, 249 }),
			"on: Configure-Charges sends INV_BUTTOND mode 249, the clicked slot twice, on the grid (" + s + ")");
		hoverCell(6);
		s = click(0);
		check(s.size() == 1 && Arrays.equals(s.get(0).buttond(), new int[] { GRID, 6, 6, 240 }),
			"on: the sceptre's left click is still the first Withdraw entry (" + s + ")");
		hoverCell(0);
		check(texts().indexOf("Configure-Charges") < 0, "on: an obj the content does not charge has no Configure-Charges (" + texts() + ")");
		hoverSide(6);
		check(texts().indexOf("Configure-Charges") < 0 && texts().startsWith("Deposit 1 @lre@Warped sceptre"),
			"on: the sceptre in the pack beside the bank has no Configure-Charges (" + texts() + ")");

		// A rune pouch in the pack beside the bank: Configure and Empty under the Deposit entries, modes
		// 250 and 251 on the pack slot. The bank's grid is the main panel and the pack the side one, as
		// they are when bank_main and bank_side are open together.
		int wasViewport = client.viewportInterfaceId;
		int wasSidebar = client.sidebarInterfaceId;
		client.viewportInterfaceId = grid.layer;
		client.sidebarInterfaceId = SIDE_ROOT;
		hoverSide(7);
		check(texts().equals("Deposit 1 @lre@Rune pouch / Deposit 5 @lre@Rune pouch / Deposit 10 @lre@Rune pouch / Deposit X @lre@Rune pouch / Deposit All @lre@Rune pouch / Configure @lre@Rune pouch / Empty @lre@Rune pouch / Examine @lre@Rune pouch"),
			"on: a rune pouch in the pack beside the bank has Configure and Empty under the Deposit entries (" + texts() + ")");
		hoverSide(7);
		s = click(5);
		check(s.size() == 1 && Arrays.equals(s.get(0).buttond(), new int[] { SIDE, 7, 7, 250 }),
			"on: Configure sends INV_BUTTOND mode 250, the pack slot twice, on bank_side:inv (" + s + ")");
		hoverSide(8);
		s = click(6);
		check(s.size() == 1 && Arrays.equals(s.get(0).buttond(), new int[] { SIDE, 8, 8, 251 }),
			"on: Empty on the divine rune pouch sends INV_BUTTOND mode 251 (" + s + ")");
		hoverSide(7);
		s = click(0);
		check(s.size() == 1 && Arrays.equals(s.get(0).buttond(), new int[] { SIDE, 7, 7, 240 }),
			"on: the pouch's left click is still the first Deposit entry (" + s + ")");
		hoverSide(6);
		check(texts().indexOf("Configure @") < 0 && texts().indexOf("Empty @") < 0,
			"on: an item that is not a rune pouch has neither (" + texts() + ")");
		// a bag: Empty and no Configure
		int wasObj = side.invSlotObjId[8];
		side.invSlotObjId[8] = HERB_SACK + 1;
		hoverSide(8);
		check(texts().endsWith("Deposit All @lre@Herb sack / Empty @lre@Herb sack / Examine @lre@Herb sack") && texts().indexOf("Configure") < 0,
			"on: a bag in the pack beside the bank has Empty and no Configure (" + texts() + ")");
		hoverSide(8);
		s = click(5);
		check(s.size() == 1 && Arrays.equals(s.get(0).buttond(), new int[] { SIDE, 8, 8, 251 }),
			"on: Empty on a bag sends INV_BUTTOND mode 251 (" + s + ")");
		side.invSlotObjId[8] = wasObj;
		client.sidebarInterfaceId = -1;
		hoverSide(7);
		check(texts().indexOf("Configure @") < 0 && texts().indexOf("Empty @") < 0,
			"on: with the pack not the side panel (the pouch panel is up in its place), the pouch has neither (" + texts() + ")");
		client.sidebarInterfaceId = SIDE_ROOT;
		client.viewportInterfaceId = ROOT;
		hoverSide(7);
		check(texts().indexOf("Configure @") < 0 && texts().indexOf("Empty @") < 0,
			"on: with the bank not the main panel (a deposit box), the pouch has neither (" + texts() + ")");
		// WEAR AND WIELD BESIDE THE BANK. The content makes the pack interactable (bank_side.if), and
		// of the item's own options the pack offers only the ones that put it on, under the Deposit
		// entries: no Eat, Rub, Drop or Use. Wield is the ordinary OPHELD2 on bank_side:inv.
		boolean wasInteractable = side.interactable;
		side.interactable = true;
		client.viewportInterfaceId = grid.layer;
		client.sidebarInterfaceId = SIDE_ROOT;
		hoverSide(9);
		check(texts().equals("Deposit 1 @lre@Rune scimitar / Deposit 5 @lre@Rune scimitar / Deposit 10 @lre@Rune scimitar / Deposit X @lre@Rune scimitar / Deposit All @lre@Rune scimitar / Wield @lre@Rune scimitar / Examine @lre@Rune scimitar"),
			"wear: a sword in the pack beside the bank offers Wield under the Deposit entries, and not Rub or Drop (" + texts() + ")");
		hoverSide(9);
		s = click(5);
		String opheld = "";
		if (s.size() == 1 && s.get(0).op == 24) {
			Packet p = s.get(0).p();
			opheld = p.g2_alt1() + "," + p.g2_alt1() + "," + p.g2_alt2();
		}
		check(opheld.equals(SIDE + "," + WEAR_SWORD + ",9"),
			"wear: Wield sends OPHELD2 (24) on bank_side:inv - com, obj, slot " + SIDE + "," + WEAR_SWORD + ",9 (" + s + " -> " + opheld + ")");
		hoverSide(9);
		s = click(0);
		check(s.size() == 1 && Arrays.equals(s.get(0).buttond(), new int[] { SIDE, 9, 9, 240 }),
			"wear: the sword's left click is still the first Deposit entry (" + s + ")");
		hoverSide(10);
		check(texts().equals("Deposit 1 @lre@Lobster / Deposit 5 @lre@Lobster / Deposit 10 @lre@Lobster / Deposit X @lre@Lobster / Deposit All @lre@Lobster / Eat @lre@Lobster / Examine @lre@Lobster"),
			"eat: food beside the bank offers Eat under the Deposit entries, and no Drop (" + texts() + ")");
		hoverSide(10);
		s = click(5);
		boolean eat = false;
		for (Sent one : s) {
			eat |= one.op == OPHELD1; // beside ANTICHEAT_OPLOGIC5 (126), which the client adds now and then
		}
		check(eat, "eat: Eat sends OPHELD1 (" + OPHELD1 + ") (" + s + ")");
		hoverSide(13);
		check(texts().equals("Deposit 1 @lre@Prayer potion(4) / Deposit 5 @lre@Prayer potion(4) / Deposit 10 @lre@Prayer potion(4) / Deposit X @lre@Prayer potion(4) / Deposit All @lre@Prayer potion(4) / Drink @lre@Prayer potion(4) / Examine @lre@Prayer potion(4)"),
			"drink: a potion beside the bank offers Drink, and not its Empty (" + texts() + ")");
		// the bank settings' Item options unticked: only the Deposit entries
		client.varps[BankOsrs.VARP_ITEM_OPS_OFF] = 1;
		hoverSide(9);
		String offSword = texts();
		hoverSide(10);
		String offFood = texts();
		client.varps[BankOsrs.VARP_ITEM_OPS_OFF] = 0;
		check(offSword.indexOf("Wield") < 0 && offFood.indexOf("Eat") < 0 && offFood.startsWith("Deposit 1 @lre@Lobster") && offFood.endsWith("Examine @lre@Lobster"),
			"settings: with Item options unticked the pack beside the bank offers only Deposit and Examine (" + offSword + " | " + offFood + ")");
		hoverSide(11);
		check(texts().indexOf("Hold @lre@Greegree") > 0, "wear: a greegree's Hold is offered (" + texts() + ")");
		hoverSide(12);
		check(texts().indexOf("Check") < 0, "wear: Check is not an option that puts it on, so it is left out (" + texts() + ")");
		hoverSide(5);
		check(texts().indexOf("Drop") < 0 && texts().indexOf("Use") < 0,
			"wear: an item with no options of its own gets no Drop or Use beside the bank (" + texts() + ")");
		client.objSelected = 1;
		client.objSelectedInterface = SIDE;
		client.objSelectedSlot = 10;
		hoverSide(9);
		check(texts().indexOf("Use ") < 0 && texts().startsWith("Deposit 1 @lre@Rune scimitar"),
			"wear: an item picked up for Use cannot be used on one beside the bank (" + texts() + ")");
		client.objSelected = 0;
		// THE DEPOSIT BOX: its pack is in the main panel, with Deposit options, and the bank is not open
		client.viewportInterfaceId = SIDE_ROOT;
		client.sidebarInterfaceId = -1;
		hoverSide(9);
		String boxSword = texts();
		hoverSide(10);
		String boxFood = texts();
		check(boxSword.indexOf("Wield @lre@Rune scimitar") > 0 && boxSword.indexOf("Rub") < 0 && boxSword.indexOf("Drop") < 0
			&& boxFood.indexOf("Eat @lre@Lobster") > 0 && boxFood.indexOf("Drop") < 0,
			"deposit box: its pack offers Wield and Eat under the Deposit entries, and no Rub or Drop (" + boxSword + " | " + boxFood + ")");
		client.sidebarInterfaceId = SIDE_ROOT;
		// The same interactable pack with the bank not the main panel - Equipment Stats' pack - keeps
		// every option the item has.
		client.viewportInterfaceId = ROOT;
		hoverSide(9);
		check(texts().indexOf("Wield @lre@Rune scimitar") >= 0 && texts().indexOf("Rub @lre@Rune scimitar") >= 0 && texts().indexOf("Drop @lre@Rune scimitar") >= 0,
			"wear: with the bank closed, an interactable pack offers all of the item's options (" + texts() + ")");
		side.interactable = wasInteractable;

		client.viewportInterfaceId = wasViewport;
		client.sidebarInterfaceId = wasSidebar;

		// placeholders and fillers keep their one option
		hoverCell(1);
		check(texts().equals("Release @lre@Obj 102 / Examine @lre@Obj 102"), "on: a placeholder still offers only Release (" + texts() + ")");
		s = click(0);
		check(s.size() == 1 && s.get(0).op == 3 && Arrays.equals(s.get(0).body, inv377(3, 102, GRID, 1)), "on: ...which is INV_BUTTON1 on its slot, as before (" + s + ")");
		hoverCell(2);
		check(texts().equals("Clear @lre@Bank filler / Examine @lre@Bank filler"), "on: a bank filler's option reads Clear, as Old School's (" + texts() + ")");
		s = click(0);
		check(s.size() == 1 && s.get(0).op == 3 && Arrays.equals(s.get(0).body, inv377(3, BankOsrs.FILLER_OBJ, GRID, 2)), "on: ...and is INV_BUTTON1 like Release (" + s + ")");

		// how many rows: nine entries, Examine and Cancel in the viewport's 20; seven and two in the sidebar's 15
		hoverCell(0);
		int bankRows = client.menuSize + 1;
		hoverSide(5);
		int sideRows = client.menuSize + 1;
		check(bankRows <= (334 - 22) / 15 && bankRows == 10, "the full Withdraw menu is " + bankRows + " rows with Cancel; the viewport shows " + (334 - 22) / 15 + " without scrolling");
		check(sideRows <= (261 - 22) / 15, "the full Deposit menu is " + sideRows + " rows with Cancel; the sidebar shows " + (261 - 22) / 15 + " without scrolling");

		// the tab buttons, on
		setCounts(new int[] { 2, 0, 3, 0, 0, 0, 0, 0, 1 });
		tabRows = "";
		for (int k = 0; k <= 9; k++) {
			hover(tabX(k) + 5, TAB_Y + 5);
			String want;
			if (k == 0) {
				want = "View all items / Release placeholders";
			} else if (k == 1 || k == 3 || k == 9) {
				want = "View tab " + k + " / Collapse tab / Release placeholders";
			} else {
				want = "View tab " + k;
			}
			if (!texts().equals(want)) {
				tabRows += " [tab " + k + ": " + texts() + "]";
			}
			if (client.bankTabHovered != k) {
				tabRows += " hovered" + k + "=" + client.bankTabHovered;
			}
		}
		check(tabRows.isEmpty(), "on: View on top, then Collapse tab and Release placeholders on a tab with items; All has Release only; an empty tab has View alone" + tabRows);
		String tabModes = "";
		for (int k = 0; k <= 9; k++) {
			hover(tabX(k) + 5, TAB_Y + 5);
			int n = client.menuSize;
			for (int i = 0; i < n; i++) {
				hover(tabX(k) + 5, TAB_Y + 5);
				String text = client.menuOption[n - 1 - i];
				s = click(i);
				int[] want = null;
				if (text.equals("Collapse tab")) {
					want = new int[] { GRID, 0, 0, 110 + k };
				} else if (text.equals("Release placeholders")) {
					want = new int[] { GRID, 0, 0, 120 + k };
				}
				if (want == null) {
					if (s.size() != 1 || s.get(0).op != 79) {
						tabModes += " [" + k + " View " + s + "]";
					}
				} else if (s.size() != 1 || !Arrays.equals(s.get(0).buttond(), want)) {
					tabModes += " [" + k + " " + text + " " + s + "]";
				}
			}
		}
		check(tabModes.isEmpty(), "on: Collapse tab k is mode 110 + k, Release placeholders 120 + k (120 on All), on the grid with slot 0; View is still IF_BUTTON" + tabModes);
		int keep = grid.invSlotObjId[0];
		grid.invSlotObjId[0] = 0;
		hover(tabX(1) + 5, TAB_Y + 5);
		String empty = texts();
		hover(tabX(0) + 5, TAB_Y + 5);
		empty += " | " + texts();
		grid.invSlotObjId[0] = keep;
		check(empty.equals("View tab 1 | View all items"), "on: with an empty bank there is no slot 0 to send, so no tab rows (" + empty + ")");

		// drops, on
		Component.types[INCIN_LAYER].hide = true;
		hover(INCIN_X + 5, INCIN_Y + 5);
		check(!client.bankIncinHovered, "on: a hidden incinerator (switched off in the settings) is not a target");
		Component.types[INCIN_LAYER].hide = false;
		hover(INCIN_X + 5, INCIN_Y + 5);
		check(client.bankIncinHovered, "on: the incinerator, shown, is a target");
		mark();
		drop(5, INCIN_X + 5, INCIN_Y + 5);
		s = sent();
		check(s.size() == 1 && Arrays.equals(s.get(0).buttond(), new int[] { GRID, 5, 5, 222 }), "on: dropped on the incinerator: mode 222, the item's slot twice (" + s + ")");
		check(grid.invSlotObjId[5] == 107 && grid.invSlotObjCount[5] == 3, "on: ...and nothing moved on the client: the server only loads it");
		check(!client.bankIncinHovered, "on: ...and the target is forgotten once used");
		dropFrom(SIDE, 0, INCIN_X + 5, INCIN_Y + 5);
		s = sent();
		check(s.isEmpty(), "on: the pack's items cannot be dropped on the incinerator (" + s + ")");
		String drops = "";
		for (int k = 0; k <= 9; k++) {
			drop(3, tabX(k) + 5, TAB_Y + 5);
			s = sent();
			if (s.size() != 1 || !Arrays.equals(s.get(0).buttond(), new int[] { GRID, 3, 3, 100 + k })) {
				drops += " tab" + k + "=" + s;
			}
		}
		check(drops.isEmpty(), "on: dropped on tab k: mode 100 + k, tab 9 is 109" + drops);
		drop(3, GRID_X + 38 * 4 + 10, GRID_Y + 10);
		s = sent();
		check(s.size() == 1 && Arrays.equals(s.get(0).buttond(), new int[] { GRID, 3, 4, 0 }), "on: slot onto slot is still mode 0 (" + s + ")");
		swaps = "";
		for (int a = 0; a <= 10; a++) {
			for (int b = -1; b <= 10; b++) {
				client.sendBankTabOntoTab(a, b);
				s = sent();
				int want = BankOsrs.tabOntoTab(a, b);
				if ((want >= 0) != (s.size() == 1) || want >= 0 && !Arrays.equals(s.get(0).buttond(), new int[] { GRID, 0, 0, want })) {
					swaps += " " + a + ">" + b + "=" + s;
				}
			}
		}
		check(swaps.isEmpty(), "on: tab onto tab for every pair 1..9 sends its mode on the grid with slot 0; nothing else sends" + swaps);
		client.bankGridCom = -1;
		client.sendBankTabOntoTab(9, 1);
		s = sent();
		client.bankGridCom = GRID;
		check(s.isEmpty(), "on: no tab drag goes before the server has named the grid");

		client.bankSearchText = "obj";
		client.chatbackInputOpen = 4;
		hover(tabX(9) + 5, TAB_Y + 5);
		click(0);
		check(client.bankSearchText.isEmpty(), "on: tab 9's button closes a search, like the other tabs");
		sent();
	}

	static void setInvOp(Component com, int op, String text) {
		setInvOpRaw(com, op, text);
	}

	/** IF_SETINVOP through the client's own handler. */
	static void setInvOpRaw(Component com, int op, String text) {
		Packet p = new Packet(new byte[200]);
		p.p2(com.id);
		p.p1(op);
		p.pjstr(text);
		p.p1(10);
		feedDirect(8, Arrays.copyOf(p.data, p.pos));
	}

	/** The 377 INV_BUTTON1..5 body for (obj, com, slot), written the way the 377 client wrote it. */
	static byte[] inv377(int opcode, int obj, int com, int slot) {
		Packet p = new Packet(new byte[6]);
		if (opcode == 3) {
			p.p2_alt2(obj);
			p.p2(com);
			p.p2(slot);
		} else if (opcode == 177) {
			p.p2_alt2(slot);
			p.p2_alt1(obj);
			p.p2_alt1(com);
		} else if (opcode == 91) {
			p.p2_alt1(obj);
			p.p2_alt3(slot);
			p.p2(com);
		} else if (opcode == 231) {
			p.p2_alt3(com);
			p.p2_alt1(slot);
			p.p2(obj);
		} else {
			p.p2_alt3(slot);
			p.p2_alt3(obj);
			p.p2_alt1(com);
		}
		return p.data;
	}

	static void drop(int slot, int x, int y) {
		dropFrom(GRID, slot, x, y);
	}

	/** An item drag from (com, slot) let go at (x, y): the hover rebuilt, then the release. */
	static void dropFrom(int com, int slot, int x, int y) {
		client.objDragInterfaceId = com;
		client.objDragSlot = slot;
		hover(x, y);
		client.releaseObjDrag();
	}

	// ------------------------------------------------------------------ 4

	static final class Layout {
		int[] c = new int[9];
		int main;
		int occupied;
		int[] start = new int[10];

		Layout(Random rng, int tabs) {
			for (int k = 0; k < tabs; k++) {
				c[k] = rng.nextInt(6) == 0 ? 0 : 1 + rng.nextInt(rng.nextBoolean() ? 6 : 30);
			}
			this.main = rng.nextInt(5) == 0 ? 0 : rng.nextInt(45);
			fill();
		}

		Layout(int[] c, int main) {
			System.arraycopy(c, 0, this.c, 0, c.length);
			this.main = main;
			fill();
		}

		void fill() {
			for (int k = 0; k < 9; k++) {
				start[k + 1] = start[k] + c[k];
			}
			this.occupied = start[9] + main;
		}

		/** The All view in Old School's order: the main tab, then tab 1..9. */
		List<int[]> blocks() {
			List<int[]> b = new ArrayList<int[]>();
			b.add(new int[] { start[9], occupied });
			for (int k = 0; k < 9; k++) {
				b.add(new int[] { start[k], start[k + 1] });
			}
			return b;
		}

		/** IF_SETINVBREAKS as the server sends them for the All view. */
		int[] serverBreaks() {
			int[] brk = new int[8];
			for (int k = 1; k < 8; k++) {
				brk[k - 1] = start[k];
			}
			brk[7] = c[8] > 0 ? start[8] : start[9];
			return brk;
		}

		public String toString() {
			return "tabs " + Arrays.toString(c) + " main " + main;
		}
	}

	/** The cell map the 377 client built, copied from Component.rebuildCellMap before phase 3. */
	static int[][] map377(int width, int cells, int first, int count, int[] breaks) {
		boolean windowed = count >= 0;
		boolean broken = false;
		if (breaks != null) {
			for (int b : breaks) {
				if (b > 0) {
					broken = true;
				}
			}
		}
		if (!windowed && !broken) {
			return null;
		}
		int[] map = new int[cells];
		int[] rule = new int[cells];
		int[] drop = new int[cells];
		Arrays.fill(map, -1);
		Arrays.fill(drop, -1);
		int f = windowed ? first : 0;
		int n = windowed ? count : cells;
		int cell = 0;
		for (int slot = f; slot < f + n && cell < cells; slot++) {
			if (broken) {
				for (int i = 0; i < breaks.length; i++) {
					if (breaks[i] == slot && slot > f) {
						if (cell % width != 0) {
							int pad = cell + width - cell % width;
							while (cell < pad && cell < cells) {
								drop[cell] = slot - 1;
								cell++;
							}
						}
						if (cell < cells) {
							rule[cell] = 1;
						}
					}
				}
			}
			if (cell >= cells) {
				break;
			}
			drop[cell] = slot;
			map[cell++] = slot;
		}
		return new int[][] { map, rule, drop };
	}

	/** The main-first All view as the spec states it, built independently of the client. */
	static int[][] mapOsrs(int width, int cells, Layout l) {
		int[] map = new int[cells];
		int[] rule = new int[cells];
		int[] drop = new int[cells];
		Arrays.fill(map, -1);
		Arrays.fill(drop, -1);
		int cell = 0;
		int last = -1;
		for (int[] b : l.blocks()) {
			if (b[0] >= b[1]) {
				continue;
			}
			if (last >= 0) {
				while (cell % width != 0) {
					drop[cell++] = last;
				}
				rule[cell] = 1;
			}
			for (int s = b[0]; s < b[1]; s++) {
				map[cell] = s;
				drop[cell] = s;
				cell++;
			}
			last = b[1] - 1;
		}
		return new int[][] { map, rule, drop };
	}

	static int[][] of(Component g) {
		if (g.invCellSlot == null) {
			return null;
		}
		int[] rule = new int[g.invCellBreak.length];
		for (int i = 0; i < rule.length; i++) {
			rule[i] = g.invCellBreak[i] ? 1 : 0;
		}
		return new int[][] { g.invCellSlot.clone(), rule, g.invCellDrop.clone() };
	}

	static boolean same(int[][] a, int[][] b) {
		if (a == null || b == null) {
			return a == b;
		}
		return Arrays.equals(a[0], b[0]) && Arrays.equals(a[1], b[1]) && Arrays.equals(a[2], b[2]);
	}

	static String diff(int[][] got, int[][] want) {
		if (got == null || want == null) {
			return got == null ? "null map" : "map where there should be none";
		}
		String[] names = { "slot", "rule", "drop" };
		for (int a = 0; a < 3; a++) {
			for (int i = 0; i < got[a].length; i++) {
				if (got[a][i] != want[a][i]) {
					return names[a] + "[" + i + "] = " + got[a][i] + ", want " + want[a][i];
				}
			}
		}
		return "";
	}

	static void stock(Component grid, Layout l, Random rng) {
		Arrays.fill(grid.invSlotObjId, 0);
		Arrays.fill(grid.invSlotObjCount, 0);
		for (int s = 0; s < l.occupied; s++) {
			int roll = rng.nextInt(20);
			if (roll == 0) {
				grid.invSlotObjId[s] = BankOsrs.FILLER_OBJ + 1;
			} else {
				grid.invSlotObjId[s] = 1 + rng.nextInt(2000) + 1;
				grid.invSlotObjCount[s] = roll < 3 ? 0 : 1 + rng.nextInt(1000);
			}
		}
	}

	static void allView() throws Exception {
		objTable();
		Component g = new Component();
		g.type = 2;
		g.width = 12;
		g.height = 126;
		g.invSlotObjId = new int[1410];
		g.invSlotObjCount = new int[1410];
		int cells = g.width * g.height;
		Random rng = new Random(20261204);
		List<Layout> layouts = new ArrayList<Layout>();
		for (int i = 0; i < 400; i++) {
			layouts.add(new Layout(rng, rng.nextInt(10)));
		}
		layouts.add(new Layout(new int[] { 3, 1, 12, 5, 7, 2, 9, 4, 6 }, 17)); // nine tabs
		layouts.add(new Layout(new int[] { 12, 12, 12, 12, 12, 12, 12, 12, 12 }, 12)); // every block a whole row
		layouts.add(new Layout(new int[] { 0, 0, 0, 0, 5, 0, 0, 0, 0 }, 0)); // one tab, nothing else
		layouts.add(new Layout(new int[] { 0, 0, 0, 0, 0, 0, 0, 0, 0 }, 9)); // no tabs
		layouts.add(new Layout(new int[] { 0, 0, 0, 0, 0, 0, 0, 0, 0 }, 0)); // an empty bank
		layouts.add(new Layout(new int[] { 1, 1, 1, 1, 1, 1, 1, 1, 1 }, 1)); // ten one-item blocks

		int nine = 0;
		String bad = "";
		String badOff = "";
		String badTabs = "";
		String badProps = "";
		for (Layout l : layouts) {
			boolean allNine = true;
			for (int k = 0; k < 9; k++) {
				allNine &= l.c[k] > 0;
			}
			if (allNine) {
				nine++;
			}
			// on, the All view
			g.invSearch = null;
			g.invBreaks = l.serverBreaks();
			g.invWindowFirst = 0;
			g.invWindowCount = l.occupied;
			g.invTabCounts = l.c.clone();
			g.rebuildCellMap();
			int[][] got = of(g);
			int[][] want = mapOsrs(g.width, cells, l);
			if (!same(got, want) && bad.length() < 400) {
				bad += " [" + l + ": " + diff(got, want) + "]";
			}
			badProps += props(got, l, g.width);
			// off: exactly the 377 map
			g.invTabCounts = null;
			g.rebuildCellMap();
			if (!same(of(g), map377(g.width, cells, 0, l.occupied, l.serverBreaks())) && badOff.length() < 400) {
				badOff += " [" + l + ": " + diff(of(g), map377(g.width, cells, 0, l.occupied, l.serverBreaks())) + "]";
			}
			// on, each tab's own view: what the 377 map makes of that window
			for (int k = 1; k <= 9; k++) {
				g.invTabCounts = l.c.clone();
				g.invWindowFirst = l.start[k - 1];
				g.invWindowCount = l.c[k - 1];
				g.invBreaks = new int[8];
				g.rebuildCellMap();
				int[][] tab = of(g);
				int[][] ref = map377(g.width, cells, l.start[k - 1], l.c[k - 1], new int[8]);
				if (!same(tab, ref) && badTabs.length() < 400) {
					badTabs += " [" + l + " tab " + k + ": " + diff(tab, ref) + "]";
				}
			}
		}
		check(nine >= 5, "the layouts include " + nine + " with all nine tabs in use");
		check(bad.isEmpty(), layouts.size() + " layouts: the All view is the main tab first, then tabs 1..9, each block on a fresh row with a rule above it" + bad);
		check(badProps.isEmpty(), "...every occupied slot in exactly one cell, every block starting a row, the padding aimed at its block's last item, nothing after the last" + badProps);
		check(badOff.isEmpty(), "with no tab counts (the switch off) the map is the 377 map, from the server's breaks, cell for cell" + badOff);
		check(badTabs.isEmpty(), "a tab's own view is unchanged by the switch: the 377 map of that tab's window" + badTabs);

		// a search still wins
		Layout l = layouts.get(400);
		g.invTabCounts = l.c.clone();
		g.invWindowFirst = 0;
		g.invWindowCount = l.occupied;
		stock(g, l, rng);
		g.invSearch = "obj 1";
		g.rebuildCellMap();
		int[][] search = of(g);
		g.invTabCounts = null;
		g.rebuildCellMap();
		check(same(search, of(g)), "a bank search builds its own map over every tab, the switch or not");
		g.invSearch = null;

		// the window decides All, not %banktab: a stale tab-3 window under the All varp is still tab 3
		g.invTabCounts = l.c.clone();
		g.invWindowFirst = l.start[2];
		g.invWindowCount = l.c[2];
		check(!g.invAllView(), "a tab's window is not the All view, whatever %banktab says on the client");
		g.invWindowFirst = 0;
		g.invWindowCount = l.occupied;
		check(g.invAllView(), "the All view's window [0, occupied) is");
		// a window that does not start at 0 is never All, however long: the main tab's own window
		// [tabbed, occupied) on a bank whose main tab outnumbers every tab put together
		int tabbed = 0;
		for (int k = 0; k < l.c.length; k++) {
			tabbed += l.c[k];
		}
		g.invWindowFirst = Math.max(1, tabbed);
		g.invWindowCount = tabbed + 1000;
		check(!g.invAllView(), "a window starting past slot 0 is not the All view, however many slots it shows");
		g.invWindowCount = -1;
		check(!g.invAllView(), "an unwindowed grid is left to the 377 map");

		// every slot, clicked through the client
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display: the click-every-slot pass needs a Client");
			return;
		}
		newClient();
		objTable();
		world();
		Component grid = Component.types[GRID];
		client.bankGridCom = GRID;
		for (int op = 6; op <= 14; op++) {
			setInvOp(grid, op, FULL_OPS[op - 6]);
		}
		String clicks = "";
		String pads = "";
		int clicked = 0;
		List<Layout> some = new ArrayList<Layout>(layouts.subList(400, layouts.size()));
		some.addAll(layouts.subList(0, 25));
		for (Layout lay : some) {
			for (int pass = 0; pass < 2; pass++) {
				boolean on = pass == 1;
				setSwitch(on);
				setCounts(lay.c);
				stock(grid, lay, rng);
				grid.invBreaks = lay.serverBreaks();
				grid.invWindowFirst = 0;
				grid.invWindowCount = lay.occupied;
				client.syncBankTabCounts(grid);
				grid.rebuildCellMap();
				int[] map = grid.invCellSlot == null ? null : grid.invCellSlot.clone();
				int[] dropMap = grid.invCellDrop == null ? null : grid.invCellDrop.clone();
				for (int s = 0; s < lay.occupied; s++) {
					int cell = -1;
					for (int i = 0; map != null && i < map.length; i++) {
						if (map[i] == s) {
							cell = i;
						}
					}
					if (cell < 0) {
						clicks += " [" + lay + (on ? " on" : " off") + " slot " + s + " has no cell]";
						continue;
					}
					hoverCell(cell);
					List<Sent> got = click(0);
					boolean ok = got.size() == 1 && client.hoveredSlot == s;
					if (ok && grid.invSlotObjCount[s] == 0) {
						ok = got.get(0).op == 3 && got.get(0).p().g2_alt2() >= 0 && slot1(got.get(0)) == s;
					} else if (ok && on) {
						ok = Arrays.equals(got.get(0).buttond(), new int[] { GRID, s, s, 240 });
					} else if (ok) {
						ok = got.get(0).op == 3 && slot1(got.get(0)) == s;
					}
					if (!ok && clicks.length() < 400) {
						clicks += " [" + lay + (on ? " on" : " off") + " slot " + s + " cell " + cell + ": " + got + " hovered " + client.hoveredSlot + "]";
					}
					clicked++;
				}
				// every padding cell is a drop target for its block's last item, through the hit test
				for (int cell = 0; dropMap != null && cell < dropMap.length; cell++) {
					if (map[cell] >= 0 || dropMap[cell] < 0) {
						continue;
					}
					hoverCell(cell);
					if (!(client.hoveredSlot == dropMap[cell] && client.hoveredSlotPad && client.menuSize == 0) && pads.length() < 400) {
						pads += " [" + lay + " cell " + cell + ": hovered " + client.hoveredSlot + " pad " + client.hoveredSlotPad + "]";
					}
				}
			}
		}
		check(clicked > 1000 && clicks.isEmpty(), clicked + " slots clicked, on and off: each cell's left click names exactly its slot (mode 240 on, INV_BUTTON1 off; a placeholder's Release either way)" + clicks);
		check(pads.isEmpty(), "every padding cell, through the hit test, aims a drop at its block's last item and has no menu" + pads);

		// a drop on padding sends 220 with that block's last real slot - the main block first now
		Layout nineTabs = layouts.get(400);
		setSwitch(true);
		setCounts(nineTabs.c);
		stock(grid, nineTabs, rng);
		grid.invWindowFirst = 0;
		grid.invWindowCount = nineTabs.occupied;
		client.syncBankTabCounts(grid);
		grid.rebuildCellMap();
		int mainPad = nineTabs.main; // the main block is 17 items, so cells 17..23 pad it
		mark();
		client.objDragInterfaceId = GRID;
		client.objDragSlot = 0;
		hoverCell(mainPad);
		client.releaseObjDrag();
		List<Sent> s = sent();
		check(s.size() == 1 && Arrays.equals(s.get(0).buttond(), new int[] { GRID, 0, nineTabs.occupied - 1, 220 }),
			"on: dropped on the padding after the main block (first now): 220 with the main tab's last slot " + (nineTabs.occupied - 1) + " (" + s + ")");
	}

	static int slot1(Sent s) {
		Packet p = s.p();
		p.g2_alt2();
		p.g2();
		return p.g2();
	}

	/** Properties the main-first map must have, checked without reference to how it is built. */
	static String props(int[][] m, Layout l, int width) {
		if (m == null) {
			return " [" + l + ": no map]";
		}
		int[] seen = new int[1410];
		int lastCell = -1;
		for (int i = 0; i < m[0].length; i++) {
			if (m[0][i] >= 0) {
				seen[m[0][i]]++;
				lastCell = i;
				if (m[0][i] >= l.occupied) {
					return " [" + l + ": cell " + i + " shows unoccupied slot " + m[0][i] + "]";
				}
				if (m[2][i] != m[0][i]) {
					return " [" + l + ": cell " + i + " drops elsewhere]";
				}
			}
		}
		for (int s = 0; s < l.occupied; s++) {
			if (seen[s] != 1) {
				return " [" + l + ": slot " + s + " in " + seen[s] + " cells]";
			}
		}
		for (int[] b : l.blocks()) {
			if (b[0] >= b[1]) {
				continue;
			}
			for (int i = 0; i < m[0].length; i++) {
				if (m[0][i] == b[0] && i % width != 0) {
					return " [" + l + ": block from slot " + b[0] + " starts at column " + i % width + "]";
				}
			}
		}
		for (int i = lastCell + 1; i < m[2].length; i++) {
			if (m[2][i] != -1) {
				return " [" + l + ": cell " + i + " after the last item is a drop target]";
			}
		}
		if (l.main > 0 && m[0][0] != l.start[9]) {
			return " [" + l + ": the first cell is slot " + m[0][0] + ", not the main tab's first " + l.start[9] + "]";
		}
		return "";
	}

	// ------------------------------------------------------------------ 5

	static Socket clientSide;
	static Socket serverSide;
	static OutputStream toClient;

	static void connect() throws Exception {
		ServerSocket ss = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
		clientSide = new Socket(InetAddress.getLoopbackAddress(), ss.getLocalPort());
		serverSide = ss.accept();
		ss.close();
		toClient = serverSide.getOutputStream();
		client.stream = new ClientStream(clientSide, client);
		client.ptype = -1;
		client.randomIn = null;
		client.in = new Packet(new byte[50000]);
	}

	/** Server packets through the client's real packet loop. */
	static void feed(byte[] bytes) throws Exception {
		toClient.write(bytes);
		toClient.flush();
		long until = System.currentTimeMillis() + 5000;
		while (client.stream.available() < bytes.length && System.currentTimeMillis() < until) {
			Thread.sleep(2);
		}
		int n = 0;
		while (client.readPacket() && n < 1000) {
			n++;
		}
		if (client.stream == null || !client.ingame || client.ptype != -1) {
			check(false, "the packet loop took " + n + " packets without dropping the connection (ptype " + client.ptype + ")");
		}
	}

	static byte[] frame(int op, byte[] body) {
		int len = Protocol.SERVERPROT_LENGTH[op];
		java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
		o.write(op);
		if (len == -1) {
			o.write(body.length);
		} else if (len == -2) {
			o.write(body.length >> 8);
			o.write(body.length);
		} else if (len != body.length) {
			throw new IllegalStateException("op " + op + " is " + len + " bytes, not " + body.length);
		}
		o.write(body, 0, body.length);
		return o.toByteArray();
	}

	/** Used before a socket exists: hand the client a packet straight from a byte array. */
	static void feedDirect(int op, byte[] body) {
		try {
			if (client.stream == null) {
				connect();
			}
			feed(frame(op, body));
		} catch (Exception e) {
			check(false, "fed packet " + op + " (" + e + ")");
		}
	}

	static byte[] window(int com, int first, int count) {
		Packet p = new Packet(new byte[6]);
		p.p2(com);
		p.p2(first);
		p.p2(count);
		return frame(4, p.data);
	}

	static byte[] breaks(int com, int[] b) {
		Packet p = new Packet(new byte[18]);
		p.p2(com);
		for (int v : b) {
			p.p2(v);
		}
		return frame(7, p.data);
	}

	static byte[] varpSmall(int varp, int value) {
		Packet p = new Packet(new byte[3]);
		p.p2_alt2(varp);
		p.p1_alt3(value);
		return frame(182, p.data);
	}

	static byte[] varpBatch(int[] ids, int[] values) {
		Packet p = new Packet(new byte[4 + ids.length * 6]);
		p.p2(0);
		p.p2(ids.length);
		for (int i = 0; i < ids.length; i++) {
			p.p2(ids[i]);
			p.p4(values[i]);
		}
		return frame(114, Arrays.copyOf(p.data, p.pos));
	}

	static byte[] counts(Layout l) {
		int[] ids = new int[9];
		int[] values = new int[9];
		for (int k = 1; k <= 9; k++) {
			ids[k - 1] = BankOsrs.countVarp(k);
			values[k - 1] = l.c[k - 1];
		}
		return varpBatch(ids, values);
	}

	static void packets() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		newClient();
		objTable();
		world();
		connect();
		Component grid = Component.types[GRID];
		Component parent = Component.types[LAYER];
		Random rng = new Random(9);
		Layout l = new Layout(new int[] { 3, 1, 12, 5, 7, 2, 9, 4, 6 }, 17);
		stock(grid, l, rng);
		int cells = grid.width * grid.height;

		// a server without phase 2: counts (sent, say, by a newer engine on old content), the window, breaks
		feed(counts(l));
		feed(window(GRID, 0, l.occupied));
		feed(breaks(GRID, l.serverBreaks()));
		check(client.bankGridCom == GRID, "IF_SETINVWINDOW names the grid");
		check(same(of(grid), map377(12, cells, 0, l.occupied, l.serverBreaks())), "no switch: the All view is the server's order and breaks, as today");
		int scrollOff = parent.scroll;

		// the order the server sends on every open: ops, counts, window, breaks, and the switch LAST
		feed(varpSmall(BankOsrs.VARP_SWITCH, 1));
		check(client.bankOsrsOn(), "VARP_SMALL 2567 = 1 turns the switch on");
		check(same(of(grid), mapOsrs(12, cells, l)), "...and the grid redraws main tab first the moment it arrives, without waiting for a window");
		int last = -1;
		for (int i = 0; i < grid.invCellSlot.length; i++) {
			if (grid.invCellSlot[i] >= 0) {
				last = i;
			}
		}
		int want = grid.field741 + (last / 12 + 1) * (6 + 32);
		check(parent.scroll == Math.max(want, parent.height), "...and the scroll layer is re-fitted to the rows it uses (" + parent.scroll + ", want " + want + "; was " + scrollOff + ")");

		// a second open: window, breaks, then the switch again (unchanged, so no varp change)
		parent.scroll = 0;
		feed(window(GRID, 0, l.occupied));
		check(parent.scroll == Math.max(want, parent.height), "a later window re-fits the scroll layer to the main-first rows, not to its own item count (" + parent.scroll + ")");
		feed(breaks(GRID, l.serverBreaks()));
		check(same(of(grid), mapOsrs(12, cells, l)), "...and it and its breaks keep the main-first map; the breaks are ignored in the All view");

		// a tab and back
		feed(window(GRID, l.start[2], l.c[2]));
		feed(breaks(GRID, new int[8]));
		check(same(of(grid), map377(12, cells, l.start[2], l.c[2], new int[8])), "tab 3's window: tab 3 alone, as today");
		feed(window(GRID, 0, l.occupied));
		check(same(of(grid), mapOsrs(12, cells, l)), "back to All: main first again");

		// a count changes: a deposit into tab 2 moved everything after it along one
		Layout l2 = new Layout(new int[] { 3, 2, 12, 5, 7, 2, 9, 4, 6 }, 17);
		stock(grid, l2, rng);
		feed(counts(l2));
		feed(window(GRID, 0, l2.occupied));
		check(same(of(grid), mapOsrs(12, cells, l2)), "a count varp and the new window: the map follows (tab 2 one longer)");
		Layout l4 = new Layout(new int[] { 3, 2, 12, 5, 7, 2, 9, 4, 0 }, 23);
		feed(counts(l4));
		check(same(of(grid), mapOsrs(12, cells, l4)), "a count varp on its own (tab 9 emptied into the main tab) rebuilds the map");
		Layout l3 = new Layout(new int[] { 4, 2, 12, 5, 7, 2, 9, 4, 0 }, 22);
		feed(counts(l3));
		check(same(of(grid), mapOsrs(12, cells, l3)), "...and so does one of tabs 1..8's (tab 1 took one from the main tab)");

		// the switch goes off again (a later login to a server without it): the 377 map comes back
		feed(varpSmall(BankOsrs.VARP_SWITCH, 0));
		check(!client.bankOsrsOn() && grid.invTabCounts == null, "VARP_SMALL 2567 = 0: off, and the grid forgets the counts");
		feed(breaks(GRID, l3.serverBreaks()));
		check(same(of(grid), map377(12, cells, 0, l3.occupied, l3.serverBreaks())), "...and draws the server's order again");

		// the login: the client keeps varps across a logout, so the switch is zeroed there
		File root = new File(System.getProperty("dp.root", "."));
		String src = read(new File(root, "src/main/java/jagex2/client/Client.java"));
		int at = src.indexOf("java.util.Arrays.fill(this.varpSent, false);");
		int next = src.indexOf("this.ingame = true;", at);
		String login = at < 0 || next < 0 ? "" : src.substring(at, next);
		check(login.contains("this.varps[BankOsrs.VARP_SWITCH] = 0;") && login.contains("this.bankOsrsVarpChanged();"),
			"a fresh login zeroes the switch and drops the grid's counts, so its first arrival on this server is a change");
		client.varps[BankOsrs.VARP_SWITCH] = 1;
		client.varpSent[BankOsrs.VARP_SWITCH] = false;
		client.bankOsrsVarpChanged();
		check(!client.bankOsrsOn() && grid.invTabCounts == null, "a switch at 1 that this login has not sent is off");

		// a search still starts at the top of the list (the re-fit this phase shares with it)
		feed(varpSmall(BankOsrs.VARP_SWITCH, 1));
		parent.field713 = 76;
		client.bankSearchText = "obj";
		client.applyBankSearch();
		check(parent.field713 == 0, "a bank search scrolls the list to the top, as before (" + parent.field713 + ")");
		client.bankSearchText = "";
		client.applyBankSearch();
		clientSide.close();
		serverSide.close();

		// the switch and the counts before the grid is known (a login's varps), then the first window
		newClient();
		world();
		connect();
		grid = Component.types[GRID];
		stock(grid, l, rng);
		feed(counts(l));
		feed(varpSmall(BankOsrs.VARP_SWITCH, 1));
		check(client.bankGridCom == -1, "(no window yet, so no grid to redraw)");
		feed(window(GRID, 0, l.occupied));
		check(same(of(grid), mapOsrs(12, cells, l)), "switch and counts first, window after: the first window already draws main tab first");
		clientSide.close();
		serverSide.close();
	}
}
