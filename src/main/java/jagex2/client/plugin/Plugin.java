package jagex2.client.plugin;

import java.util.ArrayList;
import java.util.List;

/**
 * A client feature that can be turned on and off without the client knowing what it does.
 *
 * Write one by extending this, tagging it with {@link PluginDescriptor}, and adding
 * {@link Subscribe} methods for the events you care about. Draw by adding an {@link Overlay} in
 * {@link #startUp()}. Everything the client will tell you is on {@link #ctx}.
 *
 * <pre>
 * {@literal @}PluginDescriptor(name = "Coordinates", description = "Your position, on screen")
 * public final class CoordinatesPlugin extends Plugin {
 *     {@literal @}Override
 *     protected void startUp() {
 *         this.addOverlay(new Overlay() {
 *             public void render(OverlayGraphics g) {
 *                 g.text(6, 20, ctx.getWorldX() + ", " + ctx.getWorldZ(), 0xFFFF00);
 *             }
 *         });
 *     }
 * }
 * </pre>
 *
 * LIFECYCLE. startUp() runs when the player turns the plugin on (and at launch for one that was
 * already on), shutDown() when they turn it off or the client closes. Between the two, the plugin
 * is subscribed to events and its overlays are drawn; outside them it is inert and must leave
 * nothing behind. Anything a plugin starts in startUp() - a timer, a cached list - it undoes in
 * shutDown(), because the player can toggle it repeatedly in one session.
 *
 * THREADING. Every method here is called on the client thread, in the game loop. There is no
 * locking to do, and no excuse for slow work: a plugin that takes 20ms costs a frame.
 */
public abstract class Plugin {

	/** The client, as much of it as plugins may see. Set before startUp() is ever called. */
	protected PluginContext ctx;

	/** This plugin's saved settings. Fields tagged @ConfigItem are read and written through it. */
	protected PluginConfig config;

	private final List<Overlay> overlays = new ArrayList<Overlay>();

	/** A list on this plugin's config page, under its heading. */
	static final class NamedList {

		final String title;
		final ConfigList list;

		NamedList(String title, ConfigList list) {
			this.title = title;
			this.list = list;
		}
	}

	/** Lists this plugin shows on its config page, in the order they were added. */
	private final List<NamedList> configLists = new ArrayList<NamedList>();

	/**
	 * A page of this plugin's own, reached from an icon on the sidebar's rail.
	 *
	 * DIFFERENT FROM A CONFIG LIST, which is a section of the plugin's settings page and is
	 * about what the player has told it. A panel is the plugin's own readout - what it has
	 * measured, what it is watching - and gets a place in the rail of its own, the way
	 * RuneLite's XP tracker does.
	 */
	static final class Panel {

		final String title;
		final String icon;
		final ConfigList list;

		Panel(String title, String icon, ConfigList list) {
			this.title = title;
			this.icon = icon;
			this.list = list;
		}
	}

	private final List<Panel> panels = new ArrayList<Panel>();

	/** Set by the manager so a plugin cannot lie about whether it is running. */
	private boolean running;

	/** Called by the manager, never by a plugin. */
	final void attach(PluginContext ctx, PluginConfig config) {
		this.ctx = ctx;
		this.config = config;
	}

	/** Turned on. Register overlays and set up state here. */
	protected void startUp() {
	}

	/** Turned off. Undo whatever startUp() did. */
	protected void shutDown() {
	}

	/**
	 * Adds an overlay for as long as the plugin is on. Call it from startUp(); overlays added
	 * there are removed automatically on shutdown, so there is nothing to clean up.
	 */
	protected final void addOverlay(Overlay overlay) {
		if (overlay != null && !this.overlays.contains(overlay)) {
			overlay.owner = this;
			this.overlays.add(overlay);
		}
	}

	/** Removes an overlay early. Rarely needed - shutting the plugin down removes them all. */
	protected final void removeOverlay(Overlay overlay) {
		if (overlay != null) {
			this.overlays.remove(overlay);
			overlay.owner = null;
		}
	}

	/**
	 * Adds a list to this plugin's config page - the swaps it has, the items it is hiding. Call
	 * it from startUp(); lists added there go when the plugin stops, like overlays.
	 */
	protected final void addConfigList(String title, ConfigList list) {
		if (title != null && list != null) {
			this.configLists.add(new NamedList(title, list));
		}
	}

	/**
	 * Gives this plugin a page on the sidebar's rail, with an icon to reach it by.
	 *
	 * The icon is NAMED rather than supplied: a plugin picks from the set the client draws (see
	 * jagex2.client.plugin.ui.Icons) instead of shipping an image. That keeps a jar from the hub
	 * out of the business of loading and scaling pictures into the client's UI, and keeps the
	 * rail looking like one set of icons rather than a row of everybody's artwork. An unknown
	 * name falls back to a plain one rather than to nothing.
	 *
	 * Call it from startUp(); panels go when the plugin stops, like overlays and config lists.
	 *
	 * <pre>
	 * this.addPanel("Session xp", "chart", new ConfigList() {
	 *     public int size()            { return skills.size(); }
	 *     public String label(int i)   { return name(i); }
	 *     public String value(int i)   { return gained(i) + " xp"; }
	 *     public int progress(int i)   { return percentToNextLevel(i); }
	 * });
	 * </pre>
	 */
	protected final void addPanel(String title, String icon, ConfigList list) {
		if (title != null && list != null) {
			this.panels.add(new Panel(title, icon == null ? "" : icon, list));
		}
	}

	/** The rows this plugin has put on other players' right-click menus. */
	private final List<String> playerMenuOptions = new ArrayList<String>();

	/**
	 * Puts a row on every other player's right-click menu - in the world, on their name in the
	 * chatbox, and in the friends list - for as long as the plugin is on. "Lookup", for the
	 * hiscores.
	 *
	 * THE ROW DOES NOTHING IN THE CLIENT. It sends nothing to the server, walks nobody anywhere and
	 * cannot be made to: clicking it posts a {@link jagex2.client.plugin.event.PlayerMenuOptionClicked}
	 * to the plugins, and that is all. Which is why this is allowed where relabelling an existing
	 * row is not (PluginApi, level 6) - a plugin can only add a word of its own, never put its
	 * word on something the game does.
	 *
	 * Call it from startUp(); the rows go when the plugin stops, like overlays.
	 */
	protected final void addPlayerMenuOption(String option) {
		if (option != null && option.trim().length() > 0 && !this.playerMenuOptions.contains(option.trim())) {
			this.playerMenuOptions.add(option.trim());
		}
	}

	/** Takes a row off again - a setting that turns "Lookup" off without turning the plugin off. */
	protected final void removePlayerMenuOption(String option) {
		if (option != null) {
			this.playerMenuOptions.remove(option.trim());
		}
	}

	final List<String> getPlayerMenuOptions() {
		return this.playerMenuOptions;
	}

	/**
	 * Opens this plugin's first page on the sidebar, as clicking its icon on the rail does. For a
	 * page the player has just asked for by some other route - a Lookup on somebody's name.
	 *
	 * Does nothing where there is no sidebar, or while the page is not on the rail yet.
	 */
	protected final void openPanel() {
		if (this.ctx != null && this.config != null) {
			this.ctx.openPanelFor(this.config.pluginKey());
		}
	}

	/**
	 * A file of this plugin's own, read back whole, or "" when there is none.
	 *
	 * FOR WHAT A SETTING IS THE WRONG SHAPE FOR - a loot history, which is hundreds of rows that
	 * change every kill. Settings are one line each in a file every plugin shares; this is a file
	 * per name, in a folder per plugin, under the client's own folder in the player's home.
	 *
	 * The name is the plugin's choice and is made safe here - letters, digits, dot, dash and
	 * underscore - so no name can point outside the plugin's folder.
	 */
	protected final String readData(String name) {
		java.io.File file = this.dataFile(name);
		if (file == null || !file.isFile()) {
			return "";
		}
		try {
			byte[] bytes = java.nio.file.Files.readAllBytes(file.toPath());
			return new String(bytes, "UTF-8");
		} catch (Throwable error) {
			return "";
		}
	}

	/**
	 * Writes one of this plugin's files, whole. Returns false when it could not be written.
	 *
	 * WRITTEN BESIDE AND MOVED INTO PLACE, so a crash halfway through a write leaves the last good
	 * copy rather than half of a new one.
	 */
	protected final boolean writeData(String name, String text) {
		java.io.File file = this.dataFile(name);
		if (file == null) {
			return false;
		}
		try {
			java.io.File dir = file.getParentFile();
			if (!dir.isDirectory() && !dir.mkdirs()) {
				return false;
			}
			lostcity.AtomicFile.write(file, (text == null ? "" : text).getBytes("UTF-8"), false);
			return true;
		} catch (Throwable error) {
			jagex2.client.DevLog.log("PLUGIN", "could not write " + name, error);
			return false;
		}
	}

	private java.io.File dataFile(String name) {
		if (name == null || this.config == null) {
			return null;
		}
		String safe = safeName(name);
		String key = safeName(this.config.pluginKey());
		if (safe.length() == 0 || key.length() == 0) {
			return null;
		}
		return new java.io.File(new java.io.File(PluginManager.dataDirectory(), key), safe);
	}

	/** Letters, digits, dot, dash and underscore; anything else becomes an underscore. */
	static String safeName(String name) {
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < name.length() && out.length() < 64; i++) {
			char c = name.charAt(i);
			boolean ok = c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9'
				|| c == '-' || c == '_' || c == '.' && i > 0;
			out.append(ok ? c : '_');
		}
		return out.toString();
	}

	final List<Overlay> getOverlays() {
		return this.overlays;
	}

	final List<Panel> getPanels() {
		return this.panels;
	}

	final List<NamedList> getConfigLists() {
		return this.configLists;
	}

	final void clearOverlays() {
		for (int i = 0; i < this.overlays.size(); i++) {
			this.overlays.get(i).owner = null;
		}
		this.overlays.clear();
		this.configLists.clear();
		this.panels.clear();
		this.playerMenuOptions.clear();
		this.textSuffixes = null; // Item prices: the bank title goes back to its own words
		this.clearItemOverlays(); // Item identification, charges and tags
		this.clearHiddenComponents(); // Attack Styles: the combat tab's buttons come back
		this.clearComponentMoves(); // Quest list: the rows go back where the interface puts them
		this.entityHider = null; // Entity hider: everyone it hid is drawn again
		this.clearBankState(); // Bank tags: the tag tabs and the view go, and the bank is the server's again
	}

	public final boolean isRunning() {
		return this.running;
	}

	final void setRunning(boolean running) {
		this.running = running;
	}

	// ------------------------------------------------------------------ Item prices and Chat notifications (API 15)

	/** Words after a text component's own, by component id. Null until a plugin sets one. */
	private java.util.Map<Integer, String> textSuffixes;

	/**
	 * Puts words after a text component's own, every time the client draws it - RuneLite's bank
	 * value on the bank's title, "The Bank of Gielinor (1.2M)". Null or "" takes them off again.
	 *
	 * AFTER, AND ONLY AFTER. The component's own text is drawn unchanged in front, so a plugin can
	 * add a reading to a title but cannot make a button say something else. The words go when the
	 * plugin stops, like overlays.
	 */
	protected final void setTextSuffix(int comId, String suffix) {
		if (suffix == null || suffix.length() == 0) {
			if (this.textSuffixes != null) {
				this.textSuffixes.remove(comId);
			}
			return;
		}
		if (this.textSuffixes == null) {
			this.textSuffixes = new java.util.HashMap<Integer, String>();
		}
		this.textSuffixes.put(comId, suffix);
	}

	/** What this plugin has put after a component's text, or null. */
	final String getTextSuffix(int comId) {
		java.util.Map<Integer, String> suffixes = this.textSuffixes;
		return suffixes == null || suffixes.isEmpty() ? null : suffixes.get(comId);
	}

	/**
	 * The colour a chat line should be drawn in, or -1 to leave it as it is. Asked once per message
	 * as it arrives, before {@link jagex2.client.plugin.event.ChatMessage} is posted, and the answer
	 * is kept with every line the message wraps onto.
	 *
	 * The line's TEXT is recoloured, not its sender's name, and colour tags inside a game message
	 * still win over it. Arguments are as ChatMessage's: who said it ("" for a game message, with
	 * any @cr@ icon tags), the text, and the client's message type.
	 */
	protected int chatLineColour(String sender, String message, int type) {
		return -1;
	}

	// ---- Info boxes (Timers / Boss timers). The squares the manager draws as one shared row along
	// the top of the game; see InfoBox. A plugin's boxes go when it is turned off, like its overlays.

	private final List<InfoBox> infoBoxes = new ArrayList<InfoBox>();

	/** Puts a box on the info box row, after this plugin's others. Adding one twice does nothing. */
	protected final void addInfoBox(InfoBox box) {
		if (box != null && !this.infoBoxes.contains(box)) {
			this.infoBoxes.add(box);
		}
	}

	/** Takes a box off the row. */
	protected final void removeInfoBox(InfoBox box) {
		if (box != null) {
			this.infoBoxes.remove(box);
		}
	}

	/** Whether a box is on the row now. */
	protected final boolean hasInfoBox(InfoBox box) {
		return box != null && this.infoBoxes.contains(box);
	}

	final List<InfoBox> getInfoBoxes() {
		return this.infoBoxes;
	}

	final void clearInfoBoxes() {
		this.infoBoxes.clear();
	}

	// ---- Item identification, Item charges and Inventory tags (API 16): drawing on an item in an
	// inventory grid, from inside the client's own item loop. See ItemOverlay.

	private final List<ItemOverlay> itemOverlays = new ArrayList<ItemOverlay>();

	/**
	 * Adds something drawn on every item in the grids it names, for as long as the plugin is on.
	 * Call it from startUp(); it goes when the plugin stops, like an overlay.
	 */
	protected final void addItemOverlay(ItemOverlay overlay) {
		if (overlay != null && !this.itemOverlays.contains(overlay)) {
			overlay.owner = this;
			this.itemOverlays.add(overlay);
			if (this.ctx != null) {
				this.ctx.requestSidebarRedraw();
			}
		}
	}

	/** Takes one off again early. Stopping the plugin takes them all. */
	protected final void removeItemOverlay(ItemOverlay overlay) {
		if (overlay != null && this.itemOverlays.remove(overlay)) {
			overlay.owner = null;
			if (this.ctx != null) {
				this.ctx.requestSidebarRedraw();
			}
		}
	}

	final List<ItemOverlay> getItemOverlays() {
		return this.itemOverlays;
	}

	final void clearItemOverlays() {
		if (this.itemOverlays.isEmpty()) {
			return;
		}
		for (int i = 0; i < this.itemOverlays.size(); i++) {
			this.itemOverlays.get(i).owner = null;
		}
		this.itemOverlays.clear();
		// the marks are part of the cached sidebar's picture, so it is painted once more without them
		if (this.ctx != null) {
			this.ctx.requestSidebarRedraw();
		}
	}

	// ---- Attack Styles (API 16): components this plugin asks the client not to draw or offer.

	/** Sorted component ids, or null for none. */
	private int[] hiddenComponents;

	/**
	 * Components the client should neither draw nor let the player click while this plugin runs -
	 * RuneLite's Attack Styles taking a style the player never wants to train off the combat tab.
	 * Replaces whatever this plugin hid before; null or empty puts everything back.
	 *
	 * HIDING IS NOT PRESSING. A hidden button is simply not there for the mouse: no menu row, no
	 * click, nothing sent. It cannot make the server do anything it would not do anyway, and the
	 * server's own state is untouched - a style already chosen stays chosen. The components come
	 * back the moment the plugin stops.
	 */
	protected final void setHiddenComponents(int[] comIds) {
		int[] next = null;
		if (comIds != null && comIds.length > 0) {
			next = comIds.clone();
			java.util.Arrays.sort(next);
		}
		if (java.util.Arrays.equals(next, this.hiddenComponents)) {
			return;
		}
		this.hiddenComponents = next;
		if (this.ctx != null) {
			// The combat tab is on the sidebar, which the client only repaints when told.
			this.ctx.requestSidebarRedraw();
		}
	}

	/** Whether this plugin has hidden a component. */
	final boolean hidesComponent(int comId) {
		int[] hidden = this.hiddenComponents;
		return hidden != null && java.util.Arrays.binarySearch(hidden, comId) >= 0;
	}

	// ---- Quest list (API 28): components of the side panel laid out again, and a live search.

	/** What a component held before this plugin first moved it: {object, dx, dy, scroll}. */
	private java.util.Map<Integer, Object[]> moved;

	/**
	 * Draws a component of the side panel - and lets the mouse find it - dx, dy pixels from where
	 * its interface puts it, as the server's if_setposition would: Quest list closing the gaps a
	 * filter leaves. 0, 0 is where the interface put it. Only for the interface the side panel is
	 * showing; returns false for anything else, and when it was already there.
	 *
	 * MOVING IS NOT PRESSING. Nothing is sent, the server's interface is untouched, and every row
	 * still does what it did - only where it is drawn changes. A component the client reloads from
	 * the cache (it does when a tab's interface is swapped) comes back in its own place, and a
	 * plugin that wants it moved again moves it again; everything still moved goes back when the
	 * plugin stops.
	 */
	protected final boolean moveComponent(int comId, int dx, int dy) {
		return this.ctx != null && this.remember(comId) && this.ctx.moveComponent(comId, dx, dy);
	}

	/**
	 * How far a scroll layer of the side panel scrolls - the height of what is inside it - so a
	 * list with rows filtered out does not scroll on into empty space. Never less than the layer's
	 * own height. Put back when the plugin stops, like a move.
	 */
	protected final boolean setScrollHeight(int comId, int height) {
		return this.ctx != null && this.remember(comId) && this.ctx.setScrollHeight(comId, height);
	}

	/** Keeps the component's state from before this plugin touched it, once per loaded object. */
	private boolean remember(int comId) {
		Object live = PluginContext.liveComponent(comId);
		if (live == null) {
			return false; // no such component in this cache
		}
		if (this.moved == null) {
			this.moved = new java.util.HashMap<Integer, Object[]>();
		}
		Object[] was = this.moved.get(comId);
		if (was == null || was[0] != live) {
			int[] state = PluginContext.componentState(live);
			this.moved.put(comId, new Object[] { live, state[0], state[1], state[2] });
		}
		return true;
	}

	final void clearComponentMoves() {
		java.util.Map<Integer, Object[]> was = this.moved;
		this.moved = null;
		if (was == null) {
			return;
		}
		for (java.util.Map.Entry<Integer, Object[]> e : was.entrySet()) {
			Object[] v = e.getValue();
			PluginContext.restoreComponent(e.getKey(), v[0], (Integer) v[1], (Integer) v[2], (Integer) v[3]);
		}
		if (this.ctx != null) {
			this.ctx.requestSidebarRedraw();
		}
	}

	/**
	 * What the player has typed so far into the box this plugin opened with {@link #openTextInput},
	 * or null when it is not open - read every client tick, it is a search that narrows as they type.
	 */
	protected final String getOpenTextInput() {
		return this.ctx == null ? null : this.ctx.getTextInput(this);
	}

	final void clearHiddenComponents() {
		if (this.hiddenComponents != null) {
			this.hiddenComponents = null;
			if (this.ctx != null) {
				this.ctx.requestSidebarRedraw();
			}
		}
	}

	// ---- Key Remapping (API 18): a key answered as another, and the chat line's words.

	/**
	 * The key the game should see in place of this one, or {@code key} to leave it alone; 0
	 * swallows it. RuneLite's Key Remapping making W the up arrow while chat is locked.
	 *
	 * ON THE INPUT THREAD, NOT THE GAME THREAD. This is asked from AWT's key listener for every
	 * press and release, because a held key - the camera's arrows - is a table only that listener
	 * writes, and a key queued for the game loop has already lost its release. So: no events, no
	 * ctx calls that change anything, and nothing slow. {@code code} is AWT's key code (VK_W is
	 * 87 with or without shift); {@code key} is the client's own (arrows 1-4, Escape 7, F1 1008,
	 * a printable key as its character). A release must give back what its press gave, or the
	 * camera keeps turning. Never called while a plugin is off.
	 */
	protected int remapKey(int code, int key, boolean pressed) {
		return key;
	}

	/**
	 * What the chatbox's input line shows after the player's name, or null for the usual: the
	 * typed words and a "*". Asked every time the chatbox is drawn, on the game thread. What is
	 * typed is unchanged by the answer - this is only what is drawn there.
	 */
	protected String chatInputText(String typed) {
		return null;
	}

	// ---- Friend Notes (API 18): a line typed in by the player.

	/**
	 * Asks the player for a line of text in the client's own input box over the chat - the one
	 * "Enter name of friend to add to list" uses - with {@code prompt} above it and {@code value}
	 * already typed in, so an edit starts from what is there. Enter hands the line, as typed and
	 * possibly empty, to {@code done} on the game thread.
	 *
	 * THE GAME'S BOX, NOT A NEW ONE: up to 80 characters, the keys it already takes (space to 'z'),
	 * and it closes the way the game's own do. Nothing is sent to the server. If anything else
	 * takes the box first - another "Enter name", a dialogue - the question is dropped and
	 * {@code done} is never called; the same when this plugin stops.
	 */
	protected final void openTextInput(String prompt, String value, java.util.function.Consumer<String> done) {
		if (this.ctx != null) {
			this.ctx.openTextInput(this, prompt, value, done);
		}
	}

	// ---- Chat history, Chat filter, Chat colour (API 18). The filter decides whether a line shows,
	// the colour how it looks, and the history keeps what arrived - three questions, three hooks.

	/** {@link #chatPartColour} parts: a line's words, the name in front of them, a clan line's [channel]. */
	public static final int CHAT_TEXT = 0;
	public static final int CHAT_NAME = 1;
	public static final int CHAT_CHANNEL = 2;

	/**
	 * What a chat message should say in the chatbox: the message itself to leave it alone, other
	 * words to show instead (asterisks over a word), or null to keep it out of the chatbox
	 * altogether. Asked once per message as it arrives, before it is wrapped onto lines; the
	 * running plugins are asked in turn, each given what the one before it answered.
	 *
	 * ON THIS SCREEN ONLY, and only the chatbox. Nothing is sent, nobody else's screen changes, and
	 * {@link jagex2.client.plugin.event.ChatMessage} is still posted with what really arrived - a
	 * history or a notification is about the message, not about how this player chose to see it.
	 *
	 * {@code id} is the number the message is about to be given ({@code ChatMessage.id});
	 * {@code restored} is true for a line Chat history is putting back after a login, which a
	 * repeat counter should not count again.
	 */
	protected String filterChatMessage(int id, String sender, String message, int type, boolean restored) {
		return message;
	}

	/**
	 * The words over another player's head when they speak, or null to show none. Asked as their
	 * public chat arrives, beside {@link #filterChatMessage}, so a censored word is not left
	 * readable above them.
	 */
	protected String filterOverheadText(String sender, String message) {
		return message;
	}

	/**
	 * The colour one part of a chat line is drawn in - {@link #CHAT_TEXT}, {@link #CHAT_NAME} or
	 * {@link #CHAT_CHANNEL} - or -1 to leave it. Asked as the chatbox is drawn, so a setting
	 * changed takes effect on lines already there. {@code examine} is true for an object or
	 * scenery examine line, which is otherwise a game message (type 0). The first running plugin
	 * to answer wins; Chat notifications' highlight, set on a message as it arrived, wins over all.
	 */
	protected int chatPartColour(int type, boolean examine, int part, String sender) {
		return -1;
	}

	// ---- Entity hider (API 20, Markers round): players, npcs and projectiles not drawn.

	private EntityHider entityHider;

	/**
	 * Asks the client not to draw the players, npcs and projectiles this says to hide, for as long
	 * as the plugin runs; null shows everything again. See {@link EntityHider} - a hidden thing is
	 * neither drawn nor clickable, on this screen only.
	 */
	protected final void setEntityHider(EntityHider hider) {
		this.entityHider = hider;
	}

	final EntityHider getEntityHider() {
		return this.entityHider;
	}

	// ---- Screen markers (API 27): the game window's mouse, for drawing a box.

	private MouseCapture mouseCapture;

	/**
	 * Takes the game window's presses for this plugin until it is set back to null - see {@link
	 * MouseCapture}. One plugin at a time has it; the first running plugin with one set wins. Goes
	 * when the plugin stops.
	 */
	protected final void setMouseCapture(MouseCapture capture) {
		this.mouseCapture = capture;
	}

	final MouseCapture getMouseCapture() {
		return this.mouseCapture;
	}

	// ---- Bank (API 23): the bank search box shows more than the names that match.

	/**
	 * Whether the bank search should show this item although its name does not contain what was
	 * typed - the Bank plugin's {@code >1m}. {@code search} is the box's text, lower-cased;
	 * {@code total} is how many of the obj the whole bank holds, every tab and stack together, 0
	 * for a placeholder. Asked once per item while a search is up, every time the box changes or
	 * the bank arrives, on the game thread - so it should be quick, and parse {@code search} once
	 * rather than once per item. An item shows when its name matches OR any running plugin says
	 * yes; nothing a plugin answers can hide one. A view of what the client already has: nothing is
	 * sent.
	 */
	protected boolean matchesBankSearch(String search, int objId, long total) {
		return false;
	}

	// ---- Bank tags (API 24): tabs down the bank's left side, and a view of the bank grid.

	/** {@link #bankSearchMatch}'s answers: show the item, hide it, or leave it to the name. */
	public static final int SEARCH_HIDE = 0;
	public static final int SEARCH_SHOW = 1;
	public static final int SEARCH_UNDECIDED = -1;

	private BankTagTab bankTagButton;
	private List<BankTagTab> bankTagTabs;
	private int bankTagScroll;
	private BankView bankView;

	/**
	 * Puts buttons down the left side of the Old School bank, in the margin beside the items: a
	 * {@code button} on top (RuneLite's "new tag tab", null for none), then {@code tabs} in order,
	 * {@code scroll} of them scrolled off the top, with arrows when there are more than fit. The client
	 * draws them in the bank's own tab sprites, in fixed and resizable mode alike, and says what the
	 * player does to them with {@link jagex2.client.plugin.event.BankTagEvent}. Null tabs takes them
	 * all away; so does stopping the plugin. Only while the bank is open and its switch is on.
	 *
	 * Replaces whatever this plugin set before. Cheap to call every tick: the client compares.
	 */
	protected final void setBankTagTabs(BankTagTab button, List<BankTagTab> tabs, int scroll) {
		List<BankTagTab> next = tabs == null ? null : java.util.Collections.unmodifiableList(new ArrayList<BankTagTab>(tabs));
		this.bankTagButton = tabs == null ? null : button;
		this.bankTagTabs = next;
		this.bankTagScroll = Math.max(0, scroll);
	}

	final BankTagTab getBankTagButton() {
		return this.bankTagButton;
	}

	final List<BankTagTab> getBankTagTabs() {
		return this.bankTagTabs;
	}

	final int getBankTagScroll() {
		return this.bankTagScroll;
	}

	final void setBankTagScrollFromClient(int scroll) {
		this.bankTagScroll = Math.max(0, scroll);
	}

	/**
	 * Shows the bank grid as {@code view} - one tag's items, or a layout of them - instead of the tab
	 * the server sent, until it is set to null, the client closes it (a real tab clicked, the search
	 * opened: a {@link jagex2.client.plugin.event.BankTagEvent#VIEW_CLOSED} says so) or the plugin
	 * stops. See {@link BankView}: a view moves nothing and sends nothing, and every cell still
	 * withdraws its own real slot.
	 */
	protected final void setBankView(BankView view) {
		if (view == this.bankView) {
			return;
		}
		this.bankView = view;
		if (this.ctx != null) {
			this.ctx.bankViewChanged();
		}
	}

	final BankView getBankView() {
		return this.bankView;
	}

	/** The client took the view away (VIEW_CLOSED); the plugin is told after. */
	final void dropBankView() {
		this.bankView = null;
	}

	final boolean hasBankState() {
		return this.bankView != null || this.bankTagTabs != null;
	}

	final void clearBankState() {
		boolean had = this.bankView != null;
		this.bankView = null;
		this.bankTagButton = null;
		this.bankTagTabs = null;
		if (had && this.ctx != null) {
			this.ctx.bankViewChanged();
		}
	}

	/**
	 * Asked for every item in the bank while the player searches it: {@link #SEARCH_SHOW} to show the
	 * item whatever its name, {@link #SEARCH_HIDE} to hide it whatever its name, or
	 * {@link #SEARCH_UNDECIDED} - the default - to leave it to the name. {@code search} is what was
	 * typed, lower-cased. RuneLite's "bankSearchFilter": Bank tags answers "tag:food" for every item.
	 * The first running plugin that decides wins. On the game thread, once per occupied slot per
	 * keystroke, so it does as little as it can.
	 */
	protected int bankSearchMatch(int objId, String search) {
		return SEARCH_UNDECIDED;
	}

	final int askBankSearchMatch(int objId, String search) {
		return this.bankSearchMatch(objId, search);
	}

	// ---- Batch A (API 25): Chat timestamps, Report button, Friend list.

	/**
	 * What to write in front of a chat message that arrived at {@code millis}
	 * (System.currentTimeMillis()), or null for nothing - RuneLite's Chat Timestamps, "[12:34]".
	 * Asked as the chatbox is drawn, and as a message is wrapped so its lines leave room for it; the
	 * first running plugin to answer wins. The client draws it before the first line of the message,
	 * in front of the name, and moves every line of the message right by its width. When the answer
	 * for a given time changes - the format, the plugin turned off - the client wraps every message
	 * again, so keep it a pure function of the time and the settings.
	 *
	 * ON THIS SCREEN ONLY, and never part of the message: nothing is sent, ChatMessage and Chat
	 * history see the words as they arrived. No colour tags - they are drawn as letters.
	 */
	protected String chatTimestamp(long millis) {
		return null;
	}

	/** The colour {@link #chatTimestamp} is drawn in, or -1 for the colour of the line it is on. */
	protected int chatTimestampColour() {
		return -1;
	}

	/**
	 * The words on the Report button under the chatbox, or null to leave "Report abuse" - RuneLite's
	 * Report Button, which puts a clock or a session timer there. Asked every frame, so keep it
	 * cheap; the client redraws the button only when the words change. The button still does what it
	 * did: it opens the report screen. Colour tags are taken out.
	 */
	protected String reportButtonText() {
		return null;
	}

	/** Words in place of a text component's own, by component id. Null until a plugin sets one. */
	private java.util.Map<Integer, String> componentTexts;

	/**
	 * Draws a TEXT LABEL with other words - RuneLite's Friend List putting "Friends - W1 (12/200)" on
	 * the friends list's title. Null or "" puts the label's own words back; the words go when the
	 * plugin stops, like overlays.
	 *
	 * NEVER A BUTTON. {@link #setTextSuffix} exists so a plugin can add a reading to a title but
	 * cannot make a button say something else, and that still holds: the client applies this only to
	 * a component that cannot be clicked (no button type), so a plugin can retitle a heading and
	 * nothing a player presses. A suffix set by any plugin still goes after these words.
	 */
	protected final void setComponentText(int comId, String text) {
		if (text == null || text.length() == 0) {
			if (this.componentTexts != null) {
				this.componentTexts.remove(comId);
			}
			return;
		}
		if (this.componentTexts == null) {
			this.componentTexts = new java.util.HashMap<Integer, String>();
		}
		this.componentTexts.put(comId, text);
	}

	/** What this plugin draws in place of a label's words, or null. */
	final String getComponentText(int comId) {
		java.util.Map<Integer, String> texts = this.componentTexts;
		return texts == null || texts.isEmpty() ? null : texts.get(comId);
	}

	final void clearComponentTexts() {
		this.componentTexts = null;
	}

	final String askChatTimestamp(long millis) {
		return this.chatTimestamp(millis);
	}

	final int askChatTimestampColour() {
		return this.chatTimestampColour();
	}

	final String askReportButtonText() {
		return this.reportButtonText();
	}

	// ---- Virtual levels (API 26): the skills tab's numbers.

	/** {@link #skillTabValue}: a skill's level as the tab shows it - op 2, "stat_base_level". */
	public static final int SKILL_TAB_LEVEL = 0;
	/** {@link #skillTabValue}: the level a skill tops out at, the 99 in its "below 99" test. */
	public static final int SKILL_TAB_MAX_LEVEL = 1;
	/** {@link #skillTabValue}: the total level - op 9. {@code skill} is -1. */
	public static final int SKILL_TAB_TOTAL = 2;

	/**
	 * A number the skills tab is about to show, and what to show instead - RuneLite's
	 * "skillTabBaseLevel", "skillTabMaxLevel" and "skillTabTotalLevel" script callbacks. Return
	 * {@code value} to leave it alone, which is the default.
	 *
	 * ONLY THE SKILLS TAB. The client asks while it runs the scripts of the interface the server put
	 * on tab 1, and nowhere else: a quest journal, a level-up box or a skill guide reading a base level
	 * still reads the real one, so nothing a player is gated by can disagree with the server. The
	 * level asked about decides the "Next level at" line too, which the client works out past 99 by
	 * the same formula as the table below it. Running plugins are asked in turn, each given the last
	 * one's answer. On the game thread, while the tab is drawn; a number and nothing else.
	 */
	protected int skillTabValue(int what, int skill, int value) {
		return value;
	}

	final int askSkillTabValue(int what, int skill, int value) {
		return this.skillTabValue(what, skill, value);
	}
}
