package jagex2.client.plugin.builtin;

import java.util.TreeSet;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.FriendMenuOpening;
import jagex2.client.plugin.event.PlayerMenuOptionClicked;

/**
 * How full the friends and ignore lists are, on their titles - "Friends - W1 (12/200)" and
 * "Ignores - W1 (3/100)" - and a say over friends' login messages. RuneLite's Friend List.
 *
 * WHAT IS RUNELITE'S. The two titles, word for word, with the world and the count against the
 * limit, left alone while a list is still loading and put back when the plugin stops; "Show world on
 * login" (off by default), which adds " (World 3)" to "Zezima has logged in."; and "Hide
 * notifications" / "Show notifications" on a friend's right-click menu, which stops (or starts again)
 * that friend's "has logged in." and "has logged out." lines, and says so in the chatbox. Hidden
 * friends are remembered across logins and for every account on this computer, as RuneLite's config
 * remembers them.
 *
 * THE LIMITS ARE THIS SERVER'S, NOT OLD SCHOOL'S. RuneLite writes 400 and 200 friends, 400 and 100
 * ignores; Engine-TS (FriendServerRepository.addFriend and addIgnore) allows 200 friends for a member
 * and 100 for anyone else, and 100 ignored names for everybody. The plugin asks the client for them
 * (ctx.getFriendListLimit, getIgnoreListLimit), whose "list is full" messages read the same numbers,
 * so a full list says 200/200 at the moment the game refuses the 201st.
 *
 * THE TITLES are friends:com_1 and ignore:com_1 (DeathPlateau-Content pack/interface.pack 5067 and
 * 5717): plain text labels, which a plugin may retitle (Plugin.setComponentText, API 25) where it
 * could not relabel a button. The client still writes the friends title's own "Friends List - World
 * 1" underneath, and that is what comes back when the plugin stops.
 */
@PluginDescriptor(
	name = "Friend list",
	description = "Add extra information to the friend and ignore lists",
	key = "friend-list",
	apiLevel = 25
)
public final class FriendListPlugin extends Plugin {

	/** friends:com_1 - "Friends List - World 1" (pack/interface.pack:4488). */
	static final int FRIENDS_TITLE = 5067;
	/** ignore:com_1 - "Ignore List" (pack/interface.pack:5052). */
	static final int IGNORE_TITLE = 5717;

	static final String HIDE_NOTIFICATIONS = "Hide notifications";
	static final String SHOW_NOTIFICATIONS = "Show notifications";

	/** Client.java's UPDATE_FRIENDLIST lines, type 5: "<name> has logged in." / "... out." */
	static final String LOGGED_IN = " has logged in.";
	static final String LOGGED_OUT = " has logged out.";
	static final int LOGIN_NOTIFICATION = 5;

	/** The file the hidden friends are kept in, one name key a line. */
	static final String HIDDEN_FILE = "hidden-notifications.txt";

	@ConfigItem(keyName = "showWorldOnLogin", name = "Show world on login",
		description = "Shows world number on friend login notifications.")
	public boolean showWorldOnLogin = false;

	/** Name keys (FriendNotesPlugin.key) whose login lines are hidden. Sorted, so the file is stable. */
	final TreeSet<String> hidden = new TreeSet<String>();

	/** What the titles were last set to, so the cached sidebar is repainted only when they change. */
	private String friendsShown;
	private String ignoreShown;

	@Override
	protected void startUp() {
		this.hidden.clear();
		this.hidden.addAll(load(this.readData(HIDDEN_FILE)));
		this.friendsShown = null;
		this.ignoreShown = null;
	}

	@Override
	protected void shutDown() {
		// The manager takes the titles off; the sidebar is cached, so it is painted once more without them.
		if (this.ctx != null && (this.friendsShown != null || this.ignoreShown != null)) {
			this.ctx.requestSidebarRedraw();
		}
		this.friendsShown = null;
		this.ignoreShown = null;
	}

	// ------------------------------------------------------------------ the titles

	/** RuneLite's "Friends - W301 (12/200)", or null while the list is loading. */
	static String friendsTitle(int world, int count, int limit) {
		return count < 0 ? null : "Friends - W" + world + " (" + count + "/" + limit + ")";
	}

	/** RuneLite's "Ignores - W301 (3/400)", or null while the list is loading. */
	static String ignoreTitle(int world, int count, int limit) {
		return count < 0 ? null : "Ignores - W" + world + " (" + count + "/" + limit + ")";
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		String friends = null;
		String ignore = null;
		if (this.ctx.isLoggedIn()) {
			int world = this.ctx.getWorld();
			friends = friendsTitle(world, this.ctx.getFriendCount(), this.ctx.getFriendListLimit());
			ignore = ignoreTitle(world, this.ctx.getIgnoreCount(), this.ctx.getIgnoreListLimit());
		}
		boolean changed = !same(friends, this.friendsShown) || !same(ignore, this.ignoreShown);
		this.setComponentText(FRIENDS_TITLE, friends);
		this.setComponentText(IGNORE_TITLE, ignore);
		this.friendsShown = friends;
		this.ignoreShown = ignore;
		if (changed) {
			this.ctx.requestSidebarRedraw();
		}
	}

	private static boolean same(String a, String b) {
		return a == null ? b == null : a.equals(b);
	}

	// ------------------------------------------------------------------ login notifications

	/** Whose login line this is, or null for any other line. */
	static String loginName(String message) {
		if (message == null) {
			return null;
		}
		if (message.endsWith(LOGGED_IN)) {
			return message.substring(0, message.length() - LOGGED_IN.length());
		}
		if (message.endsWith(LOGGED_OUT)) {
			return message.substring(0, message.length() - LOGGED_OUT.length());
		}
		return null;
	}

	boolean isHidden(String name) {
		return this.hidden.contains(FriendNotesPlugin.key(name));
	}

	@Override
	protected String filterChatMessage(int id, String sender, String message, int type, boolean restored) {
		if (type != LOGIN_NOTIFICATION || message == null) {
			return message;
		}
		String name = loginName(message);
		if (name == null) {
			return message;
		}
		if (this.isHidden(name)) {
			return null;
		}
		if (this.showWorldOnLogin && message.endsWith(LOGGED_IN)) {
			// the client sets the friend's world before it writes the line, so this is the new one
			int world = this.ctx == null ? -1 : this.ctx.getFriendWorld(name);
			if (world > 0) {
				return message + " (World " + world + ")";
			}
		}
		return message;
	}

	// ------------------------------------------------------------------ the menu

	/** "Hide notifications" on a friend whose lines show, "Show notifications" on one hidden. Friends only. */
	@Subscribe
	public void onFriendMenuOpening(FriendMenuOpening event) {
		if (event.ignoreList) {
			return;
		}
		event.add(this.isHidden(event.name) ? SHOW_NOTIFICATIONS : HIDE_NOTIFICATIONS);
	}

	@Subscribe
	public void onPlayerMenuOptionClicked(PlayerMenuOptionClicked event) {
		boolean hide = HIDE_NOTIFICATIONS.equals(event.option);
		if (!hide && !SHOW_NOTIFICATIONS.equals(event.option)) {
			return;                                      // another plugin's row
		}
		this.setHidden(event.playerName, hide);
		if (this.ctx != null) {
			this.ctx.addChatMessage("Login notifications for " + event.playerName + " are now " + (hide ? "hidden." : "shown."));
		}
	}

	void setHidden(String name, boolean hide) {
		String key = FriendNotesPlugin.key(name);
		if (key.length() == 0) {
			return;
		}
		boolean changed = hide ? this.hidden.add(key) : this.hidden.remove(key);
		if (changed) {
			this.writeData(HIDDEN_FILE, save(this.hidden));
		}
	}

	static java.util.List<String> load(String text) {
		java.util.List<String> out = new java.util.ArrayList<String>();
		if (text == null) {
			return out;
		}
		String[] lines = text.split("\n");
		for (int i = 0; i < lines.length; i++) {
			String key = lines[i].trim();
			if (key.length() > 0) {
				out.add(key);
			}
		}
		return out;
	}

	static String save(java.util.Collection<String> keys) {
		StringBuilder out = new StringBuilder();
		for (String key : keys) {
			out.append(key).append('\n');
		}
		return out.toString();
	}
}
