package jagex2.client.plugin.builtin;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.ConfigList;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.KeyPressed;
import jagex2.client.plugin.event.LootReceived;

/**
 * RuneLite's Screenshot plugin: a picture of the game, saved by itself, at the moments worth one -
 * a level up, a quest done, a casket or a Barrows chest opened, a pet, a boss kill and its count, a
 * valuable drop, a death, a player killed, a duel won, a new collection log item - and on a key.
 *
 * WHAT TRIGGERS IT, AND WHEN IT FIRES, is ScreenshotRules, which has no client under it. This class
 * is the settings, the capture and the file.
 *
 * WHERE THEY GO: screenshots/&lt;display name&gt;/&lt;folder&gt;/ in the client's own folder, as
 * RuneLite lays its folder out, named as RuneLite names them - "Woodcutting(60)
 * 2026-11-28_14-03-22.png". The camera button keeps saving loose in screenshots/ as it always has.
 *
 * NOTHING SLOW ON THE GAME THREAD. The client copies the finished frame (PluginContext.captureFrame)
 * and that copy is all the game loop pays for; the PNG is encoded and written by a thread of this
 * plugin's own, and what it did is reported back to the chatbox on the next tick.
 */
@PluginDescriptor(
	name = "Screenshot",
	description = "Saves a picture of the game on level ups, quests, rewards, pets, boss kills, drops and deaths",
	key = "screenshot",
	enabledByDefault = false,
	apiLevel = 15
)
public final class ScreenshotPlugin extends Plugin implements ScreenshotRules.Switches {

	@ConfigItem(keyName = "includeFrame", name = "Include client frame",
		description = "Put the title bar and the sidebar in the picture too.")
	public boolean includeFrame = false;

	@ConfigItem(keyName = "notifyWhenTaken", name = "Notify when taken",
		description = "Say so in the chatbox.")
	public boolean notifyWhenTaken = true;

	@ConfigItem(keyName = "hotkey", name = "Hotkey",
		description = "A character, or F1 to F12.")
	public String hotkey = "";

	@ConfigItem(keyName = "screenshotLevels", name = "Screenshot levels",
		description = "When you gain a level.")
	public boolean screenshotLevels = true;

	@ConfigItem(keyName = "screenshotQuests", name = "Screenshot quests",
		description = "When you finish a quest.")
	public boolean screenshotQuests = true;

	@ConfigItem(keyName = "screenshotRewards", name = "Screenshot rewards",
		description = "Clue scroll caskets and Barrows chests.")
	public boolean screenshotRewards = true;

	@ConfigItem(keyName = "screenshotPet", name = "Screenshot pet",
		description = "When you get a pet.")
	public boolean screenshotPet = true;

	@ConfigItem(keyName = "screenshotBossKills", name = "Screenshot boss kills",
		description = "When a boss kill count goes up.")
	public boolean screenshotBossKills = true;

	@ConfigItem(keyName = "screenshotCollectionLogEntries", name = "Screenshot collection log entries",
		description = "When an item is added to your collection log.")
	public boolean screenshotCollectionLogEntries = true;

	@ConfigItem(keyName = "screenshotValuableDrop", name = "Screenshot valuable drops",
		description = "Drops worth at least the threshold below.")
	public boolean screenshotValuableDrop = false;

	@ConfigItem(keyName = "valuableDropThreshold", name = "Valuable threshold",
		description = "In coins, at the item's shop value.")
	public int valuableDropThreshold = 100000;

	@ConfigItem(keyName = "screenshotPlayerDeath", name = "Screenshot deaths",
		description = "When you die.")
	public boolean screenshotPlayerDeath = false;

	@ConfigItem(keyName = "screenshotKills", name = "Screenshot PvP kills",
		description = "When you defeat another player.")
	public boolean screenshotKills = false;

	@ConfigItem(keyName = "screenshotDuels", name = "Screenshot duels",
		description = "When you win a duel.")
	public boolean screenshotDuels = false;

	/** How many of this session's screenshots the settings page lists. */
	static final int RECENT = 5;

	/** What the rules decided; rebuilt at every start so nothing waits across a toggle. */
	private ScreenshotRules rules;

	/** Encodes and writes, one picture at a time, off the game thread. */
	private ExecutorService writer;

	/** What the writer did, for the game thread to say: "" is a failure, a path a success. */
	private final ConcurrentLinkedQueue<String[]> written = new ConcurrentLinkedQueue<String[]>();

	/** This session's screenshots, newest first: folder and name. Game thread only. */
	private final List<String[]> recent = new ArrayList<String[]>();

	/** How a folder is opened. Swapped by the test, which has no desktop to open one on. */
	static FolderOpener opener = new FolderOpener() {

		public void open(final File dir) {
			Thread t = new Thread(new Runnable() {

				public void run() {
					try {
						if (!dir.isDirectory()) {
							dir.mkdirs();
						}
						java.awt.Desktop.getDesktop().open(dir);
					} catch (Throwable error) {
						jagex2.client.DevLog.log("SHOT", "could not open " + dir + ": " + error);
					}
				}
			}, "screenshot-folder");
			t.setDaemon(true);
			t.start();
		}
	};

	interface FolderOpener {

		void open(File dir);
	}

	@Override
	protected void startUp() {
		this.rules = new ScreenshotRules(this);
		this.writer = Executors.newSingleThreadExecutor(new ThreadFactory() {

			public Thread newThread(Runnable r) {
				Thread t = new Thread(r, "screenshot-writer");
				t.setDaemon(true);
				t.setPriority(Thread.MIN_PRIORITY);
				return t;
			}
		});
		this.addConfigList("Screenshots", new ConfigList() {

			public int size() {
				return 1 + ScreenshotPlugin.this.recent.size();
			}

			public String label(int index) {
				if (index == 0) {
					return "Screenshots folder";
				}
				String[] shot = ScreenshotPlugin.this.recentAt(index - 1);
				return shot == null ? "" : shot[1];
			}

			public String detail(int index) {
				if (index == 0) {
					String account = ScreenshotPlugin.this.account();
					return account == null ? "Your pictures are kept in a folder named after you."
						: "screenshots/" + account;
				}
				String[] shot = ScreenshotPlugin.this.recentAt(index - 1);
				return shot == null || shot[0].length() == 0 ? "" : shot[0];
			}

			public String action(int index) {
				return index == 0 ? "Open" : null;
			}

			public void onAction(int index) {
				if (index == 0) {
					ScreenshotPlugin.this.openFolder();
				}
			}

			public boolean removable(int index) {
				return false;
			}
		});
	}

	@Override
	protected void shutDown() {
		if (this.writer != null) {
			// What is already being written finishes; nothing new is started.
			this.writer.shutdown();
			this.writer = null;
		}
		this.rules = null;
		this.written.clear();
	}

	private String[] recentAt(int i) {
		return i >= 0 && i < this.recent.size() ? this.recent.get(i) : null;
	}

	// ------------------------------------------------------------------ the settings, as the rules ask

	public boolean on(int kind) {
		switch (kind) {
			case ScreenshotRules.LEVEL:
				return this.screenshotLevels;
			case ScreenshotRules.QUEST:
				return this.screenshotQuests;
			case ScreenshotRules.REWARD:
				return this.screenshotRewards;
			case ScreenshotRules.PET:
				return this.screenshotPet;
			case ScreenshotRules.BOSS:
				return this.screenshotBossKills;
			case ScreenshotRules.VALUABLE:
				return this.screenshotValuableDrop;
			case ScreenshotRules.DEATH:
				return this.screenshotPlayerDeath;
			case ScreenshotRules.PVP:
				return this.screenshotKills;
			case ScreenshotRules.DUEL:
				return this.screenshotDuels;
			case ScreenshotRules.COLLECTION:
				return this.screenshotCollectionLogEntries;
			default:
				return true;
		}
	}

	public int valuableThreshold() {
		return this.valuableDropThreshold;
	}

	// ------------------------------------------------------------------ events

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (this.rules != null) {
			this.rules.chat(event.message, event.type);
		}
	}

	@Subscribe
	public void onLootReceived(LootReceived event) {
		if (this.rules != null) {
			this.rules.loot(event, this.game);
		}
	}

	@Subscribe
	public void onKeyPressed(KeyPressed event) {
		if (this.rules != null && Hotkey.pressed(this.hotkey, event.key)) {
			event.consume();
			this.rules.manual();
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (this.rules != null && !event.isLoggedIn()) {
			this.rules.reset();
		}
	}

	@Subscribe
	public void onClientTick(ClientTick tick) {
		String[] done;
		while ((done = this.written.poll()) != null) {
			this.report(done);
		}
		if (this.rules == null || this.ctx == null || !this.ctx.isLoggedIn()) {
			return;
		}
		List<ScreenshotRules.Shot> due = this.rules.tick(this.game);
		for (int i = 0; i < due.size(); i++) {
			this.take(due.get(i));
		}
	}

	/** The game, as the rules ask about it. */
	private final ScreenshotRules.Game game = new ScreenshotRules.Game() {

		public int viewportInterface() {
			return ScreenshotPlugin.this.ctx.getOpenInterfaceId();
		}

		public int chatInterface() {
			return ScreenshotPlugin.this.ctx.getChatInterfaceId();
		}

		public int baseLevel(int stat) {
			return ScreenshotPlugin.this.ctx.getBaseLevel(stat);
		}

		public String interfaceText(int comId) {
			return ScreenshotPlugin.this.ctx.getInterfaceText(comId);
		}

		public String objName(int objId) {
			return ScreenshotPlugin.this.ctx.getObjName(objId);
		}

		public long objValue(int objId) {
			return ScreenshotPlugin.this.ctx.getObjValue(objId);
		}
	};

	// ------------------------------------------------------------------ taking one

	/** The account's folder name, or null while nobody is logged in. */
	String account() {
		return this.ctx == null || !this.ctx.isLoggedIn() ? null
			: ScreenshotRules.accountFolder(this.ctx.getPlayerName());
	}

	/** Asks for the next frame and hands it to the writer when it comes. Game thread. */
	void take(final ScreenshotRules.Shot shot) {
		final String account = this.account();
		final ExecutorService out = this.writer;
		if (account == null || out == null) {
			return;
		}
		final File root = this.ctx.getScreenshotDirectory();
		final Date when = new Date();
		this.ctx.captureFrame(this.includeFrame, new java.util.function.Consumer<BufferedImage>() {

			public void accept(final BufferedImage image) {
				if (image == null) {
					return;
				}
				try {
					out.execute(new Runnable() {

						public void run() {
							ScreenshotPlugin.this.written.add(write(image, root, account, shot, when));
						}
					});
				} catch (java.util.concurrent.RejectedExecutionException stopped) {
					// Turned off between the ask and the frame: the picture goes with the plugin.
				}
			}
		});
	}

	/**
	 * Writes one picture. On the writer's thread; never throws. Returns {folder, name, file name}
	 * for a picture saved, or {folder, name, ""} for one that could not be.
	 */
	static String[] write(BufferedImage image, File root, String account, ScreenshotRules.Shot shot, Date when) {
		String base = ScreenshotRules.fileName(shot.name, when);
		try {
			File dir = new File(root, account);
			if (shot.folder.length() > 0) {
				dir = new File(dir, shot.folder);
			}
			if (!dir.isDirectory() && !dir.mkdirs()) {
				return new String[] { shot.folder, shot.name, "" };
			}
			File file = new File(dir, base + ".png");
			// Two of the same in one second - a boss kill and its drop - are two files, not one.
			for (int n = 2; file.exists() && n < 100; n++) {
				file = new File(dir, base + " (" + n + ").png");
			}
			if (!javax.imageio.ImageIO.write(image, "png", file)) {
				return new String[] { shot.folder, shot.name, "" };
			}
			return new String[] { shot.folder, shot.name, file.getName() };
		} catch (Throwable error) {
			jagex2.client.DevLog.log("SHOT", "screenshot failed: " + error);
			return new String[] { shot.folder, shot.name, "" };
		}
	}

	/** Back on the game thread: the page's list, and the line in the chatbox. */
	private void report(String[] done) {
		if (done[2].length() == 0) {
			if (this.ctx != null) {
				this.ctx.addChatMessage("A screenshot could not be saved.");
			}
			return;
		}
		this.recent.add(0, new String[] { done[0], done[2].substring(0, done[2].length() - ".png".length()) });
		while (this.recent.size() > RECENT) {
			this.recent.remove(this.recent.size() - 1);
		}
		if (this.notifyWhenTaken && this.ctx != null) {
			this.ctx.notify("A screenshot was saved to " + (done[0].length() > 0 ? done[0] + "/" : "") + done[2]);
		}
	}

	/** The player's folder, or the screenshots folder itself before anyone has logged in. */
	void openFolder() {
		if (this.ctx == null) {
			return;
		}
		File dir = this.ctx.getScreenshotDirectory();
		String account = this.account();
		opener.open(account == null ? dir : new File(dir, account));
	}
}
