package jagex2.client.plugin.builtin;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jagex2.client.BankOsrs;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.MenuBuilt;

/**
 * RuneLite's Bank plugin (runelite-client/.../plugins/bank/BankPlugin.java and BankConfig.java),
 * the parts this bank has a use for:
 *
 * <ul>
 * <li>VALUE SEARCH. Typed into the bank's own search box, {@code >1m}, {@code <100k}, {@code =5}
 *     or {@code 100k-1m}, optionally after {@code qty}, {@code ge}, {@code ha} or {@code alch}
 *     (and RuneLite's {@code i}/{@code per} for one of an item rather than the stack), shows the
 *     items whose STACK is worth that much - RuneLite's VALUE_SEARCH_PATTERN, word for word. There
 *     is no Grand Exchange here, so {@code ge} and no prefix at all are the store value Item prices
 *     shows as "Value", and {@code ha}/{@code alch} is high alchemy; like RuneLite, no prefix is the
 *     larger of the two. Anything else typed is the name search it always was, and an item whose
 *     name matches still shows (RuneLite adds the value test to the name test, never in place of
 *     it).</li>
 * <li>DISABLE LEFT-CLICK on Deposit inventory, Deposit worn items and the placeholder padlock,
 *     each its own setting and all off: left-clicking opens the menu, so the action is only ever
 *     chosen from it (BankConfig's rightClickBankInventory, rightClickBankEquip and
 *     rightClickPlaceholders).</li>
 * <li>THE SEARCH SHORTCUT, Ctrl+F unless changed (BankConfig's searchKeybind): opens the search
 *     box while the bank is open. Never while another text box has the keyboard, and a binding
 *     that types a character (a plain letter) not while a chat line is being typed either.</li>
 * </ul>
 *
 * The bank's value on its title stays where it already was, in Item prices. RuneLite's shift-click
 * Withdraw and Deposit are on the Left-click swaps plugin, where RuneLite has them (Menu Entry
 * Swapper).
 *
 * THE BUTTONS AND THE MENUS ARE THE OLD SCHOOL BANK'S, so those two parts only act while the
 * content says it speaks it - varp 2567, %bank_osrs_client, as every other piece of that bank in
 * the client (BankOsrs). The search and the shortcut work on any bank with the search box.
 */
@PluginDescriptor(
	name = "Bank",
	description = "Search the bank by value (>1m, ha<100k), keep the deposit and placeholder buttons off left-click, and a key to search",
	key = "bank",
	apiLevel = 23
)
public final class BankPlugin extends Plugin {

	// bank_main's buttons, from DeathPlateau-Content's pack/interface.pack. BankTest holds them to it.
	/** bank_main:bankdepinv, "Deposit inventory". */
	static final int DEPOSIT_INVENTORY = 19698;
	/** bank_main:bankdepworn, "Deposit worn items". */
	static final int DEPOSIT_WORN = 19700;
	/** bank_main:banklock, the padlock: "Always set placeholders". */
	static final int PLACEHOLDERS = 19694;
	/** bank_main:banklockrelease, under the padlock: "Release all placeholders". */
	static final int RELEASE_PLACEHOLDERS = 19693;

	@ConfigItem(keyName = "rightClickBankInventory", name = "Disable left-click bank inventory",
		description = "Deposit inventory only from its right-click menu.")
	public boolean rightClickBankInventory = false;

	@ConfigItem(keyName = "rightClickBankEquip", name = "Disable left-click bank equipment",
		description = "Deposit worn items only from its right-click menu.")
	public boolean rightClickBankEquip = false;

	@ConfigItem(keyName = "rightClickPlaceholders", name = "Disable left-click placeholders button",
		description = "The placeholder padlock only from its right-click menu.")
	public boolean rightClickPlaceholders = false;

	@ConfigItem(keyName = "searchKeybind", name = "Search shortcut",
		description = "Opens the bank search. Ctrl+F, Alt+, Shift+ and a key, or F1-F12. Empty for none.")
	public String searchKeybind = "Ctrl+F";

	/** Set on the input thread by the shortcut, acted on by the next frame on the game thread. */
	volatile boolean searchPending;

	protected void startUp() {
		this.searchPending = false;
	}

	protected void shutDown() {
		this.searchPending = false;
	}

	/** Whether the server speaks the Old School bank: varp 2567 at 1 or more, sent since this login. */
	static boolean osrsBank(PluginContext ctx) {
		return ctx.isVarpSent(BankOsrs.VARP_SWITCH) && ctx.getVarp(BankOsrs.VARP_SWITCH) >= 1;
	}

	// ------------------------------------------------------------------ value search

	private String lastSearch;
	private ValueQuery lastQuery;

	protected boolean matchesBankSearch(String search, int objId, long total) {
		if (search == null) {
			return false;
		}
		if (!search.equals(this.lastSearch)) {
			this.lastSearch = search;
			this.lastQuery = ValueQuery.parse(search);
		}
		// A filler is no item: RuneLite leaves it out of the bank's counts too.
		if (this.lastQuery == null || objId == BankOsrs.FILLER_OBJ) {
			return false;
		}
		int cache = this.ctx == null ? 0 : this.ctx.getObjValue(objId);
		return this.lastQuery.matches(valueEach(objId, cache), alchEach(objId, cache), total);
	}

	/** Item prices' "Value" for one: the store value, with coins and platinum tokens at face value. */
	static long valueEach(int objId, int cacheValue) {
		if (objId == ItemPricesPlugin.COINS) {
			return 1;
		}
		if (objId == ItemPricesPlugin.PLATINUM_TOKEN) {
			return 1000;
		}
		return Math.max(0, cacheValue);
	}

	/** Item prices' "HA" for one: what high alchemy pays, coins and tokens at face value. */
	static long alchEach(int objId, int cacheValue) {
		if (objId == ItemPricesPlugin.COINS || objId == ItemPricesPlugin.PLATINUM_TOKEN) {
			return valueEach(objId, cacheValue);
		}
		return LootTracker.highAlch(valueEach(objId, cacheValue));
	}

	/**
	 * One value search, parsed: RuneLite's BankPlugin.VALUE_SEARCH_PATTERN and valueSearch().
	 * Null from {@link #parse} for text that is not one, which is a name search.
	 */
	static final class ValueQuery {

		private static final String NUMBER = "[0-9]+(\\.[0-9]+)?[kmb]?";

		static final Pattern PATTERN = Pattern.compile("^(?<mode>qty|ge|ha|alch)?"
			+ " *(?<individual>i|iv|individual|per)?"
			+ " *(((?<op>[<>=]|>=|<=) *(?<num>" + NUMBER + "))|"
			+ "((?<num1>" + NUMBER + ") *- *(?<num2>" + NUMBER + ")))$", Pattern.CASE_INSENSITIVE);

		static final int VALUE = 0;
		static final int QTY = 1;
		static final int GE = 2;
		static final int HA = 3;

		final int mode;
		final boolean individual;
		/** ">", "<", "=", ">=" or "<=", or null for a range. */
		final String op;
		final long low;
		final long high;

		private ValueQuery(int mode, boolean individual, String op, long low, long high) {
			this.mode = mode;
			this.individual = individual;
			this.op = op;
			this.low = low;
			this.high = high;
		}

		static ValueQuery parse(String text) {
			if (text == null) {
				return null;
			}
			Matcher m = PATTERN.matcher(text);
			if (!m.matches()) {
				return null;
			}
			String modeText = m.group("mode");
			int mode = VALUE;
			if (modeText != null) {
				String lower = modeText.toLowerCase();
				mode = lower.equals("qty") ? QTY : lower.equals("ge") ? GE : HA;
			}
			boolean individual = m.group("individual") != null;
			String op = m.group("op");
			if (op != null) {
				long n = quantity(m.group("num"));
				return new ValueQuery(mode, individual, op, n, n);
			}
			return new ValueQuery(mode, individual, null, quantity(m.group("num1")), quantity(m.group("num2")));
		}

		/**
		 * "1.5m" as 1500000: digits, an optional fraction, and k, m or b (RuneLite's
		 * QuantityFormatter.parseQuantity). Exact - RuneLite's goes through a float - and held to
		 * a long, where a number too big for one is as good as infinite.
		 */
		static long quantity(String text) {
			String lower = text.toLowerCase();
			char last = lower.charAt(lower.length() - 1);
			long multiplier = last == 'k' ? 1000L : last == 'm' ? 1000000L : last == 'b' ? 1000000000L : 1L;
			String digits = multiplier == 1L ? lower : lower.substring(0, lower.length() - 1);
			BigDecimal value = new BigDecimal(digits).multiply(BigDecimal.valueOf(multiplier));
			if (value.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) >= 0) {
				return Long.MAX_VALUE;
			}
			return value.longValue();
		}

		/**
		 * Whether an item worth {@code valueEach} (store) and {@code alchEach} (high alchemy) each,
		 * of which the bank holds {@code total}, is what this asks for. The STACK is compared, as
		 * RuneLite compares it - "{@code >1m}" finds a million feathers - unless the query says
		 * {@code i}/{@code per}. A placeholder (a total of 0) is worth nothing and holds nothing.
		 */
		boolean matches(long valueEach, long alchEach, long total) {
			long qty = total <= 0 ? 0 : this.individual ? 1 : total;
			long ge = valueEach * qty;
			long ha = alchEach * qty;
			long value;
			switch (this.mode) {
				case QTY:
					value = qty;
					break;
				case GE:
					value = ge;
					break;
				case HA:
					value = ha;
					break;
				default:
					value = Math.max(ge, ha);
					break;
			}
			if (this.op == null) {
				return this.low <= value && value <= this.high;
			}
			if (this.op.equals(">")) {
				return value > this.low;
			}
			if (this.op.equals("<")) {
				return value < this.low;
			}
			if (this.op.equals(">=")) {
				return value >= this.low;
			}
			if (this.op.equals("<=")) {
				return value <= this.low;
			}
			return value == this.low;
		}
	}

	// ------------------------------------------------------------------ disable left-click

	@Subscribe
	public void onMenuBuilt(MenuBuilt event) {
		if (!this.rightClickBankInventory && !this.rightClickBankEquip && !this.rightClickPlaceholders) {
			return;
		}
		if (!this.ctx.isBankOpen() || !osrsBank(this.ctx)) {
			return;
		}
		// Any row, as RuneLite's onMenuShouldLeftClick: the padlock's menu is two rows, and either
		// one being there means the cursor is on the padlock.
		for (int i = 1; i < event.size; i++) {
			if (this.guarded(this.ctx.getMenuParamC(i))) {
				this.ctx.forceRightClick();
				return;
			}
		}
	}

	/** Whether a button's left click is switched off. A button's menu row carries its id in paramC. */
	boolean guarded(int com) {
		return com == DEPOSIT_INVENTORY && this.rightClickBankInventory
			|| com == DEPOSIT_WORN && this.rightClickBankEquip
			|| (com == PLACEHOLDERS || com == RELEASE_PLACEHOLDERS) && this.rightClickPlaceholders;
	}

	// ------------------------------------------------------------------ the search shortcut

	/** Modifier bits of a binding. */
	static final int CTRL = 1;
	static final int ALT = 2;
	static final int SHIFT = 4;

	/** AWT's VK_F1; F2 is one past it, and so on to F12. */
	private static final int VK_F1 = 112;

	/**
	 * A binding as {AWT key code, modifier bits}, or null for none: "Ctrl+F", "alt + f",
	 * "Ctrl+Shift+F", "F3", or a bare key as Key Remapping reads one ("F" alone, "`", "Space").
	 * The key is the key and not the character, so "F" is VK_F shifted or not; a modifier the
	 * binding does not name must not be held for it to count (RuneLite's Keybind.matches).
	 */
	static int[] keybind(String setting) {
		if (setting == null) {
			return null;
		}
		String[] parts = setting.trim().split("\\s*\\+\\s*", -1);
		int mods = 0;
		for (int i = 0; i < parts.length - 1; i++) {
			String mod = parts[i].trim().toLowerCase();
			if (mod.equals("ctrl") || mod.equals("control")) {
				mods |= CTRL;
			} else if (mod.equals("alt")) {
				mods |= ALT;
			} else if (mod.equals("shift")) {
				mods |= SHIFT;
			} else {
				return null;
			}
		}
		String key = parts[parts.length - 1].trim();
		int code = KeyRemappingPlugin.NONE;
		if (key.length() >= 2 && (key.charAt(0) == 'F' || key.charAt(0) == 'f')) {
			try {
				int n = Integer.parseInt(key.substring(1));
				code = n >= 1 && n <= 12 ? VK_F1 - 1 + n : KeyRemappingPlugin.NONE;
			} catch (NumberFormatException notAnFKey) {
				code = KeyRemappingPlugin.NONE;
			}
		} else {
			code = KeyRemappingPlugin.keyCode(key);
		}
		return code == KeyRemappingPlugin.NONE ? null : new int[] { code, mods };
	}

	/** Whether a binding is a key that types a character: no Ctrl or Alt, and not an F-key or Escape. */
	static boolean types(int[] bind) {
		return (bind[1] & (CTRL | ALT)) == 0 && !(bind[0] >= VK_F1 && bind[0] < VK_F1 + 12) && bind[0] != 27;
	}

	private String boundTo;
	private int[] bound;

	private int[] binding() {
		String setting = this.searchKeybind;
		if (setting == null ? this.boundTo != null : !setting.equals(this.boundTo)) {
			this.boundTo = setting;
			this.bound = keybind(setting);
		}
		return this.bound;
	}

	/**
	 * On the input thread: the shortcut, when the bank is open and nothing else is being typed, is
	 * swallowed and the next frame opens the search. Every other key, and this one at any other
	 * moment, goes through untouched.
	 */
	protected int remapKey(int code, int key, boolean pressed) {
		if (!pressed) {
			return key;
		}
		int[] bind = this.binding();
		if (bind == null || code != bind[0]) {
			return key;
		}
		int held = (this.ctx.isCtrlHeld() ? CTRL : 0) | (this.ctx.isAltHeld() ? ALT : 0) | (this.ctx.isShiftHeld() ? SHIFT : 0);
		if (held != bind[1]) {
			return key;
		}
		if (!this.ctx.isLoggedIn() || !this.ctx.isBankOpen() || this.ctx.isTextInputOpen()) {
			return key;
		}
		// A plain letter bound while a chat line is half typed is the next letter of it.
		if (types(bind) && this.ctx.getChatInput().length() > 0) {
			return key;
		}
		this.searchPending = true;
		return 0;
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		if (this.searchPending) {
			this.searchPending = false;
			this.ctx.openBankSearch();
		}
	}
}
