package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.ConfigList;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.WorldMapPoint;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * Shooting Stars: where the star is, how big, what Mining it needs, how far through its layer it
 * is, and the quickest ways to get there - on the info box row, a sidebar page and the world map.
 *
 * WHERE THIS COMES FROM. RuneLite has no Shooting Stars plugin in its core set; players used the
 * hub's star trackers, which read a crowd-sourced list of worlds. This world has one star at a time
 * and the server already knows everything about it, so it says so: the content's star feed
 * (DeathPlateau-Content shooting_stars.varp, star_feed) is one transmitted varp, packed as
 * {@link #decode} reads it, kept up to date for every player by a softtimer and pushed at once to
 * the players at a star when it shrinks. Before it, the only word of a star was the landing
 * broadcast, and nothing said how big it was an hour later or whether anyone had found it.
 *
 * WHAT IT SAYS WITH NO STAR DOWN is what Dusuri at the Mining Guild says - the next one "should fall
 * within about N minutes", N rounded up to ten - because the feed carries his window and no more.
 * Asking him is still the only way to get it to the minute: he does not know it either.
 *
 * THE SITES AND THE ROUTES. The feed names a site by number; {@link ShootingStarSites} turns it
 * into a name and a tile and is generated from star_sites.dbrow, and {@link ShootingStarsData}
 * holds the ways there, every one checked against the content by ShootingStarsTest.
 */
@PluginDescriptor(
	name = "Shooting Stars",
	description = "Where the shooting star is, its size, how far it is mined, and the quickest ways there",
	key = "shooting-stars",
	apiLevel = 20
)
public final class ShootingStarsPlugin extends Plugin {

	/**
	 * The star feed, by the id the content's pack/varp.pack gives it (star_feed = 3000). Fixed in a
	 * checked-in file, so it moves only when somebody edits that file - and ShootingStarsTest reads
	 * it back out of the content when the content is beside this repository.
	 */
	static final int VARP_FEED = 3000;

	/** Stardust, pack/obj.pack 12600: the info box's picture. */
	static final int STARDUST = 12600;

	/** The world map layer this plugin owns. */
	static final String LAYER = "shooting-stars:star";

	static final int STAR_YELLOW = 0xFFD84A;
	static final int CAN_MINE = 0x40E040;
	static final int CANNOT_MINE = 0xFF5050;
	static final int GREY = 0xA0A0A0;

	/** A layer is seven minutes of mining (^star_layer_ticks = 700 ticks). */
	static final int LAYER_MINUTES = 7;

	@ConfigItem(keyName = "infoBox", name = "Show the info box",
		description = "The star's size on the info box row, green if you can mine it, with the rest on hover")
	public boolean showInfoBox = true;

	@ConfigItem(keyName = "worldMap", name = "Mark the star on the world map",
		description = "Where the star or its sprite is, until it is gone")
	public boolean showOnMap = true;

	@ConfigItem(keyName = "notify", name = "Notify when a star lands",
		description = "When a new star lands that your Mining level can start on")
	public boolean notifyLanding = true;

	@ConfigItem(keyName = "notifyMinSize", name = "Smallest star to notify for",
		description = "Stars land at size 6 to 9; set this higher to hear only about the big ones",
		choices = { "1", "2", "3", "4", "5", "6", "7", "8", "9" })
	public String notifyMinSize = "1";

	/** The star as the feed describes it. */
	static final class Star {

		/** site_id + 1; 0 for nowhere. */
		final int site;
		/** 1..9, or 0 with no star down. */
		final int size;
		/** 0..99, how much of the current layer has been mined. */
		final int percent;
		/** The star sprite is out at the site, the star itself mined away. */
		final boolean sprite;
		/** Dusuri's window to the next landing, in minutes, or 0 when there is none to give. */
		final int nextMinutes;

		Star(int site, int size, int percent, boolean sprite, int nextMinutes) {
			this.site = site;
			this.size = size;
			this.percent = percent;
			this.sprite = sprite;
			this.nextMinutes = nextMinutes;
		}

		/** A star is down to be mined. */
		boolean down() {
			return this.site > 0 && this.size > 0 && !this.sprite;
		}

		/** The site_id, for the tables, or -1. */
		int siteId() {
			return this.site - 1;
		}
	}

	/**
	 * The feed's packing, from the content's shooting_stars.varp: bits 0-4 the site (site_id + 1),
	 * 5-8 the size, 9-15 the layer's per cent, 16 the sprite, 17-24 the minutes to the next landing.
	 */
	static Star decode(int value) {
		return new Star(value & 31, value >> 5 & 15, value >> 9 & 127, (value >> 16 & 1) == 1, value >> 17 & 255);
	}

	/** The Mining level a layer of this size needs: ten a size (shooting_stars.rs2, star_swing). */
	static int levelFor(int size) {
		return size * 10;
	}

	/** Minutes of mining left on a layer this far through, rounded up. */
	static int layerMinutesLeft(int percent) {
		int left = 100 - Math.max(0, Math.min(100, percent));
		return (left * LAYER_MINUTES + 99) / 100;
	}

	InfoBox box;

	/** The feed's value at the last tick, or -1 before the first look since login. */
	int last = -1;

	/** What the map was last given, so a tick that changes nothing sends nothing. */
	String mapShown = "";

	/** How many landing notices this plugin has given, for the test to count. */
	int notices;

	/** Where Mining is in the skill list, found by name once. */
	private int miningSkill = UNRESOLVED;

	private static final int UNRESOLVED = -2;
	private static final int NO_SUCH_SKILL = -1;

	@Override
	protected void startUp() {
		this.last = -1;
		this.mapShown = "";
		this.miningSkill = UNRESOLVED;
		try {
			this.addPanel("Shooting Stars", "star", new ConfigList() {

				public int size() {
					return ShootingStarsPlugin.this.rowCount();
				}

				public String label(int index) {
					return ShootingStarsPlugin.this.label(index);
				}

				public String detail(int index) {
					return ShootingStarsPlugin.this.detail(index);
				}

				public String value(int index) {
					return ShootingStarsPlugin.this.value(index);
				}

				public int progress(int index) {
					return ShootingStarsPlugin.this.progress(index);
				}

				public boolean removable(int index) {
					return false;
				}

				public String emptyMessage() {
					return "Log in to see where the shooting star is.";
				}
			});
		} catch (Throwable olderClient) {
			// No rail pages in this client; the box and the map still work.
		}
	}

	@Override
	protected void shutDown() {
		this.removeBox();
		if (this.ctx != null) {
			this.ctx.clearWorldMapLayer(LAYER);
		}
		this.mapShown = "";
		this.last = -1;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		this.last = -1;
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (this.ctx == null || !this.ctx.isLoggedIn() || !this.ctx.isVarpSent(VARP_FEED)) {
			// Logged out, or a server that does not send the feed: say nothing rather than "no star".
			this.removeBox();
			this.syncMap(null);
			this.last = -1;
			return;
		}
		int value = this.ctx.getVarp(VARP_FEED);
		Star star = decode(value);
		if (this.last != value) {
			String notice = this.landingNotice(this.last, star, this.miningLevel());
			if (notice != null) {
				this.notices++;
				this.ctx.notify("Shooting Stars", notice);
			}
		}
		this.last = value;
		this.syncBox(star);
		this.syncMap(star);
	}

	/**
	 * What to say when the feed changes from one star to the next, or null for nothing.
	 *
	 * ONLY A NEW STAR, and only one the player can start on. A shrink, a sprite or the star going
	 * is not news; the size dropping into reach is, but the landing broadcast already said where it
	 * was, so that is left to the box going green. A first look after login is never a landing
	 * (before is -1), and nor is the 0 the server sends before the login script has written the real
	 * value, because 0 means "nothing known", not "no star": a quiet sky still carries Dusuri's
	 * window, so a real state is never 0.
	 */
	String landingNotice(int beforeValue, Star now, int mining) {
		if (!this.notifyLanding || beforeValue <= 0 || !now.down()) {
			return null;
		}
		Star before = decode(beforeValue);
		if (before.down() && before.site == now.site) {
			return null; // the same star, smaller
		}
		if (now.size < minSize(this.notifyMinSize) || mining < levelFor(now.size)) {
			return null;
		}
		return "A size " + now.size + " shooting star you can mine has landed near " + siteName(now.site) + ".";
	}

	static int minSize(String setting) {
		try {
			int n = Integer.parseInt(setting.trim());
			return n < 1 ? 1 : n > 9 ? 9 : n;
		} catch (RuntimeException unreadable) {
			return 1;
		}
	}

	/** A site's name from the feed's number (site_id + 1), or "an unknown site". */
	static String siteName(int site) {
		String name = ShootingStarSites.name(site - 1);
		return name.length() > 0 ? name : "an unknown site";
	}

	/** "The Karamja jungle mine" - a name that starts a line. */
	static String capitalised(String name) {
		return name.length() == 0 ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
	}

	// ------------------------------------------------------------------ the info box

	private void removeBox() {
		if (this.box != null) {
			this.removeInfoBox(this.box);
			this.box = null;
		}
	}

	private void syncBox(Star star) {
		if (!this.showInfoBox) {
			this.removeBox();
			return;
		}
		if (this.box == null) {
			this.box = new InfoBox("Shooting star").setObjIcon(STARDUST).setLabel("Star");
			this.addInfoBox(this.box);
		}
		int mining = this.miningLevel();
		this.box.setText(boxText(star));
		this.box.setTextColour(boxColour(star, mining));
		this.box.setTooltip(tooltip(star, mining));
	}

	/** The few characters on the box: the size, "Spr" for the sprite, the window, or "-". */
	static String boxText(Star star) {
		if (star.down()) {
			return Integer.toString(star.size);
		}
		if (star.sprite) {
			return "Spr";
		}
		return star.nextMinutes > 0 ? star.nextMinutes + "m" : "-";
	}

	static int boxColour(Star star, int mining) {
		if (star.down()) {
			return mining < 0 ? STAR_YELLOW : mining >= levelFor(star.size) ? CAN_MINE : CANNOT_MINE;
		}
		return star.sprite ? STAR_YELLOW : GREY;
	}

	/** The box's hover, a line to each "|". */
	static String tooltip(Star star, int mining) {
		StringBuilder out = new StringBuilder("Shooting star|");
		if (star.down()) {
			out.append("Size ").append(star.size).append(", Mining ").append(levelFor(star.size));
			if (mining >= 0 && mining < levelFor(star.size)) {
				out.append(" (you have ").append(mining).append(')');
			}
			out.append('|').append(capitalised(siteName(star.site)));
			out.append('|').append(layerText(star));
			return out.toString();
		}
		if (star.sprite) {
			return out.append("Mined out - the star sprite is near ").append(siteName(star.site)).toString();
		}
		return out.append(noneText(star)).toString();
	}

	/** "42% of this layer mined, about 5 min of mining left". */
	static String layerText(Star star) {
		return star.percent + "% of this layer mined, about " + layerMinutesLeft(star.percent) + " min of mining left";
	}

	/** "No star down. The next should fall within about 40 minutes." */
	static String noneText(Star star) {
		return star.nextMinutes > 0 ? "No star down. The next should fall within about " + star.nextMinutes + " minutes."
			: "No star down.";
	}

	// ------------------------------------------------------------------ the world map

	private void syncMap(Star star) {
		if (this.ctx == null) {
			return;
		}
		List<WorldMapPoint> points = this.showOnMap && star != null ? mapPoints(star) : new ArrayList<WorldMapPoint>();
		String key = points.isEmpty() ? "" : star.site + ":" + star.size + ":" + star.sprite;
		if (key.equals(this.mapShown)) {
			return;
		}
		this.mapShown = key;
		if (points.isEmpty()) {
			this.ctx.clearWorldMapLayer(LAYER);
		} else {
			this.ctx.setWorldMapLayer(LAYER, "Shooting star", STAR_YELLOW, points);
		}
	}

	/** The star or its sprite as a map point, or nothing when neither is out. Pure, for the test. */
	static List<WorldMapPoint> mapPoints(Star star) {
		List<WorldMapPoint> out = new ArrayList<WorldMapPoint>(1);
		int id = star.siteId();
		if (id < 0 || id >= ShootingStarSites.count() || !star.down() && !star.sprite) {
			return out;
		}
		int[] tile = ShootingStarSites.TILE[id];
		String name = capitalised(ShootingStarSites.name(id));
		if (star.sprite) {
			out.add(new WorldMapPoint(tile[0], tile[1], 0, 0, "Star sprite", name));
		} else {
			out.add(new WorldMapPoint(tile[0], tile[1], 0, 0, "Shooting star, size " + star.size,
				"Mining " + levelFor(star.size), name));
		}
		return out;
	}

	// ------------------------------------------------------------------ the page

	Star star() {
		return this.ctx == null || !this.ctx.isLoggedIn() || !this.ctx.isVarpSent(VARP_FEED) ? null
			: decode(this.ctx.getVarp(VARP_FEED));
	}

	/**
	 * Rows: what is down (or that nothing is), the layer while a star is down, a heading, and the
	 * ways there - for the star or the sprite. Nothing at all logged out, so the page shows its
	 * message.
	 */
	int rowCount() {
		return rows(this.star(), this.miningLevel()).length;
	}

	String label(int index) {
		String[] row = row(index);
		return row == null ? "" : row[0];
	}

	String detail(int index) {
		String[] row = row(index);
		return row == null ? "" : row[1];
	}

	String value(int index) {
		String[] row = row(index);
		return row == null ? "" : row[2];
	}

	int progress(int index) {
		String[] row = row(index);
		return row == null || row[3].length() == 0 ? -1 : Integer.parseInt(row[3]);
	}

	private String[] row(int index) {
		String[][] rows = rows(this.star(), this.miningLevel());
		return index < 0 || index >= rows.length ? null : rows[index];
	}

	/** Each row as { label, detail, value, progress or "" }. Static, so it can be read without a world. */
	static String[][] rows(Star star, int mining) {
		List<String[]> out = new ArrayList<String[]>();
		if (star == null) {
			return new String[0][];
		}
		int id = star.siteId();
		if (star.down()) {
			String need = "Mining " + levelFor(star.size);
			String detail = capitalised(siteName(star.site));
			if (mining >= 0 && mining < levelFor(star.size)) {
				detail += " - you have Mining " + mining;
			}
			out.add(new String[] { "Size " + star.size + " star", detail, need, "" });
			String next = star.size > 1 ? "then size " + (star.size - 1) + ", Mining " + levelFor(star.size - 1)
				: "the last layer - the star sprite is next";
			out.add(new String[] { "This layer", "about " + layerMinutesLeft(star.percent) + " min of mining left, " + next,
				star.percent + "%", Integer.toString(star.percent) });
		} else if (star.sprite) {
			out.add(new String[] { "Star sprite", "Mined out near " + siteName(star.site) + ". Miners can talk to it for a reward.",
				"", "" });
		} else {
			out.add(new String[] { "No star down", star.nextMinutes > 0
				? "The next should fall within about " + star.nextMinutes + " minutes." : "Ask Dusuri at the Mining Guild.",
				star.nextMinutes > 0 ? "~" + star.nextMinutes + "m" : "", "" });
			return out.toArray(new String[0][]);
		}
		String[] routes = ShootingStarsData.routes(id);
		if (routes.length > 0) {
			out.add(new String[] { "Getting there", "", "", "" });
			for (int i = 0; i < routes.length; i++) {
				out.add(new String[] { routes[i], "", "", "" });
			}
		}
		return out.toArray(new String[0][]);
	}

	/**
	 * The player's current Mining level, boosts counted - the server checks stat(mining), which
	 * is the boosted one - or -1 with nobody logged in. Found by name, as WorldMapPlugin finds
	 * Agility, rather than by the index a stock cache would put it at.
	 */
	int miningLevel() {
		if (this.ctx == null || !this.ctx.isLoggedIn()) {
			return -1;
		}
		if (this.miningSkill == UNRESOLVED) {
			this.miningSkill = NO_SUCH_SKILL;
			for (int skill = 0; skill < this.ctx.getSkillCount(); skill++) {
				if ("mining".equalsIgnoreCase(this.ctx.getSkillName(skill))) {
					this.miningSkill = skill;
					break;
				}
			}
		}
		return this.miningSkill == NO_SUCH_SKILL ? -1 : this.ctx.getSkillLevel(this.miningSkill);
	}
}
