package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;

/**
 * RuneLite's Combat Level: your combat level with its decimal, what each combat skill needs to
 * reach the next one when you mouse over it, and the levels you can attack under the Wilderness
 * level.
 *
 * THE FORMULA IS THIS GAME'S. The level the server sends with your appearance is
 * Engine-TS src/engine/entity/Player.ts:1625-1631 (getCombatLevel), and the Character Summary's is
 * DeathPlateau-Content scripts/player/scripts/combat_level.rs2:1-10 (~player_combat_level); both
 * are, in whole numbers,
 * <pre>
 *   ( 10 * (defence + hitpoints + prayer / 2)
 *   + 13 * max(attack + strength, ranged * 3 / 2, magic * 3 / 2) ) / 40
 * </pre>
 * on base levels, every division rounding down. It is the 2006 formula and Old School's, so
 * RuneLite's sums carry over unchanged. Kept in fortieths here, so the decimal is exact: a
 * fortieth is 0.025, never more than three places, and nothing is rounded.
 *
 * THE OWNER'S RULE: nothing may show hitpoints or prayer. Both are in the formula and are read to
 * work the level out, but RuneLite's "Defence/Hitpoints" row is "Defence" here, counting Defence
 * levels alone, and its "Prayer" row is gone.
 *
 * WHERE IT SHOWS. "Combat Lvl: %1" on every combat tab (each tab's combat_level component; the
 * client fills %1 with the server's level, Client.executeClientScript op 8) and the Character
 * Summary's combat number (questtab_summary:combat, set by questtab.rs2:57). The decimal goes
 * after the server's own number with Plugin.setTextSuffix - and only when the server's number
 * agrees with the sum, so a level the server has not caught up with is never given someone
 * else's decimal.
 *
 * THE WILDERNESS. The level box (wilderness_overlay, and wilderness_underground_overlay below
 * ground) is "Level: %1" worked out by the client from your position
 * (scripts/areas/area_wilderness/interfaces/wilderness_overlay.if: (z - 3520) / 8 + 1, shown when
 * above 0 and below 100). RuneLite puts the range on a second line of that text; the box here
 * clips anything below its one line, so the range is drawn under it instead, in the same font
 * and colour.
 */
@PluginDescriptor(
	name = "Combat Level",
	description = "Show a more accurate combat level in Combat Options panel and other combat level functions",
	key = "combat-level",
	apiLevel = 18
)
public final class CombatLevelPlugin extends Plugin {

	@ConfigItem(keyName = "showLevelsUntil", name = "Calculate next level",
		description = "Mouse over the combat level to calculate what skill levels will increase combat.")
	public boolean showLevelsUntil = true;

	@ConfigItem(keyName = "showPreciseCombatLevel", name = "Show precise combat level",
		description = "Displays your combat level with accurate decimals.")
	public boolean showPreciseCombatLevel = true;

	@ConfigItem(keyName = "wildernessAttackLevelRange", name = "Show level range in wilderness",
		description = "Displays the combat levels you can attack, and be attacked by, under the Wilderness level.")
	public boolean wildernessAttackLevelRange = true;

	// ---- Skills, as this client numbers them (Stats; ChatCommands !cmb reads the same).

	static final int ATTACK = 0;
	static final int DEFENCE = 1;
	static final int STRENGTH = 2;
	static final int HITPOINTS = 3;
	static final int RANGED = 4;
	static final int PRAYER = 5;
	static final int MAGIC = 6;

	static final int MAX_LEVEL = 99;
	/** The highest combat level: every combat skill at 99, (10 * 247 + 13 * 198) / 40. */
	static final int MAX_COMBAT = 126;
	/** The lowest: a new account. RuneLite's MIN_COMBAT_LEVEL. */
	static final int MIN_COMBAT = 3;

	// ---- Components (DeathPlateau-Content pack/interface.pack).

	/** Each combat tab's combat_level, "Combat Lvl: %1" (interface.pack:19840-27437). */
	static final int[] COMBAT_TAB_LEVEL = {
		22331, // combat_axe:combat_level
		22348, // combat_blunt:combat_level
		22366, // combat_bow:combat_level
		22385, // combat_claw:combat_level
		22402, // combat_crossbow:combat_level
		22421, // combat_hacksword:combat_level
		22439, // combat_heavysword:combat_level
		22457, // combat_pickaxe:combat_level
		22463, // combat_scythe:combat_level
		22481, // combat_spear:combat_level
		22499, // combat_spiked:combat_level
		22517, // combat_stabsword:combat_level
		22534, // combat_thrown:combat_level
		22552, // combat_unarmed:combat_level
		22570, // combat_whip:combat_level
		22580, // combat_staff_2:combat_level
		22608, // combat_powered_staff:combat_level
		29603, // combat_salamander:combat_level
		29639, // combat_chinchompa:combat_level
		30331, // combat_bladed_staff:combat_level
	};

	/** questtab_summary:combat, the Character Summary's number (interface.pack:24766). */
	static final int SUMMARY_COMBAT = 27324;

	/** wilderness_overlay and its "Level: %1" text, com_1 (interface.pack:153-155). */
	static final int WILDERNESS_OVERLAY = 193;
	static final int WILDERNESS_LEVEL = 195;
	/** wilderness_underground_overlay and its com_1 (interface.pack:157-159). */
	static final int UNDERGROUND_OVERLAY = 197;
	static final int UNDERGROUND_LEVEL = 199;
	/** Where each counts from, the push_constant in its level script (wilderness_overlay.if). */
	static final int WILDERNESS_BASE_Z = 3520;
	static final int UNDERGROUND_BASE_Z = 9920;

	/** RuneLite's tooltip header and its colour (CombatLevelOverlay). */
	static final String NEXT_LEVEL = "Next combat level:";
	static final int ORANGE = 0xFF981F;
	/** The Wilderness level's own yellow (wilderness_overlay.if colour). */
	static final int YELLOW = 0xFFFF00;

	/** The hovered combat level, {x, y, width, height} in the sidebar, or null; per frame. */
	int[] hovered;

	protected void startUp() {
		this.hovered = null;
		this.addOverlay(new Overlay() {

			public int layer() {
				return LAYER_SIDEBAR;
			}

			public void render(OverlayGraphics g) {
				CombatLevelPlugin.this.renderNextLevel(g);
			}
		});
		this.addOverlay(new Overlay() {

			public boolean movable() {
				return false; // it belongs under the Wilderness level, wherever that is
			}

			public void render(OverlayGraphics g) {
				CombatLevelPlugin.this.renderRange(g);
			}
		});
	}

	protected void shutDown() {
		this.hovered = null;
		// forgotten with the plugin's own copy (Plugin.clearOverlays), or they would never be set again
		this.suffixes.clear();
		// the suffixes go with the plugin (Plugin.clearOverlays); the sidebar is repainted without them
		this.ctx.requestSidebarRedraw();
	}

	// ------------------------------------------------------------------ the sums

	/** The combat level in fortieths: 40 times the precise level, exactly. */
	static int fortieths(int attack, int strength, int defence, int hitpoints, int ranged, int prayer, int magic) {
		int base = 10 * (defence + hitpoints + prayer / 2);
		int melee = 13 * (attack + strength);
		int range = 13 * (ranged * 3 / 2);
		int mage = 13 * (magic * 3 / 2);
		return base + Math.max(Math.max(melee, range), mage);
	}

	/** The level the server would send: whole levels, rounded down. */
	static int level(int[] levels) {
		return fortieths(levels) / 40;
	}

	static int fortieths(int[] levels) {
		return fortieths(levels[ATTACK], levels[STRENGTH], levels[DEFENCE], levels[HITPOINTS], levels[RANGED],
			levels[PRAYER], levels[MAGIC]);
	}

	/** RuneLite's "#.###": "3.4", "126", "45.125" - no trailing zeros, nothing rounded. */
	static String precise(int[] levels) {
		int f = fortieths(levels);
		String fraction = fraction(f);
		return f / 40 + fraction;
	}

	/** The decimal part with its point, or "" for a whole level: what goes after the server's number. */
	static String fraction(int fortieths) {
		int thousandths = fortieths % 40 * 25;
		if (thousandths == 0) {
			return "";
		}
		String digits = String.valueOf(1000 + thousandths).substring(1);
		while (digits.endsWith("0")) {
			digits = digits.substring(0, digits.length() - 1);
		}
		return "." + digits;
	}

	/**
	 * How many levels of the skills named it takes to reach the next combat level, or -1 when
	 * they cannot, at 99. Counted rather than solved, so it is the formula above and nothing
	 * else: one level at a time until the whole level goes up.
	 */
	static int needed(int[] levels, int[] skills) {
		int now = level(levels);
		int[] next = levels.clone();
		for (int added = 1;; added++) {
			// the levels go to whichever named skill is lowest, as a player training both would
			int lowest = -1;
			for (int i = 0; i < skills.length; i++) {
				if (next[skills[i]] < MAX_LEVEL && (lowest == -1 || next[skills[i]] < next[lowest])) {
					lowest = skills[i];
				}
			}
			if (lowest == -1) {
				return -1;
			}
			next[lowest]++;
			if (level(next) > now) {
				return added;
			}
		}
	}

	/**
	 * RuneLite's "Next combat level" lines, in its order, without the two the owner's rule takes
	 * out: "Defence/Hitpoints" is "Defence" alone, and "Prayer" is not there. A row that cannot
	 * raise the level (its skills at 99) is left off, as RuneLite leaves off a maxed one.
	 */
	static List<String> nextLevelLines(int[] levels) {
		List<String> lines = new ArrayList<String>();
		if (level(levels) >= MAX_COMBAT) {
			return lines;
		}
		add(lines, needed(levels, new int[] { ATTACK, STRENGTH }), "Attack/Strength");
		add(lines, needed(levels, new int[] { DEFENCE }), "Defence");
		add(lines, needed(levels, new int[] { RANGED }), "Ranged");
		add(lines, needed(levels, new int[] { MAGIC }), "Magic");
		return lines;
	}

	private static void add(List<String> lines, int n, String what) {
		if (n > 0) {
			lines.add(n + " " + what);
		}
	}

	/** The Wilderness level the box shows at this z, or 0 when it shows none (its script's gt,0 and lt,100). */
	static int wildernessLevel(int z, int baseZ) {
		int level = (z - baseZ) / 8 + 1;
		return level > 0 && level < 100 ? level : 0;
	}

	/** RuneLite's combatAttackRange: "40-64" for level 52 at Wilderness level 12. */
	static String attackRange(int combat, int wilderness) {
		return Math.max(MIN_COMBAT, combat - wilderness) + "-" + Math.min(MAX_COMBAT, combat + wilderness);
	}

	// ------------------------------------------------------------------ the client

	/** Your base levels in the seven combat skills, or null before the server has sent them. */
	int[] levels() {
		int[] levels = new int[7];
		for (int i = 0; i < levels.length; i++) {
			levels[i] = this.ctx.getBaseLevel(i);
			if (levels[i] < 1) {
				return null;
			}
		}
		return levels;
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		int[] levels = this.ctx.isLoggedIn() ? this.levels() : null;
		this.updateDecimals(levels);
		int[] was = this.hovered;
		this.hovered = this.showLevelsUntil && levels != null ? this.hoveredLevel() : null;
		if (this.hovered != null || was != null) {
			this.ctx.requestSidebarRedraw(); // the tooltip comes and goes with the mouse
		}
	}

	/** The decimal after each combat level, or none where the server's number is not the sum's. */
	void updateDecimals(int[] levels) {
		String fraction = null;
		int level = -1;
		if (this.showPreciseCombatLevel && levels != null) {
			int f = fortieths(levels);
			level = f / 40;
			fraction = fraction(f);
		}
		boolean tabAgrees = fraction != null && this.ctx.getCombatLevel() == level;
		for (int i = 0; i < COMBAT_TAB_LEVEL.length; i++) {
			this.suffix(COMBAT_TAB_LEVEL[i], tabAgrees ? fraction : null);
		}
		boolean summaryAgrees = fraction != null && this.ctx.getInterfaceText(SUMMARY_COMBAT).trim().equals(String.valueOf(level));
		this.suffix(SUMMARY_COMBAT, summaryAgrees ? fraction : null);
	}

	/** Last suffix set per component, so the sidebar is only repainted when one changes. */
	private final java.util.Map<Integer, String> suffixes = new java.util.HashMap<Integer, String>();

	private void suffix(int comId, String text) {
		String value = text == null || text.length() == 0 ? null : text;
		String was = this.suffixes.get(comId);
		if (value == null ? was == null : value.equals(was)) {
			return;
		}
		if (value == null) {
			this.suffixes.remove(comId);
		} else {
			this.suffixes.put(comId, value);
		}
		this.setTextSuffix(comId, value);
		this.ctx.requestSidebarRedraw();
	}

	/** The combat level the cursor is over in the side panel, or null. */
	int[] hoveredLevel() {
		int mx = this.ctx.getSidebarMouseX();
		int my = this.ctx.getSidebarMouseY();
		if (mx < 0 || my < 0) {
			return null;
		}
		int[] bounds = this.ctx.getSidebarComponentBounds(SUMMARY_COMBAT);
		if (within(bounds, mx, my)) {
			return bounds;
		}
		for (int i = 0; i < COMBAT_TAB_LEVEL.length; i++) {
			bounds = this.ctx.getSidebarComponentBounds(COMBAT_TAB_LEVEL[i]);
			if (within(bounds, mx, my)) {
				return bounds;
			}
		}
		return null;
	}

	static boolean within(int[] b, int x, int y) {
		return b != null && x >= b[0] && y >= b[1] && x < b[0] + b[2] && y < b[1] + b[3];
	}

	/** The side panel's size (Client's sidebar area). */
	static final int SIDEBAR_W = 190;
	static final int SIDEBAR_H = 261;

	void renderNextLevel(OverlayGraphics g) {
		int[] at = this.hovered;
		int[] levels = at == null ? null : this.levels();
		if (at == null || levels == null || this.ctx.isMenuOpen()) {
			return;
		}
		List<String> lines = nextLevelLines(levels);
		if (lines.isEmpty()) {
			return;
		}
		g.setFont(OverlayGraphics.FONT_NORMAL);
		int width = g.textWidth(NEXT_LEVEL);
		for (int i = 0; i < lines.size(); i++) {
			width = Math.max(width, g.textWidth(lines.get(i)));
		}
		width += 8; // panel()'s padding, both sides
		int height = 8 + (g.lineHeight() + 2) * (lines.size() + 1);
		int x = Math.max(0, Math.min(this.ctx.getSidebarMouseX() - width / 2, SIDEBAR_W - width));
		// under the number, or over it when there is no room below
		int y = at[1] + at[3] + 2;
		if (y + height > SIDEBAR_H) {
			y = Math.max(0, at[1] - height - 2);
		}
		g.panel(x, y, NEXT_LEVEL, lines.toArray(new String[lines.size()]), ORANGE, 0xFFFFFF);
	}

	void renderRange(OverlayGraphics g) {
		String range = this.wildernessRange();
		if (range == null) {
			return;
		}
		int overlay = this.ctx.getOverlayInterfaceId();
		int[] at = this.ctx.getOverlayComponentBounds(overlay == UNDERGROUND_OVERLAY ? UNDERGROUND_LEVEL : WILDERNESS_LEVEL);
		if (at == null) {
			return;
		}
		g.setFont(OverlayGraphics.FONT_NORMAL); // p12_full, the level's own font
		// the level's line is at y + one line (the client draws text from its baseline); this is the next
		g.textCentred(at[0] + at[2] / 2, at[1] + 2 * g.lineHeight(), range, YELLOW);
	}

	/** The range to show under the Wilderness level now, or null when there is none to show. */
	String wildernessRange() {
		if (!this.wildernessAttackLevelRange || !this.ctx.isLoggedIn()) {
			return null;
		}
		int overlay = this.ctx.getOverlayInterfaceId();
		int base = overlay == WILDERNESS_OVERLAY ? WILDERNESS_BASE_Z : overlay == UNDERGROUND_OVERLAY ? UNDERGROUND_BASE_Z : -1;
		int combat = this.ctx.getCombatLevel();
		if (base == -1 || combat < MIN_COMBAT) {
			return null;
		}
		int wilderness = wildernessLevel(this.ctx.getWorldZ(), base);
		return wilderness == 0 ? null : attackRange(combat, wilderness);
	}
}
