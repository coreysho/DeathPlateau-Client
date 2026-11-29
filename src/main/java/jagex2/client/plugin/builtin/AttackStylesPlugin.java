package jagex2.client.plugin.builtin;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;

/**
 * RuneLite's Attack Styles: a box naming the style you are fighting with and what it trains -
 * "Aggressive (Strength)", "Longrange (Ranged and Defence)" - in red when it trains a skill you
 * said you do not want to, and the option of taking those styles off the combat tab altogether.
 *
 * WHERE THE STYLE COMES FROM. The client is never told a weapon's category, but the server tells it
 * which combat tab to put up for one (~update_weapon_category, IF_SETTAB into tab 0) and which of
 * that tab's buttons is lit (%com_mode, transmit=yes). Those two numbers are looked up in
 * {@link AttackStyleTable}, which tools/attackstyles/make_styles.py generates from the content: the
 * tab's dbrow gives the damagestyle for the mode, and give_combat_experience what it trains. So the
 * box says what the server will award, not what the button is called - a salamander's Flare is
 * "Rapid (Ranged)", a trident's third button "Defensive casting (Magic and Defence)".
 *
 * WHAT IS DIFFERENT FROM RUNELITE. RuneLite's box says the style's name alone; this one adds the
 * skills in brackets, "Shared" for Controlled's three. Hitpoints is never named: every style trains
 * it, and no plugin here shows hitpoints. Defensive casting is the staff tab's second Spell box,
 * which is a style of its own in this game (mode 4) rather than RuneLite's varbit.
 */
@PluginDescriptor(
	name = "Attack Styles",
	description = "Your attack style and the skills it trains, with a warning for skills you do not want to train",
	key = "attack-styles",
	apiLevel = 16
)
public final class AttackStylesPlugin extends Plugin {

	// RuneLite's options, under RuneLite's keys.

	@ConfigItem(keyName = "alwaysShowStyle", name = "Always show style",
		description = "Show the attack style at all times, not only when it trains a skill you are warned about")
	public boolean alwaysShowStyle = true;

	@ConfigItem(keyName = "warnForAttack", name = "Warn for Attack",
		description = "Show a warning when a style that trains Attack is selected")
	public boolean warnForAttack = false;

	@ConfigItem(keyName = "warnForStrength", name = "Warn for Strength",
		description = "Show a warning when a style that trains Strength is selected")
	public boolean warnForStrength = false;

	@ConfigItem(keyName = "warnForDefensive", name = "Warn for Defence",
		description = "Show a warning when a style that trains Defence is selected")
	public boolean warnForDefence = false;

	@ConfigItem(keyName = "warnForRanged", name = "Warn for Ranged",
		description = "Show a warning when a style that trains Ranged is selected")
	public boolean warnForRanged = false;

	@ConfigItem(keyName = "warnForMagic", name = "Warn for Magic",
		description = "Show a warning when a style that trains Magic is selected")
	public boolean warnForMagic = false;

	@ConfigItem(keyName = "hideAutoRetaliate", name = "Hide auto retaliate",
		description = "Hide the Auto Retaliate button on the combat options tab")
	public boolean hideAutoRetaliate = false;

	@ConfigItem(keyName = "removeWarnedStyles", name = "Remove warned styles",
		description = "Take the styles you are warned about off the combat options tab")
	public boolean removeWarnedStyles = false;

	/** The side tab the combat options go in: if_settab(<tab>, 0) in player_attackstyles.rs2. */
	static final int COMBAT_TAB = 0;

	/** RuneLite's title colours: white, and red for a warned style. */
	static final int WHITE = 0xFFFFFF;
	static final int RED = 0xFF0000;

	/** What the hidden set was last worked out from, so it is only rebuilt when that changes. */
	private int hiddenFor = Integer.MIN_VALUE;

	protected void startUp() {
		this.hiddenFor = Integer.MIN_VALUE;
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				AttackStylesPlugin.this.draw(g);
			}
		});
	}

	protected void shutDown() {
		// The hidden buttons come back by themselves: the manager clears a stopped plugin's set.
		this.hiddenFor = Integer.MIN_VALUE;
	}

	// ------------------------------------------------------------------ the style

	/** The row in AttackStyleTable of the tab on screen, or -1 when it is not a combat tab. */
	int tab() {
		return this.ctx == null ? -1 : AttackStyleTable.indexOf(this.ctx.getTabInterfaceId(COMBAT_TAB));
	}

	int mode() {
		return this.ctx == null ? -1 : this.ctx.getVarp(AttackStyleTable.VARP_COM_MODE);
	}

	/** The damagestyle for a tab row and %com_mode, or -1 when the mode is not one of its buttons. */
	static int style(int tab, int mode) {
		if (tab < 0 || tab >= AttackStyleTable.STYLE.length || mode < 0 || mode >= AttackStyleTable.STYLE[tab].length) {
			return -1;
		}
		return AttackStyleTable.STYLE[tab][mode];
	}

	/** "Aggressive (Strength)", "Controlled (Shared)", "Longrange (Ranged and Defence)". */
	static String text(int style) {
		if (style < 0 || style >= AttackStyleTable.STYLE_NAME.length) {
			return null;
		}
		return AttackStyleTable.STYLE_NAME[style] + " (" + skills(style) + ")";
	}

	/** The skills a style trains, as the box says them. */
	static String skills(int style) {
		int[] skills = AttackStyleTable.STYLE_SKILLS[style];
		// Controlled's three: RuneLite and the game both call it shared.
		if (skills.length >= 3) {
			return "Shared";
		}
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < skills.length; i++) {
			if (i > 0) {
				out.append(" and ");
			}
			out.append(AttackStyleTable.SKILL_NAMES[skills[i]]);
		}
		return out.toString();
	}

	/** Whether the player has ticked "Warn for" a skill, by SKILL_NAMES index. */
	boolean warnFor(int skill) {
		switch (skill) {
			case 0:
				return this.warnForAttack;
			case 1:
				return this.warnForStrength;
			case 2:
				return this.warnForDefence;
			case 3:
				return this.warnForRanged;
			case 4:
				return this.warnForMagic;
			default:
				return false;
		}
	}

	/** Whether a style trains any skill the player is warned about. */
	boolean warned(int style) {
		if (style < 0 || style >= AttackStyleTable.STYLE_SKILLS.length) {
			return false;
		}
		int[] skills = AttackStyleTable.STYLE_SKILLS[style];
		for (int i = 0; i < skills.length; i++) {
			if (this.warnFor(skills[i])) {
				return true;
			}
		}
		return false;
	}

	/** What the box says now, or null for no box. */
	String shown() {
		int style = style(this.tab(), this.mode());
		if (style < 0 || this.ctx == null || !this.ctx.isLoggedIn()) {
			return null;
		}
		return this.alwaysShowStyle || this.warned(style) ? text(style) : null;
	}

	// ------------------------------------------------------------------ the combat tab

	/** Every component the settings take off a tab: warned styles' buttons, and Auto Retaliate. */
	int[] hidden(int tab) {
		if (tab < 0 || tab >= AttackStyleTable.TAB.length) {
			return null;
		}
		int n = 0;
		int[][] parts = AttackStyleTable.PARTS[tab];
		for (int mode = 0; mode < parts.length; mode++) {
			if (this.removeWarnedStyles && this.warned(AttackStyleTable.STYLE[tab][mode])) {
				n += parts[mode].length;
			}
		}
		if (this.hideAutoRetaliate) {
			n += AttackStyleTable.AUTO_RETALIATE[tab].length;
		}
		if (n == 0) {
			return null;
		}
		int[] out = new int[n];
		int at = 0;
		for (int mode = 0; mode < parts.length; mode++) {
			if (this.removeWarnedStyles && this.warned(AttackStyleTable.STYLE[tab][mode])) {
				System.arraycopy(parts[mode], 0, out, at, parts[mode].length);
				at += parts[mode].length;
			}
		}
		if (this.hideAutoRetaliate) {
			System.arraycopy(AttackStyleTable.AUTO_RETALIATE[tab], 0, out, at, AttackStyleTable.AUTO_RETALIATE[tab].length);
		}
		return out;
	}

	/** Everything hidden() depends on, as one number, so a frame that changes nothing costs nothing. */
	int hiddenKey(int tab) {
		int key = tab + 1;
		for (int skill = 0; skill < AttackStyleTable.SKILL_NAMES.length; skill++) {
			key = key * 2 + (this.warnFor(skill) ? 1 : 0);
		}
		return (key * 2 + (this.removeWarnedStyles ? 1 : 0)) * 2 + (this.hideAutoRetaliate ? 1 : 0);
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		// Every frame, because a setting ticked on the panel should take the button away at once,
		// and the tab can be swapped by any packet; the key makes an unchanged frame free.
		int tab = this.tab();
		int key = this.hiddenKey(tab);
		if (key != this.hiddenFor) {
			this.hiddenFor = key;
			this.setHiddenComponents(this.hidden(tab));
		}
	}

	// ------------------------------------------------------------------ the box

	static final int PADDING = 4;
	static final int MARGIN = 4;

	/**
	 * RuneLite's box: the style as a title, white, or red when warned, in a panel as wide as the
	 * words and ten more. Bottom right of the game view, where RuneLite puts it (ABOVE_CHATBOX_RIGHT);
	 * Alt-drag moves it.
	 */
	void draw(OverlayGraphics g) {
		String text = this.shown();
		if (text == null) {
			return;
		}
		int colour = this.warned(style(this.tab(), this.mode())) ? RED : WHITE;
		int width = g.textWidth(text) + 10;
		// Two more below than above: the line height stops at the baseline's descent, and a "g"
		// in "Defensive casting" otherwise sits on the border.
		int height = g.lineHeight() + PADDING * 2 + 2;
		int x = Math.max(0, g.width() - width - MARGIN);
		int y = Math.max(0, g.height() - height - MARGIN);
		g.fillAlpha(x, y, width, height, SkillingBox.BACKGROUND, SkillingBox.BACKGROUND_ALPHA);
		g.box(x, y, width, height, SkillingBox.BORDER_OUTER);
		g.box(x + 1, y + 1, width - 2, height - 2, SkillingBox.BORDER_INNER);
		g.textCentred(x + width / 2, y + PADDING + g.lineHeight() - 1, text, colour);
	}
}
