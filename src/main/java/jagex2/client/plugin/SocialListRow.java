package jagex2.client.plugin;

/**
 * One name on the friends or ignore list as it is drawn on the sidebar right now, from
 * {@link PluginContext#getSocialListRows()}. Level 18 (Friend Notes).
 *
 * IN THE SIDEBAR'S COORDINATES, the ones an {@link Overlay#LAYER_SIDEBAR} overlay draws in, and
 * after the list's scroll: a name scrolled out of the list's box is not here at all, and one cut
 * by its edge says so through {@link #clipTop} and {@link #clipBottom}.
 */
public final class SocialListRow {

	/** The name as the list shows it: "Iron Zezima". */
	public final String name;

	/** True for the ignore list, false for the friends list. */
	public final boolean ignoreList;

	/** The name's text component: its left edge, top, width and height. The name starts at x. */
	public final int x;
	public final int y;
	public final int width;
	public final int height;

	/** The part of the list's box the row may be seen in, top and bottom (exclusive). */
	public final int clipTop;
	public final int clipBottom;

	SocialListRow(String name, boolean ignoreList, int x, int y, int width, int height, int clipTop, int clipBottom) {
		this.name = name;
		this.ignoreList = ignoreList;
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
		this.clipTop = clipTop;
		this.clipBottom = clipBottom;
	}

	/** Whether the whole row is inside the list's box, not cut by its top or bottom edge. */
	public boolean isWhole() {
		return this.y >= this.clipTop && this.y + this.height <= this.clipBottom;
	}

	/** Whether a point in the sidebar's coordinates is on the visible part of the row. */
	public boolean contains(int px, int py) {
		return px >= this.x && px < this.x + this.width && py >= Math.max(this.y, this.clipTop)
			&& py < Math.min(this.y + this.height, this.clipBottom);
	}
}
