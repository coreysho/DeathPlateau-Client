package deathplateau.android;

import java.io.File;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.URL;

import android.content.Context;
import android.util.Log;

import jagex2.client.Client;
import shim.impl.Platform;
import shim.java.applet.AppletContext;
import shim.java.applet.AppletStub;
import sign.signlink;

/**
 * The one game per process. The client keeps a great deal in statics and was never written to be
 * started twice, so the activity coming and going (the phone turning off, another app in front)
 * reattaches to the game that is already running rather than making another.
 *
 * It starts the client the way a browser started the 2006 applet: as an applet, with this class as
 * its stub. That is the path where the client opens no desktop window of its own, which a phone
 * has no use for, and it is the path the client already follows on the website.
 */
final class Game implements AppletStub {

	private static final String TAG = "DeathPlateau";

	private static Game instance;

	final Screen screen = new Screen();
	private volatile Client client;

	private Game() {
	}

	static synchronized Game get(Context context) {
		if (instance == null) {
			instance = new Game();
			instance.start(context.getApplicationContext());
		}
		return instance;
	}

	Client client() {
		return this.client;
	}

	private void start(final Context app) {
		Platform.init(app);
		// Where the game keeps its cache and the player's settings: the app's own storage, the only
		// place it can write. signlink.findcachedir() and SettingsProfiles both read this.
		File home = app.getFilesDir();
		File cache = new File(home, "cache");
		cache.mkdirs();
		System.setProperty("user.home", home.getAbsolutePath());
		System.setProperty("lostcity.cachedir", cache.getAbsolutePath());
		// The plugin hub offers this client each plugin's phone build (PluginLoader.onPhone).
		System.setProperty(jagex2.client.plugin.PluginLoader.PHONE_PROPERTY, "true");

		Thread boot = new Thread(new Runnable() {

			public void run() {
				try {
					// As Client.main does for a desktop launch: members world 10, high detail.
					signlink.storeid = 32;
					signlink.startpriv(InetAddress.getLocalHost());
					Client c = new Client();
					c.setStub(Game.this);
					Game.this.screen.setMode(new Screen.Mode() {

						public boolean resizable() {
							Client game = Game.this.client;
							return game != null && game.isResizable();
						}
					});
					Game.this.screen.setGame(c);
					Game.this.client = c;
					c.init();
				} catch (Throwable t) {
					Log.e(TAG, "the game did not start", t);
				}
			}
		}, "boot");
		boot.setDaemon(true);
		boot.start();
	}

	// ------------------------------------------------------------------ AppletStub

	public boolean isActive() {
		return true;
	}

	public URL getDocumentBase() {
		try {
			// The client asks which site it was loaded from and expects the answer a desktop launch
			// gives (Client.getHost); nothing is fetched from this address.
			return new URL("http://runescape.com/");
		} catch (MalformedURLException e) {
			return null;
		}
	}

	public URL getCodeBase() {
		try {
			return new URL(Client.webAddress());
		} catch (MalformedURLException e) {
			return null;
		}
	}

	public String getParameter(String name) {
		if ("nodeid".equals(name)) {
			return "10";
		}
		if ("portoff".equals(name)) {
			return "0";
		}
		if ("lowmem".equals(name)) {
			return "0";
		}
		if ("free".equals(name)) {
			return "0";
		}
		return null;
	}

	public AppletContext getAppletContext() {
		return null;
	}

	public void appletResize(int width, int height) {
	}
}
