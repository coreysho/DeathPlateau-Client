package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.SidebarMenuOpening;
import jagex2.client.plugin.event.SidebarMenuOptionClicked;

/**
 * RuneLite's Quest List: a search box and a filter on the quest tab - show only the quests not
 * started, in progress, completed or not completed - with the list closed up round what is left.
 * This is the plugin as RuneLite had it before Old School built the filter into the game (its
 * QuestListPlugin of 2019-2021), which is the version this tab needs: ours has no filter of its own.
 *
 * THE TAB IS THE SERVER'S, read not guessed. DeathPlateau-Content scripts/interfaces/questlist.if
 * (interface 638) holds one text row per quest inside the scroll layer com_0 (639), under two
 * headers, "Free Quests" and "Members' Quests", fifteen pixels apart. The server colours each row
 * as the Quests page is shown (quests.rs2's questlist_recolour): red for not started, yellow in
 * progress, green done. That colour is the only state the client can read - half the quests'
 * progress varps are never sent - and it arrives in fifteen bits, so a red row reads 0xF80000 and
 * the state is judged on each channel's top five bits.
 *
 * WHAT THE PLUGIN DOES TO THE TAB: rows hidden (Plugin.setHiddenComponents), rows moved up into the
 * gaps (Plugin.moveComponent, as the server's if_setposition would) and the scroll layer shortened
 * (setScrollHeight). Every row still does what it did - Read Journal is the server's - and all of it
 * goes back when the plugin stops.
 *
 * THE BUTTONS are drawn by the plugin at the right of the "Quest Points" line, where the tab offers
 * nothing to click, and answer through SidebarMenuOpening: the filter's left click moves to the
 * next filter as RuneLite's did, and its right-click menu names every filter; the search opens the
 * game's own input box over the chat, and the list narrows as you type. A search shows every quest
 * whose name matches whatever the filter says, as RuneLite's did.
 *
 * ORDER is the one thing added: RuneLite's list kept the game's order. "By progress" puts the quests
 * in progress first, then those not started, then those done, in each section.
 */
@PluginDescriptor(
	name = "Quest List",
	description = "Adds searching and filtering to the quest list",
	key = "questlist",
	apiLevel = 28
)
public final class QuestListPlugin extends Plugin {

	/** pack/interface.pack: 638=questlist, 639=questlist:com_0 (the scroll layer). */
	static final int QUESTLIST = 638;
	static final int LIST = 639;

	/** RuneLite's QUEST_HEADERS, as questlist.if writes them. */
	static final String FREE_HEADER = "Free Quests";
	static final String MEMBERS_HEADER = "Members' Quests";

	/**
	 * questlist.if: com_0's scroll of 1706 runs six pixels past its last row (zogre at 1685, fifteen
	 * high). The list keeps that margin under whatever it ends on.
	 */
	static final int BOTTOM_MARGIN = 6;

	/** The states, RuneLite's QuestState in its cycling order. */
	static final int NOT_STARTED = 0;
	static final int IN_PROGRESS = 1;
	static final int COMPLETE = 2;
	static final int ALL = 3;
	static final int NOT_COMPLETED = 4;
	static final String[] STATE_NAMES = { "Not started", "In progress", "Completed", "All", "Not Completed" };

	/** The filter button's colour per state: RuneLite showed an orb of about these colours. */
	static final int[] STATE_COLOURS = { 0xFF0000, 0xFFFF00, 0x0DC10D, 0x3C9BE8, 0xFF9933 };

	/** Where the buttons sit, in side panel coordinates: right of "Quest Points:" (qp, y 30). */
	static final int BUTTON_Y = 29;
	static final int BUTTON_SIZE = 15;
	static final int FILTER_X = 150;
	static final int SEARCH_X = 168;

	static final String MENU_SEARCH = "Search quest list";
	static final String MENU_CLEAR = "Clear search";
	static final String MENU_SHOW = "Show ";

	static final String ORDER_GAME = "Alphabetical";
	static final String ORDER_PROGRESS = "By progress";

	@ConfigItem(keyName = "order", name = "Order",
		description = "The game's own order, or quests in progress first, then not started, then done",
		choices = { ORDER_GAME, ORDER_PROGRESS })
	public String order = ORDER_GAME;

	/** RuneLite's currentFilterState: All at every login. */
	int filter = ALL;

	/** The search as it stands - typed so far while the box is open, kept after Enter. */
	String search = "";

	/** Whether the search box this plugin opened is up, so its closing can be noticed. */
	boolean searchOpen;

	protected void startUp() {
		this.filter = ALL;
		this.search = "";
		this.searchOpen = false;
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SIDEBAR;
			}

			public boolean movable() {
				return false;
			}

			public void render(OverlayGraphics g) {
				QuestListPlugin.this.drawButtons(g);
			}
		});
	}

	protected void shutDown() {
		this.search = "";
		this.searchOpen = false;
		// The hidden rows, the moves and the scroll are put back by the manager as the plugin stops.
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (event.isLoggedIn()) {
			this.filter = ALL;
			this.search = "";
			this.searchOpen = false;
		}
	}

	// ------------------------------------------------------------------ what a row is

	/** A row's state from the colour the server drew it in, or -1 for a colour that is none of them. */
	static int stateOf(int colour) {
		if (colour < 0) {
			return -1;
		}
		int r = colour >> 16 & 0xF8;
		int g = colour >> 8 & 0xF8;
		int b = colour & 0xF8;
		if (b != 0) {
			return -1;
		}
		if (r == 0xF8 && g == 0) {
			return NOT_STARTED;
		}
		if (r == 0xF8 && g == 0xF8) {
			return IN_PROGRESS;
		}
		if (r == 0 && g == 0xF8) {
			return COMPLETE;
		}
		return -1;
	}

	/**
	 * RuneLite's hide rule: a search shows what matches it, whatever the filter; otherwise the
	 * filter decides, with Not Completed showing everything but the green rows.
	 */
	static boolean hidden(String name, int state, int filter, String search) {
		if (search != null && search.length() > 0) {
			return name.toLowerCase().indexOf(search.toLowerCase()) < 0;
		}
		if (filter == NOT_COMPLETED) {
			return state == COMPLETE;
		}
		return filter != ALL && state != filter;
	}

	/** "By progress": in progress, then not started, then done, then anything unrecognised. */
	static int progressRank(int state) {
		switch (state) {
		case IN_PROGRESS:
			return 0;
		case NOT_STARTED:
			return 1;
		case COMPLETE:
			return 2;
		default:
			return 3;
		}
	}

	/** One row of the list as the interface has it. */
	static final class Row {

		final int id;
		final int y;
		final String name;
		final int state;
		final boolean header;

		Row(int id, int y, String name, int state, boolean header) {
			this.id = id;
			this.y = y;
			this.name = name;
			this.state = state;
			this.header = header;
		}
	}

	/**
	 * Where every row goes: {id, new y} for each shown row, in the order given, and hidden ids in
	 * {@code hide}. Returns the bottom of the last row, for the scroll.
	 *
	 * THE SPACING IS THE INTERFACE'S, measured off the rows as they come rather than written in: the
	 * step between two quests, a header's distance to its first quest, and the gap before the next
	 * header - so a regenerated questlist.if with other spacing is closed up in its own spacing.
	 */
	static int layout(List<Row> rows, int filter, String search, boolean byProgress, List<int[]> place,
			List<Integer> hide) {
		// Rows in the interface's order, top down, grouped under their headers.
		List<Row> sorted = new ArrayList<Row>(rows);
		Collections.sort(sorted, new Comparator<Row>() {
			public int compare(Row a, Row b) {
				return a.y < b.y ? -1 : a.y > b.y ? 1 : 0;
			}
		});
		List<List<Row>> sections = new ArrayList<List<Row>>();
		List<Row> headers = new ArrayList<Row>();
		for (int i = 0; i < sorted.size(); i++) {
			Row r = sorted.get(i);
			if (r.header || sections.isEmpty()) {
				sections.add(new ArrayList<Row>());
				headers.add(r.header ? r : null);
			}
			if (!r.header) {
				sections.get(sections.size() - 1).add(r);
			}
		}
		int step = 15;
		int headerGap = 18;
		int sectionGap = 5;
		for (int s = 0; s < sections.size(); s++) {
			List<Row> sec = sections.get(s);
			if (sec.size() >= 2) {
				step = sec.get(1).y - sec.get(0).y;
			}
			if (headers.get(s) != null && !sec.isEmpty()) {
				headerGap = sec.get(0).y - headers.get(s).y;
			}
			if (s + 1 < sections.size() && headers.get(s + 1) != null && !sec.isEmpty()) {
				sectionGap = headers.get(s + 1).y - (sec.get(sec.size() - 1).y + step);
			}
		}
		int y = sorted.isEmpty() ? 0 : sorted.get(0).y;
		int bottom = y;
		for (int s = 0; s < sections.size(); s++) {
			Row header = headers.get(s);
			List<Row> sec = new ArrayList<Row>(sections.get(s));
			if (byProgress) {
				// Stable: within a rank the game's own (alphabetical) order stands.
				Collections.sort(sec, new Comparator<Row>() {
					public int compare(Row a, Row b) {
						return progressRank(a.state) - progressRank(b.state);
					}
				});
			}
			if (header != null) {
				place.add(new int[] { header.id, y });
				bottom = y + step;
				y += headerGap;
			}
			for (int i = 0; i < sec.size(); i++) {
				Row r = sec.get(i);
				if (hidden(r.name, r.state, filter, search)) {
					hide.add(r.id);
					continue;
				}
				place.add(new int[] { r.id, y });
				bottom = y + step;
				y += step;
			}
			// The next header follows the last thing shown, a section with nothing left in it
			// keeping its header, as RuneLite's did.
			y = bottom + sectionGap;
		}
		return bottom;
	}

	// ------------------------------------------------------------------ every frame the list is up

	@Subscribe
	public void onClientTick(ClientTick event) {
		PluginContext ctx = this.ctx;
		if (!ctx.isLoggedIn()) {
			return;
		}
		// The live search: the box narrows the list as it is typed in, and closing it some other way
		// than Enter clears it, as RuneLite's onClose does.
		if (this.searchOpen) {
			String typed = this.getOpenTextInput();
			if (typed == null) {
				this.searchOpen = false;
				this.search = "";
			} else {
				this.search = typed;
			}
		}
		int[] children = ctx.getSidebarChildren(LIST);
		if (children == null) {
			return;   // the Quests page is not the one on the panel
		}
		List<Row> rows = new ArrayList<Row>(children.length);
		for (int i = 0; i < children.length; i++) {
			int id = children[i];
			int[] at = ctx.getSidebarComponentPlace(id);
			if (at == null) {
				continue;
			}
			String name = SkillingSession.plain(ctx.getInterfaceText(id));
			boolean header = name.equals(FREE_HEADER) || name.equals(MEMBERS_HEADER);
			rows.add(new Row(id, at[1], name, stateOf(ctx.getSidebarComponentColour(id)), header));
		}
		List<int[]> place = new ArrayList<int[]>();
		List<Integer> hide = new ArrayList<Integer>();
		int bottom = layout(rows, this.filter, this.search, ORDER_PROGRESS.equals(this.order), place, hide);
		int[] hidden = new int[hide.size()];
		for (int i = 0; i < hidden.length; i++) {
			hidden[i] = hide.get(i);
		}
		this.setHiddenComponents(hidden);
		for (int i = 0; i < place.size(); i++) {
			int[] p = place.get(i);
			int[] at = ctx.getSidebarComponentPlace(p[0]);
			if (at != null) {
				this.moveComponent(p[0], 0, p[1] - at[1]);
			}
		}
		this.setScrollHeight(LIST, bottom + BOTTOM_MARGIN);
	}

	// ------------------------------------------------------------------ the buttons

	/** Whether the Quests page is the one on the side panel. */
	private boolean listShown() {
		return this.ctx.getSidebarChildren(LIST) != null;
	}

	@Subscribe
	public void onSidebarMenuOpening(SidebarMenuOpening event) {
		if (event.interfaceId != QUESTLIST || !this.listShown()) {
			return;
		}
		if (event.isOver(FILTER_X, BUTTON_Y, BUTTON_SIZE, BUTTON_SIZE)) {
			// The left click is RuneLite's: on to the next filter. The rest pick one outright.
			int next = (this.filter + 1) % STATE_NAMES.length;
			event.add(MENU_SHOW + STATE_NAMES[next]);
			for (int i = 1; i < STATE_NAMES.length; i++) {
				event.add(MENU_SHOW + STATE_NAMES[(next + i) % STATE_NAMES.length]);
			}
		} else if (event.isOver(SEARCH_X, BUTTON_Y, BUTTON_SIZE, BUTTON_SIZE)) {
			if (this.search.length() > 0 || this.searchOpen) {
				event.add(MENU_CLEAR);
			}
			event.add(MENU_SEARCH);
		}
	}

	@Subscribe
	public void onSidebarMenuOptionClicked(SidebarMenuOptionClicked event) {
		if (event.interfaceId != QUESTLIST) {
			return;
		}
		if (event.option.startsWith(MENU_SHOW)) {
			String which = event.option.substring(MENU_SHOW.length());
			for (int i = 0; i < STATE_NAMES.length; i++) {
				if (STATE_NAMES[i].equals(which)) {
					this.filter = i;
				}
			}
			this.ctx.requestSidebarRedraw();
		} else if (event.option.equals(MENU_SEARCH)) {
			this.openSearch();
		} else if (event.option.equals(MENU_CLEAR)) {
			this.search = "";
			this.searchOpen = false;
			this.ctx.requestSidebarRedraw();
		}
	}

	private void openSearch() {
		this.searchOpen = true;
		this.openTextInput("Search quest list", this.search, new java.util.function.Consumer<String>() {
			public void accept(String typed) {
				QuestListPlugin.this.searchOpen = false;
				QuestListPlugin.this.search = typed == null ? "" : typed.trim();
				QuestListPlugin.this.ctx.requestSidebarRedraw();
			}
		});
	}

	private void drawButtons(OverlayGraphics g) {
		if (!this.ctx.isLoggedIn() || !this.listShown()) {
			return;
		}
		int r = BUTTON_SIZE / 2;
		// The filter: a disc in the colour of what is shown, ringed in the tab's own orange.
		SkillingBox.pie(g, FILTER_X + r, BUTTON_Y + r, r - 1, 1.0, STATE_COLOURS[this.filter], 255, 0x3A3127);
		// The search: a lens and a handle, lit while a search is narrowing the list.
		int lens = this.search.length() > 0 || this.searchOpen ? 0xFFFF00 : 0xEB981F;
		int cx = SEARCH_X + r - 2;
		int cy = BUTTON_Y + r - 2;
		SkillingBox.pie(g, cx, cy, 4, 0.0, 0, 0, lens);
		for (int i = 0; i < 4; i++) {
			g.fill(cx + 3 + i, cy + 3 + i, 2, 2, lens);
		}
	}
}
