package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jagex2.client.plugin.BankTagTab;
import jagex2.client.plugin.BankView;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.ItemSlot;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.BankTagEvent;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.ItemMenuOpening;
import jagex2.client.plugin.event.ItemMenuOptionClicked;

/**
 * Tag bank items with labels and file them into tag tabs down the bank's left side. RuneLite's Bank
 * Tags, on the Old School bank.
 *
 * WHAT IS RUNELITE'S. Tags are free text, several to an item, standardised as RuneLite's are (trimmed,
 * lower case, no "<", ">", "/" or ":"), and belong to the item, so a note or a placeholder carries its
 * item's. "Edit-tags" on a bank item edits them as a comma list; "tag:food" in the bank search shows
 * only what is tagged food, and a plain search finds an item by a tag too. Tag tabs go down the left
 * of the bank under a new-tab button, with arrows when there are more than fit: click one to see its
 * items, drag an item onto one to tag it, drag a tab onto another to move it, and right-click for
 * Change icon, Enable/Disable layout, Export, Rename and Delete. A layout places a tab's items freely,
 * gaps and all, and shows an item the bank no longer holds faded. RuneLite's settings, its menu
 * wording and its export format, so a tab exported from RuneLite imports here.
 *
 * WHAT IS DIFFERENT. A tag tab is a VIEW: nothing in the bank moves to show one, and nothing is sent -
 * every item in it withdraws from its own real slot. The tabs are kept per account in a file of the
 * plugin's own, never on the server. This menu has no submenus and the chatbox no menu of choices, so
 * RuneLite's delete prompt is two rows ("Delete tag tab" keeps the tags, "Delete tab and tags" does
 * not) and a rename into an existing tag merges the two. Change icon asks for the item's name.
 */
@PluginDescriptor(
	name = "Bank tags",
	description = "Tag bank items and file them into tag tabs down the bank's left side",
	key = "bank-tags",
	enabledByDefault = true,
	apiLevel = 24
)
public final class BankTagsPlugin extends Plugin {

	// RuneLite's words
	static final String EDIT_TAGS = "Edit-tags";
	static final String REMOVE_TAG = "Remove-tag";
	static final String DUPLICATE = "Duplicate-item";
	static final String REMOVE_LAYOUT = "Remove-layout";
	static final String VIEW = "View tag tab";
	static final String CHANGE_ICON = "Change icon";
	static final String ENABLE_LAYOUT = "Enable layout";
	static final String DISABLE_LAYOUT = "Disable layout";
	static final String EXPORT = "Export tag tab";
	static final String RENAME = "Rename tag tab";
	static final String DELETE = "Delete tag tab";
	static final String DELETE_ALL = "Delete tab and tags";
	static final String NEW_TAB = "New tag tab";
	static final String IMPORT = "Import tag tab";

	static final String TAG_SEARCH = "tag:";

	// ------------------------------------------------------------------ settings, RuneLite's four

	@ConfigItem(keyName = "useTabs", name = "Use Tag Tabs", description = "Show the tag tabs down the bank's left side.")
	public boolean useTabs = true;

	@ConfigItem(keyName = "rememberTab", name = "Remember last Tag Tab", description = "Open the bank on the tag tab it was closed on.")
	public boolean rememberTab = true;

	@ConfigItem(keyName = "removeTabSeparators", name = "Remove tab separators", description = "Run a tag tab's items on without a line between the bank's tabs.")
	public boolean removeTabSeparators = false;

	@ConfigItem(keyName = "preventTagTabDrags", name = "Prevent tag tab item dragging", description = "Stop items being dragged about inside a tag tab.")
	public boolean preventTagTabDrags = false;

	// ------------------------------------------------------------------ state

	BankTagsData data = new BankTagsData();

	/** The account the tags belong to, "" before one is known. */
	String account = "";

	/** Whether the bank was open last tick, and the settings the tabs were last put up with. */
	private boolean bankWasOpen;
	private String shownWith = "";

	/** Where an export goes and an import comes from. The system clipboard; the test puts its own here. */
	interface Clipboard {

		boolean copy(String text);

		String paste();
	}

	Clipboard clipboard = new Clipboard() {

		public boolean copy(String text) {
			try {
				java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
					.setContents(new java.awt.datatransfer.StringSelection(text), null);
				return true;
			} catch (Throwable error) {
				return false; // a headless client has no clipboard
			}
		}

		public String paste() {
			try {
				Object got = java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
					.getData(java.awt.datatransfer.DataFlavor.stringFlavor);
				return got instanceof String ? (String) got : null;
			} catch (Throwable error) {
				return null;
			}
		}
	};

	/** The item a tag is about: the unnoted item, so a note and a placeholder are the item. */
	int canonical(int obj) {
		return this.ctx == null ? obj : this.ctx.getUnnotedObj(obj);
	}

	// ------------------------------------------------------------------ the search

	/**
	 * "tag:food" shows the items tagged food (or a tag starting with it) and hides the rest; a plain
	 * search also shows an item whose tag starts with it, and leaves the rest to the name. RuneLite's.
	 */
	@Override
	protected int bankSearchMatch(int objId, String search) {
		if (search == null) {
			return SEARCH_UNDECIDED;
		}
		int item = this.canonical(objId);
		if (search.startsWith(TAG_SEARCH)) {
			String tag = search.substring(TAG_SEARCH.length()).trim();
			return this.data.findTag(item, tag) ? SEARCH_SHOW : SEARCH_HIDE;
		}
		return search.length() > 0 && this.data.findTag(item, search.trim()) ? SEARCH_SHOW : SEARCH_UNDECIDED;
	}

	// ------------------------------------------------------------------ the item menu

	@Subscribe
	public void onItemMenuOpening(ItemMenuOpening event) {
		if (event.componentId != ItemSlot.BANK || this.account.length() == 0 || !this.ctx.isOsrsBankOpen()) {
			return;
		}
		String name = "@lre@" + this.ctx.getObjName(event.itemId);
		int item = this.canonical(event.itemId);
		String open = this.openTab();
		int[] layout = open == null ? null : this.data.layouts.get(open);
		if (event.slot >= 0) {
			int count = this.data.tagsOf(item).size();
			event.add(count == 0 ? EDIT_TAGS : EDIT_TAGS + " (" + count + ")", name);
			if (open != null && this.data.hasTag(item, open)) {
				event.add(REMOVE_TAG, name);
			}
		}
		if (layout != null && event.cell >= 0 && event.cell < layout.length && layout[event.cell] >= 0) {
			event.add(DUPLICATE, name);
			if (event.slot < 0 || this.data.countIn(open, layout[event.cell]) > 1) {
				event.add(REMOVE_LAYOUT, name);
			}
		}
	}

	@Subscribe
	public void onItemMenuOptionClicked(ItemMenuOptionClicked event) {
		if (event.componentId != ItemSlot.BANK || this.account.length() == 0) {
			return;
		}
		final int item = this.canonical(event.itemId);
		String open = this.openTab();
		if (event.option.equals(EDIT_TAGS) || event.option.startsWith(EDIT_TAGS + " (")) {
			this.openTextInput(this.ctx.getObjName(event.itemId) + " tags:", BankTagsData.joinTags(this.data.tagsOf(item)), typed -> {
				this.data.setTags(item, BankTagsData.splitTags(typed));
				this.changed();
			});
		} else if (event.option.equals(REMOVE_TAG) && open != null) {
			this.data.removeTag(item, open);
			this.changed();
		} else if (event.option.equals(DUPLICATE) && open != null) {
			this.data.duplicate(open, event.cell);
			this.changed();
		} else if (event.option.equals(REMOVE_LAYOUT) && open != null) {
			this.data.clearCell(open, event.cell);
			this.changed();
		}
	}

	// ------------------------------------------------------------------ the tabs

	/** The tab on show, or null: only while the tabs are switched on. */
	String openTab() {
		return this.useTabs ? this.data.active : null;
	}

	@Subscribe
	public void onBankTagEvent(BankTagEvent event) {
		if (this.account.length() == 0) {
			return;
		}
		switch (event.kind) {
			case BankTagEvent.OPTION:
				this.option(event.tab, event.option);
				break;
			case BankTagEvent.ITEM_DROPPED:
				if (this.data.hasTab(event.tab) && event.itemId >= 0) {
					this.data.addTag(this.canonical(event.itemId), event.tab);
					this.changed();
				}
				break;
			case BankTagEvent.TAB_DROPPED:
				this.data.moveTab(event.tab, event.target, event.insert);
				this.changed();
				break;
			case BankTagEvent.SCROLLED:
				this.data.position = event.scroll;
				this.save();
				break;
			case BankTagEvent.LAYOUT_MOVED:
				if (this.openTab() != null) {
					this.data.moveInLayout(this.data.active, event.fromCell, event.toCell, event.insert);
					this.changed();
				}
				break;
			case BankTagEvent.VIEW_CLOSED:
				this.data.active = null;
				this.changed();
				break;
			default:
				break;
		}
	}

	private void option(final String tab, String option) {
		if (tab.length() == 0) {
			if (NEW_TAB.equals(option)) {
				this.openTextInput("Tag tab name:", "", typed -> this.newTab(BankTagsData.standardize(typed)));
			} else if (IMPORT.equals(option)) {
				this.importTab(this.clipboard.paste());
			}
			return;
		}
		if (!this.data.hasTab(tab)) {
			return;
		}
		if (VIEW.equals(option)) {
			this.data.active = tab.equals(this.data.active) ? null : tab; // the open tab, clicked again, closes
			this.changed();
		} else if (CHANGE_ICON.equals(option)) {
			this.openTextInput("Item for the " + tab + " tab's icon:", "", typed -> {
				int icon = this.findItem(typed);
				if (icon < 0) {
					this.ctx.addChatMessage("No item called " + typed.trim() + " was found.");
				} else {
					this.data.tabs.put(tab, icon);
					this.changed();
				}
			});
		} else if (ENABLE_LAYOUT.equals(option)) {
			this.data.enableLayout(tab, this.bank());
			this.data.active = tab;
			this.changed();
		} else if (DISABLE_LAYOUT.equals(option)) {
			this.data.layouts.remove(tab);
			this.changed();
		} else if (EXPORT.equals(option)) {
			if (this.clipboard.copy(this.data.export(tab))) {
				this.ctx.addChatMessage("Tag tab " + tab + " has been copied to your clipboard!");
			} else {
				this.ctx.addChatMessage("Tag tab " + tab + " could not be copied: there is no clipboard.");
			}
		} else if (RENAME.equals(option)) {
			this.openTextInput("Enter a new name for the " + tab + " tab:", tab, typed -> {
				String to = BankTagsData.standardize(typed);
				if (to.length() == 0 || to.equals(tab) || !this.data.hasTab(tab)) {
					return;
				}
				if (this.data.hasTab(to)) {
					this.ctx.addChatMessage("The " + tab + " tab was merged into the " + to + " tab.");
				}
				this.data.rename(tab, to);
				this.changed();
			});
		} else if (DELETE.equals(option)) {
			this.data.removeTab(tab);
			this.changed();
		} else if (DELETE_ALL.equals(option)) {
			this.data.removeTab(tab);
			this.data.removeTagFromAll(tab);
			this.changed();
		}
	}

	void newTab(String name) {
		if (name.length() == 0) {
			return;
		}
		if (this.data.hasTab(name)) {
			this.ctx.addChatMessage("A tag tab called " + name + " already exists.");
			return;
		}
		int icon = BankTagsData.DEFAULT_ICON;
		int[] bank = this.bank();
		if (bank != null) {
			for (int obj : bank) {
				if (obj >= 0 && this.data.hasTag(this.canonical(obj), name)) {
					icon = obj;
					break;
				}
			}
		}
		this.data.addTab(name, icon);
		this.data.active = name;
		this.changed();
	}

	void importTab(String text) {
		String name = this.data.importTab(text);
		if (name == null) {
			this.ctx.addChatMessage("Your clipboard does not hold a tag tab.");
			return;
		}
		this.ctx.addChatMessage("Tag tab " + name + " has been imported from your clipboard!");
		this.changed();
	}

	/** An item by name, or an id typed as a number: the bank's items first, then the whole cache. */
	int findItem(String typed) {
		String want = typed == null ? "" : typed.trim().toLowerCase();
		if (want.length() == 0) {
			return -1;
		}
		try {
			int id = Integer.parseInt(want);
			return id >= 0 && id < this.ctx.getObjCount() && this.ctx.getObjName(id).length() > 0 ? id : -1;
		} catch (NumberFormatException byName) {
			// a name, below
		}
		int[] bank = this.bank();
		if (bank != null) {
			for (int pass = 0; pass < 2; pass++) {
				for (int obj : bank) {
					String name = obj < 0 ? "" : this.ctx.getObjName(obj).toLowerCase();
					if (pass == 0 ? name.equals(want) : name.length() > 0 && name.contains(want)) {
						return obj;
					}
				}
			}
		}
		int count = this.ctx.getObjCount();
		for (int pass = 0; pass < 2; pass++) {
			for (int id = 0; id < count; id++) {
				String name = this.ctx.getObjName(id).toLowerCase();
				if (pass == 0 ? name.equals(want) : name.length() > 0 && name.contains(want)) {
					return this.canonical(id);
				}
			}
		}
		return -1;
	}

	private int[] bank() {
		return this.ctx == null ? null : this.ctx.getInvSlots(ItemSlot.BANK);
	}

	// ------------------------------------------------------------------ putting it on the bank

	/** Something changed: saved, and the tabs and the view put up again. */
	void changed() {
		this.save();
		this.refresh();
	}

	/** The tabs and the view, from the data, while the bank is open; nothing while it is shut. */
	void refresh() {
		if (this.ctx == null || !this.ctx.isOsrsBankOpen() || !this.useTabs || this.account.length() == 0) {
			this.setBankTagTabs(null, null, 0);
			this.setBankView(null);
			return;
		}
		List<BankTagTab> tabs = new ArrayList<BankTagTab>();
		for (Map.Entry<String, Integer> e : this.data.tabs.entrySet()) {
			String name = e.getKey();
			boolean layout = this.data.layouts.containsKey(name);
			tabs.add(new BankTagTab(name, e.getValue(), name.equals(this.data.active),
				VIEW, CHANGE_ICON, layout ? DISABLE_LAYOUT : ENABLE_LAYOUT, EXPORT, RENAME, DELETE, DELETE_ALL));
		}
		this.setBankTagTabs(new BankTagTab("", -1, false, NEW_TAB, IMPORT), tabs, this.data.position);
		this.setBankView(this.viewOf(this.data.active));
	}

	/** The view for a tab: its layout, caught up with the bank, or its items in the bank's order. */
	BankView viewOf(final String tag) {
		if (tag == null || !this.data.hasTab(tag)) {
			return null;
		}
		BankView view;
		if (this.data.layouts.containsKey(tag)) {
			if (this.data.syncLayout(tag, this.bank())) {
				this.save();
			}
			view = BankView.layout(this.data.layouts.get(tag));
		} else {
			view = BankView.filter(obj -> this.data.hasTag(this.canonical(obj), tag), !this.removeTabSeparators);
		}
		view = view.named(tag);
		return this.preventTagTabDrags ? view.lockDrags() : view;
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		this.claimAccount();
		boolean open = this.ctx.isOsrsBankOpen();
		String with = this.useTabs + "," + this.removeTabSeparators + "," + this.preventTagTabDrags;
		if (open != this.bankWasOpen || !with.equals(this.shownWith)) {
			if (open && !this.bankWasOpen && !this.rememberTab) {
				this.data.active = null; // a fresh bank opens on its own tabs
			}
			this.bankWasOpen = open;
			this.shownWith = with;
			this.refresh();
		} else if (open && this.openTab() != null && this.data.layouts.containsKey(this.data.active)
			&& this.data.syncLayout(this.data.active, this.bank())) {
			this.changed(); // a tagged item just deposited takes the layout's first gap
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (event.state == GameStateChanged.LOGIN_SCREEN) {
			this.data = new BankTagsData();
			this.account = "";
			this.bankWasOpen = false;
			this.refresh();
		}
	}

	// ------------------------------------------------------------------ per account

	/** The file an account's tags are kept in: a hash of the name, as the loot tracker's. */
	static String fileFor(String account) {
		return "banktags-" + LootTrackerPlugin.fileFor(account).substring("loot-".length());
	}

	void save() {
		if (this.account.length() > 0) {
			this.writeData(fileFor(this.account), this.data.save());
		}
	}

	void claimAccount() {
		if (this.ctx == null || !this.ctx.isLoggedIn() || this.account.length() > 0) {
			return;
		}
		String who = this.ctx.getPlayerName();
		if (who == null || who.length() == 0) {
			return;
		}
		this.account = who;
		this.data = BankTagsData.load(this.readData(fileFor(who)));
		this.bankWasOpen = false; // put the tabs up on the next look
		this.shownWith = "";
	}

	@Override
	protected void shutDown() {
		this.data = new BankTagsData();
		this.account = "";
		this.bankWasOpen = false;
		this.shownWith = "";
	}
}
