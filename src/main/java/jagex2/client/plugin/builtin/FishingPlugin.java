package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.Actor;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Sprite;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;
import jagex2.client.plugin.event.MenuOptionClicked;

/**
 * RuneLite's Fishing plugin: a session box saying "Fishing" or "NOT fishing" with the fish caught
 * and per hour, and the fishing spots marked in the world - by a tile, by the icon of the fish they
 * are known for, or by name.
 *
 * COUNTED FROM THE GAME'S OWN LINE, the way RuneLite counts it: anything starting "You catch a",
 * "You catch an" or "You catch some". That is every fish the content announces - the
 * productmessage of every fishing.struct row ("You catch some shrimps.", "You catch a shark!")
 * and memberfish.rs2's big-net catches, junk included, as in RuneLite - and the two lines that
 * start the same way and are not fish are named and left out: quest_scorpcatcher.rs2:12, "You
 * catch a scorpion!", and lunar_dream.rs2:748, "You catch a foot on the hurdle and go down hard."
 * SkillingTest reads the content and holds every "You catch" line in it to that.
 *
 * KARAMBWAN ARE NOT COUNTED, and cannot be. quest_tbwt.rs2 says what the vessel brought up in a
 * message box rather than a chat line, so there is no line to count; the spots are still marked.
 *
 * "FISHING" IS THE ANIMATION - every anim() a fishing_spots script plays - with
 * SkillingSession's three seconds' grace between casts. RuneLite asks what you are interacting
 * with instead; this client does not say, and the cast is the same answer.
 *
 * THE SPOTS ARE THE CONTENT'S. Every npc a fishing_spots script binds, labelled with what that
 * script catches there - SkillingData.SPOT_NPCS, generated, with the anti-macro whirlpools left
 * out on purpose: they answer the same clicks and take your rod, and a marker saying "fish here"
 * on one would be the worst thing this plugin could do.
 *
 * WHAT IS NOT HERE FROM RUNELITE: the minimap dots (a plugin cannot draw on the minimap here),
 * and minnows, aerial fishing, harpoonfish, Fishing Trawler and flying fish, which are all later
 * Old School content.
 */
@PluginDescriptor(
	name = "Fishing",
	description = "Fish caught this session, whether you are fishing, and fishing spots marked",
	key = "fishing",
	apiLevel = 15
)
public final class FishingPlugin extends Plugin {

	/** The two "You catch a" lines in the content that are not fish. See the class comment. */
	static final String[] NOT_FISH = {
		"You catch a scorpion!",                             // quest_scorpcatcher.rs2:12
		"You catch a foot on the hurdle and go down hard.",  // lunar_dream.rs2:748
	};

	@ConfigItem(keyName = "onlyCurrent", name = "Display only currently fished fish",
		description = "While you fish, mark only spots like the one you are fishing at")
	public boolean onlyCurrent = false;

	@ConfigItem(keyName = "showSpotTiles", name = "Display spot tiles")
	public boolean showSpotTiles = false;

	@ConfigItem(keyName = "showSpotIcons", name = "Display spot icons")
	public boolean showSpotIcons = true;

	@ConfigItem(keyName = "showSpotNames", name = "Display spot names")
	public boolean showSpotNames = false;

	@ConfigItem(keyName = "overlayColor", name = "Overlay colour", colour = true)
	public String overlayColor = "00FFFF";

	@ConfigItem(keyName = "statTimeout", name = "Reset stats",
		description = "Minutes without a catch before the session is cleared. 0 keeps it until you log out")
	public int statTimeout = 5;

	@ConfigItem(keyName = "showFishingStats", name = "Show fishing session stats")
	public boolean showFishingStats = true;

	final SkillingSession session = new SkillingSession();

	/** The kind of spot last clicked, for "only currently fished", or -1. */
	int currentKind = -1;

	/** Each kind's fish icon, made once - an icon is a model render. */
	private Sprite[] icons;

	protected void startUp() {
		this.session.reset();
		this.currentKind = -1;
		this.icons = new Sprite[SkillingData.SPOT_KIND_NAMES.length];
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				FishingPlugin.this.drawBox(g);
			}
		});
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public boolean movable() {
				return false;
			}

			public void render(OverlayGraphics g) {
				FishingPlugin.this.drawSpots(g);
			}
		});
	}

	protected void shutDown() {
		this.session.reset();
		this.currentKind = -1;
		this.icons = null;
	}

	/** Whether a game line is a catch. */
	static boolean isCatch(String message) {
		if (!message.startsWith("You catch a ") && !message.startsWith("You catch an ")
				&& !message.startsWith("You catch some ")) {
			return false;
		}
		return !SkillingSession.contains(NOT_FISH, message);
	}

	/** What kind of spot an npc is, or -1 for one that is not a fishing spot. */
	static int kindOf(int npcId) {
		for (int i = 0; i < SkillingData.SPOT_NPCS.length; i++) {
			if (SkillingData.SPOT_NPCS[i] == npcId) {
				return SkillingData.SPOT_KIND[i];
			}
		}
		return -1;
	}

	/**
	 * Whether a spot of this kind is marked. Everything, unless only the current kind is asked for
	 * AND you are fishing at one - between sessions there is no current spot, so all of them show.
	 */
	static boolean shows(int kind, boolean onlyCurrent, int currentKind, boolean fishing) {
		if (kind < 0) {
			return false;
		}
		return !onlyCurrent || !fishing || currentKind < 0 || kind == currentKind;
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (event.type != 0) {
			return;
		}
		if (isCatch(SkillingSession.plain(event.message))) {
			this.session.record(SkillingSession.clock.now());
		}
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event) {
		if (event.target.is(MenuOptionClicked.Target.NPC)) {
			int kind = kindOf(event.target.id);
			if (kind >= 0) {
				this.currentKind = kind;
			}
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		long now = SkillingSession.clock.now();
		this.session.expire(now, this.statTimeout);
		if (this.ctx.isLoggedIn()
				&& SkillingSession.contains(SkillingData.FISHING_ANIMS, this.ctx.getPlayerAnimation())) {
			this.session.sawAnimation(now);
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (!event.isLoggedIn()) {
			this.session.reset();
			this.currentKind = -1;
		}
	}

	private boolean fishing(long now) {
		return this.session.isSkilling(now,
			SkillingSession.contains(SkillingData.FISHING_ANIMS, this.ctx.getPlayerAnimation()));
	}

	private void drawBox(OverlayGraphics g) {
		if (!this.ctx.isLoggedIn() || !this.session.active() || !this.showFishingStats) {
			// RuneLite's box is the session stats; with them off there is no box at all.
			return;
		}
		long now = SkillingSession.clock.now();
		boolean fishing = this.fishing(now);
		g.setFont(OverlayGraphics.FONT_SMALL);
		SkillingBox.draw(g, SkillingBox.X, SkillingBox.Y, SkillingBox.title("Fishing", fishing),
			fishing ? SkillingBox.GREEN : SkillingBox.RED, rows(this.session, now));
	}

	/** RuneLite's rows: the fish caught, and the rate once there are three to make one from. */
	static List<String[]> rows(SkillingSession session, long now) {
		List<String[]> rows = new ArrayList<String[]>();
		if (session.count() <= 0) {
			return rows;
		}
		rows.add(new String[] { "Caught fish:", Integer.toString(session.count()) });
		if (session.count() > 2) {
			rows.add(new String[] { "Fish/hr:", Integer.toString(session.perHour(now)) });
		}
		return rows;
	}

	private void drawSpots(OverlayGraphics g) {
		if (!this.ctx.isLoggedIn() || (!this.showSpotTiles && !this.showSpotIcons && !this.showSpotNames)) {
			return;
		}
		List<Actor> npcs = this.ctx.getNpcs();
		int colour = PluginConfig.parseColour(this.overlayColor);
		boolean fishing = this.fishing(SkillingSession.clock.now());
		g.setFont(OverlayGraphics.FONT_SMALL);
		for (int i = 0; i < npcs.size(); i++) {
			Actor npc = npcs.get(i);
			int kind = kindOf(npc.npcId);
			if (!shows(kind, this.onlyCurrent, this.currentKind, fishing)) {
				continue;
			}
			if (this.showSpotTiles) {
				TileIndicatorsPlugin.outlineTile(this.ctx, g, npc.sceneTileX, npc.sceneTileZ, colour);
			}
			if (!this.showSpotIcons && !this.showSpotNames) {
				continue;
			}
			if (!this.ctx.project(npc.centreX(), npc.centreZ(), 0)) {
				continue;
			}
			int x = this.ctx.getProjectedX();
			int y = this.ctx.getProjectedY();
			int nameY = y;
			if (this.showSpotIcons) {
				Sprite icon = this.icon(kind);
				if (icon != null) {
					g.sprite(x - icon.width() / 2, y - icon.height() / 2, icon);
					nameY = y - icon.height() / 2 - 2;
				}
			}
			if (this.showSpotNames) {
				g.textCentred(x, nameY, SkillingData.SPOT_KIND_NAMES[kind], colour);
			}
		}
	}

	private Sprite icon(int kind) {
		if (this.icons == null || kind < 0 || kind >= this.icons.length) {
			return null;
		}
		if (this.icons[kind] == null) {
			this.icons[kind] = this.ctx.getObjIcon(SkillingData.SPOT_KIND_ICONS[kind], 1);
		}
		return this.icons[kind];
	}
}
