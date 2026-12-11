package jagex2.client.plugin.builtin;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.ItemOverlay;
import jagex2.client.plugin.ItemSlot;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameStateChanged;

/**
 * How many charges a charged item has left, written on its picture in the bag and the worn tab.
 * RuneLite's Item Charges.
 *
 * TWO KINDS OF COUNT, as RuneLite has.
 * <ul>
 * <li>IN THE ID. A glory(3) is a different obj from a glory(4), so the count is a lookup:
 *     ItemChargeTable, generated from RuneLite's ItemWithCharge and this game's objs by
 *     tools/items/make_item_tables.py. Teleport jewellery, potions' doses, the watering can, the
 *     waterskin, the fungicide spray, the bellows, fruit baskets, sacks, Guthix rest and the
 *     imp-in-a-box.</li>
 * <li>IN A VARP. The amulet of chemistry, the ring of forging and the binding necklace keep their
 *     count on the player (varps herblore_chemistry_charges, ring_of_forging, necklace_of_binding).
 *     When the server sends those (ctx.isVarpSent, API 17) the count is the varp's, exact. When it
 *     does not - a server from before they were transmit=yes - the client counts from the chat
 *     lines the content says, as RuneLite does for the items it has no varp for. Until a line has
 *     said, that count is "?", as RuneLite's is. Kept per account in a file of the plugin's own,
 *     like the loot tracker's history.</li>
 * </ul>
 *
 * WHAT IS RUNELITE'S. The text, its place (small font, the slot's top left, under the stack
 * number) and its colours: white, the low warning colour at or under the low count, the very low
 * one at or under that. The settings, one per kind of item, the infoboxes for worn items, and a
 * notification when a ring of recoil shatters, a binding necklace disintegrates, a ring of forging
 * melts or an amulet of chemistry crumbles.
 *
 * WHAT IS LEFT OUT, because this game does not have it: the slaughter and expeditious bracelets;
 * the bracelet of clay, inoculation bracelet, dodgy necklace and amulet of bounty, whose charges
 * are kept by the server and not in the item's id; the explorer's ring's alchemy charges (its rings here have none), blood
 * essence and the chronicle. And the ring of recoil's COUNT: the content counts recoiled damage
 * and says nothing when it does, so any number after the first hit would be a guess - RuneLite
 * does not count it either, only notifies.
 */
@PluginDescriptor(
	name = "Item charges",
	description = "Shows the charges left on charged items, and says when one breaks",
	key = "item-charges",
	apiLevel = 17
)
public final class ItemChargesPlugin extends Plugin {

	// ------------------------------------------------------------------ the items counted from chat

	/** amulet_of_chemistry (pack/obj.pack:9479). */
	static final int AMULET_OF_CHEMISTRY = 11259;
	/** ring_of_forging (obj.pack:2569). */
	static final int RING_OF_FORGING = 2568;
	/** magic_emerald_necklace, "Binding necklace" (obj.pack:5522). */
	static final int BINDING_NECKLACE = 5521;
	/** ring_of_recoil (obj.pack:2551). */
	static final int RING_OF_RECOIL = 2550;

	/** ^chemistry_charges (skill_herblore/configs/amulet_of_chemistry.constant:2). */
	static final int CHEMISTRY_MAX = 5;
	/** The 140 ~lose_charge_ring_of_forging counts to (general/scripts/enchanted_jewellry/ring_of_forging.rs2:5). */
	static final int FORGING_MAX = 140;
	/** ^binding_necklace_max_charges (skill_runecraft/configs/runecraft.constant:29). */
	static final int BINDING_MAX = 16;

	/**
	 * The varps the three counts live in (pack/varp.pack), read whenever the server sends them. Each
	 * counts its own way: %herblore_chemistry_charges is the charges left, 0 for an amulet never
	 * worn (wearing one sets ^chemistry_charges); %ring_of_forging is the charges USED, 0 to 139;
	 * %necklace_of_binding is the charges left, 0 for a necklace never used. See {@link #fromVarp}.
	 */
	static final int VARP_CHEMISTRY = 1926;
	static final int VARP_FORGING = 291;
	static final int VARP_BINDING = 487;

	/** Keys in the per-account file. */
	static final String KEY_CHEMISTRY = "chemistry";
	static final String KEY_FORGING = "forging";
	static final String KEY_BINDING = "binding";

	// The lines, exactly as the content says them.

	/** Check, worn (skill_herblore/scripts/amulet_of_chemistry.rs2:67, ~pluralise in string_procs.rs2:9). */
	static final Pattern CHEMISTRY_CHECK = Pattern.compile("^Your amulet of chemistry has (\\d+) charges? left\\.$");
	/** A 4-dose potion made (amulet_of_chemistry.rs2:50). */
	static final String CHEMISTRY_USED = "Your amulet of chemistry helps you create a 4-dose potion.";
	/** The last charge, and the amulet gone (amulet_of_chemistry.rs2:48). */
	static final String CHEMISTRY_BREAK = "Your amulet of chemistry helps you create a 4-dose potion. It then crumbles to dust.";
	/** The ring's last charge (general/scripts/enchanted_jewellry/ring_of_forging.rs2:8). */
	static final String FORGING_BREAK = "Your Ring of Forging has melted.";
	/** An iron bar smelted, which is what spends a charge (skill_smithing/configs/smelting/smelting.struct:18). */
	static final String FORGING_USED = "You retrieve a bar of iron.";
	/** The necklace's last charge (skill_runecraft/scripts/runecraft_combo_runes.rs2:41). */
	static final String BINDING_BREAK = "Your Binding necklace has disintegrated.";
	/**
	 * Combination runes bound, which with the necklace on spends a charge and never fails
	 * (runecraft_combo_runes.rs2:82). The six runes it binds are runecraft_altars.rs2's; plain runes
	 * say "... into Air Runes." (runecraft.rs2:131) and are not this.
	 */
	static final Pattern BINDING_USED = Pattern.compile("^You bind the temple's power into (Mist|Dust|Mud|Smoke|Steam|Lava) rune\\.$");
	/** The ring's last recoil (general/scripts/enchanted_jewellry/ring_of_recoil.rs2:9). */
	static final String RECOIL_BREAK = "Your Ring of Recoil has shattered.";

	// ------------------------------------------------------------------ settings, after RuneLite's

	@ConfigItem(keyName = "veryLowWarningColor", name = "Very low warning colour",
		description = "The colour of the count when charges are very low.", colour = true)
	public String veryLowWarningColor = "FF0000";

	@ConfigItem(keyName = "lowWarningColor", name = "Low warning colour",
		description = "The colour of the count when charges are low.", colour = true)
	public String lowWarningColor = "FFFF00";

	@ConfigItem(keyName = "veryLowWarning", name = "Very low warning",
		description = "At or under this many charges the count is in the very low colour.")
	public int veryLowWarning = 1;

	@ConfigItem(keyName = "lowWarning", name = "Low warning",
		description = "At or under this many charges the count is in the low colour.")
	public int lowWarning = 2;

	@ConfigItem(keyName = "showTeleportCharges", name = "Teleport charges",
		description = "Glory, games necklace, ring of dueling, skills necklace and the other teleport jewellery.")
	public boolean showTeleportCharges = true;

	@ConfigItem(keyName = "showImpCharges", name = "Imp-in-a-box charges", description = "Imp-in-a-box charges.")
	public boolean showImpCharges = true;

	@ConfigItem(keyName = "showFungicideCharges", name = "Fungicide charges", description = "Fungicide spray charges.")
	public boolean showFungicideCharges = true;

	@ConfigItem(keyName = "showWateringCanCharges", name = "Watering can charges", description = "Watering can charges.")
	public boolean showWateringCanCharges = true;

	@ConfigItem(keyName = "showWaterskinCharges", name = "Waterskin charges", description = "Waterskin doses.")
	public boolean showWaterskinCharges = true;

	@ConfigItem(keyName = "showAbyssalBraceletCharges", name = "Abyssal bracelet charges",
		description = "Abyssal bracelet charges.")
	public boolean showAbyssalBraceletCharges = true;

	@ConfigItem(keyName = "showBellowCharges", name = "Bellows charges", description = "Ogre bellows charges.")
	public boolean showBellowCharges = true;

	@ConfigItem(keyName = "showBasketCharges", name = "Basket charges", description = "How much fruit is in a basket.")
	public boolean showBasketCharges = true;

	@ConfigItem(keyName = "showSackCharges", name = "Sack charges", description = "How many vegetables are in a sack.")
	public boolean showSackCharges = true;

	@ConfigItem(keyName = "showAmuletOfChemistryCharges", name = "Amulet of chemistry charges",
		description = "If it shows ?, Check it from the worn tab to start the count.")
	public boolean showAmuletOfChemistryCharges = true;

	@ConfigItem(keyName = "recoilNotification", name = "Ring of recoil notification",
		description = "Tell me when my ring of recoil shatters.")
	public boolean recoilNotification = false;

	@ConfigItem(keyName = "showBindingNecklaceCharges", name = "Binding necklace charges",
		description = "Counted from the combination runes you bind while wearing it.")
	public boolean showBindingNecklaceCharges = true;

	@ConfigItem(keyName = "bindingNotification", name = "Binding necklace notification",
		description = "Tell me when my binding necklace disintegrates.")
	public boolean bindingNotification = true;

	@ConfigItem(keyName = "showRingOfForgingCount", name = "Ring of forging charges",
		description = "Counted from the iron bars you smelt while wearing it.")
	public boolean showRingOfForgingCount = true;

	@ConfigItem(keyName = "ringOfForgingNotification", name = "Ring of forging notification",
		description = "Tell me when my ring of forging melts.")
	public boolean ringOfForgingNotification = true;

	@ConfigItem(keyName = "showInfoboxes", name = "Infoboxes",
		description = "A box for each worn item with charges, showing how many are left.")
	public boolean showInfoboxes = false;

	@ConfigItem(keyName = "showPotionDoseCount", name = "Potion doses", description = "Doses left in potions.")
	public boolean showPotionDoseCount = false;

	@ConfigItem(keyName = "showGuthixRestDoses", name = "Guthix rest doses", description = "Doses left in Guthix rest.")
	public boolean showGuthixRestDoses = true;

	@ConfigItem(keyName = "amuletOfChemistryNotification", name = "Amulet of chemistry notification",
		description = "Tell me when my amulet of chemistry crumbles.")
	public boolean amuletOfChemistryNotification = true;

	// ------------------------------------------------------------------ the counts

	/** The counts kept from chat, by key; absent is "not known yet". */
	final Map<String, Integer> tracked = new HashMap<String, Integer>();

	/** The account those belong to, "" before one is known. */
	String account = "";

	/**
	 * The ring of forging melted on this bar, so the "You retrieve a bar of iron." that follows it
	 * must not spend a charge off the NEXT ring (smelting.rs2:193 spends, then :214 says the bar).
	 */
	boolean forgingJustMelted;

	/** And the binding necklace, whose disintegrating line comes before its bind line (runecraft_combo_runes.rs2:41, :82). */
	boolean bindingJustBroke;

	/** Whether one of RuneLite's ItemChargeTable types is switched on. */
	boolean typeShown(String type) {
		if ("TELEPORT".equals(type)) {
			return this.showTeleportCharges;
		} else if ("BELLOWS".equals(type)) {
			return this.showBellowCharges;
		} else if ("FRUIT_BASKET".equals(type)) {
			return this.showBasketCharges;
		} else if ("FUNGICIDE_SPRAY".equals(type)) {
			return this.showFungicideCharges;
		} else if ("GUTHIX_REST".equals(type)) {
			return this.showGuthixRestDoses;
		} else if ("IMPBOX".equals(type)) {
			return this.showImpCharges;
		} else if ("POTION".equals(type)) {
			return this.showPotionDoseCount;
		} else if ("SACK".equals(type)) {
			return this.showSackCharges;
		} else if ("WATERCAN".equals(type)) {
			return this.showWateringCanCharges;
		} else if ("WATERSKIN".equals(type)) {
			return this.showWaterskinCharges;
		} else if ("ABYSSAL_BRACELET".equals(type)) {
			return this.showAbyssalBraceletCharges;
		}
		return false;
	}

	/**
	 * The charges to write on an obj: a count, -1 for "?" (counted from chat and not known yet), or
	 * Integer.MIN_VALUE for nothing at all - not a charged item, or its setting is off.
	 */
	int charges(int objId) {
		if (objId == AMULET_OF_CHEMISTRY) {
			return this.showAmuletOfChemistryCharges ? this.known(KEY_CHEMISTRY) : Integer.MIN_VALUE;
		}
		if (objId == RING_OF_FORGING) {
			return this.showRingOfForgingCount ? this.known(KEY_FORGING) : Integer.MIN_VALUE;
		}
		if (objId == BINDING_NECKLACE) {
			return this.showBindingNecklaceCharges ? this.known(KEY_BINDING) : Integer.MIN_VALUE;
		}
		int at = ItemChargeTable.find(objId);
		if (at < 0 || !this.typeShown(ItemChargeTable.TYPES[ItemChargeTable.TYPE[at]])) {
			return Integer.MIN_VALUE;
		}
		return ItemChargeTable.CHARGES[at];
	}

	/** The server's count when it sends the varp, else the one kept from chat (-1 for "?"). */
	private int known(String key) {
		int varp = varpOf(key);
		if (varp >= 0 && this.ctx != null && this.ctx.isVarpSent(varp)) {
			return fromVarp(key, this.ctx.getVarp(varp));
		}
		Integer value = this.tracked.get(key);
		return value == null ? -1 : value;
	}

	static int varpOf(String key) {
		if (KEY_CHEMISTRY.equals(key)) {
			return VARP_CHEMISTRY;
		}
		if (KEY_FORGING.equals(key)) {
			return VARP_FORGING;
		}
		return KEY_BINDING.equals(key) ? VARP_BINDING : -1;
	}

	/** The charges left, from what the varp holds (see VARP_CHEMISTRY). */
	static int fromVarp(String key, int value) {
		if (KEY_FORGING.equals(key)) {
			return Math.max(0, FORGING_MAX - value);
		}
		int max = KEY_CHEMISTRY.equals(key) ? CHEMISTRY_MAX : BINDING_MAX;
		return value <= 0 ? max : value;
	}

	/** RuneLite's getColor: the very low colour at or under it, then the low one, then white. */
	int colour(int charges) {
		if (charges <= this.veryLowWarning) {
			return PluginConfig.parseColour(this.veryLowWarningColor);
		}
		if (charges <= this.lowWarning) {
			return PluginConfig.parseColour(this.lowWarningColor);
		}
		return 0xFFFFFF;
	}

	/** RuneLite's text: the number, or "?" for a count not known yet. */
	static String text(int charges) {
		return charges < 0 ? "?" : String.valueOf(charges);
	}

	// ------------------------------------------------------------------ the chat lines

	/** A game message: true when it changed a count (and so the sidebar needs painting). */
	boolean read(String raw) {
		String line = ChatMatcher.strip(raw).trim();
		Matcher check = CHEMISTRY_CHECK.matcher(line);
		if (check.matches()) {
			return this.set(KEY_CHEMISTRY, Integer.parseInt(check.group(1)));
		}
		if (line.equals(CHEMISTRY_BREAK)) {
			// the next amulet worn starts at five (player/scripts/equip.rs2:90, ~chemistry_on_equip)
			this.notifyIf(this.amuletOfChemistryNotification, line);
			return this.set(KEY_CHEMISTRY, CHEMISTRY_MAX);
		}
		if (line.equals(CHEMISTRY_USED)) {
			return this.spend(KEY_CHEMISTRY);
		}
		if (line.equals(FORGING_BREAK)) {
			this.forgingJustMelted = true;
			this.notifyIf(this.ringOfForgingNotification, line);
			return this.set(KEY_FORGING, FORGING_MAX);
		}
		if (line.equals(FORGING_USED)) {
			if (this.forgingJustMelted) {
				this.forgingJustMelted = false;
				return false;
			}
			return this.wearing(RING_OF_FORGING) && this.spend(KEY_FORGING);
		}
		if (line.equals(BINDING_BREAK)) {
			this.bindingJustBroke = true;
			this.notifyIf(this.bindingNotification, line);
			return this.set(KEY_BINDING, BINDING_MAX);
		}
		if (BINDING_USED.matcher(line).matches()) {
			if (this.bindingJustBroke) {
				this.bindingJustBroke = false;
				return false;
			}
			return this.wearing(BINDING_NECKLACE) && this.spend(KEY_BINDING);
		}
		if (line.equals(RECOIL_BREAK)) {
			this.notifyIf(this.recoilNotification, line);
			return false;
		}
		return false;
	}

	private boolean wearing(int objId) {
		return this.ctx != null && this.ctx.countWornObj(objId) > 0;
	}

	private boolean set(String key, int value) {
		Integer before = this.tracked.put(key, Math.max(0, value));
		this.save();
		return before == null || before.intValue() != value;
	}

	/** One charge off a count that is known; an unknown one stays "?". */
	private boolean spend(String key) {
		Integer value = this.tracked.get(key);
		if (value == null) {
			return false;
		}
		return this.set(key, Math.max(0, value - 1));
	}

	/** The last notification sent, for the test: a desktop notification cannot be read back. */
	String lastNotified;

	private void notifyIf(boolean wanted, String line) {
		if (!wanted) {
			return;
		}
		this.lastNotified = line;
		if (this.ctx != null) {
			// the line is already in the chatbox, so a desktop notification and no second chat line
			this.ctx.notifyDesktop("Item charges", line);
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (event.type != 0 || event.message == null) {
			return;
		}
		this.claimAccount();
		if (this.read(event.message)) {
			this.ctx.requestSidebarRedraw();
		}
	}

	// ------------------------------------------------------------------ per account

	/** The file an account's counts are kept in: a hash of the name, as the loot tracker's. */
	static String fileFor(String account) {
		return "charges-" + LootTrackerPlugin.fileFor(account).substring("loot-".length());
	}

	/** "chemistry=3\nforging=88\n" */
	String save(Map<String, Integer> counts) {
		StringBuilder out = new StringBuilder();
		for (String key : new String[] { KEY_CHEMISTRY, KEY_FORGING, KEY_BINDING }) {
			Integer value = counts.get(key);
			if (value != null) {
				out.append(key).append('=').append(value).append('\n');
			}
		}
		return out.toString();
	}

	static Map<String, Integer> load(String text) {
		Map<String, Integer> out = new HashMap<String, Integer>();
		if (text == null) {
			return out;
		}
		for (String line : text.split("\n")) {
			int eq = line.indexOf('=');
			if (eq <= 0) {
				continue;
			}
			try {
				out.put(line.substring(0, eq).trim(), Math.max(0, Integer.parseInt(line.substring(eq + 1).trim())));
			} catch (NumberFormatException garbled) {
				// a hand-edited line; the count goes back to "?"
			}
		}
		return out;
	}

	private void save() {
		if (this.account.length() > 0) {
			this.writeData(fileFor(this.account), this.save(this.tracked));
		}
	}

	/** The first moment a name is known, that account's counts come back. */
	void claimAccount() {
		if (this.ctx == null || !this.ctx.isLoggedIn() || this.account.length() > 0) {
			return;
		}
		String who = this.ctx.getPlayerName();
		if (who == null || who.length() == 0) {
			return;
		}
		this.account = who;
		Map<String, Integer> saved = load(this.readData(fileFor(who)));
		// a line that arrived before the name did wins over what was saved
		saved.putAll(this.tracked);
		this.tracked.clear();
		this.tracked.putAll(saved);
		this.ctx.requestSidebarRedraw();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (event.state == GameStateChanged.LOGIN_SCREEN) {
			this.save();
			this.tracked.clear();
			this.account = "";
			this.forgingJustMelted = false;
			this.bindingJustBroke = false;
		}
	}

	// ------------------------------------------------------------------ drawing

	/** On the bag and the worn tab, as RuneLite's showOnInventory and showOnEquipment. */
	final class Counts extends ItemOverlay {

		@Override
		public int shownOn() {
			return ItemSlot.IN_INVENTORY | ItemSlot.IN_EQUIPMENT;
		}

		@Override
		public void render(OverlayGraphics g, ItemSlot item) {
			int charges = ItemChargesPlugin.this.charges(item.itemId());
			if (charges == Integer.MIN_VALUE) {
				return;
			}
			// RuneLite: the small font, at (bounds.x - 1, bounds.y + 15), shadowed
			g.setFont(OverlayGraphics.FONT_SMALL);
			g.text(item.x() - 1, item.y() + 15, text(charges), ItemChargesPlugin.this.colour(charges));
		}
	}

	/** The worn tab's slots, and the box each charged one has on the info box row. */
	private final Map<Integer, InfoBox> boxes = new HashMap<Integer, InfoBox>();

	/** RuneLite's infoboxes: one per worn item with charges, its picture and its count. */
	void updateInfoBoxes() {
		int[] worn = this.showInfoboxes && this.ctx.isLoggedIn() ? this.ctx.getInvSlots(ItemSlot.WORN) : null;
		for (int slot = 0; slot < (worn == null ? 0 : worn.length); slot++) {
			int charges = worn[slot] < 0 ? Integer.MIN_VALUE : this.charges(worn[slot]);
			InfoBox box = this.boxes.get(slot);
			if (charges == Integer.MIN_VALUE) {
				if (box != null) {
					this.removeInfoBox(box);
					this.boxes.remove(slot);
				}
				continue;
			}
			if (box == null || box.getObjIcon() != worn[slot]) {
				if (box != null) {
					this.removeInfoBox(box);
				}
				String name = this.ctx.getObjName(worn[slot]);
				box = new InfoBox(name.length() == 0 ? "Item charges" : name).setObjIcon(worn[slot]);
				this.boxes.put(slot, box);
				this.addInfoBox(box);
			}
			box.setText(text(charges)).setTextColour(this.colour(charges));
		}
		if (worn == null) {
			for (InfoBox box : this.boxes.values()) {
				this.removeInfoBox(box);
			}
			this.boxes.clear();
		}
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		this.claimAccount();
		this.updateInfoBoxes();
	}

	@Override
	protected void startUp() {
		this.boxes.clear();
		this.addItemOverlay(new Counts());
	}

	@Override
	protected void shutDown() {
		this.save();
		this.boxes.clear();
		this.tracked.clear();
		this.account = "";
	}
}
