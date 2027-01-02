package jagex2.client;

/**
 * The OSRS bank, phase 3: the numbers the client and the content agree on.
 *
 * The content is DeathPlateau-Content's scripts/interface_bank (bank.constant holds "THE DRAG-MODE
 * TABLE", banktab.varp the varps). Everything a newer bank needs that the 377 packets have no room
 * for rides INV_BUTTOND's mode byte, in closed ranges that never overlap:
 *
 * <pre>
 *     0, 1      an ordinary drag, swap or insert                 (377)
 *     100..109  an item dropped on tab 0..9 (0 = All = main tab)  (109 needs the switch)
 *     111..119  Collapse tab 1..9                                (switch)
 *     120..129  Release placeholders: 120 every tab, 121..129    (switch)
 *     150..213  tab a onto tab b, a and b in 1..8                (377)
 *     220       dropped on the padding after a tab's items       (377)
 *     222       dropped on the incinerator                       (switch)
 *     224..231  tab 9 onto tab b = 1..8: 223 + b                 (switch)
 *     232..239  tab a = 1..8 onto tab 9: 231 + a                 (switch)
 *     240..248  entry n = 0..8 of the full menu (ops 6..14)      (switch)
 *     249       Configure-Charges on a BankCharges obj           (switch)
 *     250       Configure on a rune pouch in the pack            (switch)
 *     251       Empty on a rune pouch in the pack                (switch)
 * </pre>
 *
 * THE SWITCH is varp 2567, bank_osrs_client, which content that speaks this protocol sets to 1 on
 * every bank open. Every new behaviour is off unless it reads 1 or more AND the server has sent it
 * since this login: the client keeps varps across a logout, so a player who used a phase 2 world
 * and then logged in to one without it would otherwise still have it on.
 */
public final class BankOsrs {

	private BankOsrs() {
	}

	/** %bank_osrs_client. Never renumbered: the content gives it this id so the client can hardcode it. */
	public static final int VARP_SWITCH = 2567;
	/** %banktab, the tab on show; 0 = All. */
	public static final int VARP_TAB = 1154;
	/** %banktab_c1..c8 are 1155..1162. */
	public static final int VARP_TAB_C1 = 1155;
	/** %banktab_c9. */
	public static final int VARP_TAB_C9 = 2560;
	/** Nine numbered tabs, as Old School has. */
	public static final int TABS = 9;

	/** The tab buttons are clientcodes 207 (All) .. 216 (tab 9); a 377 client knew 207..215. */
	public static final int TAB_CODE_ALL = 207;
	public static final int TAB_CODE_LAST_377 = 215;
	public static final int TAB_CODE_LAST = 216;
	/** bank_main:bankincinbg. */
	public static final int INCINERATOR_CODE = 222;
	/** bank_main:bank, the grid. */
	public static final int GRID_CODE = 206;

	/** if_setinvop's ops for the full menu; 1..5 are the 377 menu. */
	public static final int FULLOP_FIRST = 6;
	public static final int FULLOP_LAST = 14;

	public static final int MODE_DROP_TAB = 100;
	public static final int MODE_COLLAPSE = 110;
	public static final int MODE_RELEASE = 120;
	public static final int MODE_TAB_SWAP = 150;
	public static final int MODE_INCINERATE = 222;
	public static final int MODE_TAB9_ONTO = 223;
	public static final int MODE_ONTO_TAB9 = 231;
	public static final int MODE_FULLOP = 240;
	/** Configure-Charges, on the clicked slot of the grid: the content asks how many (bank_charges.rs2). */
	public static final int MODE_CHARGES = 249;
	/** A rune pouch's Configure, on the clicked slot of the pack: the pouch panel (rune_pouch_bank.rs2). */
	public static final int MODE_POUCH_CONFIGURE = 250;

	/**
	 * An item option the pack offers while banking (Client.bankPackOps): Old School's "Eating in the
	 * Bank" - eat, drink, and put on. In the content Eat (246) and Drink (286) are an obj's first or
	 * second option and Wear (1,714), Wield (767), Hold (the greegrees) and Equip (the Rada's
	 * blessings) its first or second. Check, Play-With, Rub, Empty and the rest stay out, as Old School
	 * leaves them.
	 */
	public static boolean isBankItemOp(String op) {
		return op != null && (op.equalsIgnoreCase("Eat") || op.equalsIgnoreCase("Drink")
			|| op.equalsIgnoreCase("Wear") || op.equalsIgnoreCase("Wield")
			|| op.equalsIgnoreCase("Equip") || op.equalsIgnoreCase("Hold"));
	}

	/** The bank settings' Item options, OFF when 1 (content banktab.varp bank_inv_ops_off). Never renumber. */
	public static final int VARP_ITEM_OPS_OFF = 3351;
	/** A rune pouch's or a bag's Empty, on the clicked slot of the pack: everything in it into the bank. */
	public static final int MODE_POUCH_EMPTY = 251;

	/** rune_pouch and divine_rune_pouch (storage_items/configs/rune_pouch.obj). */
	public static final int RUNE_POUCH_OBJ = 8370;
	public static final int DIVINE_RUNE_POUCH_OBJ = 8371;

	/** Whether an obj is a rune pouch, which offers Configure and Empty in the bank's pack. */
	public static boolean isRunePouch(int obj) {
		return obj == RUNE_POUCH_OBJ || obj == DIVINE_RUNE_POUCH_OBJ;
	}

	/** herb_sack, seed_box, looting_bag and their open selves (storage_items/configs), then the small to giant essence pouches and the colossal one (rcu_pouch_*). */
	private static final int[] BAG_OBJS = { 8106, 8107, 8108, 8160, 8161, 8162, 5509, 5510, 5511, 5512, 5513, 5514, 5515, 15032, 15033 };
	/** coal_bag to fish_barrel_open, then fish_sack_barrel and its open self (gather_bags.obj). The fish sack between them holds nothing. */
	public static final int GATHER_BAG_FIRST = 15000;
	public static final int FISH_SACK_OBJ = 15009;
	public static final int GATHER_BAG_LAST = 15011;

	/** Whether an obj is a bag the bank can empty: Old School's herb sack, seed box, coal bag and the rest offer Empty alone. */
	public static boolean isBag(int obj) {
		for (int bag : BAG_OBJS) {
			if (obj == bag) {
				return true;
			}
		}
		return obj >= GATHER_BAG_FIRST && obj <= GATHER_BAG_LAST && obj != FISH_SACK_OBJ;
	}

	/** bank_filler. Old School calls its one option Clear. */
	public static final int FILLER_OBJ = 11900;

	/** Whether the server speaks the phase 2 bank: varp 2567 >= 1, sent since this login. */
	public static boolean on(int[] varps, boolean[] sent) {
		return varps != null && sent != null && sent[VARP_SWITCH] && varps[VARP_SWITCH] >= 1;
	}

	/** The highest tab-button clientcode the hover and search checks take. */
	public static int lastTabCode(boolean on) {
		return on ? TAB_CODE_LAST : TAB_CODE_LAST_377;
	}

	/** The count varp of numbered tab 1..9. */
	public static int countVarp(int tab) {
		return tab == TABS ? VARP_TAB_C9 : VARP_TAB_C1 + tab - 1;
	}

	/** Tab 1..9's item count, as the server last sent it. */
	public static int tabCount(int[] varps, int tab) {
		return varps[countVarp(tab)];
	}

	/** The nine tab counts, tab 1 first. */
	public static int[] tabCounts(int[] varps) {
		int[] c = new int[TABS];
		for (int k = 1; k <= TABS; k++) {
			c[k - 1] = tabCount(varps, k);
		}
		return c;
	}

	/**
	 * The mode byte for tab {@code from} dragged onto tab {@code to}, both 1..9, or -1 when the pair
	 * is not a gesture (the same tab, or not a numbered tab). Tabs 1..8 keep the 377 code.
	 */
	public static int tabOntoTab(int from, int to) {
		if (from < 1 || from > TABS || to < 1 || to > TABS || from == to) {
			return -1;
		}
		if (from == TABS) {
			return MODE_TAB9_ONTO + to;
		}
		if (to == TABS) {
			return MODE_ONTO_TAB9 + from;
		}
		return MODE_TAB_SWAP + (from - 1) * 8 + (to - 1);
	}

	/** The mode byte for full-menu op 6..14. */
	public static int fullOpMode(int op) {
		return MODE_FULLOP + op - FULLOP_FIRST;
	}
}
