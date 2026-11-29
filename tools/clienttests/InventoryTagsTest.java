/*
 * Headless test for the Inventory tags plugin, and for the item menu API under it
 * (ItemMenuOpening, ItemMenuOptionClicked, and the client's PLUGIN_ITEM_ACTION rows).
 *
 * WHAT THIS GUARDS. A tag goes on through a menu row and comes off through another, so the rows
 * are checked to appear only where RuneLite's do - shift held, an item in the bag - to say Remove
 * on the one group an item is in, and to change nothing but the tag when chosen: the row is the
 * plugin's own, and the client must not send it anywhere. And the tag is drawn the three ways
 * RuneLite draws it, round the item's own picture and not its square, on the bag and the worn tab.
 */
package jagex2.client.plugin.builtin;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import jagex2.client.Client;
import jagex2.client.GameShell;
import jagex2.client.plugin.ItemSlot;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.event.ItemMenuOpening;
import jagex2.client.plugin.event.ItemMenuOptionClicked;

public class InventoryTagsTest {

	static void check(boolean ok, String what) {
		ItemSlotTesting.check(ok, what);
	}

	static final int WHIP = 4151;
	static final int LOBSTER = 379;

	public static void main(String[] args) throws Exception {
		System.out.println("1. the colours and the settings");
		settings();
		System.out.println();
		System.out.println("2. kept per account");
		account();
		System.out.println();
		System.out.println("3. in a client: the menu");
		ItemSlotTesting.setUp("inventory-tags");
		if (ItemSlotTesting.client != null) {
			menu();
			System.out.println();
			System.out.println("4. in a client: the drawing");
			drawing();
		}
		ItemSlotTesting.finish();
	}

	// ------------------------------------------------------------------ 1

	static void settings() {
		InventoryTagsPlugin p = new InventoryTagsPlugin();
		check(p.groupColour("Group 1") == 0xFF0000 && p.groupColour("Group 2") == 0x00FF00 && p.groupColour("Group 3") == 0x0000FF
			&& p.groupColour("Group 4") == 0xFF00FF && p.groupColour("Group 5") == 0xFFFF00 && p.groupColour("Group 6") == 0x00FFFF,
			"RuneLite's six groups in its six colours");
		check(p.groupColour("Group 7") == -1 && p.groupColour(null) == -1, "and no seventh");
		p.groupColor4 = "123456";
		check(p.groupColour("Group 4") == 0x123456, "each group's colour is the player's to set");
		check(p.showTagOutline && !p.tagUnderline && !p.tagFill && p.fillOpacity == 50, "outline on, underline and fill off, fill at 50, as RuneLite");
		check("@red@".equals(ItemMenuOpening.colourTag(0xFF0000)) && "@gre@".equals(ItemMenuOpening.colourTag(0x00FF00))
			&& "@blu@".equals(ItemMenuOpening.colourTag(0x0000FF)) && "@mag@".equals(ItemMenuOpening.colourTag(0xFF00FF))
			&& "@yel@".equals(ItemMenuOpening.colourTag(0xFFFF00)) && "@cya@".equals(ItemMenuOpening.colourTag(0x00FFFF)),
			"each default colour has its exact tag in the menu");
		check("@or2@".equals(ItemMenuOpening.colourTag(0xFF7711)), "a colour the menu cannot draw comes out as the nearest it can (" + ItemMenuOpening.colourTag(0xFF7711) + ")");
		PluginDescriptor d = InventoryTagsPlugin.class.getAnnotation(PluginDescriptor.class);
		check(d != null && !d.enabledByDefault() && d.apiLevel() == 16, "the plugin starts switched off, and says it needs API 16");
	}

	// ------------------------------------------------------------------ 2

	static void account() {
		Map<Integer, String> tags = new TreeMap<Integer, String>();
		tags.put(WHIP, "Group 1");
		tags.put(LOBSTER, "Group 6");
		check(InventoryTagsPlugin.load(InventoryTagsPlugin.save(tags)).equals(tags), "the tags survive the file");
		check(InventoryTagsPlugin.load("4151=Group 9\nbanana=Group 1\n385=Group 2\n").size() == 1,
			"a line that is not a tag to one of the six groups is dropped, the rest kept");
		String file = InventoryTagsPlugin.fileFor("Zezima");
		check(file.startsWith("tags-") && !file.toLowerCase().contains("zezima"), "one file per account, named by a hash (" + file + ")");
	}

	// ------------------------------------------------------------------ 3

	static InventoryTagsPlugin p;

	/**
	 * The menu the client builds this frame with the cursor over a bag slot: its own handleInput,
	 * with the inventory tab showing, so the priority sort that puts Examine and the plugin rows at
	 * the bottom runs as it does in game.
	 */
	static void build(int slot) {
		Client c = ItemSlotTesting.client;
		c.tabInterfaceId[c.selectedTab] = ItemSlotTesting.INV_TAB;
		c.mouseX = 547 + ItemSlotTesting.bagX(slot) + 10;
		c.mouseY = 205 + ItemSlotTesting.bagY(slot) + 10;
		c.handleInput();
	}

	static int rows(String startsWith) {
		Client c = ItemSlotTesting.client;
		int n = 0;
		for (int i = 0; i < c.menuSize; i++) {
			if (c.menuOption[i] != null && c.menuOption[i].startsWith(startsWith)) {
				n++;
			}
		}
		return n;
	}

	static int rowIndex(String text) {
		Client c = ItemSlotTesting.client;
		for (int i = 0; i < c.menuSize; i++) {
			if (text.equals(c.menuOption[i])) {
				return i;
			}
		}
		return -1;
	}

	static void menu() throws Exception {
		p = (InventoryTagsPlugin) ItemSlotTesting.plugin("inventory-tags");
		check(p != null && "Tester".equals(p.account), "the plugin is built in, and knows the account once a name is known");
		Client c = ItemSlotTesting.client;
		ItemSlotTesting.objTable(new int[] { WHIP, LOBSTER });
		ItemSlotTesting.fill(ItemSlotTesting.BAG, new int[] { WHIP, LOBSTER }, null);

		c.actionKey[GameShell.KEY_SHIFT] = 0;
		c.menuSize = 1;
		build(0);
		check(rows("Examine") == 1 && rows("Mark") == 0, "right-click without shift: the game's own menu, no tag rows");

		c.actionKey[GameShell.KEY_SHIFT] = 1;
		c.menuSize = 1;
		build(0);
		check(rows("Mark") == 6, "shift and right-click on a bag item: a row per group (" + rows("Mark") + ")");
		int first = rowIndex("Mark @red@Group 1");
		int last = rowIndex("Mark @cya@Group 6");
		int examine = -1;
		for (int i = 0; i < c.menuSize; i++) {
			if (c.menuOption[i] != null && c.menuOption[i].startsWith("Examine")) {
				examine = i;
			}
		}
		check(first > last && last >= 0, "Group 1 on top, Group 6 at the bottom, as RuneLite lists them");
		check(first < examine && first < c.menuSize - 1, "below the item's own options and Examine - never the left click");
		check(c.menuAction[first] == Client.PLUGIN_ITEM_ACTION, "each row is a plugin row, action " + Client.PLUGIN_ITEM_ACTION);

		// Choosing a row tags the item and does nothing else.
		int sent = c.out.pos;
		c.useMenuOption(first);
		check("Group 1".equals(p.tagOf(WHIP)), "Mark Group 1 tags the whip Group 1");
		check(c.out.pos == sent, "and sends nothing to the server: the row is the plugin's own");
		c.menuSize = 1;
		build(0);
		check(rowIndex("Remove @red@Group 1") >= 0 && rows("Mark") == 5, "shift-right-click again: Remove on its group, Mark on the other five");
		int remove = rowIndex("Remove @red@Group 1");
		int mark3 = rowIndex("Mark @blu@Group 3");
		c.useMenuOption(mark3);
		check("Group 3".equals(p.tagOf(WHIP)), "Mark on another group moves the tag there");
		c.useMenuOption(remove);
		check("Group 3".equals(p.tagOf(WHIP)), "a stale Remove for a group it has left does nothing");
		c.menuSize = 1;
		build(0);
		c.useMenuOption(rowIndex("Remove @blu@Group 3"));
		check(p.tagOf(WHIP) == null, "Remove takes the tag off");

		// Only on the bag, as RuneLite's.
		ItemMenuOpening worn = new ItemMenuOpening(ItemSlot.WORN, 3, WHIP, 1, ItemSlot.IN_EQUIPMENT);
		p.onItemMenuOpening(worn);
		ItemMenuOpening bank = new ItemMenuOpening(ItemSlot.BANK, 0, WHIP, 1, ItemSlot.IN_BANK);
		p.onItemMenuOpening(bank);
		check(worn.rows().isEmpty() && bank.rows().isEmpty(), "no rows on the worn tab or in the bank");
		ItemMenuOpening other = new ItemMenuOpening(ItemSlot.INVENTORY, 0, LOBSTER, 1, ItemSlot.IN_INVENTORY);
		other.add("Do @red@something", "@red@Group 1");
		check(other.rows().get(0)[0].indexOf('@') < 0 && other.rows().get(0)[1].equals("@red@Group 1"),
			"a row's option cannot carry a colour tag, so it cannot be dressed as one of the game's");
		p.onItemMenuOptionClicked(new ItemMenuOptionClicked("Lookup", "Somebody", ItemSlot.INVENTORY, 0, LOBSTER, 1, ItemSlot.IN_INVENTORY));
		p.onItemMenuOptionClicked(new ItemMenuOptionClicked("Mark", "@red@Not a group", ItemSlot.INVENTORY, 0, LOBSTER, 1, ItemSlot.IN_INVENTORY));
		check(p.tagOf(LOBSTER) == null, "another plugin's row, or a target that is no group, changes no tag");

		// The plugin off: the rows go.
		c.menuSize = 1;
		ItemSlotTesting.manager.setEnabled(ItemSlotTesting.entry("inventory-tags"), false);
		build(0);
		check(rows("Mark") == 0, "the plugin off: no rows");
		ItemSlotTesting.manager.setEnabled(ItemSlotTesting.entry("inventory-tags"), true);
		ItemSlotTesting.manager.onClientTick(2);
		p = (InventoryTagsPlugin) ItemSlotTesting.plugin("inventory-tags");
		c.actionKey[GameShell.KEY_SHIFT] = 0;
	}

	// ------------------------------------------------------------------ 4

	static void drawing() throws Exception {
		ItemSlotTesting.client.redrawSidebar = false;
		p.setTag(WHIP, "Group 1");
		check(ItemSlotTesting.client.redrawSidebar, "tagging repaints the cached inventory");
		int x = ItemSlotTesting.bagX(0);
		int y = ItemSlotTesting.bagY(0);
		int[] px = ItemSlotTesting.sidebar(ItemSlotTesting.INV_TAB);
		// the test picture is an 18x18 square at 7..24 with its dark border; the outline is the ring outside it
		int ring = ItemSlotTesting.count(px, 190, x + 6, y + 6, 20, 20, 0xFF0000);
		check(ring == 18 * 4, "an outline, one pixel round the item's own picture, in Group 1 red (" + ring + " px)");
		check(ItemSlotTesting.count(px, 190, x + 7, y + 7, 18, 18, 0xFF0000) == 0, "and none of it on the item");
		check(ItemSlotTesting.count(px, 190, x - 2, y - 2, 36, 5, 0xFF0000) == 0, "nor round the slot's square");
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(1), ItemSlotTesting.bagY(1), 32, 32, 0xFF0000) == 0, "the untagged lobster has none");

		p.showTagOutline = false;
		p.tagUnderline = true;
		px = ItemSlotTesting.sidebar(ItemSlotTesting.INV_TAB);
		check(ItemSlotTesting.count(px, 190, x, y + 34, 33, 1, 0xFF0000) == 33 && ItemSlotTesting.count(px, 190, x, y, 33, 34, 0xFF0000) == 0,
			"underline: a line two pixels under the slot, the slot's width, as RuneLite's");
		p.tagUnderline = false;
		p.tagFill = true;
		p.fillOpacity = 255;
		px = ItemSlotTesting.sidebar(ItemSlotTesting.INV_TAB);
		check(ItemSlotTesting.count(px, 190, x + 8, y + 8, 16, 16, 0xFF0000) == 256, "fill at full opacity: the item's picture in the colour");
		check(ItemSlotTesting.count(px, 190, x, y, 32, 6, 0xFF0000) == 0, "and only the picture, not the slot round it");
		p.fillOpacity = 50;
		px = ItemSlotTesting.sidebar(ItemSlotTesting.INV_TAB);
		int mid = px[(y + 15) * 190 + x + 15];
		check(mid != ItemSlotTesting.ITEM && mid != 0xFF0000 && ((mid >> 16) & 0xFF) > ((ItemSlotTesting.ITEM >> 16) & 0xFF),
			"at 50 it is a tint: redder than the item, not red (" + Integer.toHexString(mid) + ")");
		p.tagFill = false;
		p.showTagOutline = true;

		ItemSlotTesting.fill(ItemSlotTesting.WORN, new int[] { WHIP }, null);
		px = ItemSlotTesting.sidebar(ItemSlotTesting.WORN_TAB);
		check(ItemSlotTesting.count(px, 190, 0, 0, 190, 261, 0xFF0000) == 72, "the worn whip is outlined too, as RuneLite's showOnEquipment");
		ItemSlotTesting.fill(ItemSlotTesting.BANK, new int[] { WHIP }, null);
		px = ItemSlotTesting.window(ItemSlotTesting.BANK_WINDOW);
		check(ItemSlotTesting.count(px, 512, 0, 0, 512, 334, 0xFF0000) == 0, "and not in the bank, which RuneLite's overlay leaves out");

		// Kept per account.
		ItemSlotTesting.client.ingame = false;
		ItemSlotTesting.manager.onClientTick(3);
		check(p.tagOf(WHIP) == null, "logged out: no tags");
		ItemSlotTesting.client.ingame = true;
		ItemSlotTesting.manager.onClientTick(4);
		check("Group 1".equals(p.tagOf(WHIP)), "back in: the account's tags are back");
		List<String[]> none = new ItemMenuOpening(ItemSlot.INVENTORY, 0, WHIP, 1, ItemSlot.IN_INVENTORY).rows();
		check(none.isEmpty(), "an event nobody added to has no rows");
	}
}
