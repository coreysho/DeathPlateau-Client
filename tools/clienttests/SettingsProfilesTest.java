package jagex2.client.plugin;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.DisplaySettings;
import jagex2.client.QolSettings;
import jagex2.client.SettingsProfiles;
import jagex2.client.plugin.builtin.ChatNotificationsPlugin;
import jagex2.dash3d.ClientPlayer;

/**
 * Settings profiles (DeathPlateau-Bugs#129), driven by tools/clienttests/run_settingsprofilestest.py.
 *
 * In jagex2.client.plugin so it can reach PluginStore and PluginConfig, which a profile switch
 * re-points and re-reads. args[0] is a fake home, args[1] a fake cache folder; both start empty.
 */
public class SettingsProfilesTest {

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static class SamplePlugin extends Plugin {

		@ConfigItem(keyName = "radius", name = "Radius")
		public int radius = 10;

		@ConfigItem(keyName = "shown", name = "Shown")
		public boolean shown = true;
	}

	public static void main(String[] args) throws Exception {
		File home = new File(args[0]);
		File cache = new File(args[1]);
		System.setProperty("user.home", home.getAbsolutePath());
		System.setProperty("lostcity.cachedir", cache.getAbsolutePath());
		SettingsProfiles.forget();

		System.out.println("1. Default is the files every player already has");
		check(SettingsProfiles.DEFAULT_ID.equals(SettingsProfiles.activeId()), "with no index, Default is in use");
		check(SettingsProfiles.list().size() == 1 && "Default".equals(SettingsProfiles.list().get(0).name),
			"...and it is the only profile, named Default");
		// THE REASON THERE IS NO MIGRATION: Default reads and writes exactly where the client did.
		check(same(SettingsProfiles.file("plugins.dat"), new File(cache, "plugins.dat")),
			"Default's plugins.dat is the old one in the cache folder: " + SettingsProfiles.file("plugins.dat"));
		check(same(SettingsProfiles.file("qol_settings.dat"), new File(cache, "qol_settings.dat")),
			"...and so is its DP settings file");
		check(same(SettingsProfiles.file("display.properties"), new File(home, ".deathplateau/display.properties")),
			"...and Display is the old one under the home folder");
		check(!SettingsProfiles.root().exists(), "nothing is written until a profile is made");

		System.out.println();
		System.out.println("2. making profiles");
		write(new File(cache, "plugins.dat"), "sample.radius=5\n");
		String pvm = SettingsProfiles.create("PvM", null);
		check(pvm != null, "a profile can be made");
		check(!new File(new File(SettingsProfiles.root(), pvm), "plugins.dat").exists(),
			"a new profile starts with nothing - every plugin and setting at its default");
		String copy = SettingsProfiles.create("Skilling", SettingsProfiles.DEFAULT_ID);
		check(copy != null && read(new File(new File(SettingsProfiles.root(), copy), "plugins.dat")).contains("sample.radius=5"),
			"a copy of the current profile starts with its plugin settings");
		check(SettingsProfiles.create("pvm", null) == null, "a name another profile has is refused, whatever its case");
		check(SettingsProfiles.create("   ", null) == null, "a blank name is refused");
		check(SettingsProfiles.create("abcdefghijklmnopqrstuvwxyz", null) == null,
			"a name over " + SettingsProfiles.MAX_NAME + " characters is refused");
		check(SettingsProfiles.list().size() == 3, "...and none of the refusals made a profile (" + SettingsProfiles.list().size() + ")");
		check(SettingsProfiles.rename(pvm, "Bossing") && !SettingsProfiles.rename(copy, "bossing"),
			"a profile can be renamed, but not to a name in use");

		check(SettingsProfiles.setActive(pvm), "a profile can be put in use");
		check(same(SettingsProfiles.file("plugins.dat"), new File(new File(SettingsProfiles.root(), pvm), "plugins.dat")),
			"...and then its own plugins.dat is the one read");
		check(same(SettingsProfiles.file("display.properties"), new File(new File(SettingsProfiles.root(), pvm), "display.properties")),
			"...and its own Display file");
		check(!SettingsProfiles.setActive("p999"), "a profile that does not exist cannot be put in use");

		System.out.println();
		System.out.println("3. the next start");
		SettingsProfiles.forget();
		check(pvm.equals(SettingsProfiles.activeId()), "the profile in use is still in use after a restart");
		check(SettingsProfiles.list().size() == 3 && "Bossing".equals(SettingsProfiles.activeName()),
			"...and every profile is still there, under its new name");

		System.out.println();
		System.out.println("4. linking accounts");
		check(SettingsProfiles.link("Lord Fooby", copy), "an account can be linked to a profile");
		check(copy.equals(SettingsProfiles.profileFor("lord_fooby")) && copy.equals(SettingsProfiles.profileFor(" LORD FOOBY ")),
			"the link holds however the name is typed at login");
		check(SettingsProfiles.profileFor("Someone Else") == null, "an account with no link has no profile");
		SettingsProfiles.link("lord fooby", pvm);
		check(pvm.equals(SettingsProfiles.profileFor("Lord Fooby")) && SettingsProfiles.linkedAccounts(copy).isEmpty(),
			"linking again moves the account - one account, one profile");
		SettingsProfiles.forget();
		check(pvm.equals(SettingsProfiles.profileFor("Lord Fooby")), "the link survives a restart");
		check(SettingsProfiles.unlink("LORD_FOOBY") && SettingsProfiles.profileFor("Lord Fooby") == null,
			"an account can be unlinked");

		System.out.println();
		System.out.println("5. deleting");
		check(!SettingsProfiles.delete(SettingsProfiles.DEFAULT_ID), "Default cannot be deleted");
		check(!SettingsProfiles.delete(pvm), "the profile in use cannot be deleted");
		SettingsProfiles.link("Zezima", copy);
		File copyDir = new File(SettingsProfiles.root(), copy);
		check(SettingsProfiles.delete(copy), "another profile can be deleted");
		check(!copyDir.exists() && graveyardHolds(copy), "...its folder is moved to deleted/, not erased");
		check(SettingsProfiles.profileFor("Zezima") == null, "...and its links go with it");
		// profileFor already ignores a link to a profile that is not there, so the line above
		// holds whether delete() takes the link out or not. What it leaves is still written: into
		// index.properties, and into what the sync sends every other computer.
		java.util.Properties saved = new java.util.Properties();
		FileInputStream savedIn = new FileInputStream(new File(SettingsProfiles.root(), "index.properties"));
		try {
			saved.load(savedIn);
		} finally {
			savedIn.close();
		}
		check(!saved.containsKey("link.zezima") && !SettingsProfiles.syncedIndex().containsKey("link.zezima"),
			"...gone from the saved index and from what the sync sends, not only from lookups");
		String again = SettingsProfiles.create("Skilling", null);
		check(again != null && !new File(new File(SettingsProfiles.root(), again), "plugins.dat").exists(),
			"a new profile never takes over a deleted one's settings");
		// The new profile can be given the deleted one's id, so a link left behind would hand it
		// an account nobody linked to it.
		check(SettingsProfiles.profileFor("Zezima") == null, "...nor an account that was linked to the deleted one");

		System.out.println();
		System.out.println("6. a switch re-reads the plugin settings");
		SettingsProfiles.setActive(SettingsProfiles.DEFAULT_ID);
		PluginStore store = new PluginStore(SettingsProfiles.file("plugins.dat"));
		SamplePlugin plugin = new SamplePlugin();
		PluginConfig config = new PluginConfig("sample", store);
		config.bind(plugin);
		check(plugin.radius == 5, "Default's saved radius is read (" + plugin.radius + ")");
		config.toggle(config.getItems().get(1));
		check(!plugin.shown, "a setting changed in Default...");

		store.save();
		SettingsProfiles.setActive(pvm);
		store.reopen(SettingsProfiles.file("plugins.dat"));
		config.reload();
		// THE POINT OF A NEW PROFILE: settings it never saved are the plugin's own defaults, not
		// whatever the last profile left in the fields.
		check(plugin.radius == 10, "...a profile that never set radius gets the declared 10, not Default's 5 (" + plugin.radius + ")");
		check(plugin.shown, "...nor Default's switched-off toggle");
		config.set(config.getItems().get(0), "20");
		check(read(SettingsProfiles.file("plugins.dat")).contains("sample.radius=20"),
			"a change in the new profile is written to the new profile's file");

		store.save();
		SettingsProfiles.setActive(SettingsProfiles.DEFAULT_ID);
		store.reopen(SettingsProfiles.file("plugins.dat"));
		config.reload();
		check(plugin.radius == 5 && !plugin.shown, "switching back brings Default's own values back (" + plugin.radius + ")");
		check(!read(new File(cache, "plugins.dat")).contains("radius=20"), "...which the other profile never wrote over");

		System.out.println();
		System.out.println("7. a switch re-reads Display");
		write(new File(home, ".deathplateau/display.properties"), "gamescale=150\nsmoothscale=true\n");
		DisplaySettings.reload();
		check(DisplaySettings.gameScale() == 150 && DisplaySettings.smoothScale(), "Default's Display is read");
		SettingsProfiles.setActive(pvm);
		DisplaySettings.reload();
		check(DisplaySettings.gameScale() == 100 && !DisplaySettings.smoothScale(),
			"a profile with no Display file gets a new install's, not Default's (" + DisplaySettings.gameScale() + ")");
		SettingsProfiles.setActive(SettingsProfiles.DEFAULT_ID);
		DisplaySettings.reload();
		check(DisplaySettings.gameScale() == 150, "...and back again");

		System.out.println();
		System.out.println("8. switching in a running client, and at login");
		inAClient(pvm);

		System.out.println();
		System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
		System.exit(fails == 0 ? 0 : 1);
	}

	static void inAClient(String other) throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			// Counted as a failure, not a skip: this section is the only one that drives
			// PluginManager.switchProfile and the login hook, so a run without it proves too little.
			check(false, "no display, so a Client cannot be constructed - run under xvfb-run");
			return;
		}
		SettingsProfiles.setActive(SettingsProfiles.DEFAULT_ID);
		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "lord_fooby";
		PluginManager manager = new PluginManager(client, null, null, null);
		client.plugins = manager;
		manager.reload();
		PluginManager.Entry chat = null;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("chat-notifications")) {
				chat = e;
			}
		}
		check(chat != null && !chat.isEnabled(), "Chat Notifications is built in and starts off");
		if (chat == null) {
			return;
		}
		ChatNotificationsPlugin plugin = (ChatNotificationsPlugin) chat.plugin;
		manager.setEnabled(chat, true);
		chat.config.toggle(chat.config.getItems().get(0));
		QolSettings.toggle(QolSettings.SHIFT_DROP);
		check(chat.isEnabled() && !plugin.highlightOwnName && !QolSettings.on(QolSettings.SHIFT_DROP),
			"in Default: the plugin on, one of its settings changed, and a DP setting off");

		check(manager.switchProfile(other), "the client switches to another profile");
		check(!chat.isEnabled(), "...where the plugin Default turned on is off again");
		check(plugin.highlightOwnName, "...its setting is the declared default");
		check(QolSettings.on(QolSettings.SHIFT_DROP), "...and so is the DP setting");
		check(!manager.switchProfile(other), "switching to the profile in use does nothing");

		check(manager.switchProfile(SettingsProfiles.DEFAULT_ID), "back to Default");
		check(chat.isEnabled() && !plugin.highlightOwnName && !QolSettings.on(QolSettings.SHIFT_DROP),
			"...and all three of Default's choices are back");

		// THE LOGIN HOOK. Client.java calls it once the server accepts a login.
		SettingsProfiles.link("Lord Fooby", other);
		manager.onLoginAccepted("lord fooby");
		check(other.equals(SettingsProfiles.activeId()) && !chat.isEnabled(),
			"logging in on a linked account loads its profile, however the name was typed");
		java.lang.reflect.Method drain = PluginManager.class.getDeclaredMethod("drainTasks");
		drain.setAccessible(true);
		drain.invoke(manager);
		boolean said = false;
		for (int i = 0; i < client.messageText.length; i++) {
			if (client.messageText[i] != null && client.messageText[i].contains("Settings profile 'Bossing' loaded")) {
				said = true;
			}
		}
		check(said, "...and says so in chat");
		manager.onLoginAccepted("Someone Else");
		check(other.equals(SettingsProfiles.activeId()), "an account with no link keeps the profile in use");
	}

	static boolean graveyardHolds(String id) {
		File[] dead = new File(SettingsProfiles.root(), "deleted").listFiles();
		if (dead == null) {
			return false;
		}
		for (int i = 0; i < dead.length; i++) {
			if (dead[i].getName().startsWith(id + "-")) {
				return true;
			}
		}
		return false;
	}

	static boolean same(File a, File b) {
		try {
			return a.getCanonicalPath().equals(b.getCanonicalPath());
		} catch (Exception e) {
			return false;
		}
	}

	static void write(File f, String text) throws Exception {
		f.getAbsoluteFile().getParentFile().mkdirs();
		FileOutputStream out = new FileOutputStream(f);
		out.write(text.getBytes("UTF-8"));
		out.close();
	}

	static String read(File f) {
		try {
			FileInputStream in = new FileInputStream(f);
			byte[] all = new byte[(int) f.length()];
			int n = 0;
			while (n < all.length) {
				int r = in.read(all, n, all.length - n);
				if (r < 0) {
					break;
				}
				n += r;
			}
			in.close();
			return new String(all, 0, n, "UTF-8");
		} catch (Exception e) {
			return "";
		}
	}
}
