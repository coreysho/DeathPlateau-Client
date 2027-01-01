package jagex2.client.plugin;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

import jagex2.client.Client;
import jagex2.client.DevLog;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;
import jagex2.client.plugin.event.KeyPressed;
import jagex2.client.plugin.event.LootReceived;
import jagex2.client.plugin.event.MenuBuilt;
import jagex2.client.plugin.event.MenuOptionClicked;
import jagex2.client.plugin.event.PlayerMenuOptionClicked;
import jagex2.client.plugin.event.SettingsMenuOpening;
import jagex2.client.plugin.event.StatChanged;
import jagex2.graphics.PixFont;

/**
 * Finds plugins, turns them on and off, and is the only thing Client.java talks to.
 *
 * WHY THIS EXISTS. Every QoL feature in this client so far lives in Client.java, switched on by a
 * line in QolSettings - which that class says plainly is not a plugin API. This is the other half:
 * a feature can now live in its own class, or its own jar, added without touching the client. The
 * shape is RuneLite's, deliberately, so that what a plugin author knows there carries over here -
 * a Plugin with startUp/shutDown, @Subscribe handlers, overlays, @ConfigItem settings.
 *
 * WHERE PLUGINS COME FROM. Jars in the "plugins" folder of the client's cache directory. Each is
 * loaded in its own class loader whose parent is the client's, so a plugin sees the client's
 * classes and the client never sees a plugin's. A jar may name its plugins in a "Plugin-Class"
 * manifest attribute; failing that, every class in it is checked.
 *
 * A NEW PLUGIN STARTS OFF. Dropping a jar in a folder is not consent to run its code on every
 * launch: the panel lists what was found, the player ticks what they want, and that choice is
 * remembered. A plugin has the client's own permissions once it runs - it is ordinary Java in the
 * client's process, with no sandbox - so this is the one place a deliberate act is worth asking
 * for. Only run plugins you trust, from somewhere you trust.
 *
 * THE CLIENT MUST SURVIVE ANY PLUGIN. Discovery, construction, lifecycle calls, event dispatch and
 * rendering all run inside a catch of Throwable. A plugin that throws repeatedly is turned off and
 * said so in the log; it never takes the game with it.
 */
public final class PluginManager {

	/**
	 * Plugins compiled into the client, which were QoL features in Client.java before they were
	 * plugins. They load with no jar and no folder, and honour enabledByDefault, because they are
	 * code the player already has and already trusted by running the client.
	 *
	 * Named rather than scanned: a classpath scan would be slower, would need a library, and
	 * would turn "is this class a plugin" into something a stray class could answer by accident.
	 */
	private static final String[] BUILT_IN = {
		"jagex2.client.plugin.builtin.AntiDragPlugin",
		"jagex2.client.plugin.builtin.XpDropsPlugin",
		"jagex2.client.plugin.builtin.MenuSwapperPlugin",
		"jagex2.client.plugin.builtin.GroundItemsPlugin",
		"jagex2.client.plugin.builtin.BoostsPlugin",
		"jagex2.client.plugin.builtin.SkillsPlugin",
		"jagex2.client.plugin.builtin.IdleNotifierPlugin",
		"jagex2.client.plugin.builtin.MouseHighlightPlugin",
		"jagex2.client.plugin.builtin.TileIndicatorsPlugin",
		"jagex2.client.plugin.builtin.NpcIndicatorsPlugin",
		"jagex2.client.plugin.builtin.AgilityPlugin",
		"jagex2.client.plugin.builtin.LootTrackerPlugin",
		"jagex2.client.plugin.builtin.FarmPatchesPlugin",
		"jagex2.client.plugin.builtin.SlayerPlugin",
		"jagex2.client.plugin.builtin.CluePlugin",
		"jagex2.client.plugin.builtin.QuestHelperPlugin",
		"jagex2.client.plugin.builtin.CannonPlugin",
		"jagex2.client.plugin.builtin.HiscorePlugin",
		// XP tracker round.
		"jagex2.client.plugin.builtin.XpTrackerPlugin",
		// Pest Control and Fairy rings
		"jagex2.client.plugin.builtin.PestControlPlugin",
		"jagex2.client.plugin.builtin.FairyRingsPlugin",
		"jagex2.client.plugin.builtin.ItemPricesPlugin",
		"jagex2.client.plugin.builtin.ChatNotificationsPlugin",
		"jagex2.client.plugin.builtin.TimersPlugin",
		"jagex2.client.plugin.builtin.BossTimersPlugin",
		"jagex2.client.plugin.builtin.ScreenshotPlugin",
		"jagex2.client.plugin.builtin.ChatCommandsPlugin",
		// RuneLite's skilling session plugins, each its own row so they switch on separately.
		"jagex2.client.plugin.builtin.WoodcuttingPlugin",
		"jagex2.client.plugin.builtin.FishingPlugin",
		"jagex2.client.plugin.builtin.MiningPlugin",
		"jagex2.client.plugin.builtin.CookingPlugin",
		// Item identification, Item charges and Inventory tags round.
		"jagex2.client.plugin.builtin.ItemIdentificationPlugin",
		"jagex2.client.plugin.builtin.ItemChargesPlugin",
		"jagex2.client.plugin.builtin.InventoryTagsPlugin",
		// Combat round: RuneLite's Attack Styles and Ammo.
		"jagex2.client.plugin.builtin.AttackStylesPlugin",
		"jagex2.client.plugin.builtin.AmmoPlugin",
		// Arena round: RuneLite's Fight Cave waves, Castle Wars and the Duel Arena.
		"jagex2.client.plugin.builtin.FightCavePlugin",
		"jagex2.client.plugin.builtin.CastleWarsPlugin",
		"jagex2.client.plugin.builtin.DuelArenaPlugin",
		// Runecraft round: RuneLite's Runecraft and Blast Furnace.
		"jagex2.client.plugin.builtin.RunecraftPlugin",
		"jagex2.client.plugin.builtin.BlastFurnacePlugin",
		// Hunter round: RuneLite's Hunter, Implings and Pyramid Plunder.
		"jagex2.client.plugin.builtin.HunterPlugin",
		"jagex2.client.plugin.builtin.ImplingsPlugin",
		"jagex2.client.plugin.builtin.PyramidPlunderPlugin",
		// Kingdom round: RuneLite's Kingdom of Miscellania, and the Warriors' Guild token timer.
		"jagex2.client.plugin.builtin.KingdomPlugin",
		"jagex2.client.plugin.builtin.WarriorsGuildPlugin",
		// Keys round: RuneLite's Key Remapping and Combat Level.
		"jagex2.client.plugin.builtin.KeyRemappingPlugin",
		"jagex2.client.plugin.builtin.CombatLevelPlugin",
		// Notes round: RuneLite's Friend Notes and Notes.
		"jagex2.client.plugin.builtin.FriendNotesPlugin",
		"jagex2.client.plugin.builtin.NotesPlugin",
		// Chat round: RuneLite's Chat History, Chat Filter and Chat Color.
		"jagex2.client.plugin.builtin.ChatHistoryPlugin",
		"jagex2.client.plugin.builtin.ChatFilterPlugin",
		"jagex2.client.plugin.builtin.ChatColorPlugin",
		// Animation round: RuneLite's Animation Smoothing.
		"jagex2.client.plugin.builtin.AnimationSmoothingPlugin",
		// Item stats round: RuneLite's Item Stats.
		"jagex2.client.plugin.builtin.ItemStatsPlugin",
		// In src/gpu/java with LWJGL (DeathPlateau-Bugs#131). Loaded by name like the rest, so a build
		// without it - every test runner that compiles src/main/java alone - just has no GPU row.
		"jagex2.client.plugin.builtin.GpuPlugin",
		// HD lighting on the GPU plugin's pipeline (DeathPlateau-Bugs#146), in src/gpu/java beside it.
		"jagex2.client.plugin.builtin.HdPlugin",
		// Markers round: RuneLite's Ground Markers, Object Markers, Player Indicators and Entity Hider.
		"jagex2.client.plugin.builtin.GroundMarkersPlugin",
		"jagex2.client.plugin.builtin.ObjectMarkersPlugin",
		"jagex2.client.plugin.builtin.PlayerIndicatorsPlugin",
		"jagex2.client.plugin.builtin.EntityHiderPlugin",
		// Areas round: RuneLite's Barrows (which took over the Barrows doors row and its key), God
		// Wars, Random Events and Player-owned house.
		"jagex2.client.plugin.builtin.BarrowsPlugin",
		"jagex2.client.plugin.builtin.GodWarsPlugin",
		"jagex2.client.plugin.builtin.RandomEventsPlugin",
		"jagex2.client.plugin.builtin.PohPlugin",
		// Map round: RuneLite's World Map layers.
		"jagex2.client.plugin.builtin.WorldMapPlugin",
		// Orbs round: RuneLite's Regeneration Meter, drawn on the client's status orbs.
		"jagex2.client.plugin.builtin.RegenMeterPlugin",
		// Status bars round: RuneLite's Status Bars.
		"jagex2.client.plugin.builtin.StatusBarsPlugin",
		// Opponent round: RuneLite's Opponent Information.
		"jagex2.client.plugin.builtin.OpponentInfoPlugin",
		// Bank round: RuneLite's Bank - value search, left-click guards and the search shortcut.
		"jagex2.client.plugin.builtin.BankPlugin",
		// Bank round: RuneLite's Bank Tags, with its tag tabs and layouts.
		"jagex2.client.plugin.builtin.BankTagsPlugin",
		// Batch A: RuneLite's Chat Timestamps, Report Button, Friend List, Examine and Logout Timer.
		"jagex2.client.plugin.builtin.ChatTimestampsPlugin",
		"jagex2.client.plugin.builtin.ReportButtonPlugin",
		"jagex2.client.plugin.builtin.FriendListPlugin",
		"jagex2.client.plugin.builtin.ExaminePlugin",
		"jagex2.client.plugin.builtin.LogoutTimerPlugin",
		// Batch B: RuneLite's Virtual Levels, XP Globes, Prayer, Rune Pouch and Inventory Viewer.
		"jagex2.client.plugin.builtin.VirtualLevelsPlugin",
		"jagex2.client.plugin.builtin.XpGlobesPlugin",
		"jagex2.client.plugin.builtin.PrayerPlugin",
		"jagex2.client.plugin.builtin.RunePouchPlugin",
		"jagex2.client.plugin.builtin.InventoryViewerPlugin",
		// Batch C round: RuneLite's Inventory Grid, Interact Highlight, Metronome and Screen Markers.
		"jagex2.client.plugin.builtin.InventoryGridPlugin",
		"jagex2.client.plugin.builtin.InteractHighlightPlugin",
		"jagex2.client.plugin.builtin.MetronomePlugin",
		"jagex2.client.plugin.builtin.ScreenMarkersPlugin",
		// Batch D round: RuneLite's NPC Aggression Timer, Special Attack Counter, Smelting and Quest List.
		"jagex2.client.plugin.builtin.NpcAggroAreaPlugin",
		"jagex2.client.plugin.builtin.SpecialCounterPlugin",
		"jagex2.client.plugin.builtin.SmeltingPlugin",
		"jagex2.client.plugin.builtin.QuestListPlugin",
		// Minigame round: RuneLite's Mage Training Arena, on this game's own arena.
		"jagex2.client.plugin.builtin.MageTrainingArenaPlugin",
		// Skill calculator round: RuneLite's Skill Calculator, on the content's own actions.
		"jagex2.client.plugin.builtin.SkillCalculatorPlugin",
		// Shooting Stars: the content's star feed (varp 3000) on the info box row, the map and a page.
		"jagex2.client.plugin.builtin.ShootingStarsPlugin",
		// Discord: RuneLite's Discord plugin - what you are doing, on your Discord profile.
		"jagex2.client.plugin.builtin.DiscordPlugin",
		// Fossil Island round: RuneLite's Herbiboar and Drift Net, and four of the Plugin Hub's.
		"jagex2.client.plugin.builtin.HerbiboarPlugin",
		"jagex2.client.plugin.builtin.DriftNetPlugin",
		"jagex2.client.plugin.builtin.SulliuscepPlugin",
		"jagex2.client.plugin.builtin.VolcanicMinePlugin",
		"jagex2.client.plugin.builtin.SeaweedSporePlugin",
		"jagex2.client.plugin.builtin.UnderwaterAgilityPlugin"
	};

	/** The panel's action rows, matched by label when one is clicked. */
	public static final String ACTION_RELOAD = "Reload plugins";
	public static final String ACTION_RESET_OVERLAYS = "Reset overlay positions";

	/** What the panel shows as the source of a plugin that came with the client. */
	public static final String BUILT_IN_SOURCE = "built in";

	/** Folder under the cache directory that jars are read from. */
	public static final String PLUGIN_FOLDER = "plugins";

	private static final String STORE_FILE = "plugins.dat";

	/**
	 * What replaced a retired hub plugin, by the plugin's key, or null for a plugin nothing has
	 * replaced. The hub's "XP tracker" (key xptracker) did what the built-in "XP Tracker" now does
	 * and more, and players who had both saw two trackers (DeathPlateau-Bugs#127).
	 */
	public static String replacedByBuiltIn(String key) {
		if ("xptracker".equals(key)) {
			return "the built-in XP Tracker";
		}
		return null;
	}

	/** Renders a plugin gets before it is turned off for throwing. */
	private static final int MAX_RENDER_ERRORS = 5;

	/** A plugin the client knows about, running or not. */
	/**
	 * A plugin that was found but not loaded, and the one sentence saying why.
	 *
	 * Kept so the plugin panel can show a dim row instead of the plugin simply not being there.
	 * A jar that vanishes without a word is the thing this whole mechanism exists to stop: the
	 * player installed something, and "it is not in the list" is not an answer.
	 */
	public static final class Refused {

		public final String name;
		public final String source;
		public final String reason;

		Refused(String name, String source, String reason) {
			this.name = name;
			this.source = source;
			this.reason = reason;
		}
	}

	public static final class Entry {

		public final String key;
		public final String name;
		public final String description;
		public final String source;

		final Plugin plugin;
		final PluginConfig config;

		boolean enabled;
		int renderErrors;

		/** What this plugin is when nothing has been saved about it yet. */
		boolean defaultEnabled;

		/** The jar this came out of, kept so its file can be released when the plugin is dropped. */
		final PluginLoader.Found found;

		/** Kept so a settings profile switch can work out this plugin's default again. */
		PluginDescriptor descriptor;

		Entry(String key, String name, String description, String source, Plugin plugin, PluginConfig config,
			PluginLoader.Found found) {
			this.found = found;
			this.key = key;
			this.name = name;
			this.description = description;
			this.source = source;
			this.plugin = plugin;
			this.config = config;
		}

		public boolean isEnabled() {
			return this.enabled;
		}

		public PluginConfig getConfig() {
			return this.config;
		}

		/**
		 * Whether this plugin has a config page worth opening: settings, a list, or both.
		 *
		 * Both halves matter. A plugin can have settings and no list (XP drops), a list and no
		 * settings (Left-click swaps), or both - and the second of those is the one that was
		 * missed: the cog tested for settings alone, so the swaps page could not be reached at
		 * all. Lists are registered in startUp(), so a stopped list-only plugin has nothing to
		 * show, which is true rather than awkward: its list is empty until it runs.
		 */
		public boolean hasSettings() {
			return !this.config.getItems().isEmpty() || !this.plugin.getConfigLists().isEmpty();
		}
	}

	/** One line of the plugin panel. The panel draws these; it knows nothing about plugins. */
	public static final class PanelRow {

		public static final int KIND_PLUGIN = 0;
		public static final int KIND_CONFIG = 1;
		public static final int KIND_ACTION = 2;
		public static final int KIND_TEXT = 3;

		public final int kind;
		public final String label;
		public final String hint;
		public final boolean checked;
		public final boolean showCheckbox;

		final Entry entry;
		final PluginConfig.Item item;

		PanelRow(int kind, String label, String hint, boolean checked, boolean showCheckbox, Entry entry, PluginConfig.Item item) {
			this.kind = kind;
			this.label = label;
			this.hint = hint;
			this.checked = checked;
			this.showCheckbox = showCheckbox;
			this.entry = entry;
			this.item = item;
		}

		public boolean isClickable() {
			return this.kind != KIND_TEXT;
		}
	}

	private final Client client;
	private final PluginContext ctx;
	private final EventBus bus;
	private final PluginStore store;
	private final OverlayGraphics graphics;
	private final File pluginDirectory;

	private final List<Entry> entries = new ArrayList<Entry>();

	/** Plugins found and turned away, for the panel to show. Rebuilt by every {@link #reload()}. */
	private final List<Refused> refused = new ArrayList<Refused>();

	/** Where the player has dragged each overlay to. */
	private OverlayPositions positions;

	/** The overlay being dragged right now, or null. */
	private Overlay dragging;

	/** Cursor position within the dragged overlay's offset, so it does not jump to the cursor. */
	private int dragGrabX;
	private int dragGrabY;

	/** What Alt is hovering over, outlined so the player can see what they are about to grab. */
	private Overlay hovered;

	/** Whether Alt was down last frame, which is what turns dragging on at all. */
	private boolean dragMode;

	/**
	 * The frame a plugin last asked what tile the cursor is over, or -1 for never.
	 *
	 * A LAZY SUBSCRIPTION, and the reason there is no subscribe() to call. Answering "what is
	 * under the cursor" costs the renderer a hit test per tile, which the client was only ever
	 * paying on a click. Asking every frame on the off chance a plugin cares would make every
	 * player pay for a feature almost none of them are running.
	 *
	 * So reading the answer is what asks for the next one. A plugin that reads it each frame
	 * keeps it coming; one that stops reading stops the cost within {@link #HOVER_KEEPALIVE}
	 * frames. Nothing to turn on, nothing to leak.
	 */
	private int hoverWantedAt = -1;

	/** How many frames a read keeps the hover pick alive for. About a fifth of a second. */
	private static final int HOVER_KEEPALIVE = 10;

	/** The frame counter the keepalive is measured against. */
	private int frame;

	/** Overlays of every running plugin, in render order. Rebuilt whenever one is toggled. */
	private final List<Overlay> overlays = new ArrayList<Overlay>();

	/** What the overlays claimed as clickable this frame. Cleared at the start of every one. */
	private final InteractiveRegions regions = new InteractiveRegions();

	/** How many plugins are running, so a client with none pays nothing for having the system. */
	private int running;

	private int gameTicks;

	/** Last state posted, so GameStateChanged fires on the change rather than every frame. */
	private boolean wasLoggedIn;

	/** Guards against a plugin's reply to a chat message posting another chat message, forever. */
	private boolean postingChat;

	// WHY THERE IS A QUEUE HERE. The sidebar is Swing and runs on the event dispatch thread; the
	// plugins, the event bus and the overlay list belong to the game thread. A click on a toggle
	// that called startUp() directly would be constructing overlays on one thread while the game
	// loop walked the overlay list on another. Everything the UI wants done is queued instead and
	// run at the top of the next frame, which is the same bargain RuneLite's clientThread makes.
	private final ConcurrentLinkedQueue<Runnable> clientThreadTasks = new ConcurrentLinkedQueue<Runnable>();

	/** Told after anything changes, so the sidebar can redraw itself. Set by the UI, may be null. */
	private volatile Runnable changeListener;

	public PluginManager(Client client, PixFont small, PixFont normal, PixFont bold) {
		this.client = client;
		this.ctx = new PluginContext(client);
		this.ctx.attachManager(this);
		this.graphics = new OverlayGraphics(small, normal, bold);
		this.pluginDirectory = findPluginDirectory();
		this.store = new PluginStore(jagex2.client.SettingsProfiles.file(STORE_FILE));
		this.positions = new OverlayPositions(this.store);
		this.bus = new EventBus(new EventBus.ErrorListener() {

			public void onSubscriberFailed(Object subscriber, Throwable error) {
				PluginManager.this.disableFaulty(subscriber, "its event handler kept throwing");
			}
		});
	}

	/**
	 * Where jars are read from: ~/.deathplateau/plugins, beside the client.jar the launcher keeps
	 * there.
	 *
	 * NOT the client's cache directory, which is where every other preference lives. A player has
	 * to put plugin jars in this folder by hand, so it has to be somewhere they can find: the
	 * cache directory is signlink.findcachedir(), which is a 2004 search through c:/windows,
	 * c:/winnt, d:/windows and eventually /tmp for a folder called .file_store_32. Settings stay
	 * there with the rest; jars go where the player already keeps the client.
	 *
	 * Falls back to the cache directory if there is no usable home directory, which is better
	 * than no plugins at all. Either way the panel shows the path it settled on.
	 */
	private static File findPluginDirectory() {
		try {
			String home = System.getProperty("user.home");
			if (home != null && home.length() > 0) {
				File dir = new File(home, ".deathplateau");
				if (dir.isDirectory() || dir.mkdirs()) {
					return new File(dir, PLUGIN_FOLDER);
				}
			}
		} catch (Throwable ignored) {
			// A security manager, a read-only home. The fallback below still gives us somewhere.
		}
		return new File(sign.signlink.findcachedir() + PLUGIN_FOLDER);
	}

	/** Where jars are read from. Shown in the panel so a player can find the folder. */
	public File getPluginDirectory() {
		return this.pluginDirectory;
	}

	/** The folder a manager would read jars from, for code with no manager to ask (settings sync). */
	public static File pluginFolder() {
		return findPluginDirectory();
	}

	private jagex2.client.plugin.hub.Hub hub;

	/**
	 * The one hub for this client. ONE, because the hub keeps its record of what it installed in
	 * memory: the sidebar's page and settings sync each holding their own would each believe only
	 * their own installs.
	 */
	public synchronized jagex2.client.plugin.hub.Hub hub() {
		if (this.hub == null) {
			this.hub = new jagex2.client.plugin.hub.Hub(this);
		}
		return this.hub;
	}

	/**
	 * The plugins, running or not. Read from the game thread, or from the UI thread for display
	 * only - anything that CHANGES one goes through {@link #invokeOnClientThread(Runnable)}.
	 */
	public List<Entry> getPlugins() {
		return this.entries;
	}

	/**
	 * The plugins that were found but refused, with a reason each. Display only, same threading
	 * rules as {@link #getPlugins()}.
	 */
	public List<Refused> getRefused() {
		return this.refused;
	}

	/** Runs the task at the top of the next frame. Safe to call from any thread. */
	/** The account logged in now, or null on the login screen. For the settings profiles page. */
	public String loggedInAccount() {
		if (this.client == null || !this.client.ingame || this.client.username == null
			|| this.client.username.trim().length() == 0) {
			return null;
		}
		return this.client.username;
	}

	public void invokeOnClientThread(Runnable task) {
		if (task != null) {
			this.clientThreadTasks.add(task);
		}
	}

	/** Set by the sidebar so it can refresh when a plugin starts, stops, or is reloaded. */
	public void setChangeListener(Runnable listener) {
		this.changeListener = listener;
	}

	/** Opens a plugin's page on the sidebar. Set by the sidebar; there is none in some builds. */
	public interface PanelOpener {

		void open(String pluginKey);
	}

	private volatile PanelOpener panelOpener;

	/** Set by the sidebar, which is the only thing that knows how to show a page. */
	public void setPanelOpener(PanelOpener opener) {
		this.panelOpener = opener;
	}

	/** A plugin asked for its own page to be shown. Quietly nothing without a sidebar. */
	void openPanel(String pluginKey) {
		PanelOpener opener = this.panelOpener;
		if (opener == null || pluginKey == null) {
			return;
		}
		try {
			opener.open(pluginKey);
		} catch (Throwable error) {
			DevLog.log("PLUGIN", "the sidebar threw opening " + pluginKey + "'s page", error);
		}
	}

	/**
	 * Where plugins keep files of their own (Plugin.readData): a folder beside the plugins folder,
	 * one folder in it per plugin.
	 */
	public static File dataDirectory() {
		File plugins = findPluginDirectory();
		File parent = plugins.getAbsoluteFile().getParentFile();
		return new File(parent == null ? plugins : parent, "plugin-data");
	}

	// ------------------------------------------------------------------ rows on players' menus

	/**
	 * Every word the running plugins have asked to put on other players' menus, in the order the
	 * plugins are listed, each once. Asked by the client while it builds a menu, on the game thread.
	 */
	public List<String> playerMenuOptions() {
		List<String> out = null;
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			List<String> options = entry.plugin.getPlayerMenuOptions();
			for (int j = 0; j < options.size(); j++) {
				if (out == null) {
					out = new ArrayList<String>(2);
				}
				if (!out.contains(options.get(j))) {
					out.add(options.get(j));
				}
			}
		}
		return out == null ? Collections.<String>emptyList() : out;
	}

	/** One of those rows was clicked, on this player. */
	public void onPlayerMenuOption(String option, String playerName) {
		if (this.idle()) {
			return;
		}
		this.bus.post(new PlayerMenuOptionClicked(option, playerName));
	}

	// ------------------------------------------------------------------ loot the server reports

	private final LootMessage loot = new LootMessage();

	/**
	 * A game message, before it reaches the chatbox. True when it was one of the server's hidden
	 * loot lines - see {@link LootMessage} - and must not be shown.
	 *
	 * SWALLOWED WHETHER OR NOT ANY PLUGIN IS ON. The line is not words for a person; with the loot
	 * tracker switched off it is still not something to print in somebody's chat.
	 */
	public boolean onGameMessage(String text) {
		if (!LootMessage.isLoot(text)) {
			return false;
		}
		LootReceived event;
		try {
			event = this.loot.read(text);
		} catch (Throwable error) {
			DevLog.log("PLUGIN", "a loot line could not be read: " + text, error);
			return true;
		}
		if (event != null && !this.idle()) {
			this.bus.post(event);
		}
		return true;
	}

	/** Called after anything the UI shows has changed. Never throws into the game loop. */
	void fireChanged() {
		Runnable listener = this.changeListener;
		if (listener == null) {
			return;
		}
		try {
			listener.run();
		} catch (Throwable error) {
			DevLog.log("PLUGIN", "the plugin sidebar threw while refreshing", error);
		}
	}

	// ------------------------------------------------------------------ discovery and lifecycle

	/**
	 * Scans the plugin folder and starts whatever the player had on. Safe to call again: everything
	 * running is shut down first, so this doubles as the panel's Reload - a plugin author can
	 * rebuild a jar and pick it up without restarting the client.
	 */
	public void reload() {
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (entry.enabled) {
				this.stop(entry);
			}
		}
		// Closed before the list is dropped: a jar stays open as long as its loader lives, and on
		// Windows an open jar cannot be replaced or deleted - which is how a hub install over a
		// running plugin, or a plain Reload after rebuilding one, fails without saying anything.
		for (int i = 0; i < this.entries.size(); i++) {
			PluginLoader.close(this.entries.get(i).found);
		}
		this.entries.clear();
		this.refused.clear();
		this.overlays.clear();
		this.running = 0;

		// Created if it is not there, so a player told "put jars in the plugins folder" finds a
		// folder waiting rather than having to guess where to make one. Failure is ignored: a
		// read-only cache directory means no plugins, not a broken client.
		try {
			if (!this.pluginDirectory.exists()) {
				this.pluginDirectory.mkdirs();
			}
		} catch (Throwable ignored) {
		}

		this.discover();
		Collections.sort(this.entries, new Comparator<Entry>() {

			public int compare(Entry a, Entry b) {
				return a.name.compareToIgnoreCase(b.name);
			}
		});

		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (this.store.getBoolean(entry.key + ".enabled", entry.defaultEnabled)) {
				this.start(entry);
			}
		}
		DevLog.log("PLUGIN", this.entries.size() + " found, " + this.running + " running"
			+ (this.refused.isEmpty() ? "" : ", " + this.refused.size() + " refused"));
		this.fireChanged();
	}

	private void discover() {
		// Built in first, so a jar cannot take a built-in plugin's key and displace it.
		for (int i = 0; i < BUILT_IN.length; i++) {
			try {
				Class<?> type = Class.forName(BUILT_IN[i]);
				this.instantiate(new PluginLoader.Found(type, BUILT_IN_SOURCE, null));
			} catch (Throwable error) {
				DevLog.log("PLUGIN", "built-in " + BUILT_IN[i] + " did not load: " + error);
			}
		}
		List<PluginLoader.Found> found = PluginLoader.scan(this.pluginDirectory);
		for (int i = 0; i < found.size(); i++) {
			this.instantiate(found.get(i));
		}
	}

	/**
	 * Whether a plugin should be on, the first time it is ever seen.
	 *
	 * A plugin from a jar starts off, always: dropping a file in a folder is not consent to run
	 * it. A built-in one may ask to be on, and if it used to be a QolSettings switch, a choice
	 * the player made back then wins over what it asks for - that is the only thing legacySetting
	 * is for, and it is read once, before this plugin has any state of its own.
	 */
	private boolean defaultEnabled(PluginDescriptor descriptor, boolean builtIn) {
		if (descriptor == null || !builtIn) {
			return false;
		}
		String legacy = descriptor.legacySetting();
		if (legacy.length() > 0) {
			Boolean chosen = jagex2.client.QolSettings.saved(legacy);
			if (chosen != null) {
				return chosen.booleanValue();
			}
		}
		return descriptor.enabledByDefault();
	}

	/**
	 * Builds a plugin from a class the loader found, and registers it. A plugin that cannot be
	 * constructed is logged and skipped: one bad plugin, not a broken client.
	 */
	private void instantiate(PluginLoader.Found found) {
		Class<?> type = found.type;
		PluginDescriptor descriptor = null;
		try {
			descriptor = type.getAnnotation(PluginDescriptor.class);
		} catch (Throwable ignored) {
			// An annotation that will not resolve is not worth a refusal of its own: fall through
			// with none, and the plugin is judged on whether it constructs.
		}
		String key = descriptor == null || descriptor.key().length() == 0
			? type.getName()
			: descriptor.key();
		String name = descriptor == null || descriptor.name().length() == 0
			? type.getSimpleName()
			: descriptor.name();
		String description = descriptor == null ? "" : descriptor.description();

		// Checked BEFORE the plugin is constructed. A constructor is already plugin code running,
		// and a jar built against a newer client can throw out of it - at which point the reason
		// is a LinkageError with no plugin name attached, rather than this sentence.
		// A hub plugin a built-in now does the job of. Refused rather than loaded beside it, so a
		// player does not get two trackers, and refused rather than deleted, so the jar stays on
		// the Hub tab with its Remove button. Checked before construction, like the level below.
		String replacement = BUILT_IN_SOURCE.equals(found.source) ? null : replacedByBuiltIn(key);
		if (replacement != null) {
			this.refuse(name, found, "replaced by " + replacement + " - remove it on the Hub tab");
			return;
		}

		int needs = descriptor == null ? 0 : descriptor.apiLevel();
		if (!PluginApi.supports(needs)) {
			this.refuse(name, found, "built for a newer client - it needs plugin API "
				+ needs + " and this client has " + PluginApi.LEVEL);
			return;
		}

		try {
			Plugin plugin = (Plugin) type.newInstance();

			for (int i = 0; i < this.entries.size(); i++) {
				if (this.entries.get(i).key.equals(key)) {
					this.refuse(name, found, "another plugin already uses the key " + key);
					return;
				}
			}

			PluginConfig config = new PluginConfig(key, this.store);
			plugin.attach(this.ctx, config);
			config.bind(plugin);
			Entry entry = new Entry(key, name, description, found.source, plugin, config, found);
			entry.descriptor = descriptor;
			entry.defaultEnabled = this.defaultEnabled(descriptor, BUILT_IN_SOURCE.equals(found.source));
			this.entries.add(entry);
		} catch (LinkageError error) {
			// The jar wants something this client does not have, and did not declare a level that
			// would have caught it earlier - every plugin built before apiLevel existed. Said in
			// the same words as a declared mismatch, because to the player it is the same thing.
			this.refuse(name, found, "built for a different client - it needs " + missing(error));
		} catch (Throwable error) {
			// A missing no-argument constructor, or a constructor that threw.
			this.refuse(name, found, "it could not be created: " + error);
		}
	}

	/**
	 * Records a plugin that was found and not loaded, and lets go of its jar.
	 *
	 * The file matters: a loader left open holds the jar open, and on Windows an open jar cannot
	 * be replaced or deleted - so a refused plugin that kept its loader would also be one the
	 * player could not uninstall or overwrite with a working build.
	 */
	private void refuse(String name, PluginLoader.Found found, String reason) {
		DevLog.log("PLUGIN", name + " from " + found.source + " refused: " + reason);
		this.refused.add(new Refused(name, found.source, reason));
		PluginLoader.close(found);
	}

	/**
	 * What a LinkageError was about, in as few words as the error will give up.
	 *
	 * The JVM writes these for a compiler, not for a sidebar row, and it writes them in two
	 * shapes. A missing member comes QUOTED, as a signature: {@code 'void api.Helper.v2()'}. A
	 * missing or unusable class comes unquoted, as a sentence that starts with the class:
	 * {@code api/Helper} from NoClassDefFoundError, or {@code api/Helper has been compiled by a
	 * more recent version...} from UnsupportedClassVersionError.
	 *
	 * The quoting is what tells them apart, so it decides which token to keep: the last one that
	 * looks like a name in a signature, the first one in a sentence. Then slashes become dots and
	 * the owner plus the member is what is left - "Helper.v2()", "api.Helper".
	 *
	 * Anything that fits neither shape is returned as the JVM wrote it. A wrong guess here would
	 * be worse than the raw text, which is at least true.
	 */
	static String missing(LinkageError error) {
		String message = error.getMessage();
		if (message == null || message.trim().length() == 0) {
			return error.getClass().getSimpleName();
		}
		String text = message.trim();
		boolean quoted = text.length() > 1 && text.charAt(0) == '\''
			&& text.charAt(text.length() - 1) == '\'';
		if (quoted) {
			text = text.substring(1, text.length() - 1).trim();
		}
		// Everything from the first bracket goes, because it is full of dots and spaces that
		// every step below would otherwise mistake for the name - an argument list like
		// "v2(java.lang.String, int)" ends in a dotted segment of its own, and so does the
		// "(class file version 65.0)" an UnsupportedClassVersionError ends with.
		//
		// A bracket only MEANS a method in the quoted shape, where it is a signature. In the
		// sentence shape it is prose, and reading it as a method is how this once answered
		// "api.Helper()" for a class that was never a method.
		int open = text.indexOf('(');
		boolean method = quoted && open >= 0;
		if (open >= 0) {
			text = text.substring(0, open);
		}

		// One token out of what is left. In a signature the name is the last thing before the
		// arguments ("void api.Helper.v2"); in a sentence it is the first thing said
		// ("api/Helper has been compiled by..."). Taking the wrong end of a sentence is how this
		// used to answer "has been compiled by a more recent version of the Java Runtime".
		String name = null;
		String[] words = text.split("\\s+");
		for (int i = 0; i < words.length; i++) {
			String word = words[quoted ? words.length - 1 - i : i];
			if (word.indexOf('.') >= 0 || word.indexOf('/') >= 0) {
				name = word;
				break;
			}
		}
		if (name == null) {
			// No dots anywhere. One word is a bare field name, which is already the answer -
			// the cleaned one, so a message that arrived padded or quoted does not put that
			// padding in a sidebar row. More than one word is a sentence, and a sentence with
			// no name in it is better said in the JVM's own words than in a guess at them.
			return words.length == 1 && text.length() > 0 && text.length() <= 80
				? text : message;
		}

		name = name.replace('/', '.');
		// The owner and the member, which is what someone can act on. More is a package path.
		int last = name.lastIndexOf('.');
		if (last > 0) {
			int before = name.lastIndexOf('.', last - 1);
			if (before >= 0) {
				name = name.substring(before + 1);
			}
		}
		if (name.length() == 0 || name.length() > 80) {
			return message;
		}
		return method ? name + "()" : name;
	}

	/** Turns a plugin on or off and remembers the choice. */
	public void setEnabled(Entry entry, boolean enabled) {
		if (entry == null || entry.enabled == enabled) {
			return;
		}
		if (enabled) {
			this.start(entry);
		} else {
			this.stop(entry);
		}
		this.store.put(entry.key + ".enabled", entry.enabled ? "1" : "0");
		this.store.save();
		this.fireChanged();
	}

	/**
	 * Makes another settings profile the active one and brings every setting over to it, with no
	 * restart (DeathPlateau-Bugs#129). Game thread only - it starts and stops plugins and writes
	 * fields running plugins read - so the sidebar goes through invokeOnClientThread.
	 *
	 * THE ORDER MATTERS. The old profile is saved first, while it is still the one open. The new
	 * one's files are then read whole, every plugin's settings rebound to them - an item the new
	 * profile never set goes back to its declared default rather than keeping the old value - and
	 * only then are plugins stopped and started to match. A plugin that is on in both profiles is
	 * left running, so its session state (xp/hr, a loot run) survives the switch.
	 *
	 * Nothing here writes a plugin's .enabled line: setEnabled would, and that would put the old
	 * profile's choices into the new one.
	 */
	public boolean switchProfile(String id) {
		if (id == null || id.equals(jagex2.client.SettingsProfiles.activeId())) {
			return false;
		}
		this.dragging = null;
		this.hovered = null;
		this.store.save();
		int oldMode = jagex2.client.DisplaySettings.mode();
		int oldDistance = jagex2.client.DisplaySettings.drawDistance();
		if (!jagex2.client.SettingsProfiles.setActive(id)) {
			return false;
		}
		this.rereadSettings(oldMode, oldDistance);
		return true;
	}

	/**
	 * Every store read again from the files of the profile in use, as a switch does, for when the
	 * FILES changed under the client rather than the profile: cloud sync (jagex2.client.SettingsSync)
	 * has just written what another computer saved. Nothing is saved first - the files are the
	 * news. Game thread only, like a switch.
	 */
	public void reloadSettings() {
		this.dragging = null;
		this.hovered = null;
		this.rereadSettings(jagex2.client.DisplaySettings.mode(), jagex2.client.DisplaySettings.drawDistance());
	}

	/** Saves the plugin store, so its file says what the client holds. For cloud sync, before it reads. */
	public void saveSettings() {
		this.store.save();
	}

	/**
	 * Stops every running plugin whose data folder (Plugin.readData) is one of `folders`, runs
	 * `write`, and starts them again, so a plugin holding a file in memory neither writes its old
	 * copy over the new one nor keeps drawing the old one. For cloud sync. Game thread only.
	 */
	public void restartAround(java.util.Set<String> folders, Runnable write) {
		List<Entry> stopped = new ArrayList<Entry>();
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (entry.enabled && folders.contains(Plugin.safeName(entry.key))) {
				this.stop(entry);
				stopped.add(entry);
			}
		}
		try {
			write.run();
		} finally {
			for (int i = 0; i < stopped.size(); i++) {
				this.start(stopped.get(i));
			}
			if (!stopped.isEmpty()) {
				this.rebuildOverlays();
				this.fireChanged();
			}
		}
	}

	private void rereadSettings(int oldMode, int oldDistance) {
		this.store.reopen(jagex2.client.SettingsProfiles.file(STORE_FILE));
		jagex2.client.QolSettings.load();
		jagex2.client.MenuSwaps.load();
		jagex2.client.GroundItemPrefs.load();
		jagex2.client.DisplaySettings.reload();

		boolean[] want = new boolean[this.entries.size()];
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			entry.defaultEnabled = this.defaultEnabled(entry.descriptor, BUILT_IN_SOURCE.equals(entry.source));
			want[i] = this.store.getBoolean(entry.key + ".enabled", entry.defaultEnabled);
		}
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (entry.enabled && !want[i]) {
				this.stop(entry);
			}
		}
		for (int i = 0; i < this.entries.size(); i++) {
			this.entries.get(i).config.reload();
		}
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled && want[i]) {
				this.start(entry);
			}
		}
		this.rebuildOverlays();

		if (this.client != null) {
			int mode = jagex2.client.DisplaySettings.mode();
			if (mode != oldMode) {
				this.client.setDisplayMode(mode);
			}
			int distance = jagex2.client.DisplaySettings.drawDistance();
			if (distance != oldDistance) {
				this.client.setDrawDistance(distance);
			}
			this.client.redrawFrame = true;
		}
		DevLog.log("PLUGIN", "settings profile '" + jagex2.client.SettingsProfiles.activeName() + "' is active, "
			+ this.running + " running");
		this.fireChanged();
	}

	/**
	 * A login was accepted. An account linked to a settings profile switches to it, and says so
	 * in chat; an account with no link keeps whatever profile is active (the owner's decision on
	 * DeathPlateau-Bugs#129, as in RuneLite). The same account again - a reconnect - is a no-op.
	 */
	public void onLoginAccepted(String username) {
		String id = jagex2.client.SettingsProfiles.profileFor(username);
		if (id == null || !this.switchProfile(id)) {
			return;
		}
		final String line = "Settings profile '" + jagex2.client.SettingsProfiles.activeName()
			+ "' loaded for this account.";
		this.invokeOnClientThread(new Runnable() {

			public void run() {
				PluginManager.this.ctx.addChatMessage(line);
			}
		});
	}

	public void toggle(Entry entry) {
		if (entry != null) {
			this.setEnabled(entry, !entry.enabled);
		}
	}

	private void start(Entry entry) {
		try {
			entry.renderErrors = 0;
			entry.plugin.startUp();
			entry.plugin.setRunning(true);
			entry.enabled = true;
			this.bus.register(entry.plugin);
			this.running++;
			this.rebuildOverlays();
			DevLog.log("PLUGIN", entry.name + " started");
		} catch (LinkageError error) {
			// Half-started is worse than off: unwind whatever it managed before it threw.
			DevLog.log("PLUGIN", entry.name + " failed to start", error);
			entry.enabled = false;
			this.stopQuietly(entry);
			// Said in chat, not just the log. This is the case that sent us looking for API
			// levels in the first place: a jar built against a newer client, installed cleanly,
			// switching itself off on the first launch with nothing anywhere explaining it.
			//
			// Queued rather than said here, because start() also runs during the first reload(),
			// which is before the chatbox has a font to measure the line with. The queue drains
			// at the top of a frame, by which point it does.
			final String line = "Plugin '" + entry.name + "' was built for a different client"
				+ " - it needs " + missing(error) + ".";
			this.invokeOnClientThread(new Runnable() {

				public void run() {
					PluginManager.this.ctx.addChatMessage(line);
				}
			});
		} catch (Throwable error) {
			DevLog.log("PLUGIN", entry.name + " failed to start", error);
			entry.enabled = false;
			this.stopQuietly(entry);
		}
	}

	private void stop(Entry entry) {
		this.stopQuietly(entry);
		DevLog.log("PLUGIN", entry.name + " stopped");
	}

	private void stopQuietly(Entry entry) {
		if (entry.enabled) {
			this.running--;
		}
		entry.enabled = false;
		this.bus.unregister(entry.plugin);
		try {
			entry.plugin.setRunning(false);
			entry.plugin.shutDown();
		} catch (Throwable error) {
			DevLog.log("PLUGIN", entry.name + " threw on shutdown", error);
		}
		entry.plugin.clearOverlays();
		entry.plugin.clearInfoBoxes();
		entry.plugin.clearComponentTexts(); // Friend list (API 25): its titles go back
		entry.plugin.setMouseCapture(null); // Screen markers (API 27): the mouse goes back to the game
		this.ctx.cancelTextInput(entry.plugin); // Friend Notes (API 18): its open question goes with it
		this.rebuildOverlays();
	}

	/**
	 * Stops every plugin that came out of one jar and closes it, so the file can be replaced or
	 * deleted. Used by the hub before it installs over a plugin or removes one.
	 *
	 * The plugins are forgotten, not disabled: their saved enabled state is left alone, so a
	 * reload after an update brings back the ones that were on.
	 */
	public void releaseJar(String fileName) {
		if (fileName == null) {
			return;
		}
		boolean released = false;
		for (int i = this.entries.size() - 1; i >= 0; i--) {
			Entry entry = this.entries.get(i);
			if (!fileName.equals(entry.source)) {
				continue;
			}
			if (entry.enabled) {
				this.stopQuietly(entry);
			}
			PluginLoader.close(entry.found);
			this.entries.remove(i);
			released = true;
		}
		if (released) {
			DevLog.log("PLUGIN", "released " + fileName);
			this.fireChanged();
		}
	}

	/** Turns everything off, for client shutdown. */
	public void shutdown() {
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (entry.enabled) {
				this.stopQuietly(entry);
			}
		}
	}

	/** A plugin misbehaved badly enough to be turned off. The player is told; this is not silent. */
	private void disableFaulty(Object subscriberOrPlugin, String why) {
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (entry.plugin == subscriberOrPlugin) {
				this.setEnabled(entry, false);
				this.ctx.addChatMessage("Plugin '" + entry.name + "' was turned off because " + why + ".");
				return;
			}
		}
	}

	private void rebuildOverlays() {
		this.overlays.clear();
		this.dragging = null;
		this.hovered = null;
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			// Keyed here, in the plugin's own order, BEFORE the flat list is sorted by priority.
			// Sorting mixes every plugin's overlays together, so an index taken after it would
			// change whenever another plugin was turned on.
			List<Overlay> own = entry.plugin.getOverlays();
			for (int j = 0; j < own.size(); j++) {
				own.get(j).positionKey = entry.key + "#" + j;
			}
			this.overlays.addAll(own);
		}
		this.overlays.add(this.infoBoxOverlay());
		this.rebuildKeyPlugins(); // Key Remapping: the input thread's copy of who is running
		Collections.sort(this.overlays, new Comparator<Overlay>() {

			public int compare(Overlay a, Overlay b) {
				return a.priority() - b.priority();
			}
		});
	}

	/**
	 * What the HUD is being drawn at, as a percentage - which is what was asked for, or less when
	 * the window is too small for it (Layout.fit). For the sidebar's Display page, which can read
	 * and write the REQUEST through DisplaySettings on its own but cannot see the layout.
	 *
	 * Safe off the game thread: Layout is immutable and this reads one of its final fields, so the
	 * worst that can happen is an answer one frame old.
	 */
	public int hudScaleInUse() {
		return this.client.panelScaleInUse();
	}

	/**
	 * The window mode and the draw distance, for the sidebar's Display page.
	 *
	 * BOTH WRITES GO TO THE CLIENT THREAD. setDisplayMode resizes the window and rebuilds the
	 * layout; setDrawDistance rebuilds World3D's per-angle visibility tables, and its own comment
	 * says game thread only - the tables and the radius that indexes them are two statics, and a
	 * frame reading them half way through a change reads off the end of one.
	 */
	public void setDisplayMode(final int mode) {
		this.invokeOnClientThread(new Runnable() {

			public void run() {
				PluginManager.this.client.setDisplayMode(mode);
			}
		});
	}

	public void setDrawDistance(final int tiles) {
		this.invokeOnClientThread(new Runnable() {

			public void run() {
				PluginManager.this.client.setDrawDistance(tiles);
			}
		});
	}

	// ------------------------------------------------------------------ hooks Client.java calls

	/** True when nothing is running, which lets every hook below cost one field read. */
	private boolean idle() {
		return this.running == 0;
	}

	public void onClientTick(int cycle) {
		// Counted before the idle check, so the hover keepalive measures frames rather than
		// frames-in-which-a-plugin-was-running.
		this.frame++;
		// Drained before the idle check: the queue is how the sidebar turns the FIRST plugin on,
		// and at that point nothing is running yet.
		this.drainTasks();
		this.watchChatTimestamps();
		if (this.idle()) {
			return;
		}
		// Login and logout are noticed here rather than hooked separately: the client has half a
		// dozen ways in and out of the game (logout, dropped connection, a reconnect, the update
		// relaunch) and one check a frame catches all of them.
		boolean loggedIn = this.client.ingame && Client.localPlayer != null;
		if (loggedIn != this.wasLoggedIn) {
			this.wasLoggedIn = loggedIn;
			this.bus.post(new GameStateChanged(loggedIn ? GameStateChanged.LOGGED_IN : GameStateChanged.LOGIN_SCREEN));
		}
		this.bus.post(new ClientTick(cycle));
	}

	/** Runs whatever the UI asked for, on the game thread, one frame's worth at a time. */
	private void drainTasks() {
		Runnable task;
		boolean ran = false;
		while ((task = this.clientThreadTasks.poll()) != null) {
			ran = true;
			try {
				task.run();
			} catch (Throwable error) {
				DevLog.log("PLUGIN", "a queued plugin task threw", error);
			}
		}
		if (ran) {
			this.itemSettingsMayHaveChanged(); // Item identification, charges and tags
		}
	}

	public void onGameTick() {
		if (this.idle()) {
			return;
		}
		this.bus.post(new GameTick(++this.gameTicks));
	}

	public void onChatMessage(String sender, String message, int type) {
		if (this.idle() || this.postingChat || this.replayingChat) {
			// (Chat history: a line put back after a login is not news - replayChatMessage.)
			// A plugin answering a message with a message of its own re-enters addMessage, which
			// posts again. Without this guard a handler that replies to everything - including its
			// own reply - recurses until the stack gives out. The reply still reaches the chatbox;
			// it is only the event for it that is skipped, which is the one nobody wants.
			return;
		}
		this.postingChat = true;
		try {
			// The number addMessage gave this message, so a plugin can rewrite it later (level 15).
			this.bus.post(new ChatMessage(sender == null ? "" : sender, message == null ? "" : message, type,
				this.client.lastMessageId));
		} finally {
			this.postingChat = false;
		}
	}

	public void onStatChanged(int skill, int level, int experience, int gained) {
		if (this.idle()) {
			return;
		}
		this.bus.post(new StatChanged(skill, level, experience, gained));
	}

	/**
	 * Offers the settings menu to every plugin and returns the rows they added, in order.
	 * Returns an empty list when nothing is running, so the client's own rows are all there is.
	 */
	public java.util.List<SettingsMenuOpening.Row> onSettingsMenuOpening(
		java.util.List<SettingsMenuOpening.Target> targets, boolean worldMenu, int room) {
		if (this.idle()) {
			return new ArrayList<SettingsMenuOpening.Row>();
		}
		SettingsMenuOpening event = new SettingsMenuOpening(targets, worldMenu, room);
		this.bus.post(event);
		return event.getRows();
	}

	public void onMenuBuilt(int size) {
		if (this.idle()) {
			return;
		}
		this.bus.post(new MenuBuilt(size));
	}

	/** Returns true when a plugin consumed the click and the client should not act on it. */
	public boolean onMenuOptionClicked(String option, int action, int paramA, int paramB, int paramC) {
		return this.onMenuOptionClicked(option, action, paramA, paramB, paramC, null);
	}

	/**
	 * The same, with the target the client has already resolved - which npc, loc or obj the row
	 * acts on. Returns true when a plugin consumed the click.
	 */
	public boolean onMenuOptionClicked(String option, int action, int paramA, int paramB, int paramC,
		MenuOptionClicked.Target target) {
		if (this.idle()) {
			return false;
		}
		MenuOptionClicked event = new MenuOptionClicked(option == null ? "" : option, action, paramA, paramB, paramC, target);
		this.bus.post(event);
		return event.isConsumed();
	}

	/**
	 * A click in the viewport, in viewport-local coordinates. Returns true when an overlay had
	 * claimed that spot, in which case the click is spent and must not also walk the player.
	 */
	public boolean onViewportClick(int x, int y) {
		return !this.idle() && this.regions.click(x, y);
	}

	/** The same for the wheel. Returns true when an overlay took the turn. */
	public boolean onViewportScroll(int x, int y, int delta) {
		return !this.idle() && this.regions.scroll(x, y, delta);
	}

	/** Returns true when a plugin consumed the key and the game should not see it. */
	public boolean onKeyPressed(int key) {
		if (this.idle()) {
			return false;
		}
		KeyPressed event = new KeyPressed(key);
		this.bus.post(event);
		this.lastKeyTakenBy = event.consumedBy();
		return event.isConsumed();
	}

	/** Which plugin class consumed the last key, for KeyDiagnostics; null when none did. */
	private volatile String lastKeyTakenBy;

	public String lastKeyTakenBy() {
		return this.lastKeyTakenBy;
	}

	/**
	 * Draws the overlays on one layer. Called with the viewport bound, before the client's own
	 * panels, so a plugin can never draw over a modal panel. The width and height are the
	 * drawable area for this frame, which the display mode can change.
	 *
	 * Called twice a frame, scene layer first: see Overlay.LAYER_SCENE.
	 */
	public void renderOverlays(int width, int height, int layer) {
		if (this.idle()) {
			return;
		}
		// Last frame's regions go before this frame's are drawn, so nothing a plugin has stopped
		// drawing stays clickable. Done in the scene pass because that is the first of the two
		// the client makes each frame - clearing in both would throw away what the first drew.
		if (layer == Overlay.LAYER_SCENE) {
			this.regions.clear();
		}
		for (int i = 0; i < this.overlays.size(); i++) {
			Overlay overlay = this.overlays.get(i);
			if (overlay.layer() != layer) {
				continue;
			}
			try {
				boolean movable = overlay.layer() == Overlay.LAYER_SCREEN && overlay.movable();
				this.graphics.reset(width, height, this.regions, overlay.owner,
					movable ? this.positions.x(overlay.positionKey) : 0,
					movable ? this.positions.y(overlay.positionKey) : 0);
				overlay.render(this.graphics);
				// What it drew, kept for the drag code to hit-test against next frame. Read from
				// the graphics rather than declared by the overlay: what it draws is what it
				// occupies, and that is also what a player would try to grab.
				overlay.lastBounds = movable && this.graphics.hasBounds()
					? new int[] { this.graphics.boundsLeft(), this.graphics.boundsTop(),
						this.graphics.boundsRight(), this.graphics.boundsBottom() }
					: null;
				if (movable && overlay == this.hovered && overlay.lastBounds != null) {
					this.outline(overlay.lastBounds);
				}
			} catch (Throwable error) {
				Entry entry = this.entryOf(overlay.owner);
				DevLog.log("PLUGIN", (entry == null ? "an overlay" : entry.name) + " threw while drawing", error);
				if (entry != null && ++entry.renderErrors >= MAX_RENDER_ERRORS) {
					this.disableFaulty(entry.plugin, "it kept throwing while drawing");
					return;                            // disabling edits the list being walked
				}
				// Half-drawn, so whatever it did claim this frame is not to be trusted.
				this.regions.forget(overlay.owner);
			}
		}
	}

	// ------------------------------------------------------------------ the top layer (API 27)

	/**
	 * Whether any running plugin draws over the whole game (Overlay.LAYER_TOP). Asked by the client
	 * before it goes to the trouble of laying that layer over an area it is putting on the screen.
	 */
	public boolean hasTopOverlays() {
		if (this.idle()) {
			return false;
		}
		for (int i = 0; i < this.overlays.size(); i++) {
			Overlay overlay = this.overlays.get(i);
			if (overlay.layer() == Overlay.LAYER_TOP && activeQuietly(overlay)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Draws the top layer into whatever raster is bound, which holds the part of the game window
	 * whose top left is (originX, originY). The whole viewport raster in resizable mode, where the
	 * panels have already been laid on it (origin 0, 0); in fixed mode each area as the client puts
	 * it on the screen - the side panel's raster is the window from (553, 205), so an overlay's
	 * window coordinates are shifted by that much and whatever falls outside the area is clipped.
	 *
	 * The overlay never knows: it draws in window coordinates and the graphics' offset, the same
	 * one Alt-drag uses, moves it onto the area. No clickable regions - the mouse is not in these
	 * coordinates for the regions' hit test, and MouseCapture is the top layer's input.
	 */
	private static boolean activeQuietly(Overlay overlay) {
		try {
			return overlay.active();
		} catch (Throwable error) {
			// Asked every frame: a throw counts as having something to draw, and render() says why.
			return true;
		}
	}

	public void renderTopLayer(int width, int height, int originX, int originY) {
		if (this.idle()) {
			return;
		}
		for (int i = 0; i < this.overlays.size(); i++) {
			Overlay overlay = this.overlays.get(i);
			if (overlay.layer() != Overlay.LAYER_TOP || !activeQuietly(overlay)) {
				continue;
			}
			try {
				this.graphics.reset(width, height, null, overlay.owner, -originX, -originY);
				overlay.render(this.graphics);
			} catch (Throwable error) {
				Entry entry = this.entryOf(overlay.owner);
				DevLog.log("PLUGIN", (entry == null ? "an overlay" : entry.name) + " threw while drawing", error);
				if (entry != null && ++entry.renderErrors >= MAX_RENDER_ERRORS) {
					this.disableFaulty(entry.plugin, "it kept throwing while drawing");
					return;
				}
			}
		}
	}

	/** Which button the capture saw pressed and is still waiting to see let go; 0 for none. */
	private int captureHeld;
	private int captureX;
	private int captureY;

	/**
	 * One client cycle of the mouse, for a plugin holding it (Plugin.setMouseCapture). Returns true
	 * when a plugin has it, in which case the client throws this cycle's press away. Called before
	 * the game reads the mouse, so the press never walks or clicks anything.
	 *
	 * @param click the button pressed this cycle (1 left, 2 right, 0 none), as the client latched it
	 * @param held the button held down now
	 */
	public boolean onMouseCapture(int x, int y, int click, int clickX, int clickY, int held) {
		MouseCapture capture = null;
		for (int i = 0; i < this.entries.size() && capture == null; i++) {
			Entry entry = this.entries.get(i);
			if (entry.enabled) {
				capture = entry.plugin.getMouseCapture();
			}
		}
		if (capture == null || this.idle()) {
			this.captureHeld = 0;
			return false;
		}
		try {
			if (click == 1 || click == 2) {
				this.captureHeld = click == 1 ? 1 : 0;
				this.captureX = clickX;
				this.captureY = clickY;
				capture.pressed(clickX, clickY, click);
			} else if (this.captureHeld == 1 && held == 1) {
				if (x != this.captureX || y != this.captureY) {
					this.captureX = x;
					this.captureY = y;
					capture.dragged(x, y);
				}
			} else if (this.captureHeld == 1 && held == 0) {
				this.captureHeld = 0;
				capture.released(x, y);
			}
		} catch (Throwable error) {
			DevLog.log("PLUGIN", "a plugin threw while taking the mouse", error);
		}
		return true;
	}

	/**
	 * Draws a box round the overlay Alt is hovering, so a player can see what they will grab.
	 *
	 * Drawn through the same graphics the overlay just used, with its offset still applied - so
	 * the box is marked out in overlay coordinates and lands exactly over what was drawn, rather
	 * than being offset twice.
	 */
	private void outline(int[] bounds) {
		int x = bounds[0] - this.positions.x(this.hovered.positionKey);
		int y = bounds[1] - this.positions.y(this.hovered.positionKey);
		int wide = bounds[2] - bounds[0];
		int tall = bounds[3] - bounds[1];
		this.graphics.box(x - 1, y - 1, wide + 2, tall + 2,
			this.dragging == this.hovered ? DRAG_HELD : DRAG_HOVER);
	}

	// ------------------------------------------------------------------ dragging overlays

	/** The outline round an overlay Alt is over, and round the one being dragged. */
	private static final int DRAG_HOVER = 0xB83228;
	private static final int DRAG_HELD = 0xFFFFFF;

	/**
	 * Alt-drag: hold Alt and any overlay can be picked up and put anywhere.
	 *
	 * Called once a frame, before the overlays are drawn, with the cursor in viewport
	 * coordinates and the button that is held down. THE CLIENT OWNS THIS, not the plugins: a
	 * plugin never learns it has been moved, which is why the two already published are
	 * draggable without being rebuilt, and why a plugin cannot move itself somewhere a player
	 * did not put it.
	 *
	 * Only the screen layer moves. Scene-layer overlays are drawn over a tile in the world, and
	 * an offset on one of those would just be a label pointing at the wrong thing.
	 *
	 * Alt is also what Ground items reveals hidden piles with, and the two do not collide: that
	 * is a key held with no button, and its own controls are on the right button, while this
	 * needs a LEFT press on something a screen overlay drew.
	 */
	/**
	 * True while an overlay is being dragged, so the HUD does not grab a panel out from under it.
	 * The overlays float over the viewport and are the smaller target, so a cursor on one of them
	 * means that one.
	 */
	public boolean draggingOverlay() {
		return this.dragging != null;
	}

	public void onOverlayDrag(int x, int y, int button, boolean alt, int width, int height) {
		if (this.idle()) {
			return;
		}
		if (!alt) {
			// Let go of whatever was held: releasing Alt mid-drag leaves it where it is rather
			// than snapping it back, which is what a player who changed their mind expects.
			if (this.dragging != null) {
				this.finishDrag(width, height);
			}
			this.dragMode = false;
			this.hovered = null;
			return;
		}
		this.dragMode = true;
		if (this.dragging == null) {
			this.hovered = this.overlayAt(x, y);
			if (button == 1 && this.hovered != null) {
				this.dragging = this.hovered;
				// The grab point, so the overlay does not jump its own top-left to the cursor.
				this.dragGrabX = x - this.positions.x(this.dragging.positionKey);
				this.dragGrabY = y - this.positions.y(this.dragging.positionKey);
			}
			return;
		}
		if (button != 1) {
			this.finishDrag(width, height);
			return;
		}
		this.moveTo(x - this.dragGrabX, y - this.dragGrabY, width, height);
	}

	/**
	 * Puts the dragged overlay at an offset, kept inside the viewport.
	 *
	 * Not saved here - this runs every frame of a drag, and writing plugins.dat sixty times a
	 * second to record a position the player has not settled on yet is a file write per frame
	 * for no reason.
	 */
	private void moveTo(int offsetX, int offsetY, int width, int height) {
		int[] bounds = this.dragging.lastBounds;
		if (bounds == null) {
			return;
		}
		int wasX = this.positions.x(this.dragging.positionKey);
		int wasY = this.positions.y(this.dragging.positionKey);
		// The box, expressed relative to the offset, so clamping can reason about where the
		// overlay would END UP rather than where it is.
		int clampedX = OverlayPositions.clamp(offsetX, bounds[0] - wasX, bounds[2] - wasX, width);
		int clampedY = OverlayPositions.clamp(offsetY, bounds[1] - wasY, bounds[3] - wasY, height);
		this.positions.move(this.dragging.positionKey, clampedX, clampedY);
	}

	/** Snaps the dropped overlay if it is nearly home, saves it, and lets go. */
	private void finishDrag(int width, int height) {
		Overlay dropped = this.dragging;
		this.dragging = null;
		if (dropped == null) {
			return;
		}
		int x = OverlayPositions.snap(this.positions.x(dropped.positionKey));
		int y = OverlayPositions.snap(this.positions.y(dropped.positionKey));
		this.positions.set(dropped.positionKey, x, y);
		DevLog.log("PLUGIN", "overlay " + dropped.positionKey + " moved to " + x + "," + y);
	}

	/**
	 * The overlay under the cursor, topmost first.
	 *
	 * Walked backwards, because the overlays are drawn in priority order and the last one drawn
	 * is the one on top - which is the one a player is pointing at when two overlap.
	 */
	private Overlay overlayAt(int x, int y) {
		for (int i = this.overlays.size() - 1; i >= 0; i--) {
			Overlay overlay = this.overlays.get(i);
			int[] bounds = overlay.lastBounds;
			if (bounds == null) {
				continue;
			}
			if (x >= bounds[0] && x < bounds[2] && y >= bounds[1] && y < bounds[3]) {
				return overlay;
			}
		}
		return null;
	}

	/**
	 * Whether the client should ask the scene what tile is under the cursor this frame.
	 *
	 * Called by Client once a frame. See {@link #hoverWantedAt} for why this is a question
	 * rather than a setting.
	 */
	public boolean wantsHoverTile() {
		return !this.idle() && this.hoverWantedAt >= 0
			&& this.frame - this.hoverWantedAt <= HOVER_KEEPALIVE;
	}

	/** Records that a plugin wants the tile under the cursor, and keeps it coming. */
	void hoverTileRead() {
		this.hoverWantedAt = this.frame;
	}

	/** True while Alt is held over something draggable, so the client can leave the click alone. */
	public boolean isDragging() {
		return this.dragging != null;
	}

	/**
	 * Whether a click at this point should be taken by the drag rather than by the overlay.
	 *
	 * An overlay with a button on it would otherwise have that button pressed by the same click
	 * that picks it up - and the click that drops it would press whatever is now underneath.
	 */
	public boolean dragWantsClick(int x, int y) {
		return !this.idle() && this.dragMode && this.overlayAt(x, y) != null;
	}

	/** Puts every overlay back where its plugin draws it. */
	public void resetOverlayPositions() {
		for (int i = 0; i < this.entries.size(); i++) {
			List<Overlay> own = this.entries.get(i).plugin.getOverlays();
			for (int j = 0; j < own.size(); j++) {
				this.positions.clear(this.entries.get(i).key + "#" + j);
				// Last frame's box went with the old position. Left behind, it is a grab area
				// where the overlay used to be - for the one frame before the next draw
				// replaces it, which is one frame of Alt grabbing thin air.
				own.get(j).lastBounds = null;
			}
		}
		this.dragging = null;
		this.hovered = null;
		DevLog.log("PLUGIN", "overlay positions reset");
	}

	private Entry entryOf(Plugin plugin) {
		for (int i = 0; i < this.entries.size(); i++) {
			if (this.entries.get(i).plugin == plugin) {
				return this.entries.get(i);
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ the panel's model

	/**
	 * The panel as a flat list of rows: every plugin, each running plugin's settings under it, and
	 * a reload row at the end. Built fresh each frame, which costs nothing at this size and means
	 * the panel can never show a stale list after a reload.
	 */
	public List<PanelRow> buildPanelRows() {
		List<PanelRow> rows = new ArrayList<PanelRow>();
		if (this.entries.isEmpty()) {
			rows.add(new PanelRow(PanelRow.KIND_TEXT, "No plugins found.", null, false, false, null, null));
			rows.add(new PanelRow(PanelRow.KIND_TEXT, "Put plugin jars in " + this.pluginDirectory.getPath(),
				null, false, false, null, null));
		}
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			rows.add(new PanelRow(PanelRow.KIND_PLUGIN, entry.name, entry.description, entry.enabled, true, entry, null));
			if (!entry.enabled) {
				continue;
			}
			List<PluginConfig.Item> items = entry.config.getItems();
			for (int j = 0; j < items.size(); j++) {
				PluginConfig.Item item = items.get(j);
				String label = "    " + item.name + (item.isBoolean() ? "" : ": " + item.displayValue());
				rows.add(new PanelRow(PanelRow.KIND_CONFIG, label, item.description, item.booleanValue(),
					item.isBoolean(), entry, item));
			}
		}
		rows.add(new PanelRow(PanelRow.KIND_ACTION, ACTION_RELOAD, "Re-reads the plugins folder",
			false, false, null, null));
		rows.add(new PanelRow(PanelRow.KIND_ACTION, ACTION_RESET_OVERLAYS,
			"Puts every overlay back where its plugin draws it", false, false, null, null));
		return rows;
	}

	/** One of a plugin's config lists, read in full, ready for the panel to draw. */
	public static final class ListSnapshot {

		public final String title;
		public final List<ConfigList.Row> rows;
		public final String emptyMessage;

		private final ConfigList list;

		ListSnapshot(String title, ConfigList list) {
			this.title = title;
			this.list = list;
			this.rows = list.snapshot();
			this.emptyMessage = list.emptyMessage();
		}

		/** Presses a row's button. CALL ON THE GAME THREAD. */
		public void act(int index) {
			this.list.onAction(index);
		}

		/** Removes a row. CALL ON THE GAME THREAD. */
		public void remove(int index) {
			this.list.onRemove(index);
		}
	}

	/** One plugin's rail page, read in full, ready for the sidebar to draw. */
	public static final class PanelSnapshot {

		public final Entry entry;
		public final String title;
		public final String icon;
		public final List<ConfigList.Row> rows;
		public final String emptyMessage;

		/** The strip above the rows: pictures, their names, and which one is showing. */
		public final java.awt.image.BufferedImage[] tabs;
		public final String[] tabTips;
		public final int selectedTab;

		/** The search box's hint, or null for a page without one; and what the plugin put in it. */
		public final String searchHint;
		public final String searchText;

		/** Fairy rings (level 15): ConfigList.searchAsYouType, read on the game thread. */
		public final boolean searchAsYouType;

		/** Notes (level 18): ConfigList.textArea, and the text the plugin has for it. */
		public final boolean textArea;
		public final String textAreaText;

		/** Skill calculator (level 30): ConfigList.fields, each one's text and tooltip. Empty for none. */
		public final String[] fields;
		public final String[] fieldTexts;
		public final String[] fieldTips;

		private final ConfigList list;

		PanelSnapshot(Entry entry, Plugin.Panel panel) {
			this.entry = entry;
			this.title = panel.title;
			this.icon = panel.icon;
			this.list = panel.list;
			this.rows = panel.list.snapshot();
			this.emptyMessage = panel.list.emptyMessage();
			// Copied here for the reason ConfigList.Row gives: these come out of the cache's
			// round-robin, this is the game thread, and the strip is painted on another.
			this.tabs = ConfigList.toImages(panel.list.tabs());
			this.tabTips = new String[this.tabs.length];
			for (int i = 0; i < this.tabs.length; i++) {
				String tip = panel.list.tabTip(i);
				this.tabTips[i] = tip == null ? "" : tip;
			}
			this.selectedTab = panel.list.selectedTab();
			String hint = panel.list.searchHint();
			String text = hint == null ? null : panel.list.searchText();
			this.searchHint = hint;
			this.searchText = text == null ? "" : text;
			this.searchAsYouType = hint != null && panel.list.searchAsYouType();
			this.textArea = panel.list.textArea();
			String note = this.textArea ? panel.list.textAreaText() : null;
			this.textAreaText = note == null ? "" : note;
			String[] labels = panel.list.fields();
			this.fields = labels == null ? new String[0] : labels.clone();
			this.fieldTexts = new String[this.fields.length];
			this.fieldTips = new String[this.fields.length];
			for (int i = 0; i < this.fields.length; i++) {
				if (this.fields[i] == null) {
					this.fields[i] = "";
				}
				String typed = panel.list.fieldText(i);
				this.fieldTexts[i] = typed == null ? "" : typed;
				this.fieldTips[i] = panel.list.fieldTip(i);
			}
		}

		/** Skill calculator (level 30): a box's text handed over. CALL ON THE GAME THREAD. */
		public void field(int index, String text) {
			this.list.onField(index, text == null ? "" : text);
		}

		/** Notes (level 18): the box's text after the player changed it. CALL ON THE GAME THREAD. */
		public void typeText(String text) {
			this.list.onTextArea(text == null ? "" : text);
		}

		/** Enter in the search box. CALL ON THE GAME THREAD. */
		public void search(String text) {
			this.list.onSearch(text == null ? "" : text);
		}

		/** A row's heading clicked. CALL ON THE GAME THREAD. */
		public void click(int index) {
			this.list.onClick(index);
		}

		/** A picture's right-click word chosen. CALL ON THE GAME THREAD. */
		public void iconAction(int index, int icon) {
			this.list.onIconAction(index, icon);
		}

		/** Shows a tab. CALL ON THE GAME THREAD. */
		public void selectTab(int index) {
			this.list.onTab(index);
		}

		/** Presses a row's button. CALL ON THE GAME THREAD. */
		public void act(int index) {
			this.list.onAction(index);
		}

		/** XP tracker, level 15: a word of a row's right-click menu chosen. CALL ON THE GAME THREAD. */
		public void menu(ConfigList.Row row, int option) {
			this.list.onMenu(row, option);
		}
	}

	/**
	 * Every running plugin's rail pages, in the order the plugins are listed.
	 *
	 * Only RUNNING plugins: a panel is registered in startUp(), so a stopped plugin has none,
	 * and its icon leaves the rail with it. CALL ON THE GAME THREAD, for the same reason the
	 * config lists are read there.
	 */
	public List<PanelSnapshot> snapshotPanels() {
		List<PanelSnapshot> out = new ArrayList<PanelSnapshot>();
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			List<Plugin.Panel> panels = entry.plugin.getPanels();
			for (int j = 0; j < panels.size(); j++) {
				try {
					out.add(new PanelSnapshot(entry, panels.get(j)));
				} catch (Throwable error) {
					DevLog.log("PLUGIN", entry.name + "'s \"" + panels.get(j).title
						+ "\" panel threw while being read: " + error);
				}
			}
		}
		return out;
	}

	/**
	 * The plugin's config lists, each read in full. CALL ON THE GAME THREAD: that is the whole
	 * point of a snapshot - the rows usually come from state the game loop writes, and reading
	 * them from the UI thread is a race whose prize is an index out of bounds.
	 */
	public List<ListSnapshot> snapshotConfigLists(Entry entry) {
		List<ListSnapshot> out = new ArrayList<ListSnapshot>();
		if (entry == null) {
			return out;
		}
		List<Plugin.NamedList> lists = entry.plugin.getConfigLists();
		for (int i = 0; i < lists.size(); i++) {
			Plugin.NamedList named = lists.get(i);
			try {
				out.add(new ListSnapshot(named.title, named.list));
			} catch (Throwable error) {
				DevLog.log("PLUGIN", entry.name + "'s \"" + named.title + "\" list threw", error);
			}
		}
		return out;
	}

	/** Acts on a clicked row. Anything not clickable is ignored. */
	public void clickRow(PanelRow row) {
		if (row == null) {
			return;
		}
		if (row.kind == PanelRow.KIND_PLUGIN) {
			this.toggle(row.entry);
		} else if (row.kind == PanelRow.KIND_CONFIG && row.item != null && row.item.isBoolean()) {
			row.entry.config.toggle(row.item);
		} else if (row.kind == PanelRow.KIND_ACTION) {
			// Matched on the label, which is also what the row is identified by in the panel.
			// Two actions, so "it is an action" is no longer enough to say which.
			if (ACTION_RESET_OVERLAYS.equals(row.label)) {
				this.resetOverlayPositions();
			} else {
				this.reload();
			}
		}
	}

	// ------------------------------------------------------------------ Item prices and Chat notifications (API 15)

	/**
	 * A text component's words as they should be drawn: its own, then whatever running plugins
	 * have put after them (Plugin.setTextSuffix). Asked by the client for every text component it
	 * draws, so it is a loop and a null check per plugin when nobody has set anything.
	 */
	public String componentText(int comId, String text) {
		return this.componentText(comId, text, true);
	}

	/**
	 * The same, and words a running plugin draws in place of the component's own
	 * (Plugin.setComponentText, API 25) - the first plugin that set some wins - but only for a
	 * component that is not a button: {@code button} is the component's buttonType != 0.
	 */
	public String componentText(int comId, String text, boolean button) {
		if (this.running == 0 || text == null) {
			return text;
		}
		String out = text;
		for (int i = 0; i < this.entries.size() && !button; i++) {
			Entry entry = this.entries.get(i);
			String own = entry.enabled ? entry.plugin.getComponentText(comId) : null;
			if (own != null) {
				out = own;
				break;
			}
		}
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			String suffix = entry.plugin.getTextSuffix(comId);
			if (suffix != null) {
				out = out + suffix;
			}
		}
		return out;
	}

	/**
	 * The colour a chat message's lines should be drawn in, or -1 for their usual one: the first
	 * running plugin that answers (Plugin.chatLineColour). One that throws is logged and skipped -
	 * a broken highlighter must not cost anybody a line of chat.
	 */
	public int chatLineColour(String sender, String message, int type) {
		if (this.idle()) {
			return -1;
		}
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			try {
				int colour = entry.plugin.chatLineColour(sender == null ? "" : sender, message == null ? "" : message, type);
				if (colour >= 0) {
					return colour & 0xFFFFFF;
				}
			} catch (Throwable error) {
				DevLog.log("PLUGIN", entry.name + " threw colouring a chat line", error);
			}
		}
		return -1;
	}

	// ---- Timers / Boss timers: the shared info box row, and the three hooks that feed them.

	private InfoBoxOverlay infoBoxRow;

	/** The one row every plugin's info boxes are drawn in, made the first time it is wanted. */
	private InfoBoxOverlay infoBoxOverlay() {
		if (this.infoBoxRow == null) {
			this.infoBoxRow = new InfoBoxOverlay(this, this.ctx);
			this.infoBoxRow.positionKey = InfoBoxOverlay.POSITION_KEY;
		}
		return this.infoBoxRow;
	}

	/** Every running plugin's boxes, in plugin order and then each plugin's own order. */
	List<InfoBox> visibleInfoBoxes() {
		List<InfoBox> boxes = new ArrayList<InfoBox>();
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (entry.enabled) {
				boxes.addAll(entry.plugin.getInfoBoxes());
			}
		}
		return boxes;
	}

	/** A graphic was put on the local player (Client, the player update's SPOTANIM block). */
	public void onLocalGraphic(int graphic, int delay) {
		if (this.idle()) {
			return;
		}
		this.bus.post(new jagex2.client.plugin.event.GraphicChanged(graphic, delay));
	}

	/** The local player was sent an animation (Client, the player update's ANIM block). */
	public void onLocalAnimation(int animation) {
		if (this.idle()) {
			return;
		}
		this.bus.post(new jagex2.client.plugin.event.AnimationChanged(animation));
	}

	/** An npc left the client's list (Client.getNpcPos), with whether its health bar read 0. */
	public void onNpcDespawned(int npcId, String name, boolean dead, int sceneTileX, int sceneTileZ) {
		this.onNpcDespawned(npcId, name, dead, sceneTileX, sceneTileZ, -1);
	}

	/** The same, saying which npc went: its index in npcs[], its FACE_ENTITY number (API 22). */
	public void onNpcDespawned(int npcId, String name, boolean dead, int sceneTileX, int sceneTileZ, int npcIndex) {
		if (this.idle()) {
			return;
		}
		this.bus.post(new jagex2.client.plugin.event.NpcDespawned(npcId, name, dead, sceneTileX, sceneTileZ,
			npcIndex));
	}

	// ---- Item identification, Item charges and Inventory tags (API 16): drawing on the items in an
	// inventory grid (ItemOverlay), and rows of a plugin's own on an item's right-click menu.

	/** Handed to every item overlay in turn, refilled for each item. See ItemSlot. */
	private final ItemSlot itemSlot = new ItemSlot();

	/**
	 * Whether any running plugin draws on items. The client asks before it does anything else per
	 * item, so a client with none of these plugins on pays one loop over the plugin list per slot.
	 */
	public boolean hasItemOverlays() {
		if (this.idle()) {
			return false;
		}
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (entry.enabled && !entry.plugin.getItemOverlays().isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The client has just drawn an item in an inventory grid, picture and stack number: every
	 * running item overlay that shows on that grid draws on it now, into the same raster and inside
	 * the same clip. Called from Client.drawInterfaceLayer's item loop, per item, per frame the grid
	 * is drawn.
	 *
	 * {@code x, y} are where the picture was drawn, in the raster's coordinates, drag offset and
	 * all; {@code icon} is the picture itself, for the outline and the fill.
	 */
	public void renderItemSlot(int componentId, int slot, int itemId, int quantity, int x, int y, jagex2.graphics.Pix32 icon) {
		if (this.idle() || itemId < 0) {
			return;
		}
		ItemSlot item = this.itemSlot;
		item.set(componentId, slot, itemId, quantity, x, y, icon);
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			List<ItemOverlay> own = entry.plugin.getItemOverlays();
			for (int j = 0; j < own.size(); j++) {
				ItemOverlay overlay = own.get(j);
				try {
					if ((overlay.shownOn() & item.where) == 0) {
						continue;
					}
					this.graphics.reset(jagex2.graphics.Pix2D.width2d, jagex2.graphics.Pix2D.height2d, null, entry.plugin, 0, 0);
					overlay.render(this.graphics, item);
				} catch (Throwable error) {
					DevLog.log("PLUGIN", entry.name + " threw while drawing on an item", error);
					if (++entry.renderErrors >= MAX_RENDER_ERRORS) {
						this.disableFaulty(entry.plugin, "it kept throwing while drawing");
						return;                        // disabling edits the lists being walked
					}
				}
			}
		}
	}

	/**
	 * A setting may have been changed from the sidebar (every edit there runs as a queued task),
	 * so the cached game sidebar is repainted while anything draws on items: a tag's new colour or a
	 * category switched off shows at once, not when the mouse next crosses the inventory.
	 */
	private void itemSettingsMayHaveChanged() {
		if (this.client != null && this.hasItemOverlays()) {
			this.client.redrawSidebar = true;
		}
	}

	/**
	 * The rows the running plugins want on this item's menu, as {option, target} pairs, top first:
	 * an {@link jagex2.client.plugin.event.ItemMenuOpening} is posted and whatever was added to it
	 * is handed back. Asked by the client while it builds the menu over an item.
	 */
	public List<String[]> itemMenuOptions(int componentId, int slot, int itemId, int quantity) {
		if (this.idle() || itemId < 0) {
			return Collections.<String[]>emptyList();
		}
		jagex2.client.plugin.event.ItemMenuOpening event = new jagex2.client.plugin.event.ItemMenuOpening(
			componentId, slot, itemId, quantity, ItemSlot.whereIs(componentId));
		this.bus.post(event);
		return event.rows();
	}

	/** One of those rows was chosen, on this item. */
	public void onItemMenuOption(String option, String target, int componentId, int slot, int itemId, int quantity) {
		this.onItemMenuOption(option, target, componentId, slot, itemId, quantity, -1);
	}

	/**
	 * The rows for an item in the bank grid's {@code cell} (API 24, Bank tags): a layout can show one
	 * slot in two cells, and a faded item that is in no slot at all ({@code slot} -1, quantity 0).
	 */
	public List<String[]> itemMenuOptions(int componentId, int slot, int itemId, int quantity, int cell) {
		if (this.idle() || itemId < 0) {
			return Collections.<String[]>emptyList();
		}
		jagex2.client.plugin.event.ItemMenuOpening event = new jagex2.client.plugin.event.ItemMenuOpening(
			componentId, slot, itemId, quantity, ItemSlot.whereIs(componentId), cell);
		this.bus.post(event);
		return event.rows();
	}

	public void onItemMenuOption(String option, String target, int componentId, int slot, int itemId, int quantity, int cell) {
		if (this.idle()) {
			return;
		}
		this.bus.post(new jagex2.client.plugin.event.ItemMenuOptionClicked(option, target, componentId, slot, itemId,
			quantity, ItemSlot.whereIs(componentId), cell));
	}

	// ---- Bank tags (API 24): the tag tabs down the bank's left side, and a view of its grid.

	/** The running plugin whose tag tabs are on show: the first, in plugin order, that set any. */
	private Plugin bankTabOwner() {
		if (this.idle()) {
			return null;
		}
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (entry.enabled && entry.plugin.getBankTagTabs() != null) {
				return entry.plugin;
			}
		}
		return null;
	}

	/** The tag tabs to draw, top first, or null for none. */
	public List<BankTagTab> bankTagTabs() {
		Plugin owner = this.bankTabOwner();
		return owner == null ? null : owner.getBankTagTabs();
	}

	/** The button above them ("New tag tab"), or null. */
	public BankTagTab bankTagButton() {
		Plugin owner = this.bankTabOwner();
		return owner == null ? null : owner.getBankTagButton();
	}

	/** How many tabs are scrolled off the top. */
	public int bankTagScroll() {
		Plugin owner = this.bankTabOwner();
		return owner == null ? 0 : owner.getBankTagScroll();
	}

	/** The player scrolled the tabs: kept on the owner, which is told. */
	public void setBankTagScroll(int scroll) {
		Plugin owner = this.bankTabOwner();
		if (owner == null || owner.getBankTagScroll() == scroll) {
			return;
		}
		owner.setBankTagScrollFromClient(scroll);
		this.bus.post(jagex2.client.plugin.event.BankTagEvent.scrolled(scroll));
	}

	/** The view of the bank grid a running plugin wants, the first in plugin order, or null. */
	public BankView bankView() {
		if (this.idle()) {
			return null;
		}
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (entry.enabled && entry.plugin.getBankView() != null) {
				return entry.plugin.getBankView();
			}
		}
		return null;
	}

	/**
	 * A tag tab gesture or a layout drag, for the plugins. VIEW_CLOSED takes every plugin's view away
	 * FIRST, so the bank is the server's whatever a plugin does with the news.
	 */
	public void onBankTagEvent(jagex2.client.plugin.event.BankTagEvent event) {
		if (this.idle() || event == null) {
			return;
		}
		if (event.kind == jagex2.client.plugin.event.BankTagEvent.VIEW_CLOSED) {
			for (int i = 0; i < this.entries.size(); i++) {
				Entry entry = this.entries.get(i);
				if (entry.enabled) {
					entry.plugin.dropBankView();
				}
			}
		}
		this.bus.post(event);
	}

	/**
	 * The running plugins' say on one item of a bank search, Component.SEARCH_SHOW or SEARCH_HIDE from
	 * the first that decides, or -1 for "leave it to the name". Asked once per occupied slot per
	 * keystroke, so it is one call per running plugin and nothing when none runs.
	 */
	public int bankSearchMatch(int objId, String search) {
		if (this.idle()) {
			return -1;
		}
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			int says;
			try {
				says = entry.plugin.askBankSearchMatch(objId, search);
			} catch (RuntimeException error) {
				DevLog.log("PLUGIN", entry.name + " threw in bankSearchMatch", error);
				continue;
			}
			if (says == Plugin.SEARCH_SHOW || says == Plugin.SEARCH_HIDE) {
				return says;
			}
		}
		return -1;
	}

	// ---- Virtual levels (API 26): the skills tab's numbers (Plugin.skillTabValue).

	/** Whether any plugin could want a say in the skills tab: one is running. */
	public boolean hasSkillTabHook() {
		return !this.idle();
	}

	/**
	 * A number the skills tab is about to show, passed through every running plugin in turn. Asked
	 * by the client only for the interface on the skills tab, and only when that tab is drawn.
	 */
	public int skillTabValue(int what, int skill, int value) {
		if (this.idle()) {
			return value;
		}
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			try {
				value = entry.plugin.askSkillTabValue(what, skill, value);
			} catch (RuntimeException error) {
				DevLog.log("PLUGIN", entry.name + " threw in skillTabValue", error);
			}
		}
		return value;
	}

	// ---- Attack Styles (API 16): components a running plugin has hidden (Plugin.setHiddenComponents).

	/**
	 * Whether a running plugin has asked for a component not to be drawn or clicked. Asked by the
	 * client for every child of every interface it draws or hit-tests, so it is one check per
	 * plugin and nothing more when no plugin is running.
	 */
	public boolean isComponentHidden(int comId) {
		if (this.idle()) {
			return false;
		}
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (entry.enabled && entry.plugin.hidesComponent(comId)) {
				return true;
			}
		}
		return false;
	}

	// ---- Entity hider (API 20, Markers round): what the running plugins asked not to be drawn.

	private static final EntityHider[] NO_HIDERS = new EntityHider[0];

	/** The running plugins' hiders as of this frame, and whose each one is. */
	private EntityHider[] hiders = NO_HIDERS;
	private Plugin[] hiderOwners = new Plugin[0];

	/**
	 * Collects this frame's hiders; returns whether there are any. Called by the client once a
	 * frame, before it puts anything in the scene, so the per-entity questions below walk a short
	 * array rather than every plugin - they are asked for every player and npc, every frame.
	 */
	public boolean refreshEntityHiders() {
		if (this.idle()) {
			this.hiders = NO_HIDERS;
			return false;
		}
		int n = 0;
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (entry.enabled && entry.plugin.getEntityHider() != null) {
				n++;
			}
		}
		if (n == 0) {
			this.hiders = NO_HIDERS;
			return false;
		}
		EntityHider[] next = new EntityHider[n];
		Plugin[] owners = new Plugin[n];
		n = 0;
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			EntityHider hider = entry.enabled ? entry.plugin.getEntityHider() : null;
			if (hider != null) {
				next[n] = hider;
				owners[n] = entry.plugin;
				n++;
			}
		}
		this.hiders = next;
		this.hiderOwners = owners;
		return true;
	}

	/** Whether a running plugin hides this player (or the words over them, for overhead). */
	public boolean hidesPlayer(String name, boolean self, boolean overhead) {
		EntityHider[] list = this.hiders;
		for (int i = 0; i < list.length; i++) {
			try {
				if (list[i].hidePlayer(name == null ? "" : name, self, overhead)) {
					return true;
				}
			} catch (Throwable error) {
				this.hiderThrew(i, error);
				return false;
			}
		}
		return false;
	}

	/** Whether a running plugin hides this npc (or the words over it, for overhead). */
	public boolean hidesNpc(int npcId, String name, boolean yourPet, boolean someonesPet, boolean overhead) {
		EntityHider[] list = this.hiders;
		for (int i = 0; i < list.length; i++) {
			try {
				if (list[i].hideNpc(npcId, name == null ? "" : name, yourPet, someonesPet, overhead)) {
					return true;
				}
			} catch (Throwable error) {
				this.hiderThrew(i, error);
				return false;
			}
		}
		return false;
	}

	/** Whether a running plugin hides projectiles. */
	public boolean hidesProjectiles() {
		EntityHider[] list = this.hiders;
		for (int i = 0; i < list.length; i++) {
			try {
				if (list[i].hideProjectiles()) {
					return true;
				}
			} catch (Throwable error) {
				this.hiderThrew(i, error);
				return false;
			}
		}
		return false;
	}

	/**
	 * A hider that throws is asked every frame for everyone in view, so it is not given a second
	 * chance the way an overlay is: its plugin is turned off at once and this frame shows everyone,
	 * which is the safe way for "is this hidden" to fail.
	 */
	private void hiderThrew(int index, Throwable error) {
		Plugin owner = index < this.hiderOwners.length ? this.hiderOwners[index] : null;
		this.hiders = NO_HIDERS;
		Entry entry = owner == null ? null : this.entryOf(owner);
		DevLog.log("PLUGIN", (entry == null ? "an entity hider" : entry.name) + " threw", error);
		if (owner != null) {
			this.disableFaulty(owner, "it kept throwing while hiding players and npcs");
		}
	}

	// ---- Key Remapping (API 18): a key answered as another on the input thread, and the chat line.

	/**
	 * The running plugins, as the INPUT thread sees them. remapKey is called from AWT's key
	 * listener, not the game loop, so it cannot walk {@link #entries} while the game thread may be
	 * starting or stopping something; it reads this array, which is replaced whole whenever the
	 * running set changes and never edited in place.
	 */
	private volatile Plugin[] keyPlugins = new Plugin[0];

	private void rebuildKeyPlugins() {
		List<Plugin> running = new ArrayList<Plugin>();
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (entry.enabled) {
				running.add(entry.plugin);
			}
		}
		this.keyPlugins = running.toArray(new Plugin[running.size()]);
	}

	/**
	 * The key the game should see, on the input thread (Client.remapKey, from GameShell's key
	 * listener): each running plugin's Plugin.remapKey in turn, the first that changes it wins.
	 * One that throws is logged and skipped - a broken remapper must not take the keyboard away.
	 */
	public int remapKey(int code, int key, boolean pressed) {
		Plugin[] plugins = this.keyPlugins;
		for (int i = 0; i < plugins.length; i++) {
			Plugin plugin = plugins[i];
			if (!plugin.isRunning()) {
				continue;
			}
			try {
				int mapped = plugin.remapKey(code, key, pressed);
				if (mapped != key) {
					return mapped;
				}
			} catch (Throwable error) {
				DevLog.log("PLUGIN", plugin.getClass().getSimpleName() + " threw remapping a key", error);
			}
		}
		return key;
	}

	/**
	 * What the chatbox's input line shows after the player's name: the typed words and the "*"
	 * cursor, unless a running plugin answers otherwise (Plugin.chatInputText) - Key Remapping's
	 * "Press Enter to Chat...".
	 */
	public String chatInputText(String typed) {
		String plain = (typed == null ? "" : typed) + "*";
		if (this.idle()) {
			return plain;
		}
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			try {
				String shown = entry.plugin.chatInputText(typed == null ? "" : typed);
				if (shown != null) {
					return shown;
				}
			} catch (Throwable error) {
				DevLog.log("PLUGIN", entry.name + " threw drawing the chat line", error);
			}
		}
		return plain;
	}

	// ---- Bank (API 23): the bank search widened by a plugin (Plugin.matchesBankSearch).

	/**
	 * What the bank grid asks about an item its name search leaves out (Component.invSearchMatch),
	 * or null with no plugin running. The answer reads the running set every time it is asked, so
	 * a plugin switched on or off mid-search takes effect on the next rebuild without this being
	 * handed out again. One that throws is logged and counted as no.
	 */
	public jagex2.config.Component.InvSearchMatch bankSearchMatch() {
		if (this.idle()) {
			return null;
		}
		return new jagex2.config.Component.InvSearchMatch() {

			public boolean matches(String search, int objId, long total) {
				return PluginManager.this.matchesBankSearch(search, objId, total);
			}
		};
	}

	boolean matchesBankSearch(String search, int objId, long total) {
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			try {
				if (entry.plugin.matchesBankSearch(search, objId, total)) {
					return true;
				}
			} catch (Throwable error) {
				DevLog.log("PLUGIN", entry.name + " threw matching a bank search", error);
			}
		}
		return false;
	}

	// ---- Friend Notes (API 18): rows on a name in the friends or ignore list, and a plugin's question.

	/**
	 * The rows the running plugins want on this name's menu in the friends or ignore list, top
	 * first: a {@link jagex2.client.plugin.event.FriendMenuOpening} is posted and whatever was added
	 * to it is handed back. Asked by the client while it builds the menu over the name.
	 */
	public List<String> friendMenuOptions(String name, boolean ignoreList) {
		if (this.idle() || name == null || name.length() == 0) {
			return Collections.<String>emptyList();
		}
		jagex2.client.plugin.event.FriendMenuOpening event = new jagex2.client.plugin.event.FriendMenuOpening(name, ignoreList);
		this.bus.post(event);
		return event.rows();
	}

	/**
	 * Enter in the client's input box while it was asking a plugin's question
	 * (Plugin.openTextInput): the line typed goes to the plugin that asked, if it is still running.
	 */
	public void onTextInput(String text) {
		try {
			this.ctx.finishTextInput(text);
		} catch (Throwable error) {
			DevLog.log("PLUGIN", "a plugin's text input threw", error);
		}
	}

	// ---- Chat history, Chat filter, Chat colour (API 18).

	/** True while Chat history is putting a line back (replayChatMessage): no event, no counting. */
	private boolean replayingChat;

	/**
	 * What a message should say in the chatbox, or null to leave it out (Plugin.filterChatMessage),
	 * each running plugin given the answer of the one before. Asked by Client.addMessage. One that
	 * throws is logged and skipped - a broken filter must not cost anybody a line of chat.
	 */
	public String filterChatMessage(String sender, String message, int type) {
		if (this.idle() || message == null) {
			return message;
		}
		int id = this.client == null ? 0 : this.client.lastMessageId + 1;
		String out = message;
		for (int i = 0; i < this.entries.size() && out != null; i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			try {
				out = entry.plugin.filterChatMessage(id, sender == null ? "" : sender, out, type, this.replayingChat);
			} catch (Throwable error) {
				DevLog.log("PLUGIN", entry.name + " threw filtering a chat line", error);
			}
		}
		return out;
	}

	/** The words to show over a player's head, or null for none (Plugin.filterOverheadText). */
	public String filterOverheadText(String sender, String message) {
		if (this.idle() || message == null) {
			return message;
		}
		String out = message;
		for (int i = 0; i < this.entries.size() && out != null; i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			try {
				out = entry.plugin.filterOverheadText(sender == null ? "" : sender, out);
			} catch (Throwable error) {
				DevLog.log("PLUGIN", entry.name + " threw filtering overhead text", error);
			}
		}
		return out;
	}

	/**
	 * The colour one part of a chat line is drawn in, or {@code normal} when no running plugin
	 * answers (Plugin.chatPartColour). Asked by the client for each line as the chatbox is drawn.
	 */
	public int chatPartColour(int type, boolean examine, int part, String sender, int normal) {
		if (this.idle()) {
			return normal;
		}
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			try {
				int colour = entry.plugin.chatPartColour(type, examine, part, sender == null ? "" : sender);
				if (colour >= 0) {
					return colour & 0xFFFFFF;
				}
			} catch (Throwable error) {
				DevLog.log("PLUGIN", entry.name + " threw colouring a chat line", error);
			}
		}
		return normal;
	}

	/**
	 * Puts a message back in the chatbox through the client's own path - wrapped, filtered and
	 * coloured like any other - without posting ChatMessage for it, so nothing notifies, answers
	 * or records it a second time. Chat history's restore after a login.
	 */
	void replayChatMessage(String sender, String message, int type, String channel) {
		this.replayChatMessage(sender, message, type, channel, 0L);
	}

	/** The same, stamped with when it first arrived (Chat timestamps, API 25); 0 for now. */
	void replayChatMessage(String sender, String message, int type, String channel, long time) {
		if (this.client == null || message == null) {
			return;
		}
		boolean was = this.replayingChat;
		this.replayingChat = true;
		try {
			this.client.restoreMessage(sender == null ? "" : sender, message, type, channel, time);
		} finally {
			this.replayingChat = was;
		}
	}

	/** Whether a line being added now is a replay (replayChatMessage). */
	boolean isReplayingChat() {
		return this.replayingChat;
	}

	/**
	 * The rows the running plugins want on the menu over a chat line (tab -1) or a chat button
	 * (tab 0-5): a {@link jagex2.client.plugin.event.ChatMenuOpening} is posted and whatever was
	 * added to it is handed back, top first. Asked by the client while it builds the menu.
	 */
	public List<String> chatMenuOptions(int tab, int messageId, int type, String sender, String text) {
		if (this.idle()) {
			return Collections.<String>emptyList();
		}
		jagex2.client.plugin.event.ChatMenuOpening event = new jagex2.client.plugin.event.ChatMenuOpening(
			tab, messageId, type, sender, text);
		this.bus.post(event);
		return event.options();
	}

	/** One of those rows was chosen. */
	public void onChatMenuOption(String option, int tab, int messageId, int type, String sender, String text) {
		if (this.idle()) {
			return;
		}
		this.bus.post(new jagex2.client.plugin.event.ChatMenuOptionClicked(option, tab, messageId, type, sender, text));
	}

	// ------------------------------------------------------------------ batch A (API 25)

	/**
	 * What goes in front of a chat message that arrived at {@code millis}, or null: the first running
	 * plugin that answers (Plugin.chatTimestamp). One that throws is logged and skipped.
	 */
	public String chatTimestamp(long millis) {
		if (this.idle()) {
			return null;
		}
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			try {
				String stamp = entry.plugin.askChatTimestamp(millis);
				if (stamp != null && stamp.length() > 0) {
					return stamp;
				}
			} catch (Throwable error) {
				DevLog.log("PLUGIN", entry.name + " threw stamping a chat line", error);
			}
		}
		return null;
	}

	/** The colour of the stamp: that same plugin's (Plugin.chatTimestampColour), or -1. */
	public int chatTimestampColour() {
		if (this.idle()) {
			return -1;
		}
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			try {
				String stamp = entry.plugin.askChatTimestamp(1L);
				if (stamp != null && stamp.length() > 0) {
					int colour = entry.plugin.askChatTimestampColour();
					return colour < 0 ? -1 : colour & 0xFFFFFF;
				}
			} catch (Throwable error) {
				DevLog.log("PLUGIN", entry.name + " threw colouring a chat timestamp", error);
			}
		}
		return -1;
	}

	/** What the stamps looked like last frame: two sample times' stamps and the colour. */
	private String chatStampsSeen = "";

	/**
	 * Once a frame: when what a stamp looks like has changed - a plugin started or stopped, another
	 * format, another colour - every message is wrapped again for its new width and the chatbox drawn
	 * again. Two sample times, an hour and a minute apart in the morning and the afternoon, so a
	 * format that leaves the minutes or the hour out still shows a change of the other.
	 */
	private void watchChatTimestamps() {
		if (this.client == null) {
			return;
		}
		String now = this.chatTimestamp(1000L * (9 * 3600 + 8 * 60 + 7)) + "|" + this.chatTimestamp(1000L * (22 * 3600 + 51 * 60 + 33))
			+ "|" + this.chatTimestampColour();
		if (!now.equals(this.chatStampsSeen)) {
			this.chatStampsSeen = now;
			this.client.rewrapMessages();
		}
	}

	/** The Report button's words from the first running plugin that has some, or null (Plugin.reportButtonText). */
	public String reportButtonText() {
		if (this.idle()) {
			return null;
		}
		for (int i = 0; i < this.entries.size(); i++) {
			Entry entry = this.entries.get(i);
			if (!entry.enabled) {
				continue;
			}
			try {
				String text = entry.plugin.askReportButtonText();
				if (text != null && text.length() > 0) {
					return text;
				}
			} catch (Throwable error) {
				DevLog.log("PLUGIN", entry.name + " threw labelling the Report button", error);
			}
		}
		return null;
	}

	/**
	 * The rows the running plugins want on the menu at a point of the side panel (Quest list, API
	 * 28): a {@link jagex2.client.plugin.event.SidebarMenuOpening} is posted and whatever was added
	 * to it is handed back, top first. Asked by the client while it builds the menu.
	 */
	public List<String> sidebarMenuOptions(int interfaceId, int x, int y) {
		if (this.idle()) {
			return Collections.<String>emptyList();
		}
		jagex2.client.plugin.event.SidebarMenuOpening event = new jagex2.client.plugin.event.SidebarMenuOpening(
			interfaceId, x, y);
		this.bus.post(event);
		return event.options();
	}

	/** One of those rows was chosen. */
	public void onSidebarMenuOption(String option, int interfaceId, int x, int y) {
		if (this.idle()) {
			return;
		}
		this.bus.post(new jagex2.client.plugin.event.SidebarMenuOptionClicked(option, interfaceId, x, y));
	}
}
