package jagex2.client.plugin.event;

/**
 * A player chose a row a plugin added with {@link SidebarMenuOpening#add}. Nothing else happens:
 * the row sends nothing and does nothing in the client, so this event is the whole of what
 * clicking it does. API level 28.
 *
 * The interface and the point are the ones the menu was built over, read when it was built - the
 * menu is not rebuilt while it is open, so they are where the player saw the row.
 */
public final class SidebarMenuOptionClicked {

	/** The option, as the plugin added it: "Search quest list". */
	public final String option;

	/** As {@link SidebarMenuOpening}: the interface on the panel and the point, in its coordinates. */
	public final int interfaceId;
	public final int x;
	public final int y;

	public SidebarMenuOptionClicked(String option, int interfaceId, int x, int y) {
		this.option = option == null ? "" : option;
		this.interfaceId = interfaceId;
		this.x = x;
		this.y = y;
	}
}
