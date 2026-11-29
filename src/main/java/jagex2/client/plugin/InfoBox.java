package jagex2.client.plugin;

/**
 * One small square on the info box row: a picture, a few characters of text over its bottom
 * edge, and a tooltip when the cursor is on it. RuneLite's InfoBox, for this client.
 *
 * WHY A ROW THE CLIENT DRAWS, NOT AN OVERLAY EACH PLUGIN DRAWS. Timers and Boss timers both put
 * boxes in the top corner, and two plugins drawing their own rows draw them on top of each other.
 * So a plugin hands its boxes to {@link Plugin#addInfoBox} and the manager draws every running
 * plugin's boxes as one row, in one place, that the player can Alt-drag as a whole. A box belongs
 * to its plugin: turning the plugin off takes its boxes away, as it does its overlays.
 *
 * A BOX IS A VALUE THE PLUGIN KEEPS CHANGING. The text is a countdown, so the plugin sets it each
 * tick rather than adding a new box; the row reads whatever the box says at the moment it draws.
 * Everything here is read and written on the game thread.
 *
 * THE PICTURE IS ASKED FOR BY WHAT IT IS - an item, or an interface component such as a spell's
 * button - and looked up when the row is drawn, because neither exists before the cache has
 * loaded. A box with neither, or whose picture the cache cannot give, shows its label instead.
 */
public final class InfoBox {

	private final String name;

	private Sprite icon;
	private int objId = -1;
	private int componentId = -1;
	private String label;
	private String text = "";
	private int textColour = 0xFFFFFF;
	private String tooltip;

	/** @param name what the box is, which is also its tooltip until one is set. */
	public InfoBox(String name) {
		this.name = name == null ? "" : name;
		this.label = this.name;
	}

	public String getName() {
		return this.name;
	}

	/** The item whose inventory picture this box shows. */
	public InfoBox setObjIcon(int objId) {
		this.objId = objId;
		return this;
	}

	public int getObjIcon() {
		return this.objId;
	}

	/**
	 * An interface component whose picture this box shows - a spell's button in a spellbook, say.
	 * Tried before the item, so a box can name both and fall back to the item.
	 */
	public InfoBox setComponentIcon(int componentId) {
		this.componentId = componentId;
		return this;
	}

	public int getComponentIcon() {
		return this.componentId;
	}

	/** A picture the plugin already has, used ahead of either lookup. */
	public InfoBox setIcon(Sprite icon) {
		this.icon = icon;
		return this;
	}

	/** A few letters drawn when there is no picture. Defaults to the name. */
	public InfoBox setLabel(String label) {
		this.label = label == null ? "" : label;
		return this;
	}

	public String getLabel() {
		return this.label;
	}

	/** What is written along the bottom - a countdown, a count. Empty for nothing. */
	public InfoBox setText(String text) {
		this.text = text == null ? "" : text;
		return this;
	}

	public String getText() {
		return this.text;
	}

	public InfoBox setTextColour(int rgb) {
		this.textColour = rgb;
		return this;
	}

	public int getTextColour() {
		return this.textColour;
	}

	/** The words shown when the cursor is over the box; lines split on "|". Null is the name. */
	public InfoBox setTooltip(String tooltip) {
		this.tooltip = tooltip;
		return this;
	}

	public String getTooltip() {
		return this.tooltip == null ? this.name : this.tooltip;
	}

	/** The picture, from whatever this box names, or null to draw the label. */
	Sprite resolveIcon(PluginContext ctx) {
		if (this.icon != null) {
			return this.icon;
		}
		if (ctx == null) {
			return null;
		}
		if (this.componentId >= 0) {
			Sprite sprite = ctx.getComponentSprite(this.componentId, true);
			if (sprite != null) {
				return sprite;
			}
		}
		if (this.objId >= 0) {
			return ctx.getObjIcon(this.objId, 1);
		}
		return null;
	}
}
