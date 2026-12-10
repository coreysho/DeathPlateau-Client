package jagex2.client.plugin.hub;

import java.io.IOException;
import jagex2.client.DevLog;
import jagex2.client.plugin.PluginManager;

/**
 * The plugin hub: what is on offer, what is installed, and installing it.
 *
 * Sits between the panel and {@link HubClient}, and owns the one thing neither of them can do
 * alone - the ORDER an install has to happen in:
 *
 *   1. stop the plugins from that jar and close its class loader, on the game thread. A loaded
 *      jar is an open file, and on Windows an open file cannot be replaced.
 *   2. download, verify and move the new jar into place, on a background thread. The game keeps
 *      running; only the plugins from that one jar are off, for as long as the download takes.
 *   3. rescan the plugins folder, on the game thread. Whatever was enabled comes back enabled,
 *      because the enabled state is saved per plugin and was never cleared.
 *
 * Every step that can fail leaves the previous state working: the download lands in a temp file,
 * and a plugin whose install failed is simply not there when the folder is rescanned.
 *
 * NETWORK WORK RUNS ON A THREAD OF ITS OWN. The game thread must never wait on a download, and
 * neither must the event dispatch thread. The callback comes back on that background thread -
 * the panel bounces it onto the EDT itself.
 */
public final class Hub {

	/** Where the index is read from, overridable for anyone running their own. */
	private static final String DEFAULT_INDEX =
		"https://raw.githubusercontent.com/coreysho/DeathPlateau-Plugins/main/index.json";

	private final PluginManager manager;
	private final HubState state;
	private final String indexUrl;

	private volatile HubIndex index;
	private volatile long indexRead;
	private volatile boolean busy;

	/** Ids whose sync download failed: the index may be fixed by the next try, so it is read again. */
	private final java.util.Set<String> failedDownloads = new java.util.HashSet<String>();

	/** How long settings sync trusts the index it has before reading it again. */
	private static final long INDEX_FRESH_MILLIS = 10L * 60L * 1000L;

	/** Told when something finishes. error is null on success, or a sentence to show the player. */
	public interface Callback {

		void onFinished(String error);
	}

	public Hub(PluginManager manager) {
		this.manager = manager;
		this.state = new HubState(manager.getPluginDirectory());
		String configured = System.getProperty("lostcity.pluginindex",
			System.getenv().getOrDefault("LOSTCITY_PLUGININDEX", DEFAULT_INDEX));
		this.indexUrl = configured == null || configured.trim().length() == 0 ? DEFAULT_INDEX : configured.trim();
	}

	public String getIndexUrl() {
		return this.indexUrl;
	}

	/** The last index fetched, or null if none has been. */
	public HubIndex getIndex() {
		return this.index;
	}

	/** True while a fetch or an install is running, so the panel can say so and not start another. */
	public boolean isBusy() {
		return this.busy;
	}

	/** The version installed for an entry, or null when it is not installed. */
	public String installedVersion(HubEntry entry) {
		return entry == null ? null : this.state.installedVersion(this.manager.getPluginDirectory(), entry.id);
	}

	public boolean isInstalled(HubEntry entry) {
		return this.installedVersion(entry) != null;
	}

	/**
	 * Whether the index offers a different version to the one installed. Versions are compared as
	 * text, not ordered: an index that moves a plugin backwards is offering that, and "different"
	 * is the honest word for it.
	 */
	public boolean hasUpdate(HubEntry entry) {
		String installed = this.installedVersion(entry);
		return installed != null && !installed.equals(entry.version);
	}

	// ------------------------------------------------------------------ actions

	/** Fetches the index in the background. */
	public void refresh(final Callback callback) {
		this.run("refresh", callback, new Job() {

			public void run() throws IOException {
				Hub.this.index = HubClient.fetchIndex(Hub.this.indexUrl);
				Hub.this.indexRead = System.currentTimeMillis();
				DevLog.log("HUB", Hub.this.index.getEntries().size() + " plugins offered by " + Hub.this.indexUrl);
			}
		});
	}

	/** Installs or updates one plugin, then rescans the plugins folder. */
	public void install(final HubEntry entry, final HubClient.Progress progress, final Callback callback) {
		if (entry == null) {
			return;
		}
		this.run("install " + entry.id, callback, new Job() {

			public void run() throws IOException {
				Hub.this.release(entry.fileName());
				HubClient.install(entry, Hub.this.manager.getPluginDirectory(), Hub.this.state, progress);
				Hub.this.reload();
			}
		});
	}

	/** Removes one plugin's jar, then rescans. */
	public void remove(final HubEntry entry, final Callback callback) {
		if (entry == null) {
			return;
		}
		this.run("remove " + entry.id, callback, new Job() {

			public void run() throws IOException {
				Hub.this.release(entry.fileName());
				HubClient.remove(entry.id, Hub.this.manager.getPluginDirectory(), Hub.this.state);
				Hub.this.reload();
			}
		});
	}

	/** The ids the hub installed here whose jars are still there. Hand-dropped jars are not in it. */
	public java.util.Set<String> installedIds() {
		return this.state.installedIds(this.manager.getPluginDirectory());
	}

	/**
	 * Settings sync's half: installs and removes plugins to match the player's other computers,
	 * then rescans once. Runs on the CALLER's thread - the sync's own, never the game's - and
	 * returns the ids installed afterwards, or null when nothing could be done this time (the hub
	 * is busy with the player's own install, or the index cannot be read).
	 *
	 * AN ID IS ALL THE CLOUD CAN SAY. What is downloaded, from where, and the checksum it has to
	 * match all come from the index this client reads, exactly as if the player had pressed
	 * Install - so settings sync can only ever put on a computer what the hub offers it. An id the
	 * index does not offer, or whose download fails its checksum, is left out and tried again at
	 * the next sync.
	 */
	public java.util.Set<String> syncTo(java.util.Set<String> install, java.util.Set<String> remove) {
		synchronized (this) {
			if (this.busy) {
				return null;
			}
			this.busy = true;
		}
		try {
			boolean changed = false;
			if (!install.isEmpty()) {
				HubIndex offered = this.index;
				boolean retrying = false;
				for (String id : install) {
					retrying |= this.failedDownloads.contains(id);
				}
				if (offered == null || retrying || !offersAll(offered, install)
					|| System.currentTimeMillis() - this.indexRead > INDEX_FRESH_MILLIS) {
					offered = HubClient.fetchIndex(this.indexUrl);
					this.index = offered;
					this.indexRead = System.currentTimeMillis();
				}
				for (String id : install) {
					HubEntry entry = HubEntry.isSafeId(id) ? offered.byId(id) : null;
					if (entry == null || !entry.isUsable()) {
						DevLog.log("HUB", "sync: " + id + " is not offered by " + this.indexUrl);
						continue;
					}
					// What the hub page would not offer, sync does not install either: a build this
					// client cannot run (it installs once the client is updated), a plugin with no
					// phone build on a phone, or a plugin a built-in has replaced.
					if (entry.needsNewerClient() || entry.notOnPhones() || PluginManager.replacedByBuiltIn(id) != null) {
						DevLog.log("HUB", "sync: " + id + " is not one this client can install");
						continue;
					}
					try {
						this.release(entry.fileName());
						HubClient.install(entry, this.manager.getPluginDirectory(), this.state, null);
						this.failedDownloads.remove(id);
						changed = true;
					} catch (IOException failure) {
						this.failedDownloads.add(id);
						DevLog.log("HUB", "sync: install " + id + " failed: " + failure.getMessage());
					}
				}
			}
			for (String id : remove) {
				if (!HubEntry.isSafeId(id) || this.state.installedVersion(this.manager.getPluginDirectory(), id) == null) {
					continue;
				}
				try {
					this.release(id + ".jar");
					HubClient.remove(id, this.manager.getPluginDirectory(), this.state);
					changed = true;
				} catch (IOException failure) {
					DevLog.log("HUB", "sync: remove " + id + " failed: " + failure.getMessage());
				}
			}
			if (changed) {
				this.reload();
			}
			return this.installedIds();
		} catch (Throwable failure) {
			DevLog.log("HUB", "sync: " + failure);
			return null;
		} finally {
			this.busy = false;
		}
	}

	private static boolean offersAll(HubIndex index, java.util.Set<String> ids) {
		for (String id : ids) {
			if (index.byId(id) == null) {
				return false;
			}
		}
		return true;
	}

	// ------------------------------------------------------------------ running the work

	private interface Job {

		void run() throws IOException;
	}

	/**
	 * Runs a job on a thread of its own and reports what happened.
	 *
	 * One at a time: the panel's buttons go quiet while something is running, and this refuses a
	 * second job anyway, because two installs racing for the same folder is not worth reasoning
	 * about.
	 */
	private void run(final String what, final Callback callback, final Job job) {
		// Checked and set together: settings sync (syncTo) takes the same flag from its own thread.
		boolean refused;
		synchronized (this) {
			refused = this.busy;
			this.busy = true;
		}
		if (refused) {
			if (callback != null) {
				callback.onFinished("Something else is still running.");
			}
			return;
		}
		Thread thread = new Thread(new Runnable() {

			public void run() {
				String error = null;
				try {
					job.run();
				} catch (IOException failure) {
					error = failure.getMessage() == null ? failure.toString() : failure.getMessage();
					DevLog.log("HUB", what + " failed: " + error);
				} catch (Throwable failure) {
					// A bug in here must not take the client's other threads with it, and the
					// player gets told rather than watching a button do nothing forever.
					error = "something went wrong: " + failure;
					DevLog.log("HUB", what + " threw: " + failure);
				} finally {
					Hub.this.busy = false;
				}
				if (callback != null) {
					callback.onFinished(error);
				}
			}
		}, "plugin-hub");
		thread.setDaemon(true);                 // never holds the client open at exit
		thread.start();
	}

	/** Stops and closes a jar on the game thread, and waits for it to have happened. */
	private void release(final String fileName) throws IOException {
		this.onClientThread(new Runnable() {

			public void run() {
				Hub.this.manager.releaseJar(fileName);
			}
		});
	}

	/** Rescans the plugins folder on the game thread, and waits for it to have happened. */
	private void reload() throws IOException {
		this.onClientThread(new Runnable() {

			public void run() {
				Hub.this.manager.reload();
			}
		});
	}

	/**
	 * Queues work for the game thread and waits for it to run.
	 *
	 * The waiting is the point: the download must not start until the old jar is closed, and the
	 * rescan must have happened before the panel is told the install is done. The timeout is
	 * there because this is a background thread waiting on the game loop, and a game loop that
	 * has stopped - a client shutting down - must not leave this thread waiting forever.
	 */
	private void onClientThread(final Runnable task) throws IOException {
		final Object lock = new Object();
		final boolean[] done = new boolean[1];
		this.manager.invokeOnClientThread(new Runnable() {

			public void run() {
				try {
					task.run();
				} finally {
					synchronized (lock) {
						done[0] = true;
						lock.notifyAll();
					}
				}
			}
		});
		synchronized (lock) {
			long deadline = System.currentTimeMillis() + 10000;
			while (!done[0]) {
				long remaining = deadline - System.currentTimeMillis();
				if (remaining <= 0) {
					throw new IOException("the game did not respond - is the client still running?");
				}
				try {
					lock.wait(remaining);
				} catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
					throw new IOException("interrupted");
				}
			}
		}
	}
}
