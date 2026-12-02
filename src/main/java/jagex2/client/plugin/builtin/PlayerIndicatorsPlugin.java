package jagex2.client.plugin.builtin;

import java.util.List;

import jagex2.client.MenuSwaps;
import jagex2.client.plugin.Actor;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.MenuBuilt;

/**
 * RuneLite's Player Indicators: yourself, your friends, the people in your clan chat and everyone
 * else, each in a colour of its own - a name over their head, the tile under them, a dot on the
 * minimap and their rows in the right-click menu. Which person is your friend in a crowd at the
 * Grand Exchange, or which of the six people at a boss are your clan.
 *
 * WHAT THE CLIENT KNOWS, and so what this can say. The friends list is the client's own
 * (PluginContext.isFriend, the list the friends tab draws), and the clan chat is the channel you are
 * in now (isClanMember) - nobody else's, and nothing about a clan you are not in. A friend who is
 * also in your clan is a friend: the groups are checked yourself, friends, clan chat, everyone else,
 * as RuneLite checks them, and a group that is switched off passes the person to the next one - so
 * turning friends off shows a clan-mate friend in the clan colour rather than in no colour at all.
 * "Everyone else" is only the people in neither, so switching it on never repaints your friends.
 *
 * LEFT OUT FROM RUNELITE: team-cape colours and clan rank icons. The client is told a player's
 * team only for its own minimap dot, and nothing at all about anyone's rank in a channel.
 *
 * A SCENE-LAYER OVERLAY for the names and tiles, under the game's own names and hitsplats, and a
 * minimap one for the dots, drawn over the game's own dot for the same player.
 */
@PluginDescriptor(
	name = "Player indicators",
	description = "Yourself, friends, clan chat and others, each in its own colour",
	key = "player-indicators",
	apiLevel = 20
)
public final class PlayerIndicatorsPlugin extends Plugin {

	/** The values {@link #namePosition} takes. */
	static final String ABOVE = "Above head";
	static final String AT_FEET = "At feet";
	static final String NONE = "None";

	/** The groups, in the order a person is checked against them. -1 is "not marked". */
	static final int SELF = 0;
	static final int FRIEND = 1;
	static final int CLAN = 2;
	static final int OTHER = 3;

	/** How far above the ground a name over a head is drawn: Npc indicators' figure, for a person. */
	private static final int TAG_HEIGHT = 230;

	/** How many people are marked in one frame, nearest first. A crowd at a bank is a lot of text. */
	static final int MAX_DRAWN = 64;

	@ConfigItem(keyName = "self", name = "Mark yourself")
	public boolean self = false;

	@ConfigItem(keyName = "selfColour", name = "Your colour", colour = true)
	public String selfColour = "00B8D4";

	@ConfigItem(keyName = "friends", name = "Mark your friends")
	public boolean friends = true;

	@ConfigItem(keyName = "friendColour", name = "Friends' colour", colour = true)
	public String friendColour = "00FF00";

	@ConfigItem(keyName = "clan", name = "Mark people in your clan chat")
	public boolean clan = true;

	@ConfigItem(keyName = "clanColour", name = "Clan chat colour", colour = true)
	public String clanColour = "AA00FF";

	@ConfigItem(keyName = "others", name = "Mark everyone else",
		description = "Anyone who is neither a friend nor in your clan chat")
	public boolean others = false;

	@ConfigItem(keyName = "otherColour", name = "Everyone else's colour", colour = true)
	public String otherColour = "FF0000";

	@ConfigItem(keyName = "namePosition", name = "Where their name is shown",
		choices = { ABOVE, AT_FEET, NONE })
	public String namePosition = ABOVE;

	@ConfigItem(keyName = "level", name = "Include their combat level")
	public boolean level = false;

	@ConfigItem(keyName = "tiles", name = "Outline the tile they stand on")
	public boolean tiles = false;

	@ConfigItem(keyName = "minimap", name = "Colour their dot on the minimap")
	public boolean minimap = false;

	@ConfigItem(keyName = "menuColour", name = "Colour their right-click options",
		description = "Every row about a marked person, in their colour")
	public boolean menuColour = true;

	protected void startUp() {
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public void render(OverlayGraphics g) {
				PlayerIndicatorsPlugin.this.draw(g);
			}
		});
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_MINIMAP;
			}

			public void render(OverlayGraphics g) {
				PlayerIndicatorsPlugin.this.drawMinimap(g);
			}
		});
	}

	/**
	 * Which group a person is drawn as, or -1 for none. The order is RuneLite's - see the class note
	 * - and a switched-off group hands the person on rather than claiming them.
	 */
	int group(String name, boolean isSelf) {
		if (isSelf) {
			return this.self ? SELF : -1;
		}
		boolean friend = this.ctx.isFriend(name);
		if (friend && this.friends) {
			return FRIEND;
		}
		boolean clanMate = this.ctx.isClanMember(name);
		if (clanMate && this.clan) {
			return CLAN;
		}
		return !friend && !clanMate && this.others ? OTHER : -1;
	}

	int colourOf(int group) {
		switch (group) {
			case SELF:
				return MarkerShapes.colour(this.selfColour);
			case FRIEND:
				return MarkerShapes.colour(this.friendColour);
			case CLAN:
				return MarkerShapes.colour(this.clanColour);
			default:
				return MarkerShapes.colour(this.otherColour);
		}
	}

	/** Nothing is on: the draw and the menu both return before asking about anybody. */
	private boolean anyGroup() {
		return this.self || this.friends || this.clan || this.others;
	}

	private void draw(OverlayGraphics g) {
		boolean names = !NONE.equals(this.namePosition);
		if (!this.ctx.isLoggedIn() || !this.anyGroup() || (!names && !this.tiles)) {
			return;
		}
		List<Actor> players = this.ctx.getPlayers();
		int drawn = 0;
		for (int i = 0; i < players.size() && drawn < MAX_DRAWN; i++) {
			Actor p = players.get(i);
			int group = this.group(p.name, p.self);
			if (group < 0) {
				continue;
			}
			drawn++;
			int colour = this.colourOf(group);
			if (this.tiles) {
				TileIndicatorsPlugin.outlineTile(this.ctx, g, p.sceneTileX, p.sceneTileZ, colour, 1);
			}
			if (names && this.ctx.project(p.centreX(), p.centreZ(), AT_FEET.equals(this.namePosition) ? 0 : TAG_HEIGHT)) {
				String text = this.level && p.combatLevel > 0 ? p.name + " (level-" + p.combatLevel + ")" : p.name;
				g.textCentred(this.ctx.getProjectedX(), this.ctx.getProjectedY(), text, colour);
			}
		}
	}

	private void drawMinimap(OverlayGraphics g) {
		if (!this.minimap || !this.ctx.isLoggedIn() || !this.anyGroup()) {
			return;
		}
		List<Actor> players = this.ctx.getPlayers();
		for (int i = 0; i < players.size(); i++) {
			Actor p = players.get(i);
			// Your own dot is the white one in the middle, which the game draws over this layer.
			if (p.self) {
				continue;
			}
			int group = this.group(p.name, p.self);
			if (group < 0) {
				continue;
			}
			int[] at = this.ctx.projectMinimap(p.centreX(), p.centreZ());
			if (at != null) {
				MarkerShapes.minimapDot(g, at[0], at[1], this.colourOf(group));
			}
		}
	}

	/**
	 * Every row about a marked person, in their colour - Trade with, Follow, Attack, Walk here.
	 * COLOUR ONLY, as Npc indicators': nothing is moved, because a row's place is what a click does.
	 * "whi" is the client's kind tag for a player's rows.
	 */
	@Subscribe
	public void onMenuBuilt(MenuBuilt event) {
		if (!this.menuColour || !this.anyGroup()) {
			return;
		}
		String me = this.ctx.getPlayerName();
		for (int i = 1; i < event.size; i++) {
			String option = this.ctx.getMenuOption(i);
			int at = MenuSwaps.tagAt(option);
			if (at < 0 || !"whi".equals(MenuSwaps.parseKind(option, at))) {
				continue;
			}
			String name = MenuSwaps.parseTarget(option, at);
			if (name.length() == 0) {
				continue;
			}
			int group = this.group(name, name.equalsIgnoreCase(me));
			if (group >= 0) {
				this.ctx.setMenuColour(i, this.colourOf(group));
			}
		}
	}
}
