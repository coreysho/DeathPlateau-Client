package jagex2.client.plugin.event;

import java.util.ArrayList;
import java.util.List;

/**
 * The right-click menu is being built with the cursor over the side panel, and a plugin may add
 * rows of its own there: Quest list's "Search" and "Show" buttons, which it draws itself at the
 * top of the quest list. Posted every frame the cursor is over the panel, as the menu is built,
 * so a handler checks {@link #interfaceId} and the point first and does as little as it can.
 * API level 28.
 *
 * A ROW ADDED HERE DOES NOTHING IN THE CLIENT. It sends nothing to the server: choosing it posts a
 * {@link SidebarMenuOptionClicked} to the plugins, and that is the whole of what it does.
 *
 * IT NEVER TAKES A CLICK FROM THE GAME. The client asks for these rows before the tab's own, and
 * its action sorts below every interface action, so wherever the tab offers anything - a quest
 * row's "Read Journal", a prayer, an item - that stays the left click and the plugin's row is
 * only in the right-click menu under it. Only over EMPTY panel, where the game offers nothing
 * but Cancel, is a plugin's first row what a left click does: which is what a button drawn on
 * empty panel needs, and could never steal anything.
 */
public final class SidebarMenuOpening {

	/** The interface the side panel is showing: the open tab's, or a side modal's. */
	public final int interfaceId;

	/** The cursor, in the side panel's own coordinates - those {@code Overlay.LAYER_SIDEBAR} draws in. */
	public final int x;
	public final int y;

	private List<String> options;

	public SidebarMenuOpening(int interfaceId, int x, int y) {
		this.interfaceId = interfaceId;
		this.x = x;
		this.y = y;
	}

	/** Whether the cursor is inside this rectangle, in side panel coordinates. */
	public boolean isOver(int left, int top, int width, int height) {
		return this.x >= left && this.y >= top && this.x < left + width && this.y < top + height;
	}

	/**
	 * Adds a row. Colour tags are taken out of the option, so a row cannot be dressed up as one of
	 * the game's. Rows are shown in the order added, top first; the first is the left click over
	 * empty panel.
	 */
	public void add(String option) {
		if (option == null || option.trim().length() == 0) {
			return;
		}
		if (this.options == null) {
			this.options = new ArrayList<String>(2);
		}
		String clean = option.trim().replace("@", "");
		if (!this.options.contains(clean)) {
			this.options.add(clean);
		}
	}

	/** What was added, top first. For the client, which puts them on the menu. */
	public List<String> options() {
		return this.options == null ? java.util.Collections.<String>emptyList() : this.options;
	}
}
