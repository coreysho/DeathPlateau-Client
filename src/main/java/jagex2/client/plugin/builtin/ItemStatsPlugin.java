package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;

/**
 * What an item would do to you, in a box beside the cursor when you hover it: a food's or a
 * potion's change to your levels, and a piece of equipment's bonuses against what it would
 * replace. RuneLite's Item Stats.
 *
 * THE NUMBERS ARE THIS SERVER'S, NOT OLD SCHOOL'S. RuneLite carries its own table of what a shark
 * heals; here that table is generated from the content (ItemStatTable, by
 * tools/itemstats/make_itemstats.py), out of the same consume_table rows the server runs when you
 * eat, and the same bonus params the equipment tab adds up. Where this server's brew or stout
 * differs from Old School's, the box says what it does here. ItemStats has the arithmetic, which
 * is the engine's.
 *
 * AGAINST YOUR LEVELS AS THEY ARE. A shark at 95 of 99 hitpoints says +4, not +20, in a paler
 * green that says it was capped; at full health it says +0 in white. A super restore lists only
 * what it would raise. That is RuneLite's design, and it is the whole value of the box: it answers
 * "is it worth eating this now".
 *
 * WHAT IS RUNELITE'S. Its settings and colours (better, better but partly capped, capped, no
 * change, worse), the change, the level after it and the uncapped "theoretical" figure, and the
 * equipment lines - Prayer, Melee strength, Ranged strength, then the attack and defence bonuses -
 * each the difference against what is worn, nothing for a zero.
 *
 * WHAT IS DIFFERENT. A two-handed weapon is compared against the weapon AND the shield, because
 * that is what it takes off here (~wearpos_conflicts); RuneLite compares against the one slot.
 * There is no weight, no attack speed and no magic damage line: the client is not sent weight,
 * and this server's objs carry no magic damage param. Hovering what you are wearing shows its own
 * bonuses. Foods whose effect is not a row - a kebab's random roll, an antipoison - show nothing;
 * the generated table's header lists them and says where each one goes instead.
 *
 * THE BOX GOES UNDER ITEM PRICES' when both are on, as RuneLite's tooltips stack, rather than on
 * top of it.
 */
@PluginDescriptor(
	name = "Item stats",
	description = "Shows what food and potions would do to your levels, and what equipment would change, when you hover them",
	key = "item-stats",
	apiLevel = 19
)
public final class ItemStatsPlugin extends Plugin {

	// ------------------------------------------------------------------ settings, after RuneLite's

	@ConfigItem(keyName = "consumableStats", name = "Show food and potion changes",
		description = "What eating or drinking the item would do to your levels.")
	public boolean consumableStats = true;

	@ConfigItem(keyName = "equipmentStats", name = "Show equipment bonuses",
		description = "The bonuses wearing the item would give.")
	public boolean equipmentStats = true;

	@ConfigItem(keyName = "compareEquipped", name = "Compare with what you are wearing",
		description = "Equipment bonuses as the difference from what it would replace, rather than the item's own.")
	public boolean compareEquipped = true;

	@ConfigItem(keyName = "relative", name = "Show the change",
		description = "How much a level would go up or down, e.g. +4.")
	public boolean relative = true;

	@ConfigItem(keyName = "absolute", name = "Show the level after",
		description = "The level it would leave you at, e.g. (99).")
	public boolean absolute = true;

	@ConfigItem(keyName = "theoretical", name = "Show the most it can do",
		description = "What it would do if nothing were capped, e.g. +4/+20 on a shark at 95 hitpoints.")
	public boolean theoretical = false;

	@ConfigItem(keyName = "colorBetterUncapped", name = "Colour: better",
		description = "A change that goes all the way.", colour = true)
	public String colorBetterUncapped = "33EE33";

	@ConfigItem(keyName = "colorBetterSomeCapped", name = "Colour: better, partly capped",
		description = "A change your level stops part of the way.", colour = true)
	public String colorBetterSomeCapped = "9CEE33";

	@ConfigItem(keyName = "colorBetterCapped", name = "Colour: better, but capped",
		description = "A change your level stops entirely - a heal at full health.", colour = true)
	public String colorBetterCapped = "FFFFFF";

	@ConfigItem(keyName = "colorNoChange", name = "Colour: no change",
		description = "Nothing would happen.", colour = true)
	public String colorNoChange = "FFFFFF";

	@ConfigItem(keyName = "colorWorse", name = "Colour: worse",
		description = "A drain, damage, or a lower bonus.", colour = true)
	public String colorWorse = "EE3333";

	// ------------------------------------------------------------------ the lines

	/** White, for a line's name and the headings. */
	static final int LABEL = 0xFFFFFF;
	/** The game's orange, for "Attack bonus" and "Defence bonus", as the equipment tab titles them. */
	static final int HEADING = 0xFF981F;

	/** One line of the box: a name in white and a value in its colour after it. */
	static final class Line {

		final String label;
		final String value;
		final int colour;

		Line(String label, String value, int colour) {
			this.label = label;
			this.value = value;
			this.colour = colour;
		}

		@Override
		public String toString() {
			return this.value.length() == 0 ? this.label : this.label + " " + this.value;
		}
	}

	/** What the client knows about the player, read once a tick. A table in the test and preview. */
	interface Player {

		int[] levels();

		int[] bases();

		int runEnergy();

		/** The worn inventory, obj id by wearpos, -1 empty; or null before it is sent. */
		int[] worn();
	}

	Player player = new Player() {
		public int[] levels() {
			int n = ItemStatsPlugin.this.ctx.getSkillCount();
			int[] out = new int[n];
			for (int i = 0; i < n; i++) {
				out[i] = ItemStatsPlugin.this.ctx.getSkillLevel(i);
			}
			return out;
		}

		public int[] bases() {
			int n = ItemStatsPlugin.this.ctx.getSkillCount();
			int[] out = new int[n];
			for (int i = 0; i < n; i++) {
				out[i] = ItemStatsPlugin.this.ctx.getBaseLevel(i);
			}
			return out;
		}

		public int runEnergy() {
			return ItemStatsPlugin.this.ctx.getRunEnergy();
		}

		public int[] worn() {
			return ItemStatsPlugin.this.ctx.getInvSlots(ItemPricesPlugin.WORN);
		}
	};

	/** A skill's name as RuneLite writes it: the client's lower-case name with a capital. */
	static String skillName(int skill) {
		if (skill == ItemStats.RUN_ENERGY) {
			return "Run energy";
		}
		String name = skill >= 0 && skill < ItemStatTable.SKILLS.length ? ItemStatTable.SKILLS[skill] : "";
		return name.length() == 0 ? "?" : Character.toUpperCase(name.charAt(0)) + name.substring(1);
	}

	static String signed(int n) {
		return n >= 0 ? "+" + n : String.valueOf(n);
	}

	int colourOf(int positivity) {
		switch (positivity) {
		case ItemStats.WORSE:
			return PluginConfig.parseColour(this.colorWorse);
		case ItemStats.NO_CHANGE:
			return PluginConfig.parseColour(this.colorNoChange);
		case ItemStats.BETTER_CAPPED:
			return PluginConfig.parseColour(this.colorBetterCapped);
		case ItemStats.BETTER_SOMECAPPED:
			return PluginConfig.parseColour(this.colorBetterSomeCapped);
		default:
			return PluginConfig.parseColour(this.colorBetterUncapped);
		}
	}

	/**
	 * RuneLite's buildStatChangeString, name first: "+4", "+4/+20", "+4 (99)" or "(99)", in the
	 * change's colour. Run energy's level is a percentage, so it says so.
	 */
	String changeText(ItemStats.Change c) {
		StringBuilder b = new StringBuilder();
		String percent = c.skill == ItemStats.RUN_ENERGY ? "%" : "";
		if (this.relative) {
			b.append(signed(c.relative())).append(percent);
		}
		if (this.theoretical) {
			if (this.relative) {
				b.append('/');
			}
			b.append(signed(c.theoretical)).append(percent);
		}
		if (this.absolute) {
			boolean wrapped = this.relative || this.theoretical;
			if (wrapped) {
				b.append(" (");
			}
			b.append(c.after).append(percent);
			if (wrapped) {
				b.append(')');
			}
		}
		return b.toString();
	}

	/** The box for a food or a potion, or null for an obj that is neither here. */
	List<Line> consumableLines(int objId, Player who) {
		if (!this.consumableStats || !(this.relative || this.absolute || this.theoretical)) {
			return null;
		}
		List<ItemStats.Change> changes = ItemStats.consume(objId, who.levels(), who.bases(), who.runEnergy());
		if (changes == null || changes.isEmpty()) {
			return null;
		}
		List<Line> out = new ArrayList<Line>(changes.size());
		for (int i = 0; i < changes.size(); i++) {
			ItemStats.Change c = changes.get(i);
			out.add(new Line(skillName(c.skill), this.changeText(c), this.colourOf(ItemStats.positivity(c))));
		}
		return out;
	}

	/** RuneLite's getChangeString: nothing for a zero, a sign, green or red. */
	private void bonusLine(List<Line> out, String label, int value) {
		if (value == 0) {
			return;
		}
		out.add(new Line(label + ":", signed(value), this.colourOf(value > 0 ? ItemStats.BETTER_UNCAPPED : ItemStats.WORSE)));
	}

	/**
	 * The box for a piece of equipment, or null for an obj that cannot be worn or a comparison
	 * that comes out even. {@code worn} says the obj is in the worn tab already: it is shown as it
	 * is, since comparing it with itself would say nothing.
	 */
	List<Line> equipmentLines(int objId, Player who, boolean worn) {
		if (!this.equipmentStats) {
			return null;
		}
		int[] b = worn || !this.compareEquipped ? ItemStats.bonuses(objId) : ItemStats.compared(objId, who.worn());
		if (b == null) {
			return null;
		}
		List<Line> out = new ArrayList<Line>();
		this.bonusLine(out, "Prayer", b[ItemStats.PRAYER]);
		this.bonusLine(out, "Melee strength", b[ItemStats.STRENGTH]);
		this.bonusLine(out, "Ranged strength", b[ItemStats.RANGED_STRENGTH]);
		List<Line> attack = new ArrayList<Line>();
		this.bonusLine(attack, "Stab", b[ItemStats.STAB_ATTACK]);
		this.bonusLine(attack, "Slash", b[ItemStats.SLASH_ATTACK]);
		this.bonusLine(attack, "Crush", b[ItemStats.CRUSH_ATTACK]);
		this.bonusLine(attack, "Magic", b[ItemStats.MAGIC_ATTACK]);
		this.bonusLine(attack, "Ranged", b[ItemStats.RANGED_ATTACK]);
		if (!attack.isEmpty()) {
			out.add(new Line("Attack bonus", "", HEADING));
			out.addAll(attack);
		}
		List<Line> defence = new ArrayList<Line>();
		this.bonusLine(defence, "Stab", b[ItemStats.STAB_DEFENCE]);
		this.bonusLine(defence, "Slash", b[ItemStats.SLASH_DEFENCE]);
		this.bonusLine(defence, "Crush", b[ItemStats.CRUSH_DEFENCE]);
		this.bonusLine(defence, "Magic", b[ItemStats.MAGIC_DEFENCE]);
		this.bonusLine(defence, "Ranged", b[ItemStats.RANGED_DEFENCE]);
		if (!defence.isEmpty()) {
			out.add(new Line("Defence bonus", "", HEADING));
			out.addAll(defence);
		}
		return out.isEmpty() ? null : out;
	}

	/** The box for whatever is hovered in a component, or null for none. */
	List<Line> lines(int comId, int objId, int count, Player who) {
		if (count <= 0 || !this.shownIn(comId)) {
			// a bank placeholder, or a shop's stock, a trade offer: nothing, as RuneLite
			return null;
		}
		List<Line> food = this.consumableLines(objId, who);
		if (food != null) {
			return food;
		}
		return this.equipmentLines(objId, who, comId == ItemPricesPlugin.WORN);
	}

	/** The bag wherever it is shown, the bank and the worn tab - where Item prices shows its box. */
	static boolean shownIn(int comId) {
		if (comId == ItemPricesPlugin.BANK || comId == ItemPricesPlugin.WORN) {
			return true;
		}
		for (int i = 0; i < ItemPricesPlugin.BAG.length; i++) {
			if (ItemPricesPlugin.BAG[i] == comId) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ the box

	/** What the box says this frame, and which layer it is drawn on. Set each client tick. */
	List<Line> shown;
	int shownLayer = -1;

	/** The sidebar had a box on it last frame, so it needs one more repaint to lose it. */
	private boolean sidebarDirty;

	/**
	 * Where the box goes: under Item prices' box when that drew one beside the same cursor this
	 * frame, so the two read as one stack the way RuneLite's tooltips do - or above it when there
	 * is no room below - and otherwise beside the cursor exactly where Item prices would put its
	 * own.
	 */
	static int[] place(int mx, int my, int w, int h, int width, int height, int[] above) {
		if (above == null) {
			return ItemPricesPlugin.place(mx, my, w, h, width, height);
		}
		int x = Math.max(0, Math.min(above[0], width - w));
		int y = above[1] + above[3] + 2;
		if (y + h > height) {
			y = above[1] - h - 2;
		}
		if (y < 0) {
			y = 0;
		}
		return new int[] { x, y };
	}

	/** Item prices' box and frame, with a name in white and a value in colour on each line. */
	static int[] drawBox(OverlayGraphics g, int mx, int my, List<Line> lines, int[] above) {
		g.setFont(OverlayGraphics.FONT_NORMAL);
		int space = g.textWidth(" ");
		int w = 0;
		for (int i = 0; i < lines.size(); i++) {
			Line line = lines.get(i);
			int lw = g.textWidth(line.label) + (line.value.length() == 0 ? 0 : space + g.textWidth(line.value));
			w = Math.max(w, lw);
		}
		w += ItemPricesPlugin.PAD * 2;
		int lineHeight = g.lineHeight() + 2;
		int h = ItemPricesPlugin.PAD * 2 + lineHeight * lines.size() - 2;
		int[] at = place(mx, my, w, h, g.width(), g.height(), above);
		g.fillAlpha(at[0], at[1], w, h, ItemPricesPlugin.BOX, ItemPricesPlugin.BOX_ALPHA);
		g.box(at[0], at[1], w, h, ItemPricesPlugin.BOX_EDGE);
		g.box(at[0] + 1, at[1] + 1, w - 2, h - 2, ItemPricesPlugin.BOX_INNER);
		int baseline = at[1] + ItemPricesPlugin.PAD + g.lineHeight() - 1;
		for (int i = 0; i < lines.size(); i++) {
			Line line = lines.get(i);
			int x = at[0] + ItemPricesPlugin.PAD;
			boolean heading = line.value.length() == 0;
			g.text(x, baseline, line.label, heading ? line.colour : LABEL);
			if (!heading) {
				g.text(x + g.textWidth(line.label) + space, baseline, line.value, line.colour);
			}
			baseline += lineHeight;
		}
		return new int[] { at[0], at[1], w, h };
	}

	/** One overlay per layer the grids are drawn in, as Item prices has. */
	final class Box extends Overlay {

		private final int layer;

		Box(int layer) {
			this.layer = layer;
		}

		@Override
		public void render(OverlayGraphics g) {
			List<Line> lines = ItemStatsPlugin.this.shown;
			if (lines == null || ItemStatsPlugin.this.shownLayer != this.layer || ItemStatsPlugin.this.ctx == null) {
				return;
			}
			int mx = this.layer == LAYER_SIDEBAR ? ItemStatsPlugin.this.ctx.getSidebarMouseX() : ItemStatsPlugin.this.ctx.getMouseX();
			int my = this.layer == LAYER_SIDEBAR ? ItemStatsPlugin.this.ctx.getSidebarMouseY() : ItemStatsPlugin.this.ctx.getMouseY();
			if (mx < 0 || my < 0) {
				return;
			}
			int[] above = ItemPricesPlugin.drawn;
			drawBox(g, mx, my, lines, above != null && above[4] == this.layer ? above : null);
		}

		@Override
		public int layer() {
			return this.layer;
		}

		@Override
		public boolean movable() {
			return false;
		}

		@Override
		public int priority() {
			// one above Item prices' 100, so it is drawn after that box and can go under it
			return 101;
		}
	}

	// ------------------------------------------------------------------ each frame

	@Override
	protected void startUp() {
		this.shown = null;
		this.shownLayer = -1;
		this.sidebarDirty = false;
		this.addOverlay(new Box(Overlay.LAYER_SIDEBAR));
		this.addOverlay(new Box(Overlay.LAYER_SCREEN));
	}

	@Override
	protected void shutDown() {
		this.shown = null;
		if (this.sidebarDirty && this.ctx != null) {
			this.ctx.requestSidebarRedraw();
		}
		this.sidebarDirty = false;
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		if (!this.ctx.isLoggedIn()) {
			this.shown = null;
			return;
		}
		List<Line> lines = null;
		int layer = -1;
		int[] hovered = this.ctx.isMenuOpen() ? null : this.ctx.getHoveredItem();
		if (hovered != null) {
			lines = this.lines(hovered[0], hovered[2], hovered[3], this.player);
			layer = hovered[4];
		}
		this.shown = lines;
		this.shownLayer = lines == null ? -1 : layer;

		// as Item prices: a box on the sidebar asks for every frame it is up, and one more after
		boolean onSidebar = this.shownLayer == Overlay.LAYER_SIDEBAR;
		if (onSidebar || this.sidebarDirty) {
			this.ctx.requestSidebarRedraw();
		}
		this.sidebarDirty = onSidebar;
	}
}
