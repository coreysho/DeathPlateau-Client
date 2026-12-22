package jagex2.client.plugin.builtin;

import jagex2.client.MenuSwaps;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.ConfigList;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.MenuBuilt;
import jagex2.client.plugin.event.SettingsMenuOpening;

/**
 * Left-click swaps: shift-right-click a thing and pick what left-clicking it should do.
 *
 * Three parts, and each one is a different piece of the plugin API doing the job a chunk of
 * Client.java used to:
 *
 *   SETTING a swap  - SettingsMenuOpening, the shift-right-click menu. The rows were 60 lines of
 *                     menu building in buildSwapMenu(); they are the loops below now.
 *   APPLYING one    - MenuBuilt, every frame the mouse is over something. The pick is unchanged,
 *                     including which rule beats which, because that is the behaviour people
 *                     have and not a thing to improve while moving it.
 *   REVIEWING them  - a ConfigList on this plugin's page in the sidebar, in place of the F10
 *                     panel. The panel was 150 lines of drawing, hit-testing and scrolling.
 *
 * And RuneLite's Menu Entry Swapper's two bank settings, "Bank withdraw shift-click" and "Bank
 * deposit shift-click" (bankWithdrawShiftClick, bankDepositShiftClick): with Shift held, the
 * amount chosen there is the left click on an item in the bank, or in the inventory beside it. In
 * the Old School bank only (varp 2567), whose full menus have every amount on them.
 *
 * The rules themselves still live in MenuSwaps, in the file they always did: a player's swaps
 * survive this change because nothing about how they are stored has moved.
 */
@PluginDescriptor(
	name = "Left-click swaps",
	description = "Menu entry swapper: Shift-right-click something to choose what left-clicking it does",
	key = "menu-swapper",
	enabledByDefault = true,
	legacySetting = "menu_swapper",
	apiLevel = 23
)
public final class MenuSwapperPlugin extends Plugin {

	/**
	 * Colour the row a swap put at the top, so a player can see which one it was.
	 *
	 * THE ONE THING THIS PLUGIN COULD NOT DO BEFORE level 6 existed. A swap is invisible by
	 * design - the whole point is that the option is simply there under the left button - and
	 * that is also what makes a wrong swap hard to find: the menu looks normal and the click
	 * does the wrong thing. Colouring the promoted row answers "is this mine" without changing
	 * what any row says or does.
	 */
	@ConfigItem(keyName = "colourSwapped", name = "Colour the row a swap promoted")
	public boolean colourSwapped = false;

	@ConfigItem(keyName = "swapColour", name = "That colour", colour = true)
	public String swapColour = "00FFFF";

	@ConfigItem(keyName = "announce", name = "Say so in chat when a swap is set or removed",
		description = "Off is quieter; the swaps list on this page still shows them")
	public boolean announce = true;

	/**
	 * RuneLite's ShiftWithdrawMode, in its order: what Shift makes the left click on a bank item.
	 * Each is a row of the content's full Withdraw menu (bankRow), Placeholder included.
	 */
	@ConfigItem(keyName = "bankWithdrawShiftClick", name = "Bank withdraw shift-click",
		description = "With Shift held, left-clicking an item in the bank does this.",
		choices = { "Off", "Withdraw-1", "Withdraw-5", "Withdraw-10", "Withdraw-X", "Withdraw-All",
			"Withdraw-All-but-1", "Placeholder" })
	public String bankWithdrawShiftClick = "Off";

	/**
	 * RuneLite's ShiftDepositMode, less what this bank does not have: the inventory beside the bank
	 * offers only amounts (no Eat or Wield there), and the content's Deposit menu has no All-but-1.
	 */

	@ConfigItem(keyName = "bankDepositShiftClick", name = "Bank deposit shift-click",
		description = "With Shift held, left-clicking an item in your inventory at the bank does this.",
		choices = { "Off", "Deposit-1", "Deposit-5", "Deposit-10", "Deposit-X", "Deposit-All" })
	public String bankDepositShiftClick = "Off";

	protected void startUp() {
		this.addConfigList("Swaps", new ConfigList() {

			public int size() {
				return MenuSwaps.count();
			}

			public String label(int index) {
				return MenuSwaps.verb(index) + " on " + (MenuSwaps.isAny(index)
					? "any " + MenuSwaps.kindLabel(index)
					: MenuSwaps.target(index));
			}

			public String detail(int index) {
				return MenuSwaps.kindLabel(index);
			}

			/**
			 * Cycling a rule widens it to every target of its kind, and cycling again removes it
			 * - which is what the F10 panel's click did, kept because "this, then anything like
			 * this, then nothing" is a sensible way round a list with one button.
			 */
			public String action(int index) {
				return MenuSwaps.isAny(index) ? "Any" : "This one";
			}

			public void onAction(int index) {
				MenuSwaps.cycle(index);
			}

			public void onRemove(int index) {
				MenuSwaps.remove(MenuSwaps.kindTag(index), MenuSwaps.target(index));
			}

			public String emptyMessage() {
				return "Shift-right-click something in game and pick a left-click for it.";
			}
		});
	}

	// ------------------------------------------------------------------ setting a swap

	@Subscribe
	public void onSettingsMenuOpening(SettingsMenuOpening event) {
		this.addWalkHereRows(event);
		this.addSwapRows(event);
		this.addResetRows(event);
	}

	/**
	 * "Left-click Walk here on X" - a rule that makes a thing un-clickable, which is the one
	 * people reach for most. Only where walking is on offer at all.
	 *
	 * Deduped on the target rather than the option: several options share one target, and one of
	 * these per option would say the same thing three times.
	 */
	private void addWalkHereRows(SettingsMenuOpening event) {
		if (!event.isWorldMenu()) {
			return;
		}
		for (int i = 0; i < event.getTargets().size(); i++) {
			final SettingsMenuOpening.Target target = event.getTargets().get(i);
			// A player standing on the tile already produced a real "Walk here @whi@Name" option,
			// so that target has a row from addSwapRows; a second would say the same thing.
			if (target.verb.equalsIgnoreCase(MenuSwaps.WALK) || this.seenBefore(event, i)) {
				continue;
			}
			event.addRow("Left-click " + MenuSwaps.WALK + " @" + target.kind + "@" + target.name,
				new Runnable() {

					public void run() {
						MenuSwapperPlugin.this.set(target.kind, target.name, MenuSwaps.WALK);
					}
				});
		}
	}

	/**
	 * One row per option the ordinary menu offered, in the order it offered them.
	 *
	 * Once per kind, name and verb: two goblins under the cursor are two targets since API 22
	 * (they differ by npcIndex), and a swap is about the name, so the second would say the same.
	 */
	private void addSwapRows(SettingsMenuOpening event) {
		for (int i = 0; i < event.getTargets().size(); i++) {
			final SettingsMenuOpening.Target target = event.getTargets().get(i);
			if (this.seenVerbBefore(event, i)) {
				continue;
			}
			event.addRow("Left-click " + target.verb + " @" + target.kind + "@" + target.name,
				new Runnable() {

					public void run() {
						MenuSwapperPlugin.this.set(target.kind, target.name, target.verb);
					}
				});
		}
	}

	/** Only for targets that actually have a swap - offering to undo nothing is noise. */
	private void addResetRows(SettingsMenuOpening event) {
		for (int i = 0; i < event.getTargets().size(); i++) {
			final SettingsMenuOpening.Target target = event.getTargets().get(i);
			if (MenuSwaps.exact(target.kind, target.name) < 0 || this.seenBefore(event, i)) {
				continue;
			}
			event.addRow("Reset left-click @" + target.kind + "@" + target.name, new Runnable() {

				public void run() {
					MenuSwaps.remove(target.kind, target.name);
					MenuSwapperPlugin.this.say(
						"Left-click on " + target.name + " is back to normal.");
				}
			});
		}
	}

	/** Whether an earlier target in the list is the same kind, name and verb as this one. */
	private boolean seenVerbBefore(SettingsMenuOpening event, int index) {
		SettingsMenuOpening.Target target = event.getTargets().get(index);
		for (int j = 0; j < index; j++) {
			SettingsMenuOpening.Target other = event.getTargets().get(j);
			if (other.kind.equals(target.kind) && other.name.equalsIgnoreCase(target.name)
				&& other.verb.equalsIgnoreCase(target.verb)) {
				return true;
			}
		}
		return false;
	}

	/** Whether an earlier target in the list is the same kind and name as this one. */
	private boolean seenBefore(SettingsMenuOpening event, int index) {
		SettingsMenuOpening.Target target = event.getTargets().get(index);
		for (int j = 0; j < index; j++) {
			SettingsMenuOpening.Target other = event.getTargets().get(j);
			if (other.kind.equals(target.kind) && other.name.equalsIgnoreCase(target.name)) {
				return true;
			}
		}
		return false;
	}

	private void set(String kind, String target, String verb) {
		if (MenuSwaps.add(kind, target, verb)) {
			this.say(verb + " is now the left-click on " + target + ".");
		} else {
			// NOT behind the switch: "nothing happened" needs a reason, and a full list is
			// the one case where silence would be a player pressing a row that does nothing.
			this.ctx.addChatMessage("You can only have " + MenuSwaps.MAX
				+ " left-click swaps. Remove one from the plugin's settings first.");
		}
	}

	// ------------------------------------------------------------------ applying one

	/**
	 * Moves the player's preferred entry into the left-click slot, with the menu fully built and
	 * already priority-sorted.
	 *
	 * The pick is the client's, unchanged: an exact target beats a wildcard, and between two of
	 * the same kind the one set first wins, so the order in the list is the order they apply.
	 */
	@Subscribe
	public void onMenuBuilt(MenuBuilt event) {
		// Shift held at the bank: the amount set above, before any swap of the player's - holding
		// Shift is the more specific ask of the two, as it is in RuneLite.
		if (this.shiftBankSwap(event.size)) {
			return;
		}
		if (event.size < 3 || MenuSwaps.count() == 0) {
			return;                                  // Cancel plus one option: nothing to choose
		}
		int best = -1;
		int bestRule = Integer.MAX_VALUE;
		boolean bestExact = false;

		// Where "Walk here" sits, for a walk-here rule to promote. It carries no target tag
		// (unless a player happens to be standing on the tile), so the scan below cannot find it.
		int walkAt = -1;
		for (int i = 1; i < event.size; i++) {
			if (this.ctx.isWalkHere(i)) {
				walkAt = i;
				break;
			}
		}

		// The TOP entry is scanned too, even though it is already the left-click: a walk-here
		// rule has to be able to demote it. "Make the Guard un-clickable" is exactly the case
		// where Attack is already the default. A normal rule naming the current default is a
		// no-op, caught by the best == top guard at the end.
		for (int i = 1; i < event.size; i++) {
			String option = this.ctx.getMenuOption(i);
			int at = MenuSwaps.tagAt(option);
			if (at < 0) {
				continue;
			}
			String kind = MenuSwaps.parseKind(option, at);
			String target = MenuSwaps.parseTarget(option, at);
			int rule = MenuSwaps.match(kind, target, MenuSwaps.parseVerb(option, at));
			int promote = i;

			// A walk-here rule is stored against the target but promotes the "Walk here" entry -
			// that is the point of it. Checked inside the same scan so it competes on the same
			// exact-beats-wildcard terms rather than overriding them or being overridden.
			if (walkAt >= 0) {
				int walkRule = MenuSwaps.match(kind, target, MenuSwaps.WALK);
				if (walkRule >= 0 && (rule < 0 || better(walkRule, rule))) {
					rule = walkRule;
					promote = walkAt;
				}
			}
			if (rule < 0) {
				continue;
			}
			boolean exact = !MenuSwaps.isAny(rule);
			if ((exact && !bestExact) || (exact == bestExact && rule < bestRule)) {
				best = promote;
				bestRule = rule;
				bestExact = exact;
			}
		}
		if (best < 0) {
			return;
		}
		this.ctx.setLeftClick(best);
		// COLOURED AFTER THE SWAP, because that is the order it reads in: set the left click,
		// then say which row it is.
		//
		// NOT BECAUSE THE OTHER ORDER WOULD BE WRONG. An earlier version of this comment said a
		// colour set before the swap "would land on whatever took its place", and that is not
		// true: setLeftClick is swapMenuEntries(best, getLeftClickIndex()), and that swaps
		// menuColour along with the option, the action and the three params - so a colour set on
		// best travels to the top with its row, and the top's old colour travels back. Both
		// orders leave the same two entries. The audit swapped them and no check moved, which is
		// how the claim came to be checked at all.
		if (this.colourSwapped) {
			this.ctx.setMenuColour(this.ctx.getLeftClickIndex(),
				PluginConfig.parseColour(this.swapColour));
		}
	}

	/**
	 * A chat line, unless the player has turned them off.
	 *
	 * The "you can only have 128" line deliberately does not come through here: that one is the
	 * answer to a row that did nothing, and a silent failure is the one thing worse than a
	 * chatty success.
	 */
	private void say(String message) {
		if (this.announce) {
			this.ctx.addChatMessage(message);
		}
	}

	// ------------------------------------------------------------------ shift-click at the bank

	/**
	 * The menu row a setting picks: "Withdraw-All-but-1" is the row "Withdraw All-but-1", as the
	 * content words it (bank_bar.rs2's ~bank_fullop_text), and "Off" is none.
	 */
	static String bankRow(String choice) {
		if (choice == null || choice.equals("Off")) {
			return null;
		}
		int dash = choice.indexOf('-');
		return dash < 0 ? choice : choice.substring(0, dash) + " " + choice.substring(dash + 1);
	}

	/**
	 * Promotes the chosen amount on the item under the cursor while Shift is held, and says whether
	 * it did. Which setting is by the item's component: the bank grid withdraws, the inventory
	 * beside it deposits. Nothing when the row is not on this item's menu (Placeholder with the
	 * padlock on, which leaves one anyway), so the click is the ordinary one.
	 */
	boolean shiftBankSwap(int size) {
		if (!this.ctx.isShiftHeld() || !this.ctx.isBankOpen() || !BankPlugin.osrsBank(this.ctx)) {
			return false;
		}
		int top = this.ctx.getLeftClickIndex();
		if (top < 1) {
			return false;
		}
		int com = this.ctx.getMenuParamC(top);
		String want = com == ItemPricesPlugin.BANK ? bankRow(this.bankWithdrawShiftClick)
			: com == ItemPricesPlugin.BANK_SIDE ? bankRow(this.bankDepositShiftClick) : null;
		if (want == null) {
			return false;
		}
		for (int i = size - 1; i >= 1; i--) {
			if (this.ctx.getMenuParamC(i) != com) {
				continue;
			}
			String option = this.ctx.getMenuOption(i);
			int at = option.indexOf(" @");
			if ((at < 0 ? option : option.substring(0, at)).equalsIgnoreCase(want)) {
				this.ctx.setLeftClick(i);
				// coloured as any swap is when that is switched on; 0 is the row's own colour
				this.ctx.setMenuColour(this.ctx.getLeftClickIndex(),
					this.colourSwapped ? PluginConfig.parseColour(this.swapColour) : 0);
				return true;
			}
		}
		return false;
	}

	/** Rule a beats rule b: an exact target first, then whichever was set earlier. */
	private static boolean better(int a, int b) {
		boolean exactA = !MenuSwaps.isAny(a);
		boolean exactB = !MenuSwaps.isAny(b);
		return exactA != exactB ? exactA : a < b;
	}
}
