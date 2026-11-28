package jagex2.client.plugin.builtin;

import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.ConfigList;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameTick;

/**
 * RuneLite's Fairy Rings: a list of every code you can search by place, a click to dial one, and
 * where the dial points written on the window.
 *
 * WHAT IS TAKEN FROM RUNELITE. Its search filters the ring list as you type and its rows are the
 * code with the place beside it; it writes the current code's destination onto the window's
 * confirm button, from the three dial varbits. All three are here: the list is the plugin's page
 * with a search box that filters on every keystroke, and the destination is drawn just above the
 * ENTER lever.
 *
 * WHAT IS DIFFERENT, AND WHY.
 *   - The list is on the sidebar, not inside the window. This window is the content's own
 *     hand-written panel (area_lostcity/interfaces/fairy_rings.if) and fills the view; a plugin
 *     here hands over rows, not widgets, so the rows go on a page that opens with the ring.
 *   - Clicking a row turns the dial. Old School's travel log does that in its own scripts; this
 *     window has no log, so the plugin presses the dial's arrows - the same clicks a player makes,
 *     at most two a dial - and leaves the lever to the player.
 *   - The destination comes off the letters, not a varbit: %fairy_ring_dial is not transmit=yes
 *     (configs/fairy_rings.varp), so the letters the server writes are all the client knows.
 *   - A code that goes nowhere says the game's own "Nothing happens" (fairy_rings.rs2:239), not
 *     RuneLite's "Invalid location" - this content says on purpose that such codes are not invalid.
 *   - No tags. RuneLite's "Edit Tags" types into a chatbox prompt, which a plugin here has no way
 *     to open; searching the place names covers the same ground.
 *
 * THE CODES ARE GENERATED, never written down here: FairyRingCodes comes out of the content by
 * tools/fairyrings/make_codes.py, so a ring added in the content is a regenerated table, not a
 * list somebody has to remember to edit.
 */
@PluginDescriptor(
	name = "Fairy rings",
	description = "Search fairy ring codes by place, dial one with a click, and see where the dial points",
	key = "fairy-rings",
	apiLevel = 15
)
public final class FairyRingsPlugin extends Plugin {

	@ConfigItem(keyName = "autoOpen", name = "Open the list with the ring",
		description = "Show the code list on the sidebar whenever a fairy ring's dial opens")
	public boolean autoOpen = true;

	@ConfigItem(keyName = "showDestination", name = "Show where the dial points",
		description = "Write the current code's destination on the dial")
	public boolean showDestination = true;

	/** The yellow the window's own letters and ENTER are drawn in (fairy_rings.if: colour=0xFFFF00). */
	static final int COLOUR_PLACE = 0xFFFF00;
	static final int COLOUR_NOWHERE = 0xC0C0C0;

	/** How a button press reaches the server. The client, normally; a recorder in a test. */
	interface Buttons {
		boolean press(int comId);
	}

	final FairyRingDial dial = new FairyRingDial();

	/** Whether the dial window is open, and the code it shows (null when closed or unreadable). */
	boolean open;
	String current;

	/** What the search box holds. */
	String query = "";

	Buttons buttons = new Buttons() {

		public boolean press(int comId) {
			return FairyRingsPlugin.this.ctx != null && FairyRingsPlugin.this.ctx.clickComponent(comId);
		}
	};

	/** The rows the search shows, as indices into FairyRingCodes, recomputed when it changes. */
	List<Integer> shown = FairyRingDial.search("");

	final ConfigList page = new ConfigList() {

		public int size() {
			return FairyRingsPlugin.this.shown.size();
		}

		public String label(int index) {
			int i = this.code(index);
			return i < 0 ? null : FairyRingCodes.CODE[i];
		}

		public String detail(int index) {
			int i = this.code(index);
			return i < 0 ? null : FairyRingDial.destination(FairyRingCodes.CODE[i]);
		}

		public String value(int index) {
			int i = this.code(index);
			return i >= 0 && FairyRingsPlugin.this.open
				&& FairyRingCodes.CODE[i].equals(FairyRingsPlugin.this.current) ? "On the dial" : null;
		}

		public String action(int index) {
			int i = this.code(index);
			// current is null whenever the dial is closed or unreadable (update), which is
			// every case where there is nothing to turn.
			if (i < 0 || FairyRingsPlugin.this.current == null
				|| FairyRingCodes.CODE[i].equals(FairyRingsPlugin.this.current)) {
				return null;
			}
			return "Dial";
		}

		public void onAction(int index) {
			int i = this.code(index);
			if (i >= 0) {
				FairyRingsPlugin.this.dialTo(FairyRingCodes.CODE[i]);
			}
		}

		public boolean removable(int index) {
			return false;
		}

		public String emptyMessage() {
			return "No fairy ring code goes anywhere matching \"" + FairyRingsPlugin.this.query.trim() + "\".";
		}

		public String searchHint() {
			return "Search codes and places";
		}

		public String searchText() {
			return FairyRingsPlugin.this.query;
		}

		public void onSearch(String text) {
			FairyRingsPlugin.this.search(text);
		}

		public boolean searchAsYouType() {
			return true;
		}

		private int code(int index) {
			List<Integer> rows = FairyRingsPlugin.this.shown;
			return index >= 0 && index < rows.size() ? rows.get(index) : -1;
		}
	};

	@Override
	protected void startUp() {
		this.open = false;
		this.current = null;
		this.dial.reset();
		this.addPanel("Fairy rings", "list", this.page);
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				FairyRingsPlugin.this.draw(g);
			}

			public boolean movable() {
				return false;
			}
		});
	}

	@Override
	protected void shutDown() {
		this.open = false;
		this.current = null;
		this.dial.reset();
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		boolean nowOpen = this.ctx.isLoggedIn() && this.ctx.getOpenInterfaceId() == FairyRingCodes.WINDOW;
		String l1 = nowOpen ? this.ctx.getComponentText(FairyRingCodes.LETTER[0]) : null;
		String l2 = nowOpen ? this.ctx.getComponentText(FairyRingCodes.LETTER[1]) : null;
		String l3 = nowOpen ? this.ctx.getComponentText(FairyRingCodes.LETTER[2]) : null;
		if (this.update(nowOpen, l1, l2, l3)) {
			this.openPanel();
		}
	}

	/**
	 * One tick's look at the window. True when it has just opened and the page should open with
	 * it. Sends the presses for a dial that was asked for while another was still turning.
	 */
	boolean update(boolean nowOpen, String l1, String l2, String l3) {
		boolean opened = nowOpen && !this.open;
		this.open = nowOpen;
		if (!nowOpen) {
			this.current = null;
			this.dial.reset();
			return false;
		}
		this.current = FairyRingDial.code(l1, l2, l3);
		this.send(this.dial.tick(this.current));
		return opened && this.autoOpen;
	}

	/** A row's Dial: turn the dial to it, or queue it behind one still turning. */
	void dialTo(String code) {
		if (!this.open) {
			return;
		}
		this.send(this.dial.request(this.current, code));
	}

	void search(String text) {
		this.query = text == null ? "" : text;
		this.shown = FairyRingDial.search(this.query);
	}

	private void send(int[] presses) {
		if (presses == null) {
			return;
		}
		for (int com : presses) {
			if (!this.buttons.press(com)) {
				// The window went, or the button would not take: nothing after it can land.
				this.dial.reset();
				return;
			}
		}
	}

	/** The destination, centred over the lever, in the window's own yellow. */
	private void draw(OverlayGraphics g) {
		if (!this.showDestination || !this.open || this.current == null) {
			return;
		}
		int[] lever = this.ctx.getComponentBounds(FairyRingCodes.ENTER);
		if (lever == null) {
			return;
		}
		boolean somewhere = FairyRingDial.indexOf(this.current) >= 0;
		g.setFont(OverlayGraphics.fontFor(OverlayGraphics.FONT_CHOICE_BOLD));
		g.textCentred(lever[0] + lever[2] / 2, lever[1] - 8, FairyRingDial.destination(this.current),
			somewhere ? COLOUR_PLACE : COLOUR_NOWHERE);
	}
}
