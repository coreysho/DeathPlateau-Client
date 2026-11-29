package jagex2.client.plugin.builtin;

import java.util.Map;
import java.util.TreeMap;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.ItemOverlay;
import jagex2.client.plugin.ItemSlot;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.ItemMenuOpening;
import jagex2.client.plugin.event.ItemMenuOptionClicked;

/**
 * Tag items in your inventory into one of six coloured groups, and see the tag as an outline, an
 * underline or a tint on the item wherever it sits in the bag or on the worn tab. RuneLite's
 * Inventory Tags.
 *
 * WHAT IS RUNELITE'S. The six groups, "Group 1" to "Group 6", in RuneLite's six colours (red,
 * green, blue, magenta, yellow, cyan); the menu, which is RuneLite's own wording - "Mark Group 1"
 * on every group the item is not in and "Remove Group 3" on the one it is; the three ways of
 * drawing a tag (outline on, underline and fill off, fill at an opacity of 50 out of 255), and the
 * outline drawn round the item's picture rather than its square. A tag belongs to an item, so every
 * one of that item carries it.
 *
 * WHAT IS DIFFERENT. RuneLite's menu rows appear while it is in an editor mode switched on from the
 * inventory tab; newer versions put them under shift, and so does this - shift and right-click an
 * item in the bag. This client's menu has no submenus, so the rows are in the menu itself, beside
 * Examine, never the left click. The menu font draws a fixed set of colours, so a group's name in
 * the menu is in the nearest of them; the tag itself is drawn in the exact colour. Tags are kept
 * per account in a file of the plugin's own, where RuneLite keeps them in its config.
 */
@PluginDescriptor(
	name = "Inventory tags",
	description = "Tag items in your inventory with a coloured group, by shift and right-click",
	key = "inventory-tags",
	apiLevel = 16
)
public final class InventoryTagsPlugin extends Plugin {

	static final String MENU_SET = "Mark";
	static final String MENU_REMOVE = "Remove";

	static final String[] GROUPS = { "Group 1", "Group 2", "Group 3", "Group 4", "Group 5", "Group 6" };

	// ------------------------------------------------------------------ settings, after RuneLite's

	@ConfigItem(keyName = "showTagOutline", name = "Outline", description = "Draw a tag as an outline round the item.")
	public boolean showTagOutline = true;

	@ConfigItem(keyName = "tagUnderline", name = "Underline", description = "Draw a tag as a line under the item.")
	public boolean tagUnderline = false;

	@ConfigItem(keyName = "tagFill", name = "Fill", description = "Draw a tag as a tint over the item.")
	public boolean tagFill = false;

	@ConfigItem(keyName = "fillOpacity", name = "Fill opacity", description = "How strong the fill is, 0 to 255.")
	public int fillOpacity = 50;

	@ConfigItem(keyName = "groupColor1", name = "Group 1 Color", description = "The colour of the tag.", colour = true)
	public String groupColor1 = "FF0000";

	@ConfigItem(keyName = "groupColor2", name = "Group 2 Color", description = "The colour of the tag.", colour = true)
	public String groupColor2 = "00FF00";

	@ConfigItem(keyName = "groupColor3", name = "Group 3 Color", description = "The colour of the tag.", colour = true)
	public String groupColor3 = "0000FF";

	@ConfigItem(keyName = "groupColor4", name = "Group 4 Color", description = "The colour of the tag.", colour = true)
	public String groupColor4 = "FF00FF";

	@ConfigItem(keyName = "groupColor5", name = "Group 5 Color", description = "The colour of the tag.", colour = true)
	public String groupColor5 = "FFFF00";

	@ConfigItem(keyName = "groupColor6", name = "Group 6 Color", description = "The colour of the tag.", colour = true)
	public String groupColor6 = "00FFFF";

	/** A group's colour, or -1 for a name that is not one of the six. */
	int groupColour(String group) {
		String hex = null;
		if (GROUPS[0].equals(group)) {
			hex = this.groupColor1;
		} else if (GROUPS[1].equals(group)) {
			hex = this.groupColor2;
		} else if (GROUPS[2].equals(group)) {
			hex = this.groupColor3;
		} else if (GROUPS[3].equals(group)) {
			hex = this.groupColor4;
		} else if (GROUPS[4].equals(group)) {
			hex = this.groupColor5;
		} else if (GROUPS[5].equals(group)) {
			hex = this.groupColor6;
		}
		return hex == null ? -1 : PluginConfig.parseColour(hex);
	}

	// ------------------------------------------------------------------ the tags

	/** Obj id -> group name. A TreeMap so the file is written in the same order every time. */
	final Map<Integer, String> tags = new TreeMap<Integer, String>();

	/** The account the tags belong to, "" before one is known. */
	String account = "";

	String tagOf(int objId) {
		return this.tags.get(objId);
	}

	void setTag(int objId, String group) {
		if (group == null) {
			this.tags.remove(objId);
		} else {
			this.tags.put(objId, group);
		}
		this.save();
		if (this.ctx != null) {
			// the bag is drawn into the cached sidebar, so it is painted again with the new tag on it
			this.ctx.requestSidebarRedraw();
		}
	}

	// ------------------------------------------------------------------ the menu

	/**
	 * Shift and right-click on an item in the bag: one row per group, top first - "Remove" on the
	 * group the item is in, "Mark" on the rest, as RuneLite's rows read.
	 */
	@Subscribe
	public void onItemMenuOpening(ItemMenuOpening event) {
		if (event.componentId != ItemSlot.INVENTORY || !this.ctx.isShiftHeld() || this.account.length() == 0) {
			return;
		}
		String current = this.tagOf(event.itemId);
		for (int i = 0; i < GROUPS.length; i++) {
			String option = GROUPS[i].equals(current) ? MENU_REMOVE : MENU_SET;
			event.add(option, ItemMenuOpening.colourTag(this.groupColour(GROUPS[i])) + GROUPS[i]);
		}
	}

	@Subscribe
	public void onItemMenuOptionClicked(ItemMenuOptionClicked event) {
		String group = event.targetText();
		if (this.groupColour(group) < 0) {
			return;                                      // another plugin's row
		}
		if (MENU_SET.equals(event.option)) {
			this.setTag(event.itemId, group);
		} else if (MENU_REMOVE.equals(event.option) && group.equals(this.tagOf(event.itemId))) {
			this.setTag(event.itemId, null);
		}
	}

	// ------------------------------------------------------------------ per account

	/** The file an account's tags are kept in: a hash of the name, as the loot tracker's. */
	static String fileFor(String account) {
		return "tags-" + LootTrackerPlugin.fileFor(account).substring("loot-".length());
	}

	/** "4151=Group 1\n" per tag. */
	static String save(Map<Integer, String> tags) {
		StringBuilder out = new StringBuilder();
		for (Map.Entry<Integer, String> e : tags.entrySet()) {
			out.append(e.getKey()).append('=').append(e.getValue()).append('\n');
		}
		return out.toString();
	}

	static Map<Integer, String> load(String text) {
		Map<Integer, String> out = new TreeMap<Integer, String>();
		if (text == null) {
			return out;
		}
		for (String line : text.split("\n")) {
			int eq = line.indexOf('=');
			if (eq <= 0) {
				continue;
			}
			String group = line.substring(eq + 1).trim();
			try {
				int id = Integer.parseInt(line.substring(0, eq).trim());
				for (int i = 0; i < GROUPS.length; i++) {
					if (GROUPS[i].equals(group) && id >= 0) {
						out.put(id, group);
					}
				}
			} catch (NumberFormatException garbled) {
				// a hand-edited line, dropped
			}
		}
		return out;
	}

	private void save() {
		if (this.account.length() > 0) {
			this.writeData(fileFor(this.account), save(this.tags));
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
		this.tags.clear();
		this.tags.putAll(load(this.readData(fileFor(who))));
		this.ctx.requestSidebarRedraw();
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		this.claimAccount();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (event.state == GameStateChanged.LOGIN_SCREEN) {
			this.tags.clear();
			this.account = "";
		}
	}

	// ------------------------------------------------------------------ drawing

	/** On the bag and the worn tab, as RuneLite's showOnInventory and showOnEquipment. */
	final class Tags extends ItemOverlay {

		@Override
		public int shownOn() {
			return ItemSlot.IN_INVENTORY | ItemSlot.IN_EQUIPMENT;
		}

		@Override
		public void render(OverlayGraphics g, ItemSlot item) {
			String group = InventoryTagsPlugin.this.tagOf(item.itemId());
			int colour = group == null ? -1 : InventoryTagsPlugin.this.groupColour(group);
			if (colour < 0) {
				return;
			}
			if (InventoryTagsPlugin.this.showTagOutline) {
				g.itemOutline(item, colour);
			}
			if (InventoryTagsPlugin.this.tagFill) {
				g.itemFill(item, colour, Math.max(0, Math.min(255, InventoryTagsPlugin.this.fillOpacity)));
			}
			if (InventoryTagsPlugin.this.tagUnderline) {
				// RuneLite: a line two pixels under the item's bounds, the bounds' width end to end
				g.hline(item.x(), item.y() + item.height() + 2, item.width() + 1, colour);
			}
		}
	}

	@Override
	protected void startUp() {
		this.addItemOverlay(new Tags());
	}

	@Override
	protected void shutDown() {
		this.tags.clear();
		this.account = "";
	}
}
