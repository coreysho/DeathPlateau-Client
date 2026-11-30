package jagex2.client.plugin.builtin;

import jagex2.client.GpuHost;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;

/**
 * GPU (DeathPlateau-Bugs#131): the game's 3D scene drawn by the graphics card through OpenGL, in the
 * game window, RuneLite's way, with the interface the client draws laid over it.
 *
 * WHAT DOES WHAT. GpuPresenter owns the OpenGL canvas that covers the game's component and puts each
 * finished frame on it; GpuScene draws the 3D scene into it from the client's own World3D. The client
 * still runs World3D.draw every frame, pick-only (Pix3D.pickOnly), because menus and clicks come from
 * it. The OpenGL code is all in src/gpu/java, so a client whose GPU classes do not load at all is just
 * a client without this plugin.
 *
 * OFF BY DEFAULT, and everything that can fail here falls back to the software path the client has
 * always used: no OpenGL, no context, a driver that throws mid-frame, the browser build (which has no
 * natives to load).
 *
 * FRAME PACING (phase 5). GpuPresenter draws on a render thread of its own: the game thread hands each
 * frame over and goes back to the game, so a slow graphics card or V-sync slows the pictures and never
 * the game. "Show frame timings" says how evenly frames reach the screen, and how many were dropped
 * because a newer one was ready first.
 *
 * SETTINGS (phase 5). Anti-aliasing and V-sync are properties of the OpenGL context, so changing one
 * makes a new canvas - between frames, on the game thread, a moment's flicker. A driver that will not
 * give one is told no once: the plugin carries on without it and says so in chat, and does not ask
 * again until the setting is changed. Fog is the scene shader's and applies on the next frame.
 */
@PluginDescriptor(
	name = "GPU",
	description = "Draws the 3D world with your graphics card (OpenGL). Menus, clicks and the interface work as before",
	key = "gpu",
	enabledByDefault = false
)
public final class GpuPlugin extends Plugin {

	@ConfigItem(keyName = "antiAliasing", name = "Anti-aliasing",
		description = "Smooths the jagged edges of the 3D world. Higher asks more of your graphics card",
		choices = { "Off", "2x", "4x", "8x", "16x" })
	public String antiAliasing = "Off";

	@ConfigItem(keyName = "drawDistance", name = "Draw distance",
		description = "How many tiles out the world is drawn - the same setting as F9 and the Display page. Further asks more"
			+ " of your graphics card and needs more memory",
		choices = { "25", "35", "45", "52" })                 // DisplaySettings.DRAW_DISTANCES; run_gpuscenetest checks
	public String drawDistance = "25";

	@ConfigItem(keyName = "extendedMapLoading", name = "Extended map loading",
		description = "Draws this many tiles of scenery past the edge of the area the game loads, on top of the draw distance:"
			+ " further views. Only scenery - nothing out there can be clicked. Needs more memory (not on a 32-bit Java)",
		choices = { "Off", "8", "16", "24", "32", "40" })
	public String extendedMapLoading = "Off";

	@ConfigItem(keyName = "vsync", name = "V-sync",
		description = "Shows each frame when your screen refreshes, so there is no tearing. The game runs at 50 frames a"
			+ " second and most screens at 60, so motion can look a little uneven with it on. Not every driver allows it")
	public boolean vsync = false;

	@ConfigItem(keyName = "fogDepth", name = "Fog depth",
		description = "How many tiles at the edge of your draw distance fade to black, so the world does not end at a"
			+ " hard line. 0 is off; most useful at long draw distances (F9)")
	public int fogDepth = 0;

	@ConfigItem(keyName = "smoothBanding", name = "Remove colour banding",
		description = "The game shades faces in whole steps, which shows as bands on big smooth slopes; this blends"
			+ " between them")
	public boolean smoothBanding = false;

	@ConfigItem(keyName = "colourBlindness", name = "Colour blindness",
		description = "Moves the colours you would not tell apart into ones you can: for red-weak (protanopia),"
			+ " green-weak (deuteranopia) or blue-weak (tritanopia) sight",
		choices = { "None", "Protanopia", "Deuteranopia", "Tritanopia" })
	public String colourBlindness = "None";

	@ConfigItem(keyName = "colourBlindIntensity", name = "Colour blindness strength",
		description = "How strongly the colour blindness correction is applied, 0 to 100")
	public int colourBlindIntensity = 100;

	@ConfigItem(keyName = "frameTimings", name = "Show frame timings",
		description = "A small panel with how evenly frames reach your screen and how long the graphics card takes over"
			+ " them - to check the game runs smoothly, or to send with a report")
	public boolean frameTimings = false;

	private GpuPresenter presenter;
	/** The draw distance as last seen in the game and in this plugin's setting, to tell which one moved. */
	private int seenDistance = -1;
	private String seenSetting;
	/** The settings last asked for and refused by the driver, so they are not asked for every frame. */
	private int refusedSamples = -1;
	private boolean refusedVsync;

	protected void startUp() {
		if (GpuHost.isBrowser()) {
			this.say("GPU: not available in the browser - the game stays drawn in software.");
			throw new IllegalStateException("no OpenGL in the browser build");
		}
		if (GpuHost.gameComponent() == null) {
			throw new IllegalStateException("the game window is not ready");
		}
		this.refusedSamples = -1;
		// The game's draw distance is the one that counts: this setting starts out showing it.
		this.seenDistance = GpuHost.drawDistance();
		this.writeSetting(String.valueOf(this.seenDistance));
		this.seenSetting = this.drawDistance;
		this.presenter = this.open(samples(this.antiAliasing), this.vsync);
		if (this.presenter == null) {
			throw new IllegalStateException("OpenGL could not start");
		}
		this.presenter.setFog(clampFog(this.fogDepth));
		GpuHost.install(this.presenter);
		this.say("GPU: on - " + this.presenter.renderer() + describe(this.presenter) + ".");
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				GpuPlugin.this.drawTimings(g);
			}
		});
	}

	/**
	 * "Show frame timings": frames a second, the even-ness of the gaps between them (a steady 20 ms is
	 * the game's 50 a second; a worst gap far above it is a stutter), how long each takes to put on
	 * the screen, and the scene's own share.
	 */
	void drawTimings(OverlayGraphics g) {
		GpuPresenter p = this.presenter;
		if (!this.frameTimings || p == null || this.ctx == null || !this.ctx.isLoggedIn()) {
			return;
		}
		double[] t = p.timings.summary();
		if (t == null) {
			return;
		}
		long[] scene = p.sceneTimes();
		String[] lines = {
			String.format("%.0f frames a second", t[0]),
			String.format("Gap: %.1f ms, worst %.1f", t[1], t[2]),
			String.format("On screen: %.1f ms, worst %.1f", t[3], t[4]),
			"Dropped: " + p.dropped + " (a newer frame came first)",
			"Scene: prepare " + scene[0] + " ms, draw " + scene[1] + " ms",
			(p.samples > 1 ? p.samples + "x AA" : "No AA") + ", V-sync " + (p.vsync ? "on" : "off"),
		};
		g.panel(8, 8, "GPU frame timings", lines, 0xFF981F, 0xFFFFFF);
	}

	protected void shutDown() {
		GpuHost.setExtendedView(0);
		GpuPresenter p = this.presenter;
		this.presenter = null;
		if (p != null) {
			GpuHost.uninstall(p);
			p.detach();
		}
	}

	/**
	 * The settings, read every frame: the config panel writes these fields as the player edits them,
	 * and there is no other word that one changed. Between frames, on the game thread.
	 */
	@Subscribe
	public void onClientTick(ClientTick event) {
		GpuScene.look = look(this.smoothBanding, this.colourBlindness, this.colourBlindIntensity);
		int extended = extendedTiles(this.extendedMapLoading);
		if (extended > 0 && !GpuHost.roomForExtendedView()) {
			if (!this.toldNoRoom && this.ctx != null) {
				this.ctx.addChatMessage("GPU: extended map loading needs more memory than this Java has (a 64-bit Java gives it).");
			}
			this.toldNoRoom = true;
			extended = 0;
		}
		GpuHost.setExtendedView(extended);
		this.syncDistance();
		GpuPresenter p = this.presenter;
		if (p == null) {
			return;
		}
		if (!GpuHost.installed()) {
			// GpuHost let go of it: a frame it was handed threw - the render thread stopped, a driver
			// gave up. The game is drawn in software already; this says so and frees the canvas.
			this.presenter = null;
			p.detach();
			// The render thread's reason, or the game thread's (GpuHost keeps that one).
			Throwable why = p.failed != null ? p.failed : GpuHost.lastFailure();
			if (why instanceof OutOfMemoryError) {
				// Java's own memory, not the graphics card's: a 32-bit Java 8 has 256 MB in all, and
				// "Java heap space" says nothing a player can act on (DeathPlateau-Bugs#137).
				this.say("GPU: drawing stopped - not enough memory on " + GpuNatives.describeJava()
					+ ". A 64-bit Java gives the game more; a shorter draw distance (F9) needs less.");
				return;
			}
			this.say("GPU: drawing stopped" + (why == null ? "" : " (" + reason(why) + ")")
				+ " - the game is drawn in software. Switch the plugin off and on to try again.");
			return;
		}
		// Every frame, logged in or not: on the resizable layouts' title screen nothing else would
		// tell the canvas to step aside (GpuPresenter.syncVisibility).
		p.syncVisibility();
		p.setFog(clampFog(this.fogDepth));
		int samples = samples(this.antiAliasing);
		boolean sync = this.vsync;
		if (samples == p.samples && sync == p.vsync) {
			return;
		}
		if (samples == this.refusedSamples && sync == this.refusedVsync) {
			return;                                         // asked already, and the driver said no
		}
		// A NEW CONTEXT FOR NEW SETTINGS: the old canvas goes, a new one comes, the frame after
		// this one is drawn on it.
		GpuHost.uninstall(p);
		p.detach();
		this.presenter = null;
		GpuPresenter next = this.open(samples, sync);
		if (next == null) {
			this.say("GPU: OpenGL stopped working - the game is drawn in software. Switch the plugin off and on to try again.");
			return;
		}
		next.setFog(clampFog(this.fogDepth));
		this.presenter = next;
		GpuHost.install(next);
		if (next.samples == samples && next.vsync == sync) {
			this.say("GPU: settings applied" + describe(next) + ".");
		}
	}

	/**
	 * DRAW DISTANCE, one setting in three places: F9, the Display page and this plugin's settings.
	 * The game's own (DisplaySettings) is the one that counts. When it moved - F9, the Display page,
	 * a settings profile switched in - this setting is set to match; when only this setting moved,
	 * the game is set to it. Both at once is a profile switch, and the game's wins: the profile's
	 * display settings are what that profile has. Game thread, every frame.
	 */
	void syncDistance() {
		int now = GpuHost.drawDistance();
		if (now != this.seenDistance) {
			this.seenDistance = now;
			this.writeSetting(String.valueOf(now));
			this.seenSetting = this.drawDistance;
			return;
		}
		String setting = this.drawDistance;
		if (setting == null || setting.equals(this.seenSetting)) {
			return;
		}
		this.seenSetting = setting;
		int want;
		try {
			want = Integer.parseInt(setting.trim());
		} catch (NumberFormatException notANumber) {
			want = now;
		}
		if (want != now) {
			GpuHost.setDrawDistance(want);
		}
		// What the game took (a value that is not a step is rounded down to one), shown back.
		this.seenDistance = GpuHost.drawDistance();
		this.writeSetting(String.valueOf(this.seenDistance));
		this.seenSetting = this.drawDistance;
	}

	/** This plugin's draw distance setting, written and saved as if from its panel. */
	private void writeSetting(String value) {
		if (value.equals(this.drawDistance)) {
			return;
		}
		if (this.config != null) {
			for (jagex2.client.plugin.PluginConfig.Item item : this.config.getItems()) {
				if ("drawDistance".equals(item.key)) {
					this.config.set(item, value);
					return;
				}
			}
		}
		this.drawDistance = value;
	}

	/**
	 * A presenter with these settings, or - when the driver refuses them - with none, saying so. Null
	 * only when OpenGL will not start at all.
	 */
	private GpuPresenter open(int samples, boolean sync) {
		Throwable first;
		try {
			return GpuPresenter.attach(GpuHost.gameComponent(), samples, sync);
		} catch (Throwable error) {
			first = error;
		}
		if (GpuNatives.isNativeLoadFailure(first)) {
			// LWJGL's own library, not OpenGL: plainer settings would fail the same way, and the
			// bare "Failed to locate library" tells the player nothing (DeathPlateau-Bugs#137).
			this.say("GPU: OpenGL could not start (" + GpuNatives.explain(first) + ") - the game stays drawn in software.");
			return null;
		}
		if (samples > 1 || sync) {
			try {
				GpuPresenter plain = GpuPresenter.attach(GpuHost.gameComponent(), 0, false);
				this.refusedSamples = samples;
				this.refusedVsync = sync;
				this.say("GPU: your graphics driver would not give " + wanted(samples, sync) + " (" + reason(first)
					+ ") - carrying on without.");
				return plain;
			} catch (Throwable ignored) {
				// no OpenGL at all: said below
			}
		}
		this.say("GPU: OpenGL could not start (" + reason(first) + ") - the game stays drawn in software.");
		return null;
	}

	/** "4x" -> 4; anything else, "Off" included, is 0. */
	/** The look settings as the scene takes them; one object, swapped whole, read on the render thread. */
	static GpuScene.Look look(boolean smoothBanding, String colourBlindness, int intensity) {
		GpuScene.Look now = GpuScene.look;
		int mode = "Protanopia".equals(colourBlindness) ? 1 : "Deuteranopia".equals(colourBlindness) ? 2
			: "Tritanopia".equals(colourBlindness) ? 3 : 0;
		float strength = Math.max(0, Math.min(100, intensity)) / 100f;
		if (now != null && now.smoothBanding == smoothBanding && now.colourBlind == mode && now.colourBlindStrength == strength) {
			return now;
		}
		return new GpuScene.Look(smoothBanding, mode, strength);
	}

	/** "16" -> 16 tiles; "Off" or anything else -> 0. */
	static int extendedTiles(String choice) {
		try {
			return Math.max(0, Math.min(jagex2.client.FarScene.MAX_MARGIN, Integer.parseInt(choice.trim())));
		} catch (RuntimeException notANumber) {
			return 0;
		}
	}

	/** Said once a session: the far scene would not fit this Java. */
	private boolean toldNoRoom;

	static int samples(String choice) {
		if (choice != null && choice.endsWith("x")) {
			try {
				int n = Integer.parseInt(choice.substring(0, choice.length() - 1));
				return n == 2 || n == 4 || n == 8 || n == 16 ? n : 0;
			} catch (NumberFormatException notANumber) {
				return 0;
			}
		}
		return 0;
	}

	/** 0 to 20 tiles: past that the fog would swallow most of a 25-tile scene. */
	static int clampFog(int tiles) {
		return Math.max(0, Math.min(20, tiles));
	}

	private static String wanted(int samples, boolean sync) {
		String aa = samples > 1 ? samples + "x anti-aliasing" : "";
		return aa + (aa.length() > 0 && sync ? " and " : "") + (sync ? "V-sync" : "");
	}

	private static String describe(GpuPresenter p) {
		StringBuilder b = new StringBuilder();
		if (p.samples > 1) {
			int given = p.samplesGiven();
			b.append(", ").append(given > 1 ? given : p.samples).append("x anti-aliasing");
		}
		if (p.vsync) {
			b.append(", V-sync");
		}
		return b.toString();
	}

	private void say(String line) {
		if (this.ctx != null) {
			this.ctx.addChatMessage(line);
		}
	}

	private static String reason(Throwable error) {
		Throwable root = error;
		while (root.getCause() != null && root.getCause() != root) {
			root = root.getCause();
		}
		String message = root.getMessage();
		return message == null || message.isEmpty() ? root.getClass().getSimpleName() : message;
	}
}
